package com.tvos.launcher;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Lightweight zero-dependency OTA updater backed by GitHub Releases API
 * and Android's PackageInstaller.Session streaming API.
 */
public class OtaUpdater {

    private static final String TAG = "OnyxTV_OTA";
    private static final String RELEASES_API_URL =
        "https://api.github.com/repos/newb-tinkerer/onyxtv/releases/latest";
    public static final String ACTION_INSTALL_STATUS = "com.tvos.launcher.OTA_INSTALL_STATUS";

    public static class ReleaseInfo {
        public final String tagName;
        public final String versionName;
        public final String summary;
        public final String apkUrl;
        public final long apkSizeBytes;
        public final boolean isNewer;

        public ReleaseInfo(String tagName, String versionName, String summary,
                           String apkUrl, long apkSizeBytes, boolean isNewer) {
            this.tagName = tagName;
            this.versionName = versionName;
            this.summary = summary;
            this.apkUrl = apkUrl;
            this.apkSizeBytes = apkSizeBytes;
            this.isNewer = isNewer;
        }
    }

    public interface CheckCallback {
        void onResult(ReleaseInfo info, String error);
    }

    public interface DownloadCallback {
        void onProgress(int percent);
        void onInstalling();
        void onError(String message);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile String cachedEtag = null;
    private static volatile ReleaseInfo cachedRelease = null;

    public static void checkForUpdate(final String currentVersion, final CheckCallback callback) {
        new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            HttpURLConnection conn = null;
            try {
                URL url = new URL(RELEASES_API_URL);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "OnyxTV/" + currentVersion);
                String etag = cachedEtag;
                if (etag != null && !etag.isEmpty() && cachedRelease != null) {
                    conn.setRequestProperty("If-None-Match", etag);
                }

                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED && cachedRelease != null) {
                    postCheck(callback, cachedRelease, null);
                    return;
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    postCheck(callback, null, "GitHub API HTTP " + code);
                    return;
                }

                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line).append('\n');
                    }
                }

                JSONObject json = new JSONObject(sb.toString());
                String tag = json.optString("tag_name", "").trim();
                String cleanVer = stripVersionPrefix(tag);
                String body = json.optString("body", "");
                String summary = formatReleaseSummary(body);

                String apkUrl = null;
                long apkSize = -1L;
                JSONArray assets = json.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject asset = assets.optJSONObject(i);
                        if (asset == null) continue;
                        String name = asset.optString("name", "");
                        if (name.endsWith(".apk")) {
                            apkUrl = asset.optString("browser_download_url", null);
                            apkSize = asset.optLong("size", -1L);
                            break;
                        }
                    }
                }

                boolean newer = !cleanVer.isEmpty()
                    && compareVersions(cleanVer, stripVersionPrefix(currentVersion)) > 0
                    && apkUrl != null && !apkUrl.isEmpty();

                ReleaseInfo info = new ReleaseInfo(tag, cleanVer, summary, apkUrl, apkSize, newer);
                String newEtag = conn.getHeaderField("ETag");
                if (newEtag != null && !newEtag.isEmpty()) {
                    cachedEtag = newEtag;
                    cachedRelease = info;
                }
                postCheck(callback, info, null);
            } catch (Exception e) {
                Log.w(TAG, "Update check failed: " + e.getMessage());
                postCheck(callback, null, "Unable to reach GitHub");
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "OnyxTV-OtaCheck").start();
    }

    public static void downloadAndInstall(final Context context, final ReleaseInfo info,
                                          final DownloadCallback callback) {
        if (info == null || info.apkUrl == null || info.apkUrl.isEmpty()) {
            callback.onError("No APK attached to this release");
            return;
        }

        if (!context.getPackageManager().canRequestPackageInstalls()) {
            try {
                Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                perm.setData(Uri.parse("package:" + context.getPackageName()));
                perm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(perm);
                callback.onError("Enable 'Install unknown apps' for OnyxTV, then retry");
            } catch (Exception e) {
                callback.onError("Install permission required");
            }
            return;
        }

        new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            HttpURLConnection conn = null;
            PackageInstaller.Session session = null;
            try {
                conn = openFollowingRedirects(info.apkUrl);
                int code = conn.getResponseCode();
                if (code != HttpURLConnection.HTTP_OK) {
                    postError(callback, "Download failed (HTTP " + code + ")");
                    return;
                }

                long totalBytes = conn.getContentLengthLong();
                if (totalBytes <= 0 && info.apkSizeBytes > 0) {
                    totalBytes = info.apkSizeBytes;
                }

                PackageInstaller installer = context.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL
                );
                params.setAppPackageName(context.getPackageName());
                if (totalBytes > 0) {
                    params.setSize(totalBytes);
                }

                int sessionId = installer.createSession(params);
                session = installer.openSession(sessionId);

                try (InputStream in = conn.getInputStream();
                     OutputStream out = session.openWrite("onyxtv_update.apk", 0, totalBytes > 0 ? totalBytes : -1)) {
                    byte[] buf = new byte[16384];
                    long downloaded = 0L;
                    int lastPct = -1;
                    int read;
                    while ((read = in.read(buf)) != -1) {
                        out.write(buf, 0, read);
                        downloaded += read;
                        if (totalBytes > 0) {
                            int pct = (int) Math.min(100, (downloaded * 100L) / totalBytes);
                            if (pct >= lastPct + 3 || pct == 100) {
                                lastPct = pct;
                                final int p = pct;
                                MAIN.post(() -> callback.onProgress(p));
                            }
                        }
                    }
                    session.fsync(out);
                }

                MAIN.post(callback::onInstalling);

                Intent statusIntent = new Intent(ACTION_INSTALL_STATUS);
                statusIntent.setPackage(context.getPackageName());
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 31) {
                    flags |= PendingIntent.FLAG_MUTABLE;
                }
                PendingIntent pi = PendingIntent.getBroadcast(context, sessionId, statusIntent, flags);
                session.commit(pi.getIntentSender());
                session.close();
                session = null;
            } catch (Exception e) {
                Log.e(TAG, "OTA download/install failed", e);
                if (session != null) {
                    try { session.abandon(); } catch (Exception ignored) {}
                }
                postError(callback, "Update failed: " + (e.getMessage() != null ? e.getMessage() : "network error"));
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "OnyxTV-OtaDownload").start();
    }

    private static HttpURLConnection openFollowingRedirects(String urlStr) throws Exception {
        String current = urlStr;
        for (int i = 0; i < 5; i++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", "OnyxTV-Updater");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) {
                    throw new Exception("Redirect missing Location");
                }
                current = loc;
                continue;
            }
            return conn;
        }
        throw new Exception("Too many redirects");
    }

    private static String stripVersionPrefix(String v) {
        if (v == null) return "";
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1);
        }
        return s;
    }

    public static int compareVersions(String a, String b) {
        String[] pa = a.split("[^0-9]+");
        String[] pb = b.split("[^0-9]+");
        int max = Math.max(pa.length, pb.length);
        for (int i = 0; i < max; i++) {
            int na = (i < pa.length && !pa[i].isEmpty()) ? parseIntSafe(pa[i]) : 0;
            int nb = (i < pb.length && !pb[i].isEmpty()) ? parseIntSafe(pb[i]) : 0;
            if (na != nb) return Integer.compare(na, nb);
        }
        return 0;
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 0;
        }
    }

    private static String formatReleaseSummary(String markdown) {
        if (markdown == null || markdown.trim().isEmpty()) {
            return "• Performance improvements and bug fixes";
        }
        StringBuilder out = new StringBuilder();
        int linesAdded = 0;
        for (String raw : markdown.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("---")
                    || line.startsWith("|") || line.startsWith("<") || line.startsWith(">")) {
                continue;
            }
            // Strip common markdown list prefixes (-, *, •, 1.)
            if (line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ")) {
                line = line.substring(2).trim();
            } else if (line.matches("^[0-9]+\\.\\s+.*")) {
                line = line.replaceFirst("^[0-9]+\\.\\s+", "").trim();
            }
            // Strip inline markdown formatting
            line = line.replace("**", "").replace("__", "").replace("`", "");
            if (line.isEmpty()) continue;

            if (out.length() > 0) out.append('\n');
            out.append("• ").append(line);
            linesAdded++;
            if (linesAdded >= 24) break;
        }
        return out.length() > 0 ? out.toString() : "• Performance improvements and bug fixes";
    }

    private static void postCheck(CheckCallback cb, ReleaseInfo info, String err) {
        MAIN.post(() -> cb.onResult(info, err));
    }

    private static void postError(DownloadCallback cb, String msg) {
        MAIN.post(() -> cb.onError(msg));
    }
}
