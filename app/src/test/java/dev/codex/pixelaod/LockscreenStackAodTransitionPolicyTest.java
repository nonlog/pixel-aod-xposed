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
    public void sleepFadeHoldsInitialDreamBindWindowThenDecaysToBlurReleaseFloor() {
        assertEquals(1.0f,
                LockscreenStackAodTransitionPolicy.computeSleepFadeMultiplier(0L),
                0.0001f);
        assertEquals(1.0f,
                LockscreenStackAodTransitionPolicy.computeSleepFadeMultiplier(
                        LockscreenStackAodTransitionPolicy.SLEEP_FADE_LEAD_DELAY_MILLIS),
                0.0001f);
        assertFalse(LockscreenStackAodTransitionPolicy.hasSleepFadeReachedBlurRelease(120L));

        long midElapsed = (LockscreenStackAodTransitionPolicy.SLEEP_FADE_LEAD_DELAY_MILLIS
                + LockscreenStackAodTransitionPolicy.SLEEP_FADE_DURATION_MILLIS) / 2L;
        float mid = LockscreenStackAodTransitionPolicy.computeSleepFadeMultiplier(midElapsed);
        assertTrue("mid sleep alpha should sit near 0.50", mid > 0.45f && mid < 0.55f);

        float late = LockscreenStackAodTransitionPolicy.computeSleepFadeMultiplier(300L);
        assertTrue("late sleep alpha should taper smoothly toward zero", late > 0.02f && late < 0.15f);

        // End of fade clamps at > 0f and <= 0.01f so ViewGroup dispatches draw() to disable blur.
        float terminal = LockscreenStackAodTransitionPolicy.computeSleepFadeMultiplier(
                LockscreenStackAodTransitionPolicy.SLEEP_FADE_DURATION_MILLIS);
        assertEquals(LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA,
                terminal, 0.0001f);
        assertTrue(terminal > 0.0f && terminal <= 0.01f);
        assertTrue(LockscreenStackAodTransitionPolicy.hasSleepFadeReachedBlurRelease(
                LockscreenStackAodTransitionPolicy.SLEEP_FADE_DURATION_MILLIS));
        assertEquals(0, LockscreenStackAodTransitionPolicy.resolveFrostedDrawableAlpha(
                255, LockscreenStackAodTransitionPolicy.BLUR_RELEASE_DRAW_ALPHA));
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
                0.05f,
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
                0.20f,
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
        long duration = LockscreenStackAodTransitionPolicy.WAKE_FADE_DURATION_MILLIS;
        float start = LockscreenStackAodTransitionPolicy.computeWakeFadeMultiplier(
                0.0f, 0L, duration);
        assertEquals(LockscreenStackAodTransitionPolicy.WAKE_START_ALPHA, start, 0.0001f);
        float early = LockscreenStackAodTransitionPolicy.computeWakeFadeMultiplier(
                0.0f, duration / 4L, duration);
        float mid = LockscreenStackAodTransitionPolicy.computeWakeFadeMultiplier(
                0.0f, duration / 2L, duration);
        float end = LockscreenStackAodTransitionPolicy.computeWakeFadeMultiplier(
                0.0f, duration, duration);
        assertTrue(early > start && early < 0.25f);
        assertTrue(mid > 0.45f && mid < 0.56f);
        assertEquals(1.0f, end, 0.0001f);
        assertEquals(128, LockscreenStackAodTransitionPolicy.resolveFrostedDrawableAlpha(255, 0.5f));
    }
}
