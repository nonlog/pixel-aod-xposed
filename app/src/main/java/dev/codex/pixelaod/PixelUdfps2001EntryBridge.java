package dev.codex.pixelaod;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.AttachedSurfaceControl;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.window.SurfaceSyncGroup;

import java.lang.ref.WeakReference;

/**
 * Pixel-native same-frame AOD fingerprint fade-in bridge for 2001 (unlocked desktop -> AOD) sleep.
 *
 * <p>Attaches an identical vector {@link PixelUdfpsDrawable} (white dashed AOD outline) to
 * {@link PixelClockHostView}'s {@link android.view.ViewGroupOverlay} (below {@code AodMaskView})
 * at steady AOD alpha ({@link PixelUdfpsDimmedOverlayPolicy#AOD_OVERLAY_ALPHA}) so the clock and
 * fingerprint icon fade in together under the exact same mask curve, then hands off atomically
 * via {@link SurfaceSyncGroup} once {@code OnScreenFingerprintIcon} commits its first
 * {@code Display.STATE_DOZE} frame.</p>
 */
final class PixelUdfps2001EntryBridge {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long SAFETY_AUTO_HIDE_MILLIS = 1_800L;
    private static final Object HANDOFF_LOCK = new Object();

    private static volatile int generation;
    private static volatile boolean active;
    private static volatile boolean handoffInProgress;
    private static PixelUdfpsDrawable overlayDrawable;
    private static int boundLeft;
    private static int boundTop;
    private static int boundRight;
    private static int boundBottom;
    private static WeakReference<ViewGroup> attachedRootRef = new WeakReference<>(null);

    private PixelUdfps2001EntryBridge() {
    }

    static boolean isActive() {
        return active;
    }

    static boolean isHandoffInProgress() {
        return handoffInProgress;
    }

    static void armForNonLockscreenAodEntry(
            Context context,
            float centerX,
            float centerY,
            String reason) {
        if (context == null || !(centerX > 0f && centerY > 0f)) {
            return;
        }
        runOnMain(() -> {
            if (!PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_MODULE_ENABLED, true)
                    || !PixelAodSettings.getBoolean(context, PixelAodSettings.KEY_CUSTOM_AOD, true)
                    || !PixelAodUdfpsRuntimePolicy.replacementRequested(context)
                    || !PanoramicAodHardwareBridge.isHardwareChannelArmed()
                    || PixelAodClockView.isPocketGuardActive()
                    || PixelAodClockView.isDeviceInteractive(context)) {
                return;
            }
            View clockHost = PixelClockPluginHostController.findActivePrimaryHostView();
            if (clockHost == null) {
                return;
            }
            ViewGroup hostContainer = null;
            if (clockHost instanceof ViewGroup) {
                hostContainer = (ViewGroup) clockHost;
            } else if (clockHost.getParent() instanceof ViewGroup) {
                hostContainer = (ViewGroup) clockHost.getParent();
            } else if (clockHost.getRootView() instanceof ViewGroup) {
                hostContainer = (ViewGroup) clockHost.getRootView();
            }
            if (hostContainer == null) {
                return;
            }
            removeOverlayFromRoot();

            PixelUdfpsDrawable drawable = new PixelUdfpsDrawable(
                    context.getApplicationContext(), true, true);
            drawable.setPressed(false);
            drawable.setExitFadeAlpha(1f);
            drawable.setSuppressedByDimmedOverlay(false);
            drawable.transitionTo(true, true, false, false);

            int size = Math.max(1, drawable.getIntrinsicWidth());
            int[] hostLoc = new int[2];
            try {
                hostContainer.getLocationOnScreen(hostLoc);
            } catch (Throwable ignored) {
            }
            int left = Math.round(centerX - size / 2f) - hostLoc[0];
            int top = Math.round(centerY - size / 2f) - hostLoc[1];
            boundLeft = left;
            boundTop = top;
            boundRight = left + size;
            boundBottom = top + size;
            drawable.setBounds(boundLeft, boundTop, boundRight, boundBottom);
            int steadyAlpha = Math.round(PixelUdfpsDimmedOverlayPolicy.AOD_OVERLAY_ALPHA * 255f);
            drawable.setAlpha(steadyAlpha);

            try {
                hostContainer.getOverlay().add(drawable);
            } catch (Throwable t) {
                PixelAodLog.log("failed to add Pixel UDFPS 2001 entry bridge overlay", t);
                return;
            }

            overlayDrawable = drawable;
            attachedRootRef = new WeakReference<>(hostContainer);
            final int gen;
            synchronized (HANDOFF_LOCK) {
                gen = ++generation;
                handoffInProgress = false;
                active = true;
            }
            hostContainer.invalidate(boundLeft, boundTop, boundRight, boundBottom);
            PixelAodLog.i("armed Pixel UDFPS 2001 same-frame AOD entry bridge"
                    + " center=(" + Math.round(centerX) + "," + Math.round(centerY) + ")"
                    + " bounds=[" + boundLeft + "," + boundTop + "," + boundRight + "," + boundBottom + "]"
                    + " host=" + hostContainer.getClass().getSimpleName()
                    + " alpha=" + steadyAlpha
                    + " reason=" + reason);

            MAIN.postDelayed(() -> {
                if (gen == generation && active) {
                    hideOnMain("safety-timeout");
                    PixelUdfpsController.refreshVisualStateAfter2001BridgeExit("safety-timeout");
                }
            }, SAFETY_AUTO_HIDE_MILLIS);
        });
    }

    static void handOffToPrimaryIcon(ImageView primaryIcon, String reason,
            Runnable onBridgeHidden) {
        final int gen;
        synchronized (HANDOFF_LOCK) {
            if (!active) {
                if (onBridgeHidden != null) {
                    onBridgeHidden.run();
                }
                return;
            }
            if (handoffInProgress) {
                return;
            }
            handoffInProgress = true;
            gen = generation;
        }
        ViewGroup hostContainer = attachedRootRef.get();
        if (Build.VERSION.SDK_INT >= 34
                && primaryIcon != null
                && primaryIcon.isAttachedToWindow()
                && hostContainer != null
                && onBridgeHidden != null) {
            try {
                AttachedSurfaceControl primaryAsc = primaryIcon.getRootSurfaceControl();
                if (primaryAsc != null) {
                    SurfaceSyncGroup syncGroup = new SurfaceSyncGroup("PixelUdfps2001Handoff");
                    boolean primaryAdded = syncGroup.add(primaryAsc, onBridgeHidden);
                    if (primaryAdded) {
                        Runnable finishSyncOnMain = () -> {
                            try {
                                AttachedSurfaceControl hostAsc = hostContainer.isAttachedToWindow()
                                        ? hostContainer.getRootSurfaceControl()
                                        : null;
                                boolean hostAdded = false;
                                if (hostAsc != null) {
                                    hostAdded = syncGroup.add(hostAsc, () -> {
                                        if (gen == generation && active) {
                                            hideOnMain("primary-doze-handoff-sync:" + reason);
                                        }
                                    });
                                }
                                if (!hostAdded && gen == generation && active) {
                                    hideOnMain("primary-doze-handoff:" + reason);
                                }
                            } finally {
                                syncGroup.markSyncReady();
                            }
                        };
                        if (Looper.myLooper() == Looper.getMainLooper()) {
                            finishSyncOnMain.run();
                        } else {
                            MAIN.postAtFrontOfQueue(finishSyncOnMain);
                        }
                        return;
                    }
                    syncGroup.markSyncReady();
                }
            } catch (Throwable t) {
                PixelAodLog.log("SurfaceSyncGroup 2001 handoff failed, using fallback", t);
            }
        }
        Runnable task = () -> {
            if (gen == generation && active) {
                hideOnMain("primary-doze-handoff:" + reason);
            }
            if (onBridgeHidden != null) {
                Handler iconHandler = primaryIcon != null ? primaryIcon.getHandler() : null;
                if (iconHandler != null) {
                    iconHandler.postAtFrontOfQueue(onBridgeHidden);
                } else {
                    onBridgeHidden.run();
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            MAIN.postAtFrontOfQueue(task);
        }
    }

    static void hideImmediately(String reason) {
        if (!active) {
            return;
        }
        runOnMain(() -> hideOnMain(reason));
    }

    private static void hideOnMain(String reason) {
        synchronized (HANDOFF_LOCK) {
            if (!active) {
                handoffInProgress = false;
                return;
            }
            active = false;
            handoffInProgress = false;
            generation++;
        }
        removeOverlayFromRoot();
        PixelAodLog.i("hid Pixel UDFPS 2001 same-frame AOD entry bridge reason=" + reason);
    }

    private static void removeOverlayFromRoot() {
        ViewGroup root = attachedRootRef.get();
        PixelUdfpsDrawable drawable = overlayDrawable;
        overlayDrawable = null;
        if (root != null && drawable != null) {
            try {
                root.getOverlay().remove(drawable);
                root.invalidate(boundLeft, boundTop, boundRight, boundBottom);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void runOnMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            MAIN.post(action);
        }
    }
}
