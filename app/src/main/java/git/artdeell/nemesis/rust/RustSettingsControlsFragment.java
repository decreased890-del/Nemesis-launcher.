package git.artdeell.nemesis.rust;

import android.content.Context;
import android.content.Intent;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.kdt.pickafile.FileListView;
import com.kdt.pickafile.FileSelectedListener;

import java.io.File;

import git.artdeell.nemesis.CustomControlsActivity;
import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.fragments.GamepadMapperFragment;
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

    @Override
    protected void buildContent() {
        LinearLayout layoutCard = addCard("Java Control Layout");
        addAction(layoutCard, "Open Control Layout Editor", null, v -> {
            Intent intent = new Intent(requireContext(), CustomControlsActivity.class);
            startActivity(intent);
        });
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
        addSlider(inputCard, "Button Opacity", 15, 100,
                100 - LauncherPreferences.PREF_BUTTON_TRANSPARENCY,
                v -> v + "%",
                v -> {
                    LauncherPreferences.DEFAULT_PREF.edit()
                            .putInt("buttonTransparency", 100 - v).apply();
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
        File ctrlDir = new File(Tools.DIR_CTRLMAP_PATH);
        if (!ctrlDir.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            ctrlDir.mkdirs();
        }
        FileListView flv = new FileListView(requireContext(), "json");
        flv.listFileAt(ctrlDir);
        builder.setView(flv);
        builder.setNegativeButton(android.R.string.cancel, null);
        androidx.appcompat.app.AlertDialog dialog = builder.create();
        flv.setFileSelectedListener(new FileSelectedListener() {
            @Override
            public void onFileSelected(File file, String path) {
                dialog.dismiss();
                LauncherPreferences.DEFAULT_PREF.edit()
                        .putString("defaultCtrl", path).apply();
                LauncherPreferences.loadPreferences(requireContext());
                if (mLayoutValue != null) mLayoutValue.setText(file.getName());
                syncNowAsync();
            }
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
