package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubjectMotionAnalyzerTest {
    private fun observation(x: Double, y: Double, time: Long) =
        SubjectMotionObservation(x, y, time)

    @Test
    fun fastSubjectMovementRecommendsFastShutter() {
        val result = SubjectMotionAnalyzer.estimate(
            observation(0.2, 0.5, 1_000_000_000L),
            observation(0.3, 0.5, 1_100_000_000L)
        )
        assertEquals("빠른 움직임", result?.level)
        assertEquals(500, result?.suggestedMinimumShutterDenominator)
        assertTrue(result?.recommendation?.contains("1/500초") == true)
    }

    @Test
    fun moderateMovementRecommendsOneTwoHundredFiftieth() {
        val result = SubjectMotionAnalyzer.estimate(
            observation(0.2, 0.5, 2_000_000_000L),
            observation(0.25, 0.5, 2_100_000_000L)
        )
        assertEquals("움직임 있음", result?.level)
        assertEquals(250, result?.suggestedMinimumShutterDenominator)
    }

    @Test
    fun slowMovementRecommendsOneOneTwentyFifth() {
        val result = SubjectMotionAnalyzer.estimate(
            observation(0.2, 0.5, 3_000_000_000L),
            observation(0.22, 0.5, 3_100_000_000L)
        )
        assertEquals("느린 움직임", result?.level)
        assertEquals(125, result?.suggestedMinimumShutterDenominator)
    }

    @Test
    fun stationarySubjectDoesNotForceFasterShutter() {
        val result = SubjectMotionAnalyzer.estimate(
            observation(0.2, 0.5, 4_000_000_000L),
            observation(0.205, 0.5, 4_100_000_000L)
        )
        assertEquals("움직임 적음", result?.level)
        assertNull(result?.suggestedMinimumShutterDenominator)
        assertNull(result?.recommendation)
    }

    @Test
    fun invalidCoordinatesAreIgnored() {
        assertNull(
            SubjectMotionAnalyzer.estimate(
                observation(Double.NaN, 0.5, 1_000_000_000L),
                observation(0.3, 0.5, 1_100_000_000L)
            )
        )
    }

    @Test
    fun duplicateReversedAndStaleTimestampsAreIgnored() {
        val start = observation(0.2, 0.5, 5_000_000_000L)
        assertNull(SubjectMotionAnalyzer.estimate(start, observation(0.3, 0.5, 5_000_000_000L)))
        assertNull(SubjectMotionAnalyzer.estimate(start, observation(0.3, 0.5, 4_900_000_000L)))
        assertNull(SubjectMotionAnalyzer.estimate(start, observation(0.3, 0.5, 6_100_000_001L)))
    }

    @Test
    fun diagonalMovementUsesBothAxes() {
        val result = SubjectMotionAnalyzer.estimate(
            observation(0.2, 0.2, 6_000_000_000L),
            observation(0.3, 0.3, 6_200_000_000L)
        )
        assertTrue((result?.normalizedSpeedPerSecond ?: 0.0) > 0.7)
        assertFalse(result?.level == "움직임 적음")
    }
}
