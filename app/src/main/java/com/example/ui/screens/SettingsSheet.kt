package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.EngineSettings
import com.example.domain.RiskRewardMode
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    settings: EngineSettings,
    hasNotificationPermission: Boolean,
    firebaseConfigStatus: com.example.ai.FirebaseConfigStatus,
    onOpenFirebaseConfig: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onTogglePushAlerts: (Boolean) -> Unit,
    onToggleAutoRotate: (Boolean) -> Unit,
    onSelectRiskReward: (RiskRewardMode) -> Unit,
    onSelectRefreshInterval: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Signal Engine Settings",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )

            // Push Alerts Toggle
            SettingToggleRow(
                title = "Entry & TP/SL Push Alerts",
                subtitle = if (hasNotificationPermission) {
                    "Send high-priority notifications on entries and targets"
                } else {
                    "Tap to allow Android notification permission"
                },
                checked = settings.pushAlertsEnabled && hasNotificationPermission,
                onCheckedChange = { enabled ->
                    if (enabled && !hasNotificationPermission) {
                        onRequestNotificationPermission()
                    }
                    onTogglePushAlerts(enabled)
                },
                modifier = Modifier.testTag("switch_push_alerts")
            )

            // Auto-Rotate on TP/SL
            SettingToggleRow(
                title = "Auto-Rotate After TP / SL",
                subtitle = "Automatically generate a fresh entry setup whenever a trade closes",
                checked = settings.autoRotateEnabled,
                onCheckedChange = onToggleAutoRotate,
                modifier = Modifier.testTag("switch_auto_rotate")
            )

            // Risk/Reward Profile
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "RISK / REWARD PROFILE",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RiskRewardMode.entries.forEach { mode ->
                        val selected = settings.riskRewardMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectRiskReward(mode) },
                            label = {
                                Text(mode.label, style = MaterialTheme.typography.titleSmall)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EmeraldBull.copy(alpha = 0.16f),
                                selectedLabelColor = EmeraldBull,
                                containerColor = ObsidianSurfaceHigh,
                                labelColor = TextSecondary
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("rr_chip_${mode.name}")
                        )
                    }
                }
            }

            // Refresh Interval
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "LIVE SCAN INTERVAL",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(10, 20, 30, 60).forEach { sec ->
                        val selected = settings.refreshIntervalSeconds == sec
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectRefreshInterval(sec) },
                            label = { Text("${sec}s", style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanAccent.copy(alpha = 0.16f),
                                selectedLabelColor = CyanAccent,
                                containerColor = ObsidianSurfaceHigh,
                                labelColor = TextSecondary
                            ),
                            modifier = Modifier.weight(1f).testTag("interval_chip_${sec}s")
                        )
                    }
                }
            }

            // Firebase Config (google-services.json) import/paste
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    onDismiss()
                    onOpenFirebaseConfig()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_import_firebase_json_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                val label = if (firebaseConfigStatus.isInitialized) {
                    "Firebase JSON: ${firebaseConfigStatus.projectId ?: "Connected"} (Edit)"
                } else {
                    "Import / Paste google-services.json"
                }
                Text(
                    text = label,
                    color = if (firebaseConfigStatus.isInitialized) EmeraldBull else CyanAccent,
                    style = MaterialTheme.typography.titleSmall
                )
            }

            Text(
                text = "Analytical tool only. Technical signals and AI commentary are not financial advice; verify risk sizing before live execution.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary
            )
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianSurfaceHigh)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianVoid,
                checkedTrackColor = EmeraldBull
            )
        )
    }
}
