package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals

class SubjectLightingStabilizerTest {
    private fun result(
        condition: String,
        subject: Int = 100,
        surrounding: Int = 110,
        guidance: String = condition
    ) = SubjectLightingResult(
        subjectLuminance = subject,
        surroundingLuminance = surrounding,
        subjectShadowPercent = 10,
        subjectHighlightPercent = 5,
        leftRightDifference = 12,
        condition = condition,
        guidance = guidance
    )

    @Test fun firstObservationIsReturnedImmediately() {
        val stabilizer = SubjectLightingStabilizer()
        assertEquals("피사체 조명 양호", stabilizer.update(result("피사체 조명 양호")).condition)
    }

    @Test fun singleNoisyConditionChangeDoesNotReplaceCurrentGuidance() {
        val stabilizer = SubjectLightingStabilizer()
        stabilizer.update(result("피사체 조명 양호"))
        val noisy = stabilizer.update(result("피사체 역광", guidance = "일시적인 역광"))
        assertEquals("피사체 조명 양호", noisy.condition)
        assertEquals("피사체 조명 양호", noisy.guidance)
    }

    @Test fun repeatedConditionChangeIsConfirmed() {
        val stabilizer = SubjectLightingStabilizer()
        stabilizer.update(result("피사체 조명 양호"))
        stabilizer.update(result("피사체 역광"))
        val confirmed = stabilizer.update(result("피사체 역광"))
        assertEquals("피사체 역광", confirmed.condition)
    }

    @Test fun numericReadingsAreSmoothedWhileConditionStaysTheSame() {
        val stabilizer = SubjectLightingStabilizer(smoothingAlpha = 0.5)
        stabilizer.update(result("피사체 조명 양호", subject = 100))
        val smoothed = stabilizer.update(result("피사체 조명 양호", subject = 140))
        assertEquals(120, smoothed.subjectLuminance)
    }

    @Test fun resetClearsPreviousCondition() {
        val stabilizer = SubjectLightingStabilizer()
        stabilizer.update(result("피사체 조명 양호"))
        stabilizer.reset()
        assertEquals("피사체 역광", stabilizer.update(result("피사체 역광")).condition)
    }
}
