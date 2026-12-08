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
import com.example.domain.detection.AccessibilityNodeSnapshot
import com.example.domain.detection.ContentDetectionEngine
import com.example.domain.detection.ContentDetectionState
import com.example.domain.detection.DetectionFailureReason
import com.example.domain.detection.DiagnosticDetectionEntry
import com.example.domain.detection.ShortFormPackages
import com.example.domain.detection.WindowHierarchySnapshot
import com.example.domain.engine.EnforcementAction
import com.example.domain.engine.ForegroundClassification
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
import com.example.service.FocusGuardAccessibilityService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/**
 * Verifies Developer Test Mode reduced limits (2m/1m/2m/1m), structured content-detection
 * failure reasons, bounded in-memory diagnostics, offline manifest constraint, and zero
 * sensitive accessibility data persistence.
 */
class FocusGuardValidationAndPrivacyTest {

    private lateinit var clock: MutableTestClock
    private lateinit var settingsStore: InMemorySettingsStore
    private lateinit var repository: UsageRepository
    private lateinit var detectionEngine: ContentDetectionEngine
    private lateinit var monitoringEngine: UsageMonitoringEngine

    @Before
    fun setUp() = runBlocking {
        val dao = SimpleInMemoryDao()
        clock = MutableTestClock(
            wallMs = Calendar.getInstance(TimeZone.getDefault()).apply {
                set(2026, Calendar.DECEMBER, 8, 10, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis,
            elapsedMs = 10_000L
        )
        settingsStore = InMemorySettingsStore(FocusGuardSettings())
        repository = UsageRepository(dao, settingsStore, clock)
        val discovery = object : PackageDiscoverySource {
            private val apps = listOf(
                InstalledAppInfo("com.example.reader", "Reader", isEssential = false),
                InstalledAppInfo(ShortFormPackages.INSTAGRAM, "Instagram", isEssential = false),
                InstalledAppInfo(ShortFormPackages.YOUTUBE, "YouTube", isEssential = false),
                InstalledAppInfo("com.android.settings", "Settings", isEssential = true)
            )
            override fun discoverLaunchableApps(): List<InstalledAppInfo> = apps
            override fun resolveAppInfo(packageName: String): InstalledAppInfo? = apps.firstOrNull { it.packageName == packageName }
            override fun getEssentialPackages(): Set<String> = apps.filter { it.isEssential }.map { it.packageName }.toSet()
        }
        val registry = ApplicationRegistry(discovery, repository, clock)
        detectionEngine = ContentDetectionEngine(clock = clock)
        val sessionManager = SessionManager(repository, clock)
        val restrictionEngine = RestrictionEngine(clock)
        val permissions = object : PermissionChecker {
            private val s = MutableStateFlow(PermissionStatus(true, true, true))
            override val permissionStatus: StateFlow<PermissionStatus> = s
            override fun refresh(): PermissionStatus = s.value
        }
        monitoringEngine = UsageMonitoringEngine(
            repository = repository,
            applicationRegistry = registry,
            contentDetectionEngine = detectionEngine,
            sessionManager = sessionManager,
            restrictionEngine = restrictionEngine,
            permissionChecker = permissions,
            usageStatsDataSource = object : UsageStatsDataSource {
                override fun queryTodayForegroundUsageMillis(): Map<String, Long> = emptyMap()
            },
            clock = clock
        )
        monitoringEngine.initialize()
        Unit
    }

    @Test
    fun developerTestMode_enforces2mDaily1mReminder_andRestoresCustomLimitWhenDisabled() = runBlocking {
        // Set a custom production limit of 90 minutes before enabling Test Mode
        repository.updateIndividualAppLimit("com.example.reader", 90)
        assertEquals(90, repository.getAppRule("com.example.reader")?.dailyLimitMinutes)

        repository.setDeveloperTestMode(true)
        monitoringEngine.onWindowHierarchyObserved(
            WindowHierarchySnapshot(
                packageName = "com.example.reader",
                windowClassName = "com.example.reader.ReaderActivity",
                nodes = listOf(AccessibilityNodeSnapshot(viewIdResourceName = "com.example.reader:id/content"))
            )
        )
        assertTrue(monitoringEngine.engineSnapshot.value.developerTestModeActive)
        assertEquals(ForegroundClassification.MONITORED, monitoringEngine.engineSnapshot.value.activePackageClassification)

        // 1 minute -> continuous reminder
        clock.advanceSeconds(60)
        val reminder = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.REMINDER_REQUIRED, reminder.state)
        assertEquals(1, (reminder.action as EnforcementAction.ShowContinuousReminder).continuousMinutes)

        // 2 minutes -> daily limit block in Test Mode
        clock.advanceSeconds(60)
        val dailyBlock = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.DAILY_LIMIT_REACHED, dailyBlock.state)
        assertEquals(2, (dailyBlock.action as EnforcementAction.EnforceDailyLimitBlock).limitMinutes)

        // Turn off Developer Test Mode -> custom 90m limit is preserved untouched!
        repository.setDeveloperTestMode(false)
        assertEquals(90, repository.getAppRule("com.example.reader")?.dailyLimitMinutes)
        val resumed = monitoringEngine.onPermissionsChanged()
        assertEquals(RestrictionState.ACTIVE, resumed.state)
        assertFalse(monitoringEngine.engineSnapshot.value.developerTestModeActive)
    }

    @Test
    fun developerTestMode_shortFormWarnsAt60sAnd90s_blocksAt120sFor1mBreak() = runBlocking {
        repository.setDeveloperTestMode(true)

        val reels = WindowHierarchySnapshot(
            packageName = ShortFormPackages.INSTAGRAM,
            windowClassName = "com.instagram.clips.ClipsViewerActivity",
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
                )
            )
        )
        monitoringEngine.onWindowHierarchyObserved(reels)

        // 60 seconds -> first warning
        clock.advanceSeconds(60)
        val warn1 = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.SHORT_FORM_WARNING, warn1.state)
        assertFalse((warn1.action as EnforcementAction.ShowShortFormWarning).isFinalWarning)

        // 90 seconds -> final warning
        clock.advanceSeconds(30)
        val warn2 = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.SHORT_FORM_WARNING, warn2.state)
        assertTrue((warn2.action as EnforcementAction.ShowShortFormWarning).isFinalWarning)

        // Switch to YouTube Shorts at 90s so neither app hits its 2m daily cap while shared short-form hits 2m
        val shorts = WindowHierarchySnapshot(
            packageName = ShortFormPackages.YOUTUBE,
            windowClassName = "com.google.android.apps.youtube.extensions.reel.watch.activity.ReelWatchActivity",
            nodes = listOf(
                AccessibilityNodeSnapshot(
                    viewIdResourceName = "com.google.android.youtube:id/reel_recycler",
                    className = "androidx.recyclerview.widget.RecyclerView",
                    isScrollable = true,
                    isFullScreenBounds = true
                ),
                AccessibilityNodeSnapshot(contentDescription = "Shorts", isSelected = true)
            )
        )
        monitoringEngine.onWindowHierarchyObserved(shorts)

        // 30 more seconds (120s total shared short-form; 90s Instagram, 30s YouTube) -> SHORT_FORM_BLOCKED for 1m!
        clock.advanceSeconds(30)
        val blocked = monitoringEngine.onScheduledBoundaryCheck()
        assertEquals(RestrictionState.SHORT_FORM_BLOCKED, blocked.state)
        val blockAction = blocked.action as EnforcementAction.EnforceShortFormBlock
        assertEquals(60_000L, blockAction.cooldownRemainingMillis)

        // Take complete 1-minute break in Test Mode -> session resets cleanly
        monitoringEngine.onWindowHierarchyObserved(
            WindowHierarchySnapshot(
                packageName = "com.example.reader",
                nodes = listOf(AccessibilityNodeSnapshot(viewIdResourceName = "com.example.reader:id/content"))
            )
        )
        clock.advanceSeconds(60)
        monitoringEngine.onScheduledBoundaryCheck()
        val afterBreak = monitoringEngine.onWindowHierarchyObserved(shorts)
        assertEquals(RestrictionState.ACTIVE, afterBreak.state)
        assertEquals(0L, repository.getOrCreateShortFormDaily(clock.localDateKey()).sharedSessionMillis)
    }

    @Test
    fun contentDetectors_reportExactFailureReasonForEveryUnknownBranch() {
        // 1. NODE_TREE_UNAVAILABLE
        val treeMissing = detectionEngine.analyze(
            WindowHierarchySnapshot(
                packageName = ShortFormPackages.INSTAGRAM,
                nodeReadSucceeded = false,
                nodes = emptyList()
            )
        )
        assertEquals(ContentDetectionState.UNKNOWN_CONTENT, treeMissing.state)
        assertEquals(DetectionFailureReason.NODE_TREE_UNAVAILABLE, treeMissing.failureReason)
        assertEquals(DetectionFailureReason.NODE_TREE_UNAVAILABLE, detectionEngine.healthState.value.instagramFailureReason)

        // 2. NO_VISIBLE_NODES
        val invisibleOnly = detectionEngine.analyze(
            WindowHierarchySnapshot(
                packageName = ShortFormPackages.YOUTUBE,
                nodeReadSucceeded = true,
                nodes = listOf(AccessibilityNodeSnapshot(viewIdResourceName = "com.google.android.youtube:id/root", isVisibleToUser = false))
            )
        )
        assertEquals(ContentDetectionState.UNKNOWN_CONTENT, invisibleOnly.state)
        assertEquals(DetectionFailureReason.NO_VISIBLE_NODES, invisibleOnly.failureReason)

        // 3. INSUFFICIENT_SIGNALS (single signal must NOT classify as SHORT_FORM_CONTENT)
        val singleSignalOnly = detectionEngine.analyze(
            WindowHierarchySnapshot(
                packageName = ShortFormPackages.INSTAGRAM,
                nodeReadSucceeded = true,
                nodes = listOf(AccessibilityNodeSnapshot(viewIdResourceName = "com.instagram.android:id/clips_tab", isSelected = true))
            )
        )
        assertEquals(ContentDetectionState.UNKNOWN_CONTENT, singleSignalOnly.state)
        assertEquals(DetectionFailureReason.INSUFFICIENT_SIGNALS, singleSignalOnly.failureReason)

        // 4. UNRECOGNIZED_LAYOUT (0 matching Reels or normal signals)
        val unknownLayout = detectionEngine.analyze(
            WindowHierarchySnapshot(
                packageName = ShortFormPackages.YOUTUBE,
                nodeReadSucceeded = true,
                nodes = listOf(AccessibilityNodeSnapshot(viewIdResourceName = "com.google.android.youtube:id/brand_new_ui_2027"))
            )
        )
        assertEquals(ContentDetectionState.UNKNOWN_CONTENT, unknownLayout.state)
        assertEquals(DetectionFailureReason.UNRECOGNIZED_LAYOUT, unknownLayout.failureReason)

        // Trace buffer captures failures in-memory and can be cleared cleanly
        assertTrue(detectionEngine.healthState.value.recentDiagnosticEntries.size >= 4)
        detectionEngine.clearDiagnosticTrace()
        assertTrue(detectionEngine.healthState.value.recentDiagnosticEntries.isEmpty())
    }

    @Test
    fun privacyVerification_sanitizesSensitiveDescriptions_noSensitiveRoomFields_noInternetPermission() {
        // 1. Structural description sanitizer allows short UI labels and strips personal/sensitive content
        assertEquals("Reels", FocusGuardAccessibilityService.sanitizeStructuralDescription("Reels"))
        assertEquals("Shorts", FocusGuardAccessibilityService.sanitizeStructuralDescription(" Shorts "))
        assertEquals("Original audio", FocusGuardAccessibilityService.sanitizeStructuralDescription("Original audio"))
        assertNull(FocusGuardAccessibilityService.sanitizeStructuralDescription("Your login code is 482910"))
        assertNull(FocusGuardAccessibilityService.sanitizeStructuralDescription("user.private@example.com"))
        assertNull(FocusGuardAccessibilityService.sanitizeStructuralDescription("Line 1\nLine 2 message body"))
        assertNull(
            FocusGuardAccessibilityService.sanitizeStructuralDescription(
                "This is a long personal direct message that exceeds forty-two characters"
            )
        )

        // 2. Verify Room entities strictly contain ONLY non-sensitive metadata/counter fields (allowlist audit)
        val allowedRoomFieldsByClass = mapOf(
            AppRuleEntity::class.java to setOf(
                "packageName", "appName", "dailyLimitMinutes", "hasCustomLimit",
                "pendingDailyLimitMinutes", "pendingEffectiveDate", "isExempt",
                "isEssential", "isInstalled", "installedAtMillis", "updatedAtMillis"
            ),
            DailyAppUsageEntity::class.java to setOf(
                "dateKey", "packageName", "usageMillis", "continuousSessionMillis",
                "remindersSentCount", "dailyLimitBlocked", "lastReminderMilestoneMinutes",
                "reconciledUsageStatsMillis", "lastUpdatedWallMillis"
            ),
            ShortFormDailyEntity::class.java to setOf(
                "dateKey", "reelsUsageMillis", "shortsUsageMillis", "sharedSessionMillis",
                "cooldownUntilWallMillis", "lastShortFormExitWallMillis", "warning13Shown",
                "warning14Shown", "restrictionsTriggeredCount", "reelsRestrictionsCount",
                "shortsRestrictionsCount", "completedBreaksCount", "pendingBreakCompletion"
            ),
            SessionEventEntity::class.java to setOf(
                "id", "dateKey", "packageName", "eventType", "contentKind",
                "durationMillis", "timestampWallMillis"
            )
        )
        for ((clazz, allowedFields) in allowedRoomFieldsByClass) {
            val actualFields = clazz.declaredFields
                .filterNot { it.isSynthetic || java.lang.reflect.Modifier.isStatic(it.modifiers) }
                .map { it.name }
                .toSet()
            assertEquals(
                "Persisted Room entity ${clazz.simpleName} must only contain audited non-sensitive fields",
                allowedFields,
                actualFields
            )
        }

        // 3. Verify in-memory DiagnosticDetectionEntry also stores zero raw accessibility text or sensitive fields
        val forbiddenDiagnosticTokens = listOf(
            "password", "nodetext", "rawtext", "contentdescription",
            "usermessage", "chatmessage", "screenshot", "inputtext", "clipboard"
        )
        for (field in DiagnosticDetectionEntry::class.java.declaredFields.filterNot { it.isSynthetic }) {
            val lower = field.name.lowercase()
            for (forbidden in forbiddenDiagnosticTokens) {
                assertFalse(
                    "DiagnosticDetectionEntry must not contain sensitive field '${field.name}'",
                    lower.contains(forbidden)
                )
            }
        }

        // 3. Verify AndroidManifest.xml does NOT declare android.permission.INTERNET
        val manifestFile = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.exists() }
        assertTrue("AndroidManifest.xml must be readable for offline verification", manifestFile != null)
        val manifestXml = manifestFile!!.readText()
        assertFalse(
            "FocusGuard must NOT declare INTERNET permission",
            manifestXml.contains("android.permission.INTERNET")
        )
    }

    // --- Minimal test doubles ---

    private class MutableTestClock(
        private var wallMs: Long,
        private var elapsedMs: Long
    ) : ClockProvider {
        private val helper = SystemClockProvider()
        fun advanceSeconds(seconds: Long) {
            val delta = seconds * 1_000L
            wallMs += delta
            elapsedMs += delta
        }
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun currentTimeMillis(): Long = wallMs
        override fun localDateKey(wallTimeMillis: Long): String = helper.localDateKey(wallTimeMillis)
        override fun nextLocalDateKey(wallTimeMillis: Long): String = helper.nextLocalDateKey(wallTimeMillis)
        override fun millisUntilNextMidnight(wallTimeMillis: Long): Long = helper.millisUntilNextMidnight(wallTimeMillis)
        override fun recentDateKeys(days: Int, wallTimeMillis: Long): List<String> = helper.recentDateKeys(days, wallTimeMillis)
    }

    private class SimpleInMemoryDao : FocusGuardDao {
        private val rules = MutableStateFlow<Map<String, AppRuleEntity>>(emptyMap())
        private val usage = MutableStateFlow<Map<Pair<String, String>, DailyAppUsageEntity>>(emptyMap())
        private val shortForm = MutableStateFlow<Map<String, ShortFormDailyEntity>>(emptyMap())
        private val events = MutableStateFlow<List<SessionEventEntity>>(emptyList())
        private var nextId = 1L

        override fun observeInstalledAppRules(): Flow<List<AppRuleEntity>> = rules.map { it.values.filter { r -> r.isInstalled } }
        override suspend fun getAllAppRules(): List<AppRuleEntity> = rules.value.values.toList()
        override suspend fun getAppRule(packageName: String): AppRuleEntity? = rules.value[packageName]
        override suspend fun upsertAppRule(rule: AppRuleEntity) { rules.value = rules.value + (rule.packageName to rule) }
        override suspend fun upsertAppRules(rules: List<AppRuleEntity>) {
            val m = this.rules.value.toMutableMap()
            rules.forEach { m[it.packageName] = it }
            this.rules.value = m
        }
        override suspend fun markAppUninstalled(packageName: String, updatedAt: Long) {
            rules.value[packageName]?.let { rules.value = rules.value + (packageName to it.copy(isInstalled = false)) }
        }
        override suspend fun updateNonCustomDefaultLimits(defaultLimit: Int, updatedAt: Long) {
            rules.value = rules.value.mapValues { (_, r) -> if (!r.hasCustomLimit && !r.isEssential) r.copy(dailyLimitMinutes = defaultLimit) else r }
        }
        override suspend fun applyDuePendingAppLimits(todayDateKey: String, updatedAt: Long) = Unit
        override fun observeDailyUsage(dateKey: String): Flow<List<DailyAppUsageEntity>> = usage.map { it.values.filter { u -> u.dateKey == dateKey } }
        override fun observeUsageForDates(dateKeys: List<String>): Flow<List<DailyAppUsageEntity>> = usage.map { it.values.filter { u -> u.dateKey in dateKeys } }
        override suspend fun getDailyUsageList(dateKey: String): List<DailyAppUsageEntity> = usage.value.values.filter { it.dateKey == dateKey }
        override suspend fun getDailyAppUsage(dateKey: String, packageName: String): DailyAppUsageEntity? = usage.value[dateKey to packageName]
        override suspend fun upsertDailyAppUsage(usage: DailyAppUsageEntity) { this.usage.value = this.usage.value + ((usage.dateKey to usage.packageName) to usage) }
        override suspend fun resetOtherContinuousSessions(dateKey: String, activePackage: String) = Unit
        override fun observeShortFormDaily(dateKey: String): Flow<ShortFormDailyEntity?> = shortForm.map { it[dateKey] }
        override fun observeShortFormForDates(dateKeys: List<String>): Flow<List<ShortFormDailyEntity>> = shortForm.map { m -> dateKeys.mapNotNull { m[it] } }
        override suspend fun getShortFormDaily(dateKey: String): ShortFormDailyEntity? = shortForm.value[dateKey]
        override suspend fun getLatestShortFormDaily(): ShortFormDailyEntity? = shortForm.value.entries.maxByOrNull { it.key }?.value
        override suspend fun upsertShortFormDaily(entity: ShortFormDailyEntity) { shortForm.value = shortForm.value + (entity.dateKey to entity) }
        override suspend fun insertSessionEvent(event: SessionEventEntity) { events.value = events.value + event.copy(id = nextId++) }
        override fun observeSessionEventsForDates(dateKeys: List<String>): Flow<List<SessionEventEntity>> = events.map { it.filter { e -> e.dateKey in dateKeys } }
        override suspend fun getSessionEvents(dateKey: String): List<SessionEventEntity> = events.value.filter { it.dateKey == dateKey }
    }
}
