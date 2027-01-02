package com.mughni.jagatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;

public class PolicyTest {
    @Test public void normalWindow() {
        assertTrue(Policy.inWindow(900, 900, 1260));
        assertTrue(Policy.inWindow(1020, 900, 1260));
        assertFalse(Policy.inWindow(899, 900, 1260));
        assertFalse(Policy.inWindow(1260, 900, 1260));
    }

    @Test public void overnightWindow() {
        assertTrue(Policy.inWindow(1260, 1260, 360));
        assertTrue(Policy.inWindow(1439, 1260, 360));
        assertTrue(Policy.inWindow(0, 1260, 360));
        assertTrue(Policy.inWindow(359, 1260, 360));
        assertFalse(Policy.inWindow(360, 1260, 360));
        assertFalse(Policy.inWindow(720, 1260, 360));
    }

    @Test public void equalStartEndMeansAllDay() {
        assertTrue(Policy.inWindow(0, 900, 900));
        assertTrue(Policy.inWindow(1439, 900, 900));
    }

    @Test public void scheduleWeekdayAndWeekend() {
        Calendar monday = Calendar.getInstance();
        monday.set(2026, Calendar.DECEMBER, 28, 16, 0, 0); // Monday
        assertTrue(Policy.isWithinSchedule(monday, true, 900, 1260, 420, 1260));

        Calendar mondayNight = Calendar.getInstance();
        mondayNight.set(2026, Calendar.DECEMBER, 28, 22, 0, 0);
        assertFalse(Policy.isWithinSchedule(mondayNight, true, 900, 1260, 420, 1260));

        Calendar saturday = Calendar.getInstance();
        saturday.set(2026, Calendar.DECEMBER, 26, 8, 0, 0); // Saturday
        assertTrue(Policy.isWithinSchedule(saturday, true, 900, 1260, 420, 1260));
        assertTrue(Policy.isWithinSchedule(mondayNight, false, 900, 1260, 420, 1260));
    }

    @Test public void disabledAllowsEverything() {
        Policy.Decision d = Policy.evaluate(false, true, "pkg", true, true, false,
                99999, 7200, 0, 0, 1000, 0);
        assertFalse(d.blocked);
        assertNull(d.reason);
    }

    @Test public void scheduleBlocksWholeTvIncludingLauncher() {
        Policy.Decision d = Policy.evaluate(true, true, "com.gathin.tvhome", false, true, false,
                0, 7200, 0, 0, 1000, 0);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_SCHEDULE, d.reason);
    }

    @Test public void totalQuotaBlocksWholeTvEvenWithoutPerAppRule() {
        Policy.Decision d = Policy.evaluate(true, true, "com.netflix.ninja", false, true, true,
                7200, 7200, 0, 0, 1000, 0);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_TOTAL, d.reason);
    }

    @Test public void perAppRuleNeedsMembershipAndLimit() {
        Policy.Decision d = Policy.evaluate(true, true, "pkg", true, true, true,
                1000, 7200, 30, 2000, 1000, 0);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_APP, d.reason);

        d = Policy.evaluate(true, true, "pkg", false, true, true,
                1000, 7200, 30, 2000, 1000, 0);
        assertFalse(d.blocked);
    }

    @Test public void bypassAllowsWholeTv() {
        Policy.Decision d = Policy.evaluate(true, true, "launcher", false, true, false,
                99999, 7200, 0, 0, 1000, 2000);
        assertFalse(d.blocked);
    }

    @Test public void scheduleBlocksFirst() {
        Policy.Decision d = Policy.evaluate(true, true, "pkg", true, true, false,
                9000, 7200, 15, 9000, 1000, 0);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_SCHEDULE, d.reason);
    }

    @Test public void totalQuotaBlocks() {
        Policy.Decision d = Policy.evaluate(true, true, "pkg", true, true, true,
                7200, 7200, 0, 100, 1000, 0);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_TOTAL, d.reason);
        assertEquals(0, d.totalRemainingSec);
    }

    @Test public void perAppLimitBlocks() {
        Policy.Decision d = Policy.evaluate(true, true, "pkg", true, true, true,
                1000, 7200, 15, 900, 1000, 0);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_APP, d.reason);
        assertEquals(0, d.appRemainingSec);
    }

    @Test public void bypassAndRemainingValues() {
        Policy.Decision d = Policy.evaluate(true, true, "pkg", true, true, true,
                7000, 7200, 30, 600, 1000, 2000);
        assertFalse(d.blocked);
        assertEquals(200, d.totalRemainingSec);
        assertEquals(1200, d.appRemainingSec);

        d = Policy.evaluate(true, true, "pkg", true, true, false,
                7200, 7200, 0, 0, 1000, 2000);
        assertFalse(d.blocked);
    }

    @Test public void nonInteractiveNeverBlocks() {
        Policy.Decision d = Policy.evaluate(true, false, "pkg", true, true, false,
                99999, 7200, 0, 0, 1000, 0);
        assertFalse(d.blocked);
    }

    @Test public void globalOverrideSkipsOnlyGlobalRules() {
        // Outside schedule + total exhausted, but global override is active: global rules pass.
        Policy.Decision d = Policy.evaluateScoped(true, true, false, false, false,
                true, false, 7200, 7200, true,
                false, 0, 0, false);
        assertFalse(d.blocked);

        // Same state with a per-app rule exhausted: global override must NOT bypass the app limit.
        d = Policy.evaluateScoped(true, true, false, false, false,
                true, false, 7200, 7200, true,
                true, 900, 900, false);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_APP, d.reason);

        // Without the override, global reasons win first.
        d = Policy.evaluateScoped(true, true, false, false, false,
                true, false, 7200, 7200, false,
                true, 900, 900, false);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_SCHEDULE, d.reason);
    }

    @Test public void perAppGrantDoesNotChangeGlobalRules() {
        // Global TV quota exhausted while the per-app allowance is still fine -> TOTAL.
        Policy.Decision d = Policy.evaluateScoped(true, true, false, false, false,
                true, true, 7200, 7200, false,
                true, 1200, 100, false);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_TOTAL, d.reason);

        // App became free until midnight, but global is still exhausted -> still TOTAL.
        d = Policy.evaluateScoped(true, true, false, false, false,
                true, true, 7200, 7200, false,
                true, 1200, 1200, true);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_TOTAL, d.reason);

        // Same exhausted app inside an allowed global window -> APP, then free pass unlocks only the app.
        d = Policy.evaluateScoped(true, true, false, false, false,
                true, true, 1000, 7200, false,
                true, 1200, 1200, false);
        assertEquals(Policy.REASON_APP, d.reason);
        d = Policy.evaluateScoped(true, true, false, false, false,
                true, true, 1000, 7200, false,
                true, 1200, 1200, true);
        assertFalse(d.blocked);
    }

    @Test public void settingsLockIsPerVisitAndIgnoresGlobalOverride() {
        Policy.Decision d = Policy.evaluateScoped(true, true, false, true, false,
                true, false, 7200, 7200, true,
                false, 0, 0, false);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_PROTECTED, d.reason);

        d = Policy.evaluateScoped(true, true, false, true, true,
                true, false, 7200, 7200, false,
                false, 0, 0, false);
        assertFalse(d.blocked); // unlocked for this Settings visit
    }

    @Test public void ownAppAlwaysReachable() {
        Policy.Decision d = Policy.evaluateScoped(true, true, true, false, false,
                true, false, 7200, 7200, false,
                true, 900, 900, false);
        assertFalse(d.blocked);
    }

    @Test public void quotaDisabledSkipsTotalButKeepsSchedule() {
        Policy.Decision d = Policy.evaluateScoped(true, true, false, false, false,
                true, true, false, 9000, 7200, false,
                false, 0, 0, false);
        assertFalse(d.blocked);

        d = Policy.evaluateScoped(true, true, false, false, false,
                true, false, false, 9000, 7200, false,
                false, 0, 0, false);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_SCHEDULE, d.reason);
    }

    @Test public void quotaEnabledBlocksTotalWhenBudgetExceeded() {
        Policy.Decision d = Policy.evaluateScoped(true, true, false, false, false,
                true, true, true, 7200, 7200, false,
                false, 0, 0, false);
        assertTrue(d.blocked);
        assertEquals(Policy.REASON_TOTAL, d.reason);
    }

    @Test public void appRemainingUsesBasePlusBonusAndFreeFlag() {
        assertEquals(1500, Policy.appRemainingSec(60, 900, 3000, false));
        assertEquals(0, Policy.appRemainingSec(60, 0, 9999, false));
        assertEquals(-1, Policy.appRemainingSec(60, 900, 3000, true));
    }

    @Test public void nextMidnightIsWithinNextDay() {
        long now = System.currentTimeMillis();
        long midnight = Policy.nextMidnightMs(now);
        assertTrue(midnight > now);
        assertTrue(midnight - now <= 24L * 60L * 60L * 1000L);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(midnight);
        assertEquals(0, c.get(Calendar.HOUR_OF_DAY));
        assertEquals(0, c.get(Calendar.MINUTE));
        assertEquals(0, c.get(Calendar.SECOND));
    }
}
