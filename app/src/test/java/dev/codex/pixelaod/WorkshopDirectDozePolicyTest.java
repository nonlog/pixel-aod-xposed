package dev.codex.pixelaod;

import android.view.Display;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WorkshopDirectDozePolicyTest {
    private static final String MODE_ENERGY = PowerSavingAodPolicy.ENERGY_SAVING_MODE;
    private static final String MODE_ALL_DAY = "all-day";
    private static final String MODE_SCHEDULED = "scheduled";
    private static final String OTHER_REASON = "startAodMaskAnim";

    @Test
    public void suppressesMaskOnlyForAllowedWorkshopProcessTypeWithPairedHook() {
        assertTrue(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, true, 2002, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, false, 2002, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                false, true, true, 2002, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, false, true, 2002, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, true, 1001, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, true, 2001, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, true, 5001, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, true, 2002, true, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, true, 2002, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, true, 2002, false, true, true));
    }

    @Test
    public void skipsForceOffPulseOnlyWhenSessionMaskSuppressedAndPixelReady() {
        String target = WorkshopDirectDozePolicy.MASK_OFF_IN_ANIM_END_REASON;
        assertTrue(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, true, true, true, 2002, Display.STATE_ON,
                true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, false, true, true, 2002, Display.STATE_ON,
                true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, true, false, true, 2002, Display.STATE_ON,
                true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, true, true, false, 2002, Display.STATE_ON,
                true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                WorkshopDirectDozePolicy.FALLBACK_REPLAY_REASON,
                true, true, true, true, true, 2002, Display.STATE_ON,
                true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                OTHER_REASON, true, true, true, true, true, 2002, Display.STATE_ON,
                true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                null, true, true, true, true, true, 2002, Display.STATE_ON,
                true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, true, true, true, 2002, Display.STATE_OFF,
                true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, true, true, true, 2002, Display.STATE_ON,
                false, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, true, true, true, 2002, Display.STATE_ON,
                true, true, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, true, true, true, 2002, Display.STATE_ON,
                true, false, true, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, true, true, true, 2002, Display.STATE_ON,
                true, false, false, true, false, true));
    }

    @Test
    public void replaysFallbackOnlyWhenPendingNotHeldOnAndStillOn() {
        assertTrue(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, false, false, Display.STATE_ON));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, true, false, Display.STATE_ON));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                false, false, false, Display.STATE_ON));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, false, true, Display.STATE_ON));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, false, false, Display.STATE_DOZE));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, false, false, Display.STATE_DOZE_SUSPEND));
        assertFalse(WorkshopDirectDozePolicy.shouldReplayForceOffFallback(
                true, false, false, Display.STATE_OFF));
    }

    @Test
    public void disablesLegacyEntryOffSkipWhenWorkshopSessionOwnsHandoff() {
        assertTrue(WorkshopDirectDozePolicy.shouldAllowLegacyEntryPanelOffSkip(false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowLegacyEntryPanelOffSkip(true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowLegacyEntryPanelOffSkip(false, true));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowLegacyEntryPanelOffSkip(true, true));
    }

    @Test
    public void holdsStateOnOnlyForBoundedEnergySavingWorkshopSession() {
        assertTrue(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, true, MODE_ENERGY,
                false, false, false, true, false, false, false));
        assertTrue(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE_SUSPEND, true, true, true, MODE_ENERGY,
                false, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_OFF, true, true, true, MODE_ENERGY,
                false, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_ON, true, true, true, MODE_ENERGY,
                false, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_UNKNOWN, true, true, true, MODE_ENERGY,
                false, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, true, MODE_ALL_DAY,
                false, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, true, MODE_SCHEDULED,
                false, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, true, MODE_ENERGY,
                true, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, false, MODE_ENERGY,
                false, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, true, MODE_ENERGY,
                false, true, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, true, MODE_ENERGY,
                false, false, true, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, true, MODE_ENERGY,
                false, false, false, false, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, true, MODE_ENERGY,
                false, false, false, true, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, true, MODE_ENERGY,
                false, false, false, true, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForEnergySavingAod(
                Display.STATE_DOZE, true, true, true, MODE_ENERGY,
                false, false, false, true, false, false, true));
    }

    @Test
    public void releasesHoldOnSafetyTimeoutOnlyWhenHeldNonInteractiveAndLowPowerTargetKnown() {
        assertTrue(WorkshopDirectDozePolicy.shouldReleaseStateOnHoldOnTimeout(
                true, false, Display.STATE_DOZE));
        assertTrue(WorkshopDirectDozePolicy.shouldReleaseStateOnHoldOnTimeout(
                true, false, Display.STATE_DOZE_SUSPEND));
        assertFalse(WorkshopDirectDozePolicy.shouldReleaseStateOnHoldOnTimeout(
                false, false, Display.STATE_DOZE_SUSPEND));
        assertFalse(WorkshopDirectDozePolicy.shouldReleaseStateOnHoldOnTimeout(
                true, true, Display.STATE_DOZE_SUSPEND));
        assertFalse(WorkshopDirectDozePolicy.shouldReleaseStateOnHoldOnTimeout(
                true, false, Display.STATE_OFF));
        assertFalse(WorkshopDirectDozePolicy.shouldReleaseStateOnHoldOnTimeout(
                true, false, Display.STATE_UNKNOWN));
    }
}
