package com.example.domain.engine

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import com.example.core.time.ClockProvider
import com.example.data.repository.UsageRepository
import com.example.domain.detection.ContentDetectionEngine
import com.example.domain.detection.ContentDetectionResult
import com.example.domain.detection.WindowHierarchySnapshot
import com.example.domain.permissions.PermissionChecker
import com.example.domain.registry.ApplicationRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Calendar

interface UsageStatsDataSource {
    fun queryTodayForegroundUsageMillis(): Map<String, Long>
}

class AndroidUsageStatsDataSource(
    private val context: Context,
    private val clock: ClockProvider
) : UsageStatsDataSource {

    override fun queryTodayForegroundUsageMillis(): Map<String, Long> {
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyMap()

        val now = clock.currentTimeMillis()
        val startOfDay = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val events = runCatching { manager.queryEvents(startOfDay, now) }.getOrNull()
            ?: return emptyMap()

        val activeStarts = HashMap<String, Long>()
        val totals = HashMap<String, Long>()
        val event = UsageEvents.Event()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    activeStarts[pkg] = event.timeStamp
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val start = activeStarts.remove(pkg)
                    if (start != null && event.timeStamp >= start) {
                        totals[pkg] = (totals[pkg] ?: 0L) + (event.timeStamp - start)
                    }
                }
            }
        }

        // Include any currently foregrounded app up to now
        for ((pkg, start) in activeStarts) {
            if (now >= start) {
                totals[pkg] = (totals[pkg] ?: 0L) + (now - start)
            }
        }

        return totals
    }
}

class UsageMonitoringEngine(
    private val repository: UsageRepository,
    private val applicationRegistry: ApplicationRegistry,
    val contentDetectionEngine: ContentDetectionEngine,
    private val sessionManager: SessionManager,
    private val restrictionEngine: RestrictionEngine,
    private val permissionChecker: PermissionChecker,
    private val usageStatsDataSource: UsageStatsDataSource,
    private val clock: ClockProvider
) {
    private val mutex = Mutex()

    private val _engineSnapshot = MutableStateFlow(
        EngineSnapshot(
            permissionStatus = permissionChecker.permissionStatus.value,
            lastUpdatedWallMillis = clock.currentTimeMillis()
        )
    )
    val engineSnapshot: StateFlow<EngineSnapshot> = _engineSnapshot.asStateFlow()

    private var lastDetectionResult: ContentDetectionResult? = null
    private var lastWindowClassName: String? = null

    suspend fun initialize(): EngineEvaluationResult = mutex.withLock {
        val dateKey = clock.localDateKey()
        repository.ensureDailyRollover(dateKey)
        applicationRegistry.syncInstalledApplications()
        reconcileUsageStatsLocked(dateKey)

        val permissions = permissionChecker.refresh()
        val shortForm = repository.getOrCreateShortFormDaily(dateKey)
        val nowWall = clock.currentTimeMillis()
        val cooldownRemaining = (shortForm.cooldownUntilWallMillis - nowWall).coerceAtLeast(0L)

        val state = if (!permissions.isProtectionReady) {
            RestrictionState.PROTECTION_DISABLED
        } else {
            RestrictionState.IDLE
        }

        val settings = repository.getSettings()
        _engineSnapshot.value = _engineSnapshot.value.copy(
            state = state,
            shortFormDaily = shortForm,
            cooldownRemainingMillis = cooldownRemaining,
            developerTestModeActive = settings.developerTestModeEnabled,
            permissionStatus = permissions,
            lastUpdatedWallMillis = nowWall
        )

        EngineEvaluationResult(
            state = state,
            action = if (state == RestrictionState.PROTECTION_DISABLED) {
                EnforcementAction.ShowProtectionDisabledWarning(permissions.missingRequiredPermissions)
            } else {
                EnforcementAction.None
            },
            nextCheckDelayMillis = if (cooldownRemaining > 0L) cooldownRemaining else null
        )
    }

    suspend fun onWindowHierarchyObserved(snapshot: WindowHierarchySnapshot): EngineEvaluationResult =
        mutex.withLock {
            val permissions = permissionChecker.refresh()
            val settings = repository.getSettings()
            val dateKey = clock.localDateKey()
            repository.ensureDailyRollover(dateKey)

            val foregroundPkg = contentDetectionEngine.foregroundAppDetector.detectForegroundPackage(
                eventPackageName = snapshot.packageName,
                windowType = snapshot.windowType,
                isWindowActive = snapshot.isWindowActive,
                rootWindowPackageName = snapshot.packageName
            )

            val detectionResult = if (foregroundPkg != null) {
                contentDetectionEngine.analyze(snapshot.copy(packageName = foregroundPkg))
            } else {
                null
            }
            lastDetectionResult = detectionResult
            lastWindowClassName = snapshot.windowClassName

            val prevPkg = sessionManager.currentPackage()
            val prevRule = prevPkg?.let { ensureRuleForPackage(it) }
            val newRule = foregroundPkg?.let { ensureRuleForPackage(it) }

            val tickOutcome = if (prevPkg == foregroundPkg && detectionResult?.state == _engineSnapshot.value.lastDetectionResult?.state) {
                sessionManager.flushElapsedTime(settings, newRule)
            } else {
                sessionManager.transitionForeground(
                    newPackage = foregroundPkg,
                    detectionResult = detectionResult,
                    settings = settings,
                    previousRule = prevRule,
                    newRule = newRule
                )
            }

            val evaluation = restrictionEngine.evaluate(
                permissionStatus = permissions,
                isInteractive = sessionManager.isScreenInteractive(),
                activePackage = foregroundPkg,
                detectionResult = detectionResult,
                tickOutcome = tickOutcome,
                settings = settings
            )

            publishSnapshot(
                state = evaluation.state,
                activePackage = foregroundPkg,
                activeRule = newRule,
                tickOutcome = tickOutcome,
                detectionResult = detectionResult,
                permissions = permissions,
                settings = settings,
                nextCheckDelayMillis = evaluation.nextCheckDelayMillis
            )
            evaluation
        }

    suspend fun onScheduledBoundaryCheck(): EngineEvaluationResult = mutex.withLock {
        val permissions = permissionChecker.refresh()
        val settings = repository.getSettings()
        val dateKey = clock.localDateKey()
        repository.ensureDailyRollover(dateKey)

        val currentPkg = sessionManager.currentPackage()
        val activeRule = currentPkg?.let { ensureRuleForPackage(it) }
        val tickOutcome = sessionManager.flushElapsedTime(settings, activeRule)

        val evaluation = restrictionEngine.evaluate(
            permissionStatus = permissions,
            isInteractive = sessionManager.isScreenInteractive(),
            activePackage = currentPkg,
            detectionResult = lastDetectionResult,
            tickOutcome = tickOutcome,
            settings = settings
        )

        publishSnapshot(
            state = evaluation.state,
            activePackage = currentPkg,
            activeRule = activeRule,
            tickOutcome = tickOutcome,
            detectionResult = lastDetectionResult,
            permissions = permissions,
            settings = settings,
            nextCheckDelayMillis = evaluation.nextCheckDelayMillis
        )
        evaluation
    }

    suspend fun onScreenInteractiveChanged(isInteractive: Boolean): EngineEvaluationResult =
        mutex.withLock {
            val permissions = permissionChecker.refresh()
            val settings = repository.getSettings()
            val currentPkg = sessionManager.currentPackage()
            val activeRule = currentPkg?.let { ensureRuleForPackage(it) }

            sessionManager.setInteractive(isInteractive, settings, activeRule)

            val dateKey = clock.localDateKey()
            val shortForm = repository.getOrCreateShortFormDaily(dateKey)
            val nowWall = clock.currentTimeMillis()
            val cooldownRem = (shortForm.cooldownUntilWallMillis - nowWall).coerceAtLeast(0L)

            val nextState = when {
                !permissions.isProtectionReady -> RestrictionState.PROTECTION_DISABLED
                !isInteractive -> RestrictionState.IDLE
                else -> _engineSnapshot.value.state
            }

            _engineSnapshot.value = _engineSnapshot.value.copy(
                state = nextState,
                isInteractive = isInteractive,
                shortFormDaily = shortForm,
                cooldownRemainingMillis = cooldownRem,
                permissionStatus = permissions,
                lastUpdatedWallMillis = nowWall
            )

            EngineEvaluationResult(
                state = nextState,
                action = if (nextState == RestrictionState.PROTECTION_DISABLED) {
                    EnforcementAction.ShowProtectionDisabledWarning(permissions.missingRequiredPermissions)
                } else {
                    EnforcementAction.None
                },
                nextCheckDelayMillis = if (isInteractive) 30_000L else null
            )
        }

    suspend fun onPermissionsChanged(): EngineEvaluationResult = mutex.withLock {
        val permissions = permissionChecker.refresh()
        val dateKey = clock.localDateKey()
        val shortForm = repository.getOrCreateShortFormDaily(dateKey)
        val nowWall = clock.currentTimeMillis()
        if (!permissions.isProtectionReady) {
            _engineSnapshot.value = _engineSnapshot.value.copy(
                state = RestrictionState.PROTECTION_DISABLED,
                permissionStatus = permissions,
                shortFormDaily = shortForm,
                lastUpdatedWallMillis = nowWall
            )
            return@withLock EngineEvaluationResult(
                state = RestrictionState.PROTECTION_DISABLED,
                action = EnforcementAction.ShowProtectionDisabledWarning(permissions.missingRequiredPermissions),
                nextCheckDelayMillis = null
            )
        }

        val currentPkg = sessionManager.currentPackage()
        val activeRule = currentPkg?.let { ensureRuleForPackage(it) }
        val settings = repository.getSettings()
        val tickOutcome = sessionManager.flushElapsedTime(settings, activeRule)
        val evaluation = restrictionEngine.evaluate(
            permissionStatus = permissions,
            isInteractive = sessionManager.isScreenInteractive(),
            activePackage = currentPkg,
            detectionResult = lastDetectionResult,
            tickOutcome = tickOutcome,
            settings = settings
        )
        publishSnapshot(
            state = evaluation.state,
            activePackage = currentPkg,
            activeRule = activeRule,
            tickOutcome = tickOutcome,
            detectionResult = lastDetectionResult,
            permissions = permissions,
            settings = settings,
            nextCheckDelayMillis = evaluation.nextCheckDelayMillis
        )
        evaluation
    }

    suspend fun onMidnightRollover() = mutex.withLock {
        sessionManager.onMidnightRollover()
        contentDetectionEngine.resetDailyDiagnostics()
        val dateKey = clock.localDateKey()
        val shortForm = repository.getOrCreateShortFormDaily(dateKey)
        val nowWall = clock.currentTimeMillis()
        _engineSnapshot.value = _engineSnapshot.value.copy(
            activeDailyUsageMillis = 0L,
            activeContinuousSessionMillis = 0L,
            shortFormDaily = shortForm,
            cooldownRemainingMillis = (shortForm.cooldownUntilWallMillis - nowWall).coerceAtLeast(0L),
            lastUpdatedWallMillis = nowWall
        )
    }

    suspend fun reconcileWithSystemUsageStats() = mutex.withLock {
        val dateKey = clock.localDateKey()
        repository.ensureDailyRollover(dateKey)
        reconcileUsageStatsLocked(dateKey)
    }

    private suspend fun reconcileUsageStatsLocked(dateKey: String) {
        if (!permissionChecker.permissionStatus.value.usageAccessGranted) return
        val systemUsage = usageStatsDataSource.queryTodayForegroundUsageMillis()
        for ((pkg, totalMillis) in systemUsage) {
            if (totalMillis <= 0L) continue
            if (applicationRegistry.isEssentialPackage(pkg)) continue
            val rule = repository.getAppRule(pkg) ?: applicationRegistry.onPackageInstalled(pkg)
            if (rule != null && !rule.isEssential) {
                repository.reconcileSystemUsage(pkg, totalMillis, dateKey)
            }
        }
    }

    private suspend fun ensureRuleForPackage(packageName: String) =
        if (applicationRegistry.isEssentialPackage(packageName)) {
            null
        } else {
            repository.getAppRule(packageName) ?: applicationRegistry.onPackageInstalled(packageName)
        }

    private fun publishSnapshot(
        state: RestrictionState,
        activePackage: String?,
        activeRule: com.example.data.local.AppRuleEntity?,
        tickOutcome: SessionTickOutcome,
        detectionResult: ContentDetectionResult?,
        permissions: com.example.domain.permissions.PermissionStatus,
        settings: com.example.data.preferences.FocusGuardSettings,
        nextCheckDelayMillis: Long?
    ) {
        val effectiveLimitMinutes = activeRule?.let { settings.effectiveDailyLimitMinutes(it.dailyLimitMinutes) }
            ?: settings.effectiveDefaultDailyLimitMinutes
        val classification = when {
            activePackage == null -> ForegroundClassification.NONE
            applicationRegistry.isEssentialPackage(activePackage) -> ForegroundClassification.ESSENTIAL
            activeRule?.isExempt == true -> ForegroundClassification.EXEMPT
            else -> ForegroundClassification.MONITORED
        }
        _engineSnapshot.value = EngineSnapshot(
            state = state,
            activePackageName = activePackage,
            activeAppName = activeRule?.appName,
            activeWindowClassName = lastWindowClassName,
            activePackageClassification = classification,
            activeDailyUsageMillis = tickOutcome.appUsage?.usageMillis ?: 0L,
            activeDailyLimitMillis = effectiveLimitMinutes * 60_000L,
            activeContinuousSessionMillis = tickOutcome.appUsage?.continuousSessionMillis ?: 0L,
            shortFormDaily = tickOutcome.shortForm,
            cooldownRemainingMillis = tickOutcome.cooldownRemainingMillis,
            nextScheduledCheckDelayMillis = nextCheckDelayMillis,
            developerTestModeActive = settings.developerTestModeEnabled,
            lastDetectionResult = detectionResult,
            permissionStatus = permissions,
            isInteractive = sessionManager.isScreenInteractive(),
            lastUpdatedWallMillis = clock.currentTimeMillis()
        )
    }
}
