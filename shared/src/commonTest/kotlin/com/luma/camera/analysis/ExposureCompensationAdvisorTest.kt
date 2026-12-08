package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExposureCompensationAdvisorTest {
    @Test fun backlitSubjectSuggestsOnePositiveDeviceStep() {
        val advice = ExposureCompensationAdvisor.recommend("피사체 역광", 0, -4, 4)
        assertEquals(1, advice?.stepDelta)
        assertEquals(1, advice?.targetIndex)
        assertEquals("노출 보정 +1단계", advice?.title)
    }

    @Test fun clippedSubjectHighlightsSuggestOneNegativeDeviceStep() {
        val advice = ExposureCompensationAdvisor.recommend("피사체 하이라이트", 0, -4, 4)
        assertEquals(-1, advice?.stepDelta)
        assertEquals(-1, advice?.targetIndex)
    }

    @Test fun recommendationIsClampedToCameraRange() {
        assertNull(ExposureCompensationAdvisor.recommend("피사체 역광", 4, -4, 4))
        assertEquals(-3, ExposureCompensationAdvisor.recommend("피사체 역광", -4, -4, 4)?.targetIndex)
        assertEquals(3, ExposureCompensationAdvisor.recommend("피사체 하이라이트", 4, -4, 4)?.targetIndex)
    }

    @Test fun doesNotGuessExposureForNaturallyDarkSubjects() {
        assertNull(ExposureCompensationAdvisor.recommend("피사체 어두움", 0, -4, 4))
        assertNull(ExposureCompensationAdvisor.recommend("피사체 측면광", 0, -4, 4))
    }

    @Test fun manualExposureAndUnsupportedRangeSuppressSuggestion() {
        assertNull(ExposureCompensationAdvisor.recommend("피사체 역광", 0, -4, 4, manualExposureEnabled = true))
        assertNull(ExposureCompensationAdvisor.recommend("피사체 역광", 0, 0, 0))
    }
}
