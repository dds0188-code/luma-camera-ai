package com.luma.camera.analysis

import kotlin.math.abs

data class LightingSceneResult(
    val averageLuminance: Int,
    val centerLuminance: Int,
    val edgeLuminance: Int,
    val leftRightDifference: Int,
    val shadowPercent: Int,
    val highlightPercent: Int,
    val condition: String,
    val guidance: String
)

/**
 * Estimates preview lighting from a row-major 8-bit Y/luma grid.
 * This is a practical preview heuristic, not a calibrated light meter or HDR sensor.
 */
object LightingSceneAnalyzer {
    fun analyze(samples: List<Int>, width: Int, height: Int): LightingSceneResult {
        require(width > 0 && height > 0) { "밝기 분석 크기는 1 이상이어야 합니다." }
        require(samples.size == width * height) { "밝기 샘플 수가 분석 크기와 일치하지 않습니다." }
        require(samples.all { it in 0..255 }) { "밝기 샘플은 0~255 범위여야 합니다." }

        val average = samples.average().toInt()
        val centerValues = mutableListOf<Int>()
        val edgeValues = mutableListOf<Int>()
        val leftValues = mutableListOf<Int>()
        val rightValues = mutableListOf<Int>()
        var shadows = 0
        var highlights = 0

        samples.forEachIndexed { index, value ->
            val x = index % width
            val y = index / width
            val inCenter = x in (width * 0.30).toInt()..(width * 0.70).toInt() &&
                y in (height * 0.30).toInt()..(height * 0.70).toInt()
            val isEdge = x < width * 0.18 || x >= width * 0.82 ||
                y < height * 0.12 || y >= height * 0.88
            if (inCenter) centerValues += value
            if (isEdge) edgeValues += value
            if (x < width / 2) leftValues += value else rightValues += value
            if (value <= 28) shadows++
            if (value >= 235) highlights++
        }

        val center = centerValues.average().takeIf { it.isFinite() }?.toInt() ?: average
        val edge = edgeValues.average().takeIf { it.isFinite() }?.toInt() ?: average
        val leftRight = abs(leftValues.average().toInt() - rightValues.average().toInt())
        val shadowPercent = (shadows * 100.0 / samples.size).toInt()
        val highlightPercent = (highlights * 100.0 / samples.size).toInt()
        val backlightDelta = edge - center

        val condition: String
        val guidance: String
        when {
            average < 48 -> {
                condition = "저조도"
                guidance = "빛이 부족해요 · 피사체를 밝은 쪽으로 옮기거나 카메라를 고정하고 노출을 조금 높여보세요."
            }
            highlightPercent >= 14 && shadowPercent >= 14 -> {
                condition = "명암 차 큼"
                guidance = "밝고 어두운 영역의 차이가 커요 · 하이라이트가 날아가지 않게 노출을 낮추고 그림자 디테일을 확인하세요."
            }
            backlightDelta >= 28 && edge >= 105 -> {
                condition = "역광 의심"
                guidance = "배경 쪽이 피사체보다 밝아요 · 피사체에 노출을 맞추거나 빛을 옆으로 받도록 촬영 위치를 바꿔보세요."
            }
            highlightPercent >= 12 -> {
                condition = "강한 하이라이트"
                guidance = "밝은 영역의 디테일 손실 가능성이 있어요 · 노출을 소폭 낮추고 밝은 부분을 확인하세요."
            }
            shadowPercent >= 22 -> {
                condition = "깊은 그림자"
                guidance = "어두운 영역이 넓어요 · 그림자 쪽으로 반사광을 더하거나 노출을 조금 올려보세요."
            }
            leftRight >= 32 && average >= 65 -> {
                condition = "측면광"
                guidance = "좌우 밝기 차이가 커요 · 입체감 있는 촬영에는 유리해요. 얼굴이나 음식의 어두운 면만 확인하세요."
            }
            else -> {
                condition = "부드러운 조명"
                guidance = "조명이 비교적 고르게 분포해요 · 피사체의 방향과 배경 정리에 집중하세요."
            }
        }

        return LightingSceneResult(
            averageLuminance = average,
            centerLuminance = center,
            edgeLuminance = edge,
            leftRightDifference = leftRight,
            shadowPercent = shadowPercent,
            highlightPercent = highlightPercent,
            condition = condition,
            guidance = guidance
        )
    }
}
