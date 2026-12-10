package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubjectCompositionAnalyzerTest {
    @Test
    fun recommendsThirdsForOffCenterSubject() {
        val result = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.55, 0.25, 0.85, 0.75, "Plant", 0.88)
        ))
        assertEquals(0.7, result?.centerX ?: 0.0, 0.001)
        assertTrue(result?.guidance?.contains("삼분할") == true)
        assertEquals("Plant", result?.label)
    }

    @Test
    fun warnsWhenSubjectIsTooSmallOrNearFrameEdge() {
        val result = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.0, 0.0, 0.12, 0.12, "Object", 0.9)
        ))
        assertTrue(result?.guidance?.contains("가장자리") == true)
        assertTrue(result?.guidance?.contains("작게") == true)
    }

    @Test
    fun selectsLargestReliableSubject() {
        val result = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.1, 0.1, 0.2, 0.2, "Small", 0.99),
            DetectedSubjectInput(0.3, 0.2, 0.8, 0.8, "Main", 0.75)
        ))
        assertEquals("Main", result?.label)
    }

    @Test
    fun rejectsInvalidAndLowConfidenceBoxes() {
        assertNull(SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.2, 0.2, 0.1, 0.1, "Invalid", 0.99),
            DetectedSubjectInput(0.1, 0.1, 0.9, 0.9, "Weak", 0.1),
            DetectedSubjectInput(Double.NaN, 0.1, 0.9, 0.9, "NaN", 0.9)
        )))
    }

    @Test fun tracksContinuouslyWhenLargeCompetingObjectAppears() {
        val focused = DetectedSubjectInput(0.30, 0.30, 0.52, 0.62, "Cup", 0.85)
        val background = DetectedSubjectInput(0.0, 0.05, 0.98, 0.95, "Table", 0.99)
        val result = SubjectCompositionAnalyzer.analyze(listOf(background, focused), 0.40, 0.46, "Cup")
        assertEquals("Cup", result?.label)
    }

    @Test fun tracksPreviousSubjectInsteadOfSwitchingToLargerBackgroundBox() {
        val cup = DetectedSubjectInput(0.28, 0.35, 0.48, 0.62, "Cup", 0.82)
        val table = DetectedSubjectInput(0.02, 0.10, 0.98, 0.92, "Table", 0.98)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(table, cup), previousCenterX = 0.39, previousCenterY = 0.49, previousLabel = "Cup"
        )
        assertEquals("Cup", result?.label)
        assertTrue((result?.centerX ?: 1.0) < 0.5)
    }

    @Test fun keepsIncumbentWhenOneFrameChallengerIsOnlyMarginallyStronger() {
        val incumbent = DetectedSubjectInput(0.28, 0.34, 0.48, 0.62, "Cup", 0.82)
        val challenger = DetectedSubjectInput(0.58, 0.18, 0.92, 0.82, "Cup", 0.91)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(challenger, incumbent),
            previousCenterX = 0.38,
            previousCenterY = 0.48,
            previousLabel = "Cup",
            intent = ShootingIntent.FOOD
        )
        assertEquals("Cup", result?.label)
        assertTrue((result?.centerX ?: 1.0) < 0.5)
    }

    @Test fun allowsTargetSwitchWhenPreviousSubjectDisappears() {
        val newSubject = DetectedSubjectInput(0.62, 0.22, 0.90, 0.78, "Cup", 0.90)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(newSubject),
            previousCenterX = 0.38,
            previousCenterY = 0.48,
            previousLabel = "Cup",
            intent = ShootingIntent.FOOD
        )
        assertTrue((result?.centerX ?: 0.0) > 0.7)
    }

    @Test fun rejectsHugeBackgroundBoxWhenChoosingInitialSubject() {
        val cup = DetectedSubjectInput(0.34, 0.32, 0.62, 0.70, "Cup", 0.94)
        val wall = DetectedSubjectInput(0.0, 0.0, 1.0, 1.0, "Wall", 0.99)
        val result = SubjectCompositionAnalyzer.analyze(listOf(wall, cup))
        assertEquals("Cup", result?.label)
    }

    @Test fun reportsNearbyAndOverlappingSecondarySubjects() {
        val main = DetectedSubjectInput(0.25, 0.25, 0.65, 0.72, "Cup", 0.9)
        val spoon = DetectedSubjectInput(0.48, 0.45, 0.70, 0.70, "Spoon", 0.8)
        val result = SubjectCompositionAnalyzer.analyze(listOf(main, spoon), 0.45, 0.48, "Cup")
        assertEquals(1, result?.secondarySubjectCount)
        assertTrue(result?.overlapWarning == true)
        assertTrue(result?.guidance?.contains("겹쳐요") == true)
        assertTrue(result?.isGroupedComposition == true)
    }

    @Test fun rejectsTinyLowConfidenceAndInvalidBoxes() {
        val result = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.2, 0.2, 0.21, 0.21, "noise", 0.99),
            DetectedSubjectInput(Double.NaN, 0.1, 0.8, 0.9, "invalid", 0.99),
            DetectedSubjectInput(0.1, 0.1, 0.8, 0.8, "weak", 0.1)
        ))
        assertNull(result)
    }

    @Test fun returnsExactNormalizedBoundsForOverlayGeometry() {
        val result = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.21, 0.18, 0.67, 0.76, "Coffee cup", 0.93)
        ))
        assertEquals(0.21, result?.left ?: -1.0, 0.001)
        assertEquals(0.18, result?.top ?: -1.0, 0.001)
        assertEquals(0.67, result?.right ?: -1.0, 0.001)
        assertEquals(0.76, result?.bottom ?: -1.0, 0.001)
    }

    @Test fun clampsOverlayBoundsToValidFrameCoordinates() {
        val result = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(-0.3, -0.1, 0.65, 1.2, "Object", 0.9)
        ))
        assertEquals(0.0, result?.left ?: -1.0, 0.001)
        assertEquals(0.0, result?.top ?: -1.0, 0.001)
        assertEquals(0.65, result?.right ?: -1.0, 0.001)
        assertEquals(1.0, result?.bottom ?: -1.0, 0.001)
    }

    @Test fun mapsWideFrameIntoCenteredPortraitCrop() {
        val mapped = SubjectCompositionAnalyzer.mapToAspectCrop(
            DetectedSubjectInput(0.25, 0.2, 0.75, 0.8, "Cup", 0.9),
            sourceAspectRatio = 1.0,
            targetAspectRatio = 0.5
        )
        assertEquals(0.0, mapped.left, 0.001)
        assertEquals(1.0, mapped.right, 0.001)
        assertEquals(0.2, mapped.top, 0.001)
        assertEquals(0.8, mapped.bottom, 0.001)
    }

    @Test fun mapsTallFrameIntoCenteredWideCrop() {
        val mapped = SubjectCompositionAnalyzer.mapToAspectCrop(
            DetectedSubjectInput(0.2, 0.25, 0.8, 0.75, "Plate", 0.9),
            sourceAspectRatio = 0.5,
            targetAspectRatio = 1.0
        )
        assertEquals(0.2, mapped.left, 0.001)
        assertEquals(0.8, mapped.right, 0.001)
        assertEquals(0.0, mapped.top, 0.001)
        assertEquals(1.0, mapped.bottom, 0.001)
    }

    @Test fun semanticForegroundLabelBeatsLargerTableDetection() {
        val table = DetectedSubjectInput(0.05, 0.12, 0.88, 0.88, "Table", 0.99)
        val cup = DetectedSubjectInput(0.34, 0.30, 0.62, 0.70, "Coffee cup", 0.91)
        val result = SubjectCompositionAnalyzer.analyze(listOf(table, cup))
        assertEquals("Coffee cup", result?.label)
        assertTrue((result?.subjectReliability ?: 0.0) > 0.7)
    }

    @Test fun groupedCompositionUsesUnionBoundsForNearbyObjectsOnly() {
        val cup = DetectedSubjectInput(0.30, 0.35, 0.48, 0.62, "Cup", 0.92)
        val plate = DetectedSubjectInput(0.49, 0.40, 0.72, 0.72, "Plate", 0.88)
        val distantLamp = DetectedSubjectInput(0.88, 0.05, 0.98, 0.20, "Lamp", 0.85)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(cup, plate, distantLamp), previousCenterX = 0.39, previousCenterY = 0.485, previousLabel = "Cup"
        )

        assertEquals("Cup", result?.label)
        assertEquals(1, result?.secondarySubjectCount)
        assertEquals(0.30, result?.left ?: -1.0, 0.001)
        assertEquals(0.72, result?.right ?: -1.0, 0.001)
        assertTrue(result?.isGroupedComposition == true)
    }

    @Test fun foodSceneDoesNotGroupNearbyUnrelatedBackgroundObject() {
        val cup = DetectedSubjectInput(0.30, 0.34, 0.52, 0.68, "Coffee cup", 0.94)
        val lamp = DetectedSubjectInput(0.54, 0.32, 0.76, 0.70, "Lamp", 0.91)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(cup, lamp), previousCenterX = 0.41, previousCenterY = 0.51,
            previousLabel = "Coffee cup", intent = ShootingIntent.FOOD
        )
        assertEquals("Coffee cup", result?.label)
        assertEquals(0, result?.secondarySubjectCount)
        assertEquals(0.30, result?.left ?: -1.0, 0.001)
        assertEquals(0.52, result?.right ?: -1.0, 0.001)
    }

    @Test fun landscapeSceneDoesNotGroupNearbyIndoorBackgroundObject() {
        val tree = DetectedSubjectInput(0.30, 0.30, 0.54, 0.72, "Tree", 0.92)
        val table = DetectedSubjectInput(0.55, 0.32, 0.78, 0.70, "Table", 0.90)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(tree, table), previousCenterX = 0.42, previousCenterY = 0.51,
            previousLabel = "Tree", intent = ShootingIntent.LANDSCAPE
        )
        assertEquals("Tree", result?.label)
        assertEquals(0, result?.secondarySubjectCount)
    }

    @Test fun distantObjectsDoNotBecomeOneComposition() {
        val cup = DetectedSubjectInput(0.10, 0.28, 0.38, 0.72, "Cup", 0.92)
        val plant = DetectedSubjectInput(0.72, 0.20, 0.92, 0.62, "Plant", 0.88)
        val result = SubjectCompositionAnalyzer.analyze(listOf(cup, plant))
        assertEquals(0, result?.secondarySubjectCount)
        assertTrue(result?.isGroupedComposition == false)
        assertEquals(0.10, result?.left ?: -1.0, 0.001)
        assertEquals(0.38, result?.right ?: -1.0, 0.001)
    }
    @Test fun foodScenePrefersCoffeeAndDishOverPersonOrTable() {
        val table = DetectedSubjectInput(0.02, 0.08, 0.98, 0.94, "Table", 0.99)
        val person = DetectedSubjectInput(0.05, 0.05, 0.90, 0.95, "Person", 0.99)
        val coffee = DetectedSubjectInput(0.34, 0.28, 0.68, 0.72, "Coffee cup", 0.88)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(table, person, coffee),
            intent = ShootingIntent.FOOD
        )
        assertEquals("Coffee cup", result?.label)
    }

    @Test fun landscapeScenePrefersTreeOverPersonAndIndoorBackground() {
        val wall = DetectedSubjectInput(0.0, 0.0, 1.0, 1.0, "Wall", 0.99)
        val person = DetectedSubjectInput(0.12, 0.18, 0.62, 0.92, "Person", 0.98)
        val tree = DetectedSubjectInput(0.56, 0.12, 0.90, 0.88, "Tree", 0.86)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(wall, person, tree),
            intent = ShootingIntent.LANDSCAPE
        )
        assertEquals("Tree", result?.label)
    }

    @Test fun architectureScenePrefersBuildingStructureOverPerson() {
        val person = DetectedSubjectInput(0.12, 0.16, 0.62, 0.92, "Person", 0.99)
        val building = DetectedSubjectInput(0.38, 0.08, 0.94, 0.92, "Building", 0.86)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(person, building),
            intent = ShootingIntent.ARCHITECTURE
        )
        assertEquals("Building", result?.label)
    }

    @Test fun weakNearbyDetectionDoesNotExpandGroupedCompositionBounds() {
        val cup = DetectedSubjectInput(0.30, 0.34, 0.52, 0.68, "Cup", 0.92)
        val weakPlate = DetectedSubjectInput(0.53, 0.34, 0.78, 0.70, "Plate", 0.30)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(cup, weakPlate), previousCenterX = 0.41, previousCenterY = 0.51,
            previousLabel = "Cup", intent = ShootingIntent.FOOD
        )
        assertEquals("Cup", result?.label)
        assertEquals(0, result?.secondarySubjectCount)
        assertEquals(0.30, result?.left ?: -1.0, 0.001)
        assertEquals(0.52, result?.right ?: -1.0, 0.001)
    }

    @Test fun weakNearbyDetectionDoesNotTriggerBackgroundTangentWarning() {
        val cup = DetectedSubjectInput(0.32, 0.32, 0.62, 0.70, "Cup", 0.93)
        val weakWallEdge = DetectedSubjectInput(0.40, 0.08, 0.54, 0.31, "Wall", 0.30)
        val result = SubjectCompositionAnalyzer.analyze(listOf(weakWallEdge, cup))
        assertEquals("Cup", result?.label)
        assertEquals(0, result?.backgroundDistractionCount)
        assertTrue(result?.backgroundDistractionWarning == false)
    }

    @Test fun weakConfidenceSceneCandidatesDoNotDisplaceReliableSubject() {
        val cup = DetectedSubjectInput(0.30, 0.30, 0.62, 0.72, "Cup", 0.72)
        val weakFood = DetectedSubjectInput(0.05, 0.05, 0.95, 0.95, "Pizza", 0.21)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(weakFood, cup),
            intent = ShootingIntent.FOOD
        )
        assertEquals("Cup", result?.label)
    }

    @Test fun reportsRelativePositionOfSecondarySubject() {
        val cup = DetectedSubjectInput(0.28, 0.34, 0.50, 0.64, "Cup", 0.93)
        val spoon = DetectedSubjectInput(0.54, 0.34, 0.68, 0.58, "Spoon", 0.84)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(cup, spoon), previousCenterX = 0.39, previousCenterY = 0.49, previousLabel = "Cup",
            intent = ShootingIntent.FOOD
        )
        assertEquals(1, result?.secondarySubjectCount)
        assertTrue(result?.guidance?.contains("오른쪽") == true)
        assertTrue(result?.guidance?.contains("보조 대상") == true)
    }

    @Test fun doesNotGroupSmallSubjectWithDistantUnrelatedObject() {
        val cup = DetectedSubjectInput(0.12, 0.36, 0.28, 0.60, "Cup", 0.92)
        val plant = DetectedSubjectInput(0.70, 0.18, 0.90, 0.62, "Plant", 0.88)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(cup, plant), previousCenterX = 0.20, previousCenterY = 0.48, previousLabel = "Cup",
            intent = ShootingIntent.FOOD
        )
        assertEquals(0, result?.secondarySubjectCount)
        assertEquals(0.12, result?.left ?: -1.0, 0.001)
        assertEquals(0.28, result?.right ?: -1.0, 0.001)
    }

    @Test fun warnsWhenBackgroundEdgeTouchesMainSubjectContour() {
        val cup = DetectedSubjectInput(0.32, 0.32, 0.62, 0.70, "Cup", 0.93)
        val wallEdge = DetectedSubjectInput(0.40, 0.08, 0.54, 0.31, "Wall", 0.96)
        val result = SubjectCompositionAnalyzer.analyze(listOf(wallEdge, cup))
        assertEquals("Cup", result?.label)
        assertEquals(1, result?.backgroundDistractionCount)
        assertTrue(result?.backgroundDistractionWarning == true)
        assertTrue(result?.guidance?.contains("배경 물체") == true)
    }

    @Test fun identifiesWhichSubjectContourTouchesTheBackgroundObject() {
        val cup = DetectedSubjectInput(0.32, 0.32, 0.62, 0.70, "Cup", 0.93)
        val cases = listOf(
            DetectedSubjectInput(0.40, 0.08, 0.54, 0.31, "Wall", 0.96) to "위쪽 윤곽",
            DetectedSubjectInput(0.40, 0.71, 0.54, 0.94, "Wall", 0.96) to "아래쪽 윤곽",
            DetectedSubjectInput(0.10, 0.40, 0.31, 0.62, "Wall", 0.96) to "왼쪽 윤곽",
            DetectedSubjectInput(0.63, 0.40, 0.84, 0.62, "Wall", 0.96) to "오른쪽 윤곽"
        )
        cases.forEach { (background, expectedSide) ->
            val result = SubjectCompositionAnalyzer.analyze(
                listOf(cup, background),
                previousCenterX = 0.47,
                previousCenterY = 0.51,
                previousLabel = "Cup"
            )
            assertEquals("Cup", result?.label)
            assertTrue(result?.guidance?.contains(expectedSide) == true, "Expected $expectedSide in: ${result?.guidance}")
        }
    }

    @Test fun ignoresDistantBackgroundObjectWhenCheckingTangencies() {
        val cup = DetectedSubjectInput(0.30, 0.32, 0.60, 0.70, "Cup", 0.93)
        val plant = DetectedSubjectInput(0.82, 0.08, 0.96, 0.28, "Plant", 0.90)
        val result = SubjectCompositionAnalyzer.analyze(listOf(cup, plant))
        assertEquals(0, result?.backgroundDistractionCount)
        assertTrue(result?.backgroundDistractionWarning == false)
    }


    @Test fun identifiesWhichFrameEdgeNeedsMoreMargin() {
        val left = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.0, 0.30, 0.24, 0.68, "Cup", 0.92)
        ))
        val right = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.76, 0.30, 1.0, 0.68, "Cup", 0.92)
        ))
        val top = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.30, 0.0, 0.68, 0.24, "Cup", 0.92)
        ))
        val bottom = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.30, 0.76, 0.68, 1.0, "Cup", 0.92)
        ))
        assertTrue(left?.guidance?.contains("왼쪽 가장자리") == true)
        assertTrue(right?.guidance?.contains("오른쪽 가장자리") == true)
        assertTrue(top?.guidance?.contains("위쪽 가장자리") == true)
        assertTrue(bottom?.guidance?.contains("아래쪽 가장자리") == true)
    }

    @Test fun portraitFramingSuggestsMovingCloserWhenSubjectIsTooSmall() {
        val result = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.43, 0.40, 0.57, 0.60, "Person", 0.96)
        ), intent = ShootingIntent.PORTRAIT)
        assertTrue(result?.guidance?.contains("가까이") == true)
    }

    @Test fun landscapeAllowsSmallerSubjectScaleThanPortrait() {
        val subject = DetectedSubjectInput(0.40, 0.40, 0.60, 0.60, "Tree", 0.94)
        val landscape = SubjectCompositionAnalyzer.analyze(listOf(subject), intent = ShootingIntent.LANDSCAPE)
        val portrait = SubjectCompositionAnalyzer.analyze(listOf(subject.copy(label = "Person")), intent = ShootingIntent.PORTRAIT)
        assertTrue(landscape?.guidance?.contains("피사체 크기가 장면에 잘 맞아요") == true)
        assertTrue(portrait?.guidance?.contains("가까이") == true)
    }


    @Test fun foodHeroBoundsDoNotExpandToNearbyPlateOrTableware() {
        val pizza = DetectedSubjectInput(0.30, 0.30, 0.62, 0.70, "Pizza", 0.94)
        val plate = DetectedSubjectInput(0.28, 0.28, 0.66, 0.74, "Plate", 0.93)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(plate, pizza), intent = ShootingIntent.FOOD
        )
        assertEquals("Pizza", result?.label)
        assertEquals(0, result?.secondarySubjectCount)
        assertEquals(0.30, result?.left ?: -1.0, 0.001)
        assertEquals(0.62, result?.right ?: -1.0, 0.001)
        assertTrue(result?.isGroupedComposition == false)
    }

    @Test fun foodCloseUpSuggestsSteppingBackWhenFrameIsTooTight() {
        val result = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.08, 0.08, 0.92, 0.92, "Coffee cup", 0.95)
        ), intent = ShootingIntent.FOOD)
        assertTrue(result?.guidance?.contains("뒤로 이동") == true)
    }

    @Test fun exposesSelectedSubjectBoundsForLinkedLightingAnalysis() {
        val person = DetectedSubjectInput(0.20, 0.18, 0.58, 0.82, "Person", 0.96)
        val result = SubjectCompositionAnalyzer.analyze(listOf(person))
        assertEquals(person, result?.selectedSubject)
    }

    @Test fun reversesCenteredLandscapeCropToOriginalFrameCoordinates() {
        val cropped = DetectedSubjectInput(0.25, 0.20, 0.75, 0.80, "Cup", 0.9)
        val restored = SubjectCompositionAnalyzer.unmapFromAspectCrop(
            cropped, sourceAspectRatio = 16.0 / 9.0, targetAspectRatio = 1.0
        )
        assertEquals(0.359375, restored.left, 0.0001)
        assertEquals(0.640625, restored.right, 0.0001)
        assertEquals(cropped.top, restored.top)
        assertEquals(cropped.bottom, restored.bottom)
    }

    @Test fun reversesCenteredPortraitCropToOriginalFrameCoordinates() {
        val cropped = DetectedSubjectInput(0.20, 0.25, 0.80, 0.75, "Person", 0.95)
        val restored = SubjectCompositionAnalyzer.unmapFromAspectCrop(
            cropped, sourceAspectRatio = 9.0 / 16.0, targetAspectRatio = 3.0 / 4.0
        )
        assertTrue(restored.top > cropped.top)
        assertTrue(restored.bottom < cropped.bottom)
        assertEquals(cropped.left, restored.left)
        assertEquals(cropped.right, restored.right)
    }

    @Test fun foodModePrefersGenericFoodAndBeverageLabelsOverTablewareBackground() {
        val table = DetectedSubjectInput(0.02, 0.08, 0.98, 0.94, "Table", 0.99)
        val beverage = DetectedSubjectInput(0.34, 0.28, 0.68, 0.72, "Beverage", 0.86)
        val result = SubjectCompositionAnalyzer.analyze(listOf(table, beverage), intent = ShootingIntent.FOOD)
        assertEquals("Beverage", result?.label)
    }

    @Test fun foodModeRecognizesMultiWordDrinkAndFoodLabels() {
        val table = DetectedSubjectInput(0.02, 0.08, 0.98, 0.94, "Table", 0.99)
        val iceCream = DetectedSubjectInput(0.34, 0.28, 0.68, 0.72, "Ice cream", 0.86)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(table, iceCream), intent = ShootingIntent.FOOD
        )
        assertEquals("Ice cream", result?.label)
    }

    @Test fun foodModeRecognizesPhraseLabelsWithoutSubstringFalseMatches() {
        val table = DetectedSubjectInput(0.02, 0.08, 0.98, 0.94, "Table", 0.99)
        val hotDog = DetectedSubjectInput(0.34, 0.28, 0.68, 0.72, "Hot dog", 0.86)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(table, hotDog), intent = ShootingIntent.FOOD
        )
        assertEquals("Hot dog", result?.label)
    }

    @Test fun landscapeModePrefersNaturalSceneLabelsOverArchitecture() {
        val building = DetectedSubjectInput(0.04, 0.08, 0.96, 0.92, "Building", 0.99)
        val mountain = DetectedSubjectInput(0.28, 0.20, 0.82, 0.78, "Mountain range", 0.84)
        val result = SubjectCompositionAnalyzer.analyze(listOf(building, mountain), intent = ShootingIntent.LANDSCAPE)
        assertEquals("Mountain range", result?.label)
    }

    @Test fun architectureModePrefersFacadeOverSkyAndPeople() {
        val sky = DetectedSubjectInput(0.0, 0.0, 1.0, 0.48, "Sky", 0.99)
        val person = DetectedSubjectInput(0.08, 0.18, 0.54, 0.92, "Person", 0.98)
        val facade = DetectedSubjectInput(0.36, 0.08, 0.94, 0.94, "Facade", 0.85)
        val result = SubjectCompositionAnalyzer.analyze(listOf(sky, person, facade), intent = ShootingIntent.ARCHITECTURE)
        assertEquals("Facade", result?.label)
    }

    @Test fun lowConfidenceUnlabeledBoxCannotProvidePreciseCompositionAdvice() {
        val result = SubjectCompositionAnalyzer.analyze(listOf(
            DetectedSubjectInput(0.28, 0.24, 0.72, 0.78, null, 0.35)
        ), intent = ShootingIntent.FOOD)
        assertTrue(result?.recognitionUncertain == true)
        assertTrue(result?.guidance?.contains("신뢰도가 낮아요") == true)
    }


    @Test fun keepsTrackedSubjectWhenMlKitAlternatesBetweenRelatedFoodLabels() {
        val incumbent = DetectedSubjectInput(0.28, 0.34, 0.48, 0.62, "Beverage", 0.82)
        val challenger = DetectedSubjectInput(0.58, 0.18, 0.94, 0.82, "Coffee cup", 0.91)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(challenger, incumbent),
            previousCenterX = 0.38,
            previousCenterY = 0.48,
            previousLabel = "Coffee cup",
            intent = ShootingIntent.FOOD
        )
        assertEquals("Beverage", result?.label)
        assertTrue((result?.centerX ?: 1.0) < 0.5)
    }

    @Test fun unrelatedBackgroundLabelCannotUseSceneFamilyHysteresis() {
        val incumbent = DetectedSubjectInput(0.28, 0.34, 0.48, 0.62, "Table", 0.82)
        val challenger = DetectedSubjectInput(0.58, 0.18, 0.94, 0.82, "Coffee cup", 0.91)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(challenger, incumbent),
            previousCenterX = 0.38,
            previousCenterY = 0.48,
            previousLabel = "Coffee cup",
            intent = ShootingIntent.FOOD
        )
        assertEquals("Coffee cup", result?.label)
        assertTrue((result?.centerX ?: 0.0) > 0.7)
    }



    @Test fun foodModeRecognizesBroaderEverydayMealLabels() {
        val table = DetectedSubjectInput(0.02, 0.08, 0.98, 0.94, "Table", 0.99)
        val fries = DetectedSubjectInput(0.34, 0.28, 0.68, 0.72, "French fries", 0.86)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(table, fries),
            intent = ShootingIntent.FOOD
        )
        assertEquals("French fries", result?.label)
    }

    @Test fun foodModeRecognizesCommonAsianMealLabels() {
        val table = DetectedSubjectInput(0.02, 0.08, 0.98, 0.94, "Table", 0.99)
        val ramen = DetectedSubjectInput(0.34, 0.28, 0.68, 0.72, "Ramen", 0.86)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(table, ramen),
            intent = ShootingIntent.FOOD
        )
        assertEquals("Ramen", result?.label)
    }

    @Test fun architectureModeRecognizesInteriorAndStructuralDetails() {
        val sky = DetectedSubjectInput(0.0, 0.0, 1.0, 0.48, "Sky", 0.99)
        val person = DetectedSubjectInput(0.08, 0.18, 0.54, 0.92, "Person", 0.98)
        val interior = DetectedSubjectInput(0.36, 0.08, 0.94, 0.94, "Interior design", 0.85)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(sky, person, interior),
            intent = ShootingIntent.ARCHITECTURE
        )
        assertEquals("Interior design", result?.label)
    }

    @Test fun architectureModeRecognizesBalconyAndRailingDetails() {
        val person = DetectedSubjectInput(0.08, 0.18, 0.54, 0.92, "Person", 0.98)
        val railing = DetectedSubjectInput(0.36, 0.08, 0.94, 0.94, "Railing", 0.85)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(person, railing),
            intent = ShootingIntent.ARCHITECTURE
        )
        assertEquals("Railing", result?.label)
    }


    @Test fun foodHeroOutranksTablewareWhenDetectionGeometryIsComparable() {
        val plate = DetectedSubjectInput(0.30, 0.30, 0.62, 0.70, "Plate", 0.94)
        val pizza = DetectedSubjectInput(0.31, 0.31, 0.63, 0.71, "Pizza", 0.90)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(plate, pizza), intent = ShootingIntent.FOOD
        )
        assertEquals("Pizza", result?.label)
    }

    @Test fun coffeeCupRemainsAValidHeroWhenNoEdibleItemIsDetected() {
        val cup = DetectedSubjectInput(0.32, 0.30, 0.66, 0.72, "Coffee cup", 0.92)
        val table = DetectedSubjectInput(0.02, 0.08, 0.98, 0.94, "Table", 0.99)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(table, cup), intent = ShootingIntent.FOOD
        )
        assertEquals("Coffee cup", result?.label)
    }


    @Test fun landscapeModeRecognizesNaturalLandformsOverUrbanBackground() {
        val building = DetectedSubjectInput(0.04, 0.08, 0.96, 0.92, "Building", 0.99)
        val cliff = DetectedSubjectInput(0.28, 0.20, 0.82, 0.78, "Cliff", 0.86)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(building, cliff), intent = ShootingIntent.LANDSCAPE
        )
        assertEquals("Cliff", result?.label)
    }

    @Test fun landscapeModeRecognizesMultiWordNaturalLandforms() {
        val table = DetectedSubjectInput(0.02, 0.08, 0.98, 0.94, "Table", 0.99)
        val canyon = DetectedSubjectInput(0.28, 0.20, 0.82, 0.78, "Rock formation", 0.86)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(table, canyon), intent = ShootingIntent.LANDSCAPE
        )
        assertEquals("Rock formation", result?.label)
    }

    @Test fun portraitShapePriorPrefersPlausibleVerticalPersonBox() {
        val wide = DetectedSubjectInput(0.20, 0.40, 0.80, 0.60, "Person", 0.88)
        val portrait = DetectedSubjectInput(0.40, 0.20, 0.60, 0.80, "Person", 0.88)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(wide, portrait), intent = ShootingIntent.PORTRAIT
        )
        assertEquals(portrait, result?.selectedSubject)
    }

    @Test fun landscapeShapePriorPrefersWideNaturalFeatureWhenEvidenceIsEqual() {
        val narrow = DetectedSubjectInput(0.40, 0.25, 0.60, 0.75, "Mountain", 0.88)
        val wide = DetectedSubjectInput(0.25, 0.40, 0.75, 0.60, "Mountain", 0.88)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(narrow, wide), intent = ShootingIntent.LANDSCAPE
        )
        assertEquals(wide, result?.selectedSubject)
    }

    @Test fun landscapeHeroOutranksBroadSkyDetection() {
        val sky = DetectedSubjectInput(0.02, 0.02, 0.98, 0.50, "Sky", 0.99)
        val mountain = DetectedSubjectInput(0.28, 0.24, 0.82, 0.82, "Mountain", 0.88)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(sky, mountain), intent = ShootingIntent.LANDSCAPE
        )
        assertEquals("Mountain", result?.label)
    }

    @Test fun landscapeSkyContextDoesNotExpandTheHeroSubjectBounds() {
        val mountain = DetectedSubjectInput(0.30, 0.30, 0.56, 0.72, "Mountain", 0.92)
        val sky = DetectedSubjectInput(0.57, 0.18, 0.94, 0.70, "Sky", 0.96)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(mountain, sky), previousCenterX = 0.43, previousCenterY = 0.51,
            previousLabel = "Mountain", intent = ShootingIntent.LANDSCAPE
        )
        assertEquals("Mountain", result?.label)
        assertEquals(0, result?.secondarySubjectCount)
        assertEquals(0.30, result?.left ?: -1.0, 0.001)
        assertEquals(0.56, result?.right ?: -1.0, 0.001)
    }

    @Test fun landscapeAtmosphereLabelsNeverExpandNaturalHeroBounds() {
        val mountain = DetectedSubjectInput(0.30, 0.30, 0.56, 0.72, "Mountain", 0.92)
        val cloud = DetectedSubjectInput(0.57, 0.18, 0.94, 0.70, "Clouds", 0.96)
        val horizon = DetectedSubjectInput(0.08, 0.68, 0.92, 0.78, "Horizon", 0.91)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(cloud, horizon, mountain),
            previousCenterX = 0.43,
            previousCenterY = 0.51,
            previousLabel = "Mountain",
            intent = ShootingIntent.LANDSCAPE
        )
        assertEquals("Mountain", result?.label)
        assertEquals(0, result?.secondarySubjectCount)
        assertEquals(0.30, result?.left ?: -1.0, 0.001)
        assertEquals(0.56, result?.right ?: -1.0, 0.001)
        assertTrue(result?.isGroupedComposition == false)
    }

    @Test fun skyCanRemainAContextFallbackWhenNoLandscapeHeroIsDetected() {
        val sky = DetectedSubjectInput(0.08, 0.08, 0.92, 0.62, "Sky", 0.91)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(sky), intent = ShootingIntent.LANDSCAPE
        )
        assertEquals("Sky", result?.label)
    }


    @Test fun architectureModeKeepsFacadeAsHeroInsteadOfExpandingToBroadWallAndPerson() {
        val wall = DetectedSubjectInput(0.0, 0.0, 1.0, 1.0, "Wall", 0.99)
        val person = DetectedSubjectInput(0.08, 0.18, 0.42, 0.92, "Person", 0.98)
        val facade = DetectedSubjectInput(0.46, 0.10, 0.88, 0.90, "Facade", 0.87)
        val result = SubjectCompositionAnalyzer.analyze(
            listOf(wall, person, facade),
            intent = ShootingIntent.ARCHITECTURE
        )
        assertEquals("Facade", result?.label)
        assertEquals(0, result?.secondarySubjectCount)
        assertEquals(0.46, result?.left ?: -1.0, 0.001)
        assertEquals(0.88, result?.right ?: -1.0, 0.001)
        assertTrue(result?.isGroupedComposition == false)
    }

}
