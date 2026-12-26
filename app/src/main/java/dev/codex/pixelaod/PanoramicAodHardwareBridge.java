package dev.codex.pixelaod;

import android.content.ContentResolver;
import android.content.Context;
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

    private static final String CLASS_SMOOTH_TRANSITION_CONTROLLER =
            "com.oplus.systemui.aod.display.SmoothTransitionController";
    private static final String CLASS_SMOOTH_TRANSITION_UI_STATE =
            "com.oplus.systemui.aod.display.SmoothTransitionController$SmoothTransitionUiState";
    private static final String CLASS_OPLUS_OS_AOD_MANAGER =
            "com.oplus.systemui.aod.utils.OplusOSAodManager";
    private static final String CLASS_OPLUS_ADFR_REFRESH_RATE_CONTROLLER =
            "com.oplus.keyguard.utils.OplusAdfrRefreshRateController";

    private static volatile ClassLoader cachedClassLoader;
    private static volatile WeakReference<Object> lastSmoothTransitionController =
            new WeakReference<>(null);
    private static volatile boolean hooksInstalled;
    private static volatile boolean hardwareChannelArmed;
    private static volatile boolean sessionActive;
    private static volatile boolean replayingStockPanelSync;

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
        hooksInstalled = displayStateHooked || backlightHooked || enterCtrlHooked;
        PixelAodLog.i("installed Panoramic AOD hardware bridge hooks"
                + " displayStateHooked=" + displayStateHooked
                + " backlightHooked=" + backlightHooked
                + " enterCtrlHooked=" + enterCtrlHooked
                + " leaveCtrlHooked=" + leaveCtrlHooked);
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
        sessionActive = true;
        boolean adfrOk = notifyAdfrPanoramicMode(true);
        boolean pwmOk = setPwmPulseState(context, "PANORAMIC_AOD", "PixelAodPanoramicEnter");
        boolean rrOk = updateRefreshRateForPanoramicDoze(aodDisplayUtil);
        PixelAodLog.i("entered Panoramic AOD hardware session"
                + " reason=" + reason
                + " armed=" + hardwareChannelArmed
                + " adfrOk=" + adfrOk
                + " pwmOk=" + pwmOk
                + " rrOk=" + rrOk);
    }

    static void onExitAodSession(Context context, String reason) {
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
        hardwareChannelArmed = false;
        sessionActive = false;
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

    private static Context resolveContext(Object receiver, Context fallback) {
        if (receiver != null) {
            try {
                Object field = ModernHookBridge.getObjectField(receiver, "mContext");
                if (field instanceof Context) {
                    return (Context) field;
                }
            } catch (Throwable ignored) {
            }
        }
        return fallback;
    }
}
