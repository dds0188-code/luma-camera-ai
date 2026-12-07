package com.luma.camera.analysis

/**
 * Prevents short-lived detector/noise changes from making live lighting advice flicker.
 * A new condition must be observed consistently before replacing the current advice.
 */
class SubjectLightingStabilizer(
    private val confirmationsRequired: Int = 2,
    private val smoothingAlpha: Double = 0.35
) {
    private var current: SubjectLightingResult? = null
    private var pendingCondition: String? = null
    private var pendingCount = 0

    init {
        require(confirmationsRequired >= 1)
        require(smoothingAlpha in 0.0..1.0)
    }

    fun update(next: SubjectLightingResult): SubjectLightingResult {
        val previous = current
        if (previous == null) {
            current = next
            return next
        }

        if (next.condition != previous.condition) {
            if (pendingCondition == next.condition) {
                pendingCount++
            } else {
                pendingCondition = next.condition
                pendingCount = 1
            }
            if (pendingCount < confirmationsRequired) return previous
            current = next
            clearPending()
            return next
        }

        clearPending()
        val alpha = smoothingAlpha
        val smoothed = next.copy(
            subjectLuminance = blend(previous.subjectLuminance, next.subjectLuminance, alpha),
            surroundingLuminance = blend(previous.surroundingLuminance, next.surroundingLuminance, alpha),
            subjectShadowPercent = blend(previous.subjectShadowPercent, next.subjectShadowPercent, alpha),
            subjectHighlightPercent = blend(previous.subjectHighlightPercent, next.subjectHighlightPercent, alpha),
            leftRightDifference = blend(previous.leftRightDifference, next.leftRightDifference, alpha)
        )
        current = smoothed
        return smoothed
    }

    fun reset() {
        current = null
        clearPending()
    }

    private fun clearPending() {
        pendingCondition = null
        pendingCount = 0
    }

    private fun blend(previous: Int, next: Int, alpha: Double): Int =
        (previous + (next - previous) * alpha).toInt()
}
