package com.hbmod.liquidglass;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import android.content.res.ColorStateList;

/**
 * Color picker sheet opened from the "+" button at the end of the tint
 * preset rings: a swatch grid of curated colors (greys plus a muted hue
 * ramp), a row of recently used colors, and a hex code field at the bottom.
 * Picking a swatch applies immediately and closes; the hex field applies
 * on the button or IME-done without closing. Same sheet visual system as
 * the other settings sheets.
 */
final class ColorPickerSheet {

    interface OnPick {
        void onPick(int color);
    }

    private static final int[] SWATCHES = {
            0xFF000000, 0xFF1C1C1E, 0xFF2C2C2E, 0xFF3A3A3C,
            0xFF48484A, 0xFF5E5E62, 0xFF8E8E93, 0xFFC7C7CC,
            0xFFFFFFFF, 0xFFF7F5F0, 0xFFEDEDED, 0xFFE8EEF4,
            0xFF10141A, 0xFF0E1B2A, 0xFF14212E, 0xFF1D2C3A,
            0xFF26313F, 0xFF2E4053, 0xFF3C5A73, 0xFF55708C,
            0xFF1B2A24, 0xFF20362B, 0xFF2B4A38, 0xFF3E6B4F,
            0xFF2A1E1B, 0xFF3A2622, 0xFF4E2F28, 0xFF6E4033,
            0xFF231F2A, 0xFF33283F, 0xFF463356, 0xFF5C4271,
            0xFF2A1F33, 0xFF3D2A4C, 0xFF51375F, 0xFF6E4C82,
            0xFF301F27, 0xFF452A37, 0xFF5C3A4B, 0xFF7A4B63
    };

    private static final String PREFS = "hb_liquid_glass_cfg";
    private static final String KEY_RECENT = "recentColors";

    private ColorPickerSheet() {
    }

    static void show(final Activity act, final boolean isDark, final OnPick cb) {
        try {
            final SettingsDialog.Palette p = new SettingsDialog.Palette(
                    SettingsDialog.isNight(act));
            final float den = act.getResources().getDisplayMetrics().density;
            final int current = isDark ? GlassConfig.darkColor
                    : GlassConfig.lightColor;

            final Dialog dlg = new Dialog(act, p.night
                    ? android.R.style.Theme_Material_Dialog_NoActionBar
                    : android.R.style.Theme_Material_Light_Dialog_NoActionBar);

            LinearLayout sheet = new LinearLayout(act);
            sheet.setOrientation(LinearLayout.VERTICAL);
            sheet.setBackground(SettingsDialog.sheetBackground(p, den));
            sheet.setPadding(0, SettingsDialog.statusInset(act), 0, 0);
            sheet.addView(header(act, p, den, dlg));

            LinearLayout content = new LinearLayout(act);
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

            buildContent(act, content, p, den, current, new OnPick() {
                @Override
                public void onPick(int color) {
                    cb.onPick(color);
                    rememberRecent(act, color);
                    dlg.dismiss();
                }
            });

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
            HeyBoxLiquidGlassModule.logErr("color picker sheet failed", t);
        }
    }

    private static void buildContent(final Activity act, LinearLayout content,
                                     final SettingsDialog.Palette p, final float den,
                                     int current, final OnPick pickAndClose) {
        content.addView(SettingsDialog.sectionLabel(act, "选择颜色", p, den));
        content.addView(swatchGrid(act, p, den, SWATCHES, current,
                pickAndClose));

        final int[] recent = loadRecent(act);
        if (recent.length > 0) {
            content.addView(SettingsDialog.sectionLabel(act, "最近使用", p, den));
            content.addView(swatchGrid(act, p, den, recent, current,
                    pickAndClose));
        }

        content.addView(SettingsDialog.sectionLabel(act, "颜色代码", p, den));
        LinearLayout hexCard = SettingsDialog.card(act, p, den);
        hexCard.addView(hexRow(act, p, den, current, new OnPick() {
            @Override
            public void onPick(int color) {
                pickAndClose.onPick(color);
            }
        }));
        content.addView(hexCard);
    }

    private static View swatchGrid(final Activity act,
                                   final SettingsDialog.Palette p, final float den,
                                   int[] colors, int current, final OnPick cb) {
        LinearLayout card = SettingsDialog.card(act, p, den);
        int pad = SettingsDialog.dp(den, 12);
        android.widget.GridLayout grid = new android.widget.GridLayout(act);
        grid.setColumnCount(8);
        grid.setPadding(pad, pad, SettingsDialog.dp(den, 4), pad);
        for (int i = 0; i < colors.length; i++) {
            final int color = colors[i];
            FrameLayout holder = new FrameLayout(act);
            android.widget.GridLayout.LayoutParams hp =
                    new android.widget.GridLayout.LayoutParams();
            hp.width = SettingsDialog.dp(den, 32);
            hp.height = SettingsDialog.dp(den, 32);
            hp.setMargins(0, 0, SettingsDialog.dp(den, 8),
                    SettingsDialog.dp(den, 8));

            View fill = new View(act);
            GradientDrawable fd = new GradientDrawable();
            fd.setShape(GradientDrawable.OVAL);
            fd.setColor(color);
            fd.setStroke(SettingsDialog.dp(den, 1), p.hairline);
            fill.setBackground(fd);
            holder.addView(fill, new FrameLayout.LayoutParams(
                    SettingsDialog.dp(den, 24), SettingsDialog.dp(den, 24),
                    Gravity.CENTER));

            holder.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cb.onPick(color);
                }
            });
            grid.addView(holder, hp);
        }
        card.addView(grid);

        boolean found = false;
        for (int c : colors) {
            if ((c & 0xFFFFFF) == (current & 0xFFFFFF)) {
                found = true;
                break;
            }
        }
        if (!found) {
            TextView currentRow = new TextView(act);
            currentRow.setTextSize(12f);
            currentRow.setTextColor(p.textSecondary);
            currentRow.setPadding(pad, 0, pad, SettingsDialog.dp(den, 10));
            currentRow.setText("当前 " + hexText(current));
            card.addView(currentRow);
        }
        return card;
    }

    /** Hex input row at the bottom of the picker: #RRGGBB / RRGGBB / #RGB
     *  accepted; apply via button or keyboard done; invalid input reddens
     *  the field border without clearing it. */
    private static View hexRow(final Activity act, final SettingsDialog.Palette p,
                               final float den, int current, final OnPick cb) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(SettingsDialog.dp(den, 12), SettingsDialog.dp(den, 12),
                SettingsDialog.dp(den, 12), SettingsDialog.dp(den, 12));

        final View swatch = new View(act);
        GradientDrawable sd = new GradientDrawable();
        sd.setShape(GradientDrawable.OVAL);
        sd.setColor(current);
        sd.setStroke(SettingsDialog.dp(den, 1), p.hairline);
        swatch.setBackground(sd);
        row.addView(swatch, new LinearLayout.LayoutParams(
                SettingsDialog.dp(den, 24), SettingsDialog.dp(den, 24)));

        final EditText code = new EditText(act);
        code.setTextSize(14f);
        code.setTextColor(p.textPrimary);
        code.setTypeface(Typeface.MONOSPACE);
        code.setHint("#RRGGBB");
        code.setHintTextColor(p.textSecondary);
        code.setSingleLine();
        code.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        code.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(9)});
        code.setText(hexText(current));
        GradientDrawable fieldBg = new GradientDrawable();
        fieldBg.setCornerRadius(SettingsDialog.dp(den, 8));
        fieldBg.setColor(p.night ? 0xFF1F2025 : 0xFFEFF0F3);
        fieldBg.setStroke(SettingsDialog.dp(den, 1), p.hairline);
        code.setBackground(fieldBg);
        code.setPadding(SettingsDialog.dp(den, 10), SettingsDialog.dp(den, 8),
                SettingsDialog.dp(den, 10), SettingsDialog.dp(den, 8));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = SettingsDialog.dp(den, 10);
        row.addView(code, clp);

        final int[] fieldOk = {1};
        TextView apply = new TextView(act);
        apply.setText("应用");
        apply.setTextSize(14f);
        apply.setTextColor(Color.WHITE);
        apply.setGravity(Gravity.CENTER);
        GradientDrawable abg = new GradientDrawable();
        abg.setCornerRadius(SettingsDialog.dp(den, 8));
        abg.setColor(p.accent);
        apply.setBackground(new RippleDrawable(
                ColorStateList.valueOf(p.ripple), abg, null));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, SettingsDialog.dp(den, 36));
        alp.leftMargin = SettingsDialog.dp(den, 10);
        final Runnable applyInput = new Runnable() {
            @Override
            public void run() {
                Integer parsed = parseHexColor(code.getText().toString());
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(SettingsDialog.dp(den, 8));
                bg.setColor(p.night ? 0xFF1F2025 : 0xFFEFF0F3);
                if (parsed == null) {
                    bg.setStroke(SettingsDialog.dp(den, 1), p.danger);
                    code.setBackground(bg);
                    fieldOk[0] = 0;
                    return;
                }
                if (fieldOk[0] == 0) {
                    bg.setStroke(SettingsDialog.dp(den, 1), p.hairline);
                    code.setBackground(bg);
                    fieldOk[0] = 1;
                }
                code.setText(hexText(parsed));
                GradientDrawable sd2 = new GradientDrawable();
                sd2.setShape(GradientDrawable.OVAL);
                sd2.setColor(parsed);
                sd2.setStroke(SettingsDialog.dp(den, 1), p.hairline);
                swatch.setBackground(sd2);
                cb.onPick(parsed);
            }
        };
        apply.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                applyInput.run();
            }
        });
        row.addView(apply, alp);
        code.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId,
                                          android.view.KeyEvent event) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                        || (event != null
                        && event.getAction() == android.view.KeyEvent.ACTION_DOWN
                        && event.getKeyCode()
                        == android.view.KeyEvent.KEYCODE_ENTER)) {
                    applyInput.run();
                    return true;
                }
                return false;
            }
        });
        return row;
    }

    private static View header(Context ctx, final SettingsDialog.Palette p,
                               float den, final Dialog dlg) {
        FrameLayout head = new FrameLayout(ctx);
        head.setPadding(SettingsDialog.dp(den, 8), SettingsDialog.dp(den, 14),
                SettingsDialog.dp(den, 16), SettingsDialog.dp(den, 12));

        TextView cancel = new TextView(ctx);
        cancel.setText("取消");
        cancel.setTextSize(15f);
        cancel.setTextColor(p.accent);
        cancel.setPadding(SettingsDialog.dp(den, 8), 0, 0, 0);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        head.addView(cancel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START | Gravity.CENTER_VERTICAL));

        TextView title = new TextView(ctx);
        title.setText("自定义颜色");
        title.setTextSize(17f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(p.textPrimary);
        head.addView(title, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return head;
    }

    private static String hexText(int color) {
        return String.format("#%06X", 0xFFFFFF & color);
    }

    /** Accepts #RRGGBB / RRGGBB / #RGB / RGB; returns null when unparsable. */
    private static Integer parseHexColor(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim().replace("#", "");
        if (s.length() == 3 && s.matches("[0-9a-fA-F]{3}")) {
            s = "" + s.charAt(0) + s.charAt(0)
                    + s.charAt(1) + s.charAt(1)
                    + s.charAt(2) + s.charAt(2);
        }
        if (!s.matches("[0-9a-fA-F]{6}")) {
            return null;
        }
        try {
            return 0xFF000000 | (int) Long.parseLong(s, 16);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static final int MAX_RECENT = 8;

    private static int[] loadRecent(Context ctx) {
        try {
            android.content.SharedPreferences sp =
                    ctx.getSharedPreferences(PREFS, 0);
            String raw = sp.getString(KEY_RECENT, "");
            if (raw == null || raw.isEmpty()) {
                return new int[0];
            }
            String[] parts = raw.split(",");
            int[] out = new int[Math.min(parts.length, MAX_RECENT)];
            int n = 0;
            for (String part : parts) {
                if (n >= out.length) {
                    break;
                }
                try {
                    out[n++] = 0xFF000000
                            | (int) Long.parseLong(part.trim(), 16);
                } catch (NumberFormatException ignored) {
                }
            }
            return out.length == n ? out : java.util.Arrays.copyOf(out, n);
        } catch (Throwable t) {
            return new int[0];
        }
    }

    private static void rememberRecent(Context ctx, int color) {
        try {
            android.content.SharedPreferences sp =
                    ctx.getSharedPreferences(PREFS, 0);
            java.util.List<Integer> list = new java.util.ArrayList<>();
            list.add(color & 0xFFFFFF);
            for (int c : loadRecent(ctx)) {
                int v = c & 0xFFFFFF;
                if (v != (color & 0xFFFFFF) && list.size() < MAX_RECENT) {
                    list.add(v);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(String.format("%06X", list.get(i)));
            }
            sp.edit().putString(KEY_RECENT, sb.toString()).apply();
        } catch (Throwable ignored) {
        }
    }
}
