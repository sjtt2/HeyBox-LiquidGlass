package com.hbmod.liquidglass;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;

final class LiquidGlassHostLayout extends FrameLayout {

    static final Object GLASS_TAG = new Object();

    /** Light frost fallback for devices without RuntimeShader. */
    private static final float SAMPLE_SCALE_LEGACY = 0.4f;
    private static final int BLUR_RADIUS_LEGACY = 3;
    private static final float SATURATION_BOOST = 1.08f;

    private final ViewGroup mSampleRoot;
    private final float mDensity;
    private final android.widget.RadioGroup mThemeProbe;
    private boolean mDarkMode;
    private int mCaptureCount;

    private final boolean mUseAgsl;

    /** Frost-preview override: forces the legacy StackBlur pipeline even on
     *  AGSL devices so users can see the API 26-32 fallback look. */
    private boolean mForceLegacy;

    /** Tuner for the vendored QmDeve renderer (API 33+). Null = legacy frost path. */
    interface GlassTuner {
        void onSize(int w, int h, float cornerRadius);
        void onTheme(boolean dark);
    }

    private GlassTuner mTuner;

    private final Paint mBackdropPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Bitmap mRegionBuf;
    private boolean mCapturing;

    private ViewTreeObserver.OnPreDrawListener mPreDrawListener;

    LiquidGlassHostLayout(Context context, ViewGroup sampleRoot, ViewGroup bar) {
        super(context);
        mSampleRoot = sampleRoot;
        mDensity = context.getResources().getDisplayMetrics().density;
        Boolean detected = null; // uiMode is authoritative for this app
        mDarkMode = isSystemNight(context);
        mThemeProbe = bar instanceof android.widget.RadioGroup
                ? (android.widget.RadioGroup) bar : null;
        mUseAgsl = Build.VERSION.SDK_INT >= 33;
        mForceLegacy = GlassConfig.forceFrost;
        setTag(GLASS_TAG);
        setWillNotDraw(false);
        setupPaints();
        HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                "host created: sdk=" + Build.VERSION.SDK_INT
                        + " path=" + (useLegacy() ? "legacy-frost" : "agsl")
                        + " dark=" + mDarkMode + " source="
                        + (detected != null ? "text-color" : "uiMode"));
    }

    /** Activates the vendored QmDeve renderer; disables internal frost drawing. */
    void setGlassTuner(GlassTuner tuner) {
        mTuner = tuner;
    }

    /** Toggles the legacy frost preview at runtime (settings dialog). */
    void setLegacyFrost(boolean on) {
        if (mForceLegacy == on) {
            return;
        }
        mForceLegacy = on;
        setupPaints();
        invalidate();
    }

    private boolean useLegacy() {
        return !mUseAgsl || mForceLegacy;
    }

    @SuppressWarnings("unused")
    private static boolean isSystemNight(Context context) {
        int mode = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * Follows the app's actual rendering: bright nav text means a dark bar.
     * Works regardless of whether the app uses uiMode or its own skin engine.
     */
    static Boolean detectDarkFromText(ViewGroup bar) {
        if (bar == null) {
            return null;
        }
        try {
            for (int i = 0; i < bar.getChildCount(); i++) {
                View c = bar.getChildAt(i);
                if (c instanceof android.widget.TextView) {
                    android.content.res.ColorStateList csl =
                            ((android.widget.TextView) c).getTextColors();
                    if (csl == null) {
                        continue;
                    }
                    int col = csl.getDefaultColor();
                    float lum = (0.299f * Color.red(col)
                            + 0.587f * Color.green(col)
                            + 0.114f * Color.blue(col)) / 255f;
                    return lum > 0.5f;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void setupPaints() {
        if (useLegacy()) {
            mBorderPaint.setColor(mDarkMode ? 0x24FFFFFF : 0x38FFFFFF);
            mBorderPaint.setStyle(Paint.Style.STROKE);
            mBorderPaint.setStrokeWidth(Math.max(mDensity * 0.8f, 0.75f));
        }
    }

    void attach() {
        detach();
        mPreDrawListener = () -> {
            if (!mCapturing && isAttachedToWindow()
                    && getVisibility() == VISIBLE
                    && getWidth() > 0 && getHeight() > 0) {
                capture();
            }
            return true;
        };
        mSampleRoot.getViewTreeObserver().addOnPreDrawListener(mPreDrawListener);
        invalidate();
        playRevealAnimation();
    }

    void detach() {
        if (mPreDrawListener != null) {
            mSampleRoot.getViewTreeObserver().removeOnPreDrawListener(mPreDrawListener);
            mPreDrawListener = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        detach();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float radius = Math.min(h * 0.46f, 30f * mDensity);
        if (mTuner != null && !mForceLegacy) {
            mTuner.onSize(w, h, radius);
        }
    }

    private float sampleScale() {
        return useLegacy() ? SAMPLE_SCALE_LEGACY : 1.0f;
    }

    private void capture() {
        try {
            mCapturing = true;
            maybeRefreshTheme();
            if (mTuner != null && !mForceLegacy) {
                // External GPU renderer records content itself; no bitmaps needed.
                return;
            }
            int w = getWidth();
            int h = frostHeight();
            if (w <= 0 || h <= 0 || mSampleRoot.getWidth() <= 0) {
                return;
            }
            ensureRegionBuffer(w, h);

            Canvas c = new Canvas(mRegionBuf);
            float scale = sampleScale();
            int[] rootLoc = new int[2];
            int[] selfLoc = new int[2];
            mSampleRoot.getLocationOnScreen(rootLoc);
            getLocationOnScreen(selfLoc);
            float dx = selfLoc[0] - rootLoc[0];
            float dy = selfLoc[1] - rootLoc[1];

            c.save();
            c.clipRect(0f, 0f, w, h);
            c.scale(scale, scale);
            c.translate(-dx, -dy);
            int vis = getVisibility();
            setVisibility(INVISIBLE);
            try {
                mSampleRoot.draw(c);
            } finally {
                setVisibility(vis);
                c.restore();
            }

            applySaturationBoost(mRegionBuf);
            if (useLegacy()) {
                StackBlur.blur(mRegionBuf, legacyBlurRadius());
            }
            invalidate();
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("capture failed", t);
        } finally {
            mCapturing = false;
        }
    }

    private void ensureRegionBuffer(int w, int h) {
        float scale = sampleScale();
        int bw = Math.max(Math.round(w * scale), 1);
        int bh = Math.max(Math.round(h * scale), 1);
        if (mRegionBuf == null
                || mRegionBuf.isRecycled()
                || mRegionBuf.getWidth() != bw
                || mRegionBuf.getHeight() != bh) {
            Bitmap old = mRegionBuf;
            mRegionBuf = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            if (old != null && !old.isRecycled()) {
                old.recycle();
            }
        } else {
            mRegionBuf.eraseColor(android.graphics.Color.TRANSPARENT);
        }
    }

    /** Re-evaluates dark/light periodically so theme switches follow the app live.
     *  Uses the activity uiMode: heybox resolves day/night via standard
     *  values-night qualifiers, so this mirrors the app's real theme. */
    private void maybeRefreshTheme() {
        mCaptureCount++;
        if (mCaptureCount % 20 != 1) {
            return;
        }
        boolean detected = isSystemNight(getContext());
        if (mCaptureCount == 1) {
            HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                    "theme probe first sample: dark=" + detected
                            + " current=" + mDarkMode);
        }
        if (detected != mDarkMode) {
            mDarkMode = detected;
            if (mTuner != null) {
                mTuner.onTheme(mDarkMode);
            }
            setupPaints();
            invalidate();
            HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                    "theme switched: dark=" + mDarkMode);
        }
    }

    private void applySaturationBoost(Bitmap bmp) {
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(SATURATION_BOOST);
        Paint p = new Paint();
        p.setColorFilter(new ColorMatrixColorFilter(cm));
        new Canvas(bmp).drawBitmap(bmp, 0f, 0f, p);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mTuner != null && !mForceLegacy) {
            // Vendored renderer draws as child view index 0 beneath us.
            return;
        }
        if (getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        drawLegacyFrost(canvas);
    }

    /** The frost pill hugs the tab content like the liquid glass bar does:
     *  full-height minus the bottom inset padding, so it never paints over
     *  the offset/gesture area below the bar. */
    private int frostHeight() {
        return Math.max(0, getHeight() - getPaddingBottom());
    }

    private int legacyBlurRadius() {
        int pct = Math.max(0, Math.min(GlassConfig.glassBlurPct, 400));
        return Math.max(1, Math.round(BLUR_RADIUS_LEGACY * pct / 100f
                / SAMPLE_SCALE_LEGACY));
    }

    private void drawLegacyFrost(Canvas canvas) {
        int w = getWidth();
        int h = frostHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        RectF bounds = new RectF(0f, 0f, w, h);
        float r = Math.min(h * 0.5f, 999f * mDensity);

        if (mRegionBuf != null && !mRegionBuf.isRecycled()
                && mRegionBuf.getHeight() == Math.max(
                Math.round(h * sampleScale()), 1)) {
            BitmapShader shader = new BitmapShader(
                    mRegionBuf, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(
                    w / (float) mRegionBuf.getWidth(),
                    h / (float) mRegionBuf.getHeight());
            shader.setLocalMatrix(m);
            mBackdropPaint.setShader(shader);
        } else {
            mBackdropPaint.setShader(null);
            mBackdropPaint.setColor(mDarkMode ? 0x50000000 : 0x8CFFFFFF);
        }
        canvas.drawRoundRect(bounds, r, r, mBackdropPaint);

        mTintPaint.setColor(mDarkMode
                ? GlassConfig.darkTint() : GlassConfig.lightTint());
        canvas.drawRoundRect(bounds, r, r, mTintPaint);

        float half = mBorderPaint.getStrokeWidth() * 0.5f;
        RectF border = new RectF(half, half, w - half, h - half);
        canvas.drawRoundRect(border, r - half, r - half, mBorderPaint);
    }

    /* ---------------- liquid motion ---------------- */

    private void playRevealAnimation() {
        try {
            setPivotX(getWidth() * 0.5f);
            setPivotY(getHeight());
            setScaleY(0.86f);
            setAlpha(0f);
            animate().alpha(1f).scaleY(1f)
                    .setDuration(380L)
                    .setInterpolator(new OvershootInterpolator(1.1f))
                    .start();
        } catch (Throwable ignored) {
        }
    }

    void popChild(View child) {
        if (child == null || !isAttachedToWindow()) {
            return;
        }
        try {
            child.setPivotX(child.getWidth() * 0.5f);
            child.setPivotY(child.getHeight() * 0.62f);
            AnimatorSet set = new AnimatorSet();
            ObjectAnimator up = ObjectAnimator.ofFloat(
                    child, View.SCALE_X, 1f, 1.16f);
            up.setDuration(90L);
            up.setInterpolator(new OvershootInterpolator(0.6f));
            ObjectAnimator downX = ObjectAnimator.ofFloat(
                    child, View.SCALE_X, 1.16f, 1f);
            ObjectAnimator downY = ObjectAnimator.ofFloat(
                    child, View.SCALE_Y, 1.16f, 1f);
            downX.setDuration(240L);
            downY.setDuration(240L);
            OvershootInterpolator back = new OvershootInterpolator(2.2f);
            downX.setInterpolator(back);
            downY.setInterpolator(back);
            AnimatorSet downSet = new AnimatorSet();
            downSet.playTogether(downX, downY);
            set.playSequentially(up, downSet);
            set.start();
        } catch (Throwable ignored) {
        }
    }

    static void cancelAnimators(View v) {
        v.animate().cancel();
    }
}
