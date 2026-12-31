package dev.codex.pixelaod;

import android.content.Context;
import android.graphics.Color;
import android.graphics.RectF;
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
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates {@code NotificationStackScrollLayout} visibility/alpha across Lockscreen <-> AOD
 * transitions so:
 * <ul>
 *   <li>2002 Lockscreen sleep matches {@code main v0.1.82}: cards never linger or fade out over
 *       the darkening wallpaper. On frame 0, tracked frosted/blur drawables are zeroed and the
 *       stack commits {@code AOD_HIDDEN} ({@code INVISIBLE}, {@code alpha=0}) immediately so no
 *       blur ghost pops back during {@code LOCKSCREEN -> DOZING}.</li>
 *   <li>Wake from AOD holds the stack strictly hidden in {@code WAKE_HOLD} while the display is
 *       still in DOZE, while UDFPS auth overlay is active ({@code blocksPixelContent()}), or
 *       while a finger is down on the fingerprint sensor. Only once those gates clear on an
 *       interactive {@code STATE_ON} display does the stack fade in smoothly after the wallpaper
 *       head start.</li>
 *   <li>2001 non-lockscreen sleep hides the stack immediately so lockscreen cards never leak
 *       into non-lockscreen AOD entry or steady DOZE.</li>
 * </ul>
 */
final class LockscreenStackAodTransitionController {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String NSSL_CLASS_SUFFIX = "NotificationStackScrollLayout";
    private static final int MAX_VIEW_TRAVERSAL_DEPTH = 12;
    private static final int MAX_ROOT_LOOKUP_DEPTH = 14;
    private static final long DEFERRED_WAKE_RECHECK_MILLIS = 140L;

    private static volatile LockscreenStackAodTransitionPolicy.Mode mode =
            LockscreenStackAodTransitionPolicy.Mode.IDLE;
    private static int generation = 1;
    private static long phaseStartUptimeMs;
    private static long wakeFadeDurationMs =
            LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS;
    private static float wakeStartMultiplier = LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA;
    private static float savedBaseAlpha = 1.0f;
    private static float currentMultiplier = 1.0f;
    private static float lastAppliedManagedAlpha = Float.NaN;
    private static boolean managedHidden;
    private static int systemWantedVisibility = View.VISIBLE;
    private static boolean sleepAodSettled;
    private static boolean wakeHeadStartScheduled;
    private static boolean wakeTransitionReady;
    private static boolean wakingFromScreenOff;
    private static boolean offToLockscreenTransitionObserved;
    private static boolean directGoneActive;
    private static volatile boolean applyingInternal;

    private static WeakReference<View> trackedStackRef = new WeakReference<>(null);
    private static WeakReference<ViewTreeObserver> attachedVtoRef = new WeakReference<>(null);
    private static boolean frameCallbackPosted;

    private static final Map<Drawable, Integer> SCALED_FROSTED_DRAWABLES = new WeakHashMap<>();
    private static final List<FrostedFadeTarget> ACTIVE_FADE_TARGETS = new ArrayList<>();
    private static final List<WeakReference<View>> ACTIVE_BLUR_HOST_VIEWS = new ArrayList<>();
    private static final Object MISSING_BG_FIELD = new Object();
    private static final ConcurrentHashMap<Class<?>, Object> NOTIFICATION_BG_FIELD_CACHE =
            new ConcurrentHashMap<>();

    private static final class FrostedFadeTarget {
        final WeakReference<Drawable> drawableRef;
        final WeakReference<View> ownerViewRef;
        final boolean cardBlurComposite;
        final int baseAlpha;
        int lastAppliedAlpha = Integer.MIN_VALUE;

        FrostedFadeTarget(Drawable drawable, View ownerView, boolean cardBlurComposite,
                int baseAlpha) {
            this.drawableRef = new WeakReference<>(drawable);
            this.ownerViewRef = new WeakReference<>(ownerView);
            this.cardBlurComposite = cardBlurComposite;
            this.baseAlpha = baseAlpha;
        }
    }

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

    static boolean isManagingStackHidden() {
        LockscreenStackAodTransitionPolicy.Mode m = mode;
        return m == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN
                || m == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                || m == LockscreenStackAodTransitionPolicy.Mode.SLEEP_BLUR_RELEASE;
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
            if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_BLUR_RELEASE) {
                if (!fromLockscreen) {
                    commitAodHiddenInternal(target, "non-lockscreen-upgrade:" + reason);
                }
                return;
            }
            if (!fromLockscreen
                    && mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                enforceHiddenIfNeeded(target);
                return;
            }
            cancelFrameLoop();
            generation++;
            directGoneActive = false;
            wakeHeadStartScheduled = false;
            wakeTransitionReady = false;
            wakingFromScreenOff = false;
            offToLockscreenTransitionObserved = false;
            sleepAodSettled = !fromLockscreen;

            if (target != null && mode == LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                systemWantedVisibility = target.getVisibility();
                float liveAlpha = target.getAlpha();
                savedBaseAlpha = (LockscreenStackAodTransitionPolicy.isFinite(liveAlpha)
                        && liveAlpha > 0.05f)
                        ? LockscreenStackAodTransitionPolicy.clamp01(liveAlpha)
                        : 1.0f;
            }

            commitAodHiddenInternal(target, "immediate-sleep-hide:" + reason);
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
            if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_BLUR_RELEASE) {
                if (!isLockscreenProcess2002) {
                    commitAodHiddenInternal(target, "non-2002-override:" + reason);
                }
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                enforceHiddenIfNeeded(target);
                return;
            }
            commitAodHiddenInternal(target, reason);
        });
    }

    static void onAodDreamStarted(View stack, String reason) {
        runOnMain(() -> {
            View target = resolveStackWithFallback(stack);
            sleepAodSettled = true;
            if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_BLUR_RELEASE) {
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                enforceHiddenIfNeeded(target);
                return;
            }
            Context ctx = resolveContext(null, target);
            if (isCustomAodEnabled(ctx)
                    && (ctx == null || !PixelAodClockView.isDeviceInteractive(ctx))) {
                commitAodHiddenInternal(target, "dream-start:" + reason);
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
            if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_BLUR_RELEASE) {
                commitAodHiddenInternal(target, "steady-doze:" + reason);
            } else if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                enforceHiddenIfNeeded(target);
            } else if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    && !isBiometricWakeBlocked()
                    && !PixelAodHook.isWorkshopFpTouchDown()
                    && !PixelAodHook.isPrimaryDisplayStateOn(ctx)) {
                commitAodHiddenInternal(target, "wake-hold-returned-doze:" + reason);
            }
        });
    }

    static void onStartedWakingUp(Context context, View stack, String reason) {
        runOnMain(() -> {
            View target = resolveStackWithFallback(stack);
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
            wakeTransitionReady = false;
            wakingFromScreenOff = !PixelAodClockView.isAodActive()
                    && !PixelStandaloneAodHostController.isEarlyEntryActive();
            offToLockscreenTransitionObserved = false;
            savedBaseAlpha = 1.0f;

            if (!LockscreenStackAodTransitionPolicy.shouldHoldOnWakeStart(mode, aodSettled)) {
                beginWakeFadeInternal(
                        target,
                        LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA,
                        LockscreenStackAodTransitionPolicy.WAKE_RAPID_REVERSE_DURATION_MILLIS,
                        "rapid-sleep-abort:" + reason);
                return;
            }

            mode = LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD;
            phaseStartUptimeMs = SystemClock.uptimeMillis();
            currentMultiplier = 0.0f;
            enforceHiddenIfNeeded(target);
            long maxWaitMs = LockscreenStackAodTransitionPolicy.resolveWakeHoldMaxWaitMillis(
                    wakingFromScreenOff);
            PixelAodLog.i("holding lockscreen notification stack for wallpaper wake"
                    + " authUi=" + isBiometricWakeBlocked()
                    + " fpTouch=" + PixelAodHook.isWorkshopFpTouchDown()
                    + " fromScreenOff=" + wakingFromScreenOff
                    + " maxWaitMs=" + maxWaitMs
                    + " reason=" + reason);

            MAIN.postDelayed(() -> onWakeHoldMaxWaitTick(gen, target), maxWaitMs);
            MAIN.postDelayed(() -> onWakeSafetyRestoreTick(gen, target),
                    LockscreenStackAodTransitionPolicy.WAKE_SAFETY_RESTORE_MILLIS);
        });
    }

    static void onWakeGateStateChanged(Context context, View stack, String reason) {
        runOnMain(() -> {
            if (mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD || directGoneActive) {
                return;
            }
            View target = resolveStackWithFallback(stack);
            Context ctx = resolveContext(context, target);
            boolean authUiActive = isBiometricWakeBlocked();
            boolean fpTouchDown = PixelAodHook.isWorkshopFpTouchDown();
            boolean displayOn = PixelAodHook.isPrimaryDisplayStateOn(ctx);
            boolean interactive = ctx == null || PixelAodClockView.isDeviceInteractive(ctx);
            if (!LockscreenStackAodTransitionPolicy.canRevealWakeFromHold(
                    mode, directGoneActive, authUiActive, fpTouchDown, displayOn, interactive)) {
                enforceHiddenIfNeeded(target);
                return;
            }
            if ((PixelAodClockView.isAodActive() || offToLockscreenTransitionObserved)
                    && !wakeTransitionReady) {
                enforceHiddenIfNeeded(target);
                return;
            }
            scheduleWakeRevealAfterHeadStart(target, "wake-gate-released:" + reason);
        });
    }

    static void onAodDreamStopped(View stack, boolean directGone, String reason) {
        runOnMain(() -> {
            View target = resolveStackWithFallback(stack);
            if (mode == LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                return;
            }
            if (directGone || directGoneActive) {
                directGoneActive = true;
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
                wakeTransitionReady = true;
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
                    || mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    || mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_BLUR_RELEASE) {
                directGoneActive = true;
                wakeHeadStartScheduled = false;
                final int gen = generation;
                final View target = resolveStackWithFallback(stack);
                enforceHiddenIfNeeded(target);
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
            Context ctx = resolveContext(null, target);
            if (toName != null && "GONE".equalsIgnoreCase(toName.trim())) {
                if ("FINISHED".equalsIgnoreCase(phaseName)) {
                    if (mode != LockscreenStackAodTransitionPolicy.Mode.IDLE) {
                        restoreToIdleInternal(target, "keyguard-transition-gone-finished");
                    }
                    return;
                }
                if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD) {
                    directGoneActive = true;
                    enforceHiddenIfNeeded(target);
                    return;
                }
            }
            if (LockscreenStackAodTransitionPolicy.isOffToLockscreenTransition(fromName, toName)) {
                boolean authUiActive = isBiometricWakeBlocked();
                boolean fpTouchDown = PixelAodHook.isWorkshopFpTouchDown();
                boolean displayOn = PixelAodHook.isPrimaryDisplayStateOn(ctx);
                if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN
                        && ("STARTED".equalsIgnoreCase(phaseName)
                                || "RUNNING".equalsIgnoreCase(phaseName))) {
                    onStartedWakingUp(ctx, target, "off-to-lockscreen:" + phaseName);
                }
                if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD) {
                    wakingFromScreenOff = true;
                    offToLockscreenTransitionObserved = true;
                    if (LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromOffToLockscreen(
                            mode,
                            directGoneActive,
                            fromName,
                            toName,
                            transitionValue,
                            phaseName,
                            authUiActive,
                            fpTouchDown,
                            displayOn)) {
                        boolean interactive = ctx == null
                                || PixelAodClockView.isDeviceInteractive(ctx);
                        if (!interactive) {
                            enforceHiddenIfNeeded(target);
                            return;
                        }
                        wakeTransitionReady = true;
                        beginWakeFadeInternal(
                                target,
                                LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA,
                                LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS,
                                "off-to-lockscreen-progress:" + transitionValue);
                        return;
                    }
                    enforceHiddenIfNeeded(target);
                }
                return;
            }
            if (progressSnapshot == null || !progressSnapshot.reliable) {
                return;
            }
            if (progressSnapshot.direction
                    == NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT
                    && ("FINISHED".equalsIgnoreCase(phaseName)
                            || "STARTED".equalsIgnoreCase(phaseName)
                            || "RUNNING".equalsIgnoreCase(phaseName))) {
                wakeTransitionReady = true;
            }
            boolean authUiActive = isBiometricWakeBlocked();
            boolean fpTouchDown = PixelAodHook.isWorkshopFpTouchDown();
            boolean displayOn = PixelAodHook.isPrimaryDisplayStateOn(ctx);
            if (mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN
                    && progressSnapshot.direction
                            == NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT
                    && ("STARTED".equalsIgnoreCase(phaseName)
                            || "RUNNING".equalsIgnoreCase(phaseName))) {
                onStartedWakingUp(ctx, target, "leaving-ambient:" + fromName);
                wakeTransitionReady = true;
            }
            if (LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromTransition(
                    mode,
                    directGoneActive,
                    progressSnapshot.direction,
                    transitionValue,
                    phaseName,
                    authUiActive,
                    fpTouchDown,
                    displayOn)) {
                boolean interactive = ctx == null || PixelAodClockView.isDeviceInteractive(ctx);
                if (!interactive) {
                    enforceHiddenIfNeeded(target);
                    return;
                }
                beginWakeFadeInternal(
                        target,
                        LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA,
                        LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS,
                        "leaving-ambient-progress:" + transitionValue);
                return;
            }
            if (LockscreenStackAodTransitionPolicy.shouldScheduleHeadStartFromTransitionStart(
                    mode,
                    directGoneActive,
                    progressSnapshot.direction,
                    phaseName,
                    authUiActive,
                    fpTouchDown,
                    displayOn)) {
                scheduleWakeRevealAfterHeadStart(target, "leaving-ambient-started:" + fromName);
                return;
            }
            if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    && progressSnapshot.direction
                            == NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT
                    && LockscreenStackAodTransitionPolicy.shouldDeferWakeReveal(
                            authUiActive, fpTouchDown, displayOn)) {
                enforceHiddenIfNeeded(target);
                PixelAodLog.i("deferred lockscreen notification stack wake reveal"
                        + " authUi=" + authUiActive
                        + " fpTouch=" + fpTouchDown
                        + " displayOn=" + displayOn
                        + " phase=" + phaseName);
            }
        });
    }

    static void forceRestoreIfInteractive(Context context, View stack, String reason) {
        runOnMain(() -> {
            View target = resolveStackWithFallback(stack);
            Context ctx = resolveContext(context, target);
            if ((mode != LockscreenStackAodTransitionPolicy.Mode.IDLE
                    && mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    && mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING)
                    && ctx != null
                    && PixelAodClockView.isDeviceInteractive(ctx)
                    && !isBiometricWakeBlocked()
                    && !PixelAodHook.isWorkshopFpTouchDown()
                    && PixelAodHook.isPrimaryDisplayStateOn(ctx)) {
                restoreToIdleInternal(target, reason);
            }
        });
    }

    private static void onWakeHoldMaxWaitTick(int gen, View targetRef) {
        if (gen != generation
                || mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                || directGoneActive) {
            return;
        }
        View target = resolveStackWithFallback(targetRef);
        Context ctx = resolveContext(null, target);
        boolean authUiActive = isBiometricWakeBlocked();
        boolean fpTouchDown = PixelAodHook.isWorkshopFpTouchDown();
        boolean displayOn = PixelAodHook.isPrimaryDisplayStateOn(ctx);
        boolean interactive = ctx == null || PixelAodClockView.isDeviceInteractive(ctx);
        if (LockscreenStackAodTransitionPolicy.shouldDeferWakeReveal(
                authUiActive, fpTouchDown, displayOn) || !interactive) {
            enforceHiddenIfNeeded(target);
            if (!authUiActive && !fpTouchDown && !interactive) {
                commitAodHiddenInternal(target, "wake-hold-max-wait-not-interactive");
            }
            return;
        }
        beginWakeFadeInternal(
                target,
                LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA,
                LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS,
                "wake-hold-max-wait");
    }

    private static void onWakeSafetyRestoreTick(int gen, View targetRef) {
        if (gen != generation || mode == LockscreenStackAodTransitionPolicy.Mode.IDLE) {
            return;
        }
        View target = resolveStackWithFallback(targetRef);
        Context ctx = resolveContext(null, target);
        boolean authUiActive = isBiometricWakeBlocked();
        boolean fpTouchDown = PixelAodHook.isWorkshopFpTouchDown();
        boolean displayOn = PixelAodHook.isPrimaryDisplayStateOn(ctx);
        boolean interactive = ctx == null || PixelAodClockView.isDeviceInteractive(ctx);
        if (LockscreenStackAodTransitionPolicy.shouldRestoreIdleOnWakeSafetyTimeout(
                directGoneActive, authUiActive, fpTouchDown, displayOn, interactive)) {
            restoreToIdleInternal(target, "wake-safety-restore");
            return;
        }
        if (LockscreenStackAodTransitionPolicy.shouldRehideToAodOnWakeSafetyTimeout(
                directGoneActive, authUiActive, fpTouchDown, displayOn, interactive)) {
            commitAodHiddenInternal(target, "wake-safety-rehide-aod");
            return;
        }
        enforceHiddenIfNeeded(target);
        MAIN.postDelayed(() -> onWakeSafetyRestoreTick(gen, target),
                DEFERRED_WAKE_RECHECK_MILLIS);
    }

    private static void scheduleWakeRevealAfterHeadStart(View stack, String reason) {
        if (wakeHeadStartScheduled || directGoneActive
                || mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD) {
            return;
        }
        View resolved = resolveStackWithFallback(stack);
        Context ctx = resolveContext(null, resolved);
        if (LockscreenStackAodTransitionPolicy.shouldDeferWakeReveal(
                isBiometricWakeBlocked(),
                PixelAodHook.isWorkshopFpTouchDown(),
                PixelAodHook.isPrimaryDisplayStateOn(ctx))) {
            enforceHiddenIfNeeded(resolved);
            return;
        }
        wakeHeadStartScheduled = true;
        final int gen = generation;
        MAIN.postDelayed(() -> {
            if (gen != generation
                    || mode != LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD
                    || directGoneActive) {
                return;
            }
            wakeHeadStartScheduled = false;
            View target = resolveStackWithFallback(resolved);
            Context targetCtx = resolveContext(null, target);
            boolean authUiActive = isBiometricWakeBlocked();
            boolean fpTouchDown = PixelAodHook.isWorkshopFpTouchDown();
            boolean displayOn = PixelAodHook.isPrimaryDisplayStateOn(targetCtx);
            boolean interactive = targetCtx == null
                    || PixelAodClockView.isDeviceInteractive(targetCtx);
            if (!LockscreenStackAodTransitionPolicy.canRevealWakeFromHold(
                    mode, directGoneActive, authUiActive, fpTouchDown, displayOn, interactive)) {
                enforceHiddenIfNeeded(target);
                return;
            }
            beginWakeFadeInternal(
                    target,
                    LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA,
                    LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS,
                    "wallpaper-head-start:" + reason);
        }, LockscreenStackAodTransitionPolicy.resolveWakeHeadStartMillis(wakingFromScreenOff));
    }

    private static void beginWakeFadeInternal(
            View stack,
            float startMultiplier,
            long durationMillis,
            String reason) {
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
            captureWakeFadeTargets(target);
            applyMultiplierToCachedFadeTargets(currentMultiplier);
            if (managedHidden && systemWantedVisibility == View.VISIBLE
                    && target.getVisibility() != View.VISIBLE) {
                applyManagedVisibility(target, View.VISIBLE);
            }
            managedHidden = false;
            invalidateActiveBlurHostViews(target);
        }
        scheduleFrameLoop();
        PixelAodLog.i("started lockscreen notification stack wake fade"
                + " startAlpha=" + currentMultiplier
                + " durationMs=" + wakeFadeDurationMs
                + " cachedTargets=" + ACTIVE_FADE_TARGETS.size()
                + " cachedHosts=" + ACTIVE_BLUR_HOST_VIEWS.size()
                + " reason=" + reason);
    }

    private static void onAnimationFrame() {
        frameCallbackPosted = false;
        View stack = resolveStackWithFallback(null);
        long now = SystemClock.uptimeMillis();
        long elapsed = Math.max(0L, now - phaseStartUptimeMs);

        if (stack == null) {
            if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING) {
                restoreToIdleInternal(null, "missing-stack-during-wake");
            }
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
        if (mode == LockscreenStackAodTransitionPolicy.Mode.SLEEP_BLUR_RELEASE) {
            float desired = LockscreenStackAodTransitionPolicy.clamp01(
                    savedBaseAlpha * LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA);
            if (Math.abs(stack.getAlpha() - desired) > 0.002f) {
                applyManagedAlpha(stack, desired);
            }
            return;
        }
        if (mode == LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING) {
            float liveAlpha = stack.getAlpha();
            if (!Float.isNaN(lastAppliedManagedAlpha)
                    && Math.abs(liveAlpha - lastAppliedManagedAlpha) > 0.005f
                    && LockscreenStackAodTransitionPolicy.isFinite(liveAlpha)) {
                savedBaseAlpha = LockscreenStackAodTransitionPolicy.clamp01(liveAlpha);
            }
            float desired = LockscreenStackAodTransitionPolicy.clamp01(
                    savedBaseAlpha * currentMultiplier);
            if (Math.abs(liveAlpha - desired) > 0.003f) {
                applyManagedAlpha(stack, desired);
                invalidateActiveBlurHostViews(stack);
            }
        }
    }

    private static void applyCurrentFadeFrame(View stack) {
        if (stack == null) {
            return;
        }
        float desired = LockscreenStackAodTransitionPolicy.clamp01(
                savedBaseAlpha * currentMultiplier);
        if (Math.abs(stack.getAlpha() - desired) > 0.001f) {
            applyManagedAlpha(stack, desired);
        }
        applyMultiplierToCachedFadeTargets(currentMultiplier);
    }

    private static void commitAodHiddenInternal(View stack, String reason) {
        cancelFrameLoop();
        clearCachedWakeFadeTargets();
        mode = LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN;
        wakeHeadStartScheduled = false;
        wakeTransitionReady = false;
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
            int clearedBlurs = clearStaleStackBlurRegions(target);
            invalidateStackBlurChildren(target);
            if (target.getParent() instanceof View) {
                ((View) target.getParent()).invalidate();
            }
            final int gen = generation;
            final View followUpTarget = target;
            MAIN.postDelayed(() -> {
                if (gen == generation
                        && mode == LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN) {
                    View live = resolveStackWithFallback(followUpTarget);
                    if (live != null) {
                        int lateCleared = clearStaleStackBlurRegions(live);
                        if (lateCleared > 0) {
                            PixelAodLog.i("cleared late stale stack blur regions count="
                                    + lateCleared);
                        }
                    }
                }
            }, 32L);
            PixelAodLog.i("committed lockscreen notification stack AOD_HIDDEN"
                    + " hasStack=true clearedBlurs=" + clearedBlurs
                    + " reason=" + reason);
            return;
        } else {
            managedHidden = true;
        }
        PixelAodLog.i("committed lockscreen notification stack AOD_HIDDEN"
                + " hasStack=false reason=" + reason);
    }

    private static volatile boolean blurAggregatorResolved;
    private static Field vriBlurAggregatorField;
    private static Field aggDrawablesField;
    private static Method aggOnUpdatedMethod;
    private static Field blurRectField;
    private static Method blurSetRadiusMethod;
    private static Method blurSetAlphaMethod;
    private static Method blurSetColorMethod;
    private static Method viewGetVriMethod;

    private static void resolveBlurAggregatorHandles(View stack) {
        if (blurAggregatorResolved || stack == null) {
            return;
        }
        blurAggregatorResolved = true;
        try {
            viewGetVriMethod = View.class.getDeclaredMethod("getViewRootImpl");
            viewGetVriMethod.setAccessible(true);
            Object vri = viewGetVriMethod.invoke(stack);
            if (vri == null) {
                blurAggregatorResolved = false;
                return;
            }
            Class<?> blurCls = Class.forName(
                    "com.android.internal.graphics.drawable.BackgroundBlurDrawable");
            Class<?> aggCls = Class.forName(
                    "com.android.internal.graphics.drawable.BackgroundBlurDrawable$Aggregator");
            for (Field f : vri.getClass().getDeclaredFields()) {
                if (aggCls.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    vriBlurAggregatorField = f;
                    break;
                }
            }
            for (Field f : aggCls.getDeclaredFields()) {
                if (Collection.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    aggDrawablesField = f;
                    if ("mDrawables".equals(f.getName())) {
                        break;
                    }
                }
            }
            aggOnUpdatedMethod = aggCls.getDeclaredMethod("onBlurDrawableUpdated", blurCls);
            aggOnUpdatedMethod.setAccessible(true);
            for (Field f : blurCls.getDeclaredFields()) {
                if (RectF.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    blurRectField = f;
                    if ("mRect".equals(f.getName())) {
                        break;
                    }
                }
            }
            blurSetRadiusMethod = blurCls.getMethod("setBlurRadius", int.class);
            blurSetRadiusMethod.setAccessible(true);
            blurSetAlphaMethod = blurCls.getMethod("setAlpha", int.class);
            blurSetAlphaMethod.setAccessible(true);
            blurSetColorMethod = blurCls.getMethod("setColor", int.class);
            blurSetColorMethod.setAccessible(true);
            PixelAodLog.i("resolved ViewRootImpl blur aggregator handles"
                    + " aggField=" + (vriBlurAggregatorField != null ? vriBlurAggregatorField.getName() : "null")
                    + " drawablesField=" + (aggDrawablesField != null ? aggDrawablesField.getName() : "null")
                    + " rectField=" + (blurRectField != null ? blurRectField.getName() : "null"));
        } catch (Throwable t) {
            PixelAodLog.log("failed to resolve ViewRootImpl blur aggregator handles", t);
        }
    }

    private static int clearStaleStackBlurRegions(View stack) {
        if (stack == null) {
            return 0;
        }
        resolveBlurAggregatorHandles(stack);
        if (viewGetVriMethod == null || vriBlurAggregatorField == null
                || aggDrawablesField == null || blurRectField == null
                || blurSetRadiusMethod == null || blurSetAlphaMethod == null) {
            return 0;
        }
        int cleared = 0;
        try {
            Object vri = viewGetVriMethod.invoke(stack);
            if (vri == null) {
                return 0;
            }
            Object agg = vriBlurAggregatorField.get(vri);
            if (agg == null) {
                return 0;
            }
            List<Object> snapshot;
            synchronized (agg) {
                Object rawDrawables = aggDrawablesField.get(agg);
                if (!(rawDrawables instanceof Collection<?>)) {
                    return 0;
                }
                snapshot = new ArrayList<>((Collection<?>) rawDrawables);
            }
            View root = stack.getRootView();
            int rootH = root != null && root.getHeight() > 0 ? root.getHeight() : 3200;
            for (Object drawable : snapshot) {
                if (drawable == null) {
                    continue;
                }
                Object rectObj = blurRectField.get(drawable);
                if (!(rectObj instanceof RectF)) {
                    continue;
                }
                RectF rect = (RectF) rectObj;
                if (rect.isEmpty()) {
                    continue;
                }
                // Skip full-screen shade backdrop blur; only clear card/header/shelf regions.
                if (rect.height() >= rootH * 0.85f) {
                    continue;
                }
                blurSetAlphaMethod.invoke(drawable, 0);
                blurSetRadiusMethod.invoke(drawable, 0);
                if (blurSetColorMethod != null) {
                    blurSetColorMethod.invoke(drawable, Color.TRANSPARENT);
                }
                rect.setEmpty();
                if (aggOnUpdatedMethod != null) {
                    aggOnUpdatedMethod.invoke(agg, drawable);
                }
                cleared++;
            }
            if (cleared > 0 && root != null) {
                root.invalidate();
            }
        } catch (Throwable t) {
            PixelAodLog.log("failed to clear stale stack blur regions", t);
        }
        return cleared;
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
        wakeTransitionReady = false;
        directGoneActive = false;
        sleepAodSettled = false;
        currentMultiplier = 1.0f;
        float restoreAlpha = LockscreenStackAodTransitionPolicy.clamp01(savedBaseAlpha);
        savedBaseAlpha = 1.0f;
        lastAppliedManagedAlpha = Float.NaN;

        restoreAllTrackedFrostedDrawables();
        View target = resolveStackWithFallback(stack);
        if (target != null) {
            applyManagedAlpha(target, restoreAlpha);
            lastAppliedManagedAlpha = Float.NaN;
            if (managedHidden && systemWantedVisibility == View.VISIBLE
                    && target.getVisibility() == View.INVISIBLE) {
                applyManagedVisibility(target, View.VISIBLE);
            }
            invalidateActiveBlurHostViews(target);
            PixelAodLog.i("restored lockscreen notification stack to IDLE"
                    + " alpha=" + restoreAlpha
                    + " reason=" + reason);
        }
        clearCachedWakeFadeTargets();
        managedHidden = false;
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

    private static void clearCachedWakeFadeTargets() {
        ACTIVE_FADE_TARGETS.clear();
        ACTIVE_BLUR_HOST_VIEWS.clear();
    }

    private static void captureWakeFadeTargets(View stack) {
        clearCachedWakeFadeTargets();
        if (stack == null) {
            return;
        }
        collectFrostedFadeTargetsRecursive(stack, 0);
    }

    private static void collectFrostedFadeTargetsRecursive(View view, int depth) {
        if (view == null || depth > MAX_VIEW_TRAVERSAL_DEPTH) {
            return;
        }
        if (depth > 0 && view.getVisibility() != View.VISIBLE) {
            return;
        }
        if (depth > 0) {
            boolean foundOnView = collectManagedBlurDrawablesFromView(view);
            if (foundOnView) {
                ACTIVE_BLUR_HOST_VIEWS.add(new WeakReference<>(view));
            }
        }
        if (depth == MAX_VIEW_TRAVERSAL_DEPTH || !(view instanceof ViewGroup)) {
            return;
        }
        ViewGroup group = (ViewGroup) view;
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = group.getChildAt(i);
            if (child != null && child.getVisibility() == View.VISIBLE) {
                collectFrostedFadeTargetsRecursive(child, depth + 1);
            }
        }
    }

    private static boolean collectManagedBlurDrawablesFromView(View view) {
        boolean found = collectManagedBlurDrawable(view.getBackground(), view, 0);
        Drawable bgFieldDrawable = readCachedNotificationBackgroundDrawable(view);
        if (bgFieldDrawable != null && bgFieldDrawable != view.getBackground()) {
            found |= collectManagedBlurDrawable(bgFieldDrawable, view, 0);
        }
        return found;
    }

    private static boolean collectManagedBlurDrawable(
            Drawable drawable,
            View ownerView,
            int layerDepth) {
        if (drawable == null || layerDepth > 3) {
            return false;
        }
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            int count = layers.getNumberOfLayers();
            boolean found = false;
            for (int i = 0; i < count; i++) {
                found |= collectManagedBlurDrawable(layers.getDrawable(i), ownerView,
                        layerDepth + 1);
            }
            return found;
        }
        String clsName = drawable.getClass().getName();
        boolean isFrosted = clsName.contains("FrostedBlurGradientDrawable");
        boolean isComposite = !isFrosted && clsName.contains("CardBlurCompositeDrawable");
        if (!isFrosted && !isComposite) {
            return false;
        }
        Integer base = SCALED_FROSTED_DRAWABLES.get(drawable);
        if (base == null) {
            int current = drawable.getAlpha();
            base = current > 10 ? current : 255;
            SCALED_FROSTED_DRAWABLES.put(drawable, base);
        }
        ACTIVE_FADE_TARGETS.add(new FrostedFadeTarget(drawable, ownerView, isComposite, base));
        return true;
    }

    private static void applyMultiplierToCachedFadeTargets(float multiplier) {
        int count = ACTIVE_FADE_TARGETS.size();
        for (int i = 0; i < count; i++) {
            FrostedFadeTarget target = ACTIVE_FADE_TARGETS.get(i);
            Drawable drawable = target.drawableRef.get();
            if (drawable == null) {
                continue;
            }
            int targetAlpha;
            if (target.cardBlurComposite) {
                targetAlpha = multiplier <= LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA
                        ? 0
                        : target.baseAlpha;
            } else {
                targetAlpha = LockscreenStackAodTransitionPolicy.resolveFrostedDrawableAlpha(
                        target.baseAlpha, multiplier);
            }
            if (targetAlpha != target.lastAppliedAlpha) {
                target.lastAppliedAlpha = targetAlpha;
                drawable.setAlpha(targetAlpha);
                View owner = target.ownerViewRef.get();
                if (owner != null && owner.getVisibility() == View.VISIBLE) {
                    owner.invalidate();
                }
            }
        }
    }

    private static void invalidateActiveBlurHostViews(View stack) {
        if (stack != null) {
            stack.invalidate();
        }
        int count = ACTIVE_BLUR_HOST_VIEWS.size();
        for (int i = 0; i < count; i++) {
            View host = ACTIVE_BLUR_HOST_VIEWS.get(i).get();
            if (host != null && host.getVisibility() == View.VISIBLE) {
                host.invalidate();
            }
        }
    }

    private static Drawable readCachedNotificationBackgroundDrawable(View view) {
        if (view == null) {
            return null;
        }
        Class<?> cls = view.getClass();
        Object cached = NOTIFICATION_BG_FIELD_CACHE.get(cls);
        if (cached == null) {
            if (!cls.getName().endsWith("NotificationBackgroundView")) {
                NOTIFICATION_BG_FIELD_CACHE.put(cls, MISSING_BG_FIELD);
                return null;
            }
            Field resolved = findDeclaredFieldInHierarchy(cls, "mBackground");
            if (resolved == null) {
                resolved = findDeclaredFieldInHierarchy(cls, "mBackgroundDrawable");
            }
            cached = resolved != null ? resolved : MISSING_BG_FIELD;
            NOTIFICATION_BG_FIELD_CACHE.put(cls, cached);
        }
        if (cached == MISSING_BG_FIELD) {
            return null;
        }
        try {
            Object value = ((Field) cached).get(view);
            return value instanceof Drawable ? (Drawable) value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Field findDeclaredFieldInHierarchy(Class<?> cls, String name) {
        Class<?> current = cls;
        while (current != null && current != Object.class) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static void maybeScaleViewFrostedDrawable(View view, float multiplier) {
        scaleIfManagedBlurDrawable(view.getBackground(), multiplier, 0);
        Drawable bgFieldDrawable = readCachedNotificationBackgroundDrawable(view);
        if (bgFieldDrawable != null && bgFieldDrawable != view.getBackground()) {
            scaleIfManagedBlurDrawable(bgFieldDrawable, multiplier, 0);
        }
    }

    private static void scaleIfManagedBlurDrawable(
            Drawable drawable,
            float multiplier,
            int layerDepth) {
        if (drawable == null || layerDepth > 3) {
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

    private static boolean isBiometricWakeBlocked() {
        return PixelAodHook.isBiometricAuthUiActive()
                || PixelAodHook.isAodBiometricTouchSuppressingWake();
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
