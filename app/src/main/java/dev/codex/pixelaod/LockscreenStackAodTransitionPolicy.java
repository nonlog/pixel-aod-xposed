package dev.codex.pixelaod;

/**
 * Pure choreography and state rules for synchronizing {@code NotificationStackScrollLayout}
 * visibility/alpha with Lockscreen <-> AOD transitions and external per-card
 * {@code BackgroundBlurDrawable} draw-time opacity contracts.
 *
 * <p>On sleep, matching {@code main v0.1.82}, notification cards do not linger or fade out over
 * the darkening wallpaper: the stack drops immediately to {@link #BLUR_RELEASE_DRAW_ALPHA} for one
 * frame so {@code Card.drawInRow} executes {@code releaseCardBlur()}, then commits
 * {@code AOD_HIDDEN} ({@code INVISIBLE}, {@code alpha=0}) on the next frame.
 *
 * <p>On wake, the stack stays hidden in {@code WAKE_HOLD} until the display is actually
 * {@code STATE_ON}, biometric auth overlay is inactive, and no finger is down on the UDFPS sensor,
 * then fades in smoothly after the wallpaper head start.
 */
final class LockscreenStackAodTransitionPolicy {
    enum Mode {
        IDLE,
        SLEEP_BLUR_RELEASE,
        AOD_HIDDEN,
        WAKE_HOLD,
        WAKE_FADING
    }

    static final long SLEEP_BLUR_RELEASE_SAFETY_MILLIS = 50L;

    static final long WAKE_WALLPAPER_HEAD_START_MILLIS = 55L;
    static final long WAKE_FROM_SCREEN_OFF_HEAD_START_MILLIS = 180L;
    static final long WAKE_HOLD_MAX_WAIT_MILLIS = 205L;
    static final long WAKE_FROM_SCREEN_OFF_MAX_WAIT_MILLIS = 340L;
    static final long WAKE_FADE_DURATION_MILLIS = 280L;
    static final long WAKE_RAPID_REVERSE_DURATION_MILLIS = 120L;
    static final long WAKE_SAFETY_RESTORE_MILLIS = 700L;
    static final long DIRECT_GONE_RESTORE_DELAY_MILLIS = 320L;

    static final float BLUR_RELEASE_DRAW_ALPHA = 0.008f;
    static final float WAKE_START_ALPHA = 0.015f;
    static final float LEAVING_AMBIENT_IMMEDIATE_REVEAL_PROGRESS = 0.16f;
    static final float OFF_TO_LOCKSCREEN_IMMEDIATE_REVEAL_PROGRESS = 0.30f;

    private LockscreenStackAodTransitionPolicy() {
    }

    static boolean shouldRunBlurReleaseFrameOnSleep(
            boolean moduleEnabled,
            boolean customAodEnabled,
            boolean fromLockscreen,
            boolean stackVisibleAndShown) {
        return moduleEnabled && customAodEnabled && fromLockscreen && stackVisibleAndShown;
    }

    static boolean shouldHideImmediatelyOnSleep(
            boolean moduleEnabled,
            boolean customAodEnabled,
            boolean fromLockscreen,
            boolean stackVisibleAndShown) {
        return moduleEnabled && customAodEnabled && (!fromLockscreen || !stackVisibleAndShown);
    }

    static boolean shouldHoldOnWakeStart(
            Mode currentMode,
            boolean aodSessionActiveOrSettled) {
        if (currentMode == Mode.AOD_HIDDEN || currentMode == Mode.WAKE_HOLD) {
            return true;
        }
        if (currentMode == Mode.SLEEP_BLUR_RELEASE) {
            return aodSessionActiveOrSettled;
        }
        return false;
    }

    static boolean shouldDeferWakeReveal(
            boolean biometricAuthUiActive,
            boolean fpTouchDown,
            boolean displayOn) {
        return biometricAuthUiActive || fpTouchDown || !displayOn;
    }

    static boolean canRevealWakeFromHold(
            Mode currentMode,
            boolean directGoneActive,
            boolean biometricAuthUiActive,
            boolean fpTouchDown,
            boolean displayOn,
            boolean interactive) {
        if (currentMode != Mode.WAKE_HOLD || directGoneActive) {
            return false;
        }
        if (!interactive) {
            return false;
        }
        return !shouldDeferWakeReveal(biometricAuthUiActive, fpTouchDown, displayOn);
    }

    static boolean shouldRehideToAodOnWakeSafetyTimeout(
            boolean directGoneActive,
            boolean biometricAuthUiActive,
            boolean fpTouchDown,
            boolean displayOn,
            boolean interactive) {
        if (directGoneActive) {
            return false;
        }
        if (biometricAuthUiActive || fpTouchDown) {
            return false;
        }
        return !displayOn || !interactive;
    }

    static boolean shouldRestoreIdleOnWakeSafetyTimeout(
            boolean directGoneActive,
            boolean biometricAuthUiActive,
            boolean fpTouchDown,
            boolean displayOn,
            boolean interactive) {
        if (directGoneActive) {
            return true;
        }
        return !biometricAuthUiActive && !fpTouchDown && displayOn && interactive;
    }

    static boolean shouldTriggerWakeRevealFromTransition(
            Mode currentMode,
            boolean directGoneActive,
            NativeDozeTransitionProgressAdapter.Direction direction,
            float transitionProgress,
            String phaseName,
            boolean biometricAuthUiActive,
            boolean fpTouchDown,
            boolean displayOn) {
        if (currentMode != Mode.WAKE_HOLD || directGoneActive) {
            return false;
        }
        if (shouldDeferWakeReveal(biometricAuthUiActive, fpTouchDown, displayOn)) {
            return false;
        }
        if (direction != NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT) {
            return false;
        }
        if ("FINISHED".equalsIgnoreCase(phaseName)) {
            return true;
        }
        return isFinite(transitionProgress)
                && transitionProgress >= LEAVING_AMBIENT_IMMEDIATE_REVEAL_PROGRESS;
    }

    static boolean shouldScheduleHeadStartFromTransitionStart(
            Mode currentMode,
            boolean directGoneActive,
            NativeDozeTransitionProgressAdapter.Direction direction,
            String phaseName,
            boolean biometricAuthUiActive,
            boolean fpTouchDown,
            boolean displayOn) {
        if (currentMode != Mode.WAKE_HOLD || directGoneActive) {
            return false;
        }
        if (shouldDeferWakeReveal(biometricAuthUiActive, fpTouchDown, displayOn)) {
            return false;
        }
        return direction == NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT
                && ("STARTED".equalsIgnoreCase(phaseName)
                        || "RUNNING".equalsIgnoreCase(phaseName));
    }

    static float computeWakeFadeMultiplier(
            float startMultiplier,
            long elapsedMillis,
            long durationMillis) {
        float start = clamp01(Math.max(WAKE_START_ALPHA, startMultiplier));
        if (durationMillis <= 0L || elapsedMillis >= durationMillis) {
            return 1.0f;
        }
        if (elapsedMillis <= 0L) {
            return start;
        }
        float t = clamp01((float) elapsedMillis / (float) durationMillis);
        float smooth = t * t * (3.0f - 2.0f * t);
        return clamp01(start + ((1.0f - start) * smooth));
    }

    static long resolveWakeHeadStartMillis(boolean wakingFromScreenOff) {
        return wakingFromScreenOff
                ? WAKE_FROM_SCREEN_OFF_HEAD_START_MILLIS
                : WAKE_WALLPAPER_HEAD_START_MILLIS;
    }

    static long resolveWakeHoldMaxWaitMillis(boolean wakingFromScreenOff) {
        return wakingFromScreenOff
                ? WAKE_FROM_SCREEN_OFF_MAX_WAIT_MILLIS
                : WAKE_HOLD_MAX_WAIT_MILLIS;
    }

    static boolean isOffToLockscreenTransition(String fromName, String toName) {
        return fromName != null && toName != null
                && "OFF".equalsIgnoreCase(fromName.trim())
                && "LOCKSCREEN".equalsIgnoreCase(toName.trim());
    }

    static boolean shouldTriggerWakeRevealFromOffToLockscreen(
            Mode currentMode,
            boolean directGoneActive,
            String fromName,
            String toName,
            float transitionProgress,
            String phaseName,
            boolean biometricAuthUiActive,
            boolean fpTouchDown,
            boolean displayOn) {
        if (currentMode != Mode.WAKE_HOLD || directGoneActive) {
            return false;
        }
        if (shouldDeferWakeReveal(biometricAuthUiActive, fpTouchDown, displayOn)) {
            return false;
        }
        if (!isOffToLockscreenTransition(fromName, toName)) {
            return false;
        }
        if ("FINISHED".equalsIgnoreCase(phaseName)) {
            return true;
        }
        return isFinite(transitionProgress)
                && transitionProgress >= OFF_TO_LOCKSCREEN_IMMEDIATE_REVEAL_PROGRESS;
    }

    static boolean shouldSuppressWorkshopNotificationFloatUp(
            boolean moduleEnabled, boolean customAodOrLockscreenClockEnabled) {
        return moduleEnabled && customAodOrLockscreenClockEnabled;
    }

    static boolean shouldBlockExternalVisible(Mode mode, boolean legacySuppressNow) {
        if (mode == Mode.WAKE_FADING) {
            return false;
        }
        if (mode == Mode.SLEEP_BLUR_RELEASE
                || mode == Mode.AOD_HIDDEN
                || mode == Mode.WAKE_HOLD) {
            return true;
        }
        return legacySuppressNow;
    }

    static boolean shouldBlockAmbientVisibleHook(Mode mode, boolean legacySuppressNow) {
        return shouldBlockExternalVisible(mode, legacySuppressNow);
    }

    static int resolveFrostedDrawableAlpha(int baseDrawableAlpha, float multiplier) {
        int clampedBase = Math.max(0, Math.min(255, baseDrawableAlpha));
        if (multiplier <= BLUR_RELEASE_DRAW_ALPHA) {
            return 0;
        }
        return Math.max(0, Math.min(255, Math.round(clampedBase * clamp01(multiplier))));
    }

    static boolean isFinite(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value);
    }

    static float clamp01(float value) {
        if (!isFinite(value)) {
            return 1.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, value));
    }
}
