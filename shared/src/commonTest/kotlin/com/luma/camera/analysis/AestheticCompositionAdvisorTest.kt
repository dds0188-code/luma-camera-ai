package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AestheticCompositionAdvisorTest {
    @Test fun portraitUsesStableCenteredUpperThirdTargetAndEyeRoomGuidanceWhenOffTarget() {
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
        assertEquals(0.50, advice.targetX, 0.001)
        assertEquals(0.38, advice.targetY, 0.001)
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
            centerX = 0.80,
            centerY = 0.80,
            areaRatio = 0.14,
            edgeClearanceRatio = 0.10,
            confidence = 0.90,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        assertTrue(advice.guidance.contains("하늘과 땅"))
    }

    @Test fun singleFoodSubjectUsesThirdsTargetConsistentWithShootingDirector() {
        val left = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.20,
            centerY = 0.54,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.10,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        val right = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.80,
            centerY = 0.54,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.10,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        assertEquals(0.38, left.targetX, 0.001)
        assertEquals(0.62, right.targetX, 0.001)
        assertEquals(0.54, left.targetY, 0.001)
    }

    @Test fun groupedFoodCompositionKeepsCenteredTarget() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.80,
            centerY = 0.54,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.10,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = true
        )
        assertEquals(0.50, advice.targetX, 0.001)
        assertEquals(0.54, advice.targetY, 0.001)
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
        assertTrue(advice.score <= 54)
        assertEquals("분석 신뢰 부족", advice.grade)
    }

    @Test fun invalidGeometryCannotReceiveAConfidentCompositionGrade() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.PORTRAIT,
            centerX = Double.NaN,
            centerY = Double.POSITIVE_INFINITY,
            areaRatio = Double.NaN,
            edgeClearanceRatio = Double.NaN,
            confidence = 0.99,
            backgroundDistractionCount = -4,
            overlapWarning = false,
            grouped = false
        )
        assertTrue(advice.score <= 35)
        assertEquals("분석 신뢰 부족", advice.grade)
        assertTrue(advice.guidance.contains("구도 점수를 확정할 수 없어요"))
        assertTrue(advice.targetX.isFinite())
        assertTrue(advice.targetY.isFinite())
    }

    @Test fun portraitScorePrioritizesHeadroomOverEqualSideMargin() {
        val withHeadroom = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.PORTRAIT,
            centerX = 0.62,
            centerY = 0.42,
            areaRatio = 0.22,
            edgeClearanceRatio = 0.01,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false,
            frameMargins = CompositionFrameMargins(0.12, 0.12, 0.12, 0.01)
        )
        val withoutHeadroom = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.PORTRAIT,
            centerX = 0.62,
            centerY = 0.42,
            areaRatio = 0.22,
            edgeClearanceRatio = 0.01,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false,
            frameMargins = CompositionFrameMargins(0.12, 0.01, 0.12, 0.12)
        )
        assertTrue(withHeadroom.score > withoutHeadroom.score)
    }

    @Test fun architectureScoreRewardsBalancedLeftAndRightMargins() {
        val balanced = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.ARCHITECTURE,
            centerX = 0.50,
            centerY = 0.50,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.04,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false,
            frameMargins = CompositionFrameMargins(0.08, 0.08, 0.08, 0.08)
        )
        val unbalanced = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.ARCHITECTURE,
            centerX = 0.50,
            centerY = 0.50,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.04,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false,
            frameMargins = CompositionFrameMargins(0.01, 0.08, 0.15, 0.08)
        )
        assertTrue(balanced.score > unbalanced.score)
    }

    @Test fun architectureScoreRewardsBalancedMarginsOnBothAxes() {
        val balanced = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.ARCHITECTURE,
            centerX = 0.50,
            centerY = 0.50,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.05,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false,
            frameMargins = CompositionFrameMargins(0.125, 0.125, 0.125, 0.125)
        )
        val verticallyUnbalanced = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.ARCHITECTURE,
            centerX = 0.50,
            centerY = 0.50,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.05,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false,
            frameMargins = CompositionFrameMargins(0.125, 0.05, 0.125, 0.20)
        )
        assertTrue(balanced.score > verticallyUnbalanced.score)
    }

    @Test fun architectureGuidanceIdentifiesVerticalMarginImbalance() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.ARCHITECTURE,
            centerX = 0.50,
            centerY = 0.50,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.05,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false,
            frameMargins = CompositionFrameMargins(0.125, 0.05, 0.125, 0.20)
        )
        assertTrue(advice.guidance.contains("위아래 여백이 비대칭"))
    }

    @Test fun tightDirectionalFrameMarginDrivesEdgeWarningEvenWhenScalarClearanceIsHigh() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.50,
            centerY = 0.54,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.12,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false,
            frameMargins = CompositionFrameMargins(0.10, 0.01, 0.10, 0.10)
        )
        assertTrue(advice.guidance.contains("위쪽 가장자리"))
    }
    @Test fun edgeWarningNamesTheSpecificTightFrameSide() {
        val cases = listOf(
            CompositionFrameMargins(0.01, 0.10, 0.10, 0.10) to "왼쪽 가장자리",
            CompositionFrameMargins(0.10, 0.10, 0.01, 0.10) to "오른쪽 가장자리",
            CompositionFrameMargins(0.10, 0.01, 0.10, 0.10) to "위쪽 가장자리",
            CompositionFrameMargins(0.10, 0.10, 0.10, 0.01) to "아래쪽 가장자리"
        )
        cases.forEach { (margins, expected) ->
            val advice = AestheticCompositionAdvisor.evaluate(
                intent = ShootingIntent.FOOD, centerX = 0.50, centerY = 0.54,
                areaRatio = 0.20, edgeClearanceRatio = 0.12, confidence = 0.95,
                backgroundDistractionCount = 0, overlapWarning = false, grouped = false,
                frameMargins = margins
            )
            assertTrue(advice.guidance.contains(expected), advice.guidance)
        }
    }
    @Test fun invalidDirectionalMarginsFallBackToScalarEdgeClearance() {
        val withoutMargins = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.50,
            centerY = 0.54,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.08,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        val invalidMargins = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.50,
            centerY = 0.54,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.08,
            confidence = 0.95,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false,
            frameMargins = CompositionFrameMargins(-0.2, 0.08, 0.08, 0.08)
        )
        assertEquals(withoutMargins.score, invalidMargins.score)
    }

    @Test fun givesStableOppositeCameraPanAndTiltDirectionsForOffCenterFood() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.30,
            centerY = 0.72,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.10,
            confidence = 0.94,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        assertTrue(advice.guidance.contains("카메라를 왼쪽으로"))
        assertTrue(advice.guidance.contains("아래로 살짝"))
    }

    @Test fun reversesCameraMovementWhenSubjectIsOnOppositeSideOfTarget() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.70,
            centerY = 0.30,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.10,
            confidence = 0.94,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        assertTrue(advice.guidance.contains("카메라를 오른쪽으로"))
        assertTrue(advice.guidance.contains("위로 살짝"))
    }

    @Test fun weakDetectionDoesNotReceivePreciseCameraMovementDirections() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.30,
            centerY = 0.72,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.10,
            confidence = 0.35,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        assertTrue(!advice.guidance.contains("카메라를 왼쪽으로"))
        assertTrue(!advice.guidance.contains("위로 살짝"))
    }

    @Test fun nearTargetSubjectDoesNotReceiveMicroCorrectionDirections() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.43,
            centerY = 0.59,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.10,
            confidence = 0.96,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        assertTrue(!advice.guidance.contains("카메라를 왼쪽으로"))
        assertTrue(!advice.guidance.contains("카메라를 오른쪽으로"))
        assertTrue(!advice.guidance.contains("위로 살짝"))
        assertTrue(!advice.guidance.contains("아래로 살짝"))
    }

    @Test fun staleMovementCueIsAbsentWhenDetectionConfidenceDrops() {
        val advice = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.FOOD,
            centerX = 0.20,
            centerY = 0.80,
            areaRatio = 0.20,
            edgeClearanceRatio = 0.10,
            confidence = 0.20,
            backgroundDistractionCount = 0,
            overlapWarning = false,
            grouped = false
        )
        assertTrue(!advice.guidance.contains("카메라를 왼쪽으로"))
        assertTrue(!advice.guidance.contains("카메라를 오른쪽으로"))
        assertTrue(!advice.guidance.contains("위로 살짝"))
        assertTrue(!advice.guidance.contains("아래로 살짝"))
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

    @Test fun portraitTargetDoesNotFlipWhenSubjectCrossesFrameCenter() {
        val left = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.PORTRAIT, centerX = 0.35, centerY = 0.55,
            areaRatio = 0.22, edgeClearanceRatio = 0.10, confidence = 0.94,
            backgroundDistractionCount = 0, overlapWarning = false, grouped = false
        )
        val right = AestheticCompositionAdvisor.evaluate(
            intent = ShootingIntent.PORTRAIT, centerX = 0.65, centerY = 0.55,
            areaRatio = 0.22, edgeClearanceRatio = 0.10, confidence = 0.94,
            backgroundDistractionCount = 0, overlapWarning = false, grouped = false
        )
        assertEquals(0.50, left.targetX, 0.001)
        assertEquals(left.targetX, right.targetX, 0.001)
        assertEquals(0.38, left.targetY, 0.001)
        assertEquals(left.targetY, right.targetY, 0.001)
    }
    @Test fun unknownSceneUsesNeutralTargetRegardlessOfSubjectSide() {
        val left = AestheticCompositionAdvisor.evaluate(
            intent = null, centerX = 0.20, centerY = 0.60, areaRatio = 0.18,
            edgeClearanceRatio = 0.10, confidence = 0.90,
            backgroundDistractionCount = 0, overlapWarning = false, grouped = false
        )
        val right = AestheticCompositionAdvisor.evaluate(
            intent = null, centerX = 0.80, centerY = 0.60, areaRatio = 0.18,
            edgeClearanceRatio = 0.10, confidence = 0.90,
            backgroundDistractionCount = 0, overlapWarning = false, grouped = false
        )
        assertEquals(0.50, left.targetX, 0.001)
        assertEquals(0.50, right.targetX, 0.001)
        assertEquals(0.50, left.targetY, 0.001)
        assertEquals(0.50, right.targetY, 0.001)
    }

}
