package com.mughni.jagatv;

import java.util.Locale;

public final class Fmt {
    private Fmt() {}

    public static String duration(long seconds) {
        long s = Math.max(0, seconds);
        long hours = s / 3600;
        long minutes = (s % 3600) / 60;
        if (hours > 0) return hours + "j " + String.format(Locale.US, "%02dm", minutes);
        return minutes + "m";
    }

    public static String clock(int minuteOfDay) {
        int m = Policy.clampMinute(minuteOfDay);
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    public static String signedMinutes(int minutes) {
        return (minutes > 0 ? "+" : "") + minutes + " mnt";
    }
}
