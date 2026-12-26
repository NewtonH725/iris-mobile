package io.github.newtonh725.irismobile

import io.github.newtonh725.irismobile.ui.adaptive.IrisFormFactor
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IrisLayoutProfileTest {
    @Test
    fun pixel9PortraitAndLandscapeClassifyAsPhone() {
        val portrait = IrisLayoutProfile.resolve(412f, 915f)
        assertEquals(IrisFormFactor.PHONE, portrait.formFactor)
        assertTrue(portrait.isPhone)
        assertFalse(portrait.isTablet)
        assertFalse(portrait.isLandscape)
        assertFalse(portrait.useExifSidebar)
        assertFalse(portrait.showGridSizeSlider)

        val landscape = IrisLayoutProfile.resolve(915f, 412f)
        assertEquals(IrisFormFactor.PHONE, landscape.formFactor)
        assertTrue(landscape.isPhone)
        assertTrue(landscape.isLandscape)
        assertTrue(landscape.isPhoneLandscape)
        assertFalse(landscape.useExifSidebar)
        assertFalse(landscape.showGridSizeSlider)
    }

    @Test
    fun galaxyTabS10UltraPortraitAndLandscapeClassifyAsTabletWithSidebar() {
        val landscape = IrisLayoutProfile.resolve(1352f, 846f)
        assertEquals(IrisFormFactor.TABLET, landscape.formFactor)
        assertTrue(landscape.isTablet)
        assertTrue(landscape.isLandscape)
        assertTrue(landscape.useExifSidebar)
        assertTrue(landscape.showGridSizeSlider)

        val portrait = IrisLayoutProfile.resolve(846f, 1352f)
        assertEquals(IrisFormFactor.TABLET, portrait.formFactor)
        assertTrue(portrait.isTablet)
        assertFalse(portrait.isLandscape)
        assertTrue(portrait.useExifSidebar)
        assertTrue(portrait.showGridSizeSlider)
    }

    @Test
    fun foldableInnerDisplayClassifiesAsTabletWithoutSidebar() {
        val foldable = IrisLayoutProfile.resolve(673f, 841f)
        assertEquals(IrisFormFactor.TABLET, foldable.formFactor)
        assertTrue(foldable.isTablet)
        assertFalse(foldable.useExifSidebar)
        assertTrue(foldable.showGridSizeSlider)
    }

    @Test
    fun narrowSplitScreenTabletClassifiesAsPhone() {
        val splitScreen = IrisLayoutProfile.resolve(420f, 846f)
        assertEquals(IrisFormFactor.PHONE, splitScreen.formFactor)
        assertTrue(splitScreen.isPhone)
        assertFalse(splitScreen.useExifSidebar)
    }

    @Test
    fun smallestWidthBoundaryAndNegativeInputsHandledCleanly() {
        val justBelow = IrisLayoutProfile.resolve(599.9f, 900f)
        assertEquals(IrisFormFactor.PHONE, justBelow.formFactor)

        val exactBoundary = IrisLayoutProfile.resolve(600f, 900f)
        assertEquals(IrisFormFactor.TABLET, exactBoundary.formFactor)
        assertFalse(exactBoundary.useExifSidebar)

        val zero = IrisLayoutProfile.resolve(0f, 0f)
        assertEquals(IrisFormFactor.PHONE, zero.formFactor)
        assertEquals(0f, zero.widthDp, 0.001f)
        assertEquals(0f, zero.heightDp, 0.001f)

        val negative = IrisLayoutProfile.resolve(-120f, -45f)
        assertEquals(IrisFormFactor.PHONE, negative.formFactor)
        assertEquals(0f, negative.widthDp, 0.001f)
        assertEquals(0f, negative.heightDp, 0.001f)
    }
}
