package dev.codex.pixelaod;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LockscreenStackAodTransitionPolicyTest {

    @Test
    public void runsOneFrameBlurReleaseOnlyFromVisibleLockscreen() {
        assertTrue(LockscreenStackAodTransitionPolicy.shouldRunBlurReleaseFrameOnSleep(
                true, true, true, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldRunBlurReleaseFrameOnSleep(
                true, true, false, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldRunBlurReleaseFrameOnSleep(
                true, true, true, false));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldRunBlurReleaseFrameOnSleep(
                false, true, true, true));

        assertTrue(LockscreenStackAodTransitionPolicy.shouldHideImmediatelyOnSleep(
                true, true, false, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldHideImmediatelyOnSleep(
                true, true, true, false));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldHideImmediatelyOnSleep(
                true, true, true, true));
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
                LockscreenStackAodTransitionPolicy.Mode.SLEEP_BLUR_RELEASE, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldHoldOnWakeStart(
                LockscreenStackAodTransitionPolicy.Mode.SLEEP_BLUR_RELEASE, false));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldHoldOnWakeStart(
                LockscreenStackAodTransitionPolicy.Mode.IDLE, false));
    }

    @Test
    public void blocksExternalVisibilityInSleepBlurReleaseAodHiddenAndWakeHold() {
        assertTrue(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.SLEEP_BLUR_RELEASE, false));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.AOD_HIDDEN, false));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD, false));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_FADING, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.IDLE, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldBlockExternalVisible(
                LockscreenStackAodTransitionPolicy.Mode.IDLE, false));
    }

    @Test
    public void defersWakeRevealWhileBiometricAuthOrFpTouchOrDisplayDozeActive() {
        assertTrue(LockscreenStackAodTransitionPolicy.shouldDeferWakeReveal(true, false, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldDeferWakeReveal(false, true, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldDeferWakeReveal(false, false, false));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldDeferWakeReveal(false, false, true));

        assertFalse(LockscreenStackAodTransitionPolicy.canRevealWakeFromHold(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false, true, false, true, true));
        assertFalse(LockscreenStackAodTransitionPolicy.canRevealWakeFromHold(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false, false, true, true, true));
        assertFalse(LockscreenStackAodTransitionPolicy.canRevealWakeFromHold(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false, false, false, false, true));
        assertFalse(LockscreenStackAodTransitionPolicy.canRevealWakeFromHold(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false, false, false, true, false));
        assertTrue(LockscreenStackAodTransitionPolicy.canRevealWakeFromHold(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false, false, false, true, true));
        assertFalse(LockscreenStackAodTransitionPolicy.canRevealWakeFromHold(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                true, false, false, true, true));
    }

    @Test
    public void triggersWakeRevealOnLeavingAmbientProgressAndBlocksDuringAuthOrDirectGone() {
        assertFalse(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromTransition(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false,
                NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT,
                0.05f,
                "RUNNING",
                false, false, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldScheduleHeadStartFromTransitionStart(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false,
                NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT,
                "STARTED",
                false, false, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldScheduleHeadStartFromTransitionStart(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false,
                NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT,
                "STARTED",
                true, true, false));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromTransition(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false,
                NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT,
                0.20f,
                "RUNNING",
                false, false, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromTransition(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false,
                NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT,
                0.50f,
                "RUNNING",
                true, false, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromTransition(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                true,
                NativeDozeTransitionProgressAdapter.Direction.LEAVING_AMBIENT,
                0.50f,
                "RUNNING",
                false, false, true));
    }

    @Test
    public void wakeSafetyTimeoutNeverFlashesCardsDuringAuthOrDoze() {
        assertFalse(LockscreenStackAodTransitionPolicy.shouldRestoreIdleOnWakeSafetyTimeout(
                false, true, false, true, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldRestoreIdleOnWakeSafetyTimeout(
                false, false, true, true, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldRestoreIdleOnWakeSafetyTimeout(
                false, false, false, false, false));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldRehideToAodOnWakeSafetyTimeout(
                false, false, false, false, false));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldRehideToAodOnWakeSafetyTimeout(
                false, true, true, false, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldRestoreIdleOnWakeSafetyTimeout(
                false, false, false, true, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldRestoreIdleOnWakeSafetyTimeout(
                true, false, false, true, true));
    }

    @Test
    public void usesLongerHeadStartAndProgressGateForOffToLockscreenWake() {
        assertEquals(
                LockscreenStackAodTransitionPolicy.WAKE_WALLPAPER_HEAD_START_MILLIS,
                LockscreenStackAodTransitionPolicy.resolveWakeHeadStartMillis(false));
        assertEquals(
                LockscreenStackAodTransitionPolicy.WAKE_FROM_SCREEN_OFF_HEAD_START_MILLIS,
                LockscreenStackAodTransitionPolicy.resolveWakeHeadStartMillis(true));
        assertEquals(
                LockscreenStackAodTransitionPolicy.WAKE_HOLD_MAX_WAIT_MILLIS,
                LockscreenStackAodTransitionPolicy.resolveWakeHoldMaxWaitMillis(false));
        assertEquals(
                LockscreenStackAodTransitionPolicy.WAKE_FROM_SCREEN_OFF_MAX_WAIT_MILLIS,
                LockscreenStackAodTransitionPolicy.resolveWakeHoldMaxWaitMillis(true));

        assertTrue(LockscreenStackAodTransitionPolicy.isOffToLockscreenTransition(
                "OFF", "LOCKSCREEN"));
        assertFalse(LockscreenStackAodTransitionPolicy.isOffToLockscreenTransition(
                "DOZING", "LOCKSCREEN"));

        // Hold hidden below 0.30f so lockscreen wallpaper/clock leads notifications.
        assertFalse(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromOffToLockscreen(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false, "OFF", "LOCKSCREEN", 0.20f, "RUNNING", false, false, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromOffToLockscreen(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false, "OFF", "LOCKSCREEN", 0.30f, "RUNNING", false, false, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromOffToLockscreen(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false, "OFF", "LOCKSCREEN", 0.0f, "FINISHED", false, false, true));
        // Still blocked when display is not ON or biometric auth is active.
        assertFalse(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromOffToLockscreen(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false, "OFF", "LOCKSCREEN", 0.50f, "RUNNING", false, false, false));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldTriggerWakeRevealFromOffToLockscreen(
                LockscreenStackAodTransitionPolicy.Mode.WAKE_HOLD,
                false, "OFF", "LOCKSCREEN", 0.50f, "RUNNING", true, false, true));
        assertTrue(LockscreenStackAodTransitionPolicy.shouldSuppressWorkshopNotificationFloatUp(
                true, true));
        assertFalse(LockscreenStackAodTransitionPolicy.shouldSuppressWorkshopNotificationFloatUp(
                false, true));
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
