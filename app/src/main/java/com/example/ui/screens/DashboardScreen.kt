package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.detection.ContentDetectionState
import com.example.ui.components.AppIconAvatar
import com.example.ui.components.DurationFormatter
import com.example.ui.components.FocusCard
import com.example.ui.components.InteractiveUsageBarChart
import com.example.ui.components.SemanticProgressBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalFocusGuardColors
import com.example.ui.theme.MonoDisplayLarge
import com.example.ui.theme.MonoHeadline
import com.example.ui.theme.MonoLabel
import com.example.ui.theme.MonoTitle
import com.example.ui.viewmodel.FocusGuardUiState

@Composable
fun DashboardScreen(
    uiState: FocusGuardUiState,
    onRefresh: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenApplications: () -> Unit,
    onOpenShortForm: () -> Unit
) {
    val semantic = LocalFocusGuardColors.current
    val isProtectionReady = uiState.permissionStatus.isProtectionReady
    val isDetectorDegraded = uiState.detectorHealth.instagramStatus == ContentDetectionState.UNKNOWN_CONTENT ||
        uiState.detectorHealth.youtubeStatus == ContentDetectionState.UNKNOWN_CONTENT

    val blockedApps = uiState.managedApps.filter { it.isBlocked }
    val topApps = uiState.managedApps.sortedByDescending { it.usageMillis }.take(5)
    val shortFormLimitMs = uiState.settings.shortFormSessionLimitMinutes * 60_000L
    val shortFormRemainingMs = (shortFormLimitMs - uiState.shortFormToday.sharedSessionMillis).coerceAtLeast(0L)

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
                .testTag("dashboard_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "FocusGuard",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Offline screen-time protection",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.textSecondary
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("dashboard_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh usage data",
                            tint = semantic.textSecondary
                        )
                    }
                }
            }

            // Protection Status Card
            item {
                val (statusTitle, statusDesc, accent, container) = when {
                    !isProtectionReady -> Quad(
                        "Protection Disabled",
                        "Missing ${uiState.permissionStatus.missingRequiredPermissions.joinToString(" & ")}. Restrictions cannot run until restored.",
                        semantic.red,
                        semantic.redContainer
                    )
                    isDetectorDegraded -> Quad(
                        "Protection Active · Detector Degraded",
                        "Short-form layout recognition reported UNKNOWN_CONTENT. Daily app limits remain strictly enforced.",
                        semantic.amber,
                        semantic.amberContainer
                    )
                    else -> Quad(
                        "Protection Active",
                        "Monitoring ${uiState.managedApps.size} installed apps · ${uiState.settings.effectiveDefaultDailyLimitMinutes}m ${if (uiState.settings.developerTestModeEnabled) "test daily cap" else "default daily cap"}",
                        semantic.emerald,
                        semantic.emeraldContainer
                    )
                }

                FocusCard(
                    borderColor = accent.copy(alpha = 0.55f),
                    containerColor = container
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isProtectionReady) Icons.Filled.Shield else Icons.Filled.Warning,
                                    contentDescription = statusTitle,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = statusTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = accent
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (uiState.settings.developerTestModeEnabled) {
                                    StatusPill(
                                        label = "Test Mode",
                                        accentColor = semantic.amber,
                                        containerColor = semantic.cardSurface
                                    )
                                }
                                if (uiState.settings.strictModeEnabled) {
                                    StatusPill(
                                        label = "Strict",
                                        accentColor = semantic.amber,
                                        containerColor = semantic.cardSurface
                                    )
                                }
                            }
                        }

                        Text(
                            text = statusDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        if (!isProtectionReady) {
                            Button(
                                onClick = onOpenPermissions,
                                modifier = Modifier.testTag("dashboard_restore_protection_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = semantic.red,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            ) {
                                Text("Restore Permissions")
                            }
                        }
                    }
                }
            }

            // Hero Screen Time & Short-Form Metrics
            item {
                FocusCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column {
                                Text(
                                    text = "TOTAL SCREEN TIME TODAY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.textSecondary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = DurationFormatter.formatMinutes(uiState.totalScreenTimeTodayMillis),
                                    style = MonoDisplayLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("dashboard_total_screen_time")
                                )
                            }

                            StatusPill(
                                label = "${uiState.activeRestrictionsCount} Active",
                                accentColor = if (uiState.activeRestrictionsCount > 0) semantic.red else semantic.emerald,
                                containerColor = if (uiState.activeRestrictionsCount > 0) semantic.redContainer else semantic.emeraldContainer
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MetricSubTile(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(onClick = onOpenShortForm),
                                label = "Short-Form Today",
                                value = DurationFormatter.formatMinutes(uiState.shortFormToday.totalShortFormMillis),
                                sublabel = if (uiState.cooldownRemainingMillis > 0L) {
                                    "Cooldown ${DurationFormatter.formatCountdown(uiState.cooldownRemainingMillis)}"
                                } else {
                                    "${DurationFormatter.formatMinutes(shortFormRemainingMs)} session left"
                                },
                                accentColor = if (uiState.cooldownRemainingMillis > 0L) semantic.red else semantic.amber
                            )

                            MetricSubTile(
                                modifier = Modifier.weight(1f),
                                label = "Current Session",
                                value = DurationFormatter.formatMinutes(uiState.engineSnapshot.activeContinuousSessionMillis),
                                sublabel = uiState.engineSnapshot.activeAppName?.let {
                                    val rem = (uiState.engineSnapshot.activeDailyLimitMillis - uiState.engineSnapshot.activeDailyUsageMillis).coerceAtLeast(0L)
                                    "$it · ${DurationFormatter.formatMinutes(rem)} left"
                                } ?: "No restricted app active",
                                accentColor = semantic.emerald
                            )
                        }
                    }
                }
            }

            // Active Restrictions Strip (shown whenever daily blocks or short-form cooldown are active)
            if (blockedApps.isNotEmpty() || uiState.cooldownRemainingMillis > 0L) {
                item {
                    FocusCard(borderColor = semantic.red.copy(alpha = 0.5f)) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Block,
                                    contentDescription = "Active restrictions",
                                    tint = semantic.red,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Active Restrictions",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = semantic.red
                                )
                            }

                            if (uiState.cooldownRemainingMillis > 0L) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(semantic.redContainer)
                                        .clickable(onClick = onOpenShortForm)
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayCircleOutline,
                                            contentDescription = "Short-form cooldown",
                                            tint = semantic.red
                                        )
                                        Column {
                                            Text(
                                                text = "Reels & Shorts Cooldown",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Mandatory break · no bypass",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = semantic.textSecondary
                                            )
                                        }
                                    }
                                    Text(
                                        text = DurationFormatter.formatCountdown(uiState.cooldownRemainingMillis),
                                        style = MonoTitle,
                                        color = semantic.red
                                    )
                                }
                            }

                            blockedApps.forEach { app ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(semantic.elevatedSurface)
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        AppIconAvatar(
                                            packageName = app.rule.packageName,
                                            appName = app.rule.appName,
                                            size = 32.dp
                                        )
                                        Column {
                                            Text(
                                                text = app.rule.appName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Daily limit reached (${app.rule.dailyLimitMinutes}m)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = semantic.red
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Resets 00:00",
                                        style = MonoLabel,
                                        color = semantic.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Most-Used Applications
            item {
                FocusCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Most-Used Applications",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(
                                onClick = onOpenApplications,
                                modifier = Modifier.testTag("dashboard_view_all_apps_button")
                            ) {
                                Text("Manage all")
                            }
                        }

                        if (topApps.isEmpty() || topApps.all { it.usageMillis == 0L }) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (uiState.managedApps.isEmpty()) {
                                        "Scanning installed applications..."
                                    } else {
                                        "${uiState.managedApps.size} apps protected · 0m recorded today"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "App usage appears here as soon as Usage Access or Accessibility observes foreground time.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.textSecondary
                                )
                            }
                        } else {
                            topApps.filter { it.usageMillis > 0L }.forEach { app ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(onClick = onOpenApplications),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppIconAvatar(
                                            packageName = app.rule.packageName,
                                            appName = app.rule.appName,
                                            size = 36.dp
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = app.rule.appName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (app.rule.isExempt) {
                                                    "Exempt"
                                                } else if (app.isBlocked) {
                                                    "Blocked until midnight"
                                                } else {
                                                    "${DurationFormatter.formatMinutes(app.remainingMillis)} remaining of ${app.rule.dailyLimitMinutes}m"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (app.isBlocked) semantic.red else semantic.textSecondary
                                            )
                                        }
                                        Text(
                                            text = DurationFormatter.formatMinutes(app.usageMillis),
                                            style = MonoTitle,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (!app.rule.isExempt) {
                                        SemanticProgressBar(progress = app.progressFraction)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Daily & Weekly Trends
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Timer,
                                    contentDescription = "Weekly trend",
                                    tint = semantic.emerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "7-Day Usage Trend",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = DurationFormatter.formatMinutes(uiState.analytics.weeklyScreenTimeMillis),
                                style = MonoLabel,
                                color = semantic.textSecondary
                            )
                        }

                        InteractiveUsageBarChart(points = uiState.analytics.weeklyTrend)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun MetricSubTile(
    label: String,
    value: String,
    sublabel: String,
    accentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val semantic = LocalFocusGuardColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(semantic.elevatedSurface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = semantic.textSecondary,
            maxLines = 1
        )
        Text(
            text = value,
            style = MonoHeadline,
            color = accentColor,
            maxLines = 1
        )
        Text(
            text = sublabel,
            style = MaterialTheme.typography.bodySmall,
            color = semantic.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
