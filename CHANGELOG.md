# Changelog

## [Unreleased]

## [0.2.0] - 2026-12-31
> Compatibility Notice: New Panoramic hardware AOD and sleep/wake optimizations in this release have only been tested on **OnePlus 12 (ColorOS 17 `CPH2573_17.0.2.300(EX01)`, Android 17 / SDK 37)**. If you encounter any issues on other devices or ROM versions, please open an [issue](https://github.com/nonlog/pixel-aod-xposed/issues).
> 兼容性说明：本次新增的 Panoramic 硬件通道息屏与动画优化仅在 **OnePlus 12（ColorOS 17 `CPH2573_17.0.2.300(EX01)`，Android 17 / SDK 37）** 上测试通过，如在其他机型或系统版本遇到问题请提交 [Issue](https://github.com/nonlog/pixel-aod-xposed/issues)。

### English
#### Improvements
- Switched ColorOS / OxygenOS Panoramic (Workshop) AOD to the native Panoramic hardware display channel for direct `ON -> DOZE_SUSPEND` transitions, eliminating the vendor LP1 blackout flash across Power Saving, All-Day, Scheduled, and Keep-AOD-While-Charging modes.
- Added ambient-light adaptive AOD brightness for Panoramic DOZE that smoothly ramps from pre-sleep brightness without abrupt dim-then-brighten plunges.
- Reduced desktop sleep-to-AOD and AOD-to-lockscreen wake latency by deferring non-critical notification polls and ambient light sensor registration off the SystemUI main-thread first-frame path, prewarming morph fonts, and synchronizing desktop dimming start with the first VSYNC frame.
- Improved the in-app update dialog with scrollable release notes, clean Markdown formatting, locale-aware bilingual display, and a cached update proxy endpoint with GitHub API fallback.

#### Bug Fixes
- Fixed desktop double-tap lock and power-button sleep briefly flashing back to the home screen or wallpaper before hard-cutting to AOD on ColorOS 17.
- Eliminated UDFPS fingerprint icon multi-flicker, disappear-reappear glitches, and double-draw flashes across lockscreen/desktop-to-AOD and wake handoffs via atomic `SurfaceSyncGroup` handoff and same-frame overlay bridging.
- Fixed lockscreen notification stack blur ghosting during sleep/wake, contextual card (Tomorrow's Weather / Flashlight) wake drift, bouncer clock bounce, post-Quick-Settings hidden UDFPS icon, and stale AOD fingerprint touch wake issues.

### 中文
#### 新特性与优化
- **Panoramic 硬件通道直通 `ON -> DOZE_SUSPEND`**：ColorOS / OxygenOS 全景息屏（Workshop AOD）改走原生 Panoramic 硬件显示通道，消除省电、全天、定时与充电常亮模式下的原厂 LP1 黑屏闪断。
- **环境光自适应 AOD 亮度**：进入 Panoramic DOZE 时从息屏前亮度平滑过渡，并按室内外光线动态调节，避免低光下骤暗再回亮。
- **息屏与唤醒提速**：将非关键通知轮询与光线传感器注册移出 SystemUI 主线程首帧路径、预热变宽字体，并将桌面息屏淡黑对齐首个 VSYNC 帧，显著降低桌面息屏与唤醒延迟。
- **应用内更新弹窗优化**：支持长日志滚动、清洗原始 Markdown 符号、按系统语言优先展示中文/英文更新日志，并接入带缓存的更新检查代理（失败自动回退 GitHub API）。

#### 问题修复
- 修复 ColorOS 17 桌面双击锁屏与按电源键息屏时，短暂黑屏后回亮桌面或露出纯壁纸再硬切 AOD 的问题。
- 通过 `SurfaceSyncGroup` 跨窗口原子交接与同帧叠加层桥接，消除锁屏/桌面进 AOD 及唤醒过程中的屏下指纹图标（UDFPS）多闪、消失重现与双绘闪烁。
- 修复息屏/唤醒时锁屏通知栈毛玻璃残留、明日天气/手电筒卡片唤醒漂移、输密码界面时钟跳动、下拉控制中心后指纹图标残留隐藏以及息屏指纹误触唤醒问题。

## [0.1.82] - 2026-12-25
### Bug Fixes
- Fixed the Pixel AOD session never starting and **Keep AOD while charging** having no effect on OxygenOS 16.0.5 Classic AOD devices where `AodRecord` omits `dispatch(event)` and inlines `AodUpdateManager#isDisplayModeAllowUpdateClock()` into `AodRecord#needUpdateClock()`, while keeping Panoramic / Workshop (`KeyguardPlugin`) AOD hosts untouched ([#11](https://github.com/nonlog/pixel-aod-xposed/pull/11), thanks to [@Ruchan10](https://github.com/Ruchan10)).
- Fixed the clock disappearing for about one second between the lockscreen and AOD on OxygenOS 16.0.5 Classic AOD so the Pixel clock morphs straight into AOD without the vendor panel-off pulse and black mask in between ([#11](https://github.com/nonlog/pixel-aod-xposed/pull/11)).

### Improvements
- Added an optional **Colored Notification Icons** setting (off by default) that renders full-color app icons on AOD while keeping Android/SystemUI status icons monochrome-tinted as templates and clearing stale tints across reused icon slots ([#11](https://github.com/nonlog/pixel-aod-xposed/pull/11), thanks to [@Ruchan10](https://github.com/Ruchan10)).

## [0.1.81] - 2026-12-24
### Bug Fixes
- Aligned Android 17 compact and immersed clock digit spacing with native Pixel `FlexClockTextView` proportional (`pnum`) glyph advances and leading painted-ink alignment, eliminating over-wide `'0'` digit expansion and right-edge Date/Weather clamping at `00:xx` times (and preventing `'1'` glyph-shape jumps across `LARGE` and `SMALL` clock transitions).
- Fixed a rare cold-boot main-thread re-entrancy race in `PixelClockPluginHostController` and `PixelStandaloneAodHostController` that could leave an orphaned `AOD_SMALL` `PixelClockHostView` overlapping the active lockscreen clock when SystemUI restarted during a sleep transition, and added direct `KeyguardPlugin#release()` lifecycle cleanup.
- Fixed the compact lockscreen clock briefly appearing too high and drifting downward after expanding and collapsing the lockscreen notification shade (`KEYGUARD` <-> `SHADE_LOCKED`).

### Improvements
- Downgraded expected legacy class-availability probes (`com.oplus.egview.widget.NotificationView` and `com.android.systemui.animation.TextAnimator`) on ColorOS 17 from error stack traces to single-line debug logs.

## [0.1.80] - 2026-12-23
### Bug Fixes
- Fixed lockscreen clock not collapsing to compact size when notifications or standalone Fluid Cloud / media cards appear on ColorOS 17.0.1+ (`OplusKeyguardClockViewModel#setSuppressSmallSizeDeliver`), and synchronized notification stack top padding (`stackScrollerPadding` and `stackScrollerPaddingExpanded`) after delayed clock-size transitions ([#10](https://github.com/nonlog/pixel-aod-xposed/issues/10)).
- Fixed post-transition downward clock drift when entering AOD from the large lockscreen clock while lockscreen-only contextual cards (such as Tomorrow's Weather Forecast) fade out.

### Improvements
- Added a tip banner on the Lockscreen settings page recommending ColorOS **List** lockscreen notification style over **Stack** mode for optimal card alignment below the compact Pixel clock.

## [0.1.79] - 2026-12-22
### Bug Fixes
- Fixed Pixel Peek avatar resolution for group conversations (such as Telegram / NagramX) to match Android's `MessagingStyle` / `ConversationLayout` priority: prefer the conversation `ShortcutInfo` icon (group photo) over `largeIcon`, and avoid substituting an individual message sender's avatar when a group has no photo.

### Improvements
- Added `group_messaging` and `group_no_icon` broadcast test presets to `TestNotificationReceiver` for verifying group conversation shortcut avatars on device.

## [0.1.78] - 2026-12-20
### Improvements
- Added 400ms variable-weight charging clock breathing animation on plug-in and seamless 2-line tomorrow weather forecast transitions across LARGE and SMALL clock sizes.
- Added inline next-alarm indicator in the Smartspace date/weather row and estimated charging time remaining with charging limit status in the bottom battery view.
- Added lockscreen Smartspace tap actions (open Calendar on date tap, Weather on weather/forecast tap) and an active flashlight Smartspace reminder with lockscreen tap-to-turn-off.
- Added smooth per-digit vertical roll animations on lockscreen minute ticks with synchronous transition start and ease-out outgoing ghost exit.
- Upgraded Settings segmented controls to Material 3 Expressive sliding pills with spring motion and animated selection checkmarks, improved AOD notification icon masking, and added an experimental default-off AOD Live Updates toggle.

### Bug Fixes
- Aligned AOD left content inset (32 dp) and horizontal burn-in offset (+/-8 dp) with Android 17 Pixel SystemUI so AOD clock, Smartspace, and notification icons no longer hug the left edge at negative burn-in phases.
- Kept Power Saving AOD and DOZE state stable during active Pixel Peek, prevented UDFPS overlap on large clock with 2-line forecast, and fixed Pixel Peek avatar/icon contrast and cross-package loading.
- Fixed Fluid Cloud concurrent timer slot tracking and guarded API 28 Person/MessagingStyle calls in test notification helpers.

## [0.1.77] - 2026-12-17
### Improvements
- Redesigned the Tomorrow's Weather Forecast Smartspace card into a two-line Android 17 Pixel layout showing tomorrow's temperature and city on line 1 with a colored weather icon and temperature comparison on line 2.
- Added ColorOS / OnePlus system weather ContentProvider daily forecast support so tomorrow's weather forecast works out of the box without requiring Breezy Weather (with `Auto`, `System Weather`, and `Breezy Weather` source routing).
- Restricted tomorrow's weather forecast card to the lockscreen so AOD stays uncluttered while keeping media and notification spacing balanced.

### Bug Fixes
- Fixed a visual overlap between AOD media playback info and the tomorrow weather forecast card during the AOD-to-lockscreen wake transition by coordinating content fade-out and deferred card reveal.

## [0.1.76] - 2026-12-15
### Improvements
- Aligned lockscreen and AOD clock typography, proportions, spacing, Do Not Disturb At a Glance chip, notification icon row, overflow dot, and battery status tiers with Android 17 Pixel styling.
- Added live Clock Style (`Android 17` / `Classic`) and Notification Peek Style (`Material 3` / `Classic`) switching in Settings without restarting SystemUI.
- Replaced the top ColorOS lock and face-unlock indicator with authentic Pixel/AOSP lock and face-unlock vector icons and animations (scanning pulse, 3D flip on unlock, and horizontal shake on failure), spaced symmetrically between the camera cutout and compact clock.
- Added an About section in Settings with a built-in GitHub Releases update checker, and updated Settings navigation with Material 3 Expressive transitions, a spring-gliding bottom bar indicator, and a top-right Restart SystemUI shortcut.

### Bug Fixes
- Improved Dynamic Wallpaper (Monet) Tone 90 clock color accuracy on Android 15+ with automatic refresh on wallpaper and dark/light theme changes, and restored lockscreen-only readability shadows for date and weather.
- Centered compact clock date and weather cleanly, raised lockscreen notification and media cards below the compact clock, and aligned AOD media and tomorrow's forecast layouts.
- Locked Material 3 Notification Peek card colors per session, disabled Force Dark interference, and fixed icon tinting and forecast localization.
- Removed accidental reset buttons from individual Settings subpages and fixed tap haptics on the lockscreen clock.

## [0.1.75] - 2026-12-14
### Bug Fixes
- Fixed AOD clock not appearing on OxygenOS 16 / ColorOS devices that use Classic AOD (`ClassicAodController`, such as OnePlus Nord CE 5) ([#8](https://github.com/nonlog/pixel-aod-xposed/issues/8)).
- Fixed **Keep AOD While Charging** not activating on non-foldable OxygenOS 16 devices ([#9](https://github.com/nonlog/pixel-aod-xposed/issues/9)).
- Prevented lockscreen notifications from overlapping or appearing above the compact clock, and added a **Notification Gap** slider in Settings ([#7](https://github.com/nonlog/pixel-aod-xposed/pull/7), thanks to [@Ruchan10](https://github.com/Ruchan10)).
- Fixed **Lockscreen Weight** and **AOD Weight** sliders not taking effect on the active clock renderer.
- Improved Dynamic Wallpaper (Monet) color resolution for the Pixel fingerprint icon, localized AOD charging status labels, and aligned Pixel Notification Peek margins (`32dp`) and variable font rendering.

## [0.1.74] - 2026-11-26
### Bug Fixes
- The Pixel fingerprint circle on the lock screen no longer stays overly bright on OLED displays.
- Turning off the screen no longer briefly flashes the fingerprint circle when entering AOD.
- Fingerprint icon brightness now follows the system brightness properly without being overwritten.

## [0.1.73] - 2026-11-26
### Bug Fixes
- Consecutive notifications now refresh Pixel Peek instead of only showing the first one.

## [0.1.72] - 2026-11-25
### Bug Fixes
- Lock screen lyrics no longer disappear when entering Panoramic AOD ([#6](https://github.com/nonlog/pixel-aod-xposed/issues/6)).

## [0.1.71] - 2026-11-24
### Bug Fixes
- Compact AOD At a Glance rows (tomorrow's forecast, weather alerts, and calendar events) now maintain symmetric `12dp` clearance below both the compact clock and the date/weather block.
- Prevented blank lockscreen clock rendering after a SystemUI restart or when using non-default system clock styles on ColorOS 17.
- Allowed settings row titles and descriptions to wrap naturally without single-line truncation, and added Breezy Weather **Data sharing** setup hints.

## [0.1.70] - 2026-11-24
### Bug Fixes
- Added System Weather support across both CN ColorOS (`com.coloros.weather2`, `com.coloros.weather.service`) and Global OxygenOS (`net.oneplus.weather`), with automatic day/night icon synthesis and stock lockscreen weather fallback.

## [0.1.69] - 2026-11-24
### Improvements
- Added monochrome status bar icon compatibility with `com.fankes.coloros.notify`, including pixel-level monochrome chroma validation when uninstalled.
- Updated Pixel Notification Peek to render directly on pure OLED black aligned with the compact clock.
- Updated the Settings app to Material 3 Expressive dynamic color surfaces, segmented row dividers, pill switches, and floating bottom navigation.

### Bug Fixes
- Restored the flashlight AOD status icon on ColorOS 17 when Fluid Cloud skips posting a standard notification, and expanded Fluid Cloud / system icon support (alarm, screen recorder, sound recorder, in-call, USB, hotspot, VPN, and screen cast).

## [0.1.68] - 2026-11-23
### Improvements
- Added ColorOS 17 / Android 17 `KeyguardPlugin` clock integration and a self-contained Google Sans Flex variable-font morph runtime when SystemUI omits `TextAnimator`.
- Added live **Clock Width** (`wdth`), **Clock Roundness** (`ROND`), and **Clock Color** (Dynamic Wallpaper Monet vs Pure White) settings.
- Bundled the 12-icon Google Weather pack as the default weather icon set and added **Auto** / **System Weather** / **Breezy Weather** data source switching.
- Rebuilt the Settings dashboard layout with grouped cards, weather source selector, bottom navigation dock, and quick SystemUI restart action.

### Bug Fixes
- Kept the AOD clock visible above incoming Pixel Notification Peek cards and avoided collisions with ColorOS lockscreen widgets below the large clock.
- Prevented clock weight jumps on AOD biometric failure and suppressed native ColorOS 17 UDFPS exit flashes.

## [0.1.67] - 2026-11-22
### Improvements
- Added automated GitHub Actions release signing and SHA-256 verification workflow, and removed unused `ezxhelper` dependencies.
- Hardened ColorOS 17 / Android 17 startup hooks, generalized build-version handoff detection for `16.1+` and `17.0.x`, and bounded compressed weather broadcast payloads.

## [0.1.46] - 2026-09-11
### Improvements
- Synchronized native AOD fingerprint icon reveal with the system AOD transition, hardened weather relay GZIP decompression and intent extras, and modernized libxposed API 101 static-scope packaging (`com.android.systemui`).
