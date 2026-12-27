package dev.codex.pixelaod;

/**
 * Pure freshness and cross-instance deduplication gate for OPlus AOD Peek notifications.
 *
 * <p>ColorOS instantiates a fresh {@code CurvedDisplayManager} on AOD entry and replays the
 * most recent active lockscreen notification (regardless of age) with {@code isNew=true}.
 * This policy rejects stale postings, pre-sleep postings outside a narrow power-button race
 * grace window, and postings already shown in an earlier AOD session.
 */
final class PixelPeekFreshnessPolicy {
    static final long MAX_NOTIFICATION_AGE_MS = 15_000L;
    static final long PRE_SLEEP_GRACE_MS = 1_500L;
    static final int MAX_REMEMBERED_SHOWN_SIGNATURES = 64;

    private PixelPeekFreshnessPolicy() {
    }

    static String postingSignature(String notificationKey, long postTimeWallMs) {
        if (notificationKey == null || notificationKey.isEmpty()) {
            return null;
        }
        return notificationKey + "#" + postTimeWallMs;
    }

    static boolean shouldAllowPeekNotification(long postTimeWallMs, long nowWallMs,
            long screenOffWallMs, boolean alreadyShown) {
        return rejectionReason(postTimeWallMs, nowWallMs, screenOffWallMs, alreadyShown) == null;
    }

    static String rejectionReason(long postTimeWallMs, long nowWallMs,
            long screenOffWallMs, boolean alreadyShown) {
        if (alreadyShown) {
            return "already-shown";
        }
        if (postTimeWallMs <= 0L) {
            return "missing-post-time";
        }
        if (nowWallMs > 0L && (nowWallMs - postTimeWallMs) > MAX_NOTIFICATION_AGE_MS) {
            return "stale-age";
        }
        if (screenOffWallMs > 0L && postTimeWallMs < (screenOffWallMs - PRE_SLEEP_GRACE_MS)) {
            return "pre-sleep";
        }
        return null;
    }
}
