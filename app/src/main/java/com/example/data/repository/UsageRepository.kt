package com.example.data.repository

import com.example.core.time.ClockProvider
import com.example.data.local.AppRuleEntity
import com.example.data.local.DailyAppUsageEntity
import com.example.data.local.FocusGuardDao
import com.example.data.local.SessionEventEntity
import com.example.data.local.ShortFormDailyEntity
import com.example.data.preferences.FocusGuardSettings
import com.example.data.preferences.SettingsStore
import com.example.data.preferences.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class LimitUpdateResult(
    val appliedImmediately: Boolean,
    val effectiveDateKey: String? = null
)

class UsageRepository(
    private val dao: FocusGuardDao,
    private val settingsStore: SettingsStore,
    private val clock: ClockProvider
) {
    val settingsFlow: Flow<FocusGuardSettings> = settingsStore.settingsFlow
    val installedAppRulesFlow: Flow<List<AppRuleEntity>> = dao.observeInstalledAppRules()

    suspend fun getSettings(): FocusGuardSettings = settingsStore.getSettings()

    fun observeTodayUsage(dateKey: String = clock.localDateKey()): Flow<List<DailyAppUsageEntity>> =
        dao.observeDailyUsage(dateKey)

    fun observeUsageForDates(dateKeys: List<String>): Flow<List<DailyAppUsageEntity>> =
        dao.observeUsageForDates(dateKeys)

    fun observeShortFormToday(dateKey: String = clock.localDateKey()): Flow<ShortFormDailyEntity> =
        dao.observeShortFormDaily(dateKey).map { it ?: ShortFormDailyEntity(dateKey = dateKey) }

    fun observeShortFormForDates(dateKeys: List<String>): Flow<List<ShortFormDailyEntity>> =
        dao.observeShortFormForDates(dateKeys)

    fun observeSessionEventsForDates(dateKeys: List<String>): Flow<List<SessionEventEntity>> =
        dao.observeSessionEventsForDates(dateKeys)

    suspend fun getAppRule(packageName: String): AppRuleEntity? = dao.getAppRule(packageName)

    suspend fun getAllAppRules(): List<AppRuleEntity> = dao.getAllAppRules()

    suspend fun upsertAppRule(rule: AppRuleEntity) = dao.upsertAppRule(rule)

    suspend fun upsertAppRules(rules: List<AppRuleEntity>) = dao.upsertAppRules(rules)

    suspend fun markAppUninstalled(packageName: String) {
        dao.markAppUninstalled(packageName, clock.currentTimeMillis())
    }

    suspend fun getOrCreateDailyUsage(
        packageName: String,
        dateKey: String = clock.localDateKey()
    ): DailyAppUsageEntity {
        return dao.getDailyAppUsage(dateKey, packageName)
            ?: DailyAppUsageEntity(
                dateKey = dateKey,
                packageName = packageName,
                lastUpdatedWallMillis = clock.currentTimeMillis()
            ).also { dao.upsertDailyAppUsage(it) }
    }

    suspend fun saveDailyUsage(usage: DailyAppUsageEntity) {
        dao.upsertDailyAppUsage(usage.copy(lastUpdatedWallMillis = clock.currentTimeMillis()))
    }

    suspend fun getDailyUsageList(dateKey: String = clock.localDateKey()): List<DailyAppUsageEntity> =
        dao.getDailyUsageList(dateKey)

    suspend fun resetOtherContinuousSessions(activePackage: String, dateKey: String = clock.localDateKey()) {
        dao.resetOtherContinuousSessions(dateKey, activePackage)
    }

    /**
     * Reconciles Android UsageStatsManager total for today without double-counting foreground deltas.
     */
    suspend fun reconcileSystemUsage(
        packageName: String,
        systemTotalMillis: Long,
        dateKey: String = clock.localDateKey()
    ): DailyAppUsageEntity {
        val current = getOrCreateDailyUsage(packageName, dateKey)
        val highWaterMark = maxOf(current.reconciledUsageStatsMillis, current.usageMillis)
        val delta = (systemTotalMillis - highWaterMark).coerceAtLeast(0L)
        val updated = current.copy(
            usageMillis = current.usageMillis + delta,
            reconciledUsageStatsMillis = maxOf(current.reconciledUsageStatsMillis, systemTotalMillis),
            lastUpdatedWallMillis = clock.currentTimeMillis()
        )
        if (updated != current) {
            dao.upsertDailyAppUsage(updated)
        }
        return updated
    }

    suspend fun getOrCreateShortFormDaily(
        dateKey: String = clock.localDateKey()
    ): ShortFormDailyEntity {
        val existing = dao.getShortFormDaily(dateKey)
        if (existing != null) return existing

        // Carry over active cooldown or active short-form break window if crossing midnight
        val latest = dao.getLatestShortFormDaily()
        val nowWall = clock.currentTimeMillis()
        val carryCooldown = if (latest != null && latest.cooldownUntilWallMillis > nowWall) {
            latest.cooldownUntilWallMillis
        } else {
            0L
        }
        val fresh = ShortFormDailyEntity(
            dateKey = dateKey,
            cooldownUntilWallMillis = carryCooldown,
            pendingBreakCompletion = carryCooldown > nowWall
        )
        dao.upsertShortFormDaily(fresh)
        return fresh
    }

    suspend fun saveShortFormDaily(entity: ShortFormDailyEntity) {
        dao.upsertShortFormDaily(entity)
    }

    suspend fun recordSessionEvent(event: SessionEventEntity) {
        dao.insertSessionEvent(event)
    }

    suspend fun getSessionEvents(dateKey: String = clock.localDateKey()): List<SessionEventEntity> =
        dao.getSessionEvents(dateKey)

    /**
     * Updates an individual app's daily limit.
     * In Strict Mode, increasing a limit is queued to take effect at the next local midnight.
     */
    suspend fun updateIndividualAppLimit(
        packageName: String,
        newLimitMinutes: Int
    ): LimitUpdateResult {
        val clamped = newLimitMinutes.coerceIn(15, 480)
        val settings = getSettings()
        val existing = dao.getAppRule(packageName) ?: return LimitUpdateResult(appliedImmediately = false)
        if (existing.isEssential) return LimitUpdateResult(appliedImmediately = false)

        val now = clock.currentTimeMillis()
        return if (settings.strictModeEnabled && clamped > existing.dailyLimitMinutes) {
            val tomorrow = clock.nextLocalDateKey(now)
            dao.upsertAppRule(
                existing.copy(
                    hasCustomLimit = true,
                    pendingDailyLimitMinutes = clamped,
                    pendingEffectiveDate = tomorrow,
                    updatedAtMillis = now
                )
            )
            LimitUpdateResult(appliedImmediately = false, effectiveDateKey = tomorrow)
        } else {
            dao.upsertAppRule(
                existing.copy(
                    dailyLimitMinutes = clamped,
                    hasCustomLimit = true,
                    pendingDailyLimitMinutes = null,
                    pendingEffectiveDate = null,
                    updatedAtMillis = now
                )
            )
            LimitUpdateResult(appliedImmediately = true)
        }
    }

    suspend fun resetIndividualAppLimitToDefault(packageName: String): LimitUpdateResult {
        val settings = getSettings()
        val existing = dao.getAppRule(packageName) ?: return LimitUpdateResult(appliedImmediately = false)
        if (existing.isEssential) return LimitUpdateResult(appliedImmediately = false)

        val defaultLimit = settings.defaultDailyLimitMinutes
        val now = clock.currentTimeMillis()
        return if (settings.strictModeEnabled && defaultLimit > existing.dailyLimitMinutes) {
            val tomorrow = clock.nextLocalDateKey(now)
            dao.upsertAppRule(
                existing.copy(
                    hasCustomLimit = false,
                    pendingDailyLimitMinutes = defaultLimit,
                    pendingEffectiveDate = tomorrow,
                    updatedAtMillis = now
                )
            )
            LimitUpdateResult(appliedImmediately = false, effectiveDateKey = tomorrow)
        } else {
            dao.upsertAppRule(
                existing.copy(
                    dailyLimitMinutes = defaultLimit,
                    hasCustomLimit = false,
                    pendingDailyLimitMinutes = null,
                    pendingEffectiveDate = null,
                    updatedAtMillis = now
                )
            )
            LimitUpdateResult(appliedImmediately = true)
        }
    }

    suspend fun setAppExempt(packageName: String, exempt: Boolean) {
        val existing = dao.getAppRule(packageName) ?: return
        if (existing.isEssential) return
        dao.upsertAppRule(
            existing.copy(
                isExempt = exempt,
                updatedAtMillis = clock.currentTimeMillis()
            )
        )
    }

    suspend fun updateDefaultDailyLimit(newLimitMinutes: Int): LimitUpdateResult {
        val clamped = newLimitMinutes.coerceIn(15, 480)
        val settings = getSettings()
        val now = clock.currentTimeMillis()
        return if (settings.strictModeEnabled && clamped > settings.defaultDailyLimitMinutes) {
            val tomorrow = clock.nextLocalDateKey(now)
            settingsStore.updateSettings {
                it.copy(
                    pendingDefaultDailyLimitMinutes = clamped,
                    pendingGlobalEffectiveDate = tomorrow
                )
            }
            LimitUpdateResult(appliedImmediately = false, effectiveDateKey = tomorrow)
        } else {
            settingsStore.updateSettings {
                it.copy(
                    defaultDailyLimitMinutes = clamped,
                    pendingDefaultDailyLimitMinutes = null
                )
            }
            dao.updateNonCustomDefaultLimits(clamped, now)
            LimitUpdateResult(appliedImmediately = true)
        }
    }

    suspend fun updateShortFormSessionLimit(newLimitMinutes: Int): LimitUpdateResult {
        val clamped = newLimitMinutes.coerceIn(5, 30)
        val settings = getSettings()
        val now = clock.currentTimeMillis()
        return if (settings.strictModeEnabled && clamped > settings.shortFormSessionLimitMinutes) {
            val tomorrow = clock.nextLocalDateKey(now)
            settingsStore.updateSettings {
                it.copy(
                    pendingShortFormSessionLimitMinutes = clamped,
                    pendingGlobalEffectiveDate = tomorrow
                )
            }
            LimitUpdateResult(appliedImmediately = false, effectiveDateKey = tomorrow)
        } else {
            settingsStore.updateSettings {
                it.copy(
                    shortFormSessionLimitMinutes = clamped,
                    pendingShortFormSessionLimitMinutes = null
                )
            }
            LimitUpdateResult(appliedImmediately = true)
        }
    }

    suspend fun updateReminderInterval(newIntervalMinutes: Int) {
        val clamped = newIntervalMinutes.coerceIn(5, 60)
        settingsStore.updateSettings { it.copy(reminderIntervalMinutes = clamped) }
    }

    suspend fun updateMandatoryBreak(newBreakMinutes: Int) {
        val clamped = newBreakMinutes.coerceIn(5, 30)
        settingsStore.updateSettings { it.copy(mandatoryBreakMinutes = clamped) }
    }

    suspend fun setStrictMode(enabled: Boolean) {
        settingsStore.updateSettings { it.copy(strictModeEnabled = enabled) }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        settingsStore.updateSettings { it.copy(themeMode = themeMode) }
    }

    suspend fun setNotificationPreferences(
        remindersEnabled: Boolean? = null,
        warningsEnabled: Boolean? = null,
        restrictionAlertsEnabled: Boolean? = null
    ) {
        settingsStore.updateSettings { current ->
            current.copy(
                remindersEnabled = remindersEnabled ?: current.remindersEnabled,
                shortFormWarningsEnabled = warningsEnabled ?: current.shortFormWarningsEnabled,
                restrictionAlertsEnabled = restrictionAlertsEnabled ?: current.restrictionAlertsEnabled
            )
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        settingsStore.updateSettings { it.copy(onboardingCompleted = completed) }
    }

    suspend fun setDeveloperTestMode(enabled: Boolean) {
        settingsStore.updateSettings { it.copy(developerTestModeEnabled = enabled) }
    }

    /**
     * Checks whether the local date has crossed midnight and performs rollover:
     * 1. Promotes pending Strict Mode global and per-app limit increases whose effective date <= today.
     * 2. Creates fresh daily short-form record (preserving still-active cooldown if spanning midnight).
     * 3. Updates lastActiveDateKey in DataStore.
     */
    suspend fun ensureDailyRollover(currentDateKey: String = clock.localDateKey()): Boolean {
        val settings = getSettings()
        if (settings.lastActiveDateKey == currentDateKey) {
            return false
        }

        val now = clock.currentTimeMillis()
        dao.applyDuePendingAppLimits(currentDateKey, now)

        val shouldApplyGlobalPending = settings.pendingGlobalEffectiveDate != null &&
            settings.pendingGlobalEffectiveDate <= currentDateKey

        val newDefaultLimit = if (shouldApplyGlobalPending && settings.pendingDefaultDailyLimitMinutes != null) {
            settings.pendingDefaultDailyLimitMinutes
        } else {
            settings.defaultDailyLimitMinutes
        }

        val newShortFormLimit = if (shouldApplyGlobalPending && settings.pendingShortFormSessionLimitMinutes != null) {
            settings.pendingShortFormSessionLimitMinutes
        } else {
            settings.shortFormSessionLimitMinutes
        }

        if (shouldApplyGlobalPending && settings.pendingDefaultDailyLimitMinutes != null) {
            dao.updateNonCustomDefaultLimits(newDefaultLimit, now)
        }

        settingsStore.updateSettings { current ->
            current.copy(
                defaultDailyLimitMinutes = newDefaultLimit,
                shortFormSessionLimitMinutes = newShortFormLimit,
                pendingDefaultDailyLimitMinutes = if (shouldApplyGlobalPending) null else current.pendingDefaultDailyLimitMinutes,
                pendingShortFormSessionLimitMinutes = if (shouldApplyGlobalPending) null else current.pendingShortFormSessionLimitMinutes,
                pendingGlobalEffectiveDate = if (shouldApplyGlobalPending) null else current.pendingGlobalEffectiveDate,
                lastActiveDateKey = currentDateKey
            )
        }

        getOrCreateShortFormDaily(currentDateKey)
        return true
    }
}
