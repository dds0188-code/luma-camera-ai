package com.luma.camera.analysis

/**
 * Selects the strongest frame from a burst using on-device quality estimates.
 * Scores are heuristic; ties prefer detail, then exposure.
 */
data class BurstPhotoScore(
    val shotNumber: Int,
    val quality: PhotoQualityResult
)

data class BurstPhotoSelection(
    val bestShotNumber: Int,
    val bestQuality: PhotoQualityResult,
    val rankedShots: List<BurstPhotoScore>
)

object PhotoBurstSelector {
    fun select(shots: List<BurstPhotoScore>): BurstPhotoSelection? {
        val valid = shots.filter { it.shotNumber > 0 }
        if (valid.isEmpty()) return null

        val ranked = valid.sortedWith(
            compareByDescending<BurstPhotoScore> { it.quality.score }
                .thenByDescending { it.quality.sharpnessScore }
                .thenByDescending { it.quality.detailScore }
                .thenByDescending { it.quality.exposureScore }
                .thenBy { it.shotNumber }
        )
        val best = ranked.first()
        return BurstPhotoSelection(
            bestShotNumber = best.shotNumber,
            bestQuality = best.quality,
            rankedShots = ranked
        )
    }
}
