package com.scambluetooth.app.model

enum class RoutingMode(
    val title: String,
    val shortTitle: String,
    val description: String
) {
    BLUETOOTH_TO_PHYSICAL(
        title = "Bluetooth → Physisch",
        shortTitle = "BT → Physisch",
        description = "Empfängt Bluetooth-Audio (HFP/BLE oder ScamBluetooth Speaker) und gibt es über physische Hardware aus."
    ),
    BLUETOOTH_TO_BLUETOOTH(
        title = "Bluetooth → Bluetooth",
        shortTitle = "BT → BT",
        description = "Leitet Audio zwischen zwei getrennten Bluetooth-Endpunkten weiter (z. B. SPP-Bridge zu A2DP-Lautsprecher)."
    ),
    PHYSICAL_TO_BLUETOOTH(
        title = "Physisch → Bluetooth",
        shortTitle = "Physisch → BT",
        description = "Nimmt über ein physisches Mikrofon oder USB-Interface auf und sendet an Bluetooth-Ausgabe oder ScamBluetooth Microphone."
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
    VIRTUAL_SCAMBT_SPEAKER,
    VIRTUAL_SCAMBT_MICROPHONE
}

enum class BluetoothProfileType(val label: String) {
    A2DP("A2DP"),
    HFP_SCO("HFP/SCO"),
    BLE_AUDIO("BLE Audio"),
    SPP_BRIDGE("SPP RFCOMM Bridge"),
    A2DP_SINK_SYSTEM("A2DP Sink (System)"),
    HFP_CLIENT_SYSTEM("HFP Client (System)")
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
    val isOwnVirtualIdentity: Boolean = false,
    val transportDescription: String = "",
    val unavailabilityReason: String? = null
) {
    val isBluetooth: Boolean
        get() = kind == EndpointKind.BLUETOOTH_EXTERNAL_SOURCE ||
            kind == EndpointKind.BLUETOOTH_EXTERNAL_OUTPUT ||
            kind == EndpointKind.VIRTUAL_SCAMBT_SPEAKER ||
            kind == EndpointKind.VIRTUAL_SCAMBT_MICROPHONE

    val isPhysical: Boolean
        get() = kind == EndpointKind.PHYSICAL_INPUT || kind == EndpointKind.PHYSICAL_OUTPUT
}

enum class OsProfileSupportState(val label: String) {
    SUPPORTED("Systemprofil verfügbar"),
    BLOCKED_NO_SYSTEM_PRIVILEGE("Vom Android-OS ohne Root gesperrt"),
    ADAPTER_DISABLED("Bluetooth deaktiviert"),
    UNKNOWN("Wird geprüft...")
}

enum class SppBridgeState(val label: String) {
    INACTIVE("Deaktiviert"),
    LISTENING("Wartet auf Gegenstelle"),
    CONNECTING("Verbinde..."),
    CONNECTED("Verbunden"),
    ERROR("Verbindungsfehler")
}

data class VirtualIdentityStatus(
    val isSpeakerIdentity: Boolean,
    val title: String,
    val roleDescription: String,
    val enabled: Boolean = false,
    val osNativeSupport: OsProfileSupportState = OsProfileSupportState.UNKNOWN,
    val osSupportDetails: String = "",
    val sppState: SppBridgeState = SppBridgeState.INACTIVE,
    val connectedPeerName: String? = null,
    val connectedPeerAddress: String? = null,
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
    val audioApiLabel: String = "AAudio",
    val internalInputBusName: String = "ScamBluetooth Input",
    val internalOutputBusName: String = "ScamBluetooth Output"
)

data class PermissionStatus(
    val recordAudioGranted: Boolean = false,
    val bluetoothConnectGranted: Boolean = false,
    val bluetoothScanGranted: Boolean = false,
    val bluetoothAdvertiseGranted: Boolean = false,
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
