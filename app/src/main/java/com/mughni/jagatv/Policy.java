package com.mughni.jagatv;

import java.util.Calendar;

/** Pure time/quota policy logic, kept free of Android dependencies for unit tests. */
public final class Policy {
    public static final String REASON_SCHEDULE = "SCHEDULE";
    public static final String REASON_TOTAL = "TOTAL";
    public static final String REASON_APP = "APP";
    public static final String REASON_PROTECTED = "PROTECTED";

    private Policy() {}

    public static final class Decision {
        public final boolean blocked;
        public final String reason;
        public final long totalRemainingSec;
        public final long appRemainingSec;

        public Decision(boolean blocked, String reason, long totalRemainingSec, long appRemainingSec) {
            this.blocked = blocked;
            this.reason = reason;
            this.totalRemainingSec = Math.max(0, totalRemainingSec);
            this.appRemainingSec = appRemainingSec;
        }
    }

    public static int clampMinute(int minute) {
        int m = minute % 1440;
        return m < 0 ? m + 1440 : m;
    }

    public static int minuteOfDay(Calendar cal) {
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
    }

    public static boolean isWeekend(Calendar cal) {
        int day = cal.get(Calendar.DAY_OF_WEEK);
        return day == Calendar.SATURDAY || day == Calendar.SUNDAY;
    }

    /** Inclusive start, exclusive end. A start equal to end means all day. Supports overnight windows. */
    public static boolean inWindow(int minute, int start, int end) {
        int m = clampMinute(minute);
        int s = clampMinute(start);
        int e = clampMinute(end);
        if (s == e) return true;
        if (s < e) return m >= s && m < e;
        return m >= s || m < e;
    }

    public static boolean isWithinSchedule(Calendar cal, boolean scheduleEnabled,
                                           int weekdayStart, int weekdayEnd,
                                           int weekendStart, int weekendEnd) {
        if (!scheduleEnabled) return true;
        boolean weekend = isWeekend(cal);
        return inWindow(minuteOfDay(cal),
                weekend ? weekendStart : weekdayStart,
                weekend ? weekendEnd : weekdayEnd);
    }

    public static boolean isNightActive(int minute, boolean nightEnabled, int start, int end) {
        return nightEnabled && inWindow(minute, start, end);
    }

    /** Epoch millis of the next local midnight (end of today). */
    public static long nextMidnightMs(long nowMs) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(nowMs);
        c.set(java.util.Calendar.HOUR_OF_DAY, 0);
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        c.add(java.util.Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    public static Decision evaluate(boolean enabled, boolean interactive, String pkg, boolean limited,
                                    boolean scheduleEnabled, boolean withinSchedule,
                                    long totalUsedSec, long totalBudgetSec,
                                    int appLimitMin, long appUsedSec,
                                    long nowMs, long bypassUntilMs) {
        long totalRemaining = Math.max(0, totalBudgetSec - totalUsedSec);
        long appRemaining = appLimitMin > 0 ? Math.max(0, appLimitMin * 60L - appUsedSec) : -1;
        if (!enabled || !interactive || pkg == null || nowMs < bypassUntilMs) {
            return new Decision(false, null, totalRemaining, appRemaining);
        }
        // Schedule and daily total are WHOLE-TV rules: they apply to every app and the launcher,
        // regardless of the per-app "limited" membership.
        if (scheduleEnabled && !withinSchedule) {
            return new Decision(true, REASON_SCHEDULE, totalRemaining, appRemaining);
        }
        if (totalUsedSec >= totalBudgetSec) {
            return new Decision(true, REASON_TOTAL, totalRemaining, appRemaining);
        }
        // Per-app limit is an optional additional rule on top of the whole-TV rules.
        if (limited && appLimitMin > 0 && appUsedSec >= appLimitMin * 60L) {
            return new Decision(true, REASON_APP, totalRemaining, appRemaining);
        }
        return new Decision(false, null, totalRemaining, appRemaining);
    }

    /**
     * Scoped whole-TV policy used by the service:
     * - own JagaTV UI is always reachable;
     * - protected Settings need a per-visit PIN session (shown even while global lock is active);
     * - schedule and total TV quota are GLOBAL and can only be suspended by the global override;
     * - a per-app limit is separate: the global override never bypasses it, and per-app grants
     *   never change the global rules.
     */
    public static Decision evaluateScoped(boolean enabled, boolean interactive, boolean ownApp,
                                         boolean protectedSettings, boolean settingsUnlocked,
                                         boolean scheduleEnabled, boolean withinSchedule,
                                         long totalUsedSec, long totalBudgetSec,
                                         boolean globalOverrideActive,
                                         boolean appRuleEnabled, long appLimitSec, long appUsedSec,
                                         boolean appFreeActive) {
        return evaluateScoped(enabled, interactive, ownApp, protectedSettings, settingsUnlocked,
                scheduleEnabled, withinSchedule, true, totalUsedSec, totalBudgetSec,
                globalOverrideActive, appRuleEnabled, appLimitSec, appUsedSec, appFreeActive);
    }

    /** Same as above, with the daily whole-TV quota rule toggleable (quotaEnabled). */
    public static Decision evaluateScoped(boolean enabled, boolean interactive, boolean ownApp,
                                         boolean protectedSettings, boolean settingsUnlocked,
                                         boolean scheduleEnabled, boolean withinSchedule,
                                         boolean quotaEnabled,
                                         long totalUsedSec, long totalBudgetSec,
                                         boolean globalOverrideActive,
                                         boolean appRuleEnabled, long appLimitSec, long appUsedSec,
                                         boolean appFreeActive) {
        long totalRemaining = Math.max(0, totalBudgetSec - totalUsedSec);
        long appRemaining = appRuleEnabled
                ? appRemainingSec(0, appLimitSec, appUsedSec, appFreeActive) : -1;
        if (!enabled || !interactive) return new Decision(false, null, totalRemaining, appRemaining);
        if (ownApp) return new Decision(false, null, totalRemaining, appRemaining);
        if (protectedSettings) {
            if (!settingsUnlocked) return new Decision(true, REASON_PROTECTED, totalRemaining, appRemaining);
            return new Decision(false, null, totalRemaining, appRemaining);
        }
        if (!globalOverrideActive) {
            if (scheduleEnabled && !withinSchedule) {
                return new Decision(true, REASON_SCHEDULE, totalRemaining, appRemaining);
            }
            if (quotaEnabled && totalUsedSec >= totalBudgetSec) {
                return new Decision(true, REASON_TOTAL, totalRemaining, appRemaining);
            }
        }
        if (appRuleEnabled && !appFreeActive && appUsedSec >= appLimitSec) {
            return new Decision(true, REASON_APP, totalRemaining, appRemaining);
        }
        return new Decision(false, null, totalRemaining, appRemaining);
    }

    /**
     * Remaining today's allowance for one restricted app. Returns -1 when the app is free until
     * midnight, otherwise 0..N seconds (base limit + today's bonus - usage).
     */
    public static long appRemainingSec(int baseLimitMin, long extraSec, long usedSec, boolean freeActive) {
        if (freeActive) return -1;
        return Math.max(0, baseLimitMin * 60L + extraSec - usedSec);
    }
}
