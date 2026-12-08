package com.example.domain.detection

object ShortFormPackages {
    const val INSTAGRAM = "com.instagram.android"
    const val YOUTUBE = "com.google.android.youtube"

    val ALL: Set<String> = setOf(INSTAGRAM, YOUTUBE)
}

enum class ContentDetectionState {
    NORMAL_CONTENT,
    SHORT_FORM_CONTENT,
    UNKNOWN_CONTENT
}

enum class ShortFormPlatform {
    NONE,
    INSTAGRAM_REELS,
    YOUTUBE_SHORTS
}

enum class DetectionFailureReason(val label: String) {
    NONE("None"),
    NODE_TREE_UNAVAILABLE("Accessibility node tree unavailable"),
    NO_VISIBLE_NODES("No visible UI nodes reported"),
    INSUFFICIENT_SIGNALS("Single signal only — requires >= 2 corroborating signals"),
    UNRECOGNIZED_LAYOUT("Unrecognized app interface layout")
}

/**
 * Ephemeral, privacy-preserving structural node snapshot.
 * Deliberately excludes user-entered text, messages, and passwords.
 */
data class AccessibilityNodeSnapshot(
    val viewIdResourceName: String? = null,
    val className: String? = null,
    val contentDescription: String? = null,
    val isSelected: Boolean = false,
    val isScrollable: Boolean = false,
    val isVisibleToUser: Boolean = true,
    val isFullScreenBounds: Boolean = false,
    val depth: Int = 0
)

data class WindowHierarchySnapshot(
    val packageName: String,
    val windowClassName: String? = null,
    val windowType: Int = 1, // TYPE_APPLICATION
    val isWindowActive: Boolean = true,
    val nodeReadSucceeded: Boolean = true,
    val nodes: List<AccessibilityNodeSnapshot> = emptyList(),
    val eventType: Int = 0
)

data class ContentDetectionResult(
    val packageName: String,
    val state: ContentDetectionState,
    val platform: ShortFormPlatform,
    val matchedSignals: List<String> = emptyList(),
    val failureReason: DetectionFailureReason = DetectionFailureReason.NONE,
    val diagnosticMessage: String = "",
    val timestampMillis: Long = 0L
)

/**
 * Non-sensitive structural diagnostic trace entry kept strictly in memory (never written to disk).
 */
data class DiagnosticDetectionEntry(
    val timestampMillis: Long,
    val packageName: String,
    val windowClassName: String?,
    val state: ContentDetectionState,
    val platform: ShortFormPlatform,
    val failureReason: DetectionFailureReason,
    val matchedSignals: List<String>,
    val diagnosticMessage: String
)

interface ShortFormContentDetector {
    val targetPackage: String
    val platform: ShortFormPlatform
    fun detect(snapshot: WindowHierarchySnapshot, timestampMillis: Long): ContentDetectionResult
}
