package com.scambluetooth.app.model

enum class RoutingMode(
    val title: String,
    val shortTitle: String,
    val description: String
) {
    BLUETOOTH_TO_PHYSICAL(
        title = "Bluetooth → Physisch",
        shortTitle = "BT → Physisch",
        description = "Leitet Audio von einem externen Bluetooth-Gerät (HFP Audio Gateway / BLE Audio) auf einen physischen Ausgang."
    ),
    BLUETOOTH_TO_BLUETOOTH(
        title = "Bluetooth → Bluetooth",
        shortTitle = "BT → BT",
        description = "Leitet Audio zwischen zwei getrennten, kompatiblen Bluetooth-Audiogeräten weiter (z. B. BLE Audio)."
    ),
    PHYSICAL_TO_BLUETOOTH(
        title = "Physisch → Bluetooth",
        shortTitle = "Physisch → BT",
        description = "Nimmt über ein physisches Mikrofon oder USB-Interface auf und sendet per A2DP Source, HFP oder BLE Audio an Bluetooth."
    ),
    APP_TO_APP_BRIDGE(
        title = "App-to-App-Bridge",
        shortTitle = "App-Bridge",
        description = "Eigene RFCOMM-Datenverbindung zwischen zwei ScamBluetooth-Installationen (kein Standard-A2DP/HFP-Audioprofil)."
    )
}

enum class EndpointDirection {
    INPUT,
    OUTPUT
}

enum class EndpointKind {
    PHYSICAL_INPUT,
    PHYSICAL_OUTPUT,
    BLUETOOTH_EXTERNAL_SOURCE,
    BLUETOOTH_EXTERNAL_OUTPUT,
    BRIDGE_PEER_INPUT,
    BRIDGE_PEER_OUTPUT
}

enum class BluetoothProfileType(val label: String) {
    A2DP("A2DP Source"),
    HFP_SCO("HFP/SCO"),
    BLE_AUDIO("BLE Audio"),
    APP_BRIDGE_RFCOMM("RFCOMM App-Bridge")
}

data class AudioEndpoint(
    val id: String,
    val name: String,
    val kind: EndpointKind,
    val direction: EndpointDirection,
    val audioDeviceId: Int = -1,
    val bluetoothAddress: String? = null,
    val supportedProfiles: Set<BluetoothProfileType> = emptySet(),
    val channelCounts: List<Int> = listOf(1, 2),
    val sampleRates: List<Int> = listOf(48000),
    val isConnected: Boolean = false,
    val isAppBridge: Boolean = false,
    val transportDescription: String = "",
    val unavailabilityReason: String? = null
) {
    val isBluetooth: Boolean
        get() = kind == EndpointKind.BLUETOOTH_EXTERNAL_SOURCE ||
            kind == EndpointKind.BLUETOOTH_EXTERNAL_OUTPUT

    val isPhysical: Boolean
        get() = kind == EndpointKind.PHYSICAL_INPUT || kind == EndpointKind.PHYSICAL_OUTPUT
}

enum class BluetoothRole(val title: String, val directionLabel: String) {
    A2DP_SOURCE("A2DP Source", "Android → Bluetooth-Lautsprecher"),
    A2DP_SINK("A2DP Sink", "Fremdes Gerät → Android (Lautsprecher-Rolle)"),
    HFP_AUDIO_GATEWAY("HFP Audio Gateway", "Android ↔ Bluetooth-Headset"),
    HFP_HANDS_FREE("HFP Hands-Free", "Android als Bluetooth-Freisprecheinrichtung / Mikrofon"),
    LE_AUDIO("BLE Audio (LE Audio)", "Bidirektionales Low-Energy-Audio (Android 13+)")
}

enum class RoleAvailability(val label: String) {
    AVAILABLE("Verfügbar"),
    SYSTEM_PRIVILEGE_REQUIRED("Systemrechte erforderlich"),
    HARDWARE_OR_OS_UNSUPPORTED("Vom Gerät/OS nicht unterstützt"),
    BLUETOOTH_DISABLED("Bluetooth deaktiviert"),
    PERMISSION_MISSING("Berechtigung fehlt")
}

data class BluetoothRoleCapability(
    val role: BluetoothRole,
    val availability: RoleAvailability,
    val isPublicApiAccessible: Boolean,
    val isDeviceDependent: Boolean,
    val isActiveNow: Boolean = false,
    val summary: String,
    val technicalReason: String
)

data class VirtualIdentityStatus(
    val isSpeakerIdentity: Boolean,
    val title: String,
    val mappedRole: BluetoothRole,
    val roleDescription: String,
    val availability: RoleAvailability = RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED,
    val canToggle: Boolean = false,
    val enabled: Boolean = false,
    val reasonTitle: String = "Systemprüfung läuft...",
    val reasonDetails: String = ""
)

enum class BridgeDirection(val label: String, val subtitle: String) {
    RECEIVE_FROM_PEER("Empfangen → Lokal ausgeben", "Empfängt Audio von einer anderen ScamBluetooth-App und gibt es hier aus."),
    SEND_TO_PEER("Lokal aufnehmen → Senden", "Nimmt Audio hier auf und sendet es an eine andere ScamBluetooth-App.")
}

enum class AppBridgeState(val label: String) {
    INACTIVE("Inaktiv"),
    LISTENING("Empfangsbereit"),
    CONNECTING("Verbinde..."),
    CONNECTED("Verbunden"),
    RECONNECTING("Wiederverbindung..."),
    ERROR("Verbindungsfehler")
}

data class AppBridgeStatus(
    val direction: BridgeDirection = BridgeDirection.RECEIVE_FROM_PEER,
    val state: AppBridgeState = AppBridgeState.INACTIVE,
    val enabled: Boolean = false,
    val connectedPeerName: String? = null,
    val connectedPeerAddress: String? = null,
    val lastPeerAddress: String? = null,
    val packetsTransferred: Long = 0L,
    val lastError: String? = null
)

data class RoutingValidationResult(
    val isValid: Boolean,
    val blockingReason: String? = null,
    val warningMessage: String? = null
)

enum class DisconnectBehavior(val label: String, val description: String) {
    AUTO_RECONNECT("Automatisch neu verbinden", "Überwacht das Gerät und stellt das Routing nach Wiederverbindung her."),
    PAUSE_AND_WAIT("Pausieren & warten", "Stoppt den Audiostream sauber und wartet auf manuelle oder erneute Verbindung."),
    STOP_IMMEDIATELY("Sofort stoppen", "Beendet das Routing unmittelbar bei jedem Verbindungsverlust.")
}

enum class BufferPreset(
    val label: String,
    val burstMultiplier: Int,
    val hint: String
) {
    ULTRA_LOW("Ultra-Low (2 Bursts)", 2, "Minimale Latenz, benötigt stabile Hardware"),
    LOW("Low (4 Bursts)", 4, "Empfohlen für geringste Verzögerung im Alltag"),
    BALANCED("Ausgewogen (8 Bursts)", 8, "Hohe Stabilität bei Bluetooth-Audio"),
    STABLE("Stabil (16 Bursts)", 16, "Maximaler Schutz gegen Aussetzer & XRuns")
}

enum class SampleRateOption(val label: String, val hz: Int) {
    AUTO("Automatisch (Hardware)", 0),
    RATE_48000("48.000 Hz", 48000),
    RATE_44100("44.100 Hz", 44100),
    RATE_16000("16.000 Hz (SCO)", 16000)
}

enum class ServiceStatus(val label: String) {
    IDLE("Inaktiv"),
    MONITORING_ONLY("Bluetooth-Überwachung aktiv"),
    ROUTING_ACTIVE("Audio-Routing aktiv"),
    RECONNECTING("Wiederverbindung läuft..."),
    ERROR("Fehler")
}

data class AudioTelemetry(
    val isRunning: Boolean = false,
    val streamError: Boolean = false,
    val errorCode: Int = 0,
    val inputRmsDb: Double = -90.0,
    val inputPeakDb: Double = -90.0,
    val outputRmsDb: Double = -90.0,
    val outputPeakDb: Double = -90.0,
    val latencyMs: Double = 0.0,
    val isLatencyMeasured: Boolean = false,
    val xrunCount: Long = 0L,
    val actualSampleRate: Int = 48000,
    val inputChannels: Int = 1,
    val outputChannels: Int = 2,
    val bufferFrames: Int = 0,
    val audioApiLabel: String = "Inaktiv",
    val internalInputBusName: String = "ScamBluetooth Input",
    val internalOutputBusName: String = "ScamBluetooth Output"
)

data class PermissionStatus(
    val recordAudioGranted: Boolean = false,
    val bluetoothConnectGranted: Boolean = false,
    val bluetoothScanGranted: Boolean = false,
    val bluetoothAdvertiseGranted: Boolean = true,
    val notificationsGranted: Boolean = true,
    val batteryOptimizationIgnored: Boolean = false
) {
    val allRequiredGranted: Boolean
        get() = recordAudioGranted && bluetoothConnectGranted && bluetoothScanGranted
}

data class UserSettings(
    val lastRoutingMode: RoutingMode = RoutingMode.PHYSICAL_TO_BLUETOOTH,
    val preferredInputByMode: Map<RoutingMode, String> = emptyMap(),
    val preferredOutputByMode: Map<RoutingMode, String> = emptyMap(),
    val bridgeDirection: BridgeDirection = BridgeDirection.RECEIVE_FROM_PEER,
    val bridgeAutoReconnect: Boolean = true,
    val bridgeLastPeerAddress: String? = null,
    val sampleRateOption: SampleRateOption = SampleRateOption.AUTO,
    val bufferPreset: BufferPreset = BufferPreset.LOW,
    val preferExclusiveAudio: Boolean = true,
    val inputGain: Float = 1.0f,
    val outputGain: Float = 1.0f,
    val disconnectBehavior: DisconnectBehavior = DisconnectBehavior.AUTO_RECONNECT,
    val backgroundMonitoringEnabled: Boolean = true,
    val autoStartOnBoot: Boolean = false,
    val showTelemetryInNotification: Boolean = true,
    val keepScreenOn: Boolean = false,
    val compactMeters: Boolean = false,
    val showTechnicalDiagnostics: Boolean = true,
    val onboardingDismissed: Boolean = false
)
