package com.hbmod.liquidglass;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Second-level settings sheet for the liquid glass rendering itself:
 * lens refraction, edge bevel, chromatic dispersion, material, sensor
 * highlight, plus a live preview of the API 26-32 legacy frost fallback.
 * Same visual system as the primary SettingsDialog sheet (rounded top
 * anchor, grabber, grouped cards, day/night aware); back arrow returns
 * instead of a Done button. Every change persists and applies live.
 */
final class GlassEffectSheet {

    private GlassEffectSheet() {
    }

    static void show(final Activity act) {
        try {
            final SettingsDialog.Palette p = new SettingsDialog.Palette(
                    SettingsDialog.isNight(act));
            final float den = act.getResources().getDisplayMetrics().density;

            final Dialog dlg = new Dialog(act, p.night
                    ? android.R.style.Theme_Material_Dialog_NoActionBar
                    : android.R.style.Theme_Material_Light_Dialog_NoActionBar);

            LinearLayout sheet = new LinearLayout(act);
            sheet.setOrientation(LinearLayout.VERTICAL);
            sheet.setBackground(SettingsDialog.sheetBackground(p, den));
            sheet.setPadding(0, SettingsDialog.statusInset(act), 0, 0);
            sheet.addView(header(act, p, den, dlg));

            final LinearLayout content = new LinearLayout(act);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(SettingsDialog.dp(den, 16), 0,
                    SettingsDialog.dp(den, 16), SettingsDialog.dp(den, 16));

            final int screenH = act.getResources().getDisplayMetrics().heightPixels;
            final int reserve = Math.min(SettingsDialog.dp(den, 240),
                    Math.round(screenH * 0.42f));
            final int chrome = SettingsDialog.statusInset(act)
                    + SettingsDialog.dp(den, 96);
            final int maxHeight = Math.max(SettingsDialog.dp(den, 200),
                    screenH - reserve - chrome);
            ScrollView scroller = new ScrollView(act) {
                @Override
                protected void onMeasure(int widthSpec, int heightSpec) {
                    super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(
                            maxHeight, MeasureSpec.AT_MOST));
                }
            };
            scroller.setVerticalScrollBarEnabled(false);
            scroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
            scroller.addView(content, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            sheet.addView(scroller, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            sheet.addView(SettingsDialog.grabber(act, p, den));

            buildContent(act, content, p, den);

            dlg.setContentView(sheet);
            Window w = dlg.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                w.setGravity(Gravity.TOP);
                w.setDimAmount(0f);
                w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
                w.setWindowAnimations(android.R.style.Animation_Dialog);
            }
            dlg.show();
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("glass effect sheet failed", t);
        }
    }

    private static void buildContent(final Activity act,
                                     final LinearLayout content,
                                     final SettingsDialog.Palette p,
                                     final float den) {
        content.addView(SettingsDialog.sectionLabel(act, "折射", p, den));
        LinearLayout lens = SettingsDialog.card(act, p, den);
        lens.addView(SettingsDialog.sliderRow(act, "折射强度",
                GlassConfig.glassRefractionPct + "%", 150,
                Math.max(0, Math.min(GlassConfig.glassRefractionPct, 150)),
                100, p, den, new SettingsDialog.OnSlide() {
                    @Override
                    public String onSlide(int progress) {
                        GlassConfig.glassRefractionPct = progress;
                        persistAndRefresh(act);
                        return progress + "%";
                    }
                }));
        lens.addView(SettingsDialog.divider(act, p, den));
        lens.addView(SettingsDialog.sliderRow(act, "折射衰减",
                formatFalloff(GlassConfig.glassFalloffTenths), 40,
                Math.max(0, Math.min(GlassConfig.glassFalloffTenths, 40)),
                20, p, den, new SettingsDialog.OnSlide() {
                    @Override
                    public String onSlide(int progress) {
                        GlassConfig.glassFalloffTenths = progress;
                        persistAndRefresh(act);
                        return formatFalloff(progress);
                    }
                }));
        lens.addView(SettingsDialog.divider(act, p, den));
        lens.addView(SettingsDialog.sliderRow(act, "边缘宽度",
                GlassConfig.glassBevelPct + "%", 150,
                Math.max(0, Math.min(GlassConfig.glassBevelPct, 150)),
                100, p, den, new SettingsDialog.OnSlide() {
                    @Override
                    public String onSlide(int progress) {
                        GlassConfig.glassBevelPct = progress;
                        persistAndRefresh(act);
                        return progress + "%";
                    }
                }));
        lens.addView(SettingsDialog.divider(act, p, den));
        lens.addView(SettingsDialog.sliderRow(act, "色散强度",
                GlassConfig.glassDispersionPct + "%", 200,
                Math.max(0, Math.min(GlassConfig.glassDispersionPct, 200)),
                100, p, den, new SettingsDialog.OnSlide() {
                    @Override
                    public String onSlide(int progress) {
                        GlassConfig.glassDispersionPct = progress;
                        persistAndRefresh(act);
                        return progress + "%";
                    }
                }));
        lens.addView(SettingsDialog.divider(act, p, den));
        lens.addView(SettingsDialog.sliderRow(act, "玻璃条模糊",
                GlassConfig.glassBlurPct + "%", 400,
                Math.max(0, Math.min(GlassConfig.glassBlurPct, 400)),
                100, p, den, new SettingsDialog.OnSlide() {
                    @Override
                    public String onSlide(int progress) {
                        GlassConfig.glassBlurPct = progress;
                        persistAndRefresh(act);
                        return progress + "%";
                    }
                }));
        lens.addView(SettingsDialog.divider(act, p, den));
        lens.addView(SettingsDialog.sliderRow(act, "液泡模糊",
                GlassConfig.dropBlurPct + "%", 400,
                Math.max(0, Math.min(GlassConfig.dropBlurPct, 400)),
                150, p, den, new SettingsDialog.OnSlide() {
                    @Override
                    public String onSlide(int progress) {
                        GlassConfig.dropBlurPct = progress;
                        persistAndRefresh(act);
                        return progress + "%";
                    }
                }));
        content.addView(lens);

        content.addView(SettingsDialog.sectionLabel(act, "效果", p, den));
        LinearLayout effect = SettingsDialog.card(act, p, den);
        effect.addView(materialRow(act, p, den));
        effect.addView(SettingsDialog.divider(act, p, den));
        effect.addView(SettingsDialog.sliderRow(act, "按压缩放",
                formatScale(GlassConfig.glassPressScalePct), 40,
                Math.max(0, Math.min(GlassConfig.glassPressScalePct - 80, 40)),
                15, p, den, new SettingsDialog.OnSlide() {
                    @Override
                    public String onSlide(int progress) {
                        GlassConfig.glassPressScalePct = progress + 80;
                        persistAndRefresh(act);
                        return formatScale(progress + 80);
                    }
                }));
        effect.addView(SettingsDialog.divider(act, p, den));
        effect.addView(SettingsDialog.switchRow(act, "重力感应高光",
                "高光随设备倾斜流动，模拟真实玻璃反光",
                GlassConfig.glassSensorHighlight, p, den,
                new SettingsDialog.OnToggle() {
                    @Override
                    public void onToggle(boolean checked) {
                        GlassConfig.glassSensorHighlight = checked;
                        persistAndRefresh(act);
                    }
                }));
        effect.addView(SettingsDialog.divider(act, p, den));
        effect.addView(SettingsDialog.switchRow(act, "尺寸自适应",
                "按控件短边自动收窄折射与斜面，小控件不再整块都是边缘带",
                GlassConfig.glassAdaptiveLens, p, den,
                new SettingsDialog.OnToggle() {
                    @Override
                    public void onToggle(boolean checked) {
                        GlassConfig.glassAdaptiveLens = checked;
                        persistAndRefresh(act);
                    }
                }));
        effect.addView(SettingsDialog.divider(act, p, den));
        effect.addView(SettingsDialog.switchRow(act, "防折返",
                "把折射偏移限制在单调范围内，去掉贴边镜像环",
                GlassConfig.glassNoFold, p, den,
                new SettingsDialog.OnToggle() {
                    @Override
                    public void onToggle(boolean checked) {
                        GlassConfig.glassNoFold = checked;
                        persistAndRefresh(act);
                    }
                }));
        effect.addView(SettingsDialog.divider(act, p, den));
        effect.addView(SettingsDialog.switchRow(act, "向外折射",
                "向外采样，边缘内容先被弯进玻璃，呈凸透镜感",
                GlassConfig.glassOutward, p, den,
                new SettingsDialog.OnToggle() {
                    @Override
                    public void onToggle(boolean checked) {
                        GlassConfig.glassOutward = checked;
                        persistAndRefresh(act);
                    }
                }));
        content.addView(effect);

        content.addView(SettingsDialog.sectionLabel(act, "兼容", p, den));
        LinearLayout compat = SettingsDialog.card(act, p, den);
        compat.addView(SettingsDialog.switchRow(act, "降级效果预览",
                "模拟 Android 13 以下的轻磨砂效果，可随时切回",
                GlassConfig.forceFrost, p, den,
                new SettingsDialog.OnToggle() {
                    @Override
                    public void onToggle(boolean checked) {
                        GlassConfig.forceFrost = checked;
                        persistAndRefresh(act);
                    }
                }));
        content.addView(compat);

        TextView reset = new TextView(act);
        reset.setText("恢复默认");
        reset.setTextSize(15f);
        reset.setTextColor(p.danger);
        reset.setGravity(Gravity.CENTER);
        reset.setBackground(SettingsDialog.clickable(p, SettingsDialog.dp(den, 12), p.card));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, SettingsDialog.dp(den, 48));
        rp.topMargin = SettingsDialog.dp(den, 20);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GlassConfig.glassRefractionPct = 100;
                GlassConfig.glassBevelPct = 100;
                GlassConfig.glassDispersionPct = 100;
                GlassConfig.glassBlurPct = 100;
                GlassConfig.dropBlurPct = 150;
                GlassConfig.glassFalloffTenths = 20;
                GlassConfig.glassNoFold = false;
                GlassConfig.glassOutward = false;
                GlassConfig.glassAdaptiveLens = true;
                GlassConfig.glassPressScalePct = 95;
                GlassConfig.glassSensorHighlight = true;
                GlassConfig.glassMaterial = 0;
                GlassConfig.forceFrost = false;
                persistAndRefresh(act);
                content.removeAllViews();
                buildContent(act, content, p, den);
            }
        });
        content.addView(reset, rp);
    }

    private static String formatFalloff(int tenths) {
        return (tenths / 10) + "." + (tenths % 10);
    }

    private static String formatScale(int pct) {
        int frac = pct % 100;
        return (pct / 100) + "." + (frac < 10 ? "0" : "") + frac;
    }

    private static final int[] MATERIAL_VALUES = {0, 1};

    private static View materialRow(final Activity act,
                                    final SettingsDialog.Palette p, float den) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(SettingsDialog.dp(den, 16), SettingsDialog.dp(den, 14),
                SettingsDialog.dp(den, 16), SettingsDialog.dp(den, 14));
        TextView label = new TextView(act);
        label.setText("材质");
        label.setTextSize(15f);
        label.setTextColor(p.textPrimary);
        row.addView(label);
        LinearLayout chips = new LinearLayout(act);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, SettingsDialog.dp(den, 10), 0, 0);
        final String[] names = {"标准", "通透"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView chip = new TextView(act);
            chip.setText(names[i]);
            chip.setTextSize(13f);
            chip.setTextColor(p.textPrimary);
            chip.setPadding(SettingsDialog.dp(den, 12), SettingsDialog.dp(den, 6),
                    SettingsDialog.dp(den, 12), SettingsDialog.dp(den, 6));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.rightMargin = SettingsDialog.dp(den, 8);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    GlassConfig.glassMaterial = MATERIAL_VALUES[idx];
                    persistAndRefresh(act);
                    markChips(chips, p, den);
                }
            });
            chips.addView(chip, cp);
        }
        markChips(chips, p, den);
        row.addView(chips);
        TextView hint = new TextView(act);
        hint.setText("通透：更清晰的玻璃质感；标准：更浓郁的白雾感");
        hint.setTextSize(12f);
        hint.setTextColor(p.textSecondary);
        hint.setPadding(0, SettingsDialog.dp(den, 6), 0, 0);
        row.addView(hint);
        return row;
    }

    private static void markChips(LinearLayout chips,
                                  SettingsDialog.Palette p, float den) {
        for (int i = 0; i < chips.getChildCount(); i++) {
            View c = chips.getChildAt(i);
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(SettingsDialog.dp(den, 14));
            boolean selected = MATERIAL_VALUES[i] == GlassConfig.glassMaterial;
            gd.setColor(selected ? (p.night ? 0x334A93FF : 0x142B7FFF)
                    : Color.TRANSPARENT);
            gd.setStroke(SettingsDialog.dp(den, 1), selected ? p.accent : p.hairline);
            c.setBackground(gd);
        }
    }

    private static View header(Context ctx, final SettingsDialog.Palette p,
                               float den, final Dialog dlg) {
        FrameLayout head = new FrameLayout(ctx);
        head.setPadding(SettingsDialog.dp(den, 8), SettingsDialog.dp(den, 14),
                SettingsDialog.dp(den, 16), SettingsDialog.dp(den, 12));

        TextView back = new TextView(ctx);
        back.setText("‹ 返回");
        back.setTextSize(15f);
        back.setTextColor(p.accent);
        back.setPadding(SettingsDialog.dp(den, 8), 0, 0, 0);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        head.addView(back, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START | Gravity.CENTER_VERTICAL));

        TextView title = new TextView(ctx);
        title.setText("玻璃效果");
        title.setTextSize(17f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(p.textPrimary);
        head.addView(title, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return head;
    }

    private static void persistAndRefresh(Context ctx) {
        SettingsDialog.persistAndRefresh(ctx);
    }
}
