package com.example.domain.permissions

import android.Manifest
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.service.FocusGuardAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PermissionStatus(
    val usageAccessGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val notificationsGranted: Boolean = false
) {
    val isProtectionReady: Boolean
        get() = usageAccessGranted && accessibilityEnabled

    val allRecommendedGranted: Boolean
        get() = usageAccessGranted && accessibilityEnabled && notificationsGranted

    val missingRequiredPermissions: List<String>
        get() = buildList {
            if (!usageAccessGranted) add("Usage Access")
            if (!accessibilityEnabled) add("Accessibility Service")
        }
}

interface PermissionChecker {
    val permissionStatus: StateFlow<PermissionStatus>
    fun refresh(): PermissionStatus
}

class PermissionManager(
    private val context: Context
) : PermissionChecker {

    private val _permissionStatus = MutableStateFlow(computeStatus())
    override val permissionStatus: StateFlow<PermissionStatus> = _permissionStatus.asStateFlow()

    override fun refresh(): PermissionStatus {
        val status = computeStatus()
        _permissionStatus.value = status
        return status
    }

    private fun computeStatus(): PermissionStatus {
        return PermissionStatus(
            usageAccessGranted = isUsageStatsGranted(),
            accessibilityEnabled = isAccessibilityServiceEnabled(),
            notificationsGranted = isNotificationsGranted()
        )
    }

    fun isUsageStatsGranted(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        if (FocusGuardAccessibilityService.isRunning.value) return true
        val expectedComponent = ComponentName(context, FocusGuardAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val expectedFlattened = expectedComponent.flattenToString()
        val expectedShort = expectedComponent.flattenToShortString()
        return enabledServices.split(':').any { entry ->
            entry.equals(expectedFlattened, ignoreCase = true) ||
                entry.equals(expectedShort, ignoreCase = true)
        }
    }

    fun isNotificationsGranted(): Boolean {
        val postPermissionOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return postPermissionOk && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun createUsageAccessIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createAccessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createNotificationSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
