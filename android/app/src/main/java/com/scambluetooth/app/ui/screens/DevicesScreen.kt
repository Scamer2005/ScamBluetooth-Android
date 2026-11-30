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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.scambluetooth.app.model.SppBridgeState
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
                Column {
                    Text(
                        text = "Geräte & Profile",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ScamColors.TextPrimary
                    )
                    Text(
                        text = "Getrennte Erfassung externer Bluetooth-Geräte & eigener Identitäten",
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
            SectionTitle("EIGENE VIRTUELLE SCAMBLUETOOTH-IDENTITÄTEN")
        }
        item {
            VirtualDeviceInfoCard(state.speakerIdentity)
        }
        item {
            VirtualDeviceInfoCard(state.microphoneIdentity)
        }

        item {
            SectionTitle("EXTERNE BLUETOOTH-AUDIOQUELLEN (${state.inventory.externalBluetoothSources.size})")
        }
        if (state.inventory.externalBluetoothSources.isEmpty()) {
            item {
                EmptySectionHint("Keine aktiven externen Bluetooth-Mikrofone/Quellen (HFP/BLE) erkannt.")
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
                EmptySectionHint("Keine verbundenen externen Bluetooth-Lautsprecher/Kopfhörer (A2DP/BLE) erkannt.")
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
private fun VirtualDeviceInfoCard(status: VirtualIdentityStatus) {
    val active = status.sppState == SppBridgeState.CONNECTED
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
                    text = status.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = ScamColors.TextPrimary
                )
                StatusBadge(
                    label = if (active) "Verbunden" else status.sppState.label,
                    color = if (active) ScamColors.ActiveGreen else ScamColors.ElectricBlue,
                    backgroundColor = if (active) ScamColors.ActiveGreenSoft else ScamColors.ElectricBlueSoft
                )
            }
            Text(
                text = status.roleDescription,
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.TextSecondary
            )
            Text(
                text = "OS-Status: ${status.osNativeSupport.label}",
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.WarningAmber
            )
        }
    }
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
