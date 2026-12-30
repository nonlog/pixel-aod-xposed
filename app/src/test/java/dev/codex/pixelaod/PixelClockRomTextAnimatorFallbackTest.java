package dev.codex.pixelaod;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class PixelClockRomTextAnimatorFallbackTest {
    @Test
    public void parsesWeightWidthAndOpticalSizeAxesFromVariationString() {
        assertEquals(500f, PixelClockRomTextAnimatorRuntime.parseAxis(
                PixelClockFontPolicy.LARGE_VARIATION, "wght", 0f), 0.001f);
        assertEquals(144f, PixelClockRomTextAnimatorRuntime.parseAxis(
                PixelClockFontPolicy.LARGE_VARIATION, "opsz", 0f), 0.001f);
        assertEquals(200f, PixelClockRomTextAnimatorRuntime.parseAxis(
                PixelClockFontPolicy.AOD_LARGE_VARIATION, "wght", 0f), 0.001f);
        assertEquals(85f, PixelClockRomTextAnimatorRuntime.parseAxis(
                PixelClockFontPolicy.AOD_LARGE_VARIATION, "wdth", 0f), 0.001f);
        assertEquals(200f, PixelClockRomTextAnimatorRuntime.parseAxis(
                PixelClockFontPolicy.AOD_SMALL_VARIATION, "wght", 0f), 0.001f);
        assertEquals(85f, PixelClockRomTextAnimatorRuntime.parseAxis(
                PixelClockFontPolicy.AOD_SMALL_VARIATION, "wdth", 0f), 0.001f);
        assertEquals(96f, PixelClockRomTextAnimatorRuntime.parseAxis(
                PixelClockFontPolicy.AOD_SMALL_VARIATION, "opsz", 0f), 0.001f);
        assertEquals(400f, PixelClockRomTextAnimatorRuntime.parseAxis(
                null, "wght", 400f), 0.001f);
    }

    @Test
    public void quantizesVariationAxesToBoundedSteps() {
        assertEquals("'wght' 100, 'wdth' 100, 'ROND' 100, 'GRAD' 0, 'opsz' 144, 'slnt' 0",
                PixelClockRomTextAnimatorRuntime.quantizeVariation(101.2f, 144f));
        assertEquals("'wght' 275, 'wdth' 100, 'ROND' 100, 'GRAD' 0, 'opsz' 120, 'slnt' 0",
                PixelClockRomTextAnimatorRuntime.quantizeVariation(274.8f, 120.1f));
        assertEquals("'wght' 450, 'wdth' 100, 'ROND' 100, 'GRAD' 0, 'opsz' 96, 'slnt' 0",
                PixelClockRomTextAnimatorRuntime.quantizeVariation(450f, 96f));
    }

    @Test
    public void interpolatesArgbEndpointsAndMidpoint() {
        assertEquals(0xFF000000, PixelClockRomTextAnimatorRuntime.interpolateArgb(
                0xFF000000, 0xFFFFFFFF, 0f));
        assertEquals(0xFFFFFFFF, PixelClockRomTextAnimatorRuntime.interpolateArgb(
                0xFF000000, 0xFFFFFFFF, 1f));
        assertEquals(0xFF808080, PixelClockRomTextAnimatorRuntime.interpolateArgb(
                0xFF000000, 0xFFFFFFFF, 0.5f));
    }

    @Test
    public void supportsCustomClockWidthWithAodCondensationAndRoundnessAxes() {
        assertEquals("'wght' 500, 'wdth' 85, 'ROND' 40, 'GRAD' 0, 'opsz' 144, 'slnt' 0",
                PixelClockFontPolicy.variationFor(
                        PixelClockPresentationModel.Scene.LARGE, false, 85f, 40f));
        assertEquals("'wght' 200, 'wdth' 102, 'ROND' 0, 'GRAD' 0, 'opsz' 96, 'slnt' 0",
                PixelClockFontPolicy.variationFor(
                        PixelClockPresentationModel.Scene.SMALL, true, 120f, 0f));
        assertEquals("'wght' 300, 'wdth' 90, 'ROND' 50, 'GRAD' 0, 'opsz' 120, 'slnt' 0",
                PixelClockRomTextAnimatorRuntime.quantizeVariation(301f, 120f, 90f, 50f));
    }

    @Test
    public void packsQuantizedVariationKeysAndSnapsSelfContainedMorphSteps() {
        long keyA = PixelClockRomTextAnimatorRuntime.packQuantizedVariationKey(
                201.1f, 144f, 85.2f, 100f);
        long keyB = PixelClockRomTextAnimatorRuntime.packQuantizedVariationKey(
                199.2f, 143.1f, 84.8f, 99.7f);
        long keyDifferentWeight = PixelClockRomTextAnimatorRuntime.packQuantizedVariationKey(
                205f, 144f, 85f, 100f);
        assertEquals(keyA, keyB);
        org.junit.Assert.assertNotEquals(keyA, keyDifferentWeight);

        assertEquals(0f, PixelClockRomTextAnimatorRuntime.snapMorphStepFraction(-0.2f), 0.0001f);
        assertEquals(1f, PixelClockRomTextAnimatorRuntime.snapMorphStepFraction(1.4f), 0.0001f);
        assertEquals(0.5f, PixelClockRomTextAnimatorRuntime.snapMorphStepFraction(0.502f), 0.0001f);
        assertEquals(12f / PixelClockRomTextAnimatorRuntime.SELF_CONTAINED_MORPH_STEPS,
                PixelClockRomTextAnimatorRuntime.snapMorphStepFraction(0.5f), 0.0001f);
    }
}
