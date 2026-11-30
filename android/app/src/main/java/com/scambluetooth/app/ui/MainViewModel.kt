package com.scambluetooth.app.ui

import android.app.Application
import android.bluetooth.BluetoothDevice
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.scambluetooth.app.ScamBluetoothApplication
import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.BufferPreset
import com.scambluetooth.app.model.DisconnectBehavior
import com.scambluetooth.app.model.RoutingMode
import com.scambluetooth.app.model.SampleRateOption
import com.scambluetooth.app.service.ScamBluetoothState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val coordinator = (application as ScamBluetoothApplication).coordinator
    val state: StateFlow<ScamBluetoothState> = coordinator.state

    fun onPermissionsUpdated() {
        coordinator.refreshPermissions()
        coordinator.startMonitoringServiceIfAllowed()
    }

    fun refreshDevices() {
        coordinator.deviceMonitor.refreshDevices()
        coordinator.deviceMonitor.probeRestrictedSystemProfiles()
    }

    fun selectMode(mode: RoutingMode) {
        coordinator.selectMode(mode)
    }

    fun selectInput(endpoint: AudioEndpoint) {
        coordinator.selectInput(endpoint)
    }

    fun selectOutput(endpoint: AudioEndpoint) {
        coordinator.selectOutput(endpoint)
    }

    fun toggleRouting() {
        val current = state.value.serviceStatus
        if (current == com.scambluetooth.app.model.ServiceStatus.ROUTING_ACTIVE ||
            current == com.scambluetooth.app.model.ServiceStatus.RECONNECTING
        ) {
            coordinator.stopRouting(userInitiated = true)
        } else {
            coordinator.startRouting()
        }
    }

    fun toggleSpeakerIdentity(enabled: Boolean) {
        coordinator.toggleSpeakerIdentity(enabled)
    }

    fun toggleMicrophoneIdentity(enabled: Boolean) {
        coordinator.toggleMicrophoneIdentity(enabled)
    }

    fun connectSpeakerToPeer(device: BluetoothDevice) {
        coordinator.connectVirtualSpeakerToPeer(device)
    }

    fun connectMicrophoneToPeer(device: BluetoothDevice) {
        coordinator.connectVirtualMicrophoneToPeer(device)
    }

    fun stopBackgroundService() {
        coordinator.stopAllBackgroundServices()
    }

    fun startBackgroundMonitoring() {
        coordinator.startMonitoringServiceIfAllowed()
    }

    fun clearError() {
        coordinator.clearError()
    }

    fun setSampleRate(option: SampleRateOption) {
        viewModelScope.launch {
            coordinator.settingsRepository.setSampleRateOption(option)
        }
    }

    fun setBufferPreset(preset: BufferPreset) {
        viewModelScope.launch {
            coordinator.settingsRepository.setBufferPreset(preset)
        }
    }

    fun setPreferExclusiveAudio(prefer: Boolean) {
        viewModelScope.launch {
            coordinator.settingsRepository.setPreferExclusiveAudio(prefer)
        }
    }

    fun setGains(inputGain: Float, outputGain: Float) {
        viewModelScope.launch {
            coordinator.settingsRepository.setGains(inputGain, outputGain)
        }
    }

    fun setDisconnectBehavior(behavior: DisconnectBehavior) {
        viewModelScope.launch {
            coordinator.settingsRepository.setDisconnectBehavior(behavior)
        }
    }

    fun setBackgroundMonitoring(enabled: Boolean) {
        viewModelScope.launch {
            coordinator.settingsRepository.setBackgroundMonitoringEnabled(enabled)
            if (enabled) {
                coordinator.startMonitoringServiceIfAllowed()
            } else if (state.value.serviceStatus != com.scambluetooth.app.model.ServiceStatus.ROUTING_ACTIVE) {
                coordinator.stopAllBackgroundServices()
            }
        }
    }

    fun setAutoStartOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            coordinator.settingsRepository.setAutoStartOnBoot(enabled)
        }
    }

    fun setShowTelemetryInNotification(show: Boolean) {
        viewModelScope.launch {
            coordinator.settingsRepository.setShowTelemetryInNotification(show)
        }
    }

    fun setKeepScreenOn(keepOn: Boolean) {
        viewModelScope.launch {
            coordinator.settingsRepository.setKeepScreenOn(keepOn)
        }
    }

    fun setCompactMeters(compact: Boolean) {
        viewModelScope.launch {
            coordinator.settingsRepository.setCompactMeters(compact)
        }
    }

    fun setShowTechnicalDiagnostics(show: Boolean) {
        viewModelScope.launch {
            coordinator.settingsRepository.setShowTechnicalDiagnostics(show)
        }
    }

    fun dismissOnboarding() {
        viewModelScope.launch {
            coordinator.settingsRepository.setOnboardingDismissed(true)
        }
    }
}
