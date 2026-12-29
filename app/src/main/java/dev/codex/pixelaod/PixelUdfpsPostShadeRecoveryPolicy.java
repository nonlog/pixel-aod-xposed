package dev.codex.pixelaod;

import android.view.View;

/**
 * Pure decision policy for recovering lockscreen UDFPS overlay visibility after Control Center /
 * Locked Shade collapses on ColorOS 17.
 *
 * <p>On ColorOS 17, {@code OplusBiometricAuthController$showUdfpsOverlay$1} drops
 * {@code fpIconShow(4, false)} whenever {@code showUdfpsOverlay(4)} runs 1-5 ms before
 * {@code OplusFingerprintService} updates {@code authRegisteredResult != -1}
 * ({@code isFpClientStop() == true}), and {@code ColorOSNative}'s locked-QS suppressor can also
 * rewrite {@code setVisibility(VISIBLE)} to {@code INVISIBLE} during the collapse tail before
 * invoking {@code KeyguardFpUnlockHelper.notifyShowFp()} (which only calls AOD-scoped
 * {@code notifyShowAodIcon()}). Either race leaves {@code FingerprintAuthenticationClient} running
 * with {@code OnScreenFingerprintIcon} / {@code OnScreenFingerprintPressedIcon} stuck hidden
 * ({@code NO_SURFACE}), tearing down {@code OplusOutputLayer} HBM and causing touches to fail with
 * {@code FINGERPRINT_ACQUIRED_TOO_FAST}.</p>
 */
final class PixelUdfpsPostShadeRecoveryPolicy {
    static final int STATUS_BAR_STATE_KEYGUARD = 1;
    static final float COLLAPSED_EXPANSION_EPSILON = 0.01f;

    private PixelUdfpsPostShadeRecoveryPolicy() {
    }

    static boolean isRestingInteractiveKeyguard(
            boolean moduleEnabled,
            boolean deviceInteractive,
            boolean aodActive,
            boolean wakingFromDoze,
            boolean keyguardShowing,
            boolean keyguardGoingAway,
            boolean keyguardOccluded,
            boolean primaryBouncerShowing,
            int statusBarState,
            boolean qsExpanded,
            float shadeExpansionFraction,
            float qsExpansionFraction) {
        if (!moduleEnabled || !deviceInteractive || aodActive || wakingFromDoze) {
            return false;
        }
        if (!keyguardShowing || keyguardGoingAway || keyguardOccluded || primaryBouncerShowing) {
            return false;
        }
        if (statusBarState != STATUS_BAR_STATE_KEYGUARD || qsExpanded) {
            return false;
        }
        if (Float.isFinite(shadeExpansionFraction)
                && shadeExpansionFraction > COLLAPSED_EXPANSION_EPSILON) {
            return false;
        }
        if (Float.isFinite(qsExpansionFraction)
                && qsExpansionFraction > COLLAPSED_EXPANSION_EPSILON) {
            return false;
        }
        return true;
    }

    static boolean shouldClearStaleHelperQsExpanded(
            boolean restingInteractiveKeyguard,
            boolean helperQsExpanded) {
        return restingInteractiveKeyguard && helperQsExpanded;
    }

    static boolean shouldRecoverKeyguardFpOverlayVisibility(
            boolean restingInteractiveKeyguard,
            boolean fingerprintDetectionRunning,
            boolean fpClientStopped,
            int primaryIconVisibility,
            int pressedIconVisibility,
            boolean hasPressedIcon) {
        if (!restingInteractiveKeyguard || !fingerprintDetectionRunning || fpClientStopped) {
            return false;
        }
        if (primaryIconVisibility != View.VISIBLE) {
            return true;
        }
        return hasPressedIcon && pressedIconVisibility != View.VISIBLE;
    }

    static boolean shouldResyncPrimarySurfaceVisibility(
            boolean primaryIconVisible,
            boolean surfaceValid,
            boolean rapidUnlockFpComposed) {
        return primaryIconVisible && surfaceValid && rapidUnlockFpComposed;
    }
}
