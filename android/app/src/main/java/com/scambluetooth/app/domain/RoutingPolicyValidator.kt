package com.scambluetooth.app.domain

import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.BluetoothProfileType
import com.scambluetooth.app.model.BridgeDirection
import com.scambluetooth.app.model.EndpointDirection
import com.scambluetooth.app.model.EndpointKind
import com.scambluetooth.app.model.RoutingMode
import com.scambluetooth.app.model.RoutingValidationResult

object RoutingPolicyValidator {

    fun isInputAllowedForMode(
        mode: RoutingMode,
        endpoint: AudioEndpoint,
        bridgeDirection: BridgeDirection = BridgeDirection.RECEIVE_FROM_PEER
    ): Boolean {
        if (endpoint.direction != EndpointDirection.INPUT) return false
        return when (mode) {
            RoutingMode.BLUETOOTH_TO_PHYSICAL,
            RoutingMode.BLUETOOTH_TO_BLUETOOTH ->
                endpoint.kind == EndpointKind.BLUETOOTH_EXTERNAL_SOURCE

            RoutingMode.PHYSICAL_TO_BLUETOOTH ->
                endpoint.kind == EndpointKind.PHYSICAL_INPUT

            RoutingMode.APP_TO_APP_BRIDGE -> when (bridgeDirection) {
                BridgeDirection.RECEIVE_FROM_PEER ->
                    endpoint.kind == EndpointKind.BRIDGE_PEER_INPUT
                BridgeDirection.SEND_TO_PEER ->
                    endpoint.kind == EndpointKind.PHYSICAL_INPUT ||
                        endpoint.kind == EndpointKind.BLUETOOTH_EXTERNAL_SOURCE
            }
        }
    }

    fun isOutputAllowedForMode(
        mode: RoutingMode,
        endpoint: AudioEndpoint,
        bridgeDirection: BridgeDirection = BridgeDirection.RECEIVE_FROM_PEER
    ): Boolean {
        if (endpoint.direction != EndpointDirection.OUTPUT) return false
        return when (mode) {
            RoutingMode.BLUETOOTH_TO_PHYSICAL ->
                endpoint.kind == EndpointKind.PHYSICAL_OUTPUT

            RoutingMode.BLUETOOTH_TO_BLUETOOTH,
            RoutingMode.PHYSICAL_TO_BLUETOOTH ->
                endpoint.kind == EndpointKind.BLUETOOTH_EXTERNAL_OUTPUT

            RoutingMode.APP_TO_APP_BRIDGE -> when (bridgeDirection) {
                BridgeDirection.RECEIVE_FROM_PEER ->
                    endpoint.kind == EndpointKind.PHYSICAL_OUTPUT ||
                        endpoint.kind == EndpointKind.BLUETOOTH_EXTERNAL_OUTPUT
                BridgeDirection.SEND_TO_PEER ->
                    endpoint.kind == EndpointKind.BRIDGE_PEER_OUTPUT
            }
        }
    }

    fun validate(
        mode: RoutingMode,
        input: AudioEndpoint?,
        output: AudioEndpoint?,
        bridgeDirection: BridgeDirection = BridgeDirection.RECEIVE_FROM_PEER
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
        if (!isInputAllowedForMode(mode, input, bridgeDirection)) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "\"${input.name}\" ist im Modus ${mode.shortTitle} nicht als Input zulässig."
            )
        }
        if (!isOutputAllowedForMode(mode, output, bridgeDirection)) {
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
                blockingReason = "Input \"${input.name}\" ist aktuell nicht verbunden."
            )
        }
        if (!output.isConnected) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "Output \"${output.name}\" ist aktuell nicht verbunden."
            )
        }
        if (input.id == output.id) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "Input und Output dürfen nicht dasselbe Gerät sein."
            )
        }

        if (input.isAppBridge && output.isAppBridge) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "Eine direkte Bridge-zu-Bridge-Schleife wird verhindert, um Audio-Rückkopplungen auszuschließen."
            )
        }

        if (!input.bluetoothAddress.isNullOrBlank() &&
            input.bluetoothAddress == output.bluetoothAddress &&
            !input.isAppBridge &&
            !output.isAppBridge
        ) {
            return RoutingValidationResult(
                isValid = false,
                blockingReason = "Gleichzeitige Bluetooth-Aufnahme und -Wiedergabe auf demselben Gerät (${input.name}) wird von Android nicht stabil unterstützt."
            )
        }

        if (mode == RoutingMode.BLUETOOTH_TO_BLUETOOTH) {
            val inputIsClassicScoOnly = input.supportedProfiles.contains(BluetoothProfileType.HFP_SCO) &&
                !input.supportedProfiles.contains(BluetoothProfileType.BLE_AUDIO)

            val outputIsClassicA2dpOnly = output.supportedProfiles.contains(BluetoothProfileType.A2DP) &&
                !output.supportedProfiles.contains(BluetoothProfileType.BLE_AUDIO)

            if (inputIsClassicScoOnly && outputIsClassicA2dpOnly) {
                return RoutingValidationResult(
                    isValid = false,
                    blockingReason = "Android pausiert klassisches A2DP-Audio automatisch, sobald ein HFP/SCO-Mikrofon aktiv ist. Für echtes BT-zu-BT-Audio werden kompatible LE-Audio-Geräte benötigt; alternativ steht die App-to-App-Bridge zur Verfügung."
                )
            }
        }

        val warning = when {
            mode == RoutingMode.APP_TO_APP_BRIDGE ->
                "Aktive App-to-App-Bridge über Bluetooth RFCOMM (Datenverbindung zwischen zwei ScamBluetooth-Apps, kein Standard-A2DP/HFP)."

            input.supportedProfiles.contains(BluetoothProfileType.HFP_SCO) ||
                output.supportedProfiles.contains(BluetoothProfileType.HFP_SCO) ->
                "HFP Audio Gateway (SCO) überträgt schmalbandiges Sprach-Audio (max. 16 kHz) gemäß Bluetooth-Spezifikation."

            else -> null
        }

        return RoutingValidationResult(
            isValid = true,
            warningMessage = warning
        )
    }
}
