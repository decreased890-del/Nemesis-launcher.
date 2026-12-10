package git.artdeell.nemesis.overlay;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import java.util.Locale;

import git.artdeell.nemesis.prefs.LauncherPreferences;
import git.artdeell.nemesis.rust.RustConfigStore;
import git.artdeell.nemesis.utils.MCOptionUtils;

/**
 * Mirror of the in-game overlay's Quick settings / sensitivity in the launcher's own preferences,
 * with a one-shot re-apply at game start ({@link #reapplyJava()} / {@link #reapplyRust(Context)}).
 *
 * <p>Why a mirror instead of trusting options.txt: both editions keep their game options in a
 * plain key:value file that the game rewrites from its own memory on exit, discarding any
 * mid-session file edits. Writing the value alone would silently revert on the next launch.
 *
 * <p>The re-apply happens exactly once — the launch right after the player changed a value in the
 * overlay (tracked by per-edition pending flags). Later in-game changes are never overwritten:
 * after the re-apply the file belongs to the game again. FPS / render distance / shaders are
 * shared between editions (same keys); look/aim sensitivity uses per-edition keys because the
 * scales differ (Java 0–100 vs Rust 10–300).
 */
public final class OverlayQuickSettings {
    public static final String KEY_PENDING_JAVA = "overlayQsPendingJava";
    public static final String KEY_PENDING_RUST = "overlayQsPendingRust";
    public static final String KEY_FPS = "overlayQsFps";
    public static final String KEY_DISTANCE = "overlayQsDistance";
    public static final String KEY_SHADERS = "overlayQsShaders";
    public static final String KEY_LOOK_JAVA = "overlayQsLookJava";
    public static final String KEY_AIM_JAVA = "overlayQsAimJava";
    public static final String KEY_LOOK_RUST = "overlayQsLookRust";
    public static final String KEY_AIM_RUST = "overlayQsAimRust";

    private OverlayQuickSettings() {}

    public static boolean has(String key) {
        try {
            return LauncherPreferences.DEFAULT_PREF != null && LauncherPreferences.DEFAULT_PREF.contains(key);
        } catch (Throwable t) {
            return false;
        }
    }

    public static int getInt(String key, int def) {
        try {
            return LauncherPreferences.DEFAULT_PREF != null
                    ? LauncherPreferences.DEFAULT_PREF.getInt(key, def) : def;
        } catch (Throwable t) {
            return def;
        }
    }

    public static boolean getBoolean(String key, boolean def) {
        try {
            return LauncherPreferences.DEFAULT_PREF != null
                    ? LauncherPreferences.DEFAULT_PREF.getBoolean(key, def) : def;
        } catch (Throwable t) {
            return def;
        }
    }

    static void putJava(String key, int value) {
        put(key, value, KEY_PENDING_JAVA);
    }

    static void putJava(String key, boolean value) {
        put(key, value, KEY_PENDING_JAVA);
    }

    static void putRust(String key, int value) {
        put(key, value, KEY_PENDING_RUST);
    }

    static void putRust(String key, boolean value) {
        put(key, value, KEY_PENDING_RUST);
    }

    private static void put(String key, int value, String pendingKey) {
        try {
            LauncherPreferences.DEFAULT_PREF.edit()
                    .putInt(key, value).putBoolean(pendingKey, true).apply();
        } catch (Throwable t) {
            Log.w("NemesisOverlay", "Failed to mirror " + key, t);
        }
    }

    private static void put(String key, boolean value, String pendingKey) {
        try {
            LauncherPreferences.DEFAULT_PREF.edit()
                    .putBoolean(key, value).putBoolean(pendingKey, true).apply();
        } catch (Throwable t) {
            Log.w("NemesisOverlay", "Failed to mirror " + key, t);
        }
    }

    /** Called by the Java game before launch: fold pending overlay values into options.txt. */
    public static void reapplyJava() {
        try {
            if (!getBoolean(KEY_PENDING_JAVA, false)) return;
            if (has(KEY_FPS)) MCOptionUtils.set("maxFps", String.valueOf(getInt(KEY_FPS, 120)));
            if (has(KEY_DISTANCE)) MCOptionUtils.set("renderDistance", String.valueOf(getInt(KEY_DISTANCE, 12)));
            if (has(KEY_SHADERS)) MCOptionUtils.set("allowShaders", getBoolean(KEY_SHADERS, false) ? "true" : "false");
            if (has(KEY_LOOK_JAVA)) {
                MCOptionUtils.set("mouseSensitivity",
                        String.format(Locale.US, "%.2f", getInt(KEY_LOOK_JAVA, 50) / 100f));
            }
            if (has(KEY_AIM_JAVA)) {
                MCOptionUtils.set("zoomSensitivity",
                        String.format(Locale.US, "%.2f", getInt(KEY_AIM_JAVA, 50) / 100f));
            }
            try {
                MCOptionUtils.save();
            } catch (Throwable t) {
                Log.w("NemesisOverlay", "Failed to save options.txt on re-apply", t);
            }
            LauncherPreferences.DEFAULT_PREF.edit().putBoolean(KEY_PENDING_JAVA, false).apply();
        } catch (Throwable t) {
            Log.w("NemesisOverlay", "Quick settings re-apply failed", t);
        }
    }

    /** Called by the Rust game before it loads: fold pending overlay values into its config files. */
    public static void reapplyRust(@NonNull Context context) {
        try {
            if (!getBoolean(KEY_PENDING_RUST, false)) return;
            RustConfigStore store = new RustConfigStore(context.getApplicationContext());
            if (has(KEY_FPS)) store.setOption("maxFps", String.valueOf(getInt(KEY_FPS, 120)));
            if (has(KEY_DISTANCE)) store.setOption("renderDistance", String.valueOf(getInt(KEY_DISTANCE, 12)));
            if (has(KEY_SHADERS)) store.setOption("allowShaders", getBoolean(KEY_SHADERS, false) ? "true" : "false");
            if (has(KEY_LOOK_RUST)) {
                store.setLookSensitivity(clampF(getInt(KEY_LOOK_RUST, 100), 10, 300) / 100f);
            }
            if (has(KEY_AIM_RUST)) {
                store.setVirtualMouseSensitivity(clampF(getInt(KEY_AIM_RUST, 100), 10, 300) / 100f);
            }
            LauncherPreferences.DEFAULT_PREF.edit().putBoolean(KEY_PENDING_RUST, false).apply();
        } catch (Throwable t) {
            Log.w("NemesisOverlay", "Quick settings re-apply failed", t);
        }
    }

    static int clampF(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
