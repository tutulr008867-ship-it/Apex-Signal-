package com.example.engine

import com.example.domain.Candle
import com.example.domain.IndicatorSnapshot
import com.example.domain.MarketInstrument
import com.example.domain.MultiTimeframeResult
import com.example.domain.RiskRewardMode
import com.example.domain.SignalDirection
import com.example.domain.SignalOutcome
import com.example.domain.Timeframe
import com.example.domain.TimeframeAnalysis
import com.example.domain.TradeSignal
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Calibrated Logistic Ensemble Scoring Model combining 8 orthogonal technical factors
 * across multiple timeframes, with online feedback adaptation from closed TP/SL history.
 */
object MlSignalEngine {

    data class ModelWeights(
        val trend: Double = 1.15,
        val rsi: Double = 0.65,
        val macd: Double = 0.90,
        val bollinger: Double = 0.55,
        val stochastic: Double = 0.45,
        val adxDirectional: Double = 0.85,
        val vwap: Double = 0.50,
        val momentumCandle: Double = 0.40
    )

    fun adaptWeightsFromHistory(recentClosed: List<TradeSignal>): ModelWeights {
        if (recentClosed.size < 3) return ModelWeights()
        val winRate = recentClosed.count { it.outcome != SignalOutcome.SL_HIT }.toDouble() / recentClosed.size
        // When win rate drops below 50%, lean harder on trend/ADX confirmation and dampen noisy oscillators.
        val trendBoost = if (winRate < 0.50) 1.32 else if (winRate > 0.68) 1.10 else 1.18
        val oscillatorScale = if (winRate < 0.50) 0.82 else 1.05
        return ModelWeights(
            trend = trendBoost,
            rsi = 0.65 * oscillatorScale,
            macd = 0.95,
            bollinger = 0.55 * oscillatorScale,
            stochastic = 0.45 * oscillatorScale,
            adxDirectional = if (winRate < 0.50) 1.05 else 0.88,
            vwap = 0.55,
            momentumCandle = 0.40
        )
    }

    fun analyzeTimeframe(
        timeframe: Timeframe,
        candles: List<Candle>,
        source: String,
        weights: ModelWeights = ModelWeights()
    ): TimeframeAnalysis {
        val indicators = TechnicalIndicators.calculate(candles)
        val price = candles.last().close

        // Normalized feature vector in [-1.0, +1.0]
        val trendScore = computeTrendFeature(price, indicators)
        val rsiScore = computeRsiFeature(indicators.rsi14, trendScore)
        val macdScore = computeMacdFeature(indicators, price)
        val bbScore = computeBollingerFeature(indicators.bbPercentB, trendScore)
        val stochScore = computeStochFeature(indicators.stochK, indicators.stochD)
        val adxDirScore = computeAdxFeature(indicators.adx14, indicators.plusDi, indicators.minusDi)
        val vwapScore = ((price - indicators.vwap) / max(indicators.atr14 * 2.0, 1e-9)).coerceIn(-1.0, 1.0)
        val candleScore = computeCandleMomentum(candles)

        // Volume confirmation multiplier
        val volMultiplier = when {
            indicators.volumeRatio >= 1.4 -> 1.12
            indicators.volumeRatio >= 1.0 -> 1.02
            else -> 0.94
        }

        val z = (
            weights.trend * trendScore +
                weights.rsi * rsiScore +
                weights.macd * macdScore +
                weights.bollinger * bbScore +
                weights.stochastic * stochScore +
                weights.adxDirectional * adxDirScore +
                weights.vwap * vwapScore +
                weights.momentumCandle * candleScore
            ) * volMultiplier

        // Logistic sigmoid maps ensemble logit z into calibrated probability P(UP)
        val rawProb = 1.0 / (1.0 + exp(-z * 0.95))
        val direction = if (rawProb >= 0.5) SignalDirection.BUY else SignalDirection.SELL
        val directionalProb = if (direction == SignalDirection.BUY) rawProb else (1.0 - rawProb)
        val confidencePct = (directionalProb * 100.0).toInt().coerceIn(51, 96)

        val trendLabel = when {
            trendScore > 0.55 && indicators.adx14 >= 22.0 -> "Strong Uptrend"
            trendScore > 0.2 -> "Bullish Bias"
            trendScore < -0.55 && indicators.adx14 >= 22.0 -> "Strong Downtrend"
            trendScore < -0.2 -> "Bearish Bias"
            else -> "Ranging / Squeeze"
        }

        return TimeframeAnalysis(
            timeframe = timeframe,
            candles = candles,
            indicators = indicators,
            bullProbability = rawProb,
            signalDirection = direction,
            confidencePct = confidencePct,
            trendLabel = trendLabel,
            dataSource = source
        )
    }

    fun aggregateMultiTimeframe(
        instrument: MarketInstrument,
        primaryTimeframe: Timeframe,
        timeframeMap: Map<Timeframe, TimeframeAnalysis>
    ): MultiTimeframeResult {
        var weightedSum = 0.0
        var totalWeight = 0.0
        timeframeMap.forEach { (tf, analysis) ->
            // Slightly boost the user's selected primary timeframe while preserving higher-TF authority.
            val w = if (tf == primaryTimeframe) tf.weight * 1.25 else tf.weight
            weightedSum += analysis.bullProbability * w
            totalWeight += w
        }
        val compositeProb = if (totalWeight > 0.0) weightedSum / totalWeight else 0.5
        val direction = if (compositeProb >= 0.5) SignalDirection.BUY else SignalDirection.SELL
        val alignmentCount = timeframeMap.values.count { it.signalDirection == direction }
        val baseConf = if (direction == SignalDirection.BUY) compositeProb else (1.0 - compositeProb)
        // Confluence bonus rewards unanimous multi-timeframe agreement
        val alignmentBonus = when {
            timeframeMap.isEmpty() -> 0.0
            alignmentCount == timeframeMap.size -> 0.06
            alignmentCount >= timeframeMap.size - 1 -> 0.03
            else -> -0.04
        }
        val compositeConf = ((baseConf + alignmentBonus) * 100.0).toInt().coerceIn(50, 97)
        val source = timeframeMap[primaryTimeframe]?.dataSource
            ?: timeframeMap.values.firstOrNull()?.dataSource
            ?: "Market Feed"

        return MultiTimeframeResult(
            instrument = instrument,
            primaryTimeframe = primaryTimeframe,
            timeframeMap = timeframeMap,
            compositeBullProb = compositeProb,
            compositeDirection = direction,
            compositeConfidence = compositeConf,
            alignmentCount = alignmentCount,
            totalTimeframes = timeframeMap.size,
            fetchedAtMillis = System.currentTimeMillis(),
            feedSource = source
        )
    }

    fun buildTradeSignal(
        mtf: MultiTimeframeResult,
        rrMode: RiskRewardMode,
        isAutoRotated: Boolean = false,
        rotationCount: Int = 0
    ): TradeSignal {
        val primary = mtf.timeframeMap[mtf.primaryTimeframe]
            ?: mtf.timeframeMap.values.first()
        val ind = primary.indicators
        val entry = primary.candles.last().close
        val atr = max(ind.atr14, entry * 0.0008)
        val decimals = mtf.instrument.decimals
        val direction = mtf.compositeDirection

        // Volatility & structure-aware Stop Loss placement
        val rawRisk = atr * rrMode.slAtrMult
        val minRisk = entry * 0.0010
        val maxRisk = entry * 0.035
        val riskDistance: Double
        val stopLoss: Double
        val tp1: Double
        val tp2: Double
        val tp3: Double

        if (direction == SignalDirection.BUY) {
            val structStop = ind.swingLow - atr * 0.15
            val atrStop = entry - rawRisk
            val candidateRisk = entry - min(structStop, atrStop)
            riskDistance = candidateRisk.coerceIn(minRisk, maxRisk)
            stopLoss = roundTo(entry - riskDistance, decimals)
            tp1 = roundTo(entry + riskDistance * rrMode.tp1R, decimals)
            tp2 = roundTo(entry + riskDistance * rrMode.tp2R, decimals)
            tp3 = roundTo(entry + riskDistance * rrMode.tp3R, decimals)
        } else {
            val structStop = ind.swingHigh + atr * 0.15
            val atrStop = entry + rawRisk
            val candidateRisk = max(structStop, atrStop) - entry
            riskDistance = candidateRisk.coerceIn(minRisk, maxRisk)
            stopLoss = roundTo(entry + riskDistance, decimals)
            tp1 = roundTo(entry - riskDistance * rrMode.tp1R, decimals)
            tp2 = roundTo(entry - riskDistance * rrMode.tp2R, decimals)
            tp3 = roundTo(entry - riskDistance * rrMode.tp3R, decimals)
        }

        val summary = buildString {
            append("${mtf.alignmentCount}/${mtf.totalTimeframes} TFs aligned ${direction.label}")
            append(" • ${primary.trendLabel}")
            append(" • RSI ${ind.rsi14.toInt()}")
            append(" • ADX ${ind.adx14.toInt()}")
        }

        return TradeSignal(
            symbol = mtf.instrument.symbol,
            displayName = mtf.instrument.displayName,
            category = mtf.instrument.category,
            timeframe = mtf.primaryTimeframe,
            direction = direction,
            entryPrice = roundTo(entry, decimals),
            stopLoss = stopLoss,
            takeProfit1 = tp1,
            takeProfit2 = tp2,
            takeProfit3 = tp3,
            livePrice = roundTo(entry, decimals),
            confidencePct = mtf.compositeConfidence,
            mlProbBuy = mtf.compositeBullProb,
            riskReward = rrMode.tp2R,
            rsiAtEntry = ind.rsi14,
            macdHistAtEntry = ind.macdHistogram,
            adxAtEntry = ind.adx14,
            atrAtEntry = atr,
            confluenceSummary = summary,
            outcome = SignalOutcome.ACTIVE,
            pnlPercent = 0.0,
            isAutoRotated = isAutoRotated,
            rotationCount = rotationCount,
            createdAtMillis = System.currentTimeMillis()
        )
    }

    fun computeLivePnlPct(signal: TradeSignal, price: Double): Double {
        if (signal.entryPrice <= 0.0) return 0.0
        val diff = if (signal.direction == SignalDirection.BUY) {
            price - signal.entryPrice
        } else {
            signal.entryPrice - price
        }
        return (diff / signal.entryPrice) * 100.0
    }

    private fun computeTrendFeature(price: Double, ind: IndicatorSnapshot): Double {
        var score = 0.0
        if (ind.ema9 > ind.ema21) score += 0.35 else score -= 0.35
        if (ind.ema21 > ind.ema50) score += 0.35 else score -= 0.35
        if (price > ind.ema200) score += 0.30 else score -= 0.30
        return score.coerceIn(-1.0, 1.0)
    }

    private fun computeRsiFeature(rsi: Double, trendScore: Double): Double {
        // Hybrid momentum + extreme reversion: strong oversold bounces, healthy trend pullbacks score high.
        return when {
            rsi < 28.0 -> 0.85
            rsi > 72.0 -> -0.85
            trendScore >= 0.0 && rsi in 42.0..65.0 -> 0.50
            trendScore <= 0.0 && rsi in 35.0..58.0 -> -0.50
            else -> ((rsi - 50.0) / 30.0).coerceIn(-0.6, 0.6)
        }
    }

    private fun computeMacdFeature(ind: IndicatorSnapshot, price: Double): Double {
        val normScale = max(ind.atr14 * 0.25, price * 0.0005)
        val histNorm = (ind.macdHistogram / normScale).coerceIn(-1.0, 1.0)
        val slopeNorm = (ind.macdHistSlope / normScale).coerceIn(-1.0, 1.0)
        val crossBonus = if (ind.macdLine >= ind.macdSignal) 0.25 else -0.25
        return (histNorm * 0.50 + slopeNorm * 0.30 + crossBonus).coerceIn(-1.0, 1.0)
    }

    private fun computeBollingerFeature(percentB: Double, trendScore: Double): Double {
        return when {
            percentB <= 0.08 -> 0.70
            percentB >= 0.92 -> -0.70
            trendScore > 0.3 && percentB > 0.6 -> 0.35
            trendScore < -0.3 && percentB < 0.4 -> -0.35
            else -> (0.5 - percentB).coerceIn(-0.6, 0.6)
        }
    }

    private fun computeStochFeature(k: Double, d: Double): Double {
        val diff = ((k - d) / 20.0).coerceIn(-1.0, 1.0)
        return when {
            k < 22.0 && k > d -> 0.80
            k > 78.0 && k < d -> -0.80
            else -> diff * 0.55
        }
    }

    private fun computeAdxFeature(adx: Double, plusDi: Double, minusDi: Double): Double {
        val diSpread = ((plusDi - minusDi) / max(plusDi + minusDi, 1.0)).coerceIn(-1.0, 1.0)
        val strengthWeight = (adx / 30.0).coerceIn(0.35, 1.25)
        return (diSpread * strengthWeight).coerceIn(-1.0, 1.0)
    }

    private fun computeCandleMomentum(candles: List<Candle>): Double {
        val sample = candles.takeLast(5)
        if (sample.isEmpty()) return 0.0
        var sum = 0.0
        sample.forEachIndexed { idx, c ->
            val range = max(c.high - c.low, 1e-9)
            val body = (c.close - c.open) / range
            val recencyWeight = 0.6 + idx * 0.15
            sum += body * recencyWeight
        }
        return (sum / sample.size).coerceIn(-1.0, 1.0)
    }

    private fun roundTo(value: Double, decimals: Int): Double {
        var factor = 1.0
        repeat(decimals) { factor *= 10.0 }
        return round(value * factor) / factor
    }
}
