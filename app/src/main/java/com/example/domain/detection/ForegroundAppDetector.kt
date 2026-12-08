package com.example.domain.detection

import android.view.accessibility.AccessibilityWindowInfo

/**
 * Resolves the active foreground user application package from accessibility window events
 * while ignoring transient IMEs, system bars, and FocusGuard overlays.
 */
class ForegroundAppDetector(
    private val ignoredPackages: Set<String> = DEFAULT_IGNORED_PACKAGES
) {
    @Volatile
    private var lastForegroundPackage: String? = null

    fun detectForegroundPackage(
        eventPackageName: String?,
        windowType: Int = AccessibilityWindowInfo.TYPE_APPLICATION,
        isWindowActive: Boolean = true,
        rootWindowPackageName: String? = null
    ): String? {
        val candidate = when {
            isValidForegroundCandidate(rootWindowPackageName, windowType, isWindowActive) -> rootWindowPackageName
            isValidForegroundCandidate(eventPackageName, windowType, isWindowActive) -> eventPackageName
            else -> null
        }

        if (candidate != null) {
            lastForegroundPackage = candidate
        }
        return lastForegroundPackage
    }

    fun currentPackage(): String? = lastForegroundPackage

    fun reset() {
        lastForegroundPackage = null
    }

    private fun isValidForegroundCandidate(
        pkg: String?,
        windowType: Int,
        isWindowActive: Boolean
    ): Boolean {
        if (pkg.isNullOrBlank()) return false
        if (!isWindowActive) return false
        if (windowType == AccessibilityWindowInfo.TYPE_INPUT_METHOD ||
            windowType == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY ||
            windowType == AccessibilityWindowInfo.TYPE_SYSTEM
        ) {
            return false
        }
        if (pkg in ignoredPackages) return false
        if (pkg.contains("inputmethod", ignoreCase = true) || pkg.contains("keyboard", ignoreCase = true)) {
            return false
        }
        return true
    }

    companion object {
        val DEFAULT_IGNORED_PACKAGES: Set<String> = setOf(
            "com.android.systemui",
            "com.google.android.inputmethod.latin",
            "com.android.inputmethod.latin",
            "com.samsung.android.honeyboard"
        )
    }
}
