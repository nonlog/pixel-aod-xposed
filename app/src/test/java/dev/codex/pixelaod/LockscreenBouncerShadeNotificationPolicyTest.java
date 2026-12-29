package dev.codex.pixelaod;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class LockscreenBouncerShadeNotificationPolicyTest {
    @Test
    public void eligibilityRequiresInteractiveAodIdleBouncerAndActiveShadePull() {
        assertTrue(LockscreenBouncerShadeNotificationPolicy.isEligibleInteractiveBouncerShade(
                true, true, false, true, true, 1, 0.25f));
        assertTrue(LockscreenBouncerShadeNotificationPolicy.isEligibleInteractiveBouncerShade(
                true, true, false, true, true, 2, 0.80f));

        // Normal LOCKSCREEN <-> PRIMARY_BOUNCER without Shade pull (shadeExpansion == 0f): inactive.
        assertFalse(LockscreenBouncerShadeNotificationPolicy.isEligibleInteractiveBouncerShade(
                true, true, false, true, true, 1, 0.0f));
        // Non-interactive, dozing, or active AOD transition: strictly bypassed.
        assertFalse(LockscreenBouncerShadeNotificationPolicy.isEligibleInteractiveBouncerShade(
                true, false, false, true, true, 1, 0.5f));
        assertFalse(LockscreenBouncerShadeNotificationPolicy.isEligibleInteractiveBouncerShade(
                true, true, true, true, true, 1, 0.5f));
        assertFalse(LockscreenBouncerShadeNotificationPolicy.isEligibleInteractiveBouncerShade(
                true, true, false, false, true, 1, 0.5f));
        // Non-bouncer or unlocked SHADE (0): bypassed.
        assertFalse(LockscreenBouncerShadeNotificationPolicy.isEligibleInteractiveBouncerShade(
                true, true, false, true, false, 1, 0.5f));
        assertFalse(LockscreenBouncerShadeNotificationPolicy.isEligibleInteractiveBouncerShade(
                true, true, false, true, true, 0, 0.5f));
    }

    @Test
    public void alphaFloorReachesFullQsCurveBeforeNotificationScrimAppearsAt024() {
        // Resting bouncer (0.0) or tiny touch jitter (0.05): 0 alpha floor.
        assertEquals(0f,
                LockscreenBouncerShadeNotificationPolicy.computeAlphaFloor(0.0f, 0.0f), 0.0001f);
        assertEquals(0f,
                LockscreenBouncerShadeNotificationPolicy.computeAlphaFloor(0.05f, 0.0f), 0.0001f);

        // Mid-ramp before frosted scrim threshold (shade = 0.15, qs = 0): 0.5f.
        assertEquals(0.5f,
                LockscreenBouncerShadeNotificationPolicy.computeAlphaFloor(0.15f, 0.0f), 0.001f);

        // At NotificationStackScrim onset (shade = 0.24, qs = 0): full 1.0f alpha floor.
        assertEquals(1.0f,
                LockscreenBouncerShadeNotificationPolicy.computeAlphaFloor(0.24f, 0.0f), 0.0001f);

        // Tracks (1 - qs)^2 smoothly during Control Center expansion and collapse.
        assertEquals(0.25f,
                LockscreenBouncerShadeNotificationPolicy.computeAlphaFloor(1.0f, 0.5f), 0.0001f);
        assertEquals(0f,
                LockscreenBouncerShadeNotificationPolicy.computeAlphaFloor(1.0f, 1.0f), 0.0001f);
    }

    @Test
    public void overridesOnlyZeroMaxNotificationsWhilePreservingUnlimitedNegativeOne() {
        assertTrue(LockscreenBouncerShadeNotificationPolicy.shouldOverrideZeroMaxNotifications(
                true, 0));
        assertFalse(LockscreenBouncerShadeNotificationPolicy.shouldOverrideZeroMaxNotifications(
                true, -1));
        assertFalse(LockscreenBouncerShadeNotificationPolicy.shouldOverrideZeroMaxNotifications(
                true, 3));
        assertFalse(LockscreenBouncerShadeNotificationPolicy.shouldOverrideZeroMaxNotifications(
                false, 0));

        assertEquals(4,
                LockscreenBouncerShadeNotificationPolicy.resolveRestoredMaxNotifications(4));
        assertEquals(LockscreenBouncerShadeNotificationPolicy.DEFAULT_FALLBACK_MAX_NOTIFICATIONS,
                LockscreenBouncerShadeNotificationPolicy.resolveRestoredMaxNotifications(0));
    }
}
