package com.luma.camera.analysis

import kotlin.math.hypot

/**
 * Temporal target lock for live-preview detections.
 *
 * Nearby detections update the incumbent immediately. A distant candidate must remain
 * spatially consistent for several consecutive frames before it can replace the lock.
 * Weak or malformed detections are treated as misses so they cannot drag the guide.
 */
object SubjectTargetLock {
    data class State(
        val lockedSubject: DetectedSubjectInput? = null,
        val challenger: DetectedSubjectInput? = null,
        val challengerFrames: Int = 0,
        val missedFrames: Int = 0
    )

    data class Decision(
        val state: State,
        val subject: DetectedSubjectInput?,
        val switchPending: Boolean
    )

    fun update(
        previous: State,
        candidate: DetectedSubjectInput?,
        requiredConfirmations: Int = 3,
        releaseAfterMisses: Int = 3,
        incumbentDistance: Double = 0.28,
        challengerDistance: Double = 0.14,
        minimumConfidence: Double = 0.30,
        maxImmediateScaleChange: Double = 2.2,
        maxChallengerScaleChange: Double = 1.6
    ): Decision {
        val confirmations = requiredConfirmations.coerceAtLeast(1)
        val releaseThreshold = releaseAfterMisses.coerceAtLeast(1)
        val current = previous.lockedSubject

        val cleanCandidate = candidate?.let { raw ->
            val left = raw.left.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@let null
            val top = raw.top.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@let null
            val right = raw.right.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@let null
            val bottom = raw.bottom.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@let null
            val confidence = raw.confidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@let null
            if (right - left <= 0.015 || bottom - top <= 0.015 || confidence < minimumConfidence.coerceIn(0.0, 1.0)) {
                return@let null
            }
            raw.copy(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                label = raw.label?.trim()?.takeIf { it.isNotEmpty() },
                confidence = confidence
            )
        }

        if (cleanCandidate == null) {
            val misses = previous.missedFrames + 1
            val retained = if (misses >= releaseThreshold) null else current
            val next = State(
                lockedSubject = retained,
                challenger = null,
                challengerFrames = 0,
                missedFrames = misses
            )
            return Decision(next, retained, false)
        }

        val centerX = (cleanCandidate.left + cleanCandidate.right) / 2.0
        val centerY = (cleanCandidate.top + cleanCandidate.bottom) / 2.0

        if (current == null) {
            val next = State(lockedSubject = cleanCandidate)
            return Decision(next, cleanCandidate, false)
        }

        val currentX = (current.left + current.right) / 2.0
        val currentY = (current.top + current.bottom) / 2.0
        val distance = hypot(centerX - currentX, centerY - currentY)

        // Center proximity alone is not enough: two different objects can be close
        // together (for example, a cup beside a spoon). Keep updating the incumbent
        // immediately only when the boxes still overlap, or movement is very small.
        // A nearby but non-overlapping object must pass the challenger confirmation
        // window instead of pulling the guide away in a single frame.
        val overlap = intersectionOverUnion(current, cleanCandidate)
        val labelsCompatible = areLabelsCompatible(current.label, cleanCandidate.label)
        val incumbentScaleCompatible = scaleCompatible(current, cleanCandidate, maxImmediateScaleChange)
        if (distance <= incumbentDistance && labelsCompatible && incumbentScaleCompatible &&
            (overlap >= 0.06 || distance <= 0.08)
        ) {
            val next = State(lockedSubject = cleanCandidate)
            return Decision(next, cleanCandidate, false)
        }

        val oldChallenger = previous.challenger
        val oldX = oldChallenger?.let { (it.left + it.right) / 2.0 }
        val oldY = oldChallenger?.let { (it.top + it.bottom) / 2.0 }
        val oldChallengerLabel = oldChallenger?.label
        val sameChallenger = oldX != null && oldY != null && oldChallenger != null &&
            hypot(centerX - oldX, centerY - oldY) <= challengerDistance &&
            areLabelsCompatible(oldChallengerLabel, cleanCandidate.label) &&
            scaleCompatible(oldChallenger, cleanCandidate, maxChallengerScaleChange)
        val challengerFrames = if (sameChallenger) previous.challengerFrames + 1 else 1

        if (challengerFrames >= confirmations) {
            val next = State(lockedSubject = cleanCandidate)
            return Decision(next, cleanCandidate, false)
        }

        val next = State(
            lockedSubject = current,
            challenger = cleanCandidate,
            challengerFrames = challengerFrames,
            missedFrames = 0
        )
        return Decision(next, current, true)
    }

    /**
     * Rejects one-frame detector scale explosions. A real approach/reframe is allowed,
     * but must be confirmed over consecutive frames before it can replace the incumbent.
     */
    private fun scaleCompatible(
        first: DetectedSubjectInput,
        second: DetectedSubjectInput,
        maximumChange: Double
    ): Boolean {
        val limit = maximumChange.takeIf { it.isFinite() && it >= 1.0 } ?: 2.2
        val firstWidth = (first.right - first.left).coerceAtLeast(0.005)
        val firstHeight = (first.bottom - first.top).coerceAtLeast(0.005)
        val secondWidth = (second.right - second.left).coerceAtLeast(0.005)
        val secondHeight = (second.bottom - second.top).coerceAtLeast(0.005)
        val widthScale = secondWidth / firstWidth
        val heightScale = secondHeight / firstHeight
        return maxOf(widthScale, 1.0 / widthScale, heightScale, 1.0 / heightScale) <= limit
    }

    /** A geometrically overlapping box can still belong to a different nearby object. */
    private fun areLabelsCompatible(first: String?, second: String?): Boolean {
        if (first.isNullOrBlank() || second.isNullOrBlank()) return true
        val whitespace = Regex("\\s+")
        val a = first.lowercase().trim().split(whitespace).filter { it.length > 2 }.toSet()
        val b = second.lowercase().trim().split(whitespace).filter { it.length > 2 }.toSet()
        return first.equals(second, ignoreCase = true) || a.intersect(b).isNotEmpty()
    }

    private fun intersectionOverUnion(
        first: DetectedSubjectInput,
        second: DetectedSubjectInput
    ): Double {
        val intersectionWidth = (minOf(first.right, second.right) - maxOf(first.left, second.left))
            .coerceAtLeast(0.0)
        val intersectionHeight = (minOf(first.bottom, second.bottom) - maxOf(first.top, second.top))
            .coerceAtLeast(0.0)
        val intersection = intersectionWidth * intersectionHeight
        val firstArea = (first.right - first.left).coerceAtLeast(0.0) *
            (first.bottom - first.top).coerceAtLeast(0.0)
        val secondArea = (second.right - second.left).coerceAtLeast(0.0) *
            (second.bottom - second.top).coerceAtLeast(0.0)
        val union = firstArea + secondArea - intersection
        return if (union > 0.0) intersection / union else 0.0
    }
}
