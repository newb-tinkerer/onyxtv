package com.tvos.launcher;

import android.accessibilityservice.AccessibilityService;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AccessibilityService running in OnyxTV's process.
 * Handles Chromecast remote button remaps and automates App Info -> Force Stop -> OK
 * behind a fullscreen dark overlay when Refresh Performance is triggered.
 */
public class RemoteButtonService extends AccessibilityService {

    public interface ResetCallback {
        void onComplete(int stoppedCount, long freedMb);
    }

    public interface BtDisconnectCallback {
        void onComplete(boolean success);
    }

    public interface KeyCaptureListener {
        void onKeyCaptured(int keyCode);
        void onCaptureCancelled();
    }

    private static volatile KeyCaptureListener keyCaptureListener;

    public static void startKeyCapture(KeyCaptureListener listener) {
        keyCaptureListener = listener;
    }

    public static void stopKeyCapture() {
        keyCaptureListener = null;
    }

    private static final String TAG = "OnyxTV_Key";
    private static final String PKG_TV_SETTINGS = "com.android.tv.settings";
    private static final String PKG_GOOGLE_TV_LAUNCHER = "com.google.android.apps.tv.launcherx";
    private static final String PKG_ANDROID_TV_LAUNCHER = "com.google.android.tvlauncher";
    private static final String PKG_FIRE_TV_LAUNCHER = "com.amazon.tv.launcher";
    private static final String PKG_NVIDIA_LAUNCHER = "com.nvidia.leanbacklauncher";
    private static final Typeface SANS_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface SANS_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    private static final int STATE_IDLE = 0;
    private static final int STATE_PREPARING = 1;
    private static final int STATE_WAIT_APP_INFO = 2;
    private static final int STATE_WAIT_CONFIRM = 3;
    private static final int STATE_OPEN_BT_SETTINGS = 4;
    private static final int STATE_BT_DISCONNECT_FIND_MENU = 5;
    private static final int STATE_BT_DISCONNECT_FIND_DEVICE = 6;
    private static final int STATE_BT_DISCONNECT_CLICK_ACTION = 7;
    private static final int STATE_BT_DISCONNECT_CONFIRM = 8;

    private static final Interpolator OVERLAY_ENTER_INTERP = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final Interpolator OVERLAY_EXIT_INTERP = new PathInterpolator(0.4f, 0f, 0.2f, 1f);

    private static volatile RemoteButtonService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, "OnyxTV-ResetBg");
        return t;
    });
    private final AtomicBoolean inspectionInFlight = new AtomicBoolean(false);
    private final Queue<AppTarget> forceStopQueue = new ArrayDeque<>();
    private ResetCallback resetCallback;
    private BtDisconnectCallback btDisconnectCallback;
    private volatile int state = STATE_IDLE;
    private int stoppedCount = 0;
    private volatile AppTarget currentTarget = null;
    private volatile boolean singleAppMode = false;
    private volatile String singleAppLabel = null;
    private volatile String btTargetDeviceName = null;
    private volatile int btScrollAttempts = 0;
    private long availMemBefore = 0L;
    private volatile long lastActionTimeMs = 0L;
    private volatile long lastHomeOverrideMs = 0L;
    private volatile String cachedLabelsLocale = null;
    private volatile String[] cachedForceStopLabels = null;
    private volatile String[] cachedOkLabels = null;
    private volatile String[] cachedYesLabels = null;
    private volatile String[] cachedRemotesLabels = null;
    private volatile String[] cachedDisconnectLabels = null;

    // Pure Onyx fullscreen overlay shown while Force Stop runs underneath
    private WindowManager windowManager;
    private FrameLayout overlayRoot;
    private LinearLayout overlayCenter;
    private TextView overlayStatusView;
    private ObjectAnimator spinnerAnim;

    private static class AppTarget {
        final String pkg;
        final String label;
        AppTarget(String pkg, String label) {
            this.pkg = pkg;
            this.label = label;
        }
    }

    private final Runnable stepTimeout = new Runnable() {
        @Override
        public void run() {
            int cur = state;
            if (cur == STATE_WAIT_APP_INFO || cur == STATE_WAIT_CONFIRM) {
                Log.w(TAG, "Force-stop step timed out in state=" + cur + ", advancing queue");
                advanceQueue();
            } else if (cur == STATE_OPEN_BT_SETTINGS) {
                Log.w(TAG, "Open Remotes & Accessories timed out");
                handler.removeCallbacks(btPollRunnable);
                state = STATE_IDLE;
            } else if (cur == STATE_BT_DISCONNECT_CONFIRM) {
                // On some Android TV builds, clicking Disconnect disconnects immediately without a confirmation dialog
                finishBtDisconnectFlow(true);
            } else if (cur == STATE_BT_DISCONNECT_FIND_MENU
                    || cur == STATE_BT_DISCONNECT_FIND_DEVICE
                    || cur == STATE_BT_DISCONNECT_CLICK_ACTION) {
                Log.w(TAG, "Bluetooth disconnect step timed out in state=" + cur);
                finishBtDisconnectFlow(false);
            }
        }
    };

    private final Runnable btPollRunnable = new Runnable() {
        @Override
        public void run() {
            int cur = state;
            if (cur == STATE_OPEN_BT_SETTINGS
                    || cur == STATE_BT_DISCONNECT_FIND_MENU
                    || cur == STATE_BT_DISCONNECT_FIND_DEVICE
                    || cur == STATE_BT_DISCONNECT_CLICK_ACTION
                    || cur == STATE_BT_DISCONNECT_CONFIRM) {
                inspectBtSettingsWindow(cur);
            }
        }
    };

    public static boolean isReady() {
        return instance != null;
    }

    public static boolean isEnabledInSettings(Context ctx) {
        if (instance != null) return true;
        try {
            String enabled = Settings.Secure.getString(
                ctx.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            );
            if (enabled == null || enabled.isEmpty()) return false;
            String pkg = ctx.getPackageName();
            return enabled.contains(pkg + "/.RemoteButtonService")
                || enabled.contains(pkg + "/com.tvos.launcher.RemoteButtonService");
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean isStockLauncherPackage(String pkg) {
        return PKG_GOOGLE_TV_LAUNCHER.equals(pkg)
            || PKG_ANDROID_TV_LAUNCHER.equals(pkg)
            || PKG_FIRE_TV_LAUNCHER.equals(pkg)
            || PKG_NVIDIA_LAUNCHER.equals(pkg);
    }

    public static void handleAssistTrigger(Context ctx) {
        KeyCaptureListener cap = keyCaptureListener;
        if (cap != null) {
            keyCaptureListener = null;
            new Handler(Looper.getMainLooper()).post(() -> cap.onKeyCaptured(KeyEvent.KEYCODE_ASSIST));
            return;
        }
        String target = OnyxPrefs.getMappedTarget(ctx, KeyEvent.KEYCODE_ASSIST);
        if (target == null || target.isEmpty() || OnyxPrefs.ACTION_REFRESH_PERF.equals(target)) {
            triggerPerformanceReset(null);
            return;
        }
        RemoteButtonService svc = instance;
        if (svc != null) {
            svc.handler.post(() -> svc.launchApp(target));
        } else {
            try {
                PackageManager pm = ctx.getPackageManager();
                Intent intent = pm.getLeanbackLaunchIntentForPackage(target);
                if (intent == null) intent = pm.getLaunchIntentForPackage(target);
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    ctx.startActivity(intent);
                }
            } catch (Exception ignored) {}
        }
    }

    public static boolean triggerPerformanceReset(ResetCallback callback) {
        RemoteButtonService svc = instance;
        if (svc == null) {
            return false;
        }
        svc.startPerformanceReset(callback);
        return true;
    }

    public static boolean triggerSingleAppForceStop(String pkg, String label, ResetCallback callback) {
        RemoteButtonService svc = instance;
        if (svc == null || pkg == null || pkg.isEmpty()) {
            return false;
        }
        svc.startSingleAppForceStop(pkg, label != null ? label : pkg, callback);
        return true;
    }

    public static boolean triggerOpenRemotesAndAccessories() {
        RemoteButtonService svc = instance;
        if (svc == null) {
            return false;
        }
        svc.startOpenRemotesAndAccessories();
        return true;
    }

    public static boolean triggerBluetoothDisconnect(String deviceName, BtDisconnectCallback callback) {
        RemoteButtonService svc = instance;
        if (svc == null || deviceName == null || deviceName.isEmpty()) {
            return false;
        }
        svc.startBluetoothDisconnect(deviceName, callback);
        return true;
    }

    public static boolean returnToHome() {
        RemoteButtonService svc = instance;
        if (svc == null) return false;
        svc.handler.post(() -> {
            try {
                Intent home = new Intent(svc, MainActivity.class);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                svc.startActivity(home);
            } catch (Exception ignored) {}
        });
        return true;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (instance == this) {
            instance = null;
        }
        cancelAll();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        if (instance == this) {
            instance = null;
        }
        cancelAll();
        bgExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {
        cancelAll();
    }

    private void cancelAll() {
        handler.removeCallbacks(stepTimeout);
        handler.removeCallbacks(btPollRunnable);
        forceStopQueue.clear();
        resetCallback = null;
        btDisconnectCallback = null;
        btTargetDeviceName = null;
        state = STATE_IDLE;
        removeOverlayImmediate();
    }

    private void startOpenRemotesAndAccessories() {
        handler.post(() -> {
            if (state != STATE_IDLE) {
                return;
            }
            state = STATE_OPEN_BT_SETTINGS;
            btScrollAttempts = 0;
            lastActionTimeMs = 0L;
            handler.removeCallbacks(stepTimeout);
            handler.removeCallbacks(btPollRunnable);
            handler.postDelayed(stepTimeout, 4000);

            bgExecutor.execute(() -> {
                ensureLocalizedLabels();
                try {
                    Intent settings = new Intent(Settings.ACTION_SETTINGS);
                    settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(settings);
                    handler.postDelayed(btPollRunnable, 320);
                } catch (Exception e) {
                    Log.e(TAG, "Failed opening Settings for Remotes & Accessories", e);
                    handler.post(() -> {
                        handler.removeCallbacks(stepTimeout);
                        state = STATE_IDLE;
                    });
                }
            });
        });
    }

    private void startBluetoothDisconnect(String deviceName, BtDisconnectCallback callback) {
        handler.post(() -> {
            if (state != STATE_IDLE) {
                if (callback != null) callback.onComplete(false);
                return;
            }
            state = STATE_PREPARING;
            btTargetDeviceName = deviceName;
            btDisconnectCallback = callback;
            btScrollAttempts = 0;
            lastActionTimeMs = 0L;
            handler.removeCallbacks(stepTimeout);
            handler.removeCallbacks(btPollRunnable);

            String lang = OnyxPrefs.getLanguage(this);
            showOverlay(
                OnyxStrings.get(lang, "bt_disconnecting"),
                null,
                () -> bgExecutor.execute(() -> {
                    ensureLocalizedLabels();
                    boolean openedSliceDirect = tryOpenRemotesSliceDirect();
                    if (openedSliceDirect) {
                        state = STATE_BT_DISCONNECT_FIND_DEVICE;
                    } else {
                        state = STATE_BT_DISCONNECT_FIND_MENU;
                        try {
                            Intent settings = new Intent(Settings.ACTION_SETTINGS);
                            settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_CLEAR_TASK
                                | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                            startActivity(settings);
                        } catch (Exception e) {
                            Log.e(TAG, "Failed opening Settings for Bluetooth disconnect", e);
                            handler.post(() -> finishBtDisconnectFlow(false));
                            return;
                        }
                    }
                    handler.post(() -> {
                        handler.removeCallbacks(stepTimeout);
                        handler.postDelayed(stepTimeout, 5000);
                        handler.postDelayed(btPollRunnable, 340);
                    });
                })
            );
        });
    }

    private boolean tryOpenRemotesSliceDirect() {
        String sliceUri = null;
        PackageManager pm = getPackageManager();
        if (pm.resolveContentProvider("com.android.tv.settings.accessories.sliceprovider", 0) != null) {
            sliceUri = "content://com.android.tv.settings.accessories.sliceprovider/general";
        } else if (pm.resolveContentProvider("com.google.android.tv.btservices.settings.sliceprovider", 0) != null) {
            sliceUri = "content://com.google.android.tv.btservices.settings.sliceprovider/general";
        }
        if (sliceUri == null) return false;
        try {
            Intent slice = new Intent("android.settings.SLICE_SETTINGS");
            slice.putExtra("slice_uri", sliceUri);
            slice.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TASK
                | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(slice);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void finishBtDisconnectFlow(boolean success) {
        handler.removeCallbacks(stepTimeout);
        handler.removeCallbacks(btPollRunnable);
        state = STATE_IDLE;

        final String targetName = btTargetDeviceName;
        final BtDisconnectCallback cb = btDisconnectCallback;
        btTargetDeviceName = null;
        btDisconnectCallback = null;

        bgExecutor.execute(() -> {
            try {
                Intent home = new Intent(this, MainActivity.class);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(home);
            } catch (Exception ignored) {}
        });

        handler.postDelayed(() -> fadeOutAndRemoveOverlay(() -> {
            if (targetName != null) {
                String lang = OnyxPrefs.getLanguage(RemoteButtonService.this);
                String msg = OnyxStrings.fmt(lang, success ? "bt_disconnected" : "bt_disconnect_failed", targetName);
                Toast.makeText(RemoteButtonService.this, msg, Toast.LENGTH_SHORT).show();
            }
            if (cb != null) {
                cb.onComplete(success);
            }
        }), 520);
    }

    private void startSingleAppForceStop(String pkg, String label, ResetCallback callback) {
        handler.post(() -> {
            if (state != STATE_IDLE) {
                return;
            }
            state = STATE_PREPARING;
            singleAppMode = true;
            singleAppLabel = label;
            resetCallback = callback;
            stoppedCount = 0;
            lastActionTimeMs = 0L;
            forceStopQueue.clear();

            String lang = OnyxPrefs.getLanguage(this);
            showOverlay(
                OnyxStrings.get(lang, "ov_title_single"),
                OnyxStrings.fmt(lang, "ov_stopping", label),
                () -> {
                    bgExecutor.execute(() -> {
                        ensureLocalizedLabels();
                        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                        long availBefore = 0L;
                        if (am != null) {
                            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                            am.getMemoryInfo(mi);
                            availBefore = mi.availMem;
                            try {
                                am.killBackgroundProcesses(pkg);
                            } catch (Exception ignored) {}
                        }
                        availMemBefore = availBefore;
                        handler.post(() -> {
                            if (state != STATE_PREPARING) return;
                            forceStopQueue.add(new AppTarget(pkg, label));
                            advanceQueue();
                        });
                    });
                }
            );
        });
    }

    private void startPerformanceReset(ResetCallback callback) {
        handler.post(() -> {
            if (state != STATE_IDLE) {
                return;
            }
            state = STATE_PREPARING;
            singleAppMode = false;
            singleAppLabel = null;
            resetCallback = callback;
            stoppedCount = 0;
            lastActionTimeMs = 0L;
            forceStopQueue.clear();

            String lang = OnyxPrefs.getLanguage(this);
            showOverlay(
                OnyxStrings.get(lang, "ov_title"),
                null,
                () -> {
                bgExecutor.execute(() -> {
                    ensureLocalizedLabels();
                    ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                    long availBefore = 0L;
                    if (am != null) {
                        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                        am.getMemoryInfo(mi);
                        availBefore = mi.availMem;
                    }
                    availMemBefore = availBefore;

                    List<AppTarget> targets = new ArrayList<>();
                    try {
                        PackageManager pm = getPackageManager();
                        String selfPkg = getPackageName();
                        Set<String> protectedPkgs = OnyxPrefs.getProtectedPackages(RemoteButtonService.this);

                        // 1. Kill cached background processes across non-stopped installed apps
                        List<ApplicationInfo> installed = pm.getInstalledApplications(0);
                        for (ApplicationInfo app : installed) {
                            if ((app.flags & ApplicationInfo.FLAG_STOPPED) != 0) continue;
                            String pkg = app.packageName;
                            if (pkg == null || pkg.equals(selfPkg) || protectedPkgs.contains(pkg)) continue;
                            if (pkg.equals("android")
                                    || pkg.equals("com.android.systemui")
                                    || pkg.equals(PKG_TV_SETTINGS)
                                    || pkg.equals("com.android.bluetooth")
                                    || pkg.equals("com.google.android.bluetooth")
                                    || pkg.contains("tv.remote.service")) {
                                continue;
                            }
                            try {
                                if (am != null) {
                                    am.killBackgroundProcesses(pkg);
                                }
                            } catch (Exception ignored) {}
                        }

                        // 2. Discover active (non-stopped) launchable user apps for full Force Stop
                        Map<String, ResolveInfo> launchable = new LinkedHashMap<>();
                        Intent lb = new Intent(Intent.ACTION_MAIN);
                        lb.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
                        for (ResolveInfo ri : pm.queryIntentActivities(lb, 0)) {
                            launchable.put(ri.activityInfo.packageName, ri);
                        }
                        Intent norm = new Intent(Intent.ACTION_MAIN);
                        norm.addCategory(Intent.CATEGORY_LAUNCHER);
                        for (ResolveInfo ri : pm.queryIntentActivities(norm, 0)) {
                            String pkg = ri.activityInfo.packageName;
                            if (!launchable.containsKey(pkg)) {
                                launchable.put(pkg, ri);
                            }
                        }

                        for (Map.Entry<String, ResolveInfo> entry : launchable.entrySet()) {
                            String pkg = entry.getKey();
                            if (pkg.equals(selfPkg)
                                    || pkg.equals(PKG_TV_SETTINGS)
                                    || protectedPkgs.contains(pkg)
                                    || pkg.equals("me.efesser.flauncher")
                                    || pkg.equals("com.google.android.apps.tv.launcherx")
                                    || pkg.equals("com.google.android.tvlauncher")) {
                                continue;
                            }
                            try {
                                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                                if ((ai.flags & ApplicationInfo.FLAG_STOPPED) == 0) {
                                    String label = entry.getValue().loadLabel(pm).toString();
                                    targets.add(new AppTarget(pkg, label));
                                }
                            } catch (Exception ignored) {}
                        }
                    } catch (Exception ignored) {}

                    handler.post(() -> {
                        if (state != STATE_PREPARING) return;
                        forceStopQueue.addAll(targets);
                        if (forceStopQueue.isEmpty()) {
                            handler.postDelayed(this::finishResetFlow, 260);
                        } else {
                            advanceQueue();
                        }
                    });
                });
            });
        });
    }

    private void advanceQueue() {
        handler.removeCallbacks(stepTimeout);
        AppTarget next = forceStopQueue.poll();
        if (next == null) {
            finishResetFlow();
            return;
        }

        state = STATE_WAIT_APP_INFO;
        currentTarget = next;
        lastActionTimeMs = 0L;
        if (singleAppMode) {
            String lang = OnyxPrefs.getLanguage(this);
            updateOverlayStatus(OnyxStrings.fmt(lang, "ov_stopping", next.label));
        }

        handler.postDelayed(stepTimeout, 2400);
        bgExecutor.execute(() -> {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + next.pkg));
                // CLEAR_TASK ensures Android TV never reuses a stale App Info screen from a previous app
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TASK
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(i);
            } catch (Exception e) {
                Log.e(TAG, "Failed opening App Info for " + next.pkg, e);
                handler.post(this::advanceQueue);
            }
        });
    }

    private void finishResetFlow() {
        handler.removeCallbacks(stepTimeout);
        state = STATE_IDLE;

        final int finalStopped = stoppedCount;
        final ResetCallback cb = resetCallback;
        resetCallback = null;

        // Return cleanly to OnyxTV underneath the overlay on bgExecutor so the spinner UI thread never stalls
        bgExecutor.execute(() -> {
            Intent home = new Intent(this, MainActivity.class);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(home);
        });

        // Allow MainActivity to finish resuming & regain top-app priority before fading out
        handler.postDelayed(() -> {
            bgExecutor.execute(() -> {
                long freedMb = 0L;
                try {
                    ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                    if (am != null) {
                        ActivityManager.MemoryInfo after = new ActivityManager.MemoryInfo();
                        am.getMemoryInfo(after);
                        long delta = after.availMem - availMemBefore;
                        if (delta > 0) {
                            freedMb = Math.round(delta / (1024.0 * 1024.0));
                        }
                    }
                } catch (Exception ignored) {}

                final long finalFreedMb = freedMb;
                final boolean wasSingle = singleAppMode;
                final String targetLabel = singleAppLabel;
                handler.post(() -> fadeOutAndRemoveOverlay(() -> {
                    String lang = OnyxPrefs.getLanguage(RemoteButtonService.this);
                    String msg;
                    if (wasSingle && targetLabel != null) {
                        msg = OnyxStrings.fmt(lang, "ov_single_done", targetLabel);
                    } else if (finalStopped > 0 && finalFreedMb >= 5) {
                        msg = finalStopped == 1
                            ? OnyxStrings.fmt(lang, "ov_done_both_one", finalFreedMb)
                            : OnyxStrings.fmt(lang, "ov_done_both_many", finalStopped, finalFreedMb);
                    } else if (finalStopped > 0) {
                        msg = finalStopped == 1
                            ? OnyxStrings.get(lang, "ov_done_one")
                            : OnyxStrings.fmt(lang, "ov_done_many", finalStopped);
                    } else if (finalFreedMb >= 5) {
                        msg = OnyxStrings.fmt(lang, "toast_cleared_mb", finalFreedMb);
                    } else {
                        msg = OnyxStrings.get(lang, "ov_done_all");
                    }
                    Toast.makeText(RemoteButtonService.this, msg, Toast.LENGTH_SHORT).show();

                    if (cb != null) {
                        cb.onComplete(finalStopped, finalFreedMb);
                    }
                }));
            });
        }, 620);
    }

    // --- PURE ONYX ACCESSIBILITY OVERLAY (zero-FBO 60fps fade & hardware-cached spinner) ---
    private void showOverlay(String titleText, String initialStatus, Runnable onVisible) {
        if (windowManager == null) {
            windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        }
        if (windowManager == null) {
            if (onVisible != null) onVisible.run();
            return;
        }
        removeOverlayImmediate();
        OnyxPrefs.refreshAnimScale(this);

        // hasOverlappingRendering() = false avoids allocating a 1080p offscreen FBO on Mali-G31
        // during both fade-in and fade-out, keeping fades locked at 60fps.
        overlayRoot = new FrameLayout(this) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
        overlayRoot.setBackgroundColor(0xFF0A0B0F);
        overlayRoot.setAlpha(0f);

        LinearLayout center = new LinearLayout(this) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        center.setScaleX(0.95f);
        center.setScaleY(0.95f);
        FrameLayout.LayoutParams centerLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        centerLp.gravity = Gravity.CENTER;

        SpinnerRingView spinner = new SpinnerRingView(this);
        spinner.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        int spinSize = dp(46);
        LinearLayout.LayoutParams spinLp = new LinearLayout.LayoutParams(spinSize, spinSize);
        spinLp.bottomMargin = dp(20);
        center.addView(spinner, spinLp);

        long spinDur = OnyxPrefs.animDuration(1200L);
        spinnerAnim = ObjectAnimator.ofFloat(spinner, "rotation", 0f, 360f);
        spinnerAnim.setDuration(spinDur > 0 ? spinDur : 1200L);
        spinnerAnim.setRepeatCount(ValueAnimator.INFINITE);
        spinnerAnim.setInterpolator(new LinearInterpolator());
        spinnerAnim.start();

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f);
        title.setTypeface(SANS_LIGHT);
        title.setTextColor(0xF5FFFFFF);
        title.setLetterSpacing(-0.01f);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        center.addView(title, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        if (initialStatus != null && !initialStatus.isEmpty()) {
            overlayStatusView = new TextView(this);
            overlayStatusView.setText(initialStatus);
            overlayStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            overlayStatusView.setTypeface(SANS_REGULAR);
            overlayStatusView.setTextColor(0x8AFFFFFF);
            overlayStatusView.setLetterSpacing(0.02f);
            overlayStatusView.setGravity(Gravity.CENTER);
            overlayStatusView.setSingleLine(true);
            // Fixed width prevents setText() status updates from triggering full-overlay relayouts
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                dp(420), ViewGroup.LayoutParams.WRAP_CONTENT
            );
            stLp.topMargin = dp(6);
            center.addView(overlayStatusView, stLp);
        } else {
            overlayStatusView = null;
        }

        overlayCenter = center;
        overlayRoot.addView(center, centerLp);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        );

        try {
            windowManager.addView(overlayRoot, lp);
            final FrameLayout rootRef = overlayRoot;
            final long enterDur = OnyxPrefs.animDuration(280L);
            rootRef.postOnAnimation(() -> {
                if (overlayRoot != rootRef) return;
                center.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(enterDur)
                    .setInterpolator(OVERLAY_ENTER_INTERP)
                    .start();
                rootRef.animate()
                    .alpha(1f)
                    .setDuration(enterDur)
                    .setInterpolator(OVERLAY_ENTER_INTERP)
                    .withEndAction(() -> {
                        if (onVisible != null) onVisible.run();
                    })
                    .start();
            });
        } catch (Exception e) {
            Log.e(TAG, "Unable to attach accessibility overlay", e);
            overlayRoot = null;
            if (onVisible != null) onVisible.run();
        }
    }

    private void updateOverlayStatus(String status) {
        if (overlayStatusView != null) {
            overlayStatusView.setText(status);
        }
    }

    private void fadeOutAndRemoveOverlay(Runnable onDone) {
        final FrameLayout rootToRemove = overlayRoot;
        final LinearLayout centerToFade = overlayCenter;
        final ObjectAnimator spinToStop = spinnerAnim;
        if (rootToRemove == null) {
            if (spinToStop != null) spinToStop.cancel();
            if (onDone != null) onDone.run();
            return;
        }
        overlayRoot = null;
        overlayCenter = null;
        overlayStatusView = null;
        spinnerAnim = null;

        OnyxPrefs.refreshAnimScale(this);
        final long exitDur = OnyxPrefs.animDuration(280L);

        // Mirror enter animation smoothly on VSync: keep spinner rotating until removed,
        // single root alpha fade (no double-alpha cliff) + gentle scale-back.
        rootToRemove.postOnAnimation(() -> {
            if (centerToFade != null) {
                centerToFade.animate().cancel();
                centerToFade.animate()
                    .scaleX(0.95f)
                    .scaleY(0.95f)
                    .setDuration(exitDur)
                    .setInterpolator(OVERLAY_EXIT_INTERP)
                    .start();
            }
            rootToRemove.animate().cancel();
            rootToRemove.animate()
                .alpha(0f)
                .setDuration(exitDur)
                .setInterpolator(OVERLAY_EXIT_INTERP)
                .withEndAction(() -> {
                    if (spinToStop != null) {
                        spinToStop.cancel();
                    }
                    try {
                        if (windowManager != null) {
                            windowManager.removeView(rootToRemove);
                        }
                    } catch (Exception ignored) {}
                    if (onDone != null) onDone.run();
                })
                .start();
        });
    }

    private void removeOverlayImmediate() {
        if (spinnerAnim != null) {
            spinnerAnim.cancel();
            spinnerAnim = null;
        }
        if (overlayRoot != null) {
            try {
                if (windowManager != null) {
                    windowManager.removeView(overlayRoot);
                }
            } catch (Exception ignored) {}
            overlayRoot = null;
            overlayCenter = null;
            overlayStatusView = null;
        }
    }

    // --- ACCESSIBILITY FORCE-STOP, BLUETOOTH SETTINGS & ZERO-ADB HOME OVERRIDE ---
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        CharSequence pkgCs = event.getPackageName();
        if (pkgCs == null) return;
        String pkg = pkgCs.toString();

        final int curState = state;
        if (curState == STATE_IDLE) {
            if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    && isStockLauncherPackage(pkg)
                    && OnyxPrefs.isOverrideHomeEnabled(this)) {
                CharSequence clsCs = event.getClassName();
                String cls = clsCs != null ? clsCs.toString() : "";
                if (!cls.contains("Dialog") && !cls.contains("Popup")) {
                    long now = SystemClock.uptimeMillis();
                    if (now - lastHomeOverrideMs >= 350L) {
                        lastHomeOverrideMs = now;
                        returnToHome();
                    }
                }
            }
            return;
        }
        if (curState == STATE_PREPARING) return;
        if (!PKG_TV_SETTINGS.equals(pkg)) return;

        if (curState == STATE_OPEN_BT_SETTINGS
                || curState == STATE_BT_DISCONNECT_FIND_MENU
                || curState == STATE_BT_DISCONNECT_FIND_DEVICE
                || curState == STATE_BT_DISCONNECT_CLICK_ACTION
                || curState == STATE_BT_DISCONNECT_CONFIRM) {
            inspectBtSettingsWindow(curState);
            return;
        }

        if (curState != STATE_WAIT_APP_INFO && curState != STATE_WAIT_CONFIRM) return;

        final long now = System.currentTimeMillis();
        if (now - lastActionTimeMs < 160) return;

        // Avoid queuing overlapping cross-process AccessibilityNodeInfo tree queries
        if (!inspectionInFlight.compareAndSet(false, true)) return;

        final AppTarget targetSnapshot = currentTarget;
        bgExecutor.execute(() -> {
            try {
                if (state != curState) return;
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root == null) return;

                try {
                    if (curState == STATE_WAIT_APP_INFO) {
                        // Guard: confirm the displayed App Info screen matches our current target package
                        if (targetSnapshot != null) {
                            AccessibilityNodeInfo pkgMatch = findExactTextNode(root, targetSnapshot.pkg);
                            AccessibilityNodeInfo lblMatch = pkgMatch == null ? findExactTextNode(root, targetSnapshot.label) : null;
                            boolean matched = pkgMatch != null || lblMatch != null;
                            if (pkgMatch != null) pkgMatch.recycle();
                            if (lblMatch != null) lblMatch.recycle();
                            if (!matched) {
                                return;
                            }
                        }
                        AccessibilityNodeInfo forceStopNode = findAnyTextNode(root, getForceStopLabels());
                        if (forceStopNode != null) {
                            AccessibilityNodeInfo target = findClickableAncestor(forceStopNode);
                            boolean clickableReady = forceStopNode.isEnabled() && target != null
                                && target.isEnabled() && target.isFocusable();
                            if (!clickableReady) {
                                recycleNodes(forceStopNode, target);
                                lastActionTimeMs = System.currentTimeMillis();
                                handler.post(this::advanceQueue);
                                return;
                            }
                            lastActionTimeMs = System.currentTimeMillis();
                            state = STATE_WAIT_CONFIRM;
                            handler.removeCallbacks(stepTimeout);
                            handler.postDelayed(stepTimeout, 1800);
                            target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                            recycleNodes(forceStopNode, target);
                        }
                    } else if (curState == STATE_WAIT_CONFIRM) {
                        AccessibilityNodeInfo okNode = findAnyTextNode(root, getOkLabels());
                        if (okNode != null) {
                            AccessibilityNodeInfo target = findClickableAncestor(okNode);
                            if (target != null && target.isEnabled()) {
                                lastActionTimeMs = System.currentTimeMillis();
                                stoppedCount++;
                                state = STATE_PREPARING; // pause event handling while advancing
                                handler.removeCallbacks(stepTimeout);
                                target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                                handler.postDelayed(this::advanceQueue, 240);
                            }
                            recycleNodes(okNode, target);
                        }
                    }
                } finally {
                    root.recycle();
                }
            } finally {
                inspectionInFlight.set(false);
            }
        });
    }

    private void inspectBtSettingsWindow(final int curState) {
        final long now = System.currentTimeMillis();
        if (now - lastActionTimeMs < 180) return;
        if (!inspectionInFlight.compareAndSet(false, true)) return;

        final String targetDevice = btTargetDeviceName;
        bgExecutor.execute(() -> {
            try {
                if (state != curState) return;
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root == null) {
                    scheduleBtPollIfActive(curState, 220);
                    return;
                }
                try {
                    if (curState == STATE_OPEN_BT_SETTINGS || curState == STATE_BT_DISCONNECT_FIND_MENU) {
                        AccessibilityNodeInfo remotesNode = findNonHeaderTextNode(root, getRemotesAccessoriesLabels());
                        if (remotesNode != null) {
                            AccessibilityNodeInfo clickable = findClickableAncestor(remotesNode);
                            if (clickable != null && clickable.isEnabled()) {
                                lastActionTimeMs = System.currentTimeMillis();
                                btScrollAttempts = 0;
                                clickable.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                                clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                                recycleNodes(remotesNode, clickable);
                                if (curState == STATE_OPEN_BT_SETTINGS) {
                                    handler.removeCallbacks(stepTimeout);
                                    handler.removeCallbacks(btPollRunnable);
                                    state = STATE_IDLE;
                                } else {
                                    state = STATE_BT_DISCONNECT_FIND_DEVICE;
                                    handler.removeCallbacks(stepTimeout);
                                    handler.postDelayed(stepTimeout, 3500);
                                    scheduleBtPollIfActive(STATE_BT_DISCONNECT_FIND_DEVICE, 260);
                                }
                                return;
                            }
                            recycleNodes(remotesNode, clickable);
                        }
                        // Check if already on Remotes & Accessories page
                        if (hasDecorTitleMatching(root, getRemotesAccessoriesLabels())) {
                            if (curState == STATE_OPEN_BT_SETTINGS) {
                                handler.removeCallbacks(stepTimeout);
                                handler.removeCallbacks(btPollRunnable);
                                state = STATE_IDLE;
                            } else {
                                btScrollAttempts = 0;
                                state = STATE_BT_DISCONNECT_FIND_DEVICE;
                                scheduleBtPollIfActive(STATE_BT_DISCONNECT_FIND_DEVICE, 180);
                            }
                            return;
                        }
                        // Scroll Settings frame1 list down to reveal "Remotes & Accessories"
                        if (btScrollAttempts < 12 && scrollSettingsPanel(root, true)) {
                            btScrollAttempts++;
                            lastActionTimeMs = System.currentTimeMillis();
                            scheduleBtPollIfActive(curState, 180);
                        } else {
                            scheduleBtPollIfActive(curState, 220);
                        }
                    } else if (curState == STATE_BT_DISCONNECT_FIND_DEVICE) {
                        if (targetDevice == null || targetDevice.isEmpty()) {
                            handler.post(() -> finishBtDisconnectFlow(false));
                            return;
                        }
                        AccessibilityNodeInfo devNode = findNonHeaderExactTextNode(root, targetDevice);
                        if (devNode != null) {
                            AccessibilityNodeInfo clickable = findClickableAncestor(devNode);
                            if (clickable != null && clickable.isEnabled()) {
                                lastActionTimeMs = System.currentTimeMillis();
                                btScrollAttempts = 0;
                                state = STATE_BT_DISCONNECT_CLICK_ACTION;
                                handler.removeCallbacks(stepTimeout);
                                handler.postDelayed(stepTimeout, 3000);
                                clickable.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                                clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                                recycleNodes(devNode, clickable);
                                scheduleBtPollIfActive(STATE_BT_DISCONNECT_CLICK_ACTION, 260);
                                return;
                            }
                            recycleNodes(devNode, clickable);
                        }
                        if (hasDecorTitleMatching(root, getRemotesAccessoriesLabels())
                                && btScrollAttempts < 10
                                && scrollRemotesPanel(root)) {
                            btScrollAttempts++;
                            lastActionTimeMs = System.currentTimeMillis();
                            scheduleBtPollIfActive(curState, 180);
                        } else {
                            scheduleBtPollIfActive(curState, 220);
                        }
                    } else if (curState == STATE_BT_DISCONNECT_CLICK_ACTION) {
                        AccessibilityNodeInfo discNode = findNonHeaderTextNode(root, getDisconnectLabels());
                        if (discNode != null) {
                            AccessibilityNodeInfo clickable = findClickableAncestor(discNode);
                            if (clickable != null && clickable.isEnabled()) {
                                lastActionTimeMs = System.currentTimeMillis();
                                state = STATE_BT_DISCONNECT_CONFIRM;
                                handler.removeCallbacks(stepTimeout);
                                // Short confirm window: if Android 14 disconnects immediately without a Yes/OK dialog,
                                // stepTimeout in STATE_BT_DISCONNECT_CONFIRM completes cleanly as success.
                                handler.postDelayed(stepTimeout, 900);
                                clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                                recycleNodes(discNode, clickable);
                                scheduleBtPollIfActive(STATE_BT_DISCONNECT_CONFIRM, 240);
                                return;
                            }
                            recycleNodes(discNode, clickable);
                        }
                        scheduleBtPollIfActive(curState, 240);
                    } else if (curState == STATE_BT_DISCONNECT_CONFIRM) {
                        AccessibilityNodeInfo yesNode = findNonHeaderTextNode(root, getYesLabels());
                        if (yesNode != null) {
                            AccessibilityNodeInfo clickable = findClickableAncestor(yesNode);
                            if (clickable != null && clickable.isEnabled()) {
                                lastActionTimeMs = System.currentTimeMillis();
                                state = STATE_PREPARING;
                                handler.removeCallbacks(stepTimeout);
                                handler.removeCallbacks(btPollRunnable);
                                clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                                recycleNodes(yesNode, clickable);
                                handler.postDelayed(() -> finishBtDisconnectFlow(true), 320);
                                return;
                            }
                            recycleNodes(yesNode, clickable);
                        }
                        scheduleBtPollIfActive(curState, 220);
                    }
                } finally {
                    root.recycle();
                }
            } finally {
                inspectionInFlight.set(false);
            }
        });
    }

    private void scheduleBtPollIfActive(int expectedState, long delayMs) {
        handler.removeCallbacks(btPollRunnable);
        if (state == expectedState) {
            handler.postDelayed(btPollRunnable, delayMs);
        }
    }

    private boolean hasDecorTitleMatching(AccessibilityNodeInfo root, String[] candidates) {
        List<AccessibilityNodeInfo> titles = root.findAccessibilityNodeInfosByViewId("com.android.tv.settings:id/decor_title");
        if (titles == null) return false;
        boolean matched = false;
        for (AccessibilityNodeInfo t : titles) {
            if (t == null) continue;
            if (!matched && t.getText() != null) {
                String txt = t.getText().toString().trim();
                for (String c : candidates) {
                    if (c != null && c.equalsIgnoreCase(txt)) {
                        matched = true;
                        break;
                    }
                }
            }
            t.recycle();
        }
        return matched;
    }

    private boolean scrollRemotesPanel(AccessibilityNodeInfo root) {
        String[] frameIds = {
            "com.android.tv.settings:id/frame2",
            "com.android.tv.settings:id/frame1"
        };
        for (String fid : frameIds) {
            List<AccessibilityNodeInfo> frames = root.findAccessibilityNodeInfosByViewId(fid);
            if (frames != null) {
                boolean scrolled = false;
                for (AccessibilityNodeInfo frame : frames) {
                    if (frame == null) continue;
                    if (!scrolled && hasDecorTitleMatching(frame, getRemotesAccessoriesLabels())) {
                        scrolled = scrollFirstListIn(frame);
                    }
                    frame.recycle();
                }
                if (scrolled) return true;
            }
        }
        return scrollFirstListIn(root);
    }

    private boolean scrollSettingsPanel(AccessibilityNodeInfo root, boolean preferFrame1) {
        if (preferFrame1) {
            List<AccessibilityNodeInfo> frames = root.findAccessibilityNodeInfosByViewId("com.android.tv.settings:id/frame1");
            if (frames != null) {
                boolean scrolled = false;
                for (AccessibilityNodeInfo frame : frames) {
                    if (frame == null) continue;
                    if (!scrolled) {
                        scrolled = scrollFirstListIn(frame);
                    }
                    frame.recycle();
                }
                if (scrolled) return true;
            }
        }
        return scrollFirstListIn(root);
    }

    private boolean scrollFirstListIn(AccessibilityNodeInfo container) {
        List<AccessibilityNodeInfo> lists = container.findAccessibilityNodeInfosByViewId("com.android.tv.settings:id/list");
        if (lists != null) {
            boolean scrolled = false;
            for (AccessibilityNodeInfo list : lists) {
                if (list == null) continue;
                if (!scrolled && list.isScrollable()) {
                    // On Leanback VerticalGridView, focusing the bottom visible item centers it
                    // immediately (revealing below-the-fold items in 1 jump); fall back to scroll actions.
                    if (btScrollAttempts == 0) {
                        int childCount = list.getChildCount();
                        for (int i = childCount - 1; i >= 0; i--) {
                            AccessibilityNodeInfo child = list.getChild(i);
                            if (child == null) continue;
                            boolean canFocus = child.isFocusable() && !child.isFocused();
                            if (canFocus) {
                                scrolled = child.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                            }
                            child.recycle();
                            if (scrolled) break;
                        }
                    }
                    if (!scrolled) {
                        scrolled = list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                    }
                    if (!scrolled) {
                        scrolled = list.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.getId());
                    }
                }
                list.recycle();
            }
            if (scrolled) return true;
        }
        return false;
    }

    private AccessibilityNodeInfo findNonHeaderTextNode(AccessibilityNodeInfo root, String[] candidates) {
        if (candidates == null) return null;
        for (String text : candidates) {
            if (text == null || text.isEmpty()) continue;
            AccessibilityNodeInfo match = findNonHeaderExactTextNode(root, text);
            if (match != null) return match;
        }
        return null;
    }

    private AccessibilityNodeInfo findNonHeaderExactTextNode(AccessibilityNodeInfo root, String exactText) {
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(exactText);
        if (matches == null) return null;
        AccessibilityNodeInfo found = null;
        for (AccessibilityNodeInfo node : matches) {
            if (node == null) continue;
            if (found == null) {
                String rid = node.getViewIdResourceName();
                boolean isHeader = "com.android.tv.settings:id/decor_title".equals(rid);
                CharSequence t = node.getText();
                if (!isHeader && t != null && exactText.equalsIgnoreCase(t.toString().trim())) {
                    found = node;
                    continue;
                }
            }
            node.recycle();
        }
        return found;
    }

    private void ensureLocalizedLabels() {
        String locTag = Locale.getDefault().toLanguageTag();
        if (locTag.equals(cachedLabelsLocale)
                && cachedForceStopLabels != null
                && cachedOkLabels != null
                && cachedYesLabels != null
                && cachedRemotesLabels != null
                && cachedDisconnectLabels != null) {
            return;
        }
        android.content.res.Resources tvRes = null;
        try {
            tvRes = getPackageManager().getResourcesForApplication(PKG_TV_SETTINGS);
        } catch (Exception ignored) {}

        List<String> fs = new ArrayList<>();
        addTvString(tvRes, fs, "device_apps_app_management_force_stop");
        addTvString(tvRes, fs, "force_stop");
        for (String s : OnyxStrings.FORCE_STOP_LABELS) {
            if (!fs.contains(s)) fs.add(s);
        }
        cachedForceStopLabels = fs.toArray(new String[0]);

        List<String> ok = new ArrayList<>();
        try {
            ok.add(getString(android.R.string.ok));
        } catch (Exception ignored) {}
        for (String s : OnyxStrings.OK_LABELS) {
            if (!ok.contains(s)) ok.add(s);
        }
        cachedOkLabels = ok.toArray(new String[0]);

        List<String> yes = new ArrayList<>();
        try { yes.add(getString(android.R.string.yes)); } catch (Exception ignored) {}
        try { yes.add(getString(android.R.string.ok)); } catch (Exception ignored) {}
        addTvString(tvRes, yes, "general_action_yes");
        addTvString(tvRes, yes, "settings_yes");
        addTvString(tvRes, yes, "bluetooth_disconnect_confirm");
        for (String s : OnyxStrings.YES_LABELS) {
            if (!yes.contains(s)) yes.add(s);
        }
        cachedYesLabels = yes.toArray(new String[0]);

        List<String> rem = new ArrayList<>();
        addTvString(tvRes, rem, "connected_devices_slice_pref_title");
        addTvString(tvRes, rem, "accessories_category_title");
        addTvString(tvRes, rem, "system_accessories");
        for (String s : OnyxStrings.REMOTES_ACCESSORIES_LABELS) {
            if (!rem.contains(s)) rem.add(s);
        }
        cachedRemotesLabels = rem.toArray(new String[0]);

        List<String> disc = new ArrayList<>();
        addTvString(tvRes, disc, "bluetooth_disconnect_action_title");
        addTvString(tvRes, disc, "bluetooth_disconnect");
        for (String s : OnyxStrings.BT_DISCONNECT_LABELS) {
            if (!disc.contains(s)) disc.add(s);
        }
        cachedDisconnectLabels = disc.toArray(new String[0]);
        cachedLabelsLocale = locTag;
    }

    private static void addTvString(android.content.res.Resources res, List<String> out, String name) {
        if (res == null) return;
        try {
            int id = res.getIdentifier(name, "string", PKG_TV_SETTINGS);
            if (id != 0) {
                String v = res.getString(id);
                if (v != null && !v.trim().isEmpty() && !out.contains(v)) {
                    out.add(v);
                }
            }
        } catch (Exception ignored) {}
    }

    private String[] getForceStopLabels() {
        if (cachedForceStopLabels == null) ensureLocalizedLabels();
        return cachedForceStopLabels;
    }

    private String[] getOkLabels() {
        if (cachedOkLabels == null) ensureLocalizedLabels();
        return cachedOkLabels;
    }

    private String[] getYesLabels() {
        if (cachedYesLabels == null) ensureLocalizedLabels();
        return cachedYesLabels;
    }

    private String[] getRemotesAccessoriesLabels() {
        if (cachedRemotesLabels == null) ensureLocalizedLabels();
        return cachedRemotesLabels;
    }

    private String[] getDisconnectLabels() {
        if (cachedDisconnectLabels == null) ensureLocalizedLabels();
        return cachedDisconnectLabels;
    }

    private AccessibilityNodeInfo findAnyTextNode(AccessibilityNodeInfo root, String[] candidates) {
        if (candidates == null) return null;
        for (String text : candidates) {
            if (text == null || text.isEmpty()) continue;
            AccessibilityNodeInfo match = findExactTextNode(root, text);
            if (match != null) return match;
        }
        return null;
    }

    private AccessibilityNodeInfo findExactTextNode(AccessibilityNodeInfo root, String exactText) {
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(exactText);
        if (matches == null) return null;
        AccessibilityNodeInfo found = null;
        for (AccessibilityNodeInfo node : matches) {
            if (node == null) continue;
            if (found == null) {
                CharSequence t = node.getText();
                if (t != null && exactText.equalsIgnoreCase(t.toString().trim())) {
                    found = node;
                    continue;
                }
            }
            node.recycle();
        }
        return found;
    }

    private AccessibilityNodeInfo findClickableAncestor(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo cur = node;
        int depth = 0;
        while (cur != null && depth < 6) {
            if (cur.isClickable()) {
                return cur;
            }
            AccessibilityNodeInfo parent = cur.getParent();
            if (cur != node) {
                cur.recycle();
            }
            cur = parent;
            depth++;
        }
        if (cur != null && cur != node) {
            cur.recycle();
        }
        return node;
    }

    private static void recycleNodes(AccessibilityNodeInfo a, AccessibilityNodeInfo b) {
        if (b != null && b != a) {
            b.recycle();
        }
        if (a != null) {
            a.recycle();
        }
    }

    // --- HARDWARE REMOTE BUTTON REMAPPING ---
    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int action = event.getAction();

        // Key-capture mode for "+ Remap a Remote Button" in OnyxTV Settings
        KeyCaptureListener cap = keyCaptureListener;
        if (cap != null) {
            if (code == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_UP) {
                    keyCaptureListener = null;
                    handler.post(cap::onCaptureCancelled);
                }
                return true;
            }
            if (isReservedNavigationKey(code)) {
                return false;
            }
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                keyCaptureListener = null;
                final int capturedCode = code;
                handler.post(() -> cap.onKeyCaptured(capturedCode));
            }
            return true;
        }

        // Chromecast Voice Remote (G9N9N): Assistant/Voice button -> user mapping or default Performance Reset
        if (code == KeyEvent.KEYCODE_ASSIST
                || code == KeyEvent.KEYCODE_VOICE_ASSIST) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                Log.i(TAG, "Assistant button pressed (keyCode=" + code + ")");
                handleAssistTrigger(this);
            }
            return true;
        }

        // Generic user-configured remote button shortcuts (zero-allocation cached lookup)
        String targetPkg = OnyxPrefs.getMappedTarget(this, code);
        if (targetPkg != null && !targetPkg.isEmpty()) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                if (OnyxPrefs.ACTION_REFRESH_PERF.equals(targetPkg)) {
                    startPerformanceReset(null);
                } else {
                    launchApp(targetPkg);
                }
            }
            return true;
        }

        return false;
    }

    private static boolean isReservedNavigationKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_HOME:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_POWER:
            case KeyEvent.KEYCODE_SLEEP:
            case KeyEvent.KEYCODE_WAKEUP:
                return true;
            default:
                return false;
        }
    }

    private void launchApp(String pkg) {
        PackageManager pm = getPackageManager();
        Intent intent = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (intent == null) {
            intent = pm.getLaunchIntentForPackage(pkg);
        }
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(intent);
        } else {
            String lang = OnyxPrefs.getLanguage(this);
            Toast.makeText(this, OnyxStrings.fmt(lang, "toast_not_installed", pkg), Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()
        ));
    }

    /**
     * Minimalist Apple-style thin monochrome spinner ring for the Onyx overlay.
     */
    private static class SpinnerRingView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        SpinnerRingView(Context context) {
            super(context);
            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setColor(0x22FFFFFF);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setColor(0xE8FFFFFF);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            float stroke = Math.max(3f, Math.min(w, h) * 0.085f);
            trackPaint.setStrokeWidth(stroke);
            arcPaint.setStrokeWidth(stroke);
            float pad = stroke * 0.7f;
            oval.set(pad, pad, w - pad, h - pad);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawOval(oval, trackPaint);
            canvas.drawArc(oval, -90f, 105f, false, arcPaint);
        }
    }
}
