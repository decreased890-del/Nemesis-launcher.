package git.artdeell.nemesis.input;

import android.graphics.Point;
import android.util.Log;
import android.view.KeyEvent;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import git.artdeell.nemesis.Tools;

/**
 * Converts FoldCraftLauncher (FCL) and ZalithLauncher2 (ZL) control layouts into a native
 * Nemesis v9 layout JSON string that {@link LayoutConverter#internalLoad} understands.
 *
 * <p>Nemesis only loads its own layout schema, which is why importing an FCL or ZL file used to
 * fail with "import failed". External layouts are translated ahead of time into v9 JSON; the
 * result can then flow through the regular layout loader, the control editor and the Rust
 * nemesis-touch.json sync like any native layout.</p>
 *
 * <p>Supported input:</p>
 * <ul>
 *     <li>FCL ("controllerVersion" / "viewGroups"): per-mille xPosition/yPosition over
 *     (screen - button size), PERCENTAGE sizes resolved against SCREEN_WIDTH/SCREEN_HEIGHT or
 *     ABSOLUTE dp sizes, Linux-style keycodes (1000 = left mouse, 1003/1004 = scroll wheel),
 *     event phases (press/click/longPress/doubleClick), bindViewGroup layer toggles.</li>
 *     <li>ZL ("editorVersion" / "layers"): per-10000 position over (screen - button size),
 *     percentage or dp sizes, GLFW key names plus launcher.event.* entries, layers with a
 *     visibilityType and an initial hide flag, normalButtons, textBoxes and joystickButtons.</li>
 * </ul>
 *
 * <p>Key mapping chain: FCL code &rarr; GLFW key name (identical to the GLFW_TO_FCL table used by
 * the reference control-converter) &rarr; Android {@link KeyEvent} code, which is what Nemesis v9
 * stores. ZL mouse events (GLFW_MOUSE_BUTTON_LEFT, MOUSE_SCROLL_UP, ...) and launcher.event.*
 * entries map onto the Nemesis special buttons (primary/secondary/middle mouse, scroll up/down,
 * keyboard toggle, in-game menu).</p>
 *
 * <p>Nemesis has no concept of layers, so layer-related events cannot be reproduced exactly:
 * <ul>
 *     <li>Buttons whose <i>only</i> action is a layer toggle (FCL bindViewGroup, ZL
 *     switch_layer/show_layer/hide_layer) are converted into the global controls visibility
 *     toggle button ({@link ControlData#SPECIALBTN_TOGGLECTRL}). Buttons that combine keys with
 *     layer toggles keep their keys; the layer event is dropped.</li>
 *     <li>Buttons that live in a hidden group/layer (FCL visibility=INVISIBLE, ZL layer
 *     hide=true) are imported with displayInGame=false and displayInMenu=false, i.e. they stay
 *     hidden in-game and in menus, exactly like the source launcher, but can be re-enabled in the
 *     control editor.</li>
 *     <li>ZL send_text and FCL outputText have no equivalent and are dropped. FCL click event
 *     phases (press/click/longPress/doubleClick) are collapsed into a single press action;
 *     autoKeep becomes the Nemesis toggle mode. autoClick (key repeat) is not supported and is
 *     dropped - basic press behavior still works.</li>
 * </ul>
 * Decorative buttons (labels without any action) are imported as no-op buttons.</p>
 *
 * <p>Sizes are converted from screen-relative percentages into fixed dp values using the current
 * display density (same density-independent unit Nemesis uses everywhere). Positions stay fully
 * dynamic through the ${screen_width}/${screen_height} expression system, so the imported layout
 * re-scales to the actual game view.</p>
 */
public final class ExternalLayoutConverter {

    private static final String TAG = "ExternalLayoutConverter";

    /** Why the last {@link #ensureNativeJson} call returned null (or threw); null when it succeeded.
     * Surfaced in the "unsupported layout" error so a failing import says exactly what was wrong
     * instead of a bare version complaint. */
    private static volatile String sLastError;

    /** The reason for the last conversion failure, for error messages; never null after a failure. */
    public static String lastError() {
        return sLastError;
    }

    private static String fail(String reason) {
        sLastError = reason;
        return null;
    }

    /** Same as {@link #fail(String)} but for converters that return a {@link JSONObject}. */
    private static JSONObject failJson(String reason) {
        sLastError = reason;
        return null;
    }

    /** Compact list of a JSON object's keys, for diagnosing unexpected layout formats. */
    private static String describeKeys(JSONObject root) {
        if (root == null) return "no keys";
        StringBuilder sb = new StringBuilder();
        org.json.JSONArray names = root.names();
        if (names == null) return "no keys";
        for (int i = 0; i < names.length(); i++) {
            if (i > 0) sb.append(", ");
            if (i >= 12) { sb.append("…"); break; }
            sb.append(names.optString(i));
        }
        return sb.toString();
    }

    public static final int FORMAT_UNKNOWN = -1;
    public static final int FORMAT_NATIVE = 0;
    public static final int FORMAT_FCL = 1;
    public static final int FORMAT_ZL = 2;
    /** A Rust Edition touch profile ({@code nemesis-touch.json} or an exported preset), not a
     * control layout at all. The Rust Edition importer handles it verbatim; every other caller
     * refuses it with a clear message. */
    public static final int FORMAT_RUST = 3;
    /** PojRusH / Pojav custom touch layout ({@code pojarush} marker, Android keycodes, 0..1
     * fractions for positions). Converted natively; imported files used to land in the ZL
     * converter, which produced zero positioned, unbound controls. */
    public static final int FORMAT_LOTUS = 4;
    /** A recognizable-but-unsupported layout family (e.g. Obsidian PUBG-style HUDs with
     * {@code controles}/{@code nombre}). Refused with a clear message rather than silently
     * importing an empty shell. */
    public static final int FORMAT_UNSUPPORTED = 5;

    private ExternalLayoutConverter() {}

    /**
     * Deletes the {@code .tmp_import_*.json} leftovers that a failed control import can leave
     * behind in the control map directory. They are not valid layouts, and the in-game picker
     * would otherwise offer them (and they accumulate on every retry).
     */
    public static void sweepStaleImportTemps() {
        try {
            long cutoff = System.currentTimeMillis() - 10 * 60 * 1000L;
            File dir = new File(Tools.CTRLMAP_PATH);
            File[] children = dir.listFiles();
            if (children == null) return;
            for (File file : children) {
                String name = file.getName();
                // Only files clearly too old to belong to an in-flight import are removed.
                if (file.isFile() && name.startsWith(".tmp_import_") && name.endsWith(".json")
                        && file.lastModified() < cutoff) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
            }
        } catch (Throwable ignored) {
            // best effort: pickers must not depend on cleanup succeeding
        }
    }

    /** Detect the layout format. Only meaningful for parsed JSON objects. */
    public static int detectFormat(JSONObject root) {
        if (root == null) return FORMAT_UNKNOWN;
        // PojRusH/Pojav custom touch layouts share the ZL marker ("layers") but carry their own
        // schema ("pojarush", "buttons" + "sticks", Android keycodes). They must be detected
        // before the ZL check, or every button converts to an unbound control at (0, 0).
        if (root.has("pojarush")
                || (root.has("buttons") && root.has("sticks") && root.has("layers"))) {
            return FORMAT_LOTUS;
        }
        // Obsidian PUBG-style HUDs (Spanish keys) declare "version": 1 and used to pass through
        // as native layouts with no recognized fields, producing an empty HUD with no error.
        if (root.has("controles") && (root.has("nombre") || root.has("estilo"))) {
            return FORMAT_UNSUPPORTED;
        }
        // Native Nemesis layouts carry "version". Ancient v1 layouts had no version field but did
        // carry mControlDataList; both are handled natively by LayoutConverter.
        if (root.has("version") || root.has("mControlDataList")) return FORMAT_NATIVE;
        if (root.has("viewGroups") || root.has("controllerVersion")) return FORMAT_FCL;
        if (root.has("layers") || root.has("editorVersion")) return FORMAT_ZL;
        // Rust Edition touch profiles carry no Java/FCL/ZL marker, only their own schema's keys.
        if (root.has("control_style") || root.has("input_selection")
                || root.has("button_visibility") || root.has("active_goy_preset")
                || root.has("virtual_mouse_sensitivity")
                || (root.has("layouts") && root.has("custom_buttons"))) {
            return FORMAT_RUST;
        }
        return FORMAT_UNKNOWN;
    }

    /**
     * True when the file parses as a Rust Edition touch profile ({@code nemesis-touch.json})
     * rather than a control layout. Import surfaces use this to route touch profiles into the
     * Rust touch profile importer instead of rejecting them.
     */
    public static boolean isRustTouchProfile(File file) {
        try {
            LayoutBitmaps.ControlsContainer container = LayoutBitmaps.load(file);
            JSONObject root = new JSONObject(stripJsonPreamble(container.mControlsJson));
            return detectFormat(root) == FORMAT_RUST;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Returns a JSON string that {@link LayoutConverter#internalLoad} accepts.
     * Native input is returned unchanged; external input is converted to native v9.
     * Returns {@code null} when the input is not a supported control layout.
     */
    public static String ensureNativeJson(String json) {
        json = stripJsonPreamble(json);
        if (json == null) return fail("the file is empty");
        sLastError = null;
        final JSONObject root;
        try {
            root = new JSONObject(json);
        } catch (JSONException e) {
            return fail("not a JSON object: " + e.getMessage());
        }
        switch (detectFormat(root)) {
            case FORMAT_NATIVE:
                return json;
            case FORMAT_FCL:
                return safeConvert(() -> convertFcl(root), "FCL");
            case FORMAT_ZL:
                return safeConvert(() -> convertZl(root), "ZL");
            case FORMAT_LOTUS:
                return safeConvert(() -> convertLotus(root), "PojRusH");
            case FORMAT_UNSUPPORTED:
                return fail("this is an Obsidian-style HUD layout ('controles'), which Nemesis "
                        + "cannot import; re-export it as a Nemesis, ZL2 (.json from the Zalith "
                        + "editor) or FCL layout instead");
            case FORMAT_RUST:
                return fail("this is a Rust Edition touch profile, not a control layout; "
                        + "import it from the Rust Edition controls settings instead");
            default:
                return fail("unknown control layout format (top-level keys: " + describeKeys(root) + ")");
        }
    }

    /**
     * Strip a leading UTF-8 BOM and any leading blank characters, and cut anything before the
     * first '{' and after the last '}' of the text. ZL2 and FCL layout files saved by desktop
     * editors frequently start with a BOM or a header line and occasionally carry trailing junk,
     * all of which org.json rejects with an opaque "corrupted" message.
     */
    public static String stripJsonPreamble(String json) {
        if (json == null) return null;
        int len = json.length();
        int i = 0;
        while (i < len) {
            char c = json.charAt(i);
            if (c == '\uFEFF') { i++; continue; }
            if (c <= ' ') { i++; continue; }
            break;
        }
        // Anything before the first '{' (BOMs already skipped) is not part of the layout object
        if (i < len && json.charAt(i) != '{') {
            int first = json.indexOf('{', i);
            if (first > i) i = first;
        }
        String trimmed = json.substring(i);
        // And anything after the last '}' cannot belong to the layout object either
        int last = trimmed.lastIndexOf('}');
        if (last >= 0 && last < trimmed.length() - 1) {
            trimmed = trimmed.substring(0, last + 1);
        }
        return trimmed;
    }

    /**
     * Parse and load a native-or-external control layout. Returns {@code null} when the layout
     * is unsupported or malformed (callers show the "invalid file" message).
     */
    public static CustomControls loadAuto(Point size, String json) {
        String nativeJson = ensureNativeJson(json);
        if (nativeJson == null) return null;
        try {
            return LayoutConverter.internalLoad(size, nativeJson);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to load layout", e);
            return null;
        }
    }

    /**
     * If external-to-native conversion produced a different JSON, rewrite the file in place as
     * native v9 so subsequent loads take the plain path. Failure is non-fatal: call sites use
     * {@link #loadAuto} or {@link LayoutConverter#loadAndConvertIfNecessary}, which re-convert on
     * the fly anyway.
     */
    public static void persistNativeIfConverted(File file, String originalJson, String nativeJson,
                                                LayoutBitmaps bitmaps) throws IOException {
        if (nativeJson == null || nativeJson.equals(originalJson)) return;
        try (FileOutputStream fos = new FileOutputStream(file)) {
            LayoutBitmaps.store(fos, new LayoutBitmaps.ControlsContainer(nativeJson, bitmaps));
        }
    }

    private interface ThrowingSupplier {
        JSONObject get() throws JSONException;
    }

    private static String safeConvert(ThrowingSupplier supplier, String what) {
        try {
            JSONObject converted = supplier.get();
            if (converted == null) {
                // The converters explain themselves via fail(); if they returned null without
                // noting a reason, say something useful rather than a bare null.
                if (sLastError == null) {
                    sLastError = what + " layout: produced no controls (nothing to import)";
                }
                return null;
            }
            return converted.toString();
        } catch (Exception e) {
            // JSONException (checked), NumberFormatException, ArithmeticException and friends
            Log.w(TAG, "Failed to convert " + what + " layout", e);
            return fail(what + " layout: " + e);
        }
    }

    // ---------------------------------------------------------------------------
    // Geometry helpers
    // ---------------------------------------------------------------------------

    private static float density() {
        if (Tools.currentDisplayMetrics != null && Tools.currentDisplayMetrics.density > 0f) {
            return Tools.currentDisplayMetrics.density;
        }
        return 2f;
    }

    /** Landscape reference size in pixels; external layouts are authored for landscape screens. */
    private static float referencePx(boolean width) {
        float w = Tools.currentDisplayMetrics != null ? Tools.currentDisplayMetrics.widthPixels : 1920f;
        float h = Tools.currentDisplayMetrics != null ? Tools.currentDisplayMetrics.heightPixels : 1080f;
        if (w <= 0 || h <= 0) { w = 1920f; h = 1080f; }
        if (h > w) {
            float tmp = w;
            w = h;
            h = tmp;
        }
        return width ? w : h;
    }

    private static float pxToDp(float px) {
        return px / density();
    }

    private static float clampFloat(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }

    /** Format a 0..1 fraction for an exp4j expression without scientific notation. */
    private static String fraction(double v) {
        String s = String.format(Locale.US, "%.6f", v);
        if (s.indexOf('.') >= 0) {
            int end = s.length();
            while (end > 0 && s.charAt(end - 1) == '0') end--;
            if (end > 0 && s.charAt(end - 1) == '.') end--;
            s = s.substring(0, end);
        }
        return s;
    }

    private static String dynamicPos(boolean xAxis, double posFraction) {
        double clamped = clampFloat((float) posFraction, -0.25f, 1.25f);
        if (xAxis) {
            return "(${screen_width} - ${width}) * " + fraction(clamped);
        }
        return "(${screen_height} - ${height}) * " + fraction(clamped);
    }

    /** Resolve a percentage (0..1 fraction) against the given size reference into dp. */
    private static float percentageToDp(double fraction, String reference) {
        String ref = reference == null ? "" : reference.toLowerCase(Locale.US);
        boolean useWidth = ref.contains("width"); // screen_width / SCREEN_WIDTH
        float refPx = referencePx(useWidth);
        return pxToDp((float) (fraction * refPx));
    }

    private static double optDoubleClamped(JSONObject obj, String key, double fallback, double min, double max) {
        double v = obj.optDouble(key, fallback);
        if (Double.isNaN(v) || Double.isInfinite(v)) v = fallback;
        return Math.max(min, Math.min(max, v));
    }

    // ---------------------------------------------------------------------------
    // Keycode mapping
    // ---------------------------------------------------------------------------

    /**
     * Sunrise-style key tokens (as written by ZL2 layouts that were imported from or synced
     * with Starling/Sunrise) to GLFW key names. Derived from the reference converter's
     * ZL_KEY_ALIASES table. GLFW_KEY_ and MOUSE_ tokens are passed through verbatim; this map
     * only applies to the lowercase token namespace.
     */
    private static final Map<String, String> ZL_KEY_ALIASES = new HashMap<>();

    static {
        zlAlias("key.mouse.left", "GLFW_MOUSE_BUTTON_LEFT");
        zlAlias("key.mouse.right", "GLFW_MOUSE_BUTTON_RIGHT");
        zlAlias("key.mouse.middle", "GLFW_MOUSE_BUTTON_MIDDLE");
        zlAlias("key.mouse.4", "GLFW_MOUSE_BUTTON_4");
        zlAlias("key.mouse.5", "GLFW_MOUSE_BUTTON_5");
        zlAlias("key.mouse.6", "GLFW_MOUSE_BUTTON_6");
        zlAlias("key.mouse.7", "GLFW_MOUSE_BUTTON_7");
        zlAlias("key.mouse.8", "GLFW_MOUSE_BUTTON_8");
        zlAlias("key.keyboard.unknown", "GLFW_KEY_UNKNOWN");
        zlAlias("key.keyboard.num.lock", "GLFW_KEY_NUM_LOCK");
        zlAlias("key.keyboard.keypad.0", "GLFW_KEY_KP_0");
        zlAlias("key.keyboard.keypad.1", "GLFW_KEY_KP_1");
        zlAlias("key.keyboard.keypad.2", "GLFW_KEY_KP_2");
        zlAlias("key.keyboard.keypad.3", "GLFW_KEY_KP_3");
        zlAlias("key.keyboard.keypad.4", "GLFW_KEY_KP_4");
        zlAlias("key.keyboard.keypad.5", "GLFW_KEY_KP_5");
        zlAlias("key.keyboard.keypad.6", "GLFW_KEY_KP_6");
        zlAlias("key.keyboard.keypad.7", "GLFW_KEY_KP_7");
        zlAlias("key.keyboard.keypad.8", "GLFW_KEY_KP_8");
        zlAlias("key.keyboard.keypad.9", "GLFW_KEY_KP_9");
        zlAlias("key.keyboard.keypad.add", "GLFW_KEY_KP_ADD");
        zlAlias("key.keyboard.keypad.decimal", "GLFW_KEY_KP_DECIMAL");
        zlAlias("key.keyboard.keypad.enter", "GLFW_KEY_KP_ENTER");
        zlAlias("key.keyboard.keypad.equal", "GLFW_KEY_KP_EQUAL");
        zlAlias("key.keyboard.keypad.multiply", "GLFW_KEY_KP_MULTIPLY");
        zlAlias("key.keyboard.keypad.divide", "GLFW_KEY_KP_DIVIDE");
        zlAlias("key.keyboard.keypad.subtract", "GLFW_KEY_KP_SUBTRACT");
        zlAlias("key.keyboard.down", "GLFW_KEY_DOWN");
        zlAlias("key.keyboard.left", "GLFW_KEY_LEFT");
        zlAlias("key.keyboard.right", "GLFW_KEY_RIGHT");
        zlAlias("key.keyboard.up", "GLFW_KEY_UP");
        zlAlias("key.keyboard.apostrophe", "GLFW_KEY_APOSTROPHE");
        zlAlias("key.keyboard.backslash", "GLFW_KEY_BACKSLASH");
        zlAlias("key.keyboard.comma", "GLFW_KEY_COMMA");
        zlAlias("key.keyboard.equal", "GLFW_KEY_EQUAL");
        zlAlias("key.keyboard.grave.accent", "GLFW_KEY_GRAVE_ACCENT");
        zlAlias("key.keyboard.left.bracket", "GLFW_KEY_LEFT_BRACKET");
        zlAlias("key.keyboard.minus", "GLFW_KEY_MINUS");
        zlAlias("key.keyboard.period", "GLFW_KEY_PERIOD");
        zlAlias("key.keyboard.right.bracket", "GLFW_KEY_RIGHT_BRACKET");
        zlAlias("key.keyboard.semicolon", "GLFW_KEY_SEMICOLON");
        zlAlias("key.keyboard.slash", "GLFW_KEY_SLASH");
        zlAlias("key.keyboard.space", "GLFW_KEY_SPACE");
        zlAlias("key.keyboard.tab", "GLFW_KEY_TAB");
        zlAlias("key.keyboard.left.alt", "GLFW_KEY_LEFT_ALT");
        zlAlias("key.keyboard.left.control", "GLFW_KEY_LEFT_CONTROL");
        zlAlias("key.keyboard.left.shift", "GLFW_KEY_LEFT_SHIFT");
        zlAlias("key.keyboard.left.win", "GLFW_KEY_LEFT_SUPER");
        zlAlias("key.keyboard.left.super", "GLFW_KEY_LEFT_SUPER");
        zlAlias("key.keyboard.left.meta", "GLFW_KEY_LEFT_SUPER");
        zlAlias("key.keyboard.right.alt", "GLFW_KEY_RIGHT_ALT");
        zlAlias("key.keyboard.right.control", "GLFW_KEY_RIGHT_CONTROL");
        zlAlias("key.keyboard.right.shift", "GLFW_KEY_RIGHT_SHIFT");
        zlAlias("key.keyboard.right.win", "GLFW_KEY_RIGHT_SUPER");
        zlAlias("key.keyboard.right.super", "GLFW_KEY_RIGHT_SUPER");
        zlAlias("key.keyboard.right.meta", "GLFW_KEY_RIGHT_SUPER");
        zlAlias("key.keyboard.enter", "GLFW_KEY_ENTER");
        zlAlias("key.keyboard.escape", "GLFW_KEY_ESCAPE");
        zlAlias("key.keyboard.backspace", "GLFW_KEY_BACKSPACE");
        zlAlias("key.keyboard.delete", "GLFW_KEY_DELETE");
        zlAlias("key.keyboard.end", "GLFW_KEY_END");
        zlAlias("key.keyboard.home", "GLFW_KEY_HOME");
        zlAlias("key.keyboard.insert", "GLFW_KEY_INSERT");
        zlAlias("key.keyboard.page.down", "GLFW_KEY_PAGE_DOWN");
        zlAlias("key.keyboard.page.up", "GLFW_KEY_PAGE_UP");
        zlAlias("key.keyboard.caps.lock", "GLFW_KEY_CAPS_LOCK");
        zlAlias("key.keyboard.pause", "GLFW_KEY_PAUSE");
        zlAlias("key.keyboard.scroll.lock", "GLFW_KEY_SCROLL_LOCK");
        zlAlias("key.keyboard.menu", "GLFW_KEY_MENU");
        zlAlias("key.keyboard.print.screen", "GLFW_KEY_PRINT_SCREEN");
        zlAlias("key.keyboard.world.1", "GLFW_KEY_WORLD_1");
        zlAlias("key.keyboard.world.2", "GLFW_KEY_WORLD_2");
        zlAlias("key.keyboard.keypad.separator", "GLFW_KEY_KP_DECIMAL");
        zlAlias("key.keyboard.0", "GLFW_KEY_0");
        zlAlias("key.keyboard.1", "GLFW_KEY_1");
        zlAlias("key.keyboard.2", "GLFW_KEY_2");
        zlAlias("key.keyboard.3", "GLFW_KEY_3");
        zlAlias("key.keyboard.4", "GLFW_KEY_4");
        zlAlias("key.keyboard.5", "GLFW_KEY_5");
        zlAlias("key.keyboard.6", "GLFW_KEY_6");
        zlAlias("key.keyboard.7", "GLFW_KEY_7");
        zlAlias("key.keyboard.8", "GLFW_KEY_8");
        zlAlias("key.keyboard.9", "GLFW_KEY_9");
        zlAlias("key.keyboard.a", "GLFW_KEY_A");
        zlAlias("key.keyboard.b", "GLFW_KEY_B");
        zlAlias("key.keyboard.c", "GLFW_KEY_C");
        zlAlias("key.keyboard.d", "GLFW_KEY_D");
        zlAlias("key.keyboard.e", "GLFW_KEY_E");
        zlAlias("key.keyboard.f", "GLFW_KEY_F");
        zlAlias("key.keyboard.g", "GLFW_KEY_G");
        zlAlias("key.keyboard.h", "GLFW_KEY_H");
        zlAlias("key.keyboard.i", "GLFW_KEY_I");
        zlAlias("key.keyboard.j", "GLFW_KEY_J");
        zlAlias("key.keyboard.k", "GLFW_KEY_K");
        zlAlias("key.keyboard.l", "GLFW_KEY_L");
        zlAlias("key.keyboard.m", "GLFW_KEY_M");
        zlAlias("key.keyboard.n", "GLFW_KEY_N");
        zlAlias("key.keyboard.o", "GLFW_KEY_O");
        zlAlias("key.keyboard.p", "GLFW_KEY_P");
        zlAlias("key.keyboard.q", "GLFW_KEY_Q");
        zlAlias("key.keyboard.r", "GLFW_KEY_R");
        zlAlias("key.keyboard.s", "GLFW_KEY_S");
        zlAlias("key.keyboard.t", "GLFW_KEY_T");
        zlAlias("key.keyboard.u", "GLFW_KEY_U");
        zlAlias("key.keyboard.v", "GLFW_KEY_V");
        zlAlias("key.keyboard.w", "GLFW_KEY_W");
        zlAlias("key.keyboard.x", "GLFW_KEY_X");
        zlAlias("key.keyboard.y", "GLFW_KEY_Y");
        zlAlias("key.keyboard.z", "GLFW_KEY_Z");
        zlAlias("key.keyboard.f1", "GLFW_KEY_F1");
        zlAlias("key.keyboard.f2", "GLFW_KEY_F2");
        zlAlias("key.keyboard.f3", "GLFW_KEY_F3");
        zlAlias("key.keyboard.f4", "GLFW_KEY_F4");
        zlAlias("key.keyboard.f5", "GLFW_KEY_F5");
        zlAlias("key.keyboard.f6", "GLFW_KEY_F6");
        zlAlias("key.keyboard.f7", "GLFW_KEY_F7");
        zlAlias("key.keyboard.f8", "GLFW_KEY_F8");
        zlAlias("key.keyboard.f9", "GLFW_KEY_F9");
        zlAlias("key.keyboard.f10", "GLFW_KEY_F10");
        zlAlias("key.keyboard.f11", "GLFW_KEY_F11");
        zlAlias("key.keyboard.f12", "GLFW_KEY_F12");
        zlAlias("key.keyboard.f13", "GLFW_KEY_F13");
        zlAlias("key.keyboard.f14", "GLFW_KEY_F14");
        zlAlias("key.keyboard.f15", "GLFW_KEY_F15");
        zlAlias("key.keyboard.f16", "GLFW_KEY_F16");
        zlAlias("key.keyboard.f17", "GLFW_KEY_F17");
        zlAlias("key.keyboard.f18", "GLFW_KEY_F18");
        zlAlias("key.keyboard.f19", "GLFW_KEY_F19");
        zlAlias("key.keyboard.f20", "GLFW_KEY_F20");
        zlAlias("key.keyboard.f21", "GLFW_KEY_F21");
        zlAlias("key.keyboard.f22", "GLFW_KEY_F22");
        zlAlias("key.keyboard.f23", "GLFW_KEY_F23");
        zlAlias("key.keyboard.f24", "GLFW_KEY_F24");
        zlAlias("key.keyboard.f25", "GLFW_KEY_F25");
    }

    private static void zlAlias(String token, String glfw) {
        ZL_KEY_ALIASES.put(token, glfw);
    }


    /** FCL codes that live outside the GLFW range: mouse buttons and the scroll wheel. */
    private static final int FCL_MOUSE_LEFT = 1000;
    private static final int FCL_MOUSE_MIDDLE = 1001;
    private static final int FCL_MOUSE_RIGHT = 1002;
    private static final int FCL_SCROLL_UP = 1003;
    private static final int FCL_SCROLL_DOWN = 1004;

    /** FCL (Linux input-event-ish) code -> GLFW key name. Identical to the reference converter tables. */
    private static final Map<Integer, String> FCL_TO_GLFW = new HashMap<>();

    static {
        fcl(240, "GLFW_KEY_UNKNOWN");
        fcl(57, "GLFW_KEY_SPACE");
        fcl(40, "GLFW_KEY_APOSTROPHE");
        fcl(51, "GLFW_KEY_COMMA");
        fcl(12, "GLFW_KEY_MINUS");
        fcl(52, "GLFW_KEY_PERIOD");
        fcl(53, "GLFW_KEY_SLASH");
        fcl(11, "GLFW_KEY_0");
        fcl(2, "GLFW_KEY_1");
        fcl(3, "GLFW_KEY_2");
        fcl(4, "GLFW_KEY_3");
        fcl(5, "GLFW_KEY_4");
        fcl(6, "GLFW_KEY_5");
        fcl(7, "GLFW_KEY_6");
        fcl(8, "GLFW_KEY_7");
        fcl(9, "GLFW_KEY_8");
        fcl(10, "GLFW_KEY_9");
        fcl(39, "GLFW_KEY_SEMICOLON");
        fcl(13, "GLFW_KEY_EQUAL");
        fcl(30, "GLFW_KEY_A");
        fcl(48, "GLFW_KEY_B");
        fcl(46, "GLFW_KEY_C");
        fcl(32, "GLFW_KEY_D");
        fcl(18, "GLFW_KEY_E");
        fcl(33, "GLFW_KEY_F");
        fcl(34, "GLFW_KEY_G");
        fcl(35, "GLFW_KEY_H");
        fcl(23, "GLFW_KEY_I");
        fcl(36, "GLFW_KEY_J");
        fcl(37, "GLFW_KEY_K");
        fcl(38, "GLFW_KEY_L");
        fcl(50, "GLFW_KEY_M");
        fcl(49, "GLFW_KEY_N");
        fcl(24, "GLFW_KEY_O");
        fcl(25, "GLFW_KEY_P");
        fcl(16, "GLFW_KEY_Q");
        fcl(19, "GLFW_KEY_R");
        fcl(31, "GLFW_KEY_S");
        fcl(20, "GLFW_KEY_T");
        fcl(22, "GLFW_KEY_U");
        fcl(47, "GLFW_KEY_V");
        fcl(17, "GLFW_KEY_W");
        fcl(45, "GLFW_KEY_X");
        fcl(21, "GLFW_KEY_Y");
        fcl(44, "GLFW_KEY_Z");
        fcl(26, "GLFW_KEY_LEFT_BRACKET");
        fcl(27, "GLFW_KEY_RIGHT_BRACKET");
        fcl(43, "GLFW_KEY_BACKSLASH");
        fcl(41, "GLFW_KEY_GRAVE_ACCENT");
        fcl(1, "GLFW_KEY_ESCAPE");
        fcl(28, "GLFW_KEY_ENTER");
        fcl(15, "GLFW_KEY_TAB");
        fcl(14, "GLFW_KEY_BACKSPACE");
        fcl(110, "GLFW_KEY_INSERT");
        fcl(111, "GLFW_KEY_DELETE");
        fcl(106, "GLFW_KEY_RIGHT");
        fcl(105, "GLFW_KEY_LEFT");
        fcl(108, "GLFW_KEY_DOWN");
        fcl(103, "GLFW_KEY_UP");
        fcl(104, "GLFW_KEY_PAGE_UP");
        fcl(109, "GLFW_KEY_PAGE_DOWN");
        fcl(102, "GLFW_KEY_HOME");
        fcl(107, "GLFW_KEY_END");
        fcl(58, "GLFW_KEY_CAPS_LOCK");
        fcl(70, "GLFW_KEY_SCROLL_LOCK");
        fcl(69, "GLFW_KEY_NUM_LOCK");
        fcl(99, "GLFW_KEY_PRINT_SCREEN");
        fcl(119, "GLFW_KEY_PAUSE");
        fcl(59, "GLFW_KEY_F1");
        fcl(60, "GLFW_KEY_F2");
        fcl(61, "GLFW_KEY_F3");
        fcl(62, "GLFW_KEY_F4");
        fcl(63, "GLFW_KEY_F5");
        fcl(64, "GLFW_KEY_F6");
        fcl(65, "GLFW_KEY_F7");
        fcl(66, "GLFW_KEY_F8");
        fcl(67, "GLFW_KEY_F9");
        fcl(68, "GLFW_KEY_F10");
        fcl(87, "GLFW_KEY_F11");
        fcl(88, "GLFW_KEY_F12");
        fcl(183, "GLFW_KEY_F13");
        fcl(184, "GLFW_KEY_F14");
        fcl(185, "GLFW_KEY_F15");
        fcl(186, "GLFW_KEY_F16");
        fcl(187, "GLFW_KEY_F17");
        fcl(188, "GLFW_KEY_F18");
        fcl(189, "GLFW_KEY_F19");
        fcl(190, "GLFW_KEY_F20");
        fcl(191, "GLFW_KEY_F21");
        fcl(192, "GLFW_KEY_F22");
        fcl(193, "GLFW_KEY_F23");
        fcl(194, "GLFW_KEY_F24");
        fcl(82, "GLFW_KEY_KP_0");
        fcl(79, "GLFW_KEY_KP_1");
        fcl(80, "GLFW_KEY_KP_2");
        fcl(81, "GLFW_KEY_KP_3");
        fcl(75, "GLFW_KEY_KP_4");
        fcl(76, "GLFW_KEY_KP_5");
        fcl(77, "GLFW_KEY_KP_6");
        fcl(71, "GLFW_KEY_KP_7");
        fcl(72, "GLFW_KEY_KP_8");
        fcl(73, "GLFW_KEY_KP_9");
        fcl(83, "GLFW_KEY_KP_DECIMAL");
        fcl(98, "GLFW_KEY_KP_DIVIDE");
        fcl(55, "GLFW_KEY_KP_MULTIPLY");
        fcl(74, "GLFW_KEY_KP_SUBTRACT");
        fcl(78, "GLFW_KEY_KP_ADD");
        fcl(96, "GLFW_KEY_KP_ENTER");
        fcl(117, "GLFW_KEY_KP_EQUAL");
        fcl(42, "GLFW_KEY_LEFT_SHIFT");
        fcl(29, "GLFW_KEY_LEFT_CONTROL");
        fcl(56, "GLFW_KEY_LEFT_ALT");
        fcl(125, "GLFW_KEY_LEFT_SUPER");
        fcl(54, "GLFW_KEY_RIGHT_SHIFT");
        fcl(97, "GLFW_KEY_RIGHT_CONTROL");
        fcl(100, "GLFW_KEY_RIGHT_ALT");
        fcl(126, "GLFW_KEY_RIGHT_SUPER");
    }

    private static void fcl(int code, String glfw) {
        FCL_TO_GLFW.put(code, glfw);
    }

    /** GLFW key name -> Android KeyEvent code. */
    private static final Map<String, Integer> GLFW_TO_ANDROID = new HashMap<>();

    static {
        g("GLFW_KEY_UNKNOWN", KeyEvent.KEYCODE_UNKNOWN);
        g("GLFW_KEY_SPACE", KeyEvent.KEYCODE_SPACE);
        g("GLFW_KEY_APOSTROPHE", KeyEvent.KEYCODE_APOSTROPHE);
        g("GLFW_KEY_COMMA", KeyEvent.KEYCODE_COMMA);
        g("GLFW_KEY_MINUS", KeyEvent.KEYCODE_MINUS);
        g("GLFW_KEY_PERIOD", KeyEvent.KEYCODE_PERIOD);
        g("GLFW_KEY_SLASH", KeyEvent.KEYCODE_SLASH);
        g("GLFW_KEY_0", KeyEvent.KEYCODE_0);
        g("GLFW_KEY_1", KeyEvent.KEYCODE_1);
        g("GLFW_KEY_2", KeyEvent.KEYCODE_2);
        g("GLFW_KEY_3", KeyEvent.KEYCODE_3);
        g("GLFW_KEY_4", KeyEvent.KEYCODE_4);
        g("GLFW_KEY_5", KeyEvent.KEYCODE_5);
        g("GLFW_KEY_6", KeyEvent.KEYCODE_6);
        g("GLFW_KEY_7", KeyEvent.KEYCODE_7);
        g("GLFW_KEY_8", KeyEvent.KEYCODE_8);
        g("GLFW_KEY_9", KeyEvent.KEYCODE_9);
        g("GLFW_KEY_SEMICOLON", KeyEvent.KEYCODE_SEMICOLON);
        g("GLFW_KEY_EQUAL", KeyEvent.KEYCODE_EQUALS);
        g("GLFW_KEY_A", KeyEvent.KEYCODE_A);
        g("GLFW_KEY_B", KeyEvent.KEYCODE_B);
        g("GLFW_KEY_C", KeyEvent.KEYCODE_C);
        g("GLFW_KEY_D", KeyEvent.KEYCODE_D);
        g("GLFW_KEY_E", KeyEvent.KEYCODE_E);
        g("GLFW_KEY_F", KeyEvent.KEYCODE_F);
        g("GLFW_KEY_G", KeyEvent.KEYCODE_G);
        g("GLFW_KEY_H", KeyEvent.KEYCODE_H);
        g("GLFW_KEY_I", KeyEvent.KEYCODE_I);
        g("GLFW_KEY_J", KeyEvent.KEYCODE_J);
        g("GLFW_KEY_K", KeyEvent.KEYCODE_K);
        g("GLFW_KEY_L", KeyEvent.KEYCODE_L);
        g("GLFW_KEY_M", KeyEvent.KEYCODE_M);
        g("GLFW_KEY_N", KeyEvent.KEYCODE_N);
        g("GLFW_KEY_O", KeyEvent.KEYCODE_O);
        g("GLFW_KEY_P", KeyEvent.KEYCODE_P);
        g("GLFW_KEY_Q", KeyEvent.KEYCODE_Q);
        g("GLFW_KEY_R", KeyEvent.KEYCODE_R);
        g("GLFW_KEY_S", KeyEvent.KEYCODE_S);
        g("GLFW_KEY_T", KeyEvent.KEYCODE_T);
        g("GLFW_KEY_U", KeyEvent.KEYCODE_U);
        g("GLFW_KEY_V", KeyEvent.KEYCODE_V);
        g("GLFW_KEY_W", KeyEvent.KEYCODE_W);
        g("GLFW_KEY_X", KeyEvent.KEYCODE_X);
        g("GLFW_KEY_Y", KeyEvent.KEYCODE_Y);
        g("GLFW_KEY_Z", KeyEvent.KEYCODE_Z);
        g("GLFW_KEY_LEFT_BRACKET", KeyEvent.KEYCODE_LEFT_BRACKET);
        g("GLFW_KEY_BACKSLASH", KeyEvent.KEYCODE_BACKSLASH);
        g("GLFW_KEY_RIGHT_BRACKET", KeyEvent.KEYCODE_RIGHT_BRACKET);
        g("GLFW_KEY_GRAVE_ACCENT", KeyEvent.KEYCODE_GRAVE);
        g("GLFW_KEY_ESCAPE", KeyEvent.KEYCODE_ESCAPE);
        g("GLFW_KEY_ENTER", KeyEvent.KEYCODE_ENTER);
        g("GLFW_KEY_TAB", KeyEvent.KEYCODE_TAB);
        g("GLFW_KEY_BACKSPACE", KeyEvent.KEYCODE_DEL);
        g("GLFW_KEY_INSERT", KeyEvent.KEYCODE_INSERT);
        g("GLFW_KEY_DELETE", KeyEvent.KEYCODE_FORWARD_DEL);
        g("GLFW_KEY_RIGHT", KeyEvent.KEYCODE_DPAD_RIGHT);
        g("GLFW_KEY_LEFT", KeyEvent.KEYCODE_DPAD_LEFT);
        g("GLFW_KEY_DOWN", KeyEvent.KEYCODE_DPAD_DOWN);
        g("GLFW_KEY_UP", KeyEvent.KEYCODE_DPAD_UP);
        g("GLFW_KEY_PAGE_UP", KeyEvent.KEYCODE_PAGE_UP);
        g("GLFW_KEY_PAGE_DOWN", KeyEvent.KEYCODE_PAGE_DOWN);
        g("GLFW_KEY_HOME", KeyEvent.KEYCODE_MOVE_HOME);
        g("GLFW_KEY_END", KeyEvent.KEYCODE_MOVE_END);
        g("GLFW_KEY_CAPS_LOCK", KeyEvent.KEYCODE_CAPS_LOCK);
        g("GLFW_KEY_SCROLL_LOCK", KeyEvent.KEYCODE_SCROLL_LOCK);
        g("GLFW_KEY_NUM_LOCK", KeyEvent.KEYCODE_NUM_LOCK);
        g("GLFW_KEY_PRINT_SCREEN", KeyEvent.KEYCODE_SYSRQ);
        g("GLFW_KEY_PAUSE", KeyEvent.KEYCODE_BREAK);
        g("GLFW_KEY_F1", KeyEvent.KEYCODE_F1);
        g("GLFW_KEY_F2", KeyEvent.KEYCODE_F2);
        g("GLFW_KEY_F3", KeyEvent.KEYCODE_F3);
        g("GLFW_KEY_F4", KeyEvent.KEYCODE_F4);
        g("GLFW_KEY_F5", KeyEvent.KEYCODE_F5);
        g("GLFW_KEY_F6", KeyEvent.KEYCODE_F6);
        g("GLFW_KEY_F7", KeyEvent.KEYCODE_F7);
        g("GLFW_KEY_F8", KeyEvent.KEYCODE_F8);
        g("GLFW_KEY_F9", KeyEvent.KEYCODE_F9);
        g("GLFW_KEY_F10", KeyEvent.KEYCODE_F10);
        g("GLFW_KEY_F11", KeyEvent.KEYCODE_F11);
        g("GLFW_KEY_F12", KeyEvent.KEYCODE_F12);
        g("GLFW_KEY_F13", KeyEvent.KEYCODE_F13);
        g("GLFW_KEY_F14", KeyEvent.KEYCODE_F14);
        g("GLFW_KEY_F15", KeyEvent.KEYCODE_F15);
        g("GLFW_KEY_F16", KeyEvent.KEYCODE_F16);
        g("GLFW_KEY_F17", KeyEvent.KEYCODE_F17);
        g("GLFW_KEY_F18", KeyEvent.KEYCODE_F18);
        g("GLFW_KEY_F19", KeyEvent.KEYCODE_F19);
        g("GLFW_KEY_F20", KeyEvent.KEYCODE_F20);
        g("GLFW_KEY_F21", KeyEvent.KEYCODE_F21);
        g("GLFW_KEY_F22", KeyEvent.KEYCODE_F22);
        g("GLFW_KEY_F23", KeyEvent.KEYCODE_F23);
        g("GLFW_KEY_F24", KeyEvent.KEYCODE_F24);
        g("GLFW_KEY_F25", KeyEvent.KEYCODE_F24); // No F25 on Android; closest is F24
        g("GLFW_KEY_KP_0", KeyEvent.KEYCODE_NUMPAD_0);
        g("GLFW_KEY_KP_1", KeyEvent.KEYCODE_NUMPAD_1);
        g("GLFW_KEY_KP_2", KeyEvent.KEYCODE_NUMPAD_2);
        g("GLFW_KEY_KP_3", KeyEvent.KEYCODE_NUMPAD_3);
        g("GLFW_KEY_KP_4", KeyEvent.KEYCODE_NUMPAD_4);
        g("GLFW_KEY_KP_5", KeyEvent.KEYCODE_NUMPAD_5);
        g("GLFW_KEY_KP_6", KeyEvent.KEYCODE_NUMPAD_6);
        g("GLFW_KEY_KP_7", KeyEvent.KEYCODE_NUMPAD_7);
        g("GLFW_KEY_KP_8", KeyEvent.KEYCODE_NUMPAD_8);
        g("GLFW_KEY_KP_9", KeyEvent.KEYCODE_NUMPAD_9);
        g("GLFW_KEY_KP_DECIMAL", KeyEvent.KEYCODE_NUMPAD_DOT);
        g("GLFW_KEY_KP_DIVIDE", KeyEvent.KEYCODE_NUMPAD_DIVIDE);
        g("GLFW_KEY_KP_MULTIPLY", KeyEvent.KEYCODE_NUMPAD_MULTIPLY);
        g("GLFW_KEY_KP_SUBTRACT", KeyEvent.KEYCODE_NUMPAD_SUBTRACT);
        g("GLFW_KEY_KP_ADD", KeyEvent.KEYCODE_NUMPAD_ADD);
        g("GLFW_KEY_KP_ENTER", KeyEvent.KEYCODE_NUMPAD_ENTER);
        g("GLFW_KEY_KP_EQUAL", KeyEvent.KEYCODE_NUMPAD_EQUALS);
        g("GLFW_KEY_LEFT_SHIFT", KeyEvent.KEYCODE_SHIFT_LEFT);
        g("GLFW_KEY_LEFT_CONTROL", KeyEvent.KEYCODE_CTRL_LEFT);
        g("GLFW_KEY_LEFT_ALT", KeyEvent.KEYCODE_ALT_LEFT);
        g("GLFW_KEY_LEFT_SUPER", KeyEvent.KEYCODE_META_LEFT);
        g("GLFW_KEY_RIGHT_SHIFT", KeyEvent.KEYCODE_SHIFT_RIGHT);
        g("GLFW_KEY_RIGHT_CONTROL", KeyEvent.KEYCODE_CTRL_RIGHT);
        g("GLFW_KEY_RIGHT_ALT", KeyEvent.KEYCODE_ALT_RIGHT);
        g("GLFW_KEY_RIGHT_SUPER", KeyEvent.KEYCODE_META_RIGHT);
        g("GLFW_KEY_MENU", KeyEvent.KEYCODE_MENU);
        // GLFW_KEY_WORLD_1 / GLFW_KEY_WORLD_2 / GLFW_KEY_LAST have no Android equivalent
    }

    private static void g(String glfw, int android) {
        GLFW_TO_ANDROID.put(glfw, android);
    }

    static int glfwNameToAndroid(String glfwName) {
        if (glfwName == null) return KeyEvent.KEYCODE_UNKNOWN;
        Integer code = GLFW_TO_ANDROID.get(glfwName.trim().toUpperCase(Locale.US));
        return code != null ? code : KeyEvent.KEYCODE_UNKNOWN;
    }

    static int fclCodeToAndroid(int fclCode) {
        switch (fclCode) {
            case FCL_MOUSE_LEFT:
                return ControlData.SPECIALBTN_MOUSEPRI;
            case FCL_MOUSE_MIDDLE:
                return ControlData.SPECIALBTN_MOUSEMID;
            case FCL_MOUSE_RIGHT:
                return ControlData.SPECIALBTN_MOUSESEC;
            case FCL_SCROLL_UP:
                return ControlData.SPECIALBTN_SCROLLUP;
            case FCL_SCROLL_DOWN:
                return ControlData.SPECIALBTN_SCROLLDOWN;
            default:
                break;
        }
        String glfw = FCL_TO_GLFW.get(fclCode);
        if (glfw == null) return KeyEvent.KEYCODE_UNKNOWN;
        return glfwNameToAndroid(glfw);
    }

    /** Normalize a ZL key name (aliases, case) and map it to an Android/Nemesis code. */
    static int zlKeyToAndroid(String rawKey) {
        if (rawKey == null) return KeyEvent.KEYCODE_UNKNOWN;
        String key = rawKey.trim();
        String upper = key.toUpperCase(Locale.US);
        if (upper.startsWith("GLFW_") || upper.startsWith("MOUSE_")) {
            key = upper;
        } else {
            String aliased = ZL_KEY_ALIASES.get(key);
            if (aliased != null) {
                key = aliased;
            }
            switch (key) {
                case "key.mouse.left":
                    key = "GLFW_MOUSE_BUTTON_LEFT";
                    break;
                case "key.mouse.right":
                    key = "GLFW_MOUSE_BUTTON_RIGHT";
                    break;
                case "key.mouse.middle":
                    key = "GLFW_MOUSE_BUTTON_MIDDLE";
                    break;
                case "key.mouse.4":
                    key = "GLFW_MOUSE_BUTTON_4";
                    break;
                case "key.mouse.5":
                    key = "GLFW_MOUSE_BUTTON_5";
                    break;
                case "key.mouse.6":
                    key = "GLFW_MOUSE_BUTTON_6";
                    break;
                case "key.mouse.7":
                    key = "GLFW_MOUSE_BUTTON_7";
                    break;
                case "key.mouse.8":
                    key = "GLFW_MOUSE_BUTTON_8";
                    break;
                case "key.mouse.scroll.up":
                    key = "MOUSE_SCROLL_UP";
                    break;
                case "key.mouse.scroll.down":
                    key = "MOUSE_SCROLL_DOWN";
                    break;
                default:
                    break;
            }
        }
        // Aliases used by the reference converter & ZL editor
        switch (key) {
            case "GLFW_MOUSE_BUTTON_1":
                key = "GLFW_MOUSE_BUTTON_LEFT";
                break;
            case "GLFW_MOUSE_BUTTON_2":
                key = "GLFW_MOUSE_BUTTON_RIGHT";
                break;
            case "GLFW_MOUSE_BUTTON_3":
                key = "GLFW_MOUSE_BUTTON_MIDDLE";
                break;
            case "MOUSE_SCROLL_UP":
                return ControlData.SPECIALBTN_SCROLLUP;
            case "MOUSE_SCROLL_DOWN":
                return ControlData.SPECIALBTN_SCROLLDOWN;
            default:
                break;
        }
        switch (key) {
            case "GLFW_MOUSE_BUTTON_LEFT":
                return ControlData.SPECIALBTN_MOUSEPRI;
            case "GLFW_MOUSE_BUTTON_RIGHT":
                return ControlData.SPECIALBTN_MOUSESEC;
            case "GLFW_MOUSE_BUTTON_MIDDLE":
                return ControlData.SPECIALBTN_MOUSEMID;
            default:
                break;
        }
        // Side mouse buttons (4-8) and sentinels are not representable
        if (key.startsWith("GLFW_MOUSE_BUTTON_")) return KeyEvent.KEYCODE_UNKNOWN;
        return glfwNameToAndroid(key);
    }

    /** Build the 4-slot keycode array Nemesis expects (padded with KEYCODE_UNKNOWN). */
    private static int[] assembleKeycodes(List<Integer> codes) {
        LinkedHashSet<Integer> unique = new LinkedHashSet<>();
        for (Integer code : codes) {
            if (code != null) unique.add(code);
        }
        int[] out = new int[4];
        int i = 0;
        for (Integer code : unique) {
            if (i >= 4) break;
            out[i] = code;
            i++;
        }
        return out;
    }

    // ---------------------------------------------------------------------------
    // Colors
    // ---------------------------------------------------------------------------

    /** Compose Color packed sRGB long -> ARGB int (mirrors the reference converter). */
    private static int zlPackedColorToArgb(long packed, int fallback) {
        int argb = (int) (packed >>> 32);
        if (argb != 0 || packed == 0) {
            return argb;
        }
        if (packed >= Integer.MIN_VALUE && packed <= Integer.MAX_VALUE) {
            return (int) packed;
        }
        return fallback;
    }

    private static long jsonNumberToLong(Object value, long fallback) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof String) {
            try {
                return Long.parseLong(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static int applyAlpha(int argb, double alpha) {
        if (alpha >= 0.999 || Double.isNaN(alpha)) return argb;
        double a = ((argb >>> 24) & 0xFF) * Math.max(0.0, Math.min(1.0, alpha));
        int ai = (int) Math.round(a);
        ai = Math.max(0, Math.min(255, ai));
        return (ai << 24) | (argb & 0x00FFFFFF);
    }

    private static int readZlColor(JSONObject style, String key, int fallback, double alpha) {
        Object value = style.opt(key);
        if (value == null || value == JSONObject.NULL) return applyAlpha(fallback, alpha);
        long packed = jsonNumberToLong(value, fallback);
        return applyAlpha(zlPackedColorToArgb(packed, fallback), alpha);
    }

    // ---------------------------------------------------------------------------
    // Button/joystick builders
    // ---------------------------------------------------------------------------

    private static final class StyleValues {
        int bgColor;
        int strokeColor;
        float strokeWidth;
        float cornerRadius;
    }

    /** Shared tail: write the v9 control JSON common to buttons and joysticks. */
    private static void fillCommon(JSONObject target, String name, int[] keycodes,
                                   double xFrac, double yFrac,
                                   float widthDp, float heightDp,
                                   boolean displayInGame, boolean displayInMenu) throws JSONException {
        JSONArray kc = new JSONArray();
        for (int k : keycodes) kc.put(k);
        target.put("name", name != null ? name : "");
        target.put("keycodes", kc);
        target.put("dynamicX", dynamicPos(true, xFrac));
        target.put("dynamicY", dynamicPos(false, yFrac));
        target.put("width", Math.max(1f, widthDp));
        target.put("height", Math.max(1f, heightDp));
        target.put("isToggle", false);
        target.put("opacity", 1f);
        target.put("isSwipeable", false);
        target.put("passThruEnabled", false);
        target.put("bitmapTag", JSONObject.NULL);
        target.put("displayInGame", displayInGame);
        target.put("displayInMenu", displayInMenu);
        target.put("isHideable", false);
    }

    private static JSONObject buildButton(String name, int[] keycodes,
                                          double xFrac, double yFrac,
                                          float widthDp, float heightDp,
                                          boolean toggleable,
                                          StyleValues style,
                                          boolean displayInGame, boolean displayInMenu,
                                          boolean swipeable, boolean penetrable) throws JSONException {
        JSONObject b = new JSONObject();
        fillCommon(b, name, keycodes, xFrac, yFrac, widthDp, heightDp, displayInGame, displayInMenu);
        b.put("isToggle", toggleable);
        b.put("isSwipeable", swipeable);
        b.put("passThruEnabled", penetrable);
        b.put("bgColor", style.bgColor);
        b.put("strokeColor", style.strokeColor);
        b.put("strokeWidth", style.strokeWidth);
        b.put("cornerRadius", style.cornerRadius);
        return b;
    }

    private static JSONObject buildJoystick(String name, int[] keycodes,
                                            double xFrac, double yFrac,
                                            float sizeDp,
                                            boolean forwardLock,
                                            StyleValues style,
                                            boolean displayInGame, boolean displayInMenu) throws JSONException {
        JSONObject j = new JSONObject();
        fillCommon(j, name, keycodes, xFrac, yFrac, sizeDp, sizeDp, displayInGame, displayInMenu);
        j.put("bgColor", style.bgColor);
        j.put("strokeColor", style.strokeColor);
        j.put("strokeWidth", style.strokeWidth);
        j.put("cornerRadius", 0f);
        j.put("forwardLock", forwardLock);
        j.put("absolute", false);
        return j;
    }

    /** Visibility flags: hidden layers stay hidden everywhere; otherwise honor the per-button type. */
    private static boolean[] visibilityFlags(String visibility, boolean layerHidden) {
        if (layerHidden) return new boolean[]{false, false};
        if (visibility == null) return new boolean[]{true, true};
        String v = visibility.trim().toLowerCase(Locale.US);
        switch (v) {
            case "in_game":
            case "ingame":
            case "game":
                return new boolean[]{true, false};
            case "menu":
            case "in_menu":
            case "inmenu":
                return new boolean[]{false, true};
            case "always":
            default:
                return new boolean[]{true, true};
        }
    }

    /** Counts and notes about a conversion, logged for troubleshooting. */
    private static final class ConversionStats {
        int buttons;
        int joysticks;
        int decorative;
        int hiddenButtons;
        int unmappedKeys;
        int droppedEvents;
    }

    private static String translatableDefault(Object text) {
        if (text == null) return "";
        if (text instanceof JSONObject) {
            Object def = ((JSONObject) text).opt("default");
            return def != null ? String.valueOf(def) : "";
        }
        return String.valueOf(text);
    }

    private static boolean hasNonEmptyArray(JSONObject obj, String key) {
        JSONArray arr = obj.optJSONArray(key);
        return arr != null && arr.length() > 0;
    }

    private static JSONObject finish(JSONArray buttons, JSONArray joysticks, ConversionStats stats) throws JSONException {
        if (buttons.length() == 0 && joysticks.length() == 0) {
            Log.w(TAG, "External layout produced no controls");
            return failJson("the layout converted but contains no buttons or joysticks");
        }
        JSONObject root = new JSONObject();
        root.put("version", 9);
        root.put("scaledAt", 100);
        root.put("mControlDataList", buttons);
        root.put("mDrawerDataList", new JSONArray());
        root.put("mJoystickDataList", joysticks);
        Log.i(TAG, "Converted external layout: buttons=" + stats.buttons
                + " joysticks=" + stats.joysticks
                + " decorative=" + stats.decorative
                + " hiddenButtons=" + stats.hiddenButtons
                + " unmappedKeys=" + stats.unmappedKeys
                + " droppedEvents=" + stats.droppedEvents);
        return root;
    }

    // ---------------------------------------------------------------------------
    // FCL conversion
    // ---------------------------------------------------------------------------

    /** Accumulates keycodes from one FCL event phase. */
    private static void collectFclEvent(JSONObject event, List<Integer> codes, boolean[] flags, int[] counters) {
        if (event == null || event == JSONObject.NULL) return;
        JSONArray keycodes = event.optJSONArray("outputKeycodes");
        if (keycodes != null) {
            for (int i = 0; i < keycodes.length(); i++) {
                int fclCode = keycodes.optInt(i, -1);
                if (fclCode < 0) continue;
                int android = fclCodeToAndroid(fclCode);
                if (android == KeyEvent.KEYCODE_UNKNOWN) {
                    counters[0]++;
                } else {
                    codes.add(android);
                }
            }
        }
        if (event.optBoolean("openMenu", false)) codes.add(ControlData.SPECIALBTN_MENU);
        // FCL: input/quickInput toggle the soft keyboard, switchTouchMode/switchMouseMode toggle modes.
        // Closest Nemesis equivalents: the keyboard toggle / virtual mouse toggle special buttons.
        if (event.optBoolean("input", false) || event.optBoolean("quickInput", false)) {
            codes.add(ControlData.SPECIALBTN_KEYBOARD);
        }
        if (event.optBoolean("switchTouchMode", false)) {
            codes.add(ControlData.SPECIALBTN_VIRTUALMOUSE);
        }
        if (event.optBoolean("switchMouseMode", false)) {
            codes.add(ControlData.SPECIALBTN_VIRTUALMOUSE);
        }
        if (event.optBoolean("autoKeep", false)) flags[0] = true;         // toggle mode
        if (hasNonEmptyArray(event, "bindViewGroup")) flags[1] = true;   // layer toggle
        if (event.optBoolean("autoClick", false)) counters[1]++;          // key repeat: unsupported
        if (event.optString("outputText", "").length() > 0) counters[1]++; // text output: unsupported
        if (event.optBoolean("pointerFollow", false)) counters[1]++;      // pointer follow: unsupported
    }

    private static int[] fclCodesFromEvents(JSONObject eventContainer, boolean[] toggleOut, int[] counters) {
        List<Integer> codes = new ArrayList<>();
        boolean[] phaseFlags = new boolean[]{false, false};
        if (eventContainer != null && eventContainer != JSONObject.NULL) {
            collectFclEvent(eventContainer.optJSONObject("pressEvent"), codes, phaseFlags, counters);
            collectFclEvent(eventContainer.optJSONObject("clickEvent"), codes, phaseFlags, counters);
            collectFclEvent(eventContainer.optJSONObject("longPressEvent"), codes, phaseFlags, counters);
            collectFclEvent(eventContainer.optJSONObject("doubleClickEvent"), codes, phaseFlags, counters);
        }
        if (codes.isEmpty() && phaseFlags[1]) {
            // The button's only purpose is toggling one or more layers; Nemesis has no layers,
            // so bind it to the global controls visibility toggle instead of leaving it dead.
            codes.add(ControlData.SPECIALBTN_TOGGLECTRL);
        }
        toggleOut[0] = phaseFlags[0];
        toggleOut[1] = phaseFlags[1] && !codes.contains(ControlData.SPECIALBTN_TOGGLECTRL);
        return assembleKeycodes(codes);
    }

    private static float[] resolveFclSize(JSONObject baseInfo) {
        String sizeType = baseInfo.optString("sizeType", "PERCENTAGE");
        float widthDp, heightDp;
        if ("ABSOLUTE".equalsIgnoreCase(sizeType)) {
            widthDp = clampFloat((float) optDoubleClamped(baseInfo, "absoluteWidth", 50, 5, 512), 5f, 512f);
            heightDp = clampFloat((float) optDoubleClamped(baseInfo, "absoluteHeight", 50, 5, 512), 5f, 512f);
            return new float[]{widthDp, heightDp};
        }
        JSONObject pw = baseInfo.optJSONObject("percentageWidth");
        JSONObject ph = baseInfo.optJSONObject("percentageHeight");
        if (pw != null) {
            double frac = optDoubleClamped(pw, "size", 50, 0, 1000) / 1000.0;
            widthDp = clampFloat(percentageToDp(frac, pw.optString("reference", "SCREEN_WIDTH")), 1f, 4096f);
        } else {
            widthDp = 50f;
        }
        if (ph != null) {
            double frac = optDoubleClamped(ph, "size", 50, 0, 1000) / 1000.0;
            heightDp = clampFloat(percentageToDp(frac, ph.optString("reference", "SCREEN_WIDTH")), 1f, 4096f);
        } else {
            heightDp = 50f;
        }
        return new float[]{widthDp, heightDp};
    }

    private static StyleValues resolveFclButtonStyle(String styleName, Map<String, JSONObject> styleMap) {
        StyleValues out = new StyleValues();
        JSONObject style = styleName != null ? styleMap.get(styleName) : null;
        boolean hasStyle = style != null;
        if (!hasStyle) style = styleMap.get("Default");
        if (style != null) {
            int fill = style.optInt("fillColor", 0);
            int stroke = style.optInt("strokeColor", 0);
            // fillColor may be 0 (transparent, e.g. label buttons); resolved by caller
            out.bgColor = fill;
            out.strokeColor = stroke != 0 ? stroke : 0xFFFFFFFF;
            out.strokeWidth = clampFloat(style.optInt("strokeWidth", 0) / 10f, 0f, 24f); // FCL uses 0.1 dp-ish units
            out.cornerRadius = clampFloat(style.optInt("cornerRadius", 0) / 5f, 0f, 100f); // FCL 0..500 -> 0..100
        } else {
            out.bgColor = 0x4D000000;
            out.strokeColor = 0xFFFFFFFF;
            out.strokeWidth = 0f;
            out.cornerRadius = 0f;
        }
        return out;
    }

    /** If an actionable button resolves to a fully transparent background, give it the Nemesis default. */
    private static void ensureVisibleBg(StyleValues style, boolean hasActions) {
        if (hasActions && style.bgColor == 0) {
            style.bgColor = 0x4D000000;
        }
    }

    private static JSONObject convertFcl(JSONObject root) throws JSONException {
        ConversionStats stats = new ConversionStats();
        JSONArray outButtons = new JSONArray();
        JSONArray outJoysticks = new JSONArray();

        // Button styles by name
        Map<String, JSONObject> styleMap = new HashMap<>();
        for (JSONObject style : iterable(root.optJSONArray("buttonStyles"))) {
            String name = style.optString("name", null);
            if (name != null) styleMap.put(name, style);
        }
        // Direction styles by name
        Map<String, JSONObject> directionStyleMap = new HashMap<>();
        for (JSONObject style : iterable(root.optJSONArray("directionStyles"))) {
            String name = style.optString("name", null);
            if (name != null) directionStyleMap.put(name, style);
        }

        JSONArray groups = root.optJSONArray("viewGroups");
        if (groups == null || groups.length() == 0) {
            Log.w(TAG, "FCL layout has no viewGroups");
            return failJson("FCL layout: expected a non-empty 'viewGroups' array (top-level keys: "
                    + describeKeys(root) + ")");
        }

        for (int gi = 0; gi < groups.length(); gi++) {
            JSONObject group = groups.optJSONObject(gi);
            if (group == null) continue;
            boolean layerHidden = "invisible".equalsIgnoreCase(group.optString("visibility", "VISIBLE"));
            JSONObject viewData = group.optJSONObject("viewData");
            if (viewData == null) continue;

            // --- Buttons ---
            for (JSONObject button : iterable(viewData.optJSONArray("buttonList"))) {
                JSONObject base = button.optJSONObject("baseInfo");
                if (base == null) base = new JSONObject();
                double xP = optDoubleClamped(base, "xPosition", 0, 0, 1000) / 1000.0;
                double yP = optDoubleClamped(base, "yPosition", 0, 0, 1000) / 1000.0;
                float[] size = resolveFclSize(base);
                int[] counters = new int[]{0, 0}; // unmappedKeys, droppedEvents
                boolean[] toggle = new boolean[]{false, false};
                JSONObject event = button.optJSONObject("event");
                int[] keycodes = fclCodesFromEvents(event, toggle, counters);
                StyleValues style = resolveFclButtonStyle(button.optString("style", null), styleMap);
                boolean hasActions = !isEmptyKeycodes(keycodes);
                ensureVisibleBg(style, hasActions);
                boolean[] flags = visibilityFlags(base.optString("visibilityType", "ALWAYS"), layerHidden);
                if (layerHidden) stats.hiddenButtons++;
                if (!hasActions) stats.decorative++;
                stats.unmappedKeys += counters[0];
                stats.droppedEvents += counters[1];
                String label = button.optString("text", "");
                JSONObject converted = buildButton(label, keycodes, xP, yP, size[0], size[1],
                        toggle[0], style, flags[0], flags[1], false, false);
                outButtons.put(converted);
                stats.buttons++;
            }

            // --- Direction pads (joysticks) ---
            for (JSONObject direction : iterable(viewData.optJSONArray("directionList"))) {
                JSONObject base = direction.optJSONObject("baseInfo");
                if (base == null) base = new JSONObject();
                double xP = optDoubleClamped(base, "xPosition", 0, 0, 1000) / 1000.0;
                double yP = optDoubleClamped(base, "yPosition", 0, 0, 1000) / 1000.0;
                float sizeDp;
                String sizeType = base.optString("sizeType", "PERCENTAGE");
                if ("ABSOLUTE".equalsIgnoreCase(sizeType)) {
                    sizeDp = clampFloat((float) optDoubleClamped(base, "absoluteWidth", 200, 16, 512), 16f, 512f);
                } else {
                    JSONObject pw = base.optJSONObject("percentageWidth");
                    String ref = pw != null ? pw.optString("reference", "SCREEN_HEIGHT") : "SCREEN_HEIGHT";
                    double frac = pw != null ? optDoubleClamped(pw, "size", 300, 0, 1000) / 1000.0 : 0.3;
                    String refLower = ref.toLowerCase(Locale.US);
                    sizeDp = clampFloat(percentageToDp(frac, refLower.contains("height") ? "screen_height" : "screen_width"), 16f, 512f);
                }
                JSONObject event = direction.optJSONObject("event");
                int[] keycodes = new int[]{
                        firstFclEventCode(event, "upKeycode", KeyEvent.KEYCODE_W),
                        firstFclEventCode(event, "downKeycode", KeyEvent.KEYCODE_S),
                        firstFclEventCode(event, "leftKeycode", KeyEvent.KEYCODE_A),
                        firstFclEventCode(event, "rightKeycode", KeyEvent.KEYCODE_D),
                };
                String styleName = direction.optString("style", null);
                StyleValues style = resolveFclDirectionStyle(styleName, directionStyleMap);
                boolean[] flags = visibilityFlags(base.optString("visibilityType", "ALWAYS"), layerHidden);
                if (layerHidden) stats.hiddenButtons++;
                JSONObject converted = buildJoystick("Joystick", keycodes, xP, yP, sizeDp,
                        false, style, flags[0], flags[1]);
                outJoysticks.put(converted);
                stats.joysticks++;
            }
        }

        return finish(outButtons, outJoysticks, stats);
    }

    private static boolean isEmptyKeycodes(int[] keycodes) {
        for (int code : keycodes) {
            if (code != KeyEvent.KEYCODE_UNKNOWN) return false;
        }
        return true;
    }

    private static int firstFclEventCode(JSONObject event, String key, int fallback) {
        if (event == null) return fallback;
        JSONArray arr = event.optJSONArray(key);
        if (arr == null || arr.length() == 0) return fallback;
        int fclCode = arr.optInt(0, -1);
        if (fclCode < 0) return fallback;
        int mapped = fclCodeToAndroid(fclCode);
        return mapped != KeyEvent.KEYCODE_UNKNOWN ? mapped : fallback;
    }

    private static StyleValues resolveFclDirectionStyle(String styleName, Map<String, JSONObject> styleMap) {
        StyleValues out = new StyleValues();
        JSONObject style = styleName != null ? styleMap.get(styleName) : null;
        if (style != null) {
            String styleType = style.optString("styleType", "");
            JSONObject rocker = style.optJSONObject("rockerStyle");
            JSONObject buttonStyle = style.optJSONObject("buttonStyle");
            JSONObject preferred = "ROCKER".equalsIgnoreCase(styleType) ? rocker : buttonStyle;
            if (preferred == null) preferred = rocker != null ? rocker : buttonStyle;

            if (preferred == rocker && rocker != null) {
                out.bgColor = rocker.optInt("bgFillColor", 0x80000000);
                int stroke = rocker.optInt("rockerStrokeColor", 0);
                out.strokeColor = stroke != 0 ? stroke : 0xFFFFFFFF;
                out.strokeWidth = clampFloat(rocker.optInt("rockerStrokeWidth", 0) / 10f, 0f, 24f);
                out.cornerRadius = 0f;
                return out;
            }
            if (preferred == buttonStyle && buttonStyle != null) {
                int fill = buttonStyle.optInt("fillColor", 0);
                out.bgColor = fill != 0 ? fill : 0x4D000000;
                int stroke = buttonStyle.optInt("strokeColor", 0);
                out.strokeColor = stroke != 0 ? stroke : 0xFFFFFFFF;
                out.strokeWidth = clampFloat(buttonStyle.optInt("strokeWidth", 0) / 10f, 0f, 24f);
                out.cornerRadius = clampFloat(buttonStyle.optInt("cornerRadius", 0) / 5f, 0f, 100f);
                return out;
            }
        }
        out.bgColor = 0x4D000000;
        out.strokeColor = 0xFFFFFFFF;
        out.strokeWidth = 0f;
        out.cornerRadius = 0f;
        return out;
    }

    // ---------------------------------------------------------------------------
    // PojRusH / Pojav custom touch layout conversion
    // ---------------------------------------------------------------------------

    /** Read a {@code {"dp": n}} size object (or a plain number) as density-independent pixels. */
    private static float lotusDp(JSONObject size, float fallback) {
        if (size == null) return fallback;
        double v = size.optDouble("dp", Double.NaN);
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            v = size.optDouble("value", Double.NaN);
        }
        if (Double.isNaN(v) || Double.isInfinite(v)) return fallback;
        return clampFloat((float) v, 1f, 4096f);
    }

    /** Resolve a PojRusH event to a Nemesis keycode (a raw Android keycode or a special sentinel). */
    private static int lotusEventToAndroid(JSONObject event, int[] counters) {
        if (event == null || event == JSONObject.NULL) return KeyEvent.KEYCODE_UNKNOWN;
        String type = event.optString("t", "");
        switch (type) {
            case "key": {
                // PojRusH stores raw Android keycodes (e.g. 29 = KEYCODE_A, 62 = KEYCODE_SPACE)
                int code = event.optInt("code", -1);
                if (code >= 1 && code < 10000) {
                    return code;
                }
                counters[0]++;
                return KeyEvent.KEYCODE_UNKNOWN;
            }
            case "mouse": {
                switch (event.optInt("button", -1)) {
                    case 0: return ControlData.SPECIALBTN_MOUSEPRI;
                    case 1: return ControlData.SPECIALBTN_MOUSESEC;
                    case 2: return ControlData.SPECIALBTN_MOUSEMID;
                    default: counters[0]++; return KeyEvent.KEYCODE_UNKNOWN;
                }
            }
            case "scroll": {
                int lines = event.optInt("lines", 0);
                return lines >= 0 ? ControlData.SPECIALBTN_SCROLLDOWN : ControlData.SPECIALBTN_SCROLLUP;
            }
            case "keyboard":
                return ControlData.SPECIALBTN_KEYBOARD;
            default:
                counters[0]++;
                return KeyEvent.KEYCODE_UNKNOWN;
        }
    }

    /** Collect resolvable keycodes from a press/tap/toggle event array. Returns true when the
     * array was non-empty (an event list existing marks the button as an action button). */
    private static boolean lotusCollectEvents(JSONArray events, List<Integer> codes, int[] counters) {
        if (events == null || events.length() == 0) return false;
        for (int i = 0; i < events.length(); i++) {
            int code = lotusEventToAndroid(events.optJSONObject(i), counters);
            if (code != KeyEvent.KEYCODE_UNKNOWN) {
                codes.add(code);
            }
        }
        return events.length() > 0;
    }

    private static double clampLoose(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return 0.5;
        return Math.max(-0.25, Math.min(1.25, v));
    }

    private static int firstLotusDirectionCode(JSONObject directions, String key, int fallback, int[] counters) {
        if (directions == null) return fallback;
        JSONArray events = directions.optJSONArray(key);
        if (events == null) return fallback;
        for (int i = 0; i < events.length(); i++) {
            int code = lotusEventToAndroid(events.optJSONObject(i), counters);
            if (code != KeyEvent.KEYCODE_UNKNOWN) return code;
        }
        return fallback;
    }

    private static JSONObject convertLotus(JSONObject root) throws JSONException {
        ConversionStats stats = new ConversionStats();
        JSONArray outButtons = new JSONArray();
        JSONArray outJoysticks = new JSONArray();

        // Layer visibility: hidden layers stay hidden everywhere; ALWAYS/IN_GAME/IN_MENU gates
        // apply to the layer's children on top of the per-button visibility.
        Map<String, boolean[]> layerFlags = new HashMap<>();
        for (JSONObject layer : iterable(root.optJSONArray("layers"))) {
            String id = layer.optString("id", null);
            boolean hidden = !layer.optBoolean("visible", true);
            boolean[] flags = visibilityFlags(layer.optString("visibility", "ALWAYS"), hidden);
            if (id != null) layerFlags.put(id, flags);
        }

        // --- Buttons ---
        for (JSONObject button : iterable(root.optJSONArray("buttons"))) {
            double xP = clampLoose(button.optDouble("x", 0.5));
            double yP = clampLoose(button.optDouble("y", 0.5));
            float wDp = lotusDp(button.optJSONObject("width"), 56f);
            float hDp = lotusDp(button.optJSONObject("height"), 56f);

            int[] counters = new int[]{0, 0};
            List<Integer> codes = new ArrayList<>();
            lotusCollectEvents(button.optJSONArray("press"), codes, counters);
            lotusCollectEvents(button.optJSONArray("tap"), codes, counters);
            boolean hasToggle = lotusCollectEvents(button.optJSONArray("toggle"), codes, counters);
            int[] keycodes = assembleKeycodes(codes);
            boolean hasActions = !isEmptyKeycodes(keycodes);

            JSONObject styleObj = button.optJSONObject("style");
            StyleValues style = new StyleValues();
            style.bgColor = styleObj != null ? styleObj.optInt("fill", 0) : 0;
            if (hasActions && style.bgColor == 0) style.bgColor = 0x4D000000;
            style.strokeColor = styleObj != null ? styleObj.optInt("stroke", 0) : 0;
            if (style.strokeColor == 0) style.strokeColor = 0xFFFFFFFF;
            style.strokeWidth = styleObj != null
                    ? clampFloat((float) styleObj.optDouble("strokeDp", 0.0), 0f, 24f) : 0f;
            double radiusDp = styleObj != null ? styleObj.optDouble("radiusDp", 0.0) : 0.0;
            float minSide = Math.min(wDp, hDp);
            style.cornerRadius = minSide > 0f
                    ? clampFloat((float) (radiusDp / minSide * 100.0), 0f, 100f) : 0f;

            boolean penetrable = button.optBoolean("penetrable", false)
                    || !button.optBoolean("interactive", true);
            boolean swipeable = button.optBoolean("swipe", false);

            boolean[] flags = visibilityFlags(button.optString("visibility", "ALWAYS"), false);
            boolean[] layer = layerFlags.get(button.optString("layer", null));
            if (layer != null) {
                flags = new boolean[]{flags[0] && layer[0], flags[1] && layer[1]};
            }

            String name = button.optString("text", "");
            JSONObject converted = buildButton(name, keycodes, xP, yP, wDp, hDp,
                    hasToggle, style, flags[0], flags[1], swipeable, penetrable);
            outButtons.put(converted);
            stats.buttons++;
            if (!hasActions) stats.decorative++;
            if (!flags[0] && !flags[1]) stats.hiddenButtons++;
            stats.unmappedKeys += counters[0];
            stats.droppedEvents += counters[1];
        }

        // --- Sticks (8-way directional, Android keycodes) ---
        for (JSONObject stick : iterable(root.optJSONArray("sticks"))) {
            double xP = clampLoose(stick.optDouble("x", 0.1));
            double yP = clampLoose(stick.optDouble("y", 0.7));
            float sizeDp = clampFloat(lotusDp(stick.optJSONObject("size"), 141f), 16f, 512f);
            int[] counters = new int[]{0, 0};
            // PojRusH encodes 8 directions starting at 0 (right) and going clockwise;
            // 2 = up, 6 = down, 4 = left, 0 = right.
            JSONObject directions = stick.optJSONObject("directions");
            int[] keycodes = new int[]{
                    firstLotusDirectionCode(directions, "2", KeyEvent.KEYCODE_W, counters),
                    firstLotusDirectionCode(directions, "6", KeyEvent.KEYCODE_S, counters),
                    firstLotusDirectionCode(directions, "4", KeyEvent.KEYCODE_A, counters),
                    firstLotusDirectionCode(directions, "0", KeyEvent.KEYCODE_D, counters),
            };
            boolean forwardLock = stick.optBoolean("canLock", false) || stick.optBoolean("autoRun", false);

            JSONObject styleObj = stick.optJSONObject("style");
            StyleValues style = new StyleValues();
            style.bgColor = styleObj != null ? styleObj.optInt("fill", 0) : 0;
            if (style.bgColor == 0) style.bgColor = 0x80000000;
            style.strokeColor = styleObj != null ? styleObj.optInt("stroke", 0) : 0;
            if (style.strokeColor == 0) style.strokeColor = 0xFFFFFFFF;
            style.strokeWidth = styleObj != null
                    ? clampFloat((float) styleObj.optDouble("strokeDp", 0f), 0f, 24f) : 0f;
            style.cornerRadius = 0f;

            boolean[] flags = visibilityFlags(stick.optString("visibility", "ALWAYS"), false);
            boolean[] layer = layerFlags.get(stick.optString("layer", null));
            if (layer != null) {
                flags = new boolean[]{flags[0] && layer[0], flags[1] && layer[1]};
            }

            JSONObject converted = buildJoystick("Joystick", keycodes, xP, yP, sizeDp,
                    forwardLock, style, flags[0], flags[1]);
            outJoysticks.put(converted);
            stats.joysticks++;
            if (!flags[0] && !flags[1]) stats.hiddenButtons++;
            stats.unmappedKeys += counters[0];
        }

        return finish(outButtons, outJoysticks, stats);
    }

    // ---------------------------------------------------------------------------
    // ZL conversion
    // ---------------------------------------------------------------------------

    /** Accumulates keycodes from one ZL click event. */
    private static void collectZlEvent(JSONObject event, List<Integer> codes, boolean[] flags, int[] counters) {
        if (event == null || event == JSONObject.NULL) return;
        String type = event.optString("type", "");
        String key = event.optString("key", "");
        switch (type) {
            case "key": {
                int android = zlKeyToAndroid(key);
                if (android == KeyEvent.KEYCODE_UNKNOWN) {
                    counters[0]++;
                } else {
                    codes.add(android);
                }
                break;
            }
            case "launcher_event": {
                // ZL2 stores mouse-button bindings as launcher_event entries whose key is a
                // GLFW_MOUSE_* token; they are handled exactly like type=key mouse buttons.
                if (key.startsWith("GLFW_MOUSE_")) {
                    int mouse = zlKeyToAndroid(key);
                    if (mouse == KeyEvent.KEYCODE_UNKNOWN) {
                        counters[0]++;
                    } else {
                        codes.add(mouse);
                    }
                    break;
                }
                switch (key) {
                    case "launcher.event.switch_ime":
                        codes.add(ControlData.SPECIALBTN_KEYBOARD);
                        break;
                    case "launcher.event.switch_menu":
                        codes.add(ControlData.SPECIALBTN_MENU);
                        break;
                    case "launcher.event.scroll_up":
                    case "launcher.event.scroll_up.single":
                        codes.add(ControlData.SPECIALBTN_SCROLLUP);
                        break;
                    case "launcher.event.scroll_down":
                    case "launcher.event.scroll_down.single":
                        codes.add(ControlData.SPECIALBTN_SCROLLDOWN);
                        break;
                    default:
                        counters[1]++;
                        break; // other launcher events have no equivalent
                }
                break;
            }
            case "switch_layer":
            case "show_layer":
            case "hide_layer":
                flags[1] = true; // layer toggle
                break;
            case "send_text":
            default:
                counters[1]++; // send_text has no equivalent
                break;
        }
    }

    private static int[] zlCodesFromEvents(JSONArray events, boolean[] toggleOut, int[] counters) {
        List<Integer> codes = new ArrayList<>();
        boolean[] flags = new boolean[]{false, false};
        if (events != null) {
            for (int i = 0; i < events.length(); i++) {
                collectZlEvent(events.optJSONObject(i), codes, flags, counters);
            }
        }
        if (codes.isEmpty() && flags[1]) {
            // The button's only purpose is toggling layers; map it to the global controls visibility toggle.
            codes.add(ControlData.SPECIALBTN_TOGGLECTRL);
        }
        toggleOut[0] = flags[0];
        toggleOut[1] = flags[1] && !codes.contains(ControlData.SPECIALBTN_TOGGLECTRL);
        return assembleKeycodes(codes);
    }

    private static float[] resolveZlSize(JSONObject buttonSize) {
        if (buttonSize == null) return new float[]{56f, 56f};
        String type = buttonSize.optString("type", "percentage").toLowerCase(Locale.US);
        if ("dp".equals(type) || "absolute".equals(type) || "dip".equals(type)) {
            float w = clampFloat((float) buttonSize.optDouble("widthDp", 56), 1f, 4096f);
            float h = clampFloat((float) buttonSize.optDouble("heightDp", 56), 1f, 4096f);
            return new float[]{w, h};
        }
        if ("wrap_content".equals(type)) {
            return new float[]{56f, 56f};
        }
        double wFrac = optDoubleClamped(buttonSize, "widthPercentage", 500, 0, 10000) / 10000.0;
        double hFrac = optDoubleClamped(buttonSize, "heightPercentage", 500, 0, 10000) / 10000.0;
        float w = clampFloat(percentageToDp(wFrac, buttonSize.optString("widthReference", "screen_width")), 1f, 4096f);
        float h = clampFloat(percentageToDp(hFrac, buttonSize.optString("heightReference", "screen_width")), 1f, 4096f);
        return new float[]{w, h};
    }

    private static StyleValues resolveZlButtonStyle(String styleUuid, Map<String, JSONObject> styleByUuid, boolean hasActions) {
        StyleValues out = new StyleValues();
        JSONObject style = styleUuid != null ? styleByUuid.get(styleUuid) : null;
        JSONObject light = style != null ? style.optJSONObject("lightStyle") : null;
        if (light == null && style != null) light = style.optJSONObject("darkStyle");
        if (light != null) {
            double alpha = light.optDouble("alpha", 1.0);
            out.bgColor = readZlColor(light, "backgroundColor", 0, alpha);
            if (hasActions && out.bgColor == 0) out.bgColor = 0x4D000000;
            double pressedAlpha = light.optDouble("pressedAlpha", alpha);
            out.strokeColor = readZlColor(light, "borderColor", 0xFFFFFFFF, alpha);
            if (out.strokeColor == 0) out.strokeColor = 0xFFFFFFFF;
            out.strokeWidth = clampFloat((float) light.optDouble("borderWidth", 0), 0f, 24f);
            JSONObject radius = light.optJSONObject("borderRadius");
            if (radius != null) {
                double r = 0;
                int n = 0;
                String[] corners = {"topStart", "topEnd", "bottomEnd", "bottomStart"};
                for (String corner : corners) {
                    double v = radius.optDouble(corner, Double.NaN);
                    if (!Double.isNaN(v)) { r += v; n++; }
                }
                out.cornerRadius = clampFloat((float) (n > 0 ? r / n : 0), 0f, 100f);
            } else {
                out.cornerRadius = 0f;
            }
        } else {
            out.bgColor = hasActions ? 0x4D000000 : 0;
            out.strokeColor = 0xFFFFFFFF;
            out.strokeWidth = 0f;
            out.cornerRadius = 0f;
        }
        return out;
    }

    private static JSONObject convertZl(JSONObject root) throws JSONException {
        ConversionStats stats = new ConversionStats();
        JSONArray outButtons = new JSONArray();
        JSONArray outJoysticks = new JSONArray();

        // Button styles by uuid (fall back to name for convenience)
        Map<String, JSONObject> styleByUuid = new HashMap<>();
        for (JSONObject style : iterable(root.optJSONArray("styles"))) {
            String uuid = style.optString("uuid", null);
            if (uuid != null) styleByUuid.put(uuid, style);
            String name = style.optString("name", null);
            if (name != null) styleByUuid.put(name, style);
        }
        // Joystick styles by uuid
        Map<String, JSONObject> joystickStyleByUuid = new HashMap<>();
        for (JSONObject style : iterable(root.optJSONArray("joystickStyles"))) {
            String uuid = style.optString("uuid", null);
            if (uuid != null) joystickStyleByUuid.put(uuid, style);
            String name = style.optString("name", null);
            if (name != null) joystickStyleByUuid.put(name, style);
        }

        JSONArray layers = root.optJSONArray("layers");
        if (layers == null || layers.length() == 0) {
            Log.w(TAG, "ZL layout has no layers");
            return failJson("ZL layout: expected a non-empty 'layers' array (top-level keys: "
                    + describeKeys(root) + ")");
        }

        for (int li = 0; li < layers.length(); li++) {
            JSONObject layer = layers.optJSONObject(li);
            if (layer == null) continue;
            boolean layerHidden = layer.optBoolean("hide", false);
            String layerVisibility = layer.optString("visibilityType", "always");

            // --- Normal buttons ---
            for (JSONObject button : iterable(layer.optJSONArray("normalButtons"))) {
                String label = translatableDefault(button.opt("text"));
                JSONObject position = button.optJSONObject("position");
                double xP = position != null ? optDoubleClamped(position, "x", 0, 0, 10000) / 10000.0 : 0;
                double yP = position != null ? optDoubleClamped(position, "y", 0, 0, 10000) / 10000.0 : 0;
                float[] size = resolveZlSize(button.optJSONObject("buttonSize"));
                int[] counters = new int[]{0, 0};
                boolean[] toggle = new boolean[]{false, false};
                int[] keycodes = zlCodesFromEvents(button.optJSONArray("clickEvents"), toggle, counters);
                toggle[0] = button.optBoolean("isToggleable", false);
                boolean hasActions = !isEmptyKeycodes(keycodes);
                boolean penetrable = button.optBoolean("isPenetrable", false);
                boolean swipeable = button.optBoolean("isSwipple", false);
                StyleValues style = resolveZlButtonStyle(button.optString("buttonStyle", null), styleByUuid, hasActions);
                if (layerHidden) stats.hiddenButtons++;
                if (!hasActions) stats.decorative++;
                stats.unmappedKeys += counters[0];
                stats.droppedEvents += counters[1];
                boolean[] flags = visibilityFlags(button.optString("visibilityType", layerVisibility), layerHidden);
                JSONObject converted = buildButton(label, keycodes, xP, yP, size[0], size[1],
                        toggle[0], style, flags[0], flags[1], swipeable, penetrable);
                outButtons.put(converted);
                stats.buttons++;
            }

            // --- Text boxes (decorative labels) ---
            for (JSONObject textBox : iterable(layer.optJSONArray("textBoxes"))) {
                String label = translatableDefault(textBox.opt("text"));
                JSONObject position = textBox.optJSONObject("position");
                double xP = position != null ? optDoubleClamped(position, "x", 0, 0, 10000) / 10000.0 : 0;
                double yP = position != null ? optDoubleClamped(position, "y", 0, 0, 10000) / 10000.0 : 0;
                float[] size = resolveZlSize(textBox.optJSONObject("buttonSize"));
                boolean[] flags = visibilityFlags(textBox.optString("visibilityType", layerVisibility), layerHidden);
                if (layerHidden) stats.hiddenButtons++;
                StyleValues style = new StyleValues();
                style.bgColor = 0;
                style.strokeColor = 0x00000000;
                style.strokeWidth = 0f;
                style.cornerRadius = 0f;
                JSONObject converted = buildButton(label, new int[4], xP, yP, size[0], size[1],
                        false, style, flags[0], flags[1], false, true);
                outButtons.put(converted);
                stats.buttons++;
                stats.decorative++;
            }

            // --- Joysticks ---
            for (JSONObject joystick : iterable(layer.optJSONArray("joystickButtons"))) {
                JSONObject position = joystick.optJSONObject("position");
                double xP = position != null ? optDoubleClamped(position, "x", 0, 0, 10000) / 10000.0 : 0;
                double yP = position != null ? optDoubleClamped(position, "y", 0, 0, 10000) / 10000.0 : 0;
                String sizeType = joystick.optString("sizeType", "percentage").toLowerCase(Locale.US);
                float sizeDp;
                if ("dp".equals(sizeType) || "absolute".equals(sizeType) || "dip".equals(sizeType)) {
                    sizeDp = clampFloat((float) joystick.optDouble("sizeDp", 200), 16f, 512f);
                } else {
                    double frac = optDoubleClamped(joystick, "sizePercentage", 2500, 0, 10000) / 10000.0;
                    // ZL joystick percentage is resolved against the screen height
                    sizeDp = clampFloat(pxToDp((float) (frac * referencePx(false))), 16f, 512f);
                }
                int[] keycodes = zlJoystickKeycodes(joystick.optJSONObject("directionEvents"));
                boolean forwardLock = joystick.optBoolean("canLock", false);
                StyleValues style = resolveZlJoystickStyle(joystick.optString("joystickStyleId", null), joystickStyleByUuid);
                boolean[] flags = visibilityFlags(joystick.optString("visibilityType", layerVisibility), layerHidden);
                if (layerHidden) stats.hiddenButtons++;
                JSONObject converted = buildJoystick("Joystick", keycodes, xP, yP, sizeDp,
                        forwardLock, style, flags[0], flags[1]);
                outJoysticks.put(converted);
                stats.joysticks++;
            }
        }

        return finish(outButtons, outJoysticks, stats);
    }

    private static int[] zlJoystickKeycodes(JSONObject directionEvents) {
        int[] result = new int[4];
        if (directionEvents == null) {
            result[0] = KeyEvent.KEYCODE_W;
            result[1] = KeyEvent.KEYCODE_S;
            result[2] = KeyEvent.KEYCODE_A;
            result[3] = KeyEvent.KEYCODE_D;
            return result;
        }
        result[0] = firstZlEventCode(directionEvents.optJSONArray("north"), KeyEvent.KEYCODE_W);
        result[1] = firstZlEventCode(directionEvents.optJSONArray("south"), KeyEvent.KEYCODE_S);
        result[2] = firstZlEventCode(directionEvents.optJSONArray("west"), KeyEvent.KEYCODE_A);
        result[3] = firstZlEventCode(directionEvents.optJSONArray("east"), KeyEvent.KEYCODE_D);
        return result;
    }

    private static int firstZlEventCode(JSONArray events, int fallback) {
        if (events == null) return fallback;
        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null) continue;
            String type = event.optString("type", "");
            int code;
            if ("key".equals(type)) {
                code = zlKeyToAndroid(event.optString("key", ""));
            } else if ("launcher_event".equals(type)) {
                String mouseKey = event.optString("key", "");
                if (mouseKey.startsWith("GLFW_MOUSE_")) {
                    code = zlKeyToAndroid(mouseKey);
                    if (code != KeyEvent.KEYCODE_UNKNOWN) return code;
                    return fallback;
                }
                switch (event.optString("key", "")) {
                    case "launcher.event.switch_ime":
                        code = ControlData.SPECIALBTN_KEYBOARD;
                        break;
                    case "launcher.event.switch_menu":
                        code = ControlData.SPECIALBTN_MENU;
                        break;
                    case "launcher.event.scroll_up":
                    case "launcher.event.scroll_up.single":
                        code = ControlData.SPECIALBTN_SCROLLUP;
                        break;
                    case "launcher.event.scroll_down":
                    case "launcher.event.scroll_down.single":
                        code = ControlData.SPECIALBTN_SCROLLDOWN;
                        break;
                    default:
                        code = KeyEvent.KEYCODE_UNKNOWN;
                        break;
                }
            } else {
                code = KeyEvent.KEYCODE_UNKNOWN;
            }
            if (code != KeyEvent.KEYCODE_UNKNOWN) return code;
        }
        return fallback;
    }

    private static StyleValues resolveZlJoystickStyle(String styleUuid, Map<String, JSONObject> styleByUuid) {
        StyleValues out = new StyleValues();
        JSONObject style = styleUuid != null ? styleByUuid.get(styleUuid) : null;
        JSONObject light = style != null ? style.optJSONObject("lightStyle") : null;
        if (light == null && style != null) light = style.optJSONObject("darkStyle");
        if (light != null) {
            double alpha = light.optDouble("alpha", 1.0);
            out.bgColor = readZlColor(light, "backgroundColor", 0x80000000, alpha);
            out.strokeColor = readZlColor(light, "borderColor", 0xFFFFFFFF, alpha);
            if (out.strokeColor == 0) out.strokeColor = 0xFFFFFFFF;
            out.strokeWidth = clampFloat((float) light.optDouble("borderWidth", 0), 0f, 24f);
            out.cornerRadius = 0f;
        } else {
            out.bgColor = 0x80000000;
            out.strokeColor = 0xFFFFFFFF;
            out.strokeWidth = 0f;
            out.cornerRadius = 0f;
        }
        return out;
    }

    // ---------------------------------------------------------------------------
    // Iteration helpers
    // ---------------------------------------------------------------------------

    private static Iterable<JSONObject> iterable(JSONArray arr) {
        final JSONArray array = arr != null ? arr : new JSONArray();
        return () -> new java.util.Iterator<JSONObject>() {
            private int index = 0;
            private JSONObject next = advance();

            private JSONObject advance() {
                while (index < array.length()) {
                    JSONObject candidate = array.optJSONObject(index);
                    index++;
                    if (candidate != null && candidate.length() > 0) {
                        return candidate;
                    }
                }
                return null;
            }

            @Override
            public boolean hasNext() {
                return next != null;
            }

            @Override
            public JSONObject next() {
                if (next == null) {
                    throw new java.util.NoSuchElementException();
                }
                JSONObject current = next;
                next = advance();
                return current;
            }
        };
    }
}
