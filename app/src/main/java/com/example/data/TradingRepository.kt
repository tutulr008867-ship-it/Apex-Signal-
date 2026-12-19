package com.example.data

import android.content.Context
import android.graphics.Color
import com.example.ai.AiMarketAnalyst
import com.example.alerts.SignalNotificationManager
import com.example.data.local.AlertLogEntity
import com.example.data.local.ApexDatabase
import com.example.data.local.toEntity
import com.example.data.remote.LiveKlineUpdate
import com.example.data.remote.LiveMiniTicker
import com.example.data.remote.LivePriceStreamer
import com.example.data.remote.LiveQuoteTick
import com.example.data.remote.MarketDataService
import com.example.domain.AiAnalysisResult
import com.example.domain.AlertLogItem
import com.example.domain.EngineSettings
import com.example.domain.MarketCatalog
import com.example.domain.MarketInstrument
import com.example.domain.MultiTimeframeResult
import com.example.domain.SignalDirection
import com.example.domain.SignalOutcome
import com.example.domain.Timeframe
import com.example.domain.TimeframeAnalysis
import com.example.domain.TradeSignal
import com.example.domain.formatPrice
import com.example.domain.formatSignedPct
import com.example.engine.MlSignalEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.math.abs

class TradingRepository(
    private val context: Context,
    private val database: ApexDatabase = ApexDatabase.getInstance(context),
    private val marketData: MarketDataService = MarketDataService(),
    private val liveStreamer: LivePriceStreamer = LivePriceStreamer(),
    private val aiAnalyst: AiMarketAnalyst = AiMarketAnalyst()
) {
    private val dao = database.dao()

    fun streamCryptoKline(instrument: MarketInstrument, timeframe: Timeframe): Flow<LiveKlineUpdate> =
        liveStreamer.streamCryptoKline(instrument, timeframe)

    fun streamCryptoMiniTickers(instruments: List<MarketInstrument>): Flow<LiveMiniTicker> =
        liveStreamer.streamCryptoMiniTickers(instruments)

    suspend fun fetchLatestLiveQuote(instrument: MarketInstrument): Result<LiveQuoteTick> =
        marketData.fetchLatestLiveQuote(instrument)

    val activeSignals: Flow<List<TradeSignal>> =
        dao.observeActiveSignals().map { list -> list.map { it.toDomain() } }

    val closedSignals: Flow<List<TradeSignal>> =
        dao.observeClosedSignals().map { list -> list.map { it.toDomain() } }

    val alertLogs: Flow<List<AlertLogItem>> =
        dao.observeAlerts().map { list -> list.map { it.toDomain() } }

    val settings: Flow<EngineSettings> =
        dao.observeSettings().map { it?.toDomain() ?: EngineSettings() }

    val brokerOffsets: Flow<Map<String, Double>> =
        dao.observeBrokerOffsets().map { list -> list.associate { it.symbol to it.offset } }

    suspend fun getBrokerOffsetOnce(symbol: String): Double =
        dao.getBrokerOffsetOnce(symbol) ?: 0.0

    suspend fun setBrokerOffset(symbol: String, offset: Double) {
        if (offset == 0.0) {
            dao.deleteBrokerOffset(symbol)
        } else {
            dao.upsertBrokerOffset(
                com.example.data.local.BrokerOffsetEntity(
                    symbol = symbol,
                    offset = offset,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun clearBrokerOffset(symbol: String) {
        dao.deleteBrokerOffset(symbol)
    }

    private fun shiftCandles(candles: List<com.example.domain.Candle>, offset: Double): List<com.example.domain.Candle> {
        if (offset == 0.0) return candles
        return candles.map { c ->
            c.copy(
                open = (c.open + offset).coerceAtLeast(0.00001),
                high = (c.high + offset).coerceAtLeast(0.00001),
                low = (c.low + offset).coerceAtLeast(0.00001),
                close = (c.close + offset).coerceAtLeast(0.00001)
            )
        }
    }

    suspend fun saveSettings(settings: EngineSettings) {
        dao.upsertSettings(settings.toEntity())
    }

    suspend fun clearHistory() {
        dao.clearHistory()
    }

    suspend fun clearAlerts() {
        dao.clearAlerts()
    }

    suspend fun analyzeInstrumentAllTimeframes(
        instrument: MarketInstrument,
        primaryTimeframe: Timeframe
    ): Result<MultiTimeframeResult> = coroutineScope {
        val recentClosed = dao.getRecentClosedSignalsOnce().map { it.toDomain() }
        val adaptedWeights = MlSignalEngine.adaptWeightsFromHistory(recentClosed)
        val offset = getBrokerOffsetOnce(instrument.symbol)

        val deferred = Timeframe.entries.map { tf ->
            async {
                val res = marketData.fetchCandles(instrument, tf)
                res.getOrNull()?.let { fetch ->
                    if (fetch.candles.size >= 15) {
                        val adjustedCandles = shiftCandles(fetch.candles, offset)
                        val label = if (offset != 0.0) "${fetch.source} • Cal." else fetch.source
                        val analysis = MlSignalEngine.analyzeTimeframe(
                            timeframe = tf,
                            candles = adjustedCandles,
                            source = label,
                            weights = adaptedWeights
                        )
                        tf to analysis
                    } else null
                }
            }
        }

        val resolved = deferred.awaitAll().filterNotNull().toMap()
        if (resolved.isEmpty()) {
            return@coroutineScope Result.failure(
                IllegalStateException("Live market feed unavailable for ${instrument.symbol}. Check connection and retry.")
            )
        }

        val fallbackPrimary = if (resolved.containsKey(primaryTimeframe)) primaryTimeframe else resolved.keys.first()
        Result.success(MlSignalEngine.aggregateMultiTimeframe(instrument, fallbackPrimary, resolved))
    }

    suspend fun evaluateAndSyncSignal(
        mtf: MultiTimeframeResult,
        settings: EngineSettings,
        forceRotate: Boolean = false
    ): TradeSignal {
        val primaryAnalysis = mtf.timeframeMap[mtf.primaryTimeframe]
            ?: mtf.timeframeMap.values.first()
        val livePrice = primaryAnalysis.candles.last().close
        val existingEntity = dao.getActiveSignalForSymbol(mtf.instrument.symbol)

        if (existingEntity == null) {
            val fresh = MlSignalEngine.buildTradeSignal(
                mtf = mtf,
                rrMode = settings.riskRewardMode,
                isAutoRotated = false,
                rotationCount = 0
            )
            val id = dao.insertSignal(fresh.toEntity())
            val saved = fresh.copy(id = id)
            emitAlert(
                settings = settings,
                symbol = saved.symbol,
                timeframe = saved.timeframe.label,
                type = "NEW_ENTRY",
                title = "${saved.direction.label} ${saved.symbol} • ${saved.confidencePct}% ML",
                message = "Entry ${formatPrice(saved.entryPrice, mtf.instrument.decimals)} | " +
                    "SL ${formatPrice(saved.stopLoss, mtf.instrument.decimals)} | " +
                    "TP2 ${formatPrice(saved.takeProfit2, mtf.instrument.decimals)}",
                price = saved.entryPrice,
                accentColor = if (saved.direction == SignalDirection.BUY) Color.parseColor("#00E59B") else Color.parseColor("#FF5270")
            )
            return saved
        }

        val existing = existingEntity.toDomain()
        if (forceRotate) {
            val closedPnl = MlSignalEngine.computeLivePnlPct(existing, livePrice)
            dao.updateSignal(
                existing.copy(
                    livePrice = livePrice,
                    exitPrice = livePrice,
                    pnlPercent = closedPnl,
                    outcome = if (closedPnl >= 0) SignalOutcome.TP1_HIT else SignalOutcome.SL_HIT,
                    closedAtMillis = System.currentTimeMillis()
                ).toEntity()
            )
            return createRotatedEntry(mtf, settings, existing.rotationCount + 1, "Manual Rotate")
        }

        // Check real TP/SL hits against live price
        val outcome = evaluateOutcome(existing, livePrice)
        val pnl = MlSignalEngine.computeLivePnlPct(existing, livePrice)

        if (outcome != SignalOutcome.ACTIVE) {
            val closed = existing.copy(
                livePrice = livePrice,
                exitPrice = livePrice,
                pnlPercent = pnl,
                outcome = outcome,
                closedAtMillis = System.currentTimeMillis()
            )
            dao.updateSignal(closed.toEntity())

            val isWin = outcome != SignalOutcome.SL_HIT
            emitAlert(
                settings = settings,
                symbol = closed.symbol,
                timeframe = closed.timeframe.label,
                type = if (isWin) "TP_HIT" else "SL_HIT",
                title = "${outcome.label}: ${closed.symbol} (${formatSignedPct(pnl)})",
                message = "${closed.direction.label} closed at ${formatPrice(livePrice, mtf.instrument.decimals)} " +
                    "(Entry ${formatPrice(closed.entryPrice, mtf.instrument.decimals)})",
                price = livePrice,
                accentColor = if (isWin) Color.parseColor("#00E59B") else Color.parseColor("#FF5270")
            )

            return if (settings.autoRotateEnabled) {
                createRotatedEntry(mtf, settings, existing.rotationCount + 1, outcome.label)
            } else {
                closed
            }
        }

        // TP1 milestone alert (keep active toward TP2/TP3)
        val tp1Reached = if (existing.direction == SignalDirection.BUY) {
            livePrice >= existing.takeProfit1
        } else {
            livePrice <= existing.takeProfit1
        }
        val updated = existing.copy(
            livePrice = livePrice,
            pnlPercent = pnl,
            tp1Notified = existing.tp1Notified || tp1Reached
        )
        dao.updateSignal(updated.toEntity())

        if (tp1Reached && !existing.tp1Notified) {
            emitAlert(
                settings = settings,
                symbol = updated.symbol,
                timeframe = updated.timeframe.label,
                type = "TP1_MILESTONE",
                title = "TP1 Reached: ${updated.symbol} (${formatSignedPct(pnl)})",
                message = "Consider trailing SL to breakeven (${formatPrice(updated.entryPrice, mtf.instrument.decimals)}). Targeting TP2 ${formatPrice(updated.takeProfit2, mtf.instrument.decimals)}.",
                price = livePrice,
                accentColor = Color.parseColor("#F5B700")
            )
        }

        return updated
    }

    private suspend fun createRotatedEntry(
        mtf: MultiTimeframeResult,
        settings: EngineSettings,
        nextRotationCount: Int,
        reason: String
    ): TradeSignal {
        val next = MlSignalEngine.buildTradeSignal(
            mtf = mtf,
            rrMode = settings.riskRewardMode,
            isAutoRotated = true,
            rotationCount = nextRotationCount
        )
        val newId = dao.insertSignal(next.toEntity())
        val saved = next.copy(id = newId)
        val dec = mtf.instrument.decimals
        emitAlert(
            settings = settings,
            symbol = saved.symbol,
            timeframe = saved.timeframe.label,
            type = "AUTO_ROTATE",
            title = "New Entry (${saved.direction.label}): ${saved.symbol}",
            message = "Rotated after $reason • Entry ${formatPrice(saved.entryPrice, dec)} | SL ${formatPrice(saved.stopLoss, dec)} | TP2 ${formatPrice(saved.takeProfit2, dec)}",
            price = saved.entryPrice,
            accentColor = Color.parseColor("#22D3EE")
        )
        return saved
    }

    suspend fun applyLiveTickToSignal(
        symbol: String,
        livePrice: Double,
        settings: EngineSettings,
        persistPrice: Boolean
    ): Pair<TradeSignal, Boolean>? {
        val existingEntity = dao.getActiveSignalForSymbol(symbol) ?: return null
        val existing = existingEntity.toDomain()
        val instrument = MarketCatalog.bySymbol(symbol)
        val pnl = MlSignalEngine.computeLivePnlPct(existing, livePrice)
        val outcome = evaluateOutcome(existing, livePrice)

        if (outcome != SignalOutcome.ACTIVE) {
            val closed = existing.copy(
                livePrice = livePrice,
                exitPrice = livePrice,
                pnlPercent = pnl,
                outcome = outcome,
                closedAtMillis = System.currentTimeMillis()
            )
            dao.updateSignal(closed.toEntity())
            val isWin = outcome != SignalOutcome.SL_HIT
            emitAlert(
                settings = settings,
                symbol = closed.symbol,
                timeframe = closed.timeframe.label,
                type = if (isWin) "TP_HIT" else "SL_HIT",
                title = "${outcome.label}: ${closed.symbol} (${formatSignedPct(pnl)})",
                message = "${closed.direction.label} closed at ${formatPrice(livePrice, instrument.decimals)} " +
                    "(Entry ${formatPrice(closed.entryPrice, instrument.decimals)})",
                price = livePrice,
                accentColor = if (isWin) Color.parseColor("#00E59B") else Color.parseColor("#FF5270")
            )
            return Pair(closed, true)
        }

        val tp1Reached = if (existing.direction == SignalDirection.BUY) {
            livePrice >= existing.takeProfit1
        } else {
            livePrice <= existing.takeProfit1
        }
        val updated = existing.copy(
            livePrice = livePrice,
            pnlPercent = pnl,
            tp1Notified = existing.tp1Notified || tp1Reached
        )
        if (persistPrice || (tp1Reached && !existing.tp1Notified)) {
            dao.updateSignal(updated.toEntity())
        }
        if (tp1Reached && !existing.tp1Notified) {
            emitAlert(
                settings = settings,
                symbol = updated.symbol,
                timeframe = updated.timeframe.label,
                type = "TP1_MILESTONE",
                title = "TP1 Reached: ${updated.symbol} (${formatSignedPct(pnl)})",
                message = "Consider trailing SL to breakeven (${formatPrice(updated.entryPrice, instrument.decimals)}). Targeting TP2 ${formatPrice(updated.takeProfit2, instrument.decimals)}.",
                price = livePrice,
                accentColor = Color.parseColor("#F5B700")
            )
        }
        return Pair(updated, false)
    }

    private fun evaluateOutcome(signal: TradeSignal, livePrice: Double): SignalOutcome {
        return if (signal.direction == SignalDirection.BUY) {
            when {
                livePrice <= signal.stopLoss -> SignalOutcome.SL_HIT
                livePrice >= signal.takeProfit3 -> SignalOutcome.TP3_HIT
                livePrice >= signal.takeProfit2 -> SignalOutcome.TP2_HIT
                else -> SignalOutcome.ACTIVE
            }
        } else {
            when {
                livePrice >= signal.stopLoss -> SignalOutcome.SL_HIT
                livePrice <= signal.takeProfit3 -> SignalOutcome.TP3_HIT
                livePrice <= signal.takeProfit2 -> SignalOutcome.TP2_HIT
                else -> SignalOutcome.ACTIVE
            }
        }
    }

    suspend fun requestAiAnalysis(
        mtf: MultiTimeframeResult,
        signal: TradeSignal
    ): Result<AiAnalysisResult> {
        val result = aiAnalyst.analyzeSetup(mtf, signal)
        result.onSuccess { ai ->
            if (signal.id > 0L) {
                dao.updateSignal(
                    signal.copy(aiVerdict = ai.verdict, aiThesis = ai.keyThesis).toEntity()
                )
            }
        }
        return result
    }

    suspend fun refreshQuickPricesForCatalog(
        instruments: List<MarketInstrument>,
        timeframe: Timeframe,
        settings: EngineSettings
    ): List<MarketScannerQuote> = coroutineScope {
        instruments.map { instrument ->
            async {
                val res = marketData.fetchCandles(instrument, timeframe)
                val fetch = res.getOrNull() ?: return@async null
                if (fetch.candles.size < 15) return@async null
                val offset = getBrokerOffsetOnce(instrument.symbol)
                val adjustedCandles = shiftCandles(fetch.candles, offset)
                val label = if (offset != 0.0) "${fetch.source} • Cal." else fetch.source
                val analysis = MlSignalEngine.analyzeTimeframe(
                    timeframe = timeframe,
                    candles = adjustedCandles,
                    source = label
                )
                val last = adjustedCandles.last().close
                val prev = adjustedCandles.first().open
                val changePct = if (prev > 0.0) ((last - prev) / prev) * 100.0 else 0.0

                // Sync active signal TP/SL for this instrument in background too!
                val existing = dao.getActiveSignalForSymbol(instrument.symbol)
                if (existing != null) {
                    val mtfSingle = MlSignalEngine.aggregateMultiTimeframe(
                        instrument = instrument,
                        primaryTimeframe = timeframe,
                        timeframeMap = mapOf(timeframe to analysis)
                    )
                    evaluateAndSyncSignal(mtfSingle, settings, forceRotate = false)
                }

                MarketScannerQuote(
                    instrument = instrument,
                    price = last,
                    periodChangePct = changePct,
                    direction = analysis.signalDirection,
                    confidencePct = analysis.confidencePct,
                    rsi = analysis.indicators.rsi14,
                    trendLabel = analysis.trendLabel,
                    sparkline = adjustedCandles.takeLast(24).map { it.close },
                    source = label,
                    isLive = fetch.isLive
                )
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun emitAlert(
        settings: EngineSettings,
        symbol: String,
        timeframe: String,
        type: String,
        title: String,
        message: String,
        price: Double,
        accentColor: Int
    ) {
        val alertId = dao.insertAlert(
            AlertLogEntity(
                symbol = symbol,
                timeframe = timeframe,
                type = type,
                title = title,
                message = message,
                price = price,
                timestamp = System.currentTimeMillis()
            )
        )
        if (settings.pushAlertsEnabled) {
            SignalNotificationManager.sendAlert(
                context = context,
                notificationId = (abs(symbol.hashCode()) + alertId.toInt()) and 0x7FFFFFFF,
                symbol = symbol,
                title = title,
                body = message,
                accentColorArgb = accentColor
            )
        }
    }
}

data class MarketScannerQuote(
    val instrument: MarketInstrument,
    val price: Double,
    val periodChangePct: Double,
    val direction: SignalDirection,
    val confidencePct: Int,
    val rsi: Double,
    val trendLabel: String,
    val sparkline: List<Double>,
    val source: String,
    val isLive: Boolean
)
