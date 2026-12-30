package com.mughni.jagatv;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;

/** Full-screen, focusable blocker window hosted by GuardService. */
public final class BlockerOverlay implements GrantOptionsView.Listener {
    public interface Listener {
        void onGoHome();
        /** global=true -> Tambah Kuota TV; global=false -> Tambah Kuota untuk pkg tersebut. */
        void onAddQuota(boolean global, String pkg, int minutes);
        void onQuotaUntilMidnight(boolean global, String pkg);
        void onSettingsUnlocked();
    }

    private enum Mode { MAIN, PIN, GRANT }

    private final Context ctx;
    private final WindowManager wm;
    private final Listener listener;
    private final GuardPrefs prefs;

    private FrameLayout root;
    private LinearLayout mainPanel;
    private LinearLayout pinPanel;
    private LinearLayout grantPanel;
    private GrantOptionsView grantView;
    private TextView appPill;
    private TextView titleView;
    private TextView bodyView;
    private TextView countdownView;
    private RandomPinView pinPad;
    private TextView primaryButton;
    private TextView homeButton;

    private boolean attached;
    private Mode mode = Mode.MAIN;
    private String currentPkg;
    private Policy.Decision currentDecision;
    private int wrongCount;
    private long lockoutUntil;

    public BlockerOverlay(Context context, Listener listener) {
        this.ctx = context.getApplicationContext();
        this.wm = (WindowManager) this.ctx.getSystemService(Context.WINDOW_SERVICE);
        this.listener = listener;
        this.prefs = GuardPrefs.get(this.ctx);
        build();
    }

    public boolean isShowing() {
        return attached;
    }

    private static boolean isGlobalReason(String reason) {
        return Policy.REASON_SCHEDULE.equals(reason) || Policy.REASON_TOTAL.equals(reason);
    }

    // ------------------------------------------------------------------ UI

    private void build() {
        BlockerRoot frame = new BlockerRoot(ctx);
        root = frame;
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF060D19, 0xFF0D1A2E, 0xFF101D34});
        root.setBackground(bg);
        root.setPadding(Ui.dp(ctx, 48), Ui.dp(ctx, 24), Ui.dp(ctx, 48), Ui.dp(ctx, 24));

        mainPanel = new LinearLayout(ctx);
        mainPanel.setOrientation(LinearLayout.VERTICAL);
        mainPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout.LayoutParams mainLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        mainLp.gravity = Gravity.CENTER;
        root.addView(mainPanel, mainLp);

        appPill = Ui.pill(ctx, "JAGATV · SCREEN TIME", Ui.WARN);
        appPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        mainPanel.addView(appPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        titleView = Ui.label(ctx, "Waktu menonton habis", 40f, Ui.TEXT, true);
        titleView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = Ui.dp(ctx, 18);
        mainPanel.addView(titleView, titleLp);

        bodyView = Ui.label(ctx, "", 18f, Ui.MUTED, false);
        bodyView.setGravity(Gravity.CENTER);
        bodyView.setLineSpacing(Ui.dp(ctx, 3), 1f);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(Ui.dp(ctx, 680),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = Ui.dp(ctx, 12);
        mainPanel.addView(bodyView, bodyLp);

        countdownView = Ui.label(ctx, "", 15f, Ui.WARN, true);
        countdownView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cdLp.topMargin = Ui.dp(ctx, 18);
        mainPanel.addView(countdownView, cdLp);

        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionLp.topMargin = Ui.dp(ctx, 26);

        primaryButton = Ui.button(ctx, "Minta Tambahan Waktu", true);
        primaryButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        primaryButton.setPadding(Ui.dp(ctx, 26), Ui.dp(ctx, 14), Ui.dp(ctx, 26), Ui.dp(ctx, 14));
        primaryButton.setOnClickListener(v -> showPinPanel());
        actions.addView(primaryButton);

        homeButton = Ui.button(ctx, "Ke Beranda", false);
        homeButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        homeButton.setPadding(Ui.dp(ctx, 26), Ui.dp(ctx, 14), Ui.dp(ctx, 26), Ui.dp(ctx, 14));
        LinearLayout.LayoutParams homeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        homeLp.leftMargin = Ui.dp(ctx, 14);
        homeButton.setOnClickListener(v -> listener.onGoHome());
        actions.addView(homeButton, homeLp);
        mainPanel.addView(actions, actionLp);

        TextView footerNote = Ui.label(ctx, "Minta bantuan orang tua untuk membuka kunci sementara.",
                13f, Ui.MUTED, false);
        footerNote.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = Ui.dp(ctx, 20);
        mainPanel.addView(footerNote, footLp);

        // PIN panel
        pinPanel = new LinearLayout(ctx);
        pinPanel.setOrientation(LinearLayout.VERTICAL);
        pinPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout.LayoutParams pinLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        pinLp.gravity = Gravity.CENTER;
        root.addView(pinPanel, pinLp);
        pinPad = new RandomPinView(ctx, "PIN Orang Tua",
                "Masukkan PIN untuk membuka kunci sementara", this::onPinEntered);
        pinPanel.addView(pinPad);
        // No on-screen Batal/Back button: RandomPinView owns the D-pad for PIN entry, so extra
        // controls below it would be unreachable. Remote Back still deletes a digit / cancels.
        pinPanel.setVisibility(View.GONE);

        // Grant panel: populated dynamically for the current scope (GLOBAL or APP only).
        grantPanel = new LinearLayout(ctx);
        grantPanel.setOrientation(LinearLayout.VERTICAL);
        grantPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout.LayoutParams grantLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        grantLp.gravity = Gravity.CENTER;
        root.addView(grantPanel, grantLp);
        grantPanel.setVisibility(View.GONE);
    }

    private final class BlockerRoot extends FrameLayout {
        BlockerRoot(Context context) { super(context); }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) handleOverlayBack();
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        @Override
        public void onWindowFocusChanged(boolean hasFocus) {
            super.onWindowFocusChanged(hasFocus);
            if (hasFocus && attached) focusCurrent();
        }
    }

    private void handleOverlayBack() {
        if (mode == Mode.GRANT) {
            if (grantView != null && grantView.handleBack()) return;
            showMainMode();
        } else if (mode == Mode.PIN) {
            if (pinPad != null && pinPad.handleBack()) return; // Back deletes the last digit first
            showMainMode();
        }
        // MAIN: Back is deliberately swallowed; the overlay cannot be dismissed with Back.
    }

    private void focusCurrent() {
        if (!attached) return;
        if (mode == Mode.MAIN) {
            primaryButton.requestFocus();
        } else if (mode == Mode.PIN) {
            pinPad.focusFirstDigit();
        } else if (grantView != null) {
            grantView.focusDefault();
        }
    }

    // -------------------------------------------------------------- control

    public void show(Policy.Decision decision, String pkg) {
        if (decision == null || !decision.blocked || pkg == null) {
            hide();
            return;
        }
        boolean pkgChanged = !pkg.equals(currentPkg);
        currentPkg = pkg;
        currentDecision = decision;
        if (!attached) {
            try {
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.START;
                lp.setTitle("JagaTV Blocker");
                wm.addView(root, lp);
                attached = true;
                mode = Mode.MAIN;
            } catch (Exception e) {
                attached = false;
                return;
            }
            applyMode(Mode.MAIN);
            updateContent();
            return;
        }
        if (pkgChanged && mode != Mode.MAIN) applyMode(Mode.MAIN);
        updateContent();
    }

    public void hide() {
        if (!attached) return;
        try {
            wm.removeView(root);
        } catch (Exception ignored) {
        }
        attached = false;
        currentPkg = null;
        currentDecision = null;
        mode = Mode.MAIN;
    }

    private void installGrantView() {
        grantPanel.removeAllViews();
        grantView = null;
        if (currentDecision == null || currentPkg == null) return;
        boolean global = isGlobalReason(currentDecision.reason);
        String appLabel = global ? null : AppCatalog.labelFor(ctx, currentPkg);
        grantView = new GrantOptionsView(ctx,
                global ? GrantOptionsView.Scope.GLOBAL : GrantOptionsView.Scope.APP,
                appLabel, this);
        grantPanel.addView(grantView, new LinearLayout.LayoutParams(
                Ui.dp(ctx, 680), ViewGroup.LayoutParams.WRAP_CONTENT));
        grantView.reset();
    }

    private void applyMode(Mode newMode) {
        mode = newMode;
        mainPanel.setVisibility(newMode == Mode.MAIN ? View.VISIBLE : View.GONE);
        pinPanel.setVisibility(newMode == Mode.PIN ? View.VISIBLE : View.GONE);
        grantPanel.setVisibility(newMode == Mode.GRANT ? View.VISIBLE : View.GONE);
        if (newMode == Mode.PIN) {
            pinPad.clearInput();
        } else if (newMode == Mode.GRANT) {
            installGrantView();
        }
        root.postDelayed(this::focusCurrent, 150L);
    }

    private void showMainMode() {
        applyMode(Mode.MAIN);
    }

    private void showPinPanel() {
        if (!prefs.hasPin()) return;
        if (currentDecision != null && Policy.REASON_PROTECTED.equals(currentDecision.reason)) {
            pinPad.setSubtitle("Masukkan PIN untuk membuka Pengaturan (berlaku sampai keluar dari Pengaturan)");
        } else {
            pinPad.setSubtitle("Masukkan PIN untuk menambah kuota");
        }
        applyMode(Mode.PIN);
    }

    private String onPinEntered(String pin) {
        long now = System.currentTimeMillis();
        if (now < lockoutUntil) {
            long sec = Math.max(1, (lockoutUntil - now) / 1000);
            return "Terlalu banyak percobaan. Coba lagi dalam " + sec + " detik.";
        }
        if (prefs.checkPin(pin)) {
            wrongCount = 0;
            if (currentDecision != null && Policy.REASON_PROTECTED.equals(currentDecision.reason)) {
                // Settings unlock is per visit; no quota and no timer.
                listener.onSettingsUnlocked();
                return null;
            }
            applyMode(Mode.GRANT);
            return null;
        }
        wrongCount++;
        if (wrongCount >= 5) {
            wrongCount = 0;
            lockoutUntil = now + 30_000L;
            return "PIN salah 5 kali. Tunggu 30 detik.";
        }
        return "PIN salah. Sisa percobaan: " + (5 - wrongCount);
    }

    // ------------------------------------------------- GrantOptionsView.Listener

    @Override
    public void onAddMinutes(int minutes) {
        if (currentDecision == null) return;
        boolean global = isGlobalReason(currentDecision.reason);
        String pkg = currentPkg;
        applyMode(Mode.MAIN);
        listener.onAddQuota(global, pkg, minutes);
    }

    @Override
    public void onUntilMidnight() {
        if (currentDecision == null) return;
        boolean global = isGlobalReason(currentDecision.reason);
        String pkg = currentPkg;
        applyMode(Mode.MAIN);
        listener.onQuotaUntilMidnight(global, pkg);
    }

    @Override
    public void onCancel() {
        showMainMode();
    }

    // ---------------------------------------------------------------- content

    private void updateContent() {
        if (currentDecision == null || currentPkg == null) return;
        String label = AppCatalog.labelFor(ctx, currentPkg);
        Policy.Decision d = currentDecision;
        boolean wholeTv = isGlobalReason(d.reason);
        // In whole-TV lockout there is nowhere to go on the TV: hide the Home escape button.
        if (homeButton != null) homeButton.setVisibility(wholeTv ? View.GONE : View.VISIBLE);
        if (Policy.REASON_PROTECTED.equals(d.reason)) {
            primaryButton.setText("Buka dengan PIN Orang Tua");
            appPill.setText("PENGATURAN DIKUNCI");
            titleView.setText("Pengaturan dikunci");
            bodyView.setText("Pengaturan Android TV meminta PIN setiap kali masuk. Setelah keluar atau menekan Home, masuk lagi harus PIN lagi.");
            countdownView.setText("Khusus orang tua");
            countdownView.setTextColor(Ui.WARN);
        } else if (Policy.REASON_SCHEDULE.equals(d.reason)) {
            primaryButton.setText("Minta Tambahan Waktu");
            appPill.setText("TV DIKUNCI · JAM MENONTON");
            titleView.setText("TV dikunci — di luar jam menonton");
            bodyView.setText("Seluruh TV dikunci, termasuk beranda, TV, dan semua aplikasi. Minta bantuan orang tua untuk membuka sementara.");
            countdownView.setText(nextOpenText());
            countdownView.setTextColor(Ui.WARN);
        } else if (Policy.REASON_APP.equals(d.reason)) {
            primaryButton.setText("Minta Tambahan Waktu");
            int limit = prefs.getAppLimitMin(currentPkg);
            appPill.setText("BATAS APLIKASI · " + label.toUpperCase(java.util.Locale.US));
            titleView.setText("Batas aplikasi tercapai");
            bodyView.setText(label + " sudah mencapai batas " + limit + " menit hari ini.");
            countdownView.setText("Batas aplikasi direset tengah malam");
            countdownView.setTextColor(Ui.WARN);
        } else {
            primaryButton.setText("Minta Tambahan Waktu");
            long budget = prefs.getDailyBudgetMin() * 60L + prefs.getExtraTodaySec();
            appPill.setText("WAKTU TV HABIS");
            titleView.setText("Waktu TV habis");
            bodyView.setText("Kuota menonton seluruh TV hari ini sudah terpakai. TV dikunci sampai besok, atau minta tambahan waktu.");
            countdownView.setText("Terpakai " + Fmt.duration(prefs.getTotalUsage()) + " dari " + Fmt.duration(budget));
            countdownView.setTextColor(Ui.DANGER);
        }
    }

    private String nextOpenText() {
        Calendar now = Calendar.getInstance();
        boolean weekend = Policy.isWeekend(now);
        int start = weekend ? prefs.getWeekendStart() : prefs.getWeekdayStart();
        int end = weekend ? prefs.getWeekendEnd() : prefs.getWeekdayEnd();
        int minute = Policy.minuteOfDay(now);
        String clock = Fmt.clock(start);
        if (start == end) return "Jam menonton: sepanjang hari";
        if (start < end && minute >= end) return "Dibuka besok pukul " + clock;
        return "Dibuka hari ini pukul " + clock;
    }
}
