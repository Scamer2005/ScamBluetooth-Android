package com.scambluetooth.app.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.BluetoothRoleCapability
import com.scambluetooth.app.model.RoleAvailability
import com.scambluetooth.app.model.VirtualIdentityStatus
import com.scambluetooth.app.service.ScamBluetoothState
import com.scambluetooth.app.ui.components.StatusBadge
import com.scambluetooth.app.ui.theme.ScamColors
import com.scambluetooth.app.ui.theme.TabularNumberStyle

@Composable
fun DevicesScreen(
    state: ScamBluetoothState,
    onRefreshDevices: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Geräte & Systemrollen",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ScamColors.TextPrimary
                    )
                    Text(
                        text = "Echte Bluetooth-Profile, Gerätefähigkeiten & lokale Schnittstellen",
                        style = MaterialTheme.typography.bodySmall,
                        color = ScamColors.TextSecondary
                    )
                }
                IconButton(onClick = onRefreshDevices) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Geräte aktualisieren",
                        tint = ScamColors.ElectricBlue
                    )
                }
            }
        }

        item {
            SectionTitle("BLUETOOTH-ROLLEN & SYSTEMPRÜFUNG")
        }
        items(state.inventory.roleCapabilities, key = { it.role.name }) { capability ->
            RoleCapabilityCard(capability)
        }

        item {
            SectionTitle("SCAMBLUETOOTH SPEAKER & MICROPHONE (SYSTEMROLLEN)")
        }
        item {
            VirtualIdentityInfoCard(state.inventory.speakerIdentity)
        }
        item {
            VirtualIdentityInfoCard(state.inventory.microphoneIdentity)
        }

        item {
            SectionTitle("EXTERNE BLUETOOTH-AUDIOQUELLEN (${state.inventory.externalBluetoothSources.size})")
        }
        if (state.inventory.externalBluetoothSources.isEmpty()) {
            item {
                EmptySectionHint("Keine aktiven externen Bluetooth-Mikrofone/Quellen (HFP Audio Gateway / LE Audio) erkannt.")
            }
        } else {
            items(state.inventory.externalBluetoothSources, key = { it.id }) { ep ->
                EndpointDetailCard(ep)
            }
        }

        item {
            SectionTitle("EXTERNE BLUETOOTH-AUDIOAUSGÄNGE (${state.inventory.externalBluetoothOutputs.size})")
        }
        if (state.inventory.externalBluetoothOutputs.isEmpty()) {
            item {
                EmptySectionHint("Keine verbundenen externen Bluetooth-Lautsprecher/Kopfhörer (A2DP Source / HFP / LE Audio) erkannt.")
            }
        } else {
            items(state.inventory.externalBluetoothOutputs, key = { it.id }) { ep ->
                EndpointDetailCard(ep)
            }
        }

        item {
            SectionTitle("PHYSISCHE AUDIO-SCHNITTSTELLEN")
        }
        items(state.inventory.physicalInputs + state.inventory.physicalOutputs, key = { it.id }) { ep ->
            EndpointDetailCard(ep)
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = ScamColors.TextSecondary,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun EmptySectionHint(text: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ScamColors.SurfaceMuted,
        border = BorderStroke(1.dp, ScamColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = ScamColors.TextMuted,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@Composable
private fun RoleCapabilityCard(capability: BluetoothRoleCapability) {
    val badgeColor = roleBadgeColor(capability.availability)
    val badgeBg = roleBadgeBg(capability.availability)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(1.dp, ScamColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = capability.role.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = ScamColors.TextPrimary
                    )
                    Text(
                        text = capability.role.directionLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = ScamColors.ElectricBlue
                    )
                }
                StatusBadge(
                    label = capability.availability.label,
                    color = badgeColor,
                    backgroundColor = badgeBg
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusBadge(
                    label = if (capability.isPublicApiAccessible) "Öffentliche API" else "System-API (@SystemApi)",
                    color = if (capability.isPublicApiAccessible) ScamColors.ActiveGreen else ScamColors.WarningAmber,
                    backgroundColor = if (capability.isPublicApiAccessible) ScamColors.ActiveGreenSoft else ScamColors.WarningAmberSoft
                )
                if (capability.isDeviceDependent) {
                    StatusBadge(
                        label = "Geräte-/OS-abhängig",
                        color = ScamColors.TextSecondary,
                        backgroundColor = ScamColors.SurfaceElevated
                    )
                }
            }

            Text(
                text = capability.technicalReason,
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.TextSecondary
            )
        }
    }
}

@Composable
private fun VirtualIdentityInfoCard(status: VirtualIdentityStatus) {
    val badgeColor = roleBadgeColor(status.availability)
    val badgeBg = roleBadgeBg(status.availability)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(1.dp, ScamColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!status.canToggle) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Systemrolle gesperrt",
                            tint = ScamColors.WarningAmber,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = status.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = ScamColors.TextPrimary
                    )
                }
                StatusBadge(
                    label = status.reasonTitle,
                    color = badgeColor,
                    backgroundColor = badgeBg
                )
            }
            Text(
                text = status.roleDescription,
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.TextSecondary
            )
            if (status.reasonDetails.isNotBlank()) {
                Text(
                    text = status.reasonDetails,
                    style = MaterialTheme.typography.bodySmall,
                    color = ScamColors.TextMuted
                )
            }
        }
    }
}

private fun roleBadgeColor(availability: RoleAvailability) = when (availability) {
    RoleAvailability.AVAILABLE -> ScamColors.ActiveGreen
    RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED,
    RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED -> ScamColors.WarningAmber
    RoleAvailability.BLUETOOTH_DISABLED,
    RoleAvailability.PERMISSION_MISSING -> ScamColors.ErrorRed
}

private fun roleBadgeBg(availability: RoleAvailability) = when (availability) {
    RoleAvailability.AVAILABLE -> ScamColors.ActiveGreenSoft
    RoleAvailability.SYSTEM_PRIVILEGE_REQUIRED,
    RoleAvailability.HARDWARE_OR_OS_UNSUPPORTED -> ScamColors.WarningAmberSoft
    RoleAvailability.BLUETOOTH_DISABLED,
    RoleAvailability.PERMISSION_MISSING -> ScamColors.ErrorRedSoft
}

@Composable
private fun EndpointDetailCard(endpoint: AudioEndpoint) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(1.dp, ScamColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = endpoint.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = ScamColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                StatusBadge(
                    label = if (endpoint.isConnected) "Verbunden" else "Getrennt",
                    color = if (endpoint.isConnected) ScamColors.ActiveGreen else ScamColors.ErrorRed,
                    backgroundColor = if (endpoint.isConnected) ScamColors.ActiveGreenSoft else ScamColors.ErrorRedSoft
                )
            }
            Text(
                text = endpoint.transportDescription,
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.ElectricBlue
            )
            val details = buildString {
                if (endpoint.bluetoothAddress != null) {
                    append("MAC: ${endpoint.bluetoothAddress} • ")
                }
                if (endpoint.audioDeviceId > 0) {
                    append("Device-ID: ${endpoint.audioDeviceId} • ")
                }
                append("Raten: ${endpoint.sampleRates.joinToString("/") { "${it / 1000}k" }} • ")
                append("Kanäle: ${endpoint.channelCounts.joinToString("/")}")
            }
            Text(
                text = details,
                style = TabularNumberStyle.copy(fontSize = 11.sp),
                color = ScamColors.TextSecondary
            )
        }
    }
}
