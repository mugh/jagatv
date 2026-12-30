package com.mughni.jagatv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small programmatic UI toolkit so the app has no heavy dependencies. */
public final class Ui {
    private Ui() {}

    public static final int BG = 0xFF0A0F1C;
    public static final int CARD = 0xFF121B2E;
    public static final int CARD_2 = 0xFF172238;
    public static final int STROKE = 0xFF22304D;
    public static final int ACCENT = 0xFF39D5B3;
    public static final int ACCENT_BRIGHT = 0xFF8AF7E2;
    public static final int TEXT = 0xFFF4F7FC;
    public static final int MUTED = 0xFF8CA0BF;
    public static final int WARN = 0xFFFFB454;
    public static final int DANGER = 0xFFFF6B6B;
    public static final int BLUE = 0xFF6DB3FF;
    public static final int INK = 0xFF061410;
    // All buttons are dark blue by default; solid green is reserved ONLY for the focused item.
    public static final int BTN_BG = 0xFF172A46;
    public static final int BTN_STROKE = 0xFF2E4A78;

    public static int dp(Context c, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                c.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable round(int color, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable roundStroke(int color, float radiusDp, int strokeColor, float strokeDp, Context c) {
        GradientDrawable g = round(color, radiusDp, c);
        g.setStroke(dp(c, strokeDp), strokeColor);
        return g;
    }

    public static StateListDrawable stateBg(Context c, int normal, int focused, int pressed,
                                            int normalStroke, int focusStroke, float radiusDp) {
        StateListDrawable sd = new StateListDrawable();
        sd.addState(new int[]{android.R.attr.state_focused},
                roundStroke(focused, radiusDp, focusStroke, 2f, c));
        sd.addState(new int[]{android.R.attr.state_pressed},
                roundStroke(pressed, radiusDp, focusStroke, 2f, c));
        sd.addState(new int[]{}, roundStroke(normal, radiusDp, normalStroke, 1f, c));
        return sd;
    }

    public static ColorStateList stateText(int normalColor, int focusedColor) {
        return new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_focused},
                        new int[]{android.R.attr.state_pressed},
                        new int[]{}
                },
                new int[]{focusedColor, focusedColor, normalColor});
    }

    public static TextView label(Context c, CharSequence text, float sizeSp, int color, boolean medium) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        tv.setIncludeFontPadding(false);
        return tv;
    }

    /**
     * All action buttons share ONE style: dark blue at rest, solid green only while focused.
     * The legacy "primary" flag is intentionally ignored so overlays never show two green buttons.
     */
    public static TextView button(Context c, CharSequence text, boolean primary) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setPadding(dp(c, 18), dp(c, 11), dp(c, 18), dp(c, 11));
        tv.setMinHeight(dp(c, 44));
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setFocusableInTouchMode(false);
        tv.setBackground(stateBg(c, BTN_BG, ACCENT, ACCENT, BTN_STROKE, ACCENT_BRIGHT, 12f));
        tv.setTextColor(stateText(TEXT, INK));
        return tv;
    }

    /**
     * Selected state = dark blue fill + green outline/text. Focus = solid green fill.
     * Thus at most one control on screen is solid green (the focused one).
     */
    public static void applyToggle(TextView tv, boolean on, String onText, String offText) {
        Context c = tv.getContext();
        tv.setText(on ? onText : offText);
        StateListDrawable sd = new StateListDrawable();
        sd.addState(new int[]{android.R.attr.state_focused},
                roundStroke(ACCENT, 12f, ACCENT_BRIGHT, 2f, c));
        sd.addState(new int[]{android.R.attr.state_pressed},
                roundStroke(ACCENT, 12f, ACCENT_BRIGHT, 2f, c));
        sd.addState(new int[]{},
                roundStroke(BTN_BG, 12f, on ? ACCENT : BTN_STROKE, on ? 2f : 1f, c));
        tv.setBackground(sd);
        tv.setTextColor(stateText(on ? ACCENT_BRIGHT : TEXT, INK));
    }

    public static TextView toggle(Context c, boolean on, String onText, String offText) {
        TextView tv = button(c, on ? onText : offText, false);
        applyToggle(tv, on, onText, offText);
        return tv;
    }

    public static TextView pill(Context c, CharSequence text, int color) {
        TextView tv = label(c, text, 12f, color, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, 11), dp(c, 4), dp(c, 11), dp(c, 4));
        int bg = (color & 0x00FFFFFF) | 0x1F000000;
        tv.setBackground(round(bg, 20f, c));
        return tv;
    }

    public static LinearLayout card(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 20), dp(c, 18), dp(c, 20), dp(c, 18));
        box.setBackground(roundStroke(CARD, 18f, STROKE, 1f, c));
        return box;
    }

    public static LinearLayout.LayoutParams lp(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    public static LinearLayout.LayoutParams lp(int width, int height, float weight) {
        return new LinearLayout.LayoutParams(width, height, weight);
    }

    public static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, int l, int t, int r, int b) {
        p.setMargins(l, t, r, b);
        return p;
    }

    public static View spacer(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, heightDp)));
        return v;
    }

    public static void setPill(TextView tv, CharSequence text, int color) {
        tv.setText(text);
        tv.setTextColor(color);
        int bg = (color & 0x00FFFFFF) | 0x1F000000;
        tv.setBackground(round(bg, 20f, tv.getContext()));
    }
}
