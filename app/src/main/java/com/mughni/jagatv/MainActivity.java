package com.mughni.jagatv;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Single-screen TV dashboard: PIN gate, summary, schedules, app rules and night mode. */
public class MainActivity extends Activity {
    private static final String[] TAB_NAMES = {"Ringkasan", "Jadwal & Kuota", "Aplikasi", "Mode Malam"};
    private static final int[] QUOTA_PRESETS = {60, 120, 180, 240};

    private GuardPrefs prefs;
    private Handler handler;
    private FrameLayout root;

    private LinearLayout dashboardRoot;
    private FrameLayout contentContainer;
    private final TextView[] tabButtons = new TextView[4];
    private int currentTab = 0;
    private boolean dashboardShown = false;
    private boolean changingPin = false;
    private boolean tickerRunning = false;
    private long pinLockoutUntil = 0;
    private int wrongPinAttempts = 0;

    private RandomPinView gatePinPad;
    private String pendingSetupPin;
    private List<AppCatalog.AppInfo> apps;
    private FrameLayout grantModal;
    private GrantOptionsView grantView;

    // Header
    private TextView headerClock;
    private TextView headerStatus;

    // Summary tab
    private TextView sumRemaining;
    private TextView sumUsed;
    private TextView sumBonus;
    private TextView sumSchedule;
    private ProgressBar sumProgress;
    private TextView sumNightStatus;
    private TextView sumNightDetail;
    private TextView sumCurrent;
    private TextView enabledToggle;
    private TextView endBypassBtn;
    private TextView quotaHelpBtn;
    private LinearLayout summaryAppCard;
    private final Map<String, TextView> summaryAppRemainingViews = new LinkedHashMap<>();

    // Schedule & quota tab
    private TextView schedToggle;
    private TextView schedSummary;
    private TextView schedNow;
    private TextView quotaToggle;
    private LinearLayout quotaLimitBox;
    private TextView quotaValueView;
    private final TextView[] quotaPresetButtons = new TextView[QUOTA_PRESETS.length];
    private int quotaCurrent = 120;

    // Apps tab
    private TextView appsCount;
    private final Map<String, TextView> appRemainingViews = new LinkedHashMap<>();

    // Night tab
    private TextView nightToggle;
    private TextView nightSummary;
    private TextView nightNow;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            tickUi();
            if (dashboardShown && tickerRunning) handler.postDelayed(this, 1000L);
        }
    };

    // ------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = GuardPrefs.get(this);
        apps = AppCatalog.getApps(this);
        handler = new Handler(Looper.getMainLooper());
        GuardService.start(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);
        showGate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (dashboardShown) {
            selectTab(currentTab, true);
            startTicker();
        }
    }

    @Override
    protected void onPause() {
        dismissGrantModal();
        stopTicker();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopTicker();
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (dashboardShown) showGate();
    }

    @Override
    public void onBackPressed() {
        if (grantModal != null) {
            if (grantView != null && grantView.handleBack()) return;
            dismissGrantModal();
        } else if (!dashboardShown && gatePinPad != null && gatePinPad.handleBack()) {
            return;
        } else if (changingPin) {
            changingPin = false;
            showDashboard();
        } else if (!dashboardShown) {
            moveTaskToBack(true);
        } else if (currentTab != 0) {
            selectTab(0, true);
        } else {
            moveTaskToBack(true);
        }
    }

    private void startTicker() {
        if (tickerRunning) return;
        tickerRunning = true;
        handler.post(tickRunnable);
    }

    private void stopTicker() {
        tickerRunning = false;
        if (handler != null) handler.removeCallbacks(tickRunnable);
    }

    private void tickUi() {
        refreshHeader();
        if (currentTab == 0) refreshSummary();
        else if (currentTab == 1) refreshScheduleDynamic();
        else if (currentTab == 2) updateAppsRemainingViews();
        else if (currentTab == 3) refreshNightDynamic();
    }

    // -------------------------------------------------------------- PIN gate

    private void showGate() {
        dashboardShown = false;
        changingPin = false;
        stopTicker();
        clearTabRefs();
        grantModal = null;
        grantView = null;
        root.removeAllViews();

        LinearLayout gate = new LinearLayout(this);
        gate.setOrientation(LinearLayout.VERTICAL);
        gate.setGravity(Gravity.CENTER_HORIZONTAL);
        gate.setPadding(Ui.dp(this, 28), Ui.dp(this, 14), Ui.dp(this, 28), Ui.dp(this, 14));
        root.addView(gate, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView brand = Ui.label(this, "JagaTV", 34f, Ui.ACCENT, true);
        brand.setGravity(Gravity.CENTER);
        gate.addView(brand);

        TextView tagline = Ui.label(this, "Screen time & mode malam untuk TV keluarga", 14f, Ui.MUTED, false);
        tagline.setGravity(Gravity.CENTER);
        addTop(gate, tagline, 6);

        if (prefs.hasPin()) {
            gatePinPad = new RandomPinView(this, "Masukkan PIN Orang Tua",
                    "JagaTV terkunci. Masukkan PIN untuk membuka pengaturan.", this::onGatePin);
        } else {
            pendingSetupPin = null;
            gatePinPad = new RandomPinView(this, "Buat PIN Orang Tua",
                    "Pilih 4 digit PIN untuk mengunci pengaturan JagaTV.", this::onSetupPin);
        }
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pinLp.topMargin = Ui.dp(this, 16);
        gate.addView(gatePinPad, pinLp);
    }

    private String onGatePin(String pin) {
        long now = System.currentTimeMillis();
        if (now < pinLockoutUntil) {
            long sec = Math.max(1, (pinLockoutUntil - now) / 1000L);
            return "Terlalu banyak percobaan. Tunggu " + sec + " detik.";
        }
        if (prefs.checkPin(pin)) {
            wrongPinAttempts = 0;
            root.post(this::showDashboard);
            return null;
        }
        wrongPinAttempts++;
        if (wrongPinAttempts >= 5) {
            wrongPinAttempts = 0;
            pinLockoutUntil = now + 30_000L;
            return "PIN salah 5 kali. Tunggu 30 detik.";
        }
        return "PIN salah. Coba lagi.";
    }

    private void showChangePinGate() {
        changingPin = true;
        dashboardShown = false;
        stopTicker();
        clearTabRefs();
        grantModal = null;
        grantView = null;
        root.removeAllViews();

        LinearLayout gate = new LinearLayout(this);
        gate.setOrientation(LinearLayout.VERTICAL);
        gate.setGravity(Gravity.CENTER_HORIZONTAL);
        gate.setPadding(Ui.dp(this, 28), Ui.dp(this, 14), Ui.dp(this, 28), Ui.dp(this, 14));
        root.addView(gate, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView brand = Ui.label(this, "JagaTV", 34f, Ui.ACCENT, true);
        brand.setGravity(Gravity.CENTER);
        gate.addView(brand);
        TextView tagline = Ui.label(this, "Ubah PIN pengaturan · Back untuk batal", 14f, Ui.MUTED, false);
        tagline.setGravity(Gravity.CENTER);
        addTop(gate, tagline, 6);

        pendingSetupPin = null;
        gatePinPad = new RandomPinView(this, "Ubah PIN Orang Tua",
                "Masukkan 4 digit PIN baru.", this::onChangePin);
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pinLp.topMargin = Ui.dp(this, 16);
        gate.addView(gatePinPad, pinLp);
    }

    private String onChangePin(String pin) {
        if (pendingSetupPin == null) {
            pendingSetupPin = pin;
            gatePinPad.setTitle("Ulangi PIN Baru");
            gatePinPad.setSubtitle("Masukkan sekali lagi 4 digit PIN baru.");
            return null;
        }
        if (!pendingSetupPin.equals(pin)) {
            pendingSetupPin = null;
            gatePinPad.setTitle("Ubah PIN Orang Tua");
            gatePinPad.setSubtitle("PIN tidak sama. Masukkan 4 digit PIN baru.");
            return "PIN tidak sama. Mulai lagi.";
        }
        prefs.setPin(pin);
        pendingSetupPin = null;
        changingPin = false;
        Toast.makeText(this, "PIN berhasil diubah.", Toast.LENGTH_SHORT).show();
        root.post(this::showDashboard);
        return null;
    }

    private String onSetupPin(String pin) {
        if (pendingSetupPin == null) {
            pendingSetupPin = pin;
            gatePinPad.setTitle("Ulangi PIN Orang Tua");
            gatePinPad.setSubtitle("Masukkan sekali lagi 4 digit PIN yang sama.");
            return null;
        }
        if (!pendingSetupPin.equals(pin)) {
            pendingSetupPin = null;
            gatePinPad.setTitle("Buat PIN Orang Tua");
            gatePinPad.setSubtitle("Pilih 4 digit PIN untuk mengunci pengaturan JagaTV.");
            return "PIN tidak sama. Mulai lagi.";
        }
        prefs.setPin(pin);
        pendingSetupPin = null;
        root.post(this::showDashboard);
        return null;
    }

    // --------------------------------------------------------------- dashboard

    private void showDashboard() {
        pendingSetupPin = null;
        changingPin = false;
        wrongPinAttempts = 0;
        grantModal = null;
        grantView = null;
        root.removeAllViews();
        buildDashboard();
        root.addView(dashboardRoot, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dashboardShown = true;
        selectTab(0, true);
        refreshHeader();
        startTicker();
    }

    private void buildDashboard() {
        dashboardRoot = new LinearLayout(this);
        dashboardRoot.setOrientation(LinearLayout.VERTICAL);
        dashboardRoot.setBackgroundColor(Ui.BG);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 32), Ui.dp(this, 16), Ui.dp(this, 32), Ui.dp(this, 6));

        View bar = new View(this);
        bar.setBackground(Ui.round(Ui.ACCENT, 3f, this));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(Ui.dp(this, 5), Ui.dp(this, 26));
        barLp.rightMargin = Ui.dp(this, 12);
        header.addView(bar, barLp);

        TextView title = Ui.label(this, "JagaTV", 24f, Ui.TEXT, true);
        header.addView(title);

        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        headerClock = Ui.label(this, "--:--", 13f, Ui.MUTED, true);
        LinearLayout.LayoutParams clockLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clockLp.rightMargin = Ui.dp(this, 12);
        header.addView(headerClock, clockLp);

        headerStatus = Ui.pill(this, "…", Ui.MUTED);
        headerStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        header.addView(headerStatus);
        dashboardRoot.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Tabs
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(Ui.dp(this, 32), Ui.dp(this, 6), Ui.dp(this, 32), Ui.dp(this, 6));
        for (int i = 0; i < 4; i++) {
            final int index = i;
            TextView tab = Ui.toggle(this, i == 0, TAB_NAMES[i], TAB_NAMES[i]);
            tab.setPadding(Ui.dp(this, 18), Ui.dp(this, 9), Ui.dp(this, 18), Ui.dp(this, 9));
            tab.setMinHeight(Ui.dp(this, 42));
            tab.setOnClickListener(v -> selectTab(index, true));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 9);
            tabs.addView(tab, lp);
            tabButtons[i] = tab;
        }
        dashboardRoot.addView(tabs, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        contentContainer = new FrameLayout(this);
        dashboardRoot.addView(contentContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    private void applyTabStyles() {
        for (int i = 0; i < 4; i++) {
            if (tabButtons[i] != null) {
                Ui.applyToggle(tabButtons[i], i == currentTab, TAB_NAMES[i], TAB_NAMES[i]);
            }
        }
    }

    private void selectTab(int index, boolean focusTab) {
        if (contentContainer == null) return;
        currentTab = index;
        applyTabStyles();
        clearTabRefs();
        contentContainer.removeAllViews();

        View view;
        if (index == 0) view = buildSummaryTab();
        else if (index == 1) view = buildScheduleTab();
        else if (index == 2) view = buildAppsTab();
        else view = buildNightTab();
        contentContainer.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        refreshHeader();
        if (index == 0) refreshSummary();
        else if (index == 1) refreshScheduleDynamic();
        else if (index == 3) refreshNightDynamic();

        if (focusTab) {
            final TextView tab = tabButtons[index];
            contentContainer.post(() -> {
                if (tab != null && dashboardShown) tab.requestFocus();
            });
        }
    }

    private void clearTabRefs() {
        sumRemaining = null;
        sumUsed = null;
        sumBonus = null;
        sumSchedule = null;
        sumProgress = null;
        sumNightStatus = null;
        sumNightDetail = null;
        sumCurrent = null;
        enabledToggle = null;
        endBypassBtn = null;
        quotaHelpBtn = null;
        summaryAppCard = null;
        summaryAppRemainingViews.clear();
        schedToggle = null;
        schedSummary = null;
        schedNow = null;
        quotaToggle = null;
        quotaLimitBox = null;
        quotaValueView = null;
        for (int i = 0; i < quotaPresetButtons.length; i++) quotaPresetButtons[i] = null;
        appsCount = null;
        appRemainingViews.clear();
        nightToggle = null;
        nightSummary = null;
        nightNow = null;
    }

    // ---------------------------------------------------------------- helpers

    private static final class Tab {
        ScrollView scroll;
        LinearLayout col;
    }

    private Tab newTab() {
        Tab t = new Tab();
        t.scroll = new ScrollView(this);
        t.scroll.setFillViewport(true);
        t.scroll.setVerticalScrollBarEnabled(false);
        t.scroll.setClipToPadding(false);
        t.scroll.setPadding(Ui.dp(this, 32), Ui.dp(this, 8), Ui.dp(this, 32), Ui.dp(this, 26));
        t.col = new LinearLayout(this);
        t.col.setOrientation(LinearLayout.VERTICAL);
        t.col.setFocusable(false);
        t.scroll.addView(t.col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }

    private static void addTop(LinearLayout parent, View child, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(parent.getContext(), topDp);
        parent.addView(child, lp);
    }

    private TextView headerTitle(String text) {
        TextView tv = Ui.label(this, text, 22f, Ui.TEXT, true);
        return tv;
    }

    private TextView paragraph(String text, float sizeSp, int color) {
        TextView tv = Ui.label(this, text, sizeSp, color, false);
        tv.setLineSpacing(Ui.dp(this, 3), 1f);
        return tv;
    }

    private TextView errorBtn(String text) {
        return Ui.button(this, text, false);
    }

    private interface IntSetter {
        void set(int value);
    }

    private interface IntLabeler {
        String label(int value);
    }

    private LinearLayout makeStepper(String title, int initial, int step, int min, int max,
                                     boolean wrap, IntLabeler labeler, IntSetter onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView label = Ui.label(this, title, 16f, Ui.TEXT, false);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final int[] current = {initial};
        TextView minus = Ui.button(this, "−", false);
        minus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        minus.setPadding(0, 0, 0, 0);
        minus.setMinHeight(0);
        row.addView(minus, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 44)));

        TextView value = Ui.label(this, labeler.label(initial), 16f, Ui.ACCENT, true);
        value.setGravity(Gravity.CENTER);
        row.addView(value, new LinearLayout.LayoutParams(Ui.dp(this, 124), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView plus = Ui.button(this, "+", false);
        plus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        plus.setPadding(0, 0, 0, 0);
        plus.setMinHeight(0);
        row.addView(plus, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 44)));

        minus.setOnClickListener(v -> {
            int next;
            if (wrap) next = ((current[0] - step) % 1440 + 1440) % 1440;
            else next = Math.max(min, current[0] - step);
            current[0] = next;
            value.setText(labeler.label(next));
            onChange.set(next);
        });
        plus.setOnClickListener(v -> {
            int next;
            if (wrap) next = (current[0] + step) % 1440;
            else next = Math.min(max, current[0] + step);
            current[0] = next;
            value.setText(labeler.label(next));
            onChange.set(next);
        });
        return row;
    }

    private String rangeText(int start, int end) {
        if (Policy.clampMinute(start) == Policy.clampMinute(end)) return "sepanjang hari";
        String base = Fmt.clock(start) + "–" + Fmt.clock(end);
        if (Policy.clampMinute(start) > Policy.clampMinute(end)) base += " (lewat tengah malam)";
        return base;
    }

    private void refreshHeader() {
        if (headerClock == null || headerStatus == null) return;
        headerClock.setText(new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
        boolean usage = PermissionHelper.hasUsageAccess(this);
        boolean overlay = PermissionHelper.hasOverlay(this);
        if (!prefs.isEnabled()) {
            Ui.setPill(headerStatus, "DIJEDA", Ui.MUTED);
        } else if (usage && overlay) {
            Ui.setPill(headerStatus, "AKTIF", Ui.ACCENT);
        } else {
            Ui.setPill(headerStatus, "PERLU IZIN", Ui.WARN);
        }
    }

    // ----------------------------------------------------------- summary tab

    private View buildSummaryTab() {
        Tab t = newTab();
        LinearLayout col = t.col;

        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout c1 = Ui.card(this);
        LinearLayout.LayoutParams c1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        c1Lp.rightMargin = Ui.dp(this, 8);
        cards.addView(c1, c1Lp);

        c1.addView(Ui.label(this, "SISA WAKTU HARI INI", 12f, Ui.MUTED, true));
        sumRemaining = Ui.label(this, "—", 36f, Ui.TEXT, true);
        addTop(c1, sumRemaining, 8);
        sumBonus = Ui.label(this, "", 12f, Ui.WARN, true);
        addTop(c1, sumBonus, 3);
        sumBonus.setVisibility(View.GONE);

        sumProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        sumProgress.setMax(1000);
        sumProgress.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
        sumProgress.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF22304D));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 8));
        pbLp.topMargin = Ui.dp(this, 12);
        c1.addView(sumProgress, pbLp);

        sumUsed = Ui.label(this, "", 13f, Ui.MUTED, false);
        addTop(c1, sumUsed, 9);
        sumSchedule = Ui.label(this, "", 13f, Ui.ACCENT, true);
        addTop(c1, sumSchedule, 6);

        LinearLayout c2 = Ui.card(this);
        LinearLayout.LayoutParams c2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        c2Lp.leftMargin = Ui.dp(this, 8);
        cards.addView(c2, c2Lp);

        c2.addView(Ui.label(this, "MODE MALAM", 12f, Ui.MUTED, true));
        sumNightStatus = Ui.label(this, "—", 30f, Ui.TEXT, true);
        addTop(c2, sumNightStatus, 10);
        sumNightDetail = Ui.label(this, "", 13f, Ui.MUTED, false);
        sumNightDetail.setLineSpacing(Ui.dp(this, 3), 1f);
        addTop(c2, sumNightDetail, 8);

        addTop(col, cards, 4);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        enabledToggle = Ui.toggle(this, prefs.isEnabled(), "Perlindungan Aktif", "Aktifkan Perlindungan");
        enabledToggle.setOnClickListener(v -> toggleEnabled());
        actions.addView(enabledToggle);

        quotaHelpBtn = Ui.button(this, "Tambah Kuota TV", false);
        quotaHelpBtn.setOnClickListener(v -> showGrantModal(true, null));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.leftMargin = Ui.dp(this, 10);
        actions.addView(quotaHelpBtn, hLp);

        endBypassBtn = Ui.button(this, "Akhiri Tambahan TV", false);
        endBypassBtn.setOnClickListener(v -> endGlobalAddition());
        endBypassBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams ebLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ebLp.leftMargin = Ui.dp(this, 10);
        actions.addView(endBypassBtn, ebLp);

        TextView changePinBtn = Ui.button(this, "Ubah PIN", false);
        changePinBtn.setOnClickListener(v -> showChangePinGate());
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpLp.leftMargin = Ui.dp(this, 10);
        actions.addView(changePinBtn, cpLp);
        addTop(col, actions, 14);

        LinearLayout currentCard = Ui.card(this);
        currentCard.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        LinearLayout currentRow = new LinearLayout(this);
        currentRow.setOrientation(LinearLayout.HORIZONTAL);
        currentRow.setGravity(Gravity.CENTER_VERTICAL);
        currentRow.addView(Ui.pill(this, "SEKARANG", Ui.MUTED));
        sumCurrent = Ui.label(this, "", 14f, Ui.TEXT, true);
        LinearLayout.LayoutParams curLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        curLp.leftMargin = Ui.dp(this, 12);
        currentRow.addView(sumCurrent, curLp);
        currentCard.addView(currentRow);
        addTop(col, currentCard, 12);

        // Compact list: remaining quota for every Dibatasi app (hidden when none).
        summaryAppRemainingViews.clear();
        summaryAppCard = Ui.card(this);
        summaryAppCard.setPadding(Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 14));
        summaryAppCard.addView(Ui.label(this, "SISA KUOTA APLIKASI", 12f, Ui.MUTED, true));
        if (apps != null) {
            for (AppCatalog.AppInfo info : apps) {
                if (AppCatalog.isProtectedPackage(info.pkg)) continue;
                if (!prefs.isLimited(info.pkg) || prefs.getAppLimitMin(info.pkg) <= 0) continue;
                LinearLayout appRow = new LinearLayout(this);
                appRow.setOrientation(LinearLayout.HORIZONTAL);
                appRow.setGravity(Gravity.CENTER_VERTICAL);
                appRow.addView(Ui.label(this, info.label, 14f, Ui.TEXT, true),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView remView = Ui.label(this, "", 14f, Ui.ACCENT_BRIGHT, true);
                appRow.addView(remView);
                LinearLayout.LayoutParams appRowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                appRowLp.topMargin = Ui.dp(this, 8);
                summaryAppCard.addView(appRow, appRowLp);
                summaryAppRemainingViews.put(info.pkg, remView);
            }
        }
        if (summaryAppRemainingViews.isEmpty()) {
            summaryAppCard.setVisibility(View.GONE);
        }
        addTop(col, summaryAppCard, 12);

        LinearLayout perm = Ui.card(this);
        perm.addView(Ui.label(this, "Izin & layanan", 17f, Ui.TEXT, true));
        TextView permDesc = paragraph("Diperlukan agar pembatasan berjalan andal. Pengaturan TV selalu dikunci dan meminta PIN setiap kali masuk; tombol Atur di sini membuka Pengaturan untuk kunjungan ini saja (tanpa jatah waktu). Jika TV tidak punya layar izin tersebut, aplikasi membuka Pengaturan utama + petunjuk.", 13f, Ui.MUTED);
        addTop(perm, permDesc, 5);

        boolean usage = PermissionHelper.hasUsageAccess(this);
        // Re-check usage with refresh below; initial row values are updated when tab is rebuilt.
        perm.addView(permissionRow("Akses penggunaan", "Membaca aplikasi yang sedang dibuka (cadangan bila aksesibilitas mati).",
                usage, "Atur", () -> PermissionHelper.openUsageSettings(this)));
        perm.addView(permissionRow("Tampil di atas aplikasi lain", "Menampilkan layar blokir dan efek redup mode malam.",
                PermissionHelper.hasOverlay(this), "Atur", () -> PermissionHelper.openOverlaySettings(this)));
        perm.addView(permissionRow("Aksesibilitas", "Deteksi perpindahan aplikasi real-time dan aktivitas tombol remote.",
                PermissionHelper.isAccessibilityEnabled(this), "Atur", () -> PermissionHelper.openAccessibilitySettings(this)));
        perm.addView(permissionRow("Admin perangkat", "Disarankan. Menidurkan TV otomatis saat idle di mode malam.",
                PermissionHelper.isAdminActive(this), "Atur", () -> PermissionHelper.openAdminSettings(this)));
        addTop(col, perm, 12);

        TextView footer = Ui.label(this, "Kuota direset otomatis tengah malam · JagaTV 0.1.0", 12f, Ui.MUTED, false);
        addTop(col, footer, 12);

        return t.scroll;
    }

    private LinearLayout permissionRow(String title, String desc, boolean ok, String buttonText, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.label(this, title, 15f, Ui.TEXT, true));
        TextView descView = Ui.label(this, desc, 12f, Ui.MUTED, false);
        descView.setLineSpacing(Ui.dp(this, 2), 1f);
        addTop(texts, descView, 3);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView status = Ui.pill(this, ok ? "Siap" : "Belum", ok ? Ui.ACCENT : Ui.WARN);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.leftMargin = Ui.dp(this, 12);
        row.addView(status, sLp);

        TextView btn = Ui.button(this, buttonText, false);
        btn.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        btn.setMinHeight(Ui.dp(this, 40));
        btn.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.leftMargin = Ui.dp(this, 10);
        row.addView(btn, bLp);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Ui.dp(this, 10);
        row.setLayoutParams(rowLp);
        return row;
    }

    private boolean appFreeToday(String pkg) {
        return System.currentTimeMillis() < prefs.getAppFreeUntil(pkg);
    }

    private long appRemainingSec(String pkg) {
        return Policy.appRemainingSec(prefs.getAppLimitMin(pkg), prefs.getAppExtraTodaySec(pkg),
                prefs.getUsage(pkg), appFreeToday(pkg));
    }

    private int appRemainingColor(String pkg) {
        if (appFreeToday(pkg)) return Ui.ACCENT_BRIGHT;
        long rem = appRemainingSec(pkg);
        if (rem <= 0) return Ui.DANGER;
        if (rem <= 15 * 60L) return Ui.WARN;
        return Ui.ACCENT_BRIGHT;
    }

    private String appRemainingShort(String pkg) {
        if (appFreeToday(pkg)) return "Bebas s.d. 24:00";
        long rem = appRemainingSec(pkg);
        return rem <= 0 ? "Habis" : "Sisa " + Fmt.duration(rem);
    }

    private String appRemainingLong(String pkg) {
        if (!prefs.isLimited(pkg) || prefs.getAppLimitMin(pkg) <= 0) {
            return "Ikut aturan TV · tanpa batas khusus";
        }
        if (appFreeToday(pkg)) return "Sisa hari ini: Bebas sampai 24:00";
        long rem = appRemainingSec(pkg);
        if (rem <= 0) return "Sisa hari ini: Habis";
        long bonusMin = prefs.getAppExtraTodaySec(pkg) / 60L;
        String text = "Sisa hari ini: " + Fmt.duration(rem);
        if (bonusMin > 0) text += " · batas " + prefs.getAppLimitMin(pkg) + "+" + bonusMin + " mnt";
        return text;
    }

    private void updateSummaryAppRemainingViews() {
        for (Map.Entry<String, TextView> e : summaryAppRemainingViews.entrySet()) {
            e.getValue().setText(appRemainingShort(e.getKey()));
            e.getValue().setTextColor(appRemainingColor(e.getKey()));
        }
    }

    private void updateAppsRemainingViews() {
        for (Map.Entry<String, TextView> e : appRemainingViews.entrySet()) {
            String pkg = e.getKey();
            TextView tv = e.getValue();
            tv.setText(appRemainingLong(pkg));
            tv.setTextColor((prefs.isLimited(pkg) && prefs.getAppLimitMin(pkg) > 0)
                    ? appRemainingColor(pkg) : Ui.MUTED);
        }
    }

    private void setQuotaValue(int minutes) {
        int v = Math.max(15, Math.min(720, minutes));
        quotaCurrent = v;
        prefs.setDailyBudgetMin(v);
        if (quotaValueView != null) quotaValueView.setText(v + " mnt");
        for (int i = 0; i < QUOTA_PRESETS.length; i++) {
            if (quotaPresetButtons[i] == null) continue;
            String label = QUOTA_PRESETS[i] + " mnt";
            Ui.applyToggle(quotaPresetButtons[i], QUOTA_PRESETS[i] == v, label, label);
        }
        GuardRuntime.updateInteraction();
        GuardRuntime.requestEvaluate();
    }

    private void refreshQuotaControls() {
        boolean on = prefs.isQuotaEnabled();
        if (quotaLimitBox != null) quotaLimitBox.setVisibility(on ? View.VISIBLE : View.GONE);
        if (quotaToggle != null) {
            Ui.applyToggle(quotaToggle, on, "Kuota harian: AKTIF", "Kuota harian: MATI");
        }
    }

    private void refreshSummary() {
        if (sumRemaining == null) return;
        prefs.ensureDay();
        Calendar cal = Calendar.getInstance();
        long now = System.currentTimeMillis();
        boolean globalOverride = prefs.isEnabled() && now < prefs.getGlobalOverrideUntil();
        if (endBypassBtn != null) {
            endBypassBtn.setVisibility(now < prefs.getGlobalOverrideUntil() ? View.VISIBLE : View.GONE);
        }

        long budget = prefs.getDailyBudgetMin() * 60L + prefs.getExtraTodaySec();
        long used = prefs.getTotalUsage();
        long remaining = Math.max(0, budget - used);
        boolean quotaEnabled = prefs.isQuotaEnabled();
        if (quotaHelpBtn != null) {
            quotaHelpBtn.setVisibility(quotaEnabled ? View.VISIBLE : View.GONE);
        }
        if (!quotaEnabled) {
            sumRemaining.setText("Tanpa batas");
            sumRemaining.setTextColor(Ui.TEXT);
            sumProgress.setVisibility(View.GONE);
            sumUsed.setText("Terpakai " + Fmt.duration(used) + " hari ini · kuota harian nonaktif");
        } else {
            sumRemaining.setText(Fmt.duration(remaining));
            if (remaining <= 300) sumRemaining.setTextColor(Ui.DANGER);
            else if (remaining <= 900) sumRemaining.setTextColor(Ui.WARN);
            else sumRemaining.setTextColor(Ui.TEXT);
            sumProgress.setVisibility(View.VISIBLE);
            sumProgress.setProgress((int) Math.min(1000, budget <= 0 ? 1000 : (used * 1000L / budget)));
            sumUsed.setText("Terpakai " + Fmt.duration(used) + " dari " + Fmt.duration(budget)
                    + " · kuota dasar " + prefs.getDailyBudgetMin() + " mnt");
        }
        long extra = prefs.getExtraTodaySec();
        if (quotaEnabled && extra > 0) {
            sumBonus.setVisibility(View.VISIBLE);
            sumBonus.setText("+" + Fmt.duration(extra) + " bonus hari ini");
        } else {
            sumBonus.setVisibility(View.GONE);
        }

        if (globalOverride) {
            long left = (prefs.getGlobalOverrideUntil() - now + 999L) / 1000L;
            sumSchedule.setText("Tambahan TV aktif · sisa " + Fmt.duration(left) + " (limit aplikasi terpisah)");
            sumSchedule.setTextColor(Ui.ACCENT);
        } else if (quotaEnabled && remaining <= 0 && prefs.isEnabled()) {
            sumSchedule.setText("Kuota TV habis · seluruh TV dikunci sampai tengah malam");
            sumSchedule.setTextColor(Ui.DANGER);
        } else if (!prefs.isScheduleEnabled()) {
            sumSchedule.setText("Jadwal jam menonton: nonaktif · TV bebas");
            sumSchedule.setTextColor(Ui.MUTED);
        } else {
            boolean within = Policy.isWithinSchedule(cal, true,
                    prefs.getWeekdayStart(), prefs.getWeekdayEnd(),
                    prefs.getWeekendStart(), prefs.getWeekendEnd());
            if (within) {
                int end = Policy.isWeekend(cal) ? prefs.getWeekendEnd() : prefs.getWeekdayEnd();
                int start = Policy.isWeekend(cal) ? prefs.getWeekendStart() : prefs.getWeekdayStart();
                boolean allDay = Policy.clampMinute(start) == Policy.clampMinute(end);
                sumSchedule.setText(allDay ? "TV bebas · jam menonton sepanjang hari"
                        : "TV bebas · jam menonton berakhir " + Fmt.clock(end));
                sumSchedule.setTextColor(Ui.ACCENT);
            } else {
                sumSchedule.setText("Seluruh TV dikunci · " + nextOpenText(cal));
                sumSchedule.setTextColor(Ui.WARN);
            }
        }

        // Night card
        int minute = Policy.minuteOfDay(cal);
        boolean preview = SystemClock.elapsedRealtime() < GuardRuntime.previewUntil;
        boolean inNight = prefs.isNightEnabled() && Policy.inWindow(minute,
                prefs.getNightStart(), prefs.getNightEnd());
        String nightCap = "Volume ≤ " + prefs.getVolumeCap() + "% · redup " + prefs.getDimPercent()
                + "% · tidur " + (prefs.getIdleMin() == 0 ? "nonaktif" : prefs.getIdleMin() + " mnt");
        String prefix;
        if (preview) {
            sumNightStatus.setText("Menguji");
            sumNightStatus.setTextColor(Ui.ACCENT);
            prefix = "Uji mode malam 10 detik";
        } else if (!prefs.isEnabled()) {
            sumNightStatus.setText("Dijeda");
            sumNightStatus.setTextColor(Ui.MUTED);
            prefix = "Aktifkan perlindungan untuk menerapkan";
        } else if (!prefs.isNightEnabled()) {
            sumNightStatus.setText("Nonaktif");
            sumNightStatus.setTextColor(Ui.MUTED);
            prefix = "Aktifkan di tab Mode Malam";
        } else if (inNight) {
            sumNightStatus.setText("Aktif");
            sumNightStatus.setTextColor(Ui.ACCENT);
            prefix = "Berakhir " + Fmt.clock(prefs.getNightEnd());
        } else {
            sumNightStatus.setText("Menunggu");
            sumNightStatus.setTextColor(Ui.BLUE);
            prefix = "Mulai " + Fmt.clock(prefs.getNightStart());
        }
        sumNightDetail.setText(prefix + "\n" + nightCap);

        // Current foreground status
        if (!prefs.isEnabled()) {
            sumCurrent.setText("Perlindungan dijeda. Tekan Aktifkan Perlindungan untuk mulai.");
            sumCurrent.setTextColor(Ui.MUTED);
        } else if (now < prefs.getGlobalOverrideUntil()) {
            long left = (prefs.getGlobalOverrideUntil() - now + 999L) / 1000L;
            sumCurrent.setText("Tambahan TV aktif · sisa " + Fmt.duration(left) + " (limit aplikasi tetap terpisah).");
            sumCurrent.setTextColor(Ui.WARN);
        } else if (SystemClock.elapsedRealtime() - GuardRuntime.lastDecisionAtElapsed < 4000L
                && GuardRuntime.lastDecisionPkg != null) {
            setCurrentAppText(GuardRuntime.lastDecisionPkg, GuardRuntime.lastDecisionBlocked,
                    GuardRuntime.lastDecisionReason);
        } else {
            sumCurrent.setText("Menunggu aplikasi aktif…");
            sumCurrent.setTextColor(Ui.MUTED);
        }
        updateSummaryAppRemainingViews();
    }

    private void setCurrentAppText(String pkg, boolean blocked, String reason) {
        if (getPackageName().equals(pkg)) {
            sumCurrent.setText("JagaTV dibuka · perlindungan tetap berjalan di latar belakang.");
            sumCurrent.setTextColor(Ui.MUTED);
            return;
        }
        String label = AppCatalog.labelFor(this, pkg);
        if (blocked) {
            if (Policy.REASON_PROTECTED.equals(reason)) {
                sumCurrent.setText("Pengaturan dikunci · buka dengan PIN orang tua setiap kali masuk.");
                sumCurrent.setTextColor(Ui.WARN);
            } else if (Policy.REASON_SCHEDULE.equals(reason)) {
                sumCurrent.setText("Seluruh TV dikunci · di luar jam menonton.");
                sumCurrent.setTextColor(Ui.WARN);
            } else if (Policy.REASON_TOTAL.equals(reason)) {
                sumCurrent.setText("Seluruh TV dikunci · kuota TV habis.");
                sumCurrent.setTextColor(Ui.DANGER);
            } else {
                sumCurrent.setText(label + " diblokir · batas aplikasi tercapai.");
                sumCurrent.setTextColor(Ui.WARN);
            }
        } else {
            sumCurrent.setText(label + " diizinkan · sisa kuota " + Fmt.duration(
                    prefs.getDailyBudgetMin() * 60L + prefs.getExtraTodaySec() - prefs.getTotalUsage()) + ".");
            sumCurrent.setTextColor(Ui.TEXT);
        }
    }

    private String nextOpenText(Calendar cal) {
        boolean weekend = Policy.isWeekend(cal);
        int start = weekend ? prefs.getWeekendStart() : prefs.getWeekdayStart();
        int end = weekend ? prefs.getWeekendEnd() : prefs.getWeekdayEnd();
        int minute = Policy.minuteOfDay(cal);
        if (Policy.clampMinute(start) == Policy.clampMinute(end)) return "buka sepanjang hari";
        if (start < end && minute >= end) return "buka besok pukul " + Fmt.clock(start);
        return "buka hari ini pukul " + Fmt.clock(start);
    }

    private void toggleEnabled() {
        boolean next = !prefs.isEnabled();
        prefs.setEnabled(next);
        GuardRuntime.updateInteraction();
        GuardService.start(this);
        if (next) {
            if (!PermissionHelper.hasUsageAccess(this) || !PermissionHelper.hasOverlay(this)) {
                Toast.makeText(this, "Lengkapi izin Akses penggunaan dan Tampil di atas aplikasi lain agar perlindungan efektif.",
                        Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "Perlindungan diaktifkan.", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "Perlindungan dijeda.", Toast.LENGTH_SHORT).show();
        }
        GuardRuntime.requestEvaluate();
        if (enabledToggle != null) {
            Ui.applyToggle(enabledToggle, next, "Perlindungan Aktif", "Aktifkan Perlindungan");
        }
        refreshHeader();
        refreshSummary();
    }

    // -------------------------------------------- parent temporary grant modal

    private void showGrantModal(final boolean global, final String appPkg) {
        if (grantModal != null || dashboardRoot == null) return;
        final FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0xCC040914);
        scrim.setClickable(true);
        FrameLayout.LayoutParams scrimLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(scrim, scrimLp);

        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 24), Ui.dp(this, 18), Ui.dp(this, 24), Ui.dp(this, 16));
        card.setBackground(Ui.roundStroke(Ui.CARD, 20f, Ui.STROKE, 1.2f, this));
        card.setElevation(Ui.dp(this, 12));

        final String appLabel = global ? null : AppCatalog.labelFor(this, appPkg);
        grantView = new GrantOptionsView(this,
                global ? GrantOptionsView.Scope.GLOBAL : GrantOptionsView.Scope.APP,
                appLabel,
                new GrantOptionsView.Listener() {
                    @Override public void onAddMinutes(int minutes) {
                        if (global) applyGlobalQuota(minutes);
                        else applyAppQuota(appPkg, minutes);
                        dismissGrantModal();
                        afterQuotaUi(global);
                    }

                    @Override public void onUntilMidnight() {
                        if (global) applyGlobalUntilMidnight();
                        else applyAppUntilMidnight(appPkg);
                        dismissGrantModal();
                        afterQuotaUi(global);
                    }

                    @Override public void onCancel() {
                        dismissGrantModal();
                    }
                });
        card.addView(grantView, new LinearLayout.LayoutParams(Ui.dp(this, 660), ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.gravity = Gravity.CENTER;
        scrim.addView(card, cardLp);
        grantModal = scrim;
        dashboardRoot.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        root.post(() -> {
            if (grantView != null) grantView.focusDefault();
        });
    }

    private void dismissGrantModal() {
        if (grantModal == null) return;
        ViewParent parent = grantModal.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(grantModal);
        grantModal = null;
        grantView = null;
        if (dashboardRoot != null) {
            dashboardRoot.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        }
        if (dashboardShown && tabButtons[currentTab] != null) {
            final TextView tab = tabButtons[currentTab];
            tab.post(tab::requestFocus);
        }
    }

    private void afterQuotaUi(boolean global) {
        refreshHeader();
        if (!global && currentTab == 2) selectTab(2, true);
        else refreshSummary();
    }

    /** Global top-up: affects ONLY global schedule/total TV quota, never per-app limits. */
    private void applyGlobalQuota(int minutes) {
        long now = System.currentTimeMillis();
        long base = Math.max(now, prefs.getGlobalOverrideUntil());
        prefs.setGlobalOverrideUntil(base + minutes * 60_000L);
        prefs.addExtraTodaySec(minutes * 60L);
        GuardRuntime.updateInteraction();
        GuardService.start(this);
        GuardRuntime.requestEvaluate();
        Toast.makeText(this, "Kuota TV ditambah " + minutes + " menit.", Toast.LENGTH_SHORT).show();
    }

    private void applyGlobalUntilMidnight() {
        long now = System.currentTimeMillis();
        long until = Math.max(Math.max(now, prefs.getGlobalOverrideUntil()), Policy.nextMidnightMs(now));
        prefs.setGlobalOverrideUntil(until);
        GuardRuntime.updateInteraction();
        GuardService.start(this);
        GuardRuntime.requestEvaluate();
        Toast.makeText(this, "Kuota TV bebas sampai 24:00.", Toast.LENGTH_SHORT).show();
    }

    /** Per-app top-up: only this app's daily limit changes; global TV rules stay untouched. */
    private void applyAppQuota(String pkg, int minutes) {
        if (pkg == null) return;
        prefs.ensureDay();
        prefs.addAppExtraTodaySec(pkg, minutes * 60L);
        GuardRuntime.updateInteraction();
        GuardRuntime.requestEvaluate();
        Toast.makeText(this, "Kuota " + AppCatalog.labelFor(this, pkg) + " ditambah " + minutes + " menit.",
                Toast.LENGTH_SHORT).show();
    }

    private void applyAppUntilMidnight(String pkg) {
        if (pkg == null) return;
        prefs.ensureDay();
        long now = System.currentTimeMillis();
        prefs.setAppFreeUntil(pkg, Math.max(now, Policy.nextMidnightMs(now)));
        GuardRuntime.updateInteraction();
        GuardRuntime.requestEvaluate();
        Toast.makeText(this, "Kuota " + AppCatalog.labelFor(this, pkg) + " bebas sampai 24:00.",
                Toast.LENGTH_SHORT).show();
    }

    private void endGlobalAddition() {
        prefs.setGlobalOverrideUntil(0);
        GuardRuntime.updateInteraction();
        GuardRuntime.requestEvaluate();
        Toast.makeText(this, "Tambahan TV diakhiri.", Toast.LENGTH_SHORT).show();
        refreshSummary();
    }

    // ----------------------------------------------------------- schedule tab

    private View buildScheduleTab() {
        Tab t = newTab();
        LinearLayout col = t.col;
        col.addView(headerTitle("Jam Menonton"));
        addTop(col, paragraph("Tentukan jam TV boleh dipakai. Di luar jam ini SELURUH TV dikunci — semua aplikasi, beranda, TV, dan Pengaturan — bukan hanya aplikasi tertentu.", 14f, Ui.MUTED), 5);

        schedToggle = Ui.toggle(this, prefs.isScheduleEnabled(),
                "Batasi jam menonton: AKTIF", "Batasi jam menonton: MATI");
        schedToggle.setOnClickListener(v -> {
            boolean next = !prefs.isScheduleEnabled();
            prefs.setScheduleEnabled(next);
            Ui.applyToggle(schedToggle, next, "Batasi jam menonton: AKTIF", "Batasi jam menonton: MATI");
            GuardRuntime.updateInteraction();
            GuardRuntime.requestEvaluate();
            refreshScheduleDynamic();
        });
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = Ui.dp(this, 14);
        col.addView(schedToggle, stLp);

        LinearLayout wd = Ui.card(this);
        wd.addView(Ui.label(this, "Hari Kerja · Senin–Jumat", 17f, Ui.TEXT, true));
        LinearLayout wdStart = makeStepper("Mulai", prefs.getWeekdayStart(), 30, 0, 1440, true,
                Fmt::clock, v -> {
            prefs.setWeekdayStart(v);
            GuardRuntime.requestEvaluate();
            refreshScheduleDynamic();
        });
        LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1.topMargin = Ui.dp(this, 12);
        wd.addView(wdStart, r1);
        LinearLayout wdEnd = makeStepper("Selesai", prefs.getWeekdayEnd(), 30, 0, 1440, true,
                Fmt::clock, v -> {
            prefs.setWeekdayEnd(v);
            GuardRuntime.requestEvaluate();
            refreshScheduleDynamic();
        });
        LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2.topMargin = Ui.dp(this, 8);
        wd.addView(wdEnd, r2);
        addTop(col, wd, 14);

        LinearLayout we = Ui.card(this);
        we.addView(Ui.label(this, "Akhir Pekan · Sabtu–Minggu", 17f, Ui.TEXT, true));
        LinearLayout weStart = makeStepper("Mulai", prefs.getWeekendStart(), 30, 0, 1440, true,
                Fmt::clock, v -> {
            prefs.setWeekendStart(v);
            GuardRuntime.requestEvaluate();
            refreshScheduleDynamic();
        });
        LinearLayout.LayoutParams r3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r3.topMargin = Ui.dp(this, 12);
        we.addView(weStart, r3);
        LinearLayout weEnd = makeStepper("Selesai", prefs.getWeekendEnd(), 30, 0, 1440, true,
                Fmt::clock, v -> {
            prefs.setWeekendEnd(v);
            GuardRuntime.requestEvaluate();
            refreshScheduleDynamic();
        });
        LinearLayout.LayoutParams r4 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r4.topMargin = Ui.dp(this, 8);
        we.addView(weEnd, r4);
        addTop(col, we, 12);

        // ---- Kuota Harian TV (whole-TV, bisa diubah & dimatikan) ----
        quotaCurrent = prefs.getDailyBudgetMin();
        LinearLayout quotaCard = Ui.card(this);
        quotaCard.addView(Ui.label(this, "Kuota Harian TV", 17f, Ui.TEXT, true));
        addTop(quotaCard, paragraph("Batas total waktu layar seluruh TV per hari. Jika dimatikan, TV hanya dibatasi jam menonton dan batas aplikasi.", 13f, Ui.MUTED), 4);
        quotaToggle = Ui.toggle(this, prefs.isQuotaEnabled(), "Kuota harian: AKTIF", "Kuota harian: MATI");
        quotaToggle.setOnClickListener(v -> {
            prefs.setQuotaEnabled(!prefs.isQuotaEnabled());
            GuardRuntime.updateInteraction();
            GuardRuntime.requestEvaluate();
            refreshQuotaControls();
        });
        LinearLayout.LayoutParams qtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qtLp.topMargin = Ui.dp(this, 10);
        quotaCard.addView(quotaToggle, qtLp);

        quotaLimitBox = new LinearLayout(this);
        quotaLimitBox.setOrientation(LinearLayout.VERTICAL);
        quotaLimitBox.setFocusable(false);

        LinearLayout quotaRow = new LinearLayout(this);
        quotaRow.setOrientation(LinearLayout.HORIZONTAL);
        quotaRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView quotaLabel = Ui.label(this, "Kuota per hari", 16f, Ui.TEXT, false);
        quotaRow.addView(quotaLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView qMinus = Ui.button(this, "−", false);
        qMinus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        qMinus.setPadding(0, 0, 0, 0);
        qMinus.setMinHeight(0);
        qMinus.setOnClickListener(v -> setQuotaValue(quotaCurrent - 15));
        quotaRow.addView(qMinus, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 44)));

        quotaValueView = Ui.label(this, quotaCurrent + " mnt", 16f, Ui.ACCENT, true);
        quotaValueView.setGravity(Gravity.CENTER);
        quotaRow.addView(quotaValueView, new LinearLayout.LayoutParams(Ui.dp(this, 124), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView qPlus = Ui.button(this, "+", false);
        qPlus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        qPlus.setPadding(0, 0, 0, 0);
        qPlus.setMinHeight(0);
        qPlus.setOnClickListener(v -> setQuotaValue(quotaCurrent + 15));
        quotaRow.addView(qPlus, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 44)));
        quotaLimitBox.addView(quotaRow);

        LinearLayout quotaPresetsRow = new LinearLayout(this);
        quotaPresetsRow.setOrientation(LinearLayout.HORIZONTAL);
        quotaPresetsRow.setGravity(Gravity.CENTER);
        for (int i = 0; i < QUOTA_PRESETS.length; i++) {
            final int value = QUOTA_PRESETS[i];
            String label = value + " mnt";
            TextView chip = Ui.toggle(this, quotaCurrent == value, label, label);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            chip.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            chip.setMinHeight(Ui.dp(this, 38));
            chip.setOnClickListener(v -> setQuotaValue(value));
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipLp.leftMargin = Ui.dp(this, 4);
            chipLp.rightMargin = Ui.dp(this, 4);
            quotaPresetsRow.addView(chip, chipLp);
            quotaPresetButtons[i] = chip;
        }
        LinearLayout.LayoutParams qprLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qprLp.topMargin = Ui.dp(this, 8);
        quotaLimitBox.addView(quotaPresetsRow, qprLp);

        LinearLayout.LayoutParams qlbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlbLp.topMargin = Ui.dp(this, 10);
        quotaCard.addView(quotaLimitBox, qlbLp);
        refreshQuotaControls();
        addTop(col, quotaCard, 12);

        LinearLayout summaryCard = Ui.card(this);
        summaryCard.addView(Ui.label(this, "RINGKASAN JADWAL", 12f, Ui.MUTED, true));
        schedSummary = Ui.label(this, "", 15f, Ui.TEXT, false);
        schedSummary.setLineSpacing(Ui.dp(this, 3), 1f);
        addTop(summaryCard, schedSummary, 6);
        schedNow = Ui.label(this, "", 13f, Ui.ACCENT, true);
        addTop(summaryCard, schedNow, 7);
        addTop(col, summaryCard, 12);

        addTop(col, paragraph("Aturan jam dan kuota harian berlaku untuk seluruh TV. Jika jam mulai sama dengan jam selesai, TV dianggap bebas 24 jam untuk jadwal. Kuota harian bisa diubah (15–720 menit) atau dimatikan; saat nonaktif, TV hanya dibatasi jadwal dan batas aplikasi. Di luar jam menonton, TV hanya bisa dibuka dengan PIN lewat Tambah Kuota TV. Semua perubahan tersimpan otomatis.", 13f, Ui.MUTED), 12);
        return t.scroll;
    }

    private void refreshScheduleDynamic() {
        if (schedSummary != null) {
            schedSummary.setText("Senin–Jumat: " + rangeText(prefs.getWeekdayStart(), prefs.getWeekdayEnd())
                    + "\nSabtu–Minggu: " + rangeText(prefs.getWeekendStart(), prefs.getWeekendEnd()));
        }
        if (schedNow != null) {
            if (!prefs.isScheduleEnabled()) {
                schedNow.setText("Pembatasan jam sedang nonaktif.");
                schedNow.setTextColor(Ui.MUTED);
            } else {
                Calendar cal = Calendar.getInstance();
                boolean within = Policy.isWithinSchedule(cal, true,
                        prefs.getWeekdayStart(), prefs.getWeekdayEnd(),
                        prefs.getWeekendStart(), prefs.getWeekendEnd());
                if (within) {
                    schedNow.setText("Saat ini di dalam jam menonton — seluruh TV bebas (kecuali batas aplikasi).");
                    schedNow.setTextColor(Ui.ACCENT);
                } else {
                    schedNow.setText("Saat ini di luar jam menonton — seluruh TV dikunci.");
                    schedNow.setTextColor(Ui.WARN);
                }
            }
        }
    }

    // --------------------------------------------------------------- apps tab

    private View buildAppsTab() {
        appRemainingViews.clear();
        Tab t = newTab();
        LinearLayout col = t.col;
        col.addView(headerTitle("Aplikasi Dibatasi"));
        addTop(col, paragraph("Aturan umum (jam menonton & kuota total) berlaku untuk SELURUH TV. Daftar ini hanya untuk batas tambahan per aplikasi; aplikasi berstatus Umum tetap mengikuti aturan umum TV.", 14f, Ui.MUTED), 5);

        appsCount = Ui.label(this, "", 13f, Ui.ACCENT, true);
        addTop(col, appsCount, 10);

        if (apps == null || apps.isEmpty()) {
            addTop(col, paragraph("Tidak ada aplikasi yang bisa ditampilkan.", 14f, Ui.WARN), 18);
            return t.scroll;
        }

        for (AppCatalog.AppInfo info : apps) {
            final String pkg = info.pkg;
            final boolean protectedPkg = AppCatalog.isProtectedPackage(pkg);
            final boolean initiallyLimited = protectedPkg || prefs.isLimited(pkg);
            final int[] limit = {prefs.getAppLimitMin(pkg)};

            LinearLayout card = Ui.card(this);
            card.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout names = new LinearLayout(this);
            names.setOrientation(LinearLayout.VERTICAL);
            names.addView(Ui.label(this, info.label, 16f, Ui.TEXT, true));
            names.addView(Ui.label(this, pkg, 11f, Ui.MUTED, false));
            TextView remainingView = Ui.label(this, "", 12f, Ui.MUTED, false);
            LinearLayout.LayoutParams remLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            remLp.topMargin = Ui.dp(this, 3);
            names.addView(remainingView, remLp);
            if (protectedPkg) {
                remainingView.setText("Dikunci dengan PIN · wajib");
                remainingView.setTextColor(Ui.WARN);
            } else {
                appRemainingViews.put(pkg, remainingView);
            }
            row.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final LinearLayout limitBox = new LinearLayout(this);
            limitBox.setOrientation(LinearLayout.HORIZONTAL);
            limitBox.setGravity(Gravity.CENTER_VERTICAL);

            final TextView minus = Ui.button(this, "−", false);
            minus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
            minus.setPadding(0, 0, 0, 0);
            minus.setMinHeight(0);
            limitBox.addView(minus, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));

            final TextView limitValue = Ui.label(this, "", 13f, Ui.ACCENT, true);
            limitValue.setGravity(Gravity.CENTER);
            limitBox.addView(limitValue, new LinearLayout.LayoutParams(Ui.dp(this, 96), ViewGroup.LayoutParams.WRAP_CONTENT));

            final TextView plus = Ui.button(this, "+", false);
            plus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
            plus.setPadding(0, 0, 0, 0);
            plus.setMinHeight(0);
            limitBox.addView(plus, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));

            final Runnable updateLimitText = () -> {
                if (limit[0] == 0) {
                    limitValue.setText("Ikut total");
                    limitValue.setTextColor(Ui.MUTED);
                } else if (System.currentTimeMillis() < prefs.getAppFreeUntil(pkg)) {
                    limitValue.setText("Bebas");
                    limitValue.setTextColor(Ui.WARN);
                } else {
                    long bonusMin = prefs.getAppExtraTodaySec(pkg) / 60L;
                    // Show base + today's bonus separately so it is clear the daily base did not change.
                    limitValue.setText(bonusMin > 0 ? (limit[0] + "+" + bonusMin + " mnt") : (limit[0] + " mnt"));
                    limitValue.setTextColor(Ui.ACCENT);
                }
            };
            updateLimitText.run();

            minus.setOnClickListener(v -> {
                limit[0] = Math.max(0, limit[0] - 15);
                prefs.setAppLimitMin(pkg, limit[0]);
                updateLimitText.run();
                updateAppsRemainingViews();
                GuardRuntime.updateInteraction();
                GuardRuntime.requestEvaluate();
            });
            plus.setOnClickListener(v -> {
                limit[0] = limit[0] + 15;
                if (limit[0] > 240) limit[0] = 0;
                prefs.setAppLimitMin(pkg, limit[0]);
                updateLimitText.run();
                updateAppsRemainingViews();
                GuardRuntime.updateInteraction();
                GuardRuntime.requestEvaluate();
            });

            LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lbLp.leftMargin = Ui.dp(this, 8);
            row.addView(limitBox, lbLp);

            final TextView toggle;
            if (protectedPkg) {
                toggle = Ui.toggle(this, true, "Wajib", "Wajib");
                toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                toggle.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
                toggle.setMinHeight(Ui.dp(this, 40));
                toggle.setOnClickListener(v -> Toast.makeText(this,
                        AppCatalog.labelFor(this, pkg) + " selalu dikunci saat perlindungan aktif.",
                        Toast.LENGTH_SHORT).show());
            } else {
                toggle = Ui.toggle(this, initiallyLimited, "Dibatasi", "Umum");
                toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                toggle.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
                toggle.setMinHeight(Ui.dp(this, 40));
                toggle.setOnClickListener(v -> {
                    boolean next = !prefs.isLimited(pkg);
                    if (next && limit[0] == 0) {
                        limit[0] = 60; // sensible starting point for a new per-app limit
                        prefs.setAppLimitMin(pkg, limit[0]);
                        updateLimitText.run();
                    }
                    prefs.setLimited(pkg, next);
                    Ui.applyToggle(toggle, next, "Dibatasi", "Umum");
                    limitBox.setVisibility(next ? View.VISIBLE : View.GONE);
                    updateAppsRemainingViews();
                    refreshAppsCount();
                    GuardRuntime.updateInteraction();
                    GuardRuntime.requestEvaluate();
                });
            }
            LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tgLp.leftMargin = Ui.dp(this, 8);
            row.addView(toggle, tgLp);

            limitBox.setVisibility((initiallyLimited && !protectedPkg) ? View.VISIBLE : View.GONE);

            card.addView(row);
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.topMargin = Ui.dp(this, 8);
            col.addView(card, cardLp);
        }

        addTop(col, paragraph("Tab ini hanya mengatur batas harian tetap per aplikasi: Dibatasi (awal 60 menit, bisa diubah 15–240 menit) atau Umum (tanpa batas khusus, mengikuti aturan global TV). Tambahan kuota aplikasi sementara hanya diberikan dari overlay saat aplikasi terkena blokir; jika hari ini ada bonus, tampil sebagai '60+15 mnt' atau 'Bebas' dan besok kembali ke batas dasar. Pengaturan Android TV berstatus Wajib: selalu dikunci dan meminta PIN setiap kali masuk.", 13f, Ui.MUTED), 12);
        refreshAppsCount();
        updateAppsRemainingViews();
        return t.scroll;
    }

    private void refreshAppsCount() {
        if (appsCount == null) return;
        int limited = 0;
        if (apps != null) {
            for (AppCatalog.AppInfo info : apps) {
                if (!AppCatalog.isProtectedPackage(info.pkg) && prefs.isLimited(info.pkg)
                        && prefs.getAppLimitMin(info.pkg) > 0) limited++;
            }
        }
        appsCount.setText(limited + " aplikasi punya batas khusus · aturan umum TV berlaku untuk semua");
    }

    // -------------------------------------------------------------- night tab

    private View buildNightTab() {
        Tab t = newTab();
        LinearLayout col = t.col;
        col.addView(headerTitle("Mode Malam"));
        addTop(col, paragraph("Membatasi volume, meredupkan layar, dan menidurkan TV saat idle pada jam malam.", 14f, Ui.MUTED), 5);

        nightToggle = Ui.toggle(this, prefs.isNightEnabled(), "Mode malam: AKTIF", "Mode malam: MATI");
        nightToggle.setOnClickListener(v -> {
            boolean next = !prefs.isNightEnabled();
            prefs.setNightEnabled(next);
            Ui.applyToggle(nightToggle, next, "Mode malam: AKTIF", "Mode malam: MATI");
            GuardService.start(this);
            GuardRuntime.updateInteraction();
            refreshNightDynamic();
        });
        LinearLayout.LayoutParams ntLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ntLp.topMargin = Ui.dp(this, 14);
        col.addView(nightToggle, ntLp);

        LinearLayout schedule = Ui.card(this);
        schedule.addView(Ui.label(this, "Jadwal Malam", 17f, Ui.TEXT, true));
        LinearLayout ns = makeStepper("Mulai", prefs.getNightStart(), 30, 0, 1440, true,
                Fmt::clock, v -> {
            prefs.setNightStart(v);
            GuardService.start(this);
            refreshNightDynamic();
        });
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l1.topMargin = Ui.dp(this, 12);
        schedule.addView(ns, l1);
        LinearLayout ne = makeStepper("Selesai", prefs.getNightEnd(), 30, 0, 1440, true,
                Fmt::clock, v -> {
            prefs.setNightEnd(v);
            GuardService.start(this);
            refreshNightDynamic();
        });
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l2.topMargin = Ui.dp(this, 8);
        schedule.addView(ne, l2);
        addTop(col, schedule, 12);

        LinearLayout limits = Ui.card(this);
        limits.addView(Ui.label(this, "Batas Kenyamanan", 17f, Ui.TEXT, true));

        LinearLayout volRow = makeStepper("Batas volume", prefs.getVolumeCap(), 5, 0, 100, false,
                v -> v + "%", v -> {
            prefs.setVolumeCap(v);
            GuardService.start(this);
            refreshNightDynamic();
        });
        LinearLayout.LayoutParams l3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l3.topMargin = Ui.dp(this, 12);
        limits.addView(volRow, l3);

        LinearLayout dimRow = makeStepper("Redup layar", prefs.getDimPercent(), 5, 0, 70, false,
                v -> v + "%", v -> {
            prefs.setDimPercent(v);
            GuardService.start(this);
            refreshNightDynamic();
        });
        LinearLayout.LayoutParams l4 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l4.topMargin = Ui.dp(this, 8);
        limits.addView(dimRow, l4);

        LinearLayout idleRow = makeStepper("Tidur saat idle", prefs.getIdleMin(), 5, 0, 120, false,
                v -> v == 0 ? "Nonaktif" : v + " mnt", v -> {
            prefs.setIdleMin(v);
            GuardService.start(this);
            refreshNightDynamic();
        });
        LinearLayout.LayoutParams l5 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l5.topMargin = Ui.dp(this, 8);
        limits.addView(idleRow, l5);
        addTop(col, limits, 12);

        LinearLayout summaryCard = Ui.card(this);
        summaryCard.addView(Ui.label(this, "RINGKASAN MALAM", 12f, Ui.MUTED, true));
        nightSummary = Ui.label(this, "", 14f, Ui.TEXT, false);
        nightSummary.setLineSpacing(Ui.dp(this, 3), 1f);
        addTop(summaryCard, nightSummary, 6);
        nightNow = Ui.label(this, "", 13f, Ui.ACCENT, true);
        addTop(summaryCard, nightNow, 7);
        addTop(col, summaryCard, 12);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        TextView previewBtn = Ui.button(this, "Uji Mode Malam 10 Detik", false);
        previewBtn.setOnClickListener(v -> {
            GuardRuntime.updateInteraction();
            GuardService.startAction(this, GuardService.ACTION_PREVIEW);
            Toast.makeText(this, "Menguji batas volume dan redup layar selama 10 detik.", Toast.LENGTH_SHORT).show();
        });
        actions.addView(previewBtn);

        TextView sleepBtn = Ui.button(this, "Tidur Sekarang", false);
        sleepBtn.setOnClickListener(v -> {
            Toast.makeText(this, "Menidurkan TV…", Toast.LENGTH_SHORT).show();
            GuardService.startAction(this, GuardService.ACTION_SLEEP_NOW);
        });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.leftMargin = Ui.dp(this, 10);
        actions.addView(sleepBtn, sLp);
        addTop(col, actions, 14);

        addTop(col, paragraph("Batas volume hanya berlaku untuk volume media Android TV, bukan kontrol volume IR/CEC ke speaker atau receiver eksternal. Redup layar memakai lapisan overlay, jadi hasilnya bisa sedikit berbeda pada aplikasi video tertentu. Tidur otomatis bekerja setelah tidak ada input remote dan tidak ada audio selama durasi idle; TV akan dikunci/dibuat tidur, bukan dimatikan total.", 13f, Ui.MUTED), 12);
        return t.scroll;
    }

    private void refreshNightDynamic() {
        if (nightSummary == null) return;
        String summary = "Jadwal: " + rangeText(prefs.getNightStart(), prefs.getNightEnd())
                + "\nVolume maks " + prefs.getVolumeCap() + "% · redup " + prefs.getDimPercent()
                + "% · tidur " + (prefs.getIdleMin() == 0 ? "nonaktif" : prefs.getIdleMin() + " mnt");
        nightSummary.setText(summary);

        Calendar cal = Calendar.getInstance();
        boolean inNight = prefs.isNightEnabled() && Policy.inWindow(Policy.minuteOfDay(cal),
                prefs.getNightStart(), prefs.getNightEnd());
        if (SystemClock.elapsedRealtime() < GuardRuntime.previewUntil) {
            nightNow.setText("Sedang menguji mode malam (10 detik)…");
            nightNow.setTextColor(Ui.ACCENT);
        } else if (!prefs.isEnabled()) {
            nightNow.setText("Perlindungan dijeda — mode malam belum diterapkan.");
            nightNow.setTextColor(Ui.MUTED);
        } else if (!prefs.isNightEnabled()) {
            nightNow.setText("Mode malam nonaktif.");
            nightNow.setTextColor(Ui.MUTED);
        } else if (inNight) {
            nightNow.setText("Sekarang dalam jam malam — batas diterapkan.");
            nightNow.setTextColor(Ui.ACCENT);
        } else {
            nightNow.setText("Sekarang di luar jam malam. Berikutnya mulai " + Fmt.clock(prefs.getNightStart()) + ".");
            nightNow.setTextColor(Ui.BLUE);
        }
    }
}
