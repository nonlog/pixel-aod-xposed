package dev.codex.pixelaod;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Mounts and synchronizes a full-screen {@link PixelClockHostView} inside OPlus's
 * {@code AodRootLayout} ({@code R.id.aod_off_layout}) for classic / non-panoramic OOS 16+ AOD
 * devices (such as OnePlus Nord CE 5 using {@code ClassicAodController}) where
 * {@code AodRootLayout} is painted opaque black over the lockscreen {@code ClockViewRoot}.
 *
 * <p>OPlus {@code AodClockLayout} itself is never forced to {@code View.GONE}, preserving its
 * vendor {@code setVisibility(0) -> AODDisplayUtil.requestScreenState(this, 3, true)} panel-doze
 * ownership while its child stock clock views remain suppressed.</p>
 */
final class PixelStandaloneAodHostController {
    private static final String AOD_CLOCK_LAYOUT_CLASS =
            "com.oplus.systemui.aod.aodclock.off.AodClockLayout";
    private static final String AOD_RECORD_CLASS = "com.oplus.systemui.aod.AodRecord";
    private static final String AOD_MASK_CONTROLLER_CLASS =
            "com.oplus.systemui.aod.anim.OplusAODMaskAnimController";
    static final String HOST_TAG = "dev.codex.pixelaod.PIXEL_STANDALONE_AOD_HOST";

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHostRegistry<ViewGroup, StandaloneRecord> HOSTS =
            new WeakHostRegistry<>();

    private static volatile ClassLoader hookClassLoader;
    private static long nextGeneration;
    private static volatile String lastLayoutControllerClass;

    private PixelStandaloneAodHostController() {
    }

    static void install(Context context, ClassLoader classLoader) {
        if (classLoader == null || !INSTALLED.compareAndSet(false, true)) {
            return;
        }
        hookClassLoader = classLoader;
        try {
            Class<?> clockLayoutClass = ModernHookBridge.findClass(
                    AOD_CLOCK_LAYOUT_CLASS, classLoader);
            int hooks = 0;
            hooks += hookAfterSafe(clockLayoutClass, "onAttachedToWindow",
                    param -> scheduleSync(param.thisObject, "AodClockLayout#onAttachedToWindow"));
            hooks += hookAfterSafe(clockLayoutClass, "performAodUpdate",
                    param -> scheduleSync(param.thisObject, "AodClockLayout#performAodUpdate"),
                    boolean.class);
            hooks += hookAfterSafe(clockLayoutClass, "showClock",
                    param -> scheduleSync(param.thisObject, "AodClockLayout#showClock"),
                    int.class);
            hooks += hookAfterSafe(clockLayoutClass, "hideClock",
                    param -> scheduleHide(param.thisObject, "AodClockLayout#hideClock"),
                    int.class);
            hooks += hookAfterSafe(clockLayoutClass, "setVisibility",
                    param -> scheduleVisibilitySync(param.thisObject, param.args,
                            "AodClockLayout#setVisibility"),
                    int.class);
            hooks += hookBeforeSafe(clockLayoutClass, "onAodClockLayoutDestroy",
                    param -> scheduleDetach(param.thisObject,
                            "AodClockLayout#onAodClockLayoutDestroy"));
            hooks += hookAfterSafe(clockLayoutClass, "onDetachedFromWindow",
                    param -> scheduleDetach(param.thisObject,
                            "AodClockLayout#onDetachedFromWindow"));
            installEarlyEntryHooks(classLoader);
            installEntryMaskHook(classLoader);
            PixelAodLog.i("Pixel standalone AOD host hooks installed methods=" + hooks
                    + " class=" + clockLayoutClass.getName());
        } catch (ClassNotFoundException ignored) {
            PixelAodLog.log("Pixel standalone AOD host class absent: " + AOD_CLOCK_LAYOUT_CLASS);
        } catch (Throwable t) {
            PixelAodLog.log("failed to install Pixel standalone AOD host hooks", t);
        }
    }

    /**
     * AodRecord owns its root directly on OxygenOS 16.0.5. The root is created with the dream and
     * painted black once the vendor screen-off effect completes, both before AodClockLayout exists.
     */
    private static void installEarlyEntryHooks(ClassLoader classLoader) {
        try {
            Class<?> recordClass = ModernHookBridge.findClass(AOD_RECORD_CLASS, classLoader);
            ModernHookBridge.hookAfter(recordClass, "createAndInitRootView", param -> {
                if (param.getResult() instanceof ViewGroup) {
                    ViewGroup root = (ViewGroup) param.getResult();
                    Object record = param.thisObject;
                    runOnMain(() -> prepareEarlyEntry(record, root));
                }
            }, Context.class);
            for (Method method : recordClass.getDeclaredMethods()) {
                if ("updateRootBgColorInner".equals(method.getName())) {
                    ModernHookBridge.hookAfter(method, param -> {
                        Object root = ModernHookBridge.getObjectField(
                                param.thisObject, "mRootLayout");
                        if (root instanceof ViewGroup) {
                            beginEarlyEntry(param.thisObject, (ViewGroup) root);
                        }
                    });
                    PixelAodLog.i("installed Pixel early AOD entry hooks");
                    return;
                }
            }
        } catch (ClassNotFoundException | NoSuchMethodException absent) {
            PixelAodLog.log("Pixel early AOD entry unavailable: " + absent.getMessage());
        } catch (Throwable t) {
            PixelAodLog.log("failed to install Pixel early AOD entry hooks", t);
        }
    }

    /**
     * The vendor covers the whole shade with an opaque mask from DREAM_START until DOZE to hide its
     * own OFF pulse. During an early entry that mask only blacks out the running Pixel clock.
     */
    private static void installEntryMaskHook(ClassLoader classLoader) {
        try {
            Class<?> maskClass = ModernHookBridge.findClass(
                    AOD_MASK_CONTROLLER_CLASS, classLoader);
            ModernHookBridge.hookAfter(maskClass, "addMaskOffForRealAodAnimation", param -> {
                if (!(param.args[0] instanceof View) || !(param.getResult() instanceof List)
                        || ((List<?>) param.getResult()).isEmpty()
                        || !(((List<?>) param.getResult()).get(0) instanceof Animator)) {
                    return;
                }
                View mask = (View) param.args[0];
                // Runs after the vendor listener that makes the mask visible, in the same frame.
                // The vendor mask-out animation still ends it in its usual GONE state.
                ((Animator) ((List<?>) param.getResult()).get(0)).addListener(
                        new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationStart(Animator animation) {
                                if (isEarlyEntryActive()) {
                                    mask.setVisibility(View.INVISIBLE);
                                    PixelAodLog.i("kept vendor AOD entry mask hidden");
                                }
                            }
                        });
            }, View.class, long.class);
            PixelAodLog.i("installed Pixel AOD entry mask hook");
        } catch (ClassNotFoundException | NoSuchMethodException absent) {
            PixelAodLog.log("vendor AOD entry mask absent: " + absent.getMessage());
        } catch (Throwable t) {
            PixelAodLog.log("failed to install Pixel AOD entry mask hook", t);
        }
    }

    /** Attach and lay out the hidden host while the lockscreen is still on screen. */
    private static void prepareEarlyEntry(Object aodRecord, ViewGroup root) {
        String source = "AodRecord#createAndInitRootView";
        try {
            Context context = root.getContext();
            if (context == null || !PrimaryDisplayPolicy.isPrimary(root)
                    || !PixelAodClockView.shouldPrepareLockscreenAodEntry(context, source)
                    || !shouldAttachEarlyEntryHost(context, aodRecord, source)) {
                return;
            }
            StandaloneRecord record = ensureHost(root, null, source);
            if (record != null) {
                record.earlyEntryPrepared = true;
                record.earlyEntryStartedAt = 0L;
                record.host.setPrimaryVisible(false, source);
                if (isOpaqueBackground(root)) {
                    // No screen-off effect to wait for: the root was created black, before this
                    // host existed. Begin right after its first layout.
                    root.post(() -> beginEarlyEntry(aodRecord, root));
                }
            }
        } catch (Throwable t) {
            PixelAodLog.log("failed to prepare Pixel early AOD entry", t);
        }
    }

    /** The root just went opaque: continue the lockscreen clock on top of it without a gap. */
    private static void beginEarlyEntry(Object aodRecord, ViewGroup root) {
        String source = "AodRecord#updateRootBgColorInner#early-entry";
        try {
            if (!isOpaqueBackground(root)) {
                return;
            }
            StandaloneRecord record;
            synchronized (HOSTS) {
                record = HOSTS.get(root);
            }
            Context context = root.getContext();
            if (record == null || !record.earlyEntryPrepared || record.host.getParent() != root
                    || context == null
                    || !PixelAodClockView.shouldPrepareLockscreenAodEntry(context, source)) {
                return;
            }
            record.earlyEntryPrepared = false;
            if (!shouldAttachEarlyEntryHost(context, aodRecord, source)) {
                // The controller became known after the hidden host was prepared.
                detachRecord(record, source + "#policy-disabled");
                return;
            }
            long startedAt = SystemClock.uptimeMillis();
            record.earlyEntryStartedAt = startedAt;
            PixelClockSemanticAdapter.Snapshot semantic =
                    PixelClockSemanticAdapter.snapshot(context);
            applySemanticData(record, semantic, source + "#semantic");
            PixelClockPresentationModel.AodContent content = semantic != null
                    ? semantic.content : PixelClockPresentationModel.AodContent.none();
            PixelClockPresentationModel.Scene lockscreenScene =
                    AodEntryHandoffPolicy.entryScene(
                            PixelClockPluginHostController.currentVisualScene(),
                            content.kind()
                                    != PixelClockPresentationModel.AodContent.Kind.NONE);
            record.host.preloadLockscreenReturn(new PixelClockPresentationModel(
                    lockscreenScene, false, false, content), source + "#lockscreen-pose");
            record.host.bringToFront();
            record.host.setPrimaryVisible(true, source);
            boolean animate = PixelAodRuntimeState.shouldAnimateScreenOffPresentation();
            record.host.postOnAnimation(() -> {
                if (record.earlyEntryStartedAt == startedAt
                        && record.host.getParent() == root) {
                    record.host.present(new PixelClockPresentationModel(
                            PixelClockPresentationModel.Scene.LARGE, true, true, content),
                            animate, source + "#aod-pose");
                }
            });
            MAIN.postDelayed(() -> expireEarlyEntry(record, startedAt),
                    AodEntryHandoffPolicy.EARLY_ENTRY_TIMEOUT_MILLIS);
            PixelAodLog.i("began Pixel early AOD entry scene=" + lockscreenScene
                    + " contentKind=" + content.kind() + " animate=" + animate);
        } catch (Throwable t) {
            PixelAodLog.log("failed to begin Pixel early AOD entry", t);
        }
    }

    /** Same attach policy as {@link #syncFromClockLayout}, for when no clock layout exists yet. */
    private static boolean shouldAttachEarlyEntryHost(Context context, Object aodRecord,
            String source) {
        String controllerClass = ClassicAodOverlayPolicy.resolveEarlyEntryController(
                readSeamlessControllerClass(aodRecord), isPanoramicProcess(aodRecord),
                lastLayoutControllerClass);
        boolean attach = ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(
                PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_MODULE_ENABLED, true),
                PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_CUSTOM_AOD, true),
                controllerClass, PixelClockPluginHostController.hasValidatedHost());
        if (!attach) {
            PixelAodLog.i("skipped Pixel early AOD entry controller=" + controllerClass
                    + " source=" + source);
        }
        return attach;
    }

    /** AodRecord creates its Workshop/Panoramic controller lazily; null until it is in use. */
    private static String readSeamlessControllerClass(Object aodRecord) {
        for (Class<?> type = aodRecord != null ? aodRecord.getClass() : null;
                type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getType().isPrimitive() || Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    Object value = field.get(aodRecord);
                    String name = value != null ? value.getClass().getName() : null;
                    if (ClassicAodOverlayPolicy.isSeamlessClockPluginController(name)) {
                        return name;
                    }
                } catch (Throwable ignored) {
                    // Keep looking; an unreadable field only leaves the controller unknown.
                }
            }
        }
        return null;
    }

    /** The vendor's own Panoramic switch, readable before its controller is created. */
    private static boolean isPanoramicProcess(Object aodRecord) {
        try {
            return Boolean.TRUE.equals(ModernHookBridge.callMethod(
                    ModernHookBridge.getObjectField(aodRecord, "mAODDisplayUtil"),
                    "isPanoramicProcessType"));
        } catch (Throwable absent) {
            return false;
        }
    }

    private static void expireEarlyEntry(StandaloneRecord record, long startedAt) {
        if (record.earlyEntryStartedAt != startedAt) {
            return;
        }
        record.earlyEntryStartedAt = 0L;
        ViewGroup clockLayout = record.clockLayout.get();
        if (clockLayout == null || clockLayout.getVisibility() != View.VISIBLE
                || isClockLayoutHiding(clockLayout)) {
            record.host.setPrimaryVisible(false, "early-entry-timeout");
            PixelAodLog.i("Pixel early AOD entry expired without a vendor reveal");
        }
    }

    /** True while the Pixel host bridges the vendor gap; safe to call from any thread. */
    static boolean isEarlyEntryActive() {
        long now = SystemClock.uptimeMillis();
        for (StandaloneRecord record : HOSTS.snapshot()) {
            if (record != null && AodEntryHandoffPolicy.isEarlyEntryActive(
                    record.earlyEntryStartedAt, now)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isEarlyEntryActive(StandaloneRecord record) {
        return record != null && AodEntryHandoffPolicy.isEarlyEntryActive(
                record.earlyEntryStartedAt, SystemClock.uptimeMillis());
    }

    private static boolean isOpaqueBackground(View view) {
        Drawable background = view.getBackground();
        return background instanceof ColorDrawable
                && Color.alpha(((ColorDrawable) background).getColor()) == 255;
    }

    static boolean hasValidatedHost() {
        for (StandaloneRecord record : HOSTS.snapshot()) {
            if (record != null && record.host.getParent() == record.root) {
                return true;
            }
        }
        return false;
    }

    static void refreshAll(String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                record.host.refreshStyleFromSettings(source + "#standalone-style");
                record.host.onTimeTick(source + "#standalone-tick");
                Context context = record.root.getContext();
                if (context == null) {
                    continue;
                }
                PixelClockSemanticAdapter.Snapshot semantic =
                        PixelClockSemanticAdapter.snapshot(context);
                applySemanticData(record, semantic, source + "#standalone-semantic");
                if (semantic != null && record.host.presentation().dozing()) {
                    PixelClockPresentationModel.AodContent currentContent =
                            record.host.presentation().content();
                    if (PixelClockAodTransitionPolicy.shouldRetargetLiveContent(
                            currentContent, semantic.content)) {
                        record.host.setLiveAodContent(semantic.content, true,
                                source + "#standalone-live-content");
                    }
                }
            }
        });
    }

    static void onPixelPeekOverlayChanged(String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                record.host.onPixelPeekOverlayChanged(source);
            }
        });
    }

    static void ensureAmbientClockVisibleForPeek(String source) {
        runOnMain(() -> {
            if (PixelAodClockView.isPocketGuardActive()
                    || PixelAodRuntimeState.isDirectGoneHandoffActive()) {
                return;
            }
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record == null || record.host.getParent() != record.root
                        || !PrimaryDisplayPolicy.isPrimary(record.root)) {
                    continue;
                }
                Context context = record.root.getContext();
                if (context == null || PixelAodRuntimeState.isDeviceInteractive(context)
                        || !PixelAodClockView.shouldApplyModuleAodNow(context,
                                source + "#standalone-peek")) {
                    continue;
                }
                if (record.host.getVisibility() != View.VISIBLE) {
                    record.host.setPrimaryVisible(true, source + "#standalone-peek");
                    record.host.bringToFront();
                }
            }
        });
    }

    static int peekForegroundBottomInWindow() {
        StandaloneRecord best = null;
        for (StandaloneRecord record : HOSTS.snapshot()) {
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

    static boolean drawAodIntoNativePeekSurface(
            Canvas canvas, View nativeSurface, String source) {
        if (canvas == null || nativeSurface == null) {
            return false;
        }
        StandaloneRecord candidate = null;
        for (StandaloneRecord record : HOSTS.snapshot()) {
            if (record == null || record.host.getParent() != record.root
                    || record.host.getVisibility() != View.VISIBLE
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
            PixelAodLog.log("failed to composite standalone AOD into native Peek source="
                    + source, failure);
            return false;
        } finally {
            canvas.restoreToCount(saveCount);
        }
    }

    static void setPocketGuard(boolean blocked, String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record == null || record.host.getParent() != record.root) {
                    continue;
                }
                if (blocked) {
                    record.host.setPrimaryVisible(false, source + "#standalone-pocket-near");
                    continue;
                }
                ViewGroup clockLayout = record.clockLayout != null
                        ? record.clockLayout.get() : null;
                Context context = record.root.getContext();
                if (context == null || PixelAodRuntimeState.isDeviceInteractive(context)) {
                    continue;
                }
                boolean visible = clockLayout == null
                        || (!isClockLayoutHiding(clockLayout)
                        && clockLayout.getVisibility() == View.VISIBLE);
                if (visible) {
                    record.host.setPrimaryVisible(true, source + "#standalone-pocket-far");
                }
            }
        });
    }

    static void suppressForDirectGone(String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setPrimaryVisible(false, source + "#standalone-direct-gone");
                }
            }
        });
    }

    static void teardownAll(String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                detachRecord(record, source);
            }
        });
    }

    static void setAodContent(PixelClockPresentationModel.AodContent content, boolean animate,
            String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setAodContent(content, animate);
                }
            }
        });
    }

    static void setLiveAodContent(PixelClockPresentationModel.AodContent content, boolean animate,
            String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setLiveAodContent(content, animate, source);
                }
            }
        });
    }

    static void setInformation(CharSequence date, CharSequence week, CharSequence weather,
            Drawable weatherIcon, String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setInformation(date, week, weather, weatherIcon);
                }
            }
        });
    }

    static void refreshInformationFromExistingAdapters(String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.refreshInformationFromExistingAdapters(source);
                }
            }
        });
    }

    static void setNotificationIcons(List<? extends Drawable> icons, String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setNotificationIcons(icons);
                }
            }
        });
    }

    static void setMediaData(CharSequence title, CharSequence artist, Drawable appIcon,
            String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.setMediaData(title, artist, appIcon);
                }
            }
        });
    }

    static void onTimeTick(String source) {
        runOnMain(() -> {
            for (StandaloneRecord record : HOSTS.snapshot()) {
                if (record != null && record.host.getParent() == record.root) {
                    record.host.onTimeTick(source);
                }
            }
        });
    }

    private static void scheduleSync(Object clockLayoutCandidate, String source) {
        if (!(clockLayoutCandidate instanceof ViewGroup)) {
            return;
        }
        runOnMain(() -> syncFromClockLayout((ViewGroup) clockLayoutCandidate, source));
    }

    private static void scheduleHide(Object clockLayoutCandidate, String source) {
        if (!(clockLayoutCandidate instanceof ViewGroup)) {
            return;
        }
        runOnMain(() -> {
            ViewGroup clockLayout = (ViewGroup) clockLayoutCandidate;
            if (!isClockLayoutHiding(clockLayout) && clockLayout.getVisibility() == View.VISIBLE) {
                return;
            }
            StandaloneRecord record = findRecordForClockLayout(clockLayout);
            if (record != null && record.host.getParent() == record.root) {
                record.earlyEntryStartedAt = 0L;
                record.host.setPrimaryVisible(false, source);
            }
        });
    }

    private static void scheduleVisibilitySync(Object clockLayoutCandidate, Object[] args,
            String source) {
        if (!(clockLayoutCandidate instanceof ViewGroup)) {
            return;
        }
        final int visibility = args != null && args.length > 0 && args[0] instanceof Integer
                ? (Integer) args[0] : ((ViewGroup) clockLayoutCandidate).getVisibility();
        runOnMain(() -> {
            ViewGroup clockLayout = (ViewGroup) clockLayoutCandidate;
            if (visibility == View.VISIBLE) {
                syncFromClockLayout(clockLayout, source + "(VISIBLE)");
                return;
            }
            StandaloneRecord record = findRecordForClockLayout(clockLayout);
            // initDreamWindow adds AodClockLayout INVISIBLE; that is not a vendor hide.
            if (record != null && record.host.getParent() == record.root
                    && !(isEarlyEntryActive(record) && !isClockLayoutHiding(clockLayout))) {
                record.host.setPrimaryVisible(false, source + "(" + visibility + ")");
            }
        });
    }

    private static void scheduleDetach(Object clockLayoutCandidate, String source) {
        if (!(clockLayoutCandidate instanceof ViewGroup)) {
            return;
        }
        runOnMain(() -> {
            StandaloneRecord record = findRecordForClockLayout((ViewGroup) clockLayoutCandidate);
            if (record != null) {
                detachRecord(record, source);
            }
        });
    }

    private static void syncFromClockLayout(ViewGroup clockLayout, String source) {
        try {
            if (clockLayout == null) {
                return;
            }
            Context context = clockLayout.getContext();
            if (context == null) {
                return;
            }
            Object controller = readAodController(clockLayout);
            String controllerClass = controller != null ? controller.getClass().getName() : null;
            lastLayoutControllerClass = controllerClass;
            boolean moduleEnabled = PixelAodSettings.getBoolean(
                    context, PixelAodSettings.KEY_MODULE_ENABLED, true);
            boolean customAodEnabled = PixelAodSettings.getBoolean(
                    context, PixelAodSettings.KEY_CUSTOM_AOD, true);
            boolean shouldAttach = ClassicAodOverlayPolicy.shouldAttachStandaloneAodHost(
                    moduleEnabled, customAodEnabled, controllerClass,
                    PixelClockPluginHostController.hasValidatedHost());
            if (!shouldAttach) {
                StandaloneRecord existing = findRecordForClockLayout(clockLayout);
                if (existing != null) {
                    detachRecord(existing, source + "#policy-disabled");
                }
                return;
            }
            ViewGroup root = resolveFullScreenAodRoot(clockLayout, controller);
            if (root == null || !PrimaryDisplayPolicy.isPrimary(root)) {
                return;
            }
            StandaloneRecord record = ensureHost(root, clockLayout, source);
            if (record == null) {
                return;
            }
            PixelClockSemanticAdapter.Snapshot semantic =
                    PixelClockSemanticAdapter.snapshot(context);
            applySemanticData(record, semantic, source + "#semantic");
            PixelClockPresentationModel.AodContent content = semantic != null
                    ? semantic.content : PixelClockPresentationModel.AodContent.none();
            PixelClockPresentationModel targetModel = new PixelClockPresentationModel(
                    PixelClockPresentationModel.Scene.LARGE, true, true, content);
            boolean earlyEntryActive = isEarlyEntryActive(record);
            if (AodEntryHandoffPolicy.isEntryMorphRunning(record.earlyEntryStartedAt,
                    SystemClock.uptimeMillis(),
                    SystemAnimationScalePolicy.scaledNonAnimatorDelayMillis(
                            PixelClockAodTransitionPolicy.ENTRY_ANIMATION_DURATION_MS))) {
                // The lockscreen -> AOD morph already targets this endpoint; do not snap it.
                record.host.setAodContent(content, false);
            } else {
                record.host.present(targetModel, false, source);
            }
            record.host.onTimeTick(source + "#tick");
            record.host.bringToFront();
            boolean shouldShow = ClassicAodOverlayPolicy.shouldShowStandaloneAodHost(
                    true, clockLayout.getVisibility(), isClockLayoutHiding(clockLayout))
                    && !PixelAodRuntimeState.isDeviceInteractive(context);
            if (shouldShow) {
                record.earlyEntryStartedAt = 0L;
            } else if (earlyEntryActive && !isClockLayoutHiding(clockLayout)
                    && !PixelAodRuntimeState.isDeviceInteractive(context)) {
                shouldShow = true;
            }
            record.host.setPrimaryVisible(shouldShow, source);
            PixelAodHook.suppressStockAodSubtreeForStandaloneHost(clockLayout, source);
        } catch (Throwable t) {
            PixelAodLog.log("failed to sync Pixel standalone AOD host source=" + source, t);
        }
    }

    private static StandaloneRecord ensureHost(ViewGroup root, ViewGroup clockLayout,
            String source) {
        StandaloneRecord existing;
        synchronized (HOSTS) {
            existing = HOSTS.get(root);
        }
        if (existing != null && existing.host.getParent() == root) {
            pruneDuplicateStandaloneHosts(root, existing.host, source + "#reuse");
            existing.clockLayout = new WeakReference<>(clockLayout);
            existing.generation = ++nextGeneration;
            return existing;
        }
        PixelClockHostView host = findAttachedStandaloneHost(root);
        if (host == null) {
            Context context = root.getContext();
            if (context == null) {
                return null;
            }
            PixelClockHostView candidate = new PixelClockHostView(context, hookClassLoader);
            StandaloneRecord reentrant;
            synchronized (HOSTS) {
                reentrant = HOSTS.get(root);
            }
            if (reentrant != null && reentrant.host.getParent() == root) {
                candidate.detachLifecycle();
                pruneDuplicateStandaloneHosts(root, reentrant.host, source + "#reentrant-reuse");
                reentrant.clockLayout = new WeakReference<>(clockLayout);
                reentrant.generation = ++nextGeneration;
                PixelAodLog.i("coalesced re-entrant Pixel standalone AOD host creation root="
                        + root.getClass().getName()
                        + " generation=" + reentrant.generation
                        + " source=" + source);
                return reentrant;
            }
            PixelClockHostView attachedDuringInit = findAttachedStandaloneHost(root);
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
                FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT);
                params.gravity = Gravity.LEFT | Gravity.TOP;
                root.addView(host, root.getChildCount(), params);
            }
        } else {
            host.setSystemManagedBurnInAllowed(false);
            host.setTag(HOST_TAG);
        }
        pruneDuplicateStandaloneHosts(root, host, source + "#attach");
        StandaloneRecord record = new StandaloneRecord(
                root, host, clockLayout, ++nextGeneration);
        host.setTag(R.id.pixel_clock_host_record, record);
        synchronized (HOSTS) {
            HOSTS.put(root, record);
        }
        PixelAodLog.i("attached Pixel standalone AOD host root=" + root.getClass().getName()
                + " clockLayout="
                + (clockLayout != null ? clockLayout.getClass().getName() : "pending")
                + " generation=" + record.generation
                + " source=" + source);
        return record;
    }

    private static void detachRecord(StandaloneRecord record, String source) {
        if (record == null) {
            return;
        }
        synchronized (HOSTS) {
            HOSTS.remove(record.root);
        }
        try {
            record.host.detachLifecycle();
            record.host.setTag(R.id.pixel_clock_host_record, null);
            if (record.host.getParent() == record.root) {
                record.root.removeView(record.host);
            }
            pruneDuplicateStandaloneHosts(record.root, null, source + "#detach-sweep");
            PixelAodLog.log("detached Pixel standalone AOD host source=" + source);
        } catch (Throwable t) {
            PixelAodLog.log("failed to detach Pixel standalone AOD host source=" + source, t);
        }
    }

    private static PixelClockHostView findAttachedStandaloneHost(ViewGroup root) {
        if (root == null) {
            return null;
        }
        for (int i = root.getChildCount() - 1; i >= 0; i--) {
            View child = root.getChildAt(i);
            if (isStandaloneHostView(child)) {
                return (PixelClockHostView) child;
            }
        }
        View tagged = root.findViewWithTag(HOST_TAG);
        return tagged instanceof PixelClockHostView && tagged.getParent() == root
                ? (PixelClockHostView) tagged : null;
    }

    private static boolean isStandaloneHostView(View view) {
        return view instanceof PixelClockHostView
                && !PixelClockPluginHostController.HOST_TAG.equals(view.getTag());
    }

    private static int pruneDuplicateStandaloneHosts(ViewGroup root, PixelClockHostView keep,
            String source) {
        if (root == null) {
            return 0;
        }
        int pruned = 0;
        for (int i = root.getChildCount() - 1; i >= 0; i--) {
            View child = root.getChildAt(i);
            if (!isStandaloneHostView(child) || child == keep) {
                continue;
            }
            PixelClockHostView orphan = (PixelClockHostView) child;
            orphan.detachLifecycle();
            orphan.setTag(R.id.pixel_clock_host_record, null);
            orphan.setTag(null);
            orphan.setVisibility(View.GONE);
            root.removeView(orphan);
            pruned++;
            PixelAodLog.i("pruned duplicate Pixel standalone AOD host root="
                    + root.getClass().getName()
                    + " source=" + source);
        }
        return pruned;
    }

    private static StandaloneRecord findRecordForClockLayout(ViewGroup clockLayout) {
        if (clockLayout == null) {
            return null;
        }
        ViewParent parent = clockLayout.getParent();
        if (parent instanceof ViewGroup) {
            synchronized (HOSTS) {
                StandaloneRecord byRoot = HOSTS.get((ViewGroup) parent);
                if (byRoot != null) {
                    return byRoot;
                }
            }
        }
        for (StandaloneRecord record : HOSTS.snapshot()) {
            if (record == null) {
                continue;
            }
            ViewGroup candidate = record.clockLayout != null ? record.clockLayout.get() : null;
            if (candidate == clockLayout || record.root == clockLayout) {
                return record;
            }
        }
        return null;
    }

    private static ViewGroup resolveFullScreenAodRoot(ViewGroup clockLayout, Object controller) {
        ViewParent parent = clockLayout.getParent();
        if (parent instanceof ViewGroup) {
            return (ViewGroup) parent;
        }
        if (controller != null) {
            try {
                Object rootLayout = ModernHookBridge.callMethod(controller, "getRootLayout");
                if (rootLayout instanceof ViewGroup) {
                    return (ViewGroup) rootLayout;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Object readAodController(ViewGroup clockLayout) {
        try {
            return ModernHookBridge.getObjectField(clockLayout, "mAodController");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isClockLayoutHiding(ViewGroup clockLayout) {
        try {
            Object hiding = ModernHookBridge.getObjectField(clockLayout, "mHiding");
            return Boolean.TRUE.equals(hiding);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void applySemanticData(StandaloneRecord record,
            PixelClockSemanticAdapter.Snapshot semantic, String source) {
        if (record == null || record.host == null || semantic == null) {
            return;
        }
        record.host.refreshInformationFromExistingAdapters(source);
        record.host.setNotificationIcons(semantic.notificationIcons);
        record.host.setMediaData(semantic.media.title, semantic.media.artist,
                semantic.media.appIcon);
        record.host.setLiveUpdate(semantic.liveUpdate);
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

    private static int hookAfterSafe(Class<?> clazz, String methodName,
            ModernHookBridge.HookCallback callback, Class<?>... parameterTypes) {
        try {
            ModernHookBridge.hookAfter(clazz, methodName, callback, parameterTypes);
            return 1;
        } catch (Throwable t) {
            PixelAodLog.log("standalone AOD hookAfter skipped method=" + methodName, t);
            return 0;
        }
    }

    private static int hookBeforeSafe(Class<?> clazz, String methodName,
            ModernHookBridge.HookCallback callback, Class<?>... parameterTypes) {
        try {
            ModernHookBridge.hookBefore(clazz, methodName, callback, parameterTypes);
            return 1;
        } catch (Throwable t) {
            PixelAodLog.log("standalone AOD hookBefore skipped method=" + methodName, t);
            return 0;
        }
    }

    private static void runOnMain(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            MAIN.post(runnable);
        }
    }

    private static final class StandaloneRecord {
        final ViewGroup root;
        final PixelClockHostView host;
        WeakReference<ViewGroup> clockLayout;
        long generation;
        boolean earlyEntryPrepared;
        volatile long earlyEntryStartedAt;

        StandaloneRecord(ViewGroup root, PixelClockHostView host, ViewGroup clockLayout,
                long generation) {
            this.root = root;
            this.host = host;
            this.clockLayout = new WeakReference<>(clockLayout);
            this.generation = generation;
        }
    }
}
