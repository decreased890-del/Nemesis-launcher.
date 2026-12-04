package git.artdeell.nemesis.rust;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import git.artdeell.nemesis.BuildConfig;

/** Compares this installed launcher build with the preview release published by its CI. */
public final class NemesisUpdateChecker {
    private static final String RELEASE =
            "https://api.github.com/repos/decreased890-del/Nemesis-launcher./releases/tags/preview";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface Callback { void onResult(boolean updateAvailable, String message); }

    private NemesisUpdateChecker() {}

    public static void check(Context context, Callback callback) {
        EXECUTOR.execute(() -> {
            boolean available = false;
            String message;
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(RELEASE).openConnection();
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(15000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "Nemesis-Launcher-Update-Check");
                JSONObject release;
                try (InputStream input = connection.getInputStream()) {
                    java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
                    release = new JSONObject(new String(bytes.toByteArray(), "UTF-8"));
                } finally {
                    connection.disconnect();
                }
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
}
