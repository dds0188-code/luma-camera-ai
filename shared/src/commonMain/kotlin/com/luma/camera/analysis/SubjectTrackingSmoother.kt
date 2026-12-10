package com.luma.camera.analysis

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
        val trust = confidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val oldWidth = (old.right - old.left).coerceAtLeast(0.005)
        val oldHeight = (old.bottom - old.top).coerceAtLeast(0.005)
        val nextWidth = (next.right - next.left).coerceAtLeast(0.005)
        val nextHeight = (next.bottom - next.top).coerceAtLeast(0.005)
        val widthScale = nextWidth / oldWidth
        val heightScale = nextHeight / oldHeight
        val sizeJump = maxOf(
            maxOf(widthScale, 1.0 / widthScale),
            maxOf(heightScale, 1.0 / heightScale)
        )
        val distance = hypot(next.centerX - old.centerX, next.centerY - old.centerY)
        val widthDelta = kotlin.math.abs(nextWidth - oldWidth)
        val heightDelta = kotlin.math.abs(nextHeight - oldHeight)

        // Ignore sub-pixel-scale detector breathing. This deadband is deliberately
        // small enough not to hide meaningful subject movement, but prevents a static
        // face/object box from shimmering on every preview frame.
        if (distance <= 0.004 && widthDelta <= 0.008 && heightDelta <= 0.008) return old

        // A low-confidence detection far from the incumbent is more likely to be a
        // one-frame target switch than genuine subject motion. Hold the incumbent
        // instead of slowly dragging the guide toward the wrong object.
        if (distance > 0.30 && trust < 0.78) return old

        // Separate center motion from box resizing. Detector boxes often breathe by a few
        // pixels even when the subject is still; the overlay should not pulse with them.
        val centerAlpha = when {
            trust >= 0.85 -> 0.48
            trust >= 0.65 -> 0.36
            trust >= 0.45 -> 0.25
            else -> 0.16
        }
        val sizeAlpha = when {
            sizeJump > 2.0 && trust < 0.85 -> minOf(centerAlpha, 0.10)
            trust >= 0.85 -> 0.34
            trust >= 0.65 -> 0.25
            trust >= 0.45 -> 0.18
            else -> 0.12
        }
        fun blend(a: Double, b: Double, alpha: Double) = a + (b - a) * alpha
        val centerX = blend(old.centerX, next.centerX, centerAlpha)
        val centerY = blend(old.centerY, next.centerY, centerAlpha)
        val width = blend(oldWidth, nextWidth, sizeAlpha).coerceIn(0.005, 1.0)
        val height = blend(oldHeight, nextHeight, sizeAlpha).coerceIn(0.005, 1.0)
        val left = (centerX - width / 2.0).coerceIn(0.0, 1.0 - 0.005)
        val top = (centerY - height / 2.0).coerceIn(0.0, 1.0 - 0.005)
        val right = (centerX + width / 2.0).coerceAtLeast(left + 0.005).coerceAtMost(1.0)
        val bottom = (centerY + height / 2.0).coerceAtLeast(top + 0.005).coerceAtMost(1.0)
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
