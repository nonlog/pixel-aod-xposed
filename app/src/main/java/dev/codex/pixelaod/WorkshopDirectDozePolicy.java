package dev.codex.pixelaod;

import android.view.Display;

/**
 * Pure decision gates for ColorOS Workshop AOD direct ON -> DOZE handoff and zero-LP1
 * energy-saving AOD state-ON hold.
 *
 * <p>Preserves ColorOS's {@code OplusAODMaskAnimController} animator callbacks ({@code startShow},
 * brightness/panel setup, {@code setBlockRequestState(false)}) while redirecting the redundant
 * black veil animation to a detached view and skipping the 300ms force-OFF panel pulse.</p>
 *
 * <p>For ColorOS Energy-Saving AOD (which turns the panel OFF after ~6-8 seconds), keeping the
 * display in {@link Display#STATE_ON} under {@code POLICY_DOZE} avoids the kernel's LP1
 * {@code wait_data_before_aod_on} blackout completely, while a bounded safety cap guarantees the
 * panel always falls back to low-power DOZE if terminal OFF does not arrive.</p>
 */
final class WorkshopDirectDozePolicy {
    static final int PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING = 2002;
    static final String MASK_OFF_IN_ANIM_END_REASON = "onMaskOffForRealAodInAnimationEnd";
    static final String FALLBACK_REPLAY_REASON = "workshopDirectDozeFallback";
    static final long FORCE_OFF_FALLBACK_MILLIS = 1_200L;
    static final long ENERGY_SAVING_HOLD_ON_MAX_MILLIS = 12_000L;

    private WorkshopDirectDozePolicy() {
    }

    static boolean isLowPowerDozeState(int state) {
        return state == Display.STATE_DOZE || state == Display.STATE_DOZE_SUSPEND;
    }

    static boolean shouldSuppressMaskOffForRealAod(boolean moduleEnabled,
            boolean customAodEnabled, boolean forceOffHookInstalled, int aodProcessType,
            boolean proximityBlocked, boolean nativeAodEligible, boolean ambientDenied) {
        return moduleEnabled && customAodEnabled && forceOffHookInstalled
                && aodProcessType == PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING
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
                && aodProcessType == PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING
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
}
