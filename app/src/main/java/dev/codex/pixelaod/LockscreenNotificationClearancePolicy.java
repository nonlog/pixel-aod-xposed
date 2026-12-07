package dev.codex.pixelaod;

/**
 * Keeps the vendor lockscreen notification stack clear of the COUI compact clock.
 *
 * <p>COUI geometry reserves the vertical band above {@code LS_SMALL} for the clock, but OxygenOS
 * 16 places its first keyguard notification card higher, inside the compact clock's painted area,
 * so the card covers the clock. The host measures the first visible card and lifts the whole clock
 * group until its bottom sits the user-selected gap above the card. Lifting our own view is
 * reliable because translateY on the SystemUI notification stack is re-applied by its layout.</p>
 */
final class LockscreenNotificationClearancePolicy {
    /** Only rows inside the keyguard band are considered; expanded-shade rows sit higher. */
    static final float MIN_ROW_TOP_RATIO = 0.10f;
    static final float MAX_ROW_TOP_RATIO = 0.36f;
    static final float MIN_GAP_DP = 0f;
    static final float MAX_GAP_DP = 120f;
    static final float MAX_LIFT_DP = 120f;
    /** Keep the lifted clock below the carrier/status-bar band. */
    static final float MIN_CLOCK_TOP_DP = 56f;

    private LockscreenNotificationClearancePolicy() {
    }

    static float clampGapDp(float gapDp) {
        if (Float.isNaN(gapDp)) {
            return 0f;
        }
        return Math.max(MIN_GAP_DP, Math.min(MAX_GAP_DP, gapDp));
    }

    static boolean isLockscreenRowTop(float hostHeightPx, float rowTopPx) {
        if (hostHeightPx <= 0f || Float.isNaN(rowTopPx)) {
            return false;
        }
        float ratio = rowTopPx / hostHeightPx;
        return ratio >= MIN_ROW_TOP_RATIO && ratio <= MAX_ROW_TOP_RATIO;
    }

    /**
     * Returns a non-positive vertical translation for the clock group that leaves {@code gapPx}
     * between the group bottom and the first notification row. Zero means the stock position
     * already clears the card. The lift never moves the clock top above {@code minClockTopPx}
     * and never exceeds {@code maxLiftPx}.
     */
    static float resolveClockLiftPx(float hostHeightPx, float clockTopPx, float clockBottomPx,
            float firstRowTopPx, float gapPx, float minClockTopPx, float maxLiftPx) {
        if (hostHeightPx <= 0f || Float.isNaN(firstRowTopPx) || firstRowTopPx <= 0f) {
            return 0f;
        }
        if (!isLockscreenRowTop(hostHeightPx, firstRowTopPx)) {
            return 0f;
        }
        float desiredBottom = firstRowTopPx - Math.max(0f, gapPx);
        float lift = desiredBottom - clockBottomPx;
        if (lift >= 0f) {
            return 0f;
        }
        lift = Math.max(lift, -Math.max(0f, maxLiftPx));
        float topLimit = minClockTopPx - clockTopPx;
        lift = Math.max(lift, topLimit);
        return Math.min(0f, lift);
    }
}
