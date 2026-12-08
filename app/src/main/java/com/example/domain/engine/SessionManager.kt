package com.example.domain.engine

import com.example.core.time.ClockProvider
import com.example.data.local.AppRuleEntity
import com.example.data.local.DailyAppUsageEntity
import com.example.data.local.SessionContentKinds
import com.example.data.local.SessionEventEntity
import com.example.data.local.SessionEventTypes
import com.example.data.local.ShortFormDailyEntity
import com.example.data.preferences.FocusGuardSettings
import com.example.data.repository.UsageRepository
import com.example.domain.detection.ContentDetectionResult
import com.example.domain.detection.ContentDetectionState
import com.example.domain.detection.ShortFormPlatform

data class SessionTickOutcome(
    val dateKey: String,
    val appUsage: DailyAppUsageEntity?,
    val appRule: AppRuleEntity?,
    val shortForm: ShortFormDailyEntity,
    val crossedReminderMilestoneMinutes: Int?,
    val triggeredWarning13: Boolean,
    val triggeredWarning14: Boolean,
    val newlyBlockedShortForm: Boolean,
    val isShortFormInCooldown: Boolean,
    val cooldownRemainingMillis: Long,
    val newlyBlockedDailyLimit: Boolean,
    val isDailyLimitReached: Boolean
)

/**
 * Tracks active foreground sessions using monotonic elapsed time while the device is interactive.
 * Persists counters across restarts, screen locks, app switches, and midnight rollovers.
 */
class SessionManager(
    private val repository: UsageRepository,
    private val clock: ClockProvider
) {
    private var activePackage: String? = null
    private var activeDetectionState: ContentDetectionState = ContentDetectionState.NORMAL_CONTENT
    private var activeShortFormPlatform: ShortFormPlatform = ShortFormPlatform.NONE
    private var lastTickElapsedMs: Long? = null
    private var isInteractive: Boolean = true
    private var currentSessionAccumulatedMs: Long = 0L

    fun currentPackage(): String? = activePackage
    fun isScreenInteractive(): Boolean = isInteractive

    /**
     * Flushes elapsed monotonic time for the currently active package/content before any transition
     * or scheduled boundary evaluation.
     */
    suspend fun flushElapsedTime(
        settings: FocusGuardSettings,
        activeRule: AppRuleEntity?
    ): SessionTickOutcome {
        val nowElapsed = clock.elapsedRealtimeMs()
        val nowWall = clock.currentTimeMillis()
        val dateKey = clock.localDateKey(nowWall)
        repository.ensureDailyRollover(dateKey)

        val deltaMs = if (isInteractive && activePackage != null && lastTickElapsedMs != null) {
            (nowElapsed - lastTickElapsedMs!!).coerceAtLeast(0L)
        } else {
            0L
        }
        lastTickElapsedMs = if (isInteractive && activePackage != null) nowElapsed else null

        var shortForm = repository.getOrCreateShortFormDaily(dateKey)
        shortForm = evaluateBreakCompletionIfDue(shortForm, settings, nowWall, dateKey)

        val pkg = activePackage
        if (pkg == null || activeRule == null || activeRule.isEssential || activeRule.isExempt) {
            val cooldownRem = (shortForm.cooldownUntilWallMillis - nowWall).coerceAtLeast(0L)
            return SessionTickOutcome(
                dateKey = dateKey,
                appUsage = null,
                appRule = activeRule,
                shortForm = shortForm,
                crossedReminderMilestoneMinutes = null,
                triggeredWarning13 = false,
                triggeredWarning14 = false,
                newlyBlockedShortForm = false,
                isShortFormInCooldown = cooldownRem > 0L,
                cooldownRemainingMillis = cooldownRem,
                newlyBlockedDailyLimit = false,
                isDailyLimitReached = false
            )
        }

        val effectiveDailyMinutes = settings.effectiveDailyLimitMinutes(activeRule.dailyLimitMinutes)
        val effectiveReminderMinutes = settings.effectiveReminderIntervalMinutes
        val effectiveShortFormMinutes = settings.effectiveShortFormSessionLimitMinutes
        val effectiveBreakMinutes = settings.effectiveMandatoryBreakMinutes

        val dailyLimitMs = effectiveDailyMinutes * 60_000L
        val reminderIntervalMs = effectiveReminderMinutes * 60_000L
        val shortFormLimitMs = effectiveShortFormMinutes * 60_000L
        val mandatoryBreakMs = effectiveBreakMinutes * 60_000L

        var appUsage = repository.getOrCreateDailyUsage(pkg, dateKey)
        var crossedReminderMinutes: Int? = null
        var newlyBlockedDaily = false

        if (deltaMs > 0L) {
            val newDailyUsage = appUsage.usageMillis + deltaMs
            val newContinuous = appUsage.continuousSessionMillis + deltaMs
            currentSessionAccumulatedMs += deltaMs

            val currentMilestoneIndex = if (reminderIntervalMs > 0L) {
                (newContinuous / reminderIntervalMs).toInt()
            } else {
                0
            }
            val currentMilestoneMinutes = currentMilestoneIndex * effectiveReminderMinutes

            var remindersCount = appUsage.remindersSentCount
            var lastMilestone = appUsage.lastReminderMilestoneMinutes
            if (currentMilestoneMinutes > lastMilestone && currentMilestoneMinutes > 0 && newDailyUsage < dailyLimitMs) {
                crossedReminderMinutes = currentMilestoneMinutes
                lastMilestone = currentMilestoneMinutes
                remindersCount += 1
                repository.recordSessionEvent(
                    SessionEventEntity(
                        dateKey = dateKey,
                        packageName = pkg,
                        eventType = SessionEventTypes.REMINDER,
                        contentKind = currentContentKind(),
                        durationMillis = newContinuous,
                        timestampWallMillis = nowWall
                    )
                )
            }

            val wasDailyBlocked = appUsage.dailyLimitBlocked
            val nowDailyBlocked = newDailyUsage >= dailyLimitMs
            if (nowDailyBlocked && !wasDailyBlocked) {
                newlyBlockedDaily = true
                repository.recordSessionEvent(
                    SessionEventEntity(
                        dateKey = dateKey,
                        packageName = pkg,
                        eventType = SessionEventTypes.DAILY_LIMIT_BLOCKED,
                        contentKind = currentContentKind(),
                        durationMillis = newDailyUsage,
                        timestampWallMillis = nowWall
                    )
                )
            }

            appUsage = appUsage.copy(
                usageMillis = newDailyUsage,
                continuousSessionMillis = newContinuous,
                remindersSentCount = remindersCount,
                lastReminderMilestoneMinutes = lastMilestone,
                dailyLimitBlocked = nowDailyBlocked
            )
            repository.saveDailyUsage(appUsage)
        } else if (appUsage.usageMillis >= dailyLimitMs && !appUsage.dailyLimitBlocked) {
            appUsage = appUsage.copy(dailyLimitBlocked = true)
            newlyBlockedDaily = true
            repository.saveDailyUsage(appUsage)
        }

        // Handle short-form session tracking ONLY when actively detected as SHORT_FORM_CONTENT
        var triggeredWarning13 = false
        var triggeredWarning14 = false
        var newlyBlockedShortForm = false

        val cooldownRemainingBefore = (shortForm.cooldownUntilWallMillis - nowWall).coerceAtLeast(0L)
        val inShortFormNow = activeDetectionState == ContentDetectionState.SHORT_FORM_CONTENT &&
            activeShortFormPlatform != ShortFormPlatform.NONE

        if (inShortFormNow && cooldownRemainingBefore == 0L && deltaMs > 0L && appUsage.usageMillis < dailyLimitMs) {
            val newReelsMs = if (activeShortFormPlatform == ShortFormPlatform.INSTAGRAM_REELS) {
                shortForm.reelsUsageMillis + deltaMs
            } else {
                shortForm.reelsUsageMillis
            }
            val newShortsMs = if (activeShortFormPlatform == ShortFormPlatform.YOUTUBE_SHORTS) {
                shortForm.shortsUsageMillis + deltaMs
            } else {
                shortForm.shortsUsageMillis
            }
            val newSharedSessionMs = shortForm.sharedSessionMillis + deltaMs

            val warning13ThresholdMs = settings.effectiveShortFormFirstWarningMillis
            val warning14ThresholdMs = settings.effectiveShortFormFinalWarningMillis

            var w13 = shortForm.warning13Shown
            var w14 = shortForm.warning14Shown
            var cooldownUntil = shortForm.cooldownUntilWallMillis
            var restrictionsCount = shortForm.restrictionsTriggeredCount
            var reelsRestrictions = shortForm.reelsRestrictionsCount
            var shortsRestrictions = shortForm.shortsRestrictionsCount
            var pendingBreak = shortForm.pendingBreakCompletion
            var lastExitWall = shortForm.lastShortFormExitWallMillis

            if (newSharedSessionMs >= shortFormLimitMs) {
                newlyBlockedShortForm = true
                cooldownUntil = nowWall + mandatoryBreakMs
                lastExitWall = nowWall
                restrictionsCount += 1
                if (activeShortFormPlatform == ShortFormPlatform.INSTAGRAM_REELS) {
                    reelsRestrictions += 1
                } else {
                    shortsRestrictions += 1
                }
                pendingBreak = true
                w13 = true
                w14 = true
                repository.recordSessionEvent(
                    SessionEventEntity(
                        dateKey = dateKey,
                        packageName = pkg,
                        eventType = SessionEventTypes.SHORT_FORM_BLOCKED,
                        contentKind = currentContentKind(),
                        durationMillis = newSharedSessionMs,
                        timestampWallMillis = nowWall
                    )
                )
            } else {
                if (newSharedSessionMs >= warning14ThresholdMs && !w14) {
                    w14 = true
                    w13 = true
                    triggeredWarning14 = true
                    repository.recordSessionEvent(
                        SessionEventEntity(
                            dateKey = dateKey,
                            packageName = pkg,
                            eventType = SessionEventTypes.SHORT_FORM_WARNING,
                            contentKind = currentContentKind(),
                            durationMillis = newSharedSessionMs,
                            timestampWallMillis = nowWall
                        )
                    )
                } else if (newSharedSessionMs >= warning13ThresholdMs && !w13) {
                    w13 = true
                    triggeredWarning13 = true
                    repository.recordSessionEvent(
                        SessionEventEntity(
                            dateKey = dateKey,
                            packageName = pkg,
                            eventType = SessionEventTypes.SHORT_FORM_WARNING,
                            contentKind = currentContentKind(),
                            durationMillis = newSharedSessionMs,
                            timestampWallMillis = nowWall
                        )
                    )
                }
            }

            shortForm = shortForm.copy(
                reelsUsageMillis = newReelsMs,
                shortsUsageMillis = newShortsMs,
                sharedSessionMillis = newSharedSessionMs,
                cooldownUntilWallMillis = cooldownUntil,
                lastShortFormExitWallMillis = lastExitWall,
                warning13Shown = w13,
                warning14Shown = w14,
                restrictionsTriggeredCount = restrictionsCount,
                reelsRestrictionsCount = reelsRestrictions,
                shortsRestrictionsCount = shortsRestrictions,
                pendingBreakCompletion = pendingBreak
            )
            repository.saveShortFormDaily(shortForm)
        }

        val cooldownRemaining = (shortForm.cooldownUntilWallMillis - nowWall).coerceAtLeast(0L)
        return SessionTickOutcome(
            dateKey = dateKey,
            appUsage = appUsage,
            appRule = activeRule,
            shortForm = shortForm,
            crossedReminderMilestoneMinutes = crossedReminderMinutes,
            triggeredWarning13 = triggeredWarning13,
            triggeredWarning14 = triggeredWarning14,
            newlyBlockedShortForm = newlyBlockedShortForm,
            isShortFormInCooldown = cooldownRemaining > 0L,
            cooldownRemainingMillis = cooldownRemaining,
            newlyBlockedDailyLimit = newlyBlockedDaily,
            isDailyLimitReached = appUsage.usageMillis >= dailyLimitMs
        )
    }

    /**
     * Switches foreground package or short-form content state after flushing the previous segment.
     */
    suspend fun transitionForeground(
        newPackage: String?,
        detectionResult: ContentDetectionResult?,
        settings: FocusGuardSettings,
        previousRule: AppRuleEntity?,
        newRule: AppRuleEntity?
    ): SessionTickOutcome {
        // 1. Flush elapsed time for previous package/content
        flushElapsedTime(settings, previousRule)

        val nowWall = clock.currentTimeMillis()
        val nowElapsed = clock.elapsedRealtimeMs()
        val dateKey = clock.localDateKey(nowWall)

        val previousPkg = activePackage
        val wasInShortForm = activeDetectionState == ContentDetectionState.SHORT_FORM_CONTENT &&
            activeShortFormPlatform != ShortFormPlatform.NONE

        val newState = detectionResult?.state ?: ContentDetectionState.NORMAL_CONTENT
        val newPlatform = if (newState == ContentDetectionState.SHORT_FORM_CONTENT) {
            detectionResult?.platform ?: ShortFormPlatform.NONE
        } else {
            ShortFormPlatform.NONE
        }
        val willBeInShortForm = newState == ContentDetectionState.SHORT_FORM_CONTENT &&
            newPlatform != ShortFormPlatform.NONE

        // 2. If switching away from previous package, log completed session and reset its continuous timer
        if (previousPkg != null && previousPkg != newPackage) {
            if (currentSessionAccumulatedMs >= 5_000L && previousRule != null && !previousRule.isEssential) {
                repository.recordSessionEvent(
                    SessionEventEntity(
                        dateKey = dateKey,
                        packageName = previousPkg,
                        eventType = SessionEventTypes.APP_SESSION,
                        contentKind = if (wasInShortForm) platformToKind(activeShortFormPlatform) else SessionContentKinds.NORMAL,
                        durationMillis = currentSessionAccumulatedMs,
                        timestampWallMillis = nowWall
                    )
                )
            }
            currentSessionAccumulatedMs = 0L
            val prevUsage = repository.getOrCreateDailyUsage(previousPkg, dateKey)
            if (prevUsage.continuousSessionMillis > 0L || prevUsage.lastReminderMilestoneMinutes > 0) {
                repository.saveDailyUsage(
                    prevUsage.copy(
                        continuousSessionMillis = 0L,
                        lastReminderMilestoneMinutes = 0
                    )
                )
            }
        }

        // 3. Handle short-form exit / re-entry break tracking (shared across Reels & Shorts)
        var shortForm = repository.getOrCreateShortFormDaily(dateKey)
        if (wasInShortForm && !willBeInShortForm) {
            // Left short-form content; preserve sharedSessionMillis and stamp exit time
            shortForm = shortForm.copy(lastShortFormExitWallMillis = nowWall)
            repository.saveShortFormDaily(shortForm)
        } else if (!wasInShortForm && willBeInShortForm) {
            // Entering short-form content: check if a full mandatory break (5 min) elapsed
            shortForm = evaluateBreakCompletionIfDue(shortForm, settings, nowWall, dateKey)
            // User is now actively back in short-form content, so any incomplete break window ends
            if (shortForm.lastShortFormExitWallMillis != 0L && nowWall >= shortForm.cooldownUntilWallMillis) {
                shortForm = shortForm.copy(lastShortFormExitWallMillis = 0L)
                repository.saveShortFormDaily(shortForm)
            }
        }

        activePackage = newPackage
        activeDetectionState = newState
        activeShortFormPlatform = newPlatform
        lastTickElapsedMs = if (isInteractive && newPackage != null) nowElapsed else null

        val cooldownRemaining = (shortForm.cooldownUntilWallMillis - nowWall).coerceAtLeast(0L)
        val appUsage = if (newPackage != null && newRule != null && !newRule.isEssential && !newRule.isExempt) {
            repository.getOrCreateDailyUsage(newPackage, dateKey)
        } else {
            null
        }
        val dailyLimitMs = (newRule?.let { settings.effectiveDailyLimitMinutes(it.dailyLimitMinutes) }
            ?: settings.effectiveDefaultDailyLimitMinutes) * 60_000L

        return SessionTickOutcome(
            dateKey = dateKey,
            appUsage = appUsage,
            appRule = newRule,
            shortForm = shortForm,
            crossedReminderMilestoneMinutes = null,
            triggeredWarning13 = false,
            triggeredWarning14 = false,
            newlyBlockedShortForm = false,
            isShortFormInCooldown = cooldownRemaining > 0L,
            cooldownRemainingMillis = cooldownRemaining,
            newlyBlockedDailyLimit = false,
            isDailyLimitReached = appUsage != null && appUsage.usageMillis >= dailyLimitMs
        )
    }

    suspend fun setInteractive(
        interactive: Boolean,
        settings: FocusGuardSettings,
        activeRule: AppRuleEntity?
    ) {
        if (isInteractive == interactive) return
        if (!interactive) {
            // Screen turning off: flush active usage up to this exact monotonic instant
            flushElapsedTime(settings, activeRule)
            val nowWall = clock.currentTimeMillis()
            val dateKey = clock.localDateKey(nowWall)
            if (activeDetectionState == ContentDetectionState.SHORT_FORM_CONTENT) {
                val sf = repository.getOrCreateShortFormDaily(dateKey)
                repository.saveShortFormDaily(sf.copy(lastShortFormExitWallMillis = nowWall))
            }
            if (activePackage != null && currentSessionAccumulatedMs >= 5_000L && activeRule != null && !activeRule.isEssential) {
                repository.recordSessionEvent(
                    SessionEventEntity(
                        dateKey = dateKey,
                        packageName = activePackage!!,
                        eventType = SessionEventTypes.APP_SESSION,
                        contentKind = currentContentKind(),
                        durationMillis = currentSessionAccumulatedMs,
                        timestampWallMillis = nowWall
                    )
                )
            }
            currentSessionAccumulatedMs = 0L
            activePackage?.let { pkg ->
                val usage = repository.getOrCreateDailyUsage(pkg, dateKey)
                if (usage.continuousSessionMillis > 0L) {
                    repository.saveDailyUsage(
                        usage.copy(continuousSessionMillis = 0L, lastReminderMilestoneMinutes = 0)
                    )
                }
            }
            isInteractive = false
            lastTickElapsedMs = null
        } else {
            isInteractive = true
            lastTickElapsedMs = if (activePackage != null) clock.elapsedRealtimeMs() else null
        }
    }

    suspend fun onMidnightRollover() {
        val nowWall = clock.currentTimeMillis()
        val dateKey = clock.localDateKey(nowWall)
        repository.ensureDailyRollover(dateKey)
        currentSessionAccumulatedMs = 0L
        lastTickElapsedMs = if (isInteractive && activePackage != null) clock.elapsedRealtimeMs() else null
    }

    private suspend fun evaluateBreakCompletionIfDue(
        shortForm: ShortFormDailyEntity,
        settings: FocusGuardSettings,
        nowWall: Long,
        dateKey: String
    ): ShortFormDailyEntity {
        val mandatoryBreakMs = settings.effectiveMandatoryBreakMinutes * 60_000L
        val cooldownExpired = shortForm.cooldownUntilWallMillis == 0L || nowWall >= shortForm.cooldownUntilWallMillis

        val breakElapsedSinceExit = shortForm.lastShortFormExitWallMillis > 0L &&
            (nowWall - shortForm.lastShortFormExitWallMillis) >= mandatoryBreakMs

        val cooldownJustCompleted = shortForm.pendingBreakCompletion &&
            shortForm.cooldownUntilWallMillis > 0L &&
            nowWall >= shortForm.cooldownUntilWallMillis

        if (!cooldownExpired) return shortForm

        if (cooldownJustCompleted || (breakElapsedSinceExit && shortForm.sharedSessionMillis > 0L)) {
            val completedBreaks = if (cooldownJustCompleted) {
                shortForm.completedBreaksCount + 1
            } else {
                shortForm.completedBreaksCount
            }
            if (cooldownJustCompleted) {
                repository.recordSessionEvent(
                    SessionEventEntity(
                        dateKey = dateKey,
                        packageName = activePackage ?: "short_form",
                        eventType = SessionEventTypes.BREAK_COMPLETED,
                        contentKind = SessionContentKinds.REELS,
                        durationMillis = mandatoryBreakMs,
                        timestampWallMillis = nowWall
                    )
                )
            }
            val reset = shortForm.copy(
                sharedSessionMillis = 0L,
                cooldownUntilWallMillis = 0L,
                lastShortFormExitWallMillis = 0L,
                warning13Shown = false,
                warning14Shown = false,
                completedBreaksCount = completedBreaks,
                pendingBreakCompletion = false
            )
            repository.saveShortFormDaily(reset)
            return reset
        }
        return shortForm
    }

    private fun currentContentKind(): String {
        return if (activeDetectionState == ContentDetectionState.SHORT_FORM_CONTENT) {
            platformToKind(activeShortFormPlatform)
        } else {
            SessionContentKinds.NORMAL
        }
    }

    private fun platformToKind(platform: ShortFormPlatform): String = when (platform) {
        ShortFormPlatform.INSTAGRAM_REELS -> SessionContentKinds.REELS
        ShortFormPlatform.YOUTUBE_SHORTS -> SessionContentKinds.SHORTS
        ShortFormPlatform.NONE -> SessionContentKinds.NORMAL
    }
}
