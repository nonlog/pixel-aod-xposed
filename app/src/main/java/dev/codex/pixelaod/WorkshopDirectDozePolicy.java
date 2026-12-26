package dev.codex.pixelaod;

import android.view.Display;

/**
 * Pure decision gates for ColorOS Workshop AOD direct ON -> DOZE handoff.
 *
 * <p>Preserves ColorOS's {@code OplusAODMaskAnimController} animator callbacks ({@code startShow},
 * brightness/panel setup, {@code setBlockRequestState(false)}) while redirecting the redundant
 * black veil animation to a detached view and skipping the 300ms force-OFF panel pulse.</p>
 */
final class WorkshopDirectDozePolicy {
    static final int PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING = 2002;
    static final String MASK_OFF_IN_ANIM_END_REASON = "onMaskOffForRealAodInAnimationEnd";
    static final String FALLBACK_REPLAY_REASON = "workshopDirectDozeFallback";
    static final long FORCE_OFF_FALLBACK_MILLIS = 1_200L;

    private WorkshopDirectDozePolicy() {
    }

    static boolean shouldSuppressMaskOffForRealAod(boolean moduleEnabled,
            boolean customAodEnabled, int aodProcessType, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied) {
        return moduleEnabled && customAodEnabled
                && aodProcessType == PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING
                && !proximityBlocked && nativeAodEligible && !ambientDenied;
    }

    static boolean shouldSkipForceOffPulse(String reason, boolean moduleEnabled,
            boolean customAodEnabled, int aodProcessType, int deviceDisplayState,
            boolean dreaming, boolean interactive, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied, boolean alreadySkippedForSession) {
        return MASK_OFF_IN_ANIM_END_REASON.equals(reason)
                && moduleEnabled && customAodEnabled
                && aodProcessType == PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING
                && deviceDisplayState == Display.STATE_ON
                && dreaming && !interactive && !proximityBlocked
                && nativeAodEligible && !ambientDenied && !alreadySkippedForSession;
    }

    static boolean shouldReplayForceOffFallback(boolean pending, boolean interactive,
            int deviceDisplayState) {
        return pending && !interactive && deviceDisplayState == Display.STATE_ON;
    }
}
