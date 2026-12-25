package dev.codex.pixelaod;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class PowerSavingAodWiringTest {
    private static String source(String name) throws Exception {
        Path root = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (root != null && !Files.exists(root.resolve("settings.gradle"))) {
            root = root.getParent();
        }
        assertNotNull(root);
        String content = new String(Files.readAllBytes(root.resolve(
                "app/src/main/java/dev/codex/pixelaod/" + name + ".java")),
                StandardCharsets.UTF_8);
        return content.replace(String.valueOf((char) 13), "");
    }

    private static String section(String text, String from, String to) {
        int start = text.indexOf(from);
        assertTrue("missing start: " + from, start >= 0);
        int end = text.indexOf(to, start + from.length());
        assertTrue("missing end: " + to, end > start);
        return text.substring(start, end);
    }

    @Test
    public void chargingPreservesVendorTimerAndInterceptsActualControllerTimeout() throws Exception {
        String controller = source("PowerSavingAodController");
        String alarmHook = section(controller, "private static void hookUpdateManager",
                "private static void registerBatteryReceiver");
        assertTrue(alarmHook.contains("hookAfter(clazz, \"setHideAlarm\""));
        assertTrue(alarmHook.contains("hookBefore(clazz, \"isDisplayModeAllowUpdateClock\""));
        assertTrue(alarmHook.contains("shouldExtendNativeEnergySavingUpdateBudget"));
        assertTrue(alarmHook.contains("param.setResult(Boolean.TRUE)"));
        String reconcile = section(controller, "private static void reconcile",
                "private static void showNative");
        assertTrue(reconcile.contains("boolean timeoutHeld = nativeTimeoutHeld"));
        assertFalse(reconcile.contains("nativeTimeoutHeld = hold"));

        String hook = source("PixelAodHook");
        assertTrue(hook.contains("BaseAodClockLayoutController"));
        assertTrue(hook.contains("PanoramicAodController"));
        assertTrue(hook.contains("onEnergySavingNotifyHide"));
        assertFalse(hook.contains("notifyHideAodFromEnergySavingDirectly"));

        String dreamHook = section(hook,
                "static void hookDreamServiceDozeScreenStateObserver",
                "private static String classifyAodTriggerEvent");
        assertTrue(dreamHook.contains("decision.shouldKeepNativeDozeAlive"));
        assertTrue(dreamHook.contains("param.args[0] = Display.STATE_DOZE_SUSPEND"));
        assertTrue(dreamHook.contains("onNativeDozeScreenOffHeld"));
    }

    @Test
    public void chargingTimeoutHidesOnlyFingerprintWithoutPanelOffRequest() throws Exception {
        String hook = source("PixelAodHook");
        String method = section(hook,
                "static boolean hideFingerprintOnlyForPowerSavingChargingTimeout",
                "static boolean isFodNativeTimeoutHideLatched");
        assertTrue(method.contains("FOD_NATIVE_TIMEOUT_HIDE_GATE.markHidden"));
        assertTrue(method.contains("callMethod(uiMech, \"setVisibilityInAOD\", 1)"));
        assertFalse(method.contains("callMethod(uiMech, \"notifyHideAodIcon\""));
        assertFalse(method.contains("callMethod(uiMech, \"requestScreenState\""));
    }

    @Test
    public void defaultAodPolicyCarriesLivePocketStateIntoChargingDozeDecision() throws Exception {
        String clock = source("PixelAodClockView");
        String policy = section(clock,
                "static OosAodLifecycleAdapter.AodPolicyDecision evaluateAodPolicy(\n"
                        + "            Context context, String source)",
                "private static OosAodLifecycleAdapter.AodPolicyDecision evaluateAodPolicy(");
        assertTrue(policy.contains("isPocketGuardActive()"));
        assertFalse(policy.contains("source, false, false"));

        String hook = source("PixelAodHook");
        String dreamHook = section(hook,
                "static void hookDreamServiceDozeScreenStateObserver",
                "private static String classifyAodTriggerEvent");
        assertTrue(dreamHook.contains("PixelAodClockView.evaluateAodPolicy(context"));
        assertTrue(dreamHook.contains("decision.shouldKeepNativeDozeAlive"));
    }

    @Test
    public void powerSavingPocketGuardUsesLiveGestureProximityAuthority() throws Exception {
        String hook = source("PixelAodHook");
        String proximityHook = section(hook,
                "static void hookOplusVendorProximityPauseSemantics",
                "static void hookOplusVendorWakeTriggerSemantics");
        assertTrue(proximityHook.contains("OPLUS_WAKE_UP_SENSOR_LISTENER"));
        assertTrue(proximityHook.contains("onSensorChanged"));
        assertTrue(proximityHook.contains("OPLUS_GESTURE_PROXIMITY_SENSOR_TYPE"));
        assertTrue(proximityHook.contains("value == 0.0f"));
        assertTrue(proximityHook.contains("observeRawProximityFromOos"));

        String clock = source("PixelAodClockView");
        String rawObserver = section(clock, "static void observeRawProximityFromOos",
                "static void updateProximityFromOos");
        assertTrue(rawObserver.contains("cancelBriefAodTriggerPreservingProximity"));
        assertTrue(rawObserver.contains("PowerSavingAodController.onPolicyChanged"));
        assertTrue(rawObserver.contains("PixelPeekNotificationController.onPocketGuardChanged"));

        String charging = section(clock, "static boolean shouldKeepPowerSavingAodVisibleForCharging",
                "static boolean shouldKeepPowerSavingNotificationVisible");
        assertTrue(charging.contains("isPocketGuardActive()"));

        String controller = source("PowerSavingAodController");
        String notificationShow = section(controller, "static void requestNotificationShow",
                "/** Called only at the vendor's actual energy-saving timeout callback. */");
        assertTrue(notificationShow.contains("isPocketGuardActive()"));

        String peek = source("PixelPeekNotificationController");
        assertTrue(peek.contains("onPocketGuardChanged"));
        assertTrue(peek.contains("nativeView.post(() ->"));
        assertTrue(peek.contains("Pixel peek suppressed by pocket/proximity guard"));
        String reset = section(clock, "static void resetProximityFromOos",
                "static boolean isProximityNear");
        assertTrue(reset.contains("onPocketGuardChanged(false"));
    }

    @Test
    public void notificationUsesAttachedNativePeekAsTransientAuthority() throws Exception {
        String peek = source("PixelPeekNotificationController");
        assertTrue(peek.contains("hasActiveNativeNotificationWindow"));
        assertTrue(peek.contains("state.nativeAttached = true"));
        assertTrue(peek.contains("startPowerSavingNotificationAod"));
        assertTrue(peek.contains("endPowerSavingNotificationAod"));

        String clock = source("PixelAodClockView");
        String notificationStart = section(clock, "static boolean startPowerSavingNotificationAod",
                "static void endPowerSavingNotificationAod");
        assertFalse(notificationStart.contains("isChargingHoldRequested(ctx)"));
        String controller = source("PowerSavingAodController");
        String notificationShow = section(controller, "static void requestNotificationShow",
                "/** Called only at the vendor's actual energy-saving timeout callback. */");
        assertFalse(notificationShow.contains("isChargingHoldRequested(ctx)"));
        String start = section(clock, "private static boolean startVendorTransientAodPresentation",
                "private static boolean isGenericOplusWakeCallback");
        assertTrue(start.contains("nativeNotificationWindow"));
        assertTrue(start.contains("!ambientSessionActive && !nativeNotificationWindow"));
        assertTrue(start.contains("!nativeNotificationWindow && vendorSuppression.notificationPulseDenied()"));
        String lifecycle = section(clock, "private static AodLifecycleState currentAodLifecycleState",
                "static final class AodLifecycleState");
        assertTrue(lifecycle.contains("PixelPeekNotificationController.hasActiveNativeNotificationWindow()"));
        assertTrue(lifecycle.contains("vendorTransientSurfaceAvailable"));
        String notificationBudget = section(clock,
                "static boolean shouldKeepPowerSavingNotificationVisible",
                "static boolean isModuleAodPolicyAllowingDisplay");
        assertTrue(notificationBudget.contains("hasActiveNativeNotificationWindow()"));
        assertTrue(notificationBudget.contains("NOTIFICATION_TRIGGER_TYPE.equals(state.triggerBriefType)"));
        assertTrue(notificationBudget.contains("isPocketGuardActive()"));
        assertTrue(notificationBudget.contains("isNotificationEnhancementConfigured"));
        assertTrue(notificationBudget.contains("suppression.baseAodDenied()"));
        assertTrue(notificationBudget.contains("isPowerPolicyAllowingAod"));
    }

    @Test
    public void extensionDoesNotCreateItsOwnPowerOrTimeoutOwner() throws Exception {
        String controller = source("PowerSavingAodController");
        assertTrue(controller.contains("callMethod(clockLayout, \"showClock\", 0)"));
        assertTrue(controller.contains("callMethod(updateManager, \"setHideAlarm\")"));
        assertFalse(controller.contains("PowerManager.wakeUp"));
        assertFalse(controller.contains("AlarmManager"));
        assertFalse(controller.contains("postDelayed"));
        assertFalse(controller.contains("Settings.Secure.put"));
    }

    @Test
    public void customPeekSkinIsIndependentFromNotificationAodAndNativeWindowContinuity()
            throws Exception {
        String peek = source("PixelPeekNotificationController");
        String nativeActive = section(peek, "private static void onNativeWindowActive",
                "private static void showPixelPeek");
        assertTrue(nativeActive.contains("startPowerSavingNotificationAod"));
        assertTrue(nativeActive.contains("KEY_PIXEL_NOTIFICATION_PEEK"));
        assertTrue(nativeActive.contains("showPixelPeek"));
        assertTrue(peek.contains("PixelPeekPresentationPolicy.shouldSuppressNativeDraw"));
        assertTrue(peek.contains("state != null && state.nativeAttached"));

        String clock = source("PixelAodClockView");
        String lifecycle = section(clock,
                "private static AodLifecycleState currentAodLifecycleState",
                "static final class AodLifecycleState");
        assertTrue(lifecycle.contains("nativeNotificationWindow ="));
        assertTrue(lifecycle.contains("nativePeekContinuousWindow"));
        assertTrue(lifecycle.contains("displayAod || nativePeekContinuousWindow"));

        String modulePolicy = section(clock,
                "private static OosAodLifecycleAdapter.ModulePolicy",
                "private static boolean maybeStartNativeShortWakeTrigger");
        assertTrue(modulePolicy.contains("nativePeekContinuous"));
        assertTrue(modulePolicy.contains("continuous-native-aod-native-peek"));
    }

    @Test
    public void oxygenOs1605AodRecordCarriesChargingHoldAndLifecycle() throws Exception {
        String controller = source("PowerSavingAodController");
        String inlined = section(controller, "private static void hookInlinedUpdateBudget",
                "private static void registerBatteryReceiver");
        assertTrue(inlined.contains("\"needUpdateClock\""));
        assertTrue(inlined.contains("\"setShowClockFromAwake\", true"));
        assertTrue(inlined.contains("\"setShowClockFromAwake\", false"));

        String hook = source("PixelAodHook");
        String observers = section(hook, "static void hookOplusEnergySavingHideObservers",
                "private static boolean hookEnergySavingHideMethods");
        assertTrue(observers.contains("AOD_RECORD,"));
        String lifecycle = section(hook, "static void hookAodRecord(",
                "private static boolean hookAodRecordDispatch(");
        assertTrue(lifecycle.contains("\"onDreamingStarted\", 1, boolean.class"));
        assertTrue(lifecycle.contains("\"onDreamingStopped\", 2"));
        assertTrue(lifecycle.contains("\"onDestroy\", 3"));
    }
}
