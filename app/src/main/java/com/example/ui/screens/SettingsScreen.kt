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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.preferences.ThemeMode
import com.example.ui.components.AppIconAvatar
import com.example.ui.components.DurationFormatter
import com.example.ui.components.FocusCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalFocusGuardColors
import com.example.ui.theme.MonoTitle
import com.example.ui.viewmodel.FocusGuardUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: FocusGuardUiState,
    onUpdateDefaultDailyLimit: (Int) -> Unit,
    onUpdateReminderInterval: (Int) -> Unit,
    onUpdateShortFormLimit: (Int) -> Unit,
    onUpdateMandatoryBreak: (Int) -> Unit,
    onToggleStrictMode: (Boolean) -> Unit,
    onToggleAppExempt: (String, Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetNotificationPrefs: (reminders: Boolean?, warnings: Boolean?, restrictions: Boolean?) -> Unit,
    onOpenApplications: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onToggleDeveloperTestMode: (Boolean) -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    val semantic = LocalFocusGuardColors.current
    val settings = uiState.settings
    var showExemptAppsSheet by remember { mutableStateOf(false) }
    val exemptAppsCount = uiState.managedApps.count { it.rule.isExempt }
    val customLimitCount = uiState.managedApps.count { it.rule.hasCustomLimit }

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
                .testTag("settings_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Configure limits, strictness, notifications, theme, and Android permissions",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.textSecondary
                    )
                }
            }

            // Limits & Discipline
            item {
                SectionLabel("USAGE LIMITS")
                Spacer(modifier = Modifier.height(8.dp))
                FocusCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        StepperSettingRow(
                            title = "Default Daily App Limit",
                            subtitle = settings.pendingDefaultDailyLimitMinutes?.let { pending ->
                                "Pending tomorrow (${settings.pendingGlobalEffectiveDate}): ${pending}m"
                            } ?: "Applied automatically to all apps without custom limits",
                            valueText = DurationFormatter.formatMinutesInt(settings.defaultDailyLimitMinutes),
                            canDecrease = settings.defaultDailyLimitMinutes > 15,
                            canIncrease = settings.defaultDailyLimitMinutes < 480,
                            onDecrease = { onUpdateDefaultDailyLimit(settings.defaultDailyLimitMinutes - 15) },
                            onIncrease = { onUpdateDefaultDailyLimit(settings.defaultDailyLimitMinutes + 15) },
                            tagPrefix = "setting_default_daily"
                        )
                        SettingsDivider()

                        StepperSettingRow(
                            title = "Continuous Reminder Interval",
                            subtitle = "Reminder banner + notification every interval (usage continues)",
                            valueText = "${settings.reminderIntervalMinutes}m",
                            canDecrease = settings.reminderIntervalMinutes > 5,
                            canIncrease = settings.reminderIntervalMinutes < 60,
                            onDecrease = { onUpdateReminderInterval(settings.reminderIntervalMinutes - 5) },
                            onIncrease = { onUpdateReminderInterval(settings.reminderIntervalMinutes + 5) },
                            tagPrefix = "setting_reminder_interval"
                        )
                        SettingsDivider()

                        StepperSettingRow(
                            title = "Short-Form Session Limit",
                            subtitle = settings.pendingShortFormSessionLimitMinutes?.let { pending ->
                                "Pending tomorrow (${settings.pendingGlobalEffectiveDate}): ${pending}m"
                            } ?: "Shared continuous cap across Reels & Shorts",
                            valueText = "${settings.shortFormSessionLimitMinutes}m",
                            canDecrease = settings.shortFormSessionLimitMinutes > 5,
                            canIncrease = settings.shortFormSessionLimitMinutes < 30,
                            onDecrease = { onUpdateShortFormLimit(settings.shortFormSessionLimitMinutes - 1) },
                            onIncrease = { onUpdateShortFormLimit(settings.shortFormSessionLimitMinutes + 1) },
                            tagPrefix = "setting_short_form_limit"
                        )
                        SettingsDivider()

                        StepperSettingRow(
                            title = "Mandatory Break Duration",
                            subtitle = "Uninterrupted break required to reset short-form session",
                            valueText = "${settings.mandatoryBreakMinutes}m",
                            canDecrease = settings.mandatoryBreakMinutes > 5,
                            canIncrease = settings.mandatoryBreakMinutes < 30,
                            onDecrease = { onUpdateMandatoryBreak(settings.mandatoryBreakMinutes - 1) },
                            onIncrease = { onUpdateMandatoryBreak(settings.mandatoryBreakMinutes + 1) },
                            tagPrefix = "setting_mandatory_break"
                        )
                        SettingsDivider()

                        ToggleSettingRow(
                            title = "Strict Mode",
                            subtitle = "Increases to daily or short-form limits take effect at local midnight",
                            checked = settings.strictModeEnabled,
                            onCheckedChange = onToggleStrictMode,
                            testTag = "setting_strict_mode_switch"
                        )
                    }
                }
            }

            // Individual & Exempt Apps
            item {
                SectionLabel("APPLICATION RULES")
                Spacer(modifier = Modifier.height(8.dp))
                FocusCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        NavigationSettingRow(
                            title = "Individual Application Limits",
                            subtitle = "$customLimitCount apps with custom daily limits",
                            onClick = onOpenApplications,
                            testTag = "setting_individual_limits_row"
                        )
                        SettingsDivider()
                        NavigationSettingRow(
                            title = "Exempt Applications",
                            subtitle = "$exemptAppsCount user-exempt · essential system services, dialer, launcher, Settings & FocusGuard always exempt",
                            onClick = { showExemptAppsSheet = true },
                            testTag = "setting_exempt_apps_row"
                        )
                    }
                }
            }

            // Notifications
            item {
                SectionLabel("NOTIFICATIONS")
                Spacer(modifier = Modifier.height(8.dp))
                FocusCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        ToggleSettingRow(
                            title = "15-Minute Usage Reminders",
                            subtitle = "Show compact banner & notification during continuous sessions",
                            checked = settings.remindersEnabled,
                            onCheckedChange = { onSetNotificationPrefs(it, null, null) },
                            testTag = "setting_notif_reminders"
                        )
                        SettingsDivider()
                        ToggleSettingRow(
                            title = "Short-Form Early Warnings",
                            subtitle = "13-minute and 14-minute warnings before Reels/Shorts auto-exit",
                            checked = settings.shortFormWarningsEnabled,
                            onCheckedChange = { onSetNotificationPrefs(null, it, null) },
                            testTag = "setting_notif_warnings"
                        )
                        SettingsDivider()
                        ToggleSettingRow(
                            title = "Restriction Alerts",
                            subtitle = "Notify when daily limits or short-form cooldowns activate",
                            checked = settings.restrictionAlertsEnabled,
                            onCheckedChange = { onSetNotificationPrefs(null, null, it) },
                            testTag = "setting_notif_restrictions"
                        )
                    }
                }
            }

            // Appearance
            item {
                SectionLabel("APPEARANCE")
                Spacer(modifier = Modifier.height(8.dp))
                FocusCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Theme",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val label = when (mode) {
                                    ThemeMode.DARK -> "Dark Charcoal"
                                    ThemeMode.LIGHT -> "Light Neutral"
                                    ThemeMode.SYSTEM -> "System"
                                }
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = { onSetThemeMode(mode) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = semantic.emeraldContainer,
                                        selectedLabelColor = semantic.emerald
                                    ),
                                    modifier = Modifier.testTag("setting_theme_${mode.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            // Android Permissions
            item {
                SectionLabel("ANDROID PERMISSIONS")
                Spacer(modifier = Modifier.height(8.dp))
                FocusCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        PermissionSettingRow(
                            title = "Usage Access",
                            subtitle = "Measures real foreground usage per app",
                            granted = uiState.permissionStatus.usageAccessGranted,
                            onClick = onOpenUsageAccess,
                            testTag = "setting_perm_usage"
                        )
                        SettingsDivider()
                        PermissionSettingRow(
                            title = "Accessibility Service",
                            subtitle = "Detects Reels/Shorts and enforces automatic exits",
                            granted = uiState.permissionStatus.accessibilityEnabled,
                            onClick = onOpenAccessibilitySettings,
                            testTag = "setting_perm_accessibility"
                        )
                        SettingsDivider()
                        PermissionSettingRow(
                            title = "Notifications",
                            subtitle = "Delivers reminders, warnings, and disabled-protection alerts",
                            granted = uiState.permissionStatus.notificationsGranted,
                            onClick = onOpenNotificationSettings,
                            testTag = "setting_perm_notifications"
                        )
                    }
                }
            }

            // Developer Tools (Physical Device Validation)
            item {
                SectionLabel("DEVELOPER TOOLS")
                Spacer(modifier = Modifier.height(8.dp))
                FocusCard(
                    borderColor = if (settings.developerTestModeEnabled) semantic.amber.copy(alpha = 0.55f) else null
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        ToggleSettingRow(
                            title = "Developer Test Mode",
                            subtitle = if (settings.developerTestModeEnabled) {
                                "Active: 2m daily · 1m reminder · 2m shorts (60s/90s warn) · 1m break"
                            } else {
                                "Temporarily reduces limits (2m/1m/2m/1m) for fast physical-device testing"
                            },
                            checked = settings.developerTestModeEnabled,
                            onCheckedChange = onToggleDeveloperTestMode,
                            testTag = "setting_dev_test_mode_switch"
                        )
                        SettingsDivider()
                        NavigationSettingRow(
                            title = "Local Diagnostics",
                            subtitle = "Inspect accessibility status, foreground app, detection failure reasons, counters & events",
                            onClick = onOpenDiagnostics,
                            testTag = "setting_open_diagnostics_row"
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showExemptAppsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showExemptAppsSheet = false },
            containerColor = semantic.cardSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Exempt Applications",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Exempt apps bypass daily limits. Emergency dialer, system services, default launcher, Settings, and FocusGuard are always protected.",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.textSecondary
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.managedApps.sortedBy { it.rule.appName.lowercase() }, key = { it.rule.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconAvatar(
                                packageName = app.rule.packageName,
                                appName = app.rule.appName,
                                size = 36.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = app.rule.appName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = app.rule.isExempt,
                                onCheckedChange = { onToggleAppExempt(app.rule.packageName, it) }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    val semantic = LocalFocusGuardColors.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = semantic.textSecondary,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun SettingsDivider() {
    val semantic = LocalFocusGuardColors.current
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 12.dp),
        thickness = 1.dp,
        color = semantic.borderSubtle
    )
}

@Composable
private fun StepperSettingRow(
    title: String,
    subtitle: String,
    valueText: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    tagPrefix: String
) {
    val semantic = LocalFocusGuardColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = semantic.textSecondary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onDecrease,
                enabled = canDecrease,
                modifier = Modifier.testTag("${tagPrefix}_dec")
            ) {
                Icon(
                    imageVector = Icons.Filled.Remove,
                    contentDescription = "Decrease $title"
                )
            }
            Text(
                text = valueText,
                style = MonoTitle,
                color = semantic.emerald
            )
            IconButton(
                onClick = onIncrease,
                enabled = canIncrease,
                modifier = Modifier.testTag("${tagPrefix}_inc")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Increase $title"
                )
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val semantic = LocalFocusGuardColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = semantic.textSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun NavigationSettingRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    val semantic = LocalFocusGuardColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = semantic.textSecondary
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open $title",
            tint = semantic.textSecondary
        )
    }
}

@Composable
private fun PermissionSettingRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val semantic = LocalFocusGuardColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = semantic.textSecondary
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        StatusPill(
            label = if (granted) "Granted" else "Grant",
            accentColor = if (granted) semantic.emerald else semantic.red,
            containerColor = if (granted) semantic.emeraldContainer else semantic.redContainer
        )
    }
}
