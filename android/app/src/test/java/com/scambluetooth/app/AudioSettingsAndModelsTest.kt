package com.scambluetooth.app

import com.scambluetooth.app.model.BridgeDirection
import com.scambluetooth.app.model.BufferPreset
import com.scambluetooth.app.model.DisconnectBehavior
import com.scambluetooth.app.model.PermissionStatus
import com.scambluetooth.app.model.RoutingMode
import com.scambluetooth.app.model.SampleRateOption
import com.scambluetooth.app.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSettingsAndModelsTest {

    @Test
    fun `permission status requires audio, bluetooth connect, and scan without blocking on advertise`() {
        assertFalse(PermissionStatus().allRequiredGranted)
        assertFalse(
            PermissionStatus(
                recordAudioGranted = true,
                bluetoothConnectGranted = true,
                bluetoothScanGranted = false,
                bluetoothAdvertiseGranted = true
            ).allRequiredGranted
        )
        assertTrue(
            PermissionStatus(
                recordAudioGranted = true,
                bluetoothConnectGranted = true,
                bluetoothScanGranted = true,
                bluetoothAdvertiseGranted = false
            ).allRequiredGranted
        )
    }

    @Test
    fun `routing modes include dedicated fourth app-to-app bridge mode`() {
        assertEquals(4, RoutingMode.entries.size)
        assertTrue(RoutingMode.entries.contains(RoutingMode.APP_TO_APP_BRIDGE))
    }

    @Test
    fun `buffer presets and sample rates have sensible increasing burst counts`() {
        assertTrue(BufferPreset.ULTRA_LOW.burstMultiplier < BufferPreset.LOW.burstMultiplier)
        assertTrue(BufferPreset.LOW.burstMultiplier < BufferPreset.BALANCED.burstMultiplier)
        assertTrue(BufferPreset.BALANCED.burstMultiplier < BufferPreset.STABLE.burstMultiplier)
        assertEquals(0, SampleRateOption.AUTO.hz)
        assertEquals(48000, SampleRateOption.RATE_48000.hz)
    }

    @Test
    fun `default user settings use safe low-latency and bridge auto-reconnect defaults`() {
        val defaults = UserSettings()
        assertEquals(RoutingMode.PHYSICAL_TO_BLUETOOTH, defaults.lastRoutingMode)
        assertEquals(BridgeDirection.RECEIVE_FROM_PEER, defaults.bridgeDirection)
        assertTrue(defaults.bridgeAutoReconnect)
        assertEquals(BufferPreset.LOW, defaults.bufferPreset)
        assertEquals(DisconnectBehavior.AUTO_RECONNECT, defaults.disconnectBehavior)
        assertTrue(defaults.backgroundMonitoringEnabled)
        assertFalse(defaults.autoStartOnBoot)
    }
}
