package git.artdeell.nemesis.rust;

import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.kdt.pickafile.FileListView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import git.artdeell.nemesis.CustomControlsActivity;
import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.fragments.GamepadMapperFragment;
import git.artdeell.nemesis.input.CustomControls;
import git.artdeell.nemesis.input.ExternalLayoutConverter;
import git.artdeell.nemesis.input.LayoutBitmaps;
import git.artdeell.nemesis.prefs.LauncherPreferences;

/** Complete Controls tab for Rust mode: Java layout editor, layout picker, sensitivity, gyro & gamepad. */
public class RustSettingsControlsFragment extends RustSettingsBaseFragment {

    private static final String[] INPUT_LABELS = {
            "Auto", "Touch", "Gamepad", "Keyboard + Mouse"
    };
    private static final String[] INPUT_VALUES = {
            "auto", "touch", "gamepad", "keyboard-mouse"
    };

    private TextView mLayoutValue;

    private final ActivityResultLauncher<String[]> mImportControlsLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::importControlUri);

    private void importControlUri(Uri uri) {
        if (uri == null || !isAdded()) return;
        Context app = requireContext().getApplicationContext();
        NemesisApplication.sExecutorService.execute(() -> {
            File tmpFile = null;
            try {
                File dir = new File(Tools.CTRLMAP_PATH);
                if (!dir.isDirectory()) //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                ExternalLayoutConverter.sweepStaleImportTemps();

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

                LayoutBitmaps.ControlsContainer container = LayoutBitmaps.load(tmpFile);

                // A Rust Edition touch profile (the game's nemesis-touch.json or one exported from
                // Rust Edition) is imported verbatim as the active Rust controls: the Java control
                // system cannot represent it and must not run it through the layout converter.
                try {
                    org.json.JSONObject probe = new org.json.JSONObject(container.mControlsJson);
                    if (ExternalLayoutConverter.detectFormat(probe) == ExternalLayoutConverter.FORMAT_RUST) {
                        File profileSource = tmpFile;
                        int targets = JavaControlsConverter.writeRustTouchProfile(app, profileSource);
                        //noinspection ResultOfMethodCallIgnored
                        profileSource.delete();
                        if (targets <= 0) {
                            throw new java.io.IOException("Nowhere to write the Rust touch profile");
                        }
                        int buttonCount = probe.optJSONArray("custom_buttons") != null
                                ? probe.optJSONArray("custom_buttons").length() : 0;
                        Tools.runOnUiThread(() -> {
                            if (!isAdded()) return;
                            Toast.makeText(requireContext(),
                                    getString(R.string.import_control_done) + " (" + buttonCount + " controls)",
                                    Toast.LENGTH_SHORT).show();
                        });
                        return;
                    }
                } catch (org.json.JSONException | IllegalStateException ignored) {
                    // Not a JSON object or not a Rust profile: fall through to the layout path.
                }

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
                int count = JavaControlsConverter.syncActiveControls(app);
                final String savedName = target.getName();
                Tools.runOnUiThread(() -> {
                    if (!isAdded()) return;
                    if (mLayoutValue != null) mLayoutValue.setText(savedName);
                    Toast.makeText(requireContext(),
                            getString(R.string.import_control_done) + " (" + count + " controls)",
                            Toast.LENGTH_SHORT).show();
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

    @Override
    protected void buildContent() {
        LinearLayout layoutCard = addCard("Java Control Layout");
        addAction(layoutCard, "Open Control Layout Editor", null, v -> {
            Intent intent = new Intent(requireContext(), CustomControlsActivity.class);
            startActivity(intent);
        });
        addAction(layoutCard, "Import Controls (.json)", null, v ->
                mImportControlsLauncher.launch(new String[]{"application/json", "*/*"}));
        mLayoutValue = addAction(layoutCard, "Active Layout File", currentLayoutName(),
                v -> openLayoutPicker());
        addToggle(layoutCard, "Auto-Sync Java Controls on Launch",
                JavaControlsConverter.isSyncEnabled(requireContext()),
                checked -> {
                    JavaControlsConverter.setSyncEnabled(requireContext(), checked);
                    if (checked) syncNowAsync();
                });
        addButtonRow(layoutCard,
                "Sync Controls Now", v -> syncNowAsync(),
                "Use Default Layout", v -> resetToDefaultLayout());

        LinearLayout inputCard = addCard("Touch & Gameplay Input");
        addDropdown(inputCard, "Input Host Mode", INPUT_LABELS, INPUT_VALUES,
                mStore.getInputHost(), mStore::setInputHost);
        addSlider(inputCard, "Look / Touch Sensitivity", 10, 300,
                Math.round(mStore.getTouchSensitivity() * 100f),
                v -> v + "%",
                v -> mStore.setTouchSensitivity(v / 100f));
        addSlider(inputCard, "Button Scale", 50, 200,
                Math.round(mStore.getButtonScale() * 100f),
                v -> v + "%",
                v -> mStore.setButtonScale(v / 100f));
        // The stored preference is the opacity (100 = fully opaque), so the slider shows it
        // directly. It used to be inverted (100 - value), which made the default read as the
        // minimum and turned the buttons invisible when the slider was pushed to 100%.
        addSlider(inputCard, "Button Opacity", 15, 100,
                Math.max(15, Math.min(100, LauncherPreferences.PREF_BUTTON_TRANSPARENCY)),
                v -> v + "%",
                v -> {
                    LauncherPreferences.DEFAULT_PREF.edit()
                            .putInt("buttonTransparency", v).apply();
                    LauncherPreferences.loadPreferences(requireContext());
                    mStore.applyTouchOpacityMultiplier(v / 100f);
                });
        addToggle(inputCard, "Virtual Mouse", mStore.isVirtualMouseEnabled(),
                mStore::setVirtualMouseEnabled);
        addToggle(inputCard, "Split Controls (Crosshair)", mStore.isSplitControls(),
                mStore::setSplitControls);
        addToggle(inputCard, "Auto-Jump",
                mStore.getOptionBool("autoJump", false),
                v -> mStore.setOption("autoJump", v ? "true" : "false"));
        addToggle(inputCard, "Invert Y-Axis",
                mStore.getOptionBool("invertYMouse", false),
                v -> mStore.setOption("invertYMouse", v ? "true" : "false"));
        addToggle(inputCard, "Toggle Sprint",
                mStore.getOptionBool("toggleSprint", false),
                v -> mStore.setOption("toggleSprint", v ? "true" : "false"));
        addToggle(inputCard, "Zero-Latency Touch Pipeline",
                mStore.isZeroLatencyTouch(), mStore::setZeroLatencyTouch);
        addToggle(inputCard, "Keypad Controls",
                mStore.isKeypadControls(), mStore::setKeypadControls);

        LinearLayout gyroCard = addCard("Gyroscope & Gamepad");
        boolean hasGyro = Tools.deviceSupportsGyro(requireContext());
        if (hasGyro) {
            addToggle(gyroCard, "Enable Gyroscope Aim", mStore.isGyroEnabled(), mStore::setGyroEnabled);
            addSlider(gyroCard, "Gyroscope Sensitivity", 10, 300,
                    Math.round(mStore.getGyroSensitivity() * 100f),
                    v -> v + "%",
                    v -> mStore.setGyroSensitivity(v / 100f));
        }
        addAction(gyroCard, "Remap Hardware Controller", null, v ->
                Tools.swapFragment(requireActivity(), GamepadMapperFragment.class,
                        GamepadMapperFragment.TAG, null));
        addSlider(gyroCard, "Controller Deadzone", 0, 50,
                Math.round(LauncherPreferences.PREF_DEADZONE_SCALE * 100f),
                v -> v + "%",
                v -> {
                    LauncherPreferences.DEFAULT_PREF.edit()
                            .putInt("gamepad_deadzone_scale", v).apply();
                    LauncherPreferences.loadPreferences(requireContext());
                });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mLayoutValue != null && isAdded()) {
            mLayoutValue.setText(currentLayoutName());
            if (JavaControlsConverter.isSyncEnabled(requireContext())) {
                NemesisApplication.sExecutorService.execute(() ->
                        JavaControlsConverter.syncActiveControls(requireContext().getApplicationContext()));
            }
        }
    }

    private String currentLayoutName() {
        String path = LauncherPreferences.PREF_DEFAULTCTRL_PATH;
        if (path == null || path.trim().isEmpty()) return "Default (Built-in)";
        return new File(path).getName();
    }

    private void openLayoutPicker() {
        androidx.appcompat.app.AlertDialog.Builder builder =
                new androidx.appcompat.app.AlertDialog.Builder(requireContext());
        builder.setTitle(R.string.ui_controls_layout);
        File ctrlDir = new File(Tools.CTRLMAP_PATH);
        if (!ctrlDir.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            ctrlDir.mkdirs();
        }
        builder.setNegativeButton(android.R.string.cancel, null);
        builder.setPositiveButton(R.string.global_select, null);
        androidx.appcompat.app.AlertDialog dialog = builder.create();
        FileListView flv = new FileListView(dialog, "json");
        flv.setSelectionMode(true);
        flv.listFileAt(ctrlDir);
        dialog.setView(flv);
        dialog.setOnShowListener(d -> {
            android.widget.Button select = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE);
            select.setEnabled(false);
            flv.setSelectionChangeListener(selected -> select.setEnabled(selected != null));
            select.setOnClickListener(v -> {
                File selected = flv.getSelectedFile();
                if (selected == null) return;
                if (ExternalLayoutConverter.isRustTouchProfile(selected)) {
                    // A Rust Edition touch profile: import it as the active Rust touch
                    // profile (verbatim) instead of refusing it inside the Rust settings.
                    int targets = JavaControlsConverter.writeRustTouchProfile(
                            requireContext().getApplicationContext(), selected);
                    Toast.makeText(requireContext(),
                            targets > 0 ? R.string.import_rust_touch_done
                                    : R.string.import_control_invalid_file,
                            Toast.LENGTH_LONG).show();
                    dialog.dismiss();
                    return;
                }
                String path = selected.getAbsolutePath();
                // Refuse to point the active layout at a file we cannot parse: without this the
                // preferences would hold a broken path and the editor would fail on open.
                try {
                    git.artdeell.nemesis.input.LayoutConverter
                            .loadAndConvertIfNecessary(new android.graphics.Point(1920, 1080), path);
                } catch (java.io.IOException | com.google.gson.JsonSyntaxException e) {
                    android.util.Log.w("ControlImport", "Rejected layout pick: " + path, e);
                    Toast.makeText(requireContext(),
                            getString(R.string.import_control_invalid_file) + " (" + e.getMessage() + ")",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                dialog.dismiss();
                LauncherPreferences.DEFAULT_PREF.edit()
                        .putString("defaultCtrl", path).apply();
                LauncherPreferences.loadPreferences(requireContext());
                if (mLayoutValue != null) mLayoutValue.setText(selected.getName());
                syncNowAsync();
            });
        });
        dialog.show();
    }

    private void resetToDefaultLayout() {
        LauncherPreferences.DEFAULT_PREF.edit().remove("defaultCtrl").apply();
        LauncherPreferences.loadPreferences(requireContext());
        if (mLayoutValue != null) mLayoutValue.setText("Default (Built-in)");
        syncNowAsync();
    }

    private void syncNowAsync() {
        Context app = requireContext().getApplicationContext();
        NemesisApplication.sExecutorService.execute(() -> {
            int count = JavaControlsConverter.syncActiveControls(app);
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                Toast.makeText(requireContext(),
                        getString(R.string.rust_sync_controls_done, Math.max(0, count)),
                        Toast.LENGTH_SHORT).show();
            });
        });
    }
}
