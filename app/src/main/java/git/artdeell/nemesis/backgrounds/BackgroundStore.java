package git.artdeell.nemesis.backgrounds;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.utils.FileUtils;
import git.artdeell.nemesis.utils.lifecycle.ContextExecutor;

/**
 * Downloads and keeps the live backgrounds of the launcher persistently inside internal storage.
 */
public class BackgroundStore {
    private static final String TAG = "BackgroundStore";
    private static final String PREFS = "backgrounds";
    private static final String KEY_CURRENT = "current";
    private static final String KEY_LIBRARY = "library";
    private static final String[] KNOWN_EXTS = {".mp4", ".webm", ".m4v", ".jpg", ".jpeg", ".png", ".webp"};

    /** Progress of a background download, called on the main thread. */
    public interface Callback {
        void onProgress(int percent);
        /** @param file the downloaded background, null when it failed */
        void onDone(File file, boolean success);
    }

    public static File getDirectory() {
        return getDirectory(ContextExecutor.getContext());
    }

    public static File getDirectory(@Nullable Context context) {
        File base = context != null ? context.getFilesDir()
                : (Tools.DIR_DATA != null ? new File(Tools.DIR_DATA) : null);
        File directory = new File(base, "backgrounds");
        FileUtils.ensureDirectorySilently(directory);
        return directory;
    }

    /** Looks up an already-downloaded file for the given wallpaper id so it does not re-download. */
    @Nullable
    public static File findDownloadedFile(@Nullable Context context, @Nullable String id) {
        if (id == null || id.isEmpty()) return null;
        String safe = sanitize(id);
        List<File> dirs = new ArrayList<>();
        if (context != null) dirs.add(new File(context.getFilesDir(), "backgrounds"));
        if (Tools.DIR_DATA != null) dirs.add(new File(Tools.DIR_DATA, "backgrounds"));
        for (File dir : dirs) {
            if (!dir.isDirectory()) continue;
            for (String ext : KNOWN_EXTS) {
                File candidate = new File(dir, safe + ext);
                if (candidate.isFile() && candidate.canRead() && candidate.length() > 16 * 1024) {
                    return candidate;
                }
            }
        }
        return null;
    }

    public static boolean isDownloaded(@Nullable Context context, @Nullable String id) {
        return findDownloadedFile(context, id) != null;
    }

    /** Downloads the still image of a wallpaper at full size. */
    public static void download(String stillUrl, String id, Callback callback) {
        download(stillUrl, null, id, ".jpg", callback);
    }

    public static void download(String url, String id, String extension, Callback callback) {
        download(url, null, id, extension, callback);
    }

    /**
     * Downloads the media of a wallpaper at full resolution and quality.
     */
    public static void download(String url, @Nullable String refererUrl, String id,
                                String extension, Callback callback) {
        final String suffix = extension == null || extension.isEmpty() ? ".mp4" : extension;
        final Context context = ContextExecutor.getContext();
        NemesisApplication.sExecutorService.execute(() -> {
            File target = new File(getDirectory(context), sanitize(id) + suffix);
            boolean success = false;
            try {
                downloadWithProgress(url, refererUrl, target, suffix, percent ->
                        Tools.runOnUiThread(() -> callback.onProgress(percent)));
                success = target.isFile() && target.length() > 0;
            } catch (Exception e) {
                Log.w(TAG, "background download failed", e);
            }
            final boolean result = success;
            Tools.runOnUiThread(() -> callback.onDone(result ? target : null, result));
        });
    }

    private static void downloadWithProgress(String url, @Nullable String refererUrl,
                                             File target, String suffix,
                                             ProgressListener listener) throws IOException {
        File temporary = new File(target.getPath() + ".part");
        HttpURLConnection connection = openFollowingRedirects(url, refererUrl);
        int length = connection.getContentLength();
        long total = 0;
        try (InputStream inputStream = connection.getInputStream();
             OutputStream outputStream = new FileOutputStream(temporary)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            int lastPercent = -1;
            while ((read = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, read);
                total += read;
                if (length > 0) {
                    int percent = (int) (total * 100 / length);
                    if (percent != lastPercent) {
                        lastPercent = percent;
                        listener.onProgress(percent);
                    }
                }
            }
        } finally {
            connection.disconnect();
        }
        if (temporary.length() == 0) throw new IOException("empty background");
        validateVideoIfNeeded(temporary, suffix);
        if (target.exists() && !target.delete()) throw new IOException("could not replace old background");
        if (!temporary.renameTo(target)) throw new IOException("could not save background");
    }

    private static HttpURLConnection openFollowingRedirects(String initialUrl, @Nullable String refererUrl) throws IOException {
        String current = initialUrl;
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection connection = (HttpURLConnection) new URL(current).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(120000);
            connection.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36");
            connection.setRequestProperty("Accept", "*/*");
            if (refererUrl != null && !refererUrl.isEmpty()) {
                connection.setRequestProperty("Referer", refererUrl);
            }
            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String loc = connection.getHeaderField("Location");
                connection.disconnect();
                if (loc == null || loc.isEmpty()) {
                    throw new IOException("Redirect without Location header");
                }
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code >= 400) {
                connection.disconnect();
                throw new IOException("HTTP " + code + " downloading " + current);
            }
            return connection;
        }
        throw new IOException("Too many redirects downloading " + initialUrl);
    }

    /** Reject HTML error pages and unreadable video downloads while preserving calm ambient loops. */
    private static void validateVideoIfNeeded(File file, String suffix) throws IOException {
        String ext = suffix.toLowerCase(java.util.Locale.ROOT);
        if (!(ext.equals(".mp4") || ext.equals(".m4v") || ext.equals(".webm"))) return;
        MediaExtractor extractor = new MediaExtractor();
        boolean hasVideo = false;
        long durationUs = 0;
        try {
            extractor.setDataSource(file.getAbsolutePath());
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) {
                    hasVideo = true;
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        durationUs = format.getLong(MediaFormat.KEY_DURATION);
                    }
                    break;
                }
            }
        } catch (RuntimeException e) {
            throw new IOException("download is not a readable video", e);
        } finally {
            extractor.release();
        }
        if (!hasVideo || durationUs < 500_000L) throw new IOException("video track is missing or too short");

        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Bitmap first = null;
        Bitmap mid = null;
        try {
            retriever.setDataSource(file.getAbsolutePath());
            first = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            long midUs = Math.max(300_000L, durationUs / 3);
            mid = retriever.getFrameAtTime(midUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (first == null && mid == null) {
                throw new IOException("video frames could not be decoded");
            }
            if ((first == null || !isNotBlackFrame(first)) && (mid == null || !isNotBlackFrame(mid))) {
                throw new IOException("video frames are pure black");
            }
        } catch (RuntimeException e) {
            throw new IOException("video frames could not be decoded", e);
        } finally {
            if (first != null && !first.isRecycled()) first.recycle();
            if (mid != null && !mid.isRecycled()) mid.recycle();
            try { retriever.release(); } catch (Exception ignored) {}
        }
    }

    /** Reject solid-black placeholder or corrupt-decode videos. */
    private static boolean isNotBlackFrame(Bitmap frame) {
        Bitmap sample = Bitmap.createScaledBitmap(frame, 16, 9, true);
        long lumaSum = 0;
        try {
            for (int y = 0; y < 9; y++) {
                for (int x = 0; x < 16; x++) {
                    int c = sample.getPixel(x, y);
                    lumaSum += (Color.red(c) + Color.green(c) + Color.blue(c)) / 3;
                }
            }
        } finally {
            if (sample != frame) sample.recycle();
        }
        return lumaSum / (16 * 9) >= 3;
    }

    private interface ProgressListener {
        void onProgress(int percent);
    }

    public static void apply(Context context, File file, String title) {
        apply(context, file, title, file == null ? null : file.getName().replaceAll("\\.[^.]+$", ""));
    }

    /** @param sourceId id of the wallpaper the file came from, so its card can be marked as applied */
    public static void apply(Context context, File file, String title, String sourceId) {
        Context app = context.getApplicationContext();
        NemesisApplication.sExecutorService.execute(() -> {
            File persisted = persistInsideBackgroundDir(app, file);
            setCurrent(app, persisted, title, sourceId);
            WallpaperTheme.extractAndSave(app, persisted);
            Tools.runOnUiThread(() -> notifyChanged(app));
        });
    }

    private static File persistInsideBackgroundDir(Context context, @Nullable File file) {
        if (file == null || !file.canRead()) return file;
        File dir = getDirectory(context);
        File target = new File(dir, file.getName());
        if (target.getAbsolutePath().equals(file.getAbsolutePath())) return file;
        try (InputStream in = new java.io.FileInputStream(file);
             OutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return target;
        } catch (IOException ignored) {
            return file;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** @return the background that is currently applied, or null */
    public static File getCurrent() {
        return getCurrent(ContextExecutor.getContext());
    }

    /** @return the background that is currently applied using an explicit context, or null */
    @Nullable
    public static File getCurrent(@Nullable Context context) {
        if (context == null) return null;
        SharedPreferences preferences = prefs(context);
        String path = preferences.getString(KEY_CURRENT, null);
        if (path != null) {
            File file = new File(path);
            if (file.isFile() && file.canRead() && file.length() > 0) {
                return file;
            }
            // Fallback lookup by filename or source id inside filesDir/backgrounds
            File byName = new File(getDirectory(context), file.getName());
            if (byName.isFile() && byName.canRead() && byName.length() > 0) {
                preferences.edit().putString(KEY_CURRENT, byName.getAbsolutePath()).commit();
                return byName;
            }
        }
        String sourceId = preferences.getString(KEY_CURRENT + "_source", null);
        if (sourceId != null) {
            File found = findDownloadedFile(context, sourceId);
            if (found != null) {
                preferences.edit().putString(KEY_CURRENT, found.getAbsolutePath()).commit();
                return found;
            }
        }
        return null;
    }

    public static String getCurrentTitle() {
        return getCurrentTitle(ContextExecutor.getContext());
    }

    @Nullable
    public static String getCurrentTitle(@Nullable Context context) {
        if (context == null) return null;
        return prefs(context).getString(KEY_CURRENT + "_title", null);
    }

    @Nullable
    public static String getCurrentSourceId(@Nullable Context context) {
        if (context == null) return null;
        return prefs(context).getString(KEY_CURRENT + "_source", null);
    }

    public static void setCurrent(Context context, File file, String title) {
        setCurrent(context, file, title, file == null ? null : file.getName().replaceAll("\\.[^.]+$", ""));
    }

    public static void setCurrent(Context context, File file, String title, String sourceId) {
        SharedPreferences.Editor editor = prefs(context).edit();
        if (file == null) {
            editor.remove(KEY_CURRENT).remove(KEY_CURRENT + "_title").remove(KEY_CURRENT + "_source");
            WallpaperTheme.clear(context);
        } else {
            editor.putString(KEY_CURRENT, file.getAbsolutePath());
            editor.putString(KEY_CURRENT + "_title", title);
            editor.putString(KEY_CURRENT + "_source", sourceId);
            remember(context, file, title);
        }
        editor.commit();
        if (file == null) {
            notifyChanged(context);
        }
    }

    /** @return true when the wallpaper with this id is the background in use */
    public static boolean isApplied(String id) {
        if (id == null) return false;
        Context context = ContextExecutor.getContext();
        if (context == null) return false;
        File current = getCurrent(context);
        if (current == null) return false;
        String source = prefs(context).getString(KEY_CURRENT + "_source", null);
        return id.equals(source) || sanitize(id).equals(current.getName().replaceAll("\\.[^.]+$", ""));
    }

    /** Keeps a small library of the backgrounds the user downloaded, newest first. */
    private static void remember(Context context, File file, String title) {
        try {
            SharedPreferences preferences = prefs(context);
            JSONArray library = new JSONArray(preferences.getString(KEY_LIBRARY, "[]"));
            JSONArray updated = new JSONArray();
            JSONObject entry = new JSONObject();
            entry.put("path", file.getAbsolutePath());
            entry.put("title", title == null ? "" : title);
            updated.put(entry);
            for (int i = 0; i < library.length() && updated.length() < 24; i++) {
                JSONObject other = library.optJSONObject(i);
                if (other == null) continue;
                if (file.getAbsolutePath().equals(other.optString("path"))) continue;
                updated.put(other);
            }
            preferences.edit().putString(KEY_LIBRARY, updated.toString()).commit();
        } catch (Exception e) {
            Log.w(TAG, "could not update the background library", e);
        }
    }

    /** @return the downloaded backgrounds, newest first */
    public static List<File> getLibrary() {
        List<File> files = new ArrayList<>();
        Context context = ContextExecutor.getContext();
        if (context == null) return files;
        try {
            JSONArray library = new JSONArray(prefs(context).getString(KEY_LIBRARY, "[]"));
            for (int i = 0; i < library.length(); i++) {
                JSONObject entry = library.optJSONObject(i);
                if (entry == null) continue;
                File file = new File(entry.optString("path"));
                if (file.canRead()) files.add(file);
            }
        } catch (Exception e) {
            Log.w(TAG, "could not read the background library", e);
        }
        return files;
    }

    private static void notifyChanged(Context context) {
        context.sendBroadcast(new android.content.Intent(ACTION_CHANGED).setPackage(context.getPackageName()));
    }

    public static final String ACTION_CHANGED = "git.artdeell.nemesis.BACKGROUND_CHANGED";

    public static String sanitize(String id) {
        if (id == null || id.isEmpty()) return "background_" + System.currentTimeMillis();
        return id.replaceAll("[^A-Za-z0-9_-]", "_");
    }

    /** Kept for callers that only need a uri of the current background */
    public static Uri getCurrentUri() {
        File file = getCurrent();
        return file == null ? null : Uri.fromFile(file);
    }

    /** Paints the background into a bitmap, e.g. for the wallpaper preview card */
    public static Bitmap renderPreview(Bitmap source, int width, int height) {
        if (source == null || width <= 0 || height <= 0) return null;
        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        canvas.drawColor(Color.BLACK);
        float scale = Math.max((float) width / source.getWidth(), (float) height / source.getHeight());
        float drawWidth = source.getWidth() * scale;
        float drawHeight = source.getHeight() * scale;
        float left = (width - drawWidth) / 2f;
        float top = (height - drawHeight) / 2f;
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        canvas.drawBitmap(source, new Rect(0, 0, source.getWidth(), source.getHeight()),
                new RectF(left, top, left + drawWidth, top + drawHeight), paint);
        return output;
    }
}
