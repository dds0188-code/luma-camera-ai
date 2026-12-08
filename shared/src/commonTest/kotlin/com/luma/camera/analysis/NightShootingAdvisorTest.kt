package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NightShootingAdvisorTest {
    @Test
    fun noAdviceForNormalLighting() {
        assertNull(NightShootingAdvisor.evaluate(NightShootingInput(lowLight = false)))
    }

    @Test
    fun movingSubjectPrioritizesFastShutterInLowLight() {
        val result = NightShootingAdvisor.evaluate(
            NightShootingInput(lowLight = true, subjectMotionSpeedPerSecond = 0.5)
        )
        assertEquals(250, result?.suggestedMinimumShutterDenominator)
        assertTrue(result?.guidance?.contains("1/250초") == true)
    }

    @Test
    fun manualExposureStillReceivesGuidanceButNoAutomaticChange() {
        val result = NightShootingAdvisor.evaluate(
            NightShootingInput(
                lowLight = true,
                subjectMotionSpeedPerSecond = 0.5,
                manualExposureEnabled = true
            )
        )
        assertEquals(250, result?.suggestedMinimumShutterDenominator)
        assertTrue(result?.guidance?.contains("수동 셔터") == true)
    }

    @Test
    fun slowerMovementSuggestsOneOneTwentyFifth() {
        val result = NightShootingAdvisor.evaluate(
            NightShootingInput(lowLight = true, subjectMotionSpeedPerSecond = 0.2)
        )
        assertEquals(125, result?.suggestedMinimumShutterDenominator)
    }

    @Test
    fun unstableCameraDoesNotSuggestLongExposure() {
        val result = NightShootingAdvisor.evaluate(
            NightShootingInput(lowLight = true, cameraStable = false)
        )
        assertNull(result?.suggestedMinimumShutterDenominator)
        assertTrue(result?.guidance?.contains("느리게") == true)
    }

    @Test
    fun stableCameraAndStationarySubjectSuggestTripodLongExposure() {
        val result = NightShootingAdvisor.evaluate(
            NightShootingInput(lowLight = true, subjectMotionSpeedPerSecond = 0.02, cameraStable = true)
        )
        assertEquals("저조도 · 정물/야경", result?.title)
        assertTrue(result?.guidance?.contains("삼각대") == true)
    }

    @Test
    fun invalidMotionSpeedIsIgnored() {
        val result = NightShootingAdvisor.evaluate(
            NightShootingInput(lowLight = true, subjectMotionSpeedPerSecond = Double.NaN)
        )
        assertEquals("저조도 촬영", result?.title)
    }
}
