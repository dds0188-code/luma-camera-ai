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
        detected: Boolean = true,
        aspect: Double = 1.0,
        maxZoom: Float = 8f,
        subjectCount: Int = 1,
        confidence: Double = 1.0
    ) = GuidedShootingInput(
        intent = ShootingIntent.FOOD,
        cameraPitchDegrees = pitch,
        currentZoomRatio = zoom,
        minZoomRatio = 1f,
        maxZoomRatio = maxZoom,
        detectedObjectAreaRatio = area,
        subjectCenterX = x,
        subjectCenterY = y,
        subjectDetected = detected,
        subjectAspectRatio = aspect,
        visibleSubjectCount = subjectCount,
        detectionConfidence = confidence
    )

    @Test fun startsWithAngleAndDoesNotSkipAheadOnOneGoodFrame() {
        val first = GuidedShootingDirector.start(input())
        assertEquals(GuidedStage.ANGLE, first.stage)
        val once = GuidedShootingDirector.advance(first, input())
        assertEquals(GuidedStage.ANGLE, once.stage)
        assertEquals(1, once.stableFrames)
    }

    @Test fun advancesInOrderOnlyAfterThreeStableFrames() {
        var state = GuidedShootingDirector.start(input(area = 0.045, pitch = 55.0))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.045, pitch = 55.0)) }
        assertEquals(GuidedStage.ZOOM, state.stage)
        val target = assertNotNull(state.targetZoomRatio)
        repeat(3) { state = GuidedShootingDirector.advance(state, input(zoom = target, area = 0.045, pitch = 55.0)) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        repeat(3) { state = GuidedShootingDirector.advance(state, input(zoom = target, x = 0.62, area = 0.045)) }
        assertEquals(GuidedStage.READY, state.stage)
    }

    @Test fun zoomTargetIsNotFrozenUntilAngleIsCompleted() {
        var state = GuidedShootingDirector.start(input(area = 0.045, pitch = 55.0))
        state = GuidedShootingDirector.advance(state, input(area = 0.045, zoom = 1f, pitch = 55.0))
        assertNull(state.targetZoomRatio)
        state = GuidedShootingDirector.advance(state, input(area = 0.045, zoom = 1.5f, pitch = 55.0))
        assertNull(state.targetZoomRatio)
        state = GuidedShootingDirector.advance(state, input(area = 0.045, zoom = 1.5f, pitch = 55.0))
        assertEquals(GuidedStage.ZOOM, state.stage)
        assertNotNull(state.targetZoomRatio)
    }

    @Test fun foodAngleAdaptsToDetectedSubjectShape() {
        val tall = GuidedShootingDirector.start(input(area = 0.08, aspect = 0.6))
        val flat = GuidedShootingDirector.start(input(area = 0.15, aspect = 1.8))
        assertEquals(30.0, tall.targetPitchDegrees)
        assertEquals(55.0, flat.targetPitchDegrees)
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

    @Test fun weakDetectionCannotTriggerZoomRecommendation() {
        val portrait = input(detected = true, pitch = 0.0, area = 0.02, confidence = 0.30).copy(intent = ShootingIntent.PORTRAIT)
        var state = GuidedShootingDirector.start(portrait)
        repeat(3) { state = GuidedShootingDirector.advance(state, portrait) }
        // Portrait mode waits for a reliable face track before leaving the angle step.
        assertEquals(GuidedStage.ANGLE, state.stage)
        assertNull(state.targetZoomRatio)
    }

    @Test fun zoomStageRequiresReliableSubjectToConfirmAlignedMagnification() {
        var state = GuidedShootingDirector.start(input(area = 0.045, pitch = 55.0))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.045, pitch = 55.0)) }
        assertEquals(GuidedStage.ZOOM, state.stage)
        val target = assertNotNull(state.targetZoomRatio)

        repeat(4) {
            state = GuidedShootingDirector.advance(
                state,
                input(area = 0.045, zoom = target, detected = false, confidence = 0.0)
            )
        }
        assertEquals(GuidedStage.ZOOM, state.stage)
        assertEquals(0, state.stableFrames)

        repeat(3) {
            state = GuidedShootingDirector.advance(state, input(area = 0.045, zoom = target))
        }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
    }

    @Test fun oneZoomRecommendationIsLimitedToTwoTimesCurrentMagnification() {
        var state = GuidedShootingDirector.start(input(area = 0.012, maxZoom = 8f, pitch = 55.0))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.012, maxZoom = 8f, pitch = 55.0)) }
        assertEquals(GuidedStage.ZOOM, state.stage)
        assertEquals(2f, state.targetZoomRatio ?: Float.NaN)
    }

    @Test fun recommendedZoomIsClampedToDeviceRange() {
        // A tight hardware zoom ceiling must clamp a strong recommendation.
        var state = GuidedShootingDirector.start(input(area = 0.02, maxZoom = 2f, pitch = 55.0))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.02, maxZoom = 2f, pitch = 55.0)) }
        assertEquals(GuidedStage.ZOOM, state.stage)
        assertEquals(2f, state.targetZoomRatio ?: Float.NaN)
    }

    @Test fun portraitAngleWaitsForReliableFaceDetection() {
        val portrait = input(detected = false, pitch = 0.0, area = 0.0).copy(
            intent = ShootingIntent.PORTRAIT
        )
        var state = GuidedShootingDirector.start(portrait)
        repeat(4) { state = GuidedShootingDirector.advance(state, portrait) }
        assertEquals(GuidedStage.ANGLE, state.stage)
        assertEquals(0, state.stableFrames)

        val weakFace = portrait.copy(subjectDetected = true, detectionConfidence = 0.30)
        repeat(3) { state = GuidedShootingDirector.advance(state, weakFace) }
        assertEquals(GuidedStage.ANGLE, state.stage)
    }

    @Test fun angleSubjectLockIsSeparateAndClearsWhenAngleStageEnds() {
        val food = input(detected = true, pitch = 30.0, area = 0.08, aspect = 0.6).copy(
            intent = ShootingIntent.FOOD
        )
        var state = GuidedShootingDirector.start(food)
        assertTrue(!state.targetDerivedFromSubject)
        assertTrue(state.angleTargetDerivedFromSubject)
        repeat(3) { state = GuidedShootingDirector.advance(state, food) }
        assertEquals(GuidedStage.ZOOM, state.stage)
        assertTrue(!state.targetDerivedFromSubject)
        assertTrue(!state.angleTargetDerivedFromSubject)
    }
    @Test fun lowConfidenceFoodDetectionCannotLockAngleOrAdvanceStage() {
        var state = GuidedShootingDirector.start(
            input(detected = true, pitch = 45.0, area = 0.08, aspect = 0.6, confidence = 0.30)
        )
        assertEquals(45.0, state.targetPitchDegrees)
        assertTrue(!state.targetDerivedFromSubject)
        repeat(5) {
            state = GuidedShootingDirector.advance(
                state, input(detected = true, pitch = 45.0, area = 0.08, aspect = 0.6, confidence = 0.30)
            )
        }
        assertEquals(GuidedStage.ANGLE, state.stage)
        assertEquals(0, state.stableFrames)
    }

    @Test fun lowConfidenceSubjectCannotCompleteCompositionStage() {
        var state = GuidedShootingDirector.start(input(area = 0.18))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.18)) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        repeat(5) {
            state = GuidedShootingDirector.advance(
                state, input(area = 0.18, confidence = 0.30)
            )
        }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertEquals(0, state.stableFrames)
    }

    @Test fun lowConfidenceCompositionShowsDetectionPromptInsteadOfPrecisePlacement() {
        var state = GuidedShootingDirector.start(input(area = 0.18))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.18)) }
        state = GuidedShootingDirector.advance(state, input(area = 0.18, confidence = 0.30))
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertTrue(state.instruction.contains("안정적으로 인식"))
        assertTrue(!state.instruction.contains("삼분할 지점"))
    }

    @Test fun foodAngleWaitsForSubjectBeforeLockingRecommendation() {
        var state = GuidedShootingDirector.start(input(detected = false, pitch = 45.0))
        repeat(4) {
            state = GuidedShootingDirector.advance(state, input(detected = false, pitch = 45.0))
        }
        assertEquals(GuidedStage.ANGLE, state.stage)
        assertTrue(!state.targetDerivedFromSubject)
        assertTrue(state.instruction.contains("음식 피사체"))

        state = GuidedShootingDirector.advance(
            state, input(detected = true, pitch = 45.0, area = 0.08, aspect = 0.6)
        )
        assertEquals(30.0, state.targetPitchDegrees)
        assertTrue(!state.targetDerivedFromSubject)
        assertTrue(state.angleTargetDerivedFromSubject)
        assertEquals(GuidedStage.ANGLE, state.stage)
    }

    @Test fun threeOrMoreFoodSubjectsPreferOverheadLayoutAngle() {
        val state = GuidedShootingDirector.start(
            input(detected = true, pitch = 55.0, area = 0.18, aspect = 1.0, subjectCount = 3)
        )
        assertEquals(55.0, state.targetPitchDegrees)
    }

    @Test fun wideFlatFoodSubjectPrefersHigherViewAngle() {
        val state = GuidedShootingDirector.start(
            input(detected = true, pitch = 55.0, area = 0.15, aspect = 1.8)
        )
        assertEquals(55.0, state.targetPitchDegrees)
    }

    @Test fun compositionTargetDoesNotReverseWhenSubjectCrossesCenter() {
        var state = GuidedShootingDirector.start(input(x = 0.30, area = 0.18, pitch = 45.0))
        repeat(3) {
            state = GuidedShootingDirector.advance(state, input(x = 0.30, area = 0.18, pitch = 45.0))
        }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        val lockedX = state.targetCenterX
        assertEquals(0.38, lockedX, 0.001)

        state = GuidedShootingDirector.advance(
            state, input(x = 0.78, y = 0.75, area = 0.18, pitch = 45.0)
        )
        assertEquals(lockedX, state.targetCenterX, 0.001)
        assertEquals(0.54, state.targetCenterY, 0.001)
        assertEquals(GuidedStage.COMPOSITION, state.stage)
    }

    @Test fun portraitCompositionTargetUsesUpperThirdAndRemainsFixed() {
        val portraitInput = input(x = 0.72, y = 0.55, area = 0.18, pitch = 0.0).copy(
            intent = ShootingIntent.PORTRAIT
        )
        var state = GuidedShootingDirector.start(portraitInput)
        repeat(3) { state = GuidedShootingDirector.advance(state, portraitInput) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.38, state.targetCenterY, 0.001)
    }

    @Test fun portraitTargetStaysCenteredWhenSubjectCrossesFrameCenter() {
        val portrait = input(x = 0.28, y = 0.60, pitch = 0.0).copy(
            intent = ShootingIntent.PORTRAIT
        )
        var state = GuidedShootingDirector.start(portrait)
        repeat(3) { state = GuidedShootingDirector.advance(state, portrait) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.38, state.targetCenterY, 0.001)

        val crossed = portrait.copy(subjectCenterX = 0.82, subjectCenterY = 0.72)
        state = GuidedShootingDirector.advance(state, crossed)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.38, state.targetCenterY, 0.001)
    }

    @Test fun architectureUsesCenteredSymmetryTarget() {
        val architecture = input(x = 0.76, y = 0.28, pitch = 0.0).copy(
            intent = ShootingIntent.ARCHITECTURE
        )
        val state = GuidedShootingDirector.start(architecture)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.50, state.targetCenterY, 0.001)
    }

    @Test fun landscapeTargetUsesOppositeVerticalThirdFromSubjectPosition() {
        val upper = input(x = 0.25, y = 0.22, pitch = 0.0).copy(
            intent = ShootingIntent.LANDSCAPE
        )
        val lower = upper.copy(subjectCenterY = 0.78)
        assertEquals(0.38, GuidedShootingDirector.start(upper).targetCenterX, 0.001)
        assertEquals(0.62, GuidedShootingDirector.start(upper).targetCenterY, 0.001)
        assertEquals(0.38, GuidedShootingDirector.start(lower).targetCenterY, 0.001)
    }

    @Test fun multiDishFoodCompositionUsesCenteredGroupTarget() {
        val food = input(x = 0.72, y = 0.30, pitch = 55.0, subjectCount = 3)
        val state = GuidedShootingDirector.start(food)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.54, state.targetCenterY, 0.001)
    }


    @Test fun weakPortraitDetectionUsesNeutralCompositionTarget() {
        val portrait = input(
            x = 0.92, y = 0.08, pitch = 0.0, confidence = 0.20
        ).copy(intent = ShootingIntent.PORTRAIT)
        val state = GuidedShootingDirector.start(portrait)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.38, state.targetCenterY, 0.001)
    }

    @Test fun compositionStageDoesNotLockOntoWeakLandscapeDetection() {
        val landscape = input(
            x = 0.08, y = 0.92, pitch = 0.0, area = 0.18, confidence = 0.20
        ).copy(intent = ShootingIntent.LANDSCAPE)
        var state = GuidedShootingDirector.start(landscape)
        repeat(3) { state = GuidedShootingDirector.advance(state, landscape) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.50, state.targetCenterY, 0.001)
    }



    @Test fun landscapeAngleCannotAdvanceWhenHorizonMeasurementIsUnavailable() {
        val landscape = input(pitch = 0.0, area = 0.18).copy(
            intent = ShootingIntent.LANDSCAPE,
            horizonTiltDegrees = Double.NaN
        )
        var state = GuidedShootingDirector.start(landscape)
        repeat(5) { state = GuidedShootingDirector.advance(state, landscape) }
        assertEquals(GuidedStage.ANGLE, state.stage)
        assertEquals(0, state.stableFrames)

        val measured = landscape.copy(horizonTiltDegrees = 0.5)
        repeat(3) { state = GuidedShootingDirector.advance(state, measured) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
    }

    @Test fun architectureAngleWaitsForAvailableAndLevelHorizon() {
        val architecture = input(pitch = 0.0).copy(
            intent = ShootingIntent.ARCHITECTURE,
            horizonTiltDegrees = Double.POSITIVE_INFINITY
        )
        var state = GuidedShootingDirector.start(architecture)
        repeat(4) { state = GuidedShootingDirector.advance(state, architecture) }
        assertEquals(GuidedStage.ANGLE, state.stage)

        val tilted = architecture.copy(horizonTiltDegrees = 4.0)
        repeat(4) { state = GuidedShootingDirector.advance(state, tilted) }
        assertEquals(GuidedStage.ANGLE, state.stage)

        val level = architecture.copy(horizonTiltDegrees = 0.7)
        repeat(3) { state = GuidedShootingDirector.advance(state, level) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
    }

    @Test fun compositionFallbackDoesNotJumpWhenSubjectAppearsLater() {
        val landscape = input(x = 0.50, y = 0.50, pitch = 0.0, area = 0.12, detected = false).copy(
            intent = ShootingIntent.LANDSCAPE
        )
        var state = GuidedShootingDirector.start(landscape)
        repeat(3) { state = GuidedShootingDirector.advance(state, landscape) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertTrue(!state.targetDerivedFromSubject)

        val detected = landscape.copy(
            subjectDetected = true,
            detectionConfidence = 0.90,
            subjectCenterX = 0.20,
            subjectCenterY = 0.30
        )
        state = GuidedShootingDirector.advance(state, detected)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.50, state.targetCenterY, 0.001)
        assertTrue(!state.targetDerivedFromSubject)

        val crossed = detected.copy(subjectCenterX = 0.85, subjectCenterY = 0.80)
        state = GuidedShootingDirector.advance(state, crossed)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.50, state.targetCenterY, 0.001)
    }


    @Test fun acquiredCompositionTargetStaysLockedDuringTemporaryDetectionLoss() {
        val base = input(x = 0.50, y = 0.50, pitch = 0.0, area = 0.12, detected = false).copy(
            intent = ShootingIntent.LANDSCAPE
        )
        var state = GuidedShootingDirector.start(base)
        repeat(3) { state = GuidedShootingDirector.advance(state, base) }
        val acquired = base.copy(
            subjectDetected = true,
            detectionConfidence = 0.92,
            subjectCenterX = 0.20,
            subjectCenterY = 0.30
        )
        state = GuidedShootingDirector.advance(state, acquired)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.50, state.targetCenterY, 0.001)
        assertTrue(!state.targetDerivedFromSubject)

        val lost = acquired.copy(
            subjectDetected = false,
            detectionConfidence = 0.0,
            subjectCenterX = 0.85,
            subjectCenterY = 0.80
        )
        state = GuidedShootingDirector.advance(state, lost)
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.50, state.targetCenterY, 0.001)
        assertTrue(!state.targetDerivedFromSubject)
        assertTrue(state.instruction.contains("주요 피사체"))
    }

    @Test fun reacquiresSubjectTargetAfterDetectionIsLostBeforeComposition() {
        val landscape = input(pitch = 0.0, area = 0.045, x = 0.20, y = 0.30).copy(
            intent = ShootingIntent.LANDSCAPE,
            horizonTiltDegrees = 0.0
        )
        var state = GuidedShootingDirector.start(landscape)
        repeat(3) { state = GuidedShootingDirector.advance(state, landscape) }
        assertEquals(GuidedStage.ZOOM, state.stage)
        assertTrue(!state.targetDerivedFromSubject)

        val zoom = assertNotNull(state.targetZoomRatio)
        val lost = landscape.copy(subjectDetected = false, detectionConfidence = 0.0)
        repeat(4) { state = GuidedShootingDirector.advance(state, lost.copy(currentZoomRatio = zoom)) }
        assertEquals(GuidedStage.ZOOM, state.stage)
        assertEquals(0, state.stableFrames)
        assertTrue(!state.targetDerivedFromSubject)

        val reacquired = landscape.copy(subjectDetected = true, detectionConfidence = 0.92)
        repeat(3) { state = GuidedShootingDirector.advance(state, reacquired.copy(currentZoomRatio = zoom)) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertEquals(0.38, state.targetCenterX, 0.001)
        assertEquals(0.62, state.targetCenterY, 0.001)
        assertTrue(!state.targetDerivedFromSubject)
    }


    @Test fun invalidPitchSensorCannotAdvanceAngleStage() {
        val valid = input(pitch = 45.0)
        var state = GuidedShootingDirector.start(valid)
        val invalid = valid.copy(cameraPitchDegrees = Double.NaN)
        repeat(5) { state = GuidedShootingDirector.advance(state, invalid) }
        assertEquals(GuidedStage.ANGLE, state.stage)
        assertEquals(0, state.stableFrames)
    }

    @Test fun initialSceneTargetRemainsFixedWhenDetectorLaterFindsSubject() {
        val scene = input(x = 0.50, y = 0.50, pitch = 0.0, detected = false).copy(
            intent = ShootingIntent.LANDSCAPE
        )
        var state = GuidedShootingDirector.start(scene)
        repeat(3) { state = GuidedShootingDirector.advance(state, scene) }
        val acquired = scene.copy(
            subjectDetected = true,
            detectionConfidence = 0.92,
            subjectCenterX = 0.38,
            subjectCenterY = 0.62
        )
        state = GuidedShootingDirector.advance(state, acquired)
        assertEquals(GuidedStage.COMPOSITION, state.stage)
        assertEquals(0, state.stableFrames)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.50, state.targetCenterY, 0.001)
        val aligned = acquired.copy(subjectCenterX = 0.50, subjectCenterY = 0.50)
        state = GuidedShootingDirector.advance(state, aligned)
        assertEquals(1, state.stableFrames)
    }

    @Test fun twoFoodSubjectsUseCenteredGroupCompositionTarget() {
        val food = input(x = 0.72, y = 0.30, pitch = 45.0, subjectCount = 2)
        val state = GuidedShootingDirector.start(food)
        assertEquals(0.50, state.targetCenterX, 0.001)
        assertEquals(0.54, state.targetCenterY, 0.001)
    }


    @Test fun zoomStageCannotAdvanceWhenSubjectIsLostEvenWithoutZoomAdjustment() {
        var state = GuidedShootingDirector.start(input(area = 0.18))
        repeat(3) { state = GuidedShootingDirector.advance(state, input(area = 0.18)) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)

        // Force a zoom stage with a valid target, then simulate a no-change target.
        val zoomStage = state.copy(stage = GuidedStage.ZOOM, targetZoomRatio = null, stableFrames = 0)
        repeat(5) {
            state = GuidedShootingDirector.advance(
                zoomStage.copy(stableFrames = state.stableFrames),
                input(area = 0.18, detected = false, confidence = 0.0)
            )
        }
        assertEquals(GuidedStage.ZOOM, state.stage)
        assertEquals(0, state.stableFrames)
    }

    @Test fun zoomStageWaitsForSubjectReacquisitionWhenZoomChangeIsUnnecessary() {
        val base = input(area = 0.18)
        var state = GuidedShootingDirector.start(base)
        repeat(3) { state = GuidedShootingDirector.advance(state, base) }
        assertEquals(GuidedStage.COMPOSITION, state.stage)

        val noChangeZoom = state.copy(stage = GuidedStage.ZOOM, targetZoomRatio = null)
        val lost = base.copy(subjectDetected = false, detectionConfidence = 0.0)
        var waiting = noChangeZoom
        repeat(4) { waiting = GuidedShootingDirector.advance(waiting, lost) }
        assertEquals(GuidedStage.ZOOM, waiting.stage)

        repeat(3) { waiting = GuidedShootingDirector.advance(waiting, base) }
        assertEquals(GuidedStage.COMPOSITION, waiting.stage)
    }

}
