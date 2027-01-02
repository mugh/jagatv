package com.mughni.jagatv;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Local, single-process settings and daily usage store. */
public final class GuardPrefs {
    private static final String FILE = "guard";
    private static GuardPrefs instance;

    private static final String K_PIN_HASH = "pin_hash";
    private static final String K_PIN_SALT = "pin_salt";
    private static final String K_ENABLED = "enabled";
    private static final String K_BUDGET = "daily_budget_min";
    private static final String K_QUOTA_ENABLED = "quota_enabled";
    private static final String K_SCHED_ENABLED = "schedule_enabled";
    private static final String K_WD_START = "weekday_start";
    private static final String K_WD_END = "weekday_end";
    private static final String K_WE_START = "weekend_start";
    private static final String K_WE_END = "weekend_end";
    private static final String K_LIMITED = "limited_packages";
    private static final String K_LIMIT_PREFIX = "limit_min_";
    private static final String K_USAGE_DATE = "usage_date";
    private static final String K_USAGE_JSON = "usage_json";
    private static final String K_EXTRA_TODAY = "extra_today_sec";
    /** Wall-clock override for the GLOBAL rules only (schedule + total TV quota). Never bypasses per-app limits. */
    private static final String K_GLOBAL_OVERRIDE = "global_override_until";
    private static final String APP_EXTRA_PREFIX = "app_extra_sec_";
    private static final String APP_FREE_PREFIX = "app_free_until_";
    private static final String K_WARN5 = "warned_5";
    private static final String K_WARN1 = "warned_1";
    private static final String K_NIGHT_ENABLED = "night_enabled";
    private static final String K_NIGHT_START = "night_start";
    private static final String K_NIGHT_END = "night_end";
    private static final String K_VOLUME_CAP = "night_volume_cap";
    private static final String K_DIM = "night_dim";
    private static final String K_IDLE_MIN = "night_idle_min";
    private static final String K_BLOCKER_MUTED = "blocker_muted";
    private static final String K_BLOCKER_SAVED_VOL = "blocker_saved_vol";

    private final SharedPreferences sp;
    private final Map<String, Long> usage = new HashMap<>();

    public static synchronized GuardPrefs get(Context context) {
        if (instance == null) {
            instance = new GuardPrefs(context.getApplicationContext());
        }
        return instance;
    }

    private GuardPrefs(Context context) {
        sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        loadUsage();
        ensureDay();
        ensureProtectedLimited();
        normalizePerAppRules();
    }

    /**
     * Rollback/normalization: the global schedule & quota apply to the WHOLE TV, so the old
     * per-app "limited" defaults are not needed. Keep only apps that have an explicit per-app
     * limit (plus the always-protected Settings screens).
     */
    private void normalizePerAppRules() {
        Set<String> cur = new HashSet<>(getLimitedPackages());
        Set<String> next = new HashSet<>();
        for (String p : cur) {
            if (AppCatalog.isProtectedPackage(p) || getAppLimitMin(p) > 0) next.add(p);
        }
        next.add(AppCatalog.SETTINGS_TV);
        next.add(AppCatalog.SETTINGS_PHONE);
        if (!next.equals(cur)) sp.edit().putStringSet(K_LIMITED, next).apply();
    }

    /** The Android TV settings pages are always in the restricted set while the guard is active. */
    private void ensureProtectedLimited() {
        Set<String> next = new HashSet<>(getLimitedPackages());
        boolean changed = next.add(AppCatalog.SETTINGS_TV);
        changed |= next.add(AppCatalog.SETTINGS_PHONE);
        if (changed) sp.edit().putStringSet(K_LIMITED, next).apply();
    }

    public static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    // ---------------------------------------------------------------- PIN

    public boolean hasPin() {
        return sp.contains(K_PIN_HASH) && sp.contains(K_PIN_SALT);
    }

    public void setPin(String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP);
        sp.edit()
                .putString(K_PIN_SALT, saltB64)
                .putString(K_PIN_HASH, hashPin(saltB64, pin))
                .apply();
    }

    public boolean checkPin(String pin) {
        if (!hasPin() || pin == null) return false;
        String expected = sp.getString(K_PIN_HASH, "");
        String actual = hashPin(sp.getString(K_PIN_SALT, ""), pin);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    private static String hashPin(String saltB64, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(saltB64.getBytes(StandardCharsets.UTF_8));
            byte[] out = md.digest(pin.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(out, Base64.NO_WRAP);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // -------------------------------------------------------------- master

    public boolean isEnabled() { return sp.getBoolean(K_ENABLED, false); }
    public void setEnabled(boolean value) { sp.edit().putBoolean(K_ENABLED, value).apply(); }

    public boolean isQuotaEnabled() { return sp.getBoolean(K_QUOTA_ENABLED, true); }
    public void setQuotaEnabled(boolean value) { sp.edit().putBoolean(K_QUOTA_ENABLED, value).apply(); }

    public int getDailyBudgetMin() { return sp.getInt(K_BUDGET, 120); }
    public void setDailyBudgetMin(int minutes) { sp.edit().putInt(K_BUDGET, Math.max(15, Math.min(720, minutes))).apply(); }

    // ------------------------------------------------------------ schedule

    public boolean isScheduleEnabled() { return sp.getBoolean(K_SCHED_ENABLED, true); }
    public void setScheduleEnabled(boolean value) { sp.edit().putBoolean(K_SCHED_ENABLED, value).apply(); }

    public int getWeekdayStart() { return sp.getInt(K_WD_START, 15 * 60); }
    public void setWeekdayStart(int minute) { sp.edit().putInt(K_WD_START, Policy.clampMinute(minute)).apply(); }

    public int getWeekdayEnd() { return sp.getInt(K_WD_END, 21 * 60); }
    public void setWeekdayEnd(int minute) { sp.edit().putInt(K_WD_END, Policy.clampMinute(minute)).apply(); }

    public int getWeekendStart() { return sp.getInt(K_WE_START, 7 * 60); }
    public void setWeekendStart(int minute) { sp.edit().putInt(K_WE_START, Policy.clampMinute(minute)).apply(); }

    public int getWeekendEnd() { return sp.getInt(K_WE_END, 21 * 60); }
    public void setWeekendEnd(int minute) { sp.edit().putInt(K_WE_END, Policy.clampMinute(minute)).apply(); }

    // ------------------------------------------------------------ app rules

    public boolean isLimited(String pkg) {
        if (pkg == null) return false;
        Set<String> set = sp.getStringSet(K_LIMITED, null);
        return set != null && set.contains(pkg);
    }

    public void setLimited(String pkg, boolean limited) {
        if (!limited && AppCatalog.isProtectedPackage(pkg)) return; // Settings stay locked
        Set<String> next = new HashSet<>(getLimitedPackages());
        if (limited) next.add(pkg); else next.remove(pkg);
        sp.edit().putStringSet(K_LIMITED, next).apply();
    }

    public Set<String> getLimitedPackages() {
        Set<String> set = sp.getStringSet(K_LIMITED, null);
        return set == null ? new HashSet<>() : new HashSet<>(set);
    }

    public int getAppLimitMin(String pkg) {
        return sp.getInt(K_LIMIT_PREFIX + pkg, 0);
    }

    public void setAppLimitMin(String pkg, int minutes) {
        sp.edit().putInt(K_LIMIT_PREFIX + pkg, Math.max(0, Math.min(720, minutes))).apply();
    }

    // --------------------------------------------------------------- usage

    public synchronized void ensureDay() {
        String today = todayKey();
        if (!today.equals(sp.getString(K_USAGE_DATE, null))) {
            usage.clear();
            android.content.SharedPreferences.Editor ed = sp.edit()
                    .putString(K_USAGE_DATE, today)
                    .putString(K_USAGE_JSON, "{}")
                    .putLong(K_EXTRA_TODAY, 0)
                    .putLong(K_GLOBAL_OVERRIDE, 0)
                    .putBoolean(K_WARN5, false)
                    .putBoolean(K_WARN1, false);
            // Per-app bonuses/free passes are for one day only.
            for (String key : new HashSet<>(sp.getAll().keySet())) {
                if (key.startsWith(APP_EXTRA_PREFIX) || key.startsWith(APP_FREE_PREFIX)) ed.remove(key);
            }
            ed.apply();
        }
    }

    private synchronized void loadUsage() {
        usage.clear();
        String raw = sp.getString(K_USAGE_JSON, "{}");
        try {
            JSONObject obj = new JSONObject(raw);
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String key = it.next();
                usage.put(key, obj.optLong(key, 0));
            }
        } catch (Exception ignored) {
            usage.clear();
        }
    }

    public synchronized void addUsage(String pkg, long seconds) {
        if (pkg == null || seconds <= 0) return;
        usage.put(pkg, usage.getOrDefault(pkg, 0L) + seconds);
    }

    public synchronized long getUsage(String pkg) {
        return pkg == null ? 0 : usage.getOrDefault(pkg, 0L);
    }

    /** Whole-TV screen time today: sum of every counted foreground app, not just per-app rules. */
    public synchronized long getTotalUsage() {
        long total = 0;
        for (Map.Entry<String, Long> e : usage.entrySet()) {
            if (AppCatalog.isProtectedPackage(e.getKey())) continue; // parent time in Settings is not child screen time
            total += e.getValue();
        }
        return total;
    }

    public synchronized void flushUsage() {
        try {
            JSONObject obj = new JSONObject();
            for (Map.Entry<String, Long> e : usage.entrySet()) obj.put(e.getKey(), e.getValue());
            sp.edit().putString(K_USAGE_JSON, obj.toString()).putString(K_USAGE_DATE, todayKey()).apply();
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------ global TV quota

    public long getExtraTodaySec() { return sp.getLong(K_EXTRA_TODAY, 0); }
    public void addExtraTodaySec(long seconds) { sp.edit().putLong(K_EXTRA_TODAY, getExtraTodaySec() + seconds).apply(); }

    public long getGlobalOverrideUntil() { return sp.getLong(K_GLOBAL_OVERRIDE, 0); }
    public void setGlobalOverrideUntil(long epochMs) { sp.edit().putLong(K_GLOBAL_OVERRIDE, epochMs).apply(); }

    // ------------------------------------------------------ per-app quotas

    public long getAppExtraTodaySec(String pkg) { return pkg == null ? 0 : sp.getLong(APP_EXTRA_PREFIX + pkg, 0); }
    public void addAppExtraTodaySec(String pkg, long seconds) {
        if (pkg == null) return;
        sp.edit().putLong(APP_EXTRA_PREFIX + pkg, getAppExtraTodaySec(pkg) + seconds).apply();
    }

    public long getAppFreeUntil(String pkg) { return pkg == null ? 0 : sp.getLong(APP_FREE_PREFIX + pkg, 0); }
    public void setAppFreeUntil(String pkg, long epochMs) {
        if (pkg == null) return;
        sp.edit().putLong(APP_FREE_PREFIX + pkg, epochMs).apply();
    }

    public boolean hasWarned(String key) { return sp.getBoolean(key, false); }
    public void markWarned(String key) { sp.edit().putBoolean(key, true).apply(); }
    public static String warn5Key() { return K_WARN5; }
    public static String warn1Key() { return K_WARN1; }

    // ---------------------------------------------------------- night mode

    public boolean isNightEnabled() { return sp.getBoolean(K_NIGHT_ENABLED, true); }
    public void setNightEnabled(boolean value) { sp.edit().putBoolean(K_NIGHT_ENABLED, value).apply(); }

    public int getNightStart() { return sp.getInt(K_NIGHT_START, 21 * 60); }
    public void setNightStart(int minute) { sp.edit().putInt(K_NIGHT_START, Policy.clampMinute(minute)).apply(); }

    public int getNightEnd() { return sp.getInt(K_NIGHT_END, 6 * 60); }
    public void setNightEnd(int minute) { sp.edit().putInt(K_NIGHT_END, Policy.clampMinute(minute)).apply(); }

    public int getVolumeCap() { return sp.getInt(K_VOLUME_CAP, 30); }
    public void setVolumeCap(int percent) { sp.edit().putInt(K_VOLUME_CAP, Math.max(0, Math.min(100, percent))).apply(); }

    public int getDimPercent() { return sp.getInt(K_DIM, 35); }
    public void setDimPercent(int percent) { sp.edit().putInt(K_DIM, Math.max(0, Math.min(70, percent))).apply(); }

    public int getIdleMin() { return sp.getInt(K_IDLE_MIN, 15); }
    public void setIdleMin(int minutes) { sp.edit().putInt(K_IDLE_MIN, Math.max(0, Math.min(120, minutes))).apply(); }

    // Survives a process kill while the blocker overlay had muted the media stream.
    public boolean isBlockerMuted() { return sp.getBoolean(K_BLOCKER_MUTED, false); }
    public int getBlockerSavedVolume() { return sp.getInt(K_BLOCKER_SAVED_VOL, -1); }
    public void setBlockerMuteState(boolean muted, int savedVolume) {
        sp.edit().putBoolean(K_BLOCKER_MUTED, muted).putInt(K_BLOCKER_SAVED_VOL, savedVolume).apply();
    }
}
