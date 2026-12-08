package com.example

import com.example.core.time.ClockProvider
import com.example.core.time.SystemClockProvider
import com.example.data.local.AppRuleEntity
import com.example.data.local.DailyAppUsageEntity
import com.example.data.local.FocusGuardDao
import com.example.data.local.SessionEventEntity
import com.example.data.local.ShortFormDailyEntity
import com.example.data.preferences.FocusGuardSettings
import com.example.data.preferences.InMemorySettingsStore
import com.example.data.repository.UsageRepository
import com.example.domain.analytics.AnalyticsEngine
import com.example.domain.detection.AccessibilityNodeSnapshot
import com.example.domain.detection.ContentDetectionEngine
import com.example.domain.detection.ContentDetectionState
import com.example.domain.detection.ShortFormPackages
import com.example.domain.detection.ShortFormPlatform
import com.example.domain.detection.WindowHierarchySnapshot
import com.example.domain.engine.EnforcementAction
import com.example.domain.engine.RestrictionEngine
import com.example.domain.engine.RestrictionState
import com.example.domain.engine.SessionManager
import com.example.domain.engine.UsageMonitoringEngine
import com.example.domain.engine.UsageStatsDataSource
import com.example.domain.permissions.PermissionChecker
import com.example.domain.permissions.PermissionStatus
import com.example.domain.registry.ApplicationRegistry
import com.example.domain.registry.InstalledAppInfo
import com.example.domain.registry.PackageDiscoverySource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Deterministic automated JVM test suite verifying all 15 required FocusGuard scenarios
 * plus 5-minute break reset and idempotent UsageStats reconciliation.
 */
class FocusGuardScenariosTest {

    private lateinit var dao: InMemoryFocusGuardDao
    private lateinit var clock: FakeClockProvider
    private lateinit var settingsStore: InMemorySettingsStore
    private lateinit var repository: UsageRepository
    private lateinit var discoverySource: FakePackageDiscoverySource
    private lateinit var registry: ApplicationRegistry
    private lateinit var permissionChecker: FakePermissionChecker
    private lateinit var usageStatsSource: FakeUsageStatsDataSource
    private lateinit var detectionEngine: ContentDetectionEngine
    private lateinit var sessionManager: SessionManager
    private lateinit var restrictionEngine: RestrictionEngine
    private lateinit var monitoringEngine: UsageMonitoringEngine
    private lateinit var analyticsEngine: AnalyticsEngine

    private val focusGuardPackage = "com.aistudio.focusguard.kxtmvr"

    @Before
    fun setUp() = runBlocking {
        dao = InMemoryFocusGuardDao()
        clock = FakeClockProvider(
            initialWallMillis = buildLocalMillis(2026, 12, 7, 10, 0),
            initialElapsedMillis = 10_000L
        )
        settingsStore = InMemorySettingsStore(FocusGuardSettings())
        repository = UsageRepository(dao, settingsStore, clock)
        discoverySource = FakePackageDiscoverySource(
            initialApps = mutableListOf(
                InstalledAppInfo("com.example.reader", "Reader", isEssential = false),
                InstalledAppInfo(ShortFormPackages.INSTAGRAM, "Instagram", isEssential = false),
                InstalledAppInfo(ShortFormPackages.YOUTUBE, "YouTube", isEssential = false),
                InstalledAppInfo("com.android.settings", "Settings", isEssential = true),
                InstalledAppInfo("com.android.dialer", "Phone", isEssential = true),
                InstalledAppInfo("com.android.launcher3", "Launcher", isEssential = true),
                InstalledAppInfo(focusGuardPackage, "FocusGuard", isEssential = true)
            )
        )
        registry = ApplicationRegistry(discoverySource, repository, clock)
        permissionChecker = FakePermissionChecker(
            PermissionStatus(
                usageAccessGranted = true,
                accessibilityEnabled = true,
                notificationsGranted = true
            )
        )
        usageStatsSource = FakeUsageStatsDataSource()
        analyticsEngine = AnalyticsEngine(repository, clock)
        rebuildEngine()
        monitoringEngine.initialize()
        Unit
    }

    private fun rebuildEngine() {
        detectionEngine = ContentDetectionEngine(clock = clock)
        sessionManager = SessionManager(repository = repository, clock = clock)
        restrictionEngine = RestrictionEngine(clock = clock)
        monitoringEngine = UsageMonitoringEngine(
            repository = repository,
            applicationRegistry = registry,
            contentDetectionEngine = detectionEngine,
            sessionManager = sessionManager,
            restrictionEngine = restrictionEngine,
            permissionChecker = permissionChecker,
            usageStatsDataSource = usageStatsSource,
            clock = clock
        )
    }

    @Test
    fun scenario01_appReaches15Minutes_triggersReminder() = runBlocking {
        monitoringEngine.onWindowHierarchyObserved(normalAppSnapshot("com.example.reader"))
        clock.advanceMinutes(15)

        val result = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.REMINDER_REQUIRED, result.state)
        assertTrue(result.action is EnforcementAction.ShowContinuousReminder)
        val reminder = result.action as EnforcementAction.ShowContinuousReminder
        assertEquals("com.example.reader", reminder.packageName)
        assertEquals(15, reminder.continuousMinutes)
    }

    @Test
    fun scenario02_userContinuesNormalAppUsageAfterReminder_remainsActive() = runBlocking {
        monitoringEngine.onWindowHierarchyObserved(normalAppSnapshot("com.example.reader"))
        clock.advanceMinutes(15)
        val reminderResult = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.REMINDER_REQUIRED, reminderResult.state)

        // User keeps using the app for 5 more minutes (20 min total < 120 min daily limit)
        clock.advanceMinutes(5)
        val continuedResult = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.ACTIVE, continuedResult.state)
        assertEquals(EnforcementAction.None, continuedResult.action)

        // At 30 minutes continuous, next reminder fires
        clock.advanceMinutes(10)
        val secondReminder = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.REMINDER_REQUIRED, secondReminder.state)
        assertEquals(30, (secondReminder.action as EnforcementAction.ShowContinuousReminder).continuousMinutes)
    }

    @Test
    fun scenario03_appReaches120Minutes_triggersDailyLimitBlock() = runBlocking {
        monitoringEngine.onWindowHierarchyObserved(normalAppSnapshot("com.example.reader"))
        clock.advanceMinutes(120)

        val blocked = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.DAILY_LIMIT_REACHED, blocked.state)
        assertTrue(blocked.action is EnforcementAction.EnforceDailyLimitBlock)
        val action = blocked.action as EnforcementAction.EnforceDailyLimitBlock
        assertEquals("com.example.reader", action.packageName)
        assertEquals(120, action.limitMinutes)
    }

    @Test
    fun scenario04_instagramReelsReaches15Minutes_warnsAt13And14ThenExitsAutomatically() = runBlocking {
        monitoringEngine.onWindowHierarchyObserved(instagramReelsSnapshot())

        clock.advanceMinutes(13)
        val warn13 = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.SHORT_FORM_WARNING, warn13.state)
        val action13 = warn13.action as EnforcementAction.ShowShortFormWarning
        assertEquals(ShortFormPlatform.INSTAGRAM_REELS, action13.platform)
        assertFalse(action13.isFinalWarning)

        clock.advanceMinutes(1)
        val warn14 = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.SHORT_FORM_WARNING, warn14.state)
        val action14 = warn14.action as EnforcementAction.ShowShortFormWarning
        assertTrue(action14.isFinalWarning)

        clock.advanceMinutes(1)
        val block15 = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.SHORT_FORM_BLOCKED, block15.state)
        val blockAction = block15.action as EnforcementAction.EnforceShortFormBlock
        assertEquals(ShortFormPlatform.INSTAGRAM_REELS, blockAction.platform)
        assertEquals(5 * 60_000L, blockAction.cooldownRemainingMillis)
    }

    @Test
    fun scenario05_youtubeShortsReaches15Minutes_warnsAt13And14ThenExitsAutomatically() = runBlocking {
        monitoringEngine.onWindowHierarchyObserved(youtubeShortsSnapshot())

        clock.advanceMinutes(13)
        val warn13 = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.SHORT_FORM_WARNING, warn13.state)
        assertFalse((warn13.action as EnforcementAction.ShowShortFormWarning).isFinalWarning)

        clock.advanceMinutes(1)
        val warn14 = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.SHORT_FORM_WARNING, warn14.state)
        assertTrue((warn14.action as EnforcementAction.ShowShortFormWarning).isFinalWarning)

        clock.advanceMinutes(1)
        val block15 = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.SHORT_FORM_BLOCKED, block15.state)
        val blockAction = block15.action as EnforcementAction.EnforceShortFormBlock
        assertEquals(ShortFormPlatform.YOUTUBE_SHORTS, blockAction.platform)
        assertEquals(5 * 60_000L, blockAction.cooldownRemainingMillis)
    }

    @Test
    fun scenario06_switchingBetweenReelsAndShorts_preservesSharedSession() = runBlocking {
        monitoringEngine.onWindowHierarchyObserved(instagramReelsSnapshot())
        clock.advanceMinutes(8)
        monitoringEngine.onScheduledBoundaryCheck()

        // Brief 2-minute switch to another app (< 5-min mandatory break)
        monitoringEngine.onWindowHierarchyObserved(normalAppSnapshot("com.example.reader"))
        clock.advanceMinutes(2)
        monitoringEngine.onScheduledBoundaryCheck()

        // Switch to YouTube Shorts: shared timer must stay at 8 min -> 7 more reaches 15m block
        monitoringEngine.onWindowHierarchyObserved(youtubeShortsSnapshot())
        clock.advanceMinutes(7)
        val result = monitoringEngine.onScheduledBoundaryCheck()

        assertEquals(RestrictionState.SHORT_FORM_BLOCKED, result.state)
        val sf = repository.getOrCreateShortFormDaily(clock.localDateKey())
        assertEquals(8 * 60_000L, sf.reelsUsageMillis)
        assertEquals(7 * 60_000L, sf.shortsUsageMillis)
        assertEquals(15 * 60_000L, sf.sharedSessionMillis)
    }

    @Test
    fun scenario07_normalYouTubeVideo_doesNotTriggerShortFormRestrictions() = runBlocking {
        val normalVideo = WindowHierarchySnapshot(
            packageName = ShortFormPackages.YOUTUBE,
            windowClassName = "com.google.android.apps.youtube.app.watchwhile.WatchWhileActivity",
            nodeReadSucceeded = true,
            nodes = listOf(
                AccessibilityNodeSnapshot(viewIdResourceName = "com.google.android.youtube:id/watch_player"),
                AccessibilityNodeSnapshot(viewIdResourceName = "com.google.android.youtube:id/watch_while_time_bar"),
                AccessibilityNodeSnapshot(viewIdResourceName = "com.google.android.youtube:id/related_chip_cloud"),
                AccessibilityNodeSnapshot(contentDescription = "Like this video")
            )
        )

        monitoringEngine.onWindowHierarchyObserved(normalVideo)
        clock.advanceMinutes(20)
        val eval = monitoringEngine.onScheduledBoundaryCheck()

        assertEquals(
            ContentDetectionState.NORMAL_CONTENT,
            monitoringEngine.engineSnapshot.value.lastDetectionResult?.state
        )
        assertFalse(eval.state == RestrictionState.SHORT_FORM_BLOCKED)
        assertFalse(eval.state == RestrictionState.SHORT_FORM_WARNING)
        val sf = repository.getOrCreateShortFormDaily(clock.localDateKey())
        assertEquals(0L, sf.shortsUsageMillis)
    }

    @Test
    fun scenario08_instagramMessages_doesNotTriggerShortFormRestrictions() = runBlocking {
        val instagramDm = WindowHierarchySnapshot(
            packageName = ShortFormPackages.INSTAGRAM,
            windowClassName = "com.instagram.direct.DirectThreadActivity",
            nodeReadSucceeded = true,
            nodes = listOf(
                AccessibilityNodeSnapshot(viewIdResourceName = "com.instagram.android:id/direct_thread_header"),
                AccessibilityNodeSnapshot(viewIdResourceName = "com.instagram.android:id/row_thread_composer_edittext"),
                AccessibilityNodeSnapshot(viewIdResourceName = "com.instagram.android:id/message_list")
            )
        )

        monitoringEngine.onWindowHierarchyObserved(instagramDm)
        clock.advanceMinutes(20)
        val eval = monitoringEngine.onScheduledBoundaryCheck()

        assertEquals(
            ContentDetectionState.NORMAL_CONTENT,
            monitoringEngine.engineSnapshot.value.lastDetectionResult?.state
        )
        assertFalse(eval.state == RestrictionState.SHORT_FORM_BLOCKED)
        assertFalse(eval.state == RestrictionState.SHORT_FORM_WARNING)
        val sf = repository.getOrCreateShortFormDaily(clock.localDateKey())
        assertEquals(0L, sf.reelsUsageMillis)
    }

    @Test
    fun scenario09_restrictedShortFormContent_cannotReopenDuringCooldown_whileNormalAppAllowed() = runBlocking {
        monitoringEngine.onWindowHierarchyObserved(instagramReelsSnapshot())
        clock.advanceMinutes(15)
        assertEquals(RestrictionState.SHORT_FORM_BLOCKED, monitoringEngine.onScheduledBoundaryCheck().state)

        // 1 minute into cooldown: normal Instagram Messages stay allowed
        clock.advanceMinutes(1)
        val dmSnapshot = WindowHierarchySnapshot(
            packageName = ShortFormPackages.INSTAGRAM,
            nodeReadSucceeded = true,
            nodes = listOf(
                AccessibilityNodeSnapshot(viewIdResourceName = "com.instagram.android:id/direct_inbox"),
                AccessibilityNodeSnapshot(viewIdResourceName = "com.instagram.android:id/message_list")
            )
        )
        assertEquals(RestrictionState.ACTIVE, monitoringEngine.onWindowHierarchyObserved(dmSnapshot).state)

        // 2 minutes into cooldown: reopening Reels OR YouTube Shorts is immediately blocked
        clock.advanceMinutes(1)
        assertEquals(RestrictionState.SHORT_FORM_BLOCKED, monitoringEngine.onWindowHierarchyObserved(instagramReelsSnapshot()).state)
        assertEquals(RestrictionState.SHORT_FORM_BLOCKED, monitoringEngine.onWindowHierarchyObserved(youtubeShortsSnapshot()).state)
    }

    @Test
    fun scenario10_deviceRestart_preservesUsageAndActiveRestrictions() = runBlocking {
        monitoringEngine.onWindowHierarchyObserved(instagramReelsSnapshot())
        clock.advanceMinutes(15)
        assertEquals(RestrictionState.SHORT_FORM_BLOCKED, monitoringEngine.onScheduledBoundaryCheck().state)

        // Simulate device reboot: monotonic clock resets, new engine instances created over persisted storage
        clock.simulateReboot(wallTimeElapsedDuringBootMillis = 60_000L)
        rebuildEngine()
        monitoringEngine.initialize()

        val usageAfterBoot = repository.getOrCreateDailyUsage(ShortFormPackages.INSTAGRAM, clock.localDateKey())
        assertEquals(15 * 60_000L, usageAfterBoot.usageMillis)

        val attemptAfterBoot = monitoringEngine.onWindowHierarchyObserved(instagramReelsSnapshot())
        assertEquals(RestrictionState.SHORT_FORM_BLOCKED, attemptAfterBoot.state)
        assertTrue(monitoringEngine.engineSnapshot.value.cooldownRemainingMillis > 0L)
    }

    @Test
    fun scenario11_midnightRollover_resetsDailyUsageAndAppliesPendingStrictModeIncrease() = runBlocking {
        repository.setStrictMode(true)
        val updateResult = repository.updateIndividualAppLimit("com.example.reader", 150)
        assertFalse(updateResult.appliedImmediately)
        assertEquals(120, repository.getAppRule("com.example.reader")?.dailyLimitMinutes)

        monitoringEngine.onWindowHierarchyObserved(normalAppSnapshot("com.example.reader"))
        clock.advanceMinutes(120)
        assertEquals(RestrictionState.DAILY_LIMIT_REACHED, monitoringEngine.onScheduledBoundaryCheck().state)

        // Advance past local midnight into next day
        clock.setWallTime(buildLocalMillis(2026, 12, 8, 0, 5))
        monitoringEngine.onMidnightRollover()

        val freshUsage = repository.getOrCreateDailyUsage("com.example.reader", clock.localDateKey())
        assertEquals(0L, freshUsage.usageMillis)
        assertFalse(freshUsage.dailyLimitBlocked)
        assertEquals(150, repository.getAppRule("com.example.reader")?.dailyLimitMinutes)
        assertEquals(RestrictionState.ACTIVE, monitoringEngine.onWindowHierarchyObserved(normalAppSnapshot("com.example.reader")).state)
    }

    @Test
    fun scenario12_permissionRevocation_disablesProtectionAndDisplaysWarning() = runBlocking {
        permissionChecker.setStatus(
            PermissionStatus(
                usageAccessGranted = true,
                accessibilityEnabled = false,
                notificationsGranted = true
            )
        )
        val result = monitoringEngine.onPermissionsChanged()
        assertEquals(RestrictionState.PROTECTION_DISABLED, result.state)
        assertTrue(result.action is EnforcementAction.ShowProtectionDisabledWarning)
        val warning = result.action as EnforcementAction.ShowProtectionDisabledWarning
        assertTrue(warning.missingPermissions.contains("Accessibility Service"))
    }

    @Test
    fun scenario13_essentialApplications_remainAccessible() = runBlocking {
        val essentialPackages = listOf(
            "com.android.settings",
            "com.android.dialer",
            "com.android.launcher3",
            focusGuardPackage
        )

        for (pkg in essentialPackages) {
            assertTrue("Expected $pkg to be essential", registry.isEssentialPackage(pkg))
            val result = monitoringEngine.onWindowHierarchyObserved(normalAppSnapshot(pkg))
            clock.advanceMinutes(180)
            val afterLongUse = monitoringEngine.onScheduledBoundaryCheck()
            assertEquals(RestrictionState.IDLE, result.state)
            assertEquals(RestrictionState.IDLE, afterLongUse.state)
            assertEquals(EnforcementAction.None, afterLongUse.action)
        }
    }

    @Test
    fun scenario14_unknownContent_surfacesDiagnosticAndDoesNotTriggerFalseShortFormRestrictions() = runBlocking {
        val unreadableInstagram = WindowHierarchySnapshot(
            packageName = ShortFormPackages.INSTAGRAM,
            nodeReadSucceeded = false,
            nodes = emptyList()
        )

        monitoringEngine.onWindowHierarchyObserved(unreadableInstagram)
        clock.advanceMinutes(20)
        val eval = monitoringEngine.onScheduledBoundaryCheck()

        assertEquals(ContentDetectionState.UNKNOWN_CONTENT, detectionEngine.healthState.value.instagramStatus)
        assertTrue(detectionEngine.healthState.value.unknownDetectionCountToday >= 1)
        assertFalse(eval.state == RestrictionState.SHORT_FORM_BLOCKED)
        assertFalse(eval.state == RestrictionState.SHORT_FORM_WARNING)

        // Daily app-level limit still enforces cleanly even while short-form detector is UNKNOWN
        clock.advanceMinutes(100)
        assertEquals(RestrictionState.DAILY_LIMIT_REACHED, monitoringEngine.onScheduledBoundaryCheck().state)
    }

    @Test
    fun scenario15_newlyInstalledApplication_receivesDefaultUsageRules() = runBlocking {
        val newApp = InstalledAppInfo("com.example.newgame", "New Game", isEssential = false)
        discoverySource.addInstalledApp(newApp)

        val createdRule = registry.onPackageInstalled(newApp.packageName)
        assertNotNull(createdRule)
        assertEquals(120, createdRule?.dailyLimitMinutes)
        assertFalse(createdRule?.isExempt ?: true)
        assertFalse(createdRule?.isEssential ?: true)
        assertTrue(createdRule?.isInstalled ?: false)

        monitoringEngine.onWindowHierarchyObserved(normalAppSnapshot(newApp.packageName))
        clock.advanceMinutes(120)
        assertEquals(RestrictionState.DAILY_LIMIT_REACHED, monitoringEngine.onScheduledBoundaryCheck().state)
    }

    @Test
    fun scenario16_fullFiveMinuteBreakResetsSharedSession_andIdempotentUsageStatsReconciliation() = runBlocking {
        monitoringEngine.onWindowHierarchyObserved(instagramReelsSnapshot())
        clock.advanceMinutes(15)
        assertEquals(RestrictionState.SHORT_FORM_BLOCKED, monitoringEngine.onScheduledBoundaryCheck().state)

        // Leave short-form and take a full 5-minute break
        monitoringEngine.onWindowHierarchyObserved(normalAppSnapshot("com.example.reader"))
        clock.advanceMinutes(5)
        monitoringEngine.onScheduledBoundaryCheck()

        val reenter = monitoringEngine.onWindowHierarchyObserved(youtubeShortsSnapshot())
        assertEquals(RestrictionState.ACTIVE, reenter.state)
        val sf = repository.getOrCreateShortFormDaily(clock.localDateKey())
        assertEquals(0L, sf.sharedSessionMillis)
        assertEquals(1, sf.completedBreaksCount)

        // Reconcile identical UsageStats value twice -> must not double count
        usageStatsSource.totals = mapOf("com.example.reader" to 10 * 60_000L)
        monitoringEngine.reconcileWithSystemUsageStats()
        monitoringEngine.reconcileWithSystemUsageStats()
        val reconciled = repository.getOrCreateDailyUsage("com.example.reader", clock.localDateKey())
        assertEquals(10 * 60_000L, reconciled.usageMillis)
    }

    // --- Test Helpers & In-Memory DAO ---

    private fun normalAppSnapshot(pkg: String): WindowHierarchySnapshot = WindowHierarchySnapshot(
        packageName = pkg,
        nodeReadSucceeded = true,
        nodes = listOf(AccessibilityNodeSnapshot(viewIdResourceName = "$pkg:id/main_content"))
    )

    private fun instagramReelsSnapshot(): WindowHierarchySnapshot = WindowHierarchySnapshot(
        packageName = ShortFormPackages.INSTAGRAM,
        windowClassName = "com.instagram.clips.ClipsViewerActivity",
        nodeReadSucceeded = true,
        nodes = listOf(
            AccessibilityNodeSnapshot(
                viewIdResourceName = "com.instagram.android:id/clips_viewer_view_pager",
                className = "androidx.viewpager2.widget.ViewPager2",
                isScrollable = true,
                isFullScreenBounds = true
            ),
            AccessibilityNodeSnapshot(
                viewIdResourceName = "com.instagram.android:id/clips_tab",
                contentDescription = "Reels",
                isSelected = true
            ),
            AccessibilityNodeSnapshot(contentDescription = "Original audio"),
            AccessibilityNodeSnapshot(contentDescription = "Like")
        )
    )

    private fun youtubeShortsSnapshot(): WindowHierarchySnapshot = WindowHierarchySnapshot(
        packageName = ShortFormPackages.YOUTUBE,
        windowClassName = "com.google.android.apps.youtube.extensions.reel.watch.activity.ReelWatchActivity",
        nodeReadSucceeded = true,
        nodes = listOf(
            AccessibilityNodeSnapshot(
                viewIdResourceName = "com.google.android.youtube:id/reel_recycler",
                className = "androidx.recyclerview.widget.RecyclerView",
                isScrollable = true,
                isFullScreenBounds = true
            ),
            AccessibilityNodeSnapshot(viewIdResourceName = "com.google.android.youtube:id/reel_player_page_container"),
            AccessibilityNodeSnapshot(contentDescription = "Shorts", isSelected = true),
            AccessibilityNodeSnapshot(contentDescription = "Remix"),
            AccessibilityNodeSnapshot(contentDescription = "Like this video")
        )
    )

    private fun buildLocalMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(TimeZone.getDefault()).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private class FakeClockProvider(
        initialWallMillis: Long,
        initialElapsedMillis: Long
    ) : ClockProvider {
        private var wallMs: Long = initialWallMillis
        private var elapsedMs: Long = initialElapsedMillis
        private val helper = SystemClockProvider()

        fun advanceMinutes(minutes: Int) {
            val delta = minutes * 60_000L
            wallMs += delta
            elapsedMs += delta
        }

        fun setWallTime(newWallMillis: Long) {
            wallMs = newWallMillis
        }

        fun simulateReboot(wallTimeElapsedDuringBootMillis: Long) {
            wallMs += wallTimeElapsedDuringBootMillis
            elapsedMs = 5_000L
        }

        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun currentTimeMillis(): Long = wallMs
        override fun localDateKey(wallTimeMillis: Long): String = helper.localDateKey(wallTimeMillis)
        override fun nextLocalDateKey(wallTimeMillis: Long): String = helper.nextLocalDateKey(wallTimeMillis)
        override fun millisUntilNextMidnight(wallTimeMillis: Long): Long = helper.millisUntilNextMidnight(wallTimeMillis)
        override fun recentDateKeys(days: Int, wallTimeMillis: Long): List<String> = helper.recentDateKeys(days, wallTimeMillis)
    }

    private class FakePackageDiscoverySource(
        private val initialApps: MutableList<InstalledAppInfo>
    ) : PackageDiscoverySource {
        fun addInstalledApp(info: InstalledAppInfo) {
            initialApps.add(info)
        }

        override fun discoverLaunchableApps(): List<InstalledAppInfo> = initialApps.toList()
        override fun resolveAppInfo(packageName: String): InstalledAppInfo? =
            initialApps.firstOrNull { it.packageName == packageName }
        override fun getEssentialPackages(): Set<String> =
            initialApps.filter { it.isEssential }.map { it.packageName }.toSet()
    }

    private class FakePermissionChecker(initial: PermissionStatus) : PermissionChecker {
        private val state = MutableStateFlow(initial)
        override val permissionStatus: StateFlow<PermissionStatus> = state
        fun setStatus(status: PermissionStatus) {
            state.value = status
        }
        override fun refresh(): PermissionStatus = state.value
    }

    private class FakeUsageStatsDataSource : UsageStatsDataSource {
        var totals: Map<String, Long> = emptyMap()
        override fun queryTodayForegroundUsageMillis(): Map<String, Long> = totals
    }

    private class InMemoryFocusGuardDao : FocusGuardDao {
        private val rulesFlow = MutableStateFlow<Map<String, AppRuleEntity>>(emptyMap())
        private val dailyUsageFlow = MutableStateFlow<Map<Pair<String, String>, DailyAppUsageEntity>>(emptyMap())
        private val shortFormFlow = MutableStateFlow<Map<String, ShortFormDailyEntity>>(emptyMap())
        private val eventsFlow = MutableStateFlow<List<SessionEventEntity>>(emptyList())
        private var nextEventId = 1L

        override fun observeInstalledAppRules(): Flow<List<AppRuleEntity>> =
            rulesFlow.map { map -> map.values.filter { it.isInstalled }.sortedBy { it.appName.lowercase() } }

        override suspend fun getAllAppRules(): List<AppRuleEntity> =
            rulesFlow.value.values.sortedBy { it.appName.lowercase() }

        override suspend fun getAppRule(packageName: String): AppRuleEntity? = rulesFlow.value[packageName]

        override suspend fun upsertAppRule(rule: AppRuleEntity) {
            rulesFlow.value = rulesFlow.value + (rule.packageName to rule)
        }

        override suspend fun upsertAppRules(rules: List<AppRuleEntity>) {
            val mutable = rulesFlow.value.toMutableMap()
            rules.forEach { mutable[it.packageName] = it }
            rulesFlow.value = mutable
        }

        override suspend fun markAppUninstalled(packageName: String, updatedAt: Long) {
            val existing = rulesFlow.value[packageName] ?: return
            rulesFlow.value = rulesFlow.value + (packageName to existing.copy(isInstalled = false, updatedAtMillis = updatedAt))
        }

        override suspend fun updateNonCustomDefaultLimits(defaultLimit: Int, updatedAt: Long) {
            rulesFlow.value = rulesFlow.value.mapValues { (_, rule) ->
                if (!rule.hasCustomLimit && !rule.isEssential) {
                    rule.copy(dailyLimitMinutes = defaultLimit, updatedAtMillis = updatedAt)
                } else {
                    rule
                }
            }
        }

        override suspend fun applyDuePendingAppLimits(todayDateKey: String, updatedAt: Long) {
            rulesFlow.value = rulesFlow.value.mapValues { (_, rule) ->
                if (rule.pendingDailyLimitMinutes != null &&
                    rule.pendingEffectiveDate != null &&
                    rule.pendingEffectiveDate <= todayDateKey
                ) {
                    rule.copy(
                        dailyLimitMinutes = rule.pendingDailyLimitMinutes,
                        pendingDailyLimitMinutes = null,
                        pendingEffectiveDate = null,
                        updatedAtMillis = updatedAt
                    )
                } else {
                    rule
                }
            }
        }

        override fun observeDailyUsage(dateKey: String): Flow<List<DailyAppUsageEntity>> =
            dailyUsageFlow.map { map -> map.values.filter { it.dateKey == dateKey }.sortedByDescending { it.usageMillis } }

        override fun observeUsageForDates(dateKeys: List<String>): Flow<List<DailyAppUsageEntity>> =
            dailyUsageFlow.map { map -> map.values.filter { it.dateKey in dateKeys } }

        override suspend fun getDailyUsageList(dateKey: String): List<DailyAppUsageEntity> =
            dailyUsageFlow.value.values.filter { it.dateKey == dateKey }

        override suspend fun getDailyAppUsage(dateKey: String, packageName: String): DailyAppUsageEntity? =
            dailyUsageFlow.value[dateKey to packageName]

        override suspend fun upsertDailyAppUsage(usage: DailyAppUsageEntity) {
            dailyUsageFlow.value = dailyUsageFlow.value + ((usage.dateKey to usage.packageName) to usage)
        }

        override suspend fun resetOtherContinuousSessions(dateKey: String, activePackage: String) {
            dailyUsageFlow.value = dailyUsageFlow.value.mapValues { (key, usage) ->
                if (key.first == dateKey && key.second != activePackage) {
                    usage.copy(continuousSessionMillis = 0L)
                } else {
                    usage
                }
            }
        }

        override fun observeShortFormDaily(dateKey: String): Flow<ShortFormDailyEntity?> =
            shortFormFlow.map { it[dateKey] }

        override fun observeShortFormForDates(dateKeys: List<String>): Flow<List<ShortFormDailyEntity>> =
            shortFormFlow.map { map -> dateKeys.mapNotNull { map[it] } }

        override suspend fun getShortFormDaily(dateKey: String): ShortFormDailyEntity? =
            shortFormFlow.value[dateKey]

        override suspend fun getLatestShortFormDaily(): ShortFormDailyEntity? =
            shortFormFlow.value.entries.maxByOrNull { it.key }?.value

        override suspend fun upsertShortFormDaily(entity: ShortFormDailyEntity) {
            shortFormFlow.value = shortFormFlow.value + (entity.dateKey to entity)
        }

        override suspend fun insertSessionEvent(event: SessionEventEntity) {
            eventsFlow.value = eventsFlow.value + event.copy(id = nextEventId++)
        }

        override fun observeSessionEventsForDates(dateKeys: List<String>): Flow<List<SessionEventEntity>> =
            eventsFlow.map { list -> list.filter { it.dateKey in dateKeys }.sortedByDescending { it.timestampWallMillis } }

        override suspend fun getSessionEvents(dateKey: String): List<SessionEventEntity> =
            eventsFlow.value.filter { it.dateKey == dateKey }.sortedByDescending { it.timestampWallMillis }
    }
}
