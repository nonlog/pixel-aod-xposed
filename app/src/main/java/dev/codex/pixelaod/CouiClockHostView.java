package dev.codex.pixelaod;

import android.animation.ObjectAnimator;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.BatteryManager;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.Calendar;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The single COUI_PORT primary clock owner.
 *
 * <p>This host is intentionally independent from the legacy Pixel clock classes. It owns the
 * glyphs, information slots, AOD content, battery slot, presentation state, burn-in input, and
 * every target animation for one ClockPlugin root.</p>
 */
final class CouiClockHostView extends FrameLayout {
    static final String LARGE_VARIATION = CouiClockFontPolicy.LARGE_VARIATION;
    static final String SMALL_VARIATION = CouiClockFontPolicy.SMALL_VARIATION;
    static final String AOD_LARGE_VARIATION = CouiClockFontPolicy.AOD_LARGE_VARIATION;
    static final String AOD_SMALL_VARIATION = CouiClockFontPolicy.AOD_SMALL_VARIATION;
    static final String TABULAR_NUMBERS = CouiClockFontPolicy.TABULAR_NUMBERS;
    static final String COLON = ":";
    static final long TARGET_TRANSITION_MS = CouiClockPresentationModel.TARGET_TRANSITION_MS;
    static final long LIVE_FADE_OUT_MS = CouiClockPresentationModel.LIVE_FADE_OUT_MS;
    static final long LIVE_FADE_IN_MS = CouiClockPresentationModel.LIVE_FADE_IN_MS;
    static final float COLON_START_FRACTION = CouiClockPresentationModel.COLON_START_FRACTION;
    static final float COLON_DURATION_FRACTION = CouiClockPresentationModel.COLON_DURATION_FRACTION;
    static final int MAX_NOTIFICATION_ICONS =
            CouiClockNotificationOverflowPolicy.MAX_VISIBLE_ICONS;

    private static final int INFORMATION_COLOR = Color.WHITE;
    private static final float LARGE_COLON_SCALE = 0.44f;
    private static final float COMPACT_COLON_TRACKING_SCALE = 0.55f;
    private static final float LARGE_LINE_WIDTH_RATIO = 0.82f;
    private static final float LARGE_INFO_WIDTH_MULTIPLIER = 1.90f;
    private static final float LARGE_INFO_SIDE_GAP_DP = 10f;
    private static final float BATTERY_Y_OFFSET_DP = 8f;
    private static final long NOTIFICATION_LIFT_ANIMATION_MS = 260L;

    private final PathInterpolator motionInterpolator =
            new PathInterpolator(CouiClockPresentationModel.MOTION_X1,
                    CouiClockPresentationModel.MOTION_Y1,
                    CouiClockPresentationModel.MOTION_X2,
                    CouiClockPresentationModel.MOTION_Y2);
    private final Calendar calendar = Calendar.getInstance();
    private final CouiClockTransitionGeneration transitionGeneration =
            new CouiClockTransitionGeneration();
    private final CouiClockTransitionGeneration liveAodTransitionGeneration =
            new CouiClockTransitionGeneration();
    private final CouiClockRomTextAnimatorRuntime morphRuntime;
    private final GlyphSet largeSet;
    private final GlyphSet compactSet;
    private final GlyphSet aodLargeSet;
    private final GlyphSet aodCompactSet;
    private final GlyphSet[] glyphSets;
    private final LinearLayout dateGroup;
    private final LinearLayout weatherGroup;
    private final TextView dateView;
    private final TextView weekView;
    private final ImageView weatherIconView;
    private final TextView weatherView;
    private final LinearLayout contextualGroup;
    private final ImageView contextualIconView;
    private final TextView contextualView;
    private final LinearLayout notificationIconRow;
    private final TextView notificationOverflowView;
    private final LinearLayout mediaGroup;
    private final TextView mediaTitleView;
    private final LinearLayout mediaSubtitleRow;
    private final ImageView mediaAppIconView;
    private final TextView mediaArtistView;
    private final TextView batteryView;
    private final BroadcastReceiver batteryReceiver;
    private final BroadcastReceiver timeReceiver;
    private final Map<View, CouiClockAppliedTargetPolicy.Glyph> appliedGlyphTargets =
            new IdentityHashMap<>();
    private final Map<View, CouiClockAppliedTargetPolicy.Information> appliedInformationTargets =
            new IdentityHashMap<>();

    // The Large forecast anchor must not follow transient ImageView visibility/layout passes.
    // Capture one content width per forecast card and hold it through its visible lifetime.
    private ContextualAtAGlanceCard stableLargeForecastCard = ContextualAtAGlanceCard.none();
    private float stableLargeForecastContentWidthPx = Float.NaN;

    private CouiClockPresentationModel presentation = new CouiClockPresentationModel(
            CouiClockPresentationModel.Scene.LARGE, false, false,
            CouiClockPresentationModel.AodContent.none());
    private AodData aodData = AodData.empty();
    private CouiClockTimeTickPolicy.ClockState lastClockState;
    private boolean refreshingClockTime;
    private long pendingEntryToken;
    private boolean aodEntryInProgress;
    // Native FINISHED can arrive while the normal 550 ms lockscreen target is still settling.
    private long aodExitAnimationDeadlineUptimeMillis;
    private boolean liveCrossfadeInProgress;
    private AodData deferredAodData;
    private CouiClockPresentationModel.AodContent deferredAodContent;
    private CouiClockPresentationModel.AodContent deferredLiveAodContent;
    private Runnable beginAodFrameRunnable;
    private Runnable finishAodEntryRunnable;
    private Runnable finishLiveCrossfadeRunnable;
    private ViewTreeObserver.OnPreDrawListener pendingLivePreDrawListener;
    private boolean liveAodRetargetPending;
    private Runnable pendingTargetApplyRunnable;
    private boolean pendingTargetApply;
    private boolean pendingTargetApplyAnimated;
    private ObjectAnimator colonAlphaAnimator;
    private float burnInX;
    private float burnInY;
    private boolean manualBurnIn;
    private boolean batteryReceiverRegistered;
    private boolean timeReceiverRegistered;
    private int lastBatteryLevel = -1;
    private CouiBatteryStatusPolicy.State lastBatteryState;
    private int clockBaseWidth;
    private int designWidthPx;
    private String timeText = "0000";
    private int monetColor = Integer.MIN_VALUE;
    private int aodMonetColor = Integer.MIN_VALUE;
    private Boolean informationShadowApplied;
    private String diagnosticSource = "constructor";
    private String lastTargetDiagnosticSignature;
    private float contextualTargetTopPx;
    private float lastCompactClockVisualTopPx;
    private float lastCompactClockVisualBottomPx;
    private float lastCompactInfoBottomPx;
    private WeakReference<View> notificationStackScrollerRef;
    private float appliedLockscreenClockLiftPx;
    private float cachedNotificationRowTopPx = Float.NaN;
    private long lastNotificationRowScanMs;
    private long lastScrollerMissLogMs;
    private final Runnable notificationClearanceTick = new Runnable() {
        @Override
        public void run() {
            if (isAttachedToWindow()) {
                applyLockscreenNotificationClearance();
            }
        }
    };
    private boolean contextualSurfaceActive;
    private boolean deferredSmallContextualReveal;
    private boolean smallAodContextualTransitionInProgress;
    private Runnable finishSmallAodContextualTransitionRunnable;

    CouiClockHostView(Context context) {
        this(context, context != null ? context.getClassLoader() : null);
    }

    CouiClockHostView(Context context, ClassLoader classLoader) {
        super(context);
        ClassLoader effectiveClassLoader = classLoader != null
                ? classLoader : context.getClassLoader();
        Typeface largeTypeface = CouiClockFontLoader.buildCustomFont(context, LARGE_VARIATION);
        morphRuntime = CouiClockRomTextAnimatorRuntime.create(context, effectiveClassLoader,
                largeTypeface);
        PixelAodLog.log("COUI host runtime decision rendererMode=COUI_PORT"
                + " morphRuntimeAvailable=" + (morphRuntime != null)
                + " glyphMode=" + CouiClockFontPolicy.glyphMode(
                CouiClockPresentationModel.Scene.LARGE, false, morphRuntime != null)
                + " fontVariation=" + LARGE_VARIATION);
        largeSet = createGlyphSet(LARGE_VARIATION, morphRuntime != null);
        compactSet = createGlyphSet(SMALL_VARIATION, false);
        aodLargeSet = createGlyphSet(AOD_LARGE_VARIATION, false);
        aodCompactSet = createGlyphSet(AOD_SMALL_VARIATION, false);
        glyphSets = new GlyphSet[]{largeSet, compactSet, aodLargeSet, aodCompactSet};

        dateGroup = new LinearLayout(context);
        dateGroup.setOrientation(LinearLayout.HORIZONTAL);
        dateGroup.setGravity(android.view.Gravity.CENTER_VERTICAL);
        dateGroup.setClipChildren(false);
        weekView = informationText(17f, 500, true);
        dateView = informationText(17f, 500, true);
        dateGroup.addView(dateView);
        dateGroup.addView(weekView);

        weatherGroup = new LinearLayout(context);
        weatherGroup.setOrientation(LinearLayout.HORIZONTAL);
        weatherGroup.setGravity(android.view.Gravity.CENTER_VERTICAL);
        weatherGroup.setClipChildren(false);
        weatherIconView = new ImageView(context);
        weatherIconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        weatherIconView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int weatherIconInset = dp(CouiClockGeometryPolicy.WEATHER_ICON_CONTENT_INSET_DP);
        weatherIconView.setPadding(weatherIconInset, weatherIconInset, weatherIconInset,
                weatherIconInset);
        weatherIconView.setVisibility(GONE);
        LinearLayout.LayoutParams weatherIconParams = new LinearLayout.LayoutParams(
                dp(CouiClockGeometryPolicy.WEATHER_ICON_SLOT_DP),
                dp(CouiClockGeometryPolicy.WEATHER_ICON_SLOT_DP));
        weatherIconParams.setMarginEnd(dp(CouiClockGeometryPolicy.WEATHER_ICON_GAP_DP));
        weatherGroup.addView(weatherIconView, weatherIconParams);
        weatherView = informationText(17f, 500, true);
        weatherGroup.addView(weatherView);

        contextualGroup = new LinearLayout(context);
        contextualGroup.setOrientation(LinearLayout.HORIZONTAL);
        contextualGroup.setGravity(android.view.Gravity.CENTER_VERTICAL);
        contextualGroup.setClipChildren(false);
        contextualGroup.setVisibility(GONE);
        contextualGroup.setAlpha(0f);
        contextualIconView = new ImageView(context);
        contextualIconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        contextualIconView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams contextualIconParams = new LinearLayout.LayoutParams(
                dp(PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP),
                dp(PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP));
        contextualIconParams.setMarginEnd(dp(PixelAodVisualStyle.CALENDAR_ICON_SPACING_DP));
        contextualGroup.addView(contextualIconView, contextualIconParams);
        contextualView = informationText(PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP,
                PixelAodVisualStyle.Aod.INFO_WEIGHT);
        contextualView.setEllipsize(TextUtils.TruncateAt.END);
        contextualView.setMaxLines(1);
        contextualGroup.addView(contextualView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        notificationIconRow = new LinearLayout(context);
        notificationIconRow.setOrientation(LinearLayout.HORIZONTAL);
        notificationIconRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        notificationIconRow.setClipChildren(false);
        notificationIconRow.setAlpha(0f);
        notificationOverflowView = informationText(16f, 500);
        notificationOverflowView.setGravity(android.view.Gravity.CENTER);
        notificationOverflowView.setVisibility(GONE);
        LinearLayout.LayoutParams overflowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        overflowParams.setMarginStart(dp(16));
        notificationIconRow.addView(notificationOverflowView, overflowParams);

        mediaGroup = new LinearLayout(context);
        mediaGroup.setOrientation(LinearLayout.VERTICAL);
        mediaGroup.setGravity(android.view.Gravity.START);
        mediaGroup.setClipChildren(false);
        mediaGroup.setAlpha(0f);
        mediaTitleView = informationText(18f, 500);
        mediaTitleView.setGravity(android.view.Gravity.START);
        mediaTitleView.setMaxLines(1);
        mediaTitleView.setEllipsize(TextUtils.TruncateAt.END);
        mediaGroup.addView(mediaTitleView);
        mediaSubtitleRow = new LinearLayout(context);
        mediaSubtitleRow.setOrientation(LinearLayout.HORIZONTAL);
        mediaSubtitleRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(4);
        mediaGroup.addView(mediaSubtitleRow, subtitleParams);
        mediaAppIconView = new ImageView(context);
        mediaAppIconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mediaAppIconView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams mediaIconParams = new LinearLayout.LayoutParams(dp(18), dp(18));
        mediaIconParams.setMarginEnd(dp(6));
        mediaSubtitleRow.addView(mediaAppIconView, mediaIconParams);
        mediaArtistView = informationText(15f, 450);
        mediaArtistView.setMaxLines(1);
        mediaArtistView.setEllipsize(TextUtils.TruncateAt.END);
        mediaSubtitleRow.addView(mediaArtistView);

        batteryView = informationText(14f, 450);
        batteryView.setAlpha(0f);

        setClipChildren(false);
        setClipToPadding(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (Build.VERSION.SDK_INT >= 28) {
            setScreenReaderFocusable(true);
        }
        GlyphSet[] attachedGlyphSets = morphRuntime != null
                ? new GlyphSet[]{largeSet} : glyphSets;
        for (GlyphSet glyphSet : attachedGlyphSets) {
            for (TextView digit : glyphSet.digits) {
                addView(digit, glyphLayoutParams());
            }
            addView(glyphSet.colon, glyphLayoutParams());
        }
        addView(dateGroup, glyphLayoutParams());
        addView(weatherGroup, glyphLayoutParams());
        addView(contextualGroup, glyphLayoutParams());
        addView(notificationIconRow, glyphLayoutParams());
        addView(mediaGroup, glyphLayoutParams());
        addView(batteryView, glyphLayoutParams());

        batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverContext, Intent intent) {
                updateBattery(intent);
            }
        };
        timeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverContext, Intent intent) {
                String action = intent == null ? null : intent.getAction();
                if (CouiClockTimeTickPolicy.acceptsAction(action)) {
                    if (CouiClockTimeTickPolicy.invalidatesClockFormat(action)) {
                        lastClockState = null;
                    }
                    onTimeTick("broadcast:" + action);
                }
            }
        };
        onTimeTick();
        setMediaData("", "", null);
        updateMonetColor();
        updateAccessibilitySemantics();
        scheduleApplyTargets(false);
    }

    /** Applies the canonical scene/content state through the host's sole target path. */
    void present(CouiClockPresentationModel next, boolean animate, String source) {
        if (next == null) {
            return;
        }
        diagnosticSource = source == null ? "present" : source;
        if (aodEntryInProgress && next.dozing()) {
            deferAodContent(next.content());
            return;
        }
        if (liveCrossfadeInProgress && next.dozing() && next.partialAod()) {
            deferredLiveAodContent = normalizeContent(next.content());
            return;
        }
        CouiClockPresentationModel previous = presentation;
        boolean animatedSmallAodEntry = previous != null
                && !previous.dozing()
                && next.dozing()
                && next.visualScene() == CouiClockPresentationModel.Scene.SMALL
                && SystemAnimationScalePolicy.shouldAnimate(animate);
        boolean exitingAod = previous != null && previous.dozing() && !next.dozing();
        if (exitingAod && SystemAnimationScalePolicy.shouldAnimate(animate)) {
            aodExitAnimationDeadlineUptimeMillis = SystemClock.uptimeMillis()
                    + TARGET_TRANSITION_MS;
        } else if (next.dozing()) {
            aodExitAnimationDeadlineUptimeMillis = 0L;
        }
        cancelAodEntryTransaction();
        if (!next.dozing() || !next.partialAod()) {
            cancelLiveAodCrossfade();
        }
        if (!next.dozing() || next.visualScene() != CouiClockPresentationModel.Scene.SMALL) {
            cancelSmallAodContextualTransition();
        }
        if (animatedSmallAodEntry) {
            beginSmallAodContextualTransition();
        }
        presentation = next;
        // Geometry priming must consume the same burn-in owner/value as the target transaction.
        // Resolving it after contextual pixels were prepared allowed a second X/Y write.
        updateBurnInForPresentation();
        refreshContextualFromExistingAdapters(diagnosticSource + "#presentation", false);
        applyDataForContent(next.content());
        applyClockColors();
        scheduleApplyTargets(animate);
        if (animatedSmallAodEntry) {
            scheduleSmallAodContextualTransitionFinish();
        }
    }

    /**
     * Synchronously parks the persistent host on the first frame that a screen-off-from-unlocked
     * partial AOD is allowed to expose. This deliberately uses the non-dozing geometry for the
     * normalized entry scene, matching beginAodEntry()'s first transaction, but it does so during
     * WakefulnessLifecycle#dispatchStartedGoingToSleep instead of waiting for OPlus's later
     * ClockPlugin render. Any queued LARGE/UNLOCKED target animation is cancelled before the snap.
     */
    void prearmNonLockscreenAodEntry(CouiClockPresentationModel next, String source) {
        if (next == null || !next.dozing()) {
            return;
        }
        diagnosticSource = source == null ? "prearm-non-lockscreen-aod" : source;
        cancelAodEntryTransaction();
        cancelPendingLiveAodRetarget(true);
        cancelLiveAodCrossfade();
        cancelScheduledTargetApply();
        cancelRunningPropertyAnimations();
        CouiClockPresentationModel.AodContent entryContent = normalizeContent(next.content());
        presentation = new CouiClockPresentationModel(next.requestedScene(), false, false,
                entryContent);
        refreshContextualFromExistingAdapters(diagnosticSource + "#prearm", false);
        applyDataForContent(entryContent);
        updateBurnInForPresentation();
        applyClockColors();
        applyTargets(false, 0L);
    }

    /**
     * Direct-final variant of the non-lockscreen pre-arm. The first drawable frame is already the
     * normalized AOD endpoint, so the subsequent vendor AOD render must not replay a position or
     * variable-font weight morph.
     */
    void prearmNonLockscreenAodFinalEntry(CouiClockPresentationModel next, String source) {
        if (next == null || !next.dozing()) {
            return;
        }
        diagnosticSource = source == null ? "prearm-non-lockscreen-aod-final" : source;
        cancelAodEntryTransaction();
        cancelPendingLiveAodRetarget(true);
        cancelLiveAodCrossfade();
        cancelScheduledTargetApply();
        cancelRunningPropertyAnimations();
        CouiClockPresentationModel.AodContent entryContent = normalizeContent(next.content());
        presentation = new CouiClockPresentationModel(next.requestedScene(), true,
                next.partialAod(), entryContent);
        refreshContextualFromExistingAdapters(diagnosticSource + "#prearm-final", false);
        applyDataForContent(entryContent);
        updateBurnInForPresentation();
        applyClockColors();
        applyTargets(false, 0L);
    }

    /**
     * Synchronously restore a hidden persistent host to its lockscreen presentation before the
     * native ClockViewRoot reveals it after a full-screen alarm/call or bouncer. This changes no
     * native visibility state; it only guarantees that the child's first drawable frame already
     * has lockscreen geometry and variable-font weight.
     */
    void preloadLockscreenReturn(CouiClockPresentationModel next, String source) {
        if (next == null || next.dozing()) {
            return;
        }
        diagnosticSource = source == null ? "preload-lockscreen-return" : source;
        aodExitAnimationDeadlineUptimeMillis = 0L;
        cancelAodEntryTransaction();
        cancelPendingLiveAodRetarget(true);
        cancelLiveAodCrossfade();
        cancelScheduledTargetApply();
        cancelRunningPropertyAnimations();
        for (TextView digit : largeSet.digits) {
            if (digit instanceof CouiClockMorphingGlyphView) {
                ((CouiClockMorphingGlyphView) digit).resetMorphStyleTarget();
            }
        }
        if (largeSet.colon instanceof CouiClockMorphingGlyphView) {
            ((CouiClockMorphingGlyphView) largeSet.colon).resetMorphStyleTarget();
        }
        CouiClockPresentationModel.AodContent content = normalizeContent(next.content());
        presentation = new CouiClockPresentationModel(next.requestedScene(), false, false, content);
        refreshContextualFromExistingAdapters(diagnosticSource + "#preload", false);
        applyDataForContent(content);
        updateBurnInForPresentation();
        applyClockColors();
        applyTargets(false, 0L);
    }

    /** Begins an AOD entry with one deferred finalization frame, as in the reference host. */
    void beginAodEntry(CouiClockPresentationModel next, boolean animate, String source) {
        if (next == null || !next.dozing()) {
            return;
        }
        diagnosticSource = source == null ? "begin-aod" : source;
        cancelAodEntryTransaction();
        cancelSmallAodContextualTransition();
        cancelPendingLiveAodRetarget(true);
        cancelLiveAodCrossfade();
        cancelRunningPropertyAnimations();
        pendingEntryToken = transitionGeneration.begin();
        aodEntryInProgress = true;
        deferredAodContent = null;
        deferredAodData = null;
        CouiClockPresentationModel.AodContent entryContent = normalizeContent(next.content());
        presentation = new CouiClockPresentationModel(next.requestedScene(), false, false,
                entryContent);
        refreshContextualFromExistingAdapters(diagnosticSource + "#entry-first-frame", false);
        aodData = dataForContent(entryContent);
        updateBurnInForPresentation();
        applyClockColors();
        applyTargets(false, 0L);
        final long token = pendingEntryToken;
        final boolean finalAnimate = SystemAnimationScalePolicy.shouldAnimate(animate);
        beginAodFrameRunnable = () -> {
            if (!aodEntryInProgress || !transitionGeneration.isCurrent(token)) {
                return;
            }
            beginAodFrameRunnable = null;
            presentation = new CouiClockPresentationModel(next.requestedScene(), true,
                    next.partialAod(), entryContent);
            refreshContextualFromExistingAdapters(diagnosticSource + "#entry-aod-frame", false);
            aodData = dataForContent(entryContent);
            updateBurnInForPresentation();
            applyClockColors();
            applyTargets(finalAnimate, finalAnimate ? TARGET_TRANSITION_MS : 0L);
            finishAodEntryRunnable = () -> finishAodEntry(token);
            postDelayed(finishAodEntryRunnable,
                    finalAnimate ? SystemAnimationScalePolicy.scaledNonAnimatorDelayMillis(
                            CouiClockAodTransitionPolicy.ENTRY_ANIMATION_DURATION_MS) : 0L);
        };
        postOnAnimation(beginAodFrameRunnable);
    }

    /** Package seam retained for controllers that already have the pieces of the state. */
    void beginAodEntry(CouiClockPresentationModel.Scene scene, boolean partialAod,
            CouiClockPresentationModel.AodContent content, boolean animate, String source) {
        beginAodEntry(new CouiClockPresentationModel(scene, true, partialAod, content), animate,
                source);
    }

    void setAodContent(CouiClockPresentationModel.AodContent content, boolean animate) {
        diagnosticSource = "set-aod-content";
        CouiClockPresentationModel.AodContent normalized = normalizeContent(content);
        if (aodEntryInProgress) {
            deferAodContent(normalized);
            return;
        }
        if (liveCrossfadeInProgress) {
            deferredLiveAodContent = normalized;
            return;
        }
        if (!presentation.dozing()) {
            aodData = dataForContent(normalized);
            return;
        }
        // COUI 2.5's setAodContent returns immediately for equal semantic content. The visual
        // payload (icons/media text) is already refreshed through the data-only adapter, so
        // replaying the same target here would only restart the 550 ms clock morph.
        if (CouiClockAodTransitionPolicy.sameContent(presentation.content(), normalized)) {
            aodData = dataForContent(normalized);
            return;
        }
        if (!presentation.partialAod()) {
            presentation = new CouiClockPresentationModel(presentation.requestedScene(), true,
                    false, normalized);
            aodData = dataForContent(normalized);
            applyClockColors();
            scheduleApplyTargets(animate);
            return;
        }
        setLiveAodContent(normalized, animate, "set-aod-content");
    }

    /** Updates partial-AOD content with generation-guarded 150ms out / 200ms in retargeting. */
    void setLiveAodContent(CouiClockPresentationModel.AodContent content, boolean animate,
            String source) {
        diagnosticSource = source == null ? "live-aod-content" : source;
        animate = SystemAnimationScalePolicy.shouldAnimate(animate);
        CouiClockPresentationModel.AodContent normalized = normalizeContent(content);
        if (aodEntryInProgress) {
            deferAodContent(normalized);
            return;
        }
        if (liveCrossfadeInProgress) {
            deferredLiveAodContent = normalized;
            return;
        }
        if (!presentation.dozing() || !presentation.partialAod()) {
            aodData = dataForContent(normalized);
            return;
        }
        boolean visualSceneChanges = presentation.visualScene()
                != partialSceneFor(normalized);
        if (animate && visualSceneChanges) {
            startLiveAodCrossfade(normalized);
            return;
        }
        scheduleLiveAodRetarget(normalized, animate);
    }

    private void deferAodContent(CouiClockPresentationModel.AodContent content) {
        deferredAodContent = normalizeContent(content);
        deferredAodData = dataForContent(deferredAodContent);
    }

    private void finishAodEntry(long token) {
        if (!aodEntryInProgress || !transitionGeneration.isCurrent(token)) {
            return;
        }
        aodEntryInProgress = false;
        pendingEntryToken = 0L;
        finishAodEntryRunnable = null;
        CouiClockPresentationModel.AodContent deferred = deferredAodContent;
        AodData deferredData = deferredAodData;
        deferredAodContent = null;
        deferredAodData = null;
        if (deferred == null
                || CouiClockAodTransitionPolicy.sameContent(deferred, presentation.content())) {
            revealDeferredSmallContextualAfterEntry();
            return;
        }
        boolean sceneChanges = presentation.partialAod()
                && partialSceneFor(presentation.content()) != partialSceneFor(deferred);
        if (sceneChanges) {
            deferredSmallContextualReveal = false;
            startLiveAodCrossfade(deferred);
            return;
        }
        presentation = new CouiClockPresentationModel(presentation.requestedScene(), true,
                presentation.partialAod(), deferred);
        aodData = deferredData != null ? deferredData : dataForContent(deferred);
        updateBurnInForPresentation();
        applyClockColors();
        applyTargets(false, 0L);
        revealDeferredSmallContextualAfterEntry();
    }

    private void scheduleLiveAodRetarget(final CouiClockPresentationModel.AodContent content,
            final boolean animate) {
        cancelPendingLiveAodRetarget(true);
        // Reference PixelClockHostView#setLiveAodContent cancels the current property target set
        // before staging a new pre-draw transaction. Without this, semantic refreshes can leave a
        // previous 550 ms target animator alive while the next target set is installed.
        cancelRunningPropertyAnimations();
        final long token = liveAodTransitionGeneration.begin();
        liveAodRetargetPending = true;
        presentation = new CouiClockPresentationModel(CouiClockPresentationModel.Scene.LARGE,
                true, true, content);
        aodData = dataForContent(content);
        updateBurnInForPresentation();
        applyClockColors();
        final ViewTreeObserver.OnPreDrawListener listener =
                new ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        if (getViewTreeObserver().isAlive()) {
                            getViewTreeObserver().removeOnPreDrawListener(this);
                        }
                        if (CouiClockHostView.this.pendingLivePreDrawListener == this) {
                            CouiClockHostView.this.pendingLivePreDrawListener = null;
                        }
                        liveAodRetargetPending = false;
                        if (!CouiClockAodTransitionPolicy.acceptsLivePreDraw(token,
                                liveAodTransitionGeneration.current(),
                                presentation.dozing() && presentation.partialAod())) {
                            return true;
                        }
                        applyTargets(animate, animate ? TARGET_TRANSITION_MS : 0L);
                        return true;
                    }
                };
        pendingLivePreDrawListener = listener;
        if (getViewTreeObserver().isAlive()) {
            getViewTreeObserver().addOnPreDrawListener(listener);
            requestLayout();
            invalidate();
        } else {
            liveAodRetargetPending = false;
            applyTargets(animate, animate ? TARGET_TRANSITION_MS : 0L);
        }
    }

    private void startLiveAodCrossfade(CouiClockPresentationModel.AodContent content) {
        cancelPendingLiveAodRetarget(false);
        cancelRunningPropertyAnimations();
        if (!SystemAnimationScalePolicy.animationsEnabled()) {
            cancelLiveAodCrossfade();
            presentation = new CouiClockPresentationModel(CouiClockPresentationModel.Scene.LARGE,
                    true, true, normalizeContent(content));
            aodData = dataForContent(presentation.content());
            updateBurnInForPresentation();
            applyClockColors();
            setAlpha(1f);
            applyTargets(false, 0L);
            return;
        }
        long token = liveAodTransitionGeneration.begin();
        liveCrossfadeInProgress = true;
        deferredLiveAodContent = normalizeContent(content);
        animate().cancel();
        finishLiveCrossfadeRunnable = () -> finishLiveAodFadeOut(token);
        animate().alpha(0f).setDuration(LIVE_FADE_OUT_MS)
                .setInterpolator(motionInterpolator)
                .withEndAction(finishLiveCrossfadeRunnable).start();
    }

    private void finishLiveAodFadeOut(long token) {
        if (!liveCrossfadeInProgress || !liveAodTransitionGeneration.isCurrent(token)) {
            return;
        }
        CouiClockPresentationModel.AodContent next = deferredLiveAodContent;
        deferredLiveAodContent = null;
        if (next == null) {
            next = CouiClockPresentationModel.AodContent.none();
        }
        presentation = new CouiClockPresentationModel(CouiClockPresentationModel.Scene.LARGE,
                true, true, next);
        aodData = dataForContent(next);
        updateBurnInForPresentation();
        applyClockColors();
        requestLayout();
        applyTargets(false, 0L);
        setAlpha(0f);
        finishLiveCrossfadeRunnable = () -> finishLiveAodFadeIn(token);
        animate().alpha(1f).setDuration(LIVE_FADE_IN_MS)
                .setInterpolator(motionInterpolator)
                .withEndAction(finishLiveCrossfadeRunnable).start();
    }

    private void finishLiveAodFadeIn(long token) {
        if (!liveCrossfadeInProgress || !liveAodTransitionGeneration.isCurrent(token)) {
            return;
        }
        liveCrossfadeInProgress = false;
        finishLiveCrossfadeRunnable = null;
        CouiClockPresentationModel.AodContent deferred = deferredLiveAodContent;
        deferredLiveAodContent = null;
        if (deferred != null
                && !CouiClockAodTransitionPolicy.sameContent(deferred, presentation.content())) {
            scheduleLiveAodRetarget(deferred, false);
        }
    }

    void onTimeTick() {
        onTimeTick("host");
    }

    /** Refresh data only: never replay present(), reset a morph, or control panel power. */
    boolean onTimeTick(String source) {
        if (refreshingClockTime) {
            return false;
        }
        refreshingClockTime = true;
        try {
            long nowMillis = System.currentTimeMillis();
            java.util.TimeZone zone = java.util.TimeZone.getDefault();
            java.util.Locale locale = SystemPresentationLocalePolicy.resolveLocale(getContext());
            boolean is24Hour = SystemPresentationLocalePolicy.is24Hour(getContext());
            CouiClockTimeTickPolicy.ClockState current =
                    new CouiClockTimeTickPolicy.ClockState(nowMillis, zone, locale, is24Hour);
            if (!CouiClockTimeTickPolicy.shouldRefresh(lastClockState, current)) {
                return false;
            }
            CouiClockTimeTickPolicy.ClockState previous = lastClockState;
            // Calendar caches its timezone at construction; TIMEZONE_CHANGED must replace it.
            calendar.setTimeZone(zone);
            calendar.setTimeInMillis(nowMillis);
            int hour = calendar.get(is24Hour ? Calendar.HOUR_OF_DAY : Calendar.HOUR);
            if (!is24Hour && hour == 0) {
                hour = 12;
            }
            int minuteOfHour = calendar.get(Calendar.MINUTE);
            timeText = SystemPresentationLocalePolicy.formatFourDigitTime(
                    locale, hour, minuteOfHour);
            for (GlyphSet glyphSet : glyphSets) {
                for (int i = 0; i < glyphSet.digits.length; i++) {
                    glyphSet.digits[i].setText(String.valueOf(timeText.charAt(i)));
                }
            }
            // Commit only after all clock digits were updated, so a failed update can retry.
            lastClockState = current;
            invalidate();
            try {
                refreshInformationFromExistingAdapters("time-tick:" + source);
                if (presentation.dozing() && !manualBurnIn) {
                    updateBurnInForPresentation();
                }
                updateAccessibilitySemantics();
                scheduleApplyTargets(false);
            } catch (Throwable t) {
                // Optional weather/calendar data must not prevent the primary clock update.
                PixelAodLog.e("COUI clock ancillary refresh failed source=" + source, t);
            }
            if (previous != null && current.minute - previous.minute > 1L
                    && presentation.dozing() && isShown()) {
                // A recovery marker, not proof of a frozen display: pocket sleep can also skip
                // minutes. Keep only this rare diagnostic when verbose logging is disabled.
                PixelAodLog.i("COUI clock gap recovered source=" + source
                        + " missedMinutes=" + (current.minute - previous.minute - 1L));
            }
            PixelAodLog.log("coui-clock-time", () ->
                    "COUI clock time refreshed source=" + source
                            + " minute=" + current.minute
                            + " minuteDelta=" + (previous == null ? 0L
                                    : current.minute - previous.minute)
                            + " dozing=" + presentation.dozing()
                            + " shown=" + isShown());
            return true;
        } catch (Throwable t) {
            PixelAodLog.e("COUI clock time refresh failed source=" + source, t);
            return false;
        } finally {
            refreshingClockTime = false;
        }
    }

    void setInformation(CharSequence date, CharSequence week, CharSequence weather,
            Drawable weatherIcon) {
        dateView.setText(date == null ? "" : date);
        weekView.setText(week == null ? "" : week);
        weatherView.setText(weather == null ? "" : weather);
        // COUI owns a dedicated 22 dp weather icon slot. Do not reserve that slot when there is
        // no icon, and do not also attach the icon as a TextView compound drawable; either would
        // shift the painted current-weather row relative to the date column.
        Drawable resolvedWeatherIcon = weatherIcon;
        if (weatherIcon != null && weatherIcon.getConstantState() != null) {
            resolvedWeatherIcon = weatherIcon.getConstantState()
                    .newDrawable(getResources()).mutate();
        }
        weatherIconView.setImageDrawable(resolvedWeatherIcon);
        weatherIconView.setVisibility(resolvedWeatherIcon == null ? GONE : VISIBLE);
        weatherView.setCompoundDrawablesRelative(null, null, null, null);
        weatherView.setCompoundDrawablePadding(0);
        dateView.setVisibility(TextUtils.isEmpty(dateView.getText()) ? GONE : VISIBLE);
        weekView.setVisibility(TextUtils.isEmpty(weekView.getText()) ? GONE : VISIBLE);
        weatherView.setVisibility(TextUtils.isEmpty(weatherView.getText()) ? GONE : VISIBLE);
        dateGroup.requestLayout();
        weatherGroup.requestLayout();
        updateAccessibilitySemantics();
        scheduleApplyTargets(false);
    }

    /** Refreshes only the existing semantic data; this host remains the sole visual owner. */
    void refreshInformationFromExistingAdapters(String source) {
        PixelAodClockView.WeatherSnapshot weather =
                PixelAodContentState.currentFreshWeather(getContext());
        boolean compact = presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL;
        PixelAodRenderModel renderModel = presentation.dozing()
                ? PixelAodRenderModel.forAod(getContext(), compact, weather, "", false)
                : PixelAodRenderModel.forLockscreen(getContext(), compact, weather);
        CouiClockInformationPolicy.Data data = CouiClockInformationPolicy.from(renderModel);
        Drawable weatherIcon = PixelAodContentState.resolveWeatherIconDrawable(
                getContext(), weather, Color.WHITE);
        setInformation(data.dateText, "", data.weatherText, weatherIcon);
        refreshContextualFromExistingAdapters(
                (source == null ? "information-refresh" : source) + "#contextual",
                isShown() && getVisibility() == VISIBLE && getAlpha() > 0.01f);
        PixelAodLog.log("COUI host information data rendererMode=COUI_PORT"
                + " datePresent=" + !data.dateText.isEmpty()
                + " weatherPresent=" + !data.weatherText.isEmpty()
                + " source=" + (source == null ? "information-refresh" : source));
    }

    private void refreshContextualFromExistingAdapters(String source, boolean animate) {
        boolean surfaceVisible = getVisibility() == VISIBLE && isShown() && getAlpha() > 0.01f;
        ContextualAtAGlanceCard card = ContextualAtAGlanceCard.none();
        if (CouiClockContextualLayoutPolicy.contextualSurfaceEnabled(presentation.dozing())) {
            ContextualAtAGlanceSelector.Selection selection =
                    PixelAodContentState.selectContextualCard(
                            getContext(), surfaceVisible, true,
                            source == null ? "coui-contextual" : source);
            card = selection != null ? selection.card : ContextualAtAGlanceCard.none();
            PixelAodContentState.maybeRequestForecastSnapshot(
                    getContext(), presentation.dozing(), card,
                    source == null ? "coui-contextual" : source);
        }
        int textSizeDp = contextualTextSizeDp(card);
        int infoWeight = contextualInfoWeight(card);
        applyContextualIconGeometry(ContextualAtAGlancePresentation.displayed(contextualGroup));
        int contextualAccent = CouiClockVisualStylePolicy.contextualAccentColor(
                presentation.visualScene(), presentation.dozing(), monetColor, aodMonetColor);
        boolean deferSmallEntryReveal =
                CouiClockContextualLayoutPolicy.deferSmallAodContextualReveal(
                        aodEntryInProgress || smallAodContextualTransitionInProgress,
                        presentation.dozing(),
                        presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL,
                        card.isVisible());
        boolean changed = ContextualAtAGlancePresentation.apply(
                getContext(), contextualGroup, contextualIconView, contextualView, card,
                contextualAccent, contextualAccent, textSizeDp, infoWeight,
                animate && surfaceVisible && !deferSmallEntryReveal,
                this::onContextualDisplayedContentChanged,
                source == null ? "coui-contextual" : source);
        ContextualAtAGlancePresentation.restyleDisplayed(
                contextualGroup, contextualIconView, contextualView,
                contextualAccent, contextualAccent);
        ContextualAtAGlanceCard displayedCard =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        if (displayedCard.isVisible()) {
            float contentAlpha = CouiClockVisualStylePolicy.contextualContentAlpha(true);
            contextualView.setAlpha(contentAlpha);
            contextualIconView.setAlpha(contentAlpha);
        }
        updateStableLargeForecastCard(displayedCard);
        if (deferSmallEntryReveal && displayedCard.isVisible()) {
            // Reserve the row and let lower content use its final geometry, but do not expose
            // contextual pixels while the Small clock is still moving to its AOD endpoint.
            contextualGroup.animate().cancel();
            contextualGroup.setVisibility(VISIBLE);
            contextualGroup.setAlpha(0f);
            deferredSmallContextualReveal = true;
        } else if (!aodEntryInProgress && !smallAodContextualTransitionInProgress) {
            deferredSmallContextualReveal = false;
        }
        if (changed) {
            contextualGroup.requestLayout();
            // Lower AOD rows use the COUI snap-geometry contract, so re-evaluate them in the
            // same frame as the card change rather than exposing the previous notification Y.
            scheduleApplyTargets(false);
        }
        updateAccessibilitySemantics();
    }

    private void beginSmallAodContextualTransition() {
        cancelSmallAodContextualTransition();
        smallAodContextualTransitionInProgress = true;
        contextualGroup.animate().cancel();
        contextualGroup.setAlpha(0f);
    }

    private void scheduleSmallAodContextualTransitionFinish() {
        if (!smallAodContextualTransitionInProgress) {
            return;
        }
        if (finishSmallAodContextualTransitionRunnable != null) {
            removeCallbacks(finishSmallAodContextualTransitionRunnable);
        }
        finishSmallAodContextualTransitionRunnable = () -> {
            finishSmallAodContextualTransitionRunnable = null;
            if (!smallAodContextualTransitionInProgress) {
                return;
            }
            smallAodContextualTransitionInProgress = false;
            revealDeferredSmallContextualAfterEntry();
        };
        postDelayed(finishSmallAodContextualTransitionRunnable,
                SystemAnimationScalePolicy.scaledNonAnimatorDelayMillis(TARGET_TRANSITION_MS));
    }

    private void cancelSmallAodContextualTransition() {
        if (finishSmallAodContextualTransitionRunnable != null) {
            removeCallbacks(finishSmallAodContextualTransitionRunnable);
            finishSmallAodContextualTransitionRunnable = null;
        }
        smallAodContextualTransitionInProgress = false;
    }

    /** Reveals Small AOD contextual pixels only after the clock entry transaction is final. */
    private void revealDeferredSmallContextualAfterEntry() {
        if (!deferredSmallContextualReveal) {
            return;
        }
        deferredSmallContextualReveal = false;
        ContextualAtAGlanceCard displayedCard =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        if (!presentation.dozing()
                || presentation.visualScene() != CouiClockPresentationModel.Scene.SMALL
                || !displayedCard.isVisible()) {
            return;
        }
        // Re-prime from the now-final AOD scene before any pixels are allowed to appear.
        primeContextualGeometryTarget(displayedCard);
        contextualGroup.animate().cancel();
        contextualGroup.setVisibility(VISIBLE);
        contextualGroup.setAlpha(0f);
        if (!SystemAnimationScalePolicy.animationsEnabled()) {
            contextualGroup.setAlpha(1f);
            return;
        }
        contextualGroup.animate().alpha(1f)
                .setDuration(ContextualAtAGlanceCard.ENTER_LEAVE_FADE_MILLIS)
                .start();
    }

    /** Re-evaluates geometry only when the row's rendered pixels actually switch cards. */
    private void onContextualDisplayedContentChanged() {
        ContextualAtAGlanceCard displayedCard =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        applyContextualIconGeometry(displayedCard);
        updateStableLargeForecastCard(displayedCard);
        primeContextualGeometryTarget(displayedCard);
        contextualGroup.requestLayout();
        scheduleApplyTargets(false);
    }

    /**
     * Commits contextual geometry after freshly prepared pixels exist but before the row becomes
     * visible. Large needs its forecast-centering X; Small needs both its AOD leading edge and
     * final stack Y so a NONE -> forecast update cannot expose the previous lockscreen anchor for
     * one frame. The normal posted target pass still owns complete geometry for the full host.
     */
    private void primeContextualGeometryTarget(ContextualAtAGlanceCard displayedCard) {
        if (displayedCard == null || !displayedCard.isVisible()
                || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        if (presentation.visualScene() == CouiClockPresentationModel.Scene.LARGE) {
            boolean displayedForecast =
                    displayedCard.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST;
            float defaultContextualX = PresentationLayoutDirectionPolicy.startAlignedX(
                    getWidth(), contextualGroup.getMeasuredWidth(),
                    dp(PixelAodVisualStyle.EDGE_DP), isRtl());
            float contextualX =
                    CouiClockContextualLayoutPolicy.largeContextualStartForDisplayedCard(
                            getWidth(), contextualVisibleContentWidthPx(), defaultContextualX,
                            displayedForecast);
            contextualGroup.setTranslationX(
                    contextualX + (presentation.dozing() ? burnInX : 0f));
            return;
        }
        if (presentation.visualScene() != CouiClockPresentationModel.Scene.SMALL) {
            return;
        }
        float top = getHeight() * CouiClockGeometryPolicy.INFO_Y_RATIO
                + dp(CouiClockGeometryPolicy.INFO_Y_OFFSET_DP);
        if (presentation.dozing()) {
            top += compactAodVerticalOffsetPx();
        }
        boolean reserveWeatherSlot =
                CouiClockContextualLayoutPolicy.reserveSmallAodWeatherSlot(
                        presentation.dozing(), true);
        int dateHeight = stableCompactDateRowHeightPx();
        int weatherHeight = stableCompactWeatherRowHeightPx(reserveWeatherSlot);
        boolean weatherVisible = reserveWeatherSlot
                || weatherView.getVisibility() == VISIBLE
                || weatherIconView.getVisibility() == VISIBLE;
        float weatherY = top + dateHeight
                + dp(CouiClockGeometryPolicy.DATE_WEATHER_GAP_DP);
        float contextualY = CouiClockContextualLayoutPolicy.contextualTop(
                top, dateHeight, weatherVisible, weatherY, weatherHeight,
                dp(PixelAodVisualStyle.COUI_COMPACT_INFO_TO_EVENT_GAP_DP));
        if (lastCompactClockVisualBottomPx > 0f) {
            contextualY = Math.max(contextualY,
                    lastCompactClockVisualBottomPx
                            + dp(PixelAodVisualStyle.COUI_COMPACT_CLOCK_TO_EVENT_GAP_DP));
        }
        float contextualX = PresentationLayoutDirectionPolicy.startAlignedX(
                getWidth(), contextualGroup.getMeasuredWidth(),
                CouiCompactLayout.couiHostContentLeft(
                        getResources().getDisplayMetrics().density), isRtl());
        float xOffset = presentation.dozing() ? burnInX : 0f;
        float yOffset = presentation.dozing() ? burnInY : 0f;
        contextualTargetTopPx = contextualY + yOffset;
        contextualGroup.setTranslationX(contextualX + xOffset);
        contextualGroup.setTranslationY(contextualTargetTopPx);
    }

    /** Stable compact info geometry that is valid before the next measure/layout pass. */
    private int stableCompactDateRowHeightPx() {
        int height = 0;
        if (dateView.getVisibility() == VISIBLE) {
            height = Math.max(height, dateView.getLineHeight());
        }
        if (weekView.getVisibility() == VISIBLE) {
            height = Math.max(height, weekView.getLineHeight());
        }
        return Math.max(0, height);
    }

    private int stableCompactWeatherRowHeightPx(boolean reserveWeatherSlot) {
        int height = weatherView.getVisibility() == VISIBLE || reserveWeatherSlot
                ? Math.max(0, weatherView.getLineHeight()) : 0;
        if (weatherIconView.getVisibility() == VISIBLE) {
            ViewGroup.LayoutParams params = weatherIconView.getLayoutParams();
            if (params != null) {
                height = Math.max(height, Math.max(0, params.height));
            }
        }
        if (reserveWeatherSlot) {
            height = Math.max(height, dp(CouiClockGeometryPolicy.WEATHER_ICON_SLOT_DP));
        }
        return height;
    }

    private void applyContextualIconGeometry(ContextualAtAGlanceCard displayedCard) {
        ContextualAtAGlanceCard safe = displayedCard != null
                ? displayedCard : ContextualAtAGlanceCard.none();
        boolean applicationIcon = safe.kind == ContextualAtAGlanceCard.Kind.CALENDAR_EVENT
                && ContextualAtAGlanceCalendarIcon.usesApplicationIcon(getContext());
        ContextualAtAGlanceCalendarIcon.applyGeometry(contextualIconView, getContext(),
                contextualTextSizeDp(safe), applicationIcon);
    }

    private int contextualTextSizeDp(ContextualAtAGlanceCard card) {
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST) {
            return PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP;
        }
        return presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL
                ? PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP
                : PixelAodVisualStyle.LARGE_INFO_TEXT_DP;
    }

    private int contextualInfoWeight(ContextualAtAGlanceCard card) {
        int base = presentation.dozing()
                ? PixelAodVisualStyle.Aod.INFO_WEIGHT
                : PixelAodVisualStyle.Lockscreen.INFO_WEIGHT;
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST) {
            return Math.min(500,
                    base + PixelAodVisualStyle.Aod.WEATHER_FORECAST_WEIGHT_COMPENSATION);
        }
        return base;
    }

    void setNotificationIcons(List<? extends Drawable> icons) {
        int totalCount = icons == null ? 0 : icons.size();
        CouiClockNotificationOverflowPolicy.Plan plan =
                CouiClockNotificationOverflowPolicy.forCount(totalCount);
        int count = plan.visibleCount();
        while (notificationIconCount() < count) {
            ImageView iconView = new ImageView(getContext());
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    dp(CouiClockGeometryPolicy.NOTIFICATION_ICON_SIZE_DP),
                    dp(CouiClockGeometryPolicy.NOTIFICATION_ICON_SIZE_DP));
            int overflowIndex = notificationIconRow.indexOfChild(notificationOverflowView);
            notificationIconRow.addView(iconView, overflowIndex < 0
                    ? notificationIconRow.getChildCount() : overflowIndex, params);
        }
        int iconIndex = 0;
        for (int childIndex = 0; childIndex < notificationIconRow.getChildCount(); childIndex++) {
            View child = notificationIconRow.getChildAt(childIndex);
            if (child == notificationOverflowView) {
                continue;
            }
            ImageView iconView = (ImageView) child;
            Drawable icon = icons != null && iconIndex < count ? icons.get(iconIndex) : null;
            iconView.setImageDrawable(icon);
            iconView.setVisibility(icon == null ? GONE : VISIBLE);
            iconIndex++;
        }
        notificationOverflowView.setText(plan.overflowText());
        notificationOverflowView.setVisibility(plan.hasOverflow() ? VISIBLE : GONE);
        applyNotificationIconMetrics();
        notificationIconRow.requestLayout();
        updateAccessibilitySemantics();
        scheduleApplyTargets(false);
    }

    private int notificationIconCount() {
        int count = 0;
        for (int i = 0; i < notificationIconRow.getChildCount(); i++) {
            if (notificationIconRow.getChildAt(i) != notificationOverflowView) {
                count++;
            }
        }
        return count;
    }

    void setMediaData(CharSequence title, CharSequence artist, Drawable appIcon) {
        mediaTitleView.setText(title == null ? "" : title);
        mediaArtistView.setText(artist == null ? "" : artist);
        mediaAppIconView.setImageDrawable(normalizeMediaAppIcon(appIcon));
        mediaAppIconView.setVisibility(appIcon == null ? GONE : VISIBLE);
        mediaGroup.requestLayout();
        updateAccessibilitySemantics();
        scheduleApplyTargets(false);
    }

    /** Mirrors COUI 2.5 media-icon extraction: monochrome/foreground first, then alpha trim. */
    private Drawable normalizeMediaAppIcon(Drawable appIcon) {
        if (appIcon == null) {
            return null;
        }
        Drawable drawable = cloneDrawable(appIcon);
        if (drawable instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) drawable;
            Drawable selected = null;
            if (Build.VERSION.SDK_INT >= 33) {
                try {
                    selected = adaptive.getMonochrome();
                } catch (Throwable ignored) {
                }
            }
            if (selected == null) {
                selected = adaptive.getForeground();
            }
            drawable = cloneDrawable(selected != null ? selected : drawable);
        }
        return trimMediaIcon(drawable != null ? drawable.mutate() : appIcon.mutate());
    }

    private Drawable cloneDrawable(Drawable drawable) {
        if (drawable == null) {
            return null;
        }
        Drawable.ConstantState state = drawable.getConstantState();
        Drawable clone = state != null ? state.newDrawable(getResources()) : drawable;
        return clone != null ? clone.mutate() : null;
    }

    private Drawable trimMediaIcon(Drawable drawable) {
        if (drawable == null) {
            return null;
        }
        int width = drawable.getIntrinsicWidth() > 0
                ? Math.max(1, Math.min(drawable.getIntrinsicWidth(), 96)) : 96;
        int height = drawable.getIntrinsicHeight() > 0
                ? Math.max(1, Math.min(drawable.getIntrinsicHeight(), 96)) : 96;
        Bitmap source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(source);
        Rect oldBounds = new Rect(drawable.getBounds());
        drawable.setBounds(0, 0, width, height);
        drawable.draw(canvas);
        drawable.setBounds(oldBounds);

        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        int minX = width;
        int minY = height;
        int maxX = -1;
        int maxY = -1;
        for (int index = 0; index < pixels.length; index++) {
            if (Color.alpha(pixels[index]) <= 8) {
                continue;
            }
            int x = index % width;
            int y = index / width;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
        if (maxX < minX || maxY < minY) {
            return drawable;
        }

        Bitmap output = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        float contentWidth = maxX - minX + 1f;
        float contentHeight = maxY - minY + 1f;
        float scale = Math.min(96f / contentWidth, 96f / contentHeight) * 0.98f;
        float targetWidth = contentWidth * scale;
        float targetHeight = contentHeight * scale;
        Rect sourceRect = new Rect(minX, minY, maxX + 1, maxY + 1);
        RectF targetRect = new RectF((96f - targetWidth) / 2f, (96f - targetHeight) / 2f,
                (96f + targetWidth) / 2f, (96f + targetHeight) / 2f);
        new Canvas(output).drawBitmap(source, sourceRect, targetRect,
                new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        return new BitmapDrawable(getResources(), output);
    }

    void setBurnInTranslation(float x, float y, long durationMillis) {
        if (OosAodHandoffProfile.usesSystemManagedBurnIn(Build.DISPLAY)) {
            manualBurnIn = false;
            if (burnInX == 0f && burnInY == 0f) {
                return;
            }
            burnInX = 0f;
            burnInY = 0f;
            applyTargets(false, 0L);
            return;
        }
        manualBurnIn = true;
        if (burnInX == x && burnInY == y) {
            return;
        }
        burnInX = x;
        burnInY = y;
        applyTargets(durationMillis > 0L, Math.max(0L, Math.min(durationMillis, 2000L)));
    }

    void setBurnInTranslation(int x, int y, int durationMillis) {
        setBurnInTranslation((float) x, (float) y, durationMillis);
    }

    void setBatteryState(int level, CouiBatteryStatusPolicy.State state) {
        lastBatteryLevel = Math.max(0, Math.min(level, 100));
        lastBatteryState = state;
        batteryView.setText(lastBatteryLevel + "%" + CouiBatteryStatusPolicy.suffix(state));
        batteryView.requestLayout();
        updateAccessibilitySemantics();
        scheduleApplyTargets(false);
    }

    void setBatteryEnabled(boolean enabled) {
        if (batteryEnabled == enabled) {
            return;
        }
        batteryEnabled = enabled;
        updateAccessibilitySemantics();
        scheduleApplyTargets(false);
    }

    /**
     * Controls whether this host is the visible primary owner for its ClockPlugin root.
     *
     * <p>The bridge uses this seam for transient vendor states without constructing or
     * revealing a legacy module clock.</p>
     */
    void setPrimaryVisible(boolean visible, String source) {
        // Render/prearm refreshes must not undo a NEAR edge's presentation suppression.
        visible = visible && (PixelAodRuntimeState.isDeviceInteractive(getContext())
                || !PixelAodClockView.isPocketGuardActive());
        if (visible) {
            // A persistent host can return without attach or a minute broadcast (pocket/doze).
            onTimeTick(source + "#before-visible");
            if (getVisibility() != VISIBLE && appliedGlyphTargets.isEmpty()) {
                applyTargets(false, 0L);
            }
            if (!contextualSurfaceActive) {
                PixelAodContentState.beginContextualSurfaceEntry(
                        (source == null ? "primary-visible" : source) + "#COUI-visible");
                contextualSurfaceActive = true;
            }
            setVisibility(VISIBLE);
            refreshContextualFromExistingAdapters(
                    (source == null ? "primary-visible" : source) + "#contextual", true);
        } else {
            contextualSurfaceActive = false;
            cancelTransitions();
            setVisibility(INVISIBLE);
        }
        updateAccessibilitySemantics();
    }

    void cancelTransitions() {
        aodExitAnimationDeadlineUptimeMillis = 0L;
        cancelAodEntryTransaction();
        cancelSmallAodContextualTransition();
        cancelPendingLiveAodRetarget(true);
        cancelLiveAodCrossfade();
        transitionGeneration.invalidate();
        liveAodTransitionGeneration.invalidate();
        cancelRunningPropertyAnimations();
        cancelScheduledTargetApply();
    }

    void detachLifecycle() {
        contextualSurfaceActive = false;
        cancelTransitions();
        unregisterBatteryReceiver();
        unregisterTimeReceiver();
    }

    CouiClockPresentationModel presentation() {
        return presentation;
    }

    boolean isTransitionActive() {
        return aodEntryInProgress || smallAodContextualTransitionInProgress
                || liveCrossfadeInProgress;
    }

    boolean hasPendingAodToLockscreenAnimation() {
        return !presentation.dozing()
                && aodExitAnimationDeadlineUptimeMillis > SystemClock.uptimeMillis();
    }

    private boolean batteryEnabled = true;

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        registerBatteryReceiver();
        registerTimeReceiver();
        lastClockState = null;
        onTimeTick("attach");
        updateBattery(null);
        requestLayout();
        scheduleApplyTargets(false);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        // Ancestor/window reappearance need not change this child's own visibility or attach it.
        // Framework callbacks can also occur before this subclass has finished construction.
        if (isVisible && calendar != null && glyphSets != null && dateView != null
                && batteryView != null && notificationIconRow != null) {
            onTimeTick("visibility-resume");
        }
    }

    @Override
    public void onRtlPropertiesChanged(int layoutDirection) {
        super.onRtlPropertiesChanged(layoutDirection);
        // View may receive direction callbacks while its superclass is still constructing.
        // Only invalidate presentation caches after this host's own fields are initialized.
        if (appliedGlyphTargets != null && appliedInformationTargets != null
                && notificationIconRow != null) {
            appliedGlyphTargets.clear();
            appliedInformationTargets.clear();
            updateAccessibilitySemantics();
            scheduleApplyTargets(false);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(notificationClearanceTick);
        animate().cancel();
        appliedLockscreenClockLiftPx = 0f;
        setTranslationY(0f);
        detachLifecycle();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // COUI 2.7 derives visual dp from the measured design width instead of the current
        // density override. Force one new measure pass so DPI/display changes recompute every
        // dependent metric as a single geometry transaction.
        clockBaseWidth = 0;
        requestLayout();
        scheduleApplyTargets(false);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        if (width > 0 && width != clockBaseWidth) {
            clockBaseWidth = width;
            applyDesignMetrics(width);
            stableLargeForecastContentWidthPx = Float.NaN;
            setClockBaseSize(width * CouiClockGeometryPolicy.LS_LARGE.baseWidthRatio);
            int mediaWidth = Math.max(0, width - dp(64));
            mediaGroup.getLayoutParams().width = mediaWidth;
            mediaTitleView.setMaxWidth(mediaWidth);
            mediaArtistView.setMaxWidth(Math.max(0, mediaWidth - dp(24)));
            contextualGroup.getLayoutParams().width = mediaWidth;
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private void applyDesignMetrics(int width) {
        designWidthPx = width;
        setInformationTextSize(dateView, 17f);
        setInformationTextSize(weekView, 17f);
        setInformationTextSize(weatherView, 17f);
        setInformationTextSize(contextualView,
                PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP);
        setInformationTextSize(notificationOverflowView, 16f);
        setInformationTextSize(batteryView, 14f);
        setInformationTextSize(mediaTitleView, 18f);
        setInformationTextSize(mediaArtistView, 15f);

        int weatherIconInset = dp(CouiClockGeometryPolicy.WEATHER_ICON_CONTENT_INSET_DP);
        weatherIconView.setPadding(weatherIconInset, weatherIconInset, weatherIconInset,
                weatherIconInset);
        ViewGroup.LayoutParams weatherParams = weatherIconView.getLayoutParams();
        if (weatherParams instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) weatherParams;
            params.width = dp(CouiClockGeometryPolicy.WEATHER_ICON_SLOT_DP);
            params.height = dp(CouiClockGeometryPolicy.WEATHER_ICON_SLOT_DP);
            params.setMarginEnd(dp(CouiClockGeometryPolicy.WEATHER_ICON_GAP_DP));
        }

        ViewGroup.LayoutParams contextualIconParams = contextualIconView.getLayoutParams();
        if (contextualIconParams instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) contextualIconParams;
            params.width = dp(PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP);
            params.height = dp(PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP);
            params.setMarginEnd(dp(PixelAodVisualStyle.CALENDAR_ICON_SPACING_DP));
        }

        ViewGroup.LayoutParams subtitleParams = mediaSubtitleRow.getLayoutParams();
        if (subtitleParams instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) subtitleParams).topMargin = dp(4);
        }
        ViewGroup.LayoutParams mediaIconParams = mediaAppIconView.getLayoutParams();
        if (mediaIconParams instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) mediaIconParams;
            params.width = dp(18);
            params.height = dp(18);
            params.setMarginEnd(dp(6));
        }

        applyNotificationIconMetrics();
    }

    private void applyNotificationIconMetrics() {
        int visibleIconIndex = 0;
        for (int i = 0; i < notificationIconRow.getChildCount(); i++) {
            View child = notificationIconRow.getChildAt(i);
            ViewGroup.LayoutParams childParams = child.getLayoutParams();
            if (!(childParams instanceof LinearLayout.LayoutParams)) {
                continue;
            }
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) childParams;
            if (child == notificationOverflowView) {
                params.setMarginStart(dp(16));
            } else {
                params.width = dp(CouiClockGeometryPolicy.NOTIFICATION_ICON_SIZE_DP);
                params.height = dp(CouiClockGeometryPolicy.NOTIFICATION_ICON_SIZE_DP);
                params.setMarginStart(visibleIconIndex++ > 0
                        ? dp(CouiClockGeometryPolicy.NOTIFICATION_ICON_GAP_DP) : 0);
            }
            // Commit relative margins so old resolved OPlus margins match newly added icons.
            child.setLayoutParams(params);
        }
    }

    private void setInformationTextSize(TextView view, float designDp) {
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dpFloat(designDp));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed && getWidth() > 0 && getHeight() > 0 && !isTransitionActive()) {
            scheduleApplyTargets(false);
        }
    }

    private void setClockBaseSize(float sizePx) {
        for (GlyphSet glyphSet : glyphSets) {
            for (TextView digit : glyphSet.digits) {
                digit.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx);
            }
            glyphSet.colon.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx);
            int colonWidth = Math.max(dp(12), Math.round(
                    glyphSet.colon.getPaint().measureText(COLON) + dp(4)));
            int colonHeight = Math.max(Math.round(sizePx), Math.round(
                    glyphSet.colon.getPaint().getFontMetrics().descent
                            - glyphSet.colon.getPaint().getFontMetrics().ascent));
            FrameLayout.LayoutParams colonParams = glyphLayoutParams();
            colonParams.width = colonWidth;
            colonParams.height = colonHeight;
            glyphSet.colon.setLayoutParams(colonParams);
        }
    }

    private void registerBatteryReceiver() {
        if (batteryReceiverRegistered) {
            return;
        }
        try {
            getContext().registerReceiver(batteryReceiver,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            batteryReceiverRegistered = true;
        } catch (Throwable t) {
            PixelAodLog.log("COUI host battery receiver registration failed", t);
        }
    }

    private void unregisterBatteryReceiver() {
        if (!batteryReceiverRegistered) {
            return;
        }
        try {
            getContext().unregisterReceiver(batteryReceiver);
        } catch (Throwable t) {
            PixelAodLog.log("COUI host battery receiver unregister failed", t);
        } finally {
            batteryReceiverRegistered = false;
        }
    }

    private void registerTimeReceiver() {
        if (timeReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_LOCALE_CHANGED);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        try {
            getContext().registerReceiver(timeReceiver, filter);
            timeReceiverRegistered = true;
        } catch (Throwable t) {
            PixelAodLog.log("COUI host time receiver registration failed", t);
        }
    }

    private void unregisterTimeReceiver() {
        if (!timeReceiverRegistered) {
            return;
        }
        try {
            getContext().unregisterReceiver(timeReceiver);
        } catch (Throwable t) {
            PixelAodLog.log("COUI host time receiver unregister failed", t);
        } finally {
            timeReceiverRegistered = false;
        }
    }

    private void updateBattery(Intent intent) {
        try {
            Intent batteryIntent = intent;
            if (batteryIntent == null) {
                batteryIntent = getContext().registerReceiver(null,
                        new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            }
            BatteryManager manager = (BatteryManager) getContext()
                    .getSystemService(Context.BATTERY_SERVICE);
            int level = batteryIntent != null
                    ? batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
            int scale = batteryIntent != null
                    ? batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
            if (level < 0 && manager != null) {
                level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            }
            if (level < 0) {
                return;
            }
            if (scale > 0 && batteryIntent != null) {
                level = Math.round(level * 100f / scale);
            }
            int status = batteryIntent != null
                    ? batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS,
                    BatteryManager.BATTERY_STATUS_UNKNOWN)
                    : BatteryManager.BATTERY_STATUS_UNKNOWN;
            int plugged = batteryIntent != null
                    ? batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) : 0;
            CouiBatteryStatusPolicy.State batteryState = CouiBatteryStatusPolicy.resolve(
                    level, plugged, status);
            if (level != lastBatteryLevel || batteryState != lastBatteryState) {
                setBatteryState(level, batteryState);
            }
        } catch (Throwable t) {
            PixelAodLog.log("COUI host battery update failed", t);
        }
    }

    private void scheduleApplyTargets(boolean animate) {
        pendingTargetApplyAnimated |= SystemAnimationScalePolicy.shouldAnimate(animate);
        if (pendingTargetApply) {
            return;
        }
        pendingTargetApply = true;
        pendingTargetApplyRunnable = () -> {
            pendingTargetApply = false;
            boolean applyAnimated = pendingTargetApplyAnimated;
            pendingTargetApplyAnimated = false;
            applyTargets(applyAnimated, applyAnimated ? TARGET_TRANSITION_MS : 0L);
        };
        post(pendingTargetApplyRunnable);
    }

    private void cancelScheduledTargetApply() {
        if (pendingTargetApplyRunnable != null) {
            removeCallbacks(pendingTargetApplyRunnable);
            pendingTargetApplyRunnable = null;
        }
        pendingTargetApply = false;
        pendingTargetApplyAnimated = false;
    }

    private void cancelAodEntryTransaction() {
        if (beginAodFrameRunnable != null) {
            removeCallbacks(beginAodFrameRunnable);
            beginAodFrameRunnable = null;
        }
        if (finishAodEntryRunnable != null) {
            removeCallbacks(finishAodEntryRunnable);
            finishAodEntryRunnable = null;
        }
        if (pendingEntryToken != 0L) {
            transitionGeneration.invalidate();
        }
        pendingEntryToken = 0L;
        aodEntryInProgress = false;
        if (deferredSmallContextualReveal) {
            contextualGroup.animate().cancel();
            contextualGroup.setAlpha(0f);
            deferredSmallContextualReveal = false;
        }
        deferredAodContent = null;
        deferredAodData = null;
    }

    private void cancelPendingLiveAodRetarget(boolean invalidateGeneration) {
        if (pendingLivePreDrawListener != null && getViewTreeObserver().isAlive()) {
            getViewTreeObserver().removeOnPreDrawListener(pendingLivePreDrawListener);
        }
        pendingLivePreDrawListener = null;
        liveAodRetargetPending = false;
        if (invalidateGeneration) {
            liveAodTransitionGeneration.invalidate();
        }
    }

    private void cancelLiveAodCrossfade() {
        if (finishLiveCrossfadeRunnable != null) {
            finishLiveCrossfadeRunnable = null;
        }
        if (liveCrossfadeInProgress) {
            liveAodTransitionGeneration.invalidate();
        }
        liveCrossfadeInProgress = false;
        deferredLiveAodContent = null;
        animate().cancel();
        setAlpha(1f);
    }

    private void cancelRunningPropertyAnimations() {
        // Cancelled animations can stop between frames; their cached endpoints are not applied.
        appliedGlyphTargets.clear();
        appliedInformationTargets.clear();
        for (GlyphSet glyphSet : glyphSets) {
            for (TextView digit : glyphSet.digits) {
                digit.animate().cancel();
            }
            glyphSet.colon.animate().cancel();
        }
        if (colonAlphaAnimator != null) {
            colonAlphaAnimator.cancel();
            colonAlphaAnimator = null;
        }
        dateGroup.animate().cancel();
        weatherGroup.animate().cancel();
        notificationIconRow.animate().cancel();
        mediaGroup.animate().cancel();
        batteryView.animate().cancel();
    }

    private void applyTargets(boolean animate, long duration) {
        if (getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        if (!SystemAnimationScalePolicy.shouldAnimate(animate)) {
            animate = false;
            duration = 0L;
        }
        // Exact COUI 2.5 ordering: an explicit target transaction owns this frame and cancels any
        // queued scheduleApplyTargets runnable before calculating/applying the new targets.
        cancelScheduledTargetApply();
        GlyphSet activeSet = activeGlyphSet();
        CouiClockGeometryPolicy.SurfaceTarget surface = currentSurfaceTarget();
        GlyphSet metricSet = metricGlyphSet();
        GlyphTarget[] targets = calculateGlyphTargets(metricSet, surface);
        String variation = currentClockVariation(presentation.visualScene(), presentation.dozing());
        String systemAnimation = SystemAnimationScalePolicy.describe();
        String diagnosticSignature = presentation.visualScene() + "|"
                + presentation.dozing() + "|" + presentation.partialAod() + "|"
                + currentSurfaceName() + "|" + variation + "|"
                + (morphRuntime != null ? "MORPHING_LARGE" : "FOUR_SET_CROSSFADE") + "|"
                + animate + "|" + duration + "|" + systemAnimation + "|" + diagnosticSource;
        if (!diagnosticSignature.equals(lastTargetDiagnosticSignature)) {
            lastTargetDiagnosticSignature = diagnosticSignature;
            PixelAodLog.log("COUI host targets rendererMode=COUI_PORT"
                    + " source=" + diagnosticSource
                    + " visualScene=" + presentation.visualScene()
                    + " dozing=" + presentation.dozing()
                    + " partialAod=" + presentation.partialAod()
                    + " surface=" + currentSurfaceName()
                    + " glyphMode=" + (morphRuntime != null
                    ? "MORPHING_LARGE" : "FOUR_SET_CROSSFADE")
                    + " variation=" + variation
                    + " animate=" + animate
                    + " durationMs=" + duration
                    + " systemAnimation={" + systemAnimation + "}"
                    + " transitionGeneration=" + transitionGeneration.current()
                    + " liveGeneration=" + liveAodTransitionGeneration.current()
                    + " contentKind=" + presentation.content().kind()
                    + " iconCount=" + presentation.content().notificationIconCount()
                    + " burnInOffset=" + burnInX + "," + burnInY
                    + " geometry={baseWidthRatio=" + surface.baseWidthRatio
                    + ",topRatio=" + surface.topRatio
                    + ",topDp=" + surface.topDp
                    + ",scale=" + surface.scale
                    + ",centerRatio=" + surface.centerRatio
                    + ",centerDp=" + surface.centerDp
                    + ",weight=" + surface.weight
                    + ",opsz=" + surface.opsz
                    + ",trackingFactor=" + surface.trackingFactor
                    + ",textRatio=" + surface.textRatio
                    + ",infoYRatio=" + surface.infoYRatio
                    + ",burnInEnabled=" + surface.burnInEnabled + "}");
        }
        updateInformationShadow();
        if (morphRuntime != null) {
            applyMorphStyle(animate, duration);
            for (TextView digit : largeSet.digits) {
                int index = indexOfDigit(largeSet, digit);
                applyGlyphTarget(digit, targets[index], 1f, animate, duration);
            }
            applyMorphColonTarget(largeSet.colon, targets[4], animate, duration);
        } else {
            for (GlyphSet glyphSet : glyphSets) {
                float alpha = glyphSet == activeSet ? 1f : 0f;
                applyGlyphSet(glyphSet, targets, alpha, animate, duration);
            }
        }
        applyInformationTargets(animate, duration, surface, metricSet, targets);
        applyContentTargets(animate, duration);
        applyBatteryTarget(animate, duration);
        applyLockscreenNotificationClearance();
        updateAccessibilitySemantics();
    }

    private void applyGlyphSet(GlyphSet glyphSet, GlyphTarget[] targets, float alpha,
            boolean animate, long duration) {
        for (int i = 0; i < glyphSet.digits.length; i++) {
            applyGlyphTarget(glyphSet.digits[i], targets[i], alpha, animate, duration);
        }
        applyGlyphTarget(glyphSet.colon, targets[4], alpha, animate, duration);
    }

    private void applyGlyphTarget(View view, GlyphTarget target, float groupAlpha,
            boolean animate, long duration) {
        float targetAlpha = target.alpha * groupAlpha;
        CouiClockAppliedTargetPolicy.Glyph applied = CouiClockAppliedTargetPolicy.glyph(
                target.x, target.y, target.scale, targetAlpha);
        if (applied.equals(appliedGlyphTargets.get(view))) {
            return;
        }
        appliedGlyphTargets.put(view, applied);
        view.animate().cancel();
        if (!animate || duration <= 0L) {
            view.setTranslationX(target.x);
            view.setTranslationY(target.y);
            view.setScaleX(target.scale);
            view.setScaleY(target.scale);
            view.setAlpha(targetAlpha);
            return;
        }
        view.animate().translationX(target.x).translationY(target.y)
                .scaleX(target.scale).scaleY(target.scale)
                .alpha(targetAlpha).setDuration(duration)
                .setInterpolator(motionInterpolator).start();
    }

    private void applyMorphColonTarget(View view, GlyphTarget target, boolean animate,
            long duration) {
        float targetAlpha = target.alpha;
        CouiClockAppliedTargetPolicy.Glyph applied = CouiClockAppliedTargetPolicy.glyph(
                target.x, target.y, target.scale, targetAlpha);
        if (applied.equals(appliedGlyphTargets.get(view))) {
            return;
        }
        appliedGlyphTargets.put(view, applied);
        view.animate().cancel();
        if (colonAlphaAnimator != null) {
            colonAlphaAnimator.cancel();
            colonAlphaAnimator = null;
        }
        if (!animate || duration <= 0L) {
            view.setTranslationX(target.x);
            view.setTranslationY(target.y);
            view.setScaleX(target.scale);
            view.setScaleY(target.scale);
            view.setAlpha(targetAlpha);
            return;
        }
        view.animate().translationX(target.x).translationY(target.y)
                .scaleX(target.scale).scaleY(target.scale)
                .setDuration(duration).setInterpolator(motionInterpolator).start();
        ObjectAnimator alphaAnimator = ObjectAnimator.ofFloat(view, View.ALPHA,
                view.getAlpha(), targetAlpha);
        alphaAnimator.setStartDelay(CouiClockColonAnimationPolicy.alphaStartDelay(
                targetAlpha, view.getAlpha(), duration));
        alphaAnimator.setDuration(CouiClockColonAnimationPolicy.alphaDuration(duration));
        alphaAnimator.setInterpolator(motionInterpolator);
        alphaAnimator.start();
        colonAlphaAnimator = alphaAnimator;
    }

    private static int indexOfDigit(GlyphSet glyphSet, TextView digit) {
        for (int i = 0; i < glyphSet.digits.length; i++) {
            if (glyphSet.digits[i] == digit) {
                return i;
            }
        }
        return 0;
    }

    private void applyInformationTargets(boolean animate, long duration,
            CouiClockGeometryPolicy.SurfaceTarget surface, GlyphSet metricSet,
            GlyphTarget[] glyphTargets) {
        int dateWidth = dateGroup.getMeasuredWidth();
        int weatherWidth = weatherGroup.getMeasuredWidth();
        int maximumWidth = Math.max(dateWidth, weatherWidth);
        float dateX;
        float dateY;
        float weatherX;
        float weatherY;
        float contextualX;
        float contextualY;
        float contextualGapPx;
        int contextualDateHeight = dateGroup.getMeasuredHeight();
        int contextualWeatherHeight = weatherGroup.getMeasuredHeight();
        boolean contextualWeatherVisible = weatherView.getVisibility() == VISIBLE;
        boolean rtl = isRtl();
        if (presentation.visualScene() == CouiClockPresentationModel.Scene.LARGE) {
            float dozingScale = presentation.dozing() ? surface.scale : 1f;
            float centeredGap = ((1f - dozingScale)
                    * (getWidth() * surface.baseWidthRatio * 1.82f) / 2f)
                    + getHeight() * surface.topRatio;
            float pairStart = Math.max(dp(16), (getWidth()
                    - (dateWidth + dp(LARGE_INFO_SIDE_GAP_DP) + weatherWidth)) / 2f);
            if (rtl) {
                weatherX = pairStart;
                dateX = weatherX + weatherWidth + dp(LARGE_INFO_SIDE_GAP_DP);
            } else {
                dateX = pairStart;
                weatherX = dateX + dateWidth + dp(LARGE_INFO_SIDE_GAP_DP);
            }
            float widgetShiftUp = resolveLockscreenWidgetShiftUpPx(surface);
            dateY = getWidth() * surface.baseWidthRatio * LARGE_INFO_WIDTH_MULTIPLIER
                    * dozingScale + centeredGap - widgetShiftUp;
            weatherY = dateY;
            ContextualAtAGlanceCard displayedContextual =
                    ContextualAtAGlancePresentation.displayed(contextualGroup);
            boolean displayedForecast = displayedContextual.isVisible()
                    && displayedContextual.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST;
            float defaultContextualX = PresentationLayoutDirectionPolicy.startAlignedX(
                    getWidth(), contextualGroup.getMeasuredWidth(),
                    dp(PixelAodVisualStyle.EDGE_DP), rtl);
            contextualX = CouiClockContextualLayoutPolicy.largeContextualStartForDisplayedCard(
                    getWidth(), contextualVisibleContentWidthPx(), defaultContextualX,
                    displayedForecast);
            contextualGapPx = dp(PixelAodVisualStyle.LARGE_INFO_ROW_GAP_DP);
        } else {
            float ltrCenterX = getWidth() * CouiClockGeometryPolicy.INFO_CENTER_RATIO
                    + dp(presentation.dozing()
                    ? CouiClockGeometryPolicy.AOD_INFO_X_DP
                    : CouiClockGeometryPolicy.LOCKSCREEN_INFO_X_DP);
            float centerX = PresentationLayoutDirectionPolicy.mirrorCenter(
                    getWidth(), ltrCenterX, rtl);
            boolean immersed = presentation.visualScene()
                    == CouiClockPresentationModel.Scene.IMMERSED;
            float top = getHeight() * (immersed && !presentation.dozing()
                    ? CouiClockGeometryPolicy.LS_IMMERSED.infoYRatio
                    : CouiClockGeometryPolicy.INFO_Y_RATIO)
                    + dp(immersed && !presentation.dozing()
                    ? 30f : CouiClockGeometryPolicy.INFO_Y_OFFSET_DP);
            if (presentation.dozing()
                    && presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL) {
                top += compactAodVerticalOffsetPx();
            }
            float centeredInformationStart = centerX - maximumWidth / 2f;
            dateX = centeredInformationStart;
            if (presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL
                    && metricSet != null && glyphTargets != null) {
                float clockBurnX = presentation.dozing() ? burnInX : 0f;
                float clockLeft = compactClockLeft(metricSet, glyphTargets, clockBurnX);
                float clockRight = compactClockRight(metricSet, glyphTargets, clockBurnX);
                float minimumInformationStart = dp(16);
                float maximumInformationStart = getWidth() - dp(16) - maximumWidth;
                dateX = PresentationLayoutDirectionPolicy.compactInformationStart(
                        centeredInformationStart, maximumWidth, clockLeft, clockRight,
                        dp(CouiClockGeometryPolicy.COMPACT_CLOCK_INFO_MIN_GAP_DP),
                        minimumInformationStart, maximumInformationStart, rtl);
            }
            dateY = top;
            weatherX = dateX;
            if (presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL) {
                boolean reserveWeatherSlot =
                        CouiClockContextualLayoutPolicy.reserveSmallAodWeatherSlot(
                                presentation.dozing(), true);
                contextualDateHeight = stableCompactDateRowHeightPx();
                contextualWeatherHeight =
                        stableCompactWeatherRowHeightPx(reserveWeatherSlot);
                contextualWeatherVisible = reserveWeatherSlot
                        || weatherView.getVisibility() == VISIBLE
                        || weatherIconView.getVisibility() == VISIBLE;
            }
            weatherY = top + contextualDateHeight
                    + dp(CouiClockGeometryPolicy.DATE_WEATHER_GAP_DP);
            contextualX = PresentationLayoutDirectionPolicy.startAlignedX(
                    getWidth(), contextualGroup.getMeasuredWidth(),
                    CouiCompactLayout.couiHostContentLeft(
                            getResources().getDisplayMetrics().density), rtl);
            contextualGapPx = dp(PixelAodVisualStyle.COUI_COMPACT_INFO_TO_EVENT_GAP_DP);
        }
        float compactClockBottomPx = 0f;
        if (presentation.visualScene() != CouiClockPresentationModel.Scene.LARGE
                && metricSet != null && glyphTargets != null) {
            float clockBurnY = presentation.dozing() ? burnInY : 0f;
            compactClockBottomPx = compactClockVisualBottom(metricSet, glyphTargets, clockBurnY);
            if (presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL
                    && compactClockBottomPx > 0f) {
                lastCompactClockVisualTopPx =
                        compactClockVisualTop(metricSet, glyphTargets, clockBurnY);
                lastCompactClockVisualBottomPx = compactClockBottomPx;
            }
        }
        contextualY = compactClockBottomPx > 0f
                ? CouiClockContextualLayoutPolicy.contextualTopBelowClockAndInfo(
                        compactClockBottomPx,
                        dp(PixelAodVisualStyle.COUI_COMPACT_CLOCK_TO_EVENT_GAP_DP),
                        dateY, contextualDateHeight, contextualWeatherVisible,
                        weatherY, contextualWeatherHeight, contextualGapPx)
                : CouiClockContextualLayoutPolicy.contextualTop(
                        dateY, contextualDateHeight, contextualWeatherVisible,
                        weatherY, contextualWeatherHeight, contextualGapPx);
        if (!presentation.dozing()
                && presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL) {
            lastCompactInfoBottomPx = Math.max(
                    dateY + contextualDateHeight, weatherY + contextualWeatherHeight);
        } else {
            lastCompactInfoBottomPx = 0f;
        }
        float xOffset = presentation.dozing() ? burnInX : 0f;
        float yOffset = presentation.dozing() ? burnInY : 0f;
        applyInformationTarget(dateGroup, dateX + xOffset, dateY + yOffset, animate, duration);
        applyInformationTarget(weatherGroup, weatherX + xOffset, weatherY + yOffset, animate,
                duration);
        contextualTargetTopPx = contextualY + yOffset;
        // ContextualAtAGlancePresentation owns this row's alpha. Commit geometry directly so
        // its fade cannot be cancelled by ViewPropertyAnimator and so AOD lower rows can use the
        // final coordinate in this same target transaction.
        // SMALL contextual content follows the same COUI 32 dp + burn-in X anchor as media and
        // notification rows. Commit it directly so screen-off entry cannot expose a clock-driven
        // horizontal correction before the row settles.
        float contextualTargetX = contextualX + xOffset;
        contextualGroup.setTranslationX(contextualTargetX);
        contextualGroup.setTranslationY(contextualTargetTopPx);
    }

    private void updateStableLargeForecastCard(ContextualAtAGlanceCard displayedCard) {
        ContextualAtAGlanceCard safe = displayedCard != null
                ? displayedCard : ContextualAtAGlanceCard.none();
        boolean forecast = safe.isVisible()
                && safe.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST;
        if (forecast && stableLargeForecastCard.sameContent(safe)) {
            return;
        }
        stableLargeForecastCard = forecast ? safe : ContextualAtAGlanceCard.none();
        stableLargeForecastContentWidthPx = Float.NaN;
    }

    private float contextualVisibleContentWidthPx() {
        ContextualAtAGlanceCard displayed =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        boolean forecast = displayed.isVisible()
                && displayed.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST;
        float maximumRowWidthPx = Math.max(0, getWidth() - dp(64));
        if (forecast && stableLargeForecastCard.sameContent(displayed)
                && !Float.isNaN(stableLargeForecastContentWidthPx)) {
            return Math.min(maximumRowWidthPx, stableLargeForecastContentWidthPx);
        }

        float measured = calculateContextualVisibleContentWidthPx(maximumRowWidthPx);
        if (forecast && measured > 0f) {
            stableLargeForecastCard = displayed;
            stableLargeForecastContentWidthPx = measured;
        }
        return measured;
    }

    private float calculateContextualVisibleContentWidthPx(float maximumRowWidthPx) {
        LinearLayout.LayoutParams iconParams =
                (LinearLayout.LayoutParams) contextualIconView.getLayoutParams();
        float iconSpanPx = 0f;
        if (iconParams != null) {
            iconSpanPx = Math.max(0, iconParams.width)
                    + Math.max(0, iconParams.getMarginStart())
                    + Math.max(0, iconParams.getMarginEnd());
        }
        float textWidthPx = PixelAodClockView.estimatedTextContentWidthPx(contextualView);
        return CouiClockContextualLayoutPolicy.visibleContentWidth(
                textWidthPx, contextualIconView.getVisibility() == VISIBLE,
                iconSpanPx, maximumRowWidthPx);
    }

    private void applyInformationTarget(View view, float x, float y, boolean animate,
            long duration) {
        CouiClockAppliedTargetPolicy.Information applied =
                CouiClockAppliedTargetPolicy.information(x, y, 1f);
        if (applied.equals(appliedInformationTargets.get(view))) {
            return;
        }
        appliedInformationTargets.put(view, applied);
        view.animate().cancel();
        if (!animate || duration <= 0L) {
            view.setTranslationX(x);
            view.setTranslationY(y);
            view.setAlpha(1f);
            return;
        }
        view.animate().translationX(x).translationY(y).alpha(1f)
                .setDuration(duration).setInterpolator(motionInterpolator).start();
    }

    private void applyContentTargets(boolean animate, long duration) {
        CouiClockPresentationModel.AodContent content = presentation.content();
        boolean partialAodActive = presentation.dozing() && presentation.partialAod();
        boolean mediaVisible = partialAodActive
                && content.kind() == CouiClockPresentationModel.AodContent.Kind.MEDIA;
        boolean notificationsVisible = partialAodActive
                && (content.kind() == CouiClockPresentationModel.AodContent.Kind.NOTIFICATIONS
                || (content.kind() == CouiClockPresentationModel.AodContent.Kind.MEDIA
                && content.notificationIconCount() > 0));
        boolean rtl = isRtl();
        float startInset = CouiCompactLayout.couiHostContentLeft(
                getResources().getDisplayMetrics().density);
        float notificationBaseX = PresentationLayoutDirectionPolicy.startAlignedX(
                getWidth(), notificationIconRow.getMeasuredWidth(), startInset, rtl) + burnInX;
        float mediaBaseX = PresentationLayoutDirectionPolicy.startAlignedX(
                getWidth(), mediaGroup.getMeasuredWidth(), startInset, rtl) + burnInX;
        float baseY = getHeight() * CouiClockGeometryPolicy.PARTIAL_CONTENT_TOP_RATIO + burnInY;
        if (presentation.dozing()
                && presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL) {
            baseY += compactAodVerticalOffsetPx();
        }
        ContextualAtAGlanceCard contextualCard =
                ContextualAtAGlancePresentation.current(contextualGroup);
        boolean contextualVisible = contextualCard.isVisible();
        float contextualFallbackHeightPx = dp(Math.max(
                contextualTextSizeDp(contextualCard),
                contextualCard.kind == ContextualAtAGlanceCard.Kind.CALENDAR_EVENT
                        && ContextualAtAGlanceCalendarIcon.usesApplicationIcon(getContext())
                        ? ContextualAtAGlanceCalendarIcon.APPLICATION_ICON_SIZE_DP : 0));
        float contextualToContentGapPx = dp(presentation.visualScene()
                == CouiClockPresentationModel.Scene.SMALL
                ? PixelAodVisualStyle.COMPACT_CONTEXTUAL_TO_NOTIFICATION_GAP_DP
                : PixelAodVisualStyle.LARGE_INFO_ROW_GAP_DP);
        if (presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL
                && !contextualVisible) {
            // Once the forecast/event row is gone, let media/notification content reclaim its
            // slot instead of falling back to the old fixed partial-content ratio and leaving a
            // large empty band below the newly raised compact AOD clock.
            baseY = CouiClockContextualLayoutPolicy.compactContentTopWithoutContextual(
                    baseY, contextualTargetTopPx, contextualToContentGapPx);
        } else {
            baseY = CouiClockContextualLayoutPolicy.lowerContentTop(baseY, contextualVisible,
                    contextualTargetTopPx, contextualGroup.getMeasuredHeight(),
                    contextualFallbackHeightPx, contextualToContentGapPx);
        }
        float mediaY = baseY;
        float notificationY = mediaVisible
                ? baseY + mediaGroup.getMeasuredHeight()
                + dp(CouiClockGeometryPolicy.MEDIA_TO_NOTIFICATION_GAP_DP) : baseY;
        boolean preserveCurrentPosition =
                CouiClockAodContentMotionPolicy.preserveCurrentPosition(partialAodActive, animate);
        float notificationX = preserveCurrentPosition
                ? notificationIconRow.getTranslationX() : notificationBaseX;
        float resolvedNotificationY = preserveCurrentPosition
                ? notificationIconRow.getTranslationY() : notificationY;
        float mediaX = preserveCurrentPosition ? mediaGroup.getTranslationX() : mediaBaseX;
        float resolvedMediaY = preserveCurrentPosition ? mediaGroup.getTranslationY() : mediaY;
        applyContentViewTarget(notificationIconRow, notificationX, resolvedNotificationY,
                notificationsVisible ? 1f : 0f, animate, duration);
        applyContentViewTarget(mediaGroup, mediaX, resolvedMediaY,
                mediaVisible ? 1f : 0f, animate, duration);
    }

    /**
     * Exact COUI 2.5 content-row behavior: geometry is committed before the frame's fade starts.
     * Clock glyphs still animate their X/Y/scale over the normal target duration, but AOD
     * notification/media rows only animate alpha. This prevents a newly visible notification row
     * from exposing the pre-AOD anchor while burn-in translation is being applied.
     */
    private void applyContentViewTarget(View view, float x, float y, float alpha,
            boolean animate, long duration) {
        view.animate().cancel();
        view.setTranslationX(x);
        view.setTranslationY(y);
        if (!animate || duration <= 0L) {
            view.setAlpha(alpha);
            return;
        }
        if (CouiClockAodContentMotionPolicy.animateTranslation()) {
            view.animate().translationX(x).translationY(y).alpha(alpha)
                    .setDuration(duration).setInterpolator(motionInterpolator).start();
            return;
        }
        view.animate().alpha(alpha).setDuration(duration)
                .setInterpolator(motionInterpolator).start();
    }

    private void applyBatteryTarget(boolean animate, long duration) {
        boolean visible = presentation.dozing() && batteryEnabled;
        float x = Math.max(0f, (getWidth() - batteryView.getMeasuredWidth()) / 2f)
                + (presentation.dozing() ? burnInX * CouiClockGeometryPolicy.BATTERY_BURN_IN_X_SCALE
                : 0f);
        float y = getHeight() - dp(CouiClockGeometryPolicy.BATTERY_BOTTOM_MARGIN_DP)
                - batteryView.getMeasuredHeight() + dp(BATTERY_Y_OFFSET_DP)
                + (presentation.dozing()
                ? -Math.abs(burnInY) * CouiClockGeometryPolicy.BATTERY_BURN_IN_Y_SCALE : 0f);
        applyViewTarget(batteryView, x, y, visible ? 1f : 0f, animate, duration);
    }

    /**
     * Returns the bottom edge, in window coordinates, of Pixel ambient content that a transient
     * foreground card must not cover. Battery is deliberately excluded because it owns the lower
     * safe area rather than the upper notification stack.
     */
    int peekForegroundBottomInWindow() {
        int bottom = 0;
        GlyphSet glyphSet = morphRuntime != null ? largeSet : activeGlyphSetForPresentation();
        if (glyphSet != null) {
            for (TextView digit : glyphSet.digits) {
                bottom = Math.max(bottom, visibleBottomInWindow(digit, true));
            }
            bottom = Math.max(bottom, visibleBottomInWindow(glyphSet.colon, true));
        }
        bottom = Math.max(bottom, visibleBottomInWindow(dateGroup, true));
        bottom = Math.max(bottom, visibleBottomInWindow(weatherGroup, true));

        ContextualAtAGlanceCard contextual =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        if (contextual.isVisible()) {
            bottom = Math.max(bottom, visibleBottomInWindow(contextualGroup, false));
        }

        CouiClockPresentationModel.AodContent content = presentation.content();
        boolean partialAodActive = presentation.dozing() && presentation.partialAod();
        boolean mediaActive = partialAodActive
                && content.kind() == CouiClockPresentationModel.AodContent.Kind.MEDIA;
        boolean notificationsActive = partialAodActive
                && (content.kind() == CouiClockPresentationModel.AodContent.Kind.NOTIFICATIONS
                || (mediaActive && content.notificationIconCount() > 0));
        if (mediaActive) {
            bottom = Math.max(bottom, visibleBottomInWindow(mediaGroup, false));
        }
        if (notificationsActive) {
            bottom = Math.max(bottom, visibleBottomInWindow(notificationIconRow, false));
        }
        return bottom;
    }

    private GlyphSet activeGlyphSetForPresentation() {
        CouiClockPresentationModel.Scene scene = presentation.visualScene();
        if (presentation.dozing()) {
            return scene == CouiClockPresentationModel.Scene.LARGE ? aodLargeSet : aodCompactSet;
        }
        return scene == CouiClockPresentationModel.Scene.LARGE ? largeSet : compactSet;
    }

    private static int visibleBottomInWindow(View view, boolean requireVisibleAlpha) {
        if (view == null || view.getVisibility() != VISIBLE || view.getMeasuredHeight() <= 0) {
            return 0;
        }
        if (requireVisibleAlpha && view.getAlpha() <= 0.02f) {
            return 0;
        }
        int[] location = new int[2];
        view.getLocationInWindow(location);
        float scaledHeight = view.getMeasuredHeight() * Math.max(0f, view.getScaleY());
        return Math.round(location[1] + scaledHeight);
    }

    private void applyViewTarget(View view, float x, float y, float alpha, boolean animate,
            long duration) {
        view.animate().cancel();
        if (!animate || duration <= 0L) {
            view.setTranslationX(x);
            view.setTranslationY(y);
            view.setAlpha(alpha);
            return;
        }
        view.animate().translationX(x).translationY(y).alpha(alpha)
                .setDuration(duration).setInterpolator(motionInterpolator).start();
    }

    private GlyphTarget[] calculateGlyphTargets(GlyphSet glyphSet,
            CouiClockGeometryPolicy.SurfaceTarget surface) {
        if (presentation.visualScene() == CouiClockPresentationModel.Scene.LARGE) {
            return calculateLargeTargets(glyphSet, surface);
        }
        return calculateLineTargets(glyphSet, surface);
    }

    private void applyLockscreenNotificationClearance() {
        boolean applicable = !presentation.dozing()
                && presentation.visualScene() == CouiClockPresentationModel.Scene.SMALL
                && isShown() && getAlpha() > 0.5f
                && getWidth() > 0 && getHeight() > 0;
        if (!applicable) {
            removeCallbacks(notificationClearanceTick);
            resetLockscreenClockLift();
            return;
        }
        removeCallbacks(notificationClearanceTick);
        postDelayed(notificationClearanceTick, 200L);
        float clockGroupBottomPx = Math.max(lastCompactClockVisualBottomPx,
                lastCompactInfoBottomPx);
        if (clockGroupBottomPx <= 0f || lastCompactClockVisualTopPx <= 0f) {
            resetLockscreenClockLift();
            return;
        }
        View scroller = notificationStackScroller();
        if (scroller == null) {
            long now = SystemClock.uptimeMillis();
            if (now - lastScrollerMissLogMs >= 2000L) {
                lastScrollerMissLogMs = now;
                PixelAodLog.log("lockscreen notification clearance: stack scroller not found");
            }
            resetLockscreenClockLift();
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastNotificationRowScanMs >= 200L) {
            lastNotificationRowScanMs = now;
            cachedNotificationRowTopPx = firstVisibleNotificationRowTopPx(scroller);
        }
        float gapDp = LockscreenNotificationClearancePolicy.clampGapDp(
                PixelAodSettings.getFloat(getContext(),
                        PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_GAP,
                        PixelAodSettings.DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP));
        float lift = LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                getHeight(), lastCompactClockVisualTopPx, clockGroupBottomPx,
                cachedNotificationRowTopPx, dp(gapDp),
                dp(LockscreenNotificationClearancePolicy.MIN_CLOCK_TOP_DP),
                dp(LockscreenNotificationClearancePolicy.MAX_LIFT_DP));
        if (Math.abs(lift - appliedLockscreenClockLiftPx) < 0.5f) {
            return;
        }
        appliedLockscreenClockLiftPx = lift;
        setLockscreenClockLift(lift, true);
        PixelAodLog.log("lockscreen notification clearance clockLiftPx=" + lift
                + " gapDp=" + gapDp
                + " groupTop=" + lastCompactClockVisualTopPx
                + " groupBottom=" + clockGroupBottomPx
                + " rowTop=" + cachedNotificationRowTopPx);
    }

    private void setLockscreenClockLift(float lift, boolean animate) {
        animate().cancel();
        if (!animate) {
            setTranslationY(lift);
            return;
        }
        animate().translationY(lift)
                .setDuration(NOTIFICATION_LIFT_ANIMATION_MS)
                .setInterpolator(motionInterpolator)
                .start();
    }

    private void resetLockscreenClockLift() {
        if (Math.abs(appliedLockscreenClockLiftPx) < 0.5f) {
            return;
        }
        appliedLockscreenClockLiftPx = 0f;
        setLockscreenClockLift(0f, true);
    }

    private View notificationStackScroller() {
        View cached = notificationStackScrollerRef != null
                ? notificationStackScrollerRef.get() : null;
        if (cached != null && cached.isAttachedToWindow()) {
            return cached;
        }
        View found = findViewByResourceName(getRootView(), "notification_stack_scroller", 0);
        if (found != null) {
            notificationStackScrollerRef = new WeakReference<>(found);
        }
        return found;
    }

    private static View findViewByResourceName(View view, String name, int depth) {
        if (view == null || depth > 16) {
            return null;
        }
        if (name.equals(resourceEntryName(view))) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            int count = group.getChildCount();
            for (int i = 0; i < count; i++) {
                View found = findViewByResourceName(group.getChildAt(i), name, depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static String resourceEntryName(View view) {
        try {
            int id = view.getId();
            if (id != View.NO_ID && id > 0) {
                return view.getResources().getResourceEntryName(id);
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private float firstVisibleNotificationRowTopPx(View scroller) {
        int[] hostLoc = new int[2];
        getLocationOnScreen(hostLoc);
        float[] best = new float[]{Float.NaN};
        scanNotificationRows(scroller, best, 0);
        if (Float.isNaN(best[0])) {
            return Float.NaN;
        }
        // Measure against the unlifted host origin so the clearance decision is stable across
        // frames even while this view is translated up.
        float baseHostTop = hostLoc[1] - getTranslationY();
        return best[0] - baseHostTop;
    }

    private void scanNotificationRows(View view, float[] best, int depth) {
        if (!(view instanceof ViewGroup) || depth > 10) {
            return;
        }
        ViewGroup group = (ViewGroup) view;
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != VISIBLE || child.getAlpha() <= 0.05f
                    || child.getHeight() <= 0) {
                continue;
            }
            String idName = resourceEntryName(child).toLowerCase(Locale.US);
            String className = child.getClass().getName().toLowerCase(Locale.US);
            if (idName.contains("expandablenotificationrow")
                    || className.contains("expandablenotificationrow")) {
                int[] loc = new int[2];
                child.getLocationOnScreen(loc);
                float top = loc[1];
                if (Float.isNaN(best[0]) || top < best[0]) {
                    best[0] = top;
                }
                continue;
            }
            scanNotificationRows(child, best, depth + 1);
        }
    }

    private float resolveLockscreenWidgetShiftUpPx(CouiClockGeometryPolicy.SurfaceTarget surface) {
        if (surface == null
                || presentation.dozing()
                || presentation.visualScene() != CouiClockPresentationModel.Scene.LARGE
                || getWidth() <= 0
                || getHeight() <= 0) {
            return 0f;
        }
        float widgetTopPx = findVisibleLockscreenWidgetTopInHostPx();
        if (Float.isNaN(widgetTopPx)) {
            return 0f;
        }
        float baseWidth = getWidth() * surface.baseWidthRatio;
        float scale = surface.scale;
        float clockTop = ((1f - scale) * (1.82f * baseWidth) / 2f)
                + getHeight() * surface.topRatio + dp(surface.topDp);
        float centeredGap = getHeight() * surface.topRatio;
        float dateTop = getWidth() * surface.baseWidthRatio * LARGE_INFO_WIDTH_MULTIPLIER
                + centeredGap;
        float dateHeight = Math.max(dateGroup.getMeasuredHeight(), dp(26));
        return CouiClockWidgetAvoidancePolicy.resolveVerticalShiftUpPx(
                getHeight(),
                clockTop,
                dateTop + dateHeight,
                widgetTopPx,
                dp(CouiClockWidgetAvoidancePolicy.MIN_CLOCK_TOP_DP),
                dp(CouiClockWidgetAvoidancePolicy.WIDGET_CLEARANCE_DP));
    }

    private float findVisibleLockscreenWidgetTopInHostPx() {
        try {
            View root = getRootView();
            if (root == null || root == this) {
                return Float.NaN;
            }
            int[] hostLoc = new int[2];
            getLocationOnScreen(hostLoc);
            float[] bestTop = new float[]{Float.NaN};
            scanLockscreenWidgets(root, hostLoc[1], bestTop, 0);
            return bestTop[0];
        } catch (Throwable ignored) {
            return Float.NaN;
        }
    }

    private void scanLockscreenWidgets(View view, int hostTopOnScreen, float[] bestTop, int depth) {
        if (view == null || view == this || depth > 14 || view.getVisibility() != VISIBLE) {
            return;
        }
        if (view.getAlpha() <= 0.05f || view.getWidth() <= 0 || view.getHeight() <= 0) {
            return;
        }
        String idName = "";
        int id = view.getId();
        if (id != View.NO_ID && id > 0) {
            try {
                idName = view.getResources().getResourceEntryName(id);
            } catch (Throwable ignored) {
            }
        }
        if (CouiClockWidgetAvoidancePolicy.isLockscreenWidgetCandidate(
                view.getClass().getName(), idName)
                && hasVisibleWidgetContent(view)) {
            int[] loc = new int[2];
            view.getLocationOnScreen(loc);
            float topInHost = loc[1] - hostTopOnScreen;
            if (topInHost >= getHeight() * CouiClockWidgetAvoidancePolicy.MIN_WIDGET_TOP_RATIO
                    && topInHost <= getHeight() * CouiClockWidgetAvoidancePolicy.MAX_WIDGET_TOP_RATIO) {
                if (Float.isNaN(bestTop[0]) || topInHost < bestTop[0]) {
                    bestTop[0] = topInHost;
                }
            }
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            int count = group.getChildCount();
            for (int i = 0; i < count; i++) {
                scanLockscreenWidgets(group.getChildAt(i), hostTopOnScreen, bestTop, depth + 1);
            }
        }
    }

    private static boolean hasVisibleWidgetContent(View view) {
        if (!(view instanceof ViewGroup)) {
            return view.getWidth() > 0 && view.getHeight() > 0;
        }
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child != null && child.getVisibility() == VISIBLE
                    && child.getAlpha() > 0.05f
                    && child.getWidth() > 0 && child.getHeight() > 0) {
                return true;
            }
        }
        return false;
    }

    private GlyphTarget[] calculateLargeTargets(GlyphSet glyphSet,
            CouiClockGeometryPolicy.SurfaceTarget surface) {
        float width = getWidth();
        float height = getHeight();
        float baseWidth = width * surface.baseWidthRatio;
        float scale = surface.scale;
        float widgetShiftUp = resolveLockscreenWidgetShiftUpPx(surface);
        float top = ((1f - scale) * (1.82f * baseWidth) / 2f)
                + height * surface.topRatio + dp(surface.topDp) - widgetShiftUp;
        float lineWidth = baseWidth * LARGE_LINE_WIDTH_RATIO * scale;
        float centerX = width / 2f;
        float tracking = baseWidth * scale * surface.trackingFactor;
        float firstWidth = glyphWidth(glyphSet, 0) * scale;
        float secondWidth = glyphWidth(glyphSet, 1) * scale;
        float thirdWidth = glyphWidth(glyphSet, 2) * scale;
        float fourthWidth = glyphWidth(glyphSet, 3) * scale;
        float leftPairStart = centerX - (firstWidth + tracking + secondWidth) / 2f;
        float rightPairStart = centerX - (thirdWidth + tracking + fourthWidth) / 2f;
        float burnX = presentation.dozing() ? burnInX : 0f;
        float burnY = presentation.dozing() ? burnInY : 0f;
        return new GlyphTarget[]{
                new GlyphTarget(leftPairStart + burnX, top + burnY, scale, 1f),
                new GlyphTarget(leftPairStart + firstWidth + tracking + burnX,
                        top + burnY, scale, 1f),
                new GlyphTarget(rightPairStart + burnX, top + lineWidth + burnY, scale, 1f),
                new GlyphTarget(rightPairStart + thirdWidth + tracking + burnX,
                        top + lineWidth + burnY, scale, 1f),
                new GlyphTarget(centerX + burnX, top + lineWidth / 2f + burnY,
                        LARGE_COLON_SCALE, 0f)
        };
    }

    private GlyphTarget[] calculateLineTargets(GlyphSet glyphSet,
            CouiClockGeometryPolicy.SurfaceTarget surface) {
        float width = getWidth();
        float lineWidth = width * CouiClockGeometryPolicy.LS_LARGE.baseWidthRatio
                * surface.scale;
        float tracking = -0.09f * lineWidth;
        float colonTracking = tracking * COMPACT_COLON_TRACKING_SCALE;
        float ltrCenter = width * surface.centerRatio + dp(surface.centerDp);
        float xCenter = PresentationLayoutDirectionPolicy.mirrorCenter(
                width, ltrCenter, isRtl());
        float y = getHeight() * surface.topRatio + dp(surface.topDp);
        float[] advances = new float[4];
        float[] leftCorrections = new float[4];
        float[] rightCorrections = new float[4];
        for (int i = 0; i < 4; i++) {
            advances[i] = glyphWidth(glyphSet, i) * surface.scale;
            char digit = timeText.charAt(i);
            leftCorrections[i] = CouiClockGlyphCorrection.leftTrimOffset(digit, lineWidth);
            rightCorrections[i] = CouiClockGlyphCorrection.rightSideExpansion(digit, lineWidth);
        }
        float colonWidth = glyphSet.colon.getPaint().measureText(COLON) * surface.scale;
        float anchorDigitWidth = glyphSet.digits[0].getPaint().measureText(
                CouiCompactClockAnchorPolicy.ANCHOR_DIGIT) * surface.scale;
        float start = CouiCompactClockAnchorPolicy.centeredStart(
                xCenter, anchorDigitWidth, colonWidth, tracking, colonTracking);
        float x0 = start - leftCorrections[0];
        float after0 = start + advances[0] - leftCorrections[0] - rightCorrections[0] + tracking;
        float x1 = after0 - leftCorrections[1];
        float colonX = after0 + advances[1] - leftCorrections[1] - rightCorrections[1]
                + colonTracking;
        float x2 = colonX + colonWidth - leftCorrections[2];
        float after2 = colonX + colonWidth + advances[2] - leftCorrections[2]
                - rightCorrections[2] + tracking;
        float x3 = after2 - leftCorrections[3];
        float burnX = presentation.dozing() ? burnInX : 0f;
        float burnY = presentation.dozing() ? burnInY : 0f;
        GlyphTarget[] targets = new GlyphTarget[]{
                new GlyphTarget(x0 + burnX, y + burnY, surface.scale, 1f),
                new GlyphTarget(x1 + burnX, y + burnY, surface.scale, 1f),
                new GlyphTarget(x2 + burnX, y + burnY, surface.scale, 1f),
                new GlyphTarget(x3 + burnX, y + burnY, surface.scale, 1f),
                new GlyphTarget(colonX + burnX, y + burnY, surface.scale, 1f)
        };
        return alignCompactAodClockTargets(glyphSet, targets, burnX);
    }

    private GlyphTarget[] alignCompactAodClockTargets(GlyphSet glyphSet,
            GlyphTarget[] targets, float burnX) {
        if (!presentation.dozing()
                || presentation.visualScene() != CouiClockPresentationModel.Scene.SMALL
                || targets == null || targets.length == 0) {
            return targets;
        }
        float clockLeft = compactClockLeft(glyphSet, targets, burnX);
        float clockRight = compactClockRight(glyphSet, targets, burnX);
        float shiftX = CouiClockGeometryPolicy.resolveCompactAodClockAlignmentShift(
                getWidth(), clockLeft, clockRight,
                dp(PixelAodVisualStyle.COMPACT_CLOCK_GLYPH_LEADING_INSET_DP),
                dp(CouiClockGeometryPolicy.AOD_SMALL_PAINTED_LEADING_DP), isRtl());
        if (Math.abs(shiftX) < 0.01f) {
            return targets;
        }
        GlyphTarget[] aligned = new GlyphTarget[targets.length];
        for (int i = 0; i < targets.length; i++) {
            GlyphTarget target = targets[i];
            aligned[i] = new GlyphTarget(target.x + shiftX, target.y, target.scale, target.alpha);
        }
        return aligned;
    }

    private float compactAodVerticalOffsetPx() {
        if (!presentation.dozing()
                || presentation.visualScene() != CouiClockPresentationModel.Scene.SMALL) {
            return 0f;
        }
        return dp(CouiClockGeometryPolicy.AOD_SMALL.topDp
                - CouiClockGeometryPolicy.LS_SMALL.topDp);
    }

    private float compactClockRight(GlyphSet glyphSet, GlyphTarget[] targets, float burnX) {
        float right = Float.NEGATIVE_INFINITY;
        int count = Math.min(4, targets.length);
        for (int i = 0; i < count; i++) {
            right = Math.max(right, targets[i].x - burnX
                    + glyphWidth(glyphSet, i) * targets[i].scale);
        }
        return right;
    }

    private float compactClockVisualTop(GlyphSet glyphSet, GlyphTarget[] targets, float burnY) {
        float top = Float.POSITIVE_INFINITY;
        int count = Math.min(4, targets.length);
        for (int i = 0; i < count; i++) {
            top = Math.min(top, targets[i].y - burnY);
        }
        return Float.isInfinite(top) ? 0f : top;
    }

    private float compactClockVisualBottom(GlyphSet glyphSet, GlyphTarget[] targets, float burnY) {
        float bottom = 0f;
        int count = Math.min(4, targets.length);
        for (int i = 0; i < count; i++) {
            TextView digit = glyphSet.digits[i];
            float baseline = digit.getBaseline();
            float visualHeight = baseline > 0f
                    ? baseline
                    : digit.getMeasuredHeight() * 0.78f;
            if (visualHeight <= 0f) {
                visualHeight = digit.getTextSize() * 0.92f;
            }
            bottom = Math.max(bottom, (targets[i].y - burnY) + visualHeight * targets[i].scale);
        }
        return bottom;
    }

    private float compactClockLeft(GlyphSet glyphSet, GlyphTarget[] targets, float burnX) {
        float left = Float.POSITIVE_INFINITY;
        int count = Math.min(4, targets.length);
        for (int i = 0; i < count; i++) {
            left = Math.min(left, targets[i].x - burnX);
        }
        return left;
    }

    private boolean isRtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }
    private float glyphWidth(GlyphSet glyphSet, int index) {
        return glyphSet.digits[index].getPaint().measureText(
                String.valueOf(timeText.charAt(index)));
    }

    private GlyphSet activeGlyphSet() {
        if (!presentation.dozing()) {
            return presentation.visualScene() == CouiClockPresentationModel.Scene.LARGE
                    ? largeSet : compactSet;
        }
        return presentation.visualScene() == CouiClockPresentationModel.Scene.LARGE
                ? aodLargeSet : aodCompactSet;
    }

    /**
     * ROM TextAnimator keeps one persistent glyph view alive while its variable-font style
     * changes. Keep horizontal metric cells tied to the corresponding lockscreen scene so a
     * weight-only LS-to-AOD handoff cannot reflow digit slots after the visible weight morph.
     * Large-to-Small still changes metric sets normally; only the doze weight variant is frozen.
     */
    private GlyphSet metricGlyphSet() {
        CouiClockFontPolicy.FallbackSet metricSet = CouiClockFontPolicy.metricSetFor(
                presentation.visualScene(), presentation.dozing(), morphRuntime != null);
        switch (metricSet) {
            case AOD_LARGE:
                return aodLargeSet;
            case LOCKSCREEN_SMALL:
                return compactSet;
            case AOD_SMALL:
                return aodCompactSet;
            case LOCKSCREEN_LARGE:
            default:
                return largeSet;
        }
    }

    private CouiClockGeometryPolicy.SurfaceTarget currentSurfaceTarget() {
        if (presentation.dozing()) {
            return presentation.visualScene() == CouiClockPresentationModel.Scene.LARGE
                    ? CouiClockGeometryPolicy.AOD_LARGE : CouiClockGeometryPolicy.AOD_SMALL;
        }
        switch (presentation.visualScene()) {
            case LARGE:
                return CouiClockGeometryPolicy.LS_LARGE;
            case IMMERSED:
                return CouiClockGeometryPolicy.LS_IMMERSED;
            case SMALL:
            default:
                return CouiClockGeometryPolicy.LS_SMALL;
        }
    }

    private String currentSurfaceName() {
        if (presentation.dozing()) {
            return presentation.visualScene() == CouiClockPresentationModel.Scene.LARGE
                    ? "AOD_LARGE" : "AOD_SMALL";
        }
        switch (presentation.visualScene()) {
            case LARGE:
                return "LS_LARGE";
            case IMMERSED:
                return "LS_IMMERSED";
            case SMALL:
            default:
                return "LS_SMALL";
        }
    }

    private void applyClockColors() {
        int lockscreenColor = CouiClockVisualStylePolicy.clockColor(
                presentation.visualScene(), false, monetColor, aodMonetColor);
        int aodColor = CouiClockVisualStylePolicy.clockColor(
                presentation.visualScene(), true, monetColor, aodMonetColor);
        for (TextView digit : largeSet.digits) {
            digit.setTextColor(lockscreenColor);
        }
        largeSet.colon.setTextColor(lockscreenColor);
        for (TextView digit : compactSet.digits) {
            digit.setTextColor(lockscreenColor);
        }
        compactSet.colon.setTextColor(lockscreenColor);
        for (TextView digit : aodLargeSet.digits) {
            digit.setTextColor(aodColor);
        }
        aodLargeSet.colon.setTextColor(aodColor);
        for (TextView digit : aodCompactSet.digits) {
            digit.setTextColor(aodColor);
        }
        aodCompactSet.colon.setTextColor(aodColor);
        dateView.setTextColor(Color.WHITE);
        weekView.setTextColor(Color.WHITE);
        weatherView.setTextColor(Color.WHITE);
        // External weather-icon packs own their artwork colors. The built-in fallback drawable
        // is already constructed with its resolved fallback color, so an ImageView tint would
        // only destroy multicolor provider icons.
        weatherIconView.setImageTintList(null);
        if (presentation.dozing()) {
            int contextualColor = CouiClockVisualStylePolicy.contextualAccentColor(
                    presentation.visualScene(), true, monetColor, aodMonetColor);
            ContextualAtAGlancePresentation.restyleDisplayed(
                    contextualGroup, contextualIconView, contextualView,
                    contextualColor, contextualColor);
            ContextualAtAGlanceCard displayedCard =
                    ContextualAtAGlancePresentation.displayed(contextualGroup);
            float contextualAlpha = CouiClockVisualStylePolicy.contextualContentAlpha(
                    displayedCard.isVisible());
            contextualView.setAlpha(contextualAlpha);
            contextualIconView.setAlpha(contextualAlpha);
        }
        // ContextualAtAGlancePresentation owns AOD-only leave styling. In a non-dozing frame the
        // row may still be visually fading out even though its target tag is already NONE; do not
        // repaint those old pixels with the lockscreen accent before they disappear.
        notificationOverflowView.setTextColor(CouiClockVisualStylePolicy.notificationOverflowColor(
                PixelAodTypography.resolveMaterialInfoColor(getContext())));
        mediaTitleView.setTextColor(Color.WHITE);
        mediaArtistView.setTextColor(Color.WHITE);
        mediaAppIconView.setImageTintList(ColorStateList.valueOf(Color.WHITE));
    }

    private String currentClockVariation(CouiClockPresentationModel.Scene scene, boolean dozing) {
        float width = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_CLOCK_WIDTH, PixelAodSettings.DEFAULT_CLOCK_WIDTH);
        float roundness = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_CLOCK_ROUNDNESS, PixelAodSettings.DEFAULT_CLOCK_ROUNDNESS);
        return CouiClockFontPolicy.variationFor(scene, dozing, width, roundness);
    }

    private void applyMorphStyle(boolean animate, long duration) {
        String variation = currentClockVariation(presentation.visualScene(),
                presentation.dozing());
        int color = CouiClockVisualStylePolicy.clockColor(presentation.visualScene(),
                presentation.dozing(), monetColor, aodMonetColor);
        for (TextView digit : largeSet.digits) {
            if (digit instanceof CouiClockMorphingGlyphView) {
                ((CouiClockMorphingGlyphView) digit).setMorphStyle(variation, color, animate,
                        duration, motionInterpolator);
            }
        }
        if (largeSet.colon instanceof CouiClockMorphingGlyphView) {
            ((CouiClockMorphingGlyphView) largeSet.colon).setMorphStyle(variation, color,
                    animate, duration, motionInterpolator);
        }
    }

    private void updateInformationShadow() {
        boolean apply = CouiClockVisualStylePolicy.shouldApplyInformationShadow(
                presentation.visualScene(), presentation.dozing(), presentation.partialAod(),
                presentation.content().kind() == CouiClockPresentationModel.AodContent.Kind.MEDIA);
        if (informationShadowApplied != null && informationShadowApplied == apply) {
            return;
        }
        informationShadowApplied = apply;
        float radius = apply ? dp(CouiClockVisualStylePolicy.INFORMATION_SHADOW_RADIUS_DP) : 0f;
        float dy = apply ? dp(CouiClockVisualStylePolicy.INFORMATION_SHADOW_DY_DP) : 0f;
        int color = apply ? CouiClockVisualStylePolicy.INFORMATION_SHADOW_COLOR : 0;
        dateView.setShadowLayer(radius, 0f, dy, color);
        weekView.setShadowLayer(radius, 0f, dy, color);
        weatherView.setShadowLayer(radius, 0f, dy, color);
    }

    void setMonetColors(int monetColor, int aodMonetColor) {
        this.monetColor = monetColor;
        this.aodMonetColor = aodMonetColor;
        applyClockColors();
        scheduleApplyTargets(false);
    }

    void updateMonetColor() {
        String colorMode = PixelAodSettings.getString(getContext(),
                PixelAodSettings.KEY_CLOCK_COLOR_MODE,
                PixelAodSettings.CLOCK_COLOR_MODE_DYNAMIC);
        if (PixelAodSettings.CLOCK_COLOR_MODE_WHITE.equals(colorMode)) {
            setMonetColors(Color.WHITE, Color.WHITE);
            return;
        }
        int fallback = CouiClockVisualStylePolicy.LOCKSCREEN_FALLBACK_CLOCK_COLOR;
        int lockscreen = resolveSystemColor("system_accent1_100", fallback);
        int accentLight = resolveSystemColor("system_accent1_10", Color.WHITE);
        int accentDark = resolveSystemColor("system_accent1_50", lockscreen);
        setMonetColors(lockscreen, blendArgb(accentLight, accentDark, 0.5f));
    }

    private int resolveSystemColor(String name, int fallback) {
        try {
            int id = getResources().getIdentifier(name, "color", "android");
            return id == 0 ? fallback : getResources().getColor(id, getContext().getTheme());
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int blendArgb(int from, int to, float ratio) {
        float inverse = 1f - ratio;
        int a = Math.round(((from >>> 24) * inverse) + ((to >>> 24) * ratio));
        int r = Math.round((((from >> 16) & 0xff) * inverse)
                + (((to >> 16) & 0xff) * ratio));
        int g = Math.round((((from >> 8) & 0xff) * inverse)
                + (((to >> 8) & 0xff) * ratio));
        int b = Math.round(((from & 0xff) * inverse) + ((to & 0xff) * ratio));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private void updateBurnInForPresentation() {
        if (!presentation.dozing()
                || OosAodHandoffProfile.usesSystemManagedBurnIn(Build.DISPLAY)) {
            burnInX = 0f;
            burnInY = 0f;
            return;
        }
        if (manualBurnIn) {
            return;
        }
        long minute = System.currentTimeMillis() / 60000L;
        float xAmplitude = dp(presentation.partialAod() ? 8f : 5f);
        float yAmplitude = dp(presentation.partialAod() ? 10f : 4f);
        burnInX = centeredBurnInOffset(minute, xAmplitude,
                CouiClockGeometryPolicy.BURN_IN_X_PERIOD_MINUTES);
        burnInY = centeredBurnInOffset(minute, yAmplitude,
                CouiClockGeometryPolicy.BURN_IN_Y_PERIOD_MINUTES);
    }

    private static float centeredBurnInOffset(long value, float amplitude, long period) {
        float phase = (value % period) / (period / 2f);
        if (phase > 1f) {
            phase = 2f - phase;
        }
        return ((phase * 2f) - 1f) * amplitude;
    }

    private void applyDataForContent(CouiClockPresentationModel.AodContent content) {
        aodData = dataForContent(content);
    }

    private AodData dataForContent(CouiClockPresentationModel.AodContent content) {
        CouiClockPresentationModel.AodContent normalized = normalizeContent(content);
        if (normalized.kind() == CouiClockPresentationModel.AodContent.Kind.MEDIA) {
            return new AodData(normalized, mediaTitleView.getText(), mediaArtistView.getText(),
                    mediaAppIconView.getDrawable());
        }
        return new AodData(normalized, "", "", null);
    }

    private static CouiClockPresentationModel.AodContent normalizeContent(
            CouiClockPresentationModel.AodContent content) {
        return content == null ? CouiClockPresentationModel.AodContent.none() : content;
    }

    private static CouiClockPresentationModel.Scene partialSceneFor(
            CouiClockPresentationModel.AodContent content) {
        return normalizeContent(content).kind()
                == CouiClockPresentationModel.AodContent.Kind.NONE
                ? CouiClockPresentationModel.Scene.LARGE
                : CouiClockPresentationModel.Scene.SMALL;
    }

    private void updateAccessibilitySemantics() {
        String timeDescription = SystemPresentationLocalePolicy.formatAccessibleTime(
                getContext(), calendar);
        setContentDescription(timeDescription);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (Build.VERSION.SDK_INT >= 28) {
            setScreenReaderFocusable(true);
        }

        String dateDescription = KeyguardAccessibilitySemantics.join(
                dateView.getText(), weekView.getText());
        updateSemanticUnit(dateGroup, !dateDescription.isEmpty(), dateDescription);

        String weatherDescription = KeyguardAccessibilitySemantics.join(weatherView.getText());
        updateSemanticUnit(weatherGroup,
                weatherView.getVisibility() == VISIBLE && !weatherDescription.isEmpty(),
                weatherDescription);

        ContextualAtAGlanceCard contextualCard =
                ContextualAtAGlancePresentation.current(contextualGroup);
        String contextualDescription = KeyguardAccessibilitySemantics.join(
                contextualView.getText());
        updateSemanticUnit(contextualGroup,
                contextualCard.isVisible() && contextualGroup.getVisibility() == VISIBLE
                        && !contextualDescription.isEmpty(),
                contextualDescription);

        boolean mediaVisible = presentation.dozing() && presentation.partialAod()
                && presentation.content().kind()
                == CouiClockPresentationModel.AodContent.Kind.MEDIA;
        String mediaDescription = KeyguardAccessibilitySemantics.join(
                mediaTitleView.getText(), mediaArtistView.getText());
        updateSemanticUnit(mediaGroup, mediaVisible && !mediaDescription.isEmpty(),
                mediaDescription);

        String batteryDescription = KeyguardAccessibilitySemantics.join(batteryView.getText());
        updateSemanticUnit(batteryView,
                presentation.dozing() && batteryEnabled && !batteryDescription.isEmpty(),
                batteryDescription);

        // Notification glyphs and overflow decoration remain visual-only. SystemUI owns the
        // notification accessibility surface; exposing this compact icon row would duplicate it.
        notificationIconRow.setContentDescription(null);
        notificationIconRow.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (Build.VERSION.SDK_INT >= 28) {
            notificationIconRow.setScreenReaderFocusable(false);
        }
    }

    private static void updateSemanticUnit(View view, boolean visible, String description) {
        if (view == null) {
            return;
        }
        view.setContentDescription(visible ? description : null);
        view.setImportantForAccessibility(visible
                ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (Build.VERSION.SDK_INT >= 28) {
            view.setScreenReaderFocusable(visible);
        }
        view.setClickable(false);
        view.setFocusable(false);
    }

    private TextView informationText(float sizeSp, int weight) {
        return informationText(sizeSp, weight, false);
    }

    private TextView informationText(float sizeSp, int weight, boolean rounded) {
        TextView view = new TextView(getContext());
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dpFloat(sizeSp));
        view.setTextColor(INFORMATION_COLOR);
        view.setGravity(android.view.Gravity.CENTER_VERTICAL);
        view.setIncludeFontPadding(false);
        view.setMaxLines(1);
        String variation = CouiClockFontPolicy.informationVariation(weight, rounded);
        Typeface typeface = CouiClockFontLoader.buildCustomFont(getContext(), variation);
        view.setTypeface(typeface != null ? typeface : Typeface.DEFAULT);
        view.setFontVariationSettings(variation);
        view.setClickable(false);
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    private GlyphSet createGlyphSet(String variation, boolean useMorphingGlyphs) {
        Typeface typeface = CouiClockFontLoader.buildCustomFont(getContext(), variation);
        if (typeface == null) {
            typeface = Typeface.DEFAULT;
        }
        TextView[] digits = new TextView[4];
        for (int i = 0; i < digits.length; i++) {
            digits[i] = createClockGlyph(typeface, variation, false, useMorphingGlyphs);
            digits[i].setText(String.valueOf(timeText.charAt(i)));
        }
        TextView colon = createClockGlyph(typeface, variation, true, useMorphingGlyphs);
        colon.setText(COLON);
        return new GlyphSet(digits, colon);
    }

    private TextView createClockGlyph(Typeface typeface, String variation, boolean colon,
            boolean useMorphingGlyphs) {
        TextView view = useMorphingGlyphs && morphRuntime != null
                ? new CouiClockMorphingGlyphView(getContext(), morphRuntime)
                : new TextView(getContext());
        view.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        view.setIncludeFontPadding(false);
        view.setMaxLines(1);
        view.setTextColor(CouiClockVisualStylePolicy.LOCKSCREEN_FALLBACK_CLOCK_COLOR);
        view.setTypeface(typeface);
        view.setFontVariationSettings(variation);
        view.setFontFeatureSettings(TABULAR_NUMBERS);
        view.setPivotX(0f);
        view.setPivotY(0f);
        view.setClickable(false);
        view.setFocusable(false);
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (!colon) {
            view.setMinWidth(dp(12));
        }
        return view;
    }

    private FrameLayout.LayoutParams glyphLayoutParams() {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        // All top-level COUI children are positioned in physical screen coordinates via
        // translationX/translationY. FrameLayout's unspecified gravity resolves to START, which
        // moves the child's layout origin to the right edge in RTL and then applies our explicit
        // mirrored translation a second time. Pin the base layout origin to physical LEFT/TOP;
        // PresentationLayoutDirectionPolicy remains the single owner of horizontal mirroring.
        params.gravity = Gravity.LEFT | Gravity.TOP;
        return params;
    }

    private float dpFloat(float value) {
        int fallbackWidth = getResources().getDisplayMetrics().widthPixels;
        return CouiDesignMetricsPolicy.toPixels(value, designWidthPx, fallbackWidth);
    }

    private int dp(float value) {
        return Math.round(dpFloat(value));
    }

    private static final class GlyphSet {
        final TextView[] digits;
        final TextView colon;

        GlyphSet(TextView[] digits, TextView colon) {
            this.digits = digits;
            this.colon = colon;
        }
    }

    private static final class GlyphTarget {
        final float x;
        final float y;
        final float scale;
        final float alpha;

        GlyphTarget(float x, float y, float scale, float alpha) {
            this.x = x;
            this.y = y;
            this.scale = scale;
            this.alpha = alpha;
        }
    }

    private static final class AodData {
        final CouiClockPresentationModel.AodContent content;
        final CharSequence title;
        final CharSequence artist;
        final Drawable appIcon;

        AodData(CouiClockPresentationModel.AodContent content, CharSequence title,
                CharSequence artist, Drawable appIcon) {
            this.content = content;
            this.title = title;
            this.artist = artist;
            this.appIcon = appIcon;
        }

        static AodData empty() {
            return new AodData(CouiClockPresentationModel.AodContent.none(), "", "", null);
        }
    }
}
