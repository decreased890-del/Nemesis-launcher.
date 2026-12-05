package git.artdeell.nemesis.rust;

import android.content.Context;
import android.graphics.Point;
import android.os.Build;
import android.os.Environment;
import android.Manifest;
import android.content.pm.PackageManager;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import git.artdeell.nemesis.LwjglGlfwKeycode;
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
 * {@code horizon-touch.json} so Rust Edition stays fully compatible with Java launcher controls.
 */
public final class JavaControlsConverter {
    private static final String TAG = "JavaControlsConverter";
    private static final String PREFS = "rust_client";
    private static final String KEY_SYNC_JAVA_CONTROLS = "sync_java_controls";

    private JavaControlsConverter() {}

    public static boolean isSyncEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_SYNC_JAVA_CONTROLS, true);
    }

    public static void setSyncEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_SYNC_JAVA_CONTROLS, enabled).apply();
    }

    /** Synchronizes the active Java control layout into Rust's {@code horizon-touch.json} if enabled. */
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
            CustomControls controls = loadJavaControls(context, screenW, screenH);
            if (controls == null || controls.mControlDataList == null) return 0;

            float layoutScale = controls.scaledAt > 0f ? controls.scaledAt : 100f;
            float buttonScale = clamp(LauncherPreferences.PREF_BUTTONSIZE / layoutScale, 0.25f, 4.0f);

            List<ControlData> flatButtons = new ArrayList<>(controls.mControlDataList);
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
                JSONObject btn = convertButton(data, screenW, screenH, buttonScale);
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
            root.put("virtual_mouse_sensitivity", store.getTouchSensitivity());
            // Button dimensions already incorporate PREF_BUTTONSIZE / scaledAt 1:1 from Java.
            root.put("button_scale", 1.0f);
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

                JSONObject joyPlacement = buildJoystickPlacement(joystick, screenW, screenH, buttonScale);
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
            wrote |= writeTarget(new File(context.getFilesDir(), "horizon-touch.json"), jsonBytes);

            File shared = sharedRustFolder(context);
            if (shared != null) {
                wrote |= writeTarget(new File(shared, "horizon-touch.json"), jsonBytes);
                File activeDir = store.activeGameDir();
                if (!activeDir.equals(shared) && !activeDir.equals(context.getFilesDir())) {
                    wrote |= writeTarget(new File(activeDir, "horizon-touch.json"), jsonBytes);
                }
            }
            return wrote ? (customButtons.length() + (joystick != null ? 1 : 0)) : 0;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to sync Java controls to Rust", t);
            return 0;
        }
    }

    private static CustomControls loadJavaControls(Context context, int screenW, int screenH) {
        String customPath = LauncherPreferences.PREF_DEFAULTCTRL_PATH;
        if (customPath != null && !customPath.trim().isEmpty()) {
            File file = new File(customPath);
            if (file.isFile() && file.canRead()) {
                try {
                    CustomControls loaded = LayoutConverter.loadAndConvertIfNecessary(
                            new Point(screenW, screenH), customPath);
                    if (loaded != null && loaded.mControlDataList != null && !loaded.mControlDataList.isEmpty()) {
                        return loaded;
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Failed loading custom layout " + customPath, t);
                }
            }
        }
        try (InputStream is = context.getAssets().open("default.json")) {
            String json = Tools.read(is);
            return LayoutConverter.internalLoad(new Point(screenW, screenH), json);
        } catch (Throwable t) {
            Log.w(TAG, "Failed loading default.json", t);
            return null;
        }
    }

    private static JSONObject buildJoystickPlacement(
            ControlJoystickData joystick, int screenW, int screenH, float buttonScale) {
        float origWPx = joystick.getWidth();
        float origHPx = joystick.getHeight();
        try {
            joystick.setWidth(origWPx * buttonScale);
            joystick.setHeight(origHPx * buttonScale);
            float widthPx = Math.max(36f, joystick.getWidth());
            float heightPx = Math.max(36f, joystick.getHeight());
            float xPx = joystick.dynamicX != null && !joystick.dynamicX.isEmpty()
                    ? joystick.insertDynamicPos(joystick.dynamicX, screenW, screenH)
                    : screenW * 0.16f;
            float yPx = joystick.dynamicY != null && !joystick.dynamicY.isEmpty()
                    ? joystick.insertDynamicPos(joystick.dynamicY, screenW, screenH)
                    : screenH * 0.70f;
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
            placement.put("visible_in_game", joystick.displayInGame);
            placement.put("visible_in_menu", joystick.displayInMenu);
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
            ControlData data, int screenW, int screenH, float buttonScale) {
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
                xPx = data.dynamicX != null && !data.dynamicX.isEmpty()
                        ? data.insertDynamicPos(data.dynamicX, screenW, screenH)
                        : screenW * 0.5f;
                yPx = data.dynamicY != null && !data.dynamicY.isEmpty()
                        ? data.insertDynamicPos(data.dynamicY, screenW, screenH)
                        : screenH * 0.5f;
            } catch (Throwable t) {
                return null;
            }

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
                    || tokens.contains("horizon.toggle.controls")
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
            placement.put("visible_in_game", data.displayInGame);
            placement.put("visible_in_menu", data.displayInMenu || isMenuBtn);

            JSONArray layouts = new JSONArray();
            layouts.put(placement);
            layouts.put(new JSONObject(placement.toString()));
            layouts.put(new JSONObject(placement.toString()));

            JSONObject button = new JSONObject();
            button.put("key", tokens.get(0));
            button.put("second_key", tokens.size() > 1 ? tokens.get(1) : "");
            button.put("third_key", tokens.size() > 2 ? tokens.get(2) : "");
            button.put("custom_label", sanitizeLabel(data.name, tokens));
            button.put("always_visible", data.displayInMenu || isMenuBtn);
            button.put("layouts", layouts);
            return button;
        } catch (Throwable t) {
            return null;
        } finally {
            data.setWidth(origWPx);
            data.setHeight(origHPx);
        }
    }

    private static String mapKeycode(int code) {
        switch (code) {
            case ControlData.SPECIALBTN_KEYBOARD:
            case ControlData.SPECIALBTN_KEYBOARDPAN:
                return "mouse.keyboard";
            case ControlData.SPECIALBTN_TOGGLECTRL:
                return "horizon.toggle.controls";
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
            case LwjglGlfwKeycode.GLFW_KEY_SPACE: return "key.keyboard.space";
            case LwjglGlfwKeycode.GLFW_KEY_APOSTROPHE: return "key.keyboard.apostrophe";
            case LwjglGlfwKeycode.GLFW_KEY_COMMA: return "key.keyboard.comma";
            case LwjglGlfwKeycode.GLFW_KEY_MINUS: return "key.keyboard.minus";
            case LwjglGlfwKeycode.GLFW_KEY_PERIOD: return "key.keyboard.period";
            case LwjglGlfwKeycode.GLFW_KEY_SLASH: return "key.keyboard.slash";
            case LwjglGlfwKeycode.GLFW_KEY_SEMICOLON: return "key.keyboard.semicolon";
            case LwjglGlfwKeycode.GLFW_KEY_EQUAL: return "key.keyboard.equal";
            case LwjglGlfwKeycode.GLFW_KEY_LEFT_BRACKET: return "key.keyboard.left.bracket";
            case LwjglGlfwKeycode.GLFW_KEY_BACKSLASH: return "key.keyboard.backslash";
            case LwjglGlfwKeycode.GLFW_KEY_RIGHT_BRACKET: return "key.keyboard.right.bracket";
            case LwjglGlfwKeycode.GLFW_KEY_GRAVE_ACCENT: return "key.keyboard.grave.accent";
            case LwjglGlfwKeycode.GLFW_KEY_ESCAPE: return "key.keyboard.escape";
            case LwjglGlfwKeycode.GLFW_KEY_ENTER: return "key.keyboard.enter";
            case LwjglGlfwKeycode.GLFW_KEY_TAB: return "key.keyboard.tab";
            case LwjglGlfwKeycode.GLFW_KEY_BACKSPACE: return "key.keyboard.backspace";
            case LwjglGlfwKeycode.GLFW_KEY_INSERT: return "key.keyboard.insert";
            case LwjglGlfwKeycode.GLFW_KEY_DELETE: return "key.keyboard.delete";
            case LwjglGlfwKeycode.GLFW_KEY_RIGHT: return "key.keyboard.right";
            case LwjglGlfwKeycode.GLFW_KEY_LEFT: return "key.keyboard.left";
            case LwjglGlfwKeycode.GLFW_KEY_DOWN: return "key.keyboard.down";
            case LwjglGlfwKeycode.GLFW_KEY_UP: return "key.keyboard.up";
            case LwjglGlfwKeycode.GLFW_KEY_PAGE_UP: return "key.keyboard.page.up";
            case LwjglGlfwKeycode.GLFW_KEY_PAGE_DOWN: return "key.keyboard.page.down";
            case LwjglGlfwKeycode.GLFW_KEY_HOME: return "key.keyboard.home";
            case LwjglGlfwKeycode.GLFW_KEY_END: return "key.keyboard.end";
            case LwjglGlfwKeycode.GLFW_KEY_CAPS_LOCK: return "key.keyboard.caps.lock";
            case LwjglGlfwKeycode.GLFW_KEY_LEFT_SHIFT: return "key.keyboard.left.shift";
            case LwjglGlfwKeycode.GLFW_KEY_LEFT_CONTROL: return "key.keyboard.left.control";
            case LwjglGlfwKeycode.GLFW_KEY_LEFT_ALT: return "key.keyboard.left.alt";
            case LwjglGlfwKeycode.GLFW_KEY_RIGHT_SHIFT: return "key.keyboard.right.shift";
            case LwjglGlfwKeycode.GLFW_KEY_RIGHT_CONTROL: return "key.keyboard.right.control";
            case LwjglGlfwKeycode.GLFW_KEY_RIGHT_ALT: return "key.keyboard.right.alt";
            default:
                if (code >= LwjglGlfwKeycode.GLFW_KEY_A && code <= LwjglGlfwKeycode.GLFW_KEY_Z) {
                    char ch = (char) ('a' + (code - LwjglGlfwKeycode.GLFW_KEY_A));
                    return "key.keyboard." + ch;
                }
                if (code >= LwjglGlfwKeycode.GLFW_KEY_0 && code <= LwjglGlfwKeycode.GLFW_KEY_9) {
                    char ch = (char) ('0' + (code - LwjglGlfwKeycode.GLFW_KEY_0));
                    return "key.keyboard." + ch;
                }
                if (code >= LwjglGlfwKeycode.GLFW_KEY_F1 && code <= LwjglGlfwKeycode.GLFW_KEY_F12) {
                    return "key.keyboard.f" + (1 + (code - LwjglGlfwKeycode.GLFW_KEY_F1));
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

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
