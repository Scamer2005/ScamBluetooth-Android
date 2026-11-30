package com.scambluetooth.app.domain

import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.BluetoothProfileType
import com.scambluetooth.app.model.EndpointDirection
import com.scambluetooth.app.model.EndpointKind
import com.scambluetooth.app.model.RoutingMode
import com.scambluetooth.app.model.RoutingValidationResult

object RoutingPolicyValidator {

    fun isInputAllowedForMode(mode: RoutingMode, endpoint: AudioEndpoint): Boolean {
        if (endpoint.direction != EndpointDirection.INPUT) return false
        return when (mode) {
            RoutingMode.BLUETOOTH_TO_PHYSICAL,
            RoutingMode.BLUETOOTH_TO_BLUETOOTH ->
                endpoint.kind == EndpointKind.BLUETOOTH_EXTERNAL_SOURCE ||
                    endpoint.kind == EndpointKind.VIRTUAL_SCAMBT_SPEAKER

            RoutingMode.PHYSICAL_TO_BLUETOOTH ->
                endpoint.kind == EndpointKind.PHYSICAL_INPUT
        }
    }

    fun isOutputAllowedForMode(mode: RoutingMode, endpoint: AudioEndpoint): Boolean {
        if (endpoint.direction != EndpointDirection.OUTPUT) return false
        return when (mode) {
            RoutingMode.BLUETOOTH_TO_PHYSICAL ->
                endpoint.kind == EndpointKind.PHYSICAL_OUTPUT

            RoutingMode.BLUETOOTH_TO_BLUETOOTH,
            RoutingMode.PHYSICAL_TO_BLUETOOTH ->
                endpoint.kind == EndpointKind.BLUETOOTH_EXTERNAL_OUTPUT ||
                    endpoint.kind == EndpointKind.VIRTUAL_SCAMBT_MICROPHONE
        }
    }

    fun validate(
        mode: RoutingMode,
        input: AudioEndpoint?,
        output: AudioEndpoint?
    ): RoutingValidationResult {
        if (input == null) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "Bitte wähle eine Audio-Eingangsquelle für den Modus ${mode.shortTitle}."
            )
        }
        if (output == null) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "Bitte wähle ein Audio-Ausgabegerät für den Modus ${mode.shortTitle}."
            )
        }
        if (!isInputAllowedForMode(mode, input)) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "\"${input.name}\" ist im Modus ${mode.shortTitle} nicht als Input zulässig."
            )
        }
        if (!isOutputAllowedForMode(mode, output)) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "\"${output.name}\" ist im Modus ${mode.shortTitle} nicht als Output zulässig."
            )
        }
        if (input.unavailabilityReason != null) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = input.unavailabilityReason
            )
        }
        if (output.unavailabilityReason != null) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = output.unavailabilityReason
            )
        }
        if (!input.isConnected) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "Input \"${input.name}\" ist aktuell nicht verbunden oder nicht aktiv."
            )
        }
        if (!output.isConnected) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "Output \"${output.name}\" ist aktuell nicht verbunden oder nicht aktiv."
            )
        }

        if (input.id == output.id) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "Input und Output dürfen nicht dasselbe Gerät sein."
            )
        }

        if (!input.bluetoothAddress.isNullOrBlank() &&
            input.bluetoothAddress == output.bluetoothAddress &&
            !input.isOwnVirtualIdentity &&
            !output.isOwnVirtualIdentity
        ) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "Gleichzeitige Bluetooth-Aufnahme und -Wiedergabe auf demselben Gerät (${input.name}) wird von Android nicht unterstützt."
            )
        }

        if (mode == RoutingMode.BLUETOOTH_TO_BLUETOOTH) {
            val inputIsClassicScoOnly = input.supportedProfiles.contains(BluetoothProfileType.HFP_SCO) &&
                !input.supportedProfiles.contains(BluetoothProfileType.BLE_AUDIO) &&
                !input.supportedProfiles.contains(BluetoothProfileType.SPP_BRIDGE)

            val outputIsClassicA2dpOnly = output.supportedProfiles.contains(BluetoothProfileType.A2DP) &&
                !output.supportedProfiles.contains(BluetoothProfileType.BLE_AUDIO) &&
                !output.supportedProfiles.contains(BluetoothProfileType.SPP_BRIDGE)

            if (inputIsClassicScoOnly && outputIsClassicA2dpOnly) {
                return RoutingValidationResult(
                    isValid = false,
                    blockingReason = "Android deaktiviert klassisches A2DP-Audio automatisch, sobald ein HFP/SCO-Mikrofon aktiv ist. Nutze stattdessen ScamBluetooth Speaker (SPP-Bridge) als Input, ScamBluetooth Microphone (SPP-Bridge) als Output oder BLE Audio."
                )
            }
        }

        var warning: String? = null
        if (input.supportedProfiles.contains(BluetoothProfileType.HFP_SCO) ||
            output.supportedProfiles.contains(BluetoothProfileType.HFP_SCO)
        ) {
            warning = "HFP/SCO nutzt schmalbandiges Sprach-Audio (max. 16 kHz) gemäß Bluetooth-Spezifikation."
        } else if (input.kind == EndpointKind.VIRTUAL_SCAMBT_SPEAKER ||
            output.kind == EndpointKind.VIRTUAL_SCAMBT_MICROPHONE
        ) {
            warning = "Läuft über die ScamBluetooth SPP-Bridge (RFCOMM), da A2DP Sink / HFP Client auf Standard-Android ohne Root gesperrt sind."
        }

        return RoutingValidationResult(
            isValid = true,
            warningMessage = warning
        )
    }
}
