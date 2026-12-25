package dev.codex.pixelaod;

import android.view.View;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public final class ClassicAodAndIssueRegressionTest {
    private static String source(String name) throws Exception {
        Path root = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (root != null && !Files.exists(root.resolve("settings.gradle"))) {
            root = root.getParent();
        }
        assertNotNull("repository root", root);
        return new String(Files.readAllBytes(root.resolve(
                "app/src/main/java/dev/codex/pixelaod/" + name + ".java")),
                StandardCharsets.UTF_8);
    }

    @Test
    public void classicAodControllerAttachesStandaloneHostEvenWhenLockscreenClockPluginExists() {
        assertTrue(ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(
                true,
                true,
                "com.oplus.systemui.aod.controller.ClassicAodController",
                true));
        assertTrue(ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(
                true,
                true,
                "com.oplus.systemui.aod.controller.VipAodController",
                true));
        assertTrue(ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(
                true,
                true,
                null,
                true));
    }

    @Test
    public void workshopAndPanoramicControllersDelegateToValidatedClockPluginHost() {
        assertFalse(ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(
                true,
                true,
                "com.oplus.systemui.aod.controller.WorkshopAodController",
                true));
        assertFalse(ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(
                true,
                true,
                "com.oplus.systemui.aod.controller.PanoramicAodController",
                true));
        // Fallback: if ClockPlugin did not bind (e.g. non-big lockscreen clock), AOD still attaches.
        assertTrue(ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(
                true,
                true,
                "com.oplus.systemui.aod.controller.WorkshopAodController",
                false));
    }

    @Test
    public void earlyEntryLeavesSeamlessControllersToTheClockPlugin() throws Exception {
        String workshop = ClassicAodOverlayPolicy.WORKSHOP_AOD_CONTROLLER;
        String panoramic = ClassicAodOverlayPolicy.PANORAMIC_AOD_CONTROLLER;
        String classic = "com.oplus.systemui.aod.controller.ClassicAodController";
        assertEquals(workshop,
                ClassicAodOverlayPolicy.resolveEarlyEntryController(workshop, false, classic));
        assertEquals(panoramic,
                ClassicAodOverlayPolicy.resolveEarlyEntryController(null, true, classic));
        assertEquals(workshop,
                ClassicAodOverlayPolicy.resolveEarlyEntryController(null, false, workshop));
        // OxygenOS 16.0.5 classic AOD exposes no controller at all and must keep the early entry.
        assertTrue(ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(true, true,
                ClassicAodOverlayPolicy.resolveEarlyEntryController(null, false, null), true));

        String host = source("PixelStandaloneAodHostController");
        int prepare = host.indexOf("private static void prepareEarlyEntry(");
        int begin = host.indexOf("private static void beginEarlyEntry(");
        int end = host.indexOf("private static boolean shouldAttachEarlyEntryHost(");
        assertTrue(prepare >= 0 && begin > prepare && end > begin);
        assertTrue(host.substring(prepare, begin).contains("!shouldAttachEarlyEntryHost("));
        assertTrue(host.substring(begin, end).contains("!shouldAttachEarlyEntryHost("));
    }

    @Test
    public void coloredAppIconsBypassTheMonochromeMask() throws Exception {
        String host = source("PixelClockHostView");
        int start = host.indexOf("void setNotificationIcons(");
        int bypass = host.indexOf("icon instanceof AppColorIconDrawable", start);
        assertTrue(bypass > start);
        assertTrue(bypass < host.indexOf("PixelPeekIconClassifier.classifyDrawable(icon)", start));
        assertTrue(host.contains("coloredIcons == lastColoredNotificationIcons"));
        // A reused ImageView must drop its old tint before the next icon is bound and classified.
        assertTrue(host.indexOf("iconView.clearColorFilter();", start)
                < host.indexOf("iconView.setImageDrawable(icon);", start));
        // The snapshot cache rasterizes icons, which would drop the mark.
        assertTrue(source("PixelAodClockView").contains("drawable instanceof AppColorIconDrawable"));
    }

    @Test
    public void standaloneAodRespectsModuleAndCustomAodTogglesAndVisibility() {
        assertFalse(ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(
                false,
                true,
                "com.oplus.systemui.aod.controller.ClassicAodController",
                true));
        assertFalse(ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(
                true,
                false,
                "com.oplus.systemui.aod.controller.ClassicAodController",
                true));
        assertTrue(ClassicAodOverlayPolicy.shouldShowStandaloneAodHost(
                true, View.VISIBLE, false));
        assertFalse(ClassicAodOverlayPolicy.shouldShowStandaloneAodHost(
                true, View.VISIBLE, true));
        assertFalse(ClassicAodOverlayPolicy.shouldShowStandaloneAodHost(
                true, View.INVISIBLE, false));
        assertFalse(ClassicAodOverlayPolicy.shouldShowStandaloneAodHost(
                true, View.GONE, false));
    }

    @Test
    public void compactNotificationLiftIntegratesIntoCanonicalTargetEngineWithoutPolling()
            throws Exception {
        String host = source("PixelClockHostView");
        assertTrue(host.contains("resolveCompactLockscreenNotificationLiftPx("));
        assertTrue(host.contains("notificationClearancePreDrawListener"));
        assertFalse(host.contains("postDelayed(notificationClearanceTick"));
        assertFalse(host.contains("setTranslationY(lift)"));
    }

    @Test
    public void standaloneAodIsWiredIntoFacadeAndProtectedFromContainerHide() throws Exception {
        String facade = source("ActiveClockRendererController");
        assertTrue(facade.contains("PixelStandaloneAodHostController.install(context, classLoader)"));
        assertTrue(facade.contains("PixelStandaloneAodHostController.hasValidatedHost()"));
        assertTrue(facade.contains("PixelStandaloneAodHostController.teardownAll(source)"));

        String hook = source("PixelAodHook");
        assertTrue(hook.contains("isProtectedAodLifecycleContainerClassName"));
        assertTrue(hook.contains("ActiveClockRendererController.teardownStandaloneAod"));
    }
}
