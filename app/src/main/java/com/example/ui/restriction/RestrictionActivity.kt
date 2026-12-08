package com.example.ui.restriction

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.FocusGuardApplication
import com.example.data.preferences.FocusGuardSettings
import com.example.ui.components.DurationFormatter
import com.example.ui.components.FocusCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.FocusGuardTheme
import com.example.ui.theme.LocalFocusGuardColors
import com.example.ui.theme.MonoDisplayLarge
import com.example.ui.theme.MonoTitle
import kotlinx.coroutines.delay

/**
 * Full-screen restriction lockout screen launched when an application reaches its daily limit
 * or when short-form video cooldown is active. Intentionally offers NO bypass button.
 */
class RestrictionActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val restrictedTarget = intent.getStringExtra(EXTRA_TARGET) ?: "Restricted Content"
        val reason = intent.getStringExtra(EXTRA_REASON) ?: "Usage restriction active"
        val usedMinutes = intent.getIntExtra(EXTRA_USED_MINUTES, 0)
        val limitMinutes = intent.getIntExtra(EXTRA_LIMIT_MINUTES, 120)
        val initialRemainingMs = intent.getLongExtra(EXTRA_REMAINING_MILLIS, 5 * 60_000L)
        val isShortFormCooldown = intent.getBooleanExtra(EXTRA_IS_SHORT_FORM, false)

        val container = (application as? FocusGuardApplication)?.container

        setContent {
            val settings by (container?.repository?.settingsFlow
                ?.collectAsStateWithLifecycle(initialValue = FocusGuardSettings())
                ?: remember { androidx.compose.runtime.mutableStateOf(FocusGuardSettings()) })

            FocusGuardTheme(themeMode = settings.themeMode) {
                BackHandler {
                    navigateToHome()
                }
                RestrictionScreenContent(
                    restrictedTarget = restrictedTarget,
                    reason = reason,
                    usedMinutes = usedMinutes,
                    limitMinutes = limitMinutes,
                    initialRemainingMillis = initialRemainingMs,
                    isShortFormCooldown = isShortFormCooldown,
                    onReturnHome = ::navigateToHome
                )
            }
        }
    }

    private fun navigateToHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { startActivity(homeIntent) }
        finish()
    }

    companion object {
        private const val EXTRA_TARGET = "extra_restricted_target"
        private const val EXTRA_REASON = "extra_restriction_reason"
        private const val EXTRA_USED_MINUTES = "extra_used_minutes"
        private const val EXTRA_LIMIT_MINUTES = "extra_limit_minutes"
        private const val EXTRA_REMAINING_MILLIS = "extra_remaining_millis"
        private const val EXTRA_IS_SHORT_FORM = "extra_is_short_form"

        fun createIntent(
            context: Context,
            restrictedTarget: String,
            reason: String,
            usedMinutes: Int,
            limitMinutes: Int,
            remainingMillis: Long,
            isShortFormCooldown: Boolean
        ): Intent = Intent(context, RestrictionActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_TARGET, restrictedTarget)
            putExtra(EXTRA_REASON, reason)
            putExtra(EXTRA_USED_MINUTES, usedMinutes)
            putExtra(EXTRA_LIMIT_MINUTES, limitMinutes)
            putExtra(EXTRA_REMAINING_MILLIS, remainingMillis)
            putExtra(EXTRA_IS_SHORT_FORM, isShortFormCooldown)
        }
    }
}

@Composable
fun RestrictionScreenContent(
    restrictedTarget: String,
    reason: String,
    usedMinutes: Int,
    limitMinutes: Int,
    initialRemainingMillis: Long,
    isShortFormCooldown: Boolean,
    onReturnHome: () -> Unit
) {
    val semantic = LocalFocusGuardColors.current
    var remainingMs by remember(initialRemainingMillis) { mutableLongStateOf(initialRemainingMillis.coerceAtLeast(0L)) }

    LaunchedEffect(initialRemainingMillis) {
        while (remainingMs > 0L) {
            delay(1_000L)
            remainingMs = (remainingMs - 1_000L).coerceAtLeast(0L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(semantic.redContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Block,
                    contentDescription = "Restriction active",
                    tint = semantic.red,
                    modifier = Modifier.size(36.dp)
                )
            }

            StatusPill(
                label = if (isShortFormCooldown) "Short-Form Cooldown · No Bypass" else "Daily Limit Active",
                accentColor = semantic.red,
                containerColor = semantic.redContainer
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = restrictedTarget,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("restriction_target_title")
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodyLarge,
                    color = semantic.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("restriction_reason_text")
                )
            }

            FocusCard(borderColor = semantic.red.copy(alpha = 0.45f)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = if (isShortFormCooldown) "COOLDOWN REMAINING" else "RESETS AT MIDNIGHT IN",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.textSecondary
                    )
                    Text(
                        text = DurationFormatter.formatCountdown(remainingMs),
                        style = MonoDisplayLarge,
                        color = semantic.red,
                        modifier = Modifier.testTag("restriction_countdown")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Usage Consumed",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.textSecondary
                            )
                            Text(
                                text = DurationFormatter.formatMinutesInt(usedMinutes),
                                style = MonoTitle,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Configured Limit",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.textSecondary
                            )
                            Text(
                                text = DurationFormatter.formatMinutesInt(limitMinutes),
                                style = MonoTitle,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (isShortFormCooldown) {
                Text(
                    text = "Normal Instagram and YouTube features stay accessible within their daily app limits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.textSecondary,
                    textAlign = TextAlign.Center
                )
            }

            // Strictly one primary exit action: Return to Home (no bypass button!)
            Button(
                onClick = onReturnHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("restriction_return_home_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = semantic.emerald,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Filled.Home,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = "Return to Home",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
