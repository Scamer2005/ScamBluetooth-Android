package com.scambluetooth.app

import com.scambluetooth.app.domain.RoutingPolicyValidator
import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.BluetoothProfileType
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

    private fun virtualSpeaker(connected: Boolean = true) = AudioEndpoint(
        id = "virtual_scambt_speaker",
        name = "ScamBluetooth Speaker",
        kind = EndpointKind.VIRTUAL_SCAMBT_SPEAKER,
        direction = EndpointDirection.INPUT,
        bluetoothAddress = if (connected) "11:22:33:44:55:66" else null,
        supportedProfiles = setOf(BluetoothProfileType.SPP_BRIDGE),
        isConnected = connected,
        isOwnVirtualIdentity = true,
        unavailabilityReason = if (connected) null else "Warte auf Gegenstelle"
    )

    private fun virtualMic(connected: Boolean = true) = AudioEndpoint(
        id = "virtual_scambt_microphone",
        name = "ScamBluetooth Microphone",
        kind = EndpointKind.VIRTUAL_SCAMBT_MICROPHONE,
        direction = EndpointDirection.OUTPUT,
        bluetoothAddress = if (connected) "11:22:33:44:55:77" else null,
        supportedProfiles = setOf(BluetoothProfileType.SPP_BRIDGE),
        isConnected = connected,
        isOwnVirtualIdentity = true,
        unavailabilityReason = if (connected) null else "Warte auf Gegenstelle"
    )

    @Test
    fun `physical to bluetooth A2DP is valid`() {
        val result = RoutingPolicyValidator.validate(
            RoutingMode.PHYSICAL_TO_BLUETOOTH,
            physicalMic(),
            btA2dpSpeaker()
        )
        assertTrue(result.isValid)
    }

    @Test
    fun `physical to virtual microphone SPP bridge is valid when connected`() {
        val result = RoutingPolicyValidator.validate(
            RoutingMode.PHYSICAL_TO_BLUETOOTH,
            physicalMic(),
            virtualMic(connected = true)
        )
        assertTrue(result.isValid)
    }

    @Test
    fun `bluetooth to physical with HFP SCO mic is valid`() {
        val result = RoutingPolicyValidator.validate(
            RoutingMode.BLUETOOTH_TO_PHYSICAL,
            btScoSource(),
            physicalSpeaker()
        )
        assertTrue(result.isValid)
    }

    @Test
    fun `bluetooth to bluetooth rejects classic SCO plus classic A2DP`() {
        val result = RoutingPolicyValidator.validate(
            RoutingMode.BLUETOOTH_TO_BLUETOOTH,
            btScoSource("AA:BB:CC:11:22:33"),
            btA2dpSpeaker("DD:EE:FF:44:55:66")
        )
        assertFalse(result.isValid)
        assertNotNull(result.blockingReason)
    }

    @Test
    fun `bluetooth to bluetooth allows virtual SPP speaker to external A2DP speaker`() {
        val result = RoutingPolicyValidator.validate(
            RoutingMode.BLUETOOTH_TO_BLUETOOTH,
            virtualSpeaker(connected = true),
            btA2dpSpeaker("DD:EE:FF:44:55:66")
        )
        assertTrue(result.isValid)
    }

    @Test
    fun `bluetooth to bluetooth rejects identical MAC address loopback`() {
        val mac = "AA:BB:CC:11:22:33"
        val bleIn = btScoSource(mac).copy(supportedProfiles = setOf(BluetoothProfileType.BLE_AUDIO))
        val bleOut = btA2dpSpeaker(mac).copy(supportedProfiles = setOf(BluetoothProfileType.BLE_AUDIO))
        val result = RoutingPolicyValidator.validate(
            RoutingMode.BLUETOOTH_TO_BLUETOOTH,
            bleIn,
            bleOut
        )
        assertFalse(result.isValid)
    }

    @Test
    fun `disconnected virtual speaker is blocked cleanly`() {
        val result = RoutingPolicyValidator.validate(
            RoutingMode.BLUETOOTH_TO_PHYSICAL,
            virtualSpeaker(connected = false),
            physicalSpeaker()
        )
        assertFalse(result.isValid)
        assertNotNull(result.blockingReason)
    }
}
