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
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.util.TypedValue;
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

    /** Bottom scrim: a page coloured mask above the pill (the reference app
     *  uses this rather than a blurred copy of the content). Both its height
     *  and its strength come from the settings; the fade defaults to half the
     *  pill height above the bar top. */
    private static final float BAND_FADE_RATIO = 0.5f;
    /** fallback fade height until the pill has been measured */
    private static final float BAND_FADE_DP = 24f;

    /** Self drawn bar halo: total spread and the downward nudge. The host's top
     *  padding has to cover this as well as the fade, or the halo gets cut. */
    private static final float SHADOW_SPREAD_DP = 9f;
    private static final float SHADOW_DY_DP = 1f;

    /** Alpha ramp across the fade: smoothstep, so both ends taper to zero and
     *  the transition has no visible edge. */
    private static final float[] BAND_RAMP_POS = {
            0f, 1f / 7f, 2f / 7f, 3f / 7f, 4f / 7f, 5f / 7f, 6f / 7f, 1f};
    private static final int[] BAND_RAMP_ALPHA = {
            0, 14, 51, 100, 155, 204, 241, 255};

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
    private final Paint mShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mShadowPath = new Path();
    private final RectF mShadowIn = new RectF();
    private final RectF mShadowOut = new RectF();

    private Bitmap mRegionBuf;
    private boolean mCapturing;

    private final Paint mScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean mScrimReady;
    private int mScrimTop;
    private int mScrimBottom;
    private int mScrimAlpha;
    private int mScrimRgb;
    private int mScrimBase;
    private boolean mScrimBaseReady;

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
        setPadding(getPaddingLeft(), hostTopPadPx(), getPaddingRight(),
                getPaddingBottom());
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
        mShadowPaint.setStyle(Paint.Style.FILL);
        mShadowPaint.setColor(0xFF000000);
        mShadowPath.setFillType(Path.FillType.EVEN_ODD);
        mScrimBaseReady = false;
        mScrimReady = false;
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
            syncTopPadding();
            if (mTuner != null && !mForceLegacy) {
                // External GPU renderer records content itself; no bitmaps needed.
                return;
            }
            int w = frostWidth();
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
            float dx = selfLoc[0] - rootLoc[0] + getPaddingLeft();
            float dy = selfLoc[1] - rootLoc[1] + getPaddingTop();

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

    private int bandFadePx() {
        int dp = GlassConfig.scrimHeightDp;
        if (dp >= 0) {
            return Math.round(dp * mDensity);
        }
        int bar = barHeightPx();
        if (bar > 0) {
            return Math.round(bar * BAND_FADE_RATIO);
        }
        return Math.round(BAND_FADE_DP * mDensity);
    }

    private int bandPeakAlpha() {
        int pct = Math.max(0, Math.min(GlassConfig.scrimOpacityPct, 100));
        return Math.round(255f * pct / 100f);
    }

    private int barHeightPx() {
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c instanceof com.example.liquidglass.LiquidGlassTabBar
                    && c.getVisibility() == View.VISIBLE) {
                return c.getHeight();
            }
        }
        return 0;
    }

    /** Keeps the host's top padding in step with the fade, which now depends on
     *  the pill height: padding has to cover the fade and the shadow halo. */
    private void syncTopPadding() {
        int pad = hostTopPadPx();
        if (getPaddingTop() != pad) {
            setPadding(getPaddingLeft(), pad, getPaddingRight(),
                    getPaddingBottom());
        }
    }

    /** The host reaches above the pill far enough for whichever needs more
     *  room: the fade, or the halo the shadow paints above the pill. */
    private int hostTopPadPx() {
        return Math.max(bandFadePx(), Math.round(
                (SHADOW_SPREAD_DP - SHADOW_DY_DP) * mDensity));
    }

    /** Band top in host coordinates: the fade starts above the pill, which is
     *  padding top minus the fade whenever the halo reserves extra room. */
    private int bandTopPx() {
        return Math.max(0, getPaddingTop() - bandFadePx());
    }

    /** Flat colour gradient mask over the bottom of the page. A blurred copy of
     *  the content was tried first: it reads as a smudge because the copy is
     *  only a few pixels of radius, whereas a page coloured scrim dissolves the
     *  content cleanly into the background (what the reference app actually
     *  does). The ramp runs the whole way down: transparent at the fade start
     *  above the bar, full strength at the bottom edge of the host. Nothing
     *  needs to be sampled, so the band is one drawRect with a cached shader. */
    private void drawProgressiveBand(Canvas canvas) {
        try {
            if (!GlassConfig.progressiveBlur) {
                return;
            }
            int top = bandTopPx();
            int w = getWidth();
            int bottom = getHeight();
            int alpha = bandPeakAlpha();
            if (w <= 0 || bottom <= top || alpha <= 0) {
                return;
            }
            int rgb = scrimColor() & 0x00FFFFFF;
            if (!mScrimReady || mScrimTop != top || mScrimBottom != bottom
                    || mScrimRgb != rgb || mScrimAlpha != alpha) {
                buildScrim(top, bottom, rgb, alpha);
            }
            canvas.drawRect(0f, top, w, bottom, mScrimPaint);
        } catch (Throwable ignored) {
        }
    }

    private void buildScrim(int top, int bottom, int rgb, int alpha) {
        int n = BAND_RAMP_POS.length;
        int[] colors = new int[n];
        for (int i = 0; i < n; i++) {
            int a = Math.round(BAND_RAMP_ALPHA[i] * alpha / 255f);
            colors[i] = (a << 24) | rgb;
        }
        mScrimPaint.setShader(new LinearGradient(0f, top, 0f, bottom,
                colors, BAND_RAMP_POS, Shader.TileMode.CLAMP));
        mScrimTop = top;
        mScrimBottom = bottom;
        mScrimRgb = rgb;
        mScrimAlpha = alpha;
        mScrimReady = true;
    }

    /** Colour the content dissolves into: the page background, so the mask is
     *  invisible over an empty area and only eats scrolled content. */
    private int scrimColor() {
        if (mScrimBaseReady) {
            return mScrimBase;
        }
        int color = 0;
        try {
            android.graphics.drawable.Drawable bg = mSampleRoot.getBackground();
            if (bg instanceof android.graphics.drawable.ColorDrawable) {
                int c = ((android.graphics.drawable.ColorDrawable) bg)
                        .getColor();
                if (Color.alpha(c) == 255) {
                    color = c;
                }
            }
            if (color == 0) {
                TypedValue tv = new TypedValue();
                if (getContext().getTheme().resolveAttribute(
                        android.R.attr.colorBackground, tv, true)
                        && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                        && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                    color = tv.data | 0xFF000000;
                }
            }
        } catch (Throwable ignored) {
        }
        if (color == 0) {
            color = mDarkMode ? 0xFF000000 : 0xFFFFFFFF;
        }
        mScrimBase = color;
        mScrimBaseReady = true;
        return color;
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
    protected void dispatchDraw(Canvas canvas) {
        drawBarShadow(canvas);
        super.dispatchDraw(canvas);
    }

    /** Soft halo behind the glass bar. On a white page the bar is white too and
     *  the library's rim light is white as well, so a shadow outside the outline
     *  is what keeps the boundary readable. Painted as nested capsule rings
     *  whose cumulative alpha follows (1 - d/spread)^2, so the falloff has no
     *  visible edge; strength comes from GlassConfig.barShadowPct. An elevation
     *  shadow was tried first and is simply not drawn for this glass view. */
    private void drawBarShadow(Canvas canvas) {
        try {
            int pct = Math.max(0, Math.min(GlassConfig.barShadowPct, 100));
            if (pct <= 0) {
                return;
            }
            View bar = null;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c instanceof com.example.liquidglass.LiquidGlassTabBar
                        && c.getVisibility() == View.VISIBLE) {
                    bar = c;
                    break;
                }
            }
            if (bar == null) {
                return;
            }
            int l = bar.getLeft();
            int t = bar.getTop();
            int r = bar.getRight();
            int b = bar.getBottom();
            if (r - l <= 0 || b - t <= 0) {
                return;
            }
            float radius = (b - t) / 2f;
            float spread = SHADOW_SPREAD_DP * mDensity;
            float dy = SHADOW_DY_DP * mDensity;
            int layers = 24;
            float peak = 255f * (0.16f * pct / 100f);
            mShadowIn.set(l, t + dy, r, b + dy);
            for (int i = 1; i <= layers; i++) {
                float grow = spread * i / layers;
                float f1 = 1f - (float) i / layers;
                float f2 = i >= layers ? 0f : 1f - (float) (i + 1) / layers;
                int alpha = Math.round(peak * f1 * f1)
                        - Math.round(peak * f2 * f2);
                if (alpha <= 0) {
                    continue;
                }
                mShadowOut.set(l - grow, t - grow + dy,
                        r + grow, b + grow + dy);
                mShadowPath.reset();
                mShadowPath.setFillType(Path.FillType.EVEN_ODD);
                mShadowPath.addRoundRect(mShadowIn, radius, radius,
                        Path.Direction.CW);
                mShadowPath.addRoundRect(mShadowOut, radius + grow,
                        radius + grow, Path.Direction.CW);
                mShadowPaint.setAlpha(Math.min(alpha, 255));
                canvas.drawPath(mShadowPath, mShadowPaint);
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        drawProgressiveBand(canvas);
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
        return Math.max(0,
                getHeight() - getPaddingBottom() - getPaddingTop());
    }

    private int frostWidth() {
        return Math.max(0, getWidth() - getPaddingLeft() - getPaddingRight());
    }

    private int legacyBlurRadius() {
        int pct = Math.max(0, Math.min(GlassConfig.glassBlurPct, 400));
        return Math.max(1, Math.round(BLUR_RADIUS_LEGACY * pct / 100f
                / SAMPLE_SCALE_LEGACY));
    }

    private void drawLegacyFrost(Canvas canvas) {
        int l = getPaddingLeft();
        int t = getPaddingTop();
        int w = frostWidth();
        int h = frostHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        RectF bounds = new RectF(l, t, l + w, t + h);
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
            m.postTranslate(l, t);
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
        RectF border = new RectF(l + half, t + half,
                l + w - half, t + h - half);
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
