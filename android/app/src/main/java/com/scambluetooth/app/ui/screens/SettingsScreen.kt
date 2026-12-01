package com.scambluetooth.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.scambluetooth.app.model.BufferPreset
import com.scambluetooth.app.model.DisconnectBehavior
import com.scambluetooth.app.model.SampleRateOption
import com.scambluetooth.app.service.ScamBluetoothState
import com.scambluetooth.app.ui.theme.ScamColors

@Composable
fun SettingsScreen(
    state: ScamBluetoothState,
    onSampleRateChanged: (SampleRateOption) -> Unit,
    onBufferPresetChanged: (BufferPreset) -> Unit,
    onPreferExclusiveChanged: (Boolean) -> Unit,
    onDisconnectBehaviorChanged: (DisconnectBehavior) -> Unit,
    onBridgeAutoReconnectChanged: (Boolean) -> Unit,
    onBackgroundMonitoringChanged: (Boolean) -> Unit,
    onAutoStartOnBootChanged: (Boolean) -> Unit,
    onShowTelemetryInNotifChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
    onCompactMetersChanged: (Boolean) -> Unit,
    onShowDiagnosticsChanged: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit,
    onStopBackgroundService: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = state.settings

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp)
    ) {
        item {
            Text(
                text = "Einstellungen",
                style = MaterialTheme.typography.headlineSmall,
                color = ScamColors.TextPrimary
            )
        }

        item {
            SettingsCard(title = "AUDIO-PUFFER & LATENZ") {
                BufferPreset.entries.forEach { preset ->
                    RadioOptionRow(
                        title = preset.label,
                        subtitle = preset.hint,
                        selected = settings.bufferPreset == preset,
                        onClick = { onBufferPresetChanged(preset) }
                    )
                }
            }
        }

        item {
            SettingsCard(title = "SAMPLE-RATE") {
                SampleRateOption.entries.forEach { option ->
                    RadioOptionRow(
                        title = option.label,
                        subtitle = null,
                        selected = settings.sampleRateOption == option,
                        onClick = { onSampleRateChanged(option) }
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                SwitchOptionRow(
                    title = "Exklusiver AAudio-Modus bevorzugen",
                    subtitle = "Minimiert Hardware-Latenz über Oboe; fällt bei Bedarf automatisch zurück.",
                    checked = settings.preferExclusiveAudio,
                    onCheckedChange = onPreferExclusiveChanged
                )
            }
        }

        item {
            SettingsCard(title = "VERHALTEN BEI VERBINDUNGSABBRUCH") {
                DisconnectBehavior.entries.forEach { behavior ->
                    RadioOptionRow(
                        title = behavior.label,
                        subtitle = behavior.description,
                        selected = settings.disconnectBehavior == behavior,
                        onClick = { onDisconnectBehaviorChanged(behavior) }
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                SwitchOptionRow(
                    title = "App-to-App-Bridge automatisch neu verbinden",
                    subtitle = "Stellt RFCOMM-Verbindungen zur letzten bekannten Gegenstelle mit Backoff wieder her.",
                    checked = settings.bridgeAutoReconnect,
                    onCheckedChange = onBridgeAutoReconnectChanged
                )
            }
        }

        item {
            SettingsCard(title = "HINTERGRUNDBETRIEB & BENACHRICHTIGUNG") {
                SwitchOptionRow(
                    title = "Hintergrund-Überwachung aktivieren",
                    subtitle = "Hält Bluetooth-Erkennung aktiv, auch wenn das Fenster geschlossen wird.",
                    checked = settings.backgroundMonitoringEnabled,
                    onCheckedChange = onBackgroundMonitoringChanged
                )
                SwitchOptionRow(
                    title = "Nach Geräte-Neustart automatisch starten",
                    subtitle = "Startet nur die Bluetooth-Überwachung nach Booten (kein permanentes Audio).",
                    checked = settings.autoStartOnBoot,
                    onCheckedChange = onAutoStartOnBootChanged
                )
                SwitchOptionRow(
                    title = "Latenz in Benachrichtigung anzeigen",
                    subtitle = "Zeigt aktuelle Latenz und Modus direkt in der Statusleiste.",
                    checked = settings.showTelemetryInNotification,
                    onCheckedChange = onShowTelemetryInNotifChanged
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        border = BorderStroke(1.dp, ScamColors.BorderStrong),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (state.permissions.batteryOptimizationIgnored) {
                                "Akku-Ausnahme aktiv"
                            } else {
                                "Akku-Einstellung"
                            },
                            color = ScamColors.TextPrimary
                        )
                    }
                    OutlinedButton(
                        onClick = onStopBackgroundService,
                        border = BorderStroke(1.dp, ScamColors.ErrorRed.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ScamColors.ErrorRed),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Dienst stoppen")
                    }
                }
            }
        }

        item {
            SettingsCard(title = "OBERFLÄCHE (GUI)") {
                SwitchOptionRow(
                    title = "Bildschirm im Dashboard aktiv halten",
                    subtitle = "Verhindert automatisches Abschalten während der Pegelkontrolle.",
                    checked = settings.keepScreenOn,
                    onCheckedChange = onKeepScreenOnChanged
                )
                SwitchOptionRow(
                    title = "Kompakte Pegelanzeigen",
                    subtitle = "Schmalere Balken für mehr Übersicht auf kleineren Displays.",
                    checked = settings.compactMeters,
                    onCheckedChange = onCompactMetersChanged
                )
                SwitchOptionRow(
                    title = "Technische Audio-Diagnose einblenden",
                    subtitle = "Zeigt Sample-Rate, Puffer-Frames, Kanäle und XRuns auf dem Dashboard.",
                    checked = settings.showTechnicalDiagnostics,
                    onCheckedChange = onShowDiagnosticsChanged
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ScamColors.SurfaceGraphite,
        border = BorderStroke(1.dp, ScamColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = ScamColors.TextSecondary
            )
            content()
        }
    }
}

@Composable
private fun RadioOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = ScamColors.ElectricBlue,
                unselectedColor = ScamColors.TextSecondary
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = ScamColors.TextPrimary
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = ScamColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun SwitchOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = ScamColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ScamColors.TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = ScamColors.ElectricBlue,
                uncheckedThumbColor = ScamColors.TextSecondary,
                uncheckedTrackColor = ScamColors.SurfaceElevated
            )
        )
    }
}
