package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MarketScannerQuote
import com.example.domain.AssetCategory
import com.example.domain.MarketCatalog
import com.example.domain.MarketInstrument
import com.example.domain.formatPrice
import com.example.domain.formatSignedPct
import com.example.ui.ApexUiState
import com.example.ui.components.DirectionBadge
import com.example.ui.components.SparklineChart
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

@Composable
fun MarketsScreen(
    uiState: ApexUiState,
    onSelectCategory: (AssetCategory) -> Unit,
    onSelectInstrument: (MarketInstrument) -> Unit
) {
    val quotesBySymbol = uiState.scannerQuotes.associateBy { it.instrument.symbol }
    val filteredInstruments = MarketCatalog.instruments.filter {
        uiState.selectedCategory == AssetCategory.ALL || it.category == uiState.selectedCategory
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("markets_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Category filter chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssetCategory.entries.forEach { cat ->
                    val selected = uiState.selectedCategory == cat
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectCategory(cat) },
                        label = {
                            Text(
                                text = cat.label,
                                style = MaterialTheme.typography.titleSmall
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldBull.copy(alpha = 0.18f),
                            selectedLabelColor = EmeraldBull,
                            containerColor = ObsidianSurface,
                            labelColor = TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = ObsidianBorder,
                            selectedBorderColor = EmeraldBull.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier.testTag("category_chip_${cat.name}")
                    )
                }
            }
        }

        if (uiState.isScanningMarkets && uiState.scannerQuotes.isEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = CyanAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Scanning Forex, Metals, Crypto & Energy...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        }

        items(filteredInstruments, key = { it.symbol }) { instrument ->
            val quote = quotesBySymbol[instrument.symbol]
            MarketInstrumentCard(
                instrument = instrument,
                quote = quote,
                timeframeLabel = uiState.selectedTimeframe.label,
                onClick = { onSelectInstrument(instrument) }
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun MarketInstrumentCard(
    instrument: MarketInstrument,
    quote: MarketScannerQuote?,
    timeframeLabel: String,
    onClick: () -> Unit
) {
    val accent = when (instrument.category) {
        AssetCategory.FOREX -> CyanAccent
        AssetCategory.METALS -> GoldTarget
        AssetCategory.CRYPTO -> EmeraldBull
        AssetCategory.ENERGY -> RoseBear
        AssetCategory.ALL -> TextSecondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianSurface)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(14.dp)
            .testTag("market_card_${instrument.symbol}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Asset Emblem Tag
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.14f))
                .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = instrument.unitTag,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                ),
                color = accent
            )
        }

        // Symbol & trend
        Column(
            modifier = Modifier.weight(1.2f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = instrument.symbol,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = quote?.let { "${it.trendLabel} • RSI ${it.rsi.toInt()}" } ?: instrument.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 1
            )
        }

        // Mini Sparkline
        if (quote != null && quote.sparkline.size >= 2) {
            SparklineChart(
                prices = quote.sparkline,
                isPositive = quote.periodChangePct >= 0.0,
                modifier = Modifier
                    .width(58.dp)
                    .height(30.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .width(58.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianSurfaceHigh)
            )
        }

        // Live Price & Signal
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (quote != null) {
                Text(
                    text = formatPrice(quote.price, instrument.decimals),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatSignedPct(quote.periodChangePct),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                        color = if (quote.periodChangePct >= 0.0) EmeraldBull else RoseBear
                    )
                    DirectionBadge(quote.direction)
                }
            } else {
                Text(
                    text = timeframeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextTertiary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ObsidianVoid)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text("TAP", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = CyanAccent)
                }
            }
        }
    }
}
