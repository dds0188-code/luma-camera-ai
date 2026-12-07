package com.luma.camera.analysis

/** Conservative subject-lighting exposure suggestion; never applies exposure automatically. */
data class ExposureCompensationAdvice(
    val targetIndex: Int,
    val stepDelta: Int,
    val title: String,
    val reason: String
)

object ExposureCompensationAdvisor {
    fun recommend(
        lightingCondition: String,
        currentIndex: Int,
        minimumIndex: Int,
        maximumIndex: Int,
        manualExposureEnabled: Boolean = false
    ): ExposureCompensationAdvice? {
        if (manualExposureEnabled || minimumIndex >= maximumIndex) return null
        val direction = when (lightingCondition) {
            "피사체 역광" -> 1
            "피사체 하이라이트" -> -1
            // A dark object may naturally be dark; darkness alone is not enough evidence.
            else -> return null
        }
        val target = (currentIndex + direction).coerceIn(minimumIndex, maximumIndex)
        val delta = target - currentIndex
        if (delta == 0) return null
        val sign = if (delta > 0) "+" else "−"
        val magnitude = kotlin.math.abs(delta)
        return ExposureCompensationAdvice(
            targetIndex = target,
            stepDelta = delta,
            title = "노출 보정 " + sign + magnitude + "단계",
            reason = if (direction > 0)
                "배경보다 어두운 피사체의 밝기를 확보하기 위한 보수적인 제안이에요."
            else
                "피사체의 밝은 부분 디테일을 지키기 위한 보수적인 제안이에요."
        )
    }
}
