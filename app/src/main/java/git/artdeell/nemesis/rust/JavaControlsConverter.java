package git.artdeell.nemesis.rust;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Point;
import android.os.Build;
import android.os.Environment;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.KeyEvent;
import android.view.WindowManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.input.ControlData;
import git.artdeell.nemesis.input.ControlDrawerData;
import git.artdeell.nemesis.input.ControlJoystickData;
import git.artdeell.nemesis.input.CustomControls;
import git.artdeell.nemesis.input.LayoutConverter;
import git.artdeell.nemesis.prefs.LauncherPreferences;

/**
 * Converts Nemesis Java launcher touch control layouts ({@code default.json} or the user's
 * selected custom layout in {@link LauncherPreferences#PREF_DEFAULTCTRL_PATH}) into Starling's
 * {@code nemesis-touch.json} so Rust Edition stays 1:1 aligned with Java launcher controls.
 */
public final class JavaControlsConverter {
    /** When set by {@link #syncActiveControls(Context)}, every control is written visible on all
     *  screens (see the in-game overlay's "Show controls on all screens"). */
    private static volatile boolean sForceAllScreens;

    private static final String TAG = "JavaControlsConverter";
    private static final String PREFS = "rust_client";
    private static final String KEY_SYNC_JAVA_CONTROLS = "sync_java_controls";
    private static final String KEY_CUTOUT_LEFT = "cutout_left";
    private static final String KEY_CUTOUT_TOP = "cutout_top";
    private static final String KEY_CUTOUT_RIGHT = "cutout_right";
    private static final String KEY_CUTOUT_BOTTOM = "cutout_bottom";

    private JavaControlsConverter() {}

    public static void saveDisplayCutoutInsets(Context context, int left, int top, int right, int bottom) {
        if (context == null) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_CUTOUT_LEFT, Math.max(0, left))
                .putInt(KEY_CUTOUT_TOP, Math.max(0, top))
                .putInt(KEY_CUTOUT_RIGHT, Math.max(0, right))
                .putInt(KEY_CUTOUT_BOTTOM, Math.max(0, bottom))
                .apply();
    }

    public static boolean isSyncEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_SYNC_JAVA_CONTROLS, true);
    }

    public static void setSyncEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_SYNC_JAVA_CONTROLS, enabled).apply();
    }

    /** Synchronizes the active Java control layout into Rust's {@code nemesis-touch.json} if enabled. */
    public static boolean syncIfEnabled(Context context) {
        if (!isSyncEnabled(context)) return false;
        return syncNow(context);
    }

    /** Immediately converts and writes the active Java control layout into Rust's game directories. */
    public static boolean syncNow(Context context) {
        return syncActiveControls(context) > 0;
    }

    /** Immediately converts and writes the active Java control layout and returns the synced button count. */
    public static int syncActiveControls(Context context) {
        try {
            sForceAllScreens = LauncherPreferences.DEFAULT_PREF != null
                    && LauncherPreferences.DEFAULT_PREF.getBoolean("overlayAllScreens", false);
            DisplayMetrics dm = new DisplayMetrics();
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null && wm.getDefaultDisplay() != null) {
                wm.getDefaultDisplay().getRealMetrics(dm);
            } else {
                dm = context.getResources().getDisplayMetrics();
            }
            if (Tools.currentDisplayMetrics == null) {
                Tools.currentDisplayMetrics = dm;
            }
            int screenW = Math.max(dm.widthPixels, dm.heightPixels);
            int screenH = Math.min(dm.widthPixels, dm.heightPixels);
            if (screenW <= 0 || screenH <= 0) {
                screenW = 1920;
                screenH = 1080;
            }

            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            int cutoutLeft = Math.min(screenW / 5, Math.max(0, prefs.getInt(KEY_CUTOUT_LEFT, 0)));
            int cutoutRight = Math.min(screenW / 5, Math.max(0, prefs.getInt(KEY_CUTOUT_RIGHT, 0)));
            int cutoutTop = Math.min(screenH / 5, Math.max(0, prefs.getInt(KEY_CUTOUT_TOP, 0)));
            int cutoutBottom = Math.min(screenH / 5, Math.max(0, prefs.getInt(KEY_CUTOUT_BOTTOM, 0)));

            int safeW = Math.max(320, screenW - cutoutLeft - cutoutRight);
            int safeH = Math.max(240, screenH - cutoutTop - cutoutBottom);

            CustomControls controls = loadJavaControls(context, safeW, safeH);
            if (controls == null) return 0;

            float layoutScale = controls.scaledAt > 0f ? controls.scaledAt : 100f;
            float buttonScale = clamp(LauncherPreferences.PREF_BUTTONSIZE / layoutScale, 0.25f, 4.0f);

            List<ControlData> flatButtons = controls.mControlDataList != null
                    ? new ArrayList<>(controls.mControlDataList)
                    : new ArrayList<>();
            if (controls.mDrawerDataList != null) {
                for (ControlDrawerData drawer : controls.mDrawerDataList) {
                    if (drawer != null && drawer.buttonProperties != null) {
                        flatButtons.addAll(drawer.buttonProperties);
                    }
                }
            }

            JSONArray customButtons = new JSONArray();
            for (ControlData data : flatButtons) {
                if (data == null) continue;
                JSONObject btn = convertButton(
                        data, screenW, screenH, cutoutLeft, cutoutTop, safeW, safeH, buttonScale);
                if (btn != null) {
                    customButtons.put(btn);
                }
            }

            ControlJoystickData joystick = null;
            if (controls.mJoystickDataList != null) {
                for (ControlJoystickData j : controls.mJoystickDataList) {
                    if (j != null) {
                        joystick = j;
                        break;
                    }
                }
            }

            if (customButtons.length() == 0 && joystick == null) return 0;

            RustConfigStore store = new RustConfigStore(context);
            JSONObject root = new JSONObject();
            root.put("input_selection", store.getInputHost());
            root.put("mode", "crosshair");
            root.put("split_controls", store.isSplitControls());
            root.put("virtual_mouse_enabled", store.isVirtualMouseEnabled());
            root.put("virtual_mouse_hidden", !store.isVirtualMouseEnabled());
            root.put("keyboard_button", true);
            root.put("sensitivity", store.getTouchSensitivity());
            root.put("virtual_mouse_sensitivity", store.getVirtualMouseSensitivity());
            // Button dimensions already incorporate PREF_BUTTONSIZE / scaledAt 1:1 from Java,
            // and cutout insets are applied uniformly above. Keep avoid_cutout=false so Starling's
            // per-button keep_clear() never pushes edge columns onto adjacent buttons.
            root.put("button_scale", 1.0f);
            root.put("avoid_cutout", false);
            root.put("gyroscope", store.isGyroEnabled());
            root.put("gyro_sensitivity", store.getGyroSensitivity());
            root.put("show_control_hub", false);
            root.put("control_style", "goy-control");
            root.put("active_profile", "default");
            root.put("default_profile", "default");
            root.put("preset_id", "default");
            root.put("preset_name", "Java Controls");
            root.put("preset_description", "Synced from Nemesis Java controls");
            root.put("active_goy_preset", "default");

            JSONArray visibility = new JSONArray();
            for (int i = 0; i < 14; i++) {
                // Keep Control::Move (0) visible in-game ONLY when the Java layout defines a joystick;
                // all other built-in Starling controls remain hidden (2) because Java custom_buttons drive them.
                visibility.put((i == 0 && joystick != null) ? 0 : 2);
            }
            root.put("button_visibility", visibility);

            if (joystick != null) {
                JSONObject joyStyle = new JSONObject();
                joyStyle.put("move_area", joystick.absolute ? "absolute-fixed" : "follow-finger");
                joyStyle.put("base_opacity", clamp(joystick.opacity, 0.2f, 1.0f));
                if (joystick.bgColor != 0) {
                    joyStyle.put("base_color", joystick.bgColor & 0xFFFFFFFFL);
                }
                if (joystick.strokeColor != 0) {
                    joyStyle.put("base_stroke_color", joystick.strokeColor & 0xFFFFFFFFL);
                }
                if (joystick.strokeWidth > 0) {
                    joyStyle.put("base_stroke", clamp(joystick.strokeWidth, 0.5f, 6.0f));
                }
                root.put("joystick_style", joyStyle);

                JSONObject joyPlacement = buildJoystickPlacement(
                        joystick, screenW, screenH, cutoutLeft, cutoutTop, safeW, safeH, buttonScale);
                if (joyPlacement != null) {
                    JSONArray layouts = new JSONArray();
                    for (int l = 0; l < 3; l++) {
                        JSONArray row = new JSONArray();
                        for (int c = 0; c < 14; c++) {
                            if (c == 0) {
                                row.put(new JSONObject(joyPlacement.toString()));
                            } else {
                                JSONObject placeholder = new JSONObject();
                                JSONArray ctr = new JSONArray();
                                ctr.put(0.5);
                                ctr.put(0.5);
                                placeholder.put("center", ctr);
                                placeholder.put("size", 0.12);
                                placeholder.put("opacity", 0.0);
                                row.put(placeholder);
                            }
                        }
                        layouts.put(row);
                    }
                    root.put("layouts", layouts);
                }
            }

            root.put("custom_buttons", customButtons);

            byte[] jsonBytes = root.toString(2).getBytes(StandardCharsets.UTF_8);
            boolean wrote = false;
            wrote |= writeTarget(new File(context.getFilesDir(), "nemesis-touch.json"), jsonBytes);

            File shared = sharedRustFolder(context);
            if (shared != null) {
                wrote |= writeTarget(new File(shared, "nemesis-touch.json"), jsonBytes);
                File activeDir = store.activeGameDir();
                if (!activeDir.equals(shared) && !activeDir.equals(context.getFilesDir())) {
                    wrote |= writeTarget(new File(activeDir, "nemesis-touch.json"), jsonBytes);
                }
            }
            return wrote ? (customButtons.length() + (joystick != null ? 1 : 0)) : 0;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to sync Java controls to Rust", t);
            return 0;
        }
    }

    /**
     * Imports a Rust Edition touch profile (the game's {@code nemesis-touch.json} or one the game
     * exported) by copying it verbatim into the Rust game directories the sync writes. The game
     * sanitizes the file when it loads it, so the profile is activated exactly as exported; the
     * Java control system cannot represent it and must not try. Returns how many targets were
     * written, 0 when none could be.
     */
    public static int writeRustTouchProfile(Context context, File src) {
        int written = 0;
        try {
            byte[] bytes = org.apache.commons.io.FileUtils.readFileToByteArray(src);
            if (bytes.length == 0) return 0;
            if (writeTarget(new File(context.getFilesDir(), "nemesis-touch.json"), bytes)) {
                written++;
            }
            File shared = sharedRustFolder(context);
            if (shared != null) {
                if (writeTarget(new File(shared, "nemesis-touch.json"), bytes)) {
                    written++;
                }
                try {
                    RustConfigStore store = new RustConfigStore(context);
                    File activeDir = store.activeGameDir();
                    if (!activeDir.equals(shared) && !activeDir.equals(context.getFilesDir())) {
                        if (writeTarget(new File(activeDir, "nemesis-touch.json"), bytes)) {
                            written++;
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Failed importing Rust touch profile into the active game folder", t);
                }
            }
            return written;
        } catch (Throwable t) {
            Log.w(TAG, "Failed importing Rust touch profile", t);
            return written;
        }
    }

    private static CustomControls loadJavaControls(Context context, int safeW, int safeH) {
        String customPath = LauncherPreferences.PREF_DEFAULTCTRL_PATH;
        if (customPath != null && !customPath.trim().isEmpty()) {
            File file = new File(customPath);
            if (file.isFile() && file.canRead()) {
                try {
                    CustomControls loaded = LayoutConverter.loadAndConvertIfNecessary(
                            new Point(safeW, safeH), customPath);
                    boolean hasButtons = loaded != null
                            && loaded.mControlDataList != null && !loaded.mControlDataList.isEmpty();
                    boolean hasJoystick = loaded != null
                            && loaded.mJoystickDataList != null && !loaded.mJoystickDataList.isEmpty();
                    if (hasButtons || hasJoystick) {
                        return loaded;
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Failed loading custom layout " + customPath, t);
                }
            }
        }
        try (InputStream is = context.getAssets().open("default.json")) {
            String json = Tools.read(is);
            return LayoutConverter.internalLoad(new Point(safeW, safeH), json);
        } catch (Throwable t) {
            Log.w(TAG, "Failed loading default.json", t);
            return null;
        }
    }

    private static JSONObject buildJoystickPlacement(
            ControlJoystickData joystick,
            int screenW, int screenH,
            int cutoutLeft, int cutoutTop, int safeW, int safeH,
            float buttonScale) {
        float origWPx = joystick.getWidth();
        float origHPx = joystick.getHeight();
        try {
            joystick.setWidth(origWPx * buttonScale);
            joystick.setHeight(origHPx * buttonScale);
            float widthPx = Math.max(36f, joystick.getWidth());
            float heightPx = Math.max(36f, joystick.getHeight());
            float xPx = cutoutLeft + (joystick.dynamicX != null && !joystick.dynamicX.isEmpty()
                    ? joystick.insertDynamicPos(joystick.dynamicX, safeW, safeH)
                    : safeW * 0.16f);
            float yPx = cutoutTop + (joystick.dynamicY != null && !joystick.dynamicY.isEmpty()
                    ? joystick.insertDynamicPos(joystick.dynamicY, safeW, safeH)
                    : safeH * 0.70f);
            float cx = clamp((xPx + widthPx * 0.5f) / (float) screenW, 0.04f, 0.96f);
            float cy = clamp((yPx + heightPx * 0.5f) / (float) screenH, 0.04f, 0.96f);
            float size = clamp(Math.max(widthPx, heightPx) / (float) screenH, 0.06f, 0.50f);
            JSONObject placement = new JSONObject();
            JSONArray center = new JSONArray();
            center.put(cx);
            center.put(cy);
            placement.put("center", center);
            placement.put("size", size);
            placement.put("opacity", clamp(joystick.opacity, 0.2f, 1.0f));
            placement.put("visible_in_game", sForceAllScreens || joystick.isDisplayInGame());
            placement.put("visible_in_menu", sForceAllScreens || joystick.isDisplayInMenu());
            return placement;
        } catch (Throwable t) {
            return null;
        } finally {
            joystick.setWidth(origWPx);
            joystick.setHeight(origHPx);
        }
    }

    private static String sanitizeLabel(String raw, List<String> tokens) {
        if (raw == null) return "";
        String s = raw.trim();
        boolean isSneak = tokens.contains("key.keyboard.left.shift") || tokens.contains("key.keyboard.right.shift");
        boolean isJump = tokens.contains("key.keyboard.space");
        boolean isInv = tokens.contains("key.keyboard.e");
        if (s.equals("◇")) {
            if (isInv) return "Inv";
            if (isJump) return "Jump";
            return "Sneak";
        }
        if (s.equals("⬛")) {
            if (isSneak) return "Sneak";
            if (isInv) return "Inv";
            return "Jump";
        }
        if (s.equals("✕")) return "X";
        s = s.replace("◇", isSneak ? "Sneak" : "Inv")
                .replace("⬛", isJump ? "Jump" : "Shift")
                .replace("✕", "X");
        return s;
    }

    private static JSONObject convertButton(
            ControlData data,
            int screenW, int screenH,
            int cutoutLeft, int cutoutTop, int safeW, int safeH,
            float buttonScale) {
        float origWPx = data.getWidth();
        float origHPx = data.getHeight();
        try {
            List<String> tokens = new ArrayList<>(3);
            if (data.keycodes != null) {
                for (int code : data.keycodes) {
                    String token = mapKeycode(code);
                    if (token != null && !tokens.contains(token)) {
                        tokens.add(token);
                        if (tokens.size() == 3) break;
                    }
                }
            }
            if (tokens.isEmpty()) return null;

            // Scale width/height BEFORE evaluating insertDynamicPos, matching Java ControlInterface 1:1
            data.setWidth(origWPx * buttonScale);
            data.setHeight(origHPx * buttonScale);
            float widthPx = Math.max(16f, data.getWidth());
            float heightPx = Math.max(16f, data.getHeight());
            float xPx;
            float yPx;
            try {
                xPx = cutoutLeft + (data.dynamicX != null && !data.dynamicX.isEmpty()
                        ? data.insertDynamicPos(data.dynamicX, safeW, safeH)
                        : safeW * 0.5f);
                yPx = cutoutTop + (data.dynamicY != null && !data.dynamicY.isEmpty()
                        ? data.insertDynamicPos(data.dynamicY, safeW, safeH)
                        : safeH * 0.5f);
            } catch (Throwable t) {
                return null;
            }

            // Clamp button rect cleanly inside screen bounds
            xPx = clamp(xPx, cutoutLeft, Math.max(cutoutLeft, screenW - widthPx));
            yPx = clamp(yPx, cutoutTop, Math.max(cutoutTop, screenH - heightPx));

            float cx = clamp((xPx + widthPx * 0.5f) / (float) screenW, 0.01f, 0.99f);
            float cy = clamp((yPx + heightPx * 0.5f) / (float) screenH, 0.01f, 0.99f);
            float size = clamp(heightPx / (float) screenH, 0.02f, 0.50f);
            float widthRatio = clamp(widthPx / heightPx, 0.25f, 4.5f);
            float opacity = clamp(data.opacity, 0.05f, 1.0f);

            int bgColor = data.bgColor != 0 ? data.bgColor : 0x4D000000;
            int strokeColor = data.strokeColor != 0 ? data.strokeColor : 0x80FFFFFF;
            float strokeSize = data.strokeWidth > 0 ? clamp(data.strokeWidth, 0.5f, 8.0f) : 0.0f;
            float roundness = data.cornerRadius > 0 ? clamp(data.cornerRadius, 0f, 50f) : 0.0f;

            boolean isMenuBtn = tokens.contains("key.keyboard.escape")
                    || tokens.contains("sunrise.toggle.controls")
                    || tokens.contains("horizon.toggle.controls") // legacy key, pre-rename layouts
                    || tokens.contains("mouse.virtual.toggle")
                    || tokens.contains("mouse.keyboard")
                    || tokens.contains("key.keyboard.e")
                    || tokens.contains("key.mouse.left")
                    || tokens.contains("key.mouse.right");

            JSONObject placement = new JSONObject();
            JSONArray center = new JSONArray();
            center.put(cx);
            center.put(cy);
            placement.put("center", center);
            placement.put("size", size);
            placement.put("opacity", opacity);
            placement.put("passthrough", data.passThruEnabled);
            placement.put("toggleable", data.isToggle);
            placement.put("swipeable", data.isSwipeable);
            placement.put("shape", 0);
            placement.put("icon_id", 0);
            placement.put("width_ratio", widthRatio);
            placement.put("height_ratio", 1.0);
            placement.put("use_goy_style", true);
            placement.put("stroke_size", strokeSize);
            placement.put("stroke_margin", 0.0);
            placement.put("stroke_roundness", roundness);
            placement.put("stroke_color", strokeColor & 0xFFFFFFFFL);
            placement.put("button_color", bgColor & 0xFFFFFFFFL);
            placement.put("shadow_size", 0.0);
            placement.put("shadow_color", 0x96000000L);
            placement.put("roundness", roundness);
            placement.put("on_click_color", 0x99383838L);
            placement.put("on_click_stroke_color", 0xFFFFFFFFL);
            placement.put("on_toggle_color", 0xAA4D3888L);
            placement.put("on_toggle_stroke_color", 0xFFD0BCFFL);
            placement.put("visible_in_game", sForceAllScreens || data.isDisplayInGame());
            placement.put("visible_in_menu", sForceAllScreens || data.isDisplayInMenu() || isMenuBtn);

            JSONArray layouts = new JSONArray();
            layouts.put(placement);
            layouts.put(new JSONObject(placement.toString()));
            layouts.put(new JSONObject(placement.toString()));

            JSONObject button = new JSONObject();
            button.put("key", tokens.get(0));
            button.put("second_key", tokens.size() > 1 ? tokens.get(1) : "");
            button.put("third_key", tokens.size() > 2 ? tokens.get(2) : "");
            button.put("custom_label", sanitizeLabel(data.name, tokens));
            button.put("always_visible", sForceAllScreens || data.isDisplayInMenu() || isMenuBtn);
            button.put("layouts", layouts);
            return button;
        } catch (Throwable t) {
            return null;
        } finally {
            data.setWidth(origWPx);
            data.setHeight(origHPx);
        }
    }

    /**
     * Maps Nemesis v9 control keycodes (special negative buttons + Android {@link KeyEvent} keycodes
     * emitted by {@link LayoutConverter}) to Starling's keybind token strings.
     */
    private static String mapKeycode(int code) {
        switch (code) {
            case ControlData.SPECIALBTN_KEYBOARD:
            case ControlData.SPECIALBTN_KEYBOARDPAN:
                return "mouse.keyboard";
            case ControlData.SPECIALBTN_TOGGLECTRL:
                return "sunrise.toggle.controls";
            case ControlData.SPECIALBTN_MENU:
                return "key.keyboard.escape";
            case ControlData.SPECIALBTN_MOUSEPRI:
                return "key.mouse.left";
            case ControlData.SPECIALBTN_MOUSESEC:
                return "key.mouse.right";
            case ControlData.SPECIALBTN_VIRTUALMOUSE:
                return "mouse.virtual.toggle";
            case ControlData.SPECIALBTN_MOUSEMID:
                return "key.mouse.middle";
            case ControlData.SPECIALBTN_SCROLLUP:
                return "mouse.scroll.up";
            case ControlData.SPECIALBTN_SCROLLDOWN:
                return "mouse.scroll.down";
            case KeyEvent.KEYCODE_SPACE: return "key.keyboard.space";
            case KeyEvent.KEYCODE_APOSTROPHE: return "key.keyboard.apostrophe";
            case KeyEvent.KEYCODE_COMMA: return "key.keyboard.comma";
            case KeyEvent.KEYCODE_MINUS: return "key.keyboard.minus";
            case KeyEvent.KEYCODE_PERIOD: return "key.keyboard.period";
            case KeyEvent.KEYCODE_SLASH: return "key.keyboard.slash";
            case KeyEvent.KEYCODE_SEMICOLON: return "key.keyboard.semicolon";
            case KeyEvent.KEYCODE_EQUALS: return "key.keyboard.equal";
            case KeyEvent.KEYCODE_LEFT_BRACKET: return "key.keyboard.left.bracket";
            case KeyEvent.KEYCODE_BACKSLASH: return "key.keyboard.backslash";
            case KeyEvent.KEYCODE_RIGHT_BRACKET: return "key.keyboard.right.bracket";
            case KeyEvent.KEYCODE_GRAVE: return "key.keyboard.grave.accent";
            case KeyEvent.KEYCODE_ESCAPE: return "key.keyboard.escape";
            case KeyEvent.KEYCODE_ENTER: return "key.keyboard.enter";
            case KeyEvent.KEYCODE_TAB: return "key.keyboard.tab";
            case KeyEvent.KEYCODE_DEL: return "key.keyboard.backspace";
            case KeyEvent.KEYCODE_INSERT: return "key.keyboard.insert";
            case KeyEvent.KEYCODE_FORWARD_DEL: return "key.keyboard.delete";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "key.keyboard.right";
            case KeyEvent.KEYCODE_DPAD_LEFT: return "key.keyboard.left";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "key.keyboard.down";
            case KeyEvent.KEYCODE_DPAD_UP: return "key.keyboard.up";
            case KeyEvent.KEYCODE_PAGE_UP: return "key.keyboard.page.up";
            case KeyEvent.KEYCODE_PAGE_DOWN: return "key.keyboard.page.down";
            case KeyEvent.KEYCODE_MOVE_HOME: return "key.keyboard.home";
            case KeyEvent.KEYCODE_MOVE_END: return "key.keyboard.end";
            case KeyEvent.KEYCODE_CAPS_LOCK: return "key.keyboard.caps.lock";
            case KeyEvent.KEYCODE_SCROLL_LOCK: return "key.keyboard.scroll.lock";
            case KeyEvent.KEYCODE_NUM_LOCK: return "key.keyboard.num.lock";
            case KeyEvent.KEYCODE_SYSRQ: return "key.keyboard.print.screen";
            case KeyEvent.KEYCODE_BREAK: return "key.keyboard.pause";
            case KeyEvent.KEYCODE_SHIFT_LEFT: return "key.keyboard.left.shift";
            case KeyEvent.KEYCODE_CTRL_LEFT: return "key.keyboard.left.control";
            case KeyEvent.KEYCODE_ALT_LEFT: return "key.keyboard.left.alt";
            case KeyEvent.KEYCODE_SHIFT_RIGHT: return "key.keyboard.right.shift";
            case KeyEvent.KEYCODE_CTRL_RIGHT: return "key.keyboard.right.control";
            case KeyEvent.KEYCODE_ALT_RIGHT: return "key.keyboard.right.alt";
            case KeyEvent.KEYCODE_NUMPAD_DOT: return "key.keyboard.keypad.period";
            case KeyEvent.KEYCODE_NUMPAD_DIVIDE: return "key.keyboard.keypad.divide";
            case KeyEvent.KEYCODE_NUMPAD_MULTIPLY: return "key.keyboard.keypad.multiply";
            case KeyEvent.KEYCODE_NUMPAD_SUBTRACT: return "key.keyboard.keypad.subtract";
            case KeyEvent.KEYCODE_NUMPAD_ADD: return "key.keyboard.keypad.add";
            case KeyEvent.KEYCODE_NUMPAD_ENTER: return "key.keyboard.keypad.enter";
            case KeyEvent.KEYCODE_NUMPAD_EQUALS: return "key.keyboard.keypad.equal";
            default:
                if (code >= KeyEvent.KEYCODE_A && code <= KeyEvent.KEYCODE_Z) {
                    char ch = (char) ('a' + (code - KeyEvent.KEYCODE_A));
                    return "key.keyboard." + ch;
                }
                if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
                    char ch = (char) ('0' + (code - KeyEvent.KEYCODE_0));
                    return "key.keyboard." + ch;
                }
                if (code >= KeyEvent.KEYCODE_F1 && code <= KeyEvent.KEYCODE_F12) {
                    return "key.keyboard.f" + (1 + (code - KeyEvent.KEYCODE_F1));
                }
                // F13-F24 are not sequential with F1-F12 (they start at 326, API 36)
                if (code >= KeyEvent.KEYCODE_F13 && code <= KeyEvent.KEYCODE_F24) {
                    return "key.keyboard.f" + (13 + (code - KeyEvent.KEYCODE_F13));
                }
                if (code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9) {
                    return "key.keyboard.keypad." + (code - KeyEvent.KEYCODE_NUMPAD_0);
                }
                return null;
        }
    }

    private static File sharedRustFolder(Context context) {
        boolean allowed = Build.VERSION.SDK_INT >= 30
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

    private static boolean writeTarget(File target, byte[] bytes) {
        try {
            File parent = target.getParentFile();
            if (parent != null && !parent.isDirectory()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            File tmp = new File(target.getPath() + ".part");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(bytes);
            }
            if (target.exists() && !target.delete()) {
                return false;
            }
            return tmp.renameTo(target);
        } catch (Throwable t) {
            return false;
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
