package dev.codex.pixelaod;

/**
 * Pure policy for bridging keyguard notification visibility and alpha when pulling down Shade /
 * Control Center from the PIN bouncer (or collapsing back).
 *
 * <p>On ColorOS 17, {@code PRIMARY_BOUNCER} sets {@code mMaxAlphaForKeyguard = 0f} (via
 * {@code OplusNotificationContainerExImpl} + {@code OplusPanelKeyguardAnimControllerImpl}) and
 * {@code setMaxAllowedKeyguardNotifications(0)}. When Shade or Control Center is pulled down over
 * the bouncer, {@code NotificationStackScrim} / {@code ShadeBackdrop} begins painting frosted blur
 * around {@code shadeExpansion > 0.24f && qsExpansion < 0.42f}, while {@code mMaxAlphaForKeyguard}
 * stays {@code 0f} for 150-350 ms until {@code PRIMARY_BOUNCER -> LOCKSCREEN} completes. Raising a
 * bounded keyguard alpha floor along {@code shadeRamp * (1 - qs)^2} solely while interactive and
 * AOD-idle reveals notification cards on frame 1 in sync with the frosted scrim without affecting
 * normal lockscreen-to-bouncer or lockscreen-to-AOD transitions.</p>
 */
final class LockscreenBouncerShadeNotificationPolicy {
    static final int STATUS_BAR_STATE_KEYGUARD = 1;
    static final int STATUS_BAR_STATE_SHADE_LOCKED = 2;
    static final float MIN_SHADE_EXPANSION_FOR_MAX_NOTIFICATIONS = 0.02f;
    static final float SHADE_ALPHA_RAMP_START = 0.06f;
    static final float SHADE_ALPHA_RAMP_SPAN = 0.18f;
    static final float FULL_QS_HIDE_THRESHOLD = 0.995f;
    static final int DEFAULT_FALLBACK_MAX_NOTIFICATIONS = 6;

    private LockscreenBouncerShadeNotificationPolicy() {
    }

    /**
     * Resolves actual Shade/QS pull-down progress without treating the resting Keyguard panel's
     * {@code mShadeExpandedFraction == 1.0f} as an active shade pull on {@code PRIMARY_BOUNCER}.
     */
    static float resolveEffectiveShadePullFraction(
            int barState,
            boolean dozing,
            float rawShadeExpandedFraction,
            float lockscreenShadeDragProgress,
            float transitioningToFullShadeProgress) {
        if (dozing) {
            return 0f;
        }
        float drag = clamp01(lockscreenShadeDragProgress);
        float transition = clamp01(transitioningToFullShadeProgress);
        if (barState == STATUS_BAR_STATE_KEYGUARD) {
            return Math.max(drag, transition);
        }
        if (barState == STATUS_BAR_STATE_SHADE_LOCKED) {
            return Math.max(clamp01(rawShadeExpandedFraction), transition);
        }
        return 0f;
    }

    static boolean isEligibleInteractiveBouncerShade(
            boolean moduleEnabled,
            boolean deviceInteractive,
            boolean dozing,
            boolean aodTransitionIdle,
            boolean bouncerContextActive,
            int barState,
            float shadeExpansionFraction) {
        if (!moduleEnabled || !deviceInteractive || dozing || !aodTransitionIdle) {
            return false;
        }
        if (!bouncerContextActive) {
            return false;
        }
        if (barState != STATUS_BAR_STATE_KEYGUARD && barState != STATUS_BAR_STATE_SHADE_LOCKED) {
            return false;
        }
        return Float.isFinite(shadeExpansionFraction)
                && shadeExpansionFraction > MIN_SHADE_EXPANSION_FOR_MAX_NOTIFICATIONS;
    }

    static float computeAlphaFloor(float shadeExpansionFraction, float qsExpansionFraction) {
        if (!Float.isFinite(shadeExpansionFraction) || !Float.isFinite(qsExpansionFraction)) {
            return 0f;
        }
        float shade = clamp01(shadeExpansionFraction);
        float qs = clamp01(qsExpansionFraction);
        if (shade <= SHADE_ALPHA_RAMP_START || qs >= FULL_QS_HIDE_THRESHOLD) {
            return 0f;
        }
        float shadeRamp = clamp01((shade - SHADE_ALPHA_RAMP_START) / SHADE_ALPHA_RAMP_SPAN);
        float oneMinusQs = 1f - qs;
        float qsCurve = oneMinusQs * oneMinusQs;
        return clamp01(shadeRamp * qsCurve);
    }

    static boolean shouldOverrideZeroMaxNotifications(
            boolean eligibleInteractiveBouncerShade,
            int requestedMaxNotifications) {
        return eligibleInteractiveBouncerShade && requestedMaxNotifications == 0;
    }

    static int resolveRestoredMaxNotifications(int lastPositiveKeyguardMaxNotifications) {
        return lastPositiveKeyguardMaxNotifications > 0
                ? lastPositiveKeyguardMaxNotifications
                : DEFAULT_FALLBACK_MAX_NOTIFICATIONS;
    }

    static float clamp01(float value) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, value));
    }
}
