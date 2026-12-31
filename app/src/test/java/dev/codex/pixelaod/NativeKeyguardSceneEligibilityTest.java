package dev.codex.pixelaod;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class NativeKeyguardSceneEligibilityTest {
    @Test
    public void unknownStatePreservesExistingFallback() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot snapshot = gate.snapshot();

        assertFalse(snapshot.hasAuthoritativeDecision());
        assertTrue(snapshot.allowsPresentationFallbackTrue());
    }

    @Test
    public void lockscreenToAodStaysEligibleAcrossNativeTransition() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot started = gate.observe(
                "LOCKSCREEN", "AOD", 0.0f, "STARTED", "owner", "start");
        NativeKeyguardSceneEligibility.Snapshot running = gate.observe(
                "LOCKSCREEN", "AOD", 0.45f, "RUNNING", "owner", "running");
        NativeKeyguardSceneEligibility.Snapshot finished = gate.observe(
                "LOCKSCREEN", "AOD", 1.0f, "FINISHED", "owner", "finish");

        assertTrue(started.presentationAllowed);
        assertTrue(running.presentationAllowed);
        assertTrue(finished.presentationAllowed);
        assertTrue(running.isDozePresentationTransition());
    }

    @Test
    public void enteringBouncerSuppressesPixelImmediately() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot started = gate.observe(
                "LOCKSCREEN", "PRIMARY_BOUNCER", 0.0f, "STARTED", "owner", "start");

        assertFalse(started.presentationAllowed);
        assertFalse(started.allowsPresentationFallbackTrue());
    }

    @Test
    public void leavingBouncerWaitsForFinishedLockscreenState() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot running = gate.observe(
                "PRIMARY_BOUNCER", "LOCKSCREEN", 0.7f, "RUNNING", "owner", "running");
        NativeKeyguardSceneEligibility.Snapshot finished = gate.observe(
                "PRIMARY_BOUNCER", "LOCKSCREEN", 1.0f, "FINISHED", "owner", "finish");

        assertFalse(running.presentationAllowed);
        assertTrue(finished.presentationAllowed);
    }

    @Test
    public void canceledBouncerEntryReturnsToLockscreenEligibility() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();
        gate.observe("LOCKSCREEN", "PRIMARY_BOUNCER", 0.4f,
                "RUNNING", "owner", "running");

        NativeKeyguardSceneEligibility.Snapshot canceled = gate.observe(
                "LOCKSCREEN", "PRIMARY_BOUNCER", 0.4f, "CANCELED", "owner", "cancel");

        assertTrue(canceled.presentationAllowed);
    }

    @Test
    public void occludedAndGoneAreAuthoritativeSuppressionScenes() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        assertFalse(gate.observe("LOCKSCREEN", "OCCLUDED", 1.0f,
                "FINISHED", "owner", "occluded").presentationAllowed);
        assertFalse(gate.observe("LOCKSCREEN", "GONE", 1.0f,
                "FINISHED", "owner", "gone").presentationAllowed);
    }

    @Test
    public void undefinedNativeSceneDoesNotOverrideFallback() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot snapshot = gate.observe(
                "UNDEFINED", "UNDEFINED", 1.0f, "FINISHED", "owner", "undefined");

        assertNull(snapshot.presentationAllowed);
        assertTrue(snapshot.allowsPresentationFallbackTrue());
    }

    @Test
    public void dozingIsEligibleAndProgressIsClampedForDiagnostics() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot snapshot = gate.observe(
                "LOCKSCREEN", "DOZING", 1.4f, "RUNNING", "owner", "running");

        assertTrue(snapshot.presentationAllowed);
        assertTrue(snapshot.value == 1.0f);
        assertTrue(snapshot.isDozePresentationTransition());
    }
    @Test
    public void decisionEdgesSuppressOnceAndRequireResyncAfterIneligibleScene() {
        assertTrue(NativeKeyguardSceneEligibility.becameIneligible(true, false));
        assertTrue(NativeKeyguardSceneEligibility.becameIneligible(null, false));
        assertFalse(NativeKeyguardSceneEligibility.becameIneligible(false, false));

        assertTrue(NativeKeyguardSceneEligibility.becameEligible(false, true));
        assertFalse(NativeKeyguardSceneEligibility.becameEligible(null, true));
        assertFalse(NativeKeyguardSceneEligibility.becameEligible(true, true));
    }

    @Test
    public void finishedGoneStateAllowsOnlyScopedNonLockscreenPrearmBypass() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot gone = gate.observe(
                "LOCKSCREEN", "GONE", 1.0f, "FINISHED", "owner", "gone");

        assertFalse(gone.presentationAllowed);
        assertTrue(gone.supportsNonLockscreenAodBypass());
    }

    @Test
    public void goneToDozingAllowsScopedBypassWhileNativePresentationIsStillIneligible() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot running = gate.observe(
                "GONE", "DOZING", 0.45f, "RUNNING", "owner", "sleep");

        assertFalse(running.presentationAllowed);
        assertTrue(running.supportsNonLockscreenAodBypass());
    }

    @Test
    public void bouncerAndOccludedNeverQualifyForNonLockscreenBypass() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        assertFalse(gate.observe("LOCKSCREEN", "PRIMARY_BOUNCER", 0.2f,
                "RUNNING", "owner", "bouncer").supportsNonLockscreenAodBypass());
        assertFalse(gate.observe("GONE", "OCCLUDED", 0.2f,
                "RUNNING", "owner", "occluded").supportsNonLockscreenAodBypass());
    }

    @Test
    public void occludedToAmbientAllowsNonInteractiveAodWhileInteractiveCallStaysSuppressed() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot occludedFinished = gate.observe(
                "LOCKSCREEN", "OCCLUDED", 1.0f, "FINISHED", "owner", "in-call");
        assertFalse(NativeKeyguardSceneEligibility.allowsNonInteractiveOccludedAmbient(
                occludedFinished, true, true));
        assertFalse(NativeKeyguardSceneEligibility.allowsNonInteractiveOccludedAmbient(
                occludedFinished, false, false));
        assertTrue(NativeKeyguardSceneEligibility.allowsNonInteractiveOccludedAmbient(
                occludedFinished, false, true));

        NativeKeyguardSceneEligibility.Snapshot occludedToDozing = gate.observe(
                "OCCLUDED", "DOZING", 0.3f, "RUNNING", "owner", "in-call-sleep");
        assertTrue(occludedToDozing.supportsNonLockscreenAodBypass());
        assertTrue(occludedToDozing.isOccludedToAmbientTransition());
        assertTrue(NativeKeyguardSceneEligibility.allowsNonInteractiveOccludedAmbient(
                occludedToDozing, false, true));
        assertFalse(NativeKeyguardSceneEligibility.allowsNonInteractiveOccludedAmbient(
                occludedToDozing, true, true));

        NativeKeyguardSceneEligibility.Snapshot occludedToAod = gate.observe(
                "OCCLUDED", "AOD", 0.5f, "RUNNING", "owner", "in-call-aod");
        assertTrue(occludedToAod.supportsNonLockscreenAodBypass());
        assertTrue(occludedToAod.isOccludedToAmbientTransition());
    }

    @Test
    public void bouncerTransitionAndSettleWindowHoldUntilSettledOrClearedByUnlockOrSleep() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot entering = gate.observe(
                "LOCKSCREEN", "PRIMARY_BOUNCER", 0.3f, "RUNNING", "owner", "enter", 1_000L);
        assertTrue(NativeKeyguardSceneEligibility.isBouncerOrOccludedTransitionOrSettling(
                entering, 1_010L, 280L));
        assertTrue(NativeKeyguardSceneEligibility.isBouncerActiveOrRecentlyExiting(
                entering, 1_010L, 450L));

        NativeKeyguardSceneEligibility.Snapshot restingBouncer = gate.observe(
                "LOCKSCREEN", "PRIMARY_BOUNCER", 1.0f, "FINISHED", "owner", "bouncer", 1_200L);
        assertTrue(NativeKeyguardSceneEligibility.isBouncerOrOccludedTransitionOrSettling(
                restingBouncer, 5_000L, 280L));
        assertTrue(NativeKeyguardSceneEligibility.isBouncerActiveOrRecentlyExiting(
                restingBouncer, 5_000L, 450L));

        NativeKeyguardSceneEligibility.Snapshot returnedLockscreen = gate.observe(
                "PRIMARY_BOUNCER", "LOCKSCREEN", 1.0f, "FINISHED", "owner", "return", 6_000L);
        assertTrue(NativeKeyguardSceneEligibility.isBouncerOrOccludedTransitionOrSettling(
                returnedLockscreen, 6_200L, 280L));
        assertFalse(NativeKeyguardSceneEligibility.isBouncerOrOccludedTransitionOrSettling(
                returnedLockscreen, 6_350L, 280L));
        assertTrue(NativeKeyguardSceneEligibility.isBouncerActiveOrRecentlyExiting(
                returnedLockscreen, 6_350L, 450L));
        assertFalse(NativeKeyguardSceneEligibility.isBouncerActiveOrRecentlyExiting(
                returnedLockscreen, 6_500L, 450L));

        NativeKeyguardSceneEligibility.Snapshot unlockedGone = gate.observe(
                "PRIMARY_BOUNCER", "GONE", 1.0f, "FINISHED", "owner", "unlock", 7_000L);
        assertFalse(NativeKeyguardSceneEligibility.isBouncerOrOccludedTransitionOrSettling(
                unlockedGone, 7_050L, 280L));
        assertFalse(NativeKeyguardSceneEligibility.isBouncerActiveOrRecentlyExiting(
                unlockedGone, 7_050L, 450L));
    }

    @Test
    public void occludedReturnActiveOrSettlingCoversTimerAlarmCallReturnOnly() {
        NativeKeyguardSceneEligibility gate = new NativeKeyguardSceneEligibility();

        NativeKeyguardSceneEligibility.Snapshot occludedReturnStarted = gate.observe(
                "OCCLUDED", "LOCKSCREEN", 0.0f, "STARTED", "owner", "alarm-end", 10_000L);
        assertTrue(NativeKeyguardSceneEligibility.isOccludedReturnActiveOrSettling(
                occludedReturnStarted, 10_010L, 450L));

        NativeKeyguardSceneEligibility.Snapshot occludedReturnRunning = gate.observe(
                "OCCLUDED", "LOCKSCREEN", 0.5f, "RUNNING", "owner", "alarm-end", 10_100L);
        assertTrue(NativeKeyguardSceneEligibility.isOccludedReturnActiveOrSettling(
                occludedReturnRunning, 10_120L, 450L));

        NativeKeyguardSceneEligibility.Snapshot occludedReturnFinished = gate.observe(
                "OCCLUDED", "LOCKSCREEN", 1.0f, "FINISHED", "owner", "alarm-end", 10_200L);
        assertTrue(NativeKeyguardSceneEligibility.isOccludedReturnActiveOrSettling(
                occludedReturnFinished, 10_500L, 450L));
        assertFalse(NativeKeyguardSceneEligibility.isOccludedReturnActiveOrSettling(
                occludedReturnFinished, 10_700L, 450L));

        NativeKeyguardSceneEligibility.Snapshot normalWake = gate.observe(
                "AOD", "LOCKSCREEN", 1.0f, "FINISHED", "owner", "wake", 11_000L);
        assertFalse(NativeKeyguardSceneEligibility.isOccludedReturnActiveOrSettling(
                normalWake, 11_050L, 450L));
    }
}
