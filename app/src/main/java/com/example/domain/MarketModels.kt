package com.example.domain

enum class AssetCategory(val label: String) {
    ALL("All"),
    FOREX("Forex"),
    METALS("Metals"),
    CRYPTO("Crypto"),
    ENERGY("Energy")
}

enum class Timeframe(
    val label: String,
    val binanceInterval: String,
    val yahooInterval: String,
    val yahooRange: String,
    val weight: Double
) {
    M5("5m", "5m", "5m", "1d", 0.10),
    M15("15m", "15m", "15m", "5d", 0.18),
    H1("1H", "1h", "60m", "1mo", 0.25),
    H4("4H", "4h", "60m", "3mo", 0.25),
    D1("1D", "1d", "1d", "1y", 0.22)
}

enum class SignalDirection(val label: String) {
    BUY("BUY"),
    SELL("SELL")
}

enum class SignalOutcome(val label: String) {
    ACTIVE("ACTIVE"),
    TP1_HIT("TP1 HIT"),
    TP2_HIT("TP2 HIT"),
    TP3_HIT("TP3 HIT"),
    SL_HIT("SL HIT")
}

enum class RiskRewardMode(val label: String, val slAtrMult: Double, val tp1R: Double, val tp2R: Double, val tp3R: Double) {
    CONSERVATIVE("Conservative (1:1.5)", 1.6, 0.9, 1.5, 2.2),
    BALANCED("Balanced (1:2.0)", 1.4, 1.0, 2.0, 3.0),
    AGGRESSIVE("Aggressive (1:3.0)", 1.2, 1.2, 2.5, 3.8)
}

enum class MarketFeedStatus {
    CONNECTING,
    LIVE,
    DELAYED,
    ERROR
}

data class MarketInstrument(
    val symbol: String,
    val displayName: String,
    val category: AssetCategory,
    val yahooTicker: String,
    val binanceSymbol: String? = null,
    val exnessSymbol: String = "",
    val decimals: Int = 4,
    val unitTag: String = ""
)

object MarketCatalog {
    val instruments: List<MarketInstrument> = listOf(
        // Forex
        MarketInstrument("EUR/USD", "Euro / US Dollar", AssetCategory.FOREX, "EURUSD=X", exnessSymbol = "EURUSD", decimals = 5, unitTag = "FX"),
        MarketInstrument("GBP/USD", "British Pound / USD", AssetCategory.FOREX, "GBPUSD=X", exnessSymbol = "GBPUSD", decimals = 5, unitTag = "FX"),
        MarketInstrument("USD/JPY", "US Dollar / Yen", AssetCategory.FOREX, "JPY=X", exnessSymbol = "USDJPY", decimals = 3, unitTag = "FX"),
        MarketInstrument("AUD/USD", "Aussie Dollar / USD", AssetCategory.FOREX, "AUDUSD=X", exnessSymbol = "AUDUSD", decimals = 5, unitTag = "FX"),
        // Metals (PAXGUSDT streams spot-gold parity live via WebSocket; calibrate offset for exact Exness pip match)
        MarketInstrument("XAU/USD", "Gold Spot", AssetCategory.METALS, "GC=F", binanceSymbol = "PAXGUSDT", exnessSymbol = "XAUUSD", decimals = 2, unitTag = "AU"),
        MarketInstrument("XAG/USD", "Silver Spot", AssetCategory.METALS, "SI=F", exnessSymbol = "XAGUSD", decimals = 3, unitTag = "AG"),
        // Crypto
        MarketInstrument("BTC/USD", "Bitcoin", AssetCategory.CRYPTO, "BTC-USD", binanceSymbol = "BTCUSDT", exnessSymbol = "BTCUSD", decimals = 2, unitTag = "BTC"),
        MarketInstrument("ETH/USD", "Ethereum", AssetCategory.CRYPTO, "ETH-USD", binanceSymbol = "ETHUSDT", exnessSymbol = "ETHUSD", decimals = 2, unitTag = "ETH"),
        MarketInstrument("SOL/USD", "Solana", AssetCategory.CRYPTO, "SOL-USD", binanceSymbol = "SOLUSDT", exnessSymbol = "SOLUSD", decimals = 2, unitTag = "SOL"),
        // Energy
        MarketInstrument("WTI/USD", "WTI Crude Oil", AssetCategory.ENERGY, "CL=F", exnessSymbol = "USOIL", decimals = 2, unitTag = "OIL"),
        MarketInstrument("BRENT", "Brent Crude Oil", AssetCategory.ENERGY, "BZ=F", exnessSymbol = "UKOIL", decimals = 2, unitTag = "BRT"),
        MarketInstrument("NG/USD", "Natural Gas", AssetCategory.ENERGY, "NG=F", exnessSymbol = "XNGUSD", decimals = 3, unitTag = "GAS")
    )

    fun bySymbol(symbol: String): MarketInstrument =
        instruments.firstOrNull { it.symbol == symbol } ?: instruments.first()
}

data class Candle(
    val timestamp: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

data class IndicatorSnapshot(
    val rsi14: Double,
    val macdLine: Double,
    val macdSignal: Double,
    val macdHistogram: Double,
    val macdHistSlope: Double,
    val ema9: Double,
    val ema21: Double,
    val ema50: Double,
    val ema200: Double,
    val bbUpper: Double,
    val bbMiddle: Double,
    val bbLower: Double,
    val bbPercentB: Double,
    val bbBandwidth: Double,
    val atr14: Double,
    val adx14: Double,
    val plusDi: Double,
    val minusDi: Double,
    val stochK: Double,
    val stochD: Double,
    val vwap: Double,
    val volumeRatio: Double,
    val swingHigh: Double,
    val swingLow: Double,
    val ema9Series: List<Double>,
    val ema21Series: List<Double>,
    val ema50Series: List<Double>,
    val bbUpperSeries: List<Double>,
    val bbLowerSeries: List<Double>,
    val rsiSeries: List<Double>
)

data class TimeframeAnalysis(
    val timeframe: Timeframe,
    val candles: List<Candle>,
    val indicators: IndicatorSnapshot,
    val bullProbability: Double, // 0.0 to 1.0
    val signalDirection: SignalDirection,
    val confidencePct: Int,
    val trendLabel: String,
    val dataSource: String
)

data class MultiTimeframeResult(
    val instrument: MarketInstrument,
    val primaryTimeframe: Timeframe,
    val timeframeMap: Map<Timeframe, TimeframeAnalysis>,
    val compositeBullProb: Double,
    val compositeDirection: SignalDirection,
    val compositeConfidence: Int,
    val alignmentCount: Int,
    val totalTimeframes: Int,
    val fetchedAtMillis: Long,
    val feedSource: String
)

data class TradeSignal(
    val id: Long = 0L,
    val symbol: String,
    val displayName: String,
    val category: AssetCategory,
    val timeframe: Timeframe,
    val direction: SignalDirection,
    val entryPrice: Double,
    val stopLoss: Double,
    val takeProfit1: Double,
    val takeProfit2: Double,
    val takeProfit3: Double,
    val livePrice: Double,
    val exitPrice: Double? = null,
    val confidencePct: Int,
    val mlProbBuy: Double,
    val riskReward: Double,
    val rsiAtEntry: Double,
    val macdHistAtEntry: Double,
    val adxAtEntry: Double,
    val atrAtEntry: Double,
    val confluenceSummary: String,
    val outcome: SignalOutcome = SignalOutcome.ACTIVE,
    val pnlPercent: Double = 0.0,
    val tp1Notified: Boolean = false,
    val isAutoRotated: Boolean = false,
    val rotationCount: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val closedAtMillis: Long? = null,
    val aiVerdict: String? = null,
    val aiThesis: String? = null
)

data class AlertLogItem(
    val id: Long = 0L,
    val symbol: String,
    val timeframe: String,
    val type: String, // "NEW_ENTRY", "TP_HIT", "SL_HIT", "AUTO_ROTATE", "TP1_MILESTONE"
    val title: String,
    val message: String,
    val price: Double,
    val timestamp: Long = System.currentTimeMillis()
)

data class EngineSettings(
    val pushAlertsEnabled: Boolean = true,
    val autoRotateEnabled: Boolean = true,
    val minConfidencePct: Int = 55,
    val refreshIntervalSeconds: Int = 20,
    val riskRewardMode: RiskRewardMode = RiskRewardMode.BALANCED,
    val selectedTimeframe: Timeframe = Timeframe.M15
)

data class AiAnalysisResult(
    val verdict: String,
    val conviction: String,
    val keyThesis: String,
    val riskFactor: String,
    val executionTip: String,
    val analyzedAtMillis: Long = System.currentTimeMillis()
)

fun formatPrice(value: Double, decimals: Int): String {
    return String.format(java.util.Locale.US, "%.${decimals}f", value)
}

fun formatSignedPct(value: Double): String {
    val sign = if (value >= 0.0) "+" else ""
    return String.format(java.util.Locale.US, "%s%.2f%%", sign, value)
}
