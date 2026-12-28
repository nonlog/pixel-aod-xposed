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

    /**
     * Hold full card opacity during the initial ~85ms Dream bind window while the lockscreen
     * wallpaper is still at 100% brightness, then decay smoothly across 85..345ms in lockstep
     * with ColorOS's actual ~100..380ms lockscreen screen-off dimming curve.
     */
    static final long SLEEP_FADE_LEAD_DELAY_MILLIS = 85L;
    static final long SLEEP_FADE_DURATION_MILLIS = 345L;
    static final long WAKE_WALLPAPER_HEAD_START_MILLIS = 55L;
    static final long WAKE_HOLD_MAX_WAIT_MILLIS = 205L;
    static final long WAKE_FADE_DURATION_MILLIS = 280L;
    static final long WAKE_RAPID_REVERSE_DURATION_MILLIS = 160L;
    static final long WAKE_SAFETY_RESTORE_MILLIS = 700L;
    static final long DIRECT_GONE_RESTORE_DELAY_MILLIS = 320L;

    /**
     * Non-zero (> 0f) so Android ViewGroup still dispatches draw() to child notification rows,
     * while <= 0.01f so draw-time window-alpha observers disable hardware BackgroundBlurDrawables
     * synchronously before the stack transitions to View.INVISIBLE.
     */
    static final float BLUR_RELEASE_DRAW_ALPHA = 0.008f;
    static final float WAKE_START_ALPHA = 0.015f;
    static final float LEAVING_AMBIENT_IMMEDIATE_REVEAL_PROGRESS = 0.16f;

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

    static float computeSleepFadeMultiplier(long elapsedMillis) {
        if (elapsedMillis <= SLEEP_FADE_LEAD_DELAY_MILLIS) {
            return 1.0f;
        }
        if (elapsedMillis >= SLEEP_FADE_DURATION_MILLIS) {
            return BLUR_RELEASE_DRAW_ALPHA;
        }
        long activeSpan = Math.max(1L, SLEEP_FADE_DURATION_MILLIS - SLEEP_FADE_LEAD_DELAY_MILLIS);
        float u = clamp01((float) (elapsedMillis - SLEEP_FADE_LEAD_DELAY_MILLIS) / (float) activeSpan);
        float smooth = u * u * (3.0f - 2.0f * u);
        float multiplier = 1.0f - smooth;
        if (multiplier <= BLUR_RELEASE_DRAW_ALPHA) {
            return BLUR_RELEASE_DRAW_ALPHA;
        }
        return clamp01(multiplier);
    }

    static boolean hasSleepFadeReachedBlurRelease(long elapsedMillis) {
        return elapsedMillis >= SLEEP_FADE_DURATION_MILLIS;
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
