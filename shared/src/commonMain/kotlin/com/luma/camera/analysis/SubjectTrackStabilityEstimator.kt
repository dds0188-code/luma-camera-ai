package com.luma.camera.analysis

import kotlin.math.hypot

/**
 * Estimates temporal track stability for detectors (such as face detection) that do
 * not expose a calibrated per-box confidence score. This is not detector probability:
 * it measures whether successive boxes remain spatially consistent.
 */
data class SubjectTrackStabilityState(
    val centerX: Double,
    val centerY: Double,
    val areaRatio: Double,
    val stableFrames: Int,
    val confidence: Double
)

object SubjectTrackStabilityEstimator {
    fun update(
        previous: SubjectTrackStabilityState?,
        centerX: Double,
        centerY: Double,
        areaRatio: Double
    ): SubjectTrackStabilityState {
        val x = centerX.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.5
        val y = centerY.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.5
        val area = areaRatio.takeIf { it.isFinite() }?.coerceIn(0.0001, 1.0) ?: 0.0001
        val priorArea = previous?.areaRatio ?: 0.0
        val areaScale = if (priorArea > 0.0) area / priorArea else Double.POSITIVE_INFINITY
        val continuous = previous != null &&
            hypot(x - previous.centerX, y - previous.centerY) <= 0.12 &&
            areaScale in 0.5..2.0
        val frames = if (continuous) (previous!!.stableFrames + 1).coerceAtMost(6) else 1
        // A first observation intentionally remains below the director's 0.45
        // reliability floor; repeated consistent frames raise confidence gradually.
        val confidence = (0.37 + (frames - 1) * 0.096).coerceAtMost(0.85)
        return SubjectTrackStabilityState(x, y, area, frames, confidence)
    }
}
