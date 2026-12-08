package com.example.domain.analytics

import com.example.core.time.ClockProvider
import com.example.data.local.AppRuleEntity
import com.example.data.local.DailyAppUsageEntity
import com.example.data.local.SessionEventEntity
import com.example.data.local.SessionEventTypes
import com.example.data.local.ShortFormDailyEntity
import com.example.data.repository.UsageRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.text.SimpleDateFormat
import java.util.Locale

data class DailyTrendPoint(
    val dateKey: String,
    val dayLabel: String,
    val totalScreenMillis: Long,
    val shortFormMillis: Long
)

data class AppUsageDistributionItem(
    val packageName: String,
    val appName: String,
    val usageMillis: Long,
    val shareFraction: Float
)

data class AnalyticsSummary(
    val todayDateKey: String = "",
    val dailyScreenTimeMillis: Long = 0L,
    val weeklyScreenTimeMillis: Long = 0L,
    val todayReelsMillis: Long = 0L,
    val todayShortsMillis: Long = 0L,
    val weeklyReelsMillis: Long = 0L,
    val weeklyShortsMillis: Long = 0L,
    val weeklyTrend: List<DailyTrendPoint> = emptyList(),
    val appDistribution: List<AppUsageDistributionItem> = emptyList(),
    val averageSessionMillis: Long = 0L,
    val dailyLimitViolationsCount: Int = 0,
    val shortFormRestrictionsCount: Int = 0,
    val completedBreaksCount: Int = 0
)

/**
 * Computes analytics strictly from real recorded Room usage & session events.
 * Never fabricates or mocks historical usage data.
 */
class AnalyticsEngine(
    private val repository: UsageRepository,
    private val clock: ClockProvider
) {
    fun observeWeeklyAnalytics(): Flow<AnalyticsSummary> {
        val dateKeys = clock.recentDateKeys(days = 7)
        val todayKey = dateKeys.last()

        return combine(
            repository.installedAppRulesFlow,
            repository.observeUsageForDates(dateKeys),
            repository.observeShortFormForDates(dateKeys),
            repository.observeSessionEventsForDates(dateKeys)
        ) { rules, usageRecords, shortFormRecords, events ->
            computeSummary(
                todayKey = todayKey,
                dateKeys = dateKeys,
                rules = rules,
                usageRecords = usageRecords,
                shortFormRecords = shortFormRecords,
                events = events
            )
        }
    }

    fun computeSummary(
        todayKey: String,
        dateKeys: List<String>,
        rules: List<AppRuleEntity>,
        usageRecords: List<DailyAppUsageEntity>,
        shortFormRecords: List<ShortFormDailyEntity>,
        events: List<SessionEventEntity>
    ): AnalyticsSummary {
        val appNames = rules.associate { it.packageName to it.appName }
        val usageByDate = usageRecords.groupBy { it.dateKey }
        val sfByDate = shortFormRecords.associateBy { it.dateKey }

        val trend = dateKeys.map { key ->
            val dayTotal = usageByDate[key]?.sumOf { it.usageMillis } ?: 0L
            val sfTotal = sfByDate[key]?.totalShortFormMillis ?: 0L
            DailyTrendPoint(
                dateKey = key,
                dayLabel = shortDayLabel(key),
                totalScreenMillis = dayTotal,
                shortFormMillis = sfTotal
            )
        }

        val todayUsageList = usageByDate[todayKey].orEmpty()
        val todayScreenMillis = todayUsageList.sumOf { it.usageMillis }
        val weeklyScreenMillis = usageRecords.sumOf { it.usageMillis }

        val todaySf = sfByDate[todayKey]
        val weeklyReels = shortFormRecords.sumOf { it.reelsUsageMillis }
        val weeklyShorts = shortFormRecords.sumOf { it.shortsUsageMillis }

        // Distribution across the 7-day window (or today if only today exists)
        val totalsByPkg = usageRecords
            .groupBy { it.packageName }
            .mapValues { (_, rows) -> rows.sumOf { it.usageMillis } }
            .filterValues { it > 0L }
            .entries
            .sortedByDescending { it.value }

        val distributionTotal = totalsByPkg.sumOf { it.value }.coerceAtLeast(1L)
        val distribution = totalsByPkg.take(8).map { (pkg, ms) ->
            AppUsageDistributionItem(
                packageName = pkg,
                appName = appNames[pkg] ?: pkg.substringAfterLast('.'),
                usageMillis = ms,
                shareFraction = (ms.toFloat() / distributionTotal.toFloat()).coerceIn(0f, 1f)
            )
        }

        val appSessions = events.filter {
            it.eventType == SessionEventTypes.APP_SESSION && it.durationMillis > 0L
        }
        val averageSessionMillis = if (appSessions.isNotEmpty()) {
            appSessions.sumOf { it.durationMillis } / appSessions.size
        } else {
            0L
        }

        val dailyLimitViolations = events.count { it.eventType == SessionEventTypes.DAILY_LIMIT_BLOCKED }
        val shortFormRestrictions = shortFormRecords.sumOf { it.restrictionsTriggeredCount }
        val completedBreaks = shortFormRecords.sumOf { it.completedBreaksCount }

        return AnalyticsSummary(
            todayDateKey = todayKey,
            dailyScreenTimeMillis = todayScreenMillis,
            weeklyScreenTimeMillis = weeklyScreenMillis,
            todayReelsMillis = todaySf?.reelsUsageMillis ?: 0L,
            todayShortsMillis = todaySf?.shortsUsageMillis ?: 0L,
            weeklyReelsMillis = weeklyReels,
            weeklyShortsMillis = weeklyShorts,
            weeklyTrend = trend,
            appDistribution = distribution,
            averageSessionMillis = averageSessionMillis,
            dailyLimitViolationsCount = dailyLimitViolations,
            shortFormRestrictionsCount = shortFormRestrictions,
            completedBreaksCount = completedBreaks
        )
    }

    private fun shortDayLabel(dateKey: String): String {
        return runCatching {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val formatter = SimpleDateFormat("EEE", Locale.getDefault())
            val date = parser.parse(dateKey)
            if (date != null) formatter.format(date) else dateKey.takeLast(2)
        }.getOrDefault(dateKey.takeLast(2))
    }
}
