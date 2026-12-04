package git.artdeell.nemesis.rust;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import git.artdeell.nemesis.BuildConfig;

/**
 * Checks for and installs Nemesis Launcher preview updates independently of the Rust client.
 */
public final class NemesisUpdateChecker {
    private static final String TAG = "NemesisUpdateChecker";
    private static final String RELEASE =
            "https://api.github.com/repos/decreased890-del/Nemesis-launcher./releases/tags/preview";
    private static final String ACTION_INSTALL_RESULT =
            "git.artdeell.nemesis.LAUNCHER_INSTALL_RESULT";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface Callback { void onResult(boolean updateAvailable, String message); }
    public interface InstallCallback { void onState(String message); }

    private NemesisUpdateChecker() {}

    static String installAction() {
        return ACTION_INSTALL_RESULT;
    }

    public static void check(Context context, Callback callback) {
        EXECUTOR.execute(() -> {
            boolean available = false;
            String message;
            try {
                JSONObject release = fetchRelease();
                String target = release.optString("target_commitish", "");
                Matcher matcher = Pattern.compile("-([0-9a-fA-F]{7,40})-").matcher(BuildConfig.VERSION_NAME);
                String localCommit = matcher.find() ? matcher.group(1) : null;
                available = localCommit != null && !target.startsWith(localCommit);
                message = available
                        ? "A newer Nemesis Launcher build is available."
                        : "Nemesis Launcher is up to date.";
            } catch (Exception e) {
                message = "Could not check for a launcher update: " + e.getMessage();
            }
            boolean result = available;
            String resultMessage = message;
            MAIN.post(() -> callback.onResult(result, resultMessage));
        });
    }

    public static void installLatest(Activity activity, InstallCallback callback) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            callback.onState("Allow installs from Nemesis in Android settings, then tap Update Launcher again.");
            Intent settings = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(settings);
            return;
        }
        callback.onState("Checking for the latest Nemesis Launcher build…");
        EXECUTOR.execute(() -> {
            try {
                JSONObject release = fetchRelease();
                JSONObject asset = selectLauncherApk(release.getJSONArray("assets"));
                File apk = new File(activity.getCacheDir(), "nemesis-launcher-update.apk");
                MAIN.post(() -> callback.onState("Downloading " + asset.optString("name", "launcher") + "…"));
                download(asset.getString("browser_download_url"), apk);
                String digest = asset.optString("digest", "");
                if (digest.startsWith("sha256:")
                        && !digest.substring("sha256:".length()).equalsIgnoreCase(RustClientManager.sha256(apk))) {
                    throw new IllegalStateException("Launcher download did not pass its SHA-256 check");
                }
                stageInstall(activity.getApplicationContext(), apk);
                MAIN.post(() -> callback.onState("Android is ready to update Nemesis Launcher. Confirm the system prompt."));
            } catch (Exception e) {
                Log.e(TAG, "Launcher update failed", e);
                MAIN.post(() -> callback.onState("Launcher update failed: " + e.getMessage()));
            }
        });
    }

    private static JSONObject fetchRelease() throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(RELEASE).openConnection();
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "Nemesis-Launcher-Update-Check");
        int code = connection.getResponseCode();
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("GitHub returned HTTP " + code);
        }
        try (InputStream input = connection.getInputStream()) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            return new JSONObject(new String(bytes.toByteArray(), "UTF-8"));
        } finally {
            connection.disconnect();
        }
    }

    private static JSONObject selectLauncherApk(JSONArray assets) throws Exception {
        String desired = BuildConfig.FLAVOR.contains("noruntime")
                ? "app-debug-noruntime.apk" : "app-debug-full.apk";
        for (int i = 0; i < assets.length(); i++) {
            JSONObject candidate = assets.getJSONObject(i);
            if (desired.equals(candidate.optString("name", ""))) return candidate;
        }
        throw new IllegalStateException("No matching " + desired + " found in preview release");
    }

    private static void download(String url, File target) throws Exception {
        File part = new File(target.getPath() + ".part");
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(120000);
        connection.setRequestProperty("User-Agent", "Nemesis-Launcher-Update-Check");
        try (InputStream input = connection.getInputStream(); OutputStream output = new FileOutputStream(part)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        } finally {
            connection.disconnect();
        }
        if (part.length() < 1024 * 1024) throw new IllegalStateException("Launcher APK download was incomplete");
        if (target.exists() && !target.delete()) throw new IllegalStateException("Could not replace cached launcher APK");
        if (!part.renameTo(target)) throw new IllegalStateException("Could not save launcher APK");
    }

    private static void stageInstall(Context context, File apk) throws Exception {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        params.setSize(apk.length());
        int sessionId = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(sessionId);
             InputStream input = new FileInputStream(apk);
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
}
