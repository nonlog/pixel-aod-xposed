package dev.codex.pixelaod;

import android.view.Display;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WorkshopDirectDozePolicyTest {
    @Test
    public void suppressesMaskOnlyForAllowedWorkshopProcessType() {
        assertTrue(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING,
                false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                false, true, 2002, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, false, 2002, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, 1001, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, 2001, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, 5001, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, -1, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, 2002, true, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, 2002, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, 2002, false, true, true));
    }

    @Test
    public void skipsForceOffPulseOnlyOnceForWorkshopOnDisplayDreaming() {
        String target = WorkshopDirectDozePolicy.MASK_OFF_IN_ANIM_END_REASON;
        assertTrue(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, 2002, Display.STATE_ON, true, false, false, true, false,
                false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                WorkshopDirectDozePolicy.FALLBACK_REPLAY_REASON,
                true, true, 2002, Display.STATE_ON, true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                "startAodMaskAnim",
                true, true, 2002, Display.STATE_ON, true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                null, true, true, 2002, Display.STATE_ON, true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, 2002, Display.STATE_OFF, true, false, false, true, false,
                false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, 2002, Display.STATE_DOZE, true, false, false, true, false,
                false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, 2002, Display.STATE_ON, false, false, false, true, false,
                false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, 2002, Display.STATE_ON, true, true, false, true, false,
                false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, 2002, Display.STATE_ON, true, false, true, true, false,
                false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, 2002, Display.STATE_ON, true, false, false, false, false,
                false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, 2002, Display.STATE_ON, true, false, false, true, true,
                false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, 2002, Display.STATE_ON, true, false, false, true, false,
                true));
    }

    @Test
    public void replaysFallbackOnlyWhenStillPendingNonInteractiveAndOn() {
        assertTrue(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, false, Display.STATE_ON));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                false, false, Display.STATE_ON));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, true, Display.STATE_ON));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, false, Display.STATE_DOZE));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, false, Display.STATE_DOZE_SUSPEND));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, false, Display.STATE_OFF));
    }
}
