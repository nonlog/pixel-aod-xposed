package dev.codex.pixelaod;

import android.view.Display;

/**
 * Pure decision gates for ColorOS Workshop AOD direct ON -> DOZE handoff and zero-LP1
 * energy-saving AOD state-ON hold (covering both lockscreen 2002 and desktop/app 2001).
 */
final class WorkshopDirectDozePolicy {
    static final int PROCESS_TYPE_WORKSHOP_NORMAL = 2001;
    static final int PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING = 2002;
    static final String MASK_OFF_IN_ANIM_END_REASON = "onMaskOffForRealAodInAnimationEnd";
    static final String FALLBACK_REPLAY_REASON = "workshopDirectDozeFallback";
    static final String ON_TO_DOZE_SUSPEND_TRANSIT_REASON = "ONToDozeSuspendTransit";
    static final long FORCE_OFF_FALLBACK_MILLIS = 1_200L;
    static final long ENERGY_SAVING_HOLD_ON_MAX_MILLIS = 12_000L;
    static final long POST_TERMINAL_OFF_STALE_DOZE_WINDOW_MILLIS = 600L;

    private WorkshopDirectDozePolicy() {
    }

    static boolean isSupportedWorkshopProcessType(int aodProcessType) {
        return aodProcessType == PROCESS_TYPE_WORKSHOP_NORMAL
                || aodProcessType == PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING;
    }

    static boolean isLowPowerDozeState(int state) {
        return state == Display.STATE_DOZE || state == Display.STATE_DOZE_SUSPEND;
    }

    static boolean shouldSuppressMaskOffForRealAod(boolean moduleEnabled,
            boolean customAodEnabled, boolean forceOffHookInstalled, int aodProcessType,
            boolean proximityBlocked, boolean nativeAodEligible, boolean ambientDenied) {
        return moduleEnabled && customAodEnabled && forceOffHookInstalled
                && isSupportedWorkshopProcessType(aodProcessType)
                && !proximityBlocked && nativeAodEligible && !ambientDenied;
    }

    static boolean shouldSkipForceOffPulse(String reason, boolean moduleEnabled,
            boolean customAodEnabled, boolean maskHookInstalled, boolean maskSuppressedInSession,
            boolean pixelAodReady, int aodProcessType, int deviceDisplayState,
            boolean dreaming, boolean interactive, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied, boolean alreadySkippedForSession) {
        return MASK_OFF_IN_ANIM_END_REASON.equals(reason)
                && moduleEnabled && customAodEnabled
                && maskHookInstalled && maskSuppressedInSession && pixelAodReady
                && isSupportedWorkshopProcessType(aodProcessType)
                && deviceDisplayState == Display.STATE_ON
                && dreaming && !interactive && !proximityBlocked
                && nativeAodEligible && !ambientDenied && !alreadySkippedForSession;
    }

    static boolean shouldReplayForceOffFallback(boolean pending, boolean stateOnHoldActive,
            boolean interactive, int deviceDisplayState) {
        return pending && !stateOnHoldActive && !interactive
                && deviceDisplayState == Display.STATE_ON;
    }

    static boolean shouldAllowLegacyEntryPanelOffSkip(boolean workshopSessionActive,
            boolean replayingWorkshopFallback) {
        return !workshopSessionActive && !replayingWorkshopFallback;
    }

    static boolean shouldHoldStateOnForEnergySavingAod(int requestedState,
            boolean moduleEnabled, boolean customAodEnabled, boolean workshopSessionActive,
            String nativeDisplayMode, boolean chargingContinuousHold, boolean interactive,
            boolean proximityBlocked, boolean nativeAodEligible, boolean ambientDenied,
            boolean holdTimedOut, boolean replayingHoldRelease) {
        return isLowPowerDozeState(requestedState)
                && moduleEnabled && customAodEnabled && workshopSessionActive
                && PowerSavingAodPolicy.isEnergySavingMode(nativeDisplayMode)
                && !chargingContinuousHold
                && !interactive && !proximityBlocked && nativeAodEligible && !ambientDenied
                && !holdTimedOut && !replayingHoldRelease;
    }

    static boolean shouldReleaseStateOnHoldOnTimeout(boolean stateOnHoldActive,
            boolean interactive, int lastVendorLowPowerState) {
        return stateOnHoldActive && !interactive && isLowPowerDozeState(lastVendorLowPowerState);
    }

    static boolean shouldSkipOnToDozeSuspendTransit(String reason, boolean stateOnHoldActive,
            boolean interactive) {
        return ON_TO_DOZE_SUSPEND_TRANSIT_REASON.equals(reason)
                && stateOnHoldActive && !interactive;
    }

    static boolean shouldDropStaleDozeAfterTerminalOff(int requestedState,
            long terminalOffAtMillis, long nowMillis, boolean interactive,
            boolean workshopSessionActive) {
        return isLowPowerDozeState(requestedState)
                && !interactive && !workshopSessionActive
                && terminalOffAtMillis > 0L
                && nowMillis >= terminalOffAtMillis
                && (nowMillis - terminalOffAtMillis) < POST_TERMINAL_OFF_STALE_DOZE_WINDOW_MILLIS;
    }

    static boolean shouldSkipSmtFpHide(boolean hideInSmt, boolean maskSuppressedInSession,
            boolean interactive, boolean proximityBlocked) {
        return hideInSmt && maskSuppressedInSession && !interactive && !proximityBlocked;
    }
}
