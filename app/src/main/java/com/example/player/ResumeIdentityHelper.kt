package com.example.player

import com.example.data.local.db.PlaybackHistoryEntity
import com.example.domain.model.ResumeBehavior
import com.example.util.Formatters
import kotlin.math.abs

data class MediaIdentitySignature(
    val uri: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val dateModifiedSec: Long,
    val mediaStoreId: Long,
    val durationMs: Long,
)

sealed class ResumeDecision {
    abstract val statusLabel: String
    abstract val failureReason: String?

    data class AutoResume(
        val positionMs: Long,
        override val statusLabel: String,
        override val failureReason: String? = null,
    ) : ResumeDecision()

    data class AskUser(
        val positionMs: Long,
        override val statusLabel: String,
        override val failureReason: String? = null,
    ) : ResumeDecision()

    data class StartFresh(
        val wasExplicitRestart: Boolean = false,
        override val statusLabel: String,
        override val failureReason: String? = null,
    ) : ResumeDecision()
}

object ResumeIdentityHelper {

    private const val MIN_RESUME_THRESHOLD_MS = 3_000L
    private const val NEAR_END_THRESHOLD_MS = 5_000L
    private const val DURATION_TOLERANCE_MS = 3_000L

    fun evaluateResumeEligibility(
        history: PlaybackHistoryEntity?,
        current: MediaIdentitySignature,
        behavior: ResumeBehavior,
        explicitStartPosMs: Long,
        sourceExists: Boolean,
    ): ResumeDecision {
        if (!sourceExists) {
            return ResumeDecision.StartFresh(
                statusLabel = "Unavailable (missing file)",
                failureReason = "Source media is missing or inaccessible.",
            )
        }

        // Explicit start position requested (e.g., Continue Watching card or bookmark jump)
        if (explicitStartPosMs >= 0L) {
            val effectiveDur = current.durationMs.takeIf { it > 0L } ?: history?.durationMs ?: 0L
            val clamped = VideoSeekHelper.clampSeekTarget(explicitStartPosMs, effectiveDur)
            if (clamped > 0L && effectiveDur > 0L && clamped >= effectiveDur - NEAR_END_THRESHOLD_MS) {
                return ResumeDecision.StartFresh(
                    statusLabel = "Completed (starting from 0:00)",
                )
            }
            // If file at URI was clearly replaced, reject stale explicit history position
            val mismatch = detectFileReplacement(history, current)
            if (mismatch != null && explicitStartPosMs > 0L && history != null && history.lastPositionMs == explicitStartPosMs) {
                return ResumeDecision.StartFresh(
                    statusLabel = "Skipped (file changed)",
                    failureReason = mismatch,
                )
            }
            return if (clamped > 0L) {
                ResumeDecision.AutoResume(
                    positionMs = clamped,
                    statusLabel = "Resumed at ${Formatters.formatDuration(clamped)}",
                )
            } else {
                ResumeDecision.StartFresh(statusLabel = "Started from beginning")
            }
        }

        if (behavior == ResumeBehavior.START_OVER) {
            return ResumeDecision.StartFresh(
                wasExplicitRestart = false,
                statusLabel = "Configured to start over",
            )
        }

        if (history == null) {
            return ResumeDecision.StartFresh(statusLabel = "First playback (no saved progress)")
        }

        if (history.explicitlyRestarted) {
            return ResumeDecision.StartFresh(
                wasExplicitRestart = true,
                statusLabel = "Restarted from beginning by user",
            )
        }

        detectFileReplacement(history, current)?.let { mismatchReason ->
            return ResumeDecision.StartFresh(
                statusLabel = "Skipped (file replaced)",
                failureReason = mismatchReason,
            )
        }

        val savedPos = history.lastPositionMs
        if (savedPos <= MIN_RESUME_THRESHOLD_MS) {
            return ResumeDecision.StartFresh(statusLabel = "No significant saved progress")
        }

        val effectiveDuration = current.durationMs.takeIf { it > 0L }
            ?: history.durationMs.takeIf { it > 0L }
            ?: 0L

        if (effectiveDuration > 0L && savedPos >= effectiveDuration - NEAR_END_THRESHOLD_MS) {
            return ResumeDecision.StartFresh(
                statusLabel = "Previously completed",
            )
        }

        val safePos = if (effectiveDuration > 0L) {
            VideoSeekHelper.clampSeekTarget(savedPos, effectiveDuration)
        } else {
            savedPos
        }

        return when (behavior) {
            ResumeBehavior.ALWAYS_RESUME -> ResumeDecision.AutoResume(
                positionMs = safePos,
                statusLabel = "Resumed from ${Formatters.formatDuration(safePos)}",
            )
            ResumeBehavior.ASK -> ResumeDecision.AskUser(
                positionMs = safePos,
                statusLabel = "Saved at ${Formatters.formatDuration(safePos)} (awaiting choice)",
            )
            ResumeBehavior.START_OVER -> ResumeDecision.StartFresh(statusLabel = "Configured to start over")
        }
    }

    fun detectFileReplacement(
        history: PlaybackHistoryEntity?,
        current: MediaIdentitySignature,
    ): String? {
        if (history == null) return null
        if (history.fileSizeBytes > 0L && current.fileSizeBytes > 0L &&
            history.fileSizeBytes != current.fileSizeBytes
        ) {
            return "Saved position discarded: file size changed (${history.fileSizeBytes} B → ${current.fileSizeBytes} B)."
        }
        if (history.dateModifiedSec > 0L && current.dateModifiedSec > 0L &&
            history.dateModifiedSec != current.dateModifiedSec
        ) {
            return "Saved position discarded: file modified timestamp changed."
        }
        if (history.durationMs > 0L && current.durationMs > 0L &&
            abs(history.durationMs - current.durationMs) > DURATION_TOLERANCE_MS
        ) {
            return "Saved position discarded: media duration changed."
        }
        return null
    }

    fun validateLateDuration(savedOrTargetPosMs: Long, resolvedDurationMs: Long): Long? {
        if (resolvedDurationMs <= 0L || savedOrTargetPosMs <= 0L) return null
        if (savedOrTargetPosMs >= resolvedDurationMs - NEAR_END_THRESHOLD_MS) {
            return 0L // Saved position is past/at the end of actual duration; restart safely
        }
        return VideoSeekHelper.clampSeekTarget(savedOrTargetPosMs, resolvedDurationMs)
    }
}
