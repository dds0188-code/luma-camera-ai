package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubjectTrackStabilityEstimatorTest {
    @Test fun firstDetectionStartsAtReliabilityFloor() {
        val state = SubjectTrackStabilityEstimator.update(null, 0.5, 0.5, 0.12)
        assertEquals(1, state.stableFrames)
        assertEquals(0.45, state.confidence, 0.001)
    }

    @Test fun consistentBoxesGraduallyIncreaseTrackStability() {
        var state: SubjectTrackStabilityState? = null
        repeat(6) {
            state = SubjectTrackStabilityEstimator.update(state, 0.5 + it * 0.01, 0.5, 0.12)
        }
        assertEquals(6, state?.stableFrames)
        assertEquals(0.85, state?.confidence ?: 0.0, 0.001)
    }

    @Test fun suddenPositionJumpResetsTrackStability() {
        val first = SubjectTrackStabilityEstimator.update(null, 0.2, 0.5, 0.12)
        val moved = SubjectTrackStabilityEstimator.update(first, 0.8, 0.5, 0.12)
        assertEquals(1, moved.stableFrames)
        assertEquals(0.45, moved.confidence, 0.001)
    }

    @Test fun suddenScaleChangeResetsTrackStability() {
        val first = SubjectTrackStabilityEstimator.update(null, 0.5, 0.5, 0.10)
        val changed = SubjectTrackStabilityEstimator.update(first, 0.51, 0.5, 0.30)
        assertEquals(1, changed.stableFrames)
    }

    @Test fun invalidCoordinatesAreSafelyClamped() {
        val state = SubjectTrackStabilityEstimator.update(null, Double.NaN, 2.0, Double.NaN)
        assertTrue(state.centerX in 0.0..1.0)
        assertTrue(state.centerY in 0.0..1.0)
        assertTrue(state.areaRatio in 0.0001..1.0)
    }
}
