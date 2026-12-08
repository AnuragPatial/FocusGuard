package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.FocusGuardApplication
import com.example.domain.detection.AccessibilityNodeSnapshot
import com.example.domain.detection.ContentDetectionState
import com.example.domain.detection.ShortFormPackages
import com.example.domain.detection.ShortFormPlatform
import com.example.domain.detection.WindowHierarchySnapshot
import com.example.domain.engine.EnforcementAction
import com.example.domain.engine.EngineEvaluationResult
import com.example.ui.restriction.RestrictionActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Native event-driven AccessibilityService enforcing daily app limits, 15-minute reminders,
 * and shared Instagram Reels / YouTube Shorts restrictions.
 *
 * Privacy guarantee: inspects only minimal view metadata (resource IDs, class names,
 * navigation selection state, short content descriptions). Never reads text/messages/passwords
 * and never persists raw AccessibilityNodeInfo data.
 */
class FocusGuardAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var scheduledCheckJob: Job? = null
    private var shortFormExitVerifyJob: Job? = null
    private var overlayController: AccessibilityOverlayController? = null

    private var lastContentEventElapsedMs: Long = 0L
    private var lastEnforcedBlockElapsedMs: Long = 0L

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val container = (application as? FocusGuardApplication)?.container ?: return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    scheduledCheckJob?.cancel()
                    overlayController?.dismissBanner()
                    serviceScope.launch {
                        container.usageMonitoringEngine.onScreenInteractiveChanged(false)
                    }
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    serviceScope.launch {
                        val result = container.usageMonitoringEngine.onScreenInteractiveChanged(true)
                        handleEvaluation(result)
                    }
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isRunning.value = true
        overlayController = AccessibilityOverlayController(this)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenStateReceiver, filter)
        }

        val container = (application as? FocusGuardApplication)?.container ?: return
        MidnightResetScheduler.scheduleNextMidnightReset(this, container.clock)
        container.notificationManager.clearProtectionDisabledAlert()

        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val interactive = powerManager?.isInteractive ?: true

        serviceScope.launch {
            container.usageMonitoringEngine.initialize()
            container.usageMonitoringEngine.onScreenInteractiveChanged(interactive)
            val result = container.usageMonitoringEngine.onPermissionsChanged()
            handleEvaluation(result)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val container = (application as? FocusGuardApplication)?.container ?: return
        val eventType = event.eventType

        val nowElapsed = container.clock.elapsedRealtimeMs()
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val pkg = event.packageName?.toString()
            // Only inspect content changes for short-form target apps, throttled for battery efficiency
            if (pkg !in ShortFormPackages.ALL) return
            if (nowElapsed - lastContentEventElapsedMs < CONTENT_CHANGE_DEBOUNCE_MS) return
            lastContentEventElapsedMs = nowElapsed
        }

        val snapshot = captureMinimalSnapshot(event) ?: return
        serviceScope.launch {
            val evaluation = container.usageMonitoringEngine.onWindowHierarchyObserved(snapshot)
            handleEvaluation(evaluation)
        }
    }

    override fun onInterrupt() {
        overlayController?.dismissBanner()
    }

    override fun onDestroy() {
        _isRunning.value = false
        scheduledCheckJob?.cancel()
        shortFormExitVerifyJob?.cancel()
        overlayController?.dismissBanner()
        runCatching { unregisterReceiver(screenStateReceiver) }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun captureMinimalSnapshot(event: AccessibilityEvent): WindowHierarchySnapshot? {
        val root = runCatching { rootInActiveWindow }.getOrNull()
        val rootPkg = root?.packageName?.toString()
        val eventPkg = event.packageName?.toString()
        val targetPkg = rootPkg ?: eventPkg ?: return null

        // Ignore our own overlay / restriction activity transitions from resetting app detection prematurely
        if (targetPkg == packageName) {
            return WindowHierarchySnapshot(
                packageName = targetPkg,
                windowClassName = event.className?.toString(),
                windowType = AccessibilityWindowInfo.TYPE_APPLICATION,
                isWindowActive = true,
                nodeReadSucceeded = true,
                nodes = emptyList(),
                eventType = event.eventType
            )
        }

        val shouldInspectHierarchy = targetPkg in ShortFormPackages.ALL
        if (!shouldInspectHierarchy) {
            return WindowHierarchySnapshot(
                packageName = targetPkg,
                windowClassName = event.className?.toString(),
                windowType = AccessibilityWindowInfo.TYPE_APPLICATION,
                isWindowActive = true,
                nodeReadSucceeded = true,
                nodes = emptyList(),
                eventType = event.eventType
            )
        }

        if (root == null) {
            return WindowHierarchySnapshot(
                packageName = targetPkg,
                windowClassName = event.className?.toString(),
                windowType = AccessibilityWindowInfo.TYPE_APPLICATION,
                isWindowActive = true,
                nodeReadSucceeded = false,
                nodes = emptyList(),
                eventType = event.eventType
            )
        }

        val displayMetrics = resources.displayMetrics
        val minFullScreenW = (displayMetrics.widthPixels * 0.80f).toInt()
        val minFullScreenH = (displayMetrics.heightPixels * 0.65f).toInt()

        val snapshots = ArrayList<AccessibilityNodeSnapshot>(64)
        collectMinimalMetadata(
            node = root,
            depth = 0,
            minFullScreenW = minFullScreenW,
            minFullScreenH = minFullScreenH,
            out = snapshots
        )

        return WindowHierarchySnapshot(
            packageName = targetPkg,
            windowClassName = event.className?.toString(),
            windowType = AccessibilityWindowInfo.TYPE_APPLICATION,
            isWindowActive = true,
            nodeReadSucceeded = snapshots.isNotEmpty(),
            nodes = snapshots,
            eventType = event.eventType
        )
    }

    /**
     * Collects ONLY non-personal structural UI metadata (resource ID, class, selection, scrollability,
     * and short control content descriptions). Intentionally ignores node.text so messages,
     * passwords, and personal content are never read.
     */
    private fun collectMinimalMetadata(
        node: AccessibilityNodeInfo,
        depth: Int,
        minFullScreenW: Int,
        minFullScreenH: Int,
        out: MutableList<AccessibilityNodeSnapshot>
    ) {
        if (depth > MAX_TRAVERSAL_DEPTH || out.size >= MAX_SAMPLED_NODES) return

        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        val isFullScreen = bounds.width() >= minFullScreenW && bounds.height() >= minFullScreenH

        val safeDesc = sanitizeStructuralDescription(node.contentDescription?.toString())

        val viewId = node.viewIdResourceName
        val className = node.className?.toString()
        val isSelected = node.isSelected
        val isScrollable = node.isScrollable
        val isVisible = node.isVisibleToUser

        if (viewId != null || safeDesc != null || isSelected || isScrollable || isFullScreen) {
            out.add(
                AccessibilityNodeSnapshot(
                    viewIdResourceName = viewId,
                    className = className,
                    contentDescription = safeDesc,
                    isSelected = isSelected,
                    isScrollable = isScrollable,
                    isVisibleToUser = isVisible,
                    isFullScreenBounds = isFullScreen,
                    depth = depth
                )
            )
        }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            if (out.size >= MAX_SAMPLED_NODES) break
            val child = node.getChild(i) ?: continue
            collectMinimalMetadata(child, depth + 1, minFullScreenW, minFullScreenH, out)
        }
    }

    private suspend fun handleEvaluation(result: EngineEvaluationResult) {
        val container = (application as? FocusGuardApplication)?.container ?: return
        val settings = container.repository.getSettings()
        val nowElapsed = container.clock.elapsedRealtimeMs()

        when (val action = result.action) {
            EnforcementAction.None -> Unit

            is EnforcementAction.ShowContinuousReminder -> {
                val remaining = (action.dailyLimitMinutes - action.dailyUsedMinutes).coerceAtLeast(0)
                if (settings.remindersEnabled) {
                    overlayController?.showCompactBanner(
                        title = "${action.continuousMinutes}m continuous in ${action.appName}",
                        subtitle = "$remaining min left today — continue or take a short break",
                        tone = BannerTone.AMBER
                    )
                }
                container.notificationManager.showContinuousReminder(
                    appName = action.appName,
                    continuousMinutes = action.continuousMinutes,
                    dailyUsedMinutes = action.dailyUsedMinutes,
                    dailyLimitMinutes = action.dailyLimitMinutes,
                    settings = settings
                )
            }

            is EnforcementAction.ShowShortFormWarning -> {
                val platformName = if (action.platform == ShortFormPlatform.INSTAGRAM_REELS) {
                    "Instagram Reels"
                } else {
                    "YouTube Shorts"
                }
                val title = if (action.isFinalWarning) {
                    if (settings.developerTestModeEnabled) {
                        "Final warning · 30s left in $platformName"
                    } else {
                        "Final warning · 1 min left in $platformName"
                    }
                } else {
                    "${action.elapsedMinutes} min reached · ${action.remainingMinutes} min left"
                }
                val subtitle = if (action.isFinalWarning) {
                    "Auto-exit shortly for a ${settings.effectiveMandatoryBreakMinutes}-min mandatory break"
                } else {
                    "Shared Reels & Shorts session approaching limit"
                }
                if (settings.shortFormWarningsEnabled) {
                    overlayController?.showCompactBanner(
                        title = title,
                        subtitle = subtitle,
                        tone = BannerTone.AMBER,
                        durationMillis = 5_000L
                    )
                }
                container.notificationManager.showShortFormWarning(
                    platform = action.platform,
                    elapsedMinutes = action.elapsedMinutes,
                    remainingMinutes = action.remainingMinutes,
                    isFinalWarning = action.isFinalWarning,
                    settings = settings
                )
            }

            is EnforcementAction.EnforceShortFormBlock -> {
                if (nowElapsed - lastEnforcedBlockElapsedMs < ENFORCEMENT_COOLDOWN_MS) {
                    scheduleNextBoundary(result.nextCheckDelayMillis)
                    return
                }
                lastEnforcedBlockElapsedMs = nowElapsed

                val platformName = if (action.platform == ShortFormPlatform.INSTAGRAM_REELS) {
                    "Instagram Reels"
                } else {
                    "YouTube Shorts"
                }
                val remainingMin = ((action.cooldownRemainingMillis + 59_999L) / 60_000L).toInt().coerceAtLeast(1)

                overlayController?.showCompactBanner(
                    title = "$platformName locked · ${remainingMin}m cooldown",
                    subtitle = "Normal app browsing stays open within your daily limit",
                    tone = BannerTone.RED,
                    durationMillis = 4_500L
                )
                container.notificationManager.showShortFormBlocked(
                    platform = action.platform,
                    cooldownMinutes = remainingMin,
                    settings = settings
                )

                // Attempt to exit the short-form video interface back to normal app surface
                val backedOut = performGlobalAction(GLOBAL_ACTION_BACK)

                if (!backedOut || action.attemptCountDuringCooldown >= 2) {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    launchRestrictionScreen(
                        title = platformName,
                        reason = "Short-form video cooldown active",
                        usedMinutes = action.sessionMinutesUsed,
                        limitMinutes = settings.effectiveShortFormSessionLimitMinutes,
                        remainingLockoutMillis = action.cooldownRemainingMillis,
                        isShortFormCooldown = true
                    )
                } else {
                    // Verify exit succeeded after 450ms; if still in Reels/Shorts, return Home and show lockout
                    shortFormExitVerifyJob?.cancel()
                    shortFormExitVerifyJob = serviceScope.launch {
                        delay(450L)
                        val verifyRoot = runCatching { rootInActiveWindow }.getOrNull()
                        val verifyPkg = verifyRoot?.packageName?.toString()
                        if (verifyPkg == action.packageName) {
                            val checkNodes = ArrayList<AccessibilityNodeSnapshot>(48)
                            val dm = resources.displayMetrics
                            collectMinimalMetadata(
                                node = verifyRoot,
                                depth = 0,
                                minFullScreenW = (dm.widthPixels * 0.80f).toInt(),
                                minFullScreenH = (dm.heightPixels * 0.65f).toInt(),
                                out = checkNodes
                            )
                            val checkResult = container.usageMonitoringEngine.contentDetectionEngine.analyze(
                                WindowHierarchySnapshot(
                                    packageName = verifyPkg,
                                    nodeReadSucceeded = checkNodes.isNotEmpty(),
                                    nodes = checkNodes
                                )
                            )
                            if (checkResult.state == ContentDetectionState.SHORT_FORM_CONTENT) {
                                performGlobalAction(GLOBAL_ACTION_HOME)
                                launchRestrictionScreen(
                                    title = platformName,
                                    reason = "Short-form video cooldown active",
                                    usedMinutes = action.sessionMinutesUsed,
                                    limitMinutes = settings.effectiveShortFormSessionLimitMinutes,
                                    remainingLockoutMillis = action.cooldownRemainingMillis,
                                    isShortFormCooldown = true
                                )
                            }
                        }
                    }
                }
            }

            is EnforcementAction.EnforceDailyLimitBlock -> {
                if (nowElapsed - lastEnforcedBlockElapsedMs < ENFORCEMENT_COOLDOWN_MS) {
                    scheduleNextBoundary(result.nextCheckDelayMillis)
                    return
                }
                lastEnforcedBlockElapsedMs = nowElapsed

                container.notificationManager.showDailyLimitBlocked(
                    appName = action.appName,
                    limitMinutes = action.limitMinutes,
                    settings = settings
                )
                performGlobalAction(GLOBAL_ACTION_HOME)
                launchRestrictionScreen(
                    title = action.appName,
                    reason = "Daily usage limit reached",
                    usedMinutes = action.usedMinutes,
                    limitMinutes = action.limitMinutes,
                    remainingLockoutMillis = action.millisUntilMidnight,
                    isShortFormCooldown = false
                )
            }

            is EnforcementAction.ShowProtectionDisabledWarning -> {
                container.notificationManager.showProtectionDisabled(action.missingPermissions)
            }
        }

        scheduleNextBoundary(result.nextCheckDelayMillis)
    }

    private fun scheduleNextBoundary(delayMillis: Long?) {
        scheduledCheckJob?.cancel()
        if (delayMillis == null) return
        val safeDelay = delayMillis.coerceIn(1_000L, 15 * 60_000L)
        scheduledCheckJob = serviceScope.launch {
            delay(safeDelay)
            val container = (application as? FocusGuardApplication)?.container ?: return@launch
            val result = container.usageMonitoringEngine.onScheduledBoundaryCheck()
            handleEvaluation(result)
        }
    }

    private fun launchRestrictionScreen(
        title: String,
        reason: String,
        usedMinutes: Int,
        limitMinutes: Int,
        remainingLockoutMillis: Long,
        isShortFormCooldown: Boolean
    ) {
        val intent = RestrictionActivity.createIntent(
            context = this,
            restrictedTarget = title,
            reason = reason,
            usedMinutes = usedMinutes,
            limitMinutes = limitMinutes,
            remainingMillis = remainingLockoutMillis,
            isShortFormCooldown = isShortFormCooldown
        )
        runCatching { startActivity(intent) }
    }

    companion object {
        private const val CONTENT_CHANGE_DEBOUNCE_MS = 350L
        private const val ENFORCEMENT_COOLDOWN_MS = 1_200L
        private const val MAX_TRAVERSAL_DEPTH = 12
        private const val MAX_SAMPLED_NODES = 140

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val SENSITIVE_PATTERNS = listOf(
            Regex("\\b\\d{4,}\\b"), // OTPs, PINs, account numbers
            Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}") // Email addresses
        )

        /**
         * Privacy filter for accessibility contentDescription strings.
         * Allows only short structural UI labels (<= 42 chars, single-line, no digits/emails/passwords).
         */
        fun sanitizeStructuralDescription(raw: String?): String? {
            val trimmed = raw?.trim() ?: return null
            if (trimmed.isEmpty() || trimmed.length > 42) return null
            if (trimmed.contains('\n') || trimmed.contains('\r')) return null
            if (SENSITIVE_PATTERNS.any { it.containsMatchIn(trimmed) }) return null
            return trimmed
        }
    }
}
