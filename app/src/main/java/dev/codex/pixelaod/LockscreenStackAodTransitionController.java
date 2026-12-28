package dev.codex.pixelaod;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Coordinates {@code NotificationStackScrollLayout} visibility/alpha across Lockscreen <-> AOD
 * transitions so:
 * <ul>
 *   <li>2002 Lockscreen sleep mounts a full-screen {@code #FF000000} sleep veil inside the LCA
 *       of the notification stack and {@code PixelClockHostView} (above the stack, strictly below
 *       the clock). Cards remain 100% opaque while the veil darkens card text, frosted blur, and
 *       the lockscreen wallpaper uniformly to pure black—matching {@code main v0.1.82} with zero
 *       card transparency fade and zero clock blackout. Once solid black, one hidden frame at
 *       {@code BLUR_RELEASE_DRAW_ALPHA} runs underneath the veil to release
 *       {@code BackgroundBlurDrawable}, then the stack commits {@code AOD_HIDDEN}.</li>
 *   <li>Wake from AOD holds the stack hidden while the backdrop is still black and fades cards
 *       in smoothly once the wallpaper begins brightening.</li>
 *   <li>2001 non-lockscreen sleep hides the stack immediately so lockscreen cards never leak
 *       into non-lockscreen AOD entry or steady DOZE.</li>
 * </ul>
 */
final class LockscreenStackAodTransitionController {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String SLEEP_VEIL_TAG = "LOCKSCREEN_SLEEP_VEIL";
    private static final String NSSL_CLASS_SUFFIX = "NotificationStackScrollLayout";
    private static final int MAX_VIEW_TRAVERSAL_DEPTH = 6;
    private static final int MAX_ROOT_LOOKUP_DEPTH = 14;
    private static final int MAX_ANCESTOR_DEPTH = 16;
    private static final int MAX_DRAWABLE_LAYER_DEPTH = 3;

    private static volatile LockscreenStackAodTransitionPolicy.Mode mode =
            LockscreenStackAodTransitionPolicy.Mode.IDLE;
    private static int generation = 1;
    private static long phaseStartUptimeMs;
    private static long wakeFadeDurationMs =
            LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS;
    private static float wakeStartMultiplier = LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA;
    private static float wakeVeilStartAlpha;
    private static float savedBaseAlpha = 1.0f;
    private static float currentMultiplier = 1.0f;
    private static float sleepVeilAlpha;
    private static float lastAppliedManagedAlpha = Float.NaN;
    private static boolean managedHidden;
    private static int systemWantedVisibility = View.VISIBLE;
    private static boolean sleepAodSettled;
    private static boolean blurReleaseCommitScheduled;
    private static boolean sleepVeilMounted;
    private static boolean sleepVeilHoldActive;
    private static boolean clockBranchElevated;
    private static float savedClockBranchTranslationZ;
    private static boolean wakeHeadStartScheduled;
    private static boolean directGoneActive;
    private static volatile boolean applyingInternal;

    private static WeakReference<View> trackedStackRef = new WeakReference<>(null);
    private static WeakReference<ViewTreeObserver> attachedVtoRef = new WeakReference<>(null);
    private static WeakReference<View> sleepVeilRef = new WeakReference<>(null);
    private static WeakReference<ViewGroup> sleepVeilParentRef = new WeakReference<>(null);
    private static WeakReference<View> savedClockBranchRef = new WeakReference<>(null);
    private static boolean frameCallbackPosted;

    private static final Map<Drawable, Integer> SCALED_FROSTED_DRAWABLES = new WeakHashMap<>();

    private static final ViewTreeObserver.OnPreDrawListener PRE_DRAW_LISTENER = () -> {
        onStackPreDraw();
        return true;
    };

    private static final Choreographer.FrameCallback FRAME_CALLBACK =
            frameTimeNanos -> onAnimationFrame();

    private static final class LcaBranches {
        final ViewGroup lca;
        final View stackBranch;
        final View clockBranch;

        LcaBranches(ViewGroup lca, View stackBranch, View clockBranch) {
            this.lca = lca;
            this.stackBranch = stackBranch;
            this.clockBranch = clockBranch;
        }
    }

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
            View target = resolveStackWithFallback(stack);
            Context ctx = resolveContext(context, target);
            if (!isCustomAodEnabled(ctx)) {
                restoreToIdleInternal(target, "module-disabled-on-sleep");
                return;
            }
            ensurePreDrawHook(target);
            if (fromLockscreen
                    && mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                return;
            }
            if (!fromLockscreen
                    && mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                releaseSleepVeil("non-lockscreen-already-hidden");
                enforceHiddenIfNeeded(target);
                return;
            }
            cancelFrameLoop();
            generation++;
            final int gen = generation;
            directGoneActive = false;
            wakeHeadStartScheduled = false;
            blurReleaseCommitScheduled = false;
            sleepVeilHoldActive = false;
            sleepAodSettled = !fromLockscreen;

            boolean visibleAndShown = target != null
                    && target.getVisibility() == View.VISIBLE
                    && target.isShown()
                    && target.getAlpha() > 0.02f;
            if (target != null && mode == LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                systemWantedVisibility = target.getVisibility();
                float liveAlpha = target.getAlpha();
                savedBaseAlpha = (LockscreenStackAodTransitionPolicy.isFinite(liveAlpha)
                        && liveAlpha > 0.05f)
                        ? LockscreenStackAodTransitionPolicy.clamp01(liveAlpha)
                        : 1.0f;
            }

            if (LockscreenStackAodTransitionPolicy.shouldStartSleepFade(
                    true, true, fromLockscreen, visibleAndShown)) {
                mode = LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING;
                phaseStartUptimeMs = SystemClock.uptimeMillis();
                sleepVeilAlpha = 0.0f;
                sleepVeilMounted = mountSleepVeilForStack(target);
                currentMultiplier = LockscreenStackAodTransitionPolicy.computeSleepStackMultiplier(
                        0L, sleepVeilMounted);
                if (sleepVeilMounted) {
                    applySleepVeilAlpha(0.0f, true);
                    applyManagedAlpha(target, savedBaseAlpha);
                }
                scheduleFrameLoop();
                PixelAodLog.i("started lockscreen notification stack sleep veil"
                        + " veilMounted=" + sleepVeilMounted
                        + " baseAlpha=" + savedBaseAlpha
                        + " reason=" + reason);
                // Safety commit if Choreographer stalls after display turn-off.
                MAIN.postDelayed(() -> {
                    if (gen == generation
                            && mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                        commitAodHiddenInternal(
                                resolveStackWithFallback(target),
                                "sleep-veil-safety-commit",
                                sleepVeilMounted);
                    }
                }, LockscreenStackAodTransitionPolicy.SLEEP_VEIL_DURATION_MILLIS + 120L);
                return;
            }

            commitAodHiddenInternal(target, "immediate-sleep-hide:" + reason, false);
        });
    }

    static void onAodSessionEntering(
            Context context,
            View stack,
            boolean isLockscreenProcess2002,
            String reason) {
        runOnMain(() -> {
            View target = resolveStackWithFallback(stack);
            Context ctx = resolveContext(context, target);
            if (!isCustomAodEnabled(ctx)) {
                return;
            }
            ensurePreDrawHook(target);
            sleepAodSettled = true;
            if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                if (!isLockscreenProcess2002) {
                    commitAodHiddenInternal(target, "non-2002-override:" + reason, false);
                }
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                enforceHiddenIfNeeded(target);
                return;
            }
            if (isLockscreenProcess2002
                    && target != null
                    && target.getVisibility() == View.VISIBLE
                    && target.isShown()
                    && target.getAlpha() > 0.02f) {
                onStartedGoingToSleep(ctx, target, true, reason);
                sleepAodSettled = true;
                return;
            }
            commitAodHiddenInternal(target, reason, false);
        });
    }

    static void onAodDreamStarted(View stack, String reason) {
        runOnMain(() -> {
            View target = resolveStackWithFallback(stack);
            sleepAodSettled = true;
            if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                enforceHiddenIfNeeded(target);
                return;
            }
            Context ctx = resolveContext(null, target);
            if (isCustomAodEnabled(ctx)
                    && (ctx == null || !PixelAodClockView.isDeviceInteractive(ctx))) {
                commitAodHiddenInternal(target, "dream-start:" + reason, false);
            }
        });
    }

    static void onSteadyDozeReached(View stack, String reason) {
        runOnMain(() -> {
            View target = resolveStackWithFallback(stack);
            sleepAodSettled = true;
            Context ctx = resolveContext(null, target);
            if (ctx != null && PixelAodClockView.isDeviceInteractive(ctx)) {
                return;
            }
            boolean panelInLowPowerDoze = reason != null
                    && reason.startsWith("AODDisplayUtil#onScreenStateChanged(");
            if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                if (target != null && target.getVisibility() == View.VISIBLE
                        && currentMultiplier
                                > LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA) {
                    if (sleepVeilMounted) {
                        sleepVeilAlpha = 1.0f;
                        applySleepVeilAlpha(1.0f, true);
                    }
                    currentMultiplier = LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA;
                    applyCurrentFadeFrame(target);
                    final int gen = generation;
                    MAIN.post(() -> {
                        if (gen == generation
                                && mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                            commitAodHiddenInternal(
                                    resolveStackWithFallback(target),
                                    "steady-doze:" + reason,
                                    sleepVeilMounted && !panelInLowPowerDoze);
                        }
                    });
                    return;
                }
                commitAodHiddenInternal(
                        target,
                        "steady-doze:" + reason,
                        sleepVeilMounted && !panelInLowPowerDoze);
            } else if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                if (panelInLowPowerDoze && (sleepVeilHoldActive || sleepVeilMounted)) {
                    releaseSleepVeil("panel-doze:" + reason);
                }
                enforceHiddenIfNeeded(target);
            }
        });
    }

    static void onStartedWakingUp(Context context, View stack, String reason) {
        runOnMain(() -> {
            View target = resolveStackWithFallback(stack);
            ensurePreDrawHook(target);
            if (mode == LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                if (sleepVeilMounted || clockBranchElevated) {
                    releaseSleepVeil("idle-wake-cleanup:" + reason);
                }
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    || mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING
                    || mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_VEIL_REVERSING) {
                return;
            }
            boolean aodSettled = sleepAodSettled
                    || PixelAodClockView.isAodActive()
                    || PixelStandaloneAodHostController.isEarlyEntryActive();
            boolean veilWasActive = sleepVeilMounted;
            float veilAlphaSnapshot = sleepVeilAlpha;
            float stackMultiplierSnapshot = currentMultiplier;
            cancelFrameLoop();
            generation++;
            final int gen = generation;
            wakeHeadStartScheduled = false;
            blurReleaseCommitScheduled = false;
            sleepVeilHoldActive = false;
            savedBaseAlpha = 1.0f;

            if (!LockscreenStackAodTransitionPolicy.shouldHoldOnWakeStart(mode, aodSettled)) {
                if (veilWasActive
                        && veilAlphaSnapshot > 0.01f
                        && stackMultiplierSnapshot
                                > LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA) {
                    mode = LockscreenStackAodTransitionPolicy.Mode.WAKE_VEIL_REVERSING;
                    phaseStartUptimeMs = SystemClock.uptimeMillis();
                    wakeVeilStartAlpha = LockscreenStackAodTransitionPolicy.clamp01(
                            veilAlphaSnapshot);
                    currentMultiplier = 1.0f;
                    if (target != null) {
                        applyManagedAlpha(target, savedBaseAlpha);
                    }
                    scheduleFrameLoop();
                    PixelAodLog.i("reversing lockscreen sleep veil on rapid wake"
                            + " startVeilAlpha=" + wakeVeilStartAlpha
                            + " reason=" + reason);
                    MAIN.postDelayed(() -> {
                        if (gen == generation
                                && mode == LockscreenStackAodTransitionPolicy
                                        .Mode.WAKE_VEIL_REVERSING) {
                            restoreToIdleInternal(
                                    resolveStackWithFallback(target),
                                    "wake-veil-reverse-safety");
                        }
                    }, LockscreenStackAodTransitionPolicy.WAKE_RAPID_REVERSE_DURATION_MILLIS + 120L);
                    return;
                }
                releaseSleepVeil("rapid-sleep-abort:" + reason);
                beginWakeFadeInternal(
                        target,
                        stackMultiplierSnapshot,
                        LockscreenStackAodTransitionPolicy.WAKE_RAPID_REVERSE_DURATION_MILLIS,
                        "rapid-sleep-abort:" + reason);
                return;
            }

            releaseSleepVeil("wake-hold:" + reason);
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
                        resolveStackWithFallback(target),
                        LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA,
                        LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS,
                        "wake-hold-max-wait");
            }, LockscreenStackAodTransitionPolicy.WAKE_HOLD_MAX_WAIT_MILLIS);

            MAIN.postDelayed(() -> {
                if (gen == generation
                        && mode != LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                    restoreToIdleInternal(
                            resolveStackWithFallback(target), "wake-safety-restore");
                }
            }, LockscreenStackAodTransitionPolicy.WAKE_SAFETY_RESTORE_MILLIS);
        });
    }

    static void onAodDreamStopped(View stack, boolean directGone, String reason) {
        runOnMain(() -> {
            View target = resolveStackWithFallback(stack);
            if (mode == LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                if (sleepVeilMounted || clockBranchElevated) {
                    releaseSleepVeil("dream-stop-idle-cleanup:" + reason);
                }
                return;
            }
            if (directGone || directGoneActive) {
                directGoneActive = true;
                releaseSleepVeil("direct-gone:" + reason);
                final int gen = generation;
                MAIN.postDelayed(() -> {
                    if (gen == generation && mode != LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                        restoreToIdleInternal(
                                resolveStackWithFallback(target),
                                "direct-gone-complete:" + reason);
                    }
                }, LockscreenStackAodTransitionPolicy.DIRECT_GONE_RESTORE_DELAY_MILLIS);
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                // Guard against spurious non-interactive DreamService stops while staying in AOD.
                Context ctx = resolveContext(null, target);
                boolean interactiveOrWaking = ctx == null
                        || PixelAodClockView.isDeviceInteractive(ctx)
                        || PixelUdfpsController.isWakingFromDoze();
                if (!interactiveOrWaking) {
                    enforceHiddenIfNeeded(target);
                    PixelAodLog.i("ignored non-interactive dream-stop in AOD_HIDDEN"
                            + " reason=" + reason);
                    return;
                }
                onStartedWakingUp(ctx, target, "dream-stop-wake:" + reason);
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
                releaseSleepVeil("keyguard-going-away:" + reason);
                final int gen = generation;
                final View target = resolveStackWithFallback(stack);
                MAIN.postDelayed(() -> {
                    if (gen == generation && mode != LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                        restoreToIdleInternal(
                                resolveStackWithFallback(target),
                                "keyguard-going-away-restore:" + reason);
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
            View target = resolveStackWithFallback(stack);
            if (toName != null && "GONE".equalsIgnoreCase(toName.trim())) {
                if ("FINISHED".equalsIgnoreCase(phaseName)) {
                    if (mode != LockscreenStackAodTransitionPolicy.Mode.IDLE
                            || sleepVeilMounted || clockBranchElevated) {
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
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN
                    && progressSnapshot.direction
                            == NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT
                    && ("STARTED".equalsIgnoreCase(phaseName)
                            || "RUNNING".equalsIgnoreCase(phaseName))) {
                onStartedWakingUp(null, target, "leaving-ambient:" + fromName);
            }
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
            View target = resolveStackWithFallback(stack);
            Context ctx = resolveContext(context, target);
            if ((mode != LockscreenStackAodTransitionPolicy.Mode.IDLE
                    && mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    && mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING
                    && mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_VEIL_REVERSING)
                    && ctx != null
                    && PixelAodClockView.isDeviceInteractive(ctx)) {
                restoreToIdleInternal(target, reason);
            } else if (mode == LockscreenStackAodTransitionPolicy.Mode.IDLE
                    && (sleepVeilMounted || clockBranchElevated)
                    && ctx != null
                    && PixelAodClockView.isDeviceInteractive(ctx)) {
                releaseSleepVeil("force-restore-idle:" + reason);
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
        final View target = resolveStackWithFallback(stack);
        MAIN.postDelayed(() -> {
            if (gen != generation
                    || mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    || directGoneActive) {
                return;
            }
            beginWakeFadeInternal(
                    resolveStackWithFallback(target),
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
        releaseSleepVeil("begin-wake-fade:" + reason);
        View target = resolveStackWithFallback(stack);
        ensurePreDrawHook(target);
        cancelFrameLoop();
        mode = LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING;
        phaseStartUptimeMs = SystemClock.uptimeMillis();
        wakeStartMultiplier = LockscreenStackAodTransitionPolicy.clamp01(
                Math.max(LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA, startMultiplier));
        wakeFadeDurationMs = Math.max(60L, durationMillis);
        currentMultiplier = wakeStartMultiplier;

        if (target != null) {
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
        View stack = resolveStackWithFallback(null);
        long now = SystemClock.uptimeMillis();
        long elapsed = Math.max(0L, now - phaseStartUptimeMs);

        if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_VEIL_REVERSING) {
            sleepVeilAlpha = LockscreenStackAodTransitionPolicy.computeWakeVeilReverseAlpha(
                    wakeVeilStartAlpha,
                    elapsed,
                    LockscreenStackAodTransitionPolicy.WAKE_RAPID_REVERSE_DURATION_MILLIS);
            applySleepVeilAlpha(sleepVeilAlpha, sleepVeilAlpha > 0.001f);
            if (elapsed >= LockscreenStackAodTransitionPolicy.WAKE_RAPID_REVERSE_DURATION_MILLIS
                    || sleepVeilAlpha <= 0.001f) {
                restoreToIdleInternal(stack, "wake-veil-reverse-complete");
                return;
            }
            scheduleFrameLoop();
            return;
        }

        if (stack == null) {
            if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING) {
                restoreToIdleInternal(null, "missing-stack-during-wake");
            }
            return;
        }

        if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
            if (sleepVeilMounted) {
                sleepVeilAlpha = LockscreenStackAodTransitionPolicy.computeSleepVeilAlpha(elapsed);
                applySleepVeilAlpha(sleepVeilAlpha, true);
            }
            currentMultiplier = LockscreenStackAodTransitionPolicy.computeSleepStackMultiplier(
                    elapsed, sleepVeilMounted);
            if (sleepVeilMounted
                    && currentMultiplier
                            > LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA) {
                // Keep notification cards 100% opaque under the black veil until solid black.
                float desired = LockscreenStackAodTransitionPolicy.clamp01(savedBaseAlpha);
                if (Math.abs(stack.getAlpha() - desired) > 0.003f) {
                    applyManagedAlpha(stack, desired);
                }
            } else {
                applyCurrentFadeFrame(stack);
            }
            if (LockscreenStackAodTransitionPolicy.hasSleepFadeReachedBlurRelease(elapsed)) {
                if (!blurReleaseCommitScheduled) {
                    blurReleaseCommitScheduled = true;
                    final int gen = generation;
                    final boolean holdVeil = sleepVeilMounted;
                    // Wait one post-draw frame after the 0.008f blur-release frame so
                    // Card.drawInRow / CardBlurCompositeDrawable#draw executes disableBlur()
                    // underneath the opaque black veil before switching to INVISIBLE.
                    Choreographer.getInstance().postFrameCallback(frameTimeNanos -> {
                        if (gen == generation
                                && mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING) {
                            commitAodHiddenInternal(
                                    resolveStackWithFallback(stack),
                                    holdVeil ? "sleep-veil-complete" : "sleep-fade-complete",
                                    holdVeil);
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
                if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING
                        && LockscreenStackAodTransitionPolicy.isFinite(liveAlpha)) {
                    savedBaseAlpha = LockscreenStackAodTransitionPolicy.clamp01(liveAlpha);
                }
            }
            float desired = LockscreenStackAodTransitionPolicy.clamp01(
                    savedBaseAlpha * currentMultiplier);
            if (Math.abs(liveAlpha - desired) > 0.003f) {
                applyManagedAlpha(stack, desired);
                if (!sleepVeilMounted
                        || currentMultiplier
                                <= LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA) {
                    invalidateStackBlurChildren(stack);
                }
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

    private static void commitAodHiddenInternal(View stack, String reason, boolean holdVeil) {
        cancelFrameLoop();
        blurReleaseCommitScheduled = false;
        mode = LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN;
        currentMultiplier = 0.0f;
        View target = resolveStackWithFallback(stack);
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
        } else {
            managedHidden = true;
        }
        boolean holding = holdVeil && sleepVeilMounted;
        if (holding) {
            sleepVeilAlpha = 1.0f;
            applySleepVeilAlpha(1.0f, true);
            sleepVeilHoldActive = true;
            final int gen = generation;
            MAIN.postDelayed(() -> {
                if (gen == generation
                        && mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN
                        && sleepVeilHoldActive) {
                    releaseSleepVeil("post-opaque-hold-complete");
                }
            }, LockscreenStackAodTransitionPolicy.SLEEP_VEIL_POST_OPAQUE_HOLD_MILLIS);
        } else {
            releaseSleepVeil("commit-aod-hidden:" + reason);
        }
        PixelAodLog.i("committed lockscreen notification stack AOD_HIDDEN"
                + " holdVeil=" + holding
                + " hasStack=" + (target != null)
                + " reason=" + reason);
    }

    private static void enforceHiddenIfNeeded(View stack) {
        View target = resolveStackWithFallback(stack);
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

        releaseSleepVeil("restore-idle:" + reason);
        restoreAllTrackedFrostedDrawables();
        View target = resolveStackWithFallback(stack);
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

    private static boolean mountSleepVeilForStack(View stack) {
        if (stack == null) {
            return false;
        }
        View clockHost = PixelClockPluginHostController.findActivePrimaryHostView();
        if (clockHost == null) {
            return false;
        }
        LcaBranches branches = resolveLcaBranches(stack, clockHost);
        if (branches == null || branches.lca == null
                || branches.stackBranch == null
                || branches.clockBranch == null
                || branches.stackBranch == branches.clockBranch) {
            return false;
        }
        ViewGroup lca = branches.lca;
        View clockBranch = branches.clockBranch;

        View veil = sleepVeilRef.get();
        ViewGroup currentParent = sleepVeilParentRef.get();
        if (veil != null && currentParent != lca) {
            try {
                if (veil.getParent() instanceof ViewGroup) {
                    ((ViewGroup) veil.getParent()).removeView(veil);
                }
            } catch (Throwable ignored) {
            }
            veil = null;
        }
        if (veil == null) {
            for (int i = 0; i < lca.getChildCount(); i++) {
                View child = lca.getChildAt(i);
                if (child != null && SLEEP_VEIL_TAG.equals(child.getTag())) {
                    veil = child;
                    break;
                }
            }
        }
        if (veil == null) {
            Context ctx = lca.getContext();
            if (ctx == null) {
                return false;
            }
            veil = new View(ctx);
            veil.setTag(SLEEP_VEIL_TAG);
            veil.setBackgroundColor(Color.BLACK);
            veil.setOutlineProvider(null);
            veil.setClickable(false);
            veil.setFocusable(false);
            veil.setFocusableInTouchMode(false);
            veil.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            veil.setAlpha(0.0f);
            veil.setVisibility(View.GONE);
            veil.setElevation(0.0f);
            ViewGroup.LayoutParams lp = (lca instanceof FrameLayout)
                    ? new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT)
                    : new ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT);
            try {
                lca.addView(veil, lp);
            } catch (Throwable t) {
                PixelAodLog.log("failed to mount lockscreen sleep veil", t);
                return false;
            }
        }
        sleepVeilRef = new WeakReference<>(veil);
        sleepVeilParentRef = new WeakReference<>(lca);

        View prevClockBranch = savedClockBranchRef.get();
        if (clockBranchElevated && prevClockBranch != clockBranch) {
            restoreClockBranchTranslationZ();
        }
        if (!clockBranchElevated) {
            savedClockBranchRef = new WeakReference<>(clockBranch);
            savedClockBranchTranslationZ = clockBranch.getTranslationZ();
        }

        float maxNonClockZ = 0.0f;
        int childCount = lca.getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = lca.getChildAt(i);
            if (child == null || child == veil || child == clockBranch) {
                continue;
            }
            float z = child.getZ();
            if (LockscreenStackAodTransitionPolicy.isFinite(z) && z > maxNonClockZ) {
                maxNonClockZ = z;
            }
        }
        float veilZ = maxNonClockZ + 1.0f;
        float targetClockZ = veilZ + 1.0f;
        veil.setElevation(0.0f);
        veil.setTranslationZ(veilZ);
        if (clockBranch.getZ() < targetClockZ) {
            clockBranch.setTranslationZ(targetClockZ - clockBranch.getElevation());
            clockBranchElevated = true;
        }
        return true;
    }

    private static LcaBranches resolveLcaBranches(View stack, View clockHost) {
        if (stack == null || clockHost == null) {
            return null;
        }
        Map<View, View> stackBranchByAncestor = new WeakHashMap<>();
        View child = stack;
        ViewParent parent = stack.getParent();
        for (int depth = 0; depth < MAX_ANCESTOR_DEPTH && parent instanceof ViewGroup; depth++) {
            ViewGroup pg = (ViewGroup) parent;
            stackBranchByAncestor.put(pg, child);
            child = pg;
            parent = pg.getParent();
        }
        child = clockHost;
        parent = clockHost.getParent();
        for (int depth = 0; depth < MAX_ANCESTOR_DEPTH && parent instanceof ViewGroup; depth++) {
            ViewGroup pg = (ViewGroup) parent;
            View stackBranch = stackBranchByAncestor.get(pg);
            if (stackBranch != null) {
                return new LcaBranches(pg, stackBranch, child);
            }
            child = pg;
            parent = pg.getParent();
        }
        return null;
    }

    private static void applySleepVeilAlpha(float alpha, boolean visible) {
        View veil = sleepVeilRef.get();
        if (veil == null) {
            return;
        }
        float clamped = LockscreenStackAodTransitionPolicy.clamp01(alpha);
        veil.setAlpha(clamped);
        int targetVis = visible ? View.VISIBLE : View.GONE;
        if (veil.getVisibility() != targetVis) {
            veil.setVisibility(targetVis);
        }
    }

    private static void releaseSleepVeil(String reason) {
        boolean hadVeil = sleepVeilMounted || sleepVeilHoldActive;
        sleepVeilMounted = false;
        sleepVeilHoldActive = false;
        sleepVeilAlpha = 0.0f;
        View veil = sleepVeilRef.get();
        if (veil != null) {
            veil.setAlpha(0.0f);
            if (veil.getVisibility() != View.GONE) {
                veil.setVisibility(View.GONE);
            }
        }
        restoreClockBranchTranslationZ();
        if (hadVeil) {
            PixelAodLog.i("released lockscreen sleep veil reason=" + reason);
        }
    }

    private static void restoreClockBranchTranslationZ() {
        if (!clockBranchElevated) {
            return;
        }
        View clockBranch = savedClockBranchRef.get();
        if (clockBranch != null) {
            clockBranch.setTranslationZ(savedClockBranchTranslationZ);
        }
        savedClockBranchRef = new WeakReference<>(null);
        savedClockBranchTranslationZ = 0.0f;
        clockBranchElevated = false;
    }

    private static View resolveStackWithFallback(View candidate) {
        if (candidate != null) {
            trackedStackRef = new WeakReference<>(candidate);
            return candidate;
        }
        View tracked = trackedStackRef.get();
        if (tracked != null) {
            return tracked;
        }
        View clockHost = PixelClockPluginHostController.findActivePrimaryHostView();
        if (clockHost == null) {
            return null;
        }
        View root = clockHost.getRootView();
        if (root == null) {
            return null;
        }
        View found = findStackScrollLayoutRecursive(root, 0);
        if (found != null) {
            trackedStackRef = new WeakReference<>(found);
        }
        return found;
    }

    private static View findStackScrollLayoutRecursive(View view, int depth) {
        if (view == null || depth > MAX_ROOT_LOOKUP_DEPTH) {
            return null;
        }
        if (view.getClass().getName().endsWith(NSSL_CLASS_SUFFIX)) {
            return view;
        }
        if (!(view instanceof ViewGroup) || depth == MAX_ROOT_LOOKUP_DEPTH) {
            return null;
        }
        ViewGroup group = (ViewGroup) view;
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View found = findStackScrollLayoutRecursive(group.getChildAt(i), depth + 1);
            if (found != null) {
                return found;
            }
        }
        return null;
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

    private static void ensurePreDrawHook(View stack) {
        View target = resolveStackWithFallback(stack);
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
