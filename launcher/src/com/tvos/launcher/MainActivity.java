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
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.text.TextUtils;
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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.lang.reflect.Method;
import java.net.Inet4Address;
import java.net.InetAddress;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * OnyxTV home activity.
 * Displays clock, live CPU/RAM/disk stats, quick controls (refresh, Bluetooth, Wi-Fi),
 * spotlight text, and the app dock / carousel.
 */
public class MainActivity extends Activity {

    private static final DecelerateInterpolator TEXT_INTERPOLATOR = new DecelerateInterpolator();
    private static final int PAGE_PAD_H_DP = 52;
    private static final Typeface SANS_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface SANS_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface SANS_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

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
    private FrameLayout updateButton;
    private UpdateIconView updateIcon;
    private GradientDrawable updateNormalBg;
    private GradientDrawable updateAlertBg;
    private GradientDrawable updateFocusedBg;

    // Floating top-bar dropdowns (shared single-active state)
    private static final int DROPDOWN_NONE = 0;
    private static final int DROPDOWN_BT = 1;
    private static final int DROPDOWN_WIFI = 2;
    private static final int DROPDOWN_UPDATE = 3;
    private int activeDropdown = DROPDOWN_NONE;

    // Bluetooth dropdown UI
    private LinearLayout btDropdown;
    private TextView btStatusSubtitle;
    private ScrollView btDevicesScroll;
    private LinearLayout btDevicesContainer;
    private TextView btActionBtn;

    // Wi-Fi dropdown UI
    private LinearLayout wifiDropdown;
    private TextView wifiStatusSubtitle;
    private TextView wifiNetworkVal;
    private TextView wifiIpVal;
    private TextView wifiSignalVal;
    private TextView wifiSpeedVal;
    private TextView wifiActionBtn;

    // OTA update dropdown UI & state
    private LinearLayout updateDropdown;
    private TextView updateTitleView;
    private TextView updateVersionView;
    private View updateDividerView;
    private ScrollView updateNotesScroll;
    private TextView updateBodyView;
    private LinearLayout updateProgressGroup;
    private MiniBarView updateProgressBar;
    private TextView updateProgressLabel;
    private TextView updateActionBtn;
    private boolean isCheckingUpdate = false;
    private boolean isDownloadingUpdate = false;
    private OtaUpdater.ReleaseInfo latestRelease = null;
    private long lastUpdateCheckMs = 0L;
    private String installedVersionName = "0.2";
    private boolean otaReceiverRegistered = false;

    private LinearLayout heroTextGroup;
    private TextView spotlightTitle;
    private TextView spotlightSubtitle;
    private FrameLayout dockHost;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor(r -> new Thread(() -> {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        r.run();
    }, "OnyxTV-MainBg"));
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, MMM d", Locale.getDefault());

    private final List<AppCardView> appCards = new ArrayList<>();
    private final List<String> lastLoadedPackages = new ArrayList<>();
    private String lastSpotlightPkg = "";
    private String lastTimeStr = "";
    private String lastDateStr = "";
    private volatile boolean isActivityDestroyed = false;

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
        KNOWN_SUBTITLES.put("com.liskovsoft.smarttubetv.beta", "Ad-Free YouTube");
        KNOWN_SUBTITLES.put("com.teamsmart.videomanager.tv", "Ad-Free YouTube");
        KNOWN_SUBTITLES.put("com.netflix.ninja", "Movies & Series");
        KNOWN_SUBTITLES.put("tv.twitch.android.app", "Live Streaming");
        KNOWN_SUBTITLES.put("com.plexapp.android", "Media Server");
        KNOWN_SUBTITLES.put("com.spotify.tv.android", "Music & Podcasts");
        KNOWN_SUBTITLES.put("com.stremio.one", "Video Streaming");
        KNOWN_SUBTITLES.put("org.xbmc.kodi", "Media Center");
        KNOWN_SUBTITLES.put("com.disney.disneyplus", "Movies & Originals");
        KNOWN_SUBTITLES.put("com.amazon.amazonvideo.livingroom", "Prime Video");
        KNOWN_SUBTITLES.put("org.videolan.vlc", "Media Player");
        KNOWN_SUBTITLES.put("com.android.vending", "Apps & Updates");
        KNOWN_SUBTITLES.put("com.android.tv.settings", "System Preferences");

        PINNED_PRIORITY.put("org.jellyfin.androidtv", 1);
        PINNED_PRIORITY.put("com.google.android.youtube.tv", 2);
        PINNED_PRIORITY.put("com.android.vending", 3);
        PINNED_PRIORITY.put("com.android.tv.settings", 4);
    }

    private final BroadcastReceiver otaInstallReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !OtaUpdater.ACTION_INSTALL_STATUS.equals(intent.getAction())) return;
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    closeActiveDropdown(false);
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(confirm);
                    } catch (Exception e) {
                        onOtaDownloadFinished("Unable to open installer");
                    }
                }
            } else if (status == PackageInstaller.STATUS_SUCCESS) {
                isDownloadingUpdate = false;
                closeActiveDropdown(true);
                Toast.makeText(MainActivity.this, "OnyxTV updated", Toast.LENGTH_SHORT).show();
            } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                onOtaDownloadFinished("Update cancelled");
                Toast.makeText(MainActivity.this, "Update cancelled", Toast.LENGTH_SHORT).show();
            } else {
                String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                String err = msg != null && !msg.isEmpty() ? msg : "Installation failed";
                onOtaDownloadFinished(err);
                Toast.makeText(MainActivity.this, err, Toast.LENGTH_SHORT).show();
            }
        }
    };

    private final BroadcastReceiver bluetoothReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateBluetoothStatusAsync();
        }
    };
    private boolean btReceiverRegistered = false;

    private final Runnable statusTicker = new Runnable() {
        @Override
        public void run() {
            updateClock();
            updateSystemStatsAsync();
            updateWifiStatus();
            updateBluetoothStatusAsync();
            refreshRunningDotsAsync();
            handler.postDelayed(this, 4000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // AmbientBackdropView is opaque and fills the screen; remove window background overdraw
        getWindow().setBackgroundDrawable(null);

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
        LinearLayout.LayoutParams wifiLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        wifiLp.rightMargin = dp(10);
        rightStatus.addView(wifiButton, wifiLp);

        updateButton = buildUpdateButton();
        rightStatus.addView(updateButton);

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

        heroTextGroup = new LinearLayout(this) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
        heroTextGroup.setOrientation(LinearLayout.VERTICAL);

        spotlightTitle = new TextView(this);
        spotlightTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f);
        spotlightTitle.setTypeface(SANS_LIGHT);
        spotlightTitle.setTextColor(Color.WHITE);
        spotlightTitle.setLetterSpacing(-0.02f);
        heroTextGroup.addView(spotlightTitle);

        spotlightSubtitle = new TextView(this);
        spotlightSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        spotlightSubtitle.setTypeface(SANS_REGULAR);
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

        // 3. Floating top-bar dropdowns (Bluetooth, Wi-Fi, Software Update)
        btDropdown = buildBluetoothDropdown();
        root.addView(btDropdown);
        wifiDropdown = buildWifiDropdown();
        root.addView(wifiDropdown);
        updateDropdown = buildUpdateDropdown();
        root.addView(updateDropdown);

        setContentView(root);

        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pi.versionName != null && !pi.versionName.isEmpty()) {
                installedVersionName = pi.versionName;
            }
        } catch (Exception ignored) {}
        registerOtaReceiver();
        refreshUpdateDropdownContent();

        updateClock();
        updateSystemStatsAsync();
        updateWifiStatus();
        updateBluetoothStatusAsync();
        loadAppsAsync();

        // Check GitHub Releases after initial UI settles
        handler.postDelayed(() -> triggerUpdateCheck(false), 2500);
    }

    private volatile boolean demoCarouselMode = false;

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        boolean nextDemo = intent != null && intent.getBooleanExtra("demo_carousel", false);
        if (nextDemo != demoCarouselMode) {
            demoCarouselMode = nextDemo;
            synchronized (lastLoadedPackages) {
                lastLoadedPackages.clear();
            }
            loadAppsAsync();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (getIntent() != null && getIntent().hasExtra("demo_carousel")) {
            demoCarouselMode = getIntent().getBooleanExtra("demo_carousel", false);
        }
        registerBluetoothReceiver();
        updateClock();
        updateSystemStatsAsync();
        updateWifiStatus();
        updateBluetoothStatusAsync();
        handler.removeCallbacks(statusTicker);
        // Prime CPU delta after return/overlay transitions settle, then tick every 4s
        handler.postDelayed(statusTicker, 1500);
        loadAppsAsync();
        // Periodically re-check GitHub Releases every 6 hours
        if (lastUpdateCheckMs > 0 && (System.currentTimeMillis() - lastUpdateCheckMs) > 6L * 60L * 60L * 1000L) {
            handler.postDelayed(() -> triggerUpdateCheck(false), 2500);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(statusTicker);
        unregisterBluetoothReceiver();
    }

    @Override
    protected void onDestroy() {
        isActivityDestroyed = true;
        unregisterOtaReceiver();
        handler.removeCallbacksAndMessages(null);
        bgExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (activeDropdown != DROPDOWN_NONE) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    closeActiveDropdown(true);
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                return true;
            }
            ScrollView activeScroll = activeDropdown == DROPDOWN_UPDATE
                ? updateNotesScroll
                : (activeDropdown == DROPDOWN_BT ? btDevicesScroll : null);
            TextView activeBtn = activeDropdown == DROPDOWN_UPDATE
                ? updateActionBtn
                : (activeDropdown == DROPDOWN_BT ? btActionBtn : wifiActionBtn);

            if (code == KeyEvent.KEYCODE_DPAD_UP) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    boolean canScroll = activeScroll != null
                        && (activeScroll.canScrollVertically(1) || activeScroll.canScrollVertically(-1));
                    if (activeBtn != null && activeBtn.hasFocus() && canScroll) {
                        activeScroll.requestFocus();
                    } else if (activeScroll != null && activeScroll.hasFocus()) {
                        activeScroll.smoothScrollBy(0, -dp(44));
                    }
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (activeScroll != null && activeScroll.hasFocus()) {
                        if (activeScroll.canScrollVertically(1)) {
                            activeScroll.smoothScrollBy(0, dp(44));
                        } else if (activeBtn != null) {
                            activeBtn.requestFocus();
                        }
                    } else if (activeBtn != null && !activeBtn.hasFocus()) {
                        activeBtn.requestFocus();
                    }
                }
                return true;
            }
        }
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

        final GradientDrawable normalBg = createCircleButtonBg(false);
        final GradientDrawable focusedBg = createCircleButtonBg(true);
        btn.setBackground(normalBg);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            btn.setBackground(hasFocus ? focusedBg : normalBg);
            boostIcon.setTint(hasFocus ? Color.BLACK : 0xEBFFFFFF);
            btn.animate().cancel();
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

        // Preferred path: seamless Pure Onyx overlay + full Force Stop via RemoteButtonService
        if (RemoteButtonService.isReady()) {
            boolean started = RemoteButtonService.triggerPerformanceReset((stoppedCount, freedMb) -> {
                updateSystemStatsAsync();
                refreshRunningDotsAsync();
                isCleaning = false;
            });
            if (started) {
                return;
            }
        }

        // Fallback if accessibility service is disabled: spin icon & silent background sweep
        boostIcon.animate().cancel();
        boostIcon.setRotation(0f);
        boostIcon.animate()
            .rotation(360f)
            .setDuration(520)
            .setInterpolator(TEXT_INTERPOLATOR)
            .start();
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
                updateSystemStatsAsync();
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

        final GradientDrawable normalBg = createPillButtonBg(false);
        final GradientDrawable focusedBg = createPillButtonBg(true);
        btn.setBackground(normalBg);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            btn.setBackground(hasFocus ? focusedBg : normalBg);
            int tint = hasFocus ? Color.BLACK : 0xEBFFFFFF;
            bluetoothIcon.setTint(tint);
            bluetoothCountView.setTextColor(tint);
            btn.animate().cancel();
            btn.animate()
                .scaleX(hasFocus ? 1.08f : 1f)
                .scaleY(hasFocus ? 1.08f : 1f)
                .setDuration(140)
                .start();
            if (hasFocus) {
                updateSpotlightText("__bluetooth__", "Remotes & Accessories", "Pair & manage Bluetooth devices");
            }
        });

        btn.setOnClickListener(v -> toggleDropdown(DROPDOWN_BT));
        return btn;
    }

    private GradientDrawable createPillButtonBg(boolean focused) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(19));
        if (focused) {
            bg.setColor(0xF2FFFFFF);
        } else {
            bg.setColor(0x16FFFFFF);
            bg.setStroke(dp(1), 0x24FFFFFF);
        }
        return bg;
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

        final GradientDrawable normalBg = createCircleButtonBg(false);
        final GradientDrawable focusedBg = createCircleButtonBg(true);
        btn.setBackground(normalBg);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            btn.setBackground(hasFocus ? focusedBg : normalBg);
            wifiIcon.setTint(hasFocus ? Color.BLACK : 0xEBFFFFFF);
            btn.animate().cancel();
            btn.animate()
                .scaleX(hasFocus ? 1.08f : 1f)
                .scaleY(hasFocus ? 1.08f : 1f)
                .setDuration(140)
                .start();
            if (hasFocus) {
                updateSpotlightText("__wifi__", "Network & Internet", "Wi-Fi & connection settings");
            }
        });

        btn.setOnClickListener(v -> toggleDropdown(DROPDOWN_WIFI));
        return btn;
    }

    private GradientDrawable createCircleButtonBg(boolean focused) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        if (focused) {
            bg.setColor(0xF2FFFFFF);
        } else {
            bg.setColor(0x16FFFFFF);
            bg.setStroke(dp(1), 0x24FFFFFF);
        }
        return bg;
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

    // --- TOP-RIGHT OTA UPDATE BUTTON & DROPDOWN ---
    private FrameLayout buildUpdateButton() {
        FrameLayout btn = new FrameLayout(this);
        int size = dp(38);
        btn.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        btn.setFocusable(true);
        btn.setClickable(true);

        updateIcon = new UpdateIconView(this);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(19), dp(19));
        iconLp.gravity = Gravity.CENTER;
        btn.addView(updateIcon, iconLp);

        updateNormalBg = createCircleButtonBg(false);
        updateAlertBg = new GradientDrawable();
        updateAlertBg.setShape(GradientDrawable.OVAL);
        updateAlertBg.setColor(0x224EA8FF);
        updateAlertBg.setStroke(dp(1.2f), 0xAA4EA8FF);
        updateFocusedBg = createCircleButtonBg(true);

        btn.setBackground(updateNormalBg);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            applyUpdateButtonBg(hasFocus);
            updateIcon.setTint(hasFocus ? Color.BLACK : 0xEBFFFFFF);
            btn.animate().cancel();
            btn.animate()
                .scaleX(hasFocus ? 1.08f : 1f)
                .scaleY(hasFocus ? 1.08f : 1f)
                .setDuration(140)
                .start();
            if (hasFocus) {
                if (latestRelease != null && latestRelease.isNewer) {
                    updateSpotlightText("__update__", "Software Update",
                        "OnyxTV " + latestRelease.tagName + " is ready to install");
                } else {
                    updateSpotlightText("__update__", "Software Updates",
                        "OnyxTV v" + installedVersionName + " • Check for updates");
                }
            }
        });

        btn.setOnClickListener(v -> toggleDropdown(DROPDOWN_UPDATE));
        return btn;
    }

    private void applyUpdateButtonBg(boolean focused) {
        if (updateButton == null) return;
        if (focused) {
            updateButton.setBackground(updateFocusedBg);
        } else if (latestRelease != null && latestRelease.isNewer) {
            updateButton.setBackground(updateAlertBg);
        } else {
            updateButton.setBackground(updateNormalBg);
        }
    }

    private LinearLayout createDropdownPanelShell() {
        LinearLayout panel = new LinearLayout(this) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(16));
        panel.setVisibility(View.GONE);
        panel.setAlpha(0f);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            dp(356), ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.topMargin = dp(84);
        lp.rightMargin = dp(PAGE_PAD_H_DP);
        panel.setLayoutParams(lp);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(18));
        bg.setColor(0xF514161D);
        bg.setStroke(dp(1), 0x2EFFFFFF);
        panel.setBackground(bg);
        return panel;
    }

    private View createDropdownDivider() {
        View d = new View(this);
        d.setBackgroundColor(0x18FFFFFF);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(1)
        );
        divLp.topMargin = dp(10);
        divLp.bottomMargin = dp(10);
        d.setLayoutParams(divLp);
        return d;
    }

    private TextView createDropdownActionButton(String text, View.OnClickListener listener) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        btn.setTypeface(SANS_MEDIUM);
        btn.setGravity(Gravity.CENTER);
        btn.setFocusable(true);
        btn.setClickable(true);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(36)
        );
        btnLp.topMargin = dp(14);
        btn.setLayoutParams(btnLp);

        final GradientDrawable btnNormal = createPillButtonBg(false);
        final GradientDrawable btnFocused = createPillButtonBg(true);
        btn.setBackground(btnNormal);
        btn.setTextColor(0xEBFFFFFF);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            btn.setBackground(hasFocus ? btnFocused : btnNormal);
            btn.setTextColor(hasFocus ? Color.BLACK : 0xEBFFFFFF);
        });
        btn.setOnClickListener(listener);
        return btn;
    }

    private LinearLayout buildBluetoothDropdown() {
        LinearLayout panel = createDropdownPanelShell();

        TextView title = new TextView(this);
        title.setText("Bluetooth");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        title.setTypeface(SANS_MEDIUM);
        title.setTextColor(Color.WHITE);
        title.setSingleLine(true);
        panel.addView(title);

        btStatusSubtitle = new TextView(this);
        btStatusSubtitle.setText("Checking devices…");
        btStatusSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btStatusSubtitle.setTypeface(SANS_MEDIUM);
        btStatusSubtitle.setTextColor(0x99FFFFFF);
        btStatusSubtitle.setSingleLine(true);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = dp(4);
        panel.addView(btStatusSubtitle, subLp);

        panel.addView(createDropdownDivider());

        final int maxListHeight = dp(148);
        btDevicesScroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxListHeight, MeasureSpec.AT_MOST));
            }
        };
        btDevicesScroll.setFocusable(true);
        btDevicesScroll.setVerticalScrollBarEnabled(true);
        btDevicesScroll.setScrollbarFadingEnabled(false);
        btDevicesScroll.setVerticalFadingEdgeEnabled(true);
        btDevicesScroll.setFadingEdgeLength(dp(12));
        btDevicesScroll.setPadding(dp(4), dp(2), dp(6), dp(2));

        final GradientDrawable listNormalBg = new GradientDrawable();
        listNormalBg.setShape(GradientDrawable.RECTANGLE);
        listNormalBg.setCornerRadius(dp(10));
        listNormalBg.setColor(Color.TRANSPARENT);
        final GradientDrawable listFocusedBg = new GradientDrawable();
        listFocusedBg.setShape(GradientDrawable.RECTANGLE);
        listFocusedBg.setCornerRadius(dp(10));
        listFocusedBg.setColor(0x10FFFFFF);
        listFocusedBg.setStroke(dp(1), 0x55FFFFFF);
        btDevicesScroll.setBackground(listNormalBg);
        btDevicesScroll.setOnFocusChangeListener((v, hasFocus) ->
            btDevicesScroll.setBackground(hasFocus ? listFocusedBg : listNormalBg)
        );

        btDevicesContainer = new LinearLayout(this);
        btDevicesContainer.setOrientation(LinearLayout.VERTICAL);
        btDevicesScroll.addView(btDevicesContainer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        panel.addView(btDevicesScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        btActionBtn = createDropdownActionButton("Remotes & Accessories", v -> {
            closeActiveDropdown(false);
            openBluetoothPairing();
        });
        panel.addView(btActionBtn);
        return panel;
    }

    private LinearLayout buildWifiDropdown() {
        LinearLayout panel = createDropdownPanelShell();

        TextView title = new TextView(this);
        title.setText("Network & Internet");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        title.setTypeface(SANS_MEDIUM);
        title.setTextColor(Color.WHITE);
        title.setSingleLine(true);
        panel.addView(title);

        wifiStatusSubtitle = new TextView(this);
        wifiStatusSubtitle.setText("Checking connection…");
        wifiStatusSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        wifiStatusSubtitle.setTypeface(SANS_MEDIUM);
        wifiStatusSubtitle.setTextColor(0x99FFFFFF);
        wifiStatusSubtitle.setSingleLine(true);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = dp(4);
        panel.addView(wifiStatusSubtitle, subLp);

        panel.addView(createDropdownDivider());

        wifiNetworkVal = addDropdownInfoRow(panel, "Network", "--", false);
        wifiIpVal = addDropdownInfoRow(panel, "IP Address", "--", true);
        wifiSignalVal = addDropdownInfoRow(panel, "Signal", "--", true);
        wifiSpeedVal = addDropdownInfoRow(panel, "Link Speed", "--", true);

        wifiActionBtn = createDropdownActionButton("Network Settings", v -> {
            closeActiveDropdown(false);
            openWifiSettings();
        });
        panel.addView(wifiActionBtn);
        return panel;
    }

    private TextView addDropdownInfoRow(LinearLayout parent, String label, String initialVal, boolean addTopMargin) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        if (addTopMargin) {
            rowLp.topMargin = dp(7);
        }

        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        lbl.setTypeface(SANS_REGULAR);
        lbl.setTextColor(0x88FFFFFF);
        lbl.setSingleLine(true);
        row.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView val = new TextView(this);
        val.setText(initialVal);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        val.setTypeface(SANS_MEDIUM);
        val.setTextColor(0xE8FFFFFF);
        val.setSingleLine(true);
        val.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(val);

        parent.addView(row, rowLp);
        return val;
    }

    private static class BtDeviceEntry {
        final String name;
        final boolean connected;
        final int batteryPct;

        BtDeviceEntry(String name, boolean connected, int batteryPct) {
            this.name = name;
            this.connected = connected;
            this.batteryPct = batteryPct;
        }
    }

    private void refreshBluetoothDropdownAsync() {
        if (isActivityDestroyed) return;
        bgExecutor.execute(() -> {
            boolean enabled = false;
            final List<BtDeviceEntry> items = new ArrayList<>();
            try {
                BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
                BluetoothAdapter adapter = bm != null ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
                if (adapter != null && adapter.isEnabled()) {
                    enabled = true;
                    Set<String> gattConnected = new HashSet<>();
                    if (bm != null) {
                        try {
                            for (BluetoothDevice d : bm.getConnectedDevices(BluetoothProfile.GATT)) {
                                if (d.getAddress() != null) gattConnected.add(d.getAddress());
                            }
                        } catch (Exception ignored) {}
                        try {
                            for (BluetoothDevice d : bm.getConnectedDevices(BluetoothProfile.GATT_SERVER)) {
                                if (d.getAddress() != null) gattConnected.add(d.getAddress());
                            }
                        } catch (Exception ignored) {}
                    }

                    Method isConnectedMethod = null;
                    Method getBatteryMethod = null;
                    try { isConnectedMethod = BluetoothDevice.class.getMethod("isConnected"); } catch (Exception ignored) {}
                    try { getBatteryMethod = BluetoothDevice.class.getMethod("getBatteryLevel"); } catch (Exception ignored) {}

                    Set<BluetoothDevice> bonded = adapter.getBondedDevices();
                    if (bonded != null) {
                        for (BluetoothDevice dev : bonded) {
                            String name = null;
                            try { name = dev.getName(); } catch (SecurityException ignored) {}
                            if (name == null || name.trim().isEmpty()) {
                                name = dev.getAddress() != null ? dev.getAddress() : "Bluetooth Device";
                            }
                            boolean conn = dev.getAddress() != null && gattConnected.contains(dev.getAddress());
                            if (!conn && isConnectedMethod != null) {
                                try {
                                    conn = Boolean.TRUE.equals(isConnectedMethod.invoke(dev));
                                } catch (Exception ignored) {}
                            }
                            int battery = -1;
                            if (conn && getBatteryMethod != null) {
                                try {
                                    Object res = getBatteryMethod.invoke(dev);
                                    if (res instanceof Integer) {
                                        int b = (Integer) res;
                                        if (b >= 0 && b <= 100) battery = b;
                                    }
                                } catch (Exception ignored) {}
                            }
                            items.add(new BtDeviceEntry(name, conn, battery));
                        }
                    }
                }
            } catch (Exception ignored) {}

            Collections.sort(items, (a, b) -> {
                if (a.connected != b.connected) return a.connected ? -1 : 1;
                return a.name.compareToIgnoreCase(b.name);
            });

            int connCount = 0;
            for (BtDeviceEntry e : items) {
                if (e.connected) connCount++;
            }
            final boolean fEnabled = enabled;
            final int fConnCount = connCount;

            handler.post(() -> {
                if (isActivityDestroyed || btDevicesContainer == null) return;
                btDevicesContainer.removeAllViews();
                if (!fEnabled) {
                    btStatusSubtitle.setText("Bluetooth is off");
                    btStatusSubtitle.setTextColor(0x99FFFFFF);
                    addBtEmptyLabel("Turn on Bluetooth in Remotes & Accessories.");
                    return;
                }

                btStatusSubtitle.setText(fConnCount + " connected  •  " + items.size() + " paired");
                btStatusSubtitle.setTextColor(fConnCount > 0 ? 0xFF6EE798 : 0x99FFFFFF);

                if (items.isEmpty()) {
                    addBtEmptyLabel("No paired devices yet.");
                    return;
                }

                for (int i = 0; i < items.size(); i++) {
                    BtDeviceEntry entry = items.get(i);
                    LinearLayout row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    );
                    if (i > 0) rLp.topMargin = dp(8);

                    View dot = new View(MainActivity.this);
                    int dotSize = dp(6);
                    LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dotSize, dotSize);
                    dLp.rightMargin = dp(9);
                    GradientDrawable dotBg = new GradientDrawable();
                    dotBg.setShape(GradientDrawable.OVAL);
                    dotBg.setColor(entry.connected ? 0xFF5CE08C : 0x44FFFFFF);
                    dot.setBackground(dotBg);
                    row.addView(dot, dLp);

                    TextView nameTv = new TextView(MainActivity.this);
                    nameTv.setText(entry.name);
                    nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                    nameTv.setTypeface(entry.connected ? SANS_MEDIUM : SANS_REGULAR);
                    nameTv.setTextColor(entry.connected ? 0xF0FFFFFF : 0x8CFFFFFF);
                    nameTv.setSingleLine(true);
                    nameTv.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    nLp.rightMargin = dp(8);
                    row.addView(nameTv, nLp);

                    TextView stTv = new TextView(MainActivity.this);
                    if (entry.connected && entry.batteryPct >= 0) {
                        stTv.setText(entry.batteryPct + "%");
                        stTv.setTextColor(0xB8FFFFFF);
                    } else if (entry.connected) {
                        stTv.setText("Connected");
                        stTv.setTextColor(0xFF6EE798);
                    } else {
                        stTv.setText("Saved");
                        stTv.setTextColor(0x66FFFFFF);
                    }
                    stTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    stTv.setTypeface(SANS_MEDIUM);
                    stTv.setSingleLine(true);
                    row.addView(stTv);

                    btDevicesContainer.addView(row, rLp);
                }
            });
        });
    }

    private void addBtEmptyLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(SANS_REGULAR);
        tv.setTextColor(0x99FFFFFF);
        btDevicesContainer.addView(tv);
    }

    private void refreshWifiDropdownAsync() {
        if (isActivityDestroyed) return;
        bgExecutor.execute(() -> {
            boolean connected = false;
            boolean isEthernet = false;
            String networkName = "Not connected";
            String ipAddr = "--";
            String signalText = "--";
            String speedText = "--";

            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm != null) {
                    Network active = cm.getActiveNetwork();
                    if (active != null) {
                        NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                        if (caps != null) {
                            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                                connected = true;
                                isEthernet = true;
                                networkName = "Ethernet";
                                signalText = "Wired";
                            } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                                connected = true;
                            }
                        }
                        LinkProperties lp = cm.getLinkProperties(active);
                        if (lp != null) {
                            for (LinkAddress la : lp.getLinkAddresses()) {
                                InetAddress addr = la.getAddress();
                                if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                                    ipAddr = addr.getHostAddress();
                                    break;
                                }
                            }
                        }
                    }
                }

                if (connected && !isEthernet) {
                    WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                    if (wm != null) {
                        WifiInfo wi = wm.getConnectionInfo();
                        if (wi != null) {
                            String ssid = wi.getSSID();
                            if (ssid != null && !ssid.isEmpty() && !"<unknown ssid>".equalsIgnoreCase(ssid)) {
                                if (ssid.startsWith("\"") && ssid.endsWith("\"") && ssid.length() >= 2) {
                                    ssid = ssid.substring(1, ssid.length() - 1);
                                }
                                networkName = ssid;
                            } else {
                                networkName = "Wi-Fi";
                            }

                            int rssi = wi.getRssi();
                            if (rssi > -120 && rssi < 0) {
                                String quality = rssi >= -55 ? "Excellent"
                                    : (rssi >= -67 ? "Good" : (rssi >= -76 ? "Fair" : "Weak"));
                                signalText = quality + " (" + rssi + " dBm)";
                            }

                            int speedMbps = wi.getLinkSpeed();
                            int freqMhz = wi.getFrequency();
                            if (speedMbps > 0) {
                                String band = freqMhz >= 4900 ? "5 GHz" : (freqMhz >= 2400 ? "2.4 GHz" : "");
                                speedText = band.isEmpty()
                                    ? (speedMbps + " Mbps")
                                    : (speedMbps + " Mbps (" + band + ")");
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}

            final boolean fConnected = connected;
            final String fNetwork = networkName;
            final String fIp = ipAddr;
            final String fSignal = signalText;
            final String fSpeed = speedText;

            handler.post(() -> {
                if (isActivityDestroyed || wifiStatusSubtitle == null) return;
                wifiStatusSubtitle.setText(fConnected ? "Connected" : "Offline");
                wifiStatusSubtitle.setTextColor(fConnected ? 0xFF6EE798 : 0xFFE86A6A);
                wifiNetworkVal.setText(fNetwork);
                wifiIpVal.setText(fIp);
                wifiSignalVal.setText(fSignal);
                wifiSpeedVal.setText(fSpeed);
            });
        });
    }

    private LinearLayout buildUpdateDropdown() {
        LinearLayout panel = createDropdownPanelShell();

        // Header title
        updateTitleView = new TextView(this);
        updateTitleView.setText("Software Update");
        updateTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        updateTitleView.setTypeface(SANS_MEDIUM);
        updateTitleView.setTextColor(Color.WHITE);
        updateTitleView.setSingleLine(true);
        panel.addView(updateTitleView);

        // Explicit installed vs available version line
        updateVersionView = new TextView(this);
        updateVersionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        updateVersionView.setTypeface(SANS_MEDIUM);
        updateVersionView.setTextColor(0x99FFFFFF);
        updateVersionView.setSingleLine(true);
        LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        verLp.topMargin = dp(4);
        panel.addView(updateVersionView, verLp);

        // Subtle divider before release notes
        updateDividerView = createDropdownDivider();
        panel.addView(updateDividerView);

        // Scrollable release notes area (D-pad scrollable when notes overflow)
        final int maxNotesHeight = dp(148);
        updateNotesScroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxNotesHeight, MeasureSpec.AT_MOST));
            }
        };
        updateNotesScroll.setFocusable(true);
        updateNotesScroll.setVerticalScrollBarEnabled(true);
        updateNotesScroll.setScrollbarFadingEnabled(false);
        updateNotesScroll.setVerticalFadingEdgeEnabled(true);
        updateNotesScroll.setFadingEdgeLength(dp(14));
        updateNotesScroll.setPadding(dp(8), dp(6), dp(10), dp(6));

        final GradientDrawable notesNormalBg = new GradientDrawable();
        notesNormalBg.setShape(GradientDrawable.RECTANGLE);
        notesNormalBg.setCornerRadius(dp(10));
        notesNormalBg.setColor(Color.TRANSPARENT);

        final GradientDrawable notesFocusedBg = new GradientDrawable();
        notesFocusedBg.setShape(GradientDrawable.RECTANGLE);
        notesFocusedBg.setCornerRadius(dp(10));
        notesFocusedBg.setColor(0x10FFFFFF);
        notesFocusedBg.setStroke(dp(1), 0x55FFFFFF);

        updateNotesScroll.setBackground(notesNormalBg);
        updateNotesScroll.setOnFocusChangeListener((v, hasFocus) ->
            updateNotesScroll.setBackground(hasFocus ? notesFocusedBg : notesNormalBg)
        );

        updateBodyView = new TextView(this);
        updateBodyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        updateBodyView.setTypeface(SANS_REGULAR);
        updateBodyView.setTextColor(0xB8FFFFFF);
        updateBodyView.setLineSpacing(dp(3), 1.0f);
        updateNotesScroll.addView(updateBodyView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        panel.addView(updateNotesScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        // Inline download progress block
        updateProgressGroup = new LinearLayout(this);
        updateProgressGroup.setOrientation(LinearLayout.VERTICAL);
        updateProgressGroup.setVisibility(View.GONE);
        LinearLayout.LayoutParams progGroupLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        progGroupLp.topMargin = dp(12);

        updateProgressBar = new MiniBarView(this);
        updateProgressGroup.addView(updateProgressBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(4)
        ));

        updateProgressLabel = new TextView(this);
        updateProgressLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        updateProgressLabel.setTypeface(SANS_MEDIUM);
        updateProgressLabel.setTextColor(0xCCFFFFFF);
        updateProgressLabel.setSingleLine(true);
        LinearLayout.LayoutParams progLblLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        progLblLp.topMargin = dp(6);
        updateProgressGroup.addView(updateProgressLabel, progLblLp);
        panel.addView(updateProgressGroup, progGroupLp);

        // Primary action button
        updateActionBtn = createDropdownActionButton("Check for Updates", v -> onUpdateActionClicked());
        panel.addView(updateActionBtn);

        return panel;
    }

    private void toggleDropdown(int target) {
        if (activeDropdown == target) {
            closeActiveDropdown(true);
            return;
        }
        if (activeDropdown != DROPDOWN_NONE) {
            closeActiveDropdown(false);
        }
        activeDropdown = target;

        final LinearLayout panel;
        final TextView focusBtn;
        if (target == DROPDOWN_BT) {
            refreshBluetoothDropdownAsync();
            if (btDevicesScroll != null) btDevicesScroll.scrollTo(0, 0);
            panel = btDropdown;
            focusBtn = btActionBtn;
        } else if (target == DROPDOWN_WIFI) {
            refreshWifiDropdownAsync();
            panel = wifiDropdown;
            focusBtn = wifiActionBtn;
        } else {
            refreshUpdateDropdownContent();
            if (updateNotesScroll != null) updateNotesScroll.scrollTo(0, 0);
            panel = updateDropdown;
            focusBtn = updateActionBtn;
        }

        panel.animate().cancel();
        panel.setVisibility(View.VISIBLE);
        panel.setAlpha(0f);
        panel.setTranslationY(-dp(8));
        panel.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(160)
            .setInterpolator(TEXT_INTERPOLATOR)
            .start();
        if (focusBtn != null) {
            focusBtn.requestFocus();
        }
    }

    private void closeActiveDropdown(boolean restoreButtonFocus) {
        final int prev = activeDropdown;
        if (prev == DROPDOWN_NONE) return;
        activeDropdown = DROPDOWN_NONE;

        final LinearLayout panel = prev == DROPDOWN_BT
            ? btDropdown
            : (prev == DROPDOWN_WIFI ? wifiDropdown : updateDropdown);
        final View ownerBtn = prev == DROPDOWN_BT
            ? bluetoothButton
            : (prev == DROPDOWN_WIFI ? wifiButton : updateButton);

        if (panel != null) {
            panel.animate().cancel();
            panel.animate()
                .alpha(0f)
                .translationY(-dp(6))
                .setDuration(130)
                .setInterpolator(TEXT_INTERPOLATOR)
                .withEndAction(() -> {
                    if (activeDropdown != prev) {
                        panel.setVisibility(View.GONE);
                    }
                })
                .start();
        }
        if (restoreButtonFocus && ownerBtn != null) {
            ownerBtn.requestFocus();
        }
    }

    private void refreshUpdateDropdownContent() {
        if (updateVersionView == null) return;
        // Keep updateActionBtn enabled at all times so Android TV never drops focus
        // onto another top-bar button while checking/downloading.
        if (latestRelease != null && latestRelease.isNewer) {
            updateTitleView.setText("Update Available");
            updateVersionView.setText("Installed v" + installedVersionName + "  →  New " + latestRelease.tagName);
            updateVersionView.setTextColor(0xFF7CB8FF);
            updateBodyView.setText(latestRelease.summary);
            if (!isDownloadingUpdate) {
                updateProgressGroup.setVisibility(View.GONE);
                updateActionBtn.setText("Update Now");
                updateActionBtn.setAlpha(1f);
            }
        } else {
            updateTitleView.setText("Software Update");
            updateVersionView.setText("Installed v" + installedVersionName + "  •  Up to date");
            updateVersionView.setTextColor(0x99FFFFFF);
            if (isCheckingUpdate) {
                updateBodyView.setText("Checking GitHub for the latest release…");
                updateActionBtn.setText("Checking…");
                updateActionBtn.setAlpha(0.72f);
            } else {
                updateBodyView.setText("You're running the latest version of OnyxTV.");
                updateActionBtn.setText("Check for Updates");
                updateActionBtn.setAlpha(1f);
            }
            updateProgressGroup.setVisibility(View.GONE);
        }
    }

    private void triggerUpdateCheck(final boolean userInitiated) {
        if (isCheckingUpdate || isDownloadingUpdate) return;
        isCheckingUpdate = true;
        if (userInitiated) {
            refreshUpdateDropdownContent();
        }
        OtaUpdater.checkForUpdate(installedVersionName, (info, error) -> {
            if (isActivityDestroyed) return;
            isCheckingUpdate = false;
            lastUpdateCheckMs = System.currentTimeMillis();
            if (info != null) {
                latestRelease = info;
                if (updateIcon != null) {
                    updateIcon.setHasUpdate(info.isNewer);
                }
                applyUpdateButtonBg(updateButton != null && updateButton.hasFocus());
            }
            refreshUpdateDropdownContent();
            if (userInitiated && error != null) {
                updateBodyView.setText(error);
            }
        });
    }

    private void onUpdateActionClicked() {
        if (isDownloadingUpdate || isCheckingUpdate) return;
        if (latestRelease != null && latestRelease.isNewer) {
            isDownloadingUpdate = true;
            updateProgressGroup.setVisibility(View.VISIBLE);
            updateProgressBar.setProgress(0f);
            updateProgressLabel.setText("Downloading " + latestRelease.tagName + "…");
            updateActionBtn.setText("Downloading…");
            updateActionBtn.setAlpha(0.72f);

            OtaUpdater.downloadAndInstall(this, latestRelease, new OtaUpdater.DownloadCallback() {
                @Override
                public void onProgress(int percent) {
                    if (isActivityDestroyed) return;
                    updateProgressBar.setProgress(percent / 100f);
                    updateProgressLabel.setText("Downloading… " + percent + "%");
                }

                @Override
                public void onInstalling() {
                    if (isActivityDestroyed) return;
                    updateProgressBar.setProgress(1f);
                    updateProgressLabel.setText("Opening installer…");
                    updateActionBtn.setText("Installing…");
                }

                @Override
                public void onError(String message) {
                    if (isActivityDestroyed) return;
                    onOtaDownloadFinished(message);
                }
            });
        } else {
            triggerUpdateCheck(true);
        }
    }

    private void onOtaDownloadFinished(String message) {
        isDownloadingUpdate = false;
        updateProgressGroup.setVisibility(View.GONE);
        updateActionBtn.setAlpha(1f);
        refreshUpdateDropdownContent();
        if (message != null && !message.isEmpty()) {
            updateBodyView.setText(message);
        }
    }

    private void registerOtaReceiver() {
        if (otaReceiverRegistered) return;
        try {
            IntentFilter f = new IntentFilter(OtaUpdater.ACTION_INSTALL_STATUS);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(otaInstallReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(otaInstallReceiver, f);
            }
            otaReceiverRegistered = true;
        } catch (Exception ignored) {}
    }

    private void unregisterOtaReceiver() {
        if (!otaReceiverRegistered) return;
        try {
            unregisterReceiver(otaInstallReceiver);
        } catch (Exception ignored) {}
        otaReceiverRegistered = false;
    }

    // --- LIVE STATUS UPDATES ---
    private void updateClock() {
        Date now = new Date();
        String t = timeFmt.format(now);
        String d = dateFmt.format(now);
        if (!t.equals(lastTimeStr)) {
            lastTimeStr = t;
            clockView.setText(t);
        }
        if (!d.equals(lastDateStr)) {
            lastDateStr = d;
            dateView.setText(d);
        }
    }

    private void updateSystemStatsAsync() {
        if (isActivityDestroyed) return;
        bgExecutor.execute(() -> {
            // 1. CPU
            final int cpuPct = readCpuPercent();
            final String cpuText = cpuPct >= 0 ? (cpuPct + "%") : "--";
            final float cpuRatio = cpuPct >= 0 ? (cpuPct / 100f) : 0f;

            // 2. RAM
            String ramText = "--";
            float ramRatio = 0f;
            try {
                ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                if (am != null) {
                    am.getMemoryInfo(mi);
                    double totalGb = mi.totalMem / (1024.0 * 1024.0 * 1024.0);
                    double usedGb = (mi.totalMem - mi.availMem) / (1024.0 * 1024.0 * 1024.0);
                    ramRatio = mi.totalMem > 0 ? (float) ((mi.totalMem - mi.availMem) / (double) mi.totalMem) : 0f;
                    ramText = String.format(Locale.US, "%.1f/%.1fG", usedGb, totalGb);
                }
            } catch (Exception ignored) {}

            // 3. Storage (/data)
            String diskText = "--";
            float diskRatio = 0f;
            try {
                StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
                long totalBytes = stat.getTotalBytes();
                long availBytes = stat.getAvailableBytes();
                long usedBytes = Math.max(0L, totalBytes - availBytes);
                double totalGb = totalBytes / (1024.0 * 1024.0 * 1024.0);
                double usedGb = usedBytes / (1024.0 * 1024.0 * 1024.0);
                diskRatio = totalBytes > 0 ? (float) (usedBytes / (double) totalBytes) : 0f;
                diskText = String.format(Locale.US, "%.1f/%.1fG", usedGb, totalGb);
            } catch (Exception ignored) {}

            final String fRamText = ramText;
            final float fRamRatio = ramRatio;
            final String fDiskText = diskText;
            final float fDiskRatio = diskRatio;

            handler.post(() -> {
                if (isActivityDestroyed) return;
                cpuMetric.update(cpuText, cpuRatio);
                ramMetric.update(fRamText, fRamRatio);
                storageMetric.update(fDiskText, fDiskRatio);
            });
        });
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

    private void updateBluetoothStatusAsync() {
        if (isActivityDestroyed) return;
        bgExecutor.execute(() -> {
            boolean enabled = true;
            String countText = "0";
            try {
                BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
                BluetoothAdapter adapter = bm != null ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
                if (adapter == null || !adapter.isEnabled()) {
                    enabled = false;
                    countText = "OFF";
                } else {
                    enabled = true;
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

                    countText = String.valueOf(connectedAddrs.size());
                }
            } catch (Exception ignored) {}

            final boolean fEnabled = enabled;
            final String fCountText = countText;
            handler.post(() -> {
                if (isActivityDestroyed) return;
                bluetoothIcon.setEnabledVisual(fEnabled);
                if (!fCountText.contentEquals(bluetoothCountView.getText())) {
                    bluetoothCountView.setText(fCountText);
                }
            });
        });
    }

    private static class AppEntry {
        final String pkg;
        final String label;
        final String subtitle;
        final Drawable icon;

        AppEntry(String pkg, String label, String subtitle, Drawable icon) {
            this.pkg = pkg;
            this.label = label;
            this.subtitle = subtitle;
            this.icon = icon;
        }
    }

    // --- APPS DOCK ---
    private void loadAppsAsync() {
        if (isActivityDestroyed) return;
        bgExecutor.execute(() -> {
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
            Map<String, String> labels = new HashMap<>();
            for (ResolveInfo ri : apps) {
                labels.put(ri.activityInfo.packageName, ri.loadLabel(pm).toString());
            }

            Collections.sort(apps, new Comparator<ResolveInfo>() {
                @Override
                public int compare(ResolveInfo a, ResolveInfo b) {
                    String paName = a.activityInfo.packageName;
                    String pbName = b.activityInfo.packageName;
                    int pa = PINNED_PRIORITY.getOrDefault(paName, 100);
                    int pb = PINNED_PRIORITY.getOrDefault(pbName, 100);
                    if (pa != pb) return Integer.compare(pa, pb);
                    String la = labels.getOrDefault(paName, "");
                    String lb = labels.getOrDefault(pbName, "");
                    return la.compareToIgnoreCase(lb);
                }
            });

            List<String> newPkgOrder = new ArrayList<>(apps.size());
            for (ResolveInfo ri : apps) {
                newPkgOrder.add(ri.activityInfo.packageName);
            }

            // Fast path: if the installed app list hasn't changed, skip rebuilding the dock
            synchronized (lastLoadedPackages) {
                if (!lastLoadedPackages.isEmpty() && lastLoadedPackages.equals(newPkgOrder)) {
                    handler.post(this::refreshRunningDotsAsync);
                    return;
                }
            }

            List<AppEntry> entries = new ArrayList<>(apps.size());
            for (ResolveInfo ri : apps) {
                String pkg = ri.activityInfo.packageName;
                String label = labels.getOrDefault(pkg, pkg);
                String subtitle = KNOWN_SUBTITLES.getOrDefault(pkg, "Application");
                Drawable icon = null;
                if (!AppGlyphs.hasCustomGlyph(pkg)) {
                    try {
                        icon = ri.loadIcon(pm);
                    } catch (Exception ignored) {}
                }
                entries.add(new AppEntry(pkg, label, subtitle, icon));
            }

            if (demoCarouselMode) {
                addDemoEntryIfMissing(entries, "com.netflix.ninja", "Netflix");
                addDemoEntryIfMissing(entries, "tv.twitch.android.app", "Twitch");
                addDemoEntryIfMissing(entries, "com.plexapp.android", "Plex");
                addDemoEntryIfMissing(entries, "com.spotify.tv.android", "Spotify");
                addDemoEntryIfMissing(entries, "com.stremio.one", "Stremio");
            }

            handler.post(() -> {
                if (isActivityDestroyed) return;
                synchronized (lastLoadedPackages) {
                    lastLoadedPackages.clear();
                    lastLoadedPackages.addAll(newPkgOrder);
                }
                populateDock(entries);
            });
        });
    }

    private void addDemoEntryIfMissing(List<AppEntry> entries, String pkg, String label) {
        for (AppEntry e : entries) {
            if (pkg.equals(e.pkg)) return;
        }
        entries.add(new AppEntry(pkg, label, KNOWN_SUBTITLES.getOrDefault(pkg, "Application"), null));
    }

    private void populateDock(List<AppEntry> entries) {
        String previouslyFocusedPkg = null;
        View cur = getCurrentFocus();
        if (cur instanceof AppCardView) {
            previouslyFocusedPkg = ((AppCardView) cur).packageName;
        }

        dockHost.removeAllViews();
        appCards.clear();

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int usableWidthPx = dm.widthPixels - (2 * dp(PAGE_PAD_H_DP));
        int count = entries.size();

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
            AppEntry entry = entries.get(i);
            final String pkg = entry.pkg;
            final String label = entry.label;

            AppCardView card = new AppCardView(this, pkg, label, entry.subtitle, entry.icon, cardW, cardH);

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

        refreshRunningDotsAsync();
    }

    private void refreshRunningDotsAsync() {
        if (isActivityDestroyed || appCards.isEmpty()) return;
        final List<AppCardView> snapshot = new ArrayList<>(appCards);
        bgExecutor.execute(() -> {
            PackageManager pm = getPackageManager();
            final boolean[] states = new boolean[snapshot.size()];
            for (int i = 0; i < snapshot.size(); i++) {
                String pkg = snapshot.get(i).packageName;
                if ("com.android.tv.settings".equals(pkg)) {
                    states[i] = false;
                    continue;
                }
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    states[i] = (ai.flags & ApplicationInfo.FLAG_STOPPED) == 0;
                } catch (Exception ignored) {}
            }
            handler.post(() -> {
                if (isActivityDestroyed) return;
                for (int i = 0; i < snapshot.size(); i++) {
                    snapshot.get(i).setRunning(states[i]);
                }
            });
        });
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

    /**
     * Crisp vector software-update download icon (arrow into tray) with a luminous
     * blue badge dot when a newer GitHub release is available.
     */
    private static class UpdateIconView extends View {
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrowPath = new Path();
        private final Path trayPath = new Path();
        private boolean hasUpdate = false;
        private float dotCx, dotCy, dotR;

        UpdateIconView(Context context) {
            super(context);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            dotHaloPaint.setStyle(Paint.Style.FILL);
            dotHaloPaint.setColor(0xFF14161D);
            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(0xFF4EA8FF);
            setTint(0xEBFFFFFF);
        }

        void setTint(int color) {
            strokePaint.setColor(color);
            dotHaloPaint.setColor(color == Color.BLACK ? 0xF2FFFFFF : 0xFF14161D);
            invalidate();
        }

        void setHasUpdate(boolean available) {
            if (hasUpdate != available) {
                hasUpdate = available;
                invalidate();
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            float stroke = Math.max(2.1f, Math.min(w, h) * 0.11f);
            strokePaint.setStrokeWidth(stroke);

            // Downward arrow shaft + chevron
            arrowPath.reset();
            arrowPath.moveTo(w * 0.50f, h * 0.16f);
            arrowPath.lineTo(w * 0.50f, h * 0.62f);
            arrowPath.moveTo(w * 0.31f, h * 0.45f);
            arrowPath.lineTo(w * 0.50f, h * 0.64f);
            arrowPath.lineTo(w * 0.69f, h * 0.45f);

            // Bottom rounded tray
            trayPath.reset();
            trayPath.moveTo(w * 0.18f, h * 0.64f);
            trayPath.lineTo(w * 0.18f, h * 0.78f);
            trayPath.quadTo(w * 0.18f, h * 0.84f, w * 0.25f, h * 0.84f);
            trayPath.lineTo(w * 0.75f, h * 0.84f);
            trayPath.quadTo(w * 0.82f, h * 0.84f, w * 0.82f, h * 0.78f);
            trayPath.lineTo(w * 0.82f, h * 0.64f);

            dotCx = w * 0.82f;
            dotCy = h * 0.18f;
            dotR = Math.max(3.4f, w * 0.16f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(arrowPath, strokePaint);
            canvas.drawPath(trayPath, strokePaint);
            if (hasUpdate) {
                canvas.drawCircle(dotCx, dotCy, dotR + 1.8f, dotHaloPaint);
                canvas.drawCircle(dotCx, dotCy, dotR, dotPaint);
            }
        }
    }
}
