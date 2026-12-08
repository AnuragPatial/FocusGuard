package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FocusGuardDao {

    // --- App Rules ---
    @Query("SELECT * FROM app_rules WHERE isInstalled = 1 ORDER BY appName COLLATE NOCASE ASC")
    fun observeInstalledAppRules(): Flow<List<AppRuleEntity>>

    @Query("SELECT * FROM app_rules ORDER BY appName COLLATE NOCASE ASC")
    suspend fun getAllAppRules(): List<AppRuleEntity>

    @Query("SELECT * FROM app_rules WHERE packageName = :packageName LIMIT 1")
    suspend fun getAppRule(packageName: String): AppRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppRule(rule: AppRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppRules(rules: List<AppRuleEntity>)

    @Query("UPDATE app_rules SET isInstalled = 0, updatedAtMillis = :updatedAt WHERE packageName = :packageName")
    suspend fun markAppUninstalled(packageName: String, updatedAt: Long)

    @Query("UPDATE app_rules SET dailyLimitMinutes = :defaultLimit, updatedAtMillis = :updatedAt WHERE hasCustomLimit = 0 AND isEssential = 0")
    suspend fun updateNonCustomDefaultLimits(defaultLimit: Int, updatedAt: Long)

    @Query(
        """
        UPDATE app_rules
        SET dailyLimitMinutes = pendingDailyLimitMinutes,
            pendingDailyLimitMinutes = NULL,
            pendingEffectiveDate = NULL,
            updatedAtMillis = :updatedAt
        WHERE pendingDailyLimitMinutes IS NOT NULL
          AND pendingEffectiveDate IS NOT NULL
          AND pendingEffectiveDate <= :todayDateKey
        """
    )
    suspend fun applyDuePendingAppLimits(todayDateKey: String, updatedAt: Long)

    // --- Daily App Usage ---
    @Query("SELECT * FROM daily_app_usage WHERE dateKey = :dateKey ORDER BY usageMillis DESC")
    fun observeDailyUsage(dateKey: String): Flow<List<DailyAppUsageEntity>>

    @Query("SELECT * FROM daily_app_usage WHERE dateKey IN (:dateKeys)")
    fun observeUsageForDates(dateKeys: List<String>): Flow<List<DailyAppUsageEntity>>

    @Query("SELECT * FROM daily_app_usage WHERE dateKey = :dateKey")
    suspend fun getDailyUsageList(dateKey: String): List<DailyAppUsageEntity>

    @Query("SELECT * FROM daily_app_usage WHERE dateKey = :dateKey AND packageName = :packageName LIMIT 1")
    suspend fun getDailyAppUsage(dateKey: String, packageName: String): DailyAppUsageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyAppUsage(usage: DailyAppUsageEntity)

    @Query("UPDATE daily_app_usage SET continuousSessionMillis = 0 WHERE dateKey = :dateKey AND packageName != :activePackage")
    suspend fun resetOtherContinuousSessions(dateKey: String, activePackage: String)

    // --- Short-Form Daily State ---
    @Query("SELECT * FROM short_form_daily WHERE dateKey = :dateKey LIMIT 1")
    fun observeShortFormDaily(dateKey: String): Flow<ShortFormDailyEntity?>

    @Query("SELECT * FROM short_form_daily WHERE dateKey IN (:dateKeys) ORDER BY dateKey ASC")
    fun observeShortFormForDates(dateKeys: List<String>): Flow<List<ShortFormDailyEntity>>

    @Query("SELECT * FROM short_form_daily WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getShortFormDaily(dateKey: String): ShortFormDailyEntity?

    @Query("SELECT * FROM short_form_daily ORDER BY dateKey DESC LIMIT 1")
    suspend fun getLatestShortFormDaily(): ShortFormDailyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShortFormDaily(entity: ShortFormDailyEntity)

    // --- Session Events (Analytics) ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSessionEvent(event: SessionEventEntity)

    @Query("SELECT * FROM session_events WHERE dateKey IN (:dateKeys) ORDER BY timestampWallMillis DESC")
    fun observeSessionEventsForDates(dateKeys: List<String>): Flow<List<SessionEventEntity>>

    @Query("SELECT * FROM session_events WHERE dateKey = :dateKey ORDER BY timestampWallMillis DESC")
    suspend fun getSessionEvents(dateKey: String): List<SessionEventEntity>
}
