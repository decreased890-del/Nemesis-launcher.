package git.artdeell.nemesis.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import java.io.File;

/**
 * The game directory chosen by the user, kept apart from the launcher preferences
 * because the preferences are only loaded once the storage root is known.
 */
public final class StorageRoots {
    private static final String PREFS_NAME = "nemesis_storage";
    private static final String KEY_ROOT = "game_root";
    private static final String KEY_PROMPT_DISMISSED = "prompt_dismissed";

    private StorageRoots() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** @return the directory picked by the user, or null when the default one is in use. */
    @Nullable
    public static String getCustomRoot(Context ctx) {
        return prefs(ctx).getString(KEY_ROOT, null);
    }

    /** @return the picked directory when it is still usable, null otherwise. */
    @Nullable
    public static File getUsableCustomRoot(Context ctx) {
        String path = getCustomRoot(ctx);
        if (path == null) return null;
        File file = new File(path);
        if (!file.isDirectory() || !file.canRead() || !file.canWrite()) return null;
        return file;
    }

    public static void setCustomRoot(Context ctx, @Nullable String path) {
        prefs(ctx).edit().putString(KEY_ROOT, path).apply();
    }

    /** Whether the user already answered "Not Now" to the storage access prompt. */
    public static boolean isPromptDismissed(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PROMPT_DISMISSED, false);
    }

    public static void setPromptDismissed(Context ctx, boolean dismissed) {
        prefs(ctx).edit().putBoolean(KEY_PROMPT_DISMISSED, dismissed).apply();
    }
}
