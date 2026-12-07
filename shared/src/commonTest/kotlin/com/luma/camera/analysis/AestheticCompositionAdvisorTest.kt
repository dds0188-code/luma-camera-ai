package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AestheticCompositionAdvisorTest {
    @Test fun portraitUsesUpperThirdTargetAndEyeRoomGuidanceWhenOffTarget() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.PORTRAIT,
            centerX = 0.50,
            centerY = 0.70,
            areaRatio = 0.22,
            edgeClearanceRatio = 0.10,
            confidence = 0.94,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        assertEquals(0.62, advice.targetX, 0.001)
        assertEquals(0.42, advice.targetY, 0.001)
        assertTrue(advice.guidance.contains("시선 방향"))
    }

    @Test fun foodSceneRewardsIntentionalCenteredFoodFraming() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.50,
            centerY = 0.54,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.10,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = true
        )
        assertTrue(advice.score >= 88)
        assertEquals("매우 좋음", advice.grade)
        assertTrue(advice.guidance.contains("잘 모였어요"))
    }

    @Test fun landscapeSceneEncouragesThirdsAndIntentionalSkyGroundBalance() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.LANDSCAPE,
            centerX = 0.50,
            centerY = 0.50,
            areaRatio = 0.14,
            edgeClearanceRatio = 0.10,
            confidence = 0.90,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        assertTrue(advice.guidance.contains("하늘과 땅"))
    }

    @Test fun lowConfidenceNeverReceivesOverconfidentStyleAdvice() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.50,
            centerY = 0.54,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.10,
            confidence = 0.30,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        assertTrue(advice.guidance.contains("인식이 불안정"))
    }

    @Test fun frameEdgeAndBackgroundDistractionsReduceScore() {
        val clean = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.ARCHITECTURE,
            centerX = 0.50,
            centerY = 0.50,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.12,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        val cluttered = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.ARCHITECTURE,
            centerX = 0.50,
            centerY = 0.50,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.01,
            confidence = 0.95,
            backgroundDistractionCount = 2,
            overlapWarning = true,
            grouped = false
        )
        assertTrue(clean.score > cluttered.score)
        assertTrue(cluttered.guidance.contains("여백"))
    }
}
