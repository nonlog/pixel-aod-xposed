package dev.codex.pixelaod;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ReplacementSpan;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.time.ZoneId;

import org.json.JSONArray;
import org.json.JSONObject;

public final class PixelAodClockView extends FrameLayout {
    private static final Set<PixelAodClockView> INSTANCES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final int CLOCK_COLOR = Color.rgb(PixelAodVisualStyle.CLOCK_COLOR_RED,
            PixelAodVisualStyle.CLOCK_COLOR_GREEN, PixelAodVisualStyle.CLOCK_COLOR_BLUE);
    private static final int INFO_COLOR = Color.rgb(PixelAodVisualStyle.INFO_COLOR_RED,
            PixelAodVisualStyle.INFO_COLOR_GREEN, PixelAodVisualStyle.INFO_COLOR_BLUE);
    private static final int LARGE_CLOCK_TEXT_DP = PixelAodVisualStyle.LARGE_CLOCK_TEXT_DP;
    private static final int LARGE_CLOCK_TOP_DP = PixelAodVisualStyle.LARGE_CLOCK_TOP_DP;
    private static final int SMALL_CLOCK_TEXT_DP = PixelAodVisualStyle.SMALL_CLOCK_TEXT_DP;
    private static final int SMALL_CLOCK_TOP_DP = PixelAodVisualStyle.SMALL_CLOCK_TOP_DP;
    private static final int INFO_EDGE_DP = PixelAodVisualStyle.EDGE_DP;
    private static final int COMPACT_CLOCK_VISUAL_START_OFFSET_DP =
            PixelAodVisualStyle.COMPACT_CLOCK_VISUAL_START_OFFSET_DP;
    private static final int LARGE_INFO_TOP_DP = PixelAodVisualStyle.LARGE_INFO_TOP_DP;
    private static final int LARGE_INFO_TEXT_DP = PixelAodVisualStyle.LARGE_INFO_TEXT_DP;
    private static final int LARGE_NOTIFICATION_LINE_TOP_DP =
            PixelAodVisualStyle.NOTIFICATION_LINE_TOP_DP;
    private static final int CALENDAR_DATE_TO_EVENT_TOP_OFFSET_DP =
            PixelAodVisualStyle.CALENDAR_DATE_TO_EVENT_TOP_OFFSET_DP;
    private static final int CALENDAR_DATE_TO_NOTIFICATION_TOP_OFFSET_DP =
            PixelAodVisualStyle.CALENDAR_DATE_TO_NOTIFICATION_TOP_OFFSET_DP;
    private static final int CALENDAR_DATE_TO_SECOND_EVENT_TOP_OFFSET_DP =
            PixelAodVisualStyle.CALENDAR_DATE_TO_SECOND_EVENT_TOP_OFFSET_DP;
    private static final int CALENDAR_DATE_TO_NOTIFICATION_WITH_TWO_EVENTS_TOP_OFFSET_DP =
            PixelAodVisualStyle.CALENDAR_DATE_TO_NOTIFICATION_WITH_TWO_EVENTS_TOP_OFFSET_DP;
    private static final int COMPACT_DATE_TO_EVENT_TOP_OFFSET_DP =
            PixelAodVisualStyle.COMPACT_DATE_TO_EVENT_TOP_OFFSET_DP;
    private static final int COMPACT_DATE_TO_NOTIFICATION_TOP_OFFSET_DP =
            PixelAodVisualStyle.COMPACT_DATE_TO_NOTIFICATION_TOP_OFFSET_DP;
    private static final int COMPACT_DATE_TO_SECOND_EVENT_TOP_OFFSET_DP =
            PixelAodVisualStyle.COMPACT_DATE_TO_SECOND_EVENT_TOP_OFFSET_DP;
    private static final int COMPACT_DATE_TO_NOTIFICATION_WITH_TWO_EVENTS_TOP_OFFSET_DP =
            PixelAodVisualStyle.COMPACT_DATE_TO_NOTIFICATION_WITH_TWO_EVENTS_TOP_OFFSET_DP;
    private static final int COMPACT_DATE_TO_NOTIFICATION_WITHOUT_EVENT_TOP_OFFSET_DP =
            PixelAodVisualStyle.COMPACT_DATE_TO_NOTIFICATION_WITHOUT_EVENT_TOP_OFFSET_DP;
    private static final int CALENDAR_ICON_SPACING_DP =
            PixelAodVisualStyle.CALENDAR_ICON_SPACING_DP;
    private static final int CALENDAR_APPLICATION_ICON_LEADING_OFFSET_DP =
            PixelAodVisualStyle.CALENDAR_APPLICATION_ICON_LEADING_OFFSET_DP;
    private static final int NOTIFICATION_ROW_LEADING_OFFSET_DP =
            PixelAodVisualStyle.NOTIFICATION_ROW_LEADING_OFFSET_DP;
    private static final int LARGE_INFO_ROW_GAP_DP = PixelAodVisualStyle.LARGE_INFO_ROW_GAP_DP;
    private static final int CALENDAR_APPLICATION_ICON_SIZE_DP = 22;
    private static final float CALENDAR_APPLICATION_MONOCHROME_SCALE = 1.25f;
    private static final int LARGE_MEDIA_TOP_DP = PixelAodVisualStyle.Aod.LARGE_MEDIA_TOP_DP;
    private static final int LARGE_MEDIA_WITH_NOTIFICATIONS_TOP_DP =
            PixelAodVisualStyle.Aod.LARGE_MEDIA_WITH_NOTIFICATIONS_TOP_DP;
    private static final int SMALL_INFO_TOP_DP = PixelAodVisualStyle.SMALL_INFO_TOP_DP;
    private static final int COMPACT_INFO_TEXT_DP = PixelAodVisualStyle.COMPACT_INFO_TEXT_DP;
    private static final int COMPACT_AUXILIARY_INFO_TEXT_DP =
            PixelAodVisualStyle.COMPACT_AUXILIARY_INFO_TEXT_DP;
    private static final int SMALL_NOTIFICATION_LINE_TOP_DP =
            PixelAodVisualStyle.NOTIFICATION_LINE_TOP_DP;
    private static final int SMALL_MEDIA_TOP_DP = PixelAodVisualStyle.Aod.SMALL_MEDIA_TOP_DP;
    private static final int NOTIFICATION_ICON_SIZE_DP =
            PixelAodVisualStyle.Aod.NOTIFICATION_ICON_SIZE_DP;
    private static final int NOTIFICATION_ICON_SPACING_DP =
            PixelAodVisualStyle.Aod.NOTIFICATION_ICON_SPACING_DP;
    private static final int MEDIA_TITLE_TEXT_DP = PixelAodVisualStyle.Aod.MEDIA_TITLE_TEXT_DP;
    private static final int MEDIA_TITLE_WEIGHT = PixelAodVisualStyle.Aod.MEDIA_TITLE_WEIGHT;
    private static final int MEDIA_ARTIST_TEXT_DP = PixelAodVisualStyle.Aod.MEDIA_ARTIST_TEXT_DP;
    private static final int MEDIA_ICON_SIZE_DP = PixelAodVisualStyle.Aod.MEDIA_ICON_SIZE_DP;
    private static final int MEDIA_ICON_SPACING_DP =
            PixelAodVisualStyle.Aod.MEDIA_ICON_SPACING_DP;
    private static final int MEDIA_SUBTITLE_TOP_GAP_DP =
            PixelAodVisualStyle.Aod.MEDIA_SUBTITLE_TOP_GAP_DP;
    private static final int MAX_NOTIFICATION_ICONS = 5;
    private static final int ICON_MASK_SAMPLE_SIZE = 48;
    private static final ThreadLocal<int[]> ICON_MASK_PIXEL_BUFFER = new ThreadLocal<>();
    private static final int BATTERY_TOP_DP = PixelAodVisualStyle.Aod.BATTERY_TOP_DP;
    private static final int BATTERY_TEXT_DP = PixelAodVisualStyle.Aod.BATTERY_TEXT_DP;
    private static final int CHARGE_BOLT_WIDTH_DP = PixelAodVisualStyle.Aod.CHARGE_BOLT_WIDTH_DP;
    private static final int CHARGE_BOLT_HEIGHT_DP = PixelAodVisualStyle.Aod.CHARGE_BOLT_HEIGHT_DP;
    private static final float CLOCK_LINE_SPACING = PixelAodVisualStyle.CLOCK_LINE_SPACING;
    private static final float LARGE_CLOCK_LETTER_SPACING =
            PixelAodVisualStyle.LARGE_CLOCK_LETTER_SPACING;
    private static final float COMPACT_CLOCK_LETTER_SPACING =
            PixelAodVisualStyle.COMPACT_CLOCK_LETTER_SPACING;
    private static final float INFO_LETTER_SPACING = PixelAodVisualStyle.INFO_LETTER_SPACING;
    private static final float AOD_CLOCK_ALPHA = PixelAodVisualStyle.AOD_CLOCK_ALPHA;
    private static final float INFO_ALPHA = PixelAodVisualStyle.INFO_ALPHA;
    private static final int CLOCK_AOD_WEIGHT = PixelAodVisualStyle.Aod.CLOCK_WEIGHT;
    private static final int INFO_AOD_WEIGHT = PixelAodVisualStyle.Aod.INFO_WEIGHT;
    private static final int WEATHER_ICON_SIZE_DP = PixelAodVisualStyle.Aod.WEATHER_ICON_SIZE_DP;
    private static final int WEATHER_ICON_PADDING_DP =
            PixelAodVisualStyle.Aod.WEATHER_ICON_PADDING_DP;
    private static final int WEATHER_FORECAST_AOD_WEIGHT_COMPENSATION =
            PixelAodVisualStyle.Aod.WEATHER_FORECAST_WEIGHT_COMPENSATION;
    private static final int BURN_IN_OFFSET_X_DP = PixelAodVisualStyle.Aod.BURN_IN_OFFSET_X_DP;
    private static final int BURN_IN_OFFSET_Y_DP = PixelAodVisualStyle.Aod.BURN_IN_OFFSET_Y_DP;
    private static final long AOD_ENTRY_SECOND_REFRESH_DELAY_MS = 500L;
    private static final float BURN_IN_PREVENTION_PERIOD_X_MINUTES = 83f;
    private static final float BURN_IN_PREVENTION_PERIOD_Y_MINUTES = 521f;
    private static final String GOOGLE_SANS_FLEX_VARIABLE_ASSET = "assets/fonts/GoogleSansFlex-Variable.ttf";
    private static final String GOOGLE_SANS_FLEX_VARIABLE_CACHE = "GoogleSansFlex-Variable.ttf";
    private static final String GOOGLE_SANS_FLEX_VARIABLE_CACHE_PREFIX = "GoogleSansFlex-Variable-";
    private static final int GOOGLE_SANS_FLEX_BASE_WEIGHT = 400;
    private static final String MODULE_PACKAGE = "dev.codex.pixelaod";
    private static final String BREEZY_PACKAGE = "org.breezyweather";
    private static final String THEME_CUSTOMIZATION_OVERLAY_PACKAGES =
            "theme_customization_overlay_packages";
    private static final String ACTION_GADGETBRIDGE_WEATHER =
            "nodomain.freeyourgadget.gadgetbridge.ACTION_GENERIC_WEATHER";
    private static final String ACTION_BREEZY_UPDATE_NOTIFIER =
            "org.breezyweather.ACTION_UPDATE_NOTIFIER";
    private static final boolean AT_A_GLANCE_EXTRA_ENABLED = false;
    private static final boolean ENABLE_AOD_SHADE_TREE_GUARD = false;
    private static final long AOD_ENTRY_GRACE_MILLIS = 1800L;
    private static final long AOD_ENTRY_DELAY_MILLIS = 650L;
    private static final long PANEL_HANDOFF_PRESENTATION_HOLD_MS = 520L;
    private static final long BURN_IN_SETTLE_MILLIS = 8000L;
    private static final long AOD_FORCE_DOZE_RECENT_OVERLAY_MILLIS = 15_000L;
    private static final long NATIVE_SHORT_WAKE_TRIGGER_FRESHNESS_MS = 3_000L;
    private static final long IMPLICIT_DISPLAY_WAKE_MIN_SCREEN_OFF_AGE_MS = 5_000L;
    private static final long NOTIFICATION_PULSE_RECENT_MILLIS = 30_000L;
    private static final long WEATHER_STALE_MILLIS = 12L * 60L * 60L * 1000L;
    private static final long PAUSED_MEDIA_TIMEOUT_MILLIS = 10L * 60L * 1000L;
    private static final long INACTIVE_MEDIA_TIMEOUT_ALARM_GRACE_MILLIS = 50L;
    private static final String ACTION_INACTIVE_MEDIA_TIMEOUT =
            MODULE_PACKAGE + ".action.INACTIVE_MEDIA_TIMEOUT";
    private static final PathInterpolator CLOCK_PLUGIN_GEOMETRY_HANDOFF_INTERPOLATOR =
            new PathInterpolator(0.2f, 0f, 0f, 1f);
    private static final StatusBarNotification[] EMPTY_NOTIFICATIONS = new StatusBarNotification[0];
    private static final LinkedHashMap<String, StatusBarNotification> mediaNotificationCache =
            new LinkedHashMap<>();
    private static final NotificationIconSnapshotCache<Drawable.ConstantState>
            NOTIFICATION_ICON_SNAPSHOT_CACHE = new NotificationIconSnapshotCache<>(64);
    private static final ExternalStatusBarIconCache<Icon>
            EXTERNAL_STATUS_BAR_ICON_CACHE = new ExternalStatusBarIconCache<>(64);
    private static volatile boolean torchActive;
    private static final Set<String> expiredInactiveMediaPackages = new HashSet<>();
    private static final Set<String> loggedNativeSystemDrawableNames = new HashSet<>();
    private static final Object INACTIVE_MEDIA_TIMEOUT_RECEIVER_LOCK = new Object();
    private static boolean inactiveMediaTimeoutReceiverRegistered;
    private static final BroadcastReceiver INACTIVE_MEDIA_TIMEOUT_RECEIVER = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !ACTION_INACTIVE_MEDIA_TIMEOUT.equals(intent.getAction())) {
                return;
            }
            PixelAodLog.log("received AOD media inactive alarm trace=" + currentAodTraceId());
            for (PixelAodClockView view : new ArrayList<>(INSTANCES)) {
                if (view != null && view.running) {
                    view.updateMediaLine("media-inactive-alarm");
                }
            }
        }
    };
    private static StatusBarNotification[] rawNotifications = EMPTY_NOTIFICATIONS;
    private static StatusBarNotification[] activeNotifications = EMPTY_NOTIFICATIONS;
    private static Typeface cachedClockTypeface;
    private static boolean cachedClockTypefaceFromBundledFont;
    private static Typeface cachedInfoTypeface;
    private static final Map<Integer, Typeface> cachedClockTypefaceByWeight = new HashMap<>();
    private static final Object FONT_CACHE_LOCK = new Object();
    private static String modulePath;
    private static Context appContext;
    private static boolean aodActive;
    private static final VendorAmbientSessionEpoch VENDOR_AMBIENT_SESSION =
            new VendorAmbientSessionEpoch();
    private static final NativeDirectGoneHandoff DIRECT_GONE_HANDOFF =
            new NativeDirectGoneHandoff();
    private static long aodTraceSequence;
    private static String lastAodTraceId = "";
    private static String lastAodTraceSource = "";
    private static long lastAodTraceAt;
    private static String lastLoggedAodPhase = "";
    private static String lastLoggedAodPhaseTrace = "";
    private static long lastLoggedAodPhaseAt;
    private static boolean lastAodCompactClock;
    private static int lastAodClockWeight = -1;
    private static String lastNativeTriggerType = "none";
    private static String lastNativeTriggerSource = "none";
    private static String lastNativeTriggerDetail = "";
    private static long lastNativeTriggerAt;
    private static long lastExplicitWakeTriggerAt;
    private static String briefAodTriggerType = "none";
    private static String briefAodTriggerSource = "none";
    private static String briefAodTriggerDetail = "";
    private static long briefAodTriggerStartedAt;
    private static String lastNotificationPulseRule = "none";
    private static String lastNotificationPulseCategory = "none";
    private static String lastNotificationPulseSource = "none";
    private static String lastNotificationPulseTrace = "none";
    private static String lastNotificationPulsePackages = "none";
    private static String lastNotificationPulsePolicy = "none";
    private static String lastNotificationPulsePolicyReason = "none";
    private static String lastNotificationPulsePolicyAction = "none";
    private static boolean lastNotificationPulsePolicyNativeCompatible;
    private static boolean lastNotificationPulsePolicyBlocked;
    private static int lastNotificationPulseRawCount = -1;
    private static int lastNotificationPulseUsableCount = -1;
    private static int lastNotificationPulseMediaCount = -1;
    private static long lastNotificationPulseAt;
    private static String lastNativeShortWakeTriggerKey = "";
    private static long lastNativeShortWakeTriggerAt;
    private static int lastObservedDisplayState = Integer.MIN_VALUE;
    private static long lastDisplayStateChangedAt;
    private static int previousObservedDisplayState = Integer.MIN_VALUE;
    private static float lastBurnInTranslationX;
    private static float lastBurnInTranslationY;
    private static long lastAodOverlayVisibleAt;
    private static long lastScreenOffAt;
    private static long lastAodActivatedAt;
    private static long nonLockscreenAodRevealBlockedUntilAt;
    /**
     * Latched at {@link #noteScreenOff}: true when this AOD session started from the
     * interactive lockscreen. Survives surface-hide clearing timing races so LS→AOD weight
     * morph is not dropped; cleared on screen-on / AOD exit.
     */
    private static boolean lastScreenOffFromInteractiveLockscreen;
    /**
     * Host showed lockscreen for a real interactive/keyguard session (not KEYGUARD flash
     * after unlock). Logs aod-2f-3df142c: aod-to-ls finished then early-aod ran with
     * screenOffAgeMs=-1 / lockscreenToAodWeight=false because marks + noteScreenOff were
     * not ready yet — this stamp keeps LS→AOD morph armed.
     */
    private static long lockscreenSessionForAodWeightAt;
    private static final PanelHandoffGate PANEL_HANDOFF_GATE =
            new PanelHandoffGate(PANEL_HANDOFF_PRESENTATION_HOLD_MS);
    private static Runnable panelHandoffCompletionRunnable;
    private static long lastCachedWeatherRequestAt;
    private static String lastNotificationSnapshotSignature = "";
    private static String lastRankingSignature = "";
    private static String lastMediaCandidatesSignature = "";
    private static String lastContextualArbitrationSignature = "";
    private static String atAGlanceExtra = "";
    private static String calendarAtAGlanceExtra = "";
    private static WeatherSnapshot breezyWeather = WeatherSnapshot.empty();
    private static BreezyWeatherAlert breezyWeatherAlert = BreezyWeatherAlert.empty();
    private static BreezyWeatherSnapshot breezyWeatherSnapshot = BreezyWeatherSnapshot.empty();
    private static ContextualAtAGlanceStateStore contextualStateStore;
    private static long contextualSurfaceEntrySequence;
    private static long lastContextualSelectionEntryId;
    private static Runnable contextualDeadlineRunnable;
    private static long contextualDeadlineAtMillis;
    private static Runnable weatherAlertExpiryRunnable;
    private static long weatherAlertExpiryAtMillis;
    private static boolean breezyWeatherReceiverRegistered;
    private static final Map<String, AodNotificationPipeline.RankingSnapshot> notificationRankings =
            new HashMap<>();
    private static final Map<String, AodNotificationPipeline.LockscreenVisibilityDecision> lockscreenVisibilityDecisions =
            new HashMap<>();
    private static final LockscreenVisibilityRefreshGate LOCKSCREEN_VISIBILITY_REFRESH_GATE =
            new LockscreenVisibilityRefreshGate();
    private static final ProximityAuthorityGate PROXIMITY_AUTHORITY_GATE =
            new ProximityAuthorityGate();
    private static final VendorProximityPauseAdapter VENDOR_PROXIMITY_PAUSE =
            new VendorProximityPauseAdapter();

    static void observeRawProximityFromOos(boolean near, String source, String detail) {
        String normalizedSource = TextUtils.isEmpty(source) ? "unknown" : source;
        String normalizedDetail = TextUtils.isEmpty(detail) ? "" : detail;
        boolean pocketModeEnabled = appContext != null
                && PixelAodSettings.getBoolean(
                appContext, PixelAodSettings.KEY_POCKET_MODE, true);
        VendorProximityPauseAdapter.Snapshot snapshot;
        if (pocketModeEnabled) {
            snapshot = VENDOR_PROXIMITY_PAUSE.observeRawNear(near, normalizedSource);
        } else {
            PROXIMITY_AUTHORITY_GATE.reset();
            snapshot = VENDOR_PROXIMITY_PAUSE.reset(normalizedSource + "#pocket-mode-disabled");
        }
        if (!snapshot.phaseChanged()) {
            return;
        }
        boolean blocked = snapshot.blocksNotificationPulse();
        if (blocked) {
            cancelBriefAodTriggerPreservingProximity(
                    "oos-pocket-guard#" + normalizedSource, "pocket-or-proximity-near");
        }
        PowerSavingAodController.onPolicyChanged("oos-pocket-guard#" + normalizedSource);
        PixelPeekNotificationController.onPocketGuardChanged(blocked, normalizedSource);
        ActiveClockRendererController.setPocketGuard(blocked, normalizedSource);
        refreshAodPolicyConsumers("oos-pocket-guard#" + normalizedSource);
        PixelAodLog.i("OOS proximity pause raw edge near=" + near
                + " pocketModeEnabled=" + pocketModeEnabled
                + " hardGuard=" + blocked
                + " state={" + snapshot.describe() + "}"
                + " detail={" + normalizedDetail + "}");
    }
    static void updateProximityFromOos(boolean near, String source, String detail) {
        String normalizedSource = TextUtils.isEmpty(source) ? "unknown" : source;
        String normalizedDetail = TextUtils.isEmpty(detail) ? "" : detail;
        boolean pocketModeEnabled = appContext != null
                && PixelAodSettings.getBoolean(
                appContext, PixelAodSettings.KEY_POCKET_MODE, true);
        boolean changed;
        VendorProximityPauseAdapter.Snapshot pauseSnapshot;
        if (pocketModeEnabled) {
            changed = PROXIMITY_AUTHORITY_GATE.update(
                    ProximityAuthorityGate.Source.OOS_NATIVE, near);
            pauseSnapshot = VENDOR_PROXIMITY_PAUSE.observeCommittedNear(
                    near, normalizedSource);
        } else {
            changed = PROXIMITY_AUTHORITY_GATE.reset();
            pauseSnapshot = VENDOR_PROXIMITY_PAUSE.reset(
                    normalizedSource + "#pocket-mode-disabled");
        }
        noteNativeTrigger(near ? "proximity-near" : "proximity-far",
                normalizedSource, normalizedDetail);
        if (!changed && !pauseSnapshot.phaseChanged()) {
            return;
        }
        if (pauseSnapshot.blocksPresentation()) {
            cancelPanelHandoffPresentation("oos-proximity-near", false);
        }
        boolean pocketGuard = pauseSnapshot.blocksNotificationPulse();
        if (pocketGuard) {
            cancelBriefAodTriggerPreservingProximity(
                    "oos-proximity#" + normalizedSource, "pocket-or-proximity-near");
        }
        PowerSavingAodController.onPolicyChanged("oos-proximity#" + normalizedSource);
        PixelPeekNotificationController.onPocketGuardChanged(pocketGuard, normalizedSource);
        ActiveClockRendererController.setPocketGuard(pocketGuard, normalizedSource);
        PixelAodLog.i("OOS proximity state changed: near=" + near
                + " appliedNear=" + isProximityNear()
                + " pocketModeEnabled=" + pocketModeEnabled
                + " source=" + normalizedSource
                + " pause={" + pauseSnapshot.describe() + "}"
                + " detail={" + normalizedDetail + "}");
        mainHandler().post(() -> {
            if (pauseSnapshot.resumedPresentation()) {
                ActiveClockRendererController.onTimeTick("oos-proximity-resume");
            }
            for (PixelAodClockView view : INSTANCES) {
                if (view != null) {
                    if (pauseSnapshot.resumedPresentation()) {
                        view.refreshAodContentBeforeVisible("oos-proximity-resume");
                    }
                    view.updateAodVisibility("oos-proximity");
                }
            }
        });
    }

    private static void clearProximityState() {
        PROXIMITY_AUTHORITY_GATE.reset();
        VENDOR_PROXIMITY_PAUSE.reset("lifecycle-clear");
    }

    static void resetProximityFromOos(String source) {
        boolean wasBlocked = isProximityNear();
        PROXIMITY_AUTHORITY_GATE.reset();
        VendorProximityPauseAdapter.Snapshot snapshot =
                VENDOR_PROXIMITY_PAUSE.reset(source);
        PixelAodLog.i("OOS proximity pause reset source=" + source
                + " state={" + snapshot.describe() + "}");
        PowerSavingAodController.onPolicyChanged("oos-proximity-reset#" + source);
        PixelPeekNotificationController.onPocketGuardChanged(false,
                "oos-proximity-reset#" + source);
        ActiveClockRendererController.setPocketGuard(false, "oos-proximity-reset#" + source);
        if (wasBlocked || snapshot.phaseChanged()) {
            mainHandler().post(() -> {
                ActiveClockRendererController.onTimeTick("oos-proximity-reset");
                for (PixelAodClockView view : INSTANCES) {
                    if (view != null) {
                        view.refreshAodContentBeforeVisible("oos-proximity-reset");
                        view.updateAodVisibility("oos-proximity-reset");
                    }
                }
            });
        }
    }

    static boolean isProximityNear() {
        return PROXIMITY_AUTHORITY_GATE.isNear();
    }

    static boolean isPocketGuardActive() {
        return VENDOR_PROXIMITY_PAUSE.blocksNotificationPulse();
    }

    static boolean isNotificationPulseProximityBlocked() {
        return isPocketGuardActive();
    }

    static VendorProximityPauseAdapter.Snapshot vendorProximityPauseSnapshot() {
        return VENDOR_PROXIMITY_PAUSE.snapshot();
    }

    private static final BroadcastReceiver BREEZY_WEATHER_RECEIVER = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            handleBreezyWeatherIntent(intent, "broadcast");
        }
    };
    private final TextView clockView;
    private final TextView dateView;
    private final TextView weatherView;
    private final LinearLayout weatherAlertRow;
    private final ImageView weatherAlertIconView;
    private final TextView weatherAlertView;
    private final LinearLayout calendarRow;
    private final ImageView calendarIconView;
    private final TextView calendarView;
    private final TextView mediaView;
    private final TextView mediaArtistView;
    private final LinearLayout batteryRow;
    private final TextView batteryView;
    private final ChargeBoltView chargeBoltView;
    private final LinearLayout notificationIconRow;
    private TextView notificationOverflowView;
    private final LinearLayout mediaRow;
    private final LinearLayout mediaSubtitleRow;
    private final ImageView mediaIconView;
    private final AodFrameRefreshGate aodFrameRefreshGate = new AodFrameRefreshGate();
    private android.animation.ValueAnimator clockWeightAnimator;
    private int currentClockWeight;
    private int currentInfoWeight = -1;
    private String appliedCalendarIconPackage;
    private boolean usingCalendarApplicationIcon;
    private String currentMediaNotificationKey;
    private String lastMediaLineText = "";
    private String lastMediaLineKey = "";
    private String lastMediaIconSignature = "";
    private String lastMediaIconRecoverySignature = "";
    private String lastNotificationIconSignature = "";
    private final List<MediaController> mediaControllers = new ArrayList<>();
    private final Map<MediaController, MediaController.Callback> mediaCallbacks = new HashMap<>();
    private final Map<String, Long> inactiveMediaStartedAt = new HashMap<>();
    private final Map<String, Runnable> inactiveMediaTimeoutRunnables = new HashMap<>();
    private final int inactiveMediaAlarmInstanceId = System.identityHashCode(this);
    private final MediaSessionManager.OnActiveSessionsChangedListener activeSessionsChangedListener =
            this::updateMediaControllers;
    private final BroadcastReceiver screenStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent != null ? intent.getAction() : "";
            PixelAodLog.log("Pixel AOD screen-state receiver action=" + action
                    + " visibility=" + getVisibility()
                    + " interactive=" + isDeviceInteractive(context));
            logAodPhaseIfChanged(context, "screen-state#" + action);
            if (intent != null && Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                if (getVisibility() == View.VISIBLE
                        || shouldApplyModuleAodNow(context, "screen-on#transition")) {
                    PixelLockscreenClockView.prepareAodToLockscreenTransition("screen-on");
                }
                hideAllAodOverlays("screen-on");
                PixelAodHook.suppressSystemAodDuringLockscreenTransition("screen-on");
            } else if (intent != null && Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                boolean fromLockscreen =
                        PixelLockscreenClockView.wasRecentlyInteractiveLockscreenVisibleForAodEntry();
                noteScreenOff("screen-off", fromLockscreen);
                scheduleAodVisibilityUpdate("screen-off", 160L);
                long revealDelayMillis = nonLockscreenRevealDelayMillis();
                if (!fromLockscreen && revealDelayMillis > 0L) {
                    scheduleAodVisibilityUpdate("screen-off-non-lockscreen-reveal",
                            revealDelayMillis + 40L);
                }
            }
            updateAodVisibility("screen-state");
            if (intent != null && Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                PixelAodHook.reassertStockAodSuppressionAfterScreenOff("screen-off");
            }
        }
    };
    private final BroadcastReceiver timeChangedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent != null ? intent.getAction() : "";
            PixelAodLog.log("Pixel AOD time receiver action=" + action
                    + " trace=" + currentAodTraceId()
                    + " state={" + describeAodState(context) + "}");
            refreshForNativeAodTick("time-broadcast");
        }
    };
    private final ContentObserver notificationSettingsObserver = new ContentObserver(mainHandler()) {
        @Override
        public void onChange(boolean selfChange) {
            refreshNotificationFiltering("lockscreen-notification-setting");
        }
    };
    private MediaSessionManager mediaSessionManager;
    private boolean running;
    private boolean mediaListening;
    private boolean compactClock;
    /**
     * Once LS→AOD weight morph has finished at AOD weight, re-presents must not
     * {@code prepare...fromWeight=lockscreen} (that snaps 160→340). Cleared when leaving AOD.
     */
    private boolean aodWeightHandoffSettled;
    private boolean screenStateReceiverRegistered;
    private boolean notificationSettingsObserverRegistered;
    private boolean timeReceiverRegistered;
    private boolean clockPluginManaged;
    private boolean clockPluginGlyphTransitionActive;
    private long clockPluginPresentationGeneration;

    public PixelAodClockView(Context context) {
        super(context);
        Context applicationContext = context.getApplicationContext();
        appContext = applicationContext != null ? applicationContext : context;
        ensureBreezyWeatherReceiver(appContext);
        setClipChildren(false);
        setClipToPadding(false);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(View.GONE);
        setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setVisibleToUser(false);
            }
        });

        int initialClockWeight = aodClockWeight(context);
        Typeface infoTypeface = resolveInfoTypeface(context);

        dateView = makeInfoLine(context, infoTypeface, initialClockWeight, LARGE_INFO_TEXT_DP,
                Gravity.START);
        FrameLayout.LayoutParams dateParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        dateParams.leftMargin = dp(INFO_EDGE_DP);
        dateParams.topMargin = dp(LARGE_INFO_TOP_DP);
        addView(dateView, dateParams);

        weatherView = makeInfoLine(context, infoTypeface, initialClockWeight, LARGE_INFO_TEXT_DP,
                Gravity.START);
        weatherView.setEllipsize(TextUtils.TruncateAt.END);
        weatherView.setVisibility(View.GONE);
        FrameLayout.LayoutParams weatherParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        weatherParams.leftMargin = dp(INFO_EDGE_DP);
        weatherParams.topMargin = dp(LARGE_INFO_TOP_DP + LARGE_INFO_TEXT_DP + LARGE_INFO_ROW_GAP_DP);
        addView(weatherView, weatherParams);

        weatherAlertRow = new LinearLayout(context);
        weatherAlertRow.setOrientation(LinearLayout.HORIZONTAL);
        weatherAlertRow.setGravity(Gravity.CENTER_VERTICAL);
        weatherAlertRow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        weatherAlertRow.setAlpha(INFO_ALPHA);
        weatherAlertRow.setVisibility(View.GONE);
        FrameLayout.LayoutParams weatherAlertParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        weatherAlertParams.leftMargin = dp(INFO_EDGE_DP);
        weatherAlertParams.rightMargin = dp(INFO_EDGE_DP);
        weatherAlertParams.topMargin = dp(LARGE_INFO_TOP_DP
                + CALENDAR_DATE_TO_EVENT_TOP_OFFSET_DP);
        // The old independent alert row is intentionally not attached. Alerts, calendar, and
        // forecast now share calendarRow below as one contextual slot.

        weatherAlertIconView = new ImageView(context);
        weatherAlertIconView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        weatherAlertIconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        weatherAlertIconView.setImageDrawable(
                moduleDrawable(context, R.drawable.ic_weather_alert));
        weatherAlertIconView.setColorFilter(resolveMaterialInfoColor(context), PorterDuff.Mode.SRC_IN);
        weatherAlertRow.addView(weatherAlertIconView, new LinearLayout.LayoutParams(
                dp(LARGE_INFO_TEXT_DP), dp(LARGE_INFO_TEXT_DP)));

        weatherAlertView = makeInfoLine(context, infoTypeface, INFO_AOD_WEIGHT,
                LARGE_INFO_TEXT_DP, Gravity.START);
        weatherAlertView.setAlpha(1f);
        weatherAlertView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams weatherAlertTextParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        weatherAlertTextParams.leftMargin = dp(CALENDAR_ICON_SPACING_DP);
        weatherAlertRow.addView(weatherAlertView, weatherAlertTextParams);

        calendarRow = new LinearLayout(context);
        calendarRow.setOrientation(LinearLayout.HORIZONTAL);
        calendarRow.setGravity(Gravity.CENTER_VERTICAL);
        calendarRow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        calendarRow.setAlpha(INFO_ALPHA);
        calendarRow.setVisibility(View.GONE);
        calendarRow.setMinimumHeight(dp(LARGE_INFO_TEXT_DP));
        FrameLayout.LayoutParams calendarParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        calendarParams.leftMargin = dp(INFO_EDGE_DP);
        calendarParams.rightMargin = dp(INFO_EDGE_DP);
        calendarParams.topMargin = dp(LARGE_INFO_TOP_DP
                + CALENDAR_DATE_TO_EVENT_TOP_OFFSET_DP);
        addView(calendarRow, calendarParams);

        calendarIconView = new ImageView(context);
        calendarIconView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        calendarIconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        // This View belongs to SystemUI, so use a framework resource rather than a module R id.
        calendarIconView.setImageResource(android.R.drawable.ic_menu_my_calendar);
        calendarIconView.setColorFilter(resolveMaterialInfoColor(context), PorterDuff.Mode.SRC_IN);
        calendarRow.addView(calendarIconView, new LinearLayout.LayoutParams(
                dp(LARGE_INFO_TEXT_DP), dp(LARGE_INFO_TEXT_DP)));

        calendarView = makeInfoLine(context, infoTypeface, INFO_AOD_WEIGHT,
                LARGE_INFO_TEXT_DP, Gravity.START);
        calendarView.setAlpha(1f);
        calendarView.setEllipsize(TextUtils.TruncateAt.END);
        calendarView.setMaxLines(1);
        LinearLayout.LayoutParams calendarTextParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        calendarTextParams.leftMargin = dp(CALENDAR_ICON_SPACING_DP);
        calendarRow.addView(calendarView, calendarTextParams);

        notificationIconRow = new LinearLayout(context);
        notificationIconRow.setOrientation(LinearLayout.HORIZONTAL);
        notificationIconRow.setGravity(Gravity.CENTER_VERTICAL);
        notificationIconRow.setClipChildren(false);
        notificationIconRow.setClipToPadding(false);
        notificationIconRow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        notificationIconRow.setAlpha(INFO_ALPHA);
        FrameLayout.LayoutParams notificationParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        notificationParams.leftMargin = dp(INFO_EDGE_DP);
        notificationParams.topMargin = dp(LARGE_NOTIFICATION_LINE_TOP_DP);
        addView(notificationIconRow, notificationParams);
        notificationIconRow.setTranslationX(-dp(NOTIFICATION_ROW_LEADING_OFFSET_DP));

        mediaRow = new LinearLayout(context);
        mediaRow.setOrientation(LinearLayout.VERTICAL);
        mediaRow.setGravity(Gravity.START);
        mediaRow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mediaRow.setVisibility(View.GONE);
        mediaRow.setTranslationX(0f);

        mediaIconView = new ImageView(context);
        mediaIconView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mediaIconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mediaIconView.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        mediaView = makeInfoLine(context, infoTypeface, MEDIA_TITLE_WEIGHT, MEDIA_TITLE_TEXT_DP,
                Gravity.START);
        mediaView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams mediaTextParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mediaRow.addView(mediaView, mediaTextParams);

        mediaSubtitleRow = new LinearLayout(context);
        mediaSubtitleRow.setOrientation(LinearLayout.HORIZONTAL);
        mediaSubtitleRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mediaSubtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mediaSubtitleParams.topMargin = dp(MEDIA_SUBTITLE_TOP_GAP_DP);
        mediaRow.addView(mediaSubtitleRow, mediaSubtitleParams);

        mediaIconView.setAlpha(INFO_ALPHA);
        LinearLayout.LayoutParams mediaGlyphParams = new LinearLayout.LayoutParams(
                dp(MEDIA_ICON_SIZE_DP), dp(MEDIA_ICON_SIZE_DP));
        mediaGlyphParams.rightMargin = dp(MEDIA_ICON_SPACING_DP);
        mediaSubtitleRow.addView(mediaIconView, mediaGlyphParams);

        mediaArtistView = makeInfoLine(context, infoTypeface, INFO_AOD_WEIGHT,
                MEDIA_ARTIST_TEXT_DP, Gravity.START);
        mediaArtistView.setEllipsize(TextUtils.TruncateAt.END);
        mediaSubtitleRow.addView(mediaArtistView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams mediaParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        mediaParams.leftMargin = dp(PixelAodVisualStyle.PIXEL_COMPACT_MEDIA_EDGE_DP);
        mediaParams.rightMargin = dp(PixelAodVisualStyle.PIXEL_COMPACT_MEDIA_EDGE_DP);
        mediaParams.topMargin = dp(LARGE_MEDIA_TOP_DP);
        addView(mediaRow, mediaParams);

        clockView = makeClock(context);
        FrameLayout.LayoutParams clockParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        clockParams.topMargin = dp(LARGE_CLOCK_TOP_DP);
        addView(clockView, clockParams);
        setInfoWeight(initialClockWeight);

        batteryRow = new LinearLayout(context);
        batteryRow.setOrientation(LinearLayout.HORIZONTAL);
        batteryRow.setGravity(Gravity.CENTER);
        batteryRow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        batteryRow.setAlpha(INFO_ALPHA);

        batteryView = makeInfoLine(context, infoTypeface, INFO_AOD_WEIGHT, BATTERY_TEXT_DP,
                Gravity.CENTER);
        batteryRow.addView(batteryView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        chargeBoltView = new ChargeBoltView(context);
        LinearLayout.LayoutParams chargeParams = new LinearLayout.LayoutParams(
                dp(CHARGE_BOLT_WIDTH_DP), dp(CHARGE_BOLT_HEIGHT_DP));
        chargeParams.leftMargin = dp(7);
        batteryRow.addView(chargeBoltView, chargeParams);

        FrameLayout.LayoutParams batteryParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        batteryParams.topMargin = dp(BATTERY_TOP_DP);
        addView(batteryRow, batteryParams);

        applyMaterialColors();
        updateTime();
        rebuildNotificationIcons();
    }

    static void setModulePath(String path) {
        synchronized (PixelAodClockView.class) {
            modulePath = path;
            cachedClockTypeface = null;
            cachedClockTypefaceFromBundledFont = false;
            cachedInfoTypeface = null;
            cachedClockTypefaceByWeight.clear();
        }
    }

    /**
     * Resolves the file-backed font before a ClockPlugin view is constructed.  OOS can draw a
     * newly attached TextView before a later style pass reaches it, so the initial Typeface must
     * already be the same Google Sans Flex family used by the weighted animation frames.
     */
    static void prewarmGoogleSansFlex(Context context) {
        if (context == null) {
            return;
        }
        File fontFile = googleSansFlexFontFile(context);
        if (fontFile == null) {
            PixelAodLog.i("Google Sans Flex prewarm unavailable; no bundled font file resolved");
            return;
        }
        int lockscreenWeight = lockscreenClockWeight(context);
        int aodWeight = aodClockWeight(context);
        Typeface baseTypeface = resolveClockTypeface(context);
        Typeface lockscreenTypeface = resolveClockTypeface(context, lockscreenWeight);
        Typeface aodTypeface = resolveClockTypeface(context, aodWeight);
        PixelAodLog.i("prepared Google Sans Flex before clock host creation path="
                + fontFile.getAbsolutePath()
                + " bytes=" + fontFile.length()
                + " base=" + (baseTypeface != null)
                + " bundledBase=" + cachedClockTypefaceFromBundledFont
                + " strategy=" + ClockTypefaceResolutionPolicy.strategyName(
                        cachedClockTypefaceFromBundledFont)
                + " lockscreenWeight=" + lockscreenWeight
                + " lockscreen=" + (lockscreenTypeface != null)
                + " aodWeight=" + aodWeight
                + " aod=" + (aodTypeface != null));
    }

    // The unflagged overload is used only below API 33; newer systems use RECEIVER_EXPORTED.
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    static void ensureBreezyWeatherReceiver(Context context) {
        if (context == null) {
            return;
        }
        Context receiverContext = context.getApplicationContext();
        if (receiverContext == null) {
            receiverContext = context;
        }
        synchronized (PixelAodClockView.class) {
            if (contextualStateStore == null) {
                contextualStateStore = new ContextualAtAGlanceStateStore(receiverContext);
            }
            if (breezyWeatherReceiverRegistered) {
                return;
            }
            appContext = receiverContext;
        }
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(BreezyWeatherRelayReceiver.ACTION_RELAY);
            filter.addAction(ACTION_GADGETBRIDGE_WEATHER);
            filter.addAction(ACTION_BREEZY_UPDATE_NOTIFIER);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                receiverContext.registerReceiver(
                        BREEZY_WEATHER_RECEIVER, filter, Context.RECEIVER_EXPORTED);
            } else {
                receiverContext.registerReceiver(BREEZY_WEATHER_RECEIVER, filter);
            }
            synchronized (PixelAodClockView.class) {
                breezyWeatherReceiverRegistered = true;
            }
            PixelAodLog.log("registered Pixel AOD Breezy weather receiver");
            requestCachedBreezyWeather(receiverContext);
        } catch (Throwable t) {
            PixelAodLog.log("failed to register Pixel AOD Breezy weather receiver", t);
        }
    }

    static long beginContextualSurfaceEntry(String source) {
        long entry;
        synchronized (PixelAodClockView.class) {
            long wallClockId = System.currentTimeMillis();
            entry = Math.max(++contextualSurfaceEntrySequence, wallClockId);
            if (entry <= 0L) {
                contextualSurfaceEntrySequence = 1L;
                entry = 1L;
            }
            contextualSurfaceEntrySequence = entry;
        }
        PixelAodLog.log("began contextual surface entry id=" + entry + " source=" + source);
        return entry;
    }

    static long currentContextualSurfaceEntry() {
        synchronized (PixelAodClockView.class) {
            return contextualSurfaceEntrySequence;
        }
    }

    private static boolean noteContextualSurfaceSelection(long surfaceEntryId,
            boolean surfaceVisible) {
        if (!surfaceVisible || surfaceEntryId <= 0L) {
            return false;
        }
        synchronized (PixelAodClockView.class) {
            boolean nextEntry = lastContextualSelectionEntryId != surfaceEntryId;
            lastContextualSelectionEntryId = surfaceEntryId;
            return nextEntry;
        }
    }

    static ContextualAtAGlanceSelector.Selection selectContextualCard(Context context,
            boolean surfaceVisible, String source) {
        return selectContextualCard(context, surfaceVisible, true, false, source);
    }

    static ContextualAtAGlanceSelector.Selection selectContextualCard(Context context,
            boolean surfaceVisible, boolean allowWeatherAlerts, String source) {
        return selectContextualCard(context, surfaceVisible, allowWeatherAlerts,
                !allowWeatherAlerts, source);
    }

    static ContextualAtAGlanceSelector.Selection selectContextualCard(Context context,
            boolean surfaceVisible, boolean allowWeatherAlerts, boolean allowWeatherForecast,
            String source) {
        Context resolved = context != null ? context : appContext;
        if (resolved == null) {
            return new ContextualAtAGlanceSelector.Selection(
                    ContextualAtAGlanceCard.none(), BreezyWeatherAlert.empty(), 0L);
        }
        BreezyWeatherSnapshot snapshot;
        String calendar;
        synchronized (PixelAodClockView.class) {
            snapshot = breezyWeatherSnapshot;
            calendar = calendarAtAGlanceExtra;
            if (contextualStateStore == null) {
                contextualStateStore = new ContextualAtAGlanceStateStore(resolved);
            }
        }
        boolean alertsEnabled = PixelAodSettings.getBoolean(resolved,
                PixelAodSettings.KEY_WEATHER_ALERTS, false);
        boolean forecastEnabled = allowWeatherForecast && PixelAodSettings.getBoolean(resolved,
                PixelAodSettings.KEY_WEATHER_FORECAST, false);
        long nowMillis = System.currentTimeMillis();
        ZoneId zoneId = ZoneId.systemDefault();
        if (forecastEnabled) {
            String sourceMode = SystemWeatherProvider.normalizeSourceMode(
                    PixelAodSettings.getString(resolved, PixelAodSettings.KEY_WEATHER_DATA_SOURCE,
                            PixelAodSettings.WEATHER_DATA_SOURCE_AUTO));
            BreezyWeatherSnapshot systemForecast = BreezyWeatherSnapshot.empty();
            if (!PixelAodSettings.WEATHER_DATA_SOURCE_BREEZY.equals(sourceMode)) {
                systemForecast = SystemWeatherProvider.getCachedForecastOrRefresh(
                        resolved, PixelAodClockView::refreshAllOnMainThread);
            }
            snapshot = SystemWeatherProvider.selectForecastSnapshot(
                    sourceMode, snapshot, systemForecast, nowMillis, zoneId);
        }
        String forecastStartTime = PixelAodSettings.getString(resolved,
                PixelAodSettings.KEY_WEATHER_FORECAST_START_TIME,
                ForecastDisplayWindow.DEFAULT_START_TIME);
        String forecastEndTime = PixelAodSettings.getString(resolved,
                PixelAodSettings.KEY_WEATHER_FORECAST_END_TIME,
                ForecastDisplayWindow.DEFAULT_END_TIME);
        boolean calendarEnabled = PixelAodSettings.getBoolean(resolved,
                PixelAodSettings.KEY_CALENDAR_EVENTS, false);
        String genericAlert = moduleString(resolved, R.string.generic_weather_alert,
                "Weather alert");
        String tomorrow = moduleString(resolved, R.string.weather_tomorrow, "Tomorrow");
        ContextualAtAGlanceSelector.ForecastStrings forecastStrings =
                new ContextualAtAGlanceSelector.ForecastStrings(
                        moduleString(resolved, R.string.weather_forecast_title_in_city,
                                "%1$d°C in %2$s tomorrow"),
                        moduleString(resolved, R.string.weather_forecast_title_plain,
                                "%1$d°C tomorrow"),
                        moduleString(resolved, R.string.weather_forecast_subtitle_warmer,
                                "%1$d° warmer than today"),
                        moduleString(resolved, R.string.weather_forecast_subtitle_cooler,
                                "%1$d° cooler than today"),
                        moduleString(resolved, R.string.weather_forecast_subtitle_same,
                                "Same as today"),
                        moduleString(resolved, R.string.weather_forecast_subtitle_high_low,
                                "High %1$d° · Low %2$d°"));
        long surfaceEntryId = currentContextualSurfaceEntry();
        if (surfaceVisible && surfaceEntryId <= 0L) {
            surfaceEntryId = beginContextualSurfaceEntry(source + "#implicit-visible");
        }
        // A lockscreen refresh may share the same geometry/entry with the later AOD handoff,
        // but it is not an alert presentation. Do not consume the repeat-entry gate until the
        // AOD-allowed selector actually evaluates the alert.
        boolean nextSurfaceEntry = allowWeatherAlerts
                && noteContextualSurfaceSelection(surfaceEntryId, surfaceVisible);
        VendorAmbientSuppressionCapabilities.Snapshot vendorSuppression =
                PixelAodRuntimeState.vendorAmbientSuppressionSnapshot();
        boolean contextualPresentationAllowed = vendorSuppression == null
                || !vendorSuppression.contextualPresentationDenied();
        boolean flashlightSmartspaceEnabled = PixelAodSettings.getBoolean(resolved,
                PixelAodSettings.KEY_FLASHLIGHT_SMARTSPACE, true);
        String flashlightTitle = moduleString(resolved, R.string.flashlight_smartspace_title,
                PixelFlashlightSmartspacePolicy.DEFAULT_TITLE);
        String flashlightSubtitle = moduleString(resolved, R.string.flashlight_smartspace_subtitle,
                PixelFlashlightSmartspacePolicy.DEFAULT_SUBTITLE);
        ContextualAtAGlanceCard flashlightCard = PixelFlashlightSmartspacePolicy.buildCard(
                torchActive, flashlightSmartspaceEnabled, !allowWeatherForecast,
                flashlightTitle, flashlightSubtitle);
        ContextualAtAGlanceSelector.Selection selection = ContextualAtAGlanceSelector.select(
                snapshot, calendar, alertsEnabled, calendarEnabled, forecastEnabled,
                contextualStateStore, nowMillis, zoneId,
                surfaceEntryId, nextSurfaceEntry, surfaceVisible, allowWeatherAlerts,
                ContextualAtAGlancePrivacy.isSensitiveContentHidden(resolved),
                contextualPresentationAllowed, genericAlert, tomorrow, forecastStrings,
                forecastStartTime, forecastEndTime, flashlightCard);
        String selectedSource = selection.target != null
                ? selection.target.source.name() : "NONE";
        String contextualSuppression = vendorSuppression != null
                ? vendorSuppression.contextualPresentation.name() : "UNKNOWN";
        String contextualSuppressionReason = vendorSuppression != null
                ? vendorSuppression.contextualPresentationReasonLabel()
                : "vendor-contextual-presentation-suppression-unknown";
        String arbitrationSignature = selectedSource + "|" + selection.card.kind.name()
                + "|" + selection.eligibleTargetCount + "|" + selection.dedupedTargetCount
                + "|" + contextualSuppression;
        boolean arbitrationChanged;
        synchronized (PixelAodClockView.class) {
            arbitrationChanged = !TextUtils.equals(lastContextualArbitrationSignature,
                    arbitrationSignature);
            lastContextualArbitrationSignature = arbitrationSignature;
        }
        if (arbitrationChanged) {
            // State changes are intentionally low-frequency and contain no contextual body text.
            // Keep this outside the debug-pressure gate so one startup burst cannot hide the only
            // runtime proof that the unified arbiter actually ran for the current scene.
            PixelAodLog.i("contextual arbitration source=" + source
                    + " selectedSource=" + selectedSource
                    + " selectedKind=" + selection.card.kind
                    + " eligible=" + selection.eligibleTargetCount
                    + " deduped=" + selection.dedupedTargetCount
                    + " suppression=" + contextualSuppression
                    + " suppressionReason=" + contextualSuppressionReason);
        }
        if (surfaceVisible) {
            scheduleContextualDeadline(selection.nextDeadlineMillis, source);
        }
        return selection;
    }

    static Drawable contextualCardIcon(Context context, ContextualAtAGlanceCard card, int color) {
        if (card == null || !card.isVisible()) {
            return null;
        }
        if (card.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT) {
            return PixelFlashlightSmartspacePolicy.createDrawable(color);
        }
        if (card.kind == ContextualAtAGlanceCard.Kind.WEATHER_ALERT) {
            switch (WeatherAlertVisuals.iconLevel(card.alertSeverity)) {
                case MODERATE:
                    return moduleDrawable(context, R.drawable.ic_weather_alert_moderate);
                case SEVERE:
                    return moduleDrawable(context, R.drawable.ic_weather_alert_severe);
                case EXTREME:
                    return moduleDrawable(context, R.drawable.ic_weather_alert_extreme);
                case MINOR:
                case UNKNOWN:
                default:
                    return moduleDrawable(context, R.drawable.ic_weather_alert);
            }
        }
        if (card.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST) {
            if (card.weatherCode == BreezyWeatherForecast.UNKNOWN_WEATHER_CODE) {
                return null;
            }
            // Forecasts always resolve through the selected Breezy/module icon pack using
            // the tomorrow daytime variant. Never derive an evening/night variant from the
            // current clock time, and never use a generic forecast placeholder.
            Drawable selected = getExternalWeatherIconDrawable(context, card.weatherCode,
                    false, false);
            if (selected != null) {
                return selected.mutate();
            }
            return new WeatherIconDrawable(card.weatherCode, color);
        }
        return resolveCalendarIcon(context, color);
    }

    static Drawable resolveCalendarIcon(Context context, int color) {
        if (context == null) {
            return null;
        }
        return new GoogleCalendarIconDrawable(color);
    }

    static boolean hasSelectedCalendarApplicationIcon(Context context) {
        return false;
    }

    private static Drawable moduleDrawable(Context context, int resourceId) {
        if (context == null) {
            return null;
        }
        try {
            Context moduleContext = context.createPackageContext(MODULE_PACKAGE,
                    Context.CONTEXT_IGNORE_SECURITY);
            return moduleContext.getDrawable(resourceId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, String> MODULE_STRING_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static String moduleString(Context context, int resourceId, String fallback) {
        if (context != null) {
            java.util.Locale resolvedLocale =
                    SystemPresentationLocalePolicy.resolveLocale(context);
            String localeTag = resolvedLocale != null ? resolvedLocale.toLanguageTag() : "default";
            String cacheKey = localeTag + ":" + resourceId;
            String cached = MODULE_STRING_CACHE.get(cacheKey);
            if (cached != null) {
                return cached;
            }
            try {
                Context moduleContext = context.createPackageContext(MODULE_PACKAGE,
                        Context.CONTEXT_IGNORE_SECURITY);
                if (resolvedLocale != null) {
                    android.content.res.Configuration config =
                            new android.content.res.Configuration(
                                    moduleContext.getResources().getConfiguration());
                    config.setLocale(resolvedLocale);
                    moduleContext = moduleContext.createConfigurationContext(config);
                }
                String value = moduleContext.getString(resourceId);
                if (value != null) {
                    MODULE_STRING_CACHE.put(cacheKey, value);
                    return value;
                }
            } catch (Throwable ignored) {
                // Use the English fallback when SystemUI cannot resolve module resources.
            }
        }
        return fallback;
    }

    private static void requestCachedBreezyWeather(Context context) {
        try {
            Intent request = new Intent(BreezyWeatherRelayReceiver.ACTION_REQUEST_RELAY)
                    .setPackage(MODULE_PACKAGE)
                    .setFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            context.sendBroadcast(request);
            PixelAodLog.log("requested cached Breezy weather replay");
        } catch (Throwable t) {
            PixelAodLog.log("failed to request cached Breezy weather replay", t);
        }
    }

    static int notificationLineTopDp() {
        return LARGE_NOTIFICATION_LINE_TOP_DP;
    }

    /**
     * Returns the information-stack notification position used by the persistent AOD layer.
     * The lockscreen layer uses this only while it temporarily paints AOD handoff icons, so
     * the two layers do not crossfade at different vertical coordinates.
     */
    static int aodNotificationTopPxForHandoff(Context context, boolean compact,
            int viewportHeightPx) {
        Context resolvedContext = context != null ? context : appContext;
        if (resolvedContext == null) {
            return 0;
        }
        // The lockscreen computes the final AOD coordinate, so reserve an AOD-only alert slot
        // here to prevent the notification row from jumping when the AOD layer appears.
        boolean contextualVisible = selectContextualCard(resolvedContext, false, true, false,
                "handoff-position").card.isVisible();
        if (compact) {
            int infoTopPx = PixelCompactLayout.infoTop(
                    resolveViewportHeightPx(resolvedContext, viewportHeightPx),
                    resolvedContext.getResources().getDisplayMetrics().density);
            if (contextualVisible) {
                return infoTopPx + dp(resolvedContext,
                        COMPACT_DATE_TO_NOTIFICATION_TOP_OFFSET_DP);
            } else {
                return infoTopPx + dp(resolvedContext,
                        COMPACT_DATE_TO_NOTIFICATION_WITHOUT_EVENT_TOP_OFFSET_DP);
            }
        }
        int largeInfoTopDp = LARGE_INFO_TOP_DP;
        int topDp = LARGE_NOTIFICATION_LINE_TOP_DP;
        if (contextualVisible) {
            topDp = largeInfoTopDp + CALENDAR_DATE_TO_NOTIFICATION_TOP_OFFSET_DP;
        }
        return dp(resolvedContext, topDp);
    }

    private static int resolveViewportHeightPx(Context context, int viewportHeightPx) {
        if (viewportHeightPx > 0) {
            return viewportHeightPx;
        }
        return context.getResources().getDisplayMetrics().heightPixels;
    }

    static void setActiveNotifications(StatusBarNotification[] notifications) {
        setActiveNotifications(notifications, "setActiveNotifications");
    }

    static void setActiveNotifications(StatusBarNotification[] notifications, String source) {
        int rawCount = notifications == null ? 0 : notifications.length;
        int usableCount;
        int mediaCandidateCount;
        String packageSummary;
        String signature;
        synchronized (PixelAodClockView.class) {
            rawNotifications = notifications != null ? notifications.clone() : EMPTY_NOTIFICATIONS;
            retainLockscreenVisibilityDecisionsLocked(rawNotifications);
            activeNotifications = AodNotificationPipeline.sanitizeNotifications(
                    appContext,
                    notifications,
                    notificationRankings,
                    lockscreenVisibilityDecisions,
                    currentAodTraceId());
            mediaCandidateCount = replaceMediaNotificationCandidatesLocked(rawNotifications);
            lastMediaCandidatesSignature = mediaCandidatesSignatureLocked();
            signature = AodNotificationPipeline.notificationSignature(rawNotifications) + "|"
                    + AodNotificationPipeline.notificationSignature(activeNotifications) + "|media="
                    + lastMediaCandidatesSignature + "|live="
                    + AodNotificationPipeline.liveUpdateCandidatesSignature(rawNotifications);
            // This snapshot was built from the latest per-entry visibility map, so any pending
            // coalesced visibility refresh has already been consumed even if the visual signature
            // did not change.
            LOCKSCREEN_VISIBILITY_REFRESH_GATE.onSnapshotPublished();
            if (TextUtils.equals(lastNotificationSnapshotSignature, signature)) {
                return;
            }
            lastNotificationSnapshotSignature = signature;
            usableCount = activeNotifications.length;
            packageSummary = AodNotificationPipeline.describePackages(activeNotifications);
            String trace = currentAodTraceId();
            AodLifecycleState pulseState = currentAodLifecycleState(appContext);
            OosAodLifecycleAdapter.ModulePolicy pulseModulePolicy =
                    evaluateModuleAodPolicy(appContext,
                            source + "#notification-pulse-policy", trace, pulseState);
            boolean vendorPulseSuppressed = PixelAodRuntimeState
                    .vendorAmbientSuppressionSnapshot().notificationPulseDenied();
            OosAodLifecycleAdapter.NotificationPulseObservation pulseObservation =
                    OosAodLifecycleAdapter.evaluateNotificationPulseObservation(
                            source, rawCount, usableCount, -1,
                            pulseModulePolicy, isNotificationPulseProximityBlocked(),
                            vendorPulseSuppressed);
            if (pulseObservation.isPulseCandidate()) {
                markNotificationPulseCandidateLocked(pulseObservation, source, trace,
                        packageSummary, rawCount, usableCount, mediaCandidateCount);
            }
            if (PixelAodLog.isDebugEnabled()) {
                String state = describeAodState(appContext);
                PixelAodLog.log("updated native AOD notification snapshot raw="
                        + rawCount
                        + " usable=" + usableCount
                        + " media=" + mediaCandidateCount
                        + " packages=" + packageSummary
                        + " trace=" + trace
                        + " state={" + state + "}");
                PixelAodLog.log("AOD notification snapshot direct raw="
                        + rawCount
                        + " usable=" + usableCount
                        + " trace=" + trace
                        + " state={" + state + "}");
                OosAodLifecycleAdapter.recordNotificationPulseObservation(
                        source,
                        rawCount,
                        usableCount,
                        mediaCandidateCount,
                        -1,
                        packageSummary,
                        trace,
                        state,
                        pulseModulePolicy,
                        isNotificationPulseProximityBlocked());
            }
        }
        refreshInstancesFromNotificationSnapshot(source);
        PixelLockscreenClockView.setActiveNotifications(activeNotifications);
        ActiveClockRendererController.refreshSemanticData(source + "#Pixel");
    }

    private static void markNotificationPulseCandidateLocked(
            OosAodLifecycleAdapter.NotificationPulseObservation observation,
            String source, String trace, String packageSummary, int rawCount,
            int usableCount, int mediaCandidateCount) {
        lastNotificationPulseRule = observation.ruleLabel;
        lastNotificationPulseCategory = observation.categoryLabel;
        lastNotificationPulseSource = TextUtils.isEmpty(source) ? "unknown" : source;
        lastNotificationPulseTrace = TextUtils.isEmpty(trace) ? "none" : trace;
        lastNotificationPulsePackages = TextUtils.isEmpty(packageSummary)
                ? "none" : packageSummary;
        lastNotificationPulsePolicy = TextUtils.isEmpty(observation.policyLabel)
                ? "none" : observation.policyLabel;
        lastNotificationPulsePolicyReason = TextUtils.isEmpty(observation.policyReason)
                ? "none" : observation.policyReason;
        lastNotificationPulsePolicyAction = TextUtils.isEmpty(observation.policyAction)
                ? "none" : observation.policyAction;
        lastNotificationPulsePolicyNativeCompatible = observation.policyNativePulseCompatible;
        lastNotificationPulsePolicyBlocked = observation.policyBlocked;
        lastNotificationPulseRawCount = rawCount;
        lastNotificationPulseUsableCount = usableCount;
        lastNotificationPulseMediaCount = mediaCandidateCount;
        lastNotificationPulseAt = SystemClock.uptimeMillis();
    }

    static void refreshNotificationFiltering(String source) {
        StatusBarNotification[] rawSnapshot;
        synchronized (PixelAodClockView.class) {
            rawSnapshot = rawNotifications;
        }
        PixelAodLog.log("refresh-aod-notification-filtering", () ->
                "refreshing AOD notification filtering trace=" + currentAodTraceId()
                        + " source=" + source + " state={" + describeAodState(appContext) + "}");
        setActiveNotifications(rawSnapshot, source);
    }

    static void updateLockscreenVisibilityFromProvider(StatusBarNotification sbn,
            boolean hidden, String source) {
        updateLockscreenVisibilityDecision(sbn, hidden, false, source);
    }

    static void updateLockscreenVisibilityFromFilter(StatusBarNotification sbn,
            boolean hidden, String source) {
        updateLockscreenVisibilityDecision(sbn, hidden, true, source);
    }

    private static void updateLockscreenVisibilityDecision(StatusBarNotification sbn,
            boolean hidden, boolean fromFilter, String source) {
        if (sbn == null || TextUtils.isEmpty(sbn.getKey())) {
            return;
        }
        AodNotificationPipeline.LockscreenVisibilityDecision next;
        boolean changed;
        synchronized (PixelAodClockView.class) {
            AodNotificationPipeline.LockscreenVisibilityDecision current =
                    lockscreenVisibilityDecisions.get(sbn.getKey());
            next = current != null
                    ? new AodNotificationPipeline.LockscreenVisibilityDecision(current)
                    : new AodNotificationPipeline.LockscreenVisibilityDecision();
            changed = fromFilter
                    ? next.setFilterHidden(hidden, source)
                    : next.setProviderHidden(hidden, source);
            if (!changed) {
                return;
            }
            lockscreenVisibilityDecisions.put(sbn.getKey(), next);
        }
        PixelAodLog.log("lockscreen-visibility-decision", () ->
                "updated lockscreen visibility decision pkg=" + sbn.getPackageName()
                        + " key=" + sbn.getKey()
                        + " source=" + source
                        + " stage=" + (fromFilter ? "filter" : "provider")
                        + " hidden=" + hidden
                        + " decision=" + next
                        + " trace=" + currentAodTraceId());

        // shouldHideNotification()/shouldFilterOut() are called once per entry while SystemUI is
        // traversing keyguard. Keep those hooks O(1): update the decision map synchronously, then
        // rebuild the complete AOD snapshot only once after the traversal and only while AOD can
        // consume it. Waking/interactive traversal leaves the aggregate dirty until the next AOD.
        boolean canRefreshNow = canRefreshLockscreenVisibilitySnapshot();
        if (LOCKSCREEN_VISIBILITY_REFRESH_GATE.markDirty(canRefreshNow)) {
            postLockscreenVisibilityRefresh(
                    "lockscreen-visibility-" + (fromFilter ? "filter" : "provider"));
        }
    }

    private static boolean canRefreshLockscreenVisibilitySnapshot() {
        Context context = appContext;
        return context != null && isAodActive() && !isDeviceInteractive(context);
    }

    private static void requestPendingLockscreenVisibilityRefresh(String source) {
        boolean canRefreshNow = canRefreshLockscreenVisibilitySnapshot();
        if (LOCKSCREEN_VISIBILITY_REFRESH_GATE.requestIfDirty(canRefreshNow)) {
            postLockscreenVisibilityRefresh(source);
        }
    }

    private static void postLockscreenVisibilityRefresh(String source) {
        mainHandler().post(() -> {
            boolean canRefreshNow = canRefreshLockscreenVisibilitySnapshot();
            if (!LOCKSCREEN_VISIBILITY_REFRESH_GATE.beginDispatch(canRefreshNow)) {
                return;
            }
            refreshNotificationFiltering(source + "#coalesced");
        });
    }

    private static void retainLockscreenVisibilityDecisionsLocked(
            StatusBarNotification[] notifications) {
        if (lockscreenVisibilityDecisions.isEmpty()) {
            return;
        }
        HashSet<String> activeKeys = new HashSet<>();
        if (notifications != null) {
            for (StatusBarNotification sbn : notifications) {
                if (sbn != null && !TextUtils.isEmpty(sbn.getKey())) {
                    activeKeys.add(sbn.getKey());
                }
            }
        }
        lockscreenVisibilityDecisions.keySet().retainAll(activeKeys);
    }

    static void setAodActive(boolean active, String source) {
        boolean requestedActive = active;
        boolean continuousAodPolicyAllows = !requestedActive
                || isContinuousAodPolicyAllowingDisplay(appContext, source + "#set-active");
        boolean changed;
        boolean delayedNonLockscreenReveal = false;
        long revealBlockedUntil = 0L;
        long now = android.os.SystemClock.uptimeMillis();
        boolean fromInteractiveLockscreen =
                PixelLockscreenClockView.wasRecentlyInteractiveLockscreenVisibleForAodEntry();
        long nonLockscreenRevealDelayMillis = nonLockscreenRevealDelayMillis();
        synchronized (PixelAodClockView.class) {
            if (requestedActive && !continuousAodPolicyAllows) {
                active = false;
                lastAodOverlayVisibleAt = 0L;
            }
            changed = aodActive != active;
            aodActive = active;
            if (active) {
                if (changed) {
                    lastAodActivatedAt = now;
                    if (!fromInteractiveLockscreen) {
                        if (lastScreenOffAt <= 0L
                                || !isAllowedAodEntryAge(now, lastScreenOffAt)) {
                            lastScreenOffAt = now;
                        }
                        if (nonLockscreenRevealDelayMillis > 0L) {
                            revealBlockedUntil = now + nonLockscreenRevealDelayMillis;
                            nonLockscreenAodRevealBlockedUntilAt = revealBlockedUntil;
                            lastAodOverlayVisibleAt = 0L;
                            delayedNonLockscreenReveal = true;
                        } else {
                            nonLockscreenAodRevealBlockedUntilAt = 0L;
                        }
                    } else {
                        nonLockscreenAodRevealBlockedUntilAt = 0L;
                    }
                }
            } else {
                lastAodActivatedAt = 0L;
                nonLockscreenAodRevealBlockedUntilAt = 0L;
                if (!requestedActive) {
                    clearBriefAodTriggerLocked();
                }
            }
        }
        if (changed) {
            startAodTrace(source);
        }
        if (active && changed) {
            requestPendingLockscreenVisibilityRefresh(source + "#aod-activation");
        }
        if (active && changed && fromInteractiveLockscreen) {
            ActiveClockRendererController.noteLockscreenToAodHandoff(source);
        }
        if (active) {
            if (delayedNonLockscreenReveal) {
                PixelAodLog.log("delayed non-lockscreen Pixel AOD reveal trace="
                        + currentAodTraceId()
                        + " source=" + source
                        + " revealDelayMs=" + Math.max(0L, revealBlockedUntil - now)
                        + " recentLockscreen={"
                        + PixelLockscreenClockView.describeRecentInteractiveLockscreenForAodEntry()
                        + "}"
                        + " state={" + describeAodState(appContext) + "}");
            } else {
                markRecentAodOverlayVisible(source + "#active");
            }
        } else {
            if (changed) {
                clearProximityState();
            }
        }
        if (!changed && active) {
            return;
        }
        final boolean finalActive = active;
        final boolean finalDelayedNonLockscreenReveal = delayedNonLockscreenReveal;
        mainHandler().post(() -> {
            for (PixelAodClockView view : INSTANCES) {
                if (view != null) {
                    view.updateAodVisibility(source);
                    if (finalActive) {
                        view.refreshActiveMediaControllers();
                        if (!finalDelayedNonLockscreenReveal) {
                            view.requestAodFrameRefresh(source + "#active");
                        }
                    }
                }
            }
            if (finalActive) {
                PixelAodHook.refreshKnownAodHostVisibility(source + "#active");
            }
            ActiveClockRendererController.refreshAll(source + "#set-aod-active");
        });
        if (delayedNonLockscreenReveal) {
            long delayMs = Math.max(0L,
                    revealBlockedUntil - android.os.SystemClock.uptimeMillis()) + 40L;
            scheduleAodVisibilityUpdateForAll(source + "#non-lockscreen-reveal", delayMs);
        }
        PixelAodLog.log("Pixel AOD active=" + active + " changed=" + changed
                + " source=" + source
                + " requestedActive=" + requestedActive
                + " continuousAodPolicyAllows=" + continuousAodPolicyAllows
                + " delayedNonLockscreenReveal=" + delayedNonLockscreenReveal
                + " fromInteractiveLockscreen=" + fromInteractiveLockscreen
                + " recentLockscreen={"
                + PixelLockscreenClockView.describeRecentInteractiveLockscreenForAodEntry()
                + "}"
                + " trace=" + currentAodTraceId()
                + " state={" + describeAodState(appContext) + "}");
        logAodPhaseIfChanged(appContext, source + "#setAodActive");
    }

    static boolean isAodActive() {
        synchronized (PixelAodClockView.class) {
            return aodActive;
        }
    }

    static long beginVendorAmbientSession(String source) {
        VendorAmbientSessionEpoch.Snapshot current = VENDOR_AMBIENT_SESSION.snapshot();
        if (!current.active) {
            DIRECT_GONE_HANDOFF.resetForNewAmbientSession(source + "#new-ambient");
        }
        VendorAmbientSessionEpoch.Snapshot snapshot = current.active
                ? current : VENDOR_AMBIENT_SESSION.begin(source);
        PixelAodLog.log("vendor ambient session begin source=" + source
                + " reused=" + current.active
                + " " + snapshot.describe());
        return snapshot.epoch;
    }

    static long invalidateVendorAmbientSession(String source) {
        VendorAmbientSessionEpoch.Snapshot snapshot = VENDOR_AMBIENT_SESSION.invalidate(source);
        synchronized (PixelAodClockView.class) {
            clearBriefAodTriggerLocked();
            lastNativeShortWakeTriggerKey = "";
            lastNativeShortWakeTriggerAt = 0L;
        }
        PixelAodLog.log("vendor ambient session invalidated source=" + source
                + " " + snapshot.describe());
        return snapshot.epoch;
    }

    static boolean isVendorAmbientSessionActive() {
        return VENDOR_AMBIENT_SESSION.snapshot().active;
    }

    static long currentVendorAmbientEpoch() {
        return VENDOR_AMBIENT_SESSION.snapshot().epoch;
    }

    static boolean isCurrentVendorAmbientEpoch(long epoch) {
        return VENDOR_AMBIENT_SESSION.isCurrent(epoch);
    }

    static NativeDirectGoneHandoff.Snapshot observeNativeKeyguardGoingAway(
            boolean goingAway, String source) {
        VendorAmbientSessionEpoch.Snapshot ambient = VENDOR_AMBIENT_SESSION.snapshot();
        NativeDirectGoneHandoff.Snapshot snapshot = DIRECT_GONE_HANDOFF.observeKeyguardGoingAway(
                goingAway, ambient.epoch, ambient.active, source);
        PixelAodLog.i("native direct-to-Gone handoff source=" + source
                + " goingAway=" + goingAway
                + " ambient={" + ambient.describe() + "}"
                + " handoff={" + snapshot.describe() + "}");
        return snapshot;
    }

    static boolean isDirectGoneHandoffActive() {
        return DIRECT_GONE_HANDOFF.isActive();
    }

    static boolean isDirectGoneHandoffActiveForEpoch(long epoch) {
        return DIRECT_GONE_HANDOFF.isActiveFor(epoch);
    }

    static String describeAodState(Context context) {
        return describeAodState(context, lastAodCompactClock, lastAodClockWeight);
    }

    static String describeAodState(Context context, boolean compact, int weight) {
        return currentAodLifecycleState(context).describe(compact, weight);
    }

    static void logAodPhaseIfChanged(Context context, String source) {
        Context ctx = context != null ? context : appContext;
        if (ctx == null) {
            return;
        }
        AodLifecycleState state = currentAodLifecycleState(ctx);
        String phase = state.phase();
        String previousPhase;
        String previousTrace;
        long previousAt;
        boolean compact;
        int weight;
        synchronized (PixelAodClockView.class) {
            if (TextUtils.equals(lastLoggedAodPhase, phase)) {
                return;
            }
            previousPhase = lastLoggedAodPhase;
            previousTrace = lastLoggedAodPhaseTrace;
            previousAt = lastLoggedAodPhaseAt;
            lastLoggedAodPhase = phase;
            lastLoggedAodPhaseTrace = state.traceId;
            lastLoggedAodPhaseAt = state.now;
            compact = lastAodCompactClock;
            weight = lastAodClockWeight;
        }
        PixelAodLog.log("AOD lifecycle phase changed source=" + source
                + " from=" + (TextUtils.isEmpty(previousPhase) ? "none" : previousPhase)
                + " to=" + phase
                + " previousTrace=" + (TextUtils.isEmpty(previousTrace) ? "none" : previousTrace)
                + " trace=" + state.traceId
                + " sinceLastMs=" + ageSince(state.now, previousAt)
                + " state={" + state.describe(compact, weight) + "}");
        OosAodLifecycleAdapter.recordPhaseChange(source, previousPhase, phase,
                state.traceId, state.describe(compact, weight));
    }

    static String currentAodTraceId() {
        synchronized (PixelAodClockView.class) {
            if (TextUtils.isEmpty(lastAodTraceId)) {
                startAodTraceLocked("auto");
            }
            return lastAodTraceId;
        }
    }

    static String peekAodTraceId() {
        synchronized (PixelAodClockView.class) {
            return lastAodTraceId;
        }
    }

    static String currentAodTraceSource() {
        synchronized (PixelAodClockView.class) {
            if (TextUtils.isEmpty(lastAodTraceId)) {
                startAodTraceLocked("auto");
            }
            return lastAodTraceSource;
        }
    }

    private static String startAodTrace(String source) {
        cancelPanelHandoffPresentation(source + "#trace-replaced");
        synchronized (PixelAodClockView.class) {
            return startAodTraceLocked(source);
        }
    }

    private static String ensureAodTrace(String source) {
        synchronized (PixelAodClockView.class) {
            if (TextUtils.isEmpty(lastAodTraceId)) {
                return startAodTraceLocked(source);
            }
            return lastAodTraceId;
        }
    }

    private static String startAodTraceLocked(String source) {
        long now = SystemClock.uptimeMillis();
        aodTraceSequence++;
        lastAodTraceId = "aod-" + Long.toHexString(aodTraceSequence)
                + "-" + Long.toHexString(now);
        lastAodTraceSource = source != null ? source : "";
        lastAodTraceAt = now;
        lastLoggedAodPhase = "";
        lastLoggedAodPhaseTrace = "";
        lastLoggedAodPhaseAt = 0L;
        return lastAodTraceId;
    }

    private static void setAodPresentationState(boolean compact, int weight) {
        synchronized (PixelAodClockView.class) {
            lastAodCompactClock = compact;
            lastAodClockWeight = weight;
        }
    }

    static void observeVendorWakeTriggerFromOos(int rawType, String source) {
        VendorWakeTriggerAdapter.Observation observation =
                VendorWakeTriggerAdapter.fromNotifyWakeUpType(rawType, source);
        PixelAodLog.i("OOS vendor wake trigger observed state={" + observation.describe() + "}");
        if (!observation.presentationCandidate) {
            return;
        }
        noteNativeTrigger(observation.normalizedTrigger, observation.source,
                "authority=notifyWakeUpCallback(int),rawType=" + rawType
                        + ",kind=" + observation.kind);
    }

    static void noteNativeTrigger(String type, String source, String detail) {
        long now = SystemClock.uptimeMillis();
        String normalizedType = TextUtils.isEmpty(type) ? "unknown" : type;
        String normalizedSource = TextUtils.isEmpty(source) ? "unknown" : source;
        String normalizedDetail = TextUtils.isEmpty(detail) ? "" : detail;
        OosAodLifecycleAdapter.TriggerBehavior behavior =
                OosAodLifecycleAdapter.behaviorForTrigger(
                        normalizedType, normalizedSource, normalizedDetail);
        String trace;
        String stateDescription;
        synchronized (PixelAodClockView.class) {
            if (TextUtils.isEmpty(lastAodTraceId)) {
                startAodTraceLocked(normalizedSource);
            }
            lastNativeTriggerType = normalizedType;
            lastNativeTriggerSource = normalizedSource;
            lastNativeTriggerDetail = normalizedDetail;
            lastNativeTriggerAt = now;
            if (behavior != null && behavior.startsBriefDisplay) {
                lastExplicitWakeTriggerAt = now;
            }
            trace = lastAodTraceId;
        }
        boolean behaviorApplied = applyNativeTriggerBehavior(behavior,
                normalizedType, normalizedSource, normalizedDetail, now);
        stateDescription = describeAodState(appContext);
        PixelAodLog.log("AOD native trigger type=" + normalizedType
                + " source=" + normalizedSource
                + " detail={" + normalizedDetail + "}"
                + " rule=" + behavior.ruleLabel
                + " category=" + behavior.categoryLabel
                + " displayMode=" + behavior.displayModeLabel
                + " futureAction=" + behavior.futureAction
                + " behaviorApplied=" + behaviorApplied
                + " trace=" + trace
                + " state={" + stateDescription + "}");
        OosAodLifecycleAdapter.recordTriggerEvent(normalizedType, normalizedSource,
                normalizedDetail, behaviorApplied, trace, stateDescription);
    }

    static long currentAodTraceAgeMillis() {
        long now = SystemClock.uptimeMillis();
        synchronized (PixelAodClockView.class) {
            return lastAodTraceAt > 0L && now >= lastAodTraceAt
                    ? now - lastAodTraceAt : -1L;
        }
    }

    static long recentExplicitWakeTriggerAgeMillis() {
        long now = SystemClock.uptimeMillis();
        synchronized (PixelAodClockView.class) {
            return lastExplicitWakeTriggerAt > 0L && now >= lastExplicitWakeTriggerAt
                    ? now - lastExplicitWakeTriggerAt : -1L;
        }
    }

    private static boolean applyNativeTriggerBehavior(
            OosAodLifecycleAdapter.TriggerBehavior behavior, String type,
            String source, String detail, long now) {
        if (behavior == null) {
            return false;
        }
        if (behavior.startsBriefDisplay) {
            return startVendorTransientAodPresentation(type, source, detail, now, null);
        }
        if (behavior.blocksDisplay) {
            return cancelBriefAodTrigger(source, behavior.displayModeLabel);
        }
        if (behavior.releasesDisplayGuard) {
            PixelAodLog.log("released trigger-only Pixel AOD sensor guard"
                    + " source=" + source
                    + " trace=" + currentAodTraceId()
                    + " state={" + describeAodState(appContext) + "}");
        }
        return false;
    }

    static boolean startPowerSavingNotificationAod(Context context, String source, String detail) {
        return activatePowerSavingNotificationAod(context, source, detail, true);
    }

    /* Refreshes the transient brief-AOD window without re-invoking native showClock(0) animations. */
    static boolean extendPowerSavingNotificationAod(Context context, String source, String detail) {
        return activatePowerSavingNotificationAod(context, source, detail, false);
    }

    private static boolean activatePowerSavingNotificationAod(Context context, String source,
            String detail, boolean requestNativeShow) {
        Context ctx = context != null ? context : appContext;
        if (ctx == null) return false;
        NativeAodAvailabilityAdapter.Decision nativeAod =
                NativeAodAvailabilityAdapter.read(ctx, isVendorAmbientSessionActive());
        boolean featureEnabled = PixelAodSettings.getBoolean(ctx,
                PixelAodSettings.KEY_POWER_SAVING_NOTIFICATION_AOD, true);
        if (!PowerSavingAodPolicy.isNotificationEnhancementConfigured(featureEnabled,
                nativeAod.displayMode, nativeAod.configuredEligible,
                NativeOplusPeekSettingAdapter.isEnabled(ctx))) return false;
        boolean started = startVendorTransientAodPresentation(
                PowerSavingAodPolicy.NOTIFICATION_TRIGGER_TYPE, source, detail,
                SystemClock.uptimeMillis(), currentAodLifecycleState(ctx));
        if (started && requestNativeShow) {
            PowerSavingAodController.requestNotificationShow(source);
        }
        return started;
    }

    static void endPowerSavingNotificationAod(String source) {
        boolean ended = false;
        synchronized (PixelAodClockView.class) {
            if (PowerSavingAodPolicy.NOTIFICATION_TRIGGER_TYPE.equals(briefAodTriggerType))
                ended = clearBriefAodTriggerLocked();
        }
        if (ended) {
            refreshAodPolicyConsumers(source + "#power-saving-notification-ended");
            PowerSavingAodController.onPolicyChanged(source + "#power-saving-notification-ended");
        }
    }

    private static boolean startVendorTransientAodPresentation(
            String type, String source, String detail, long now,
            AodLifecycleState observedState) {
        Context context = appContext;
        String trace = currentAodTraceId();
        boolean notificationTrigger = PowerSavingAodPolicy.NOTIFICATION_TRIGGER_TYPE.equals(type);
        boolean nativeNotificationWindow = notificationTrigger
                && PixelPeekNotificationController.hasActiveNativeNotificationWindow();
        boolean ambientSessionActive = isVendorAmbientSessionActive();
        if (!ambientSessionActive && !nativeNotificationWindow) {
            PixelAodLog.log("blocked trigger-only Pixel AOD brief display"
                    + " source=" + source
                    + " reason=vendor-ambient-session-inactive"
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return false;
        }
        if (context == null) {
            PixelAodLog.log("blocked trigger-only Pixel AOD brief display"
                    + " source=" + source
                    + " reason=no-context"
                    + " trace=" + trace
                    + " state={" + describeAodState(null) + "}");
            return false;
        }
        // An attached OPlus incoming-notification surface is itself a native ambient lifecycle
        // seam. It may lead Display.STATE_DOZE by a frame and is stronger evidence than our
        // generic ambient-session marker for this one notification-only path.
        NativeAodAvailabilityAdapter.Decision nativeAod =
                NativeAodAvailabilityAdapter.read(context,
                        ambientSessionActive || nativeNotificationWindow);
        String displayMode = nativeAod.displayMode;
        if (!isModuleEnabled(context) || !nativeAod.configuredEligible) {
            PixelAodLog.log("blocked trigger-only Pixel AOD brief display"
                    + " source=" + source
                    + " reason=native-aod-disabled"
                    + " displayMode=" + displayMode
                    + " nativeAod={" + nativeAod.describe() + "}"
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return false;
        }
        SelectiveBiometricPulseAdapter.Snapshot selectivePulse =
                PixelAodRuntimeState.selectiveBiometricPulseSnapshot();
        if (selectivePulse.blocksPixelContent()) {
            PixelAodLog.log("blocked trigger-only Pixel AOD brief display"
                    + " source=" + source
                    + " reason=" + selectivePulse.blockReason()
                    + " selectivePulse={" + selectivePulse.describe() + "}"
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return false;
        }
        VendorAmbientSuppressionCapabilities.Snapshot vendorSuppression =
                PixelAodRuntimeState.vendorAmbientSuppressionSnapshot();
        // mAodPowerSave is a generic pulse suppressor. In Power Saving mode the vendor may still
        // explicitly admit OplusAodCurvedDisplayView. Once that real native Peek surface is
        // attached, do not reject the same event using the coarser suppression bit.
        boolean vendorTriggerSuppressed = notificationTrigger
                ? (!nativeNotificationWindow && vendorSuppression.notificationPulseDenied())
                : vendorSuppression.wakeGesturesDenied();
        if (vendorTriggerSuppressed) {
            PixelAodLog.log("blocked trigger-only Pixel AOD brief display"
                    + " source=" + source
                    + " reason=" + (notificationTrigger ? "vendor-notification-pulse-suppressed"
                            : vendorSuppression.wakeGesturesReasonLabel())
                    + " displayMode=" + displayMode
                    + " vendorSuppression={" + vendorSuppression.describe() + "}"
                    + " trace=" + trace + " state={" + describeAodState(context) + "}");
            return false;
        }
        if (isDeviceInteractive(context)) {
            PixelAodLog.log("blocked trigger-only Pixel AOD brief display"
                    + " source=" + source
                    + " reason=interactive"
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return false;
        }
        AodLifecycleState state = observedState != null
                ? observedState : currentAodLifecycleState(context);
        if (state == null || !PowerSavingAodPolicy.hasVendorTransientPresentationWindow(
                nativeNotificationWindow, state.displayAod)) {
            PixelAodLog.log("deferred trigger-only Pixel AOD presentation"
                    + " source=" + source
                    + " reason=waiting-vendor-transient-scene"
                    + " displayMode=" + displayMode
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return false;
        }
        if (isGenericOplusWakeCallback(source)
                && isInitialScreenOffWindow(now)) {
            PixelAodLog.log("blocked trigger-only Pixel AOD brief display"
                    + " source=" + source
                    + " reason=initial-screen-off-generic-wake"
                    + " displayMode=" + displayMode
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return false;
        }
        if (isPocketGuardActive()) {
            PixelAodLog.log("blocked trigger-only Pixel AOD brief display"
                    + " source=" + source
                    + " reason=proximity-near"
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return false;
        }
        if (!isPowerPolicyAllowingAod(context, source + "#trigger-brief", trace, false)) {
            return false;
        }
        synchronized (PixelAodClockView.class) {
            briefAodTriggerType = type;
            briefAodTriggerSource = source;
            briefAodTriggerDetail = detail;
            briefAodTriggerStartedAt = now;
        }
        PixelAodLog.log("started trigger-only Pixel AOD vendor transient presentation"
                + " source=" + source
                + " type=" + type
                + " detail={" + detail + "}"
                + " displayMode=" + displayMode
                + " nativeNotificationWindow=" + nativeNotificationWindow
                + " lifetime=vendor-scene"
                + " trace=" + trace
                + " state={" + describeAodState(context) + "}");
        refreshAodPolicyConsumers(source + "#vendor-transient-start");
        return true;
    }

    private static boolean isGenericOplusWakeCallback(String source) {
        return !TextUtils.isEmpty(source) && source.contains("notifyWakeUpCallback");
    }

    private static boolean isInitialScreenOffWindow(long now) {
        long screenOffAt;
        synchronized (PixelAodClockView.class) {
            screenOffAt = lastScreenOffAt;
        }
        return isRecentUptime(now, screenOffAt, IMPLICIT_DISPLAY_WAKE_MIN_SCREEN_OFF_AGE_MS);
    }

    private static boolean cancelBriefAodTrigger(String source, String reason) {
        boolean hadBriefTrigger;
        synchronized (PixelAodClockView.class) {
            hadBriefTrigger = clearBriefAodTriggerLocked();
        }
        PixelAodLog.log("blocked trigger-only Pixel AOD brief display"
                + " source=" + source
                + " reason=" + reason
                + " hadBriefTrigger=" + hadBriefTrigger
                + " trace=" + currentAodTraceId()
                + " state={" + describeAodState(appContext) + "}");
        if (hadBriefTrigger) {
            if (!isAodActive()) {
                clearProximityState();
            }
            refreshAodPolicyConsumers(source + "#trigger-brief-blocked");
        }
        return hadBriefTrigger;
    }

    private static boolean cancelBriefAodTriggerPreservingProximity(
            String source, String reason) {
        boolean hadBriefTrigger;
        synchronized (PixelAodClockView.class) {
            hadBriefTrigger = clearBriefAodTriggerLocked();
        }
        PixelAodLog.log("blocked trigger-only Pixel AOD brief display"
                + " source=" + source
                + " reason=" + reason
                + " hadBriefTrigger=" + hadBriefTrigger
                + " preserveProximity=true"
                + " trace=" + currentAodTraceId()
                + " state={" + describeAodState(appContext) + "}");
        if (hadBriefTrigger) {
            refreshAodPolicyConsumers(source + "#trigger-brief-blocked");
        }
        return hadBriefTrigger;
    }
    private static boolean clearBriefAodTriggerLocked() {
        boolean hadBriefTrigger = briefAodTriggerStartedAt > 0L
                || !"none".equals(briefAodTriggerType);
        briefAodTriggerType = "none";
        briefAodTriggerSource = "none";
        briefAodTriggerDetail = "";
        briefAodTriggerStartedAt = 0L;
        return hadBriefTrigger;
    }

    static void endVendorTransientAodPresentation(String source) {
        boolean ended;
        synchronized (PixelAodClockView.class) {
            ended = clearBriefAodTriggerLocked();
        }
        if (!ended) {
            return;
        }
        PixelAodLog.log("ended trigger-only Pixel AOD vendor transient presentation"
                + " source=" + source
                + " trace=" + currentAodTraceId()
                + " state={" + describeAodState(appContext) + "}");
        refreshAodPolicyConsumers(source + "#vendor-transient-ended");
    }

    private static void refreshAodPolicyConsumers(String source) {
        mainHandler().post(() -> {
            for (PixelAodClockView view : INSTANCES) {
                if (view != null) {
                    view.refreshCalendarIconFromSettings();
                    view.updateAodVisibility(source);
                    view.requestAodFrameRefresh(source);
                }
            }
            PixelAodHook.refreshKnownAodHostVisibility(source);
            ActiveClockRendererController.refreshAll(source + "#policy");
        });
    }

    static void onVendorAmbientSuppressionChanged(String source) {
        refreshAodPolicyConsumers(source + "#vendor-ambient-suppression");
        PowerSavingAodController.onPolicyChanged(source + "#vendor-ambient-suppression");
    }

    static void onSelectiveBiometricPulseChanged(String source) {
        refreshAodPolicyConsumers(source + "#selective-biometric-pulse");
    }

    static void refreshAodPolicyFromSettings(String source) {
        Context context = appContext;
        if (context != null && !isModuleEnabled(context)) {
            hideAllAodOverlays(source + "#module-disabled");
            return;
        }
        refreshAodPolicyConsumers(source);
    }

    static void hideAllAodOverlays(String source) {
        cancelPanelHandoffPresentation(source + "#aod-exit");
        synchronized (PixelAodClockView.class) {
            aodActive = false;
            lastScreenOffAt = 0L;
            lastAodActivatedAt = 0L;
            nonLockscreenAodRevealBlockedUntilAt = 0L;
            lastScreenOffFromInteractiveLockscreen = false;
            // Keep lockscreenSessionForAodWeightAt across brief AOD hide only when waking to
            // lockscreen; unlock path clears it explicitly via clearLockscreenSessionForAodWeight.
            clearBriefAodTriggerLocked();
        }
        startAodTrace(source);
        logAodPhaseIfChanged(appContext, source + "#hideAllAodOverlays");
        Runnable task = () -> {
            int hidden = 0;
            int managed = 0;
            for (PixelAodClockView view : INSTANCES) {
                if (view != null) {
                    if (view.isClockPluginManaged()) {
                        managed++;
                        continue;
                    }
                    if (view.getVisibility() != View.GONE) {
                        view.setVisibility(View.GONE);
                        hidden++;
                    }
                    view.setAlpha(1f);
                    view.resetBurnInTranslation();
                    view.stop();
                }
            }
            PixelAodLog.log("hid Pixel AOD overlays trace=" + currentAodTraceId()
                    + " source=" + source + " count=" + hidden
                    + " managedSkipped=" + managed
                    + " state={" + describeAodState(appContext) + "}");
            ActiveClockRendererController.refreshAll(source + "#hide-legacy-overlays");
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            mainHandler().postAtFrontOfQueue(task);
        }
    }

    static void noteScreenOff(String source) {
        noteScreenOff(source,
                PixelLockscreenClockView.wasRecentlyInteractiveLockscreenVisibleForAodEntry());
    }

    static void noteScreenOff(String source, boolean fromLockscreenSurface) {
        long now = android.os.SystemClock.uptimeMillis();
        long revealDelayMillis = nonLockscreenRevealDelayMillis();
        long revealBlockedUntil = fromLockscreenSurface
                ? 0L
                : now + revealDelayMillis;
        synchronized (PixelAodClockView.class) {
            clearBriefAodTriggerLocked();
            lastScreenOffAt = now;
            lastScreenOffFromInteractiveLockscreen = fromLockscreenSurface;
            nonLockscreenAodRevealBlockedUntilAt = revealBlockedUntil;
            if (!fromLockscreenSurface && revealDelayMillis > 0L) {
                lastAodOverlayVisibleAt = 0L;
            }
        }
        startAodTrace(source);
        PixelAodLog.log("noted Pixel AOD screen-off trace=" + currentAodTraceId()
                + " source=" + source
                + " fromInteractiveLockscreen=" + fromLockscreenSurface
                + " revealDelayMs=" + (revealBlockedUntil > now ? revealBlockedUntil - now : 0L)
                + " recentLockscreen={"
                + PixelLockscreenClockView.describeRecentInteractiveLockscreenForAodEntry()
                + "}"
                + " state={" + describeAodState(appContext) + "}");
        logAodPhaseIfChanged(appContext, source + "#noteScreenOff");
    }

    static void noteScreenOffIfUnset(String source) {
        boolean noted = false;
        boolean fromLockscreenSurface =
                PixelLockscreenClockView.wasRecentlyInteractiveLockscreenVisibleForAodEntry();
        long now = android.os.SystemClock.uptimeMillis();
        long revealDelayMillis = nonLockscreenRevealDelayMillis();
        long revealBlockedUntil = fromLockscreenSurface
                ? 0L
                : now + revealDelayMillis;
        synchronized (PixelAodClockView.class) {
            if (lastScreenOffAt <= 0L) {
                clearBriefAodTriggerLocked();
                lastScreenOffAt = now;
                lastScreenOffFromInteractiveLockscreen = fromLockscreenSurface;
                nonLockscreenAodRevealBlockedUntilAt = revealBlockedUntil;
                if (!fromLockscreenSurface && revealDelayMillis > 0L) {
                    lastAodOverlayVisibleAt = 0L;
                }
                noted = true;
            }
        }
        if (noted) {
            startAodTrace(source);
            PixelAodLog.log("seeded Pixel AOD screen-off trace=" + currentAodTraceId()
                    + " source=" + source
                    + " fromInteractiveLockscreen=" + fromLockscreenSurface
                    + " revealDelayMs=" + (revealBlockedUntil > now ? revealBlockedUntil - now : 0L)
                    + " recentLockscreen={"
                    + PixelLockscreenClockView.describeRecentInteractiveLockscreenForAodEntry()
                    + "}"
                    + " state={" + describeAodState(appContext) + "}");
            logAodPhaseIfChanged(appContext, source + "#noteScreenOffIfUnset");
        }
    }

    /** Whether this AOD session's screen-off was from the interactive lockscreen. */
    static boolean wasScreenOffFromInteractiveLockscreen() {
        synchronized (PixelAodClockView.class) {
            return lastScreenOffFromInteractiveLockscreen && lastScreenOffAt > 0L;
        }
    }

    /**
     * Mark that the user is in a real lockscreen clock session (interactive keyguard or
     * finished aod-to-ls restore). Arms LS→AOD weight morph even before noteScreenOff.
     */
    static void noteLockscreenSessionForAodWeight(String source) {
        long now = android.os.SystemClock.uptimeMillis();
        boolean log;
        synchronized (PixelAodClockView.class) {
            log = lockscreenSessionForAodWeightAt <= 0L
                    || now - lockscreenSessionForAodWeightAt > 700L;
            lockscreenSessionForAodWeightAt = now;
        }
        if (log) {
            PixelAodLog.log("noted lockscreen session for AOD weight source=" + source
                    + " trace=" + currentAodTraceId());
        }
    }

    /** Clear on unlock / leave keyguard so non-LS screen-off does not morph. */
    static void clearLockscreenSessionForAodWeight(String source) {
        boolean had;
        synchronized (PixelAodClockView.class) {
            had = lockscreenSessionForAodWeightAt > 0L;
            lockscreenSessionForAodWeightAt = 0L;
        }
        if (had) {
            PixelAodLog.log("cleared lockscreen session for AOD weight source=" + source
                    + " trace=" + currentAodTraceId());
        }
    }

    /**
     * LS→AOD weight morph / early-aod-weight gate.
     * <ul>
     *   <li>False when noteScreenOff already latched a non-lockscreen origin (unlock→app).</li>
     *   <li>True for recent interactive LS marks, LS screen-off latch, or an armed
     *       lockscreen session (aod-to-ls / interactive presentLockscreen).</li>
     * </ul>
     */
    static boolean shouldAnimateLockscreenToAodWeight() {
        long now = android.os.SystemClock.uptimeMillis();
        synchronized (PixelAodClockView.class) {
            // Positive non-LS evidence from noteScreenOff wins (keeps 0.1.256 fix).
            if (lastScreenOffAt > 0L && !lastScreenOffFromInteractiveLockscreen) {
                long offAge = now - lastScreenOffAt;
                if (offAge >= 0L && offAge <= 5_000L) {
                    return false;
                }
            }
            if (lastScreenOffFromInteractiveLockscreen && lastScreenOffAt > 0L) {
                long offAge = now - lastScreenOffAt;
                if (offAge >= 0L && offAge <= 5_000L) {
                    return true;
                }
            }
            if (lockscreenSessionForAodWeightAt > 0L) {
                long sessionAge = now - lockscreenSessionForAodWeightAt;
                // Cover quick re-sleep after aod-to-ls (logs: ~640ms) and longer LS stare.
                if (sessionAge >= 0L && sessionAge <= 30_000L) {
                    return true;
                }
            }
        }
        return PixelLockscreenClockView.wasRecentlyInteractiveLockscreenVisibleForAodEntry();
    }

    static BurnInOffset currentBurnInOffset() {
        synchronized (PixelAodClockView.class) {
            return new BurnInOffset(lastBurnInTranslationX, lastBurnInTranslationY);
        }
    }

    static BurnInOffset consumeRecentBurnInOffset(long windowMillis) {
        synchronized (PixelAodClockView.class) {
            long age = android.os.SystemClock.uptimeMillis() - lastAodOverlayVisibleAt;
            if (lastAodOverlayVisibleAt <= 0L || age < 0L || age > windowMillis) {
                return null;
            }
            lastAodOverlayVisibleAt = 0L;
            return new BurnInOffset(lastBurnInTranslationX, lastBurnInTranslationY);
        }
    }

    static void markRecentAodOverlayVisible(String source) {
        float x;
        float y;
        synchronized (PixelAodClockView.class) {
            lastAodOverlayVisibleAt = android.os.SystemClock.uptimeMillis();
            x = lastBurnInTranslationX;
            y = lastBurnInTranslationY;
        }
        ensureAodTrace(source);
        PixelAodLog.log("marked recent Pixel AOD visible trace=" + currentAodTraceId()
                + " source=" + source
                + " x=" + Math.round(x) + " y=" + Math.round(y)
                + " state={" + describeAodState(appContext) + "}");
    }

    static boolean shouldCustomizeAodNow(Context context) {
        return evaluateAodPolicy(context, "shouldCustomizeAodNow").lifecycleWantsPixelOverlay;
    }

    static boolean shouldApplyModuleAodNow(Context context, String source) {
        return evaluateAodPolicy(context, source).shouldApplyModuleAod;
    }

    static boolean isBriefAodDisplayActive(Context context) {
        if (context == null) {
            return false;
        }
        AodLifecycleState state = currentAodLifecycleState(context);
        return state != null
                && !state.interactive
                && state.triggerBriefActive
                && isModuleEnabled(context)
                && NativeAodAvailabilityAdapter.read(
                        context, isVendorAmbientSessionActive()).configuredEligible;
    }

    static boolean isPowerSavingChargingAodRequested(Context context) {
        if (context == null || !PowerSavingAodController.isPlugged()) return false;
        NativeAodAvailabilityAdapter.Decision nativeAod =
                NativeAodAvailabilityAdapter.read(context, isVendorAmbientSessionActive());
        return PowerSavingAodPolicy.isChargingHoldRequested(
                PixelAodSettings.getBoolean(context,
                        PixelAodSettings.KEY_POWER_SAVING_CHARGING_AOD, true),
                nativeAod.displayMode, nativeAod.configuredEligible, true);
    }

    /** The lockscreen is falling asleep into a native AOD that is configured to appear now. */
    static boolean shouldPrepareLockscreenAodEntry(Context context, String source) {
        if (context == null) {
            return false;
        }
        NativeAodAvailabilityAdapter.Decision nativeAod =
                NativeAodAvailabilityAdapter.read(context, true);
        VendorAmbientSuppressionCapabilities.Snapshot suppression =
                PixelAodRuntimeState.vendorAmbientSuppressionSnapshot();
        return AodEntryHandoffPolicy.shouldPrepareEarlyEntry(
                PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_MODULE_ENABLED, true),
                PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_CUSTOM_AOD, true),
                wasScreenOffFromInteractiveLockscreen(), isDeviceInteractive(context),
                isPocketGuardActive(), nativeAod.configuredEligible,
                nativeAod.scheduleWindowEligible,
                !suppression.baseAodDenied() && isPowerPolicyAllowingAod(
                        context, source, ensureAodTrace(source), false));
    }

    static boolean shouldKeepPowerSavingAodVisibleForCharging(Context context, String source) {
        if (context == null) return false;
        boolean requested = isPowerSavingChargingAodRequested(context);
        String trace = ensureAodTrace(source);
        VendorAmbientSuppressionCapabilities.Snapshot suppression =
                PixelAodRuntimeState.vendorAmbientSuppressionSnapshot();
        boolean powerAllows = requested
                && isPowerPolicyAllowingAod(context, source, trace, false);
        return PowerSavingAodPolicy.shouldKeepChargingVisible(requested,
                isDeviceInteractive(context), isPocketGuardActive(),
                suppression.baseAodDenied(), powerAllows);
    }

    static boolean shouldKeepPowerSavingNotificationVisible(Context context, String source) {
        if (context == null || !PixelPeekNotificationController.hasActiveNativeNotificationWindow()) {
            return false;
        }
        AodLifecycleState state = currentAodLifecycleState(context);
        if (state == null || state.interactive || !state.triggerBriefActive
                || !PowerSavingAodPolicy.NOTIFICATION_TRIGGER_TYPE.equals(state.triggerBriefType)
                || isPocketGuardActive()) {
            return false;
        }
        NativeAodAvailabilityAdapter.Decision nativeAod = NativeAodAvailabilityAdapter.read(
                context, isVendorAmbientSessionActive()
                        || PixelPeekNotificationController.hasActiveNativeNotificationWindow());
        boolean featureEnabled = PixelAodSettings.getBoolean(context,
                PixelAodSettings.KEY_POWER_SAVING_NOTIFICATION_AOD, true);
        if (!PowerSavingAodPolicy.isNotificationEnhancementConfigured(featureEnabled,
                nativeAod.displayMode, nativeAod.configuredEligible,
                NativeOplusPeekSettingAdapter.isEnabled(context))) {
            return false;
        }
        SelectiveBiometricPulseAdapter.Snapshot selectivePulse =
                PixelAodRuntimeState.selectiveBiometricPulseSnapshot();
        VendorAmbientSuppressionCapabilities.Snapshot suppression =
                PixelAodRuntimeState.vendorAmbientSuppressionSnapshot();
        if (selectivePulse.blocksPixelContent() || suppression.baseAodDenied()) {
            return false;
        }
        String trace = ensureAodTrace(source);
        return isPowerPolicyAllowingAod(context, source, trace, false);
    }

    static boolean isModuleAodPolicyAllowingDisplay(Context context, String source) {
        return evaluateAodPolicy(context, source).modulePolicyAllowsDisplay;
    }

    static PixelFingerprintIconPolicy.RefreshMode fingerprintIconRefreshMode(
            Context context, String source, boolean nativeCarrierVisible) {
        if (context == null) {
            return PixelFingerprintIconPolicy.RefreshMode.REFRESH_CARRIER;
        }
        boolean interactive = isDeviceInteractive(context);
        boolean nativeTimeoutFodHidden = PixelAodHook.isFodNativeTimeoutHideLatched(context);
        if (interactive) {
            return PixelFingerprintIconPolicy.RefreshMode.REFRESH_CARRIER;
        }
        OosAodLifecycleAdapter.AodPolicyDecision decision =
                evaluateAodPolicy(context, source + "#fingerprint-refresh");
        boolean powerPolicyDenied = OosAodLifecycleAdapter.isPowerPolicyDenial(
                decision.modulePolicyReason);
        PixelFingerprintIconPolicy.RefreshMode refreshMode =
                PixelFingerprintIconPolicy.refreshMode(
                        interactive, decision.modulePolicyAllowsDisplay,
                        powerPolicyDenied, nativeCarrierVisible, nativeTimeoutFodHidden);
        if (nativeTimeoutFodHidden
                && refreshMode != PixelFingerprintIconPolicy.RefreshMode.REFRESH_CARRIER) {
            PixelAodLog.log("preserved native FOD timeout hide"
                    + " source=" + source
                    + " refreshMode=" + refreshMode
                    + " nativeCarrierVisible=" + nativeCarrierVisible
                    + " modulePolicyReason=" + decision.modulePolicyReason
                    + " trace=" + decision.trace
                    + " state={" + describeAodState(context) + "}");
        } else if (refreshMode == PixelFingerprintIconPolicy.RefreshMode.SKIP) {
            PixelAodLog.log("Pixel fingerprint icon refresh skipped"
                    + " source=" + source
                    + " reason=power-policy-denied-native-hide"
                    + " modulePolicyReason=" + decision.modulePolicyReason
                    + " trace=" + decision.trace
                    + " state={" + describeAodState(context) + "}");
        }
        return refreshMode;
    }

    static boolean shouldRefreshFingerprintIcon(Context context, String source) {
        return fingerprintIconRefreshMode(context, source, false)
                != PixelFingerprintIconPolicy.RefreshMode.SKIP;
    }

    static boolean isContinuousAodPolicyAllowingDisplay(Context context, String source) {
        if (context == null) return false;
        String trace = ensureAodTrace(source);
        NativeAodAvailabilityAdapter.Decision nativeAod =
                NativeAodAvailabilityAdapter.read(context, isVendorAmbientSessionActive());
        boolean powerAllows = isPowerPolicyAllowingAod(context, source, trace, false);
        VendorAmbientSuppressionCapabilities.Snapshot suppression =
                PixelAodRuntimeState.vendorAmbientSuppressionSnapshot();
        boolean chargingOverride = isPowerSavingChargingAodRequested(context)
                && !isDeviceInteractive(context) && !isPocketGuardActive()
                && !suppression.baseAodDenied();
        boolean allowed = isModuleEnabled(context) && powerAllows
                && (nativeAod.continuousEligible || chargingOverride);
        PixelAodLog.log("AOD continuous policy source=" + source
                + " allowed=" + allowed + " nativeMode=" + nativeAod.displayMode
                + " chargingOverride=" + chargingOverride
                + " nativeAod={" + nativeAod.describe() + "}"
                + " trace=" + trace + " state={" + describeAodState(context) + "}");
        return allowed;
    }

    static boolean isContinuousAodConfiguredForEntry(Context context, String source) {
        if (context == null) return false;
        String trace = ensureAodTrace(source);
        NativeAodAvailabilityAdapter.Decision nativeAod = NativeAodAvailabilityAdapter.read(context, false);
        VendorAmbientSuppressionCapabilities.Snapshot suppression =
                PixelAodRuntimeState.vendorAmbientSuppressionSnapshot();
        boolean chargingEntry = isPowerSavingChargingAodRequested(context)
                && !isPocketGuardActive() && !suppression.baseAodDenied();
        boolean allowed = isModuleEnabled(context)
                && isPowerPolicyAllowingAod(context, source, trace, false)
                && (nativeAod.prearmEligible || chargingEntry);
        PixelAodLog.log("AOD entry configuration policy source=" + source
                + " allowed=" + allowed + " nativeMode=" + nativeAod.displayMode
                + " chargingEntry=" + chargingEntry
                + " nativeAod={" + nativeAod.describe() + "}" + " trace=" + trace);
        return allowed;
    }

    static void refreshNativeAodEligibility(String source) {
        Context context = appContext;
        if (context == null) {
            return;
        }
        NativeAodAvailabilityAdapter.Decision nativeAod =
                NativeAodAvailabilityAdapter.read(context, isVendorAmbientSessionActive());
        boolean active = isAodActive();
        PixelAodLog.log("native AOD eligibility refreshed source=" + source
                + " active=" + active
                + " nativeMode=" + nativeAod.displayMode
                + " nativeAod={" + nativeAod.describe() + "}"
                + " state={" + describeAodState(context) + "}");
        if (!nativeAod.provisioned) {
            invalidateVendorAmbientSession(source + "#provisioning-terminal");
            hideAllAodOverlays(source + "#provisioning-terminal");
            return;
        }
        if (active && !isContinuousAodPolicyAllowingDisplay(
                context, source + "#continuous-eligibility")) {
            setAodActive(false, source + "#continuous-ineligible");
        }
        refreshAodPolicyConsumers(source + "#native-aod-eligibility");
    }

    static OosAodLifecycleAdapter.AodPolicyDecision evaluateAodPolicy(
            Context context, String source) {
        // Every lifecycle consumer must observe the same live pocket/proximity authority. The
        // visual overlay path already passed this explicitly, but default callers such as the
        // DreamService OFF interceptor previously hard-coded proximityBlocked=false. During the
        // Power Saving charging hold that could turn a vendor pocket-mode OFF request back into
        // DOZE_SUSPEND and leave AOD visible in a pocket.
        return evaluateAodPolicy(context, source, isPocketGuardActive(), false);
    }

    private static OosAodLifecycleAdapter.AodPolicyDecision evaluateAodPolicy(
            Context context, String source, boolean proximityBlocked,
            boolean expandedShadeBlocked) {
        String normalizedSource = TextUtils.isEmpty(source) ? "unknown" : source;
        String trace = ensureAodTrace(normalizedSource);
        Context ctx = context != null ? context : appContext;
        AodLifecycleState state = currentAodLifecycleState(ctx);
        if (maybeStartNativeShortWakeTrigger(ctx, normalizedSource, trace, state)) {
            state = currentAodLifecycleState(ctx);
        }
        OosAodLifecycleAdapter.ModulePolicy modulePolicy =
                evaluateModuleAodPolicy(ctx, normalizedSource, trace, state);
        OosAodLifecycleAdapter.AodPolicyDecision decision =
                OosAodLifecycleAdapter.evaluatePolicy(
                normalizedSource,
                trace,
                state,
                modulePolicy,
                proximityBlocked,
                expandedShadeBlocked);
        logAodPolicyDecision(decision);
        return decision;
    }

    private static OosAodLifecycleAdapter.ModulePolicy evaluateModuleAodPolicy(
            Context context, String source, String trace, AodLifecycleState state) {
        if (context == null) {
            PixelAodLog.log("AOD module policy blocked source=" + source
                    + " reason=no-context"
                    + " trace=" + trace
                    + " state={" + describeAodState(null) + "}");
            return new OosAodLifecycleAdapter.ModulePolicy(false, false, false, false,
                    "no-context", "unknown", false, false);
        }
        boolean moduleEnabled = isModuleEnabled(context);
        boolean triggerBriefActive = state != null && state.triggerBriefActive;
        NativeAodAvailabilityAdapter.Decision nativeAod =
                NativeAodAvailabilityAdapter.read(context, isVendorAmbientSessionActive());
        String displayMode = nativeAod.displayMode;
        boolean withinSchedule = nativeAod.scheduleWindowEligible;
        if (!moduleEnabled) {
            PixelAodLog.log("AOD module policy blocked source=" + source
                    + " reason=module-disabled"
                    + " displayMode=" + displayMode
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return new OosAodLifecycleAdapter.ModulePolicy(false, false, false, false,
                    "module-disabled", displayMode, withinSchedule, triggerBriefActive);
        }
        SelectiveBiometricPulseAdapter.Snapshot selectivePulse =
                PixelAodRuntimeState.selectiveBiometricPulseSnapshot();
        if (selectivePulse.blocksPixelContent()) {
            PixelAodLog.log("AOD module policy blocked source=" + source
                    + " reason=" + selectivePulse.blockReason()
                    + " displayMode=" + displayMode
                    + " selectivePulse={" + selectivePulse.describe() + "}"
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return new OosAodLifecycleAdapter.ModulePolicy(false, moduleEnabled, false, false,
                    selectivePulse.blockReason(), displayMode, withinSchedule,
                    triggerBriefActive);
        }
        OosAodLifecycleAdapter.PowerPolicyDecision powerPolicy =
                evaluateAndLogPowerPolicy(context, source, trace, false);
        if (!powerPolicy.allowsDisplay) {
            return new OosAodLifecycleAdapter.ModulePolicy(false, moduleEnabled, false, false,
                    powerPolicy.reason, displayMode, withinSchedule, triggerBriefActive);
        }
        VendorAmbientSuppressionCapabilities.Snapshot vendorSuppression =
                PixelAodRuntimeState.vendorAmbientSuppressionSnapshot();
        boolean nativePeekContinuous = PixelPeekPresentationPolicy.shouldPreserveContinuousAod(
                PixelPeekNotificationController.hasActiveNativeNotificationWindow()
                        && NativeOplusPeekSettingAdapter.isEnabled(context),
                nativeAod.configuredEligible, nativeAod.displayMode,
                nativeAod.scheduleWindowEligible,
                Boolean.TRUE.equals(vendorSuppression.alwaysOnSuppressed));
        boolean vendorBaseAodSuppressed = vendorSuppression.baseAodDenied()
                && !nativePeekContinuous;
        boolean transitionPrearm = state != null
                && !state.interactive
                && !state.active
                && (state.entryDelay || state.graceWindow);
        boolean chargingContinuous = isPowerSavingChargingAodRequested(context);
        boolean nativeContinuousReady = nativeAod.continuousEligible
                || chargingContinuous
                || nativePeekContinuous
                || (transitionPrearm && nativeAod.prearmEligible);
        nativeContinuousReady = nativeContinuousReady && !vendorBaseAodSuppressed;
        boolean continuousAllowed = nativeContinuousReady;
        boolean triggerBriefAllowed = triggerBriefActive && nativeAod.configuredEligible;
        if (triggerBriefAllowed) {
            PixelAodLog.log("AOD module policy allowed source=" + source
                    + " reason=trigger-brief-display"
                    + " displayMode=" + displayMode
                    + " withinSchedule=" + withinSchedule
                    + " transitionPrearm=" + transitionPrearm
                    + " nativeAod={" + nativeAod.describe() + "}"
                    + " vendorSuppression={" + vendorSuppression.describe() + "}"
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return new OosAodLifecycleAdapter.ModulePolicy(true, moduleEnabled, continuousAllowed,
                    true, "trigger-brief-display", displayMode, withinSchedule,
                    true, shouldKeepDozeAliveForTriggerBrief(
                            context, state, displayMode, nativeAod, vendorSuppression,
                            chargingContinuous));
        }
        if (continuousAllowed) {
            return new OosAodLifecycleAdapter.ModulePolicy(true, moduleEnabled, true, false,
                    nativePeekContinuous ? "continuous-native-aod-native-peek"
                            : "continuous-native-aod",
                    displayMode, withinSchedule, false, chargingContinuous);
        }
        if (!nativeContinuousReady) {
            String blockedReason = vendorBaseAodSuppressed
                    ? vendorSuppression.baseAodReasonLabel() : nativeAod.reason;
            PixelAodLog.log("AOD module policy blocked source=" + source
                    + " reason=" + blockedReason
                    + " displayMode=" + displayMode
                    + " withinSchedule=" + withinSchedule
                    + " nativeAod={" + nativeAod.describe() + "}"
                    + " vendorSuppression={" + vendorSuppression.describe() + "}"
                    + " trace=" + trace
                    + " state={" + describeAodState(context) + "}");
            return new OosAodLifecycleAdapter.ModulePolicy(false, moduleEnabled, false, false,
                    blockedReason, displayMode, withinSchedule, false);
        }
        PixelAodLog.log("AOD module policy blocked source=" + source
                + " reason=native-aod-not-present"
                + " displayMode=" + displayMode
                + " withinSchedule=" + withinSchedule
                + " trace=" + trace
                + " state={" + describeAodState(context) + "}");
        return new OosAodLifecycleAdapter.ModulePolicy(false, moduleEnabled, false, false,
                "native-aod-not-present", displayMode, withinSchedule, false);
    }

    private static boolean shouldKeepDozeAliveForTriggerBrief(Context context,
            AodLifecycleState state, String displayMode,
            NativeAodAvailabilityAdapter.Decision nativeAod,
            VendorAmbientSuppressionCapabilities.Snapshot vendorSuppression,
            boolean chargingContinuous) {
        boolean notificationWindowAttached =
                PixelPeekNotificationController.hasActiveNativeNotificationWindow();
        boolean notificationBriefHold = notificationWindowAttached
                && state != null && !state.interactive
                && PowerSavingAodPolicy.NOTIFICATION_TRIGGER_TYPE.equals(state.triggerBriefType)
                && PowerSavingAodPolicy.isNotificationEnhancementConfigured(
                        PixelAodSettings.getBoolean(context,
                                PixelAodSettings.KEY_POWER_SAVING_NOTIFICATION_AOD, true),
                        displayMode, nativeAod.configuredEligible,
                        NativeOplusPeekSettingAdapter.isEnabled(context))
                && !vendorSuppression.baseAodDenied();
        return PowerSavingAodPolicy.shouldKeepNativeDozeAliveForPowerSaving(
                chargingContinuous, notificationWindowAttached, notificationBriefHold);
    }

    private static boolean maybeStartNativeShortWakeTrigger(Context context, String source,
            String trace, AodLifecycleState state) {
        if (context == null || state == null || state.interactive || state.triggerBriefActive) {
            return false;
        }
        if (PixelAodRuntimeState.selectiveBiometricPulseSnapshot().blocksPixelContent()) {
            return false;
        }
        NativeAodAvailabilityAdapter.Decision nativeAod =
                NativeAodAvailabilityAdapter.read(context, isVendorAmbientSessionActive());
        String displayMode = nativeAod.displayMode;
        if (!isModuleEnabled(context) || !nativeAod.configuredEligible || isAodActive()) {
            return false;
        }
        if (!state.displayAod) {
            return false;
        }
        if (isProximityNear()) {
            PixelAodLog.log("blocked native short-wake Pixel AOD trigger"
                    + " source=" + source
                    + " reason=proximity-near"
                    + " displayMode=" + displayMode
                    + " trace=" + trace
                    + " state={" + state.describe(lastAodCompactClock, lastAodClockWeight) + "}");
            return false;
        }
        boolean withinSchedule = nativeAod.scheduleWindowEligible;
        OosAodLifecycleAdapter.TriggerBehavior behavior =
                OosAodLifecycleAdapter.behaviorForTrigger(
                        state.nativeTriggerType,
                        state.nativeTriggerSource,
                        state.nativeTriggerDetail);
        boolean implicitDisplayWake =
                isImplicitDisplayWakeTriggerCandidate(state, behavior);
        if (behavior == null || (!behavior.startsBriefDisplay && !implicitDisplayWake)) {
            PixelAodLog.log("skipped native short-wake Pixel AOD trigger"
                    + " source=" + source
                    + " reason=non-display-trigger"
                    + " displayMode=" + displayMode
                    + " withinSchedule=" + withinSchedule
                    + " triggerEvent=" + (behavior != null ? behavior.eventLabel : "none")
                    + " triggerRule=" + (behavior != null ? behavior.ruleLabel : "none")
                    + " triggerCategory="
                    + (behavior != null ? behavior.categoryLabel : "none")
                    + " triggerDisplayMode="
                    + (behavior != null ? behavior.displayModeLabel : "none")
                    + " futureAction=" + (behavior != null ? behavior.futureAction : "none")
                    + " trace=" + trace
                    + " nativeTriggerAgeMs=" + ageSince(state.now, state.nativeTriggerAt)
                    + " state={" + state.describe(lastAodCompactClock, lastAodClockWeight)
                    + "}");
            return false;
        }
        if (!isRecentUptime(state.now, state.nativeTriggerAt,
                NATIVE_SHORT_WAKE_TRIGGER_FRESHNESS_MS)) {
            PixelAodLog.log("skipped native short-wake Pixel AOD trigger"
                    + " source=" + source
                    + " reason=stale-native-trigger"
                    + " displayMode=" + displayMode
                    + " withinSchedule=" + withinSchedule
                    + " trace=" + trace
                    + " nativeTriggerAgeMs=" + ageSince(state.now, state.nativeTriggerAt)
                    + " state={" + state.describe(lastAodCompactClock, lastAodClockWeight) + "}");
            return false;
        }
        String triggerKey = nativeShortWakeTriggerKey(state);
        synchronized (PixelAodClockView.class) {
            if (TextUtils.equals(lastNativeShortWakeTriggerKey, triggerKey)) {
                PixelAodLog.log("skipped native short-wake Pixel AOD trigger"
                        + " source=" + source
                        + " reason=already-consumed-native-trigger"
                        + " displayMode=" + displayMode
                        + " withinSchedule=" + withinSchedule
                        + " trace=" + trace
                        + " key=" + triggerKey
                        + " consumedAgeMs=" + ageSince(state.now, lastNativeShortWakeTriggerAt)
                        + " state={" + state.describe(lastAodCompactClock, lastAodClockWeight) + "}");
                return false;
            }
        }
        String triggerType = implicitDisplayWake ? "native-display-wake" : "native-short-wake";
        boolean started = startVendorTransientAodPresentation(triggerType, source,
                "displayState=" + displayStateLabel(state.displayState)
                        + " withinSchedule=" + withinSchedule
                        + " mode=" + displayMode
                        + " triggerEvent=" + (behavior != null ? behavior.eventLabel : "none")
                        + " triggerRule=" + (behavior != null ? behavior.ruleLabel : "none")
                        + " triggerCategory="
                        + (behavior != null ? behavior.categoryLabel : "none")
                        + " triggerDisplayMode="
                        + (behavior != null ? behavior.displayModeLabel : "none")
                        + " implicitDisplayWake=" + implicitDisplayWake,
                state.now, state);
        if (started) {
            synchronized (PixelAodClockView.class) {
                lastNativeShortWakeTriggerKey = triggerKey;
                lastNativeShortWakeTriggerAt = state.now;
            }
        }
        PixelAodLog.log("native short-wake trigger candidate source=" + source
                + " started=" + started
                + " displayMode=" + displayMode
                + " withinSchedule=" + withinSchedule
                + " implicitDisplayWake=" + implicitDisplayWake
                + " triggerRule=" + (behavior != null ? behavior.ruleLabel : "none")
                + " triggerCategory=" + (behavior != null ? behavior.categoryLabel : "none")
                + " trace=" + trace
                + " state={" + describeAodState(context) + "}");
        return started;
    }

    private static boolean isImplicitDisplayWakeTriggerCandidate(AodLifecycleState state,
            OosAodLifecycleAdapter.TriggerBehavior behavior) {
        if (state == null || !state.displayAod || state.triggerBriefActive) {
            return false;
        }
        long screenOffAge = ageSince(state.now, state.screenOffAt);
        if (screenOffAge < IMPLICIT_DISPLAY_WAKE_MIN_SCREEN_OFF_AGE_MS) {
            return false;
        }
        if (behavior != null && behavior.releasesDisplayGuard) {
            return true;
        }
        return state.previousDisplayState == Display.STATE_OFF
                && isRecentUptime(state.now, state.displayStateChangedAt,
                NATIVE_SHORT_WAKE_TRIGGER_FRESHNESS_MS);
    }

    private static String nativeShortWakeTriggerKey(AodLifecycleState state) {
        if (state == null) {
            return "";
        }
        return state.traceId
                + "|" + state.nativeTriggerType
                + "|" + state.nativeTriggerSource
                + "|" + state.nativeTriggerDetail
                + "|" + state.nativeTriggerAt;
    }

    private static boolean isModuleEnabled(Context context) {
        return PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_MODULE_ENABLED, true);
    }

    private static void logAodPolicyDecision(OosAodLifecycleAdapter.AodPolicyDecision decision) {
        PixelAodLog.log("AOD policy decision", () -> "AOD policy decision source="
                + decision.source
                + " trace=" + decision.trace
                + " shouldDrawPixelOverlay=" + decision.shouldDrawPixelOverlay
                + " shouldKeepNativeDozeAlive=" + decision.shouldKeepNativeDozeAlive
                + " shouldSuppressStockAodViews=" + decision.shouldSuppressStockAodViews
                + " shouldAllowNativeHideCallbacks=" + decision.shouldAllowNativeHideCallbacks
                + " lifecycleWantsPixelOverlay=" + decision.lifecycleWantsPixelOverlay
                + " modulePolicyAllowsDisplay=" + decision.modulePolicyAllowsDisplay
                + " shouldApplyModuleAod=" + decision.shouldApplyModuleAod
                + " proximityBlocked=" + decision.proximityBlocked
                + " expandedShadeBlocked=" + decision.expandedShadeBlocked
                + " reasons={draw=" + decision.drawReason
                + ",keepDoze=" + decision.keepNativeDozeReason
                + ",stock=" + decision.stockSuppressionReason
                + ",nativeHide=" + decision.nativeHideCallbackReason
                + ",module=" + decision.modulePolicyReason + "}"
                + " displayMode=" + decision.stateDisplayMode()
                + " withinSchedule=" + decision.stateWithinSchedule()
                + " state={" + describeAodState(appContext) + "}");
    }

    static boolean isInAodEntryTransitionWindow(long windowMillis) {
        return currentAodLifecycleState(null).isInEntryTransitionWindow(windowMillis);
    }

    static boolean shouldBridgeLockscreenDuringAodEntry(Context context, long windowMillis) {
        AodLifecycleState state = currentAodLifecycleState(context);
        boolean inEntryWindow =
                OosAodLifecycleAdapter.shouldBridgeLockscreenDuringAodEntry(state, windowMillis);
        if (!inEntryWindow) {
            return false;
        }
        OosAodLifecycleAdapter.AodPolicyDecision decision =
                evaluateAodPolicy(context, "lockscreen-bridge");
        boolean bridge = decision.shouldApplyModuleAod;
        PixelAodLog.log("AOD lockscreen bridge decision trace=" + decision.trace
                + " bridge=" + bridge
                + " inEntryWindow=" + inEntryWindow
                + " shouldApplyModuleAod=" + decision.shouldApplyModuleAod
                + " reason=" + decision.drawReason
                + " state={" + describeAodState(context) + "}");
        return bridge;
    }

    private static boolean isAllowedAodEntryDelay(long now, long then) {
        if (then <= 0L) {
            return false;
        }
        long age = now - then;
        return age >= 0L && age < AOD_ENTRY_DELAY_MILLIS;
    }

    private static boolean isAllowedAodEntryAge(long now, long then) {
        if (then <= 0L) {
            return false;
        }
        long age = now - then;
        return age >= 0L && age <= AOD_ENTRY_GRACE_MILLIS;
    }

    private static boolean isRecentUptime(long now, long then, long windowMillis) {
        if (then <= 0L) {
            return false;
        }
        long age = now - then;
        return age >= 0L && age <= windowMillis;
    }

    static boolean isDisplayInAodState(Context context) {
        int state = currentDisplayState(context);
        return state == Display.STATE_DOZE || state == Display.STATE_DOZE_SUSPEND;
    }

    private static int currentDisplayState(Context context) {
        try {
            if (context == null) {
                return -1;
            }
            Display display = PrimaryDisplayPolicy.primaryDisplay(context);
            if (display == null) {
                return -1;
            }
            return display.getState();
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static String displayStateLabel(int state) {
        switch (state) {
            case Display.STATE_OFF:
                return "OFF(" + state + ")";
            case Display.STATE_ON:
                return "ON(" + state + ")";
            case Display.STATE_DOZE:
                return "DOZE(" + state + ")";
            case Display.STATE_DOZE_SUSPEND:
                return "DOZE_SUSPEND(" + state + ")";
            default:
                return "STATE_" + state;
        }
    }

    static void onNativeNotificationWindowChanged(String source) {
        refreshAodPolicyConsumers(source + "#native-notification-window");
    }

    private static boolean shouldPreserveContinuousAodDuringNativePeek(
            Context context, boolean nativeWindowAttached) {
        if (context == null || !nativeWindowAttached
                || !NativeOplusPeekSettingAdapter.isEnabled(context)) {
            return false;
        }
        NativeAodAvailabilityAdapter.Decision nativeAod =
                NativeAodAvailabilityAdapter.read(context, isVendorAmbientSessionActive());
        VendorAmbientSuppressionCapabilities.Snapshot suppression =
                PixelAodRuntimeState.vendorAmbientSuppressionSnapshot();
        return PixelPeekPresentationPolicy.shouldPreserveContinuousAod(
                true, nativeAod.configuredEligible, nativeAod.displayMode,
                nativeAod.scheduleWindowEligible,
                Boolean.TRUE.equals(suppression.alwaysOnSuppressed));
    }

    private static AodLifecycleState currentAodLifecycleState(Context context) {
        long now = SystemClock.uptimeMillis();
        boolean active;
        long screenOffAt;
        boolean screenOffFromInteractiveLockscreen;
        long aodActivatedAt;
        long overlayVisibleAt;
        String traceId;
        String traceSource;
        long traceAt;
        String triggerType;
        String triggerSource;
        String triggerDetail;
        long triggerAt;
        String briefTriggerType;
        String briefTriggerSource;
        String briefTriggerDetail;
        long briefTriggerStartedAt;
        String notificationPulseRule;
        String notificationPulseCategory;
        String notificationPulseSource;
        String notificationPulseTrace;
        String notificationPulsePackages;
        String notificationPulsePolicy;
        String notificationPulsePolicyReason;
        String notificationPulsePolicyAction;
        boolean notificationPulsePolicyNativeCompatible;
        boolean notificationPulsePolicyBlocked;
        int notificationPulseRawCount;
        int notificationPulseUsableCount;
        int notificationPulseMediaCount;
        long notificationPulseAt;
        long revealBlockedUntilAt;
        synchronized (PixelAodClockView.class) {
            if (TextUtils.isEmpty(lastAodTraceId)) {
                startAodTraceLocked("auto");
            }
            active = aodActive;
            screenOffAt = lastScreenOffAt;
            screenOffFromInteractiveLockscreen = lastScreenOffFromInteractiveLockscreen;
            aodActivatedAt = lastAodActivatedAt;
            overlayVisibleAt = lastAodOverlayVisibleAt;
            revealBlockedUntilAt = nonLockscreenAodRevealBlockedUntilAt;
            traceId = lastAodTraceId;
            traceSource = lastAodTraceSource;
            traceAt = lastAodTraceAt;
            triggerType = lastNativeTriggerType;
            triggerSource = lastNativeTriggerSource;
            triggerDetail = lastNativeTriggerDetail;
            triggerAt = lastNativeTriggerAt;
            briefTriggerType = briefAodTriggerType;
            briefTriggerSource = briefAodTriggerSource;
            briefTriggerDetail = briefAodTriggerDetail;
            briefTriggerStartedAt = briefAodTriggerStartedAt;
            notificationPulseRule = lastNotificationPulseRule;
            notificationPulseCategory = lastNotificationPulseCategory;
            notificationPulseSource = lastNotificationPulseSource;
            notificationPulseTrace = lastNotificationPulseTrace;
            notificationPulsePackages = lastNotificationPulsePackages;
            notificationPulsePolicy = lastNotificationPulsePolicy;
            notificationPulsePolicyReason = lastNotificationPulsePolicyReason;
            notificationPulsePolicyAction = lastNotificationPulsePolicyAction;
            notificationPulsePolicyNativeCompatible =
                    lastNotificationPulsePolicyNativeCompatible;
            notificationPulsePolicyBlocked = lastNotificationPulsePolicyBlocked;
            notificationPulseRawCount = lastNotificationPulseRawCount;
            notificationPulseUsableCount = lastNotificationPulseUsableCount;
            notificationPulseMediaCount = lastNotificationPulseMediaCount;
            notificationPulseAt = lastNotificationPulseAt;
        }
        int displayState = currentDisplayState(context);
        int previousDisplayState;
        long displayStateChangedAt;
        boolean displayStateChanged;
        synchronized (PixelAodClockView.class) {
            previousDisplayState = previousObservedDisplayState;
            displayStateChangedAt = lastDisplayStateChangedAt;
            displayStateChanged = false;
            if (lastObservedDisplayState != displayState) {
                previousDisplayState = lastObservedDisplayState;
                previousObservedDisplayState = lastObservedDisplayState;
                lastObservedDisplayState = displayState;
                lastDisplayStateChangedAt = now;
                displayStateChangedAt = now;
                displayStateChanged = true;
            }
        }
        boolean interactive = isDeviceInteractive(context);
        boolean displayAod = displayState == Display.STATE_DOZE
                || displayState == Display.STATE_DOZE_SUSPEND;
        boolean triggerBriefArmed = briefTriggerStartedAt > 0L;
        boolean nativeNotificationWindow =
                PixelPeekNotificationController.hasActiveNativeNotificationWindow();
        boolean nativeNotificationBriefWindow = triggerBriefArmed
                && PowerSavingAodPolicy.NOTIFICATION_TRIGGER_TYPE.equals(briefTriggerType)
                && nativeNotificationWindow;
        boolean vendorTransientSurfaceAvailable =
                displayAod || nativeNotificationBriefWindow;
        boolean triggerBriefActive = OosAodLifecycleAdapter.shouldPresentVendorTransientScene(
                triggerBriefArmed, interactive, vendorTransientSurfaceAvailable);
        if (triggerBriefArmed && !triggerBriefActive
                && (interactive || !vendorTransientSurfaceAvailable)) {
            synchronized (PixelAodClockView.class) {
                if (briefAodTriggerStartedAt == briefTriggerStartedAt) {
                    clearBriefAodTriggerLocked();
                }
            }
        }
        boolean entryDelay = isAllowedAodEntryDelay(now, screenOffAt)
                || isAllowedAodEntryDelay(now, aodActivatedAt);
        boolean graceWindow = isAllowedAodEntryAge(now, screenOffAt)
                || isAllowedAodEntryAge(now, aodActivatedAt);
        boolean recentOverlayVisible =
                isRecentUptime(now, overlayVisibleAt, AOD_FORCE_DOZE_RECENT_OVERLAY_MILLIS);
        boolean nativePeekContinuousWindow =
                shouldPreserveContinuousAodDuringNativePeek(context, nativeNotificationWindow);
        boolean rawShouldDrawPixelAod = context != null
                && !interactive
                && NonLockscreenAodVisibilityGate.shouldDraw(screenOffFromInteractiveLockscreen,
                displayAod || nativePeekContinuousWindow, entryDelay, triggerBriefActive,
                active, graceWindow);
        boolean revealBlocked = rawShouldDrawPixelAod
                && revealBlockedUntilAt > 0L
                && now >= screenOffAt
                && now < revealBlockedUntilAt;
        boolean shouldDrawPixelAod = rawShouldDrawPixelAod && !revealBlocked;
        return new AodLifecycleState(now, active, screenOffAt, aodActivatedAt,
                overlayVisibleAt, revealBlockedUntilAt, revealBlocked, traceId,
                traceSource, traceAt, displayState, previousDisplayState,
                displayStateChangedAt, displayStateChanged, interactive, displayAod,
                entryDelay, graceWindow, recentOverlayVisible, shouldDrawPixelAod,
                triggerType, triggerSource, triggerDetail, triggerAt, triggerBriefActive,
                briefTriggerType, briefTriggerSource, briefTriggerDetail,
                briefTriggerStartedAt, notificationPulseRule,
                notificationPulseCategory, notificationPulseSource, notificationPulseTrace,
                notificationPulsePackages, notificationPulsePolicy,
                notificationPulsePolicyReason, notificationPulsePolicyAction,
                notificationPulsePolicyNativeCompatible, notificationPulsePolicyBlocked,
                notificationPulseRawCount,
                notificationPulseUsableCount, notificationPulseMediaCount,
                notificationPulseAt);
    }

    static final class AodLifecycleState {
        final long now;
        final boolean active;
        final long screenOffAt;
        final long aodActivatedAt;
        final long overlayVisibleAt;
        final long revealBlockedUntilAt;
        final boolean revealBlocked;
        final String traceId;
        final String traceSource;
        final long traceAt;
        final int displayState;
        final int previousDisplayState;
        final long displayStateChangedAt;
        final boolean displayStateChanged;
        final boolean interactive;
        final boolean displayAod;
        final boolean entryDelay;
        final boolean graceWindow;
        final boolean recentOverlayVisible;
        final boolean shouldDrawPixelAod;
        final String nativeTriggerType;
        final String nativeTriggerSource;
        final String nativeTriggerDetail;
        final long nativeTriggerAt;
        final boolean triggerBriefActive;
        final String triggerBriefType;
        final String triggerBriefSource;
        final String triggerBriefDetail;
        final long triggerBriefStartedAt;
        final String notificationPulseRule;
        final String notificationPulseCategory;
        final String notificationPulseSource;
        final String notificationPulseTrace;
        final String notificationPulsePackages;
        final String notificationPulsePolicy;
        final String notificationPulsePolicyReason;
        final String notificationPulsePolicyAction;
        final boolean notificationPulsePolicyNativeCompatible;
        final boolean notificationPulsePolicyBlocked;
        final int notificationPulseRawCount;
        final int notificationPulseUsableCount;
        final int notificationPulseMediaCount;
        final long notificationPulseAt;

        AodLifecycleState(long now, boolean active, long screenOffAt, long aodActivatedAt,
                long overlayVisibleAt, long revealBlockedUntilAt, boolean revealBlocked,
                String traceId, String traceSource, long traceAt, int displayState,
                int previousDisplayState, long displayStateChangedAt, boolean displayStateChanged,
                boolean interactive, boolean displayAod, boolean entryDelay,
                boolean graceWindow, boolean recentOverlayVisible, boolean shouldDrawPixelAod,
                String nativeTriggerType,
                String nativeTriggerSource, String nativeTriggerDetail, long nativeTriggerAt,
                boolean triggerBriefActive, String triggerBriefType,
                String triggerBriefSource, String triggerBriefDetail,
                long triggerBriefStartedAt,
                String notificationPulseRule, String notificationPulseCategory,
                String notificationPulseSource, String notificationPulseTrace,
                String notificationPulsePackages, String notificationPulsePolicy,
                String notificationPulsePolicyReason, String notificationPulsePolicyAction,
                boolean notificationPulsePolicyNativeCompatible,
                boolean notificationPulsePolicyBlocked, int notificationPulseRawCount,
                int notificationPulseUsableCount, int notificationPulseMediaCount,
                long notificationPulseAt) {
            this.now = now;
            this.active = active;
            this.screenOffAt = screenOffAt;
            this.aodActivatedAt = aodActivatedAt;
            this.overlayVisibleAt = overlayVisibleAt;
            this.revealBlockedUntilAt = revealBlockedUntilAt;
            this.revealBlocked = revealBlocked;
            this.traceId = traceId;
            this.traceSource = traceSource;
            this.traceAt = traceAt;
            this.displayState = displayState;
            this.previousDisplayState = previousDisplayState;
            this.displayStateChangedAt = displayStateChangedAt;
            this.displayStateChanged = displayStateChanged;
            this.interactive = interactive;
            this.displayAod = displayAod;
            this.entryDelay = entryDelay;
            this.graceWindow = graceWindow;
            this.recentOverlayVisible = recentOverlayVisible;
            this.shouldDrawPixelAod = shouldDrawPixelAod;
            this.nativeTriggerType = nativeTriggerType;
            this.nativeTriggerSource = nativeTriggerSource;
            this.nativeTriggerDetail = nativeTriggerDetail;
            this.nativeTriggerAt = nativeTriggerAt;
            this.triggerBriefActive = triggerBriefActive;
            this.triggerBriefType = triggerBriefType;
            this.triggerBriefSource = triggerBriefSource;
            this.triggerBriefDetail = triggerBriefDetail;
            this.triggerBriefStartedAt = triggerBriefStartedAt;
            this.notificationPulseRule = notificationPulseRule;
            this.notificationPulseCategory = notificationPulseCategory;
            this.notificationPulseSource = notificationPulseSource;
            this.notificationPulseTrace = notificationPulseTrace;
            this.notificationPulsePackages = notificationPulsePackages;
            this.notificationPulsePolicy = notificationPulsePolicy;
            this.notificationPulsePolicyReason = notificationPulsePolicyReason;
            this.notificationPulsePolicyAction = notificationPulsePolicyAction;
            this.notificationPulsePolicyNativeCompatible = notificationPulsePolicyNativeCompatible;
            this.notificationPulsePolicyBlocked = notificationPulsePolicyBlocked;
            this.notificationPulseRawCount = notificationPulseRawCount;
            this.notificationPulseUsableCount = notificationPulseUsableCount;
            this.notificationPulseMediaCount = notificationPulseMediaCount;
            this.notificationPulseAt = notificationPulseAt;
        }

        boolean shouldDrawPixelAod() {
            return shouldDrawPixelAod;
        }

        boolean isInEntryTransitionWindow(long windowMillis) {
            return isRecentUptime(now, screenOffAt, windowMillis)
                    || isRecentUptime(now, aodActivatedAt, windowMillis);
        }

        String phase() {
            if (interactive) {
                return "interactive";
            }
            if (displayAod && shouldDrawPixelAod) {
                return "aod-visible";
            }
            if (revealBlocked) {
                return "entering-aod-reveal-blocked";
            }
            if (entryDelay) {
                return "entering-aod";
            }
            if (active && graceWindow) {
                return "aod-grace";
            }
            if (active) {
                return "aod-active-waiting-display";
            }
            return "inactive";
        }

        String describe(boolean compact, int weight) {
            return "phase=" + phase()
                    + " active=" + active
                    + " customizeNow=" + shouldDrawPixelAod
                    + " interactive=" + interactive
                    + " displayState=" + displayStateLabel(displayState)
                    + " previousDisplayState=" + displayStateLabel(previousDisplayState)
                    + " displayStateAgeMs=" + ageSince(now, displayStateChangedAt)
                    + " displayStateChanged=" + displayStateChanged
                    + " displayAod=" + displayAod
                    + " screenOffAgeMs=" + ageSince(now, screenOffAt)
                    + " aodAgeMs=" + ageSince(now, aodActivatedAt)
                    + " overlayAgeMs=" + ageSince(now, overlayVisibleAt)
                    + " recentOverlayVisible=" + recentOverlayVisible
                    + " revealBlocked=" + revealBlocked
                    + " revealRemainingMs=" + Math.max(0L, revealBlockedUntilAt - now)
                    + " trace=" + traceId
                    + " traceSource=" + traceSource
                    + " traceAgeMs=" + ageSince(now, traceAt)
                    + " nativeTrigger=" + nativeTriggerType
                    + " nativeTriggerSource=" + nativeTriggerSource
                    + " nativeTriggerAgeMs=" + ageSince(now, nativeTriggerAt)
                    + " nativeTriggerDetail={" + nativeTriggerDetail + "}"
                    + " triggerBriefActive=" + triggerBriefActive
                    + " triggerBriefType=" + triggerBriefType
                    + " triggerBriefSource=" + triggerBriefSource
                    + " triggerBriefAgeMs=" + ageSince(now, triggerBriefStartedAt)
                    + " triggerBriefLifetime=" + (triggerBriefActive ? "vendor-scene" : "inactive")
                    + " triggerBriefDetail={" + triggerBriefDetail + "}"
                    + " notificationPulseRule=" + notificationPulseRule
                    + " notificationPulseCategory=" + notificationPulseCategory
                    + " notificationPulseSource=" + notificationPulseSource
                    + " notificationPulseTrace=" + notificationPulseTrace
                    + " notificationPulseAgeMs=" + ageSince(now, notificationPulseAt)
                    + " notificationPulseRecent=" + isRecentUptime(now, notificationPulseAt,
                    NOTIFICATION_PULSE_RECENT_MILLIS)
                    + " notificationPulsePolicy=" + notificationPulsePolicy
                    + " notificationPulsePolicyReason=" + notificationPulsePolicyReason
                    + " notificationPulsePolicyAction=" + notificationPulsePolicyAction
                    + " notificationPulsePolicyNativeCompatible="
                    + notificationPulsePolicyNativeCompatible
                    + " notificationPulsePolicyBlocked=" + notificationPulsePolicyBlocked
                    + " notificationPulseRaw=" + notificationPulseRawCount
                    + " notificationPulseUsable=" + notificationPulseUsableCount
                    + " notificationPulseMedia=" + notificationPulseMediaCount
                    + " notificationPulsePackages=" + notificationPulsePackages
                    + " compact=" + compact
                    + " weight=" + weight
                    + " entryDelay=" + entryDelay
                    + " graceWindow=" + graceWindow;
        }
    }

    private static long ageSince(long now, long then) {
        if (then <= 0L) {
            return -1L;
        }
        long age = now - then;
        return age >= 0L ? age : -1L;
    }

    private static long remainingUntil(long now, long then) {
        if (then <= 0L) {
            return -1L;
        }
        long remaining = then - now;
        return remaining >= 0L ? remaining : -1L;
    }

    static void updateRankingMap(NotificationListenerService.RankingMap rankingMap) {
        if (rankingMap == null) {
            return;
        }
        try {
            String[] keys = rankingMap.getOrderedKeys();
            if (keys == null) {
                return;
            }
            HashMap<String, AodNotificationPipeline.RankingSnapshot> snapshot = new HashMap<>();
            NotificationListenerService.Ranking ranking = new NotificationListenerService.Ranking();
            for (String key : keys) {
                if (key != null && rankingMap.getRanking(key, ranking)) {
                    snapshot.put(key, AodNotificationPipeline.RankingSnapshot.from(ranking));
                }
            }
            String signature = AodNotificationPipeline.rankingSignature(snapshot);
            synchronized (PixelAodClockView.class) {
                if (TextUtils.equals(lastRankingSignature, signature)) {
                    return;
                }
                lastRankingSignature = signature;
                notificationRankings.clear();
                notificationRankings.putAll(snapshot);
            }
            PixelAodLog.log("updated AOD notification ranking lockscreen overrides count="
                    + snapshot.size());
            OosAodLifecycleAdapter.recordNotificationPulseObservation(
                    "ranking-map",
                    -1,
                    -1,
                    -1,
                    snapshot.size(),
                    "rankings",
                    currentAodTraceId(),
                    describeAodState(appContext));
            StatusBarNotification[] rawSnapshot;
            synchronized (PixelAodClockView.class) {
                rawSnapshot = rawNotifications;
            }
            setActiveNotifications(rawSnapshot, "ranking-map");
        } catch (Throwable t) {
            PixelAodLog.log("failed to update AOD notification ranking map", t);
        }
    }

    static void resetSelectedUserContentState(String source) {
        Runnable contextualDeadline;
        Runnable alertExpiry;
        synchronized (PixelAodClockView.class) {
            rawNotifications = EMPTY_NOTIFICATIONS;
            activeNotifications = EMPTY_NOTIFICATIONS;
            mediaNotificationCache.clear();
            notificationRankings.clear();
            lockscreenVisibilityDecisions.clear();
            lastNotificationSnapshotSignature = "";
            lastRankingSignature = "";
            lastMediaCandidatesSignature = "";
            lastContextualArbitrationSignature = "";
            atAGlanceExtra = "";
            calendarAtAGlanceExtra = "";
            breezyWeather = WeatherSnapshot.empty();
            breezyWeatherAlert = BreezyWeatherAlert.empty();
            breezyWeatherSnapshot = BreezyWeatherSnapshot.empty();
            contextualStateStore = null;
            contextualSurfaceEntrySequence = 0L;
            lastContextualSelectionEntryId = 0L;
            contextualDeadline = contextualDeadlineRunnable;
            contextualDeadlineRunnable = null;
            contextualDeadlineAtMillis = 0L;
            alertExpiry = weatherAlertExpiryRunnable;
            weatherAlertExpiryRunnable = null;
            weatherAlertExpiryAtMillis = 0L;
        }
        if (contextualDeadline != null) {
            mainHandler().removeCallbacks(contextualDeadline);
        }
        if (alertExpiry != null) {
            mainHandler().removeCallbacks(alertExpiry);
        }
        NativeSmartspaceContextualAdapter.clear(source);
        PixelClockSemanticAdapter.clearSelectedUserState(source);
        PixelLockscreenClockView.setActiveNotifications(EMPTY_NOTIFICATIONS);
        PixelAodLog.i("cleared Pixel AOD selected-user content state source="
                + (source != null ? source : "unknown"));
    }

    static void clearActiveNotifications() {
        NOTIFICATION_ICON_SNAPSHOT_CACHE.clear();
        EXTERNAL_STATUS_BAR_ICON_CACHE.clear();
        setActiveNotifications(null, "clearActiveNotifications");
    }

    static void invalidateNotificationIconSnapshot(String notificationKey) {
        NOTIFICATION_ICON_SNAPSHOT_CACHE.remove(notificationKey);
        EXTERNAL_STATUS_BAR_ICON_CACHE.remove(notificationKey);
    }

    static boolean putExternalStatusBarIcon(String notificationKey, Icon icon) {
        boolean changed = EXTERNAL_STATUS_BAR_ICON_CACHE.put(notificationKey, icon);
        if (changed) {
            NOTIFICATION_ICON_SNAPSHOT_CACHE.remove(notificationKey);
        }
        return changed;
    }

    static Icon getExternalStatusBarIcon(String notificationKey) {
        return EXTERNAL_STATUS_BAR_ICON_CACHE.get(notificationKey);
    }

    static void clearExternalStatusBarIcons() {
        EXTERNAL_STATUS_BAR_ICON_CACHE.clear();
        NOTIFICATION_ICON_SNAPSHOT_CACHE.clear();
    }

    static boolean isTorchActive() {
        return torchActive;
    }

    static void setTorchActive(boolean enabled, String source) {
        if (torchActive == enabled) {
            return;
        }
        torchActive = enabled;
        synchronized (PixelAodClockView.class) {
            lastNotificationSnapshotSignature = "";
        }
        String refreshSource = "torch-" + (enabled ? "on" : "off")
                + "#" + (source != null ? source : "unknown");
        PixelAodLog.log("updated synthetic AOD torch state enabled=" + enabled
                + " source=" + refreshSource
                + " trace=" + currentAodTraceId());
        refreshInstancesFromNotificationSnapshot(refreshSource);
        ActiveClockRendererController.refreshSemanticData(refreshSource + "#Pixel");
    }

    static boolean shouldSynthesizeTorchIcon(List<StatusBarNotification> notifications) {
        if (!torchActive) {
            return false;
        }
        if (notifications != null) {
            for (StatusBarNotification sbn : notifications) {
                if (AodNotificationPipeline.isOosFlashlightLiveAlert(sbn)) {
                    return false;
                }
            }
        }
        return true;
    }

    static void setMediaNotificationCandidates(StatusBarNotification[] notifications, String source) {
        int count;
        boolean changed;
        ArrayList<String> mediaPackages;
        synchronized (PixelAodClockView.class) {
            count = replaceMediaNotificationCandidatesLocked(notifications);
            String signature = mediaCandidatesSignatureLocked();
            changed = !TextUtils.equals(lastMediaCandidatesSignature, signature);
            lastMediaCandidatesSignature = signature;
            mediaPackages = mediaNotificationPackagesLocked();
        }
        if (!changed) {
            return;
        }
        logMediaNotificationCache("replaced", source, count);
        refreshMediaLinesForMediaActivity(mediaPackages, source + "#media-candidates");
    }

    private static int replaceMediaNotificationCandidatesLocked(StatusBarNotification[] notifications) {
        mediaNotificationCache.clear();
        int count = 0;
        if (notifications != null) {
            for (StatusBarNotification sbn : notifications) {
                if (AodNotificationPipeline.isMediaIconCandidate(sbn)) {
                    mediaNotificationCache.put(sbn.getKey(), sbn);
                    count++;
                }
            }
        }
        return count;
    }

    static void cacheMediaNotificationCandidate(StatusBarNotification sbn, String source) {
        if (!AodNotificationPipeline.isMediaIconCandidate(sbn)) {
            return;
        }
        int count;
        boolean contentChanged;
        String oldText;
        String newText = formatMediaNotificationText(sbn);
        synchronized (PixelAodClockView.class) {
            oldText = formatMediaNotificationText(mediaNotificationCache.get(sbn.getKey()));
            contentChanged = !TextUtils.equals(oldText, newText);
            mediaNotificationCache.put(sbn.getKey(), sbn);
            count = mediaNotificationCache.size();
            lastMediaCandidatesSignature = mediaCandidatesSignatureLocked();
        }
        logMediaNotificationCache("cached", source, count, sbn.getPackageName(), contentChanged, newText);
        if (contentChanged) {
            refreshMediaLinesForMediaActivity(Collections.singletonList(sbn.getPackageName()),
                    source + "#media-notification-content");
        } else {
            refreshMediaLines();
        }
    }

    static void removeMediaNotificationCandidate(StatusBarNotification sbn, String source) {
        if (sbn == null) {
            return;
        }
        boolean removed;
        int count;
        synchronized (PixelAodClockView.class) {
            removed = mediaNotificationCache.remove(sbn.getKey()) != null;
            count = mediaNotificationCache.size();
            if (removed) {
                lastMediaCandidatesSignature = mediaCandidatesSignatureLocked();
            }
        }
        if (removed) {
            logMediaNotificationCache("removed", source, count);
            refreshMediaLines();
        }
    }

    private static void handleBreezyWeatherIntent(Intent intent, String source) {
        if (intent == null) {
            return;
        }
        try {
            WeatherSnapshot snapshot = parseBreezyWeatherIntent(intent);
            boolean snapshotAvailable = shouldApplyBreezyContextualSnapshot(
                    intent.hasExtra(BreezyWeatherRelayReceiver.EXTRA_SNAPSHOT_AVAILABLE)
                            && intent.getBooleanExtra(
                            BreezyWeatherRelayReceiver.EXTRA_SNAPSHOT_AVAILABLE, false),
                    intent.getBooleanExtra(BreezyWeatherRelayReceiver.EXTRA_SNAPSHOT_SYNCED,
                            false));
            BreezyWeatherSnapshot contextualSnapshot = snapshotAvailable
                    ? BreezyWeatherSnapshot.fromRelayJson(
                    intent.getStringExtra(BreezyWeatherRelayReceiver.EXTRA_SNAPSHOT_JSON))
                    : null;
            boolean alertsSynced = intent.getBooleanExtra(
                    BreezyWeatherRelayReceiver.EXTRA_ALERTS_SYNCED, false);
            BreezyWeatherAlert alert = alertsSynced
                    ? BreezyWeatherAlert.fromRelayJson(
                    intent.getStringExtra(BreezyWeatherRelayReceiver.EXTRA_ALERT_JSON))
                    : null;
            if (contextualSnapshot == null && alertsSynced) {
                contextualSnapshot = BreezyWeatherSnapshot.queried(
                        alert != null ? alert.locationId : "",
                        alert != null && !alert.isEmpty()
                                ? Collections.singletonList(alert) : Collections.emptyList(),
                        Collections.emptyList(), System.currentTimeMillis());
            }
            if ((snapshot == null || !snapshot.hasDisplayableWeather())
                    && contextualSnapshot == null && !alertsSynced) {
                if (ACTION_BREEZY_UPDATE_NOTIFIER.equals(intent.getAction())) {
                    logBreezyWeather("received Breezy update notifier without weather payload");
                }
                return;
            }
            boolean weatherChanged = false;
            boolean contextualChanged = false;
            long now = System.currentTimeMillis();
            synchronized (PixelAodClockView.class) {
                if (snapshot != null && snapshot.hasDisplayableWeather()) {
                    weatherChanged = !breezyWeather.sameDisplay(snapshot);
                    breezyWeather = snapshot;
                }
                if (contextualSnapshot != null) {
                    contextualChanged = !breezyWeatherSnapshot.sameContextualDisplay(
                            contextualSnapshot)
                            || breezyWeatherSnapshot.sourceQuerySucceeded
                            != contextualSnapshot.sourceQuerySucceeded;
                    breezyWeatherSnapshot = contextualSnapshot;
                    if (!contextualSnapshot.activeAlerts.isEmpty()) {
                        BreezyWeatherAlert selected = BreezyWeatherAlert.empty();
                        for (BreezyWeatherAlert candidate : contextualSnapshot.activeAlerts) {
                            selected = BreezyWeatherAlert.selectActive(now, selected, candidate);
                        }
                        breezyWeatherAlert = selected;
                    } else {
                        breezyWeatherAlert = BreezyWeatherAlert.empty();
                    }
                }
            }
            if (contextualSnapshot != null) {
                ContextualAtAGlanceStateStore store;
                synchronized (PixelAodClockView.class) {
                    if (contextualStateStore == null && appContext != null) {
                        contextualStateStore = new ContextualAtAGlanceStateStore(appContext);
                    }
                    store = contextualStateStore;
                }
                if (store != null) {
                    boolean enabled = PixelAodSettings.getBoolean(appContext,
                            PixelAodSettings.KEY_WEATHER_ALERTS, false);
                    store.reconcile(contextualSnapshot, enabled, now);
                }
                scheduleContextualDeadline(0L, source + "#relay-reconcile");
            }
            if (weatherChanged) {
                logBreezyWeather("updated Breezy weather from " + source
                        + " text=" + snapshot.logText());
            }
            if (contextualChanged) {
                PixelAodLog.log("updated contextual Breezy snapshot from " + source
                        + " alerts=" + (contextualSnapshot != null
                        ? contextualSnapshot.activeAlerts.size() : 0)
                        + " sourceSuccess=" + (contextualSnapshot != null
                        && contextualSnapshot.sourceQuerySucceeded));
            }
            if (!weatherChanged && !contextualChanged) {
                return;
            }
            mainHandler().post(() -> {
                for (PixelAodClockView view : INSTANCES) {
                    if (view != null) {
                        view.updateTime();
                        view.requestAodFrameRefresh("weather-contextual");
                    }
                }
                PixelLockscreenClockView.refreshAll("weather-contextual");
                ActiveClockRendererController.refreshInformationFromExistingAdapters(
                        "weather-contextual");
            });
        } catch (Throwable t) {
            PixelAodLog.log("failed to handle Breezy weather payload", t);
        }
    }

    private static WeatherSnapshot parseBreezyWeatherIntent(Intent intent) {
        String json = intent.getStringExtra("WeatherJson");
        if (TextUtils.isEmpty(json)) {
            json = firstWeatherJsonFromGzip(intent.getByteArrayExtra("WeatherGz"));
        }
        if (!TextUtils.isEmpty(json)) {
            return parseBreezyWeatherJson(json,
                    intent.getLongExtra(BreezyWeatherRelayReceiver.EXTRA_RECEIVED_AT,
                            System.currentTimeMillis()));
        }

        String condition = firstNonEmptyString(
                intent.getStringExtra("currentCondition"),
                intent.getStringExtra("condition"),
                intent.getStringExtra("weatherText"));
        double temperature = firstNonNaN(
                numericExtra(intent, "currentTemp"),
                numericExtra(intent, "temperature"),
                numericExtra(intent, "temp"));
        int code = firstWeatherCode(
                intent.getIntExtra("currentConditionCode", Integer.MIN_VALUE),
                intent.getIntExtra("weatherCode", Integer.MIN_VALUE),
                intent.getIntExtra("conditionCode", Integer.MIN_VALUE));
        long[] sunTimes = readSunTimesFromIntent(intent);
        WeatherSnapshot direct = WeatherSnapshot.from(
                formatTemperature(temperature),
                code,
                condition,
                System.currentTimeMillis(),
                sunTimes[0],
                sunTimes[1]);
        if (!direct.hasDisplayableWeather()) {
            return null;
        }
        return direct;
    }

    private static String firstWeatherJsonFromGzip(byte[] compressed) {
        String decompressed = BreezyWeatherRelayReceiver.decompressBoundedGzip(compressed);
        if (TextUtils.isEmpty(decompressed)) {
            return null;
        }
        try {
            JSONArray array = new JSONArray(decompressed);
            if (array.length() == 0) {
                return null;
            }
            JSONObject first = array.optJSONObject(0);
            return first != null ? first.toString() : null;
        } catch (Throwable t) {
            PixelAodLog.log("failed to parse Breezy WeatherGz payload", t);
            return null;
        }
    }

    private static WeatherSnapshot parseBreezyWeatherJson(String json, long receivedAtMillis) {
        try {
            JSONObject object = new JSONObject(json);
            String condition = firstNonEmptyString(
                    object.optString("currentCondition", null),
                    object.optString("weatherText", null),
                    object.optString("condition", null));
            double temperature = Double.NaN;
            if (object.has("currentTemp")) {
                temperature = object.optDouble("currentTemp", Double.NaN);
            } else if (object.has("temperature")) {
                temperature = object.optDouble("temperature", Double.NaN);
            }
            int code = firstWeatherCode(
                    object.has("currentConditionCode")
                            ? object.optInt("currentConditionCode", Integer.MIN_VALUE)
                            : Integer.MIN_VALUE,
                    object.has("weatherCode")
                            ? object.optInt("weatherCode", Integer.MIN_VALUE)
                            : Integer.MIN_VALUE,
                    object.has("conditionCode")
                            ? object.optInt("conditionCode", Integer.MIN_VALUE)
                            : Integer.MIN_VALUE);
            long timestampSeconds = object.optLong("timestamp", 0L);
            long timestampMillis = timestampSeconds > 0L
                    ? timestampSeconds * 1000L
                    : Math.max(receivedAtMillis, System.currentTimeMillis());
            long[] sunTimes = readSunTimesFromJson(object);
            WeatherSnapshot snapshot = WeatherSnapshot.from(
                    formatTemperature(temperature), code, condition, timestampMillis,
                    sunTimes[0], sunTimes[1]);
            return snapshot.hasDisplayableWeather() ? snapshot : null;
        } catch (Throwable t) {
            PixelAodLog.log("failed to parse Breezy WeatherJson", t);
            return null;
        }
    }

    private static long[] readSunTimesFromJson(JSONObject object) {
        long[] result = new long[]{0L, 0L};
        if (object == null) {
            return result;
        }
        long sunriseSec = optLongSeconds(object, "sunRise", "sunrise");
        long sunsetSec = optLongSeconds(object, "sunSet", "sunset");
        if ((sunriseSec > 0L || sunsetSec > 0L)) {
            result[0] = sunriseSec * 1000L;
            result[1] = sunsetSec * 1000L;
            return result;
        }
        JSONObject[] candidates = collectSunTimeCandidates(object);
        for (JSONObject candidate : candidates) {
            if (candidate == null) continue;
            long s = optLongSeconds(candidate, "sunRise", "sunrise");
            long e = optLongSeconds(candidate, "sunSet", "sunset");
            if (s > 0L) result[0] = s * 1000L;
            if (e > 0L) result[1] = e * 1000L;
            if (result[0] > 0L && result[1] > 0L) return result;
        }
        return result;
    }

    private static JSONObject[] collectSunTimeCandidates(JSONObject object) {
        java.util.ArrayList<JSONObject> list = new java.util.ArrayList<>();
        JSONArray daily = object.optJSONArray("dailyForecast");
        if (daily != null) {
            for (int i = 0; i < daily.length(); i++) {
                JSONObject day = daily.optJSONObject(i);
                if (day != null) list.add(day);
            }
        }
        JSONArray hourly = object.optJSONArray("hourlyForecast");
        if (hourly != null && hourly.length() > 0) {
            list.add(hourly.optJSONObject(0));
        }
        JSONObject hourlyObj = object.optJSONObject("hourlyForecast");
        if (hourlyObj != null) {
            list.add(hourlyObj);
        }
        return list.toArray(new JSONObject[0]);
    }

    private static long optLongSeconds(JSONObject object, String camelKey, String lowerKey) {
        if (object == null) {
            return 0L;
        }
        if (object.has(camelKey)) {
            return object.optLong(camelKey, 0L);
        }
        if (object.has(lowerKey)) {
            return object.optLong(lowerKey, 0L);
        }
        return 0L;
    }

    private static long[] readSunTimesFromIntent(Intent intent) {
        long[] result = new long[]{0L, 0L};
        if (intent == null) {
            return result;
        }
        long s = firstLongExtra(intent,
                BreezyWeatherRelayReceiver.EXTRA_SUNRISE, "sunrise", "sunRise");
        long e = firstLongExtra(intent,
                BreezyWeatherRelayReceiver.EXTRA_SUNSET, "sunset", "sunSet");
        if (s > 0L) result[0] = s;
        if (e > 0L) result[1] = e;
        return result;
    }

    private static long firstLongExtra(Intent intent, String... keys) {
        for (String key : keys) {
            if (intent.hasExtra(key)) {
                long value = intent.getLongExtra(key, 0L);
                if (value > 0L) {
                    return value;
                }
            }
        }
        return 0L;
    }

    private static String formatTemperature(double rawTemperature) {
        if (Double.isNaN(rawTemperature) || Double.isInfinite(rawTemperature)) {
            return "";
        }
        double celsius = rawTemperature > 170d ? rawTemperature - 273.15d : rawTemperature;
        if (celsius < -80d || celsius > 80d) {
            return "";
        }
        return Math.round(celsius) + "\u00b0";
    }

    private static String normalizeWeatherCondition(String condition) {
        if (condition == null) {
            return "";
        }
        String normalized = condition.replace('\n', ' ').replace('\r', ' ').trim();
        normalized = normalized.replaceAll("\\s+", " ");
        if (normalized.length() > 18) {
            normalized = normalized.substring(0, 18).trim();
        }
        return normalized;
    }

    private static int firstWeatherCode(int first, int second, int third) {
        if (first != Integer.MIN_VALUE) {
            return first;
        }
        return second != Integer.MIN_VALUE ? second : third;
    }

    private static String firstNonEmptyString(String first, String second, String third) {
        if (!TextUtils.isEmpty(first)) {
            return first;
        }
        if (!TextUtils.isEmpty(second)) {
            return second;
        }
        return TextUtils.isEmpty(third) ? "" : third;
    }

    private static double firstNonNaN(double first, double second, double third) {
        if (!Double.isNaN(first)) {
            return first;
        }
        return !Double.isNaN(second) ? second : third;
    }

    private static double numericExtra(Intent intent, String key) {
        try {
            Bundle extras = intent.getExtras();
            if (extras == null || !extras.containsKey(key)) {
                return Double.NaN;
            }
            Object value = extras.get(key);
            if (value instanceof Number) {
                return ((Number) value).doubleValue();
            }
            if (value instanceof CharSequence) {
                return Double.parseDouble(value.toString().trim());
            }
        } catch (Throwable ignored) {
            // Ignore malformed weather extras.
        }
        return Double.NaN;
    }

    private static void logBreezyWeather(String message) {
        PixelAodLog.log(message + " trace=" + currentAodTraceId()
                + " state={" + describeAodState(appContext) + "}");
    }

    static void setAtAGlanceExtra(String extra) {
        if (!AT_A_GLANCE_EXTRA_ENABLED) {
            synchronized (PixelAodClockView.class) {
                atAGlanceExtra = "";
            }
            return;
        }
        String normalized = PixelAodRenderModel.normalizeAtAGlanceExtra(extra);
        boolean changed;
        synchronized (PixelAodClockView.class) {
            changed = !TextUtils.equals(atAGlanceExtra, normalized);
            atAGlanceExtra = normalized;
        }
        if (!changed) {
            return;
        }
        PixelAodLog.log("updated Pixel AOD At a Glance extra=" + normalized
                + " trace=" + currentAodTraceId()
                + " state={" + describeAodState(appContext) + "}");
        mainHandler().post(() -> {
            for (PixelAodClockView view : INSTANCES) {
                if (view != null) {
                    view.updateTime();
                    view.requestAodFrameRefresh("at-a-glance");
                }
            }
        });
    }

    static void setCalendarAtAGlanceExtra(String extra, String source) {
        String normalized = PixelAodRenderModel.normalizeAtAGlanceExtra(extra);
        boolean changed;
        synchronized (PixelAodClockView.class) {
            changed = !TextUtils.equals(calendarAtAGlanceExtra, normalized);
            calendarAtAGlanceExtra = normalized;
        }
        if (!changed) {
            return;
        }
        PixelAodLog.log("updated Pixel AOD calendar At a Glance extra=" + normalized
                + " source=" + source
                + " trace=" + currentAodTraceId()
                + " state={" + describeAodState(appContext) + "}");
        for (PixelAodClockView view : INSTANCES) {
            if (view != null) {
                view.updateTime();
                view.requestAodFrameRefresh("calendar-at-a-glance");
            }
        }
        ActiveClockRendererController.refreshInformationFromExistingAdapters(
                "calendar-at-a-glance");
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        INSTANCES.add(this);
        registerNotificationSettingsObserver();
        if (!clockPluginManaged) {
            registerScreenStateReceiver();
            updateAodVisibility("attach");
        }
        start();
        startMediaListening();
        if (clockPluginManaged) {
            refreshClockPluginAodContent("attach");
        } else {
            refreshPresentation();
        }
    }

    private static long nonLockscreenRevealDelayMillis() {
        return OosAodHandoffProfile.nonLockscreenRevealDelayMillis(android.os.Build.DISPLAY);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        updateInfoStackLayout();
    }

    @Override
    protected void onDetachedFromWindow() {
        unregisterNotificationSettingsObserver();
        unregisterScreenStateReceiver();
        stopMediaListening();
        if (clockPluginManaged) {
            running = false;
            unregisterTimeReceiver();
            resetBurnInTranslation();
        } else {
            stop();
        }
        INSTANCES.remove(this);
        super.onDetachedFromWindow();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (getVisibility() != View.VISIBLE) {
            resetBurnInTranslation();
            return;
        }
        super.dispatchDraw(canvas);
    }

    public void start() {
        if (running) {
            if (clockPluginManaged) {
                refreshClockPluginAodContent("start-existing");
            } else {
                updateAodVisibility("start-existing");
                refreshPresentation();
            }
            return;
        }
        running = true;
        registerTimeReceiver();
        if (clockPluginManaged) {
            refreshClockPluginAodContent("start");
        } else {
            updateAodVisibility("start");
            refreshPresentation();
            scheduleEntrySecondRefresh();
        }
    }

    public void stop() {
        if (clockPluginManaged) {
            return;
        }
        running = false;
        unregisterTimeReceiver();
        resetBurnInTranslation();
    }

    void setClockPluginManaged(boolean managed, String source) {
        if (clockPluginManaged == managed) {
            return;
        }
        clockPluginManaged = managed;
        if (managed) {
            unregisterScreenStateReceiver();
            if (clockWeightAnimator != null) {
                clockWeightAnimator.cancel();
                clockWeightAnimator = null;
            }
            setVisibility(View.INVISIBLE);
            resetBurnInTranslation();
            if (isAttachedToWindow()) {
                start();
                refreshClockPluginAodContent(source + "#managed");
            }
        } else if (isAttachedToWindow()) {
            registerScreenStateReceiver();
            updateAodVisibility(source + "#legacy");
        }
        PixelAodLog.log("configured ClockPlugin AOD layer managed=" + managed
                + " source=" + source + " trace=" + currentAodTraceId());
    }

    boolean isClockPluginManaged() {
        return clockPluginManaged;
    }

    void presentClockPluginAod(boolean compact, boolean deferLockscreenWeightTransition,
            int handoffStartWeight, String source) {
        presentClockPluginAod(compact, deferLockscreenWeightTransition, handoffStartWeight,
                source, false);
    }

    /**
     * @param morphFromCompact when true and {@code compact} is false, layout is committed
     *                         as large immediately but the view starts scaled like compact
     *                         so {@link #startCompactToLargeEntryMorph} can expand it.
     */
    void presentClockPluginAod(boolean compact, boolean deferLockscreenWeightTransition,
            int handoffStartWeight, String source, boolean morphFromCompact) {
        if (!clockPluginManaged) {
            return;
        }
        final long presentationGeneration = ++clockPluginPresentationGeneration;
        if (!running) {
            start();
        }
        // Re-query media sessions before the first AOD paint so a lockscreen→AOD handoff
        // does not draw large/compact clock without the media row for a frame.
        refreshActiveMediaControllers();
        applyMaterialColors();
        boolean wasVisible = getVisibility() == View.VISIBLE && getAlpha() > 0.01f;
        boolean sizeChanged = compact != compactClock;
        // Glyph content + textSize before mode switch (MATCH_PARENT box is wrong for morph).
        final float[] fromClock = sizeChanged && wasVisible && !clockPluginGlyphTransitionActive
                ? snapshotTextContentMorph(clockView)
                : null;
        final float[] fromDate = sizeChanged && wasVisible && !clockPluginGlyphTransitionActive
                ? snapshotTextContentMorph(dateView)
                : null;
        final float[] fromWeather = sizeChanged && wasVisible && !clockPluginGlyphTransitionActive
                ? snapshotTextContentMorph(weatherView)
                : null;
        resetClockPluginTextMorphState();
        setScaleX(1f);
        setScaleY(1f);

        // Park weight BEFORE applyClockMode / icon rebuild so the first painted frame uses
        // LS weight (340), not residual AOD weight (160) from the previous session.
        boolean weightRunning = clockWeightAnimator != null && clockWeightAnimator.isRunning();
        int aodTargetWeight = aodClockWeight(getContext());
        int startWeight = normalizeClockWeight(handoffStartWeight);
        if (weightRunning) {
            PixelAodLog.log("kept running AOD weight transition on re-present source=" + source
                    + " currentWeight=" + currentClockWeight
                    + " settled=" + aodWeightHandoffSettled
                    + " trace=" + currentAodTraceId());
        } else if (aodWeightHandoffSettled) {
            if (Math.abs(currentClockWeight - aodTargetWeight) > 12) {
                applyStableAodClockWeight(source + "#ClockPlugin-reassert-settled");
            }
            PixelAodLog.log("kept settled AOD weight on re-present source=" + source
                    + " weight=" + currentClockWeight
                    + " aodTarget=" + aodTargetWeight
                    + " settled=true"
                    + " trace=" + currentAodTraceId());
        } else if (deferLockscreenWeightTransition
                && Math.abs(startWeight - aodTargetWeight) > 8) {
            aodWeightHandoffSettled = false;
            prepareClockPluginAodWeightForHandoff(startWeight, source + "#ClockPlugin");
        } else if (deferLockscreenWeightTransition) {
            applyStableAodClockWeight(source + "#ClockPlugin-already-aod");
        } else {
            applyStableAodClockWeight(source + "#ClockPlugin");
        }

        applyClockMode(compact);
        rebuildNotificationIcons(source + "#ClockPlugin");
        updateMediaLine(source + "#ClockPlugin");
        // Avoid exposing the TextView before its weighted Google Sans Typeface is ready.
        setVisibility(View.VISIBLE);
        applyBurnInTranslation();
        if (morphFromCompact && !compact) {
            // Entry morph is driven by startCompactToLargeEntryMorph on the host after present.
            if (mediaRow != null) {
                mediaRow.setAlpha(0f);
            }
        } else if (sizeChanged && wasVisible && !weightRunning
                && !deferLockscreenWeightTransition
                && fromClock != null && fromClock[4] > 1f) {
            // Size content morph only when not doing LS→AOD weight handoff (that path uses
            // startCompactToLargeEntryMorph after weight morph is visible).
            startAodTextContentMorph(fromClock, source + "#aod-size-morph",
                    presentationGeneration);
            startAodTextContentMorph(dateView, fromDate, source + "#aod-info-date-morph",
                    presentationGeneration);
            startAodTextContentMorph(weatherView, fromWeather,
                    source + "#aod-info-weather-morph", presentationGeneration);
            if (mediaRow != null) {
                mediaRow.setAlpha(1f);
            }
        } else if (mediaRow != null && !(morphFromCompact && !compact)) {
            mediaRow.setAlpha(1f);
        }
        requestAodFrameRefresh(source + "#ClockPlugin");
    }

    /**
     * @return float[]{centerX, centerY, contentW, contentH, textSize, pivotX, pivotY}
     *         zeros if unmeasured. Content box only — not MATCH_PARENT width.
     */
    private float[] snapshotTextContentMorph(TextView tv) {
        float[] out = new float[7];
        if (tv == null) {
            return out;
        }
        float localLeft;
        float localTop;
        float contentW;
        float contentH;
        android.text.Layout layout = tv.getLayout();
        if (layout != null && layout.getLineCount() > 0) {
            float left = Float.MAX_VALUE;
            float right = Float.MIN_VALUE;
            for (int i = 0; i < layout.getLineCount(); i++) {
                left = Math.min(left, layout.getLineLeft(i));
                right = Math.max(right, layout.getLineRight(i));
            }
            contentW = Math.max(1f, right - left);
            contentH = Math.max(1f, (float) layout.getHeight());
            localLeft = tv.getTotalPaddingLeft() + left;
            localTop = tv.getTotalPaddingTop();
        } else if (tv.getWidth() > 0 && tv.getHeight() > 0) {
            CharSequence cs = tv.getText();
            String text = cs != null ? cs.toString() : "";
            boolean multi = text.indexOf('\n') >= 0;
            float maxLineW = 1f;
            if (multi) {
                for (String line : text.split("\n")) {
                    maxLineW = Math.max(maxLineW, tv.getPaint().measureText(line));
                }
            } else {
                maxLineW = Math.max(1f, tv.getPaint().measureText(text));
            }
            contentW = maxLineW;
            contentH = Math.max(1f, tv.getTextSize() * (multi ? 2.15f : 1.2f));
            localLeft = tv.getWidth() > contentW * 1.4f
                    ? (tv.getWidth() - contentW) / 2f
                    : tv.getTotalPaddingLeft();
            localTop = tv.getTotalPaddingTop();
        } else {
            return out;
        }
        out[5] = localLeft + contentW / 2f;
        out[6] = localTop + contentH / 2f;
        out[0] = tv.getLeft() + out[5] + tv.getTranslationX();
        out[1] = tv.getTop() + out[6] + tv.getTranslationY();
        out[2] = contentW;
        out[3] = contentH;
        out[4] = tv.getTextSize();
        return out;
    }

    private void startAodTextContentMorph(float[] from, String source,
            long presentationGeneration) {
        startAodTextContentMorph(clockView, from, source, presentationGeneration);
    }

    private void startAodTextContentMorph(TextView target, float[] from, String source,
            long presentationGeneration) {
        if (target == null || from == null || from[4] <= 1f) {
            return;
        }
        final TextView morphTarget = target;
        final float[] fromSnapshot = from.clone();
        android.view.ViewTreeObserver observer = morphTarget.getViewTreeObserver();
        if (!observer.isAlive()) {
            morphTarget.post(() -> runAodTextContentMorph(morphTarget, fromSnapshot, source,
                    presentationGeneration));
            return;
        }
        observer.addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                android.view.ViewTreeObserver obs = morphTarget.getViewTreeObserver();
                if (obs.isAlive()) {
                    obs.removeOnPreDrawListener(this);
                }
                if (PixelClockSizeTransitionMath.isPresentationMorphCurrent(presentationGeneration,
                        clockPluginPresentationGeneration)) {
                    runAodTextContentMorph(morphTarget, fromSnapshot, source,
                            presentationGeneration);
                }
                return true;
            }
        });
        morphTarget.invalidate();
    }

    private void runAodTextContentMorph(TextView target, float[] from, String source,
            long presentationGeneration) {
        if (!PixelClockSizeTransitionMath.isPresentationMorphCurrent(presentationGeneration,
                clockPluginPresentationGeneration)) {
            return;
        }
        float[] to = snapshotTextContentMorph(target);
        if (to[4] <= 1f || !SystemAnimationScalePolicy.animationsEnabled()) {
            clearTextMorphTransform(target);
            return;
        }
        float scale = from[4] / to[4];
        if (scale < 0.25f) {
            scale = 0.25f;
        } else if (scale > 4.5f) {
            scale = 4.5f;
        }
        float startTx = from[0] - to[0];
        float startTy = from[1] - to[1];
        target.animate().cancel();
        target.setPivotX(to[5]);
        target.setPivotY(to[6]);
        target.setScaleX(scale);
        target.setScaleY(scale);
        target.setTranslationX(startTx);
        target.setTranslationY(startTy);
        target.animate()
                .scaleX(1f)
                .scaleY(1f)
                .translationX(0f)
                .translationY(0f)
                .setDuration(550L)
                .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f))
                .withEndAction(() -> {
                    if (PixelClockSizeTransitionMath.isPresentationMorphCurrent(
                            presentationGeneration, clockPluginPresentationGeneration)) {
                        clearTextMorphTransform(target);
                        PixelAodLog.log("finished AOD size morph source=" + source
                                + " toCx=" + to[0] + " toCy=" + to[1]
                                + " toW=" + to[2] + " toH=" + to[3]
                                + " toTextSize=" + to[4]
                                + " trace=" + currentAodTraceId());
                    }
                })
                .start();
        PixelAodLog.log("started AOD size morph source=" + source
                + " target=" + target.getClass().getSimpleName()
                + " fromCx=" + from[0] + " fromCy=" + from[1]
                + " fromW=" + from[2] + " fromH=" + from[3]
                + " fromTextSize=" + from[4]
                + " toCx=" + to[0] + " toCy=" + to[1]
                + " toW=" + to[2] + " toH=" + to[3]
                + " toTextSize=" + to[4]
                + " startScale=" + scale
                + " startTx=" + startTx + " startTy=" + startTy
                + " durationMs=550"
                + " trace=" + currentAodTraceId());
    }

    /**
     * Pixel-style compact→large transaction. The target layout is committed first, then the
     * clock, date, weather, and media begin on the first AOD pre-draw from the actual visible
     * lockscreen coordinates. This prevents a second layout pass from making information rows
     * jump after the clock has already begun to move.
     */
    void startCompactToLargeEntryMorph(AodGeometryHandoff.Snapshot lockscreenSnapshot,
            long durationMs, android.view.animation.Interpolator interpolator, String source) {
        if (!clockPluginManaged) {
            return;
        }
        if (!SystemAnimationScalePolicy.animationsEnabled()) {
            clearTextMorphTransform(clockView);
            clearTextMorphTransform(dateView);
            clearTextMorphTransform(weatherView);
            if (mediaRow != null) {
                mediaRow.animate().cancel();
                mediaRow.setAlpha(1f);
            }
            PixelAodLog.log("skipped compact→large AOD target transaction source=" + source
                    + " reason=system-animation-scale");
            return;
        }
        final AodGeometryHandoff.Snapshot sourceSnapshot = lockscreenSnapshot != null
                ? lockscreenSnapshot : AodGeometryHandoff.Snapshot.EMPTY;
        final long morphMs = durationMs > 0L
                ? durationMs : PixelAodVisualStyle.PIXEL_WEIGHT_MORPH_MILLIS;
        final android.view.animation.Interpolator morphInterpolator = interpolator != null
                ? interpolator : CLOCK_PLUGIN_GEOMETRY_HANDOFF_INTERPOLATOR;
        final long presentationGeneration = clockPluginPresentationGeneration;
        animate().cancel();
        setScaleX(1f);
        setScaleY(1f);
        if (mediaRow != null && mediaRow.getVisibility() == View.VISIBLE) {
            mediaRow.animate().cancel();
            mediaRow.setAlpha(0f);
        }
        ViewTreeObserver observer = getViewTreeObserver();
        if (!observer.isAlive()) {
            post(() -> runCompactToLargeEntryMorph(sourceSnapshot, morphMs,
                    morphInterpolator, source, presentationGeneration));
            return;
        }
        observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver current = getViewTreeObserver();
                if (current.isAlive()) {
                    current.removeOnPreDrawListener(this);
                }
                if (PixelClockSizeTransitionMath.isPresentationMorphCurrent(presentationGeneration,
                        clockPluginPresentationGeneration)) {
                    runCompactToLargeEntryMorph(sourceSnapshot, morphMs, morphInterpolator,
                            source, presentationGeneration);
                }
                return true;
            }
        });
        requestLayout();
        invalidate();
    }

    private void runCompactToLargeEntryMorph(AodGeometryHandoff.Snapshot sourceSnapshot,
            long durationMs, android.view.animation.Interpolator interpolator, String source,
            long presentationGeneration) {
        if (!PixelClockSizeTransitionMath.isPresentationMorphCurrent(presentationGeneration,
                clockPluginPresentationGeneration)) {
            return;
        }
        float compactClockTextPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                scaledClockTextDp(getContext(), SMALL_CLOCK_TEXT_DP),
                getResources().getDisplayMetrics());
        float compactInfoTextPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                COMPACT_INFO_TEXT_DP, getResources().getDisplayMetrics());
        boolean clock = animateTextFromScreenPoint(clockView, sourceSnapshot.clock,
                compactClockTextPx, durationMs, interpolator, source + "#clock",
                presentationGeneration);
        boolean date = animateTextFromScreenPoint(dateView, sourceSnapshot.date,
                compactInfoTextPx, durationMs, interpolator, source + "#date",
                presentationGeneration);
        boolean weather = animateTextFromScreenPoint(weatherView, sourceSnapshot.weather,
                compactInfoTextPx, durationMs, interpolator, source + "#weather",
                presentationGeneration);
        boolean media = mediaRow != null && mediaRow.getVisibility() == View.VISIBLE;
        if (media) {
            mediaRow.animate().cancel();
            mediaRow.animate()
                    .alpha(1f)
                    .setDuration(durationMs)
                    .setInterpolator(interpolator)
                    .start();
        }
        PixelAodLog.log("started compact→large AOD target transaction source=" + source
                + " clock=" + clock
                + " date=" + date
                + " weather=" + weather
                + " media=" + media
                + " durationMs=" + durationMs
                + " trace=" + currentAodTraceId());
    }

    private boolean animateTextFromScreenPoint(TextView target,
            AodGeometryHandoff.Point sourceCenter, float sourceTextPx, long durationMs,
            android.view.animation.Interpolator interpolator, String source,
            long presentationGeneration) {
        if (target == null || target.getVisibility() != View.VISIBLE
                || target.getWidth() <= 0 || target.getHeight() <= 0
                || sourceCenter == null || !sourceCenter.valid) {
            return false;
        }
        if (!SystemAnimationScalePolicy.animationsEnabled()) {
            clearTextMorphTransform(target);
            return false;
        }
        AodGeometryHandoff.Point targetCenter = textCenterOnScreen(target);
        if (!targetCenter.valid) {
            return false;
        }
        AodGeometryHandoff.Offset offset = AodGeometryHandoff.offsetToPreserveScreenPosition(
                sourceCenter.x, sourceCenter.y, targetCenter.x, targetCenter.y);
        float targetTextPx = target.getTextSize();
        float scale = targetTextPx > 1f ? sourceTextPx / targetTextPx : 1f;
        scale = Math.max(0.2f, Math.min(5f, scale));
        if (!offset.shouldAnimate() && Math.abs(scale - 1f) < 0.01f) {
            return false;
        }
        target.animate().cancel();
        target.setPivotX(target.getWidth() / 2f);
        target.setPivotY(target.getHeight() / 2f);
        target.setScaleX(scale);
        target.setScaleY(scale);
        target.setTranslationX(offset.x);
        target.setTranslationY(offset.y);
        target.animate()
                .scaleX(1f)
                .scaleY(1f)
                .translationX(0f)
                .translationY(0f)
                .setDuration(durationMs)
                .setInterpolator(interpolator)
                .withEndAction(() -> {
                    if (PixelClockSizeTransitionMath.isPresentationMorphCurrent(
                            presentationGeneration, clockPluginPresentationGeneration)) {
                        clearTextMorphTransform(target);
                    }
                })
                .start();
        PixelAodLog.log("started compact→large AOD text morph source=" + source
                + " startScale=" + scale
                + " startTx=" + offset.x
                + " startTy=" + offset.y
                + " trace=" + currentAodTraceId());
        return true;
    }

    private static void clearTextMorphTransform(View view) {
        if (view == null) {
            return;
        }
        view.animate().cancel();
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.setTranslationX(0f);
        view.setTranslationY(0f);
    }

    private void resetClockPluginTextMorphState() {
        clearTextMorphTransform(clockView);
        clearTextMorphTransform(dateView);
        clearTextMorphTransform(weatherView);
    }

    void startClockPluginAodWeightTransition(String source) {
        startClockPluginAodWeightTransition(source, null);
    }

    void startClockPluginAodWeightTransition(String source, Runnable onFinished) {
        if (!clockPluginManaged) {
            return;
        }
        if (clockWeightAnimator != null && clockWeightAnimator.isRunning()) {
            PixelAodLog.log("kept AOD weight transition already running source=" + source
                    + " currentWeight=" + currentClockWeight
                    + " trace=" + currentAodTraceId());
            return;
        }
        int aodTarget = aodClockWeight(getContext());
        if (aodWeightHandoffSettled && Math.abs(currentClockWeight - aodTarget) <= 12) {
            PixelAodLog.log("skipped AOD weight transition source=" + source
                    + " reason=already-settled weight=" + currentClockWeight
                    + " trace=" + currentAodTraceId());
            if (onFinished != null) {
                postOnAnimation(onFinished);
            }
            return;
        }
        aodWeightHandoffSettled = false;
        // Prefer current layer weight (just parked at lockscreen handoff start).
        int from = currentClockWeight > 0
                ? currentClockWeight
                : lockscreenClockWeight(getContext());
        beginLockscreenToAodWeightTransition(source + "#ClockPlugin", onFinished, from);
    }

    boolean isClockPluginWeightTransitionRunning() {
        return clockWeightAnimator != null && clockWeightAnimator.isRunning();
    }

    boolean isAodWeightHandoffSettled() {
        return aodWeightHandoffSettled
                && Math.abs(currentClockWeight - aodClockWeight(getContext())) <= 12;
    }

    /** Call when starting a fresh lockscreen→AOD entry so stale AOD weight is not kept. */
    void clearAodWeightHandoffSettled(String source) {
        if (aodWeightHandoffSettled) {
            PixelAodLog.log("cleared AOD weight handoff settled source=" + source
                    + " previousWeight=" + currentClockWeight
                    + " trace=" + currentAodTraceId());
        }
        aodWeightHandoffSettled = false;
    }

    void applyClockPluginStableAodWeight(String source) {
        if (!clockPluginManaged) {
            return;
        }
        applyStableAodClockWeight(source + "#ClockPlugin");
        aodWeightHandoffSettled = true;
    }

    private void prepareClockPluginAodWeightForHandoff(int handoffStartWeight, String source) {
        int aodTarget = aodClockWeight(getContext());
        int fromWeight = normalizeClockWeight(handoffStartWeight);
        int previousWeight = currentClockWeight;
        // Never cancel a running LS→AOD morph just to re-park at lockscreen weight.
        if (clockWeightAnimator != null && clockWeightAnimator.isRunning()) {
            PixelAodLog.log("skipped prepare AOD weight handoff source=" + source
                    + " reason=weight-anim-running currentWeight=" + previousWeight
                    + " requestedFrom=" + fromWeight
                    + " trace=" + currentAodTraceId());
            return;
        }
        // Settle latch is authoritative. After finished→160, re-present must not park 340.
        // When latch is clear (fresh LS→AOD after presentLockscreen), parking is required
        // even if the AOD layer still holds residual 160 from the previous session.
        if (aodWeightHandoffSettled) {
            PixelAodLog.log("skipped prepare AOD weight handoff source=" + source
                    + " reason=settled weight=" + previousWeight
                    + " requestedFrom=" + fromWeight
                    + " aodTarget=" + aodTarget
                    + " trace=" + currentAodTraceId());
            return;
        }
        if (clockWeightAnimator != null) {
            clockWeightAnimator.cancel();
            clockWeightAnimator = null;
        }
        aodWeightHandoffSettled = false;
        setClockWeight(fromWeight, true);
        PixelAodLog.log("prepared ClockPlugin AOD weight handoff source=" + source
                + " fromWeight=" + fromWeight
                + " toWeight=" + aodTarget
                + " previousWeight=" + previousWeight
                + " alpha=" + getAlpha()
                + " visibility=" + getVisibility()
                + " trace=" + currentAodTraceId());
    }

    void refreshClockPluginAodContent(String source) {
        if (!clockPluginManaged) {
            return;
        }
        applyMaterialColors();
        updateTime();
        // Icon rebuild calls applyClockMode; safe during weight morph (uses currentClockWeight).
        // Never call applyStable / prepare weight here.
        rebuildNotificationIcons(source + "#ClockPlugin");
        updateMediaLine(source + "#ClockPlugin");
        requestAodFrameRefresh(source + "#ClockPlugin");
    }

    /**
     * Late media discovery must not restyle the whole clock surface.  OOS can publish an active
     * MediaSession shortly after Doze starts, but refreshing date, weather, notification icons,
     * and layout for every retry blocks the same SystemUI frame that is turning the display off.
     */
    void refreshClockPluginAodMedia(String source) {
        if (!clockPluginManaged) {
            return;
        }
        refreshActiveMediaControllers();
    }

    void setClockPluginLayerVisible(boolean visible) {
        if (!clockPluginManaged) {
            return;
        }
        if (!visible) {
            ++clockPluginPresentationGeneration;
            // Leaving AOD surface (unlock / hide). Cancel morph; settle cleared so the next
            // LS→AOD entry always re-parks and animates.
            if (clockWeightAnimator != null) {
                clockWeightAnimator.cancel();
                clockWeightAnimator = null;
            }
            aodWeightHandoffSettled = false;
            resetClockPluginTextMorphState();
        }
        setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        if (!visible) {
            resetBurnInTranslation();
        }
    }

    static void tickAllInstances() {
        ActiveClockRendererController.onTimeTick("lifecycle-tick");
        for (PixelAodClockView view : INSTANCES) {
            if (view != null) {
                view.start();
            }
        }
    }

    static void stopAllInstances() {
        for (PixelAodClockView view : INSTANCES) {
            if (view != null) {
                view.stop();
            }
        }
    }

    static void refreshAllForNativeAodTick(String source) {
        // Pixel is the only primary renderer. INSTANCES can legitimately be empty after M8.
        ActiveClockRendererController.onTimeTick(source);
        for (PixelAodClockView view : INSTANCES) {
            if (view != null) {
                view.refreshForNativeAodTick(source);
            }
        }
    }

    private void refreshPresentation() {
        applyMaterialColors();
        updateTime();
        rebuildNotificationIcons("refreshPresentation");
        updateMediaLine("refreshPresentation");
        requestAodFrameRefresh("refreshPresentation");
    }

    private void registerTimeReceiver() {
        if (timeReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_LOCALE_CHANGED);
        try {
            getContext().registerReceiver(timeChangedReceiver, filter);
            timeReceiverRegistered = true;
            PixelAodLog.log("registered Pixel AOD time-change receiver trace=" + currentAodTraceId()
                    + " state={" + describeAodState(getContext()) + "}");
        } catch (Throwable t) {
            PixelAodLog.log("failed to register Pixel AOD time receiver", t);
        }
    }

    private void unregisterTimeReceiver() {
        if (!timeReceiverRegistered) {
            return;
        }
        try {
            getContext().unregisterReceiver(timeChangedReceiver);
        } catch (Throwable t) {
            PixelAodLog.log("failed to unregister Pixel AOD time receiver", t);
        }
        timeReceiverRegistered = false;
    }

    private void scheduleEntrySecondRefresh() {
        mainHandler().postDelayed(() -> {
            if (!running) {
                return;
            }
            refreshForNativeAodTick("aod-entry-delayed");
        }, AOD_ENTRY_SECOND_REFRESH_DELAY_MS);
    }

    private void refreshForNativeAodTick(String source) {
        logAodPhaseIfChanged(getContext(), source + "#nativeTick");
        if (!running) {
            PixelAodLog.log("ignored native AOD refresh while stopped trace="
                    + currentAodTraceId() + " source=" + source
                    + " state={" + describeAodState(getContext()) + "}");
            return;
        }
        if (clockPluginManaged) {
            refreshClockPluginAodContent(source);
            return;
        }
        updateTime();
        updateMediaLine(source);
        updateAodVisibility(source);
        requestAodFrameRefresh(source);
        PixelAodLog.log("handled native AOD refresh trace=" + currentAodTraceId()
                + " source=" + source
                + " state={" + describeAodState(getContext()) + "}");
    }

    private static void refreshInstancesFromNotificationSnapshot(String source) {
        Runnable task = () -> {
            int refreshed = 0;
            int cachedOnly = 0;
            for (PixelAodClockView view : INSTANCES) {
                if (view == null) {
                    continue;
                }
                if (!view.shouldRefreshNotificationPresentation()) {
                    cachedOnly++;
                    continue;
                }
                refreshed++;
                view.updateTime();
                view.rebuildNotificationIcons("snapshot-" + source);
                view.updateMediaLine("snapshot-" + source);
                view.updateAodVisibility("snapshot-" + source);
                view.requestAodFrameRefresh("snapshot-" + source);
            }
            PixelAodLog.log("refreshed Pixel AOD instances trace=" + currentAodTraceId()
                    + " source=" + source + " refreshed=" + refreshed
                    + " cachedOnly=" + cachedOnly
                    + " state={" + describeAodState(appContext) + "}");
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            mainHandler().post(task);
        }
    }

    static void forceRefreshNotificationIcons(String source) {
        Runnable task = () -> {
            int count = 0;
            for (PixelAodClockView view : INSTANCES) {
                if (view != null) {
                    count++;
                    view.lastNotificationIconSignature = "";
                    view.rebuildNotificationIcons("force-" + source);
                    view.updateAodVisibility("force-" + source);
                    view.requestAodFrameRefresh("force-" + source);
                }
            }
            ActiveClockRendererController.refreshSemanticData("force-" + source + "#Pixel");
            PixelAodLog.log("force refreshed Pixel AOD notification icons trace="
                    + currentAodTraceId()
                    + " source=" + source
                    + " count=" + count
                    + " state={" + describeAodState(appContext) + "}");
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            mainHandler().post(task);
        }
    }

    private TextView makeClock(Context context) {
        int weight = aodClockWeight(context);
        TextView textView = new TextView(context);
        currentClockWeight = weight;
        textView.setTextColor(resolveMaterialClockColor(context));
        applySharedClockTextStyle(textView, context, weight,
                scaledClockTextDp(context, LARGE_CLOCK_TEXT_DP), false);
        PixelAodLog.log("applied Pixel AOD clock style source=init weight=" + weight
                + " variation=" + sharedClockFontVariationSettings(weight)
                + " typeface=builder"
                + " visualProfile={" + PixelAodVisualStyle.aodProfile(context, weight) + "}");
        textView.setAlpha(AOD_CLOCK_ALPHA);
        return textView;
    }

    private void startMediaListening() {
        if (mediaListening) {
            refreshActiveMediaControllers();
            return;
        }
        try {
            mediaSessionManager = (MediaSessionManager) getContext().getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (mediaSessionManager == null) {
                return;
            }
            mediaListening = true;
            mediaSessionManager.addOnActiveSessionsChangedListener(
                    activeSessionsChangedListener, null, mainHandler());
            refreshActiveMediaControllers();
            PixelAodLog.log("started Pixel-style AOD media listener");
        } catch (Throwable t) {
            mediaListening = false;
            PixelAodLog.log("failed to start Pixel-style AOD media listener", t);
            mediaRow.setVisibility(View.GONE);
        }
    }

    private void registerScreenStateReceiver() {
        if (screenStateReceiverRegistered) {
            return;
        }
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            getContext().registerReceiver(screenStateReceiver, filter);
            screenStateReceiverRegistered = true;
        } catch (Throwable t) {
            PixelAodLog.log("failed to register Pixel AOD screen-state receiver", t);
        }
    }

    private void unregisterScreenStateReceiver() {
        if (!screenStateReceiverRegistered) {
            return;
        }
        screenStateReceiverRegistered = false;
        try {
            getContext().unregisterReceiver(screenStateReceiver);
        } catch (Throwable t) {
            PixelAodLog.log("failed to unregister Pixel AOD screen-state receiver", t);
        }
    }

    private void registerNotificationSettingsObserver() {
        if (notificationSettingsObserverRegistered) {
            return;
        }
        try {
            getContext().getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor(AodNotificationPipeline.LOCK_SCREEN_SHOW_NOTIFICATIONS),
                    false,
                    notificationSettingsObserver);
            notificationSettingsObserverRegistered = true;
        } catch (Throwable t) {
            PixelAodLog.log("failed to watch lockscreen notification setting", t);
        }
    }

    private void unregisterNotificationSettingsObserver() {
        if (!notificationSettingsObserverRegistered) {
            return;
        }
        notificationSettingsObserverRegistered = false;
        try {
            getContext().getContentResolver().unregisterContentObserver(notificationSettingsObserver);
        } catch (Throwable t) {
            PixelAodLog.log("failed to unwatch lockscreen notification setting", t);
        }
    }

    private void updateAodVisibility(String source) {
        if (clockPluginManaged) {
            return;
        }
        logAodPhaseIfChanged(getContext(), source + "#updateAodVisibility");
        boolean visible = shouldDrawAodOverlay(source);
        String trace = currentAodTraceId();
        if (!visible && PANEL_HANDOFF_GATE.shouldBlockPresentation(trace)) {
            cancelPanelHandoffPresentation(source + "#policy-denied");
        }
        boolean panelHandoffBlocked = visible
                && PANEL_HANDOFF_GATE.shouldBlockPresentation(trace);
        boolean briefDisplay = visible && isBriefAodDisplay(getContext());
        int desiredVisibility = visible ? View.VISIBLE : View.GONE;
        boolean visibilityChanged = getVisibility() != desiredVisibility;
        PixelAodLog.log("AOD overlay visibility decision trace=" + currentAodTraceId()
                + " source=" + source
                + " visible=" + visible
                + " panelHandoffBlocked=" + panelHandoffBlocked
                + " desiredVisibility=" + desiredVisibility
                + " currentVisibility=" + getVisibility()
                + " state={" + describeAodState(getContext()) + "}");
        if (visibilityChanged) {
            if (visible) {
                boolean lockscreenHandoff = PixelLockscreenClockView
                        .shouldAnimateLockscreenToAodTransition();
                if (!lockscreenHandoff) {
                    beginContextualSurfaceEntry(source + "#visible");
                } else {
                    PixelAodLog.log("preserved contextual surface entry for lockscreen-to-AOD handoff"
                            + " source=" + source + " entry=" + currentContextualSurfaceEntry());
                }
                refreshAodContentBeforeVisible(source);
            }
            setVisibility(desiredVisibility);
            if (visible) {
                if (briefDisplay) {
                    applyStableAodClockWeight(source + "#brief");
                } else if (PixelLockscreenClockView.shouldAnimateLockscreenToAodTransition()) {
                    beginLockscreenToAodWeightTransition(source);
                } else {
                    applyStableAodClockWeight(source);
                }
            } else {
                if (clockWeightAnimator != null) {
                    clockWeightAnimator.cancel();
                    clockWeightAnimator = null;
                }
            }
            PixelAodLog.log("Pixel AOD overlay visibility="
                    + (visible ? "visible" : "hidden")
                    + " source=" + source
                    + " trace=" + currentAodTraceId()
                    + " state={" + describeAodState(getContext()) + "}");
        }
        if (visible) {
            setAlpha(panelHandoffBlocked ? 0f : 1f);
            if (!visibilityChanged && briefDisplay) {
                applyStableAodClockWeight(source + "#brief-stable");
            }
            if (!panelHandoffBlocked) {
                markRecentAodOverlayVisible(source);
            }
            applyBurnInTranslation();
        } else {
            setAlpha(1f);
            resetBurnInTranslation();
        }
    }

    static void beginPanelHandoffPresentation(Context context, String source) {
        Context requestedContext = context != null ? context : appContext;
        long requestedAt = SystemClock.uptimeMillis();
        Runnable task = () -> beginPanelHandoffPresentationOnMain(
                requestedContext, source, requestedAt);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            mainHandler().postAtFrontOfQueue(task);
        }
    }

    private static void beginPanelHandoffPresentationOnMain(
            Context context, String source, long requestedAt) {
        String trace = currentAodTraceId();
        String normalizedSource = TextUtils.isEmpty(source) ? "unknown" : source;
        if (context == null) {
            logPanelHandoffSkip(normalizedSource, trace, "no-context");
            return;
        }
        if (isDeviceInteractive(context)) {
            logPanelHandoffSkip(normalizedSource, trace, "interactive");
            return;
        }
        if (isProximityNear()) {
            cancelPanelHandoffPresentation(normalizedSource + "#proximity-near");
            logPanelHandoffSkip(normalizedSource, trace, "proximity-near");
            return;
        }
        OosAodLifecycleAdapter.AodPolicyDecision decision =
                evaluateAodPolicy(context, normalizedSource + "#panel-handoff");
        if (!decision.shouldDrawPixelOverlay) {
            cancelPanelHandoffPresentation(normalizedSource + "#policy-denied");
            logPanelHandoffSkip(normalizedSource, trace,
                    "policy-" + decision.drawReason);
            return;
        }
        boolean alreadyBlocked = PANEL_HANDOFF_GATE.shouldBlockPresentation(trace);
        boolean hasVisibleOverlay = false;
        for (PixelAodClockView view : INSTANCES) {
            if (view != null
                    && !view.isClockPluginManaged()
                    && view.getVisibility() == View.VISIBLE) {
                hasVisibleOverlay = true;
                break;
            }
        }
        if (!alreadyBlocked && !hasVisibleOverlay) {
            logPanelHandoffSkip(normalizedSource, trace, "no-visible-overlay");
            return;
        }

        PanelHandoffGate.OpenResult opened =
                PANEL_HANDOFF_GATE.openOrExtend(trace, requestedAt);
        if (!opened.accepted) {
            logPanelHandoffSkip(normalizedSource, trace, "trace-already-finished");
            return;
        }
        int blockedViews = 0;
        for (PixelAodClockView view : INSTANCES) {
            if (view != null
                    && !view.isClockPluginManaged()
                    && view.getVisibility() == View.VISIBLE) {
                view.setAlpha(0f);
                blockedViews++;
            }
        }
        long now = SystemClock.uptimeMillis();
        long remainingMillis = Math.max(0L, opened.deadlineMillis - now);
        String action = opened.extended ? "extended"
                : opened.replaced ? "replaced" : "opened";
        PixelAodLog.log("PanelHandoffGate " + action
                + " source=" + normalizedSource
                + " trace=" + opened.traceId
                + " generation=" + opened.generation
                + " openedAt=" + opened.openedAtMillis
                + " deadline=" + opened.deadlineMillis
                + " requestedAt=" + requestedAt
                + " remainingMs=" + remainingMillis
                + " blockedViews=" + blockedViews
                + " state={" + describeAodState(context) + "}");
        PixelAodHook.refreshKnownAodHostVisibility(
                normalizedSource + "#panel-handoff-stock-suppression");
        Runnable previousCompletion = panelHandoffCompletionRunnable;
        if (previousCompletion != null) {
            mainHandler().removeCallbacks(previousCompletion);
        }
        Runnable completion = new Runnable() {
            @Override
            public void run() {
                if (panelHandoffCompletionRunnable != this) {
                    return;
                }
                panelHandoffCompletionRunnable = null;
                preparePanelHandoffReveal(opened, normalizedSource);
            }
        };
        panelHandoffCompletionRunnable = completion;
        mainHandler().postDelayed(completion, remainingMillis);
    }

    private static void preparePanelHandoffReveal(
            PanelHandoffGate.OpenResult opened, String source) {
        String currentTrace = currentAodTraceId();
        if (!TextUtils.equals(opened.traceId, currentTrace)) {
            boolean cancelled = PANEL_HANDOFF_GATE.cancelIfCurrent(
                    opened.traceId, opened.generation);
            if (cancelled) {
                restorePanelHandoffPresentationAlpha();
            }
            PixelAodLog.log("PanelHandoffGate stale-generation skip"
                    + " source=" + source
                    + " expectedTrace=" + opened.traceId
                    + " currentTrace=" + currentTrace
                    + " generation=" + opened.generation
                    + " cancelled=" + cancelled
                    + " state={" + describeAodState(appContext) + "}");
            return;
        }
        if (!PANEL_HANDOFF_GATE.shouldBlockPresentation(currentTrace)) {
            PixelAodLog.log("PanelHandoffGate stale-generation skip"
                    + " source=" + source
                    + " trace=" + currentTrace
                    + " generation=" + opened.generation
                    + " reason=inactive"
                    + " state={" + describeAodState(appContext) + "}");
            return;
        }

        PixelAodClockView animationAnchor = null;
        for (PixelAodClockView view : INSTANCES) {
            if (view != null
                    && !view.isClockPluginManaged()
                    && view.getVisibility() == View.VISIBLE
                    && view.isAttachedToWindow()) {
                animationAnchor = view;
                break;
            }
        }
        if (animationAnchor == null) {
            boolean cancelled = PANEL_HANDOFF_GATE.cancelIfCurrent(
                    opened.traceId, opened.generation);
            if (cancelled) {
                restorePanelHandoffPresentationAlpha();
            }
            PixelAodLog.log("PanelHandoffGate cancelled"
                    + " source=" + source
                    + " trace=" + currentTrace
                    + " generation=" + opened.generation
                    + " reason=no-animation-anchor"
                    + " state={" + describeAodState(appContext) + "}");
            return;
        }

        int refreshedViews = 0;
        for (PixelAodClockView view : INSTANCES) {
            if (view == null
                    || view.isClockPluginManaged()
                    || view.getVisibility() != View.VISIBLE) {
                continue;
            }
            view.refreshAodContentBeforeVisible(source + "#panel-handoff");
            refreshedViews++;
        }
        final int finalRefreshedViews = refreshedViews;
        Runnable reveal = () -> completePanelHandoffReveal(
                opened, source, finalRefreshedViews);
        animationAnchor.postOnAnimation(reveal);
    }

    private static void completePanelHandoffReveal(
            PanelHandoffGate.OpenResult opened, String source, int refreshedViews) {
        long now = SystemClock.uptimeMillis();
        String currentTrace = currentAodTraceId();
        if (!TextUtils.equals(opened.traceId, currentTrace)
                || !PANEL_HANDOFF_GATE.completeIfCurrent(
                        opened.traceId, opened.generation, now)) {
            PixelAodLog.log("PanelHandoffGate stale-generation skip"
                    + " source=" + source
                    + " expectedTrace=" + opened.traceId
                    + " currentTrace=" + currentTrace
                    + " generation=" + opened.generation
                    + " reason=reveal-not-current"
                    + " state={" + describeAodState(appContext) + "}");
            return;
        }

        int revealedViews = 0;
        for (PixelAodClockView view : INSTANCES) {
            if (view != null && !view.isClockPluginManaged()) {
                view.updateAodVisibility(source + "#panel-handoff-complete");
                view.requestAodFrameRefresh(source + "#panel-handoff-complete");
                if (view.getVisibility() == View.VISIBLE && view.getAlpha() > 0f) {
                    revealedViews++;
                }
            }
        }
        PixelAodHook.refreshKnownAodHostVisibility(
                source + "#panel-handoff-complete");
        PixelAodLog.log("PanelHandoffGate completed"
                + " source=" + source
                + " trace=" + opened.traceId
                + " generation=" + opened.generation
                + " openToRevealMs=" + Math.max(0L, now - opened.openedAtMillis)
                + " refreshedViews=" + refreshedViews
                + " revealedViews=" + revealedViews
                + " state={" + describeAodState(appContext) + "}");
    }

    private static void cancelPanelHandoffPresentation(String source) {
        cancelPanelHandoffPresentation(source, true);
    }

    private static void cancelPanelHandoffPresentation(String source, boolean restoreAlpha) {
        if (!PANEL_HANDOFF_GATE.cancel()) {
            return;
        }
        Runnable pendingCompletion = panelHandoffCompletionRunnable;
        panelHandoffCompletionRunnable = null;
        if (pendingCompletion != null) {
            mainHandler().removeCallbacks(pendingCompletion);
        }
        if (restoreAlpha) {
            restorePanelHandoffPresentationAlpha();
        }
        PixelAodLog.log("PanelHandoffGate cancelled"
                + " source=" + source
                + " trace=" + currentAodTraceId()
                + " state={" + describeAodState(appContext) + "}");
    }

    private static void restorePanelHandoffPresentationAlpha() {
        Runnable task = () -> {
            for (PixelAodClockView view : INSTANCES) {
                if (view != null && !view.isClockPluginManaged()) {
                    view.setAlpha(1f);
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            mainHandler().postAtFrontOfQueue(task);
        }
    }

    private static void logPanelHandoffSkip(String source, String trace, String reason) {
        PixelAodLog.log("PanelHandoffGate skipped"
                + " source=" + source
                + " trace=" + trace
                + " reason=" + reason
                + " state={" + describeAodState(appContext) + "}");
    }

    private void refreshAodContentBeforeVisible(String source) {
        updateTime();
        rebuildNotificationIcons(source + "#before-visible");
        updateMediaLine(source + "#before-visible");
        requestAodFrameRefresh(source + "#before-visible");
        PixelAodLog.log("refreshed AOD content before visible frame trace=" + currentAodTraceId()
                + " source=" + source
                + " clock=" + String.valueOf(clockView.getText()).replace('\n', '/')
                + " visibility=" + getVisibility()
                + " shown=" + isShown()
                + " state={" + describeAodState(getContext()) + "}");
    }

    private void scheduleAodVisibilityUpdate(String source, long delayMillis) {
        final boolean epochScoped = isVendorAmbientSessionActive();
        final long epoch = currentVendorAmbientEpoch();
        mainHandler().postDelayed(() -> {
            if (epochScoped && !isCurrentVendorAmbientEpoch(epoch)) {
                PixelAodLog.log("skipped stale AOD visibility update source=" + source
                        + " epoch=" + epoch
                        + " currentEpoch=" + currentVendorAmbientEpoch());
                return;
            }
            updateAodVisibility(source + "+" + delayMillis);
        }, delayMillis);
    }

    private static void scheduleAodVisibilityUpdateForAll(String source, long delayMillis) {
        final boolean epochScoped = isVendorAmbientSessionActive();
        final long epoch = currentVendorAmbientEpoch();
        mainHandler().postDelayed(() -> {
            if (epochScoped && !isCurrentVendorAmbientEpoch(epoch)) {
                PixelAodLog.log("skipped stale all-view AOD visibility update source=" + source
                        + " epoch=" + epoch
                        + " currentEpoch=" + currentVendorAmbientEpoch());
                return;
            }
            String delayedSource = source + "+" + delayMillis;
            for (PixelAodClockView view : INSTANCES) {
                if (view != null) {
                    view.updateAodVisibility(delayedSource);
                    view.requestAodFrameRefresh(delayedSource);
                }
            }
            PixelAodHook.refreshKnownAodHostVisibility(delayedSource);
            ActiveClockRendererController.refreshAll(delayedSource + "#policy");
        }, delayMillis);
    }

    private boolean shouldDrawAodOverlay(String source) {
        String trace = ensureAodTrace(source);
        boolean expandedShadeBlocked = isInsideExpandedSystemShade();
        OosAodLifecycleAdapter.AodPolicyDecision decision =
                evaluateAodPolicy(getContext(), source,
                        isProximityNear(), expandedShadeBlocked);
        if (expandedShadeBlocked && !decision.shouldDrawPixelOverlay) {
            PixelAodLog.log("suppressed Pixel AOD overlay in expanded shade trace=" + trace
                    + " source=" + source
                    + " state={" + describeAodState(getContext()) + "}");
        }
        PixelAodLog.log("AOD overlay decision trace=" + trace
                + " source=" + source
                + " visible=" + decision.shouldDrawPixelOverlay
                + " reason=" + decision.drawReason
                + " shouldKeepNativeDozeAlive=" + decision.shouldKeepNativeDozeAlive
                + " shouldSuppressStockAodViews=" + decision.shouldSuppressStockAodViews
                + " shouldAllowNativeHideCallbacks=" + decision.shouldAllowNativeHideCallbacks
                + " state={" + describeAodState(getContext()) + "}");
        return decision.shouldDrawPixelOverlay;
    }

    private static boolean isBriefAodDisplay(Context context) {
        if (context == null) {
            return false;
        }
        AodLifecycleState state = currentAodLifecycleState(context);
        return state.triggerBriefActive;
    }

    private boolean isPowerPolicyAllowingAod(String source, String trace) {
        return isPowerPolicyAllowingAod(getContext(), source, trace, true);
    }

    private static boolean isPowerPolicyAllowingAod(
            Context context, String source, String trace, boolean logAllowed) {
        OosAodLifecycleAdapter.PowerPolicyDecision decision =
                evaluateAndLogPowerPolicy(context, source, trace, logAllowed);
        BatteryStatus batteryStatus = readBatteryStatus(context);
        if (!decision.allowsDisplay) {
            PixelAodLog.log("AOD overlay decision trace=" + trace
                    + " source=" + source
                    + " visible=false reason=" + decision.reason
                    + " powerCategory=" + decision.categoryLabel
                    + " battery={" + batteryStatus.describeForLog() + "}"
                    + " state={" + describeAodState(context) + "}");
            return false;
        }
        if (logAllowed) {
            PixelAodLog.log("AOD power policy allows overlay", () ->
                    "AOD power policy allows overlay trace=" + trace
                    + " source=" + source
                    + " reason=" + decision.reason
                    + " powerCategory=" + decision.categoryLabel
                    + " powerSave=" + isPowerSaveMode(context)
                    + " battery={" + batteryStatus.describeForLog() + "}"
                    + " state={" + describeAodState(context) + "}");
        }
        return true;
    }

    private static OosAodLifecycleAdapter.PowerPolicyDecision evaluateAndLogPowerPolicy(
            Context context, String source, String trace, boolean logAllowed) {
        boolean powerSaveMode = isPowerSaveMode(context);
        BatteryStatus batteryStatus = readBatteryStatus(context);
        // ADR 0028: raw battery level / ACTION_BATTERY_CHANGED state is diagnostic only.
        // Until a validated OPlus/SystemUI AOD low-battery suppressor seam is wired, fail open.
        boolean vendorLowBatterySuppressed = false;
        OosAodLifecycleAdapter.PowerPolicyDecision decision =
                OosAodLifecycleAdapter.evaluatePowerPolicy(
                        powerSaveMode,
                        vendorLowBatterySuppressed,
                        batteryStatus.valid,
                        batteryStatus.systemLowBattery,
                        batteryStatus.charging,
                        batteryStatus.levelPercent);
        OosAodLifecycleAdapter.recordPowerPolicyDecision(
                decision,
                source,
                powerSaveMode,
                batteryStatus::describeForLog,
                trace,
                () -> describeAodState(context));
        return decision;
    }

    private boolean isInsideExpandedSystemShade() {
        if (!ENABLE_AOD_SHADE_TREE_GUARD) {
            return false;
        }
        View root = getRootView();
        if (!(root instanceof ViewGroup)) {
            return false;
        }
        return PixelAodHook.hasExpandedSystemNotificationShadeContent((ViewGroup) root);
    }

    private boolean isDeviceInteractive() {
        return isDeviceInteractive(getContext());
    }

    static boolean isDeviceInteractive(Context context) {
        if (context == null) {
            return true;
        }
        try {
            PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return powerManager != null && powerManager.isInteractive();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isPowerSaveMode(Context context) {
        if (context == null) {
            return false;
        }
        try {
            PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return powerManager != null && powerManager.isPowerSaveMode();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void stopMediaListening() {
        if (!mediaListening) {
            return;
        }
        mediaListening = false;
        try {
            if (mediaSessionManager != null) {
                mediaSessionManager.removeOnActiveSessionsChangedListener(activeSessionsChangedListener);
            }
        } catch (Throwable t) {
            PixelAodLog.log("failed to remove Pixel-style AOD media listener", t);
        }
        unregisterMediaCallbacks();
    }

    private void refreshActiveMediaControllers() {
        try {
            if (mediaSessionManager == null) {
                updateMediaLine("media-manager-null");
                return;
            }
            updateMediaControllers(mediaSessionManager.getActiveSessions(null));
        } catch (Throwable t) {
            PixelAodLog.log("failed to query active media sessions for AOD", t);
            updateMediaControllers(Collections.emptyList());
        }
    }

    private void updateMediaControllers(List<MediaController> controllers) {
        unregisterMediaCallbacks();
        if (controllers != null) {
            mediaControllers.addAll(controllers);
            for (MediaController controller : mediaControllers) {
                if (controller == null) {
                    continue;
                }
                MediaController.Callback callback = new MediaController.Callback() {
                    @Override
                    public void onPlaybackStateChanged(PlaybackState state) {
                        notePlaybackState(controller, state);
                        updateMediaLine("media-playback");
                    }

                    @Override
                    public void onMetadataChanged(MediaMetadata metadata) {
                        noteMediaContentActivity(controller.getPackageName(), "media-metadata");
                        PixelAodLog.log("AOD media metadata callback pkg=" + controller.getPackageName()
                                + " text=" + describeMediaTextForLog(formatMediaText(metadata))
                                + " state=" + playbackStateName(safePlaybackState(controller))
                                + " trace=" + currentAodTraceId());
                        updateMediaLine("media-metadata");
                    }

                    @Override
                    public void onSessionDestroyed() {
                        clearInactiveMediaTracking(controller, "media-destroyed");
                        refreshActiveMediaControllers();
                        updateMediaLine("media-destroyed");
                    }
                };
                try {
                    notePlaybackState(controller, controller.getPlaybackState());
                    controller.registerCallback(callback, mainHandler());
                    mediaCallbacks.put(controller, callback);
                } catch (Throwable t) {
                    PixelAodLog.log("failed to watch active media controller for AOD", t);
                }
            }
        }
        updateMediaLine("media-controllers");
    }

    private void unregisterMediaCallbacks() {
        for (Map.Entry<MediaController, MediaController.Callback> entry : mediaCallbacks.entrySet()) {
            try {
                entry.getKey().unregisterCallback(entry.getValue());
            } catch (Throwable t) {
                PixelAodLog.log("failed to unregister AOD media callback", t);
            }
        }
        mediaCallbacks.clear();
        mediaControllers.clear();
    }

    private void updateMediaLine() {
        updateMediaLine("direct");
    }

    private void updateMediaLine(String source) {
        MediaController controller = chooseVisibleMediaController();
        if (controller == null) {
            clearMediaLine(source);
            return;
        }
        StatusBarNotification mediaNotification = findMediaNotification(controller);
        PixelMediaLine notificationLine = formatMediaNotificationLine(mediaNotification);
        PixelMediaLine mediaLine = !notificationLine.isEmpty()
                ? notificationLine
                : formatMediaLine(controller.getMetadata());
        String mediaText = mediaLine.signature();
        String mediaKey = mediaNotification != null ? mediaNotification.getKey() : "";
        String iconSignature = mediaKey + "|" + controller.getPackageName();
        if (TextUtils.equals(lastMediaLineText, mediaText)
                && TextUtils.equals(lastMediaLineKey, mediaKey)
                && TextUtils.equals(lastMediaIconSignature, iconSignature)) {
            recoverMissingMediaIcon(controller, mediaNotification, iconSignature, source);
            // Content is unchanged, but the row may have been hidden by a prior
            // pause/stop. Re-assert visibility so resuming the same track shows again.
            if (!TextUtils.isEmpty(mediaText) && mediaRow.getVisibility() != View.VISIBLE) {
                mediaRow.setVisibility(View.VISIBLE);
                updateInfoStackLayout();
                requestAodFrameRefresh(source + "#media-visible");
                PixelAodHook.requestNativeAodFrameRefreshKick(source + "#media-visible");
            }
            return;
        }
        PixelAodLog.log("AOD media line update source=" + source
                + " pkg=" + controller.getPackageName()
                + " state=" + playbackStateName(safePlaybackState(controller))
                + " notificationKey=" + mediaKey
                + " oldText=" + describeMediaTextForLog(lastMediaLineText)
                + " newText=" + describeMediaTextForLog(mediaText)
                + " expired=" + isExpiredInactiveMediaPackage(controller.getPackageName())
                + " trace=" + currentAodTraceId());
        lastMediaLineText = mediaText;
        lastMediaLineKey = mediaKey;
        lastMediaIconSignature = iconSignature;
        if (TextUtils.isEmpty(mediaText)) {
            clearMediaLine(source);
            return;
        }
        currentMediaNotificationKey = mediaNotification != null ? mediaNotification.getKey() : null;
        mediaView.setText(mediaLine.title);
        mediaArtistView.setText(mediaLine.artist);
        mediaSubtitleRow.setVisibility(TextUtils.isEmpty(mediaLine.artist) ? View.GONE : View.VISIBLE);
        updateMediaIcon(controller, mediaNotification);
        lastMediaIconRecoverySignature = "";
        mediaRow.setVisibility(View.VISIBLE);
        updateInfoStackLayout();
        rebuildNotificationIcons(source);
        requestAodFrameRefresh(source + "#media");
        PixelAodHook.requestNativeAodFrameRefreshKick(source + "#media");
    }

    private void updateMediaIcon(MediaController controller, StatusBarNotification notification) {
        Drawable drawable = loadMediaNotificationIcon(getContext(), controller, notification);
        mediaIconView.setImageDrawable(drawable);
        mediaIconView.setVisibility(drawable != null
                && mediaSubtitleRow.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
    }

    private void recoverMissingMediaIcon(MediaController controller,
            StatusBarNotification notification, String iconSignature, String source) {
        boolean iconMissing = mediaIconView.getVisibility() != View.VISIBLE
                || mediaIconView.getDrawable() == null;
        if (!MediaIconRecoveryPolicy.shouldRetry(iconMissing, notification != null,
                lastMediaIconRecoverySignature, iconSignature)) {
            return;
        }
        lastMediaIconRecoverySignature = iconSignature;
        updateMediaIcon(controller, notification);
        PixelAodLog.log("recovered missing AOD media icon source=" + source
                + " pkg=" + controller.getPackageName()
                + " notificationKey=" + notification.getKey()
                + " restored=" + (mediaIconView.getVisibility() == View.VISIBLE
                && mediaIconView.getDrawable() != null)
                + " trace=" + currentAodTraceId());
    }

    private void clearMediaLine(String source) {
        boolean hadMedia = !TextUtils.isEmpty(lastMediaLineText)
                || mediaRow.getVisibility() == View.VISIBLE
                || currentMediaNotificationKey != null;
        String previousMediaText = lastMediaLineText;
        String previousNotificationKey = currentMediaNotificationKey;
        // Dedupe state is logical media state, not UI work. An active controller can briefly
        // publish an empty metadata line during AOD entry; updateMediaLine() has already written
        // its key/icon signature before arriving here. Always clear those signatures so the same
        // session or track can populate normally on the next callback, even when the row was
        // already hidden and no layout/rebuild is necessary.
        currentMediaNotificationKey = null;
        lastMediaLineText = "";
        lastMediaLineKey = "";
        lastMediaIconSignature = "";
        lastMediaIconRecoverySignature = "";
        if (!hadMedia) {
            // AOD entry deliberately polls media a few times to catch a late MediaSession.  In
            // the usual no-media case this method used to submit a full information-stack layout
            // and notification rebuild on every poll, making launcher/app screen-off stutter.
            return;
        }
        if (hadMedia) {
            PixelAodLog.log("AOD media line cleared source=" + source
                    + " oldText=" + describeMediaTextForLog(previousMediaText)
                    + " notificationKey=" + previousNotificationKey
                    + " expiredMedia=" + expiredInactiveMediaPackageSignature()
                    + " trace=" + currentAodTraceId());
        }
        mediaView.setText("");
        mediaArtistView.setText("");
        mediaSubtitleRow.setVisibility(View.GONE);
        mediaIconView.setImageDrawable(null);
        mediaRow.setVisibility(View.GONE);
        updateInfoStackLayout();
        rebuildNotificationIcons(source);
        requestAodFrameRefresh(source + "#media-cleared");
        if (hadMedia) {
            PixelAodHook.requestNativeAodFrameRefreshKick(source + "#media-cleared");
        }
    }

    private static boolean isStoppedPlaybackState(PlaybackState state) {
        if (state == null) {
            return false;
        }
        int st = state.getState();
        return st == PlaybackState.STATE_STOPPED || st == PlaybackState.STATE_ERROR;
    }

    private static boolean isPlayingPlaybackState(PlaybackState state) {
        if (state == null) {
            return false;
        }
        int st = state.getState();
        return st == PlaybackState.STATE_PLAYING
                || st == PlaybackState.STATE_BUFFERING
                || st == PlaybackState.STATE_CONNECTING
                || st == PlaybackState.STATE_FAST_FORWARDING
                || st == PlaybackState.STATE_REWINDING
                || st == PlaybackState.STATE_SKIPPING_TO_NEXT
                || st == PlaybackState.STATE_SKIPPING_TO_PREVIOUS
                || st == PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM;
    }

    private static boolean isPausedPlaybackState(PlaybackState state) {
        if (state == null) {
            return false;
        }
        return state.getState() == PlaybackState.STATE_PAUSED;
    }

    private static boolean isNonePlaybackState(PlaybackState state) {
        if (state == null) {
            return false;
        }
        return state.getState() == PlaybackState.STATE_NONE;
    }

    private static PlaybackState safePlaybackState(MediaController controller) {
        if (controller == null) {
            return null;
        }
        try {
            return controller.getPlaybackState();
        } catch (Throwable ignored) {
            return null;
        }
    }

    // True when the controller can produce a non-empty media line (either from a
    // matching media notification or from its own metadata).
    private boolean hasDisplayableMedia(MediaController controller) {
        if (controller == null) {
            return false;
        }
        StatusBarNotification notification = findMediaNotification(controller);
        if (!TextUtils.isEmpty(formatMediaNotificationText(notification))) {
            return true;
        }
        try {
            return !TextUtils.isEmpty(formatMediaText(controller.getMetadata()));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean shouldKeepInactiveMediaController(MediaController controller, PlaybackState state) {
        if (controller == null || isStoppedPlaybackState(state) || !hasDisplayableMedia(controller)) {
            if (isStoppedPlaybackState(state)) {
                clearInactiveMediaTracking(controller, "media-stopped");
            }
            return false;
        }
        if (isExpiredInactiveMediaPackage(controller.getPackageName())) {
            PixelAodLog.log("AOD media inactive suppressed pkg=" + controller.getPackageName()
                    + " key=" + mediaControllerKey(controller)
                    + " reason=package-timeout"
                    + " state=" + playbackStateName(state)
                    + " trace=" + currentAodTraceId());
            return false;
        }
        if (isPausedPlaybackState(state)) {
            return isInactiveMediaWithinTimeout(controller, state, "paused");
        }
        if (isNonePlaybackState(state) || state == null) {
            return findMediaNotification(controller) != null
                    && isInactiveMediaWithinTimeout(controller, state, "idle");
        }
        return false;
    }

    private MediaController chooseVisibleMediaController() {
        // Prefer an actively playing session that also has displayable content.
        for (MediaController controller : mediaControllers) {
            if (controller == null) {
                continue;
            }
            PlaybackState state = null;
            try {
                state = controller.getPlaybackState();
            } catch (Throwable ignored) {
                // Try the next controller.
            }
            if (isPlayingPlaybackState(state)) {
                clearExpiredInactiveMediaPackage(controller.getPackageName(), "media-playing");
                if (hasDisplayableMedia(controller)) {
                    return controller;
                }
            }
        }
        // Otherwise keep a paused session, or an idle/null-state session only while
        // it still has a matching notification. This avoids stale metadata lingering
        // after the player has already torn down its media notification.
        for (MediaController controller : mediaControllers) {
            if (controller == null) {
                continue;
            }
            PlaybackState state = null;
            try {
                state = controller.getPlaybackState();
            } catch (Throwable ignored) {
                // Try the next controller.
            }
            if (shouldKeepInactiveMediaController(controller, state)) {
                return controller;
            }
        }
        return null;
    }

    private static String formatMediaText(MediaMetadata metadata) {
        return formatMediaLine(metadata).signature();
    }

    private static AodGeometryHandoff.Point textCenterOnScreen(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE
                || view.getWidth() <= 0 || view.getHeight() <= 0) {
            return AodGeometryHandoff.Point.INVALID;
        }
        int[] location = new int[2];
        try {
            view.getLocationOnScreen(location);
            return new AodGeometryHandoff.Point(location[0] + view.getWidth() / 2f,
                    location[1] + view.getHeight() / 2f);
        } catch (Throwable ignored) {
            return AodGeometryHandoff.Point.INVALID;
        }
    }

    private static PixelMediaLine formatMediaLine(MediaMetadata metadata) {
        if (metadata == null) {
            return PixelMediaLine.of("", "");
        }
        CharSequence title = firstNonEmpty(
                metadata.getText(MediaMetadata.METADATA_KEY_TITLE),
                metadata.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
        CharSequence artist = firstNonEmpty(
                metadata.getText(MediaMetadata.METADATA_KEY_ARTIST),
                metadata.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                metadata.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE));
        MediaDescription description = metadata.getDescription();
        if (TextUtils.isEmpty(title) && description != null) {
            title = description.getTitle();
        }
        if (TextUtils.isEmpty(artist) && description != null) {
            artist = description.getSubtitle();
        }
        if (TextUtils.isEmpty(title)) {
            return PixelMediaLine.of("", "");
        }
        return PixelMediaLine.of(title, artist);
    }

    private static String describeMediaTextForLog(String text) {
        if (TextUtils.isEmpty(text)) {
            return "empty";
        }
        return "len=" + text.length() + ",hash=" + text.hashCode();
    }

    private static String formatMediaNotificationText(StatusBarNotification sbn) {
        return formatMediaNotificationLine(sbn).signature();
    }

    private static PixelMediaLine formatMediaNotificationLine(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) {
            return PixelMediaLine.of("", "");
        }
        try {
            Bundle extras = sbn.getNotification().extras;
            if (extras == null) {
                return PixelMediaLine.of("", "");
            }
            CharSequence title = firstNonEmpty(
                    extras.getCharSequence(Notification.EXTRA_TITLE),
                    extras.getCharSequence(Notification.EXTRA_TITLE_BIG),
                    extras.getCharSequence(Notification.EXTRA_TEXT));
            CharSequence artist = firstNonEmpty(
                    extras.getCharSequence(Notification.EXTRA_TEXT),
                    extras.getCharSequence(Notification.EXTRA_SUB_TEXT),
                    extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT));
            if (TextUtils.isEmpty(title)) {
                return PixelMediaLine.of("", "");
            }
            return PixelMediaLine.of(title, artist);
        } catch (Throwable ignored) {
            return PixelMediaLine.of("", "");
        }
    }

    private static CharSequence firstNonEmpty(CharSequence first, CharSequence second) {
        return !TextUtils.isEmpty(first) ? first : second;
    }

    private static CharSequence firstNonEmpty(CharSequence first, CharSequence second, CharSequence third) {
        if (!TextUtils.isEmpty(first)) {
            return first;
        }
        return !TextUtils.isEmpty(second) ? second : third;
    }

    private void rebuildNotificationIcons() {
        rebuildNotificationIcons("direct");
    }

    private void rebuildNotificationIcons(String source) {
        List<StatusBarNotification> notifications = currentNotifications();
        String signature = AodNotificationPipeline.notificationSignature(
                notifications.toArray(new StatusBarNotification[0]))
                + "|media=" + currentMediaNotificationKey
                + "|expiredMedia=" + expiredInactiveMediaPackageSignature()
                + "|torch=" + (torchActive ? "1" : "0");
        if (TextUtils.equals(lastNotificationIconSignature, signature)) {
            PixelAodLog.log("skipped native AOD notification icon rebuild trace=" + currentAodTraceId()
                    + " source=" + source
                    + " reason=unchanged-signature"
                    + " signature=" + signature
                    + " state={" + describeAodState(getContext()) + "}");
            return;
        }
        lastNotificationIconSignature = signature;
        notificationIconRow.removeAllViews();
        notificationOverflowView = null;
        boolean synthesizeTorch = shouldSynthesizeTorchIcon(notifications);
        if (notifications.isEmpty() && !synthesizeTorch) {
            notificationIconRow.setVisibility(View.GONE);
            applyClockMode(false);
            PixelAodLog.log("rebuilt native AOD notification icons trace=" + currentAodTraceId()
                    + " source=" + source
                    + " input=0 emitted=0"
                    + " state={" + describeAodState(getContext()) + "}");
            return;
        }
        int loadFailures = 0;
        int skippedMedia = 0;
        HashSet<String> seenIconKeys = new HashSet<>();
        ArrayList<String> loadedIconKeys = new ArrayList<>();
        ArrayList<Drawable> loadedIcons = new ArrayList<>();
        for (StatusBarNotification sbn : notifications) {
            if (sbn == null) {
                continue;
            }
            if (isNotificationForCurrentMedia(sbn)) {
                skippedMedia++;
                PixelAodLog.log("skipped AOD notification icon trace=" + currentAodTraceId()
                        + " source=" + source
                        + " reason=current-media pkg=" + sbn.getPackageName()
                        + " key=" + sbn.getKey()
                        + " state={" + describeAodState(getContext()) + "}");
                continue;
            }
            String dedupeKey = AodNotificationPipeline.notificationIconDedupeKey(sbn);
            if (!seenIconKeys.add(dedupeKey)) {
                PixelAodLog.log("skipped AOD notification icon trace=" + currentAodTraceId()
                        + " source=" + source
                        + " reason=duplicate-icon-key pkg=" + sbn.getPackageName()
                        + " dedupeKey=" + dedupeKey
                        + " key=" + sbn.getKey()
                        + " state={" + describeAodState(getContext()) + "}");
                continue;
            }
            Drawable drawable = loadSmallIconDrawable(getContext(), sbn);
            if (drawable == null) {
                loadFailures++;
                PixelAodLog.log("failed AOD notification icon load trace=" + currentAodTraceId()
                        + " source=" + source
                        + " reason=drawable-null pkg=" + sbn.getPackageName()
                        + " key=" + sbn.getKey()
                        + " state={" + describeAodState(getContext()) + "}");
                continue;
            }
            float visualScale = notificationIconVisualScale(sbn);
            if (visualScale > 1f) {
                drawable = new VisualScaleDrawable(drawable, visualScale);
            }
            loadedIconKeys.add(dedupeKey);
            loadedIcons.add(drawable);
        }
        if (synthesizeTorch
                && seenIconKeys.add("com.android.systemui|live-alert|flashlight|synthetic-torch")) {
            Drawable torchDrawable = loadOosFlashlightIcon(getContext());
            if (torchDrawable != null) {
                loadedIconKeys.add("com.android.systemui|live-alert|flashlight|synthetic-torch");
                loadedIcons.add(torchDrawable);
            }
        }
        NotificationIconDisplayPlan displayPlan =
                NotificationIconDisplayPlan.fromEligibleIconKeys(
                        loadedIconKeys, MAX_NOTIFICATION_ICONS);
        int emitted = displayPlan.visibleIconCount();
        for (int index = 0; index < emitted; index++) {
            ImageView iconView = new ImageView(getContext());
            iconView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            iconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            iconView.setImageDrawable(loadedIcons.get(index));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    dp(NOTIFICATION_ICON_SIZE_DP),
                    dp(NOTIFICATION_ICON_SIZE_DP));
            if (index > 0) {
                params.leftMargin = dp(NOTIFICATION_ICON_SPACING_DP);
            }
            notificationIconRow.addView(iconView, params);
        }
        notificationOverflowView = addNotificationOverflowText(notificationIconRow,
                displayPlan.overflowCount(), emitted > 0,
                sharedInfoTypeface(getContext(), INFO_AOD_WEIGHT), INFO_AOD_WEIGHT,
                compactClock ? COMPACT_INFO_TEXT_DP : LARGE_INFO_TEXT_DP);
        notificationIconRow.setVisibility(
                displayPlan.totalIconCount() > 0 ? View.VISIBLE : View.GONE);
        applyClockMode(displayPlan.totalIconCount() > 0);
        PixelAodLog.log("rebuilt native AOD notification icons trace=" + currentAodTraceId()
                + " source=" + source
                + " input=" + notifications.size()
                + " emitted=" + emitted
                + " eligible=" + displayPlan.totalIconCount()
                + " overflow=" + displayPlan.overflowCount()
                + " skippedMedia=" + skippedMedia
                + " loadFailures=" + loadFailures
                + " iconOrder=" + TextUtils.join(",", loadedIconKeys)
                + " packages=" + AodNotificationPipeline.describePackages(notifications)
                + " state={" + describeAodState(getContext()) + "}");
    }

    private static float notificationIconVisualScale(StatusBarNotification sbn) {
        if (sbn == null) {
            return 1f;
        }
        Notification notification = sbn.getNotification();
        String channelId = notification == null ? null : notification.getChannelId();
        float visualScale = SystemNotificationIconPolicy.visualScaleFor(
                sbn.getPackageName(), channelId, sbn.getId());
        if (SystemNotificationIconPolicy.SYSTEMUI_PACKAGE.equals(sbn.getPackageName())) {
            PixelAodLog.log("AOD notification visual scale"
                    + " pkg=" + sbn.getPackageName()
                    + " id=" + sbn.getId()
                    + " channel=" + channelId
                    + " scale=" + visualScale);
        }
        return visualScale;
    }

    private static final class VisualScaleDrawable extends Drawable {
        private final Drawable delegate;
        private final float visualScale;

        VisualScaleDrawable(Drawable delegate, float visualScale) {
            this.delegate = delegate;
            this.visualScale = Math.max(1f, visualScale);
        }

        @Override
        protected void onBoundsChange(android.graphics.Rect bounds) {
            int scaledWidth = Math.max(1, Math.round(bounds.width() * visualScale));
            int scaledHeight = Math.max(1, Math.round(bounds.height() * visualScale));
            int left = bounds.centerX() - scaledWidth / 2;
            int top = bounds.centerY() - scaledHeight / 2;
            delegate.setBounds(left, top, left + scaledWidth, top + scaledHeight);
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            delegate.draw(canvas);
        }

        @Override
        public void setAlpha(int alpha) {
            delegate.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            delegate.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return delegate.getOpacity();
        }

        @Override
        public int getIntrinsicWidth() {
            return delegate.getIntrinsicWidth();
        }

        @Override
        public int getIntrinsicHeight() {
            return delegate.getIntrinsicHeight();
        }
    }

    static TextView addNotificationOverflowText(LinearLayout row, int overflowCount,
            boolean hasVisibleIcons, Typeface infoTypeface, int infoWeight, int textSizeDp) {
        if (row == null || overflowCount <= 0) {
            return null;
        }
        Context context = row.getContext();
        TextView overflowView = makeInfoLine(context, infoTypeface, infoWeight, textSizeDp,
                Gravity.CENTER);
        overflowView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        overflowView.setText("+" + overflowCount);
        overflowView.setAlpha(1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (hasVisibleIcons) {
            params.leftMargin = dp(context, NOTIFICATION_ICON_SPACING_DP + 1);
        }
        row.addView(overflowView, params);
        return overflowView;
    }

    static void syncNotificationOverflowStyle(TextView overflowView, TextView styleSource,
            ViewGroup parent) {
        if (overflowView == null || styleSource == null) {
            return;
        }
        overflowView.getPaint().set(styleSource.getPaint());
        // Notification glyphs use this same resolved accent. Do not inherit the neutral date
        // color, otherwise only the overflow count turns white after a mode/weight refresh.
        overflowView.setTextColor(resolveMaterialInfoColor(overflowView.getContext()));
        overflowView.setTextSize(TypedValue.COMPLEX_UNIT_PX, styleSource.getTextSize());
        overflowView.setTypeface(styleSource.getTypeface());
        overflowView.setIncludeFontPadding(styleSource.getIncludeFontPadding());
        overflowView.setTextScaleX(styleSource.getTextScaleX());
        overflowView.setLetterSpacing(styleSource.getLetterSpacing());
        overflowView.setFontFeatureSettings(styleSource.getFontFeatureSettings());
        overflowView.setGravity(styleSource.getGravity());
        overflowView.setTextAlignment(styleSource.getTextAlignment());
        overflowView.setTextDirection(styleSource.getTextDirection());
        overflowView.setPadding(styleSource.getPaddingLeft(), styleSource.getPaddingTop(),
                styleSource.getPaddingRight(), styleSource.getPaddingBottom());
        overflowView.setLineSpacing(styleSource.getLineSpacingExtra(),
                styleSource.getLineSpacingMultiplier());
        overflowView.setEllipsize(styleSource.getEllipsize());
        overflowView.setMaxLines(styleSource.getMaxLines());
        overflowView.setMinLines(styleSource.getMinLines());
        overflowView.setMinHeight(styleSource.getMinHeight());
        overflowView.setMinWidth(styleSource.getMinWidth());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            overflowView.setBreakStrategy(styleSource.getBreakStrategy());
            overflowView.setHyphenationFrequency(styleSource.getHyphenationFrequency());
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            overflowView.setElegantTextHeight(styleSource.isElegantTextHeight());
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            overflowView.setFontVariationSettings(styleSource.getFontVariationSettings());
        }
        float parentAlpha = parent != null ? parent.getAlpha() : 1f;
        float sourceAlpha = styleSource.getAlpha();
        overflowView.setAlpha(parentAlpha > 0.01f
                ? Math.min(1f, sourceAlpha / parentAlpha) : sourceAlpha);
    }

    private boolean isNotificationForCurrentMedia(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) {
            return false;
        }
        if (!TextUtils.isEmpty(currentMediaNotificationKey)
                && TextUtils.equals(currentMediaNotificationKey, sbn.getKey())) {
            return true;
        }
        Notification notification = sbn.getNotification();
        if (Notification.CATEGORY_TRANSPORT.equals(notification.category)
                || AodNotificationPipeline.hasMediaSessionExtra(notification)) {
            return true;
        }
        String packageName = sbn.getPackageName();
        for (MediaController controller : mediaControllers) {
            if (controller != null && TextUtils.equals(packageName, controller.getPackageName())) {
                return true;
            }
        }
        return false;
    }

    private static List<StatusBarNotification> currentNotifications() {
        StatusBarNotification[] snapshot;
        synchronized (PixelAodClockView.class) {
            snapshot = activeNotifications;
        }
        ArrayList<StatusBarNotification> list = new ArrayList<>();
        if (snapshot == null) {
            return list;
        }
        for (StatusBarNotification sbn : snapshot) {
            if (sbn != null && sbn.getNotification() != null) {
                list.add(sbn);
            }
        }
        return list;
    }

    private static List<StatusBarNotification> currentRawNotifications() {
        StatusBarNotification[] snapshot;
        synchronized (PixelAodClockView.class) {
            snapshot = rawNotifications;
        }
        ArrayList<StatusBarNotification> list = new ArrayList<>();
        if (snapshot == null) {
            return list;
        }
        for (StatusBarNotification sbn : snapshot) {
            if (sbn != null && sbn.getNotification() != null) {
                list.add(sbn);
            }
        }
        return list;
    }

    /**
     * Returns the same filtered, deduplicated notification glyph data used by the existing AOD
     * semantic adapter, without creating or querying a module clock view.
     */
    static List<Drawable> currentPixelNotificationIcons(Context context) {
        if (context == null) {
            return Collections.emptyList();
        }
        List<StatusBarNotification> notifications = currentNotifications();
        boolean synthesizeTorch = shouldSynthesizeTorchIcon(notifications);
        if (notifications.isEmpty() && !synthesizeTorch) {
            return Collections.emptyList();
        }
        HashSet<String> seenIconKeys = new HashSet<>();
        ArrayList<String> loadedIconKeys = new ArrayList<>();
        ArrayList<Drawable> loadedIcons = new ArrayList<>();
        for (StatusBarNotification sbn : notifications) {
            if (sbn == null || AodNotificationPipeline.isMediaIconCandidate(sbn)) {
                continue;
            }
            String dedupeKey = AodNotificationPipeline.notificationIconDedupeKey(sbn);
            if (!seenIconKeys.add(dedupeKey)) {
                continue;
            }
            Drawable drawable = loadSmallIconDrawable(context, sbn);
            if (drawable != null) {
                float visualScale = notificationIconVisualScale(sbn);
                if (visualScale > 1f) {
                    drawable = new VisualScaleDrawable(drawable, visualScale);
                }
                loadedIconKeys.add(dedupeKey);
                loadedIcons.add(drawable);
            }
        }
        if (synthesizeTorch
                && seenIconKeys.add("com.android.systemui|live-alert|flashlight|synthetic-torch")) {
            Drawable torchDrawable = loadOosFlashlightIcon(context);
            if (torchDrawable != null) {
                loadedIconKeys.add("com.android.systemui|live-alert|flashlight|synthetic-torch");
                loadedIcons.add(torchDrawable);
            }
        }
        // The Pixel host owns its five-icon plus-x presentation. Keep this semantic adapter's
        // filtered/deduplicated input complete so hidden count remains exact.
        return new ArrayList<>(loadedIcons);
    }

    static PixelAodLiveUpdatePolicy.LiveUpdateData currentPixelLiveUpdate(Context context) {
        if (context == null) {
            return PixelAodLiveUpdatePolicy.LiveUpdateData.empty();
        }
        boolean enabled = PixelAodSettings.getBoolean(context,
                PixelAodSettings.KEY_AOD_LIVE_UPDATES, false);
        if (!enabled) {
            return PixelAodLiveUpdatePolicy.LiveUpdateData.empty();
        }
        List<StatusBarNotification> notifications = currentRawNotifications();
        boolean sensitiveHidden = ContextualAtAGlancePrivacy.isSensitiveContentHidden(context);
        ArrayList<PixelAodLiveUpdatePolicy.LiveUpdateData> candidates = new ArrayList<>();
        for (StatusBarNotification sbn : notifications) {
            PixelAodLiveUpdatePolicy.LiveUpdateData item =
                    PixelAodLiveUpdatePolicy.extractFromNotification(context, sbn, sensitiveHidden);
            if (item != null && item.hasDisplayableText()) {
                candidates.add(item);
            }
        }
        PixelAodLiveUpdatePolicy.LiveUpdateData fluidItem =
                OplusFluidCapsuleLiveUpdateAdapter.currentLiveUpdate(context);
        if (fluidItem != null && fluidItem.hasDisplayableText()) {
            candidates.add(fluidItem);
        }
        return PixelAodLiveUpdatePolicy.selectBest(candidates, true);
    }

    /**
     * Non-media notifications that should force the compact clock on AOD.
     * Media alone keeps the large AOD clock (module media row).
     */
    static boolean hasCompactClockNotificationContent() {
        if (torchActive) {
            return true;
        }
        synchronized (PixelAodClockView.class) {
            if (activeNotifications != null) {
                for (StatusBarNotification sbn : activeNotifications) {
                    if (sbn != null && sbn.getNotification() != null) {
                        return true;
                    }
                }
            }
        }
        return appContext != null && currentPixelLiveUpdate(appContext).hasDisplayableText();
    }

    /**
     * Active media that should force compact on the lockscreen (native media card),
     * but not on AOD (module media row under the large clock).
     */
    static boolean hasActiveDisplayableMedia() {
        for (PixelAodClockView view : INSTANCES) {
            if (view == null || !view.running) {
                continue;
            }
            try {
                MediaController controller = view.chooseVisibleMediaController();
                if (controller != null && view.hasDisplayableMedia(controller)) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return PixelLockscreenClockView.hasPlayingMediaOnAnyInstance();
    }

    boolean hasVisibleMediaLine() {
        return mediaRow != null
                && mediaRow.getVisibility() == View.VISIBLE
                && !TextUtils.isEmpty(lastMediaLineText);
    }

    private static Drawable loadMediaNotificationIcon(Context context, MediaController controller,
            StatusBarNotification notification) {
        if (context == null) {
            return null;
        }
        if (notification != null) {
            Drawable smallIcon = loadMonochromeNotificationIcon(context, notification);
            if (smallIcon != null) {
                logMediaIconChoice(notification.getPackageName(), "notification-smallIcon");
                return smallIcon;
            }
            PixelAodLog.log("AOD media icon fallback from notification pkg="
                    + notification.getPackageName()
                    + " reason=notification-smallIcon-unavailable"
                    + " trace=" + currentAodTraceId());
        }
        if (controller == null) {
            PixelAodLog.log("AOD media icon skipped reason=no-controller trace=" + currentAodTraceId());
            return null;
        }
        Drawable monochrome = loadApplicationMonochromeIcon(context, controller.getPackageName());
        if (monochrome != null) {
            logMediaIconChoice(controller.getPackageName(), "app-monochrome-fallback");
            return monochrome;
        }
        PixelAodLog.log("AOD media icon fallback pkg=" + controller.getPackageName()
                + " reason=app-monochrome-unavailable"
                + " trace=" + currentAodTraceId());
        return null;
    }

    private static StatusBarNotification findMediaNotification(MediaController controller) {
        String packageName = controller.getPackageName();
        if (isExpiredInactiveMediaPackageForAnyInstance(packageName)) {
            PixelAodLog.log("ignored AOD media notification lookup pkg=" + packageName
                    + " reason=package-timeout trace=" + currentAodTraceId());
            return null;
        }
        ArrayList<StatusBarNotification> snapshot;
        synchronized (PixelAodClockView.class) {
            snapshot = new ArrayList<>(mediaNotificationCache.values());
        }
        if (snapshot.isEmpty()) {
            synchronized (PixelAodClockView.class) {
                snapshot = new ArrayList<>();
                if (rawNotifications != null) {
                    Collections.addAll(snapshot, rawNotifications);
                }
            }
        }
        StatusBarNotification categoryCandidate = null;
        StatusBarNotification packageCandidate = null;
        for (StatusBarNotification sbn : snapshot) {
            if (sbn == null || sbn.getNotification() == null
                    || !TextUtils.equals(packageName, sbn.getPackageName())) {
                continue;
            }
            Notification notification = sbn.getNotification();
            if (AodNotificationPipeline.matchesMediaSession(notification, controller)) {
                return sbn;
            }
            if (categoryCandidate == null && Notification.CATEGORY_TRANSPORT.equals(notification.category)) {
                categoryCandidate = sbn;
            }
            if (packageCandidate == null && notification.getSmallIcon() != null) {
                packageCandidate = sbn;
            }
        }
        return categoryCandidate != null ? categoryCandidate : packageCandidate;
    }

    private static Drawable loadMonochromeNotificationIcon(Context context, StatusBarNotification sbn) {
        try {
            Notification notification = sbn.getNotification();
            if (notification == null || notification.getSmallIcon() == null) {
                PixelAodLog.log("AOD media notification smallIcon unavailable pkg="
                        + sbn.getPackageName()
                        + " trace=" + currentAodTraceId());
                return null;
            }
            Drawable drawable = loadIconDrawable(context, sbn.getPackageName(), notification.getSmallIcon());
            if (drawable == null) {
                PixelAodLog.log("AOD media notification smallIcon drawable missing pkg="
                        + sbn.getPackageName()
                        + " trace=" + currentAodTraceId());
                return null;
            }
            Drawable result = drawable.mutate();
            result.setTint(resolveMaterialInfoColor(context));
            result.setTintMode(PorterDuff.Mode.SRC_IN);
            return result;
        } catch (Throwable t) {
            PixelAodLog.log("failed to load media notification smallIcon pkg=" + sbn.getPackageName(), t);
            return null;
        }
    }

    private static Drawable loadApplicationMonochromeIcon(Context context, String packageName) {
        return loadApplicationMonochromeIcon(context, packageName, true);
    }

    private static Drawable loadCalendarApplicationMonochromeIcon(Context context,
            String packageName) {
        // Calendar adaptive layers often occupy a small central region by design. That is valid
        // for the At a Glance row but is rejected for media notification icon normalization.
        Drawable monochrome = loadApplicationMonochromeIcon(context, packageName, false);
        if (monochrome == null) {
            return null;
        }
        return monochrome;
    }

    private static Drawable loadApplicationMonochromeIcon(Context context, String packageName,
            boolean validateNotificationSilhouette) {
        if (TextUtils.isEmpty(packageName) || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return null;
        }
        try {
            PackageManager packageManager = context.getPackageManager();
            Drawable drawable = loadApplicationIcon(packageManager, packageName);
            if (!(drawable instanceof AdaptiveIconDrawable)) {
                return null;
            }
            Drawable monochrome = ((AdaptiveIconDrawable) drawable).getMonochrome();
            if (monochrome == null) {
                logRejectedMediaIcon(packageName, "adaptive-icon-no-monochrome");
                return null;
            }
            Drawable result = monochrome.mutate();
            result.setTint(resolveMaterialInfoColor(context));
            result.setTintMode(PorterDuff.Mode.SRC_IN);
            if (validateNotificationSilhouette) {
                boolean filledMask = looksLikeFilledMonochromeMask(result);
                boolean tinyForeground = !filledMask && looksLikeTinyForeground(result);
                if (filledMask || tinyForeground) {
                    logRejectedMediaIcon(packageName, filledMask ? "filled-mask" : "tiny-foreground");
                    return null;
                }
            }
            return result;
        } catch (Throwable t) {
            PixelAodLog.log("failed to load AOD media monochrome icon pkg=" + packageName, t);
            return null;
        }
    }

    private static Drawable loadApplicationIcon(PackageManager packageManager, String packageName)
            throws PackageManager.NameNotFoundException {
        ApplicationInfo info = packageManager.getApplicationInfo(packageName, 0);
        Drawable drawable = info.loadIcon(packageManager);
        return drawable != null ? drawable : packageManager.getApplicationIcon(packageName);
    }

    private static Drawable loadApplicationColorIcon(Context context, String packageName) {
        try {
            Drawable drawable = loadApplicationIcon(context.getPackageManager(), packageName);
            return drawable != null ? drawable.mutate() : null;
        } catch (Throwable t) {
            PixelAodLog.log("failed to load AOD notification app color icon pkg=" + packageName, t);
            return null;
        }
    }

    /** Launcher icons carry transparent padding that would shrink them next to small icons. */
    private static Drawable trimIconPadding(Context context, Drawable icon) {
        final int size = 144;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, size, size);
        icon.draw(new Canvas(bitmap));
        int[] pixels = new int[size * size];
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size);
        int inset = SystemNotificationIconPolicy.uniformTransparentInset(pixels, size);
        Bitmap trimmed = inset <= 0 ? bitmap : Bitmap.createBitmap(
                bitmap, inset, inset, size - 2 * inset, size - 2 * inset);
        if (trimmed != bitmap) {
            bitmap.recycle();
        }
        return new AppColorIconDrawable(context.getResources(), trimmed);
    }

    static Drawable loadSmallIconDrawable(Context context, StatusBarNotification sbn) {
        if (context == null || sbn == null) {
            return null;
        }
        Notification notification = sbn.getNotification();
        Icon smallIcon = notification != null ? notification.getSmallIcon() : null;
        Icon externalIcon = getExternalStatusBarIcon(sbn.getKey());
        Icon cacheToken = externalIcon != null ? externalIcon : smallIcon;
        if (cacheToken == null) {
            return loadSmallIconDrawableUncached(context, sbn);
        }
        Configuration configuration = context.getResources().getConfiguration();
        int infoColor = resolveMaterialInfoColor(context);
        // The color mode changes the pixels, so it has to be part of the cache variant.
        int tintColor = useColoredNotificationIcons(context) ? ~infoColor : infoColor;
        Drawable.ConstantState cachedState = NOTIFICATION_ICON_SNAPSHOT_CACHE.get(
                sbn.getKey(), sbn, cacheToken, configuration, tintColor);
        if (cachedState != null) {
            try {
                return cachedState.newDrawable(context.getResources()).mutate();
            } catch (Throwable ignored) {
                NOTIFICATION_ICON_SNAPSHOT_CACHE.remove(sbn.getKey());
            }
        }
        Drawable resolved = loadSmallIconDrawableUncached(context, sbn);
        Drawable.ConstantState snapshotState = snapshotNotificationIcon(context, resolved);
        if (snapshotState != null) {
            NOTIFICATION_ICON_SNAPSHOT_CACHE.put(
                    sbn.getKey(), sbn, cacheToken, new Configuration(configuration), tintColor,
                    snapshotState);
        }
        return resolved;
    }

    private static boolean useColoredNotificationIcons(Context context) {
        return PixelAodSettings.getBoolean(context,
                PixelAodSettings.KEY_COLORED_NOTIFICATION_ICONS, false);
    }

    private static int resolveSystemAccentColor(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                return context.getColor(android.R.color.system_accent1_100);
            } catch (Throwable ignored) {
                // Fall through to the neutral information color.
            }
        }
        return resolveMaterialInfoColor(context);
    }

    private static Drawable loadSmallIconDrawableUncached(Context context, StatusBarNotification sbn) {
        try {
            Notification notification = sbn.getNotification();
            if (notification == null) {
                PixelAodLog.log("AOD notification icon skipped pkg=" + sbn.getPackageName()
                        + " reason=no-notification"
                        + " trace=" + currentAodTraceId());
                return null;
            }
            if (SystemNotificationIconPolicy.usesBundledSystemUpdateIcon(sbn.getPackageName())) {
                Drawable systemUpdateIcon = loadTintedPackageDrawable(context,
                        resolveMaterialInfoColor(context), MODULE_PACKAGE, "ic_aosp_system_update");
                if (systemUpdateIcon != null) {
                    logNotificationIconChoice(sbn.getPackageName(), "aosp-system-update-glyph");
                    return systemUpdateIcon;
                }
                PixelAodLog.log("AOD OTA notification icon fallback pkg=" + sbn.getPackageName()
                        + " reason=bundled-system-update-resource-unavailable"
                        + " trace=" + currentAodTraceId());
            }
            Icon icon = notification.getSmallIcon();
            if (icon == null) {
                PixelAodLog.log("AOD notification icon fallback pkg=" + sbn.getPackageName()
                        + " reason=no-small-icon"
                        + " trace=" + currentAodTraceId());
                return loadNotificationFallbackGlyph(context, sbn,
                        SystemNotificationGlyphDrawable.TYPE_GENERIC_NOTIFICATION,
                        "no-small-icon");
            }
            String resourceName = notificationSmallIconResourceName(context, sbn, icon);
            if (SystemNotificationIconPolicy.isPhoneServicesNoSim(sbn.getPackageName(),
                    AodNotificationPipeline.systemNotificationText(sbn), resourceName)) {
                Drawable noSimIcon = loadPhoneServicesNoSimIcon(context);
                logNotificationIconChoice(sbn.getPackageName(),
                        "phone-services-no-sim resource=" + resourceName);
                return noSimIcon;
            }
            Drawable drawable = loadIconDrawable(context, sbn.getPackageName(), icon);
            if (drawable == null) {
                PixelAodLog.log("AOD notification icon fallback pkg=" + sbn.getPackageName()
                        + " reason=icon-drawable-null"
                        + " trace=" + currentAodTraceId());
                return loadNotificationFallbackGlyph(context, sbn,
                        SystemNotificationGlyphDrawable.TYPE_GENERIC_NOTIFICATION,
                        "icon-drawable-null");
            }
            boolean filledMask = looksLikeFilledNotificationMask(drawable);
            boolean tinyForeground = looksLikeTinyForeground(drawable);
            boolean smallIconUsable = !filledMask && !tinyForeground;
            boolean isLiveAlert = AodNotificationPipeline.isOosLiveAlertNotification(sbn);
            if (isLiveAlert) {
                Drawable liveAlertIcon = loadOosLiveAlertIcon(context, sbn, smallIconUsable);
                if (liveAlertIcon != null) {
                    logNotificationIconChoice(sbn.getPackageName(), "oos-live-alert-glyph");
                    return liveAlertIcon;
                }
            }
            if (AodNotificationPipeline.isSystemNotificationCandidate(sbn)) {
                Drawable glyph = loadSystemNotificationIcon(context, sbn);
                if (glyph != null) {
                    logNotificationIconChoice(sbn.getPackageName(), "system-native-icon");
                    return glyph;
                }
                if (filledMask || tinyForeground) {
                    return loadNotificationFallbackGlyph(context, sbn,
                            SystemNotificationGlyphDrawable.TYPE_GENERIC_NOTIFICATION,
                            "blocky-system-smallIcon filled=" + filledMask
                                    + " tiny=" + tinyForeground);
                }
                Drawable mutated = drawable.mutate();
                mutated.setTint(resolveMaterialInfoColor(context));
                mutated.setTintMode(PorterDuff.Mode.SRC_IN);
                logNotificationIconChoice(sbn.getPackageName(), "system-smallIcon");
                return mutated;
            }
            boolean coloredIcons = useColoredNotificationIcons(context);
            if (smallIconUsable && SystemNotificationIconPolicy.isPlatformTemplateIcon(
                    sbn.getPackageName(), resourceName)) {
                Drawable mutated = drawable.mutate();
                mutated.setTint(coloredIcons
                        ? resolveSystemAccentColor(context) : resolveMaterialInfoColor(context));
                mutated.setTintMode(PorterDuff.Mode.SRC_IN);
                logNotificationIconChoice(sbn.getPackageName(), "platform-template-icon");
                return mutated;
            }
            if (coloredIcons) {
                Drawable appIcon = loadApplicationColorIcon(context, sbn.getPackageName());
                if (appIcon != null) {
                    logNotificationIconChoice(sbn.getPackageName(), "app-color-icon");
                    return trimIconPadding(context, appIcon);
                }
            }
            PixelPeekIconClassifier.Classification smallIconClass =
                    PixelPeekIconClassifier.classifyDrawable(drawable);
            if (!tinyForeground && smallIconClass.isAchromaticMultiTone()) {
                Drawable mask = PixelPeekIconClassifier.extractAodLuminanceMask(
                        context.getResources(), drawable);
                if (mask != null) {
                    Drawable mutated = mask.mutate();
                    mutated.setTint(resolveMaterialInfoColor(context));
                    mutated.setTintMode(PorterDuff.Mode.SRC_IN);
                    logNotificationIconChoice(sbn.getPackageName(),
                            "notification-smallIcon-achromatic-mask");
                    return mutated;
                }
            }
            if (!filledMask && !tinyForeground && smallIconClass.shouldPreserveOriginalColorOnAod()) {
                Drawable mutated = drawable.mutate();
                mutated.setAlpha(255);
                mutated.setTintList(null);
                mutated.clearColorFilter();
                logNotificationIconChoice(sbn.getPackageName(),
                        "notification-smallIcon-original-color");
                return mutated;
            }
            Icon externalIcon = getExternalStatusBarIcon(sbn.getKey());
            if (externalIcon != null) {
                Drawable externalDrawable = loadIconDrawable(context, sbn.getPackageName(), externalIcon);
                if (externalDrawable != null
                        && looksMonochromeDrawable(externalDrawable)
                        && !looksLikeFilledNotificationMask(externalDrawable)
                        && !looksLikeTinyForeground(externalDrawable)) {
                    Drawable mutated = externalDrawable.mutate();
                    mutated.setTint(resolveMaterialInfoColor(context));
                    mutated.setTintMode(PorterDuff.Mode.SRC_IN);
                    logNotificationIconChoice(sbn.getPackageName(),
                            "external-statusbar-monochrome-icon");
                    return mutated;
                }
            }
            if (AodNotificationPipeline.isLauncherStyleSmallIconResourceName(resourceName)) {
                logNotificationIconChoice(sbn.getPackageName(),
                        "notification-launcher-resource-original-color resource=" + resourceName);
                return drawable.mutate();
            }
            if (filledMask || tinyForeground) {
                Drawable monochrome = loadApplicationMonochromeIcon(context, sbn.getPackageName());
                if (monochrome != null) {
                    logNotificationIconChoice(sbn.getPackageName(), "app-monochrome-fallback");
                    return monochrome;
                }
                if (isOplusPushBitmapSmallIcon(sbn, icon)) {
                    Drawable appIcon = loadApplicationColorIcon(context, sbn.getPackageName());
                    if (appIcon != null) {
                        logNotificationIconChoice(sbn.getPackageName(),
                                "oplus-push-bitmap-app-color-fallback filled=" + filledMask
                                        + " tiny=" + tinyForeground
                                        + " iconType=" + (Build.VERSION.SDK_INT >= 28
                                                ? icon.getType() : -1));
                        return appIcon;
                    }
                }
                return loadNotificationFallbackGlyph(context, sbn,
                        isLiveAlert
                                ? SystemNotificationGlyphDrawable.TYPE_LIVE_ALERT
                                : SystemNotificationGlyphDrawable.TYPE_GENERIC_NOTIFICATION,
                        (isLiveAlert ? "blocky-live-alert-smallIcon" : "blocky-notification-smallIcon")
                                + " filled=" + filledMask
                                + " tiny=" + tinyForeground);
            }
            Drawable mutated = drawable.mutate();
            mutated.setTint(resolveMaterialInfoColor(context));
            mutated.setTintMode(PorterDuff.Mode.SRC_IN);
            logNotificationIconChoice(sbn.getPackageName(), "notification-smallIcon");
            return mutated;
        } catch (Throwable t) {
            PixelAodLog.log("failed to load native notification smallIcon", t);
            try {
                return loadNotificationFallbackGlyph(context, sbn,
                        SystemNotificationGlyphDrawable.TYPE_GENERIC_NOTIFICATION,
                        "smallIcon-exception-" + t.getClass().getSimpleName());
            } catch (Throwable fallbackError) {
                PixelAodLog.log("failed to load AOD notification fallback glyph", fallbackError);
                return null;
            }
        }
    }

    private static Drawable.ConstantState snapshotNotificationIcon(
            Context context, Drawable drawable) {
        if (context == null || drawable == null) {
            return null;
        }
        if (drawable instanceof AppColorIconDrawable) {
            return ((AppColorIconDrawable) drawable).snapshotState();
        }
        Rect originalBounds = new Rect(drawable.getBounds());
        int width = drawable.getIntrinsicWidth();
        int height = drawable.getIntrinsicHeight();
        if (width <= 0) {
            width = originalBounds.width() > 0 ? originalBounds.width() : 64;
        }
        if (height <= 0) {
            height = originalBounds.height() > 0 ? originalBounds.height() : 64;
        }
        width = Math.max(1, Math.min(width, 256));
        height = Math.max(1, Math.min(height, 256));
        try {
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, width, height);
            drawable.draw(canvas);
            return new BitmapDrawable(context.getResources(), bitmap).getConstantState();
        } catch (Throwable ignored) {
            return null;
        } finally {
            drawable.setBounds(originalBounds);
        }
    }

    private static String notificationSmallIconResourceName(Context context,
            StatusBarNotification sbn, Icon icon) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P
                || context == null || sbn == null || icon == null || icon.getType() != Icon.TYPE_RESOURCE) {
            return "";
        }
        try {
            String resourcePackage = icon.getResPackage();
            if (TextUtils.isEmpty(resourcePackage)) {
                resourcePackage = sbn.getPackageName();
            }
            Resources resources = context.getPackageManager()
                    .getResourcesForApplication(resourcePackage);
            return resources.getResourceName(icon.getResId());
        } catch (Throwable t) {
            PixelAodLog.log("failed to resolve AOD notification smallIcon resource pkg="
                    + sbn.getPackageName() + " iconType=" + icon.getType(), t);
            return "";
        }
    }

    private static boolean isOplusPushBitmapSmallIcon(StatusBarNotification sbn, Icon icon) {
        if (sbn == null || icon == null || !isBitmapIcon(icon)) {
            return false;
        }
        Notification notification = sbn.getNotification();
        if (notification == null) {
            return false;
        }
        Bundle extras = notification.extras;
        if (extras != null) {
            if (extras.getBoolean("EXTRA_IS_MCS", false)) {
                return true;
            }
            if (extras.containsKey("oplus_smallicon_use_app_icon")) {
                return true;
            }
            String appPackage = extras.getString("appPackage");
            if (TextUtils.equals(appPackage, sbn.getPackageName())) {
                return true;
            }
        }
        String channelId = notification.getChannelId();
        return TextUtils.equals("Heytap PUSH", channelId)
                || TextUtils.equals("Notify PUSH", channelId)
                || TextUtils.equals("Silent PUSH", channelId);
    }

    private static boolean isBitmapIcon(Icon icon) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false;
        }
        int type = icon.getType();
        return type == Icon.TYPE_BITMAP || type == Icon.TYPE_ADAPTIVE_BITMAP;
    }

    private static Drawable loadPhoneServicesNoSimIcon(Context context) {
        int color = resolveMaterialInfoColor(context);
        Drawable nativeIcon = loadTintedPackageDrawable(context, color, "com.android.systemui",
                "stat_sys_no_sim",
                "ic_signal_cellular_no_sim",
                "ic_qs_no_sim",
                "ic_no_sim");
        if (nativeIcon != null) {
            return nativeIcon;
        }
        nativeIcon = loadTintedSystemDrawable(context, color,
                "stat_sys_no_sim",
                "ic_signal_cellular_no_sim",
                "ic_no_sim");
        if (nativeIcon != null) {
            return nativeIcon;
        }
        return new SystemNotificationGlyphDrawable(color,
                SystemNotificationGlyphDrawable.TYPE_NO_SIM);
    }

    private static Drawable loadNotificationFallbackGlyph(Context context,
            StatusBarNotification sbn, int glyphType, String reason) {
        String packageName = sbn != null ? sbn.getPackageName() : "";
        Drawable monochrome = loadApplicationMonochromeIcon(context, packageName);
        if (monochrome != null) {
            logNotificationIconChoice(packageName,
                    "app-monochrome-fallback reason=" + reason);
            return monochrome;
        }
        logNotificationIconChoice(packageName,
                "generic-notification-glyph reason=" + reason);
        return new SystemNotificationGlyphDrawable(resolveMaterialInfoColor(context), glyphType);
    }

    private static Drawable loadSystemNotificationIcon(Context context, StatusBarNotification sbn) {
        int color = resolveMaterialInfoColor(context);
        if (AodNotificationPipeline.isSystemUiDndNotification(sbn)) {
            Drawable nativeIcon = loadTintedPackageDrawable(context, color, "com.android.systemui",
                    "stat_sys_dnd",
                    "zen_mode_icon",
                    "ic_do_not_disturb",
                    "ic_qs_dnd_on");
            if (nativeIcon != null) {
                return nativeIcon;
            }
        }
        if (AodNotificationPipeline.isSystemUiUsbNotification(sbn)) {
            Drawable nativeIcon = loadTintedSystemDrawable(context, color,
                    "stat_sys_data_usb",
                    "stat_notify_sdcard_usb");
            if (nativeIcon != null) {
                return nativeIcon;
            }
            return loadSystemNotificationGlyph(context, sbn);
        }
        String text = AodNotificationPipeline.systemNotificationText(sbn);
        if (AodNotificationPipeline.isSystemNetworkStatusNotification(sbn)
                || text.contains("network status")
                || text.contains("hotspot")
                || text.contains("tether")
                || text.contains("wi-fi sharing")
                || text.contains("wifi sharing")) {
            Drawable nativeIcon = loadTintedSystemDrawable(context, color, "stat_sys_tether_wifi");
            if (nativeIcon != null) {
                return nativeIcon;
            }
            return loadSystemNotificationGlyph(context, sbn);
        }
        if (AodNotificationPipeline.isSystemVpnNotification(sbn)) {
            Drawable nativeIcon = loadTintedPackageDrawable(context, color, "com.android.systemui",
                    "stat_sys_vpn_ic",
                    "ic_vpn_key");
            if (nativeIcon != null) {
                return nativeIcon;
            }
            nativeIcon = loadTintedSystemDrawable(context, color,
                    "vpn_connected",
                    "stat_sys_vpn_ic");
            if (nativeIcon != null) {
                return nativeIcon;
            }
        }
        if (AodNotificationPipeline.isSystemCastNotification(sbn)) {
            Drawable nativeIcon = loadTintedPackageDrawable(context, color, "com.android.systemui",
                    "stat_sys_cast",
                    "ic_cast_connected");
            if (nativeIcon != null) {
                return nativeIcon;
            }
            nativeIcon = loadTintedSystemDrawable(context, color,
                    "stat_sys_cast");
            if (nativeIcon != null) {
                return nativeIcon;
            }
        }
        if (text.contains("module update")) {
            return loadSystemNotificationGlyph(context, sbn);
        }
        return null;
    }

    static Drawable loadOosFlashlightIcon(Context context) {
        int color = resolveMaterialInfoColor(context);
        Drawable nativeIcon = loadTintedPackageDrawable(context, color, "com.android.systemui",
                "stat_sys_flashlight",
                "ic_qs_flashlight",
                "ic_qs_flashlight_enabled",
                "ic_flashlight",
                "ic_flashlight_on",
                "op_ic_flashlight",
                "op_ic_qs_flashlight");
        if (nativeIcon != null) {
            return nativeIcon;
        }
        nativeIcon = loadTintedPackageDrawable(context, color, MODULE_PACKAGE,
                "ic_aosp_qs_flashlight");
        if (nativeIcon != null) {
            return nativeIcon;
        }
        return new SystemNotificationGlyphDrawable(color,
                SystemNotificationGlyphDrawable.TYPE_FLASHLIGHT);
    }

    private static Drawable loadOosLiveAlertIcon(Context context, StatusBarNotification sbn,
            boolean smallIconUsable) {
        int color = resolveMaterialInfoColor(context);
        if (AodNotificationPipeline.isOosFlashlightLiveAlert(sbn)) {
            return loadOosFlashlightIcon(context);
        }
        if (AodNotificationPipeline.isOosDeskClockLiveAlert(sbn)) {
            Drawable nativeIcon = loadTintedSystemDrawable(context, color,
                    "stat_notify_alarm",
                    "stat_sys_alarm",
                    "ic_lock_idle_alarm",
                    "ic_dialog_time");
            if (nativeIcon != null) {
                return nativeIcon;
            }
            String clockPkg = sbn.getPackageName();
            nativeIcon = loadTintedPackageDrawable(context, color, clockPkg,
                    "stat_notify_alarm",
                    "stat_notify_timer",
                    "ic_stat_timer",
                    "ic_stat_alarm",
                    "ic_timer",
                    "ic_stopwatch",
                    "ic_alarm",
                    "ic_clock");
            if (nativeIcon != null) {
                return nativeIcon;
            }
            return new SystemNotificationGlyphDrawable(color,
                    SystemNotificationGlyphDrawable.TYPE_TIMER);
        }
        if (!smallIconUsable && AodNotificationPipeline.isOosScreenRecorderLiveAlert(sbn)) {
            Drawable nativeIcon = loadTintedPackageDrawable(context, color, "com.android.systemui",
                    "ic_screenrecord",
                    "stat_sys_screen_record");
            if (nativeIcon != null) {
                return nativeIcon;
            }
        }
        if (!smallIconUsable && AodNotificationPipeline.isOosSoundRecorderLiveAlert(sbn)) {
            Drawable nativeIcon = loadTintedSystemDrawable(context, color,
                    "ic_btn_speak_now",
                    "stat_notify_call_mute");
            if (nativeIcon != null) {
                return nativeIcon;
            }
        }
        if (!smallIconUsable && AodNotificationPipeline.isOosInCallLiveAlert(sbn)) {
            Drawable nativeIcon = loadTintedSystemDrawable(context, color,
                    "stat_sys_phone_call");
            if (nativeIcon != null) {
                return nativeIcon;
            }
        }
        return null;
    }

    private void noteMediaContentActivity(String packageName, String source) {
        if (TextUtils.isEmpty(packageName)) {
            return;
        }
        clearExpiredInactiveMediaPackage(packageName, source);
        for (MediaController controller : mediaControllers) {
            if (controller == null || !TextUtils.equals(packageName, controller.getPackageName())) {
                continue;
            }
            PlaybackState state = safePlaybackState(controller);
            if (isPlayingPlaybackState(state)) {
                clearInactiveMediaTracking(controller, source + "#playing");
            } else {
                restartInactiveMediaTracking(controller, state, source);
            }
        }
    }

    private void restartInactiveMediaTracking(MediaController controller, PlaybackState state, String source) {
        String key = mediaControllerKey(controller);
        if (TextUtils.isEmpty(key)) {
            return;
        }
        clearInactiveMediaTimeout(key);
        Long existing = inactiveMediaStartedAt.get(key);
        long startedAt = existing != null && existing > 0L
                ? existing
                : SystemClock.elapsedRealtime();
        Long previous = inactiveMediaStartedAt.put(key, startedAt);
        PixelAodLog.log("AOD media content activity pkg=" + controller.getPackageName()
                + " key=" + key
                + " source=" + source
                + " state=" + playbackStateName(state)
                + " previousInactiveAt=" + previous
                + " startedAt=" + startedAt
                + " preserved=" + (existing != null && existing > 0L)
                + " trace=" + currentAodTraceId());
        scheduleInactiveMediaTimeoutCheck(controller, key);
    }

    private void notePlaybackState(MediaController controller, PlaybackState state) {
        if (controller == null) {
            return;
        }
        if (isPlayingPlaybackState(state)) {
            clearExpiredInactiveMediaPackage(controller.getPackageName(), "media-playing");
            clearInactiveMediaTracking(controller, "media-playing");
            return;
        }
        if (isPausedPlaybackState(state) || isNonePlaybackState(state) || state == null) {
            noteInactiveMediaState(controller, state,
                    isPausedPlaybackState(state) ? "paused" : "idle");
            return;
        }
        if (isStoppedPlaybackState(state)) {
            clearInactiveMediaTracking(controller, "media-stopped");
        }
    }

    private void noteInactiveMediaState(MediaController controller, PlaybackState state, String reason) {
        String key = mediaControllerKey(controller);
        if (TextUtils.isEmpty(key)) {
            return;
        }
        Long existing = inactiveMediaStartedAt.get(key);
        long stateStartedAt = inactiveMediaStartFromState(state);
        long startedAt = existing != null && existing > 0L ? existing : stateStartedAt;
        if (startedAt <= 0L) {
            startedAt = existing != null ? existing : SystemClock.elapsedRealtime();
        }
        Long previous = inactiveMediaStartedAt.put(key, startedAt);
        long age = SystemClock.elapsedRealtime() - startedAt;
        PixelAodLog.log("AOD media inactive state pkg=" + controller.getPackageName()
                + " key=" + key
                + " reason=" + reason
                + " state=" + playbackStateName(state)
                + " stateStartedAt=" + stateStartedAt
                + " startedAt=" + startedAt
                + " previous=" + previous
                + " preserved=" + (existing != null && existing > 0L)
                + " ageMs=" + age
                + " trace=" + currentAodTraceId());
        scheduleInactiveMediaTimeoutCheck(controller, key);
    }

    private boolean isInactiveMediaWithinTimeout(MediaController controller, PlaybackState state,
            String reason) {
        if (controller == null) {
            return false;
        }
        String key = mediaControllerKey(controller);
        if (TextUtils.isEmpty(key)) {
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        Long startedAt = inactiveMediaStartedAt.get(key);
        if (startedAt == null) {
            long stateStart = inactiveMediaStartFromState(state);
            startedAt = stateStart > 0L ? stateStart : now;
            inactiveMediaStartedAt.put(key, startedAt);
            scheduleInactiveMediaTimeoutCheck(controller, key);
        }
        long age = now - startedAt;
        boolean within = InactiveMediaTimeoutPolicy.isWithinTimeout(
                startedAt, now, PAUSED_MEDIA_TIMEOUT_MILLIS);
        PixelAodLog.log("AOD media inactive keep pkg=" + controller.getPackageName()
                + " key=" + key
                + " reason=" + reason
                + " state=" + playbackStateName(state)
                + " within=" + within
                + " ageMs=" + age
                + " timeoutMs=" + PAUSED_MEDIA_TIMEOUT_MILLIS
                + " trace=" + currentAodTraceId());
        if (!within) {
            clearInactiveMediaTimeout(key);
            markExpiredInactiveMediaPackage(controller.getPackageName(), "timeout");
            PixelAodLog.log("AOD media inactive expired pkg=" + controller.getPackageName()
                    + " key=" + key
                    + " reason=" + reason
                    + " state=" + playbackStateName(state)
                    + " ageMs=" + age
                    + " timeoutMs=" + PAUSED_MEDIA_TIMEOUT_MILLIS
                    + " trace=" + currentAodTraceId());
        }
        return within;
    }

    private long inactiveMediaStartFromState(PlaybackState state) {
        if (state == null) {
            return 0L;
        }
        try {
            long updatedAt = state.getLastPositionUpdateTime();
            if (updatedAt > 0L) {
                return updatedAt;
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    private void scheduleInactiveMediaTimeoutCheck(MediaController controller, String key) {
        if (controller == null || TextUtils.isEmpty(key)) {
            return;
        }
        Long startedAt = inactiveMediaStartedAt.get(key);
        if (startedAt == null) {
            return;
        }
        clearInactiveMediaTimeout(key);
        long now = SystemClock.elapsedRealtime();
        long triggerAt = InactiveMediaTimeoutPolicy.deadline(
                startedAt, PAUSED_MEDIA_TIMEOUT_MILLIS);
        long delay = InactiveMediaTimeoutPolicy.remainingDelay(
                startedAt, now, PAUSED_MEDIA_TIMEOUT_MILLIS);
        if (delay <= 0L) {
            mainHandler().post(() -> expireInactiveMedia(controller, key, "media-inactive-timeout"));
            return;
        }
        Runnable timeoutRunnable = () -> expireInactiveMedia(controller, key, "media-inactive-timeout");
        inactiveMediaTimeoutRunnables.put(key, timeoutRunnable);
        // Keep the Handler callback as an awake-process fast path, but it is not the deadline
        // authority: Handler delays use uptimeMillis and therefore stop advancing in deep sleep.
        mainHandler().postDelayed(timeoutRunnable,
                delay + INACTIVE_MEDIA_TIMEOUT_ALARM_GRACE_MILLIS);
        scheduleInactiveMediaAlarm(key, triggerAt + INACTIVE_MEDIA_TIMEOUT_ALARM_GRACE_MILLIS);
        PixelAodLog.log("scheduled AOD media inactive timeout pkg=" + controller.getPackageName()
                + " key=" + key
                + " delayMs=" + delay
                + " triggerElapsedMs=" + triggerAt
                + " trace=" + currentAodTraceId());
    }

    private void scheduleInactiveMediaAlarm(String key, long triggerElapsedRealtime) {
        Context context = getContext();
        if (context == null || TextUtils.isEmpty(key)) {
            return;
        }
        ensureInactiveMediaTimeoutReceiver(context);
        PendingIntent alarmIntent = inactiveMediaTimeoutAlarmIntent(key, true);
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null || alarmIntent == null) {
            return;
        }
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerElapsedRealtime, alarmIntent);
        } catch (SecurityException exactDenied) {
            // SystemUI normally owns USE_EXACT_ALARM. Keep a Doze-capable fallback if a ROM
            // changes that grant rather than silently reverting to Handler/uptime semantics.
            try {
                alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerElapsedRealtime, alarmIntent);
                PixelAodLog.log("AOD media inactive exact alarm denied; using allow-while-idle fallback",
                        exactDenied);
            } catch (Throwable fallbackFailure) {
                PixelAodLog.log("failed to schedule AOD media inactive alarm", fallbackFailure);
            }
        } catch (Throwable t) {
            PixelAodLog.log("failed to schedule AOD media inactive alarm", t);
        }
    }

    // Below API 33, require a privileged sender instead of an unavailable NOT_EXPORTED flag.
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    private static void ensureInactiveMediaTimeoutReceiver(Context context) {
        if (context == null) {
            return;
        }
        synchronized (INACTIVE_MEDIA_TIMEOUT_RECEIVER_LOCK) {
            if (inactiveMediaTimeoutReceiverRegistered) {
                return;
            }
            Context receiverContext = context.getApplicationContext();
            if (receiverContext == null) {
                receiverContext = context;
            }
            IntentFilter filter = new IntentFilter(ACTION_INACTIVE_MEDIA_TIMEOUT);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    receiverContext.registerReceiver(INACTIVE_MEDIA_TIMEOUT_RECEIVER, filter,
                            Context.RECEIVER_NOT_EXPORTED);
                } else {
                    receiverContext.registerReceiver(INACTIVE_MEDIA_TIMEOUT_RECEIVER, filter,
                            android.Manifest.permission.DUMP, null);
                }
                inactiveMediaTimeoutReceiverRegistered = true;
            } catch (Throwable t) {
                PixelAodLog.log("failed to register AOD media inactive alarm receiver", t);
            }
        }
    }

    private PendingIntent inactiveMediaTimeoutAlarmIntent(String key, boolean create) {
        Context context = getContext();
        if (context == null || TextUtils.isEmpty(key)) {
            return null;
        }
        int keyHash = key.hashCode();
        int requestCode = 31 * inactiveMediaAlarmInstanceId + keyHash;
        Intent intent = new Intent(ACTION_INACTIVE_MEDIA_TIMEOUT)
                .setPackage(context.getPackageName())
                .setData(Uri.parse("pixelaod://inactive-media-timeout/"
                        + Integer.toHexString(inactiveMediaAlarmInstanceId) + "/"
                        + Integer.toHexString(keyHash)));
        int flags = PendingIntent.FLAG_IMMUTABLE
                | (create ? PendingIntent.FLAG_UPDATE_CURRENT : PendingIntent.FLAG_NO_CREATE);
        return PendingIntent.getBroadcast(context, requestCode, intent, flags);
    }

    private void expireInactiveMedia(MediaController controller, String key, String source) {
        inactiveMediaTimeoutRunnables.remove(key);
        PlaybackState state = null;
        try {
            state = controller.getPlaybackState();
        } catch (Throwable ignored) {
        }
        if (isPlayingPlaybackState(state)) {
            clearInactiveMediaTracking(controller, source + "#playing");
            return;
        }
        if (controller != null) {
            markExpiredInactiveMediaPackage(controller.getPackageName(), source);
        }
        PixelAodLog.log("expired AOD inactive media pkg="
                + (controller != null ? controller.getPackageName() : "")
                + " key=" + key
                + " source=" + source
                + " state=" + playbackStateName(state)
                + " trace=" + currentAodTraceId());
        updateMediaLine(source);
        requestAodFrameRefresh(source);
    }

    private boolean isExpiredInactiveMediaPackage(String packageName) {
        return isExpiredInactiveMediaPackageForAnyInstance(packageName);
    }

    private static boolean isExpiredInactiveMediaPackageForAnyInstance(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        synchronized (PixelAodClockView.class) {
            return expiredInactiveMediaPackages.contains(packageName);
        }
    }

    private void markExpiredInactiveMediaPackage(String packageName, String source) {
        if (TextUtils.isEmpty(packageName)) {
            return;
        }
        boolean changed;
        synchronized (PixelAodClockView.class) {
            changed = expiredInactiveMediaPackages.add(packageName);
        }
        if (changed) {
            PixelAodLog.log("marked AOD inactive media package expired pkg=" + packageName
                    + " source=" + source
                    + " trace=" + currentAodTraceId());
        }
    }

    private static void clearExpiredInactiveMediaPackage(String packageName, String source) {
        if (TextUtils.isEmpty(packageName)) {
            return;
        }
        boolean changed;
        synchronized (PixelAodClockView.class) {
            changed = expiredInactiveMediaPackages.remove(packageName);
        }
        if (changed) {
            PixelAodLog.log("cleared AOD inactive media package expiry pkg=" + packageName
                    + " source=" + source
                    + " trace=" + currentAodTraceId());
        }
    }

    private void clearInactiveMediaTracking(MediaController controller, String source) {
        String key = mediaControllerKey(controller);
        if (TextUtils.isEmpty(key)) {
            return;
        }
        clearInactiveMediaTimeout(key);
        inactiveMediaStartedAt.remove(key);
        PixelAodLog.log("cleared AOD media inactive tracking pkg=" + controller.getPackageName()
                + " key=" + key
                + " source=" + source
                + " trace=" + currentAodTraceId());
    }

    private void clearInactiveMediaTimeout(String key) {
        Runnable pendingTimeout = inactiveMediaTimeoutRunnables.remove(key);
        if (pendingTimeout != null) {
            mainHandler().removeCallbacks(pendingTimeout);
        }
        PendingIntent alarmIntent = inactiveMediaTimeoutAlarmIntent(key, false);
        if (alarmIntent != null) {
            try {
                AlarmManager alarmManager = (AlarmManager) getContext()
                        .getSystemService(Context.ALARM_SERVICE);
                if (alarmManager != null) {
                    alarmManager.cancel(alarmIntent);
                }
                alarmIntent.cancel();
            } catch (Throwable t) {
                PixelAodLog.log("failed to cancel AOD media inactive alarm", t);
            }
        }
    }

    private static String mediaControllerKey(MediaController controller) {
        if (controller == null) {
            return "";
        }
        try {
            return controller.getPackageName() + "|" + controller.getSessionToken();
        } catch (Throwable ignored) {
            return controller.getPackageName();
        }
    }

    private static String playbackStateName(PlaybackState state) {
        if (state == null) {
            return "null";
        }
        return state.getState() + "@" + state.getLastPositionUpdateTime();
    }

    private static Drawable loadSystemNotificationGlyph(Context context, StatusBarNotification sbn) {
        int color = resolveMaterialInfoColor(context);
        if (AodNotificationPipeline.isSystemUiUsbNotification(sbn)) {
            return new UsbNotificationDrawable(color,
                    AodNotificationPipeline.isSystemUiUsbDebugNotification(sbn));
        }
        String text = AodNotificationPipeline.systemNotificationText(sbn);
        if (text.contains("module update")) {
            return new SystemNotificationGlyphDrawable(color, SystemNotificationGlyphDrawable.TYPE_CHECK);
        }
        if (AodNotificationPipeline.isSystemNetworkStatusNotification(sbn)
                || text.contains("network status")
                || text.contains("hotspot")
                || text.contains("tether")
                || text.contains("wi-fi sharing")
                || text.contains("wifi sharing")) {
            return new SystemNotificationGlyphDrawable(color, SystemNotificationGlyphDrawable.TYPE_NETWORK);
        }
        return null;
    }

    private static Drawable loadTintedSystemDrawable(Context context, int color, String... names) {
        Drawable drawable = loadSystemDrawableByName(context, names);
        if (drawable == null) {
            return null;
        }
        Drawable result = drawable.mutate();
        result.setTint(color);
        result.setTintMode(PorterDuff.Mode.SRC_IN);
        return result;
    }

    private static Drawable loadTintedPackageDrawable(Context context, int color,
            String resourcePackage, String... names) {
        Drawable drawable = loadPackageDrawableByName(context, resourcePackage, names);
        if (drawable == null) {
            return null;
        }
        Drawable result = drawable.mutate();
        result.setTint(color);
        result.setTintMode(PorterDuff.Mode.SRC_IN);
        return result;
    }

    private static Drawable loadPackageDrawableByName(Context context, String resourcePackage,
            String... names) {
        if (context == null || TextUtils.isEmpty(resourcePackage)
                || names == null || names.length == 0) {
            return null;
        }
        try {
            Context packageContext = context.createPackageContext(
                    resourcePackage, Context.CONTEXT_IGNORE_SECURITY);
            Resources resources = packageContext.getResources();
            for (String name : names) {
                if (TextUtils.isEmpty(name)) {
                    continue;
                }
                try {
                    int resId = resources.getIdentifier(name, "drawable", resourcePackage);
                    if (resId == 0) {
                        continue;
                    }
                    Drawable drawable = resources.getDrawable(resId, packageContext.getTheme());
                    if (drawable != null) {
                        String logKey = resourcePackage + ":" + name;
                        synchronized (loggedNativeSystemDrawableNames) {
                            if (loggedNativeSystemDrawableNames.add(logKey)) {
                                PixelAodLog.log("loaded native package drawable package="
                                        + resourcePackage + " name=" + name
                                        + " resId=" + resId);
                            }
                        }
                        return drawable;
                    }
                } catch (Throwable t) {
                    String logKey = "fail:" + resourcePackage + ":" + name;
                    synchronized (loggedNativeSystemDrawableNames) {
                        if (loggedNativeSystemDrawableNames.add(logKey)) {
                            PixelAodLog.log("failed to load native package drawable package="
                                    + resourcePackage + " name=" + name, t);
                        }
                    }
                }
            }
        } catch (Throwable t) {
            String logKey = "fail:" + resourcePackage;
            synchronized (loggedNativeSystemDrawableNames) {
                if (loggedNativeSystemDrawableNames.add(logKey)) {
                    PixelAodLog.log("failed to load native package drawable package="
                            + resourcePackage, t);
                }
            }
        }
        return null;
    }

    private static Drawable loadSystemDrawableByName(Context context, String... names) {
        if (context == null || names == null || names.length == 0) {
            return null;
        }
        Resources resources = Resources.getSystem();
        for (String name : names) {
            if (TextUtils.isEmpty(name)) {
                continue;
            }
            try {
                int resId = resources.getIdentifier(name, "drawable", "android");
                if (resId == 0) {
                    continue;
                }
                Drawable drawable = resources.getDrawable(resId, context.getTheme());
                if (drawable != null) {
                    synchronized (loggedNativeSystemDrawableNames) {
                        if (loggedNativeSystemDrawableNames.add(name)) {
                            PixelAodLog.log("loaded native AOSP drawable name=" + name
                                    + " resId=" + resId);
                        }
                    }
                    return drawable;
                }
            } catch (Throwable t) {
                synchronized (loggedNativeSystemDrawableNames) {
                    if (loggedNativeSystemDrawableNames.add("fail:" + name)) {
                        PixelAodLog.log("failed to load native AOSP drawable name=" + name, t);
                    }
                }
            }
        }
        return null;
    }

    private static Drawable loadIconDrawable(Context context, String packageName, Icon icon) {
        Drawable drawable = null;
        try {
            Context packageContext = context.createPackageContext(
                    packageName, Context.CONTEXT_IGNORE_SECURITY);
            drawable = icon.loadDrawable(packageContext);
        } catch (Throwable ignored) {
            // Some icons already carry their resource package; load them through SystemUI.
        }
        if (drawable == null) {
            try {
                drawable = icon.loadDrawable(context);
            } catch (Throwable ignored) {
                return null;
            }
        }
        return drawable;
    }

    private static boolean looksLikeTinyForeground(Drawable drawable) {
        Bitmap bitmap = null;
        Rect originalBounds = drawable != null ? new Rect(drawable.getBounds()) : null;
        try {
            bitmap = Bitmap.createBitmap(ICON_MASK_SAMPLE_SIZE, ICON_MASK_SAMPLE_SIZE,
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, ICON_MASK_SAMPLE_SIZE, ICON_MASK_SAMPLE_SIZE);
            drawable.draw(canvas);
            int[] pixels = readIconMaskPixels(bitmap);
            int opaque = 0;
            int size = ICON_MASK_SAMPLE_SIZE;
            int count = size * size;
            for (int index = 0; index < count; index++) {
                if (Color.alpha(pixels[index]) > 32) {
                    opaque++;
                }
            }
            return opaque / (float) count < 0.16f;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (originalBounds != null) {
                drawable.setBounds(originalBounds);
            }
            if (bitmap != null) {
                bitmap.recycle();
            }
        }
    }

    private static boolean looksMonochromeDrawable(Drawable drawable) {
        if (drawable == null) {
            return false;
        }
        Rect originalBounds = new Rect(drawable.getBounds());
        try {
            int size = 24;
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, size, size);
            drawable.draw(canvas);
            int[] pixels = new int[size * size];
            bitmap.getPixels(pixels, 0, size, 0, 0, size, size);
            bitmap.recycle();
            return ExternalStatusBarIconCache.isMonochromePixels(pixels);
        } catch (Throwable ignored) {
            return false;
        } finally {
            drawable.setBounds(originalBounds);
        }
    }

    private static boolean looksLikeFilledNotificationMask(Drawable drawable) {
        Bitmap bitmap = null;
        Rect originalBounds = drawable != null ? new Rect(drawable.getBounds()) : null;
        try {
            bitmap = Bitmap.createBitmap(ICON_MASK_SAMPLE_SIZE, ICON_MASK_SAMPLE_SIZE,
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, ICON_MASK_SAMPLE_SIZE, ICON_MASK_SAMPLE_SIZE);
            drawable.draw(canvas);
            int[] pixels = readIconMaskPixels(bitmap);
            int opaque = 0;
            int edgeOpaque = 0;
            int cornerOpaque = 0;
            int size = ICON_MASK_SAMPLE_SIZE;
            int corner = Math.max(4, size / 6);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int alpha = Color.alpha(pixels[y * size + x]);
                    if (alpha <= 32) {
                        continue;
                    }
                    opaque++;
                    if (x == 0 || y == 0 || x == size - 1 || y == size - 1) {
                        edgeOpaque++;
                    }
                    boolean inHorizontalCorner = x < corner || x >= size - corner;
                    boolean inVerticalCorner = y < corner || y >= size - corner;
                    if (inHorizontalCorner && inVerticalCorner) {
                        cornerOpaque++;
                    }
                }
            }
            float area = opaque / (float) (size * size);
            float edge = edgeOpaque / (float) (size * 4 - 4);
            float cornerArea = cornerOpaque / (float) (corner * corner * 4);
            return area > 0.68f || edge > 0.55f || cornerArea > 0.72f;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (originalBounds != null) {
                drawable.setBounds(originalBounds);
            }
            if (bitmap != null) {
                bitmap.recycle();
            }
        }
    }

    private static boolean looksLikeFilledMonochromeMask(Drawable drawable) {
        Bitmap bitmap = null;
        Rect originalBounds = drawable != null ? new Rect(drawable.getBounds()) : null;
        try {
            bitmap = Bitmap.createBitmap(ICON_MASK_SAMPLE_SIZE, ICON_MASK_SAMPLE_SIZE,
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, ICON_MASK_SAMPLE_SIZE, ICON_MASK_SAMPLE_SIZE);
            drawable.draw(canvas);
            int[] pixels = readIconMaskPixels(bitmap);
            int opaque = 0;
            int edgeOpaque = 0;
            int cornerOpaque = 0;
            int transitions = 0;
            int size = ICON_MASK_SAMPLE_SIZE;
            int corner = Math.max(4, size / 6);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    boolean alpha = Color.alpha(pixels[y * size + x]) > 32;
                    if (!alpha) {
                        continue;
                    }
                    opaque++;
                    if (x == 0 || y == 0 || x == size - 1 || y == size - 1) {
                        edgeOpaque++;
                    }
                    boolean inHorizontalCorner = x < corner || x >= size - corner;
                    boolean inVerticalCorner = y < corner || y >= size - corner;
                    if (inHorizontalCorner && inVerticalCorner) {
                        cornerOpaque++;
                    }
                }
            }
            for (int y = 0; y < size; y++) {
                int row = y * size;
                for (int x = 1; x < size; x++) {
                    if ((Color.alpha(pixels[row + x]) > 32)
                            != (Color.alpha(pixels[row + x - 1]) > 32)) {
                        transitions++;
                    }
                }
            }
            for (int y = 1; y < size; y++) {
                int row = y * size;
                int previousRow = (y - 1) * size;
                for (int x = 0; x < size; x++) {
                    if ((Color.alpha(pixels[row + x]) > 32)
                            != (Color.alpha(pixels[previousRow + x]) > 32)) {
                        transitions++;
                    }
                }
            }
            float area = opaque / (float) (size * size);
            float edge = edgeOpaque / (float) (size * 4 - 4);
            float cornerArea = cornerOpaque / (float) (corner * corner * 4);
            float transitionRate = transitions / (float) (size * size);
            return (area > 0.72f && transitionRate < 0.09f)
                    || edge > 0.58f
                    || cornerArea > 0.76f;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (originalBounds != null) {
                drawable.setBounds(originalBounds);
            }
            if (bitmap != null) {
                bitmap.recycle();
            }
        }
    }

    private static String mediaCandidatesSignatureLocked() {
        return AodNotificationPipeline.mediaCandidatesSignature(mediaNotificationCache.values());
    }

    private static ArrayList<String> mediaNotificationPackagesLocked() {
        ArrayList<String> packages = new ArrayList<>();
        for (StatusBarNotification sbn : mediaNotificationCache.values()) {
            if (sbn == null || TextUtils.isEmpty(sbn.getPackageName())
                    || packages.contains(sbn.getPackageName())) {
                continue;
            }
            packages.add(sbn.getPackageName());
        }
        return packages;
    }

    private static String expiredInactiveMediaPackageSignature() {
        synchronized (PixelAodClockView.class) {
            if (expiredInactiveMediaPackages.isEmpty()) {
                return "";
            }
            ArrayList<String> packages = new ArrayList<>(expiredInactiveMediaPackages);
            Collections.sort(packages);
            return TextUtils.join("|", packages);
        }
    }

    private static void logNotificationIconChoice(String packageName, String mode) {
        PixelAodLog.log("AOD notification icon choice pkg=" + packageName
                + " mode=" + mode
                + " trace=" + currentAodTraceId());
    }

    private static void logMediaIconChoice(String packageName, String mode) {
        PixelAodLog.log("AOD media icon choice pkg=" + packageName
                + " mode=" + mode
                + " trace=" + currentAodTraceId());
    }

    private static void logRejectedMediaIcon(String packageName, String reason) {
        PixelAodLog.log("rejected AOD media monochrome icon pkg=" + packageName
                + " reason=" + reason
                + " trace=" + currentAodTraceId());
    }

    private static void logMediaNotificationCache(String action, String source, int count) {
        PixelAodLog.log("AOD media notification cache " + action
                + " source=" + source + " count=" + count
                + " trace=" + currentAodTraceId());
    }

    private static void logMediaNotificationCache(String action, String source, int count,
            String packageName, boolean contentChanged, String mediaText) {
        PixelAodLog.log("AOD media notification cache " + action
                + " source=" + source
                + " count=" + count
                + " pkg=" + packageName
                + " contentChanged=" + contentChanged
                + " text=" + describeMediaTextForLog(mediaText)
                + " trace=" + currentAodTraceId());
    }

    private static void refreshMediaLines() {
        mainHandler().post(() -> {
            for (PixelAodClockView view : INSTANCES) {
                if (view != null) {
                    view.updateMediaLine("refreshMediaLines");
                }
            }
        });
    }

    private static void refreshMediaLinesForMediaActivity(List<String> packages, String source) {
        mainHandler().post(() -> {
            for (PixelAodClockView view : INSTANCES) {
                if (view == null) {
                    continue;
                }
                if (packages != null) {
                    for (String packageName : packages) {
                        view.noteMediaContentActivity(packageName, source);
                    }
                }
                view.updateMediaLine(source);
            }
        });
    }

    private void applyMaterialColors() {
        int clockColor = resolveMaterialClockColor(getContext());
        int infoColor = resolveMaterialInfoColor(getContext());
        clockView.setTextColor(clockColor);
        dateView.setTextColor(clockColor);
        weatherView.setTextColor(clockColor);
        calendarView.setTextColor(infoColor);
        applyCalendarIcon(infoColor);
        syncNotificationOverflowStyle(notificationOverflowView, dateView, notificationIconRow);
        int mediaColor = Color.rgb(PixelAodVisualStyle.MEDIA_EMPHASIS_COLOR_RED,
                PixelAodVisualStyle.MEDIA_EMPHASIS_COLOR_GREEN,
                PixelAodVisualStyle.MEDIA_EMPHASIS_COLOR_BLUE);
        mediaIconView.setColorFilter(mediaColor, PorterDuff.Mode.SRC_IN);
        mediaView.setTextColor(mediaColor);
        mediaArtistView.setTextColor(mediaColor);
        batteryView.setTextColor(Color.WHITE);
        chargeBoltView.setTint(Color.WHITE);
        applyWeatherLeadingIcon(weatherView, currentFreshWeather(getContext()), clockColor);
    }

    private void refreshCalendarIconFromSettings() {
        applyCalendarIcon(resolveMaterialInfoColor(getContext()));
    }

    static boolean shouldApplyBreezyContextualSnapshot(Intent intent) {
        if (intent == null) {
            return false;
        }
        return shouldApplyBreezyContextualSnapshot(
                intent.hasExtra(BreezyWeatherRelayReceiver.EXTRA_SNAPSHOT_AVAILABLE)
                        && intent.getBooleanExtra(
                        BreezyWeatherRelayReceiver.EXTRA_SNAPSHOT_AVAILABLE, false),
                intent.getBooleanExtra(BreezyWeatherRelayReceiver.EXTRA_SNAPSHOT_SYNCED, false));
    }

    static boolean shouldApplyBreezyContextualSnapshot(boolean snapshotAvailable,
            boolean snapshotSynced) {
        // New broadcasts use availability; older successful broadcasts only had synced.
        return snapshotAvailable || snapshotSynced;
    }

    private void restoreCalendarIconForContextual(int infoColor, int textSizeDp) {
        usingCalendarApplicationIcon = ContextualAtAGlanceCalendarIcon.usesApplicationIcon(
                getContext());
        calendarIconView.setImageDrawable(resolveCalendarIcon(getContext(), infoColor));
        updateCalendarRowStyle(textSizeDp);
    }

    private void applyCalendarIcon(int infoColor) {
        if (!"builtin_google_calendar".equals(appliedCalendarIconPackage)) {
            appliedCalendarIconPackage = "builtin_google_calendar";
            usingCalendarApplicationIcon = false;
            calendarIconView.setImageDrawable(resolveCalendarIcon(getContext(), infoColor));
            updateCalendarRowStyle(contextualTextSizeDp(
                    ContextualAtAGlancePresentation.current(calendarRow)));
        }
        calendarIconView.setColorFilter(infoColor, PorterDuff.Mode.SRC_IN);
    }

    /** Forecast stays at the compact auxiliary size while either clock size is active. */
    private int contextualTextSizeDp(ContextualAtAGlanceCard card) {
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT) {
            return PixelFlashlightSmartspacePolicy.textSizeDp(
                    card.hasSubtitle(), LARGE_INFO_TEXT_DP);
        }
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST) {
            return COMPACT_AUXILIARY_INFO_TEXT_DP;
        }
        return compactClock ? COMPACT_AUXILIARY_INFO_TEXT_DP : LARGE_INFO_TEXT_DP;
    }

    static int resolveMaterialClockColor(Context context) {
        // The media row is intentionally fixed to this accent. Do not let OOS wallpaper palette
        // replace only the clock color, or the two emphasized surfaces diverge on device.
        return CLOCK_COLOR;
    }

    static int resolveMaterialInfoColor(Context context) {
        int secondary = resolveWallpaperTextColor(context, "wallpaperTextColorSecondary", INFO_COLOR);
        int color = resolveDynamicPaletteLightAccent(context, secondary);
        return color;
    }

    private static int resolveDynamicPaletteLightAccent(Context context, int fallback) {
        if (context == null) {
            return fallback;
        }
        try {
            String overlay = Settings.Secure.getString(context.getContentResolver(),
                    THEME_CUSTOMIZATION_OVERLAY_PACKAGES);
            if (TextUtils.isEmpty(overlay)) {
                return fallback;
            }
            JSONObject object = new JSONObject(overlay);
            int sourceColor = parseThemeColor(object.optString(
                    "android.theme.customization.system_palette", null));
            if (sourceColor == 0) {
                sourceColor = parseThemeColor(object.optString(
                        "android.theme.customization.accent_color", null));
            }
            if (sourceColor == 0) {
                return fallback;
            }
            float[] hsv = new float[3];
            Color.colorToHSV(sourceColor, hsv);
            hsv[1] = Math.max(0.12f, Math.min(0.16f, hsv[1] * 0.25f));
            hsv[2] = 1f;
            return Color.HSVToColor(hsv);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static boolean mayBeColoredSystemUiUsbIcon(Drawable drawable) {
        Bitmap bitmap = null;
        Rect originalBounds = drawable != null ? new Rect(drawable.getBounds()) : null;
        try {
            bitmap = Bitmap.createBitmap(ICON_MASK_SAMPLE_SIZE, ICON_MASK_SAMPLE_SIZE,
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, ICON_MASK_SAMPLE_SIZE, ICON_MASK_SAMPLE_SIZE);
            drawable.draw(canvas);
            int[] pixels = readIconMaskPixels(bitmap);
            int firstColor = 0;
            int distinctColors = 0;
            int count = ICON_MASK_SAMPLE_SIZE * ICON_MASK_SAMPLE_SIZE;
            for (int index = 0; index < count; index++) {
                int pixel = pixels[index];
                if (Color.alpha(pixel) <= 48) {
                    continue;
                }
                int rgb = pixel & 0x00ffffff;
                if (firstColor == 0) {
                    firstColor = rgb;
                } else if (Math.abs(Color.red(rgb) - Color.red(firstColor)) > 10
                        || Math.abs(Color.green(rgb) - Color.green(firstColor)) > 10
                        || Math.abs(Color.blue(rgb) - Color.blue(firstColor)) > 10) {
                    distinctColors++;
                    if (distinctColors > 4) {
                        return true;
                    }
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (originalBounds != null) {
                drawable.setBounds(originalBounds);
            }
            if (bitmap != null) {
                bitmap.recycle();
            }
        }
    }

    private static int[] readIconMaskPixels(Bitmap bitmap) {
        int count = bitmap.getWidth() * bitmap.getHeight();
        int[] pixels = ICON_MASK_PIXEL_BUFFER.get();
        if (pixels == null || pixels.length < count) {
            pixels = new int[count];
            ICON_MASK_PIXEL_BUFFER.set(pixels);
        }
        bitmap.getPixels(pixels, 0, bitmap.getWidth(), 0, 0,
                bitmap.getWidth(), bitmap.getHeight());
        return pixels;
    }

    private static int parseThemeColor(String value) {
        if (TextUtils.isEmpty(value)) {
            return 0;
        }
        try {
            String hex = value.trim();
            if (hex.startsWith("#")) {
                hex = hex.substring(1);
            }
            if (hex.length() == 6) {
                return (int) (0xFF000000L | Long.parseLong(hex, 16));
            }
            if (hex.length() == 8) {
                return (int) Long.parseLong(hex, 16);
            }
        } catch (Throwable ignored) {
            // Invalid overlay value.
        }
        return 0;
    }

    private static int resolveWallpaperTextColor(Context context, String attrName, int fallback) {
        if (context == null) {
            return fallback;
        }
        try {
            int attrId = context.getResources().getIdentifier(
                    attrName, "attr", "com.android.systemui");
            if (attrId == 0) {
                attrId = context.getResources().getIdentifier(
                        attrName, "attr", context.getPackageName());
            }
            if (attrId != 0) {
                TypedValue value = new TypedValue();
                if (context.getTheme() != null
                        && context.getTheme().resolveAttribute(attrId, value, true)) {
                    if (value.resourceId != 0) {
                        return context.getColor(value.resourceId);
                    }
                    if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT
                            && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                        return value.data;
                    }
                }
            }
        } catch (Throwable ignored) {
            // Wallpaper text colors are provided by SystemUI and vary by OEM theme.
        }
        return fallback;
    }

    static TextView makeInfoLine(Context context, Typeface typeface, int weight,
            int textSizeDp, int gravity) {
        TextView textView = new TextView(context);
        textView.setTextColor(resolveMaterialInfoColor(context));
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, textSizeDp);
        textView.setTypeface(typeface);
        applySharedFontVariation(textView, weight);
        textView.setIncludeFontPadding(false);
        textView.setGravity(gravity);
        textView.setTextAlignment(View.TEXT_ALIGNMENT_TEXT_START);
        textView.setSingleLine(true);
        textView.setLetterSpacing(INFO_LETTER_SPACING);
        textView.setAlpha(INFO_ALPHA);
        return textView;
    }

    static void applySharedInfoText(TextView textView, Context context, CharSequence text) {
        if (textView == null) {
            return;
        }
        CharSequence normalizedText = text != null ? text : "";
        if (normalizedText.length() == 0) {
            textView.setText(normalizedText);
            return;
        }
        Paint referencePaint = new Paint(textView.getPaint());
        Typeface referenceTypeface = resolveClockTypeface(context,
                PixelAodVisualStyle.Lockscreen.INFO_WEIGHT);
        if (referenceTypeface != null) {
            referencePaint.setTypeface(referenceTypeface);
        }
        referencePaint.setTextScaleX(1f);
        referencePaint.setLetterSpacing(0f);
        SpannableString fixedText = new SpannableString(normalizedText);
        for (int index = 0; index < normalizedText.length(); index++) {
            char glyph = normalizedText.charAt(index);
            if (glyph == '\n') {
                continue;
            }
            boolean lineEnd = index + 1 >= normalizedText.length()
                    || normalizedText.charAt(index + 1) == '\n';
            float referenceAdvance = referencePaint.measureText(normalizedText, index, index + 1);
            float trackingPixels = ClockGlyphMetrics.infoTrackingPixels(
                    referencePaint.getTextSize(), lineEnd);
            // Do not centre information glyphs in their fixed cells: their changing variable-font
            // advance made date/weather ink wobble sideways during the weight handoff.
            fixedText.setSpan(new FixedAdvanceSpan(referenceAdvance, trackingPixels, lineEnd,
                            referencePaint.getTextSize(), false),
                    index, index + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        textView.setLetterSpacing(0f);
        textView.setText(fixedText, TextView.BufferType.SPANNABLE);
    }

    static int estimatedTextContentWidthPx(TextView textView) {
        if (textView == null) {
            return 0;
        }
        float width = measuredTextAdvancePx(textView);
        Drawable[] drawables = textView.getCompoundDrawablesRelative();
        for (Drawable drawable : drawables) {
            if (drawable != null) {
                width += drawable.getBounds().width() + textView.getCompoundDrawablePadding();
            }
        }
        width += textView.getTotalPaddingLeft() + textView.getTotalPaddingRight();
        return Math.max(0, Math.round(width));
    }

    /** Returns the active one-line advance, including FixedAdvanceSpan cells when present. */
    static float measuredTextAdvancePx(TextView textView) {
        if (textView == null) {
            return 0f;
        }
        return measuredTextContentWidthPx(textView, textView.getText());
    }

    private static float measuredTextContentWidthPx(TextView textView, CharSequence text) {
        if (text == null || text.length() == 0) {
            return 0f;
        }
        Paint paint = textView.getPaint();
        if (text instanceof Spanned
                && ((Spanned) text).getSpans(0, text.length(), FixedAdvanceSpan.class).length > 0) {
            return fixedAdvanceTextWidthPx((Spanned) text, paint);
        }
        return paint.measureText(text, 0, text.length());
    }

    private static float fixedAdvanceTextWidthPx(Spanned text, Paint paint) {
        float widestLine = 0f;
        float lineWidth = 0f;
        int index = 0;
        while (index < text.length()) {
            if (text.charAt(index) == '\n') {
                widestLine = Math.max(widestLine, lineWidth);
                lineWidth = 0f;
                index++;
                continue;
            }
            FixedAdvanceSpan[] spans = text.getSpans(index, index + 1,
                    FixedAdvanceSpan.class);
            FixedAdvanceSpan span = spans.length > 0 ? spans[0] : null;
            if (span == null) {
                lineWidth += paint.measureText(text, index, index + 1);
                index++;
                continue;
            }
            int spanStart = text.getSpanStart(span);
            int spanEnd = text.getSpanEnd(span);
            if (spanStart > index || spanEnd <= index) {
                lineWidth += paint.measureText(text, index, index + 1);
                index++;
                continue;
            }
            lineWidth += span.getSize(paint, text, spanStart, spanEnd, null);
            index = Math.max(index + 1, spanEnd);
        }
        return Math.max(widestLine, lineWidth);
    }

    private static Drawable getExternalWeatherIconDrawable(Context context, WeatherSnapshot weather) {
        if (weather == null) {
            return null;
        }
        return getExternalWeatherIconDrawable(context, weather.weatherCode,
                resolveIsNight(weather, System.currentTimeMillis()), true);
    }

    private static Drawable getExternalWeatherIconDrawable(Context context, int weatherCode,
            boolean isNight, boolean allowPlaceholderFallback) {
        if (context == null) {
            return null;
        }
        String packageName = PixelAodSettings.getString(context, PixelAodSettings.KEY_WEATHER_ICON_PACK, "");
        if (BuiltinGoogleWeatherIcons.isSelected(packageName)) {
            return BuiltinGoogleWeatherIcons.loadDrawable(context, weatherCode, isNight);
        }
        if (TextUtils.isEmpty(packageName)) {
            return null;
        }
        try {
            PackageManager pm = context.getPackageManager();
            android.content.res.Resources res = pm.getResourcesForApplication(packageName);

            String breezyName = getBreezyWeatherIconName(weatherCode, isNight);

            int xmlId = 0;
            try {
                android.content.pm.ApplicationInfo appInfo = pm.getApplicationInfo(packageName, PackageManager.GET_META_DATA);
                if (appInfo.metaData != null && appInfo.metaData.containsKey("org.breezyweather.DRAWABLE_FILTER")) {
                    xmlId = appInfo.metaData.getInt("org.breezyweather.DRAWABLE_FILTER", 0);
                }
            } catch (Exception e) {
                // Ignore
            }
            if (xmlId == 0) {
                xmlId = res.getIdentifier("drawable_filter", "xml", packageName);
            }

            if (xmlId != 0) {
                try (android.content.res.XmlResourceParser parser = res.getXml(xmlId)) {
                    int eventType = parser.getEventType();
                    String mappedName = null;
                    while (eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                        if (eventType == org.xmlpull.v1.XmlPullParser.START_TAG && "item".equals(parser.getName())) {
                            String name = parser.getAttributeValue(null, "name");
                            if (breezyName.equals(name)) {
                                mappedName = parser.getAttributeValue(null, "value");
                                break;
                            }
                        }
                        eventType = parser.next();
                    }
                    if (mappedName != null) {
                        int resId = res.getIdentifier(mappedName, "drawable", packageName);
                        if (resId != 0) {
                            return res.getDrawable(resId, null);
                        }
                    }
                } catch (Exception e) {
                    PixelAodLog.e("Failed to parse drawable_filter.xml", e);
                }
            }

            int directId = res.getIdentifier(breezyName, "drawable", packageName);
            if (directId != 0) {
                return res.getDrawable(directId, null);
            }

            int chronusCode = getChronusWeatherCode(weatherCode, isNight);
            String[] prefixes = {"weather_", "ic_weather_", "condition_", "outline_", "color_"};
            for (String prefix : prefixes) {
                int resId = res.getIdentifier(prefix + chronusCode, "drawable", packageName);
                if (resId != 0) {
                    return res.getDrawable(resId, null);
                }
            }

            if (allowPlaceholderFallback) {
                int fallbackId = res.getIdentifier("weather_na", "drawable", packageName);
                if (fallbackId == 0) {
                    fallbackId = res.getIdentifier("weather_0", "drawable", packageName);
                }
                if (fallbackId != 0) {
                    return res.getDrawable(fallbackId, null);
                }
            }

        } catch (Exception e) {
            PixelAodLog.e("Failed to load external weather icon from " + packageName, e);
        }
        return null;
    }

    /**
     * Determine day/night for a weather snapshot. Prefers Breezy Weather's
     * own sunrise/sunset boundaries when available; falls back to a simple
     * local hour check (6:00-18:00 = day) when the snapshot doesn't carry
     * sun-time data.
     */
    static boolean resolveIsNight(WeatherSnapshot weather, long nowMillis) {
        if (weather != null && weather.hasSunTimes()) {
            return weather.isNightAt(nowMillis);
        }
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(nowMillis);
        int hour = c.get(java.util.Calendar.HOUR_OF_DAY);
        return hour < 6 || hour >= 18;
    }

    private static String getBreezyWeatherIconName(int code, boolean isNight) {
        String suffix = isNight ? "_night" : "_day";
        if (code >= 200 && code < 300) return "weather_thunderstorm" + suffix;
        if (code >= 300 && code < 400) return "weather_rain" + suffix;
        if (code >= 500 && code < 600) {
            if (code == 511 || code == 512) return "weather_sleet" + suffix;
            return "weather_rain" + suffix;
        }
        if (code >= 600 && code < 700) {
            if (code == 611 || code == 612 || code == 615 || code == 616) return "weather_sleet" + suffix;
            return "weather_snow" + suffix;
        }
        if (code == 701 || code == 741) return "weather_fog" + suffix;
        if (code == 711 || code == 721 || code == 731 || code == 751 || code == 761 || code == 762) return "weather_haze" + suffix;
        if (code == 771 || code == 781) return "weather_wind" + suffix;
        if (code == 800) return "weather_clear" + suffix;
        if (code == 801 || code == 802) return "weather_partly_cloudy" + suffix;
        if (code == 803 || code == 804) return "weather_cloudy" + suffix;
        return "weather_cloudy" + suffix;
    }

    static String weatherIconNameForForecast(int code) {
        return getBreezyWeatherIconName(code, false);
    }

    private static int getChronusWeatherCode(int code, boolean isNight) {
        if (code >= 200 && code < 300) return 4;
        if (code >= 300 && code < 400) return 9;
        if (code >= 500 && code < 600) {
            if (code == 511) return 10;
            return 11;
        }
        if (code >= 600 && code < 700) {
            if (code == 611 || code == 612 || code == 615 || code == 616) return 18;
            return 16;
        }
        if (code == 701 || code == 741) return 20;
        if (code == 711) return 22;
        if (code == 721) return 21;
        if (code == 731 || code == 751 || code == 761 || code == 762) return 19;
        if (code == 771 || code == 781) return 24;
        if (code == 800) return isNight ? 31 : 32;
        if (code == 801 || code == 802) return isNight ? 29 : 30;
        if (code == 803 || code == 804) return 26;
        return 3200;
    }

    static void applyWeatherIcon(TextView textView, WeatherSnapshot weather, int color) {
        applyWeatherIcon(textView, weather, color, false);
    }

    static void applyWeatherLeadingIcon(TextView textView, WeatherSnapshot weather, int color) {
        applyWeatherIcon(textView, weather, color, true);
    }

    /** Resolves the current-weather artwork for hosts that own a dedicated ImageView icon slot. */
    static Drawable resolveWeatherIconDrawable(Context context, WeatherSnapshot weather,
            int fallbackColor) {
        if (weather == null || !weather.hasIcon()) {
            return null;
        }
        Drawable drawable = getExternalWeatherIconDrawable(context, weather);
        if (drawable == null) {
            return new WeatherIconDrawable(weather.weatherCode, fallbackColor);
        }
        Drawable.ConstantState state = drawable.getConstantState();
        if (state != null && context != null) {
            Drawable copy = state.newDrawable(context.getResources());
            if (copy != null) {
                return copy.mutate();
            }
        }
        return drawable.mutate();
    }

    private static void applyWeatherIcon(TextView textView, WeatherSnapshot weather, int color,
            boolean leading) {
        if (textView == null) {
            return;
        }
        if (weather == null || !weather.hasIcon()) {
            textView.setCompoundDrawablesRelative(null, null, null, null);
            textView.setCompoundDrawablePadding(0);
            return;
        }
        int size = dp(textView.getContext(), WEATHER_ICON_SIZE_DP);
        Drawable drawable = getExternalWeatherIconDrawable(textView.getContext(), weather);
        if (drawable == null) {
            drawable = new WeatherIconDrawable(weather.weatherCode, color);
        } else {
            // Unlink original to avoid mutating shared state across views
            drawable = drawable.mutate();
        }
        // External weather icon packs own their colour artwork.  Do not tint it to the clock
        // accent: a source-provided multicolour icon must remain multicolour on both surfaces.
        drawable.setBounds(0, 0, size, size);
        textView.setCompoundDrawablePadding(dp(textView.getContext(), WEATHER_ICON_PADDING_DP));
        textView.setCompoundDrawablesRelative(leading ? drawable : null, null,
                leading ? null : drawable, null);
    }

    static WeatherSnapshot currentFreshWeather() {
        return currentFreshWeather(appContext);
    }

    static WeatherSnapshot currentFreshWeather(Context context) {
        if (!PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_WEATHER, true)) {
            return WeatherSnapshot.empty();
        }
        String sourceMode = SystemWeatherProvider.normalizeSourceMode(
                PixelAodSettings.getString(context, PixelAodSettings.KEY_WEATHER_DATA_SOURCE,
                        PixelAodSettings.WEATHER_DATA_SOURCE_AUTO));
        long now = System.currentTimeMillis();
        WeatherSnapshot breezySnapshot;
        synchronized (PixelAodClockView.class) {
            breezySnapshot = breezyWeather;
        }
        WeatherSnapshot systemSnapshot = WeatherSnapshot.empty();
        if (!PixelAodSettings.WEATHER_DATA_SOURCE_BREEZY.equals(sourceMode)) {
            systemSnapshot = SystemWeatherProvider.getCachedOrRefresh(
                    context != null ? context : appContext,
                    PixelAodClockView::refreshAllOnMainThread);
        }
        WeatherSnapshot selected = SystemWeatherProvider.selectWeatherSnapshot(
                sourceMode, breezySnapshot, systemSnapshot, now);
        if (!PixelAodSettings.WEATHER_DATA_SOURCE_SYSTEM.equals(sourceMode)
                && (breezySnapshot == null || !breezySnapshot.isFresh(now))) {
            maybeRequestCachedBreezyWeather();
        }
        return selected;
    }

    private static void refreshAllOnMainThread() {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            ActiveClockRendererController.refreshAll("system-weather");
            PixelLockscreenClockView.refreshAll("system-weather");
        });
    }

    private static BreezyWeatherAlert currentFreshWeatherAlert(Context context) {
        if (!PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_WEATHER, true)
                || !PixelAodSettings.getBoolean(context,
                PixelAodSettings.KEY_WEATHER_ALERTS, false)) {
            return BreezyWeatherAlert.empty();
        }
        synchronized (PixelAodClockView.class) {
            return breezyWeatherAlert.isActive(System.currentTimeMillis())
                    ? breezyWeatherAlert : BreezyWeatherAlert.empty();
        }
    }

    private static void maybeRequestCachedBreezyWeather() {
        Context context = appContext;
        if (context == null) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (PixelAodClockView.class) {
            if (now - lastCachedWeatherRequestAt < 30_000L) {
                return;
            }
            lastCachedWeatherRequestAt = now;
        }
        requestCachedBreezyWeather(context);
    }

    static String formatDateWithWeather(Calendar calendar) {
        return PixelAodRenderModel.formatDateWithWeather(calendar, currentFreshWeather(appContext));
    }

    private void updateTime() {
        CalendarAtAGlanceClient.maybeRefresh(getContext(), "updateTime");
        WeatherSnapshot weather = currentFreshWeather(getContext());
        BatteryStatus batteryStatus = readBatteryStatus();
        PixelAodRenderModel model = PixelAodRenderModel.forAod(getContext(), compactClock,
                weather, batteryStatus.percentText, batteryStatus.charging);
        CharSequence previousClockText = clockView.getText();
        applySharedClockText(clockView, getContext(), model.clockText, compactClock);
        int infoColor = resolveMaterialInfoColor(getContext());
        int clockColor = resolveMaterialClockColor(getContext());
        applySharedInfoText(dateView, getContext(), model.dateText);
        applySharedInfoText(weatherView, getContext(), model.weatherText);
        weatherView.setVisibility(TextUtils.isEmpty(model.weatherText) ? View.GONE : View.VISIBLE);
        applyWeatherLeadingIcon(weatherView, model.weather, clockColor);
        weatherAlertRow.setVisibility(View.GONE);
        ContextualAtAGlanceSelector.Selection contextual = selectContextualCard(
                getContext(), getVisibility() == View.VISIBLE && isShown() && getAlpha() > 0.01f,
                true, false, "aod-update");
        int contextualTextSize = contextualTextSizeDp(contextual.card);
        if (contextual.card.kind == ContextualAtAGlanceCard.Kind.CALENDAR_EVENT) {
            restoreCalendarIconForContextual(infoColor, contextualTextSize);
        } else {
            usingCalendarApplicationIcon = false;
            updateCalendarRowStyle(contextualTextSize);
        }
        boolean contextualChanged = ContextualAtAGlancePresentation.apply(
                getContext(), calendarRow, calendarIconView, calendarView, contextual.card,
                infoColor, clockColor,
                contextualTextSize,
                contextualInfoWeight(contextual.card,
                        currentInfoWeight > 0 ? currentInfoWeight : INFO_AOD_WEIGHT), "aod-update");
        updateInfoStackLayout(contextualChanged);
        if (contextualChanged) {
            FrameLayout.LayoutParams notificationParams =
                    (FrameLayout.LayoutParams) notificationIconRow.getLayoutParams();
            PixelAodLog.log("updated contextual slot visibility=" + contextual.card.isVisible()
                    + " kind=" + contextual.card.kind
                    + " notificationTopPx=" + notificationParams.topMargin
                    + " compact=" + compactClock
                    + " trace=" + currentAodTraceId());
        }
        batteryView.setText(model.batteryText);
        chargeBoltView.setVisibility(model.batteryCharging ? View.VISIBLE : View.GONE);
        batteryRow.setVisibility(TextUtils.isEmpty(model.batteryText) ? View.GONE : View.VISIBLE);
        applyBurnInTranslation();
        PixelAodLog.log("AOD time update trace=" + currentAodTraceId()
                + " text=" + model.clockText.replace('\n', '/')
                + " previous=" + String.valueOf(previousClockText).replace('\n', '/')
                + " changed=" + !TextUtils.equals(previousClockText, model.clockText)
                + " visibility=" + getVisibility()
                + " shown=" + isShown()
                + " state={" + describeAodState(getContext()) + "}");
        requestAodFrameRefresh("updateTime");
    }

    private void requestAodFrameRefresh(String source) {
        try {
            long requestedAt = android.os.SystemClock.uptimeMillis();
            if (!aodFrameRefreshGate.request(requestedAt)) {
                return;
            }
            // ClockPlugin#render is already inside OOS's AOD draw path.  Calling requestLayout()
            // on the host and every child here re-enters performAodUpdate(), which calls render
            // again and produces a self-sustaining refresh loop.  Content setters have already
            // requested their own layouts; one coalesced local invalidation is sufficient.
            postOnAnimation(() -> {
                aodFrameRefreshGate.markFrameDispatched(
                        android.os.SystemClock.uptimeMillis());
                if (!isAttachedToWindow()) {
                    return;
                }
                invalidate();
                postInvalidateOnAnimation();
                PixelAodLog.log("requested coalesced AOD frame refresh trace="
                        + currentAodTraceId()
                        + " source=" + source
                        + " visibility=" + getVisibility()
                        + " shown=" + isShown()
                        + " parent=" + (getParent() != null
                        ? getParent().getClass().getName() : "null")
                        + " clock=" + String.valueOf(clockView.getText()).replace('\n', '/')
                        + " state={" + describeAodState(getContext()) + "}");
            });
        } catch (Throwable t) {
            PixelAodLog.log("failed to request AOD frame refresh source=" + source, t);
        }
    }

    private static void invalidateView(View view) {
        if (view == null) {
            return;
        }
        view.invalidate();
        view.postInvalidateOnAnimation();
    }

    private void applyBurnInTranslation() {
        if (getVisibility() != View.VISIBLE
                || !shouldApplyModuleAodNow(getContext(), "burn-in")) {
            resetBurnInTranslation();
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (PixelAodSettings.getBoolean(getContext(),
                PixelAodSettings.KEY_DISABLE_BURN_IN_OFFSET, false)) {
            setTranslationX(0f);
            setTranslationY(0f);
            rememberBurnInTranslation(0f, 0f);
            return;
        }
        if (OosAodHandoffProfile.usesSystemManagedBurnIn(android.os.Build.DISPLAY)) {
            // The OOS host already owns its own burn-in movement. Moving this replacement child
            // too makes the independent clock/date/weather layout visibly drift after handoff.
            setTranslationX(0f);
            setTranslationY(0f);
            rememberBurnInTranslation(0f, 0f);
            return;
        }
        if (isWithinBurnInSettleWindow(now)) {
            setTranslationX(0f);
            setTranslationY(0f);
            rememberBurnInTranslation(0f, 0f);
            return;
        }
        BurnInOffset offset = computePixelLikeBurnInOffset();
        setTranslationX(offset.translationX);
        setTranslationY(offset.translationY);
        rememberBurnInTranslation(offset.translationX, offset.translationY);
        PixelAodLog.log("applied Pixel AOD burn-in offset trace=" + currentAodTraceId()
                + " x=" + Math.round(offset.translationX)
                + " y=" + Math.round(offset.translationY)
                + " periodX=" + Math.round(BURN_IN_PREVENTION_PERIOD_X_MINUTES)
                + " periodY=" + Math.round(BURN_IN_PREVENTION_PERIOD_Y_MINUTES)
                + " state={" + describeAodState(getContext()) + "}");
    }

    private BurnInOffset computePixelLikeBurnInOffset() {
        long wallTimeMillis = System.currentTimeMillis();
        int maxX = dp(BURN_IN_OFFSET_X_DP);
        int maxY = dp(BURN_IN_OFFSET_Y_DP);
        float x = burnInOffset(wallTimeMillis, maxX, true) - maxX / 2f;
        float y = burnInOffset(wallTimeMillis, maxY, false) - maxY / 2f;
        return new BurnInOffset(x, y);
    }

    private static int burnInOffset(long wallTimeMillis, int maxOffset, boolean xAxis) {
        if (maxOffset <= 0) {
            return 0;
        }
        float period = xAxis
                ? BURN_IN_PREVENTION_PERIOD_X_MINUTES
                : BURN_IN_PREVENTION_PERIOD_Y_MINUTES;
        return Math.round(zigzag(wallTimeMillis / 60000f, maxOffset, period));
    }

    private static void rememberBurnInTranslation(float x, float y) {
        synchronized (PixelAodClockView.class) {
            lastBurnInTranslationX = x;
            lastBurnInTranslationY = y;
        }
    }

    private void resetBurnInTranslation() {
        if (getTranslationX() != 0f) {
            setTranslationX(0f);
        }
        if (getTranslationY() != 0f) {
            setTranslationY(0f);
        }
    }

    private static float zigzag(float value, float amplitude, float period) {
        float x = value % period / (period / 2f);
        float interpolation = x <= 1f ? x : 2f - x;
        return amplitude * interpolation;
    }

    private void applyClockMode(boolean compact) {
        boolean changed = compactClock != compact;
        compactClock = compact;
        setAodPresentationState(compact, currentClockWeight);
        FrameLayout.LayoutParams clockParams = (FrameLayout.LayoutParams) clockView.getLayoutParams();
        if (compact) {
            applySharedClockTextStyle(clockView, getContext(), currentClockWeight,
                    scaledClockTextDp(getContext(), SMALL_CLOCK_TEXT_DP), true);
            clockParams.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            clockParams.gravity = Gravity.TOP | Gravity.START;
            PixelCompactLayout.Anchors anchors = compactAnchors();
            clockParams.leftMargin = anchors.clockLeftPx;
            clockParams.topMargin = anchors.clockTopPx;
            dateView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, COMPACT_INFO_TEXT_DP);
            weatherView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, COMPACT_INFO_TEXT_DP);
            updateWeatherAlertRowStyle(COMPACT_AUXILIARY_INFO_TEXT_DP);
            updateCalendarRowStyle(contextualTextSizeDp(
                    ContextualAtAGlancePresentation.current(calendarRow)));
        } else {
            applySharedClockTextStyle(clockView, getContext(), currentClockWeight,
                    scaledClockTextDp(getContext(), LARGE_CLOCK_TEXT_DP), false);
            clockParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            clockParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            clockParams.leftMargin = 0;
            clockParams.topMargin = dp(LARGE_CLOCK_TOP_DP);
            dateView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, LARGE_INFO_TEXT_DP);
            weatherView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, LARGE_INFO_TEXT_DP);
            updateWeatherAlertRowStyle(LARGE_INFO_TEXT_DP);
            updateCalendarRowStyle(contextualTextSizeDp(
                    ContextualAtAGlancePresentation.current(calendarRow)));
        }
        clockView.setLayoutParams(clockParams);
        syncNotificationOverflowStyle(notificationOverflowView, dateView, notificationIconRow);
        updateTime();
        PixelAodLog.log("applied Pixel AOD clock mode trace=" + currentAodTraceId()
                + " compact=" + compact
                + " changed=" + changed
                + " weight=" + currentClockWeight
                + " clockTop=" + clockParams.topMargin
                + " state={" + describeAodState(getContext(), compactClock, currentClockWeight) + "}");
        if (changed) {
            PixelAodLog.log("applied Pixel AOD clock style source=mode-change compact=" + compact
                    + " weight=" + currentClockWeight
                    + " variation=" + sharedClockFontVariationSettings(currentClockWeight)
                    + " typeface=builder"
                    + " trace=" + currentAodTraceId());
        }
    }

    private void applyStableAodClockWeight(String source) {
        if (clockWeightAnimator != null) {
            clockWeightAnimator.cancel();
            clockWeightAnimator = null;
        }
        int targetWeight = aodClockWeight(getContext());
        setClockWeight(targetWeight, true);
        // Stable AOD weight means handoff is done — re-present must not park at LS weight.
        aodWeightHandoffSettled = true;
        PixelAodLog.log("applied stable AOD clock weight source=" + source
                + " weight=" + targetWeight
                + " settled=true"
                + " variation=" + sharedClockFontVariationSettings(targetWeight)
                + " typeface=builder"
                + " trace=" + currentAodTraceId()
                + " state={" + describeAodState(getContext(), compactClock, targetWeight) + "}");
    }

    private void beginLockscreenToAodWeightTransition(String source) {
        beginLockscreenToAodWeightTransition(source, null);
    }

    private void beginLockscreenToAodWeightTransition(String source, Runnable onFinished) {
        beginLockscreenToAodWeightTransition(source, onFinished,
                lockscreenClockWeight(getContext()));
    }

    private void beginLockscreenToAodWeightTransition(String source, Runnable onFinished,
            int requestedFromWeight) {
        if (clockWeightAnimator != null) {
            clockWeightAnimator.cancel();
        }
        int fromWeight = normalizeClockWeight(requestedFromWeight);
        int toWeight = aodClockWeight(getContext());
        if (fromWeight == toWeight) {
            setClockWeight(toWeight, true);
            PixelAodLog.log("skipped AOD clock weight transition source=" + source
                    + " reason=equal-weight weight=" + toWeight
                    + " trace=" + currentAodTraceId()
                    + " state={" + describeAodState(getContext(), compactClock, toWeight) + "}");
            if (onFinished != null) {
                postOnAnimation(onFinished);
            }
            return;
        }
        if (!SystemAnimationScalePolicy.animationsEnabled()) {
            setClockWeight(toWeight, true);
            aodWeightHandoffSettled = true;
            PixelAodLog.log("snapped AOD clock weight transition source=" + source
                    + " reason=system-animation-scale toWeight=" + toWeight
                    + " trace=" + currentAodTraceId());
            if (onFinished != null) {
                onFinished.run();
            }
            return;
        }
        setClockWeight(fromWeight, true);
        clockWeightAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        clockWeightAnimator.setDuration(PixelAodVisualStyle.PIXEL_WEIGHT_MORPH_MILLIS);
        clockWeightAnimator.setInterpolator(
                new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f));
        final boolean[] cancelled = {false};
        clockWeightAnimator.addUpdateListener(animation -> {
            float progress = (Float) animation.getAnimatedValue();
            int weight = Math.round(fromWeight + ((toWeight - fromWeight) * progress));
            setClockWeight(weight);
        });
        clockWeightAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled[0] = true;
                clockWeightAnimator = null;
                aodWeightHandoffSettled = false;
                PixelAodLog.log("cancelled AOD clock weight transition source=" + source
                        + " fromWeight=" + fromWeight
                        + " toWeight=" + toWeight
                        + " settled=false"
                        + " trace=" + currentAodTraceId()
                        + " state={" + describeAodState(getContext(), compactClock, currentClockWeight) + "}");
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (cancelled[0]) {
                    return;
                }
                // The final animator update can already carry toWeight. Reapply the
                // prebuilt Typeface so OOS cannot retain a transient system fallback.
                setClockWeight(toWeight, true);
                clockWeightAnimator = null;
                aodWeightHandoffSettled = true;
                PixelAodLog.log("finished AOD clock weight transition source=" + source
                        + " toWeight=" + toWeight
                        + " settled=true"
                        + " trace=" + currentAodTraceId()
                        + " state={" + describeAodState(getContext(), compactClock, currentClockWeight) + "}");
                if (onFinished != null) {
                    postOnAnimation(onFinished);
                }
            }
        });
        aodWeightHandoffSettled = false;
        clockWeightAnimator.start();
        PixelAodLog.log("started AOD clock weight transition source=" + source
                + " fromWeight=" + fromWeight
                + " fromVariation=" + sharedClockFontVariationSettings(fromWeight)
                + " toWeight=" + toWeight
                + " toVariation=" + sharedClockFontVariationSettings(toWeight)
                + " typeface=builder"
                + " settled=false"
                + " trace=" + currentAodTraceId()
                + " state={" + describeAodState(getContext(), compactClock, fromWeight) + "}");
    }

    private void setClockWeight(int weight) {
        setClockWeight(weight, false);
    }

    int clockPluginWeight() {
        return currentClockWeight;
    }

    PixelClockSizeTransitionLayer.SceneSnapshot captureClockPluginSizeTransition(
            PixelClockSizeTransitionLayer transitionLayer, ViewGroup coordinateRoot) {
        return transitionLayer.capture(coordinateRoot, clockView, dateView, weatherView,
                calendarRow, calendarIconView, calendarView, currentClockWeight,
                currentInfoWeight);
    }

    void setClockPluginGlyphTransitionActive(boolean active) {
        clockPluginGlyphTransitionActive = active;
    }

    /** Ensures an alert row disappears at its ten-minute deadline even without another weather push. */
    private static void scheduleWeatherAlertExpiryRefresh(BreezyWeatherAlert alert, String source) {
        final long expiresAtMillis = alert != null ? alert.displayExpiresAtMillis() : 0L;
        final long nowMillis = System.currentTimeMillis();
        synchronized (PixelAodClockView.class) {
            if (weatherAlertExpiryRunnable != null) {
                mainHandler().removeCallbacks(weatherAlertExpiryRunnable);
                weatherAlertExpiryRunnable = null;
            }
            weatherAlertExpiryAtMillis = expiresAtMillis;
            if (expiresAtMillis <= nowMillis) {
                return;
            }
            weatherAlertExpiryRunnable = () -> {
                synchronized (PixelAodClockView.class) {
                    if (weatherAlertExpiryAtMillis != expiresAtMillis) {
                        return;
                    }
                    weatherAlertExpiryRunnable = null;
                }
                for (PixelAodClockView view : INSTANCES) {
                    if (view != null) {
                        view.updateTime();
                        view.requestAodFrameRefresh("weather-alert-expired");
                    }
                }
                PixelLockscreenClockView.refreshAll("weather-alert-expired");
                PixelAodLog.log("expired Breezy weather alert source=" + source
                        + " at=" + expiresAtMillis);
            };
            mainHandler().postDelayed(weatherAlertExpiryRunnable,
                    Math.max(1L, expiresAtMillis - nowMillis + 1L));
        }
    }

    private static void scheduleContextualDeadline(long deadlineMillis, String source) {
        long nowMillis = System.currentTimeMillis();
        synchronized (PixelAodClockView.class) {
            if (contextualDeadlineRunnable != null
                    && contextualDeadlineAtMillis == deadlineMillis) {
                return;
            }
            if (contextualDeadlineRunnable != null) {
                mainHandler().removeCallbacks(contextualDeadlineRunnable);
                contextualDeadlineRunnable = null;
            }
            contextualDeadlineAtMillis = deadlineMillis;
            if (deadlineMillis <= nowMillis) {
                return;
            }
            contextualDeadlineRunnable = () -> {
                synchronized (PixelAodClockView.class) {
                    if (contextualDeadlineAtMillis != deadlineMillis) {
                        return;
                    }
                    contextualDeadlineRunnable = null;
                }
                for (PixelAodClockView view : INSTANCES) {
                    if (view != null && view.getVisibility() == View.VISIBLE) {
                        view.updateTime();
                        view.requestAodFrameRefresh("contextual-deadline");
                    }
                }
                PixelLockscreenClockView.refreshAll("contextual-deadline");
                ActiveClockRendererController.refreshInformationFromExistingAdapters(
                        "contextual-deadline");
                PixelAodLog.log("reevaluated contextual card deadline=" + deadlineMillis
                        + " source=" + source);
            };
            mainHandler().postDelayed(contextualDeadlineRunnable,
                    Math.max(1L, deadlineMillis - nowMillis + 1L));
        }
    }

    private boolean shouldRefreshNotificationPresentation() {
        if (!isAttachedToWindow()
                || getVisibility() != View.VISIBLE
                || !isShown()
                || getAlpha() <= 0.01f) {
            return false;
        }
        AodLifecycleState lifecycle = currentAodLifecycleState(getContext());
        return NotificationPresentationGate.shouldRefreshAod(
                true,
                true,
                true,
                getAlpha(),
                lifecycle != null && lifecycle.shouldDrawPixelAod());
    }

    int clockPluginInfoWeight() {
        return currentInfoWeight;
    }

    boolean isCompactClockMode() {
        return compactClock;
    }

    String clockPluginDiagnosticState() {
        return "{compact=" + compactClock
                + ",weight=" + currentClockWeight
                + ",infoWeight=" + currentInfoWeight
                + ",layer=" + describeViewForHandoff(this)
                + ",clock=" + describeClockTextView(clockView)
                + ',' + describeViewForHandoff(clockView)
                + '}';
    }

    private void setClockWeight(int weight, boolean forceTypeface) {
        weight = normalizeClockWeight(weight);
        setInfoWeight(weight);
        if (!forceTypeface && currentClockWeight == weight) {
            return;
        }
        currentClockWeight = weight;
        setAodPresentationState(compactClock, weight);
        applySharedClockTypeface(clockView, getContext(), weight);
        applySharedClockLetterSpacing(clockView, compactClock);
        if (PixelAodLog.isDebugEnabled()) {
            final int loggedWeight = weight;
            PixelAodLog.log("clock paint snapshot", () ->
                    "clock paint snapshot layer=aod requestedWeight=" + loggedWeight
                            + " state=" + describeClockTextView(clockView));
        }
    }

    private void setInfoWeight(int weight) {
        int normalizedWeight = AodInfoWeightHandoff.synchronizedInfoWeight(weight,
                aodClockWeight(getContext()), lockscreenClockWeight(getContext()));
        if (currentInfoWeight == normalizedWeight) {
            return;
        }
        currentInfoWeight = normalizedWeight;
        applySharedClockTypeface(dateView, getContext(), normalizedWeight);
        applySharedClockTypeface(weatherView, getContext(), normalizedWeight);
        applySharedClockTypeface(calendarView, getContext(), contextualInfoWeight(
                ContextualAtAGlancePresentation.current(calendarRow), normalizedWeight));
        // Text metrics can change with the synchronized variable-font weight. Recalculate the
        // shared information group before notification/media rows are positioned below it.
        if (calendarRow != null && notificationIconRow != null && mediaRow != null) {
            updateInfoStackLayout();
        }
    }

    private static int contextualInfoWeight(ContextualAtAGlanceCard card, int baseWeight) {
        if (card != null && card.kind == ContextualAtAGlanceCard.Kind.WEATHER_FORECAST) {
            return Math.min(500, baseWeight + WEATHER_FORECAST_AOD_WEIGHT_COMPENSATION);
        }
        return baseWeight;
    }

    private void updateInfoStackLayout() {
        updateInfoStackLayout(false);
    }

    private void updateInfoStackLayout(boolean animateLowerRows) {
        updateCompactClockAnchor();
        FrameLayout.LayoutParams dateParams = (FrameLayout.LayoutParams) dateView.getLayoutParams();
        FrameLayout.LayoutParams weatherParams = (FrameLayout.LayoutParams) weatherView.getLayoutParams();
        FrameLayout.LayoutParams calendarParams =
                (FrameLayout.LayoutParams) calendarRow.getLayoutParams();
        FrameLayout.LayoutParams notificationParams = (FrameLayout.LayoutParams) notificationIconRow.getLayoutParams();
        FrameLayout.LayoutParams mediaParams = (FrameLayout.LayoutParams) mediaRow.getLayoutParams();
        int previousNotificationTopPx = notificationParams.topMargin;
        int previousMediaTopPx = mediaParams.topMargin;
        int dateTopPx;
        int weatherTopPx;
        int calendarTopPx;
        int notificationTopPx;
        boolean weatherVisible = weatherView.getVisibility() == View.VISIBLE;
        boolean contextualVisible = ContextualAtAGlancePresentation.current(calendarRow).isVisible();
        int mediaTopPx;
        int calendarLeftPx;
        int notificationLeftPx;
        ClockInfoGroupLayout.Result infoGroup;
        if (compactClock) {
            PixelCompactLayout.Anchors anchors = compactAnchors();
            int compactInfoTopPx = anchors.infoTopPx;
            int compactGapPx = dp(PixelAodVisualStyle.PIXEL_COMPACT_INFO_TO_EVENT_GAP_DP);
            float density = getResources().getDisplayMetrics().density;
            int applicationIconLeadingOffsetDp = usingCalendarApplicationIcon
                    ? ContextualAtAGlanceCalendarIcon.APPLICATION_ICON_LEADING_OFFSET_DP : 0;
            calendarLeftPx = PixelCompactLayout.contextualLayoutLeft(
                    density, applicationIconLeadingOffsetDp);
            notificationLeftPx = PixelCompactLayout.notificationLayoutLeft(density);
            infoGroup = ClockInfoGroupLayout.layout(true, anchors.infoLeftPx, compactInfoTopPx,
                    infoLineWidthPx(dateView), infoLineHeightPx(dateView, COMPACT_INFO_TEXT_DP),
                    weatherVisible, infoLineHeightPx(weatherView, COMPACT_INFO_TEXT_DP),
                    PixelCompactLayout.weatherTop(anchors, density),
                    compactGapPx,
                    PixelCompactLayout.weatherAlertTop(anchors, density));
            dateTopPx = infoGroup.dateTopPx;
            weatherTopPx = infoGroup.weatherTopPx;
            int lastInfoBottomPx = infoGroup.infoBottomPx;
            calendarTopPx = infoGroup.contextualTopPx;
            if (contextualVisible) {
                int calendarFallbackHeightPx = dp(usingCalendarApplicationIcon
                        ? Math.max(COMPACT_AUXILIARY_INFO_TEXT_DP, CALENDAR_APPLICATION_ICON_SIZE_DP)
                        : COMPACT_AUXILIARY_INFO_TEXT_DP);
                lastInfoBottomPx = Math.max(lastInfoBottomPx,
                        AodInfoStackLayout.rowBottom(calendarTopPx, calendarRow.getHeight(),
                                calendarFallbackHeightPx));
            }
            int notificationGapPx = dp(contextualVisible
                    ? PixelAodVisualStyle.COMPACT_CONTEXTUAL_TO_NOTIFICATION_GAP_DP
                    : PixelAodVisualStyle.PIXEL_COMPACT_INFO_TO_EVENT_GAP_DP);
            notificationTopPx = AodInfoStackLayout.topAfterVisibleRow(
                    compactInfoTopPx + dp(COMPACT_DATE_TO_NOTIFICATION_WITHOUT_EVENT_TOP_OFFSET_DP),
                    lastInfoBottomPx, notificationGapPx);
            int pixelMediaTopPx = PixelCompactLayout.mediaTopForViewport(getHeight(),
                    getResources().getDisplayMetrics().density);
            mediaTopPx = PixelCompactLayout.mediaTopAfterInfo(pixelMediaTopPx, lastInfoBottomPx,
                    compactGapPx);
            if (mediaRow.getVisibility() == View.VISIBLE) {
                int mediaBottomPx = AodInfoStackLayout.rowBottom(mediaTopPx,
                        mediaRow.getHeight(), dp(PixelAodVisualStyle.PIXEL_COMPACT_MEDIA_FALLBACK_HEIGHT_DP));
                if (notificationIconRow.getVisibility() == View.VISIBLE) {
                    notificationTopPx = AodInfoStackLayout.topAfterVisibleRow(notificationTopPx,
                            mediaBottomPx,
                            dp(PixelAodVisualStyle.COMPACT_MEDIA_TO_NOTIFICATION_GAP_DP));
                }
            }
        } else {
            calendarLeftPx = dp(INFO_EDGE_DP - (usingCalendarApplicationIcon
                    ? ContextualAtAGlanceCalendarIcon.APPLICATION_ICON_LEADING_OFFSET_DP : 0));
            notificationLeftPx = dp(INFO_EDGE_DP);
            int largeInfoTopDp = LARGE_INFO_TOP_DP;
            boolean notificationVisible = notificationIconRow.getVisibility() == View.VISIBLE;
            int defaultMediaTopPx = dp(notificationVisible
                    ? LARGE_MEDIA_WITH_NOTIFICATIONS_TOP_DP : LARGE_MEDIA_TOP_DP);
            int gapPx = dp(LARGE_INFO_ROW_GAP_DP);
            infoGroup = ClockInfoGroupLayout.layout(false, dp(INFO_EDGE_DP),
                    dp(largeInfoTopDp), infoLineWidthPx(dateView),
                    infoLineHeightPx(dateView, LARGE_INFO_TEXT_DP), weatherVisible,
                    infoLineHeightPx(weatherView, LARGE_INFO_TEXT_DP),
                    0, gapPx, dp(largeInfoTopDp + CALENDAR_DATE_TO_EVENT_TOP_OFFSET_DP));
            dateTopPx = infoGroup.dateTopPx;
            weatherTopPx = infoGroup.weatherTopPx;
            int lastInfoBottomPx = infoGroup.infoBottomPx;
            calendarTopPx = infoGroup.contextualTopPx;
            if (contextualVisible) {
                int calendarFallbackHeightPx = dp(usingCalendarApplicationIcon
                        ? CALENDAR_APPLICATION_ICON_SIZE_DP : LARGE_INFO_TEXT_DP);
                lastInfoBottomPx = Math.max(lastInfoBottomPx,
                        AodInfoStackLayout.rowBottom(calendarTopPx, calendarRow.getHeight(),
                                calendarFallbackHeightPx));
            }
            notificationTopPx = AodInfoStackLayout.topAfterVisibleRow(
                    dp(LARGE_NOTIFICATION_LINE_TOP_DP), lastInfoBottomPx, gapPx);
            if (notificationVisible) {
                notificationTopPx = AodInfoStackLayout.topAfterVisibleRow(
                        notificationTopPx, lastInfoBottomPx, gapPx);
                int notificationBottomPx = AodInfoStackLayout.rowBottom(notificationTopPx,
                        notificationIconRow.getHeight(), dp(NOTIFICATION_ICON_SIZE_DP));
                mediaTopPx = AodInfoStackLayout.topAfterVisibleRow(
                        defaultMediaTopPx, notificationBottomPx, gapPx);
            } else {
                mediaTopPx = AodInfoStackLayout.topAfterVisibleRow(
                        defaultMediaTopPx, lastInfoBottomPx, gapPx);
            }
        }
        boolean dateLayoutChanged = dateParams.leftMargin != infoGroup.dateLeftPx
                || dateParams.topMargin != dateTopPx;
        boolean weatherLayoutChanged = weatherParams.leftMargin != infoGroup.weatherLeftPx
                || weatherParams.topMargin != weatherTopPx;
        boolean calendarLayoutChanged = calendarParams.leftMargin != calendarLeftPx
                || calendarParams.topMargin != calendarTopPx;
        boolean notificationLayoutChanged = notificationParams.leftMargin != notificationLeftPx
                || notificationParams.topMargin != notificationTopPx;
        int mediaLeftPx = compactClock
                ? PixelCompactLayout.mediaLeft(getResources().getDisplayMetrics().density)
                : dp(INFO_EDGE_DP);
        boolean mediaLayoutChanged = mediaParams.leftMargin != mediaLeftPx
                || mediaParams.rightMargin != mediaLeftPx || mediaParams.topMargin != mediaTopPx;
        dateParams.leftMargin = infoGroup.dateLeftPx;
        dateParams.topMargin = dateTopPx;
        weatherParams.leftMargin = infoGroup.weatherLeftPx;
        weatherParams.topMargin = weatherTopPx;
        calendarParams.leftMargin = calendarLeftPx;
        calendarParams.topMargin = calendarTopPx;
        notificationParams.leftMargin = notificationLeftPx;
        notificationParams.topMargin = notificationTopPx;
        mediaParams.leftMargin = mediaLeftPx;
        mediaParams.rightMargin = mediaLeftPx;
        mediaParams.topMargin = mediaTopPx;
        if (dateLayoutChanged) {
            dateView.setLayoutParams(dateParams);
        }
        if (weatherLayoutChanged) {
            weatherView.setLayoutParams(weatherParams);
        }
        if (calendarLayoutChanged) {
            calendarRow.setLayoutParams(calendarParams);
        }
        if (notificationLayoutChanged) {
            notificationIconRow.setLayoutParams(notificationParams);
        }
        if (mediaLayoutChanged) {
            mediaRow.setLayoutParams(mediaParams);
        }
        if (animateLowerRows && (notificationLayoutChanged || mediaLayoutChanged)) {
            ContextualAtAGlancePresentation.animateLowerRows(notificationIconRow, mediaRow,
                    previousNotificationTopPx, notificationParams.topMargin,
                    previousMediaTopPx, mediaParams.topMargin);
        }
        if (dateLayoutChanged || weatherLayoutChanged || calendarLayoutChanged
                || notificationLayoutChanged || mediaLayoutChanged) {
            PixelAodLog.log("committed AOD info stack layout"
                    + " compact=" + compactClock
                    + " weather=" + weatherVisible
                    + " contextual=" + contextualVisible
                    + " notificationVisible="
                    + (notificationIconRow.getVisibility() == View.VISIBLE)
                    + " notificationTopPx=" + notificationParams.topMargin
                    + " mediaTopPx=" + mediaParams.topMargin
                    + " notificationAlpha=" + notificationIconRow.getAlpha()
                    + " trace=" + currentAodTraceId());
        }
    }

    private static int infoLineWidthPx(TextView view) {
        return Math.max(1, estimatedTextContentWidthPx(view));
    }

    private static int infoLineHeightPx(TextView view, int fallbackTextDp) {
        if (view == null) {
            return Math.max(1, fallbackTextDp);
        }
        Paint.FontMetrics metrics = view.getPaint().getFontMetrics();
        int paintedHeight = Math.max(1, Math.round(metrics.descent - metrics.ascent));
        return Math.max(Math.max(1, view.getMeasuredHeight()), paintedHeight
                + view.getTotalPaddingTop() + view.getTotalPaddingBottom());
    }

    private void updateCompactClockAnchor() {
        if (!compactClock) {
            return;
        }
        FrameLayout.LayoutParams clockParams = (FrameLayout.LayoutParams) clockView.getLayoutParams();
        PixelCompactLayout.Anchors anchors = compactAnchors();
        int leftMargin = anchors.clockLeftPx;
        int topMargin = anchors.clockTopPx;
        if (clockParams.leftMargin == leftMargin && clockParams.topMargin == topMargin) {
            return;
        }
        clockParams.leftMargin = leftMargin;
        clockParams.topMargin = topMargin;
        clockView.setLayoutParams(clockParams);
    }

    private PixelCompactLayout.Anchors compactAnchors() {
        return PixelCompactLayout.anchors(getWidth(), getHeight(),
                estimatedTextContentWidthPx(clockView), Math.max(estimatedTextContentWidthPx(dateView),
                        Math.max(estimatedTextContentWidthPx(weatherView),
                                estimatedTextContentWidthPx(calendarView))),
                getResources().getDisplayMetrics().density);
    }

    private void updateCalendarRowStyle(int textSizeDp) {
        calendarView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, textSizeDp);
        ContextualAtAGlanceCard currentCard = ContextualAtAGlancePresentation.current(calendarRow);
        if (currentCard != null && currentCard.kind == ContextualAtAGlanceCard.Kind.FLASHLIGHT) {
            int iconDp = PixelFlashlightSmartspacePolicy.iconSizeDp(currentCard.hasSubtitle());
            int marginEndDp = PixelFlashlightSmartspacePolicy.iconEndMarginDp(
                    currentCard.hasSubtitle());
            ContextualAtAGlanceCalendarIcon.applyGeometryPx(
                    calendarIconView, dp(iconDp), false);
            ViewGroup.LayoutParams rawParams = calendarIconView.getLayoutParams();
            if (rawParams instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) rawParams;
                params.setMarginEnd(dp(marginEndDp));
                calendarIconView.setLayoutParams(params);
            }
        } else {
            ContextualAtAGlanceCalendarIcon.applyGeometry(calendarIconView, getContext(),
                    textSizeDp, usingCalendarApplicationIcon);
        }
        FrameLayout.LayoutParams rowParams =
                (FrameLayout.LayoutParams) calendarRow.getLayoutParams();
        ContextualAtAGlanceCalendarIcon.applyRowMargins(rowParams, getContext(), INFO_EDGE_DP,
                usingCalendarApplicationIcon);
        calendarRow.setLayoutParams(rowParams);
    }

    private void updateWeatherAlertRowStyle(int textSizeDp) {
        weatherAlertView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, textSizeDp);
        LinearLayout.LayoutParams iconParams =
                (LinearLayout.LayoutParams) weatherAlertIconView.getLayoutParams();
        iconParams.width = dp(textSizeDp);
        iconParams.height = dp(textSizeDp);
        weatherAlertIconView.setLayoutParams(iconParams);
    }

    private static String currentCalendarAtAGlanceExtra() {
        synchronized (PixelAodClockView.class) {
            return calendarAtAGlanceExtra;
        }
    }

    private BatteryStatus readBatteryStatus() {
        return readBatteryStatus(getContext());
    }

    private static BatteryStatus readBatteryStatus(Context context) {
        if (context == null) {
            return BatteryStatus.empty();
        }
        try {
            Intent intent = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent == null) {
                return BatteryStatus.empty();
            }
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (level < 0 || scale <= 0) {
                return BatteryStatus.empty();
            }
            String percent = Math.round(level * 100f / scale) + "%";
            int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
            int plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            boolean charging = (status == BatteryManager.BATTERY_STATUS_CHARGING || plugged != 0)
                    && status != BatteryManager.BATTERY_STATUS_FULL;
            int levelPercent = Math.round(level * 100f / scale);
            boolean systemLow = intent.getBooleanExtra("battery_low", false);
            return new BatteryStatus(percent, charging, true, levelPercent, systemLow,
                    plugged, status);
        } catch (Throwable t) {
            return BatteryStatus.empty();
        }
    }

    static Typeface sharedClockTypeface(Context context, int weight) {
        Typeface weightedTypeface = resolveClockTypeface(context, normalizeClockWeight(weight));
        return weightedTypeface != null ? weightedTypeface : resolveClockTypeface(context);
    }

    static Typeface sharedInfoTypeface(Context context, int weight) {
        return resolveInfoTypeface(context);
    }

    static int aodClockWeight() {
        return aodClockWeight(appContext);
    }

    static int aodClockWeight(Context context) {
        // Must match SettingsActivity slider range (100f..800f).
        return PixelAodSettings.getIntFromFloat(context, PixelAodSettings.KEY_AOD_WEIGHT,
                PixelAodSettings.DEFAULT_AOD_WEIGHT, 100, 800);
    }

    static int lockscreenClockWeight(Context context) {
        // Must match SettingsActivity slider range (100f..800f).
        return PixelAodSettings.getIntFromFloat(context, PixelAodSettings.KEY_LOCKSCREEN_WEIGHT,
                PixelAodSettings.DEFAULT_LOCKSCREEN_WEIGHT, 100, 800);
    }

    static int scaledClockTextDp(Context context, int baseDp) {
        return baseDp;
    }

    static void applySharedFontVariation(TextView textView, int weight) {
        applyFontVariation(textView, weight);
    }

    static void applySharedClockTypeface(TextView textView, Context context, int weight) {
        if (textView == null) {
            return;
        }
        boolean appliedWeightedTypeface = false;
        try {
            Typeface typeface = resolveClockTypeface(context, normalizeClockWeight(weight));
            if (typeface != null) {
                // Typeface.Builder already owns these axes. Reapplying them through TextView
                // makes OOS re-resolve the file font through its system fallback mid-animation.
                clearTextViewFontVariation(textView);
                textView.setTypeface(typeface);
                textView.getPaint().setFakeBoldText(false);
                appliedWeightedTypeface = true;
            } else {
                textView.setTypeface(resolveClockTypeface(context));
            }
        } catch (Throwable ignored) {
            // Typeface selection is best-effort across OEM font stacks.
        }
        if (!appliedWeightedTypeface) {
            applySharedFontVariation(textView, weight);
            textView.getPaint().setFakeBoldText(false);
        }
    }

    static String describeClockTextView(TextView textView) {
        if (textView == null) {
            return "null";
        }
        Typeface typeface = textView.getTypeface();
        int actualWeight = typeface != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? typeface.getWeight() : -1;
        return "actualWeight=" + actualWeight
                + " style=" + (typeface != null ? typeface.getStyle() : -1)
                + " typeface=" + (typeface != null
                        ? typeface.getClass().getName() + '@'
                                + Integer.toHexString(System.identityHashCode(typeface))
                        : "null")
                + " fakeBold=" + textView.getPaint().isFakeBoldText()
                + " variation=" + textView.getFontVariationSettings()
                + " textScaleX=" + textView.getTextScaleX()
                + " alpha=" + textView.getAlpha()
                + " visibility=" + textView.getVisibility();
    }

    static String describeViewForHandoff(View view) {
        if (view == null) {
            return "null";
        }
        return view.getClass().getSimpleName()
                + '@' + Integer.toHexString(System.identityHashCode(view))
                + "{id=" + view.getId()
                + ",visibility=" + view.getVisibility()
                + ",alpha=" + view.getAlpha()
                + ",shown=" + view.isShown()
                + ",attached=" + view.isAttachedToWindow()
                + ",size=" + view.getWidth() + 'x' + view.getHeight()
                + ",position=" + view.getX() + ',' + view.getY()
                + ",translation=" + view.getTranslationX() + ',' + view.getTranslationY()
                + ",scale=" + view.getScaleX() + ',' + view.getScaleY()
                + ",rotation=" + view.getRotation()
                + ",pivot=" + view.getPivotX() + ',' + view.getPivotY()
                + ",matrix=" + view.getMatrix().toShortString()
                + ",layerType=" + view.getLayerType()
                + ",hardware=" + view.isHardwareAccelerated()
                + '}';
    }

    static void applySharedClockTextStyle(TextView textView, Context context, int weight,
            int textSizeDp, boolean compact) {
        if (textView == null) {
            return;
        }
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, textSizeDp);
        applySharedClockTypeface(textView, context, weight);
        textView.setIncludeFontPadding(false);
        textView.setElegantTextHeight(false);
        textView.setAllCaps(false);
        textView.setPadding(0, 0, 0, 0);
        textView.setTextScaleX(1f);
        textView.getPaint().setSubpixelText(true);
        textView.setGravity(compact ? Gravity.START : Gravity.CENTER_HORIZONTAL);
        textView.setTextAlignment(compact ? View.TEXT_ALIGNMENT_TEXT_START
                : View.TEXT_ALIGNMENT_CENTER);
        textView.setSingleLine(compact);
        textView.setLines(compact ? 1 : 2);
        textView.setLineSpacing(0f, compact ? 1f : CLOCK_LINE_SPACING);
        applySharedClockLetterSpacing(textView, compact);
        textView.setFontFeatureSettings("tnum");
    }

    static void applySharedClockLetterSpacing(TextView textView, boolean compact) {
        if (textView == null) {
            return;
        }
        // Clock text uses fixed-advance spans so variable-font weight frames cannot reflow.
        textView.setLetterSpacing(0f);
    }

    static float fixedClockGlyphReferenceAdvancePx(TextView textView, char glyph) {
        if (textView == null) {
            return 0f;
        }
        Paint referencePaint = new Paint(textView.getPaint());
        Typeface referenceTypeface = resolveClockTypeface(textView.getContext(),
                lockscreenClockWeight(textView.getContext()));
        if (referenceTypeface != null) {
            referencePaint.setTypeface(referenceTypeface);
        }
        referencePaint.setTextScaleX(1f);
        referencePaint.setLetterSpacing(0f);
        return referencePaint.measureText(String.valueOf(glyph));
    }

    static void applySharedClockText(TextView textView, Context context, CharSequence text,
            boolean compact) {
        if (textView == null) {
            return;
        }
        CharSequence normalizedText = text != null ? text : "";
        if (normalizedText.length() == 0) {
            textView.setText(normalizedText);
            return;
        }

        Paint referencePaint = new Paint(textView.getPaint());
        Typeface referenceTypeface = resolveClockTypeface(context, lockscreenClockWeight(context));
        if (referenceTypeface != null) {
            referencePaint.setTypeface(referenceTypeface);
        }
        referencePaint.setTextScaleX(1f);
        referencePaint.setLetterSpacing(0f);
        float letterSpacingPixels = referencePaint.getTextSize()
                * (compact ? COMPACT_CLOCK_LETTER_SPACING : LARGE_CLOCK_LETTER_SPACING);
        SpannableString fixedText = new SpannableString(normalizedText);
        for (int index = 0; index < normalizedText.length(); index++) {
            char glyph = normalizedText.charAt(index);
            if (glyph == '\n') {
                continue;
            }
            boolean lineEnd = index + 1 >= normalizedText.length()
                    || normalizedText.charAt(index + 1) == '\n';
            float referenceAdvance = referencePaint.measureText(normalizedText, index, index + 1);
            float cellTrackingPixels = compact
                    ? ClockGlyphMetrics.compactTrackingPixels(referencePaint.getTextSize(), glyph,
                    lineEnd ? '\0' : normalizedText.charAt(index + 1), lineEnd)
                    : letterSpacingPixels;
            fixedText.setSpan(new FixedAdvanceSpan(referenceAdvance, cellTrackingPixels,
                            lineEnd, referencePaint.getTextSize()),
                    index, index + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        textView.setLetterSpacing(0f);
        textView.setText(fixedText, TextView.BufferType.SPANNABLE);
    }

    private static final class FixedAdvanceSpan extends ReplacementSpan {
        private final float referenceGlyphAdvance;
        private final float cellAdvance;
        private final float referenceTextSize;
        private final boolean centerGlyphInCell;

        FixedAdvanceSpan(float referenceGlyphAdvance, float letterSpacingPixels,
                boolean lineEnd, float referenceTextSize) {
            this(referenceGlyphAdvance, letterSpacingPixels, lineEnd, referenceTextSize, true);
        }

        FixedAdvanceSpan(float referenceGlyphAdvance, float letterSpacingPixels,
                boolean lineEnd, float referenceTextSize, boolean centerGlyphInCell) {
            this.referenceGlyphAdvance = referenceGlyphAdvance;
            cellAdvance = ClockGlyphMetrics.cellAdvance(
                    referenceGlyphAdvance, letterSpacingPixels, lineEnd);
            this.referenceTextSize = Math.max(1f, referenceTextSize);
            this.centerGlyphInCell = centerGlyphInCell;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end,
                Paint.FontMetricsInt fontMetrics) {
            if (fontMetrics != null) {
                Paint.FontMetricsInt source = paint.getFontMetricsInt();
                fontMetrics.top = source.top;
                fontMetrics.ascent = source.ascent;
                fontMetrics.descent = source.descent;
                fontMetrics.bottom = source.bottom;
                fontMetrics.leading = source.leading;
            }
            float scaledCellAdvance = ClockGlyphMetrics.scaledForTextSize(cellAdvance,
                    referenceTextSize, paint.getTextSize());
            return Math.max(1, Math.round(scaledCellAdvance));
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                int top, int y, int bottom, Paint paint) {
            float animatedAdvance = paint.measureText(text, start, end);
            float scaledReferenceAdvance = ClockGlyphMetrics.scaledForTextSize(
                    referenceGlyphAdvance, referenceTextSize, paint.getTextSize());
            float offset = centerGlyphInCell
                    ? ClockGlyphMetrics.centerOffset(scaledReferenceAdvance, animatedAdvance)
                    : ClockGlyphMetrics.fixedOriginOffset(scaledReferenceAdvance, animatedAdvance);
            canvas.drawText(text, start, end, x + offset, y, paint);
        }
    }

    private static Typeface resolveClockTypeface(Context context) {
        synchronized (PixelAodClockView.class) {
            if (cachedClockTypeface != null) {
                return cachedClockTypeface;
            }
            cachedClockTypeface = loadGoogleSansFlex(context);
            if (cachedClockTypeface != null) {
                cachedClockTypefaceFromBundledFont = true;
                PixelAodLog.i("loaded bundled Google Sans Flex Variable base Typeface for clock");
                return cachedClockTypeface;
            }
            cachedClockTypefaceFromBundledFont = false;
            cachedClockTypeface = firstUsableTypeface(
                    "google-sans-flex",
                    "roboto-flex",
                    "google-sans-text",
                    "google-sans",
                    "sans-serif");
            PixelAodLog.i("bundled Google Sans Flex unavailable; using system sans fallback for clock");
            return cachedClockTypeface;
        }
    }

    private static Typeface resolveClockTypeface(Context context, int weight) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return null;
        }
        weight = normalizeClockWeight(weight);
        synchronized (PixelAodClockView.class) {
            Typeface cached = cachedClockTypefaceByWeight.get(weight);
            if (cached != null) {
                return cached;
            }
        }
        File fontFile = googleSansFlexFontFile(context);
        if (fontFile == null) {
            return null;
        }
        Typeface typeface = buildGoogleSansFlexTypeface(fontFile, weight, "weight-" + weight);
        if (typeface != null) {
            synchronized (PixelAodClockView.class) {
                cachedClockTypefaceByWeight.put(weight, typeface);
            }
        }
        return typeface;
    }

    private static Typeface resolveInfoTypeface(Context context) {
        synchronized (PixelAodClockView.class) {
            if (cachedInfoTypeface != null) {
                return cachedInfoTypeface;
            }
            cachedInfoTypeface = loadGoogleSansFlex(context);
            if (cachedInfoTypeface != null) {
                PixelAodLog.i("loaded bundled Google Sans Flex Variable base Typeface for info");
                return cachedInfoTypeface;
            }
            cachedInfoTypeface = firstUsableTypeface(
                    "google-sans-flex",
                    "google-sans-text",
                    "google-sans",
                    "sans-serif-medium");
            return cachedInfoTypeface;
        }
    }

    private static Typeface firstUsableTypeface(String... families) {
        for (String family : families) {
            try {
                Typeface typeface = Typeface.create(family, Typeface.NORMAL);
                if (typeface != null) {
                    return typeface;
                }
            } catch (Throwable ignored) {
                // Try the next system family.
            }
        }
        return Typeface.DEFAULT;
    }

    private static Typeface loadGoogleSansFlex(Context context) {
        File fontFile = googleSansFlexFontFile(context);
        if (fontFile == null) {
            return null;
        }
        return buildGoogleSansFlexTypeface(fontFile, GOOGLE_SANS_FLEX_BASE_WEIGHT, "base");
    }

    private static Typeface buildGoogleSansFlexTypeface(File fontFile, int weight, String source) {
        if (fontFile == null) {
            return null;
        }
        try {
            Typeface typeface = new Typeface.Builder(fontFile)
                    .setFontVariationSettings(sharedClockFontVariationSettings(weight))
                    .build();
            if (typeface == null) {
                PixelAodLog.i("Google Sans Flex Typeface.Builder returned null source=" + source
                        + " path=" + fontFile.getAbsolutePath());
            }
            return typeface;
        } catch (Throwable t) {
            PixelAodLog.e("failed to build Google Sans Flex Typeface source=" + source
                    + " path=" + fontFile.getAbsolutePath(), t);
            return null;
        }
    }

    private static File googleSansFlexFontFile(Context context) {
        if (context == null) {
            return null;
        }
        String apkPath = resolveModuleApkPath(context);
        if (TextUtils.isEmpty(apkPath)) {
            return fallbackGoogleSansFlexFontFile(context);
        }
        File fontFile = new File(context.getCacheDir(), googleSansFlexCacheFileName(apkPath));
        if (ensureExtractedAsset(apkPath, GOOGLE_SANS_FLEX_VARIABLE_ASSET, fontFile)) {
            return fontFile;
        }
        return fallbackGoogleSansFlexFontFile(context);
    }

    private static String resolveModuleApkPath(Context context) {
        String cachedPath;
        synchronized (PixelAodClockView.class) {
            cachedPath = modulePath;
        }
        if (!TextUtils.isEmpty(cachedPath) && new File(cachedPath).isFile()) {
            return cachedPath;
        }
        return refreshModuleApkPath(context, cachedPath);
    }

    private static String refreshModuleApkPath(Context context, String previousPath) {
        if (context == null) {
            return null;
        }
        try {
            ApplicationInfo info = context.getPackageManager().getApplicationInfo(MODULE_PACKAGE, 0);
            String resolvedPath = info != null ? info.sourceDir : null;
            if (TextUtils.isEmpty(resolvedPath)) {
                return null;
            }
            boolean changed = !TextUtils.equals(previousPath, resolvedPath);
            synchronized (PixelAodClockView.class) {
                modulePath = resolvedPath;
                if (changed) {
                    cachedClockTypeface = null;
                    cachedClockTypefaceFromBundledFont = false;
                    cachedInfoTypeface = null;
                    cachedClockTypefaceByWeight.clear();
                }
            }
            if (changed) {
                PixelAodLog.log("refreshed module APK path old=" + previousPath + " new=" + resolvedPath);
            }
            return resolvedPath;
        } catch (Throwable t) {
            PixelAodLog.log("failed to refresh module APK path", t);
            return null;
        }
    }

    private static String googleSansFlexCacheFileName(String apkPath) {
        return GOOGLE_SANS_FLEX_VARIABLE_CACHE_PREFIX
                + Integer.toHexString(apkPath.hashCode())
                + ".ttf";
    }

    private static File fallbackGoogleSansFlexFontFile(Context context) {
        File legacyFontFile = new File(context.getCacheDir(), GOOGLE_SANS_FLEX_VARIABLE_CACHE);
        if (isUsableFontFile(legacyFontFile)) {
            return legacyFontFile;
        }
        File[] files = context.getCacheDir().listFiles();
        if (files == null) {
            return null;
        }
        File newestMatch = null;
        long newestModified = Long.MIN_VALUE;
        for (File file : files) {
            String name = file.getName();
            if (!name.startsWith(GOOGLE_SANS_FLEX_VARIABLE_CACHE_PREFIX) || !name.endsWith(".ttf")) {
                continue;
            }
            if (!isUsableFontFile(file)) {
                continue;
            }
            long modified = file.lastModified();
            if (newestMatch == null || modified > newestModified) {
                newestMatch = file;
                newestModified = modified;
            }
        }
        return newestMatch;
    }

    private static boolean isUsableFontFile(File file) {
        return file != null && file.isFile() && file.length() > 0L;
    }

    private static boolean ensureExtractedAsset(String apkPath, String entryName, File outFile) {
        synchronized (FONT_CACHE_LOCK) {
            ZipFile zipFile = null;
            File temporaryFile = null;
            boolean published = false;
            try {
                zipFile = new ZipFile(apkPath);
                ZipEntry entry = zipFile.getEntry(entryName);
                if (entry == null || entry.getSize() <= 0) {
                    return false;
                }
                if (outFile.isFile() && outFile.length() == entry.getSize()) {
                    return true;
                }
                File parent = outFile.getParentFile();
                if (parent == null) {
                    return false;
                }
                if (!parent.isDirectory() && !parent.mkdirs()) {
                    return false;
                }
                temporaryFile = new File(parent, outFile.getName() + ".tmp");
                if (temporaryFile.isFile() && !temporaryFile.delete()) {
                    return false;
                }
                InputStream input = null;
                FileOutputStream output = null;
                try {
                    input = zipFile.getInputStream(entry);
                    output = new FileOutputStream(temporaryFile, false);
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        output.write(buffer, 0, read);
                    }
                } finally {
                    closeQuietly(input);
                    closeQuietly(output);
                }
                if (temporaryFile.length() != entry.getSize()) {
                    return false;
                }
                if (outFile.isFile() && !outFile.delete()) {
                    return false;
                }
                if (!temporaryFile.renameTo(outFile)) {
                    return false;
                }
                published = true;
                return true;
            } catch (Throwable t) {
                PixelAodLog.log("failed to extract bundled Google Sans Flex apkPath=" + apkPath
                        + " entry=" + entryName, t);
                return false;
            } finally {
                if (!published && temporaryFile != null && temporaryFile.isFile()) {
                    temporaryFile.delete();
                }
                closeQuietly(zipFile);
            }
        }
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Throwable ignored) {
            // Best-effort cleanup.
        }
    }

    private static void applyFontVariation(TextView textView, int weight) {
        if (textView == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            textView.setFontVariationSettings(sharedClockFontVariationSettings(weight));
        } catch (Throwable ignored) {
            // Some fonts ignore variation axes; the base typeface remains usable.
        }
    }

    private static void clearTextViewFontVariation(TextView textView) {
        if (textView == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            textView.setFontVariationSettings(null);
        } catch (Throwable ignored) {
            // The Typeface itself already carries the desired variation.
        }
    }

    static String sharedClockFontVariationSettings(int weight) {
        return ClockTypefaceResolutionPolicy.sharedClockVariationSettings(weight);
    }

    private static int normalizeClockWeight(int weight) {
        // Align with Settings sliders (100–500). Previous floor 160 made AOD weight=100
        // still render as wght 160 in typeface/variation.
        return Math.max(100, Math.min(500, weight));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static Handler mainHandler() {
        return MainHandlerHolder.MAIN;
    }

    private static final class MainHandlerHolder {
        static final Handler MAIN = new Handler(Looper.getMainLooper());
    }

    static final class BurnInOffset {
        final float translationX;
        final float translationY;

        BurnInOffset(float translationX, float translationY) {
            this.translationX = translationX;
            this.translationY = translationY;
        }
    }

    private static final class BatteryStatus {
        final String percentText;
        final boolean charging;
        final boolean valid;
        final int levelPercent;
        final boolean systemLowBattery;
        final int plugged;
        final int status;

        BatteryStatus(String percentText, boolean charging, boolean valid, int levelPercent,
                boolean systemLowBattery, int plugged, int status) {
            this.percentText = percentText;
            this.charging = charging;
            this.valid = valid;
            this.levelPercent = levelPercent;
            this.systemLowBattery = systemLowBattery;
            this.plugged = plugged;
            this.status = status;
        }

        static BatteryStatus empty() {
            return new BatteryStatus("", false, false, -1, false, 0,
                    BatteryManager.BATTERY_STATUS_UNKNOWN);
        }

        String describeForLog() {
            return "valid=" + valid
                    + ",level=" + levelPercent
                    + ",charging=" + charging
                    + ",systemLow=" + systemLowBattery
                    + ",plugged=" + plugged
                    + ",status=" + status;
        }
    }

    static final class WeatherSnapshot {
        final String temperatureText;
        final int weatherCode;
        final String conditionText;
        final long timestampMillis;
        final long sunriseMillis;
        final long sunsetMillis;

        WeatherSnapshot(String temperatureText, int weatherCode, String conditionText, long timestampMillis) {
            this(temperatureText, weatherCode, conditionText, timestampMillis, 0L, 0L);
        }

        WeatherSnapshot(String temperatureText, int weatherCode, String conditionText, long timestampMillis,
                long sunriseMillis, long sunsetMillis) {
            this.temperatureText = temperatureText;
            this.weatherCode = weatherCode;
            this.conditionText = normalizeWeatherCondition(conditionText);
            this.timestampMillis = timestampMillis;
            this.sunriseMillis = sunriseMillis;
            this.sunsetMillis = sunsetMillis;
        }

        boolean isFresh(long nowMillis) {
            return hasDisplayableWeather()
                    && timestampMillis > 0L
                    && Math.abs(nowMillis - timestampMillis) <= WEATHER_STALE_MILLIS;
        }

        boolean hasDisplayableWeather() {
            return !TextUtils.isEmpty(temperatureText) || hasIcon();
        }

        boolean hasIcon() {
            return weatherCode != Integer.MIN_VALUE
                    || !TextUtils.isEmpty(conditionText);
        }

        boolean hasSunTimes() {
            return sunriseMillis > 0L && sunsetMillis > 0L;
        }

        /**
         * True if Breezy Weather's day/night boundaries are known. When true,
         * callers should prefer this over local hour-based checks so the icon
         * matches the host app's own day/night logic.
         */
        boolean isNightAt(long nowMillis) {
            if (!hasSunTimes()) {
                return false;
            }
            java.util.Calendar now = java.util.Calendar.getInstance();
            now.setTimeInMillis(nowMillis);
            int nowMins = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE);
            
            java.util.Calendar sunrise = java.util.Calendar.getInstance();
            sunrise.setTimeInMillis(sunriseMillis);
            int sunRiseMins = sunrise.get(java.util.Calendar.HOUR_OF_DAY) * 60 + sunrise.get(java.util.Calendar.MINUTE);
            
            java.util.Calendar sunset = java.util.Calendar.getInstance();
            sunset.setTimeInMillis(sunsetMillis);
            int sunSetMins = sunset.get(java.util.Calendar.HOUR_OF_DAY) * 60 + sunset.get(java.util.Calendar.MINUTE);
            
            return nowMins < sunRiseMins || nowMins >= sunSetMins;
        }

        boolean sameDisplay(WeatherSnapshot other) {
            return other != null
                    && TextUtils.equals(temperatureText, other.temperatureText)
                    && weatherCode == other.weatherCode
                    && TextUtils.equals(conditionText, other.conditionText)
                    && sunriseMillis == other.sunriseMillis
                    && sunsetMillis == other.sunsetMillis;
        }

        String logText() {
            if (TextUtils.isEmpty(temperatureText)) {
                return conditionText;
            }
            if (TextUtils.isEmpty(conditionText)) {
                return temperatureText;
            }
            return temperatureText + " " + conditionText;
        }

        static WeatherSnapshot from(String temperatureText, int weatherCode,
                String conditionText, long timestampMillis) {
            return from(temperatureText, weatherCode, conditionText, timestampMillis, 0L, 0L);
        }

        static WeatherSnapshot from(String temperatureText, int weatherCode,
                String conditionText, long timestampMillis, long sunriseMillis, long sunsetMillis) {
            if (weatherCode == Integer.MIN_VALUE) {
                weatherCode = inferWeatherCode(conditionText);
            }
            return new WeatherSnapshot(temperatureText, weatherCode, conditionText, timestampMillis,
                    sunriseMillis, sunsetMillis);
        }

        static WeatherSnapshot empty() {
            return new WeatherSnapshot("", Integer.MIN_VALUE, "", 0L, 0L, 0L);
        }
    }

    private static int inferWeatherCode(String conditionText) {
        if (conditionText == null) {
            return Integer.MIN_VALUE;
        }
        String lower = conditionText.toLowerCase(Locale.US);
        if (lower.contains("thunder") || lower.contains("storm")) {
            return 211;
        }
        if (lower.contains("rain") || lower.contains("drizzle") || lower.contains("shower")) {
            return 500;
        }
        if (lower.contains("snow")) {
            return 600;
        }
        if (lower.contains("sleet") || lower.contains("hail") || lower.contains("ice")) {
            return 611;
        }
        if (lower.contains("fog") || lower.contains("mist")) {
            return 741;
        }
        if (lower.contains("haze") || lower.contains("smoke") || lower.contains("dust")) {
            return 721;
        }
        if (lower.contains("wind")) {
            return 771;
        }
        if (lower.contains("clear") || lower.contains("sun")) {
            return 800;
        }
        if (lower.contains("cloud") || lower.contains("overcast")) {
            return 804;
        }
        return Integer.MIN_VALUE;
    }

    private static final class WeatherIconDrawable extends Drawable {
        private final int weatherCode;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        WeatherIconDrawable(int weatherCode, int color) {
            this.weatherCode = weatherCode;
            stroke.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setColor(color);
            fill.setStyle(Paint.Style.FILL);
        }

        @Override
        public void draw(Canvas canvas) {
            float w = getBounds().width();
            float h = getBounds().height();
            float left = getBounds().left;
            float top = getBounds().top;
            if (w <= 0f || h <= 0f) {
                return;
            }
            float unit = Math.min(w, h);
            stroke.setStrokeWidth(Math.max(1.2f, unit * 0.105f));
            canvas.save();
            canvas.translate(left, top);
            int family = weatherFamily(weatherCode);
            if (family == 1) {
                drawSun(canvas, unit);
            } else if (family == 2) {
                drawCloud(canvas, unit, 0f, 0f);
            } else if (family == 3) {
                drawCloud(canvas, unit, 0f, -unit * 0.08f);
                drawRain(canvas, unit);
            } else if (family == 4) {
                drawCloud(canvas, unit, 0f, -unit * 0.08f);
                drawSnow(canvas, unit);
            } else if (family == 5) {
                drawCloud(canvas, unit, 0f, -unit * 0.08f);
                drawBolt(canvas, unit);
            } else if (family == 6) {
                drawFog(canvas, unit);
            } else if (family == 7) {
                drawWind(canvas, unit);
            } else {
                drawCloud(canvas, unit, 0f, 0f);
            }
            canvas.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            stroke.setAlpha(alpha);
            fill.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            stroke.setColorFilter(colorFilter);
            fill.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }

        private static int weatherFamily(int code) {
            if (code == Integer.MIN_VALUE) {
                return 2;
            }
            if ((code >= 200 && code < 300) || code == 781) {
                return 5;
            }
            if ((code >= 300 && code < 600) || code == 511) {
                return 3;
            }
            if (code >= 600 && code < 700) {
                return 4;
            }
            if (code == 701 || code == 711 || code == 721 || code == 731
                    || code == 741 || code == 751 || code == 761 || code == 762) {
                return 6;
            }
            if (code == 771 || code == 905 || (code >= 952 && code <= 962)) {
                return 7;
            }
            if (code == 800) {
                return 1;
            }
            return 2;
        }

        private void drawSun(Canvas canvas, float u) {
            float cx = u * 0.5f;
            float cy = u * 0.5f;
            canvas.drawCircle(cx, cy, u * 0.18f, stroke);
            for (int i = 0; i < 8; i++) {
                double angle = Math.PI * 2d * i / 8d;
                float sx = cx + (float) Math.cos(angle) * u * 0.30f;
                float sy = cy + (float) Math.sin(angle) * u * 0.30f;
                float ex = cx + (float) Math.cos(angle) * u * 0.42f;
                float ey = cy + (float) Math.sin(angle) * u * 0.42f;
                canvas.drawLine(sx, sy, ex, ey, stroke);
            }
        }

        private void drawCloud(Canvas canvas, float u, float dx, float dy) {
            path.reset();
            path.moveTo(u * 0.20f + dx, u * 0.68f + dy);
            path.cubicTo(u * 0.10f + dx, u * 0.68f + dy, u * 0.10f + dx, u * 0.47f + dy,
                    u * 0.29f + dx, u * 0.48f + dy);
            path.cubicTo(u * 0.32f + dx, u * 0.31f + dy, u * 0.56f + dx, u * 0.30f + dy,
                    u * 0.63f + dx, u * 0.48f + dy);
            path.cubicTo(u * 0.80f + dx, u * 0.47f + dy, u * 0.88f + dx, u * 0.68f + dy,
                    u * 0.70f + dx, u * 0.68f + dy);
            path.close();
            canvas.drawPath(path, stroke);
        }

        private void drawRain(Canvas canvas, float u) {
            canvas.drawLine(u * 0.34f, u * 0.76f, u * 0.28f, u * 0.92f, stroke);
            canvas.drawLine(u * 0.52f, u * 0.76f, u * 0.46f, u * 0.92f, stroke);
            canvas.drawLine(u * 0.70f, u * 0.76f, u * 0.64f, u * 0.92f, stroke);
        }

        private void drawSnow(Canvas canvas, float u) {
            float[] xs = {u * 0.34f, u * 0.52f, u * 0.70f};
            for (float x : xs) {
                float y = u * 0.84f;
                canvas.drawLine(x - u * 0.045f, y, x + u * 0.045f, y, stroke);
                canvas.drawLine(x, y - u * 0.045f, x, y + u * 0.045f, stroke);
            }
        }

        private void drawBolt(Canvas canvas, float u) {
            path.reset();
            path.moveTo(u * 0.52f, u * 0.70f);
            path.lineTo(u * 0.40f, u * 0.98f);
            path.lineTo(u * 0.62f, u * 0.82f);
            path.lineTo(u * 0.52f, u * 0.82f);
            path.close();
            canvas.drawPath(path, fill);
        }

        private void drawFog(Canvas canvas, float u) {
            rect.set(u * 0.18f, u * 0.27f, u * 0.78f, u * 0.68f);
            canvas.drawArc(rect, 200f, 145f, false, stroke);
            canvas.drawLine(u * 0.14f, u * 0.62f, u * 0.86f, u * 0.62f, stroke);
            canvas.drawLine(u * 0.22f, u * 0.78f, u * 0.78f, u * 0.78f, stroke);
            canvas.drawLine(u * 0.30f, u * 0.92f, u * 0.70f, u * 0.92f, stroke);
        }

        private void drawWind(Canvas canvas, float u) {
            canvas.drawLine(u * 0.14f, u * 0.36f, u * 0.68f, u * 0.36f, stroke);
            rect.set(u * 0.58f, u * 0.20f, u * 0.92f, u * 0.52f);
            canvas.drawArc(rect, -90f, 180f, false, stroke);
            canvas.drawLine(u * 0.22f, u * 0.62f, u * 0.82f, u * 0.62f, stroke);
            rect.set(u * 0.68f, u * 0.48f, u * 0.98f, u * 0.78f);
            canvas.drawArc(rect, -90f, 180f, false, stroke);
        }
    }

    private static final class ChargeBoltView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        ChargeBoltView(Context context) {
            super(context);
            paint.setColor(resolveMaterialInfoColor(context));
            paint.setStyle(Paint.Style.FILL);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setTint(int color) {
            paint.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            path.reset();
            path.moveTo(w * 0.62f, 0f);
            path.lineTo(w * 0.16f, h * 0.55f);
            path.lineTo(w * 0.48f, h * 0.55f);
            path.lineTo(w * 0.34f, h);
            path.lineTo(w * 0.84f, h * 0.40f);
            path.lineTo(w * 0.52f, h * 0.40f);
            path.close();
            canvas.drawPath(path, paint);
        }
    }

    private boolean isWithinBurnInSettleWindow(long now) {
        synchronized (PixelAodClockView.class) {
            return isRecentUptime(now, lastScreenOffAt, BURN_IN_SETTLE_MILLIS)
                    || isRecentUptime(now, lastAodActivatedAt, BURN_IN_SETTLE_MILLIS);
        }
    }

    private static final class SystemNotificationGlyphDrawable extends Drawable {
        static final int TYPE_CHECK = 1;
        static final int TYPE_NETWORK = 2;
        static final int TYPE_FLASHLIGHT = 3;
        static final int TYPE_TIMER = 4;
        static final int TYPE_LIVE_ALERT = 5;
        static final int TYPE_NO_SIM = 6;
        static final int TYPE_GENERIC_NOTIFICATION = 7;

        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type;
        private int alpha = 255;

        SystemNotificationGlyphDrawable(int color, int type) {
            this.type = type;
            stroke.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setColor(color);
            fill.setStyle(Paint.Style.FILL);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float size = Math.min(bounds.width(), bounds.height());
            if (size <= 0f) {
                return;
            }
            int save = canvas.save();
            canvas.translate(bounds.left + (bounds.width() - size) / 2f,
                    bounds.top + (bounds.height() - size) / 2f);
            stroke.setAlpha(alpha);
            fill.setAlpha(alpha);
            stroke.setStrokeWidth(Math.max(2.2f, size * 0.085f));
            if (type == TYPE_NETWORK) {
                drawNetwork(canvas, size);
            } else if (type == TYPE_FLASHLIGHT) {
                drawFlashlight(canvas, size);
            } else if (type == TYPE_TIMER) {
                drawTimer(canvas, size);
            } else if (type == TYPE_LIVE_ALERT) {
                drawLiveAlert(canvas, size);
            } else if (type == TYPE_NO_SIM) {
                drawNoSim(canvas, size);
            } else if (type == TYPE_GENERIC_NOTIFICATION) {
                drawGenericNotification(canvas, size);
            } else {
                drawCheck(canvas, size);
            }
            canvas.restoreToCount(save);
        }

        private void drawCheck(Canvas canvas, float size) {
            canvas.drawCircle(size * 0.50f, size * 0.50f, size * 0.34f, stroke);
            Path check = new Path();
            check.moveTo(size * 0.34f, size * 0.51f);
            check.lineTo(size * 0.46f, size * 0.63f);
            check.lineTo(size * 0.68f, size * 0.38f);
            canvas.drawPath(check, stroke);
        }

        private void drawNetwork(Canvas canvas, float size) {
            RectF large = new RectF(size * 0.18f, size * 0.20f, size * 0.82f, size * 0.84f);
            RectF middle = new RectF(size * 0.30f, size * 0.36f, size * 0.70f, size * 0.76f);
            RectF small = new RectF(size * 0.42f, size * 0.52f, size * 0.58f, size * 0.68f);
            canvas.drawArc(large, 220f, 100f, false, stroke);
            canvas.drawArc(middle, 220f, 100f, false, stroke);
            canvas.drawArc(small, 220f, 100f, false, stroke);
            canvas.drawPoint(size * 0.50f, size * 0.78f, stroke);
        }

        private void drawFlashlight(Canvas canvas, float size) {
            int save = canvas.save();
            canvas.rotate(-22f, size * 0.50f, size * 0.52f);
            RectF head = new RectF(size * 0.35f, size * 0.14f, size * 0.65f, size * 0.30f);
            RectF body = new RectF(size * 0.40f, size * 0.30f, size * 0.60f, size * 0.78f);
            canvas.drawRoundRect(head, size * 0.04f, size * 0.04f, stroke);
            canvas.drawRoundRect(body, size * 0.08f, size * 0.08f, stroke);
            canvas.drawCircle(size * 0.50f, size * 0.66f, size * 0.035f, fill);
            canvas.restoreToCount(save);

            canvas.drawLine(size * 0.66f, size * 0.16f, size * 0.82f, size * 0.06f, stroke);
            canvas.drawLine(size * 0.72f, size * 0.32f, size * 0.90f, size * 0.34f, stroke);
        }

        private void drawTimer(Canvas canvas, float size) {
            canvas.drawCircle(size * 0.50f, size * 0.58f, size * 0.30f, stroke);
            canvas.drawLine(size * 0.42f, size * 0.18f, size * 0.58f, size * 0.18f, stroke);
            canvas.drawLine(size * 0.50f, size * 0.18f, size * 0.50f, size * 0.27f, stroke);
            canvas.drawLine(size * 0.70f, size * 0.30f, size * 0.78f, size * 0.23f, stroke);
            canvas.drawLine(size * 0.50f, size * 0.58f, size * 0.50f, size * 0.42f, stroke);
            canvas.drawLine(size * 0.50f, size * 0.58f, size * 0.63f, size * 0.66f, stroke);
        }

        private void drawLiveAlert(Canvas canvas, float size) {
            RectF capsule = new RectF(size * 0.22f, size * 0.32f, size * 0.78f, size * 0.68f);
            canvas.drawRoundRect(capsule, size * 0.18f, size * 0.18f, stroke);
            canvas.drawCircle(size * 0.40f, size * 0.50f, size * 0.045f, fill);
            canvas.drawCircle(size * 0.60f, size * 0.50f, size * 0.045f, fill);
        }

        private void drawNoSim(Canvas canvas, float size) {
            Path sim = new Path();
            sim.moveTo(size * 0.30f, size * 0.16f);
            sim.lineTo(size * 0.60f, size * 0.16f);
            sim.lineTo(size * 0.76f, size * 0.32f);
            sim.lineTo(size * 0.76f, size * 0.82f);
            sim.lineTo(size * 0.24f, size * 0.82f);
            sim.lineTo(size * 0.24f, size * 0.22f);
            sim.quadTo(size * 0.24f, size * 0.16f, size * 0.30f, size * 0.16f);
            sim.close();
            canvas.drawPath(sim, stroke);
            canvas.drawLine(size * 0.28f, size * 0.76f,
                    size * 0.76f, size * 0.28f, stroke);
        }

        private void drawGenericNotification(Canvas canvas, float size) {
            Path bell = new Path();
            bell.moveTo(size * 0.28f, size * 0.66f);
            bell.quadTo(size * 0.34f, size * 0.58f, size * 0.34f, size * 0.43f);
            bell.cubicTo(size * 0.34f, size * 0.25f, size * 0.42f, size * 0.18f,
                    size * 0.50f, size * 0.18f);
            bell.cubicTo(size * 0.58f, size * 0.18f, size * 0.66f, size * 0.25f,
                    size * 0.66f, size * 0.43f);
            bell.quadTo(size * 0.66f, size * 0.58f, size * 0.72f, size * 0.66f);
            canvas.drawPath(bell, stroke);
            canvas.drawLine(size * 0.26f, size * 0.70f,
                    size * 0.74f, size * 0.70f, stroke);
            canvas.drawCircle(size * 0.50f, size * 0.78f, size * 0.045f, fill);
        }

        @Override
        public void setAlpha(int alpha) {
            this.alpha = alpha;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            stroke.setColorFilter(colorFilter);
            fill.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return 64;
        }

        @Override
        public int getIntrinsicHeight() {
            return 64;
        }
    }

    private static final class UsbNotificationDrawable extends Drawable {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path triangle = new Path();
        private final boolean debug;
        private int alpha = 255;

        UsbNotificationDrawable(int color, boolean debug) {
            this.debug = debug;
            stroke.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setColor(color);
            fill.setStyle(Paint.Style.FILL);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float size = Math.min(bounds.width(), bounds.height());
            if (size <= 0f) {
                return;
            }
            int save = canvas.save();
            canvas.translate(bounds.left + (bounds.width() - size) / 2f,
                    bounds.top + (bounds.height() - size) / 2f);
            stroke.setAlpha(alpha);
            fill.setAlpha(alpha);
            stroke.setStrokeWidth(Math.max(2f, size * 0.075f));

            float cx = size * 0.50f;
            canvas.drawLine(cx, size * 0.18f, cx, size * 0.78f, stroke);
            canvas.drawLine(cx, size * 0.42f, size * 0.28f, size * 0.42f, stroke);
            canvas.drawLine(size * 0.28f, size * 0.42f, size * 0.28f, size * 0.58f, stroke);
            canvas.drawLine(cx, size * 0.50f, size * 0.72f, size * 0.50f, stroke);
            canvas.drawLine(size * 0.72f, size * 0.50f, size * 0.72f, size * 0.30f, stroke);

            triangle.reset();
            triangle.moveTo(cx, size * 0.08f);
            triangle.lineTo(size * 0.42f, size * 0.24f);
            triangle.lineTo(size * 0.58f, size * 0.24f);
            triangle.close();
            canvas.drawPath(triangle, fill);
            canvas.drawCircle(size * 0.28f, size * 0.64f, size * 0.06f, fill);
            canvas.drawRect(size * 0.66f, size * 0.20f, size * 0.78f, size * 0.32f, fill);

            if (debug) {
                canvas.drawCircle(cx, size * 0.84f, size * 0.085f, fill);
            } else {
                canvas.drawRect(cx - size * 0.075f, size * 0.76f,
                        cx + size * 0.075f, size * 0.92f, fill);
            }
            canvas.restoreToCount(save);
        }

        @Override
        public void setAlpha(int alpha) {
            this.alpha = alpha;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            stroke.setColorFilter(colorFilter);
            fill.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return 64;
        }

        @Override
        public int getIntrinsicHeight() {
            return 64;
        }
    }

}
