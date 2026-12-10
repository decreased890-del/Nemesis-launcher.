package git.artdeell.nemesis.rust;

import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Starling/Rust Diagnostics, Telemetry & Game File Cache tab. */
public class RustSettingsDiagnosticsFragment extends RustSettingsBaseFragment {

    private TextView mStatusValue;

    @Override
    protected void buildContent() {
        LinearLayout diagCard = addCard("Diagnostics & Logs");
        addAction(diagCard, "Open Rust Diagnostics", "Logs & Report ZIP",
                v -> RustClientManager.openDiagnostics(requireContext()));
        addToggle(diagCard, "Record Gameplay Performance",
                mStore.isRecordPerformance(), mStore::setRecordPerformance);

        LinearLayout filesCard = addCard("Rust Game Files");
        boolean prepared = RustClientManager.isResourcesPrepared(requireContext());
        mStatusValue = addAction(filesCard, "Re-download / Repair Rust Game Files",
                prepared ? "Prepared" : "Not Downloaded", v -> confirmRepair());
    }

    private void confirmRepair() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Re-download Rust Game Files")
                .setMessage("This clears cached Rust resources and starts a fresh background download.")
                .setPositiveButton("Repair", (d, w) -> {
                    RustClientManager.clearPreparedCache(requireContext());
                    RustClientManager.startBackgroundPrepare(requireContext());
                    if (mStatusValue != null) mStatusValue.setText("Downloading…");
                    Toast.makeText(requireContext(), "Downloading Rust game files in background…",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
