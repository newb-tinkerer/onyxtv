package com.tvos.launcher;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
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
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * OnyxTV home activity.
 * Displays clock, event-driven RAM/disk stats, quick controls (Bluetooth, Wi-Fi, OnyxTV Settings),
 * spotlight text, and the app dock / full-bleed carousel.
 */
public class MainActivity extends Activity {

    private static final Interpolator ENTER_INTERPOLATOR = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final Interpolator EXIT_INTERPOLATOR = new PathInterpolator(0.4f, 0f, 0.2f, 1f);
    private static final int PAGE_PAD_H_DP = 52;
    private static final Typeface SANS_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface SANS_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface SANS_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    private FrameLayout rootContainer;
    private LinearLayout mainContent;
    private AmbientBackdropView backdrop;
    private TextView dateView;
    private TextView clockView;
    private TextView clockAmPmView;

    // Top-right telemetry HUD (event-driven RAM & Disk, zero background polling)
    private MetricItem ramMetric;
    private MetricItem storageMetric;

    // Top-right quick controls
    private boolean isCleaning = false;
    private LinearLayout bluetoothButton;
    private TopBarIcons.BluetoothIconView bluetoothIcon;
    private TextView bluetoothCountView;
    private GradientDrawable btNormalBg;
    private GradientDrawable btActiveBg;
    private GradientDrawable btFocusedBg;
    private FrameLayout wifiButton;
    private TopBarIcons.WifiIconView wifiIcon;
    private GradientDrawable wifiNormalBg;
    private GradientDrawable wifiActiveBg;
    private GradientDrawable wifiFocusedBg;
    private FrameLayout settingsButton;
    private TopBarIcons.LauncherSettingsIconView settingsIcon;
    private GradientDrawable settingsNormalBg;
    private GradientDrawable settingsActiveBg;
    private GradientDrawable settingsAlertBg;
    private GradientDrawable settingsFocusedBg;

    // Floating top-bar dropdowns (lazily inflated, shared single-active state)
    private static final int DROPDOWN_NONE = 0;
    private static final int DROPDOWN_BT = 1;
    private static final int DROPDOWN_WIFI = 2;
    private static final int DROPDOWN_SETTINGS = 3;
    private int activeDropdown = DROPDOWN_NONE;
    private View dropdownScrim;

    // Bluetooth dropdown UI
    private LinearLayout btDropdown;
    private TextView btTitleView;
    private TextView btStatusSubtitle;
    private ScrollView btDevicesScroll;
    private LinearLayout btDevicesContainer;
    private TextView btActionBtn;
    private boolean btUserNavigated = false;
    private boolean isDisconnectingBt = false;
    private volatile String activeRemoteInputName = null;

    // Wi-Fi dropdown UI
    private LinearLayout wifiDropdown;
    private TextView wifiTitleView;
    private TextView wifiStatusSubtitle;
    private TextView wifiNetworkLbl;
    private TextView wifiIpLbl;
    private TextView wifiSignalLbl;
    private TextView wifiSpeedLbl;
    private TextView wifiNetworkVal;
    private TextView wifiIpVal;
    private TextView wifiSignalVal;
    private TextView wifiSpeedVal;
    private TextView wifiPermBtn;
    private TextView wifiActionBtn;

    private static final int REQ_PERM_BT = 101;
    private static final int REQ_PERM_LOC = 102;

    // OnyxTV Settings dropdown UI & state (clock, home override, TV setup, remote shortcuts, hidden apps, OTA)
    private static final int SETTINGS_PAGE_MAIN = 0;
    private static final int SETTINGS_PAGE_REMOTE = 1;
    private static final int SETTINGS_PAGE_HIDDEN = 2;
    private static final int SETTINGS_PAGE_SETUP = 3;
    private int settingsPage = SETTINGS_PAGE_MAIN;

    private LinearLayout settingsDropdown;
    private ScrollView settingsScroll;
    private LinearLayout settingsMainPage;
    private LinearLayout settingsRemotePage;
    private LinearLayout settingsRemoteList;
    private TextView settingsRemoteAddBtn;
    private TextView settingsRemoteBackBtn;
    private boolean isCapturingRemoteKey = false;
    private LinearLayout settingsHiddenPage;
    private LinearLayout settingsHiddenList;
    private TextView settingsHiddenRestoreAllBtn;
    private TextView settingsHiddenBackBtn;
    private LinearLayout settingsSetupPage;
    private TextView settingsSetupIntro;
    private LinearLayout settingsSetupList;
    private TextView settingsSetupBackBtn;

    private TextView settingsTitleView;
    private TextView settingsVersionBadge;
    private SettingRow serviceWarningRow;
    private SettingRow clockRow;
    private SettingRow overrideHomeRow;
    private SettingRow tvSetupRow;
    private SettingRow remoteShortcutsRow;
    private SettingRow hiddenAppsRow;
    private SettingRow refreshPerfRow;
    private TextView updateTitleView;
    private TextView updateVersionView;
    private View updateDividerView;
    private ScrollView updateNotesScroll;
    private TextView updateBodyView;
    private LinearLayout updateProgressGroup;
    private TopBarIcons.MiniBarView updateProgressBar;
    private TextView updateProgressLabel;
    private TextView updateActionBtn;
    private boolean isCheckingUpdate = false;
    private boolean isDownloadingUpdate = false;
    private boolean otaCheckSucceeded = false;
    private OtaUpdater.ReleaseInfo latestRelease = null;
    private long lastUpdateCheckMs = 0L;
    private String installedVersionName = "1.0";
    private boolean otaReceiverRegistered = false;
    private boolean pkgReceiverRegistered = false;
    private boolean screenReceiverRegistered = false;
    private boolean timeReceiverRegistered = false;
    private boolean networkCallbackRegistered = false;
    private ConnectivityManager.NetworkCallback networkCallback;
    private volatile boolean lastNetConnected = true;
    private volatile boolean lastNetEthernet = false;
    private volatile boolean appsDirty = true;
    private volatile boolean isResumed = false;
    private String currentLang = OnyxStrings.LANG_EN;

    // Onyx-styled long-press app menu overlay
    private FrameLayout appMenuOverlay;
    private LinearLayout appMenuPanel;
    private TextView appMenuTitle;
    private TextView appMenuSubtitle;
    private LinearLayout appMenuItemsContainer;
    private boolean appMenuVisible = false;
    private String appMenuTargetPkg = null;
    private volatile String pendingAppInfoPkg = null;
    private View uninstallScrim;
    private final Runnable hideUninstallScrimRunnable = () -> {
        if (uninstallScrim != null && isResumed && !this.isActivityDestroyed) {
            uninstallScrim.animate().cancel();
            uninstallScrim.animate()
                .alpha(0f)
                .setDuration(OnyxPrefs.animDuration(200))
                .setInterpolator(EXIT_INTERPOLATOR)
                .withEndAction(() -> {
                    if (uninstallScrim != null && isResumed) {
                        uninstallScrim.setVisibility(View.GONE);
                    }
                })
                .start();
        }
    };

    // All installed launchable apps (including hidden ones, used for remote button assignment)
    private final List<AppEntry> allInstalledApps = new ArrayList<>();

    private LinearLayout heroTextGroup;
    private TextView spotlightTitle;
    private TextView spotlightSubtitle;
    private FrameLayout dockHost;
    private LinearLayout dockRowView;
    private HorizontalScrollView dockScrollView;
    private ObjectAnimator dockScrollAnim;
    private int dockGapPx = 0;
    private boolean isRearrangingApps = false;
    private AppCardView grabbedCard = null;
    private ValueAnimator rearrangeWiggleAnim;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor(r -> new Thread(() -> {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        r.run();
    }, "OnyxTV-MainBg"));
    private final ActivityManager.MemoryInfo reusableMemInfo = new ActivityManager.MemoryInfo();
    private final Map<String, Drawable> appIconCache = new HashMap<>();
    private SimpleDateFormat timeFmt24 = new SimpleDateFormat("HH:mm", Locale.US);
    private SimpleDateFormat timeFmt12 = new SimpleDateFormat("h:mm", Locale.US);
    private SimpleDateFormat amPmFmt = new SimpleDateFormat("a", Locale.US);
    private SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, MMM d", Locale.ENGLISH);

    private final List<AppCardView> appCards = new ArrayList<>();
    private final List<String> lastLoadedPackages = new ArrayList<>();
    private final Set<String> knownDockPackages = new HashSet<>();
    private String lastSpotlightPkg = "";
    private String lastFocusedDockPkg = null;
    private String lastTimeStr = "";
    private String lastAmPmStr = "";
    private String lastDateStr = "";
    private volatile boolean isActivityDestroyed = false;

    private static Method cachedBtIsConnectedMethod = null;
    private static boolean btIsConnectedChecked = false;
    private static Method cachedBtGetBatteryMethod = null;
    private static boolean btGetBatteryChecked = false;

    private static final Map<String, Integer> PINNED_PRIORITY = new HashMap<>();

    static {
        PINNED_PRIORITY.put("org.jellyfin.androidtv", 1);
        PINNED_PRIORITY.put("org.moonfin.androidtv", 1);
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
                        onOtaDownloadFinished(str("upd_no_installer"));
                    }
                }
            } else if (status == PackageInstaller.STATUS_SUCCESS) {
                isDownloadingUpdate = false;
                closeActiveDropdown(true);
                Toast.makeText(MainActivity.this, str("upd_updated"), Toast.LENGTH_SHORT).show();
            } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                onOtaDownloadFinished(str("upd_cancelled"));
                Toast.makeText(MainActivity.this, str("upd_cancelled"), Toast.LENGTH_SHORT).show();
            } else {
                String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                String err = msg != null && !msg.isEmpty() ? msg : str("upd_failed");
                onOtaDownloadFinished(err);
                Toast.makeText(MainActivity.this, err, Toast.LENGTH_SHORT).show();
            }
        }
    };

    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Uri data = intent != null ? intent.getData() : null;
            String changedPkg = data != null ? data.getSchemeSpecificPart() : null;
            if (changedPkg != null) {
                synchronized (appIconCache) {
                    appIconCache.remove(changedPkg);
                    String prefix = changedPkg + "/";
                    appIconCache.entrySet().removeIf(e -> e.getKey().startsWith(prefix));
                }
            }
            appsDirty = true;
            synchronized (lastLoadedPackages) {
                lastLoadedPackages.clear();
            }
            loadAppsAsync();
            updateSystemStatsAsync();

            if (intent != null && Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())
                    && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                String watched = pendingAppInfoPkg;
                if (changedPkg != null && changedPkg.equals(watched)) {
                    pendingAppInfoPkg = null;
                    if (!RemoteButtonService.returnToHome()) {
                        try {
                            Intent home = new Intent(MainActivity.this, MainActivity.class);
                            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                            startActivity(home);
                        } catch (Exception ignored) {}
                    }
                }
            }
        }
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                stopRearrangeWiggleAnimator();
            } else if (Intent.ACTION_SCREEN_ON.equals(action) && isResumed && !isActivityDestroyed) {
                updateClock();
                updateSystemStatsAsync();
                updateWifiStatusAsync();
                updateBluetoothStatusAsync();
                refreshRunningDotsAsync();
                if (isRearrangingApps) {
                    startRearrangeWiggleAnimator();
                }
            }
        }
    };

    private final BroadcastReceiver bluetoothReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateBluetoothStatusAsync();
            if (activeDropdown == DROPDOWN_BT) {
                refreshBluetoothDropdownAsync();
            }
        }
    };
    private boolean btReceiverRegistered = false;

    private final BroadcastReceiver timeTickReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateClock();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        OnyxPrefs.refreshAnimScale(this);
        currentLang = OnyxPrefs.getLanguage(this);
        dateFmt = new SimpleDateFormat("EEEE, MMM d", OnyxStrings.getLocale(currentLang));

        // AmbientBackdropView is opaque and fills the screen; remove window background overdraw
        getWindow().setBackgroundDrawable(null);

        FrameLayout root = new FrameLayout(this);
        root.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        rootContainer = root;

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
        mainContent = content;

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
        dateView.setTypeface(SANS_LIGHT);
        dateView.setTextColor(0xA6FFFFFF);
        dateView.setLetterSpacing(0.03f);
        dateView.setSingleLine(true);
        dateClockCol.addView(dateView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout clockRowLayout = new LinearLayout(this);
        clockRowLayout.setOrientation(LinearLayout.HORIZONTAL);
        clockRowLayout.setGravity(Gravity.BOTTOM);
        clockRowLayout.setClipChildren(false);
        clockRowLayout.setClipToPadding(false);

        clockView = new TextView(this);
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 112f);
        clockView.setTypeface(SANS_LIGHT);
        clockView.setTextColor(0xF5FFFFFF);
        clockView.setLetterSpacing(-0.035f);
        clockView.setIncludeFontPadding(false);
        clockView.setSingleLine(true);
        clockView.setMaxLines(1);
        LinearLayout.LayoutParams clkLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        // Optical alignment: compensate for 112sp glyph left side-bearing & top ascender metric
        clkLp.leftMargin = dp(-6);
        clkLp.topMargin = dp(-10);
        clockRowLayout.addView(clockView, clkLp);

        clockAmPmView = new TextView(this);
        clockAmPmView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        clockAmPmView.setTypeface(SANS_LIGHT);
        clockAmPmView.setTextColor(0x88FFFFFF);
        clockAmPmView.setLetterSpacing(0.04f);
        clockAmPmView.setSingleLine(true);
        clockAmPmView.setMaxLines(1);
        clockAmPmView.setVisibility(View.GONE);
        LinearLayout.LayoutParams amPmLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        amPmLp.leftMargin = dp(8);
        amPmLp.bottomMargin = dp(18);
        clockRowLayout.addView(clockAmPmView, amPmLp);

        dateClockCol.addView(clockRowLayout, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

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

        settingsButton = buildSettingsButton();
        rightStatus.addView(settingsButton);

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
        heroTextGroup.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        spotlightTitle = new TextView(this);
        spotlightTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f);
        spotlightTitle.setTypeface(SANS_LIGHT);
        spotlightTitle.setTextColor(Color.WHITE);
        spotlightTitle.setLetterSpacing(-0.02f);
        spotlightTitle.setSingleLine(true);
        spotlightTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroTextGroup.addView(spotlightTitle, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        spotlightSubtitle = new TextView(this);
        spotlightSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        spotlightSubtitle.setTypeface(SANS_REGULAR);
        spotlightSubtitle.setTextColor(0x9EFFFFFF);
        spotlightSubtitle.setLetterSpacing(0.03f);
        spotlightSubtitle.setSingleLine(true);
        spotlightSubtitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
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

        // Floating dropdowns, app menu & scrims are lazily inflated on first open
        setContentView(root);

        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pi.versionName != null && !pi.versionName.isEmpty()) {
                installedVersionName = pi.versionName;
            }
        } catch (Exception ignored) {}
        registerOtaReceiver();
        registerPackageReceiver();
        registerScreenReceiver();

        updateClock();

        // Check GitHub Releases after initial UI settles
        handler.postDelayed(() -> triggerUpdateCheck(false), 2500);

        // For TV-only installs (no ADB deploy.sh), open the 1-minute TV Setup checklist once
        if (!OnyxPrefs.isSetupPrompted(this)) {
            if (RemoteButtonService.isEnabledInSettings(this)) {
                OnyxPrefs.setSetupPrompted(this, true);
            } else {
                handler.postDelayed(() -> {
                    if (isActivityDestroyed || !isResumed) return;
                    OnyxPrefs.setSetupPrompted(this, true);
                    if (!RemoteButtonService.isEnabledInSettings(this)
                            && activeDropdown == DROPDOWN_NONE && !appMenuVisible) {
                        openSettingsSetupPage();
                    }
                }, 650);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isResumed = true;
        OnyxPrefs.refreshAnimScale(this);
        pendingAppInfoPkg = null;
        if (uninstallScrim != null && uninstallScrim.getVisibility() == View.VISIBLE) {
            handler.removeCallbacks(hideUninstallScrimRunnable);
            handler.postDelayed(hideUninstallScrimRunnable, 220);
        }
        registerBluetoothReceiver();
        registerTimeReceiver();
        registerNetworkCallback();
        updateClock();
        updateSystemStatsAsync();
        updateWifiStatusAsync();
        updateBluetoothStatusAsync();
        if (activeDropdown == DROPDOWN_SETTINGS) {
            if (settingsPage == SETTINGS_PAGE_SETUP) {
                rebuildSetupChecklist();
            } else {
                refreshSettingsDropdownContent();
            }
        } else if (activeDropdown == DROPDOWN_BT) {
            refreshBluetoothDropdownAsync();
        } else if (activeDropdown == DROPDOWN_WIFI) {
            refreshWifiDropdownAsync();
        }
        if (appsDirty) {
            loadAppsAsync();
        } else {
            refreshRunningDotsAsync();
        }
        if (isRearrangingApps) {
            startRearrangeWiggleAnimator();
        }
        // Periodically re-check GitHub Releases every 6 hours (or retry if no check succeeded yet)
        if ((!otaCheckSucceeded && lastUpdateCheckMs == 0L)
                || (otaCheckSucceeded && (System.currentTimeMillis() - lastUpdateCheckMs) > 6L * 60L * 60L * 1000L)) {
            handler.postDelayed(() -> triggerUpdateCheck(false), 2500);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        isResumed = false;
        stopRearrangeWiggleAnimator();
        if (dockScrollAnim != null) {
            dockScrollAnim.cancel();
            dockScrollAnim = null;
        }
        handler.removeCallbacks(hideUninstallScrimRunnable);
        if (uninstallScrim != null && uninstallScrim.getVisibility() == View.VISIBLE) {
            uninstallScrim.animate().cancel();
            uninstallScrim.setAlpha(1f);
        }
        unregisterBluetoothReceiver();
        unregisterTimeReceiver();
        unregisterNetworkCallback();
    }

    @Override
    protected void onStop() {
        super.onStop();
        cancelRemoteKeyCapture();
    }

    @Override
    protected void onDestroy() {
        isActivityDestroyed = true;
        stopRearrangeWiggleAnimator();
        cancelRemoteKeyCapture();
        unregisterOtaReceiver();
        unregisterPackageReceiver();
        unregisterScreenReceiver();
        handler.removeCallbacksAndMessages(null);
        bgExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null) {
            InputDevice dev = event.getDevice();
            if (dev != null && dev.getName() != null && !dev.getName().isEmpty()
                    && !dev.isVirtual()) {
                activeRemoteInputName = dev.getName();
            }
        }
        if (appMenuVisible) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    closeAppMenu(true);
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    moveFocusInContainer(appMenuItemsContainer, code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1);
                }
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        if (activeDropdown != DROPDOWN_NONE) {
            int code = event.getKeyCode();
            if (isCapturingRemoteKey) {
                if (code == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    cancelRemoteKeyCapture();
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (activeDropdown == DROPDOWN_SETTINGS && settingsPage != SETTINGS_PAGE_MAIN) {
                        showSettingsPage(SETTINGS_PAGE_MAIN);
                    } else {
                        closeActiveDropdown(true);
                    }
                }
                return true;
            }
            if (activeDropdown == DROPDOWN_SETTINGS) {
                View focused = getCurrentFocus();
                if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        int delta = (code == KeyEvent.KEYCODE_DPAD_RIGHT) ? 1 : -1;
                        handleSettingsHorizontalKey(focused, delta);
                    }
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        int dir = (code == KeyEvent.KEYCODE_DPAD_DOWN) ? 1 : -1;
                        if (focused == updateNotesScroll && updateNotesScroll.canScrollVertically(dir)) {
                            updateNotesScroll.smoothScrollBy(0, dir * dp(44));
                        } else {
                            moveFocusInSettingsDropdown(dir);
                        }
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                return true;
            }
            if (activeDropdown == DROPDOWN_BT) {
                if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        btUserNavigated = true;
                        int dir = (code == KeyEvent.KEYCODE_DPAD_DOWN) ? 1 : -1;
                        View focused = getCurrentFocus();
                        if (focused == btDevicesScroll && btDevicesScroll.canScrollVertically(dir)) {
                            btDevicesScroll.smoothScrollBy(0, dir * dp(44));
                        } else {
                            moveFocusInBluetoothDropdown(dir);
                        }
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    boolean hasPerm = wifiPermBtn != null && wifiPermBtn.getVisibility() == View.VISIBLE;
                    if (hasPerm) {
                        if (code == KeyEvent.KEYCODE_DPAD_UP) {
                            wifiPermBtn.requestFocus();
                        } else if (getCurrentFocus() == wifiPermBtn && wifiActionBtn != null) {
                            wifiActionBtn.requestFocus();
                        } else if (wifiActionBtn != null && !wifiActionBtn.hasFocus()) {
                            wifiPermBtn.requestFocus();
                        }
                    } else if (code == KeyEvent.KEYCODE_DPAD_DOWN && wifiActionBtn != null && !wifiActionBtn.hasFocus()) {
                        wifiActionBtn.requestFocus();
                    }
                }
                return true;
            }
        }
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (isRearrangingApps) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (grabbedCard != null) {
                        dropGrabbedCard();
                    } else {
                        exitRearrangeMode();
                    }
                }
                return true;
            }
            return true;
        }
        if (isRearrangingApps) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    if (grabbedCard != null) {
                        dropGrabbedCard();
                    } else {
                        View cur = getCurrentFocus();
                        if (cur instanceof AppCardView) {
                            grabCardForRearrange((AppCardView) cur);
                        }
                    }
                }
                return true;
            }
            if (grabbedCard != null && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    swapGrabbedCard(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                }
                return true;
            }
        } else if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            View cur = getCurrentFocus();
            if (cur == bluetoothButton || cur == wifiButton || cur == settingsButton) {
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (!appCards.isEmpty()) {
                        AppCardView target = appCards.get(0);
                        if (lastFocusedDockPkg != null) {
                            for (AppCardView c : appCards) {
                                if (lastFocusedDockPkg.equals(c.packageName)) {
                                    target = c;
                                    break;
                                }
                            }
                        }
                        target.requestFocus();
                    }
                    return true;
                }
                if ((code == KeyEvent.KEYCODE_DPAD_LEFT && cur == bluetoothButton)
                        || (code == KeyEvent.KEYCODE_DPAD_RIGHT && cur == settingsButton)
                        || code == KeyEvent.KEYCODE_DPAD_UP) {
                    return true;
                }
            }
            if (!appCards.isEmpty()
                    && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)
                    && cur instanceof AppCardView) {
                int idx = appCards.indexOf(cur);
                if ((code == KeyEvent.KEYCODE_DPAD_LEFT && idx == 0)
                        || (code == KeyEvent.KEYCODE_DPAD_RIGHT && idx == appCards.size() - 1)) {
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void registerPackageReceiver() {
        if (pkgReceiverRegistered) return;
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_PACKAGE_ADDED);
            f.addAction(Intent.ACTION_PACKAGE_REMOVED);
            f.addAction(Intent.ACTION_PACKAGE_REPLACED);
            f.addAction(Intent.ACTION_PACKAGE_CHANGED);
            f.addDataScheme("package");
            registerReceiver(packageReceiver, f);
            pkgReceiverRegistered = true;
        } catch (Exception ignored) {}
    }

    private void unregisterPackageReceiver() {
        if (!pkgReceiverRegistered) return;
        try {
            unregisterReceiver(packageReceiver);
        } catch (Exception ignored) {}
        pkgReceiverRegistered = false;
    }

    private void registerScreenReceiver() {
        if (screenReceiverRegistered) return;
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(screenReceiver, f);
            screenReceiverRegistered = true;
        } catch (Exception ignored) {}
    }

    private void unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return;
        try {
            unregisterReceiver(screenReceiver);
        } catch (Exception ignored) {}
        screenReceiverRegistered = false;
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

    private void registerTimeReceiver() {
        if (timeReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_TIME_TICK);
            filter.addAction(Intent.ACTION_TIME_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            registerReceiver(timeTickReceiver, filter);
            timeReceiverRegistered = true;
        } catch (Exception ignored) {}
    }

    private void unregisterTimeReceiver() {
        if (!timeReceiverRegistered) return;
        try {
            unregisterReceiver(timeTickReceiver);
        } catch (Exception ignored) {}
        timeReceiverRegistered = false;
    }

    private void registerNetworkCallback() {
        if (networkCallbackRegistered) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            if (networkCallback == null) {
                networkCallback = new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        updateWifiStatusAsync();
                        if (!otaCheckSucceeded && !isActivityDestroyed) {
                            handler.postDelayed(() -> {
                                if (!otaCheckSucceeded && !isActivityDestroyed) {
                                    triggerUpdateCheck(false);
                                }
                            }, 1200);
                        }
                    }

                    @Override
                    public void onLost(Network network) {
                        updateWifiStatusAsync();
                    }

                    @Override
                    public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                        if (caps == null) return;
                        boolean isEth = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
                        boolean isConn = isEth || caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                        if (isConn != lastNetConnected || isEth != lastNetEthernet) {
                            lastNetConnected = isConn;
                            lastNetEthernet = isEth;
                            handler.post(() -> {
                                if (!isActivityDestroyed && wifiIcon != null) {
                                    wifiIcon.setNetworkState(isConn, isEth);
                                }
                            });
                        }
                    }
                };
            }
            cm.registerDefaultNetworkCallback(networkCallback);
            networkCallbackRegistered = true;
        } catch (Exception ignored) {}
    }

    private void unregisterNetworkCallback() {
        if (!networkCallbackRegistered || networkCallback == null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                cm.unregisterNetworkCallback(networkCallback);
            }
        } catch (Exception ignored) {}
        networkCallbackRegistered = false;
    }

    // --- TOP-RIGHT TELEMETRY CAPSULE (RAM | DISK — 100% event-driven) ---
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

        ramMetric = new MetricItem(this, str("metric_ram"), dp(84));
        storageMetric = new MetricItem(this, str("metric_disk"), dp(90));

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

    // --- CLEAR PROCESSES / PERFORMANCE RESET ---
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

        // Fallback if accessibility service is disabled: silent background sweep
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
                Set<String> protectedPkgs = OnyxPrefs.getProtectedPackages(MainActivity.this);
                for (ApplicationInfo app : pm.getInstalledApplications(0)) {
                    String pkg = app.packageName;
                    if (pkg == null || pkg.equals(selfPkg) || protectedPkgs.contains(pkg)
                            || pkg.equals("android")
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
                    ? fmt("toast_cleared_mb", finalFreed)
                    : str("toast_cleared");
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

        bluetoothIcon = new TopBarIcons.BluetoothIconView(this);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(13), dp(17));
        iconLp.rightMargin = dp(6);
        btn.addView(bluetoothIcon, iconLp);

        bluetoothCountView = new TextView(this);
        bluetoothCountView.setText("0");
        bluetoothCountView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        bluetoothCountView.setTypeface(SANS_MEDIUM);
        bluetoothCountView.setTextColor(0xEBFFFFFF);
        bluetoothCountView.setSingleLine(true);
        btn.addView(bluetoothCountView);

        btNormalBg = createPillButtonBg(false);
        btActiveBg = createActivePillButtonBg();
        btFocusedBg = createPillButtonBg(true);
        btn.setBackground(btNormalBg);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            applyBluetoothButtonBg(hasFocus);
            int tint = hasFocus ? Color.BLACK : 0xEBFFFFFF;
            bluetoothIcon.setTint(tint);
            bluetoothCountView.setTextColor(tint);
            btn.animate().cancel();
            btn.animate()
                .scaleX(hasFocus ? 1.08f : 1f)
                .scaleY(hasFocus ? 1.08f : 1f)
                .setDuration(OnyxPrefs.animDuration(170))
                .setInterpolator(ENTER_INTERPOLATOR)
                .start();
            if (hasFocus && activeDropdown == DROPDOWN_NONE && !appMenuVisible) {
                updateSpotlightText("__bluetooth__", str("spot_bt_title"), str("spot_bt_sub"));
            }
        });

        btn.setOnClickListener(v -> toggleDropdown(DROPDOWN_BT));
        return btn;
    }

    private void applyBluetoothButtonBg(boolean focused) {
        if (bluetoothButton == null) return;
        if (focused) {
            bluetoothButton.setBackground(btFocusedBg);
        } else if (activeDropdown == DROPDOWN_BT) {
            bluetoothButton.setBackground(btActiveBg);
        } else {
            bluetoothButton.setBackground(btNormalBg);
        }
    }

    private GradientDrawable createActivePillButtonBg() {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(19));
        bg.setColor(0x28FFFFFF);
        bg.setStroke(dp(1), 0x70FFFFFF);
        return bg;
    }

    private GradientDrawable createActiveCircleButtonBg() {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0x28FFFFFF);
        bg.setStroke(dp(1), 0x70FFFFFF);
        return bg;
    }

    private void updateTopBarActiveStates() {
        applyBluetoothButtonBg(bluetoothButton != null && bluetoothButton.hasFocus());
        applyWifiButtonBg(wifiButton != null && wifiButton.hasFocus());
        applySettingsButtonBg(settingsButton != null && settingsButton.hasFocus());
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

    private void openBluetoothSettings() {
        // 1. Direct Google TV / Android TV "Remotes & Accessories" slice (works when WRITE_SECURE_SETTINGS is granted)
        PackageManager pm = getPackageManager();
        String sliceUri = null;
        if (pm.resolveContentProvider("com.android.tv.settings.accessories.sliceprovider", 0) != null) {
            sliceUri = "content://com.android.tv.settings.accessories.sliceprovider/general";
        } else if (pm.resolveContentProvider("com.google.android.tv.btservices.settings.sliceprovider", 0) != null) {
            sliceUri = "content://com.google.android.tv.btservices.settings.sliceprovider/general";
        }
        if (sliceUri != null) {
            try {
                Intent slice = new Intent("android.settings.SLICE_SETTINGS");
                slice.putExtra("slice_uri", sliceUri);
                slice.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(slice);
                return;
            } catch (Exception ignored) {}
        }

        // 2. Non-pairing Android Bluetooth Settings (skip if device resolves it to AddAccessoryActivity)
        try {
            Intent bt = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            ResolveInfo ri = pm.resolveActivity(bt, 0);
            if (ri != null && ri.activityInfo != null
                    && ri.activityInfo.name != null
                    && !ri.activityInfo.name.contains("AddAccessory")) {
                bt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(bt);
                return;
            }
        } catch (Exception ignored) {}

        // 3. OTA-safe Chromecast / Google TV path: open Settings and jump straight into Remotes & Accessories
        if (RemoteButtonService.isReady() && RemoteButtonService.triggerOpenRemotesAndAccessories()) {
            return;
        }

        // 4. Safe fallback: main TV Settings (never jump directly into pairing scan)
        try {
            Intent fallback = new Intent(Settings.ACTION_SETTINGS);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(fallback);
        } catch (Exception ignored) {}
    }

    // --- TOP-RIGHT WI-FI CIRCLE BUTTON ---
    private FrameLayout buildWifiButton() {
        FrameLayout btn = new FrameLayout(this);
        int size = dp(38);
        btn.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        btn.setFocusable(true);
        btn.setClickable(true);

        wifiIcon = new TopBarIcons.WifiIconView(this);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(19), dp(17));
        iconLp.gravity = Gravity.CENTER;
        btn.addView(wifiIcon, iconLp);

        wifiNormalBg = createCircleButtonBg(false);
        wifiActiveBg = createActiveCircleButtonBg();
        wifiFocusedBg = createCircleButtonBg(true);
        btn.setBackground(wifiNormalBg);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            applyWifiButtonBg(hasFocus);
            wifiIcon.setTint(hasFocus ? Color.BLACK : 0xEBFFFFFF);
            btn.animate().cancel();
            btn.animate()
                .scaleX(hasFocus ? 1.08f : 1f)
                .scaleY(hasFocus ? 1.08f : 1f)
                .setDuration(OnyxPrefs.animDuration(170))
                .setInterpolator(ENTER_INTERPOLATOR)
                .start();
            if (hasFocus && activeDropdown == DROPDOWN_NONE && !appMenuVisible) {
                updateSpotlightText("__wifi__", str("spot_wifi_title"), str("spot_wifi_sub"));
            }
        });

        btn.setOnClickListener(v -> toggleDropdown(DROPDOWN_WIFI));
        return btn;
    }

    private void applyWifiButtonBg(boolean focused) {
        if (wifiButton == null) return;
        if (focused) {
            wifiButton.setBackground(wifiFocusedBg);
        } else if (activeDropdown == DROPDOWN_WIFI) {
            wifiButton.setBackground(wifiActiveBg);
        } else {
            wifiButton.setBackground(wifiNormalBg);
        }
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

    // --- TOP-RIGHT ONYXTV SETTINGS BUTTON & DROPDOWN ---
    private FrameLayout buildSettingsButton() {
        FrameLayout btn = new FrameLayout(this);
        int size = dp(38);
        btn.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        btn.setFocusable(true);
        btn.setClickable(true);

        settingsIcon = new TopBarIcons.LauncherSettingsIconView(this);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(19), dp(19));
        iconLp.gravity = Gravity.CENTER;
        btn.addView(settingsIcon, iconLp);

        settingsNormalBg = createCircleButtonBg(false);
        settingsActiveBg = createActiveCircleButtonBg();
        settingsAlertBg = new GradientDrawable();
        settingsAlertBg.setShape(GradientDrawable.OVAL);
        settingsAlertBg.setColor(0x224EA8FF);
        settingsAlertBg.setStroke(dp(1.2f), 0xAA4EA8FF);
        settingsFocusedBg = createCircleButtonBg(true);

        btn.setBackground(settingsNormalBg);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            applySettingsButtonBg(hasFocus);
            settingsIcon.setTint(hasFocus ? Color.BLACK : 0xEBFFFFFF);
            btn.animate().cancel();
            btn.animate()
                .scaleX(hasFocus ? 1.08f : 1f)
                .scaleY(hasFocus ? 1.08f : 1f)
                .setDuration(OnyxPrefs.animDuration(170))
                .setInterpolator(ENTER_INTERPOLATOR)
                .start();
            if (hasFocus && activeDropdown == DROPDOWN_NONE && !appMenuVisible) {
                updateSettingsSpotlight();
            }
        });

        btn.setOnClickListener(v -> toggleDropdown(DROPDOWN_SETTINGS));
        return btn;
    }

    private void updateSettingsSpotlight() {
        if (latestRelease != null && latestRelease.isNewer) {
            updateSpotlightText("__settings__", str("spot_settings_title"),
                fmt("spot_settings_update", latestRelease.tagName));
        } else {
            updateSpotlightText("__settings__", str("spot_settings_title"),
                fmt("spot_settings_sub", installedVersionName));
        }
    }

    private void applySettingsButtonBg(boolean focused) {
        if (settingsButton == null) return;
        if (focused) {
            settingsButton.setBackground(settingsFocusedBg);
        } else if (activeDropdown == DROPDOWN_SETTINGS) {
            settingsButton.setBackground(settingsActiveBg);
        } else if (latestRelease != null && latestRelease.isNewer) {
            settingsButton.setBackground(settingsAlertBg);
        } else {
            settingsButton.setBackground(settingsNormalBg);
        }
    }

    private void setBackgroundFocusBlocked(boolean blocked) {
        if (mainContent != null) {
            mainContent.setDescendantFocusability(
                blocked ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS
            );
        }
    }

    private void ensureDropdownScrim() {
        if (dropdownScrim != null || rootContainer == null) return;
        dropdownScrim = new View(this) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
        dropdownScrim.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        dropdownScrim.setBackgroundColor(0x5C06070B);
        dropdownScrim.setVisibility(View.GONE);
        dropdownScrim.setAlpha(0f);
        dropdownScrim.setClickable(true);
        dropdownScrim.setFocusable(false);
        dropdownScrim.setOnClickListener(v -> closeActiveDropdown(true));
        // Always directly above mainContent and underneath all dropdown panels
        rootContainer.addView(dropdownScrim, Math.min(2, rootContainer.getChildCount()));
    }

    private int dropdownInsertIndex() {
        int idx = rootContainer.getChildCount();
        if (uninstallScrim != null) idx--;
        if (appMenuOverlay != null) idx--;
        return Math.max(0, idx);
    }

    private void ensureBluetoothDropdown() {
        if (btDropdown != null || rootContainer == null) return;
        ensureDropdownScrim();
        btDropdown = buildBluetoothDropdown();
        rootContainer.addView(btDropdown, dropdownInsertIndex());
    }

    private void ensureWifiDropdown() {
        if (wifiDropdown != null || rootContainer == null) return;
        ensureDropdownScrim();
        wifiDropdown = buildWifiDropdown();
        rootContainer.addView(wifiDropdown, dropdownInsertIndex());
    }

    private void ensureSettingsDropdown() {
        if (settingsDropdown != null || rootContainer == null) return;
        ensureDropdownScrim();
        settingsDropdown = buildSettingsDropdown();
        rootContainer.addView(settingsDropdown, dropdownInsertIndex());
    }

    private void ensureAppMenuOverlay() {
        if (appMenuOverlay != null || rootContainer == null) return;
        appMenuOverlay = buildAppMenuOverlay();
        int idx = rootContainer.getChildCount();
        if (uninstallScrim != null) idx--;
        rootContainer.addView(appMenuOverlay, Math.max(0, idx));
    }

    private void ensureUninstallScrim() {
        if (uninstallScrim != null || rootContainer == null) return;
        uninstallScrim = new View(this) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
        uninstallScrim.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        uninstallScrim.setBackgroundColor(0xFF0A0B0F);
        uninstallScrim.setVisibility(View.GONE);
        uninstallScrim.setAlpha(0f);
        rootContainer.addView(uninstallScrim);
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
        bg.setColor(0xFF14161D);
        bg.setStroke(dp(1), 0x30FFFFFF);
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
        FrameLayout.LayoutParams panelLp = (FrameLayout.LayoutParams) panel.getLayoutParams();
        panelLp.width = dp(376);
        panel.setLayoutParams(panelLp);

        btTitleView = new TextView(this);
        btTitleView.setText(str("bt_title"));
        btTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        btTitleView.setTypeface(SANS_MEDIUM);
        btTitleView.setTextColor(Color.WHITE);
        btTitleView.setSingleLine(true);
        panel.addView(btTitleView);

        btStatusSubtitle = new TextView(this);
        btStatusSubtitle.setText(str("bt_checking"));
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

        final int maxListHeight = dp(196);
        btDevicesScroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxListHeight, MeasureSpec.AT_MOST));
            }

            @Override
            public int getSolidColor() {
                return 0xFF14161D;
            }
        };
        btDevicesScroll.setFocusable(false);
        btDevicesScroll.setVerticalScrollBarEnabled(true);
        btDevicesScroll.setScrollbarFadingEnabled(false);
        btDevicesScroll.setVerticalFadingEdgeEnabled(true);
        btDevicesScroll.setFadingEdgeLength(dp(12));
        btDevicesScroll.setPadding(dp(2), dp(2), dp(2), dp(2));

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

        btActionBtn = createDropdownActionButton(str("bt_action"), v -> {
            closeActiveDropdown(false);
            openBluetoothSettings();
        });
        panel.addView(btActionBtn);
        return panel;
    }

    private LinearLayout buildWifiDropdown() {
        LinearLayout panel = createDropdownPanelShell();

        wifiTitleView = new TextView(this);
        wifiTitleView.setText(str("wifi_title"));
        wifiTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        wifiTitleView.setTypeface(SANS_MEDIUM);
        wifiTitleView.setTextColor(Color.WHITE);
        wifiTitleView.setSingleLine(true);
        panel.addView(wifiTitleView);

        wifiStatusSubtitle = new TextView(this);
        wifiStatusSubtitle.setText(str("wifi_checking"));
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

        TextView[] r1 = addDropdownInfoRow(panel, str("wifi_row_network"), "--", false);
        wifiNetworkLbl = r1[0]; wifiNetworkVal = r1[1];
        TextView[] r2 = addDropdownInfoRow(panel, str("wifi_row_ip"), "--", true);
        wifiIpLbl = r2[0]; wifiIpVal = r2[1];
        TextView[] r3 = addDropdownInfoRow(panel, str("wifi_row_signal"), "--", true);
        wifiSignalLbl = r3[0]; wifiSignalVal = r3[1];
        TextView[] r4 = addDropdownInfoRow(panel, str("wifi_row_speed"), "--", true);
        wifiSpeedLbl = r4[0]; wifiSpeedVal = r4[1];

        wifiPermBtn = createDropdownActionButton(str("perm_grant_wifi"), v -> requestLocationPermission());
        wifiPermBtn.setVisibility(View.GONE);
        panel.addView(wifiPermBtn);

        wifiActionBtn = createDropdownActionButton(str("wifi_action"), v -> {
            closeActiveDropdown(false);
            openWifiSettings();
        });
        panel.addView(wifiActionBtn);
        return panel;
    }

    private TextView[] addDropdownInfoRow(LinearLayout parent, String label, String initialVal, boolean addTopMargin) {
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
        return new TextView[]{lbl, val};
    }

    private static class BtDeviceEntry {
        final BluetoothDevice device;
        final String name;
        final boolean connected;
        final int batteryPct;
        final boolean isRemote;

        BtDeviceEntry(BluetoothDevice device, String name, boolean connected, int batteryPct, boolean isRemote) {
            this.device = device;
            this.name = name;
            this.connected = connected;
            this.batteryPct = batteryPct;
            this.isRemote = isRemote;
        }
    }

    private boolean isRemoteControlDevice(BluetoothDevice dev, String name) {
        String activeInput = activeRemoteInputName;
        if (activeInput != null && name != null) {
            String a = activeInput.trim().toLowerCase(Locale.US);
            String n = name.trim().toLowerCase(Locale.US);
            if (!a.isEmpty() && (n.equals(a) || n.contains(a) || a.contains(n))) {
                return true;
            }
        }
        try {
            BluetoothClass btClass = dev != null ? dev.getBluetoothClass() : null;
            if (btClass != null) {
                int major = btClass.getMajorDeviceClass();
                int devClass = btClass.getDeviceClass();
                // Bluetooth CoD: Major Peripheral (0x0500), Minor Remote Control (0x000C)
                if (major == BluetoothClass.Device.Major.PERIPHERAL && (devClass & 0x003C) == 0x000C) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        if (name != null) {
            String lower = name.toLowerCase(Locale.US);
            if (lower.contains("remote")
                    || lower.contains("telecomand")
                    || lower.contains("fernbedienung")
                    || lower.contains("mando")
                    || lower.contains("télécommande")
                    || lower.contains("g9n9n")
                    || lower.contains("rcu")) {
                return true;
            }
        }
        return false;
    }

    private List<View> collectBluetoothFocusables() {
        List<View> list = new ArrayList<>();
        boolean hasFocusableRow = false;
        if (btDevicesContainer != null) {
            for (int i = 0; i < btDevicesContainer.getChildCount(); i++) {
                View c = btDevicesContainer.getChildAt(i);
                if (c.getVisibility() == View.VISIBLE && c.isFocusable()) {
                    list.add(c);
                    hasFocusableRow = true;
                }
            }
        }
        if (!hasFocusableRow && btDevicesScroll != null && btDevicesScroll.isFocusable()
                && (btDevicesScroll.canScrollVertically(1) || btDevicesScroll.canScrollVertically(-1))) {
            list.add(btDevicesScroll);
        }
        if (btActionBtn != null) list.add(btActionBtn);
        return list;
    }

    private void moveFocusInBluetoothDropdown(int delta) {
        List<View> items = collectBluetoothFocusables();
        if (items.isEmpty()) return;
        View cur = getCurrentFocus();
        int idx = items.indexOf(cur);
        int next = idx < 0 ? 0 : Math.max(0, Math.min(items.size() - 1, idx + delta));
        View target = items.get(next);
        target.requestFocus();
        if (btDevicesScroll != null && target != btActionBtn && target != btDevicesScroll) {
            android.graphics.Rect r = new android.graphics.Rect(0, 0, target.getWidth(), target.getHeight());
            btDevicesScroll.offsetDescendantRectToMyCoords(target, r);
            int scrollY = btDevicesScroll.getScrollY();
            int viewH = btDevicesScroll.getHeight();
            if (r.top < scrollY + dp(6)) {
                btDevicesScroll.smoothScrollTo(0, Math.max(0, r.top - dp(6)));
            } else if (r.bottom > scrollY + viewH - dp(6)) {
                btDevicesScroll.smoothScrollTo(0, r.bottom - viewH + dp(6));
            }
        }
    }

    private void disconnectBluetoothDevice(final BtDeviceEntry entry) {
        if (entry == null || entry.device == null || isDisconnectingBt) return;
        isDisconnectingBt = true;

        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        final BluetoothAdapter adapter = bm != null ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            isDisconnectingBt = false;
            return;
        }

        // Tier 1: Attempt direct BluetoothProfile proxy disconnect across active profiles
        final int[] profiles = {
            BluetoothProfile.A2DP,
            BluetoothProfile.HEADSET,
            4,  // BluetoothProfile.HID_HOST
            21, // BluetoothProfile.HEARING_AID
            22  // BluetoothProfile.LE_AUDIO
        };
        final AtomicInteger pending = new AtomicInteger(profiles.length);
        final AtomicBoolean anyAccepted = new AtomicBoolean(false);
        final AtomicBoolean finished = new AtomicBoolean(false);

        final Runnable onAllProbesDone = () -> {
            if (!finished.compareAndSet(false, true)) return;
            handler.post(() -> {
                if (isActivityDestroyed) {
                    isDisconnectingBt = false;
                    return;
                }
                if (anyAccepted.get()) {
                    handler.postDelayed(() -> {
                        isDisconnectingBt = false;
                        updateBluetoothStatusAsync();
                        if (activeDropdown == DROPDOWN_BT) {
                            refreshBluetoothDropdownAsync();
                        }
                        Toast.makeText(MainActivity.this, fmt("bt_disconnected", entry.name), Toast.LENGTH_SHORT).show();
                    }, 500);
                } else {
                    // Tier 2: Android 13/14 enforces BLUETOOTH_PRIVILEGED on profile disconnect;
                    // use RemoteButtonService to disconnect cleanly via Remotes & Accessories
                    if (RemoteButtonService.isReady()) {
                        closeActiveDropdown(false);
                        boolean started = RemoteButtonService.triggerBluetoothDisconnect(entry.name, success -> {
                            isDisconnectingBt = false;
                            updateBluetoothStatusAsync();
                        });
                        if (!started) {
                            isDisconnectingBt = false;
                            openBluetoothSettings();
                        }
                    } else {
                        isDisconnectingBt = false;
                        closeActiveDropdown(false);
                        openBluetoothSettings();
                    }
                }
            });
        };

        // Safety timeout in case a profile proxy never calls back onServiceConnected
        handler.postDelayed(onAllProbesDone, 450);

        for (final int profile : profiles) {
            boolean requested = false;
            try {
                requested = adapter.getProfileProxy(getApplicationContext(), new BluetoothProfile.ServiceListener() {
                    @Override
                    public void onServiceConnected(int p, BluetoothProfile proxy) {
                        try {
                            if (proxy != null && proxy.getConnectionState(entry.device) == BluetoothProfile.STATE_CONNECTED) {
                                Method disc = proxy.getClass().getMethod("disconnect", BluetoothDevice.class);
                                Object res = disc.invoke(proxy, entry.device);
                                if (Boolean.TRUE.equals(res)) {
                                    anyAccepted.set(true);
                                }
                            }
                        } catch (Exception ignored) {
                        } finally {
                            try {
                                adapter.closeProfileProxy(p, proxy);
                            } catch (Exception ignored) {}
                            if (pending.decrementAndGet() <= 0) {
                                onAllProbesDone.run();
                            }
                        }
                    }

                    @Override
                    public void onServiceDisconnected(int p) {}
                }, profile);
            } catch (Exception ignored) {}
            if (!requested) {
                if (pending.decrementAndGet() <= 0) {
                    onAllProbesDone.run();
                }
            }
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

                    if (!btIsConnectedChecked) {
                        btIsConnectedChecked = true;
                        try { cachedBtIsConnectedMethod = BluetoothDevice.class.getMethod("isConnected"); } catch (Exception ignored) {}
                    }
                    if (!btGetBatteryChecked) {
                        btGetBatteryChecked = true;
                        try { cachedBtGetBatteryMethod = BluetoothDevice.class.getMethod("getBatteryLevel"); } catch (Exception ignored) {}
                    }
                    Method isConnectedMethod = cachedBtIsConnectedMethod;
                    Method getBatteryMethod = cachedBtGetBatteryMethod;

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
                            boolean remote = isRemoteControlDevice(dev, name);
                            items.add(new BtDeviceEntry(dev, name, conn, battery, remote));
                        }
                    }
                }
            } catch (Exception ignored) {}

            Collections.sort(items, (a, b) -> {
                boolean aDisc = a.connected && !a.isRemote;
                boolean bDisc = b.connected && !b.isRemote;
                if (aDisc != bDisc) return aDisc ? -1 : 1;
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
                if (!hasBluetoothPermission()) {
                    btStatusSubtitle.setText(str("perm_bt_needed"));
                    btStatusSubtitle.setTextColor(0xFFF2C14E);
                    SettingRow grantRow = new SettingRow(
                        MainActivity.this,
                        str("perm_grant_bt"),
                        str("setup_allow"),
                        this::requestBluetoothPermission
                    );
                    styleAmberRow(grantRow);
                    btDevicesContainer.addView(grantRow.root, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ));
                    btDevicesScroll.setFocusable(false);
                    if (activeDropdown == DROPDOWN_BT && !btUserNavigated) {
                        grantRow.root.requestFocus();
                    }
                    return;
                }
                if (!fEnabled) {
                    btStatusSubtitle.setText(str("bt_off"));
                    btStatusSubtitle.setTextColor(0x99FFFFFF);
                    addBtEmptyLabel(str("bt_off_hint"));
                    btDevicesScroll.setFocusable(false);
                    return;
                }

                btStatusSubtitle.setText(fmt("bt_summary", fConnCount, items.size()));
                btStatusSubtitle.setTextColor(fConnCount > 0 ? 0xFF6EE798 : 0x99FFFFFF);

                if (items.isEmpty()) {
                    addBtEmptyLabel(str("bt_empty"));
                    btDevicesScroll.setFocusable(false);
                    return;
                }

                View firstDisconnectRow = null;
                for (int i = 0; i < items.size(); i++) {
                    final BtDeviceEntry entry = items.get(i);
                    final boolean canDisconnect = entry.connected && !entry.isRemote;

                    LinearLayout row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    );
                    if (i > 0) rLp.topMargin = dp(6);

                    View dot = new View(MainActivity.this);
                    int dotSize = dp(6);
                    LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dotSize, dotSize);
                    dLp.rightMargin = dp(9);
                    final GradientDrawable dotBg = new GradientDrawable();
                    dotBg.setShape(GradientDrawable.OVAL);
                    dotBg.setColor(entry.connected ? 0xFF5CE08C : 0x44FFFFFF);
                    dot.setBackground(dotBg);
                    row.addView(dot, dLp);

                    TextView nameTv = new TextView(MainActivity.this);
                    String displayName = (canDisconnect && entry.batteryPct >= 0)
                        ? (entry.name + "  ·  " + entry.batteryPct + "%")
                        : entry.name;
                    nameTv.setText(displayName);
                    nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                    nameTv.setTypeface(entry.connected ? SANS_MEDIUM : SANS_REGULAR);
                    nameTv.setTextColor(entry.connected ? 0xF0FFFFFF : 0x8CFFFFFF);
                    nameTv.setSingleLine(true);
                    nameTv.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    nLp.rightMargin = dp(8);
                    row.addView(nameTv, nLp);

                    if (canDisconnect) {
                        row.setPadding(dp(10), dp(7), dp(8), dp(7));
                        row.setFocusable(true);
                        row.setClickable(true);

                        final GradientDrawable rowNormalBg = new GradientDrawable();
                        rowNormalBg.setShape(GradientDrawable.RECTANGLE);
                        rowNormalBg.setCornerRadius(dp(10));
                        rowNormalBg.setColor(0x0AFFFFFF);
                        final GradientDrawable rowFocusedBg = new GradientDrawable();
                        rowFocusedBg.setShape(GradientDrawable.RECTANGLE);
                        rowFocusedBg.setCornerRadius(dp(10));
                        rowFocusedBg.setColor(0xF2FFFFFF);
                        row.setBackground(rowNormalBg);

                        TextView discBtn = new TextView(MainActivity.this);
                        discBtn.setText(str("bt_disconnect"));
                        discBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                        discBtn.setTypeface(SANS_MEDIUM);
                        discBtn.setSingleLine(true);
                        discBtn.setPadding(dp(9), dp(4), dp(9), dp(4));

                        final GradientDrawable pillNormal = new GradientDrawable();
                        pillNormal.setShape(GradientDrawable.RECTANGLE);
                        pillNormal.setCornerRadius(dp(8));
                        pillNormal.setColor(0x1EE85D68);
                        pillNormal.setStroke(dp(1), 0x44F07178);

                        final GradientDrawable pillFocused = new GradientDrawable();
                        pillFocused.setShape(GradientDrawable.RECTANGLE);
                        pillFocused.setCornerRadius(dp(8));
                        pillFocused.setColor(0xFFE85D68);

                        discBtn.setBackground(pillNormal);
                        discBtn.setTextColor(0xFFF28B92);
                        row.addView(discBtn);

                        row.setOnFocusChangeListener((v, hasFocus) -> {
                            row.setBackground(hasFocus ? rowFocusedBg : rowNormalBg);
                            nameTv.setTextColor(hasFocus ? Color.BLACK : 0xF0FFFFFF);
                            dotBg.setColor(hasFocus ? 0xFF1F9D55 : 0xFF5CE08C);
                            discBtn.setBackground(hasFocus ? pillFocused : pillNormal);
                            discBtn.setTextColor(hasFocus ? Color.WHITE : 0xFFF28B92);
                        });
                        row.setOnClickListener(v -> disconnectBluetoothDevice(entry));

                        if (firstDisconnectRow == null) {
                            firstDisconnectRow = row;
                        }
                    } else {
                        row.setPadding(dp(10), dp(6), dp(10), dp(6));

                        TextView stTv = new TextView(MainActivity.this);
                        if (entry.connected && entry.batteryPct >= 0) {
                            stTv.setText(entry.batteryPct + "%");
                            stTv.setTextColor(0xB8FFFFFF);
                        } else if (entry.connected) {
                            stTv.setText(str("bt_connected"));
                            stTv.setTextColor(0xFF6EE798);
                        } else {
                            stTv.setText(str("bt_saved"));
                            stTv.setTextColor(0x66FFFFFF);
                        }
                        stTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                        stTv.setTypeface(SANS_MEDIUM);
                        stTv.setSingleLine(true);
                        row.addView(stTv);
                    }

                    btDevicesContainer.addView(row, rLp);
                }

                btDevicesScroll.setFocusable(firstDisconnectRow == null);
                if (activeDropdown == DROPDOWN_BT) {
                    if (firstDisconnectRow != null && !btUserNavigated) {
                        firstDisconnectRow.requestFocus();
                    } else if (getCurrentFocus() == null && btActionBtn != null) {
                        btActionBtn.requestFocus();
                    }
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
            String networkName = str("wifi_not_connected");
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
                                networkName = str("wifi_ethernet");
                                signalText = str("wifi_wired");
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
                                String quality = rssi >= -55 ? str("wifi_excellent")
                                    : (rssi >= -67 ? str("wifi_good")
                                    : (rssi >= -76 ? str("wifi_fair") : str("wifi_weak")));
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
            final boolean fIsEthernet = isEthernet;
            final String fNetwork = networkName;
            final String fIp = ipAddr;
            final String fSignal = signalText;
            final String fSpeed = speedText;

            handler.post(() -> {
                if (isActivityDestroyed || wifiStatusSubtitle == null) return;
                wifiStatusSubtitle.setText(fConnected ? str("wifi_connected") : str("wifi_offline"));
                wifiStatusSubtitle.setTextColor(fConnected ? 0xFF6EE798 : 0xFFE86A6A);
                wifiNetworkVal.setText(fNetwork);
                wifiIpVal.setText(fIp);
                wifiSignalVal.setText(fSignal);
                wifiSpeedVal.setText(fSpeed);
                if (wifiPermBtn != null) {
                    boolean needLoc = fConnected && !fIsEthernet && !hasLocationPermission();
                    wifiPermBtn.setVisibility(needLoc ? View.VISIBLE : View.GONE);
                }
            });
        });
    }

    private String str(String key) {
        return OnyxStrings.get(currentLang, key);
    }

    private String fmt(String key, Object... args) {
        return OnyxStrings.fmt(currentLang, key, args);
    }

    private class SettingRow {
        final LinearLayout root;
        final TextView labelView;
        final TextView valueView;

        SettingRow(Context ctx, String label, String value, Runnable onClick) {
            root = new LinearLayout(ctx);
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setPadding(dp(10), dp(7), dp(10), dp(7));
            root.setFocusable(true);
            root.setClickable(onClick != null);

            final GradientDrawable normalBg = new GradientDrawable();
            normalBg.setShape(GradientDrawable.RECTANGLE);
            normalBg.setCornerRadius(dp(10));
            normalBg.setColor(0x0AFFFFFF);

            final GradientDrawable focusedBg = new GradientDrawable();
            focusedBg.setShape(GradientDrawable.RECTANGLE);
            focusedBg.setCornerRadius(dp(10));
            focusedBg.setColor(0xF2FFFFFF);

            root.setBackground(normalBg);

            labelView = new TextView(ctx);
            labelView.setText(label);
            labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            labelView.setTypeface(SANS_REGULAR);
            labelView.setTextColor(0xD8FFFFFF);
            labelView.setSingleLine(true);
            labelView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            );
            lLp.rightMargin = dp(8);
            root.addView(labelView, lLp);

            valueView = new TextView(ctx);
            valueView.setText(value);
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            valueView.setTypeface(SANS_MEDIUM);
            valueView.setTextColor(0xEBFFFFFF);
            valueView.setSingleLine(true);
            valueView.setEllipsize(TextUtils.TruncateAt.END);
            valueView.setMaxWidth(dp(156));
            root.addView(valueView);

            root.setOnFocusChangeListener((v, hasFocus) -> {
                root.setBackground(hasFocus ? focusedBg : normalBg);
                labelView.setTextColor(hasFocus ? Color.BLACK : 0xD8FFFFFF);
                valueView.setTextColor(hasFocus ? Color.BLACK : 0xEBFFFFFF);
            });
            root.setOnClickListener(v -> {
                if (onClick != null) onClick.run();
            });
        }
    }

    private LinearLayout buildSettingsDropdown() {
        LinearLayout panel = createDropdownPanelShell();
        FrameLayout.LayoutParams panelLp = (FrameLayout.LayoutParams) panel.getLayoutParams();
        panelLp.width = dp(380);
        panel.setLayoutParams(panelLp);

        // Header row: OnyxTV Settings + version badge
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        settingsTitleView = new TextView(this);
        settingsTitleView.setText(str("set_title"));
        settingsTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        settingsTitleView.setTypeface(SANS_MEDIUM);
        settingsTitleView.setTextColor(Color.WHITE);
        settingsTitleView.setSingleLine(true);
        headerRow.addView(settingsTitleView, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ));

        settingsVersionBadge = new TextView(this);
        settingsVersionBadge.setText("v" + installedVersionName);
        settingsVersionBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        settingsVersionBadge.setTypeface(SANS_MEDIUM);
        settingsVersionBadge.setTextColor(0x99FFFFFF);
        settingsVersionBadge.setPadding(dp(8), dp(2), dp(8), dp(2));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.RECTANGLE);
        badgeBg.setCornerRadius(dp(8));
        badgeBg.setColor(0x16FFFFFF);
        settingsVersionBadge.setBackground(badgeBg);
        headerRow.addView(settingsVersionBadge);

        panel.addView(headerRow);
        panel.addView(createDropdownDivider());

        // Bounded ScrollView keeps dropdown comfortably inside 1080p (540dp height) TV screens
        final int maxBodyHeight = dp(356);
        settingsScroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxBodyHeight, MeasureSpec.AT_MOST));
            }

            @Override
            public int getSolidColor() {
                return 0xFF14161D;
            }
        };
        settingsScroll.setVerticalScrollBarEnabled(false);
        settingsScroll.setVerticalFadingEdgeEnabled(true);
        settingsScroll.setFadingEdgeLength(dp(14));

        FrameLayout pageHost = new FrameLayout(this);

        // --- PAGE 0: MAIN SETTINGS ---
        settingsMainPage = new LinearLayout(this);
        settingsMainPage.setOrientation(LinearLayout.VERTICAL);

        serviceWarningRow = new SettingRow(this, str("set_service_off"), str("set_service_fix"), () ->
            showSettingsPage(SETTINGS_PAGE_SETUP)
        );
        styleAmberRow(serviceWarningRow);
        serviceWarningRow.root.setVisibility(View.GONE);
        LinearLayout.LayoutParams warnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        warnLp.bottomMargin = dp(6);
        settingsMainPage.addView(serviceWarningRow.root, warnLp);

        clockRow = new SettingRow(this, str("set_clock"), "", () -> cycleClockMode(1));
        settingsMainPage.addView(clockRow.root, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        overrideHomeRow = new SettingRow(this, str("set_override_home"), "", this::toggleOverrideHome);
        LinearLayout.LayoutParams rLpHome = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rLpHome.topMargin = dp(6);
        settingsMainPage.addView(overrideHomeRow.root, rLpHome);

        tvSetupRow = new SettingRow(this, str("set_tv_setup"), "", () -> showSettingsPage(SETTINGS_PAGE_SETUP));
        final View.OnFocusChangeListener prevSetupFocus = tvSetupRow.root.getOnFocusChangeListener();
        tvSetupRow.root.setOnFocusChangeListener((v, hasFocus) -> {
            if (prevSetupFocus != null) prevSetupFocus.onFocusChange(v, hasFocus);
            if (!hasFocus) {
                int missing = countMissingSetupItems();
                tvSetupRow.valueView.setTextColor(missing == 0 ? 0xFF6EE798 : 0xFFF2C14E);
            }
        });
        LinearLayout.LayoutParams rLpSetup = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rLpSetup.topMargin = dp(6);
        settingsMainPage.addView(tvSetupRow.root, rLpSetup);

        remoteShortcutsRow = new SettingRow(this, str("set_remote"), "", () -> showSettingsPage(SETTINGS_PAGE_REMOTE));
        LinearLayout.LayoutParams rLp2 = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rLp2.topMargin = dp(6);
        settingsMainPage.addView(remoteShortcutsRow.root, rLp2);

        hiddenAppsRow = new SettingRow(this, str("set_hidden"), "", () -> showSettingsPage(SETTINGS_PAGE_HIDDEN));
        LinearLayout.LayoutParams rLp3 = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rLp3.topMargin = dp(6);
        settingsMainPage.addView(hiddenAppsRow.root, rLp3);

        refreshPerfRow = new SettingRow(this, str("spot_boost_title"), "↻", () -> {
            closeActiveDropdown(false);
            clearBackgroundProcesses();
        });
        LinearLayout.LayoutParams rLp4 = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rLp4.topMargin = dp(6);
        settingsMainPage.addView(refreshPerfRow.root, rLp4);

        // --- SOFTWARE UPDATE SECTION ---
        updateDividerView = createDropdownDivider();
        settingsMainPage.addView(updateDividerView);

        updateTitleView = new TextView(this);
        updateTitleView.setText(str("upd_title"));
        updateTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        updateTitleView.setTypeface(SANS_MEDIUM);
        updateTitleView.setTextColor(Color.WHITE);
        updateTitleView.setSingleLine(true);
        settingsMainPage.addView(updateTitleView);

        updateVersionView = new TextView(this);
        updateVersionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        updateVersionView.setTypeface(SANS_MEDIUM);
        updateVersionView.setTextColor(0x99FFFFFF);
        updateVersionView.setSingleLine(true);
        LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        verLp.topMargin = dp(3);
        settingsMainPage.addView(updateVersionView, verLp);

        final int maxNotesHeight = dp(96);
        updateNotesScroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxNotesHeight, MeasureSpec.AT_MOST));
            }

            @Override
            public int getSolidColor() {
                return 0xFF14161D;
            }
        };
        updateNotesScroll.setFocusable(false);
        updateNotesScroll.setVerticalScrollBarEnabled(true);
        updateNotesScroll.setScrollbarFadingEnabled(false);
        updateNotesScroll.setVerticalFadingEdgeEnabled(true);
        updateNotesScroll.setFadingEdgeLength(dp(10));
        updateNotesScroll.setPadding(dp(6), dp(4), dp(8), dp(4));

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
        updateBodyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        updateBodyView.setTypeface(SANS_REGULAR);
        updateBodyView.setTextColor(0xB8FFFFFF);
        updateBodyView.setLineSpacing(dp(2.5f), 1.0f);
        updateNotesScroll.addView(updateBodyView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        LinearLayout.LayoutParams notesLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        notesLp.topMargin = dp(6);
        settingsMainPage.addView(updateNotesScroll, notesLp);

        updateProgressGroup = new LinearLayout(this);
        updateProgressGroup.setOrientation(LinearLayout.VERTICAL);
        updateProgressGroup.setVisibility(View.GONE);
        LinearLayout.LayoutParams progGroupLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        progGroupLp.topMargin = dp(10);

        updateProgressBar = new TopBarIcons.MiniBarView(this);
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
        progLblLp.topMargin = dp(5);
        updateProgressGroup.addView(updateProgressLabel, progLblLp);
        settingsMainPage.addView(updateProgressGroup, progGroupLp);

        updateActionBtn = createDropdownActionButton(str("upd_btn_check"), v -> onUpdateActionClicked());
        LinearLayout.LayoutParams uBtnLp = (LinearLayout.LayoutParams) updateActionBtn.getLayoutParams();
        uBtnLp.topMargin = dp(10);
        updateActionBtn.setLayoutParams(uBtnLp);
        settingsMainPage.addView(updateActionBtn);

        pageHost.addView(settingsMainPage, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        // --- PAGE 1: GENERIC REMOTE SHORTCUTS ---
        settingsRemotePage = new LinearLayout(this);
        settingsRemotePage.setOrientation(LinearLayout.VERTICAL);
        settingsRemotePage.setVisibility(View.GONE);

        settingsRemoteList = new LinearLayout(this);
        settingsRemoteList.setOrientation(LinearLayout.VERTICAL);
        settingsRemotePage.addView(settingsRemoteList, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        settingsRemoteAddBtn = createDropdownActionButton(str("set_remote_add"), v -> beginRemoteKeyCapture());
        LinearLayout.LayoutParams addLp = (LinearLayout.LayoutParams) settingsRemoteAddBtn.getLayoutParams();
        addLp.topMargin = dp(10);
        settingsRemoteAddBtn.setLayoutParams(addLp);
        settingsRemotePage.addView(settingsRemoteAddBtn);

        settingsRemoteBackBtn = createDropdownActionButton(str("set_back"), v -> showSettingsPage(SETTINGS_PAGE_MAIN));
        LinearLayout.LayoutParams backLp = (LinearLayout.LayoutParams) settingsRemoteBackBtn.getLayoutParams();
        backLp.topMargin = dp(8);
        settingsRemoteBackBtn.setLayoutParams(backLp);
        settingsRemotePage.addView(settingsRemoteBackBtn);

        pageHost.addView(settingsRemotePage, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        // --- PAGE 2: HIDDEN APPS ---
        settingsHiddenPage = new LinearLayout(this);
        settingsHiddenPage.setOrientation(LinearLayout.VERTICAL);
        settingsHiddenPage.setVisibility(View.GONE);

        settingsHiddenList = new LinearLayout(this);
        settingsHiddenList.setOrientation(LinearLayout.VERTICAL);
        settingsHiddenPage.addView(settingsHiddenList, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        settingsHiddenRestoreAllBtn = createDropdownActionButton(str("set_hidden_restore_all"), v -> restoreHiddenApps());
        LinearLayout.LayoutParams rstLp = (LinearLayout.LayoutParams) settingsHiddenRestoreAllBtn.getLayoutParams();
        rstLp.topMargin = dp(10);
        settingsHiddenRestoreAllBtn.setLayoutParams(rstLp);
        settingsHiddenPage.addView(settingsHiddenRestoreAllBtn);

        settingsHiddenBackBtn = createDropdownActionButton(str("set_back"), v -> showSettingsPage(SETTINGS_PAGE_MAIN));
        LinearLayout.LayoutParams hBackLp = (LinearLayout.LayoutParams) settingsHiddenBackBtn.getLayoutParams();
        hBackLp.topMargin = dp(8);
        settingsHiddenBackBtn.setLayoutParams(hBackLp);
        settingsHiddenPage.addView(settingsHiddenBackBtn);

        pageHost.addView(settingsHiddenPage, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        // --- PAGE 3: TV SETUP & PERMISSIONS (ZERO-ADB ONBOARDING) ---
        settingsSetupPage = new LinearLayout(this);
        settingsSetupPage.setOrientation(LinearLayout.VERTICAL);
        settingsSetupPage.setVisibility(View.GONE);

        settingsSetupIntro = new TextView(this);
        settingsSetupIntro.setText(str("setup_intro"));
        settingsSetupIntro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        settingsSetupIntro.setTypeface(SANS_REGULAR);
        settingsSetupIntro.setTextColor(0xB8FFFFFF);
        settingsSetupIntro.setLineSpacing(dp(2f), 1.0f);
        LinearLayout.LayoutParams introLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        introLp.bottomMargin = dp(10);
        settingsSetupPage.addView(settingsSetupIntro, introLp);

        settingsSetupList = new LinearLayout(this);
        settingsSetupList.setOrientation(LinearLayout.VERTICAL);
        settingsSetupPage.addView(settingsSetupList, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        settingsSetupBackBtn = createDropdownActionButton(str("set_back"), v -> showSettingsPage(SETTINGS_PAGE_MAIN));
        LinearLayout.LayoutParams sBackLp = (LinearLayout.LayoutParams) settingsSetupBackBtn.getLayoutParams();
        sBackLp.topMargin = dp(10);
        settingsSetupBackBtn.setLayoutParams(sBackLp);
        settingsSetupPage.addView(settingsSetupBackBtn);

        pageHost.addView(settingsSetupPage, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        settingsScroll.addView(pageHost, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        panel.addView(settingsScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        return panel;
    }

    private void showSettingsPage(int page) {
        cancelRemoteKeyCapture();
        settingsPage = page;
        settingsMainPage.setVisibility(page == SETTINGS_PAGE_MAIN ? View.VISIBLE : View.GONE);
        settingsRemotePage.setVisibility(page == SETTINGS_PAGE_REMOTE ? View.VISIBLE : View.GONE);
        settingsHiddenPage.setVisibility(page == SETTINGS_PAGE_HIDDEN ? View.VISIBLE : View.GONE);
        if (settingsSetupPage != null) {
            settingsSetupPage.setVisibility(page == SETTINGS_PAGE_SETUP ? View.VISIBLE : View.GONE);
        }
        if (settingsVersionBadge != null) {
            settingsVersionBadge.setVisibility(page == SETTINGS_PAGE_MAIN ? View.VISIBLE : View.GONE);
        }

        if (page == SETTINGS_PAGE_REMOTE) {
            settingsTitleView.setText(str("set_remote"));
            updateSpotlightText("__settings_remote__", str("set_remote"), str("spot_remote_sub"));
            rebuildRemoteShortcutsList(-1);
        } else if (page == SETTINGS_PAGE_HIDDEN) {
            settingsTitleView.setText(str("set_hidden"));
            updateSpotlightText("__settings_hidden__", str("set_hidden"), str("spot_hidden_sub"));
            rebuildHiddenAppsList();
        } else if (page == SETTINGS_PAGE_SETUP) {
            settingsTitleView.setText(str("set_tv_setup"));
            updateSpotlightText("__settings_setup__", str("set_tv_setup"), str("spot_setup_sub"));
            rebuildSetupChecklist();
        } else {
            settingsTitleView.setText(str("set_title"));
            updateSettingsSpotlight();
            refreshSettingsDropdownContent();
        }
        if (settingsScroll != null) settingsScroll.scrollTo(0, 0);

        List<View> focusables = collectSettingsFocusables();
        if (!focusables.isEmpty()) {
            focusables.get(0).requestFocus();
        }
    }

    private List<View> collectSettingsFocusables() {
        List<View> list = new ArrayList<>();
        if (settingsPage == SETTINGS_PAGE_MAIN) {
            if (serviceWarningRow != null && serviceWarningRow.root.getVisibility() == View.VISIBLE) {
                list.add(serviceWarningRow.root);
            }
            if (clockRow != null) list.add(clockRow.root);
            if (overrideHomeRow != null) list.add(overrideHomeRow.root);
            if (tvSetupRow != null) list.add(tvSetupRow.root);
            if (remoteShortcutsRow != null) list.add(remoteShortcutsRow.root);
            if (hiddenAppsRow != null) list.add(hiddenAppsRow.root);
            if (refreshPerfRow != null) list.add(refreshPerfRow.root);
            if (updateNotesScroll != null && updateNotesScroll.isFocusable()
                    && (updateNotesScroll.canScrollVertically(1) || updateNotesScroll.canScrollVertically(-1))) {
                list.add(updateNotesScroll);
            }
            if (updateActionBtn != null) list.add(updateActionBtn);
        } else if (settingsPage == SETTINGS_PAGE_REMOTE) {
            if (settingsRemoteList != null) {
                for (int i = 0; i < settingsRemoteList.getChildCount(); i++) {
                    View c = settingsRemoteList.getChildAt(i);
                    if (c.getVisibility() == View.VISIBLE && c.isFocusable()) list.add(c);
                }
            }
            if (settingsRemoteAddBtn != null) list.add(settingsRemoteAddBtn);
            if (settingsRemoteBackBtn != null) list.add(settingsRemoteBackBtn);
        } else if (settingsPage == SETTINGS_PAGE_HIDDEN) {
            if (settingsHiddenList != null) {
                for (int i = 0; i < settingsHiddenList.getChildCount(); i++) {
                    View c = settingsHiddenList.getChildAt(i);
                    if (c.getVisibility() == View.VISIBLE && c.isFocusable()) list.add(c);
                }
            }
            if (settingsHiddenRestoreAllBtn != null && settingsHiddenRestoreAllBtn.getVisibility() == View.VISIBLE) {
                list.add(settingsHiddenRestoreAllBtn);
            }
            if (settingsHiddenBackBtn != null) list.add(settingsHiddenBackBtn);
        } else if (settingsPage == SETTINGS_PAGE_SETUP) {
            if (settingsSetupList != null) {
                for (int i = 0; i < settingsSetupList.getChildCount(); i++) {
                    View c = settingsSetupList.getChildAt(i);
                    if (c.getVisibility() == View.VISIBLE && c.isFocusable()) list.add(c);
                }
            }
            if (settingsSetupBackBtn != null) list.add(settingsSetupBackBtn);
        }
        return list;
    }

    private void moveFocusInSettingsDropdown(int delta) {
        List<View> items = collectSettingsFocusables();
        if (items.isEmpty()) return;
        View cur = getCurrentFocus();
        int idx = items.indexOf(cur);
        int next = idx < 0 ? 0 : Math.max(0, Math.min(items.size() - 1, idx + delta));
        View target = items.get(next);
        target.requestFocus();
        if (settingsScroll != null) {
            android.graphics.Rect r = new android.graphics.Rect(0, 0, target.getWidth(), target.getHeight());
            settingsScroll.offsetDescendantRectToMyCoords(target, r);
            int scrollY = settingsScroll.getScrollY();
            int viewH = settingsScroll.getHeight();
            if (r.top < scrollY + dp(8)) {
                settingsScroll.smoothScrollTo(0, Math.max(0, r.top - dp(8)));
            } else if (r.bottom > scrollY + viewH - dp(8)) {
                settingsScroll.smoothScrollTo(0, r.bottom - viewH + dp(8));
            }
        }
    }

    private void moveFocusInContainer(LinearLayout container, int delta) {
        if (container == null) return;
        List<View> items = new ArrayList<>();
        for (int i = 0; i < container.getChildCount(); i++) {
            View c = container.getChildAt(i);
            if (c.getVisibility() == View.VISIBLE && c.isFocusable()) items.add(c);
        }
        if (items.isEmpty()) return;
        int idx = items.indexOf(getCurrentFocus());
        int next = idx < 0 ? 0 : Math.max(0, Math.min(items.size() - 1, idx + delta));
        items.get(next).requestFocus();
    }

    private void rebuildRemoteShortcutsList(int focusKeyCode) {
        if (settingsRemoteList == null) return;
        settingsRemoteList.removeAllViews();
        Map<Integer, String> mappings = OnyxPrefs.getButtonMappings(this);
        if (mappings.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(str("set_remote_empty"));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            empty.setTypeface(SANS_REGULAR);
            empty.setTextColor(0x99FFFFFF);
            empty.setPadding(dp(4), dp(6), dp(4), dp(6));
            settingsRemoteList.addView(empty);
            return;
        }
        View toFocus = null;
        int index = 0;
        for (Map.Entry<Integer, String> entry : mappings.entrySet()) {
            final int keyCode = entry.getKey();
            final String pkg = entry.getValue();
            SettingRow row = new SettingRow(
                this,
                OnyxPrefs.friendlyKeyName(keyCode),
                "‹ " + resolveAppLabel(pkg) + " ›",
                () -> cycleMappedButtonApp(keyCode, 1)
            );
            row.root.setTag(Integer.valueOf(keyCode));
            row.root.setOnLongClickListener(v -> {
                OnyxPrefs.removeButtonMapping(MainActivity.this, keyCode);
                rebuildRemoteShortcutsList(-1);
                refreshSettingsDropdownContent();
                List<View> f = collectSettingsFocusables();
                if (!f.isEmpty()) f.get(0).requestFocus();
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (index > 0) lp.topMargin = dp(6);
            settingsRemoteList.addView(row.root, lp);
            if (keyCode == focusKeyCode) {
                toFocus = row.root;
            }
            index++;
        }
        TextView hint = new TextView(this);
        hint.setText(str("set_remote_hint"));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        hint.setTypeface(SANS_REGULAR);
        hint.setTextColor(0x70FFFFFF);
        hint.setGravity(Gravity.CENTER);
        hint.setSingleLine(true);
        hint.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hintLp.topMargin = dp(8);
        settingsRemoteList.addView(hint, hintLp);
        if (toFocus != null) {
            toFocus.requestFocus();
        }
    }

    private void cycleMappedButtonApp(int keyCode, int delta) {
        List<AppEntry> apps;
        synchronized (allInstalledApps) {
            apps = new ArrayList<>(allInstalledApps);
        }

        Map<Integer, String> mappings = OnyxPrefs.getButtonMappings(this);
        String currentPkg = mappings.get(keyCode);

        // Slot 0: Refresh Performance action; Slots 1..N: installed apps (wraps cleanly; long-press row to remove)
        int appCount = apps.size();
        int totalSlots = appCount + 1;
        int idx = -1;
        if (OnyxPrefs.ACTION_REFRESH_PERF.equals(currentPkg)) {
            idx = 0;
        } else {
            for (int i = 0; i < appCount; i++) {
                if (apps.get(i).pkg.equals(currentPkg)) {
                    idx = i + 1;
                    break;
                }
            }
        }
        int nextIdx = idx < 0 ? 0 : (idx + delta + totalSlots) % totalSlots;
        String nextTarget = nextIdx == 0 ? OnyxPrefs.ACTION_REFRESH_PERF : apps.get(nextIdx - 1).pkg;
        OnyxPrefs.setButtonMapping(this, keyCode, nextTarget);
        rebuildRemoteShortcutsList(keyCode);
        refreshSettingsDropdownContent();
    }

    private void beginRemoteKeyCapture() {
        if (isCapturingRemoteKey) {
            cancelRemoteKeyCapture();
            return;
        }
        isCapturingRemoteKey = true;
        if (settingsRemoteAddBtn != null) {
            settingsRemoteAddBtn.setText(str("set_remote_press"));
        }
        RemoteButtonService.startKeyCapture(new RemoteButtonService.KeyCaptureListener() {
            @Override
            public void onKeyCaptured(int keyCode) {
                isCapturingRemoteKey = false;
                if (settingsRemoteAddBtn != null) {
                    settingsRemoteAddBtn.setText(str("set_remote_add"));
                }
                String defaultPkg = OnyxPrefs.DEFAULT_YOUTUBE_PKG;
                synchronized (allInstalledApps) {
                    if (!allInstalledApps.isEmpty()) {
                        defaultPkg = allInstalledApps.get(0).pkg;
                    }
                }
                Map<Integer, String> existing = OnyxPrefs.getButtonMappings(MainActivity.this);
                if (!existing.containsKey(keyCode)) {
                    OnyxPrefs.setButtonMapping(MainActivity.this, keyCode, defaultPkg);
                }
                rebuildRemoteShortcutsList(keyCode);
                refreshSettingsDropdownContent();
            }

            @Override
            public void onCaptureCancelled() {
                cancelRemoteKeyCapture();
            }
        });
    }

    private void cancelRemoteKeyCapture() {
        if (!isCapturingRemoteKey) return;
        isCapturingRemoteKey = false;
        RemoteButtonService.stopKeyCapture();
        if (settingsRemoteAddBtn != null) {
            settingsRemoteAddBtn.setText(str("set_remote_add"));
        }
    }

    private void rebuildHiddenAppsList() {
        if (settingsHiddenList == null) return;
        settingsHiddenList.removeAllViews();
        Set<String> hidden = OnyxPrefs.getHiddenPackages(this);
        if (hidden.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(str("set_hidden_empty"));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            empty.setTypeface(SANS_REGULAR);
            empty.setTextColor(0x99FFFFFF);
            empty.setLineSpacing(dp(3), 1.0f);
            empty.setPadding(dp(4), dp(6), dp(4), dp(6));
            settingsHiddenList.addView(empty);
            if (settingsHiddenRestoreAllBtn != null) {
                settingsHiddenRestoreAllBtn.setVisibility(View.GONE);
            }
            return;
        }
        if (settingsHiddenRestoreAllBtn != null) {
            settingsHiddenRestoreAllBtn.setVisibility(View.VISIBLE);
        }
        List<String> sorted = new ArrayList<>(hidden);
        Collections.sort(sorted, (a, b) -> resolveAppLabel(a).compareToIgnoreCase(resolveAppLabel(b)));
        for (int i = 0; i < sorted.size(); i++) {
            final String pkg = sorted.get(i);
            SettingRow row = new SettingRow(
                this,
                resolveAppLabel(pkg),
                str("set_hidden_unhide"),
                () -> {
                    OnyxPrefs.unhidePackage(MainActivity.this, pkg);
                    appsDirty = true;
                    synchronized (lastLoadedPackages) {
                        lastLoadedPackages.clear();
                    }
                    loadAppsAsync();
                    rebuildHiddenAppsList();
                    refreshSettingsDropdownContent();
                    List<View> f = collectSettingsFocusables();
                    if (!f.isEmpty()) f.get(0).requestFocus();
                }
            );
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (i > 0) lp.topMargin = dp(6);
            settingsHiddenList.addView(row.root, lp);
        }
    }

    private void handleSettingsHorizontalKey(View focused, int delta) {
        if (focused == null) return;
        if (settingsPage == SETTINGS_PAGE_MAIN) {
            if (clockRow != null && focused == clockRow.root) {
                cycleClockMode(delta);
            } else if (overrideHomeRow != null && focused == overrideHomeRow.root) {
                toggleOverrideHome();
            }
        } else if (settingsPage == SETTINGS_PAGE_REMOTE) {
            Object tag = focused.getTag();
            if (tag instanceof Integer) {
                cycleMappedButtonApp((Integer) tag, delta);
            }
        }
    }

    private void cycleClockMode(int delta) {
        int cur = OnyxPrefs.getClockMode(this);
        int next = cur == OnyxPrefs.CLOCK_24H ? OnyxPrefs.CLOCK_12H : OnyxPrefs.CLOCK_24H;
        OnyxPrefs.setClockMode(this, next);
        lastTimeStr = "";
        lastAmPmStr = "";
        updateClock();
        refreshSettingsDropdownContent();
    }

    private void toggleOverrideHome() {
        boolean next = !OnyxPrefs.isOverrideHomeEnabled(this);
        OnyxPrefs.setOverrideHomeEnabled(this, next);
        refreshSettingsDropdownContent();
    }

    private boolean hasBluetoothPermission() {
        return Build.VERSION.SDK_INT < 31
            || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasInstallPackagesPermission() {
        return getPackageManager().canRequestPackageInstalls();
    }

    private int countMissingSetupItems() {
        int missing = 0;
        if (!RemoteButtonService.isReady()) missing++;
        if (!hasBluetoothPermission()) missing++;
        if (!hasLocationPermission()) missing++;
        if (!hasInstallPackagesPermission()) missing++;
        return missing;
    }

    private void requestBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_PERM_BT);
        }
    }

    private void requestLocationPermission() {
        requestPermissions(new String[]{
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        }, REQ_PERM_LOC);
    }

    private void openInstallUnknownAppsSettings() {
        try {
            Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
            perm.setData(Uri.parse("package:" + getPackageName()));
            perm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(perm);
        } catch (Exception e) {
            openAccessibilitySettings();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERM_BT) {
            updateBluetoothStatusAsync();
            if (activeDropdown == DROPDOWN_BT) {
                refreshBluetoothDropdownAsync();
            }
        } else if (requestCode == REQ_PERM_LOC) {
            if (activeDropdown == DROPDOWN_WIFI) {
                refreshWifiDropdownAsync();
            }
        }
        if (activeDropdown == DROPDOWN_SETTINGS) {
            if (settingsPage == SETTINGS_PAGE_SETUP) {
                rebuildSetupChecklist();
            } else {
                refreshSettingsDropdownContent();
            }
        }
    }

    private void styleAmberRow(SettingRow row) {
        final GradientDrawable normalBg = new GradientDrawable();
        normalBg.setShape(GradientDrawable.RECTANGLE);
        normalBg.setCornerRadius(dp(10));
        normalBg.setColor(0x1AF2C14E);
        normalBg.setStroke(dp(1), 0x44F2C14E);
        final GradientDrawable focusedBg = new GradientDrawable();
        focusedBg.setShape(GradientDrawable.RECTANGLE);
        focusedBg.setCornerRadius(dp(10));
        focusedBg.setColor(0xFFF2C14E);

        row.labelView.setTextColor(0xFFF2C14E);
        row.valueView.setTextColor(0xFFF2C14E);
        row.root.setBackground(normalBg);
        row.root.setOnFocusChangeListener((v, hasFocus) -> {
            row.root.setBackground(hasFocus ? focusedBg : normalBg);
            int txt = hasFocus ? Color.BLACK : 0xFFF2C14E;
            row.labelView.setTextColor(txt);
            row.valueView.setTextColor(txt);
        });
    }

    private void styleDoneRow(SettingRow row) {
        final GradientDrawable normalBg = new GradientDrawable();
        normalBg.setShape(GradientDrawable.RECTANGLE);
        normalBg.setCornerRadius(dp(10));
        normalBg.setColor(0x145CE08C);
        normalBg.setStroke(dp(1), 0x335CE08C);
        final GradientDrawable focusedBg = new GradientDrawable();
        focusedBg.setShape(GradientDrawable.RECTANGLE);
        focusedBg.setCornerRadius(dp(10));
        focusedBg.setColor(0xF2FFFFFF);

        row.labelView.setTextColor(0xE8FFFFFF);
        row.valueView.setTextColor(0xFF6EE798);
        row.root.setBackground(normalBg);
        row.root.setOnFocusChangeListener((v, hasFocus) -> {
            row.root.setBackground(hasFocus ? focusedBg : normalBg);
            row.labelView.setTextColor(hasFocus ? Color.BLACK : 0xE8FFFFFF);
            row.valueView.setTextColor(hasFocus ? 0xFF1F9D55 : 0xFF6EE798);
        });
    }

    private void rebuildSetupChecklist() {
        if (settingsSetupList == null) return;
        View prevFocus = getCurrentFocus();
        int prevIdx = -1;
        for (int i = 0; i < settingsSetupList.getChildCount(); i++) {
            if (settingsSetupList.getChildAt(i) == prevFocus) {
                prevIdx = i;
                break;
            }
        }
        settingsSetupList.removeAllViews();

        boolean accReady = RemoteButtonService.isReady();
        addSetupRow(
            str("setup_item_service"),
            accReady ? str("setup_done") : str("setup_enable"),
            accReady,
            this::openAccessibilitySettings
        );

        if (Build.VERSION.SDK_INT >= 31) {
            boolean btReady = hasBluetoothPermission();
            addSetupRow(
                str("setup_item_bt"),
                btReady ? str("setup_done") : str("setup_allow"),
                btReady,
                this::requestBluetoothPermission
            );
        }

        boolean locReady = hasLocationPermission();
        addSetupRow(
            str("setup_item_wifi"),
            locReady ? str("setup_done") : str("setup_allow"),
            locReady,
            this::requestLocationPermission
        );

        boolean otaReady = hasInstallPackagesPermission();
        addSetupRow(
            str("setup_item_ota"),
            otaReady ? str("setup_done") : str("setup_allow"),
            otaReady,
            this::openInstallUnknownAppsSettings
        );

        if (activeDropdown == DROPDOWN_SETTINGS && settingsPage == SETTINGS_PAGE_SETUP) {
            if (prevIdx >= 0 && prevIdx < settingsSetupList.getChildCount()) {
                settingsSetupList.getChildAt(prevIdx).requestFocus();
            } else if (settingsSetupList.getChildCount() > 0) {
                settingsSetupList.getChildAt(0).requestFocus();
            }
        }
    }

    private void addSetupRow(String label, String status, boolean done, Runnable action) {
        SettingRow row = new SettingRow(this, label, status, action);
        if (done) {
            styleDoneRow(row);
        } else {
            styleAmberRow(row);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        if (settingsSetupList.getChildCount() > 0) {
            lp.topMargin = dp(6);
        }
        settingsSetupList.addView(row.root, lp);
    }

    private void openSettingsSetupPage() {
        if (activeDropdown != DROPDOWN_SETTINGS) {
            toggleDropdown(DROPDOWN_SETTINGS);
        }
        showSettingsPage(SETTINGS_PAGE_SETUP);
    }

    private String resolveAppLabel(String pkg) {
        if (OnyxPrefs.ACTION_REFRESH_PERF.equals(pkg)) {
            return str("remote_action_refresh");
        }
        synchronized (allInstalledApps) {
            for (AppEntry e : allInstalledApps) {
                if (e.pkg.equals(pkg)) return e.label;
            }
        }
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Exception ignored) {}
        if (OnyxPrefs.DEFAULT_YOUTUBE_PKG.equals(pkg)) return "YouTube";
        if (OnyxPrefs.DEFAULT_NETFLIX_PKG.equals(pkg)) return "Jellyfin";
        return pkg;
    }

    private void restoreHiddenApps() {
        Set<String> hidden = OnyxPrefs.getHiddenPackages(this);
        if (hidden.isEmpty()) return;
        OnyxPrefs.restoreAllHiddenPackages(this);
        appsDirty = true;
        synchronized (lastLoadedPackages) {
            lastLoadedPackages.clear();
        }
        loadAppsAsync();
        rebuildHiddenAppsList();
        refreshSettingsDropdownContent();
        Toast.makeText(this, str("set_hidden_restored"), Toast.LENGTH_SHORT).show();
        if (settingsPage == SETTINGS_PAGE_HIDDEN) {
            showSettingsPage(SETTINGS_PAGE_MAIN);
        }
    }

    private void toggleDropdown(int target) {
        if (appMenuVisible) {
            closeAppMenu(false);
        }
        if (activeDropdown == target) {
            closeActiveDropdown(true);
            return;
        }
        if (activeDropdown != DROPDOWN_NONE) {
            closeActiveDropdown(false);
        }
        activeDropdown = target;
        setBackgroundFocusBlocked(true);

        final LinearLayout panel;
        final View focusTarget;
        if (target == DROPDOWN_BT) {
            btUserNavigated = false;
            ensureBluetoothDropdown();
            refreshBluetoothDropdownAsync();
            if (btDevicesScroll != null) btDevicesScroll.scrollTo(0, 0);
            updateSpotlightText("__bluetooth__", str("spot_bt_title"), str("spot_bt_sub"));
            panel = btDropdown;
            focusTarget = btActionBtn;
        } else if (target == DROPDOWN_WIFI) {
            ensureWifiDropdown();
            refreshWifiDropdownAsync();
            updateSpotlightText("__wifi__", str("spot_wifi_title"), str("spot_wifi_sub"));
            panel = wifiDropdown;
            focusTarget = wifiActionBtn;
        } else {
            ensureSettingsDropdown();
            settingsPage = SETTINGS_PAGE_MAIN;
            settingsMainPage.setVisibility(View.VISIBLE);
            settingsRemotePage.setVisibility(View.GONE);
            settingsHiddenPage.setVisibility(View.GONE);
            if (settingsSetupPage != null) {
                settingsSetupPage.setVisibility(View.GONE);
            }
            if (settingsVersionBadge != null) {
                settingsVersionBadge.setVisibility(View.VISIBLE);
            }
            settingsTitleView.setText(str("set_title"));
            updateSettingsSpotlight();
            refreshSettingsDropdownContent();
            if (settingsScroll != null) settingsScroll.scrollTo(0, 0);
            if (updateNotesScroll != null) updateNotesScroll.scrollTo(0, 0);
            panel = settingsDropdown;
            focusTarget = (latestRelease != null && latestRelease.isNewer)
                ? updateActionBtn
                : (clockRow != null ? clockRow.root : updateActionBtn);
        }

        updateTopBarActiveStates();

        if (dropdownScrim != null) {
            dropdownScrim.animate().cancel();
            dropdownScrim.setVisibility(View.VISIBLE);
            dropdownScrim.animate()
                .alpha(1f)
                .setDuration(OnyxPrefs.animDuration(210))
                .setInterpolator(ENTER_INTERPOLATOR)
                .start();
        }

        panel.animate().cancel();
        panel.setVisibility(View.VISIBLE);
        panel.setAlpha(0f);
        panel.setTranslationY(-dp(8));
        panel.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(OnyxPrefs.animDuration(210))
            .setInterpolator(ENTER_INTERPOLATOR)
            .start();
        if (focusTarget != null) {
            focusTarget.requestFocus();
        }
    }

    private void closeActiveDropdown(boolean restoreButtonFocus) {
        cancelRemoteKeyCapture();
        final int prev = activeDropdown;
        if (prev == DROPDOWN_NONE) return;
        activeDropdown = DROPDOWN_NONE;

        final LinearLayout panel = prev == DROPDOWN_BT
            ? btDropdown
            : (prev == DROPDOWN_WIFI ? wifiDropdown : settingsDropdown);
        final View ownerBtn = prev == DROPDOWN_BT
            ? bluetoothButton
            : (prev == DROPDOWN_WIFI ? wifiButton : settingsButton);

        if (panel != null) {
            panel.animate().cancel();
            panel.animate()
                .alpha(0f)
                .translationY(-dp(8))
                .setDuration(OnyxPrefs.animDuration(180))
                .setInterpolator(EXIT_INTERPOLATOR)
                .withEndAction(() -> {
                    if (activeDropdown != prev) {
                        panel.setVisibility(View.GONE);
                    }
                })
                .start();
        }
        if (dropdownScrim != null && activeDropdown == DROPDOWN_NONE) {
            dropdownScrim.animate().cancel();
            dropdownScrim.animate()
                .alpha(0f)
                .setDuration(OnyxPrefs.animDuration(180))
                .setInterpolator(EXIT_INTERPOLATOR)
                .withEndAction(() -> {
                    if (activeDropdown == DROPDOWN_NONE && dropdownScrim != null) {
                        dropdownScrim.setVisibility(View.GONE);
                    }
                })
                .start();
        }
        if (!appMenuVisible) {
            setBackgroundFocusBlocked(false);
        }
        updateTopBarActiveStates();
        if (restoreButtonFocus && ownerBtn != null) {
            ownerBtn.requestFocus();
        }
    }

    private void openAccessibilitySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Intent fallback = new Intent(Settings.ACTION_SETTINGS);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(fallback);
        }
    }

    private void refreshSettingsDropdownContent() {
        if (serviceWarningRow != null) {
            serviceWarningRow.root.setVisibility(RemoteButtonService.isReady() ? View.GONE : View.VISIBLE);
        }
        if (clockRow != null) {
            int mode = OnyxPrefs.getClockMode(this);
            String modeLabel = mode == OnyxPrefs.CLOCK_12H
                ? str("set_clock_12")
                : str("set_clock_24");
            clockRow.valueView.setText("‹ " + modeLabel + " ›");
        }
        if (overrideHomeRow != null) {
            boolean enabled = OnyxPrefs.isOverrideHomeEnabled(this);
            overrideHomeRow.valueView.setText("‹ " + str(enabled ? "set_on" : "set_off") + " ›");
        }
        if (tvSetupRow != null) {
            int missing = countMissingSetupItems();
            if (missing == 0) {
                tvSetupRow.valueView.setText(str("setup_all_done"));
                tvSetupRow.valueView.setTextColor(tvSetupRow.root.hasFocus() ? Color.BLACK : 0xFF6EE798);
            } else {
                tvSetupRow.valueView.setText(fmt("setup_remaining", missing));
                tvSetupRow.valueView.setTextColor(tvSetupRow.root.hasFocus() ? Color.BLACK : 0xFFF2C14E);
            }
        }
        if (remoteShortcutsRow != null) {
            int count = OnyxPrefs.getButtonMappings(this).size();
            remoteShortcutsRow.valueView.setText(fmt("set_remote_count", count));
        }
        if (hiddenAppsRow != null) {
            int hiddenCount = OnyxPrefs.getHiddenPackages(this).size();
            hiddenAppsRow.valueView.setText(hiddenCount == 0
                ? str("set_hidden_none")
                : fmt("set_hidden_count", hiddenCount));
        }

        if (updateVersionView == null) return;
        if (latestRelease != null && latestRelease.isNewer) {
            updateTitleView.setText(str("upd_avail"));
            updateVersionView.setText(fmt("upd_ver_new", installedVersionName, latestRelease.tagName));
            updateVersionView.setTextColor(0xFF7CB8FF);
            updateBodyView.setText(latestRelease.summary);
            updateNotesScroll.setFocusable(true);
            if (!isDownloadingUpdate) {
                updateProgressGroup.setVisibility(View.GONE);
                updateActionBtn.setText(str("upd_btn_now"));
                updateActionBtn.setAlpha(1f);
            }
        } else {
            updateTitleView.setText(str("upd_title"));
            updateVersionView.setText(fmt("upd_ver_cur", installedVersionName));
            updateVersionView.setTextColor(0x99FFFFFF);
            updateNotesScroll.setFocusable(false);
            if (isCheckingUpdate) {
                updateBodyView.setText(str("upd_checking"));
                updateActionBtn.setText(str("upd_btn_checking"));
                updateActionBtn.setAlpha(0.72f);
            } else {
                updateBodyView.setText(str("upd_latest"));
                updateActionBtn.setText(str("upd_btn_check"));
                updateActionBtn.setAlpha(1f);
            }
            updateProgressGroup.setVisibility(View.GONE);
        }
    }

    private void triggerUpdateCheck(final boolean userInitiated) {
        if (isCheckingUpdate || isDownloadingUpdate) return;
        isCheckingUpdate = true;
        if (userInitiated) {
            refreshSettingsDropdownContent();
        }
        OtaUpdater.checkForUpdate(installedVersionName, (info, error) -> {
            if (isActivityDestroyed) return;
            isCheckingUpdate = false;
            if (info != null) {
                otaCheckSucceeded = true;
                lastUpdateCheckMs = System.currentTimeMillis();
                latestRelease = info;
                if (settingsIcon != null) {
                    settingsIcon.setHasUpdate(info.isNewer);
                }
                applySettingsButtonBg(settingsButton != null && settingsButton.hasFocus());
            }
            refreshSettingsDropdownContent();
            if (userInitiated && error != null && updateBodyView != null) {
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
            updateProgressLabel.setText(fmt("upd_downloading", latestRelease.tagName));
            updateActionBtn.setText(str("upd_btn_downloading"));
            updateActionBtn.setAlpha(0.72f);

            OtaUpdater.downloadAndInstall(this, latestRelease, new OtaUpdater.DownloadCallback() {
                @Override
                public void onProgress(int percent) {
                    if (isActivityDestroyed) return;
                    updateProgressBar.setProgress(percent / 100f);
                    updateProgressLabel.setText(fmt("upd_downloading_pct", percent));
                }

                @Override
                public void onInstalling() {
                    if (isActivityDestroyed) return;
                    updateProgressBar.setProgress(1f);
                    updateProgressLabel.setText(str("upd_opening_installer"));
                    updateActionBtn.setText(str("upd_btn_installing"));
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
        if (updateProgressGroup != null) {
            updateProgressGroup.setVisibility(View.GONE);
        }
        if (updateActionBtn != null) {
            updateActionBtn.setAlpha(1f);
        }
        refreshSettingsDropdownContent();
        if (message != null && !message.isEmpty() && updateBodyView != null) {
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
        boolean use24 = OnyxPrefs.getClockMode(this) == OnyxPrefs.CLOCK_24H;

        String t = use24 ? timeFmt24.format(now) : timeFmt12.format(now);
        String amPm = use24 ? "" : amPmFmt.format(now).toUpperCase(Locale.US);
        String d = dateFmt.format(now);
        if (!d.isEmpty()) {
            d = Character.toUpperCase(d.charAt(0)) + d.substring(1);
        }

        if (!t.equals(lastTimeStr)) {
            lastTimeStr = t;
            clockView.setText(t);
        }
        if (clockAmPmView != null && !amPm.equals(lastAmPmStr)) {
            lastAmPmStr = amPm;
            if (amPm.isEmpty()) {
                clockAmPmView.setVisibility(View.GONE);
            } else {
                clockAmPmView.setText(amPm);
                clockAmPmView.setVisibility(View.VISIBLE);
            }
        }
        if (!d.equals(lastDateStr)) {
            lastDateStr = d;
            dateView.setText(d);
        }
    }

    private void updateSystemStatsAsync() {
        if (isActivityDestroyed) return;
        bgExecutor.execute(() -> {
            // 1. RAM
            String ramText = "--";
            float ramRatio = 0f;
            try {
                ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) {
                    am.getMemoryInfo(reusableMemInfo);
                    double totalGb = reusableMemInfo.totalMem / (1024.0 * 1024.0 * 1024.0);
                    double usedGb = (reusableMemInfo.totalMem - reusableMemInfo.availMem) / (1024.0 * 1024.0 * 1024.0);
                    ramRatio = reusableMemInfo.totalMem > 0
                        ? (float) ((reusableMemInfo.totalMem - reusableMemInfo.availMem) / (double) reusableMemInfo.totalMem)
                        : 0f;
                    ramText = String.format(Locale.US, "%.1f/%.1fG", usedGb, totalGb);
                }
            } catch (Exception ignored) {}

            // 2. Storage (/data)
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
                ramMetric.update(fRamText, fRamRatio);
                storageMetric.update(fDiskText, fDiskRatio);
            });
        });
    }

    private void updateWifiStatusAsync() {
        if (isActivityDestroyed) return;
        bgExecutor.execute(() -> {
            boolean connected = false;
            boolean isEthernet = false;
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
                            } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                                connected = true;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
                connected = true;
            }
            lastNetConnected = connected;
            lastNetEthernet = isEthernet;
            final boolean fConnected = connected;
            final boolean fEthernet = isEthernet;
            handler.post(() -> {
                if (!isActivityDestroyed && wifiIcon != null) {
                    wifiIcon.setNetworkState(fConnected, fEthernet);
                }
            });
        });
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

                    // 1. Check all bonded devices via cached BluetoothDevice.isConnected()
                    try {
                        Set<BluetoothDevice> bonded = adapter.getBondedDevices();
                        if (bonded != null) {
                            if (!btIsConnectedChecked) {
                                btIsConnectedChecked = true;
                                try {
                                    cachedBtIsConnectedMethod = BluetoothDevice.class.getMethod("isConnected");
                                } catch (Exception ignored) {}
                            }
                            Method isConnectedMethod = cachedBtIsConnectedMethod;
                            if (isConnectedMethod != null) {
                                for (BluetoothDevice dev : bonded) {
                                    Object res = isConnectedMethod.invoke(dev);
                                    if (Boolean.TRUE.equals(res) && dev.getAddress() != null) {
                                        connectedAddrs.add(dev.getAddress());
                                    }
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
        appsDirty = false;
        final int maxIconPx = dp(96);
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

            final List<String> customOrder = OnyxPrefs.getCustomOrder(this);
            final Map<String, Integer> customRank = new HashMap<>();
            for (int i = 0; i < customOrder.size(); i++) {
                customRank.put(customOrder.get(i), i);
            }

            Collections.sort(apps, new Comparator<ResolveInfo>() {
                @Override
                public int compare(ResolveInfo a, ResolveInfo b) {
                    String paName = a.activityInfo.packageName;
                    String pbName = b.activityInfo.packageName;
                    Integer ca = customRank.get(paName);
                    Integer cb = customRank.get(pbName);
                    if (ca != null && cb != null) return Integer.compare(ca, cb);
                    if (ca != null) return -1;
                    if (cb != null) return 1;
                    int pa = PINNED_PRIORITY.getOrDefault(paName, 100);
                    int pb = PINNED_PRIORITY.getOrDefault(pbName, 100);
                    if (pa != pb) return Integer.compare(pa, pb);
                    String la = labels.getOrDefault(paName, "");
                    String lb = labels.getOrDefault(pbName, "");
                    return la.compareToIgnoreCase(lb);
                }
            });

            List<AppEntry> allInstalled = new ArrayList<>(apps.size());
            for (ResolveInfo ri : apps) {
                String pkg = ri.activityInfo.packageName;
                String label = labels.getOrDefault(pkg, pkg);
                String subtitle = OnyxStrings.getAppSubtitle(currentLang, pkg);
                allInstalled.add(new AppEntry(pkg, label, subtitle, null));
            }
            synchronized (allInstalledApps) {
                allInstalledApps.clear();
                allInstalledApps.addAll(allInstalled);
            }

            Set<String> hidden = OnyxPrefs.getHiddenPackages(this);
            List<ResolveInfo> visibleApps = new ArrayList<>(apps.size());
            for (ResolveInfo ri : apps) {
                if (!hidden.contains(ri.activityInfo.packageName)) {
                    visibleApps.add(ri);
                }
            }

            List<String> newPkgSignatures = new ArrayList<>(visibleApps.size());
            for (ResolveInfo ri : visibleApps) {
                String actName = ri.activityInfo != null && ri.activityInfo.name != null ? ri.activityInfo.name : "";
                newPkgSignatures.add(ri.activityInfo.packageName + "/" + actName);
            }

            // Fast path: if visible apps and their active icon aliases haven't changed, skip rebuilding dock
            synchronized (lastLoadedPackages) {
                if (!lastLoadedPackages.isEmpty() && lastLoadedPackages.equals(newPkgSignatures)) {
                    handler.post(this::refreshRunningDotsAsync);
                    return;
                }
            }

            List<AppEntry> entries = new ArrayList<>(visibleApps.size());
            for (ResolveInfo ri : visibleApps) {
                String pkg = ri.activityInfo.packageName;
                String label = labels.getOrDefault(pkg, pkg);
                String subtitle = OnyxStrings.getAppSubtitle(currentLang, pkg);
                Drawable icon = null;
                if (!AppGlyphs.hasCustomGlyph(pkg)) {
                    icon = loadCachedAppIcon(pm, ri, pkg, maxIconPx);
                }
                entries.add(new AppEntry(pkg, label, subtitle, icon));
            }

            handler.post(() -> {
                if (isActivityDestroyed) return;
                synchronized (lastLoadedPackages) {
                    lastLoadedPackages.clear();
                    lastLoadedPackages.addAll(newPkgSignatures);
                }
                populateDock(entries);
            });
        });
    }

    private Drawable loadCachedAppIcon(PackageManager pm, ResolveInfo ri, String pkg, int maxPx) {
        String actName = ri.activityInfo != null && ri.activityInfo.name != null ? ri.activityInfo.name : "";
        String cacheKey = pkg + "/" + actName;
        synchronized (appIconCache) {
            Drawable cached = appIconCache.get(cacheKey);
            if (cached != null) return cached;
        }
        try {
            Drawable raw = ri.loadIcon(pm);
            if (raw == null) return null;

            // For Moonfin, strip the opaque AdaptiveIconDrawable background square so whichever
            // built-in icon theme the user selects (Classic, Aurora, Ember, Neon, Gilded, etc.)
            // floats borderlessly on OnyxTV's smoked-glass tile.
            if ("org.moonfin.androidtv".equals(pkg) && raw instanceof AdaptiveIconDrawable) {
                Drawable fg = ((AdaptiveIconDrawable) raw).getForeground();
                if (fg != null) {
                    Bitmap trimmed = renderTrimmedForegroundBitmap(fg, Math.max(96, maxPx));
                    if (trimmed != null) {
                        Drawable fgRes = new BitmapDrawable(getResources(), trimmed);
                        synchronized (appIconCache) {
                            appIconCache.put(cacheKey, fgRes);
                        }
                        return fgRes;
                    }
                }
                return null; // falls back to crisp borderless MoonfinGlyphView
            }

            Drawable result = raw;
            int iw = raw.getIntrinsicWidth();
            int ih = raw.getIntrinsicHeight();
            if (maxPx > 0 && (iw > maxPx || ih > maxPx || !(raw instanceof BitmapDrawable))) {
                int w = iw > 0 && ih > 0 ? Math.min(maxPx, Math.max(1, (int) Math.round(maxPx * (iw / (double) Math.max(iw, ih))))) : maxPx;
                int h = iw > 0 && ih > 0 ? Math.min(maxPx, Math.max(1, (int) Math.round(maxPx * (ih / (double) Math.max(iw, ih))))) : maxPx;
                Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                raw.setBounds(0, 0, w, h);
                raw.draw(c);
                result = new BitmapDrawable(getResources(), bmp);
            }
            synchronized (appIconCache) {
                appIconCache.put(cacheKey, result);
            }
            return result;
        } catch (Exception ignored) {
            return null;
        }
    }

    private Bitmap renderTrimmedForegroundBitmap(Drawable fg, int targetPx) {
        final int sample = 256;
        Bitmap rawBmp = Bitmap.createBitmap(sample, sample, Bitmap.Config.ARGB_8888);
        Canvas rc = new Canvas(rawBmp);
        fg.setBounds(0, 0, sample, sample);
        fg.draw(rc);

        int[] pixels = new int[sample * sample];
        rawBmp.getPixels(pixels, 0, sample, 0, 0, sample, sample);

        int minX = sample, minY = sample, maxX = -1, maxY = -1;
        for (int y = 0; y < sample; y++) {
            int rowOff = y * sample;
            for (int x = 0; x < sample; x++) {
                int alpha = (pixels[rowOff + x] >>> 24) & 0xFF;
                if (alpha > 12) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            rawBmp.recycle();
            return null;
        }

        int bw = maxX - minX + 1;
        int bh = maxY - minY + 1;
        int side = Math.max(bw, bh);
        int pad = Math.max(2, Math.round(side * 0.05f));
        int cropSide = side + pad * 2;
        int cx = (minX + maxX) / 2;
        int cy = (minY + maxY) / 2;

        Rect src = new Rect(
            Math.max(0, cx - cropSide / 2),
            Math.max(0, cy - cropSide / 2),
            Math.min(sample, cx - cropSide / 2 + cropSide),
            Math.min(sample, cy - cropSide / 2 + cropSide)
        );

        int outSize = Math.max(1, Math.round(targetPx * 1.10f));
        Bitmap out = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888);
        Canvas oc = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float scale = outSize / (float) cropSide;
        float dstW = src.width() * scale;
        float dstH = src.height() * scale;
        float dstL = (outSize - dstW) * 0.5f;
        float dstT = (outSize - dstH) * 0.5f;
        Rect dst = new Rect(
            Math.round(dstL),
            Math.round(dstT),
            Math.round(dstL + dstW),
            Math.round(dstT + dstH)
        );
        oc.drawBitmap(rawBmp, src, dst, p);
        rawBmp.recycle();
        return out;
    }

    private void populateDock(List<AppEntry> entries) {
        String previouslyFocusedPkg = null;
        View cur = getCurrentFocus();
        if (cur instanceof AppCardView) {
            previouslyFocusedPkg = ((AppCardView) cur).packageName;
        }

        // Capture current card screen X centers so existing cards glide smoothly when count changes
        final Map<String, Float> oldCardCenterX = new HashMap<>();
        if (!appCards.isEmpty()) {
            int[] loc = new int[2];
            for (AppCardView oldCard : appCards) {
                if (oldCard.getWidth() > 0) {
                    oldCard.getLocationOnScreen(loc);
                    oldCardCenterX.put(oldCard.packageName, loc[0] + oldCard.getWidth() * 0.5f);
                }
            }
        }

        stopRearrangeWiggleAnimator();
        if (dockScrollAnim != null) {
            dockScrollAnim.cancel();
            dockScrollAnim = null;
        }
        dockHost.removeAllViews();
        appCards.clear();
        dockRowView = null;
        dockScrollView = null;
        grabbedCard = null;
        isRearrangingApps = false;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int usableWidthPx = dm.widthPixels - (2 * dp(PAGE_PAD_H_DP));
        int count = entries.size();

        if (count == 0) {
            knownDockPackages.clear();
            TextView empty = new TextView(this);
            empty.setText(str("dock_all_hidden_sub"));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            empty.setTypeface(SANS_REGULAR);
            empty.setTextColor(0x88FFFFFF);
            empty.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            empty.setPadding(0, dp(36), 0, dp(36));
            dockHost.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
            if (activeDropdown == DROPDOWN_NONE && !appMenuVisible) {
                updateSpotlightText("__dock_empty__", str("dock_all_hidden_title"), str("dock_all_hidden_sub"));
                if (settingsButton != null) {
                    settingsButton.requestFocus();
                }
            }
            return;
        }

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
        int rowPadH = scrollable ? dp(PAGE_PAD_H_DP) : 0;
        dockRow.setPadding(rowPadH, dp(20), rowPadH, dp(8));

        final HorizontalScrollView carouselScroll = scrollable ? new HorizontalScrollView(this) {
            @Override
            public boolean requestChildRectangleOnScreen(View child, android.graphics.Rect rectangle, boolean immediate) {
                return false;
            }

            @Override
            protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect rect) {
                return 0;
            }
        } : null;
        if (carouselScroll != null) {
            carouselScroll.setHorizontalScrollBarEnabled(false);
            // Full-bleed crisp horizontal scroll without saveLayer fading edges or dark edge overlays
            carouselScroll.setHorizontalFadingEdgeEnabled(false);
            carouselScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            carouselScroll.setClipChildren(true);
            carouselScroll.setClipToPadding(true);
        }
        dockRowView = dockRow;
        dockScrollView = carouselScroll;
        dockGapPx = gapPx;

        boolean hadPreviousDock = !knownDockPackages.isEmpty();
        final Set<String> newlyAddedPkgs = new HashSet<>();
        Set<String> nextKnown = new HashSet<>(count);

        for (int i = 0; i < count; i++) {
            AppEntry entry = entries.get(i);
            final String pkg = entry.pkg;
            final String label = entry.label;
            final String subtitle = entry.subtitle;
            nextKnown.add(pkg);

            AppCardView card = new AppCardView(this, pkg, label, subtitle, entry.icon, cardW, cardH);

            if (hadPreviousDock && !knownDockPackages.contains(pkg)) {
                newlyAddedPkgs.add(pkg);
                card.setAlpha(0f);
                card.setScaleX(0.80f);
                card.setScaleY(0.80f);
                card.setTranslationY(dp(20));
            }

            card.setOnFocusChangeListener((v, hasFocus) -> {
                card.setFocusedVisual(hasFocus);
                if (hasFocus) {
                    lastFocusedDockPkg = pkg;
                    if (activeDropdown == DROPDOWN_NONE && !appMenuVisible) {
                        if (isRearrangingApps) {
                            if (grabbedCard != null) {
                                updateSpotlightText("__rearrange_move__", grabbedCard.label, str("rearrange_move"));
                            } else {
                                updateSpotlightText("__rearrange_pick__", str("rearrange_title"), str("rearrange_pick"));
                            }
                        } else {
                            updateSpotlight(card);
                        }
                    }
                    if (carouselScroll != null && carouselScroll.getWidth() > 0) {
                        smoothCenterCarousel(carouselScroll, card);
                    }
                }
            });

            card.setOnClickListener(v -> {
                if (!isRearrangingApps) {
                    launchPackage(pkg);
                }
            });
            card.setOnLongClickListener(v -> {
                if (!isRearrangingApps) {
                    showAppMenu(pkg, label, subtitle);
                }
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

        knownDockPackages.clear();
        knownDockPackages.addAll(nextKnown);

        if (hadPreviousDock && (!newlyAddedPkgs.isEmpty() || !oldCardCenterX.isEmpty())) {
            final LinearLayout animRow = dockRow;
            final List<AppCardView> animCards = new ArrayList<>(appCards);
            animRow.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    animRow.getViewTreeObserver().removeOnPreDrawListener(this);
                    DecelerateInterpolator glideInterp = new DecelerateInterpolator(2.0f);
                    int[] loc = new int[2];
                    for (AppCardView c : animCards) {
                        if (newlyAddedPkgs.contains(c.packageName)) {
                            c.animate()
                                .alpha(1f)
                                .scaleX(1f)
                                .scaleY(1f)
                                .translationY(0f)
                                .setStartDelay(70)
                                .setDuration(520)
                                .setInterpolator(glideInterp)
                                .start();
                        } else {
                            Float prevCx = oldCardCenterX.get(c.packageName);
                            if (prevCx != null && c.getWidth() > 0) {
                                c.getLocationOnScreen(loc);
                                float newCx = loc[0] + c.getWidth() * 0.5f;
                                float dx = prevCx - newCx;
                                if (Math.abs(dx) > 2f) {
                                    c.setTranslationX(dx);
                                    c.animate()
                                        .translationX(0f)
                                        .setDuration(480)
                                        .setInterpolator(glideInterp)
                                        .start();
                                }
                            }
                        }
                    }
                    return true;
                }
            });
        }

        if (carouselScroll != null) {
            carouselScroll.addView(dockRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
            FrameLayout.LayoutParams scrollLp = new FrameLayout.LayoutParams(
                dm.widthPixels, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            scrollLp.leftMargin = -dp(PAGE_PAD_H_DP);
            dockHost.addView(carouselScroll, scrollLp);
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
                if (activeDropdown == DROPDOWN_NONE && !appMenuVisible) {
                    target.requestFocus();
                    target.setFocusedVisual(true);
                    updateSpotlight(target);
                }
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
        String sub = card.subtitle;
        if (OnyxPrefs.isProtectedPackage(this, card.packageName)) {
            sub = sub + "  •  " + str("spot_protected_badge");
        }
        updateSpotlightText(card.packageName, card.label, sub);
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
        heroTextGroup.setTranslationY(dp(6));
        spotlightTitle.setText(title);
        spotlightSubtitle.setText(subtitle);
        heroTextGroup.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(OnyxPrefs.animDuration(210))
            .setInterpolator(ENTER_INTERPOLATOR)
            .start();
    }

    private void smoothCenterCarousel(HorizontalScrollView scrollView, View card) {
        int maxScroll = Math.max(0, scrollView.getChildAt(0).getWidth() - scrollView.getWidth());
        int targetX = Math.max(0, Math.min(maxScroll, card.getLeft() - (scrollView.getWidth() - card.getWidth()) / 2));
        if (dockScrollAnim != null) {
            dockScrollAnim.cancel();
            dockScrollAnim = null;
        }
        int curX = scrollView.getScrollX();
        if (Math.abs(targetX - curX) <= 1) return;
        long dur = OnyxPrefs.animDuration(240);
        if (dur <= 0) {
            scrollView.scrollTo(targetX, 0);
            return;
        }
        dockScrollAnim = ObjectAnimator.ofInt(scrollView, "scrollX", curX, targetX);
        dockScrollAnim.setDuration(dur);
        dockScrollAnim.setInterpolator(ENTER_INTERPOLATOR);
        dockScrollAnim.start();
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
            Toast.makeText(this, fmt("toast_cannot_launch", pkg), Toast.LENGTH_SHORT).show();
        }
    }

    // --- ONYX-STYLED LONG-PRESS APP MENU ---
    private FrameLayout buildAppMenuOverlay() {
        FrameLayout scrim = new FrameLayout(this) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
        scrim.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        scrim.setBackgroundColor(0xA806070B);
        scrim.setVisibility(View.GONE);
        scrim.setAlpha(0f);

        appMenuPanel = new LinearLayout(this) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
        appMenuPanel.setOrientation(LinearLayout.VERTICAL);
        appMenuPanel.setPadding(dp(20), dp(18), dp(20), dp(18));

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(20));
        bg.setColor(0xFF14161D);
        bg.setStroke(dp(1), 0x30FFFFFF);
        appMenuPanel.setBackground(bg);

        appMenuTitle = new TextView(this);
        appMenuTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        appMenuTitle.setTypeface(SANS_MEDIUM);
        appMenuTitle.setTextColor(Color.WHITE);
        appMenuTitle.setSingleLine(true);
        appMenuTitle.setEllipsize(TextUtils.TruncateAt.END);
        appMenuPanel.addView(appMenuTitle);

        appMenuSubtitle = new TextView(this);
        appMenuSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        appMenuSubtitle.setTypeface(SANS_REGULAR);
        appMenuSubtitle.setTextColor(0x88FFFFFF);
        appMenuSubtitle.setSingleLine(true);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = dp(2);
        appMenuPanel.addView(appMenuSubtitle, subLp);

        appMenuPanel.addView(createDropdownDivider());

        appMenuItemsContainer = new LinearLayout(this);
        appMenuItemsContainer.setOrientation(LinearLayout.VERTICAL);
        appMenuPanel.addView(appMenuItemsContainer, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
            dp(312), ViewGroup.LayoutParams.WRAP_CONTENT
        );
        panelLp.gravity = Gravity.CENTER;
        scrim.addView(appMenuPanel, panelLp);
        return scrim;
    }

    private void showAppMenu(final String pkg, final String label, final String subtitle) {
        if (activeDropdown != DROPDOWN_NONE) {
            closeActiveDropdown(false);
        }
        ensureAppMenuOverlay();
        appMenuTargetPkg = pkg;
        appMenuVisible = true;
        setBackgroundFocusBlocked(true);
        appMenuTitle.setText(label);
        appMenuSubtitle.setText(subtitle != null ? subtitle : str("app_default_sub"));
        appMenuItemsContainer.removeAllViews();

        View firstBtn = addAppMenuItem(str("menu_open"), false, false, () -> {
            closeAppMenu(false);
            launchPackage(pkg);
        });

        if (appCards.size() > 1) {
            addAppMenuItem(str("menu_rearrange"), true, false, () -> {
                closeAppMenu(false);
                enterRearrangeMode(pkg);
            });
        }

        if (!"com.android.tv.settings".equals(pkg)) {
            addAppMenuItem(str("menu_force_stop"), true, false, () -> {
                closeAppMenu(true);
                forceStopSingleApp(pkg, label);
            });
            boolean isProtected = OnyxPrefs.isProtectedPackage(this, pkg);
            addAppMenuItem(str(isProtected ? "menu_unprotect" : "menu_protect"), true, false, () -> {
                boolean nowProtected = OnyxPrefs.toggleProtectedPackage(MainActivity.this, pkg);
                closeAppMenu(true);
                for (AppCardView c : appCards) {
                    if (pkg.equals(c.packageName)) {
                        updateSpotlight(c);
                        break;
                    }
                }
                Toast.makeText(
                    MainActivity.this,
                    fmt(nowProtected ? "toast_protected" : "toast_unprotected", label),
                    Toast.LENGTH_SHORT
                ).show();
            });
            addAppMenuItem(str("menu_hide"), true, false, () -> {
                closeAppMenu(false);
                hideAppFromDock(pkg, label);
            });
            if (isUninstallableApp(pkg)) {
                addAppMenuItem(str("menu_uninstall"), true, true, () -> {
                    closeAppMenu(false);
                    try {
                        ensureUninstallScrim();
                        if (uninstallScrim != null) {
                            handler.removeCallbacks(hideUninstallScrimRunnable);
                            uninstallScrim.animate().cancel();
                            uninstallScrim.setAlpha(1f);
                            uninstallScrim.setVisibility(View.VISIBLE);
                        }
                        Intent del = new Intent(Intent.ACTION_DELETE);
                        del.setData(Uri.parse("package:" + pkg));
                        del.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
                        startActivity(del);
                    } catch (Exception e) {
                        if (uninstallScrim != null) {
                            uninstallScrim.setVisibility(View.GONE);
                        }
                        pendingAppInfoPkg = pkg;
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        i.setData(Uri.parse("package:" + pkg));
                        startActivity(i);
                    }
                });
            }
        }

        addAppMenuItem(str("menu_info"), true, false, () -> {
            closeAppMenu(false);
            pendingAppInfoPkg = pkg;
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + pkg));
            startActivity(i);
        });

        appMenuOverlay.animate().cancel();
        appMenuPanel.animate().cancel();
        appMenuOverlay.setVisibility(View.VISIBLE);
        appMenuOverlay.setAlpha(0f);
        appMenuPanel.setScaleX(0.95f);
        appMenuPanel.setScaleY(0.95f);
        appMenuOverlay.animate()
            .alpha(1f)
            .setDuration(OnyxPrefs.animDuration(200))
            .setInterpolator(ENTER_INTERPOLATOR)
            .start();
        appMenuPanel.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(OnyxPrefs.animDuration(200))
            .setInterpolator(ENTER_INTERPOLATOR)
            .start();

        if (firstBtn != null) {
            firstBtn.requestFocus();
        }
    }

    private TextView addAppMenuItem(String text, boolean topMargin, boolean destructive, Runnable action) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(SANS_MEDIUM);
        btn.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        btn.setPadding(dp(14), 0, dp(14), 0);
        btn.setFocusable(true);
        btn.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(38)
        );
        if (topMargin) lp.topMargin = dp(7);
        btn.setLayoutParams(lp);

        final GradientDrawable normalBg = new GradientDrawable();
        normalBg.setShape(GradientDrawable.RECTANGLE);
        normalBg.setCornerRadius(dp(11));
        normalBg.setColor(destructive ? 0x16E85D68 : 0x0EFFFFFF);
        normalBg.setStroke(dp(1), destructive ? 0x33F07178 : 0x18FFFFFF);

        final GradientDrawable focusedBg = new GradientDrawable();
        focusedBg.setShape(GradientDrawable.RECTANGLE);
        focusedBg.setCornerRadius(dp(11));
        focusedBg.setColor(destructive ? 0xFFE85D68 : 0xF2FFFFFF);

        final int normalText = destructive ? 0xFFF28B92 : 0xEBFFFFFF;
        final int focusedText = destructive ? Color.WHITE : Color.BLACK;
        btn.setBackground(normalBg);
        btn.setTextColor(normalText);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            btn.setBackground(hasFocus ? focusedBg : normalBg);
            btn.setTextColor(hasFocus ? focusedText : normalText);
        });
        btn.setOnClickListener(v -> {
            if (action != null) action.run();
        });
        appMenuItemsContainer.addView(btn);
        return btn;
    }

    private void closeAppMenu(boolean restoreCardFocus) {
        if (!appMenuVisible) return;
        appMenuVisible = false;
        final String targetPkg = appMenuTargetPkg;

        if (appMenuOverlay != null && appMenuPanel != null) {
            appMenuOverlay.animate().cancel();
            appMenuPanel.animate().cancel();
            appMenuPanel.animate()
                .scaleX(0.95f)
                .scaleY(0.95f)
                .setDuration(OnyxPrefs.animDuration(170))
                .setInterpolator(EXIT_INTERPOLATOR)
                .start();
            appMenuOverlay.animate()
                .alpha(0f)
                .setDuration(OnyxPrefs.animDuration(170))
                .setInterpolator(EXIT_INTERPOLATOR)
                .withEndAction(() -> {
                    if (!appMenuVisible && appMenuOverlay != null) {
                        appMenuOverlay.setVisibility(View.GONE);
                    }
                })
                .start();
        }
        if (activeDropdown == DROPDOWN_NONE) {
            setBackgroundFocusBlocked(false);
        }

        if (restoreCardFocus && targetPkg != null) {
            for (AppCardView c : appCards) {
                if (targetPkg.equals(c.packageName)) {
                    c.requestFocus();
                    break;
                }
            }
        }
    }

    private void startRearrangeWiggleAnimator() {
        stopRearrangeWiggleAnimator();
        for (AppCardView card : appCards) {
            card.setWiggleLayerEnabled(card != grabbedCard);
        }
        rearrangeWiggleAnim = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
        long wiggleDur = OnyxPrefs.animDuration(520);
        rearrangeWiggleAnim.setDuration(wiggleDur > 0 ? wiggleDur : 520L);
        rearrangeWiggleAnim.setRepeatCount(ValueAnimator.INFINITE);
        rearrangeWiggleAnim.setInterpolator(new LinearInterpolator());
        rearrangeWiggleAnim.addUpdateListener(anim -> {
            float phase = (Float) anim.getAnimatedValue();
            int scrollX = dockScrollView != null ? dockScrollView.getScrollX() : 0;
            int viewW = dockScrollView != null ? dockScrollView.getWidth() : 0;
            for (int i = 0; i < appCards.size(); i++) {
                AppCardView card = appCards.get(i);
                if (card == grabbedCard) continue;
                if (dockScrollView != null && viewW > 0) {
                    if (card.getRight() < scrollX || card.getLeft() > scrollX + viewW) {
                        continue;
                    }
                }
                float deg = (float) Math.sin(phase + (i % 5) * 1.15f) * 1.25f;
                card.setWiggleRotation(deg);
            }
        });
        rearrangeWiggleAnim.start();
    }

    private void stopRearrangeWiggleAnimator() {
        if (rearrangeWiggleAnim != null) {
            rearrangeWiggleAnim.cancel();
            rearrangeWiggleAnim = null;
        }
    }

    private void enterRearrangeMode(String initialPkg) {
        if (appCards.size() < 2) return;
        isRearrangingApps = true;
        grabbedCard = null;
        startRearrangeWiggleAnimator();
        updateSpotlightText("__rearrange_pick__", str("rearrange_title"), str("rearrange_pick"));

        AppCardView target = appCards.get(0);
        if (initialPkg != null) {
            for (AppCardView c : appCards) {
                if (initialPkg.equals(c.packageName)) {
                    target = c;
                    break;
                }
            }
        }
        target.requestFocus();
    }

    private void grabCardForRearrange(AppCardView card) {
        if (card == null) return;
        grabbedCard = card;
        card.setGrabbedVisual(true);
        updateSpotlightText("__rearrange_move__", card.label, str("rearrange_move"));
    }

    private void dropGrabbedCard() {
        if (grabbedCard == null) return;
        AppCardView dropped = grabbedCard;
        grabbedCard = null;
        dropped.setGrabbedVisual(false);
        dropped.setWiggleLayerEnabled(true);
        updateSpotlightText("__rearrange_pick__", str("rearrange_title"), str("rearrange_pick"));
    }

    private void exitRearrangeMode() {
        stopRearrangeWiggleAnimator();
        if (grabbedCard != null) {
            grabbedCard.setGrabbedVisual(false);
            grabbedCard = null;
        }
        for (AppCardView c : appCards) {
            c.resetWiggleSmoothly();
        }
        isRearrangingApps = false;
        View cur = getCurrentFocus();
        if (cur instanceof AppCardView) {
            updateSpotlight((AppCardView) cur);
        } else if (!appCards.isEmpty()) {
            appCards.get(0).requestFocus();
            updateSpotlight(appCards.get(0));
        }
    }

    private void swapGrabbedCard(int delta) {
        if (grabbedCard == null || dockRowView == null) return;
        int idx = appCards.indexOf(grabbedCard);
        int target = idx + delta;
        if (idx < 0 || target < 0 || target >= appCards.size()) return;

        AppCardView displaced = appCards.get(target);
        float stepPx = displaced.getWidth() + dockGapPx;

        Collections.swap(appCards, idx, target);

        dockRowView.removeView(grabbedCard);
        dockRowView.addView(grabbedCard, target);

        // Maintain exact inter-card left margins across index 0..N-1
        for (int i = 0; i < dockRowView.getChildCount(); i++) {
            View child = dockRowView.getChildAt(i);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) child.getLayoutParams();
            int desiredMargin = i == 0 ? 0 : dockGapPx;
            if (lp.leftMargin != desiredMargin) {
                lp.leftMargin = desiredMargin;
                child.setLayoutParams(lp);
            }
        }

        // Smooth FLIP glide on the displaced neighbor card
        if (stepPx > 0) {
            displaced.animate().cancel();
            displaced.setTranslationX(delta > 0 ? stepPx : -stepPx);
            displaced.animate()
                .translationX(0f)
                .setDuration(OnyxPrefs.animDuration(190))
                .setInterpolator(ENTER_INTERPOLATOR)
                .start();
        }

        grabbedCard.requestFocus();
        if (dockScrollView != null && dockScrollView.getWidth() > 0) {
            final AppCardView cardToCenter = grabbedCard;
            dockScrollView.post(() -> smoothCenterCarousel(dockScrollView, cardToCenter));
        }

        // Persist custom order immediately
        List<String> newOrder = new ArrayList<>(appCards.size());
        for (AppCardView c : appCards) {
            newOrder.add(c.packageName);
        }
        OnyxPrefs.setCustomOrder(this, newOrder);
        synchronized (lastLoadedPackages) {
            lastLoadedPackages.clear();
        }
    }

    private boolean isUninstallableApp(String pkg) {
        try {
            ApplicationInfo ai = getPackageManager().getApplicationInfo(pkg, 0);
            return (ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private void hideAppFromDock(String pkg, String label) {
        OnyxPrefs.hidePackage(this, pkg);
        appsDirty = true;
        synchronized (lastLoadedPackages) {
            lastLoadedPackages.clear();
        }
        loadAppsAsync();
        refreshSettingsDropdownContent();
        Toast.makeText(this, fmt("toast_hidden", label), Toast.LENGTH_SHORT).show();
    }

    private void forceStopSingleApp(String pkg, String label) {
        if (RemoteButtonService.isReady()) {
            boolean started = RemoteButtonService.triggerSingleAppForceStop(pkg, label, (stopped, freed) -> {
                updateSystemStatsAsync();
                refreshRunningDotsAsync();
            });
            if (started) return;
        }
        // Fallback if AccessibilityService is disabled: open App Info directly
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        i.setData(Uri.parse("package:" + pkg));
        startActivity(i);
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()
        ));
    }

    /**
     * Compact telemetry block: fixed width + tabular numerals so live updates
     * never jitter horizontally or trigger top-bar relayouts.
     */
    private class MetricItem {
        final LinearLayout root;
        final TextView labelView;
        final TextView valueView;
        final TopBarIcons.MiniBarView barView;
        private String lastText = "--";

        MetricItem(Context ctx, String label, int blockWidthPx) {
            root = new LinearLayout(ctx);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setLayoutParams(new LinearLayout.LayoutParams(
                blockWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT
            ));

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            labelView = new TextView(ctx);
            labelView.setText(label);
            labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            labelView.setTypeface(SANS_MEDIUM);
            labelView.setTextColor(0x78FFFFFF);
            labelView.setLetterSpacing(0.06f);
            labelView.setSingleLine(true);
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lblLp.rightMargin = dp(4);
            row.addView(labelView, lblLp);

            valueView = new TextView(ctx);
            valueView.setText("--");
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            valueView.setTypeface(SANS_MEDIUM);
            valueView.setFontFeatureSettings("tnum");
            valueView.setTextColor(0xEBFFFFFF);
            valueView.setGravity(Gravity.END);
            valueView.setSingleLine(true);
            row.addView(valueView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ));

            root.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));

            barView = new TopBarIcons.MiniBarView(ctx);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)
            );
            barLp.topMargin = dp(3.5f);
            root.addView(barView, barLp);
        }

        void update(String text, float ratio) {
            if (!text.equals(lastText)) {
                lastText = text;
                valueView.setText(text);
            }
            barView.setProgress(ratio);
        }
    }
}
