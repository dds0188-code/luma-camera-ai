package com.luma.camera.analysis

import kotlin.math.hypot

/**
 * Temporal target lock for live-preview detections.
 *
 * Nearby detections update the incumbent immediately. A distant candidate must remain
 * spatially consistent for several consecutive frames before it can replace the lock.
 * Short detector dropouts retain the incumbent briefly, preventing background objects
 * from taking over the composition guide for a single noisy frame.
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
        challengerDistance: Double = 0.14
    ): Decision {
        val confirmations = requiredConfirmations.coerceAtLeast(1)
        val releaseThreshold = releaseAfterMisses.coerceAtLeast(1)
        val current = previous.lockedSubject

        if (candidate == null) {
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

        val cleanCandidate = candidate.copy(
            left = candidate.left.coerceIn(0.0, 1.0),
            top = candidate.top.coerceIn(0.0, 1.0),
            right = candidate.right.coerceIn(0.0, 1.0),
            bottom = candidate.bottom.coerceIn(0.0, 1.0),
            confidence = candidate.confidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        )
        val centerX = (cleanCandidate.left + cleanCandidate.right) / 2.0
        val centerY = (cleanCandidate.top + cleanCandidate.bottom) / 2.0

        if (current == null) {
            val next = State(lockedSubject = cleanCandidate)
            return Decision(next, cleanCandidate, false)
        }

        val currentX = (current.left + current.right) / 2.0
        val currentY = (current.top + current.bottom) / 2.0
        val distance = hypot(centerX - currentX, centerY - currentY)

        if (distance <= incumbentDistance) {
            val next = State(lockedSubject = cleanCandidate)
            return Decision(next, cleanCandidate, false)
        }

        val oldChallenger = previous.challenger
        val oldX = oldChallenger?.let { (it.left + it.right) / 2.0 }
        val oldY = oldChallenger?.let { (it.top + it.bottom) / 2.0 }
        val sameChallenger = oldX != null && oldY != null &&
            hypot(centerX - oldX, centerY - oldY) <= challengerDistance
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
}
