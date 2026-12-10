package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CaptureReadinessAdvisorTest {
    private fun goodInput() = CaptureReadinessInput(
        subjectDetected = true,
        detectionConfidence = 0.92,
        compositionScore = 84,
        edgeClearanceRatio = 0.08,
        horizonTiltDegrees = 0.8,
        stableFrames = 3,
        levelScene = true,
        lightingCondition = "피사체 조명 양호"
    )

    @Test fun stableWellFramedSubjectIsReady() {
        val result = CaptureReadinessAdvisor.evaluate(goodInput())
        assertTrue(result.ready)
        assertEquals("촬영 준비 완료", result.title)
        assertTrue(result.issues.isEmpty())
    }

    @Test fun missingSubjectBlocksReadiness() {
        val result = CaptureReadinessAdvisor.evaluate(goodInput().copy(subjectDetected = false))
        assertFalse(result.ready)
        assertTrue(result.issues.any { it.contains("주 피사체") })
    }

    @Test fun unstableOrWeakDetectionBlocksReadiness() {
        val result = CaptureReadinessAdvisor.evaluate(
            goodInput().copy(detectionConfidence = 0.3, stableFrames = 0)
        )
        assertFalse(result.ready)
        assertEquals(2, result.issues.size)
    }

    @Test fun tightEdgesAndTiltAreReported() {
        val result = CaptureReadinessAdvisor.evaluate(
            goodInput().copy(edgeClearanceRatio = 0.01, horizonTiltDegrees = 5.0)
        )
        assertFalse(result.ready)
        assertTrue(result.issues.any { it.contains("여백") })
        assertTrue(result.issues.any { it.contains("수평") })
    }

    @Test fun clippedHighlightsAndBacklightAreWarnings() {
        val result = CaptureReadinessAdvisor.evaluate(goodInput().copy(lightingCondition = "피사체 하이라이트"))
        assertFalse(result.ready)
        assertTrue(result.issues.any { it.contains("디테일") })
    }
    @Test fun unavailableHorizonMeasurementBlocksLevelSceneReadiness() {
        val result = CaptureReadinessAdvisor.evaluate(
            goodInput().copy(horizonTiltDegrees = Double.NaN)
        )
        assertFalse(result.ready)
        assertTrue(result.issues.any { it.contains("수평 상태를 확인할 수 없어요") })
    }

    @Test fun invalidHorizonDoesNotBlockNonLevelScene() {
        val result = CaptureReadinessAdvisor.evaluate(
            goodInput().copy(levelScene = false, horizonTiltDegrees = Double.NaN)
        )
        assertTrue(result.ready)
    }

    @Test fun detectedCameraShakeBlocksReadiness() {
        val result = CaptureReadinessAdvisor.evaluate(goodInput().copy(cameraStable = false))
        assertFalse(result.ready)
        assertTrue(result.issues.any { it.contains("흔들림") })
    }

    @Test fun unavailableMotionSensorsDoNotBlockReadiness() {
        val result = CaptureReadinessAdvisor.evaluate(goodInput().copy(cameraStable = null))
        assertTrue(result.ready)
    }

    @Test fun stableCameraKeepsReadinessWhenOtherChecksPass() {
        val result = CaptureReadinessAdvisor.evaluate(goodInput().copy(cameraStable = true))
        assertTrue(result.ready)
    }


    @Test fun outOfRangeDetectionConfidenceCannotPassReadiness() {
        val result = CaptureReadinessAdvisor.evaluate(goodInput().copy(detectionConfidence = 1.4))
        assertFalse(result.ready)
        assertTrue(result.issues.any { it.contains("인식이 불안정") })
    }

    @Test fun malformedCompositionAndEdgeMetricsAreRejected() {
        val result = CaptureReadinessAdvisor.evaluate(
            goodInput().copy(compositionScore = 140, edgeClearanceRatio = Double.NaN)
        )
        assertFalse(result.ready)
        assertTrue(result.issues.any { it.contains("구도") })
        assertTrue(result.issues.any { it.contains("여백") })
    }

    @Test fun impossibleStableFrameCountIsNotAcceptedAsReady() {
        val result = CaptureReadinessAdvisor.evaluate(goodInput().copy(stableFrames = 999))
        assertFalse(result.ready)
        assertTrue(result.issues.any { it.contains("안정") })
    }

}
