package dev.codex.pixelaod;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.AttachedSurfaceControl;
import android.view.Gravity;
import android.view.SurfaceControl;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lockscreen and pre-DOZE Pixel UDFPS carrier hosted strictly below OPlus's
 * OnScreenFingerprintDimLayer.
 *
 * <p>On global-HBM + DimLayer devices (e.g. OnePlus 12), OPlus SurfaceFlinger hardcodes HWC
 * z-order by window title so {@code OnScreenFingerprintIcon} always sits above
 * {@code OnScreenFingerprintDimLayer}. Keeping the overlay alive through the pre-DOZE transition
 * lets the lockscreen filled circle morph smoothly in-place into the white dashed AOD outline
 * below DimLayer and hand off atomically via {@link AttachedSurfaceControl#applyTransactionOnDraw}
 * once steady DOZE lands (zero double-draw flash and zero blank frame).</p>
 */
final class PixelUdfpsDimmedIconOverlay {
    private static final int[] WINDOW_TYPES = { 2024, 2027, 2026, 2017, 2038 };
    private static final int WINDOW_FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
    private static final String WINDOW_TITLE = "PixelUdfpsDimmedIcon";
    private static final long ALPHA_TRANSITION_DURATION_MS = 280L;
    private static final long SURFACE_TEARDOWN_DELAY_MS = 64L;
    private static final PathInterpolator ALPHA_INTERPOLATOR =
            new PathInterpolator(0.4f, 0f, 0.2f, 1f);

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger visibilityGeneration = new AtomicInteger();
    private final WindowManager windowManager;
    private final ImageView view;
    private final PixelUdfpsDrawable drawable;
    private WindowManager.LayoutParams layoutParams;
    private boolean added;
    private volatile boolean activeRequested;
    private volatile boolean surfaceHiddenByTransaction;
    private int lastX = Integer.MIN_VALUE;
    private int lastY = Integer.MIN_VALUE;
    private int lastSize = -1;

    PixelUdfpsDimmedIconOverlay(Context context, boolean outlineOnly, boolean dark) {
        windowManager = context.getSystemService(WindowManager.class);
        drawable = new PixelUdfpsDrawable(context, outlineOnly, dark);
        view = new ImageView(context);
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setImageDrawable(drawable);
        view.setAlpha(PixelUdfpsDimmedOverlayPolicy.overlayTargetAlpha(outlineOnly));
        view.setVisibility(View.GONE);
    }

    boolean isActiveRequested() {
        return activeRequested;
    }

    void show(float centerX, float centerY, boolean outlineOnly, boolean dark,
            boolean animate, boolean refreshColors) {
        activeRequested = true;
        final int token = visibilityGeneration.incrementAndGet();
        runOnMain(() -> {
            if (visibilityGeneration.get() != token) {
                return;
            }
            int size = Math.max(1, drawable.getIntrinsicWidth());
            int x = Math.round(centerX - size / 2f);
            int y = Math.round(centerY - size / 2f);
            if (!ensureAdded(x, y, size)) {
                activeRequested = false;
                return;
            }
            if (layoutParams != null && (lastX != x || lastY != y || lastSize != size)) {
                layoutParams.x = x;
                layoutParams.y = y;
                layoutParams.width = size;
                layoutParams.height = size;
                lastX = x;
                lastY = y;
                lastSize = size;
                try {
                    windowManager.updateViewLayout(view, layoutParams);
                } catch (Throwable throwable) {
                    PixelAodLog.log("Pixel UDFPS dimmed icon layout update failed", throwable);
                }
            }
            boolean wasHiddenByTx = surfaceHiddenByTransaction;
            boolean wasVisible = view.getVisibility() == View.VISIBLE && !wasHiddenByTx;
            boolean morphOnWake = !wasVisible && !outlineOnly && animate && drawable.isOutlineOnly();
            boolean shouldAnimate = animate && (wasVisible || morphOnWake);
            float targetAlpha = PixelUdfpsDimmedOverlayPolicy.overlayTargetAlpha(outlineOnly);
            drawable.setPressed(false);
            drawable.setExitFadeAlpha(1f);
            drawable.transitionTo(outlineOnly, dark, shouldAnimate, refreshColors);
            view.animate().cancel();
            if (shouldAnimate && SystemAnimationScalePolicy.shouldAnimate(true)
                    && Math.abs(view.getAlpha() - targetAlpha) > 0.005f) {
                view.animate().alpha(targetAlpha)
                        .setDuration(ALPHA_TRANSITION_DURATION_MS)
                        .setInterpolator(ALPHA_INTERPOLATOR)
                        .start();
            } else if (Float.compare(view.getAlpha(), targetAlpha) != 0) {
                view.setAlpha(targetAlpha);
            }
            if (view.getVisibility() != View.VISIBLE) {
                surfaceHiddenByTransaction = false;
                view.setVisibility(View.VISIBLE);
            } else if (wasHiddenByTx) {
                restoreSurfaceVisibilityOnMain();
            }
        });
    }

    void hide() {
        activeRequested = false;
        final int token = visibilityGeneration.incrementAndGet();
        runOnMain(() -> hideOnMainIfCurrent(token));
    }

    /**
     * Hides this overlay in the exact same SurfaceFlinger transaction as {@code primaryAnchor}'s
     * next drawn buffer (eliminating both 2-layer alpha-stacking bright flashes and 1-frame dark
     * gaps), then tears down the invisible WindowManager surface cleanly on main.
     */
    void hideSynchronizedWithPrimaryDraw(View primaryAnchor) {
        if (!activeRequested) {
            return;
        }
        activeRequested = false;
        final int token = visibilityGeneration.incrementAndGet();
        if (primaryAnchor != null && primaryAnchor.isAttachedToWindow()
                && tryAttachAtomicHideToPrimaryDraw(primaryAnchor)) {
            surfaceHiddenByTransaction = true;
            PixelAodLog.i("Pixel UDFPS dimmed icon atomic handoff scheduled via applyTransactionOnDraw");
            mainHandler.postDelayed(() -> hideOnMainIfCurrent(token), SURFACE_TEARDOWN_DELAY_MS);
            return;
        }
        runOnMain(() -> hideOnMainIfCurrent(token));
    }

    private boolean tryAttachAtomicHideToPrimaryDraw(View primaryAnchor) {
        if (Build.VERSION.SDK_INT < 31) {
            return false;
        }
        try {
            SurfaceControl overlaySc = resolveOverlaySurfaceControl();
            if (overlaySc == null || !overlaySc.isValid()) {
                return false;
            }
            AttachedSurfaceControl primaryAsc = primaryAnchor.getRootSurfaceControl();
            if (primaryAsc == null) {
                return false;
            }
            primaryAnchor.invalidate();
            try (SurfaceControl.Transaction hideTx = new SurfaceControl.Transaction()) {
                hideTx.setAlpha(overlaySc, 0f);
                hideTx.setVisibility(overlaySc, false);
                return primaryAsc.applyTransactionOnDraw(hideTx);
            }
        } catch (Throwable throwable) {
            PixelAodLog.log("Pixel UDFPS dimmed icon atomic handoff failed", throwable);
            return false;
        }
    }

    private void restoreSurfaceVisibilityOnMain() {
        surfaceHiddenByTransaction = false;
        if (Build.VERSION.SDK_INT < 29) {
            return;
        }
        try {
            SurfaceControl overlaySc = resolveOverlaySurfaceControl();
            if (overlaySc == null || !overlaySc.isValid()) {
                return;
            }
            try (SurfaceControl.Transaction showTx = new SurfaceControl.Transaction()) {
                showTx.setAlpha(overlaySc, 1f);
                showTx.setVisibility(overlaySc, true);
                boolean attached = false;
                if (Build.VERSION.SDK_INT >= 31) {
                    AttachedSurfaceControl asc = view.getRootSurfaceControl();
                    if (asc != null) {
                        view.invalidate();
                        attached = asc.applyTransactionOnDraw(showTx);
                    }
                }
                if (!attached) {
                    showTx.apply();
                }
            }
        } catch (Throwable throwable) {
            PixelAodLog.log("Pixel UDFPS dimmed icon surface restore failed", throwable);
        }
    }

    private SurfaceControl resolveOverlaySurfaceControl() {
        if (Build.VERSION.SDK_INT < 29 || !added) {
            return null;
        }
        try {
            Object root = ModernHookBridge.callMethod(view, "getViewRootImpl");
            Object value = root != null
                    ? ModernHookBridge.callMethod(root, "getSurfaceControl")
                    : null;
            if (value instanceof SurfaceControl && ((SurfaceControl) value).isValid()) {
                return (SurfaceControl) value;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void hideOnMainIfCurrent(int token) {
        if (visibilityGeneration.get() != token) {
            return;
        }
        activeRequested = false;
        surfaceHiddenByTransaction = false;
        view.animate().cancel();
        if (added && view.getVisibility() != View.GONE) {
            view.setVisibility(View.GONE);
        }
    }

    void destroy() {
        activeRequested = false;
        surfaceHiddenByTransaction = false;
        visibilityGeneration.incrementAndGet();
        runOnMain(() -> {
            if (!added || windowManager == null) {
                return;
            }
            view.animate().cancel();
            try {
                windowManager.removeViewImmediate(view);
            } catch (Throwable ignored) {
            }
            added = false;
            layoutParams = null;
        });
    }

    private boolean ensureAdded(int x, int y, int size) {
        if (added) {
            return true;
        }
        if (windowManager == null) {
            PixelAodLog.log("Pixel UDFPS dimmed icon unavailable reason=no-window-manager");
            return false;
        }
        Throwable lastError = null;
        for (int type : WINDOW_TYPES) {
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    size, size, type, WINDOW_FLAGS, PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.START;
            params.x = x;
            params.y = y;
            params.windowAnimations = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                params.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
                params.setFitInsetsTypes(0);
            } else if (Build.VERSION.SDK_INT >= 28) {
                params.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            params.setTitle(WINDOW_TITLE);
            try {
                windowManager.addView(view, params);
                added = true;
                layoutParams = params;
                lastX = x;
                lastY = y;
                lastSize = size;
                PixelAodLog.i("Pixel UDFPS dimmed icon overlay added type=" + type
                        + " x=" + x + " y=" + y + " size=" + size);
                return true;
            } catch (Throwable throwable) {
                lastError = throwable;
            }
        }
        PixelAodLog.log("Pixel UDFPS dimmed icon overlay add failed", lastError);
        return false;
    }

    private void runOnMain(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            mainHandler.post(runnable);
        }
    }
}
