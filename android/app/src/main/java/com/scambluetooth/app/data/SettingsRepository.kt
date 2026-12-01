package com.scambluetooth.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.scambluetooth.app.model.BridgeDirection
import com.scambluetooth.app.model.BufferPreset
import com.scambluetooth.app.model.DisconnectBehavior
import com.scambluetooth.app.model.RoutingMode
import com.scambluetooth.app.model.SampleRateOption
import com.scambluetooth.app.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "scambluetooth_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val LAST_MODE = stringPreferencesKey("last_routing_mode")
        val INPUT_BT_TO_PHYS = stringPreferencesKey("pref_input_bt_to_phys")
        val INPUT_BT_TO_BT = stringPreferencesKey("pref_input_bt_to_bt")
        val INPUT_PHYS_TO_BT = stringPreferencesKey("pref_input_phys_to_bt")
        val INPUT_APP_BRIDGE = stringPreferencesKey("pref_input_app_bridge")
        val OUTPUT_BT_TO_PHYS = stringPreferencesKey("pref_output_bt_to_phys")
        val OUTPUT_BT_TO_BT = stringPreferencesKey("pref_output_bt_to_bt")
        val OUTPUT_PHYS_TO_BT = stringPreferencesKey("pref_output_phys_to_bt")
        val OUTPUT_APP_BRIDGE = stringPreferencesKey("pref_output_app_bridge")
        val BRIDGE_DIRECTION = stringPreferencesKey("bridge_direction")
        val BRIDGE_AUTO_RECONNECT = booleanPreferencesKey("bridge_auto_reconnect")
        val BRIDGE_LAST_PEER = stringPreferencesKey("bridge_last_peer_addr")
        val SAMPLE_RATE = stringPreferencesKey("sample_rate_option")
        val BUFFER_PRESET = stringPreferencesKey("buffer_preset")
        val PREFER_EXCLUSIVE = booleanPreferencesKey("prefer_exclusive_audio")
        val INPUT_GAIN = floatPreferencesKey("input_gain")
        val OUTPUT_GAIN = floatPreferencesKey("output_gain")
        val DISCONNECT_BEHAVIOR = stringPreferencesKey("disconnect_behavior")
        val BACKGROUND_MONITORING = booleanPreferencesKey("background_monitoring")
        val AUTO_START_ON_BOOT = booleanPreferencesKey("auto_start_on_boot")
        val SHOW_TELEMETRY_IN_NOTIF = booleanPreferencesKey("show_telemetry_in_notif")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val COMPACT_METERS = booleanPreferencesKey("compact_meters")
        val SHOW_DIAGNOSTICS = booleanPreferencesKey("show_technical_diagnostics")
        val ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val mode = prefs[Keys.LAST_MODE]?.let { runCatching { RoutingMode.valueOf(it) }.getOrNull() }
            ?: RoutingMode.PHYSICAL_TO_BLUETOOTH

        val preferredInputs = buildMap {
            prefs[Keys.INPUT_BT_TO_PHYS]?.let { put(RoutingMode.BLUETOOTH_TO_PHYSICAL, it) }
            prefs[Keys.INPUT_BT_TO_BT]?.let { put(RoutingMode.BLUETOOTH_TO_BLUETOOTH, it) }
            prefs[Keys.INPUT_PHYS_TO_BT]?.let { put(RoutingMode.PHYSICAL_TO_BLUETOOTH, it) }
            prefs[Keys.INPUT_APP_BRIDGE]?.let { put(RoutingMode.APP_TO_APP_BRIDGE, it) }
        }
        val preferredOutputs = buildMap {
            prefs[Keys.OUTPUT_BT_TO_PHYS]?.let { put(RoutingMode.BLUETOOTH_TO_PHYSICAL, it) }
            prefs[Keys.OUTPUT_BT_TO_BT]?.let { put(RoutingMode.BLUETOOTH_TO_BLUETOOTH, it) }
            prefs[Keys.OUTPUT_PHYS_TO_BT]?.let { put(RoutingMode.PHYSICAL_TO_BLUETOOTH, it) }
            prefs[Keys.OUTPUT_APP_BRIDGE]?.let { put(RoutingMode.APP_TO_APP_BRIDGE, it) }
        }

        UserSettings(
            lastRoutingMode = mode,
            preferredInputByMode = preferredInputs,
            preferredOutputByMode = preferredOutputs,
            bridgeDirection = prefs[Keys.BRIDGE_DIRECTION]
                ?.let { runCatching { BridgeDirection.valueOf(it) }.getOrNull() }
                ?: BridgeDirection.RECEIVE_FROM_PEER,
            bridgeAutoReconnect = prefs[Keys.BRIDGE_AUTO_RECONNECT] ?: true,
            bridgeLastPeerAddress = prefs[Keys.BRIDGE_LAST_PEER],
            sampleRateOption = prefs[Keys.SAMPLE_RATE]
                ?.let { runCatching { SampleRateOption.valueOf(it) }.getOrNull() }
                ?: SampleRateOption.AUTO,
            bufferPreset = prefs[Keys.BUFFER_PRESET]
                ?.let { runCatching { BufferPreset.valueOf(it) }.getOrNull() }
                ?: BufferPreset.LOW,
            preferExclusiveAudio = prefs[Keys.PREFER_EXCLUSIVE] ?: true,
            inputGain = prefs[Keys.INPUT_GAIN] ?: 1.0f,
            outputGain = prefs[Keys.OUTPUT_GAIN] ?: 1.0f,
            disconnectBehavior = prefs[Keys.DISCONNECT_BEHAVIOR]
                ?.let { runCatching { DisconnectBehavior.valueOf(it) }.getOrNull() }
                ?: DisconnectBehavior.AUTO_RECONNECT,
            backgroundMonitoringEnabled = prefs[Keys.BACKGROUND_MONITORING] ?: true,
            autoStartOnBoot = prefs[Keys.AUTO_START_ON_BOOT] ?: false,
            showTelemetryInNotification = prefs[Keys.SHOW_TELEMETRY_IN_NOTIF] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: false,
            compactMeters = prefs[Keys.COMPACT_METERS] ?: false,
            showTechnicalDiagnostics = prefs[Keys.SHOW_DIAGNOSTICS] ?: true,
            onboardingDismissed = prefs[Keys.ONBOARDING_DISMISSED] ?: false
        )
    }

    suspend fun setRoutingMode(mode: RoutingMode) {
        context.dataStore.edit { it[Keys.LAST_MODE] = mode.name }
    }

    suspend fun setPreferredInput(mode: RoutingMode, endpointId: String) {
        context.dataStore.edit { prefs ->
            when (mode) {
                RoutingMode.BLUETOOTH_TO_PHYSICAL -> prefs[Keys.INPUT_BT_TO_PHYS] = endpointId
                RoutingMode.BLUETOOTH_TO_BLUETOOTH -> prefs[Keys.INPUT_BT_TO_BT] = endpointId
                RoutingMode.PHYSICAL_TO_BLUETOOTH -> prefs[Keys.INPUT_PHYS_TO_BT] = endpointId
                RoutingMode.APP_TO_APP_BRIDGE -> prefs[Keys.INPUT_APP_BRIDGE] = endpointId
            }
        }
    }

    suspend fun setPreferredOutput(mode: RoutingMode, endpointId: String) {
        context.dataStore.edit { prefs ->
            when (mode) {
                RoutingMode.BLUETOOTH_TO_PHYSICAL -> prefs[Keys.OUTPUT_BT_TO_PHYS] = endpointId
                RoutingMode.BLUETOOTH_TO_BLUETOOTH -> prefs[Keys.OUTPUT_BT_TO_BT] = endpointId
                RoutingMode.PHYSICAL_TO_BLUETOOTH -> prefs[Keys.OUTPUT_PHYS_TO_BT] = endpointId
                RoutingMode.APP_TO_APP_BRIDGE -> prefs[Keys.OUTPUT_APP_BRIDGE] = endpointId
            }
        }
    }

    suspend fun setBridgeDirection(direction: BridgeDirection) {
        context.dataStore.edit { it[Keys.BRIDGE_DIRECTION] = direction.name }
    }

    suspend fun setBridgeAutoReconnect(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BRIDGE_AUTO_RECONNECT] = enabled }
    }

    suspend fun setBridgeLastPeerAddress(address: String?) {
        context.dataStore.edit { prefs ->
            if (address.isNullOrBlank()) {
                prefs.remove(Keys.BRIDGE_LAST_PEER)
            } else {
                prefs[Keys.BRIDGE_LAST_PEER] = address
            }
        }
    }

    suspend fun setSampleRateOption(option: SampleRateOption) {
        context.dataStore.edit { it[Keys.SAMPLE_RATE] = option.name }
    }

    suspend fun setBufferPreset(preset: BufferPreset) {
        context.dataStore.edit { it[Keys.BUFFER_PRESET] = preset.name }
    }

    suspend fun setPreferExclusiveAudio(prefer: Boolean) {
        context.dataStore.edit { it[Keys.PREFER_EXCLUSIVE] = prefer }
    }

    suspend fun setGains(inputGain: Float, outputGain: Float) {
        context.dataStore.edit {
            it[Keys.INPUT_GAIN] = inputGain.coerceIn(0f, 2f)
            it[Keys.OUTPUT_GAIN] = outputGain.coerceIn(0f, 2f)
        }
    }

    suspend fun setDisconnectBehavior(behavior: DisconnectBehavior) {
        context.dataStore.edit { it[Keys.DISCONNECT_BEHAVIOR] = behavior.name }
    }

    suspend fun setBackgroundMonitoringEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_MONITORING] = enabled }
    }

    suspend fun setAutoStartOnBoot(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_START_ON_BOOT] = enabled }
    }

    suspend fun setShowTelemetryInNotification(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_TELEMETRY_IN_NOTIF] = show }
    }

    suspend fun setKeepScreenOn(keepOn: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = keepOn }
    }

    suspend fun setCompactMeters(compact: Boolean) {
        context.dataStore.edit { it[Keys.COMPACT_METERS] = compact }
    }

    suspend fun setShowTechnicalDiagnostics(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_DIAGNOSTICS] = show }
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_DISMISSED] = dismissed }
    }
}
