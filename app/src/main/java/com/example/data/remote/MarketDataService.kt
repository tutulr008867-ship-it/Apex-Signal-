package com.example.data.remote

import android.util.Log
import com.example.domain.Candle
import com.example.domain.MarketInstrument
import com.example.domain.Timeframe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val TAG = "MarketDataService"

data class FetchResult(
    val candles: List<Candle>,
    val source: String,
    val isLive: Boolean
)

data class LiveQuoteTick(
    val price: Double,
    val quoteTimeMillis: Long,
    val marketState: String,
    val source: String
)

class MarketDataService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val cache = ConcurrentHashMap<String, FetchResult>()

    private fun cacheKey(instrument: MarketInstrument, timeframe: Timeframe): String =
        "${instrument.symbol}_${timeframe.name}"

    fun getCached(instrument: MarketInstrument, timeframe: Timeframe): FetchResult? =
        cache[cacheKey(instrument, timeframe)]

    suspend fun fetchCandles(
        instrument: MarketInstrument,
        timeframe: Timeframe
    ): Result<FetchResult> = withContext(Dispatchers.IO) {
        // 1. For crypto, try Binance Public Klines API first (ultra-low latency, no key).
        if (instrument.binanceSymbol != null) {
            val binance = fetchBinanceKlines(instrument.binanceSymbol, timeframe)
            if (binance != null && binance.candles.size >= 30) {
                cache[cacheKey(instrument, timeframe)] = binance
                return@withContext Result.success(binance)
            }
        }

        // 2. Try Yahoo Finance v8 Chart API (Forex, Metals, Energy, and Crypto backup).
        val yahoo = fetchYahooChart(instrument.yahooTicker, timeframe)
        if (yahoo != null && yahoo.candles.size >= 25) {
            cache[cacheKey(instrument, timeframe)] = yahoo
            return@withContext Result.success(yahoo)
        }

        // 3. Fallback to cached real market data if previously loaded (transparently marked).
        val existing = cache[cacheKey(instrument, timeframe)]
        if (existing != null) {
            return@withContext Result.success(existing.copy(source = "${existing.source} (Cached)", isLive = false))
        }

        Result.failure(IllegalStateException("Unable to reach live feed for ${instrument.symbol} (${timeframe.label})"))
    }

    suspend fun fetchLatestLiveQuote(
        instrument: MarketInstrument
    ): Result<LiveQuoteTick> = withContext(Dispatchers.IO) {
        if (instrument.binanceSymbol != null) {
            val url = "https://api.binance.com/api/v3/ticker/price?symbol=${instrument.binanceSymbol}"
            val req = Request.Builder().url(url).header("Accept", "application/json").build()
            try {
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string()
                        if (body != null) {
                            val price = JSONObject(body).optString("price").toDoubleOrNull()
                            if (price != null && price > 0.0) {
                                return@withContext Result.success(
                                    LiveQuoteTick(
                                        price = price,
                                        quoteTimeMillis = System.currentTimeMillis(),
                                        marketState = "REGULAR",
                                        source = if (instrument.binanceSymbol == "PAXGUSDT") "Gold Proxy WS" else "Binance Live"
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Binance fast quote failed for ${instrument.symbol}: ${e.message}")
            }
        }

        val encoded = java.net.URLEncoder.encode(instrument.yahooTicker, "UTF-8")
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$encoded?interval=1m&range=1d&includePrePost=true"
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
            )
            .header("Accept", "application/json")
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                }
                val body = resp.body?.string() ?: return@withContext Result.failure(IllegalStateException("Empty body"))
                val root = JSONObject(body)
                val first = root.optJSONObject("chart")?.optJSONArray("result")?.optJSONObject(0)
                    ?: return@withContext Result.failure(IllegalStateException("No chart data"))
                val meta = first.optJSONObject("meta")
                    ?: return@withContext Result.failure(IllegalStateException("No meta"))
                val price = meta.optDouble("regularMarketPrice", Double.NaN)
                val marketTimeSec = meta.optLong("regularMarketTime", 0L)
                val quoteTs = if (marketTimeSec > 0L) marketTimeSec * 1000L else System.currentTimeMillis()
                val isStale = (System.currentTimeMillis() - quoteTs) > 15L * 60L * 1000L
                val state = if (isStale) "CLOSED" else "REGULAR"
                if (price.isFinite() && price > 0.0) {
                    return@withContext Result.success(
                        LiveQuoteTick(
                            price = price,
                            quoteTimeMillis = quoteTs,
                            marketState = state,
                            source = if (isStale) "Market Closed" else "Live Quote"
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Yahoo fast quote failed for ${instrument.symbol}: ${e.message}")
            return@withContext Result.failure(e)
        }
        Result.failure(IllegalStateException("No live quote for ${instrument.symbol}"))
    }

    private fun fetchBinanceKlines(symbol: String, timeframe: Timeframe): FetchResult? {
        val url = "https://api.binance.com/api/v3/klines?symbol=$symbol&interval=${timeframe.binanceInterval}&limit=160"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Binance HTTP ${response.code} for $symbol ${timeframe.binanceInterval}")
                    return null
                }
                val body = response.body?.string() ?: return null
                val array = JSONArray(body)
                val candles = ArrayList<Candle>(array.length())
                for (i in 0 until array.length()) {
                    val row = array.getJSONArray(i)
                    val openTime = row.getLong(0)
                    val open = row.getString(1).toDoubleOrNull() ?: continue
                    val high = row.getString(2).toDoubleOrNull() ?: continue
                    val low = row.getString(3).toDoubleOrNull() ?: continue
                    val close = row.getString(4).toDoubleOrNull() ?: continue
                    val volume = row.getString(5).toDoubleOrNull() ?: 0.0
                    if (close > 0.0 && high >= low) {
                        candles.add(Candle(openTime, open, high, low, close, volume))
                    }
                }
                if (candles.isEmpty()) null
                else FetchResult(
                    candles = candles,
                    source = if (symbol == "PAXGUSDT") "Gold Proxy WS" else "Binance Live",
                    isLive = true
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Binance fetch failed for $symbol: ${e.message}")
            null
        }
    }

    private fun fetchYahooChart(ticker: String, timeframe: Timeframe): FetchResult? {
        val encoded = java.net.URLEncoder.encode(ticker, "UTF-8")
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$encoded" +
            "?interval=${timeframe.yahooInterval}&range=${timeframe.yahooRange}&includePrePost=false"
        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
            )
            .header("Accept", "application/json")
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Yahoo HTTP ${response.code} for $ticker ${timeframe.yahooInterval}")
                    return null
                }
                val body = response.body?.string() ?: return null
                val root = JSONObject(body)
                val chart = root.optJSONObject("chart") ?: return null
                val results = chart.optJSONArray("result") ?: return null
                if (results.length() == 0) return null
                val first = results.getJSONObject(0)
                val timestamps = first.optJSONArray("timestamp") ?: return null
                val indicators = first.optJSONObject("indicators") ?: return null
                val quotes = indicators.optJSONArray("quote") ?: return null
                if (quotes.length() == 0) return null
                val quote = quotes.getJSONObject(0)
                val opens = quote.optJSONArray("open") ?: return null
                val highs = quote.optJSONArray("high") ?: return null
                val lows = quote.optJSONArray("low") ?: return null
                val closes = quote.optJSONArray("close") ?: return null
                val volumes = quote.optJSONArray("volume")

                val raw = ArrayList<Candle>(timestamps.length())
                for (i in 0 until timestamps.length()) {
                    if (opens.isNull(i) || highs.isNull(i) || lows.isNull(i) || closes.isNull(i)) continue
                    val ts = timestamps.getLong(i) * 1000L
                    val o = opens.optDouble(i, Double.NaN)
                    val h = highs.optDouble(i, Double.NaN)
                    val l = lows.optDouble(i, Double.NaN)
                    val c = closes.optDouble(i, Double.NaN)
                    val v = if (volumes != null && !volumes.isNull(i)) volumes.optDouble(i, 0.0) else 0.0
                    if (o.isFinite() && h.isFinite() && l.isFinite() && c.isFinite() && c > 0.0 && h >= l) {
                        raw.add(Candle(ts, o, h, l, c, v.coerceAtLeast(0.0)))
                    }
                }

                // For 4H timeframe synthesized from Yahoo 60m bars, aggregate every 4 consecutive bars cleanly.
                val finalCandles = if (timeframe == Timeframe.H4 && raw.size >= 40) {
                    aggregateToFourHour(raw)
                } else {
                    raw
                }
                val trimmed = if (finalCandles.size > 160) finalCandles.takeLast(160) else finalCandles
                if (trimmed.isEmpty()) null
                else FetchResult(candles = trimmed, source = "Market Feed", isLive = true)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Yahoo fetch failed for $ticker: ${e.message}")
            null
        }
    }

    private fun aggregateToFourHour(hourly: List<Candle>): List<Candle> {
        val result = ArrayList<Candle>()
        val grouped = hourly.groupBy { it.timestamp / (4L * 60L * 60L * 1000L) }
            .toSortedMap()
        for ((_, bars) in grouped) {
            if (bars.isEmpty()) continue
            val first = bars.first()
            val last = bars.last()
            result.add(
                Candle(
                    timestamp = first.timestamp,
                    open = first.open,
                    high = bars.maxOf { it.high },
                    low = bars.minOf { it.low },
                    close = last.close,
                    volume = bars.sumOf { it.volume }
                )
            )
        }
        return result
    }
}
