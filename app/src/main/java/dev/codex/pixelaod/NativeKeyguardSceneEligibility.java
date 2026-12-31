package dev.codex.pixelaod;

/**
 * Read-only normalization of Android/SystemUI Keyguard transition semantics.
 *
 * <p>The adapter deliberately stores only string-normalized state from the vendor SystemUI class
 * loader so the module does not acquire a compile-time dependency on SystemUI implementation
 * classes. Unknown or unsupported inputs return no authoritative decision and preserve the
 * existing fallback behavior.</p>
 */
final class NativeKeyguardSceneEligibility {
    enum Scene {
        OFF,
        DOZING,
        DREAMING,
        AOD,
        ALTERNATE_BOUNCER,
        PRIMARY_BOUNCER,
        LOCKSCREEN,
        GLANCEABLE_HUB,
        GONE,
        OCCLUDED,
        UNKNOWN
    }

    enum Phase {
        STARTED,
        RUNNING,
        FINISHED,
        CANCELED,
        UNKNOWN
    }

    private long generation;
    private Scene from = Scene.UNKNOWN;
    private Scene to = Scene.UNKNOWN;
    private Phase phase = Phase.UNKNOWN;
    private float value = Float.NaN;
    private String owner = "unknown";
    private String source = "none";
    private long lastBouncerActivityUptimeMs = Long.MIN_VALUE;
    private long lastBouncerOrOccludedActivityUptimeMs = Long.MIN_VALUE;

    synchronized Snapshot observe(String fromName, String toName, float transitionValue,
            String phaseName, String ownerName, String eventSource) {
        return observe(fromName, toName, transitionValue, phaseName, ownerName, eventSource,
                currentUptimeMillisSafe());
    }

    synchronized Snapshot observe(String fromName, String toName, float transitionValue,
            String phaseName, String ownerName, String eventSource, long nowUptimeMs) {
        generation++;
        from = parseScene(fromName);
        to = parseScene(toName);
        phase = parsePhase(phaseName);
        value = normalizeProgress(transitionValue);
        owner = normalize(ownerName);
        source = normalize(eventSource);
        if (isBouncerScene(from) || isBouncerScene(to)) {
            lastBouncerActivityUptimeMs = nowUptimeMs;
        }
        if (isBouncerOrOccludedScene(from) || isBouncerOrOccludedScene(to)) {
            lastBouncerOrOccludedActivityUptimeMs = nowUptimeMs;
        }
        return snapshotLocked();
    }

    synchronized Snapshot snapshot() {
        return snapshotLocked();
    }

    synchronized boolean allowsPresentationFallbackTrue() {
        Boolean decision = presentationDecision(from, to, phase);
        return decision == null || decision;
    }

    private Snapshot snapshotLocked() {
        Boolean allowed = presentationDecision(from, to, phase);
        return new Snapshot(generation, from, to, phase, value, owner, source, allowed,
                lastBouncerActivityUptimeMs, lastBouncerOrOccludedActivityUptimeMs);
    }

    static Boolean presentationDecision(Scene from, Scene to, Phase phase) {
        if (phase == null || phase == Phase.UNKNOWN) {
            return null;
        }
        if (phase == Phase.FINISHED) {
            return sceneEligibility(to);
        }
        if (phase == Phase.CANCELED) {
            return sceneEligibility(from);
        }

        Boolean fromAllowed = sceneEligibility(from);
        Boolean toAllowed = sceneEligibility(to);
        if (Boolean.FALSE.equals(fromAllowed) || Boolean.FALSE.equals(toAllowed)) {
            return false;
        }
        if (Boolean.TRUE.equals(fromAllowed) && Boolean.TRUE.equals(toAllowed)) {
            return true;
        }
        return null;
    }

    static boolean supportsNonLockscreenAodBypass(Scene from, Scene to, Phase phase) {
        if (phase == null || phase == Phase.UNKNOWN || phase == Phase.CANCELED) {
            return false;
        }
        if (phase == Phase.FINISHED && to == Scene.GONE) {
            return true;
        }
        return (from == Scene.GONE || from == Scene.OCCLUDED)
                && (to == Scene.DOZING || to == Scene.AOD);
    }

    static boolean isOccludedToAmbientTransition(Scene from, Scene to, Phase phase) {
        if (phase == null || phase == Phase.UNKNOWN || phase == Phase.CANCELED) {
            return false;
        }
        return from == Scene.OCCLUDED && isAmbientScene(to);
    }

    static boolean allowsNonInteractiveOccludedAmbient(Snapshot scene, boolean deviceInteractive,
            boolean aodClockRender) {
        if (scene == null || deviceInteractive || !aodClockRender) {
            return false;
        }
        if (scene.phase == Phase.FINISHED && scene.to == Scene.OCCLUDED) {
            return true;
        }
        if (scene.phase == Phase.CANCELED && scene.from == Scene.OCCLUDED) {
            return true;
        }
        return isOccludedToAmbientTransition(scene.from, scene.to, scene.phase);
    }
    static boolean becameIneligible(Boolean before, Boolean after) {
        return !Boolean.FALSE.equals(before) && Boolean.FALSE.equals(after);
    }

    static boolean becameEligible(Boolean before, Boolean after) {
        return Boolean.FALSE.equals(before) && Boolean.TRUE.equals(after);
    }

    static boolean isDozePresentationTransition(Scene from, Scene to) {
        if (from == null || to == null || from == Scene.UNKNOWN || to == Scene.UNKNOWN) {
            return false;
        }
        if (!Boolean.TRUE.equals(sceneEligibility(from))
                || !Boolean.TRUE.equals(sceneEligibility(to))) {
            return false;
        }
        return isAmbientScene(from) || isAmbientScene(to);
    }

    static boolean isBouncerScene(Scene scene) {
        return scene == Scene.PRIMARY_BOUNCER || scene == Scene.ALTERNATE_BOUNCER;
    }

    static boolean isBouncerOrOccludedScene(Scene scene) {
        return isBouncerScene(scene) || scene == Scene.OCCLUDED;
    }

    static boolean isBouncerOrOccludedTransitionOrSettling(Snapshot snapshot,
            long nowUptimeMs, long settleWindowMs) {
        if (snapshot == null) {
            return false;
        }
        if (snapshot.phase == Phase.STARTED || snapshot.phase == Phase.RUNNING) {
            if (isBouncerOrOccludedScene(snapshot.from) || isBouncerOrOccludedScene(snapshot.to)) {
                return true;
            }
        } else if (snapshot.phase == Phase.FINISHED) {
            if (isBouncerOrOccludedScene(snapshot.to)) {
                return true;
            }
            if (snapshot.to == Scene.GONE || isAmbientScene(snapshot.to)
                    || snapshot.to == Scene.OFF) {
                return false;
            }
        } else if (snapshot.phase == Phase.CANCELED && isBouncerOrOccludedScene(snapshot.from)) {
            return true;
        }
        if (settleWindowMs > 0L
                && snapshot.lastBouncerOrOccludedActivityUptimeMs != Long.MIN_VALUE) {
            long elapsed = nowUptimeMs - snapshot.lastBouncerOrOccludedActivityUptimeMs;
            return elapsed >= 0L && elapsed <= settleWindowMs;
        }
        return false;
    }

    static boolean isOccludedReturnActiveOrSettling(Snapshot snapshot,
            long nowUptimeMs, long graceWindowMs) {
        if (snapshot == null) {
            return false;
        }
        if (snapshot.from == Scene.OCCLUDED && snapshot.to == Scene.LOCKSCREEN) {
            if (snapshot.phase == Phase.STARTED || snapshot.phase == Phase.RUNNING) {
                return true;
            }
            if (snapshot.phase == Phase.FINISHED
                    && graceWindowMs > 0L
                    && snapshot.lastBouncerOrOccludedActivityUptimeMs != Long.MIN_VALUE) {
                long elapsed = nowUptimeMs - snapshot.lastBouncerOrOccludedActivityUptimeMs;
                return elapsed >= 0L && elapsed <= graceWindowMs;
            }
        }
        return false;
    }

    static boolean isBouncerActiveOrRecentlyExiting(Snapshot snapshot,
            long nowUptimeMs, long graceWindowMs) {
        if (snapshot == null) {
            return false;
        }
        if (snapshot.phase == Phase.STARTED || snapshot.phase == Phase.RUNNING) {
            if (isBouncerScene(snapshot.from) || isBouncerScene(snapshot.to)) {
                return true;
            }
        } else if (snapshot.phase == Phase.FINISHED) {
            if (isBouncerScene(snapshot.to)) {
                return true;
            }
            if (snapshot.to == Scene.GONE || isAmbientScene(snapshot.to)
                    || snapshot.to == Scene.OFF) {
                return false;
            }
        } else if (snapshot.phase == Phase.CANCELED && isBouncerScene(snapshot.from)) {
            return true;
        }
        if (graceWindowMs > 0L && snapshot.lastBouncerActivityUptimeMs != Long.MIN_VALUE) {
            long elapsed = nowUptimeMs - snapshot.lastBouncerActivityUptimeMs;
            return elapsed >= 0L && elapsed <= graceWindowMs;
        }
        return false;
    }

    private static long currentUptimeMillisSafe() {
        try {
            long uptime = android.os.SystemClock.uptimeMillis();
            if (uptime > 0L) {
                return uptime;
            }
        } catch (Throwable ignored) {
        }
        return System.nanoTime() / 1_000_000L;
    }

    private static boolean isAmbientScene(Scene scene) {
        return scene == Scene.AOD || scene == Scene.DOZING;
    }

    private static Boolean sceneEligibility(Scene scene) {
        if (scene == null || scene == Scene.UNKNOWN) {
            return null;
        }
        switch (scene) {
            case LOCKSCREEN:
            case AOD:
            case DOZING:
                return true;
            case OFF:
            case DREAMING:
            case ALTERNATE_BOUNCER:
            case PRIMARY_BOUNCER:
            case GLANCEABLE_HUB:
            case GONE:
            case OCCLUDED:
                return false;
            default:
                return null;
        }
    }

    private static Scene parseScene(String value) {
        String normalized = normalize(value).toUpperCase(java.util.Locale.US);
        if ("UNDEFINED".equals(normalized) || "NULL".equals(normalized)) {
            return Scene.UNKNOWN;
        }
        try {
            return Scene.valueOf(normalized);
        } catch (IllegalArgumentException ignored) {
            return Scene.UNKNOWN;
        }
    }

    private static Phase parsePhase(String value) {
        String normalized = normalize(value).toUpperCase(java.util.Locale.US);
        try {
            return Phase.valueOf(normalized);
        } catch (IllegalArgumentException ignored) {
            return Phase.UNKNOWN;
        }
    }

    private static float normalizeProgress(float progress) {
        if (Float.isNaN(progress) || Float.isInfinite(progress)) {
            return Float.NaN;
        }
        return Math.max(0.0f, Math.min(1.0f, progress));
    }

    private static String normalize(String value) {
        if (value == null || value.trim().isEmpty()) {
            return "unknown";
        }
        return value.trim();
    }

    static final class Snapshot {
        final long generation;
        final Scene from;
        final Scene to;
        final Phase phase;
        final float value;
        final String owner;
        final String source;
        final Boolean presentationAllowed;
        final long lastBouncerActivityUptimeMs;
        final long lastBouncerOrOccludedActivityUptimeMs;

        Snapshot(long generation, Scene from, Scene to, Phase phase, float value,
                String owner, String source, Boolean presentationAllowed) {
            this(generation, from, to, phase, value, owner, source, presentationAllowed,
                    Long.MIN_VALUE, Long.MIN_VALUE);
        }

        Snapshot(long generation, Scene from, Scene to, Phase phase, float value,
                String owner, String source, Boolean presentationAllowed,
                long lastBouncerActivityUptimeMs, long lastBouncerOrOccludedActivityUptimeMs) {
            this.generation = generation;
            this.from = from;
            this.to = to;
            this.phase = phase;
            this.value = value;
            this.owner = owner;
            this.source = source;
            this.presentationAllowed = presentationAllowed;
            this.lastBouncerActivityUptimeMs = lastBouncerActivityUptimeMs;
            this.lastBouncerOrOccludedActivityUptimeMs = lastBouncerOrOccludedActivityUptimeMs;
        }

        boolean hasAuthoritativeDecision() {
            return presentationAllowed != null;
        }

        boolean allowsPresentationFallbackTrue() {
            return presentationAllowed == null || presentationAllowed;
        }

        boolean isDozePresentationTransition() {
            return NativeKeyguardSceneEligibility.isDozePresentationTransition(from, to);
        }

        boolean supportsNonLockscreenAodBypass() {
            return NativeKeyguardSceneEligibility.supportsNonLockscreenAodBypass(from, to, phase);
        }

        boolean isOccludedToAmbientTransition() {
            return NativeKeyguardSceneEligibility.isOccludedToAmbientTransition(from, to, phase);
        }

        String describe() {
            return "generation=" + generation
                    + ",from=" + from
                    + ",to=" + to
                    + ",phase=" + phase
                    + ",value=" + (Float.isNaN(value) ? "unknown" : value)
                    + ",presentationAllowed="
                    + (presentationAllowed == null ? "fallback" : presentationAllowed)
                    + ",owner=" + owner
                    + ",source=" + source;
        }
    }
}
