package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "app_rules")
data class AppRuleEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val dailyLimitMinutes: Int = 120,
    val hasCustomLimit: Boolean = false,
    val pendingDailyLimitMinutes: Int? = null,
    val pendingEffectiveDate: String? = null,
    val isExempt: Boolean = false,
    val isEssential: Boolean = false,
    val isInstalled: Boolean = true,
    val installedAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "daily_app_usage",
    primaryKeys = ["dateKey", "packageName"]
)
data class DailyAppUsageEntity(
    val dateKey: String,
    val packageName: String,
    val usageMillis: Long = 0L,
    val continuousSessionMillis: Long = 0L,
    val remindersSentCount: Int = 0,
    val dailyLimitBlocked: Boolean = false,
    val lastReminderMilestoneMinutes: Int = 0,
    val reconciledUsageStatsMillis: Long = 0L,
    val lastUpdatedWallMillis: Long = 0L
)

@Entity(tableName = "short_form_daily")
data class ShortFormDailyEntity(
    @PrimaryKey val dateKey: String,
    val reelsUsageMillis: Long = 0L,
    val shortsUsageMillis: Long = 0L,
    val sharedSessionMillis: Long = 0L,
    val cooldownUntilWallMillis: Long = 0L,
    val lastShortFormExitWallMillis: Long = 0L,
    val warning13Shown: Boolean = false,
    val warning14Shown: Boolean = false,
    val restrictionsTriggeredCount: Int = 0,
    val reelsRestrictionsCount: Int = 0,
    val shortsRestrictionsCount: Int = 0,
    val completedBreaksCount: Int = 0,
    val pendingBreakCompletion: Boolean = false
) {
    val totalShortFormMillis: Long
        get() = reelsUsageMillis + shortsUsageMillis
}

object SessionEventTypes {
    const val APP_SESSION = "APP_SESSION"
    const val REMINDER = "REMINDER"
    const val SHORT_FORM_WARNING = "SHORT_FORM_WARNING"
    const val SHORT_FORM_BLOCKED = "SHORT_FORM_BLOCKED"
    const val DAILY_LIMIT_BLOCKED = "DAILY_LIMIT_BLOCKED"
    const val BREAK_COMPLETED = "BREAK_COMPLETED"
}

object SessionContentKinds {
    const val NORMAL = "NORMAL"
    const val REELS = "REELS"
    const val SHORTS = "SHORTS"
}

@Entity(tableName = "session_events")
data class SessionEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dateKey: String,
    val packageName: String,
    val eventType: String,
    val contentKind: String = SessionContentKinds.NORMAL,
    val durationMillis: Long = 0L,
    val timestampWallMillis: Long = 0L
)
