package com.scambluetooth.app.ui.screens

import android.bluetooth.BluetoothDevice
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.BridgeDirection
import com.scambluetooth.app.model.EndpointDirection
import com.scambluetooth.app.model.RoutingMode
import com.scambluetooth.app.model.ServiceStatus
import com.scambluetooth.app.service.ScamBluetoothState
import com.scambluetooth.app.ui.components.AppToAppBridgeCard
import com.scambluetooth.app.ui.components.BluetoothIdentityRolesCard
import com.scambluetooth.app.ui.components.EndpointSelectorCard
import com.scambluetooth.app.ui.components.InternalAudioBusCard
import com.scambluetooth.app.ui.components.LiveTelemetryCard
import com.scambluetooth.app.ui.components.ModeSelectorCard
import com.scambluetooth.app.ui.components.PermissionOnboardingCard
import com.scambluetooth.app.ui.components.StatusBadge
import com.scambluetooth.app.ui.components.TransportControlBar
import com.scambluetooth.app.ui.theme.ScamColors

@Composable
fun DashboardScreen(
    state: ScamBluetoothState,
    isTabletExpanded: Boolean,
    onSelectMode: (RoutingMode) -> Unit,
    onSelectInput: (AudioEndpoint) -> Unit,
    onSelectOutput: (AudioEndpoint) -> Unit,
    onToggleRouting: () -> Unit,
    onBridgeDirectionChanged: (BridgeDirection) -> Unit,
    onToggleBridgeListening: (Boolean) -> Unit,
    onConnectBridgePeer: (BluetoothDevice) -> Unit,
    onGainChanged: (Float, Float) -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestDiscoverable: () -> Unit,
    onDismissOnboarding: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allowedInputs = state.availableInputsForMode
    val allowedOutputs = state.availableOutputsForMode
    val isBridgeMode = state.selectedMode == RoutingMode.APP_TO_APP_BRIDGE

    val showOnboarding = !state.permissions.allRequiredGranted ||
        (!state.settings.onboardingDismissed && !state.permissions.batteryOptimizationIgnored)

    if (isTabletExpanded) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LazyColumn(
                modifier = Modifier.weight(1.05f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    DashboardStatusHeader(state)
                }
                if (showOnboarding) {
                    item {
                        PermissionOnboardingCard(
                            permissions = state.permissions,
                            onRequestPermissions = onRequestPermissions,
                            onOpenBatterySettings = onOpenBatterySettings,
                            onDismiss = onDismissOnboarding
                        )
                    }
                }
                item {
                    ModeSelectorCard(
                        selectedMode = state.selectedMode,
                        onModeSelected = onSelectMode
                    )
                }
                if (isBridgeMode) {
                    item {
                        AppToAppBridgeCard(
                            bridgeStatus = state.bridgeStatus,
                            pairedDevices = state.inventory.pairedBluetoothDevices,
                            onDirectionChanged = onBridgeDirectionChanged,
                            onToggleListening = onToggleBridgeListening,
                            onConnectPeer = onConnectBridgePeer,
                            onRequestDiscoverable = onRequestDiscoverable
                        )
                    }
                    if (state.settings.bridgeDirection == BridgeDirection.SEND_TO_PEER) {
                        item {
                            EndpointSelectorCard(
                                title = "Lokaler Input (an Bridge senden)",
                                direction = EndpointDirection.INPUT,
                                selectedEndpoint = state.selectedInput,
                                availableEndpoints = allowedInputs,
                                onEndpointSelected = onSelectInput
                            )
                        }
                    } else {
                        item {
                            EndpointSelectorCard(
                                title = "Lokaler Output (von Bridge wiedergeben)",
                                direction = EndpointDirection.OUTPUT,
                                selectedEndpoint = state.selectedOutput,
                                availableEndpoints = allowedOutputs,
                                onEndpointSelected = onSelectOutput
                            )
                        }
                    }
                } else {
                    item {
                        EndpointSelectorCard(
                            title = "Input (Audioquelle)",
                            direction = EndpointDirection.INPUT,
                            selectedEndpoint = state.selectedInput,
                            availableEndpoints = allowedInputs,
                            onEndpointSelected = onSelectInput
                        )
                    }
                    item {
                        EndpointSelectorCard(
                            title = "Output (Audioausgang)",
                            direction = EndpointDirection.OUTPUT,
                            selectedEndpoint = state.selectedOutput,
                            availableEndpoints = allowedOutputs,
                            onEndpointSelected = onSelectOutput
                        )
                    }
                }
                item {
                    BluetoothIdentityRolesCard(
                        speaker = state.inventory.speakerIdentity,
                        microphone = state.inventory.microphoneIdentity
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(0.95f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    TransportControlBar(
                        serviceStatus = state.serviceStatus,
                        canStart = state.validation.isValid,
                        blockingReason = state.validation.blockingReason,
                        warningMessage = state.validation.warningMessage,
                        errorMessage = state.errorMessage,
                        statusBanner = state.statusBanner,
                        onToggleRouting = onToggleRouting,
                        onDismissError = onDismissError
                    )
                }
                item {
                    LiveTelemetryCard(
                        telemetry = state.telemetry,
                        compactMeters = state.settings.compactMeters,
                        inputGain = state.settings.inputGain,
                        outputGain = state.settings.outputGain,
                        showDiagnostics = state.settings.showTechnicalDiagnostics,
                        onGainChanged = onGainChanged
                    )
                }
                item {
                    InternalAudioBusCard(telemetry = state.telemetry)
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp)
        ) {
            item {
                DashboardStatusHeader(state)
            }
            if (showOnboarding) {
                item {
                    PermissionOnboardingCard(
                        permissions = state.permissions,
                        onRequestPermissions = onRequestPermissions,
                        onOpenBatterySettings = onOpenBatterySettings,
                        onDismiss = onDismissOnboarding
                    )
                }
            }
            item {
                ModeSelectorCard(
                    selectedMode = state.selectedMode,
                    onModeSelected = onSelectMode
                )
            }
            if (isBridgeMode) {
                item {
                    AppToAppBridgeCard(
                        bridgeStatus = state.bridgeStatus,
                        pairedDevices = state.inventory.pairedBluetoothDevices,
                        onDirectionChanged = onBridgeDirectionChanged,
                        onToggleListening = onToggleBridgeListening,
                        onConnectPeer = onConnectBridgePeer,
                        onRequestDiscoverable = onRequestDiscoverable
                    )
                }
                if (state.settings.bridgeDirection == BridgeDirection.SEND_TO_PEER) {
                    item {
                        EndpointSelectorCard(
                            title = "Lokaler Input (an Bridge senden)",
                            direction = EndpointDirection.INPUT,
                            selectedEndpoint = state.selectedInput,
                            availableEndpoints = allowedInputs,
                            onEndpointSelected = onSelectInput
                        )
                    }
                } else {
                    item {
                        EndpointSelectorCard(
                            title = "Lokaler Output (von Bridge wiedergeben)",
                            direction = EndpointDirection.OUTPUT,
                            selectedEndpoint = state.selectedOutput,
                            availableEndpoints = allowedOutputs,
                            onEndpointSelected = onSelectOutput
                        )
                    }
                }
            } else {
                item {
                    EndpointSelectorCard(
                        title = "Input (Audioquelle)",
                        direction = EndpointDirection.INPUT,
                        selectedEndpoint = state.selectedInput,
                        availableEndpoints = allowedInputs,
                        onEndpointSelected = onSelectInput
                    )
                }
                item {
                    EndpointSelectorCard(
                        title = "Output (Audioausgang)",
                        direction = EndpointDirection.OUTPUT,
                        selectedEndpoint = state.selectedOutput,
                        availableEndpoints = allowedOutputs,
                        onEndpointSelected = onSelectOutput
                    )
                }
            }
            item {
                TransportControlBar(
                    serviceStatus = state.serviceStatus,
                    canStart = state.validation.isValid,
                    blockingReason = state.validation.blockingReason,
                    warningMessage = state.validation.warningMessage,
                    errorMessage = state.errorMessage,
                    statusBanner = state.statusBanner,
                    onToggleRouting = onToggleRouting,
                    onDismissError = onDismissError
                )
            }
            item {
                LiveTelemetryCard(
                    telemetry = state.telemetry,
                    compactMeters = state.settings.compactMeters,
                    inputGain = state.settings.inputGain,
                    outputGain = state.settings.outputGain,
                    showDiagnostics = state.settings.showTechnicalDiagnostics,
                    onGainChanged = onGainChanged
                )
            }
            item {
                BluetoothIdentityRolesCard(
                    speaker = state.inventory.speakerIdentity,
                    microphone = state.inventory.microphoneIdentity
                )
            }
            item {
                InternalAudioBusCard(telemetry = state.telemetry)
            }
            item { Spacer(modifier = Modifier.height(6.dp)) }
        }
    }
}

@Composable
private fun DashboardStatusHeader(state: ScamBluetoothState) {
    val statusColor = when (state.serviceStatus) {
        ServiceStatus.ROUTING_ACTIVE -> ScamColors.ActiveGreen
        ServiceStatus.MONITORING_ONLY -> ScamColors.ElectricBlue
        ServiceStatus.RECONNECTING -> ScamColors.WarningAmber
        ServiceStatus.ERROR -> ScamColors.ErrorRed
        ServiceStatus.IDLE -> ScamColors.TextMuted
    }
    val statusBg = when (state.serviceStatus) {
        ServiceStatus.ROUTING_ACTIVE -> ScamColors.ActiveGreenSoft
        ServiceStatus.MONITORING_ONLY -> ScamColors.ElectricBlueSoft
        ServiceStatus.RECONNECTING -> ScamColors.WarningAmberSoft
        ServiceStatus.ERROR -> ScamColors.ErrorRedSoft
        ServiceStatus.IDLE -> ScamColors.SurfaceElevated
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(1.dp, ScamColors.BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ScamBluetooth",
                    style = MaterialTheme.typography.titleMedium,
                    color = ScamColors.TextPrimary
                )
                Text(
                    text = if (state.inventory.bluetoothEnabled) {
                        val extCount = (state.inventory.externalBluetoothSources + state.inventory.externalBluetoothOutputs)
                            .distinctBy { it.bluetoothAddress ?: it.id }.size
                        "Bluetooth aktiv • $extCount verbundene BT-Geräte"
                    } else {
                        "Bluetooth-Adapter ausgeschaltet"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ScamColors.TextSecondary
                )
            }
            StatusBadge(
                label = state.serviceStatus.label,
                color = statusColor,
                backgroundColor = statusBg
            )
        }
    }
}
