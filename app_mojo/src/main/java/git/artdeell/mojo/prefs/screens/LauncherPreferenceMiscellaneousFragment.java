package git.artdeell.mojo.prefs.screens;

import android.Manifest;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.kdt.mcgui.ProgressLayout;

import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.IOException;

import git.artdeell.mojo.LauncherActivity;
import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.R;
import git.artdeell.mojo.StorageFolderActivity;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.downloader.Downloader;
import git.artdeell.mojo.prefs.LauncherPreferences;
import git.artdeell.mojo.tasks.DataMigrator;
import git.artdeell.mojo.utils.GpuUtils;

/** Miscellaneous tab of the settings screen. */
public class LauncherPreferenceMiscellaneousFragment extends SettingsTabFragment {

    private Row mMicrophone, mNotifications, mMigration, mClearMetadata, mClearPartfiles;
    private TextView mDownloadSourceSubtitle;
    private boolean mHasPartfiles;

    private final ActivityResultLauncher<Uri> mMigrateLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(), (Uri uri) -> {
                if (uri != null) {
                    new AlertDialog.Builder(requireActivity())
                            .setTitle(R.string.migration_progress_warning_title)
                            .setMessage(R.string.migration_progress_warning_summary)
                            .setPositiveButton(android.R.string.ok, (d, w) ->
                                    new DataMigrator(requireActivity(), uri).migrateData())
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                }
                refreshStates();
            }
    );

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_misc, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        LinearLayout col1 = view.findViewById(R.id.settings_misc_col1);
        LinearLayout col2 = view.findViewById(R.id.settings_misc_col2);
        LinearLayout col3 = view.findViewById(R.id.settings_misc_col3);

        // Column 1
        addCardToggle(col1, R.string.ui_settings_verify_game_files, "checkGameFiles", true);
        addCardToggle(col1, R.string.ui_settings_rapid_start, "fastStartupCheck", true);
        Row downloadSource = addCardToggle(col1, R.string.ui_settings_download_source,
                "bmclapi".equals(prefs().getString("downloadSource", "default")), (button, checked) -> {
                    prefs().edit().putString("downloadSource", checked ? "bmclapi" : "default").apply();
                    reloadPreferences();
                    updateDownloadSourceSubtitle();
                });
        mDownloadSourceSubtitle = downloadSource.view.findViewById(R.id.row_subtitle);
        updateDownloadSourceSubtitle();
        addCardToggle(col1, R.string.ui_settings_verify_manifest, "verifyManifest", true);
        mMicrophone = addCardToggle(col1, R.string.ui_settings_microphone, false, (button, checked) -> {
            if (checked) getLauncherActivity().askForPermission(23, Manifest.permission.RECORD_AUDIO);
            button.postDelayed(this::refreshStates, 300);
        });
        mMigration = addCardToggle(col1, R.string.ui_settings_data_migration, false, (button, checked) -> {
            if (!checked) return;
            if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) {
                mMigration.setCheckedSilently(false);
                return;
            }
            mMigrateLauncher.launch(null);
        });

        // Column 2
        addCardToggle(col2, R.string.ui_settings_force_english, "force_english", false);
        mNotifications = addCardToggle(col2, R.string.ui_settings_notifications, false, (button, checked) -> {
            if (checked) getLauncherActivity().askForPermission(33, Manifest.permission.POST_NOTIFICATIONS);
            button.postDelayed(this::refreshStates, 300);
        });
        mClearMetadata = addCardToggle(col2, R.string.ui_settings_clear_metadata, false, (button, checked) -> {
            if (!checked) return;
            if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) {
                mClearMetadata.setCheckedSilently(false);
                return;
            }
            MojoApplication.sExecutorService.submit(() -> {
                try {
                    FileUtils.deleteDirectory(new File(Tools.DIR_CACHE, "string_cache"));
                } catch (IOException e) {
                    Tools.showErrorRemote(requireActivity(), R.string.preference_metadata_clear_fail, e);
                    return;
                }
                Tools.runOnUiThread(() -> {
                    Toast.makeText(requireActivity(), R.string.preference_metadata_clear_complete, Toast.LENGTH_LONG).show();
                    refreshStates();
                });
            });
        });
        mClearPartfiles = addCardToggle(col2, R.string.ui_settings_clear_partfiles, false, (button, checked) -> {
            if (!checked) return;
            if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) {
                mClearPartfiles.setCheckedSilently(false);
                return;
            }
            MojoApplication.sExecutorService.execute(() -> {
                ProgressLayout.setProgress(ProgressLayout.DATA_MIGRATION, 0, R.string.clean_partfiles_wait);
                try {
                    Downloader.clearCache();
                } catch (IOException e) {
                    Tools.showErrorRemote(e);
                }
                ProgressLayout.clearProgress(ProgressLayout.DATA_MIGRATION);
                Tools.runOnUiThread(this::refreshStates);
            });
        });
        addCardToggle(col2, R.string.ui_settings_show_memory_warning, "showMemoryWarning", true);
        addCardToggle(col2, R.string.ui_settings_disable_blocklist, "disableServerBlocklist", true);
        File storageRoot = Tools.getStorageRoot(requireContext());
        addAction(col2, R.string.ui_settings_game_folder,
                storageRoot == null ? null : storageRoot.getName(),
                v -> startActivity(new Intent(requireContext(), StorageFolderActivity.class)
                        .putExtra(StorageFolderActivity.EXTRA_RESTART, true)));

        // Column 3
        View experimental = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_settings_card_title, col3, false);
        ((TextView) experimental.findViewById(R.id.row_title)).setText(R.string.ui_settings_experimental);
        col3.addView(experimental);
        addCardToggle(col3, R.string.ui_settings_shader_dump, "dump_shaders", false);
        addCardToggle(col3, R.string.ui_settings_big_core, "bigCoreAffinity", false);
        boolean adreno = GpuUtils.getGlInfo().isAdreno();
        addCardToggle(col3, R.string.ui_settings_freedreno, "freedrenoSysmem", false).setVisible(adreno);
        addCardToggle(col3, R.string.ui_settings_force_opensl, "alsoftForceOpenSL", false);
        addCardToggle(col3, R.string.ui_settings_ubwc, "ubwcWorkaround", false).setVisible(adreno);

        MojoApplication.sExecutorService.execute(() -> {
            double size = Downloader.calculateCacheSizeMegabytes();
            Tools.runOnUiThread(() -> {
                mHasPartfiles = size > 0;
                refreshStates();
            });
        });
        refreshStates();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshStates();
    }

    private LauncherActivity getLauncherActivity() {
        return (LauncherActivity) requireActivity();
    }

    private void updateDownloadSourceSubtitle() {
        if (mDownloadSourceSubtitle == null) return;
        mDownloadSourceSubtitle.setVisibility(View.VISIBLE);
        mDownloadSourceSubtitle.setText("bmclapi".equals(prefs().getString("downloadSource", "default"))
                ? R.string.ui_settings_download_source_bmclapi
                : R.string.ui_settings_download_source_default);
    }

    /** Syncs the cards whose state is not stored in the preferences. */
    private void refreshStates() {
        if (mMicrophone == null) return;
        LauncherActivity activity = getLauncherActivity();
        mMicrophone.setCheckedSilently(activity.checkForPermission(23, Manifest.permission.RECORD_AUDIO));
        mNotifications.setCheckedSilently(activity.checkForPermission(33, Manifest.permission.POST_NOTIFICATIONS));
        mMigration.setCheckedSilently(false);
        mClearMetadata.setCheckedSilently(new File(Tools.DIR_CACHE, "string_cache").exists());
        mClearPartfiles.setCheckedSilently(mHasPartfiles);
    }
}
