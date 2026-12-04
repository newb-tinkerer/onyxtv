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
import java.util.Map;
import java.util.Queue;

/**
 * Featherweight accessibility service running in OnyxTV's own process (~0 extra RAM).
 * 1. Remaps Chromecast remote YouTube -> YouTube, Netflix -> Jellyfin,
 *    and the Assistant/Voice button -> Full Performance Reset (Force Stop + RAM clean).
 * 2. Covers Android TV's App Info -> Force Stop -> OK flow with a sleek Pure Onyx accessibility overlay
 *    so the process is visually seamless.
 */
public class RemoteButtonService extends AccessibilityService {

    public interface ResetCallback {
        void onComplete(int stoppedCount, long freedMb);
    }

    private static final String TAG = "OnyxTV_Key";
    private static final String PKG_YOUTUBE = "com.google.android.youtube.tv";
    private static final String PKG_JELLYFIN = "org.jellyfin.androidtv";
    private static final String PKG_TV_SETTINGS = "com.android.tv.settings";

    private static final int STATE_IDLE = 0;
    private static final int STATE_PREPARING = 1;
    private static final int STATE_WAIT_APP_INFO = 2;
    private static final int STATE_WAIT_CONFIRM = 3;

    private static volatile RemoteButtonService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Queue<AppTarget> forceStopQueue = new ArrayDeque<>();
    private ResetCallback resetCallback;
    private int state = STATE_IDLE;
    private int stoppedCount = 0;
    private AppTarget currentTarget = null;
    private long availMemBefore = 0L;
    private long lastActionTimeMs = 0L;

    // Pure Onyx fullscreen overlay shown while Force Stop runs underneath
    private WindowManager windowManager;
    private FrameLayout overlayRoot;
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

    public static boolean triggerPerformanceReset(ResetCallback callback) {
        RemoteButtonService svc = instance;
        if (svc == null) {
            return false;
        }
        svc.startPerformanceReset(callback);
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

    private void startPerformanceReset(ResetCallback callback) {
        handler.post(() -> {
            if (state != STATE_IDLE) {
                return;
            }
            state = STATE_PREPARING;
            resetCallback = callback;
            stoppedCount = 0;
            lastActionTimeMs = 0L;
            forceStopQueue.clear();

            showOverlay("Clearing background memory…", () -> {
                new Thread(() -> {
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

                        // 1. Kill cached background processes across installed apps
                        List<ApplicationInfo> installed = pm.getInstalledApplications(0);
                        for (ApplicationInfo app : installed) {
                            String pkg = app.packageName;
                            if (pkg == null || pkg.equals(selfPkg)) continue;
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
                }).start();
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
        updateOverlayStatus("Stopping " + next.label + "…");

        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + next.pkg));
            // CLEAR_TASK ensures Android TV never reuses a stale App Info screen from a previous app
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TASK
                | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(i);
            handler.postDelayed(stepTimeout, 2400);
        } catch (Exception e) {
            Log.e(TAG, "Failed opening App Info for " + next.pkg, e);
            advanceQueue();
        }
    }

    private void finishResetFlow() {
        handler.removeCallbacks(stepTimeout);
        state = STATE_IDLE;

        // Return cleanly to OnyxTV underneath the overlay before fading it out
        Intent home = new Intent(this, MainActivity.class);
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
            | Intent.FLAG_ACTIVITY_SINGLE_TOP
            | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        startActivity(home);

        final int finalStopped = stoppedCount;
        final ResetCallback cb = resetCallback;
        resetCallback = null;

        handler.postDelayed(() -> {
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
            fadeOutAndRemoveOverlay(() -> {
                String msg;
                if (finalStopped > 0 && finalFreedMb >= 5) {
                    msg = "Force stopped " + finalStopped + (finalStopped == 1 ? " app" : " apps")
                        + " • Freed " + finalFreedMb + " MB";
                } else if (finalStopped > 0) {
                    msg = "Force stopped " + finalStopped + (finalStopped == 1 ? " app" : " apps");
                } else if (finalFreedMb >= 5) {
                    msg = "Processes cleared • Freed " + finalFreedMb + " MB";
                } else {
                    msg = "All apps stopped • Performance refreshed";
                }
                Toast.makeText(RemoteButtonService.this, msg, Toast.LENGTH_SHORT).show();

                if (cb != null) {
                    cb.onComplete(finalStopped, finalFreedMb);
                }
            });
        }, 260);
    }

    // --- PURE ONYX ACCESSIBILITY OVERLAY (60fps hardware-layered fade) ---
    private void showOverlay(String initialStatus, Runnable onVisible) {
        if (windowManager == null) {
            windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        }
        if (windowManager == null) {
            if (onVisible != null) onVisible.run();
            return;
        }
        removeOverlayImmediate();

        overlayRoot = new FrameLayout(this);
        overlayRoot.setBackgroundColor(0xFF0A0B0F);
        overlayRoot.setAlpha(0f);
        overlayRoot.setLayerType(View.LAYER_TYPE_HARDWARE, null);

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        center.setScaleX(0.96f);
        center.setScaleY(0.96f);
        FrameLayout.LayoutParams centerLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        centerLp.gravity = Gravity.CENTER;

        SpinnerRingView spinner = new SpinnerRingView(this);
        int spinSize = dp(46);
        LinearLayout.LayoutParams spinLp = new LinearLayout.LayoutParams(spinSize, spinSize);
        spinLp.bottomMargin = dp(20);
        center.addView(spinner, spinLp);

        spinnerAnim = ObjectAnimator.ofFloat(spinner, "rotation", 0f, 360f);
        spinnerAnim.setDuration(900);
        spinnerAnim.setRepeatCount(ValueAnimator.INFINITE);
        spinnerAnim.setInterpolator(new LinearInterpolator());
        spinnerAnim.start();

        TextView title = new TextView(this);
        title.setText("Refreshing Performance");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setTextColor(0xF5FFFFFF);
        title.setLetterSpacing(-0.01f);
        title.setGravity(Gravity.CENTER);
        center.addView(title);

        overlayStatusView = new TextView(this);
        overlayStatusView.setText(initialStatus);
        overlayStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        overlayStatusView.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        overlayStatusView.setTextColor(0x8AFFFFFF);
        overlayStatusView.setLetterSpacing(0.02f);
        overlayStatusView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        stLp.topMargin = dp(6);
        center.addView(overlayStatusView, stLp);

        overlayRoot.addView(center, centerLp);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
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
        if (rootToRemove == null) {
            if (onDone != null) onDone.run();
            return;
        }
        overlayRoot = null;
        overlayStatusView = null;

        rootToRemove.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        rootToRemove.animate()
            .alpha(0f)
            .setDuration(260)
            .setInterpolator(new DecelerateInterpolator(1.5f))
            .withEndAction(() -> {
                if (spinnerAnim != null) {
                    spinnerAnim.cancel();
                    spinnerAnim = null;
                }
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
            overlayStatusView = null;
        }
    }

    // --- ACCESSIBILITY FORCE-STOP AUTOMATION ---
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if ((state != STATE_WAIT_APP_INFO && state != STATE_WAIT_CONFIRM) || event == null) return;
        CharSequence pkgCs = event.getPackageName();
        if (pkgCs == null || !PKG_TV_SETTINGS.equals(pkgCs.toString())) return;

        long now = System.currentTimeMillis();
        if (now - lastActionTimeMs < 160) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;

        try {
            if (state == STATE_WAIT_APP_INFO) {
                // Guard: confirm the displayed App Info screen matches our current target package
                if (currentTarget != null && findExactTextNode(root, currentTarget.pkg) == null
                        && findExactTextNode(root, currentTarget.label) == null) {
                    return;
                }
                AccessibilityNodeInfo forceStopNode = findExactTextNode(root, "Force stop");
                if (forceStopNode != null) {
                    AccessibilityNodeInfo target = findClickableAncestor(forceStopNode);
                    if (!forceStopNode.isEnabled() || target == null || !target.isEnabled() || !target.isFocusable()) {
                        lastActionTimeMs = now;
                        advanceQueue();
                        return;
                    }
                    lastActionTimeMs = now;
                    state = STATE_WAIT_CONFIRM;
                    handler.removeCallbacks(stepTimeout);
                    handler.postDelayed(stepTimeout, 1800);
                    target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
            } else if (state == STATE_WAIT_CONFIRM) {
                AccessibilityNodeInfo okNode = findExactTextNode(root, "OK");
                if (okNode != null) {
                    AccessibilityNodeInfo target = findClickableAncestor(okNode);
                    if (target != null && target.isEnabled()) {
                        lastActionTimeMs = now;
                        stoppedCount++;
                        state = STATE_PREPARING; // pause event handling while advancing
                        handler.removeCallbacks(stepTimeout);
                        target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        handler.postDelayed(this::advanceQueue, 240);
                    }
                }
            }
        } finally {
            root.recycle();
        }
    }

    private AccessibilityNodeInfo findExactTextNode(AccessibilityNodeInfo root, String exactText) {
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(exactText);
        if (matches == null) return null;
        for (AccessibilityNodeInfo node : matches) {
            if (node == null) continue;
            CharSequence t = node.getText();
            if (t != null && exactText.equalsIgnoreCase(t.toString().trim())) {
                return node;
            }
        }
        return null;
    }

    private AccessibilityNodeInfo findClickableAncestor(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo cur = node;
        int depth = 0;
        while (cur != null && depth < 6) {
            if (cur.isClickable()) {
                return cur;
            }
            cur = cur.getParent();
            depth++;
        }
        return node;
    }

    // --- HARDWARE REMOTE BUTTON REMAPPING ---
    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int action = event.getAction();

        // Chromecast Voice Remote (G9N9N): Top-right black Assistant/Voice button -> Performance Reset
        if (code == KeyEvent.KEYCODE_ASSIST
                || code == KeyEvent.KEYCODE_VOICE_ASSIST
                || code == KeyEvent.KEYCODE_SEARCH) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                Log.i(TAG, "Assistant button pressed (keyCode=" + code + ") -> triggering performance reset");
                startPerformanceReset(null);
            }
            return true;
        }

        // Chromecast Voice Remote: BUTTON_3 = YouTube, BUTTON_4 = Netflix -> Jellyfin
        if (code == KeyEvent.KEYCODE_BUTTON_3) {
            if (action == KeyEvent.ACTION_DOWN) {
                launchApp(PKG_YOUTUBE, "YouTube");
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_BUTTON_4) {
            if (action == KeyEvent.ACTION_DOWN) {
                launchApp(PKG_JELLYFIN, "Jellyfin");
            }
            return true;
        }

        return false;
    }

    private void launchApp(String pkg, String friendlyName) {
        PackageManager pm = getPackageManager();
        Intent intent = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (intent == null) {
            intent = pm.getLaunchIntentForPackage(pkg);
        }
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(intent);
        } else {
            Toast.makeText(this, friendlyName + " is not installed yet", Toast.LENGTH_SHORT).show();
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
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float stroke = Math.max(3f, Math.min(w, h) * 0.085f);
            trackPaint.setStrokeWidth(stroke);
            arcPaint.setStrokeWidth(stroke);
            float pad = stroke * 0.7f;
            oval.set(pad, pad, w - pad, h - pad);
            canvas.drawOval(oval, trackPaint);
            canvas.drawArc(oval, -90f, 105f, false, arcPaint);
        }
    }
}
