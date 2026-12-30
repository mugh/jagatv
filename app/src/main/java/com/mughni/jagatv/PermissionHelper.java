package com.mughni.jagatv;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;
import android.widget.Toast;

import java.util.List;

/** Permission checks and settings intents, with OEM-safe fallbacks and a parent grace window. */
public final class PermissionHelper {
    private PermissionHelper() {}

    private static final String STUB_PACKAGE_PART = "frameworkpackagestubs";

    public static ComponentName adminComponent(Context ctx) {
        return new ComponentName(ctx.getPackageName(), GuardDeviceAdminReceiver.class.getName());
    }

    public static boolean hasUsageAccess(Context ctx) {
        try {
            android.app.AppOpsManager ops = (android.app.AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            if (ops == null) return false;
            int mode;
            if (Build.VERSION.SDK_INT >= 29) {
                mode = ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(), ctx.getPackageName());
            } else {
                mode = ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(), ctx.getPackageName());
            }
            if (mode == android.app.AppOpsManager.MODE_DEFAULT) {
                return ctx.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS)
                        == PackageManager.PERMISSION_GRANTED;
            }
            return mode == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean hasOverlay(Context ctx) {
        return Settings.canDrawOverlays(ctx);
    }

    public static boolean isAccessibilityEnabled(Context ctx) {
        try {
            AccessibilityManager am = (AccessibilityManager) ctx.getSystemService(Context.ACCESSIBILITY_SERVICE);
            if (am != null) {
                List<AccessibilityServiceInfo> enabled = am.getEnabledAccessibilityServiceList(
                        AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
                if (enabled != null) {
                    for (AccessibilityServiceInfo info : enabled) {
                        ResolveInfo ri = info.getResolveInfo();
                        if (ri != null && ri.serviceInfo != null
                                && ctx.getPackageName().equals(ri.serviceInfo.packageName)
                                && ri.serviceInfo.name != null
                                && ri.serviceInfo.name.endsWith("GuardAccessibilityService")) {
                            return true;
                        }
                    }
                }
            }
            String services = Settings.Secure.getString(ctx.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return services != null && services.contains(ctx.getPackageName() + "/")
                    && services.contains("GuardAccessibilityService");
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isAdminActive(Context ctx) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) ctx.getSystemService(Context.DEVICE_POLICY_SERVICE);
            return dpm != null && dpm.isAdminActive(adminComponent(ctx));
        } catch (Exception e) {
            return false;
        }
    }

    /** Returns true if the intent resolves to a real settings screen (not a TV settings stub). */
    private static boolean resolvesToRealActivity(Context ctx, Intent intent) {
        try {
            PackageManager pm = ctx.getPackageManager();
            ResolveInfo ri = pm.resolveActivity(intent, 0);
            if (ri == null || ri.activityInfo == null) return false;
            String pkg = ri.activityInfo.packageName;
            return pkg != null && !pkg.contains(STUB_PACKAGE_PART);
        } catch (Exception e) {
            return false;
        }
    }

    private static void launch(Context ctx, Intent intent, String errorMessage) {
        try {
            // Parent is already PIN-authenticated in JagaTV. Allow Settings for THIS visit only;
            // GuardService clears the session as soon as Settings is left (Home/app switch/screen off).
            GuardRuntime.allowSettingsSession();
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
        } catch (Exception e) {
            GuardRuntime.clearSettingsSession();
            Toast.makeText(ctx.getApplicationContext(), errorMessage, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Many Android TV OEMs do not expose the same settings screens as phones: an intent either
     * resolves to nothing or to a framework "settings stub" that immediately closes. In that case
     * open the main TV Settings app (with a grace window) and explain what happened via Toast.
     */
    private static void openOrFallback(Context ctx, Intent specific, String fallbackMessage) {
        if (specific != null && resolvesToRealActivity(ctx, specific)) {
            launch(ctx, specific, "Tidak bisa membuka pengaturan tersebut");
            return;
        }
        Toast.makeText(ctx.getApplicationContext(), fallbackMessage, Toast.LENGTH_LONG).show();
        launch(ctx, new Intent(Settings.ACTION_SETTINGS), "Tidak bisa membuka Pengaturan TV");
    }

    public static void openUsageSettings(Context ctx) {
        Intent pkgIntent = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,
                Uri.parse("package:" + ctx.getPackageName()));
        if (resolvesToRealActivity(ctx, pkgIntent)) {
            launch(ctx, pkgIntent, "Tidak bisa membuka pengaturan akses penggunaan");
            return;
        }
        Intent plain = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
        openOrFallback(ctx, plain,
                "Membuka daftar Akses penggunaan. Jika JagaTV belum muncul, gunakan script ADB.");
    }

    public static void openOverlaySettings(Context ctx) {
        Intent pkgIntent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + ctx.getPackageName()));
        if (resolvesToRealActivity(ctx, pkgIntent)) {
            launch(ctx, pkgIntent, "Tidak bisa membuka pengaturan tampil di atas aplikasi lain");
            return;
        }
        Intent plain = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
        openOrFallback(ctx, plain,
                "Membuka daftar 'Tampilkan di atas aplikasi lain'. Cari JagaTV di daftar tersebut.");
    }

    public static void openAccessibilitySettings(Context ctx) {
        openOrFallback(ctx, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                "TV ini tidak menyediakan layar Aksesibilitas langsung. Membuka Pengaturan utama; jika tidak ada, aktifkan lewat script ADB.");
    }

    public static void openAdminSettings(Context ctx) {
        Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent(ctx));
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Dipakai JagaTV untuk menidurkan TV otomatis saat mode malam idle.");
        openOrFallback(ctx, intent,
                "Layar Admin Perangkat tidak tersedia di TV ini (opsional). Tidur otomatis tetap berjalan lewat Aksesibilitas.");
    }

    public static void openHome(Context ctx) {
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_HOME);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
        } catch (Exception ignored) {
        }
    }
}
