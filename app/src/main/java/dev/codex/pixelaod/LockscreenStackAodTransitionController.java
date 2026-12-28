package dev.codex.pixelaod;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Coordinates smooth frame-synchronized fade-out and fade-in of
 * {@code NotificationStackScrollLayout} across Lockscreen <-> AOD transitions so:
 * <ul>
 *   <li>2002 Lockscreen sleep fades card content and per-card {@code BackgroundBlurDrawable}
 *       regions together with the lockscreen dimming curve instead of hard-cutting card text
 *       early and leaving orphaned frosted blur masks behind.</li>
 *   <li>Wake from AOD holds the stack hidden while the backdrop is still black and fades cards
 *       in smoothly once the wallpaper begins brightening.</li>
 *   <li>2001 non-lockscreen sleep hides the stack immediately so lockscreen cards never leak
 *       into non-lockscreen AOD entry or steady DOZE.</li>
 * </ul>
 */
final class LockscreenStackAodTransitionController {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int MAX_VIEW_TRAVERSAL_DEPTH = 6;
    private static final int MAX_DRAWABLE_LAYER_DEPTH = 3;

    private static volatile LockscreenStackAodTransitionPolicy.Mode mode =
            LockscreenStackAodTransitionPolicy.Mode.IDLE;
    private static int generation = 1;
    private static long phaseStartUptimeMs;
    private static long wakeFadeDurationMs = LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS;
    private static float wakeStartMultiplier = LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA;
    private static float savedBaseAlpha = 1.0f;
    private static float currentMultiplier = 1.0f;
    private static float lastAppliedManagedAlpha = Float.NaN;
    private static boolean managedHidden;
    private static int systemWantedVisibility = View.VISIBLE;
    private static boolean sleepAodSettled;
    private static boolean blurReleaseCommitScheduled;
    private static boolean wakeHeadStartScheduled;
    private static boolean directGoneActive;
    private static volatile boolean applyingInternal;

    private static WeakReference<View> trackedStackRef = new WeakReference<>(null);
    private static WeakReference<ViewTreeObserver> attachedVtoRef = new WeakReference<>(null);
    private static boolean frameCallbackPosted;

    private static final Map<Drawable, Integer> SCALED_FROSTED_DRAWABLES = new WeakHashMap<>();

    private static final ViewTreeObserver.OnPreDrawListener PRE_DRAW_LISTENER = () -> {
        onStackPreDraw();
        return true;
    };

    private static final Choreographer.FrameCallback FRAME_CALLBACK =
            frameTimeNanos -> onAnimationFrame();

    private LockscreenStackAodTransitionController() {
    }

    static boolean isApplyingInternal() {
        return applyingInternal;
    }

    static LockscreenStackAodTransitionPolicy.Mode currentMode() {
        return mode;
    }

    static boolean shouldBlockExternalVisible(boolean legacySuppressNow) {
        return LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                mode, legacySuppressNow);
    }

    static boolean shouldBlockAmbientVisibleHook(boolean legacySuppressNow) {
        return LockscreenStackAodTransitionPolicy.shouldBlockAmbientVisibleHook(
                mode, legacySuppressNow);
    }

    static void recordSystemRequestedVisibility(int visibility) {
        if (!applyingInternal) {
            systemWantedVisibility = visibility;
        }
    }

    static void onStartedGoingToSleep(
            Context context,
            View stack,
            boolean fromLockscreen,
            String reason) {
        runOnMain(() -> {
            Context ctx = resolveContext(context, stack);
            if (!isCustomAodEnabled(ctx)) {
                restoreToIdleInternal(stack, "module-disabled-on-sleep");
                return;
            }
            ensurePreDrawHook(stack);
            if (fromLockscreen
                    && mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                return;
            }
            if (!fromLockscreen
                    && mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                enforceHiddenIfNeeded(stack);
                return;
            }
            cancelFrameLoop();
            generation++;
            final int gen = generation;
            directGoneActive = false;
            wakeHeadStartScheduled = false;
            blurReleaseCommitScheduled = false;
            sleepAodSettled = !fromLockscreen;

            boolean visibleAndShown = stack != null
                    && stack.getVisibility() == View.VISIBLE
                    && stack.isShown()
                    && stack.getAlpha() > 0.02f;
            if (stack != null && mode == LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                systemWantedVisibility = stack.getVisibility();
                float liveAlpha = stack.getAlpha();
                savedBaseAlpha = (LockscreenStackAodTransitionPolicy.isFinite(liveAlpha)
                        && liveAlpha > 0.05f)
                        ? LockscreenStackAodTransitionPolicy.clamp01(liveAlpha)
                        : 1.0f;
            }

            if (LockscreenStackAodTransitionPolicy.shouldStartSleepFade(
                    true, true, fromLockscreen, visibleAndShown)) {
                mode = LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING;
                phaseStartUptimeMs = SystemClock.uptimeMillis();
                currentMultiplier = 1.0f;
                scheduleFrameLoop();
                PixelAodLog.i("started lockscreen notification stack sleep fade"
                        + " baseAlpha=" + savedBaseAlpha
                        + " reason=" + reason);
                // Safety commit if Choreographer stalls after display turn-off.
                MAIN.postDelayed(() -> {
                    if (gen == generation
                            && mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                        commitAodHiddenInternal(
                                resolveTrackedStack(stack), "sleep-fade-safety-commit");
                    }
                }, LockscreenStackAodTransitionPolicy.SLEEP_FADE_DURATION_MILLIS + 110L);
                return;
            }

            commitAodHiddenInternal(stack, "immediate-sleep-hide:" + reason);
        });
    }

    static void onAodSessionEntering(
            Context context,
            View stack,
            boolean isLockscreenProcess2002,
            String reason) {
        runOnMain(() -> {
            Context ctx = resolveContext(context, stack);
            if (!isCustomAodEnabled(ctx)) {
                return;
            }
            ensurePreDrawHook(stack);
            sleepAodSettled = true;
            if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                // Let the active 2002 smooth fade finish disabling BackgroundBlurDrawables
                // instead of hard-cutting card text mid-dimming.
                if (!isLockscreenProcess2002) {
                    commitAodHiddenInternal(stack, "non-2002-override:" + reason);
                }
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                enforceHiddenIfNeeded(stack);
                return;
            }
            if (isLockscreenProcess2002
                    && stack != null
                    && stack.getVisibility() == View.VISIBLE
                    && stack.isShown()
                    && stack.getAlpha() > 0.02f) {
                onStartedGoingToSleep(ctx, stack, true, reason);
                sleepAodSettled = true;
                return;
            }
            commitAodHiddenInternal(stack, reason);
        });
    }

    static void onAodDreamStarted(View stack, String reason) {
        runOnMain(() -> {
            sleepAodSettled = true;
            if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                enforceHiddenIfNeeded(stack);
                return;
            }
            Context ctx = resolveContext(null, stack);
            if (isCustomAodEnabled(ctx)
                    && (ctx == null || !PixelAodClockView.isDeviceInteractive(ctx))) {
                commitAodHiddenInternal(stack, "dream-start:" + reason);
            }
        });
    }

    static void onSteadyDozeReached(View stack, String reason) {
        runOnMain(() -> {
            sleepAodSettled = true;
            Context ctx = resolveContext(null, stack);
            if (ctx != null && PixelAodClockView.isDeviceInteractive(ctx)) {
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                // If display already entered low-power DOZE before the fade timer finished,
                // run one blur-release draw pass if still visible, then lock INVISIBLE.
                View target = resolveTrackedStack(stack);
                if (target != null && target.getVisibility() == View.VISIBLE
                        && currentMultiplier > LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA) {
                    currentMultiplier = LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA;
                    applyCurrentFadeFrame(target);
                    final int gen = generation;
                    MAIN.post(() -> {
                        if (gen == generation
                                && mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                            commitAodHiddenInternal(resolveTrackedStack(target), "steady-doze:" + reason);
                        }
                    });
                    return;
                }
                commitAodHiddenInternal(target, "steady-doze:" + reason);
            } else if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                enforceHiddenIfNeeded(stack);
            }
        });
    }

    static void onStartedWakingUp(Context context, View stack, String reason) {
        runOnMain(() -> {
            View target = resolveTrackedStack(stack);
            ensurePreDrawHook(target);
            if (mode == LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    || mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING) {
                return;
            }
            boolean aodSettled = sleepAodSettled
                    || PixelAodClockView.isAodActive()
                    || PixelStandaloneAodHostController.isEarlyEntryActive();
            cancelFrameLoop();
            generation++;
            final int gen = generation;
            wakeHeadStartScheduled = false;
            blurReleaseCommitScheduled = false;
            savedBaseAlpha = 1.0f;

            if (!LockscreenStackAodTransitionPolicy.shouldHoldOnWakeStart(mode, aodSettled)) {
                // Rapid sleep-abort while lockscreen wallpaper is still visible: reverse smoothly.
                beginWakeFadeInternal(
                        target,
                        currentMultiplier,
                        LockscreenStackAodTransitionPolicy.WAKE_RAPID_REVERSE_DURATION_MILLIS,
                        "rapid-sleep-abort:" + reason);
                return;
            }

            mode = LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD;
            phaseStartUptimeMs = SystemClock.uptimeMillis();
            currentMultiplier = 0.0f;
            enforceHiddenIfNeeded(target);
            PixelAodLog.i("holding lockscreen notification stack for wallpaper wake"
                    + " reason=" + reason);

            MAIN.postDelayed(() -> {
                if (gen != generation
                        || mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                        || directGoneActive) {
                    return;
                }
                beginWakeFadeInternal(
                        resolveTrackedStack(target),
                        LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA,
                        LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS,
                        "wake-hold-max-wait");
            }, LockscreenStackAodTransitionPolicy.WAKE_HOLD_MAX_WAIT_MILLIS);

            MAIN.postDelayed(() -> {
                if (gen == generation
                        && mode != LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                    restoreToIdleInternal(resolveTrackedStack(target), "wake-safety-restore");
                }
            }, LockscreenStackAodTransitionPolicy.WAKE_SAFETY_RESTORE_MILLIS);
        });
    }

    static void onAodDreamStopped(View stack, boolean directGone, String reason) {
        runOnMain(() -> {
            View target = resolveTrackedStack(stack);
            if (mode == LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                return;
            }
            if (directGone || directGoneActive) {
                directGoneActive = true;
                final int gen = generation;
                MAIN.postDelayed(() -> {
                    if (gen == generation && mode != LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                        restoreToIdleInternal(
                                resolveTrackedStack(target), "direct-gone-complete:" + reason);
                    }
                }, LockscreenStackAodTransitionPolicy.DIRECT_GONE_RESTORE_DELAY_MILLIS);
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                // Dream stopped before onStartedWakingUp arrived; enter WAKE_HOLD first.
                onStartedWakingUp(null, target, "dream-stop-wake:" + reason);
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD) {
                scheduleWakeRevealAfterHeadStart(target, "dream-stop:" + reason);
            }
        });
    }

    static void onKeyguardGoingAway(View stack, boolean goingAway, String reason) {
        runOnMain(() -> {
            if (!goingAway) {
                directGoneActive = false;
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN
                    || mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD) {
                directGoneActive = true;
                final int gen = generation;
                final View target = resolveTrackedStack(stack);
                MAIN.postDelayed(() -> {
                    if (gen == generation && mode != LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                        restoreToIdleInternal(
                                resolveTrackedStack(target), "keyguard-going-away-restore:" + reason);
                    }
                }, LockscreenStackAodTransitionPolicy.DIRECT_GONE_RESTORE_DELAY_MILLIS);
            }
        });
    }

    static void onKeyguardTransitionStep(
            View stack,
            String fromName,
            String toName,
            float transitionValue,
            String phaseName,
            NativeDozeTransitionProgressAdapter.Snapshot progressSnapshot) {
        runOnMain(() -> {
            View target = resolveTrackedStack(stack);
            if (toName != null && "GONE".equalsIgnoreCase(toName.trim())) {
                if ("FINISHED".equalsIgnoreCase(phaseName)) {
                    if (mode != LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                        restoreToIdleInternal(target, "keyguard-transition-gone-finished");
                    }
                    return;
                }
                if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD) {
                    directGoneActive = true;
                    return;
                }
            }
            if (progressSnapshot == null || !progressSnapshot.reliable) {
                return;
            }
            // Note: Do not clamp SLEEP_FADING by ENTERING_AMBIENT ambientFraction; on ColorOS 17,
            // KeyguardTransitionRepository emits LOCKSCREEN -> DOZING FINISHED in ~88ms while the
            // visual lockscreen wallpaper scrim is still at ~95% brightness.
            if (LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromTransition(
                    mode,
                    directGoneActive,
                    progressSnapshot.direction,
                    transitionValue,
                    phaseName)) {
                beginWakeFadeInternal(
                        target,
                        LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA,
                        LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS,
                        "leaving-ambient-progress:" + transitionValue);
                return;
            }
            if (LockscreenStackAodTransitionPolicy.shouldScheduleHeadStartFromTransitionStart(
                    mode, directGoneActive, progressSnapshot.direction, phaseName)) {
                scheduleWakeRevealAfterHeadStart(target, "leaving-ambient-started:" + fromName);
            }
        });
    }

    static void forceRestoreIfInteractive(Context context, View stack, String reason) {
        runOnMain(() -> {
            View target = resolveTrackedStack(stack);
            Context ctx = resolveContext(context, target);
            if (mode != LockscreenStackAodTransitionPolicy.Mode.IDLE
                    && mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    && mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING
                    && ctx != null
                    && PixelAodClockView.isDeviceInteractive(ctx)) {
                restoreToIdleInternal(target, reason);
            }
        });
    }

    private static void scheduleWakeRevealAfterHeadStart(View stack, String reason) {
        if (wakeHeadStartScheduled || directGoneActive
                || mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD) {
            return;
        }
        wakeHeadStartScheduled = true;
        final int gen = generation;
        final View target = resolveTrackedStack(stack);
        MAIN.postDelayed(() -> {
            if (gen != generation
                    || mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    || directGoneActive) {
                return;
            }
            beginWakeFadeInternal(
                    resolveTrackedStack(target),
                    LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA,
                    LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS,
                    "wallpaper-head-start:" + reason);
        }, LockscreenStackAodTransitionPolicy.WAKE_WALLPAPER_HEAD_START_MILLIS);
    }

    private static void beginWakeFadeInternal(
            View stack,
            float startMultiplier,
            long durationMillis,
            String reason) {
        View target = resolveTrackedStack(stack);
        ensurePreDrawHook(target);
        cancelFrameLoop();
        mode = LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING;
        phaseStartUptimeMs = SystemClock.uptimeMillis();
        wakeStartMultiplier = LockscreenStackAodTransitionPolicy.clamp01(
                Math.max(LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA, startMultiplier));
        wakeFadeDurationMs = Math.max(60L, durationMillis);
        currentMultiplier = wakeStartMultiplier;

        if (target != null) {
            // Set near-zero alpha BEFORE switching INVISIBLE -> VISIBLE so no single frame
            // renders full-brightness cards ahead of the brightening wallpaper.
            applyManagedAlpha(target, savedBaseAlpha * currentMultiplier);
            scaleTrackedFrostedDrawables(target, currentMultiplier);
            if (managedHidden && systemWantedVisibility == View.VISIBLE
                    && target.getVisibility() != View.VISIBLE) {
                applyManagedVisibility(target, View.VISIBLE);
            }
            managedHidden = false;
            invalidateStackBlurChildren(target);
        }
        scheduleFrameLoop();
        PixelAodLog.i("started lockscreen notification stack wake fade"
                + " startAlpha=" + currentMultiplier
                + " durationMs=" + wakeFadeDurationMs
                + " reason=" + reason);
    }

    private static void onAnimationFrame() {
        frameCallbackPosted = false;
        View stack = trackedStackRef.get();
        if (stack == null) {
            if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING) {
                restoreToIdleInternal(null, "missing-stack-during-wake");
            }
            return;
        }
        long now = SystemClock.uptimeMillis();
        long elapsed = Math.max(0L, now - phaseStartUptimeMs);

        if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
            currentMultiplier = LockscreenStackAodTransitionPolicy.computeSleepFadeMultiplier(
                    elapsed);
            applyCurrentFadeFrame(stack);
            if (LockscreenStackAodTransitionPolicy.hasSleepFadeReachedBlurRelease(elapsed)) {
                if (!blurReleaseCommitScheduled) {
                    blurReleaseCommitScheduled = true;
                    final int gen = generation;
                    // Wait one post-draw frame after the 0.008f blur-release frame so
                    // Card.drawInRow / CardBlurCompositeDrawable#draw has executed disableBlur()
                    // across top-level and grouped child rows in ViewRootImpl.
                    Choreographer.getInstance().postFrameCallback(frameTimeNanos -> {
                        if (gen == generation
                                && mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                            commitAodHiddenInternal(
                                    resolveTrackedStack(stack), "sleep-fade-complete");
                        }
                    });
                }
                return;
            }
            scheduleFrameLoop();
            return;
        }

        if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING) {
            currentMultiplier = LockscreenStackAodTransitionPolicy.computeWakeFadeMultiplier(
                    wakeStartMultiplier, elapsed, wakeFadeDurationMs);
            applyCurrentFadeFrame(stack);
            if (elapsed >= wakeFadeDurationMs || currentMultiplier >= 0.999f) {
                restoreToIdleInternal(stack, "wake-fade-complete");
                return;
            }
            scheduleFrameLoop();
        }
    }

    private static void onStackPreDraw() {
        if (mode == LockscreenStackAodTransitionPolicy.Mode.IDLE) {
            return;
        }
        View stack = trackedStackRef.get();
        if (stack == null) {
            return;
        }
        if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN
                || mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD) {
            enforceHiddenIfNeeded(stack);
            return;
        }
        if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING
                || mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING) {
            float liveAlpha = stack.getAlpha();
            if (!Float.isNaN(lastAppliedManagedAlpha)
                    && Math.abs(liveAlpha - lastAppliedManagedAlpha) > 0.005f) {
                // SystemUI (e.g. NSSLC.updateAlpha$2 for Bouncer or QS) updated stack base alpha.
                if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING
                        && LockscreenStackAodTransitionPolicy.isFinite(liveAlpha)) {
                    savedBaseAlpha = LockscreenStackAodTransitionPolicy.clamp01(liveAlpha);
                }
            }
            float desired = LockscreenStackAodTransitionPolicy.clamp01(
                    savedBaseAlpha * currentMultiplier);
            if (Math.abs(liveAlpha - desired) > 0.003f) {
                applyManagedAlpha(stack, desired);
                invalidateStackBlurChildren(stack);
            }
        }
    }

    private static void applyCurrentFadeFrame(View stack) {
        if (stack == null) {
            return;
        }
        float desired = LockscreenStackAodTransitionPolicy.clamp01(
                savedBaseAlpha * currentMultiplier);
        applyManagedAlpha(stack, desired);
        scaleTrackedFrostedDrawables(stack, currentMultiplier);
        invalidateStackBlurChildren(stack);
    }

    private static void commitAodHiddenInternal(View stack, String reason) {
        cancelFrameLoop();
        blurReleaseCommitScheduled = false;
        mode = LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN;
        currentMultiplier = 0.0f;
        View target = resolveTrackedStack(stack);
        if (target != null) {
            ensurePreDrawHook(target);
            scaleTrackedFrostedDrawables(target, 0.0f);
            if (target.getVisibility() == View.VISIBLE) {
                systemWantedVisibility = View.VISIBLE;
            }
            managedHidden = true;
            applyManagedAlpha(target, 0.0f);
            if (target.getVisibility() == View.VISIBLE) {
                applyManagedVisibility(target, View.INVISIBLE);
            }
            PixelAodLog.i("committed lockscreen notification stack AOD_HIDDEN reason=" + reason);
        } else {
            managedHidden = true;
        }
    }

    private static void enforceHiddenIfNeeded(View stack) {
        View target = resolveTrackedStack(stack);
        if (target == null) {
            return;
        }
        if (target.getAlpha() > 0.001f) {
            applyManagedAlpha(target, 0.0f);
        }
        if (target.getVisibility() == View.VISIBLE) {
            managedHidden = true;
            applyManagedVisibility(target, View.INVISIBLE);
        }
    }

    private static void restoreToIdleInternal(View stack, String reason) {
        cancelFrameLoop();
        mode = LockscreenStackAodTransitionPolicy.Mode.IDLE;
        wakeHeadStartScheduled = false;
        blurReleaseCommitScheduled = false;
        directGoneActive = false;
        sleepAodSettled = false;
        currentMultiplier = 1.0f;
        float restoreAlpha = LockscreenStackAodTransitionPolicy.clamp01(savedBaseAlpha);
        savedBaseAlpha = 1.0f;
        lastAppliedManagedAlpha = Float.NaN;

        restoreAllTrackedFrostedDrawables();
        View target = resolveTrackedStack(stack);
        if (target != null) {
            applyManagedAlpha(target, restoreAlpha);
            lastAppliedManagedAlpha = Float.NaN;
            if (managedHidden && systemWantedVisibility == View.VISIBLE
                    && target.getVisibility() == View.INVISIBLE) {
                applyManagedVisibility(target, View.VISIBLE);
            }
            invalidateStackBlurChildren(target);
            PixelAodLog.i("restored lockscreen notification stack to IDLE"
                    + " alpha=" + restoreAlpha
                    + " reason=" + reason);
        }
        managedHidden = false;
    }

    private static void applyManagedAlpha(View stack, float alpha) {
        applyingInternal = true;
        try {
            lastAppliedManagedAlpha = alpha;
            stack.setAlpha(alpha);
        } finally {
            applyingInternal = false;
        }
    }

    private static void applyManagedVisibility(View stack, int visibility) {
        applyingInternal = true;
        try {
            stack.setVisibility(visibility);
        } finally {
            applyingInternal = false;
        }
    }

    private static void invalidateStackBlurChildren(View stack) {
        invalidateViewHierarchyRecursive(stack, 0);
    }

    private static void invalidateViewHierarchyRecursive(View view, int depth) {
        if (view == null || depth > MAX_VIEW_TRAVERSAL_DEPTH) {
            return;
        }
        if (depth > 0 && view.getVisibility() != View.VISIBLE) {
            return;
        }
        view.invalidate();
        if (depth == MAX_VIEW_TRAVERSAL_DEPTH || !(view instanceof ViewGroup)) {
            return;
        }
        ViewGroup group = (ViewGroup) view;
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = group.getChildAt(i);
            if (child != null && child.getVisibility() == View.VISIBLE) {
                invalidateViewHierarchyRecursive(child, depth + 1);
            }
        }
    }

    private static void scaleTrackedFrostedDrawables(View stack, float multiplier) {
        scaleViewHierarchyDrawablesRecursive(stack, multiplier, 0);
    }

    private static void scaleViewHierarchyDrawablesRecursive(
            View view,
            float multiplier,
            int depth) {
        if (view == null || depth > MAX_VIEW_TRAVERSAL_DEPTH) {
            return;
        }
        if (depth > 0 && view.getVisibility() != View.VISIBLE) {
            return;
        }
        if (depth > 0) {
            maybeScaleViewFrostedDrawable(view, multiplier);
        }
        if (depth == MAX_VIEW_TRAVERSAL_DEPTH || !(view instanceof ViewGroup)) {
            return;
        }
        ViewGroup group = (ViewGroup) view;
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = group.getChildAt(i);
            if (child != null && child.getVisibility() == View.VISIBLE) {
                scaleViewHierarchyDrawablesRecursive(child, multiplier, depth + 1);
            }
        }
    }

    private static void maybeScaleViewFrostedDrawable(View view, float multiplier) {
        scaleIfManagedBlurDrawable(view.getBackground(), multiplier, 0);
        if (!view.getClass().getName().endsWith("NotificationBackgroundView")) {
            return;
        }
        try {
            Object bg = ModernHookBridge.getObjectField(view, "mBackground");
            if (bg instanceof Drawable) {
                scaleIfManagedBlurDrawable((Drawable) bg, multiplier, 0);
                return;
            }
        } catch (Throwable ignored) {
        }
        try {
            Object bg2 = ModernHookBridge.getObjectField(view, "mBackgroundDrawable");
            if (bg2 instanceof Drawable) {
                scaleIfManagedBlurDrawable((Drawable) bg2, multiplier, 0);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void scaleIfManagedBlurDrawable(
            Drawable drawable,
            float multiplier,
            int layerDepth) {
        if (drawable == null || layerDepth > MAX_DRAWABLE_LAYER_DEPTH) {
            return;
        }
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            int count = layers.getNumberOfLayers();
            for (int i = 0; i < count; i++) {
                scaleIfManagedBlurDrawable(layers.getDrawable(i), multiplier, layerDepth + 1);
            }
            return;
        }
        String clsName = drawable.getClass().getName();
        if (clsName.contains("FrostedBlurGradientDrawable")) {
            Integer base = SCALED_FROSTED_DRAWABLES.get(drawable);
            if (base == null) {
                int current = drawable.getAlpha();
                base = current > 10 ? current : 255;
                SCALED_FROSTED_DRAWABLES.put(drawable, base);
            }
            int targetAlpha = LockscreenStackAodTransitionPolicy.resolveFrostedDrawableAlpha(
                    base, multiplier);
            drawable.setAlpha(targetAlpha);
            return;
        }
        if (clsName.contains("CardBlurCompositeDrawable")) {
            if (multiplier <= LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA) {
                Integer base = SCALED_FROSTED_DRAWABLES.get(drawable);
                if (base == null) {
                    int current = drawable.getAlpha();
                    base = current > 10 ? current : 255;
                    SCALED_FROSTED_DRAWABLES.put(drawable, base);
                }
                drawable.setAlpha(0);
            } else {
                Integer base = SCALED_FROSTED_DRAWABLES.get(drawable);
                if (base != null && drawable.getAlpha() != base) {
                    drawable.setAlpha(base);
                }
            }
        }
    }

    private static void restoreAllTrackedFrostedDrawables() {
        if (SCALED_FROSTED_DRAWABLES.isEmpty()) {
            return;
        }
        for (Map.Entry<Drawable, Integer> entry : SCALED_FROSTED_DRAWABLES.entrySet()) {
            Drawable drawable = entry.getKey();
            Integer base = entry.getValue();
            if (drawable != null && base != null) {
                try {
                    drawable.setAlpha(base);
                } catch (Throwable ignored) {
                }
            }
        }
        SCALED_FROSTED_DRAWABLES.clear();
    }

    private static View resolveTrackedStack(View candidate) {
        if (candidate != null) {
            trackedStackRef = new WeakReference<>(candidate);
            return candidate;
        }
        return trackedStackRef.get();
    }

    private static void ensurePreDrawHook(View stack) {
        View target = resolveTrackedStack(stack);
        if (target == null) {
            return;
        }
        ViewTreeObserver vto = target.getViewTreeObserver();
        if (vto == null || !vto.isAlive()) {
            return;
        }
        ViewTreeObserver current = attachedVtoRef.get();
        if (current == vto) {
            return;
        }
        if (current != null && current.isAlive()) {
            try {
                current.removeOnPreDrawListener(PRE_DRAW_LISTENER);
            } catch (Throwable ignored) {
            }
        }
        vto.addOnPreDrawListener(PRE_DRAW_LISTENER);
        attachedVtoRef = new WeakReference<>(vto);
    }

    private static void scheduleFrameLoop() {
        if (!frameCallbackPosted) {
            frameCallbackPosted = true;
            Choreographer.getInstance().postFrameCallback(FRAME_CALLBACK);
        }
    }

    private static void cancelFrameLoop() {
        if (frameCallbackPosted) {
            frameCallbackPosted = false;
            try {
                Choreographer.getInstance().removeFrameCallback(FRAME_CALLBACK);
            } catch (Throwable ignored) {
            }
        }
    }

    private static Context resolveContext(Context context, View stack) {
        if (context != null) {
            return context;
        }
        if (stack != null) {
            return stack.getContext();
        }
        return null;
    }

    private static boolean isCustomAodEnabled(Context context) {
        if (context == null) {
            return true;
        }
        return PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_MODULE_ENABLED, true)
                && PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_CUSTOM_AOD, true);
    }

    private static void runOnMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            MAIN.post(action);
        }
    }
}
