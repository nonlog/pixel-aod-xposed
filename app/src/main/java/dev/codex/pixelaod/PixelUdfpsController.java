package dev.codex.pixelaod;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Application;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.view.SurfaceControl;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.Animation;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-display fingerprint (UDFPS) visual and HDR press controller.
 *
 * <p>This class deliberately owns only the replacement glyph and its Pixel press/success visual
 * effects. OPlus still owns the carrier view's visibility, HBM/highlight, optical sensing and
 * power lifecycle. The legacy Pixel controller is never installed by this path.</p>
 */
final class PixelUdfpsController {
    private static final String UI_MECH_CLASS =
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintUiMech";
    private static final String AUTH_CONTROLLER_CLASS =
            "com.oplus.systemui.biometrics.OplusBiometricAuthController";
    private static final String UPDATE_MONITOR_CALLBACK_CLASS =
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintUiMech$updateMonitorCallback$1";
    private static final String BIOMETRIC_UNLOCK_CLASS =
            "com.oplus.systemui.statusbar.phone.OplusBiometricUnlockControllerExImpl";
    private static final String AUTH_RIPPLE_CONTROLLER_CLASS =
            "com.android.systemui.biometrics.AuthRippleController";
    private static final String AUTH_RIPPLE_VIEW_CLASS =
            "com.android.systemui.biometrics.AuthRippleView";
    private static final String FINGERPRINT_UTILS_CLASS =
            "com.oplus.systemui.biometrics.finger.KeyguardFingerprintUtils";
    private static final String FP_UNLOCK_HELPER_CLASS =
            "com.oplus.systemui.biometrics.finger.KeyguardFpUnlockHelper";
    private static final String FP_UNLOCK_HELPER_VM_CALLBACK_CLASS =
            "com.oplus.systemui.biometrics.finger.KeyguardFpUnlockHelper$viewManagerCallback$1";
    private static final String FP_UNLOCK_HELPER_STATE_LISTENER_CLASS =
            "com.oplus.systemui.biometrics.finger.KeyguardFpUnlockHelper$stateListener$1";
    private static final String RAPID_UNLOCK_UTILS_CLASS =
            "com.oplus.keyguard.utils.KeyguardRapidUnlockUtils";
    private static final String RAPID_UNLOCK_UTILS_COMPANION_CLASS =
            "com.oplus.keyguard.utils.KeyguardRapidUnlockUtils$Companion";
    private static final String FP_LAYER_NAME =
            PixelUdfpsPostShadeRecoveryPolicy.FP_LAYER_NAME;
    private static final String FPP_LAYER_NAME =
            PixelUdfpsPostShadeRecoveryPolicy.FPP_LAYER_NAME;
    private static final String ICON_CLASS =
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintIcon";
    private static final String PRESSED_ICON_CLASS =
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintPressedIcon";
    private static final String[] ASYNC_RUNNABLE_CLASSES = {
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintUiMech$1",
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintUiMech$fpIconShow$2",
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintUiMech$restoreIconDrawable$1",
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintUiMech$touchEvent$2",
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintUiMech$updateFpColor$1",
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintUiMech$updateFpColor$3"
    };
    // State-refresh surface for OnScreenFingerprintUiMech.
    private static final String[] VISUAL_METHODS = {
            "loadAnimDrawables",
            "restoreIconDrawable",
            "restoreIconDrawableDark",
            "updateFpIconColor",
            "updateFpColor",
            "updateFpIconState",
            "fpIconShow",
            "setVisibilityInAOD",
            "notifyShowAodIcon",
            "notifyHideAodIcon",
            "notifyHighlightVisibleUpdate",
            "setOnDozeState",
            "setOnDreamingStart",
            "onDreamingStart",
            "onScreenTurnedOff",
            "onDreamingStopped",
            "onStartedWakingUp",
            "onScreenTurningOn",
            "onScreenTurnedOff",
            "onScreenTurnedOn",
            "startToAnimInDream",
            "onFpTouch",
            "setTouchDownNow",
            "stopOpticalAnimation",
            "stopPressedAnimation"
    };
    private static final String[] SHOW_METHODS = {
            "showUdfpsOverlay",
            "fpIconShow",
            "notifyShowAodIcon",
            "showFingerprintIconTemporarily",
            "setFpIconVisibilityInAOD",
            "setVisibilityInAOD",
            "showOrHideFingerprintIconTemporarily"
    };
    private static final String[] HIDE_METHODS = {
            "hideUdfpsOverlay",
            "fpIconHide",
            "notifyHideAodIcon",
            "hideFingerprintIcon",
            "hideFingerprintIconTemporarily",
            "setFpIconVisibilityInAOD",
            "setFingerprintIconShow",
            "setVisibilityInAOD",
            "showOrHideFingerprintIconTemporarily"
    };
    private static final long[] DISCOVERY_RETRY_DELAYS_MS = {
            0L, 16L, 48L, 120L, 250L, 500L, 1_000L
    };

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<ImageView, Drawable> ORIGINAL_DRAWABLES = new WeakHashMap<>();
    private static final Map<ImageView, Drawable> ORIGINAL_BACKGROUNDS = new WeakHashMap<>();
    private static final Map<ImageView, ColorStateList> ORIGINAL_TINTS = new WeakHashMap<>();
    private static final Map<ImageView, ColorFilter> ORIGINAL_FILTERS = new WeakHashMap<>();
    private static final Map<ImageView, ImageView.ScaleType> ORIGINAL_SCALE_TYPES =
            new WeakHashMap<>();
    private static final Map<ImageView, Float> ORIGINAL_SCALE_X = new WeakHashMap<>();
    private static final Map<ImageView, Float> ORIGINAL_SCALE_Y = new WeakHashMap<>();
    private static final Map<ImageView, PixelUdfpsDrawable> DRAWABLES = new WeakHashMap<>();
    private static final Map<ImageView, Drawable> ORIGINAL_PRESSED_DRAWABLES =
            new WeakHashMap<>();
    private static final Map<ImageView, Drawable> ORIGINAL_PRESSED_BACKGROUNDS =
            new WeakHashMap<>();
    private static final Map<ImageView, ColorStateList> ORIGINAL_PRESSED_TINTS =
            new WeakHashMap<>();
    private static final Map<ImageView, ColorFilter> ORIGINAL_PRESSED_FILTERS =
            new WeakHashMap<>();
    private static final Map<ImageView, Float> ORIGINAL_PRESSED_ALPHAS = new WeakHashMap<>();
    private static final Map<ImageView, Boolean> PRESSED_TOUCH_STATES = new WeakHashMap<>();
    private static final Map<Object, PixelUdfpsStateMachine> STATES = new WeakHashMap<>();
    private static final Map<Object, String> LAST_STATE_LOGS = new WeakHashMap<>();
    private static final Map<Object, PendingRefresh> PENDING_REFRESHES = new WeakHashMap<>();
    private static final Map<Object, Integer> DISCOVERY_ATTEMPTS = new WeakHashMap<>();
    private static final Map<Object, Runnable> DISCOVERY_RUNNABLES = new WeakHashMap<>();
    private static final Map<ImageView, ValueAnimator> EXIT_ANIMATORS = new WeakHashMap<>();
    private static final ThreadLocal<Boolean> IN_NOTIFY_HIDE_AOD_ICON = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_PRIMARY_DRAWABLE_SWAP = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_PRIMARY_ALPHA_PROMOTION = new ThreadLocal<>();
    private static final AtomicBoolean DISPLAY_LISTENER_REGISTERED = new AtomicBoolean(false);
    private static final AtomicBoolean WAKING_FROM_DOZE = new AtomicBoolean(false);
    private static final AtomicInteger LAST_OBSERVED_DISPLAY_STATE =
            new AtomicInteger(Display.STATE_UNKNOWN);
    private static final Map<ImageView, PixelUdfpsGlowOverlay> GLOW_OVERLAYS = new WeakHashMap<>();
    private static final Map<ImageView, View.OnAttachStateChangeListener> HDR_ATTACH_LISTENERS = new WeakHashMap<>();
    private static final Map<ImageView, HdrSurfaceState> LAST_HDR_SURFACE_STATES =
            new WeakHashMap<>();
    private static final Map<ImageView, Integer> HDR_SURFACE_RETRY_ATTEMPTS = new WeakHashMap<>();
    private static final Map<ImageView, Runnable> HDR_SURFACE_RETRY_RUNNABLES = new WeakHashMap<>();
    private static final Map<View, Runnable> SURFACE_SHOW_RESYNC_RUNNABLES =
            new WeakHashMap<>();
    private static final Map<Object, String> LAST_PRESSED_CARRIER_LOGS = new WeakHashMap<>();
    private static final Map<ImageView, PixelUdfpsDimmedIconOverlay> DIMMED_OVERLAYS = new WeakHashMap<>();
    private static final long[] POST_SHADE_RECOVERY_DELAYS_MS = { 24L, 75L, 170L, 320L };
    private static final AtomicInteger POST_SHADE_RECOVERY_GENERATION = new AtomicInteger(0);
    private static volatile WeakReference<Object> lastUiMech = new WeakReference<>(null);
    private static volatile WeakReference<Object> lastAuthController = new WeakReference<>(null);
    private static volatile WeakReference<Object> lastFpUnlockHelper = new WeakReference<>(null);
    private static volatile boolean lastObservedShadeOrQsOpen;
    private static volatile float lastObservedUdfpsIconTopOnScreenPx = Float.NaN;
    private static volatile float lastObservedUdfpsCenterXPx = Float.NaN;
    private static volatile float lastObservedUdfpsCenterYPx = Float.NaN;

    private PixelUdfpsController() {
    }

    static float lastObservedUdfpsIconTopOnScreenPx() {
        return lastObservedUdfpsIconTopOnScreenPx;
    }

    private static void recordObservedUdfpsIconBounds(ImageView icon) {
        if (icon == null || !icon.isAttachedToWindow()
                || icon.getWidth() <= 0 || icon.getHeight() <= 0) {
            return;
        }
        int[] location = new int[2];
        try {
            icon.getLocationOnScreen(location);
        } catch (Throwable ignored) {
            return;
        }
        float centerX = location[0] + icon.getWidth() / 2f;
        float centerY = location[1] + icon.getHeight() / 2f;
        if (centerX > 0f) {
            lastObservedUdfpsCenterXPx = centerX;
        }
        if (centerY <= 0f) {
            return;
        }
        lastObservedUdfpsCenterYPx = centerY;
        float density = icon.getResources().getDisplayMetrics().density;
        float visualHalfHeight = Math.min(icon.getHeight() / 2f, Math.max(1f, 40f * density));
        float topPx = centerY - visualHalfHeight;
        if (topPx > 0f) {
            lastObservedUdfpsIconTopOnScreenPx = topPx;
        }
    }

    static boolean isWakingFromDoze() {
        return WAKING_FROM_DOZE.get();
    }

    static Boolean readLiveVendorFpTouchDown() {
        Object uiMech = lastUiMech.get();
        if (uiMech == null) {
            return null;
        }
        Object value = readObjectField(uiMech, "isTouchDownNow");
        return value instanceof Boolean ? (Boolean) value : null;
    }

    static void onDeviceGoingToSleep(String source) {
        WAKING_FROM_DOZE.set(false);
        cancelPostShadeOverlayRecovery();
        PixelAodHook.clearWorkshopFpTouchDown(source);
    }

    static void onDeviceWakingUp(String source) {
        WAKING_FROM_DOZE.set(true);
        Object uiMech = lastUiMech.get();
        if (uiMech == null) {
            return;
        }
        ImageView icon = findFingerprintIcon(uiMech);
        if (icon == null) {
            return;
        }
        Context ctx = icon.getContext();
        if (ctx == null || !isReplacementEnabled(ctx)) {
            return;
        }
        Runnable handoff = () -> {
            boolean hasDimLayer = findViewField(uiMech, "dimLayer", "mDimLayer") != null;
            boolean liveTouchDown = readBooleanField(uiMech, "isTouchDownNow");
            if (hasDimLayer && !liveTouchDown) {
                PixelUdfpsDrawable drawable = pixelDrawable(icon, ctx, true);
                drawable.setSuppressedByDimmedOverlay(true);
                icon.invalidate();
                PixelAodHook.demotePrimaryFpAlphaForWake(icon, source);
            }
            applyVisualState(ctx, uiMech, source, false, false, true);
        };
        Handler handler = icon.getHandler();
        if (handler != null) {
            if (Looper.myLooper() == handler.getLooper()) {
                handoff.run();
            } else {
                handler.post(handoff);
            }
        } else if (Looper.myLooper() == Looper.getMainLooper()) {
            handoff.run();
        } else {
            MAIN.post(handoff);
        }
    }

    static void install(ClassLoader classLoader) {
        if (!INSTALLED.compareAndSet(false, true)) {
            return;
        }
        int hooked = 0;
        hooked += hookVisualClass(classLoader, UI_MECH_CLASS, true);
        hooked += hookPressedIconClass(classLoader);
        hooked += hookPressedIconMutations(classLoader);
        hooked += hookPrimaryIconVisibility(classLoader);
        hooked += hookPrimaryIconDrawableGuard(classLoader);
        hooked += hookPressedAnimationDecisions(classLoader);
        hooked += hookNotifyHideAodFadeOut(classLoader);
        hooked += hookAsyncClasses(classLoader);
        hooked += hookAuthenticationCallbacks(classLoader, UPDATE_MONITOR_CALLBACK_CLASS);
        hooked += hookAuthenticationCallbacks(classLoader, BIOMETRIC_UNLOCK_CLASS);
        hooked += hookStockRipple(classLoader, AUTH_RIPPLE_CONTROLLER_CLASS, "showUnlockedRipple");
        hooked += hookStockRipple(classLoader, AUTH_RIPPLE_VIEW_CLASS, "startDwellRipple");
        hooked += hookPostShadeOverlayRecovery(classLoader);
        hooked += hookConfigurationChanges();
        PixelAodLog.i("installed independent Pixel UDFPS hooks count=" + hooked
                + " renderer=" + PixelAodFeatureFlags.startupUdfpsRenderer());
    }

    private static int hookPrimaryIconVisibility(ClassLoader classLoader) {
        try {
            Class<?> clazz = ModernHookBridge.findClass(ICON_CLASS, classLoader);
            int count = 0;
            for (Method method : clazz.getDeclaredMethods()) {
                if (Modifier.isAbstract(method.getModifiers())) {
                    continue;
                }
                if ("setMaxBrightnessToAlpha".equals(method.getName())) {
                    final Method target = method;
                    target.setAccessible(true);
                    ModernHookBridge.hookAfter(target, param -> {
                        if (Boolean.TRUE.equals(IN_PRIMARY_ALPHA_PROMOTION.get())) {
                            return;
                        }
                        if (!(param.thisObject instanceof ImageView)) {
                            return;
                        }
                        ImageView icon = (ImageView) param.thisObject;
                        Object uiMech = lastUiMech.get();
                        if (uiMech != null && icon.getVisibility() == View.VISIBLE
                                && isAod(uiMech) && isDimmedOverlayActive(icon)
                                && isReplacementEnabled(icon.getContext())) {
                            applyVisualStateNowOrPost(icon.getContext(), uiMech, icon,
                                    "OnScreenFingerprintIcon#setMaxBrightnessToAlpha", false, false);
                        }
                    });
                    count++;
                    continue;
                }
                if (!"setVisibility".equals(method.getName())) {
                    continue;
                }
                final Method target = method;
                target.setAccessible(true);
                ModernHookBridge.hookBefore(target, param -> {
                    if (!(param.thisObject instanceof ImageView)
                            || param.args == null || param.args.length == 0
                            || !(param.args[0] instanceof Integer)
                            || ((Integer) param.args[0]) != View.VISIBLE) {
                        return;
                    }
                    ImageView icon = (ImageView) param.thisObject;
                    Object uiMech = lastUiMech.get();
                    Context ctx = icon.getContext();
                    if (uiMech == null || ctx == null || !isReplacementEnabled(ctx)) {
                        return;
                    }
                    boolean hasDimLayer = findViewField(uiMech, "dimLayer", "mDimLayer") != null;
                    boolean liveTouchDown = readBooleanField(uiMech, "isTouchDownNow");
                    boolean aod = isAod(uiMech);
                    boolean displayInDoze = isDisplayInDoze(icon);
                    boolean interactiveOrWaking = WAKING_FROM_DOZE.get()
                            || PixelAodClockView.isDeviceInteractive(ctx);
                    boolean fromLockscreen =
                            PixelAodRuntimeState.wasScreenOffFromInteractiveLockscreen();
                    boolean wantDimmedOverlay = PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                            hasDimLayer, displayInDoze, aod, interactiveOrWaking,
                            liveTouchDown, true, icon.getAlpha(), fromLockscreen);
                    if (!PixelUdfpsDimmedOverlayPolicy.shouldSuppressPrimaryDrawable(
                            hasDimLayer, wantDimmedOverlay, liveTouchDown)) {
                        return;
                    }
                    PixelUdfpsDrawable drawable = pixelDrawable(icon, ctx, true);
                    drawable.setSuppressedByDimmedOverlay(true);
                    if (icon.getDrawable() != drawable) {
                        setPrimaryImageDrawableUnchecked(icon, drawable);
                    }
                    boolean entryBridgeOwned = PixelUdfps2001EntryBridge.isActive()
                            && aod && !displayInDoze && !interactiveOrWaking && !liveTouchDown;
                    if (!entryBridgeOwned) {
                        showDimmedIconOverlay(icon, ctx, aod && !interactiveOrWaking,
                                isDark(ctx), false, false);
                    }
                });
                ModernHookBridge.hookAfter(target, param -> {
                    if (!(param.thisObject instanceof ImageView)) {
                        return;
                    }
                    ImageView icon = (ImageView) param.thisObject;
                    if (icon.getVisibility() != View.VISIBLE) {
                        cancelUdfpsSurfaceShowResync(icon);
                        hideDimmedIconOverlay(icon);
                    } else {
                        recordObservedUdfpsIconBounds(icon);
                        scheduleUdfpsSurfaceShowResync(
                                icon, FP_LAYER_NAME, "OnScreenFingerprintIcon#setVisibility");
                        Object uiMech = lastUiMech.get();
                        if (uiMech != null && isReplacementEnabled(icon.getContext())) {
                            requestVisualState(icon.getContext(), uiMech,
                                    "OnScreenFingerprintIcon#setVisibility", false, false);
                        }
                    }
                });
                count++;
            }
            PixelAodLog.log("hooked Pixel UDFPS primary icon visibility class=" + ICON_CLASS
                    + " methods=" + count);
            return count;
        } catch (Throwable throwable) {
            PixelAodLog.log("failed to hook Pixel UDFPS primary icon visibility", throwable);
            return 0;
        }
    }

    private static int hookPrimaryIconDrawableGuard(ClassLoader classLoader) {
        try {
            final Class<?> iconClass = ModernHookBridge.findClass(ICON_CLASS, classLoader);
            ModernHookBridge.hookBefore(ImageView.class, "setImageDrawable", param -> {
                if (param.thisObject == null || param.thisObject.getClass() != iconClass) {
                    return;
                }
                if (Boolean.TRUE.equals(IN_PRIMARY_DRAWABLE_SWAP.get())) {
                    return;
                }
                Object arg = (param.args != null && param.args.length > 0) ? param.args[0] : null;
                if (!(arg instanceof Drawable) || arg instanceof PixelUdfpsDrawable) {
                    return;
                }
                ImageView icon = (ImageView) param.thisObject;
                Context context = icon.getContext();
                if (!isReplacementEnabled(context)) {
                    return;
                }
                Drawable requested = (Drawable) arg;
                Object uiMech = lastUiMech.get();
                if (uiMech != null
                        && readBooleanField(uiMech, "isTouchDownNow")
                        && !PixelUdfpsPressedVisualPolicy.suppressVendorPressedAnimation(
                                isHdrPressEffectEnabled(context))
                        && isPressedAnimDrawable(uiMech, requested)) {
                    return;
                }
                if (!(requested instanceof Animatable)) {
                    rememberOriginalWithDrawable(icon, requested);
                } else if (((Animatable) requested).isRunning()) {
                    ((Animatable) requested).stop();
                }
                PixelUdfpsDrawable existing = existingPixelDrawable(icon);
                if (existing == null) {
                    existing = pixelDrawable(icon, context, uiMech != null && isAod(uiMech));
                }
                if (icon.getDrawable() == existing) {
                    param.setResult(null);
                } else {
                    param.args[0] = existing;
                }
            }, Drawable.class);
            try {
                ModernHookBridge.hookBefore(View.class, "startAnimation", param -> {
                    if (param.thisObject == null || param.thisObject.getClass() != iconClass) {
                        return;
                    }
                    if (param.args == null || param.args.length == 0
                            || !(param.args[0] instanceof Animation)) {
                        return;
                    }
                    ImageView icon = (ImageView) param.thisObject;
                    if (!isReplacementEnabled(icon.getContext())) {
                        return;
                    }
                    Object uiMech = lastUiMech.get();
                    if (uiMech != null
                            && readObjectField(uiMech, "fadeInAlphaAnimation") == param.args[0]) {
                        param.setResult(null);
                    }
                }, Animation.class);
            } catch (Throwable ignored) {
            }
            PixelAodLog.log("hooked Pixel UDFPS primary icon drawable guard class=" + ICON_CLASS);
            return 1;
        } catch (Throwable throwable) {
            PixelAodLog.log("failed to hook Pixel UDFPS primary icon drawable guard", throwable);
            return 0;
        }
    }

    private static int hookPressedIconClass(ClassLoader classLoader) {
        try {
            Class<?> clazz = ModernHookBridge.findClass(PRESSED_ICON_CLASS, classLoader);
            int count = 0;
            for (Constructor<?> constructor : clazz.getDeclaredConstructors()) {
                final Constructor<?> target = constructor;
                target.setAccessible(true);
                ModernHookBridge.hookAfter(target, param -> {
                    if (!(param.thisObject instanceof ImageView)) {
                        return;
                    }
                    ImageView pressedIcon = (ImageView) param.thisObject;
                    Context context = pressedIcon.getContext();
                    if (!isReplacementEnabled(context)) {
                        return;
                    }
                    dispatchViewOperation(pressedIcon,
                            "OnScreenFingerprintPressedIcon#constructor", () -> {
                                configurePressedIcon(pressedIcon,
                                        isHdrPressEffectEnabled(context));
                                PixelAodLog.log("Pixel UDFPS pressed icon configured"
                                        + " source=OnScreenFingerprintPressedIcon#constructor"
                                        + " iconId=" + Integer.toHexString(
                                        System.identityHashCode(pressedIcon)));
                            });
                });
                count++;
            }
            PixelAodLog.log("hooked Pixel UDFPS pressed icon class=" + PRESSED_ICON_CLASS
                    + " constructors=" + count);
            return count;
        } catch (ClassNotFoundException ignored) {
            PixelAodLog.log("Pixel UDFPS pressed icon class not found class="
                    + PRESSED_ICON_CLASS);
        } catch (Throwable throwable) {
            PixelAodLog.log("failed to hook Pixel UDFPS pressed icon class="
                    + PRESSED_ICON_CLASS, throwable);
        }
        return 0;
    }

    /**
     * Stable 0.1.331 behavior: vendor pressed-view mutations may re-expose the optical carrier
     * after our refresh, so re-assert the touch-owned alpha on that vendor class only. Do not hook
     * View.setAlpha globally and do not intercept optical/HBM methods.
     */
    private static int hookPressedIconMutations(ClassLoader classLoader) {
        try {
            Class<?> clazz = ModernHookBridge.findClass(PRESSED_ICON_CLASS, classLoader);
            int count = 0;
            for (Method method : clazz.getDeclaredMethods()) {
                if (!isPressedCarrierMutation(method)) {
                    continue;
                }
                final Method target = method;
                target.setAccessible(true);
                ModernHookBridge.hookAfter(target, param -> {
                    if (param.thisObject instanceof ImageView) {
                        ImageView pressedIcon = (ImageView) param.thisObject;
                        String methodName = target.getName();
                        reassertPressedCarrierVisibility(pressedIcon,
                                "OnScreenFingerprintPressedIcon#" + methodName);
                        if ("setVisibility".equals(methodName)
                                || "onVisibilityChanged".equals(methodName)) {
                            if (pressedIcon.getVisibility() == View.VISIBLE) {
                                dispatchViewOperation(pressedIcon,
                                        "OnScreenFingerprintPressedIcon#" + methodName + "#hdr",
                                        () -> updatePressedHdr(pressedIcon,
                                                isPressedTouchActive(pressedIcon), true));
                            } else {
                                synchronized (LAST_HDR_SURFACE_STATES) {
                                    LAST_HDR_SURFACE_STATES.remove(pressedIcon);
                                }
                                cancelHdrSurfaceRetry(pressedIcon);
                            }
                        }
                    }
                });
                count++;
            }
            PixelAodLog.log("hooked stable UDFPS pressed carrier mutations class="
                    + PRESSED_ICON_CLASS + " methods=" + count);
            return count;
        } catch (Throwable throwable) {
            PixelAodLog.log("failed to hook stable UDFPS pressed carrier mutations", throwable);
            return 0;
        }
    }

    private static boolean isPressedCarrierMutation(Method method) {
        if (method == null || method.getParameterCount() > 2) {
            return false;
        }
        String name = method.getName();
        return "setVisibility".equals(name)
                || "setBrightnessAlpha".equals(name)
                || "setMaxBrightnessToAlpha".equals(name)
                || "stopSwitchAnim".equals(name)
                || "onVisibilityChanged".equals(name);
    }

    /** Hooks pressed-visual decisions on OnScreenFingerprintUiMech, not pressedIcon. */
    private static int hookPressedAnimationDecisions(ClassLoader classLoader) {
        try {
            Class<?> clazz = ModernHookBridge.findClass(UI_MECH_CLASS, classLoader);
            int count = 0;
            for (Method method : clazz.getDeclaredMethods()) {
                if (Modifier.isAbstract(method.getModifiers())) {
                    continue;
                }
                final Method target = method;
                if ("checkHasPressedAnimation".equals(target.getName())
                        && (target.getReturnType() == boolean.class
                        || target.getReturnType() == Boolean.class)) {
                    target.setAccessible(true);
                    ModernHookBridge.hookBefore(target, param -> {
                        Context context = contextFrom(null, param.thisObject);
                        boolean hdrEnabled = isHdrPressEffectEnabled(context);
                        if (isReplacementEnabled(context)
                                && PixelUdfpsPressedVisualPolicy
                                .suppressVendorPressedAnimation(hdrEnabled)) {
                            param.setResult(Boolean.FALSE);
                        }
                    });
                    count++;
                } else if ("getScalePressedAnim".equals(target.getName())
                        && (target.getReturnType() == float.class
                        || target.getReturnType() == Float.class)) {
                    target.setAccessible(true);
                    ModernHookBridge.hookBefore(target, param -> {
                        Context context = contextFrom(null, param.thisObject);
                        boolean hdrEnabled = isHdrPressEffectEnabled(context);
                        if (isReplacementEnabled(context)
                                && PixelUdfpsPressedVisualPolicy
                                .suppressVendorPressedAnimation(hdrEnabled)) {
                            param.setResult(Float.valueOf(1f));
                        }
                    });
                    count++;
                }
            }
            PixelAodLog.log("hooked Pixel UDFPS press decisions class=" + UI_MECH_CLASS
                    + " methods=" + count);
            return count;
        } catch (Throwable throwable) {
            PixelAodLog.log("failed to hook Pixel UDFPS press decisions", throwable);
            return 0;
        }
    }

    static void refreshLast(Context context, String source) {
        Object uiMech = lastUiMech.get();
        if (uiMech != null) {
            requestVisualState(context, uiMech, source, false, true);
        }
    }

    static void arm2001EntryBridgeIfReady(Context context, String reason) {
        if (context == null || !isReplacementEnabled(context)) {
            return;
        }
        float cx = lastObservedUdfpsCenterXPx;
        float cy = lastObservedUdfpsCenterYPx;
        if (!(cx > 0f && cy > 0f)) {
            Object uiMech = lastUiMech.get();
            ImageView icon = findFingerprintIcon(uiMech);
            if (icon != null && icon.getWidth() > 0 && icon.getHeight() > 0
                    && icon.isAttachedToWindow()) {
                int[] loc = new int[2];
                try {
                    icon.getLocationOnScreen(loc);
                    recordObservedUdfpsIconBounds(icon);
                    cx = loc[0] + icon.getWidth() / 2f;
                    cy = loc[1] + icon.getHeight() / 2f;
                } catch (Throwable ignored) {
                }
            }
        }
        if (cx > 0f && cy > 0f) {
            PixelUdfps2001EntryBridge.armForNonLockscreenAodEntry(context, cx, cy, reason);
        }
    }

    static void refreshVisualStateAfter2001BridgeExit(String reason) {
        Object uiMech = lastUiMech.get();
        if (uiMech == null) {
            return;
        }
        Context ctx = contextFrom(null, uiMech);
        if (ctx != null && isReplacementEnabled(ctx)) {
            requestVisualState(ctx, uiMech, "PixelUdfps2001EntryBridge#" + reason, false, false);
        }
    }

    static Object lastUiMech() {
        return lastUiMech.get();
    }

    private static int hookVisualClass(ClassLoader classLoader, String className,
            boolean uiMechClass) {
        try {
            Class<?> clazz = ModernHookBridge.findClass(className, classLoader);
            int count = 0;
            for (Method method : clazz.getDeclaredMethods()) {
                if (!contains(VISUAL_METHODS, method.getName())
                        || Modifier.isAbstract(method.getModifiers())) {
                    continue;
                }
                final Method target = method;
                final String source = simpleClassName(className) + "#" + signature(method);
                target.setAccessible(true);
                final boolean isNotifyHideAod = uiMechClass && "notifyHideAodIcon".equals(method.getName());
                if (isNotifyHideAod) {
                    ModernHookBridge.hookBefore(target, param -> IN_NOTIFY_HIDE_AOD_ICON.set(Boolean.TRUE));
                }
                ModernHookBridge.hookAfter(target, param -> {
                    if (isNotifyHideAod) {
                        IN_NOTIFY_HIDE_AOD_ICON.remove();
                    }
                    Object uiMech = uiMechClass ? param.thisObject : lastUiMech.get();
                    if (uiMech == null) {
                        return;
                    }
                    rememberUiMech(uiMech);
                    Context hookCtx = contextFrom(param, uiMech);
                    handleVisualCallback(hookCtx, uiMech,
                            target.getName(), param.args, source);
                });
                count++;
            }
            PixelAodLog.log("hooked Pixel UDFPS visual class=" + className
                    + " methods=" + count);
            return count;
        } catch (ClassNotFoundException ignored) {
            PixelAodLog.log("Pixel UDFPS visual class not found class=" + className);
        } catch (Throwable throwable) {
            PixelAodLog.log("failed to hook Pixel UDFPS visual class=" + className, throwable);
        }
        return 0;
    }

    private static int hookConfigurationChanges() {
        try {
            ModernHookBridge.hookAfter(Application.class, "onConfigurationChanged",
                    param -> refreshLast(null, "Application#onConfigurationChanged"),
                    Configuration.class);
            PixelAodLog.log("hooked Pixel UDFPS configuration refresh");
            return 1;
        } catch (Throwable throwable) {
            PixelAodLog.log("failed to hook Pixel UDFPS configuration refresh", throwable);
            return 0;
        }
    }

    private static int hookNotifyHideAodFadeOut(ClassLoader classLoader) {
        try {
            Class<?> utilsClass = ModernHookBridge.findClass(FINGERPRINT_UTILS_CLASS, classLoader);
            int count = 0;
            for (Method method : utilsClass.getDeclaredMethods()) {
                if (!"updateOpticalUI".equals(method.getName())
                        || method.getParameterCount() != 1
                        || !Runnable.class.isAssignableFrom(method.getParameterTypes()[0])
                        || Modifier.isAbstract(method.getModifiers())) {
                    continue;
                }
                final Method target = method;
                target.setAccessible(true);
                ModernHookBridge.hookBefore(target, param -> {
                    if (!Boolean.TRUE.equals(IN_NOTIFY_HIDE_AOD_ICON.get())) {
                        return;
                    }
                    Object runnable = (param.args != null && param.args.length > 0) ? param.args[0] : null;
                    Object uiMech = runnable != null ? readObjectField(runnable, "this$0") : null;
                    if (uiMech == null) {
                        uiMech = lastUiMech.get();
                    }
                    if (uiMech == null) {
                        return;
                    }
                    rememberUiMech(uiMech);
                    Context ctx = contextFrom(null, uiMech);
                    if (!isReplacementEnabled(ctx)) {
                        return;
                    }
                    if (isAodExitAnimationEnabled(ctx)) {
                        startCustomAodExit(uiMech);
                    }
                    param.setResult(null);
                    PixelAodLog.i("Pixel UDFPS intercepted native AOD fade-out inside notifyHideAodIcon");
                });
                count++;
            }
            PixelAodLog.log("hooked Pixel UDFPS notifyHideAodIcon fade-out gate count=" + count);
            return count;
        } catch (ClassNotFoundException ignored) {
            PixelAodLog.log("Pixel UDFPS fingerprint utils class not found class=" + FINGERPRINT_UTILS_CLASS);
        } catch (Throwable throwable) {
            PixelAodLog.log("failed to hook Pixel UDFPS notifyHideAodIcon fade-out gate", throwable);
        }
        return 0;
    }

    private static int hookAsyncClasses(ClassLoader classLoader) {
        int count = 0;
        for (String className : ASYNC_RUNNABLE_CLASSES) {
            try {
                Class<?> clazz = ModernHookBridge.findClass(className, classLoader);
                for (Method method : clazz.getDeclaredMethods()) {
                    if (!"run".equals(method.getName()) || method.getParameterCount() != 0
                            || Modifier.isAbstract(method.getModifiers())) {
                        continue;
                    }
                    final Method target = method;
                    final String source = className + "#run()";
                    target.setAccessible(true);
                    ModernHookBridge.hookBefore(target, param -> {
                    Object uiMech = readObjectField(param.thisObject, "this$0");
                        if (uiMech == null) {
                            return;
                        }
                        rememberUiMech(uiMech);
                        if (isAodExitRunnable(className, param.thisObject)
                                && isAodExitAnimationEnabled(contextFrom(null, uiMech))
                                && isAodExitPending(uiMech)
                                && startCustomAodExit(uiMech)) {
                            param.setResult(defaultReturnValue(target.getReturnType()));
                            PixelAodLog.i("Pixel UDFPS intercepted native AOD exit runnable source="
                                    + source);
                        }
                    });
                    ModernHookBridge.hookAfter(target, param -> {
                        Object uiMech = readObjectField(param.thisObject, "this$0");
                        if (uiMech != null) {
                            rememberUiMech(uiMech);
                            Context asyncCtx = contextFrom(null, uiMech);
                            if (isReplacementEnabled(asyncCtx)) {
                                stopVendorFadeInDrawableIfRunning(uiMech);
                            }
                            requestVisualState(asyncCtx, uiMech,
                                    source, false, true);
                        }
                    });
                    count++;
                }
            } catch (ClassNotFoundException ignored) {
                PixelAodLog.log("Pixel UDFPS async class not found class=" + className);
            } catch (Throwable throwable) {
                PixelAodLog.log("failed to hook Pixel UDFPS async class=" + className, throwable);
            }
        }
        return count;
    }

    private static int hookAuthenticationCallbacks(ClassLoader classLoader, String className) {
        try {
            Class<?> clazz = ModernHookBridge.findClass(className, classLoader);
            int count = 0;
            for (Method method : clazz.getDeclaredMethods()) {
                if (Modifier.isAbstract(method.getModifiers())) {
                    continue;
                }
                String name = method.getName();
                if ("onBiometricAuthenticated".equals(name)) {
                    final Method target = method;
                    target.setAccessible(true);
                    ModernHookBridge.hookBefore(target, param -> {
                        if (isFingerprintSource(param.args)) {
                            Object callbackOuter = UPDATE_MONITOR_CALLBACK_CLASS.equals(className)
                                    ? readObjectField(param.thisObject, "this$0") : null;
                            Object uiMech = PixelUdfpsStateMachine.resolveAuthenticationUiMech(
                                    className, callbackOuter, lastUiMech.get());
                            showSuccess(uiMech, "onBiometricAuthenticated");
                            PixelAodHook.clearWorkshopFpTouchDown(
                                    "PixelUdfps#onBiometricAuthenticated");
                        }
                    });
                    count++;
                } else if ("onBiometricAuthFailed".equals(name)
                        || "onBiometricError".equals(name)) {
                    final Method target = method;
                    target.setAccessible(true);
                    ModernHookBridge.hookAfter(target, param -> {
                        if (isFingerprintSource(param.args)) {
                            Object callbackOuter = UPDATE_MONITOR_CALLBACK_CLASS.equals(className)
                                    ? readObjectField(param.thisObject, "this$0") : null;
                            Object uiMech = PixelUdfpsStateMachine.resolveAuthenticationUiMech(
                                    className, callbackOuter, lastUiMech.get());
                            stopPress(uiMech, target.getName());
                            Boolean liveTouch = readLiveVendorFpTouchDown();
                            if (Boolean.FALSE.equals(liveTouch)
                                    || ("onBiometricError".equals(target.getName())
                                    && liveTouch == null)) {
                                PixelAodHook.clearWorkshopFpTouchDown(
                                        "PixelUdfps#" + target.getName());
                            }
                            PixelAodHook.onAodBiometricAuthFailed(target.getName());
                            Context failCtx = contextFrom(null, uiMech);
                            if (failCtx != null && !PixelAodRuntimeState.isDeviceInteractive(failCtx)) {
                                PixelClockPluginHostController.resyncForNativeScene(
                                        "PixelUdfps#" + target.getName() + "#aod-non-interactive");
                            }
                        }
                    });
                    count++;
                }
            }
            PixelAodLog.log("hooked Pixel UDFPS authentication class=" + className
                    + " methods=" + count);
            return count;
        } catch (ClassNotFoundException ignored) {
            PixelAodLog.log("Pixel UDFPS authentication class not found class=" + className);
        } catch (Throwable throwable) {
            PixelAodLog.log("failed to hook Pixel UDFPS authentication class=" + className,
                    throwable);
        }
        return 0;
    }

    private static int hookStockRipple(ClassLoader classLoader, String className,
            String methodName) {
        try {
            Class<?> clazz = ModernHookBridge.findClass(className, classLoader);
            int count = 0;
            for (Method method : clazz.getDeclaredMethods()) {
                if (!methodName.equals(method.getName()) || Modifier.isAbstract(method.getModifiers())) {
                    continue;
                }
                final Method target = method;
                target.setAccessible(true);
                ModernHookBridge.hookBefore(target, param -> {
                    Object uiMech = lastUiMech.get();
                    ImageView icon = findFingerprintIcon(uiMech);
                    Context context = icon != null ? icon.getContext() : contextFrom(param, uiMech);
                    boolean replacementOwned = isReplacementEnabled(context);
                    boolean unlockedRippleMethod = "showUnlockedRipple".equals(methodName);
                    if (PixelUdfpsOwnershipPolicy.suppressStockRipple(
                            isSuccessRippleOwned(context), icon != null,
                            replacementOwned, unlockedRippleMethod)) {
                        param.setResult(defaultReturnValue(target.getReturnType()));
                        PixelAodLog.log("suppressed stock UDFPS ripple method=" + methodName
                                + " replacement=" + replacementOwned);
                    }
                });
                count++;
            }
            return count;
        } catch (ClassNotFoundException ignored) {
            PixelAodLog.log("stock UDFPS ripple class not found class=" + className);
        } catch (Throwable throwable) {
            PixelAodLog.log("failed to hook stock UDFPS ripple class=" + className, throwable);
        }
        return 0;
    }

    /**
     * Treat every UiMech callback as a request to re-read the live vendor fields. It
     * does not maintain a second SHOW/HIDE/TOUCH lifecycle beside OPlus.
     */
    private static void handleVisualCallback(Context context, Object uiMech, String methodName,
            Object[] args, String source) {
        if (!isReplacementEnabled(context)) {
            return;
        }
        if ("onFpTouch".equals(methodName) || "setTouchDownNow".equals(methodName)) {
            Boolean fingerDown = firstBoolean(args);
            if (fingerDown != null) {
                PixelAodLog.i("Pixel UDFPS touch signal=" + methodName + " fingerDown=" + fingerDown
                        + " source=" + source);
                setPressedTouchState(uiMech, fingerDown,
                        source + "#stable-pressed-touch");
                PixelAodHook.onWorkshopFpTouchChanged(fingerDown,
                        "Pixel UDFPS " + methodName);
                if (fingerDown) {
                    PixelAodHook.clearFodNativeTimeoutHide("Pixel UDFPS explicit touch");
                }
            }
        }
        if ("notifyShowAodIcon".equals(methodName) && !isAod(uiMech)) {
            schedulePostShadeOverlayRecovery("OnScreenFingerprintUiMech#notifyShowAodIcon");
        }
        boolean force = "loadAnimDrawables".equals(methodName)
                || "updateFpIconColor".equals(methodName)
                || "updateFpColor".equals(methodName);
        requestVisualState(context, uiMech, source, true, force);
    }

    private static boolean showInvocationIsVisible(String methodName, Object[] args) {
        if ("setFpIconVisibilityInAOD".equals(methodName)
                || "setFingerprintIconShow".equals(methodName)
                || "showOrHideFingerprintIconTemporarily".equals(methodName)
                || "setVisibilityInAOD".equals(methodName)) {
            Boolean value = visibilityArgument(args);
            return value == null || value;
        }
        return true;
    }

    private static boolean hideInvocationIsVisible(String methodName, Object[] args) {
        if ("showOrHideFingerprintIconTemporarily".equals(methodName)
                || "setFpIconVisibilityInAOD".equals(methodName)
                || "setFingerprintIconShow".equals(methodName)
                || "setVisibilityInAOD".equals(methodName)) {
            Boolean value = visibilityArgument(args);
            return value == null || !value;
        }
        return true;
    }

    private static boolean isShowMethod(String name) {
        return contains(SHOW_METHODS, name);
    }

    private static boolean isHideMethod(String name) {
        return contains(HIDE_METHODS, name);
    }

    private static boolean isAodExitRunnable(String className, Object runnable) {
        if (!className.endsWith("OnScreenFingerprintUiMech$1")) {
            return false;
        }
        Object classId = readObjectField(runnable, "$r8$classId");
        return classId instanceof Number && ((Number) classId).intValue() == 22;
    }

    private static boolean isAodExitPending(Object uiMech) {
        return uiMech != null && isAod(uiMech)
                && readObjectField(uiMech, "realHideRunnable") != null;
    }

    private static boolean isAod(Object uiMech) {
        return readBooleanField(uiMech, "onDozeState")
                || readBooleanField(uiMech, "onDreamingStart")
                || readBooleanField(uiMech, "screenTurnedOff");
    }

    private static void requestVisualState(Context context, Object uiMech, String source,
            boolean animate, boolean force) {
        if (uiMech == null) {
            return;
        }
        rememberUiMech(uiMech);
        PendingRefresh pending;
        boolean schedule;
        synchronized (PENDING_REFRESHES) {
            pending = PENDING_REFRESHES.get(uiMech);
            if (pending == null) {
                pending = new PendingRefresh(uiMech, context, source, animate, force);
                PENDING_REFRESHES.put(uiMech, pending);
                schedule = true;
            } else {
                if (context != null) {
                    pending.context = context;
                }
                pending.source = source;
                pending.animate |= animate;
                pending.force |= force;
                schedule = false;
            }
        }
        if (!schedule) {
            return;
        }
        final PendingRefresh request = pending;
        request.runnable = () -> {
            synchronized (PENDING_REFRESHES) {
                if (PENDING_REFRESHES.get(uiMech) == request) {
                    PENDING_REFRESHES.remove(uiMech);
                }
            }
            ImageView icon = findFingerprintIcon(uiMech);
            if (icon != null) {
                Runnable apply = () -> applyVisualState(request.context, uiMech,
                        request.source, request.animate, request.force, false);
                if (icon.getHandler() != null
                        && Looper.myLooper() == icon.getHandler().getLooper()) {
                    apply.run();
                } else {
                    icon.post(apply);
                }
                cancelDiscovery(uiMech);
            } else {
                scheduleDiscovery(request.context, uiMech, request.source,
                        request.animate, request.force);
            }
        };
        // Once the fingerprint carrier exists, coalesce state refreshes at the
        // next frame boundary rather than draining multiple MAIN.post() callbacks in one frame.
        // This is especially important during optical wake/auth where several UiMech and async
        // callbacks arrive back-to-back before the success ripple starts.
        ImageView frameOwner = findFingerprintIcon(uiMech);
        if (frameOwner != null && frameOwner.isAttachedToWindow()) {
            frameOwner.postOnAnimation(request.runnable);
        } else {
            MAIN.post(request.runnable);
        }
    }

    private static void applyVisualState(Context context, Object uiMech, String source,
            boolean animate, boolean force, boolean allowAodExitPending) {
        ImageView icon = findFingerprintIcon(uiMech);
        if (icon == null) {
            PixelAodLog.log("Pixel UDFPS visual refresh skipped source=" + source
                    + " reason=primary-icon-unavailable");
            return;
        }
        if (!allowAodExitPending
                && (isAodExitPending(uiMech) || isCustomAodExitRunning(icon))) {
            PixelAodLog.log("Pixel UDFPS visual refresh skipped source=" + source
                    + " reason=aod-exit-pending");
            return;
        }
        Context resolved = context != null ? context : icon.getContext();
        if (!isReplacementEnabled(resolved)) {
            if (!hasTrackedReplacementState(icon)) {
                // System-icon mode: observe only. Do not mutate the primary icon, pressed carrier,
                // HDR headroom, vendor animation, or AOD lifecycle.
                return;
            }
            // A live settings toggle can leave one tracked replacement in this process. Restore
            // that state exactly once, then all future system-icon callbacks become strict no-ops.
            ImageView pressedIcon = findPressedIcon(uiMech);
            dispatchViewOperation(pressedIcon, source + "#restore-after-disable", () -> {
                updatePressedHdr(pressedIcon, false);
                restorePressed(pressedIcon, source + "#pressed-restore-after-disable");
            });
            hideDimmedIconOverlay(icon);
            restoreOriginal(icon, source + "#restore-after-disable");
            hidePress(uiMech, source + "#restore-after-disable");
            return;
        }
        boolean liveTouchDown = readBooleanField(uiMech, "isTouchDownNow");
        boolean aod = isAod(uiMech);
        normalizeIcon(icon, aod);
        PixelUdfpsDrawable drawable = pixelDrawable(icon, resolved, aod);
        cancelCustomAodExit(icon);
        // OnScreenFingerprintIcon overrides hasOverlappingRendering() to false, so ImageView
        // delegates OPlus brightnessAlpha dimming directly to mDrawable.setAlpha() while leaving
        // RenderNode alpha at 1.0. Never call Drawable.setAlpha(int) here or subsequent visual
        // refreshes clobber brightnessAlpha back to full HBM intensity.
        drawable.setExitFadeAlpha(1f);
        ensureDisplayListenerRegistered(resolved, icon);
        boolean dark = isDark(resolved);
        boolean hasDimLayer = findViewField(uiMech, "dimLayer", "mDimLayer") != null;
        boolean displayInDoze = isDisplayInDoze(icon);
        boolean primaryOutlineOnly = hasDimLayer || aod;
        boolean transitionAnimate = !hasDimLayer && animate && !(force && drawable.isOutlineOnly() == aod);
        drawable.transitionTo(primaryOutlineOnly, dark, transitionAnimate, force);
        boolean hdrEnabled = isHdrPressEffectEnabled(resolved);
        boolean primaryVisible = icon.getVisibility() == View.VISIBLE;
        boolean interactiveOrWaking = WAKING_FROM_DOZE.get()
                || PixelAodClockView.isDeviceInteractive(resolved);
        boolean fromLockscreen = PixelAodRuntimeState.wasScreenOffFromInteractiveLockscreen();
        boolean wantDimmedOverlay = PixelUdfpsDimmedOverlayPolicy.shouldUseDimmedOverlay(
                hasDimLayer, displayInDoze, aod, interactiveOrWaking,
                liveTouchDown, primaryVisible, icon.getAlpha(), fromLockscreen);
        if (!wantDimmedOverlay && PixelUdfpsDimmedOverlayPolicy.shouldPromotePrimaryAlphaOnDozeHandoff(
                displayInDoze, aod, interactiveOrWaking, liveTouchDown,
                primaryVisible, icon.getAlpha())) {
            IN_PRIMARY_ALPHA_PROMOTION.set(Boolean.TRUE);
            try {
                PixelAodHook.promotePrimaryFpAlphaForDozeHandoff(
                        icon, PixelUdfpsDimmedOverlayPolicy.AOD_OVERLAY_ALPHA, source);
            } finally {
                IN_PRIMARY_ALPHA_PROMOTION.remove();
            }
        }
        boolean entryBridgeOwned = PixelUdfps2001EntryBridge.isActive()
                && aod && !displayInDoze && !interactiveOrWaking && !liveTouchDown;
        boolean overlayShown = !entryBridgeOwned && wantDimmedOverlay
                && showDimmedIconOverlay(icon, resolved, aod && !interactiveOrWaking,
                        dark, animate, force);
        boolean useDimmedOverlay = entryBridgeOwned || overlayShown
                || PixelUdfpsDimmedOverlayPolicy.shouldSuppressPrimaryDrawable(
                        hasDimLayer, wantDimmedOverlay, liveTouchDown);
        if (entryBridgeOwned) {
            hideDimmedIconOverlay(icon);
        }
        boolean handOffFromEntryBridge = !useDimmedOverlay
                && primaryVisible && displayInDoze && aod && !interactiveOrWaking
                && PixelUdfps2001EntryBridge.isActive()
                && !PixelUdfps2001EntryBridge.isHandoffInProgress();
        drawable.setSuppressedByDimmedOverlay(useDimmedOverlay);
        if (handOffFromEntryBridge) {
            drawable.setSuppressedByDimmedOverlay(true);
        }
        drawable.setPressed(PixelUdfpsPressedVisualPolicy.primaryDrawablePressed(
                liveTouchDown, hdrEnabled));
        if (icon.getDrawable() != drawable) {
            setPrimaryImageDrawableUnchecked(icon, drawable);
        }
        if (!useDimmedOverlay) {
            if (PixelUdfpsDimmedOverlayPolicy.shouldDeferOverlayHideForAodHandoff(
                    aod, liveTouchDown, primaryVisible)) {
                hideDimmedIconOverlaySynchronized(icon);
            } else {
                hideDimmedIconOverlay(icon);
            }
            if (handOffFromEntryBridge) {
                PixelUdfps2001EntryBridge.handOffToPrimaryIcon(icon, source, () -> {
                    drawable.setSuppressedByDimmedOverlay(false);
                    icon.invalidate();
                });
            }
        }
        ImageView pressedIcon = findPressedIcon(uiMech);
        dispatchViewOperation(pressedIcon, source + "#pressed", () -> {
            configurePressedIcon(pressedIcon, hdrEnabled);
            synchronized (PRESSED_TOUCH_STATES) {
                PRESSED_TOUCH_STATES.put(pressedIcon, liveTouchDown);
            }
            applyPressedCarrierVisibility(pressedIcon, liveTouchDown,
                    source + "#stable-pressed");
            logPressedCarrierIfChanged(uiMech, pressedIcon, liveTouchDown, hdrEnabled, source);
        });
        updatePressEffect(uiMech, icon, liveTouchDown, hdrEnabled, source);
        logLiveStateIfChanged(uiMech, aod, liveTouchDown, useDimmedOverlay, displayInDoze, source, icon);
    }

    /** Mirrors StockUdfpsIconHook.updatePressGlow: raw vendor touch is the only press source. */
    private static void updatePressEffect(Object uiMech, ImageView icon, boolean liveTouchDown,
            boolean hdrEnabled, String source) {
        if (icon == null) {
            return;
        }
        if (hdrEnabled) {
            // HDR illumination is carried by the vendor pressedIcon window; do not create a
            // second glow or visibility state.
            PixelUdfpsGlowOverlay overlay;
            synchronized (GLOW_OVERLAYS) {
                overlay = GLOW_OVERLAYS.get(icon);
            }
            if (overlay != null) {
                overlay.hidePress();
            }
            return;
        }
        // Stable 0.1.331 optical contract: when module HDR is disabled, the vendor pressed
        // carrier owns illumination/HBM. A module press overlay can alter the light reaching the
        // optical sensor, so keep it absent and only retain the post-auth success ripple path.
        dispatchViewOperation(icon, source + "#press-glow", () -> {
            PixelUdfpsGlowOverlay overlay;
            synchronized (GLOW_OVERLAYS) {
                overlay = GLOW_OVERLAYS.get(icon);
            }
            if (overlay != null) {
                overlay.hidePress();
            }
        });
    }

    private static PixelUdfpsDrawable pixelDrawable(ImageView icon, Context context,
            boolean aod) {
        synchronized (DRAWABLES) {
            PixelUdfpsDrawable drawable = DRAWABLES.get(icon);
            if (drawable == null) {
                rememberOriginal(icon);
                drawable = new PixelUdfpsDrawable(context, aod, isDark(context));
                DRAWABLES.put(icon, drawable);
            }
            return drawable;
        }
    }

    private static boolean showDimmedIconOverlay(ImageView icon, Context context,
            boolean aod, boolean dark, boolean animate, boolean refreshColors) {
        if (icon == null || context == null) {
            return false;
        }
        float centerX = Float.NaN;
        float centerY = Float.NaN;
        int width = icon.getWidth();
        int height = icon.getHeight();
        if (width > 0 && height > 0 && icon.isAttachedToWindow()) {
            int[] location = new int[2];
            try {
                icon.getLocationOnScreen(location);
                recordObservedUdfpsIconBounds(icon);
                centerX = location[0] + width / 2f;
                centerY = location[1] + height / 2f;
            } catch (Throwable ignored) {
            }
        }
        if (!(centerX > 0f && centerY > 0f)) {
            centerX = lastObservedUdfpsCenterXPx;
            centerY = lastObservedUdfpsCenterYPx;
        }
        if (!(centerX > 0f && centerY > 0f)) {
            return false;
        }
        PixelUdfpsDimmedIconOverlay overlay;
        synchronized (DIMMED_OVERLAYS) {
            overlay = DIMMED_OVERLAYS.get(icon);
            if (overlay == null) {
                overlay = new PixelUdfpsDimmedIconOverlay(
                        context.getApplicationContext(), aod, dark);
                DIMMED_OVERLAYS.put(icon, overlay);
            }
        }
        overlay.show(centerX, centerY, aod, dark, animate, refreshColors);
        return true;
    }

    static void onOplusDisplayStateChanged(int displayState, String source) {
        LAST_OBSERVED_DISPLAY_STATE.set(displayState);
        if (displayState == Display.STATE_ON || displayState == Display.STATE_OFF) {
            WAKING_FROM_DOZE.set(false);
        }
        Object uiMech = lastUiMech.get();
        if (uiMech == null) {
            return;
        }
        ImageView icon = findFingerprintIcon(uiMech);
        if (icon == null || !isReplacementEnabled(icon.getContext())) {
            return;
        }
        applyVisualStateNowOrPost(icon.getContext(), uiMech, icon, source, false, false);
    }

    private static void ensureDisplayListenerRegistered(Context context, ImageView icon) {
        if (context == null || !DISPLAY_LISTENER_REGISTERED.compareAndSet(false, true)) {
            return;
        }
        try {
            final DisplayManager dm = context.getApplicationContext()
                    .getSystemService(DisplayManager.class);
            if (dm == null) {
                DISPLAY_LISTENER_REGISTERED.set(false);
                return;
            }
            Display initial = dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (initial != null) {
                LAST_OBSERVED_DISPLAY_STATE.set(initial.getState());
            }
            Handler callbackHandler = icon != null && icon.getHandler() != null
                    ? icon.getHandler()
                    : MAIN;
            dm.registerDisplayListener(new DisplayManager.DisplayListener() {
                @Override
                public void onDisplayAdded(int displayId) {
                }

                @Override
                public void onDisplayRemoved(int displayId) {
                }

                @Override
                public void onDisplayChanged(int displayId) {
                    if (displayId != Display.DEFAULT_DISPLAY) {
                        return;
                    }
                    Display display = dm.getDisplay(Display.DEFAULT_DISPLAY);
                    if (display == null) {
                        return;
                    }
                    int state = display.getState();
                    if (state == Display.STATE_ON || state == Display.STATE_OFF) {
                        WAKING_FROM_DOZE.set(false);
                    }
                    int prev = LAST_OBSERVED_DISPLAY_STATE.getAndSet(state);
                    if (prev == state) {
                        return;
                    }
                    Object uiMech = lastUiMech.get();
                    if (uiMech == null) {
                        return;
                    }
                    ImageView primaryIcon = findFingerprintIcon(uiMech);
                    if (primaryIcon == null || !isReplacementEnabled(primaryIcon.getContext())) {
                        return;
                    }
                    applyVisualStateNowOrPost(primaryIcon.getContext(), uiMech, primaryIcon,
                            "DisplayListener#onDisplayChanged(" + prev + "->" + state + ")",
                            false, false);
                }
            }, callbackHandler);
            PixelAodLog.i("registered Pixel UDFPS real-time DisplayListener");
        } catch (Throwable throwable) {
            DISPLAY_LISTENER_REGISTERED.set(false);
            PixelAodLog.log("failed to register Pixel UDFPS DisplayListener", throwable);
        }
    }

    private static boolean isDisplayInDoze(View icon) {
        if (icon == null) {
            return false;
        }
        try {
            Display display = icon.getDisplay();
            if (display == null && icon.getContext() != null) {
                DisplayManager dm = icon.getContext().getSystemService(DisplayManager.class);
                if (dm != null) {
                    display = dm.getDisplay(Display.DEFAULT_DISPLAY);
                }
            }
            if (display != null) {
                int state = display.getState();
                return state == Display.STATE_DOZE || state == Display.STATE_DOZE_SUSPEND;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isDimmedOverlayActive(ImageView icon) {
        if (icon == null) {
            return false;
        }
        PixelUdfpsDimmedIconOverlay overlay;
        synchronized (DIMMED_OVERLAYS) {
            overlay = DIMMED_OVERLAYS.get(icon);
        }
        return overlay != null && overlay.isActiveRequested();
    }

    private static void hideDimmedIconOverlay(ImageView icon) {
        if (icon == null) {
            return;
        }
        PixelUdfpsDimmedIconOverlay overlay;
        synchronized (DIMMED_OVERLAYS) {
            overlay = DIMMED_OVERLAYS.get(icon);
        }
        if (overlay != null) {
            overlay.hide();
        }
    }

    private static void hideDimmedIconOverlaySynchronized(ImageView icon) {
        if (icon == null) {
            return;
        }
        PixelUdfpsDimmedIconOverlay overlay;
        synchronized (DIMMED_OVERLAYS) {
            overlay = DIMMED_OVERLAYS.get(icon);
        }
        if (overlay != null) {
            overlay.hideSynchronizedWithPrimaryDraw(icon);
        }
    }

    private static void applyVisualStateNowOrPost(Context context, Object uiMech, ImageView icon,
            String source, boolean animate, boolean force) {
        if (icon == null || uiMech == null) {
            return;
        }
        Runnable apply = () -> applyVisualState(context, uiMech, source, animate, force, false);
        if (icon.getHandler() != null && Looper.myLooper() == icon.getHandler().getLooper()) {
            apply.run();
        } else {
            icon.post(apply);
        }
    }

    private static PixelUdfpsDrawable existingPixelDrawable(ImageView icon) {
        if (icon == null) {
            return null;
        }
        synchronized (DRAWABLES) {
            return DRAWABLES.get(icon);
        }
    }

    private static void setPrimaryImageDrawableUnchecked(ImageView icon, Drawable drawable) {
        IN_PRIMARY_DRAWABLE_SWAP.set(Boolean.TRUE);
        try {
            icon.setImageDrawable(drawable);
        } finally {
            IN_PRIMARY_DRAWABLE_SWAP.remove();
        }
    }

    private static boolean isPressedAnimDrawable(Object uiMech, Drawable candidate) {
        if (uiMech == null || candidate == null) {
            return false;
        }
        return candidate == readObjectField(uiMech, "pressedAnimDrawable")
                || candidate == readObjectField(uiMech, "pressedAnimDrawableTmp");
    }

    private static void stopVendorFadeInDrawableIfRunning(Object uiMech) {
        Object fadeIn = readObjectField(uiMech, "fadeInAnimDrawable");
        if (fadeIn instanceof Animatable && ((Animatable) fadeIn).isRunning()) {
            try {
                ((Animatable) fadeIn).stop();
            } catch (Throwable ignored) {
            }
        }
    }

    private static View findViewField(Object target, String... names) {
        if (target == null) {
            return null;
        }
        for (String name : names) {
            Object value = readObjectField(target, name);
            if (value instanceof View) {
                return (View) value;
            }
        }
        return null;
    }

    private static void normalizeIcon(ImageView icon, boolean aod) {
        rememberOriginal(icon);
        try {
            if (icon.getAnimation() != null) {
                icon.clearAnimation();
            }
            icon.animate().cancel();
            if (icon.getScaleX() != 1f) {
                icon.setScaleX(1f);
            }
            if (icon.getScaleY() != 1f) {
                icon.setScaleY(1f);
            }
            if (icon.getBackground() != null) {
                icon.setBackground(null);
            }
            if (icon.getImageTintList() != null) {
                icon.setImageTintList(null);
            }
            if (icon.getColorFilter() != null) {
                icon.clearColorFilter();
            }
            if (icon.getScaleType() != ImageView.ScaleType.CENTER) {
                icon.setScaleType(ImageView.ScaleType.CENTER);
            }
        } catch (Throwable throwable) {
            PixelAodLog.log("Pixel UDFPS icon normalization failed", throwable);
        }
        // Primary carrier alpha/brightness remains OPlus-owned. Only drawable presentation,
        // animation cancellation, and scale normalization above are module-owned.
    }

    private static void configurePressedIcon(ImageView pressedIcon, boolean hdrEnabled) {
        if (pressedIcon == null) {
            return;
        }
        rememberPressedOriginal(pressedIcon);
        if (!PixelUdfpsPressedVisualPolicy.useModulePressedCarrier(hdrEnabled)) {
            // Do not touch drawable/background/tint/animation in native optical mode. Stable
            // 0.1.331 only gates this vendor View's alpha while idle; OPlus retains the pressed
            // asset, HBM and optical animation needed for acquisition.
            if (pressedIcon.getBackground() instanceof PixelUdfpsPressedIlluminationDrawable) {
                restoreNativePressedCarrier(pressedIcon);
            }
            return;
        }
        try {
            if (pressedIcon.getAnimation() != null) {
                pressedIcon.clearAnimation();
            }
            pressedIcon.animate().cancel();
            if (pressedIcon.getScaleX() != 1f) {
                pressedIcon.setScaleX(1f);
            }
            if (pressedIcon.getScaleY() != 1f) {
                pressedIcon.setScaleY(1f);
            }
            if (pressedIcon.getImageTintList() != null) {
                pressedIcon.setImageTintList(null);
            }
            if (pressedIcon.getColorFilter() != null) {
                pressedIcon.clearColorFilter();
            }
            if (pressedIcon.getDrawable() != null) {
                pressedIcon.setImageDrawable(null);
            }
            if (!(pressedIcon.getBackground() instanceof PixelUdfpsPressedIlluminationDrawable)) {
                pressedIcon.setBackground(new PixelUdfpsPressedIlluminationDrawable(
                        pressedIcon.getContext()));
            }
            setPressedIlluminationAlpha(pressedIcon, isPressedTouchActive(pressedIcon));
            prepareHdrWindow(pressedIcon);
        } catch (Throwable throwable) {
            PixelAodLog.log("Pixel UDFPS pressed icon configuration failed", throwable);
        }
    }

    private static void restoreNativePressedCarrier(ImageView pressedIcon) {
        Drawable drawable;
        Drawable background;
        ColorStateList tint;
        ColorFilter filter;
        synchronized (ORIGINAL_PRESSED_DRAWABLES) {
            if (!ORIGINAL_PRESSED_DRAWABLES.containsKey(pressedIcon)) {
                return;
            }
            drawable = ORIGINAL_PRESSED_DRAWABLES.get(pressedIcon);
            background = ORIGINAL_PRESSED_BACKGROUNDS.get(pressedIcon);
            tint = ORIGINAL_PRESSED_TINTS.get(pressedIcon);
            filter = ORIGINAL_PRESSED_FILTERS.get(pressedIcon);
        }
        pressedIcon.setImageDrawable(drawable);
        pressedIcon.setBackground(background);
        pressedIcon.setImageTintList(tint);
        if (filter != null) {
            pressedIcon.setColorFilter(filter);
        } else {
            pressedIcon.clearColorFilter();
        }
    }

    private static float maxHdrHeadroom(ImageView pressedIcon) {
        float ratio = 7f;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 36
                    && pressedIcon != null && pressedIcon.getDisplay() != null) {
                float reported = pressedIcon.getDisplay().getHighestHdrSdrRatio();
                if (Float.isFinite(reported) && reported > 1f) {
                    ratio = reported;
                }
            }
        } catch (Throwable throwable) {
            PixelAodLog.log("Pixel UDFPS HDR headroom fallback reason="
                    + throwable.getClass().getSimpleName());
        }
        return Math.min(7f, Math.max(1f, ratio));
    }

    private static void prepareHdrWindow(ImageView pressedIcon) {
        if (android.os.Build.VERSION.SDK_INT < 35 || pressedIcon == null) {
            return;
        }
        synchronized (HDR_ATTACH_LISTENERS) {
            // HDR window preparation is a one-time per pressed carrier setup.
            // The previous port kept falling through here on every visual refresh and therefore
            // posted WindowManager.updateViewLayout() repeatedly during optical wake/auth.
            if (HDR_ATTACH_LISTENERS.containsKey(pressedIcon)) {
                return;
            }
            View.OnAttachStateChangeListener listener = new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View view) {
                    // The global weak-key map owns this listener. Never capture pressedIcon
                    // here: that value-to-key reference would retain detached carrier trees.
                    if (view instanceof ImageView) {
                        configureHdrLayout((ImageView) view);
                    }
                }
                @Override
                public void onViewDetachedFromWindow(View view) {
                    // Reference leaves the detached surface alone; the next attach reconfigures
                    // the window before it can become a pressed carrier again.
                }
            };
            HDR_ATTACH_LISTENERS.put(pressedIcon, listener);
            pressedIcon.addOnAttachStateChangeListener(listener);
        }
        if (pressedIcon.isAttachedToWindow()) {
            configureHdrLayout(pressedIcon);
        }
    }

    private static void configureHdrLayout(ImageView pressedIcon) {
        if (pressedIcon == null) {
            return;
        }
        pressedIcon.post(() -> {
            if (android.os.Build.VERSION.SDK_INT < 35) {
                return;
            }
            try {
                if (!(pressedIcon.getLayoutParams() instanceof WindowManager.LayoutParams)) {
                    PixelAodLog.log("Pixel UDFPS HDR window skipped reason=non-window-layout-params");
                    return;
                }
                WindowManager.LayoutParams params = (WindowManager.LayoutParams) pressedIcon.getLayoutParams();
                boolean liveTouchDown = isPressedTouchActive(pressedIcon);
                boolean hdrEnabled = isHdrPressEffectEnabled(pressedIcon.getContext());
                float headroom = PixelUdfpsPressedVisualPolicy.desiredHdrHeadroom(
                        liveTouchDown, hdrEnabled, maxHdrHeadroom(pressedIcon));
                params.setColorMode(ActivityInfo.COLOR_MODE_HDR);
                params.setDesiredHdrHeadroom(headroom);
                WindowManager manager = pressedIcon.getContext().getSystemService(WindowManager.class);
                if (manager == null) {
                    PixelAodLog.log("Pixel UDFPS HDR window skipped reason=no-window-manager");
                    return;
                }
                manager.updateViewLayout(pressedIcon, params);
                // SurfaceControl can be recreated after updateViewLayout(); re-read live touch
                // on the next frame so idle attach never inherits stale max HDR headroom.
                pressedIcon.postOnAnimation(() -> updatePressedHdr(
                        pressedIcon, isPressedTouchActive(pressedIcon), true));
                PixelAodLog.i("Pixel UDFPS HDR window prepared headroom=" + headroom
                        + " touchDown=" + liveTouchDown);
            } catch (Throwable throwable) {
                PixelAodLog.log("Pixel UDFPS HDR window preparation failed", throwable);
            }
        });
    }

    private static void updatePressedHdr(ImageView pressedIcon, boolean pressed) {
        updatePressedHdr(pressedIcon, pressed, false);
    }

    private static void updatePressedHdr(ImageView pressedIcon, boolean pressed, boolean force) {
        if (android.os.Build.VERSION.SDK_INT < 35 || pressedIcon == null) {
            return;
        }
        boolean enabled = isHdrPressEffectEnabled(pressedIcon.getContext());
        if (!enabled) {
            // Native optical mode owns all brightness/HBM surface state. In particular, do not
            // force desired HDR headroom back to 1 here: that transaction races OPlus optical-
            // illumination and was correlated with real-finger authentication failure. Drop our
            // dedupe record as well so a future HDR re-enable must establish fresh surface state.
            synchronized (LAST_HDR_SURFACE_STATES) {
                LAST_HDR_SURFACE_STATES.remove(pressedIcon);
            }
            cancelHdrSurfaceRetry(pressedIcon);
            return;
        }
        boolean active = pressed;
        if (!pressedIcon.isAttachedToWindow()) {
            cancelHdrSurfaceRetry(pressedIcon);
            return;
        }
        float headroom = active ? maxHdrHeadroom(pressedIcon) : 1f;
        try {
            Object root = ModernHookBridge.callMethod(pressedIcon, "getViewRootImpl");
            Object value = root != null ? ModernHookBridge.callMethod(root, "getSurfaceControl") : null;
            if (!(value instanceof SurfaceControl) || !((SurfaceControl) value).isValid()) {
                synchronized (LAST_HDR_SURFACE_STATES) {
                    LAST_HDR_SURFACE_STATES.remove(pressedIcon);
                }
                if (pressedIcon.getVisibility() == View.VISIBLE) {
                    scheduleHdrSurfaceRetry(pressedIcon);
                } else {
                    cancelHdrSurfaceRetry(pressedIcon);
                }
                PixelAodLog.log("Pixel UDFPS HDR surface skipped reason=invalid-surface");
                return;
            }
            cancelHdrSurfaceRetry(pressedIcon);
            SurfaceControl surface = (SurfaceControl) value;
            HdrSurfaceState previous;
            synchronized (LAST_HDR_SURFACE_STATES) {
                previous = LAST_HDR_SURFACE_STATES.get(pressedIcon);
                if (!PixelUdfpsHdrUpdatePolicy.shouldApply(
                        previous != null,
                        previous != null && previous.active,
                        previous != null && previous.surface.get() == surface,
                        active,
                        force)) {
                    return;
                }
            }
            boolean ensureSurfaceShown = pressedIcon.getVisibility() == View.VISIBLE
                    && (active || force || previous == null)
                    && readRapidUnlockLayerComposed(
                            pressedIcon.getClass().getClassLoader(), FPP_LAYER_NAME);
            try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
                if (ensureSurfaceShown) {
                    transaction.setVisibility(surface, true);
                }
                transaction.setDesiredHdrHeadroom(surface, headroom);
                transaction.setExtendedRangeBrightness(surface, active ? 7f : 1f, headroom);
                transaction.apply();
            }
            synchronized (LAST_HDR_SURFACE_STATES) {
                LAST_HDR_SURFACE_STATES.put(pressedIcon,
                        new HdrSurfaceState(active, surface));
            }
            boolean surfaceChanged = previous != null && previous.surface.get() != surface;
            PixelAodLog.i("Pixel UDFPS HDR surface pressed=" + active
                    + " headroom=" + headroom
                    + " surfaceChanged=" + surfaceChanged
                    + " forced=" + force);
        } catch (Throwable throwable) {
            PixelAodLog.log("Pixel UDFPS HDR surface update failed", throwable);
        }
    }

    private static void setPressedIlluminationAlpha(ImageView pressedIcon, boolean active) {
        if (pressedIcon == null) {
            return;
        }
        Drawable background = pressedIcon.getBackground();
        if (background instanceof PixelUdfpsPressedIlluminationDrawable) {
            background.setAlpha(PixelUdfpsPressedVisualPolicy.illuminationAlpha(
                    active, true));
        }
    }

    private static void scheduleHdrSurfaceRetry(ImageView pressedIcon) {
        if (pressedIcon == null || !pressedIcon.isAttachedToWindow()
                || pressedIcon.getVisibility() != View.VISIBLE) {
            return;
        }
        synchronized (HDR_SURFACE_RETRY_RUNNABLES) {
            if (HDR_SURFACE_RETRY_RUNNABLES.containsKey(pressedIcon)) {
                return;
            }
            int attempt = HDR_SURFACE_RETRY_ATTEMPTS.getOrDefault(pressedIcon, 0);
            if (attempt >= 12) {
                HDR_SURFACE_RETRY_ATTEMPTS.remove(pressedIcon);
                return;
            }
            HDR_SURFACE_RETRY_ATTEMPTS.put(pressedIcon, attempt + 1);
            Runnable retry = () -> {
                synchronized (HDR_SURFACE_RETRY_RUNNABLES) {
                    HDR_SURFACE_RETRY_RUNNABLES.remove(pressedIcon);
                }
                if (!pressedIcon.isAttachedToWindow()
                        || pressedIcon.getVisibility() != View.VISIBLE) {
                    cancelHdrSurfaceRetry(pressedIcon);
                    return;
                }
                updatePressedHdr(pressedIcon, isPressedTouchActive(pressedIcon), true);
            };
            HDR_SURFACE_RETRY_RUNNABLES.put(pressedIcon, retry);
            pressedIcon.postOnAnimation(retry);
        }
    }

    private static void cancelHdrSurfaceRetry(ImageView pressedIcon) {
        if (pressedIcon == null) {
            return;
        }
        Runnable pending;
        synchronized (HDR_SURFACE_RETRY_RUNNABLES) {
            pending = HDR_SURFACE_RETRY_RUNNABLES.remove(pressedIcon);
            HDR_SURFACE_RETRY_ATTEMPTS.remove(pressedIcon);
        }
        if (pending != null) {
            pressedIcon.removeCallbacks(pending);
        }
    }

    private static SurfaceControl extractValidSurfaceControl(View view) {
        if (android.os.Build.VERSION.SDK_INT < 29 || view == null) {
            return null;
        }
        try {
            Object root = ModernHookBridge.callMethod(view, "getViewRootImpl");
            Object raw = root != null
                    ? ModernHookBridge.callMethod(root, "getSurfaceControl")
                    : null;
            if (raw instanceof SurfaceControl && ((SurfaceControl) raw).isValid()) {
                return (SurfaceControl) raw;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void scheduleUdfpsSurfaceShowResync(View view, String layerName, String source) {
        if (android.os.Build.VERSION.SDK_INT < 29 || view == null
                || !PixelUdfpsPostShadeRecoveryPolicy.isUdfpsRapidUnlockLayer(layerName)) {
            return;
        }
        cancelUdfpsSurfaceShowResync(view);
        final int[] attempts = { 0 };
        final Runnable[] holder = new Runnable[1];
        Runnable task = () -> {
            if (android.os.Build.VERSION.SDK_INT < 29) {
                return;
            }
            synchronized (SURFACE_SHOW_RESYNC_RUNNABLES) {
                if (SURFACE_SHOW_RESYNC_RUNNABLES.get(view) != holder[0]) {
                    return;
                }
            }
            if (!view.isAttachedToWindow()) {
                cancelUdfpsSurfaceShowResync(view);
                return;
            }
            boolean composed = readRapidUnlockLayerComposed(
                    view.getClass().getClassLoader(), layerName);
            if (!composed) {
                cancelUdfpsSurfaceShowResync(view);
                return;
            }
            boolean viewVisible = view.getVisibility() == View.VISIBLE;
            SurfaceControl surface = viewVisible ? extractValidSurfaceControl(view) : null;
            if (surface == null) {
                attempts[0]++;
                // Allow up to 3 frames while fpIconShow(4) transitions view GONE -> VISIBLE,
                // and up to 15 frames (~125ms at 120Hz) for WindowManager to recreate the surface.
                int maxAttempts = viewVisible ? 15 : 3;
                if (attempts[0] < maxAttempts) {
                    postSurfaceResyncStep(view, holder[0], viewVisible);
                } else {
                    cancelUdfpsSurfaceShowResync(view);
                }
                return;
            }
            cancelUdfpsSurfaceShowResync(view);
            if (PixelUdfpsPostShadeRecoveryPolicy.shouldResyncSurfaceVisibility(
                    viewVisible, true, composed)) {
                applyUdfpsSurfaceShow(surface, layerName, source, attempts[0]);
            }
        };
        holder[0] = task;
        synchronized (SURFACE_SHOW_RESYNC_RUNNABLES) {
            SURFACE_SHOW_RESYNC_RUNNABLES.put(view, task);
        }
        postSurfaceResyncStep(view, task, view.getVisibility() == View.VISIBLE);
    }

    private static void postSurfaceResyncStep(View view, Runnable task, boolean viewVisible) {
        if (viewVisible && view.isAttachedToWindow()) {
            view.postOnAnimation(task);
            return;
        }
        Handler handler = view.getHandler();
        if (handler != null) {
            handler.postDelayed(task, 16L);
        } else {
            view.postDelayed(task, 16L);
        }
    }

    private static void ensureUdfpsSurfaceShownNow(View view, String layerName, String source) {
        if (android.os.Build.VERSION.SDK_INT < 29 || view == null
                || !view.isAttachedToWindow() || view.getVisibility() != View.VISIBLE
                || !PixelUdfpsPostShadeRecoveryPolicy.isUdfpsRapidUnlockLayer(layerName)) {
            return;
        }
        boolean composed = readRapidUnlockLayerComposed(
                view.getClass().getClassLoader(), layerName);
        if (!composed) {
            return;
        }
        SurfaceControl surface = extractValidSurfaceControl(view);
        if (surface != null) {
            applyUdfpsSurfaceShow(surface, layerName, source, 0);
        } else {
            scheduleUdfpsSurfaceShowResync(view, layerName, source);
        }
    }

    private static void applyUdfpsSurfaceShow(SurfaceControl surface, String layerName,
            String source, int attempts) {
        if (android.os.Build.VERSION.SDK_INT < 29 || surface == null || !surface.isValid()) {
            return;
        }
        try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
            tx.setVisibility(surface, true);
            tx.apply();
            PixelAodLog.log("pixel-udfps-surface-show-" + layerName, () ->
                    "Pixel UDFPS ensured SurfaceControl visible layer=" + layerName
                            + " attempts=" + attempts
                            + " source=" + source);
        } catch (Throwable t) {
            PixelAodLog.log("Pixel UDFPS surface show resync failed layer=" + layerName
                    + " source=" + source, t);
        }
    }

    private static void cancelUdfpsSurfaceShowResync(View view) {
        if (view == null) {
            return;
        }
        Runnable pending;
        synchronized (SURFACE_SHOW_RESYNC_RUNNABLES) {
            pending = SURFACE_SHOW_RESYNC_RUNNABLES.remove(view);
        }
        if (pending != null) {
            view.removeCallbacks(pending);
            Handler handler = view.getHandler();
            if (handler != null) {
                handler.removeCallbacks(pending);
            }
        }
    }

    private static boolean readRapidUnlockLayerComposed(ClassLoader classLoader, String layerName) {
        String fieldName = PixelUdfpsPostShadeRecoveryPolicy.rapidUnlockComposedFieldName(layerName);
        if (fieldName == null) {
            return false;
        }
        if (classLoader == null) {
            return true;
        }
        try {
            Class<?> rapidClass = ModernHookBridge.findClass(RAPID_UNLOCK_UTILS_CLASS, classLoader);
            Field field = rapidClass.getDeclaredField(fieldName);
            field.setAccessible(true);
            Object val = field.get(null);
            return !(val instanceof Boolean) || (Boolean) val;
        } catch (Throwable ignored) {
            return true;
        }
    }

    static void onShadeOrQsExpansionUpdated(int barState, float shadeExpansionFraction,
            float qsExpansionFraction, boolean dozing) {
        if (dozing) {
            lastObservedShadeOrQsOpen = false;
            return;
        }
        boolean openNow = barState == 2
                || shadeExpansionFraction > 0.02f
                || qsExpansionFraction > 0.02f;
        boolean wasOpen = lastObservedShadeOrQsOpen;
        lastObservedShadeOrQsOpen = openNow;
        if (wasOpen && !openNow && barState == 1) {
            schedulePostShadeOverlayRecovery("QuickSettings#collapsedToKeyguard");
        }
    }

    private static int hookPostShadeOverlayRecovery(ClassLoader classLoader) {
        int count = 0;
        try {
            Class<?> authClass = ModernHookBridge.findClass(AUTH_CONTROLLER_CLASS, classLoader);
            for (Constructor<?> ctor : authClass.getDeclaredConstructors()) {
                ctor.setAccessible(true);
                ModernHookBridge.hookAfter(ctor, param -> {
                    if (param.thisObject != null) {
                        lastAuthController = new WeakReference<>(param.thisObject);
                    }
                });
                count++;
            }
            for (Method method : authClass.getDeclaredMethods()) {
                if (Modifier.isAbstract(method.getModifiers())) {
                    continue;
                }
                String name = method.getName();
                if ("showUdfpsOverlay".equals(name)) {
                    method.setAccessible(true);
                    ModernHookBridge.hookAfter(method, param -> {
                        if (param.thisObject != null) {
                            lastAuthController = new WeakReference<>(param.thisObject);
                            Object uiMech = readObjectField(
                                    param.thisObject, "onScreenFingerprintUiMech");
                            if (uiMech != null) {
                                rememberUiMech(uiMech);
                            }
                        }
                        int reason = extractFirstIntArg(param.args, -1);
                        if (reason == 4) {
                            schedulePostShadeOverlayRecovery(
                                    "OplusBiometricAuthController#showUdfpsOverlay(4)");
                        }
                    });
                    count++;
                } else if ("hideUdfpsOverlay".equals(name)) {
                    method.setAccessible(true);
                    ModernHookBridge.hookBefore(method, param -> {
                        if (param.thisObject != null) {
                            lastAuthController = new WeakReference<>(param.thisObject);
                        }
                        cancelPostShadeOverlayRecovery();
                    });
                    count++;
                }
            }
        } catch (Throwable t) {
            PixelAodLog.log("failed to hook OplusBiometricAuthController overlay recovery", t);
        }

        try {
            Class<?> helperClass = ModernHookBridge.findClass(FP_UNLOCK_HELPER_CLASS, classLoader);
            for (Constructor<?> ctor : helperClass.getDeclaredConstructors()) {
                ctor.setAccessible(true);
                ModernHookBridge.hookAfter(ctor, param -> {
                    if (param.thisObject != null) {
                        lastFpUnlockHelper = new WeakReference<>(param.thisObject);
                    }
                });
                count++;
            }
            for (Method method : helperClass.getDeclaredMethods()) {
                if (!Modifier.isAbstract(method.getModifiers())
                        && "notifyShowFp".equals(method.getName())) {
                    method.setAccessible(true);
                    ModernHookBridge.hookAfter(method, param -> {
                        if (param.thisObject != null) {
                            lastFpUnlockHelper = new WeakReference<>(param.thisObject);
                        }
                        schedulePostShadeOverlayRecovery("KeyguardFpUnlockHelper#notifyShowFp");
                    });
                    count++;
                }
            }
        } catch (Throwable ignored) {
        }

        try {
            Class<?> vmCbClass = ModernHookBridge.findClass(
                    FP_UNLOCK_HELPER_VM_CALLBACK_CLASS, classLoader);
            for (Method method : vmCbClass.getDeclaredMethods()) {
                if (!Modifier.isAbstract(method.getModifiers())
                        && "onQSExpansionChanged".equals(method.getName())) {
                    method.setAccessible(true);
                    ModernHookBridge.hookAfter(method, param -> {
                        Object helper = readObjectField(param.thisObject, "this$0");
                        if (helper != null) {
                            lastFpUnlockHelper = new WeakReference<>(helper);
                        }
                        if (param.args != null && param.args.length > 0
                                && param.args[0] instanceof Number
                                && ((Number) param.args[0]).floatValue() <= 0.01f) {
                            schedulePostShadeOverlayRecovery(
                                    "KeyguardFpUnlockHelper#onQSExpansionChanged(0)");
                        }
                    });
                    count++;
                }
            }
        } catch (Throwable ignored) {
        }

        try {
            Class<?> stateClass = ModernHookBridge.findClass(
                    FP_UNLOCK_HELPER_STATE_LISTENER_CLASS, classLoader);
            for (Method method : stateClass.getDeclaredMethods()) {
                if (!Modifier.isAbstract(method.getModifiers())
                        && "onStateChanged".equals(method.getName())) {
                    method.setAccessible(true);
                    ModernHookBridge.hookAfter(method, param -> {
                        Object helper = readObjectField(param.thisObject, "this$0");
                        if (helper != null) {
                            lastFpUnlockHelper = new WeakReference<>(helper);
                        }
                        if (extractFirstIntArg(param.args, -1) == 1) {
                            schedulePostShadeOverlayRecovery(
                                    "KeyguardFpUnlockHelper#onStateChanged(KEYGUARD)");
                        }
                    });
                    count++;
                }
            }
        } catch (Throwable ignored) {
        }

        try {
            Class<?> rapidCompanionClass = ModernHookBridge.findClass(
                    RAPID_UNLOCK_UTILS_COMPANION_CLASS, classLoader);
            for (Method method : rapidCompanionClass.getDeclaredMethods()) {
                if (Modifier.isAbstract(method.getModifiers())
                        || !"setVisibilityBySurfaceControl".equals(method.getName())) {
                    continue;
                }
                method.setAccessible(true);
                ModernHookBridge.hookAfter(method, param -> {
                    if (param.args == null || param.args.length < 3
                            || !(param.args[0] instanceof View)
                            || !(param.args[1] instanceof Boolean)
                            || !(param.args[2] instanceof String)) {
                        return;
                    }
                    View targetView = (View) param.args[0];
                    boolean wantVisible = (Boolean) param.args[1];
                    String layerName = (String) param.args[2];
                    if (!PixelUdfpsPostShadeRecoveryPolicy.isUdfpsRapidUnlockLayer(layerName)) {
                        return;
                    }
                    if (!wantVisible) {
                        cancelUdfpsSurfaceShowResync(targetView);
                        return;
                    }
                    boolean surfaceValid = extractValidSurfaceControl(targetView) != null;
                    if (PixelUdfpsPostShadeRecoveryPolicy.shouldResyncDroppedRapidUnlockShow(
                            layerName, true, surfaceValid)) {
                        PixelAodLog.i("Pixel UDFPS caught dropped rapid-unlock show layer="
                                + layerName + " vis=" + targetView.getVisibility());
                        scheduleUdfpsSurfaceShowResync(
                                targetView,
                                layerName,
                                "KeyguardRapidUnlockUtils#setVisibilityBySurfaceControl");
                    }
                });
                count++;
            }
        } catch (Throwable t) {
            PixelAodLog.log("failed to hook KeyguardRapidUnlockUtils SurfaceControl visibility", t);
        }
        return count;
    }

    private static int extractFirstIntArg(Object[] args, int fallback) {
        if (args == null) {
            return fallback;
        }
        for (Object arg : args) {
            if (arg instanceof Integer) {
                return (Integer) arg;
            }
        }
        return fallback;
    }

    private static void cancelPostShadeOverlayRecovery() {
        POST_SHADE_RECOVERY_GENERATION.incrementAndGet();
    }

    private static void schedulePostShadeOverlayRecovery(String source) {
        final int generation = POST_SHADE_RECOVERY_GENERATION.incrementAndGet();
        for (long delayMs : POST_SHADE_RECOVERY_DELAYS_MS) {
            final long scheduledDelay = delayMs;
            MAIN.postDelayed(() -> {
                if (POST_SHADE_RECOVERY_GENERATION.get() != generation) {
                    return;
                }
                runPostShadeOverlayRecoveryCheck(source + "+" + scheduledDelay + "ms", generation);
            }, delayMs);
        }
    }

    private static void runPostShadeOverlayRecoveryCheck(String source, int generation) {
        Object uiMech = lastUiMech.get();
        Object authCtrl = lastAuthController.get();
        if (uiMech == null && authCtrl != null) {
            uiMech = readObjectField(authCtrl, "onScreenFingerprintUiMech");
            if (uiMech != null) {
                rememberUiMech(uiMech);
            }
        }
        if (uiMech == null) {
            return;
        }
        if (authCtrl == null) {
            authCtrl = readObjectField(uiMech, "oplusBiometricAuthController");
            if (authCtrl != null) {
                lastAuthController = new WeakReference<>(authCtrl);
            }
        }
        Context context = contextFrom(null, uiMech);
        boolean moduleEnabled = context == null
                || PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_MODULE_ENABLED, true);
        boolean deviceInteractive = context != null && PixelAodRuntimeState.isDeviceInteractive(context);
        boolean aod = isAod(uiMech);
        boolean wakingFromDoze = WAKING_FROM_DOZE.get();

        Object kgStateCtrl = readObjectField(uiMech, "keyguardStateController");
        boolean kgShowing = kgStateCtrl == null || readBooleanField(kgStateCtrl, "mShowing");
        boolean kgGoingAway = readBooleanField(kgStateCtrl, "mKeyguardGoingAway");
        boolean kgOccluded = readBooleanField(kgStateCtrl, "mOccluded");
        boolean primaryBouncer = readBooleanField(kgStateCtrl, "mPrimaryBouncerShowing")
                || LockscreenStackPositionController.isPanelBouncerShowing();

        Object helper = lastFpUnlockHelper.get();
        int barState = LockscreenStackPositionController.currentBarState(
                helper != null ? readIntFieldOrFallback(helper, "statusBarState", 1) : 1);
        boolean panelQsExpanded = LockscreenStackPositionController.isQsExpanded();
        float shadeExp = LockscreenBouncerShadeNotificationController.currentShadeExpansionFraction();
        float qsExp = Math.max(
                LockscreenStackPositionController.currentQsExpansionFraction(),
                LockscreenBouncerShadeNotificationController.currentQsExpansionFraction());

        boolean restingKeyguard = PixelUdfpsPostShadeRecoveryPolicy.isRestingInteractiveKeyguard(
                moduleEnabled, deviceInteractive, aod, wakingFromDoze,
                kgShowing, kgGoingAway, kgOccluded, primaryBouncer,
                barState, panelQsExpanded, shadeExp, qsExp);
        if (!restingKeyguard) {
            return;
        }

        if (helper != null && PixelUdfpsPostShadeRecoveryPolicy.shouldClearStaleHelperQsExpanded(
                true, readBooleanField(helper, "isQsExpanded"))) {
            writeBooleanField(helper, "isQsExpanded", false);
            try {
                ModernHookBridge.callMethod(helper, "updateFingerprintListeningState");
                PixelAodLog.i("Pixel UDFPS cleared stale KeyguardFpUnlockHelper.isQsExpanded source="
                        + source);
            } catch (Throwable ignored) {
            }
        }

        Object updateMonitor = readObjectField(uiMech, "keyguardUpdateMonitor");
        boolean detectionRunning = invokeBooleanMethodOrFalse(
                updateMonitor, "isFingerprintDetectionRunning");
        boolean fpClientStopped = authCtrl == null
                || invokeBooleanMethodOrTrue(authCtrl, "isFpClientStop");

        ImageView fpIcon = findFingerprintIcon(uiMech);
        ImageView pressedIcon = findPressedIcon(uiMech);
        int fpVis = fpIcon != null ? fpIcon.getVisibility() : View.GONE;
        int pressedVis = pressedIcon != null ? pressedIcon.getVisibility() : View.GONE;
        boolean recoverOverlay = PixelUdfpsPostShadeRecoveryPolicy
                .shouldRecoverKeyguardFpOverlayVisibility(
                        true, detectionRunning, fpClientStopped,
                        fpVis, pressedVis, pressedIcon != null);
        ClassLoader uiLoader = uiMech.getClass().getClassLoader();
        boolean ensureFpSurface = fpIcon != null
                && PixelUdfpsPostShadeRecoveryPolicy.shouldEnsureRestingSurfaceVisibility(
                        true, detectionRunning, fpClientStopped, fpVis,
                        readRapidUnlockLayerComposed(uiLoader, FP_LAYER_NAME));
        boolean ensurePressedSurface = pressedIcon != null
                && PixelUdfpsPostShadeRecoveryPolicy.shouldEnsureRestingSurfaceVisibility(
                        true, detectionRunning, fpClientStopped, pressedVis,
                        readRapidUnlockLayerComposed(uiLoader, FPP_LAYER_NAME));
        if (!recoverOverlay && !ensureFpSurface && !ensurePressedSurface) {
            return;
        }

        final Object targetUiMech = uiMech;
        final Object targetAuthCtrl = authCtrl;
        final Handler opticalHandler = resolveOpticalUiHandler(targetUiMech, fpIcon);
        if (opticalHandler == null) {
            return;
        }
        opticalHandler.post(() -> {
            if (POST_SHADE_RECOVERY_GENERATION.get() != generation) {
                return;
            }
            if (isAod(targetUiMech)
                    || invokeBooleanMethodOrTrue(targetAuthCtrl, "isFpClientStop")) {
                return;
            }
            ImageView liveFp = findFingerprintIcon(targetUiMech);
            ImageView livePressed = findPressedIcon(targetUiMech);
            int liveFpVis = liveFp != null ? liveFp.getVisibility() : View.GONE;
            int livePressedVis = livePressed != null ? livePressed.getVisibility() : View.GONE;
            if (liveFpVis == View.VISIBLE
                    && (livePressed == null || livePressedVis == View.VISIBLE)) {
                if (ensureFpSurface && liveFp != null) {
                    ensureUdfpsSurfaceShownNow(liveFp, FP_LAYER_NAME, source + "#resting-fp");
                }
                if (ensurePressedSurface && livePressed != null) {
                    ensureUdfpsSurfaceShownNow(
                            livePressed, FPP_LAYER_NAME, source + "#resting-pressed");
                }
                return;
            }
            writeBooleanField(targetUiMech, "hasHideIconByQs", false);
            writeIntFieldIfPresent(targetUiMech, "fpShowReason", 4);
            try {
                Method fpIconShow = findCompatibleMethod(
                        targetUiMech.getClass(), "fpIconShow", int.class, boolean.class);
                if (fpIconShow != null) {
                    fpIconShow.invoke(targetUiMech, 4, false);
                }
                PixelAodLog.i("Pixel UDFPS recovered post-shade keyguard overlay source=" + source
                        + " prevFpVis=" + liveFpVis + " prevPressedVis=" + livePressedVis);
            } catch (Throwable t) {
                PixelAodLog.log("Pixel UDFPS post-shade fpIconShow(4) failed source=" + source, t);
            }
            opticalHandler.post(() -> {
                if (POST_SHADE_RECOVERY_GENERATION.get() != generation
                        || isAod(targetUiMech)
                        || invokeBooleanMethodOrTrue(targetAuthCtrl, "isFpClientStop")) {
                    return;
                }
                ImageView afterFp = findFingerprintIcon(targetUiMech);
                ImageView afterPressed = findPressedIcon(targetUiMech);
                if (afterFp != null && afterFp.getVisibility() == View.VISIBLE) {
                    scheduleUdfpsSurfaceShowResync(
                            afterFp, FP_LAYER_NAME, source + "#optical-post");
                    if (afterPressed != null && afterPressed.getVisibility() != View.VISIBLE) {
                        afterPressed.setVisibility(View.VISIBLE);
                    }
                }
                if (afterPressed != null && afterPressed.getVisibility() == View.VISIBLE) {
                    scheduleUdfpsSurfaceShowResync(
                            afterPressed, FPP_LAYER_NAME, source + "#optical-post");
                    updatePressedHdr(afterPressed, isPressedTouchActive(afterPressed), true);
                }
            });
        });
    }

    private static Handler resolveOpticalUiHandler(Object uiMech, ImageView fpIcon) {
        Object direct = readObjectField(uiMech, "opticalUiUpdateHandler");
        if (direct instanceof Handler) {
            return (Handler) direct;
        }
        return fpIcon != null ? fpIcon.getHandler() : null;
    }

    private static int readIntFieldOrFallback(Object receiver, String fieldName, int fallback) {
        Object val = readObjectField(receiver, fieldName);
        return val instanceof Number ? ((Number) val).intValue() : fallback;
    }

    private static void writeIntFieldIfPresent(Object receiver, String fieldName, int value) {
        if (receiver == null || fieldName == null) {
            return;
        }
        Class<?> current = receiver.getClass();
        while (current != null) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.setInt(receiver, value);
                return;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            } catch (Throwable ignored) {
                return;
            }
        }
    }

    private static boolean invokeBooleanMethodOrFalse(Object receiver, String methodName) {
        if (receiver == null) {
            return false;
        }
        try {
            Object val = ModernHookBridge.callMethod(receiver, methodName);
            return val instanceof Boolean && (Boolean) val;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean invokeBooleanMethodOrTrue(Object receiver, String methodName) {
        if (receiver == null) {
            return true;
        }
        try {
            Object val = ModernHookBridge.callMethod(receiver, methodName);
            return !(val instanceof Boolean) || (Boolean) val;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static void setPressedTouchState(Object uiMech, boolean touchDown, String source) {
        ImageView pressedIcon = findPressedIcon(uiMech);
        if (pressedIcon == null) {
            return;
        }
        rememberPressedOriginal(pressedIcon);
        synchronized (PRESSED_TOUCH_STATES) {
            PRESSED_TOUCH_STATES.put(pressedIcon, touchDown);
        }
        if (touchDown) {
            ImageView primaryIcon = findFingerprintIcon(uiMech);
            if (primaryIcon != null) {
                hideDimmedIconOverlay(primaryIcon);
            }
        }
        dispatchViewOperation(pressedIcon, source, () -> {
            if (touchDown) {
                ensureUdfpsSurfaceShownNow(pressedIcon, FPP_LAYER_NAME, source + "#touch-down");
            }
            applyPressedCarrierVisibility(pressedIcon, touchDown, source);
        });
    }

    private static boolean isPressedTouchActive(ImageView pressedIcon) {
        synchronized (PRESSED_TOUCH_STATES) {
            return Boolean.TRUE.equals(PRESSED_TOUCH_STATES.get(pressedIcon));
        }
    }

    private static float originalPressedAlpha(ImageView pressedIcon) {
        synchronized (ORIGINAL_PRESSED_ALPHAS) {
            Float original = ORIGINAL_PRESSED_ALPHAS.get(pressedIcon);
            return original != null ? original : 1f;
        }
    }

    private static void applyPressedCarrierVisibility(ImageView pressedIcon, boolean touchDown,
            String source) {
        if (pressedIcon == null) {
            return;
        }
        applyPressedCarrierVisualOnly(pressedIcon, touchDown);
        updatePressedHdr(pressedIcon, touchDown, touchDown);
        PixelAodLog.log("pixel-udfps-stable-pressed-carrier", () ->
                "Pixel UDFPS stable pressed carrier source=" + source
                        + " touchDown=" + touchDown
                        + " viewAlpha=" + pressedIcon.getAlpha()
                        + " backgroundAlpha=" + (pressedIcon.getBackground() != null
                        ? pressedIcon.getBackground().getAlpha() : -1));
    }

    private static void applyPressedCarrierVisualOnly(ImageView pressedIcon, boolean touchDown) {
        float targetAlpha = PixelUdfpsPressedVisualPolicy.pressedCarrierViewAlpha(
                touchDown, originalPressedAlpha(pressedIcon));
        if (Float.compare(pressedIcon.getAlpha(), targetAlpha) != 0) {
            pressedIcon.setAlpha(targetAlpha);
        }
        if (PixelUdfpsPressedVisualPolicy.useModulePressedCarrier(
                isHdrPressEffectEnabled(pressedIcon.getContext()))) {
            setPressedIlluminationAlpha(pressedIcon, touchDown);
        }
    }

    private static void reassertPressedCarrierVisibility(ImageView pressedIcon, String source) {
        if (pressedIcon == null) {
            return;
        }
        boolean tracked;
        synchronized (ORIGINAL_PRESSED_ALPHAS) {
            tracked = ORIGINAL_PRESSED_ALPHAS.containsKey(pressedIcon);
        }
        if (!tracked) {
            return;
        }
        boolean touchDown = isPressedTouchActive(pressedIcon);
        dispatchViewOperation(pressedIcon, source,
                () -> applyPressedCarrierVisualOnly(pressedIcon, touchDown));
    }

    /** Runs a mutation on the view hierarchy's owning handler, including the vendor optical view. */
    private static void dispatchViewOperation(View view, String source, Runnable operation) {
        if (view == null || operation == null) {
            return;
        }
        Handler handler = view.getHandler();
        if (handler != null && Looper.myLooper() == handler.getLooper()) {
            operation.run();
            return;
        }
        if (handler != null) {
            handler.post(operation);
            return;
        }
        if (!view.post(operation)) {
            PixelAodLog.log("Pixel UDFPS view mutation deferred source=" + source
                    + " reason=no-owner-handler");
        }
    }

    private static void restoreOriginal(ImageView icon, String source) {
        if (icon == null) {
            return;
        }
        cancelCustomAodExit(icon);
        Drawable original;
        Drawable originalBackground;
        ColorStateList originalTint;
        ColorFilter originalFilter;
        ImageView.ScaleType originalScaleType;
        Float originalScaleX;
        Float originalScaleY;
        synchronized (ORIGINAL_DRAWABLES) {
            original = ORIGINAL_DRAWABLES.remove(icon);
            originalBackground = ORIGINAL_BACKGROUNDS.remove(icon);
            originalTint = ORIGINAL_TINTS.remove(icon);
            originalFilter = ORIGINAL_FILTERS.remove(icon);
            originalScaleType = ORIGINAL_SCALE_TYPES.remove(icon);
            originalScaleX = ORIGINAL_SCALE_X.remove(icon);
            originalScaleY = ORIGINAL_SCALE_Y.remove(icon);
        }
        PixelUdfpsDrawable pixel;
        synchronized (DRAWABLES) {
            pixel = DRAWABLES.remove(icon);
        }
        if (pixel != null && icon.getDrawable() == pixel) {
            setPrimaryImageDrawableUnchecked(icon, original);
        }
        if (pixel != null || originalBackground != null) {
            icon.setBackground(originalBackground);
        }
        if (originalTint != null) {
            icon.setImageTintList(originalTint);
        }
        if (originalFilter != null) {
            icon.setColorFilter(originalFilter);
        }
        if (originalScaleType != null) {
            icon.setScaleType(originalScaleType);
        }
        if (originalScaleX != null) {
            icon.setScaleX(originalScaleX);
        }
        if (originalScaleY != null) {
            icon.setScaleY(originalScaleY);
        }
        PixelAodLog.log("Pixel UDFPS restored native icon source=" + source);
    }

    private static void restorePressed(ImageView pressedIcon, String source) {
        if (pressedIcon == null) {
            return;
        }
        Drawable drawable;
        Drawable background;
        ColorStateList tint;
        ColorFilter filter;
        float originalAlpha = originalPressedAlpha(pressedIcon);
        synchronized (ORIGINAL_PRESSED_DRAWABLES) {
            if (!ORIGINAL_PRESSED_DRAWABLES.containsKey(pressedIcon)) {
                return;
            }
            drawable = ORIGINAL_PRESSED_DRAWABLES.remove(pressedIcon);
            background = ORIGINAL_PRESSED_BACKGROUNDS.remove(pressedIcon);
            tint = ORIGINAL_PRESSED_TINTS.remove(pressedIcon);
            filter = ORIGINAL_PRESSED_FILTERS.remove(pressedIcon);
        }
        pressedIcon.setImageDrawable(drawable);
        pressedIcon.setBackground(background);
        if (tint != null) {
            pressedIcon.setImageTintList(tint);
        }
        if (filter != null) {
            pressedIcon.setColorFilter(filter);
        }
        pressedIcon.setAlpha(originalAlpha);
        synchronized (ORIGINAL_PRESSED_ALPHAS) {
            ORIGINAL_PRESSED_ALPHAS.remove(pressedIcon);
        }
        synchronized (PRESSED_TOUCH_STATES) {
            PRESSED_TOUCH_STATES.remove(pressedIcon);
        }
        synchronized (LAST_HDR_SURFACE_STATES) {
            LAST_HDR_SURFACE_STATES.remove(pressedIcon);
        }
        PixelAodLog.log("Pixel UDFPS restored native pressed icon source=" + source);
    }

    private static void rememberOriginal(ImageView icon) {
        rememberOriginalWithDrawable(icon, icon.getDrawable());
    }

    private static void rememberOriginalWithDrawable(ImageView icon, Drawable drawable) {
        synchronized (ORIGINAL_DRAWABLES) {
            if (ORIGINAL_DRAWABLES.containsKey(icon)) {
                return;
            }
            ORIGINAL_DRAWABLES.put(icon, drawable instanceof PixelUdfpsDrawable ? null : drawable);
            ORIGINAL_BACKGROUNDS.put(icon, icon.getBackground());
            ORIGINAL_TINTS.put(icon, icon.getImageTintList());
            ORIGINAL_FILTERS.put(icon, icon.getColorFilter());
            ORIGINAL_SCALE_TYPES.put(icon, icon.getScaleType());
            ORIGINAL_SCALE_X.put(icon, icon.getScaleX());
            ORIGINAL_SCALE_Y.put(icon, icon.getScaleY());
        }
    }

    private static void scheduleDiscovery(Context context, Object uiMech, String source,
            boolean animate, boolean force) {
        synchronized (DISCOVERY_ATTEMPTS) {
            if (DISCOVERY_RUNNABLES.containsKey(uiMech)) {
                return;
            }
            DISCOVERY_ATTEMPTS.put(uiMech, 0);
        }
        Runnable[] holder = new Runnable[1];
        Runnable runnable = () -> {
            int attempt;
            synchronized (DISCOVERY_ATTEMPTS) {
                attempt = DISCOVERY_ATTEMPTS.getOrDefault(uiMech, 0);
                DISCOVERY_ATTEMPTS.put(uiMech, attempt + 1);
            }
            if (findFingerprintIcon(uiMech) != null) {
                synchronized (DISCOVERY_RUNNABLES) {
                    DISCOVERY_RUNNABLES.remove(uiMech);
                }
                synchronized (DISCOVERY_ATTEMPTS) {
                    DISCOVERY_ATTEMPTS.remove(uiMech);
                }
                requestVisualState(context, uiMech, source + "#discovered", animate, force);
                return;
            }
            if (attempt + 1 >= DISCOVERY_RETRY_DELAYS_MS.length) {
                synchronized (DISCOVERY_RUNNABLES) {
                    DISCOVERY_RUNNABLES.remove(uiMech);
                }
                PixelAodLog.log("Pixel UDFPS discovery exhausted source=" + source);
                return;
            }
            MAIN.postDelayed(holder[0], DISCOVERY_RETRY_DELAYS_MS[attempt + 1]);
        };
        holder[0] = runnable;
        synchronized (DISCOVERY_RUNNABLES) {
            DISCOVERY_RUNNABLES.put(uiMech, runnable);
        }
        MAIN.postDelayed(runnable, DISCOVERY_RETRY_DELAYS_MS[0]);
    }

    private static void cancelDiscovery(Object uiMech) {
        Runnable runnable;
        synchronized (DISCOVERY_RUNNABLES) {
            runnable = DISCOVERY_RUNNABLES.remove(uiMech);
        }
        if (runnable != null) {
            MAIN.removeCallbacks(runnable);
        }
        synchronized (DISCOVERY_ATTEMPTS) {
            DISCOVERY_ATTEMPTS.remove(uiMech);
        }
    }

    private static void rememberUiMech(Object uiMech) {
        lastUiMech = new WeakReference<>(uiMech);
        PixelAodHook.rememberFingerprintAodInstance("OnScreenFingerprintUiMech", uiMech);
    }

    private static PixelUdfpsStateMachine stateFor(Object uiMech) {
        synchronized (STATES) {
            PixelUdfpsStateMachine state = STATES.get(uiMech);
            if (state == null) {
                state = new PixelUdfpsStateMachine();
                STATES.put(uiMech, state);
            }
            return state;
        }
    }

    private static void dispatch(Object uiMech, PixelUdfpsStateMachine.Event event,
            String source) {
        if (uiMech == null) {
            return;
        }
        PixelUdfpsStateMachine.Snapshot snapshot = stateFor(uiMech).dispatch(event);
        String stateText = snapshot.toString();
        synchronized (LAST_STATE_LOGS) {
            if (stateText.equals(LAST_STATE_LOGS.get(uiMech))) {
                return;
            }
            LAST_STATE_LOGS.put(uiMech, stateText);
        }
        PixelAodLog.i("Pixel UDFPS transition event=" + event
                + " source=" + source + " " + stateText);
    }

    private static void showPress(Object uiMech, String source) {
        ImageView icon = findFingerprintIcon(uiMech);
        if (icon == null || !isReplacementEnabled(icon.getContext())) {
            return;
        }
        if (isHdrPressEffectEnabled(icon.getContext())) {
            ImageView pressedIcon = findPressedIcon(uiMech);
            boolean hdrEnabled = isHdrPressEffectEnabled(icon.getContext());
            dispatchViewOperation(pressedIcon, source + "#show-pressed", () -> {
                configurePressedIcon(pressedIcon, hdrEnabled);
                updatePressedHdr(pressedIcon, true);
                logPressedCarrierIfChanged(uiMech, pressedIcon, true, hdrEnabled, source);
            });
            dispatchViewOperation(icon, source + "#show-primary", () -> {
                PixelUdfpsGlowOverlay existing;
                synchronized (GLOW_OVERLAYS) {
                    existing = GLOW_OVERLAYS.get(icon);
                }
                if (existing != null) {
                    existing.hidePress();
                }
            });
            PixelAodLog.i("Pixel UDFPS HDR press=show source=" + source);
            return;
        }
        // HDR disabled means native optical pressed illumination, matching stable 0.1.331.
        // Do not add a module overlay before authentication.
        dispatchViewOperation(icon, source + "#show-primary-native", () -> {
            PixelUdfpsGlowOverlay overlay;
            synchronized (GLOW_OVERLAYS) {
                overlay = GLOW_OVERLAYS.get(icon);
            }
            if (overlay != null) {
                overlay.hidePress();
            }
        });
        PixelAodLog.i("Pixel UDFPS press=native-optical source=" + source);
    }

    private static void hidePress(Object uiMech, String source) {
        ImageView icon = findFingerprintIcon(uiMech);
        if (icon == null) {
            return;
        }
        ImageView pressedIcon = findPressedIcon(uiMech);
        dispatchViewOperation(pressedIcon, source + "#hide-pressed", () -> {
            updatePressedHdr(pressedIcon, false);
            logPressedCarrierIfChanged(uiMech, pressedIcon, false,
                    isHdrPressEffectEnabled(icon.getContext()), source + "#hide");
        });
        dispatchViewOperation(icon, source + "#hide-primary", () -> {
            PixelUdfpsGlowOverlay overlay;
            synchronized (GLOW_OVERLAYS) {
                overlay = GLOW_OVERLAYS.get(icon);
            }
            if (overlay != null) {
                overlay.hidePress();
                PixelAodLog.i("Pixel UDFPS press glow=hide source=" + source);
            }
        });
    }

    private static void stopPress(Object uiMech, String source) {
        if (uiMech == null) {
            return;
        }
        ImageView icon = findFingerprintIcon(uiMech);
        if (icon == null || !PixelUdfpsOwnershipPolicy.mayMutateVendorVisuals(
                isReplacementEnabled(icon.getContext()), hasTrackedReplacementState(icon))) {
            return;
        }
        dispatch(uiMech, PixelUdfpsStateMachine.Event.FAILURE, source);
        hidePress(uiMech, source);
        requestVisualState(null, uiMech, source, false, true);
    }

    private static void showSuccess(Object uiMech, String source) {
        if (uiMech == null) {
            return;
        }
        ImageView icon = findFingerprintIcon(uiMech);
        if (icon == null) {
            return;
        }
        Context context = icon.getContext();
        boolean replacementOwned = isReplacementEnabled(context);
        if (replacementOwned) {
            dispatch(uiMech, PixelUdfpsStateMachine.Event.SUCCESS, source);
        }
        if (!isSuccessRippleOwned(context)) {
            if (replacementOwned) {
                hidePress(uiMech, source + "#native-success");
            }
            PixelAodLog.i("Pixel UDFPS success ripple=native source=" + source
                    + " replacement=" + replacementOwned);
            return;
        }
        // The vendor ImageView is read only as a geometry anchor. The overlay is an independent
        // WindowManager surface and never changes the system glyph, alpha, scale, pressed carrier,
        // HDR headroom, or AOD lifecycle.
        PixelUdfpsGlowOverlay overlay = glowOverlay(icon);
        overlay.showSuccess(glowSpec(icon));
        PixelAodLog.i("Pixel UDFPS success glow=show source=" + source
                + " replacement=" + replacementOwned);
    }

    private static PixelUdfpsGlowOverlay glowOverlay(ImageView icon) {
        synchronized (GLOW_OVERLAYS) {
            PixelUdfpsGlowOverlay overlay = GLOW_OVERLAYS.get(icon);
            if (overlay == null) {
                overlay = new PixelUdfpsGlowOverlay(icon.getContext());
                GLOW_OVERLAYS.put(icon, overlay);
            }
            return overlay;
        }
    }

    private static PixelUdfpsGlowOverlay.GlowSpec glowSpec(ImageView icon) {
        int[] location = new int[2];
        try {
            icon.getLocationOnScreen(location);
        } catch (Throwable ignored) {
        }
        float centerX = location[0] + icon.getWidth() / 2f;
        float centerY = location[1] + icon.getHeight() / 2f;
        float density = icon.getResources().getDisplayMetrics().density;
        boolean dark = isDark(icon.getContext());
        int introColor = dark ? Color.WHITE
                : resolveToneColor(icon.getContext(), "system_accent1_0", Color.WHITE);
        int successColor = dark ? resolveToneColor(
                icon.getContext(), "system_accent1_200", Color.WHITE)
                : resolveToneColor(icon.getContext(), "system_accent1_500",
                        Color.rgb(25, 90, 100));
        return new PixelUdfpsGlowOverlay.GlowSpec(centerX, centerY, density * 32f,
                introColor, successColor, dark ? 1f : 1.35f);
    }

    static boolean startCustomAodExit(Object uiMech) {
        if (uiMech == null) {
            return false;
        }
        ImageView icon = findFingerprintIcon(uiMech);
        if (icon == null || !isReplacementEnabled(icon.getContext())) {
            return false;
        }
        if (!isAodExitAnimationEnabled(icon.getContext())) {
            return false;
        }
        PixelUdfpsDrawable drawable;
        synchronized (DRAWABLES) {
            drawable = DRAWABLES.get(icon);
        }
        if (drawable == null) {
            if (icon.getHandler() == null
                    || Looper.myLooper() != icon.getHandler().getLooper()) {
                icon.post(() -> {
                    applyVisualState(icon.getContext(), uiMech,
                            "custom-aod-exit#prepare", false, true, true);
                    startCustomAodExit(uiMech);
                });
                return true;
            }
            applyVisualState(icon.getContext(), uiMech,
                    "custom-aod-exit#prepare", false, true, true);
            synchronized (DRAWABLES) {
                drawable = DRAWABLES.get(icon);
            }
        }
        if (drawable == null) {
            return false;
        }
        final PixelUdfpsDrawable targetDrawable = drawable;
        Runnable start = () -> {
            cancelCustomAodExit(icon);
            if (icon.getDrawable() != targetDrawable) {
                setPrimaryImageDrawableUnchecked(icon, targetDrawable);
            }
            if (!SystemAnimationScalePolicy.animationsEnabled()) {
                targetDrawable.setExitFadeAlpha(0f);
                PixelAodLog.i("Pixel UDFPS custom AOD exit=snap reason=system-animation-scale");
                return;
            }
            ValueAnimator animator = ValueAnimator.ofFloat(targetDrawable.getExitFadeAlpha(), 0f);
            animator.setDuration(resolveAodExitDuration(uiMech));
            animator.setInterpolator(new android.view.animation.LinearInterpolator());
            animator.addUpdateListener(valueAnimator ->
                    targetDrawable.setExitFadeAlpha((Float) valueAnimator.getAnimatedValue()));
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    synchronized (EXIT_ANIMATORS) {
                        if (EXIT_ANIMATORS.get(icon) == animation) {
                            EXIT_ANIMATORS.remove(icon);
                        }
                    }
                    PixelAodLog.log("Pixel UDFPS custom AOD exit=end");
                }
            });
            synchronized (EXIT_ANIMATORS) {
                EXIT_ANIMATORS.put(icon, animator);
            }
            PixelAodLog.i("Pixel UDFPS custom AOD exit=start duration="
                    + animator.getDuration());
            animator.start();
        };
        if (icon.getHandler() != null && Looper.myLooper() == icon.getHandler().getLooper()) {
            start.run();
        } else {
            icon.post(start);
        }
        return true;
    }

    static void cancelCustomAodExit(ImageView icon) {
        if (icon == null) {
            return;
        }
        ValueAnimator animator;
        synchronized (EXIT_ANIMATORS) {
            animator = EXIT_ANIMATORS.remove(icon);
        }
        if (animator != null) {
            animator.cancel();
            PixelAodLog.log("Pixel UDFPS custom AOD exit=cancel");
        }
    }

    private static boolean isCustomAodExitRunning(ImageView icon) {
        synchronized (EXIT_ANIMATORS) {
            ValueAnimator animator = EXIT_ANIMATORS.get(icon);
            return animator != null && (animator.isStarted() || animator.isRunning());
        }
    }

    private static long resolveAodExitDuration(Object uiMech) {
        long duration = 500L;
        try {
            Class<?> clazz = Class.forName(FINGERPRINT_UTILS_CLASS, false,
                    uiMech.getClass().getClassLoader());
            Field instanceField = clazz.getDeclaredField("INSTANCE");
            instanceField.setAccessible(true);
            Object instance = instanceField.get(null);
            Object result = ModernHookBridge.callMethod(instance, "getFadeOutAnimTime");
            if (result instanceof Number) {
                duration = ((Number) result).longValue();
            }
        } catch (Throwable throwable) {
            PixelAodLog.log("Pixel UDFPS AOD exit duration fallback reason="
                    + throwable.getClass().getSimpleName());
        }
        return PixelUdfpsStateMachine.clampAodExitDurationMillis(duration);
    }

    private static boolean isHdrPressEffectEnabled(Context context) {
        return context != null && PixelAodSettings.getBoolean(context,
                PixelAodSettings.KEY_UDFPS_HDR_PRESS_EFFECT, true);
    }

    private static boolean isSuccessRippleEnabled(Context context) {
        return PixelAodUdfpsRuntimePolicy.successRippleEnabled(context);
    }

    private static boolean isSuccessRippleOwned(Context context) {
        return PixelAodUdfpsRuntimePolicy.pixelOwnsSuccessRipple(context);
    }

    private static boolean isAodExitAnimationEnabled(Context context) {
        return context != null && PixelAodSettings.getBoolean(context,
                PixelAodSettings.KEY_UDFPS_AOD_EXIT_ANIMATION, true);
    }

    private static boolean isReplacementEnabled(Context context) {
        return PixelAodUdfpsRuntimePolicy.pixelOwnsReplacement(context);
    }

    private static boolean hasTrackedReplacementState(ImageView icon) {
        if (icon == null) {
            return false;
        }
        synchronized (DRAWABLES) {
            if (DRAWABLES.containsKey(icon)) {
                return true;
            }
        }
        synchronized (ORIGINAL_DRAWABLES) {
            return ORIGINAL_DRAWABLES.containsKey(icon);
        }
    }

    private static boolean isDark(Context context) {
        return context != null
                && (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static boolean isInteractive(Context context) {
        if (context == null) {
            return false;
        }
        PowerManager manager = context.getSystemService(PowerManager.class);
        return manager != null && manager.isInteractive();
    }

    private static int resolveToneColor(Context context, String name, int fallback) {
        if (context == null) {
            return fallback;
        }
        try {
            for (String pkg : PixelUdfpsDrawable.toneColorLookupPackages(context.getPackageName())) {
                int id = context.getResources().getIdentifier(name, "color", pkg);
                if (id != 0) {
                    return context.getColor(id);
                }
            }
            return fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static void logLiveStateIfChanged(Object uiMech, boolean aod,
            boolean liveTouchDown, boolean dimmedOverlay, boolean displayDoze,
            String source, ImageView icon) {
        Drawable currentDrawable = icon.getDrawable();
        String state = "surface=" + (aod ? "AOD" : "LOCKSCREEN")
                + ",touchDown=" + liveTouchDown
                + ",dimmedOverlay=" + dimmedOverlay
                + ",displayDoze=" + displayDoze
                + ",drawable="
                + (currentDrawable != null ? currentDrawable.getClass().getSimpleName() : "null")
                + ",visibility=" + icon.getVisibility()
                + ",viewAlpha=" + icon.getAlpha()
                + ",drawableAlpha=" + (currentDrawable != null ? currentDrawable.getAlpha() : -1);
        synchronized (LAST_STATE_LOGS) {
            if (state.equals(LAST_STATE_LOGS.get(uiMech))) {
                return;
            }
            LAST_STATE_LOGS.put(uiMech, state);
        }
        PixelAodLog.i("Pixel UDFPS visual owner=PRIMARY source=" + source + " " + state);
    }

    private static void logPressedCarrierIfChanged(Object uiMech, ImageView pressedIcon,
            boolean liveTouchDown, boolean hdrEnabled, String source) {
        if (uiMech == null || pressedIcon == null) {
            return;
        }
        Drawable background = pressedIcon.getBackground();
        Drawable drawable = pressedIcon.getDrawable();
        Drawable foreground = pressedIcon.getForeground();
        boolean surfaceValid = false;
        try {
            Object root = ModernHookBridge.callMethod(pressedIcon, "getViewRootImpl");
            Object value = root != null ? ModernHookBridge.callMethod(root, "getSurfaceControl")
                    : null;
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                surfaceValid = value instanceof SurfaceControl
                        && ((SurfaceControl) value).isValid();
            }
        } catch (Throwable ignored) {
        }
        String state = "touchDown=" + liveTouchDown
                + ",visibility=" + pressedIcon.getVisibility()
                + ",viewAlpha=" + pressedIcon.getAlpha()
                + ",imageAlpha=" + pressedIcon.getImageAlpha()
                + ",pressed=" + pressedIcon.isPressed()
                + ",drawable=" + (drawable == null ? "null" : drawable.getClass().getSimpleName())
                + ",drawableAlpha=" + (drawable == null ? -1 : drawable.getAlpha())
                + ",background=" + (background == null
                        ? "null" : background.getClass().getSimpleName())
                + ",backgroundAlpha=" + (background == null ? -1 : background.getAlpha())
                + ",foreground=" + (foreground == null
                        ? "null" : foreground.getClass().getSimpleName())
                + ",foregroundAlpha=" + (foreground == null ? -1 : foreground.getAlpha())
                + ",hdrActive=" + PixelUdfpsPressedVisualPolicy.primaryDrawablePressed(
                        liveTouchDown, hdrEnabled)
                + ",surfaceValid=" + surfaceValid
                + ",headroom=" + maxHdrHeadroom(pressedIcon)
                + ",thread=" + Thread.currentThread().getName();
        synchronized (LAST_PRESSED_CARRIER_LOGS) {
            if (state.equals(LAST_PRESSED_CARRIER_LOGS.get(uiMech))) {
                return;
            }
            LAST_PRESSED_CARRIER_LOGS.put(uiMech, state);
        }
        PixelAodLog.i("Pixel UDFPS pressed carrier rendererMode=PRIMARY source="
                + source + " " + state);
    }

    private static ImageView findFingerprintIcon(Object uiMech) {
        if (uiMech == null) {
            return null;
        }
        String[] names = {
                "fpIcon", "mFpIcon", "fingerprintIcon", "mFingerprintIcon",
                "fpIconView", "mFpIconView", "udfpsIcon", "mUdfpsIcon"
        };
        for (String name : names) {
            Object value = readObjectField(uiMech, name);
            if (value instanceof ImageView) {
                return (ImageView) value;
            }
        }
        try {
            Object value = ModernHookBridge.callMethod(uiMech, "getFingerprintIcon");
            if (value instanceof ImageView) {
                return (ImageView) value;
            }
        } catch (Throwable ignored) {
        }
        Class<?> current = uiMech.getClass();
        while (current != null) {
            for (Field field : current.getDeclaredFields()) {
                String name = field.getName().toLowerCase(java.util.Locale.ROOT);
                if (!ImageView.class.isAssignableFrom(field.getType())
                        || (!name.contains("fp") && !name.contains("finger")
                        && !name.contains("udfps"))) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    Object value = field.get(uiMech);
                    if (value instanceof ImageView) {
                        return (ImageView) value;
                    }
                } catch (Throwable ignored) {
                }
            }
            current = current.getSuperclass();
        }
        return null;
    }

    private static ImageView findPressedIcon(Object uiMech) {
        if (uiMech == null) {
            return null;
        }
        for (String name : new String[] {
                "pressedIcon", "mPressedIcon", "fingerprintPressedIcon", "mFingerprintPressedIcon"
        }) {
            Object value = readObjectField(uiMech, name);
            if (value instanceof ImageView) {
                return (ImageView) value;
            }
        }
        try {
            Object value = ModernHookBridge.callMethod(uiMech, "getFingerprintPressedIcon");
            if (value instanceof ImageView) {
                return (ImageView) value;
            }
        } catch (Throwable ignored) {
        }
        Class<?> current = uiMech.getClass();
        while (current != null) {
            for (Field field : current.getDeclaredFields()) {
                String name = field.getName().toLowerCase(java.util.Locale.ROOT);
                if (!ImageView.class.isAssignableFrom(field.getType())
                        || (!name.contains("pressed") && !name.contains("press"))) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    Object value = field.get(uiMech);
                    if (value instanceof ImageView) {
                        return (ImageView) value;
                    }
                } catch (Throwable ignored) {
                }
            }
            current = current.getSuperclass();
        }
        return null;
    }

    private static void rememberPressedOriginal(ImageView icon) {
        synchronized (ORIGINAL_PRESSED_DRAWABLES) {
            boolean moduleCarrier =
                    icon.getBackground() instanceof PixelUdfpsPressedIlluminationDrawable;
            if (!moduleCarrier) {
                // Refresh the native snapshot while OPlus still owns the carrier. Constructors
                // can initially expose null drawables and populate the real optical assets later.
                ORIGINAL_PRESSED_DRAWABLES.put(icon, icon.getDrawable());
                ORIGINAL_PRESSED_BACKGROUNDS.put(icon, icon.getBackground());
                ORIGINAL_PRESSED_TINTS.put(icon, icon.getImageTintList());
                ORIGINAL_PRESSED_FILTERS.put(icon, icon.getColorFilter());
            }
        }
        synchronized (ORIGINAL_PRESSED_ALPHAS) {
            if (!ORIGINAL_PRESSED_ALPHAS.containsKey(icon)) {
                ORIGINAL_PRESSED_ALPHAS.put(icon, icon.getAlpha());
            }
        }
    }

    private static Object readObjectField(Object receiver, String fieldName) {
        if (receiver == null) {
            return null;
        }
        try {
            return ModernHookBridge.getObjectField(receiver, fieldName);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean readBooleanField(Object receiver, String fieldName) {
        Object value = readObjectField(receiver, fieldName);
        return value instanceof Boolean && (Boolean) value;
    }

    private static void writeBooleanField(Object receiver, String fieldName, boolean value) {
        if (receiver == null || fieldName == null) {
            return;
        }
        Class<?> current = receiver.getClass();
        while (current != null) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.setBoolean(receiver, value);
                return;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            } catch (Throwable ignored) {
                return;
            }
        }
    }

    private static Boolean firstBoolean(Object[] args) {
        if (args == null) {
            return null;
        }
        for (Object arg : args) {
            if (arg instanceof Boolean) {
                return (Boolean) arg;
            }
        }
        return null;
    }

    private static Boolean visibilityArgument(Object[] args) {
        return PixelUdfpsStateMachine.visibilityArgument(args);
    }

    private static boolean isFingerprintSource(Object[] args) {
        if (args == null) {
            return false;
        }
        for (Object arg : args) {
            if (arg != null && "FINGERPRINT".equalsIgnoreCase(String.valueOf(arg))) {
                return true;
            }
        }
        return false;
    }

    private static Context contextFrom(ModernHookBridge.HookParam param, Object fallback) {
        if (param != null) {
            if (param.thisObject instanceof View) {
                return ((View) param.thisObject).getContext();
            }
            if (param.args != null) {
                for (Object arg : param.args) {
                    if (arg instanceof Context) {
                        return (Context) arg;
                    }
                    if (arg instanceof View) {
                        return ((View) arg).getContext();
                    }
                }
            }
        }
        Object directContext = readObjectField(fallback, "context");
        if (directContext instanceof Context) {
            return (Context) directContext;
        }
        ImageView icon = findFingerprintIcon(fallback);
        return icon != null ? icon.getContext() : null;
    }

    private static Method findCompatibleMethod(Class<?> clazz, String name,
            Class<?>... parameterTypes) {
        Class<?> current = clazz;
        while (current != null) {
            for (Method method : current.getDeclaredMethods()) {
                if (!name.equals(method.getName())
                        || method.getParameterCount() != parameterTypes.length) {
                    continue;
                }
                Class<?>[] actual = method.getParameterTypes();
                boolean compatible = true;
                for (int i = 0; i < actual.length; i++) {
                    if (!wrap(actual[i]).isAssignableFrom(wrap(parameterTypes[i]))) {
                        compatible = false;
                        break;
                    }
                }
                if (compatible) {
                    method.setAccessible(true);
                    return method;
                }
            }
            current = current.getSuperclass();
        }
        return null;
    }

    private static Class<?> wrap(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        if (type == float.class) {
            return Float.class;
        }
        if (type == double.class) {
            return Double.class;
        }
        if (type == int.class) {
            return Integer.class;
        }
        if (type == long.class) {
            return Long.class;
        }
        if (type == boolean.class) {
            return Boolean.class;
        }
        if (type == byte.class) {
            return Byte.class;
        }
        if (type == short.class) {
            return Short.class;
        }
        if (type == char.class) {
            return Character.class;
        }
        return type;
    }

    private static Object defaultReturnValue(Class<?> type) {
        if (type == null || !type.isPrimitive() || type == void.class) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return (char) 0;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0f;
        }
        if (type == double.class) {
            return 0d;
        }
        return null;
    }

    private static boolean contains(String[] values, String candidate) {
        for (String value : values) {
            if (value.equals(candidate)) {
                return true;
            }
        }
        return false;
    }

    private static String signature(Method method) {
        StringBuilder builder = new StringBuilder(method.getName()).append('(');
        Class<?>[] parameters = method.getParameterTypes();
        for (int i = 0; i < parameters.length; i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(parameters[i].getSimpleName());
        }
        return builder.append(')').toString();
    }

    private static String simpleClassName(String className) {
        int index = className.lastIndexOf('.');
        return index >= 0 ? className.substring(index + 1) : className;
    }

    private static final class HdrSurfaceState {
        final boolean active;
        final WeakReference<SurfaceControl> surface;

        HdrSurfaceState(boolean active, SurfaceControl surface) {
            this.active = active;
            this.surface = new WeakReference<>(surface);
        }
    }

    private static final class PendingRefresh {
        final WeakReference<Object> target;
        Context context;
        String source;
        boolean animate;
        boolean force;
        Runnable runnable;

        PendingRefresh(Object target, Context context, String source,
                boolean animate, boolean force) {
            this.target = new WeakReference<>(target);
            this.context = context;
            this.source = source;
            this.animate = animate;
            this.force = force;
        }
    }
}
