package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubjectTrackingSmootherTest {
    @Test fun firstDetectionLocksToActualDetectedBox() {
        val detected = TrackingBox(0.20, 0.25, 0.60, 0.75)
        assertEquals(detected, SubjectTrackingSmoother.update(null, detected, 0.9))
    }

    @Test fun highConfidenceDetectionFollowsMovementMoreQuickly() {
        val previous = TrackingBox(0.10, 0.20, 0.30, 0.50)
        val detected = TrackingBox(0.30, 0.20, 0.50, 0.50)
        val result = SubjectTrackingSmoother.update(previous, detected, 0.95)
        assertTrue(result.centerX > 0.29)
        assertTrue(result.centerX < detected.centerX)
    }

    @Test fun tinyDetectorBreathingWithinDeadbandKeepsOverlayExactlyStill() {
        val previous = TrackingBox(0.20, 0.20, 0.60, 0.60)
        val detected = TrackingBox(0.202, 0.202, 0.602, 0.602)
        assertEquals(previous, SubjectTrackingSmoother.update(previous, detected, 0.95))
    }

    @Test fun meaningfulMovementOutsideDeadbandStillMovesTheGuide() {
        val previous = TrackingBox(0.20, 0.20, 0.60, 0.60)
        val detected = TrackingBox(0.22, 0.20, 0.62, 0.60)
        val result = SubjectTrackingSmoother.update(previous, detected, 0.95)
        assertTrue(result.centerX > previous.centerX)
        assertTrue(result.centerX < detected.centerX)
    }

    @Test fun lowConfidenceLargeJumpHoldsIncumbentToPreventTargetSwitch() {
        val previous = TrackingBox(0.10, 0.20, 0.30, 0.50)
        val detected = TrackingBox(0.70, 0.20, 0.90, 0.50)
        val result = SubjectTrackingSmoother.update(previous, detected, 0.35)
        assertEquals(previous, result)
    }

    @Test fun mediumConfidenceLargeJumpAlsoHoldsIncumbent() {
        val previous = TrackingBox(0.10, 0.20, 0.30, 0.50)
        val detected = TrackingBox(0.70, 0.20, 0.90, 0.50)
        val result = SubjectTrackingSmoother.update(previous, detected, 0.77)
        assertEquals(previous, result)
    }

    @Test fun highConfidenceCanRecoverFromLargeRealMovement() {
        val previous = TrackingBox(0.10, 0.20, 0.30, 0.50)
        val detected = TrackingBox(0.70, 0.20, 0.90, 0.50)
        val result = SubjectTrackingSmoother.update(previous, detected, 0.96)
        assertTrue(result.centerX > 0.45)
        assertTrue(result.centerX < detected.centerX)
    }

    @Test fun lowConfidenceSizeJumpDoesNotMakeGuideBoxPulse() {
        val previous = TrackingBox(0.30, 0.30, 0.50, 0.60)
        val detected = TrackingBox(0.10, 0.05, 0.90, 0.95)
        val result = SubjectTrackingSmoother.update(previous, detected, 0.55)
        val previousWidth = previous.right - previous.left
        val resultWidth = result.right - result.left
        assertTrue(resultWidth > previousWidth)
        assertTrue(resultWidth < 0.35)
    }

    @Test fun nonFiniteConfidenceUsesConservativeSmoothing() {
        val previous = TrackingBox(0.10, 0.20, 0.30, 0.50)
        val detected = TrackingBox(0.70, 0.20, 0.90, 0.50)
        val result = SubjectTrackingSmoother.update(previous, detected, Double.NaN)
        assertEquals(previous, result)
    }

    @Test fun stableCenterCanFollowWhileBoxSizeRemainsCalm() {
        val previous = TrackingBox(0.30, 0.30, 0.50, 0.60)
        val detected = TrackingBox(0.35, 0.28, 0.65, 0.72)
        val result = SubjectTrackingSmoother.update(previous, detected, 0.70)
        assertTrue(result.centerX > previous.centerX)
        assertTrue(result.centerX < detected.centerX)
        assertTrue((result.right - result.left) < (detected.right - detected.left))
    }

    @Test fun invalidAndOutOfFrameCoordinatesAreKeptSafe() {
        val result = SubjectTrackingSmoother.update(
            null,
            TrackingBox(Double.NaN, -0.4, 1.4, 2.0),
            0.8
        )
        assertEquals(0.0, result.left)
        assertEquals(0.0, result.top)
        assertEquals(1.0, result.right)
        assertEquals(1.0, result.bottom)
    }
}
