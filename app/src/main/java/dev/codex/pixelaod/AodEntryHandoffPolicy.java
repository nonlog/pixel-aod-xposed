package dev.codex.pixelaod;

/**
 * Pure policy for the lockscreen -> classic AOD entry on ROMs whose {@code AodRootLayout} turns
 * opaque black inside NotificationShadeWindowView long before {@code AodClockLayout} is revealed.
 *
 * <p>Between those two vendor events nothing draws a clock and the panel is pulsed OFF. The early
 * entry lets the Pixel host own that window, and the OFF pulse is skipped only while it does.</p>
 */
final class AodEntryHandoffPolicy {
    /**
     * Vendor reveal arrives ~900 ms after the root turns black, ~1500 ms on the first entry after a
     * SystemUI restart; hide again if it never does.
     */
    static final long EARLY_ENTRY_TIMEOUT_MILLIS = 2500L;
    /** Vendor DOZE follows its OFF request by ~215 ms; replay OFF if it never does. */
    static final long PANEL_OFF_REPLAY_MILLIS = 700L;

    private AodEntryHandoffPolicy() {
    }

    static boolean shouldPrepareEarlyEntry(boolean moduleEnabled, boolean customAodEnabled,
            boolean fromInteractiveLockscreen, boolean interactive, boolean proximityBlocked,
            boolean nativeAodConfigured, boolean scheduleWindowEligible, boolean powerAllows) {
        return moduleEnabled && customAodEnabled && fromInteractiveLockscreen && !interactive
                && !proximityBlocked && nativeAodConfigured && scheduleWindowEligible
                && powerAllows;
    }

    /** Without a lockscreen host to continue from, start in the scene the content calls for. */
    static PixelClockPresentationModel.Scene entryScene(
            PixelClockPresentationModel.Scene lockscreenScene, boolean hasContent) {
        if (lockscreenScene != null) {
            return lockscreenScene;
        }
        return hasContent ? PixelClockPresentationModel.Scene.SMALL
                : PixelClockPresentationModel.Scene.LARGE;
    }

    static boolean isEarlyEntryActive(long startedAtMillis, long nowMillis) {
        return startedAtMillis > 0L && nowMillis >= startedAtMillis
                && nowMillis - startedAtMillis < EARLY_ENTRY_TIMEOUT_MILLIS;
    }

    /** While the morph runs, a vendor layout sync must not snap it to its endpoint. */
    static boolean isEntryMorphRunning(long startedAtMillis, long nowMillis,
            long morphDurationMillis) {
        return isEarlyEntryActive(startedAtMillis, nowMillis)
                && nowMillis - startedAtMillis <= morphDurationMillis;
    }

    static boolean shouldSkipPanelOff(boolean earlyEntryActive, boolean displayOn,
            boolean alreadySkippedForEntry) {
        return earlyEntryActive && displayOn && !alreadySkippedForEntry;
    }

    static boolean shouldReplayPanelOff(boolean pending, boolean interactive) {
        return pending && !interactive;
    }
}
