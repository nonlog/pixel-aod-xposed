package dev.codex.pixelaod;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public final class PixelUdfpsHdrLifecycleWiringTest {
    private static String source(String name) throws Exception {
        Path directory = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (directory != null && !Files.exists(directory.resolve("settings.gradle"))) {
            directory = directory.getParent();
        }
        assertNotNull("repository root", directory);
        return new String(Files.readAllBytes(directory.resolve(
                "app/src/main/java/dev/codex/pixelaod/" + name + ".java")),
                StandardCharsets.UTF_8);
    }

    private static String section(String text, String from, String to) {
        int start = text.indexOf(from);
        assertTrue("missing start: " + from, start >= 0);
        int end = text.indexOf(to, start + from.length());
        assertTrue("missing end: " + to, end > start);
        return text.substring(start, end);
    }

    @Test
    public void hdrSurfaceTransactionsUseStateAndSurfaceDedupe() throws Exception {
        String method = section(source("PixelUdfpsController"),
                "private static void updatePressedHdr(ImageView pressedIcon, boolean pressed, boolean force)",
                "private static void setPressedIlluminationAlpha");
        assertTrue(method.contains("PixelUdfpsHdrUpdatePolicy.shouldApply"));
        assertTrue(method.contains("previous.surface.get() == surface"));
        assertTrue(method.contains("LAST_HDR_SURFACE_STATES.put"));
    }

    @Test
    public void hdrLayoutRefreshForcesNextFrameSurfaceReapply() throws Exception {
        String method = section(source("PixelUdfpsController"),
                "private static void configureHdrLayout", "private static void updatePressedHdr(ImageView pressedIcon, boolean pressed)");
        int layoutUpdate = method.indexOf("manager.updateViewLayout(pressedIcon, params)");
        int frameReapply = method.indexOf("pressedIcon.postOnAnimation(() -> updatePressedHdr(");
        assertTrue(layoutUpdate >= 0);
        assertTrue(frameReapply > layoutUpdate);
        assertTrue(method.contains("pressedIcon, isPressedTouchActive(pressedIcon), true"));
    }

    @Test
    public void hdrDisabledDropsModuleDedupeWithoutTouchingNativeBrightness() throws Exception {
        String method = section(source("PixelUdfpsController"),
                "private static void updatePressedHdr(ImageView pressedIcon, boolean pressed, boolean force)",
                "private static void setPressedIlluminationAlpha");
        assertTrue(method.contains("LAST_HDR_SURFACE_STATES.remove(pressedIcon)"));
        int disabled = method.indexOf("if (!enabled)");
        int transaction = method.indexOf("new SurfaceControl.Transaction()", disabled);
        assertTrue(disabled >= 0 && transaction > disabled);
        assertTrue(method.substring(disabled, transaction).contains("return;"));
    }

    @Test
    public void pixelRendererDoesNotTakeOverAodScreenStateRequests() throws Exception {
        String controller = source("PixelUdfpsController");
        assertFalse(controller.contains("AODDisplayUtil"));
        assertFalse(controller.contains("requestScreenState"));
    }

    @Test
    public void primaryDrawableNeverClobbersVendorDrawableAlpha() throws Exception {
        String controller = source("PixelUdfpsController");
        assertFalse(controller.contains("drawable.setAlpha("));
        assertFalse(controller.contains("targetDrawable.setAlpha("));
        assertTrue(controller.contains("drawable.setExitFadeAlpha(1f)"));
        assertTrue(controller.contains("targetDrawable.setExitFadeAlpha("));
    }

    @Test
    public void dimLayerDevicesKeepFilledCircleOffPrimaryHbmPlane() throws Exception {
        String controller = source("PixelUdfpsController");
        assertTrue(controller.contains("boolean primaryOutlineOnly = hasDimLayer || aod;"));
        assertTrue(controller.contains("drawable.setSuppressedByDimmedOverlay(useDimmedOverlay);"));
        String overlay = source("PixelUdfpsDimmedIconOverlay");
        assertTrue(overlay.contains("WINDOW_TITLE = \"PixelUdfpsDimmedIcon\""));
        assertTrue(overlay.contains("{ 2024,"));
    }

    @Test
    public void dimmedOverlayHandsOffAtomicallyAfterUnsuppressingPrimary() throws Exception {
        String controller = source("PixelUdfpsController");
        String apply = section(controller,
                "boolean primaryOutlineOnly = hasDimLayer || aod;",
                "ImageView pressedIcon = findPressedIcon(uiMech);");
        int unsuppress = apply.indexOf("drawable.setSuppressedByDimmedOverlay(useDimmedOverlay);");
        int syncHide = apply.indexOf("hideDimmedIconOverlaySynchronized(icon);");
        assertTrue(unsuppress >= 0 && syncHide > unsuppress);
        String overlay = source("PixelUdfpsDimmedIconOverlay");
        assertTrue(overlay.contains("applyTransactionOnDraw(hideTx)"));
        assertTrue(overlay.contains("restoreSurfaceVisibilityOnMain()"));
    }
}
