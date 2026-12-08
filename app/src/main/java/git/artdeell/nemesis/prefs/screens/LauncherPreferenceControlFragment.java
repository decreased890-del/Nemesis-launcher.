package git.artdeell.nemesis.prefs.screens;

import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

import fr.spse.gamepad_remapper.Remapper;
import git.artdeell.nemesis.CustomControlsActivity;
import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.fragments.GamepadMapperFragment;
import git.artdeell.nemesis.input.CustomControls;
import git.artdeell.nemesis.input.ExternalLayoutConverter;
import git.artdeell.nemesis.input.LayoutBitmaps;
import git.artdeell.nemesis.prefs.LauncherPreferences;
import git.artdeell.nemesis.rust.JavaControlsConverter;

/** Controls tab of the settings screen. */
public class LauncherPreferenceControlFragment extends SettingsTabFragment {

    private static final String[] SPEED_LABELS = {"Slow", "Medium", "Fast", "Very Fast"};
    private static final String[] SPEED_VALUES = {"50", "100", "150", "200"};
    private static final String[] GYRO_RATE_LABELS = {"60Hz", "120Hz", "240Hz", "480Hz"};
    private static final String[] GYRO_RATE_VALUES = {"16", "8", "4", "2"};

    private Row mGyroSensitivity, mGyroSampleRate, mGyroSmoothing, mGyroInvertX, mGyroInvertY;

    private final ActivityResultLauncher<String[]> mImportControlsLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::importControlUri);

    private void importControlUri(@Nullable Uri uri) {
        if (uri == null || !isAdded()) return;
        Context app = requireContext().getApplicationContext();
        NemesisApplication.sExecutorService.execute(() -> {
            File tmpFile = null;
            try {
                File dir = new File(Tools.CTRLMAP_PATH);
                if (!dir.isDirectory()) //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                git.artdeell.nemesis.input.ExternalLayoutConverter.sweepStaleImportTemps();

                String rawName = Tools.getFileName(app, uri);
                if (rawName == null || rawName.trim().isEmpty()) {
                    rawName = "imported_controls.json";
                }
                String baseName = rawName
                        .replace(".json", "")
                        .replace("/", "_")
                        .replace("\\", "_")
                        .trim();
                if (baseName.isEmpty()) baseName = "imported_controls";

                tmpFile = new File(dir, ".tmp_import_" + System.currentTimeMillis() + ".json");
                try (InputStream is = app.getContentResolver().openInputStream(uri);
                     OutputStream os = new FileOutputStream(tmpFile)) {
                    if (is == null) throw new java.io.IOException("Unable to read selected file");
                    org.apache.commons.io.IOUtils.copy(is, os);
                }

                // A Rust Edition touch profile is not a control layout: import it as the active
                // Rust touch profile instead of rejecting the file (same behavior as the Rust
                // Edition controls settings).
                if (ExternalLayoutConverter.isRustTouchProfile(tmpFile)) {
                    int targets = git.artdeell.nemesis.rust.JavaControlsConverter
                            .writeRustTouchProfile(app, tmpFile);
                    //noinspection ResultOfMethodCallIgnored
                    tmpFile.delete();
                    Tools.runOnUiThread(() -> {
                        if (isAdded()) {
                            Toast.makeText(requireContext(),
                                    targets > 0 ? R.string.import_rust_touch_done
                                            : R.string.import_control_invalid_file,
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                    return;
                }

                LayoutBitmaps.ControlsContainer container = LayoutBitmaps.load(tmpFile);
                String nativeJson = ExternalLayoutConverter.ensureNativeJson(container.mControlsJson);
                CustomControls parsed = ExternalLayoutConverter.loadAuto(new Point(1920, 1080), container.mControlsJson);
                if (parsed == null || (parsed.mControlDataList == null && parsed.mJoystickDataList == null)) {
                    //noinspection ResultOfMethodCallIgnored
                    tmpFile.delete();
                    Tools.runOnUiThread(() -> {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), R.string.import_control_invalid_file, Toast.LENGTH_SHORT).show();
                        }
                    });
                    return;
                }

                try {
                    ExternalLayoutConverter.persistNativeIfConverted(tmpFile, container.mControlsJson, nativeJson, container.mLayoutZip);
                } catch (java.io.IOException | RuntimeException e) {
                    android.util.Log.w("ControlImport", "Converted layout could not be persisted; re-converted on load", e);
                }

                File target = new File(dir, baseName + ".json");
                int suffix = 1;
                while (target.exists()) {
                    target = new File(dir, baseName + "_" + (suffix++) + ".json");
                }
                if (!tmpFile.renameTo(target)) {
                    throw new java.io.IOException("Failed saving imported control file");
                }

                LauncherPreferences.DEFAULT_PREF.edit()
                        .putString("defaultCtrl", target.getAbsolutePath())
                        .apply();
                LauncherPreferences.loadPreferences(app);
                JavaControlsConverter.syncIfEnabled(app);

                final String savedName = target.getName();
                Tools.runOnUiThread(() -> {
                    if (isAdded()) {
                        Toast.makeText(requireContext(),
                                getString(R.string.import_control_done) + ": " + savedName,
                                Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Throwable t) {
                if (tmpFile != null) {
                    //noinspection ResultOfMethodCallIgnored
                    tmpFile.delete();
                }
                Tools.runOnUiThread(() -> {
                    if (isAdded()) {
                        Toast.makeText(requireContext(), R.string.import_control_invalid_file, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_controls, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        LinearLayout left = view.findViewById(R.id.settings_controls_left);
        LinearLayout right = view.findViewById(R.id.settings_controls_right);
        LinearLayout extra = view.findViewById(R.id.settings_controls_extra);

        view.findViewById(R.id.settings_controls_import).setOnClickListener(v ->
                mImportControlsLauncher.launch(new String[]{"application/json", "*/*"}));

        view.findViewById(R.id.settings_controls_edit).setOnClickListener(v -> {
            // Direct component: the literal-class intent works regardless of the applicationIdSuffix build
            // the app was assembled from, while a package-name string does not.
            try {
                startActivity(new Intent(requireContext(), CustomControlsActivity.class));
            } catch (RuntimeException e) {
                android.util.Log.e("SettingsControls", "Unable to open the control editor", e);
                Toast.makeText(requireContext(), R.string.controls_editor_unavailable, Toast.LENGTH_SHORT).show();
            }
        });

        SettingsTabFragment.ValueFormatter percent = value -> value + "%";

        // Gestures and Buttons
        addSectionHeading(left, R.string.ui_settings_section_gestures);
        addToggle(left, R.string.ui_settings_disable_gestures, "disableGestures",
                LauncherPreferences.PREF_DISABLE_GESTURES, null);
        addToggle(left, R.string.ui_settings_disable_double_tap, "disableDoubleTap",
                LauncherPreferences.PREF_DISABLE_SWAP_HAND, null);
        addToggle(left, R.string.ui_settings_button_all_caps, "buttonAllCaps",
                LauncherPreferences.PREF_BUTTON_ALL_CAPS, null);
        addSlider(left, R.string.ui_settings_button_scale, "buttonscale",
                getResources().getInteger(R.integer.button_scale_seekbar_min),
                getResources().getInteger(R.integer.button_scale_seekbar_max),
                (int) LauncherPreferences.PREF_BUTTONSIZE, percent);
        addSlider(left, R.string.ui_settings_button_transparency, "buttonTransparency", 0, 100,
                LauncherPreferences.PREF_BUTTON_TRANSPARENCY, percent);
        addSlider(left, R.string.ui_settings_long_press, "timeLongPressTrigger",
                getResources().getInteger(R.integer.gesture_delay_seekbar_min),
                getResources().getInteger(R.integer.gesture_delay_seekbar_max),
                LauncherPreferences.PREF_LONGPRESS_TRIGGER,
                value -> String.format(Locale.US, "%.1fs", value / 1000f));

        // Virtual Mouse and Gyro
        addSectionHeading(right, R.string.ui_settings_section_mouse_gyro);
        addToggle(right, R.string.ui_settings_virtual_mouse, "mouse_start",
                LauncherPreferences.PREF_VIRTUAL_MOUSE_START, null);
        addSlider(right, R.string.ui_settings_mouse_scale, "mousescale",
                getResources().getInteger(R.integer.mouse_scale_seekbar_min),
                getResources().getInteger(R.integer.mouse_scale_seekbar_max),
                (int) (LauncherPreferences.PREF_MOUSESCALE * 100), percent);
        addDropdown(right, R.string.ui_settings_mouse_speed, SPEED_LABELS, SPEED_VALUES,
                SPEED_VALUES[nearestIndex(SPEED_VALUES, (int) (LauncherPreferences.PREF_MOUSESPEED * 100))],
                value -> {
                    prefs().edit().putInt("mousespeed", Integer.parseInt(value)).apply();
                    reloadPreferences();
                });

        boolean hasGyro = Tools.deviceSupportsGyro(requireContext());
        Row gyro = addToggle(right, R.string.ui_settings_gyroscope, "enableGyro",
                LauncherPreferences.PREF_ENABLE_GYRO, this::updateGyroRows);
        gyro.setVisible(hasGyro);
        mGyroSensitivity = addSlider(right, R.string.ui_settings_gyro_sensitivity, "gyroSensitivity",
                getResources().getInteger(R.integer.gyro_speed_seekbar_min),
                getResources().getInteger(R.integer.gyro_speed_seekbar_max),
                (int) (LauncherPreferences.PREF_GYRO_SENSITIVITY * 100), percent);
        mGyroSampleRate = addDropdown(right, R.string.ui_settings_gyro_sample_rate, GYRO_RATE_LABELS,
                GYRO_RATE_VALUES,
                GYRO_RATE_VALUES[nearestIndex(GYRO_RATE_VALUES, LauncherPreferences.PREF_GYRO_SAMPLE_RATE)],
                value -> {
                    prefs().edit().putInt("gyroSampleRate", Integer.parseInt(value)).apply();
                    reloadPreferences();
                });
        mGyroSmoothing = addToggle(right, R.string.ui_settings_gyro_smoothing, "gyroSmoothing",
                LauncherPreferences.PREF_GYRO_SMOOTHING, null);
        mGyroInvertX = addToggle(right, R.string.ui_settings_invert_x, "gyroInvertX",
                LauncherPreferences.PREF_GYRO_INVERT_X, null);
        mGyroInvertY = addToggle(right, R.string.ui_settings_invert_y, "gyroInvertY",
                LauncherPreferences.PREF_GYRO_INVERT_Y, null);
        for (Row row : new Row[]{mGyroSensitivity, mGyroSampleRate, mGyroSmoothing, mGyroInvertX, mGyroInvertY}) {
            row.setVisible(hasGyro);
        }
        updateGyroRows();

        // Controller and Keyboard
        addAction(extra, R.string.ui_settings_remap_controller, null, v ->
                Tools.swapFragment(requireActivity(), GamepadMapperFragment.class,
                        GamepadMapperFragment.TAG, null));
        addAction(extra, R.string.ui_settings_reset_controller, null, v -> {
            Remapper.wipePreferences(requireContext());
            Toast.makeText(requireContext(), R.string.preference_controller_map_wiped, Toast.LENGTH_SHORT).show();
        });
        addSlider(extra, R.string.ui_settings_deadzone, "gamepad_deadzone_scale",
                getResources().getInteger(R.integer.gamepad_deadzone_seekbar_min),
                getResources().getInteger(R.integer.gamepad_deadzone_seekbar_max),
                (int) (LauncherPreferences.PREF_DEADZONE_SCALE * 100), percent);
        addToggle(extra, R.string.ui_settings_keyboard_panning, "keyboardAutoPanning",
                LauncherPreferences.PREF_KEYBOARD_AUTOPANNING, null);
    }

    /** The gyroscope options only do something when the gyroscope is enabled. */
    private void updateGyroRows() {
        boolean enabled = LauncherPreferences.PREF_ENABLE_GYRO;
        for (Row row : new Row[]{mGyroSensitivity, mGyroSampleRate, mGyroSmoothing, mGyroInvertX, mGyroInvertY}) {
            if (row != null) row.setEnabled(enabled);
        }
    }
}
