package com.hbmod.liquidglass;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AboutSheet {

    private AboutSheet() {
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

            buildContent(act, content, p, den, dlg);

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
            HeyBoxLiquidGlassModule.logErr("about sheet failed", t);
        }
    }

    private static void buildContent(final Activity act,
                                     final LinearLayout content,
                                     final SettingsDialog.Palette p,
                                     final float den, final Dialog dlg) {
        final String version = ModuleInfo.versionName(act);
        final int code = ModuleInfo.versionCode(act);

        content.addView(SettingsDialog.sectionLabel(act, "关于", p, den));
        LinearLayout appCard = SettingsDialog.card(act, p, den);
        appCard.addView(valueRow(act, "小黑盒液态玻璃",
                "HeyBox-LiquidGlass", p, den));
        appCard.addView(SettingsDialog.divider(act, p, den));
        appCard.addView(kvRow(act, "版本",
                "v" + version + " (" + code + ")", p, den));
        appCard.addView(SettingsDialog.divider(act, p, den));
        appCard.addView(kvRow(act, "作者", ModuleInfo.AUTHOR, p, den));
        appCard.addView(SettingsDialog.divider(act, p, den));
        appCard.addView(kvRow(act, "开源协议", "MIT", p, den));
        content.addView(appCard);

        content.addView(SettingsDialog.sectionLabel(act, "渲染组件", p, den));
        LinearLayout renderCard = SettingsDialog.card(act, p, den);
        renderCard.addView(kvRow(act, "玻璃渲染器",
                ModuleInfo.RENDERER_NAME, p, den));
        renderCard.addView(SettingsDialog.divider(act, p, den));
        renderCard.addView(kvRow(act, "渲染版本",
                ModuleInfo.RENDERER_REV, p, den));
        content.addView(renderCard);

        content.addView(SettingsDialog.sectionLabel(act, "更新", p, den));
        LinearLayout updateCard = SettingsDialog.card(act, p, den);
        final TextView updateBtn = new TextView(act);
        updateBtn.setText("检查更新");
        updateBtn.setTextSize(15f);
        updateBtn.setTextColor(p.accent);
        updateBtn.setGravity(Gravity.CENTER);
        updateBtn.setPadding(SettingsDialog.dp(den, 16),
                SettingsDialog.dp(den, 14), SettingsDialog.dp(den, 16),
                SettingsDialog.dp(den, 14));
        updateCard.addView(updateBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        updateCard.addView(SettingsDialog.divider(act, p, den));
        final TextView status = new TextView(act);
        status.setText("当前版本 v" + version + " (" + code + ")");
        status.setTextSize(12f);
        status.setTextColor(p.textSecondary);
        status.setGravity(Gravity.CENTER);
        status.setPadding(SettingsDialog.dp(den, 16),
                SettingsDialog.dp(den, 12), SettingsDialog.dp(den, 16),
                SettingsDialog.dp(den, 12));
        updateCard.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final View updateDivider = SettingsDialog.divider(act, p, den);
        final TextView download = new TextView(act);
        download.setText("前往 GitHub 下载");
        download.setTextSize(15f);
        download.setTextColor(p.accent);
        download.setGravity(Gravity.CENTER);
        download.setPadding(SettingsDialog.dp(den, 16),
                SettingsDialog.dp(den, 14), SettingsDialog.dp(den, 16),
                SettingsDialog.dp(den, 14));
        download.setVisibility(View.GONE);
        updateDivider.setVisibility(View.GONE);
        updateCard.addView(updateDivider);
        updateCard.addView(download, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(updateCard);

        updateBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                updateBtn.setEnabled(false);
                status.setText("正在检查更新…");
                download.setVisibility(View.GONE);
                updateDivider.setVisibility(View.GONE);
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final ReleaseInfo info = fetchLatest();
                        act.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    if (!dlg.isShowing()) {
                                        return;
                                    }
                                    updateBtn.setEnabled(true);
                                    if (info == null || info.version.isEmpty()) {
                                        status.setText("检查更新失败，请检查网络后重试");
                                        return;
                                    }
                                    if (ModuleInfo.compareVersions(
                                            info.version, version) > 0) {
                                        status.setText("发现新版本 v"
                                                + info.version);
                                        download.setVisibility(View.VISIBLE);
                                        updateDivider.setVisibility(View.VISIBLE);
                                        download.setOnClickListener(
                                                new View.OnClickListener() {
                                                    @Override
                                                    public void onClick(View v2) {
                                                        openUrl(act, info.url);
                                                    }
                                                });
                                    } else {
                                        status.setText("已是最新版本（v"
                                                + version + "）");
                                    }
                                } catch (Throwable ignored) {
                                }
                            }
                        });
                    }
                }).start();
            }
        });

        LinearLayout repoCard = SettingsDialog.card(act, p, den);
        repoCard.addView(linkRow(act, "GitHub 仓库",
                ModuleInfo.REPO_OWNER + "/" + ModuleInfo.REPO_NAME, p, den,
                ModuleInfo.REPO_URL));
        content.addView(repoCard);
    }

    private static View valueRow(Context ctx, String title, String subtitle,
                                 SettingsDialog.Palette p, float den) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(SettingsDialog.dp(den, 16), SettingsDialog.dp(den, 14),
                SettingsDialog.dp(den, 16), SettingsDialog.dp(den, 14));
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextSize(17f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(p.textPrimary);
        row.addView(t);
        TextView s = new TextView(ctx);
        s.setText(subtitle);
        s.setTextSize(12f);
        s.setTextColor(p.textSecondary);
        s.setPadding(0, SettingsDialog.dp(den, 4), 0, 0);
        row.addView(s);
        return row;
    }

    private static View kvRow(Context ctx, String key, String value,
                              SettingsDialog.Palette p, float den) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(SettingsDialog.dp(den, 16), SettingsDialog.dp(den, 14),
                SettingsDialog.dp(den, 16), SettingsDialog.dp(den, 14));
        TextView k = new TextView(ctx);
        k.setText(key);
        k.setTextSize(15f);
        k.setTextColor(p.textPrimary);
        row.addView(k, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = new TextView(ctx);
        v.setText(value);
        v.setTextSize(13f);
        v.setTextColor(p.textSecondary);
        row.addView(v);
        return row;
    }

    private static View linkRow(final Context ctx, String title,
                                String subtitle, SettingsDialog.Palette p,
                                float den, final String url) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(SettingsDialog.dp(den, 16), SettingsDialog.dp(den, 14),
                SettingsDialog.dp(den, 12), SettingsDialog.dp(den, 14));
        row.setBackground(SettingsDialog.clickable(p, SettingsDialog.dp(den, 12),
                p.card));
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextSize(15f);
        t.setTextColor(p.textPrimary);
        texts.addView(t);
        TextView s = new TextView(ctx);
        s.setText(subtitle);
        s.setTextSize(12f);
        s.setTextColor(p.textSecondary);
        s.setPadding(0, SettingsDialog.dp(den, 3), 0, 0);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView chevron = new TextView(ctx);
        chevron.setText("›");
        chevron.setTextSize(18f);
        chevron.setTextColor(p.textSecondary);
        chevron.setPadding(SettingsDialog.dp(den, 8), 0, 0, 0);
        row.addView(chevron);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl(ctx, url);
            }
        });
        return row;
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
        title.setText("关于");
        title.setTextSize(17f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(p.textPrimary);
        head.addView(title, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return head;
    }

    private static void openUrl(Context ctx, String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            if (!(ctx instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            ctx.startActivity(intent);
        } catch (Throwable t) {
            HeyBoxLiquidGlassModule.logErr("open url failed", t);
        }
    }

    private static final class ReleaseInfo {
        final String version;
        final String url;

        ReleaseInfo(String version, String url) {
            this.version = version;
            this.url = url;
        }
    }

    private static ReleaseInfo fetchLatest() {
        String api = "https://api.github.com/repos/" + ModuleInfo.REPO_OWNER
                + "/" + ModuleInfo.REPO_NAME + "/releases/latest";
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(api).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "HeyBoxLiquidGlass");
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            int code = conn.getResponseCode();
            if (code == 200) {
                String body = readAll(conn.getInputStream());
                String tag = match(body, "\"tag_name\"\\s*:\\s*\"([^\"]+)\"");
                String html = match(body, "\"html_url\"\\s*:\\s*\"([^\"]+)\"");
                if (tag != null && !tag.isEmpty()) {
                    if (html == null || html.isEmpty()) {
                        html = ModuleInfo.REPO_URL + "/releases/latest";
                    }
                    return new ReleaseInfo(ModuleInfo.stripTag(tag), html);
                }
            }
            conn.disconnect();
        } catch (Throwable ignored) {
        }
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(
                    ModuleInfo.REPO_URL + "/releases/latest").openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "HeyBoxLiquidGlass");
            int code = conn.getResponseCode();
            String finalUrl = conn.getURL().toString();
            conn.disconnect();
            int idx = finalUrl.indexOf("/tag/");
            if (code == 200 && idx >= 0) {
                String tag = finalUrl.substring(idx + 5);
                int q = tag.indexOf('?');
                if (q >= 0) {
                    tag = tag.substring(0, q);
                }
                try {
                    tag = Uri.decode(tag);
                } catch (Throwable ignored) {
                }
                return new ReleaseInfo(ModuleInfo.stripTag(tag), finalUrl);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String match(String text, String regex) {
        try {
            Matcher m = Pattern.compile(regex).matcher(text);
            return m.find() ? m.group(1) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String readAll(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        try {
            char[] buf = new char[2048];
            int n;
            while ((n = br.read(buf)) > 0 && sb.length() < 65536) {
                sb.append(buf, 0, n);
            }
        } finally {
            br.close();
        }
        return sb.toString();
    }
}
