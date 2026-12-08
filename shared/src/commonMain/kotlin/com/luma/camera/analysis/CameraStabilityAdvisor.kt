package com.luma.camera.analysis

import kotlin.math.sqrt

/**
 * Estimates hand-held camera stability from Android motion-sensor magnitudes.
 * These thresholds are conservative guidance, not a blur measurement.
 */
data class CameraMotionSample(
    val angularVelocityRmsRadPerSec: Double,
    val linearAccelerationRmsMps2: Double,
    val sampleCount: Int
)

data class CameraStability(
    val stable: Boolean,
    val level: String,
    val recommendation: String
)

object CameraStabilityAdvisor {
    fun evaluate(sample: CameraMotionSample): CameraStability {
        if (sample.sampleCount < 4 ||
            !sample.angularVelocityRmsRadPerSec.isFinite() ||
            !sample.linearAccelerationRmsMps2.isFinite()
        ) {
            return CameraStability(false, "측정 중", "잠깐 카메라를 고정해 주세요.")
        }
        val angular = sample.angularVelocityRmsRadPerSec.coerceAtLeast(0.0)
        val acceleration = sample.linearAccelerationRmsMps2.coerceAtLeast(0.0)
        return when {
            angular <= 0.10 && acceleration <= 0.28 ->
                CameraStability(true, "안정", "카메라가 안정적이에요 · 촬영하기 좋은 순간입니다.")
            angular <= 0.22 && acceleration <= 0.65 ->
                CameraStability(false, "미세 흔들림", "호흡을 멈추고 양손으로 카메라를 고정해 보세요.")
            else ->
                CameraStability(false, "흔들림 감지", "흔들림이 커요 · 잠시 멈춘 뒤 촬영하세요.")
        }
    }

    /** RMS helper for bounded sensor windows; ignores invalid samples. */
    fun rms(values: List<Double>): Double? {
        val valid = values.filter { it.isFinite() }
        if (valid.isEmpty()) return null
        return sqrt(valid.sumOf { it * it } / valid.size)
    }
}
