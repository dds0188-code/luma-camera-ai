package com.luma.camera.analysis

/** Pre-shot guidance from detector, framing and preview-light cues; not a sharpness guarantee. */
data class CaptureReadinessInput(
    val subjectDetected: Boolean,
    val detectionConfidence: Double,
    val compositionScore: Int,
    val edgeClearanceRatio: Double,
    val horizonTiltDegrees: Double,
    val stableFrames: Int,
    val levelScene: Boolean,
    val lightingCondition: String? = null,
    val cameraStable: Boolean? = null
)

data class CaptureReadiness(
    val ready: Boolean,
    val title: String,
    val issues: List<String>
)

object CaptureReadinessAdvisor {
    fun evaluate(input: CaptureReadinessInput): CaptureReadiness {
        val issues = mutableListOf<String>()
        if (!input.subjectDetected) {
            issues += "주 피사체를 화면에 담아주세요."
        } else {
            if (!input.detectionConfidence.isFinite() || input.detectionConfidence !in 0.0..1.0 || input.detectionConfidence < 0.45) {
                issues += "피사체 인식이 불안정해요 · 카메라를 고정하고 대상을 다시 잡아주세요."
            }
            if (input.stableFrames < 2 || input.stableFrames > 120) issues += "피사체 위치가 아직 안정되지 않았어요."
            if (input.compositionScore !in 0..100 || input.compositionScore < 55) issues += "구도를 조금 더 다듬어 보세요."
            if (!input.edgeClearanceRatio.isFinite() || input.edgeClearanceRatio !in 0.0..1.0 || input.edgeClearanceRatio < 0.035) {
                issues += "피사체 가장자리 여백을 확보하세요."
            }
        }
        if (input.levelScene) {
            if (!input.horizonTiltDegrees.isFinite()) {
                issues += "수평 상태를 확인할 수 없어요 · 카메라를 안정적으로 잡아주세요."
            } else if (kotlin.math.abs(input.horizonTiltDegrees) > 3.0) {
                issues += "수평을 맞춰주세요."
            }
        }
        if (input.cameraStable == false) issues += "카메라 흔들림이 감지돼요 · 잠시 고정한 뒤 촬영하세요."
        when (input.lightingCondition) {
            "피사체 하이라이트" -> issues += "밝은 부분의 디테일 손실을 확인하세요."
            "피사체 역광" -> issues += "피사체가 배경보다 어두워요 · 노출을 확인하세요."
        }
        val ready = input.subjectDetected && issues.isEmpty()
        return CaptureReadiness(
            ready = ready,
            title = if (ready) "촬영 준비 완료" else "촬영 전 확인",
            issues = issues.distinct()
        )
    }
}
