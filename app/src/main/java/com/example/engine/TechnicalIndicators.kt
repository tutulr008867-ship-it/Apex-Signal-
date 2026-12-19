package com.example.engine

import com.example.domain.Candle
import com.example.domain.IndicatorSnapshot
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object TechnicalIndicators {

    fun calculate(candles: List<Candle>): IndicatorSnapshot {
        require(candles.size >= 15) { "At least 15 candles required for indicator computation" }

        val closes = candles.map { it.close }
        val highs = candles.map { it.high }
        val lows = candles.map { it.low }
        val volumes = candles.map { it.volume }

        val ema9Series = emaSeries(closes, 9)
        val ema21Series = emaSeries(closes, 21)
        val ema50Series = emaSeries(closes, 50)
        val ema200Series = emaSeries(closes, min(200, max(55, closes.size)))

        val rsiSeries = rsiSeries(closes, 14)
        val (macdLineSeries, macdSignalSeries, macdHistSeries) = macd(closes, 12, 26, 9)
        val (bbUpperSeries, bbMidSeries, bbLowerSeries) = bollingerBands(closes, 20, 2.0)
        val atr14 = atr(highs, lows, closes, 14).lastOrNull() ?: (closes.last() * 0.002)
        val (adx14, plusDi, minusDi) = adx(highs, lows, closes, 14)
        val (stochK, stochD) = stochastic(highs, lows, closes, 14, 3)

        val vwap = rollingVwap(candles, min(48, candles.size))
        val volumeRatio = volumeRatio(volumes, 20)

        val lookback = min(20, max(6, candles.size - 1))
        val recentSlice = candles.subList(candles.size - lookback - 1, candles.size - 1)
        val swingHigh = recentSlice.maxOf { it.high }
        val swingLow = recentSlice.minOf { it.low }

        val lastClose = closes.last()
        val bbUpper = bbUpperSeries.last()
        val bbMid = bbMidSeries.last()
        val bbLower = bbLowerSeries.last()
        val bbSpan = max(bbUpper - bbLower, 1e-9)
        val bbPercentB = ((lastClose - bbLower) / bbSpan).coerceIn(-0.5, 1.5)
        val bbBandwidth = (bbUpper - bbLower) / max(bbMid, 1e-9)

        val lastHist = macdHistSeries.lastOrNull() ?: 0.0
        val prevHist = if (macdHistSeries.size >= 2) macdHistSeries[macdHistSeries.size - 2] else lastHist

        return IndicatorSnapshot(
            rsi14 = rsiSeries.lastOrNull() ?: 50.0,
            macdLine = macdLineSeries.lastOrNull() ?: 0.0,
            macdSignal = macdSignalSeries.lastOrNull() ?: 0.0,
            macdHistogram = lastHist,
            macdHistSlope = lastHist - prevHist,
            ema9 = ema9Series.last(),
            ema21 = ema21Series.last(),
            ema50 = ema50Series.last(),
            ema200 = ema200Series.last(),
            bbUpper = bbUpper,
            bbMiddle = bbMid,
            bbLower = bbLower,
            bbPercentB = bbPercentB,
            bbBandwidth = bbBandwidth,
            atr14 = max(atr14, lastClose * 0.0005),
            adx14 = adx14,
            plusDi = plusDi,
            minusDi = minusDi,
            stochK = stochK,
            stochD = stochD,
            vwap = vwap,
            volumeRatio = volumeRatio,
            swingHigh = swingHigh,
            swingLow = swingLow,
            ema9Series = ema9Series,
            ema21Series = ema21Series,
            ema50Series = ema50Series,
            bbUpperSeries = bbUpperSeries,
            bbLowerSeries = bbLowerSeries,
            rsiSeries = rsiSeries
        )
    }

    fun emaSeries(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val k = 2.0 / (period + 1.0)
        val result = ArrayList<Double>(values.size)
        var ema = values.first()
        result.add(ema)
        for (i in 1 until values.size) {
            ema = values[i] * k + ema * (1.0 - k)
            result.add(ema)
        }
        return result
    }

    fun rsiSeries(closes: List<Double>, period: Int = 14): List<Double> {
        if (closes.size <= period) return List(closes.size) { 50.0 }
        val result = MutableList(closes.size) { 50.0 }
        var avgGain = 0.0
        var avgLoss = 0.0
        for (i in 1..period) {
            val delta = closes[i] - closes[i - 1]
            if (delta >= 0) avgGain += delta else avgLoss += -delta
        }
        avgGain /= period
        avgLoss /= period
        result[period] = if (avgLoss == 0.0) 100.0 else 100.0 - (100.0 / (1.0 + avgGain / avgLoss))

        for (i in (period + 1) until closes.size) {
            val delta = closes[i] - closes[i - 1]
            val gain = if (delta > 0) delta else 0.0
            val loss = if (delta < 0) -delta else 0.0
            avgGain = (avgGain * (period - 1) + gain) / period
            avgLoss = (avgLoss * (period - 1) + loss) / period
            result[i] = if (avgLoss == 0.0) 100.0 else 100.0 - (100.0 / (1.0 + avgGain / avgLoss))
        }
        return result
    }

    fun macd(
        closes: List<Double>,
        fast: Int = 12,
        slow: Int = 26,
        signal: Int = 9
    ): Triple<List<Double>, List<Double>, List<Double>> {
        val fastEma = emaSeries(closes, fast)
        val slowEma = emaSeries(closes, slow)
        val macdLine = closes.indices.map { fastEma[it] - slowEma[it] }
        val signalLine = emaSeries(macdLine, signal)
        val histogram = closes.indices.map { macdLine[it] - signalLine[it] }
        return Triple(macdLine, signalLine, histogram)
    }

    fun bollingerBands(
        closes: List<Double>,
        period: Int = 20,
        stdDevMult: Double = 2.0
    ): Triple<List<Double>, List<Double>, List<Double>> {
        val upper = ArrayList<Double>(closes.size)
        val middle = ArrayList<Double>(closes.size)
        val lower = ArrayList<Double>(closes.size)
        for (i in closes.indices) {
            val start = max(0, i - period + 1)
            val window = closes.subList(start, i + 1)
            val mean = window.average()
            val variance = window.sumOf { (it - mean) * (it - mean) } / max(window.size, 1)
            val sd = sqrt(variance)
            middle.add(mean)
            upper.add(mean + stdDevMult * sd)
            lower.add(mean - stdDevMult * sd)
        }
        return Triple(upper, middle, lower)
    }

    fun atr(highs: List<Double>, lows: List<Double>, closes: List<Double>, period: Int = 14): List<Double> {
        if (closes.size < 2) return listOf(0.0)
        val tr = ArrayList<Double>(closes.size)
        tr.add(highs[0] - lows[0])
        for (i in 1 until closes.size) {
            val hl = highs[i] - lows[i]
            val hc = abs(highs[i] - closes[i - 1])
            val lc = abs(lows[i] - closes[i - 1])
            tr.add(max(hl, max(hc, lc)))
        }
        val result = ArrayList<Double>(tr.size)
        var current = tr.take(min(period, tr.size)).average()
        for (i in tr.indices) {
            current = if (i < period) {
                tr.take(i + 1).average()
            } else {
                (current * (period - 1) + tr[i]) / period
            }
            result.add(current)
        }
        return result
    }

    fun adx(highs: List<Double>, lows: List<Double>, closes: List<Double>, period: Int = 14): Triple<Double, Double, Double> {
        if (closes.size < period + 2) return Triple(20.0, 20.0, 20.0)
        var smoothTr = 0.0
        var smoothPlusDm = 0.0
        var smoothMinusDm = 0.0
        val dxList = ArrayList<Double>()

        for (i in 1 until closes.size) {
            val upMove = highs[i] - highs[i - 1]
            val downMove = lows[i - 1] - lows[i]
            val plusDm = if (upMove > downMove && upMove > 0) upMove else 0.0
            val minusDm = if (downMove > upMove && downMove > 0) downMove else 0.0
            val tr = max(
                highs[i] - lows[i],
                max(abs(highs[i] - closes[i - 1]), abs(lows[i] - closes[i - 1]))
            )

            if (i <= period) {
                smoothTr += tr
                smoothPlusDm += plusDm
                smoothMinusDm += minusDm
            } else {
                smoothTr = smoothTr - (smoothTr / period) + tr
                smoothPlusDm = smoothPlusDm - (smoothPlusDm / period) + plusDm
                smoothMinusDm = smoothMinusDm - (smoothMinusDm / period) + minusDm
            }

            if (i >= period && smoothTr > 1e-9) {
                val pDi = 100.0 * (smoothPlusDm / smoothTr)
                val mDi = 100.0 * (smoothMinusDm / smoothTr)
                val denom = max(pDi + mDi, 1e-9)
                dxList.add(100.0 * abs(pDi - mDi) / denom)
            }
        }

        val lastTr = max(smoothTr, 1e-9)
        val plusDi = (100.0 * smoothPlusDm / lastTr).coerceIn(0.0, 100.0)
        val minusDi = (100.0 * smoothMinusDm / lastTr).coerceIn(0.0, 100.0)
        val adxValue = if (dxList.isEmpty()) 20.0 else dxList.takeLast(period).average()
        return Triple(adxValue.coerceIn(0.0, 100.0), plusDi, minusDi)
    }

    fun stochastic(
        highs: List<Double>,
        lows: List<Double>,
        closes: List<Double>,
        kPeriod: Int = 14,
        dPeriod: Int = 3
    ): Pair<Double, Double> {
        val kValues = ArrayList<Double>()
        val startIdx = max(kPeriod - 1, closes.size - (dPeriod + 4))
        for (i in startIdx until closes.size) {
            val from = max(0, i - kPeriod + 1)
            val hh = highs.subList(from, i + 1).maxOrNull() ?: closes[i]
            val ll = lows.subList(from, i + 1).minOrNull() ?: closes[i]
            val span = max(hh - ll, 1e-9)
            kValues.add(((closes[i] - ll) / span * 100.0).coerceIn(0.0, 100.0))
        }
        val k = kValues.lastOrNull() ?: 50.0
        val d = if (kValues.isEmpty()) 50.0 else kValues.takeLast(dPeriod).average()
        return Pair(k, d)
    }

    private fun rollingVwap(candles: List<Candle>, window: Int): Double {
        val slice = if (candles.size > window) candles.takeLast(window) else candles
        var tpVol = 0.0
        var totalVol = 0.0
        for (c in slice) {
            val tp = (c.high + c.low + c.close) / 3.0
            val w = if (c.volume > 0.0) c.volume else 1.0
            tpVol += tp * w
            totalVol += w
        }
        return if (totalVol > 0.0) tpVol / totalVol else candles.last().close
    }

    private fun volumeRatio(volumes: List<Double>, period: Int): Double {
        if (volumes.size < 3) return 1.0
        val nonZero = volumes.count { it > 0.0 }
        if (nonZero < 3) return 1.0 // Forex Yahoo feed often reports 0 tick volume
        val recent = volumes.last()
        val avg = volumes.dropLast(1).takeLast(period).average()
        return if (avg > 0.0) (recent / avg).coerceIn(0.2, 5.0) else 1.0
    }
}
