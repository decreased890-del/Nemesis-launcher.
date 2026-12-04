package git.artdeell.nemesis.rust;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Downloads and installs the official Rust client as a separate, launchable app. */
public final class RustClientManager {
    public static final String PACKAGE_NAME = "io.github.juanluci.starling";
    private static final String TAG = "RustClientManager";
    private static final String RELEASE_API =
            "https://api.github.com/repos/starling-client/starling/releases/latest";
    private static final String ACTION_INSTALL_RESULT = "git.artdeell.nemesis.RUST_INSTALL_RESULT";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private RustClientManager() {}

    public static final class UpdateInfo {
        public final String latestVersion;
        public final String installedVersion;
        public final boolean installed;
        public final boolean updateAvailable;
        public final String error;

        private UpdateInfo(String latest, String installedVersion, boolean installed,
                           boolean updateAvailable, String error) {
            this.latestVersion = latest;
            this.installedVersion = installedVersion;
            this.installed = installed;
            this.updateAvailable = updateAvailable;
            this.error = error;
        }
    }

    public interface CheckCallback { void onComplete(UpdateInfo info); }
    public interface InstallCallback { void onState(String message); }

    public static boolean isRustMode(Context context) {
        return context.getSharedPreferences("rust_client", Context.MODE_PRIVATE)
                .getBoolean("enabled", false);
    }

    public static void setRustMode(Context context, boolean enabled) {
        context.getSharedPreferences("rust_client", Context.MODE_PRIVATE)
                .edit().putBoolean("enabled", enabled).apply();
    }

    public static boolean isInstalled(Context context) {
        try {
            getInstalledPackageInfo(context);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static void launch(Context context) {
        try {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(PACKAGE_NAME);
            if (launch == null) throw new IllegalStateException("Rust has no launch activity");
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(launch);
        } catch (Exception e) {
            Toast.makeText(context, "Rust is not installed yet. Use Update Rust to install it.",
                    Toast.LENGTH_LONG).show();
        }
    }

    public static void checkForUpdate(Context context, CheckCallback callback) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            UpdateInfo result;
            try {
                JSONObject release = latestRelease();
                String latest = release.optString("tag_name", "");
                PackageInfo installed = null;
                try { installed = getInstalledPackageInfo(app); } catch (Exception ignored) {}
                String installedVersion = installed == null ? null : installed.versionName;
                boolean hasInstall = installed != null;
                boolean available = !hasInstall || compareVersions(latest, installedVersion) > 0;
                result = new UpdateInfo(latest, installedVersion, hasInstall, available, null);
            } catch (Exception e) {
                result = new UpdateInfo(null, null, false, false, e.getMessage());
            }
            UpdateInfo done = result;
            MAIN.post(() -> callback.onComplete(done));
        });
    }

    /** Starts the official release download and asks Android to install/update it with a Rust label. */
    public static void installLatest(Activity activity, InstallCallback callback) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            callback.onState("Allow installs from Nemesis in Android settings, then tap Update Rust again.");
            Intent settings = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(settings);
            return;
        }
        callback.onState("Checking for the latest Rust release…");
        EXECUTOR.execute(() -> {
            try {
                JSONObject release = latestRelease();
                String version = release.optString("tag_name", "latest");
                JSONObject asset = selectApk(release.getJSONArray("assets"));
                File apk = new File(activity.getCacheDir(), "rust-client-" + version + ".apk");
                download(asset.getString("browser_download_url"), apk);
                String digest = asset.optString("digest", "");
                if (digest.startsWith("sha256:")
                        && !digest.substring("sha256:".length()).equalsIgnoreCase(sha256(apk))) {
                    throw new IllegalStateException("Rust download did not pass its SHA-256 check");
                }
                stageInstall(activity.getApplicationContext(), apk);
                MAIN.post(() -> callback.onState("Android is ready to install Rust. Confirm the system prompt."));
            } catch (Exception e) {
                Log.e(TAG, "Rust update failed", e);
                MAIN.post(() -> callback.onState("Rust update failed: " + e.getMessage()));
            }
        });
    }

    private static JSONObject latestRelease() throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(RELEASE_API).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "Nemesis-Launcher-Rust-Update");
        try (InputStream input = connection.getInputStream()) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            return new JSONObject(new String(bytes.toByteArray(), "UTF-8"));
        } finally {
            connection.disconnect();
        }
    }

    private static JSONObject selectApk(JSONArray assets) throws Exception {
        String[] supported = Build.SUPPORTED_ABIS;
        String[] names = new String[supported.length];
        for (int i = 0; i < supported.length; i++) {
            String abi = supported[i];
            if ("arm64-v8a".equals(abi)) names[i] = "starling-*-arm64-v8a.apk";
            else if ("armeabi-v7a".equals(abi)) names[i] = "starling-*-armeabi-v7a.apk";
            else if ("x86_64".equals(abi)) names[i] = "starling-*-x86_64.apk";
            else if ("x86".equals(abi)) names[i] = "starling-*-x86.apk";
        }
        for (String pattern : names) {
            if (pattern == null) continue;
            String prefix = pattern.substring(0, pattern.indexOf('*'));
            String suffix = pattern.substring(pattern.indexOf('*') + 1);
            for (int i = 0; i < assets.length(); i++) {
                JSONObject candidate = assets.getJSONObject(i);
                String name = candidate.optString("name", "");
                if (name.startsWith(prefix) && name.endsWith(suffix)) return candidate;
            }
        }
        throw new IllegalStateException("No Rust APK is available for this device's CPU architecture");
    }

    private static PackageInfo getInstalledPackageInfo(Context context) throws Exception {
        if (Build.VERSION.SDK_INT >= 33) {
            return context.getPackageManager().getPackageInfo(PACKAGE_NAME,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0));
        }
        //noinspection deprecation
        return context.getPackageManager().getPackageInfo(PACKAGE_NAME, 0);
    }

    private static void download(String url, File target) throws Exception {
        File part = new File(target.getPath() + ".part");
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(120000);
        connection.setRequestProperty("User-Agent", "Nemesis-Launcher-Rust-Update");
        try (InputStream input = connection.getInputStream(); OutputStream output = new FileOutputStream(part)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        } finally {
            connection.disconnect();
        }
        if (part.length() < 1024 * 1024) throw new IllegalStateException("Rust APK download was incomplete");
        if (target.exists() && !target.delete()) throw new IllegalStateException("Could not replace cached Rust APK");
        if (!part.renameTo(target)) throw new IllegalStateException("Could not save Rust APK");
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        StringBuilder output = new StringBuilder();
        for (byte value : digest.digest()) output.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        return output.toString();
    }

    private static void stageInstall(Context context, File apk) throws Exception {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(PACKAGE_NAME);
        // Android's install confirmation dialog uses this label, while retaining the official
        // package's signature so upstream APK releases remain installable as normal updates.
        params.setAppLabel("Rust");
        params.setSize(apk.length());
        int sessionId = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(sessionId);
             InputStream input = new java.io.FileInputStream(apk);
             OutputStream output = session.openWrite("base.apk", 0, apk.length())) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            session.fsync(output);
        } catch (Exception e) {
            installer.abandonSession(sessionId);
            throw e;
        }
        Intent result = new Intent(context, RustInstallResultReceiver.class)
                .setAction(ACTION_INSTALL_RESULT);
        PendingIntent callback = PendingIntent.getBroadcast(context, sessionId, result,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31
                        ? PendingIntent.FLAG_MUTABLE : 0));
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            session.commit(callback.getIntentSender());
        }
    }

    static String installAction() { return ACTION_INSTALL_RESULT; }

    private static int compareVersions(String left, String right) {
        if (right == null) return 1;
        String[] a = left.replaceFirst("(?i)^v", "").split("[.-]");
        String[] b = right.replaceFirst("(?i)^v", "").split("[.-]");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            String x = i < a.length ? a[i].replaceAll("\\D.*$", "") : "0";
            String y = i < b.length ? b[i].replaceAll("\\D.*$", "") : "0";
            int ix = x.isEmpty() ? 0 : Integer.parseInt(x);
            int iy = y.isEmpty() ? 0 : Integer.parseInt(y);
            if (ix != iy) return Integer.compare(ix, iy);
        }
        return 0;
    }
}
