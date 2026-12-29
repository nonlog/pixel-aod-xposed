package dev.codex.pixelaod;

import android.content.ContentResolver;
import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Display;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;

/**
 * Bridges ColorOS's native Panoramic AOD hardware channel so Workshop AOD sessions can
 * transition directly ON -> DOZE -> DOZE_SUSPEND (true low-power deep sleep) without a
 * hardware LP1 black flash on devices that declare Panoramic AOD panel support.
 */
final class PanoramicAodHardwareBridge {
    static final String SETTING_PANORAMIC_AOD_SUPPORT = "oplus_keyguard_panoramic_aod_support";
    static final String SETTING_PANORAMIC_AOD_ENABLE = "panoramic_aod_enable";
    static final String SETTING_DOZE_WITHOUT_DIM_POLICY = "Setting_doze_without_dim_policy";
    static final int PANEL_FEATURE_LONGRUI_AOD_PANORAMIC = 4;
    static final String PROCESS_TYPE_PANORAMIC_AOD_REASON = "PROCESS_TYPE_PANORAMIC_AOD";

    private static final String CLASS_AOD_DISPLAY_UTIL =
            "com.oplus.systemui.aod.display.AODDisplayUtil";
    private static final String CLASS_SMOOTH_TRANSITION_CONTROLLER =
            "com.oplus.systemui.aod.display.SmoothTransitionController";
    private static final String CLASS_SMOOTH_TRANSITION_UI_STATE =
            "com.oplus.systemui.aod.display.SmoothTransitionController$SmoothTransitionUiState";
    private static final String CLASS_OPLUS_OS_AOD_MANAGER =
            "com.oplus.systemui.aod.utils.OplusOSAodManager";
    private static final String CLASS_OPLUS_ADFR_REFRESH_RATE_CONTROLLER =
            "com.oplus.keyguard.utils.OplusAdfrRefreshRateController";
    private static final String CLASS_WORKSHOP_AOD_LIGHT_CONTROLLER =
            "com.oplus.systemui.aod.sensor.backlight.OplusWorkShopAODLightController";
    private static final String CLASS_AOD_SENSOR_MANAGER =
            "com.oplus.systemui.aod.sensor.AodSensorManager";
    private static final String CLASS_OPLUS_DISPLAY_MANAGER =
            "android.hardware.display.OplusDisplayManager";

    private static final ThreadLocal<Boolean> IN_SET_DOZE_BRIGHTNESS_FROM_ENV =
            new ThreadLocal<>();

    private static volatile ClassLoader cachedClassLoader;
    private static volatile WeakReference<Object> lastSmoothTransitionController =
            new WeakReference<>(null);
    private static volatile WeakReference<Context> lastBridgeContext = new WeakReference<>(null);
    private static volatile boolean hooksInstalled;
    private static volatile boolean hardwareChannelArmed;
    private static volatile boolean sessionActive;
    private static volatile boolean refreshRateUpdatedInSession;
    private static volatile boolean replayingStockPanelSync;
    private static final Object LIGHT_SENSOR_LOCK = new Object();
    private static volatile float lastAmbientLux = Float.NaN;
    private static volatile long lastAmbientLuxUptimeMs;
    private static volatile long lastInitialDozeBrightnessUptimeMs;
    private static volatile long lastLightSensorApplyUptimeMs;
    private static volatile int lastAppliedAdaptiveLevel = -1;
    private static volatile boolean lightSensorRegistered;
    private static volatile boolean lightSensorNormalRate;
    private static volatile float[] cachedPanoramicNits;
    private static final long AMBIENT_LUX_FRESH_WINDOW_MILLIS = 15_000L;
    private static final long ENTRY_LIGHT_UPDATE_SETTLE_MILLIS = 1_500L;
    private static final long LIGHT_SENSOR_UPDATE_MIN_INTERVAL_MILLIS = 1_000L;
    private static final int ENTRY_LIGHT_UPDATE_MIN_DELTA = 12;

    private static final SensorEventListener AMBIENT_LIGHT_LISTENER = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length == 0) {
                return;
            }
            float lux = event.values[0];
            if (Float.isNaN(lux) || Float.isInfinite(lux) || lux < 0.0f) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            lastAmbientLux = lux;
            lastAmbientLuxUptimeMs = now;
            if (sessionActive && hardwareChannelArmed) {
                Context ctx = lastBridgeContext.get();
                if (ctx != null && !PixelAodClockView.isDeviceInteractive(ctx)) {
                    if (!lightSensorNormalRate) {
                        downgradeAmbientLightSamplingToNormal(ctx);
                    }
                    long lastApply = lastLightSensorApplyUptimeMs;
                    if (lastApply > 0L
                            && now >= lastApply
                            && (now - lastApply) < LIGHT_SENSOR_UPDATE_MIN_INTERVAL_MILLIS) {
                        return;
                    }
                    lastLightSensorApplyUptimeMs = now;
                    applyAdaptiveAmbientBrightnessIfChanged(ctx, lux, "light-sensor");
                }
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }
    };

    private PanoramicAodHardwareBridge() {
    }

    static boolean isHardwareSupported(Context context) {
        if (context == null) {
            return false;
        }
        try {
            return Settings.Secure.getInt(
                    context.getContentResolver(), SETTING_PANORAMIC_AOD_SUPPORT, 0) == 1;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isHardwareChannelArmed() {
        return hardwareChannelArmed;
    }

    static boolean isSessionActive() {
        return sessionActive;
    }

    static void installHooks(ClassLoader classLoader) {
        if (classLoader == null) {
            return;
        }
        cachedClassLoader = classLoader;
        if (hooksInstalled) {
            return;
        }
        boolean displayStateHooked = false;
        boolean backlightHooked = false;
        boolean enterCtrlHooked = false;
        boolean leaveCtrlHooked = false;
        try {
            Class<?> smtClass = ModernHookBridge.findClass(
                    CLASS_SMOOTH_TRANSITION_CONTROLLER, classLoader);
            try {
                ModernHookBridge.hookAfter(smtClass, "setDisplayStateByCurrentAodStyleType",
                        param -> {
                            if (param.thisObject != null) {
                                lastSmoothTransitionController =
                                        new WeakReference<>(param.thisObject);
                            }
                            if (replayingStockPanelSync) {
                                return;
                            }
                            Context ctx = resolveContext(param.thisObject, null);
                            if (ctx != null) {
                                ensureArmedIfEligible(ctx, param.thisObject,
                                        "after-setDisplayStateByCurrentAodStyleType");
                            }
                        });
                displayStateHooked = true;
            } catch (Throwable t) {
                PixelAodLog.log("failed to hook SmoothTransitionController"
                        + "#setDisplayStateByCurrentAodStyleType", t);
            }
            try {
                ModernHookBridge.hookAfter(smtClass, "setBackLightFullScreenAOD", param -> {
                    if (param.thisObject != null) {
                        lastSmoothTransitionController = new WeakReference<>(param.thisObject);
                    }
                    if (replayingStockPanelSync) {
                        return;
                    }
                    Context ctx = resolveContext(param.thisObject, null);
                    if (ctx != null && shouldArmForContext(ctx)) {
                        writeSecureInt(ctx, SETTING_PANORAMIC_AOD_ENABLE, 1);
                    }
                });
                backlightHooked = true;
            } catch (Throwable t) {
                PixelAodLog.log("failed to hook SmoothTransitionController"
                        + "#setBackLightFullScreenAOD", t);
            }
            try {
                ModernHookBridge.hookBefore(smtClass, "enterTransitionScreenStateControl",
                        param -> {
                            if (param.thisObject != null) {
                                lastSmoothTransitionController =
                                        new WeakReference<>(param.thisObject);
                            }
                            Context ctx = resolveContext(param.thisObject, null);
                            if (hardwareChannelArmed && ctx != null && shouldArmForContext(ctx)) {
                                param.setResult(null);
                                PixelAodLog.i("skipped Workshop enterTransitionScreenStateControl"
                                        + " to preserve Panoramic panel feature 217=[4]");
                            }
                        });
                enterCtrlHooked = true;
            } catch (Throwable t) {
                PixelAodLog.log("failed to hook SmoothTransitionController"
                        + "#enterTransitionScreenStateControl", t);
            }
            try {
                ModernHookBridge.hookBefore(smtClass, "leaveTransitionScreenStateControl",
                        param -> {
                            if (param.thisObject != null) {
                                lastSmoothTransitionController =
                                        new WeakReference<>(param.thisObject);
                            }
                            Context ctx = resolveContext(param.thisObject, null);
                            if (hardwareChannelArmed && ctx != null && shouldArmForContext(ctx)) {
                                param.setResult(null);
                            }
                        });
                leaveCtrlHooked = true;
            } catch (Throwable t) {
                PixelAodLog.log("failed to hook SmoothTransitionController"
                        + "#leaveTransitionScreenStateControl", t);
            }
        } catch (Throwable t) {
            PixelAodLog.log("SmoothTransitionController not found for Panoramic hardware bridge", t);
        }
        boolean lightClampHooked = installWorkshopLightClampHooks(classLoader);
        hooksInstalled = displayStateHooked || backlightHooked || enterCtrlHooked;
        PixelAodLog.i("installed Panoramic AOD hardware bridge hooks"
                + " displayStateHooked=" + displayStateHooked
                + " backlightHooked=" + backlightHooked
                + " enterCtrlHooked=" + enterCtrlHooked
                + " leaveCtrlHooked=" + leaveCtrlHooked
                + " lightClampHooked=" + lightClampHooked);
    }

    private static boolean installWorkshopLightClampHooks(ClassLoader classLoader) {
        try {
            Class<?> lightClass = ModernHookBridge.findClass(
                    CLASS_WORKSHOP_AOD_LIGHT_CONTROLLER, classLoader);
            ModernHookBridge.hookBefore(lightClass, "setDozeBrightnessFromEnv", param -> {
                IN_SET_DOZE_BRIGHTNESS_FROM_ENV.set(Boolean.TRUE);
            });
            ModernHookBridge.hookAfter(lightClass, "setDozeBrightnessFromEnv", param -> {
                IN_SET_DOZE_BRIGHTNESS_FROM_ENV.remove();
            });
            ModernHookBridge.hookBefore(lightClass, "setAodBrightness", param -> {
                if (!hardwareChannelArmed
                        || param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof Integer)) {
                    return;
                }
                Context ctx = resolveContext(param.thisObject, null);
                if (ctx == null || !shouldArmForContext(ctx)) {
                    return;
                }
                int requested = (Integer) param.args[0];
                if (requested <= 0) {
                    return;
                }
                int levelOfDark = readStaticIntField(classLoader,
                        CLASS_WORKSHOP_AOD_LIGHT_CONTROLLER, "levelOfDark",
                        WorkshopDirectDozePolicy.DEFAULT_WORKSHOP_DARK_LEVEL);
                int levelOfLight = readStaticIntField(classLoader,
                        CLASS_WORKSHOP_AOD_LIGHT_CONTROLLER, "levelOfLight",
                        WorkshopDirectDozePolicy.DEFAULT_WORKSHOP_LIGHT_LEVEL);
                boolean isDarkEnv = false;
                if (param.thisObject != null) {
                    try {
                        Field darkField = findFieldInHierarchy(
                                param.thisObject.getClass(), "isDarkEnv");
                        if (darkField != null) {
                            isDarkEnv = darkField.getBoolean(param.thisObject);
                        }
                    } catch (Throwable ignored) {
                    }
                }
                int currentScreen = readCurrentScreenBrightness(ctx);
                float maxScreen = readNormalMaxScreenBrightness(classLoader, currentScreen);
                float freshLux = readFreshAmbientLux();
                int luxBacklight = resolveBacklightLevelForLux(classLoader, ctx, freshLux);
                int target = WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                        levelOfDark, Math.max(levelOfLight, requested), isDarkEnv,
                        freshLux, luxBacklight, currentScreen, maxScreen);
                if (target != requested) {
                    param.args[0] = target;
                    lastAppliedAdaptiveLevel = target;
                    PixelAodLog.i("adapted Workshop DOZE brightness for Panoramic AOD"
                            + " requested=" + requested
                            + " adapted=" + target
                            + " lux=" + freshLux
                            + " luxBacklight=" + luxBacklight
                            + " fromEnv=" + Boolean.TRUE.equals(IN_SET_DOZE_BRIGHTNESS_FROM_ENV.get())
                            + " currentScreen=" + currentScreen
                            + " maxScreen=" + maxScreen);
                } else {
                    lastAppliedAdaptiveLevel = requested;
                }
            }, int.class);
            return true;
        } catch (Throwable t) {
            PixelAodLog.log("failed to hook OplusWorkShopAODLightController initial clamp", t);
            return false;
        }
    }

    static boolean preApplyInitialDozeBrightnessFromContext(Context context, String reason) {
        if (context == null || !hardwareChannelArmed || !shouldArmForContext(context)) {
            return false;
        }
        Object util = resolveAodDisplayUtil(context, null);
        return preApplyInitialDozeBrightness(context, util, reason);
    }

    static boolean preApplyCurrentScreenBrightnessForDesktopDimming(Context context,
            Object aodDisplayUtil, Object fallbackDreamService, String reason) {
        if (context == null || !hardwareChannelArmed || !shouldArmForContext(context)) {
            return false;
        }
        Object util = resolveAodDisplayUtil(context, aodDisplayUtil);
        if (util == null && fallbackDreamService == null) {
            return false;
        }
        ClassLoader loader = cachedClassLoader;
        if (loader == null && util != null) {
            loader = util.getClass().getClassLoader();
        }
        if (loader == null && fallbackDreamService != null) {
            loader = fallbackDreamService.getClass().getClassLoader();
        }
        startAmbientLightSampling(context);
        int currentScreen = readCurrentScreenBrightness(context);
        float maxScreen = readNormalMaxScreenBrightness(loader, currentScreen);
        float holdFloat = WorkshopDirectDozePolicy.resolveDesktopDimmingHoldBrightnessFloat(
                currentScreen, maxScreen);
        if (Float.isNaN(holdFloat)) {
            return false;
        }
        boolean applied = applyDozeScreenBrightnessFloat(util, fallbackDreamService, holdFloat);
        if (applied) {
            PixelAodLog.i("held current screen brightness for 2001 desktop dimming"
                    + " reason=" + reason
                    + " holdFloat=" + holdFloat
                    + " currentScreen=" + currentScreen
                    + " maxScreen=" + maxScreen);
        }
        return applied;
    }

    static boolean preApplyInitialDozeBrightness(Context context, Object aodDisplayUtil,
            String reason) {
        if (context == null || aodDisplayUtil == null || !hardwareChannelArmed
                || !shouldArmForContext(context)) {
            return false;
        }
        ClassLoader loader = cachedClassLoader;
        if (loader == null) {
            loader = aodDisplayUtil.getClass().getClassLoader();
        }
        startAmbientLightSampling(context);
        int levelOfDark = readStaticIntField(loader, CLASS_WORKSHOP_AOD_LIGHT_CONTROLLER,
                "levelOfDark", WorkshopDirectDozePolicy.DEFAULT_WORKSHOP_DARK_LEVEL);
        int levelOfLight = readStaticIntField(loader, CLASS_WORKSHOP_AOD_LIGHT_CONTROLLER,
                "levelOfLight", WorkshopDirectDozePolicy.DEFAULT_WORKSHOP_LIGHT_LEVEL);
        boolean isDarkEnv = readCurrentLightControllerDarkEnv(loader, context);
        int currentScreen = readCurrentScreenBrightness(context);
        float maxScreen = readNormalMaxScreenBrightness(loader, currentScreen);
        float freshLux = readFreshAmbientLux();
        int luxBacklight = resolveBacklightLevelForLux(loader, context, freshLux);
        int targetLevel = WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                levelOfDark, levelOfLight, isDarkEnv, freshLux, luxBacklight,
                currentScreen, maxScreen);
        float targetNit = !Float.isNaN(freshLux)
                ? WorkshopDirectDozePolicy.resolvePanoramicTargetNitForLux(
                        freshLux, readPanoramicNits(context))
                : (targetLevel <= levelOfDark ? 10.0f : 50.0f);
        float targetFloat = targetLevel / 255.0f;
        try {
            boolean applied = applyDozeScreenBrightnessFloat(aodDisplayUtil, targetFloat);
            if (!applied) {
                Method setDozeBrightness = findMethodInHierarchy(
                        aodDisplayUtil.getClass(), "setDozeScreenBrightness",
                        float.class, int.class);
                if (setDozeBrightness == null) {
                    return false;
                }
                setDozeBrightness.invoke(aodDisplayUtil, targetNit, targetLevel);
            }
            lastAppliedAdaptiveLevel = targetLevel;
            lastInitialDozeBrightnessUptimeMs = SystemClock.uptimeMillis();
            PixelAodLog.i("pre-applied Panoramic initial DOZE brightness"
                    + " reason=" + reason
                    + " targetLevel=" + targetLevel
                    + " targetFloat=" + targetFloat
                    + " targetNit=" + targetNit
                    + " lux=" + freshLux
                    + " luxBacklight=" + luxBacklight
                    + " directFloat=" + applied
                    + " dark=" + levelOfDark
                    + " light=" + levelOfLight
                    + " isDarkEnv=" + isDarkEnv
                    + " currentScreen=" + currentScreen
                    + " maxScreen=" + maxScreen);
            return true;
        } catch (Throwable t) {
            PixelAodLog.log("failed to pre-apply Panoramic initial DOZE brightness", t);
            return false;
        }
    }

    static boolean ensureArmedIfEligible(Context context, Object smtInstance, String reason) {
        if (context == null) {
            return hardwareChannelArmed;
        }
        if (!shouldArmForContext(context)) {
            if (hardwareChannelArmed) {
                restoreStockPanelChannel(context, smtInstance, reason);
            }
            return false;
        }
        return armPanoramicPanelChannel(context, smtInstance, reason);
    }

    static void onEnterAodSession(Context context, Object aodDisplayUtil, String reason) {
        if (context == null) {
            return;
        }
        if (!ensureArmedIfEligible(context, null, "enter-" + reason)) {
            return;
        }
        Object resolvedDisplayUtil = resolveAodDisplayUtil(context, aodDisplayUtil);
        if (sessionActive) {
            if (!refreshRateUpdatedInSession && resolvedDisplayUtil != null) {
                boolean lateRrOk = updateRefreshRateForPanoramicDoze(resolvedDisplayUtil);
                refreshRateUpdatedInSession = lateRrOk;
                PixelAodLog.i("updated Panoramic AOD refresh rate on late session entry"
                        + " reason=" + reason
                        + " rrOk=" + lateRrOk);
            }
            return;
        }
        sessionActive = true;
        lastBridgeContext = new WeakReference<>(context);
        startAmbientLightSampling(context);
        boolean adfrOk = notifyAdfrPanoramicMode(true);
        boolean pwmOk = setPwmPulseState(context, "PANORAMIC_AOD", "PixelAodPanoramicEnter");
        boolean rrOk = updateRefreshRateForPanoramicDoze(resolvedDisplayUtil);
        refreshRateUpdatedInSession = rrOk;
        PixelAodLog.i("entered Panoramic AOD hardware session"
                + " reason=" + reason
                + " armed=" + hardwareChannelArmed
                + " adfrOk=" + adfrOk
                + " pwmOk=" + pwmOk
                + " rrOk=" + rrOk);
    }

    static void onExitAodSession(Context context, String reason) {
        stopAmbientLightSampling(context);
        lastAppliedAdaptiveLevel = -1;
        lastAmbientLux = Float.NaN;
        lastAmbientLuxUptimeMs = 0L;
        lastInitialDozeBrightnessUptimeMs = 0L;
        lastLightSensorApplyUptimeMs = 0L;
        refreshRateUpdatedInSession = false;
        if (!sessionActive) {
            return;
        }
        sessionActive = false;
        boolean adfrOk = notifyAdfrPanoramicMode(false);
        boolean pwmOk = setPwmPulseState(context, "UNLOCK", "PixelAodPanoramicExit");
        PixelAodLog.i("exited Panoramic AOD hardware session"
                + " reason=" + reason
                + " adfrOk=" + adfrOk
                + " pwmOk=" + pwmOk);
    }

    private static boolean shouldArmForContext(Context context) {
        boolean moduleEnabled = PixelAodSettings.getBoolean(
                context, PixelAodSettings.KEY_MODULE_ENABLED, true);
        boolean customAodEnabled = PixelAodSettings.getBoolean(
                context, PixelAodSettings.KEY_CUSTOM_AOD, true);
        return WorkshopDirectDozePolicy.shouldUsePanoramicHardwareChannel(
                moduleEnabled, customAodEnabled, isHardwareSupported(context));
    }

    private static boolean armPanoramicPanelChannel(Context context, Object smtInstance,
            String reason) {
        Object smt = resolveSmoothTransitionController(context, smtInstance);
        boolean panelOk = setLongruiPanelFeature(smt, PANEL_FEATURE_LONGRUI_AOD_PANORAMIC);
        boolean sfOk = setSfPanoramicAod(true);
        boolean enableOk = writeSecureInt(context, SETTING_PANORAMIC_AOD_ENABLE, 1);
        boolean policyOk = writeSecureInt(context, SETTING_DOZE_WITHOUT_DIM_POLICY, 1);
        boolean armedNow = panelOk && sfOk && enableOk;
        boolean changed = armedNow != hardwareChannelArmed;
        hardwareChannelArmed = armedNow;
        if (changed || !armedNow) {
            PixelAodLog.i("armed Panoramic AOD hardware channel"
                    + " reason=" + reason
                    + " armed=" + armedNow
                    + " panel217Ok=" + panelOk
                    + " sf23332Ok=" + sfOk
                    + " enableSettingOk=" + enableOk
                    + " noDimPolicyOk=" + policyOk);
        }
        return armedNow;
    }

    private static void restoreStockPanelChannel(Context context, Object smtInstance,
            String reason) {
        stopAmbientLightSampling(context);
        hardwareChannelArmed = false;
        sessionActive = false;
        refreshRateUpdatedInSession = false;
        lastLightSensorApplyUptimeMs = 0L;
        notifyAdfrPanoramicMode(false);
        setPwmPulseState(context, "UNLOCK", "PixelAodPanoramicRestore");
        boolean sfOk = setSfPanoramicAod(false);
        boolean enableOk = writeSecureInt(context, SETTING_PANORAMIC_AOD_ENABLE, 0);
        boolean resynced = false;
        Object smt = resolveSmoothTransitionController(context, smtInstance);
        if (smt != null) {
            replayingStockPanelSync = true;
            try {
                ModernHookBridge.callMethod(smt, "setDisplayStateByCurrentAodStyleType");
                resynced = true;
            } catch (Throwable t) {
                PixelAodLog.log("failed to resync stock AOD panel state", t);
            } finally {
                replayingStockPanelSync = false;
            }
        }
        PixelAodLog.i("restored stock AOD panel channel"
                + " reason=" + reason
                + " sfResetOk=" + sfOk
                + " enableResetOk=" + enableOk
                + " smtResynced=" + resynced);
    }

    private static Object resolveSmoothTransitionController(Context context, Object explicit) {
        if (explicit != null) {
            lastSmoothTransitionController = new WeakReference<>(explicit);
            return explicit;
        }
        Object cached = lastSmoothTransitionController.get();
        if (cached != null) {
            return cached;
        }
        ClassLoader loader = cachedClassLoader;
        if (loader == null || context == null) {
            return null;
        }
        try {
            Class<?> smtClass = ModernHookBridge.findClass(
                    CLASS_SMOOTH_TRANSITION_CONTROLLER, loader);
            Method getInstance = ModernHookBridge.findMethod(
                    smtClass, "getInstance", Context.class);
            Object instance = getInstance.invoke(null, context);
            if (instance != null) {
                lastSmoothTransitionController = new WeakReference<>(instance);
            }
            return instance;
        } catch (Throwable t) {
            PixelAodLog.log("failed to resolve SmoothTransitionController instance", t);
            return null;
        }
    }

    private static boolean setLongruiPanelFeature(Object smt, int featureValue) {
        if (smt == null) {
            return false;
        }
        try {
            Method method = ModernHookBridge.findMethod(
                    smt.getClass(), "setDisplayPanelFeature", ArrayList.class);
            ArrayList<Integer> values = new ArrayList<>(Collections.singletonList(featureValue));
            method.invoke(smt, values);
            return true;
        } catch (Throwable t) {
            PixelAodLog.log("failed to set Panoramic display panel feature 217=" + featureValue, t);
            return false;
        }
    }

    private static boolean setSfPanoramicAod(boolean enable) {
        ClassLoader loader = cachedClassLoader;
        if (loader == null) {
            return false;
        }
        try {
            Class<?> mgrClass = ModernHookBridge.findClass(CLASS_OPLUS_OS_AOD_MANAGER, loader);
            Method getInstance = ModernHookBridge.findMethod(mgrClass, "getInstance");
            Object mgr = getInstance.invoke(null);
            if (mgr == null) {
                return false;
            }
            Method setSf = ModernHookBridge.findMethod(
                    mgr.getClass(), "setSfPanoramicAodToSF", boolean.class);
            setSf.invoke(mgr, enable);
            return true;
        } catch (Throwable t) {
            PixelAodLog.log("failed to call OplusOSAodManager#setSfPanoramicAodToSF("
                    + enable + ")", t);
            return false;
        }
    }

    private static boolean notifyAdfrPanoramicMode(boolean enable) {
        ClassLoader loader = cachedClassLoader;
        if (loader == null) {
            return false;
        }
        try {
            Class<?> adfrClass = ModernHookBridge.findClass(
                    CLASS_OPLUS_ADFR_REFRESH_RATE_CONTROLLER, loader);
            Field instanceField = adfrClass.getDeclaredField("INSTANCE");
            instanceField.setAccessible(true);
            Object instance = instanceField.get(null);
            if (instance == null) {
                return false;
            }
            Method notify = ModernHookBridge.findMethod(
                    adfrClass, "notifyPanoramicAodMode", boolean.class);
            notify.invoke(instance, enable);
            return true;
        } catch (Throwable t) {
            PixelAodLog.log("failed to notify ADFR panoramic AOD mode=" + enable, t);
            return false;
        }
    }

    private static boolean setPwmPulseState(Context context, String enumName, String reason) {
        ClassLoader loader = cachedClassLoader;
        Object smt = resolveSmoothTransitionController(context, null);
        if (loader == null || smt == null) {
            return false;
        }
        try {
            Class<?> uiStateClass = ModernHookBridge.findClass(
                    CLASS_SMOOTH_TRANSITION_UI_STATE, loader);
            Object[] constants = uiStateClass.getEnumConstants();
            if (constants == null) {
                return false;
            }
            Object targetState = null;
            for (Object constant : constants) {
                if (constant instanceof Enum<?> && enumName.equals(((Enum<?>) constant).name())) {
                    targetState = constant;
                    break;
                }
            }
            if (targetState == null) {
                return false;
            }
            Method setPwm = ModernHookBridge.findMethod(
                    smt.getClass(), "setPwmPulseState", uiStateClass, String.class);
            setPwm.invoke(smt, targetState, reason);
            return true;
        } catch (Throwable t) {
            PixelAodLog.log("failed to update Panoramic PWM pulse state=" + enumName, t);
            return false;
        }
    }

    private static boolean updateRefreshRateForPanoramicDoze(Object aodDisplayUtil) {
        if (aodDisplayUtil == null) {
            return false;
        }
        try {
            Object rrController = ModernHookBridge.getObjectField(
                    aodDisplayUtil, "mOplusAODRefreshRateController");
            if (rrController == null) {
                return false;
            }
            Method update = ModernHookBridge.findMethod(
                    rrController.getClass(), "updateRefreshRateIfNeeded",
                    int.class, boolean.class, String.class);
            update.invoke(rrController, Display.STATE_DOZE, false,
                    PROCESS_TYPE_PANORAMIC_AOD_REASON);
            return true;
        } catch (Throwable t) {
            PixelAodLog.log("failed to update AOD refresh rate for Panoramic DOZE", t);
            return false;
        }
    }

    private static boolean writeSecureInt(Context context, String key, int value) {
        if (context == null) {
            return false;
        }
        try {
            ContentResolver cr = context.getContentResolver();
            if (Settings.Secure.getInt(cr, key, Integer.MIN_VALUE) == value) {
                return true;
            }
            return Settings.Secure.putInt(cr, key, value);
        } catch (Throwable t) {
            PixelAodLog.log("failed to write Settings.Secure." + key + "=" + value, t);
            return false;
        }
    }

    private static Object resolveAodDisplayUtil(Context context, Object existing) {
        if (existing != null) {
            return existing;
        }
        if (context == null) {
            return null;
        }
        ClassLoader loader = cachedClassLoader;
        if (loader == null) {
            loader = context.getClassLoader();
        }
        if (loader == null) {
            return null;
        }
        try {
            Class<?> utilClass = ModernHookBridge.findClass(CLASS_AOD_DISPLAY_UTIL, loader);
            Method getInstance = findMethodInHierarchy(utilClass, "getInstance", Context.class);
            return getInstance != null ? getInstance.invoke(null, context) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean applyDozeScreenBrightnessFloat(Object aodDisplayUtil, float brightness) {
        return applyDozeScreenBrightnessFloat(aodDisplayUtil, null, brightness);
    }

    private static boolean applyDozeScreenBrightnessFloat(Object aodDisplayUtil,
            Object fallbackDreamService, float brightness) {
        Object dozeService = null;
        if (aodDisplayUtil != null) {
            try {
                Field dozeServiceField = findFieldInHierarchy(
                        aodDisplayUtil.getClass(), "mDozeService");
                if (dozeServiceField != null) {
                    Object ref = dozeServiceField.get(aodDisplayUtil);
                    dozeService = ref instanceof WeakReference<?>
                            ? ((WeakReference<?>) ref).get() : ref;
                }
            } catch (Throwable ignored) {
            }
        }
        if (dozeService == null) {
            dozeService = fallbackDreamService;
        }
        if (dozeService == null) {
            return false;
        }
        try {
            Method setFloat = findMethodInHierarchy(
                    dozeService.getClass(), "setDozeScreenBrightness", float.class);
            if (setFloat == null) {
                return false;
            }
            setFloat.invoke(dozeService, brightness);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int readCurrentScreenBrightness(Context context) {
        if (context == null) {
            return -1;
        }
        try {
            return Settings.System.getInt(
                    context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, -1);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static float readNormalMaxScreenBrightness(ClassLoader loader, int currentScreen) {
        if (loader != null) {
            try {
                Class<?> odmClass = ModernHookBridge.findClass(CLASS_OPLUS_DISPLAY_MANAGER, loader);
                Method getInstance = findMethodInHierarchy(odmClass, "getInstance");
                if (getInstance != null) {
                    Object odm = getInstance.invoke(null);
                    if (odm != null) {
                        Method getMax = findMethodInHierarchy(
                                odm.getClass(), "getNormalMaxDisplayBrightness", int.class);
                        if (getMax != null) {
                            Object result = getMax.invoke(odm, Display.DEFAULT_DISPLAY);
                            if (result instanceof Number) {
                                float value = ((Number) result).floatValue();
                                if (value > 0f && !Float.isNaN(value) && !Float.isInfinite(value)) {
                                    return value;
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return currentScreen > 255 ? 8191.0f : 255.0f;
    }

    static void startAmbientLightSampling(Context context) {
        if (context == null || !hardwareChannelArmed || !shouldArmForContext(context)) {
            return;
        }
        synchronized (LIGHT_SENSOR_LOCK) {
            lastBridgeContext = new WeakReference<>(context);
            if (lightSensorRegistered) {
                return;
            }
            try {
                SensorManager sm = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
                if (sm == null) {
                    return;
                }
                Sensor light = sm.getDefaultSensor(Sensor.TYPE_LIGHT);
                if (light == null) {
                    return;
                }
                if (sm.registerListener(AMBIENT_LIGHT_LISTENER, light,
                        SensorManager.SENSOR_DELAY_UI)) {
                    lightSensorRegistered = true;
                    lightSensorNormalRate = false;
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void downgradeAmbientLightSamplingToNormal(Context context) {
        if (context == null) {
            return;
        }
        synchronized (LIGHT_SENSOR_LOCK) {
            if (!lightSensorRegistered || lightSensorNormalRate) {
                return;
            }
            try {
                SensorManager sm = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
                if (sm == null) {
                    return;
                }
                Sensor light = sm.getDefaultSensor(Sensor.TYPE_LIGHT);
                if (light == null) {
                    return;
                }
                sm.unregisterListener(AMBIENT_LIGHT_LISTENER);
                if (sm.registerListener(AMBIENT_LIGHT_LISTENER, light,
                        SensorManager.SENSOR_DELAY_NORMAL)) {
                    lightSensorRegistered = true;
                    lightSensorNormalRate = true;
                } else {
                    lightSensorRegistered = false;
                    lightSensorNormalRate = false;
                }
            } catch (Throwable ignored) {
            }
        }
    }

    static void stopAmbientLightSampling(Context context) {
        synchronized (LIGHT_SENSOR_LOCK) {
            if (!lightSensorRegistered) {
                return;
            }
            lightSensorRegistered = false;
            lightSensorNormalRate = false;
            Context ctx = context != null ? context : lastBridgeContext.get();
            if (ctx == null) {
                return;
            }
            try {
                SensorManager sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
                if (sm != null) {
                    sm.unregisterListener(AMBIENT_LIGHT_LISTENER);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static float readFreshAmbientLux() {
        float lux = lastAmbientLux;
        if (Float.isNaN(lux) || Float.isInfinite(lux) || lux < 0.0f) {
            return Float.NaN;
        }
        long age = SystemClock.uptimeMillis() - lastAmbientLuxUptimeMs;
        if (age < 0L || age > AMBIENT_LUX_FRESH_WINDOW_MILLIS) {
            return Float.NaN;
        }
        return lux;
    }

    private static float[] readPanoramicNits(Context context) {
        float[] cached = cachedPanoramicNits;
        if (cached != null) {
            return cached;
        }
        if (context != null) {
            try {
                int resId = context.getResources().getIdentifier(
                        "config_panoramic_aod_brightness_nit", "array",
                        context.getPackageName());
                if (resId != 0) {
                    int[] arr = context.getResources().getIntArray(resId);
                    if (arr != null && arr.length >= WorkshopDirectDozePolicy.PANORAMIC_AOD_DEFAULT_NITS.length) {
                        float[] parsed = new float[arr.length];
                        for (int i = 0; i < arr.length; i++) {
                            parsed[i] = arr[i];
                        }
                        cachedPanoramicNits = parsed;
                        return parsed;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        cachedPanoramicNits = WorkshopDirectDozePolicy.PANORAMIC_AOD_DEFAULT_NITS;
        return cachedPanoramicNits;
    }

    private static int resolveBacklightLevelForLux(ClassLoader loader, Context context, float lux) {
        float targetNit = WorkshopDirectDozePolicy.resolvePanoramicTargetNitForLux(
                lux, readPanoramicNits(context));
        if (Float.isNaN(targetNit) || targetNit <= 0.0f) {
            return -1;
        }
        return readBacklightFromNit(loader, targetNit);
    }

    private static int readBacklightFromNit(ClassLoader loader, float nit) {
        ClassLoader resolved = loader != null ? loader : cachedClassLoader;
        if (resolved != null) {
            try {
                Class<?> odmClass = ModernHookBridge.findClass(CLASS_OPLUS_DISPLAY_MANAGER, resolved);
                Method getInstance = findMethodInHierarchy(odmClass, "getInstance");
                if (getInstance != null) {
                    Object odm = getInstance.invoke(null);
                    if (odm != null) {
                        Method getBacklight = findMethodInHierarchy(
                                odm.getClass(), "getBacklightFromNit", int.class, float.class);
                        if (getBacklight != null) {
                            Object result = getBacklight.invoke(odm, Display.DEFAULT_DISPLAY, nit);
                            if (result instanceof Number) {
                                int level = ((Number) result).intValue();
                                if (level >= 1 && level <= 255) {
                                    return level;
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }

    private static void applyAdaptiveAmbientBrightnessIfChanged(
            Context context, float lux, String reason) {
        Object util = resolveAodDisplayUtil(context, null);
        if (util == null) {
            return;
        }
        ClassLoader loader = cachedClassLoader != null
                ? cachedClassLoader : util.getClass().getClassLoader();
        int levelOfDark = readStaticIntField(loader, CLASS_WORKSHOP_AOD_LIGHT_CONTROLLER,
                "levelOfDark", WorkshopDirectDozePolicy.DEFAULT_WORKSHOP_DARK_LEVEL);
        int levelOfLight = readStaticIntField(loader, CLASS_WORKSHOP_AOD_LIGHT_CONTROLLER,
                "levelOfLight", WorkshopDirectDozePolicy.DEFAULT_WORKSHOP_LIGHT_LEVEL);
        int currentScreen = readCurrentScreenBrightness(context);
        float maxScreen = readNormalMaxScreenBrightness(loader, currentScreen);
        int luxBacklight = resolveBacklightLevelForLux(loader, context, lux);
        if (luxBacklight <= 0) {
            return;
        }
        int targetLevel = WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                levelOfDark, levelOfLight, false, lux, luxBacklight,
                currentScreen, maxScreen, false);
        if (!WorkshopDirectDozePolicy.shouldApplyAdaptiveDozeBrightnessUpdate(
                lastAppliedAdaptiveLevel, targetLevel)) {
            return;
        }
        long sinceInitialMs = SystemClock.uptimeMillis() - lastInitialDozeBrightnessUptimeMs;
        if ("light-sensor".equals(reason)
                && lastInitialDozeBrightnessUptimeMs > 0L
                && sinceInitialMs >= 0L
                && sinceInitialMs < ENTRY_LIGHT_UPDATE_SETTLE_MILLIS
                && lastAppliedAdaptiveLevel > 0
                && Math.abs(targetLevel - lastAppliedAdaptiveLevel) < ENTRY_LIGHT_UPDATE_MIN_DELTA) {
            return;
        }
        float targetFloat = targetLevel / 255.0f;
        if (applyDozeScreenBrightnessFloat(util, targetFloat)) {
            int previous = lastAppliedAdaptiveLevel;
            lastAppliedAdaptiveLevel = targetLevel;
            PixelAodLog.i("updated adaptive Panoramic AOD brightness"
                    + " reason=" + reason
                    + " lux=" + lux
                    + " previousLevel=" + previous
                    + " targetLevel=" + targetLevel
                    + " targetFloat=" + targetFloat
                    + " currentScreen=" + currentScreen);
        }
    }

    private static int readStaticIntField(ClassLoader loader, String className,
            String fieldName, int fallback) {
        if (loader == null) {
            return fallback;
        }
        try {
            Class<?> clazz = ModernHookBridge.findClass(className, loader);
            Field field = clazz.getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.getInt(null);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static boolean readCurrentLightControllerDarkEnv(ClassLoader loader, Context context) {
        if (loader == null || context == null) {
            return false;
        }
        try {
            Class<?> mgrClass = ModernHookBridge.findClass(CLASS_AOD_SENSOR_MANAGER, loader);
            Method getInstance = findMethodInHierarchy(mgrClass, "getInstance", Context.class);
            if (getInstance == null) {
                return false;
            }
            Object mgr = getInstance.invoke(null, context);
            if (mgr == null) {
                return false;
            }
            Object controller = ModernHookBridge.getObjectField(mgr, "mAodLightController");
            if (controller == null) {
                return false;
            }
            Field darkField = findFieldInHierarchy(controller.getClass(), "isDarkEnv");
            return darkField != null && darkField.getBoolean(controller);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Method findMethodInHierarchy(Class<?> clazz, String name,
            Class<?>... parameterTypes) {
        for (Class<?> current = clazz; current != null; current = current.getSuperclass()) {
            try {
                Method method = current.getDeclaredMethod(name, parameterTypes);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static Field findFieldInHierarchy(Class<?> clazz, String name) {
        for (Class<?> current = clazz; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    private static Context resolveContext(Object receiver, Context fallback) {
        if (receiver != null) {
            try {
                Object field = ModernHookBridge.getObjectField(receiver, "mContext");
                if (field instanceof Context) {
                    return (Context) field;
                }
            } catch (Throwable ignored) {
            }
            try {
                Method getContext = findMethodInHierarchy(receiver.getClass(), "getContext");
                if (getContext != null) {
                    Object result = getContext.invoke(receiver);
                    if (result instanceof Context) {
                        return (Context) result;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return fallback;
    }
}
