package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LightingSceneAnalyzerTest {
    @Test fun identifiesLowLightScene() {
        val result = LightingSceneAnalyzer.analyze(List(24 * 14) { 24 }, 24, 14)
        assertEquals("저조도", result.condition)
        assertTrue(result.guidance.contains("빛이 부족"))
    }

    @Test fun identifiesBacklightFromBrightEdgesAndDarkCenter() {
        val samples = buildList {
            repeat(14) { y ->
                repeat(24) { x ->
                    add(if (x in 7..16 && y in 4..9) 58 else 190)
                }
            }
        }
        val result = LightingSceneAnalyzer.analyze(samples, 24, 14)
        assertEquals("역광 의심", result.condition)
    }

    @Test fun identifiesWideDynamicRangeWhenShadowsAndHighlightsClip() {
        val samples = List(24 * 14) { index -> if (index % 2 == 0) 8 else 248 }
        val result = LightingSceneAnalyzer.analyze(samples, 24, 14)
        assertEquals("명암 차 큼", result.condition)
    }

    @Test fun identifiesSideLightWithoutCallingItBacklight() {
        val samples = buildList {
            repeat(14) {
                repeat(24) { x -> add(if (x < 12) 65 else 145) }
            }
        }
        val result = LightingSceneAnalyzer.analyze(samples, 24, 14)
        assertEquals("측면광", result.condition)
    }

    @Test fun rejectsMismatchedGridAndInvalidLuma() {
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            LightingSceneAnalyzer.analyze(listOf(20, 30), 2, 2)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            LightingSceneAnalyzer.analyze(listOf(300), 1, 1)
        }
    }
}
