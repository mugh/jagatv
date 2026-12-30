package com.mughni.jagatv;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Contextual top-up UI. One action only: "Tambah Kuota" for the scope that caused the block.
 * GLOBAL = whole-TV quota; APP = one Dibatasi app (label is dynamic). Settings is handled by a
 * plain PIN-unlock in BlockerOverlay and never uses this view.
 */
public class GrantOptionsView extends LinearLayout {
    public enum Scope { GLOBAL, APP }

    public interface Listener {
        void onAddMinutes(int minutes);
        void onUntilMidnight();
        void onCancel();
    }

    private static final int MIN_MINUTES = 1;
    private static final int MAX_MINUTES = 720;
    private static final int DEFAULT_MINUTES = 15;
    private static final int[] PRESETS = {15, 30, 60, 120};

    private final Scope scope;
    private final String appLabel;
    private final Listener listener;
    private final LinearLayout pickerPanel;
    private final LinearLayout inputPanel;
    private final TextView durationValue;
    private final TextView primaryButton;
    private final TextView untilButton;
    private final TextView inputDisplay;
    private final TextView inputError;
    private final TextView[] presetButtons = new TextView[PRESETS.length];
    private final StringBuilder typed = new StringBuilder();
    private TextView inputFirstKey;

    private int minutes = DEFAULT_MINUTES;

    public GrantOptionsView(Context context, Scope scope, String appLabel, Listener listener) {
        super(context);
        this.scope = scope;
        this.appLabel = appLabel;
        this.listener = listener;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setFocusable(false);

        String scopeName = scopeName();
        TextView titleView = Ui.label(context, "Tambah Kuota " + scopeName, 28f, Ui.ACCENT, true);
        titleView.setGravity(Gravity.CENTER);
        addView(titleView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String subtitle = scope == Scope.GLOBAL
                ? "Hanya membuka blokir global TV. Jatah per aplikasi tetap terpisah."
                : "Hanya menambah jatah " + scopeName + ". Aturan global TV tetap berlaku.";
        TextView subtitleView = Ui.label(context, subtitle, 14f, Ui.MUTED, false);
        subtitleView.setGravity(Gravity.CENTER);
        subtitleView.setLineSpacing(Ui.dp(context, 2), 1f);
        addFull(subtitleView, 6);

        // ---------------------------------------------------------- picker panel
        pickerPanel = new LinearLayout(context);
        pickerPanel.setOrientation(VERTICAL);
        pickerPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        pickerPanel.setFocusable(false);
        addView(pickerPanel, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView durLabel = Ui.label(context, "Durasi tambahan (menit)", 13f, Ui.MUTED, true);
        durLabel.setGravity(Gravity.CENTER);
        pickerPanel.addView(durLabel, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout durationRow = new LinearLayout(context);
        durationRow.setOrientation(HORIZONTAL);
        durationRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView minus = keyButton(context, "−", 20f, 46, 44);
        minus.setOnClickListener(v -> step(-5));
        durationRow.addView(minus);

        durationValue = Ui.button(context, "15 menit", false);
        durationValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        durationValue.setMinHeight(0);
        durationValue.setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 12), 0);
        durationValue.setOnClickListener(v -> showInputPanel());
        LinearLayout.LayoutParams dvLp = new LinearLayout.LayoutParams(Ui.dp(context, 172), Ui.dp(context, 44));
        dvLp.leftMargin = Ui.dp(context, 8);
        dvLp.rightMargin = Ui.dp(context, 8);
        durationRow.addView(durationValue, dvLp);

        TextView plus = keyButton(context, "+", 20f, 46, 44);
        plus.setOnClickListener(v -> step(5));
        durationRow.addView(plus);

        LinearLayout.LayoutParams durRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        durRowLp.topMargin = Ui.dp(context, 8);
        pickerPanel.addView(durationRow, durRowLp);

        LinearLayout presetsRow = new LinearLayout(context);
        presetsRow.setOrientation(HORIZONTAL);
        presetsRow.setGravity(Gravity.CENTER);
        for (int i = 0; i < PRESETS.length; i++) {
            final int value = PRESETS[i];
            TextView chip = Ui.toggle(context, false, value + " mnt", value + " mnt");
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            chip.setMinHeight(Ui.dp(context, 38));
            chip.setPadding(Ui.dp(context, 14), Ui.dp(context, 8), Ui.dp(context, 14), Ui.dp(context, 8));
            chip.setOnClickListener(v -> setMinutes(value));
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipLp.leftMargin = Ui.dp(context, 4);
            chipLp.rightMargin = Ui.dp(context, 4);
            presetsRow.addView(chip, chipLp);
            presetButtons[i] = chip;
        }
        LinearLayout.LayoutParams presetsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        presetsLp.topMargin = Ui.dp(context, 8);
        pickerPanel.addView(presetsRow, presetsLp);

        primaryButton = Ui.button(context, "", true);
        primaryButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        primaryButton.setSingleLine(false);
        primaryButton.setMaxLines(2);
        primaryButton.setPadding(Ui.dp(context, 10), Ui.dp(context, 11), Ui.dp(context, 10), Ui.dp(context, 11));
        primaryButton.setOnClickListener(v -> listener.onAddMinutes(minutes));
        pickerPanel.addView(primaryButton, fullTop(context, 14));

        untilButton = Ui.button(context, "", false);
        untilButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        untilButton.setSingleLine(false);
        untilButton.setMaxLines(2);
        untilButton.setOnClickListener(v -> listener.onUntilMidnight());
        pickerPanel.addView(untilButton, fullTop(context, 10));

        TextView cancelButton = Ui.button(context, "Batal", false);
        cancelButton.setPadding(Ui.dp(context, 26), Ui.dp(context, 9), Ui.dp(context, 26), Ui.dp(context, 9));
        cancelButton.setOnClickListener(v -> listener.onCancel());
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cancelLp.topMargin = Ui.dp(context, 10);
        pickerPanel.addView(cancelButton, cancelLp);

        // ----------------------------------------------------------- input panel
        inputPanel = new LinearLayout(context);
        inputPanel.setOrientation(VERTICAL);
        inputPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        inputPanel.setFocusable(false);
        inputPanel.setVisibility(View.GONE);
        addView(inputPanel, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView inTitle = Ui.label(context, "Masukkan Durasi (Menit)", 24f, Ui.TEXT, true);
        inTitle.setGravity(Gravity.CENTER);
        inputPanel.addView(inTitle, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView inSub = Ui.label(context, "Kosongkan lalu tekan OK untuk memakai 15 menit.", 13f, Ui.MUTED, false);
        inSub.setGravity(Gravity.CENTER);
        addTopTo(inputPanel, inSub, 6);

        LinearLayout displayRow = new LinearLayout(context);
        displayRow.setOrientation(HORIZONTAL);
        displayRow.setGravity(Gravity.CENTER_VERTICAL);
        inputDisplay = Ui.label(context, "15", 24f, Ui.MUTED, true);
        inputDisplay.setGravity(Gravity.CENTER);
        inputDisplay.setBackground(Ui.roundStroke(Ui.CARD_2, 12f, Ui.STROKE, 1.2f, context));
        displayRow.addView(inputDisplay, new LinearLayout.LayoutParams(Ui.dp(context, 140), Ui.dp(context, 46)));
        TextView unit = Ui.label(context, "menit", 15f, Ui.MUTED, false);
        LinearLayout.LayoutParams unitLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        unitLp.leftMargin = Ui.dp(context, 8);
        displayRow.addView(unit, unitLp);
        LinearLayout.LayoutParams drLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        drLp.topMargin = Ui.dp(context, 10);
        inputPanel.addView(displayRow, drLp);

        inputError = Ui.label(context, "", 12f, Ui.DANGER, true);
        inputError.setGravity(Gravity.CENTER);
        addTopTo(inputPanel, inputError, 4);

        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(3);
        grid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        grid.setUseDefaultMargins(false);
        for (int i = 1; i <= 9; i++) {
            grid.addView(makeGridKey(context, String.valueOf(i), i, false));
        }
        TextView del = makeGridKey(context, "Hapus", -1, false);
        del.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        del.setOnClickListener(v -> backspace());
        grid.addView(del);
        grid.addView(makeGridKey(context, "0", 0, false));
        TextView ok = makeGridKey(context, "OK", -2, true);
        ok.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        ok.setOnClickListener(v -> submitInput());
        grid.addView(ok);
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gridLp.topMargin = Ui.dp(context, 6);
        inputPanel.addView(grid, gridLp);

        TextView inputCancel = Ui.button(context, "Kembali", false);
        inputCancel.setPadding(Ui.dp(context, 26), Ui.dp(context, 9), Ui.dp(context, 26), Ui.dp(context, 9));
        inputCancel.setOnClickListener(v -> {
            showPickerPanel();
            durationValue.requestFocus();
        });
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        icLp.topMargin = Ui.dp(context, 8);
        inputPanel.addView(inputCancel, icLp);

        reset();
    }

    private String scopeName() {
        if (scope == Scope.GLOBAL) return "TV";
        return appLabel == null || appLabel.trim().isEmpty() ? "Aplikasi" : appLabel.trim();
    }

    private static LinearLayout.LayoutParams fullTop(Context context, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(context, topDp);
        return lp;
    }

    private void addFull(View child, int topDp) {
        addView(child, fullTop(getContext(), topDp));
    }

    private static void addTopTo(LinearLayout parent, View child, int topDp) {
        parent.addView(child, fullTop(parent.getContext(), topDp));
    }

    private static TextView keyButton(Context context, String text, float textSizeSp, int widthDp, int heightDp) {
        TextView tv = Ui.button(context, text, false);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
        tv.setPadding(0, 0, 0, 0);
        tv.setMinHeight(0);
        tv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(context, widthDp), Ui.dp(context, heightDp)));
        return tv;
    }

    private TextView makeGridKey(Context context, String text, int digit, boolean primary) {
        TextView key = Ui.button(context, text, primary);
        key.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
        key.setPadding(0, 0, 0, 0);
        key.setMinHeight(0);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = Ui.dp(context, 80);
        lp.height = Ui.dp(context, 44);
        lp.setMargins(Ui.dp(context, 4), Ui.dp(context, 4), Ui.dp(context, 4), Ui.dp(context, 4));
        key.setLayoutParams(lp);
        if (digit >= 0) {
            if (digit == 1) inputFirstKey = key;
            key.setOnClickListener(v -> appendDigit((char) ('0' + digit)));
        }
        return key;
    }

    // ------------------------------------------------------------- public API

    public void reset() {
        typed.setLength(0);
        inputError.setText("");
        updateInputDisplay();
        setMinutes(DEFAULT_MINUTES);
        showPickerPanel();
    }

    public int getMinutes() {
        return minutes;
    }

    public void focusDefault() {
        if (inputPanel.getVisibility() == View.VISIBLE && inputFirstKey != null) {
            inputFirstKey.requestFocus();
        } else {
            primaryButton.requestFocus();
        }
    }

    /** @return true when Back was consumed by the numeric input sub-panel. */
    public boolean handleBack() {
        if (inputPanel.getVisibility() == View.VISIBLE) {
            showPickerPanel();
            durationValue.requestFocus();
            return true;
        }
        return false;
    }

    // -------------------------------------------------------------- internals

    private void setMinutes(int value) {
        minutes = Math.max(MIN_MINUTES, Math.min(MAX_MINUTES, value));
        String name = scopeName();
        durationValue.setText(minutes + " menit");
        primaryButton.setText("Tambah Kuota " + name + " " + minutes + " Menit");
        untilButton.setText("Tambah Kuota " + name + " Sampai 24:00");
        for (int i = 0; i < PRESETS.length; i++) {
            String label = PRESETS[i] + " mnt";
            Ui.applyToggle(presetButtons[i], minutes == PRESETS[i], label, label);
        }
    }

    private void step(int delta) {
        setMinutes(minutes + delta);
    }

    private void showPickerPanel() {
        inputPanel.setVisibility(View.GONE);
        pickerPanel.setVisibility(View.VISIBLE);
    }

    private void showInputPanel() {
        typed.setLength(0);
        inputError.setText("");
        updateInputDisplay();
        pickerPanel.setVisibility(View.GONE);
        inputPanel.setVisibility(View.VISIBLE);
        post(() -> {
            if (inputFirstKey != null) inputFirstKey.requestFocus();
        });
    }

    private void updateInputDisplay() {
        if (typed.length() == 0) {
            inputDisplay.setText("15"); // placeholder
            inputDisplay.setTextColor(Ui.MUTED);
        } else {
            inputDisplay.setText(typed.toString());
            inputDisplay.setTextColor(Ui.ACCENT);
        }
    }

    private void appendDigit(char digit) {
        if (typed.length() >= 3) return;
        if (typed.length() == 0 && digit == '0') return;
        typed.append(digit);
        inputError.setText("");
        updateInputDisplay();
    }

    private void backspace() {
        if (typed.length() > 0) {
            typed.setLength(typed.length() - 1);
            inputError.setText("");
            updateInputDisplay();
        }
    }

    private void submitInput() {
        int value;
        if (typed.length() == 0) {
            value = DEFAULT_MINUTES;
        } else {
            try {
                value = Integer.parseInt(typed.toString());
            } catch (Exception e) {
                inputError.setText("Durasi tidak valid.");
                return;
            }
        }
        if (value < MIN_MINUTES || value > MAX_MINUTES) {
            inputError.setText("Durasi harus 1–720 menit.");
            return;
        }
        setMinutes(value);
        showPickerPanel();
        primaryButton.requestFocus();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (inputPanel.getVisibility() == View.VISIBLE) {
            int code = event.getKeyCode();
            int digit = -1;
            if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
                digit = code - KeyEvent.KEYCODE_0;
            } else if (code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9) {
                digit = code - KeyEvent.KEYCODE_NUMPAD_0;
            }
            if (digit >= 0) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) appendDigit((char) ('0' + digit));
                return true;
            }
            if (code == KeyEvent.KEYCODE_DEL) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) backspace();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }
}
