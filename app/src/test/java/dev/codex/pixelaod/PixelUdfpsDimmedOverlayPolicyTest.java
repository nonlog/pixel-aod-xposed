package dev.codex.pixelaod;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class PixelUdfpsDimmedOverlayPolicyTest {
    @Test
    public void lockscreenWithDimLayerAlwaysUsesOverlayWhenVisibleAndIdle() {
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, true, false, false, false, true, 0.38f));
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, false, false, false, true, 0.38f));
    }

    @Test
    public void preDozeAodTransitionHoldsOverlayWhileDimLayerVisible() {
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, true, true, false, false, true, 0.2f));
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, true, true, true, false, true, 0.2f));
    }

    @Test
    public void postDimLayerGapHoldsOverlayUntilPrimaryAlphaLeavesPreDozeFloor() {
        assertTrue(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, true, false, false, true, 0.2f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, true, false, false, true, 0.8f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, true, true, false, true, 0.2f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, false, true, true, false, true, 0.8f));
    }

    @Test
    public void touchDownHiddenIconOrNoDimLayerImmediatelyDisablesOverlay() {
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, true, false, false, true, true, 0.38f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, true, true, false, true, true, 0.2f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                true, true, true, false, false, false, 0.2f));
        assertFalse(PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                false, false, false, false, false, true, 0.38f));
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
}
