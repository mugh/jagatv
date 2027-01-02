package com.mughni.jagatv;

import android.accessibilityservice.AccessibilityService;
import android.app.admin.DevicePolicyManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Toast;

import java.util.Calendar;

/** Foreground policy engine: counts usage, blocks apps, applies night mode and idle sleep. */
public class GuardService extends Service implements BlockerOverlay.Listener {
    private static final String TAG = "JagaTV";
    private static final String CHANNEL_ID = "jagatv_guard";
    private static final int NOTIFICATION_ID = 1001;

    public static final String ACTION_PREVIEW = "com.mughni.jagatv.action.PREVIEW";
    public static final String ACTION_SLEEP_NOW = "com.mughni.jagatv.action.SLEEP_NOW";

    private static final long TICK_MS = 1000L;
    private static final long PREVIEW_MS = 10_000L;

    private Handler handler;
    private GuardPrefs prefs;
    private PowerManager pm;
    private AudioManager am;
    private WindowManager wm;
    private UsageStatsManager usm;
    private BlockerOverlay blocker;

    private View dimView;
    private WindowManager.LayoutParams dimLp;
    private boolean dimAttached;

    private long lastUsageFlush;
    private long lastFallbackQuery;
    private String fallbackPkg;
    private String lastForegroundPkg;

    private boolean previewWasActive;
    private int previewPrevVolume = -1;

    private boolean nightWasActive;
    private long nightActiveSince;
    private long audioInactiveSince;
    private long lastSleepAttempt;

    private boolean registered;
    private String loggedDecision;
    private boolean blockerMuted;
    private int volumeBeforeBlockerMute = -1;

    public static void start(Context context) {
        Intent i = new Intent(context, GuardService.class);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i);
        else context.startService(i);
    }

    public static void startAction(Context context, String action) {
        Intent i = new Intent(context, GuardService.class);
        i.setAction(action);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i);
        else context.startService(i);
    }

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent == null ? null : intent.getAction();
            if (Intent.ACTION_SCREEN_ON.equals(action)) {
                GuardRuntime.screenInteractive = true;
                GuardRuntime.updateInteraction();
                lastFallbackQuery = 0;
                fallbackPkg = null;
                nightWasActive = false;
            } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                GuardRuntime.screenInteractive = false;
                GuardRuntime.foregroundPkg = null;
                GuardRuntime.foregroundAt = 0;
                GuardRuntime.clearSettingsSession();
                if (prefs != null) prefs.flushUsage();
            }
        }
    };

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            try {
                tick();
            } catch (Exception e) {
                Log.w(TAG, "tick failed", e);
            }
            if (handler != null) handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = GuardPrefs.get(this);
        handler = new Handler(Looper.getMainLooper());
        pm = (PowerManager) getSystemService(POWER_SERVICE);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        usm = (UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
        restoreAbandonedMute();
        blocker = new BlockerOverlay(this, this);

        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());

        GuardRuntime.service = this;
        GuardRuntime.lastInteractionElapsed = SystemClock.elapsedRealtime();

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screenReceiver, filter);
        }
        registered = true;
        handler.postDelayed(tickRunnable, 250L);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            String action = intent.getAction();
            if (ACTION_PREVIEW.equals(action)) {
                startPreview();
            } else if (ACTION_SLEEP_NOW.equals(action)) {
                sleepNowFromUi();
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (handler != null) handler.removeCallbacksAndMessages(null);
        if (prefs != null) prefs.flushUsage();
        hideBlocker();
        removeDim();
        if (registered) {
            try {
                unregisterReceiver(screenReceiver);
            } catch (Exception ignored) {
            }
            registered = false;
        }
        if (GuardRuntime.service == this) GuardRuntime.service = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // --------------------------------------------------------- notification

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "JagaTV", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Layanan perlindungan screen time dan mode malam");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) piFlags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, piFlags);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_status)
                .setContentTitle("JagaTV aktif")
                .setContentText("Screen time & mode malam berjalan")
                .setContentIntent(pi)
                .setOngoing(true);
        return b.build();
    }

    private void updateNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            String text = prefs.isEnabled()
                    ? "Perlindungan aktif · sisa " + Fmt.duration(effectiveBudgetSec() - prefs.getTotalUsage())
                    : "Perlindungan sedang dijeda";
            Intent open = new Intent(this, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) piFlags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(this, 0, open, piFlags);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CHANNEL_ID)
                    : new Notification.Builder(this);
            b.setSmallIcon(R.drawable.ic_status)
                    .setContentTitle("JagaTV")
                    .setContentText(text)
                    .setContentIntent(pi)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true);
            nm.notify(NOTIFICATION_ID, b.build());
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------- main tick

    private void tick() {
        prefs.ensureDay();
        long elapsed = SystemClock.elapsedRealtime();
        long nowMs = System.currentTimeMillis();
        boolean interactive = pm.isInteractive();

        if (interactive != GuardRuntime.screenInteractive) {
            GuardRuntime.screenInteractive = interactive;
            if (interactive) {
                GuardRuntime.updateInteraction();
                lastFallbackQuery = 0;
                fallbackPkg = null;
                nightWasActive = false;
            }
        }

        if (!interactive) {
            GuardRuntime.clearSettingsSession();
            hideBlocker();
            removeDim();
            if (previewWasActive && elapsed >= GuardRuntime.previewUntil) endPreview();
            nightWasActive = false;
            GuardRuntime.lastDecisionPkg = null;
            GuardRuntime.lastDecisionBlocked = false;
            GuardRuntime.lastDecisionReason = null;
            GuardRuntime.lastDecisionAtElapsed = elapsed;
            flushPeriodically(elapsed);
            return;
        }

        String pkg = resolveForegroundPkg(elapsed);
        if (pkg != null) lastForegroundPkg = pkg;
        boolean enabled = prefs.isEnabled();
        updateSettingsSession(pkg, elapsed);

        if (enabled) {
            Policy.Decision decision = evaluate(pkg, nowMs);
            logDecision(pkg, decision);
            if (decision.blocked) {
                presentBlock(decision, pkg);
            } else {
                hideBlocker();
                if (isCountedPackage(pkg)) {
                    long prevTotal = prefs.getTotalUsage();
                    prefs.addUsage(pkg, 1);
                    checkWarnings(prevTotal, nowMs);
                }
                GuardRuntime.publishDecision(pkg, decision);
            }
        } else {
            GuardRuntime.clearSettingsSession();
            hideBlocker();
            GuardRuntime.publishDecision(pkg, new Policy.Decision(false, null,
                    Math.max(0, effectiveBudgetSec() - prefs.getTotalUsage()), -1));
        }

        applyNight(elapsed, nowMs, interactive);
        flushPeriodically(elapsed);
    }

    private void flushPeriodically(long elapsed) {
        if (elapsed - lastUsageFlush >= 5000L) {
            lastUsageFlush = elapsed;
            prefs.flushUsage();
            updateNotification();
        }
    }

    private long effectiveBudgetSec() {
        return prefs.getDailyBudgetMin() * 60L + prefs.getExtraTodaySec();
    }

    /**
     * Settings unlock is per visit. A dashboard button arms it right before launching Settings
     * (seen=false); once Settings is foreground it stays unlocked until the user leaves Settings.
     * If Settings never opens, the armed flag expires after 10 seconds.
     */
    private void updateSettingsSession(String pkg, long elapsed) {
        if (!prefs.isEnabled()) {
            GuardRuntime.clearSettingsSession();
            return;
        }
        if (!GuardRuntime.settingsSessionAllowed) return;
        boolean settingsPkg = pkg != null && AppCatalog.isProtectedPackage(pkg);
        if (settingsPkg) {
            GuardRuntime.settingsSessionSeen = true;
        } else if (GuardRuntime.settingsSessionSeen || elapsed - GuardRuntime.settingsSessionRequestedAt > 10_000L) {
            GuardRuntime.clearSettingsSession();
        }
    }

    /** Everything on screen counts toward whole-TV screen time except JagaTV itself, Settings during parent session, and the screensaver. */
    private boolean isCountedPackage(String pkg) {
        if (pkg == null) return false;
        if (pkg.equals(getPackageName())) return false;
        if (AppCatalog.isProtectedPackage(pkg)) return false;
        return !"com.google.android.backdrop".equals(pkg);
    }

    private Policy.Decision evaluate(String pkg, long nowMs) {
        long budget = effectiveBudgetSec();
        long total = prefs.getTotalUsage();
        if (pkg == null) return new Policy.Decision(false, null, Math.max(0, budget - total), -1);
        Calendar cal = Calendar.getInstance();
        boolean within = Policy.isWithinSchedule(cal, prefs.isScheduleEnabled(),
                prefs.getWeekdayStart(), prefs.getWeekdayEnd(),
                prefs.getWeekendStart(), prefs.getWeekendEnd());
        boolean enabled = prefs.isEnabled();
        boolean ownApp = getPackageName().equals(pkg);
        boolean protectedPkg = AppCatalog.isProtectedPackage(pkg);
        int appLimitMin = prefs.getAppLimitMin(pkg);
        boolean appRuleEnabled = prefs.isLimited(pkg) && appLimitMin > 0;
        long appLimitSec = appLimitMin * 60L + prefs.getAppExtraTodaySec(pkg);
        boolean appFreeActive = nowMs < prefs.getAppFreeUntil(pkg);
        boolean globalOverrideActive = nowMs < prefs.getGlobalOverrideUntil();
        return Policy.evaluateScoped(enabled, true, ownApp, protectedPkg, GuardRuntime.settingsSessionAllowed,
                prefs.isScheduleEnabled(), within, prefs.isQuotaEnabled(), total, budget, globalOverrideActive,
                appRuleEnabled, appLimitSec, prefs.getUsage(pkg), appFreeActive);
    }

    /** Fast path from AccessibilityService / UI actions; evaluates without advancing the usage clock. */
    public void onExternalForeground(String pkg) {
        if (pkg == null) pkg = lastForegroundPkg;
        if (pkg == null) return;
        lastForegroundPkg = pkg;
        long nowMs = System.currentTimeMillis();
        prefs.ensureDay();
        if (!pm.isInteractive()) return;
        updateSettingsSession(pkg, SystemClock.elapsedRealtime());
        if (prefs.isEnabled()) {
            Policy.Decision decision = evaluate(pkg, nowMs);
            logDecision(pkg, decision);
            if (decision.blocked) {
                presentBlock(decision, pkg);
            } else {
                hideBlocker();
                GuardRuntime.publishDecision(pkg, decision);
            }
        } else {
            GuardRuntime.clearSettingsSession();
            hideBlocker();
        }
    }

    private void logDecision(String pkg, Policy.Decision d) {
        String sig = pkg + "|" + d.blocked + "|" + d.reason;
        if (!sig.equals(loggedDecision)) {
            loggedDecision = sig;
            Log.i(TAG, "decision pkg=" + pkg + " blocked=" + d.blocked + " reason=" + d.reason);
        }
    }

    private void presentBlock(Policy.Decision decision, String pkg) {
        GuardRuntime.publishDecision(pkg, decision);
        if (!PermissionHelper.hasOverlay(this)) return;
        boolean newlyBlocked = !blocker.isShowing();
        removeDim();
        blocker.show(decision, pkg);
        if (blocker.isShowing()) {
            // The blocked app must not keep playing audio/video behind the opaque overlay.
            if (newlyBlocked) pauseActiveMedia();
            muteForBlocker();
        }
    }

    private void hideBlocker() {
        if (blocker != null) blocker.hide();
        restoreBlockerVolume();
    }

    /** Ask the active media session (YouTube, Netflix, music, etc.) to pause; best effort. */
    private void pauseActiveMedia() {
        try {
            long now = SystemClock.uptimeMillis();
            KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0);
            KeyEvent up = new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0);
            am.dispatchMediaKeyEvent(down);
            am.dispatchMediaKeyEvent(up);
            Log.i(TAG, "blocked app: media pause dispatched");
        } catch (Exception e) {
            Log.w(TAG, "pauseActiveMedia failed", e);
        }
    }

    /** Silence the Android media stream while the blocker is visible (also defeats volume-up attempts). */
    private void muteForBlocker() {
        try {
            if (!blockerMuted) {
                volumeBeforeBlockerMute = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                blockerMuted = true;
                prefs.setBlockerMuteState(true, volumeBeforeBlockerMute);
            }
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != 0) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
            }
        } catch (Exception e) {
            Log.w(TAG, "muteForBlocker failed", e);
        }
    }

    private void restoreBlockerVolume() {
        if (!blockerMuted) return;
        int restore = volumeBeforeBlockerMute;
        blockerMuted = false;
        volumeBeforeBlockerMute = -1;
        prefs.setBlockerMuteState(false, -1);
        if (restore < 0) return;
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int target = restore;
            // Never restore above the night cap when night mode is currently active.
            if (prefs.isEnabled() && prefs.isNightEnabled()
                    && Policy.inWindow(Policy.minuteOfDay(Calendar.getInstance()),
                    prefs.getNightStart(), prefs.getNightEnd())) {
                int cap = (int) Math.floor(max * (prefs.getVolumeCap() / 100.0));
                target = Math.min(target, cap);
            }
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(0, Math.min(target, max)), 0);
        } catch (Exception e) {
            Log.w(TAG, "restoreBlockerVolume failed", e);
        }
    }

    /** If the process was killed while the overlay had muted media, restore the saved volume on restart. */
    private void restoreAbandonedMute() {
        if (!prefs.isBlockerMuted()) return;
        int saved = prefs.getBlockerSavedVolume();
        try {
            if (saved >= 0) {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int target = saved;
                if (prefs.isNightEnabled() && Policy.inWindow(Policy.minuteOfDay(Calendar.getInstance()),
                        prefs.getNightStart(), prefs.getNightEnd())) {
                    int cap = (int) Math.floor(max * (prefs.getVolumeCap() / 100.0));
                    target = Math.min(target, cap);
                }
                am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(0, Math.min(target, max)), 0);
            }
        } catch (Exception e) {
            Log.w(TAG, "restoreAbandonedMute failed", e);
        }
        prefs.setBlockerMuteState(false, -1);
    }

    private void checkWarnings(long prevTotal, long nowMs) {
        if (!prefs.isQuotaEnabled()) return;
        if (nowMs < prefs.getGlobalOverrideUntil()) return;
        Calendar cal = Calendar.getInstance();
        boolean within = Policy.isWithinSchedule(cal, prefs.isScheduleEnabled(),
                prefs.getWeekdayStart(), prefs.getWeekdayEnd(),
                prefs.getWeekendStart(), prefs.getWeekendEnd());
        if (!within) return;
        long budget = effectiveBudgetSec();
        long before = budget - prevTotal;
        long after = budget - (prevTotal + 1);
        if (before > 300 && after <= 300 && !prefs.hasWarned(GuardPrefs.warn5Key())) {
            prefs.markWarned(GuardPrefs.warn5Key());
            Toast.makeText(getApplicationContext(), "Sisa waktu menonton tinggal 5 menit.", Toast.LENGTH_LONG).show();
        }
        if (before > 60 && after <= 60 && !prefs.hasWarned(GuardPrefs.warn1Key())) {
            prefs.markWarned(GuardPrefs.warn1Key());
            Toast.makeText(getApplicationContext(), "Sisa waktu menonton tinggal 1 menit.", Toast.LENGTH_LONG).show();
        }
    }

    // ----------------------------------------------------- foreground lookup

    private String resolveForegroundPkg(long elapsed) {
        String evPkg = GuardRuntime.foregroundPkg;
        if (evPkg != null && elapsed - GuardRuntime.foregroundAt < 8000L) {
            return evPkg;
        }
        if (elapsed - lastFallbackQuery >= 2000L) {
            lastFallbackQuery = elapsed;
            fallbackPkg = queryUsageForeground();
        }
        return fallbackPkg;
    }

    private String queryUsageForeground() {
        if (!PermissionHelper.hasUsageAccess(this)) return null;
        try {
            long end = System.currentTimeMillis();
            long start = end - 12L * 60L * 60L * 1000L;
            UsageEvents events = usm.queryEvents(start, end);
            if (events == null) return null;
            UsageEvents.Event event = new UsageEvents.Event();
            String last = null;
            while (events.hasNextEvent()) {
                events.getNextEvent(event);
                if (event.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) {
                    last = event.getPackageName();
                }
            }
            return last;
        } catch (Exception e) {
            return null;
        }
    }

    // ----------------------------------------------------------- night mode

    private void applyNight(long elapsed, long nowMs, boolean interactive) {
        Calendar cal = Calendar.getInstance();
        int minute = Policy.minuteOfDay(cal);
        boolean realNight = prefs.isEnabled() && Policy.isNightActive(minute, prefs.isNightEnabled(),
                prefs.getNightStart(), prefs.getNightEnd());
        boolean preview = elapsed < GuardRuntime.previewUntil;
        boolean active = realNight || preview;

        if (!active) {
            if (previewWasActive) endPreview();
            removeDim();
            nightWasActive = false;
            return;
        }

        if (preview && !previewWasActive) {
            previewWasActive = true;
            previewPrevVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        }
        if (previewWasActive && !preview) {
            endPreview();
            if (!realNight) {
                removeDim();
                nightWasActive = false;
                return;
            }
        }

        capVolume(prefs.getVolumeCap());

        if (blocker.isShowing()) {
            removeDim();
        } else if (prefs.getDimPercent() > 0) {
            ensureDim(prefs.getDimPercent());
        } else {
            removeDim();
        }

        if (preview || !realNight) {
            nightWasActive = false;
            return;
        }

        if (!nightWasActive) {
            nightWasActive = true;
            nightActiveSince = elapsed;
            audioInactiveSince = elapsed;
        }
        if (!interactive || prefs.getIdleMin() <= 0) {
            audioInactiveSince = elapsed;
            return;
        }

        // While the whole-TV blocker is covering a silenced app, ignore its muted media session
        // for the idle check so the TV can still go to sleep after the configured idle period.
        boolean audioActive = false;
        try {
            audioActive = !blocker.isShowing() && am.isMusicActive();
        } catch (Exception ignored) {
        }
        if (audioActive) {
            audioInactiveSince = elapsed;
        }
        long reference = Math.max(nightActiveSince, Math.max(GuardRuntime.lastInteractionElapsed, audioInactiveSince));
        long idleMs = elapsed - reference;
        long thresholdMs = prefs.getIdleMin() * 60_000L;
        if (!audioActive && idleMs >= thresholdMs && elapsed - lastSleepAttempt >= 30_000L) {
            lastSleepAttempt = elapsed;
            boolean ok = performSleep(false);
            // Give the panel time to actually go to sleep; if it did not, wait another idle period.
            nightActiveSince = elapsed;
            GuardRuntime.lastInteractionElapsed = elapsed;
            audioInactiveSince = elapsed;
            if (!ok) Log.w(TAG, "Auto sleep requested but no sleep capability is active");
        }
    }

    private void capVolume(int percent) {
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int cap = (int) Math.floor(max * (percent / 100.0));
            int current = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (current > cap) am.setStreamVolume(AudioManager.STREAM_MUSIC, cap, 0);
        } catch (Exception e) {
            Log.w(TAG, "capVolume failed", e);
        }
    }

    private void ensureDim(int percent) {
        if (!PermissionHelper.hasOverlay(this)) return;
        try {
            if (!dimAttached) {
                dimView = new View(this);
                dimView.setBackgroundColor(Color.BLACK);
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.START;
                lp.alpha = Math.max(0f, Math.min(1f, percent / 100f));
                lp.setTitle("JagaTV Dim");
                wm.addView(dimView, lp);
                dimLp = lp;
                dimAttached = true;
            } else {
                float alpha = Math.max(0f, Math.min(1f, percent / 100f));
                if (dimLp != null && Math.abs(dimLp.alpha - alpha) > 0.001f) {
                    dimLp.alpha = alpha;
                    wm.updateViewLayout(dimView, dimLp);
                }
            }
        } catch (Exception e) {
            dimAttached = false;
            Log.w(TAG, "ensureDim failed", e);
        }
    }

    private void removeDim() {
        if (!dimAttached || dimView == null) return;
        try {
            wm.removeView(dimView);
        } catch (Exception ignored) {
        }
        dimAttached = false;
        dimView = null;
        dimLp = null;
    }

    private void startPreview() {
        GuardRuntime.previewUntil = SystemClock.elapsedRealtime() + PREVIEW_MS;
        GuardRuntime.updateInteraction();
        Toast.makeText(getApplicationContext(), "Menguji mode malam selama 10 detik…", Toast.LENGTH_SHORT).show();
        if (handler != null) handler.postDelayed(() -> {
            try {
                tick();
            } catch (Exception ignored) {
            }
        }, 100L);
    }

    private void endPreview() {
        previewWasActive = false;
        try {
            if (previewPrevVolume >= 0) {
                int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int cap = (int) Math.floor(max * (prefs.getVolumeCap() / 100.0));
                if (cur <= cap) am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.min(previewPrevVolume, max), 0);
            }
        } catch (Exception ignored) {
        }
        previewPrevVolume = -1;
    }

    // ------------------------------------------------------------ idle sleep

    private boolean canSleep() {
        return PermissionHelper.isAdminActive(this) || GuardRuntime.accessibility != null;
    }

    private boolean performSleep(boolean manual) {
        try {
            if (PermissionHelper.isAdminActive(this)) {
                DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
                if (dpm != null) {
                    dpm.lockNow();
                    return true;
                }
            }
            GuardAccessibilityService acc = GuardRuntime.accessibility;
            if (acc != null) {
                return acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
            }
        } catch (Exception e) {
            Log.w(TAG, "sleep failed", e);
        }
        if (manual) {
            Toast.makeText(getApplicationContext(),
                    "Aktifkan Admin Perangkat atau Aksesibilitas JagaTV untuk menidurkan TV.",
                    Toast.LENGTH_LONG).show();
        }
        return false;
    }

    private void sleepNowFromUi() {
        GuardRuntime.updateInteraction();
        if (!performSleep(true)) return;
        nightWasActive = false;
        lastSleepAttempt = SystemClock.elapsedRealtime();
    }

    // -------------------------------------------------------- blocker callbacks

    @Override
    public void onGoHome() {
        hideBlocker();
        GuardRuntime.foregroundPkg = null;
        GuardRuntime.foregroundAt = 0;
        lastForegroundPkg = null;
        fallbackPkg = null;
        lastFallbackQuery = 0;
        GuardRuntime.updateInteraction();
        GuardAccessibilityService acc = GuardRuntime.accessibility;
        if (acc != null) {
            acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        } else {
            PermissionHelper.openHome(this);
        }
    }

    @Override
    public void onAddQuota(boolean global, String pkg, int minutes) {
        prefs.ensureDay();
        if (global) {
            long now = System.currentTimeMillis();
            long base = Math.max(now, prefs.getGlobalOverrideUntil());
            prefs.setGlobalOverrideUntil(base + minutes * 60_000L);
            prefs.addExtraTodaySec(minutes * 60L);
            Toast.makeText(getApplicationContext(), "Kuota TV ditambah " + minutes + " menit.", Toast.LENGTH_SHORT).show();
        } else if (pkg != null) {
            // Per-app quota is completely separate: it never changes the global TV quota/override.
            prefs.addAppExtraTodaySec(pkg, minutes * 60L);
            Toast.makeText(getApplicationContext(),
                    "Kuota " + AppCatalog.labelFor(this, pkg) + " ditambah " + minutes + " menit.", Toast.LENGTH_SHORT).show();
        }
        afterQuotaChange();
    }

    @Override
    public void onQuotaUntilMidnight(boolean global, String pkg) {
        prefs.ensureDay();
        long now = System.currentTimeMillis();
        long midnight = Policy.nextMidnightMs(now);
        if (global) {
            prefs.setGlobalOverrideUntil(Math.max(Math.max(now, prefs.getGlobalOverrideUntil()), midnight));
            Toast.makeText(getApplicationContext(), "Kuota TV bebas sampai 24:00.", Toast.LENGTH_SHORT).show();
        } else if (pkg != null) {
            prefs.setAppFreeUntil(pkg, Math.max(now, midnight));
            Toast.makeText(getApplicationContext(),
                    "Kuota " + AppCatalog.labelFor(this, pkg) + " bebas sampai 24:00.", Toast.LENGTH_SHORT).show();
        }
        afterQuotaChange();
    }

    private void afterQuotaChange() {
        hideBlocker();
        GuardRuntime.updateInteraction();
        String pkg = resolveForegroundPkg(SystemClock.elapsedRealtime());
        if (pkg != null) lastForegroundPkg = pkg;
        onExternalForeground(pkg);
    }

    @Override
    public void onSettingsUnlocked() {
        GuardRuntime.unlockSettingsSession();
        hideBlocker();
        GuardRuntime.updateInteraction();
        String pkg = lastForegroundPkg;
        if (pkg == null || !AppCatalog.isProtectedPackage(pkg)) {
            String resolved = resolveForegroundPkg(SystemClock.elapsedRealtime());
            if (resolved != null) pkg = resolved;
        }
        onExternalForeground(pkg);
    }
}
