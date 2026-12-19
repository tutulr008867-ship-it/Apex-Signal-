package com.example.ai

import android.util.Log
import com.example.domain.AiAnalysisResult
import com.example.domain.MultiTimeframeResult
import com.example.domain.TradeSignal
import com.example.domain.formatPrice
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiMarketAnalyst"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class AiMarketAnalyst {

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "verdict" to Schema.enumeration(
                values = listOf("STRONG BUY", "BUY", "WAIT", "SELL", "STRONG SELL"),
                description = "Concise multi-timeframe trade verdict"
            ),
            "conviction" to Schema.string(description = "Short conviction label like High (84%), Moderate (66%), or Low"),
            "keyThesis" to Schema.string(description = "2 concise sentences explaining multi-timeframe technical & indicator confluence"),
            "riskFactor" to Schema.string(description = "1 concise sentence describing the main invalidation risk or liquidity trap"),
            "executionTip" to Schema.string(description = "1 concise sentence with tactical entry, TP scaling, or trailing stop guidance")
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = analysisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun analyzeSetup(
        mtf: MultiTimeframeResult,
        signal: TradeSignal
    ): Result<AiAnalysisResult> {
        val dec = mtf.instrument.decimals
        val tfSummary = mtf.timeframeMap.entries.sortedBy { it.key.ordinal }.joinToString("\n") { (tf, a) ->
            val i = a.indicators
            "- ${tf.label}: ${a.signalDirection.label} (${a.confidencePct}%), Trend=${a.trendLabel}, " +
                "RSI=${String.format(java.util.Locale.US, "%.1f", i.rsi14)}, " +
                "ADX=${String.format(java.util.Locale.US, "%.1f", i.adx14)} (+DI ${i.plusDi.toInt()}/-DI ${i.minusDi.toInt()}), " +
                "MACD_Hist=${String.format(java.util.Locale.US, "%.5f", i.macdHistogram)}, " +
                "BB%B=${String.format(java.util.Locale.US, "%.2f", i.bbPercentB)}, " +
                "Stoch=${i.stochK.toInt()}/${i.stochD.toInt()}"
        }

        val prompt = """
            You are a quantitative multi-asset market strategist analyzing LIVE technical data for ${mtf.instrument.symbol} (${mtf.instrument.displayName}, ${mtf.instrument.category.label}).
            Active quantitative ensemble signal: ${signal.direction.label} (${signal.confidencePct}% ML confidence, ${mtf.alignmentCount}/${mtf.totalTimeframes} timeframes aligned).
            Entry: ${formatPrice(signal.entryPrice, dec)}
            Stop Loss: ${formatPrice(signal.stopLoss, dec)}
            TP1: ${formatPrice(signal.takeProfit1, dec)} | TP2: ${formatPrice(signal.takeProfit2, dec)} | TP3: ${formatPrice(signal.takeProfit3, dec)}
            Live Price: ${formatPrice(signal.livePrice, dec)}
            Multi-Timeframe Breakdown:
            $tfSummary

            Evaluate the alignment between lower timeframes (5m/15m) and higher timeframes (1H/4H/1D), indicator divergences, volatility (ADX/BB), and risk-reward placement. Respond strictly using the JSON schema. Be objective and concise.
        """.trimIndent()

        return try {
            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("AI analyst returned an empty response."))
            }

            val json = JSONObject(jsonString)
            Result.success(
                AiAnalysisResult(
                    verdict = json.getString("verdict"),
                    conviction = json.getString("conviction"),
                    keyThesis = json.getString("keyThesis"),
                    riskFactor = json.getString("riskFactor"),
                    executionTip = json.getString("executionTip")
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI analysis timed out after fallback attempt", e)
            Result.failure(IllegalStateException("AI analysis timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI market analysis failed", e)
            val raw = e.localizedMessage.orEmpty()
            val friendly = if (raw.contains("Default FirebaseApp is not initialized", ignoreCase = true)) {
                IllegalStateException(
                    "Firebase is not configured in this APK (missing app/google-services.json). " +
                        "Include google-services.json in your GitHub build (or set GOOGLE_SERVICES_JSON_BASE64 secret) and rebuild."
                )
            } else {
                e
            }
            Result.failure(friendly)
        }
    }
}
