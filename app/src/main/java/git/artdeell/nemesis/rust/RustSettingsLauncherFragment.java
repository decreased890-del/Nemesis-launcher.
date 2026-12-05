package git.artdeell.nemesis.rust;

import android.app.AlertDialog;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import git.artdeell.nemesis.R;

/** Starling/Rust Launcher & Engine Updates settings tab. */
public class RustSettingsLauncherFragment extends RustSettingsBaseFragment {

    private static final String[] PROFILE_LABELS = {
            "Default Profile (0)", "Profile 1", "Profile 2", "Profile 3", "Profile 4"
    };
    private static final String[] PROFILE_VALUES = {"0", "1", "2", "3", "4"};

    private static final String[] ORIENT_LABELS = {
            "Landscape (Sensor)", "Portrait (Sensor)", "Landscape (Reversed)",
            "Portrait (Reversed)", "Automatic"
    };
    private static final String[] ORIENT_VALUES = {
            "landscape", "portrait", "reverse-landscape", "reverse-portrait", "auto"
    };

    private static final String[] UI_SCALE_LABELS = {
            "Auto (Phone DPI)", "85% (Compact)", "100% (Default)", "115% (Large)", "130% (Extra Large)"
    };
    private static final String[] UI_SCALE_VALUES = {"0", "85", "100", "115", "130"};

    private TextView mServerValue;
    private TextView mUpdateValue;

    @Override
    protected void buildContent() {
        LinearLayout profileCard = addCard("Profile & Interface");
        addDropdown(profileCard, "Active Rust Profile", PROFILE_LABELS, PROFILE_VALUES,
                String.valueOf(mStore.getProfile()),
                val -> mStore.setProfile(Integer.parseInt(val)));
        addDropdown(profileCard, "Screen Orientation", ORIENT_LABELS, ORIENT_VALUES,
                mStore.getOrientation(), mStore::setOrientation);
        addDropdown(profileCard, "In-Game UI Scale", UI_SCALE_LABELS, UI_SCALE_VALUES,
                String.valueOf(mStore.getUiScalePercent()),
                val -> mStore.setUiScalePercent(Integer.parseInt(val)));
        addToggle(profileCard, "Disable Launcher Animations",
                mStore.isDisableLauncherAnimations(), mStore::setDisableLauncherAnimations);
        String server = mStore.getQuickJoinServer();
        mServerValue = addAction(profileCard, "Quick-Join Server Address",
                server.isEmpty() ? "None" : server, v -> editQuickJoinServer());

        LinearLayout storageCard = addCard("Engine & Storage");
        addSlider(storageCard, "Worker Thread Limit", 0, 16, mStore.getWorkerLimit(),
                v -> v == 0 ? "Auto" : String.valueOf(v), mStore::setWorkerLimit);
        addSlider(storageCard, "RAM Cache Budget", 128, 4096, mStore.getCacheBudgetMib(),
                v -> v + " MiB", mStore::setCacheBudgetMib);
        addAction(storageCard, "Open Rust Game Directory", "Rust/",
                v -> RustClientManager.openRustDirectory(requireContext()));

        String version = RustClientManager.getInstalledVersion(requireContext());
        mUpdateValue = addAction(storageCard, "Update Rust Engine",
                version != null ? version : "Bundled", v -> triggerUpdate());
    }

    private void editQuickJoinServer() {
        EditText input = new EditText(requireContext());
        input.setSingleLine(true);
        input.setHint("play.example.com:25565");
        input.setText(mStore.getQuickJoinServer());
        int pad = dp(16);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(requireContext())
                .setTitle("Quick-Join Server Address")
                .setView(input)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String val = input.getText().toString().trim();
                    mStore.setQuickJoinServer(val);
                    if (mServerValue != null) {
                        mServerValue.setText(val.isEmpty() ? "None" : val);
                    }
                })
                .setNeutralButton("Clear", (d, w) -> {
                    mStore.setQuickJoinServer("");
                    if (mServerValue != null) mServerValue.setText("None");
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
