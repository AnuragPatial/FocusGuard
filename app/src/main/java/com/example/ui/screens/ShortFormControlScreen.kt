package com.example.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.detection.ContentDetectionState
import com.example.domain.detection.DetectionFailureReason
import com.example.ui.components.DurationFormatter
import com.example.ui.components.FocusCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalFocusGuardColors
import com.example.ui.theme.MonoDisplayLarge
import com.example.ui.theme.MonoHeadline
import com.example.ui.theme.MonoLabel
import com.example.ui.theme.MonoTitle
import com.example.ui.viewmodel.FocusGuardUiState

@Composable
fun ShortFormControlScreen(
    uiState: FocusGuardUiState,
    onToggleStrictMode: (Boolean) -> Unit
) {
    val semantic = LocalFocusGuardColors.current
    val sf = uiState.shortFormToday
    val effectiveLimitMinutes = uiState.settings.effectiveShortFormSessionLimitMinutes
    val effectiveBreakMinutes = uiState.settings.effectiveMandatoryBreakMinutes
    val sessionLimitMs = effectiveLimitMinutes * 60_000L
    val sessionProgress = (sf.sharedSessionMillis.toFloat() / sessionLimitMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    val remainingSessionMs = (sessionLimitMs - sf.sharedSessionMillis).coerceAtLeast(0L)
    val inCooldown = uiState.cooldownRemainingMillis > 0L

    val ringColor = when {
        inCooldown -> semantic.red
        sessionProgress >= 0.85f -> semantic.amber
        else -> semantic.emerald
    }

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
                .testTag("short_form_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Short-Form Control",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Shared allowance across Instagram Reels & YouTube Shorts",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.textSecondary
                    )
                }
            }

            // Shared Session / Cooldown Ring Card
            item {
                FocusCard(
                    borderColor = if (inCooldown) semantic.red.copy(alpha = 0.6f) else null
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        StatusPill(
                            label = if (inCooldown) "Cooldown Locked · No Bypass" else "Shared Session Active",
                            accentColor = if (inCooldown) semantic.red else semantic.emerald,
                            containerColor = if (inCooldown) semantic.redContainer else semantic.emeraldContainer
                        )

                        Box(
                            modifier = Modifier.size(196.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val trackColor = semantic.elevatedSurface
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val strokeWidth = 14.dp.toPx()
                                drawArc(
                                    color = trackColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                )
                                val sweep = if (inCooldown) {
                                    val totalCd = (effectiveBreakMinutes * 60_000L).coerceAtLeast(1L)
                                    360f * (uiState.cooldownRemainingMillis.toFloat() / totalCd.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    360f * sessionProgress
                                }
                                drawArc(
                                    color = ringColor,
                                    startAngle = -90f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                )
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (inCooldown) "COOLDOWN" else "SESSION USED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.textSecondary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (inCooldown) {
                                        DurationFormatter.formatCountdown(uiState.cooldownRemainingMillis)
                                    } else {
                                        DurationFormatter.formatMinutes(sf.sharedSessionMillis)
                                    },
                                    style = MonoDisplayLarge,
                                    color = ringColor,
                                    modifier = Modifier.testTag("short_form_ring_value")
                                )
                                Text(
                                    text = if (inCooldown) {
                                        "Normal app use allowed"
                                    } else {
                                        "${DurationFormatter.formatMinutes(remainingSessionMs)} left of ${effectiveLimitMinutes}m"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.textSecondary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            ShortFormStatColumn(
                                label = "Combined Today",
                                value = DurationFormatter.formatMinutes(sf.totalShortFormMillis)
                            )
                            ShortFormStatColumn(
                                label = "Restrictions",
                                value = sf.restrictionsTriggeredCount.toString()
                            )
                            ShortFormStatColumn(
                                label = "Breaks Done",
                                value = sf.completedBreaksCount.toString()
                            )
                        }
                    }
                }
            }

            // Separate Platform Breakdown: Instagram Reels & YouTube Shorts
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PlatformBreakdownCard(
                        modifier = Modifier.weight(1f),
                        title = "Instagram Reels",
                        packageId = "com.instagram.android",
                        usageMillis = sf.reelsUsageMillis,
                        restrictionsCount = sf.reelsRestrictionsCount,
                        detectorState = uiState.detectorHealth.instagramStatus,
                        failureReason = uiState.detectorHealth.instagramFailureReason,
                        diagnostic = uiState.detectorHealth.instagramDiagnostic
                    )
                    PlatformBreakdownCard(
                        modifier = Modifier.weight(1f),
                        title = "YouTube Shorts",
                        packageId = "com.google.android.youtube",
                        usageMillis = sf.shortsUsageMillis,
                        restrictionsCount = sf.shortsRestrictionsCount,
                        detectorState = uiState.detectorHealth.youtubeStatus,
                        failureReason = uiState.detectorHealth.youtubeFailureReason,
                        diagnostic = uiState.detectorHealth.youtubeDiagnostic
                    )
                }
            }

            // Enforcement Rules Summary
            item {
                FocusCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Enforcement rules",
                                tint = semantic.emerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Active Short-Form Rules",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        val warningText = if (uiState.settings.developerTestModeEnabled) {
                            "Amber compact banner + notification warnings at 60s and 90s (Developer Test Mode)."
                        } else {
                            val warn1 = (effectiveLimitMinutes - 2).coerceAtLeast(1)
                            val warn2 = (effectiveLimitMinutes - 1).coerceAtLeast(1)
                            "Amber compact banner + notification warnings at ${warn1}m and ${warn2}m."
                        }
                        RuleBullet("Shared ${effectiveLimitMinutes}-minute continuous allowance across Reels and Shorts.")
                        RuleBullet(warningText)
                        RuleBullet("Automatic exit at ${effectiveLimitMinutes}m followed by a non-bypassable ${effectiveBreakMinutes}-minute cooldown.")
                        RuleBullet("Switching apps briefly preserves your session; resets only after a full ${effectiveBreakMinutes}-minute break.")
                        RuleBullet("Direct Messages, Home Feed, and standard YouTube videos remain allowed within daily app limits.")
                    }
                }
            }

            // Strict Mode Setting
            item {
                FocusCard(
                    borderColor = if (uiState.settings.strictModeEnabled) semantic.amber.copy(alpha = 0.5f) else null
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Strict mode",
                                tint = if (uiState.settings.strictModeEnabled) semantic.amber else semantic.textSecondary,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            Column {
                                Text(
                                    text = "Strict Mode",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Delays any increase to daily or short-form limits until local midnight. Lowering limits applies immediately.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.textSecondary
                                )
                            }
                        }
                        Switch(
                            checked = uiState.settings.strictModeEnabled,
                            onCheckedChange = onToggleStrictMode,
                            modifier = Modifier.testTag("short_form_strict_mode_switch")
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun ShortFormStatColumn(label: String, value: String) {
    val semantic = LocalFocusGuardColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MonoTitle,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = semantic.textSecondary
        )
    }
}

@Composable
private fun PlatformBreakdownCard(
    title: String,
    packageId: String,
    usageMillis: Long,
    restrictionsCount: Int,
    detectorState: ContentDetectionState,
    failureReason: DetectionFailureReason,
    diagnostic: String,
    modifier: Modifier = Modifier
) {
    val semantic = LocalFocusGuardColors.current
    val (badgeLabel, badgeColor, badgeBg) = when (detectorState) {
        ContentDetectionState.SHORT_FORM_CONTENT -> Triple("Detected", semantic.amber, semantic.amberContainer)
        ContentDetectionState.UNKNOWN_CONTENT -> Triple("Unknown UI", semantic.red, semantic.redContainer)
        ContentDetectionState.NORMAL_CONTENT -> Triple("Ready", semantic.emerald, semantic.emeraldContainer)
    }

    FocusCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = DurationFormatter.formatMinutes(usageMillis),
                style = MonoHeadline,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "$restrictionsCount cooldowns today",
                style = MonoLabel,
                color = semantic.textSecondary
            )
            StatusPill(
                label = badgeLabel,
                accentColor = badgeColor,
                containerColor = badgeBg
            )
            if (failureReason != DetectionFailureReason.NONE) {
                Text(
                    text = failureReason.label,
                    style = MonoLabel,
                    color = semantic.red,
                    maxLines = 2
                )
            }
            Text(
                text = diagnostic,
                style = MaterialTheme.typography.bodySmall,
                color = if (detectorState == ContentDetectionState.UNKNOWN_CONTENT) semantic.amber else semantic.textSecondary,
                maxLines = 3
            )
            Text(
                text = packageId,
                style = MonoLabel,
                color = semantic.textSecondary.copy(alpha = 0.7f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RuleBullet(text: String) {
    val semantic = LocalFocusGuardColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = Icons.Filled.Shield,
            contentDescription = null,
            tint = semantic.emerald,
            modifier = Modifier
                .padding(top = 3.dp)
                .size(13.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = semantic.textSecondary
        )
    }
}
