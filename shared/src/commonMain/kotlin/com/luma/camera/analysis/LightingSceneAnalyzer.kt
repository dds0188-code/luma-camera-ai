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

data class SubjectLightingResult(
    val subjectLuminance: Int,
    val surroundingLuminance: Int,
    val subjectShadowPercent: Int,
    val subjectHighlightPercent: Int,
    val leftRightDifference: Int,
    val condition: String,
    val guidance: String
)

/**
 * Estimates preview lighting from an 8-bit Y/luma grid.
 * These are practical preview heuristics, not a calibrated light meter or HDR sensor.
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
                guidance = "좌우 밝기 차이가 커요 · 입체감 있는 촬영에는 유리해요. 피사체의 어두운 면만 확인하세요."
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

    /**
     * Measures the selected detected subject against its immediate surroundings.
     * The luma grid is rotated into ML Kit's upright coordinate space and optionally
     * mirrored to match the normalized subject box used by the front-camera pipeline.
     */
    fun analyzeSubject(
        samples: List<Int>,
        width: Int,
        height: Int,
        subject: DetectedSubjectInput,
        rotationDegrees: Int = 0,
        mirrorHorizontally: Boolean = false
    ): SubjectLightingResult {
        require(width > 0 && height > 0) { "밝기 분석 크기는 1 이상이어야 합니다." }
        require(samples.size == width * height) { "밝기 샘플 수가 분석 크기와 일치하지 않습니다." }
        require(samples.all { it in 0..255 }) { "밝기 샘플은 0~255 범위여야 합니다." }
        require(rotationDegrees in setOf(0, 90, 180, 270)) { "회전 값은 0, 90, 180, 270만 지원합니다." }

        val left = subject.left.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val top = subject.top.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val right = subject.right.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val bottom = subject.bottom.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        require(right > left && bottom > top) { "피사체 영역이 올바르지 않습니다." }

        val orientedWidth = if (rotationDegrees == 90 || rotationDegrees == 270) height else width
        val orientedHeight = if (rotationDegrees == 90 || rotationDegrees == 270) width else height
        val oriented = IntArray(orientedWidth * orientedHeight)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val (rotatedX, rotatedY) = when (rotationDegrees) {
                    90 -> height - 1 - y to x
                    180 -> width - 1 - x to height - 1 - y
                    270 -> y to width - 1 - x
                    else -> x to y
                }
                val outputX = if (mirrorHorizontally) orientedWidth - 1 - rotatedX else rotatedX
                oriented[rotatedY * orientedWidth + outputX] = samples[y * width + x]
            }
        }

        val subjectValues = mutableListOf<Int>()
        val surroundingValues = mutableListOf<Int>()
        val leftValues = mutableListOf<Int>()
        val rightValues = mutableListOf<Int>()
        var shadows = 0
        var highlights = 0
        val marginX = ((right - left) * 0.18).coerceAtLeast(0.06)
        val marginY = ((bottom - top) * 0.18).coerceAtLeast(0.06)
        val expandedLeft = (left - marginX).coerceAtLeast(0.0)
        val expandedTop = (top - marginY).coerceAtLeast(0.0)
        val expandedRight = (right + marginX).coerceAtMost(1.0)
        val expandedBottom = (bottom + marginY).coerceAtMost(1.0)

        for (y in 0 until orientedHeight) {
            for (x in 0 until orientedWidth) {
                val nx = (x + 0.5) / orientedWidth
                val ny = (y + 0.5) / orientedHeight
                val value = oriented[y * orientedWidth + x]
                val inside = nx in left..right && ny in top..bottom
                if (inside) {
                    subjectValues += value
                    if (nx < (left + right) / 2.0) leftValues += value else rightValues += value
                    if (value <= 35) shadows++
                    if (value >= 235) highlights++
                } else if (nx in expandedLeft..expandedRight && ny in expandedTop..expandedBottom) {
                    surroundingValues += value
                }
            }
        }

        require(subjectValues.isNotEmpty()) { "피사체 영역에 밝기 샘플이 없습니다." }
        val subjectAverage = subjectValues.average().toInt()
        val surroundingAverage = (surroundingValues.ifEmpty { oriented.toList() }).average().toInt()
        val shadowPercent = (shadows * 100.0 / subjectValues.size).toInt()
        val highlightPercent = (highlights * 100.0 / subjectValues.size).toInt()
        val leftRight = if (leftValues.isNotEmpty() && rightValues.isNotEmpty()) {
            abs(leftValues.average().toInt() - rightValues.average().toInt())
        } else 0
        val backlightDifference = surroundingAverage - subjectAverage

        val condition: String
        val guidance: String
        when {
            backlightDifference >= 32 && surroundingAverage >= 95 && subjectAverage < 125 -> {
                condition = "피사체 역광"
                guidance = "배경보다 촬영 대상이 어두워요 · 대상에 초점을 맞춰 노출을 올리거나 빛이 대상 앞·옆으로 오도록 위치를 바꿔보세요."
            }
            highlightPercent >= 22 -> {
                condition = "피사체 하이라이트"
                guidance = "촬영 대상의 밝은 부분이 날아갈 수 있어요 · 대상에 노출을 맞추고 노출을 조금 낮춰 디테일을 살려보세요."
            }
            subjectAverage < 48 || shadowPercent >= 38 -> {
                condition = "피사체 어두움"
                guidance = "촬영 대상에 빛이 부족해요 · 밝은 쪽으로 이동하거나 반사광을 더하고, 움직임이 적다면 셔터 속도를 늦춰보세요."
            }
            leftRight >= 38 && subjectAverage >= 55 -> {
                condition = "피사체 측면광"
                guidance = "대상 좌우의 밝기 차이가 커요 · 입체감은 살리되 어두운 면의 디테일이 남는지 확인하세요."
            }
            else -> {
                condition = "피사체 조명 양호"
                guidance = "촬영 대상의 밝기가 주변과 크게 어긋나지 않아요 · 배경 정리와 구도에 집중하세요."
            }
        }

        return SubjectLightingResult(
            subjectLuminance = subjectAverage,
            surroundingLuminance = surroundingAverage,
            subjectShadowPercent = shadowPercent,
            subjectHighlightPercent = highlightPercent,
            leftRightDifference = leftRight,
            condition = condition,
            guidance = guidance
        )
    }
}
