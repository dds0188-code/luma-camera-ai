package com.luma.camera.analysis

/**
 * Temporal confirmation for automatic scene-mode suggestions.
 *
 * On-device labels can fluctuate between adjacent frames. A mode suggestion is
 * therefore promoted only after consecutive agreement, while a previously
 * confirmed mode survives a small number of uncertain frames.
 */
object SceneRecognitionStabilizer {
    data class State(
        val stableIntent: ShootingIntent? = null,
        val candidateIntent: ShootingIntent? = null,
        val candidateFrames: Int = 0,
        val missedFrames: Int = 0
    )

    fun update(
        previous: State,
        classification: SceneClassification?,
        requiredConfirmations: Int = 2,
        clearAfterMisses: Int = 3,
        minimumConfidence: Double = 0.58
    ): State {
        val confirmations = requiredConfirmations.coerceAtLeast(1)
        val missLimit = clearAfterMisses.coerceAtLeast(1)
        val threshold = minimumConfidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.58
        val reliableClassification = classification?.takeIf {
            it.confidence.isFinite() && it.confidence in threshold..1.0
        }
        if (reliableClassification == null) {
            val misses = previous.missedFrames + 1
            return if (misses >= missLimit) {
                State()
            } else {
                previous.copy(candidateIntent = null, candidateFrames = 0, missedFrames = misses)
            }
        }

        val intent = reliableClassification.intent
        if (intent == previous.stableIntent) {
            return State(stableIntent = intent)
        }

        val frames = if (intent == previous.candidateIntent) previous.candidateFrames + 1 else 1
        return if (frames >= confirmations) {
            State(stableIntent = intent)
        } else {
            previous.copy(candidateIntent = intent, candidateFrames = frames, missedFrames = 0)
        }
    }
}
