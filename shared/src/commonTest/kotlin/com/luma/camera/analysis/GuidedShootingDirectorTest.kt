package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuidedShootingDirectorTest {
    private fun input(
        pitch: Double = 45.0,
        zoom: Float = 1f,
        area: Double = 0.18,
        x: Double = 0.62,
        y: Double = 0.5,
        detected: Boolean = true
    ) = GuidedShootingInput(
        intent = ShootingIntent.FOOD,
        cameraPitchDegrees = pitch,
        currentZoomRatio = zoom,
        minZoomRatio = 1f,
        maxZoomRatio = 8f,
        detectedObjectAreaRatio = area,
        subjectCenterX = x,
        subjectCenterY = y,
        subjectDetected = detected
    )

    @Test fun startsWithAngleAndDoesNotSkipAheadOnOneGoodFrame() {
        val first = GuidedShootingDirector.start(input())
        assertEquals(GuidedStage.ANGLE, first.stage)
        val once = GuidedShootingDirector.advance(first, input())
        assertEquals(GuidedStage.ANGLE, once.stage)
        assertEquals(1, once.stableFrames)
    }

    @Test fun advancesInOrderOnlyAfterThreeStableFrames() {
        var state = GuidedShootingDirector.start(input(area = 0.045))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.045)) }
        assertEquals(GuidedStage.ZOOM, state.stage)
        val target = assertNotNull(state.targetZoomRatio)
        repeat(3) { state = GuidedShootingDirector.advance(state, input(zoom = target, area = 0.045)) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        repeat(3) { state = GuidedShootingDirector.advance(state, input(zoom = target, x = 0.62, area = 0.045)) }
        assertEquals(GuidedStage.READY, state.stage)
    }

    @Test fun unstableAngleResetsDwellInsteadOfFlippingStages() {
        val state = GuidedShootingDirector.start(input())
        val almost = GuidedShootingDirector.advance(state, input(pitch = 45.0))
        val lost = GuidedShootingDirector.advance(almost, input(pitch = 15.0))
        assertEquals(GuidedStage.ANGLE, lost.stage)
        assertEquals(0, lost.stableFrames)
    }

    @Test fun skipsZoomWhenNoUsefulOpticalChangeIsIndicated() {
        var state = GuidedShootingDirector.start(input(area = 0.18))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.18)) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertNull(state.targetZoomRatio)
    }

    @Test fun doesNotDeclareCompositionReadyWithoutDetectedSubject() {
        var state = GuidedShootingDirector.start(input(area = 0.18))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.18)) }
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.18, detected = false)) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertTrue(state.instruction.contains("피사체"))
    }

    @Test fun recommendedZoomIsClampedToDeviceRange() {
        // Above the no-op threshold, but small enough to force the device max clamp.
        var state = GuidedShootingDirector.start(input(area = 0.0011))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.0011)) }
        assertEquals(GuidedStage.ZOOM, state.stage)
        assertEquals(8f, state.targetZoomRatio ?: Float.NaN)
    }
}
