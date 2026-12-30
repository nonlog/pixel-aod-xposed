package dev.codex.pixelaod;

import android.animation.ObjectAnimator;
import android.app.WallpaperColors;
import android.app.WallpaperManager;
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
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Build;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The single PRIMARY primary clock owner.
 *
 * <p>This host is intentionally independent from the legacy Pixel clock classes. It owns the
 * glyphs, information slots, AOD content, battery slot, presentation state, burn-in input, and
 * every target animation for one ClockPlugin root.</p>
 */
final class PixelClockHostView extends FrameLayout {
    static final String LARGE_VARIATION = PixelClockFontPolicy.LARGE_VARIATION;
    static final String SMALL_VARIATION = PixelClockFontPolicy.SMALL_VARIATION;
    static final String AOD_LARGE_VARIATION = PixelClockFontPolicy.AOD_LARGE_VARIATION;
    static final String AOD_SMALL_VARIATION = PixelClockFontPolicy.AOD_SMALL_VARIATION;
    static final String TABULAR_NUMBERS = PixelClockFontPolicy.TABULAR_NUMBERS;
    static final String COLON = ":";
    static final long TARGET_TRANSITION_MS = PixelClockPresentationModel.TARGET_TRANSITION_MS;
    static final long LIVE_FADE_OUT_MS = PixelClockPresentationModel.LIVE_FADE_OUT_MS;
    static final long LIVE_FADE_IN_MS = PixelClockPresentationModel.LIVE_FADE_IN_MS;
    static final float COLON_START_FRACTION = PixelClockPresentationModel.COLON_START_FRACTION;
    static final float COLON_DURATION_FRACTION = PixelClockPresentationModel.COLON_DURATION_FRACTION;
    static final int MAX_NOTIFICATION_ICONS =
            PixelClockNotificationOverflowPolicy.MAX_VISIBLE_ICONS;

    private static final int INFORMATION_COLOR = Color.WHITE;
    private static final float LARGE_COLON_SCALE = 0.44f;
    private static final float COMPACT_COLON_TRACKING_SCALE = 0.55f;
    private static final float LARGE_LINE_WIDTH_RATIO = 0.82f;
    private static final float LARGE_INFO_WIDTH_MULTIPLIER = 1.84f;
    private static final float CLASSIC_LARGE_INFO_WIDTH_MULTIPLIER = 1.90f;
    private static final float LARGE_INFO_SIDE_GAP_DP = 8f;
    private static final float CLASSIC_LARGE_INFO_SIDE_GAP_DP = 10f;
    private static final float BATTERY_Y_OFFSET_DP = 0f;
    private static final float CLASSIC_BATTERY_Y_OFFSET_DP = 8f;
    private static final float CLASSIC_BATTERY_BOTTOM_MARGIN_DP = 44f;
    private static final long NOTIFICATION_LIFT_ANIMATION_MS = 260L;

    private final PathInterpolator motionInterpolator =
            new PathInterpolator(PixelClockPresentationModel.MOTION_X1,
                    PixelClockPresentationModel.MOTION_Y1,
                    PixelClockPresentationModel.MOTION_X2,
                    PixelClockPresentationModel.MOTION_Y2);
    private final PathInterpolator fidgetInterpolator =
            new PathInterpolator(PixelClockFontPolicy.FIDGET_X1,
                    PixelClockFontPolicy.FIDGET_Y1,
                    PixelClockFontPolicy.FIDGET_X2,
                    PixelClockFontPolicy.FIDGET_Y2);
    private final Calendar calendar = Calendar.getInstance();
    private final PixelClockTransitionGeneration transitionGeneration =
            new PixelClockTransitionGeneration();
    private final PixelClockTransitionGeneration liveAodTransitionGeneration =
            new PixelClockTransitionGeneration();
    private final PixelClockRomTextAnimatorRuntime morphRuntime;
    private final GlyphSet largeSet;
    private final GlyphSet compactSet;
    private final GlyphSet aodLargeSet;
    private final GlyphSet aodCompactSet;
    private final GlyphSet[] glyphSets;
    private final LinearLayout dateGroup;
    private final LinearLayout weatherGroup;
    private final ImageView dndIconView;
    private final TextView dateView;
    private final TextView weekView;
    private final ImageView weatherIconView;
    private final TextView weatherView;
    private final ImageView alarmIconView;
    private final TextView alarmView;
    private final LinearLayout contextualGroup;
    private final TextView contextualTitleView;
    private final LinearLayout contextualSubtitleRow;
    private final ImageView contextualIconView;
    private final TextView contextualView;
    private final LinearLayout notificationIconRow;
    private final TextView notificationOverflowView;
    private boolean notificationOverflowDotMode;
    private final LinearLayout mediaGroup;
    private final TextView mediaTitleView;
    private final LinearLayout mediaSubtitleRow;
    private final ImageView mediaAppIconView;
    private final TextView mediaArtistView;
    private final PixelAodLiveUpdateCapsuleView liveUpdateView;
    private final TextView batteryView;
    private final TextView[] outgoingDigitGhosts = new TextView[4];
    private final PathInterpolator digitExitInterpolator =
            new PathInterpolator(0.20f, 0f, 0f, 1.00f);
    private final PathInterpolator digitEnterInterpolator =
            new PathInterpolator(0.05f, 0.70f, 0.10f, 1.00f);
    private boolean pendingDigitTickAnimation;
    private String pendingDigitTickPreviousTime;
    private final BroadcastReceiver batteryReceiver;
    private final BroadcastReceiver timeReceiver;
    private final Map<View, PixelClockAppliedTargetPolicy.Glyph> appliedGlyphTargets =
            new IdentityHashMap<>();
    private final Map<View, PixelClockAppliedTargetPolicy.Information> appliedInformationTargets =
            new IdentityHashMap<>();

    // The Large forecast anchor must not follow transient ImageView visibility/layout passes.
    // Capture one content width per forecast card and hold it through its visible lifetime.
    private ContextualAtAGlanceCard stableLargeForecastCard = ContextualAtAGlanceCard.none();
    private float stableLargeForecastContentWidthPx = Float.NaN;

    private PixelClockPresentationModel presentation = new PixelClockPresentationModel(
            PixelClockPresentationModel.Scene.LARGE, false, false,
            PixelClockPresentationModel.AodContent.none());
    private AodData aodData = AodData.empty();
    private PixelClockTimeTickPolicy.ClockState lastClockState;
    private boolean refreshingClockTime;
    private long pendingEntryToken;
    private boolean aodEntryInProgress;
    // Native FINISHED can arrive while the normal 550 ms lockscreen target is still settling.
    private long aodExitAnimationDeadlineUptimeMillis;
    private static final long AOD_EXIT_CONTENT_FADE_MS = 90L;
    private static final long AOD_EXIT_CONTEXTUAL_REVEAL_DELAY_MS = 100L;
    private static final long AOD_EXIT_CONTEXTUAL_FADE_IN_MS = 180L;
    private static final long AOD_ENTRY_CONTEXTUAL_FADE_OUT_MS = 150L;
    private static final long AOD_ENTRY_MEDIA_FADE_DELAY_MS = 110L;
    private static final long AOD_ENTRY_MEDIA_FADE_IN_MS = 260L;
    private boolean aodExitContextualDeferralActive;
    private Runnable revealAodExitContextualRunnable;
    private boolean aodEntryContextualFadeOutActive;
    private Runnable finishAodEntryContextualFadeOutRunnable;
    private ContextualAtAGlanceCard lastLockscreenContextualCard = ContextualAtAGlanceCard.none();
    private int lastLockscreenContextualHeightPx;
    private boolean liveCrossfadeInProgress;
    private AodData deferredAodData;
    private PixelClockPresentationModel.AodContent deferredAodContent;
    private PixelClockPresentationModel.AodContent deferredLiveAodContent;
    private Runnable beginAodFrameRunnable;
    private Runnable finishAodEntryRunnable;
    private Runnable finishLiveCrossfadeRunnable;
    private ViewTreeObserver.OnPreDrawListener pendingLivePreDrawListener;
    private boolean liveAodRetargetPending;
    private Runnable pendingTargetApplyRunnable;
    private boolean pendingTargetApply;
    private boolean pendingTargetApplyAnimated;
    private ObjectAnimator colonAlphaAnimator;
    private ObjectAnimator contextualTranslationXAnimator;
    private ObjectAnimator contextualTranslationYAnimator;
    private android.animation.ValueAnimator contextualColorAnimator;
    private int appliedContextualAccentColor = Color.TRANSPARENT;
    private float burnInX;
    private float burnInY;
    private boolean manualBurnIn;
    private boolean systemManagedBurnInAllowed = true;
    private static final String COLOR_SYSTEM_ACCENT1_100_LIGHT = "system_accent1_100_light";
    private static final String COLOR_SYSTEM_ACCENT1_100 = "system_accent1_100";
    private boolean batteryReceiverRegistered;
    private boolean timeReceiverRegistered;
    private WallpaperManager.OnColorsChangedListener wallpaperColorsListener;
    private int lastBatteryLevel = -1;
    private PixelBatteryStatusPolicy.State lastBatteryState;
    private long lastChargingTimeRemainingMillis = -1L;
    private boolean batteryBaselineKnown;
    private boolean lastBatteryPlugged;
    private boolean lastDndActive;
    private String lastNextAlarmLabel = "";
    private int clockBaseWidth;
    private int designWidthPx;
    private String timeText = "0000";
    private int monetColor = Integer.MIN_VALUE;
    private int aodMonetColor = Integer.MIN_VALUE;
    private Boolean informationShadowApplied;
    private String diagnosticSource = "constructor";
    private String lastTargetDiagnosticSignature;
    private String lastStyleSettingsSignature;
    private float contextualTargetTopPx;
    private float lastCompactClockVisualBottomPx;
    private boolean lastCompactClockVisualBottomDozing;
    private float lastCompactClockVisualBottomLiftPx;
    private int lastContextualGravity = Integer.MIN_VALUE;
    private String lastInfoDate;
    private String lastInfoWeek;
    private String lastInfoWeather;
    private boolean lastInfoHasWeatherIcon;
    private Drawable.ConstantState lastInfoWeatherIconState;
    private WeakReference<View> notificationStackScrollerRef;
    private float appliedLockscreenClockLiftPx;
    private float cachedNotificationRowTopPx = Float.NaN;
    private float lastKnownLockscreenNotificationRowTopPx = Float.NaN;
    private long lastNotificationRowScanMs;
    private long lastScrollerMissLogMs;
    private boolean notificationClearanceObserverRegistered;
    private Runnable clearanceSettleRecheckRunnable;
    private final ViewTreeObserver.OnPreDrawListener notificationClearancePreDrawListener =
            new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    onLockscreenNotificationPreDraw();
                    return true;
                }
            };
    private boolean contextualSurfaceActive;
    private boolean deferredSmallContextualReveal;
    private boolean smallAodContextualTransitionInProgress;
    private Runnable finishSmallAodContextualTransitionRunnable;
    private List<Drawable> lastNotificationIcons = Collections.emptyList();
    private PixelClockNotificationOverflowPolicy.Style lastNotificationOverflowStyle;
    private boolean lastNotificationClassicStyle;
    private int lastNotificationClassicTint = Integer.MIN_VALUE;
    private boolean lastColoredNotificationIcons;
    private boolean notificationIconsBound;
    private CharSequence lastMediaTitle;
    private CharSequence lastMediaArtist;
    private Drawable lastMediaAppIcon;
    private Drawable.ConstantState lastMediaAppIconState;
    private boolean mediaDataBound;
    private String appliedLargeSetFontFeature = "";
    private String appliedCompactSetFontFeature = "";
    private boolean fidgetInProgress;
    private boolean chargeAnimationInProgress;
    private PixelClockPresentationModel.Scene transientMorphScene;
    private boolean transientMorphDozing;
    private final RectF largeClockHitBounds = new RectF();

    PixelClockHostView(Context context) {
        this(context, context != null ? context.getClassLoader() : null);
    }

    PixelClockHostView(Context context, ClassLoader classLoader) {
        super(context);
        ClassLoader effectiveClassLoader = classLoader != null
                ? classLoader : context.getClassLoader();
        Typeface largeTypeface = PixelClockFontLoader.buildCustomFont(context, LARGE_VARIATION);
        morphRuntime = PixelClockRomTextAnimatorRuntime.create(context, effectiveClassLoader,
                largeTypeface);
        PixelAodLog.log("Pixel host runtime decision rendererMode=PRIMARY"
                + " morphRuntimeAvailable=" + (morphRuntime != null)
                + " glyphMode=" + PixelClockFontPolicy.glyphMode(
                PixelClockPresentationModel.Scene.LARGE, false, morphRuntime != null)
                + " fontVariation=" + LARGE_VARIATION);
        boolean initialClassicStyle = isClassicClockStyle();
        String initialGlyphFeatures =
                PixelClockFontPolicy.glyphFontFeatureSettings(initialClassicStyle);
        appliedLargeSetFontFeature = initialGlyphFeatures;
        appliedCompactSetFontFeature = initialGlyphFeatures;
        largeSet = createGlyphSet(LARGE_VARIATION, morphRuntime != null, initialClassicStyle);
        compactSet = createGlyphSet(SMALL_VARIATION, false, initialClassicStyle);
        aodLargeSet = createGlyphSet(AOD_LARGE_VARIATION, false, initialClassicStyle);
        aodCompactSet = createGlyphSet(AOD_SMALL_VARIATION, false, initialClassicStyle);
        glyphSets = new GlyphSet[]{largeSet, compactSet, aodLargeSet, aodCompactSet};

        dateGroup = new LinearLayout(context);
        dateGroup.setOrientation(LinearLayout.HORIZONTAL);
        dateGroup.setGravity(android.view.Gravity.CENTER_VERTICAL);
        dateGroup.setClipChildren(false);
        dndIconView = new ImageView(context);
        dndIconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        dndIconView.setImageDrawable(PixelDndIconPolicy.createDrawable(INFORMATION_COLOR));
        dndIconView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        dndIconView.setVisibility(GONE);
        LinearLayout.LayoutParams dndIconParams = new LinearLayout.LayoutParams(
                dp(PixelDndIconPolicy.ICON_SIZE_DP),
                dp(PixelDndIconPolicy.ICON_SIZE_DP));
        dndIconParams.setMarginEnd(dp(PixelDndIconPolicy.ICON_END_GAP_DP));
        dateGroup.addView(dndIconView, dndIconParams);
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
        int weatherIconInset = dp(PixelClockGeometryPolicy.WEATHER_ICON_CONTENT_INSET_DP);
        weatherIconView.setPadding(weatherIconInset, weatherIconInset, weatherIconInset,
                weatherIconInset);
        weatherIconView.setVisibility(GONE);
        LinearLayout.LayoutParams weatherIconParams = new LinearLayout.LayoutParams(
                dp(PixelClockGeometryPolicy.WEATHER_ICON_SLOT_DP),
                dp(PixelClockGeometryPolicy.WEATHER_ICON_SLOT_DP));
        weatherIconParams.setMarginEnd(dp(PixelClockGeometryPolicy.WEATHER_ICON_GAP_DP));
        weatherGroup.addView(weatherIconView, weatherIconParams);
        weatherView = informationText(17f, 500, true);
        weatherGroup.addView(weatherView);
        alarmIconView = new ImageView(context);
        alarmIconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        alarmIconView.setImageDrawable(PixelNextAlarmPolicy.createDrawable(INFORMATION_COLOR));
        alarmIconView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        alarmIconView.setVisibility(GONE);
        LinearLayout.LayoutParams alarmIconParams = new LinearLayout.LayoutParams(
                dp(PixelNextAlarmPolicy.ICON_SIZE_DP),
                dp(PixelNextAlarmPolicy.ICON_SIZE_DP));
        alarmIconParams.setMarginEnd(dp(PixelNextAlarmPolicy.ICON_END_GAP_DP));
        weatherGroup.addView(alarmIconView, alarmIconParams);
        alarmView = informationText(17f, 500, true);
        alarmView.setVisibility(GONE);
        weatherGroup.addView(alarmView);

        contextualGroup = new LinearLayout(context);
        contextualGroup.setOrientation(LinearLayout.VERTICAL);
        contextualGroup.setGravity(android.view.Gravity.START);
        contextualGroup.setClipChildren(false);
        contextualGroup.setVisibility(GONE);
        contextualGroup.setAlpha(0f);
        contextualTitleView = informationText(19f, 500);
        contextualTitleView.setGravity(android.view.Gravity.START);
        contextualTitleView.setEllipsize(TextUtils.TruncateAt.END);
        contextualTitleView.setMaxLines(1);
        contextualTitleView.setVisibility(GONE);
        contextualGroup.addView(contextualTitleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        contextualSubtitleRow = new LinearLayout(context);
        contextualSubtitleRow.setOrientation(LinearLayout.HORIZONTAL);
        contextualSubtitleRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        contextualSubtitleRow.setClipChildren(false);
        contextualGroup.addView(contextualSubtitleRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        contextualIconView = new ImageView(context);
        contextualIconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        contextualIconView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams contextualIconParams = new LinearLayout.LayoutParams(
                dp(PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP),
                dp(PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP));
        contextualIconParams.setMarginEnd(dp(PixelAodVisualStyle.CALENDAR_ICON_SPACING_DP));
        contextualSubtitleRow.addView(contextualIconView, contextualIconParams);
        contextualView = informationText(PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP,
                PixelAodVisualStyle.Aod.INFO_WEIGHT);
        contextualView.setEllipsize(TextUtils.TruncateAt.END);
        contextualView.setMaxLines(1);
        contextualSubtitleRow.addView(contextualView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
        overflowParams.setMarginStart(dp(PixelClockGeometryPolicy.NOTIFICATION_OVERFLOW_GAP_DP));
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

        liveUpdateView = new PixelAodLiveUpdateCapsuleView(context);
        liveUpdateView.setAlpha(0f);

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
        for (int i = 0; i < outgoingDigitGhosts.length; i++) {
            TextView ghost = new TextView(context);
            ghost.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
            ghost.setIncludeFontPadding(false);
            ghost.setMaxLines(1);
            ghost.setPivotX(0f);
            ghost.setPivotY(0f);
            ghost.setClickable(false);
            ghost.setFocusable(false);
            ghost.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            ghost.setMinWidth(dp(12));
            ghost.setAlpha(0f);
            ghost.setVisibility(GONE);
            outgoingDigitGhosts[i] = ghost;
            addView(ghost, glyphLayoutParams());
        }
        addView(dateGroup, glyphLayoutParams());
        addView(weatherGroup, glyphLayoutParams());
        addView(contextualGroup, glyphLayoutParams());
        addView(notificationIconRow, glyphLayoutParams());
        addView(mediaGroup, glyphLayoutParams());
        addView(liveUpdateView, glyphLayoutParams());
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
                if (PixelDndIconPolicy.ACTION_INTERRUPTION_FILTER_CHANGED.equals(action)) {
                    refreshDndIcon(true);
                    return;
                }
                if (PixelNextAlarmPolicy.ACTION_NEXT_ALARM_CLOCK_CHANGED.equals(action)) {
                    refreshNextAlarm(true);
                    return;
                }
                if (PixelClockTimeTickPolicy.acceptsAction(action)) {
                    if (PixelClockTimeTickPolicy.invalidatesClockFormat(action)) {
                        lastClockState = null;
                    }
                    onTimeTick("broadcast:" + action);
                }
            }
        };
        onTimeTick();
        setMediaData("", "", null);
        refreshStyleFromSettings("constructor");
        updateMonetColor();
        updateAccessibilitySemantics();
        scheduleApplyTargets(false);
    }

    /** Applies the canonical scene/content state through the host's sole target path. */
    void present(PixelClockPresentationModel next, boolean animate, String source) {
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
        PixelClockPresentationModel previous = presentation;
        boolean animatedSmallAodEntry = previous != null
                && !previous.dozing()
                && next.dozing()
                && next.visualScene() == PixelClockPresentationModel.Scene.SMALL
                && SystemAnimationScalePolicy.shouldAnimate(animate);
        boolean exitingAod = previous != null && previous.dozing() && !next.dozing();
        boolean aodContentCurrentlyVisible = mediaGroup.getAlpha() > 0.01f
                || notificationIconRow.getAlpha() > 0.01f;
        boolean contextualCurrentlyVisible =
                ContextualAtAGlancePresentation.displayed(contextualGroup).isVisible()
                        && contextualGroup.getVisibility() == VISIBLE
                        && contextualGroup.getAlpha() > 0.01f;
        if (exitingAod && SystemAnimationScalePolicy.shouldAnimate(animate)) {
            cancelAodEntryContextualFadeOut();
            aodExitAnimationDeadlineUptimeMillis = SystemClock.uptimeMillis()
                    + TARGET_TRANSITION_MS;
            if (aodContentCurrentlyVisible && !contextualCurrentlyVisible) {
                beginAodExitContextualDeferral();
            } else if (aodContentCurrentlyVisible && contextualCurrentlyVisible) {
                ContextualAtAGlanceCard currentContextual =
                        ContextualAtAGlancePresentation.displayed(contextualGroup);
                float contextualBottom = contextualTargetTopPx + stableContextualHeightPx(
                        currentContextual, contextualGroup.getMeasuredHeight());
                if (mediaGroup.getAlpha() > 0.01f
                        && mediaGroup.getTranslationY() < contextualBottom) {
                    mediaGroup.animate().cancel();
                    mediaGroup.setAlpha(0f);
                }
                if (notificationIconRow.getAlpha() > 0.01f
                        && notificationIconRow.getTranslationY() < contextualBottom) {
                    notificationIconRow.animate().cancel();
                    notificationIconRow.setAlpha(0f);
                }
            }
        } else if (next.dozing()) {
            aodExitAnimationDeadlineUptimeMillis = 0L;
            cancelAodExitContextualDeferral();
        } else if (exitingAod) {
            cancelAodEntryContextualFadeOut();
            cancelAodExitContextualDeferral();
            if (aodContentCurrentlyVisible) {
                mediaGroup.animate().cancel();
                mediaGroup.setAlpha(0f);
                notificationIconRow.animate().cancel();
                notificationIconRow.setAlpha(0f);
            }
        }
        cancelAodEntryTransaction();
        if (!next.dozing() || !next.partialAod()) {
            cancelLiveAodCrossfade();
        }
        if (!next.dozing() || next.visualScene() != PixelClockPresentationModel.Scene.SMALL) {
            cancelSmallAodContextualTransition();
        }
        if (animatedSmallAodEntry && !contextualCurrentlyVisible) {
            beginSmallAodContextualTransition();
        }
        presentation = next;
        // Geometry priming must consume the same burn-in owner/value as the target transaction.
        // Resolving it after contextual pixels were prepared allowed a second X/Y write.
        updateBurnInForPresentation();
        boolean smoothSleepContextualSwap = previous != null && !previous.dozing()
                && next.dozing() && SystemAnimationScalePolicy.shouldAnimate(animate)
                && contextualCurrentlyVisible;
        refreshContextualFromExistingAdapters(
                diagnosticSource + "#presentation", smoothSleepContextualSwap);
        applyDataForContent(next.content());
        applyClockColors(animate);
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
    void prearmNonLockscreenAodEntry(PixelClockPresentationModel next, String source) {
        if (next == null || !next.dozing()) {
            return;
        }
        diagnosticSource = source == null ? "prearm-non-lockscreen-aod" : source;
        cancelAodEntryTransaction();
        cancelPendingLiveAodRetarget(true);
        cancelLiveAodCrossfade();
        cancelScheduledTargetApply();
        cancelRunningPropertyAnimations();
        PixelClockPresentationModel.AodContent entryContent = normalizeContent(next.content());
        presentation = new PixelClockPresentationModel(next.requestedScene(), false, false,
                entryContent);
        refreshContextualFromExistingAdapters(diagnosticSource + "#prearm", false, true);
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
    void prearmNonLockscreenAodFinalEntry(PixelClockPresentationModel next, String source) {
        if (next == null || !next.dozing()) {
            return;
        }
        diagnosticSource = source == null ? "prearm-non-lockscreen-aod-final" : source;
        cancelAodEntryTransaction();
        cancelPendingLiveAodRetarget(true);
        cancelLiveAodCrossfade();
        cancelScheduledTargetApply();
        cancelRunningPropertyAnimations();
        PixelClockPresentationModel.AodContent entryContent = normalizeContent(next.content());
        presentation = new PixelClockPresentationModel(next.requestedScene(), true,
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
    void preloadLockscreenReturn(PixelClockPresentationModel next, String source) {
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
        if (morphRuntime != null) {
            morphRuntime.cancelSharedGroupAnimation();
        }
        for (TextView digit : largeSet.digits) {
            if (digit instanceof PixelClockMorphingGlyphView) {
                ((PixelClockMorphingGlyphView) digit).resetMorphStyleTarget();
            }
        }
        if (largeSet.colon instanceof PixelClockMorphingGlyphView) {
            ((PixelClockMorphingGlyphView) largeSet.colon).resetMorphStyleTarget();
        }
        PixelClockPresentationModel.AodContent content = normalizeContent(next.content());
        presentation = new PixelClockPresentationModel(next.requestedScene(), false, false, content);
        refreshContextualFromExistingAdapters(diagnosticSource + "#preload", false);
        applyDataForContent(content);
        updateBurnInForPresentation();
        applyClockColors();
        applyTargets(false, 0L);
    }

    /** Begins an AOD entry with one deferred finalization frame. */
    void beginAodEntry(PixelClockPresentationModel next, boolean animate, String source) {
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
        PixelClockPresentationModel.AodContent entryContent = normalizeContent(next.content());
        presentation = new PixelClockPresentationModel(next.requestedScene(), false, false,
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
            boolean hadVisibleLockscreenContextual =
                    ContextualAtAGlancePresentation.displayed(contextualGroup).isVisible()
                            && contextualGroup.getVisibility() == VISIBLE
                            && contextualGroup.getAlpha() > 0.01f;
            presentation = new PixelClockPresentationModel(next.requestedScene(), true,
                    next.partialAod(), entryContent);
            refreshContextualFromExistingAdapters(diagnosticSource + "#entry-aod-frame",
                    finalAnimate && hadVisibleLockscreenContextual);
            aodData = dataForContent(entryContent);
            updateBurnInForPresentation();
            applyClockColors();
            applyTargets(finalAnimate, finalAnimate ? TARGET_TRANSITION_MS : 0L);
            finishAodEntryRunnable = () -> finishAodEntry(token);
            postDelayed(finishAodEntryRunnable,
                    finalAnimate ? SystemAnimationScalePolicy.scaledNonAnimatorDelayMillis(
                            PixelClockAodTransitionPolicy.ENTRY_ANIMATION_DURATION_MS) : 0L);
        };
        postOnAnimation(beginAodFrameRunnable);
    }

    /** Package seam retained for controllers that already have the pieces of the state. */
    void beginAodEntry(PixelClockPresentationModel.Scene scene, boolean partialAod,
            PixelClockPresentationModel.AodContent content, boolean animate, String source) {
        beginAodEntry(new PixelClockPresentationModel(scene, true, partialAod, content), animate,
                source);
    }

    void setAodContent(PixelClockPresentationModel.AodContent content, boolean animate) {
        diagnosticSource = "set-aod-content";
        PixelClockPresentationModel.AodContent normalized = normalizeContent(content);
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
        // setAodContent returns immediately for equal semantic content. The visual
        // payload (icons/media text) is already refreshed through the data-only adapter, so
        // replaying the same target here would only restart the 550 ms clock morph.
        if (PixelClockAodTransitionPolicy.sameContent(presentation.content(), normalized)) {
            aodData = dataForContent(normalized);
            return;
        }
        if (!presentation.partialAod()) {
            presentation = new PixelClockPresentationModel(presentation.requestedScene(), true,
                    false, normalized);
            aodData = dataForContent(normalized);
            applyClockColors();
            scheduleApplyTargets(animate);
            return;
        }
        setLiveAodContent(normalized, animate, "set-aod-content");
    }

    /** Updates partial-AOD content with generation-guarded 150ms out / 200ms in retargeting. */
    void setLiveAodContent(PixelClockPresentationModel.AodContent content, boolean animate,
            String source) {
        diagnosticSource = source == null ? "live-aod-content" : source;
        animate = SystemAnimationScalePolicy.shouldAnimate(animate);
        PixelClockPresentationModel.AodContent normalized = normalizeContent(content);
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

    private void deferAodContent(PixelClockPresentationModel.AodContent content) {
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
        PixelClockPresentationModel.AodContent deferred = deferredAodContent;
        AodData deferredData = deferredAodData;
        deferredAodContent = null;
        deferredAodData = null;
        if (deferred == null
                || PixelClockAodTransitionPolicy.sameContent(deferred, presentation.content())) {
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
        presentation = new PixelClockPresentationModel(presentation.requestedScene(), true,
                presentation.partialAod(), deferred);
        aodData = deferredData != null ? deferredData : dataForContent(deferred);
        updateBurnInForPresentation();
        applyClockColors();
        applyTargets(false, 0L);
        revealDeferredSmallContextualAfterEntry();
    }

    private void scheduleLiveAodRetarget(final PixelClockPresentationModel.AodContent content,
            final boolean animate) {
        cancelPendingLiveAodRetarget(true);
        // setLiveAodContent cancels the current property target set
        // before staging a new pre-draw transaction. Without this, semantic refreshes can leave a
        // previous 550 ms target animator alive while the next target set is installed.
        cancelRunningPropertyAnimations();
        final long token = liveAodTransitionGeneration.begin();
        liveAodRetargetPending = true;
        presentation = new PixelClockPresentationModel(PixelClockPresentationModel.Scene.LARGE,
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
                        if (PixelClockHostView.this.pendingLivePreDrawListener == this) {
                            PixelClockHostView.this.pendingLivePreDrawListener = null;
                        }
                        liveAodRetargetPending = false;
                        if (!PixelClockAodTransitionPolicy.acceptsLivePreDraw(token,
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

    private void startLiveAodCrossfade(PixelClockPresentationModel.AodContent content) {
        cancelPendingLiveAodRetarget(false);
        cancelRunningPropertyAnimations();
        if (!SystemAnimationScalePolicy.animationsEnabled()) {
            cancelLiveAodCrossfade();
            presentation = new PixelClockPresentationModel(PixelClockPresentationModel.Scene.LARGE,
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
        PixelClockPresentationModel.AodContent next = deferredLiveAodContent;
        deferredLiveAodContent = null;
        if (next == null) {
            next = PixelClockPresentationModel.AodContent.none();
        }
        presentation = new PixelClockPresentationModel(PixelClockPresentationModel.Scene.LARGE,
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
        PixelClockPresentationModel.AodContent deferred = deferredLiveAodContent;
        deferredLiveAodContent = null;
        if (deferred != null
                && !PixelClockAodTransitionPolicy.sameContent(deferred, presentation.content())) {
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
            PixelClockTimeTickPolicy.ClockState current =
                    new PixelClockTimeTickPolicy.ClockState(nowMillis, zone, locale, is24Hour);
            if (!PixelClockTimeTickPolicy.shouldRefresh(lastClockState, current)) {
                return false;
            }
            PixelClockTimeTickPolicy.ClockState previous = lastClockState;
            // Calendar caches its timezone at construction; TIMEZONE_CHANGED must replace it.
            calendar.setTimeZone(zone);
            calendar.setTimeInMillis(nowMillis);
            int hour = calendar.get(is24Hour ? Calendar.HOUR_OF_DAY : Calendar.HOUR);
            if (!is24Hour && hour == 0) {
                hour = 12;
            }
            int minuteOfHour = calendar.get(Calendar.MINUTE);
            String previousTimeText = timeText;
            timeText = SystemPresentationLocalePolicy.formatFourDigitTime(
                    locale, hour, minuteOfHour);
            for (GlyphSet glyphSet : glyphSets) {
                for (int i = 0; i < glyphSet.digits.length; i++) {
                    glyphSet.digits[i].setText(String.valueOf(timeText.charAt(i)));
                }
            }
            // Commit only after all clock digits were updated, so a failed update can retry.
            lastClockState = current;
            boolean animateDigitTransition = PixelClockDigitTransitionPolicy
                    .shouldAnimateDigitTransition(
                            presentation.dozing(),
                            isShown() && getVisibility() == VISIBLE && getAlpha() > 0.5f,
                            isTransitionActive(),
                            fidgetInProgress,
                            chargeAnimationInProgress,
                            SystemAnimationScalePolicy.shouldAnimate(true),
                            previousTimeText,
                            timeText);
            if (animateDigitTransition) {
                pendingDigitTickAnimation = true;
                pendingDigitTickPreviousTime = previousTimeText;
                if (getWidth() > 0 && getHeight() > 0) {
                    applyTargets(false, 0L);
                }
            }
            invalidate();
            try {
                refreshInformationFromExistingAdapters("time-tick:" + source);
                refreshBatteryText();
                if (presentation.dozing() && !manualBurnIn) {
                    updateBurnInForPresentation();
                }
                updateAccessibilitySemantics();
                scheduleApplyTargets(false);
            } catch (Throwable t) {
                // Optional weather/calendar data must not prevent the primary clock update.
                PixelAodLog.e("Pixel clock ancillary refresh failed source=" + source, t);
            }
            if (previous != null && current.minute - previous.minute > 1L
                    && presentation.dozing() && isShown()) {
                // A recovery marker, not proof of a frozen display: pocket sleep can also skip
                // minutes. Keep only this rare diagnostic when verbose logging is disabled.
                PixelAodLog.i("Pixel clock gap recovered source=" + source
                        + " missedMinutes=" + (current.minute - previous.minute - 1L));
            }
            PixelAodLog.log("pixel-clock-time", () ->
                    "Pixel clock time refreshed source=" + source
                            + " minute=" + current.minute
                            + " minuteDelta=" + (previous == null ? 0L
                                    : current.minute - previous.minute)
                            + " dozing=" + presentation.dozing()
                            + " shown=" + isShown());
            return true;
        } catch (Throwable t) {
            PixelAodLog.e("Pixel clock time refresh failed source=" + source, t);
            return false;
        } finally {
            refreshingClockTime = false;
        }
    }

    void setInformation(CharSequence date, CharSequence week, CharSequence weather,
            Drawable weatherIcon) {
        String nextDate = date == null ? "" : date.toString();
        String nextWeek = week == null ? "" : week.toString();
        String nextWeather = weather == null ? "" : weather.toString();
        boolean nextHasIcon = weatherIcon != null;
        Drawable.ConstantState nextIconState = weatherIcon != null
                ? weatherIcon.getConstantState() : null;
        boolean sameIcon = nextHasIcon == lastInfoHasWeatherIcon
                && (!nextHasIcon || (nextIconState != null
                        && nextIconState == lastInfoWeatherIconState));
        if (sameIcon
                && TextUtils.equals(nextDate, lastInfoDate)
                && TextUtils.equals(nextWeek, lastInfoWeek)
                && TextUtils.equals(nextWeather, lastInfoWeather)) {
            return;
        }
        lastInfoDate = nextDate;
        lastInfoWeek = nextWeek;
        lastInfoWeather = nextWeather;
        lastInfoHasWeatherIcon = nextHasIcon;
        lastInfoWeatherIconState = nextIconState;
        dateView.setText(nextDate);
        weekView.setText(nextWeek);
        weatherView.setText(nextWeather);
        // Pixel owns a dedicated 22 dp weather icon slot. Do not reserve that slot when there is
        // no icon, and do not also attach the icon as a TextView compound drawable; either would
        // shift the painted current-weather row relative to the date column.
        Drawable resolvedWeatherIcon = weatherIcon;
        if (weatherIcon != null && nextIconState != null) {
            resolvedWeatherIcon = nextIconState.newDrawable(getResources()).mutate();
        }
        weatherIconView.setImageDrawable(resolvedWeatherIcon);
        weatherIconView.setVisibility(resolvedWeatherIcon == null ? GONE : VISIBLE);
        weatherView.setCompoundDrawablesRelative(null, null, null, null);
        weatherView.setCompoundDrawablePadding(0);
        dateView.setVisibility(TextUtils.isEmpty(nextDate) ? GONE : VISIBLE);
        weekView.setVisibility(TextUtils.isEmpty(nextWeek) ? GONE : VISIBLE);
        weatherView.setVisibility(TextUtils.isEmpty(nextWeather) ? GONE : VISIBLE);
        updateAlarmIconLeadingGap();
        dateGroup.requestLayout();
        weatherGroup.requestLayout();
        updateAccessibilitySemantics();
        scheduleApplyTargets(false);
    }

    /** Refreshes only the existing semantic data; this host remains the sole visual owner. */
    void refreshInformationFromExistingAdapters(String source) {
        refreshInformationFromExistingAdapters(source, true);
    }

    void refreshInformationFromExistingAdapters(String source, boolean refreshContextual) {
        PixelAodClockView.WeatherSnapshot weather =
                PixelAodContentState.currentFreshWeather(getContext());
        boolean compact = presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL;
        PixelAodRenderModel renderModel = presentation.dozing()
                ? PixelAodRenderModel.forAod(getContext(), compact, weather, "", false)
                : PixelAodRenderModel.forLockscreen(getContext(), compact, weather);
        PixelClockInformationPolicy.Data data = PixelClockInformationPolicy.from(renderModel);
        Drawable weatherIcon = PixelAodContentState.resolveWeatherIconDrawable(
                getContext(), weather, Color.WHITE);
        refreshDndIcon(false);
        refreshNextAlarm(false);
        if (presentation.dozing()) {
            setLiveUpdate(PixelAodContentState.currentPixelLiveUpdate(getContext()));
        }
        setInformation(data.dateText, "", data.weatherText, weatherIcon);
        if (refreshContextual) {
            refreshContextualFromExistingAdapters(
                    (source == null ? "information-refresh" : source) + "#contextual",
                    isShown() && getVisibility() == VISIBLE && getAlpha() > 0.01f);
        }
        PixelAodLog.log("Pixel host information data rendererMode=PRIMARY"
                + " datePresent=" + !data.dateText.isEmpty()
                + " weatherPresent=" + !data.weatherText.isEmpty()
                + " source=" + (source == null ? "information-refresh" : source));
    }

    private void refreshContextualFromExistingAdapters(String source, boolean animate) {
        refreshContextualFromExistingAdapters(source, animate, false);
    }

    private void refreshContextualFromExistingAdapters(String source, boolean animate,
            boolean forceDozingCard) {
        boolean surfaceVisible = getVisibility() == VISIBLE && isShown() && getAlpha() > 0.01f;
        boolean effectiveDozing = presentation.dozing() || aodEntryInProgress || forceDozingCard;
        ContextualAtAGlanceCard card = ContextualAtAGlanceCard.none();
        if (PixelClockContextualLayoutPolicy.contextualSurfaceEnabled(
                presentation.dozing(), presentation.visualScene())) {
            boolean allowWeatherForecast = !effectiveDozing;
            ContextualAtAGlanceSelector.Selection selection =
                    PixelAodContentState.selectContextualCard(
                            getContext(), surfaceVisible, true, allowWeatherForecast,
                            source == null ? "pixel-contextual" : source);
            card = selection != null ? selection.card : ContextualAtAGlanceCard.none();
            PixelAodContentState.maybeRequestForecastSnapshot(
                    getContext(), surfaceVisible && allowWeatherForecast, card,
                    source == null ? "pixel-contextual" : source);
        }
        int textSizeDp = contextualTextSizeDp(card);
        float subtitleTextSizeDp = contextualSubtitleTextSizeDp(card);
        int infoWeight = contextualInfoWeight(card);
        int contextualAccent = PixelClockVisualStylePolicy.contextualAccentColor(
                presentation.visualScene(), presentation.dozing(), monetColor, aodMonetColor,
                isClassicClockStyle());
        ContextualAtAGlanceCard previouslyDisplayed =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        if (presentation.dozing() && !card.isVisible() && animate
                && previouslyDisplayed.isVisible()
                && contextualGroup.getVisibility() == VISIBLE
                && contextualGroup.getAlpha() > 0.01f
                && SystemAnimationScalePolicy.shouldAnimate(true)) {
            beginAodEntryContextualFadeOut(source == null ? "pixel-contextual" : source);
            updateAccessibilitySemantics();
            return;
        }
        if (!presentation.dozing() || card.isVisible()) {
            cancelAodEntryContextualFadeOut();
        } else if (aodEntryContextualFadeOutActive) {
            // Let the in-flight sleep dissolve finish cleanly instead of snapping to GONE.
            return;
        }
        boolean sameKindSwap = previouslyDisplayed.isVisible() && card.isVisible()
                && previouslyDisplayed.kind == card.kind;
        boolean deferSmallEntryReveal = !sameKindSwap
                && PixelClockContextualLayoutPolicy.deferSmallAodContextualReveal(
                        aodEntryInProgress || smallAodContextualTransitionInProgress,
                        presentation.dozing(),
                        presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL,
                        card.isVisible());
        boolean animateContextual = animate && surfaceVisible
                && !deferSmallEntryReveal
                && !aodExitContextualDeferralActive
                && !sameKindSwap;
        boolean changed = ContextualAtAGlancePresentation.apply(
                getContext(), contextualGroup, contextualTitleView, contextualSubtitleRow,
                contextualIconView, contextualView, card,
                contextualAccent, contextualAccent, textSizeDp, dpFloat(subtitleTextSizeDp),
                dpFloat(19f), 500, infoWeight, dp(5),
                animateContextual,
                this::onContextualDisplayedContentChanged,
                source == null ? "pixel-contextual" : source);
        if (changed || contextualColorAnimator == null || !contextualColorAnimator.isRunning()) {
            ContextualAtAGlancePresentation.restyleDisplayed(
                    contextualGroup, contextualTitleView, contextualIconView, contextualView,
                    contextualAccent, contextualAccent);
            appliedContextualAccentColor = contextualAccent;
        }
        ContextualAtAGlanceCard displayedCard =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        applyContextualIconGeometry(displayedCard);
        boolean metricsChanged = false;
        if (!changed && displayedCard.isVisible()) {
            float targetTextSizePx = dpFloat(contextualSubtitleTextSizeDp(displayedCard));
            if (Math.abs(contextualView.getTextSize() - targetTextSizePx) >= 0.5f) {
                contextualView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                        targetTextSizePx);
                PixelAodTypography.applySharedClockTypeface(contextualView, getContext(),
                        contextualInfoWeight(displayedCard));
                metricsChanged = true;
            }
        }
        if (!presentation.dozing()) {
            lastLockscreenContextualCard = displayedCard;
            if (displayedCard.isVisible()) {
                lastLockscreenContextualHeightPx = stableContextualHeightPx(
                        displayedCard, measureContextualHeightPx(displayedCard));
            } else {
                lastLockscreenContextualHeightPx = 0;
            }
        }
        if (displayedCard.isVisible()) {
            float contentAlpha = PixelClockVisualStylePolicy.contextualContentAlpha(true);
            contextualTitleView.setAlpha(contentAlpha);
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
        } else if (aodExitContextualDeferralActive && !presentation.dozing()
                && displayedCard.isVisible()) {
            // Hold lockscreen-only contextual card (e.g. tomorrow's weather forecast) invisible
            // while AOD media/notification icons finish their quick fade-out so they never overlap.
            contextualGroup.animate().cancel();
            contextualGroup.setVisibility(VISIBLE);
            contextualGroup.setAlpha(0f);
            scheduleAodExitContextualReveal();
        } else if (!aodEntryInProgress && !smallAodContextualTransitionInProgress) {
            if (!presentation.dozing() && displayedCard.isVisible()
                    && mediaGroup.getAlpha() > 0.01f) {
                // Hard safety invariant: never allow AOD media pixels and lockscreen contextual
                // pixels to be visible on the same frame.
                mediaGroup.animate().cancel();
                mediaGroup.setAlpha(0f);
            }
            boolean wasDeferred = deferredSmallContextualReveal;
            deferredSmallContextualReveal = false;
            if (displayedCard.isVisible()
                    && (wasDeferred || (!presentation.dozing()
                    && contextualGroup.getAlpha() < 0.01f && !changed))) {
                contextualGroup.animate().cancel();
                contextualGroup.setVisibility(VISIBLE);
                contextualGroup.setAlpha(1f);
            }
        }
        if (changed || metricsChanged) {
            contextualGroup.requestLayout();
            // Lower rows use the snap-geometry contract, so re-evaluate them in the
            // same frame as the card change rather than exposing the previous notification Y.
            scheduleApplyTargets(false);
            if (!presentation.dozing()) {
                LockscreenStackPositionController.requestRefresh("contextual-card-changed");
            }
        }
        updateAccessibilitySemantics();
    }

    private void beginAodExitContextualDeferral() {
        cancelAodExitContextualDeferral();
        aodExitContextualDeferralActive = true;
        contextualGroup.animate().cancel();
        contextualGroup.setAlpha(0f);
    }

    private void scheduleAodExitContextualReveal() {
        if (!aodExitContextualDeferralActive) {
            return;
        }
        if (revealAodExitContextualRunnable != null) {
            removeCallbacks(revealAodExitContextualRunnable);
        }
        revealAodExitContextualRunnable = () -> {
            revealAodExitContextualRunnable = null;
            if (!aodExitContextualDeferralActive) {
                return;
            }
            aodExitContextualDeferralActive = false;
            if (presentation.dozing()) {
                return;
            }
            // Guarantee AOD media/notification rows are completely invisible before revealing.
            if (mediaGroup.getAlpha() > 0.01f) {
                mediaGroup.animate().cancel();
                mediaGroup.setAlpha(0f);
            }
            if (notificationIconRow.getAlpha() > 0.01f) {
                notificationIconRow.animate().cancel();
                notificationIconRow.setAlpha(0f);
            }
            ContextualAtAGlanceCard displayed =
                    ContextualAtAGlancePresentation.displayed(contextualGroup);
            if (!displayed.isVisible()) {
                return;
            }
            primeContextualGeometryTarget(displayed);
            contextualGroup.animate().cancel();
            contextualGroup.setVisibility(VISIBLE);
            if (SystemAnimationScalePolicy.shouldAnimate(true)) {
                contextualGroup.animate().alpha(1f)
                        .setDuration(AOD_EXIT_CONTEXTUAL_FADE_IN_MS)
                        .setInterpolator(motionInterpolator)
                        .start();
            } else {
                contextualGroup.setAlpha(1f);
            }
        };
        postDelayed(revealAodExitContextualRunnable,
                SystemAnimationScalePolicy.scaledNonAnimatorDelayMillis(
                        AOD_EXIT_CONTEXTUAL_REVEAL_DELAY_MS));
    }

    private void cancelAodExitContextualDeferral() {
        aodExitContextualDeferralActive = false;
        if (revealAodExitContextualRunnable != null) {
            removeCallbacks(revealAodExitContextualRunnable);
            revealAodExitContextualRunnable = null;
        }
    }

    private void beginAodEntryContextualFadeOut(String source) {
        cancelAodEntryContextualFadeOut();
        aodEntryContextualFadeOutActive = true;
        contextualGroup.animate().cancel();
        contextualGroup.setVisibility(VISIBLE);
        contextualGroup.animate()
                .alpha(0f)
                .setDuration(AOD_ENTRY_CONTEXTUAL_FADE_OUT_MS)
                .setInterpolator(motionInterpolator)
                .start();
        finishAodEntryContextualFadeOutRunnable = () -> {
            finishAodEntryContextualFadeOutRunnable = null;
            if (!aodEntryContextualFadeOutActive) {
                return;
            }
            aodEntryContextualFadeOutActive = false;
            if (!presentation.dozing()) {
                return;
            }
            ContextualAtAGlancePresentation.apply(
                    getContext(), contextualGroup, contextualTitleView, contextualSubtitleRow,
                    contextualIconView, contextualView, ContextualAtAGlanceCard.none(),
                    Color.WHITE, Color.WHITE,
                    PixelAodVisualStyle.COMPACT_INFO_TEXT_DP,
                    dpFloat(PixelAodVisualStyle.COMPACT_INFO_TEXT_DP),
                    dpFloat(19f), 500, contextualInfoWeight(ContextualAtAGlanceCard.none()), dp(5),
                    false, this::onContextualDisplayedContentChanged,
                    source + "#aod-fade-complete");
            updateAccessibilitySemantics();
        };
        postDelayed(finishAodEntryContextualFadeOutRunnable,
                SystemAnimationScalePolicy.scaledNonAnimatorDelayMillis(
                        AOD_ENTRY_CONTEXTUAL_FADE_OUT_MS + 16L));
    }

    private void cancelAodEntryContextualFadeOut() {
        aodEntryContextualFadeOutActive = false;
        if (finishAodEntryContextualFadeOutRunnable != null) {
            removeCallbacks(finishAodEntryContextualFadeOutRunnable);
            finishAodEntryContextualFadeOutRunnable = null;
        }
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
        if (!presentation.dozing()) {
            lastLockscreenContextualCard = displayedCard;
            if (displayedCard.isVisible() && contextualGroup.getMeasuredHeight() > 0) {
                lastLockscreenContextualHeightPx = contextualGroup.getMeasuredHeight();
            } else if (!displayedCard.isVisible()) {
                lastLockscreenContextualHeightPx = 0;
            }
        }
        if (!presentation.dozing()
                || presentation.visualScene() != PixelClockPresentationModel.Scene.SMALL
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
        if (!presentation.dozing()) {
            lastLockscreenContextualCard = displayedCard;
            if (displayedCard.isVisible()) {
                lastLockscreenContextualHeightPx = stableContextualHeightPx(
                        displayedCard, measureContextualHeightPx(displayedCard));
            } else {
                lastLockscreenContextualHeightPx = 0;
            }
        }
        stableLargeForecastContentWidthPx = Float.NaN;
        updateStableLargeForecastCard(displayedCard);
        primeContextualGeometryTarget(displayedCard);
        contextualGroup.requestLayout();
        if (!presentation.dozing() || !isTransitionActive()) {
            scheduleApplyTargets(false);
        }
        if (!presentation.dozing()) {
            LockscreenStackPositionController.requestRefresh("contextual-displayed-changed");
        }
    }

    /**
     * Commits contextual geometry after freshly prepared pixels exist but before the row becomes
     * visible. Large needs its forecast-centering X; Small needs both its AOD leading edge and
     * final stack Y so a NONE -> forecast update cannot expose the previous lockscreen anchor for
     * one frame. The normal posted target pass still owns complete geometry for the full host.
     */
    private static boolean isLargeCenteredContextualCard(ContextualAtAGlanceCard card) {
        return card != null && card.isVisible()
                && (card.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST
                        || card.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT
                        || card.hasSubtitle());
    }

    private void primeContextualGeometryTarget(ContextualAtAGlanceCard displayedCard) {
        if (displayedCard == null || !displayedCard.isVisible()
                || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        applyContextualGravity(displayedCard);
        if (presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE) {
            boolean displayedCentered = isLargeCenteredContextualCard(displayedCard);
            float defaultContextualX = PresentationLayoutDirectionPolicy.startAlignedX(
                    getWidth(), contextualGroup.getMeasuredWidth(),
                    dp(PixelAodVisualStyle.EDGE_DP), isRtl());
            float contextualX =
                    PixelClockContextualLayoutPolicy.largeContextualStartForDisplayedCard(
                            getWidth(), contextualVisibleContentWidthPx(), defaultContextualX,
                            displayedCentered);
            float targetX = contextualX + (presentation.dozing() ? burnInX : 0f);
            if (contextualTranslationXAnimator != null) {
                contextualTranslationXAnimator.cancel();
                contextualTranslationXAnimator = null;
            }
            if (Math.abs(contextualGroup.getTranslationX() - targetX) >= 0.5f) {
                contextualGroup.setTranslationX(targetX);
            }
            PixelClockGeometryPolicy.SurfaceTarget surface = currentSurfaceTarget();
            if (surface != null) {
                float dozingScale = presentation.dozing() ? surface.scale : 1f;
                float centeredGap = ((1f - dozingScale)
                        * (getWidth() * surface.baseWidthRatio * 1.82f) / 2f)
                        + getHeight() * surface.topRatio;
                float widgetShiftUp = resolveLockscreenWidgetShiftUpPx(surface);
                float dateY = getWidth() * surface.baseWidthRatio * largeInfoWidthMultiplier()
                        * dozingScale + centeredGap - widgetShiftUp;
                float contextualGapPx = (displayedCard.hasSubtitle()
                        || displayedCard.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT)
                        ? dp(PixelFlashlightSmartspacePolicy.LARGE_INFO_GAP_DP)
                        : dp(PixelAodVisualStyle.LARGE_INFO_ROW_GAP_DP);
                float contextualY = PixelClockContextualLayoutPolicy.contextualTop(
                        dateY, dateGroup.getMeasuredHeight(), hasVisibleWeatherGroupRow(),
                        dateY, weatherGroup.getMeasuredHeight(), contextualGapPx);
                contextualTargetTopPx = contextualY + (presentation.dozing() ? burnInY : 0f);
                if (contextualTranslationYAnimator != null) {
                    contextualTranslationYAnimator.cancel();
                    contextualTranslationYAnimator = null;
                }
                if (Math.abs(contextualGroup.getTranslationY() - contextualTargetTopPx) >= 0.5f) {
                    contextualGroup.setTranslationY(contextualTargetTopPx);
                }
            }
            return;
        }
        if (presentation.visualScene() != PixelClockPresentationModel.Scene.SMALL) {
            return;
        }
        PixelClockGeometryPolicy.SurfaceTarget surface = currentSurfaceTarget();
        GlyphSet clockSet = metricGlyphSet();
        float compactLiftPx = presentation.dozing()
                ? 0f
                : resolveCompactLockscreenNotificationLiftPx(
                        clockSet != null ? clockSet : compactSet, surface, false);
        float top = getHeight() * compactInfoYRatio() + dp(compactInfoYOffsetDp());
        if (presentation.dozing()) {
            top += compactAodVerticalOffsetPx();
        } else {
            top += compactLiftPx;
        }
        boolean reserveWeatherSlot =
                PixelClockContextualLayoutPolicy.reserveSmallAodWeatherSlot(
                        presentation.dozing(), true);
        int dateHeight = stableCompactDateRowHeightPx();
        int weatherHeight = stableCompactWeatherRowHeightPx(reserveWeatherSlot);
        boolean weatherVisible = reserveWeatherSlot || hasVisibleWeatherGroupRow();
        float weatherY = top + dateHeight
                + dp(PixelClockGeometryPolicy.DATE_WEATHER_GAP_DP);
        float contextualY = PixelClockContextualLayoutPolicy.contextualTop(
                top, dateHeight, weatherVisible, weatherY, weatherHeight,
                compactInfoToContextualGapPx(displayedCard));
        float compactClockBottomPx = 0f;
        if (lastCompactClockVisualBottomPx > 0f
                && lastCompactClockVisualBottomDozing == presentation.dozing()
                && Math.abs(lastCompactClockVisualBottomLiftPx - compactLiftPx) < 0.5f) {
            compactClockBottomPx = lastCompactClockVisualBottomPx;
        } else if (surface != null && clockSet != null) {
            float clockTopPx = getHeight() * surface.topRatio + dp(surface.topDp);
            if (presentation.dozing()) {
                clockTopPx += compactAodVerticalOffsetPx();
            } else {
                clockTopPx += compactLiftPx;
            }
            float digitHeightPx = maxCompactDigitVisualHeightPx(clockSet) * surface.scale;
            if (digitHeightPx <= 0f) {
                digitHeightPx = dp(60f);
            }
            compactClockBottomPx = clockTopPx + digitHeightPx;
        }
        if (compactClockBottomPx > 0f) {
            contextualY = Math.max(contextualY,
                    compactClockBottomPx + compactClockToContextualGapPx(displayedCard));
        }
        float contextualX = PresentationLayoutDirectionPolicy.startAlignedX(
                getWidth(), contextualGroup.getMeasuredWidth(),
                dp(PixelClockGeometryPolicy.PARTIAL_CONTENT_X_DP), isRtl());
        float xOffset = presentation.dozing() ? burnInX : 0f;
        float yOffset = presentation.dozing() ? burnInY : 0f;
        contextualTargetTopPx = contextualY + yOffset;
        float targetX = contextualX + xOffset;
        if (contextualTranslationXAnimator != null) {
            contextualTranslationXAnimator.cancel();
            contextualTranslationXAnimator = null;
        }
        if (Math.abs(contextualGroup.getTranslationX() - targetX) >= 0.5f) {
            contextualGroup.setTranslationX(targetX);
        }
        if (contextualTranslationYAnimator != null) {
            contextualTranslationYAnimator.cancel();
            contextualTranslationYAnimator = null;
        }
        if (Math.abs(contextualGroup.getTranslationY() - contextualTargetTopPx) >= 0.5f) {
            contextualGroup.setTranslationY(contextualTargetTopPx);
        }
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

    private boolean hasVisibleWeatherGroupRow() {
        return weatherView.getVisibility() == VISIBLE
                || weatherIconView.getVisibility() == VISIBLE
                || alarmView.getVisibility() == VISIBLE
                || alarmIconView.getVisibility() == VISIBLE;
    }

    private int stableCompactWeatherRowHeightPx(boolean reserveWeatherSlot) {
        int height = weatherView.getVisibility() == VISIBLE || reserveWeatherSlot
                ? Math.max(0, weatherView.getLineHeight()) : 0;
        if (alarmView.getVisibility() == VISIBLE) {
            height = Math.max(height, Math.max(0, alarmView.getLineHeight()));
        }
        if (weatherIconView.getVisibility() == VISIBLE) {
            ViewGroup.LayoutParams params = weatherIconView.getLayoutParams();
            if (params != null) {
                height = Math.max(height, Math.max(0, params.height));
            }
        }
        if (alarmIconView.getVisibility() == VISIBLE) {
            ViewGroup.LayoutParams params = alarmIconView.getLayoutParams();
            if (params != null) {
                height = Math.max(height, Math.max(0, params.height));
            }
        }
        if (reserveWeatherSlot) {
            height = Math.max(height, dp(PixelClockGeometryPolicy.WEATHER_ICON_SLOT_DP));
        }
        return height;
    }

    private void applyContextualIconGeometry(ContextualAtAGlanceCard displayedCard) {
        ContextualAtAGlanceCard safe = displayedCard != null
                ? displayedCard : ContextualAtAGlanceCard.none();
        if (safe.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT) {
            int iconDp = PixelFlashlightSmartspacePolicy.iconSizeDp(safe.hasSubtitle());
            int marginEndDp = PixelFlashlightSmartspacePolicy.iconEndMarginDp(safe.hasSubtitle());
            ContextualAtAGlanceCalendarIcon.applyGeometryPx(
                    contextualIconView, dp(iconDp), false);
            ViewGroup.LayoutParams rawParams = contextualIconView.getLayoutParams();
            if (rawParams instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) rawParams;
                int targetEnd = dp(marginEndDp);
                if (params.getMarginEnd() != targetEnd) {
                    params.setMarginEnd(targetEnd);
                    contextualIconView.setLayoutParams(params);
                }
            }
            return;
        }
        if (safe.hasSubtitle()) {
            ContextualAtAGlanceCalendarIcon.applyGeometryPx(
                    contextualIconView, dp(20), false);
            ViewGroup.LayoutParams rawParams = contextualIconView.getLayoutParams();
            if (rawParams instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) rawParams;
                int targetEnd = dp(7);
                if (params.getMarginEnd() != targetEnd) {
                    params.setMarginEnd(targetEnd);
                    contextualIconView.setLayoutParams(params);
                }
            }
            return;
        }
        boolean applicationIcon = safe.kind == ContextualAtAGlanceCard.Kind.CALENDAR_EVENT
                && ContextualAtAGlanceCalendarIcon.usesApplicationIcon(getContext());
        int iconDp = ContextualAtAGlanceCalendarIcon.iconSizeDp(
                contextualTextSizeDp(safe), applicationIcon);
        ContextualAtAGlanceCalendarIcon.applyGeometryPx(
                contextualIconView, dp(iconDp), applicationIcon);
        ViewGroup.LayoutParams rawParams = contextualIconView.getLayoutParams();
        if (rawParams instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) rawParams;
            int targetEnd = dp(PixelAodVisualStyle.CALENDAR_ICON_SPACING_DP);
            if (params.getMarginEnd() != targetEnd) {
                params.setMarginEnd(targetEnd);
                contextualIconView.setLayoutParams(params);
            }
        }
    }

    private void applyContextualGravity(ContextualAtAGlanceCard card) {
        boolean centerInLarge = presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE
                && card != null && card.isVisible()
                && (card.hasSubtitle() || card.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT);
        int horizontal = centerInLarge
                ? android.view.Gravity.CENTER_HORIZONTAL : android.view.Gravity.START;
        if (horizontal == lastContextualGravity) {
            return;
        }
        lastContextualGravity = horizontal;
        contextualGroup.setGravity(horizontal);
        contextualTitleView.setGravity(horizontal);
        contextualSubtitleRow.setGravity(android.view.Gravity.CENTER_VERTICAL | horizontal);
    }

    private int contextualTextSizeDp(ContextualAtAGlanceCard card) {
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT) {
            return PixelFlashlightSmartspacePolicy.textSizeDp(
                    card.hasSubtitle(), PixelAodVisualStyle.LARGE_INFO_TEXT_DP);
        }
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST) {
            return card.hasSubtitle() ? 16 : PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP;
        }
        return presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL
                ? PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP
                : PixelAodVisualStyle.LARGE_INFO_TEXT_DP;
    }

    private float contextualSubtitleTextSizeDp(ContextualAtAGlanceCard card) {
        if (card != null && card.hasSubtitle()) {
            return 15.5f;
        }
        return contextualTextSizeDp(card);
    }

    private float compactClockToContextualGapPx(ContextualAtAGlanceCard card) {
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT) {
            return dp(PixelFlashlightSmartspacePolicy.COMPACT_CLOCK_GAP_DP);
        }
        return dp(card != null && card.hasSubtitle()
                ? 28 : PixelAodVisualStyle.PIXEL_COMPACT_CLOCK_TO_EVENT_GAP_DP);
    }

    private float compactInfoToContextualGapPx(ContextualAtAGlanceCard card) {
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT) {
            return dp(PixelFlashlightSmartspacePolicy.COMPACT_INFO_GAP_DP);
        }
        return dp(card != null && card.hasSubtitle()
                ? 24 : PixelAodVisualStyle.PIXEL_COMPACT_INFO_TO_EVENT_GAP_DP);
    }

    private float contextualFallbackHeightPx(ContextualAtAGlanceCard card) {
        if (card != null && card.hasSubtitle()) {
            return dp(50);
        }
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT) {
            return dp(Math.max(contextualTextSizeDp(card),
                    PixelFlashlightSmartspacePolicy.AOD_ICON_SIZE_DP) + 5);
        }
        return dp(Math.max(
                contextualTextSizeDp(card),
                card != null && card.kind == ContextualAtAGlanceCard.Kind.CALENDAR_EVENT
                        && ContextualAtAGlanceCalendarIcon.usesApplicationIcon(getContext())
                        ? ContextualAtAGlanceCalendarIcon.APPLICATION_ICON_SIZE_DP : 0));
    }

    private int measureContextualHeightPx(ContextualAtAGlanceCard card) {
        if (card == null || !card.isVisible()) {
            return 0;
        }
        int measured = contextualGroup.getMeasuredHeight();
        if (measured > 0 && !contextualGroup.isLayoutRequested()) {
            return measured;
        }
        int hostWidth = getWidth();
        if (hostWidth <= 0) {
            return measured;
        }
        int maxRowWidth = Math.max(0, hostWidth - dp(64));
        if (maxRowWidth <= 0) {
            return measured;
        }
        try {
            contextualGroup.measure(
                    MeasureSpec.makeMeasureSpec(maxRowWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            return contextualGroup.getMeasuredHeight();
        } catch (Throwable ignored) {
            return measured;
        }
    }

    private int stableContextualHeightPx(ContextualAtAGlanceCard card, int measuredHeightPx) {
        int fallback = Math.round(contextualFallbackHeightPx(card));
        if (card != null && card.hasSubtitle()) {
            if (measuredHeightPx >= dp(34) && (fallback <= 0 || measuredHeightPx <= fallback * 2)) {
                return measuredHeightPx;
            }
            return fallback;
        }
        if (measuredHeightPx <= 0 || (fallback > 0 && measuredHeightPx > fallback * 2)) {
            return fallback;
        }
        return measuredHeightPx;
    }

    private int contextualInfoWeight(ContextualAtAGlanceCard card) {
        int base = presentation.dozing()
                ? PixelAodVisualStyle.Aod.INFO_WEIGHT
                : PixelAodVisualStyle.Lockscreen.INFO_WEIGHT;
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT
                && !card.hasSubtitle() && presentation.dozing()) {
            return PixelFlashlightSmartspacePolicy.AOD_INFO_WEIGHT;
        }
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST) {
            return Math.min(500,
                    base + PixelAodVisualStyle.Aod.WEATHER_FORECAST_WEIGHT_COMPENSATION);
        }
        return base;
    }

    void setNotificationIcons(List<? extends Drawable> icons) {
        List<Drawable> nextIcons = icons == null
                ? Collections.emptyList() : new ArrayList<>(icons);
        PixelClockNotificationOverflowPolicy.Style overflowStyle =
                PixelClockNotificationOverflowPolicy.Style.fromSetting(
                        PixelAodSettings.getString(getContext(),
                                PixelAodSettings.KEY_NOTIFICATION_OVERFLOW_STYLE,
                                PixelAodSettings.NOTIFICATION_OVERFLOW_STYLE_PLUS_COUNT));
        boolean classicStyle = isClassicClockStyle();
        int classicTint = classicStyle
                ? PixelAodTypography.resolveMaterialInfoColor(getContext()) : Color.WHITE;
        boolean coloredIcons = PixelAodSettings.getBoolean(getContext(),
                PixelAodSettings.KEY_COLORED_NOTIFICATION_ICONS, false);
        if (notificationIconsBound
                && coloredIcons == lastColoredNotificationIcons
                && overflowStyle == lastNotificationOverflowStyle
                && classicStyle == lastNotificationClassicStyle
                && classicTint == lastNotificationClassicTint
                && sameDrawableList(nextIcons, lastNotificationIcons)) {
            return;
        }
        lastNotificationIcons = nextIcons;
        lastNotificationOverflowStyle = overflowStyle;
        lastNotificationClassicStyle = classicStyle;
        lastNotificationClassicTint = classicTint;
        lastColoredNotificationIcons = coloredIcons;
        notificationIconsBound = true;
        int totalCount = lastNotificationIcons.size();
        PixelClockNotificationOverflowPolicy.Plan plan =
                PixelClockNotificationOverflowPolicy.forCount(totalCount, overflowStyle);
        int count = plan.visibleCount();
        while (notificationIconCount() < count) {
            ImageView iconView = new ImageView(getContext());
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    dp(PixelClockGeometryPolicy.NOTIFICATION_ICON_SIZE_DP),
                    dp(PixelClockGeometryPolicy.NOTIFICATION_ICON_SIZE_DP));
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
            Drawable icon = iconIndex < count ? lastNotificationIcons.get(iconIndex) : null;
            // A reused view would stamp its previous tint onto the new icon before it is classified.
            iconView.clearColorFilter();
            iconView.setImageDrawable(icon);
            if (icon instanceof AppColorIconDrawable) {
                iconView.setVisibility(VISIBLE);
                iconIndex++;
                continue;
            }
            PixelPeekIconClassifier.Classification iconClass = icon != null
                    ? PixelPeekIconClassifier.classifyDrawable(icon)
                    : PixelPeekIconClassifier.Classification.BLANK;
            if (icon != null && iconClass.isAchromaticMultiTone()) {
                Drawable mask = PixelPeekIconClassifier.extractAodLuminanceMask(
                        getResources(), icon);
                if (mask != null) {
                    iconView.setImageDrawable(mask);
                }
            }
            if (icon != null && iconClass.shouldPreserveOriginalColorOnAod()) {
                iconView.clearColorFilter();
            } else if (classicStyle) {
                iconView.setColorFilter(classicTint, PorterDuff.Mode.SRC_IN);
            } else {
                iconView.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
            }
            iconView.setVisibility(icon == null ? GONE : VISIBLE);
            iconIndex++;
        }
        notificationOverflowDotMode = plan.hasOverflow()
                && plan.style() == PixelClockNotificationOverflowPolicy.Style.DOT;
        notificationOverflowView.setText(notificationOverflowDotMode ? "" : plan.overflowText());
        notificationOverflowView.setVisibility(plan.hasOverflow() ? VISIBLE : GONE);
        applyNotificationOverflowAppearance();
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

    private static boolean sameDrawableList(List<Drawable> left, List<Drawable> right) {
        if (left == right) {
            return true;
        }
        if (left == null || right == null || left.size() != right.size()) {
            return false;
        }
        for (int i = 0; i < left.size(); i++) {
            Drawable a = left.get(i);
            Drawable b = right.get(i);
            if (a == b) {
                continue;
            }
            if (a == null || b == null) {
                return false;
            }
            Drawable.ConstantState sa = a.getConstantState();
            Drawable.ConstantState sb = b.getConstantState();
            if (sa == null || sa != sb) {
                return false;
            }
        }
        return true;
    }

    void setMediaData(CharSequence title, CharSequence artist, Drawable appIcon) {
        Drawable.ConstantState nextIconState = appIcon != null
                ? appIcon.getConstantState() : null;
        boolean sameIcon = appIcon == lastMediaAppIcon
                || (appIcon != null && lastMediaAppIcon != null
                        && nextIconState != null && nextIconState == lastMediaAppIconState);
        if (mediaDataBound
                && sameIcon
                && TextUtils.equals(title, lastMediaTitle)
                && TextUtils.equals(artist, lastMediaArtist)) {
            return;
        }
        lastMediaTitle = title;
        lastMediaArtist = artist;
        lastMediaAppIcon = appIcon;
        lastMediaAppIconState = nextIconState;
        mediaDataBound = true;
        mediaTitleView.setText(title == null ? null : title);
        mediaArtistView.setText(artist == null ? null : artist);
        mediaAppIconView.setImageDrawable(normalizeMediaAppIcon(appIcon));
        mediaAppIconView.setVisibility(appIcon == null ? GONE : VISIBLE);
        mediaGroup.requestLayout();
        updateAccessibilitySemantics();
        scheduleApplyTargets(false);
    }

    void setLiveUpdate(PixelAodLiveUpdatePolicy.LiveUpdateData liveUpdate) {
        if (liveUpdateView.bind(liveUpdate, aodMonetColor)) {
            updateAccessibilitySemantics();
            scheduleApplyTargets(false);
        }
    }


    /** Media-icon extraction: monochrome/foreground first, then alpha trim. */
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

    void setSystemManagedBurnInAllowed(boolean allowed) {
        if (systemManagedBurnInAllowed == allowed) {
            return;
        }
        systemManagedBurnInAllowed = allowed;
        updateBurnInForPresentation();
        scheduleApplyTargets(false);
    }

    void setBurnInTranslation(float x, float y, long durationMillis) {
        if (systemManagedBurnInAllowed
                && OosAodHandoffProfile.usesSystemManagedBurnIn(Build.DISPLAY)) {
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

    void setBatteryState(int level, PixelBatteryStatusPolicy.State state) {
        setBatteryState(level, state, -1L);
    }

    void setBatteryState(int level, PixelBatteryStatusPolicy.State state,
            long chargingTimeRemainingMillis) {
        lastBatteryLevel = Math.max(0, Math.min(level, 100));
        lastBatteryState = state;
        lastChargingTimeRemainingMillis = chargingTimeRemainingMillis;
        refreshBatteryText();
        updateAccessibilitySemantics();
        scheduleApplyTargets(false);
    }

    private void refreshBatteryText() {
        if (lastBatteryLevel < 0) {
            return;
        }
        String nextText = lastBatteryLevel + "%"
                + PixelBatteryStatusPolicy.suffix(lastBatteryState,
                SystemPresentationLocalePolicy.resolveLocale(getContext()),
                lastChargingTimeRemainingMillis);
        if (!TextUtils.equals(batteryView.getText(), nextText)) {
            batteryView.setText(nextText);
            batteryView.requestLayout();
        }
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
        setPrimaryVisible(visible, source, true);
    }

    void setPrimaryVisible(boolean visible, String source, boolean refreshContextual) {
        // Render/prearm refreshes must not undo a NEAR edge's presentation suppression.
        visible = visible && (PixelAodRuntimeState.isDeviceInteractive(getContext())
                || !PixelAodClockView.isPocketGuardActive());
        if (visible) {
            boolean wasVisible = getVisibility() == VISIBLE;
            // A persistent host can return without attach or a minute broadcast (pocket/doze).
            onTimeTick(source + "#before-visible");
            if (getVisibility() != VISIBLE && appliedGlyphTargets.isEmpty()) {
                applyTargets(false, 0L);
            }
            boolean enteredContextualSurface = !contextualSurfaceActive;
            if (enteredContextualSurface) {
                PixelAodContentState.beginContextualSurfaceEntry(
                        (source == null ? "primary-visible" : source) + "#Pixel-visible");
                contextualSurfaceActive = true;
            }
            if (!wasVisible) {
                setVisibility(VISIBLE);
            }
            if (refreshContextual && (!wasVisible || enteredContextualSurface)) {
                refreshContextualFromExistingAdapters(
                        (source == null ? "primary-visible" : source) + "#contextual", true);
            }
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
        unregisterLockscreenNotificationClearanceObserver();
        cancelTransitions();
        unregisterBatteryReceiver();
        unregisterTimeReceiver();
        unregisterWallpaperColorsListener();
    }

    PixelClockPresentationModel presentation() {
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
        registerWallpaperColorsListener();
        lastClockState = null;
        updateMonetColor();
        refreshDndIcon(false);
        refreshNextAlarm(false);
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
        unregisterLockscreenNotificationClearanceObserver();
        appliedLockscreenClockLiftPx = 0f;
        detachLifecycle();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Derive visual dp from the measured design width instead of the current
        // density override. Force one new measure pass so DPI/display changes recompute every
        // dependent metric as a single geometry transaction.
        clockBaseWidth = 0;
        updateMonetColor();
        refreshNextAlarm(false);
        refreshBatteryText();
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
            setClockBaseSize(width * PixelClockGeometryPolicy.LS_LARGE.baseWidthRatio);
            int mediaWidth = Math.max(0, width - dp(64));
            mediaGroup.getLayoutParams().width = mediaWidth;
            mediaTitleView.setMaxWidth(mediaWidth);
            mediaArtistView.setMaxWidth(Math.max(0, mediaWidth - dp(24)));
            contextualGroup.getLayoutParams().width = mediaWidth;
            contextualTitleView.setMaxWidth(mediaWidth);
            contextualView.setMaxWidth(Math.max(0, mediaWidth - dp(28)));
            int capsuleMaxWidth = Math.min(mediaWidth, dp(312));
            liveUpdateView.applyDesignMetrics(dpFloat(1f), capsuleMaxWidth);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private void applyDesignMetrics(int width) {
        designWidthPx = width;
        ContextualAtAGlanceCard displayedContextual =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        setInformationTextSize(dateView, 17f);
        setInformationTextSize(weekView, 17f);
        setInformationTextSize(weatherView, 17f);
        setInformationTextSize(alarmView, 17f);
        setInformationTextSize(contextualTitleView, 19f);
        setInformationTextSize(contextualView,
                contextualSubtitleTextSizeDp(displayedContextual));
        setInformationTextSize(notificationOverflowView, 16f);
        setInformationTextSize(batteryView, 14f);
        setInformationTextSize(mediaTitleView, 18f);
        setInformationTextSize(mediaArtistView, 15f);

        int weatherIconInset = dp(PixelClockGeometryPolicy.WEATHER_ICON_CONTENT_INSET_DP);
        weatherIconView.setPadding(weatherIconInset, weatherIconInset, weatherIconInset,
                weatherIconInset);
        ViewGroup.LayoutParams dndParams = dndIconView.getLayoutParams();
        if (dndParams instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) dndParams;
            params.width = dp(PixelDndIconPolicy.ICON_SIZE_DP);
            params.height = dp(PixelDndIconPolicy.ICON_SIZE_DP);
            params.setMarginEnd(dp(PixelDndIconPolicy.ICON_END_GAP_DP));
        }
        ViewGroup.LayoutParams weatherParams = weatherIconView.getLayoutParams();
        if (weatherParams instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) weatherParams;
            params.width = dp(PixelClockGeometryPolicy.WEATHER_ICON_SLOT_DP);
            params.height = dp(PixelClockGeometryPolicy.WEATHER_ICON_SLOT_DP);
            params.setMarginEnd(dp(PixelClockGeometryPolicy.WEATHER_ICON_GAP_DP));
        }
        ViewGroup.LayoutParams alarmIconParams = alarmIconView.getLayoutParams();
        if (alarmIconParams instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) alarmIconParams;
            params.width = dp(PixelNextAlarmPolicy.ICON_SIZE_DP);
            params.height = dp(PixelNextAlarmPolicy.ICON_SIZE_DP);
            params.setMarginEnd(dp(PixelNextAlarmPolicy.ICON_END_GAP_DP));
        }
        updateAlarmIconLeadingGap();

        applyContextualIconGeometry(displayedContextual);
        ViewGroup.LayoutParams contextualSubParams = contextualSubtitleRow.getLayoutParams();
        if (contextualSubParams instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) contextualSubParams).topMargin =
                    displayedContextual.hasSubtitle() ? dp(5) : 0;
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
                if (notificationOverflowDotMode) {
                    int dotSize = Math.max(1,
                            dp(PixelClockGeometryPolicy.NOTIFICATION_OVERFLOW_DOT_SIZE_DP));
                    params.width = dotSize;
                    params.height = dotSize;
                } else {
                    params.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                    params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                }
                params.setMarginStart(dp(PixelClockGeometryPolicy.NOTIFICATION_OVERFLOW_GAP_DP));
            } else {
                params.width = dp(PixelClockGeometryPolicy.NOTIFICATION_ICON_SIZE_DP);
                params.height = dp(PixelClockGeometryPolicy.NOTIFICATION_ICON_SIZE_DP);
                params.setMarginStart(visibleIconIndex++ > 0
                        ? dp(PixelClockGeometryPolicy.NOTIFICATION_ICON_GAP_DP) : 0);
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
            PixelAodLog.log("Pixel host battery receiver registration failed", t);
        }
    }

    private void unregisterBatteryReceiver() {
        if (!batteryReceiverRegistered) {
            return;
        }
        try {
            getContext().unregisterReceiver(batteryReceiver);
        } catch (Throwable t) {
            PixelAodLog.log("Pixel host battery receiver unregister failed", t);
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
        filter.addAction(PixelDndIconPolicy.ACTION_INTERRUPTION_FILTER_CHANGED);
        filter.addAction(PixelNextAlarmPolicy.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        try {
            getContext().registerReceiver(timeReceiver, filter);
            timeReceiverRegistered = true;
        } catch (Throwable t) {
            PixelAodLog.log("Pixel host time receiver registration failed", t);
        }
    }

    private void unregisterTimeReceiver() {
        if (!timeReceiverRegistered) {
            return;
        }
        try {
            getContext().unregisterReceiver(timeReceiver);
        } catch (Throwable t) {
            PixelAodLog.log("Pixel host time receiver unregister failed", t);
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
            int maxCurrentMicroAmps = batteryIntent != null
                    ? batteryIntent.getIntExtra("max_charging_current", -1) : -1;
            int maxVoltageMicroVolts = batteryIntent != null
                    ? batteryIntent.getIntExtra("max_charging_voltage", -1) : -1;
            boolean vendorFastCharge = batteryIntent != null
                    && (batteryIntent.getIntExtra("fastcharge_status", 0) > 0
                    || batteryIntent.getBooleanExtra("fastcharge_status", false));
            int chargingPolicy = batteryIntent != null
                    ? batteryIntent.getIntExtra(PixelBatteryStatusPolicy.EXTRA_CHARGING_STATUS,
                    PixelBatteryStatusPolicy.CHARGING_POLICY_DEFAULT)
                    : PixelBatteryStatusPolicy.CHARGING_POLICY_DEFAULT;
            PixelBatteryStatusPolicy.State batteryState = PixelBatteryStatusPolicy.resolve(
                    level, plugged, status, maxCurrentMicroAmps, maxVoltageMicroVolts,
                    vendorFastCharge, chargingPolicy);
            long remainingMillis = -1L;
            if (PixelBatteryStatusPolicy.isActivelyCharging(batteryState)
                    && manager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    remainingMillis = manager.computeChargeTimeRemaining();
                } catch (Throwable ignored) {
                    remainingMillis = -1L;
                }
            }
            boolean pluggedNow = plugged != 0;
            boolean triggerChargeAnim = intent != null
                    && PixelClockFontPolicy.shouldTriggerChargeAnimation(
                    batteryBaselineKnown, lastBatteryPlugged, pluggedNow);
            batteryBaselineKnown = true;
            lastBatteryPlugged = pluggedNow;
            boolean remainingChanged =
                    PixelBatteryStatusPolicy.remainingTimeBucketMinutes(remainingMillis)
                            != PixelBatteryStatusPolicy.remainingTimeBucketMinutes(
                            lastChargingTimeRemainingMillis);
            if (level != lastBatteryLevel || batteryState != lastBatteryState
                    || remainingChanged) {
                setBatteryState(level, batteryState, remainingMillis);
            }
            if (triggerChargeAnim) {
                triggerChargeClockAnimation();
            }
        } catch (Throwable t) {
            PixelAodLog.log("Pixel host battery update failed", t);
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
        fidgetInProgress = false;
        chargeAnimationInProgress = false;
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
        if (contextualTranslationXAnimator != null) {
            contextualTranslationXAnimator.cancel();
            contextualTranslationXAnimator = null;
        }
        if (contextualTranslationYAnimator != null) {
            contextualTranslationYAnimator.cancel();
            contextualTranslationYAnimator = null;
        }
        if (contextualColorAnimator != null) {
            contextualColorAnimator.cancel();
            contextualColorAnimator = null;
        }
        dateGroup.animate().cancel();
        weatherGroup.animate().cancel();
        pendingDigitTickAnimation = false;
        cancelDigitRollGhosts();
        notificationIconRow.animate().cancel();
        mediaGroup.animate().cancel();
        liveUpdateView.animate().cancel();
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
        // Explicit target ordering: a target transaction owns this frame and cancels any
        // queued scheduleApplyTargets runnable before calculating/applying the new targets.
        cancelScheduledTargetApply();
        syncLargeSetFontFeatures(
                presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE);
        GlyphSet activeSet = activeGlyphSet();
        PixelClockGeometryPolicy.SurfaceTarget surface = currentSurfaceTarget();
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
            PixelAodLog.log("Pixel host targets rendererMode=PRIMARY"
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
        boolean digitTickAnimate = !animate && pendingDigitTickAnimation
                && !presentation.dozing() && SystemAnimationScalePolicy.shouldAnimate(true);
        String previousTimeForRoll = digitTickAnimate ? pendingDigitTickPreviousTime : null;
        pendingDigitTickAnimation = false;
        pendingDigitTickPreviousTime = null;
        boolean glyphAnimate = animate || digitTickAnimate;
        long glyphDuration = animate ? duration
                : (digitTickAnimate ? PixelClockDigitTransitionPolicy.DURATION_MS : 0L);
        updateInformationShadow();
        if (morphRuntime != null) {
            applyMorphStyle(animate, duration);
            for (TextView digit : largeSet.digits) {
                int index = indexOfDigit(largeSet, digit);
                boolean rollDigit = digitTickAnimate && PixelClockDigitTransitionPolicy
                        .shouldAnimateDigitIndex(previousTimeForRoll, timeText, index);
                if (rollDigit) {
                    launchDigitRollGhost(index, digit, previousTimeForRoll.charAt(index),
                            targets[index]);
                }
                applyGlyphTarget(digit, targets[index], 1f, glyphAnimate, glyphDuration,
                        rollDigit);
            }
            applyMorphColonTarget(largeSet.colon, targets[4], glyphAnimate, glyphDuration);
        } else {
            for (GlyphSet glyphSet : glyphSets) {
                boolean isActiveSet = glyphSet == activeSet;
                float alpha = isActiveSet ? 1f : 0f;
                applyGlyphSet(glyphSet, targets, alpha, glyphAnimate, glyphDuration,
                        isActiveSet && digitTickAnimate ? previousTimeForRoll : null);
            }
        }
        applyInformationTargets(animate, duration, surface, metricSet, targets);
        applyContentTargets(animate, duration);
        applyBatteryTarget(animate, duration);
        syncLockscreenNotificationClearanceObserver();
        updateAccessibilitySemantics();
    }

    private void cancelDigitRollGhosts() {
        pendingDigitTickPreviousTime = null;
        for (TextView ghost : outgoingDigitGhosts) {
            if (ghost != null) {
                ghost.animate().cancel();
                ghost.setAlpha(0f);
                ghost.setVisibility(GONE);
            }
        }
    }

    private float digitRollTravelPx(TextView source, GlyphTarget target) {
        float scaledTextSize = source != null ? source.getTextSize() * target.scale : 0f;
        return PixelClockDigitTransitionPolicy.verticalTravelPx(
                scaledTextSize,
                dpFloat(PixelClockDigitTransitionPolicy.MIN_TRAVEL_DP),
                dpFloat(PixelClockDigitTransitionPolicy.MAX_TRAVEL_DP));
    }

    private void launchDigitRollGhost(int index, TextView source, char previousChar,
            GlyphTarget target) {
        if (index < 0 || index >= outgoingDigitGhosts.length || source == null) {
            return;
        }
        TextView ghost = outgoingDigitGhosts[index];
        if (ghost == null) {
            return;
        }
        ghost.animate().cancel();
        float travelPx = digitRollTravelPx(source, target);
        float oldX = source.getAlpha() > 0.01f ? source.getTranslationX() : target.x;
        float oldY = source.getAlpha() > 0.01f ? source.getTranslationY() : target.y;
        float oldScale = source.getAlpha() > 0.01f ? source.getScaleX() : target.scale;
        int ghostColor = PixelClockVisualStylePolicy.clockColor(
                presentation.visualScene(), presentation.dozing(), monetColor, aodMonetColor);
        ghost.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, source.getTextSize());
        ghost.setTypeface(source.getTypeface());
        String variation = morphRuntime != null
                ? currentClockVariation(presentation.visualScene(), presentation.dozing())
                : source.getFontVariationSettings();
        ghost.setFontVariationSettings(variation);
        ghost.setFontFeatureSettings(source.getFontFeatureSettings());
        ghost.setLetterSpacing(source.getLetterSpacing());
        ghost.setTextColor(ghostColor);
        ghost.setShadowLayer(source.getShadowRadius(), source.getShadowDx(),
                source.getShadowDy(), source.getShadowColor());
        ghost.setText(String.valueOf(previousChar));
        ghost.setTranslationX(oldX);
        ghost.setTranslationY(oldY);
        ghost.setScaleX(oldScale);
        ghost.setScaleY(oldScale);
        ghost.setAlpha(target.alpha);
        ghost.setVisibility(VISIBLE);
        ghost.animate()
                .translationY(oldY - travelPx)
                .scaleX(oldScale * PixelClockDigitTransitionPolicy.EXIT_SCALE)
                .scaleY(oldScale * PixelClockDigitTransitionPolicy.EXIT_SCALE)
                .alpha(0f)
                .setDuration(PixelClockDigitTransitionPolicy.EXIT_DURATION_MS)
                .setInterpolator(digitExitInterpolator)
                .withEndAction(() -> {
                    ghost.setAlpha(0f);
                    ghost.setVisibility(GONE);
                })
                .start();
    }

    private void applyGlyphSet(GlyphSet glyphSet, GlyphTarget[] targets, float alpha,
            boolean animate, long duration) {
        applyGlyphSet(glyphSet, targets, alpha, animate, duration, null);
    }

    private void applyGlyphSet(GlyphSet glyphSet, GlyphTarget[] targets, float alpha,
            boolean animate, long duration, String previousTimeForRoll) {
        for (int i = 0; i < glyphSet.digits.length; i++) {
            boolean rollDigit = previousTimeForRoll != null && PixelClockDigitTransitionPolicy
                    .shouldAnimateDigitIndex(previousTimeForRoll, timeText, i);
            if (rollDigit) {
                launchDigitRollGhost(i, glyphSet.digits[i], previousTimeForRoll.charAt(i),
                        targets[i]);
            }
            applyGlyphTarget(glyphSet.digits[i], targets[i], alpha, animate, duration, rollDigit);
        }
        applyGlyphTarget(glyphSet.colon, targets[4], alpha, animate, duration, false);
    }

    private void applyGlyphTarget(View view, GlyphTarget target, float groupAlpha,
            boolean animate, long duration) {
        applyGlyphTarget(view, target, groupAlpha, animate, duration, false);
    }

    private void applyGlyphTarget(View view, GlyphTarget target, float groupAlpha,
            boolean animate, long duration, boolean digitRollEnter) {
        float targetAlpha = target.alpha * groupAlpha;
        PixelClockAppliedTargetPolicy.Glyph applied = PixelClockAppliedTargetPolicy.glyph(
                target.x, target.y, target.scale, targetAlpha);
        if (!digitRollEnter && applied.equals(appliedGlyphTargets.get(view))) {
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
        if (digitRollEnter && view instanceof TextView) {
            float travelPx = digitRollTravelPx((TextView) view, target);
            view.setTranslationY(target.y + travelPx);
            view.setScaleX(target.scale * PixelClockDigitTransitionPolicy.ENTER_SCALE);
            view.setScaleY(target.scale * PixelClockDigitTransitionPolicy.ENTER_SCALE);
            view.setAlpha(0f);
            view.animate().translationX(target.x).translationY(target.y)
                    .scaleX(target.scale).scaleY(target.scale)
                    .alpha(targetAlpha).setDuration(duration)
                    .setInterpolator(digitEnterInterpolator).start();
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
        PixelClockAppliedTargetPolicy.Glyph applied = PixelClockAppliedTargetPolicy.glyph(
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
        alphaAnimator.setStartDelay(PixelClockColonAnimationPolicy.alphaStartDelay(
                targetAlpha, view.getAlpha(), duration));
        alphaAnimator.setDuration(PixelClockColonAnimationPolicy.alphaDuration(duration));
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
            PixelClockGeometryPolicy.SurfaceTarget surface, GlyphSet metricSet,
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
        boolean contextualWeatherVisible = hasVisibleWeatherGroupRow();
        boolean rtl = isRtl();
        if (presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE) {
            float dozingScale = presentation.dozing() ? surface.scale : 1f;
            float centeredGap = ((1f - dozingScale)
                    * (getWidth() * surface.baseWidthRatio * 1.82f) / 2f)
                    + getHeight() * surface.topRatio;
            float sideGapPx = dp(largeInfoSideGapDp());
            float pairStart = Math.max(dp(16), (getWidth()
                    - (dateWidth + sideGapPx + weatherWidth)) / 2f);
            if (rtl) {
                weatherX = pairStart;
                dateX = weatherX + weatherWidth + sideGapPx;
            } else {
                dateX = pairStart;
                weatherX = dateX + dateWidth + sideGapPx;
            }
            float widgetShiftUp = resolveLockscreenWidgetShiftUpPx(surface);
            dateY = getWidth() * surface.baseWidthRatio * largeInfoWidthMultiplier()
                    * dozingScale + centeredGap - widgetShiftUp;
            weatherY = dateY;
            ContextualAtAGlanceCard displayedContextual =
                    ContextualAtAGlancePresentation.displayed(contextualGroup);
            applyContextualGravity(displayedContextual);
            boolean displayedCentered = isLargeCenteredContextualCard(displayedContextual);
            float defaultContextualX = PresentationLayoutDirectionPolicy.startAlignedX(
                    getWidth(), contextualGroup.getMeasuredWidth(),
                    dp(PixelAodVisualStyle.EDGE_DP), rtl);
            contextualX = PixelClockContextualLayoutPolicy.largeContextualStartForDisplayedCard(
                    getWidth(), contextualVisibleContentWidthPx(), defaultContextualX,
                    displayedCentered);
            contextualGapPx = (displayedContextual.hasSubtitle()
                    || displayedContextual.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT)
                    ? dp(PixelFlashlightSmartspacePolicy.LARGE_INFO_GAP_DP)
                    : dp(PixelAodVisualStyle.LARGE_INFO_ROW_GAP_DP);
        } else {
            ContextualAtAGlanceCard displayedContextual =
                    ContextualAtAGlancePresentation.displayed(contextualGroup);
            applyContextualGravity(displayedContextual);
            float ltrCenterX = getWidth() * PixelClockGeometryPolicy.INFO_CENTER_RATIO
                    + dp(presentation.dozing()
                    ? PixelClockGeometryPolicy.AOD_INFO_X_DP
                    : PixelClockGeometryPolicy.LOCKSCREEN_INFO_X_DP);
            float centerX = PresentationLayoutDirectionPolicy.mirrorCenter(
                    getWidth(), ltrCenterX, rtl);
            boolean immersed = presentation.visualScene()
                    == PixelClockPresentationModel.Scene.IMMERSED;
            boolean compactSmall = presentation.visualScene()
                    == PixelClockPresentationModel.Scene.SMALL;
            float infoYRatio = immersed && !presentation.dozing()
                    ? PixelClockGeometryPolicy.LS_IMMERSED.infoYRatio
                    : (compactSmall
                            ? compactInfoYRatio()
                            : PixelClockGeometryPolicy.INFO_Y_RATIO);
            float infoYOffsetDp = immersed && !presentation.dozing()
                    ? 30f
                    : (compactSmall
                            ? compactInfoYOffsetDp()
                            : PixelClockGeometryPolicy.INFO_Y_OFFSET_DP);
            float top = getHeight() * infoYRatio + dp(infoYOffsetDp);
            if (presentation.dozing()
                    && presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL) {
                top += compactAodVerticalOffsetPx();
            } else if (!presentation.dozing()
                    && presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL) {
                top += resolveCompactLockscreenNotificationLiftPx(
                        metricSet != null ? metricSet : compactSet, surface, false);
            }
            float centeredInformationStart = centerX - maximumWidth / 2f;
            dateX = centeredInformationStart;
            if (presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL
                    && metricSet != null && glyphTargets != null) {
                float clockBurnX = presentation.dozing() ? burnInX : 0f;
                float clockLeft = compactClockLeft(metricSet, glyphTargets, clockBurnX);
                float clockRight = compactClockRight(metricSet, glyphTargets, clockBurnX);
                float minimumInformationStart = dp(16);
                float maximumInformationStart = getWidth() - dp(16) - maximumWidth;
                dateX = isClassicClockStyle()
                        ? PresentationLayoutDirectionPolicy.compactInformationStart(
                                centeredInformationStart, maximumWidth, clockLeft, clockRight,
                                dp(PixelClockGeometryPolicy.COMPACT_CLOCK_INFO_MIN_GAP_DP),
                                minimumInformationStart, maximumInformationStart, rtl)
                        : PresentationLayoutDirectionPolicy.adjacentCompactInformationStart(
                                maximumWidth, clockLeft, clockRight,
                                dp(PixelClockGeometryPolicy.COMPACT_CLOCK_INFO_MIN_GAP_DP),
                                minimumInformationStart, maximumInformationStart, rtl);
            }
            dateY = top;
            weatherX = dateX;
            if (presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL) {
                boolean reserveWeatherSlot =
                        PixelClockContextualLayoutPolicy.reserveSmallAodWeatherSlot(
                                presentation.dozing(), true);
                contextualDateHeight = stableCompactDateRowHeightPx();
                contextualWeatherHeight =
                        stableCompactWeatherRowHeightPx(reserveWeatherSlot);
                contextualWeatherVisible = reserveWeatherSlot || hasVisibleWeatherGroupRow();
            }
            weatherY = top + contextualDateHeight
                    + dp(PixelClockGeometryPolicy.DATE_WEATHER_GAP_DP);
            contextualX = PresentationLayoutDirectionPolicy.startAlignedX(
                    getWidth(), contextualGroup.getMeasuredWidth(),
                    dp(PixelClockGeometryPolicy.PARTIAL_CONTENT_X_DP), rtl);
            contextualGapPx = compactInfoToContextualGapPx(displayedContextual);
        }
        ContextualAtAGlanceCard displayedForFloor =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        float compactClockBottomPx = 0f;
        if (presentation.visualScene() != PixelClockPresentationModel.Scene.LARGE
                && metricSet != null && glyphTargets != null) {
            float clockBurnY = presentation.dozing() ? burnInY : 0f;
            compactClockBottomPx = compactClockVisualBottom(metricSet, glyphTargets, clockBurnY);
            if (presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL
                    && compactClockBottomPx > 0f) {
                lastCompactClockVisualBottomPx = compactClockBottomPx;
                lastCompactClockVisualBottomDozing = presentation.dozing();
                lastCompactClockVisualBottomLiftPx = presentation.dozing()
                        ? 0f : appliedLockscreenClockLiftPx;
            }
        }
        contextualY = compactClockBottomPx > 0f
                ? PixelClockContextualLayoutPolicy.contextualTopBelowClockAndInfo(
                        compactClockBottomPx,
                        compactClockToContextualGapPx(displayedForFloor),
                        dateY, contextualDateHeight, contextualWeatherVisible,
                        weatherY, contextualWeatherHeight, contextualGapPx)
                : PixelClockContextualLayoutPolicy.contextualTop(
                        dateY, contextualDateHeight, contextualWeatherVisible,
                        weatherY, contextualWeatherHeight, contextualGapPx);
        float xOffset = presentation.dozing() ? burnInX : 0f;
        float yOffset = presentation.dozing() ? burnInY : 0f;
        applyInformationTarget(dateGroup, dateX + xOffset, dateY + yOffset, animate, duration);
        applyInformationTarget(weatherGroup, weatherX + xOffset, weatherY + yOffset, animate,
                duration);
        contextualTargetTopPx = contextualY + yOffset;
        // ContextualAtAGlancePresentation owns this row's alpha. Commit geometry directly so
        // its fade cannot be cancelled by ViewPropertyAnimator and so AOD lower rows can use the
        // final coordinate in this same target transaction.
        // SMALL contextual content follows the same Pixel 32 dp + burn-in X anchor as media and
        // notification rows. Commit it directly so screen-off entry cannot expose a clock-driven
        // horizontal correction before the row settles.
        float contextualTargetX = contextualX + xOffset;
        applyContextualPositionTarget(contextualTargetX, contextualTargetTopPx, animate, duration);
    }

    private void applyContextualPositionTarget(float targetX, float targetY, boolean animate,
            long duration) {
        boolean canAnimate = animate && duration > 0L
                && contextualGroup.getVisibility() == VISIBLE
                && contextualGroup.getAlpha() > 0.01f;
        if (Math.abs(contextualGroup.getTranslationX() - targetX) >= 0.5f) {
            if (contextualTranslationXAnimator != null) {
                contextualTranslationXAnimator.cancel();
                contextualTranslationXAnimator = null;
            }
            if (canAnimate) {
                ObjectAnimator anim = ObjectAnimator.ofFloat(contextualGroup, View.TRANSLATION_X,
                        contextualGroup.getTranslationX(), targetX);
                anim.setDuration(duration);
                anim.setInterpolator(motionInterpolator);
                anim.start();
                contextualTranslationXAnimator = anim;
            } else {
                contextualGroup.setTranslationX(targetX);
            }
        }
        if (Math.abs(contextualGroup.getTranslationY() - targetY) >= 0.5f) {
            if (contextualTranslationYAnimator != null) {
                contextualTranslationYAnimator.cancel();
                contextualTranslationYAnimator = null;
            }
            if (canAnimate) {
                ObjectAnimator anim = ObjectAnimator.ofFloat(contextualGroup, View.TRANSLATION_Y,
                        contextualGroup.getTranslationY(), targetY);
                anim.setDuration(duration);
                anim.setInterpolator(motionInterpolator);
                anim.start();
                contextualTranslationYAnimator = anim;
            } else {
                contextualGroup.setTranslationY(targetY);
            }
        }
    }

    private void updateStableLargeForecastCard(ContextualAtAGlanceCard displayedCard) {
        ContextualAtAGlanceCard safe = displayedCard != null
                ? displayedCard : ContextualAtAGlanceCard.none();
        boolean centered = isLargeCenteredContextualCard(safe);
        if (centered && stableLargeForecastCard.sameContent(safe)) {
            return;
        }
        stableLargeForecastCard = centered ? safe : ContextualAtAGlanceCard.none();
        stableLargeForecastContentWidthPx = Float.NaN;
    }

    private float contextualVisibleContentWidthPx() {
        ContextualAtAGlanceCard displayed =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        boolean forecast = isLargeCenteredContextualCard(displayed);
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
        ContextualAtAGlanceCard displayed =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        if (displayed.isVisible() && (displayed.hasSubtitle()
                || (presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE
                        && displayed.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT))) {
            return Math.max(0f, maximumRowWidthPx);
        }
        LinearLayout.LayoutParams iconParams =
                (LinearLayout.LayoutParams) contextualIconView.getLayoutParams();
        float iconSpanPx = 0f;
        if (iconParams != null) {
            iconSpanPx = Math.max(0, iconParams.width)
                    + Math.max(0, iconParams.getMarginStart())
                    + Math.max(0, iconParams.getMarginEnd());
        }
        float textWidthPx = PixelAodClockView.estimatedTextContentWidthPx(contextualView);
        return PixelClockContextualLayoutPolicy.visibleContentWidth(
                textWidthPx, contextualIconView.getVisibility() == VISIBLE,
                iconSpanPx, maximumRowWidthPx);
    }

    private void applyInformationTarget(View view, float x, float y, boolean animate,
            long duration) {
        PixelClockAppliedTargetPolicy.Information applied =
                PixelClockAppliedTargetPolicy.information(x, y, 1f);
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
        PixelClockPresentationModel.AodContent content = presentation.content();
        boolean partialAodActive = presentation.dozing() && presentation.partialAod();
        boolean mediaVisible = partialAodActive
                && content.kind() == PixelClockPresentationModel.AodContent.Kind.MEDIA;
        boolean liveUpdateVisible = partialAodActive
                && !PixelPeekNotificationController.hasVisiblePixelPeekOverlay()
                && liveUpdateView.hasContent()
                && (content.kind() == PixelClockPresentationModel.AodContent.Kind.LIVE_UPDATE
                || content.hasLiveUpdate());
        boolean notificationsVisible = partialAodActive
                && !PixelPeekNotificationController.hasVisiblePixelPeekOverlay()
                && (content.kind() == PixelClockPresentationModel.AodContent.Kind.NOTIFICATIONS
                || ((content.kind() == PixelClockPresentationModel.AodContent.Kind.MEDIA
                || content.kind() == PixelClockPresentationModel.AodContent.Kind.LIVE_UPDATE)
                && content.notificationIconCount() > 0));
        boolean rtl = isRtl();
        float startInset = dp(PixelClockGeometryPolicy.PARTIAL_CONTENT_X_DP);
        float notificationBaseX = PresentationLayoutDirectionPolicy.startAlignedX(
                getWidth(), notificationIconRow.getMeasuredWidth(), startInset, rtl) + burnInX;
        float mediaBaseX = PresentationLayoutDirectionPolicy.startAlignedX(
                getWidth(), mediaGroup.getMeasuredWidth(), startInset, rtl) + burnInX;
        float liveUpdateBaseX = PresentationLayoutDirectionPolicy.startAlignedX(
                getWidth(), liveUpdateView.getMeasuredWidth(), startInset, rtl) + burnInX;
        boolean lowerCompact = presentation.visualScene()
                == PixelClockPresentationModel.Scene.SMALL
                && useClassicLowerCompactAnchors();
        float partialTopRatio = lowerCompact
                ? PixelClockGeometryPolicy.CLASSIC_PARTIAL_CONTENT_TOP_RATIO
                : (mediaVisible
                        ? PixelClockGeometryPolicy.PARTIAL_MEDIA_TOP_RATIO
                        : PixelClockGeometryPolicy.PARTIAL_CONTENT_TOP_RATIO);
        float baseY = getHeight() * partialTopRatio + burnInY;
        if (presentation.dozing()
                && presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL) {
            baseY += compactAodVerticalOffsetPx();
        }
        ContextualAtAGlanceCard contextualCard = aodEntryContextualFadeOutActive
                ? ContextualAtAGlanceCard.none()
                : ContextualAtAGlancePresentation.current(contextualGroup);
        boolean contextualVisible = contextualCard.isVisible();
        float contextualFallbackHeightPx = contextualFallbackHeightPx(contextualCard);
        float contextualToContentGapPx = dp(presentation.visualScene()
                == PixelClockPresentationModel.Scene.SMALL
                ? (contextualCard.hasSubtitle()
                        ? 24
                        : PixelAodVisualStyle.COMPACT_CONTEXTUAL_TO_NOTIFICATION_GAP_DP)
                : PixelAodVisualStyle.LARGE_INFO_ROW_GAP_DP);
        if (presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL
                && !contextualVisible) {
            // Once the forecast/event row is gone, let media/notification content reclaim its
            // slot instead of falling back to the old fixed partial-content ratio and leaving a
            // large empty band below the newly raised compact AOD clock.
            baseY = PixelClockContextualLayoutPolicy.compactContentTopWithoutContextual(
                    baseY, contextualTargetTopPx,
                    dp(PixelClockGeometryPolicy.SMALL_CONTENT_TOP_GAP_DP));
        } else {
            baseY = PixelClockContextualLayoutPolicy.lowerContentTop(baseY, contextualVisible,
                    contextualTargetTopPx, contextualGroup.getMeasuredHeight(),
                    contextualFallbackHeightPx, contextualToContentGapPx);
        }
        float mediaY = baseY;
        float liveUpdateY = mediaVisible
                ? baseY + mediaGroup.getMeasuredHeight() + dp(10)
                : baseY;
        float notificationY;
        if (liveUpdateVisible) {
            notificationY = liveUpdateY + liveUpdateView.getMeasuredHeight() + dp(12);
        } else if (mediaVisible) {
            notificationY = baseY + mediaGroup.getMeasuredHeight()
                    + dp(PixelClockGeometryPolicy.MEDIA_TO_NOTIFICATION_GAP_DP);
        } else {
            notificationY = baseY;
        }
        boolean preserveCurrentPosition =
                PixelClockAodContentMotionPolicy.preserveCurrentPosition(partialAodActive, animate);
        float notificationX = preserveCurrentPosition
                ? notificationIconRow.getTranslationX() : notificationBaseX;
        float resolvedNotificationY = preserveCurrentPosition
                ? notificationIconRow.getTranslationY() : notificationY;
        float mediaX = preserveCurrentPosition ? mediaGroup.getTranslationX() : mediaBaseX;
        float resolvedMediaY = preserveCurrentPosition ? mediaGroup.getTranslationY() : mediaY;
        float liveUpdateX = preserveCurrentPosition
                ? liveUpdateView.getTranslationX() : liveUpdateBaseX;
        float resolvedLiveUpdateY = preserveCurrentPosition
                ? liveUpdateView.getTranslationY() : liveUpdateY;
        boolean fastExitForContextual = !presentation.dozing()
                && (contextualVisible || aodExitContextualDeferralActive);
        long notificationDuration = !notificationsVisible && fastExitForContextual
                ? Math.min(duration, AOD_EXIT_CONTENT_FADE_MS)
                : duration;
        long mediaDuration = !mediaVisible && fastExitForContextual
                ? Math.min(duration, AOD_EXIT_CONTENT_FADE_MS)
                : duration;
        long liveUpdateDuration = !liveUpdateVisible && fastExitForContextual
                ? Math.min(duration, AOD_EXIT_CONTENT_FADE_MS)
                : duration;
        boolean delayMediaForForecastDissolve = presentation.dozing()
                && mediaVisible && animate && aodEntryContextualFadeOutActive
                && mediaGroup.getAlpha() < 0.05f;
        applyContentViewTarget(notificationIconRow, notificationX, resolvedNotificationY,
                notificationsVisible ? 1f : 0f, animate, notificationDuration);
        applyContentViewTarget(liveUpdateView, liveUpdateX, resolvedLiveUpdateY,
                liveUpdateVisible ? 1f : 0f, animate, liveUpdateDuration);
        if (delayMediaForForecastDissolve) {
            mediaGroup.animate().cancel();
            mediaGroup.setTranslationX(mediaX);
            mediaGroup.setTranslationY(resolvedMediaY);
            mediaGroup.setAlpha(0f);
            mediaGroup.animate()
                    .alpha(1f)
                    .setStartDelay(AOD_ENTRY_MEDIA_FADE_DELAY_MS)
                    .setDuration(AOD_ENTRY_MEDIA_FADE_IN_MS)
                    .setInterpolator(motionInterpolator)
                    .start();
        } else {
            applyContentViewTarget(mediaGroup, mediaX, resolvedMediaY,
                    mediaVisible ? 1f : 0f, animate, mediaDuration);
        }
    }

    /**
     * Content-row behavior: geometry is committed before the frame's fade starts.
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
        if (PixelClockAodContentMotionPolicy.animateTranslation()) {
            view.animate().translationX(x).translationY(y).alpha(alpha)
                    .setDuration(duration).setInterpolator(motionInterpolator).start();
            return;
        }
        view.animate().alpha(alpha).setDuration(duration)
                .setInterpolator(motionInterpolator).start();
    }

    private void applyBatteryTarget(boolean animate, long duration) {
        boolean visible = presentation.dozing() && batteryEnabled;
        boolean classicStyle = isClassicClockStyle();
        float marginBottomDp = classicStyle
                ? CLASSIC_BATTERY_BOTTOM_MARGIN_DP
                : PixelClockGeometryPolicy.BATTERY_BOTTOM_MARGIN_DP;
        float offsetDp = classicStyle ? CLASSIC_BATTERY_Y_OFFSET_DP : BATTERY_Y_OFFSET_DP;
        float x = Math.max(0f, (getWidth() - batteryView.getMeasuredWidth()) / 2f)
                + (presentation.dozing() ? burnInX * PixelClockGeometryPolicy.BATTERY_BURN_IN_X_SCALE
                : 0f);
        float y = getHeight() - dp(marginBottomDp)
                - batteryView.getMeasuredHeight() + dp(offsetDp)
                + (presentation.dozing()
                ? -Math.abs(burnInY) * PixelClockGeometryPolicy.BATTERY_BURN_IN_Y_SCALE : 0f);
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

        PixelClockPresentationModel.AodContent content = presentation.content();
        boolean partialAodActive = presentation.dozing() && presentation.partialAod();
        boolean mediaActive = partialAodActive
                && content.kind() == PixelClockPresentationModel.AodContent.Kind.MEDIA;
        boolean liveUpdateActive = partialAodActive
                && liveUpdateView.hasContent()
                && (content.kind() == PixelClockPresentationModel.AodContent.Kind.LIVE_UPDATE
                || content.hasLiveUpdate());
        if (liveUpdateActive) {
            bottom = Math.max(bottom, visibleBottomInWindow(liveUpdateView, false));
        }
        boolean notificationsActive = partialAodActive
                && !PixelPeekNotificationController.hasVisiblePixelPeekOverlay()
                && (content.kind() == PixelClockPresentationModel.AodContent.Kind.NOTIFICATIONS
                || ((mediaActive || liveUpdateActive) && content.notificationIconCount() > 0));
        if (mediaActive) {
            bottom = Math.max(bottom, visibleBottomInWindow(mediaGroup, false));
        }
        if (notificationsActive) {
            bottom = Math.max(bottom, visibleBottomInWindow(notificationIconRow, false));
        }
        return bottom;
    }

    void onPixelPeekOverlayChanged(String source) {
        if (!presentation.dozing()) {
            return;
        }
        applyContentTargets(false, 0L);
        invalidate();
    }

    int desiredLockscreenNotificationTopInWindowPx() {
        if (getWidth() <= 0 || getHeight() <= 0) {
            return 0;
        }
        boolean classicStyle = isClassicClockStyle();
        boolean classicCompact = useClassicLowerCompactAnchors();
        PixelClockGeometryPolicy.SurfaceTarget surface = classicStyle
                ? PixelClockGeometryPolicy.LS_SMALL_CLASSIC
                : (classicCompact
                        ? PixelClockGeometryPolicy.LS_SMALL_LOWER
                        : PixelClockGeometryPolicy.LS_SMALL);
        float unliftedClockTopPx = getHeight() * surface.topRatio + dp(surface.topDp);
        GlyphSet compactMetricSet = morphRuntime != null ? largeSet : compactSet;
        float digitHeightPx = maxCompactDigitVisualHeightPx(compactMetricSet) * surface.scale;
        if (digitHeightPx <= 0f) {
            digitHeightPx = dp(60f);
        }
        float unliftedClockBottomPx = unliftedClockTopPx + digitHeightPx;
        float unliftedInfoTopPx = getHeight() * compactInfoYRatio() + dp(compactInfoYOffsetDp());
        int dateHeight = stableCompactDateRowHeightPx();
        int weatherHeight = stableCompactWeatherRowHeightPx(false);
        boolean weatherVisible = hasVisibleWeatherGroupRow();
        float unliftedWeatherTopPx = unliftedInfoTopPx + dateHeight
                + dp(PixelClockGeometryPolicy.DATE_WEATHER_GAP_DP);
        float unliftedInfoBottomPx = Math.max(unliftedInfoTopPx + dateHeight,
                weatherVisible ? unliftedWeatherTopPx + weatherHeight : 0f);
        float groupBottomLocalPx = Math.max(unliftedClockBottomPx, unliftedInfoBottomPx);
        ContextualAtAGlanceCard activeContextual;
        if (presentation.dozing()) {
            // Keep the lockscreen notification stack pinned at its lockscreen clearance while
            // entering/in AOD so lockscreen cards fade out in place instead of snapping upward
            // when lockscreen-only cards (e.g. tomorrow's weather forecast) dissolve out.
            activeContextual = lastLockscreenContextualCard;
        } else {
            ContextualAtAGlanceCard currentContextual =
                    ContextualAtAGlancePresentation.current(contextualGroup);
            ContextualAtAGlanceCard displayedContextual =
                    ContextualAtAGlancePresentation.displayed(contextualGroup);
            activeContextual = currentContextual.isVisible()
                    ? currentContextual : displayedContextual;
        }
        boolean contextualVisible = PixelClockContextualLayoutPolicy.contextualSurfaceEnabled(
                false, presentation.visualScene())
                && activeContextual.isVisible();
        if (contextualVisible) {
            float unliftedContextualTopPx =
                    PixelClockContextualLayoutPolicy.contextualTopBelowClockAndInfo(
                            unliftedClockBottomPx,
                            compactClockToContextualGapPx(activeContextual),
                            unliftedInfoTopPx, dateHeight, weatherVisible,
                            unliftedWeatherTopPx, weatherHeight,
                            compactInfoToContextualGapPx(activeContextual));
            int measuredH = presentation.dozing()
                    ? lastLockscreenContextualHeightPx
                    : measureContextualHeightPx(activeContextual);
            int contextualH = stableContextualHeightPx(activeContextual, measuredH);
            groupBottomLocalPx = Math.max(groupBottomLocalPx,
                    unliftedContextualTopPx + contextualH);
        }
        float gapDp = LockscreenNotificationClearancePolicy.clampGapDp(
                PixelAodSettings.getFloat(getContext(),
                        PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_GAP,
                        PixelAodSettings.DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP));
        float baseGapDp = (!classicStyle && !classicCompact)
                ? (contextualVisible && activeContextual.hasSubtitle()
                        ? 8f
                        : PixelClockGeometryPolicy.LOCKSCREEN_NOTIFICATION_STACK_BASE_GAP_DP)
                : 0f;
        int[] windowLoc = new int[2];
        getLocationInWindow(windowLoc);
        float baseWindowTop = windowLoc[1] - getTranslationY();
        return Math.round(baseWindowTop + groupBottomLocalPx + dp(baseGapDp + gapDp));
    }

    private GlyphSet activeGlyphSetForPresentation() {
        PixelClockPresentationModel.Scene scene = presentation.visualScene();
        if (presentation.dozing()) {
            return scene == PixelClockPresentationModel.Scene.LARGE ? aodLargeSet : aodCompactSet;
        }
        return scene == PixelClockPresentationModel.Scene.LARGE ? largeSet : compactSet;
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
            PixelClockGeometryPolicy.SurfaceTarget surface) {
        if (presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE) {
            return calculateLargeTargets(glyphSet, surface);
        }
        return calculateLineTargets(glyphSet, surface);
    }

    private void syncLockscreenNotificationClearanceObserver() {
        boolean shouldObserve = !presentation.dozing()
                && presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL
                && isAttachedToWindow()
                && isShown()
                && getAlpha() > 0.05f;
        if (!shouldObserve) {
            appliedLockscreenClockLiftPx = 0f;
            unregisterLockscreenNotificationClearanceObserver();
            return;
        }
        if (!notificationClearanceObserverRegistered && getViewTreeObserver().isAlive()) {
            getViewTreeObserver().addOnPreDrawListener(notificationClearancePreDrawListener);
            notificationClearanceObserverRegistered = true;
        }
    }

    private void unregisterLockscreenNotificationClearanceObserver() {
        if (notificationClearanceObserverRegistered && getViewTreeObserver().isAlive()) {
            getViewTreeObserver().removeOnPreDrawListener(notificationClearancePreDrawListener);
        }
        notificationClearanceObserverRegistered = false;
        if (clearanceSettleRecheckRunnable != null) {
            removeCallbacks(clearanceSettleRecheckRunnable);
            clearanceSettleRecheckRunnable = null;
        }
    }

    private void scheduleClearanceSettleRecheck() {
        if (clearanceSettleRecheckRunnable != null || !isAttachedToWindow()) {
            return;
        }
        Runnable task = () -> {
            clearanceSettleRecheckRunnable = null;
            lastNotificationRowScanMs = 0L;
            onLockscreenNotificationPreDraw();
        };
        clearanceSettleRecheckRunnable = task;
        postDelayed(task, 320L);
    }

    private void onLockscreenNotificationPreDraw() {
        if (presentation.dozing()
                || presentation.visualScene() != PixelClockPresentationModel.Scene.SMALL
                || !isShown()
                || isTransitionActive()
                || getWidth() <= 0
                || getHeight() <= 0) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastNotificationRowScanMs < 150L) {
            return;
        }
        float previousLift = appliedLockscreenClockLiftPx;
        float nextLift = resolveCompactLockscreenNotificationLiftPx(
                metricGlyphSet(), currentSurfaceTarget(), true);
        if (Math.abs(nextLift - previousLift) >= dpFloat(3f)) {
            diagnosticSource = "lockscreen-notification-clearance";
            applyTargets(true, NOTIFICATION_LIFT_ANIMATION_MS);
        }
    }

    private float resolveCompactLockscreenNotificationLiftPx(GlyphSet glyphSet,
            PixelClockGeometryPolicy.SurfaceTarget surface, boolean forceScan) {
        if (surface == null
                || glyphSet == null
                || presentation.dozing()
                || presentation.visualScene() != PixelClockPresentationModel.Scene.SMALL
                || getWidth() <= 0
                || getHeight() <= 0) {
            appliedLockscreenClockLiftPx = 0f;
            return 0f;
        }
        if (LockscreenStackPositionController.hasReclaimedLockscreenTopPadding()) {
            appliedLockscreenClockLiftPx = 0f;
            return 0f;
        }
        View scroller = notificationStackScroller();
        if (scroller == null) {
            long now = SystemClock.uptimeMillis();
            if (now - lastScrollerMissLogMs >= 2000L) {
                lastScrollerMissLogMs = now;
                PixelAodLog.log("lockscreen notification clearance: stack scroller not found");
            }
            appliedLockscreenClockLiftPx = 0f;
            return 0f;
        }
        if (LockscreenStackPositionController.isLockedShadeOrShadeTransitionActive(scroller)) {
            scheduleClearanceSettleRecheck();
            return appliedLockscreenClockLiftPx;
        }
        long now = SystemClock.uptimeMillis();
        if (forceScan || Float.isNaN(cachedNotificationRowTopPx)
                || now - lastNotificationRowScanMs >= 150L) {
            lastNotificationRowScanMs = now;
            boolean wakeStackTransitionActive =
                    LockscreenStackAodTransitionController.currentMode()
                            != LockscreenStackAodTransitionPolicy.Mode.IDLE
                            || hasPendingAodToLockscreenAnimation();
            float liveVisibleRowTop = firstVisibleNotificationRowTopPx(scroller, true);
            float liveLayoutRowTop = (Float.isNaN(liveVisibleRowTop) && wakeStackTransitionActive)
                    ? firstVisibleNotificationRowTopPx(scroller, false)
                    : Float.NaN;
            boolean hasPendingNotifications = wakeStackTransitionActive
                    && (presentation.content().kind()
                            != PixelClockPresentationModel.AodContent.Kind.NONE
                            || hasAnyNotificationRowChild(scroller, 0));
            cachedNotificationRowTopPx =
                    LockscreenNotificationClearancePolicy.resolveStableNotificationRowTopPx(
                            liveVisibleRowTop, liveLayoutRowTop,
                            lastKnownLockscreenNotificationRowTopPx,
                            wakeStackTransitionActive, hasPendingNotifications);
            if (!wakeStackTransitionActive) {
                lastKnownLockscreenNotificationRowTopPx = liveVisibleRowTop;
            } else if (!Float.isNaN(liveVisibleRowTop)) {
                lastKnownLockscreenNotificationRowTopPx = liveVisibleRowTop;
            }
        }
        float unliftedClockTopPx = getHeight() * surface.topRatio + dp(surface.topDp);
        float unliftedClockBottomPx = unliftedClockTopPx
                + maxCompactDigitVisualHeightPx(glyphSet) * surface.scale;
        float unliftedInfoTopPx = getHeight() * compactInfoYRatio() + dp(compactInfoYOffsetDp());
        int dateHeight = stableCompactDateRowHeightPx();
        int weatherHeight = stableCompactWeatherRowHeightPx(false);
        boolean weatherVisible = hasVisibleWeatherGroupRow();
        float unliftedWeatherTopPx = unliftedInfoTopPx + dateHeight
                + dp(PixelClockGeometryPolicy.DATE_WEATHER_GAP_DP);
        float unliftedInfoBottomPx = Math.max(unliftedInfoTopPx + dateHeight,
                weatherVisible ? unliftedWeatherTopPx + weatherHeight : 0f);
        float unliftedGroupBottomPx = Math.max(unliftedClockBottomPx, unliftedInfoBottomPx);
        ContextualAtAGlanceCard activeContextual =
                ContextualAtAGlancePresentation.current(contextualGroup);
        if (!activeContextual.isVisible()) {
            activeContextual = ContextualAtAGlancePresentation.displayed(contextualGroup);
        }
        if (PixelClockContextualLayoutPolicy.contextualSurfaceEnabled(
                false, presentation.visualScene()) && activeContextual.isVisible()) {
            float unliftedContextualTopPx =
                    PixelClockContextualLayoutPolicy.contextualTopBelowClockAndInfo(
                            unliftedClockBottomPx,
                            compactClockToContextualGapPx(activeContextual),
                            unliftedInfoTopPx, dateHeight, weatherVisible,
                            unliftedWeatherTopPx, weatherHeight,
                            compactInfoToContextualGapPx(activeContextual));
            int measuredH = measureContextualHeightPx(activeContextual);
            int contextualH = stableContextualHeightPx(activeContextual, measuredH);
            unliftedGroupBottomPx = Math.max(unliftedGroupBottomPx,
                    unliftedContextualTopPx + contextualH);
        }
        float gapDp = LockscreenNotificationClearancePolicy.clampGapDp(
                PixelAodSettings.getFloat(getContext(),
                        PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_GAP,
                        PixelAodSettings.DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP));
        float lift = LockscreenNotificationClearancePolicy.resolveClockLiftPx(
                getHeight(), unliftedClockTopPx, unliftedGroupBottomPx,
                cachedNotificationRowTopPx, dp(gapDp),
                dp(LockscreenNotificationClearancePolicy.MIN_CLOCK_TOP_DP),
                dp(LockscreenNotificationClearancePolicy.MAX_LIFT_DP));
        if (Math.abs(lift - appliedLockscreenClockLiftPx) >= 0.5f) {
            PixelAodLog.log("lockscreen notification clearance clockLiftPx=" + lift
                    + " gapDp=" + gapDp
                    + " groupTop=" + unliftedClockTopPx
                    + " groupBottom=" + unliftedGroupBottomPx
                    + " rowTop=" + cachedNotificationRowTopPx);
        }
        appliedLockscreenClockLiftPx = lift;
        return lift;
    }

    private static float maxCompactDigitVisualHeightPx(GlyphSet glyphSet) {
        float maxVisualHeight = 0f;
        for (int i = 0; i < glyphSet.digits.length; i++) {
            TextView digit = glyphSet.digits[i];
            float baseline = digit.getBaseline();
            float visualHeight = baseline > 0f
                    ? baseline
                    : digit.getMeasuredHeight() * 0.78f;
            if (visualHeight <= 0f) {
                visualHeight = digit.getTextSize() * 0.92f;
            }
            maxVisualHeight = Math.max(maxVisualHeight, visualHeight);
        }
        return maxVisualHeight;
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

    private float firstVisibleNotificationRowTopPx(View scroller, boolean requireVisibleAlpha) {
        int[] hostLoc = new int[2];
        getLocationOnScreen(hostLoc);
        float[] best = new float[]{Float.NaN};
        scanNotificationRows(scroller, best, 0, requireVisibleAlpha);
        if (Float.isNaN(best[0])) {
            return Float.NaN;
        }
        // Measure against the unlifted host origin so the clearance decision is stable across
        // frames even while this view is translated up.
        float baseHostTop = hostLoc[1] - getTranslationY();
        return best[0] - baseHostTop;
    }

    private void scanNotificationRows(View view, float[] best, int depth,
            boolean requireVisibleAlpha) {
        if (!(view instanceof ViewGroup) || depth > 10) {
            return;
        }
        ViewGroup group = (ViewGroup) view;
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != VISIBLE
                    || (requireVisibleAlpha && child.getAlpha() <= 0.05f)
                    || child.getHeight() <= 0) {
                continue;
            }
            if (isNotificationOrMediaRowView(child)) {
                int[] loc = new int[2];
                child.getLocationOnScreen(loc);
                float top = loc[1];
                if (Float.isNaN(best[0]) || top < best[0]) {
                    best[0] = top;
                }
                continue;
            }
            scanNotificationRows(child, best, depth + 1, requireVisibleAlpha);
        }
    }

    private boolean hasAnyNotificationRowChild(View view, int depth) {
        if (!(view instanceof ViewGroup) || depth > 10) {
            return false;
        }
        ViewGroup group = (ViewGroup) view;
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            if (isNotificationOrMediaRowView(child)) {
                return true;
            }
            if (hasAnyNotificationRowChild(child, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isNotificationOrMediaRowView(View child) {
        String idName = resourceEntryName(child).toLowerCase(Locale.US);
        String className = child.getClass().getName().toLowerCase(Locale.US);
        return idName.contains("expandablenotificationrow")
                || className.contains("expandablenotificationrow")
                || className.contains("mediacontainerview")
                || className.contains("mediaheaderview")
                || idName.contains("media_carousel")
                || idName.contains("qs_media_controls");
    }

    private float resolveLockscreenWidgetShiftUpPx(PixelClockGeometryPolicy.SurfaceTarget surface) {
        if (surface == null
                || presentation.visualScene() != PixelClockPresentationModel.Scene.LARGE
                || getWidth() <= 0
                || getHeight() <= 0) {
            return 0f;
        }
        float baseWidth = getWidth() * surface.baseWidthRatio;
        float dozingScale = presentation.dozing() ? surface.scale : 1f;
        float scale = surface.scale;
        float clockTop = ((1f - scale) * (1.82f * baseWidth) / 2f)
                + getHeight() * surface.topRatio + dp(surface.topDp);
        float centeredGap = ((1f - dozingScale) * (baseWidth * 1.82f) / 2f)
                + getHeight() * surface.topRatio;
        float dateTop = baseWidth * largeInfoWidthMultiplier() * dozingScale + centeredGap;
        float dateHeight = Math.max(dateGroup.getMeasuredHeight(), dp(26));
        float stackBottom = dateTop + dateHeight;
        ContextualAtAGlanceCard activeContextual =
                (presentation.dozing() || aodEntryContextualFadeOutActive)
                        ? ContextualAtAGlancePresentation.current(contextualGroup)
                        : ContextualAtAGlancePresentation.displayed(contextualGroup);
        if (activeContextual.isVisible()
                && !aodEntryContextualFadeOutActive) {
            float gapPx = activeContextual.hasSubtitle()
                    ? dp(14) : dp(PixelAodVisualStyle.LARGE_INFO_ROW_GAP_DP);
            float contextualHeight = Math.max(measureContextualHeightPx(activeContextual),
                    contextualFallbackHeightPx(activeContextual));
            stackBottom += gapPx + contextualHeight;
        }
        float shiftUp = 0f;
        if (!presentation.dozing()) {
            float widgetTopPx = findVisibleLockscreenWidgetTopInHostPx();
            if (!Float.isNaN(widgetTopPx)) {
                shiftUp = Math.max(shiftUp, PixelClockWidgetAvoidancePolicy.resolveVerticalShiftUpPx(
                        getHeight(), clockTop, stackBottom, widgetTopPx,
                        dp(PixelClockWidgetAvoidancePolicy.MIN_CLOCK_TOP_DP),
                        dp(PixelClockWidgetAvoidancePolicy.WIDGET_CLEARANCE_DP)));
            }
        }
        float udfpsTopOnScreenPx = PixelUdfpsController.lastObservedUdfpsIconTopOnScreenPx();
        if (!Float.isNaN(udfpsTopOnScreenPx)) {
            int[] hostLoc = new int[2];
            getLocationOnScreen(hostLoc);
            float udfpsTopInHostPx = udfpsTopOnScreenPx - hostLoc[1];
            shiftUp = Math.max(shiftUp,
                    PixelClockWidgetAvoidancePolicy.resolveBottomClearanceShiftUpPx(
                            getHeight(), clockTop, stackBottom, udfpsTopInHostPx,
                            PixelClockWidgetAvoidancePolicy.UDFPS_MIN_TOP_RATIO,
                            PixelClockWidgetAvoidancePolicy.UDFPS_MAX_TOP_RATIO,
                            dp(PixelClockWidgetAvoidancePolicy.MIN_CLOCK_TOP_DP),
                            dp(PixelClockWidgetAvoidancePolicy.UDFPS_CLEARANCE_DP)));
        }
        return shiftUp;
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
        if (PixelClockWidgetAvoidancePolicy.isLockscreenWidgetCandidate(
                view.getClass().getName(), idName)
                && hasVisibleWidgetContent(view)) {
            int[] loc = new int[2];
            view.getLocationOnScreen(loc);
            float topInHost = loc[1] - hostTopOnScreen;
            if (topInHost >= getHeight() * PixelClockWidgetAvoidancePolicy.MIN_WIDGET_TOP_RATIO
                    && topInHost <= getHeight() * PixelClockWidgetAvoidancePolicy.MAX_WIDGET_TOP_RATIO) {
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
            PixelClockGeometryPolicy.SurfaceTarget surface) {
        float width = getWidth();
        float height = getHeight();
        float baseWidth = width * surface.baseWidthRatio;
        float scale = surface.scale;
        float widgetShiftUp = resolveLockscreenWidgetShiftUpPx(surface);
        float top = ((1f - scale) * (1.82f * baseWidth) / 2f)
                + height * surface.topRatio + dp(surface.topDp) - widgetShiftUp;
        float centerX = width / 2f;
        if (isClassicClockStyle()) {
            float lineWidth = baseWidth * LARGE_LINE_WIDTH_RATIO * scale;
            float tracking = baseWidth * scale * surface.trackingFactor;
            float firstWidth = glyphWidth(glyphSet, 0) * scale;
            float secondWidth = glyphWidth(glyphSet, 1) * scale;
            float thirdWidth = glyphWidth(glyphSet, 2) * scale;
            float fourthWidth = glyphWidth(glyphSet, 3) * scale;
            float leftPairStart = centerX - (firstWidth + tracking + secondWidth) / 2f;
            float rightPairStart = centerX - (thirdWidth + tracking + fourthWidth) / 2f;
            float hitPadding = dpFloat(12f);
            largeClockHitBounds.set(
                    Math.min(leftPairStart, rightPairStart) - hitPadding,
                    top - hitPadding,
                    Math.max(leftPairStart + firstWidth + tracking + secondWidth,
                            rightPairStart + thirdWidth + tracking + fourthWidth) + hitPadding,
                    top + lineWidth * 2f + dpFloat(24f));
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
        Rect bounds = new Rect();
        float[] inkWidths = new float[4];
        float[] inkCenterOffsets = new float[4];
        float maxInkWidth = 0f;
        float maxInkHeight = 0f;
        for (int i = 0; i < 4; i++) {
            String digitText = String.valueOf(timeText.charAt(i));
            Paint paint = glyphSet.digits[i].getPaint();
            paint.getTextBounds(digitText, 0, digitText.length(), bounds);
            float inkWidth = bounds.width() * scale;
            float inkHeight = bounds.height() * scale;
            if (inkWidth <= 0f) {
                inkWidth = paint.measureText(digitText) * scale;
                inkCenterOffsets[i] = inkWidth * 0.5f;
            } else {
                inkCenterOffsets[i] = (bounds.left + bounds.right) * 0.5f * scale;
            }
            inkWidths[i] = inkWidth;
            maxInkWidth = Math.max(maxInkWidth, inkWidth);
            maxInkHeight = Math.max(maxInkHeight, inkHeight);
        }
        float cellWidth = PixelClockGeometryPolicy.resolveLargeDigitCellWidth(
                maxInkWidth,
                inkWidths[0] + inkWidths[1],
                inkWidths[2] + inkWidths[3],
                dpFloat(PixelClockGeometryPolicy.LARGE_DIGIT_MIN_PAIR_GAP_DP));
        float leftColumnCenter = centerX - cellWidth * 0.5f;
        float rightColumnCenter = centerX + cellWidth * 0.5f;
        float lineStep = maxInkHeight > 0f
                ? maxInkHeight + dpFloat(PixelClockGeometryPolicy.LARGE_DIGIT_VERTICAL_BUFFER_DP)
                : baseWidth * LARGE_LINE_WIDTH_RATIO * scale;
        float hitPadding = dpFloat(12f);
        float estimatedRowHeight = maxInkHeight > 0f
                ? maxInkHeight : baseWidth * LARGE_LINE_WIDTH_RATIO * scale;
        largeClockHitBounds.set(
                centerX - cellWidth - hitPadding,
                top - hitPadding,
                centerX + cellWidth + hitPadding,
                top + lineStep + estimatedRowHeight + dpFloat(24f));
        float burnX = presentation.dozing() ? burnInX : 0f;
        float burnY = presentation.dozing() ? burnInY : 0f;
        return new GlyphTarget[]{
                new GlyphTarget(leftColumnCenter - inkCenterOffsets[0] + burnX,
                        top + burnY, scale, 1f),
                new GlyphTarget(rightColumnCenter - inkCenterOffsets[1] + burnX,
                        top + burnY, scale, 1f),
                new GlyphTarget(leftColumnCenter - inkCenterOffsets[2] + burnX,
                        top + lineStep + burnY, scale, 1f),
                new GlyphTarget(rightColumnCenter - inkCenterOffsets[3] + burnX,
                        top + lineStep + burnY, scale, 1f),
                new GlyphTarget(centerX + burnX, top + lineStep / 2f + burnY,
                        LARGE_COLON_SCALE, 0f)
        };
    }

    private GlyphTarget[] calculateLineTargets(GlyphSet glyphSet,
            PixelClockGeometryPolicy.SurfaceTarget surface) {
        float width = getWidth();
        float lineWidth = width * PixelClockGeometryPolicy.LS_LARGE.baseWidthRatio
                * surface.scale;
        float tracking = -0.09f * lineWidth;
        float colonTracking = tracking * COMPACT_COLON_TRACKING_SCALE;
        float ltrCenter = width * surface.centerRatio + dp(surface.centerDp);
        float xCenter = PresentationLayoutDirectionPolicy.mirrorCenter(
                width, ltrCenter, isRtl());
        float y = getHeight() * surface.topRatio + dp(surface.topDp);
        if (!presentation.dozing()
                && presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL) {
            y += resolveCompactLockscreenNotificationLiftPx(glyphSet, surface, false);
        }
        float[] advances = new float[4];
        for (int i = 0; i < 4; i++) {
            advances[i] = glyphWidth(glyphSet, i) * surface.scale;
        }
        float colonWidth = glyphSet.colon.getPaint().measureText(COLON) * surface.scale;
        float burnX = presentation.dozing() ? burnInX : 0f;
        float burnY = presentation.dozing() ? burnInY : 0f;
        if (!isClassicClockStyle()) {
            float[] xs = PixelCompactClockAnchorPolicy.resolveProportionalLinePositions(
                    xCenter, advances, colonWidth);
            GlyphTarget[] targets = new GlyphTarget[]{
                    new GlyphTarget(xs[0] + burnX, y + burnY, surface.scale, 1f),
                    new GlyphTarget(xs[1] + burnX, y + burnY, surface.scale, 1f),
                    new GlyphTarget(xs[2] + burnX, y + burnY, surface.scale, 1f),
                    new GlyphTarget(xs[3] + burnX, y + burnY, surface.scale, 1f),
                    new GlyphTarget(xs[4] + burnX, y + burnY, surface.scale, 1f)
            };
            return alignCompactAodClockTargets(glyphSet, targets, burnX);
        }
        float[] leftCorrections = new float[4];
        float[] rightCorrections = new float[4];
        for (int i = 0; i < 4; i++) {
            char digit = timeText.charAt(i);
            leftCorrections[i] = PixelClockGlyphCorrection.leftTrimOffset(digit, lineWidth);
            rightCorrections[i] = PixelClockGlyphCorrection.rightSideExpansion(digit, lineWidth);
        }
        float anchorDigitWidth = glyphSet.digits[0].getPaint().measureText(
                PixelCompactClockAnchorPolicy.ANCHOR_DIGIT) * surface.scale;
        float start = PixelCompactClockAnchorPolicy.centeredStart(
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
        if (presentation.visualScene() != PixelClockPresentationModel.Scene.SMALL
                || targets == null || targets.length == 0) {
            return targets;
        }
        float clockLeft = compactClockLeft(glyphSet, targets, burnX);
        float clockRight = compactClockRight(glyphSet, targets, burnX);
        boolean rtl = isRtl();
        float leadingInset = isClassicClockStyle()
                ? dp(PixelAodVisualStyle.COMPACT_CLOCK_GLYPH_LEADING_INSET_DP)
                : compactClockLeadingInkInset(glyphSet, targets, rtl);
        float shiftX = PixelClockGeometryPolicy.resolveCompactAodClockAlignmentShift(
                getWidth(), clockLeft, clockRight,
                leadingInset,
                dp(PixelClockGeometryPolicy.AOD_SMALL_PAINTED_LEADING_DP), rtl);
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
                || presentation.visualScene() != PixelClockPresentationModel.Scene.SMALL) {
            return 0f;
        }
        if (isClassicClockStyle()) {
            return dp(PixelClockGeometryPolicy.AOD_SMALL_CLASSIC.topDp
                    - PixelClockGeometryPolicy.LS_SMALL_CLASSIC.topDp);
        }
        return dp(PixelClockGeometryPolicy.AOD_SMALL.topDp
                - PixelClockGeometryPolicy.LS_SMALL.topDp);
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

    private float compactClockLeadingInkInset(GlyphSet glyphSet, GlyphTarget[] targets,
            boolean rtl) {
        if (glyphSet == null || targets == null || targets.length < 4 || timeText.length() < 4) {
            return dp(PixelAodVisualStyle.COMPACT_CLOCK_GLYPH_LEADING_INSET_DP);
        }
        Rect bounds = new Rect();
        int index = rtl ? 3 : 0;
        String digitText = String.valueOf(timeText.charAt(index));
        Paint paint = glyphSet.digits[index].getPaint();
        paint.getTextBounds(digitText, 0, digitText.length(), bounds);
        if (bounds.width() <= 0) {
            return dp(PixelAodVisualStyle.COMPACT_CLOCK_GLYPH_LEADING_INSET_DP);
        }
        float scale = targets[index].scale;
        if (!rtl) {
            return Math.max(0f, bounds.left * scale);
        }
        float advance = paint.measureText(digitText) * scale;
        return Math.max(0f, advance - bounds.right * scale);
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
            return presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE
                    ? largeSet : compactSet;
        }
        return presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE
                ? aodLargeSet : aodCompactSet;
    }

    /**
     * ROM TextAnimator keeps one persistent glyph view alive while its variable-font style
     * changes. Keep horizontal metric cells tied to the corresponding lockscreen scene so a
     * weight-only LS-to-AOD handoff cannot reflow digit slots after the visible weight morph.
     * Large-to-Small still changes metric sets normally; only the doze weight variant is frozen.
     */
    private boolean isClassicClockStyle() {
        return PixelAodSettings.isClassicClockStyle(getContext());
    }

    private float largeInfoWidthMultiplier() {
        return isClassicClockStyle()
                ? CLASSIC_LARGE_INFO_WIDTH_MULTIPLIER : LARGE_INFO_WIDTH_MULTIPLIER;
    }

    private float largeInfoSideGapDp() {
        return isClassicClockStyle()
                ? CLASSIC_LARGE_INFO_SIDE_GAP_DP : LARGE_INFO_SIDE_GAP_DP;
    }

    private GlyphSet metricGlyphSet() {
        PixelClockFontPolicy.FallbackSet metricSet = PixelClockFontPolicy.metricSetFor(
                presentation.visualScene(), presentation.dozing(), morphRuntime != null,
                isClassicClockStyle());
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

    private float compactInfoYRatio() {
        if (isClassicClockStyle()) {
            return PixelClockGeometryPolicy.CLASSIC_INFO_Y_RATIO;
        }
        return useClassicLowerCompactAnchors()
                ? PixelClockGeometryPolicy.LOWER_INFO_Y_RATIO
                : PixelClockGeometryPolicy.INFO_Y_RATIO;
    }

    private float compactInfoYOffsetDp() {
        if (isClassicClockStyle()) {
            return PixelClockGeometryPolicy.CLASSIC_INFO_Y_OFFSET_DP;
        }
        return useClassicLowerCompactAnchors()
                ? PixelClockGeometryPolicy.LOWER_INFO_Y_OFFSET_DP
                : PixelClockGeometryPolicy.INFO_Y_OFFSET_DP;
    }

    private boolean useClassicLowerCompactAnchors() {
        if (isClassicClockStyle()) {
            return true;
        }
        if (PixelAodSettings.getBoolean(getContext(),
                PixelAodSettings.KEY_RAISE_LOCKSCREEN_NOTIFICATIONS, true)) {
            return false;
        }
        PixelClockPresentationModel.AodContent content = presentation.content();
        boolean mediaActive = content != null
                && content.kind() == PixelClockPresentationModel.AodContent.Kind.MEDIA;
        return !mediaActive;
    }

    private PixelClockGeometryPolicy.SurfaceTarget currentSurfaceTarget() {
        boolean classicStyle = isClassicClockStyle();
        boolean classicCompact = useClassicLowerCompactAnchors();
        if (presentation.dozing()) {
            if (presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE) {
                return classicStyle
                        ? PixelClockGeometryPolicy.AOD_LARGE_CLASSIC
                        : PixelClockGeometryPolicy.AOD_LARGE;
            }
            if (classicStyle) {
                return PixelClockGeometryPolicy.AOD_SMALL_CLASSIC;
            }
            return classicCompact
                    ? PixelClockGeometryPolicy.AOD_SMALL_LOWER
                    : PixelClockGeometryPolicy.AOD_SMALL;
        }
        switch (presentation.visualScene()) {
            case LARGE:
                return classicStyle
                        ? PixelClockGeometryPolicy.LS_LARGE_CLASSIC
                        : PixelClockGeometryPolicy.LS_LARGE;
            case IMMERSED:
                return PixelClockGeometryPolicy.LS_IMMERSED;
            case SMALL:
            default:
                if (classicStyle) {
                    return PixelClockGeometryPolicy.LS_SMALL_CLASSIC;
                }
                return classicCompact
                        ? PixelClockGeometryPolicy.LS_SMALL_LOWER
                        : PixelClockGeometryPolicy.LS_SMALL;
        }
    }

    private String currentSurfaceName() {
        if (presentation.dozing()) {
            return presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE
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
        applyClockColors(false);
    }

    private void applyClockColors(boolean animate) {
        int lockscreenColor = PixelClockVisualStylePolicy.clockColor(
                presentation.visualScene(), false, monetColor, aodMonetColor);
        int aodColor = PixelClockVisualStylePolicy.clockColor(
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
        boolean classicStyle = isClassicClockStyle();
        if (PixelClockContextualLayoutPolicy.contextualSurfaceEnabled(
                presentation.dozing(), presentation.visualScene())) {
            int contextualColor = PixelClockVisualStylePolicy.contextualAccentColor(
                    presentation.visualScene(), presentation.dozing(), monetColor, aodMonetColor,
                    classicStyle);
            applyContextualAccentColor(contextualColor, animate);
            ContextualAtAGlanceCard displayedCard =
                    ContextualAtAGlancePresentation.displayed(contextualGroup);
            float contextualAlpha = PixelClockVisualStylePolicy.contextualContentAlpha(
                    displayedCard.isVisible());
            contextualTitleView.setAlpha(contextualAlpha);
            contextualView.setAlpha(contextualAlpha);
            contextualIconView.setAlpha(contextualAlpha);
        }
        // ContextualAtAGlancePresentation owns AOD-only leave styling. In a non-dozing frame the
        // row may still be visually fading out even though its target tag is already NONE; do not
        // repaint those old pixels with the lockscreen accent before they disappear.
        applyNotificationOverflowAppearance();
        mediaTitleView.setTextColor(Color.WHITE);
        mediaArtistView.setTextColor(Color.WHITE);
        mediaAppIconView.setImageTintList(ColorStateList.valueOf(Color.WHITE));
    }

    private void applyContextualAccentColor(int targetColor, boolean animate) {
        if (contextualColorAnimator != null) {
            contextualColorAnimator.cancel();
            contextualColorAnimator = null;
        }
        boolean canAnimate = animate && SystemAnimationScalePolicy.shouldAnimate(true)
                && contextualGroup.getVisibility() == VISIBLE
                && contextualGroup.getAlpha() > 0.01f
                && appliedContextualAccentColor != Color.TRANSPARENT
                && appliedContextualAccentColor != targetColor;
        if (!canAnimate) {
            appliedContextualAccentColor = targetColor;
            ContextualAtAGlancePresentation.restyleDisplayed(
                    contextualGroup, contextualTitleView, contextualIconView, contextualView,
                    targetColor, targetColor);
            return;
        }
        int startColor = appliedContextualAccentColor;
        android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofObject(
                new android.animation.ArgbEvaluator(), startColor, targetColor);
        anim.setDuration(TARGET_TRANSITION_MS);
        anim.setInterpolator(motionInterpolator);
        anim.addUpdateListener(animator -> {
            int color = (Integer) animator.getAnimatedValue();
            appliedContextualAccentColor = color;
            ContextualAtAGlancePresentation.restyleDisplayed(
                    contextualGroup, contextualTitleView, contextualIconView, contextualView,
                    color, color);
        });
        anim.start();
        contextualColorAnimator = anim;
    }

    private String currentClockVariation(PixelClockPresentationModel.Scene scene, boolean dozing) {
        float lockscreenWeight = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_LOCKSCREEN_WEIGHT,
                PixelAodSettings.DEFAULT_LOCKSCREEN_WEIGHT);
        float aodWeight = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_AOD_WEIGHT,
                PixelAodSettings.DEFAULT_AOD_WEIGHT);
        float width = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_CLOCK_WIDTH, PixelAodSettings.DEFAULT_CLOCK_WIDTH);
        float roundness = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_CLOCK_ROUNDNESS, PixelAodSettings.DEFAULT_CLOCK_ROUNDNESS);
        return PixelClockFontPolicy.variationFor(
                scene, dozing, lockscreenWeight, aodWeight, width, roundness,
                isClassicClockStyle());
    }

    void refreshStyleFromSettings(String source) {
        String clockStyle = PixelAodSettings.getString(getContext(),
                PixelAodSettings.KEY_CLOCK_STYLE,
                PixelAodSettings.CLOCK_STYLE_ANDROID_17);
        String largeVar = currentClockVariation(PixelClockPresentationModel.Scene.LARGE, false);
        String smallVar = currentClockVariation(PixelClockPresentationModel.Scene.SMALL, false);
        String aodLargeVar = currentClockVariation(PixelClockPresentationModel.Scene.LARGE, true);
        String aodSmallVar = currentClockVariation(PixelClockPresentationModel.Scene.SMALL, true);
        String colorMode = PixelAodSettings.getString(getContext(),
                PixelAodSettings.KEY_CLOCK_COLOR_MODE,
                PixelAodSettings.CLOCK_COLOR_MODE_DYNAMIC);
        float notificationGapDp = LockscreenNotificationClearancePolicy.clampGapDp(
                PixelAodSettings.getFloat(getContext(),
                        PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_GAP,
                        PixelAodSettings.DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP));
        boolean burnInDisabled = PixelAodSettings.getBoolean(getContext(),
                PixelAodSettings.KEY_DISABLE_BURN_IN_OFFSET, false);
        boolean raiseLockscreenNotifications = PixelAodSettings.getBoolean(getContext(),
                PixelAodSettings.KEY_RAISE_LOCKSCREEN_NOTIFICATIONS, true);
        String overflowStyle = PixelAodSettings.getString(getContext(),
                PixelAodSettings.KEY_NOTIFICATION_OVERFLOW_STYLE,
                PixelAodSettings.NOTIFICATION_OVERFLOW_STYLE_PLUS_COUNT);
        boolean coloredIcons = PixelAodSettings.getBoolean(getContext(),
                PixelAodSettings.KEY_COLORED_NOTIFICATION_ICONS, false);
        String signature = clockStyle + "|" + largeVar + "|" + smallVar + "|" + aodLargeVar + "|"
                + aodSmallVar + "|" + colorMode + "|" + notificationGapDp + "|"
                + burnInDisabled + "|" + raiseLockscreenNotifications + "|" + overflowStyle
                + "|" + coloredIcons;
        refreshBatteryText();
        if (signature.equals(lastStyleSettingsSignature)) {
            return;
        }
        boolean firstInit = lastStyleSettingsSignature == null;
        lastStyleSettingsSignature = signature;
        syncLargeSetFontFeatures(
                presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE);
        applyGlyphSetVariation(largeSet, largeVar);
        applyGlyphSetVariation(compactSet, smallVar);
        applyGlyphSetVariation(aodLargeSet, aodLargeVar);
        applyGlyphSetVariation(aodCompactSet, aodSmallVar);
        if (morphRuntime != null) {
            morphRuntime.prewarmSelfContainedTransitionPairs(
                    aodLargeVar, largeVar, aodSmallVar, smallVar);
        }
        if (!firstInit) {
            stableLargeForecastContentWidthPx = Float.NaN;
            informationShadowApplied = null;
            if (clockBaseWidth > 0) {
                setClockBaseSize(clockBaseWidth * PixelClockGeometryPolicy.LS_LARGE.baseWidthRatio);
            }
            if (!isTransitionActive()) {
                appliedGlyphTargets.clear();
                appliedInformationTargets.clear();
            }
            diagnosticSource = source == null ? "settings-style-refresh" : source;
            if (!lastNotificationIcons.isEmpty()) {
                setNotificationIcons(lastNotificationIcons);
            }
            updateInformationShadow();
            updateMonetColor();
            scheduleApplyTargets(false);
            LockscreenStackPositionController.requestRefresh("clock-style-refresh");
        }
    }

    private void applyGlyphSetVariation(GlyphSet glyphSet, String variation) {
        if (glyphSet == null || variation == null) {
            return;
        }
        Typeface typeface = PixelClockFontLoader.buildCustomFont(getContext(), variation);
        for (TextView digit : glyphSet.digits) {
            if (typeface != null) {
                digit.setTypeface(typeface);
            }
            digit.setFontVariationSettings(variation);
        }
        if (typeface != null) {
            glyphSet.colon.setTypeface(typeface);
        }
        glyphSet.colon.setFontVariationSettings(variation);
    }

    private void applyMorphStyle(boolean animate, long duration) {
        if (!animate && (fidgetInProgress || chargeAnimationInProgress)
                && transientMorphScene == presentation.visualScene()
                && transientMorphDozing == presentation.dozing()) {
            return;
        }
        if (fidgetInProgress || chargeAnimationInProgress) {
            fidgetInProgress = false;
            chargeAnimationInProgress = false;
        }
        String variation = currentClockVariation(presentation.visualScene(),
                presentation.dozing());
        int color = PixelClockVisualStylePolicy.clockColor(presentation.visualScene(),
                presentation.dozing(), monetColor, aodMonetColor);
        if (morphRuntime != null && morphRuntime.isSelfContained() && motionInterpolator != null) {
            List<PixelClockRomTextAnimatorRuntime.Bridge> groupBridges = new ArrayList<>(5);
            boolean allReady = true;
            boolean anyChanged = false;
            for (TextView digit : largeSet.digits) {
                if (!(digit instanceof PixelClockMorphingGlyphView)) {
                    allReady = false;
                    break;
                }
                PixelClockMorphingGlyphView glyph = (PixelClockMorphingGlyphView) digit;
                PixelClockRomTextAnimatorRuntime.Bridge bridge = glyph.morphBridge();
                if (bridge == null) {
                    allReady = false;
                    break;
                }
                if (!glyph.matchesMorphTarget(variation, color)) {
                    anyChanged = true;
                }
                groupBridges.add(bridge);
            }
            if (allReady && largeSet.colon instanceof PixelClockMorphingGlyphView) {
                PixelClockMorphingGlyphView colonGlyph =
                        (PixelClockMorphingGlyphView) largeSet.colon;
                PixelClockRomTextAnimatorRuntime.Bridge colonBridge = colonGlyph.morphBridge();
                if (colonBridge != null) {
                    if (!colonGlyph.matchesMorphTarget(variation, color)) {
                        anyChanged = true;
                    }
                    groupBridges.add(colonBridge);
                } else {
                    allReady = false;
                }
            } else {
                allReady = false;
            }
            if (allReady) {
                if (!anyChanged) {
                    return;
                }
                for (TextView digit : largeSet.digits) {
                    ((PixelClockMorphingGlyphView) digit).recordMorphTarget(variation, color);
                }
                ((PixelClockMorphingGlyphView) largeSet.colon).recordMorphTarget(variation, color);
                morphRuntime.animateSelfContainedGroup(
                        groupBridges,
                        new PixelClockFontPolicy.MorphStyleSpec(
                                variation, color, animate, duration),
                        motionInterpolator);
                return;
            }
        }
        for (TextView digit : largeSet.digits) {
            if (digit instanceof PixelClockMorphingGlyphView) {
                ((PixelClockMorphingGlyphView) digit).setMorphStyle(variation, color, animate,
                        duration, motionInterpolator);
            }
        }
        if (largeSet.colon instanceof PixelClockMorphingGlyphView) {
            ((PixelClockMorphingGlyphView) largeSet.colon).setMorphStyle(variation, color,
                    animate, duration, motionInterpolator);
        }
    }

    private void updateInformationShadow() {
        boolean apply = PixelClockVisualStylePolicy.shouldApplyInformationShadow(
                presentation.visualScene(), presentation.dozing(), presentation.partialAod(),
                presentation.content().kind() == PixelClockPresentationModel.AodContent.Kind.MEDIA,
                isClassicClockStyle());
        if (informationShadowApplied != null && informationShadowApplied == apply) {
            return;
        }
        informationShadowApplied = apply;
        float radius = apply ? dp(PixelClockVisualStylePolicy.INFORMATION_SHADOW_RADIUS_DP) : 0f;
        float dy = apply ? dp(PixelClockVisualStylePolicy.INFORMATION_SHADOW_DY_DP) : 0f;
        int color = apply ? PixelClockVisualStylePolicy.INFORMATION_SHADOW_COLOR : 0;
        dateView.setShadowLayer(radius, 0f, dy, color);
        weekView.setShadowLayer(radius, 0f, dy, color);
        weatherView.setShadowLayer(radius, 0f, dy, color);
        alarmView.setShadowLayer(radius, 0f, dy, color);
        contextualTitleView.setShadowLayer(radius, 0f, dy, color);
        contextualView.setShadowLayer(radius, 0f, dy, color);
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
        int fallback = PixelClockVisualStylePolicy.LOCKSCREEN_FALLBACK_CLOCK_COLOR;
        int lightTone90 = resolveSystemColor(COLOR_SYSTEM_ACCENT1_100_LIGHT, 0);
        int defaultTone90 = resolveSystemColor(COLOR_SYSTEM_ACCENT1_100, 0);
        int systemTone90 = PixelClockMonetColorPolicy.selectSystemTone90(
                lightTone90, defaultTone90);
        int wallpaperSeed = resolveWallpaperSeedColor();
        int tone90 = PixelClockMonetColorPolicy.resolveClockMonetTone90(
                systemTone90, wallpaperSeed, fallback);
        setMonetColors(tone90, tone90);
    }

    private void registerWallpaperColorsListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1 || wallpaperColorsListener != null) {
            return;
        }
        try {
            WallpaperManager wm = WallpaperManager.getInstance(getContext());
            if (wm == null) {
                return;
            }
            WallpaperManager.OnColorsChangedListener listener = (colors, which) -> {
                if ((which & (WallpaperManager.FLAG_LOCK | WallpaperManager.FLAG_SYSTEM)) != 0) {
                    post(this::updateMonetColor);
                }
            };
            wm.addOnColorsChangedListener(listener, null);
            wallpaperColorsListener = listener;
        } catch (Throwable ignored) {
        }
    }

    private void unregisterWallpaperColorsListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1 || wallpaperColorsListener == null) {
            return;
        }
        try {
            WallpaperManager wm = WallpaperManager.getInstance(getContext());
            if (wm != null) {
                wm.removeOnColorsChangedListener(wallpaperColorsListener);
            }
        } catch (Throwable ignored) {
        } finally {
            wallpaperColorsListener = null;
        }
    }

    private void applyNotificationOverflowAppearance() {
        boolean classicStyle = isClassicClockStyle();
        int overflowColor = PixelClockVisualStylePolicy.notificationOverflowColor(
                classicStyle
                        ? PixelAodTypography.resolveMaterialInfoColor(getContext())
                        : Color.WHITE);
        notificationOverflowView.setTextColor(overflowColor);
        if (notificationOverflowDotMode) {
            int dotColor = (overflowColor & 0x00FFFFFF) | 0xB3000000;
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(dotColor);
            notificationOverflowView.setBackground(dot);
        } else {
            notificationOverflowView.setBackground(null);
        }
    }

    private int resolveWallpaperSeedColor() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            return 0;
        }
        try {
            WallpaperManager wm = WallpaperManager.getInstance(getContext());
            if (wm == null) {
                return 0;
            }
            int seed = firstChromaticWallpaperColor(
                    wm.getWallpaperColors(WallpaperManager.FLAG_LOCK));
            if (seed != 0) {
                return seed;
            }
            return firstChromaticWallpaperColor(
                    wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int firstChromaticWallpaperColor(WallpaperColors colors) {
        if (colors == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            return 0;
        }
        Color[] candidates = new Color[] {
                colors.getPrimaryColor(),
                colors.getSecondaryColor(),
                colors.getTertiaryColor()
        };
        for (Color candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            int argb = candidate.toArgb();
            if (!PixelClockMonetColorPolicy.isAchromatic(argb)) {
                return argb;
            }
        }
        return 0;
    }

    private void refreshDndIcon(boolean scheduleTargets) {
        boolean active = PixelDndIconPolicy.queryDndActive(getContext());
        int desiredVisibility = active ? VISIBLE : GONE;
        if (active == lastDndActive && dndIconView.getVisibility() == desiredVisibility) {
            return;
        }
        lastDndActive = active;
        dndIconView.setVisibility(desiredVisibility);
        dateGroup.requestLayout();
        if (scheduleTargets) {
            updateAccessibilitySemantics();
            scheduleApplyTargets(false);
        }
    }

    private void refreshNextAlarm(boolean scheduleTargets) {
        String label = PixelNextAlarmPolicy.queryNextAlarmLabel(
                getContext(), System.currentTimeMillis());
        int desiredVisibility = TextUtils.isEmpty(label) ? GONE : VISIBLE;
        if (TextUtils.equals(label, lastNextAlarmLabel)
                && alarmView.getVisibility() == desiredVisibility
                && alarmIconView.getVisibility() == desiredVisibility) {
            return;
        }
        lastNextAlarmLabel = label == null ? "" : label;
        alarmView.setText(lastNextAlarmLabel);
        alarmView.setVisibility(desiredVisibility);
        alarmIconView.setVisibility(desiredVisibility);
        updateAlarmIconLeadingGap();
        weatherGroup.requestLayout();
        if (scheduleTargets) {
            updateAccessibilitySemantics();
            scheduleApplyTargets(false);
        }
    }

    private void updateAlarmIconLeadingGap() {
        ViewGroup.LayoutParams raw = alarmIconView.getLayoutParams();
        if (!(raw instanceof LinearLayout.LayoutParams)) {
            return;
        }
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) raw;
        boolean hasWeather = weatherView.getVisibility() == VISIBLE
                || weatherIconView.getVisibility() == VISIBLE;
        int desiredStart = hasWeather ? dp(PixelNextAlarmPolicy.GROUP_START_GAP_DP) : 0;
        if (params.getMarginStart() != desiredStart) {
            params.setMarginStart(desiredStart);
            alarmIconView.setLayoutParams(params);
        }
    }

    private int resolveSystemColor(String name, int fallback) {
        try {
            int id = getResources().getIdentifier(name, "color", "android");
            return id == 0 ? fallback : getResources().getColor(id, getContext().getTheme());
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private void updateBurnInForPresentation() {
        if (!presentation.dozing()
                || (systemManagedBurnInAllowed
                && OosAodHandoffProfile.usesSystemManagedBurnIn(Build.DISPLAY))
                || PixelAodSettings.getBoolean(
                getContext(), PixelAodSettings.KEY_DISABLE_BURN_IN_OFFSET, false)) {
            burnInX = 0f;
            burnInY = 0f;
            return;
        }
        if (manualBurnIn) {
            return;
        }
        PixelClockBurnInPolicy.Offset offset = PixelClockBurnInPolicy.computeNativeOffset(
                System.currentTimeMillis(), dpFloat(1f));
        float prevX = burnInX;
        float prevY = burnInY;
        burnInX = offset.xPx;
        burnInY = offset.yPx;
        if (prevX != burnInX || prevY != burnInY) {
            PixelAodLog.log("Pixel host burn-in offset x=" + Math.round(burnInX)
                    + " y=" + Math.round(burnInY)
                    + " scene=" + presentation.visualScene()
                    + " partialAod=" + presentation.partialAod());
        }
    }

    private static float centeredBurnInOffset(long value, float amplitude, long period) {
        float phase = (value % period) / (period / 2f);
        if (phase > 1f) {
            phase = 2f - phase;
        }
        return ((phase * 2f) - 1f) * amplitude;
    }

    private void applyDataForContent(PixelClockPresentationModel.AodContent content) {
        aodData = dataForContent(content);
    }

    private AodData dataForContent(PixelClockPresentationModel.AodContent content) {
        PixelClockPresentationModel.AodContent normalized = normalizeContent(content);
        if (normalized.kind() == PixelClockPresentationModel.AodContent.Kind.MEDIA) {
            return new AodData(normalized, mediaTitleView.getText(), mediaArtistView.getText(),
                    mediaAppIconView.getDrawable());
        }
        return new AodData(normalized, "", "", null);
    }

    private static PixelClockPresentationModel.AodContent normalizeContent(
            PixelClockPresentationModel.AodContent content) {
        return content == null ? PixelClockPresentationModel.AodContent.none() : content;
    }

    private static PixelClockPresentationModel.Scene partialSceneFor(
            PixelClockPresentationModel.AodContent content) {
        return normalizeContent(content).kind()
                == PixelClockPresentationModel.AodContent.Kind.NONE
                ? PixelClockPresentationModel.Scene.LARGE
                : PixelClockPresentationModel.Scene.SMALL;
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

        String weatherDescription = KeyguardAccessibilitySemantics.join(
                weatherView.getVisibility() == VISIBLE ? weatherView.getText() : "",
                alarmView.getVisibility() == VISIBLE ? alarmView.getText() : "");
        updateSemanticUnit(weatherGroup,
                hasVisibleWeatherGroupRow() && !weatherDescription.isEmpty(),
                weatherDescription);

        ContextualAtAGlanceCard contextualCard =
                ContextualAtAGlancePresentation.current(contextualGroup);
        String contextualDescription = KeyguardAccessibilitySemantics.join(
                contextualTitleView.getText(), contextualView.getText());
        updateSemanticUnit(contextualGroup,
                contextualCard.isVisible() && contextualGroup.getVisibility() == VISIBLE
                        && !contextualDescription.isEmpty(),
                contextualDescription);

        boolean mediaVisible = presentation.dozing() && presentation.partialAod()
                && presentation.content().kind()
                == PixelClockPresentationModel.AodContent.Kind.MEDIA;
        String mediaDescription = KeyguardAccessibilitySemantics.join(
                mediaTitleView.getText(), mediaArtistView.getText());
        updateSemanticUnit(mediaGroup, mediaVisible && !mediaDescription.isEmpty(),
                mediaDescription);

        boolean liveUpdateVisible = presentation.dozing() && presentation.partialAod()
                && liveUpdateView.hasContent()
                && (presentation.content().kind()
                == PixelClockPresentationModel.AodContent.Kind.LIVE_UPDATE
                || presentation.content().hasLiveUpdate());
        String liveUpdateDescription = liveUpdateView.accessibleDescription();
        updateSemanticUnit(liveUpdateView,
                liveUpdateVisible && !TextUtils.isEmpty(liveUpdateDescription),
                liveUpdateDescription);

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
        String variation = PixelClockFontPolicy.informationVariation(weight, rounded);
        Typeface typeface = PixelClockFontLoader.buildCustomFont(getContext(), variation);
        view.setTypeface(typeface != null ? typeface : Typeface.DEFAULT);
        view.setFontVariationSettings(variation);
        view.setClickable(false);
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    PixelSmartspaceTapPolicy.Target hitTestLockscreenSmartspace(float rawX, float rawY) {
        if (presentation.dozing() || isTransitionActive() || getVisibility() != VISIBLE
                || !isShown() || !hasEffectiveVisibleAlpha(this, 0.5f)) {
            return PixelSmartspaceTapPolicy.Target.NONE;
        }
        PixelSmartspaceTapPolicy.Target exact = hitTestLockscreenSmartspaceWithPad(rawX, rawY, 0f);
        if (exact != PixelSmartspaceTapPolicy.Target.NONE) {
            return exact;
        }
        return hitTestLockscreenSmartspaceWithPad(rawX, rawY, dpFloat(5f));
    }

    private PixelSmartspaceTapPolicy.Target hitTestLockscreenSmartspaceWithPad(
            float rawX, float rawY, float pad) {
        ContextualAtAGlanceCard displayedCard =
                ContextualAtAGlancePresentation.displayed(contextualGroup);
        if (displayedCard.isVisible() && contextualGroup.getVisibility() == VISIBLE
                && contextualGroup.getAlpha() > 0.3f
                && hitViewOnScreen(contextualGroup, rawX, rawY, pad)) {
            PixelSmartspaceTapPolicy.Target ctxTarget =
                    PixelSmartspaceTapPolicy.resolveContextualTarget(displayedCard.kind);
            if (ctxTarget != PixelSmartspaceTapPolicy.Target.NONE) {
                return ctxTarget;
            }
        }
        if (weatherGroup.getVisibility() == VISIBLE && weatherGroup.getAlpha() > 0.3f) {
            boolean alarmShown = alarmView.getVisibility() == VISIBLE
                    && !TextUtils.isEmpty(alarmView.getText());
            if (alarmShown && (hitViewOnScreen(alarmView, rawX, rawY, pad)
                    || (alarmIconView.getVisibility() == VISIBLE
                    && hitViewOnScreen(alarmIconView, rawX, rawY, pad)))) {
                return PixelSmartspaceTapPolicy.Target.ALARM;
            }
            boolean weatherShown = weatherView.getVisibility() == VISIBLE
                    && !TextUtils.isEmpty(weatherView.getText());
            if (weatherShown && (hitViewOnScreen(weatherView, rawX, rawY, pad)
                    || (weatherIconView.getVisibility() == VISIBLE
                    && hitViewOnScreen(weatherIconView, rawX, rawY, pad)))) {
                return PixelSmartspaceTapPolicy.Target.WEATHER;
            }
        }
        if (dateGroup.getVisibility() == VISIBLE && dateGroup.getAlpha() > 0.3f
                && hitViewOnScreen(dateGroup, rawX, rawY, pad)) {
            return PixelSmartspaceTapPolicy.Target.DATE;
        }
        if (presentation.visualScene() == PixelClockPresentationModel.Scene.SMALL) {
            GlyphSet smallSet = morphRuntime != null ? largeSet : compactSet;
            if (smallSet != null) {
                for (TextView digit : smallSet.digits) {
                    if (digit != null && digit.getVisibility() == VISIBLE && digit.getAlpha() > 0.3f
                            && hitViewOnScreen(digit, rawX, rawY, pad)) {
                        return PixelSmartspaceTapPolicy.Target.CLOCK;
                    }
                }
                if (smallSet.colon != null && smallSet.colon.getVisibility() == VISIBLE
                        && smallSet.colon.getAlpha() > 0.3f
                        && hitViewOnScreen(smallSet.colon, rawX, rawY, pad)) {
                    return PixelSmartspaceTapPolicy.Target.CLOCK;
                }
            }
        }
        return PixelSmartspaceTapPolicy.Target.NONE;
    }

    private static boolean hasEffectiveVisibleAlpha(View view, float minAlpha) {
        float alpha = 1f;
        View current = view;
        while (current != null) {
            if (current.getVisibility() != VISIBLE) {
                return false;
            }
            alpha *= current.getAlpha();
            if (alpha < minAlpha) {
                return false;
            }
            android.view.ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return true;
    }

    private static boolean hitViewOnScreen(View view, float rawX, float rawY, float padPx) {
        if (view == null || view.getVisibility() != VISIBLE
                || view.getWidth() <= 0 || view.getHeight() <= 0) {
            return false;
        }
        int[] loc = new int[2];
        view.getLocationOnScreen(loc);
        float width = view.getWidth() * Math.max(0.1f, view.getScaleX());
        float height = view.getHeight() * Math.max(0.1f, view.getScaleY());
        return rawX >= (loc[0] - padPx)
                && rawX <= (loc[0] + width + padPx)
                && rawY >= (loc[1] - padPx)
                && rawY <= (loc[1] + height + padPx);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event != null
                && event.getActionMasked() == MotionEvent.ACTION_DOWN
                && !presentation.dozing()
                && presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE
                && !isTransitionActive()
                && !fidgetInProgress
                && !chargeAnimationInProgress
                && getVisibility() == VISIBLE
                && getAlpha() > 0.5f
                && !largeClockHitBounds.isEmpty()
                && largeClockHitBounds.contains(event.getX(), event.getY())) {
            triggerLargeClockFidget();
        }
        return super.dispatchTouchEvent(event);
    }

    private void triggerLargeClockFidget() {
        performLargeClockFidgetHaptics();
        if (!SystemAnimationScalePolicy.shouldAnimate(true)) {
            return;
        }
        String restVariation = currentClockVariation(
                PixelClockPresentationModel.Scene.LARGE, false);
        String peakVariation = currentLargeClockFidgetVariation();
        int color = PixelClockVisualStylePolicy.clockColor(
                PixelClockPresentationModel.Scene.LARGE, false, monetColor, aodMonetColor);
        transientMorphScene = PixelClockPresentationModel.Scene.LARGE;
        transientMorphDozing = false;
        if (morphRuntime != null) {
            fidgetInProgress = true;
            final int[] remaining = new int[]{largeSet.digits.length};
            int startedCount = 0;
            for (TextView digit : largeSet.digits) {
                if (digit instanceof PixelClockMorphingGlyphView) {
                    boolean started = ((PixelClockMorphingGlyphView) digit).playTransientMorph(
                            peakVariation, restVariation, color,
                            PixelClockFontPolicy.FIDGET_HALF_DURATION_MS, fidgetInterpolator,
                            () -> {
                                remaining[0]--;
                                if (remaining[0] <= 0) {
                                    fidgetInProgress = false;
                                }
                            });
                    if (started) {
                        startedCount++;
                    }
                }
            }
            if (startedCount == 0) {
                fidgetInProgress = false;
            }
            return;
        }
        fidgetInProgress = true;
        applyGlyphSetVariation(largeSet, peakVariation);
        postDelayed(() -> {
            if (!presentation.dozing()
                    && presentation.visualScene() == PixelClockPresentationModel.Scene.LARGE) {
                applyGlyphSetVariation(largeSet, restVariation);
            }
            fidgetInProgress = false;
        }, PixelClockFontPolicy.FIDGET_HALF_DURATION_MS);
    }

    private String currentLargeClockFidgetVariation() {
        float lockscreenWeight = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_LOCKSCREEN_WEIGHT,
                PixelAodSettings.DEFAULT_LOCKSCREEN_WEIGHT);
        float width = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_CLOCK_WIDTH, PixelAodSettings.DEFAULT_CLOCK_WIDTH);
        float roundness = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_CLOCK_ROUNDNESS, PixelAodSettings.DEFAULT_CLOCK_ROUNDNESS);
        return PixelClockFontPolicy.fidgetVariationFor(lockscreenWeight, width, roundness);
    }

    private void triggerChargeClockAnimation() {
        if (!SystemAnimationScalePolicy.shouldAnimate(true)
                || isTransitionActive()
                || fidgetInProgress
                || chargeAnimationInProgress
                || getVisibility() != VISIBLE
                || getAlpha() <= 0.5f) {
            PixelAodLog.i("Pixel clock charge animation skipped"
                    + " transition=" + isTransitionActive()
                    + " fidget=" + fidgetInProgress
                    + " chargeActive=" + chargeAnimationInProgress
                    + " vis=" + getVisibility()
                    + " alpha=" + getAlpha());
            return;
        }
        PixelClockPresentationModel.Scene scene = presentation.visualScene();
        boolean dozing = presentation.dozing();
        transientMorphScene = scene;
        transientMorphDozing = dozing;
        String restVariation = currentClockVariation(scene, dozing);
        String peakVariation = currentChargeClockVariation(scene, dozing);
        int color = PixelClockVisualStylePolicy.clockColor(
                scene, dozing, monetColor, aodMonetColor);
        PixelAodLog.i("Pixel clock charge animation start scene=" + scene
                + " dozing=" + dozing
                + " morph=" + (morphRuntime != null)
                + " rest=" + restVariation
                + " peak=" + peakVariation);
        if (morphRuntime != null) {
            chargeAnimationInProgress = true;
            boolean animateColon = scene != PixelClockPresentationModel.Scene.LARGE
                    && largeSet.colon instanceof PixelClockMorphingGlyphView;
            final int[] remaining = new int[]{0};
            int startedCount = 0;
            Runnable onPartFinished = () -> {
                remaining[0]--;
                if (remaining[0] <= 0) {
                    chargeAnimationInProgress = false;
                }
            };
            for (TextView digit : largeSet.digits) {
                if (digit instanceof PixelClockMorphingGlyphView) {
                    remaining[0]++;
                    boolean started = ((PixelClockMorphingGlyphView) digit).playTransientMorph(
                            peakVariation, restVariation, color,
                            PixelClockFontPolicy.CHARGE_HALF_DURATION_MS, fidgetInterpolator,
                            onPartFinished);
                    if (started) {
                        startedCount++;
                    } else {
                        remaining[0]--;
                    }
                }
            }
            if (animateColon) {
                remaining[0]++;
                boolean started = ((PixelClockMorphingGlyphView) largeSet.colon).playTransientMorph(
                        peakVariation, restVariation, color,
                        PixelClockFontPolicy.CHARGE_HALF_DURATION_MS, fidgetInterpolator,
                        onPartFinished);
                if (started) {
                    startedCount++;
                } else {
                    remaining[0]--;
                }
            }
            if (startedCount == 0 || remaining[0] <= 0) {
                chargeAnimationInProgress = false;
            }
            return;
        }
        GlyphSet activeSet = activeGlyphSet();
        if (activeSet == null) {
            return;
        }
        chargeAnimationInProgress = true;
        applyGlyphSetVariation(activeSet, peakVariation);
        postDelayed(() -> {
            if (presentation.visualScene() == scene && presentation.dozing() == dozing) {
                applyGlyphSetVariation(activeSet, restVariation);
            }
            chargeAnimationInProgress = false;
        }, PixelClockFontPolicy.CHARGE_HALF_DURATION_MS);
    }

    private String currentChargeClockVariation(PixelClockPresentationModel.Scene scene,
            boolean dozing) {
        float lockscreenWeight = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_LOCKSCREEN_WEIGHT,
                PixelAodSettings.DEFAULT_LOCKSCREEN_WEIGHT);
        float aodWeight = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_AOD_WEIGHT,
                PixelAodSettings.DEFAULT_AOD_WEIGHT);
        float width = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_CLOCK_WIDTH, PixelAodSettings.DEFAULT_CLOCK_WIDTH);
        float roundness = PixelAodSettings.getFloat(getContext(),
                PixelAodSettings.KEY_CLOCK_ROUNDNESS, PixelAodSettings.DEFAULT_CLOCK_ROUNDNESS);
        return PixelClockFontPolicy.chargeVariationFor(
                scene, dozing, lockscreenWeight, aodWeight, width, roundness,
                isClassicClockStyle());
    }

    private void performLargeClockFidgetHaptics() {
        boolean vibrated = false;
        try {
            Vibrator vibrator = getContext().getSystemService(Vibrator.class);
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        && vibrator.areAllPrimitivesSupported(
                                VibrationEffect.Composition.PRIMITIVE_THUD)) {
                    vibrator.vibrate(VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 0)
                            .compose());
                    vibrated = true;
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vibrator.vibrate(VibrationEffect.createPredefined(
                            VibrationEffect.EFFECT_CLICK));
                    vibrated = true;
                }
            }
        } catch (Throwable ignored) {
        }
        if (!vibrated) {
            try {
                performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK,
                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
            } catch (Throwable ignored) {
            }
        }
    }

    private void syncLargeSetFontFeatures(boolean largeScene) {
        String desired = PixelClockFontPolicy.glyphFontFeatureSettings(isClassicClockStyle());
        if (!desired.equals(appliedLargeSetFontFeature)) {
            appliedLargeSetFontFeature = desired;
            applyGlyphSetFontFeatures(largeSet, desired);
            applyGlyphSetFontFeatures(aodLargeSet, desired);
        }
        if (!desired.equals(appliedCompactSetFontFeature)) {
            appliedCompactSetFontFeature = desired;
            applyGlyphSetFontFeatures(compactSet, desired);
            applyGlyphSetFontFeatures(aodCompactSet, desired);
        }
    }

    private static void applyGlyphSetFontFeatures(GlyphSet glyphSet, String fontFeatures) {
        if (glyphSet == null) {
            return;
        }
        for (TextView digit : glyphSet.digits) {
            digit.setFontFeatureSettings(fontFeatures);
        }
        glyphSet.colon.setFontFeatureSettings(fontFeatures);
    }

    private GlyphSet createGlyphSet(String variation, boolean useMorphingGlyphs,
            boolean useTabularNumbers) {
        Typeface typeface = PixelClockFontLoader.buildCustomFont(getContext(), variation);
        if (typeface == null) {
            typeface = Typeface.DEFAULT;
        }
        TextView[] digits = new TextView[4];
        for (int i = 0; i < digits.length; i++) {
            digits[i] = createClockGlyph(typeface, variation, false, useMorphingGlyphs,
                    useTabularNumbers);
            digits[i].setText(String.valueOf(timeText.charAt(i)));
        }
        TextView colon = createClockGlyph(typeface, variation, true, useMorphingGlyphs,
                useTabularNumbers);
        colon.setText(COLON);
        return new GlyphSet(digits, colon);
    }

    private TextView createClockGlyph(Typeface typeface, String variation, boolean colon,
            boolean useMorphingGlyphs, boolean useTabularNumbers) {
        TextView view = useMorphingGlyphs && morphRuntime != null
                ? new PixelClockMorphingGlyphView(getContext(), morphRuntime)
                : new TextView(getContext());
        view.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        view.setIncludeFontPadding(false);
        view.setMaxLines(1);
        view.setTextColor(PixelClockVisualStylePolicy.LOCKSCREEN_FALLBACK_CLOCK_COLOR);
        view.setTypeface(typeface);
        view.setFontVariationSettings(variation);
        view.setFontFeatureSettings(useTabularNumbers ? TABULAR_NUMBERS : "");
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
        // All top-level Pixel children are positioned in physical screen coordinates via
        // translationX/translationY. FrameLayout's unspecified gravity resolves to START, which
        // moves the child's layout origin to the right edge in RTL and then applies our explicit
        // mirrored translation a second time. Pin the base layout origin to physical LEFT/TOP;
        // PresentationLayoutDirectionPolicy remains the single owner of horizontal mirroring.
        params.gravity = Gravity.LEFT | Gravity.TOP;
        return params;
    }

    private float dpFloat(float value) {
        int fallbackWidth = getResources().getDisplayMetrics().widthPixels;
        return PixelDesignMetricsPolicy.toPixels(value, designWidthPx, fallbackWidth);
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
        final PixelClockPresentationModel.AodContent content;
        final CharSequence title;
        final CharSequence artist;
        final Drawable appIcon;

        AodData(PixelClockPresentationModel.AodContent content, CharSequence title,
                CharSequence artist, Drawable appIcon) {
            this.content = content;
            this.title = title;
            this.artist = artist;
            this.appIcon = appIcon;
        }

        static AodData empty() {
            return new AodData(PixelClockPresentationModel.AodContent.none(), "", "", null);
        }
    }
}
