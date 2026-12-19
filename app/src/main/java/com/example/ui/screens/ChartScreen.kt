package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.IndicatorSnapshot
import com.example.domain.SignalDirection
import com.example.domain.Timeframe
import com.example.domain.formatPrice
import com.example.domain.formatSignedPct
import com.example.ui.AiUiState
import com.example.ui.ApexUiState
import com.example.ui.components.DirectionBadge
import com.example.ui.components.FeedStatusBadge
import com.example.ui.components.InteractiveCandlestickChart
import com.example.ui.components.TimeframeMatrixStrip
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.GoldTarget
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseBear
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@Composable
fun ChartScreen(
    uiState: ApexUiState,
    currentBrokerOffset: Double,
    isFirebaseConfigured: Boolean,
    onOpenFirebaseConfig: () -> Unit,
    onOpenCalibration: () -> Unit,
    onSelectTimeframe: (Timeframe) -> Unit,
    onToggleEma: () -> Unit,
    onToggleBollinger: () -> Unit,
    onRotateSignal: () -> Unit,
    onRunAiAnalysis: () -> Unit,
    onRefresh: () -> Unit
) {
    val instrument = uiState.selectedInstrument
    val dec = instrument.decimals
    val mtf = uiState.mtfResult
    val primaryAnalysis = mtf?.timeframeMap?.get(uiState.selectedTimeframe)
        ?: mtf?.timeframeMap?.values?.firstOrNull()
    val signal = uiState.currentSignal?.takeIf { it.symbol == instrument.symbol }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("chart_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Instrument header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = instrument.symbol,
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        if (signal != null) DirectionBadge(signal.direction)
                    }
                    Text(
                        text = "${instrument.displayName} • ${mtf?.feedSource ?: "Connecting"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val livePrice = primaryAnalysis?.candles?.lastOrNull()?.close
                    com.example.ui.components.LivePriceFlashText(
                        priceText = if (livePrice != null) formatPrice(livePrice, dec) else "--",
                        tickDirection = uiState.tickDirection,
                        tickCount = uiState.tickCount,
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMonoFontFamily)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        uiState.lastTickTimeMillis?.let { ts ->
                            val timeStr = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
                                .format(java.util.Date(ts))
                            Text(
                                text = timeStr,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = TextTertiary
                            )
                        }
                        FeedStatusBadge(
                            status = uiState.feedStatus,
                            labelOverride = uiState.liveStreamLabel
                        )
                    }
                }
            }
        }

        if (uiState.isMarketClosed) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(GoldTarget.copy(alpha = 0.12f))
                        .border(1.dp, GoldTarget.copy(alpha = 0.38f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "${instrument.symbol} exchange market is currently closed — showing last settlement price. Crypto pairs (BTC/ETH/SOL) stream live 24/7.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GoldTarget
                    )
                }
            }
        }

        // All-Timeframe Alignment Matrix
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "MULTI-TIMEFRAME CONFLUENCE",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary
                    )
                    if (mtf != null) {
                        Text(
                            text = "${mtf.alignmentCount}/${mtf.totalTimeframes} ${mtf.compositeDirection.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (mtf.compositeDirection == SignalDirection.BUY) EmeraldBull else RoseBear
                        )
                    }
                }
                TimeframeMatrixStrip(
                    timeframeMap = mtf?.timeframeMap.orEmpty(),
                    selectedTimeframe = uiState.selectedTimeframe,
                    onSelect = onSelectTimeframe
                )
            }
        }

        // Overlay Toggle Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = uiState.showEmaOverlay,
                    onClick = onToggleEma,
                    label = { Text("EMA 9/21/50", style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = GoldTarget.copy(alpha = 0.16f),
                        selectedLabelColor = GoldTarget,
                        containerColor = ObsidianSurface,
                        labelColor = TextSecondary
                    ),
                    modifier = Modifier.testTag("toggle_ema_chip")
                )
                FilterChip(
                    selected = uiState.showBollingerOverlay,
                    onClick = onToggleBollinger,
                    label = { Text("Bollinger", style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanAccent.copy(alpha = 0.16f),
                        selectedLabelColor = CyanAccent,
                        containerColor = ObsidianSurface,
                        labelColor = TextSecondary
                    ),
                    modifier = Modifier.testTag("toggle_bb_chip")
                )
                FilterChip(
                    selected = currentBrokerOffset != 0.0,
                    onClick = onOpenCalibration,
                    label = {
                        val txt = if (currentBrokerOffset != 0.0) {
                            val sign = if (currentBrokerOffset >= 0) "+" else ""
                            "Exness $sign${formatPrice(currentBrokerOffset, dec)}"
                        } else {
                            "Sync ${instrument.exnessSymbol.ifBlank { "Exness" }}"
                        }
                        Text(txt, style = MaterialTheme.typography.labelMedium)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldBull.copy(alpha = 0.18f),
                        selectedLabelColor = EmeraldBull,
                        containerColor = ObsidianSurface,
                        labelColor = TextSecondary
                    ),
                    modifier = Modifier.testTag("calibrate_exness_chip")
                )
            }
        }

        // Interactive Candlestick Chart
        item {
            if (primaryAnalysis != null) {
                InteractiveCandlestickChart(
                    candles = primaryAnalysis.candles,
                    indicators = primaryAnalysis.indicators,
                    signal = signal,
                    decimals = dec,
                    showEma = uiState.showEmaOverlay,
                    showBollinger = uiState.showBollingerOverlay
                )
            } else if (uiState.feedError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianSurface)
                        .border(1.dp, RoseBear.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(uiState.feedError, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Button(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry Chart Feed")
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(290.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianVoid)
                        .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = EmeraldBull, strokeWidth = 2.5.dp)
                }
            }
        }

        // Trade Plan Levels Grid (Entry, SL, TP1, TP2, TP3)
        if (signal != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianSurface)
                        .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TRADE PLAN (${signal.timeframe.label})",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                        Text(
                            text = "PnL ${formatSignedPct(signal.pnlPercent)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (signal.pnlPercent >= 0) EmeraldBull else RoseBear
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlanCell("ENTRY", formatPrice(signal.entryPrice, dec), CyanAccent, Modifier.weight(1f))
                        PlanCell("STOP LOSS", formatPrice(signal.stopLoss, dec), RoseBear, Modifier.weight(1f))
                        PlanCell("R:R", "1:${String.format(java.util.Locale.US, "%.1f", signal.riskReward)}", GoldTarget, Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlanCell("TP 1", formatPrice(signal.takeProfit1, dec), EmeraldBull.copy(alpha = 0.85f), Modifier.weight(1f))
                        PlanCell("TP 2", formatPrice(signal.takeProfit2, dec), EmeraldBull, Modifier.weight(1f))
                        PlanCell("TP 3", formatPrice(signal.takeProfit3, dec), EmeraldBull, Modifier.weight(1f))
                    }
                    OutlinedButton(
                        onClick = onRotateSignal,
                        enabled = !uiState.isRefreshing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("chart_rotate_entry_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.AutoMode, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Recalculate & Generate New Entry", color = TextPrimary)
                    }
                }
            }
        }

        // AI Multi-Timeframe Confluence Card (Firebase AI Logic)
        item {
            AiConfluenceCard(
                aiUiState = uiState.aiUiState,
                enabled = mtf != null && signal != null,
                isFirebaseConfigured = isFirebaseConfigured,
                onOpenFirebaseConfig = onOpenFirebaseConfig,
                onAnalyze = onRunAiAnalysis
            )
        }

        // Real-time Technical Indicators Grid
        if (primaryAnalysis != null) {
            item {
                IndicatorsMatrixCard(
                    ind = primaryAnalysis.indicators,
                    currentPrice = primaryAnalysis.candles.last().close,
                    decimals = dec
                )
            }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }
}

@Composable
private fun AiConfluenceCard(
    aiUiState: AiUiState,
    enabled: Boolean,
    isFirebaseConfigured: Boolean,
    onOpenFirebaseConfig: () -> Unit,
    onAnalyze: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    listOf(CyanAccent.copy(alpha = 0.10f), ObsidianSurface)
                )
            )
            .border(1.dp, CyanAccent.copy(alpha = 0.38f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                Text(
                    text = "AI Multi-Timeframe Analysis",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            if (aiUiState is AiUiState.Success) {
                val verdictColor = when {
                    aiUiState.result.verdict.contains("BUY") -> EmeraldBull
                    aiUiState.result.verdict.contains("SELL") -> RoseBear
                    else -> GoldTarget
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(verdictColor.copy(alpha = 0.16f))
                        .border(1.dp, verdictColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = aiUiState.result.verdict,
                        style = MaterialTheme.typography.labelSmall,
                        color = verdictColor
                    )
                }
            }
        }

        when (aiUiState) {
            AiUiState.Idle -> {
                Text(
                    text = "Synthesize live indicators across 5m, 15m, 1H, 4H, and 1D charts for divergences, invalidation risk, and execution guidance.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            AiUiState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 6.dp)
                ) {
                    CircularProgressIndicator(
                        color = CyanAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Analyzing cross-timeframe momentum & risk levels...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
            is AiUiState.Success -> {
                val r = aiUiState.result
                Text(
                    text = "Conviction: ${r.conviction}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanAccent
                )
                Text(
                    text = r.keyThesis,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
                AiDetailRow("Risk Factor", r.riskFactor, RoseBear)
                AiDetailRow("Execution Tip", r.executionTip, EmeraldBull)
            }
            is AiUiState.Error -> {
                Text(
                    text = aiUiState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = RoseBear
                )
            }
        }

        if (!isFirebaseConfigured || (aiUiState is AiUiState.Error && aiUiState.message.contains("google-services", ignoreCase = true))) {
            OutlinedButton(
                onClick = onOpenFirebaseConfig,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("chart_import_firebase_json_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "Import / Paste google-services.json",
                    color = GoldTarget,
                    style = MaterialTheme.typography.titleSmall
                )
            }
        }

        Button(
            onClick = onAnalyze,
            enabled = enabled && aiUiState !is AiUiState.Loading,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("run_ai_analysis_button"),
            colors = ButtonDefaults.buttonColors(
                containerColor = CyanAccent,
                contentColor = ObsidianVoid
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (aiUiState is AiUiState.Success) "Re-Run AI Analysis" else "Run AI Confluence Check",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun AiDetailRow(label: String, text: String, accent: Color) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianVoid.copy(alpha = 0.65f))
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = accent)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}

@Composable
private fun PlanCell(label: String, value: String, color: Color, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianVoid)
            .border(1.dp, color.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
            .padding(vertical = 9.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextTertiary)
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1
        )
    }
}

@Composable
private fun IndicatorsMatrixCard(
    ind: IndicatorSnapshot,
    currentPrice: Double,
    decimals: Int
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianSurface)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "REAL-TIME TECHNICAL INDICATORS",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )

        val rows = listOf(
            Triple(
                "RSI (14)",
                String.format(java.util.Locale.US, "%.1f", ind.rsi14),
                when {
                    ind.rsi14 < 32 -> EmeraldBull
                    ind.rsi14 > 68 -> RoseBear
                    else -> TextPrimary
                }
            ),
            Triple(
                "MACD HIST",
                String.format(java.util.Locale.US, "%+.4f", ind.macdHistogram),
                if (ind.macdHistogram >= 0) EmeraldBull else RoseBear
            ),
            Triple(
                "ADX (14)",
                String.format(java.util.Locale.US, "%.1f", ind.adx14),
                if (ind.adx14 >= 22) GoldTarget else TextSecondary
            ),
            Triple(
                "STOCH K/D",
                "${ind.stochK.toInt()} / ${ind.stochD.toInt()}",
                if (ind.stochK >= ind.stochD) EmeraldBull else RoseBear
            ),
            Triple(
                "BB %B",
                String.format(java.util.Locale.US, "%.2f", ind.bbPercentB),
                when {
                    ind.bbPercentB < 0.2 -> EmeraldBull
                    ind.bbPercentB > 0.8 -> RoseBear
                    else -> CyanAccent
                }
            ),
            Triple(
                "ATR (14)",
                formatPrice(ind.atr14, decimals),
                CyanAccent
            ),
            Triple(
                "VWAP",
                formatPrice(ind.vwap, decimals),
                if (currentPrice >= ind.vwap) EmeraldBull else RoseBear
            ),
            Triple(
                "EMA 200",
                if (currentPrice >= ind.ema200) "ABOVE" else "BELOW",
                if (currentPrice >= ind.ema200) EmeraldBull else RoseBear
            )
        )

        rows.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { (label, valStr, color) ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ObsidianSurfaceHigh)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                        Text(valStr, style = MaterialTheme.typography.labelMedium, color = color)
                    }
                }
            }
        }
    }
}
