package com.example.domain.detection

import com.example.core.time.ClockProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DetectorHealthSnapshot(
    val lastResult: ContentDetectionResult? = null,
    val lastWindowClassName: String? = null,
    val instagramStatus: ContentDetectionState = ContentDetectionState.NORMAL_CONTENT,
    val instagramFailureReason: DetectionFailureReason = DetectionFailureReason.NONE,
    val instagramDiagnostic: String = "Ready — awaiting Instagram activity",
    val youtubeStatus: ContentDetectionState = ContentDetectionState.NORMAL_CONTENT,
    val youtubeFailureReason: DetectionFailureReason = DetectionFailureReason.NONE,
    val youtubeDiagnostic: String = "Ready — awaiting YouTube activity",
    val unknownDetectionCountToday: Int = 0,
    val recentDiagnosticEntries: List<DiagnosticDetectionEntry> = emptyList()
)

class ContentDetectionEngine(
    private val clock: ClockProvider,
    val foregroundAppDetector: ForegroundAppDetector = ForegroundAppDetector(),
    private val detectors: Map<String, ShortFormContentDetector> = mapOf(
        ShortFormPackages.INSTAGRAM to InstagramReelsDetector(),
        ShortFormPackages.YOUTUBE to YouTubeShortsDetector()
    )
) {
    private val _healthState = MutableStateFlow(DetectorHealthSnapshot())
    val healthState: StateFlow<DetectorHealthSnapshot> = _healthState.asStateFlow()

    fun analyze(snapshot: WindowHierarchySnapshot): ContentDetectionResult {
        val now = clock.currentTimeMillis()
        val detector = detectors[snapshot.packageName]
        val result = if (detector != null) {
            detector.detect(snapshot, now)
        } else {
            ContentDetectionResult(
                packageName = snapshot.packageName,
                state = ContentDetectionState.NORMAL_CONTENT,
                platform = ShortFormPlatform.NONE,
                failureReason = DetectionFailureReason.NONE,
                diagnosticMessage = "Standard application foreground.",
                timestampMillis = now
            )
        }

        val current = _healthState.value
        val unknownIncrement = if (result.state == ContentDetectionState.UNKNOWN_CONTENT) 1 else 0

        val updatedEntries = if (detector != null || result.state == ContentDetectionState.UNKNOWN_CONTENT) {
            val newEntry = DiagnosticDetectionEntry(
                timestampMillis = now,
                packageName = result.packageName,
                windowClassName = snapshot.windowClassName,
                state = result.state,
                platform = result.platform,
                failureReason = result.failureReason,
                matchedSignals = result.matchedSignals,
                diagnosticMessage = result.diagnosticMessage
            )
            val prevTop = current.recentDiagnosticEntries.firstOrNull()
            val isDuplicateConsecutive = prevTop != null &&
                prevTop.packageName == newEntry.packageName &&
                prevTop.state == newEntry.state &&
                prevTop.failureReason == newEntry.failureReason &&
                prevTop.matchedSignals == newEntry.matchedSignals

            if (isDuplicateConsecutive) {
                current.recentDiagnosticEntries
            } else {
                (listOf(newEntry) + current.recentDiagnosticEntries).take(MAX_IN_MEMORY_ENTRIES)
            }
        } else {
            current.recentDiagnosticEntries
        }

        _healthState.value = when (snapshot.packageName) {
            ShortFormPackages.INSTAGRAM -> current.copy(
                lastResult = result,
                lastWindowClassName = snapshot.windowClassName,
                instagramStatus = result.state,
                instagramFailureReason = result.failureReason,
                instagramDiagnostic = result.diagnosticMessage,
                unknownDetectionCountToday = current.unknownDetectionCountToday + unknownIncrement,
                recentDiagnosticEntries = updatedEntries
            )
            ShortFormPackages.YOUTUBE -> current.copy(
                lastResult = result,
                lastWindowClassName = snapshot.windowClassName,
                youtubeStatus = result.state,
                youtubeFailureReason = result.failureReason,
                youtubeDiagnostic = result.diagnosticMessage,
                unknownDetectionCountToday = current.unknownDetectionCountToday + unknownIncrement,
                recentDiagnosticEntries = updatedEntries
            )
            else -> current.copy(
                lastResult = result,
                lastWindowClassName = snapshot.windowClassName,
                recentDiagnosticEntries = updatedEntries
            )
        }
        return result
    }

    fun clearDiagnosticTrace() {
        _healthState.value = _healthState.value.copy(recentDiagnosticEntries = emptyList())
    }

    fun resetDailyDiagnostics() {
        _healthState.value = DetectorHealthSnapshot()
    }

    companion object {
        const val MAX_IN_MEMORY_ENTRIES = 30
    }
}
