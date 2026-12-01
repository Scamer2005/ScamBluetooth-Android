package com.scambluetooth.app

import com.scambluetooth.app.bluetooth.BluetoothRoleEvaluator
import com.scambluetooth.app.bluetooth.SystemBluetoothProbeInput
import com.scambluetooth.app.model.BluetoothRole
import com.scambluetooth.app.model.RoleAvailability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothRoleCapabilityTest {

    private fun standardPhoneProbe(
        sdkInt: Int = 34,
        bluetoothEnabled: Boolean = true,
        hasConnectPermission: Boolean = true,
        supportsBleHardware: Boolean = true,
        adapterSupportedProfiles: Set<Int>? = setOf(
            BluetoothRoleEvaluator.PROFILE_HEADSET,
            BluetoothRoleEvaluator.PROFILE_A2DP,
            BluetoothRoleEvaluator.PROFILE_LE_AUDIO
        )
    ) = SystemBluetoothProbeInput(
        sdkInt = sdkInt,
        bluetoothEnabled = bluetoothEnabled,
        hasConnectPermission = hasConnectPermission,
        hasPrivilegedPermission = false,
        isAutomotiveDevice = false,
        supportsBleHardware = supportsBleHardware,
        adapterSupportedProfiles = adapterSupportedProfiles,
        a2dpSourceProxyConnected = true,
        headsetProxyConnected = true,
        leAudioProxyConnected = true,
        a2dpSinkProxyConnected = false,
        hfpClientProxyConnected = false
    )

    @Test
    fun `standard unprivileged smartphone exposes A2DP Source and HFP AG but locks Speaker and Mic roles`() {
        val capabilities = BluetoothRoleEvaluator.evaluate(standardPhoneProbe())

        val a2dpSource = capabilities.first { it.role == BluetoothRole.A2DP_SOURCE }
        val hfpAg = capabilities.first { it.role == BluetoothRole.HFP_AUDIO_GATEWAY }
        val a2dpSink = capabilities.first { it.role == BluetoothRole.A2DP_SINK }
        val hfpHf = capabilities.first { it.role == BluetoothRole.HFP_HANDS_FREE }

        assertEquals(RoleAvailability.AVAILABLE, a2dpSource.availability)
        assertTrue(a2dpSource.isPublicApiAccessible)

        assertEquals(RoleAvailability.AVAILABLE, hfpAg.availability)
        assertTrue(hfpAg.isPublicApiAccessible)

        assertEquals(RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED, a2dpSink.availability)
        assertFalse(a2dpSink.isPublicApiAccessible)

        assertEquals(RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED, hfpHf.availability)
        assertFalse(hfpHf.isPublicApiAccessible)

        val speakerIdentity = BluetoothRoleEvaluator.buildSpeakerIdentity(capabilities)
        val micIdentity = BluetoothRoleEvaluator.buildMicrophoneIdentity(capabilities)
        assertFalse(speakerIdentity.canToggle)
        assertFalse(speakerIdentity.enabled)
        assertFalse(micIdentity.canToggle)
        assertFalse(micIdentity.enabled)
    }

    @Test
    fun `privileged automotive device with bound Sink and HFP Client proxies unlocks Speaker and Mic roles`() {
        val probe = standardPhoneProbe().copy(
            hasPrivilegedPermission = true,
            isAutomotiveDevice = true,
            adapterSupportedProfiles = setOf(
                BluetoothRoleEvaluator.PROFILE_HEADSET,
                BluetoothRoleEvaluator.PROFILE_A2DP,
                BluetoothRoleEvaluator.PROFILE_A2DP_SINK,
                BluetoothRoleEvaluator.PROFILE_HEADSET_CLIENT
            ),
            a2dpSinkProxyConnected = true,
            hfpClientProxyConnected = true
        )
        val capabilities = BluetoothRoleEvaluator.evaluate(probe)
        val speakerIdentity = BluetoothRoleEvaluator.buildSpeakerIdentity(capabilities)
        val micIdentity = BluetoothRoleEvaluator.buildMicrophoneIdentity(capabilities)

        assertEquals(RoleAvailability.AVAILABLE, speakerIdentity.availability)
        assertTrue(speakerIdentity.canToggle)
        assertTrue(speakerIdentity.enabled)

        assertEquals(RoleAvailability.AVAILABLE, micIdentity.availability)
        assertTrue(micIdentity.canToggle)
        assertTrue(micIdentity.enabled)
    }

    @Test
    fun `LE Audio reports hardware or OS unsupported below Android 13`() {
        val android10 = BluetoothRoleEvaluator.evaluate(standardPhoneProbe(sdkInt = 29))
        val leAudio = android10.first { it.role == BluetoothRole.LE_AUDIO }
        assertEquals(RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED, leAudio.availability)

        val android14 = BluetoothRoleEvaluator.evaluate(standardPhoneProbe(sdkInt = 34))
        val leAudio14 = android14.first { it.role == BluetoothRole.LE_AUDIO }
        assertEquals(RoleAvailability.AVAILABLE, leAudio14.availability)
    }

    @Test
    fun `disabled bluetooth marks all roles disabled cleanly`() {
        val caps = BluetoothRoleEvaluator.evaluate(standardPhoneProbe(bluetoothEnabled = false))
        assertTrue(caps.all { it.availability == RoleAvailability.BLUETOOTH_DISABLED })
    }
}
