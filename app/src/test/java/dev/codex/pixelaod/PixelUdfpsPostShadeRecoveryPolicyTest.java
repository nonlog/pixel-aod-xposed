package dev.codex.pixelaod;

import android.view.View;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class PixelUdfpsPostShadeRecoveryPolicyTest {
    @Test
    public void restingInteractiveKeyguardRequiresCollapsedShadeAndQs() {
        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.isRestingInteractiveKeyguard(
                true, true, false, false,
                true, false, false, false,
                1, false, 0.0f, 0.0f));

        // Rejects AOD, non-interactive, waking from doze, bouncer, occluded, or unlocked shade.
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.isRestingInteractiveKeyguard(
                true, false, false, false,
                true, false, false, false,
                1, false, 0.0f, 0.0f));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.isRestingInteractiveKeyguard(
                true, true, true, false,
                true, false, false, false,
                1, false, 0.0f, 0.0f));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.isRestingInteractiveKeyguard(
                true, true, false, true,
                true, false, false, false,
                1, false, 0.0f, 0.0f));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.isRestingInteractiveKeyguard(
                true, true, false, false,
                true, false, false, true,
                1, false, 0.0f, 0.0f));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.isRestingInteractiveKeyguard(
                true, true, false, false,
                true, false, false, false,
                2, false, 0.0f, 0.0f));

        // Rejects partially expanded shade or QS tail (> 0.01f).
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.isRestingInteractiveKeyguard(
                true, true, false, false,
                true, false, false, false,
                1, false, 0.08f, 0.0f));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.isRestingInteractiveKeyguard(
                true, true, false, false,
                true, false, false, false,
                1, false, 0.0f, 0.05f));
    }

    @Test
    public void recoversWhenFpAuthRunningOnKeyguardWithPrimaryOrPressedCarrierHidden() {
        // Both carriers GONE after showUdfpsOverlay(4) hit isFpClientStop() race.
        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.shouldRecoverKeyguardFpOverlayVisibility(
                true, true, false, View.GONE, View.GONE, true));
        // Carriers stuck INVISIBLE after locked-QS suppressor raced collapse tail.
        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.shouldRecoverKeyguardFpOverlayVisibility(
                true, true, false, View.INVISIBLE, View.INVISIBLE, true));
        // Primary visible but pressed HBM/HDR carrier still GONE/INVISIBLE.
        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.shouldRecoverKeyguardFpOverlayVisibility(
                true, true, false, View.VISIBLE, View.GONE, true));

        // Healthy state: both carriers already VISIBLE -> no redundant fpIconShow(4).
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldRecoverKeyguardFpOverlayVisibility(
                true, true, false, View.VISIBLE, View.VISIBLE, true));

        // Never forces overlay if fingerprint detection is stopped or client is not registered.
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldRecoverKeyguardFpOverlayVisibility(
                true, false, false, View.GONE, View.GONE, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldRecoverKeyguardFpOverlayVisibility(
                true, true, true, View.GONE, View.GONE, true));
    }

    @Test
    public void clearsStaleHelperQsFlagAndResyncsPrimarySurfaceOnlyWhenReady() {
        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.shouldClearStaleHelperQsExpanded(true, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldClearStaleHelperQsExpanded(true, false));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldClearStaleHelperQsExpanded(false, true));

        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.shouldResyncPrimarySurfaceVisibility(
                true, true, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldResyncPrimarySurfaceVisibility(
                false, true, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldResyncPrimarySurfaceVisibility(
                true, false, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldResyncPrimarySurfaceVisibility(
                true, true, false));
    }

    @Test
    public void resyncsDroppedRapidUnlockShowForBothPrimaryAndPressedLayersOnly() {
        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.isUdfpsRapidUnlockLayer(
                "OnScreenFingerprintIcon"));
        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.isUdfpsRapidUnlockLayer(
                "OnScreenFingerprintPressedIcon"));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.isUdfpsRapidUnlockLayer(
                "NotificationShade"));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.isUdfpsRapidUnlockLayer(null));

        assertEquals("fpComposed",
                PixelUdfpsPostShadeRecoveryPolicy.rapidUnlockComposedFieldName(
                        "OnScreenFingerprintIcon"));
        assertEquals("fppComposed",
                PixelUdfpsPostShadeRecoveryPolicy.rapidUnlockComposedFieldName(
                        "OnScreenFingerprintPressedIcon"));
        assertNull(PixelUdfpsPostShadeRecoveryPolicy.rapidUnlockComposedFieldName(
                "NotificationShade"));

        // Exact ColorOS 17 post-QS collapse race: want show while surface is still NO_SURFACE.
        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.shouldResyncDroppedRapidUnlockShow(
                "OnScreenFingerprintPressedIcon", true, false));
        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.shouldResyncDroppedRapidUnlockShow(
                "OnScreenFingerprintIcon", true, false));

        // Do not schedule resync when surface was already valid, when hiding, or for shade layer.
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldResyncDroppedRapidUnlockShow(
                "OnScreenFingerprintPressedIcon", true, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldResyncDroppedRapidUnlockShow(
                "OnScreenFingerprintPressedIcon", false, false));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldResyncDroppedRapidUnlockShow(
                "NotificationShade", true, false));
    }

    @Test
    public void ensuresRestingSurfaceVisibilityEvenWhenViewsAlreadyVisible() {
        assertTrue(PixelUdfpsPostShadeRecoveryPolicy.shouldEnsureRestingSurfaceVisibility(
                true, true, false, View.VISIBLE, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldEnsureRestingSurfaceVisibility(
                false, true, false, View.VISIBLE, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldEnsureRestingSurfaceVisibility(
                true, false, false, View.VISIBLE, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldEnsureRestingSurfaceVisibility(
                true, true, true, View.VISIBLE, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldEnsureRestingSurfaceVisibility(
                true, true, false, View.GONE, true));
        assertFalse(PixelUdfpsPostShadeRecoveryPolicy.shouldEnsureRestingSurfaceVisibility(
                true, true, false, View.VISIBLE, false));
    }
}
