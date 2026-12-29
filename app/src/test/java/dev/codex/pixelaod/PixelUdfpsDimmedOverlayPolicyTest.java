package dev.codex.pixelaod;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class PixelUdfpsDimmedOverlayPolicyTest {
    @Test
    public void lockscreenWithDimLayerAlwaysUsesOverlayWhenVisibleAndIdle() {
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, false, false, true, 0.38f));
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, true, false, false, true, 0.38f));
    }

    @Test
    public void preDozeAodTransitionHoldsOverlayWhileDisplayStillOn() {
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, true, false, true, 0.177f));
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, true, false, true, 0.8f));
    }

    @Test
    public void inDozeImmediatelyHandsOffToPrimaryAboveNotificationShade() {
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, true, true, false, true, 0.2f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, true, true, false, true, 0.8f));
    }

    @Test
    public void promotesPreDozeFloorAlphaOnImmediateDozeHandoff() {
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                true, true, false, true, 0.2f));
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                true, true, false, true, 0.15f));
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                true, true, false, true, 0.45f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                true, true, false, true, 0.8f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                true, true, false, true, 0.0f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                false, true, false, true, 0.2f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                true, false, false, true, 0.2f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                true, true, true, true, 0.2f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                true, true, false, false, 0.2f));
    }

    @Test
    public void resolvesLatePreDozeAlphaWritesAndNeverDowngradesReleasedAlpha() {
        assertEquals(0.8f, PixelUdfpsDimmedOverlayPolicy.resolvePrimaryDozeAlpha(
                true, false, false, 0.2f), 0.0001f);
        assertEquals(0.8f, PixelUdfpsDimmedOverlayPolicy.resolvePrimaryDozeAlpha(
                true, false, false, 0.45f), 0.0001f);
        assertEquals(0.8f, PixelUdfpsDimmedOverlayPolicy.resolvePrimaryDozeAlpha(
                true, false, false, 0.8f), 0.0001f);
        assertEquals(0.0f, PixelUdfpsDimmedOverlayPolicy.resolvePrimaryDozeAlpha(
                true, false, false, 0.0f), 0.0001f);
        assertEquals(0.2f, PixelUdfpsDimmedOverlayPolicy.resolvePrimaryDozeAlpha(
                false, false, false, 0.2f), 0.0001f);
        assertEquals(0.2f, PixelUdfpsDimmedOverlayPolicy.resolvePrimaryDozeAlpha(
                true, true, false, 0.2f), 0.0001f);
        assertEquals(0.2f, PixelUdfpsDimmedOverlayPolicy.resolvePrimaryDozeAlpha(
                true, false, true, 0.2f), 0.0001f);

        assertTrue(Float.isNaN(PixelUdfpsDimmedOverlayPolicy.resolveClampedReleaseAlpha(
                0.2f, 0.8f, true, false)));
        assertEquals(0.8f, PixelUdfpsDimmedOverlayPolicy.resolveClampedReleaseAlpha(
                0.2f, 0.15f, true, false), 0.0001f);
        assertEquals(0.8f, PixelUdfpsDimmedOverlayPolicy.resolveClampedReleaseAlpha(
                0.8f, 0.2f, true, false), 0.0001f);
        assertTrue(Float.isNaN(PixelUdfpsDimmedOverlayPolicy.resolveClampedReleaseAlpha(
                0.2f, 0.2f, false, false)));
    }

    @Test
    public void touchDownHiddenIconOrNoDimLayerImmediatelyDisablesOverlay() {
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, false, true, true, 0.38f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, true, true, true, 0.2f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, true, false, false, 0.2f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                false, false, false, false, true, 0.38f));
    }

    @Test
    public void deferHideOnlyForIdleVisibleAodHandoff() {
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldDeferOverlayHideForAodHandoff(
                true, false, true));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldDeferOverlayHideForAodHandoff(
                true, true, true));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldDeferOverlayHideForAodHandoff(
                true, false, false));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldDeferOverlayHideForAodHandoff(
                false, false, true));
    }

    @Test
    public void overlayTargetAlphaMatchesSteadyPrimaryCarriers() {
        assertEquals(1.0f, PixelUdfpsDimmedOverlayPolicy.overlayTargetAlpha(false), 0.0001f);
        assertEquals(0.8f, PixelUdfpsDimmedOverlayPolicy.overlayTargetAlpha(true), 0.0001f);
    }

    @Test
    public void drawableMorphCurveClearsDiscEarlyAndAvoidsMidTransitionDip() {
        assertEquals(1.0f, PixelUdfpsDimmedOverlayPolicy.normalLayerAlphaFactor(0.0f), 0.0001f);
        assertEquals(0.0f, PixelUdfpsDimmedOverlayPolicy.dashedLayerAlphaFactor(0.0f), 0.0001f);
        assertEquals(0.0f, PixelUdfpsDimmedOverlayPolicy.normalLayerAlphaFactor(0.90f), 0.0001f);
        assertEquals(1.0f, PixelUdfpsDimmedOverlayPolicy.dashedLayerAlphaFactor(0.80f), 0.0001f);
        for (int i = 0; i <= 20; i++) {
            float p = i / 20f;
            float sum = PixelUdfpsDimmedOverlayPolicy.normalLayerAlphaFactor(p)
                    + PixelUdfpsDimmedOverlayPolicy.dashedLayerAlphaFactor(p);
            assertTrue("mid-morph alpha sum dipped at p=" + p + " sum=" + sum, sum >= 0.999f);
        }
    }

    @Test
    public void wakingFromDozeImmediatelyHandsBackToDimmedOverlayAndBlocksAlphaPromotion() {
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, true, true, true, false, true, 0.8f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                true, true, true, false, true, 0.2f));
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldSuppressPrimaryDrawable(
                true, true, false));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldSuppressPrimaryDrawable(
                true, true, true));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldSuppressPrimaryDrawable(
                false, true, false));
    }
}
