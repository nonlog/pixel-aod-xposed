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
     * transition while the display is still in STATE_ON (not yet STATE_DOZE/DOZE_SUSPEND).
     *
     * <p>Note: On OnePlus 12, the instant Display transitions to STATE_DOZE/DOZE_SUSPEND,
     * SurfaceFlinger destroys {@code OnScreenFingerprintDimLayer} AND OPlus HWC elevates
     * {@code VRI[NotificationShade]} from z=2 to z=1090519041 (0x41000001), immediately occluding
     * {@code PixelUdfpsDimmedIcon} (z=3). Ownership therefore MUST hand off immediately to
     * {@code OnScreenFingerprintIcon} (z=1090519090, above NotificationShade) as soon as
     * {@code displayInDoze} becomes true — paired with proactive primary alpha promotion from
     * ColorOS's pre-DOZE 0.2 floor to 0.8 so there is zero occlusion gap and zero dim flash.</p>
     */
    static boolean shouldUseDimmedOverlay(
            boolean hasDimLayer,
            boolean displayInDoze,
            boolean aod,
            boolean liveTouchDown,
            boolean primaryIconVisible,
            float primaryViewAlpha) {
        return shouldUseDimmedOverlay(hasDimLayer, displayInDoze, aod, false,
                liveTouchDown, primaryIconVisible, primaryViewAlpha);
    }

    static boolean shouldUseDimmedOverlay(
            boolean hasDimLayer,
            boolean displayInDoze,
            boolean aod,
            boolean interactiveOrWaking,
            boolean liveTouchDown,
            boolean primaryIconVisible,
            float primaryViewAlpha) {
        return shouldUseDimmedOverlay(hasDimLayer, displayInDoze, aod, interactiveOrWaking,
                liveTouchDown, primaryIconVisible, primaryViewAlpha, true);
    }

    static boolean shouldUseDimmedOverlay(
            boolean hasDimLayer,
            boolean displayInDoze,
            boolean aod,
            boolean interactiveOrWaking,
            boolean liveTouchDown,
            boolean primaryIconVisible,
            float primaryViewAlpha,
            boolean fromInteractiveLockscreen) {
        if (!hasDimLayer || liveTouchDown || !primaryIconVisible) {
            return false;
        }
        if (!aod || interactiveOrWaking) {
            return true;
        }
        // On 2001 non-lockscreen sleep, NotificationShade covers z=3 before Display.STATE_DOZE
        // arrives; render directly on the primary AOD carrier (z=1090519090) so the icon never
        // appears, gets occluded by NotificationShade, and reappears on DOZE entry.
        if (!fromInteractiveLockscreen) {
            return false;
        }
        return !displayInDoze;
    }

    static boolean shouldSuppressPrimaryDrawable(
            boolean hasDimLayer,
            boolean wantDimmedOverlay,
            boolean liveTouchDown) {
        return hasDimLayer && wantDimmedOverlay && !liveTouchDown;
    }

    static boolean shouldPromotePrimaryAlphaOnDozeHandoff(
            boolean displayInDoze,
            boolean aod,
            boolean liveTouchDown,
            boolean primaryIconVisible,
            float primaryViewAlpha) {
        return shouldPromotePrimaryAlphaOnDozeHandoff(displayInDoze, aod, false,
                liveTouchDown, primaryIconVisible, primaryViewAlpha);
    }

    static boolean shouldPromotePrimaryAlphaOnDozeHandoff(
            boolean displayInDoze,
            boolean aod,
            boolean interactiveOrWaking,
            boolean liveTouchDown,
            boolean primaryIconVisible,
            float primaryViewAlpha) {
        return displayInDoze
                && aod
                && !interactiveOrWaking
                && !liveTouchDown
                && primaryIconVisible
                && Float.isFinite(primaryViewAlpha)
                && primaryViewAlpha > 0f
                && primaryViewAlpha <= PRE_DOZE_PRIMARY_ALPHA_CEILING;
    }

    /**
     * Promotes late pre-DOZE 0.2 brightnessAlpha writes up to steady AOD 0.8 once the hardware
     * display is already in STATE_DOZE/DOZE_SUSPEND, preventing a post-handoff brightness dip.
     */
    static float resolvePrimaryDozeAlpha(
            boolean displayInDoze,
            boolean interactive,
            boolean liveTouchDown,
            float requestedAlpha) {
        if (displayInDoze
                && !interactive
                && !liveTouchDown
                && Float.isFinite(requestedAlpha)
                && requestedAlpha > 0f
                && requestedAlpha <= PRE_DOZE_PRIMARY_ALPHA_CEILING) {
            return AOD_OVERLAY_ALPHA;
        }
        return requestedAlpha;
    }

    /**
     * Computes the target alpha when releasing a pre-DOZE alpha clamp. Never lowers an icon that
     * has already reached a higher steady alpha (e.g. 0.8 -> 0.2 regression when a stale pre-DOZE
     * 0.2 pending value is released after onScreenTurnedOff already applied 0.8).
     */
    static float resolveClampedReleaseAlpha(
            float pendingAlpha,
            float currentViewAlpha,
            boolean displayInDoze,
            boolean liveTouchDown) {
        if (!Float.isFinite(pendingAlpha) || pendingAlpha <= 0f) {
            return Float.NaN;
        }
        float target = resolvePrimaryDozeAlpha(displayInDoze, false, liveTouchDown, pendingAlpha);
        if (Float.isFinite(currentViewAlpha) && currentViewAlpha >= target - 0.001f) {
            return Float.NaN;
        }
        return target;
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
