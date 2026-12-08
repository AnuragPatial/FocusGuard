package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.FocusGuardContainer
import com.example.data.local.AppRuleEntity
import com.example.data.local.DailyAppUsageEntity
import com.example.data.local.SessionEventEntity
import com.example.data.local.ShortFormDailyEntity
import com.example.data.preferences.FocusGuardSettings
import com.example.data.preferences.ThemeMode
import com.example.domain.analytics.AnalyticsSummary
import com.example.domain.detection.DetectorHealthSnapshot
import com.example.domain.engine.EngineSnapshot
import com.example.domain.permissions.PermissionStatus
import com.example.service.FocusGuardAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppFilterMode(val label: String) {
    ALL("All"),
    RESTRICTED("Restricted"),
    NEAR_LIMIT("Near Limit"),
    CUSTOM("Custom"),
    EXEMPT("Exempt")
}

enum class AppSortMode(val label: String) {
    MOST_USED("Most Used"),
    LEAST_REMAINING("Least Remaining"),
    ALPHABETICAL("A–Z")
}

data class ManagedAppUiItem(
    val rule: AppRuleEntity,
    val usageMillis: Long,
    val continuousSessionMillis: Long,
    val dailyLimitMillis: Long,
    val remainingMillis: Long,
    val progressFraction: Float,
    val isBlocked: Boolean,
    val isNearLimit: Boolean,
    val remindersSentCount: Int
)

data class FocusGuardUiState(
    val settings: FocusGuardSettings = FocusGuardSettings(),
    val permissionStatus: PermissionStatus = PermissionStatus(),
    val isAccessibilityServiceLive: Boolean = false,
    val engineSnapshot: EngineSnapshot = EngineSnapshot(),
    val detectorHealth: DetectorHealthSnapshot = DetectorHealthSnapshot(),
    val shortFormToday: ShortFormDailyEntity = ShortFormDailyEntity(dateKey = ""),
    val cooldownRemainingMillis: Long = 0L,
    val managedApps: List<ManagedAppUiItem> = emptyList(),
    val recentSessionEvents: List<SessionEventEntity> = emptyList(),
    val analytics: AnalyticsSummary = AnalyticsSummary(),
    val searchQuery: String = "",
    val filterMode: AppFilterMode = AppFilterMode.ALL,
    val sortMode: AppSortMode = AppSortMode.MOST_USED,
    val isRefreshing: Boolean = false
) {
    val totalScreenTimeTodayMillis: Long
        get() = managedApps.sumOf { it.usageMillis }

    val activeRestrictionsCount: Int
        get() = managedApps.count { it.isBlocked } + if (cooldownRemainingMillis > 0L) 1 else 0

    val filteredApps: List<ManagedAppUiItem>
        get() {
            val query = searchQuery.trim().lowercase()
            return managedApps
                .filter { item ->
                    val matchesSearch = query.isEmpty() ||
                        item.rule.appName.lowercase().contains(query) ||
                        item.rule.packageName.lowercase().contains(query)
                    val matchesFilter = when (filterMode) {
                        AppFilterMode.ALL -> true
                        AppFilterMode.RESTRICTED -> item.isBlocked
                        AppFilterMode.NEAR_LIMIT -> item.isNearLimit && !item.isBlocked
                        AppFilterMode.CUSTOM -> item.rule.hasCustomLimit
                        AppFilterMode.EXEMPT -> item.rule.isExempt
                    }
                    matchesSearch && matchesFilter
                }
                .let { list ->
                    when (sortMode) {
                        AppSortMode.MOST_USED -> list.sortedByDescending { it.usageMillis }
                        AppSortMode.LEAST_REMAINING -> list.sortedWith(
                            compareBy<ManagedAppUiItem> { it.rule.isExempt }
                                .thenBy { it.remainingMillis }
                        )
                        AppSortMode.ALPHABETICAL -> list.sortedBy { it.rule.appName.lowercase() }
                    }
                }
        }
}

class FocusGuardViewModel(
    private val container: FocusGuardContainer
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _filterMode = MutableStateFlow(AppFilterMode.ALL)
    private val _sortMode = MutableStateFlow(AppSortMode.MOST_USED)
    private val _isRefreshing = MutableStateFlow(false)
    private val _wallClockTick = MutableStateFlow(container.clock.currentTimeMillis())

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private val coreStreams = combine(
        container.repository.settingsFlow,
        container.permissionManager.permissionStatus,
        container.usageMonitoringEngine.engineSnapshot,
        container.contentDetectionEngine.healthState,
        container.repository.observeShortFormToday()
    ) { settings, permissions, engineSnap, health, shortForm ->
        CoreBundle(settings, permissions, engineSnap, health, shortForm)
    }

    private val appAndAnalyticsStreams = combine(
        container.repository.installedAppRulesFlow,
        container.repository.observeTodayUsage(),
        container.analyticsEngine.observeWeeklyAnalytics(),
        container.repository.observeSessionEventsForDates(container.clock.recentDateKeys(days = 2)),
        _wallClockTick
    ) { rules, todayUsage, analytics, recentEvents, nowWall ->
        DataBundle(rules, todayUsage, analytics, recentEvents.take(40), nowWall)
    }

    private val filterStreams = combine(
        _searchQuery,
        _filterMode,
        _sortMode,
        _isRefreshing,
        FocusGuardAccessibilityService.isRunning
    ) { query, filter, sort, refreshing, serviceLive ->
        FilterBundle(query, filter, sort, refreshing, serviceLive)
    }

    val uiState: StateFlow<FocusGuardUiState> = combine(
        coreStreams,
        appAndAnalyticsStreams,
        filterStreams
    ) { core, data, filters ->
        val usageByPkg = data.todayUsage.associateBy { it.packageName }
        val managed = data.rules
            .filter { !it.isEssential && it.isInstalled }
            .map { rule ->
                val usage = usageByPkg[rule.packageName]
                val usedMs = usage?.usageMillis ?: 0L
                val contMs = usage?.continuousSessionMillis ?: 0L
                val effectiveLimitMin = core.settings.effectiveDailyLimitMinutes(rule.dailyLimitMinutes)
                val limitMs = effectiveLimitMin * 60_000L
                val remainingMs = (limitMs - usedMs).coerceAtLeast(0L)
                val progress = if (limitMs > 0L) (usedMs.toFloat() / limitMs.toFloat()).coerceIn(0f, 1f) else 0f
                val blocked = !rule.isExempt && (usedMs >= limitMs || (usage?.dailyLimitBlocked == true))
                val nearLimit = !rule.isExempt && progress >= 0.75f && !blocked

                ManagedAppUiItem(
                    rule = rule,
                    usageMillis = usedMs,
                    continuousSessionMillis = contMs,
                    dailyLimitMillis = limitMs,
                    remainingMillis = remainingMs,
                    progressFraction = progress,
                    isBlocked = blocked,
                    isNearLimit = nearLimit,
                    remindersSentCount = usage?.remindersSentCount ?: 0
                )
            }

        val liveCooldown = (core.shortForm.cooldownUntilWallMillis - data.nowWall).coerceAtLeast(0L)

        FocusGuardUiState(
            settings = core.settings,
            permissionStatus = core.permissions,
            isAccessibilityServiceLive = filters.serviceLive,
            engineSnapshot = core.engineSnap,
            detectorHealth = core.health,
            shortFormToday = core.shortForm,
            cooldownRemainingMillis = liveCooldown,
            managedApps = managed,
            recentSessionEvents = data.recentEvents,
            analytics = data.analytics,
            searchQuery = filters.query,
            filterMode = filters.filter,
            sortMode = filters.sort,
            isRefreshing = filters.refreshing
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = FocusGuardUiState()
    )

    init {
        refreshSystemState()
        // Lightweight UI ticker only advances countdown display while an active cooldown is ticking
        viewModelScope.launch {
            while (isActive) {
                val sf = uiState.value.shortFormToday
                val now = container.clock.currentTimeMillis()
                if (sf.cooldownUntilWallMillis > now) {
                    _wallClockTick.value = now
                    delay(1_000L)
                } else {
                    if (uiState.value.cooldownRemainingMillis > 0L) {
                        _wallClockTick.value = now
                    }
                    delay(5_000L)
                }
            }
        }
    }

    fun refreshSystemState() {
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                container.permissionManager.refresh()
                container.usageMonitoringEngine.onPermissionsChanged()
                container.applicationRegistry.syncInstalledApplications()
                container.usageMonitoringEngine.reconcileWithSystemUsageStats()
                _wallClockTick.value = container.clock.currentTimeMillis()
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onFilterModeChanged(mode: AppFilterMode) {
        _filterMode.value = mode
    }

    fun onSortModeChanged(mode: AppSortMode) {
        _sortMode.value = mode
    }

    fun updateAppLimit(packageName: String, newMinutes: Int) {
        viewModelScope.launch {
            val result = container.repository.updateIndividualAppLimit(packageName, newMinutes)
            if (result.appliedImmediately) {
                _snackbarMessages.tryEmit("Daily limit updated to ${newMinutes}m")
            } else if (result.effectiveDateKey != null) {
                _snackbarMessages.tryEmit("Strict Mode: increase to ${newMinutes}m scheduled for tomorrow (${result.effectiveDateKey})")
            }
        }
    }

    fun resetAppLimitToDefault(packageName: String) {
        viewModelScope.launch {
            val result = container.repository.resetIndividualAppLimitToDefault(packageName)
            if (result.appliedImmediately) {
                _snackbarMessages.tryEmit("Reset to default daily limit")
            } else if (result.effectiveDateKey != null) {
                _snackbarMessages.tryEmit("Strict Mode: limit increase scheduled for tomorrow (${result.effectiveDateKey})")
            }
        }
    }

    fun toggleAppExempt(packageName: String, exempt: Boolean) {
        viewModelScope.launch {
            container.repository.setAppExempt(packageName, exempt)
            _snackbarMessages.tryEmit(if (exempt) "Added to exempt apps" else "Removed from exempt apps")
        }
    }

    fun updateDefaultDailyLimit(minutes: Int) {
        viewModelScope.launch {
            val result = container.repository.updateDefaultDailyLimit(minutes)
            if (!result.appliedImmediately && result.effectiveDateKey != null) {
                _snackbarMessages.tryEmit("Strict Mode: default limit increase to ${minutes}m takes effect tomorrow")
            }
        }
    }

    fun updateReminderInterval(minutes: Int) {
        viewModelScope.launch {
            container.repository.updateReminderInterval(minutes)
        }
    }

    fun updateShortFormSessionLimit(minutes: Int) {
        viewModelScope.launch {
            val result = container.repository.updateShortFormSessionLimit(minutes)
            if (!result.appliedImmediately && result.effectiveDateKey != null) {
                _snackbarMessages.tryEmit("Strict Mode: short-form limit increase to ${minutes}m takes effect tomorrow")
            }
        }
    }

    fun updateMandatoryBreak(minutes: Int) {
        viewModelScope.launch {
            container.repository.updateMandatoryBreak(minutes)
        }
    }

    fun setStrictMode(enabled: Boolean) {
        viewModelScope.launch {
            container.repository.setStrictMode(enabled)
            _snackbarMessages.tryEmit(
                if (enabled) "Strict Mode enabled — limit increases wait until midnight"
                else "Strict Mode disabled"
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            container.repository.setThemeMode(mode)
        }
    }

    fun setNotificationPrefs(
        reminders: Boolean? = null,
        warnings: Boolean? = null,
        restrictions: Boolean? = null
    ) {
        viewModelScope.launch {
            container.repository.setNotificationPreferences(
                remindersEnabled = reminders,
                warningsEnabled = warnings,
                restrictionAlertsEnabled = restrictions
            )
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            container.repository.setOnboardingCompleted(true)
            refreshSystemState()
        }
    }

    fun setDeveloperTestMode(enabled: Boolean) {
        viewModelScope.launch {
            container.repository.setDeveloperTestMode(enabled)
            container.usageMonitoringEngine.onPermissionsChanged()
            _wallClockTick.value = container.clock.currentTimeMillis()
            _snackbarMessages.tryEmit(
                if (enabled) {
                    "Developer Test Mode active (2m daily, 1m reminder, 2m shorts, 1m break)"
                } else {
                    "Developer Test Mode off — production limits restored"
                }
            )
        }
    }

    fun clearDiagnosticTrace() {
        container.contentDetectionEngine.clearDiagnosticTrace()
        _snackbarMessages.tryEmit("In-memory diagnostic trace cleared")
    }

    private data class CoreBundle(
        val settings: FocusGuardSettings,
        val permissions: PermissionStatus,
        val engineSnap: EngineSnapshot,
        val health: DetectorHealthSnapshot,
        val shortForm: ShortFormDailyEntity
    )

    private data class DataBundle(
        val rules: List<AppRuleEntity>,
        val todayUsage: List<DailyAppUsageEntity>,
        val analytics: AnalyticsSummary,
        val recentEvents: List<SessionEventEntity>,
        val nowWall: Long
    )

    private data class FilterBundle(
        val query: String,
        val filter: AppFilterMode,
        val sort: AppSortMode,
        val refreshing: Boolean,
        val serviceLive: Boolean
    )

    class Factory(private val container: FocusGuardContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FocusGuardViewModel(container) as T
        }
    }
}
