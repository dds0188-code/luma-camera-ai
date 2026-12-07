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
                repeat(24) { x -> add(if (x in 7..16 && y in 4..9) 58 else 190) }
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
            repeat(14) { repeat(24) { x -> add(if (x < 12) 65 else 145) } }
        }
        val result = LightingSceneAnalyzer.analyze(samples, 24, 14)
        assertEquals("측면광", result.condition)
    }

    @Test fun detectsBacklightOnTheSelectedSubjectRatherThanWholeFrame() {
        val samples = buildList {
            repeat(14) { y ->
                repeat(24) { x -> add(if (x in 8..15 && y in 3..10) 55 else 190) }
            }
        }
        val result = LightingSceneAnalyzer.analyzeSubject(
            samples, 24, 14, DetectedSubjectInput(8.0 / 24, 3.0 / 14, 16.0 / 24, 11.0 / 14, "person", 0.95)
        )
        assertEquals("피사체 역광", result.condition)
        assertTrue(result.surroundingLuminance > result.subjectLuminance)
    }

    @Test fun detectsClippedHighlightsInsideTheSubject() {
        val samples = buildList {
            repeat(14) { y ->
                repeat(24) { x -> add(if (x in 8..15 && y in 3..10) 250 else 115) }
            }
        }
        val result = LightingSceneAnalyzer.analyzeSubject(
            samples, 24, 14, DetectedSubjectInput(8.0 / 24, 3.0 / 14, 16.0 / 24, 11.0 / 14, "food", 0.9)
        )
        assertEquals("피사체 하이라이트", result.condition)
    }

    @Test fun identifiesDirectionalLightOnTheSubject() {
        val samples = buildList {
            repeat(14) {
                repeat(24) { x -> add(if (x in 8..11) 60 else if (x in 12..15) 145 else 90) }
            }
        }
        val result = LightingSceneAnalyzer.analyzeSubject(
            samples, 24, 14, DetectedSubjectInput(8.0 / 24, 3.0 / 14, 16.0 / 24, 11.0 / 14, "cup", 0.9)
        )
        assertEquals("피사체 측면광", result.condition)
    }

    @Test fun rotatesAndMirrorsLumaGridToMatchDetectorCoordinates() {
        val samples = buildList {
            repeat(14) { y ->
                repeat(24) { x -> add(if (x < 12) 30 else 210) }
            }
        }
        val original = LightingSceneAnalyzer.analyzeSubject(
            samples, 24, 14, DetectedSubjectInput(0.0, 0.0, 0.5, 1.0)
        )
        val rotatedMirrored = LightingSceneAnalyzer.analyzeSubject(
            samples, 24, 14, DetectedSubjectInput(0.0, 0.0, 1.0, 0.5),
            rotationDegrees = 90, mirrorHorizontally = true
        )
        assertEquals(original.subjectLuminance, rotatedMirrored.subjectLuminance)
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
