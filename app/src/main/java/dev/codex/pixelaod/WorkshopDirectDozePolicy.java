package dev.codex.pixelaod;

import android.view.Display;

/**
 * Pure decision gates for ColorOS Workshop AOD direct ON -> DOZE handoff and zero-LP1
 * state-ON hold (covering lockscreen 2002, desktop/app 2001, power-saving, charging,
 * scheduled, and all-day modes).
 */
final class WorkshopDirectDozePolicy {
    static final int PROCESS_TYPE_WORKSHOP_NORMAL = 2001;
    static final int PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING = 2002;
    static final String MASK_OFF_IN_ANIM_END_REASON = "onMaskOffForRealAodInAnimationEnd";
    static final String FALLBACK_REPLAY_REASON = "workshopDirectDozeFallback";
    static final String ON_TO_DOZE_SUSPEND_TRANSIT_REASON = "ONToDozeSuspendTransit";
    static final String FP_FADEOUT_REASON = "FP-FadeOut";
    static final String DISPLAY_MODE_ALL_DAY = "all-day";
    static final String DISPLAY_MODE_SCHEDULED = "scheduled";
    static final long FORCE_OFF_FALLBACK_MILLIS = 1_200L;
    static final long ENERGY_SAVING_HOLD_ON_MAX_MILLIS = 12_000L;
    static final long CONTINUOUS_HOLD_GUARD_POLL_MILLIS = 30_000L;
    static final long CONTINUOUS_HIDE_PULSE_WINDOW_MILLIS = 1_500L;
    static final long POST_TERMINAL_OFF_STALE_DOZE_WINDOW_MILLIS = 600L;
    static final int LOW_BATTERY_HOLD_MIN_PERCENT = 10;
    static final int PANORAMIC_SMT_HOLD_LOCKSCREEN_MILLIS = 250;
    static final int PANORAMIC_SMT_HOLD_DESKTOP_MILLIS = 260;
    static final long PANORAMIC_FORCE_OFF_DELAY_MILLIS = 50L;
    static final int DEFAULT_WORKSHOP_DARK_LEVEL = 32;
    static final int DEFAULT_WORKSHOP_LIGHT_LEVEL = 71;
    static final float PANORAMIC_AOD_NIT_DIVISOR = 1.6f;
    static final int PANORAMIC_ADAPTIVE_BRIGHTNESS_MIN_DELTA = 3;
    static final long AOD_BIOMETRIC_TOUCH_SETTLE_MILLIS = 900L;
    static final float[] PANORAMIC_AOD_LUX_LEVELS = {
            0.0f, 25.0f, 100.0f, 200.0f, 300.0f, 400.0f, 500.0f, 600.0f, 700.0f,
            800.0f, 900.0f, 1000.0f, 1100.0f, 1200.0f, 1300.0f, 1400.0f, 1500.0f,
            1600.0f, 1700.0f, 1800.0f, 1900.0f, 2000.0f, 2500.0f, 3000.0f, 3500.0f,
            4000.0f, 5000.0f
    };
    static final float[] PANORAMIC_AOD_DEFAULT_NITS = {
            6.0f, 42.0f, 53.0f, 61.0f, 64.0f, 68.0f, 76.0f, 82.0f, 90.0f,
            97.0f, 104.0f, 112.0f, 119.0f, 127.0f, 131.0f, 140.0f, 144.0f,
            152.0f, 158.0f, 166.0f, 171.0f, 209.0f, 249.0f, 294.0f, 305.0f, 323.0f
    };
    static final float DEFAULT_PRE_DOZE_FP_ALPHA_CAP = 0.25f;
    static final float MIN_PRE_DOZE_FP_ALPHA_CAP = 0.08f;
    static final float MAX_PRE_DOZE_FP_ALPHA_CAP = 0.45f;

    private WorkshopDirectDozePolicy() {
    }

    static boolean isSupportedWorkshopProcessType(int aodProcessType) {
        return aodProcessType == PROCESS_TYPE_WORKSHOP_NORMAL
                || aodProcessType == PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING;
    }

    static boolean isLowPowerDozeState(int state) {
        return state == Display.STATE_DOZE || state == Display.STATE_DOZE_SUSPEND;
    }

    static boolean isContinuousDisplayMode(String nativeDisplayMode) {
        return DISPLAY_MODE_ALL_DAY.equals(nativeDisplayMode)
                || DISPLAY_MODE_SCHEDULED.equals(nativeDisplayMode);
    }

    static boolean isLowBatteryUnplugged(boolean plugged, int batteryPercent) {
        return !plugged && batteryPercent >= 0 && batteryPercent < LOW_BATTERY_HOLD_MIN_PERCENT;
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

    static boolean shouldArmEarlyNonLockscreenAodOnForceOffRace(String reason,
            boolean moduleEnabled, boolean customAodEnabled, boolean maskHookInstalled,
            boolean maskSuppressedInSession, boolean pixelAodReady, int aodProcessType,
            int deviceDisplayState, boolean dreaming, boolean interactive,
            boolean proximityBlocked, boolean nativeAodEligible, boolean ambientDenied,
            boolean alreadySkippedForSession) {
        return !pixelAodReady
                && aodProcessType == PROCESS_TYPE_WORKSHOP_NORMAL
                && shouldSkipForceOffPulse(reason, moduleEnabled, customAodEnabled,
                        maskHookInstalled, maskSuppressedInSession, true, aodProcessType,
                        deviceDisplayState, dreaming, interactive, proximityBlocked,
                        nativeAodEligible, ambientDenied, alreadySkippedForSession);
    }

    static boolean shouldSuppressLockscreenStackInAod(boolean moduleEnabled,
            boolean customAodEnabled, boolean aodActive, boolean interactiveOrWaking) {
        return moduleEnabled && customAodEnabled && aodActive && !interactiveOrWaking;
    }

    static boolean shouldZeroDreamingFpDelay(int stockDelayMillis, boolean moduleEnabled,
            boolean customAodEnabled, boolean panoramicChannelArmed,
            boolean maskHookInstalled, int aodProcessType,
            boolean interactive, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied) {
        // Keep stock 500ms dreaming delay on 2001 desktop sleep so the FP icon appears once
        // Display.STATE_DOZE is active instead of appearing early during STATE_ON dimming
        // (where z=3 dimmedOverlay gets occluded by NotificationShade and z=1090519090 flashes bright).
        return false;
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

    static boolean shouldUseBoundedHoldSafetyCap(String nativeDisplayMode,
            boolean chargingContinuousHold) {
        return PowerSavingAodPolicy.isEnergySavingMode(nativeDisplayMode)
                && !chargingContinuousHold;
    }

    static boolean shouldHoldStateOnForWorkshopAod(int requestedState,
            boolean moduleEnabled, boolean customAodEnabled, boolean workshopSessionActive,
            String nativeDisplayMode, boolean plugged, boolean chargingContinuousHold,
            int batteryPercent, boolean interactive, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied, boolean holdTimedOut,
            boolean replayingHoldRelease) {
        if (!isLowPowerDozeState(requestedState)
                || !moduleEnabled || !customAodEnabled || !workshopSessionActive
                || interactive || proximityBlocked || !nativeAodEligible || ambientDenied
                || holdTimedOut || replayingHoldRelease
                || isLowBatteryUnplugged(plugged, batteryPercent)) {
            return false;
        }
        return PowerSavingAodPolicy.isEnergySavingMode(nativeDisplayMode)
                || isContinuousDisplayMode(nativeDisplayMode)
                || chargingContinuousHold;
    }

    static boolean isWithinContinuousHidePulseWindow(long pulseAtMillis, long nowMillis) {
        return pulseAtMillis > 0L
                && nowMillis >= pulseAtMillis
                && (nowMillis - pulseAtMillis) < CONTINUOUS_HIDE_PULSE_WINDOW_MILLIS;
    }

    static boolean shouldTreatNotifyHideAsNonTerminalContinuousPulse(
            String nativeDisplayMode, boolean plugged, int batteryPercent,
            boolean interactive, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied) {
        return isContinuousDisplayMode(nativeDisplayMode)
                && !interactive && !proximityBlocked && nativeAodEligible && !ambientDenied
                && !isLowBatteryUnplugged(plugged, batteryPercent);
    }

    static boolean shouldKeepStateOnInsteadOfVendorOff(boolean workshopStateOnHoldActive,
            boolean shouldKeepNativeDozeAlive, boolean moduleEnabled, boolean customAodEnabled,
            String nativeDisplayMode, boolean plugged, boolean chargingContinuousHold,
            int batteryPercent, boolean interactive, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied,
            long continuousHidePulseAtMillis, long nowMillis) {
        if (!workshopStateOnHoldActive || !moduleEnabled || !customAodEnabled
                || interactive || proximityBlocked || !nativeAodEligible || ambientDenied
                || isLowBatteryUnplugged(plugged, batteryPercent)) {
            return false;
        }
        if (shouldKeepNativeDozeAlive
                && (chargingContinuousHold
                        || PowerSavingAodPolicy.isEnergySavingMode(nativeDisplayMode))) {
            return true;
        }
        return isContinuousDisplayMode(nativeDisplayMode)
                && isWithinContinuousHidePulseWindow(continuousHidePulseAtMillis, nowMillis);
    }

    static int releaseStateForContinuousHoldExit(boolean nativeAodEligible,
            boolean ambientDenied, boolean proximityBlocked, int lastVendorLowPowerState) {
        if (!nativeAodEligible || ambientDenied || proximityBlocked) {
            return Display.STATE_OFF;
        }
        return isLowPowerDozeState(lastVendorLowPowerState)
                ? lastVendorLowPowerState : Display.STATE_DOZE_SUSPEND;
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

    static boolean shouldSkipFpFadeOutOffRequest(String reason, int requestedState,
            boolean stateOnHoldActive, boolean boundedHold, boolean interactive) {
        return FP_FADEOUT_REASON.equals(reason)
                && requestedState == Display.STATE_OFF
                && stateOnHoldActive && !boundedHold && !interactive;
    }

    static boolean shouldTreatWorkshopStateOnHoldAsScreenTurnedOff(
            boolean workshopSessionActive, boolean stateOnHoldActive,
            boolean dreaming, boolean interactive) {
        return (workshopSessionActive || stateOnHoldActive) && dreaming && !interactive;
    }

    static boolean shouldSkipSmtFpHide(boolean hideInSmt, boolean maskSuppressedInSession,
            boolean panoramicChannelArmed, boolean interactive, boolean proximityBlocked) {
        // Keep the fingerprint icon continuously visible across ON -> DOZE in both
        // Panoramic and non-Panoramic Workshop paths; pre-DOZE alpha clamping prevents
        // any bright highlight flash without hiding and re-fading the icon.
        return hideInSmt && maskSuppressedInSession
                && !interactive && !proximityBlocked;
    }

    static boolean shouldUsePanoramicHardwareChannel(boolean moduleEnabled,
            boolean customAodEnabled, boolean panoramicHardwareSupported) {
        return moduleEnabled && customAodEnabled && panoramicHardwareSupported;
    }

    static boolean shouldAllowPanoramicDirectLowPowerDoze(int requestedState,
            boolean moduleEnabled, boolean customAodEnabled, boolean workshopSessionActive,
            boolean panoramicChannelArmed, boolean interactive, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied) {
        return isLowPowerDozeState(requestedState)
                && moduleEnabled && customAodEnabled
                && workshopSessionActive && panoramicChannelArmed
                && !interactive && !proximityBlocked
                && nativeAodEligible && !ambientDenied;
    }

    static boolean shouldDelayFpUntilDozeForPanoramic(boolean moduleEnabled,
            boolean customAodEnabled, boolean panoramicChannelArmed, int aodProcessType,
            boolean interactive, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied) {
        // Stock ColorOS returns false for Workshop 2001/2002 so the FP icon stays
        // directly visible instead of disappearing for ~500ms and fading back in.
        return false;
    }

    static boolean shouldHoldCurrentBrightnessDuringDesktopDimming(boolean moduleEnabled,
            boolean customAodEnabled, boolean panoramicChannelArmed, int aodProcessType,
            boolean interactive, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied) {
        return moduleEnabled && customAodEnabled && panoramicChannelArmed
                && aodProcessType == PROCESS_TYPE_WORKSHOP_NORMAL
                && !interactive && !proximityBlocked
                && nativeAodEligible && !ambientDenied;
    }

    static boolean shouldPreApplyDozeBrightnessAtDreamingStart(boolean moduleEnabled,
            boolean customAodEnabled, boolean panoramicChannelArmed, int aodProcessType,
            boolean interactive, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied) {
        return moduleEnabled && customAodEnabled && panoramicChannelArmed
                && aodProcessType == PROCESS_TYPE_WORKSHOP_OFF_AFTER_DREAMING
                && !interactive && !proximityBlocked
                && nativeAodEligible && !ambientDenied;
    }

    static float resolveDesktopDimmingHoldBrightnessFloat(int currentScreenBrightness,
            float maxScreenBrightness) {
        if (currentScreenBrightness <= 0) {
            return Float.NaN;
        }
        float ratio;
        if (currentScreenBrightness <= 255) {
            ratio = currentScreenBrightness / 255.0f;
        } else if (maxScreenBrightness > 255.0f
                && !Float.isNaN(maxScreenBrightness)
                && !Float.isInfinite(maxScreenBrightness)) {
            ratio = currentScreenBrightness / maxScreenBrightness;
        } else {
            ratio = 1.0f;
        }
        return Math.max(1.0f / 255.0f, Math.min(1.0f, ratio));
    }

    static boolean shouldClampFpAlphaDuringPanoramicTransition(boolean moduleEnabled,
            boolean customAodEnabled, boolean panoramicChannelArmed,
            boolean maskSuppressedInSession, int deviceDisplayState,
            boolean interactive, boolean touchDown) {
        return moduleEnabled && customAodEnabled && panoramicChannelArmed
                && maskSuppressedInSession
                && deviceDisplayState == Display.STATE_ON
                && !interactive && !touchDown;
    }

    static float clampPreDozeFpBrightnessAlpha(float requestedAlpha,
            float lastInteractiveAlpha) {
        if (Float.isNaN(requestedAlpha) || Float.isInfinite(requestedAlpha)) {
            return requestedAlpha;
        }
        float cap = DEFAULT_PRE_DOZE_FP_ALPHA_CAP;
        if (!Float.isNaN(lastInteractiveAlpha) && !Float.isInfinite(lastInteractiveAlpha)
                && lastInteractiveAlpha > 0.0f) {
            cap = Math.max(MIN_PRE_DOZE_FP_ALPHA_CAP,
                    Math.min(MAX_PRE_DOZE_FP_ALPHA_CAP, lastInteractiveAlpha));
        }
        return Math.min(requestedAlpha, cap);
    }

    static int resolvePanoramicSmtHoldDurationMillis(int requestedDurationMillis,
            boolean reshowWhileDreaming, boolean moduleEnabled, boolean customAodEnabled,
            boolean panoramicChannelArmed, int aodProcessType, boolean proximityBlocked,
            boolean nativeAodEligible, boolean ambientDenied) {
        if (requestedDurationMillis <= 0 || reshowWhileDreaming
                || !moduleEnabled || !customAodEnabled || !panoramicChannelArmed
                || !isSupportedWorkshopProcessType(aodProcessType)
                || proximityBlocked || !nativeAodEligible || ambientDenied) {
            return requestedDurationMillis;
        }
        int cap = aodProcessType == PROCESS_TYPE_WORKSHOP_NORMAL
                ? PANORAMIC_SMT_HOLD_DESKTOP_MILLIS
                : PANORAMIC_SMT_HOLD_LOCKSCREEN_MILLIS;
        return Math.min(requestedDurationMillis, cap);
    }

    static long resolvePanoramicForceOffDelayMillis(long stockDurationMillis,
            boolean moduleEnabled, boolean customAodEnabled, boolean panoramicChannelArmed,
            boolean maskSuppressedInSession, int aodProcessType,
            boolean interactive, boolean proximityBlocked) {
        if (!moduleEnabled || !customAodEnabled || !panoramicChannelArmed
                || !maskSuppressedInSession || !isSupportedWorkshopProcessType(aodProcessType)
                || interactive || proximityBlocked
                || stockDurationMillis <= PANORAMIC_FORCE_OFF_DELAY_MILLIS) {
            return stockDurationMillis;
        }
        return PANORAMIC_FORCE_OFF_DELAY_MILLIS;
    }

    static int resolveInitialPanoramicDozeBrightnessLevel(int levelOfDark, int levelOfLight,
            boolean isDarkEnv, int currentScreenBrightness, float maxScreenBrightness) {
        int dark = clampBrightness255(
                levelOfDark > 0 ? levelOfDark : DEFAULT_WORKSHOP_DARK_LEVEL);
        int light = clampBrightness255(
                levelOfLight > 0 ? levelOfLight : DEFAULT_WORKSHOP_LIGHT_LEVEL);
        int low = Math.min(dark, light);
        int high = Math.max(dark, light);
        if (isDarkEnv) {
            return low;
        }
        if (currentScreenBrightness > 0) {
            int currentAs255;
            if (currentScreenBrightness <= 255) {
                // Settings.System.SCREEN_BRIGHTNESS inside ColorOS SystemUI is already
                // normalized to 0..255 (matching OnScreenBrightnessUtils / 255.0f).
                currentAs255 = clampBrightness255(currentScreenBrightness);
            } else if (maxScreenBrightness > 255f
                    && !Float.isNaN(maxScreenBrightness)
                    && !Float.isInfinite(maxScreenBrightness)) {
                currentAs255 = clampBrightness255(
                        Math.round((currentScreenBrightness / maxScreenBrightness) * 255.0f));
            } else {
                currentAs255 = 255;
            }
            // ColorOS OplusWorkShopAODLightController uses a binary dark/light ambient sensor
            // (dark ~10 nit in dark/dim rooms, light ~50 nit indoors and brighter).
            // Use `low` (~31/255 ≈ 14 nit) as the dark/dim ceiling when isDarkEnv is false:
            // dark/dim rooms stay at `low` (avoiding 50 -> 10 nit flash) while normal indoor
            // brightness (> low, e.g. 1830/8191 ≈ 57/255) starts at `high` (avoiding the
            // artificial 10 -> 50 nit ramp 130-200ms into DOZE).
            if (currentAs255 <= low) {
                return low;
            }
            if (currentAs255 > high) {
                // In bright environments before the first ambient light sensor sample arrives,
                // start proportionally bright instead of dropping to the 50-nit indoor cap.
                int brightEstimate = clampBrightness255(Math.round(currentAs255 * 0.65f));
                return Math.min(currentAs255, Math.max(high, brightEstimate));
            }
        }
        return high;
    }

    static float resolvePanoramicTargetNitForLux(float ambientLux, float[] configuredNits) {
        float[] nits = (configuredNits != null && configuredNits.length >= PANORAMIC_AOD_DEFAULT_NITS.length)
                ? configuredNits : PANORAMIC_AOD_DEFAULT_NITS;
        if (Float.isNaN(ambientLux) || Float.isInfinite(ambientLux) || ambientLux < 0.0f) {
            return Float.NaN;
        }
        int rank;
        int lastLuxIdx = PANORAMIC_AOD_LUX_LEVELS.length - 1;
        if (ambientLux >= PANORAMIC_AOD_LUX_LEVELS[lastLuxIdx]) {
            rank = lastLuxIdx;
        } else {
            rank = 0;
            for (int i = 0; i < lastLuxIdx; i++) {
                if (ambientLux >= PANORAMIC_AOD_LUX_LEVELS[i]
                        && ambientLux < PANORAMIC_AOD_LUX_LEVELS[i + 1]) {
                    rank = i;
                    break;
                }
            }
        }
        int nitIndex = Math.max(0, Math.min(nits.length - 1, rank));
        return nits[nitIndex] / PANORAMIC_AOD_NIT_DIVISOR;
    }

    static int resolveAdaptivePanoramicDozeBrightnessLevel(
            int levelOfDark,
            int levelOfLight,
            boolean isDarkEnv,
            float ambientLux,
            int luxBacklightLevel,
            int currentScreenBrightness,
            float maxScreenBrightness) {
        return resolveAdaptivePanoramicDozeBrightnessLevel(
                levelOfDark, levelOfLight, isDarkEnv, ambientLux, luxBacklightLevel,
                currentScreenBrightness, maxScreenBrightness, true);
    }

    static int resolveAdaptivePanoramicDozeBrightnessLevel(
            int levelOfDark,
            int levelOfLight,
            boolean isDarkEnv,
            float ambientLux,
            int luxBacklightLevel,
            int currentScreenBrightness,
            float maxScreenBrightness,
            boolean capByCurrentScreen) {
        int currentAs255 = normalizeScreenBrightnessTo255(
                currentScreenBrightness, maxScreenBrightness);
        int darkFloor = clampBrightness255(
                levelOfDark > 0 ? levelOfDark : DEFAULT_WORKSHOP_DARK_LEVEL);
        int lightFloor = clampBrightness255(
                levelOfLight > 0 ? levelOfLight : DEFAULT_WORKSHOP_LIGHT_LEVEL);
        int low = Math.min(darkFloor, lightFloor);
        int high = Math.max(darkFloor, lightFloor);
        if (!Float.isNaN(ambientLux) && !Float.isInfinite(ambientLux)
                && ambientLux >= 0.0f && luxBacklightLevel > 0) {
            // ColorOS's rank-0 (<25 lux) nit entry (~3.75 nit) maps to backlight level ~3/255,
            // far below Workshop AOD's own dark floor (levelOfDark ~31/255). On under-display
            // Fusion ALS panels, screen-off dimming also causes transient 1..22 lux dips before
            // settling back to room lux (~26+ lux), which would plunge AOD near-black and jump up.
            if (ambientLux < PANORAMIC_AOD_LUX_LEVELS[1] && luxBacklightLevel < low) {
                if (isDarkEnv || (currentAs255 > 0 && currentAs255 <= low)) {
                    return low;
                }
                int fallback = resolveInitialPanoramicDozeBrightnessLevel(
                        levelOfDark, levelOfLight, false, currentScreenBrightness,
                        maxScreenBrightness);
                if (currentAs255 > 0 && fallback > currentAs255) {
                    fallback = currentAs255;
                }
                return clampBrightness255(Math.max(low, fallback));
            }
            int target = clampBrightness255(Math.max(low, luxBacklightLevel));
            if (!isDarkEnv && ambientLux >= 100.0f && target < high) {
                target = high;
            }
            if (capByCurrentScreen && currentAs255 > 0 && target > currentAs255) {
                target = Math.max(low, currentAs255);
            }
            return clampBrightness255(target);
        }
        return resolveInitialPanoramicDozeBrightnessLevel(
                levelOfDark, levelOfLight, isDarkEnv, currentScreenBrightness, maxScreenBrightness);
    }

    static boolean shouldApplyAdaptiveDozeBrightnessUpdate(int previousLevel, int nextLevel) {
        if (nextLevel < 1 || nextLevel > 255) {
            return false;
        }
        if (previousLevel < 1) {
            return true;
        }
        return Math.abs(nextLevel - previousLevel) >= PANORAMIC_ADAPTIVE_BRIGHTNESS_MIN_DELTA;
    }

    static final long MAX_FP_TOUCH_DOWN_GUARD_MILLIS = 4_000L;
    static final long FP_TOUCH_VENDOR_RECONCILE_GRACE_MILLIS = 150L;

    static boolean isWorkshopFpTouchEffectivelyDown(
            boolean latchedTouchDown,
            long latchedAtUptimeMs,
            Boolean liveVendorTouchDown,
            long nowUptimeMs) {
        if (!latchedTouchDown) {
            return false;
        }
        long elapsed = (latchedAtUptimeMs > 0L && nowUptimeMs >= latchedAtUptimeMs)
                ? (nowUptimeMs - latchedAtUptimeMs)
                : 0L;
        if (Boolean.FALSE.equals(liveVendorTouchDown)
                && elapsed >= FP_TOUCH_VENDOR_RECONCILE_GRACE_MILLIS) {
            return false;
        }
        if (latchedAtUptimeMs > 0L && elapsed >= MAX_FP_TOUCH_DOWN_GUARD_MILLIS) {
            return false;
        }
        return true;
    }

    static boolean isAodBiometricTouchWakeGuarded(
            boolean aodTouchWakeActive,
            boolean fpTouchDown,
            boolean authUiActive,
            long releasedAtUptimeMs,
            long nowUptimeMs) {
        if (!aodTouchWakeActive) {
            return false;
        }
        if (fpTouchDown || authUiActive) {
            return true;
        }
        if (releasedAtUptimeMs <= 0L || nowUptimeMs < releasedAtUptimeMs) {
            return false;
        }
        return (nowUptimeMs - releasedAtUptimeMs) < AOD_BIOMETRIC_TOUCH_SETTLE_MILLIS;
    }

    private static int normalizeScreenBrightnessTo255(
            int currentScreenBrightness, float maxScreenBrightness) {
        if (currentScreenBrightness <= 0) {
            return -1;
        }
        if (currentScreenBrightness <= 255) {
            return clampBrightness255(currentScreenBrightness);
        }
        if (maxScreenBrightness > 255f
                && !Float.isNaN(maxScreenBrightness)
                && !Float.isInfinite(maxScreenBrightness)) {
            return clampBrightness255(
                    Math.round((currentScreenBrightness / maxScreenBrightness) * 255.0f));
        }
        return 255;
    }

    static final long WAKE_FP_ALPHA_GRACE_MILLIS = 750L;
    static final float STALE_AOD_FP_ALPHA_FLOOR = 0.75f;

    static boolean shouldClampStaleWakeFpAlpha(
            boolean wakingFromDoze,
            long elapsedSinceWakeMillis,
            boolean touchDown,
            float requestedAlpha,
            float lastInteractiveAlpha) {
        if (touchDown || Float.isNaN(requestedAlpha) || Float.isInfinite(requestedAlpha)) {
            return false;
        }
        boolean inWakeWindow = wakingFromDoze
                || (elapsedSinceWakeMillis >= 0L
                        && elapsedSinceWakeMillis <= WAKE_FP_ALPHA_GRACE_MILLIS);
        if (!inWakeWindow || requestedAlpha < STALE_AOD_FP_ALPHA_FLOOR) {
            return false;
        }
        if (!Float.isNaN(lastInteractiveAlpha) && !Float.isInfinite(lastInteractiveAlpha)
                && lastInteractiveAlpha > 0.0f && requestedAlpha <= lastInteractiveAlpha + 0.01f) {
            return false;
        }
        float clamped = clampPreDozeFpBrightnessAlpha(requestedAlpha, lastInteractiveAlpha);
        return clamped + 0.01f < requestedAlpha;
    }

    static final String PANORAMIC_REARM_AFTER_STOCK_SYNC_REASON =
            "after-setDisplayStateByCurrentAodStyleType";
    static final long SLEEP_NOTIFICATION_CACHE_FRESH_MILLIS = 1_500L;

    static boolean shouldForceOpaqueBackgroundMaskOn2001DimmingEnd(
            boolean moduleEnabled,
            boolean customAodEnabled,
            boolean maskSuppressedInSession,
            int aodProcessType,
            boolean interactive,
            boolean proximityBlocked,
            boolean nativeAodEligible,
            boolean ambientDenied) {
        return moduleEnabled && customAodEnabled && maskSuppressedInSession
                && aodProcessType == PROCESS_TYPE_WORKSHOP_NORMAL
                && !interactive && !proximityBlocked
                && nativeAodEligible && !ambientDenied;
    }

    static boolean shouldSkipRedundantPanoramicChannelRearm(
            boolean hardwareChannelArmed, String reason) {
        return hardwareChannelArmed
                && !PANORAMIC_REARM_AFTER_STOCK_SYNC_REASON.equals(reason);
    }

    static boolean shouldSkipRedundantSleepNotificationPoll(
            boolean hasCachedNotifications,
            boolean listenerSynced,
            long lastSyncUptimeMs,
            long nowUptimeMs) {
        if (!hasCachedNotifications) {
            return false;
        }
        if (listenerSynced) {
            return true;
        }
        if (lastSyncUptimeMs <= 0L || nowUptimeMs < lastSyncUptimeMs) {
            return false;
        }
        return (nowUptimeMs - lastSyncUptimeMs) < SLEEP_NOTIFICATION_CACHE_FRESH_MILLIS;
    }

    static boolean shouldDefer2001MaskAnimStartUntilFirstFrame(
            boolean moduleEnabled,
            boolean customAodEnabled,
            boolean maskSuppressedInSession,
            int aodProcessType,
            int animType,
            boolean windowAlreadyShown,
            boolean interactive,
            boolean proximityBlocked,
            boolean nativeAodEligible,
            boolean ambientDenied,
            boolean alreadyDeferredInSession) {
        return moduleEnabled && customAodEnabled && maskSuppressedInSession
                && aodProcessType == PROCESS_TYPE_WORKSHOP_NORMAL
                && animType == 1
                && !windowAlreadyShown
                && !interactive && !proximityBlocked
                && nativeAodEligible && !ambientDenied
                && !alreadyDeferredInSession;
    }

    private static int clampBrightness255(int level) {
        return Math.max(1, Math.min(255, level));
    }
}
