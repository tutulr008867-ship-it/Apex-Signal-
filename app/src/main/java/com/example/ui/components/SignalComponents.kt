package com.example.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.MarketFeedStatus
import com.example.domain.SignalDirection
import com.example.domain.Timeframe
import com.example.domain.TimeframeAnalysis
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.EmeraldBullMuted
import com.example.ui.theme.GoldTarget
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.RoseBear
import com.example.ui.theme.RoseBearMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlin.math.max

@Composable
fun DirectionBadge(direction: SignalDirection, modifier: Modifier = Modifier) {
    val isBuy = direction == SignalDirection.BUY
    val fg = if (isBuy) EmeraldBull else RoseBear
    val bg = if (isBuy) EmeraldBullMuted else RoseBearMuted
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = direction.label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            ),
            color = fg
        )
    }
}

@Composable
fun FeedStatusBadge(
    status: MarketFeedStatus,
    modifier: Modifier = Modifier,
    labelOverride: String? = null
) {
    val (color, defaultLabel) = when (status) {
        MarketFeedStatus.LIVE -> EmeraldBull to "LIVE"
        MarketFeedStatus.DELAYED -> GoldTarget to "CACHED"
        MarketFeedStatus.CONNECTING -> CyanAccent to "SYNC"
        MarketFeedStatus.ERROR -> RoseBear to "OFFLINE"
    }
    val pulseTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "badge_pulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = if (status == MarketFeedStatus.LIVE) 0.35f else 1f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(750),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = dotAlpha))
        )
        Text(
            text = labelOverride ?: defaultLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = color
        )
    }
}

@Composable
fun LivePriceFlashText(
    priceText: String,
    tickDirection: Int,
    tickCount: Long,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier
) {
    val flashColor = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(TextPrimary) }
    androidx.compose.runtime.LaunchedEffect(tickCount) {
        if (tickCount > 0L && tickDirection != 0) {
            flashColor.value = if (tickDirection > 0) EmeraldBull else RoseBear
            kotlinx.coroutines.delay(450L)
            flashColor.value = TextPrimary
        }
    }
    val animatedColor by androidx.compose.animation.animateColorAsState(
        targetValue = flashColor.value,
        animationSpec = androidx.compose.animation.core.tween(220),
        label = "price_flash"
    )
    Text(
        text = priceText,
        style = style,
        color = animatedColor,
        modifier = modifier
    )
}

@Composable
fun ConfidenceBar(confidencePct: Int, direction: SignalDirection, modifier: Modifier = Modifier) {
    val accent = if (direction == SignalDirection.BUY) EmeraldBull else RoseBear
    val fraction = (confidencePct.coerceIn(0, 100) / 100f)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ML CONFLUENCE SCORE",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
            Text(
                text = "$confidencePct%",
                style = MaterialTheme.typography.labelLarge,
                color = accent
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(ObsidianSurfaceHigh)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(CyanAccent.copy(alpha = 0.85f), accent)
                        )
                    )
            )
        }
    }
}

@Composable
fun TimeframeMatrixStrip(
    timeframeMap: Map<Timeframe, TimeframeAnalysis>,
    selectedTimeframe: Timeframe,
    onSelect: (Timeframe) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Timeframe.entries.forEach { tf ->
            val analysis = timeframeMap[tf]
            val isSelected = tf == selectedTimeframe
            val isBuy = analysis?.signalDirection == SignalDirection.BUY
            val accent = when {
                analysis == null -> TextTertiary
                isBuy -> EmeraldBull
                else -> RoseBear
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isSelected) accent.copy(alpha = 0.16f) else ObsidianSurfaceHigh
                    )
                    .border(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) accent else ObsidianBorder,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelect(tf) }
                    .padding(vertical = 8.dp, horizontal = 4.dp)
                    .semantics { contentDescription = "Timeframe ${tf.label}" },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tf.label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isSelected) TextPrimary else TextSecondary
                )
                Text(
                    text = analysis?.signalDirection?.label ?: "--",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = accent
                )
                Text(
                    text = if (analysis != null) "${analysis.confidencePct}%" else "--",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
fun SparklineChart(
    prices: List<Double>,
    isPositive: Boolean,
    modifier: Modifier = Modifier
) {
    val lineColor = if (isPositive) EmeraldBull else RoseBear
    Canvas(modifier = modifier) {
        if (prices.size < 2) return@Canvas
        val minP = prices.minOrNull() ?: 0.0
        val maxP = prices.maxOrNull() ?: 1.0
        val range = max(maxP - minP, 1e-9)
        val step = size.width / max(prices.size - 1, 1)

        val linePath = Path()
        val fillPath = Path()
        prices.forEachIndexed { idx, p ->
            val x = idx * step
            val y = (size.height - ((p - minP) / range) * (size.height * 0.85f) - size.height * 0.07f).toFloat()
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.2f, cap = StrokeCap.Round)
        )
    }
}

@Composable
fun StatMiniCard(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianSurfaceHigh)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )
        Spacer(modifier = Modifier.width(1.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
            color = valueColor
        )
    }
}
