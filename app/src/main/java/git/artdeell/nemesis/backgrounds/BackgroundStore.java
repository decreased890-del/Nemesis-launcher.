package git.artdeell.nemesis.backgrounds;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
 * Downloads and keeps the live backgrounds of the launcher.
 *
 * <p>A background is stored as its full size still image. The launcher shows it behind the home
 * dashboard and as its own wallpaper, at the resolution the device has room for, so the download is
 * saved without any downscaling and applied at its native quality.</p>
 */
public class BackgroundStore {
    private static final String TAG = "BackgroundStore";
    private static final String PREFS = "backgrounds";
    private static final String KEY_CURRENT = "current";
    private static final String KEY_LIBRARY = "library";

    /** Progress of a background download, called on the main thread. */
    public interface Callback {
        void onProgress(int percent);
        /** @param file the downloaded background, null when it failed */
        void onDone(File file, boolean success);
    }

    public static File getDirectory() {
        File directory = new File(Tools.DIR_DATA, "backgrounds");
        FileUtils.ensureDirectorySilently(directory);
        return directory;
    }

    /**
     * Downloads the still image of a wallpaper at full size.
     * @param stillUrl the full size image of the wallpaper
     */
    public static void download(String stillUrl, String id, Callback callback) {
        download(stillUrl, id, ".jpg", callback);
    }

    /**
     * Downloads the media of a wallpaper, a picture or the video of a live wallpaper.
     * @param url full size image or video of the wallpaper
     * @param extension extension of the file, so the player knows what it is reading
     */
    public static void download(String url, String id, String extension, Callback callback) {
        final String suffix = extension == null || extension.isEmpty() ? ".jpg" : extension;
        NemesisApplication.sExecutorService.execute(() -> {
            File target = new File(getDirectory(), sanitize(id) + suffix);
            boolean success = false;
            try {
                downloadWithProgress(url, target, suffix, percent ->
                        Tools.runOnUiThread(() -> callback.onProgress(percent)));
                success = target.isFile() && target.length() > 0;
            } catch (Exception e) {
                Log.w(TAG, "background download failed", e);
            }
            final boolean result = success;
            Tools.runOnUiThread(() -> callback.onDone(result ? target : null, result));
        });
    }

    private static void downloadWithProgress(String url, File target, String suffix,
                                             ProgressListener listener) throws IOException {
        File temporary = new File(target.getPath() + ".part");
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(120000);
        connection.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36");
        connection.setRequestProperty("Accept", "image/avif,image/webp,image/png,image/*,*/*;q=0.8");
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

    /** Reject HTML error pages, corrupt downloads, and files with no changing video frames. */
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
        if (!hasVideo || durationUs < 1_000_000L) throw new IOException("video track is missing or too short");

        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Bitmap first = null;
        Bitmap mid = null;
        Bitmap late = null;
        try {
            retriever.setDataSource(file.getAbsolutePath());
            first = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST);
            long midUs = Math.max(400_000L, durationUs / 3);
            long lateUs = Math.max(800_000L, (durationUs * 2) / 3);
            mid = retriever.getFrameAtTime(midUs, MediaMetadataRetriever.OPTION_CLOSEST);
            late = retriever.getFrameAtTime(lateUs, MediaMetadataRetriever.OPTION_CLOSEST);
            if (first == null || mid == null || late == null) {
                throw new IOException("video frames could not be decoded");
            }
            if (!isNotBlackFrame(first) && !isNotBlackFrame(mid) && !isNotBlackFrame(late)) {
                throw new IOException("video frames are pure black");
            }
            if (!framesMove(first, mid) && !framesMove(mid, late) && !framesMove(first, late)) {
                throw new IOException("video has no visible animation");
            }
        } catch (RuntimeException e) {
            throw new IOException("video frames could not be decoded", e);
        } finally {
            if (first != null && !first.isRecycled()) first.recycle();
            if (mid != null && !mid.isRecycled()) mid.recycle();
            if (late != null && !late.isRecycled()) late.recycle();
            try { retriever.release(); } catch (RuntimeException ignored) {}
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
        return lumaSum / (16 * 9) >= 4;
    }

    /** Compare small samples so a still image or low-noise drawing wrapped in MP4 is rejected. */
    private static boolean framesMove(Bitmap first, Bitmap second) {
        Bitmap a = Bitmap.createScaledBitmap(first, 24, 14, true);
        Bitmap b = Bitmap.createScaledBitmap(second, 24, 14, true);
        int changed = 0;
        long difference = 0;
        try {
            for (int y = 0; y < 14; y++) {
                for (int x = 0; x < 24; x++) {
                    int ca = a.getPixel(x, y);
                    int cb = b.getPixel(x, y);
                    int delta = Math.abs(Color.red(ca) - Color.red(cb))
                            + Math.abs(Color.green(ca) - Color.green(cb))
                            + Math.abs(Color.blue(ca) - Color.blue(cb));
                    difference += delta;
                    if (delta >= 36) changed++;
                }
            }
        } finally {
            if (a != first && a != second) a.recycle();
            if (b != first && b != second && b != a) b.recycle();
        }
        return changed >= 14 && difference / (24 * 14) >= 3;
    }

    private interface ProgressListener {
        void onProgress(int percent);
    }

    /**
     * Applies the downloaded background: the launcher draws it behind every screen.
     *
     * <p>This changes the launcher only. It deliberately does not touch the system wallpaper: a
     * background picked inside the app is not a request to repaint the whole device.</p>
     */
    public static void apply(Context context, File file, String title) {
        apply(context, file, title, file == null ? null : file.getName().replaceAll("\\.[^.]+$", ""));
    }

    /** @param sourceId id of the wallpaper the file came from, so its card can be marked as applied */
    public static void apply(Context context, File file, String title, String sourceId) {
        NemesisApplication.sExecutorService.execute(() -> {
            setCurrent(context, file, title, sourceId);
            Tools.runOnUiThread(() -> notifyChanged(context));
        });
    }

    /** @return the path of the prefs file, so a static lookup works without a context */
    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** @return the background that is currently applied, or null */
    public static File getCurrent() {
        Context context = ContextExecutor.getContext();
        if (context == null) return null;
        SharedPreferences preferences = prefs(context);
        String path = preferences.getString(KEY_CURRENT, null);
        if (path == null) return null;
        File file = new File(path);
        return file.canRead() ? file : null;
    }

    public static String getCurrentTitle() {
        Context context = ContextExecutor.getContext();
        if (context == null) return null;
        return prefs(context).getString(KEY_CURRENT + "_title", null);
    }

    public static void setCurrent(Context context, File file, String title) {
        setCurrent(context, file, title, file == null ? null : file.getName().replaceAll("\\.[^.]+$", ""));
    }

    public static void setCurrent(Context context, File file, String title, String sourceId) {
        SharedPreferences.Editor editor = prefs(context).edit();
        if (file == null) {
            editor.remove(KEY_CURRENT).remove(KEY_CURRENT + "_title").remove(KEY_CURRENT + "_source");
        } else {
            editor.putString(KEY_CURRENT, file.getAbsolutePath());
            editor.putString(KEY_CURRENT + "_title", title);
            editor.putString(KEY_CURRENT + "_source", sourceId);
            remember(context, file, title);
        }
        editor.apply();
    }

    /** @return true when the wallpaper with this id is the background in use */
    public static boolean isApplied(String id) {
        if (id == null) return false;
        Context context = ContextExecutor.getContext();
        if (context == null) return false;
        File current = getCurrent();
        if (current == null) return false;
        String source = prefs(context).getString(KEY_CURRENT + "_source", null);
        return id.equals(source) || id.equals(current.getName().replaceAll("\\.[^.]+$", ""));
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
            for (int i = 0; i < library.length() && updated.length() < 12; i++) {
                JSONObject other = library.optJSONObject(i);
                if (other == null) continue;
                if (file.getAbsolutePath().equals(other.optString("path"))) continue;
                updated.put(other);
            }
            preferences.edit().putString(KEY_LIBRARY, updated.toString()).apply();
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

    private static String sanitize(String id) {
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
