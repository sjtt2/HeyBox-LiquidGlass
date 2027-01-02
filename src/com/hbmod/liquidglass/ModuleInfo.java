package com.hbmod.liquidglass;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;

final class ModuleInfo {

    static final String VERSION_NAME = "1.6.0-alpha14";
    static final int VERSION_CODE = 24;
    static final String AUTHOR = "sjtt2";
    static final String REPO_OWNER = "sjtt2";
    static final String REPO_NAME = "HeyBox-LiquidGlass";
    static final String REPO_URL = "https://github.com/" + REPO_OWNER + "/" + REPO_NAME;
    static final String RENDERER_NAME = "QWEA0/Liquid-Glass-Android";
    static final String RENDERER_REV = "main 0900663";

    private ModuleInfo() {
    }

    static long moduleInstallToken(Context ctx) {
        try {
            ApplicationInfo ai = HeyBoxLiquidGlassModule.moduleApplicationInfo();
            if (ai != null && ai.packageName != null && ctx != null) {
                PackageInfo pi = ctx.getPackageManager()
                        .getPackageInfo(ai.packageName, 0);
                if (pi != null && pi.firstInstallTime > 0L) {
                    return pi.firstInstallTime;
                }
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    static String versionName(Context ctx) {
        try {
            ApplicationInfo ai = HeyBoxLiquidGlassModule.moduleApplicationInfo();
            if (ai != null && ai.packageName != null && ctx != null) {
                PackageInfo pi = ctx.getPackageManager()
                        .getPackageInfo(ai.packageName, 0);
                if (pi != null && pi.versionName != null
                        && !pi.versionName.isEmpty()) {
                    return pi.versionName;
                }
            }
        } catch (Throwable ignored) {
        }
        return VERSION_NAME;
    }

    static int versionCode(Context ctx) {
        try {
            ApplicationInfo ai = HeyBoxLiquidGlassModule.moduleApplicationInfo();
            if (ai != null && ai.packageName != null && ctx != null) {
                PackageInfo pi = ctx.getPackageManager()
                        .getPackageInfo(ai.packageName, 0);
                if (pi != null) {
                    return (int) (pi.getLongVersionCode() & 0x7FFFFFFFL);
                }
            }
        } catch (Throwable ignored) {
        }
        return VERSION_CODE;
    }

    static int compareVersions(String a, String b) {
        if (a == null) {
            a = "";
        }
        if (b == null) {
            b = "";
        }
        a = stripTag(a);
        b = stripTag(b);
        String coreA = a;
        String coreB = b;
        String preA = "";
        String preB = "";
        int da = a.indexOf('-');
        int db = b.indexOf('-');
        if (da >= 0) {
            coreA = a.substring(0, da);
            preA = a.substring(da + 1);
        }
        if (db >= 0) {
            coreB = b.substring(0, db);
            preB = b.substring(db + 1);
        }
        String[] pa = coreA.split("\\.");
        String[] pb = coreB.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? parseIntSafe(pa[i]) : 0;
            int vb = i < pb.length ? parseIntSafe(pb[i]) : 0;
            if (va != vb) {
                return va < vb ? -1 : 1;
            }
        }
        if (preA.isEmpty() && preB.isEmpty()) {
            return 0;
        }
        if (preA.isEmpty()) {
            return 1;
        }
        if (preB.isEmpty()) {
            return -1;
        }
        int c = preA.compareToIgnoreCase(preB);
        return c == 0 ? 0 : (c < 0 ? -1 : 1);
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    static String stripTag(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1);
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d+(?:\\.\\d+)+(?:-[0-9A-Za-z.]+)?)")
                .matcher(s);
        if (m.find()) {
            return m.group(1);
        }
        return s;
    }
}
