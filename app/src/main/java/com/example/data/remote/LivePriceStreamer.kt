package com.example.data.remote

import android.util.Log
import com.example.domain.Candle
import com.example.domain.MarketInstrument
import com.example.domain.Timeframe
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.retryWhen
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "LivePriceStreamer"

data class LiveKlineUpdate(
    val symbol: String,
    val timeframe: Timeframe,
    val candle: Candle,
    val isClosed: Boolean,
    val eventTimeMillis: Long
)

data class LiveMiniTicker(
    val symbol: String,
    val price: Double,
    val open24h: Double,
    val eventTimeMillis: Long
)

class LivePriceStreamer {
    private val client = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * Streams real-time sub-second forming candlestick ticks from Binance public WebSocket.
     * No API key required. Automatically reconnects on transient disconnects.
     */
    fun streamCryptoKline(
        instrument: MarketInstrument,
        timeframe: Timeframe
    ): Flow<LiveKlineUpdate> {
        val binanceSymbol = instrument.binanceSymbol?.lowercase()
            ?: return callbackFlow { close() }
        val url = "wss://stream.binance.com:9443/ws/${binanceSymbol}@kline_${timeframe.binanceInterval}"

        return callbackFlow {
            val request = Request.Builder().url(url).build()
            val ws = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    Log.d(TAG, "Kline WS opened for ${instrument.symbol} (${timeframe.label})")
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    try {
                        val root = JSONObject(text)
                        val eventTime = root.optLong("E", System.currentTimeMillis())
                        val k = root.optJSONObject("k") ?: return
                        val openTime = k.getLong("t")
                        val open = k.getString("o").toDoubleOrNull() ?: return
                        val high = k.getString("h").toDoubleOrNull() ?: return
                        val low = k.getString("l").toDoubleOrNull() ?: return
                        val close = k.getString("c").toDoubleOrNull() ?: return
                        val volume = k.getString("v").toDoubleOrNull() ?: 0.0
                        val isClosed = k.optBoolean("x", false)
                        if (close > 0.0 && high >= low) {
                            trySend(
                                LiveKlineUpdate(
                                    symbol = instrument.symbol,
                                    timeframe = timeframe,
                                    candle = Candle(openTime, open, high, low, close, volume),
                                    isClosed = isClosed,
                                    eventTimeMillis = eventTime
                                )
                            )
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Malformed kline tick: ${e.message}")
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    Log.w(TAG, "Kline WS failure for ${instrument.symbol}: ${t.message}")
                    close(t)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    Log.d(TAG, "Kline WS closed ($code): $reason")
                    close()
                }
            })

            awaitClose {
                ws.close(1000, "Unsubscribed")
            }
        }.retryWhen { _, attempt ->
            val backoffMs = (1500L * (attempt + 1)).coerceAtMost(10_000L)
            delay(backoffMs)
            true
        }
    }

    /**
     * Streams live 1-second prices for all Binance-backed instruments simultaneously
     * via a single multiplexed WebSocket connection.
     */
    fun streamCryptoMiniTickers(
        instruments: List<MarketInstrument>
    ): Flow<LiveMiniTicker> {
        val mapByBinance = instruments.mapNotNull { inst ->
            inst.binanceSymbol?.uppercase()?.let { it to inst.symbol }
        }.toMap()
        if (mapByBinance.isEmpty()) return callbackFlow { close() }

        val streams = mapByBinance.keys.joinToString("/") { "${it.lowercase()}@miniTicker" }
        val url = "wss://stream.binance.com:9443/stream?streams=$streams"

        return callbackFlow {
            val request = Request.Builder().url(url).build()
            val ws = client.newWebSocket(request, object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    try {
                        val root = JSONObject(text)
                        val data = root.optJSONObject("data") ?: root
                        val rawSym = data.optString("s").uppercase()
                        val appSym = mapByBinance[rawSym] ?: return
                        val close = data.optString("c").toDoubleOrNull() ?: return
                        val open = data.optString("o").toDoubleOrNull() ?: close
                        val eventTime = data.optLong("E", System.currentTimeMillis())
                        if (close > 0.0) {
                            trySend(
                                LiveMiniTicker(
                                    symbol = appSym,
                                    price = close,
                                    open24h = open,
                                    eventTimeMillis = eventTime
                                )
                            )
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Malformed miniTicker tick: ${e.message}")
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    Log.w(TAG, "MiniTicker WS failure: ${t.message}")
                    close(t)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    close()
                }
            })

            awaitClose {
                ws.close(1000, "Unsubscribed")
            }
        }.retryWhen { _, attempt ->
            val backoffMs = (2000L * (attempt + 1)).coerceAtMost(12_000L)
            delay(backoffMs)
            true
        }
    }
}
