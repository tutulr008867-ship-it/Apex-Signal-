package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AlertLogItem
import com.example.domain.MarketCatalog
import com.example.domain.SignalOutcome
import com.example.domain.TradeSignal
import com.example.domain.formatPrice
import com.example.domain.formatSignedPct
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.GoldTarget
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseBear
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AlertsScreen(
    alerts: List<AlertLogItem>,
    closedSignals: List<TradeSignal>,
    onOpenSymbol: (String) -> Unit,
    onClearAlerts: () -> Unit,
    onClearHistory: () -> Unit
) {
    var segment by rememberSaveable { mutableIntStateOf(0) } // 0 = Alerts, 1 = TP/SL History

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("alerts_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Segmented toggle + clear button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianSurface)
                        .border(1.dp, ObsidianBorder, RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SegmentTab(
                        label = "Alerts (${alerts.size})",
                        selected = segment == 0,
                        onClick = { segment = 0 },
                        modifier = Modifier.weight(1f).testTag("segment_alerts")
                    )
                    SegmentTab(
                        label = "History (${closedSignals.size})",
                        selected = segment == 1,
                        onClick = { segment = 1 },
                        modifier = Modifier.weight(1f).testTag("segment_history")
                    )
                }
                IconButton(
                    onClick = { if (segment == 0) onClearAlerts() else onClearHistory() },
                    modifier = Modifier.testTag("clear_alerts_history_button")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = if (segment == 0) "Clear alerts" else "Clear history",
                        tint = TextSecondary
                    )
                }
            }
        }

        if (segment == 0) {
            if (alerts.isEmpty()) {
                item {
                    EmptyLedgerCard(
                        title = "No alerts logged yet",
                        subtitle = "Entry triggers, TP1 milestones, TP/SL hits, and auto-rotated setups appear here and fire push notifications."
                    )
                }
            } else {
                items(alerts, key = { it.id }) { item ->
                    AlertLogCard(item = item, onClick = { onOpenSymbol(item.symbol) })
                }
            }
        } else {
            if (closedSignals.isEmpty()) {
                item {
                    EmptyLedgerCard(
                        title = "No closed TP/SL records yet",
                        subtitle = "Once an active signal hits Take Profit or Stop Loss, it is recorded here and a new entry auto-rotates."
                    )
                }
            } else {
                items(closedSignals, key = { it.id }) { sig ->
                    ClosedSignalCard(signal = sig, onClick = { onOpenSymbol(sig.symbol) })
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun SegmentTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) ObsidianSurfaceHigh else ObsidianVoid.copy(alpha = 0f))
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) EmeraldBull.copy(alpha = 0.45f) else ObsidianVoid.copy(alpha = 0f),
                shape = RoundedCornerShape(9.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) TextPrimary else TextSecondary
        )
    }
}

@Composable
private fun AlertLogCard(item: AlertLogItem, onClick: () -> Unit) {
    val (accent, icon) = when (item.type) {
        "TP_HIT" -> EmeraldBull to Icons.Rounded.CheckCircle
        "SL_HIT" -> RoseBear to Icons.Rounded.TrendingDown
        "AUTO_ROTATE" -> CyanAccent to Icons.Rounded.AutoMode
        "TP1_MILESTONE" -> GoldTarget to Icons.Rounded.TrendingUp
        else -> EmeraldBull to Icons.Rounded.NotificationsActive
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianSurface)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatTimestamp(item.timestamp),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = TextTertiary
                )
            }
            Text(
                text = item.message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun ClosedSignalCard(signal: TradeSignal, onClick: () -> Unit) {
    val dec = MarketCatalog.bySymbol(signal.symbol).decimals
    val isWin = signal.outcome != SignalOutcome.SL_HIT
    val accent = if (isWin) EmeraldBull else RoseBear

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianSurface)
            .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = signal.outcome.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }
                Text(
                    text = "${signal.symbol} (${signal.direction.label})",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
            }
            Text(
                text = formatSignedPct(signal.pnlPercent),
                style = MaterialTheme.typography.labelLarge,
                color = accent
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Entry ${formatPrice(signal.entryPrice, dec)} -> Exit ${formatPrice(signal.exitPrice ?: signal.livePrice, dec)}",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Text(
                text = formatTimestamp(signal.closedAtMillis ?: signal.createdAtMillis),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = TextTertiary
            )
        }
    }
}

@Composable
private fun EmptyLedgerCard(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianSurface)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            Icons.Rounded.NotificationsActive,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(32.dp)
        )
        Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}

private fun formatTimestamp(millis: Long): String {
    val fmt = SimpleDateFormat("HH:mm", Locale.US)
    return fmt.format(Date(millis))
}
