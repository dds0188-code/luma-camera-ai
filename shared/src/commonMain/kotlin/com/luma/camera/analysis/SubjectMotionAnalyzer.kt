package com.luma.camera.analysis

import kotlin.math.hypot

/**
 * Estimates subject motion between two detector observations.
 *
 * Coordinates are normalized to the visible capture frame (0..1), and timestamps
 * must come from a monotonic clock. The result is a conservative shutter hint,
 * not a guarantee against motion blur.
 */
data class SubjectMotionObservation(
    val centerX: Double,
    val centerY: Double,
    val timestampNanos: Long
)

data class SubjectMotionEstimate(
    val normalizedSpeedPerSecond: Double,
    val level: String,
    val suggestedMinimumShutterDenominator: Int?,
    val recommendation: String?
)

object SubjectMotionAnalyzer {
    fun estimate(
        previous: SubjectMotionObservation,
        current: SubjectMotionObservation
    ): SubjectMotionEstimate? {
        if (!previous.centerX.isFinite() || !previous.centerY.isFinite() ||
            !current.centerX.isFinite() || !current.centerY.isFinite()
        ) return null

        val elapsedNanos = current.timestampNanos - previous.timestampNanos
        // Ignore duplicate, reversed, or widely separated observations.
        if (elapsedNanos !in 20_000_000L..1_000_000_000L) return null

        val dx = current.centerX - previous.centerX
        val dy = current.centerY - previous.centerY
        val speed = hypot(dx, dy) / (elapsedNanos / 1_000_000_000.0)
        if (!speed.isFinite()) return null

        return when {
            speed >= 0.75 -> SubjectMotionEstimate(
                speed, "빠른 움직임", 500,
                "피사체 움직임이 빨라요 · 셔터를 1/500초 이상으로 빠르게 설정해 보세요."
            )
            speed >= 0.35 -> SubjectMotionEstimate(
                speed, "움직임 있음", 250,
                "피사체가 움직이고 있어요 · 셔터 1/250초 이상을 권장해요."
            )
            speed >= 0.12 -> SubjectMotionEstimate(
                speed, "느린 움직임", 125,
                "미세한 움직임이 있어요 · 셔터 1/125초 이상을 고려해 보세요."
            )
            else -> SubjectMotionEstimate(speed, "움직임 적음", null, null)
        }
    }
}
