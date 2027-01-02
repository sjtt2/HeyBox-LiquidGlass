package com.hbmod.liquidglass;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

final class LiquidGlassInstaller {

    private static final String TAG = "HeyBoxLiquidGlass";

    private static final String ID_ROOT = "vg_main_root";
    private static final String ID_BAR = "rg_main";
    private static final String ID_TIPS = "vg_tips";
    private static final String ID_MID_TAB = "vg_mid_tab";
    private static final String ID_CONTENT = "fl_container";
    private static final String ID_VIDEO_FULL = "vg_fullscreen_video_container";

    private LiquidGlassInstaller() {
    }

    static void scheduleInstall(Activity activity) {
        View decor = activity.getWindow().getDecorView();
        decor.post(() -> {
            try {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                ViewGroup root = findViewByName(activity, ID_ROOT);
                if (root == null) {
                    HeyBoxLiquidGlassModule.log(android.util.Log.WARN,
                            "root view " + ID_ROOT + " not found, retry in 200ms");
                    decor.postDelayed(() -> {
                        if (!activity.isFinishing() && !activity.isDestroyed()) {
                            ViewGroup r = findViewByName(activity, ID_ROOT);
                            if (r != null) {
                                install(activity, r);
                            }
                        }
                    }, 200L);
                    return;
                }
                install(activity, root);
            } catch (Throwable t) {
                HeyBoxLiquidGlassModule.logErr("scheduleInstall failed", t);
            }
        });
    }

    private static void install(Activity activity, ViewGroup root) {
        if (root.findViewWithTag(LiquidGlassHostLayout.GLASS_TAG) != null) {
            return;
        }
        ViewGroup bar = findViewByName(activity, ID_BAR);
        if (bar == null || bar.getParent() != root) {
            HeyBoxLiquidGlassModule.log(android.util.Log.WARN,
                    "nav bar " + ID_BAR + " not found (bar=" + (bar != null)
                            + ", parentMatch="
                            + (bar != null && bar.getParent() == root) + ")");
            return;
        }
        ViewGroup tips = findViewByName(activity, ID_TIPS);
        View midTab = findViewByName(activity, ID_MID_TAB);
        ViewGroup content = findViewByName(activity, ID_CONTENT);
        View videoFull = findViewByName(activity, ID_VIDEO_FULL);

        Context ctx = root.getContext();

        // The host spans the whole pane so the progressive blur band and the
        // droplet can bleed past the pill; the pill's own insets are host
        // padding (see applyBarSideMargins).
        RelativeLayout.LayoutParams hostLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT);
        hostLp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        int[] hostRules = hostLp.getRules();
        for (int i = 0; i < hostRules.length; i++) {
            if (i != RelativeLayout.ALIGN_PARENT_BOTTOM) {
                hostRules[i] = 0;
            }
        }

        hideLegacyShadow(root, bar.getId());

        int barHeightSpec = bar.getLayoutParams().height;
        int navPad = computeNavInsetPadding(activity, root, bar);
        int origBarPadBottom = bar.getPaddingBottom();

        LiquidGlassHostLayout host = new LiquidGlassHostLayout(ctx, root, bar);

        root.removeView(bar);
        if (tips != null && tips.getParent() == root) {
            root.removeView(tips);
        }
        if (midTab != null && midTab.getParent() == root) {
            root.removeView(midTab);
        }

        int insertAt = videoFull != null && videoFull.getParent() == root
                ? root.indexOfChild(videoFull)
                : root.getChildCount();
        root.addView(host, insertAt, hostLp);
        try {
            root.setClipChildren(false);
        } catch (Throwable ignored) {
        }
        sHostRef = host;
        applyBarSideMargins(host);

        FrameLayout.LayoutParams barFlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                barHeightSpec > 0 ? barHeightSpec : ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.TOP | android.view.Gravity.FILL_HORIZONTAL);
        bar.setBackground(null);
        bar.setPadding(
                bar.getPaddingLeft(), bar.getPaddingTop(),
                bar.getPaddingRight(), 0);
        host.addView(bar, 0, barFlp);

        if (tips != null) {
            FrameLayout.LayoutParams tipsFlp = new FrameLayout.LayoutParams(
                    tips.getLayoutParams().width,
                    tips.getLayoutParams().height,
                    android.view.Gravity.TOP | android.view.Gravity.FILL_HORIZONTAL);
            host.addView(tips, 1, tipsFlp);
        }
        if (midTab != null) {
            RelativeLayout.LayoutParams midLp =
                    (RelativeLayout.LayoutParams) midTab.getLayoutParams();
            FrameLayout.LayoutParams midFlp = new FrameLayout.LayoutParams(
                    midLp.width, midLp.height,
                    android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.BOTTOM);
            midFlp.leftMargin = midLp.leftMargin;
            midFlp.topMargin = midLp.topMargin;
            midFlp.rightMargin = midLp.rightMargin;
            midFlp.bottomMargin = midLp.bottomMargin;
            host.addView(midTab, host.getChildCount(), midFlp);
        }

        host.setPadding(host.getPaddingLeft(), host.getPaddingTop(),
                host.getPaddingRight(), origBarPadBottom + navPad);

        attachQmRenderer(activity, host, bar, tips, midTab, content, barHeightSpec, navPad);

        if (content != null && content.getParent() == root) {
            RelativeLayout.LayoutParams clp =
                    (RelativeLayout.LayoutParams) content.getLayoutParams();
            clp.getRules()[RelativeLayout.ABOVE] = 0;
            content.setLayoutParams(clp);
        }

        root.requestLayout();
        root.invalidate();

        root.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    private boolean attached;
                    @Override
                    public void onGlobalLayout() {
                        if (attached) {
                            return;
                        }
                        attached = true;
                        root.getViewTreeObserver()
                                .removeOnGlobalLayoutListener(this);
                        host.attach();
                        if (!sTabBarActive) {
                            setupTabPopAnimation(bar);
                        }
                        InWindowTipWatcher.start(activity);
                        HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                                "liquid glass installed: hostW=" + host.getWidth()
                                        + " hostH=" + host.getHeight()
                                        + " navPad=" + navPad
                                        + " barH=" + bar.getHeight()
                                        + " children=" + host.getChildCount());
                    }
                });
    }

    /** Active renderer switch. QmDeve track frozen per user decision. */
    private static final boolean USE_QWEA0_RENDERER = true;
    /** QWEA0 mode: replace the visible RadioGroup with LiquidGlassTabBar
     *  (built-in glass droplet selection animation). */
    private static final boolean USE_QWEA0_TABBAR = true;
    /** Weight of the empty center column reserved for the publish button,
     *  relative to a normal tab's weight of 1. */
    private static final float CENTER_GAP_WEIGHT = 0.8f;
    private static final float FIT_TAB_MAX_WIDTH_DP = 96f;
    private static final float SELECTED_TAB_WEIGHT = 1.4f;
    private static final float OTHER_TAB_WEIGHT = 0.9f;
    /** Width transitions borrow LiquidGlassTabBar's own droplet settle timing
     *  (380ms / OvershootInterpolator(1.1)) so labels and droplet travel as
     *  one system instead of two overlapping animations. */
    private static final long FIT_ANIM_MS = 380L;
    private static final float FIT_ANIM_TENSION = 1.1f;
    /** Set true to show the on-screen diagnosis HUD (test builds). */
    private static final boolean USE_DEBUG_HUD = false;
    private static volatile boolean sTabBarActive;

    /**
     * API 33+: mounts the vendored QmDeve AndroidLiquidGlassView renderer as
     * child index 0 of the host (beneath bar/tips/mid-tab), sampling fl_container.
     * Failure falls back to the internal legacy frost path.
     */
    private static void attachQmRenderer(Activity activity, ViewGroup host,
                                         ViewGroup bar, ViewGroup tips, View midTab,
                                         ViewGroup content, int barHeightSpec, int navPad) {
        if (Build.VERSION.SDK_INT < 33 || content == null
                || GlassConfig.forceFrost) {
            return;
        }
        if (USE_QWEA0_RENDERER) {
            if (USE_QWEA0_TABBAR && bar instanceof android.widget.RadioGroup) {
                attachQwea0TabBar(activity, host,
                        (android.widget.RadioGroup) bar, tips, midTab,
                        content, barHeightSpec, navPad);
            } else {
                attachQwea0Renderer(activity, host, content, barHeightSpec);
            }
            return;
        }
        try {
            float density = host.getResources().getDisplayMetrics().density;
            Boolean detected = com.hbmod.liquidglass.LiquidGlassHostLayout
                    .detectDarkFromText(bar);
            final boolean dark = detected != null ? detected : false;

            final com.qmdeve.liquidglass.Config qm = new com.qmdeve.liquidglass.Config();
            applyQmParams(qm, dark, density);

            final com.qmdeve.liquidglass.LiquidGlass glass =
                    new com.qmdeve.liquidglass.LiquidGlass(activity, qm);
            host.addView(glass, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            glass.init(content);

            ((LiquidGlassHostLayout) host).setGlassTuner(
                    new LiquidGlassHostLayout.GlassTuner() {
                        @Override
                        public void onSize(int w, int h, float cornerRadius) {
                            qm.WIDTH = w;
                            qm.HEIGHT = h;
                            qm.CORNER_RADIUS_PX = cornerRadius;
                            glass.updateParameters();
                        }

                        @Override
                        public void onTheme(boolean d) {
                            applyQmTint(qm, d);
                            glass.updateParameters();
                        }
                    });

            // Critical: sync initial size NOW. The host was laid out before the
            // renderer was attached, so onSizeChanged will NOT fire again.
            // Without this, WIDTH/HEIGHT stay 0 and the shader produces NaN -> black.
            int hw = host.getWidth(), hh = host.getHeight();
            if (hw > 0 && hh > 0) {
                qm.WIDTH = hw;
                qm.HEIGHT = hh;
                qm.CORNER_RADIUS_PX = Math.min(hh * 0.46f, 30f * density);
                glass.updateParameters();
            }

            HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                    "renderer=AndroidLiquidGlassView (vendored QmDeve, refraction+dispersion)");
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("vendored renderer unavailable, frost fallback", t);
        }
    }

    /**
     * QWEA0/Liquid-Glass-Android renderer: FrameLayout subclass, GPU lens
     * pipeline (SDF refraction + dispersion + sensor specular + adaptive tint).
     * Samples backdropSource directly via RenderNode recording 閳?no bitmaps.
     */
    static void injectSettingsRow(Activity activity) {
        try {
            GlassConfig.load(activity);
            SettingsInjector.inject(activity);
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("injectSettingsRow failed", t);
        }
    }

    /** Re-applies current config to the live glass views (settings dialog). */
    static void refreshGlass() {
        try {
            WindowImmersiveController.refresh();
            if (GlassConfig.forceFrost != sFrostActive) {
                applyFrostPreview();
            }
            if (!sFrostActive) {
                refreshGlassParams();
            }
            applyBarGeometry();
            ViewGroup host = sHostRef;
            if (host != null) {
                host.invalidate();
            }
            View bar = sTabBarRef.get();
            if (bar instanceof ViewGroup) {
                bar.invalidate();
                View droplet = findDroplet((ViewGroup) bar);
                if (droplet != null) {
                    droplet.invalidate();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** Pushes the user-tuned lens parameters onto a live glass view.
     *  baseRefractionDp/baseBevelDp are the per-shape defaults (bar 60/16,
     *  circle 28/10); percentages scale them. QWEA0 setters invalidate on
     *  change, so this is live-tunable without rebuilding views. */
    private static void applyGlassParams(View glass, float baseRefractionDp,
                                         float baseBevelDp) {
        if (!(glass instanceof com.example.liquidglass.LiquidGlassView)) {
            return;
        }
        com.example.liquidglass.LiquidGlassView v =
                (com.example.liquidglass.LiquidGlassView) glass;
        float den = sDensity > 0 ? sDensity
                : glass.getResources().getDisplayMetrics().density;
        float rf = baseRefractionDp * clampPct(GlassConfig.glassRefractionPct, 150) / 100f;
        float bv = baseBevelDp * clampPct(GlassConfig.glassBevelPct, 150) / 100f;
        float ds = 0.12f * clampPct(GlassConfig.glassDispersionPct, 200) / 100f;
        float bl = 0.0625f * clampPct(GlassConfig.glassBlurPct, 400) / 100f;
        v.setRefractionHeight(rf * den);
        v.setBevelWidth(bv * den);
        v.setDispersionStrength(ds);
        v.setBlurAmount(bl);
        v.setRefractionFalloff(
                clampPct(GlassConfig.glassFalloffTenths, 40) / 10f);
        v.setRefractionNoFold(GlassConfig.glassNoFold);
        v.setRefractionOutward(GlassConfig.glassOutward);
        v.setAdaptiveLensScale(GlassConfig.glassAdaptiveLens);
        v.setPressScale(Math.max(50, Math.min(GlassConfig.glassPressScalePct, 150)) / 100f);
        v.setEnableSensorHighlight(GlassConfig.glassSensorHighlight);
        v.setMaterial(GlassConfig.glassMaterial == 1
                ? com.example.liquidglass.GlassMaterial.CLEAR
                : com.example.liquidglass.GlassMaterial.REGULAR);
    }

    private static int clampPct(int pct, int max) {
        return Math.max(0, Math.min(pct, max));
    }

    /** Re-pushes lens parameters onto every live glass view (bar + circle). */
    private static void refreshGlassParams() {
        try {
            View bar = sTabBarRef.get();
            if (bar != null) {
                applyGlassParams(bar, 60f, 16f);
                if (bar instanceof ViewGroup) {
                    applyDropletLook((ViewGroup) bar);
                }
                bar.invalidate();
            }
            View circle = sGlassCircleRef == null ? null : sGlassCircleRef.get();
            if (circle != null && circle.getParent() != null) {
                applyGlassParams(circle, 28f, 10f);
                circle.invalidate();
            }
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("refresh glass params failed", t);
        }
    }

    /** Live switch between the liquid glass bar and the legacy frost look
     *  (the API 26-32 fallback). The hidden RadioGroup stands back in for the
     *  tab bar so the app's own chrome renders exactly like pre-13 devices. */
    private static void applyFrostPreview() {
        try {
            ViewGroup host = sHostRef;
            View barV = sTabBarRef.get();
            android.widget.RadioGroup radio = sRadioBarRef.get();
            View center = sCenterRefStatic;
            if (host == null || barV == null) {
                // bar not installed (or already torn down): keep the flag so
                // the next install picks the right mode, touch no live views
                sFrostActive = GlassConfig.forceFrost;
                return;
            }
            sFrostActive = GlassConfig.forceFrost;
            if (sFrostActive) {
                if (barV != null) {
                    barV.setVisibility(View.GONE);
                }
                if (center != null) {
                    center.setVisibility(View.GONE);
                }
                if (radio != null) {
                    radio.setVisibility(View.VISIBLE);
                }
                if (host instanceof LiquidGlassHostLayout) {
                    ((LiquidGlassHostLayout) host).setLegacyFrost(true);
                }
                HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                        "frost preview ON (legacy look)");
            } else {
                if (radio != null) {
                    radio.setVisibility(View.INVISIBLE);
                }
                if (host instanceof LiquidGlassHostLayout) {
                    ((LiquidGlassHostLayout) host).setLegacyFrost(false);
                }
                if (barV != null) {
                    barV.setVisibility(View.VISIBLE);
                }
                if (radio != null && barV instanceof com.example.liquidglass.LiquidGlassTabBar) {
                    applyBarMode(radio,
                            (com.example.liquidglass.LiquidGlassTabBar) barV);
                }
                HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                        "frost preview OFF (liquid glass restored)");
            }
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("frost preview switch failed", t);
        }
    }

    private static View findDroplet(ViewGroup tabBar) {
        for (int i = 0; i < tabBar.getChildCount(); i++) {
            View c = tabBar.getChildAt(i);
            if (c instanceof com.example.liquidglass.LiquidGlassView
                    && !(c instanceof com.example.liquidglass.LiquidGlassTabBar)) {
                return c;
            }
        }
        return null;
    }

    private static void attachQwea0Renderer(Activity activity, ViewGroup host,
                                            ViewGroup content, int barHeightSpec) {
        try {
            float density = host.getResources().getDisplayMetrics().density;
            com.example.liquidglass.LiquidGlassView glass =
                    new com.example.liquidglass.LiquidGlassView(activity, null, 0);
            glass.setCornerRadius(999f);
            glass.setEnableDynamicBackground(true);
            glass.setBackdropSource(content);
            glass.setMaterial(com.example.liquidglass.GlassMaterial.REGULAR);
            glass.setRefractionHeight(60f * density);
            glass.setBevelWidth(16f * density);
            glass.setDispersionStrength(0.12f);
            glass.setEnableSensorHighlight(true);
            glass.setEnableAdaptiveTint(true);

            host.addView(glass, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    barHeightSpec > 0 ? barHeightSpec : ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.TOP | android.view.Gravity.FILL_HORIZONTAL));

            HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                    "renderer=QWEA0 LiquidGlassView (lens+dispersion+sensor specular)");
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("qwea0 renderer unavailable, frost fallback", t);
        }
    }

    /**
     * QWEA0 LiquidGlassTabBar: replaces the visible RadioGroup entirely.
     * The tab bar IS a LiquidGlassView (own refraction/dispersion/specular),
     * and its selection indicator is a glass droplet that slides/stretches
     * with liquid animation. The original RadioGroup stays in the tree but
     * invisible, so the app's own tab-switching logic keeps working:
     *   tabBar tap  -> rb.performClick() -> app switches fragment
     *   app check   -> our RadioGroup listener wrapper -> tabBar.setSelectedIndex
     */
    private static void attachQwea0TabBar(Activity activity, ViewGroup host,
                                          android.widget.RadioGroup bar,
                                          ViewGroup tips, View midTab,
                                          ViewGroup content, int barHeightSpec,
                                          int navPad) {
        try {
            GlassConfig.load(activity);
            sHostRef = host;
            sDensity = host.getResources().getDisplayMetrics().density;
            sRadioBarRef = new java.lang.ref.WeakReference<>(bar);
            sContentViewRef = new java.lang.ref.WeakReference<>(content);
            installTitleBarEntry(activity);
            // tab-bar mode: offset 0 must be FLUSH to the physical screen
            // bottom, so strip the navigation-inset padding that the generic
            // path added (slider adds on top of this zero baseline)
            int flushPad = Math.max(host.getPaddingBottom() - navPad, 0);
            host.setPadding(host.getPaddingLeft(), host.getPaddingTop(),
                    host.getPaddingRight(), flushPad);
            sBasePadBottom = flushPad;
            sCenterRefStatic = null;
            final com.example.liquidglass.LiquidGlassTabBar tabBar =
                    new com.example.liquidglass.LiquidGlassTabBar(activity, null, 0);
            // The library asks for a hardware layer, whose offscreen buffer is
            // sized to the view: that clips the droplet when its press/drag
            // scale grows past the pill. No offscreen layer, no clip.
            tabBar.setLayerType(View.LAYER_TYPE_NONE, null);
            replaceDroplet(activity, tabBar);
            sTabBarRef = new java.lang.ref.WeakReference<>(tabBar);
            resetWidthAnimState();

            java.util.List<com.example.liquidglass.LiquidGlassTabBar.TabItem> items =
                    new java.util.ArrayList<>();
            final java.util.List<android.widget.RadioButton> visibleButtons =
                    new java.util.ArrayList<>();
            for (int i = 0; i < bar.getChildCount(); i++) {
                View child = bar.getChildAt(i);
                if (child instanceof android.widget.RadioButton
                        && child.getVisibility() == View.VISIBLE) {
                    android.widget.RadioButton rb = (android.widget.RadioButton) child;
                    CharSequence title = rb.getText();
                    Drawable icon = rb.getCompoundDrawables()[1];
                    if (icon != null) {
                        icon.mutate();
                    }
                    items.add(new com.example.liquidglass.LiquidGlassTabBar.TabItem(
                            title, icon));
                    visibleButtons.add(rb);
                }
            }
            if (items.isEmpty()) {
                HeyBoxLiquidGlassModule.log(android.util.Log.WARN,
                        "tabbar: no radio buttons found");
                return;
            }
            tabBar.setTabs(items);
            tuneTabBarMetrics(tabBar);
            insertCenterGap(activity, tabBar);
            tabBar.setCornerRadius(999f);
            tabBar.setClipChildren(false);
            tabBar.setClipToPadding(false);
            host.setClipChildren(false);
            host.setClipToPadding(false);
            // Theme following is driven by us (app skin probe), not by the
            // library's built-in luminance meter which is unreliable here.
            tabBar.setEnableAdaptiveTint(false);
            tabBar.setEnableDynamicBackground(true);
            tabBar.setBackdropSource(content);
            applyGlassParams(tabBar, 60f, 16f);
            applyDropletLook(tabBar);
            // Per-pixel adaptive tint OFF: it counter-tints the glass body
            // (dark on bright backdrops) and bypasses our hook. The body is
            // themed via the currentTintColor override instead; label colors
            // are driven by OUR standalone BackdropLuminanceMeter below.
            tabBar.setEnableAdaptiveTint(false);
            installTintOverride();

            // bar -> app: forward taps to the hidden radio buttons
            tabBar.setOnTabSelected(new kotlin.jvm.functions.Function1<Integer, kotlin.Unit>() {
                @Override
                public kotlin.Unit invoke(Integer index) {
                    try {
                        if (index == null || index < 0 || index >= visibleButtons.size()) {
                            return kotlin.Unit.INSTANCE;
                        }
                        if (applyTabWidths(tabBar.getSelectedIndex())) {
                            reanimateDroplet(tabBar);
                        }
                        android.widget.RadioButton rb = visibleButtons.get(index);
                        if (rb != null && !rb.isChecked()) {
                            rb.performClick();
                        }
                    } catch (Throwable t) {
                        HeyBoxLiquidGlassModule.logErr("tabbar->app failed", t);
                    }
                    return kotlin.Unit.INSTANCE;
                }
            });
            installRepeatClickRefresh(tabBar, visibleButtons);

            // initial selection from current checked state
            int checked = bar.getCheckedRadioButtonId();
            int selected = 0;
            for (int i = 0; i < visibleButtons.size(); i++) {
                if (visibleButtons.get(i).getId() == checked) {
                    selected = i;
                    break;
                }
            }
            applyTabWidths(selected);
            tabBar.setSelectedIndex(selected);

            // initial theme: the app resolves day/night via standard
            // values-night qualifiers, so the activity uiMode IS the truth.
            // (text-color probing proved unreliable across skin updates)
            final boolean startDark = isSystemNight(activity);
            Boolean skinProbe = com.hbmod.liquidglass.LiquidGlassHostLayout
                    .detectDarkFromText(bar);
            applyTabBarOverLight(tabBar, startDark);
            HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                    "tabbar theme: dark=" + startDark
                            + " source=uiMode probe=" + skinProbe);

            // Height adapts to the tab content (icon+label stack); the pill hugs
            // its rows instead of forcing a taller fixed box.
            host.addView(tabBar, host.getChildCount(), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.TOP | android.view.Gravity.FILL_HORIZONTAL));

            // Publish (+) button: the middle radio slot is hidden in this app,
            // so reserve the center gap and host vg_mid_tab there 鈥?OUTSIDE the
            // tab bar, because LiquidGlassTabBar intercepts ALL touches and
            // would swallow the button's clicks.
            View centerHost = null;
            if (midTab != null && midTab.getParent() == host) {
                host.removeView(midTab);
                midTab.setVisibility(View.VISIBLE);

                final FrameLayout center =
                        new FrameLayout(activity);
                center.setClickable(true);
                // the CardView keeps its natural wrapped size & rounded
                // corners; the transparent center container covers the whole
                // gap so taps anywhere there reach the publish action
                center.addView(midTab, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        android.view.Gravity.CENTER));
                center.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        // same pop the selected tab's icon gets, so the
                        // plus reacts to its own tap instead of sitting still
                        if (host instanceof LiquidGlassHostLayout) {
                            ((LiquidGlassHostLayout) host).popChild(midTab);
                        }
                        midTab.performClick();
                    }
                });
                center.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        SettingsDialog.show(activity);
                        return true;
                    }
                });
                host.addView(center, host.getChildCount());
                centerHost = center;
            }
            final View centerRef = centerHost;
            sCenterRefStatic = centerHost;
            sMidTabRef = new java.lang.ref.WeakReference<>(
                    midTab != null ? midTab : centerHost);
            if (midTab != null) {
                midTab.getViewTreeObserver().addOnPreDrawListener(
                        new android.view.ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                try {
                                    if (sPlusHidden) {
                                        if (midTab.getVisibility()
                                                != View.GONE) {
                                            midTab.setVisibility(View.GONE);
                                        }
                                    } else {
                                        if (midTab.getVisibility()
                                                != View.VISIBLE) {
                                            midTab.setVisibility(View.VISIBLE);
                                        }
                                        restoreChildren(midTab);
                                    }
                                } catch (Throwable ignored) {
                                }
                                return true;
                            }
                        });
            }

            // keep red-dot tips above everything else
            if (tips != null && tips.getParent() == host) {
                host.removeView(tips);
                host.addView(tips, host.getChildCount());
            }

            // size & position the center button over the spacer column once
            // the tab bar has been laid out
            placeCenterNow(host, tabBar, centerRef, 0);
            // the retry chain above can run dry before the first layout pass,
            // which used to leave the plus on its default params until the
            // 1.5s visibility poll re-placed it; follow the bar's bounds
            // instead so it settles on the first frame it is measured
            tabBar.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b,
                                           int ol, int ot, int or, int ob) {
                    if (l == ol && t == ot && r == or && b == ob) {
                        return;
                    }
                    final ViewGroup h2 = host;
                    final View c2 = centerRef;
                    host.post(() -> placeCenterNow(h2, tabBar, c2, 0));
                }
            });
            applyBarGeometry();
            syncPlusButton(bar, tabBar);

            // Label colors follow the REAL backdrop via a standalone luminance
            // meter (library's own class, decoupled from its view pipeline).
            final java.util.concurrent.atomic.AtomicReference<
                    com.example.liquidglass.BackdropLuminanceMeter> meterHolder =
                    new java.util.concurrent.atomic.AtomicReference<>();
            com.example.liquidglass.BackdropLuminanceMeter meter =
                    new com.example.liquidglass.BackdropLuminanceMeter(tabBar,
                            new kotlin.jvm.functions.Function1<Float, kotlin.Unit>() {
                                @Override
                                public kotlin.Unit invoke(Float luma) {
                                    sDbgLastLuma = luma == null ? 0f : luma;
                                    try {
                                        if (!GlassConfig.adaptiveChrome) {
                                            // user disabled backdrop flipping:
                                            // pin labels to the app theme
                                            boolean uiDark = tabBar.getResources()
                                                    .getConfiguration().uiMode
                                                    % 2 == 1;
                                            if (sChromeLight != !uiDark
                                                    || sChromeForced) {
                                                sChromeForced = true;
                                                sChromeLight = !uiDark;
                                                final boolean d = uiDark;
                                                tabBar.post(() -> {
                                                    try {
                                                        applyTabBarOverLight(
                                                                tabBar, d);
                                                    } catch (Throwable ignored) {
                                                    }
                                                });
                                            }
                                            return kotlin.Unit.INSTANCE;
                                        }
                                        sChromeForced = false;
                                        com.example.liquidglass.BackdropLuminanceMeter
                                                m0 = meterHolder.get();
                                        boolean overLight =
                                                m0 != null && m0.isOverLight();
                                        if (overLight != sChromeLight) {
                                            sChromeLight = overLight;
                                            final boolean flip = overLight;
                                            tabBar.post(() -> {
                                                try {
                                                    applyTabBarOverLight(tabBar,
                                                            !flip);
                                                    HeyBoxLiquidGlassModule.log(
                                                            android.util.Log.INFO,
                                                            "backdrop flip: overLight="
                                                                    + flip);
                                                } catch (Throwable ignored) {
                                                }
                                            });
                                        }
                                    } catch (Throwable ignored) {
                                    }
                                    return kotlin.Unit.INSTANCE;
                                }
                            });
            meterHolder.set(meter);
            tabBar.addOnAttachStateChangeListener(
                    new View.OnAttachStateChangeListener() {
                        @Override
                        public void onViewAttachedToWindow(View v) {
                            try {
                                meter.start();
                            } catch (Throwable ignored) {
                            }
                        }

                        @Override
                        public void onViewDetachedFromWindow(View v) {
                            try {
                                meter.stop();
                            } catch (Throwable ignored) {
                            }
                        }
                    });
            // the bar may ALREADY be attached (host was laid out first),
            // so the listener above would never fire - start directly
            if (tabBar.isAttachedToWindow()) {
                try {
                    meter.start();
                    HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                            "backdrop meter started (already attached)");
                } catch (Throwable ignored) {
                }
            }

            // hide the original radio row visually (keeps state mechanics alive)
            // unless the frost preview is active: then it IS the visible bar
            bar.setVisibility(GlassConfig.forceFrost
                    ? View.VISIBLE : View.INVISIBLE);
            if (GlassConfig.forceFrost) {
                View tabView = sTabBarRef.get();
                if (tabView != null) {
                    tabView.setVisibility(View.GONE);
                }
                if (sCenterRefStatic != null) {
                    sCenterRefStatic.setVisibility(View.GONE);
                }
                sFrostActive = true;
                if (host instanceof LiquidGlassHostLayout) {
                    ((LiquidGlassHostLayout) host).setLegacyFrost(true);
                }
            }

            // app -> bar: extend the existing checked-listener wrapper
            setupTabSelectionSync(bar, tabBar, visibleButtons);
            startTabVisibilitySync(bar, tabBar, visibleButtons);

            // uiMode push seeds the initial state only; after the luminance
            // meter warms up it owns chrome colors (per-backdrop adaptation).
            final com.example.liquidglass.LiquidGlassTabBar tabBarRef = tabBar;
            ((LiquidGlassHostLayout) host).setGlassTuner(
                    new LiquidGlassHostLayout.GlassTuner() {
                        @Override
                        public void onSize(int w, int h, float cornerRadius) {
                        }

                        @Override
                        public void onTheme(boolean dark) {
                            HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                                    "app theme changed: dark=" + dark
                                            + " (backdrop meter now drives chrome)");
                        }
                    });

            HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                    "renderer=QWEA0 LiquidGlassTabBar (glass droplet selection)");
            sTabBarActive = true;
            if (USE_DEBUG_HUD
                    && tabBar instanceof com.example.liquidglass.LiquidGlassView) {
                DebugOverlay.install(activity, host,
                        (com.example.liquidglass.LiquidGlassView) tabBar);
            }
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("qwea0 tabbar unavailable", t);
        }
    }

    /**
     * Pushes theme into the QWEA0 tab bar FOREGROUND only: label/icon colors
     * flip between white (dark bar) and black (light bar). Glass body keeps
     * the constant white REGULAR tint in both themes.
     *
     * Primary path writes colors directly into the library's TabHolder views;
     * the private updateTabStyles() is also attempted as a bonus refresh.
     */
    private static void applyTabBarOverLight(
            com.example.liquidglass.LiquidGlassTabBar tabBar, boolean darkBar) {
        int selectedColor = darkBar ? 0xFFFFFFFF : 0xE6000000;
        int normalColor = darkBar ? 0xB8FFFFFF : 0x8C000000;
        int applied = 0;
        try {
            java.lang.reflect.Field tf = com.example.liquidglass.LiquidGlassTabBar.class
                    .getDeclaredField("tabs");
            tf.setAccessible(true);
            Object tabsObj = tf.get(tabBar);
            if (tabsObj instanceof java.util.List) {
                int selIdx = tabBar.getSelectedIndex();
                java.util.List<?> tabs = (java.util.List<?>) tabsObj;
                for (int i = 0; i < tabs.size(); i++) {
                    Object holder = tabs.get(i);
                    if (holder == null) {
                        continue;
                    }
                    int color = i == selIdx ? selectedColor : normalColor;
                    for (java.lang.reflect.Field hf : holder.getClass().getDeclaredFields()) {
                        hf.setAccessible(true);
                        Object val = hf.get(holder);
                        if (val instanceof android.widget.TextView) {
                            ((android.widget.TextView) val)
                                    .setTextColor(color);
                            applied++;
                        } else if (val instanceof android.widget.ImageView) {
                            ((android.widget.ImageView) val)
                                    .setImageTintList(
                                            android.content.res.ColorStateList
                                                    .valueOf(color));
                            applied++;
                        }
                    }
                }
            }
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("direct chrome recolor failed", t);
        }
        try {
            java.lang.reflect.Field af = com.example.liquidglass.LiquidGlassTabBar.class
                    .getDeclaredField("overLightAppearance");
            af.setAccessible(true);
            af.setBoolean(tabBar, !darkBar);

            java.lang.reflect.Method uts = com.example.liquidglass.LiquidGlassTabBar.class
                    .getDeclaredMethod("updateTabStyles");
            uts.setAccessible(true);
            uts.invoke(tabBar);
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.log(android.util.Log.WARN,
                    "updateTabStyles refresh failed: " + t);
        }
        tabBar.invalidate();
        HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                "chrome theme applied: dark=" + darkBar + " targets=" + applied);
    }

    private static boolean isSystemNight(Activity activity) {
        int mode = activity.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private static final float BAR_BASE_WIDTH_DP = 360f;
    private static final float BAR_SCALE_MIN = 0.85f;
    private static final float BAR_SCALE_MAX = 1.25f;

    /** Scale driven by how much room the bar has: a 360dp wide window is
     *  the 1:1 base (58dp tall, 24dp icons), a wider one grows, a narrower
     *  one shrinks, both clamped. The pill's own width comes from the hug
     *  switch and the left/right insets, neither of which may change the
     *  height, so the reference is the full-width window, not the pill. */
    private static float autoBarScale(View barV) {
        try {
            float den = sDensity > 0 ? sDensity
                    : barV.getResources().getDisplayMetrics().density;
            int width = 0;
            ViewGroup host = sHostRef;
            if (host != null) {
                if (host.getParent() instanceof View) {
                    width = ((View) host.getParent()).getWidth();
                }
                if (width <= 0) {
                    width = host.getWidth();
                }
            }
            if (width <= 0) {
                width = barV.getResources().getDisplayMetrics().widthPixels;
            }
            if (width <= 0) {
                return 1f;
            }
            float widthDp = width / Math.max(1f, den);
            return Math.max(BAR_SCALE_MIN,
                    Math.min(widthDp / BAR_BASE_WIDTH_DP, BAR_SCALE_MAX));
        } catch (Throwable ignored) {
            return 1f;
        }
    }

    private static int autoBarHeightPx(View barV, float den) {
        return Math.round(58f * autoBarScale(barV) * den);
    }

    private static void tuneTabBarMetrics(ViewGroup tabBar) {
        try {
            float den = sDensity > 0 ? sDensity
                    : tabBar.getResources().getDisplayMetrics().density;
            if (tabBar.getChildCount() == 0) {
                return;
            }
            View row = tabBar.getChildAt(0);
            if (!(row instanceof ViewGroup)) {
                return;
            }
            int mode = Math.max(0, Math.min(GlassConfig.tabIconMode, 2));
            float scale = autoBarScale(tabBar);
            int iconSizeDp = GlassConfig.tabIconSizeDp < 0
                    ? Math.max(20, Math.min(Math.round(24f * scale), 32))
                    : Math.max(16, Math.min(GlassConfig.tabIconSizeDp, 40));
            int iconSize = Math.round(iconSizeDp * den);
            float labelSp = Math.max(8f, Math.min(
                    16f, 11f * iconSizeDp / 28f));
            int labelGap = Math.round(1f * den);
            int minHeight = mode == 0 ? 0 : Math.round(44f * den);
            ViewGroup tabsRow = (ViewGroup) row;
            // The droplet is sized from the tab it sits on, so filling the
            // bar with the tabs is what makes the droplet follow the bar
            // height instead of the icon size. Falls back to wrapping when
            // the content would not fit in the chosen bar height.
            int barHeight = tabBar.getLayoutParams() != null
                    ? tabBar.getLayoutParams().height : 0;
            int innerHeight = barHeight > 0
                    ? barHeight - tabBar.getPaddingTop()
                            - tabBar.getPaddingBottom()
                    : 0;
            int tabPadV = Math.round(2f * den);
            int contentHeight = tabPadV * 2
                    + (mode == 2 ? 0 : iconSize)
                    + (mode == 1 ? 0
                            : Math.round(labelSp * den * 1.35f)
                            + (mode == 0 ? labelGap : 0));
            boolean fill = innerHeight > 0 && contentHeight <= innerHeight;
            if (innerHeight > 0) {
                ViewGroup.LayoutParams rlp = row.getLayoutParams();
                if (rlp != null && rlp.height != innerHeight) {
                    rlp.height = innerHeight;
                    row.setLayoutParams(rlp);
                }
                if (tabsRow instanceof android.widget.LinearLayout
                        && ((android.widget.LinearLayout) tabsRow).getGravity()
                        != android.view.Gravity.CENTER_VERTICAL) {
                    ((android.widget.LinearLayout) tabsRow).setGravity(
                            android.view.Gravity.CENTER_VERTICAL);
                }
            }
            for (int i = 0; i < tabsRow.getChildCount(); i++) {
                View child = tabsRow.getChildAt(i);
                if (!(child instanceof android.widget.LinearLayout)) {
                    continue;
                }
                android.widget.LinearLayout tab =
                        (android.widget.LinearLayout) child;
                tab.setPadding(tab.getPaddingLeft(),
                        tabPadV,
                        tab.getPaddingRight(),
                        tabPadV);
                tab.setMinimumHeight(minHeight);
                ViewGroup.LayoutParams tlp = tab.getLayoutParams();
                if (tlp instanceof android.widget.LinearLayout.LayoutParams) {
                    int want = fill ? ViewGroup.LayoutParams.MATCH_PARENT
                            : ViewGroup.LayoutParams.WRAP_CONTENT;
                    if (tlp.height != want) {
                        tlp.height = want;
                        tab.setLayoutParams(tlp);
                    }
                }
                for (int j = 0; j < tab.getChildCount(); j++) {
                    View c = tab.getChildAt(j);
                    if (c instanceof android.widget.ImageView) {
                        ViewGroup.LayoutParams lp = c.getLayoutParams();
                        lp.width = iconSize;
                        lp.height = iconSize;
                        c.setLayoutParams(lp);
                        c.setVisibility(mode == 2 ? View.GONE : View.VISIBLE);
                    } else if (c instanceof android.widget.TextView) {
                        android.widget.TextView label =
                                (android.widget.TextView) c;
                        label.setTextSize(mode == 2 ? 12f : labelSp);
                        label.setVisibility(mode == 1 ? View.GONE : View.VISIBLE);
                        ViewGroup.LayoutParams lp = label.getLayoutParams();
                        if (lp instanceof android.widget.LinearLayout.LayoutParams) {
                            ((android.widget.LinearLayout.LayoutParams) lp)
                                    .topMargin = mode == 0 ? labelGap : 0;
                            label.setLayoutParams(lp);
                        }
                    }
                }
            }
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("tune tab metrics failed", t);
        }
    }

    /**
     * Wraps the RadioGroup's existing OnCheckedChangeListener (via reflection)
     * so programmatic/checked changes also drive the glass droplet.
     */
    private static void insertCenterGap(Context context, ViewGroup tabBar) {
        try {
            if (tabBar.getChildCount() == 0) {
                return;
            }
            View row = tabBar.getChildAt(0);
            if (!(row instanceof android.widget.LinearLayout)) {
                return;
            }
            android.widget.LinearLayout ll = (android.widget.LinearLayout) row;
            int count = ll.getChildCount();
            if (count < 2) {
                return;
            }
            android.widget.Space spacer = new android.widget.Space(context);
            android.widget.LinearLayout.LayoutParams lp =
                    new android.widget.LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.MATCH_PARENT, CENTER_GAP_WEIGHT);
            ll.addView(spacer, count / 2, lp);
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("center gap failed", t);
        }
    }

    /** Places the center button host over the spacer column (retryable). */
    private static void placeCenterNow(ViewGroup host, ViewGroup tabBar,
                                       View center, int attempt) {
        if (center == null || sPlusHidden || sCircleMode || sFrostActive
                || attempt > 10) {
            return;
        }
        try {
            View row = tabBar.getChildAt(0);
            if (!(row instanceof android.widget.LinearLayout)) {
                return;
            }
            android.widget.LinearLayout ll = (android.widget.LinearLayout) row;
            int n = ll.getChildCount();
            if (n < 3) {
                return;
            }
            View spacer = ll.getChildAt(n / 2);
            if (spacer.getWidth() == 0 || tabBar.getHeight() <= 0) {
                final ViewGroup h2 = host, t2 = tabBar;
                final View c2 = center;
                final int a2 = attempt + 1;
                center.post(() -> placeCenterNow(h2, t2, c2, a2));
                return;
            }
            int left = tabBar.getLeft() + row.getLeft() + spacer.getLeft();
            if (sCenterAnimator != null && sCenterAnimator.isRunning()
                    && left == sCenterTargetLeft) {
                // already gliding to this exact spot; snapping here would
                // jump the plus ahead of the tabs mid-transition
                return;
            }
            if (center.getWidth() == spacer.getWidth()
                    && center.getHeight() == tabBar.getHeight()
                    && center.getLeft() == left
                    && center.getTop() == tabBar.getTop()
                    && center.getVisibility() == View.VISIBLE) {
                return;
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    spacer.getWidth(), tabBar.getHeight(),
                    android.view.Gravity.TOP | android.view.Gravity.START);
            // the host's horizontal padding is the pill inset and its top
            // padding the fade; margins are laid out inside that box. The plus
            // and the bar are TOP aligned siblings in it, so the vertical
            // margin is the bar's own top margin: deriving it from
            // tabBar.getTop() minus the padding instead went stale whenever the
            // host's fade padding changed after a layout pass, which left the
            // plus a fade too high on startup until the poll re-placed it
            FrameLayout.LayoutParams blp = tabBar.getLayoutParams()
                    instanceof FrameLayout.LayoutParams
                    ? (FrameLayout.LayoutParams) tabBar.getLayoutParams() : null;
            lp.leftMargin = left - host.getPaddingLeft();
            lp.topMargin = blp == null ? 0 : Math.max(0, blp.topMargin);
            center.setLayoutParams(lp);
        } catch (Throwable ignored) {
        }
    }

    /**
     * The library adds its tabsRow with a bare FrameLayout.LayoutParams
     * (MATCH_PARENT, WRAP_CONTENT), which lands at TOP|START. Once the bar
     * runs at a fixed height the row sticks to the top instead of sitting
     * next to the centered publish button, so pin it to CENTER_VERTICAL.
     */
    private static void centerTabsRow(ViewGroup tabBar) {
        try {
            if (tabBar.getChildCount() == 0) {
                return;
            }
            View row = tabBar.getChildAt(0);
            if (row == null || !(row.getLayoutParams()
                    instanceof FrameLayout.LayoutParams)) {
                return;
            }
            FrameLayout.LayoutParams rlp =
                    (FrameLayout.LayoutParams) row.getLayoutParams();
            int want = android.view.Gravity.CENTER_VERTICAL
                    | android.view.Gravity.FILL_HORIZONTAL;
            if (rlp.gravity == want) {
                return;
            }
            rlp.gravity = want;
            row.setLayoutParams(rlp);
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("center tabs row failed", t);
        }
    }

    /** Sets the pill width through symmetric side insets on its host:
     *  full mode goes edge to edge, custom mode takes a percent of the
     *  parent, auto mode sizes to the tab content so a wide screen gets a
     *  centred bar instead of one stretched across it. Tabs need no separate
     *  handling, they are weight-distributed across whatever width remains.
     *  The insets are the host's horizontal padding, not its layout margins:
     *  the host itself stays pane wide so the progressive blur band and the
     *  droplet can reach past the pill. */
    private static void applyBarSideMargins(ViewGroup host) {
        try {
            View parent = host.getParent() instanceof View
                    ? (View) host.getParent() : null;
            int parentWidth = parent != null ? parent.getWidth() : 0;
            if (parentWidth <= 0) {
                parentWidth = host.getResources()
                        .getDisplayMetrics().widthPixels;
            }
            if (parentWidth <= 0) {
                return;
            }
            int target = GlassConfig.barWidthMode == 0
                    ? adaptiveBarWidth(host, parentWidth)
                    : parentWidth;
            int margin = Math.max(0, (parentWidth - target) / 2);
            float den = sDensity > 0 ? sDensity
                    : host.getResources().getDisplayMetrics().density;
            int extraLeft = resolveBarMargin(GlassConfig.barMarginLeftDp,
                    parentWidth, den);
            int extraRight = resolveBarMargin(GlassConfig.barMarginRightDp,
                    parentWidth, den);
            int left = margin + extraLeft;
            int right = margin + extraRight;
            if (left + right > parentWidth - 1) {
                if (left >= parentWidth - 1) {
                    left = Math.max(0, parentWidth - 1);
                    right = 0;
                } else {
                    right = Math.max(0, parentWidth - 1 - left);
                }
            }
            if (host.getPaddingLeft() == left && host.getPaddingRight() == right) {
                return;
            }
            host.setPadding(left, host.getPaddingTop(), right,
                    host.getPaddingBottom());
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("apply bar side margins failed", t);
        }
    }

    private static final float AUTO_MARGIN_RATIO = 0.04f;

    private static int resolveBarMargin(int value, int parentWidth, float den) {
        int max = GlassConfig.BAR_MARGIN_MAX_DP;
        if (value < 0) {
            int auto = Math.round(parentWidth * AUTO_MARGIN_RATIO);
            return Math.min(auto, Math.round(max * den));
        }
        return Math.round(Math.max(0, Math.min(value, max)) * den);
    }

    /** Content width for auto mode: every tab up to the same 96dp ceiling the
     *  adaptive tab sizing uses, plus the centre gap when the plus button
     *  occupies one. Capped at the parent so a phone stays full width. */
    private static int adaptiveBarWidth(View host, int parentWidth) {
        float den = sDensity > 0 ? sDensity
                : host.getResources().getDisplayMetrics().density;
        float scale = Math.max(50, Math.min(GlassConfig.tabWidthPct, 150))
                / 100f;
        android.widget.RadioGroup radio = sRadioBarRef.get();
        int tabs = 0;
        if (radio != null) {
            for (int i = 0; i < radio.getChildCount(); i++) {
                View c = radio.getChildAt(i);
                if (c instanceof android.widget.RadioButton
                        && c.getVisibility() == View.VISIBLE) {
                    tabs++;
                }
            }
        }
        if (tabs == 0) {
            return parentWidth;
        }
        float perTab = FIT_TAB_MAX_WIDTH_DP * den * scale;
        float w = tabs * perTab + Math.round(8f * den);
        if (!sCircleMode && !sPlusHidden) {
            w += CENTER_GAP_WEIGHT * perTab;
        }
        return Math.min(parentWidth, Math.round(w));
    }

    /** Applies user height/offset config to the live bar (settings dialog). */
    static void applyBarGeometry() {
        sSnapWidthChanges = true;
        try {
            View barV = sTabBarRef.get();
            ViewGroup host = sHostRef;
            View center = sCenterRefStatic;
            if (!(barV instanceof ViewGroup) || host == null
                    || !(barV.getLayoutParams()
                            instanceof FrameLayout.LayoutParams)) {
                return;
            }
            float den = sDensity > 0 ? sDensity : 3f;
            int hDp = GlassConfig.barHeightDp;

            int off = Math.max(0, GlassConfig.barOffsetDp);
            host.setPadding(host.getPaddingLeft(), host.getPaddingTop(),
                    host.getPaddingRight(), sBasePadBottom
                            + Math.round(off * den));

            applyBarSideMargins(host);

            FrameLayout.LayoutParams blp =
                    (FrameLayout.LayoutParams) barV.getLayoutParams();
            blp.height = hDp <= 0
                    ? autoBarHeightPx(barV, den)
                    : Math.round(hDp * den);
            barV.setLayoutParams(blp);

            centerTabsRow((ViewGroup) barV);
            tuneTabBarMetrics((ViewGroup) barV);

            boolean tabLayoutChanged = applyTabWidths();

            host.requestLayout();
            if (tabLayoutChanged
                    && barV instanceof com.example.liquidglass.LiquidGlassTabBar) {
                reanimateDroplet(
                        (com.example.liquidglass.LiquidGlassTabBar) barV);
            }
            final ViewGroup h2 = host;
            final ViewGroup b2 = (ViewGroup) barV;
            host.post(() -> {
                // the host width only reflects the new margins after layout,
                // and the fit-mode bar width is derived from it. This runs
                // after the finally below, so it has to re-assert the snap.
                sSnapWidthChanges = true;
                try {
                    applyTabWidths();
                } finally {
                    sSnapWidthChanges = false;
                }
                placeCenterNow(h2, b2, center, 0);
            });
            android.widget.RadioGroup radio = sRadioBarRef.get();
            if (radio != null
                    && barV instanceof com.example.liquidglass.LiquidGlassTabBar) {
                applyBarMode(radio,
                        (com.example.liquidglass.LiquidGlassTabBar) barV);
            }
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("applyBarGeometry failed", t);
        } finally {
            sSnapWidthChanges = false;
        }
    }

    private static boolean applyTabWidths() {
        View barV = sTabBarRef.get();
        int selected = barV instanceof com.example.liquidglass.LiquidGlassTabBar
                ? ((com.example.liquidglass.LiquidGlassTabBar) barV).getSelectedIndex()
                : 0;
        return applyTabWidths(selected);
    }

    private static boolean applyTabWidths(int selectedIndex) {
        boolean changed = false;
        try {
            View barV = sTabBarRef.get();
            if (!(barV instanceof ViewGroup)
                    || ((ViewGroup) barV).getChildCount() == 0
                    || !(((ViewGroup) barV).getChildAt(0) instanceof ViewGroup)) {
                return false;
            }
            ViewGroup row = (ViewGroup) ((ViewGroup) barV).getChildAt(0);
            int tabs = 0;
            boolean hasGap = false;
            for (int i = 0; i < row.getChildCount(); i++) {
                if (row.getChildAt(i) instanceof android.widget.LinearLayout) {
                    tabs++;
                } else if (row.getChildAt(i) instanceof android.widget.Space) {
                    hasGap = true;
                }
            }
            if (tabs == 0) {
                return false;
            }
            float f = Math.max(50, Math.min(GlassConfig.tabWidthPct, 150)) / 100f;
            boolean fit = fitVisibleTabsEffective(tabs);
            // Only the adaptive mode animates; the tab-width slider must stay
            // instant or every drag tick would queue a 380ms wobble.
            boolean glide = fit || sFitActive;
            sFitActive = fit;
            float[] before = glide ? captureTabCenters(row) : null;
            int selected = Math.max(0, Math.min(selectedIndex, tabs - 1));
            float gap = fit ? CENTER_GAP_WEIGHT
                    : Math.max(0.3f, (tabs + CENTER_GAP_WEIGHT) / f - tabs);
            int tabIndex = 0;
            for (int i = 0; i < row.getChildCount(); i++) {
                View c = row.getChildAt(i);
                if (!(c.getLayoutParams()
                        instanceof android.widget.LinearLayout.LayoutParams)) {
                    continue;
                }
                android.widget.LinearLayout.LayoutParams lp =
                        (android.widget.LinearLayout.LayoutParams) c.getLayoutParams();
                float w;
                if (c instanceof android.widget.Space) {
                    w = gap;
                } else if (c instanceof android.widget.LinearLayout) {
                    w = fit
                            ? (tabIndex == selected
                            ? SELECTED_TAB_WEIGHT : OTHER_TAB_WEIGHT)
                            : f;
                    tabIndex++;
                } else {
                    continue;
                }
                if (Math.abs(lp.weight - w) > 0.001f) {
                    lp.weight = w;
                    c.setLayoutParams(lp);
                    changed = true;
                }
            }
            float totalWeight = fit
                    ? OTHER_TAB_WEIGHT * tabs
                    + (SELECTED_TAB_WEIGHT - OTHER_TAB_WEIGHT)
                    + (hasGap ? CENTER_GAP_WEIGHT : 0f)
                    : 0f;
            changed |= applyFitBarWidth(barV, totalWeight, fit, f);
            if (changed && before != null) {
                scheduleTabGlide(row, before);
            }
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("apply tab widths failed", t);
        }
        return changed;
    }

    /** A re-installed bar is a different view: drop any animation still
     *  running against the old one, so its pending target cannot suppress the
     *  first width applied to the new bar. */
    private static void resetWidthAnimState() {
        if (sTabShiftAnimator != null) {
            sTabShiftAnimator.cancel();
            sTabShiftAnimator = null;
        }
        if (sBarWidthAnimator != null) {
            sBarWidthAnimator.cancel();
            sBarWidthAnimator = null;
        }
        if (sDropletSizeAnimator != null) {
            sDropletSizeAnimator.cancel();
            sDropletSizeAnimator = null;
        }
        if (sDropletPressAnimator != null) {
            sDropletPressAnimator.cancel();
            sDropletPressAnimator = null;
        }
        if (sDropletSettleAnimator != null) {
            sDropletSettleAnimator.cancel();
            sDropletSettleAnimator = null;
        }
        sTabDragging = false;
        sBarTargetWidth = Integer.MIN_VALUE;
        sBarTargetLeft = Integer.MIN_VALUE;
        sBarTargetGravity = Integer.MIN_VALUE;
        sFitActive = false;
    }

    /** `animateDropletTo` sizes the droplet to the incoming tab in one step
     *  before it starts travelling, so the glass pops from the narrow width to
     *  the wide one — the single most visible part of the change. The bar
     *  leaves the size alone for the rest of the settle (`onLayout` only
     *  re-syncs when its own animator is idle), so we can widen it ourselves
     *  over the same beat. */
    private static void scheduleDropletGrow(
            final com.example.liquidglass.LiquidGlassTabBar tabBar,
            final int fromWidth) {
        try {
            if (fromWidth <= 0) {
                return;
            }
            final View droplet = findDroplet(tabBar);
            if (droplet == null) {
                return;
            }
            ViewTreeObserver vto = tabBar.getViewTreeObserver();
            if (vto == null || !vto.isAlive()) {
                return;
            }
            vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    ViewTreeObserver live = tabBar.getViewTreeObserver();
                    if (live != null && live.isAlive()) {
                        live.removeOnPreDrawListener(this);
                    }
                    // false: the start width is a layout property, so the
                    // frame has to be re-run rather than drawn at the end size
                    return !growDroplet(droplet, fromWidth);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static boolean growDroplet(View droplet, int fromWidth) {
        try {
            if (!(droplet.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
                return false;
            }
            final FrameLayout.LayoutParams lp =
                    (FrameLayout.LayoutParams) droplet.getLayoutParams();
            final int toWidth = lp.width;
            if (toWidth <= 0 || Math.abs(toWidth - fromWidth) < 2) {
                return false;
            }
            if (sDropletSizeAnimator != null) {
                sDropletSizeAnimator.cancel();
            }
            final int startWidth = fromWidth;
            lp.width = startWidth;
            droplet.setLayoutParams(lp);
            android.animation.ValueAnimator anim =
                    android.animation.ValueAnimator.ofFloat(0f, 1f);
            // lands just inside the bar's own 380ms settle, so the first
            // layout after the settle finds the final width already in place
            anim.setDuration(Math.max(0L, FIT_ANIM_MS - 40L));
            anim.setInterpolator(
                    new android.view.animation.DecelerateInterpolator(1.6f));
            anim.addUpdateListener(a -> {
                float t = (Float) a.getAnimatedValue();
                lp.width = Math.round(startWidth + (toWidth - startWidth) * t);
                droplet.setLayoutParams(lp);
            });
            final boolean[] cancelled = {false};
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationCancel(android.animation.Animator a) {
                    cancelled[0] = true;
                }

                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    if (cancelled[0]) {
                        return;
                    }
                    lp.width = toWidth;
                    droplet.setLayoutParams(lp);
                }
            });
            sDropletSizeAnimator = anim;
            anim.start();
            return true;
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("droplet grow failed", t);
            return false;
        }
    }

    /** Snapshot of where each tab currently *appears* (layout position plus
     *  any glide still in flight), so the layout change about to happen can be
     *  replayed as motion. Null until the row has been laid out. */
    private static float[] captureTabCenters(ViewGroup row) {
        if (row.getWidth() <= 0) {
            return null;
        }
        float[] centers = new float[row.getChildCount()];
        for (int i = 0; i < row.getChildCount(); i++) {
            View c = row.getChildAt(i);
            if (c.getWidth() <= 0) {
                return null;
            }
            centers[i] = c.getLeft() + c.getWidth() / 2f + c.getTranslationX();
        }
        return centers;
    }

    /** Defers the glide to the pre-draw pass: the new weights are already in
     *  place by then (the droplet needs the final layout to aim at), and
     *  offsetting before the frame is drawn means no flash of the end state. */
    private static void scheduleTabGlide(final ViewGroup row,
            final float[] before) {
        try {
            ViewTreeObserver vto = row.getViewTreeObserver();
            if (vto == null || !vto.isAlive()) {
                return;
            }
            vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    ViewTreeObserver live = row.getViewTreeObserver();
                    if (live != null && live.isAlive()) {
                        live.removeOnPreDrawListener(this);
                    }
                    glideTabsFrom(row, before);
                    return true;
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /** A tab slot is transparent — all the user sees is the centred icon+label
     *  stack. So the width change is animated by leaving the layout at its
     *  final state (which `syncDroplet`/`animateDropletTo` read) and sliding
     *  the content back to where it was, then home. */
    private static void glideTabsFrom(ViewGroup row, float[] before) {
        try {
            if (before == null || row.getChildCount() != before.length) {
                return;
            }
            if (sSnapWidthChanges) {
                return;
            }
            if (sBarWidthAnimator != null && sBarWidthAnimator.isRunning()) {
                // the pill is already animating its own real layout; the tabs
                // ride along with it and must not be offset on top of that
                return;
            }
            final View[] kids = new View[before.length];
            final float[] shift = new float[before.length];
            boolean any = false;
            for (int i = 0; i < before.length; i++) {
                View c = row.getChildAt(i);
                if (c.getWidth() <= 0) {
                    return;
                }
                kids[i] = c;
                shift[i] = before[i] - (c.getLeft() + c.getWidth() / 2f);
                any |= Math.abs(shift[i]) > 0.5f;
            }
            if (!any) {
                return;
            }
            if (sTabShiftAnimator != null) {
                sTabShiftAnimator.cancel();
            }
            for (int i = 0; i < kids.length; i++) {
                kids[i].setTranslationX(shift[i]);
            }
            android.animation.ValueAnimator anim =
                    android.animation.ValueAnimator.ofFloat(1f, 0f);
            anim.setDuration(FIT_ANIM_MS);
            anim.setInterpolator(
                    new android.view.animation.OvershootInterpolator(
                            FIT_ANIM_TENSION));
            anim.addUpdateListener(a -> {
                float t = (Float) a.getAnimatedValue();
                for (int i = 0; i < kids.length; i++) {
                    kids[i].setTranslationX(shift[i] * t);
                }
            });
            final boolean[] cancelled = {false};
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationCancel(android.animation.Animator a) {
                    cancelled[0] = true;
                }

                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    if (cancelled[0]) {
                        return;
                    }
                    for (View kid : kids) {
                        kid.setTranslationX(0f);
                    }
                }
            });
            sTabShiftAnimator = anim;
            anim.start();
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("tab glide failed", t);
        }
    }

    private static boolean applyFitBarWidth(View barV, float totalWeight,
            boolean fit, float widthScale) {
        if (!(barV.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
            return false;
        }
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) barV.getLayoutParams();
        ViewGroup host = sHostRef;
        float den = sDensity > 0 ? sDensity
                : barV.getResources().getDisplayMetrics().density;
        int hostWidth = host != null ? host.getWidth()
                - host.getPaddingLeft() - host.getPaddingRight() : 0;
        if (hostWidth <= 0) {
            hostWidth = barV.getResources().getDisplayMetrics().widthPixels
                    - Math.round(20f * den);
        }
        int available = Math.max(0, hostWidth - lp.rightMargin);
        if (!fit) {
            return setBarWidth(barV, lp, ViewGroup.LayoutParams.MATCH_PARENT, 0,
                    android.view.Gravity.TOP
                            | android.view.Gravity.FILL_HORIZONTAL, available);
        }
        if (available <= 0 || totalWeight <= 0f) {
            return false;
        }
        int innerAvailable = Math.max(1, available - Math.round(8f * den));
        int perWeight = Math.min(
                Math.round(FIT_TAB_MAX_WIDTH_DP * widthScale * den),
                Math.round(innerAvailable / totalWeight));
        int width = Math.min(available,
                Math.round(totalWeight * perWeight) + Math.round(8f * den));
        int left = Math.max(0, (available - width) / 2);
        return setBarWidth(barV, lp, width, left,
                android.view.Gravity.TOP | android.view.Gravity.START,
                available);
    }

    /** The pill's own width is a visible edge, so unlike the tab slots it has
     *  to be animated through real layout. Callers compare against the pending
     *  target rather than the live params, so the 500ms visibility poll cannot
     *  fight an animation that is already heading to the same place. */
    private static boolean setBarWidth(View barV, FrameLayout.LayoutParams lp,
            int width, int left, int gravity, int available) {
        boolean animating = sBarWidthAnimator != null
                && sBarWidthAnimator.isRunning();
        if (animating && width == sBarTargetWidth && left == sBarTargetLeft
                && gravity == sBarTargetGravity) {
            return false;
        }
        if (!animating && lp.width == width && lp.gravity == gravity
                && lp.leftMargin == left) {
            sBarTargetWidth = width;
            sBarTargetLeft = left;
            sBarTargetGravity = gravity;
            return false;
        }
        sBarTargetWidth = width;
        sBarTargetLeft = left;
        sBarTargetGravity = gravity;
        final int startWidth = barV.getWidth();
        final int startLeft = lp.leftMargin;
        int endPx = width == ViewGroup.LayoutParams.MATCH_PARENT
                ? available : width;
        if (animating) {
            sBarWidthAnimator.cancel();
        }
        if (sSnapWidthChanges || startWidth <= 0 || endPx <= 0
                || startWidth == endPx) {
            lp.width = width;
            lp.leftMargin = left;
            lp.gravity = gravity;
            barV.setLayoutParams(lp);
            return true;
        }
        final FrameLayout.LayoutParams flp = lp;
        final View target = barV;
        final int endWidth = endPx;
        final int endLeft = left;
        final int endGravity = gravity;
        final int finalWidth = width;
        // fixed width + FILL_HORIZONTAL would stretch back to full, so the
        // pill is pinned to START for the duration and restored on end
        flp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        android.animation.ValueAnimator anim =
                android.animation.ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(FIT_ANIM_MS);
        anim.setInterpolator(
                new android.view.animation.DecelerateInterpolator(1.6f));
        anim.addUpdateListener(a -> {
            float t = (Float) a.getAnimatedValue();
            flp.width = Math.round(startWidth + (endWidth - startWidth) * t);
            flp.leftMargin = Math.round(startLeft + (endLeft - startLeft) * t);
            target.setLayoutParams(flp);
        });
        final boolean[] cancelled = {false};
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(android.animation.Animator a) {
                cancelled[0] = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                if (cancelled[0]) {
                    return;
                }
                flp.width = finalWidth;
                flp.leftMargin = endLeft;
                flp.gravity = endGravity;
                target.setLayoutParams(flp);
            }
        });
        sBarWidthAnimator = anim;
        anim.start();
        return true;
    }


    private static void startTabVisibilitySync(
            final android.widget.RadioGroup bar,
            final com.example.liquidglass.LiquidGlassTabBar tabBar,
            final java.util.List<android.widget.RadioButton> buttons) {
        bar.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    boolean changed = bar.isAttachedToWindow()
                            && syncTabSet(bar, tabBar, buttons);
                    if (bar.isAttachedToWindow()
                            && syncPlusButton(bar, tabBar) && !changed) {
                        HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                                "center gap toggled by plus visibility");
                    }
                } catch (Throwable t) {
                    HeyBoxLiquidGlassModule.logErr("tab visibility sync failed", t);
                }
                bar.postDelayed(this, 500L);
            }
        }, 1500L);
    }

    private static boolean syncPlusButton(android.widget.RadioGroup bar,
            com.example.liquidglass.LiquidGlassTabBar tabBar) {
        return applyBarMode(bar, tabBar);
    }

    private static boolean applyBarMode(android.widget.RadioGroup bar,
            com.example.liquidglass.LiquidGlassTabBar tabBar) {
        if (sFrostActive) {
            return false;
        }
        View barV = sTabBarRef.get();
        ViewGroup host = sHostRef;
        View center = sCenterRefStatic;
        View mid = sMidTabRef == null ? null : sMidTabRef.get();
        if (barV == null || host == null || center == null) {
            return false;
        }
        int visibleTabs = 0;
        for (int i = 0; i < bar.getChildCount(); i++) {
            View c = bar.getChildAt(i);
            if (c instanceof android.widget.RadioButton
                    && c.getVisibility() == View.VISIBLE) {
                visibleTabs++;
            }
        }
        if (visibleTabs == sLastTabs) {
            sStableTabs = visibleTabs;
        }
        sLastTabs = visibleTabs;
        int stableTabs = sStableTabs >= 0 ? sStableTabs : visibleTabs;
        boolean bhHideAdd = betterHeyboxHideAdd(tabBar.getContext());
        boolean circle;
        boolean wantHidden;
        if (bhHideAdd) {
            circle = false;
            wantHidden = true;
        } else {
            int mode = GlassConfig.barLayoutMode;
            if (mode == 0) {
                mode = stableTabs % 2 == 1 ? 2 : 1;
            }
            circle = mode == 2;
            wantHidden = !circle && (stableTabs % 2 == 1 || stableTabs == 0);
        }
        sCircleMode = circle;
        boolean changed = false;
        if (mid != null) {
            boolean hiddenNow = mid.getVisibility() == View.GONE
                    || allChildrenGone(mid);
            if (circle || !wantHidden) {
                if (hiddenNow) {
                    mid.setVisibility(View.VISIBLE);
                    restoreChildren(mid);
                    changed = true;
                }
            } else if (!hiddenNow) {
                mid.setVisibility(View.GONE);
                changed = true;
            }
        }
        sPlusHidden = wantHidden;
        // auto width depends on the visible tab count and the plus-button
        // flags just computed, and this runs from the 500ms visibility poll
        // where nothing else would re-derive the margins. No-op (early
        // return) in the fixed modes unless the screen rotated.
        applyBarSideMargins(host);
        if (tabBar.getChildCount() == 0
                || !(tabBar.getChildAt(0) instanceof ViewGroup)) {
            return true;
        }
        ViewGroup row = (ViewGroup) tabBar.getChildAt(0);
        boolean hasGap = false;
        for (int i = 0; i < row.getChildCount(); i++) {
            if (row.getChildAt(i) instanceof android.widget.Space) {
                hasGap = true;
                break;
            }
        }
        boolean wantGap = !circle && !wantHidden;
        if (wantGap && !hasGap) {
            insertCenterGap(tabBar.getContext(), tabBar);
            changed = true;
        } else if (!wantGap && hasGap) {
            for (int i = row.getChildCount() - 1; i >= 0; i--) {
                if (row.getChildAt(i) instanceof android.widget.Space) {
                    row.removeViewAt(i);
                }
            }
            changed = true;
        }
        float den = sDensity > 0 ? sDensity : 3f;
        int barH = barV.getHeight();
        int circleSize = barH > 0 ? barH : Math.round(56 * den);
        int circleGap = Math.round(8 * den);
        if (barV.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams blp =
                    (FrameLayout.LayoutParams) barV.getLayoutParams();
            int wantMargin = circle ? circleSize + circleGap : 0;
            if (blp.rightMargin != wantMargin) {
                blp.rightMargin = wantMargin;
                barV.setLayoutParams(blp);
                changed = true;
            }
        }
        boolean tabLayoutChanged = applyTabWidths();
        changed |= tabLayoutChanged;
        if (tabLayoutChanged) {
            reanimateDroplet(tabBar);
        }
        if (circle) {
            View glass = sGlassCircleRef == null ? null : sGlassCircleRef.get();
            if (glass != null && glass.getParent() != center) {
                glass = null;
            }
            if (glass == null && center instanceof ViewGroup) {
                glass = buildGlassCircle(tabBar.getContext());
                if (glass != null) {
                    sGlassCircleRef = new java.lang.ref.WeakReference<>(glass);
                    ((ViewGroup) center).addView(glass, 0,
                            new FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT));
                    changed = true;
                }
            }
            if (glass != null && glass.getVisibility() != View.VISIBLE) {
                glass.setVisibility(View.VISIBLE);
                changed = true;
            }
            if (center.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams clp =
                        (FrameLayout.LayoutParams) center.getLayoutParams();
                int wantGravity = android.view.Gravity.END
                        | android.view.Gravity.CENTER_VERTICAL;
                if (clp.width != circleSize || clp.height != circleSize
                        || clp.gravity != wantGravity || clp.leftMargin != 0
                        || clp.topMargin != 0 || clp.rightMargin != 0
                        || clp.bottomMargin != 0) {
                    clp.width = circleSize;
                    clp.height = circleSize;
                    clp.gravity = wantGravity;
                    clp.leftMargin = 0;
                    clp.topMargin = 0;
                    clp.rightMargin = 0;
                    clp.bottomMargin = 0;
                    center.setLayoutParams(clp);
                    changed = true;
                }
            }
            if (center.getVisibility() != View.VISIBLE) {
                center.setVisibility(View.VISIBLE);
                changed = true;
            }
        } else {
            View glass = sGlassCircleRef == null ? null : sGlassCircleRef.get();
            if (glass != null && glass.getVisibility() != View.GONE) {
                glass.setVisibility(View.GONE);
                changed = true;
            }
            int wantVis = wantHidden ? View.GONE : View.VISIBLE;
            if (center.getVisibility() != wantVis) {
                center.setVisibility(wantVis);
                changed = true;
            }
        }
        if (changed) {
            row.requestLayout();
            host.requestLayout();
        }
        if (!circle) {
            final ViewGroup h2 = host;
            final View c2 = center;
            final com.example.liquidglass.LiquidGlassTabBar t2 = tabBar;
            host.post(() -> placeCenterNow(h2, t2, c2, 0));
        }
        return changed;
    }

    private static final String BH_PREFS = "betterheybox";
    private static final String BH_PENDING_PREFS = "betterheybox_pending";
    private static final String BH_KEY_HIDE_ADD = "hide_add";

    private static boolean fitVisibleTabsEffective(int visibleTabs) {
        if (!GlassConfig.fitVisibleTabs) {
            return false;
        }
        try {
            android.widget.RadioGroup bar = sRadioBarRef.get();
            int named = 0;
            if (bar != null) {
                for (int i = 0; i < bar.getChildCount(); i++) {
                    View child = bar.getChildAt(i);
                    if (!(child instanceof android.widget.RadioButton)) {
                        continue;
                    }
                    CharSequence title = ((android.widget.RadioButton) child).getText();
                    if (title == null || title.toString().trim().isEmpty()) {
                        continue;
                    }
                    named++;
                }
            }
            return visibleTabs > 0 && visibleTabs < named;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Mirrors BetterHeybox's own three-tier key resolution so the two
     *  modules agree on whether the plus button is explicitly hidden. */
    private static boolean betterHeyboxHideAdd(Context context) {
        return betterHeyboxBoolean(context, BH_KEY_HIDE_ADD);
    }

    private static boolean betterHeyboxBoolean(Context context, String key) {
        try {
            android.content.SharedPreferences pending = context
                    .getSharedPreferences(BH_PENDING_PREFS, 0);
            if (pending != null && pending.contains(key)) {
                return pending.getBoolean(key, false);
            }
            android.content.SharedPreferences local = context
                    .getSharedPreferences(BH_PREFS, 0);
            if (local != null && local.contains(key)) {
                return local.getBoolean(key, false);
            }
            android.content.SharedPreferences remote =
                    HeyBoxLiquidGlassModule.remotePrefs(BH_PREFS);
            if (remote != null) {
                return remote.getBoolean(key, false);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static View buildGlassCircle(Context context) {        try {
            View content = sContentViewRef == null ? null : sContentViewRef.get();
            com.example.liquidglass.LiquidGlassView glass =
                    new com.example.liquidglass.LiquidGlassView(context, null, 0);
            glass.setCornerRadius(999f);
            glass.setEnableDynamicBackground(true);
            if (content != null) {
                glass.setBackdropSource(content);
            }
            glass.setMaterial(com.example.liquidglass.GlassMaterial.REGULAR);
            applyGlassParams(glass, 28f, 10f);
            glass.setEnableAdaptiveTint(false);
            return glass;
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("glass circle build failed", t);
            return null;
        }
    }

    private static boolean allChildrenGone(View view) {
        if (!(view instanceof ViewGroup)) {
            return false;
        }
        ViewGroup group = (ViewGroup) view;
        if (group.getChildCount() == 0) {
            return false;
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i).getVisibility() != View.GONE) {
                return false;
            }
        }
        return true;
    }

    private static void restoreChildren(View view) {
        if (!(view instanceof ViewGroup)) {
            return;
        }
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View c = group.getChildAt(i);
            if (c.getVisibility() == View.GONE) {
                c.setVisibility(View.VISIBLE);
            }
        }
    }

    private static boolean syncTabSet(android.widget.RadioGroup bar,
            com.example.liquidglass.LiquidGlassTabBar tabBar,
            java.util.List<android.widget.RadioButton> buttons) {
        java.util.List<android.widget.RadioButton> now = new java.util.ArrayList<>();
        for (int i = 0; i < bar.getChildCount(); i++) {
            View c = bar.getChildAt(i);
            if (c instanceof android.widget.RadioButton
                    && c.getVisibility() == View.VISIBLE) {
                now.add((android.widget.RadioButton) c);
            }
        }
        StringBuilder sigBuilder = new StringBuilder();
        for (android.widget.RadioButton rb : now) {
            sigBuilder.append(rb.getId()).append(',');
        }
        String sig = sigBuilder.toString();
        if (!sig.equals(sLastRadioSig)) {
            sLastRadioSig = sig;
            return false;
        }
        boolean same = !now.isEmpty() && now.size() == buttons.size();
        if (same) {
            for (int i = 0; i < now.size(); i++) {
                if (now.get(i) != buttons.get(i)) {
                    same = false;
                    break;
                }
            }
        }
        if (same) {
            return false;
        }
        java.util.List<com.example.liquidglass.LiquidGlassTabBar.TabItem> items =
                new java.util.ArrayList<>();
        for (android.widget.RadioButton rb : now) {
            CharSequence title = rb.getText();
            Drawable icon = rb.getCompoundDrawables()[1];
            if (icon != null) {
                icon.mutate();
            }
            items.add(new com.example.liquidglass.LiquidGlassTabBar.TabItem(
                    title, icon));
        }
        buttons.clear();
        buttons.addAll(now);
        tabBar.setTabs(items);
        tuneTabBarMetrics(tabBar);
        if (!sPlusHidden) {
            insertCenterGap(tabBar.getContext(), tabBar);
        }
        int checked = bar.getCheckedRadioButtonId();
        int selected = 0;
        for (int i = 0; i < now.size(); i++) {
            if (now.get(i).getId() == checked) {
                selected = i;
                break;
            }
        }
        applyTabWidths(selected);
        tabBar.setSelectedIndex(selected);
        applyTabBarOverLight(tabBar, sChromeLight);
        tabBar.requestLayout();
        syncPlusButton(bar, tabBar);
        ViewGroup host = sHostRef;
        if (host != null) {
            final ViewGroup h2 = host;
            final com.example.liquidglass.LiquidGlassTabBar t2 = tabBar;
            host.post(() -> placeCenterNow(h2, t2, sCenterRefStatic, 0));
        }
        return true;
    }

    private static void installRepeatClickRefresh(
            final com.example.liquidglass.LiquidGlassTabBar tabBar,
            final java.util.List<android.widget.RadioButton> buttons) {
        if (tabBar == null || buttons == null) {
            return;
        }
        final float[] down = new float[2];
        final int[] selectedBefore = new int[1];
        final boolean[] moved = new boolean[1];
        tabBar.setOnTouchListener((view, event) -> {
            try {
                int action = event.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    down[0] = event.getX();
                    down[1] = event.getY();
                    selectedBefore[0] = tabBar.getSelectedIndex();
                    moved[0] = false;
                    sTabDragging = false;
                    View droplet = findDroplet(tabBar);
                    if (droplet != null) {
                        cancelTabDropletAnims(tabBar, droplet);
                        animateDropletPress(droplet, currentPressScale(), 150L);
                    }
                    return false;
                } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                    float slop = android.view.ViewConfiguration.get(view.getContext())
                            .getScaledTouchSlop();
                    float dx = event.getX() - down[0];
                    float dy = event.getY() - down[1];
                    boolean nowMoved = moved[0] || dx * dx + dy * dy > slop * slop;
                    if (!nowMoved) {
                        return false;
                    }
                    moved[0] = true;
                    sTabDragging = true;
                    setUpstreamDragging(tabBar, true);
                    dragDropletFollow(tabBar, event.getX());
                    return true;
                } else if (action == android.view.MotionEvent.ACTION_UP) {
                    View droplet = findDroplet(tabBar);
                    if (droplet == null) {
                        return true;
                    }
                    int before = selectedBefore[0];
                    float startX = droplet.getTranslationX();
                    float startY = droplet.getTranslationY();
                    float startSX = droplet.getScaleX();
                    float startSY = droplet.getScaleY();
                    if (sDropletPressAnimator != null) {
                        sDropletPressAnimator.cancel();
                        sDropletPressAnimator = null;
                    }
                    int curSel = tabBar.getSelectedIndex();
                    int strictTap = moved[0] ? -1 : findTabIndexAt(tabBar, event.getX());
                    int target;
                    if (moved[0]) {
                        target = nearestTabIndexOfDroplet(tabBar, droplet);
                    } else {
                        target = findTabIndexAtCompat(tabBar, event.getX());
                    }
                    if (target < 0) {
                        target = curSel;
                    }
                    boolean changed = target != curSel;
                    if (changed) {
                        prepareSelectionLayout(tabBar, target);
                        invokeTabSelect(tabBar, target, false);
                    }
                    sTabDragging = false;
                    setUpstreamDragging(tabBar, false);
                    startDropletSettle(tabBar, droplet, target, startX, startY,
                            startSX, startSY);
                    if (!moved[0] && strictTap >= 0 && target == before
                            && target == tabBar.getSelectedIndex()
                            && target < buttons.size()) {
                        final int tapTarget = target;
                        tabBar.post(() -> {
                            try {
                                if (tapTarget != tabBar.getSelectedIndex()) {
                                    return;
                                }
                                android.widget.RadioButton button =
                                        buttons.get(tapTarget);
                                if (button != null) {
                                    button.performClick();
                                }
                            } catch (Throwable t) {
                                HeyBoxLiquidGlassModule.logErr(
                                        "repeat tab refresh failed", t);
                            }
                        });
                    }
                    return true;
                } else if (action == android.view.MotionEvent.ACTION_CANCEL) {
                    moved[0] = false;
                    sTabDragging = false;
                    setUpstreamDragging(tabBar, false);
                    View droplet = findDroplet(tabBar);
                    if (droplet != null) {
                        float startX = droplet.getTranslationX();
                        float startY = droplet.getTranslationY();
                        float startSX = droplet.getScaleX();
                        float startSY = droplet.getScaleY();
                        if (sDropletPressAnimator != null) {
                            sDropletPressAnimator.cancel();
                            sDropletPressAnimator = null;
                        }
                        startDropletSettle(tabBar, droplet,
                                tabBar.getSelectedIndex(), startX, startY,
                                startSX, startSY);
                    }
                    return true;
                }
            } catch (Throwable t) {
                HeyBoxLiquidGlassModule.logErr("repeat tab touch failed", t);
            }
            return false;
        });
    }

    private static float currentPressScale() {
        int pct = Math.max(50, Math.min(GlassConfig.glassPressScalePct, 150));
        return pct / 100f;
    }

    private static void cancelTabDropletAnims(
            com.example.liquidglass.LiquidGlassTabBar tabBar, View droplet) {
        boolean snap = false;
        if (sDropletPressAnimator != null) {
            sDropletPressAnimator.cancel();
            sDropletPressAnimator = null;
        }
        if (sDropletSettleAnimator != null) {
            sDropletSettleAnimator.cancel();
            sDropletSettleAnimator = null;
            snap = true;
        }
        android.animation.ValueAnimator up = getUpstreamSettle(tabBar);
        if (up != null && up.isRunning()) {
            up.cancel();
            snap = true;
        }
        if (snap) {
            droplet.setScaleX(1f);
            droplet.setScaleY(1f);
            invokeSyncDroplet(tabBar);
        }
    }

    private static void animateDropletPress(final View droplet,
                                            float target, long duration) {
        if (sDropletPressAnimator != null) {
            sDropletPressAnimator.cancel();
            sDropletPressAnimator = null;
        }
        final float fromX = droplet.getScaleX();
        final float fromY = droplet.getScaleY();
        if (Math.abs(fromX - target) < 0.002f
                && Math.abs(fromY - target) < 0.002f) {
            droplet.setScaleX(target);
            droplet.setScaleY(target);
            return;
        }
        final android.animation.ValueAnimator anim =
                android.animation.ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(duration);
        anim.setInterpolator(
                new android.view.animation.DecelerateInterpolator(1.8f));
        anim.addUpdateListener(a -> {
            float t = (Float) a.getAnimatedValue();
            droplet.setScaleX(fromX + (target - fromX) * t);
            droplet.setScaleY(fromY + (target - fromY) * t);
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                if (sDropletPressAnimator == anim) {
                    sDropletPressAnimator = null;
                }
            }
        });
        sDropletPressAnimator = anim;
        anim.start();
    }

    private static void dragDropletFollow(
            com.example.liquidglass.LiquidGlassTabBar tabBar, float x) {
        try {
            View droplet = findDroplet(tabBar);
            if (droplet == null || droplet.getWidth() <= 0) {
                return;
            }
            float w = droplet.getWidth();
            float local = x - tabBar.getPaddingLeft() - w / 2f;
            float[] range = dropletSlideRange(tabBar);
            if (range != null) {
                local = Math.max(range[0], Math.min(local, range[1]));
            }
            droplet.setTranslationX(local);
            droplet.invalidate();
        } catch (Throwable ignored) {
        }
    }

    private static void startDropletSettle(
            final com.example.liquidglass.LiquidGlassTabBar tabBar,
            final View droplet, int targetIndex,
            float startX, float startY, float startSX, float startSY) {
        try {
            if (sDropletSettleAnimator != null) {
                sDropletSettleAnimator.cancel();
                sDropletSettleAnimator = null;
            }
            float[] tp = dropletRestPos(tabBar, targetIndex);
            if (tp == null) {
                droplet.setScaleX(1f);
                droplet.setScaleY(1f);
                invokeSyncDroplet(tabBar);
                return;
            }
            final float targetX = tp[0];
            final float targetY = tp[1];
            final float dist = targetX - startX;
            final float dy = targetY - startY;
            final boolean travel = Math.abs(dist) > 0.5f || Math.abs(dy) > 0.5f;
            float tabW = dropletTabWidth(tabBar, targetIndex);
            if (tabW <= 0f) {
                tabW = Math.max(1f, droplet.getWidth());
            }
            final float stretch = travel
                    ? 0.22f * Math.min(1f, Math.abs(dist) / (tabW * 3f)) : 0f;
            final long duration = travel ? FIT_ANIM_MS : 240L;
            droplet.setTranslationX(startX);
            droplet.setTranslationY(startY);
            droplet.setScaleX(startSX);
            droplet.setScaleY(startSY);
            final android.animation.ValueAnimator anim =
                    android.animation.ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(duration);
            final android.view.animation.OvershootInterpolator over =
                    new android.view.animation.OvershootInterpolator(
                            FIT_ANIM_TENSION);
            final android.view.animation.OvershootInterpolator relOver =
                    new android.view.animation.OvershootInterpolator(1.0f);
            final android.animation.ValueAnimator[] self =
                    new android.animation.ValueAnimator[1];
            anim.addUpdateListener(a -> {
                if (getUpstreamSettle(tabBar) != self[0]) {
                    anim.cancel();
                    return;
                }
                float t = (Float) a.getAnimatedValue();
                float e = relOver.getInterpolation(Math.min(1f, t * 1.6f));
                float baseX = 1f + (startSX - 1f) * (1f - e);
                float baseY = 1f + (startSY - 1f) * (1f - e);
                float s = travel
                        ? (float) Math.sin(Math.PI * Math.min(t * 1.15f, 1f))
                        : 0f;
                float sx = baseX * (1f + stretch * s);
                float sy = baseY * (1f - stretch * 0.55f * s);
                float eased = over.getInterpolation(t);
                float tx = startX + dist * eased;
                float ty = startY + dy * eased;
                droplet.setScaleX(sx);
                droplet.setScaleY(sy);
                droplet.setTranslationX(tx);
                droplet.setTranslationY(ty);
                droplet.invalidate();
            });
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                private boolean cancelled;

                @Override
                public void onAnimationCancel(android.animation.Animator a) {
                    cancelled = true;
                }

                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    if (sDropletSettleAnimator == anim) {
                        sDropletSettleAnimator = null;
                    }
                    if (getUpstreamSettle(tabBar) == anim) {
                        setUpstreamSettle(tabBar, null);
                    }
                    if (cancelled) {
                        return;
                    }
                    droplet.setScaleX(1f);
                    droplet.setScaleY(1f);
                    invokeSyncDroplet(tabBar);
                }
            });
            self[0] = anim;
            sDropletSettleAnimator = anim;
            setUpstreamSettle(tabBar, anim);
            anim.start();
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("droplet settle failed", t);
            try {
                droplet.setScaleX(1f);
                droplet.setScaleY(1f);
                invokeSyncDroplet(tabBar);
            } catch (Throwable ignored) {
            }
        }
    }

    private static int nearestTabIndexOfDroplet(
            com.example.liquidglass.LiquidGlassTabBar tabBar, View droplet) {
        try {
            if (tabBar.getChildCount() <= 0
                    || !(tabBar.getChildAt(0) instanceof ViewGroup)) {
                return tabBar.getSelectedIndex();
            }
            ViewGroup row = (ViewGroup) tabBar.getChildAt(0);
            float centerX = droplet.getTranslationX() + droplet.getWidth() / 2f;
            int best = tabBar.getSelectedIndex();
            float bestDist = Float.MAX_VALUE;
            int index = 0;
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (!(child instanceof android.widget.LinearLayout)) {
                    continue;
                }
                float tabCenter = child.getLeft() + child.getWidth() / 2f;
                float d = Math.abs(tabCenter - centerX);
                if (d < bestDist) {
                    bestDist = d;
                    best = index;
                }
                index++;
            }
            return best;
        } catch (Throwable ignored) {
            return tabBar.getSelectedIndex();
        }
    }

    private static int findTabIndexAtCompat(
            com.example.liquidglass.LiquidGlassTabBar tabBar, float x) {
        try {
            if (tabBar.getChildCount() <= 0
                    || !(tabBar.getChildAt(0) instanceof ViewGroup)) {
                return -1;
            }
            ViewGroup row = (ViewGroup) tabBar.getChildAt(0);
            float local = x - row.getLeft();
            int index = 0;
            int count = 0;
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (!(child instanceof android.widget.LinearLayout)) {
                    continue;
                }
                if (local < child.getRight()) {
                    return index;
                }
                index++;
                count++;
            }
            return count > 0 ? count - 1 : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static View tabViewAtIndex(
            com.example.liquidglass.LiquidGlassTabBar tabBar, int index) {
        try {
            if (tabBar.getChildCount() <= 0
                    || !(tabBar.getChildAt(0) instanceof ViewGroup)) {
                return null;
            }
            ViewGroup row = (ViewGroup) tabBar.getChildAt(0);
            int n = 0;
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (!(child instanceof android.widget.LinearLayout)) {
                    continue;
                }
                if (n == index) {
                    return child;
                }
                n++;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static float[] dropletRestPos(
            com.example.liquidglass.LiquidGlassTabBar tabBar, int index) {
        try {
            if (tabBar.getChildCount() <= 0) {
                return null;
            }
            View row = tabBar.getChildAt(0);
            View tab = tabViewAtIndex(tabBar, index);
            if (row == null || tab == null) {
                return null;
            }
            float x = row.getLeft() + tab.getLeft() - tabBar.getPaddingLeft();
            float y = row.getTop() + tab.getTop() - tabBar.getPaddingTop();
            return new float[]{x, y};
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static float dropletTabWidth(
            com.example.liquidglass.LiquidGlassTabBar tabBar, int index) {
        View tab = tabViewAtIndex(tabBar, index);
        return tab == null ? 0f : tab.getWidth();
    }

    private static int tabViewCount(
            com.example.liquidglass.LiquidGlassTabBar tabBar) {
        try {
            if (tabBar.getChildCount() <= 0
                    || !(tabBar.getChildAt(0) instanceof ViewGroup)) {
                return 0;
            }
            ViewGroup row = (ViewGroup) tabBar.getChildAt(0);
            int n = 0;
            for (int i = 0; i < row.getChildCount(); i++) {
                if (row.getChildAt(i) instanceof android.widget.LinearLayout) {
                    n++;
                }
            }
            return n;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** Droplet translation range: first tab slot to last tab slot. The pill is
     *  no longer pinned inside the row, so a pressed or dragged droplet keeps
     *  its centre on the tab centre and may hang past the glass bar edge
     *  instead of being squeezed back inwards. */
    private static float[] dropletSlideRange(
            com.example.liquidglass.LiquidGlassTabBar tabBar) {
        try {
            int n = tabViewCount(tabBar);
            if (n <= 0) {
                return null;
            }
            float[] first = dropletRestPos(tabBar, 0);
            float[] last = dropletRestPos(tabBar, n - 1);
            if (first == null || last == null) {
                return null;
            }
            return new float[]{
                    Math.min(first[0], last[0]), Math.max(first[0], last[0])};
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static volatile java.lang.reflect.Method sTabSelectMethod;
    private static volatile java.lang.reflect.Method sTabSyncMethod;
    private static volatile java.lang.reflect.Field sTabSettleField;
    private static volatile java.lang.reflect.Field sTabDraggingField;
    private static volatile java.lang.reflect.Field sTabDropletField;
    private static volatile boolean sTabReflectInit;

    private static void initTabBarReflection() {
        if (sTabReflectInit) {
            return;
        }
        sTabReflectInit = true;
        try {
            Class<com.example.liquidglass.LiquidGlassTabBar> c =
                    com.example.liquidglass.LiquidGlassTabBar.class;
            java.lang.reflect.Method m = c.getDeclaredMethod(
                    "selectTab", int.class, boolean.class);
            m.setAccessible(true);
            sTabSelectMethod = m;
            java.lang.reflect.Method s = c.getDeclaredMethod("syncDroplet");
            s.setAccessible(true);
            sTabSyncMethod = s;
            java.lang.reflect.Field f = c.getDeclaredField("settleAnimator");
            f.setAccessible(true);
            sTabSettleField = f;
            java.lang.reflect.Field d = c.getDeclaredField("dragging");
            d.setAccessible(true);
            sTabDraggingField = d;
            java.lang.reflect.Field dr = c.getDeclaredField("droplet");
            dr.setAccessible(true);
            sTabDropletField = dr;
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("tabbar reflection failed", t);
        }
    }

    /** Droplet glass: same backdrop as the bar, with its own blur amount so
     *  the selected tab can be dialled in separately from the bar. */
    private static void applyDropletLook(ViewGroup bar) {
        try {
            if (bar == null) {
                return;
            }
            View droplet = findDroplet(bar);
            if (!(droplet instanceof com.example.liquidglass.LiquidGlassView)) {
                return;
            }
            com.example.liquidglass.LiquidGlassView v =
                    (com.example.liquidglass.LiquidGlassView) droplet;
            if (bar instanceof com.example.liquidglass.LiquidGlassView) {
                View backdrop = ((com.example.liquidglass.LiquidGlassView) bar)
                        .getBackdropSource();
                if (backdrop != null && v.getBackdropSource() != backdrop) {
                    v.setBackdropSource(backdrop);
                }
            }
            // The upstream droplet is a later sibling of the tab row, so it is
            // painted over the icons. A blurred backdrop is opaque, that hides
            // the selected tab's icon. Negative Z puts the pill back behind the
            // tab row (child indices stay untouched).
            if (v.getTranslationZ() != -1f) {
                v.setTranslationZ(-1f);
            }
            v.setEnableBackdropBlur(true);
            v.setBlurAmount(
                    0.0625f * clampPct(GlassConfig.dropBlurPct, 400) / 100f);
            v.invalidate();
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("droplet look failed", t);
        }
    }

    private static void replaceDroplet(
            Activity activity,
            com.example.liquidglass.LiquidGlassTabBar tabBar) {
        try {
            initTabBarReflection();
            java.lang.reflect.Field f = sTabDropletField;
            if (f == null) {
                return;
            }
            Object cur = f.get(tabBar);
            if (!(cur instanceof View)) {
                return;
            }
            View old = (View) cur;
            if (old instanceof GlassDroplet) {
                return;
            }
            float den = activity.getResources().getDisplayMetrics().density;
            GlassDroplet neu = new GlassDroplet(activity);
            neu.setEnablePressEffect(false);
            neu.setEnableBackdropBlur(false);
            neu.setCornerRadius(999f);
            neu.setBevelWidth(8f * den);
            neu.setRefractionHeight(4f * den);
            neu.setDispersionStrength(0.04f);
            neu.setVisibility(old.getVisibility());
            f.set(tabBar, neu);
            if (old.getParent() instanceof ViewGroup) {
                ViewGroup parent = (ViewGroup) old.getParent();
                int idx = parent.indexOfChild(old);
                ViewGroup.LayoutParams lp = old.getLayoutParams();
                parent.removeView(old);
                if (idx < 0 || idx > parent.getChildCount()) {
                    idx = parent.getChildCount();
                }
                if (lp != null) {
                    parent.addView(neu, idx, lp);
                } else {
                    parent.addView(neu, idx);
                }
            }
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("droplet replace failed", t);
        }
    }

    private static void setUpstreamDragging(
            com.example.liquidglass.LiquidGlassTabBar bar, boolean dragging) {
        try {
            initTabBarReflection();
            java.lang.reflect.Field f = sTabDraggingField;
            if (f != null) {
                f.setBoolean(bar, dragging);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void invokeTabSelect(
            com.example.liquidglass.LiquidGlassTabBar bar,
            int index, boolean animate) {
        try {
            initTabBarReflection();
            java.lang.reflect.Method m = sTabSelectMethod;
            if (m != null) {
                m.invoke(bar, index, animate);
            } else {
                bar.setSelectedIndex(index);
            }
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("tab select failed", t);
        }
    }

    private static void invokeSyncDroplet(
            com.example.liquidglass.LiquidGlassTabBar bar) {
        try {
            initTabBarReflection();
            java.lang.reflect.Method m = sTabSyncMethod;
            if (m != null) {
                m.invoke(bar);
            }
        } catch (Throwable ignored) {
        }
    }

    private static android.animation.ValueAnimator getUpstreamSettle(
            com.example.liquidglass.LiquidGlassTabBar bar) {
        try {
            initTabBarReflection();
            java.lang.reflect.Field f = sTabSettleField;
            if (f != null) {
                Object v = f.get(bar);
                if (v instanceof android.animation.ValueAnimator) {
                    return (android.animation.ValueAnimator) v;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void setUpstreamSettle(
            com.example.liquidglass.LiquidGlassTabBar bar,
            android.animation.ValueAnimator anim) {
        try {
            initTabBarReflection();
            java.lang.reflect.Field f = sTabSettleField;
            if (f != null) {
                f.set(bar, anim);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void prepareSelectionLayout(
            com.example.liquidglass.LiquidGlassTabBar tabBar,
            int selectedIndex) {
        try {
            // Taken before the bar re-selects: the droplet still has the
            // outgoing tab's width, and animateDropletTo is about to snap it
            // to the incoming one.
            View droplet = findDroplet(tabBar);
            int dropletWidth = droplet == null ? 0 : droplet.getWidth();
            if (!applyTabWidths(selectedIndex)) {
                return;
            }
            scheduleDropletGrow(tabBar, dropletWidth);
            int width = tabBar.getMeasuredWidth();
            int height = tabBar.getMeasuredHeight();
            if (width <= 0 || height <= 0) {
                return;
            }
            int widthSpec = View.MeasureSpec.makeMeasureSpec(
                    width, View.MeasureSpec.EXACTLY);
            int heightSpec = View.MeasureSpec.makeMeasureSpec(
                    height, View.MeasureSpec.EXACTLY);
            tabBar.measure(widthSpec, heightSpec);
            tabBar.layout(tabBar.getLeft(), tabBar.getTop(),
                    tabBar.getRight(), tabBar.getBottom());
            glideCenterTo(tabBar);
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("tab selection layout failed", t);
        }
    }

    /** Selection changes re-distribute the tab weights immediately (the
     *  labels glide via translationX on top of that), which moves the centre
     *  gap. The plus used to wait for the 500ms visibility poll to
     *  placeCenterNow, reading as a stall followed by a snap. Glide it on the
     *  same 380ms beat as the labels instead. */
    private static void glideCenterTo(
            com.example.liquidglass.LiquidGlassTabBar tabBar) {
        try {
            View center = sCenterRefStatic;
            if (center == null
                    || !(center.getLayoutParams()
                            instanceof FrameLayout.LayoutParams)) {
                return;
            }
            if (sPlusHidden || sCircleMode
                    || center.getVisibility() != View.VISIBLE) {
                return;
            }
            View row = tabBar.getChildAt(0);
            if (!(row instanceof android.widget.LinearLayout)) {
                return;
            }
            android.widget.LinearLayout ll = (android.widget.LinearLayout) row;
            int n = ll.getChildCount();
            if (n < 3) {
                return;
            }
            View spacer = ll.getChildAt(n / 2);
            if (spacer.getWidth() <= 0) {
                return;
            }
            ViewGroup host = sHostRef;
            if (host == null) {
                return;
            }
            int left = tabBar.getLeft() + row.getLeft() + spacer.getLeft();
            final int leftMargin = left - host.getPaddingLeft();
            final FrameLayout.LayoutParams lp =
                    (FrameLayout.LayoutParams) center.getLayoutParams();
            if (leftMargin == lp.leftMargin) {
                return;
            }
            if (sCenterAnimator != null) {
                sCenterAnimator.cancel();
            }
            sCenterTargetLeft = left;
            final int from = lp.leftMargin;
            final int to = leftMargin;
            android.animation.ValueAnimator anim =
                    android.animation.ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(FIT_ANIM_MS);
            anim.setInterpolator(
                    new android.view.animation.OvershootInterpolator(
                            FIT_ANIM_TENSION));
            anim.addUpdateListener(a -> {
                float t = (Float) a.getAnimatedValue();
                lp.leftMargin = Math.round(from + (to - from) * t);
                center.setLayoutParams(lp);
            });
            final boolean[] cancelled = {false};
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationCancel(android.animation.Animator a) {
                    cancelled[0] = true;
                }

                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    if (cancelled[0]) {
                        return;
                    }
                    lp.leftMargin = to;
                    center.setLayoutParams(lp);
                }
            });
            sCenterAnimator = anim;
            anim.start();
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("center glide failed", t);
        }
    }

    private static int nearestTabIndex(
            com.example.liquidglass.LiquidGlassTabBar tabBar) {
        try {
            if (tabBar.getChildCount() <= 0
                    || !(tabBar.getChildAt(0) instanceof android.widget.LinearLayout)) {
                return -1;
            }
            View droplet = findDroplet(tabBar);
            if (droplet == null) {
                return -1;
            }
            float centerX = droplet.getX() + droplet.getWidth() / 2f;
            int best = tabBar.getSelectedIndex();
            float bestDistance = Float.MAX_VALUE;
            int index = 0;
            android.widget.LinearLayout row =
                    (android.widget.LinearLayout) tabBar.getChildAt(0);
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (!(child instanceof android.widget.LinearLayout)) {
                    continue;
                }
                float tabCenter = child.getLeft() + child.getWidth() / 2f;
                float distance = Math.abs(tabCenter - centerX);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = index;
                }
                index++;
            }
            return best;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static void reanimateDroplet(
            final com.example.liquidglass.LiquidGlassTabBar tabBar) {
        try {
            if (sBarWidthAnimator != null && sBarWidthAnimator.isRunning()) {
                // every frame of that animation is a layout pass, and the bar
                // re-syncs the droplet on layout whenever its own settle
                // animator is idle — re-arming one here would freeze the
                // droplet at a mid-animation target and snap at the end
                return;
            }
            tabBar.getViewTreeObserver().addOnGlobalLayoutListener(
                    new ViewTreeObserver.OnGlobalLayoutListener() {
                        @Override
                        public void onGlobalLayout() {
                            tabBar.getViewTreeObserver()
                                    .removeOnGlobalLayoutListener(this);
                            try {
                                tabBar.setSelectedIndex(tabBar.getSelectedIndex());
                            } catch (Throwable ignored) {
                            }
                        }
                    });
        } catch (Throwable ignored) {
        }
    }

    private static int findTabIndexAt(
            com.example.liquidglass.LiquidGlassTabBar tabBar, float x) {
        if (tabBar == null || tabBar.getChildCount() <= 0
                || !(tabBar.getChildAt(0) instanceof android.view.ViewGroup)) {
            return -1;
        }
        android.view.ViewGroup row = (android.view.ViewGroup) tabBar.getChildAt(0);
        float localX = x - row.getLeft();
        int index = 0;
        for (int childIndex = 0; childIndex < row.getChildCount(); childIndex++) {
            View child = row.getChildAt(childIndex);
            if (!(child instanceof android.widget.LinearLayout)) {
                continue;
            }
            if (localX >= child.getLeft() && localX <= child.getRight()) {
                return index;
            }
            index++;
        }
        return -1;
    }

    private static void setupTabSelectionSync(final android.widget.RadioGroup bar,
                                              final com.example.liquidglass.LiquidGlassTabBar tabBar,
                                              final java.util.List<android.widget.RadioButton> order) {
        try {
            java.lang.reflect.Field f = android.widget.RadioGroup.class
                    .getDeclaredField("mOnCheckedChangeListener");
            f.setAccessible(true);
            final Object original = f.get(bar);
            bar.setOnCheckedChangeListener(new android.widget.RadioGroup.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(android.widget.RadioGroup group, int checkedId) {
                    if (original instanceof android.widget.RadioGroup.OnCheckedChangeListener) {
                        ((android.widget.RadioGroup.OnCheckedChangeListener) original)
                                .onCheckedChanged(group, checkedId);
                    }
                    try {
                        for (int i = 0; i < order.size(); i++) {
                            if (order.get(i).getId() == checkedId
                                    && tabBar.getSelectedIndex() != i) {
                                prepareSelectionLayout(tabBar, i);
                                tabBar.setSelectedIndex(i);
                                break;
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.log(android.util.Log.WARN,
                    "tab selection sync unavailable: " + t);
        }
    }

    /** Installed once per process: theme-driven glass body tint. */
    private static volatile boolean sTintHookInstalled;
    private static volatile boolean sLastMaterialLight;
    private static volatile int sDbgTintCalls;
    private static volatile int sDbgLumWrites;
    private static volatile int sDbgLastTint;
    private static volatile float sDbgLastLuma;
    private static volatile boolean sChromeLight;
    private static volatile boolean sChromeForced;
    private static volatile boolean sFrostActive;
    private static volatile ViewGroup sHostRef;
    private static volatile View sCenterRefStatic;
    private static final java.lang.ref.WeakReference<View> EMPTY_MID_REF =
            new java.lang.ref.WeakReference<>(null);
    private static volatile java.lang.ref.WeakReference<View> sMidTabRef =
            EMPTY_MID_REF;
    private static volatile boolean sPlusHidden;
    private static final java.lang.ref.WeakReference<android.widget.RadioGroup>
            EMPTY_RADIO_REF = new java.lang.ref.WeakReference<>(null);
    private static volatile java.lang.ref.WeakReference<android.widget.RadioGroup>
            sRadioBarRef = EMPTY_RADIO_REF;
    private static volatile java.lang.ref.WeakReference<View> sGlassCircleRef;
    private static volatile java.lang.ref.WeakReference<View> sContentViewRef;
    private static volatile boolean sCircleMode;
    private static volatile int sLastTabs = -1;
    private static volatile int sStableTabs = -1;
    private static volatile String sLastRadioSig = "";
    private static volatile float sDensity;
    private static int sBasePadBottom;
    private static final java.lang.ref.WeakReference<View> EMPTY_BAR_REF =
            new java.lang.ref.WeakReference<>(null);
    private static volatile java.lang.ref.WeakReference<View> sTabBarRef = EMPTY_BAR_REF;
    // Width-transition state. UI thread only: every writer runs on a touch,
    // layout, settings or postDelayed callback.
    private static android.animation.ValueAnimator sTabShiftAnimator;
    private static android.animation.ValueAnimator sBarWidthAnimator;
    private static android.animation.ValueAnimator sDropletSizeAnimator;
    private static int sBarTargetWidth = Integer.MIN_VALUE;
    private static int sBarTargetLeft = Integer.MIN_VALUE;
    private static int sBarTargetGravity = Integer.MIN_VALUE;
    private static boolean sFitActive;
    /** Settings-driven geometry changes land instantly: a slider tick would
     *  otherwise queue a 380ms transition per drag step and lag the finger. */
    private static boolean sSnapWidthChanges;
    private static android.animation.ValueAnimator sCenterAnimator;
    private static int sCenterTargetLeft = Integer.MIN_VALUE;
    private static android.animation.ValueAnimator sDropletPressAnimator;
    private static android.animation.ValueAnimator sDropletSettleAnimator;
    private static boolean sTabDragging;

    static int dbgTintCalls() {
        return sDbgTintCalls;
    }

    static View activeGlassHost() {
        ViewGroup host = sHostRef;
        if (host == null || !host.isAttachedToWindow() || host.getHeight() <= 0) {
            return null;
        }
        return host;
    }

    /** Screen Y of the pill's top edge. The host reaches higher than the pill
     *  (its top padding is the progressive blur fade), so callers that lift
     *  notifications above the bar anchor here instead of at the host top. */
    static int activeGlassBarTop() {
        ViewGroup host = sHostRef;
        if (host == null || !host.isAttachedToWindow() || host.getHeight() <= 0) {
            return -1;
        }
        int[] loc = new int[2];
        host.getLocationOnScreen(loc);
        return loc[1] + host.getPaddingTop();
    }

    static int dbgLumWrites() {
        return sDbgLumWrites;
    }

    static int dbgLastTint() {
        return sDbgLastTint;
    }

    static boolean dbgMatLight() {
        return sLastMaterialLight;
    }

    static float dbgLastLuma() {
        return sDbgLastLuma;
    }

    /**
     * Overrides the renderer's currentTintColor() so the glass BODY follows the
     * app theme instead of counter-tinting against the backdrop:
     *   dark theme -> subtle white tint (original REGULAR look)
     *   light theme -> high-opacity white frosted tint
     * Chrome (icon/label) adaptation from the luminance meter is untouched.
     */
    private static void installTintOverride() {
        if (sTintHookInstalled) {
            return;
        }
        sTintHookInstalled = true;
        try {
            java.lang.reflect.Method m = com.example.liquidglass.LiquidGlassView.class
                    .getDeclaredMethod("currentTintColor");
            HeyBoxLiquidGlassModule.hookExecutable(m, chain -> {
                int tint = 0x30FFFFFF;
                try {
                    Object thiz = chain.getThisObject();
                    int mode = 0;
                    boolean isBarView = false;
                    if (thiz instanceof View) {
                        mode = ((View) thiz).getResources()
                                .getConfiguration().uiMode
                                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
                        // the droplet stacks ON TOP of the already-tinted bar,
                        // so it gets a lighter wash to avoid double-weighting
                        isBarView = thiz == sTabBarRef.get();
                    }
                    boolean light =
                            mode != android.content.res.Configuration.UI_MODE_NIGHT_YES;
                    if (thiz instanceof GlassDroplet) {
                        // the selected-tab droplet carries its own tint so the
                        // current tab can be told apart from the bar
                        tint = light ? GlassConfig.dropLightTint()
                                : GlassConfig.dropDarkTint();
                    } else {
                        if (light) {
                            tint = GlassConfig.lightTint();
                        } else {
                            tint = GlassConfig.darkTint();
                        }
                        if (!isBarView) {
                            // lighten stacked layers to ~60% of the bar's opacity
                            int a = tint >>> 24;
                            int na = Math.round(a * 0.6f);
                            tint = (na << 24) | (tint & 0x00FFFFFF);
                        }
                    }
                } catch (Throwable ignored) {
                }
                sDbgTintCalls++;
                sDbgLastTint = tint;
                return tint;
            });
            HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                    "currentTintColor override hooked (theme body)");
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("currentTintColor hook failed", t);
        }
    }

    /** 长按“我”页右上角齿轮图标打开液态玻璃设置（入口之一）。 */
    private static volatile boolean sTitleHookInstalled;
    private static final java.util.Map<View, Boolean> sGearPredraw =
            java.util.Collections.synchronizedMap(
                    new java.util.WeakHashMap<View, Boolean>());

    private static void installTitleBarEntry(Activity act) {
        if (sTitleHookInstalled) {
            return;
        }
        sTitleHookInstalled = true;
        try {
            Class<?> htb = Class.forName(
                    "com.max.hbcommon.component.HomeTitleBar", true,
                    act.getClassLoader());
            java.lang.reflect.Method g = null;
            for (java.lang.reflect.Method mm : htb.getDeclaredMethods()) {
                if (mm.getName().equals("getIv_home_search")
                        && mm.getParameterCount() == 0) {
                    g = mm;
                    break;
                }
            }
            if (g == null) {
                HeyBoxLiquidGlassModule.log(android.util.Log.WARN,
                        "getIv_home_search not found on HomeTitleBar");
                return;
            }
            HeyBoxLiquidGlassModule.hookExecutable(g, chain -> {
                Object r = chain.proceed();
                try {
                    if (r instanceof View) {
                        View icon = (View) r;
                        android.content.Context cx = icon.getContext();
                        if (cx instanceof Activity) {
                            final Activity a = (Activity) cx;
                            final View.OnLongClickListener ours = v -> {
                                SettingsDialog.show(a);
                                return true;
                            };
                            icon.setOnLongClickListener(ours);
                            if (!sGearPredraw.containsKey(icon)) {
                                sGearPredraw.put(icon, Boolean.TRUE);
                                icon.getViewTreeObserver()
                                        .addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                                            @Override
                                            public boolean onPreDraw() {
                                                try {
                                                    if (icon.getVisibility() == View.VISIBLE) {
                                                        icon.setOnLongClickListener(ours);
                                                    }
                                                } catch (Throwable ignored) {
                                                }
                                                return true;
                                            }
                                        });
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
                return r;
            });
            HeyBoxLiquidGlassModule.log(android.util.Log.INFO,
                    "title-bar glass entry hooked (long-press gear)");
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("title-bar entry hook failed", t);
        }
    }

    private static void applyQmParams(com.qmdeve.liquidglass.Config cfg,
                                      boolean dark, float density) {
        cfg.REFRACTION_HEIGHT = 20f * density;
        cfg.REFRACTION_OFFSET = -40f * density;
        cfg.DISPERSION = 0.35f;
        cfg.BLUR_RADIUS = 1.2f;
        cfg.DEPTH_EFFECT = 0.3f;
        cfg.CHROMA_MULTIPLIER = 1.0f;
        cfg.CONTRAST = 0f;
        cfg.WHITE_POINT = 0f;
        applyQmTint(cfg, dark);
    }

    private static void applyQmTint(com.qmdeve.liquidglass.Config cfg, boolean dark) {
        if (dark) {
            cfg.TINT_COLOR_RED = 0f;
            cfg.TINT_COLOR_GREEN = 0f;
            cfg.TINT_COLOR_BLUE = 0f;
            cfg.TINT_ALPHA = 0.12f;
        } else {
            cfg.TINT_COLOR_RED = 1f;
            cfg.TINT_COLOR_GREEN = 1f;
            cfg.TINT_COLOR_BLUE = 1f;
            cfg.TINT_ALPHA = 0.10f;
        }
    }

    private static void setupTabPopAnimation(ViewGroup bar) {
        if (!(bar instanceof android.widget.RadioGroup)) {
            return;
        }
        try {
            java.lang.reflect.Field f = android.widget.RadioGroup.class
                    .getDeclaredField("mOnCheckedChangeListener");
            f.setAccessible(true);
            final Object original = f.get(bar);
            android.widget.RadioGroup group = (android.widget.RadioGroup) bar;
            group.setOnCheckedChangeListener((rg, checkedId) -> {
                if (original instanceof android.widget.RadioGroup.OnCheckedChangeListener) {
                    ((android.widget.RadioGroup.OnCheckedChangeListener) original)
                            .onCheckedChanged(rg, checkedId);
                }
                if (rg.getParent() instanceof LiquidGlassHostLayout) {
                    ((LiquidGlassHostLayout) rg.getParent())
                            .popChild(rg.findViewById(checkedId));
                }
            });
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.log(android.util.Log.WARN,
                    "tab pop animation unavailable: " + t);
        }
    }

    private static void hideLegacyShadow(ViewGroup root, int barId) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child.getClass() == View.class && child.getBackground() != null) {
                ViewGroup.LayoutParams lp = child.getLayoutParams();
                if (lp instanceof RelativeLayout.LayoutParams) {
                    if (((RelativeLayout.LayoutParams) lp)
                            .getRules()[RelativeLayout.ABOVE] == barId) {
                        child.setVisibility(View.GONE);
                        return;
                    }
                }
            }
        }
    }

    private static int computeNavInsetPadding(Activity activity,
                                              ViewGroup root, ViewGroup bar) {
        try {
            WindowInsets wi = root.getRootWindowInsets();
            int nav = 0;
            if (wi == null) {
                return 0;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                nav = wi.getInsets(WindowInsets.Type.navigationBars()).bottom;
            } else {
                nav = wi.getSystemWindowInsetBottom();
            }
            if (nav <= 0) {
                return 0;
            }
            View decor = activity.getWindow().getDecorView();
            int[] loc = new int[2];
            decor.getLocationOnScreen(loc);
            int decorBottom = loc[1] + decor.getHeight();
            int realBottom = getRealDisplayBottom(activity);
            if (realBottom <= 0) {
                return 0;
            }
            int gap = realBottom - decorBottom;
            int extra = Math.max(nav - gap, 0);
            float density = root.getResources().getDisplayMetrics().density;
            int capped = (int) Math.min(extra, density * 56f);
            int existing = Math.max(bar.getPaddingBottom(), root.getPaddingBottom());
            return Math.max(capped - existing, 0);
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("computeNavInsetPadding failed", t);
            return 0;
        }
    }

    private static int getRealDisplayBottom(Activity activity) {
        try {
            WindowManager wm = (WindowManager)
                    activity.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) {
                return 0;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return wm.getMaximumWindowMetrics().getBounds().bottom;
            }
            Display display = wm.getDefaultDisplay();
            if (display == null) {
                return 0;
            }
            DisplayMetrics dm = new DisplayMetrics();
            display.getRealMetrics(dm);
            return dm.heightPixels;
        } catch (Throwable t) {
            return 0;
        }
    }

    @SuppressWarnings("unchecked")
    static <T extends View> T findViewByName(Activity activity, String name) {
        try {
            int id = activity.getResources()
                    .getIdentifier(name, "id", activity.getPackageName());
            if (id == 0) {
                return null;
            }
            return (T) activity.findViewById(id);
        } catch (Throwable t) {
            return null;
        }
    }
}
