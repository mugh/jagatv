package com.mughni.jagatv;

import android.os.SystemClock;

/** Shared in-process state between the foreground service, accessibility service and UI. */
public final class GuardRuntime {
    private GuardRuntime() {}

    public static volatile GuardService service;
    public static volatile GuardAccessibilityService accessibility;
    public static volatile String foregroundPkg;
    public static volatile long foregroundAt;
    public static volatile long lastInteractionElapsed = SystemClock.elapsedRealtime();
    public static volatile boolean screenInteractive = true;
    public static volatile long previewUntil;

    // Settings unlock is per visit: valid only while the parent stays in the protected Settings screens.
    public static volatile boolean settingsSessionAllowed;
    public static volatile boolean settingsSessionSeen;
    public static volatile long settingsSessionRequestedAt;

    public static volatile String lastDecisionPkg;
    public static volatile String lastDecisionReason;
    public static volatile boolean lastDecisionBlocked;
    public static volatile long lastDecisionAtElapsed;

    public static void updateInteraction() {
        lastInteractionElapsed = SystemClock.elapsedRealtime();
    }

    /** Called by a PIN-authenticated dashboard button right before launching Settings. */
    public static void allowSettingsSession() {
        settingsSessionAllowed = true;
        settingsSessionSeen = false;
        settingsSessionRequestedAt = SystemClock.elapsedRealtime();
    }

    /** Called after the correct PIN is entered on the Settings lock overlay. */
    public static void unlockSettingsSession() {
        settingsSessionAllowed = true;
        settingsSessionSeen = true;
        settingsSessionRequestedAt = SystemClock.elapsedRealtime();
    }

    public static void clearSettingsSession() {
        settingsSessionAllowed = false;
        settingsSessionSeen = false;
        settingsSessionRequestedAt = 0;
    }

    public static void onForeground(String pkg) {
        if (pkg == null) return;
        long now = SystemClock.elapsedRealtime();
        foregroundPkg = pkg;
        foregroundAt = now;
        lastInteractionElapsed = now;
        GuardService s = service;
        if (s != null) s.onExternalForeground(pkg);
    }

    /** Re-evaluate the current foreground app immediately (after settings changed / PIN granted). */
    public static void requestEvaluate() {
        GuardService s = service;
        if (s != null) s.onExternalForeground(foregroundPkg);
    }

    public static void publishDecision(String pkg, Policy.Decision d) {
        lastDecisionPkg = pkg;
        lastDecisionBlocked = d.blocked;
        lastDecisionReason = d.reason;
        lastDecisionAtElapsed = SystemClock.elapsedRealtime();
    }
}
