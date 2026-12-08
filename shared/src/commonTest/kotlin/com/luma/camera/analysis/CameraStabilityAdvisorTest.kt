package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CameraStabilityAdvisorTest {
    @Test fun insufficientSamplesRemainPending() {
        val result = CameraStabilityAdvisor.evaluate(CameraMotionSample(0.01, 0.02, 2))
        assertFalse(result.stable)
        assertEquals("측정 중", result.level)
    }

    @Test fun lowMotionIsStable() {
        val result = CameraStabilityAdvisor.evaluate(CameraMotionSample(0.04, 0.12, 8))
        assertTrue(result.stable)
        assertEquals("안정", result.level)
    }

    @Test fun moderateMotionSuggestsBracing() {
        val result = CameraStabilityAdvisor.evaluate(CameraMotionSample(0.16, 0.4, 8))
        assertFalse(result.stable)
        assertEquals("미세 흔들림", result.level)
    }

    @Test fun strongMotionWarnsAgainstImmediateCapture() {
        val result = CameraStabilityAdvisor.evaluate(CameraMotionSample(0.5, 1.4, 8))
        assertFalse(result.stable)
        assertEquals("흔들림 감지", result.level)
    }

    @Test fun invalidSensorValuesStayPending() {
        val result = CameraStabilityAdvisor.evaluate(CameraMotionSample(Double.NaN, 0.1, 8))
        assertEquals("측정 중", result.level)
    }

    @Test fun rmsIgnoresInvalidValues() {
        assertEquals(kotlin.math.sqrt(12.5), CameraStabilityAdvisor.rms(listOf(3.0, 4.0, Double.NaN))!!, 0.000001)
        assertNull(CameraStabilityAdvisor.rms(listOf(Double.NaN, Double.POSITIVE_INFINITY)))
    }
}
