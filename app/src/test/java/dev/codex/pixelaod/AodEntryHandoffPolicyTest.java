package dev.codex.pixelaod;

import dev.codex.pixelaod.PixelClockPresentationModel.Scene;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AodEntryHandoffPolicyTest {
    @Test
    public void preparesOnlyForAnAllowedLockscreenSleep() {
        assertTrue(AodEntryHandoffPolicy.shouldPrepareEarlyEntry(
                true, true, true, false, false, true, true, true));
        for (int blocked = 0; blocked < 8; blocked++) {
            boolean interactiveOrNear = blocked == 3 || blocked == 4;
            boolean[] in = {true, true, true, false, false, true, true, true};
            in[blocked] = interactiveOrNear;
            assertFalse("gate " + blocked, AodEntryHandoffPolicy.shouldPrepareEarlyEntry(
                    in[0], in[1], in[2], in[3], in[4], in[5], in[6], in[7]));
        }
    }

    @Test
    public void entrySceneFollowsTheLockscreenThenTheContent() {
        assertEquals(Scene.LARGE, AodEntryHandoffPolicy.entryScene(Scene.LARGE, true));
        assertEquals(Scene.SMALL, AodEntryHandoffPolicy.entryScene(Scene.SMALL, false));
        assertEquals(Scene.SMALL, AodEntryHandoffPolicy.entryScene(null, true));
        assertEquals(Scene.LARGE, AodEntryHandoffPolicy.entryScene(null, false));
    }

    @Test
    public void earlyEntryExpires() {
        long start = 1_000L;
        assertFalse(AodEntryHandoffPolicy.isEarlyEntryActive(0L, start));
        assertTrue(AodEntryHandoffPolicy.isEarlyEntryActive(start, start));
        assertTrue(AodEntryHandoffPolicy.isEarlyEntryActive(start,
                start + AodEntryHandoffPolicy.EARLY_ENTRY_TIMEOUT_MILLIS - 1L));
        assertFalse(AodEntryHandoffPolicy.isEarlyEntryActive(start,
                start + AodEntryHandoffPolicy.EARLY_ENTRY_TIMEOUT_MILLIS));
    }

    @Test
    public void vendorSyncCannotSnapTheRunningMorph() {
        assertTrue(AodEntryHandoffPolicy.isEntryMorphRunning(1_000L, 1_490L, 550L));
        assertFalse(AodEntryHandoffPolicy.isEntryMorphRunning(1_000L, 1_551L, 550L));
        assertFalse(AodEntryHandoffPolicy.isEntryMorphRunning(0L, 1_490L, 550L));
    }

    @Test
    public void skipsOnlyOnePanelOffFromAnOnDisplay() {
        assertTrue(AodEntryHandoffPolicy.shouldSkipPanelOff(true, true, false));
        assertFalse(AodEntryHandoffPolicy.shouldSkipPanelOff(true, true, true));
        assertFalse(AodEntryHandoffPolicy.shouldSkipPanelOff(true, false, false));
        assertFalse(AodEntryHandoffPolicy.shouldSkipPanelOff(false, true, false));
        assertTrue(AodEntryHandoffPolicy.shouldReplayPanelOff(true, false));
        assertFalse(AodEntryHandoffPolicy.shouldReplayPanelOff(false, false));
        assertFalse(AodEntryHandoffPolicy.shouldReplayPanelOff(true, true));
    }
}
