package dev.codex.pixelaod;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.lang.ref.WeakReference;

/**
 * Pixel-native same-frame AOD fingerprint fade-in bridge for 2001 (unlocked desktop -> AOD) sleep.
 *
 * <p>On OnePlus 12 / ColorOS 17, 2001 desktop sleep keeps {@code OnScreenFingerprintIcon} hidden
 * for ~500ms until {@code Display.STATE_DOZE} activates, whereas Pixel's native AOD fades in the
 * clock and fingerprint icon together on the exact same frames. This bridge mounts an identical
 * {@link PixelUdfpsDrawable} inside the same {@code NotificationShade} root window as
 * {@link PixelClockHostView}, mirrors the clock host's effective fade-in alpha on every PreDraw
 * frame, and hands off seamlessly once {@code OnScreenFingerprintIcon} commits its first DOZE
 * frame (0px shift, 0 highlight spike, 0 disappear-reappear).</p>
 */
final class PixelUdfps2001EntryBridge {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long SAFETY_AUTO_HIDE_MILLIS = 1_800L;

    private static int generation;
    private static volatile boolean active;
    private static WeakReference<ImageView> bridgeViewRef = new WeakReference<>(null);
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
            View rootView = clockHost.getRootView();
            if (!(rootView instanceof ViewGroup)) {
                return;
            }
            ViewGroup root = (ViewGroup) rootView;
            ImageView bridge = ensureBridgeView(root, context);
            if (bridge == null) {
                return;
            }
            PixelUdfpsDrawable drawable = (PixelUdfpsDrawable) bridge.getDrawable();
            drawable.setPressed(false);
            drawable.setExitFadeAlpha(1f);
            drawable.setSuppressedByDimmedOverlay(false);
            drawable.transitionTo(true, true, false, false);

            int size = Math.max(1, drawable.getIntrinsicWidth());
            int[] rootLoc = new int[2];
            try {
                root.getLocationOnScreen(rootLoc);
            } catch (Throwable ignored) {
            }
            int left = Math.round(centerX - size / 2f) - rootLoc[0];
            int top = Math.round(centerY - size / 2f) - rootLoc[1];
            ViewGroup.LayoutParams rawLp = bridge.getLayoutParams();
            if (rawLp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) rawLp;
                if (lp.width != size || lp.height != size
                        || lp.leftMargin != left || lp.topMargin != top) {
                    lp.width = size;
                    lp.height = size;
                    lp.gravity = Gravity.TOP | Gravity.LEFT;
                    lp.leftMargin = left;
                    lp.topMargin = top;
                    bridge.setLayoutParams(lp);
                }
            } else {
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
                lp.gravity = Gravity.TOP | Gravity.LEFT;
                lp.leftMargin = left;
                lp.topMargin = top;
                bridge.setLayoutParams(lp);
            }

            final int gen = ++generation;
            active = true;
            bridge.setVisibility(View.VISIBLE);
            bridge.bringToFront();
            ensurePreDrawHook(root);
            syncAlphaWithClockHost();
            PixelAodLog.i("armed Pixel UDFPS 2001 same-frame AOD entry bridge"
                    + " center=(" + Math.round(centerX) + "," + Math.round(centerY) + ")"
                    + " size=" + size
                    + " reason=" + reason);

            MAIN.postDelayed(() -> {
                if (gen == generation && active) {
                    hideOnMain("safety-timeout");
                }
            }, SAFETY_AUTO_HIDE_MILLIS);
        });
    }

    static void handOffToPrimaryIcon(ImageView primaryIcon, String reason) {
        if (!active) {
            return;
        }
        final int gen = generation;
        if (primaryIcon != null && primaryIcon.isAttachedToWindow()) {
            primaryIcon.postOnAnimation(() -> MAIN.post(() -> {
                if (gen == generation && active) {
                    hideOnMain("primary-doze-handoff:" + reason);
                }
            }));
        } else {
            runOnMain(() -> {
                if (gen == generation && active) {
                    hideOnMain("primary-doze-handoff-immediate:" + reason);
                }
            });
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
        ImageView bridge = bridgeViewRef.get();
        if (bridge != null && bridge.getVisibility() != View.GONE) {
            bridge.setAlpha(0f);
            bridge.setVisibility(View.GONE);
        }
        PixelAodLog.i("hid Pixel UDFPS 2001 same-frame AOD entry bridge reason=" + reason);
    }

    private static void syncAlphaWithClockHost() {
        if (!active) {
            return;
        }
        ImageView bridge = bridgeViewRef.get();
        if (bridge == null) {
            return;
        }
        View clockHost = PixelClockPluginHostController.findActivePrimaryHostView();
        float effectiveClockAlpha = computeEffectiveRelativeAlpha(clockHost, attachedRootRef.get());
        float targetAlpha = effectiveClockAlpha * PixelUdfpsDimmedOverlayPolicy.AOD_OVERLAY_ALPHA;
        if (Math.abs(bridge.getAlpha() - targetAlpha) > 0.002f) {
            bridge.setAlpha(targetAlpha);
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

    private static ImageView ensureBridgeView(ViewGroup root, Context context) {
        ImageView existing = bridgeViewRef.get();
        ViewGroup prevRoot = attachedRootRef.get();
        if (existing != null && prevRoot == root && existing.getParent() == root) {
            return existing;
        }
        if (existing != null && existing.getParent() instanceof ViewGroup) {
            try {
                ((ViewGroup) existing.getParent()).removeView(existing);
            } catch (Throwable ignored) {
            }
        }
        try {
            ImageView view = new ImageView(context.getApplicationContext());
            view.setScaleType(ImageView.ScaleType.CENTER);
            view.setImageDrawable(new PixelUdfpsDrawable(context.getApplicationContext(), true, true));
            view.setClickable(false);
            view.setFocusable(false);
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            view.setElevation(100f);
            view.setAlpha(0f);
            view.setVisibility(View.GONE);
            root.addView(view);
            bridgeViewRef = new WeakReference<>(view);
            attachedRootRef = new WeakReference<>(root);
            return view;
        } catch (Throwable t) {
            PixelAodLog.log("failed to attach Pixel UDFPS 2001 entry bridge view", t);
            return null;
        }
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
