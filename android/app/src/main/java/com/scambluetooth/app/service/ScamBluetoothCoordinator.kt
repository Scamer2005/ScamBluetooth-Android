package com.scambluetooth.app.service

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.os.Build
import com.scambluetooth.app.audio.EngineTopology
import com.scambluetooth.app.audio.NativeAudioEngine
import com.scambluetooth.app.bluetooth.AppToAppBridgeManager
import com.scambluetooth.app.bluetooth.BluetoothDeviceMonitor
import com.scambluetooth.app.bluetooth.BluetoothPermissionHelper
import com.scambluetooth.app.bluetooth.DeviceInventorySnapshot
import com.scambluetooth.app.bluetooth.HardwareConnectionEvent
import com.scambluetooth.app.data.SettingsRepository
import com.scambluetooth.app.domain.RoutingPolicyValidator
import com.scambluetooth.app.model.AppBridgeState
import com.scambluetooth.app.model.AppBridgeStatus
import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.AudioTelemetry
import com.scambluetooth.app.model.BluetoothProfileType
import com.scambluetooth.app.model.BridgeDirection
import com.scambluetooth.app.model.DisconnectBehavior
import com.scambluetooth.app.model.EndpointKind
import com.scambluetooth.app.model.PermissionStatus
import com.scambluetooth.app.model.RoutingMode
import com.scambluetooth.app.model.RoutingValidationResult
import com.scambluetooth.app.model.ServiceStatus
import com.scambluetooth.app.model.UserSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class ScamBluetoothState(
    val settings: UserSettings = UserSettings(),
    val permissions: PermissionStatus = PermissionStatus(),
    val inventory: DeviceInventorySnapshot = DeviceInventorySnapshot(),
    val selectedMode: RoutingMode = RoutingMode.PHYSICAL_TO_BLUETOOTH,
    val selectedInput: AudioEndpoint? = null,
    val selectedOutput: AudioEndpoint? = null,
    val availableInputsForMode: List<AudioEndpoint> = emptyList(),
    val availableOutputsForMode: List<AudioEndpoint> = emptyList(),
    val validation: RoutingValidationResult = RoutingValidationResult(isValid = false),
    val bridgeStatus: AppBridgeStatus = AppBridgeStatus(),
    val telemetry: AudioTelemetry = AudioTelemetry(),
    val serviceStatus: ServiceStatus = ServiceStatus.IDLE,
    val serviceRunning: Boolean = false,
    val errorMessage: String? = null,
    val statusBanner: String? = null,
    val pendingReconnectInputId: String? = null,
    val pendingReconnectOutputId: String? = null
)

class ScamBluetoothCoordinator(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settingsRepository = SettingsRepository(appContext)
    val audioEngine = NativeAudioEngine()
    val deviceMonitor = BluetoothDeviceMonitor(appContext)
    val bridgeManager = AppToAppBridgeManager(appContext, audioEngine)

    private val _state = MutableStateFlow(ScamBluetoothState())
    val state: StateFlow<ScamBluetoothState> = _state.asStateFlow()

    private var telemetryJob: Job? = null
    private var lastWantedInputId: String? = null
    private var lastWantedOutputId: String? = null
    private var isRoutingActiveFlag = false

    init {
        refreshPermissions()

        scope.launch {
            combine(
                settingsRepository.settingsFlow,
                deviceMonitor.inventory,
                bridgeManager.status
            ) { settings, inventory, bridge ->
                Triple(settings, inventory, bridge)
            }.collect { (settings, inventory, bridge) ->
                bridgeManager.configurePreferences(
                    direction = settings.bridgeDirection,
                    autoReconnect = settings.bridgeAutoReconnect,
                    lastPeerAddress = settings.bridgeLastPeerAddress
                )

                val mode = settings.lastRoutingMode
                val allInputs = buildList {
                    addAll(inventory.physicalInputs)
                    addAll(inventory.externalBluetoothSources)
                    if (mode == RoutingMode.APP_TO_APP_BRIDGE &&
                        settings.bridgeDirection == BridgeDirection.RECEIVE_FROM_PEER
                    ) {
                        add(bridgeManager.buildBridgeInputEndpoint())
                    }
                }
                val allOutputs = buildList {
                    addAll(inventory.physicalOutputs)
                    addAll(inventory.externalBluetoothOutputs)
                    if (mode == RoutingMode.APP_TO_APP_BRIDGE &&
                        settings.bridgeDirection == BridgeDirection.SEND_TO_PEER
                    ) {
                        add(bridgeManager.buildBridgeOutputEndpoint())
                    }
                }

                val allowedInputs = allInputs.filter {
                    RoutingPolicyValidator.isInputAllowedForMode(mode, it, settings.bridgeDirection)
                }
                val allowedOutputs = allOutputs.filter {
                    RoutingPolicyValidator.isOutputAllowedForMode(mode, it, settings.bridgeDirection)
                }

                val prefInId = settings.preferredInputByMode[mode]
                val prefOutId = settings.preferredOutputByMode[mode]

                val currentInId = _state.value.selectedInput?.id ?: prefInId
                val currentOutId = _state.value.selectedOutput?.id ?: prefOutId

                val resolvedIn = allowedInputs.firstOrNull { it.id == currentInId }
                    ?: allowedInputs.firstOrNull { it.isConnected }
                    ?: allowedInputs.firstOrNull()

                val resolvedOut = allowedOutputs.firstOrNull { it.id == currentOutId }
                    ?: allowedOutputs.firstOrNull { it.isConnected && it.id != resolvedIn?.id }
                    ?: allowedOutputs.firstOrNull()

                val validation = RoutingPolicyValidator.validate(
                    mode = mode,
                    input = resolvedIn,
                    output = resolvedOut,
                    bridgeDirection = settings.bridgeDirection
                )

                audioEngine.setGains(settings.inputGain, settings.outputGain)

                if (bridge.connectedPeerAddress != null &&
                    bridge.connectedPeerAddress != settings.bridgeLastPeerAddress
                ) {
                    scope.launch {
                        settingsRepository.setBridgeLastPeerAddress(bridge.connectedPeerAddress)
                    }
                }

                _state.value = _state.value.copy(
                    settings = settings,
                    inventory = inventory,
                    selectedMode = mode,
                    selectedInput = resolvedIn,
                    selectedOutput = resolvedOut,
                    availableInputsForMode = allowedInputs,
                    availableOutputsForMode = allowedOutputs,
                    validation = validation,
                    bridgeStatus = bridge
                )
            }
        }

        scope.launch {
            deviceMonitor.events.collect { event ->
                handleHardwareEvent(event)
            }
        }
    }

    fun refreshPermissions() {
        val perms = BluetoothPermissionHelper.getPermissionStatus(appContext)
        _state.value = _state.value.copy(permissions = perms)
        if (perms.bluetoothConnectGranted) {
            deviceMonitor.bindProfileProxies()
            deviceMonitor.probeRestrictedSystemProfiles()
            deviceMonitor.refreshDevices()
        }
    }

    fun startMonitoringServiceIfAllowed() {
        val perms = BluetoothPermissionHelper.getPermissionStatus(appContext)
        _state.value = _state.value.copy(permissions = perms)
        deviceMonitor.start()
        if (_state.value.settings.backgroundMonitoringEnabled && !_state.value.serviceRunning) {
            launchForegroundService(AudioRoutingForegroundService.ACTION_START_MONITORING)
        }
    }

    fun selectMode(mode: RoutingMode) {
        if (isRoutingActiveFlag) {
            stopRouting(userInitiated = true)
        }
        scope.launch {
            _state.value = _state.value.copy(
                selectedInput = null,
                selectedOutput = null,
                errorMessage = null,
                statusBanner = null
            )
            settingsRepository.setRoutingMode(mode)
        }
    }

    fun selectInput(endpoint: AudioEndpoint) {
        val mode = _state.value.selectedMode
        _state.value = _state.value.copy(selectedInput = endpoint, errorMessage = null)
        scope.launch {
            settingsRepository.setPreferredInput(mode, endpoint.id)
        }
        if (isRoutingActiveFlag) {
            restartRoutingWithCurrentSelection()
        }
    }

    fun selectOutput(endpoint: AudioEndpoint) {
        val mode = _state.value.selectedMode
        _state.value = _state.value.copy(selectedOutput = endpoint, errorMessage = null)
        scope.launch {
            settingsRepository.setPreferredOutput(mode, endpoint.id)
        }
        if (isRoutingActiveFlag) {
            restartRoutingWithCurrentSelection()
        }
    }

    fun setBridgeDirection(direction: BridgeDirection) {
        if (isRoutingActiveFlag && _state.value.selectedMode == RoutingMode.APP_TO_APP_BRIDGE) {
            stopRouting(userInitiated = true)
        }
        scope.launch {
            _state.value = _state.value.copy(selectedInput = null, selectedOutput = null)
            settingsRepository.setBridgeDirection(direction)
        }
    }

    fun toggleBridgeListening(enabled: Boolean) {
        if (enabled) {
            bridgeManager.startListening(_state.value.settings.bridgeDirection)
            if (_state.value.settings.backgroundMonitoringEnabled) {
                launchForegroundService(AudioRoutingForegroundService.ACTION_START_MONITORING)
            }
        } else {
            if (isRoutingActiveFlag && _state.value.selectedMode == RoutingMode.APP_TO_APP_BRIDGE) {
                stopRouting(userInitiated = true)
            }
            bridgeManager.stopBridge()
        }
    }

    fun connectBridgeToPeer(device: BluetoothDevice) {
        bridgeManager.connectToPeer(device, _state.value.settings.bridgeDirection)
        if (_state.value.settings.backgroundMonitoringEnabled) {
            launchForegroundService(AudioRoutingForegroundService.ACTION_START_MONITORING)
        }
    }

    fun startRouting(): Boolean {
        refreshPermissions()
        val current = _state.value
        if (!current.permissions.recordAudioGranted) {
            _state.value = current.copy(
                errorMessage = "Mikrofon-Berechtigung (RECORD_AUDIO) fehlt für die Audio-Verarbeitung."
            )
            return false
        }
        if (!current.validation.isValid) {
            _state.value = current.copy(
                errorMessage = current.validation.blockingReason
                    ?: "Die ausgewählte Audio-Konfiguration wird nicht unterstützt."
            )
            return false
        }

        val input = current.selectedInput ?: return false
        val output = current.selectedOutput ?: return false

        lastWantedInputId = input.id
        lastWantedOutputId = output.id

        launchForegroundService(AudioRoutingForegroundService.ACTION_START_ROUTING)
        return startEngineInternal(input, output, current.settings)
    }

    private fun restartRoutingWithCurrentSelection() {
        val current = _state.value
        val input = current.selectedInput
        val output = current.selectedOutput
        if (input == null || output == null || !current.validation.isValid) {
            stopRouting(userInitiated = false)
            _state.value = _state.value.copy(
                errorMessage = current.validation.blockingReason ?: "Ungültige Geräteauswahl."
            )
            return
        }
        lastWantedInputId = input.id
        lastWantedOutputId = output.id
        startEngineInternal(input, output, current.settings)
    }

    private fun startEngineInternal(
        input: AudioEndpoint,
        output: AudioEndpoint,
        settings: UserSettings
    ): Boolean {
        audioEngine.stop()
        val usesVoiceComm = deviceMonitor.prepareBluetoothAudioRouting(input, output)

        val inputIsBridge = input.kind == EndpointKind.BRIDGE_PEER_INPUT
        val outputIsBridge = output.kind == EndpointKind.BRIDGE_PEER_OUTPUT

        val topology = when {
            inputIsBridge && outputIsBridge -> EngineTopology.BRIDGE_TO_BRIDGE
            inputIsBridge -> EngineTopology.BRIDGE_TO_HARDWARE
            outputIsBridge -> EngineTopology.HARDWARE_TO_BRIDGE
            else -> EngineTopology.HARDWARE_TO_HARDWARE
        }

        val started = audioEngine.start(
            topology = topology,
            inputDeviceId = input.audioDeviceId,
            outputDeviceId = output.audioDeviceId,
            requestedSampleRate = settings.sampleRateOption.hz,
            burstMultiplier = settings.bufferPreset.burstMultiplier,
            preferExclusive = settings.preferExclusiveAudio,
            useVoiceCommunication = usesVoiceComm
        )

        if (!started) {
            deviceMonitor.clearBluetoothAudioRouting()
            isRoutingActiveFlag = false
            _state.value = _state.value.copy(
                serviceStatus = ServiceStatus.ERROR,
                errorMessage = "Audio-Engine konnte nicht gestartet werden (Stream-Öffnung durch Hardware abgelehnt)."
            )
            return false
        }

        audioEngine.setGains(settings.inputGain, settings.outputGain)
        isRoutingActiveFlag = true
        _state.value = _state.value.copy(
            serviceStatus = ServiceStatus.ROUTING_ACTIVE,
            errorMessage = null,
            statusBanner = null,
            pendingReconnectInputId = null,
            pendingReconnectOutputId = null
        )
        startTelemetryLoop()
        return true
    }

    fun stopRouting(userInitiated: Boolean = true) {
        isRoutingActiveFlag = false
        telemetryJob?.cancel()
        telemetryJob = null
        audioEngine.stop()
        deviceMonitor.clearBluetoothAudioRouting()

        if (userInitiated) {
            lastWantedInputId = null
            lastWantedOutputId = null
        }

        val nextStatus = if (_state.value.serviceRunning && _state.value.settings.backgroundMonitoringEnabled) {
            ServiceStatus.MONITORING_ONLY
        } else {
            ServiceStatus.IDLE
        }

        _state.value = _state.value.copy(
            serviceStatus = nextStatus,
            telemetry = AudioTelemetry(),
            pendingReconnectInputId = null,
            pendingReconnectOutputId = null
        )

        if (_state.value.serviceRunning && !_state.value.settings.backgroundMonitoringEnabled) {
            stopForegroundService()
        }
    }

    fun stopAllBackgroundServices() {
        stopRouting(userInitiated = true)
        bridgeManager.stopBridge()
        stopForegroundService()
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null, statusBanner = null)
    }

    fun onServiceStartedStateChanged(running: Boolean) {
        val nextStatus = when {
            isRoutingActiveFlag -> ServiceStatus.ROUTING_ACTIVE
            running -> ServiceStatus.MONITORING_ONLY
            else -> ServiceStatus.IDLE
        }
        _state.value = _state.value.copy(
            serviceRunning = running,
            serviceStatus = nextStatus
        )
    }

    private fun startTelemetryLoop() {
        telemetryJob?.cancel()
        telemetryJob = scope.launch {
            while (isActive && isRoutingActiveFlag) {
                val snap = audioEngine.getTelemetry()
                _state.value = _state.value.copy(telemetry = snap)

                if (snap.streamError || !snap.isRunning) {
                    handleUnexpectedStreamStop("Audiostream wurde durch das Gerät unterbrochen (Code ${snap.errorCode}).")
                    break
                }
                delay(50)
            }
        }
    }

    private fun handleHardwareEvent(event: HardwareConnectionEvent) {
        when (event) {
            is HardwareConnectionEvent.BluetoothAdapterToggled -> {
                if (!event.enabled) {
                    if (isRoutingActiveFlag) {
                        handleUnexpectedStreamStop("Bluetooth wurde deaktiviert.")
                    }
                    bridgeManager.stopBridge()
                }
            }

            is HardwareConnectionEvent.AudioBecomingNoisy -> {
                if (isRoutingActiveFlag && _state.value.selectedMode == RoutingMode.BLUETOOTH_TO_PHYSICAL) {
                    handleUnexpectedStreamStop("Audio-Ausgabegerät getrennt (Becoming Noisy).")
                }
            }

            is HardwareConnectionEvent.DeviceDisconnected -> {
                if (isRoutingActiveFlag) {
                    val activeIn = _state.value.selectedInput
                    val activeOut = _state.value.selectedOutput
                    val matchesActive =
                        (event.address != null && (activeIn?.bluetoothAddress == event.address || activeOut?.bluetoothAddress == event.address)) ||
                            (activeIn != null && !activeIn.isConnected) ||
                            (activeOut != null && !activeOut.isConnected)
                    if (matchesActive) {
                        val name = event.deviceName ?: "Bluetooth-Gerät"
                        handleUnexpectedStreamStop("Verbindung zu $name unterbrochen.")
                    }
                }
            }

            is HardwareConnectionEvent.DeviceReconnected -> {
                if (_state.value.settings.bridgeAutoReconnect &&
                    _state.value.bridgeStatus.enabled &&
                    _state.value.bridgeStatus.state == AppBridgeState.RECONNECTING
                ) {
                    bridgeManager.tryAutoReconnectLastPeer()
                }
                attemptAutoReconnectIfPending()
            }

            is HardwareConnectionEvent.ScoStateChanged -> {}
        }
    }

    private fun handleUnexpectedStreamStop(reason: String) {
        val behavior = _state.value.settings.disconnectBehavior
        val inId = lastWantedInputId
        val outId = lastWantedOutputId

        isRoutingActiveFlag = false
        telemetryJob?.cancel()
        telemetryJob = null
        audioEngine.stop()
        deviceMonitor.clearBluetoothAudioRouting()

        when (behavior) {
            DisconnectBehavior.STOP_IMMEDIATELY -> {
                lastWantedInputId = null
                lastWantedOutputId = null
                _state.value = _state.value.copy(
                    serviceStatus = ServiceStatus.ERROR,
                    telemetry = AudioTelemetry(),
                    errorMessage = reason
                )
            }

            DisconnectBehavior.PAUSE_AND_WAIT -> {
                _state.value = _state.value.copy(
                    serviceStatus = ServiceStatus.MONITORING_ONLY,
                    telemetry = AudioTelemetry(),
                    statusBanner = "$reason Übertragung pausiert."
                )
            }

            DisconnectBehavior.AUTO_RECONNECT -> {
                _state.value = _state.value.copy(
                    serviceStatus = ServiceStatus.RECONNECTING,
                    telemetry = AudioTelemetry(),
                    pendingReconnectInputId = inId,
                    pendingReconnectOutputId = outId,
                    statusBanner = "$reason Warte auf Wiederverbindung..."
                )
                scope.launch {
                    delay(1200)
                    attemptAutoReconnectIfPending()
                }
            }
        }
    }

    private fun attemptAutoReconnectIfPending() {
        val current = _state.value
        if (current.serviceStatus != ServiceStatus.RECONNECTING) return
        val wantedInId = current.pendingReconnectInputId ?: return
        val wantedOutId = current.pendingReconnectOutputId ?: return

        val inEp = current.availableInputsForMode.firstOrNull { it.id == wantedInId && it.isConnected }
        val outEp = current.availableOutputsForMode.firstOrNull { it.id == wantedOutId && it.isConnected }

        if (inEp != null && outEp != null) {
            val validation = RoutingPolicyValidator.validate(
                mode = current.selectedMode,
                input = inEp,
                output = outEp,
                bridgeDirection = current.settings.bridgeDirection
            )
            if (validation.isValid) {
                scope.launch {
                    val settings = settingsRepository.settingsFlow.first()
                    startEngineInternal(inEp, outEp, settings)
                }
            }
        }
    }

    private fun launchForegroundService(action: String) {
        val intent = Intent(appContext, AudioRoutingForegroundService::class.java).apply {
            this.action = action
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
        }
    }

    private fun stopForegroundService() {
        val intent = Intent(appContext, AudioRoutingForegroundService::class.java).apply {
            action = AudioRoutingForegroundService.ACTION_STOP_SERVICE
        }
        runCatching { appContext.startService(intent) }
    }
}
