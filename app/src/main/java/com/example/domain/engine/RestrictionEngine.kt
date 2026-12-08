package com.example.domain.engine

import com.example.core.time.ClockProvider
import com.example.data.preferences.FocusGuardSettings
import com.example.domain.detection.ContentDetectionResult
import com.example.domain.detection.ContentDetectionState
import com.example.domain.detection.ShortFormPlatform
import com.example.domain.permissions.PermissionStatus

/**
 * Deterministic restriction state machine.
 * Priority order:
 * 1. PROTECTION_DISABLED (missing required permissions)
 * 2. IDLE (no active app, screen off, essential system app, or user-exempt app)
 * 3. DAILY_LIMIT_REACHED (strict priority over short-form and reminder states)
 * 4. SHORT_FORM_BLOCKED (limit reached or reopen attempt during cooldown)
 * 5. SHORT_FORM_WARNING (first warning or final warning)
 * 6. REMINDER_REQUIRED (periodic continuous usage reminder; allows continued usage)
 * 7. ACTIVE (monitored app within allowance)
 */
class RestrictionEngine(
    private val clock: ClockProvider
) {
    private var cooldownReopenAttempts: Int = 0

    fun evaluate(
        permissionStatus: PermissionStatus,
        isInteractive: Boolean,
        activePackage: String?,
        detectionResult: ContentDetectionResult?,
        tickOutcome: SessionTickOutcome,
        settings: FocusGuardSettings
    ): EngineEvaluationResult {
        if (!permissionStatus.isProtectionReady) {
            return EngineEvaluationResult(
                state = RestrictionState.PROTECTION_DISABLED,
                action = EnforcementAction.ShowProtectionDisabledWarning(
                    missingPermissions = permissionStatus.missingRequiredPermissions
                ),
                nextCheckDelayMillis = null
            )
        }

        val rule = tickOutcome.appRule
        val usage = tickOutcome.appUsage
        if (!isInteractive || activePackage == null || rule == null || rule.isEssential || rule.isExempt || usage == null) {
            cooldownReopenAttempts = 0
            return EngineEvaluationResult(
                state = RestrictionState.IDLE,
                action = EnforcementAction.None,
                nextCheckDelayMillis = null
            )
        }

        val effectiveDailyMinutes = settings.effectiveDailyLimitMinutes(rule.dailyLimitMinutes)
        val effectiveReminderMinutes = settings.effectiveReminderIntervalMinutes
        val effectiveShortFormMinutes = settings.effectiveShortFormSessionLimitMinutes
        val effectiveBreakMinutes = settings.effectiveMandatoryBreakMinutes

        val dailyLimitMs = effectiveDailyMinutes * 60_000L
        val shortFormLimitMs = effectiveShortFormMinutes * 60_000L
        val warning1ThresholdMs = settings.effectiveShortFormFirstWarningMillis
        val warning2ThresholdMs = settings.effectiveShortFormFinalWarningMillis
        val nowWall = clock.currentTimeMillis()

        // Priority 1 (among active limits): Daily Limit Reached
        if (tickOutcome.isDailyLimitReached || usage.usageMillis >= dailyLimitMs) {
            return EngineEvaluationResult(
                state = RestrictionState.DAILY_LIMIT_REACHED,
                action = EnforcementAction.EnforceDailyLimitBlock(
                    packageName = rule.packageName,
                    appName = rule.appName,
                    usedMinutes = (usage.usageMillis / 60_000L).toInt(),
                    limitMinutes = effectiveDailyMinutes,
                    millisUntilMidnight = clock.millisUntilNextMidnight(nowWall)
                ),
                nextCheckDelayMillis = clock.millisUntilNextMidnight(nowWall)
            )
        }

        val isShortFormDetected = detectionResult?.state == ContentDetectionState.SHORT_FORM_CONTENT &&
            detectionResult.platform != ShortFormPlatform.NONE

        // Priority 2: Short-Form Video Restriction (ONLY when SHORT_FORM_CONTENT is confirmed; never on UNKNOWN_CONTENT)
        if (isShortFormDetected) {
            val platform = detectionResult!!.platform
            val sf = tickOutcome.shortForm

            if (tickOutcome.newlyBlockedShortForm || tickOutcome.isShortFormInCooldown || sf.sharedSessionMillis >= shortFormLimitMs) {
                cooldownReopenAttempts = if (tickOutcome.newlyBlockedShortForm) 1 else cooldownReopenAttempts + 1
                val cooldownRemaining = tickOutcome.cooldownRemainingMillis
                    .takeIf { it > 0L }
                    ?: (effectiveBreakMinutes * 60_000L)
                return EngineEvaluationResult(
                    state = RestrictionState.SHORT_FORM_BLOCKED,
                    action = EnforcementAction.EnforceShortFormBlock(
                        packageName = rule.packageName,
                        platform = platform,
                        sessionMinutesUsed = (sf.sharedSessionMillis / 60_000L).toInt()
                            .coerceAtLeast(effectiveShortFormMinutes),
                        cooldownRemainingMillis = cooldownRemaining,
                        attemptCountDuringCooldown = cooldownReopenAttempts
                    ),
                    nextCheckDelayMillis = cooldownRemaining
                )
            }

            cooldownReopenAttempts = 0

            if (tickOutcome.triggeredWarning14) {
                val elapsedMin = (sf.sharedSessionMillis / 60_000L).toInt().coerceAtLeast(1)
                val remainingMin = (effectiveShortFormMinutes - elapsedMin).coerceAtLeast(1)
                return EngineEvaluationResult(
                    state = RestrictionState.SHORT_FORM_WARNING,
                    action = EnforcementAction.ShowShortFormWarning(
                        packageName = rule.packageName,
                        platform = platform,
                        elapsedMinutes = elapsedMin,
                        remainingMinutes = remainingMin,
                        isFinalWarning = true
                    ),
                    nextCheckDelayMillis = computeNextBoundaryDelayMs(
                        usageMillis = usage.usageMillis,
                        continuousMillis = usage.continuousSessionMillis,
                        dailyLimitMs = dailyLimitMs,
                        reminderIntervalMs = effectiveReminderMinutes * 60_000L,
                        isShortForm = true,
                        sharedShortFormMs = sf.sharedSessionMillis,
                        shortFormLimitMs = shortFormLimitMs,
                        warning1ThresholdMs = warning1ThresholdMs,
                        warning2ThresholdMs = warning2ThresholdMs,
                        warning13Shown = sf.warning13Shown,
                        warning14Shown = sf.warning14Shown
                    )
                )
            }

            if (tickOutcome.triggeredWarning13) {
                val elapsedMin = (sf.sharedSessionMillis / 60_000L).toInt().coerceAtLeast(1)
                val remainingMin = (effectiveShortFormMinutes - elapsedMin).coerceAtLeast(1)
                return EngineEvaluationResult(
                    state = RestrictionState.SHORT_FORM_WARNING,
                    action = EnforcementAction.ShowShortFormWarning(
                        packageName = rule.packageName,
                        platform = platform,
                        elapsedMinutes = elapsedMin,
                        remainingMinutes = remainingMin,
                        isFinalWarning = false
                    ),
                    nextCheckDelayMillis = computeNextBoundaryDelayMs(
                        usageMillis = usage.usageMillis,
                        continuousMillis = usage.continuousSessionMillis,
                        dailyLimitMs = dailyLimitMs,
                        reminderIntervalMs = effectiveReminderMinutes * 60_000L,
                        isShortForm = true,
                        sharedShortFormMs = sf.sharedSessionMillis,
                        shortFormLimitMs = shortFormLimitMs,
                        warning1ThresholdMs = warning1ThresholdMs,
                        warning2ThresholdMs = warning2ThresholdMs,
                        warning13Shown = sf.warning13Shown,
                        warning14Shown = sf.warning14Shown
                    )
                )
            }
        } else {
            cooldownReopenAttempts = 0
        }

        val nextDelay = computeNextBoundaryDelayMs(
            usageMillis = usage.usageMillis,
            continuousMillis = usage.continuousSessionMillis,
            dailyLimitMs = dailyLimitMs,
            reminderIntervalMs = effectiveReminderMinutes * 60_000L,
            isShortForm = isShortFormDetected,
            sharedShortFormMs = tickOutcome.shortForm.sharedSessionMillis,
            shortFormLimitMs = shortFormLimitMs,
            warning1ThresholdMs = warning1ThresholdMs,
            warning2ThresholdMs = warning2ThresholdMs,
            warning13Shown = tickOutcome.shortForm.warning13Shown,
            warning14Shown = tickOutcome.shortForm.warning14Shown
        )

        // Priority 3: Continuous Usage Reminder (allows continued usage)
        if (tickOutcome.crossedReminderMilestoneMinutes != null) {
            return EngineEvaluationResult(
                state = RestrictionState.REMINDER_REQUIRED,
                action = EnforcementAction.ShowContinuousReminder(
                    packageName = rule.packageName,
                    appName = rule.appName,
                    continuousMinutes = tickOutcome.crossedReminderMilestoneMinutes,
                    dailyUsedMinutes = (usage.usageMillis / 60_000L).toInt(),
                    dailyLimitMinutes = effectiveDailyMinutes
                ),
                nextCheckDelayMillis = nextDelay
            )
        }

        return EngineEvaluationResult(
            state = RestrictionState.ACTIVE,
            action = EnforcementAction.None,
            nextCheckDelayMillis = nextDelay
        )
    }

    private fun computeNextBoundaryDelayMs(
        usageMillis: Long,
        continuousMillis: Long,
        dailyLimitMs: Long,
        reminderIntervalMs: Long,
        isShortForm: Boolean,
        sharedShortFormMs: Long,
        shortFormLimitMs: Long,
        warning1ThresholdMs: Long,
        warning2ThresholdMs: Long,
        warning13Shown: Boolean,
        warning14Shown: Boolean
    ): Long {
        val candidates = mutableListOf<Long>()

        val remainingDaily = (dailyLimitMs - usageMillis).coerceAtLeast(1_000L)
        candidates.add(remainingDaily)

        if (reminderIntervalMs > 0L) {
            val remainder = continuousMillis % reminderIntervalMs
            val untilReminder = (reminderIntervalMs - remainder).coerceAtLeast(1_000L)
            candidates.add(untilReminder)
        }

        if (isShortForm) {
            if (!warning13Shown && sharedShortFormMs < warning1ThresholdMs) {
                candidates.add((warning1ThresholdMs - sharedShortFormMs).coerceAtLeast(1_000L))
            }
            if (!warning14Shown && sharedShortFormMs < warning2ThresholdMs) {
                candidates.add((warning2ThresholdMs - sharedShortFormMs).coerceAtLeast(1_000L))
            }
            candidates.add((shortFormLimitMs - sharedShortFormMs).coerceAtLeast(1_000L))
        }

        return candidates.minOrNull()?.coerceAtLeast(1_000L) ?: 60_000L
    }
}
