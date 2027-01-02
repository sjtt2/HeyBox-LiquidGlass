package com.hbmod.liquidglass;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * User-tunable glass configuration, persisted in the HOST app's own
 * SharedPreferences (same process => no cross-app plumbing needed).
 */
final class GlassConfig {

    private static final String PREFS = "hb_liquid_glass_cfg";
    private static final String KEY_INSTALL_TOKEN = "__module_install_token";

    static volatile int darkColor = 0xFF2C2C2E;
    static volatile int darkAlphaPct = 50;
    static volatile boolean darkNoTint = false;
    static volatile int lightColor = 0xFFEDEDED;
    static volatile int lightAlphaPct = 50;
    static volatile boolean lightNoTint = false;
    /** selected tab droplet tint, set apart from the bar so the current tab
     *  reads at a glance */
    static volatile int dropDarkColor = 0xFF9A9AA0;
    static volatile int dropDarkAlphaPct = 35;
    static volatile boolean dropDarkNoTint = false;
    static volatile int dropLightColor = 0xFFC8C7CC;
    static volatile int dropLightAlphaPct = 56;
    static volatile boolean dropLightNoTint = false;
    /** droplet backdrop blur, percent of the 0.0625 baseline (0-400) */
    static volatile int dropBlurPct = 150;
    static volatile boolean adaptiveChrome = true;
    static volatile boolean immersiveGestureNavigation = true;
    /** 0 = auto (hug content); otherwise explicit height in dp */
    static volatile int barHeightDp = 0;
    /** extra distance between the glass pill and the screen bottom, dp */
    static volatile int barOffsetDp = 16;
    /** glass pill width mode: 0 = hug the tab content and centre it,
     *  1 = full width, narrowed only by the left/right insets */
    static volatile int barWidthMode = 0;
    /** extra left/right inset of the glass pill; -1 = adaptive, else dp */
    static final int BAR_MARGIN_MAX_DP = 60;
    static volatile boolean barMarginSplit = false;
    static volatile int barMarginLeftDp = -1;
    static volatile int barMarginRightDp = -1;
    /** tab item width scale, percent of the equal-split default (50-150) */
    static volatile int tabWidthPct = 100;
    /** tab content mode: 0 = icon + label, 1 = icon only, 2 = label only */
    static volatile int tabIconMode = 0;
    /** tab icon size in dp (16-40); -1 = adaptive to screen size */
    static volatile int tabIconSizeDp = -1;
    static volatile boolean fitVisibleTabs = false;
    /** bottom bar shape: 0 = auto (odd tabs -> circle), 1 = classic centered
     *  plus, 2 = circular plus button on the right */
    static volatile int barLayoutMode = 0;
    /** lens refraction height, percent of the 60dp/28dp baseline (0-150) */
    static volatile int glassRefractionPct = 100;
    /** edge bevel width, percent of the 16dp/10dp baseline (0-150) */
    static volatile int glassBevelPct = 100;
    /** chromatic dispersion strength, percent of the 0.12 baseline (0-200) */
    static volatile int glassDispersionPct = 100;
    /** backdrop blur amount, percent of the 0.0625 baseline (0-400) */
    static volatile int glassBlurPct = 100;
    static volatile int barShadowPct = 40;
    /** fade the page content into the background above the bar */
    static volatile boolean progressiveBlur = true;
    /** bottom scrim opacity, percent of full strength (0-100) */
    static volatile int scrimOpacityPct = 60;
    /** bottom scrim fade height in dp; -1 = half the pill height */
    static volatile int scrimHeightDp = -1;
    /** lens refraction falloff exponent x10 (0-40 => 0.0-4.0) */
    static volatile int glassFalloffTenths = 20;
    /** clamp displacement to the monotonic profile (no mirrored rim fold) */
    static volatile boolean glassNoFold = false;
    /** outward (convex) refraction sampling instead of inward */
    static volatile boolean glassOutward = false;
    /** scale lens geometry down to the control's short side */
    static volatile boolean glassAdaptiveLens = true;
    /** press feedback scale, percent of normal size (80-120 => 0.8-1.2) */
    static volatile int glassPressScalePct = 95;
    /** gravity sensor driven specular highlight */
    static volatile boolean glassSensorHighlight = true;
    /** glass material: 0 = REGULAR, 1 = CLEAR */
    static volatile int glassMaterial = 0;
    /** preview the API 26-32 legacy frost pipeline on API 33+ devices */
    static volatile boolean forceFrost = false;

    private GlassConfig() {
    }

    static int darkTint() {
        if (darkNoTint) {
            return 0;
        }
        return compose(darkColor, darkAlphaPct);
    }

    static int lightTint() {
        if (lightNoTint) {
            return 0;
        }
        return compose(lightColor, lightAlphaPct);
    }

    static int dropDarkTint() {
        if (dropDarkNoTint) {
            return 0;
        }
        return compose(dropDarkColor, dropDarkAlphaPct);
    }

    static int dropLightTint() {
        if (dropLightNoTint) {
            return 0;
        }
        return compose(dropLightColor, dropLightAlphaPct);
    }

    private static int compose(int rgb, int pct) {
        int a = Math.round(255f * Math.max(5, Math.min(pct, 98)) / 100f);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    static SharedPreferences prefs(Context ctx) {
        return validatedPrefs(ctx);
    }

    private static SharedPreferences validatedPrefs(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, 0);
        try {
            long token = ModuleInfo.moduleInstallToken(ctx);
            if (token <= 0L) {
                return p;
            }
            long stored = p.getLong(KEY_INSTALL_TOKEN, 0L);
            if (stored == 0L) {
                p.edit().putLong(KEY_INSTALL_TOKEN, token).apply();
            } else if (stored != token) {
                p.edit()
                        .clear()
                        .putLong(KEY_INSTALL_TOKEN, token)
                        .commit();
                resetDefaults();
            }
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("config install check failed", t);
        }
        return p;
    }

    static void load(Context ctx) {
        try {
            SharedPreferences p = validatedPrefs(ctx);
            immersiveGestureNavigation = p.getBoolean("immersive", true);
            darkColor = p.getInt("darkColor", darkColor);
            darkAlphaPct = p.getInt("darkAlphaPct", darkAlphaPct);
            darkNoTint = p.getBoolean("darkNoTint", darkNoTint);
            lightColor = p.getInt("lightColor", lightColor);
            lightAlphaPct = p.getInt("lightAlphaPct", lightAlphaPct);
            lightNoTint = p.getBoolean("lightNoTint", lightNoTint);
            dropDarkColor = p.getInt("dropDarkColor", dropDarkColor);
            dropDarkAlphaPct = p.getInt("dropDarkAlphaPct", dropDarkAlphaPct);
            dropDarkNoTint = p.getBoolean("dropDarkNoTint", dropDarkNoTint);
            dropLightColor = p.getInt("dropLightColor", dropLightColor);
            dropLightAlphaPct = p.getInt("dropLightAlphaPct",
                    dropLightAlphaPct);
            dropLightNoTint = p.getBoolean("dropLightNoTint",
                    dropLightNoTint);
            dropBlurPct = p.getInt("dropBlurPct", dropBlurPct);
            adaptiveChrome = p.getBoolean("adaptiveChrome", true);
            barHeightDp = p.getInt("barHeightDp", barHeightDp);
            barOffsetDp = p.getInt("barOffsetDp", barOffsetDp);
            barWidthMode = p.getInt("barWidthMode", barWidthMode);
            barMarginSplit = p.getBoolean("barMarginSplit", false);
            barMarginLeftDp = p.getInt("barMarginLeftDp", -1);
            barMarginRightDp = p.getInt("barMarginRightDp", -1);
            tabWidthPct = p.getInt("tabWidthPct", tabWidthPct);
            tabIconMode = p.getInt("tabIconMode", 0);
            tabIconSizeDp = p.getInt("tabIconSizeDp", -1);
            fitVisibleTabs = p.getBoolean("fitVisibleTabs", false);
            barLayoutMode = p.getInt("barLayoutMode", barLayoutMode);
            glassRefractionPct = p.getInt("glassRefractionPct", glassRefractionPct);
            glassBevelPct = p.getInt("glassBevelPct", glassBevelPct);
            glassDispersionPct = p.getInt("glassDispersionPct", glassDispersionPct);
            glassBlurPct = p.getInt("glassBlurPct", glassBlurPct);
            barShadowPct = p.getInt("barShadowPct", barShadowPct);
            progressiveBlur = p.getBoolean("progressiveBlur", progressiveBlur);
            scrimOpacityPct = p.getInt("scrimOpacityPct", scrimOpacityPct);
            scrimHeightDp = p.getInt("scrimHeightDp", scrimHeightDp);
            glassFalloffTenths = p.getInt("glassFalloffTenths", glassFalloffTenths);
            glassNoFold = p.getBoolean("glassNoFold", glassNoFold);
            glassOutward = p.getBoolean("glassOutward", glassOutward);
            glassAdaptiveLens = p.getBoolean("glassAdaptiveLens", glassAdaptiveLens);
            glassPressScalePct = p.getInt("glassPressScalePct", glassPressScalePct);
            glassSensorHighlight = p.getBoolean("glassSensorHighlight", true);
            glassMaterial = p.getInt("glassMaterial", glassMaterial);
            forceFrost = p.getBoolean("forceFrost", false);
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("config load failed", t);
        }
    }

    static void save(Context ctx) {
        try {
            SharedPreferences.Editor e =
                    validatedPrefs(ctx).edit();
            long token = ModuleInfo.moduleInstallToken(ctx);
            if (token > 0L) {
                e.putLong(KEY_INSTALL_TOKEN, token);
            }
            e.putBoolean("immersive", immersiveGestureNavigation);
            e.putInt("darkColor", darkColor);
            e.putInt("darkAlphaPct", darkAlphaPct);
            e.putBoolean("darkNoTint", darkNoTint);
            e.putInt("lightColor", lightColor);
            e.putInt("lightAlphaPct", lightAlphaPct);
            e.putBoolean("lightNoTint", lightNoTint);
            e.putInt("dropDarkColor", dropDarkColor);
            e.putInt("dropDarkAlphaPct", dropDarkAlphaPct);
            e.putBoolean("dropDarkNoTint", dropDarkNoTint);
            e.putInt("dropLightColor", dropLightColor);
            e.putInt("dropLightAlphaPct", dropLightAlphaPct);
            e.putBoolean("dropLightNoTint", dropLightNoTint);
            e.putInt("dropBlurPct", dropBlurPct);
            e.putBoolean("adaptiveChrome", adaptiveChrome);
            e.putInt("barHeightDp", barHeightDp);
            e.putInt("barOffsetDp", barOffsetDp);
            e.putInt("barWidthMode", barWidthMode);
            e.putBoolean("barMarginSplit", barMarginSplit);
            e.putInt("barMarginLeftDp", barMarginLeftDp);
            e.putInt("barMarginRightDp", barMarginRightDp);
            e.putInt("tabWidthPct", tabWidthPct);
            e.putInt("tabIconMode", tabIconMode);
            e.putInt("tabIconSizeDp", tabIconSizeDp);
            e.putBoolean("fitVisibleTabs", fitVisibleTabs);
            e.putInt("barLayoutMode", barLayoutMode);
            e.putInt("glassRefractionPct", glassRefractionPct);
            e.putInt("glassBevelPct", glassBevelPct);
            e.putInt("glassDispersionPct", glassDispersionPct);
            e.putInt("glassBlurPct", glassBlurPct);
            e.putInt("barShadowPct", barShadowPct);
            e.putBoolean("progressiveBlur", progressiveBlur);
            e.putInt("scrimOpacityPct", scrimOpacityPct);
            e.putInt("scrimHeightDp", scrimHeightDp);
            e.putInt("glassFalloffTenths", glassFalloffTenths);
            e.putBoolean("glassNoFold", glassNoFold);
            e.putBoolean("glassOutward", glassOutward);
            e.putBoolean("glassAdaptiveLens", glassAdaptiveLens);
            e.putInt("glassPressScalePct", glassPressScalePct);
            e.putBoolean("glassSensorHighlight", glassSensorHighlight);
            e.putInt("glassMaterial", glassMaterial);
            e.putBoolean("forceFrost", forceFrost);
            e.apply();
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("config save failed", t);
        }
    }

    static void resetDefaults() {
        darkColor = 0xFF2C2C2E;
        darkAlphaPct = 50;
        darkNoTint = false;
        lightColor = 0xFFEDEDED;
        lightAlphaPct = 50;
        lightNoTint = false;
        dropDarkColor = 0xFF9A9AA0;
        dropDarkAlphaPct = 35;
        dropDarkNoTint = false;
        dropLightColor = 0xFFC8C7CC;
        dropLightAlphaPct = 56;
        dropLightNoTint = false;
        dropBlurPct = 150;
        adaptiveChrome = true;
        barHeightDp = 0;
        barOffsetDp = 16;
        barWidthMode = 0;
        barMarginSplit = false;
        barMarginLeftDp = -1;
        barMarginRightDp = -1;
        tabWidthPct = 100;
        tabIconMode = 0;
        tabIconSizeDp = -1;
        fitVisibleTabs = false;
        barLayoutMode = 0;
        glassRefractionPct = 100;
        glassBevelPct = 100;
        glassDispersionPct = 100;
        glassBlurPct = 100;
        barShadowPct = 40;
        progressiveBlur = true;
        scrimOpacityPct = 60;
        scrimHeightDp = -1;
        glassFalloffTenths = 20;
        glassNoFold = false;
        glassOutward = false;
        glassAdaptiveLens = true;
        glassPressScalePct = 95;
        glassSensorHighlight = true;
        glassMaterial = 0;
        forceFrost = false;
        immersiveGestureNavigation = true;
    }
}
