package com.luma.camera.analysis

data class NightShootingInput(
    val lowLight: Boolean,
    val subjectMotionSpeedPerSecond: Double? = null,
    val cameraStable: Boolean? = null,
    val manualExposureEnabled: Boolean = false
)

data class NightShootingAdvice(
    val title: String,
    val guidance: String,
    val suggestedMinimumShutterDenominator: Int? = null
)

/**
 * Conservative night/indoor guidance. It does not change camera exposure automatically.
 * Subject speed is measured in normalized preview-frame widths per second.
 */
object NightShootingAdvisor {
    fun evaluate(input: NightShootingInput): NightShootingAdvice? {
        if (!input.lowLight) return null
        val speed = input.subjectMotionSpeedPerSecond
            ?.takeIf { it.isFinite() && it >= 0.0 }

        return when {
            speed != null && speed >= 0.35 -> NightShootingAdvice(
                title = "저조도 · 움직이는 피사체",
                guidance = if (input.manualExposureEnabled) {
                    "어두운 환경에서 대상이 움직이고 있어요 · 수동 셔터를 1/250초 이상으로 유지하고 ISO나 보조 조명으로 밝기를 확보하세요."
                } else {
                    "어두운 환경에서 대상이 움직이고 있어요 · 1/250초 이상으로 움직임을 먼저 멈추고 ISO 또는 보조 조명으로 밝기를 확보하세요."
                },
                suggestedMinimumShutterDenominator = 250
            )
            speed != null && speed >= 0.12 -> NightShootingAdvice(
                title = "저조도 · 미세한 움직임",
                guidance = "피사체가 조금 움직여요 · 1/125초 이상을 우선 고려하고, 어두우면 ISO나 조명을 보완하세요.",
                suggestedMinimumShutterDenominator = 125
            )
            input.cameraStable == false -> NightShootingAdvice(
                title = "저조도 · 카메라 흔들림",
                guidance = "카메라 움직임이 감지돼요 · 양손으로 고정하거나 지지대에 기대고, 셔터를 지나치게 느리게 설정하지 마세요."
            )
            input.cameraStable == true -> NightShootingAdvice(
                title = "저조도 · 정물/야경",
                guidance = "카메라가 안정적이고 피사체 움직임이 적어요 · 삼각대를 사용하면 느린 셔터로 낮은 ISO와 깨끗한 결과를 노릴 수 있어요. 움직이는 대상에는 장노출을 피하세요."
            )
            else -> NightShootingAdvice(
                title = "저조도 촬영",
                guidance = "빛이 부족해요 · 카메라를 고정하고 밝은 조명이나 반사광을 활용하세요. 움직이는 피사체에는 느린 셔터를 사용하지 마세요."
            )
        }
    }
}
