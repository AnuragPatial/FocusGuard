package com.example.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.core.time.ClockProvider
import com.example.receiver.BootAndMidnightReceiver

object MidnightResetScheduler {
    const val ACTION_MIDNIGHT_RESET = "com.example.focusguard.ACTION_MIDNIGHT_RESET"
    private const val REQUEST_CODE_MIDNIGHT = 4101

    fun scheduleNextMidnightReset(context: Context, clock: ClockProvider) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, BootAndMidnightReceiver::class.java).apply {
            action = ACTION_MIDNIGHT_RESET
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_MIDNIGHT,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerAtMillis = clock.currentTimeMillis() + clock.millisUntilNextMidnight() + 1_500L
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }
}
