package dev.codex.pixelaod;

import android.view.View;

/**
 * Decides when {@link PixelStandaloneAodHostController} must mount a dedicated full-screen
 * {@link PixelClockHostView} inside OPlus's {@code AodRootLayout} ({@code R.id.aod_off_layout}).
 *
 * <p>On flagship Flux/Seamless AOD controllers ({@code WorkshopAodController} and
 * {@code PanoramicAodController}), OPlus keeps {@code AodRootLayout} transparent and renders AOD
 * directly through the persistent {@code ClockPlugin} inside {@code ClockViewRoot}. On mid-range
 * or classic AOD controllers (such as {@code ClassicAodController} on OnePlus Nord CE 5),
 * {@code BaseAodClockLayoutController#updateRootBgColorInner} paints {@code AodRootLayout} opaque
 * black ({@code aod_clock_black}) on top of {@code NotificationShadeWindowView}, occluding any
 * keyguard {@code ClockViewRoot} underneath while {@code AodClockLayout} owns the visible AOD
 * surface.</p>
 */
final class ClassicAodOverlayPolicy {
    static final String WORKSHOP_AOD_CONTROLLER =
            "com.oplus.systemui.aod.controller.WorkshopAodController";
    static final String PANORAMIC_AOD_CONTROLLER =
            "com.oplus.systemui.aod.controller.PanoramicAodController";

    private ClassicAodOverlayPolicy() {
    }

    static boolean isSeamlessClockPluginController(String controllerClassName) {
        if (controllerClassName == null || controllerClassName.isEmpty()) {
            return false;
        }
        return controllerClassName.equals(WORKSHOP_AOD_CONTROLLER)
                || controllerClassName.endsWith(".WorkshopAodController")
                || controllerClassName.equals(PANORAMIC_AOD_CONTROLLER)
                || controllerClassName.endsWith(".PanoramicAodController");
    }

    static boolean shouldAttachStandaloneAodHost(boolean moduleEnabled, boolean customAodEnabled,
            String controllerClassName, boolean hasValidatedClockPluginHost) {
        if (!moduleEnabled || !customAodEnabled) {
            return false;
        }
        if (isSeamlessClockPluginController(controllerClassName) && hasValidatedClockPluginHost) {
            return false;
        }
        return true;
    }

    /**
     * The early AOD entry runs before {@code AodClockLayout} exists, so its controller may not be
     * readable yet. Prefer a controller {@code AodRecord} already holds, then the vendor's own
     * Panoramic switch, then the controller the previous AOD session used.
     */
    static String resolveEarlyEntryController(String activeController, boolean panoramicProcess,
            String lastLayoutController) {
        if (activeController != null && !activeController.isEmpty()) {
            return activeController;
        }
        return panoramicProcess ? PANORAMIC_AOD_CONTROLLER : lastLayoutController;
    }

    static boolean shouldShowStandaloneAodHost(boolean shouldAttach, int clockLayoutVisibility,
            boolean clockLayoutHiding) {
        return shouldAttach && !clockLayoutHiding && clockLayoutVisibility == View.VISIBLE;
    }
}
