package dev.codex.pixelaod;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runtime hook controller that synchronizes {@code NotificationStackScrollLayout} alpha,
 * {@code maxDisplayedNotifications}, and cover visibility when Shade / Control Center is pulled
 * down from {@code PRIMARY_BOUNCER} (or collapsed back), eliminating the half-beat delay where an
 * empty frosted blur mask is exposed before notification cards appear.
 *
 * <p>Strictly no-ops whenever the device is non-interactive, dozing, or inside any
 * {@link LockscreenStackAodTransitionController} sleep/wake transition.</p>
 */
final class LockscreenBouncerShadeNotificationController {
    private static final String QS_CONTROLLER_CLASS =
            "com.android.systemui.shade.QuickSettingsControllerImpl";
    private static final String NSSLC_CLASS =
            "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayoutController";
    private static final String NSSLC_EXT_CLASS =
            "com.oplus.systemui.statusbar.notification.stack.NotificationStackScrollLayoutControllerExtImpl";
    private static final String NSSL_CLASS =
            "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout";
    private static final String[] QS_FRAGMENT_CLASSES = {
            "com.android.systemui.qs.composefragment.QSFragmentCompose",
            "com.android.systemui.qs.QSImpl",
            "com.android.systemui.qs.QSFragment"
    };
    private static final long BOUNCER_EXIT_GRACE_MS = 450L;

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);
    private static final ThreadLocal<Float> SAVED_ORIG_MAX_KG_ALPHA = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_ALPHA_REFRESH = new ThreadLocal<>();

    private static volatile WeakReference<Object> qsControllerRef = new WeakReference<>(null);
    private static volatile WeakReference<Object> nsslControllerRef = new WeakReference<>(null);
    private static volatile WeakReference<Object> nsslControllerExtRef = new WeakReference<>(null);
    private static volatile WeakReference<View> nsslViewRef = new WeakReference<>(null);

    private static volatile int latestBarState = 1;
    private static volatile boolean latestDozing;
    private static volatile float latestShadeExpansionFraction;
    private static volatile float latestQsExpansionFraction;
    private static volatile float latestFragmentQsExpansionFraction = Float.NaN;
    private static volatile long latestFragmentQsUptimeMs;
    private static volatile int lastPositiveKeyguardMaxNotifications =
            LockscreenBouncerShadeNotificationPolicy.DEFAULT_FALLBACK_MAX_NOTIFICATIONS;

    private static volatile Method cachedUpdateAlphaMethod;
    private static volatile Field cachedMaxAlphaForKeyguardField;

    private LockscreenBouncerShadeNotificationController() {
    }

    static void install(ClassLoader classLoader) {
        if (classLoader == null || !INSTALLED.compareAndSet(false, true)) {
            return;
        }
        hookQuickSettingsController(classLoader);
        hookQsFragments(classLoader);
        hookNotificationStackController(classLoader);
        hookNotificationStackControllerExt(classLoader);
        hookNotificationStackView(classLoader);
    }

    static float currentShadeExpansionFraction() {
        return latestShadeExpansionFraction;
    }

    static float currentQsExpansionFraction() {
        long now = SystemClock.uptimeMillis();
        float fragQs = latestFragmentQsExpansionFraction;
        if (Float.isFinite(fragQs) && now - latestFragmentQsUptimeMs <= 600L) {
            return LockscreenBouncerShadeNotificationPolicy.clamp01(fragQs);
        }
        return LockscreenBouncerShadeNotificationPolicy.clamp01(latestQsExpansionFraction);
    }

    private static void hookQuickSettingsController(ClassLoader classLoader) {
        try {
            Class<?> qsCtrlClass = ModernHookBridge.findClass(QS_CONTROLLER_CLASS, classLoader);
            ModernHookBridge.hookAfter(qsCtrlClass, "updateExpansion", param -> {
                Object qsCtrl = param.thisObject;
                if (qsCtrl == null) {
                    return;
                }
                qsControllerRef = new WeakReference<>(qsCtrl);
                int barState = readIntField(qsCtrl, "mBarState", latestBarState);
                boolean dozing = readBooleanField(qsCtrl, "mDozing");
                float shadeFrac = readFloatField(qsCtrl, "mShadeExpandedFraction", 0f);
                float dragFrac = (barState == 1 && !dozing)
                        ? invokeFloatMethod(qsCtrl, "getLockscreenShadeDragProgress", 0f)
                        : 0f;
                float transitionFrac = readFloatField(
                        qsCtrl, "mTransitioningToFullShadeProgress", 0f);
                float effectiveShade = LockscreenBouncerShadeNotificationPolicy
                        .resolveEffectiveShadePullFraction(
                                barState, dozing, shadeFrac, dragFrac, transitionFrac);
                float computedQs = LockscreenBouncerShadeNotificationPolicy.clamp01(
                        invokeFloatMethod(qsCtrl, "computeExpansionFraction", 0f));

                latestBarState = barState;
                latestDozing = dozing;
                latestShadeExpansionFraction = effectiveShade;
                latestQsExpansionFraction = computedQs;

                Object nsslCtrl = readFieldOrNull(
                        qsCtrl, "mNotificationStackScrollLayoutController");
                if (nsslCtrl != null) {
                    nsslControllerRef = new WeakReference<>(nsslCtrl);
                }

                syncBouncerShadeNotificationsIfEligible("QuickSettingsControllerImpl#updateExpansion");
                PixelUdfpsController.onShadeOrQsExpansionUpdated(
                        barState, effectiveShade, currentQsExpansionFraction(), dozing);
            });
            PixelAodLog.i("installed LockscreenBouncerShadeNotificationController on "
                    + QS_CONTROLLER_CLASS);
        } catch (Throwable t) {
            PixelAodLog.log("LockscreenBouncerShadeNotificationController QS hook skipped", t);
        }
    }

    private static void hookQsFragments(ClassLoader classLoader) {
        for (String fqcn : QS_FRAGMENT_CLASSES) {
            try {
                Class<?> fragClass = ModernHookBridge.findClass(fqcn, classLoader);
                ModernHookBridge.hookAfter(fragClass, "setQsExpansion", param -> {
                    if (param.args == null || param.args.length < 2) {
                        return;
                    }
                    if (param.args[0] instanceof Number) {
                        latestFragmentQsExpansionFraction =
                                LockscreenBouncerShadeNotificationPolicy.clamp01(
                                        ((Number) param.args[0]).floatValue());
                        latestFragmentQsUptimeMs = SystemClock.uptimeMillis();
                    }
                    if (param.args[1] instanceof Number) {
                        float panelFrac = ((Number) param.args[1]).floatValue();
                        if (Float.isFinite(panelFrac) && latestBarState == 1
                                && panelFrac > latestShadeExpansionFraction
                                && isBouncerContextActive()) {
                            // Do not overwrite mShadeExpandedFraction during non-shade lockscreen,
                            // only refresh alpha if shade expansion is already underway.
                            syncBouncerShadeNotificationsIfEligible(fqcn + "#setQsExpansion");
                        } else if (latestShadeExpansionFraction > 0.02f) {
                            syncBouncerShadeNotificationsIfEligible(fqcn + "#setQsExpansion");
                        }
                    }
                    PixelUdfpsController.onShadeOrQsExpansionUpdated(
                            latestBarState,
                            latestShadeExpansionFraction,
                            currentQsExpansionFraction(),
                            latestDozing);
                }, float.class, float.class, float.class, float.class);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void hookNotificationStackController(ClassLoader classLoader) {
        try {
            Class<?> nsslcClass = ModernHookBridge.findClass(NSSLC_CLASS, classLoader);
            cachedMaxAlphaForKeyguardField = findField(nsslcClass, "mMaxAlphaForKeyguard");
            Method updateAlpha = findZeroArgMethod(nsslcClass, "updateAlpha$2");
            if (updateAlpha == null) {
                updateAlpha = findZeroArgMethod(nsslcClass, "updateAlpha");
            }
            cachedUpdateAlphaMethod = updateAlpha;

            if (updateAlpha != null) {
                final Method targetUpdateAlpha = updateAlpha;
                ModernHookBridge.hookBefore(targetUpdateAlpha, param -> {
                    Object ctrl = param.thisObject;
                    if (ctrl == null) {
                        return;
                    }
                    nsslControllerRef = new WeakReference<>(ctrl);
                    captureStackFromController(ctrl);
                    Field maxKgField = cachedMaxAlphaForKeyguardField;
                    if (maxKgField == null || !isEligibleNow(ctrl)) {
                        return;
                    }
                    float alphaFloor = LockscreenBouncerShadeNotificationPolicy.computeAlphaFloor(
                            latestShadeExpansionFraction, currentQsExpansionFraction());
                    if (alphaFloor <= 0.001f) {
                        return;
                    }
                    try {
                        float orig = maxKgField.getFloat(ctrl);
                        if (alphaFloor > orig + 0.001f) {
                            SAVED_ORIG_MAX_KG_ALPHA.set(orig);
                            maxKgField.setFloat(ctrl, alphaFloor);
                        }
                    } catch (Throwable ignored) {
                    }
                });
                ModernHookBridge.hookAfter(targetUpdateAlpha, param -> {
                    Object ctrl = param.thisObject;
                    Float saved = SAVED_ORIG_MAX_KG_ALPHA.get();
                    if (saved != null) {
                        SAVED_ORIG_MAX_KG_ALPHA.remove();
                        Field maxKgField = cachedMaxAlphaForKeyguardField;
                        if (ctrl != null && maxKgField != null) {
                            try {
                                maxKgField.setFloat(ctrl, saved);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    if (ctrl != null && isEligibleNow(ctrl)) {
                        float alphaFloor = LockscreenBouncerShadeNotificationPolicy.computeAlphaFloor(
                                latestShadeExpansionFraction, currentQsExpansionFraction());
                        if (alphaFloor > 0.01f) {
                            ensureStackVisibleAndPopulated(ctrl);
                        }
                    }
                });
            }

            for (Method method : nsslcClass.getDeclaredMethods()) {
                if (Modifier.isAbstract(method.getModifiers())) {
                    continue;
                }
                if ("setMaxDisplayedNotifications".equals(method.getName())
                        && method.getParameterCount() == 1
                        && method.getParameterTypes()[0] == int.class) {
                    method.setAccessible(true);
                    ModernHookBridge.hookBefore(method, param -> {
                        if (param.thisObject != null) {
                            nsslControllerRef = new WeakReference<>(param.thisObject);
                        }
                        if (param.args == null || param.args.length == 0
                                || !(param.args[0] instanceof Integer)) {
                            return;
                        }
                        int requested = (Integer) param.args[0];
                        if (requested > 0) {
                            lastPositiveKeyguardMaxNotifications = requested;
                            return;
                        }
                        if (LockscreenBouncerShadeNotificationPolicy
                                .shouldOverrideZeroMaxNotifications(
                                        isEligibleNow(param.thisObject), requested)) {
                            param.args[0] = LockscreenBouncerShadeNotificationPolicy
                                    .resolveRestoredMaxNotifications(
                                            lastPositiveKeyguardMaxNotifications);
                        }
                    });
                } else if ("setQsExpansionFraction".equals(method.getName())
                        && method.getParameterCount() == 1
                        && method.getParameterTypes()[0] == float.class) {
                    method.setAccessible(true);
                    ModernHookBridge.hookAfter(method, param -> {
                        if (param.thisObject != null) {
                            nsslControllerRef = new WeakReference<>(param.thisObject);
                        }
                        if (param.args != null && param.args.length > 0
                                && param.args[0] instanceof Number) {
                            float frac = LockscreenBouncerShadeNotificationPolicy.clamp01(
                                    ((Number) param.args[0]).floatValue());
                            if (!Float.isFinite(latestFragmentQsExpansionFraction)
                                    || SystemClock.uptimeMillis() - latestFragmentQsUptimeMs > 600L) {
                                latestQsExpansionFraction = frac;
                            }
                        }
                        syncBouncerShadeNotificationsIfEligible("NSSLC#setQsExpansionFraction");
                    });
                }
            }
        } catch (Throwable t) {
            PixelAodLog.log("LockscreenBouncerShadeNotificationController NSSLC hook skipped", t);
        }
    }

    private static void hookNotificationStackControllerExt(ClassLoader classLoader) {
        try {
            Class<?> extClass = ModernHookBridge.findClass(NSSLC_EXT_CLASS, classLoader);
            for (ConstructorOrMethodAttach hook : ConstructorOrMethodAttach.findAttachMethods(extClass)) {
                hook.install();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void hookNotificationStackView(ClassLoader classLoader) {
        try {
            Class<?> nsslClass = ModernHookBridge.findClass(NSSL_CLASS, classLoader);
            for (Method method : nsslClass.getDeclaredMethods()) {
                if (!"setMaxDisplayedNotifications".equals(method.getName())
                        || method.getParameterCount() != 1
                        || method.getParameterTypes()[0] != int.class
                        || Modifier.isAbstract(method.getModifiers())) {
                    continue;
                }
                method.setAccessible(true);
                ModernHookBridge.hookBefore(method, param -> {
                    if (param.thisObject instanceof View) {
                        nsslViewRef = new WeakReference<>((View) param.thisObject);
                    }
                    if (param.args == null || param.args.length == 0
                            || !(param.args[0] instanceof Integer)) {
                        return;
                    }
                    int requested = (Integer) param.args[0];
                    if (requested > 0) {
                        lastPositiveKeyguardMaxNotifications = requested;
                        return;
                    }
                    if (LockscreenBouncerShadeNotificationPolicy
                            .shouldOverrideZeroMaxNotifications(
                                    isEligibleNow(nsslControllerRef.get()), requested)) {
                        param.args[0] = LockscreenBouncerShadeNotificationPolicy
                                .resolveRestoredMaxNotifications(
                                        lastPositiveKeyguardMaxNotifications);
                    }
                });
            }
        } catch (Throwable t) {
            PixelAodLog.log("LockscreenBouncerShadeNotificationController NSSL hook skipped", t);
        }
    }

    private static void syncBouncerShadeNotificationsIfEligible(String source) {
        if (Boolean.TRUE.equals(IN_ALPHA_REFRESH.get())) {
            return;
        }
        Object ctrl = nsslControllerRef.get();
        if (ctrl == null || !isEligibleNow(ctrl)) {
            return;
        }
        Runnable task = () -> {
            if (Boolean.TRUE.equals(IN_ALPHA_REFRESH.get())) {
                return;
            }
            Object liveCtrl = nsslControllerRef.get();
            if (liveCtrl == null || !isEligibleNow(liveCtrl)) {
                return;
            }
            IN_ALPHA_REFRESH.set(Boolean.TRUE);
            try {
                ensureStackMaxNotificationsRestored(liveCtrl);
                Method updateAlpha = cachedUpdateAlphaMethod;
                if (updateAlpha != null) {
                    updateAlpha.invoke(liveCtrl);
                }
            } catch (Throwable t) {
                PixelAodLog.log("LockscreenBouncerShadeNotificationController refresh failed source="
                        + source, t);
            } finally {
                IN_ALPHA_REFRESH.remove();
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            View stack = captureStackFromController(ctrl);
            if (stack != null) {
                stack.post(task);
            }
        }
    }

    private static void ensureStackMaxNotificationsRestored(Object ctrl) {
        View stack = captureStackFromController(ctrl);
        if (stack == null) {
            return;
        }
        int currentMax = readIntField(stack, "mMaxDisplayedNotifications", -1);
        if (currentMax != 0) {
            return;
        }
        int restored = LockscreenBouncerShadeNotificationPolicy.resolveRestoredMaxNotifications(
                lastPositiveKeyguardMaxNotifications);
        try {
            Method setter = findMethod(stack.getClass(), "setMaxDisplayedNotifications", int.class);
            if (setter != null) {
                setter.invoke(stack, restored);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void ensureStackVisibleAndPopulated(Object ctrl) {
        ensureStackMaxNotificationsRestored(ctrl);
        View stack = captureStackFromController(ctrl);
        if (stack == null) {
            return;
        }
        if (LockscreenStackAodTransitionController.shouldBlockExternalVisible(false)) {
            return;
        }
        if (stack.getVisibility() == View.INVISIBLE) {
            Object ext = nsslControllerExtRef.get();
            if (ext == null) {
                ext = readFieldOrNull(ctrl, "mExt");
            }
            if (ext != null) {
                writeBooleanField(ext, "hiddenByKeyguardQsCover", false);
            }
            stack.setVisibility(View.VISIBLE);
        }
    }

    private static boolean isEligibleNow(Object ctrl) {
        if (LockscreenStackAodTransitionController.currentMode()
                != LockscreenStackAodTransitionPolicy.Mode.IDLE) {
            return false;
        }
        View stack = captureStackFromController(ctrl);
        Context context = stack != null ? stack.getContext() : null;
        if (context != null && !PrimaryDisplayPolicy.isPrimary(stack)) {
            return false;
        }
        boolean moduleEnabled = context == null
                || PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_MODULE_ENABLED, true);
        boolean interactive = context == null || PixelAodRuntimeState.isDeviceInteractive(context);
        int barState = ctrl != null
                ? readIntField(ctrl, "mBarState", latestBarState)
                : latestBarState;
        return LockscreenBouncerShadeNotificationPolicy.isEligibleInteractiveBouncerShade(
                moduleEnabled,
                interactive,
                latestDozing,
                true,
                isBouncerContextActive(),
                barState,
                latestShadeExpansionFraction);
    }

    private static boolean isBouncerContextActive() {
        if (LockscreenStackPositionController.isPanelBouncerShowing()) {
            return true;
        }
        View stack = nsslViewRef.get();
        if (stack != null) {
            Object panelCtrl = readFieldOrNull(stack, "mNotificationPanelController");
            if (readBooleanField(panelCtrl, "mBouncerShowing")) {
                return true;
            }
        }
        return NativeKeyguardSceneEligibility.isBouncerActiveOrRecentlyExiting(
                PixelAodRuntimeState.nativeKeyguardSceneSnapshot(),
                SystemClock.uptimeMillis(),
                BOUNCER_EXIT_GRACE_MS);
    }

    private static View captureStackFromController(Object ctrl) {
        if (ctrl != null) {
            Object viewObj = readFieldOrNull(ctrl, "mView");
            if (viewObj instanceof View) {
                View view = (View) viewObj;
                nsslViewRef = new WeakReference<>(view);
                return view;
            }
        }
        return nsslViewRef.get();
    }

    private static final class ConstructorOrMethodAttach {
        private final Method method;

        private ConstructorOrMethodAttach(Method method) {
            this.method = method;
        }

        static ConstructorOrMethodAttach[] findAttachMethods(Class<?> extClass) {
            java.util.List<ConstructorOrMethodAttach> list = new java.util.ArrayList<>();
            for (Method m : extClass.getDeclaredMethods()) {
                if ("attach".equals(m.getName()) && !Modifier.isAbstract(m.getModifiers())) {
                    m.setAccessible(true);
                    list.add(new ConstructorOrMethodAttach(m));
                }
            }
            return list.toArray(new ConstructorOrMethodAttach[0]);
        }

        void install() {
            ModernHookBridge.hookAfter(method, param -> {
                if (param.thisObject != null) {
                    nsslControllerExtRef = new WeakReference<>(param.thisObject);
                }
            });
        }
    }

    private static Field findField(Class<?> type, String name) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private static Method findZeroArgMethod(Class<?> type, String name) {
        return findMethod(type, name);
    }

    private static Method findMethod(Class<?> type, String name, Class<?>... parameterTypes) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                Method method = current.getDeclaredMethod(name, parameterTypes);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private static Object readFieldOrNull(Object owner, String name) {
        if (owner == null) {
            return null;
        }
        Field field = findField(owner.getClass(), name);
        if (field == null) {
            return null;
        }
        try {
            return field.get(owner);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean readBooleanField(Object owner, String name) {
        Object value = readFieldOrNull(owner, name);
        return value instanceof Boolean && (Boolean) value;
    }

    private static int readIntField(Object owner, String name, int fallback) {
        Object value = readFieldOrNull(owner, name);
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    private static float readFloatField(Object owner, String name, float fallback) {
        Object value = readFieldOrNull(owner, name);
        return value instanceof Number ? ((Number) value).floatValue() : fallback;
    }

    private static float invokeFloatMethod(Object owner, String name, float fallback) {
        if (owner == null) {
            return fallback;
        }
        Method method = findMethod(owner.getClass(), name);
        if (method == null) {
            return fallback;
        }
        try {
            Object value = method.invoke(owner);
            return value instanceof Number ? ((Number) value).floatValue() : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static void writeBooleanField(Object owner, String name, boolean value) {
        if (owner == null) {
            return;
        }
        Field field = findField(owner.getClass(), name);
        if (field == null) {
            return;
        }
        try {
            field.setBoolean(owner, value);
        } catch (Throwable ignored) {
        }
    }
}
