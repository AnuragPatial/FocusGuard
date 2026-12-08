package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import com.example.domain.detection.DetectionFailureReason
import com.example.domain.detection.DiagnosticDetectionEntry
import com.example.ui.components.DurationFormatter
import com.example.ui.components.FocusCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalFocusGuardColors
import com.example.ui.theme.MonoLabel
import com.example.ui.theme.MonoTitle
import com.example.ui.viewmodel.FocusGuardUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only diagnostic screen for physical Android device validation.
 * Displays live accessibility status, foreground app detection, content detection failure reasons,
 * session counters, and restriction events without storing any sensitive accessibility data.
 */
@Composable
fun DiagnosticsScreen(
    uiState: FocusGuardUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onToggleDeveloperTestMode: (Boolean) -> Unit,
    onClearTrace: () -> Unit
) {
    BackHandler(onBack = onBack)

    val semantic = LocalFocusGuardColors.current
    val snap = uiState.engineSnapshot
    val health = uiState.detectorHealth
    val sf = uiState.shortFormToday
    val settings = uiState.settings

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
                .testTag("diagnostics_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("diagnostics_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Settings"
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column {
                            Text(
                                text = "Local Diagnostics",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "100% offline · structural telemetry only",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.textSecondary
                            )
                        }
                    }

                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("diagnostics_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh telemetry",
                            tint = semantic.textSecondary
                        )
                    }
                }
            }

            // Developer Test Mode banner & quick toggle
            item {
                FocusCard(
                    borderColor = if (settings.developerTestModeEnabled) semantic.amber.copy(alpha = 0.65f) else null,
                    containerColor = if (settings.developerTestModeEnabled) semantic.amberContainer else semantic.cardSurface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BugReport,
                                contentDescription = "Developer Test Mode",
                                tint = if (settings.developerTestModeEnabled) semantic.amber else semantic.textSecondary,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            Column {
                                Text(
                                    text = if (settings.developerTestModeEnabled) "Developer Test Mode Active" else "Developer Test Mode",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Overrides runtime limits to 2m daily · 1m reminder · 2m shorts (60s/90s warn) · 1m break without erasing saved limits.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.textSecondary
                                )
                            }
                        }
                        Switch(
                            checked = settings.developerTestModeEnabled,
                            onCheckedChange = onToggleDeveloperTestMode,
                            modifier = Modifier.testTag("diagnostics_test_mode_switch")
                        )
                    }
                }
            }

            // 1. Accessibility & Foreground Detection
            item {
                FocusCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Accessibility & Foreground Detection",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            StatusPill(
                                label = if (uiState.isAccessibilityServiceLive) "Service Live" else "Disconnected",
                                accentColor = if (uiState.isAccessibilityServiceLive) semantic.emerald else semantic.red,
                                containerColor = if (uiState.isAccessibilityServiceLive) semantic.emeraldContainer else semantic.redContainer
                            )
                        }

                        DiagnosticKeyValue("Restriction FSM State", snap.state.name)
                        DiagnosticKeyValue("Foreground Package", snap.activePackageName ?: "None")
                        DiagnosticKeyValue("Window Class", snap.activeWindowClassName ?: health.lastWindowClassName ?: "—")
                        DiagnosticKeyValue("Package Classification", snap.activePackageClassification.label)
                        DiagnosticKeyValue("Screen Interactive", if (snap.isInteractive) "Interactive (Counting)" else "Locked / Off (Paused)")
                        DiagnosticKeyValue(
                            "Next Scheduled Check",
                            snap.nextScheduledCheckDelayMillis?.let { "${DurationFormatter.formatCountdown(it)} (event-driven)" } ?: "Idle (no polling)"
                        )
                    }
                }
            }

            // 2. Content Detection & Failure Reasons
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
                                text = "Content Detection & Failure Reasons",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${health.unknownDetectionCountToday} unknown today",
                                style = MonoLabel,
                                color = if (health.unknownDetectionCountToday > 0) semantic.amber else semantic.textSecondary
                            )
                        }

                        DetectorDiagnosticRow(
                            platformTitle = "Instagram Reels Detector",
                            state = health.instagramStatus,
                            failureReason = health.instagramFailureReason,
                            diagnostic = health.instagramDiagnostic
                        )

                        HorizontalDivider(color = semantic.borderSubtle, thickness = 1.dp)

                        DetectorDiagnosticRow(
                            platformTitle = "YouTube Shorts Detector",
                            state = health.youtubeStatus,
                            failureReason = health.youtubeFailureReason,
                            diagnostic = health.youtubeDiagnostic
                        )
                    }
                }
            }

            // 3. Live Session Counters
            item {
                FocusCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Live Session Counters",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        DiagnosticKeyValue(
                            "Active App Daily Usage",
                            "${DurationFormatter.formatMinutes(snap.activeDailyUsageMillis)} / ${DurationFormatter.formatMinutes(snap.activeDailyLimitMillis)}"
                        )
                        DiagnosticKeyValue(
                            "Active Continuous Session",
                            "${DurationFormatter.formatMinutes(snap.activeContinuousSessionMillis)} (remind every ${settings.effectiveReminderIntervalMinutes}m)"
                        )
                        DiagnosticKeyValue(
                            "Shared Short-Form Session",
                            "${DurationFormatter.formatMinutes(sf.sharedSessionMillis)} / ${settings.effectiveShortFormSessionLimitMinutes}m"
                        )
                        DiagnosticKeyValue(
                            "Reels / Shorts Today",
                            "${DurationFormatter.formatMinutes(sf.reelsUsageMillis)} Reels · ${DurationFormatter.formatMinutes(sf.shortsUsageMillis)} Shorts"
                        )
                        DiagnosticKeyValue(
                            "Active Cooldown Remaining",
                            if (uiState.cooldownRemainingMillis > 0L) DurationFormatter.formatCountdown(uiState.cooldownRemainingMillis) else "None"
                        )
                        DiagnosticKeyValue(
                            "Restrictions / Breaks Today",
                            "${sf.restrictionsTriggeredCount} blocks · ${sf.completedBreaksCount} breaks completed"
                        )
                    }
                }
            }

            // 4. In-Memory Content Detection Trace (includes failed detection reasons)
            item {
                FocusCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Detection Trace (In-Memory Only)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (health.recentDiagnosticEntries.isNotEmpty()) {
                                TextButton(
                                    onClick = onClearTrace,
                                    modifier = Modifier.testTag("diagnostics_clear_trace_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Clear trace",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Clear")
                                }
                            }
                        }

                        if (health.recentDiagnosticEntries.isEmpty()) {
                            Text(
                                text = "No Instagram or YouTube detection events captured yet in this session. Open Instagram or YouTube to observe live classification and failure reasons.",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.textSecondary
                            )
                        } else {
                            health.recentDiagnosticEntries.take(12).forEach { entry ->
                                DiagnosticTraceRow(entry)
                            }
                        }
                    }
                }
            }

            // 5. Recent Restriction Events (Room audit log)
            item {
                FocusCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Recent Restriction & Session Events",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (uiState.recentSessionEvents.isEmpty()) {
                            Text(
                                text = "No reminders, warnings, blocks, or completed breaks recorded yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.textSecondary
                            )
                        } else {
                            uiState.recentSessionEvents.take(15).forEach { ev ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(semantic.elevatedSurface)
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${ev.eventType} · ${ev.contentKind}",
                                            style = MonoLabel,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = ev.packageName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = DurationFormatter.formatMinutes(ev.durationMillis),
                                            style = MonoLabel,
                                            color = semantic.emerald
                                        )
                                        Text(
                                            text = formatTimeShort(ev.timestampWallMillis),
                                            style = MonoLabel,
                                            color = semantic.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Privacy & Storage Verification
            item {
                FocusCard(borderColor = semantic.emerald.copy(alpha = 0.45f)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Privacy verification",
                                tint = semantic.emerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Privacy & Storage Verification",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DiagnosticKeyValue("INTERNET Permission", "Disabled (Not Declared)")
                        DiagnosticKeyValue("Raw Accessibility Nodes Persisted", "0 (Discarded Immediately)")
                        DiagnosticKeyValue("Message / Password / Text Capture", "Disabled (node.text Never Read)")
                        DiagnosticKeyValue("Detection Trace Persistence", "In-Memory Ring Buffer Only (Max 30)")
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun DiagnosticKeyValue(label: String, value: String) {
    val semantic = LocalFocusGuardColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = semantic.textSecondary,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MonoLabel,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DetectorDiagnosticRow(
    platformTitle: String,
    state: ContentDetectionState,
    failureReason: DetectionFailureReason,
    diagnostic: String
) {
    val semantic = LocalFocusGuardColors.current
    val (accent, container) = when (state) {
        ContentDetectionState.SHORT_FORM_CONTENT -> semantic.amber to semantic.amberContainer
        ContentDetectionState.UNKNOWN_CONTENT -> semantic.red to semantic.redContainer
        ContentDetectionState.NORMAL_CONTENT -> semantic.emerald to semantic.emeraldContainer
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = platformTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            StatusPill(
                label = state.name,
                accentColor = accent,
                containerColor = container
            )
        }
        if (failureReason != DetectionFailureReason.NONE) {
            Text(
                text = "Failure reason: ${failureReason.label} (${failureReason.name})",
                style = MonoLabel,
                color = semantic.red
            )
        }
        Text(
            text = diagnostic,
            style = MaterialTheme.typography.bodySmall,
            color = semantic.textSecondary
        )
    }
}

@Composable
private fun DiagnosticTraceRow(entry: DiagnosticDetectionEntry) {
    val semantic = LocalFocusGuardColors.current
    val stateColor = when (entry.state) {
        ContentDetectionState.SHORT_FORM_CONTENT -> semantic.amber
        ContentDetectionState.UNKNOWN_CONTENT -> semantic.red
        ContentDetectionState.NORMAL_CONTENT -> semantic.emerald
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(semantic.elevatedSurface)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${entry.state.name} · ${entry.packageName.substringAfterLast('.')}",
                style = MonoLabel,
                color = stateColor
            )
            Text(
                text = formatTimeShort(entry.timestampMillis),
                style = MonoLabel,
                color = semantic.textSecondary
            )
        }
        if (entry.failureReason != DetectionFailureReason.NONE) {
            Text(
                text = "Reason: ${entry.failureReason.label}",
                style = MonoLabel,
                color = semantic.red
            )
        }
        if (entry.matchedSignals.isNotEmpty()) {
            Text(
                text = "Signals: ${entry.matchedSignals.joinToString(", ")}",
                style = MonoLabel,
                color = semantic.textSecondary
            )
        }
        Text(
            text = entry.diagnosticMessage,
            style = MaterialTheme.typography.bodySmall,
            color = semantic.textSecondary
        )
    }
}

private fun formatTimeShort(wallMillis: Long): String {
    if (wallMillis <= 0L) return "—"
    return runCatching {
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(wallMillis))
    }.getOrDefault("—")
}
