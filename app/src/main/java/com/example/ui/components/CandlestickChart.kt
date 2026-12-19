package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.Candle
import com.example.domain.IndicatorSnapshot
import com.example.domain.TradeSignal
import com.example.domain.formatPrice
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.GoldTarget
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseBear
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun InteractiveCandlestickChart(
    candles: List<Candle>,
    indicators: IndicatorSnapshot,
    signal: TradeSignal?,
    decimals: Int,
    showEma: Boolean,
    showBollinger: Boolean,
    modifier: Modifier = Modifier
) {
    val visibleCount = min(64, candles.size)
    val startIdx = max(0, candles.size - visibleCount)
    var selectedIndex by remember(candles.size) { mutableStateOf<Int?>(null) }
    val pulseTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "live_pulse")
    val pulseRadius by pulseTransition.animateFloat(
        initialValue = 4f,
        targetValue = 9f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(900),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "pulse_r"
    )

    val visibleCandles = candles.takeLast(visibleCount)
    val ema9Vis = indicators.ema9Series.drop(startIdx)
    val ema21Vis = indicators.ema21Series.drop(startIdx)
    val ema50Vis = indicators.ema50Series.drop(startIdx)
    val bbUpperVis = indicators.bbUpperSeries.drop(startIdx)
    val bbLowerVis = indicators.bbLowerSeries.drop(startIdx)
    val rsiVis = indicators.rsiSeries.drop(startIdx)

    val focusedCandle = selectedIndex?.let { visibleCandles.getOrNull(it) } ?: visibleCandles.lastOrNull()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianVoid)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top OHLC readout bar
        if (focusedCandle != null) {
            val isBull = focusedCandle.close >= focusedCandle.open
            val ohlcColor = if (isBull) EmeraldBull else RoseBear
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OhlcTag("O", formatPrice(focusedCandle.open, decimals), TextSecondary)
                    OhlcTag("H", formatPrice(focusedCandle.high, decimals), EmeraldBull)
                    OhlcTag("L", formatPrice(focusedCandle.low, decimals), RoseBear)
                    OhlcTag("C", formatPrice(focusedCandle.close, decimals), ohlcColor)
                }
                if (selectedIndex != null) {
                    Text(
                        text = "BAR #${selectedIndex!! + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanAccent
                    )
                }
            }
        }

        // Main Candlestick + Indicator + Signal Levels Canvas
        val allPrices = buildList {
            visibleCandles.forEach {
                add(it.high)
                add(it.low)
            }
            if (showBollinger) {
                bbUpperVis.forEach { add(it) }
                bbLowerVis.forEach { add(it) }
            }
            signal?.let {
                // Only widen chart bounds moderately so candles stay readable
                val lastClose = visibleCandles.lastOrNull()?.close ?: return@let
                val spanPct = 0.06
                listOf(it.entryPrice, it.stopLoss, it.takeProfit1, it.takeProfit2).forEach { lvl ->
                    if (kotlin.math.abs(lvl - lastClose) / max(lastClose, 1e-9) <= spanPct) {
                        add(lvl)
                    }
                }
            }
        }
        val rawMin = allPrices.minOrNull() ?: 0.0
        val rawMax = allPrices.maxOrNull() ?: 1.0
        val pad = max((rawMax - rawMin) * 0.08, rawMax * 0.0005)
        val minPrice = rawMin - pad
        val maxPrice = rawMax + pad
        val priceRange = max(maxPrice - minPrice, 1e-9)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(visibleCandles.size) {
                        detectTapGestures { offset ->
                            val idx = ((offset.x / max(size.width.toFloat(), 1f)) * visibleCandles.size)
                                .roundToInt()
                                .coerceIn(0, visibleCandles.lastIndex)
                            selectedIndex = if (selectedIndex == idx) null else idx
                        }
                    }
                    .pointerInput(visibleCandles.size) {
                        detectHorizontalDragGestures(
                            onDragEnd = { selectedIndex = null },
                            onDragCancel = { selectedIndex = null },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val idx = ((change.position.x / max(size.width.toFloat(), 1f)) * visibleCandles.size)
                                    .roundToInt()
                                    .coerceIn(0, visibleCandles.lastIndex)
                                selectedIndex = idx
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                val chartW = w - 8.dp.toPx()
                val stepX = chartW / max(visibleCandles.size, 1)
                val candleBodyW = (stepX * 0.62f).coerceAtLeast(2.5f)

                fun priceToY(p: Double): Float {
                    return (h - ((p - minPrice) / priceRange) * h).toFloat()
                }

                // Subtle grid lines
                val dashGrid = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                repeat(4) { i ->
                    val y = h * (i + 1) / 5f
                    drawLine(
                        color = ObsidianBorder.copy(alpha = 0.65f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f,
                        pathEffect = dashGrid
                    )
                }

                // Bollinger shaded band
                if (showBollinger && bbUpperVis.size == visibleCandles.size && bbLowerVis.size == visibleCandles.size) {
                    val bandPath = Path()
                    val upperPath = Path()
                    val lowerPath = Path()
                    for (i in visibleCandles.indices) {
                        val x = i * stepX + stepX / 2f
                        val yU = priceToY(bbUpperVis[i])
                        if (i == 0) {
                            bandPath.moveTo(x, yU)
                            upperPath.moveTo(x, yU)
                        } else {
                            bandPath.lineTo(x, yU)
                            upperPath.lineTo(x, yU)
                        }
                    }
                    for (i in visibleCandles.indices.reversed()) {
                        val x = i * stepX + stepX / 2f
                        val yL = priceToY(bbLowerVis[i])
                        bandPath.lineTo(x, yL)
                        if (i == visibleCandles.lastIndex) lowerPath.moveTo(x, yL) else lowerPath.lineTo(x, yL)
                    }
                    bandPath.close()
                    drawPath(bandPath, color = CyanAccent.copy(alpha = 0.06f))
                    drawPath(upperPath, color = CyanAccent.copy(alpha = 0.28f), style = Stroke(width = 1.2f))
                    drawPath(lowerPath, color = CyanAccent.copy(alpha = 0.28f), style = Stroke(width = 1.2f))
                }

                // Signal Horizontal Level Lines (Entry, SL, TP1, TP2, TP3)
                if (signal != null) {
                    val levelDash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    val levels = listOf(
                        signal.takeProfit3 to EmeraldBull.copy(alpha = 0.55f),
                        signal.takeProfit2 to EmeraldBull.copy(alpha = 0.85f),
                        signal.takeProfit1 to EmeraldBull.copy(alpha = 0.50f),
                        signal.entryPrice to CyanAccent.copy(alpha = 0.90f),
                        signal.stopLoss to RoseBear.copy(alpha = 0.90f)
                    )
                    levels.forEach { (lvl, color) ->
                        if (lvl in minPrice..maxPrice) {
                            val y = priceToY(lvl)
                            drawLine(
                                color = color,
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = 1.6f,
                                pathEffect = levelDash
                            )
                        }
                    }
                }

                // Candles
                visibleCandles.forEachIndexed { idx, c ->
                    val cx = idx * stepX + stepX / 2f
                    val isBull = c.close >= c.open
                    val color = if (isBull) EmeraldBull else RoseBear
                    val yHigh = priceToY(c.high)
                    val yLow = priceToY(c.low)
                    val yOpen = priceToY(c.open)
                    val yClose = priceToY(c.close)

                    drawLine(
                        color = color,
                        start = Offset(cx, yHigh),
                        end = Offset(cx, yLow),
                        strokeWidth = 1.6f,
                        cap = StrokeCap.Round
                    )

                    val bodyTop = min(yOpen, yClose)
                    val bodyHeight = max(kotlin.math.abs(yClose - yOpen), 2.2f)
                    drawRect(
                        color = color,
                        topLeft = Offset(cx - candleBodyW / 2f, bodyTop),
                        size = Size(candleBodyW, bodyHeight)
                    )
                }

                // EMA overlays
                if (showEma) {
                    drawSeriesLine(ema50Vis, stepX, ::priceToY, Color(0xFF94A3B8), 1.6f)
                    drawSeriesLine(ema21Vis, stepX, ::priceToY, GoldTarget, 2.0f)
                    drawSeriesLine(ema9Vis, stepX, ::priceToY, CyanAccent, 2.0f)
                }

                // Live forming price line + pulsing marker dot
                visibleCandles.lastOrNull()?.let { liveBar ->
                    val liveColor = if (liveBar.close >= liveBar.open) EmeraldBull else RoseBear
                    val ly = priceToY(liveBar.close)
                    val lx = visibleCandles.lastIndex * stepX + stepX / 2f
                    drawLine(
                        color = liveColor.copy(alpha = 0.8f),
                        start = Offset(0f, ly),
                        end = Offset(w, ly),
                        strokeWidth = 1.6f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
                    )
                    drawCircle(
                        color = liveColor.copy(alpha = 0.25f),
                        radius = pulseRadius.dp.toPx() * 0.55f,
                        center = Offset(lx, ly)
                    )
                    drawCircle(
                        color = liveColor,
                        radius = 3.2.dp.toPx(),
                        center = Offset(lx, ly)
                    )
                }

                // Crosshair cursor
                selectedIndex?.let { idx ->
                    val cx = idx * stepX + stepX / 2f
                    val cy = priceToY(visibleCandles[idx].close)
                    drawLine(
                        color = Color.White.copy(alpha = 0.45f),
                        start = Offset(cx, 0f),
                        end = Offset(cx, h),
                        strokeWidth = 1.4f
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.45f),
                        start = Offset(0f, cy),
                        end = Offset(w, cy),
                        strokeWidth = 1.4f
                    )
                    drawCircle(color = CyanAccent, radius = 5f, center = Offset(cx, cy))
                }
            }

            // Live price pill on right edge
            visibleCandles.lastOrNull()?.let { liveBar ->
                val liveColor = if (liveBar.close >= liveBar.open) EmeraldBull else RoseBear
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clip(RoundedCornerShape(6.dp))
                        .background(liveColor)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = formatPrice(liveBar.close, decimals),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ObsidianVoid
                    )
                }
            }

            // Right-edge compact min/max price tags
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 2.dp)
            ) {
                Text(
                    text = formatPrice(maxPrice, decimals),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = TextTertiary
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 2.dp, end = 2.dp)
            ) {
                Text(
                    text = formatPrice(minPrice, decimals),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = TextTertiary
                )
            }
        }

        // Legend for overlays
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showEma) {
                LegendDot(CyanAccent, "EMA 9")
                LegendDot(GoldTarget, "EMA 21")
                LegendDot(Color(0xFF94A3B8), "EMA 50")
            }
            if (signal != null) {
                LegendDot(EmeraldBull, "TP")
                LegendDot(RoseBear, "SL")
            }
        }

        // RSI(14) Sub-chart
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "RSI (14)",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
                val rsiVal = rsiVis.lastOrNull() ?: 50.0
                val rsiColor = when {
                    rsiVal >= 70 -> RoseBear
                    rsiVal <= 30 -> EmeraldBull
                    else -> CyanAccent
                }
                Text(
                    text = String.format(java.util.Locale.US, "%.1f", rsiVal),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = rsiColor
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ObsidianSurface.copy(alpha = 0.65f))
            ) {
                val w = size.width
                val h = size.height
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                val y70 = h * 0.30f
                val y30 = h * 0.70f
                drawLine(RoseBear.copy(alpha = 0.4f), Offset(0f, y70), Offset(w, y70), 1f, pathEffect = dash)
                drawLine(EmeraldBull.copy(alpha = 0.4f), Offset(0f, y30), Offset(w, y30), 1f, pathEffect = dash)

                if (rsiVis.size >= 2) {
                    val step = w / max(rsiVis.size - 1, 1)
                    val path = Path()
                    rsiVis.forEachIndexed { idx, v ->
                        val x = idx * step
                        val y = (h - ((v.coerceIn(0.0, 100.0) / 100.0) * h)).toFloat()
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = CyanAccent, style = Stroke(width = 2.0f, cap = StrokeCap.Round))
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSeriesLine(
    series: List<Double>,
    stepX: Float,
    priceToY: (Double) -> Float,
    color: Color,
    strokeWidth: Float
) {
    if (series.size < 2) return
    val path = Path()
    series.forEachIndexed { idx, v ->
        val x = idx * stepX + stepX / 2f
        val y = priceToY(v)
        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))
}

@Composable
private fun OhlcTag(label: String, value: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = TextTertiary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
            color = color
        )
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(color)
                .padding(3.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = TextSecondary
        )
    }
}
