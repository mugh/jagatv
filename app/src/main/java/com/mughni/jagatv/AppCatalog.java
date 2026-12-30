package com.mughni.jagatv;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Finds TV-launchable apps and defines sensible first-run defaults. */
public final class AppCatalog {
    private AppCatalog() {}

    public static final class AppInfo {
        public final String pkg;
        public final String label;
        public AppInfo(String pkg, String label) { this.pkg = pkg; this.label = label; }
    }

    public static final String SETTINGS_TV = "com.android.tv.settings";
    public static final String SETTINGS_PHONE = "com.android.settings";


    /** Settings screens are always locked while protection is active, so they cannot be unchecked. */
    public static boolean isProtectedPackage(String pkg) {
        return SETTINGS_TV.equals(pkg) || SETTINGS_PHONE.equals(pkg);
    }

    private static final Set<String> DEFAULT_LIMITED = new HashSet<>(Arrays.asList(
            "com.google.android.youtube.tv",
            "com.google.android.youtube.tvmusic",
            "com.google.android.videos",
            "com.netflix.ninja",
            "com.disney.disneyplus",
            "com.vidio.android.tv",
            "id.visionplus.android.atv",
            "com.crunchyroll.crunchyroid",
            "com.dailymotion.dailymotion",
            "com.amazon.amazonvideo.livingroom",
            "com.teamsmart.videomanager.tv",
            "com.player.zaltv",
            "com.boostvision.player.iptv",
            "de.herber_edevelopment.m3uiptv",
            "com.rblive.app",
            "com.mitv.tvhome.mitvplus",
            "com.mitv.tvhome.michannel",
            "com.internet.tvbrowser",
            "com.phlox.tvwebbrowser",
            "cm.aptoidetv.pt",
            "com.android.tv.settings",
            "com.android.settings"
    ));

    public static boolean isDefaultLimited(String pkg) {
        return DEFAULT_LIMITED.contains(pkg);
    }

    public static List<AppInfo> getApps(Context context) {
        PackageManager pm = context.getPackageManager();
        Map<String, AppInfo> found = new LinkedHashMap<>();
        collect(pm, found, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), context.getPackageName());
        collect(pm, found, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), context.getPackageName());

        addIfInstalled(pm, found, SETTINGS_TV, "Pengaturan Android TV");
        addIfInstalled(pm, found, SETTINGS_PHONE, "Pengaturan Android");

        List<AppInfo> list = new ArrayList<>(found.values());
        final Collator collator = Collator.getInstance(new Locale("id", "ID"));
        Collections.sort(list, (a, b) -> collator.compare(a.label, b.label));
        return list;
    }

    private static void collect(PackageManager pm, Map<String, AppInfo> found, Intent intent, String selfPkg) {
        try {
            List<ResolveInfo> results = pm.queryIntentActivities(intent, 0);
            for (ResolveInfo ri : results) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg == null || pkg.equals(selfPkg) || found.containsKey(pkg)) continue;
                CharSequence label = ri.loadLabel(pm);
                found.put(pkg, new AppInfo(pkg, label == null ? pkg : label.toString().trim()));
            }
        } catch (Exception ignored) {
        }
    }

    private static void addIfInstalled(PackageManager pm, Map<String, AppInfo> found, String pkg, String label) {
        if (found.containsKey(pkg)) return;
        try {
            pm.getPackageInfo(pkg, 0);
            found.put(pkg, new AppInfo(pkg, label));
        } catch (PackageManager.NameNotFoundException ignored) {
        }
    }

    public static String labelFor(Context context, String pkg) {
        if (pkg == null) return "-";
        if (SETTINGS_TV.equals(pkg)) return "Pengaturan Android TV";
        if (SETTINGS_PHONE.equals(pkg)) return "Pengaturan Android";
        try {
            PackageManager pm = context.getPackageManager();
            CharSequence label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            return label == null ? pkg : label.toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    /** Packages that must never replace the real foreground app (system overlays, IME, ourselves). */
    public static boolean isNonAppWindow(Context context, String pkg) {
        if (pkg == null) return true;
        if (pkg.equals("android") || pkg.equals("com.android.systemui")) return true;
        String lower = pkg.toLowerCase(Locale.US);
        return lower.contains("inputmethod") || lower.contains("keyboard") || lower.contains("ime");
    }
}
