package com.scambluetooth.app

import com.scambluetooth.app.audio.NativeTelemetrySnapshot
import com.scambluetooth.app.bluetooth.DeviceInventorySnapshot
import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.BluetoothProfileType
import com.scambluetooth.app.model.EndpointDirection
import com.scambluetooth.app.model.EndpointKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceInventoryAndTelemetryTest {

    @Test
    fun `telemetry snapshot maps audio API labels and latency measurement flag accurately`() {
        val measuredAaudio = NativeTelemetrySnapshot(
            isRunning = true,
            latencyMs = 14.2,
            isLatencyMeasured = true,
            audioApiCode = 1,
            actualSampleRate = 48000
        ).toDomain()

        assertEquals("AAudio (Oboe)", measuredAaudio.audioApiLabel)
        assertTrue(measuredAaudio.isLatencyMeasured)
        assertEquals("ScamBluetooth Input", measuredAaudio.internalInputBusName)
        assertEquals("ScamBluetooth Output", measuredAaudio.internalOutputBusName)

        val estimatedOpenSl = NativeTelemetrySnapshot(
            isRunning = true,
            latencyMs = 32.5,
            isLatencyMeasured = false,
            audioApiCode = 2
        ).toDomain()

        assertEquals("OpenSL ES (Oboe)", estimatedOpenSl.audioApiLabel)
        assertFalse(estimatedOpenSl.isLatencyMeasured)
    }

    @Test
    fun `inventory keeps own virtual identities separate from external bluetooth lists`() {
        val extOut = AudioEndpoint(
            id = "bt_out_11:22:33:44:55:66",
            name = "External Speaker",
            kind = EndpointKind.BLUETOOTH_EXTERNAL_OUTPUT,
            direction = EndpointDirection.OUTPUT,
            bluetoothAddress = "11:22:33:44:55:66",
            supportedProfiles = setOf(BluetoothProfileType.A2DP),
            isConnected = true,
            isOwnVirtualIdentity = false
        )
        val virtualSpeaker = AudioEndpoint(
            id = "virtual_scambt_speaker",
            name = "ScamBluetooth Speaker",
            kind = EndpointKind.VIRTUAL_SCAMBT_SPEAKER,
            direction = EndpointDirection.INPUT,
            isConnected = true,
            isOwnVirtualIdentity = true
        )

        val snapshot = DeviceInventorySnapshot(
            bluetoothEnabled = true,
            externalBluetoothOutputs = listOf(extOut),
            virtualSpeakerEndpoint = virtualSpeaker
        )

        assertTrue(snapshot.externalBluetoothOutputs.none { it.isOwnVirtualIdentity })
        assertTrue(snapshot.externalBluetoothSources.none { it.isOwnVirtualIdentity })
        assertTrue(snapshot.allInputs.any { it.id == "virtual_scambt_speaker" })
    }
}
