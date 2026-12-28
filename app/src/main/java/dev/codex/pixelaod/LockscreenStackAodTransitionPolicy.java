package dev.codex.pixelaod;

/**
 * Pure choreography and state rules for synchronizing {@code NotificationStackScrollLayout}
 * visibility/alpha with Lockscreen <-> AOD wallpaper transitions and external per-card
 * {@code BackgroundBlurDrawable} draw-time opacity contracts.
 */
final class LockscreenStackAodTransitionPolicy {
    enum Mode {
        IDLE,
        SLEEP_FADING,
        AOD_HIDDEN,
        WAKE_HOLD,
        WAKE_FADING
    }

    static final long SLEEP_FADE_DURATION_MILLIS = 165L;
    static final long WAKE_WALLPAPER_HEAD_START_MILLIS = 35L;
    static final long WAKE_HOLD_MAX_WAIT_MILLIS = 185L;
    static final long WAKE_FADE_DURATION_MILLIS = 230L;
    static final long WAKE_RAPID_REVERSE_DURATION_MILLIS = 150L;
    static final long WAKE_SAFETY_RESTORE_MILLIS = 650L;
    static final long DIRECT_GONE_RESTORE_DELAY_MILLIS = 320L;

    /**
     * Non-zero (> 0f) so Android ViewGroup still dispatches draw() to child notification rows,
     * while <= 0.01f so draw-time window-alpha observers disable hardware BackgroundBlurDrawables
     * synchronously before the stack transitions to View.INVISIBLE.
     */
    static final float BLUR_RELEASE_DRAW_ALPHA = 0.008f;
    static final float WAKE_START_ALPHA = 0.015f;
    static final float LEAVING_AMBIENT_IMMEDIATE_REVEAL_PROGRESS = 0.12f;

    private LockscreenStackAodTransitionPolicy() {
    }

    static boolean shouldStartSleepFade(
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

    static float computeSleepFadeMultiplier(
            long elapsedMillis,
            Float enteringAmbientFractionOrNull) {
        float timeMultiplier;
        if (elapsedMillis <= 0L) {
            timeMultiplier = 1.0f;
        } else if (elapsedMillis >= SLEEP_FADE_DURATION_MILLIS) {
            timeMultiplier = 0.0f;
        } else {
            float t = clamp01((float) elapsedMillis / (float) SLEEP_FADE_DURATION_MILLIS);
            float oneMinusT = 1.0f - t;
            timeMultiplier = oneMinusT * oneMinusT;
        }
        if (enteringAmbientFractionOrNull != null
                && isFinite(enteringAmbientFractionOrNull)) {
            float nativeMultiplier = clamp01(1.0f - enteringAmbientFractionOrNull);
            timeMultiplier = Math.min(timeMultiplier, nativeMultiplier);
        }
        if (timeMultiplier <= BLUR_RELEASE_DRAW_ALPHA) {
            return BLUR_RELEASE_DRAW_ALPHA;
        }
        return clamp01(timeMultiplier);
    }

    static boolean hasSleepFadeReachedBlurRelease(
            long elapsedMillis,
            Float enteringAmbientFractionOrNull) {
        if (elapsedMillis >= SLEEP_FADE_DURATION_MILLIS) {
            return true;
        }
        if (enteringAmbientFractionOrNull != null
                && isFinite(enteringAmbientFractionOrNull)) {
            return (1.0f - enteringAmbientFractionOrNull) <= BLUR_RELEASE_DRAW_ALPHA;
        }
        return false;
    }

    static boolean shouldHoldOnWakeStart(
            Mode currentMode,
            boolean aodSessionActiveOrSettled) {
        if (currentMode == Mode.AOD_HIDDEN || currentMode == Mode.WAKE_HOLD) {
            return true;
        }
        if (currentMode == Mode.SLEEP_FADING) {
            return aodSessionActiveOrSettled;
        }
        return false;
    }

    static boolean shouldTriggerWakeRevealFromTransition(
            Mode currentMode,
            boolean directGoneActive,
            NativeDozeTransitionProgressAdapter.Direction direction,
            float transitionProgress,
            String phaseName) {
        if (currentMode != Mode.WAKE_HOLD || directGoneActive) {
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
            String phaseName) {
        return currentMode == Mode.WAKE_HOLD
                && !directGoneActive
                && direction == NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT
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

    static boolean shouldBlockExternalVisible(Mode mode, boolean legacySuppressNow) {
        if (mode == Mode.SLEEP_FADING || mode == Mode.WAKE_FADING) {
            return false;
        }
        if (mode == Mode.AOD_HIDDEN || mode == Mode.WAKE_HOLD) {
            return true;
        }
        return legacySuppressNow;
    }

    static boolean shouldBlockAmbientVisibleHook(Mode mode, boolean legacySuppressNow) {
        return shouldBlockExternalVisible(mode, legacySuppressNow);
    }

    static int resolveFrostedDrawableAlpha(int baseDrawableAlpha, float multiplier) {
        int clampedBase = Math.max(0, Math.min(255, baseDrawableAlpha));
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
