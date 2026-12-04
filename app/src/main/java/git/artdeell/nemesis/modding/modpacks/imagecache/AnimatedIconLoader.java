package git.artdeell.nemesis.modding.modpacks.imagecache;

import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import java.io.File;

import git.artdeell.nemesis.Tools;

/**
 * Plays an animated mod logo.
 *
 * <p>Mod logos are frequently animated gifs or webps. {@code BitmapFactory} silently returns the
 * first frame of those, so they look dead next to the same logo on the website. Android can decode
 * and animate the whole file, but only from API 28 on; the decode is off the main thread and the
 * result is handed back to the view.</p>
 */
public final class AnimatedIconLoader {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private AnimatedIconLoader() {}

    /**
     * Decodes the cached logo of a mod and, when it is animated, starts playing it on the view.
     *
     * @return nothing: the drawable arrives on the main thread shortly after, and a logo that is
     *         not animated is left to the plain bitmap path of the icon cache
     */
    public static void play(ImageView view, String cacheTag) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        final File file = new File(Tools.DIR_CACHE, "mod_icons/" + cacheTag + ".ca");
        if (!file.canRead()) return;
        NemesisApplicationExecutor.CACHE.execute(() -> {
            Drawable drawable = decode(file);
            if (drawable == null) return;
            MAIN.post(() -> {
                // The view may have been recycled onto another mod by now: the tag guards that.
                Object expected = cacheTag;
                if (!expected.equals(view.getTag())) return;
                view.setImageDrawable(drawable);
            });
        });
    }

    /** One decode of an animated logo, always off the main thread. */
    private static Drawable decode(File file) {
        try {
            ImageDecoder.Source source = ImageDecoder.createSource(file);
            Drawable drawable = ImageDecoder.decodeDrawable(source, (decoder, info, src) -> {
                if (!info.isAnimated()) return;
                int width = info.getSize().getWidth();
                int height = info.getSize().getHeight();
                if (width > 256 || height > 256) {
                    float scale = Math.min(256f / width, 256f / height);
                    decoder.setTargetSize(Math.max(1, (int) (width * scale)),
                            Math.max(1, (int) (height * scale)));
                }
            });
            if (!(drawable instanceof AnimatedImageDrawable)) return null;
            AnimatedImageDrawable animated = (AnimatedImageDrawable) drawable;
            animated.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
            animated.start();
            return animated;
        } catch (Exception e) {
            return null;
        }
    }

    /** Small cache pool, so a scrolling grid does not spawn a thread per logo. */
    private static final class NemesisApplicationExecutor {
        private static final java.util.concurrent.ExecutorService CACHE =
                java.util.concurrent.Executors.newFixedThreadPool(2, runnable -> {
                    Thread thread = new Thread(runnable, "animated-icons");
                    thread.setDaemon(true);
                    return thread;
                });
    }
}
