package dev.codex.pixelaod;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.Build;

import android.os.Process;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PixelAodSettings {
    private static final String LEGACY_KEY_AOD_DISPLAY_MODE = "module_aod_display_mode";
    private static final String LEGACY_KEY_AOD_SCHEDULE_ENABLED = "aod_schedule_enabled";
    private static final String LEGACY_KEY_AOD_SCHEDULE_START_TIME = "aod_schedule_start_time";
    private static final String LEGACY_KEY_AOD_SCHEDULE_END_TIME = "aod_schedule_end_time";
    private static final String LEGACY_KEY_FORCE_ENGLISH_DATE = "force_english_date";
    public static final String PREFS = PixelAodSettingsSchema.PREFS;
    public static final String KEY_MODULE_ENABLED = PixelAodSettingsSchema.KEY_MODULE_ENABLED;
    public static final String KEY_CUSTOM_AOD = PixelAodSettingsSchema.KEY_CUSTOM_AOD;
    public static final String KEY_LOCKSCREEN_CLOCK = PixelAodSettingsSchema.KEY_LOCKSCREEN_CLOCK;
    public static final String KEY_LOCKSCREEN_NOTIFICATION_POLICY =
            PixelAodSettingsSchema.KEY_LOCKSCREEN_NOTIFICATION_POLICY;
    public static final String KEY_RAISE_LOCKSCREEN_NOTIFICATIONS =
            PixelAodSettingsSchema.KEY_RAISE_LOCKSCREEN_NOTIFICATIONS;
    public static final String KEY_LOCKSCREEN_NOTIFICATION_GAP =
            PixelAodSettingsSchema.KEY_LOCKSCREEN_NOTIFICATION_GAP;
    public static final String KEY_NON_LOCKSCREEN_AOD_TRANSITION =
            PixelAodSettingsSchema.KEY_NON_LOCKSCREEN_AOD_TRANSITION;
    public static final String KEY_WEATHER = PixelAodSettingsSchema.KEY_WEATHER;
    public static final String KEY_WEATHER_ALERTS = PixelAodSettingsSchema.KEY_WEATHER_ALERTS;
    public static final String KEY_WEATHER_FORECAST =
            PixelAodSettingsSchema.KEY_WEATHER_FORECAST;
    public static final String KEY_WEATHER_FORECAST_START_TIME =
            PixelAodSettingsSchema.KEY_WEATHER_FORECAST_START_TIME;
    public static final String KEY_WEATHER_FORECAST_END_TIME =
            PixelAodSettingsSchema.KEY_WEATHER_FORECAST_END_TIME;
    public static final String KEY_WEATHER_DATA_SOURCE = PixelAodSettingsSchema.KEY_WEATHER_DATA_SOURCE;
    public static final String WEATHER_DATA_SOURCE_AUTO = PixelAodSettingsSchema.WEATHER_DATA_SOURCE_AUTO;
    public static final String WEATHER_DATA_SOURCE_BREEZY = PixelAodSettingsSchema.WEATHER_DATA_SOURCE_BREEZY;
    public static final String WEATHER_DATA_SOURCE_SYSTEM = PixelAodSettingsSchema.WEATHER_DATA_SOURCE_SYSTEM;
    public static final String KEY_WEATHER_ICON_PACK = PixelAodSettingsSchema.KEY_WEATHER_ICON_PACK;
    public static final String WEATHER_ICON_PACK_BUILTIN_GOOGLE = PixelAodSettingsSchema.WEATHER_ICON_PACK_BUILTIN_GOOGLE;
    public static final String KEY_CALENDAR_EVENTS = PixelAodSettingsSchema.KEY_CALENDAR_EVENTS;
    public static final String KEY_CALENDAR_ICON_PACKAGE =
            PixelAodSettingsSchema.KEY_CALENDAR_ICON_PACKAGE;
    public static final String KEY_SMARTSPACE_TAP_ACTIONS =
            PixelAodSettingsSchema.KEY_SMARTSPACE_TAP_ACTIONS;
    public static final String KEY_FLASHLIGHT_SMARTSPACE =
            PixelAodSettingsSchema.KEY_FLASHLIGHT_SMARTSPACE;
    public static final String KEY_AOD_LIVE_UPDATES =
            PixelAodSettingsSchema.KEY_AOD_LIVE_UPDATES;
    public static final String KEY_NOTIFICATION_ICONS =
            PixelAodSettingsSchema.KEY_NOTIFICATION_ICONS;
    public static final String KEY_COLORED_NOTIFICATION_ICONS =
            PixelAodSettingsSchema.KEY_COLORED_NOTIFICATION_ICONS;
    public static final String KEY_NOTIFICATION_OVERFLOW_STYLE =
            PixelAodSettingsSchema.KEY_NOTIFICATION_OVERFLOW_STYLE;
    public static final String NOTIFICATION_OVERFLOW_STYLE_PLUS_COUNT =
            PixelAodSettingsSchema.NOTIFICATION_OVERFLOW_STYLE_PLUS_COUNT;
    public static final String NOTIFICATION_OVERFLOW_STYLE_DOT =
            PixelAodSettingsSchema.NOTIFICATION_OVERFLOW_STYLE_DOT;
    public static final String KEY_PIXEL_NOTIFICATION_PEEK =
            PixelAodSettingsSchema.KEY_PIXEL_NOTIFICATION_PEEK;
    public static final String KEY_PEEK_STYLE = PixelAodSettingsSchema.KEY_PEEK_STYLE;
    public static final String PEEK_STYLE_MATERIAL3 = PixelAodSettingsSchema.PEEK_STYLE_MATERIAL3;
    public static final String PEEK_STYLE_CLASSIC = PixelAodSettingsSchema.PEEK_STYLE_CLASSIC;
    public static final String KEY_PIXEL_FINGERPRINT_ICON =
            PixelAodSettingsSchema.KEY_PIXEL_FINGERPRINT_ICON;
    public static final String KEY_UDFPS_HDR_PRESS_EFFECT =
            PixelAodSettingsSchema.KEY_UDFPS_HDR_PRESS_EFFECT;
    public static final String KEY_UDFPS_SUCCESS_RIPPLE =
            PixelAodSettingsSchema.KEY_UDFPS_SUCCESS_RIPPLE;
    public static final String KEY_UDFPS_AOD_EXIT_ANIMATION =
            PixelAodSettingsSchema.KEY_UDFPS_AOD_EXIT_ANIMATION;
    public static final String KEY_UDFPS_RENDERER =
            PixelAodSettingsSchema.KEY_UDFPS_RENDERER;
    public static final String UDFPS_RENDERER_PRIMARY =
            PixelAodSettingsSchema.UDFPS_RENDERER_PRIMARY;
    public static final String UDFPS_RENDERER_LEGACY =
            PixelAodSettingsSchema.UDFPS_RENDERER_LEGACY;
    public static final String KEY_DEBUG_LOGGING = PixelAodSettingsSchema.KEY_DEBUG_LOGGING;
    public static final String KEY_AOD_WEIGHT = PixelAodSettingsSchema.KEY_AOD_WEIGHT;
    public static final String KEY_LOCKSCREEN_WEIGHT = PixelAodSettingsSchema.KEY_LOCKSCREEN_WEIGHT;
    public static final String KEY_CLOCK_WIDTH = PixelAodSettingsSchema.KEY_CLOCK_WIDTH;
    public static final String KEY_CLOCK_ROUNDNESS = PixelAodSettingsSchema.KEY_CLOCK_ROUNDNESS;
    public static final String KEY_CLOCK_STYLE = PixelAodSettingsSchema.KEY_CLOCK_STYLE;
    public static final String CLOCK_STYLE_ANDROID_17 =
            PixelAodSettingsSchema.CLOCK_STYLE_ANDROID_17;
    public static final String CLOCK_STYLE_CLASSIC = PixelAodSettingsSchema.CLOCK_STYLE_CLASSIC;
    public static final String KEY_CLOCK_COLOR_MODE = PixelAodSettingsSchema.KEY_CLOCK_COLOR_MODE;
    public static final String CLOCK_COLOR_MODE_DYNAMIC = PixelAodSettingsSchema.CLOCK_COLOR_MODE_DYNAMIC;
    public static final String CLOCK_COLOR_MODE_WHITE = PixelAodSettingsSchema.CLOCK_COLOR_MODE_WHITE;
    public static final float DEFAULT_CLOCK_WIDTH = PixelAodSettingsSchema.DEFAULT_CLOCK_WIDTH;
    public static final float DEFAULT_CLOCK_ROUNDNESS = PixelAodSettingsSchema.DEFAULT_CLOCK_ROUNDNESS;
    public static final String KEY_DISABLE_BURN_IN_OFFSET =
            PixelAodSettingsSchema.KEY_DISABLE_BURN_IN_OFFSET;
    public static final String KEY_POCKET_MODE = PixelAodSettingsSchema.KEY_POCKET_MODE;
    public static final String KEY_POWER_SAVING_NOTIFICATION_AOD =
            PixelAodSettingsSchema.KEY_POWER_SAVING_NOTIFICATION_AOD;
    public static final String KEY_POWER_SAVING_CHARGING_AOD =
            PixelAodSettingsSchema.KEY_POWER_SAVING_CHARGING_AOD;
    public static final String KEY_LANGUAGE = PixelAodSettingsSchema.KEY_LANGUAGE;
    public static final String NON_LOCKSCREEN_AOD_TRANSITION_ANIMATED =
            PixelAodSettingsSchema.NON_LOCKSCREEN_AOD_TRANSITION_ANIMATED;
    public static final String NON_LOCKSCREEN_AOD_TRANSITION_DIRECT_FINAL =
            PixelAodSettingsSchema.NON_LOCKSCREEN_AOD_TRANSITION_DIRECT_FINAL;
    public static final String LANGUAGE_SYSTEM = PixelAodSettingsSchema.LANGUAGE_SYSTEM;
    public static final String LANGUAGE_CHINESE = PixelAodSettingsSchema.LANGUAGE_CHINESE;
    public static final String LANGUAGE_ENGLISH = PixelAodSettingsSchema.LANGUAGE_ENGLISH;
    public static final float DEFAULT_AOD_WEIGHT = PixelAodSettingsSchema.DEFAULT_AOD_WEIGHT;
    public static final float DEFAULT_LOCKSCREEN_WEIGHT =
            PixelAodSettingsSchema.DEFAULT_LOCKSCREEN_WEIGHT;
    public static final float DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP =
            PixelAodSettingsSchema.DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP;
    private static final Map<String, String> CACHE = new HashMap<>();
    private static long lastLoadMillis;
    private static int cachedUserId = Integer.MIN_VALUE;
    private static boolean hasWarmSnapshot;
    private static final long CACHE_TTL_MILLIS = 2_000L;
    private static final AtomicBoolean ASYNC_RELOAD_IN_FLIGHT = new AtomicBoolean(false);
    private static final ExecutorService RELOAD_EXECUTOR =
            Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(() -> {
                    try {
                        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                    } catch (Throwable ignored) {
                    }
                    runnable.run();
                }, "PixelAodSettingsReload");
                thread.setDaemon(true);
                return thread;
            });

    private PixelAodSettings() {
    }

    public static boolean getBoolean(Context context, String key, boolean fallback) {
        if (isAlwaysEnabledKey(key)) {
            return true;
        }
        String value = getValue(context, key);
        return value == null ? defaultBoolean(key, fallback) : Boolean.parseBoolean(value);
    }

    public static boolean isAlwaysEnabledKey(String key) {
        return PixelAodSettingsSchema.isAlwaysEnabledKey(key);
    }

    public static boolean requiresSystemUiRestart(String key) {
        return PixelAodSettingsSchema.requiresSystemUiRestart(key);
    }

    public static boolean defaultBoolean(String key, boolean fallback) {
        return PixelAodSettingsSchema.booleanDefault(key, fallback);
    }

    public static String defaultString(String key, String fallback) {
        return PixelAodSettingsSchema.stringDefault(key, fallback);
    }

    public static float defaultFloat(String key, float fallback) {
        return PixelAodSettingsSchema.floatDefault(key, fallback);
    }

    public static boolean normalizeAlwaysEnabledPreferences(SharedPreferences prefs) {
        if (prefs == null) {
            return false;
        }
        boolean changed = false;
        SharedPreferences.Editor editor = null;
        if (!prefs.getBoolean(KEY_NOTIFICATION_ICONS,
                defaultBoolean(KEY_NOTIFICATION_ICONS, true))) {
            editor = prefs.edit();
            editor.putBoolean(KEY_NOTIFICATION_ICONS, true);
            changed = true;
        }
        if (!prefs.getBoolean(KEY_POCKET_MODE, defaultBoolean(KEY_POCKET_MODE, true))) {
            if (editor == null) {
                editor = prefs.edit();
            }
            editor.putBoolean(KEY_POCKET_MODE, true);
            changed = true;
        }
        if (prefs.contains(LEGACY_KEY_AOD_DISPLAY_MODE)
                || prefs.contains(LEGACY_KEY_AOD_SCHEDULE_ENABLED)
                || prefs.contains(LEGACY_KEY_AOD_SCHEDULE_START_TIME)
                || prefs.contains(LEGACY_KEY_AOD_SCHEDULE_END_TIME)
                || prefs.contains(LEGACY_KEY_FORCE_ENGLISH_DATE)) {
            if (editor == null) {
                editor = prefs.edit();
            }
            editor.remove(LEGACY_KEY_AOD_DISPLAY_MODE);
            editor.remove(LEGACY_KEY_AOD_SCHEDULE_ENABLED);
            editor.remove(LEGACY_KEY_AOD_SCHEDULE_START_TIME);
            editor.remove(LEGACY_KEY_AOD_SCHEDULE_END_TIME);
            editor.remove(LEGACY_KEY_FORCE_ENGLISH_DATE);
            changed = true;
        }
        return !changed || (editor != null && editor.commit());
    }

    public static String getString(Context context, String key, String fallback) {
        String value = getValue(context, key);
        return value == null ? defaultString(key, fallback) : value;
    }

    public static boolean isClassicClockStyle(Context context) {
        return CLOCK_STYLE_CLASSIC.equals(getString(
                context, KEY_CLOCK_STYLE, CLOCK_STYLE_ANDROID_17));
    }

    public static boolean isClassicPeekStyle(Context context) {
        return PEEK_STYLE_CLASSIC.equals(getString(
                context, KEY_PEEK_STYLE, PEEK_STYLE_MATERIAL3));
    }

    public static float getFloat(Context context, String key, float fallback) {
        String value = getValue(context, key);
        if (value == null) {
            return defaultFloat(key, fallback);
        }
        try {
            return Float.parseFloat(value);
        } catch (NumberFormatException ignored) {
            return defaultFloat(key, fallback);
        }
    }

    public static int getIntFromFloat(Context context, String key, float fallback,
            int min, int max) {
        int value = Math.round(getFloat(context, key, fallback));
        return Math.max(min, Math.min(max, value));
    }

    public static void refresh(Context context) {
        load(context, true, SelectedUserScope.resolveSelectedUserId());
    }

    static void onSelectedUserChanged(Context context, int userId, String source) {
        int normalizedUserId = Math.max(0, userId);
        synchronized (CACHE) {
            CACHE.clear();
            cachedUserId = normalizedUserId;
            lastLoadMillis = 0L;
            hasWarmSnapshot = false;
        }
        load(context, true, normalizedUserId);
        PixelAodLog.i("Pixel AOD selected-user settings switched user=" + normalizedUserId
                + " source=" + (source != null ? source : "unknown"));
    }

    static boolean shouldDispatchAsyncRefresh(boolean force, boolean warmSnapshot,
            boolean sameUser, boolean ttlExpired) {
        return !force && warmSnapshot && sameUser && ttlExpired;
    }

    static int cachedUserIdForDiagnostics() {
        synchronized (CACHE) {
            return cachedUserId;
        }
    }

    public static SharedPreferences getSharedPreferences(Context context) {
        Context storage = storageContext(context);
        return storage.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String getValue(Context context, String key) {
        load(context, false, SelectedUserScope.resolveSelectedUserId());
        synchronized (CACHE) {
            return CACHE.get(key);
        }
    }

    private static void load(Context context, boolean force, int requestedUserId) {
        if (context == null) {
            return;
        }
        int userId = Math.max(0, requestedUserId);
        long now = android.os.SystemClock.uptimeMillis();
        boolean dispatchAsync = false;
        synchronized (CACHE) {
            boolean sameUser = cachedUserId == userId;
            if (!sameUser) {
                // Clear before querying so a temporarily unavailable target-user provider can never
                // leak the previous user's presentation preferences through the cache.
                CACHE.clear();
                cachedUserId = userId;
                lastLoadMillis = 0L;
                hasWarmSnapshot = false;
            }
            boolean ttlExpired = now - lastLoadMillis >= CACHE_TTL_MILLIS;
            if (!force && !ttlExpired) {
                return;
            }
            if (shouldDispatchAsyncRefresh(force, hasWarmSnapshot, sameUser, ttlExpired)) {
                lastLoadMillis = now;
                dispatchAsync = true;
            } else {
                lastLoadMillis = now;
            }
        }
        if (dispatchAsync) {
            if (ASYNC_RELOAD_IN_FLIGHT.compareAndSet(false, true)) {
                Context appCtx = context.getApplicationContext() != null
                        ? context.getApplicationContext() : context;
                RELOAD_EXECUTOR.execute(() -> {
                    try {
                        queryAndStore(appCtx, userId);
                    } finally {
                        ASYNC_RELOAD_IN_FLIGHT.set(false);
                    }
                });
            }
            return;
        }
        queryAndStore(context, userId);
    }

    private static void queryAndStore(Context context, int userId) {
        HashMap<String, String> values = new HashMap<>();
        android.net.Uri queryUri = SelectedUserScope.settingsUriForUser(
                context, PixelAodSettingsProvider.URI, userId);
        try (Cursor cursor = context.getContentResolver().query(
                queryUri, null, null, null, null)) {
            if (cursor == null) {
                return;
            }
            int keyIndex = cursor.getColumnIndex("key");
            int valueIndex = cursor.getColumnIndex("value");
            while (cursor.moveToNext()) {
                if (keyIndex >= 0 && valueIndex >= 0) {
                    values.put(cursor.getString(keyIndex), cursor.getString(valueIndex));
                }
            }
        } catch (Throwable ignored) {
            return;
        }
        synchronized (CACHE) {
            if (cachedUserId != userId) {
                return;
            }
            CACHE.clear();
            CACHE.putAll(values);
            hasWarmSnapshot = true;
        }
        PixelAodLog.setDebugEnabled(Boolean.parseBoolean(
                values.getOrDefault(KEY_DEBUG_LOGGING,
                        Boolean.toString(defaultBoolean(KEY_DEBUG_LOGGING, false)))));
    }

    private static Context storageContext(Context context) {
        if (context == null || Build.VERSION.SDK_INT < 24) {
            return context;
        }
        Context directBootContext = context.createDeviceProtectedStorageContext();
        if (directBootContext == null) {
            return context;
        }
        try {
            directBootContext.moveSharedPreferencesFrom(context, PREFS);
        } catch (Throwable ignored) {
            // The credential-encrypted store may be locked during early SystemUI startup.
        }
        return directBootContext;
    }
}
