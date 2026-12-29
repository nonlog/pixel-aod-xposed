package dev.codex.pixelaod;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.AttachedSurfaceControl;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.window.SurfaceSyncGroup;

import java.lang.ref.WeakReference;

/**
 * Pixel-native same-frame AOD fingerprint fade-in bridge for 2001 (unlocked desktop -> AOD) sleep.
 *
 * <p>Attaches an identical vector {@link PixelUdfpsDrawable} (white dashed AOD outline) directly
 * to the {@code NotificationShade} root's {@link android.view.ViewGroupOverlay}, which Android
 * always draws strictly after all children and scrims in {@code View#draw}. On every PreDraw
 * frame it mirrors {@link PixelClockHostView}'s effective alpha (scaled by
 * {@link PixelUdfpsDimmedOverlayPolicy#AOD_OVERLAY_ALPHA}) so the clock and fingerprint icon fade
 * in together on the exact same frames as native Pixel AOD, then hands off seamlessly once
 * {@code OnScreenFingerprintIcon} commits its first {@code Display.STATE_DOZE} frame.</p>
 */
final class PixelUdfps2001EntryBridge {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long SAFETY_AUTO_HIDE_MILLIS = 1_800L;

    private static int generation;
    private static volatile boolean active;
    private static PixelUdfpsDrawable overlayDrawable;
    private static int lastAppliedAlpha = -1;
    private static int boundLeft;
    private static int boundTop;
    private static int boundRight;
    private static int boundBottom;
    private static boolean loggedFirstVisible;
    private static WeakReference<ViewGroup> attachedRootRef = new WeakReference<>(null);
    private static WeakReference<ViewTreeObserver> attachedVtoRef = new WeakReference<>(null);

    private static final ViewTreeObserver.OnPreDrawListener PRE_DRAW_LISTENER = () -> {
        syncAlphaWithClockHost();
        return true;
    };

    private PixelUdfps2001EntryBridge() {
    }

    static boolean isActive() {
        return active;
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
            lastAppliedAlpha = steadyAlpha;
            loggedFirstVisible = false;
            final int gen = ++generation;
            active = true;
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
                }
            }, SAFETY_AUTO_HIDE_MILLIS);
        });
    }

    static void handOffToPrimaryIcon(ImageView primaryIcon, String reason,
            Runnable onBridgeHidden) {
        if (!active) {
            if (onBridgeHidden != null) {
                onBridgeHidden.run();
            }
            return;
        }
        final int gen = generation;
        ViewGroup hostContainer = attachedRootRef.get();
        if (Build.VERSION.SDK_INT >= 34
                && primaryIcon != null
                && primaryIcon.isAttachedToWindow()
                && hostContainer != null
                && hostContainer.isAttachedToWindow()
                && onBridgeHidden != null) {
            try {
                AttachedSurfaceControl primaryAsc = primaryIcon.getRootSurfaceControl();
                if (primaryAsc != null) {
                    SurfaceSyncGroup syncGroup = new SurfaceSyncGroup("PixelUdfps2001Handoff");
                    boolean primaryAdded = syncGroup.add(primaryAsc, onBridgeHidden);
                    if (primaryAdded) {
                        Runnable finishSyncOnMain = () -> {
                            try {
                                AttachedSurfaceControl hostAsc =
                                        hostContainer.getRootSurfaceControl();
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
        if (!active) {
            return;
        }
        active = false;
        generation++;
        detachPreDrawHook();
        removeOverlayFromRoot();
        PixelAodLog.i("hid Pixel UDFPS 2001 same-frame AOD entry bridge reason=" + reason);
    }

    private static void removeOverlayFromRoot() {
        ViewGroup root = attachedRootRef.get();
        PixelUdfpsDrawable drawable = overlayDrawable;
        overlayDrawable = null;
        lastAppliedAlpha = -1;
        if (root != null && drawable != null) {
            try {
                root.getOverlay().remove(drawable);
                root.invalidate(boundLeft, boundTop, boundRight, boundBottom);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void syncAlphaWithClockHost() {
        if (!active) {
            return;
        }
        PixelUdfpsDrawable drawable = overlayDrawable;
        ViewGroup root = attachedRootRef.get();
        if (drawable == null || root == null) {
            return;
        }
        View clockHost = PixelClockPluginHostController.findActivePrimaryHostView();
        float effectiveClockAlpha = computeEffectiveRelativeAlpha(clockHost, root);
        int targetAlpha = Math.max(0, Math.min(255, Math.round(
                effectiveClockAlpha * PixelUdfpsDimmedOverlayPolicy.AOD_OVERLAY_ALPHA * 255f)));
        if (targetAlpha != lastAppliedAlpha) {
            lastAppliedAlpha = targetAlpha;
            drawable.setAlpha(targetAlpha);
            root.invalidate(boundLeft, boundTop, boundRight, boundBottom);
            if (!loggedFirstVisible && targetAlpha > 0) {
                loggedFirstVisible = true;
                PixelAodLog.i("Pixel UDFPS 2001 bridge first visible alpha=" + targetAlpha
                        + " effectiveClockAlpha=" + effectiveClockAlpha);
            }
        }
    }

    private static float computeEffectiveRelativeAlpha(View view, ViewGroup stopAtRoot) {
        if (view == null || !view.isShown()) {
            return 0f;
        }
        float alpha = 1f;
        View current = view;
        while (current != null && current != stopAtRoot) {
            if (current.getVisibility() != View.VISIBLE) {
                return 0f;
            }
            float a = current.getAlpha();
            if (!Float.isFinite(a) || a <= 0f) {
                return 0f;
            }
            alpha *= Math.min(1f, a);
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return Math.max(0f, Math.min(1f, alpha));
    }

    private static void ensurePreDrawHook(ViewGroup root) {
        ViewTreeObserver vto = root.getViewTreeObserver();
        if (vto == null || !vto.isAlive()) {
            return;
        }
        ViewTreeObserver prev = attachedVtoRef.get();
        if (prev == vto) {
            return;
        }
        detachPreDrawHook();
        vto.addOnPreDrawListener(PRE_DRAW_LISTENER);
        attachedVtoRef = new WeakReference<>(vto);
    }

    private static void detachPreDrawHook() {
        ViewTreeObserver prev = attachedVtoRef.get();
        attachedVtoRef = new WeakReference<>(null);
        if (prev != null && prev.isAlive()) {
            try {
                prev.removeOnPreDrawListener(PRE_DRAW_LISTENER);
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
