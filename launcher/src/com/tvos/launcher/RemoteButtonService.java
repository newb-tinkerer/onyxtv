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
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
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
    private static final Typeface SANS_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface SANS_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    private static final int STATE_IDLE = 0;
    private static final int STATE_PREPARING = 1;
    private static final int STATE_WAIT_APP_INFO = 2;
    private static final int STATE_WAIT_CONFIRM = 3;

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
    private volatile int state = STATE_IDLE;
    private int stoppedCount = 0;
    private volatile AppTarget currentTarget = null;
    private volatile boolean singleAppMode = false;
    private volatile String singleAppLabel = null;
    private long availMemBefore = 0L;
    private volatile long lastActionTimeMs = 0L;
    private volatile String cachedLabelsLocale = null;
    private volatile String[] cachedForceStopLabels = null;
    private volatile String[] cachedOkLabels = null;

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
            if (state == STATE_WAIT_APP_INFO || state == STATE_WAIT_CONFIRM) {
                Log.w(TAG, "Force-stop step timed out in state=" + state + ", advancing queue");
                advanceQueue();
            }
        }
    };

    public static boolean isReady() {
        return instance != null;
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
        forceStopQueue.clear();
        resetCallback = null;
        state = STATE_IDLE;
        removeOverlayImmediate();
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
                OnyxStrings.get(lang, "ov_clearing"),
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
        String lang = OnyxPrefs.getLanguage(this);
        updateOverlayStatus(OnyxStrings.fmt(lang, "ov_stopping", next.label));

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
        }, 560);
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
        center.setScaleX(0.96f);
        center.setScaleY(0.96f);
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

        spinnerAnim = ObjectAnimator.ofFloat(spinner, "rotation", 0f, 360f);
        spinnerAnim.setDuration(1300);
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
        center.addView(title);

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
            DecelerateInterpolator interp = new DecelerateInterpolator(1.6f);
            center.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220)
                .setInterpolator(interp)
                .start();
            overlayRoot.animate()
                .alpha(1f)
                .setDuration(220)
                .setInterpolator(interp)
                .withEndAction(() -> {
                    if (onVisible != null) onVisible.run();
                })
                .start();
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
        if (rootToRemove == null) {
            if (onDone != null) onDone.run();
            return;
        }
        overlayRoot = null;
        overlayCenter = null;
        overlayStatusView = null;

        // Stop spinner before fade starts so both animations run 100% on RenderThread
        // without any mid-fade UI thread callback hitch.
        if (spinnerAnim != null) {
            spinnerAnim.cancel();
            spinnerAnim = null;
        }

        DecelerateInterpolator interp = new DecelerateInterpolator(1.8f);
        if (centerToFade != null) {
            centerToFade.animate()
                .alpha(0f)
                .scaleX(0.95f)
                .scaleY(0.95f)
                .setDuration(240)
                .setInterpolator(interp)
                .start();
        }
        rootToRemove.animate()
            .alpha(0f)
            .setStartDelay(40)
            .setDuration(380)
            .setInterpolator(interp)
            .withEndAction(() -> {
                try {
                    if (windowManager != null) {
                        windowManager.removeView(rootToRemove);
                    }
                } catch (Exception ignored) {}
                if (onDone != null) onDone.run();
            })
            .start();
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

    // --- ACCESSIBILITY FORCE-STOP AUTOMATION (offloaded to bgExecutor so spinner stays 60fps) ---
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        final int curState = state;
        if ((curState != STATE_WAIT_APP_INFO && curState != STATE_WAIT_CONFIRM) || event == null) return;
        CharSequence pkgCs = event.getPackageName();
        if (pkgCs == null || !PKG_TV_SETTINGS.equals(pkgCs.toString())) return;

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

    private void ensureLocalizedLabels() {
        String locTag = Locale.getDefault().toLanguageTag();
        if (locTag.equals(cachedLabelsLocale)
                && cachedForceStopLabels != null
                && cachedOkLabels != null) {
            return;
        }
        List<String> fs = new ArrayList<>();
        try {
            android.content.res.Resources res = getPackageManager().getResourcesForApplication(PKG_TV_SETTINGS);
            int id = res.getIdentifier("device_apps_app_management_force_stop", "string", PKG_TV_SETTINGS);
            if (id != 0) fs.add(res.getString(id));
            int id2 = res.getIdentifier("force_stop", "string", PKG_TV_SETTINGS);
            if (id2 != 0) fs.add(res.getString(id2));
        } catch (Exception ignored) {}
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
        cachedLabelsLocale = locTag;
    }

    private String[] getForceStopLabels() {
        if (cachedForceStopLabels == null) ensureLocalizedLabels();
        return cachedForceStopLabels;
    }

    private String[] getOkLabels() {
        if (cachedOkLabels == null) ensureLocalizedLabels();
        return cachedOkLabels;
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
