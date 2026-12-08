package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.FocusGuardApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Automatically applies default usage rules (120 min daily / 15 min reminders)
 * to newly installed user-facing applications.
 */
class PackageInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? FocusGuardApplication ?: return
        val pkg = intent?.data?.schemeSpecificPart ?: return
        val action = intent.action ?: return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    Intent.ACTION_PACKAGE_ADDED -> {
                        app.container.applicationRegistry.onPackageInstalled(pkg)
                    }
                    Intent.ACTION_PACKAGE_REMOVED -> {
                        val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                        if (!replacing) {
                            app.container.applicationRegistry.onPackageRemoved(pkg)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
