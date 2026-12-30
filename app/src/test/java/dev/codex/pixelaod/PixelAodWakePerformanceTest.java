package dev.codex.pixelaod;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Unit tests guarding wake-path non-blocking settings refresh and cached render pipelines. */
public final class PixelAodWakePerformanceTest {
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
    public void staleWhileRevalidateSettingsOnlyRunsAsyncWhenWarmAndSameUser() {
        assertTrue(PixelAodSettings.shouldDispatchAsyncRefresh(false, true, true, true));
        assertFalse(PixelAodSettings.shouldDispatchAsyncRefresh(true, true, true, true));
        assertFalse(PixelAodSettings.shouldDispatchAsyncRefresh(false, false, true, true));
        assertFalse(PixelAodSettings.shouldDispatchAsyncRefresh(false, true, false, true));
        assertFalse(PixelAodSettings.shouldDispatchAsyncRefresh(false, true, true, false));
    }

    @Test
    public void wakeFadeControllerUsesCachedTargetsInsteadOfPerFrameSubtreeWalk() throws Exception {
        String controller = source("LockscreenStackAodTransitionController");
        assertTrue(controller.contains("ACTIVE_FADE_TARGETS"));
        assertTrue(controller.contains("NOTIFICATION_BG_FIELD_CACHE"));
        assertTrue(controller.contains("applyMultiplierToCachedFadeTargets(currentMultiplier)"));
        int applyIdx = controller.indexOf("private static void applyCurrentFadeFrame(");
        int commitIdx = controller.indexOf("private static void commitAodHiddenInternal(");
        assertTrue(applyIdx > 0 && commitIdx > applyIdx);
        String applyFrameBody = controller.substring(applyIdx, commitIdx);
        assertFalse(applyFrameBody.contains("scaleTrackedFrostedDrawables("));
        assertFalse(applyFrameBody.contains("invalidateStackBlurChildren("));
    }

    @Test
    public void lockscreenPositionControllerCachesReflectionAndCoalescesRefreshes()
            throws Exception {
        String position = source("LockscreenStackPositionController");
        assertTrue(position.contains("FIELD_CACHE"));
        assertTrue(position.contains("METHOD_CACHE"));
        assertTrue(position.contains("PENDING_REFRESH"));
    }

    @Test
    public void selfContainedClockMorphPrewarmsPairsAndSharesGroupAnimator() throws Exception {
        String runtime = source("PixelClockRomTextAnimatorRuntime");
        String host = source("PixelClockHostView");
        assertTrue(runtime.contains("prewarmSelfContainedTransitionPairs("));
        assertTrue(runtime.contains("animateSelfContainedGroup("));
        assertTrue(host.contains("morphRuntime.prewarmSelfContainedTransitionPairs("));
        assertTrue(host.contains("morphRuntime.animateSelfContainedGroup("));
    }
}
