package com.luma.camera.analysis

import kotlin.math.abs
import kotlin.math.hypot

data class TrackingBox(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double
) {
    val centerX: Double get() = (left + right) / 2.0
    val centerY: Double get() = (top + bottom) / 2.0
}

/**
 * Confidence-adaptive temporal smoothing for detector boxes.
 * Large low-confidence jumps are damped to prevent target switching flicker.
 */
object SubjectTrackingSmoother {
    fun update(
        previous: TrackingBox?,
        detected: TrackingBox,
        confidence: Double
    ): TrackingBox {
        val next = sanitize(detected)
        if (previous == null) return next
        val old = sanitize(previous)
        val trust = confidence.coerceIn(0.0, 1.0)
        val distance = hypot(next.centerX - old.centerX, next.centerY - old.centerY)
        val alpha = when {
            distance > 0.30 && trust < 0.78 -> 0.12
            trust >= 0.85 -> 0.48
            trust >= 0.65 -> 0.36
            trust >= 0.45 -> 0.25
            else -> 0.16
        }
        fun blend(a: Double, b: Double) = (a + (b - a) * alpha).coerceIn(0.0, 1.0)
        val left = blend(old.left, next.left)
        val top = blend(old.top, next.top)
        val right = blend(old.right, next.right).coerceAtLeast(left + 0.005).coerceAtMost(1.0)
        val bottom = blend(old.bottom, next.bottom).coerceAtLeast(top + 0.005).coerceAtMost(1.0)
        return TrackingBox(left, top, right, bottom)
    }

    private fun sanitize(box: TrackingBox): TrackingBox {
        val left = box.left.takeIf { it.isFinite() }?.coerceIn(0.0, 0.995) ?: 0.0
        val top = box.top.takeIf { it.isFinite() }?.coerceIn(0.0, 0.995) ?: 0.0
        val right = (box.right.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 1.0)
            .coerceAtLeast(left + 0.005).coerceAtMost(1.0)
        val bottom = (box.bottom.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 1.0)
            .coerceAtLeast(top + 0.005).coerceAtMost(1.0)
        return TrackingBox(left, top, right, bottom)
    }
}
