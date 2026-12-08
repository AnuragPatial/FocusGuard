package com.example.domain.engine

import com.example.data.local.ShortFormDailyEntity
import com.example.domain.detection.ContentDetectionResult
import com.example.domain.detection.ShortFormPlatform
import com.example.domain.permissions.PermissionStatus

enum class RestrictionState {
    IDLE,
    ACTIVE,
    REMINDER_REQUIRED,
    SHORT_FORM_WARNING,
    SHORT_FORM_BLOCKED,
    DAILY_LIMIT_REACHED,
    PROTECTION_DISABLED
}

enum class ForegroundClassification(val label: String) {
    NONE("None"),
    ESSENTIAL("Essential (System Excluded)"),
    EXEMPT("User Exempt"),
    MONITORED("Monitored")
}

sealed interface EnforcementAction {
    data object None : EnforcementAction

    data class ShowContinuousReminder(
        val packageName: String,
        val appName: String,
        val continuousMinutes: Int,
        val dailyUsedMinutes: Int,
        val dailyLimitMinutes: Int
    ) : EnforcementAction

    data class ShowShortFormWarning(
        val packageName: String,
        val platform: ShortFormPlatform,
        val elapsedMinutes: Int,
        val remainingMinutes: Int,
        val isFinalWarning: Boolean
    ) : EnforcementAction

    data class EnforceShortFormBlock(
        val packageName: String,
        val platform: ShortFormPlatform,
        val sessionMinutesUsed: Int,
        val cooldownRemainingMillis: Long,
        val attemptCountDuringCooldown: Int
    ) : EnforcementAction

    data class EnforceDailyLimitBlock(
        val packageName: String,
        val appName: String,
        val usedMinutes: Int,
        val limitMinutes: Int,
        val millisUntilMidnight: Long
    ) : EnforcementAction

    data class ShowProtectionDisabledWarning(
        val missingPermissions: List<String>
    ) : EnforcementAction
}

data class EngineEvaluationResult(
    val state: RestrictionState,
    val action: EnforcementAction,
    val nextCheckDelayMillis: Long?
)

data class EngineSnapshot(
    val state: RestrictionState = RestrictionState.IDLE,
    val activePackageName: String? = null,
    val activeAppName: String? = null,
    val activeWindowClassName: String? = null,
    val activePackageClassification: ForegroundClassification = ForegroundClassification.NONE,
    val activeDailyUsageMillis: Long = 0L,
    val activeDailyLimitMillis: Long = 120 * 60_000L,
    val activeContinuousSessionMillis: Long = 0L,
    val shortFormDaily: ShortFormDailyEntity = ShortFormDailyEntity(dateKey = ""),
    val cooldownRemainingMillis: Long = 0L,
    val nextScheduledCheckDelayMillis: Long? = null,
    val developerTestModeActive: Boolean = false,
    val lastDetectionResult: ContentDetectionResult? = null,
    val permissionStatus: PermissionStatus = PermissionStatus(),
    val isInteractive: Boolean = true,
    val lastUpdatedWallMillis: Long = 0L
)
