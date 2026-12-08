package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.permissions.PermissionStatus
import com.example.ui.components.FocusCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalFocusGuardColors

@Composable
fun OnboardingScreen(
    permissionStatus: PermissionStatus,
    onOpenUsageAccess: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onCompleteOnboarding: () -> Unit
) {
    val semantic = LocalFocusGuardColors.current
    var currentStep by rememberSaveable { mutableIntStateOf(0) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onRefreshPermissions()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(semantic.emeraldContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = "FocusGuard Shield",
                                tint = semantic.emerald,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "FocusGuard Setup",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Text(
                        text = "Step ${currentStep + 1} of 4",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.textSecondary
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Step indicator bars
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (step in 0..3) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (step <= currentStep) semantic.emerald else semantic.elevatedSurface
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                when (currentStep) {
                    0 -> PrivacyPromiseStep()
                    1 -> PermissionGrantStep(
                        icon = Icons.Filled.QueryStats,
                        title = "Enable Usage Access",
                        subtitle = "Allows FocusGuard to measure accurate daily foreground usage for installed apps and reconcile counters across restarts.",
                        disclosurePoints = listOf(
                            "Measures foreground app duration only.",
                            "All usage counters stay in local SQLite storage.",
                            "Essential system apps, dialer, Settings, and launcher stay exempt."
                        ),
                        isGranted = permissionStatus.usageAccessGranted,
                        actionLabel = if (permissionStatus.usageAccessGranted) "Usage Access Granted" else "Open Usage Access Settings",
                        actionTag = "onboarding_usage_access_button",
                        onAction = onOpenUsageAccess
                    )
                    2 -> PermissionGrantStep(
                        icon = Icons.Filled.AccessibilityNew,
                        title = "Enable Accessibility Protection",
                        subtitle = "Required to distinguish Instagram Reels and YouTube Shorts from normal browsing, show compact warning banners, and enforce automatic exits.",
                        disclosurePoints = listOf(
                            "Inspects only view resource IDs, navigation tab selection, and short control labels.",
                            "Never reads messages, passwords, typed text, or screenshots.",
                            "Raw accessibility node data is discarded immediately and never saved."
                        ),
                        isGranted = permissionStatus.accessibilityEnabled,
                        actionLabel = if (permissionStatus.accessibilityEnabled) "Accessibility Enabled" else "Open Accessibility Settings",
                        actionTag = "onboarding_accessibility_button",
                        onAction = onOpenAccessibilitySettings
                    )
                    else -> PermissionGrantStep(
                        icon = Icons.Filled.NotificationsActive,
                        title = "Allow Reminders & Alerts",
                        subtitle = "Sends 15-minute continuous usage reminders, 13- and 14-minute short-form warnings, and protection status alerts.",
                        disclosurePoints = listOf(
                            "Compact top banner + structured notification at 15-min intervals.",
                            "Early warnings at 13 min and 14 min before the 5-min short-form cooldown.",
                            "You can customize each notification channel anytime in Settings."
                        ),
                        isGranted = permissionStatus.notificationsGranted,
                        actionLabel = if (permissionStatus.notificationsGranted) "Notifications Allowed" else "Allow Notifications",
                        actionTag = "onboarding_notifications_button",
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onOpenNotificationSettings()
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (currentStep > 0) {
                        OutlinedButton(
                            onClick = { currentStep -= 1 },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("onboarding_back_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Back")
                        }
                    }

                    Button(
                        onClick = {
                            if (currentStep < 3) {
                                currentStep += 1
                            } else {
                                onCompleteOnboarding()
                            }
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .height(50.dp)
                            .testTag("onboarding_next_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = semantic.emerald,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            text = when {
                                currentStep < 3 -> "Continue"
                                permissionStatus.isProtectionReady -> "Enter Dashboard"
                                else -> "Finish Setup"
                            }
                        )
                    }
                }

                if (currentStep < 3) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(
                            onClick = onCompleteOnboarding,
                            modifier = Modifier.testTag("onboarding_skip_button")
                        ) {
                            Text(
                                text = "Configure later from Dashboard",
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyPromiseStep() {
    val semantic = LocalFocusGuardColors.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "System-level screen-time control, built completely offline.",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "FocusGuard automatically protects every installed user app with a 120-minute daily limit, 15-minute reminders, and a shared 15-minute Instagram Reels & YouTube Shorts cap.",
            style = MaterialTheme.typography.bodyLarge,
            color = semantic.textSecondary
        )

        FocusCard {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PrivacyFeatureRow(
                    icon = Icons.Filled.Lock,
                    title = "Zero Internet Permission",
                    body = "No cloud sync, no accounts, no analytics servers, no ads, and no AI models."
                )
                PrivacyFeatureRow(
                    icon = Icons.Filled.Shield,
                    title = "Targeted Reels & Shorts Enforcement",
                    body = "Blocks addictive short-form feeds for 5 minutes while leaving Messages and standard videos accessible."
                )
                PrivacyFeatureRow(
                    icon = Icons.Filled.CheckCircle,
                    title = "Local Persistence",
                    body = "Usage limits, timers, and cooldowns persist reliably across app restarts and device reboots."
                )
            }
        }
    }
}

@Composable
private fun PrivacyFeatureRow(
    icon: ImageVector,
    title: String,
    body: String
) {
    val semantic = LocalFocusGuardColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(semantic.emeraldContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = semantic.emerald,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = semantic.textSecondary
            )
        }
    }
}

@Composable
private fun PermissionGrantStep(
    icon: ImageVector,
    title: String,
    subtitle: String,
    disclosurePoints: List<String>,
    isGranted: Boolean,
    actionLabel: String,
    actionTag: String,
    onAction: () -> Unit
) {
    val semantic = LocalFocusGuardColors.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isGranted) semantic.emeraldContainer else semantic.amberContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isGranted) semantic.emerald else semantic.amber,
                    modifier = Modifier.size(26.dp)
                )
            }

            StatusPill(
                label = if (isGranted) "Granted" else "Action Needed",
                accentColor = if (isGranted) semantic.emerald else semantic.amber,
                containerColor = if (isGranted) semantic.emeraldContainer else semantic.amberContainer
            )
        }

        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = semantic.textSecondary
        )

        FocusCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Privacy & Scope Disclosure",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                disclosurePoints.forEach { point ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(semantic.emerald)
                        )
                        Text(
                            text = point,
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.textSecondary
                        )
                    }
                }
            }
        }

        Button(
            onClick = onAction,
            enabled = !isGranted,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag(actionTag),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isGranted) semantic.emeraldContainer else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (isGranted) semantic.emerald else MaterialTheme.colorScheme.onSurface
            )
        ) {
            Text(text = actionLabel)
        }
    }
}
