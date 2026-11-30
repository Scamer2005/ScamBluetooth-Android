package com.scambluetooth.app.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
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
import com.scambluetooth.app.model.EndpointDirection
import com.scambluetooth.app.model.EndpointKind
import com.scambluetooth.app.model.OsProfileSupportState
import com.scambluetooth.app.model.SppBridgeState
import com.scambluetooth.app.model.VirtualIdentityStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DeviceInventorySnapshot(
    val bluetoothEnabled: Boolean = false,
    val physicalInputs: List<AudioEndpoint> = emptyList(),
    val physicalOutputs: List<AudioEndpoint> = emptyList(),
    val externalBluetoothSources: List<AudioEndpoint> = emptyList(),
    val externalBluetoothOutputs: List<AudioEndpoint> = emptyList(),
    val pairedBluetoothDevices: List<BluetoothDevice> = emptyList(),
    val virtualSpeakerEndpoint: AudioEndpoint? = null,
    val virtualMicrophoneEndpoint: AudioEndpoint? = null,
    val scoAudioConnected: Boolean = false
) {
    val allInputs: List<AudioEndpoint>
        get() = buildList {
            addAll(physicalInputs)
            addAll(externalBluetoothSources)
            virtualSpeakerEndpoint?.let { add(it) }
        }

    val allOutputs: List<AudioEndpoint>
        get() = buildList {
            addAll(physicalOutputs)
            addAll(externalBluetoothOutputs)
            virtualMicrophoneEndpoint?.let { add(it) }
        }
}

sealed class HardwareConnectionEvent {
    data class DeviceDisconnected(val deviceName: String?, val address: String?) : HardwareConnectionEvent()
    data class DeviceReconnected(val deviceName: String?, val address: String?) : HardwareConnectionEvent()
    data object AudioBecomingNoisy : HardwareConnectionEvent()
    data class BluetoothAdapterToggled(val enabled: Boolean) : HardwareConnectionEvent()
    data class ScoStateChanged(val connected: Boolean) : HardwareConnectionEvent()
}

class BluetoothDeviceMonitor(private val context: Context) {

    companion object {
        const val VIRTUAL_SPEAKER_ID = "virtual_scambt_speaker"
        const val VIRTUAL_MICROPHONE_ID = "virtual_scambt_microphone"
        private const val PROFILE_A2DP_SINK = 11
        private const val PROFILE_HEADSET_CLIENT = 16
        private const val PROFILE_LE_AUDIO = 22
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _inventory = MutableStateFlow(DeviceInventorySnapshot())
    val inventory: StateFlow<DeviceInventorySnapshot> = _inventory.asStateFlow()

    private val _events = MutableSharedFlow<HardwareConnectionEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<HardwareConnectionEvent> = _events.asSharedFlow()

    private val _a2dpSinkSupport = MutableStateFlow(OsProfileSupportState.UNKNOWN)
    val a2dpSinkSupport: StateFlow<OsProfileSupportState> = _a2dpSinkSupport.asStateFlow()

    private val _hfpClientSupport = MutableStateFlow(OsProfileSupportState.UNKNOWN)
    val hfpClientSupport: StateFlow<OsProfileSupportState> = _hfpClientSupport.asStateFlow()

    private var a2dpProxy: BluetoothA2dp? = null
    private var headsetProxy: BluetoothHeadset? = null
    private var leAudioProxy: BluetoothProfile? = null
    private var scoConnected: Boolean = false
    private var isStarted = false

    private var latestSpeakerVirtualStatus = VirtualIdentityStatus(
        isSpeakerIdentity = true,
        title = "ScamBluetooth Speaker",
        roleDescription = "Empfängt Audio von einem externen Gerät"
    )
    private var latestMicVirtualStatus = VirtualIdentityStatus(
        isSpeakerIdentity = false,
        title = "ScamBluetooth Microphone",
        roleDescription = "Sendet Audio an ein externes Gerät"
    )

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
                    }
                    refreshDevices()
                }

                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device = getParcelableDevice(intent)
                    val name = if (BluetoothPermissionHelper.hasBluetoothConnect(context)) {
                        device?.name
                    } else null
                    _events.tryEmit(HardwareConnectionEvent.DeviceReconnected(name, device?.address))
                    refreshDevices()
                }

                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device = getParcelableDevice(intent)
                    val name = if (BluetoothPermissionHelper.hasBluetoothConnect(context)) {
                        device?.name
                    } else null
                    _events.tryEmit(HardwareConnectionEvent.DeviceDisconnected(name, device?.address))
                    refreshDevices()
                }

                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    val device = getParcelableDevice(intent)
                    val name = if (BluetoothPermissionHelper.hasBluetoothConnect(context)) {
                        device?.name
                    } else null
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
                PROFILE_LE_AUDIO -> leAudioProxy = proxy
                PROFILE_A2DP_SINK -> {
                    _a2dpSinkSupport.value = if (hasPrivilegedBtPermission()) {
                        OsProfileSupportState.SUPPORTED
                    } else {
                        OsProfileSupportState.BLOCKED_NO_SYSTEM_PRIVILEGE
                    }
                    proxy?.let { bluetoothAdapter?.closeProfileProxy(PROFILE_A2DP_SINK, it) }
                }
                PROFILE_HEADSET_CLIENT -> {
                    _hfpClientSupport.value = if (hasPrivilegedBtPermission()) {
                        OsProfileSupportState.SUPPORTED
                    } else {
                        OsProfileSupportState.BLOCKED_NO_SYSTEM_PRIVILEGE
                    }
                    proxy?.let { bluetoothAdapter?.closeProfileProxy(PROFILE_HEADSET_CLIENT, it) }
                }
            }
            refreshDevices()
        }

        override fun onServiceDisconnected(profile: Int) {
            when (profile) {
                BluetoothProfile.A2DP -> a2dpProxy = null
                BluetoothProfile.HEADSET -> headsetProxy = null
                PROFILE_LE_AUDIO -> leAudioProxy = null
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
        leAudioProxy?.let { runCatching { bluetoothAdapter?.closeProfileProxy(PROFILE_LE_AUDIO, it) } }
        a2dpProxy = null
        headsetProxy = null
        leAudioProxy = null
    }

    fun updateVirtualIdentityStatuses(
        speaker: VirtualIdentityStatus,
        microphone: VirtualIdentityStatus
    ) {
        latestSpeakerVirtualStatus = speaker
        latestMicVirtualStatus = microphone
        refreshDevices()
    }

    fun bindProfileProxies() {
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled || !BluetoothPermissionHelper.hasBluetoothConnect(context)) return

        runCatching { adapter.getProfileProxy(context, profileListener, BluetoothProfile.A2DP) }
        runCatching { adapter.getProfileProxy(context, profileListener, BluetoothProfile.HEADSET) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { adapter.getProfileProxy(context, profileListener, PROFILE_LE_AUDIO) }
        }
    }

    fun probeRestrictedSystemProfiles() {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _a2dpSinkSupport.value = OsProfileSupportState.ADAPTER_DISABLED
            _hfpClientSupport.value = OsProfileSupportState.ADAPTER_DISABLED
            return
        }

        if (!hasPrivilegedBtPermission()) {
            val a2dpBound = runCatching {
                adapter.getProfileProxy(context, profileListener, PROFILE_A2DP_SINK)
            }.getOrDefault(false)
            val hfpClientBound = runCatching {
                adapter.getProfileProxy(context, profileListener, PROFILE_HEADSET_CLIENT)
            }.getOrDefault(false)

            if (!a2dpBound) {
                _a2dpSinkSupport.value = OsProfileSupportState.BLOCKED_NO_SYSTEM_PRIVILEGE
            }
            if (!hfpClientBound) {
                _hfpClientSupport.value = OsProfileSupportState.BLOCKED_NO_SYSTEM_PRIVILEGE
            }

            scope.launch {
                delay(1200)
                if (_a2dpSinkSupport.value == OsProfileSupportState.UNKNOWN) {
                    _a2dpSinkSupport.value = OsProfileSupportState.BLOCKED_NO_SYSTEM_PRIVILEGE
                }
                if (_hfpClientSupport.value == OsProfileSupportState.UNKNOWN) {
                    _hfpClientSupport.value = OsProfileSupportState.BLOCKED_NO_SYSTEM_PRIVILEGE
                }
            }
        }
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
                    isOwnVirtualIdentity = false,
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
                    isOwnVirtualIdentity = false,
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

        val virtualSpeakerConnected =
            latestSpeakerVirtualStatus.enabled && latestSpeakerVirtualStatus.sppState == SppBridgeState.CONNECTED
        val speakerUnavailability = when {
            !btEnabled -> "Bluetooth ist deaktiviert."
            !latestSpeakerVirtualStatus.enabled ->
                "Aktiviere \"ScamBluetooth Speaker\" oben auf dem Dashboard (SPP-Bridge)."
            latestSpeakerVirtualStatus.sppState != SppBridgeState.CONNECTED ->
                "Warte auf gekoppelte Gegenstelle über ScamBluetooth Speaker (SPP RFCOMM)."
            else -> null
        }

        val virtualSpeaker = AudioEndpoint(
            id = VIRTUAL_SPEAKER_ID,
            name = "ScamBluetooth Speaker (Virtueller Empfänger)",
            kind = EndpointKind.VIRTUAL_SCAMBT_SPEAKER,
            direction = EndpointDirection.INPUT,
            bluetoothAddress = latestSpeakerVirtualStatus.connectedPeerAddress,
            supportedProfiles = setOf(BluetoothProfileType.SPP_BRIDGE),
            channelCounts = listOf(2, 1),
            sampleRates = listOf(48000, 44100),
            isConnected = virtualSpeakerConnected,
            isOwnVirtualIdentity = true,
            transportDescription = if (virtualSpeakerConnected) {
                "SPP-Bridge verbunden mit ${latestSpeakerVirtualStatus.connectedPeerName ?: "Gegenstelle"}"
            } else {
                "SPP-Bridge (A2DP Sink ohne Root gesperrt)"
            },
            unavailabilityReason = speakerUnavailability
        )

        val virtualMicConnected =
            latestMicVirtualStatus.enabled && latestMicVirtualStatus.sppState == SppBridgeState.CONNECTED
        val micUnavailability = when {
            !btEnabled -> "Bluetooth ist deaktiviert."
            !latestMicVirtualStatus.enabled ->
                "Aktiviere \"ScamBluetooth Microphone\" oben auf dem Dashboard (SPP-Bridge)."
            latestMicVirtualStatus.sppState != SppBridgeState.CONNECTED ->
                "Warte auf gekoppelte Gegenstelle über ScamBluetooth Microphone (SPP RFCOMM)."
            else -> null
        }

        val virtualMicrophone = AudioEndpoint(
            id = VIRTUAL_MICROPHONE_ID,
            name = "ScamBluetooth Microphone (Virtueller Sender)",
            kind = EndpointKind.VIRTUAL_SCAMBT_MICROPHONE,
            direction = EndpointDirection.OUTPUT,
            bluetoothAddress = latestMicVirtualStatus.connectedPeerAddress,
            supportedProfiles = setOf(BluetoothProfileType.SPP_BRIDGE),
            channelCounts = listOf(2, 1),
            sampleRates = listOf(48000, 44100),
            isConnected = virtualMicConnected,
            isOwnVirtualIdentity = true,
            transportDescription = if (virtualMicConnected) {
                "SPP-Bridge verbunden mit ${latestMicVirtualStatus.connectedPeerName ?: "Gegenstelle"}"
            } else {
                "SPP-Bridge (HFP Client ohne Root gesperrt)"
            },
            unavailabilityReason = micUnavailability
        )

        val bonded = if (btEnabled && hasConnectPerm) {
            runCatching { adapter?.bondedDevices?.toList().orEmpty() }.getOrDefault(emptyList())
        } else emptyList()

        _inventory.value = DeviceInventorySnapshot(
            bluetoothEnabled = btEnabled,
            physicalInputs = physInputs.distinctBy { it.id },
            physicalOutputs = physOutputs.distinctBy { it.id },
            externalBluetoothSources = extBtSources.values.toList(),
            externalBluetoothOutputs = extBtOutputs.values.toList(),
            pairedBluetoothDevices = bonded,
            virtualSpeakerEndpoint = virtualSpeaker,
            virtualMicrophoneEndpoint = virtualMicrophone,
            scoAudioConnected = scoConnected
        )
    }

    fun prepareBluetoothAudioRouting(input: AudioEndpoint, output: AudioEndpoint) {
        val needsSco = input.supportedProfiles.contains(BluetoothProfileType.HFP_SCO) ||
            output.supportedProfiles.contains(BluetoothProfileType.HFP_SCO)

        if (!needsSco) {
            clearBluetoothAudioRouting()
            return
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
