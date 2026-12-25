package com.tvos.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.SparseArray;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lightweight SharedPreferences store shared between MainActivity and RemoteButtonService.
 */
public final class OnyxPrefs {

    private static final String PREFS_NAME = "onyxtv_prefs";

    private static final String KEY_CLOCK_MODE = "clock_mode";
    private static final String KEY_APP_ORDER = "app_order";
    private static final String KEY_HIDDEN_APPS = "hidden_apps";
    private static final String KEY_PROTECTED_APPS = "protected_apps";
    private static final String KEY_BUTTON_MAP = "button_map_v2";
    private static final String KEY_OVERRIDE_HOME = "override_home";
    private static final String KEY_SETUP_PROMPTED = "setup_prompted";

    public static final int CLOCK_24H = 1;
    public static final int CLOCK_12H = 2;

    public static final String ACTION_REFRESH_PERF = "__action_refresh_perf__";
    public static final String DEFAULT_YOUTUBE_PKG = "com.google.android.youtube.tv";
    public static final String DEFAULT_NETFLIX_PKG = "org.jellyfin.androidtv";

    private static volatile SparseArray<String> cachedButtonMap = null;
    private static volatile float cachedAnimScale = 1.0f;
    private static volatile Boolean cachedOverrideHome = null;

    private OnyxPrefs() {}

    /**
     * Refreshes the cached system ANIMATOR_DURATION_SCALE so animation helpers
     * perform zero IPC during D-pad navigation.
     */
    public static void refreshAnimScale(Context ctx) {
        try {
            float s = android.provider.Settings.Global.getFloat(
                ctx.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            );
            cachedAnimScale = s;
        } catch (Exception ignored) {
            cachedAnimScale = 1.0f;
        }
    }

    /**
     * Converts a desired real-time duration (ms) into the ValueAnimator/ViewPropertyAnimator
     * duration needed to achieve smooth wall-clock timing even when OS animator_duration_scale
     * is compressed (e.g. 0.5x from optimize.sh). Respects 0x (animations explicitly disabled).
     */
    public static long animDuration(long targetRealMs) {
        float scale = cachedAnimScale;
        if (scale <= 0.001f) return 0L;
        if (scale < 0.99f) {
            float effective = Math.max(0.25f, scale);
            return Math.round(targetRealMs / effective);
        }
        return targetRealMs;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static int getClockMode(Context ctx) {
        int m = prefs(ctx).getInt(KEY_CLOCK_MODE, CLOCK_24H);
        return m == CLOCK_12H ? CLOCK_12H : CLOCK_24H;
    }

    public static void setClockMode(Context ctx, int mode) {
        prefs(ctx).edit().putInt(KEY_CLOCK_MODE, mode).apply();
    }

    /**
     * Zero-allocation cached flag for RemoteButtonService zero-ADB Home launcher override.
     */
    public static boolean isOverrideHomeEnabled(Context ctx) {
        Boolean cached = cachedOverrideHome;
        if (cached != null) return cached;
        boolean val = prefs(ctx).getBoolean(KEY_OVERRIDE_HOME, true);
        cachedOverrideHome = val;
        return val;
    }

    public static void setOverrideHomeEnabled(Context ctx, boolean enabled) {
        cachedOverrideHome = enabled;
        prefs(ctx).edit().putBoolean(KEY_OVERRIDE_HOME, enabled).apply();
    }

    public static boolean isSetupPrompted(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SETUP_PROMPTED, false);
    }

    public static void setSetupPrompted(Context ctx, boolean prompted) {
        prefs(ctx).edit().putBoolean(KEY_SETUP_PROMPTED, prompted).apply();
    }

    public static String getLanguage(Context ctx) {
        String sysLang = Locale.getDefault().getLanguage();
        return OnyxStrings.isSupported(sysLang) ? sysLang : OnyxStrings.LANG_EN;
    }

    public static List<String> getCustomOrder(Context ctx) {
        String raw = prefs(ctx).getString(KEY_APP_ORDER, "");
        List<String> list = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return list;
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !list.contains(trimmed)) {
                list.add(trimmed);
            }
        }
        return list;
    }

    public static void setCustomOrder(Context ctx, List<String> order) {
        if (order == null || order.isEmpty()) {
            prefs(ctx).edit().remove(KEY_APP_ORDER).apply();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(order.get(i));
        }
        prefs(ctx).edit().putString(KEY_APP_ORDER, sb.toString()).apply();
    }

    public static Set<String> getHiddenPackages(Context ctx) {
        Set<String> stored = prefs(ctx).getStringSet(KEY_HIDDEN_APPS, null);
        if (stored == null || stored.isEmpty()) {
            return new HashSet<>();
        }
        return new HashSet<>(stored);
    }

    public static void hidePackage(Context ctx, String pkg) {
        Set<String> set = getHiddenPackages(ctx);
        set.add(pkg);
        prefs(ctx).edit().putStringSet(KEY_HIDDEN_APPS, set).apply();
    }

    public static void unhidePackage(Context ctx, String pkg) {
        Set<String> set = getHiddenPackages(ctx);
        if (set.remove(pkg)) {
            prefs(ctx).edit().putStringSet(KEY_HIDDEN_APPS, set).apply();
        }
    }

    public static void restoreAllHiddenPackages(Context ctx) {
        prefs(ctx).edit().putStringSet(KEY_HIDDEN_APPS, Collections.emptySet()).apply();
    }

    public static Set<String> getProtectedPackages(Context ctx) {
        Set<String> stored = prefs(ctx).getStringSet(KEY_PROTECTED_APPS, null);
        if (stored == null || stored.isEmpty()) {
            return new HashSet<>();
        }
        return new HashSet<>(stored);
    }

    public static boolean isProtectedPackage(Context ctx, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        Set<String> stored = prefs(ctx).getStringSet(KEY_PROTECTED_APPS, null);
        return stored != null && stored.contains(pkg);
    }

    public static boolean toggleProtectedPackage(Context ctx, String pkg) {
        Set<String> set = getProtectedPackages(ctx);
        boolean nowProtected;
        if (set.contains(pkg)) {
            set.remove(pkg);
            nowProtected = false;
        } else {
            set.add(pkg);
            nowProtected = true;
        }
        prefs(ctx).edit().putStringSet(KEY_PROTECTED_APPS, set).apply();
        return nowProtected;
    }

    /**
     * Zero-allocation lookup for RemoteButtonService.onKeyEvent().
     */
    public static String getMappedTarget(Context ctx, int keyCode) {
        SparseArray<String> cache = cachedButtonMap;
        if (cache == null) {
            cache = buildButtonMapCache(ctx);
            cachedButtonMap = cache;
        }
        return cache.get(keyCode);
    }

    private static SparseArray<String> buildButtonMapCache(Context ctx) {
        Map<Integer, String> map = getButtonMappings(ctx);
        SparseArray<String> arr = new SparseArray<>(map.size());
        for (Map.Entry<Integer, String> e : map.entrySet()) {
            arr.put(e.getKey(), e.getValue());
        }
        return arr;
    }

    /**
     * Generic hardware remote button -> target package mapping.
     * Pre-populated with Chromecast defaults (BUTTON_3 -> YouTube, BUTTON_4 -> Jellyfin)
     * until customized, and supports arbitrary keyCodes on any Android TV remote.
     */
    public static Map<Integer, String> getButtonMappings(Context ctx) {
        SharedPreferences p = prefs(ctx);
        Map<Integer, String> map = new LinkedHashMap<>();
        if (!p.contains(KEY_BUTTON_MAP)) {
            map.put(KeyEvent.KEYCODE_BUTTON_3, DEFAULT_YOUTUBE_PKG);
            map.put(KeyEvent.KEYCODE_BUTTON_4, DEFAULT_NETFLIX_PKG);
            return map;
        }
        String raw = p.getString(KEY_BUTTON_MAP, "");
        if (raw == null || raw.isEmpty()) return map;
        for (String entry : raw.split(";")) {
            int eq = entry.indexOf('=');
            if (eq <= 0 || eq >= entry.length() - 1) continue;
            try {
                int code = Integer.parseInt(entry.substring(0, eq).trim());
                String pkg = entry.substring(eq + 1).trim();
                if (!pkg.isEmpty()) {
                    map.put(code, pkg);
                }
            } catch (Exception ignored) {}
        }
        return map;
    }

    public static void setButtonMapping(Context ctx, int keyCode, String pkg) {
        Map<Integer, String> map = getButtonMappings(ctx);
        if (pkg == null || pkg.isEmpty()) {
            map.remove(keyCode);
        } else {
            map.put(keyCode, pkg);
        }
        saveButtonMappings(ctx, map);
    }

    public static void removeButtonMapping(Context ctx, int keyCode) {
        Map<Integer, String> map = getButtonMappings(ctx);
        map.remove(keyCode);
        saveButtonMappings(ctx, map);
    }

    private static void saveButtonMappings(Context ctx, Map<Integer, String> map) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, String> e : map.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        prefs(ctx).edit().putString(KEY_BUTTON_MAP, sb.toString()).apply();
        SparseArray<String> arr = new SparseArray<>(map.size());
        for (Map.Entry<Integer, String> e : map.entrySet()) {
            arr.put(e.getKey(), e.getValue());
        }
        cachedButtonMap = arr;
    }

    public static String friendlyKeyName(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_ASSIST:
            case KeyEvent.KEYCODE_VOICE_ASSIST: return "Assistant";
            case KeyEvent.KEYCODE_BUTTON_3: return "Button 3 (YouTube)";
            case KeyEvent.KEYCODE_BUTTON_4: return "Button 4 (Netflix)";
            case KeyEvent.KEYCODE_PROG_RED: return "Red Button";
            case KeyEvent.KEYCODE_PROG_GREEN: return "Green Button";
            case KeyEvent.KEYCODE_PROG_YELLOW: return "Yellow Button";
            case KeyEvent.KEYCODE_PROG_BLUE: return "Blue Button";
            case KeyEvent.KEYCODE_BOOKMARK: return "Bookmark";
            case KeyEvent.KEYCODE_GUIDE: return "Guide";
            case KeyEvent.KEYCODE_TV: return "TV";
            case KeyEvent.KEYCODE_INFO: return "Info";
            case KeyEvent.KEYCODE_MENU: return "Menu";
            default: {
                String raw = KeyEvent.keyCodeToString(keyCode);
                if (raw.startsWith("KEYCODE_")) {
                    raw = raw.substring(8);
                }
                raw = raw.replace('_', ' ');
                if (raw.isEmpty()) return "Key " + keyCode;
                return raw.charAt(0) + raw.substring(1).toLowerCase(Locale.US);
            }
        }
    }
}
