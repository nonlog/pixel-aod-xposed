package dev.codex.pixelaod;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Raises the ColorOS/OPlus lockscreen notification stack top padding so notification cards sit
 * directly below the Android 17 compact clock instead of leaving the stock OPlus clock band empty.
 */
final class LockscreenStackPositionController {
    private static final String NOTIFICATION_PANEL_VIEW_CONTROLLER =
            "com.android.systemui.shade.NotificationPanelViewController";
    private static final String NOTIFICATION_PANEL_VIEW_CONTROLLER_EX_IMP =
            "com.oplus.systemui.shade.NotificationPanelViewControllerExImp";
    private static final String OPLUS_KEYGUARD_CLOCK_VIEW_MODEL =
            "com.oplus.systemui.keyguard.ui.viewmodel.OplusKeyguardClockViewModel";
    private static final String KEYGUARD_CLOCK_SIZE_CHANGE_WRAPPER =
            "com.oplus.systemui.keyguard.clockstyle.KeyguardClockSizeChangeWrapper";
    private static final float MIN_SAFE_TOP_DP = 56f;

    private static volatile Handler mainHandler;
    private static volatile WeakReference<Object> lastPanelController = new WeakReference<>(null);
    private static volatile int lastReclaimedTopPaddingPx;
    private static volatile int lastLoggedPaddingPx = -1;
    private static volatile boolean lastPanelHasVisibleLockscreenContent;
    private static volatile boolean suppressSmallSizeDeliverHookInstalled;
    private static final AtomicBoolean PENDING_REFRESH = new AtomicBoolean(false);
    private static final Object MISSING_MEMBER = new Object();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> FIELD_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> METHOD_CACHE =
            new ConcurrentHashMap<>();

    private LockscreenStackPositionController() {
    }

    static boolean hasVisibleLockscreenContent() {
        return shouldUseFallbackContentOverride(
                suppressSmallSizeDeliverHookInstalled, lastPanelHasVisibleLockscreenContent);
    }

    /**
     * Live check used during {@code OCCLUDED/bouncer -> LOCKSCREEN} return so the clock preloads
     * directly in {@code SMALL} when expanded lockscreen notifications or media are already active,
     * instead of flashing {@code LARGE} until ColorOS's view-model flow finishes settling.
     */
    static boolean hasLockscreenContentForNativeReturn() {
        Object controller = lastPanelController.get();
        if (controller != null) {
            Object panelObj = readFieldOrNull(controller, "mView");
            View panelView = panelObj instanceof View ? (View) panelObj : null;
            return hasVisiblePanelLockscreenContent(controller, panelView, true);
        }
        return lastPanelHasVisibleLockscreenContent;
    }

    static boolean hasReclaimedLockscreenTopPadding() {
        return lastReclaimedTopPaddingPx > 0;
    }

    private static final long BOUNCER_CLEARANCE_SETTLE_WINDOW_MS = 280L;

    static boolean shouldFreezeCompactClockClearanceLift(boolean reclaimedTopPadding,
            int barState, boolean qsExpanded, boolean ntfCenterTransitionActive,
            float notificationDragAmount, int stackOwnScrollYPx) {
        return shouldFreezeCompactClockClearanceLift(
                reclaimedTopPadding, barState, qsExpanded, ntfCenterTransitionActive,
                notificationDragAmount, stackOwnScrollYPx, false, 1.0f, 0f);
    }

    static boolean shouldFreezeCompactClockClearanceLift(boolean reclaimedTopPadding,
            int barState, boolean qsExpanded, boolean ntfCenterTransitionActive,
            float notificationDragAmount, int stackOwnScrollYPx,
            boolean bouncerOrOccludedTransitionActive, float panelExpansionFraction,
            float stackTranslationYPx) {
        if (reclaimedTopPadding) {
            return true;
        }
        if (barState != 1 || qsExpanded || ntfCenterTransitionActive
                || bouncerOrOccludedTransitionActive) {
            return true;
        }
        if (Float.isFinite(panelExpansionFraction)
                && panelExpansionFraction >= 0f
                && panelExpansionFraction < 0.995f) {
            return true;
        }
        if (Float.isFinite(stackTranslationYPx) && Math.abs(stackTranslationYPx) > 1.0f) {
            return true;
        }
        return notificationDragAmount > 0.5f || stackOwnScrollYPx > 0;
    }

    static boolean isLockedShadeOrShadeTransitionActive(View stackScroller) {
        int ownScrollY = 0;
        float stackTranslationY = 0f;
        if (stackScroller != null) {
            ownScrollY = Math.max(stackScroller.getScrollY(),
                    readIntMethodOrFallback(stackScroller, "getOwnScrollY", 0));
            stackTranslationY = stackScroller.getTranslationY();
        }
        boolean bouncerTransitionOrSettling =
                NativeKeyguardSceneEligibility.isBouncerOrOccludedTransitionOrSettling(
                        PixelAodRuntimeState.nativeKeyguardSceneSnapshot(),
                        android.os.SystemClock.uptimeMillis(),
                        BOUNCER_CLEARANCE_SETTLE_WINDOW_MS);
        Object controller = lastPanelController.get();
        if (controller == null && stackScroller != null) {
            Object candidate = readFieldOrNull(stackScroller, "mNotificationPanelController");
            if (candidate != null) {
                controller = candidate;
                lastPanelController = new WeakReference<>(candidate);
            }
        }
        if (controller == null) {
            return ownScrollY > 0
                    || bouncerTransitionOrSettling
                    || Math.abs(stackTranslationY) > 1.0f;
        }
        int barState = readIntField(controller, "mBarState", 1);
        boolean qsExpanded = isQsExpanded();
        boolean bouncerActive = bouncerTransitionOrSettling || isBouncerShowingOnPanel(controller);
        float panelExpansionFraction = readFloatField(controller, "mExpandedFraction", 1.0f);
        Object shadeTransitionEx = readFieldOrNull(
                controller, "mLockscreenShadeTransitionControllerEx");
        boolean ntfCenterActive = Boolean.TRUE.equals(
                invokeBooleanMethod(shadeTransitionEx, "isOnOrGoingOrLeavingNtfCenter"))
                || Boolean.TRUE.equals(
                        invokeBooleanMethod(shadeTransitionEx, "isOnLockscreenNtfCenter"))
                || Boolean.TRUE.equals(
                        invokeBooleanMethod(shadeTransitionEx, "isAnimRunning"));
        float dragAmount = 0f;
        Object dragObj = invokeObjectMethod(shadeTransitionEx, "getNotificationDragAmount");
        if (dragObj instanceof Number) {
            dragAmount = ((Number) dragObj).floatValue();
        }
        return shouldFreezeCompactClockClearanceLift(
                false, barState, qsExpanded, ntfCenterActive, dragAmount, ownScrollY,
                bouncerActive, panelExpansionFraction, stackTranslationY);
    }

    static boolean shouldUseFallbackContentOverride(boolean nativeSuppressHookInstalled,
            boolean panelVisibleContent) {
        return !nativeSuppressHookInstalled && panelVisibleContent;
    }

    static void install(ClassLoader classLoader) {
        if (classLoader == null) {
            return;
        }
        try {
            Class<?> panelControllerClass = ModernHookBridge.findClass(
                    NOTIFICATION_PANEL_VIEW_CONTROLLER, classLoader);
            ModernHookBridge.hookAfter(panelControllerClass, "updateClockAppearance",
                    param -> onAfterUpdateClockAppearance(param.thisObject));
            PixelAodLog.i("installed LockscreenStackPositionController on "
                    + NOTIFICATION_PANEL_VIEW_CONTROLLER);
        } catch (Throwable t) {
            PixelAodLog.log("LockscreenStackPositionController panel hook skipped", t);
        }

        try {
            Class<?> panelExClass = ModernHookBridge.findClass(
                    NOTIFICATION_PANEL_VIEW_CONTROLLER_EX_IMP, classLoader);
            ModernHookBridge.hookAfter(panelExClass,
                    "getMaxVerticalSpaceForLockScreenNotification", param -> {
                        Object raw = param.getResult();
                        if (!(raw instanceof Number)) {
                            return;
                        }
                        int reclaimed = lastReclaimedTopPaddingPx;
                        if (reclaimed <= 0) {
                            return;
                        }
                        float adjusted = resolveAdjustedMaxVerticalSpacePx(
                                ((Number) raw).floatValue(), reclaimed);
                        param.setResult(adjusted);
                    });
        } catch (Throwable t) {
            PixelAodLog.log("LockscreenStackPositionController max-space hook skipped", t);
        }

        installSuppressSmallSizeDeliverHook(classLoader);
    }

    private static void installSuppressSmallSizeDeliverHook(ClassLoader classLoader) {
        try {
            Class<?> viewModelClass = ModernHookBridge.findClass(
                    OPLUS_KEYGUARD_CLOCK_VIEW_MODEL, classLoader);
            ModernHookBridge.hookBefore(viewModelClass, "setSuppressSmallSizeDeliver", param -> {
                if (param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof Boolean)) {
                    return;
                }
                boolean requested = (Boolean) param.args[0];
                if (!requested) {
                    return;
                }
                Context context = readContextField(param.thisObject);
                boolean clockEnabled = isLockscreenClockEnabled(context);
                boolean resolved = resolveSuppressSmallSizeDeliver(clockEnabled, requested);
                if (!resolved) {
                    param.args[0] = Boolean.FALSE;
                    PixelAodLog.log("cleared OplusKeyguardClockViewModel#setSuppressSmallSizeDeliver(true)");
                }
            }, boolean.class);
            suppressSmallSizeDeliverHookInstalled = true;
            PixelAodLog.i("installed suppressSmallSizeDeliver hook on "
                    + OPLUS_KEYGUARD_CLOCK_VIEW_MODEL);
        } catch (Throwable t) {
            PixelAodLog.log("OplusKeyguardClockViewModel#setSuppressSmallSizeDeliver hook skipped", t);
        }

        try {
            Class<?> wrapperClass = ModernHookBridge.findClass(
                    KEYGUARD_CLOCK_SIZE_CHANGE_WRAPPER, classLoader);
            ModernHookBridge.hookBefore(wrapperClass, "pluginClockSize", param -> {
                Object suppressed = readFieldOrNull(param.thisObject, "suppressSmallSizeDeliver");
                if (!Boolean.TRUE.equals(suppressed)) {
                    return;
                }
                Context context = readContextField(param.thisObject);
                if (!resolveSuppressSmallSizeDeliver(isLockscreenClockEnabled(context), true)) {
                    writeBooleanField(param.thisObject, "suppressSmallSizeDeliver", false);
                    PixelAodLog.log("cleared KeyguardClockSizeChangeWrapper#suppressSmallSizeDeliver");
                }
            }, boolean.class);
            PixelAodLog.i("installed pluginClockSize guard on "
                    + KEYGUARD_CLOCK_SIZE_CHANGE_WRAPPER);
        } catch (Throwable t) {
            PixelAodLog.log("KeyguardClockSizeChangeWrapper#pluginClockSize hook skipped", t);
        }
    }

    static boolean resolveSuppressSmallSizeDeliver(boolean clockEnabled,
            boolean requestedSuppress) {
        return !clockEnabled && requestedSuppress;
    }

    private static boolean isLockscreenClockEnabled(Context context) {
        if (context == null) {
            return true;
        }
        return PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_MODULE_ENABLED, true)
                && PixelAodSettings.getBoolean(
                        context, PixelAodSettings.KEY_LOCKSCREEN_CLOCK, true);
    }

    private static Context readContextField(Object owner) {
        Object value = readFieldOrNull(owner, "context");
        if (value instanceof Context) {
            return (Context) value;
        }
        Object fallback = readFieldOrNull(owner, "mContext");
        return fallback instanceof Context ? (Context) fallback : null;
    }

    static void requestRefresh(String source) {
        if (!PENDING_REFRESH.compareAndSet(false, true)) {
            return;
        }
        Runnable task = () -> {
            PENDING_REFRESH.set(false);
            Object controller = lastPanelController.get();
            if (controller == null) {
                return;
            }
            try {
                Method method = findMethod(controller.getClass(),
                        "positionClockAndNotifications", boolean.class);
                if (method != null) {
                    method.invoke(controller, true);
                    return;
                }
                Method updateClock = findMethod(controller.getClass(), "updateClockAppearance");
                Method updatePadding = findMethod(
                        controller.getClass(), "requestScrollerTopPaddingUpdate");
                if (updateClock != null) {
                    updateClock.invoke(controller);
                }
                if (updatePadding != null) {
                    updatePadding.invoke(controller);
                }
            } catch (Throwable t) {
                PixelAodLog.log("LockscreenStackPositionController refresh failed source="
                        + source, t);
            }
        };
        Handler handler = mainHandler();
        if (handler != null) {
            handler.post(task);
        } else {
            PENDING_REFRESH.set(false);
        }
    }

    private static Handler mainHandler() {
        Handler handler = mainHandler;
        if (handler == null) {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper == null) {
                return null;
            }
            handler = new Handler(mainLooper);
            mainHandler = handler;
        }
        return handler;
    }

    private static void onAfterUpdateClockAppearance(Object controller) {
        if (controller == null) {
            return;
        }
        Object viewObj = readFieldOrNull(controller, "mView");
        if (!(viewObj instanceof View)) {
            return;
        }
        View panelView = (View) viewObj;
        if (!PrimaryDisplayPolicy.isPrimary(panelView)) {
            return;
        }
        lastPanelController = new WeakReference<>(controller);
        Context context = panelView.getContext();
        if (context == null) {
            return;
        }

        Object result = readFieldOrNull(controller, "mClockPositionResult");
        if (result == null) {
            return;
        }
        int stockPadding = readIntField(result, "stackScrollerPadding", -1);
        if (stockPadding <= 0) {
            lastReclaimedTopPaddingPx = 0;
            return;
        }

        boolean clockEnabled = PixelAodSettings.getBoolean(
                context, PixelAodSettings.KEY_MODULE_ENABLED, true)
                && PixelAodSettings.getBoolean(
                        context, PixelAodSettings.KEY_LOCKSCREEN_CLOCK, true);
        boolean raiseEnabled = PixelAodSettings.getBoolean(
                context, PixelAodSettings.KEY_RAISE_LOCKSCREEN_NOTIFICATIONS, true);
        boolean panelVisibleContent = hasVisiblePanelLockscreenContent(controller, panelView);
        boolean previousPanelVisibleContent = lastPanelHasVisibleLockscreenContent;
        lastPanelHasVisibleLockscreenContent = panelVisibleContent;
        if (!suppressSmallSizeDeliverHookInstalled
                && clockEnabled && PixelAodRuntimeState.isDeviceInteractive(context)
                && (panelVisibleContent != previousPanelVisibleContent
                || (panelVisibleContent
                && PixelClockPluginHostController.isPrimaryLockscreenLargeScene()))) {
            PixelClockPluginHostController.onLockscreenNotificationContentChanged(
                    panelVisibleContent,
                    "LockscreenStackPositionController#updateClockAppearance");
        }
        boolean compactActive = resolveEffectiveCompactActive(
                panelVisibleContent,
                PixelClockPluginHostController.isPrimaryLockscreenCompactScene(),
                PixelClockPluginHostController.isPrimaryLockscreenLargeScene());
        int desiredTopPx = ActiveClockRendererController.desiredLockscreenNotificationTopInWindowPx();
        float density = panelView.getResources().getDisplayMetrics().density;
        int minSafeTopPx = Math.round(MIN_SAFE_TOP_DP * (density > 0f ? density : 1f));

        int resolvedPadding = resolveStackScrollerPaddingPx(
                clockEnabled, raiseEnabled, compactActive,
                stockPadding, desiredTopPx, minSafeTopPx);
        if (resolvedPadding != stockPadding) {
            writeIntField(result, "stackScrollerPadding", resolvedPadding);
            boolean splitShade = Boolean.TRUE.equals(
                    readFieldOrNull(controller, "mSplitShadeEnabled"));
            if (!splitShade) {
                int stockExpanded = readIntField(result, "stackScrollerPaddingExpanded", -1);
                if (stockExpanded > resolvedPadding) {
                    writeIntField(result, "stackScrollerPaddingExpanded", resolvedPadding);
                }
            }
            lastReclaimedTopPaddingPx = Math.max(0, stockPadding - resolvedPadding);
            if (Math.abs(resolvedPadding - lastLoggedPaddingPx) >= 4) {
                lastLoggedPaddingPx = resolvedPadding;
                PixelAodLog.log("raised lockscreen stackScrollerPadding stock=" + stockPadding
                        + " resolved=" + resolvedPadding
                        + " desired=" + desiredTopPx
                        + " reclaimed=" + lastReclaimedTopPaddingPx);
            }
        } else {
            lastReclaimedTopPaddingPx = 0;
        }
    }

    static int resolveStackScrollerPaddingPx(boolean clockEnabled, boolean raiseEnabled,
            boolean compactActive, int stockPaddingPx, int desiredTopPx, int minSafeTopPx) {
        if (!clockEnabled || !raiseEnabled || !compactActive
                || stockPaddingPx <= 0 || desiredTopPx <= 0) {
            return stockPaddingPx;
        }
        int clampedDesired = Math.max(Math.max(0, minSafeTopPx), desiredTopPx);
        return Math.min(stockPaddingPx, clampedDesired);
    }

    static float resolveAdjustedMaxVerticalSpacePx(float stockMaxSpacePx,
            int reclaimedTopPaddingPx) {
        if (stockMaxSpacePx <= 0f || reclaimedTopPaddingPx <= 0) {
            return Math.max(0f, stockMaxSpacePx);
        }
        return stockMaxSpacePx + reclaimedTopPaddingPx;
    }

    private static final float BOTTOM_CAPSULE_CUTOFF_RATIO = 0.78f;
    private static final float MIN_VISIBLE_ROW_HEIGHT_DP = 24f;

    static boolean resolveEffectiveCompactActive(boolean panelVisibleContent,
            boolean primaryLockscreenCompactScene, boolean primaryLockscreenLargeScene) {
        if (primaryLockscreenLargeScene) {
            return false;
        }
        return panelVisibleContent || primaryLockscreenCompactScene;
    }

    private static boolean hasVisiblePanelLockscreenContent(Object controller, View panelView) {
        return hasVisiblePanelLockscreenContent(controller, panelView, false);
    }

    private static boolean hasVisiblePanelLockscreenContent(Object controller, View panelView,
            boolean allowHiddenStack) {
        Object keyguardMedia = readFieldOrNull(controller, "mKeyguardMediaController");
        if (Boolean.TRUE.equals(invokeBooleanMethod(keyguardMedia, "isVisible"))) {
            return true;
        }
        Object splitObj = readFieldOrNull(controller, "mSplitShadeEnabled");
        if (Boolean.TRUE.equals(splitObj)) {
            Object mediaMgr = readFieldOrNull(controller, "mMediaDataManager");
            if (Boolean.TRUE.equals(invokeBooleanMethod(mediaMgr, "hasActiveMedia"))) {
                return true;
            }
        }
        Boolean hasVisible = invokeBooleanMethod(controller, "hasVisibleNotifications");
        if (!Boolean.TRUE.equals(hasVisible)) {
            return false;
        }
        ViewGroup stack = findNotificationStack(controller, panelView);
        if (stack == null) {
            return false;
        }
        return hasVisibleExpandedNotificationRow(stack, allowHiddenStack);
    }

    private static ViewGroup findNotificationStack(Object controller, View panelView) {
        Object stackController = readFieldOrNull(
                controller, "mNotificationStackScrollLayoutController");
        Object stackView = invokeObjectMethod(stackController, "getView");
        if (stackView instanceof ViewGroup) {
            return (ViewGroup) stackView;
        }
        if (panelView != null) {
            int id = panelView.getResources().getIdentifier(
                    "notification_stack_scroller", "id", "com.android.systemui");
            if (id != 0) {
                View found = panelView.findViewById(id);
                if (found instanceof ViewGroup) {
                    return (ViewGroup) found;
                }
            }
        }
        return null;
    }

    private static boolean hasVisibleExpandedNotificationRow(ViewGroup stack,
            boolean allowHiddenStack) {
        if (stack == null) {
            return false;
        }
        boolean hiddenByAodTransition =
                LockscreenStackAodTransitionController.isManagingStackHidden();
        if (!allowHiddenStack && !hiddenByAodTransition
                && (!stack.isShown() || stack.getAlpha() <= 0.05f)) {
            return false;
        }
        int screenHeight = stack.getResources().getDisplayMetrics().heightPixels;
        float density = stack.getResources().getDisplayMetrics().density;
        int minVisibleHeightPx = Math.round(MIN_VISIBLE_ROW_HEIGHT_DP * (density > 0f ? density : 1f));
        int bottomCutoffY = screenHeight > 0
                ? Math.round(screenHeight * BOTTOM_CAPSULE_CUTOFF_RATIO) : Integer.MAX_VALUE;
        int[] location = new int[2];
        int childCount = stack.getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = stack.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0.05f) {
                continue;
            }
            if (!isNotificationRowClassName(child.getClass().getSimpleName())) {
                continue;
            }
            if (isNotificationRowCollapsedIntoShelf(child)) {
                continue;
            }
            int actualHeight = readIntMethodOrFallback(child, "getActualHeight", child.getHeight());
            int clipTop = readIntMethodOrFallback(child, "getClipTopAmount", 0);
            int clipBottom = readIntMethodOrFallback(child, "getClipBottomAmount", 0);
            if (actualHeight - clipTop - clipBottom < minVisibleHeightPx) {
                continue;
            }
            child.getLocationOnScreen(location);
            if (location[1] >= bottomCutoffY) {
                continue;
            }
            return true;
        }
        return false;
    }

    static boolean isNotificationRowClassName(String simpleName) {
        if (simpleName == null || simpleName.isEmpty()) {
            return false;
        }
        return simpleName.contains("ExpandableNotificationRow")
                || simpleName.contains("NotificationRow")
                || simpleName.contains("OplusCustomRow")
                || simpleName.contains("MediaContainerView");
    }

    private static boolean isNotificationRowCollapsedIntoShelf(View row) {
        if (Boolean.TRUE.equals(invokeBooleanMethod(row, "isInShelf"))) {
            return true;
        }
        Object viewState = invokeObjectMethod(row, "getViewState");
        if (viewState != null) {
            if (Boolean.TRUE.equals(readFieldOrNull(viewState, "inShelf"))) {
                return true;
            }
            if (Boolean.TRUE.equals(readFieldOrNull(viewState, "hidden"))) {
                return true;
            }
        }
        return false;
    }

    private static Object invokeObjectMethod(Object target, String name) {
        if (target == null) {
            return null;
        }
        try {
            Method method = findMethod(target.getClass(), name);
            if (method == null) {
                return null;
            }
            return method.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int readIntMethodOrFallback(Object target, String name, int fallback) {
        Object value = invokeObjectMethod(target, name);
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    private static Boolean invokeBooleanMethod(Object target, String name) {
        if (target == null) {
            return null;
        }
        try {
            Method method = findMethod(target.getClass(), name);
            if (method == null) {
                return null;
            }
            Object value = method.invoke(target);
            return value instanceof Boolean ? (Boolean) value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findMethod(Class<?> type, String name, Class<?>... parameterTypes) {
        if (type == null || name == null) {
            return null;
        }
        String key;
        if (parameterTypes == null || parameterTypes.length == 0) {
            key = name;
        } else {
            StringBuilder sb = new StringBuilder(name).append('(');
            for (int i = 0; i < parameterTypes.length; i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(parameterTypes[i].getName());
            }
            key = sb.append(')').toString();
        }
        ConcurrentHashMap<String, Object> classMethods = METHOD_CACHE.computeIfAbsent(
                type, ignored -> new ConcurrentHashMap<>());
        Object cached = classMethods.get(key);
        if (cached != null) {
            return cached == MISSING_MEMBER ? null : (Method) cached;
        }
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                Method method = current.getDeclaredMethod(name, parameterTypes);
                method.setAccessible(true);
                classMethods.put(key, method);
                return method;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        classMethods.put(key, MISSING_MEMBER);
        return null;
    }

    static boolean isQsExpanded() {
        Object controller = lastPanelController.get();
        if (controller == null) {
            return false;
        }
        Object expanded = readFieldOrNull(controller, "mQsExpanded");
        if (expanded instanceof Boolean && (Boolean) expanded) {
            return true;
        }
        Object fraction = readFieldOrNull(controller, "mQsExpansionFraction");
        if (fraction instanceof Number && ((Number) fraction).floatValue() > 0.01f) {
            return true;
        }
        return false;
    }

    static int currentBarState(int fallback) {
        Object controller = lastPanelController.get();
        return controller != null ? readIntField(controller, "mBarState", fallback) : fallback;
    }

    static float currentQsExpansionFraction() {
        Object controller = lastPanelController.get();
        if (controller == null) {
            return 0f;
        }
        return readFloatField(controller, "mQsExpansionFraction", 0f);
    }

    static boolean isPanelBouncerShowing() {
        return isBouncerShowingOnPanel(lastPanelController.get());
    }

    private static boolean isBouncerShowingOnPanel(Object controller) {
        if (controller == null) {
            return false;
        }
        Object showing = readFieldOrNull(controller, "mBouncerShowing");
        if (showing instanceof Boolean && (Boolean) showing) {
            return true;
        }
        return Boolean.TRUE.equals(invokeBooleanMethod(controller, "isBouncerShowing"));
    }

    private static Field findField(Class<?> type, String name) {
        if (type == null || name == null) {
            return null;
        }
        ConcurrentHashMap<String, Object> classFields = FIELD_CACHE.computeIfAbsent(
                type, ignored -> new ConcurrentHashMap<>());
        Object cached = classFields.get(name);
        if (cached != null) {
            return cached == MISSING_MEMBER ? null : (Field) cached;
        }
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                classFields.put(name, field);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            } catch (Throwable ignored) {
                classFields.put(name, MISSING_MEMBER);
                return null;
            }
        }
        classFields.put(name, MISSING_MEMBER);
        return null;
    }

    private static Object readFieldOrNull(Object owner, String name) {
        if (owner == null) {
            return null;
        }
        Field field = findField(owner.getClass(), name);
        if (field == null) {
            return null;
        }
        try {
            return field.get(owner);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int readIntField(Object owner, String name, int fallback) {
        Object value = readFieldOrNull(owner, name);
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    private static float readFloatField(Object owner, String name, float fallback) {
        Object value = readFieldOrNull(owner, name);
        return value instanceof Number ? ((Number) value).floatValue() : fallback;
    }

    private static void writeIntField(Object owner, String name, int value) {
        if (owner == null) {
            return;
        }
        Field field = findField(owner.getClass(), name);
        if (field == null) {
            return;
        }
        try {
            field.setInt(owner, value);
        } catch (Throwable ignored) {
        }
    }

    private static void writeBooleanField(Object owner, String name, boolean value) {
        if (owner == null) {
            return;
        }
        Field field = findField(owner.getClass(), name);
        if (field == null) {
            return;
        }
        try {
            field.setBoolean(owner, value);
        } catch (Throwable ignored) {
        }
    }
}
