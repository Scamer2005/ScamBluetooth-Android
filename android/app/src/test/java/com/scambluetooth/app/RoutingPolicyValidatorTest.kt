package com.scambluetooth.app

import com.scambluetooth.app.domain.RoutingPolicyValidator
import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.BluetoothProfileType
import com.scambluetooth.app.model.BridgeDirection
import com.scambluetooth.app.model.EndpointDirection
import com.scambluetooth.app.model.EndpointKind
import com.scambluetooth.app.model.RoutingMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutingPolicyValidatorTest {

    private fun physicalMic(connected: Boolean = true) = AudioEndpoint(
        id = "phys_in_1",
        name = "Internes Mikrofon",
        kind = EndpointKind.PHYSICAL_INPUT,
        direction = EndpointDirection.INPUT,
        audioDeviceId = 1,
        isConnected = connected
    )

    private fun physicalSpeaker(connected: Boolean = true) = AudioEndpoint(
        id = "phys_out_2",
        name = "Geräte-Lautsprecher",
        kind = EndpointKind.PHYSICAL_OUTPUT,
        direction = EndpointDirection.OUTPUT,
        audioDeviceId = 2,
        isConnected = connected
    )

    private fun btScoSource(mac: String = "AA:BB:CC:11:22:33", connected: Boolean = true) = AudioEndpoint(
        id = "bt_src_$mac",
        name = "BT Headset Mic",
        kind = EndpointKind.BLUETOOTH_EXTERNAL_SOURCE,
        direction = EndpointDirection.INPUT,
        audioDeviceId = 10,
        bluetoothAddress = mac,
        supportedProfiles = setOf(BluetoothProfileType.HFP_SCO),
        isConnected = connected
    )

    private fun btA2dpSpeaker(mac: String = "DD:EE:FF:44:55:66", connected: Boolean = true) = AudioEndpoint(
        id = "bt_out_$mac",
        name = "BT Speaker",
        kind = EndpointKind.BLUETOOTH_EXTERNAL_OUTPUT,
        direction = EndpointDirection.OUTPUT,
        audioDeviceId = 20,
        bluetoothAddress = mac,
        supportedProfiles = setOf(BluetoothProfileType.A2DP),
        isConnected = connected
    )

    private fun bridgePeerInput(connected: Boolean = true) = AudioEndpoint(
        id = "bridge_peer_in",
        name = "App-Bridge Empfänger",
        kind = EndpointKind.BRIDGE_PEER_INPUT,
        direction = EndpointDirection.INPUT,
        bluetoothAddress = if (connected) "11:22:33:44:55:66" else null,
        supportedProfiles = setOf(BluetoothProfileType.APP_BRIDGE_RFCOMM),
        isConnected = connected,
        isAppBridge = true,
        unavailabilityReason = if (connected) null else "Keine App-to-App-Bridge-Gegenstelle verbunden"
    )

    private fun bridgePeerOutput(connected: Boolean = true) = AudioEndpoint(
        id = "bridge_peer_out",
        name = "App-Bridge Sender",
        kind = EndpointKind.BRIDGE_PEER_OUTPUT,
        direction = EndpointDirection.OUTPUT,
        bluetoothAddress = if (connected) "11:22:33:44:55:77" else null,
        supportedProfiles = setOf(BluetoothProfileType.APP_BRIDGE_RFCOMM),
        isConnected = connected,
        isAppBridge = true,
        unavailabilityReason = if (connected) null else "Keine App-to-App-Bridge-Gegenstelle verbunden"
    )

    @Test
    fun `physical to bluetooth A2DP is valid`() {
        val result = RoutingPolicyValidator.validate(
            mode = RoutingMode.PHYSICAL_TO_BLUETOOTH,
            input = physicalMic(),
            output = btA2dpSpeaker()
        )
        assertTrue(result.isValid)
    }

    @Test
    fun `bluetooth to physical with HFP SCO mic is valid`() {
        val result = RoutingPolicyValidator.validate(
            mode = RoutingMode.BLUETOOTH_TO_PHYSICAL,
            input = btScoSource(),
            output = physicalSpeaker()
        )
        assertTrue(result.isValid)
        assertNotNull(result.warningMessage)
    }

    @Test
    fun `bluetooth to bluetooth rejects classic SCO plus classic A2DP`() {
        val result = RoutingPolicyValidator.validate(
            mode = RoutingMode.BLUETOOTH_TO_BLUETOOTH,
            input = btScoSource("AA:BB:CC:11:22:33"),
            output = btA2dpSpeaker("DD:EE:FF:44:55:66")
        )
        assertFalse(result.isValid)
        assertNotNull(result.blockingReason)
    }

    @Test
    fun `bluetooth to bluetooth allows two distinct LE audio devices`() {
        val bleIn = btScoSource("AA:BB:CC:11:22:33").copy(supportedProfiles = setOf(BluetoothProfileType.BLE_AUDIO))
        val bleOut = btA2dpSpeaker("DD:EE:FF:44:55:66").copy(supportedProfiles = setOf(BluetoothProfileType.BLE_AUDIO))
        val result = RoutingPolicyValidator.validate(
            mode = RoutingMode.BLUETOOTH_TO_BLUETOOTH,
            input = bleIn,
            output = bleOut
        )
        assertTrue(result.isValid)
    }

    @Test
    fun `bluetooth to bluetooth rejects identical MAC address loopback`() {
        val mac = "AA:BB:CC:11:22:33"
        val bleIn = btScoSource(mac).copy(supportedProfiles = setOf(BluetoothProfileType.BLE_AUDIO))
        val bleOut = btA2dpSpeaker(mac).copy(supportedProfiles = setOf(BluetoothProfileType.BLE_AUDIO))
        val result = RoutingPolicyValidator.validate(
            mode = RoutingMode.BLUETOOTH_TO_BLUETOOTH,
            input = bleIn,
            output = bleOut
        )
        assertFalse(result.isValid)
    }

    @Test
    fun `app bridge endpoints are strictly blocked in standard bluetooth modes`() {
        val res1 = RoutingPolicyValidator.validate(
            mode = RoutingMode.BLUETOOTH_TO_PHYSICAL,
            input = bridgePeerInput(connected = true),
            output = physicalSpeaker()
        )
        assertFalse(res1.isValid)

        val res2 = RoutingPolicyValidator.validate(
            mode = RoutingMode.PHYSICAL_TO_BLUETOOTH,
            input = physicalMic(),
            output = bridgePeerOutput(connected = true)
        )
        assertFalse(res2.isValid)
    }

    @Test
    fun `app bridge mode validates receive and send directions cleanly`() {
        val receiveValid = RoutingPolicyValidator.validate(
            mode = RoutingMode.APP_TO_APP_BRIDGE,
            input = bridgePeerInput(connected = true),
            output = physicalSpeaker(),
            bridgeDirection = BridgeDirection.RECEIVE_FROM_PEER
        )
        assertTrue(receiveValid.isValid)

        val sendValid = RoutingPolicyValidator.validate(
            mode = RoutingMode.APP_TO_APP_BRIDGE,
            input = physicalMic(),
            output = bridgePeerOutput(connected = true),
            bridgeDirection = BridgeDirection.SEND_TO_PEER
        )
        assertTrue(sendValid.isValid)
    }

    @Test
    fun `app bridge mode rejects bridge to bridge loopback and disconnected peers`() {
        val loopback = RoutingPolicyValidator.validate(
            mode = RoutingMode.APP_TO_APP_BRIDGE,
            input = bridgePeerInput(connected = true),
            output = bridgePeerOutput(connected = true),
            bridgeDirection = BridgeDirection.RECEIVE_FROM_PEER
        )
        assertFalse(loopback.isValid)

        val disconnected = RoutingPolicyValidator.validate(
            mode = RoutingMode.APP_TO_APP_BRIDGE,
            input = bridgePeerInput(connected = false),
            output = physicalSpeaker(),
            bridgeDirection = BridgeDirection.RECEIVE_FROM_PEER
        )
        assertFalse(disconnected.isValid)
        assertNotNull(disconnected.blockingReason)
    }
}
