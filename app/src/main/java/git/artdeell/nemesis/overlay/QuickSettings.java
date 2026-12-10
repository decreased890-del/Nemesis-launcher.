package git.artdeell.nemesis.overlay;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import java.util.Locale;

import git.artdeell.nemesis.rust.RustConfigStore;
import git.artdeell.nemesis.utils.MCOptionUtils;

/**
 * Edition-specific backends for the in-game "Quick settings" and "Sensitivity" sub-panels.
 *
 * <p>Java (Minecraft) writes {@code options.txt} through {@link MCOptionUtils} (the same file the
 * game reads; the launcher and the game share the static parameter map). Rust Edition writes its
 * own {@code options.txt} / {@code nemesis-touch.json} through {@link RustConfigStore}.
 *
 * <p>FPS uses {@code maxFps} on both editions (260 = unlimited). Render distance uses
 * {@code renderDistance} (chunks). "Shaders" toggles OptiFine-style {@code allowShaders} — known to
 * work with OptiFine on Java; on Rust the key is written to its options file where it may be
 * honored by the engine (shaderpacks are supported there) and is otherwise inert. Look/aim map to
 * {@code mouseSensitivity}/{@code zoomSensitivity} on Java and
 * {@code sensitivity}/{@code virtual_mouse_sensitivity} on Rust.
 *
 * <p>Values are also mirrored into the launcher's preferences and re-applied once at the next
 * game start (see {@link OverlayQuickSettings}) because the game rewrites its options file from
 * memory on exit, discarding mid-session file edits.
 */
public interface QuickSettings {
    int MAX_FPS_LIMIT = 260;
    int DEFAULT_FPS = 120;
    int DEFAULT_DISTANCE = 12;
    int DEFAULT_SHADERS = 0; // 0 off, 1 on — see getAllowShaders()

    int getMaxFps();
    void setMaxFps(int fps);
    int getRenderDistance();
    void setRenderDistance(int chunks);
    boolean getAllowShaders();
    void setAllowShaders(boolean allow);

    int getLookPercent();
    void setLookPercent(int pct);
    int getAimPercent();
    void setAimPercent(int pct);
    int sensitivityProgressMax();
    int sensitivityProgressMin();
    int sensitivitySeekBase(); // subtract from store value to get seek progress

    final class JavaQuickSettings implements QuickSettings {
        @Override public int getMaxFps() {
            if (OverlayQuickSettings.has(OverlayQuickSettings.KEY_FPS)) {
                return OverlayQuickSettings.getInt(OverlayQuickSettings.KEY_FPS, DEFAULT_FPS);
            }
            return parseClamped(MCOptionUtils.get("maxFps"), DEFAULT_FPS, 10, MAX_FPS_LIMIT);
        }
        @Override public void setMaxFps(int fps) {
            int v = clamp(fps, 10, MAX_FPS_LIMIT);
            OverlayQuickSettings.putJava(OverlayQuickSettings.KEY_FPS, v);
            MCOptionUtils.set("maxFps", String.valueOf(v));
            safeSave();
        }
        @Override public int getRenderDistance() {
            if (OverlayQuickSettings.has(OverlayQuickSettings.KEY_DISTANCE)) {
                return OverlayQuickSettings.getInt(OverlayQuickSettings.KEY_DISTANCE, DEFAULT_DISTANCE);
            }
            return parseClamped(MCOptionUtils.get("renderDistance"), DEFAULT_DISTANCE, 2, 32);
        }
        @Override public void setRenderDistance(int chunks) {
            int v = clamp(chunks, 2, 32);
            OverlayQuickSettings.putJava(OverlayQuickSettings.KEY_DISTANCE, v);
            MCOptionUtils.set("renderDistance", String.valueOf(v));
            safeSave();
        }
        @Override public boolean getAllowShaders() {
            if (OverlayQuickSettings.has(OverlayQuickSettings.KEY_SHADERS)) {
                return OverlayQuickSettings.getBoolean(OverlayQuickSettings.KEY_SHADERS, false);
            }
            String v = MCOptionUtils.get("allowShaders");
            return v != null && v.trim().toLowerCase(Locale.ROOT).startsWith("true");
        }
        @Override public void setAllowShaders(boolean allow) {
            OverlayQuickSettings.putJava(OverlayQuickSettings.KEY_SHADERS, allow);
            MCOptionUtils.set("allowShaders", allow ? "true" : "false");
            safeSave();
        }
        @Override public int getLookPercent() {
            if (OverlayQuickSettings.has(OverlayQuickSettings.KEY_LOOK_JAVA)) {
                return OverlayQuickSettings.getInt(OverlayQuickSettings.KEY_LOOK_JAVA, 50);
            }
            return Math.round(parseClampedFloat(MCOptionUtils.get("mouseSensitivity"), 0.5f, 0f, 1f) * 100f);
        }
        @Override public void setLookPercent(int pct) {
            int v = clamp(pct, 0, 100);
            OverlayQuickSettings.putJava(OverlayQuickSettings.KEY_LOOK_JAVA, v);
            MCOptionUtils.set("mouseSensitivity", String.format(Locale.US, "%.2f", v / 100f));
            safeSave();
        }
        @Override public int getAimPercent() {
            if (OverlayQuickSettings.has(OverlayQuickSettings.KEY_AIM_JAVA)) {
                return OverlayQuickSettings.getInt(OverlayQuickSettings.KEY_AIM_JAVA, 50);
            }
            String v = MCOptionUtils.get("zoomSensitivity");
            float def = parseClampedFloat(MCOptionUtils.get("mouseSensitivity"), 0.5f, 0f, 1f);
            return Math.round(parseClampedFloat(v, def, 0f, 1f) * 100f);
        }
        @Override public void setAimPercent(int pct) {
            int v = clamp(pct, 0, 100);
            OverlayQuickSettings.putJava(OverlayQuickSettings.KEY_AIM_JAVA, v);
            MCOptionUtils.set("zoomSensitivity", String.format(Locale.US, "%.2f", v / 100f));
            safeSave();
        }
        @Override public int sensitivityProgressMax() { return 100; }
        @Override public int sensitivityProgressMin() { return 0; }
        @Override public int sensitivitySeekBase() { return 0; }

        private static void safeSave() {
            try {
                MCOptionUtils.save();
            } catch (Throwable t) {
                Log.w("NemesisOverlay", "Failed to save options.txt", t);
            }
        }
    }

    final class RustQuickSettings implements QuickSettings {
        private static final int TOUCH_MIN = 10;   // 0.10x
        private static final int TOUCH_MAX = 300;  // 3.00x
        private final RustConfigStore mStore;

        public RustQuickSettings(@NonNull Context context) {
            mStore = new RustConfigStore(context);
        }

        @Override public int getMaxFps() {
            if (OverlayQuickSettings.has(OverlayQuickSettings.KEY_FPS)) {
                return OverlayQuickSettings.getInt(OverlayQuickSettings.KEY_FPS, DEFAULT_FPS);
            }
            return mStore.getOptionInt("maxFps", DEFAULT_FPS, 10, MAX_FPS_LIMIT);
        }
        @Override public void setMaxFps(int fps) {
            int v = clamp(fps, 10, MAX_FPS_LIMIT);
            OverlayQuickSettings.putRust(OverlayQuickSettings.KEY_FPS, v);
            mStore.setOption("maxFps", String.valueOf(v));
        }
        @Override public int getRenderDistance() {
            if (OverlayQuickSettings.has(OverlayQuickSettings.KEY_DISTANCE)) {
                return OverlayQuickSettings.getInt(OverlayQuickSettings.KEY_DISTANCE, 12);
            }
            return mStore.getOptionInt("renderDistance", 8, 2, 32);
        }
        @Override public void setRenderDistance(int chunks) {
            int v = clamp(chunks, 2, 32);
            OverlayQuickSettings.putRust(OverlayQuickSettings.KEY_DISTANCE, v);
            mStore.setOption("renderDistance", String.valueOf(v));
        }
        @Override public boolean getAllowShaders() {
            if (OverlayQuickSettings.has(OverlayQuickSettings.KEY_SHADERS)) {
                return OverlayQuickSettings.getBoolean(OverlayQuickSettings.KEY_SHADERS, false);
            }
            return mStore.getOptionBool("allowShaders", false);
        }
        @Override public void setAllowShaders(boolean allow) {
            OverlayQuickSettings.putRust(OverlayQuickSettings.KEY_SHADERS, allow);
            mStore.setOption("allowShaders", allow ? "true" : "false");
        }
        @Override public int getLookPercent() {
            if (OverlayQuickSettings.has(OverlayQuickSettings.KEY_LOOK_RUST)) {
                return OverlayQuickSettings.getInt(OverlayQuickSettings.KEY_LOOK_RUST, 100);
            }
            return Math.round(mStore.getTouchSensitivity() * 100f);
        }
        @Override public void setLookPercent(int pct) {
            int v = clamp(pct, TOUCH_MIN, TOUCH_MAX);
            OverlayQuickSettings.putRust(OverlayQuickSettings.KEY_LOOK_RUST, v);
            mStore.setLookSensitivity(v / 100f);
        }
        @Override public int getAimPercent() {
            if (OverlayQuickSettings.has(OverlayQuickSettings.KEY_AIM_RUST)) {
                return OverlayQuickSettings.getInt(OverlayQuickSettings.KEY_AIM_RUST, 100);
            }
            return Math.round(mStore.getVirtualMouseSensitivity() * 100f);
        }
        @Override public void setAimPercent(int pct) {
            int v = clamp(pct, TOUCH_MIN, TOUCH_MAX);
            OverlayQuickSettings.putRust(OverlayQuickSettings.KEY_AIM_RUST, v);
            mStore.setVirtualMouseSensitivity(v / 100f);
        }
        @Override public int sensitivityProgressMax() { return TOUCH_MAX; }
        @Override public int sensitivityProgressMin() { return TOUCH_MIN; }
        @Override public int sensitivitySeekBase() { return 0; }
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    static int parseClamped(String raw, int def, int min, int max) {
        if (raw == null) return def;
        try {
            return clamp(Integer.parseInt(raw.trim()), min, max);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    static float parseClampedFloat(String raw, float def, float min, float max) {
        if (raw == null) return def;
        try {
            float v = Float.parseFloat(raw.trim());
            return Math.max(min, Math.min(max, v));
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
