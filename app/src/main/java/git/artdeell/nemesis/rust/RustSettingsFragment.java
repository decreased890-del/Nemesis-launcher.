package git.artdeell.nemesis.rust;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.backgrounds.WallpaperTheme;

/** Built-in Rust Edition settings: direct game launch, Java controls sync, diagnostics, and launcher updates. */
public class RustSettingsFragment extends Fragment {

    private SwitchCompat mSyncControlsSwitch;
    private Button mOpenButton;
    private Button mDiagnosticsButton;
    private Button mUpdateLauncherButton;
    private Button mSyncNowButton;
    private TextView mStatusText;

    public RustSettingsFragment() {
        super(R.layout.fragment_rust_settings);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mSyncControlsSwitch = view.findViewById(R.id.rust_sync_java_controls);
        mOpenButton = view.findViewById(R.id.rust_settings_open);
        mDiagnosticsButton = view.findViewById(R.id.rust_open_diagnostics);
        mUpdateLauncherButton = view.findViewById(R.id.rust_update_launcher);
        mSyncNowButton = view.findViewById(R.id.rust_update_client);
        mStatusText = view.findViewById(R.id.rust_update_status);

        Context context = requireContext();
        mSyncControlsSwitch.setChecked(RustClientManager.isSyncJavaControlsEnabled(context));
        mSyncControlsSwitch.setOnCheckedChangeListener((btn, checked) -> {
            RustClientManager.setSyncJavaControlsEnabled(requireContext(), checked);
            if (checked) {
                syncControlsAsync();
            }
        });

        mOpenButton.setOnClickListener(v -> RustClientManager.launch(requireContext()));
        mDiagnosticsButton.setOnClickListener(v -> RustClientManager.openDiagnostics(requireContext()));
        mUpdateLauncherButton.setOnClickListener(v -> checkLauncherUpdate());
        mSyncNowButton.setOnClickListener(v -> syncControlsAsync());

        WallpaperTheme.applyToViewTree(view, WallpaperTheme.current(context));
    }

    private void syncControlsAsync() {
        Context appContext = requireContext().getApplicationContext();
        mSyncNowButton.setEnabled(false);
        NemesisApplication.sExecutorService.execute(() -> {
            int count = -1;
            String error = null;
            try {
                count = JavaControlsConverter.syncActiveControls(appContext);
            } catch (Exception e) {
                error = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            }
            final int finalCount = count;
            final String finalError = error;
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                mSyncNowButton.setEnabled(true);
                mStatusText.setVisibility(View.VISIBLE);
                if (finalError == null) {
                    String msg = getString(R.string.rust_sync_controls_done, Math.max(0, finalCount));
                    mStatusText.setText(msg);
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
                } else {
                    mStatusText.setText(getString(R.string.rust_sync_controls_failed, finalError));
                }
            });
        });
    }

    private void checkLauncherUpdate() {
        Context appContext = requireContext().getApplicationContext();
        mStatusText.setVisibility(View.VISIBLE);
        mStatusText.setText(R.string.rust_status_checking);
        mUpdateLauncherButton.setEnabled(false);
        NemesisApplication.sExecutorService.execute(() -> {
            RustClientManager.ReleaseInfo launcherRelease = RustClientManager.fetchLatestLauncherRelease();
            String launcherVer = RustClientManager.getLauncherVersion(appContext);
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                mUpdateLauncherButton.setEnabled(true);
                if (launcherRelease == null || launcherRelease.apkUrl == null) {
                    mStatusText.setText("Nemesis Launcher v" + launcherVer + " (latest release check unavailable)");
                    return;
                }
                mStatusText.setText("Nemesis Launcher: v" + launcherVer + "  •  Latest: " + launcherRelease.tag);
                RustClientManager.downloadAndInstallApk(
                        requireContext(),
                        launcherRelease.apkUrl,
                        "nemesis-launcher-update.apk",
                        "Updating Nemesis Launcher (" + launcherRelease.tag + ")");
            });
        });
    }
}
