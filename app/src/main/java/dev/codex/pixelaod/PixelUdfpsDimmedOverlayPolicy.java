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
     * transition while the display is still in STATE_ON (not yet STATE_DOZE/DOZE_SUSPEND) or
     * while the primary OnScreenFingerprintIcon is still held at ColorOS's 0.2 pre-DOZE floor.
     *
     * <p>Note: On OnePlus 12, OnScreenFingerprintDimLayer keeps View.VISIBLE (0x0) even in
     * DOZE_SUSPEND while SurfaceFlinger destroys its output layer on ON->DOZE, and
     * OnScreenFingerprintUiMech.onDozeState flips early at onDreamingStart before Display enters
     * STATE_DOZE. Using the real Display DOZE state plus primary steady alpha (> 0.25) ensures
     * the overlay stays alive across ON->DOZE and hands off reliably once steady DOZE lands.</p>
     */
    static boolean shouldUseDimmedOverlay(
            boolean hasDimLayer,
            boolean displayInDoze,
            boolean aod,
            boolean liveTouchDown,
            boolean primaryIconVisible,
            float primaryViewAlpha) {
        if (!hasDimLayer || liveTouchDown || !primaryIconVisible) {
            return false;
        }
        if (!aod) {
            return true;
        }
        if (!displayInDoze) {
            return true;
        }
        return Float.isFinite(primaryViewAlpha)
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

    static float normalLayerAlphaFactor(float outlineProgress) {
        return clampUnit(1f - clampUnit(outlineProgress) * 1.15f);
    }

    static float dashedLayerAlphaFactor(float outlineProgress) {
        return clampUnit(clampUnit(outlineProgress) * 1.25f);
    }

    private static float clampUnit(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
