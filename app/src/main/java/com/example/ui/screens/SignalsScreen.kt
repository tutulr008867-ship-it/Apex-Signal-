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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CandlestickChart
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.EngineSettings
import com.example.domain.MarketCatalog
import com.example.domain.SignalDirection
import com.example.domain.TradeSignal
import com.example.domain.formatPrice
import com.example.domain.formatSignedPct
import com.example.ui.ApexUiState
import com.example.ui.PerformanceStats
import com.example.ui.components.ConfidenceBar
import com.example.ui.components.DirectionBadge
import com.example.ui.components.StatMiniCard
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.GoldTarget
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianBorderBright
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseBear
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlin.math.abs
import kotlin.math.max

@Composable
fun SignalsScreen(
    uiState: ApexUiState,
    activeSignals: List<TradeSignal>,
    stats: PerformanceStats,
    settings: EngineSettings,
    onOpenChart: (String) -> Unit,
    onRotateSignal: () -> Unit,
    onRetry: () -> Unit,
    onBrowseMarkets: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("signals_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Performance KPI Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatMiniCard(
                    label = "WIN RATE",
                    value = if (stats.totalClosed > 0) "${stats.winRatePct}%" else "--",
                    valueColor = if (stats.winRatePct >= 50) EmeraldBull else GoldTarget,
                    modifier = Modifier.weight(1f)
                )
                StatMiniCard(
                    label = "ACTIVE",
                    value = "${activeSignals.size}",
                    valueColor = CyanAccent,
                    modifier = Modifier.weight(1f)
                )
                StatMiniCard(
                    label = "AUTO-NEXT",
                    value = if (settings.autoRotateEnabled) "ON" else "OFF",
                    valueColor = if (settings.autoRotateEnabled) EmeraldBull else TextSecondary,
                    modifier = Modifier.weight(1f)
                )
                StatMiniCard(
                    label = "NET PNL",
                    value = if (stats.totalClosed > 0) formatSignedPct(stats.cumulativePnlPct) else "0.00%",
                    valueColor = if (stats.cumulativePnlPct >= 0.0) EmeraldBull else RoseBear,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Feed Error Banner if unreachable
        if (uiState.feedError != null && uiState.currentSignal == null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(RoseBear.copy(alpha = 0.10f))
                        .border(1.dp, RoseBear.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = RoseBear)
                        Text(
                            text = "Live Market Feed Unavailable",
                            style = MaterialTheme.typography.titleMedium,
                            color = RoseBear
                        )
                    }
                    Text(
                        text = uiState.feedError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = RoseBear),
                        modifier = Modifier.testTag("retry_feed_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry Live Feed")
                    }
                }
            }
        }

        // Featured Live Signal Hero Card
        val hero = uiState.currentSignal
        if (hero != null) {
            item {
                HeroSignalCard(
                    signal = hero,
                    isRefreshing = uiState.isRefreshing,
                    tickDirection = uiState.tickDirection,
                    tickCount = uiState.tickCount,
                    onOpenChart = { onOpenChart(hero.symbol) },
                    onRotate = onRotateSignal
                )
            }
        } else if (uiState.isRefreshing) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(ObsidianSurface)
                        .border(1.dp, ObsidianBorder, RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = EmeraldBull, strokeWidth = 2.5.dp)
                        Text(
                            text = "Analyzing multi-timeframe charts...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        // Active Signals List Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ACTIVE ENTRIES (${activeSignals.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
                Text(
                    text = "Auto-rotates on TP / SL",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CyanAccent
                )
            }
        }

        if (activeSignals.isEmpty() && !uiState.isRefreshing) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianSurface)
                        .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.CandlestickChart,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = "No active positions tracked yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Open any Forex, Metal, Crypto, or Energy pair to compute a live ML signal with SL & TP levels.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    OutlinedButton(
                        onClick = onBrowseMarkets,
                        modifier = Modifier.testTag("browse_markets_empty_btn")
                    ) {
                        Text("Explore Markets")
                    }
                }
            }
        } else {
            items(activeSignals, key = { it.id }) { sig ->
                ActiveSignalRowCard(
                    signal = sig,
                    onClick = { onOpenChart(sig.symbol) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun HeroSignalCard(
    signal: TradeSignal,
    isRefreshing: Boolean,
    tickDirection: Int,
    tickCount: Long,
    onOpenChart: () -> Unit,
    onRotate: () -> Unit
) {
    val dec = MarketCatalog.bySymbol(signal.symbol).decimals
    val isBuy = signal.direction == SignalDirection.BUY
    val accent = if (isBuy) EmeraldBull else RoseBear
    val pnlColor = if (signal.pnlPercent >= 0.0) EmeraldBull else RoseBear

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.verticalGradient(
                    listOf(accent.copy(alpha = 0.13f), ObsidianSurface)
                )
            )
            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = signal.symbol,
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    DirectionBadge(signal.direction)
                }
                Text(
                    text = "${signal.category.label} • ${signal.timeframe.label} • R:R 1:${String.format(java.util.Locale.US, "%.1f", signal.riskReward)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                com.example.ui.components.LivePriceFlashText(
                    priceText = formatPrice(signal.livePrice, dec),
                    tickDirection = tickDirection,
                    tickCount = tickCount,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = com.example.ui.theme.JetBrainsMonoFontFamily
                    )
                )
                Text(
                    text = formatSignedPct(signal.pnlPercent),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = pnlColor
                )
            }
        }

        // Auto-rotation pill + confluence summary
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (signal.isAutoRotated || signal.rotationCount > 0) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(CyanAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoMode,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "ROT #${signal.rotationCount}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = CyanAccent
                    )
                }
            }
            Text(
                text = signal.confluenceSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 1
            )
        }

        // Key Levels Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LevelBox("ENTRY", formatPrice(signal.entryPrice, dec), CyanAccent, Modifier.weight(1f))
            LevelBox("STOP LOSS", formatPrice(signal.stopLoss, dec), RoseBear, Modifier.weight(1f))
            LevelBox("TP 1", formatPrice(signal.takeProfit1, dec), EmeraldBull.copy(alpha = 0.85f), Modifier.weight(1f))
            LevelBox("TP 2", formatPrice(signal.takeProfit2, dec), EmeraldBull, Modifier.weight(1f))
        }

        // Price progress bar from SL -> TP2
        TradeProgressBar(signal = signal)

        // ML Confidence bar
        ConfidenceBar(confidencePct = signal.confidencePct, direction = signal.direction)

        // Action Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onOpenChart,
                modifier = Modifier
                    .weight(1.2f)
                    .height(48.dp)
                    .testTag("hero_open_chart_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldBull,
                    contentColor = ObsidianVoid
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.CandlestickChart, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Analyze Chart", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            }
            OutlinedButton(
                onClick = onRotate,
                enabled = !isRefreshing,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("hero_new_entry_button"),
                border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianBorderBright),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.AutoMode, contentDescription = null, modifier = Modifier.size(18.dp), tint = CyanAccent)
                Spacer(modifier = Modifier.width(6.dp))
                Text("New Entry", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            }
        }
    }
}

@Composable
private fun ActiveSignalRowCard(
    signal: TradeSignal,
    onClick: () -> Unit
) {
    val dec = MarketCatalog.bySymbol(signal.symbol).decimals
    val pnlColor = if (signal.pnlPercent >= 0.0) EmeraldBull else RoseBear

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianSurface)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(14.dp)
            .testTag("active_signal_card_${signal.symbol}"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DirectionBadge(signal.direction)
                Column {
                    Text(
                        text = signal.symbol,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "${signal.timeframe.label} • ML ${signal.confidencePct}%${if (signal.tp1Notified) " • TP1 HIT" else ""}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (signal.tp1Notified) GoldTarget else TextSecondary
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatPrice(signal.livePrice, dec),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Text(
                    text = formatSignedPct(signal.pnlPercent),
                    style = MaterialTheme.typography.labelMedium,
                    color = pnlColor
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            CompactLevel("ENT", formatPrice(signal.entryPrice, dec), CyanAccent)
            CompactLevel("SL", formatPrice(signal.stopLoss, dec), RoseBear)
            CompactLevel("TP1", formatPrice(signal.takeProfit1, dec), EmeraldBull.copy(alpha = 0.8f))
            CompactLevel("TP2", formatPrice(signal.takeProfit2, dec), EmeraldBull)
        }
    }
}

@Composable
private fun LevelBox(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianVoid.copy(alpha = 0.72f))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
            color = TextTertiary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            color = color,
            maxLines = 1
        )
    }
}

@Composable
private fun CompactLevel(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextTertiary)
        Text(value, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp), color = color)
    }
}

@Composable
private fun TradeProgressBar(signal: TradeSignal) {
    val span = max(abs(signal.takeProfit2 - signal.stopLoss), 1e-9)
    val rawPos = if (signal.direction == SignalDirection.BUY) {
        (signal.livePrice - signal.stopLoss) / span
    } else {
        (signal.stopLoss - signal.livePrice) / span
    }
    val clamped = rawPos.toFloat().coerceIn(0.03f, 0.97f)
    val entryPos = (abs(signal.entryPrice - signal.stopLoss) / span).toFloat().coerceIn(0.1f, 0.9f)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("SL", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = RoseBear)
            Text("LIVE PROGRESS", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextTertiary)
            Text("TP2", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = EmeraldBull)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(ObsidianVoid)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        Brush.horizontalGradient(
                            if (clamped >= entryPos) listOf(RoseBear.copy(alpha = 0.7f), CyanAccent, EmeraldBull)
                            else listOf(RoseBear, RoseBear.copy(alpha = 0.8f))
                        )
                    )
            )
            // Entry marker tick
            Box(
                modifier = Modifier
                    .fillMaxWidth(entryPos)
                    .fillMaxHeight(),
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(TextPrimary)
                )
            }
        }
    }
}
