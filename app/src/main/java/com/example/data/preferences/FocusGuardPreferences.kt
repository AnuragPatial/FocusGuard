package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

data class FocusGuardSettings(
    val defaultDailyLimitMinutes: Int = 120,
    val reminderIntervalMinutes: Int = 15,
    val shortFormSessionLimitMinutes: Int = 15,
    val mandatoryBreakMinutes: Int = 5,
    val strictModeEnabled: Boolean = false,
    val pendingDefaultDailyLimitMinutes: Int? = null,
    val pendingShortFormSessionLimitMinutes: Int? = null,
    val pendingGlobalEffectiveDate: String? = null,
    val remindersEnabled: Boolean = true,
    val shortFormWarningsEnabled: Boolean = true,
    val restrictionAlertsEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val onboardingCompleted: Boolean = false,
    val lastActiveDateKey: String = "",
    val developerTestModeEnabled: Boolean = false
) {
    val effectiveDefaultDailyLimitMinutes: Int
        get() = if (developerTestModeEnabled) TEST_MODE_DAILY_LIMIT_MINUTES else defaultDailyLimitMinutes

    fun effectiveDailyLimitMinutes(appConfiguredLimitMinutes: Int): Int =
        if (developerTestModeEnabled) TEST_MODE_DAILY_LIMIT_MINUTES else appConfiguredLimitMinutes

    val effectiveReminderIntervalMinutes: Int
        get() = if (developerTestModeEnabled) TEST_MODE_REMINDER_INTERVAL_MINUTES else reminderIntervalMinutes

    val effectiveShortFormSessionLimitMinutes: Int
        get() = if (developerTestModeEnabled) TEST_MODE_SHORT_FORM_LIMIT_MINUTES else shortFormSessionLimitMinutes

    val effectiveShortFormFirstWarningMillis: Long
        get() = if (developerTestModeEnabled) {
            TEST_MODE_SHORT_FORM_FIRST_WARNING_MS
        } else {
            ((shortFormSessionLimitMinutes - 2).coerceAtLeast(1)) * 60_000L
        }

    val effectiveShortFormFinalWarningMillis: Long
        get() = if (developerTestModeEnabled) {
            TEST_MODE_SHORT_FORM_FINAL_WARNING_MS
        } else {
            ((shortFormSessionLimitMinutes - 1).coerceAtLeast(1)) * 60_000L
        }

    val effectiveMandatoryBreakMinutes: Int
        get() = if (developerTestModeEnabled) TEST_MODE_MANDATORY_BREAK_MINUTES else mandatoryBreakMinutes

    companion object {
        const val TEST_MODE_DAILY_LIMIT_MINUTES = 2
        const val TEST_MODE_REMINDER_INTERVAL_MINUTES = 1
        const val TEST_MODE_SHORT_FORM_LIMIT_MINUTES = 2
        const val TEST_MODE_SHORT_FORM_FIRST_WARNING_MS = 60_000L
        const val TEST_MODE_SHORT_FORM_FINAL_WARNING_MS = 90_000L
        const val TEST_MODE_MANDATORY_BREAK_MINUTES = 1
    }
}

interface SettingsStore {
    val settingsFlow: Flow<FocusGuardSettings>
    suspend fun getSettings(): FocusGuardSettings
    suspend fun updateSettings(transform: (FocusGuardSettings) -> FocusGuardSettings)
}

private val Context.focusGuardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "focusguard_settings"
)

class DataStoreSettingsStore(context: Context) : SettingsStore {
    private val dataStore = context.applicationContext.focusGuardDataStore

    private object Keys {
        val DEFAULT_DAILY_LIMIT = intPreferencesKey("default_daily_limit_min")
        val REMINDER_INTERVAL = intPreferencesKey("reminder_interval_min")
        val SHORT_FORM_LIMIT = intPreferencesKey("short_form_session_limit_min")
        val MANDATORY_BREAK = intPreferencesKey("mandatory_break_min")
        val STRICT_MODE = booleanPreferencesKey("strict_mode_enabled")
        val PENDING_DEFAULT_DAILY_LIMIT = intPreferencesKey("pending_default_daily_limit_min")
        val PENDING_SHORT_FORM_LIMIT = intPreferencesKey("pending_short_form_limit_min")
        val PENDING_GLOBAL_EFFECTIVE_DATE = stringPreferencesKey("pending_global_effective_date")
        val REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val SHORT_FORM_WARNINGS_ENABLED = booleanPreferencesKey("short_form_warnings_enabled")
        val RESTRICTION_ALERTS_ENABLED = booleanPreferencesKey("restriction_alerts_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val LAST_ACTIVE_DATE = stringPreferencesKey("last_active_date")
        val DEVELOPER_TEST_MODE = booleanPreferencesKey("developer_test_mode_enabled")
    }

    override val settingsFlow: Flow<FocusGuardSettings> = dataStore.data.map { prefs ->
        mapPreferences(prefs)
    }

    override suspend fun getSettings(): FocusGuardSettings = settingsFlow.first()

    override suspend fun updateSettings(transform: (FocusGuardSettings) -> FocusGuardSettings) {
        dataStore.edit { prefs ->
            val current = mapPreferences(prefs)
            val updated = transform(current)
            prefs[Keys.DEFAULT_DAILY_LIMIT] = updated.defaultDailyLimitMinutes
            prefs[Keys.REMINDER_INTERVAL] = updated.reminderIntervalMinutes
            prefs[Keys.SHORT_FORM_LIMIT] = updated.shortFormSessionLimitMinutes
            prefs[Keys.MANDATORY_BREAK] = updated.mandatoryBreakMinutes
            prefs[Keys.STRICT_MODE] = updated.strictModeEnabled

            if (updated.pendingDefaultDailyLimitMinutes != null) {
                prefs[Keys.PENDING_DEFAULT_DAILY_LIMIT] = updated.pendingDefaultDailyLimitMinutes
            } else {
                prefs.remove(Keys.PENDING_DEFAULT_DAILY_LIMIT)
            }

            if (updated.pendingShortFormSessionLimitMinutes != null) {
                prefs[Keys.PENDING_SHORT_FORM_LIMIT] = updated.pendingShortFormSessionLimitMinutes
            } else {
                prefs.remove(Keys.PENDING_SHORT_FORM_LIMIT)
            }

            if (updated.pendingGlobalEffectiveDate != null) {
                prefs[Keys.PENDING_GLOBAL_EFFECTIVE_DATE] = updated.pendingGlobalEffectiveDate
            } else {
                prefs.remove(Keys.PENDING_GLOBAL_EFFECTIVE_DATE)
            }

            prefs[Keys.REMINDERS_ENABLED] = updated.remindersEnabled
            prefs[Keys.SHORT_FORM_WARNINGS_ENABLED] = updated.shortFormWarningsEnabled
            prefs[Keys.RESTRICTION_ALERTS_ENABLED] = updated.restrictionAlertsEnabled
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.ONBOARDING_COMPLETED] = updated.onboardingCompleted
            prefs[Keys.LAST_ACTIVE_DATE] = updated.lastActiveDateKey
            prefs[Keys.DEVELOPER_TEST_MODE] = updated.developerTestModeEnabled
        }
    }

    private fun mapPreferences(prefs: Preferences): FocusGuardSettings {
        val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
        val themeMode = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.DARK)
        return FocusGuardSettings(
            defaultDailyLimitMinutes = prefs[Keys.DEFAULT_DAILY_LIMIT] ?: 120,
            reminderIntervalMinutes = prefs[Keys.REMINDER_INTERVAL] ?: 15,
            shortFormSessionLimitMinutes = prefs[Keys.SHORT_FORM_LIMIT] ?: 15,
            mandatoryBreakMinutes = prefs[Keys.MANDATORY_BREAK] ?: 5,
            strictModeEnabled = prefs[Keys.STRICT_MODE] ?: false,
            pendingDefaultDailyLimitMinutes = prefs[Keys.PENDING_DEFAULT_DAILY_LIMIT],
            pendingShortFormSessionLimitMinutes = prefs[Keys.PENDING_SHORT_FORM_LIMIT],
            pendingGlobalEffectiveDate = prefs[Keys.PENDING_GLOBAL_EFFECTIVE_DATE],
            remindersEnabled = prefs[Keys.REMINDERS_ENABLED] ?: true,
            shortFormWarningsEnabled = prefs[Keys.SHORT_FORM_WARNINGS_ENABLED] ?: true,
            restrictionAlertsEnabled = prefs[Keys.RESTRICTION_ALERTS_ENABLED] ?: true,
            themeMode = themeMode,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            lastActiveDateKey = prefs[Keys.LAST_ACTIVE_DATE] ?: "",
            developerTestModeEnabled = prefs[Keys.DEVELOPER_TEST_MODE] ?: false
        )
    }
}

class InMemorySettingsStore(
    initial: FocusGuardSettings = FocusGuardSettings()
) : SettingsStore {
    private val state = MutableStateFlow(initial)
    override val settingsFlow: Flow<FocusGuardSettings> = state
    override suspend fun getSettings(): FocusGuardSettings = state.value
    override suspend fun updateSettings(transform: (FocusGuardSettings) -> FocusGuardSettings) {
        state.value = transform(state.value)
    }
}
