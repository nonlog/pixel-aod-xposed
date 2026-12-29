package dev.codex.pixelaod;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class LockscreenNotificationClearancePolicyTest {
    private static final float H = 2392f;
    private static final float MIN_TOP = 143f;
    private static final float MAX_LIFT = 306f;

    @Test
    public void liftsClockToLeaveGapAboveCard() {
        // Clock 376..574, OOS card starts at 442: lift 172 leaves a 40 px gap.
        assertEquals(-172f, LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                H, 376f, 574f, 442f, 40f, MIN_TOP, MAX_LIFT), 0.01f);
    }

    @Test
    public void zeroGapSitsFlushAgainstCard() {
        assertEquals(-132f, LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                H, 376f, 574f, 442f, 0f, MIN_TOP, MAX_LIFT), 0.01f);
    }

    @Test
    public void doesNothingWhenStockLayoutAlreadyClearsCard() {
        assertEquals(0f, LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                H, 376f, 574f, 800f, 40f, MIN_TOP, MAX_LIFT), 0.01f);
    }

    @Test
    public void neverLiftsAboveStatusBarBand() {
        // Lift 172 would put the clock top at 150; only 7 px are allowed before 143.
        assertEquals(-7f, LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                H, 150f, 574f, 442f, 40f, MIN_TOP, MAX_LIFT), 0.01f);
    }

    @Test
    public void clampsToMaxLift() {
        assertEquals(-306f, LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                H, 900f, 1800f, 442f, 0f, 100f, MAX_LIFT), 0.01f);
    }

    @Test
    public void ignoresRowsOutsideKeyguardBand() {
        assertEquals(0f, LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                H, 376f, 574f, 100f, 40f, MIN_TOP, MAX_LIFT), 0.01f);
        assertEquals(0f, LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                H, 376f, 574f, H * 0.8f, 40f, MIN_TOP, MAX_LIFT), 0.01f);
    }

    @Test
    public void handlesInvalidMeasurements() {
        assertEquals(0f, LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                H, 376f, 574f, Float.NaN, 40f, MIN_TOP, MAX_LIFT), 0.01f);
        assertEquals(0f, LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                0f, 376f, 574f, 442f, 40f, MIN_TOP, MAX_LIFT), 0.01f);
    }

    @Test
    public void clampsGapToSupportedRange() {
        assertEquals(0f, LockscreenNotificationClearancePolicy.clampGapDp(-24f), 0.01f);
        assertEquals(0f, LockscreenNotificationClearancePolicy.clampGapDp(Float.NaN), 0.01f);
        assertEquals(16f, LockscreenNotificationClearancePolicy.clampGapDp(16f), 0.01f);
        assertEquals(120f, LockscreenNotificationClearancePolicy.clampGapDp(400f), 0.01f);
    }

    @Test
    public void bandBoundaries() {
        assertTrue(LockscreenNotificationClearancePolicy.isLockscreenRowTop(H, H * 0.10f));
        assertTrue(LockscreenNotificationClearancePolicy.isLockscreenRowTop(H, H * 0.36f));
        assertFalse(LockscreenNotificationClearancePolicy.isLockscreenRowTop(H, H * 0.09f));
        assertFalse(LockscreenNotificationClearancePolicy.isLockscreenRowTop(H, H * 0.37f));
    }

    @Test
    public void wakeStableRowTopPrefersLiveVisibleThenLayoutThenLastKnown() {
        assertEquals(864f, LockscreenNotificationClearancePolicy.resolveStableNotificationRowTopPx(
                864f, 870f, 880f, true, true), 0.01f);
        assertEquals(864f, LockscreenNotificationClearancePolicy.resolveStableNotificationRowTopPx(
                Float.NaN, 864f, 880f, true, true), 0.01f);
        assertEquals(880f, LockscreenNotificationClearancePolicy.resolveStableNotificationRowTopPx(
                Float.NaN, Float.NaN, 880f, true, true), 0.01f);
        assertTrue(Float.isNaN(LockscreenNotificationClearancePolicy.resolveStableNotificationRowTopPx(
                Float.NaN, Float.NaN, 880f, true, false)));
        assertTrue(Float.isNaN(LockscreenNotificationClearancePolicy.resolveStableNotificationRowTopPx(
                Float.NaN, 864f, 880f, false, true)));
    }
}
