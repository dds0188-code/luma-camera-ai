package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhotoBurstSelectorTest {
    private fun quality(score: Int, detail: Int, exposure: Int, sharpness: Int = 50) =
        PhotoQualityResult(
            score = score,
            exposureScore = exposure,
            contrastScore = score,
            detailScore = detail,
            sharpnessScore = sharpness,
            darkClippedRatio = 0.0,
            brightClippedRatio = 0.0,
            suggestions = emptyList()
        )

    @Test
    fun selectsHighestOverallQuality() {
        val selected = PhotoBurstSelector.select(
            listOf(
                BurstPhotoScore(1, quality(72, 80, 70)),
                BurstPhotoScore(2, quality(88, 75, 92)),
                BurstPhotoScore(3, quality(81, 95, 75))
            )
        )
        assertEquals(2, selected?.bestShotNumber)
        assertEquals(88, selected?.bestQuality?.score)
    }

    @Test
    fun sharpnessBreaksOverallScoreTiesBeforeDetail() {
        val selected = PhotoBurstSelector.select(
            listOf(
                BurstPhotoScore(1, quality(80, 90, 80, sharpness = 35)),
                BurstPhotoScore(2, quality(80, 40, 80, sharpness = 82))
            )
        )
        assertEquals(2, selected?.bestShotNumber)
    }

    @Test
    fun detailBreaksTiesWhenSharpnessIsEqual() {
        val selected = PhotoBurstSelector.select(
            listOf(
                BurstPhotoScore(1, quality(80, 55, 90, sharpness = 70)),
                BurstPhotoScore(2, quality(80, 82, 75, sharpness = 70))
            )
        )
        assertEquals(2, selected?.bestShotNumber)
    }

    @Test
    fun exposureBreaksDetailAndSharpnessTies() {
        val selected = PhotoBurstSelector.select(
            listOf(
                BurstPhotoScore(1, quality(80, 70, 60, sharpness = 70)),
                BurstPhotoScore(2, quality(80, 70, 90, sharpness = 70))
            )
        )
        assertEquals(2, selected?.bestShotNumber)
    }

    @Test
    fun ignoresInvalidShotNumbersAndReturnsNullWhenEmpty() {
        assertNull(PhotoBurstSelector.select(emptyList()))
        assertNull(PhotoBurstSelector.select(listOf(BurstPhotoScore(0, quality(99, 99, 99)))))
    }

    @Test
    fun stableTiePrefersEarlierShot() {
        val selected = PhotoBurstSelector.select(
            listOf(
                BurstPhotoScore(3, quality(80, 70, 80, sharpness = 70)),
                BurstPhotoScore(1, quality(80, 70, 80, sharpness = 70))
            )
        )
        assertEquals(1, selected?.bestShotNumber)
    }
}
