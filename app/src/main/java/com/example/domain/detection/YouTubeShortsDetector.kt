package com.example.domain.detection

/**
 * Modular rule configuration for YouTube Shorts detection.
 * Update resource ID tokens here when YouTube ships layout changes.
 */
data class YouTubeShortsRuleConfig(
    val shortsContainerViewIds: Set<String> = setOf(
        "reel_recycler",
        "reel_watch_fragment_root",
        "reel_player_page_container",
        "reel_player_overlay_container",
        "reel_dyn_remix",
        "reel_dyn_like",
        "reel_dyn_dislike",
        "reel_dyn_comment",
        "reel_dyn_share",
        "reel_progress_bar",
        "shorts_pivot_button",
        "reel_channel_bar"
    ),
    val shortsTabDescriptions: Set<String> = setOf(
        "shorts",
        "shorts tab"
    ),
    val shortsActionDescriptions: Set<String> = setOf(
        "remix",
        "sound",
        "use this sound",
        "like this video",
        "dislike this video",
        "view comments",
        "share"
    ),
    val shortsWindowClasses: Set<String> = setOf(
        "reelwatchactivity",
        "shortsactivity"
    ),
    val normalVideoViewIds: Set<String> = setOf(
        "watch_player",
        "next_gen_watch_layout",
        "player_fragment_container",
        "watch_while_time_bar",
        "time_bar_current_time",
        "related_chip_cloud",
        "description_panel",
        "search_edit_text",
        "results"
    ),
    val minimumPositiveSignals: Int = 2
)

/**
 * Multi-signal detector for YouTube Shorts (`com.google.android.youtube`).
 * Requires >= 2 independent signals and explicitly distinguishes normal YouTube videos,
 * Home feed, Search, and Subscriptions as NORMAL_CONTENT.
 */
class YouTubeShortsDetector(
    private val config: YouTubeShortsRuleConfig = YouTubeShortsRuleConfig()
) : ShortFormContentDetector {

    override val targetPackage: String = ShortFormPackages.YOUTUBE
    override val platform: ShortFormPlatform = ShortFormPlatform.YOUTUBE_SHORTS

    override fun detect(
        snapshot: WindowHierarchySnapshot,
        timestampMillis: Long
    ): ContentDetectionResult {
        if (snapshot.packageName != targetPackage) {
            return ContentDetectionResult(
                packageName = snapshot.packageName,
                state = ContentDetectionState.NORMAL_CONTENT,
                platform = ShortFormPlatform.NONE,
                diagnosticMessage = "Package is not YouTube",
                timestampMillis = timestampMillis
            )
        }

        if (!snapshot.nodeReadSucceeded || snapshot.nodes.isEmpty()) {
            return ContentDetectionResult(
                packageName = targetPackage,
                state = ContentDetectionState.UNKNOWN_CONTENT,
                platform = ShortFormPlatform.NONE,
                failureReason = DetectionFailureReason.NODE_TREE_UNAVAILABLE,
                diagnosticMessage = "YouTube accessibility tree unavailable (root window null or blocked); app-level daily limits still enforced.",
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
                diagnosticMessage = "No visible YouTube nodes reported during transition; app-level daily limits still enforced.",
                timestampMillis = timestampMillis
            )
        }

        // Check strong normal long-form watch player signals
        val normalWatchSignals = visibleNodes.count { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            id.contains("watch_player") ||
                id.contains("watch_while_time_bar") ||
                id.contains("next_gen_watch_layout") ||
                id.contains("time_bar_current_time")
        }

        val signals = mutableListOf<String>()

        // Signal 1: Shorts container / player resource IDs
        val matchedShortsIds = visibleNodes.mapNotNull { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            config.shortsContainerViewIds.firstOrNull { token -> id.contains(token) }
        }.toSet()
        if (matchedShortsIds.isNotEmpty()) {
            signals.add("shorts_resource_id")
        }
        if (matchedShortsIds.size >= 2) {
            signals.add("shorts_multi_overlay_ids")
        }

        // Signal 2: Selected Shorts navigation tab
        val hasSelectedShortsTab = visibleNodes.any { node ->
            val desc = node.contentDescription?.lowercase()?.trim().orEmpty()
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            node.isSelected && (
                desc in config.shortsTabDescriptions ||
                    id.contains("pivot_shorts") ||
                    id.contains("shorts_tab")
                )
        }
        if (hasSelectedShortsTab) {
            signals.add("shorts_selected_nav_tab")
        }

        // Signal 3: Vertical pager / RecyclerView structure specific to Shorts
        val hasShortsVerticalScroll = visibleNodes.any { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val cls = node.className?.lowercase().orEmpty()
            (node.isScrollable || node.isFullScreenBounds) && (
                id.contains("reel_recycler") ||
                    id.contains("reel_player") ||
                    cls.contains("viewpager")
                )
        }
        if (hasShortsVerticalScroll) {
            signals.add("shorts_vertical_feed_structure")
        }

        // Signal 4: Shorts window class
        val hasShortsWindow = snapshot.windowClassName?.lowercase()?.let { win ->
            config.shortsWindowClasses.any { token -> win.contains(token) }
        } == true
        if (hasShortsWindow) {
            signals.add("shorts_window_class")
        }

        // Signal 5: Shorts-specific action descriptions (Remix / Sound + engagement actions)
        val matchedDescriptions = visibleNodes.mapNotNull { node ->
            val desc = node.contentDescription?.lowercase()?.trim().orEmpty()
            if (desc.isEmpty()) null
            else config.shortsActionDescriptions.firstOrNull { token -> desc.contains(token) }
        }.toSet()
        if (matchedDescriptions.size >= 2 &&
            (matchedDescriptions.contains("remix") ||
                matchedDescriptions.contains("sound") ||
                matchedDescriptions.contains("use this sound"))
        ) {
            signals.add("shorts_action_controls")
        }

        // Normal long-form YouTube video player overrides ambiguous signals when Shorts IDs are absent
        if (normalWatchSignals > 0 && matchedShortsIds.isEmpty()) {
            return ContentDetectionResult(
                packageName = targetPackage,
                state = ContentDetectionState.NORMAL_CONTENT,
                platform = ShortFormPlatform.NONE,
                matchedSignals = listOf("youtube_standard_video_player"),
                diagnosticMessage = "Standard YouTube video player detected (normal usage).",
                timestampMillis = timestampMillis
            )
        }

        if (signals.size >= config.minimumPositiveSignals) {
            return ContentDetectionResult(
                packageName = targetPackage,
                state = ContentDetectionState.SHORT_FORM_CONTENT,
                platform = ShortFormPlatform.YOUTUBE_SHORTS,
                matchedSignals = signals,
                diagnosticMessage = "YouTube Shorts active (${signals.joinToString(", ")}).",
                timestampMillis = timestampMillis
            )
        }

        val hasNormalSurface = normalWatchSignals > 0 || visibleNodes.any { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val desc = node.contentDescription?.lowercase()?.trim().orEmpty()
            config.normalVideoViewIds.any { token -> id.contains(token) } ||
                (node.isSelected && (desc == "home" || desc == "subscriptions" || desc == "you" || desc == "library"))
        }

        return if (hasNormalSurface) {
            ContentDetectionResult(
                packageName = targetPackage,
                state = ContentDetectionState.NORMAL_CONTENT,
                platform = ShortFormPlatform.NONE,
                matchedSignals = listOf("youtube_normal_surface"),
                diagnosticMessage = "Normal YouTube browsing/video detected.",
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
                "No recognized Shorts or standard YouTube video IDs matched (app UI may have updated). Daily limits remain active."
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
