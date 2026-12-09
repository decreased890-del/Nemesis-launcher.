package git.artdeell.nemesis.rust;

import android.app.AlertDialog;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import git.artdeell.nemesis.R;

/** Starling/Rust Launcher & Engine Updates settings tab. */
public class RustSettingsLauncherFragment extends RustSettingsBaseFragment {

    private static final String[] PROFILE_VALUES = {"0", "1", "2", "3", "4"};
    private static final int[] PROFILE_LABELS = {
            R.string.rust_settings_profile_default, R.string.rust_settings_profile_n,
            R.string.rust_settings_profile_n, R.string.rust_settings_profile_n, R.string.rust_settings_profile_n
    };

    private static final int[] ORIENT_LABELS = {
            R.string.rust_settings_orientation_landscape_sensor, R.string.rust_settings_orientation_portrait_sensor,
            R.string.rust_settings_orientation_landscape_rev, R.string.rust_settings_orientation_portrait_rev,
            R.string.rust_settings_orientation_auto
    };
    private static final String[] ORIENT_VALUES = {
            "landscape", "portrait", "reverse-landscape", "reverse-portrait", "auto"
    };

    private static final int[] UI_SCALE_LABELS = {
            R.string.rust_settings_scale_auto, R.string.rust_settings_scale_compact,
            R.string.rust_settings_scale_default, R.string.rust_settings_scale_large,
            R.string.rust_settings_scale_xl
    };
    private static final String[] UI_SCALE_VALUES = {"0", "85", "100", "115", "130"};

    private TextView mServerValue;
    private TextView mUpdateValue;

    @Override
    protected void buildContent() {
        String[] profileLabels = profileLabels();
        String[] orientLabels = labels(ORIENT_LABELS);
        String[] scaleLabels = labels(UI_SCALE_LABELS);
        LinearLayout profileCard = addCard(getString(R.string.rust_settings_profile_card));
        addDropdown(profileCard, getString(R.string.rust_settings_active_profile), profileLabels, PROFILE_VALUES,
                String.valueOf(mStore.getProfile()),
                val -> mStore.setProfile(Integer.parseInt(val)));
        addDropdown(profileCard, getString(R.string.rust_settings_orientation), orientLabels, ORIENT_VALUES,
                mStore.getOrientation(), mStore::setOrientation);
        addDropdown(profileCard, getString(R.string.rust_settings_ui_scale), scaleLabels, UI_SCALE_VALUES,
                String.valueOf(mStore.getUiScalePercent()),
                val -> mStore.setUiScalePercent(Integer.parseInt(val)));
        addToggle(profileCard, getString(R.string.rust_settings_disable_animations),
                mStore.isDisableLauncherAnimations(), mStore::setDisableLauncherAnimations);
        String server = mStore.getQuickJoinServer();
        mServerValue = addAction(profileCard, getString(R.string.rust_settings_quickjoin_label),
                server.isEmpty() ? getString(R.string.rust_settings_quickjoin_none) : server, v -> editQuickJoinServer());

        LinearLayout storageCard = addCard(getString(R.string.rust_settings_engine_card));
        addSlider(storageCard, getString(R.string.rust_settings_worker_limit), 0, 16, mStore.getWorkerLimit(),
                v -> v == 0 ? getString(R.string.rust_settings_worker_auto) : String.valueOf(v), mStore::setWorkerLimit);
        addSlider(storageCard, getString(R.string.rust_settings_cache_budget), 128, 4096, mStore.getCacheBudgetMib(),
                v -> v + " MiB", mStore::setCacheBudgetMib);
        addAction(storageCard, getString(R.string.rust_settings_open_dir), "Rust/",
                v -> RustClientManager.openRustDirectory(requireContext()));

        String version = RustClientManager.getInstalledVersion(requireContext());
        mUpdateValue = addAction(storageCard, getString(R.string.rust_settings_update_engine),
                version != null ? version : getString(R.string.rust_settings_bundled), v -> triggerUpdate());
    }

    /** Labels for the "Profile 1..4" entries, with the default profile translated separately. */
    private String[] profileLabels() {
        String[] out = new String[PROFILE_LABELS.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = i == 0 ? getString(R.string.rust_settings_profile_default)
                    : getString(R.string.rust_settings_profile_n, i);
        }
        return out;
    }

    private String[] labels(int[] resIds) {
        String[] out = new String[resIds.length];
        for (int i = 0; i < out.length; i++) out[i] = getString(resIds[i]);
        return out;
    }

    private void editQuickJoinServer() {
        EditText input = new EditText(requireContext());
        input.setSingleLine(true);
        input.setHint(getString(R.string.rust_settings_quickjoin_hint));
        input.setText(mStore.getQuickJoinServer());
        int pad = dp(16);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.rust_settings_quickjoin_label)
                .setView(input)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String val = input.getText().toString().trim();
                    mStore.setQuickJoinServer(val);
                    if (mServerValue != null) {
                        mServerValue.setText(val.isEmpty() ? getString(R.string.rust_settings_quickjoin_none) : val);
                    }
                })
                .setNeutralButton(R.string.rust_settings_clear, (d, w) -> {
                    mStore.setQuickJoinServer("");
                    if (mServerValue != null) mServerValue.setText(R.string.rust_settings_quickjoin_none);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void triggerUpdate() {
        if (!isAdded()) return;
        RustClientManager.installLatest(requireActivity(), msg -> {
            if (!isAdded()) return;
            if (mUpdateValue != null) mUpdateValue.setText(msg);
            Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
        });
    }
}
