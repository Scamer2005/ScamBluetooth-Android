package com.scambluetooth.app.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.BluetoothProfileType
import com.scambluetooth.app.model.BluetoothRoleCapability
import com.scambluetooth.app.model.EndpointDirection
import com.scambluetooth.app.model.EndpointKind
import com.scambluetooth.app.model.VirtualIdentityStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class DeviceInventorySnapshot(
    val bluetoothEnabled: Boolean = false,
    val physicalInputs: List<AudioEndpoint> = emptyList(),
    val physicalOutputs: List<AudioEndpoint> = emptyList(),
    val externalBluetoothSources: List<AudioEndpoint> = emptyList(),
    val externalBluetoothOutputs: List<AudioEndpoint> = emptyList(),
    val pairedBluetoothDevices: List<BluetoothDevice> = emptyList(),
    val roleCapabilities: List<BluetoothRoleCapability> = emptyList(),
    val speakerIdentity: VirtualIdentityStatus = BluetoothRoleEvaluator.buildSpeakerIdentity(
        BluetoothRoleEvaluator.evaluate(
            SystemBluetoothProbeInput(
                sdkInt = Build.VERSION.SDK_INT,
                bluetoothEnabled = false,
                hasConnectPermission = false,
                hasPrivilegedPermission = false,
                isAutomotiveDevice = false,
                supportsBleHardware = false,
                adapterSupportedProfiles = null,
                a2dpSourceProxyConnected = false,
                headsetProxyConnected = false,
                leAudioProxyConnected = false,
                a2dpSinkProxyConnected = false,
                hfpClientProxyConnected = false
            )
        )
    ),
    val microphoneIdentity: VirtualIdentityStatus = BluetoothRoleEvaluator.buildMicrophoneIdentity(
        BluetoothRoleEvaluator.evaluate(
            SystemBluetoothProbeInput(
                sdkInt = Build.VERSION.SDK_INT,
                bluetoothEnabled = false,
                hasConnectPermission = false,
                hasPrivilegedPermission = false,
                isAutomotiveDevice = false,
                supportsBleHardware = false,
                adapterSupportedProfiles = null,
                a2dpSourceProxyConnected = false,
                headsetProxyConnected = false,
                leAudioProxyConnected = false,
                a2dpSinkProxyConnected = false,
                hfpClientProxyConnected = false
            )
        )
    ),
    val scoAudioConnected: Boolean = false
)

sealed class HardwareConnectionEvent {
    data class DeviceDisconnected(val deviceName: String?, val address: String?) : HardwareConnectionEvent()
    data class DeviceReconnected(val deviceName: String?, val address: String?) : HardwareConnectionEvent()
    data object AudioBecomingNoisy : HardwareConnectionEvent()
    data class BluetoothAdapterToggled(val enabled: Boolean) : HardwareConnectionEvent()
    data class ScoStateChanged(val connected: Boolean) : HardwareConnectionEvent()
}

class BluetoothDeviceMonitor(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _inventory = MutableStateFlow(DeviceInventorySnapshot())
    val inventory: StateFlow<DeviceInventorySnapshot> = _inventory.asStateFlow()

    private val _events = MutableSharedFlow<HardwareConnectionEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<HardwareConnectionEvent> = _events.asSharedFlow()

    private var a2dpProxy: BluetoothA2dp? = null
    private var headsetProxy: BluetoothHeadset? = null
    private var leAudioProxy: BluetoothProfile? = null
    private var a2dpSinkProxyConnected: Boolean = false
    private var hfpClientProxyConnected: Boolean = false
    private var scoConnected: Boolean = false
    private var isStarted = false

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
            removedDevices?.forEach { info ->
                if (isBluetoothAudioDeviceType(info.type)) {
                    _events.tryEmit(
                        HardwareConnectionEvent.DeviceDisconnected(
                            deviceName = info.productName?.toString(),
                            address = getAudioDeviceAddressSafe(info)
                        )
                    )
                }
            }
        }
    }

    private val btBroadcastReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    val enabled = state == BluetoothAdapter.STATE_ON
                    _events.tryEmit(HardwareConnectionEvent.BluetoothAdapterToggled(enabled))
                    if (enabled) {
                        bindProfileProxies()
                        probeRestrictedSystemProfiles()
                    } else {
                        a2dpProxy = null
                        headsetProxy = null
                        leAudioProxy = null
                        a2dpSinkProxyConnected = false
                        hfpClientProxyConnected = false
                    }
                    refreshDevices()
                }

                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device = getParcelableDevice(intent)
                    val name = if (BluetoothPermissionHelper.hasBluetoothConnect(context)) device?.name else null
                    _events.tryEmit(HardwareConnectionEvent.DeviceReconnected(name, device?.address))
                    refreshDevices()
                }

                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device = getParcelableDevice(intent)
                    val name = if (BluetoothPermissionHelper.hasBluetoothConnect(context)) device?.name else null
                    _events.tryEmit(HardwareConnectionEvent.DeviceDisconnected(name, device?.address))
                    refreshDevices()
                }

                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    val device = getParcelableDevice(intent)
                    val name = if (BluetoothPermissionHelper.hasBluetoothConnect(context)) device?.name else null
                    if (state == BluetoothProfile.STATE_CONNECTED) {
                        _events.tryEmit(HardwareConnectionEvent.DeviceReconnected(name, device?.address))
                    } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                        _events.tryEmit(HardwareConnectionEvent.DeviceDisconnected(name, device?.address))
                    }
                    refreshDevices()
                }

                AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED -> {
                    val scoState = intent.getIntExtra(
                        AudioManager.EXTRA_SCO_AUDIO_STATE,
                        AudioManager.SCO_AUDIO_STATE_DISCONNECTED
                    )
                    scoConnected = scoState == AudioManager.SCO_AUDIO_STATE_CONNECTED
                    _events.tryEmit(HardwareConnectionEvent.ScoStateChanged(scoConnected))
                    refreshDevices()
                }

                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                    _events.tryEmit(HardwareConnectionEvent.AudioBecomingNoisy)
                }
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            when (profile) {
                BluetoothProfile.A2DP -> a2dpProxy = proxy as? BluetoothA2dp
                BluetoothProfile.HEADSET -> headsetProxy = proxy as? BluetoothHeadset
                BluetoothRoleEvaluator.PROFILE_LE_AUDIO -> leAudioProxy = proxy
                BluetoothRoleEvaluator.PROFILE_A2DP_SINK -> {
                    a2dpSinkProxyConnected = hasPrivilegedBtPermission() && proxy != null
                    proxy?.let { runCatching { bluetoothAdapter?.closeProfileProxy(profile, it) } }
                }
                BluetoothRoleEvaluator.PROFILE_HEADSET_CLIENT -> {
                    hfpClientProxyConnected = hasPrivilegedBtPermission() && proxy != null
                    proxy?.let { runCatching { bluetoothAdapter?.closeProfileProxy(profile, it) } }
                }
            }
            refreshDevices()
        }

        override fun onServiceDisconnected(profile: Int) {
            when (profile) {
                BluetoothProfile.A2DP -> a2dpProxy = null
                BluetoothProfile.HEADSET -> headsetProxy = null
                BluetoothRoleEvaluator.PROFILE_LE_AUDIO -> leAudioProxy = null
                BluetoothRoleEvaluator.PROFILE_A2DP_SINK -> a2dpSinkProxyConnected = false
                BluetoothRoleEvaluator.PROFILE_HEADSET_CLIENT -> hfpClientProxyConnected = false
            }
            refreshDevices()
        }
    }

    fun start() {
        if (isStarted) return
        isStarted = true

        audioManager.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))

        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        }
        ContextCompat.registerReceiver(
            context,
            btBroadcastReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )

        bindProfileProxies()
        probeRestrictedSystemProfiles()
        refreshDevices()
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false
        runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
        runCatching { context.unregisterReceiver(btBroadcastReceiver) }
        a2dpProxy?.let { runCatching { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.A2DP, it) } }
        headsetProxy?.let { runCatching { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HEADSET, it) } }
        leAudioProxy?.let { runCatching { bluetoothAdapter?.closeProfileProxy(BluetoothRoleEvaluator.PROFILE_LE_AUDIO, it) } }
        a2dpProxy = null
        headsetProxy = null
        leAudioProxy = null
        a2dpSinkProxyConnected = false
        hfpClientProxyConnected = false
    }

    fun bindProfileProxies() {
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled || !BluetoothPermissionHelper.hasBluetoothConnect(context)) return

        runCatching { adapter.getProfileProxy(context, profileListener, BluetoothProfile.A2DP) }
        runCatching { adapter.getProfileProxy(context, profileListener, BluetoothProfile.HEADSET) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                adapter.getProfileProxy(context, profileListener, BluetoothRoleEvaluator.PROFILE_LE_AUDIO)
            }
        }
    }

    fun probeRestrictedSystemProfiles() {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled || !BluetoothPermissionHelper.hasBluetoothConnect(context)) {
            a2dpSinkProxyConnected = false
            hfpClientProxyConnected = false
            refreshDevices()
            return
        }

        if (hasPrivilegedBtPermission()) {
            runCatching {
                adapter.getProfileProxy(context, profileListener, BluetoothRoleEvaluator.PROFILE_A2DP_SINK)
            }
            runCatching {
                adapter.getProfileProxy(context, profileListener, BluetoothRoleEvaluator.PROFILE_HEADSET_CLIENT)
            }
        } else {
            a2dpSinkProxyConnected = false
            hfpClientProxyConnected = false
        }
        refreshDevices()
    }

    @SuppressLint("MissingPermission")
    fun refreshDevices() {
        val adapter = bluetoothAdapter
        val btEnabled = adapter?.isEnabled == true
        val hasConnectPerm = BluetoothPermissionHelper.hasBluetoothConnect(context)
        val localAdapterAddress = if (btEnabled && hasConnectPerm) {
            runCatching { adapter?.address }.getOrNull()
        } else null

        val inputAudioDevices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val outputAudioDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val physInputs = mutableListOf<AudioEndpoint>()
        val physOutputs = mutableListOf<AudioEndpoint>()
        val extBtSources = mutableMapOf<String, AudioEndpoint>()
        val extBtOutputs = mutableMapOf<String, AudioEndpoint>()

        val connectedA2dpDevices = if (btEnabled && hasConnectPerm) {
            runCatching { a2dpProxy?.connectedDevices.orEmpty() }.getOrDefault(emptyList())
        } else emptyList()

        val connectedHeadsetDevices = if (btEnabled && hasConnectPerm) {
            runCatching { headsetProxy?.connectedDevices.orEmpty() }.getOrDefault(emptyList())
        } else emptyList()

        val connectedLeAudioDevices = if (btEnabled && hasConnectPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { leAudioProxy?.connectedDevices.orEmpty() }.getOrDefault(emptyList())
        } else emptyList()

        for (info in inputAudioDevices) {
            val channels = info.channelCounts.toList().ifEmpty { listOf(1) }
            val rates = info.sampleRates.toList().ifEmpty { listOf(48000) }
            val addr = getAudioDeviceAddressSafe(info)

            if (isPhysicalInputType(info.type)) {
                physInputs += AudioEndpoint(
                    id = "phys_in_${info.id}",
                    name = formatPhysicalInputName(info),
                    kind = EndpointKind.PHYSICAL_INPUT,
                    direction = EndpointDirection.INPUT,
                    audioDeviceId = info.id,
                    channelCounts = channels,
                    sampleRates = rates,
                    isConnected = true,
                    transportDescription = describePhysicalType(info.type)
                )
            } else if (isBluetoothAudioDeviceType(info.type)) {
                if (addr != null && addr == localAdapterAddress) continue
                val key = addr ?: "bt_in_${info.id}"
                val profiles = mapAudioTypeToProfiles(info.type)
                extBtSources[key] = AudioEndpoint(
                    id = "bt_src_$key",
                    name = info.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth-Mikrofon",
                    kind = EndpointKind.BLUETOOTH_EXTERNAL_SOURCE,
                    direction = EndpointDirection.INPUT,
                    audioDeviceId = info.id,
                    bluetoothAddress = addr,
                    supportedProfiles = profiles,
                    channelCounts = channels,
                    sampleRates = rates,
                    isConnected = true,
                    isAppBridge = false,
                    transportDescription = profiles.joinToString(" / ") { it.label }
                )
            }
        }

        for (info in outputAudioDevices) {
            val channels = info.channelCounts.toList().ifEmpty { listOf(2) }
            val rates = info.sampleRates.toList().ifEmpty { listOf(48000) }
            val addr = getAudioDeviceAddressSafe(info)

            if (isPhysicalOutputType(info.type)) {
                physOutputs += AudioEndpoint(
                    id = "phys_out_${info.id}",
                    name = formatPhysicalOutputName(info),
                    kind = EndpointKind.PHYSICAL_OUTPUT,
                    direction = EndpointDirection.OUTPUT,
                    audioDeviceId = info.id,
                    channelCounts = channels,
                    sampleRates = rates,
                    isConnected = true,
                    transportDescription = describePhysicalType(info.type)
                )
            } else if (isBluetoothAudioDeviceType(info.type)) {
                if (addr != null && addr == localAdapterAddress) continue
                val key = addr ?: "bt_out_${info.id}"
                val existing = extBtOutputs[key]
                val profiles = (existing?.supportedProfiles ?: emptySet()) + mapAudioTypeToProfiles(info.type)
                val preferredDeviceId = if (
                    info.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER) ||
                    existing == null
                ) info.id else existing.audioDeviceId

                extBtOutputs[key] = AudioEndpoint(
                    id = "bt_out_$key",
                    name = info.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth-Ausgabe",
                    kind = EndpointKind.BLUETOOTH_EXTERNAL_OUTPUT,
                    direction = EndpointDirection.OUTPUT,
                    audioDeviceId = preferredDeviceId,
                    bluetoothAddress = addr,
                    supportedProfiles = profiles,
                    channelCounts = channels,
                    sampleRates = rates,
                    isConnected = true,
                    isAppBridge = false,
                    transportDescription = profiles.joinToString(" / ") { it.label }
                )
            }
        }

        for (device in connectedHeadsetDevices) {
            if (device.address == localAdapterAddress) continue
            val key = device.address
            val deviceName = device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Headset ($key)"
            val existingSrc = extBtSources[key]
            val profiles = (existingSrc?.supportedProfiles ?: emptySet()) + BluetoothProfileType.HFP_SCO
            extBtSources[key] = (existingSrc ?: AudioEndpoint(
                id = "bt_src_$key",
                name = deviceName,
                kind = EndpointKind.BLUETOOTH_EXTERNAL_SOURCE,
                direction = EndpointDirection.INPUT,
                bluetoothAddress = key,
                channelCounts = listOf(1),
                sampleRates = listOf(16000, 8000),
                isConnected = true
            )).copy(
                name = deviceName,
                supportedProfiles = profiles,
                transportDescription = profiles.joinToString(" / ") { it.label }
            )
        }

        for (device in connectedA2dpDevices) {
            if (device.address == localAdapterAddress) continue
            val key = device.address
            val deviceName = device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Lautsprecher ($key)"
            val existingOut = extBtOutputs[key]
            val profiles = (existingOut?.supportedProfiles ?: emptySet()) + BluetoothProfileType.A2DP
            extBtOutputs[key] = (existingOut ?: AudioEndpoint(
                id = "bt_out_$key",
                name = deviceName,
                kind = EndpointKind.BLUETOOTH_EXTERNAL_OUTPUT,
                direction = EndpointDirection.OUTPUT,
                bluetoothAddress = key,
                channelCounts = listOf(2),
                sampleRates = listOf(48000, 44100),
                isConnected = true
            )).copy(
                name = deviceName,
                supportedProfiles = profiles,
                transportDescription = profiles.joinToString(" / ") { it.label }
            )
        }

        for (device in connectedLeAudioDevices) {
            if (device.address == localAdapterAddress) continue
            val key = device.address
            val existingOut = extBtOutputs[key]
            if (existingOut != null) {
                val profiles = existingOut.supportedProfiles + BluetoothProfileType.BLE_AUDIO
                extBtOutputs[key] = existingOut.copy(
                    supportedProfiles = profiles,
                    transportDescription = profiles.joinToString(" / ") { it.label }
                )
            }
        }

        val bonded = if (btEnabled && hasConnectPerm) {
            runCatching { adapter?.bondedDevices?.toList().orEmpty() }.getOrDefault(emptyList())
        } else emptyList()

        val supportedProfiles: Set<Int>? = if (btEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            buildSet<Int> {
                if (a2dpProxy != null) add(BluetoothRoleEvaluator.PROFILE_A2DP)
                if (headsetProxy != null) add(BluetoothRoleEvaluator.PROFILE_HEADSET)
                if (a2dpSinkProxyConnected) add(BluetoothRoleEvaluator.PROFILE_A2DP_SINK)
                if (hfpClientProxyConnected) add(BluetoothRoleEvaluator.PROFILE_HEADSET_CLIENT)
                val leAudioStatus = runCatching {
                    adapter?.isLeAudioSupported() ?: BluetoothStatusCodes.FEATURE_NOT_SUPPORTED
                }.getOrDefault(BluetoothStatusCodes.FEATURE_NOT_SUPPORTED)
                if (leAudioStatus == BluetoothStatusCodes.FEATURE_SUPPORTED || leAudioProxy != null) {
                    add(BluetoothRoleEvaluator.PROFILE_LE_AUDIO)
                }
            }
        } else null

        val probeInput = SystemBluetoothProbeInput(
            sdkInt = Build.VERSION.SDK_INT,
            bluetoothEnabled = btEnabled,
            hasConnectPermission = hasConnectPerm,
            hasPrivilegedPermission = hasPrivilegedBtPermission(),
            isAutomotiveDevice = context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE),
            supportsBleHardware = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE),
            adapterSupportedProfiles = supportedProfiles,
            a2dpSourceProxyConnected = a2dpProxy != null,
            headsetProxyConnected = headsetProxy != null,
            leAudioProxyConnected = leAudioProxy != null,
            a2dpSinkProxyConnected = a2dpSinkProxyConnected,
            hfpClientProxyConnected = hfpClientProxyConnected
        )

        val roleCapabilities = BluetoothRoleEvaluator.evaluate(probeInput)
        val speakerIdentity = BluetoothRoleEvaluator.buildSpeakerIdentity(roleCapabilities)
        val microphoneIdentity = BluetoothRoleEvaluator.buildMicrophoneIdentity(roleCapabilities)

        _inventory.value = DeviceInventorySnapshot(
            bluetoothEnabled = btEnabled,
            physicalInputs = physInputs.distinctBy { it.id },
            physicalOutputs = physOutputs.distinctBy { it.id },
            externalBluetoothSources = extBtSources.values.toList(),
            externalBluetoothOutputs = extBtOutputs.values.toList(),
            pairedBluetoothDevices = bonded,
            roleCapabilities = roleCapabilities,
            speakerIdentity = speakerIdentity,
            microphoneIdentity = microphoneIdentity,
            scoAudioConnected = scoConnected
        )
    }

    fun prepareBluetoothAudioRouting(input: AudioEndpoint, output: AudioEndpoint): Boolean {
        val needsSco = input.supportedProfiles.contains(BluetoothProfileType.HFP_SCO) ||
            output.supportedProfiles.contains(BluetoothProfileType.HFP_SCO)

        if (!needsSco) {
            clearBluetoothAudioRouting()
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val targetId = if (input.supportedProfiles.contains(BluetoothProfileType.HFP_SCO)) {
                input.audioDeviceId
            } else {
                output.audioDeviceId
            }
            val commDevice = audioManager.availableCommunicationDevices.firstOrNull {
                it.id == targetId || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
            if (commDevice != null) {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                audioManager.setCommunicationDevice(commDevice)
            }
        } else {
            @Suppress("DEPRECATION")
            run {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                audioManager.isBluetoothScoOn = true
                audioManager.startBluetoothSco()
            }
        }
        return true
    }

    fun clearBluetoothAudioRouting() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.clearCommunicationDevice() }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                audioManager.stopBluetoothSco()
                audioManager.isBluetoothScoOn = false
            }
        }
        runCatching { audioManager.mode = AudioManager.MODE_NORMAL }
    }

    private fun hasPrivilegedBtPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            "android.permission.BLUETOOTH_PRIVILEGED"
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun getAudioDeviceAddressSafe(info: AudioDeviceInfo): String? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.address.takeIf { it.isNotBlank() && it != "00:00:00:00:00:00" }
        } else null
    }

    private fun getParcelableDevice(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }

    private fun isPhysicalInputType(type: Int): Boolean {
        return when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_MIC,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> true
            else -> false
        }
    }

    private fun isPhysicalOutputType(type: Int): Boolean {
        return when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL,
            AudioDeviceInfo.TYPE_HDMI -> true
            else -> false
        }
    }

    private fun isBluetoothAudioDeviceType(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_BLE_HEADSET) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (type == AudioDeviceInfo.TYPE_BLE_SPEAKER || type == AudioDeviceInfo.TYPE_BLE_BROADCAST)
        ) {
            return true
        }
        return false
    }

    private fun mapAudioTypeToProfiles(type: Int): Set<BluetoothProfileType> {
        return when {
            type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> setOf(BluetoothProfileType.A2DP)
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> setOf(BluetoothProfileType.HFP_SCO)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_BLE_HEADSET ->
                setOf(BluetoothProfileType.BLE_AUDIO)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && type == AudioDeviceInfo.TYPE_BLE_SPEAKER ->
                setOf(BluetoothProfileType.BLE_AUDIO)
            else -> emptySet()
        }
    }

    private fun formatPhysicalInputName(info: AudioDeviceInfo): String {
        val product = info.productName?.toString()?.takeIf { it.isNotBlank() }
        return when (info.type) {
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Internes Mikrofon"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> product ?: "Kabel-Headset Mikrofon"
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET -> product ?: "USB-Audio Mikrofon"
            else -> product ?: describePhysicalType(info.type)
        }
    }

    private fun formatPhysicalOutputName(info: AudioDeviceInfo): String {
        val product = info.productName?.toString()?.takeIf { it.isNotBlank() }
        return when (info.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Geräte-Lautsprecher"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Telefon-Hörer"
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> product ?: "Kabel-Kopfhörer / Klinke"
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET -> product ?: "USB-Audio Ausgang"
            else -> product ?: describePhysicalType(info.type)
        }
    }

    private fun describePhysicalType(type: Int): String {
        return when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Integriertes Mikrofon"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Integrierter Lautsprecher"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Hörer-Kapsel"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "3,5mm Headset"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "3,5mm Kopfhörer"
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB-Audio Interface"
            AudioDeviceInfo.TYPE_HDMI -> "HDMI Audio"
            else -> "Physische Schnittstelle"
        }
    }
}
