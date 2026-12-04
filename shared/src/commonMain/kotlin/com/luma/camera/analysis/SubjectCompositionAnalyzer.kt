package com.luma.camera.analysis

import kotlin.math.exp
import kotlin.math.sqrt

data class DetectedSubjectInput(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val label: String? = null,
    val confidence: Double = 0.0
)

data class SubjectCompositionResult(
    val centerX: Double,
    val centerY: Double,
    val areaRatio: Double,
    val aspectRatio: Double = 1.0,
    val label: String?,
    val guidance: String,
    val edgeClearanceRatio: Double = 0.0,
    val secondarySubjectCount: Int = 0,
    val overlapWarning: Boolean = false,
    val left: Double = 0.0,
    val top: Double = 0.0,
    val right: Double = 1.0,
    val bottom: Double = 1.0
)

/**
 * Selects and tracks the likely foreground subject from ML Kit object boxes.
 * Temporal continuity and label consistency are intentionally stronger than raw box size,
 * preventing a large background object from repeatedly stealing the guide.
 * Geometry-based advice is explainable framing guidance, not an aesthetic-quality prediction.
 */
object SubjectCompositionAnalyzer {
    /**
     * Maps a detector box from the full camera frame into the centered crop shown
     * by the selected capture aspect ratio (PreviewView uses FILL_CENTER).
     */
    fun mapToAspectCrop(
        subject: DetectedSubjectInput,
        sourceAspectRatio: Double,
        targetAspectRatio: Double
    ): DetectedSubjectInput {
        if (!sourceAspectRatio.isFinite() || sourceAspectRatio <= 0.0 ||
            !targetAspectRatio.isFinite() || targetAspectRatio <= 0.0
        ) return subject

        return if (sourceAspectRatio > targetAspectRatio) {
            val visibleWidth = (targetAspectRatio / sourceAspectRatio).coerceIn(0.01, 1.0)
            val cropLeft = (1.0 - visibleWidth) / 2.0
            subject.copy(
                left = ((subject.left - cropLeft) / visibleWidth).coerceIn(0.0, 1.0),
                right = ((subject.right - cropLeft) / visibleWidth).coerceIn(0.0, 1.0)
            )
        } else if (sourceAspectRatio < targetAspectRatio) {
            val visibleHeight = (sourceAspectRatio / targetAspectRatio).coerceIn(0.01, 1.0)
            val cropTop = (1.0 - visibleHeight) / 2.0
            subject.copy(
                top = ((subject.top - cropTop) / visibleHeight).coerceIn(0.0, 1.0),
                bottom = ((subject.bottom - cropTop) / visibleHeight).coerceIn(0.0, 1.0)
            )
        } else subject
    }

    private data class Candidate(
        val subject: DetectedSubjectInput,
        val centerX: Double,
        val centerY: Double,
        val area: Double,
        val width: Double,
        val height: Double,
        val confidence: Double
    )

    fun analyze(
        subjects: List<DetectedSubjectInput>,
        previousCenterX: Double? = null,
        previousCenterY: Double? = null,
        previousLabel: String? = null
    ): SubjectCompositionResult? {
        val valid = subjects.mapNotNull { raw ->
            val left = raw.left.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@mapNotNull null
            val top = raw.top.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@mapNotNull null
            val right = raw.right.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@mapNotNull null
            val bottom = raw.bottom.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@mapNotNull null
            val width = right - left
            val height = bottom - top
            if (width <= 0.015 || height <= 0.015) return@mapNotNull null
            val confidence = raw.confidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
            if (confidence < 0.20) return@mapNotNull null
            val subject = raw.copy(
                left = left, top = top, right = right, bottom = bottom,
                label = raw.label?.trim()?.takeIf { it.isNotEmpty() },
                confidence = confidence
            )
            Candidate(subject, (left + right) / 2.0, (top + bottom) / 2.0,
                (width * height).coerceIn(0.0, 1.0), width, height, confidence)
        }
        if (valid.isEmpty()) return null

        val px = previousCenterX?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)
        val py = previousCenterY?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)
        val priorLabel = previousLabel?.trim()?.takeIf { it.isNotEmpty() }

        val chosen = valid.maxByOrNull { candidate ->
            // Square-root area avoids allowing one large box to dominate by area alone.
            val sizeScore = sqrt(candidate.area)
            val confidenceScore = 0.55 + candidate.confidence * 0.45
            val centrality = 1.0 - (kotlin.math.hypot(candidate.centerX - 0.5, candidate.centerY - 0.5) / 0.707).coerceIn(0.0, 1.0) * 0.16
            // Very broad boxes are commonly tables, walls or other background regions.
            val backgroundPenalty = if (candidate.area > 0.68) 0.18 else if (candidate.area > 0.48) 0.55 else 1.0
            val distance = if (px == null || py == null) 0.0
                else kotlin.math.hypot(candidate.centerX - px, candidate.centerY - py)
            val continuity = if (px == null || py == null) 1.0
                else 0.28 + 0.72 * exp(-distance * 6.0)
            val labelAffinity = when {
                priorLabel == null || candidate.subject.label == null -> 1.0
                candidate.subject.label.equals(priorLabel, ignoreCase = true) -> 1.32
                else -> 0.72
            }
            val score = sizeScore * confidenceScore * centrality * backgroundPenalty * continuity * labelAffinity
            score
        } ?: return null

        val area = chosen.area
        val edgeClearance = minOf(
            chosen.centerX - chosen.width / 2.0,
            1.0 - chosen.centerX - chosen.width / 2.0,
            chosen.centerY - chosen.height / 2.0,
            1.0 - chosen.centerY - chosen.height / 2.0
        ).coerceAtLeast(0.0)

        val secondary = valid.filter { it !== chosen && it.area in 0.006..0.55 }
        val overlapWarning = secondary.any { intersectionOverUnion(chosen, it) >= 0.16 }
        val position = when {
            edgeClearance < 0.035 -> "피사체가 프레임 가장자리에 너무 가까워요 · 잘림을 막을 여백을 확보하세요."
            chosen.centerX in 0.42..0.58 -> "피사체가 중앙에 있어요 · 좌우 삼분할 구도와 비교해 보세요."
            else -> "피사체가 삼분할 영역에 가까워요 · 시선이나 진행 방향 쪽 여백을 남겨보세요."
        }
        val scale = when {
            area < 0.025 -> "피사체가 작게 잡혀요 · 안전한 위치에서 조금 가까이 이동해 보세요."
            area > 0.55 -> "피사체가 프레임을 많이 차지해요 · 가장자리 잘림을 확인하세요."
            else -> "피사체 크기는 무난해요 · 주변 배경과 가장자리 여백을 확인하세요."
        }
        val vertical = when {
            chosen.centerY < 0.18 -> "위쪽 여백이 부족할 수 있어요."
            chosen.centerY > 0.82 -> "아래쪽 여백이 부족할 수 있어요."
            else -> null
        }
        val relationships = buildList {
            if (overlapWarning) add("주요 피사체와 주변 대상의 영역이 겹쳐요 · 카메라 위치를 조금 옮겨 분리해 보세요.")
            else if (secondary.isNotEmpty()) add("주변 대상 ${secondary.size}개가 함께 보여요 · 주 피사체와 보조 요소의 간격을 확인하세요.")
        }

        return SubjectCompositionResult(
            centerX = chosen.centerX,
            centerY = chosen.centerY,
            areaRatio = area,
            aspectRatio = (chosen.width / chosen.height).coerceIn(0.2, 5.0),
            label = chosen.subject.label,
            guidance = listOfNotNull(position, scale, vertical).plus(relationships).joinToString(" "),
            edgeClearanceRatio = edgeClearance,
            secondarySubjectCount = secondary.size,
            overlapWarning = overlapWarning,
            left = chosen.subject.left,
            top = chosen.subject.top,
            right = chosen.subject.right,
            bottom = chosen.subject.bottom
        )
    }

    private fun intersectionOverUnion(a: Candidate, b: Candidate): Double {
        val left = maxOf(a.subject.left, b.subject.left)
        val top = maxOf(a.subject.top, b.subject.top)
        val right = minOf(a.subject.right, b.subject.right)
        val bottom = minOf(a.subject.bottom, b.subject.bottom)
        val intersection = (right - left).coerceAtLeast(0.0) * (bottom - top).coerceAtLeast(0.0)
        val union = a.area + b.area - intersection
        return if (union <= 0.0) 0.0 else intersection / union
    }
}
