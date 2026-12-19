package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.MarketScannerQuote
import com.example.data.TradingRepository
import com.example.domain.AiAnalysisResult
import com.example.domain.AlertLogItem
import com.example.domain.AssetCategory
import com.example.domain.Candle
import com.example.domain.EngineSettings
import com.example.domain.MarketCatalog
import com.example.domain.MarketFeedStatus
import com.example.domain.MarketInstrument
import com.example.domain.MultiTimeframeResult
import com.example.domain.RiskRewardMode
import com.example.domain.SignalOutcome
import com.example.domain.Timeframe
import com.example.domain.TradeSignal
import com.example.engine.MlSignalEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

private const val TAG = "ApexViewModel"

enum class AppTab(val label: String) {
    SIGNALS("Signals"),
    MARKETS("Markets"),
    CHART("Chart"),
    ALERTS("Alerts")
}

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Success(val result: AiAnalysisResult) : AiUiState
    data class Error(val message: String) : AiUiState
}

data class PerformanceStats(
    val totalClosed: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val winRatePct: Int = 0,
    val cumulativePnlPct: Double = 0.0
)

data class ApexUiState(
    val activeTab: AppTab = AppTab.SIGNALS,
    val selectedCategory: AssetCategory = AssetCategory.ALL,
    val selectedInstrument: MarketInstrument = MarketCatalog.instruments.first { it.symbol == "BTC/USD" },
    val selectedTimeframe: Timeframe = Timeframe.M15,
    val mtfResult: MultiTimeframeResult? = null,
    val currentSignal: TradeSignal? = null,
    val scannerQuotes: List<MarketScannerQuote> = emptyList(),
    val feedStatus: MarketFeedStatus = MarketFeedStatus.CONNECTING,
    val liveStreamLabel: String = "SYNC",
    val tickDirection: Int = 0, // +1 up, -1 down, 0 neutral
    val tickCount: Long = 0L,
    val lastTickTimeMillis: Long? = null,
    val isMarketClosed: Boolean = false,
    val feedError: String? = null,
    val isRefreshing: Boolean = false,
    val isScanningMarkets: Boolean = false,
    val lastUpdatedMillis: Long? = null,
    val showEmaOverlay: Boolean = true,
    val showBollingerOverlay: Boolean = true,
    val aiUiState: AiUiState = AiUiState.Idle,
    val settingsSheetOpen: Boolean = false,
    val calibrationDialogOpen: Boolean = false
)

class ApexViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = TradingRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(ApexUiState())
    val uiState: StateFlow<ApexUiState> = _uiState.asStateFlow()

    val activeSignals: StateFlow<List<TradeSignal>> = repository.activeSignals
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val closedSignals: StateFlow<List<TradeSignal>> = repository.closedSignals
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val alertLogs: StateFlow<List<AlertLogItem>> = repository.alertLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<EngineSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EngineSettings())

    val brokerOffsets: StateFlow<Map<String, Double>> = repository.brokerOffsets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private var pollingJob: Job? = null
    private var activeStreamJob: Job? = null
    private var miniTickerJob: Job? = null
    private var lastLoadedSymbol: String? = null
    private var lastDbPersistMillis: Long = 0L
    private var lastPriceSeen: Double? = null
    private var lastMiniTickerPersist = mutableMapOf<String, Long>()

    init {
        refreshAll(forceScan = true)
        startCryptoMiniTickerStream()
        restartActiveChartStream()
        startPollingLoop()
    }

    private fun startCryptoMiniTickerStream() {
        miniTickerJob?.cancel()
        val cryptoAssets = MarketCatalog.instruments.filter { it.binanceSymbol != null }
        miniTickerJob = viewModelScope.launch {
            repository.streamCryptoMiniTickers(cryptoAssets)
                .catch { e -> Log.w(TAG, "MiniTicker stream error: ${e.message}") }
                .collect { tick ->
                    val offset = brokerOffsets.value[tick.symbol] ?: 0.0
                    val adjPrice = (tick.price + offset).coerceAtLeast(0.00001)
                    val adjOpen = (tick.open24h + offset).coerceAtLeast(0.00001)
                    // Update scanner quote price & sparkline tail instantly
                    _uiState.update { state ->
                        val updatedQuotes = state.scannerQuotes.map { q ->
                            if (q.instrument.symbol == tick.symbol) {
                                val pct = if (adjOpen > 0.0) {
                                    ((adjPrice - adjOpen) / adjOpen) * 100.0
                                } else q.periodChangePct
                                val nextSpark = if (q.sparkline.isNotEmpty()) {
                                    q.sparkline.dropLast(1) + adjPrice
                                } else listOf(adjPrice)
                                q.copy(
                                    price = adjPrice,
                                    periodChangePct = pct,
                                    sparkline = nextSpark,
                                    source = if (offset != 0.0) "WS • Cal." else "WS Live",
                                    isLive = true
                                )
                            } else q
                        }
                        state.copy(scannerQuotes = updatedQuotes)
                    }

                    // Throttle DB persistence per symbol to ~1.2s unless TP/SL triggers
                    val now = System.currentTimeMillis()
                    val lastWrite = lastMiniTickerPersist[tick.symbol] ?: 0L
                    val persist = (now - lastWrite) >= 1200L
                    if (persist) {
                        lastMiniTickerPersist[tick.symbol] = now
                    }
                    val tickRes = repository.applyLiveTickToSignal(
                        symbol = tick.symbol,
                        livePrice = adjPrice,
                        settings = settings.value,
                        persistPrice = persist
                    )
                    if (tickRes != null && tickRes.second && settings.value.autoRotateEnabled) {
                        // TP/SL hit! Immediately regenerate fresh rotated entry
                        val inst = MarketCatalog.bySymbol(tick.symbol)
                        if (inst.symbol == _uiState.value.selectedInstrument.symbol) {
                            refreshSelectedInstrument(forceRotate = false, silent = true)
                        } else {
                            val mtf = repository.analyzeInstrumentAllTimeframes(inst, _uiState.value.selectedTimeframe).getOrNull()
                            if (mtf != null) {
                                repository.evaluateAndSyncSignal(mtf, settings.value, forceRotate = false)
                            }
                        }
                    }
                }
        }
    }

    private fun restartActiveChartStream() {
        activeStreamJob?.cancel()
        val instrument = _uiState.value.selectedInstrument
        val tf = _uiState.value.selectedTimeframe
        lastPriceSeen = null

        if (instrument.binanceSymbol != null) {
            // Sub-second real-time WebSocket candlestick stream for Crypto
            _uiState.update { it.copy(liveStreamLabel = "WS LIVE", isMarketClosed = false) }
            activeStreamJob = viewModelScope.launch {
                repository.streamCryptoKline(instrument, tf)
                    .catch { e -> Log.w(TAG, "Kline stream error for ${instrument.symbol}: ${e.message}") }
                    .collect { update ->
                        if (update.symbol != _uiState.value.selectedInstrument.symbol ||
                            update.timeframe != _uiState.value.selectedTimeframe
                        ) return@collect
                        val offset = brokerOffsets.value[instrument.symbol] ?: 0.0
                        val c = update.candle
                        val adjCandle = if (offset != 0.0) {
                            c.copy(
                                open = (c.open + offset).coerceAtLeast(0.00001),
                                high = (c.high + offset).coerceAtLeast(0.00001),
                                low = (c.low + offset).coerceAtLeast(0.00001),
                                close = (c.close + offset).coerceAtLeast(0.00001)
                            )
                        } else c
                        val baseSrc = if (instrument.binanceSymbol == "PAXGUSDT") "Gold Proxy WS" else "Binance WS"
                        val srcLabel = if (offset != 0.0) "$baseSrc • Cal." else baseSrc
                        applyLiveCandleUpdate(
                            instrument = instrument,
                            timeframe = tf,
                            newCandle = adjCandle,
                            sourceLabel = srcLabel,
                            streamTag = if (offset != 0.0) "WS • CAL" else "WS LIVE",
                            isMarketClosed = false,
                            tickTimeMillis = update.eventTimeMillis
                        )
                    }
            }
        } else {
            // Fast 2-second live quote polling for Forex, Metals, and Energy
            _uiState.update { it.copy(liveStreamLabel = "2S POLL") }
            activeStreamJob = viewModelScope.launch {
                while (isActive) {
                    delay(2200L)
                    if (instrument.symbol != _uiState.value.selectedInstrument.symbol) break
                    val quoteRes = repository.fetchLatestLiveQuote(instrument)
                    quoteRes.onSuccess { tick ->
                        val currentMtf = _uiState.value.mtfResult ?: return@onSuccess
                        val primary = currentMtf.timeframeMap[tf] ?: return@onSuccess
                        val lastBar = primary.candles.lastOrNull() ?: return@onSuccess
                        val offset = brokerOffsets.value[instrument.symbol] ?: 0.0
                        val adjPrice = (tick.price + offset).coerceAtLeast(0.00001)
                        val updatedBar = lastBar.copy(
                            close = adjPrice,
                            high = max(lastBar.high, adjPrice),
                            low = min(lastBar.low, adjPrice)
                        )
                        val isClosed = tick.marketState == "CLOSED"
                        applyLiveCandleUpdate(
                            instrument = instrument,
                            timeframe = tf,
                            newCandle = updatedBar,
                            sourceLabel = if (offset != 0.0) "${tick.source} • Cal." else tick.source,
                            streamTag = if (isClosed) "MKT CLOSED" else if (offset != 0.0) "2S • CAL" else "2S POLL",
                            isMarketClosed = isClosed,
                            tickTimeMillis = tick.quoteTimeMillis
                        )
                    }
                }
            }
        }
    }

    private suspend fun applyLiveCandleUpdate(
        instrument: MarketInstrument,
        timeframe: Timeframe,
        newCandle: Candle,
        sourceLabel: String,
        streamTag: String,
        isMarketClosed: Boolean,
        tickTimeMillis: Long
    ) {
        val currentMtf = _uiState.value.mtfResult
        val prevPrice = lastPriceSeen ?: currentMtf?.timeframeMap?.get(timeframe)?.candles?.lastOrNull()?.close
        val dir = when {
            prevPrice == null -> 0
            newCandle.close > prevPrice -> 1
            newCandle.close < prevPrice -> -1
            else -> 0
        }
        lastPriceSeen = newCandle.close

        // Rebuild primary timeframe candle list & recalculate live indicators immediately
        val updatedMtf = if (currentMtf != null && currentMtf.instrument.symbol == instrument.symbol) {
            val primary = currentMtf.timeframeMap[timeframe]
            if (primary != null && primary.candles.size >= 15) {
                val lastExisting = primary.candles.last()
                val nextCandles = when {
                    newCandle.timestamp > lastExisting.timestamp ->
                        (primary.candles + newCandle).takeLast(160)
                    else ->
                        primary.candles.dropLast(1) + newCandle.copy(
                            high = max(lastExisting.high, newCandle.high),
                            low = min(lastExisting.low, newCandle.low)
                        )
                }
                val newAnalysis = MlSignalEngine.analyzeTimeframe(
                    timeframe = timeframe,
                    candles = nextCandles,
                    source = sourceLabel
                )
                val updatedMap = currentMtf.timeframeMap.toMutableMap()
                updatedMap[timeframe] = newAnalysis
                MlSignalEngine.aggregateMultiTimeframe(instrument, timeframe, updatedMap)
            } else currentMtf
        } else currentMtf

        val now = System.currentTimeMillis()
        val shouldPersist = (now - lastDbPersistMillis) >= 1000L
        if (shouldPersist) {
            lastDbPersistMillis = now
        }

        // Real-time TP/SL check against incoming tick
        val tickOutcome = repository.applyLiveTickToSignal(
            symbol = instrument.symbol,
            livePrice = newCandle.close,
            settings = settings.value,
            persistPrice = shouldPersist
        )

        val liveSignal = tickOutcome?.first ?: _uiState.value.currentSignal?.takeIf {
            it.symbol == instrument.symbol
        }?.let { sig ->
            val pnl = MlSignalEngine.computeLivePnlPct(sig, newCandle.close)
            sig.copy(livePrice = newCandle.close, pnlPercent = pnl)
        }

        _uiState.update { state ->
            state.copy(
                mtfResult = updatedMtf ?: state.mtfResult,
                currentSignal = liveSignal ?: state.currentSignal,
                feedStatus = if (isMarketClosed) MarketFeedStatus.DELAYED else MarketFeedStatus.LIVE,
                liveStreamLabel = streamTag,
                isMarketClosed = isMarketClosed,
                tickDirection = if (dir != 0) dir else state.tickDirection,
                tickCount = state.tickCount + 1L,
                lastTickTimeMillis = tickTimeMillis,
                lastUpdatedMillis = now,
                feedError = null
            )
        }

        // Auto-rotate instantly when TP or SL hits during live stream!
        if (tickOutcome != null && tickOutcome.second && settings.value.autoRotateEnabled) {
            refreshSelectedInstrument(forceRotate = false, silent = true)
        }
    }

    private fun startPollingLoop() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            while (isActive) {
                val intervalMs = (settings.value.refreshIntervalSeconds.coerceIn(10, 120)) * 1000L
                delay(intervalMs)
                // Full multi-timeframe resync & non-selected market scanner update
                refreshSelectedInstrument(forceRotate = false, silent = true)
                scanCatalogMarkets(silent = true)
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectCategory(category: AssetCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun openSettingsSheet(open: Boolean) {
        _uiState.update { it.copy(settingsSheetOpen = open) }
    }

    fun toggleEmaOverlay() {
        _uiState.update { it.copy(showEmaOverlay = !it.showEmaOverlay) }
    }

    fun toggleBollingerOverlay() {
        _uiState.update { it.copy(showBollingerOverlay = !it.showBollingerOverlay) }
    }

    fun selectInstrument(instrument: MarketInstrument, openChart: Boolean = true) {
        val symbolChanged = lastLoadedSymbol != instrument.symbol
        lastLoadedSymbol = instrument.symbol
        _uiState.update {
            it.copy(
                selectedInstrument = instrument,
                activeTab = if (openChart) AppTab.CHART else it.activeTab,
                aiUiState = if (symbolChanged) AiUiState.Idle else it.aiUiState,
                tickDirection = 0,
                feedError = null
            )
        }
        refreshSelectedInstrument(forceRotate = false, silent = false)
        restartActiveChartStream()
    }

    fun selectSymbolFromIntent(symbol: String?) {
        if (symbol.isNullOrBlank()) return
        val instrument = MarketCatalog.instruments.firstOrNull { it.symbol == symbol } ?: return
        selectInstrument(instrument, openChart = true)
    }

    fun selectTimeframe(timeframe: Timeframe) {
        _uiState.update { it.copy(selectedTimeframe = timeframe) }
        viewModelScope.launch {
            repository.saveSettings(settings.value.copy(selectedTimeframe = timeframe))
        }
        refreshSelectedInstrument(forceRotate = false, silent = false)
        restartActiveChartStream()
    }

    fun refreshAll(forceScan: Boolean = true) {
        refreshSelectedInstrument(forceRotate = false, silent = false)
        if (forceScan) {
            scanCatalogMarkets(silent = false)
        }
    }

    fun forceRotateCurrentSignal() {
        refreshSelectedInstrument(forceRotate = true, silent = false)
    }

    fun refreshSelectedInstrument(forceRotate: Boolean = false, silent: Boolean = false) {
        val instrument = _uiState.value.selectedInstrument
        val tf = _uiState.value.selectedTimeframe
        viewModelScope.launch {
            if (!silent) {
                _uiState.update {
                    it.copy(
                        isRefreshing = true,
                        feedStatus = if (it.mtfResult == null) MarketFeedStatus.CONNECTING else it.feedStatus,
                        feedError = null
                    )
                }
            }
            val result = repository.analyzeInstrumentAllTimeframes(instrument, tf)
            result.onSuccess { mtf ->
                val signal = repository.evaluateAndSyncSignal(
                    mtf = mtf,
                    settings = settings.value,
                    forceRotate = forceRotate
                )
                val isCached = mtf.feedSource.contains("Cached", ignoreCase = true)
                _uiState.update {
                    it.copy(
                        mtfResult = mtf,
                        currentSignal = signal,
                        feedStatus = if (isCached) MarketFeedStatus.DELAYED else MarketFeedStatus.LIVE,
                        feedError = null,
                        isRefreshing = false,
                        lastUpdatedMillis = mtf.fetchedAtMillis
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        feedStatus = if (it.mtfResult != null) MarketFeedStatus.DELAYED else MarketFeedStatus.ERROR,
                        feedError = error.localizedMessage ?: "Failed to load market data.",
                        isRefreshing = false
                    )
                }
            }
        }
    }

    fun scanCatalogMarkets(silent: Boolean = false) {
        val tf = _uiState.value.selectedTimeframe
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isScanningMarkets = true) }
            }
            val quotes = repository.refreshQuickPricesForCatalog(
                instruments = MarketCatalog.instruments,
                timeframe = tf,
                settings = settings.value
            )
            _uiState.update { state ->
                val merged = if (quotes.isNotEmpty()) quotes else state.scannerQuotes
                state.copy(
                    scannerQuotes = merged,
                    isScanningMarkets = false,
                    feedStatus = if (quotes.any { q -> q.isLive }) MarketFeedStatus.LIVE else state.feedStatus
                )
            }
        }
    }

    fun runAiAnalysis() {
        val mtf = _uiState.value.mtfResult ?: return
        val signal = _uiState.value.currentSignal ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(aiUiState = AiUiState.Loading) }
            val result = repository.requestAiAnalysis(mtf, signal)
            result.onSuccess { analysis ->
                _uiState.update {
                    it.copy(
                        aiUiState = AiUiState.Success(analysis),
                        currentSignal = it.currentSignal?.copy(
                            aiVerdict = analysis.verdict,
                            aiThesis = analysis.keyThesis
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        aiUiState = AiUiState.Error(
                            err.localizedMessage ?: "Unable to complete AI analysis right now."
                        )
                    )
                }
            }
        }
    }

    fun updatePushAlerts(enabled: Boolean) {
        viewModelScope.launch {
            repository.saveSettings(settings.value.copy(pushAlertsEnabled = enabled))
        }
    }

    fun updateAutoRotate(enabled: Boolean) {
        viewModelScope.launch {
            repository.saveSettings(settings.value.copy(autoRotateEnabled = enabled))
        }
    }

    fun updateRiskRewardMode(mode: RiskRewardMode) {
        viewModelScope.launch {
            repository.saveSettings(settings.value.copy(riskRewardMode = mode))
        }
    }

    fun updateRefreshInterval(seconds: Int) {
        viewModelScope.launch {
            repository.saveSettings(settings.value.copy(refreshIntervalSeconds = seconds))
            startPollingLoop()
        }
    }

    fun openCalibrationDialog(open: Boolean) {
        _uiState.update { it.copy(calibrationDialogOpen = open) }
    }

    fun calibrateSelectedToExnessPrice(targetExnessPrice: Double) {
        val inst = _uiState.value.selectedInstrument
        val tf = _uiState.value.selectedTimeframe
        val currentPrice = _uiState.value.mtfResult?.timeframeMap?.get(tf)?.candles?.lastOrNull()?.close ?: return
        val existingOffset = brokerOffsets.value[inst.symbol] ?: 0.0
        val rawFeedPrice = currentPrice - existingOffset
        val newOffset = targetExnessPrice - rawFeedPrice
        viewModelScope.launch {
            repository.setBrokerOffset(inst.symbol, newOffset)
            _uiState.update { it.copy(calibrationDialogOpen = false) }
            // Re-run analysis & rotate active entry onto exact calibrated Exness price levels
            refreshSelectedInstrument(forceRotate = true, silent = false)
            scanCatalogMarkets(silent = true)
        }
    }

    fun resetSelectedBrokerOffset() {
        val inst = _uiState.value.selectedInstrument
        viewModelScope.launch {
            repository.clearBrokerOffset(inst.symbol)
            _uiState.update { it.copy(calibrationDialogOpen = false) }
            refreshSelectedInstrument(forceRotate = true, silent = false)
            scanCatalogMarkets(silent = true)
        }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    fun clearAlerts() {
        viewModelScope.launch { repository.clearAlerts() }
    }

    companion object {
        fun computeStats(closed: List<TradeSignal>): PerformanceStats {
            if (closed.isEmpty()) return PerformanceStats()
            val wins = closed.count { it.outcome != SignalOutcome.SL_HIT }
            val losses = closed.size - wins
            val winRate = ((wins.toDouble() / closed.size) * 100.0).toInt()
            val totalPnl = closed.sumOf { it.pnlPercent }
            return PerformanceStats(
                totalClosed = closed.size,
                wins = wins,
                losses = losses,
                winRatePct = winRate,
                cumulativePnlPct = totalPnl
            )
        }
    }
}
