package dev.codex.pixelaod;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * PRIMARY ClockPlugin bridge.
 *
 * <p>This controller owns a separate host map and only observes the narrow OPlus lifecycle seam.
 * It never constructs a legacy host and attaches/suppresses native visuals in one main-thread
 * transaction.</p>
 */
final class PixelClockPluginHostController {
    private static final String CLOCK_PLUGIN_CLASS = "com.oplus.keyguard.plugin.ClockPlugin";
    private static final String KEYGUARD_PLUGIN_CLASS = "com.oplus.keyguard.plugin.KeyguardPlugin";
    private static final String KEYGUARD_PLUGIN_CMD_CLOCK_STATE = "onClockStateChanged";
    private static final String KEYGUARD_PLUGIN_CMD_SET_STYLE_DATA = "setStyleData";
    private static final String KEYGUARD_PLUGIN_CMD_TRANS_FROM = "transFrom";
    private static final String KEYGUARD_PLUGIN_CMD_RELEASE = "release";
    private static final String KEYGUARD_PLUGIN_KEY_UI_STATE = "uiState";
    private static final String KEYGUARD_PLUGIN_KEY_CLOCK_SIZE = "clockSize";
    private static final String KEYGUARD_PLUGIN_KEY_IS_ANIM = "isAnim";
    private static final String BIG_CLOCK_LOGICAL_PACKAGE = "com.oplus.keyguard.clock.big";
    static final String HOST_TAG = "dev.codex.pixelaod.PIXEL_CLOCK_PLUGIN_HOST";
    private static final String NATIVE_VISUAL_CONTAINER_CLASS =
            "com.oplus.keyguard.clock.big.widget.MyCustomizedFrameLayout";
    private static final int VIEW_CLOCK_TIME = 1;
    private static final int VIEW_DATE_MESSAGE = 11;
    private static final PixelClockPresentationModel.AodContent DEFAULT_AOD_CONTENT =
            PixelClockPresentationModel.AodContent.none();

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);
    private static final Set<Method> HOOKED_METHODS =
            Collections.newSetFromMap(new WeakHashMap<Method, Boolean>());
    private static final Set<Class<?>> NATIVE_DRAW_HOOKED_CLASSES =
            Collections.newSetFromMap(new WeakHashMap<Class<?>, Boolean>());
    private static final Set<ClassLoader> NATIVE_DRAW_UNAVAILABLE_LOADERS =
            Collections.newSetFromMap(new WeakHashMap<ClassLoader, Boolean>());
    private static final Set<Object> PENDING_PLUGINS = Collections.newSetFromMap(new WeakHashMap<Object, Boolean>());
    // A weak-key map with strong HostRecord values still roots the entire view tree through
    // HostRecord.root/host. The index is weak on both sides; the live host owns its record tag.
    private static final WeakHostRegistry<ViewGroup, HostRecord> HOSTS =
            new WeakHostRegistry<>();
    private static final Map<View, WeakReference<HostRecord>> NATIVE_DRAW_BINDINGS =
            Collections.synchronizedMap(new WeakHashMap<View, WeakReference<HostRecord>>());
    private static final Map<Object, KeyguardPluginState> KEYGUARD_PLUGIN_STATES =
            Collections.synchronizedMap(new WeakHashMap<Object, KeyguardPluginState>());
    private static final Set<Object> ROOT_UNAVAILABLE_LOGGED =
            Collections.newSetFromMap(new WeakHashMap<Object, Boolean>());
    private static final Set<String> NON_BIG_PACKAGE_LOGGED =
            Collections.synchronizedSet(new java.util.HashSet<String>());
    private static final int MAX_NON_BIG_PACKAGE_LOGS = 16;
    private static long nextHostGeneration;

    private static volatile boolean hooksInstalled;
    private static volatile ClassLoader hookClassLoader;
    private PixelClockPluginHostController() {
    }

    static void install(Context context, ClassLoader classLoader) {
        if (!INSTALLED.compareAndSet(false, true)) {
            return;
        }
        hookClassLoader = classLoader;
        try {
            Class<?> pluginClass = ModernHookBridge.findClass(CLOCK_PLUGIN_CLASS, classLoader);
            String activeClass = pluginClass.getName();
            int hooks = hookPluginClass(pluginClass);
            if (hooks == 0) {
                try {
                    Class<?> keyguardPluginClass = ModernHookBridge.findClass(
                            KEYGUARD_PLUGIN_CLASS, classLoader);
                    int keyguardHooks = hookKeyguardPluginClass(keyguardPluginClass);
                    if (keyguardHooks > 0) {
                        hooks = keyguardHooks;
                        activeClass = keyguardPluginClass.getName();
                    }
                } catch (ClassNotFoundException ignored) {
                    // Pre-ColorOS 17 SystemUI does not ship KeyguardPlugin.
                }
            }
            hooksInstalled = hooks > 0;
            PixelClockSemanticAdapter.install(context, classLoader,
                    () -> refreshAll("Pixel-semantic-data"));
            PixelAodLog.i("Pixel clock persistent-host hooks installed=" + hooksInstalled
                    + " methods=" + hooks + " class=" + activeClass
                    + " sdk=" + android.os.Build.VERSION.SDK_INT
                    + " display=" + android.os.Build.DISPLAY
                    + " rendererMode=PRIMARY");
            if (hooks == 0) {
                PixelAodLog.i("Pixel ClockPlugin declared methods (0 matched): "
                        + describePluginMethods(pluginClass));
            }
        } catch (Throwable t) {
            hooksInstalled = false;
            PixelAodLog.i("Pixel ClockPlugin path unavailable class=" + CLOCK_PLUGIN_CLASS
                    + " sdk=" + android.os.Build.VERSION.SDK_INT
                    + " display=" + android.os.Build.DISPLAY
                    + " error=" + t.getClass().getSimpleName() + ": " + t.getMessage());
            PixelAodLog.log("Pixel ClockPlugin path unavailable", t);
        }
    }

    static boolean isHookInstalled() {
        return hooksInstalled;
    }

    /** Scene currently drawn by the lockscreen clock, or null when no host is attached. */
    static PixelClockPresentationModel.Scene currentVisualScene() {
        for (HostRecord record : snapshotRecords()) {
            if (record.host.getParent() == record.root
                    && PrimaryDisplayPolicy.isPrimary(record.root)
                    && record.host.presentation() != null) {
                return record.host.presentation().visualScene();
            }
        }
        return null;
    }

    static boolean hasValidatedHost() {
        for (HostRecord record : snapshotRecords()) {
            if (record.host.getParent() == record.root) {
                return true;
            }
        }
        return false;
    }

    /**
     * The stock OPlus notification Peek owns a transient full-screen drawing surface. On current
     * OOS it can replace or occlude the ordinary AOD surface even while the canonical Pixel host
     * remains logically dozing. Mirror only that ambient host after OPlus draws its own card.
     * No View is reparented and no second AOD lifecycle is created.
     */
    static boolean drawAodIntoNativePeekSurface(
            Canvas canvas, View nativeSurface, String source) {
        if (canvas == null || nativeSurface == null) {
            return false;
        }
        HostRecord candidate = null;
        for (HostRecord record : snapshotRecords()) {
            if (record == null || record.host.getParent() != record.root
                    || !PrimaryDisplayPolicy.isPrimary(record.root)
                    || record.host.getWidth() <= 0 || record.host.getHeight() <= 0
                    || record.host.presentation() == null
                    || !record.host.presentation().dozing()) {
                continue;
            }
            if (isSameOrAncestor(record.host, nativeSurface)
                    || isSameOrAncestor(nativeSurface, record.host)) {
                continue;
            }
            if (candidate == null || record.generation > candidate.generation) {
                candidate = record;
            }
        }
        if (candidate == null) {
            return false;
        }

        int[] nativeLocation = new int[2];
        int[] hostLocation = new int[2];
        int saveCount = canvas.save();
        try {
            nativeSurface.getLocationOnScreen(nativeLocation);
            candidate.host.getLocationOnScreen(hostLocation);
            canvas.translate(hostLocation[0] - nativeLocation[0],
                    hostLocation[1] - nativeLocation[1]);
            candidate.host.draw(canvas);
            return true;
        } catch (Throwable failure) {
            PixelAodLog.log("failed to composite module AOD into native OPlus Peek"
                    + " source=" + source, failure);
            return false;
        } finally {
            canvas.restoreToCount(saveCount);
        }
    }

    /**
     * Data refresh only. Do not re-run ClockPlugin presentation state from unrelated
     * notification/weather/policy callbacks; presentation changes belong to loadPluginReal/render.
     */

    static void refreshAll(String source) {
        runOnMain(() -> {
            PixelClockSemanticAdapter.Snapshot interactiveSemantic = null;
            PixelClockSemanticAdapter.Snapshot dozingSemantic = null;
            for (HostRecord record : snapshotRecords()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                record.host.refreshStyleFromSettings(source + "#style-refresh");
                record.host.onTimeTick(source + "#data-refresh");
                boolean dozing = record.host.presentation().dozing();
                PixelClockSemanticAdapter.Snapshot semantic;
                if (dozing) {
                    if (dozingSemantic == null) {
                        dozingSemantic = PixelClockSemanticAdapter.snapshot(
                                record.root.getContext(), true);
                    }
                    semantic = dozingSemantic;
                } else {
                    if (interactiveSemantic == null) {
                        interactiveSemantic = PixelClockSemanticAdapter.snapshot(
                                record.root.getContext(), false);
                    }
                    semantic = interactiveSemantic;
                }
                applySemanticData(record, semantic, source + "#semantic-only");
                if (semantic != null && dozing) {
                    PixelClockPresentationModel.AodContent currentContent =
                            record.host.presentation().content();
                    if (PixelClockAodTransitionPolicy.shouldRetargetLiveContent(
                            currentContent, semantic.content)) {
                        record.host.setLiveAodContent(semantic.content, true,
                                source + "#semantic-content");
                    }
                }
            }
            LockscreenStackPositionController.requestRefresh(source + "#pixel-refresh");
        });
    }

    static void onPixelPeekOverlayChanged(String source) {
        runOnMain(() -> {
            for (HostRecord record : snapshotRecords()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                record.host.onPixelPeekOverlayChanged(source);
            }
        });
    }

    /**
     * Ensures the primary ambient Pixel clock host is visible and in dozing state when a
     * transient screen-off notification Peek activates (e.g. after Power Saving timeout or
     * screen-off from an unlocked app where native ClockPlugin#render(AOD) has not fired).
     */
    static void ensureAmbientClockVisibleForPeek(String source) {
        runOnMain(() -> {
            if (PixelAodClockView.isPocketGuardActive()
                    || PixelAodRuntimeState.isDirectGoneHandoffActive()) {
                return;
            }
            HostRecord best = null;
            for (HostRecord record : snapshotRecords()) {
                if (record == null || record.host.getParent() != record.root
                        || !PrimaryDisplayPolicy.isPrimary(record.root)) {
                    continue;
                }
                if (best == null || record.generation > best.generation) {
                    best = record;
                }
            }
            if (best == null) {
                return;
            }
            Context context = best.root.getContext();
            if (context == null || PixelAodRuntimeState.isDeviceInteractive(context)) {
                return;
            }
            if (!PixelAodClockView.shouldApplyModuleAodNow(context, source + "#peek-clock")) {
                return;
            }
            boolean wasHidden = best.host.getVisibility() != View.VISIBLE;
            boolean wasNotDozing = best.host.presentation() == null
                    || !best.host.presentation().dozing();
            best.suppressNativeDraw = true;
            restoreHostAncestors(best, source + "#peek-clock");
            suppressNativeVisuals(best);
            if (wasNotDozing) {
                PixelClockSemanticAdapter.Snapshot semantic =
                        PixelClockSemanticAdapter.snapshot(context);
                applySemanticData(best, semantic, source + "#peek-semantic");
                PixelClockPresentationModel.AodContent content = semantic != null
                        ? semantic.content : DEFAULT_AOD_CONTENT;
                PixelClockPresentationModel ambientModel = new PixelClockPresentationModel(
                        PixelClockPresentationModel.Scene.LARGE, true, true, content);
                best.host.present(ambientModel, false, source + "#peek-wake");
                best.host.onTimeTick(source + "#peek-wake");
            }
            if (wasHidden || wasNotDozing) {
                best.host.setPrimaryVisible(true, source + "#peek-clock");
                best.host.bringToFront();
                PixelAodLog.i("restored ambient Pixel clock for active Peek"
                        + " wasHidden=" + wasHidden
                        + " wasNotDozing=" + wasNotDozing
                        + " source=" + source);
            }
        });
    }

    static int peekForegroundBottomInWindow() {
        HostRecord best = null;
        for (HostRecord record : snapshotRecords()) {
            if (record == null || record.host.getParent() != record.root
                    || !PrimaryDisplayPolicy.isPrimary(record.root)
                    || record.host.getWidth() <= 0 || record.host.getHeight() <= 0) {
                continue;
            }
            if (best == null || record.generation > best.generation) {
                best = record;
            }
        }
        return best != null ? best.host.peekForegroundBottomInWindow() : 0;
    }

    static View findActivePrimaryHostView() {
        HostRecord best = null;
        for (HostRecord record : snapshotRecords()) {
            if (record == null || record.host.getParent() != record.root
                    || !PrimaryDisplayPolicy.isPrimary(record.root)) {
                continue;
            }
            if (best == null || record.generation > best.generation) {
                best = record;
            }
        }
        return best != null ? best.host : null;
    }

    static int desiredLockscreenNotificationTopInWindowPx() {
        HostRecord best = null;
        for (HostRecord record : snapshotRecords()) {
            if (record == null || record.host.getParent() != record.root
                    || !PrimaryDisplayPolicy.isPrimary(record.root)
                    || record.host.getWidth() <= 0 || record.host.getHeight() <= 0) {
                continue;
            }
            if (best == null || record.generation > best.generation) {
                best = record;
            }
        }
        return best != null ? best.host.desiredLockscreenNotificationTopInWindowPx() : 0;
    }

    static boolean isPrimaryLockscreenCompactScene() {
        HostRecord best = null;
        for (HostRecord record : snapshotRecords()) {
            if (record == null || record.host.getParent() != record.root
                    || !PrimaryDisplayPolicy.isPrimary(record.root)) {
                continue;
            }
            if (best == null || record.generation > best.generation) {
                best = record;
            }
        }
        if (best == null || best.host.presentation() == null) {
            return false;
        }
        PixelClockPresentationModel model = best.host.presentation();
        return !model.dozing()
                && model.visualScene() != PixelClockPresentationModel.Scene.LARGE;
    }

    static boolean isPrimaryLockscreenLargeScene() {
        HostRecord best = null;
        for (HostRecord record : snapshotRecords()) {
            if (record == null || record.host.getParent() != record.root
                    || !PrimaryDisplayPolicy.isPrimary(record.root)) {
                continue;
            }
            if (best == null || record.generation > best.generation) {
                best = record;
            }
        }
        if (best == null || best.host.presentation() == null) {
            return false;
        }
        PixelClockPresentationModel model = best.host.presentation();
        return !model.dozing()
                && model.visualScene() == PixelClockPresentationModel.Scene.LARGE;
    }

    static void onLockscreenNotificationContentChanged(boolean hasVisibleContent, String source) {
        runOnMain(() -> {
            for (HostRecord record : snapshotRecords()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                Context context = record.root.getContext();
                if (context == null || !PixelAodRuntimeState.isDeviceInteractive(context)) {
                    continue;
                }
                PixelClockPresentationModel current = record.host.presentation();
                if (current != null && current.dozing()) {
                    continue;
                }
                if (hasVisibleContent) {
                    if (current != null
                            && current.visualScene() != PixelClockPresentationModel.Scene.LARGE) {
                        continue;
                    }
                } else {
                    if (!record.forcedCompactByLockscreenContent) {
                        continue;
                    }
                    record.forcedCompactByLockscreenContent = false;
                }
                Object plugin = record.plugin != null ? record.plugin.get() : null;
                if (plugin == null) {
                    continue;
                }
                syncHost(record, plugin,
                        source + "#lockscreen-content-" + hasVisibleContent, true);
            }
        });
    }

    static void setPocketGuard(boolean blocked, String source) {
        runOnMain(() -> {
            int hidden = 0;
            int restored = 0;
            for (HostRecord record : snapshotRecords()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                if (blocked) {
                    record.host.setPrimaryVisible(false, source + "#pocket-near");
                    hidden++;
                    continue;
                }
                Context context = record.root.getContext();
                if (context == null || PixelAodRuntimeState.isDeviceInteractive(context)
                        || !PixelAodClockView.isAodActive()) {
                    continue;
                }
                record.host.setPrimaryVisible(true, source + "#pocket-far");
                restored++;
            }
            PixelAodLog.i("Pixel pocket guard presentation"
                    + " blocked=" + blocked
                    + " hiddenHosts=" + hidden
                    + " restoredHosts=" + restored
                    + " source=" + source);
        });
    }

    /**
     * ClockPlugin render remains the primary AOD-to-lockscreen presentation owner. Waking before
     * a pre-armed non-lockscreen AOD has reached a real AOD state also cancels that pre-arm so a
     * later normal lockscreen render cannot inherit it. Native LOCKSCREEN FINISHED is only a
     * safety net for the proven case where that render is late or absent.
     */
    static void prepareAodToLockscreenTransition(String source) {
        runOnMain(() -> {
            int cleared = 0;
            for (HostRecord record : snapshotRecords()) {
                if (record != null && (record.nonLockscreenAodPrearmed
                        || record.nonLockscreenAodSceneGateBypass)) {
                    record.nonLockscreenAodPrearmed = false;
                    record.nonLockscreenAodSceneGateBypass = false;
                    record.nonLockscreenAodTransitionMode =
                            NonLockscreenAodTransitionPolicy.Mode.ANIMATED;
                    record.prearmedAodScene = null;
                    cleared++;
                }
            }
            PixelAodLog.log("Pixel AOD exit pre-arm ignored rendererMode=PRIMARY"
                    + " owner=ClockPlugin#render"
                    + " clearedNonLockscreenPrearms=" + cleared
                    + " source=" + source);
        });
    }

    /**
     * The screen-off-from-unlocked path must park the persistent host on its normalized first
     * frame before OPlus starts exposing the keyguard/AOD root. OPlus can publish one or more
     * stale UNLOCKED/KEYGUARD renders between dispatchStartedGoingToSleep and the real AOD render;
     * those renders must not animate the parked host away from this baseline.
     */
    /**
     * Native DOZING/AOD -> LOCKSCREEN FINISHED is authoritative enough to repair a stale
     * persistent child after the normal ClockPlugin render missed its deadline. Do nothing when
     * the host already settled: the regular render keeps full ownership of the accepted exit
     * animation. Prefer the last real lockscreen scene over the current AOD clock-size tracker,
     * because notification content can transiently force the AOD visual scene to SMALL.
     */
    static void repairFinishedAodToLockscreen(String source) {
        runOnMain(() -> {
            int repaired = 0;
            int alreadySettled = 0;
            int held = 0;
            int rememberedScene = 0;
            int trackerFallback = 0;
            int pendingExitAnimation = 0;
            for (HostRecord record : snapshotRecords()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                boolean hostDozing = record.host.presentation().dozing();
                boolean exitAnimationPending = record.host.hasPendingAodToLockscreenAnimation();
                if (!PixelClockAodExitTransitionPolicy.shouldRepairStaleHost(
                        hostDozing, exitAnimationPending)) {
                    alreadySettled++;
                    continue;
                }
                if (!PixelAodRuntimeState.isDeviceInteractive(record.root.getContext())
                        || PixelAodHook.isAodBiometricTouchSuppressingWake()) {
                    held++;
                    continue;
                }
                if (exitAnimationPending) {
                    pendingExitAnimation++;
                }

                PixelClockPresentationModel.Scene scene = record.lastLockscreenScene;
                if (scene != null) {
                    rememberedScene++;
                } else {
                    Object plugin = record.plugin != null ? record.plugin.get() : null;
                    RenderState renderState = plugin != null
                            ? readRenderState(plugin, false) : null;
                    Integer clockSizeState = renderState != null
                            ? renderState.clockSizeState : null;
                    clockSizeState = PixelClockPluginPresentationMapper
                            .resolveEffectiveLockscreenClockSizeState(
                                    PixelClockPluginPresentationMapper.UI_STATE_KEYGUARD,
                                    clockSizeState,
                                    LockscreenStackPositionController.hasVisibleLockscreenContent());
                    PixelClockPluginPresentationMapper.Mapping mapping =
                            PixelClockPluginPresentationMapper.forcedLockscreenEntry(
                                    clockSizeState, false, DEFAULT_AOD_CONTENT);
                    PixelClockPresentationModel mapped = mapping.presentation();
                    if (mapping.action() == PixelClockPluginPresentationMapper.Action.PRESENT
                            && mapped != null) {
                        scene = mapped.requestedScene();
                        trackerFallback++;
                    }
                }

                if (scene == null) {
                    held++;
                    continue;
                }

                PixelClockPresentationModel next = new PixelClockPresentationModel(
                        scene, false, false, DEFAULT_AOD_CONTENT);
                record.lastLockscreenScene = scene;
                record.aodExitHandoffPending = false;
                record.host.preloadLockscreenReturn(
                        next, source + "#native-finished-stale-aod");
                repaired++;
            }
            PixelAodLog.i("Pixel finished AOD exit safety-net rendererMode=PRIMARY"
                    + " repairedHosts=" + repaired
                    + " alreadySettledHosts=" + alreadySettled
                    + " heldHosts=" + held
                    + " rememberedScene=" + rememberedScene
                    + " trackerFallback=" + trackerFallback
                    + " pendingExitAnimation=" + pendingExitAnimation
                    + " source=" + source);
        });
    }

    static void prepareNonLockscreenAodEntry(String source) {
        runOnMain(() -> prepareNonLockscreenAodEntryOnMain(source));
    }

    /**
     * Binder onStartedGoingToSleep arrives before the first stale ClockPlugin render on OPlus.
     * From that binder thread, enqueue this once at the front of the main queue so the normalized
     * first frame is parked before an already-queued UNLOCKED render can start a 550 ms morph.
     */
    static void prepareNonLockscreenAodEntryEarly(String source) {
        runOnMainFront(() -> prepareNonLockscreenAodEntryOnMain(source));
    }

    private static void prepareNonLockscreenAodEntryOnMain(String source) {
        for (HostRecord record : snapshotRecords()) {
            if (record == null || record.host.getParent() != record.root) {
                continue;
            }
            Context context = record.root.getContext();
            if (context == null) {
                continue;
            }
            if (!PixelClockNonLockscreenAodPrearmPolicy.shouldPrepare(
                    record.nonLockscreenAodPrearmed)) {
                PixelAodLog.log("pixel-non-lockscreen-prearm-idempotent", () ->
                        "Pixel non-lockscreen AOD pre-arm already active"
                                + " rendererMode=PRIMARY"
                                + " rootId=" + identity(record.root)
                                + " parkedScene=" + record.prearmedAodScene
                                + " source=" + source);
                continue;
            }
            PixelClockSemanticAdapter.Snapshot semantic =
                    PixelClockSemanticAdapter.snapshot(context);
            applySemanticData(record, semantic, source + "#pre-aod-data#semantic");
            PixelClockPresentationModel.AodContent content = semantic != null
                    ? semantic.content : DEFAULT_AOD_CONTENT;
            PixelClockPresentationModel normalizedEntry =
                    PixelClockAodEntryNormalizationPolicy.normalizeUnlockedEntry(
                            new PixelClockPresentationModel(
                                    PixelClockPresentationModel.Scene.LARGE,
                                    true,
                                    true,
                                    content));
            NonLockscreenAodTransitionPolicy.Mode transitionMode =
                    NonLockscreenAodTransitionPolicy.resolve(context);
            if (NonLockscreenAodTransitionPolicy.isDirectFinal(transitionMode)) {
                record.host.prearmNonLockscreenAodFinalEntry(
                        normalizedEntry, source + "#prearm-final-frame");
            } else {
                record.host.prearmNonLockscreenAodEntry(
                        normalizedEntry, source + "#prearm-first-frame");
            }
            record.nonLockscreenAodPrearmed = true;
            record.nonLockscreenAodSceneGateBypass = true;
            record.nonLockscreenAodTransitionMode = transitionMode;
            record.prearmedAodScene = normalizedEntry.requestedScene();
            PixelAodLog.log("Pixel non-lockscreen AOD first frame pre-armed"
                    + " rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " scene=" + normalizedEntry.requestedScene()
                    + " contentKind=" + normalizedEntry.content().kind()
                    + " transitionMode=" + transitionMode
                    + " sceneGateBypass=true"
                    + " source=" + source);
        }
    }

    /** External lifecycle callbacks may refresh data but must not synthesize lockscreen state. */
    static void prepareLockscreenEntry(String source) {
        refreshAll(source + "#pre-lockscreen-data");
    }

    /**
     * Native OCCLUDED/bouncer -> LOCKSCREEN is an authoritative return to the lockscreen, but the
     * ClockPlugin rendered ui-state can remain transient until the transition finishes. Normalize
     * only the module-owned persistent child while the native ClockViewRoot still owns visibility,
     * so its first revealed frame cannot expose a stale AOD weight.
     */
    static void prepareNativeLockscreenReturn(String source) {
        runOnMain(() -> {
            int prepared = 0;
            int rememberedSceneFallbacks = 0;
            int held = 0;
            for (HostRecord record : snapshotRecords()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                Object plugin = record.plugin != null ? record.plugin.get() : null;
                if (plugin == null) {
                    continue;
                }
                RenderState renderState = readRenderState(plugin, false);
                Integer clockSizeState = renderState != null
                        ? renderState.clockSizeState : null;
                boolean returnHasContent =
                        LockscreenStackPositionController.hasVisibleLockscreenContent()
                                || LockscreenStackPositionController
                                        .hasLockscreenContentForNativeReturn();
                clockSizeState = PixelClockPluginPresentationMapper
                        .resolveEffectiveLockscreenClockSizeState(
                                PixelClockPluginPresentationMapper.UI_STATE_KEYGUARD,
                                clockSizeState,
                                returnHasContent);
                PixelClockPluginPresentationMapper.Mapping mapping =
                        PixelClockPluginPresentationMapper.forcedLockscreenEntry(
                                clockSizeState, false, DEFAULT_AOD_CONTENT);
                PixelClockPresentationModel next = mapping.presentation();
                if ((mapping.action() != PixelClockPluginPresentationMapper.Action.PRESENT
                        || next == null) && record.lastLockscreenScene != null) {
                    // Clock-size trackers can be transiently unavailable while the native root is
                    // occluded. The last real non-AOD ClockPlugin scene is still authoritative for
                    // this return and avoids guessing from an AOD content-derived visual scene.
                    next = new PixelClockPresentationModel(record.lastLockscreenScene,
                            false, false, DEFAULT_AOD_CONTENT);
                    rememberedSceneFallbacks++;
                }
                if (next == null) {
                    held++;
                    continue;
                }
                record.lastLockscreenScene = next.requestedScene();
                record.host.preloadLockscreenReturn(next,
                        source + "#native-lockscreen-return");
                prepared++;
            }
            PixelAodLog.i("Pixel native lockscreen return preloaded rendererMode=PRIMARY"
                    + " preparedHosts=" + prepared
                    + " rememberedSceneFallbacks=" + rememberedSceneFallbacks
                    + " heldHosts=" + held
                    + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility()
                    + "}"
                    + " source=" + source);
        });
    }

    static void suppressForDirectGone(String source) {
        runOnMain(() -> {
            int hidden = 0;
            for (HostRecord record : snapshotRecords()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                record.nonLockscreenAodPrearmed = false;
                record.nonLockscreenAodSceneGateBypass = false;
                record.nonLockscreenAodTransitionMode =
                        NonLockscreenAodTransitionPolicy.Mode.ANIMATED;
                record.prearmedAodScene = null;
                record.aodExitHandoffPending = false;
                // Native teardown owns the real Gone transition. Keep its AOD clock suppressed
                // until teardown rather than restoring a stock clock that could flash for a frame.
                record.suppressNativeDraw = true;
                suppressNativeVisuals(record);
                record.host.setPrimaryVisible(false, source + "#direct-gone");
                hidden++;
            }
            PixelAodLog.log("Pixel direct-to-Gone suppression rendererMode=PRIMARY"
                    + " hiddenHosts=" + hidden
                    + " source=" + source);
        });
    }

    private static boolean isAodRenderState(RenderState state) {
        return state != null && state.uiState != null
                && (state.uiState == PixelClockPluginPresentationMapper.UI_STATE_AOD
                        || state.uiState == PixelClockPluginPresentationMapper.UI_STATE_PANORAMIC_AOD);
    }

    private static boolean allowsNonInteractiveOccludedAmbient(Context context,
            RenderState renderState) {
        if (context == null) {
            return false;
        }
        NativeKeyguardSceneEligibility.Snapshot scene =
                PixelAodRuntimeState.nativeKeyguardSceneSnapshot();
        boolean aodRender = isAodRenderState(renderState)
                || PixelAodClockView.isAodActive()
                || (scene != null && scene.isOccludedToAmbientTransition());
        return NativeKeyguardSceneEligibility.allowsNonInteractiveOccludedAmbient(
                scene, PixelAodRuntimeState.isDeviceInteractive(context), aodRender);
    }

    static void suppressForNativeScene(String source) {
        runOnMain(() -> {
            if (PixelAodRuntimeState.nativeKeyguardSceneUsesPixelHostVisibility()) {
                PixelAodLog.i("Pixel bouncer visibility delegated to native ClockViewRoot"
                        + " rendererMode=PRIMARY action=keep-child-state"
                        + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                        + " source=" + source);
                return;
            }
            int hidden = 0;
            for (HostRecord record : snapshotRecords()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                if (allowsNonInteractiveOccludedAmbient(record.root.getContext(), null)) {
                    PixelAodLog.i("skipped Pixel native-scene suppression for occluded ambient"
                            + " rootId=" + identity(record.root)
                            + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                            + " source=" + source);
                    continue;
                }
                suppressRecordForNativeScene(record, source);
                hidden++;
            }
            PixelAodLog.i("Pixel native-scene suppression rendererMode=PRIMARY"
                    + " hiddenHosts=" + hidden
                    + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                    + " source=" + source);
        });
    }

    private static void suppressRecordForNativeScene(HostRecord record, String source) {
        record.nonLockscreenAodPrearmed = false;
        record.nonLockscreenAodSceneGateBypass = false;
        record.nonLockscreenAodTransitionMode = NonLockscreenAodTransitionPolicy.Mode.ANIMATED;
        record.prearmedAodScene = null;
        record.aodExitHandoffPending = false;
        record.suppressNativeDraw = true;
        suppressNativeVisuals(record);
        record.host.setPrimaryVisible(false, source + "#native-scene");
    }

    private static boolean nativeSceneAllowsRecord(HostRecord record) {
        if (PixelAodRuntimeState.nativeKeyguardSceneAllowsPresentation()) {
            return true;
        }
        return record != null
                && record.nonLockscreenAodSceneGateBypass
                && PixelAodRuntimeState.nativeKeyguardSceneSupportsNonLockscreenAodBypass();
    }

    static void resyncForNativeScene(String source) {
        runOnMain(() -> {
            if (PixelAodRuntimeState.nativeKeyguardSceneUsesPixelHostVisibility()) {
                PixelAodLog.i("Pixel bouncer visibility delegated to native ClockViewRoot"
                        + " rendererMode=PRIMARY action=skip-child-resync"
                        + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                        + " source=" + source);
                return;
            }
            if (!PixelAodRuntimeState.nativeKeyguardSceneAllowsPresentation()) {
                return;
            }
            List<Object> pendingPlugins;
            synchronized (PENDING_PLUGINS) {
                pendingPlugins = new ArrayList<>(PENDING_PLUGINS);
            }
            for (Object pendingPlugin : pendingPlugins) {
                if (pendingPlugin != null) {
                    attachAndSync(pendingPlugin, source + "#pending-plugin-resync", false);
                }
            }
            int synced = 0;
            int releasedNonLockscreenBypasses = 0;
            for (HostRecord record : snapshotRecords()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                if (record.nonLockscreenAodSceneGateBypass) {
                    record.nonLockscreenAodSceneGateBypass = false;
                    releasedNonLockscreenBypasses++;
                    continue;
                }
                Object plugin = record.plugin != null ? record.plugin.get() : null;
                if (plugin == null) {
                    continue;
                }
                syncHost(record, plugin, source + "#native-scene-resync", false);
                synced++;
            }
            PixelAodLog.i("Pixel native-scene resync rendererMode=PRIMARY"
                    + " syncedHosts=" + synced
                    + " releasedNonLockscreenBypasses=" + releasedNonLockscreenBypasses
                    + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                    + " source=" + source);
        });
    }

    static PixelSmartspaceTapPolicy.Target hitTestLockscreenSmartspace(float rawX, float rawY) {
        for (HostRecord record : snapshotRecords()) {
            if (record != null && record.host != null && record.host.getParent() == record.root) {
                PixelSmartspaceTapPolicy.Target target =
                        record.host.hitTestLockscreenSmartspace(rawX, rawY);
                if (target != PixelSmartspaceTapPolicy.Target.NONE) {
                    return target;
                }
            }
        }
        return PixelSmartspaceTapPolicy.Target.NONE;
    }

    static void refreshSemanticData(String source) {
        refreshAll(source + "#semantic");
    }

    static void setAodContent(PixelClockPresentationModel.AodContent content, boolean animate,
            String source) {
        runOnMain(() -> {
            for (HostRecord record : snapshotRecords()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setAodContent(content, animate);
                    logHostState(record, source, animate, record.host.presentation());
                }
            }
        });
    }

    static void setLiveAodContent(PixelClockPresentationModel.AodContent content, boolean animate,
            String source) {
        runOnMain(() -> {
            for (HostRecord record : snapshotRecords()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setLiveAodContent(content, animate, source);
                    logHostState(record, source, animate, record.host.presentation());
                }
            }
        });
    }

    /** Data-only seam for the retained weather/date/calendar adapters planned for Slice 3. */
    static void setInformation(CharSequence date, CharSequence week, CharSequence weather,
            Drawable weatherIcon, String source) {
        runOnMain(() -> {
            for (HostRecord record : snapshotRecords()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setInformation(date, week, weather, weatherIcon);
                }
            }
            PixelAodLog.log("Pixel clock information data updated rendererMode=PRIMARY"
                    + " source=" + source + " adapters=DATA_ONLY");
        });
    }

    /** Reuses existing semantic adapters without creating a legacy visual owner. */
    static void refreshInformationFromExistingAdapters(String source) {
        runOnMain(() -> {
            for (HostRecord record : snapshotRecords()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.refreshInformationFromExistingAdapters(source);
                }
            }
            PixelAodLog.log("Pixel clock information refresh rendererMode=PRIMARY"
                    + " source=" + source + " adapters=EXISTING_MODULE_SEMANTICS");
        });
    }

    /** Data-only seam for the retained notification adapter planned for Slice 3. */
    static void setNotificationIcons(List<? extends Drawable> icons, String source) {
        runOnMain(() -> {
            for (HostRecord record : snapshotRecords()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setNotificationIcons(icons);
                }
            }
            PixelAodLog.log("Pixel clock notification data updated rendererMode=PRIMARY"
                    + " iconCount=" + (icons == null ? 0 : icons.size())
                    + " source=" + source + " adapters=DATA_ONLY");
        });
    }

    /** Data-only seam for the retained media adapter planned for Slice 3. */
    static void setMediaData(CharSequence title, CharSequence artist, Drawable appIcon,
            String source) {
        runOnMain(() -> {
            for (HostRecord record : snapshotRecords()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setMediaData(title, artist, appIcon);
                }
            }
            PixelAodLog.log("Pixel clock media data updated rendererMode=PRIMARY"
                    + " source=" + source + " adapters=DATA_ONLY");
        });
    }

    /** Input seam for the retained burn-in source planned for Slice 3. */
    static void setBurnInTranslation(float x, float y, long durationMillis, String source) {
        runOnMain(() -> {
            for (HostRecord record : snapshotRecords()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setBurnInTranslation(x, y, durationMillis);
                }
            }
            PixelAodLog.log("Pixel clock burn-in input updated rendererMode=PRIMARY"
                    + " x=" + x + " y=" + y + " durationMs=" + durationMillis
                    + " source=" + source);
        });
    }

    static void onTimeTick(String source) {
        runOnMain(() -> {
            for (HostRecord record : snapshotRecords()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.onTimeTick(source);
                }
            }
        });
    }

    private static int hookPluginClass(Class<?> pluginClass) {
        int hooks = 0;
        for (Method method : allMethods(pluginClass)) {
            if (Modifier.isAbstract(method.getModifiers())) {
                continue;
            }
            String name = method.getName();
            if (matchesLoadPluginRealSignature(method)) {
                if (hookAfterOnce(method, param -> {
                    if (isSuccessfulLoad(param.getResult())) {
                        if (isBigClockLoad(param.args)) {
                            scheduleAttachAndSync(param.thisObject,
                                    "ClockPlugin#loadPluginReal", false);
                        } else {
                            logNonBigLogicalPackageOnce(param.args);
                        }
                    }
                })) {
                    hooks++;
                }
            } else if ("render".equals(name)) {
                if (hookAfterOnce(method,
                        param -> scheduleAttachAndSync(param.thisObject,
                                "ClockPlugin#render", true))) {
                    hooks++;
                }
            } else if ("unloadPluginReal".equals(name)) {
                if (hookBeforeOnce(method,
                        param -> scheduleDetach(param.thisObject, "ClockPlugin#unloadPluginReal"))) {
                    hooks++;
                }
            }
        }
        return hooks;
    }

    static boolean matchesLoadPluginRealSignature(Method method) {
        if (method == null || !"loadPluginReal".equals(method.getName())) {
            return false;
        }
        Class<?>[] types = method.getParameterTypes();
        return types.length >= 1 && types[0] == String.class;
    }

    private static int hookKeyguardPluginClass(Class<?> keyguardPluginClass) {
        int hooks = 0;
        for (Method method : allMethods(keyguardPluginClass)) {
            if (Modifier.isAbstract(method.getModifiers())) {
                continue;
            }
            if (matchesKeyguardPluginSetUpSignature(method)) {
                if (hookAfterOnce(method, param ->
                        scheduleAttachAndSync(param.thisObject, "KeyguardPlugin#setUp", false))) {
                    hooks++;
                }
            } else if (matchesKeyguardPluginSendCommandSignature(method)) {
                if (hookAfterOnce(method, param -> handleKeyguardPluginSendCommand(
                        param.thisObject, param.args))) {
                    hooks++;
                }
            } else if (matchesKeyguardPluginReloadSignature(method, keyguardPluginClass)) {
                if (hookBeforeOnce(method, param -> {
                    Object target = param.args != null && param.args.length > 0
                            ? param.args[0] : null;
                    if (target != null) {
                        KEYGUARD_PLUGIN_STATES.remove(target);
                        scheduleDetach(target, "KeyguardPlugin#reload");
                    }
                })) {
                    hooks++;
                }
            } else if (matchesKeyguardPluginReleaseSignature(method)) {
                if (hookBeforeOnce(method, param -> {
                    if (param.thisObject != null) {
                        KEYGUARD_PLUGIN_STATES.remove(param.thisObject);
                        scheduleDetach(param.thisObject, "KeyguardPlugin#release()");
                    }
                })) {
                    hooks++;
                }
            }
        }
        return hooks;
    }

    static boolean matchesKeyguardPluginSetUpSignature(Method method) {
        if (method == null || !"setUp".equals(method.getName())) {
            return false;
        }
        Class<?>[] types = method.getParameterTypes();
        return types.length == 2 && types[0] == int.class && types[1] == int.class;
    }

    static boolean matchesKeyguardPluginSendCommandSignature(Method method) {
        if (method == null || !"sendCommand".equals(method.getName())) {
            return false;
        }
        Class<?>[] types = method.getParameterTypes();
        return types.length == 2 && types[0] == String.class && Bundle.class.isAssignableFrom(types[1]);
    }

    static boolean matchesKeyguardPluginReloadSignature(Method method, Class<?> ownerClass) {
        if (method == null || ownerClass == null || !Modifier.isStatic(method.getModifiers())
                || !"reload$default".equals(method.getName())) {
            return false;
        }
        Class<?>[] types = method.getParameterTypes();
        return types.length >= 2 && ownerClass.isAssignableFrom(types[0]);
    }

    static boolean matchesKeyguardPluginReleaseSignature(Method method) {
        if (method == null || Modifier.isStatic(method.getModifiers())
                || !"release".equals(method.getName())) {
            return false;
        }
        return method.getParameterTypes().length == 0;
    }

    private static void handleKeyguardPluginSendCommand(Object plugin, Object[] args) {
        if (plugin == null || args == null || args.length < 1 || !(args[0] instanceof String)) {
            return;
        }
        String command = (String) args[0];
        Bundle bundle = args.length >= 2 && args[1] instanceof Bundle ? (Bundle) args[1] : null;
        if (KEYGUARD_PLUGIN_CMD_CLOCK_STATE.equals(command)) {
            KeyguardPluginState state = parseKeyguardPluginClockState(bundle);
            if (state != null) {
                KEYGUARD_PLUGIN_STATES.put(plugin, state);
            }
            scheduleAttachAndSync(plugin, "KeyguardPlugin#onClockStateChanged", true);
        } else if (KEYGUARD_PLUGIN_CMD_SET_STYLE_DATA.equals(command)
                || KEYGUARD_PLUGIN_CMD_TRANS_FROM.equals(command)) {
            scheduleAttachAndSync(plugin, "KeyguardPlugin#" + command, false);
        } else if (KEYGUARD_PLUGIN_CMD_RELEASE.equals(command)) {
            KEYGUARD_PLUGIN_STATES.remove(plugin);
            scheduleDetach(plugin, "KeyguardPlugin#release");
        }
    }

    static KeyguardPluginState parseKeyguardPluginClockState(Bundle bundle) {
        if (bundle == null) {
            return null;
        }
        Integer uiState = bundle.containsKey(KEYGUARD_PLUGIN_KEY_UI_STATE)
                ? bundle.getInt(KEYGUARD_PLUGIN_KEY_UI_STATE, 0) : null;
        Integer clockSize = bundle.containsKey(KEYGUARD_PLUGIN_KEY_CLOCK_SIZE)
                ? bundle.getInt(KEYGUARD_PLUGIN_KEY_CLOCK_SIZE, 1) : null;
        Boolean isAnim = bundle.containsKey(KEYGUARD_PLUGIN_KEY_IS_ANIM)
                ? bundle.getBoolean(KEYGUARD_PLUGIN_KEY_IS_ANIM) : null;
        if (uiState == null && clockSize == null && isAnim == null) {
            return null;
        }
        return new KeyguardPluginState(uiState, clockSize, isAnim);
    }

    private static boolean hookAfterOnce(Method method, ModernHookBridge.HookCallback callback) {
        synchronized (HOOKED_METHODS) {
            if (!HOOKED_METHODS.add(method)) {
                return false;
            }
        }
        try {
            ModernHookBridge.hookAfter(method, callback);
            return true;
        } catch (Throwable t) {
            synchronized (HOOKED_METHODS) {
                HOOKED_METHODS.remove(method);
            }
            PixelAodLog.log("failed to hook Pixel ClockPlugin method " + method, t);
            return false;
        }
    }

    private static boolean hookBeforeOnce(Method method, ModernHookBridge.HookCallback callback) {
        synchronized (HOOKED_METHODS) {
            if (!HOOKED_METHODS.add(method)) {
                return false;
            }
        }
        try {
            ModernHookBridge.hookBefore(method, callback);
            return true;
        } catch (Throwable t) {
            synchronized (HOOKED_METHODS) {
                HOOKED_METHODS.remove(method);
            }
            PixelAodLog.log("failed to hook Pixel ClockPlugin method " + method, t);
            return false;
        }
    }

    private static List<Method> allMethods(Class<?> clazz) {
        List<Method> methods = new ArrayList<>();
        for (Class<?> current = clazz;
                current != null && current != Object.class;
                current = current.getSuperclass()) {
            try {
                Collections.addAll(methods, current.getDeclaredMethods());
            } catch (Throwable t) {
                PixelAodLog.log("failed to inspect Pixel ClockPlugin class="
                        + current.getName(), t);
            }
        }
        return methods;
    }

    private static void scheduleAttachAndSync(Object plugin, String source,
            boolean renderDriven) {
        if (plugin != null) {
            runOnMain(() -> attachAndSync(plugin, source, renderDriven));
        }
    }

    /** Attach, bind native suppression, and synchronize on the same UI-thread turn. */
    private static void attachAndSync(Object plugin, String source, boolean renderDriven) {
        try {
            ViewGroup root = clockPluginRoot(plugin);
            if (root == null) {
                logRootUnavailableOnce(plugin, source);
                return;
            }
            synchronized (ROOT_UNAVAILABLE_LOGGED) {
                ROOT_UNAVAILABLE_LOGGED.remove(plugin);
            }
            int displayId = PrimaryDisplayPolicy.displayId(root);
            if (!PrimaryDisplayPolicy.isPrimaryDisplayId(displayId)) {
                PixelAodLog.log("skipped Pixel ClockPlugin attach reason=non-primary-display"
                        + " displayId=" + displayId
                        + " rootId=" + identity(root)
                        + " source=" + source);
                return;
            }
            HostRecord existing;
            synchronized (HOSTS) {
                existing = HOSTS.get(root);
            }
            RenderState probeState = readRenderState(plugin, renderDriven);
            boolean occludedAmbientAllowed =
                    allowsNonInteractiveOccludedAmbient(root.getContext(), probeState);
            if (PixelAodRuntimeState.nativeKeyguardSceneUsesPixelHostVisibility()
                    && !occludedAmbientAllowed) {
                synchronized (PENDING_PLUGINS) {
                    PENDING_PLUGINS.add(plugin);
                }
                PixelAodLog.log("skipped Pixel ClockPlugin attach/sync reason=native-bouncer-host-visibility"
                        + " rootId=" + identity(root)
                        + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                        + " source=" + source);
                return;
            }
            if (!nativeSceneAllowsRecord(existing) && !occludedAmbientAllowed) {
                synchronized (PENDING_PLUGINS) {
                    PENDING_PLUGINS.add(plugin);
                }
                if (existing != null && existing.host.getParent() == root) {
                    suppressRecordForNativeScene(existing, source + "#attach-block");
                }
                PixelAodLog.log("skipped Pixel ClockPlugin attach/sync reason=native-scene-ineligible"
                        + " rootId=" + identity(root)
                        + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                        + " source=" + source);
                return;
            }
            if (occludedAmbientAllowed) {
                PixelAodLog.i("Pixel occluded ambient bypassed native-scene attach gate"
                        + " rootId=" + identity(root)
                        + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                        + " source=" + source);
            }
            if (!PixelAodRuntimeState.nativeKeyguardSceneAllowsPresentation()
                    && existing != null && existing.nonLockscreenAodSceneGateBypass) {
                PixelAodLog.log("Pixel non-lockscreen AOD bypassed native-scene attach gate"
                        + " rootId=" + identity(root)
                        + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                        + " source=" + source);
            }
            HostRecord record = ensureHost(root, plugin, source);
            if (record == null) {
                return;
            }
            synchronized (PENDING_PLUGINS) {
                PENDING_PLUGINS.remove(plugin);
            }
            restoreHostAncestors(record, source + "#visible");
            record.suppressNativeDraw = true;
            rememberNativeVisuals(plugin, record);
            suppressNativeVisuals(record);
            syncHost(record, plugin, source, renderDriven);
        } catch (Throwable t) {
            PixelAodLog.log("failed to attach/sync Pixel ClockPlugin host source=" + source, t);
        }
    }

    private static HostRecord ensureHost(ViewGroup root, Object plugin, String source) {
        HostRecord existing;
        synchronized (HOSTS) {
            existing = HOSTS.get(root);
        }
        if (existing != null && existing.host.getParent() == root) {
            pruneDuplicatePluginHosts(root, existing.host, source + "#reuse");
            existing.plugin = new WeakReference<>(plugin);
            existing.host.setPrimaryVisible(true, source + "#reuse", false);
            existing.host.bringToFront();
            return existing;
        }

        PixelClockHostView host = findAttachedPluginHost(root);
        if (host == null) {
            Context context = root.getContext();
            if (context == null) {
                PixelAodLog.log("skipped Pixel ClockPlugin attach reason=no-context source="
                        + source);
                return null;
            }
            PixelClockHostView candidate = new PixelClockHostView(context, hookClassLoader);
            HostRecord reentrant;
            synchronized (HOSTS) {
                reentrant = HOSTS.get(root);
            }
            if (reentrant != null && reentrant.host.getParent() == root) {
                candidate.detachLifecycle();
                pruneDuplicatePluginHosts(root, reentrant.host, source + "#reentrant-reuse");
                reentrant.plugin = new WeakReference<>(plugin);
                reentrant.host.setPrimaryVisible(true, source + "#reentrant-reuse", false);
                reentrant.host.bringToFront();
                PixelAodLog.i("coalesced re-entrant Pixel clock host creation rendererMode=PRIMARY"
                        + " rootId=" + identity(root)
                        + " hostId=" + identity(reentrant.host)
                        + " hostGeneration=" + reentrant.generation
                        + " source=" + source);
                return reentrant;
            }
            PixelClockHostView attachedDuringInit = findAttachedPluginHost(root);
            if (attachedDuringInit != null) {
                candidate.detachLifecycle();
                host = attachedDuringInit;
                host.setSystemManagedBurnInAllowed(false);
                host.setTag(HOST_TAG);
            } else {
                host = candidate;
                host.setSystemManagedBurnInAllowed(false);
                host.setTag(HOST_TAG);
                root.setClipChildren(false);
                root.setClipToPadding(false);
                root.addView(host, root.getChildCount(), new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        } else {
            host.setSystemManagedBurnInAllowed(false);
            host.setTag(HOST_TAG);
        }
        pruneDuplicatePluginHosts(root, host, source + "#attach");
        host.setPrimaryVisible(true, source + "#attach", false);
        host.bringToFront();
        HostRecord record = new HostRecord(root, host, plugin, nextGeneration());
        // This owner is part of the view tree, not a process-global GC root.
        host.setTag(R.id.pixel_clock_host_record, record);
        synchronized (HOSTS) {
            HOSTS.put(root, record);
        }
        PixelAodLog.log("attached Pixel clock host rendererMode=PRIMARY"
                + " root=" + root.getClass().getName()
                + " rootId=" + identity(root)
                + " hostId=" + identity(host)
                + " hostGeneration=" + record.generation
                + " source=" + source);
        return record;
    }

    /**
     * Synchronizes the clock host: only ClockPlugin load/render
     * drive presentation, every non-zero state with a known scene keeps the same replacement host,
     * and animation is exactly renderDriven && uiState.isAnim().
     */
    private static void syncHost(HostRecord record, Object plugin, String source,
            boolean renderDriven) {
        RenderState renderState = readRenderState(plugin, renderDriven);
        if (renderState == null) {
            return;
        }
        Context context = record.root.getContext();
        if (context == null) {
            return;
        }
        mirrorStockExtraMessageWeatherFromPlugin(plugin);
        if (PixelAodRuntimeState.isDirectGoneHandoffActive()) {
            record.nonLockscreenAodPrearmed = false;
            record.nonLockscreenAodSceneGateBypass = false;
            record.nonLockscreenAodTransitionMode = NonLockscreenAodTransitionPolicy.Mode.ANIMATED;
            record.prearmedAodScene = null;
            record.aodExitHandoffPending = false;
            record.suppressNativeDraw = true;
            suppressNativeVisuals(record);
            record.host.setPrimaryVisible(false, source + "#direct-gone-render-block");
            PixelAodLog.log("blocked stale ClockPlugin render during native direct-to-Gone"
                    + " rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " uiState=" + renderState.uiState
                    + " source=" + source);
            return;
        }

        boolean occludedAmbientAllowed =
                allowsNonInteractiveOccludedAmbient(context, renderState);
        if (PixelAodRuntimeState.nativeKeyguardSceneUsesPixelHostVisibility()
                && !occludedAmbientAllowed) {
            PixelAodLog.log("skipped ClockPlugin sync reason=native-bouncer-host-visibility"
                    + " rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " uiState=" + renderState.uiState
                    + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                    + " source=" + source);
            return;
        }
        if (!nativeSceneAllowsRecord(record) && !occludedAmbientAllowed) {
            suppressRecordForNativeScene(record, source + "#render-block");
            PixelAodLog.log("blocked stale ClockPlugin render reason=native-scene-ineligible"
                    + " rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " uiState=" + renderState.uiState
                    + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                    + " source=" + source);
            return;
        }
        if (occludedAmbientAllowed) {
            PixelAodLog.log("Pixel occluded ambient bypassed native-scene render gate"
                    + " rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " uiState=" + renderState.uiState
                    + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                    + " source=" + source);
        }
        if (!PixelAodRuntimeState.nativeKeyguardSceneAllowsPresentation()
                && record.nonLockscreenAodSceneGateBypass) {
            PixelAodLog.log("Pixel non-lockscreen AOD bypassed native-scene render gate"
                    + " rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " uiState=" + renderState.uiState
                    + " scene={" + PixelAodRuntimeState.describeNativeKeyguardSceneEligibility() + "}"
                    + " source=" + source);
        }

        boolean needAodNotificationIcons = record.nonLockscreenAodPrearmed
                || (renderState.uiState != null
                && (renderState.uiState == PixelClockPluginPresentationMapper.UI_STATE_AOD
                || renderState.uiState
                == PixelClockPluginPresentationMapper.UI_STATE_PANORAMIC_AOD));
        PixelClockSemanticAdapter.Snapshot semantic = PixelClockSemanticAdapter.snapshot(
                context, needAodNotificationIcons);
        applySemanticData(record, semantic, source + "#semantic", false);
        PixelClockPresentationModel.AodContent content = semantic != null
                ? semantic.content : DEFAULT_AOD_CONTENT;

        PixelClockNonLockscreenAodPrearmPolicy.Decision prearmDecision =
                PixelClockNonLockscreenAodPrearmPolicy.route(
                        record.nonLockscreenAodPrearmed, renderState.uiState);
        if (prearmDecision
                == PixelClockNonLockscreenAodPrearmPolicy.Decision.HOLD_INTERMEDIATE) {
            record.suppressNativeDraw = true;
            record.aodExitHandoffPending = false;
            suppressNativeVisuals(record);
            record.host.setPrimaryVisible(true, source + "#prearm-hold");
            PixelAodLog.log("Pixel held stale pre-AOD ClockPlugin presentation"
                    + " rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " uiState=" + renderState.uiState
                    + " clockSizeState=" + renderState.clockSizeState
                    + " parkedScene=" + record.prearmedAodScene
                    + " source=" + source);
            return;
        }
        boolean consumedNonLockscreenPrearm = prearmDecision
                == PixelClockNonLockscreenAodPrearmPolicy.Decision.CONSUME_AOD;
        boolean directFinalNonLockscreenEntry = consumedNonLockscreenPrearm
                && NonLockscreenAodTransitionPolicy.isDirectFinal(
                        record.nonLockscreenAodTransitionMode);
        if (consumedNonLockscreenPrearm) {
            PixelAodLog.log("Pixel consumed non-lockscreen AOD first-frame pre-arm"
                    + " rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " uiState=" + renderState.uiState
                    + " parkedScene=" + record.prearmedAodScene
                    + " transitionMode=" + record.nonLockscreenAodTransitionMode
                    + " source=" + source);
            record.nonLockscreenAodPrearmed = false;
            record.nonLockscreenAodTransitionMode = NonLockscreenAodTransitionPolicy.Mode.ANIMATED;
            record.prearmedAodScene = null;
        }

        boolean occludedReturnSettling =
                NativeKeyguardSceneEligibility.isOccludedReturnActiveOrSettling(
                        PixelAodRuntimeState.nativeKeyguardSceneSnapshot(),
                        SystemClock.uptimeMillis(),
                        450L);
        boolean visibleLockscreenContent =
                LockscreenStackPositionController.hasVisibleLockscreenContent()
                        || (occludedReturnSettling
                        && LockscreenStackPositionController.hasLockscreenContentForNativeReturn());
        Integer effectiveClockSizeState = PixelClockPluginPresentationMapper
                .resolveEffectiveLockscreenClockSizeState(
                        renderState.uiState,
                        renderState.clockSizeState,
                        visibleLockscreenContent);
        PixelClockPresentationModel.Scene rawScene =
                PixelClockPluginPresentationMapper.sceneForClockSize(effectiveClockSizeState);
        boolean rawAod = renderState.uiState != null
                && (renderState.uiState == PixelClockPluginPresentationMapper.UI_STATE_AOD
                || renderState.uiState
                == PixelClockPluginPresentationMapper.UI_STATE_PANORAMIC_AOD);
        if (!rawAod && rawScene != null) {
            record.lastLockscreenScene = rawScene;
        }
        record.forcedCompactByLockscreenContent = !rawAod
                && visibleLockscreenContent
                && renderState.clockSizeState != null
                && renderState.clockSizeState == PixelClockPluginPresentationMapper.CLOCK_SIZE_LARGE
                && effectiveClockSizeState != null
                && effectiveClockSizeState == PixelClockPluginPresentationMapper.CLOCK_SIZE_SMALL;

        PixelClockPluginPresentationMapper.Mapping mapping =
                PixelClockPluginPresentationMapper.mapReference(
                        renderState.uiState,
                        effectiveClockSizeState,
                        record.lastLockscreenScene,
                        renderState.animate,
                        content);
        if (mapping.action() != PixelClockPluginPresentationMapper.Action.PRESENT) {
            // Reference syncHost simply performs no presentation update for state 0/missing scene.
            // It never hides the replacement from this branch.
            logMapping(record, source, renderState, mapping, null);
            return;
        }

        PixelClockPresentationModel previous = record.host.presentation();
        PixelClockPresentationModel next = mapping.presentation();
        boolean exitingAod = previous != null && previous.dozing() && !next.dozing();
        if (exitingAod && PixelAodHook.isAodBiometricTouchSuppressingWake()) {
            PixelAodLog.i("Pixel held AOD->Lockscreen clock morph during AOD biometric touch"
                    + " uiState=" + renderState.uiState
                    + " source=" + source);
            return;
        }
        if (exitingAod
                && !PixelAodRuntimeState.isDeviceInteractive(context)
                && source != null
                && !source.contains("Wakefulness")
                && !source.contains("WakingUp")) {
            PixelAodLog.log("Pixel ignored non-interactive AOD->Lockscreen transition"
                    + " uiState=" + renderState.uiState
                    + " source=" + source);
            return;
        }
        boolean enteringAod = previous != null && !previous.dozing() && next.dozing();
        boolean presentationAnimate = mapping.animate() && !directFinalNonLockscreenEntry;
        if (directFinalNonLockscreenEntry) {
            PixelAodLog.i("Pixel non-lockscreen AOD direct-final render kept animation disabled"
                    + " rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " source=" + source);
        }
        if (enteringAod && presentationAnimate
                && !PixelAodRuntimeState.shouldAnimateScreenOffPresentation()) {
            presentationAnimate = false;
            PixelAodLog.i("Pixel screen-off presentation snapped to animation-policy endpoint"
                    + " rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " eligibility={"
                    + PixelAodRuntimeState.describeScreenOffAnimationEligibility() + "}"
                    + " systemAnimation={"
                    + PixelAodRuntimeState.describeSystemAnimationScale() + "}"
                    + " source=" + source);
        }
        boolean normalizeUnlockedAodEntry = enteringAod
                && !PixelAodRuntimeState.wasScreenOffFromInteractiveLockscreen();

        record.suppressNativeDraw = true;
        record.aodExitHandoffPending = false;
        restoreHostAncestors(record, source + "#visible");
        suppressNativeVisuals(record);
        record.host.setPrimaryVisible(true, source + "#visible", false);

        // Reserve beginAodEntry for the screen-off-from-unlocked normalization path;
        // a real lockscreen -> AOD transition goes straight through setPresentation/present so
        // the lockscreen geometry can morph continuously into AOD.
        if (normalizeUnlockedAodEntry && !record.host.isTransitionActive()) {
            PixelClockPresentationModel normalizedEntry =
                    PixelClockAodEntryNormalizationPolicy.normalizeUnlockedEntry(next);
            PixelAodLog.log("Pixel unlocked AOD entry normalized rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " rawScene=" + next.requestedScene()
                    + " entryScene=" + normalizedEntry.requestedScene()
                    + " contentKind=" + normalizedEntry.content().kind()
                    + " source=" + source);
            record.host.beginAodEntry(normalizedEntry, presentationAnimate, source + "#begin-aod");
        } else {
            // This is the important Pixel exit contract: AOD_SMALL -> LS_SMALL is one present()
            // call, so X/Y/burn-in removal and variable-font weight morph start on the same frame.
            record.host.present(next, presentationAnimate, source);
        }
        record.generation = nextGeneration();

        if (!next.dozing() && PixelAodRuntimeState.isDeviceInteractive(context)) {
            PixelLockscreenClockView.markInteractiveLockscreenSurfaceFromClockPlugin(
                    context, source + "#Pixel-lockscreen-state");
        }
        boolean lockscreenSceneChanged = !next.dozing()
                && (previous == null
                || previous.dozing()
                || previous.visualScene() != next.visualScene());
        if (lockscreenSceneChanged && PrimaryDisplayPolicy.isPrimary(record.root)) {
            record.root.post(() -> LockscreenStackPositionController.requestRefresh(
                    "clock-scene-changed"));
        }
        if (exitingAod) {
            PixelAodLog.log("Pixel AOD exit direct presentation rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " hostGeneration=" + record.generation
                    + " fromScene=" + previous.visualScene()
                    + " toScene=" + next.visualScene()
                    + " animate=" + mapping.animate()
                    + " durationMs=" + (mapping.animate()
                    ? PixelClockPresentationModel.TARGET_TRANSITION_MS : 0L)
                    + " source=" + source);
        }
        logMapping(record, source, renderState, mapping, next);
    }

    private static void applySemanticData(HostRecord record,
            PixelClockSemanticAdapter.Snapshot semantic, String source) {
        applySemanticData(record, semantic, source, true);
    }

    private static void applySemanticData(HostRecord record,
            PixelClockSemanticAdapter.Snapshot semantic, String source,
            boolean refreshContextual) {
        if (record == null || record.host == null || semantic == null) {
            return;
        }
        record.host.refreshInformationFromExistingAdapters(source, refreshContextual);
        if (semantic.notificationIconsIncluded) {
            record.host.setNotificationIcons(semantic.notificationIcons);
        }
        record.host.setMediaData(semantic.media.title, semantic.media.artist,
                semantic.media.appIcon);
        record.host.setLiveUpdate(semantic.liveUpdate);
        PixelAodLog.log("Pixel semantic snapshot rendererMode=PRIMARY"
                + " rootId=" + identity(record.root)
                + " hostGeneration=" + record.generation
                + " contentKind=" + semantic.content.kind()
                + " iconCount=" + semantic.notificationIcons.size()
                + " iconsIncluded=" + semantic.notificationIconsIncluded
                + " mediaPresent=" + semantic.media.present
                + " source=" + source);
    }

    private static void restoreHostAncestors(HostRecord record, String source) {
        if (record == null || record.host == null) {
            return;
        }
        int restored = StockAodVisibilityController.restoreHiddenAncestorChain(record.host, source);
        if (restored > 0) {
            PixelAodLog.log("Pixel host ancestor visibility restored rendererMode=PRIMARY"
                    + " rootId=" + identity(record.root)
                    + " hostGeneration=" + record.generation
                    + " restored=" + restored + " source=" + source);
        }
    }

    private static void mirrorStockExtraMessageWeatherFromPlugin(Object plugin) {
        if (plugin == null) {
            return;
        }
        Object dateMsgView = callOptional(plugin, "getView", VIEW_DATE_MESSAGE);
        if (dateMsgView instanceof View) {
            mirrorStockExtraMessageWeather((View) dateMsgView);
            return;
        }
        Object clockSubPlugin = callOptional(plugin, "getClockPlugin");
        if (clockSubPlugin != null) {
            Object subDateMsgView = callOptional(clockSubPlugin, "getView", VIEW_DATE_MESSAGE);
            if (subDateMsgView instanceof View) {
                mirrorStockExtraMessageWeather((View) subDateMsgView);
            }
        }
    }

    private static void mirrorStockExtraMessageWeather(View dateMessageView) {
        if (dateMessageView == null) {
            return;
        }
        try {
            Object extraMsgView = callOptional(dateMessageView, "getExtraMsgView");
            if (extraMsgView == null) {
                return;
            }
            Object msgContent = callOptional(extraMsgView, "getMessageContent");
            if (msgContent instanceof android.widget.TextView) {
                CharSequence text = ((android.widget.TextView) msgContent).getText();
                SystemWeatherProvider.updateMirroredLockscreenWeather(text);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void rememberNativeVisuals(Object plugin, HostRecord record) {
        installNativeDrawSuppression(record.root.getClass().getClassLoader());
        for (int viewId : new int[]{VIEW_CLOCK_TIME, VIEW_DATE_MESSAGE}) {
            rememberNativeVisualCandidate(callOptional(plugin, "getView", viewId), viewId, record);
        }
        Object clockSubPlugin = callOptional(plugin, "getClockPlugin");
        if (clockSubPlugin != null) {
            rememberNativeVisualCandidate(callOptional(clockSubPlugin, "getView", 0), 0, record);
            for (int viewId : new int[]{VIEW_CLOCK_TIME, VIEW_DATE_MESSAGE}) {
                rememberNativeVisualCandidate(
                        callOptional(clockSubPlugin, "getView", viewId), viewId, record);
            }
        }
    }

    private static void rememberNativeVisualCandidate(Object candidate, int viewId,
            HostRecord record) {
        if (!(candidate instanceof View)) {
            return;
        }
        View view = (View) candidate;
        if (touchesHost(record, view)) {
            PixelAodLog.log("skipped Pixel native suppression viewId=" + viewId
                    + " reason=host-relative-view");
            return;
        }
        if (viewId == VIEW_DATE_MESSAGE) {
            mirrorStockExtraMessageWeather(view);
        }
        if (viewId != 0) {
            bindNativeDrawContainer(view, viewId, record);
        }
        if (!record.nativeVisualAlphas.containsKey(view)) {
            record.nativeVisualAlphas.put(view, view.getAlpha());
        }
        if (!record.nativeAccessibilityImportance.containsKey(view)) {
            record.nativeAccessibilityImportance.put(
                    view, view.getImportantForAccessibility());
        }
    }

    private static void installNativeDrawSuppression(ClassLoader classLoader) {
        if (classLoader == null) {
            return;
        }
        synchronized (NATIVE_DRAW_UNAVAILABLE_LOADERS) {
            if (NATIVE_DRAW_UNAVAILABLE_LOADERS.contains(classLoader)) {
                return;
            }
        }
        try {
            Class<?> containerClass = ModernHookBridge.findClass(
                    NATIVE_VISUAL_CONTAINER_CLASS, classLoader);
            synchronized (NATIVE_DRAW_HOOKED_CLASSES) {
                if (!NATIVE_DRAW_HOOKED_CLASSES.add(containerClass)) {
                    return;
                }
            }
            Method dispatchDraw = ModernHookBridge.findMethod(containerClass,
                    "dispatchDraw", Canvas.class);
            ModernHookBridge.hookBefore(dispatchDraw, param -> {
                if (!(param.thisObject instanceof View)) {
                    return;
                }
                View container = (View) param.thisObject;
                WeakReference<HostRecord> reference;
                synchronized (NATIVE_DRAW_BINDINGS) {
                    reference = NATIVE_DRAW_BINDINGS.get(container);
                }
                HostRecord record = reference != null ? reference.get() : null;
                if (record != null && record.suppressNativeDraw
                        && record.host.getParent() == record.root) {
                    param.setResult(null);
                }
            });
            PixelAodLog.log("Pixel native ClockPlugin draw suppression hook installed class="
                    + containerClass.getName());
        } catch (ClassNotFoundException ignored) {
            synchronized (NATIVE_DRAW_UNAVAILABLE_LOADERS) {
                NATIVE_DRAW_UNAVAILABLE_LOADERS.add(classLoader);
            }
            PixelAodLog.log("Pixel native ClockPlugin draw suppression class not present: "
                    + NATIVE_VISUAL_CONTAINER_CLASS);
        } catch (Throwable t) {
            PixelAodLog.log("Pixel native ClockPlugin draw suppression unavailable", t);
        }
    }

    private static void bindNativeDrawContainer(View nativeView, int viewId, HostRecord record) {
        ViewParent parent = nativeView != null ? nativeView.getParent() : null;
        if (!(parent instanceof View) || record == null) {
            return;
        }
        View container = (View) parent;
        if (!PixelClockNativeDrawBindingPolicy.mayBind(touchesHost(record, container))) {
            PixelAodLog.log("skipped Pixel native suppression viewId=" + viewId
                    + " reason=host-relative-container");
            return;
        }
        synchronized (NATIVE_DRAW_BINDINGS) {
            NATIVE_DRAW_BINDINGS.put(container, new WeakReference<>(record));
        }
        record.nativeDrawContainers.add(container);
        PixelAodLog.log("bound Pixel native suppression viewId=" + viewId
                + " container=" + container.getClass().getName()
                + " rootId=" + identity(record.root)
                + " hostGeneration=" + record.generation);
    }

    private static void suppressNativeVisuals(HostRecord record) {
        for (Map.Entry<View, Float> entry : record.nativeVisualAlphas.entrySet()) {
            View view = entry.getKey();
            if (view != null && !touchesHost(record, view)) {
                view.setAlpha(0f);
                view.setImportantForAccessibility(
                        View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                view.invalidate();
            }
        }
    }

    private static void restoreNativeVisuals(HostRecord record) {
        for (Map.Entry<View, Float> entry : record.nativeVisualAlphas.entrySet()) {
            View view = entry.getKey();
            Float alpha = entry.getValue();
            if (view != null && alpha != null) {
                view.setAlpha(alpha);
                Integer importance = record.nativeAccessibilityImportance.get(view);
                if (importance != null) {
                    view.setImportantForAccessibility(importance);
                }
                view.invalidate();
            }
        }
    }

    private static boolean touchesHost(HostRecord record, View candidate) {
        return isSameOrAncestor(candidate, record.host) || isSameOrAncestor(record.host, candidate);
    }

    private static boolean isSameOrAncestor(View ancestor, View view) {
        for (View current = view; current != null; ) {
            if (current == ancestor) {
                return true;
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static void scheduleDetach(Object plugin, String source) {
        if (plugin == null) {
            return;
        }
        runOnMain(() -> {
            // Do not hold an iterator over the registry while removing views: detach callbacks
            // can re-enter the controller. A snapshot also prunes already-collected records.
            for (HostRecord record : snapshotRecords()) {
                if (record.plugin == null || record.plugin.get() != plugin) {
                    continue;
                }
                record.suppressNativeDraw = false;
                record.aodExitHandoffPending = false;
                restoreNativeVisuals(record);
                synchronized (NATIVE_DRAW_BINDINGS) {
                    for (View container : record.nativeDrawContainers) {
                        WeakReference<HostRecord> reference = NATIVE_DRAW_BINDINGS.get(container);
                        if (reference != null && reference.get() == record) {
                            NATIVE_DRAW_BINDINGS.remove(container);
                        }
                    }
                }
                record.host.detachLifecycle();
                record.host.setTag(R.id.pixel_clock_host_record, null);
                HOSTS.remove(record.root);
                if (record.host.getParent() == record.root) {
                    record.root.removeView(record.host);
                }
                pruneDuplicatePluginHosts(record.root, null, source + "#detach-sweep");
                PixelAodLog.log("detached Pixel clock host rendererMode=PRIMARY"
                        + " rootId=" + identity(record.root)
                        + " hostGeneration=" + record.generation
                        + " source=" + source);
            }
        });
    }

    private static PixelClockHostView findAttachedPluginHost(ViewGroup root) {
        if (root == null) {
            return null;
        }
        for (int i = root.getChildCount() - 1; i >= 0; i--) {
            View child = root.getChildAt(i);
            if (isPluginHostView(child)) {
                return (PixelClockHostView) child;
            }
        }
        View tagged = root.findViewWithTag(HOST_TAG);
        return tagged instanceof PixelClockHostView && tagged.getParent() == root
                ? (PixelClockHostView) tagged : null;
    }

    private static boolean isPluginHostView(View view) {
        return view instanceof PixelClockHostView
                && !PixelStandaloneAodHostController.HOST_TAG.equals(view.getTag());
    }

    private static int pruneDuplicatePluginHosts(ViewGroup root, PixelClockHostView keep,
            String source) {
        if (root == null) {
            return 0;
        }
        int pruned = 0;
        for (int i = root.getChildCount() - 1; i >= 0; i--) {
            View child = root.getChildAt(i);
            if (!isPluginHostView(child) || child == keep) {
                continue;
            }
            PixelClockHostView orphan = (PixelClockHostView) child;
            orphan.detachLifecycle();
            orphan.setTag(R.id.pixel_clock_host_record, null);
            orphan.setTag(null);
            orphan.setVisibility(View.GONE);
            root.removeView(orphan);
            pruned++;
            PixelAodLog.i("pruned duplicate Pixel clock host rendererMode=PRIMARY"
                    + " rootId=" + identity(root)
                    + " orphanHostId=" + identity(orphan)
                    + " keepHostId=" + identity(keep)
                    + " source=" + source);
        }
        return pruned;
    }

    private static ViewGroup clockPluginRoot(Object plugin) {
        Object view = callOptional(plugin, "getView", 0);
        return view instanceof ViewGroup ? (ViewGroup) view : null;
    }

    private static RenderState readRenderState(Object plugin, boolean renderDriven) {
        KeyguardPluginState keyguardState = plugin != null
                ? KEYGUARD_PLUGIN_STATES.get(plugin) : null;
        if (keyguardState != null) {
            boolean animate = renderDriven
                    && (keyguardState.uiStateAnimating == null || keyguardState.uiStateAnimating);
            return new RenderState(keyguardState.uiState, keyguardState.uiStateAnimating,
                    keyguardState.clockSizeState, animate, renderDriven);
        }
        if (plugin != null && KEYGUARD_PLUGIN_CLASS.equals(plugin.getClass().getName())) {
            int initialUiState = PixelAodClockView.isAodActive() ? 1 : 0;
            int initialClockSize = PixelAodClockView.hasCompactClockNotificationContent() ? 0 : 1;
            return new RenderState(initialUiState, Boolean.FALSE, initialClockSize, false, renderDriven);
        }
        try {
            Object renderedParams = ModernHookBridge.callMethod(plugin, "getRenderedParams");
            Object uiTracker = callOptional(renderedParams, "getUiState");
            Object uiValue = trackerValue(uiTracker);
            Integer uiState = integerValue(callOptional(uiValue, "getUiState"));
            if (uiState == null) {
                uiState = integerValue(uiValue);
            }
            Boolean uiAnimating = booleanValue(callOptional(uiValue, "isAnim"));
            if (uiAnimating == null) {
                uiAnimating = booleanValue(callOptional(uiValue, "getIsAnim"));
            }
            Integer clockSize = integerValue(trackerValue(
                    callOptional(renderedParams, "getClockSizeState")));
            boolean animate = renderDriven && (uiAnimating == null || uiAnimating);
            return new RenderState(uiState, uiAnimating, clockSize, animate, renderDriven);
        } catch (Throwable t) {
            PixelAodLog.log("failed to read Pixel ClockPlugin rendered params", t);
            return null;
        }
    }

    private static Object trackerValue(Object tracker) {
        Object value = callOptional(tracker, "getValue");
        return value != null ? value : tracker;
    }

    private static Object callOptional(Object receiver, String method, Object... args) {
        if (receiver == null) {
            return null;
        }
        try {
            return ModernHookBridge.callMethod(receiver, method, args);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Integer integerValue(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : null;
    }

    private static Boolean booleanValue(Object value) {
        return value instanceof Boolean ? (Boolean) value : null;
    }

    private static boolean isSuccessfulLoad(Object result) {
        return !(result instanceof Boolean) || (Boolean) result;
    }

    static boolean isBigClockLoad(Object[] args) {
        return args != null && args.length >= 1 && BIG_CLOCK_LOGICAL_PACKAGE.equals(args[0]);
    }

    private static void logNonBigLogicalPackageOnce(Object[] args) {
        String pkg = (args != null && args.length >= 1 && args[0] != null)
                ? String.valueOf(args[0])
                : "<null>";
        boolean shouldLog;
        synchronized (NON_BIG_PACKAGE_LOGGED) {
            shouldLog = NON_BIG_PACKAGE_LOGGED.size() < MAX_NON_BIG_PACKAGE_LOGS
                    && NON_BIG_PACKAGE_LOGGED.add(pkg);
        }
        if (shouldLog) {
            PixelAodLog.i("Pixel ClockPlugin#loadPluginReal observed non-big logical package=" + pkg
                    + " argc=" + (args != null ? args.length : 0));
        }
    }

    private static String describePluginMethods(Class<?> pluginClass) {
        if (pluginClass == null) {
            return "<null>";
        }
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (Method method : allMethods(pluginClass)) {
            if (count >= 40) {
                sb.append("...");
                break;
            }
            if (count > 0) {
                sb.append(", ");
            }
            sb.append(method.getName()).append('(');
            Class<?>[] params = method.getParameterTypes();
            for (int i = 0; i < params.length; i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(params[i].getSimpleName());
            }
            sb.append(')');
            count++;
        }
        return sb.toString();
    }

    private static boolean isKeyguardShowing(Context context) {
        try {
            android.app.KeyguardManager manager = (android.app.KeyguardManager) context
                    .getSystemService(Context.KEYGUARD_SERVICE);
            return manager != null && manager.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void logRootUnavailableOnce(Object plugin, String source) {
        synchronized (ROOT_UNAVAILABLE_LOGGED) {
            if (!ROOT_UNAVAILABLE_LOGGED.add(plugin)) {
                return;
            }
        }
        PixelAodLog.log("skipped Pixel ClockPlugin attach reason=root-unavailable"
                + " rendererMode=PRIMARY source=" + source
                + " pluginId=" + identity(plugin));
    }

    private static void logMapping(HostRecord record, String source, RenderState state,
            PixelClockPluginPresentationMapper.Mapping mapping,
            PixelClockPresentationModel presentation) {
        String requestedScene = presentation != null
                ? String.valueOf(presentation.requestedScene()) : "none";
        String visualScene = presentation != null
                ? String.valueOf(presentation.visualScene()) : "none";
        String dozing = presentation != null ? String.valueOf(presentation.dozing()) : "none";
        String partial = presentation != null ? String.valueOf(presentation.partialAod()) : "none";
        String kind = presentation != null
                ? String.valueOf(presentation.content().kind()) : "none";
        int iconCount = presentation != null
                ? presentation.content().notificationIconCount() : 0;
        PixelAodLog.log("Pixel ClockPlugin mapping rendererMode=PRIMARY"
                + " pluginRootId=" + identity(record.root)
                + " hostId=" + identity(record.host)
                + " uiState=" + (state.uiState == null ? "null" : state.uiState)
                + " clockSizeState=" + (state.clockSizeState == null ? "null" : state.clockSizeState)
                + " requestedScene=" + requestedScene
                + " visualScene=" + visualScene
                + " dozing=" + dozing
                + " partialAod=" + partial
                + " contentKind=" + kind
                + " iconCount=" + iconCount
                + " animate=" + (mapping != null && mapping.animate())
                + " action=" + (mapping != null ? mapping.action() : "none")
                + " renderDriven=" + state.renderDriven
                + " hostGeneration=" + record.generation
                + " source=" + source);
    }

    private static void logStateDerivedAodExit(HostRecord record, String source,
            RenderState state, PixelClockPluginPresentationMapper.Mapping originalMapping,
            PixelClockPresentationModel next) {
        PixelClockPresentationModel previous = record.host.presentation();
        PixelClockGeometryPolicy.Surface fromSurface = surfaceFor(previous);
        PixelClockGeometryPolicy.Surface toSurface = surfaceFor(next);
        PixelClockGeometryPolicy.SurfaceTarget fromTarget =
                PixelClockGeometryPolicy.target(fromSurface);
        PixelClockGeometryPolicy.SurfaceTarget toTarget =
                PixelClockGeometryPolicy.target(toSurface);
        float density = record.host.getResources().getDisplayMetrics().density;
        float fromX = record.host.getWidth() * fromTarget.centerRatio
                + fromTarget.centerDp * density;
        float fromY = record.host.getHeight() * fromTarget.topRatio
                + fromTarget.topDp * density;
        float toX = record.host.getWidth() * toTarget.centerRatio
                + toTarget.centerDp * density;
        float toY = record.host.getHeight() * toTarget.topRatio
                + toTarget.topDp * density;
        PixelAodLog.log("Pixel AOD exit state-derived PRESENT rendererMode=PRIMARY"
                + " rootId=" + identity(record.root)
                + " hostGeneration=" + record.generation
                + " previousSurface=" + fromSurface
                + " nextSurface=" + toSurface
                + " rawUiState=" + state.uiState
                + " rawUiStateAnimating=" + state.uiStateAnimating
                + " renderDriven=" + state.renderDriven
                + " mappedAction=" + originalMapping.action()
                + " actionOverride=PRESENT"
                + " animate=" + state.animate
                + " durationMs=" + (state.animate
                ? PixelClockPresentationModel.TARGET_TRANSITION_MS : 0L)
                + " representativeFromX=" + fromX
                + " representativeFromY=" + fromY
                + " representativeToX=" + toX
                + " representativeToY=" + toY
                + " contentKind=" + next.content().kind()
                + " iconCount=" + next.content().notificationIconCount()
                + " source=" + source);
    }

    private static PixelClockGeometryPolicy.Surface surfaceFor(
            PixelClockPresentationModel presentation) {
        if (presentation.visualScene() == PixelClockPresentationModel.Scene.IMMERSED) {
            return PixelClockGeometryPolicy.Surface.LS_IMMERSED;
        }
        if (presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL) {
            return presentation.dozing()
                    ? PixelClockGeometryPolicy.Surface.AOD_SMALL
                    : PixelClockGeometryPolicy.Surface.LS_SMALL;
        }
        return presentation.dozing()
                ? PixelClockGeometryPolicy.Surface.AOD_LARGE
                : PixelClockGeometryPolicy.Surface.LS_LARGE;
    }

    private static void logHostState(HostRecord record, String source, boolean animate,
            PixelClockPresentationModel state) {
        PixelClockPluginPresentationMapper.Mapping mapping =
                PixelClockPluginPresentationMapper.Mapping.present(state, animate);
        logMapping(record, source,
                new RenderState(null, null, null, animate), mapping, state);
    }

    private static List<HostRecord> snapshotRecords() {
        return HOSTS.snapshot();
    }

    private static long nextGeneration() {
        synchronized (PixelClockPluginHostController.class) {
            return ++nextHostGeneration;
        }
    }

    private static String identity(Object object) {
        return object == null ? "null" : object.getClass().getName()
                + "@" + Integer.toHexString(System.identityHashCode(object));
    }

    private static void runOnMain(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            new android.os.Handler(Looper.getMainLooper()).post(runnable);
        }
    }

    private static void runOnMainFront(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            new android.os.Handler(Looper.getMainLooper()).postAtFrontOfQueue(runnable);
        }
    }

    private static final class HostRecord {
        final ViewGroup root;
        final PixelClockHostView host;
        final Map<View, Float> nativeVisualAlphas =
                Collections.synchronizedMap(new WeakHashMap<View, Float>());
        final Map<View, Integer> nativeAccessibilityImportance =
                Collections.synchronizedMap(new WeakHashMap<View, Integer>());
        final Set<View> nativeDrawContainers =
                Collections.newSetFromMap(new WeakHashMap<View, Boolean>());
        WeakReference<Object> plugin;
        long generation;
        boolean suppressNativeDraw;
        boolean aodExitHandoffPending;
        boolean nonLockscreenAodPrearmed;
        boolean nonLockscreenAodSceneGateBypass;
        boolean forcedCompactByLockscreenContent;
        NonLockscreenAodTransitionPolicy.Mode nonLockscreenAodTransitionMode =
                NonLockscreenAodTransitionPolicy.Mode.ANIMATED;
        PixelClockPresentationModel.Scene prearmedAodScene;
        PixelClockPresentationModel.Scene lastLockscreenScene;

        HostRecord(ViewGroup root, PixelClockHostView host, Object plugin, long generation) {
            this.root = root;
            this.host = host;
            this.plugin = new WeakReference<>(plugin);
            this.generation = generation;
        }
    }

    static final class KeyguardPluginState {
        final Integer uiState;
        final Integer clockSizeState;
        final Boolean uiStateAnimating;

        KeyguardPluginState(Integer uiState, Integer clockSizeState, Boolean uiStateAnimating) {
            this.uiState = uiState;
            this.clockSizeState = clockSizeState;
            this.uiStateAnimating = uiStateAnimating;
        }
    }

    private static final class RenderState {
        final Integer uiState;
        final Boolean uiStateAnimating;
        final Integer clockSizeState;
        final boolean animate;
        final boolean renderDriven;

        RenderState(Integer uiState, Boolean uiStateAnimating, Integer clockSizeState,
                boolean animate) {
            this(uiState, uiStateAnimating, clockSizeState, animate, false);
        }

        RenderState(Integer uiState, Boolean uiStateAnimating, Integer clockSizeState,
                boolean animate, boolean renderDriven) {
            this.uiState = uiState;
            this.uiStateAnimating = uiStateAnimating;
            this.clockSizeState = clockSizeState;
            this.animate = animate;
            this.renderDriven = renderDriven;
        }
    }
}
