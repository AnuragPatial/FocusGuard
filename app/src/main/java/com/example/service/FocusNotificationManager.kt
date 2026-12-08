package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.FocusGuardSettings
import com.example.domain.detection.ShortFormPlatform

class FocusNotificationManager(
    private val context: Context
) {
    private val manager: NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        ensureChannels()
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_REMINDERS,
                context.getString(R.string.channel_reminders_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_reminders_desc)
            },
            NotificationChannel(
                CHANNEL_WARNINGS,
                context.getString(R.string.channel_warnings_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_warnings_desc)
            },
            NotificationChannel(
                CHANNEL_RESTRICTIONS,
                context.getString(R.string.channel_restrictions_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_restrictions_desc)
            },
            NotificationChannel(
                CHANNEL_PROTECTION,
                context.getString(R.string.channel_protection_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_protection_desc)
            }
        )
        channels.forEach { manager.createNotificationChannel(it) }
    }

    fun showContinuousReminder(
        appName: String,
        continuousMinutes: Int,
        dailyUsedMinutes: Int,
        dailyLimitMinutes: Int,
        settings: FocusGuardSettings
    ) {
        if (!settings.remindersEnabled || !canPostNotifications()) return
        val remaining = (dailyLimitMinutes - dailyUsedMinutes).coerceAtLeast(0)
        postNotification(
            channelId = CHANNEL_REMINDERS,
            notificationId = ID_REMINDER,
            title = "$continuousMinutes min continuous in $appName",
            body = "You have $remaining min left today out of $dailyLimitMinutes min. You can keep using $appName or take a quick breather."
        )
    }

    fun showShortFormWarning(
        platform: ShortFormPlatform,
        elapsedMinutes: Int,
        remainingMinutes: Int,
        isFinalWarning: Boolean,
        settings: FocusGuardSettings
    ) {
        if (!settings.shortFormWarningsEnabled || !canPostNotifications()) return
        val label = platformLabel(platform)
        val title = if (isFinalWarning) {
            "Final warning: $remainingMinutes min left in $label"
        } else {
            "$elapsedMinutes min of short-form video reached"
        }
        val body = if (isFinalWarning) {
            "Short-form video will automatically exit shortly for a mandatory ${settings.effectiveMandatoryBreakMinutes}-minute break."
        } else {
            "$remainingMinutes minutes remaining in your shared Reels & Shorts session."
        }
        postNotification(
            channelId = CHANNEL_WARNINGS,
            notificationId = ID_SHORT_FORM_WARNING,
            title = title,
            body = body
        )
    }

    fun showShortFormBlocked(
        platform: ShortFormPlatform,
        cooldownMinutes: Int,
        settings: FocusGuardSettings
    ) {
        if (!settings.restrictionAlertsEnabled || !canPostNotifications()) return
        val label = platformLabel(platform)
        postNotification(
            channelId = CHANNEL_RESTRICTIONS,
            notificationId = ID_RESTRICTION,
            title = "$label paused for $cooldownMinutes min",
            body = "Shared short-form session limit reached. Normal app browsing remains available within your daily limit."
        )
    }

    fun showDailyLimitBlocked(
        appName: String,
        limitMinutes: Int,
        settings: FocusGuardSettings
    ) {
        if (!settings.restrictionAlertsEnabled || !canPostNotifications()) return
        postNotification(
            channelId = CHANNEL_RESTRICTIONS,
            notificationId = ID_RESTRICTION,
            title = "$appName daily limit reached",
            body = "You reached your $limitMinutes-minute daily allowance. Access resets at local midnight."
        )
    }

    fun showProtectionDisabled(missingPermissions: List<String>) {
        if (!canPostNotifications()) return
        val missingText = if (missingPermissions.isEmpty()) {
            "Required system permissions"
        } else {
            missingPermissions.joinToString(" and ")
        }
        postNotification(
            channelId = CHANNEL_PROTECTION,
            notificationId = ID_PROTECTION_DISABLED,
            title = "FocusGuard protection disabled",
            body = "$missingText revoked. Open FocusGuard to restore screen-time enforcement."
        )
    }

    fun clearProtectionDisabledAlert() {
        NotificationManagerCompat.from(context).cancel(ID_PROTECTION_DISABLED)
    }

    private fun postNotification(
        channelId: String,
        notificationId: Int,
        title: String,
        body: String
    ) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun platformLabel(platform: ShortFormPlatform): String = when (platform) {
        ShortFormPlatform.INSTAGRAM_REELS -> "Instagram Reels"
        ShortFormPlatform.YOUTUBE_SHORTS -> "YouTube Shorts"
        ShortFormPlatform.NONE -> "Short-Form Video"
    }

    companion object {
        const val CHANNEL_REMINDERS = "focusguard_reminders"
        const val CHANNEL_WARNINGS = "focusguard_warnings"
        const val CHANNEL_RESTRICTIONS = "focusguard_restrictions"
        const val CHANNEL_PROTECTION = "focusguard_protection"

        private const val ID_REMINDER = 1001
        private const val ID_SHORT_FORM_WARNING = 1002
        private const val ID_RESTRICTION = 1003
        private const val ID_PROTECTION_DISABLED = 1004
    }
}
