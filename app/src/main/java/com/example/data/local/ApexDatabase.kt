package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import com.example.domain.AlertLogItem
import com.example.domain.AssetCategory
import com.example.domain.EngineSettings
import com.example.domain.RiskRewardMode
import com.example.domain.SignalDirection
import com.example.domain.SignalOutcome
import com.example.domain.Timeframe
import com.example.domain.TradeSignal
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "signals")
data class SignalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val symbol: String,
    val displayName: String,
    val category: String,
    val timeframe: String,
    val direction: String,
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
    val outcome: String,
    val pnlPercent: Double,
    val tp1Notified: Boolean,
    val isAutoRotated: Boolean,
    val rotationCount: Int,
    val createdAtMillis: Long,
    val closedAtMillis: Long? = null,
    val aiVerdict: String? = null,
    val aiThesis: String? = null
) {
    fun toDomain(): TradeSignal = TradeSignal(
        id = id,
        symbol = symbol,
        displayName = displayName,
        category = runCatching { AssetCategory.valueOf(category) }.getOrDefault(AssetCategory.FOREX),
        timeframe = runCatching { Timeframe.valueOf(timeframe) }.getOrDefault(Timeframe.M15),
        direction = runCatching { SignalDirection.valueOf(direction) }.getOrDefault(SignalDirection.BUY),
        entryPrice = entryPrice,
        stopLoss = stopLoss,
        takeProfit1 = takeProfit1,
        takeProfit2 = takeProfit2,
        takeProfit3 = takeProfit3,
        livePrice = livePrice,
        exitPrice = exitPrice,
        confidencePct = confidencePct,
        mlProbBuy = mlProbBuy,
        riskReward = riskReward,
        rsiAtEntry = rsiAtEntry,
        macdHistAtEntry = macdHistAtEntry,
        adxAtEntry = adxAtEntry,
        atrAtEntry = atrAtEntry,
        confluenceSummary = confluenceSummary,
        outcome = runCatching { SignalOutcome.valueOf(outcome) }.getOrDefault(SignalOutcome.ACTIVE),
        pnlPercent = pnlPercent,
        tp1Notified = tp1Notified,
        isAutoRotated = isAutoRotated,
        rotationCount = rotationCount,
        createdAtMillis = createdAtMillis,
        closedAtMillis = closedAtMillis,
        aiVerdict = aiVerdict,
        aiThesis = aiThesis
    )
}

fun TradeSignal.toEntity(): SignalEntity = SignalEntity(
    id = id,
    symbol = symbol,
    displayName = displayName,
    category = category.name,
    timeframe = timeframe.name,
    direction = direction.name,
    entryPrice = entryPrice,
    stopLoss = stopLoss,
    takeProfit1 = takeProfit1,
    takeProfit2 = takeProfit2,
    takeProfit3 = takeProfit3,
    livePrice = livePrice,
    exitPrice = exitPrice,
    confidencePct = confidencePct,
    mlProbBuy = mlProbBuy,
    riskReward = riskReward,
    rsiAtEntry = rsiAtEntry,
    macdHistAtEntry = macdHistAtEntry,
    adxAtEntry = adxAtEntry,
    atrAtEntry = atrAtEntry,
    confluenceSummary = confluenceSummary,
    outcome = outcome.name,
    pnlPercent = pnlPercent,
    tp1Notified = tp1Notified,
    isAutoRotated = isAutoRotated,
    rotationCount = rotationCount,
    createdAtMillis = createdAtMillis,
    closedAtMillis = closedAtMillis,
    aiVerdict = aiVerdict,
    aiThesis = aiThesis
)

@Entity(tableName = "alert_logs")
data class AlertLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val symbol: String,
    val timeframe: String,
    val type: String,
    val title: String,
    val message: String,
    val price: Double,
    val timestamp: Long
) {
    fun toDomain(): AlertLogItem = AlertLogItem(
        id = id,
        symbol = symbol,
        timeframe = timeframe,
        type = type,
        title = title,
        message = message,
        price = price,
        timestamp = timestamp
    )
}

@Entity(tableName = "engine_settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 1,
    val pushAlertsEnabled: Boolean = true,
    val autoRotateEnabled: Boolean = true,
    val minConfidencePct: Int = 55,
    val refreshIntervalSeconds: Int = 20,
    val riskRewardMode: String = RiskRewardMode.BALANCED.name,
    val selectedTimeframe: String = Timeframe.M15.name
) {
    fun toDomain(): EngineSettings = EngineSettings(
        pushAlertsEnabled = pushAlertsEnabled,
        autoRotateEnabled = autoRotateEnabled,
        minConfidencePct = minConfidencePct,
        refreshIntervalSeconds = refreshIntervalSeconds,
        riskRewardMode = runCatching { RiskRewardMode.valueOf(riskRewardMode) }
            .getOrDefault(RiskRewardMode.BALANCED),
        selectedTimeframe = runCatching { Timeframe.valueOf(selectedTimeframe) }
            .getOrDefault(Timeframe.M15)
    )
}

fun EngineSettings.toEntity(): SettingsEntity = SettingsEntity(
    id = 1,
    pushAlertsEnabled = pushAlertsEnabled,
    autoRotateEnabled = autoRotateEnabled,
    minConfidencePct = minConfidencePct,
    refreshIntervalSeconds = refreshIntervalSeconds,
    riskRewardMode = riskRewardMode.name,
    selectedTimeframe = selectedTimeframe.name
)

@Entity(tableName = "broker_offsets")
data class BrokerOffsetEntity(
    @PrimaryKey val symbol: String,
    val offset: Double,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface ApexDao {
    @Query("SELECT * FROM signals WHERE outcome = 'ACTIVE' ORDER BY createdAtMillis DESC")
    fun observeActiveSignals(): Flow<List<SignalEntity>>

    @Query("SELECT * FROM signals WHERE outcome != 'ACTIVE' ORDER BY closedAtMillis DESC LIMIT 150")
    fun observeClosedSignals(): Flow<List<SignalEntity>>

    @Query("SELECT * FROM signals WHERE symbol = :symbol AND outcome = 'ACTIVE' LIMIT 1")
    suspend fun getActiveSignalForSymbol(symbol: String): SignalEntity?

    @Query("SELECT * FROM signals WHERE outcome = 'ACTIVE'")
    suspend fun getAllActiveSignalsOnce(): List<SignalEntity>

    @Query("SELECT * FROM signals WHERE outcome != 'ACTIVE' ORDER BY closedAtMillis DESC LIMIT 60")
    suspend fun getRecentClosedSignalsOnce(): List<SignalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSignal(entity: SignalEntity): Long

    @Update
    suspend fun updateSignal(entity: SignalEntity)

    @Query("DELETE FROM signals WHERE outcome != 'ACTIVE'")
    suspend fun clearHistory()

    @Query("SELECT * FROM alert_logs ORDER BY timestamp DESC LIMIT 120")
    fun observeAlerts(): Flow<List<AlertLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlert(entity: AlertLogEntity): Long

    @Query("DELETE FROM alert_logs")
    suspend fun clearAlerts()

    @Query("SELECT * FROM engine_settings WHERE id = 1")
    fun observeSettings(): Flow<SettingsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(entity: SettingsEntity)

    @Query("SELECT * FROM broker_offsets")
    fun observeBrokerOffsets(): Flow<List<BrokerOffsetEntity>>

    @Query("SELECT offset FROM broker_offsets WHERE symbol = :symbol LIMIT 1")
    suspend fun getBrokerOffsetOnce(symbol: String): Double?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBrokerOffset(entity: BrokerOffsetEntity)

    @Query("DELETE FROM broker_offsets WHERE symbol = :symbol")
    suspend fun deleteBrokerOffset(symbol: String)
}

@Database(
    entities = [SignalEntity::class, AlertLogEntity::class, SettingsEntity::class, BrokerOffsetEntity::class],
    version = 2,
    exportSchema = false
)
abstract class ApexDatabase : RoomDatabase() {
    abstract fun dao(): ApexDao

    companion object {
        @Volatile
        private var instance: ApexDatabase? = null

        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `broker_offsets` (`symbol` TEXT NOT NULL, `offset` REAL NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`symbol`))"
                )
            }
        }

        fun getInstance(context: Context): ApexDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ApexDatabase::class.java,
                    "apex_signals.db"
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            }
        }
    }
}
