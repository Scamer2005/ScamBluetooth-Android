package com.scambluetooth.app.bluetooth

import com.scambluetooth.app.model.BluetoothRole
import com.scambluetooth.app.model.BluetoothRoleCapability
import com.scambluetooth.app.model.RoleAvailability
import com.scambluetooth.app.model.VirtualIdentityStatus

data class SystemBluetoothProbeInput(
    val sdkInt: Int,
    val bluetoothEnabled: Boolean,
    val hasConnectPermission: Boolean,
    val hasPrivilegedPermission: Boolean,
    val isAutomotiveDevice: Boolean,
    val supportsBleHardware: Boolean,
    val adapterSupportedProfiles: Set<Int>?,
    val a2dpSourceProxyConnected: Boolean,
    val headsetProxyConnected: Boolean,
    val leAudioProxyConnected: Boolean,
    val a2dpSinkProxyConnected: Boolean,
    val hfpClientProxyConnected: Boolean
)

object BluetoothRoleEvaluator {

    const val PROFILE_HEADSET = 1
    const val PROFILE_A2DP = 2
    const val PROFILE_A2DP_SINK = 11
    const val PROFILE_HEADSET_CLIENT = 16
    const val PROFILE_LE_AUDIO = 22

    fun evaluate(probe: SystemBluetoothProbeInput): List<BluetoothRoleCapability> {
        val a2dpSource = evaluateA2dpSource(probe)
        val a2dpSink = evaluateA2dpSink(probe)
        val hfpAg = evaluateHfpAudioGateway(probe)
        val hfpHf = evaluateHfpHandsFree(probe)
        val leAudio = evaluateLeAudio(probe)
        return listOf(a2dpSource, a2dpSink, hfpAg, hfpHf, leAudio)
    }

    fun buildSpeakerIdentity(capabilities: List<BluetoothRoleCapability>): VirtualIdentityStatus {
        val sinkCap = capabilities.first { it.role == BluetoothRole.A2DP_SINK }
        return VirtualIdentityStatus(
            isSpeakerIdentity = true,
            title = "ScamBluetooth Speaker",
            mappedRole = BluetoothRole.A2DP_SINK,
            roleDescription = "Empfängt Audio von PC, TV oder Smartphone als Bluetooth-Lautsprecher (A2DP Sink).",
            availability = sinkCap.availability,
            canToggle = sinkCap.availability == RoleAvailability.AVAILABLE,
            enabled = sinkCap.isActiveNow,
            reasonTitle = sinkCap.availability.label,
            reasonDetails = sinkCap.technicalReason
        )
    }

    fun buildMicrophoneIdentity(capabilities: List<BluetoothRoleCapability>): VirtualIdentityStatus {
        val hfCap = capabilities.first { it.role == BluetoothRole.HFP_HANDS_FREE }
        return VirtualIdentityStatus(
            isSpeakerIdentity = false,
            title = "ScamBluetooth Microphone",
            mappedRole = BluetoothRole.HFP_HANDS_FREE,
            roleDescription = "Stellt Android als Bluetooth-Mikrofon / Freisprecheinrichtung bereit (HFP Hands-Free).",
            availability = hfCap.availability,
            canToggle = hfCap.availability == RoleAvailability.AVAILABLE,
            enabled = hfCap.isActiveNow,
            reasonTitle = hfCap.availability.label,
            reasonDetails = hfCap.technicalReason
        )
    }

    private fun evaluateA2dpSource(probe: SystemBluetoothProbeInput): BluetoothRoleCapability {
        val availability = when {
            !probe.bluetoothEnabled -> RoleAvailability.BLUETOOTH_DISABLED
            !probe.hasConnectPermission -> RoleAvailability.PERMISSION_MISSING
            else -> RoleAvailability.AVAILABLE
        }
        return BluetoothRoleCapability(
            role = BluetoothRole.A2DP_SOURCE,
            availability = availability,
            isPublicApiAccessible = true,
            isDeviceDependent = false,
            isActiveNow = availability == RoleAvailability.AVAILABLE && probe.a2dpSourceProxyConnected,
            summary = if (availability == RoleAvailability.AVAILABLE) {
                "Über öffentliche Android-APIs nutzbar (Audio an BT-Lautsprecher/Kopfhörer senden)."
            } else {
                availability.label
            },
            technicalReason = when (availability) {
                RoleAvailability.AVAILABLE ->
                    "Standard-Android-Rolle über BluetoothA2dp & AudioManager verfügbar."
                RoleAvailability.BLUETOOTH_DISABLED ->
                    "Bluetooth-Adapter ist ausgeschaltet."
                RoleAvailability.PERMISSION_MISSING ->
                    "Bluetooth-Verbindungsrecht (BLUETOOTH_CONNECT) fehlt."
                else -> availability.label
            }
        )
    }

    private fun evaluateA2dpSink(probe: SystemBluetoothProbeInput): BluetoothRoleCapability {
        if (!probe.bluetoothEnabled) {
            return BluetoothRoleCapability(
                role = BluetoothRole.A2DP_SINK,
                availability = RoleAvailability.BLUETOOTH_DISABLED,
                isPublicApiAccessible = false,
                isDeviceDependent = true,
                summary = "Bluetooth deaktiviert",
                technicalReason = "Bluetooth muss aktiv sein; zudem erfordert A2DP Sink unter Android Systemrechte (BLUETOOTH_PRIVILEGED)."
            )
        }

        val stackAdvertisesSink = probe.adapterSupportedProfiles?.contains(PROFILE_A2DP_SINK) == true
        val privilegedAndBound = probe.hasPrivilegedPermission && probe.a2dpSinkProxyConnected

        val availability = when {
            privilegedAndBound -> RoleAvailability.AVAILABLE
            probe.hasPrivilegedPermission && probe.adapterSupportedProfiles != null && !stackAdvertisesSink ->
                RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED
            else -> RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED
        }

        val reason = when (availability) {
            RoleAvailability.AVAILABLE ->
                "System-A2DP-Sink aktiv verfügbar (privilegierte/Automotive-Umgebung)."
            RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED ->
                "Der Bluetooth-Stack dieses Geräts meldet keine Unterstützung für Profil A2DP Sink (11)."
            RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED -> buildString {
                append("Android schützt A2DP Sink (@SystemApi) durch BLUETOOTH_PRIVILEGED. ")
                append("Normale Drittanbieter-Apps dürfen diese Rolle auf Standard-Smartphones/-Tablets nicht aktivieren. ")
                if (!probe.isAutomotiveDevice) {
                    append("Nur System-Apps, Custom-ROMs oder Android Automotive unterstützen den direkten Empfang ohne Gegen-App.")
                } else {
                    append("Trotz Automotive-Hardware fehlt dieser App die Systemsignatur.")
                }
            }
            else -> availability.label
        }

        return BluetoothRoleCapability(
            role = BluetoothRole.A2DP_SINK,
            availability = availability,
            isPublicApiAccessible = false,
            isDeviceDependent = true,
            isActiveNow = privilegedAndBound,
            summary = "Nicht für normale Apps verfügbar (Systemrolle)",
            technicalReason = reason
        )
    }

    private fun evaluateHfpAudioGateway(probe: SystemBluetoothProbeInput): BluetoothRoleCapability {
        val availability = when {
            !probe.bluetoothEnabled -> RoleAvailability.BLUETOOTH_DISABLED
            !probe.hasConnectPermission -> RoleAvailability.PERMISSION_MISSING
            else -> RoleAvailability.AVAILABLE
        }
        return BluetoothRoleCapability(
            role = BluetoothRole.HFP_AUDIO_GATEWAY,
            availability = availability,
            isPublicApiAccessible = true,
            isDeviceDependent = false,
            isActiveNow = availability == RoleAvailability.AVAILABLE && probe.headsetProxyConnected,
            summary = if (availability == RoleAvailability.AVAILABLE) {
                "Über öffentliche SCO-/Kommunikations-APIs nutzbar (BT-Headset-Mikrofon & Sprachausgabe)."
            } else {
                availability.label
            },
            technicalReason = when (availability) {
                RoleAvailability.AVAILABLE ->
                    "Verfügbar über BluetoothHeadset & AudioManager (SCO; schmalbandiges Sprach-Audio max. 16 kHz)."
                RoleAvailability.BLUETOOTH_DISABLED ->
                    "Bluetooth-Adapter ist ausgeschaltet."
                RoleAvailability.PERMISSION_MISSING ->
                    "Bluetooth-Verbindungsrecht fehlt."
                else -> availability.label
            }
        )
    }

    private fun evaluateHfpHandsFree(probe: SystemBluetoothProbeInput): BluetoothRoleCapability {
        if (!probe.bluetoothEnabled) {
            return BluetoothRoleCapability(
                role = BluetoothRole.HFP_HANDS_FREE,
                availability = RoleAvailability.BLUETOOTH_DISABLED,
                isPublicApiAccessible = false,
                isDeviceDependent = true,
                summary = "Bluetooth deaktiviert",
                technicalReason = "Bluetooth ist aus; HFP Hands-Free (Client) erfordert zudem Systemrechte (BLUETOOTH_PRIVILEGED)."
            )
        }

        val stackAdvertisesHf = probe.adapterSupportedProfiles?.contains(PROFILE_HEADSET_CLIENT) == true
        val privilegedAndBound = probe.hasPrivilegedPermission && probe.hfpClientProxyConnected

        val availability = when {
            privilegedAndBound -> RoleAvailability.AVAILABLE
            probe.hasPrivilegedPermission && probe.adapterSupportedProfiles != null && !stackAdvertisesHf ->
                RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED
            else -> RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED
        }

        val reason = when (availability) {
            RoleAvailability.AVAILABLE ->
                "System-HFP-Hands-Free aktiv verfügbar (privilegierte/Automotive-Umgebung)."
            RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED ->
                "Der Bluetooth-Stack dieses Geräts unterstützt kein HFP Headset Client (16)."
            RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED ->
                "Android reserviert BluetoothHeadsetClient (@SystemApi) für System- und Automotive-Apps mit BLUETOOTH_PRIVILEGED. Ein normales Smartphone kann sich ohne Systemrechte nicht als Bluetooth-Mikrofon für PC/TV ausgeben."
            else -> availability.label
        }

        return BluetoothRoleCapability(
            role = BluetoothRole.HFP_HANDS_FREE,
            availability = availability,
            isPublicApiAccessible = false,
            isDeviceDependent = true,
            isActiveNow = privilegedAndBound,
            summary = "Nicht für normale Apps verfügbar (Systemrolle)",
            technicalReason = reason
        )
    }

    private fun evaluateLeAudio(probe: SystemBluetoothProbeInput): BluetoothRoleCapability {
        val availability = when {
            probe.sdkInt < 33 -> RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED
            !probe.supportsBleHardware -> RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED
            !probe.bluetoothEnabled -> RoleAvailability.BLUETOOTH_DISABLED
            !probe.hasConnectPermission -> RoleAvailability.PERMISSION_MISSING
            probe.adapterSupportedProfiles != null && !probe.adapterSupportedProfiles.contains(PROFILE_LE_AUDIO) ->
                RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED
            probe.leAudioProxyConnected || probe.adapterSupportedProfiles?.contains(PROFILE_LE_AUDIO) == true ->
                RoleAvailability.AVAILABLE
            else -> RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED
        }

        val reason = when (availability) {
            RoleAvailability.AVAILABLE ->
                "LE Audio wird vom Android-13+-Stack und diesem Adapter unterstützt (geräteabhängig bei Kopfhörern)."
            RoleAvailability.BLUETOOTH_DISABLED ->
                "Bluetooth-Adapter ist ausgeschaltet."
            RoleAvailability.PERMISSION_MISSING ->
                "Bluetooth-Verbindungsrecht fehlt."
            RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED ->
                if (probe.sdkInt < 33) {
                    "Erfordert mindestens Android 13 (API 33); aktuelles Gerät läuft auf API ${probe.sdkInt}."
                } else {
                    "Bluetooth-Chipsatz oder Hersteller-Firmware meldet keine LE-Audio-Unterstützung (Profil 22)."
                }
            else -> availability.label
        }

        return BluetoothRoleCapability(
            role = BluetoothRole.LE_AUDIO,
            availability = availability,
            isPublicApiAccessible = true,
            isDeviceDependent = true,
            isActiveNow = availability == RoleAvailability.AVAILABLE && probe.leAudioProxyConnected,
            summary = if (availability == RoleAvailability.AVAILABLE) {
                "Unterstützt (Android 13+, hardwareabhängig)"
            } else {
                availability.label
            },
            technicalReason = reason
        )
    }
}
