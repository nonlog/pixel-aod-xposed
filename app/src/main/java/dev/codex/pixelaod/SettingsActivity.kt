@file:OptIn(ExperimentalMaterial3Api::class)
package dev.codex.pixelaod

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import java.util.Locale

private const val BREEZY_READ_PROVIDER_PERMISSION = "org.breezyweather.READ_PROVIDER"
private const val REQUEST_BREEZY_WEATHER_RELAY =
    "dev.codex.pixelaod.REQUEST_BREEZY_WEATHER_RELAY"
private val SettingsExpressiveDecelerateEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private enum class ClockDialTarget {
    FORECAST_START,
    FORECAST_END
}

private enum class SettingsPage {
    HOME,
    AOD,
    CLOCK,
    FINGERPRINT,
    AT_A_GLANCE,
    LOCKSCREEN,
    SYSTEM
}

class SettingsActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(applyLanguage(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (normalizeAlwaysOnSettings(this)) {
            PixelAodSettings.refresh(this)
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        val isSystemDark = resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !isSystemDark
        controller.isAppearanceLightNavigationBars = !isSystemDark
        setContent {
            PixelAodSettingsScreen(onLanguageChanged = { recreate() })
        }
    }

    companion object {
        fun applyLanguage(base: Context): Context {
            val lang = PixelAodSettings.getSharedPreferences(base)
                .getString(
                    PixelAodSettings.KEY_LANGUAGE,
                    PixelAodSettings.defaultString(
                        PixelAodSettings.KEY_LANGUAGE,
                        PixelAodSettings.LANGUAGE_SYSTEM
                    )
                )
                ?: PixelAodSettings.LANGUAGE_SYSTEM
            val locale = when (lang) {
                PixelAodSettings.LANGUAGE_CHINESE -> Locale.SIMPLIFIED_CHINESE
                PixelAodSettings.LANGUAGE_ENGLISH -> Locale.ENGLISH
                else -> return base
            }
            Locale.setDefault(locale)
            val config = Configuration(base.resources.configuration)
            config.setLocale(locale)
            return base.createConfigurationContext(config)
        }
    }
}

private fun normalizeAlwaysOnSettings(context: Context): Boolean {
    val prefs = PixelAodSettings.getSharedPreferences(context)
    return PixelAodSettings.normalizeAlwaysEnabledPreferences(prefs)
}

private fun updateModuleBooleanSetting(context: Context, key: String, value: Boolean) {
    val values = ContentValues().apply {
        put("key", key)
        put("value", value)
    }
    val updated = try {
        context.contentResolver.update(PixelAodSettingsProvider.URI, values, null, null)
    } catch (_: Throwable) {
        0
    }
    if (updated > 0) {
        return
    }
    PixelAodSettings.getSharedPreferences(context).edit().putBoolean(key, value).apply()
    PixelAodSettings.refresh(context)
    context.contentResolver.notifyChange(PixelAodSettingsProvider.URI, null)
}

private fun requestBreezyWeatherRefresh(context: Context) {
    context.sendBroadcast(
        Intent(REQUEST_BREEZY_WEATHER_RELAY).setPackage(context.packageName)
    )
}

private fun updateModuleFloatSetting(context: Context, key: String, value: Float) {
    val values = ContentValues().apply {
        put("key", key)
        put("value", value)
    }
    val updated = try {
        context.contentResolver.update(PixelAodSettingsProvider.URI, values, null, null)
    } catch (_: Throwable) {
        0
    }
    if (updated > 0) {
        return
    }
    PixelAodSettings.getSharedPreferences(context).edit().putFloat(key, value).apply()
    PixelAodSettings.refresh(context)
    context.contentResolver.notifyChange(PixelAodSettingsProvider.URI, null)
}

private fun updateModuleStringSetting(context: Context, key: String, value: String) {
    val values = ContentValues().apply {
        put("key", key)
        put("value", value)
    }
    val updated = try {
        context.contentResolver.update(PixelAodSettingsProvider.URI, values, null, null)
    } catch (_: Throwable) {
        0
    }
    if (updated > 0) {
        return
    }
    PixelAodSettings.getSharedPreferences(context).edit().putString(key, value).apply()
    PixelAodSettings.refresh(context)
    context.contentResolver.notifyChange(PixelAodSettingsProvider.URI, null)
}

private fun android.content.SharedPreferences.schemaBoolean(key: String, fallback: Boolean): Boolean {
    return getBoolean(key, PixelAodSettings.defaultBoolean(key, fallback))
}

private fun android.content.SharedPreferences.schemaString(key: String, fallback: String): String {
    return getString(key, PixelAodSettings.defaultString(key, fallback))
        ?: PixelAodSettings.defaultString(key, fallback)
}

private fun android.content.SharedPreferences.schemaFloat(key: String, fallback: Float): Float {
    return getFloat(key, PixelAodSettings.defaultFloat(key, fallback))
}

@Composable
private fun PixelAodSettingsScreen(onLanguageChanged: () -> Unit) {
    PixelAodTheme {
        SettingsContent(onLanguageChanged = onLanguageChanged)
    }
}

@Composable
private fun SettingsContent(
    onLanguageChanged: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = remember { PixelAodSettings.getSharedPreferences(context) }

    val moduleEnabled = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_MODULE_ENABLED, true))
    }
    val pixelNotificationPeek = remember {
        mutableStateOf(
            prefs.schemaBoolean(PixelAodSettings.KEY_PIXEL_NOTIFICATION_PEEK, true)
        )
    }
    val notificationOverflowStyle = remember {
        mutableStateOf(
            prefs.schemaString(
                PixelAodSettings.KEY_NOTIFICATION_OVERFLOW_STYLE,
                PixelAodSettings.NOTIFICATION_OVERFLOW_STYLE_PLUS_COUNT
            )
        )
    }
    val coloredNotificationIcons = remember {
        mutableStateOf(
            prefs.schemaBoolean(PixelAodSettings.KEY_COLORED_NOTIFICATION_ICONS, false)
        )
    }
    val aodLiveUpdates = remember {
        mutableStateOf(
            prefs.schemaBoolean(PixelAodSettings.KEY_AOD_LIVE_UPDATES, false)
        )
    }
    val powerSavingNotificationAod = remember {
        mutableStateOf(
            prefs.schemaBoolean(PixelAodSettings.KEY_POWER_SAVING_NOTIFICATION_AOD, true)
        )
    }
    val powerSavingChargingAod = remember {
        mutableStateOf(
            prefs.schemaBoolean(PixelAodSettings.KEY_POWER_SAVING_CHARGING_AOD, true)
        )
    }
    val nonLockscreenAodTransition = remember {
        mutableStateOf(
            prefs.schemaString(
                PixelAodSettings.KEY_NON_LOCKSCREEN_AOD_TRANSITION,
                PixelAodSettings.NON_LOCKSCREEN_AOD_TRANSITION_ANIMATED
            )
        )
    }
    val weather = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_WEATHER, true))
    }
    val weatherDataSource = remember {
        mutableStateOf(
            prefs.schemaString(
                PixelAodSettings.KEY_WEATHER_DATA_SOURCE,
                PixelAodSettings.WEATHER_DATA_SOURCE_AUTO
            )
        )
    }
    val weatherAlerts = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_WEATHER_ALERTS, false))
    }
    val weatherForecast = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_WEATHER_FORECAST, false))
    }
    val weatherForecastStartTime = remember {
        mutableStateOf(
            prefs.schemaString(PixelAodSettings.KEY_WEATHER_FORECAST_START_TIME, "21:00")
        )
    }
    val weatherForecastEndTime = remember {
        mutableStateOf(
            prefs.schemaString(PixelAodSettings.KEY_WEATHER_FORECAST_END_TIME, "23:30")
        )
    }
    val pendingBreezyWeatherFeature = remember { mutableStateOf<String?>(null) }
    val calendarEvents = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_CALENDAR_EVENTS, false))
    }
    val smartspaceTapActions = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_SMARTSPACE_TAP_ACTIONS, true))
    }
    val flashlightSmartspace = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_FLASHLIGHT_SMARTSPACE, true))
    }
    val lockscreenPolicy = remember {
        mutableStateOf(
            prefs.schemaBoolean(PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_POLICY, true)
        )
    }
    val raiseLockscreenNotifications = remember {
        mutableStateOf(
            prefs.schemaBoolean(PixelAodSettings.KEY_RAISE_LOCKSCREEN_NOTIFICATIONS, true)
        )
    }
    val lockscreenNotificationGap = remember {
        mutableFloatStateOf(
            prefs.schemaFloat(
                PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_GAP,
                PixelAodSettings.DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP
            )
        )
    }
    val debugLogging = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_DEBUG_LOGGING, false))
    }
    val pixelFingerprintIcon = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_PIXEL_FINGERPRINT_ICON, false))
    }
    val udfpsHdrPressEffect = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_UDFPS_HDR_PRESS_EFFECT, true))
    }
    val udfpsSuccessRipple = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_UDFPS_SUCCESS_RIPPLE, true))
    }
    val udfpsAodExitAnimation = remember {
        mutableStateOf(prefs.schemaBoolean(PixelAodSettings.KEY_UDFPS_AOD_EXIT_ANIMATION, true))
    }
    val weatherIconPack = remember {
        val raw = prefs.schemaString(PixelAodSettings.KEY_WEATHER_ICON_PACK, "")
        mutableStateOf(if (raw == PixelAodSettings.WEATHER_ICON_PACK_BUILTIN_GOOGLE) "" else raw)
    }
    val language = remember {
        mutableStateOf(
            prefs.schemaString(PixelAodSettings.KEY_LANGUAGE, PixelAodSettings.LANGUAGE_SYSTEM)
        )
    }
    val aodWeight = remember {
        mutableFloatStateOf(
            prefs.schemaFloat(PixelAodSettings.KEY_AOD_WEIGHT, PixelAodSettings.DEFAULT_AOD_WEIGHT)
        )
    }
    val lockscreenWeight = remember {
        mutableFloatStateOf(
            prefs.schemaFloat(
                PixelAodSettings.KEY_LOCKSCREEN_WEIGHT,
                PixelAodSettings.DEFAULT_LOCKSCREEN_WEIGHT
            )
        )
    }
    val clockWidth = remember {
        mutableFloatStateOf(
            prefs.schemaFloat(
                PixelAodSettings.KEY_CLOCK_WIDTH,
                PixelAodSettings.DEFAULT_CLOCK_WIDTH
            )
        )
    }
    val clockRoundness = remember {
        mutableFloatStateOf(
            prefs.schemaFloat(
                PixelAodSettings.KEY_CLOCK_ROUNDNESS,
                PixelAodSettings.DEFAULT_CLOCK_ROUNDNESS
            )
        )
    }
    val clockStyle = remember {
        mutableStateOf(
            prefs.schemaString(
                PixelAodSettings.KEY_CLOCK_STYLE,
                PixelAodSettings.CLOCK_STYLE_ANDROID_17
            )
        )
    }
    val peekStyle = remember {
        mutableStateOf(
            prefs.schemaString(
                PixelAodSettings.KEY_PEEK_STYLE,
                PixelAodSettings.PEEK_STYLE_MATERIAL3
            )
        )
    }
    val clockColorMode = remember {
        mutableStateOf(
            prefs.schemaString(
                PixelAodSettings.KEY_CLOCK_COLOR_MODE,
                PixelAodSettings.CLOCK_COLOR_MODE_DYNAMIC
            )
        )
    }

    var showClockDial by remember { mutableStateOf(false) }
    var clockDialTarget by remember { mutableStateOf(ClockDialTarget.FORECAST_START) }
    var clockDialTitle by remember { mutableStateOf("") }
    var clockDialHour by remember { mutableIntStateOf(22) }
    var clockDialMinute by remember { mutableIntStateOf(0) }

    val forecastStartTimeLabel = stringResource(R.string.title_weather_forecast_start_time)
    val forecastEndTimeLabel = stringResource(R.string.title_weather_forecast_end_time)

    val showClockDialPicker: (ClockDialTarget, String) -> Unit = { target, currentTime ->
        val parts = currentTime.split(":")
        val defaultHour = when (target) {
            ClockDialTarget.FORECAST_START -> 21
            ClockDialTarget.FORECAST_END -> 23
        }
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: defaultHour
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
        clockDialTarget = target
        clockDialTitle = when (target) {
            ClockDialTarget.FORECAST_START -> forecastStartTimeLabel
            ClockDialTarget.FORECAST_END -> forecastEndTimeLabel
        }
        clockDialHour = hour
        clockDialMinute = minute
        showClockDial = true
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            calendarEvents.value = true
            updateModuleBooleanSetting(context, PixelAodSettings.KEY_CALENDAR_EVENTS, true)
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.calendar_permission_denied),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val breezyWeatherPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val requestedFeature = ContextualAtAGlancePermission.normalizeFeatureKey(
            pendingBreezyWeatherFeature.value
        )
        pendingBreezyWeatherFeature.value = null
        if (granted && requestedFeature == ContextualAtAGlancePermission.WEATHER_ALERTS) {
            weatherAlerts.value = true
            updateModuleBooleanSetting(context, PixelAodSettings.KEY_WEATHER_ALERTS, true)
            requestBreezyWeatherRefresh(context)
        } else if (granted && requestedFeature == ContextualAtAGlancePermission.WEATHER_FORECAST) {
            weatherForecast.value = true
            updateModuleBooleanSetting(context, PixelAodSettings.KEY_WEATHER_FORECAST, true)
            requestBreezyWeatherRefresh(context)
        } else if (!granted && requestedFeature.isNotEmpty()) {
            Toast.makeText(
                context,
                context.getString(
                    if (requestedFeature == ContextualAtAGlancePermission.WEATHER_FORECAST) {
                        R.string.weather_forecast_permission_denied
                    } else {
                        R.string.weather_alert_permission_denied
                    }
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    var showLanguageDialog by remember { mutableStateOf(false) }
    var showWeatherDataSourceDialog by remember { mutableStateOf(false) }
    var showIconPackDialog by remember { mutableStateOf(false) }
    var showNotificationOverflowStyleDialog by remember { mutableStateOf(false) }
    var showNonLockscreenTransitionDialog by remember { mutableStateOf(false) }
    var showClockStyleDialog by remember { mutableStateOf(false) }
    var showPeekStyleDialog by remember { mutableStateOf(false) }
    var showClockColorModeDialog by remember { mutableStateOf(false) }
    var showResetAllDialog by remember { mutableStateOf(false) }
    var showTestNotificationsDialog by remember { mutableStateOf(false) }
    var pendingTestNotifPreset by remember { mutableStateOf<Pair<String, String>?>(null) }
    val postNotificationsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingTestNotifPreset
        pendingTestNotifPreset = null
        if (granted && pending != null) {
            TestNotificationReceiver.schedulePreset(context, pending.first, 5_000L)
            Toast.makeText(
                context,
                context.getString(R.string.toast_test_notif_scheduled, pending.second),
                Toast.LENGTH_SHORT
            ).show()
        } else if (!granted) {
            Toast.makeText(
                context,
                context.getString(R.string.toast_test_notif_permission),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    var checkingUpdates by remember { mutableStateOf(false) }
    var updateCheckResult by remember { mutableStateOf<ModuleUpdatePolicy.CheckResult?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    var currentPageName by rememberSaveable { mutableStateOf(SettingsPage.HOME.name) }
    val currentPage = remember(currentPageName) { SettingsPage.valueOf(currentPageName) }
    val navigate: (SettingsPage) -> Unit = { page -> currentPageName = page.name }
    val navigateAod: () -> Unit = { currentPageName = SettingsPage.AOD.name }
    val selectedBottomPage = when (currentPage) {
        SettingsPage.HOME -> SettingsPage.HOME
        SettingsPage.AOD,
        SettingsPage.CLOCK,
        SettingsPage.FINGERPRINT,
        SettingsPage.AT_A_GLANCE,
        SettingsPage.LOCKSCREEN -> SettingsPage.AOD
        SettingsPage.SYSTEM -> SettingsPage.SYSTEM
    }
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    val versionCode = remember(context) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        }.getOrNull() ?: 0L
    }
    val availablePacks = remember(context) { getAvailableIconPacks(context) }
    val currentWeatherIconLabel = availablePacks
        .find { it.first == weatherIconPack.value }
        ?.second
        ?: stringResource(R.string.default_weather_icon_pack)

    val bottomItems = listOf(
        PixelAodBottomItem(SettingsPage.HOME.name, stringResource(R.string.nav_home), Icons.Outlined.Home),
        PixelAodBottomItem(SettingsPage.AOD.name, stringResource(R.string.nav_aod), Icons.Outlined.Tune),
        PixelAodBottomItem(SettingsPage.SYSTEM.name, stringResource(R.string.nav_system_ui), Icons.Outlined.Android)
    )
    val bottomBar: @Composable () -> Unit = {
        PixelAodBottomBar(
            items = bottomItems,
            selectedValue = selectedBottomPage.name,
            onSelected = { currentPageName = it }
        )
    }

    BackHandler(enabled = currentPage != SettingsPage.HOME) {
        currentPageName = when (currentPage) {
            SettingsPage.CLOCK,
            SettingsPage.FINGERPRINT,
            SettingsPage.AT_A_GLANCE,
            SettingsPage.LOCKSCREEN -> SettingsPage.AOD.name
            else -> SettingsPage.HOME.name
        }
    }

    val surfaces = PixelAodDesignSystem.surfaces
    val resetShortLabel = stringResource(R.string.action_reset_short)
    val triggerUpdateCheck: () -> Unit = {
        if (!checkingUpdates) {
            checkingUpdates = true
            val mainHandler = Handler(Looper.getMainLooper())
            val installedVersion = versionName
            Thread {
                val result = ModuleUpdatePolicy.checkForUpdates(
                    installedVersion,
                    Build.VERSION.SDK_INT,
                    Build.MODEL ?: ""
                )
                mainHandler.post {
                    checkingUpdates = false
                    updateCheckResult = result
                    when (result.status) {
                        ModuleUpdatePolicy.Status.UPDATE_AVAILABLE,
                        ModuleUpdatePolicy.Status.UP_TO_DATE -> showUpdateDialog = true
                        ModuleUpdatePolicy.Status.ERROR -> Toast.makeText(
                            context,
                            context.getString(R.string.status_update_failed, result.errorMessage),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }.start()
        }
    }

    val resetPageToDefaults: (SettingsPage) -> Unit = { page ->
        when (page) {
            SettingsPage.AOD -> {
                val peekDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_PIXEL_NOTIFICATION_PEEK, true
                )
                val peekStyleDefault = PixelAodSettings.defaultString(
                    PixelAodSettings.KEY_PEEK_STYLE,
                    PixelAodSettings.PEEK_STYLE_MATERIAL3
                )
                val overflowDefault = PixelAodSettings.defaultString(
                    PixelAodSettings.KEY_NOTIFICATION_OVERFLOW_STYLE,
                    PixelAodSettings.NOTIFICATION_OVERFLOW_STYLE_PLUS_COUNT
                )
                val psNotifDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_POWER_SAVING_NOTIFICATION_AOD, true
                )
                val coloredIconsDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_COLORED_NOTIFICATION_ICONS, false
                )
                val liveUpdatesDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_AOD_LIVE_UPDATES, false
                )
                val psChargeDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_POWER_SAVING_CHARGING_AOD, true
                )
                pixelNotificationPeek.value = peekDefault
                peekStyle.value = peekStyleDefault
                notificationOverflowStyle.value = overflowDefault
                coloredNotificationIcons.value = coloredIconsDefault
                aodLiveUpdates.value = liveUpdatesDefault
                powerSavingNotificationAod.value = psNotifDefault
                powerSavingChargingAod.value = psChargeDefault
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_PIXEL_NOTIFICATION_PEEK, peekDefault)
                updateModuleStringSetting(context, PixelAodSettings.KEY_PEEK_STYLE, peekStyleDefault)
                updateModuleStringSetting(context, PixelAodSettings.KEY_NOTIFICATION_OVERFLOW_STYLE, overflowDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_COLORED_NOTIFICATION_ICONS, coloredIconsDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_AOD_LIVE_UPDATES, liveUpdatesDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_POWER_SAVING_NOTIFICATION_AOD, psNotifDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_POWER_SAVING_CHARGING_AOD, psChargeDefault)
            }
            SettingsPage.CLOCK -> {
                val clockStyleDefault = PixelAodSettings.defaultString(
                    PixelAodSettings.KEY_CLOCK_STYLE,
                    PixelAodSettings.CLOCK_STYLE_ANDROID_17
                )
                val aodW = PixelAodSettings.DEFAULT_AOD_WEIGHT
                val lsW = PixelAodSettings.DEFAULT_LOCKSCREEN_WEIGHT
                val widthW = PixelAodSettings.DEFAULT_CLOCK_WIDTH
                val roundW = PixelAodSettings.DEFAULT_CLOCK_ROUNDNESS
                val colorDefault = PixelAodSettings.defaultString(
                    PixelAodSettings.KEY_CLOCK_COLOR_MODE,
                    PixelAodSettings.CLOCK_COLOR_MODE_DYNAMIC
                )
                val transDefault = PixelAodSettings.defaultString(
                    PixelAodSettings.KEY_NON_LOCKSCREEN_AOD_TRANSITION,
                    PixelAodSettings.NON_LOCKSCREEN_AOD_TRANSITION_ANIMATED
                )
                clockStyle.value = clockStyleDefault
                aodWeight.floatValue = aodW
                lockscreenWeight.floatValue = lsW
                clockWidth.floatValue = widthW
                clockRoundness.floatValue = roundW
                clockColorMode.value = colorDefault
                nonLockscreenAodTransition.value = transDefault
                updateModuleStringSetting(context, PixelAodSettings.KEY_CLOCK_STYLE, clockStyleDefault)
                updateModuleFloatSetting(context, PixelAodSettings.KEY_AOD_WEIGHT, aodW)
                updateModuleFloatSetting(context, PixelAodSettings.KEY_LOCKSCREEN_WEIGHT, lsW)
                updateModuleFloatSetting(context, PixelAodSettings.KEY_CLOCK_WIDTH, widthW)
                updateModuleFloatSetting(context, PixelAodSettings.KEY_CLOCK_ROUNDNESS, roundW)
                updateModuleStringSetting(context, PixelAodSettings.KEY_CLOCK_COLOR_MODE, colorDefault)
                updateModuleStringSetting(context, PixelAodSettings.KEY_NON_LOCKSCREEN_AOD_TRANSITION, transDefault)
            }
            SettingsPage.FINGERPRINT -> {
                val fpDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_PIXEL_FINGERPRINT_ICON, false
                )
                val hdrDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_UDFPS_HDR_PRESS_EFFECT, true
                )
                val rippleDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_UDFPS_SUCCESS_RIPPLE, true
                )
                val exitDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_UDFPS_AOD_EXIT_ANIMATION, true
                )
                pixelFingerprintIcon.value = fpDefault
                udfpsHdrPressEffect.value = hdrDefault
                udfpsSuccessRipple.value = rippleDefault
                udfpsAodExitAnimation.value = exitDefault
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_PIXEL_FINGERPRINT_ICON, fpDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_UDFPS_HDR_PRESS_EFFECT, hdrDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_UDFPS_SUCCESS_RIPPLE, rippleDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_UDFPS_AOD_EXIT_ANIMATION, exitDefault)
            }
            SettingsPage.AT_A_GLANCE -> {
                val weatherDefault = PixelAodSettings.defaultBoolean(PixelAodSettings.KEY_WEATHER, true)
                val sourceDefault = PixelAodSettings.defaultString(
                    PixelAodSettings.KEY_WEATHER_DATA_SOURCE,
                    PixelAodSettings.WEATHER_DATA_SOURCE_AUTO
                )
                val packDefault = ""
                val forecastDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_WEATHER_FORECAST, false
                )
                val startDefault = PixelAodSettings.defaultString(
                    PixelAodSettings.KEY_WEATHER_FORECAST_START_TIME, "21:00"
                )
                val endDefault = PixelAodSettings.defaultString(
                    PixelAodSettings.KEY_WEATHER_FORECAST_END_TIME, "23:30"
                )
                val alertsDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_WEATHER_ALERTS, false
                )
                val calendarDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_CALENDAR_EVENTS, false
                )
                val tapActionsDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_SMARTSPACE_TAP_ACTIONS, true
                )
                val flashlightDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_FLASHLIGHT_SMARTSPACE, true
                )
                weather.value = weatherDefault
                weatherDataSource.value = sourceDefault
                weatherIconPack.value = packDefault
                weatherForecast.value = forecastDefault
                weatherForecastStartTime.value = startDefault
                weatherForecastEndTime.value = endDefault
                weatherAlerts.value = alertsDefault
                calendarEvents.value = calendarDefault
                smartspaceTapActions.value = tapActionsDefault
                flashlightSmartspace.value = flashlightDefault
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_WEATHER, weatherDefault)
                updateModuleStringSetting(context, PixelAodSettings.KEY_WEATHER_DATA_SOURCE, sourceDefault)
                updateModuleStringSetting(context, PixelAodSettings.KEY_WEATHER_ICON_PACK, packDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_WEATHER_FORECAST, forecastDefault)
                updateModuleStringSetting(context, PixelAodSettings.KEY_WEATHER_FORECAST_START_TIME, startDefault)
                updateModuleStringSetting(context, PixelAodSettings.KEY_WEATHER_FORECAST_END_TIME, endDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_WEATHER_ALERTS, alertsDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_CALENDAR_EVENTS, calendarDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_SMARTSPACE_TAP_ACTIONS, tapActionsDefault)
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_FLASHLIGHT_SMARTSPACE, flashlightDefault)
                requestBreezyWeatherRefresh(context)
            }
            SettingsPage.LOCKSCREEN -> {
                val policyDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_POLICY, true
                )
                val raiseDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_RAISE_LOCKSCREEN_NOTIFICATIONS, true
                )
                val gapDefault = PixelAodSettings.DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP
                lockscreenPolicy.value = policyDefault
                raiseLockscreenNotifications.value = raiseDefault
                lockscreenNotificationGap.floatValue = gapDefault
                updateModuleBooleanSetting(
                    context, PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_POLICY, policyDefault
                )
                updateModuleBooleanSetting(
                    context, PixelAodSettings.KEY_RAISE_LOCKSCREEN_NOTIFICATIONS, raiseDefault
                )
                updateModuleFloatSetting(
                    context, PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_GAP, gapDefault
                )
            }
            else -> Unit
        }
    }
    val weatherSourceSegments = listOf(
        PixelAodSelectionOption(
            PixelAodSettings.WEATHER_DATA_SOURCE_AUTO,
            stringResource(R.string.weather_source_auto)
        ),
        PixelAodSelectionOption(
            PixelAodSettings.WEATHER_DATA_SOURCE_SYSTEM,
            stringResource(R.string.weather_source_system)
        ),
        PixelAodSelectionOption(
            PixelAodSettings.WEATHER_DATA_SOURCE_BREEZY,
            stringResource(R.string.weather_source_breezy)
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaces.page)
    ) {
        AnimatedContent(
            targetState = currentPage,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                if (!SystemAnimationScalePolicy.animationsEnabled()) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val initialDepth = settingsPageDepth(initialState)
                    val targetDepth = settingsPageDepth(targetState)
                    if (initialDepth == 0 && targetDepth == 0) {
                        // Material 3 Fade-Through for peer top-level bottom-bar destinations
                        val enter = fadeIn(
                            animationSpec = tween(
                                durationMillis = 210,
                                delayMillis = 45,
                                easing = SettingsExpressiveDecelerateEasing
                            )
                        ) + scaleIn(
                            initialScale = 0.97f,
                            animationSpec = tween(
                                durationMillis = 220,
                                delayMillis = 45,
                                easing = SettingsExpressiveDecelerateEasing
                            )
                        )
                        val exit = fadeOut(
                            animationSpec = tween(
                                durationMillis = 90,
                                easing = FastOutLinearInEasing
                            )
                        )
                        ContentTransform(
                            targetContentEnter = enter,
                            initialContentExit = exit,
                            targetContentZIndex = 1f,
                            sizeTransform = SizeTransform(clip = false)
                        )
                    } else {
                        // Material 3 Shared-Axis X for hierarchical drill-down push/pop
                        val isPush = targetDepth > initialDepth
                        val direction = if (isPush) 1 else -1
                        val enter = fadeIn(
                            animationSpec = tween(
                                durationMillis = 210,
                                delayMillis = 35,
                                easing = SettingsExpressiveDecelerateEasing
                            )
                        ) + slideInHorizontally(
                            animationSpec = tween(
                                durationMillis = 240,
                                easing = SettingsExpressiveDecelerateEasing
                            )
                        ) { fullWidth -> direction * (fullWidth / 12) }
                        val exit = fadeOut(
                            animationSpec = tween(
                                durationMillis = 90,
                                easing = FastOutLinearInEasing
                            )
                        ) + slideOutHorizontally(
                            animationSpec = tween(
                                durationMillis = 180,
                                easing = FastOutLinearInEasing
                            )
                        ) { fullWidth -> -direction * (fullWidth / 12) }
                        ContentTransform(
                            targetContentEnter = enter,
                            initialContentExit = exit,
                            targetContentZIndex = if (isPush) 1f else 0f,
                            sizeTransform = SizeTransform(clip = false)
                        )
                    }
                }
            },
            label = "settings_page_transition"
        ) { page ->
            when (page) {
        SettingsPage.HOME -> PixelAodPage(
            title = stringResource(R.string.dashboard_title),
            badgeText = if (versionName.isNotEmpty()) "v" + versionName else null,
            actionIcon = Icons.Outlined.RestartAlt,
            actionDescription = stringResource(R.string.restart_systemui),
            onAction = { restartSystemUi(context) }
        ) {
            PixelAodStatusCard(
                title = stringResource(R.string.app_name),
                statusText = stringResource(
                    if (moduleEnabled.value) R.string.status_module_active
                    else R.string.status_module_inactive
                ),
                checked = moduleEnabled.value
            ) {
                moduleEnabled.value = it
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_MODULE_ENABLED, it)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PixelAodDesignSystem.spacing.gridGap)
            ) {
                PixelAodDashboardCard(
                    icon = Icons.Outlined.Palette,
                    label = stringResource(R.string.section_clock),
                    value = aodWeight.floatValue.toInt().toString() + " / " + lockscreenWeight.floatValue.toInt().toString(),
                    sublabel = stringResource(
                        R.string.card_clock_meta,
                        clockWidth.floatValue.toInt(),
                        clockRoundness.floatValue.toInt()
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    navigate(SettingsPage.CLOCK)
                }
                PixelAodDashboardCard(
                    icon = Icons.Outlined.Cloud,
                    label = stringResource(R.string.section_weather),
                    value = weatherDataSourceLabel(weatherDataSource.value),
                    sublabel = currentWeatherIconLabel,
                    statusDotColor = if (weather.value) surfaces.statusSuccess
                    else surfaces.onSurfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.weight(1f)
                ) {
                    navigate(SettingsPage.AT_A_GLANCE)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PixelAodDesignSystem.spacing.gridGap)
            ) {
                PixelAodDashboardCard(
                    icon = Icons.Outlined.Fingerprint,
                    label = stringResource(R.string.section_fingerprint),
                    value = stringResource(
                        if (pixelFingerprintIcon.value) R.string.card_fingerprint_pixel
                        else R.string.card_fingerprint_stock
                    ),
                    sublabel = stringResource(R.string.card_fingerprint_meta),
                    statusDotColor = if (pixelFingerprintIcon.value) surfaces.statusSuccess else null,
                    modifier = Modifier.weight(1f)
                ) {
                    navigate(SettingsPage.FINGERPRINT)
                }
                PixelAodDashboardCard(
                    icon = Icons.Outlined.Schedule,
                    label = stringResource(R.string.section_transitions),
                    value = nonLockscreenAodTransitionLabel(nonLockscreenAodTransition.value),
                    sublabel = stringResource(R.string.card_transition_meta),
                    modifier = Modifier.weight(1f)
                ) {
                    showNonLockscreenTransitionDialog = true
                }
            }

            PixelAodSegmentedCard(
                icon = Icons.Outlined.Cloud,
                title = stringResource(R.string.title_weather_data_source),
                options = weatherSourceSegments,
                selectedValue = weatherDataSource.value
            ) { selected ->
                if (selected != weatherDataSource.value) {
                    weatherDataSource.value = selected
                    updateModuleStringSetting(
                        context,
                        PixelAodSettings.KEY_WEATHER_DATA_SOURCE,
                        selected
                    )
                    if (selected != PixelAodSettings.WEATHER_DATA_SOURCE_SYSTEM) {
                        requestBreezyWeatherRefresh(context)
                    }
                }
            }
        }

        SettingsPage.AOD -> PixelAodPage(
            title = stringResource(R.string.title_page_aod)
        ) {
            PixelAodSection(stringResource(R.string.section_aod_pages)) {
                PixelAodGroup {
                    PixelAodNavigationRow(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.section_clock),
                        subtitle = stringResource(R.string.desc_page_clock),
                        showDivider = true
                    ) { navigate(SettingsPage.CLOCK) }
                    PixelAodNavigationRow(
                        icon = Icons.Outlined.Fingerprint,
                        title = stringResource(R.string.section_fingerprint),
                        subtitle = stringResource(R.string.desc_page_fingerprint),
                        showDivider = true
                    ) { navigate(SettingsPage.FINGERPRINT) }
                    PixelAodNavigationRow(
                        icon = Icons.Outlined.Cloud,
                        title = stringResource(R.string.section_at_a_glance),
                        subtitle = stringResource(R.string.desc_page_at_a_glance),
                        showDivider = true
                    ) { navigate(SettingsPage.AT_A_GLANCE) }
                    PixelAodNavigationRow(
                        icon = Icons.Outlined.Policy,
                        title = stringResource(R.string.section_lockscreen),
                        subtitle = stringResource(R.string.desc_page_lockscreen),
                        showDivider = false
                    ) { navigate(SettingsPage.LOCKSCREEN) }
                }
            }
            PixelAodSection(stringResource(R.string.section_notifications)) {
                PixelAodGroup {
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Notifications,
                        title = stringResource(R.string.title_pixel_notification_peek),
                        subtitle = stringResource(R.string.desc_pixel_notification_peek),
                        checked = pixelNotificationPeek.value,
                        showDivider = true
                    ) {
                        pixelNotificationPeek.value = it
                        updateModuleBooleanSetting(
                            context, PixelAodSettings.KEY_PIXEL_NOTIFICATION_PEEK, it
                        )
                    }
                    PixelAodChoiceRow(
                        icon = Icons.Outlined.Notifications,
                        title = stringResource(R.string.title_peek_style),
                        subtitle = stringResource(R.string.desc_peek_style),
                        valueText = peekStyleLabel(peekStyle.value),
                        showDivider = true,
                        enabled = pixelNotificationPeek.value
                    ) {
                        showPeekStyleDialog = true
                    }
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Notifications,
                        title = stringResource(R.string.title_colored_notification_icons),
                        subtitle = stringResource(R.string.desc_colored_notification_icons),
                        checked = coloredNotificationIcons.value,
                        showDivider = true
                    ) {
                        coloredNotificationIcons.value = it
                        updateModuleBooleanSetting(
                            context, PixelAodSettings.KEY_COLORED_NOTIFICATION_ICONS, it
                        )
                    }
                    PixelAodChoiceRow(
                        icon = Icons.Outlined.Notifications,
                        title = stringResource(R.string.title_notification_overflow_style),
                        subtitle = stringResource(R.string.desc_notification_overflow_style),
                        valueText = notificationOverflowStyleLabel(notificationOverflowStyle.value),
                        showDivider = true
                    ) {
                        showNotificationOverflowStyleDialog = true
                    }
                    PixelAodToggleRow(
                        icon = Icons.Outlined.NotificationsActive,
                        title = stringResource(R.string.title_aod_live_updates),
                        subtitle = stringResource(R.string.desc_aod_live_updates),
                        checked = aodLiveUpdates.value,
                        showDivider = false
                    ) {
                        aodLiveUpdates.value = it
                        updateModuleBooleanSetting(
                            context, PixelAodSettings.KEY_AOD_LIVE_UPDATES, it
                        )
                    }
                }
            }
            PixelAodSection(stringResource(R.string.section_power_saving_enhancements)) {
                PixelAodGroup {
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Notifications,
                        title = stringResource(R.string.title_power_saving_notification_aod),
                        subtitle = stringResource(R.string.desc_power_saving_notification_aod),
                        checked = powerSavingNotificationAod.value,
                        showDivider = true
                    ) {
                        powerSavingNotificationAod.value = it
                        updateModuleBooleanSetting(
                            context, PixelAodSettings.KEY_POWER_SAVING_NOTIFICATION_AOD, it
                        )
                    }
                    PixelAodToggleRow(
                        icon = Icons.Outlined.BatteryChargingFull,
                        title = stringResource(R.string.title_power_saving_charging_aod),
                        subtitle = stringResource(R.string.desc_power_saving_charging_aod),
                        checked = powerSavingChargingAod.value,
                        showDivider = false
                    ) {
                        powerSavingChargingAod.value = it
                        updateModuleBooleanSetting(
                            context, PixelAodSettings.KEY_POWER_SAVING_CHARGING_AOD, it
                        )
                    }
                }
            }
        }

        SettingsPage.CLOCK -> PixelAodPage(
            title = stringResource(R.string.section_clock),
            onBack = navigateAod,
            backDescription = stringResource(R.string.navigate_back)
        ) {
            PixelAodSection(stringResource(R.string.section_appearance)) {
                PixelAodGroup {
                    PixelAodChoiceRow(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.title_clock_style),
                        subtitle = stringResource(R.string.desc_clock_style),
                        valueText = clockStyleLabel(clockStyle.value),
                        showDivider = true
                    ) {
                        showClockStyleDialog = true
                    }
                    PixelAodSliderRow(
                        icon = Icons.Outlined.Schedule,
                        title = stringResource(R.string.title_aod_weight),
                        valueText = aodWeight.floatValue.toInt().toString(),
                        value = aodWeight.floatValue,
                        valueRange = 100f..800f,
                        showDivider = true,
                        defaultValue = PixelAodSettings.DEFAULT_AOD_WEIGHT,
                        resetLabel = resetShortLabel,
                        onReset = {
                            aodWeight.floatValue = PixelAodSettings.DEFAULT_AOD_WEIGHT
                            updateModuleFloatSetting(
                                context,
                                PixelAodSettings.KEY_AOD_WEIGHT,
                                PixelAodSettings.DEFAULT_AOD_WEIGHT
                            )
                        }
                    ) {
                        aodWeight.floatValue = it
                        updateModuleFloatSetting(context, PixelAodSettings.KEY_AOD_WEIGHT, it)
                    }
                    PixelAodSliderRow(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.title_lockscreen_weight),
                        valueText = lockscreenWeight.floatValue.toInt().toString(),
                        value = lockscreenWeight.floatValue,
                        valueRange = 100f..800f,
                        showDivider = true,
                        defaultValue = PixelAodSettings.DEFAULT_LOCKSCREEN_WEIGHT,
                        resetLabel = resetShortLabel,
                        onReset = {
                            lockscreenWeight.floatValue = PixelAodSettings.DEFAULT_LOCKSCREEN_WEIGHT
                            updateModuleFloatSetting(
                                context,
                                PixelAodSettings.KEY_LOCKSCREEN_WEIGHT,
                                PixelAodSettings.DEFAULT_LOCKSCREEN_WEIGHT
                            )
                        }
                    ) {
                        lockscreenWeight.floatValue = it
                        updateModuleFloatSetting(context, PixelAodSettings.KEY_LOCKSCREEN_WEIGHT, it)
                    }
                    PixelAodSliderRow(
                        icon = Icons.Outlined.Schedule,
                        title = stringResource(R.string.title_clock_width),
                        valueText = clockWidth.floatValue.toInt().toString(),
                        value = clockWidth.floatValue,
                        valueRange = 75f..125f,
                        showDivider = true,
                        defaultValue = PixelAodSettings.DEFAULT_CLOCK_WIDTH,
                        resetLabel = resetShortLabel,
                        onReset = {
                            clockWidth.floatValue = PixelAodSettings.DEFAULT_CLOCK_WIDTH
                            updateModuleFloatSetting(
                                context,
                                PixelAodSettings.KEY_CLOCK_WIDTH,
                                PixelAodSettings.DEFAULT_CLOCK_WIDTH
                            )
                        }
                    ) {
                        clockWidth.floatValue = it
                        updateModuleFloatSetting(context, PixelAodSettings.KEY_CLOCK_WIDTH, it)
                    }
                    PixelAodSliderRow(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.title_clock_roundness),
                        valueText = clockRoundness.floatValue.toInt().toString(),
                        value = clockRoundness.floatValue,
                        valueRange = 0f..100f,
                        showDivider = true,
                        defaultValue = PixelAodSettings.DEFAULT_CLOCK_ROUNDNESS,
                        resetLabel = resetShortLabel,
                        onReset = {
                            clockRoundness.floatValue = PixelAodSettings.DEFAULT_CLOCK_ROUNDNESS
                            updateModuleFloatSetting(
                                context,
                                PixelAodSettings.KEY_CLOCK_ROUNDNESS,
                                PixelAodSettings.DEFAULT_CLOCK_ROUNDNESS
                            )
                        }
                    ) {
                        clockRoundness.floatValue = it
                        updateModuleFloatSetting(context, PixelAodSettings.KEY_CLOCK_ROUNDNESS, it)
                    }
                    PixelAodChoiceRow(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.title_clock_color_mode),
                        subtitle = stringResource(R.string.desc_clock_color_mode),
                        valueText = clockColorModeLabel(clockColorMode.value),
                        showDivider = false
                    ) {
                        showClockColorModeDialog = true
                    }
                }
            }
            PixelAodSection(stringResource(R.string.section_transitions)) {
                PixelAodGroup {
                    PixelAodChoiceRow(
                        icon = Icons.Outlined.Schedule,
                        title = stringResource(R.string.title_non_lockscreen_aod_transition),
                        subtitle = stringResource(R.string.desc_non_lockscreen_aod_transition),
                        valueText = nonLockscreenAodTransitionLabel(nonLockscreenAodTransition.value),
                        showDivider = false
                    ) {
                        showNonLockscreenTransitionDialog = true
                    }
                }
            }
        }

        SettingsPage.FINGERPRINT -> PixelAodPage(
            title = stringResource(R.string.section_fingerprint),
            onBack = navigateAod,
            backDescription = stringResource(R.string.navigate_back)
        ) {
            PixelAodSection(stringResource(R.string.section_fingerprint)) {
                PixelAodGroup {
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Fingerprint,
                        title = stringResource(R.string.title_pixel_fingerprint_icon),
                        subtitle = stringResource(R.string.desc_pixel_fingerprint_icon),
                        checked = pixelFingerprintIcon.value,
                        showDivider = false
                    ) {
                        pixelFingerprintIcon.value = it
                        updateModuleBooleanSetting(context, PixelAodSettings.KEY_PIXEL_FINGERPRINT_ICON, it)
                    }
                }
            }
            PixelAodSection(stringResource(R.string.section_fingerprint_effects)) {
                PixelAodGroup {
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Fingerprint,
                        title = stringResource(R.string.title_udfps_hdr_press_effect),
                        subtitle = stringResource(R.string.desc_udfps_hdr_press_effect),
                        checked = udfpsHdrPressEffect.value,
                        showDivider = true,
                        enabled = pixelFingerprintIcon.value
                    ) {
                        udfpsHdrPressEffect.value = it
                        updateModuleBooleanSetting(context, PixelAodSettings.KEY_UDFPS_HDR_PRESS_EFFECT, it)
                    }
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Fingerprint,
                        title = stringResource(R.string.title_udfps_success_ripple),
                        subtitle = stringResource(R.string.desc_udfps_success_ripple),
                        checked = udfpsSuccessRipple.value,
                        showDivider = true
                    ) {
                        udfpsSuccessRipple.value = it
                        updateModuleBooleanSetting(context, PixelAodSettings.KEY_UDFPS_SUCCESS_RIPPLE, it)
                    }
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Fingerprint,
                        title = stringResource(R.string.title_udfps_aod_exit_animation),
                        subtitle = stringResource(R.string.desc_udfps_aod_exit_animation),
                        checked = udfpsAodExitAnimation.value,
                        showDivider = false,
                        enabled = pixelFingerprintIcon.value
                    ) {
                        udfpsAodExitAnimation.value = it
                        updateModuleBooleanSetting(context, PixelAodSettings.KEY_UDFPS_AOD_EXIT_ANIMATION, it)
                    }
                }
            }
        }

        SettingsPage.AT_A_GLANCE -> PixelAodPage(
            title = stringResource(R.string.section_at_a_glance),
            onBack = navigateAod,
            backDescription = stringResource(R.string.navigate_back)
        ) {
            PixelAodSection(stringResource(R.string.section_weather)) {
                PixelAodGroup {
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Cloud,
                        title = stringResource(R.string.title_weather),
                        subtitle = stringResource(R.string.desc_weather),
                        checked = weather.value,
                        showDivider = true
                    ) {
                        weather.value = it
                        updateModuleBooleanSetting(context, PixelAodSettings.KEY_WEATHER, it)
                    }
                    PixelAodChoiceRow(
                        icon = Icons.Outlined.Cloud,
                        title = stringResource(R.string.title_weather_data_source),
                        subtitle = stringResource(R.string.desc_weather_data_source),
                        valueText = weatherDataSourceLabel(weatherDataSource.value),
                        showDivider = true,
                        enabled = weather.value
                    ) {
                        showWeatherDataSourceDialog = true
                    }
                    PixelAodChoiceRow(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.title_weather_icon_pack),
                        valueText = currentWeatherIconLabel,
                        showDivider = false,
                        enabled = weather.value
                    ) {
                        showIconPackDialog = true
                    }
                }
            }

            PixelAodSection(stringResource(R.string.section_forecast)) {
                PixelAodGroup {
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Cloud,
                        title = stringResource(R.string.title_weather_forecast),
                        subtitle = stringResource(R.string.desc_weather_forecast),
                        checked = weatherForecast.value,
                        showDivider = true
                    ) {
                        if (!it) {
                            weatherForecast.value = false
                            updateModuleBooleanSetting(
                                context,
                                PixelAodSettings.KEY_WEATHER_FORECAST,
                                false
                            )
                            requestBreezyWeatherRefresh(context)
                        } else if (context.checkSelfPermission(BREEZY_READ_PROVIDER_PERMISSION)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            weatherForecast.value = true
                            updateModuleBooleanSetting(
                                context,
                                PixelAodSettings.KEY_WEATHER_FORECAST,
                                true
                            )
                            requestBreezyWeatherRefresh(context)
                        } else {
                            pendingBreezyWeatherFeature.value =
                                ContextualAtAGlancePermission.WEATHER_FORECAST
                            breezyWeatherPermissionLauncher.launch(BREEZY_READ_PROVIDER_PERMISSION)
                        }
                    }
                    PixelAodChoiceRow(
                        icon = Icons.Outlined.Schedule,
                        title = stringResource(R.string.title_weather_forecast_start_time),
                        valueText = weatherForecastStartTime.value,
                        showDivider = true,
                        enabled = weatherForecast.value
                    ) {
                        showClockDialPicker(
                            ClockDialTarget.FORECAST_START,
                            weatherForecastStartTime.value
                        )
                    }
                    PixelAodChoiceRow(
                        icon = Icons.Outlined.Schedule,
                        title = stringResource(R.string.title_weather_forecast_end_time),
                        valueText = weatherForecastEndTime.value,
                        showDivider = false,
                        enabled = weatherForecast.value
                    ) {
                        showClockDialPicker(
                            ClockDialTarget.FORECAST_END,
                            weatherForecastEndTime.value
                        )
                    }
                }
            }

            PixelAodSection(stringResource(R.string.section_contextual_information)) {
                PixelAodGroup {
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Cloud,
                        title = stringResource(R.string.title_weather_alerts),
                        subtitle = stringResource(R.string.desc_weather_alerts),
                        checked = weatherAlerts.value,
                        showDivider = true
                    ) { enabled ->
                        if (!enabled) {
                            weatherAlerts.value = false
                            updateModuleBooleanSetting(
                                context,
                                PixelAodSettings.KEY_WEATHER_ALERTS,
                                false
                            )
                            requestBreezyWeatherRefresh(context)
                        } else if (context.checkSelfPermission(BREEZY_READ_PROVIDER_PERMISSION)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            weatherAlerts.value = true
                            updateModuleBooleanSetting(
                                context,
                                PixelAodSettings.KEY_WEATHER_ALERTS,
                                true
                            )
                            requestBreezyWeatherRefresh(context)
                        } else {
                            pendingBreezyWeatherFeature.value =
                                ContextualAtAGlancePermission.WEATHER_ALERTS
                            breezyWeatherPermissionLauncher.launch(BREEZY_READ_PROVIDER_PERMISSION)
                        }
                    }
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Schedule,
                        title = stringResource(R.string.title_calendar_events),
                        subtitle = stringResource(R.string.desc_calendar_events),
                        checked = calendarEvents.value,
                        showDivider = true
                    ) { enabled ->
                        if (!enabled) {
                            calendarEvents.value = false
                            updateModuleBooleanSetting(
                                context,
                                PixelAodSettings.KEY_CALENDAR_EVENTS,
                                false
                            )
                        } else if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            calendarEvents.value = true
                            updateModuleBooleanSetting(
                                context,
                                PixelAodSettings.KEY_CALENDAR_EVENTS,
                                true
                            )
                        } else {
                            calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                        }
                    }
                    PixelAodToggleRow(
                        icon = Icons.Outlined.FlashlightOn,
                        title = stringResource(R.string.title_flashlight_smartspace),
                        subtitle = stringResource(R.string.desc_flashlight_smartspace),
                        checked = flashlightSmartspace.value,
                        showDivider = true
                    ) {
                        flashlightSmartspace.value = it
                        updateModuleBooleanSetting(
                            context,
                            PixelAodSettings.KEY_FLASHLIGHT_SMARTSPACE,
                            it
                        )
                    }
                    PixelAodToggleRow(
                        icon = Icons.Outlined.TouchApp,
                        title = stringResource(R.string.title_smartspace_tap_actions),
                        subtitle = stringResource(R.string.desc_smartspace_tap_actions),
                        checked = smartspaceTapActions.value,
                        showDivider = false
                    ) {
                        smartspaceTapActions.value = it
                        updateModuleBooleanSetting(
                            context,
                            PixelAodSettings.KEY_SMARTSPACE_TAP_ACTIONS,
                            it
                        )
                    }
                }
            }
        }

        SettingsPage.LOCKSCREEN -> PixelAodPage(
            title = stringResource(R.string.section_lockscreen),
            onBack = navigateAod,
            backDescription = stringResource(R.string.navigate_back)
        ) {
            PixelAodInfoBanner(stringResource(R.string.lockscreen_notifications_compatibility_note))
            PixelAodInfoBanner(stringResource(R.string.lockscreen_stacked_notifications_warning))
            PixelAodSection(stringResource(R.string.section_notifications)) {
                PixelAodGroup {
                    PixelAodToggleRow(
                        icon = Icons.Outlined.Policy,
                        title = stringResource(R.string.title_lockscreen_policy),
                        subtitle = stringResource(R.string.desc_lockscreen_policy),
                        checked = lockscreenPolicy.value,
                        showDivider = true
                    ) {
                        lockscreenPolicy.value = it
                        updateModuleBooleanSetting(
                            context,
                            PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_POLICY,
                            it
                        )
                    }
                    PixelAodToggleRow(
                        icon = Icons.Outlined.SwapVert,
                        title = stringResource(R.string.title_raise_lockscreen_notifications),
                        subtitle = stringResource(R.string.desc_raise_lockscreen_notifications),
                        checked = raiseLockscreenNotifications.value,
                        showDivider = true
                    ) {
                        raiseLockscreenNotifications.value = it
                        updateModuleBooleanSetting(
                            context,
                            PixelAodSettings.KEY_RAISE_LOCKSCREEN_NOTIFICATIONS,
                            it
                        )
                    }
                    PixelAodSliderRow(
                        icon = Icons.Outlined.SwapVert,
                        title = stringResource(R.string.title_lockscreen_notification_gap),
                        valueText = "${lockscreenNotificationGap.floatValue.toInt()} dp",
                        value = lockscreenNotificationGap.floatValue,
                        valueRange = 0f..120f,
                        showDivider = false,
                        defaultValue = PixelAodSettings.DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP,
                        resetLabel = resetShortLabel,
                        onReset = {
                            lockscreenNotificationGap.floatValue =
                                PixelAodSettings.DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP
                            updateModuleFloatSetting(
                                context,
                                PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_GAP,
                                PixelAodSettings.DEFAULT_LOCKSCREEN_NOTIFICATION_GAP_DP
                            )
                        }
                    ) {
                        lockscreenNotificationGap.floatValue = it
                        updateModuleFloatSetting(
                            context,
                            PixelAodSettings.KEY_LOCKSCREEN_NOTIFICATION_GAP,
                            it
                        )
                    }
                }
            }
        }

        SettingsPage.SYSTEM -> PixelAodPage(
            title = stringResource(R.string.nav_system_ui)
        ) {
            PixelAodInfoBanner(stringResource(R.string.system_ui_warning))
            PixelAodSection(stringResource(R.string.section_general)) {
                PixelAodGroup {
                    PixelAodChoiceRow(
                        icon = Icons.Outlined.Language,
                        title = stringResource(R.string.title_language),
                        valueText = languageLabel(language.value),
                        showDivider = true
                    ) { showLanguageDialog = true }
                    PixelAodNavigationRow(
                        icon = Icons.Outlined.SettingsBackupRestore,
                        title = stringResource(R.string.title_reset_all_settings),
                        subtitle = stringResource(R.string.desc_reset_all_settings),
                        showDivider = true
                    ) { showResetAllDialog = true }
                    PixelAodNavigationRow(
                        icon = Icons.Outlined.RestartAlt,
                        title = stringResource(R.string.restart_systemui),
                        subtitle = "",
                        showDivider = false
                    ) { restartSystemUi(context) }
                }
            }
            PixelAodSection(stringResource(R.string.section_diagnostics)) {
                PixelAodGroup {
                    PixelAodToggleRow(
                        icon = Icons.Outlined.BugReport,
                        title = stringResource(R.string.title_debug_logging),
                        subtitle = stringResource(R.string.desc_debug_logging),
                        checked = debugLogging.value,
                        showDivider = true
                    ) {
                        debugLogging.value = it
                        updateModuleBooleanSetting(context, PixelAodSettings.KEY_DEBUG_LOGGING, it)
                    }
                    PixelAodNavigationRow(
                        icon = Icons.Outlined.NotificationsActive,
                        title = stringResource(R.string.title_test_notifications),
                        subtitle = stringResource(R.string.desc_test_notifications),
                        showDivider = false
                    ) { showTestNotificationsDialog = true }
                }
            }
            PixelAodSection(stringResource(R.string.section_about)) {
                val versionLabel = if (versionName.isNotEmpty()) {
                    "v" + versionName + " (" + versionCode + ")"
                } else {
                    versionCode.toString()
                }
                val updateSubtitle = when {
                    checkingUpdates -> stringResource(R.string.status_checking_updates)
                    updateCheckResult?.status == ModuleUpdatePolicy.Status.UPDATE_AVAILABLE ->
                        stringResource(
                            R.string.status_update_available,
                            updateCheckResult?.release?.versionName.orEmpty()
                        )
                    updateCheckResult?.status == ModuleUpdatePolicy.Status.UP_TO_DATE ->
                        stringResource(
                            R.string.status_up_to_date,
                            updateCheckResult?.release?.versionName ?: versionName
                        )
                    updateCheckResult?.status == ModuleUpdatePolicy.Status.ERROR ->
                        stringResource(
                            R.string.status_update_failed,
                            updateCheckResult?.errorMessage.orEmpty()
                        )
                    else -> stringResource(R.string.desc_check_updates)
                }
                PixelAodGroup {
                    PixelAodNavigationRow(
                        icon = Icons.Outlined.Info,
                        title = stringResource(R.string.title_about_version),
                        subtitle = versionLabel,
                        showDivider = true
                    ) { openExternalUrl(context, ModuleUpdatePolicy.RELEASES_PAGE_URL) }
                    PixelAodNavigationRow(
                        icon = Icons.Outlined.Code,
                        title = stringResource(R.string.title_about_repository),
                        subtitle = stringResource(R.string.desc_about_repository),
                        showDivider = true
                    ) { openExternalUrl(context, ModuleUpdatePolicy.REPO_URL) }
                    PixelAodNavigationRow(
                        icon = Icons.Outlined.SystemUpdate,
                        title = stringResource(R.string.title_check_updates),
                        subtitle = updateSubtitle,
                        showDivider = false,
                        enabled = !checkingUpdates
                    ) { triggerUpdateCheck() }
                }
            }
        }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            bottomBar()
        }
    }

    if (showLanguageDialog) {
        LanguageDialog(
            current = language.value,
            onDismiss = { showLanguageDialog = false },
            onSelected = { selected ->
                showLanguageDialog = false
                if (selected != language.value) {
                    language.value = selected
                    updateModuleStringSetting(context, PixelAodSettings.KEY_LANGUAGE, selected)
                    onLanguageChanged()
                }
            }
        )
    }

    if (showWeatherDataSourceDialog) {
        PixelAodSelectionDialog(
            title = stringResource(R.string.title_weather_data_source),
            current = weatherDataSource.value,
            options = weatherSourceSegments,
            cancelLabel = stringResource(android.R.string.cancel),
            onDismiss = { showWeatherDataSourceDialog = false },
            onSelected = { selected ->
                showWeatherDataSourceDialog = false
                if (selected != weatherDataSource.value) {
                    weatherDataSource.value = selected
                    updateModuleStringSetting(
                        context,
                        PixelAodSettings.KEY_WEATHER_DATA_SOURCE,
                        selected
                    )
                    if (selected != PixelAodSettings.WEATHER_DATA_SOURCE_SYSTEM) {
                        requestBreezyWeatherRefresh(context)
                    }
                }
            }
        )
    }

    if (showIconPackDialog) {
        IconPackDialog(
            current = weatherIconPack.value,
            options = availablePacks,
            onDismiss = { showIconPackDialog = false },
            onSelected = { selected ->
                showIconPackDialog = false
                if (selected != weatherIconPack.value) {
                    weatherIconPack.value = selected
                    updateModuleStringSetting(context, PixelAodSettings.KEY_WEATHER_ICON_PACK, selected)
                }
            }
        )
    }

    if (showNotificationOverflowStyleDialog) {
        NotificationOverflowStyleDialog(
            current = notificationOverflowStyle.value,
            onDismiss = { showNotificationOverflowStyleDialog = false },
            onSelected = { selected ->
                showNotificationOverflowStyleDialog = false
                if (selected != notificationOverflowStyle.value) {
                    notificationOverflowStyle.value = selected
                    updateModuleStringSetting(
                        context,
                        PixelAodSettings.KEY_NOTIFICATION_OVERFLOW_STYLE,
                        selected
                    )
                }
            }
        )
    }


    val resolvedUpdate = updateCheckResult
    val release = resolvedUpdate?.release
    if (showUpdateDialog && resolvedUpdate != null && release != null) {
        val isAvailable = resolvedUpdate.status == ModuleUpdatePolicy.Status.UPDATE_AVAILABLE
        val installedDisplay = ModuleUpdatePolicy.normalizeVersion(versionName)
        val summary = stringResource(
            R.string.dialog_update_version_summary,
            installedDisplay,
            release.versionName
        )
        val publishedLine = if (release.publishedDate.isNotEmpty()) {
            stringResource(R.string.dialog_update_published_date, release.publishedDate)
        } else {
            ""
        }
        val activeLocale = context.resources.configuration.locales.get(0) ?: Locale.getDefault()
        val preferChinese = activeLocale.language.equals("zh", ignoreCase = true)
        val formattedNotes = ModuleUpdatePolicy.formatReleaseNotesForDisplay(
            release.body,
            preferChinese
        )
        val notes = if (formattedNotes.isNotEmpty()) {
            formattedNotes
        } else {
            stringResource(R.string.dialog_update_no_notes)
        }
        val dialogMessage = buildString {
            append(summary)
            if (publishedLine.isNotEmpty()) {
                appendLine()
                append(publishedLine)
            }
            appendLine()
            appendLine()
            append(notes)
        }
        PixelAodConfirmDialog(
            title = if (isAvailable) {
                stringResource(R.string.dialog_update_available_title, release.versionName)
            } else {
                stringResource(R.string.dialog_update_up_to_date_title)
            },
            message = dialogMessage,
            confirmLabel = if (isAvailable) {
                stringResource(R.string.action_download_update)
            } else {
                stringResource(R.string.action_open_release)
            },
            cancelLabel = stringResource(android.R.string.cancel),
            onDismiss = { showUpdateDialog = false },
            onConfirm = {
                showUpdateDialog = false
                val targetUrl = if (isAvailable) release.preferredOpenUrl() else release.htmlUrl
                openExternalUrl(context, targetUrl)
            }
        )
    }

    if (showTestNotificationsDialog) {
        val clearOptionKey = "__clear_all__"
        val presetOptions = listOf(
            PixelAodSelectionOption(
                TestNotificationReceiver.PRESET_MONOCHROME,
                stringResource(R.string.test_notif_monochrome)
            ),
            PixelAodSelectionOption(
                TestNotificationReceiver.PRESET_COLOR_TRANSPARENT,
                stringResource(R.string.test_notif_color_transparent)
            ),
            PixelAodSelectionOption(
                TestNotificationReceiver.PRESET_FULL_BLEED,
                stringResource(R.string.test_notif_full_bleed)
            ),
            PixelAodSelectionOption(
                TestNotificationReceiver.PRESET_AVATAR_MESSAGING,
                stringResource(R.string.test_notif_avatar_messaging)
            ),
            PixelAodSelectionOption(
                TestNotificationReceiver.PRESET_DARK_OUTLINE,
                stringResource(R.string.test_notif_dark_outline)
            ),
            PixelAodSelectionOption(
                TestNotificationReceiver.PRESET_LIVE_TIMER,
                stringResource(R.string.test_notif_live_timer)
            ),
            PixelAodSelectionOption(
                TestNotificationReceiver.PRESET_LIVE_PROGRESS,
                stringResource(R.string.test_notif_live_progress)
            ),
            PixelAodSelectionOption(
                clearOptionKey,
                stringResource(R.string.test_notif_clear_all)
            )
        )
        PixelAodSelectionDialog(
            title = stringResource(R.string.dialog_test_notifications_title),
            current = "",
            options = presetOptions,
            cancelLabel = stringResource(android.R.string.cancel),
            onDismiss = { showTestNotificationsDialog = false },
            onSelected = { selected ->
                showTestNotificationsDialog = false
                if (selected == clearOptionKey) {
                    TestNotificationReceiver.clearAll(context)
                    Toast.makeText(
                        context,
                        context.getString(R.string.toast_test_notif_cleared),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@PixelAodSelectionDialog
                }
                val label = presetOptions.firstOrNull { it.value == selected }?.label ?: selected
                val needsPermission = Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                if (needsPermission) {
                    pendingTestNotifPreset = selected to label
                    postNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    TestNotificationReceiver.schedulePreset(context, selected, 5_000L)
                    Toast.makeText(
                        context,
                        context.getString(R.string.toast_test_notif_scheduled, label),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            scrollable = true
        )
    }

    if (showResetAllDialog) {
        PixelAodConfirmDialog(
            title = stringResource(R.string.dialog_reset_all_title),
            message = stringResource(R.string.dialog_reset_all_message),
            confirmLabel = stringResource(R.string.action_reset_confirm),
            cancelLabel = stringResource(android.R.string.cancel),
            onDismiss = { showResetAllDialog = false },
            onConfirm = {
                showResetAllDialog = false
                resetPageToDefaults(SettingsPage.AOD)
                resetPageToDefaults(SettingsPage.CLOCK)
                resetPageToDefaults(SettingsPage.FINGERPRINT)
                resetPageToDefaults(SettingsPage.AT_A_GLANCE)
                resetPageToDefaults(SettingsPage.LOCKSCREEN)
                val debugDefault = PixelAodSettings.defaultBoolean(
                    PixelAodSettings.KEY_DEBUG_LOGGING, false
                )
                debugLogging.value = debugDefault
                updateModuleBooleanSetting(context, PixelAodSettings.KEY_DEBUG_LOGGING, debugDefault)
                Toast.makeText(
                    context,
                    context.getString(R.string.toast_defaults_restored),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showNonLockscreenTransitionDialog) {
        NonLockscreenAodTransitionDialog(
            current = nonLockscreenAodTransition.value,
            onDismiss = { showNonLockscreenTransitionDialog = false },
            onSelected = { selected ->
                showNonLockscreenTransitionDialog = false
                if (selected != nonLockscreenAodTransition.value) {
                    nonLockscreenAodTransition.value = selected
                    updateModuleStringSetting(
                        context,
                        PixelAodSettings.KEY_NON_LOCKSCREEN_AOD_TRANSITION,
                        selected
                    )
                }
            }
        )
    }

    if (showClockStyleDialog) {
        ClockStyleDialog(
            current = clockStyle.value,
            onDismiss = { showClockStyleDialog = false },
            onSelected = { selected ->
                showClockStyleDialog = false
                if (selected != clockStyle.value) {
                    clockStyle.value = selected
                    updateModuleStringSetting(
                        context,
                        PixelAodSettings.KEY_CLOCK_STYLE,
                        selected
                    )
                }
            }
        )
    }

    if (showPeekStyleDialog) {
        PeekStyleDialog(
            current = peekStyle.value,
            onDismiss = { showPeekStyleDialog = false },
            onSelected = { selected ->
                showPeekStyleDialog = false
                if (selected != peekStyle.value) {
                    peekStyle.value = selected
                    updateModuleStringSetting(
                        context,
                        PixelAodSettings.KEY_PEEK_STYLE,
                        selected
                    )
                }
            }
        )
    }

    if (showClockColorModeDialog) {
        ClockColorModeDialog(
            current = clockColorMode.value,
            onDismiss = { showClockColorModeDialog = false },
            onSelected = { selected ->
                showClockColorModeDialog = false
                if (selected != clockColorMode.value) {
                    clockColorMode.value = selected
                    updateModuleStringSetting(
                        context,
                        PixelAodSettings.KEY_CLOCK_COLOR_MODE,
                        selected
                    )
                }
            }
        )
    }

    if (showClockDial) {
        PixelAodTimePickerDialog(
            title = clockDialTitle,
            initialHour = clockDialHour,
            initialMinute = clockDialMinute,
            cancelLabel = stringResource(android.R.string.cancel),
            confirmLabel = stringResource(android.R.string.ok),
            onDismiss = { showClockDial = false },
            onConfirm = { hour, minute ->
                showClockDial = false
                val formatted = String.format("%02d:%02d", hour, minute)
                when (clockDialTarget) {
                    ClockDialTarget.FORECAST_START -> {
                        weatherForecastStartTime.value = formatted
                        updateModuleStringSetting(
                            context,
                            PixelAodSettings.KEY_WEATHER_FORECAST_START_TIME,
                            formatted
                        )
                        requestBreezyWeatherRefresh(context)
                    }
                    ClockDialTarget.FORECAST_END -> {
                        weatherForecastEndTime.value = formatted
                        updateModuleStringSetting(
                            context,
                            PixelAodSettings.KEY_WEATHER_FORECAST_END_TIME,
                            formatted
                        )
                        requestBreezyWeatherRefresh(context)
                    }
                }
            }
        )
    }
}

private fun restartSystemUi(context: Context) {
    val appContext = context.applicationContext
    Thread {
        val messageRes = try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "pkill -f com.android.systemui"))
            val exitCode = process.waitFor()
            if (exitCode == 0) {
                R.string.restart_systemui_success
            } else {
                R.string.restart_systemui_failed
            }
        } catch (e: Exception) {
            e.printStackTrace()
            R.string.restart_systemui_failed
        }
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(appContext, appContext.getString(messageRes), Toast.LENGTH_SHORT).show()
        }
    }.start()
}

@Composable
private fun languageLabel(value: String): String = when (value) {
    PixelAodSettings.LANGUAGE_CHINESE -> stringResource(R.string.language_chinese)
    PixelAodSettings.LANGUAGE_ENGLISH -> stringResource(R.string.language_english)
    else -> stringResource(R.string.language_system)
}

@Composable
private fun weatherDataSourceLabel(value: String): String = when (value) {
    PixelAodSettings.WEATHER_DATA_SOURCE_SYSTEM -> stringResource(R.string.weather_source_system)
    PixelAodSettings.WEATHER_DATA_SOURCE_BREEZY -> stringResource(R.string.weather_source_breezy)
    else -> stringResource(R.string.weather_source_auto)
}

@Composable
private fun nonLockscreenAodTransitionLabel(value: String): String = when (value) {
    PixelAodSettings.NON_LOCKSCREEN_AOD_TRANSITION_DIRECT_FINAL ->
        stringResource(R.string.non_lockscreen_aod_transition_direct_final)
    else -> stringResource(R.string.non_lockscreen_aod_transition_animated)
}

private fun settingsPageDepth(page: SettingsPage): Int = when (page) {
    SettingsPage.CLOCK,
    SettingsPage.FINGERPRINT,
    SettingsPage.AT_A_GLANCE,
    SettingsPage.LOCKSCREEN -> 1
    else -> 0
}

@Composable
private fun clockStyleLabel(value: String): String = when (value) {
    PixelAodSettings.CLOCK_STYLE_CLASSIC -> stringResource(R.string.clock_style_classic)
    else -> stringResource(R.string.clock_style_android17)
}

@Composable
private fun peekStyleLabel(value: String): String = when (value) {
    PixelAodSettings.PEEK_STYLE_CLASSIC -> stringResource(R.string.peek_style_classic)
    else -> stringResource(R.string.peek_style_material3)
}

@Composable
private fun clockColorModeLabel(value: String): String = when (value) {
    PixelAodSettings.CLOCK_COLOR_MODE_WHITE -> stringResource(R.string.clock_color_mode_white)
    else -> stringResource(R.string.clock_color_mode_dynamic)
}

@Composable
private fun notificationOverflowStyleLabel(value: String): String = when (value) {
    PixelAodSettings.NOTIFICATION_OVERFLOW_STYLE_DOT ->
        stringResource(R.string.notification_overflow_dot)
    else -> stringResource(R.string.notification_overflow_plus_count)
}


@Composable
private fun NotificationOverflowStyleDialog(
    current: String,
    onDismiss: () -> Unit,
    onSelected: (String) -> Unit
) {
    PixelAodSelectionDialog(
        title = stringResource(R.string.title_notification_overflow_style),
        current = current,
        options = listOf(
            PixelAodSelectionOption(
                PixelAodSettings.NOTIFICATION_OVERFLOW_STYLE_PLUS_COUNT,
                stringResource(R.string.notification_overflow_plus_count)
            ),
            PixelAodSelectionOption(
                PixelAodSettings.NOTIFICATION_OVERFLOW_STYLE_DOT,
                stringResource(R.string.notification_overflow_dot)
            )
        ),
        cancelLabel = stringResource(android.R.string.cancel),
        onDismiss = onDismiss,
        onSelected = onSelected
    )
}

@Composable
private fun ClockStyleDialog(
    current: String,
    onDismiss: () -> Unit,
    onSelected: (String) -> Unit
) {
    PixelAodSelectionDialog(
        title = stringResource(R.string.title_clock_style),
        current = current,
        options = listOf(
            PixelAodSelectionOption(
                PixelAodSettings.CLOCK_STYLE_ANDROID_17,
                stringResource(R.string.clock_style_android17)
            ),
            PixelAodSelectionOption(
                PixelAodSettings.CLOCK_STYLE_CLASSIC,
                stringResource(R.string.clock_style_classic)
            )
        ),
        cancelLabel = stringResource(android.R.string.cancel),
        onDismiss = onDismiss,
        onSelected = onSelected
    )
}

@Composable
private fun PeekStyleDialog(
    current: String,
    onDismiss: () -> Unit,
    onSelected: (String) -> Unit
) {
    PixelAodSelectionDialog(
        title = stringResource(R.string.title_peek_style),
        current = current,
        options = listOf(
            PixelAodSelectionOption(
                PixelAodSettings.PEEK_STYLE_MATERIAL3,
                stringResource(R.string.peek_style_material3)
            ),
            PixelAodSelectionOption(
                PixelAodSettings.PEEK_STYLE_CLASSIC,
                stringResource(R.string.peek_style_classic)
            )
        ),
        cancelLabel = stringResource(android.R.string.cancel),
        onDismiss = onDismiss,
        onSelected = onSelected
    )
}

@Composable
private fun ClockColorModeDialog(
    current: String,
    onDismiss: () -> Unit,
    onSelected: (String) -> Unit
) {
    PixelAodSelectionDialog(
        title = stringResource(R.string.title_clock_color_mode),
        current = current,
        options = listOf(
            PixelAodSelectionOption(
                PixelAodSettings.CLOCK_COLOR_MODE_DYNAMIC,
                stringResource(R.string.clock_color_mode_dynamic)
            ),
            PixelAodSelectionOption(
                PixelAodSettings.CLOCK_COLOR_MODE_WHITE,
                stringResource(R.string.clock_color_mode_white)
            )
        ),
        cancelLabel = stringResource(android.R.string.cancel),
        onDismiss = onDismiss,
        onSelected = onSelected
    )
}

@Composable
private fun LanguageDialog(
    current: String,
    onDismiss: () -> Unit,
    onSelected: (String) -> Unit
) {
    PixelAodSelectionDialog(
        title = stringResource(R.string.title_language),
        current = current,
        options = listOf(
            PixelAodSelectionOption(
                PixelAodSettings.LANGUAGE_SYSTEM,
                stringResource(R.string.language_system)
            ),
            PixelAodSelectionOption(
                PixelAodSettings.LANGUAGE_CHINESE,
                stringResource(R.string.language_chinese)
            ),
            PixelAodSelectionOption(
                PixelAodSettings.LANGUAGE_ENGLISH,
                stringResource(R.string.language_english)
            )
        ),
        cancelLabel = stringResource(android.R.string.cancel),
        onDismiss = onDismiss,
        onSelected = onSelected
    )
}

@Composable
private fun NonLockscreenAodTransitionDialog(
    current: String,
    onDismiss: () -> Unit,
    onSelected: (String) -> Unit
) {
    PixelAodSelectionDialog(
        title = stringResource(R.string.title_non_lockscreen_aod_transition),
        current = current,
        options = listOf(
            PixelAodSelectionOption(
                PixelAodSettings.NON_LOCKSCREEN_AOD_TRANSITION_ANIMATED,
                stringResource(R.string.non_lockscreen_aod_transition_animated)
            ),
            PixelAodSelectionOption(
                PixelAodSettings.NON_LOCKSCREEN_AOD_TRANSITION_DIRECT_FINAL,
                stringResource(R.string.non_lockscreen_aod_transition_direct_final)
            )
        ),
        cancelLabel = stringResource(android.R.string.cancel),
        onDismiss = onDismiss,
        onSelected = onSelected
    )
}

private fun getAvailableIconPacks(context: Context): List<Pair<String, String>> {
    val packs = mutableListOf<Pair<String, String>>()
    packs.add("" to context.getString(R.string.default_weather_icon_pack))
    val pm = context.packageManager

    val intents = listOf(
        Intent("org.breezyweather.ICON_PROVIDER"),
        Intent("com.dvtonder.chronus.ICON_PACK"),
        Intent("com.dvtonder.chronus.ICON_PACK_THEME")
    )

    val allPackages = mutableSetOf<String>()

    for (intent in intents) {
        val resolveInfos = pm.queryIntentActivities(intent, 0) + pm.queryBroadcastReceivers(intent, 0)
        for (info in resolveInfos) {
            val packageName = info.activityInfo?.packageName ?: continue
            if (allPackages.add(packageName)) {
                try {
                    val appInfo = pm.getApplicationInfo(packageName, 0)
                    val label = pm.getApplicationLabel(appInfo).toString()
                    packs.add(packageName to label)
                } catch (_: Exception) {
                }
            }
        }
    }
    return packs
}

@Composable
private fun IconPackDialog(
    current: String,
    options: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSelected: (String) -> Unit
) {
    PixelAodSelectionDialog(
        title = stringResource(R.string.title_weather_icon_pack),
        current = current,
        options = options.map { PixelAodSelectionOption(it.first, it.second) },
        cancelLabel = stringResource(android.R.string.cancel),
        onDismiss = onDismiss,
        onSelected = onSelected,
        scrollable = options.size > 6
    )
}

private fun openExternalUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(
            context,
            context.getString(R.string.toast_open_link_failed),
            Toast.LENGTH_SHORT
        ).show()
    }
}
