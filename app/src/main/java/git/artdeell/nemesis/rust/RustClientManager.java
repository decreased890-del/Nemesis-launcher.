package git.artdeell.nemesis.rust;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import git.artdeell.nemesis.BuildConfig;
import git.artdeell.nemesis.R;
import io.github.juanluci.starling.DiagnosticsActivity;
import io.github.juanluci.starling.GameActivity;

/**
 * Manages the built-in Rust / Horizon engine embedded inside Nemesis Launcher.
 * Launches {@link GameActivity} directly into the game (downloading official resources
 * automatically on first launch) instead of opening the standalone Starling Launcher.
 */
public final class RustClientManager {
    public static final String ACTION_RUST_STATE_CHANGED =
            "git.artdeell.nemesis.RUST_STATE_CHANGED";
    private static final String TAG = "RustClientManager";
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
                .edit().putBoolean("enabled", enabled).commit();
    }

    public static boolean isInstalled(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false;
        return hasEmbeddedLibrary(context);
    }

    public static boolean hasEmbeddedLibrary(Context context) {
        String nativeDir = context.getApplicationInfo().nativeLibraryDir;
        if (nativeDir == null) return false;
        return new File(nativeDir, "libhorizon_android.so").isFile();
    }

    public static boolean isResourcesPrepared(Context context) {
        if (new File(context.getFilesDir(), "resources/horizon-resources.json").isFile()) {
            return true;
        }
        File shared = sharedRustFolder(context);
        return shared != null && new File(shared, "resources/horizon-resources.json").isFile();
    }

    @Nullable
    public static String getInstalledVersion(Context context) {
        return isInstalled(context) ? ("Built-in (" + BuildConfig.VERSION_NAME + ")") : null;
    }

    public static void launch(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Toast.makeText(context, R.string.rust_requires_android_8, Toast.LENGTH_LONG).show();
            return;
        }
        if (!hasEmbeddedLibrary(context)) {
            Toast.makeText(context, R.string.rust_mode_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        try {
            JavaControlsConverter.syncIfEnabled(context);
            ensureDirectGameConfig(context);
            Intent launch = new Intent(context, GameActivity.class);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(launch);
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch built-in Rust game", e);
            Toast.makeText(context, R.string.rust_mode_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    public static void openDiagnostics(Context context) {
        try {
            Intent intent = new Intent(context, DiagnosticsActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to open Rust diagnostics", e);
        }
    }

    /** Hands a downloaded .hmod/.zip content file directly to the built-in Rust inbox. */
    public static boolean sendContentToRust(Context context, File file) {
        if (!isInstalled(context) || file == null || !file.isFile()) return false;
        try {
            JavaControlsConverter.syncIfEnabled(context);
            ensureDirectGameConfig(context);
            String authority = context.getPackageName() + ".fileprovider";
            Uri contentUri = FileProvider.getUriForFile(context, authority, file);
            Intent intent = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(contentUri, mimeTypeFor(file.getName()))
                    .setClass(context, io.github.juanluci.starling.LauncherActivity.class)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to send content to built-in Rust", e);
            return false;
        }
    }

    private static String mimeTypeFor(String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".zip")) return "application/zip";
        return "application/octet-stream";
    }

    public static void checkForUpdate(Context context, CheckCallback callback) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            boolean embedded = isInstalled(app);
            String ver = getInstalledVersion(app);
            UpdateInfo info = new UpdateInfo(ver, ver, embedded, false, null);
            MAIN.post(() -> callback.onComplete(info));
        });
    }

    /** Updates Nemesis Launcher (which bundles Rust Edition directly). */
    public static void installLatest(Activity activity, InstallCallback callback) {
        NemesisUpdateChecker.installLatest(activity, callback::onState);
    }

    public static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        StringBuilder output = new StringBuilder();
        for (byte value : digest.digest()) output.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        return output.toString();
    }

    static String installAction() { return ACTION_INSTALL_RESULT; }

    private static void ensureDirectGameConfig(Context context) {
        try {
            File privatePlay = new File(context.getFilesDir(), "launcher-play");
            if (!privatePlay.exists()) {
                try (FileOutputStream fos = new FileOutputStream(privatePlay)) {
                    fos.write('1');
                }
            }
            seedLauncherConfig(context.getFilesDir());
            File shared = sharedRustFolder(context);
            if (shared != null) {
                seedLauncherConfig(shared);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Could not seed direct game config", t);
        }
    }

    private static void seedLauncherConfig(File folder) {
        File configFile = new File(folder, "android-launcher.json");
        try {
            JSONObject obj;
            if (configFile.isFile()) {
                byte[] bytes = new byte[(int) Math.min(configFile.length(), 256 * 1024)];
                try (FileInputStream fis = new FileInputStream(configFile)) {
                    int read = fis.read(bytes);
                    String text = read > 0 ? new String(bytes, 0, read, StandardCharsets.UTF_8) : "{}";
                    obj = new JSONObject(text);
                }
            } else {
                obj = new JSONObject();
            }
            if (obj.optBoolean("open_directly", false)
                    && "Complete".equalsIgnoreCase(obj.optString("onboarding", ""))) {
                return;
            }
            obj.put("open_directly", true);
            obj.put("onboarding", "Complete");
            File part = new File(folder, "android-launcher.partial");
            try (FileOutputStream fos = new FileOutputStream(part)) {
                fos.write(obj.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            if (configFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                configFile.delete();
            }
            //noinspection ResultOfMethodCallIgnored
            part.renameTo(configFile);
        } catch (Throwable ignored) {
        }
    }

    @Nullable
    private static File sharedRustFolder(Context context) {
        boolean allowed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? Environment.isExternalStorageManager()
                : context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        == PackageManager.PERMISSION_GRANTED;
        if (!allowed) return null;
        File dir = new File(Environment.getExternalStorageDirectory(), "Rust");
        if (!dir.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir.isDirectory() ? dir : null;
    }
}
