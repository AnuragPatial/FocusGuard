package com.example.domain.registry

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.example.core.time.ClockProvider
import com.example.data.local.AppRuleEntity
import com.example.data.repository.UsageRepository

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val isEssential: Boolean
)

interface PackageDiscoverySource {
    fun discoverLaunchableApps(): List<InstalledAppInfo>
    fun resolveAppInfo(packageName: String): InstalledAppInfo?
    fun getEssentialPackages(): Set<String>
}

class AndroidPackageDiscoverySource(
    private val context: Context
) : PackageDiscoverySource {

    private val packageManager: PackageManager = context.packageManager

    override fun getEssentialPackages(): Set<String> {
        val essentials = mutableSetOf(
            context.packageName,
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.emergency",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.incallui",
            "com.samsung.android.dialer",
            "com.samsung.android.incallui",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.inputmethod.latin",
            "com.google.android.inputmethod.latin"
        )

        // Add default and installed home launchers
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        packageManager.queryIntentActivities(homeIntent, 0).forEach { resolveInfo ->
            resolveInfo.activityInfo?.packageName?.let { essentials.add(it) }
        }

        // Add dialer and emergency call handlers
        val dialIntent = Intent(Intent.ACTION_DIAL)
        packageManager.queryIntentActivities(dialIntent, 0).forEach { resolveInfo ->
            resolveInfo.activityInfo?.packageName?.let { essentials.add(it) }
        }

        val emergencyIntent = Intent("android.intent.action.CALL_EMERGENCY")
        packageManager.queryIntentActivities(emergencyIntent, 0).forEach { resolveInfo ->
            resolveInfo.activityInfo?.packageName?.let { essentials.add(it) }
        }

        return essentials
    }

    override fun discoverLaunchableApps(): List<InstalledAppInfo> {
        val essentials = getEssentialPackages()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = packageManager.queryIntentActivities(launcherIntent, 0)
        val seen = LinkedHashMap<String, InstalledAppInfo>()

        for (resolveInfo in activities) {
            val pkg = resolveInfo.activityInfo?.packageName ?: continue
            if (seen.containsKey(pkg)) continue
            val label = resolveInfo.loadLabel(packageManager)?.toString()?.takeIf { it.isNotBlank() }
                ?: pkg
            seen[pkg] = InstalledAppInfo(
                packageName = pkg,
                appName = label,
                isEssential = pkg in essentials
            )
        }
        return seen.values.sortedBy { it.appName.lowercase() }
    }

    override fun resolveAppInfo(packageName: String): InstalledAppInfo? {
        val essentials = getEssentialPackages()
        return runCatching {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            val label = packageManager.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() }
                ?: packageName
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent == null && packageName !in essentials) {
                null
            } else {
                InstalledAppInfo(
                    packageName = packageName,
                    appName = label,
                    isEssential = packageName in essentials
                )
            }
        }.getOrNull()
    }
}

class ApplicationRegistry(
    private val discoverySource: PackageDiscoverySource,
    private val repository: UsageRepository,
    private val clock: ClockProvider
) {
    @Volatile
    private var cachedEssentials: Set<String> = emptySet()

    fun isEssentialPackage(packageName: String): Boolean {
        if (cachedEssentials.isEmpty()) {
            cachedEssentials = discoverySource.getEssentialPackages()
        }
        return packageName in cachedEssentials ||
            packageName.startsWith("com.android.systemui") ||
            packageName == "com.android.settings" ||
            packageName == "com.android.emergency" ||
            packageName == "com.android.phone" ||
            packageName == "com.android.server.telecom"
    }

    suspend fun syncInstalledApplications(): List<AppRuleEntity> {
        cachedEssentials = discoverySource.getEssentialPackages()
        val discovered = discoverySource.discoverLaunchableApps()
        val existingByPkg = repository.getAllAppRules().associateBy { it.packageName }
        val settings = repository.getSettings()
        val now = clock.currentTimeMillis()

        val discoveredPackages = discovered.map { it.packageName }.toSet()
        val toUpsert = mutableListOf<AppRuleEntity>()

        for (app in discovered) {
            if (app.isEssential) {
                // Essential system apps, launcher, Settings, emergency, and FocusGuard are excluded
                val existing = existingByPkg[app.packageName]
                if (existing != null && !existing.isEssential) {
                    toUpsert.add(
                        existing.copy(
                            isEssential = true,
                            isExempt = true,
                            isInstalled = false,
                            updatedAtMillis = now
                        )
                    )
                }
                continue
            }

            val existing = existingByPkg[app.packageName]
            if (existing == null) {
                toUpsert.add(
                    AppRuleEntity(
                        packageName = app.packageName,
                        appName = app.appName,
                        dailyLimitMinutes = settings.defaultDailyLimitMinutes,
                        hasCustomLimit = false,
                        isExempt = false,
                        isEssential = false,
                        isInstalled = true,
                        installedAtMillis = now,
                        updatedAtMillis = now
                    )
                )
            } else {
                val updatedLimit = if (existing.hasCustomLimit) {
                    existing.dailyLimitMinutes
                } else {
                    settings.defaultDailyLimitMinutes
                }
                toUpsert.add(
                    existing.copy(
                        appName = app.appName,
                        dailyLimitMinutes = updatedLimit,
                        isEssential = false,
                        isInstalled = true,
                        updatedAtMillis = now
                    )
                )
            }
        }

        // Mark uninstalled apps
        for ((pkg, rule) in existingByPkg) {
            if (pkg !in discoveredPackages && rule.isInstalled) {
                toUpsert.add(rule.copy(isInstalled = false, updatedAtMillis = now))
            }
        }

        if (toUpsert.isNotEmpty()) {
            repository.upsertAppRules(toUpsert)
        }
        return toUpsert.filter { it.isInstalled && !it.isEssential }
    }

    suspend fun onPackageInstalled(packageName: String): AppRuleEntity? {
        cachedEssentials = discoverySource.getEssentialPackages()
        if (isEssentialPackage(packageName)) return null
        val appInfo = discoverySource.resolveAppInfo(packageName) ?: return null
        if (appInfo.isEssential) return null

        val existing = repository.getAppRule(packageName)
        val settings = repository.getSettings()
        val now = clock.currentTimeMillis()
        val rule = if (existing != null) {
            existing.copy(
                appName = appInfo.appName,
                isInstalled = true,
                isEssential = false,
                updatedAtMillis = now
            )
        } else {
            AppRuleEntity(
                packageName = appInfo.packageName,
                appName = appInfo.appName,
                dailyLimitMinutes = settings.defaultDailyLimitMinutes,
                hasCustomLimit = false,
                isExempt = false,
                isEssential = false,
                isInstalled = true,
                installedAtMillis = now,
                updatedAtMillis = now
            )
        }
        repository.upsertAppRule(rule)
        return rule
    }

    suspend fun onPackageRemoved(packageName: String) {
        repository.markAppUninstalled(packageName)
    }

    suspend fun resolveAppDisplayName(packageName: String): String {
        repository.getAppRule(packageName)?.let { return it.appName }
        discoverySource.resolveAppInfo(packageName)?.let { return it.appName }
        return packageName.substringAfterLast('.')
    }
}
