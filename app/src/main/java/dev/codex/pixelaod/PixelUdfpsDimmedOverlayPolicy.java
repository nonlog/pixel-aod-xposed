package dev.codex.pixelaod;

/**
 * Pure policy governing when the below-DimLayer Pixel UDFPS overlay owns rendering on global-HBM
 * DimLayer devices (e.g. OnePlus 12) and how it hands off cleanly to the primary AOD carrier.
 */
final class PixelUdfpsDimmedOverlayPolicy {
    static final float LOCKSCREEN_OVERLAY_ALPHA = 1.0f;
    static final float AOD_OVERLAY_ALPHA = 0.8f;
    static final float PRE_DOZE_PRIMARY_ALPHA_CEILING = 0.25f;

    private PixelUdfpsDimmedOverlayPolicy() {
    }

    /**
     * Keeps the below-DimLayer overlay active on lockscreen AND during the pre-DOZE AOD
     * transition while OnScreenFingerprintDimLayer is still visible or while the primary
     * OnScreenFingerprintIcon is still held at ColorOS's 0.2 pre-DOZE transition alpha.
     *
     * <p>Holding the overlay through the STATE_ON -> DOZE transition lets the lockscreen filled
     * circle morph smoothly in-place into the white dashed AOD outline below DimLayer and hands
     * off to the primary carrier only after DimLayer is gone and steady DOZE alpha (0.8) has
     * landed, eliminating the cross-window hard-cut race and 0.2 -> 0.8 brightness jump.</p>
     */
    static boolean shouldUseDimmedOverlay(
            boolean hasDimLayer,
            boolean dimLayerVisible,
            boolean aod,
            boolean onDozeState,
            boolean liveTouchDown,
            boolean primaryIconVisible,
            float primaryViewAlpha) {
        if (!hasDimLayer || liveTouchDown || !primaryIconVisible) {
            return false;
        }
        if (!aod) {
            return true;
        }
        if (dimLayerVisible) {
            return true;
        }
        return !onDozeState
                && Float.isFinite(primaryViewAlpha)
                && primaryViewAlpha <= PRE_DOZE_PRIMARY_ALPHA_CEILING;
    }

    /**
     * When handing off from the below-DimLayer overlay back to the primary carrier on steady DOZE
     * entry, defer hiding the overlay by one animation frame so the primary carrier commits its
     * identical white dashed outline first (zero blank frame). On touch, hide, or lockscreen,
     * hide immediately.
     */
    static boolean shouldDeferOverlayHideForAodHandoff(
            boolean aod,
            boolean liveTouchDown,
            boolean primaryIconVisible) {
        return aod && !liveTouchDown && primaryIconVisible;
    }

    static float overlayTargetAlpha(boolean outlineOnly) {
        return outlineOnly ? AOD_OVERLAY_ALPHA : LOCKSCREEN_OVERLAY_ALPHA;
    }
}
