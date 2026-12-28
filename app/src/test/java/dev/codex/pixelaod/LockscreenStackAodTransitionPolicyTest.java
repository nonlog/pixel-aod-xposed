package dev.codex.pixelaod;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LockscreenStackAodTransitionPolicyTest {

    @Test
    public void startsSleepFadeOnlyFromVisibleLockscreen() {
        assertTrue(LockscreenStackAodTransitionPolicy.shouldStartSleepFade(
                true, true, true, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldStartSleepFade(
                true, true, false, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldStartSleepFade(
                true, true, true, false));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldStartSleepFade(
                false, true, true, true));

        assertTrue(LockscreenStackAodTransitionPolicy.shouldHideImmediatelyOnSleep(
                true, true, false, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldHideImmediatelyOnSleep(
                true, true, true, false));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldHideImmediatelyOnSleep(
                true, true, true, true));
    }

    @Test
    public void sleepFadeDecaysSmoothlyAndClampsAtNonZeroBlurReleaseFloor() {
        assertEquals(1.0f,
                LockscreenStackAodTransitionPolicy.computeSleepFadeMultiplier(0L, null),
                0.0001f);
        float mid = LockscreenStackAodTransitionPolicy.computeSleepFadeMultiplier(82L, null);
        assertTrue("mid sleep alpha should decay smoothly", mid > 0.20f && mid < 0.30f);

        // Native ENTERING_AMBIENT progress accelerates fade if ahead of time curve.
        float accelerated = LockscreenStackAodTransitionPolicy.computeSleepFadeMultiplier(
                50L, 0.85f);
        assertEquals(0.15f, accelerated, 0.0001f);

        // End of fade clamps at > 0f and <= 0.01f so ViewGroup dispatches draw() to disable blur.
        float terminal = LockscreenStackAodTransitionPolicy.computeSleepFadeMultiplier(
                LockscreenStackAodTransitionPolicy.SLEEP_FADE_DURATION_MILLIS, null);
        assertEquals(LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA,
                terminal, 0.0001f);
        assertTrue(terminal > 0.0f && terminal <= 0.01f);
        assertTrue(LockscreenStackAodTransitionPolicy.hasSleepFadeReachedBlurRelease(
                LockscreenStackAodTransitionPolicy.SLEEP_FADE_DURATION_MILLIS, null));
        assertTrue(LockscreenStackAodTransitionPolicy.hasSleepFadeReachedBlurRelease(
                40L, 0.995f));
        assertFalse(LockscreenStackAodTransitionPolicy.hasSleepFadeReachedBlurRelease(
                40L, 0.5f));
    }

    @Test
    public void holdsStackHiddenDuringPreWallpaperWakeWindowUnlessRapidSleepAbort() {
        assertTrue(LockscreenStackAodTransitionPolicy.shouldHoldOnWakeStart(
                LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldHoldOnWakeStart(
                LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN, false));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldHoldOnWakeStart(
                LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldHoldOnWakeStart(
                LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING, false));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldHoldOnWakeStart(
                LockscreenStackAodTransitionPolicy.Mode.IDLE, false));
    }

    @Test
    public void blocksExternalVisibilityOnlyInAodHiddenAndWakeHold() {
        assertFalse(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.SLEEP_FADING, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN, false));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD, false));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.IDLE, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.IDLE, false));
    }

    @Test
    public void triggersWakeRevealOnLeavingAmbientProgressAndSuppressesDuringDirectGone() {
        assertFalse(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromTransition(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false,
                NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT,
                0.03f,
                "RUNNING"));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldScheduleHeadStartFromTransitionStart(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false,
                NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT,
                "STARTED"));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromTransition(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false,
                NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT,
                0.15f,
                "RUNNING"));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromTransition(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                true,
                NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT,
                0.50f,
                "RUNNING"));
    }

    @Test
    public void wakeFadeEasesSmoothlyFromNearZeroToFullOpacity() {
        float start = LockscreenStackAodTransitionPolicy.computeWakeFadeMultiplier(
                0.0f, 0L, 230L);
        assertEquals(LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA, start, 0.0001f);
        float early = LockscreenStackAodTransitionPolicy.computeWakeFadeMultiplier(
                0.0f, 57L, 230L);
        float mid = LockscreenStackAodTransitionPolicy.computeWakeFadeMultiplier(
                0.0f, 115L, 230L);
        float end = LockscreenStackAodTransitionPolicy.computeWakeFadeMultiplier(
                0.0f, 230L, 230L);
        assertTrue(early > start && early < 0.25f);
        assertTrue(mid > 0.45f && mid < 0.56f);
        assertEquals(1.0f, end, 0.0001f);
        assertEquals(128, LockscreenStackAodTransitionPolicy.resolveFrostedDrawableAlpha(255, 0.5f));
    }
}
