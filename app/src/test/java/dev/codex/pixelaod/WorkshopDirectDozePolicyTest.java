package dev.codex.pixelaod;

import android.view.Display;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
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
        assertTrue(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, true, 2001, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressMaskOffForRealAod(
                true, true, true, 2003, false, true, false));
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
        assertTrue(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, true, true, true, 2001, Display.STATE_ON,
                true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipForceOffPulse(
                target, true, true, true, true, true, 2003, Display.STATE_ON,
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
    public void holdsStateOnForEnergySavingChargingScheduledAndAllDayWorkshopAod() {
        // Unplugged energy-saving: hold with bounded safety cap
        assertTrue(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, MODE_ENERGY,
                false, false, 50, false, false, true, false, false, false));
        assertTrue(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE_SUSPEND, true, true, true, MODE_ENERGY,
                false, false, 50, false, false, true, false, false, false));
        assertTrue(WorkshopDirectDozePolicy.shouldUseBoundedHoldSafetyCap(
                MODE_ENERGY, false));

        // Plugged energy-saving with charging hold: continuous uncapped hold
        assertTrue(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE_SUSPEND, true, true, true, MODE_ENERGY,
                true, true, 50, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldUseBoundedHoldSafetyCap(
                MODE_ENERGY, true));

        // Unplugged all-day and scheduled: continuous uncapped hold when battery >= 10%
        assertTrue(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, MODE_ALL_DAY,
                false, false, 10, false, false, true, false, false, false));
        assertTrue(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE_SUSPEND, true, true, true, MODE_SCHEDULED,
                false, false, -1, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldUseBoundedHoldSafetyCap(
                MODE_ALL_DAY, false));
        assertFalse(WorkshopDirectDozePolicy.shouldUseBoundedHoldSafetyCap(
                MODE_SCHEDULED, false));

        // Low battery (<10%) while unplugged blocks hold; plugged allows hold
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, MODE_ALL_DAY,
                false, false, 9, false, false, true, false, false, false));
        assertTrue(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, MODE_ALL_DAY,
                true, false, 9, false, false, true, false, false, false));

        // Safety gates block hold
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_OFF, true, true, true, MODE_ENERGY,
                false, false, 50, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_ON, true, true, true, MODE_ENERGY,
                false, false, 50, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_UNKNOWN, true, true, true, MODE_ENERGY,
                false, false, 50, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, false, MODE_ALL_DAY,
                false, false, 50, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, "native-unspecified",
                false, false, 50, false, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, MODE_ALL_DAY,
                false, false, 50, true, false, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, MODE_ALL_DAY,
                false, false, 50, false, true, true, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, MODE_SCHEDULED,
                false, false, 50, false, false, false, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, MODE_ALL_DAY,
                false, false, 50, false, false, true, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, MODE_ALL_DAY,
                false, false, 50, false, false, true, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldStateOnForWorkshopAod(
                Display.STATE_DOZE, true, true, true, MODE_ALL_DAY,
                false, false, 50, false, false, true, false, false, true));
    }

    @Test
    public void keepsStateOnAcrossVendorOffOnlyForChargingBriefOrContinuousNotifyHidePulse() {
        long pulseAt = 50_000L;
        assertTrue(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, true, true, true, MODE_ENERGY,
                true, true, 50, false, false, true, false, 0L, pulseAt));
        assertTrue(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, false, true, true, MODE_ALL_DAY,
                false, false, 50, false, false, true, false, pulseAt, pulseAt + 10L));
        assertTrue(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, false, true, true, MODE_SCHEDULED,
                false, false, 50, false, false, true, false, pulseAt, pulseAt + 1_499L));
        assertFalse(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, false, true, true, MODE_ALL_DAY,
                false, false, 50, false, false, true, false, 0L, pulseAt));
        assertFalse(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, false, true, true, MODE_ALL_DAY,
                false, false, 50, false, false, true, false, pulseAt, pulseAt + 1_500L));
        assertFalse(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, false, true, true, MODE_ALL_DAY,
                false, false, 50, false, true, true, false, pulseAt, pulseAt + 10L));
        assertFalse(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, false, true, true, MODE_ALL_DAY,
                false, false, 8, false, false, true, false, pulseAt, pulseAt + 10L));
        assertFalse(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                false, true, true, true, MODE_ENERGY,
                true, true, 50, false, false, true, false, 0L, pulseAt));
        assertFalse(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, false, true, true, MODE_ENERGY,
                false, false, 50, false, false, true, false, pulseAt, pulseAt + 10L));
        assertFalse(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, true, true, true, MODE_ENERGY,
                true, true, 50, false, true, true, false, 0L, pulseAt));
        assertFalse(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, true, true, true, MODE_SCHEDULED,
                false, false, 50, false, false, false, false, pulseAt, pulseAt + 10L));
        assertFalse(WorkshopDirectDozePolicy.shouldKeepStateOnInsteadOfVendorOff(
                true, true, true, true, MODE_ENERGY,
                false, false, 8, false, false, true, false, 0L, pulseAt));
        assertTrue(WorkshopDirectDozePolicy.shouldTreatNotifyHideAsNonTerminalContinuousPulse(
                MODE_ALL_DAY, false, 50, false, false, true, false));
        assertTrue(WorkshopDirectDozePolicy.shouldTreatNotifyHideAsNonTerminalContinuousPulse(
                MODE_SCHEDULED, false, 50, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldTreatNotifyHideAsNonTerminalContinuousPulse(
                MODE_ENERGY, false, 50, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldTreatNotifyHideAsNonTerminalContinuousPulse(
                MODE_ALL_DAY, false, 8, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldTreatNotifyHideAsNonTerminalContinuousPulse(
                MODE_ALL_DAY, false, 50, false, true, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldTreatNotifyHideAsNonTerminalContinuousPulse(
                MODE_SCHEDULED, false, 50, false, false, false, false));
        assertEquals(Display.STATE_OFF, WorkshopDirectDozePolicy.releaseStateForContinuousHoldExit(
                false, false, false, Display.STATE_DOZE_SUSPEND));
        assertEquals(Display.STATE_OFF, WorkshopDirectDozePolicy.releaseStateForContinuousHoldExit(
                true, true, false, Display.STATE_DOZE_SUSPEND));
        assertEquals(Display.STATE_OFF, WorkshopDirectDozePolicy.releaseStateForContinuousHoldExit(
                true, false, true, Display.STATE_DOZE_SUSPEND));
        assertEquals(Display.STATE_DOZE, WorkshopDirectDozePolicy.releaseStateForContinuousHoldExit(
                true, false, false, Display.STATE_DOZE));
        assertEquals(Display.STATE_DOZE_SUSPEND, WorkshopDirectDozePolicy.releaseStateForContinuousHoldExit(
                true, false, false, Display.STATE_UNKNOWN));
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

    @Test
    public void skipsOnToDozeSuspendTransitOnlyWhileHoldingStateOnNonInteractive() {
        String transit = WorkshopDirectDozePolicy.ON_TO_DOZE_SUSPEND_TRANSIT_REASON;
        assertTrue(WorkshopDirectDozePolicy.shouldSkipOnToDozeSuspendTransit(transit, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipOnToDozeSuspendTransit(transit, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipOnToDozeSuspendTransit(transit, true, true));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipOnToDozeSuspendTransit(OTHER_REASON, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipOnToDozeSuspendTransit(null, true, false));
    }

    @Test
    public void dropsStaleLowPowerDozeWithinShortWindowAfterTerminalOff() {
        long offAt = 10_000L;
        assertTrue(WorkshopDirectDozePolicy.shouldDropStaleDozeAfterTerminalOff(
                Display.STATE_DOZE, offAt, offAt + 16L, false, false));
        assertTrue(WorkshopDirectDozePolicy.shouldDropStaleDozeAfterTerminalOff(
                Display.STATE_DOZE_SUSPEND, offAt, offAt + 599L, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldDropStaleDozeAfterTerminalOff(
                Display.STATE_DOZE, offAt, offAt + 600L, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldDropStaleDozeAfterTerminalOff(
                Display.STATE_DOZE, offAt, offAt + 16L, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldDropStaleDozeAfterTerminalOff(
                Display.STATE_DOZE, offAt, offAt + 16L, false, true));
        assertFalse(WorkshopDirectDozePolicy.shouldDropStaleDozeAfterTerminalOff(
                Display.STATE_DOZE, 0L, offAt + 16L, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldDropStaleDozeAfterTerminalOff(
                Display.STATE_OFF, offAt, offAt + 16L, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldDropStaleDozeAfterTerminalOff(
                Display.STATE_ON, offAt, offAt + 16L, false, false));
    }

    @Test
    public void skipsFpFadeOutOffRequestOnlyDuringContinuousActiveWorkshopHold() {
        String fpFadeOut = WorkshopDirectDozePolicy.FP_FADEOUT_REASON;
        assertTrue(WorkshopDirectDozePolicy.shouldSkipFpFadeOutOffRequest(
                fpFadeOut, Display.STATE_OFF, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipFpFadeOutOffRequest(
                fpFadeOut, Display.STATE_OFF, true, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipFpFadeOutOffRequest(
                fpFadeOut, Display.STATE_DOZE, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipFpFadeOutOffRequest(
                fpFadeOut, Display.STATE_OFF, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipFpFadeOutOffRequest(
                fpFadeOut, Display.STATE_OFF, true, false, true));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipFpFadeOutOffRequest(
                OTHER_REASON, Display.STATE_OFF, true, false, false));
    }

    @Test
    public void treatsWorkshopHoldAsScreenTurnedOffOnlyWhileDreamingNonInteractive() {
        assertTrue(WorkshopDirectDozePolicy.shouldTreatWorkshopStateOnHoldAsScreenTurnedOff(
                true, false, true, false));
        assertTrue(WorkshopDirectDozePolicy.shouldTreatWorkshopStateOnHoldAsScreenTurnedOff(
                false, true, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldTreatWorkshopStateOnHoldAsScreenTurnedOff(
                false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldTreatWorkshopStateOnHoldAsScreenTurnedOff(
                true, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldTreatWorkshopStateOnHoldAsScreenTurnedOff(
                true, true, true, true));
    }

    @Test
    public void skipsSmtFpHideWhenMaskSuppressedNonInteractiveAndNotBlocked() {
        assertTrue(WorkshopDirectDozePolicy.shouldSkipSmtFpHide(true, true, false, false, false));
        assertTrue(WorkshopDirectDozePolicy.shouldSkipSmtFpHide(true, true, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipSmtFpHide(false, true, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipSmtFpHide(true, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipSmtFpHide(true, true, true, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipSmtFpHide(true, true, true, false, true));
    }

    @Test
    public void usesPanoramicHardwareChannelOnlyWhenEnabledAndSupported() {
        assertTrue(WorkshopDirectDozePolicy.shouldUsePanoramicHardwareChannel(true, true, true));
        assertFalse(WorkshopDirectDozePolicy.shouldUsePanoramicHardwareChannel(false, true, true));
        assertFalse(WorkshopDirectDozePolicy.shouldUsePanoramicHardwareChannel(true, false, true));
        assertFalse(WorkshopDirectDozePolicy.shouldUsePanoramicHardwareChannel(true, true, false));
    }

    @Test
    public void allowsPanoramicDirectLowPowerDozeOnlyWhenArmedAndEligible() {
        assertTrue(WorkshopDirectDozePolicy.shouldAllowPanoramicDirectLowPowerDoze(
                Display.STATE_DOZE, true, true, true, true, false, false, true, false));
        assertTrue(WorkshopDirectDozePolicy.shouldAllowPanoramicDirectLowPowerDoze(
                Display.STATE_DOZE_SUSPEND, true, true, true, true, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowPanoramicDirectLowPowerDoze(
                Display.STATE_OFF, true, true, true, true, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowPanoramicDirectLowPowerDoze(
                Display.STATE_ON, true, true, true, true, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowPanoramicDirectLowPowerDoze(
                Display.STATE_DOZE, true, true, true, false, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowPanoramicDirectLowPowerDoze(
                Display.STATE_DOZE, true, true, false, true, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowPanoramicDirectLowPowerDoze(
                Display.STATE_DOZE, true, true, true, true, true, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowPanoramicDirectLowPowerDoze(
                Display.STATE_DOZE, true, true, true, true, false, true, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowPanoramicDirectLowPowerDoze(
                Display.STATE_DOZE, true, true, true, true, false, false, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldAllowPanoramicDirectLowPowerDoze(
                Display.STATE_DOZE, true, true, true, true, false, false, true, true));
    }

    @Test
    public void neverDelaysFpUntilDozeForPanoramicToPreserveDirectDisplay() {
        assertFalse(WorkshopDirectDozePolicy.shouldDelayFpUntilDozeForPanoramic(
                true, true, true, 2002, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldDelayFpUntilDozeForPanoramic(
                true, true, true, 2001, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldDelayFpUntilDozeForPanoramic(
                true, true, false, 2002, false, false, true, false));
    }

    @Test
    public void splitsDesktopDimmingBrightnessHoldFromLockscreenDozePreApply() {
        assertTrue(WorkshopDirectDozePolicy.shouldHoldCurrentBrightnessDuringDesktopDimming(
                true, true, true, 2001, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldCurrentBrightnessDuringDesktopDimming(
                true, true, true, 2002, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldCurrentBrightnessDuringDesktopDimming(
                true, true, false, 2001, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldHoldCurrentBrightnessDuringDesktopDimming(
                true, true, true, 2001, true, false, true, false));

        assertTrue(WorkshopDirectDozePolicy.shouldPreApplyDozeBrightnessAtDreamingStart(
                true, true, true, 2002, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldPreApplyDozeBrightnessAtDreamingStart(
                true, true, true, 2001, false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldPreApplyDozeBrightnessAtDreamingStart(
                true, true, false, 2002, false, false, true, false));

        assertEquals(92.0f / 255.0f,
                WorkshopDirectDozePolicy.resolveDesktopDimmingHoldBrightnessFloat(92, 8191.0f),
                1e-5f);
        assertEquals(2048.0f / 8191.0f,
                WorkshopDirectDozePolicy.resolveDesktopDimmingHoldBrightnessFloat(2048, 8191.0f),
                1e-5f);
        assertTrue(Float.isNaN(
                WorkshopDirectDozePolicy.resolveDesktopDimmingHoldBrightnessFloat(-1, 8191.0f)));
    }

    @Test
    public void clampsPreDozeFpBrightnessAlphaOnlyWhileStateOnNonInteractiveAndUntouched() {
        assertTrue(WorkshopDirectDozePolicy.shouldClampFpAlphaDuringPanoramicTransition(
                true, true, true, true, Display.STATE_ON, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldClampFpAlphaDuringPanoramicTransition(
                true, true, true, true, Display.STATE_DOZE, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldClampFpAlphaDuringPanoramicTransition(
                true, true, true, true, Display.STATE_DOZE_SUSPEND, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldClampFpAlphaDuringPanoramicTransition(
                true, true, true, true, Display.STATE_ON, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldClampFpAlphaDuringPanoramicTransition(
                true, true, true, true, Display.STATE_ON, false, true));
        assertFalse(WorkshopDirectDozePolicy.shouldClampFpAlphaDuringPanoramicTransition(
                true, true, false, true, Display.STATE_ON, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldClampFpAlphaDuringPanoramicTransition(
                true, true, true, false, Display.STATE_ON, false, false));

        assertEquals(0.20f,
                WorkshopDirectDozePolicy.clampPreDozeFpBrightnessAlpha(0.80f, 0.20f), 1e-5f);
        assertEquals(0.15f,
                WorkshopDirectDozePolicy.clampPreDozeFpBrightnessAlpha(0.15f, 0.20f), 1e-5f);
        assertEquals(WorkshopDirectDozePolicy.DEFAULT_PRE_DOZE_FP_ALPHA_CAP,
                WorkshopDirectDozePolicy.clampPreDozeFpBrightnessAlpha(0.80f, Float.NaN), 1e-5f);
        assertEquals(WorkshopDirectDozePolicy.MAX_PRE_DOZE_FP_ALPHA_CAP,
                WorkshopDirectDozePolicy.clampPreDozeFpBrightnessAlpha(0.90f, 0.70f), 1e-5f);
        assertEquals(WorkshopDirectDozePolicy.MIN_PRE_DOZE_FP_ALPHA_CAP,
                WorkshopDirectDozePolicy.clampPreDozeFpBrightnessAlpha(0.80f, 0.02f), 1e-5f);
    }

    @Test
    public void shortensPanoramicSmtHoldAndForceOffDelayOnlyWhenEligible() {
        assertEquals(WorkshopDirectDozePolicy.PANORAMIC_SMT_HOLD_LOCKSCREEN_MILLIS,
                WorkshopDirectDozePolicy.resolvePanoramicSmtHoldDurationMillis(
                        1200, false, true, true, true, 2002, false, true, false));
        assertEquals(WorkshopDirectDozePolicy.PANORAMIC_SMT_HOLD_DESKTOP_MILLIS,
                WorkshopDirectDozePolicy.resolvePanoramicSmtHoldDurationMillis(
                        1700, false, true, true, true, 2001, false, true, false));
        assertEquals(180, WorkshopDirectDozePolicy.resolvePanoramicSmtHoldDurationMillis(
                180, false, true, true, true, 2002, false, true, false));
        assertEquals(1200, WorkshopDirectDozePolicy.resolvePanoramicSmtHoldDurationMillis(
                1200, true, true, true, true, 2002, false, true, false));
        assertEquals(1200, WorkshopDirectDozePolicy.resolvePanoramicSmtHoldDurationMillis(
                1200, false, true, true, false, 2002, false, true, false));
        assertEquals(1200, WorkshopDirectDozePolicy.resolvePanoramicSmtHoldDurationMillis(
                1200, false, true, true, true, 1001, false, true, false));

        assertEquals(WorkshopDirectDozePolicy.PANORAMIC_FORCE_OFF_DELAY_MILLIS,
                WorkshopDirectDozePolicy.resolvePanoramicForceOffDelayMillis(
                        300L, true, true, true, true, 2002, false, false));
        assertEquals(30L, WorkshopDirectDozePolicy.resolvePanoramicForceOffDelayMillis(
                30L, true, true, true, true, 2002, false, false));
        assertEquals(300L, WorkshopDirectDozePolicy.resolvePanoramicForceOffDelayMillis(
                300L, true, true, false, true, 2002, false, false));
        assertEquals(300L, WorkshopDirectDozePolicy.resolvePanoramicForceOffDelayMillis(
                300L, true, true, true, false, 2002, false, false));
    }

    @Test
    public void snapsInitialPanoramicDozeBrightnessToDiscreteDozeBuckets() {
        assertEquals(72, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 92, 8191.0f));
        assertEquals(72, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 72, 8191.0f));
        assertEquals(72, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 56, 8191.0f));
        assertEquals(32, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 32, 8191.0f));
        assertEquals(32, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 25, 8191.0f));
        assertEquals(32, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 16, 8191.0f));
        assertEquals(32, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 1, 8191.0f));
        assertEquals(32, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, true, 92, 8191.0f));
        assertEquals(32, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, true, 16, 8191.0f));
        assertEquals(72, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 2788, 8191.0f));
        assertEquals(72, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 1830, 8191.0f));
        assertEquals(32, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 800, 8191.0f));
        assertEquals(32, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, 400, 8191.0f));
        assertEquals(32, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, true, 500, 8191.0f));
        assertEquals(72, WorkshopDirectDozePolicy.resolveInitialPanoramicDozeBrightnessLevel(
                32, 72, false, -1, 8191.0f));
    }

    @Test
    public void suppressesLockscreenStackOnlyDuringNonInteractiveAod() {
        assertTrue(WorkshopDirectDozePolicy.shouldSuppressLockscreenStackInAod(
                true, true, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressLockscreenStackInAod(
                true, true, true, true));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressLockscreenStackInAod(
                true, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressLockscreenStackInAod(
                false, true, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldSuppressLockscreenStackInAod(
                true, false, true, false));
    }

    @Test
    public void armsEarlyNonLockscreenAodOnlyOn2001ForceOffRace() {
        assertTrue(WorkshopDirectDozePolicy.shouldArmEarlyNonLockscreenAodOnForceOffRace(
                WorkshopDirectDozePolicy.MASK_OFF_IN_ANIM_END_REASON,
                true, true, true, true, false,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                Display.STATE_ON, true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldArmEarlyNonLockscreenAodOnForceOffRace(
                WorkshopDirectDozePolicy.MASK_OFF_IN_ANIM_END_REASON,
                true, true, true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                Display.STATE_ON, true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldArmEarlyNonLockscreenAodOnForceOffRace(
                WorkshopDirectDozePolicy.MASK_OFF_IN_ANIM_END_REASON,
                true, true, true, true, false,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING,
                Display.STATE_ON, true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldArmEarlyNonLockscreenAodOnForceOffRace(
                WorkshopDirectDozePolicy.MASK_OFF_IN_ANIM_END_REASON,
                true, true, true, true, false,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                Display.STATE_ON, true, true, false, true, false, false));
    }

    @Test
    public void keepsStockDreamingFpDelayFor2001DirectDoze() {
        assertFalse(WorkshopDirectDozePolicy.shouldZeroDreamingFpDelay(
                500, true, true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldZeroDreamingFpDelay(
                0, true, true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldZeroDreamingFpDelay(
                500, true, true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING,
                false, false, true, false));
    }

    @Test
    public void clampsStaleHighAodFpAlphaDuringWakeWindowOnly() {
        assertTrue(WorkshopDirectDozePolicy.shouldClampStaleWakeFpAlpha(
                true, 20L, false, 0.8f, 0.301f));
        assertTrue(WorkshopDirectDozePolicy.shouldClampStaleWakeFpAlpha(
                false, 120L, false, 0.8f, 0.301f));
        assertFalse(WorkshopDirectDozePolicy.shouldClampStaleWakeFpAlpha(
                false, 900L, false, 0.8f, 0.301f));
        assertFalse(WorkshopDirectDozePolicy.shouldClampStaleWakeFpAlpha(
                false, 120L, true, 0.8f, 0.301f));
        assertFalse(WorkshopDirectDozePolicy.shouldClampStaleWakeFpAlpha(
                false, 120L, false, 0.301f, 0.301f));
        assertFalse(WorkshopDirectDozePolicy.shouldClampStaleWakeFpAlpha(
                false, 120L, false, 0.8f, 0.85f));
    }

    @Test
    public void adaptsPanoramicDozeBrightnessAcrossAmbientLuxAndOutdoorCap() {
        assertEquals(6.0f / 1.6f,
                WorkshopDirectDozePolicy.resolvePanoramicTargetNitForLux(0.0f, null), 0.01f);
        assertEquals(76.0f / 1.6f,
                WorkshopDirectDozePolicy.resolvePanoramicTargetNitForLux(500.0f, null), 0.01f);
        assertEquals(323.0f / 1.6f,
                WorkshopDirectDozePolicy.resolvePanoramicTargetNitForLux(12935.0f, null), 0.01f);
        assertTrue(Float.isNaN(
                WorkshopDirectDozePolicy.resolvePanoramicTargetNitForLux(-1.0f, null)));

        // Bright sunlight with live lux: adapts above 72 (50 nit) up to hardware backlight level.
        assertEquals(168, WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                31, 72, false, 12935.0f, 168, 225, 8191.0f));
        // Never exceeds pre-sleep screen brightness on initial entry.
        assertEquals(120, WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                31, 72, false, 12935.0f, 168, 120, 8191.0f));
        // Live ambient lux updates during AOD can brighten when moving from a dark room to sunlight.
        assertEquals(168, WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                31, 72, false, 12935.0f, 168, 20, 8191.0f, false));
        // Before first lux sample arrives in bright sunlight (225/255), estimate proportionally.
        assertEquals(146, WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                31, 72, false, Float.NaN, -1, 225, 8191.0f));
        // Dark room stays at low level (even when rank-0 lux maps to backlight level 3).
        assertEquals(31, WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                31, 72, true, Float.NaN, -1, 225, 8191.0f));
        assertEquals(31, WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                31, 72, true, 1.45f, 3, 68, 8191.0f));
        assertEquals(31, WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                31, 72, false, 1.45f, 3, 25, 8191.0f));
        // Transient <25 lux under-display Fusion ALS dips during lit-room screen-off never plunge to 3.
        assertEquals(72, WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                31, 72, false, 1.98f, 3, 73, 8191.0f));
        assertEquals(68, WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                31, 72, false, 22.58f, 3, 68, 8191.0f));
        assertEquals(59, WorkshopDirectDozePolicy.resolveAdaptivePanoramicDozeBrightnessLevel(
                31, 72, false, 0.0f, 3, 59, 8191.0f, false));

        assertTrue(WorkshopDirectDozePolicy.shouldApplyAdaptiveDozeBrightnessUpdate(-1, 72));
        assertFalse(WorkshopDirectDozePolicy.shouldApplyAdaptiveDozeBrightnessUpdate(72, 74));
        assertTrue(WorkshopDirectDozePolicy.shouldApplyAdaptiveDozeBrightnessUpdate(72, 75));
    }

    @Test
    public void guardsAodBiometricTouchWakeAcrossPressAndReleaseSettleWindow() {
        assertFalse(WorkshopDirectDozePolicy.isAodBiometricTouchWakeGuarded(
                false, true, true, 0L, 1000L));
        assertTrue(WorkshopDirectDozePolicy.isAodBiometricTouchWakeGuarded(
                true, true, false, 0L, 1000L));
        assertTrue(WorkshopDirectDozePolicy.isAodBiometricTouchWakeGuarded(
                true, false, true, 0L, 1000L));
        assertTrue(WorkshopDirectDozePolicy.isAodBiometricTouchWakeGuarded(
                true, false, false, 1000L, 1200L));
        assertTrue(WorkshopDirectDozePolicy.isAodBiometricTouchWakeGuarded(
                true, false, false, 1000L, 1899L));
        assertFalse(WorkshopDirectDozePolicy.isAodBiometricTouchWakeGuarded(
                true, false, false, 1000L, 1900L));
    }

    @Test
    public void reconcilesStaleWorkshopFpTouchAgainstVendorStateAndSafetyTimeout() {
        assertFalse(WorkshopDirectDozePolicy.isWorkshopFpTouchEffectivelyDown(
                false, 1000L, Boolean.TRUE, 1050L));
        // Fresh FP press stays guarded during brief vendor-state propagation grace window.
        assertTrue(WorkshopDirectDozePolicy.isWorkshopFpTouchEffectivelyDown(
                true, 1000L, Boolean.FALSE, 1000L));
        assertTrue(WorkshopDirectDozePolicy.isWorkshopFpTouchEffectivelyDown(
                true, 1000L, Boolean.FALSE, 1149L));
        // Once past grace window, vendor isTouchDownNow=false clears dropped onFpTouch(false).
        assertFalse(WorkshopDirectDozePolicy.isWorkshopFpTouchEffectivelyDown(
                true, 1000L, Boolean.FALSE, 1150L));
        // Genuine held press remains active until max safety cap.
        assertTrue(WorkshopDirectDozePolicy.isWorkshopFpTouchEffectivelyDown(
                true, 1000L, Boolean.TRUE, 2500L));
        assertTrue(WorkshopDirectDozePolicy.isWorkshopFpTouchEffectivelyDown(
                true, 1000L, null, 4999L));
        assertFalse(WorkshopDirectDozePolicy.isWorkshopFpTouchEffectivelyDown(
                true, 1000L, Boolean.TRUE, 5000L));
        assertFalse(WorkshopDirectDozePolicy.isWorkshopFpTouchEffectivelyDown(
                true, 1000L, null, 5000L));
    }

    @Test
    public void forcesOpaqueBackgroundMaskOnlyFor2001DesktopDimmingEnd() {
        assertTrue(WorkshopDirectDozePolicy.shouldForceOpaqueBackgroundMaskOn2001DimmingEnd(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                false, false, true, false));
        // Never force on 2002 lockscreen sleep (wallpaper dim animation owns background).
        assertFalse(WorkshopDirectDozePolicy.shouldForceOpaqueBackgroundMaskOn2001DimmingEnd(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING,
                false, false, true, false));
        // Never force when interactive, module disabled, mask not suppressed, or ambient denied.
        assertFalse(WorkshopDirectDozePolicy.shouldForceOpaqueBackgroundMaskOn2001DimmingEnd(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                true, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldForceOpaqueBackgroundMaskOn2001DimmingEnd(
                false, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldForceOpaqueBackgroundMaskOn2001DimmingEnd(
                true, true, false,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                false, false, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldForceOpaqueBackgroundMaskOn2001DimmingEnd(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                false, true, true, false));
        assertFalse(WorkshopDirectDozePolicy.shouldForceOpaqueBackgroundMaskOn2001DimmingEnd(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL,
                false, false, true, true));
    }

    @Test
    public void skipsRedundantPanoramicRearmExceptAfterStockStyleSync() {
        assertFalse(WorkshopDirectDozePolicy.shouldSkipRedundantPanoramicChannelRearm(
                false, "going-to-sleep"));
        assertTrue(WorkshopDirectDozePolicy.shouldSkipRedundantPanoramicChannelRearm(
                true, "going-to-sleep"));
        assertTrue(WorkshopDirectDozePolicy.shouldSkipRedundantPanoramicChannelRearm(
                true, "mask-off-suppressed"));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipRedundantPanoramicChannelRearm(
                true, WorkshopDirectDozePolicy.PANORAMIC_REARM_AFTER_STOCK_SYNC_REASON));
    }

    @Test
    public void skipsRedundantSleepNotificationPollWhenListenerSyncedOrCacheFresh() {
        assertFalse(WorkshopDirectDozePolicy.shouldSkipRedundantSleepNotificationPoll(
                false, true, 1000L, 1200L));
        // When listener is synced and cache is populated, defer even after 1500ms.
        assertTrue(WorkshopDirectDozePolicy.shouldSkipRedundantSleepNotificationPoll(
                true, true, 1000L, 90_000L));
        // When listener is not yet synced, fall back to fresh-cache window.
        assertFalse(WorkshopDirectDozePolicy.shouldSkipRedundantSleepNotificationPoll(
                true, false, 0L, 1200L));
        assertTrue(WorkshopDirectDozePolicy.shouldSkipRedundantSleepNotificationPoll(
                true, false, 1000L, 2499L));
        assertFalse(WorkshopDirectDozePolicy.shouldSkipRedundantSleepNotificationPoll(
                true, false, 1000L, 2500L));
    }

    @Test
    public void defers2001MaskAnimStartOnlyOnceForUnshownDesktopWindow() {
        assertTrue(WorkshopDirectDozePolicy.shouldDefer2001MaskAnimStartUntilFirstFrame(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL, 1,
                false, false, false, true, false, false));
        // Never defer twice in the same session (replayed call must run immediately).
        assertFalse(WorkshopDirectDozePolicy.shouldDefer2001MaskAnimStartUntilFirstFrame(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL, 1,
                false, false, false, true, false, true));
        // Never defer when window is already shown, or for 2002 lockscreen, or non-dimming type.
        assertFalse(WorkshopDirectDozePolicy.shouldDefer2001MaskAnimStartUntilFirstFrame(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL, 1,
                true, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldDefer2001MaskAnimStartUntilFirstFrame(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING, 1,
                false, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldDefer2001MaskAnimStartUntilFirstFrame(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL, 0,
                false, false, false, true, false, false));
        assertFalse(WorkshopDirectDozePolicy.shouldDefer2001MaskAnimStartUntilFirstFrame(
                true, true, true,
                WorkshopDirectDozePolicy.PROCESS_TYPE_WORKSHOP_NORMAL, 1,
                false, true, false, true, false, false));
    }
}
