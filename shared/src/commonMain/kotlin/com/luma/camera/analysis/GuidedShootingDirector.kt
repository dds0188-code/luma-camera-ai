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
    val subjectDetected: Boolean,
    val subjectAspectRatio: Double = 1.0,
    val horizonTiltDegrees: Double = 0.0,
    val visibleSubjectCount: Int = 1,
    val detectionConfidence: Double = 1.0
)

data class GuidedShootingState(
    val stage: GuidedStage = GuidedStage.ANGLE,
    val stableFrames: Int = 0,
    val targetPitchDegrees: Double = 0.0,
    val targetZoomRatio: Float? = null,
    val targetCenterX: Double = 0.62,
    val targetCenterY: Double = 0.50,
    val instruction: String = "촬영 장면을 분석하고 있습니다.",
    val targetDerivedFromSubject: Boolean = false,
    val angleTargetDerivedFromSubject: Boolean = false
)

/**
 * Deterministic staged guidance. The caller advances this only on fresh detector frames,
 * so UI recompositions and high-rate sensor updates cannot fake stable-frame confirmation.
 */
object GuidedShootingDirector {
    private const val REQUIRED_STABLE_FRAMES = 3

    fun start(input: GuidedShootingInput): GuidedShootingState {
        val reliableSubject = input.subjectDetected &&
            input.detectionConfidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)?.let { it >= 0.45 } == true
        val pitch = if (input.intent == ShootingIntent.FOOD && !reliableSubject) 45.0 else recommendedPitch(input)
        val subjectBased = reliableSubject
        return GuidedShootingState(
            stage = GuidedStage.ANGLE,
            targetPitchDegrees = pitch,
            targetCenterX = compositionTarget(input, reliableSubject).first,
            targetCenterY = compositionTarget(input, reliableSubject).second,
            instruction = angleInstruction(input.intent, pitch, reliableSubject),
            targetDerivedFromSubject = false,
            angleTargetDerivedFromSubject = subjectBased
        )
    }

    fun advance(previous: GuidedShootingState, input: GuidedShootingInput): GuidedShootingState {
        val pitchSensorValid = input.cameraPitchDegrees.isFinite()
        val safePitch = input.cameraPitchDegrees.takeIf { it.isFinite() } ?: 0.0
        val safeZoom = input.currentZoomRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
        val minZoom = input.minZoomRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
        val maxZoom = input.maxZoomRatio.takeIf { it.isFinite() && it >= minZoom } ?: minZoom
        val area = input.detectedObjectAreaRatio.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val confidence = input.detectionConfidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val reliableSubject = input.subjectDetected && confidence >= 0.45
        val centerX = safeUnit(input.subjectCenterX, 0.5)
        val centerY = safeUnit(input.subjectCenterY, 0.5)
        val targetPitch = if (
            previous.stage == GuidedStage.ANGLE &&
            input.intent == ShootingIntent.FOOD &&
            !previous.angleTargetDerivedFromSubject &&
            reliableSubject
        ) recommendedPitch(input) else previous.targetPitchDegrees
        val targetZoomExisting = previous.targetZoomRatio
        val pitchTolerance = when (input.intent) {
            ShootingIntent.FOOD -> 7.0
            ShootingIntent.PORTRAIT -> 4.0
            ShootingIntent.LANDSCAPE, ShootingIntent.ARCHITECTURE -> 3.0
        }
        // Never derive a precise placement target from a weak or missing detection.
        // Use a calm scene-specific fallback until the subject is trustworthy.
        val initialCompositionTarget = compositionTarget(input, reliableSubject)
        // A scene-level fallback is provisional. Lock the first trustworthy subject-derived
        // target once it appears, then keep it fixed for the entire composition stage.
        val acquireCompositionTarget = previous.stage == GuidedStage.COMPOSITION &&
            !previous.targetDerivedFromSubject && reliableSubject
        val targetY = when {
            acquireCompositionTarget -> initialCompositionTarget.second
            previous.stage == GuidedStage.COMPOSITION -> previous.targetCenterY
            else -> initialCompositionTarget.second
        }
        val targetX = when {
            acquireCompositionTarget -> initialCompositionTarget.first
            previous.stage == GuidedStage.COMPOSITION -> previous.targetCenterX
            else -> initialCompositionTarget.first
        }

        if (previous.stage == GuidedStage.READY) {
            return previous.copy(instruction = "4단계 · 촬영 준비 완료 · 초점, 노출, 수평과 배경 가장자리를 확인하세요.")
        }

        val levelScene = input.intent == ShootingIntent.LANDSCAPE || input.intent == ShootingIntent.ARCHITECTURE
        val horizonAvailable = input.horizonTiltDegrees.isFinite()
        val roll = abs(input.horizonTiltDegrees.takeIf { it.isFinite() } ?: Double.POSITIVE_INFINITY)
        val satisfied = when (previous.stage) {
            GuidedStage.ANGLE -> pitchSensorValid && abs(safePitch - targetPitch) <= pitchTolerance &&
                (!levelScene || (horizonAvailable && roll <= 2.0)) &&
                (input.intent != ShootingIntent.FOOD && input.intent != ShootingIntent.PORTRAIT || reliableSubject)
            GuidedStage.ZOOM -> targetZoomExisting == null || (reliableSubject && abs(safeZoom - targetZoomExisting) <= 0.10f)
            GuidedStage.COMPOSITION -> reliableSubject &&
                abs(centerX - targetX) <= 0.075 &&
                abs(centerY - targetY) <= 0.11
            GuidedStage.READY -> true
        }
        val stable = if (satisfied) previous.stableFrames + 1 else 0
        val canAdvance = stable >= REQUIRED_STABLE_FRAMES
        val nextStage = if (!canAdvance) previous.stage else when (previous.stage) {
            GuidedStage.ANGLE -> GuidedStage.ZOOM
            GuidedStage.ZOOM -> GuidedStage.COMPOSITION
            GuidedStage.COMPOSITION -> GuidedStage.READY
            GuidedStage.READY -> GuidedStage.READY
        }

        // Do not calculate/freeze zoom until the angle step is actually completed.
        // Weak detections may use scene-level composition guidance, but must not drive optical zoom.
        val newlyRecommendedZoom = if (previous.stage == GuidedStage.ANGLE && canAdvance && reliableSubject) {
            recommendedZoom(input.intent, area, safeZoom, minZoom, maxZoom)
        } else null
        val targetZoom = targetZoomExisting ?: newlyRecommendedZoom
        val resolvedStage = if (previous.stage == GuidedStage.ANGLE && canAdvance && targetZoom == null) {
            GuidedStage.COMPOSITION
        } else nextStage
        val resolvedStable = if (resolvedStage != previous.stage) 0 else stable
        val compositionTargetDerived = when {
            previous.stage == GuidedStage.COMPOSITION -> previous.targetDerivedFromSubject || reliableSubject
            resolvedStage == GuidedStage.COMPOSITION -> reliableSubject
            else -> false
        }
        val compositionX = if (resolvedStage == GuidedStage.COMPOSITION && previous.stage != GuidedStage.COMPOSITION) {
            compositionTarget(input, reliableSubject).first
        } else targetX
        val compositionY = if (resolvedStage == GuidedStage.COMPOSITION && previous.stage != GuidedStage.COMPOSITION) {
            compositionTarget(input, reliableSubject).second
        } else targetY

        val instruction = when (resolvedStage) {
            GuidedStage.ANGLE -> angleInstruction(input.intent, targetPitch, reliableSubject)
            GuidedStage.ZOOM -> "2단계 · 각도 확인 완료 · 배율을 " + "%.1f".format(targetZoom ?: safeZoom) + "×에 맞춰보세요."
            GuidedStage.COMPOSITION -> if (!reliableSubject) {
                "3단계 · 주요 피사체를 화면에 담아주세요. 안정적으로 인식되면 배치 위치를 안내합니다."
            } else {
                val side = if (compositionX < 0.5) "왼쪽" else "오른쪽"
                val vertical = if (compositionY < 0.5) "위쪽" else "아래쪽"
                when (input.intent) {
                    ShootingIntent.PORTRAIT -> "3단계 · 인물의 눈 위치를 상단 기준선에 맞추고 머리 위 여백을 정리하세요."
                    ShootingIntent.FOOD -> if (input.visibleSubjectCount >= 2) {
                        "3단계 · 음식과 소품 묶음을 중앙에 안정적으로 배치하고 접시 가장자리 여백을 확인하세요."
                    } else {
                        "3단계 · 주 피사체를 " + side + " 삼분할 지점에 두고 음식이 향하는 쪽 여백을 남겨보세요."
                    }
                    ShootingIntent.LANDSCAPE -> "3단계 · 주 피사체를 " + side + " 삼분할 지점, " + vertical + " 교차점에 두고 전경과 하늘의 비율을 정리하세요."
                    ShootingIntent.ARCHITECTURE -> "3단계 · 건물의 중심축을 화면 중앙에 맞추고 수직선과 좌우 대칭을 확인하세요."
                }
            }
            GuidedStage.READY -> "4단계 · 촬영 준비 완료 · 초점, 노출, 수평과 배경 가장자리를 확인하세요."
        }
        return GuidedShootingState(
            stage = resolvedStage,
            stableFrames = resolvedStable,
            targetPitchDegrees = targetPitch,
            targetZoomRatio = targetZoom,
            targetCenterX = compositionX,
            targetCenterY = compositionY,
            instruction = instruction,
            targetDerivedFromSubject = compositionTargetDerived,
            angleTargetDerivedFromSubject = if (resolvedStage == GuidedStage.ANGLE) {
                previous.angleTargetDerivedFromSubject || reliableSubject
            } else false
        )
    }

    private fun recommendedPitch(input: GuidedShootingInput): Double {
        val area = input.detectedObjectAreaRatio.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val aspect = input.subjectAspectRatio.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        return when (input.intent) {
            ShootingIntent.FOOD -> when {
                input.visibleSubjectCount >= 3 -> 55.0
                aspect <= 0.78 -> 30.0
                area >= 0.32 -> 35.0
                area < 0.001 -> 45.0
                area < 0.055 -> 55.0
                aspect >= 1.35 && area >= 0.10 -> 55.0
                else -> 45.0
            }
            ShootingIntent.PORTRAIT, ShootingIntent.LANDSCAPE, ShootingIntent.ARCHITECTURE -> 0.0
        }
    }

    private fun recommendedZoom(intent: ShootingIntent, area: Double, current: Float, min: Float, max: Float): Float? {
        if (area < 0.012 || max <= min + 0.01f) return null
        val desiredArea = when (intent) {
            ShootingIntent.PORTRAIT -> 0.16
            ShootingIntent.FOOD -> 0.20
            ShootingIntent.ARCHITECTURE -> 0.18
            ShootingIntent.LANDSCAPE -> 0.12
        }
        val rawTarget = current * sqrt(desiredArea / area).toFloat()
        // Limit one recommendation to a manageable step instead of jumping to a hardware extreme.
        val steppedTarget = rawTarget.coerceIn(current * 0.5f, current * 2.0f)
        val target = steppedTarget.coerceIn(min, max)
        return target.takeIf { abs(it - current) >= 0.12f }
    }

    private fun compositionTarget(
        input: GuidedShootingInput,
        reliableSubject: Boolean
    ): Pair<Double, Double> {
        if (reliableSubject) return preferredCompositionTarget(input)
        return when (input.intent) {
            ShootingIntent.PORTRAIT -> 0.50 to 0.42
            ShootingIntent.FOOD -> 0.50 to 0.54
            ShootingIntent.LANDSCAPE, ShootingIntent.ARCHITECTURE -> 0.50 to 0.50
        }
    }

    private fun preferredCompositionTarget(input: GuidedShootingInput): Pair<Double, Double> {
        val centerX = safeUnit(input.subjectCenterX, 0.5)
        val centerY = safeUnit(input.subjectCenterY, 0.5)
        return when (input.intent) {
            ShootingIntent.PORTRAIT -> preferredThird(centerX) to 0.42
            ShootingIntent.FOOD -> if (input.visibleSubjectCount >= 2) {
                0.50 to 0.54
            } else {
                preferredThird(centerX) to 0.54
            }
            ShootingIntent.LANDSCAPE -> preferredThird(centerX) to if (centerY < 0.5) 0.62 else 0.38
            ShootingIntent.ARCHITECTURE -> 0.50 to 0.50
        }
    }

    private fun preferredThird(centerX: Double): Double = if (centerX < 0.5) 0.38 else 0.62

    private fun preferredVertical(intent: ShootingIntent): Double = when (intent) {
        ShootingIntent.PORTRAIT -> 0.42
        ShootingIntent.FOOD -> 0.54
        ShootingIntent.LANDSCAPE, ShootingIntent.ARCHITECTURE -> 0.50
    }

    private fun safeUnit(value: Double, fallback: Double): Double =
        value.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: fallback

    private fun angleInstruction(intent: ShootingIntent, target: Double, subjectDetected: Boolean = true): String = when (intent) {
        ShootingIntent.FOOD -> if (!subjectDetected) {
            "1단계 · 음식 피사체를 화면에 담아주세요. 형태와 배치를 분석한 뒤 적합한 촬영 높이와 각도를 안내합니다."
        } else {
            "1단계 · 장면 형태에 맞춘 " + target.toInt() + "° 촬영 각도를 맞춰보세요. 높이를 천천히 조절해 안내선을 맞추세요."
        }
        ShootingIntent.PORTRAIT -> "1단계 · 인물 눈높이에 카메라를 맞추고 머리 위 여백을 확보하세요."
        ShootingIntent.LANDSCAPE -> "1단계 · 카메라를 수평에 가깝게 유지하고 전경·중경·원경이 함께 보이는 위치를 찾으세요."
        ShootingIntent.ARCHITECTURE -> "1단계 · 건물 수직선이 기울지 않도록 카메라를 수평에 가깝게 맞추세요."
    }
}
