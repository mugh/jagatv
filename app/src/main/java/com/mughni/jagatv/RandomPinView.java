package com.mughni.jagatv;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Randomized directional PIN entry for TV remotes.
 *
 * Four arrow keys show four random digits (from a shuffled bag of 0-9); pressing the arrow that
 * matches the next PIN digit enters it. OK reshuffles; the mapping also reshuffles after every
 * digit. Back deletes the last digit. This defeats fixed-keypad patterns and anyone watching only
 * the remote presses.
 */
public class RandomPinView extends LinearLayout {
    public interface Listener {
        /** Return null when accepted, or an error message to show and retry. */
        String onPinEntered(String pin);
    }

    private static final int DIR_UP = 0;
    private static final int DIR_DOWN = 1;
    private static final int DIR_LEFT = 2;
    private static final int DIR_RIGHT = 3;

    private final Listener listener;
    private final TextView titleView;
    private final TextView subtitleView;
    private final TextView dotsView;
    private final TextView errorView;
    private final TextView upKey;
    private final TextView downKey;
    private final TextView leftKey;
    private final TextView rightKey;
    private final TextView centerKey;

    private final int[] directionDigits = new int[4];
    private final ArrayDeque<Integer> bag = new ArrayDeque<>();
    private final SecureRandom random = new SecureRandom();
    private final StringBuilder entered = new StringBuilder();

    public RandomPinView(Context context, String title, String subtitle, Listener listener) {
        super(context);
        this.listener = listener;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);

        titleView = Ui.label(context, title, 24f, Ui.TEXT, true);
        titleView.setGravity(Gravity.CENTER);
        addView(titleView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        subtitleView = Ui.label(context, subtitle == null ? "" : subtitle, 14f, Ui.MUTED, false);
        subtitleView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(context, 8);
        addView(subtitleView, subLp);

        dotsView = Ui.label(context, "", 28f, Ui.ACCENT, true);
        dotsView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dotsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dotsLp.topMargin = Ui.dp(context, 14);
        addView(dotsView, dotsLp);

        errorView = Ui.label(context, "", 13f, Ui.DANGER, true);
        errorView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(context, 22));
        errLp.topMargin = Ui.dp(context, 6);
        addView(errorView, errLp);

        LinearLayout cross = new LinearLayout(context);
        cross.setOrientation(VERTICAL);
        cross.setGravity(Gravity.CENTER_HORIZONTAL);
        cross.setFocusable(false);
        LinearLayout.LayoutParams crossLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crossLp.topMargin = Ui.dp(context, 10);
        addView(cross, crossLp);

        upKey = makeDigitKey(context);
        upKey.setOnClickListener(v -> pressDirection(DIR_UP));
        cross.addView(upKey);

        LinearLayout midRow = new LinearLayout(context);
        midRow.setOrientation(HORIZONTAL);
        midRow.setGravity(Gravity.CENTER);
        midRow.setFocusable(false);

        leftKey = makeDigitKey(context);
        leftKey.setOnClickListener(v -> pressDirection(DIR_LEFT));
        midRow.addView(leftKey);

        centerKey = makeCenterKey(context);
        centerKey.setOnClickListener(v -> pressCenter());
        midRow.addView(centerKey);

        rightKey = makeDigitKey(context);
        rightKey.setOnClickListener(v -> pressDirection(DIR_RIGHT));
        midRow.addView(rightKey);

        cross.addView(midRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        downKey = makeDigitKey(context);
        downKey.setOnClickListener(v -> pressDirection(DIR_DOWN));
        cross.addView(downKey);

        TextView hint = Ui.label(context,
                "Tekan arah sesuai angka atau tombol angka di remote\nOK = acak ulang · Back = hapus digit",
                12f, Ui.MUTED, false);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(Ui.dp(context, 2), 1f);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = Ui.dp(context, 10);
        addView(hint, hintLp);

        updateDots();
        reshuffle();
    }

    private LinearLayout.LayoutParams keyLayoutParams(Context context) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(context, 128), Ui.dp(context, 52));
        lp.setMargins(Ui.dp(context, 5), Ui.dp(context, 5), Ui.dp(context, 5), Ui.dp(context, 5));
        return lp;
    }

    private TextView baseKey(Context context, float textSizeSp) {
        TextView tv = new TextView(context);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setFocusable(false);
        tv.setFocusableInTouchMode(false);
        tv.setClickable(true);
        tv.setPadding(Ui.dp(context, 8), Ui.dp(context, 6), Ui.dp(context, 8), Ui.dp(context, 6));
        tv.setLayoutParams(keyLayoutParams(context));
        return tv;
    }

    private TextView makeDigitKey(Context context) {
        TextView tv = baseKey(context, 24f);
        styleDigitKey(context, tv, false);
        return tv;
    }

    private TextView makeCenterKey(Context context) {
        TextView tv = baseKey(context, 14f);
        tv.setText("ACAK\n(OK)");
        tv.setLineSpacing(0f, 0.95f);
        styleCenterKey(context, tv, false);
        return tv;
    }

    private void styleDigitKey(Context ctx, TextView tv, boolean active) {
        if (active) {
            tv.setBackground(Ui.roundStroke(Ui.ACCENT, 14f, Ui.ACCENT_BRIGHT, 1.6f, ctx));
            tv.setTextColor(Ui.INK);
        } else {
            tv.setBackground(Ui.roundStroke(0xFF17243A, 14f, 0xFF2F4668, 1.3f, ctx));
            tv.setTextColor(Ui.TEXT);
        }
    }

    private void styleCenterKey(Context ctx, TextView tv, boolean active) {
        if (active) {
            tv.setBackground(Ui.roundStroke(Ui.ACCENT, 14f, Ui.ACCENT_BRIGHT, 1.6f, ctx));
            tv.setTextColor(Ui.INK);
        } else {
            // Same dark-blue default as every other key/button; no permanent green accent.
            tv.setBackground(Ui.roundStroke(0xFF17243A, 14f, 0xFF2F4668, 1.3f, ctx));
            tv.setTextColor(Ui.TEXT);
        }
    }

    // ------------------------------------------------------------- public API

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        post(this::focusFirstDigit);
    }

    public void focusFirstDigit() {
        requestFocus();
    }

    public void setTitle(String title) {
        titleView.setText(title);
    }

    public void setSubtitle(String subtitle) {
        subtitleView.setText(subtitle == null ? "" : subtitle);
    }

    public void showError(String message) {
        errorView.setText(message == null ? "" : message);
    }

    public void clearInput() {
        entered.setLength(0);
        errorView.setText("");
        updateDots();
    }

    /** @return true if a digit was deleted; false when there was nothing to delete. */
    public boolean handleBack() {
        if (entered.length() == 0) return false;
        entered.setLength(entered.length() - 1);
        errorView.setText("");
        updateDots();
        return true;
    }

    // -------------------------------------------------------------- internals

    private void reshuffle() {
        if (bag.size() < 4) {
            bag.clear();
            List<Integer> all = new ArrayList<>(10);
            for (int i = 0; i <= 9; i++) all.add(i);
            Collections.shuffle(all, random);
            bag.addAll(all);
        }
        List<Integer> drawn = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) drawn.add(bag.poll());
        Collections.shuffle(drawn, random);
        for (int i = 0; i < 4; i++) directionDigits[i] = drawn.get(i);
        updateKeyLabels();
    }

    private void updateKeyLabels() {
        upKey.setText("↑  " + directionDigits[DIR_UP]);
        downKey.setText("↓  " + directionDigits[DIR_DOWN]);
        leftKey.setText("←  " + directionDigits[DIR_LEFT]);
        rightKey.setText("→  " + directionDigits[DIR_RIGHT]);
    }

    private void pressDirection(int dir) {
        // Deliberately NO visual pressed/flash feedback: pressing an arrow must not reveal which
        // button was used to anyone watching. Only the entry dots and the reshuffled mapping change.
        enterDigit(directionDigits[dir]);
    }

    private void pressCenter() {
        errorView.setText("");
        reshuffle();
    }

    private void enterDigit(int digit) {
        if (entered.length() >= 4) return;
        entered.append((char) ('0' + digit));
        errorView.setText("");
        updateDots();
        if (entered.length() == 4) {
            String pin = entered.toString();
            entered.setLength(0);
            updateDots();
            String error = listener.onPinEntered(pin);
            reshuffle();
            if (error != null) showError(error);
        } else {
            // Auto-reshuffle after every entered digit so the next press cannot be predicted.
            reshuffle();
        }
    }

    private void updateDots() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) sb.append("  ");
            sb.append(i < entered.length() ? "●" : "○");
        }
        dotsView.setText(sb.toString());
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int dir = -1;
        int directDigit = -1;
        boolean center = false;
        boolean delete = false;
        if (code == KeyEvent.KEYCODE_DPAD_UP) dir = DIR_UP;
        else if (code == KeyEvent.KEYCODE_DPAD_DOWN) dir = DIR_DOWN;
        else if (code == KeyEvent.KEYCODE_DPAD_LEFT) dir = DIR_LEFT;
        else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) dir = DIR_RIGHT;
        else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_NUMPAD_ENTER) center = true;
        else if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
            // Direct number buttons on TV remotes stay supported, including 0.
            directDigit = code - KeyEvent.KEYCODE_0;
        } else if (code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9) {
            directDigit = code - KeyEvent.KEYCODE_NUMPAD_0;
        } else if (code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_FORWARD_DEL) {
            delete = true;
        } else {
            return super.dispatchKeyEvent(event);
        }

        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            if (center) pressCenter();
            else if (delete) handleBack();
            else if (directDigit >= 0) enterDigit(directDigit);
            else pressDirection(dir);
        }
        return true; // consume both down/up so focus never moves to another widget
    }
}
