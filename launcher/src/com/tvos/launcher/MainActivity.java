package com.tvos.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * OnyxTV v2.0 — Pure Onyx minimalist launcher for Android TV / Google TV.
 * - Dithered onyx backdrop & baseline-aligned smoked-glass app tiles with running-app dots
 * - Live top-right telemetry HUD: CPU (cpuidle delta), RAM, and Storage with micro bars
 * - Focusable Performance Reset button, Bluetooth pill (-> Remotes & Accessories), & Wi-Fi button
 * - Architectural grid alignment with automatic overflow scrolling for 6+ apps
 */
public class MainActivity extends Activity {

    private static final DecelerateInterpolator TEXT_INTERPOLATOR = new DecelerateInterpolator();
    private static final int PAGE_PAD_H_DP = 52;

    private AmbientBackdropView backdrop;
    private TextView dateView;
    private TextView clockView;

    // Top-right telemetry HUD
    private MetricItem cpuMetric;
    private MetricItem ramMetric;
    private MetricItem storageMetric;

    // Top-right quick controls
    private FrameLayout boostButton;
    private BoostIconView boostIcon;
    private boolean isCleaning = false;
    private LinearLayout bluetoothButton;
    private BluetoothIconView bluetoothIcon;
    private TextView bluetoothCountView;
    private FrameLayout wifiButton;
    private WifiIconView wifiIcon;

    private LinearLayout heroTextGroup;
    private TextView spotlightTitle;
    private TextView spotlightSubtitle;
    private FrameLayout dockHost;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, MMM d", Locale.getDefault());

    private final List<AppCardView> appCards = new ArrayList<>();
    private String lastSpotlightPkg = "";

    // Previous CPU samples for accurate delta utilization
    private long prevCpuTotal = -1;
    private long prevCpuIdle = -1;
    private boolean procStatBlocked = false;
    private long prevIdleUsSum = -1;
    private long prevIdleSampleNs = -1;

    private static final Map<String, String> KNOWN_SUBTITLES = new HashMap<>();
    private static final Map<String, Integer> PINNED_PRIORITY = new HashMap<>();

    static {
        KNOWN_SUBTITLES.put("org.jellyfin.androidtv", "Personal Media Server");
        KNOWN_SUBTITLES.put("com.google.android.youtube.tv", "Watch & Stream");
        KNOWN_SUBTITLES.put("com.android.vending", "Apps & Updates");
        KNOWN_SUBTITLES.put("com.android.tv.settings", "System Preferences");

        PINNED_PRIORITY.put("org.jellyfin.androidtv", 1);
        PINNED_PRIORITY.put("com.google.android.youtube.tv", 2);
        PINNED_PRIORITY.put("com.android.vending", 3);
        PINNED_PRIORITY.put("com.android.tv.settings", 4);
    }

    private final BroadcastReceiver bluetoothReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateBluetoothStatus();
        }
    };
    private boolean btReceiverRegistered = false;

    private final Runnable statusTicker = new Runnable() {
        @Override
        public void run() {
            updateClock();
            updateSystemStats();
            updateWifiStatus();
            updateBluetoothStatus();
            refreshRunningDots();
            handler.postDelayed(this, 4000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // 1. Seamless dithered pure Onyx backdrop
        backdrop = new AmbientBackdropView(this);
        backdrop.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        root.addView(backdrop);

        // 2. Main vertical layout
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        content.setPadding(dp(PAGE_PAD_H_DP), dp(34), dp(PAGE_PAD_H_DP), dp(42));
        content.setClipChildren(false);
        content.setClipToPadding(false);

        // --- TOP BAR: Left (Date + Big Clock) | Right (Telemetry Pill + Bluetooth Pill + Wi-Fi) ---
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.TOP);
        topBar.setClipChildren(false);
        topBar.setClipToPadding(false);
        topBar.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout dateClockCol = new LinearLayout(this);
        dateClockCol.setOrientation(LinearLayout.VERTICAL);
        dateClockCol.setClipChildren(false);
        dateClockCol.setClipToPadding(false);

        dateView = new TextView(this);
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        dateView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        dateView.setTextColor(0xA6FFFFFF);
        dateView.setLetterSpacing(0.03f);
        dateView.setSingleLine(true);
        dateClockCol.addView(dateView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        clockView = new TextView(this);
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 112f);
        clockView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clockView.setTextColor(0xF5FFFFFF);
        clockView.setLetterSpacing(-0.035f);
        clockView.setIncludeFontPadding(false);
        LinearLayout.LayoutParams clkLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        // Optical alignment: compensate for 112sp glyph left side-bearing & top ascender metric
        clkLp.leftMargin = dp(-6);
        clkLp.topMargin = dp(-10);
        dateClockCol.addView(clockView, clkLp);

        topBar.addView(dateClockCol);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        topBar.addView(spacer);

        // Top-right status cluster
        LinearLayout rightStatus = new LinearLayout(this);
        rightStatus.setOrientation(LinearLayout.HORIZONTAL);
        rightStatus.setGravity(Gravity.CENTER_VERTICAL);
        rightStatus.setClipChildren(false);
        rightStatus.setClipToPadding(false);
        rightStatus.setPadding(0, dp(4), 0, dp(4));

        LinearLayout telemetryPill = buildTelemetryCapsule();
        LinearLayout.LayoutParams teleLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)
        );
        teleLp.rightMargin = dp(10);
        rightStatus.addView(telemetryPill, teleLp);

        boostButton = buildBoostButton();
        LinearLayout.LayoutParams boostLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        boostLp.rightMargin = dp(10);
        rightStatus.addView(boostButton, boostLp);

        bluetoothButton = buildBluetoothButton();
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)
        );
        btLp.rightMargin = dp(10);
        rightStatus.addView(bluetoothButton, btLp);

        wifiButton = buildWifiButton();
        rightStatus.addView(wifiButton);

        topBar.addView(rightStatus);
        content.addView(topBar);

        // --- HERO SPOTLIGHT AREA ---
        LinearLayout heroArea = new LinearLayout(this);
        heroArea.setOrientation(LinearLayout.VERTICAL);
        heroArea.setGravity(Gravity.BOTTOM | Gravity.START);
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        );
        heroLp.bottomMargin = dp(24);
        heroArea.setLayoutParams(heroLp);

        heroTextGroup = new LinearLayout(this);
        heroTextGroup.setOrientation(LinearLayout.VERTICAL);

        spotlightTitle = new TextView(this);
        spotlightTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f);
        spotlightTitle.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        spotlightTitle.setTextColor(Color.WHITE);
        spotlightTitle.setLetterSpacing(-0.02f);
        spotlightTitle.setShadowLayer(18f, 0f, 4f, 0x66000000);
        heroTextGroup.addView(spotlightTitle);

        spotlightSubtitle = new TextView(this);
        spotlightSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        spotlightSubtitle.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        spotlightSubtitle.setTextColor(0x9EFFFFFF);
        spotlightSubtitle.setLetterSpacing(0.03f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = dp(4);
        heroTextGroup.addView(spotlightSubtitle, subLp);

        heroArea.addView(heroTextGroup);
        content.addView(heroArea);

        // --- DOCK HOST (grid-aligned stationary row for <=5 apps, scrollable for 6+) ---
        dockHost = new FrameLayout(this);
        dockHost.setClipChildren(false);
        dockHost.setClipToPadding(false);
        LinearLayout.LayoutParams dockHostLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        dockHost.setLayoutParams(dockHostLp);

        content.addView(dockHost);
        root.addView(content);
        setContentView(root);

        updateClock();
        updateSystemStats();
        updateWifiStatus();
        updateBluetoothStatus();
        loadApps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        registerBluetoothReceiver();
        updateClock();
        updateSystemStats();
        updateWifiStatus();
        updateBluetoothStatus();
        handler.removeCallbacks(statusTicker);
        // Prime CPU delta quickly after 600ms, then tick every 4s
        handler.postDelayed(statusTicker, 600);
        loadApps();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(statusTicker);
        unregisterBluetoothReceiver();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void registerBluetoothReceiver() {
        if (btReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
            filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
            filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            filter.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
            registerReceiver(bluetoothReceiver, filter);
            btReceiverRegistered = true;
        } catch (Exception ignored) {}
    }

    private void unregisterBluetoothReceiver() {
        if (!btReceiverRegistered) return;
        try {
            unregisterReceiver(bluetoothReceiver);
        } catch (Exception ignored) {}
        btReceiverRegistered = false;
    }

    // --- TOP-RIGHT TELEMETRY CAPSULE (CPU | RAM | STORAGE) ---
    private LinearLayout buildTelemetryCapsule() {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(14), 0, dp(14), 0);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(19));
        bg.setColor(0x13FFFFFF);
        bg.setStroke(dp(1), 0x1EFFFFFF);
        pill.setBackground(bg);

        cpuMetric = new MetricItem(this, "CPU", dp(52));
        ramMetric = new MetricItem(this, "RAM", dp(76));
        storageMetric = new MetricItem(this, "DISK", dp(76));

        pill.addView(cpuMetric.root);
        pill.addView(buildDivider());
        pill.addView(ramMetric.root);
        pill.addView(buildDivider());
        pill.addView(storageMetric.root);

        return pill;
    }

    private View buildDivider() {
        View d = new View(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(1), dp(18));
        lp.leftMargin = dp(12);
        lp.rightMargin = dp(12);
        d.setLayoutParams(lp);
        d.setBackgroundColor(0x20FFFFFF);
        return d;
    }

    // --- TOP-RIGHT CLEAR PROCESSES / PERFORMANCE RESET BUTTON ---
    private FrameLayout buildBoostButton() {
        FrameLayout btn = new FrameLayout(this);
        btn.setFocusable(true);
        btn.setClickable(true);

        boostIcon = new BoostIconView(this);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(18), dp(18));
        iconLp.gravity = Gravity.CENTER;
        btn.addView(boostIcon, iconLp);

        applyCircleButtonBg(btn, false);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            applyCircleButtonBg(btn, hasFocus);
            boostIcon.setTint(hasFocus ? Color.BLACK : 0xEBFFFFFF);
            btn.animate()
                .scaleX(hasFocus ? 1.08f : 1f)
                .scaleY(hasFocus ? 1.08f : 1f)
                .setDuration(140)
                .start();
            if (hasFocus) {
                updateSpotlightText("__boost__", "Refresh Performance", "Force stop apps & clear background memory");
            }
        });

        btn.setOnClickListener(v -> clearBackgroundProcesses());
        return btn;
    }

    private void clearBackgroundProcesses() {
        if (isCleaning) return;
        isCleaning = true;

        boostIcon.animate().cancel();
        boostIcon.setRotation(0f);
        boostIcon.animate()
            .rotation(360f)
            .setDuration(520)
            .setInterpolator(TEXT_INTERPOLATOR)
            .start();

        // Preferred path: seamless Pure Onyx overlay + full Force Stop via RemoteButtonService
        if (RemoteButtonService.isReady()) {
            boolean started = RemoteButtonService.triggerPerformanceReset((stoppedCount, freedMb) -> {
                updateSystemStats();
                refreshRunningDots();
                isCleaning = false;
            });
            if (started) {
                return;
            }
        }

        // Fallback if accessibility service is disabled: silent background sweep only
        new Thread(() -> {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            long availBefore = 0L;
            if (am != null) {
                ActivityManager.MemoryInfo before = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(before);
                availBefore = before.availMem;
            }
            try {
                PackageManager pm = getPackageManager();
                String selfPkg = getPackageName();
                for (ApplicationInfo app : pm.getInstalledApplications(0)) {
                    String pkg = app.packageName;
                    if (pkg == null || pkg.equals(selfPkg) || pkg.equals("android")
                            || pkg.equals("com.android.systemui")
                            || pkg.equals("com.android.tv.settings")
                            || pkg.equals("com.android.bluetooth")
                            || pkg.equals("com.google.android.bluetooth")
                            || pkg.contains("tv.remote.service")) {
                        continue;
                    }
                    try {
                        if (am != null) am.killBackgroundProcesses(pkg);
                    } catch (Exception ignored) {}
                }
            } catch (Exception ignored) {}
            System.gc();
            try {
                Thread.sleep(350);
            } catch (InterruptedException ignored) {}

            long freedMb = 0L;
            if (am != null) {
                ActivityManager.MemoryInfo after = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(after);
                long delta = after.availMem - availBefore;
                if (delta > 0) freedMb = Math.round(delta / (1024.0 * 1024.0));
            }
            final long finalFreed = freedMb;
            handler.post(() -> {
                updateSystemStats();
                String msg = finalFreed >= 5
                    ? "Processes cleared • Freed " + finalFreed + " MB"
                    : "Background processes cleared";
                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
                isCleaning = false;
            });
        }).start();
    }

    // --- TOP-RIGHT BLUETOOTH PILL BUTTON ---
    private LinearLayout buildBluetoothButton() {
        LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER_VERTICAL);
        btn.setPadding(dp(12), 0, dp(13), 0);
        btn.setFocusable(true);
        btn.setClickable(true);

        bluetoothIcon = new BluetoothIconView(this);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(13), dp(17));
        iconLp.rightMargin = dp(6);
        btn.addView(bluetoothIcon, iconLp);

        bluetoothCountView = new TextView(this);
        bluetoothCountView.setText("0");
        bluetoothCountView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        bluetoothCountView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        bluetoothCountView.setTextColor(0xEBFFFFFF);
        bluetoothCountView.setSingleLine(true);
        btn.addView(bluetoothCountView);

        applyPillButtonBg(btn, false);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            applyPillButtonBg(btn, hasFocus);
            int tint = hasFocus ? Color.BLACK : 0xEBFFFFFF;
            bluetoothIcon.setTint(tint);
            bluetoothCountView.setTextColor(tint);
            btn.animate()
                .scaleX(hasFocus ? 1.08f : 1f)
                .scaleY(hasFocus ? 1.08f : 1f)
                .setDuration(140)
                .start();
            if (hasFocus) {
                updateSpotlightText("__bluetooth__", "Remotes & Accessories", "Pair & manage Bluetooth devices");
            }
        });

        btn.setOnClickListener(v -> openBluetoothPairing());
        return btn;
    }

    private void applyPillButtonBg(View v, boolean focused) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(19));
        if (focused) {
            bg.setColor(0xF2FFFFFF);
        } else {
            bg.setColor(0x16FFFFFF);
            bg.setStroke(dp(1), 0x24FFFFFF);
        }
        v.setBackground(bg);
    }

    private void openBluetoothPairing() {
        // 1. Google TV / Android TV "Remotes & Accessories" settings page
        try {
            Intent slice = new Intent("android.settings.SLICE_SETTINGS");
            slice.putExtra("slice_uri", "content://com.android.tv.settings.accessories.sliceprovider/general");
            slice.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(slice);
            return;
        } catch (Exception ignored) {}

        // 2. Fallback: Pair accessory flow
        try {
            Intent pair = new Intent("com.google.android.intent.action.CONNECT_INPUT");
            pair.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(pair);
            return;
        } catch (Exception ignored) {}

        // 3. Standard Android Bluetooth settings fallback
        try {
            Intent bt = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            bt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(bt);
        } catch (Exception e) {
            Intent fallback = new Intent(Settings.ACTION_SETTINGS);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(fallback);
        }
    }

    // --- TOP-RIGHT WI-FI CIRCLE BUTTON ---
    private FrameLayout buildWifiButton() {
        FrameLayout btn = new FrameLayout(this);
        int size = dp(38);
        btn.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        btn.setFocusable(true);
        btn.setClickable(true);

        wifiIcon = new WifiIconView(this);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(19), dp(17));
        iconLp.gravity = Gravity.CENTER;
        btn.addView(wifiIcon, iconLp);

        applyCircleButtonBg(btn, false);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            applyCircleButtonBg(btn, hasFocus);
            wifiIcon.setTint(hasFocus ? Color.BLACK : 0xEBFFFFFF);
            btn.animate()
                .scaleX(hasFocus ? 1.08f : 1f)
                .scaleY(hasFocus ? 1.08f : 1f)
                .setDuration(140)
                .start();
            if (hasFocus) {
                updateSpotlightText("__wifi__", "Network & Internet", "Wi-Fi & connection settings");
            }
        });

        btn.setOnClickListener(v -> openWifiSettings());
        return btn;
    }

    private void applyCircleButtonBg(View v, boolean focused) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        if (focused) {
            bg.setColor(0xF2FFFFFF);
        } else {
            bg.setColor(0x16FFFFFF);
            bg.setStroke(dp(1), 0x24FFFFFF);
        }
        v.setBackground(bg);
    }

    private void openWifiSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_WIFI_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Intent fallback = new Intent(Settings.ACTION_SETTINGS);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(fallback);
        }
    }

    // --- LIVE STATUS UPDATES ---
    private void updateClock() {
        Date now = new Date();
        clockView.setText(timeFmt.format(now));
        dateView.setText(dateFmt.format(now));
    }

    private void updateSystemStats() {
        // 1. CPU
        int cpuPct = readCpuPercent();
        if (cpuPct >= 0) {
            cpuMetric.update(cpuPct + "%", cpuPct / 100f);
        } else {
            cpuMetric.update("--", 0f);
        }

        // 2. RAM
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            double totalGb = mi.totalMem / (1024.0 * 1024.0 * 1024.0);
            double usedGb = (mi.totalMem - mi.availMem) / (1024.0 * 1024.0 * 1024.0);
            float ratio = mi.totalMem > 0 ? (float) ((mi.totalMem - mi.availMem) / (double) mi.totalMem) : 0f;
            ramMetric.update(String.format(Locale.US, "%.1f/%.1fG", usedGb, totalGb), ratio);
        } catch (Exception ignored) {
            ramMetric.update("--", 0f);
        }

        // 3. Storage (/data)
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            long totalBytes = stat.getTotalBytes();
            long availBytes = stat.getAvailableBytes();
            long usedBytes = Math.max(0L, totalBytes - availBytes);
            double totalGb = totalBytes / (1024.0 * 1024.0 * 1024.0);
            double usedGb = usedBytes / (1024.0 * 1024.0 * 1024.0);
            float ratio = totalBytes > 0 ? (float) (usedBytes / (double) totalBytes) : 0f;
            storageMetric.update(String.format(Locale.US, "%.1f/%.1fG", usedGb, totalGb), ratio);
        } catch (Exception ignored) {
            storageMetric.update("--", 0f);
        }
    }

    private int readCpuPercent() {
        // Primary: /proc/stat delta (if SELinux allows)
        if (!procStatBlocked) {
            try (BufferedReader br = new BufferedReader(new FileReader("/proc/stat"))) {
                String line = br.readLine();
                if (line != null && line.startsWith("cpu ")) {
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length >= 5) {
                        long user = Long.parseLong(parts[1]);
                        long nice = Long.parseLong(parts[2]);
                        long sys = Long.parseLong(parts[3]);
                        long idle = Long.parseLong(parts[4]);
                        long iowait = parts.length > 5 ? Long.parseLong(parts[5]) : 0;
                        long irq = parts.length > 6 ? Long.parseLong(parts[6]) : 0;
                        long softirq = parts.length > 7 ? Long.parseLong(parts[7]) : 0;
                        long total = user + nice + sys + idle + iowait + irq + softirq;
                        long idleAll = idle + iowait;
                        int pct = -1;
                        if (prevCpuTotal >= 0 && total > prevCpuTotal) {
                            long dTotal = total - prevCpuTotal;
                            long dIdle = idleAll - prevCpuIdle;
                            pct = (int) Math.round(((dTotal - dIdle) * 100.0) / dTotal);
                        }
                        prevCpuTotal = total;
                        prevCpuIdle = idleAll;
                        if (pct >= 0) {
                            return Math.max(0, Math.min(100, pct));
                        }
                    }
                }
            } catch (Exception e) {
                procStatBlocked = true;
            }
        }

        // Secondary (Android 10-14 SELinux-safe): true kernel CPU utilization via cpuidle state*/time delta
        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
        long idleUsSum = 0;
        int validCores = 0;
        for (int c = 0; c < cores; c++) {
            long coreIdle = 0;
            boolean foundState = false;
            for (int s = 0; s < 8; s++) {
                long t = readLongFile("/sys/devices/system/cpu/cpu" + c + "/cpuidle/state" + s + "/time");
                if (t < 0) break;
                coreIdle += t;
                foundState = true;
            }
            if (foundState) {
                idleUsSum += coreIdle;
                validCores++;
            }
        }
        if (validCores > 0) {
            long nowNs = System.nanoTime();
            int pct = -1;
            if (prevIdleUsSum >= 0 && prevIdleSampleNs > 0) {
                long deltaWallUs = (nowNs - prevIdleSampleNs) / 1000L;
                long deltaIdleUs = idleUsSum - prevIdleUsSum;
                if (deltaWallUs > 50_000L && deltaIdleUs >= 0) {
                    double totalCapUs = deltaWallUs * (double) validCores;
                    double busyRatio = 1.0 - (deltaIdleUs / totalCapUs);
                    pct = (int) Math.round(Math.max(0.0, Math.min(1.0, busyRatio)) * 100.0);
                }
            }
            prevIdleUsSum = idleUsSum;
            prevIdleSampleNs = nowNs;
            if (pct >= 0) {
                return pct;
            }
            return -1;
        }

        // Last-resort fallback: cpufreq utilization
        double sumRatio = 0.0;
        int freqCores = 0;
        for (int i = 0; i < cores; i++) {
            long cur = readLongFile("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            long max = readLongFile("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq");
            if (cur > 0 && max > 0) {
                sumRatio += Math.min(1.0, cur / (double) max);
                freqCores++;
            }
        }
        if (freqCores > 0) {
            return (int) Math.round((sumRatio / freqCores) * 100.0);
        }
        return -1;
    }

    private long readLongFile(String path) {
        File f = new File(path);
        if (!f.canRead()) return -1L;
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String s = br.readLine();
            return s != null ? Long.parseLong(s.trim()) : -1L;
        } catch (Exception e) {
            return -1L;
        }
    }

    private void updateWifiStatus() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            boolean wifiConnected = false;
            if (cm != null) {
                Network active = cm.getActiveNetwork();
                if (active != null) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                    if (caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                            || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
                        wifiConnected = true;
                    }
                }
            }
            wifiIcon.setConnected(wifiConnected);
        } catch (Exception ignored) {
            wifiIcon.setConnected(true);
        }
    }

    private void updateBluetoothStatus() {
        try {
            BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = bm != null ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
            if (adapter == null || !adapter.isEnabled()) {
                bluetoothIcon.setEnabledVisual(false);
                bluetoothCountView.setText("OFF");
                return;
            }

            bluetoothIcon.setEnabledVisual(true);
            Set<String> connectedAddrs = new HashSet<>();

            // 1. Check all bonded devices via BluetoothDevice.isConnected() (covers HID remotes, audio, gamepads)
            try {
                Set<BluetoothDevice> bonded = adapter.getBondedDevices();
                if (bonded != null) {
                    Method isConnectedMethod = BluetoothDevice.class.getMethod("isConnected");
                    for (BluetoothDevice dev : bonded) {
                        Object res = isConnectedMethod.invoke(dev);
                        if (Boolean.TRUE.equals(res) && dev.getAddress() != null) {
                            connectedAddrs.add(dev.getAddress());
                        }
                    }
                }
            } catch (SecurityException ignored) {
                // Permission not granted yet
            } catch (Exception ignored) {}

            // 2. Also include active BLE GATT connections
            if (bm != null) {
                try {
                    for (BluetoothDevice dev : bm.getConnectedDevices(BluetoothProfile.GATT)) {
                        if (dev.getAddress() != null) connectedAddrs.add(dev.getAddress());
                    }
                } catch (Exception ignored) {}
                try {
                    for (BluetoothDevice dev : bm.getConnectedDevices(BluetoothProfile.GATT_SERVER)) {
                        if (dev.getAddress() != null) connectedAddrs.add(dev.getAddress());
                    }
                } catch (Exception ignored) {}
            }

            bluetoothCountView.setText(String.valueOf(connectedAddrs.size()));
        } catch (Exception ignored) {
            bluetoothIcon.setEnabledVisual(true);
            bluetoothCountView.setText("0");
        }
    }

    // --- APPS DOCK ---
    private void loadApps() {
        PackageManager pm = getPackageManager();
        Map<String, ResolveInfo> found = new LinkedHashMap<>();

        Intent leanbackIntent = new Intent(Intent.ACTION_MAIN);
        leanbackIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(leanbackIntent, 0)) {
            found.put(ri.activityInfo.packageName, ri);
        }

        Intent normalIntent = new Intent(Intent.ACTION_MAIN);
        normalIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(normalIntent, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (!found.containsKey(pkg)) {
                found.put(pkg, ri);
            }
        }

        found.remove(getPackageName());
        found.remove("me.efesser.flauncher");
        found.remove("com.google.android.apps.tv.launcherx");
        found.remove("com.google.android.tvlauncher");

        List<ResolveInfo> apps = new ArrayList<>(found.values());
        Collections.sort(apps, new Comparator<ResolveInfo>() {
            @Override
            public int compare(ResolveInfo a, ResolveInfo b) {
                int pa = PINNED_PRIORITY.getOrDefault(a.activityInfo.packageName, 100);
                int pb = PINNED_PRIORITY.getOrDefault(b.activityInfo.packageName, 100);
                if (pa != pb) return Integer.compare(pa, pb);
                String la = a.loadLabel(pm).toString();
                String lb = b.loadLabel(pm).toString();
                return la.compareToIgnoreCase(lb);
            }
        });

        String previouslyFocusedPkg = null;
        View cur = getCurrentFocus();
        if (cur instanceof AppCardView) {
            previouslyFocusedPkg = ((AppCardView) cur).packageName;
        }

        dockHost.removeAllViews();
        appCards.clear();

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int usableWidthPx = dm.widthPixels - (2 * dp(PAGE_PAD_H_DP));
        int count = apps.size();

        int cardW;
        int cardH;
        int gapPx;
        boolean scrollable = count > 5;

        if (!scrollable && count > 0) {
            int targetCount = Math.max(4, count);
            gapPx = count <= 4 ? dp(24) : dp(18);
            cardW = (usableWidthPx - (gapPx * (targetCount - 1))) / targetCount;
            cardH = Math.round(cardW * 0.58f);
        } else {
            gapPx = dp(20);
            cardW = dp(172);
            cardH = dp(102);
        }

        LinearLayout dockRow = new LinearLayout(this);
        dockRow.setOrientation(LinearLayout.HORIZONTAL);
        dockRow.setGravity(count < 4 ? Gravity.START : Gravity.CENTER_HORIZONTAL);
        dockRow.setClipChildren(false);
        dockRow.setClipToPadding(false);
        dockRow.setPadding(0, dp(12), 0, dp(4));

        for (int i = 0; i < count; i++) {
            ResolveInfo ri = apps.get(i);
            final String pkg = ri.activityInfo.packageName;
            final String label = ri.loadLabel(pm).toString();
            final String subtitle = KNOWN_SUBTITLES.getOrDefault(pkg, "Application");

            Drawable icon = null;
            try {
                icon = ri.loadIcon(pm);
            } catch (Exception ignored) {}

            AppCardView card = new AppCardView(this, pkg, label, subtitle, icon, cardW, cardH);

            card.setOnFocusChangeListener((v, hasFocus) -> {
                card.setFocusedVisual(hasFocus);
                if (hasFocus) {
                    updateSpotlight(card);
                }
            });

            card.setOnClickListener(v -> launchPackage(pkg));
            card.setOnLongClickListener(v -> {
                showAppOptionsDialog(pkg, label);
                return true;
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (i > 0) {
                lp.leftMargin = gapPx;
            }
            dockRow.addView(card, lp);
            appCards.add(card);
        }

        if (scrollable) {
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            hsv.setClipChildren(false);
            hsv.setClipToPadding(false);
            hsv.addView(dockRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
            dockHost.addView(hsv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        } else {
            dockHost.addView(dockRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }

        if (!appCards.isEmpty()) {
            AppCardView toFocus = appCards.get(0);
            if (previouslyFocusedPkg != null) {
                for (AppCardView c : appCards) {
                    if (c.packageName.equals(previouslyFocusedPkg)) {
                        toFocus = c;
                        break;
                    }
                }
            }
            final AppCardView target = toFocus;
            target.postDelayed(() -> {
                target.requestFocus();
                target.setFocusedVisual(true);
                updateSpotlight(target);
            }, 60);
        }

        refreshRunningDots();
    }

    private void refreshRunningDots() {
        PackageManager pm = getPackageManager();
        for (AppCardView card : appCards) {
            if ("com.android.tv.settings".equals(card.packageName)) {
                card.setRunning(false);
                continue;
            }
            boolean running = false;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(card.packageName, 0);
                running = (ai.flags & ApplicationInfo.FLAG_STOPPED) == 0;
            } catch (Exception ignored) {}
            card.setRunning(running);
        }
    }

    private void updateSpotlight(AppCardView card) {
        updateSpotlightText(card.packageName, card.label, card.subtitle);
    }

    private void updateSpotlightText(String key, String title, String subtitle) {
        if (key.equals(lastSpotlightPkg)) {
            spotlightTitle.setText(title);
            spotlightSubtitle.setText(subtitle);
            return;
        }
        lastSpotlightPkg = key;

        heroTextGroup.animate().cancel();
        heroTextGroup.setAlpha(0f);
        heroTextGroup.setTranslationY(dp(8));
        spotlightTitle.setText(title);
        spotlightSubtitle.setText(subtitle);
        heroTextGroup.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(200)
            .setInterpolator(TEXT_INTERPOLATOR)
            .start();
    }

    private void launchPackage(String pkg) {
        PackageManager pm = getPackageManager();
        Intent intent = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (intent == null) {
            intent = pm.getLaunchIntentForPackage(pkg);
        }
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } else {
            Toast.makeText(this, "Cannot launch " + pkg, Toast.LENGTH_SHORT).show();
        }
    }

    private void showAppOptionsDialog(String pkg, String label) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(label)
            .setItems(new String[]{"Open App", "App Info & Force Stop"}, (dialog, which) -> {
                if (which == 0) {
                    launchPackage(pkg);
                } else {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    i.setData(Uri.parse("package:" + pkg));
                    startActivity(i);
                }
            })
            .show();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()
        ));
    }

    /**
     * Compact telemetry block: muted uppercase label + crisp value + thin micro usage bar.
     */
    private class MetricItem {
        final LinearLayout root;
        final TextView valueView;
        final MiniBarView barView;

        MetricItem(Context ctx, String label, int barWidthPx) {
            root = new LinearLayout(ctx);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            TextView lbl = new TextView(ctx);
            lbl.setText(label);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            lbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            lbl.setTextColor(0x78FFFFFF);
            lbl.setLetterSpacing(0.06f);
            lbl.setSingleLine(true);
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lblLp.rightMargin = dp(5);
            row.addView(lbl, lblLp);

            valueView = new TextView(ctx);
            valueView.setText("--");
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            valueView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            valueView.setTextColor(0xEBFFFFFF);
            valueView.setSingleLine(true);
            row.addView(valueView);

            root.addView(row);

            barView = new MiniBarView(ctx);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                barWidthPx, dp(3)
            );
            barLp.topMargin = dp(3.5f);
            root.addView(barView, barLp);
        }

        void update(String text, float ratio) {
            valueView.setText(text);
            barView.setProgress(ratio);
        }
    }

    /**
     * Ultra-thin rounded progress bar for CPU/RAM/Storage telemetry.
     */
    private static class MiniBarView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float progress = 0f;

        MiniBarView(Context context) {
            super(context);
            trackPaint.setColor(0x22FFFFFF);
            fillPaint.setColor(0xCCFFFFFF);
        }

        void setProgress(float p) {
            float clamped = Math.max(0f, Math.min(1f, p));
            if (Math.abs(clamped - progress) > 0.005f) {
                progress = clamped;
                if (progress >= 0.90f) {
                    fillPaint.setColor(0xE8E05A5A); // subtle coral at critical load
                } else if (progress >= 0.78f) {
                    fillPaint.setColor(0xE8E5B24B); // subtle warm amber at high load
                } else {
                    fillPaint.setColor(0xCCFFFFFF); // calm monochrome white
                }
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float r = h * 0.5f;
            rect.set(0, 0, w, h);
            canvas.drawRoundRect(rect, r, r, trackPaint);
            float fillW = Math.max(h, w * progress);
            if (progress > 0.005f) {
                rect.set(0, 0, Math.min(w, fillW), h);
                canvas.drawRoundRect(rect, r, r, fillPaint);
            }
        }
    }

    /**
     * Crisp circular refresh/sweep vector icon for clearing background processes.
     */
    private static class BoostIconView extends View {
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private final Path arrowPath = new Path();

        BoostIconView(Context context) {
            super(context);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            arrowPaint.setStyle(Paint.Style.STROKE);
            arrowPaint.setStrokeCap(Paint.Cap.ROUND);
            arrowPaint.setStrokeJoin(Paint.Join.ROUND);
            setTint(0xEBFFFFFF);
        }

        void setTint(int color) {
            arcPaint.setColor(color);
            arrowPaint.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float r = Math.min(w, h) * 0.34f;
            float stroke = Math.max(2.1f, Math.min(w, h) * 0.115f);
            arcPaint.setStrokeWidth(stroke);
            arrowPaint.setStrokeWidth(stroke);

            oval.set(cx - r, cy - r, cx + r, cy + r);
            // Clockwise 285-degree arc starting at 25° (bottom-right) and ending at 310° (top-right)
            canvas.drawArc(oval, 25f, 285f, false, arcPaint);

            // Crisp arrowhead pointing clockwise at 310° (top-right tip)
            double rad = Math.toRadians(310.0);
            float tipX = cx + (float) (r * Math.cos(rad));
            float tipY = cy + (float) (r * Math.sin(rad));
            float head = r * 0.42f;

            arrowPath.reset();
            arrowPath.moveTo(tipX - head * 0.95f, tipY - head * 0.18f);
            arrowPath.lineTo(tipX, tipY);
            arrowPath.lineTo(tipX - head * 0.15f, tipY - head * 0.95f);
            canvas.drawPath(arrowPath, arrowPaint);
        }
    }

    /**
     * Crisp vector Bluetooth rune icon.
     */
    private static class BluetoothIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private int baseColor = 0xEBFFFFFF;
        private boolean enabledVisual = true;

        BluetoothIconView(Context context) {
            super(context);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            applyColor();
        }

        void setTint(int color) {
            baseColor = color;
            applyColor();
            invalidate();
        }

        void setEnabledVisual(boolean enabled) {
            if (enabledVisual != enabled) {
                enabledVisual = enabled;
                applyColor();
                invalidate();
            }
        }

        private void applyColor() {
            if (enabledVisual) {
                paint.setColor(baseColor);
            } else {
                paint.setColor((baseColor & 0x00FFFFFF) | 0x55000000);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.48f;
            float stroke = Math.max(2.0f, h * 0.11f);
            paint.setStrokeWidth(stroke);

            path.reset();
            // Upper left diagonal to center, up to top peak, down-right to upper lobe, back through center
            path.moveTo(w * 0.16f, h * 0.28f);
            path.lineTo(w * 0.84f, h * 0.72f);
            path.lineTo(cx, h * 0.92f);
            path.lineTo(cx, h * 0.08f);
            path.lineTo(w * 0.84f, h * 0.28f);
            path.lineTo(w * 0.16f, h * 0.72f);
            canvas.drawPath(path, paint);
        }
    }

    /**
     * Crisp vector Wi-Fi icon: full bright arcs when connected, dimmed with diagonal slash when disconnected.
     */
    private static class WifiIconView extends View {
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint slashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private boolean connected = true;

        WifiIconView(Context context) {
            super(context);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            dimPaint.setStyle(Paint.Style.STROKE);
            dimPaint.setStrokeCap(Paint.Cap.ROUND);
            slashPaint.setStyle(Paint.Style.STROKE);
            slashPaint.setStrokeCap(Paint.Cap.ROUND);
            dotPaint.setStyle(Paint.Style.FILL);
            setTint(0xEBFFFFFF);
        }

        void setConnected(boolean isConnected) {
            if (this.connected != isConnected) {
                this.connected = isConnected;
                invalidate();
            }
        }

        void setTint(int color) {
            arcPaint.setColor(color);
            dotPaint.setColor(color);
            slashPaint.setColor(color);
            dimPaint.setColor((color & 0x00FFFFFF) | 0x45000000);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float cy = h * 0.84f;
            float stroke = Math.max(2.2f, h * 0.125f);
            arcPaint.setStrokeWidth(stroke);
            dimPaint.setStrokeWidth(stroke);
            slashPaint.setStrokeWidth(stroke);

            Paint activeArc = connected ? arcPaint : dimPaint;

            canvas.drawCircle(cx, cy, stroke * 0.65f, connected ? dotPaint : dimPaint);

            float[] radii = {h * 0.28f, h * 0.52f, h * 0.76f};
            for (float r : radii) {
                oval.set(cx - r, cy - r, cx + r, cy + r);
                canvas.drawArc(oval, -135f, 90f, false, activeArc);
            }

            if (!connected) {
                canvas.drawLine(w * 0.16f, h * 0.14f, w * 0.84f, h * 0.86f, slashPaint);
            }
        }
    }
}
