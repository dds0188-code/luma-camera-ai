package com.luma.camera.analysis

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Heuristic composition coach built on normalized detector geometry.
 * It scores framing cues, not photographic taste or image quality.
 */
data class AestheticCompositionAdvice(
    val score: Int,
    val grade: String,
    val targetX: Double,
    val targetY: Double,
    val guidance: String
)

/** Normalized free space between the detected composition bounds and each frame edge. */
data class CompositionFrameMargins(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double
)

object AestheticCompositionAdvisor {
    private const val MOVEMENT_DEAD_ZONE = 0.07
    private const val MIN_MOVEMENT_CONFIDENCE = 0.45
    private const val MIN_MOVEMENT_ERROR = 0.12

    fun evaluate(
        intent: ShootingIntent?,
        centerX: Double,
        centerY: Double,
        areaRatio: Double,
        edgeClearanceRatio: Double,
        confidence: Double,
        backgroundDistractionCount: Int,
        overlapWarning: Boolean,
        grouped: Boolean,
        frameMargins: CompositionFrameMargins? = null
    ): AestheticCompositionAdvice {
        // Invalid detector geometry must never produce a confident-looking score.
        val geometryValid = centerX.isFinite() && centerY.isFinite() &&
            areaRatio.isFinite() && edgeClearanceRatio.isFinite() && confidence.isFinite()
        val x = centerX.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.5
        val y = centerY.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.5
        val area = areaRatio.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val edgeClearance = edgeClearanceRatio.takeIf { it.isFinite() }?.coerceIn(0.0, 0.5) ?: 0.0
        val safeConfidence = confidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val safeDistractionCount = backgroundDistractionCount.coerceAtLeast(0)
        val marginsValid = frameMargins?.let {
            listOf(it.left, it.top, it.right, it.bottom).all { margin ->
                margin.isFinite() && margin in 0.0..1.0
            }
        } ?: false
        val margins = frameMargins?.takeIf { marginsValid }?.let {
            CompositionFrameMargins(
                it.left.coerceIn(0.0, 0.5),
                it.top.coerceIn(0.0, 0.5),
                it.right.coerceIn(0.0, 0.5),
                it.bottom.coerceIn(0.0, 0.5)
            )
        }
        val target = when (intent) {
            ShootingIntent.PORTRAIT -> if (x < 0.5) 0.38 to 0.42 else 0.62 to 0.42
            // A single hero dish benefits from a thirds placement; a coherent
            // multi-item spread is intentionally centered as one visual group.
            ShootingIntent.FOOD -> if (grouped) 0.50 to 0.54
                else (if (x < 0.5) 0.38 else 0.62) to 0.54
            ShootingIntent.LANDSCAPE -> (if (x < 0.5) 0.38 else 0.62) to
                (if (y < 0.5) 0.62 else 0.38)
            ShootingIntent.ARCHITECTURE -> 0.50 to 0.50
            null -> if (x < 0.5) 0.38 to 0.42 else 0.62 to 0.42
        }
        val placementError = hypot(x - target.first, y - target.second) / 0.707
        // Prefer directional frame margins when available so the warning matches the actual tight edge.
        val effectiveEdgeClearance = margins?.let { minOf(it.left, it.top, it.right, it.bottom) } ?: edgeClearance
        val edgeGuidance = margins?.let {
            val tightest = minOf(it.left, it.top, it.right, it.bottom)
            when {
                tightest >= 0.035 -> null
                tightest == it.left -> "왼쪽 가장자리 여백을 조금 더 확보하세요."
                tightest == it.right -> "오른쪽 가장자리 여백을 조금 더 확보하세요."
                tightest == it.top -> "위쪽 가장자리 여백을 조금 더 확보하세요."
                else -> "아래쪽 가장자리 여백을 조금 더 확보하세요."
            }
        } ?: if (edgeClearance < 0.035) "프레임 가장자리 여백을 조금 더 확보하세요." else null
        val placementScore = (30.0 * (1.0 - placementError.coerceIn(0.0, 1.0))).toInt()
        val (idealMin, idealMax) = when (intent) {
            ShootingIntent.PORTRAIT -> 0.10 to 0.48
            ShootingIntent.FOOD -> 0.08 to 0.42
            ShootingIntent.LANDSCAPE -> 0.025 to 0.30
            ShootingIntent.ARCHITECTURE -> 0.06 to 0.52
            null -> 0.05 to 0.40
        }
        val scaleScore = when {
            area in idealMin..idealMax -> 25
            area < idealMin -> (25.0 * (area / idealMin.coerceAtLeast(0.001))).toInt()
            else -> (25.0 * (idealMax / area.coerceAtLeast(0.001))).toInt()
        }.coerceIn(0, 25)
        val marginScore = if (margins != null) {
            val left = (margins.left / 0.08).coerceIn(0.0, 1.0)
            val top = (margins.top / 0.08).coerceIn(0.0, 1.0)
            val right = (margins.right / 0.08).coerceIn(0.0, 1.0)
            val bottom = (margins.bottom / 0.08).coerceIn(0.0, 1.0)
            val weightedMargin = when (intent) {
                ShootingIntent.PORTRAIT -> (left * 0.8 + top * 1.4 + right * 0.8 + bottom * 0.7) / 3.7
                ShootingIntent.FOOD -> (left + top + right + bottom) / 4.0
                ShootingIntent.LANDSCAPE -> (left * 1.1 + top + right * 1.1 + bottom) / 4.2
                ShootingIntent.ARCHITECTURE -> {
                    // Architectural framing benefits from deliberate symmetry on both axes.
                    // Compare normalized margin scores so a small but real imbalance is visible.
                    val horizontalBalance = 1.0 - abs(left - right)
                    val verticalBalance = 1.0 - abs(top - bottom)
                    val symmetry = (horizontalBalance + verticalBalance) / 2.0
                    val marginCoverage = (left + right + top * 0.8 + bottom * 0.8) / 3.6
                    marginCoverage * 0.65 + symmetry * 0.35
                }
                null -> (left + top + right + bottom) / 4.0
            }
            (20.0 * weightedMargin.coerceIn(0.0, 1.0)).toInt()
        } else {
            (20.0 * (edgeClearance / 0.08).coerceIn(0.0, 1.0)).toInt()
        }
        // Translate the desired subject shift into the opposite camera movement:
        // panning right makes the scene move left in the preview, and tilting up
        // makes the scene move down. Keep a dead zone to avoid twitchy micro-directions.
        val movementCue = if (geometryValid && safeConfidence >= MIN_MOVEMENT_CONFIDENCE && placementError > MIN_MOVEMENT_ERROR) {
            val horizontal = when {
                target.first - x > MOVEMENT_DEAD_ZONE -> "카메라를 왼쪽으로"
                target.first - x < -MOVEMENT_DEAD_ZONE -> "카메라를 오른쪽으로"
                else -> null
            }
            val vertical = when {
                target.second - y > MOVEMENT_DEAD_ZONE -> "아래로 살짝"
                target.second - y < -MOVEMENT_DEAD_ZONE -> "위로 살짝"
                else -> null
            }
            val directions = listOfNotNull(horizontal, vertical)
            if (directions.isEmpty()) "" else
                "구도 위치를 맞추려면 " + directions.joinToString("·") + " 움직여 보세요."
        } else ""

        val confidenceScore = (15.0 * safeConfidence).toInt()
        val clutterPenalty = (safeDistractionCount.coerceAtMost(3) * 3) +
            (if (overlapWarning) 5 else 0)
        val rawScore = (placementScore + scaleScore + marginScore + confidenceScore + 10 -
            clutterPenalty).coerceIn(0, 100)
        // Weak or invalid detections can guide framing, but cannot certify composition quality.
        val score = when {
            !geometryValid -> rawScore.coerceAtMost(35)
            safeConfidence < 0.45 -> rawScore.coerceAtMost(54)
            else -> rawScore
        }
        val grade = when {
            !geometryValid || safeConfidence < 0.45 -> "분석 신뢰 부족"
            score >= 88 -> "매우 좋음"
            score >= 72 -> "좋음"
            score >= 55 -> "다듬기"
            else -> "재구성 추천"
        }
        val guidance = when {
            !geometryValid || safeConfidence < 0.45 -> "피사체 인식이 불안정해 구도 점수를 확정할 수 없어요 · 카메라를 잠시 고정하고 대상을 다시 잡아주세요."
            effectiveEdgeClearance < 0.035 -> (edgeGuidance ?: "프레임 가장자리 여백을 조금 더 확보하세요.") + " 인스타그램 피드에서 답답하게 잘리지 않도록 한 걸음 물러나 보세요."
            intent == ShootingIntent.ARCHITECTURE && margins != null &&
                (abs(margins.left - margins.right) > 0.10 || abs(margins.top - margins.bottom) > 0.10) ->
                if (abs(margins.left - margins.right) >= abs(margins.top - margins.bottom)) {
                    "건축물의 좌우 여백이 비대칭이에요 · 중앙 축을 기준으로 카메라 위치를 미세 조정해 수직선과 양쪽 공간을 균형 있게 맞춰보세요."
                } else {
                    "건축물의 위아래 여백이 비대칭이에요 · 건물의 중심 높이를 정리해 프레임 안의 균형을 맞춰보세요."
                }
            backgroundDistractionCount > 0 -> "배경 윤곽이 피사체에 붙어 보여요 · 좌우로 조금 이동해 배경을 정리해 보세요."
            overlapWarning -> "겹친 윤곽을 분리해 보세요 · 카메라 위치를 옆으로 바꾸면 입체감이 살아날 수 있어요."
            area < idealMin -> "피사체 존재감이 약해요 · 한 단계 가까이 가되 주변 여백은 남겨보세요."
            area > idealMax -> "화면이 조금 빽빽해요 · 살짝 뒤로 이동해 숨 쉴 공간을 만들어 보세요."
            placementError > 0.28 && intent == ShootingIntent.PORTRAIT ->
                "인물의 시선 방향에 여백을 남기고 얼굴을 상단 삼분할선 근처에 배치해 보세요."
            placementError > 0.28 && intent == ShootingIntent.LANDSCAPE ->
                "하늘과 땅의 비중을 의도적으로 나누고 주제가 삼분할 지점에 오도록 이동해 보세요."
            placementError > 0.28 && intent == ShootingIntent.ARCHITECTURE ->
                "건축물의 수직선을 맞추고 좌우 여백을 균형 있게 정리해 보세요."
            placementError > 0.28 && intent == ShootingIntent.FOOD ->
                "음식의 형태가 잘 보이는 방향으로 이동하고 접시 주변에 여백을 남겨보세요."
            placementError > 0.28 ->
                "피사체를 삼분할 지점에 두고 시선이 향하는 쪽에 여백을 남겨보세요."
            grouped -> "주요 피사체가 한 프레임에 잘 모였어요 · 보조 요소가 주제를 돕는지 확인해 보세요."
            else -> "구도가 안정적이에요 · 배경을 한 번 더 정리하고 촬영해 보세요."
        }
        val finalGuidance = listOf(guidance, movementCue).filter { it.isNotBlank() }.joinToString(" ")
        return AestheticCompositionAdvice(score, grade, target.first, target.second, finalGuidance)
    }
}
