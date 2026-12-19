package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CandlestickChart
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.alerts.SignalNotificationManager
import com.example.domain.MarketCatalog
import com.example.ui.ApexViewModel
import com.example.ui.AppTab
import com.example.ui.components.FeedStatusBadge
import com.example.ui.screens.AlertsScreen
import com.example.ui.screens.ChartScreen
import com.example.ui.screens.MarketsScreen
import com.example.ui.screens.SettingsBottomSheet
import com.example.ui.screens.SignalsScreen
import com.example.ui.theme.ApexSignalsTheme
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

class MainActivity : ComponentActivity() {
    private var pendingSymbol by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI/ViewModels
        configureAppCheck(this, intent)
        // Fallback: if APK was built without google-services.json, restore user-imported config
        com.example.ai.FirebaseConfigImporter.tryInitializeFromSavedJson(this, intent)

        // Ensure notification channel exists on launch
        SignalNotificationManager.ensureChannel(this)
        pendingSymbol = intent?.getStringExtra(SignalNotificationManager.EXTRA_SYMBOL)

        enableEdgeToEdge()

        setContent {
            ApexSignalsTheme {
                ApexSignalsApp(
                    deepLinkSymbol = pendingSymbol,
                    launchIntent = intent,
                    onConsumeDeepLink = { pendingSymbol = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingSymbol = intent.getStringExtra(SignalNotificationManager.EXTRA_SYMBOL)
    }
}

@Composable
fun ApexSignalsApp(
    deepLinkSymbol: String?,
    launchIntent: Intent?,
    onConsumeDeepLink: () -> Unit,
    viewModel: ApexViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activeSignals by viewModel.activeSignals.collectAsStateWithLifecycle()
    val closedSignals by viewModel.closedSignals.collectAsStateWithLifecycle()
    val alertLogs by viewModel.alertLogs.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val brokerOffsets by viewModel.brokerOffsets.collectAsStateWithLifecycle()

    val stats = remember(closedSignals) { ApexViewModel.computeStats(closedSignals) }

    var hasNotifPermission by remember {
        mutableStateOf(SignalNotificationManager.hasNotificationPermission(context))
    }
    var firebaseStatus by remember {
        mutableStateOf(com.example.ai.FirebaseConfigImporter.getStatus(context))
    }
    var firebaseDialogOpen by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        if (granted) {
            viewModel.updatePushAlerts(true)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !SignalNotificationManager.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(deepLinkSymbol) {
        if (!deepLinkSymbol.isNullOrBlank()) {
            viewModel.selectSymbolFromIntent(deepLinkSymbol)
            onConsumeDeepLink()
        }
    }

    // Back navigation returns secondary tabs to Home (Signals)
    BackHandler(enabled = uiState.activeTab != AppTab.SIGNALS) {
        viewModel.selectTab(AppTab.SIGNALS)
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ApexTopBar(
                feedStatus = uiState.feedStatus,
                streamLabel = uiState.liveStreamLabel,
                isRefreshing = uiState.isRefreshing || uiState.isScanningMarkets,
                onRefresh = { viewModel.refreshAll(forceScan = true) },
                onOpenSettings = { viewModel.openSettingsSheet(true) }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = ObsidianVoid,
                tonalElevation = 0.dp,
                modifier = Modifier.border(width = 1.dp, color = ObsidianBorder.copy(alpha = 0.6f))
            ) {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = EmeraldBull,
                    selectedTextColor = EmeraldBull,
                    indicatorColor = EmeraldBull.copy(alpha = 0.14f),
                    unselectedIconColor = TextSecondary,
                    unselectedTextColor = TextSecondary
                )
                NavigationBarItem(
                    selected = uiState.activeTab == AppTab.SIGNALS,
                    onClick = { viewModel.selectTab(AppTab.SIGNALS) },
                    icon = {
                        Icon(
                            if (uiState.activeTab == AppTab.SIGNALS) Icons.Rounded.TrendingUp else Icons.Outlined.ShowChart,
                            contentDescription = "Signals"
                        )
                    },
                    label = { Text("Signals") },
                    colors = navColors,
                    modifier = Modifier.testTag("nav_tab_signals")
                )
                NavigationBarItem(
                    selected = uiState.activeTab == AppTab.MARKETS,
                    onClick = { viewModel.selectTab(AppTab.MARKETS) },
                    icon = {
                        Icon(
                            if (uiState.activeTab == AppTab.MARKETS) Icons.Rounded.ShowChart else Icons.Outlined.ShowChart,
                            contentDescription = "Markets"
                        )
                    },
                    label = { Text("Markets") },
                    colors = navColors,
                    modifier = Modifier.testTag("nav_tab_markets")
                )
                NavigationBarItem(
                    selected = uiState.activeTab == AppTab.CHART,
                    onClick = { viewModel.selectTab(AppTab.CHART) },
                    icon = {
                        Icon(
                            if (uiState.activeTab == AppTab.CHART) Icons.Rounded.CandlestickChart else Icons.Outlined.CandlestickChart,
                            contentDescription = "Chart"
                        )
                    },
                    label = { Text("Chart") },
                    colors = navColors,
                    modifier = Modifier.testTag("nav_tab_chart")
                )
                NavigationBarItem(
                    selected = uiState.activeTab == AppTab.ALERTS,
                    onClick = { viewModel.selectTab(AppTab.ALERTS) },
                    icon = {
                        Icon(
                            if (uiState.activeTab == AppTab.ALERTS) Icons.Rounded.Notifications else Icons.Outlined.Notifications,
                            contentDescription = "Alerts"
                        )
                    },
                    label = { Text("Alerts") },
                    colors = navColors,
                    modifier = Modifier.testTag("nav_tab_alerts")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (uiState.activeTab) {
                AppTab.SIGNALS -> SignalsScreen(
                    uiState = uiState,
                    activeSignals = activeSignals,
                    stats = stats,
                    settings = settings,
                    onOpenChart = { sym ->
                        viewModel.selectInstrument(MarketCatalog.bySymbol(sym), openChart = true)
                    },
                    onRotateSignal = { viewModel.forceRotateCurrentSignal() },
                    onRetry = { viewModel.refreshAll(forceScan = true) },
                    onBrowseMarkets = { viewModel.selectTab(AppTab.MARKETS) }
                )

                AppTab.MARKETS -> MarketsScreen(
                    uiState = uiState,
                    onSelectCategory = { viewModel.selectCategory(it) },
                    onSelectInstrument = { inst ->
                        viewModel.selectInstrument(inst, openChart = true)
                    }
                )

                AppTab.CHART -> ChartScreen(
                    uiState = uiState,
                    currentBrokerOffset = brokerOffsets[uiState.selectedInstrument.symbol] ?: 0.0,
                    isFirebaseConfigured = firebaseStatus.isInitialized,
                    onOpenFirebaseConfig = { firebaseDialogOpen = true },
                    onOpenCalibration = { viewModel.openCalibrationDialog(true) },
                    onSelectTimeframe = { viewModel.selectTimeframe(it) },
                    onToggleEma = { viewModel.toggleEmaOverlay() },
                    onToggleBollinger = { viewModel.toggleBollingerOverlay() },
                    onRotateSignal = { viewModel.forceRotateCurrentSignal() },
                    onRunAiAnalysis = { viewModel.runAiAnalysis() },
                    onRefresh = { viewModel.refreshSelectedInstrument(forceRotate = false, silent = false) }
                )

                AppTab.ALERTS -> AlertsScreen(
                    alerts = alertLogs,
                    closedSignals = closedSignals,
                    onOpenSymbol = { sym ->
                        viewModel.selectInstrument(MarketCatalog.bySymbol(sym), openChart = true)
                    },
                    onClearAlerts = { viewModel.clearAlerts() },
                    onClearHistory = { viewModel.clearHistory() }
                )
            }
        }
    }

    if (uiState.settingsSheetOpen) {
        SettingsBottomSheet(
            settings = settings,
            hasNotificationPermission = hasNotifPermission,
            firebaseConfigStatus = firebaseStatus,
            onOpenFirebaseConfig = { firebaseDialogOpen = true },
            onRequestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onTogglePushAlerts = { viewModel.updatePushAlerts(it) },
            onToggleAutoRotate = { viewModel.updateAutoRotate(it) },
            onSelectRiskReward = { viewModel.updateRiskRewardMode(it) },
            onSelectRefreshInterval = { viewModel.updateRefreshInterval(it) },
            onDismiss = { viewModel.openSettingsSheet(false) }
        )
    }

    if (firebaseDialogOpen) {
        com.example.ui.screens.FirebaseJsonDialog(
            currentStatus = firebaseStatus,
            launchIntent = launchIntent,
            onStatusChanged = { updated -> firebaseStatus = updated },
            onDismiss = { firebaseDialogOpen = false }
        )
    }

    if (uiState.calibrationDialogOpen) {
        val inst = uiState.selectedInstrument
        val currentPrice = uiState.mtfResult?.timeframeMap?.get(uiState.selectedTimeframe)?.candles?.lastOrNull()?.close
        val existingOffset = brokerOffsets[inst.symbol] ?: 0.0
        ExnessCalibrationDialog(
            symbol = inst.symbol,
            exnessSymbol = inst.exnessSymbol.ifBlank { inst.symbol },
            currentPriceText = currentPrice?.let { com.example.domain.formatPrice(it, inst.decimals) } ?: "",
            existingOffset = existingOffset,
            decimals = inst.decimals,
            onApply = { target -> viewModel.calibrateSelectedToExnessPrice(target) },
            onReset = { viewModel.resetSelectedBrokerOffset() },
            onDismiss = { viewModel.openCalibrationDialog(false) }
        )
    }
}

@Composable
private fun ExnessCalibrationDialog(
    symbol: String,
    exnessSymbol: String,
    currentPriceText: String,
    existingOffset: Double,
    decimals: Int,
    onApply: (Double) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var inputText by remember(symbol) { mutableStateOf(currentPriceText) }
    val parsed = inputText.toDoubleOrNull()
    val valid = parsed != null && parsed > 0.0

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = "Match Exness Price ($exnessSymbol)",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Exness live API requires a private trading account key. Enter the exact current price shown in your Exness app for $exnessSymbol — Apex Signals will apply the live spread/basis offset across candles, Entry, SL, and TP.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                androidx.compose.material3.OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("Current Exness price") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("exness_price_input")
                )
                if (existingOffset != 0.0) {
                    val sign = if (existingOffset >= 0) "+" else ""
                    Text(
                        text = "Active offset: $sign${com.example.domain.formatPrice(existingOffset, decimals)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldBull
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(
                onClick = { parsed?.let(onApply) },
                enabled = valid,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = EmeraldBull,
                    contentColor = ObsidianVoid
                ),
                modifier = Modifier.testTag("apply_exness_offset_button")
            ) {
                Text("Apply Offset")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (existingOffset != 0.0) {
                    androidx.compose.material3.TextButton(
                        onClick = onReset,
                        modifier = Modifier.testTag("reset_exness_offset_button")
                    ) {
                        Text("Reset", color = CyanAccent)
                    }
                }
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        }
    )
}

@Composable
private fun ApexTopBar(
    feedStatus: com.example.domain.MarketFeedStatus,
    streamLabel: String,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ObsidianVoid)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(EmeraldBull.copy(alpha = 0.14f))
                    .border(1.dp, EmeraldBull.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.AutoMode,
                    contentDescription = "Apex Signals emblem",
                    tint = EmeraldBull,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column {
                Text(
                    text = "Apex Signals",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary
                )
                FeedStatusBadge(feedStatus, labelOverride = streamLabel)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testTag("topbar_refresh_button")
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        color = CyanAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "Refresh live market data",
                        tint = TextSecondary
                    )
                }
            }
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("topbar_settings_button")
            ) {
                Icon(
                    Icons.Outlined.Tune,
                    contentDescription = "Open signal engine settings",
                    tint = TextSecondary
                )
            }
        }
    }
}
