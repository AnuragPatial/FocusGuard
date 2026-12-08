package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.AppIconAvatar
import com.example.ui.components.DurationFormatter
import com.example.ui.components.FocusCard
import com.example.ui.components.InteractiveUsageBarChart
import com.example.ui.components.SemanticProgressBar
import com.example.ui.theme.LocalFocusGuardColors
import com.example.ui.theme.MonoHeadline
import com.example.ui.theme.MonoLabel
import com.example.ui.theme.MonoTitle
import com.example.ui.viewmodel.FocusGuardUiState

@Composable
fun AnalyticsScreen(
    uiState: FocusGuardUiState
) {
    val semantic = LocalFocusGuardColors.current
    val analytics = uiState.analytics
    val weeklySfTotal = analytics.weeklyReelsMillis + analytics.weeklyShortsMillis

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .testTag("analytics_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Analytics",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Real local measurements only · never synced off-device",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.textSecondary
                    )
                }
            }

            // Daily vs Weekly Screen Time
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AnalyticsHeroTile(
                        modifier = Modifier.weight(1f),
                        label = "Daily Screen Time",
                        value = DurationFormatter.formatMinutes(analytics.dailyScreenTimeMillis),
                        accent = semantic.emerald
                    )
                    AnalyticsHeroTile(
                        modifier = Modifier.weight(1f),
                        label = "Weekly Screen Time",
                        value = DurationFormatter.formatMinutes(analytics.weeklyScreenTimeMillis),
                        accent = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // 7-Day Interactive Chart
            item {
                FocusCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Daily & Weekly Screen Time",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        InteractiveUsageBarChart(points = analytics.weeklyTrend)
                    }
                }
            }

            // Discipline & Session Metrics
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AnalyticsMiniStat(
                        modifier = Modifier.weight(1f),
                        label = "Avg Session",
                        value = DurationFormatter.formatMinutes(analytics.averageSessionMillis),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    AnalyticsMiniStat(
                        modifier = Modifier.weight(1f),
                        label = "Limit Blocks",
                        value = analytics.dailyLimitViolationsCount.toString(),
                        color = if (analytics.dailyLimitViolationsCount > 0) semantic.red else semantic.emerald
                    )
                    AnalyticsMiniStat(
                        modifier = Modifier.weight(1f),
                        label = "Breaks Done",
                        value = analytics.completedBreaksCount.toString(),
                        color = semantic.emerald
                    )
                }
            }

            // Short-Form Video Consumption
            item {
                FocusCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Short-Form Video Consumption",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${DurationFormatter.formatMinutes(weeklySfTotal)} / 7d",
                                style = MonoLabel,
                                color = semantic.amber
                            )
                        }

                        ShortFormBarRow(
                            label = "Instagram Reels",
                            todayMillis = analytics.todayReelsMillis,
                            weeklyMillis = analytics.weeklyReelsMillis,
                            totalWeeklyMillis = weeklySfTotal
                        )
                        ShortFormBarRow(
                            label = "YouTube Shorts",
                            todayMillis = analytics.todayShortsMillis,
                            weeklyMillis = analytics.weeklyShortsMillis,
                            totalWeeklyMillis = weeklySfTotal
                        )
                    }
                }
            }

            // Application Usage Distribution
            item {
                FocusCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Application Usage Distribution (7 Days)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        if (analytics.appDistribution.isEmpty()) {
                            Text(
                                text = "No recorded app usage yet. Distribution bars populate automatically as you use your device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.textSecondary
                            )
                        } else {
                            analytics.appDistribution.forEach { item ->
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppIconAvatar(
                                            packageName = item.packageName,
                                            appName = item.appName,
                                            size = 30.dp
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = item.appName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${DurationFormatter.formatMinutes(item.usageMillis)} (${(item.shareFraction * 100).toInt()}%)",
                                            style = MonoLabel,
                                            color = semantic.textSecondary
                                        )
                                    }
                                    SemanticProgressBar(
                                        progress = item.shareFraction,
                                        forceColor = semantic.emerald
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun AnalyticsHeroTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val semantic = LocalFocusGuardColors.current
    FocusCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = semantic.textSecondary
            )
            Text(
                text = value,
                style = MonoHeadline,
                color = accent
            )
        }
    }
}

@Composable
private fun AnalyticsMiniStat(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val semantic = LocalFocusGuardColors.current
    FocusCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MonoTitle,
                color = color
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = semantic.textSecondary
            )
        }
    }
}

@Composable
private fun ShortFormBarRow(
    label: String,
    todayMillis: Long,
    weeklyMillis: Long,
    totalWeeklyMillis: Long
) {
    val semantic = LocalFocusGuardColors.current
    val share = if (totalWeeklyMillis > 0L) {
        (weeklyMillis.toFloat() / totalWeeklyMillis.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Today ${DurationFormatter.formatMinutes(todayMillis)} · 7d ${DurationFormatter.formatMinutes(weeklyMillis)}",
                style = MonoLabel,
                color = semantic.textSecondary
            )
        }
        SemanticProgressBar(
            progress = share,
            forceColor = semantic.amber
        )
    }
}
