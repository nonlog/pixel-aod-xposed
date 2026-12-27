package dev.codex.pixelaod;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PixelPeekFreshnessPolicyTest {
    @Test
    public void allowsFreshNotificationArrivingAfterScreenOff() {
        long screenOff = 1_000_000L;
        long postTime = screenOff + 5_000L;
        long now = postTime + 450L;
        assertTrue(PixelPeekFreshnessPolicy.shouldAllowPeekNotification(
                postTime, now, screenOff, false));
        assertNull(PixelPeekFreshnessPolicy.rejectionReason(
                postTime, now, screenOff, false));
    }

    @Test
    public void allowsNotificationArrivingWithinPreSleepGraceWindow() {
        long screenOff = 1_000_000L;
        long postTime = screenOff - 1_200L;
        long now = screenOff + 400L;
        assertTrue(PixelPeekFreshnessPolicy.shouldAllowPeekNotification(
                postTime, now, screenOff, false));
    }

    @Test
    public void rejectsPreSleepNotificationOutsideGraceWindow() {
        long screenOff = 1_000_000L;
        long postTime = screenOff - 5_000L;
        long now = screenOff + 400L;
        assertFalse(PixelPeekFreshnessPolicy.shouldAllowPeekNotification(
                postTime, now, screenOff, false));
        assertEquals("pre-sleep", PixelPeekFreshnessPolicy.rejectionReason(
                postTime, now, screenOff, false));
    }

    @Test
    public void rejectsStaleNotificationOlderThanMaxAgeEvenWithoutScreenOffTimestamp() {
        long now = 2_000_000L;
        long stalePostTime = now - (18L * 60L * 1_000L);
        assertFalse(PixelPeekFreshnessPolicy.shouldAllowPeekNotification(
                stalePostTime, now, 0L, false));
        assertEquals("stale-age", PixelPeekFreshnessPolicy.rejectionReason(
                stalePostTime, now, 0L, false));
        assertFalse(PixelPeekFreshnessPolicy.shouldAllowPeekNotification(
                now - PixelPeekFreshnessPolicy.MAX_NOTIFICATION_AGE_MS - 1L, now, 0L, false));
        assertTrue(PixelPeekFreshnessPolicy.shouldAllowPeekNotification(
                now - PixelPeekFreshnessPolicy.MAX_NOTIFICATION_AGE_MS, now, 0L, false));
    }

    @Test
    public void rejectsAlreadyShownPostingAndDistinguishesUpdatedPostTime() {
        long screenOff = 1_000_000L;
        long postTime = screenOff + 2_000L;
        long now = postTime + 500L;
        assertFalse(PixelPeekFreshnessPolicy.shouldAllowPeekNotification(
                postTime, now, screenOff, true));
        assertEquals("already-shown", PixelPeekFreshnessPolicy.rejectionReason(
                postTime, now, screenOff, true));

        String firstSig = PixelPeekFreshnessPolicy.postingSignature("0|pkg|1|null|1000", postTime);
        String updatedSig = PixelPeekFreshnessPolicy.postingSignature(
                "0|pkg|1|null|1000", postTime + 1_000L);
        assertNotEquals(firstSig, updatedSig);
        assertNull(PixelPeekFreshnessPolicy.postingSignature(null, postTime));
        assertNull(PixelPeekFreshnessPolicy.postingSignature("", postTime));
    }

    @Test
    public void rejectsMissingPostTime() {
        assertFalse(PixelPeekFreshnessPolicy.shouldAllowPeekNotification(
                0L, 1_000_000L, 999_000L, false));
        assertEquals("missing-post-time", PixelPeekFreshnessPolicy.rejectionReason(
                -1L, 1_000_000L, 999_000L, false));
    }
}
