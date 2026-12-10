package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SceneRecognitionStabilizerTest {
    private fun classification(intent: ShootingIntent) =
        SceneClassification(intent, 0.88, listOf(intent.label))

    @Test
    fun requiresConsecutiveFramesBeforePromotingANewScene() {
        val first = SceneRecognitionStabilizer.update(
            SceneRecognitionStabilizer.State(),
            classification(ShootingIntent.FOOD)
        )
        assertNull(first.stableIntent)
        assertEquals(ShootingIntent.FOOD, first.candidateIntent)
        assertEquals(1, first.candidateFrames)

        val second = SceneRecognitionStabilizer.update(first, classification(ShootingIntent.FOOD))
        assertEquals(ShootingIntent.FOOD, second.stableIntent)
        assertNull(second.candidateIntent)
    }

    @Test
    fun lowConfidenceSceneLabelsCannotPromoteOrRefreshAMode() {
        val weak = SceneClassification(ShootingIntent.FOOD, 0.42, listOf("food"))
        val first = SceneRecognitionStabilizer.update(SceneRecognitionStabilizer.State(), weak)
        assertNull(first.stableIntent)
        assertNull(first.candidateIntent)
        assertEquals(1, first.missedFrames)

        var confirmed = SceneRecognitionStabilizer.State()
        confirmed = SceneRecognitionStabilizer.update(confirmed, classification(ShootingIntent.FOOD))
        confirmed = SceneRecognitionStabilizer.update(confirmed, classification(ShootingIntent.FOOD))
        val uncertain = SceneRecognitionStabilizer.update(confirmed, weak)
        assertEquals(ShootingIntent.FOOD, uncertain.stableIntent)
        assertEquals(1, uncertain.missedFrames)
        assertNull(uncertain.candidateIntent)
    }

    @Test
    fun nonFiniteSceneConfidenceIsTreatedAsAnUncertainFrame() {
        val invalid = SceneClassification(ShootingIntent.ARCHITECTURE, Double.NaN, listOf("building"))
        val state = SceneRecognitionStabilizer.update(SceneRecognitionStabilizer.State(), invalid)
        assertNull(state.stableIntent)
        assertNull(state.candidateIntent)
        assertEquals(1, state.missedFrames)
    }

    @Test
    fun alternatingSceneLabelsDoNotCauseModeSuggestionFlapping() {
        var state = SceneRecognitionStabilizer.State()
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.FOOD))
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.ARCHITECTURE))
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.FOOD))
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.LANDSCAPE))
        assertNull(state.stableIntent)
        assertEquals(ShootingIntent.LANDSCAPE, state.candidateIntent)
        assertEquals(1, state.candidateFrames)
    }

    @Test
    fun retainsConfirmedSceneDuringBriefUncertainFrames() {
        var state = SceneRecognitionStabilizer.State()
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.FOOD))
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.FOOD))
        state = SceneRecognitionStabilizer.update(state, null)
        state = SceneRecognitionStabilizer.update(state, null)
        assertEquals(ShootingIntent.FOOD, state.stableIntent)
    }

    @Test
    fun clearsConfirmedSceneAfterSustainedUncertainFrames() {
        var state = SceneRecognitionStabilizer.State()
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.ARCHITECTURE))
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.ARCHITECTURE))
        repeat(3) { state = SceneRecognitionStabilizer.update(state, null) }
        assertNull(state.stableIntent)
        assertNull(state.candidateIntent)
        assertEquals(0, state.missedFrames)
    }

    @Test
    fun confirmedModeSwitchesOnlyAfterRepeatedEvidence() {
        var state = SceneRecognitionStabilizer.State()
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.FOOD))
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.FOOD))
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.ARCHITECTURE))
        assertEquals(ShootingIntent.FOOD, state.stableIntent)
        state = SceneRecognitionStabilizer.update(state, classification(ShootingIntent.ARCHITECTURE))
        assertEquals(ShootingIntent.ARCHITECTURE, state.stableIntent)
    }
}
