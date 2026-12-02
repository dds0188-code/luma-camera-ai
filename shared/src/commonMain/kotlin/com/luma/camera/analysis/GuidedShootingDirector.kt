package com.luma.camera.analysis

import kotlin.math.abs
import kotlin.math.sqrt

enum class GuidedStage { ANGLE, ZOOM, COMPOSITION, READY }

data class GuidedShootingInput(
    val intent: ShootingIntent,
    val cameraPitchDegrees: Double,
    val currentZoomRatio: Float,
    val minZoomRatio: Float,
    val maxZoomRatio: Float,
    val detectedObjectAreaRatio: Double,
    val subjectCenterX: Double,
    val subjectCenterY: Double,
    val subjectDetected: Boolean
)

data class GuidedShootingState(
    val stage: GuidedStage = GuidedStage.ANGLE,
    val stableFrames: Int = 0,
    val targetPitchDegrees: Double = 0.0,
    val targetZoomRatio: Float? = null,
    val targetCenterX: Double = 0.62,
    val targetCenterY: Double = 0.50,
    val instruction: String = "촬영 장면을 분석하고 있습니다."
)

/**
 * A deterministic, hysteresis-based shooting sequence.
 *
 * It deliberately locks the current step until the target has been held for several
 * analysis frames. This prevents recommendations from bouncing between steps as the
 * preview changes slightly. It uses only on-device geometry and camera capabilities;
 * it does not claim semantic or artistic understanding beyond the available signals.
 */
object GuidedShootingDirector {
    private const val REQUIRED_STABLE_FRAMES = 3

    fun start(input: GuidedShootingInput): GuidedShootingState {
        val targetPitch = targetPitch(input.intent)
        return GuidedShootingState(
            stage = GuidedStage.ANGLE,
            targetPitchDegrees = targetPitch,
            targetCenterX = preferredThird(input.subjectCenterX),
            instruction = angleInstruction(input.intent, targetPitch)
        )
    }

    fun advance(
        previous: GuidedShootingState,
        input: GuidedShootingInput
    ): GuidedShootingState {
        val safePitch = input.cameraPitchDegrees.takeIf { it.isFinite() } ?: 0.0
        val safeZoom = input.currentZoomRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
        val minZoom = input.minZoomRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
        val maxZoom = input.maxZoomRatio.takeIf { it.isFinite() && it >= minZoom } ?: minZoom
        val area = input.detectedObjectAreaRatio.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val centerX = input.subjectCenterX.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.5
        val centerY = input.subjectCenterY.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.5
        val targetPitch = targetPitch(input.intent)
        // Lock the zoom target when entering the zoom stage; never chase a moving target
        // as the user changes zoom while trying to reach the recommendation.
        val targetZoom = previous.targetZoomRatio ?: recommendedZoom(area, safeZoom, minZoom, maxZoom)
        // Keep the chosen third fixed throughout composition guidance to prevent left/right flipping.
        val targetX = if (previous.stage == GuidedStage.COMPOSITION) previous.targetCenterX else preferredThird(centerX)
        val pitchTolerance = if (input.intent == ShootingIntent.FOOD) 9.0 else 5.0

        if (previous.stage == GuidedStage.READY) {
            return previous.copy(
                targetPitchDegrees = targetPitch,
                targetZoomRatio = targetZoom,
                targetCenterX = targetX,
                targetCenterY = 0.50,
                instruction = "4단계 · 촬영 준비 완료 · 초점과 노출을 확인하고 촬영하세요."
            )
        }

        val satisfied = when (previous.stage) {
            GuidedStage.ANGLE -> abs(safePitch - targetPitch) <= pitchTolerance
            GuidedStage.ZOOM -> targetZoom == null || abs(safeZoom - targetZoom) <= 0.12f
            GuidedStage.COMPOSITION -> input.subjectDetected &&
                abs(centerX - previous.targetCenterX) <= 0.085 &&
                abs(centerY - 0.50) <= 0.13
            GuidedStage.READY -> true
        }
        val stable = if (satisfied) previous.stableFrames + 1 else 0
        val nextStage = if (stable >= REQUIRED_STABLE_FRAMES) {
            when (previous.stage) {
                GuidedStage.ANGLE -> if (targetZoom == null) GuidedStage.COMPOSITION else GuidedStage.ZOOM
                GuidedStage.ZOOM -> GuidedStage.COMPOSITION
                GuidedStage.COMPOSITION -> GuidedStage.READY
                GuidedStage.READY -> GuidedStage.READY
            }
        } else previous.stage
        val nextStable = if (nextStage != previous.stage) 0 else stable

        val nextTargetX = if (nextStage == GuidedStage.COMPOSITION) targetX else previous.targetCenterX
        val instruction = when (nextStage) {
            GuidedStage.ANGLE -> angleInstruction(input.intent, targetPitch)
            GuidedStage.ZOOM -> if (targetZoom == null) {
                "현재 배율을 유지하세요. 불필요한 확대는 하지 않습니다."
            } else {
                "2단계 · 각도 확인 완료 · 배율을 ${"%.1f".format(targetZoom)}×에 맞춰보세요."
            }
            GuidedStage.COMPOSITION -> if (!input.subjectDetected) {
                "3단계 · 주요 피사체를 화면에 담아주세요. 감지되면 배치 위치를 안내합니다."
            } else {
                val side = if (nextTargetX < 0.5) "왼쪽" else "오른쪽"
                "3단계 · 배율 확인 완료 · 주요 피사체를 ${side} 삼분할 지점으로 옮기고 주변 여백을 남겨보세요."
            }
            GuidedStage.READY -> "4단계 · 촬영 준비 완료 · 초점, 노출, 배경 가장자리를 확인하고 촬영하세요."
        }
        return GuidedShootingState(
            stage = nextStage,
            stableFrames = nextStable,
            targetPitchDegrees = targetPitch,
            targetZoomRatio = targetZoom,
            targetCenterX = nextTargetX,
            targetCenterY = 0.50,
            instruction = instruction
        )
    }

    private fun targetPitch(intent: ShootingIntent): Double = when (intent) {
        ShootingIntent.FOOD -> 45.0
        ShootingIntent.PORTRAIT, ShootingIntent.LANDSCAPE, ShootingIntent.ARCHITECTURE -> 0.0
    }

    private fun preferredThird(centerX: Double): Double = if (centerX < 0.5) 0.38 else 0.62

    private fun recommendedZoom(area: Double, current: Float, min: Float, max: Float): Float? {
        if (area <= 0.001 || max <= min + 0.01f) return null
        val target = (current * sqrt(0.18 / area).toFloat()).coerceIn(min, max)
        return target.takeIf { abs(it - current) >= 0.12f }
    }

    private fun angleInstruction(intent: ShootingIntent, target: Double): String = when (intent) {
        ShootingIntent.FOOD -> "1단계 · 음식의 높이와 층을 살리는 45° 사선 각도를 맞춰보세요. 위·아래로 천천히 움직여 안내선을 맞추세요."
        ShootingIntent.PORTRAIT -> "1단계 · 인물 눈높이에 카메라를 맞추고 머리 위 여백을 확보하세요."
        ShootingIntent.LANDSCAPE -> "1단계 · 카메라를 수평에 가깝게 유지하고 전경·중경·원경이 함께 보이는 위치를 찾으세요."
        ShootingIntent.ARCHITECTURE -> "1단계 · 건물 수직선이 기울지 않도록 카메라를 수평에 가깝게 맞추세요."
    }
}
