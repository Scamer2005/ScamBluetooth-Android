package com.scambluetooth.app.ui.components

import android.bluetooth.BluetoothDevice
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scambluetooth.app.model.AppBridgeState
import com.scambluetooth.app.model.AppBridgeStatus
import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.AudioTelemetry
import com.scambluetooth.app.model.BridgeDirection
import com.scambluetooth.app.model.EndpointDirection
import com.scambluetooth.app.model.EndpointKind
import com.scambluetooth.app.model.PermissionStatus
import com.scambluetooth.app.model.RoleAvailability
import com.scambluetooth.app.model.RoutingMode
import com.scambluetooth.app.model.ServiceStatus
import com.scambluetooth.app.model.VirtualIdentityStatus
import com.scambluetooth.app.ui.theme.ScamColors
import com.scambluetooth.app.ui.theme.TabularNumberStyle
import java.util.Locale

@Composable
fun ModeSelectorCard(
    selectedMode: RoutingMode,
    onModeSelected: (RoutingMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = remember { RoutingMode.entries.chunked(2) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(1.dp, ScamColors.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "BETRIEBSMODUS",
                style = MaterialTheme.typography.labelMedium,
                color = ScamColors.TextSecondary
            )
            rows.forEach { rowModes ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowModes.forEach { mode ->
                        val selected = mode == selectedMode
                        val bgColor by animateColorAsState(
                            targetValue = if (selected) ScamColors.ElectricBlue else ScamColors.SurfaceElevated,
                            animationSpec = tween(180),
                            label = "mode_bg"
                        )
                        val borderColor = if (selected) ScamColors.ElectricBlue else ScamColors.BorderSubtle

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(bgColor)
                                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                .clickable { onModeSelected(mode) }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.shortTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else ScamColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Text(
                text = selectedMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.TextSecondary
            )
        }
    }
}

@Composable
fun StatusBadge(
    label: String,
    color: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(backgroundColor)
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EndpointSelectorCard(
    title: String,
    direction: EndpointDirection,
    selectedEndpoint: AudioEndpoint?,
    availableEndpoints: List<AudioEndpoint>,
    onEndpointSelected: (AudioEndpoint) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSheet by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { showSheet = true },
        shape = RoundedCornerShape(16.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(
            width = 1.dp,
            color = if (selectedEndpoint?.isConnected == true) {
                ScamColors.BorderStrong
            } else {
                ScamColors.BorderSubtle
            }
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = ScamColors.TextSecondary
                )
                if (selectedEndpoint != null) {
                    val connected = selectedEndpoint.isConnected
                    StatusBadge(
                        label = if (connected) "Bereit" else "Nicht verbunden",
                        color = if (connected) ScamColors.ActiveGreen else ScamColors.WarningAmber,
                        backgroundColor = if (connected) ScamColors.ActiveGreenSoft else ScamColors.WarningAmberSoft
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ScamColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = endpointIcon(selectedEndpoint, direction),
                        contentDescription = null,
                        tint = if (selectedEndpoint?.isBluetooth == true || selectedEndpoint?.isAppBridge == true) {
                            ScamColors.ElectricBlue
                        } else {
                            ScamColors.TextPrimary
                        }
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedEndpoint?.name ?: "Kein passendes Gerät erkannt",
                        style = MaterialTheme.typography.titleMedium,
                        color = ScamColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = selectedEndpoint?.let { ep ->
                            val sr = ep.sampleRates.maxOrNull()?.let { "${it / 1000} kHz" } ?: "48 kHz"
                            val ch = if (ep.channelCounts.contains(2)) "Stereo" else "Mono"
                            "${ep.transportDescription} • $sr • $ch"
                        } ?: "Tippen zum Auswählen (${availableEndpoints.size} verfügbar)",
                        style = MaterialTheme.typography.bodySmall,
                        color = ScamColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = "Gerät auswählen",
                    tint = ScamColors.TextSecondary
                )
            }
        }
    }

    if (showSheet) {
        EndpointPickerBottomSheet(
            title = title,
            selectedId = selectedEndpoint?.id,
            endpoints = availableEndpoints,
            onSelect = { ep ->
                onEndpointSelected(ep)
                showSheet = false
            },
            onDismiss = { showSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EndpointPickerBottomSheet(
    title: String,
    selectedId: String?,
    endpoints: List<AudioEndpoint>,
    onSelect: (AudioEndpoint) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ScamColors.SurfaceGraphite,
        contentColor = ScamColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "$title auswählen",
                style = MaterialTheme.typography.headlineSmall,
                color = ScamColors.TextPrimary
            )
            if (endpoints.isEmpty()) {
                Text(
                    text = "Aktuell sind keine kompatiblen Geräte für diesen Betriebsmodus verfügbar.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ScamColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                endpoints.forEach { ep ->
                    val isSelected = ep.id == selectedId
                    val isSelectable = ep.unavailabilityReason == null
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = isSelectable) { onSelect(ep) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) ScamColors.ElectricBlueSoft else ScamColors.SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) ScamColors.ElectricBlue else ScamColors.BorderSubtle
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = ep.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isSelectable) ScamColors.TextPrimary else ScamColors.TextMuted,
                                    modifier = Modifier.weight(1f)
                                )
                                if (ep.isAppBridge) {
                                    StatusBadge(
                                        label = "RFCOMM Bridge",
                                        color = ScamColors.ElectricBlue,
                                        backgroundColor = ScamColors.ElectricBlueSoft
                                    )
                                } else if (ep.isConnected) {
                                    StatusBadge(
                                        label = "Verbunden",
                                        color = ScamColors.ActiveGreen,
                                        backgroundColor = ScamColors.ActiveGreenSoft
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = ep.unavailabilityReason ?: ep.transportDescription,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ep.unavailabilityReason != null) {
                                    ScamColors.WarningAmber
                                } else {
                                    ScamColors.TextSecondary
                                }
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
fun AppToAppBridgeCard(
    bridgeStatus: AppBridgeStatus,
    pairedDevices: List<BluetoothDevice>,
    onDirectionChanged: (BridgeDirection) -> Unit,
    onToggleListening: (Boolean) -> Unit,
    onConnectPeer: (BluetoothDevice) -> Unit,
    onRequestDiscoverable: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showPeerPicker by remember { mutableStateOf(false) }

    val stateColor = when (bridgeStatus.state) {
        AppBridgeState.CONNECTED -> ScamColors.ActiveGreen
        AppBridgeState.LISTENING, AppBridgeState.CONNECTING -> ScamColors.ElectricBlue
        AppBridgeState.RECONNECTING -> ScamColors.WarningAmber
        AppBridgeState.ERROR -> ScamColors.ErrorRed
        AppBridgeState.INACTIVE -> ScamColors.TextMuted
    }
    val stateBg = when (bridgeStatus.state) {
        AppBridgeState.CONNECTED -> ScamColors.ActiveGreenSoft
        AppBridgeState.LISTENING, AppBridgeState.CONNECTING -> ScamColors.ElectricBlueSoft
        AppBridgeState.RECONNECTING -> ScamColors.WarningAmberSoft
        AppBridgeState.ERROR -> ScamColors.ErrorRedSoft
        AppBridgeState.INACTIVE -> ScamColors.SurfaceElevated
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(1.dp, ScamColors.ElectricBlue.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "APP-TO-APP-BRIDGE (RFCOMM)",
                        style = MaterialTheme.typography.labelMedium,
                        color = ScamColors.ElectricBlue
                    )
                    Text(
                        text = "Verbindung zwischen zwei ScamBluetooth-Installationen",
                        style = MaterialTheme.typography.bodySmall,
                        color = ScamColors.TextSecondary
                    )
                }
                Switch(
                    checked = bridgeStatus.enabled,
                    onCheckedChange = onToggleListening,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ScamColors.ElectricBlue,
                        uncheckedThumbColor = ScamColors.TextSecondary,
                        uncheckedTrackColor = ScamColors.SurfaceElevated
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(
                    label = if (bridgeStatus.state == AppBridgeState.CONNECTED && bridgeStatus.connectedPeerName != null) {
                        "Verbunden: ${bridgeStatus.connectedPeerName}"
                    } else {
                        bridgeStatus.state.label
                    },
                    color = stateColor,
                    backgroundColor = stateBg
                )
                StatusBadge(
                    label = "Kein A2DP/HFP-Profil",
                    color = ScamColors.TextSecondary,
                    backgroundColor = ScamColors.SurfaceElevated
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BridgeDirection.entries.forEach { dir ->
                    val selected = dir == bridgeStatus.direction
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) ScamColors.ElectricBlueSoft else ScamColors.SurfaceElevated)
                            .border(
                                1.dp,
                                if (selected) ScamColors.ElectricBlue else ScamColors.BorderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onDirectionChanged(dir) }
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = dir.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) ScamColors.ElectricBlue else ScamColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (bridgeStatus.packetsTransferred > 0L) {
                Text(
                    text = "Übertragene Audio-Pakete: ${bridgeStatus.packetsTransferred}",
                    style = TabularNumberStyle.copy(fontSize = 11.sp),
                    color = ScamColors.TextSecondary
                )
            }

            if (bridgeStatus.lastError != null) {
                Text(
                    text = bridgeStatus.lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = ScamColors.ErrorRed
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showPeerPicker = true },
                    border = BorderStroke(1.dp, ScamColors.BorderStrong),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BluetoothConnected,
                        contentDescription = null,
                        tint = ScamColors.ElectricBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Gegenstelle wählen",
                        style = MaterialTheme.typography.labelMedium,
                        color = ScamColors.TextPrimary
                    )
                }
                OutlinedButton(
                    onClick = onRequestDiscoverable,
                    border = BorderStroke(1.dp, ScamColors.BorderSubtle),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "Sichtbar",
                        style = MaterialTheme.typography.labelMedium,
                        color = ScamColors.ElectricBlue
                    )
                }
            }
        }
    }

    if (showPeerPicker) {
        PairedPeerPickerSheet(
            title = "Gekoppelte ScamBluetooth-Gegenstelle",
            pairedDevices = pairedDevices,
            onSelectDevice = { dev ->
                onConnectPeer(dev)
                showPeerPicker = false
            },
            onDismiss = { showPeerPicker = false }
        )
    }
}

@Composable
fun BluetoothIdentityRolesCard(
    speaker: VirtualIdentityStatus,
    microphone: VirtualIdentityStatus,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(1.dp, ScamColors.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "SYSTEM-BLUETOOTH-ROLLEN (OHNE GEGEN-APP)",
                style = MaterialTheme.typography.labelMedium,
                color = ScamColors.TextSecondary
            )

            LockedOrNativeRoleRow(status = speaker)
            HorizontalDivider(color = ScamColors.BorderSubtle)
            LockedOrNativeRoleRow(status = microphone)
        }
    }
}

@Composable
private fun LockedOrNativeRoleRow(status: VirtualIdentityStatus) {
    val available = status.availability == RoleAvailability.AVAILABLE
    val badgeColor = when (status.availability) {
        RoleAvailability.AVAILABLE -> ScamColors.ActiveGreen
        RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED,
        RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED -> ScamColors.WarningAmber
        RoleAvailability.BLUETOOTH_DISABLED,
        RoleAvailability.PERMISSION_MISSING -> ScamColors.ErrorRed
    }
    val badgeBg = when (status.availability) {
        RoleAvailability.AVAILABLE -> ScamColors.ActiveGreenSoft
        RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED,
        RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED -> ScamColors.WarningAmberSoft
        RoleAvailability.BLUETOOTH_DISABLED,
        RoleAvailability.PERMISSION_MISSING -> ScamColors.ErrorRedSoft
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = status.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (available) ScamColors.TextPrimary else ScamColors.TextSecondary
                )
                Text(
                    text = status.roleDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = ScamColors.TextMuted
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (!status.canToggle) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Vom System gesperrt",
                    tint = ScamColors.WarningAmber,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        StatusBadge(
            label = status.reasonTitle,
            color = badgeColor,
            backgroundColor = badgeBg
        )

        if (status.reasonDetails.isNotBlank()) {
            Text(
                text = status.reasonDetails,
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.TextSecondary
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PairedPeerPickerSheet(
    title: String,
    pairedDevices: List<BluetoothDevice>,
    onSelectDevice: (BluetoothDevice) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ScamColors.SurfaceGraphite,
        contentColor = ScamColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "Wähle ein gekoppeltes Android-Gerät, auf dem ebenfalls ScamBluetooth im Modus App-to-App-Bridge geöffnet ist.",
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.TextSecondary
            )
            if (pairedDevices.isEmpty()) {
                Text(
                    text = "Keine gekoppelten Bluetooth-Geräte gefunden.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ScamColors.WarningAmber,
                    modifier = Modifier.padding(vertical = 14.dp)
                )
            } else {
                pairedDevices.forEach { dev ->
                    val name = runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Unbekanntes Gerät"
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectDevice(dev) },
                        shape = RoundedCornerShape(12.dp),
                        color = ScamColors.SurfaceElevated,
                        border = BorderStroke(1.dp, ScamColors.BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bluetooth,
                                contentDescription = null,
                                tint = ScamColors.ElectricBlue
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(text = name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = dev.address,
                                    style = TabularNumberStyle.copy(fontSize = 12.sp),
                                    color = ScamColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
fun InternalAudioBusCard(
    telemetry: AudioTelemetry,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ScamColors.SurfaceMuted,
        border = BorderStroke(1.dp, ScamColors.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Rounded.SettingsInputComponent,
                    contentDescription = null,
                    tint = ScamColors.ElectricBlue,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "INTERNER AUDIO-BUS (NICHT SYSTEMWEIT)",
                    style = MaterialTheme.typography.labelMedium,
                    color = ScamColors.TextSecondary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = telemetry.internalInputBusName,
                    style = MaterialTheme.typography.titleSmall,
                    color = ScamColors.TextPrimary
                )
                Text(
                    text = "→  ${telemetry.audioApiLabel}  →",
                    style = TabularNumberStyle.copy(fontSize = 11.sp),
                    color = ScamColors.ElectricBlue
                )
                Text(
                    text = telemetry.internalOutputBusName,
                    style = MaterialTheme.typography.titleSmall,
                    color = ScamColors.TextPrimary
                )
            }
            Text(
                text = "Android erlaubt Drittanbieter-Apps ohne Root keine globalen System-Audiotreiber. Diese Schnittstellen arbeiten ausschließlich innerhalb von ScamBluetooth.",
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.TextMuted
            )
        }
    }
}

@Composable
fun LiveTelemetryCard(
    telemetry: AudioTelemetry,
    compactMeters: Boolean,
    inputGain: Float,
    outputGain: Float,
    showDiagnostics: Boolean,
    onGainChanged: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(1.dp, ScamColors.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AUDIO-PEGEL & LATENZ",
                    style = MaterialTheme.typography.labelMedium,
                    color = ScamColors.TextSecondary
                )
                val latText = if (telemetry.isRunning) {
                    val tag = if (telemetry.isLatencyMeasured) "gemessen" else "geschätzt"
                    String.format(Locale.GERMANY, "%.1f ms (%s)", telemetry.latencyMs, tag)
                } else {
                    "— ms"
                }
                Text(
                    text = latText,
                    style = TabularNumberStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    color = if (telemetry.isRunning) ScamColors.ActiveGreen else ScamColors.TextSecondary
                )
            }

            AudioLevelMeterRow(
                label = "Input-Pegel",
                rmsDb = if (telemetry.isRunning) telemetry.inputRmsDb else -90.0,
                peakDb = if (telemetry.isRunning) telemetry.inputPeakDb else -90.0,
                compact = compactMeters
            )

            AudioLevelMeterRow(
                label = "Output-Pegel",
                rmsDb = if (telemetry.isRunning) telemetry.outputRmsDb else -90.0,
                peakDb = if (telemetry.isRunning) telemetry.outputPeakDb else -90.0,
                compact = compactMeters
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Input Gain (${String.format(Locale.GERMANY, "%.0f%%", inputGain * 100)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = ScamColors.TextSecondary
                    )
                    Slider(
                        value = inputGain,
                        onValueChange = { onGainChanged(it, outputGain) },
                        valueRange = 0.0f..2.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = ScamColors.ElectricBlue,
                            activeTrackColor = ScamColors.ElectricBlue
                        )
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Output Gain (${String.format(Locale.GERMANY, "%.0f%%", outputGain * 100)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = ScamColors.TextSecondary
                    )
                    Slider(
                        value = outputGain,
                        onValueChange = { onGainChanged(inputGain, it) },
                        valueRange = 0.0f..2.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = ScamColors.ElectricBlue,
                            activeTrackColor = ScamColors.ElectricBlue
                        )
                    )
                }
            }

            if (showDiagnostics) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ScamColors.SurfaceElevated)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricMiniCell("Sample-Rate", "${telemetry.actualSampleRate} Hz")
                    MetricMiniCell("Puffer", "${telemetry.bufferFrames} Fr")
                    MetricMiniCell("Kanäle", "${telemetry.inputChannels}→${telemetry.outputChannels}")
                    MetricMiniCell("XRuns", "${telemetry.xrunCount}")
                }
            }
        }
    }
}

@Composable
private fun MetricMiniCell(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = ScamColors.TextMuted)
        Text(
            text = value,
            style = TabularNumberStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            color = ScamColors.TextPrimary
        )
    }
}

@Composable
private fun AudioLevelMeterRow(
    label: String,
    rmsDb: Double,
    peakDb: Double,
    compact: Boolean
) {
    val normRms = ((rmsDb + 60.0) / 60.0).toFloat().coerceIn(0f, 1f)
    val animatedLevel by animateFloatAsState(
        targetValue = normRms,
        animationSpec = tween(70),
        label = "meter_level"
    )
    val meterColor = when {
        peakDb > -3.0 -> ScamColors.ErrorRed
        peakDb > -12.0 -> ScamColors.WarningAmber
        else -> ScamColors.ActiveGreen
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = ScamColors.TextSecondary)
            Text(
                text = String.format(Locale.GERMANY, "%.1f dBFS", rmsDb),
                style = TabularNumberStyle.copy(fontSize = 11.sp),
                color = ScamColors.TextSecondary
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 6.dp else 10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(ScamColors.SurfaceElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedLevel)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(5.dp))
                    .background(meterColor)
            )
        }
    }
}

@Composable
fun TransportControlBar(
    serviceStatus: ServiceStatus,
    canStart: Boolean,
    blockingReason: String?,
    warningMessage: String?,
    errorMessage: String?,
    statusBanner: String?,
    onToggleRouting: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = serviceStatus == ServiceStatus.ROUTING_ACTIVE ||
        serviceStatus == ServiceStatus.RECONNECTING

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (errorMessage != null) {
            MessageBanner(
                text = errorMessage,
                isError = true,
                onDismiss = onDismissError
            )
        } else if (!canStart && blockingReason != null && !isActive) {
            MessageBanner(
                text = blockingReason,
                isError = false,
                onDismiss = null
            )
        } else if (statusBanner != null) {
            MessageBanner(
                text = statusBanner,
                isError = false,
                onDismiss = onDismissError
            )
        } else if (warningMessage != null) {
            MessageBanner(
                text = warningMessage,
                isError = false,
                onDismiss = null
            )
        }

        Button(
            onClick = onToggleRouting,
            enabled = isActive || canStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isActive) ScamColors.ErrorRed else ScamColors.ElectricBlue,
                disabledContainerColor = ScamColors.SurfaceElevated,
                contentColor = Color.White,
                disabledContentColor = ScamColors.TextMuted
            )
        ) {
            Icon(
                imageVector = if (isActive) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = null
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when (serviceStatus) {
                    ServiceStatus.ROUTING_ACTIVE -> "Audio-Übertragung stoppen"
                    ServiceStatus.RECONNECTING -> "Wiederverbindung abbrechen"
                    else -> "Audio-Übertragung starten"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun MessageBanner(
    text: String,
    isError: Boolean,
    onDismiss: (() -> Unit)?
) {
    val accent = if (isError) ScamColors.ErrorRed else ScamColors.WarningAmber
    val bg = if (isError) ScamColors.ErrorRedSoft else ScamColors.WarningAmberSoft

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            if (onDismiss != null) {
                TextButton(onClick = onDismiss) {
                    Text("OK", color = accent, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun PermissionOnboardingCard(
    permissions: PermissionStatus,
    onRequestPermissions: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(1.dp, ScamColors.ElectricBlue.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Erstkonfiguration & Berechtigungen",
                    style = MaterialTheme.typography.titleMedium,
                    color = ScamColors.TextPrimary
                )
                if (permissions.allRequiredGranted) {
                    TextButton(onClick = onDismiss) {
                        Text("Schließen", color = ScamColors.ElectricBlue)
                    }
                }
            }
            Text(
                text = "Für Echtzeit-Audio-Routing und Hintergrund-Überwachung benötigt ScamBluetooth Mikrofon-, Bluetooth- und Benachrichtigungsrechte.",
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.TextSecondary
            )

            PermissionCheckLine("Mikrofon (Audio-Aufnahme)", permissions.recordAudioGranted)
            PermissionCheckLine("Bluetooth-Verbindungen & Scan", permissions.bluetoothConnectGranted && permissions.bluetoothScanGranted)
            PermissionCheckLine("Status-Benachrichtigungen", permissions.notificationsGranted)
            PermissionCheckLine("Akku-Optimierung deaktiviert (empfohlen)", permissions.batteryOptimizationIgnored)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!permissions.allRequiredGranted || !permissions.notificationsGranted) {
                    Button(
                        onClick = onRequestPermissions,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = ScamColors.ElectricBlue)
                    ) {
                        Text("Rechte erteilen")
                    }
                }
                if (!permissions.batteryOptimizationIgnored) {
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, ScamColors.BorderStrong)
                    ) {
                        Text("Akku-Ausnahme", color = ScamColors.TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionCheckLine(label: String, granted: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
            contentDescription = null,
            tint = if (granted) ScamColors.ActiveGreen else ScamColors.WarningAmber,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (granted) ScamColors.TextPrimary else ScamColors.TextSecondary
        )
    }
}

private fun endpointIcon(endpoint: AudioEndpoint?, direction: EndpointDirection): ImageVector {
    if (endpoint == null) {
        return if (direction == EndpointDirection.INPUT) Icons.Rounded.Mic else Icons.Rounded.Speaker
    }
    return when (endpoint.kind) {
        EndpointKind.BRIDGE_PEER_INPUT,
        EndpointKind.BRIDGE_PEER_OUTPUT -> Icons.Rounded.SwapHoriz
        EndpointKind.BLUETOOTH_EXTERNAL_SOURCE -> Icons.Rounded.BluetoothConnected
        EndpointKind.BLUETOOTH_EXTERNAL_OUTPUT -> Icons.Rounded.Headphones
        EndpointKind.PHYSICAL_INPUT ->
            if (endpoint.transportDescription.contains("USB", ignoreCase = true)) Icons.Rounded.Usb else Icons.Rounded.Mic
        EndpointKind.PHYSICAL_OUTPUT ->
            if (endpoint.transportDescription.contains("USB", ignoreCase = true)) Icons.Rounded.Usb else Icons.Rounded.Speaker
    }
}
