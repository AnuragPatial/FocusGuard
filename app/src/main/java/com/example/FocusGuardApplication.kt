package com.example

import android.app.Application
import android.content.Context
import com.example.core.time.ClockProvider
import com.example.core.time.SystemClockProvider
import com.example.data.local.FocusGuardDatabase
import com.example.data.preferences.DataStoreSettingsStore
import com.example.data.preferences.SettingsStore
import com.example.data.repository.UsageRepository
import com.example.domain.analytics.AnalyticsEngine
import com.example.domain.detection.ContentDetectionEngine
import com.example.domain.engine.AndroidUsageStatsDataSource
import com.example.domain.engine.RestrictionEngine
import com.example.domain.engine.SessionManager
import com.example.domain.engine.UsageMonitoringEngine
import com.example.domain.permissions.PermissionManager
import com.example.domain.registry.AndroidPackageDiscoverySource
import com.example.domain.registry.ApplicationRegistry
import com.example.service.FocusNotificationManager
import com.example.service.MidnightResetScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FocusGuardContainer(context: Context) {
    private val appContext = context.applicationContext

    val clock: ClockProvider = SystemClockProvider()
    val database: FocusGuardDatabase = FocusGuardDatabase.getInstance(appContext)
    val settingsStore: SettingsStore = DataStoreSettingsStore(appContext)
    val repository: UsageRepository = UsageRepository(
        dao = database.focusGuardDao(),
        settingsStore = settingsStore,
        clock = clock
    )

    val permissionManager: PermissionManager = PermissionManager(appContext)
    val notificationManager: FocusNotificationManager = FocusNotificationManager(appContext)

    val applicationRegistry: ApplicationRegistry = ApplicationRegistry(
        discoverySource = AndroidPackageDiscoverySource(appContext),
        repository = repository,
        clock = clock
    )

    val contentDetectionEngine: ContentDetectionEngine = ContentDetectionEngine(clock = clock)
    val sessionManager: SessionManager = SessionManager(repository = repository, clock = clock)
    val restrictionEngine: RestrictionEngine = RestrictionEngine(clock = clock)

    val usageMonitoringEngine: UsageMonitoringEngine = UsageMonitoringEngine(
        repository = repository,
        applicationRegistry = applicationRegistry,
        contentDetectionEngine = contentDetectionEngine,
        sessionManager = sessionManager,
        restrictionEngine = restrictionEngine,
        permissionChecker = permissionManager,
        usageStatsDataSource = AndroidUsageStatsDataSource(appContext, clock),
        clock = clock
    )

    val analyticsEngine: AnalyticsEngine = AnalyticsEngine(
        repository = repository,
        clock = clock
    )
}

class FocusGuardApplication : Application() {
    lateinit var container: FocusGuardContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = FocusGuardContainer(this)
        MidnightResetScheduler.scheduleNextMidnightReset(this, container.clock)
        appScope.launch {
            runCatching {
                container.usageMonitoringEngine.initialize()
            }
        }
    }
}
