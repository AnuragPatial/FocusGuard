package com.example.domain.detection

/**
 * Modular rule configuration for Instagram Reels detection.
 * Rules can be updated cleanly if Instagram changes view IDs or layout structure.
 */
data class InstagramReelsRuleConfig(
    val reelsContainerViewIds: Set<String> = setOf(
        "clips_viewer_view_pager",
        "clips_video_container",
        "clips_viewer_root",
        "clips_viewer_overlay",
        "clips_media_info",
        "clips_author_info_profile_name",
        "clips_ufi_container",
        "clips_action_bar",
        "clips_video_player"
    ),
    val reelsTabViewIds: Set<String> = setOf(
        "clips_tab",
        "tab_clips"
    ),
    val reelsActionDescriptions: Set<String> = setOf(
        "remix",
        "original audio",
        "use audio",
        "reels camera",
        "like",
        "comment",
        "share"
    ),
    val reelsWindowClasses: Set<String> = setOf(
        "clipsviewer",
        "reelsviewer",
        "clipsactivity"
    ),
    val normalContentViewIds: Set<String> = setOf(
        "direct_thread",
        "direct_inbox",
        "row_thread_composer",
        "thread_fragment",
        "message_list",
        "feed_tab",
        "profile_header",
        "search_edit_text",
        "explore_grid",
        "story_viewer",
        "reel_viewer_image_view"
    ),
    val minimumPositiveSignals: Int = 2
)

/**
 * Multi-signal detector for Instagram Reels (`com.instagram.android`).
 * Never classifies based on a single keyword; requires >= 2 independent signals
 * and explicitly avoids false positives on Direct Messages, Stories, Feed, or Profile.
 */
class InstagramReelsDetector(
    private val config: InstagramReelsRuleConfig = InstagramReelsRuleConfig()
) : ShortFormContentDetector {

    override val targetPackage: String = ShortFormPackages.INSTAGRAM
    override val platform: ShortFormPlatform = ShortFormPlatform.INSTAGRAM_REELS

    override fun detect(
        snapshot: WindowHierarchySnapshot,
        timestampMillis: Long
    ): ContentDetectionResult {
        if (snapshot.packageName != targetPackage) {
            return ContentDetectionResult(
                packageName = snapshot.packageName,
                state = ContentDetectionState.NORMAL_CONTENT,
                platform = ShortFormPlatform.NONE,
                diagnosticMessage = "Package is not Instagram",
                timestampMillis = timestampMillis
            )
        }

        if (!snapshot.nodeReadSucceeded || snapshot.nodes.isEmpty()) {
            return ContentDetectionResult(
                packageName = targetPackage,
                state = ContentDetectionState.UNKNOWN_CONTENT,
                platform = ShortFormPlatform.NONE,
                failureReason = DetectionFailureReason.NODE_TREE_UNAVAILABLE,
                diagnosticMessage = "Instagram accessibility tree unavailable (root window null or blocked); app-level daily limits still enforced.",
                timestampMillis = timestampMillis
            )
        }

        val visibleNodes = snapshot.nodes.filter { it.isVisibleToUser }
        if (visibleNodes.isEmpty()) {
            return ContentDetectionResult(
                packageName = targetPackage,
                state = ContentDetectionState.UNKNOWN_CONTENT,
                platform = ShortFormPlatform.NONE,
                failureReason = DetectionFailureReason.NO_VISIBLE_NODES,
                diagnosticMessage = "No visible Instagram nodes reported during transition; app-level daily limits still enforced.",
                timestampMillis = timestampMillis
            )
        }

        // Check strong negative signals first (Direct Messages / Thread composer / Stories without Clips)
        val dmSignals = visibleNodes.count { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            id.contains("direct_thread") ||
                id.contains("direct_inbox") ||
                id.contains("row_thread_composer") ||
                id.contains("message_list")
        }
        val hasDmWindow = snapshot.windowClassName?.lowercase()?.contains("direct") == true
        if (dmSignals > 0 || hasDmWindow) {
            return ContentDetectionResult(
                packageName = targetPackage,
                state = ContentDetectionState.NORMAL_CONTENT,
                platform = ShortFormPlatform.NONE,
                matchedSignals = listOf("instagram_direct_messages"),
                diagnosticMessage = "Instagram Direct Messages detected (normal usage).",
                timestampMillis = timestampMillis
            )
        }

        val signals = mutableListOf<String>()

        // Signal 1: Clips / Reels container resource IDs
        val hasReelsContainerId = visibleNodes.any { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            config.reelsContainerViewIds.any { token -> id.contains(token) }
        }
        if (hasReelsContainerId) {
            signals.add("reels_resource_id")
        }

        // Signal 2: Selected Reels bottom navigation tab
        val hasSelectedReelsTab = visibleNodes.any { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val desc = node.contentDescription?.lowercase().orEmpty()
            node.isSelected && (
                config.reelsTabViewIds.any { token -> id.contains(token) } ||
                    desc == "reels" || desc.startsWith("reels tab")
                )
        }
        if (hasSelectedReelsTab) {
            signals.add("reels_selected_nav_tab")
        }

        // Signal 3: Vertical pager / fullscreen scrollable video structure
        val hasVerticalVideoPager = visibleNodes.any { node ->
            val cls = node.className?.lowercase().orEmpty()
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            (node.isScrollable || node.isFullScreenBounds) && (
                cls.contains("viewpager") ||
                    id.contains("view_pager") ||
                    id.contains("clips_viewer")
                )
        }
        if (hasVerticalVideoPager) {
            signals.add("reels_vertical_pager_structure")
        }

        // Signal 4: Window / Activity class matches Clips viewer
        val hasReelsWindow = snapshot.windowClassName?.lowercase()?.let { win ->
            config.reelsWindowClasses.any { token -> win.contains(token) }
        } == true
        if (hasReelsWindow) {
            signals.add("reels_window_class")
        }

        // Signal 5: Multiple Reels interaction controls (audio / remix / UFI actions)
        val matchedControlDescriptions = visibleNodes.mapNotNull { node ->
            val desc = node.contentDescription?.lowercase()?.trim().orEmpty()
            if (desc.isEmpty()) null
            else config.reelsActionDescriptions.firstOrNull { token -> desc.contains(token) }
        }.toSet()
        if (matchedControlDescriptions.size >= 2 &&
            (matchedControlDescriptions.contains("original audio") ||
                matchedControlDescriptions.contains("use audio") ||
                matchedControlDescriptions.contains("remix") ||
                matchedControlDescriptions.contains("reels camera"))
        ) {
            signals.add("reels_action_overlay_controls")
        }

        if (signals.size >= config.minimumPositiveSignals) {
            return ContentDetectionResult(
                packageName = targetPackage,
                state = ContentDetectionState.SHORT_FORM_CONTENT,
                platform = ShortFormPlatform.INSTAGRAM_REELS,
                matchedSignals = signals,
                diagnosticMessage = "Instagram Reels active (${signals.joinToString(", ")}).",
                timestampMillis = timestampMillis
            )
        }

        // Identify known normal Instagram screens (Feed, Profile, Explore, Stories)
        val hasNormalScreenSignal = visibleNodes.any { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val desc = node.contentDescription?.lowercase().orEmpty()
            (node.isSelected && (id.contains("feed_tab") || id.contains("profile_tab") || id.contains("search_tab") || desc == "home" || desc == "profile")) ||
                config.normalContentViewIds.any { token -> id.contains(token) }
        }

        return if (hasNormalScreenSignal) {
            ContentDetectionResult(
                packageName = targetPackage,
                state = ContentDetectionState.NORMAL_CONTENT,
                platform = ShortFormPlatform.NONE,
                matchedSignals = listOf("instagram_normal_surface"),
                diagnosticMessage = "Normal Instagram usage detected.",
                timestampMillis = timestampMillis
            )
        } else {
            val reason = if (signals.isNotEmpty()) {
                DetectionFailureReason.INSUFFICIENT_SIGNALS
            } else {
                DetectionFailureReason.UNRECOGNIZED_LAYOUT
            }
            val detail = if (signals.isNotEmpty()) {
                "Only 1 signal matched (${signals.joinToString(", ")}); requires >= ${config.minimumPositiveSignals} signals to avoid false positives. Daily limits remain active."
            } else {
                "No recognized Reels or normal Instagram surface IDs matched (app UI may have updated). Daily limits remain active."
            }
            ContentDetectionResult(
                packageName = targetPackage,
                state = ContentDetectionState.UNKNOWN_CONTENT,
                platform = ShortFormPlatform.NONE,
                matchedSignals = signals,
                failureReason = reason,
                diagnosticMessage = detail,
                timestampMillis = timestampMillis
            )
        }
    }
}
