package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.FocusGuardApplication
import com.example.service.MidnightResetScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Restores persisted usage/restrictions after device reboot and performs local midnight
 * resets & Strict Mode pending limit promotions.
 */
class BootAndMidnightReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? FocusGuardApplication ?: return
        val container = app.container
        val action = intent?.action ?: return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    MidnightResetScheduler.ACTION_MIDNIGHT_RESET,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> {
                        container.usageMonitoringEngine.onMidnightRollover()
                    }
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_LOCKED_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED -> {
                        container.usageMonitoringEngine.initialize()
                    }
                }
                MidnightResetScheduler.scheduleNextMidnightReset(context.applicationContext, container.clock)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
