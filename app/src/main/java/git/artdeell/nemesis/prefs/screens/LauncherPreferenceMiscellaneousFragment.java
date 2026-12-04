package git.artdeell.nemesis.prefs.screens;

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

import git.artdeell.nemesis.LauncherActivity;
import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.StorageFolderActivity;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.downloader.Downloader;
import git.artdeell.nemesis.prefs.LauncherPreferences;
import git.artdeell.nemesis.tasks.DataMigrator;
import git.artdeell.nemesis.utils.GpuUtils;

/** Miscellaneous tab of the settings screen. */
public class LauncherPreferenceMiscellaneousFragment extends SettingsTabFragment {

    private Row mMicrophone, mNotifications;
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
        LinearLayout col3 = view.findViewById(R.id.settings_misc_col3);

        // General
        addCardToggle(col1, R.string.ui_settings_verify_game_files, "checkGameFiles", true);
        addCardToggle(col1, R.string.ui_settings_rapid_start, "fastStartupCheck", true);
        addDropdown(col1, R.string.ui_settings_download_source,
                new String[]{getString(R.string.ui_settings_download_source_default),
                        getString(R.string.ui_settings_download_source_bmclapi)},
                new String[]{"default", "bmclapi"},
                prefs().getString("downloadSource", "default"),
                value -> {
                    prefs().edit().putString("downloadSource", value).apply();
                    reloadPreferences();
                });
        addCardToggle(col1, R.string.ui_settings_verify_manifest, "verifyManifest", true);
        mMicrophone = addCardToggle(col1, R.string.ui_settings_microphone, false, (button, checked) -> {
            if (checked) getLauncherActivity().askForPermission(23, Manifest.permission.RECORD_AUDIO);
            button.postDelayed(this::refreshStates, 300);
        });
        addAction(col1, R.string.ui_settings_data_migration, null, v -> {
            if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
            mMigrateLauncher.launch(null);
        });
        addButtonRow(col1, R.string.ui_settings_clear_metadata, v -> {
            if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
            NemesisApplication.sExecutorService.submit(() -> {
                try {
                    FileUtils.deleteDirectory(new File(Tools.DIR_CACHE, "string_cache"));
                } catch (IOException e) {
                    Tools.showErrorRemote(requireActivity(), R.string.preference_metadata_clear_fail, e);
                    return;
                }
                Tools.runOnUiThread(() -> Toast.makeText(requireActivity(),
                        R.string.preference_metadata_clear_complete, Toast.LENGTH_LONG).show());
            });
        }, R.string.ui_settings_clear_partfiles, v -> {
            if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
            NemesisApplication.sExecutorService.execute(() -> {
                ProgressLayout.setProgress(ProgressLayout.DATA_MIGRATION, 0, R.string.clean_partfiles_wait);
                try {
                    Downloader.clearCache();
                } catch (IOException e) {
                    Tools.showErrorRemote(e);
                }
                ProgressLayout.clearProgress(ProgressLayout.DATA_MIGRATION);
            });
        });
        addCardToggle(col1, R.string.ui_settings_show_memory_warning, "showMemoryWarning", true);
        addCardToggle(col1, R.string.ui_settings_disable_blocklist, "disableServerBlocklist", true);
        addCardToggle(col1, R.string.ui_settings_force_english, "force_english", false);
        mNotifications = addCardToggle(col1, R.string.ui_settings_notifications, false, (button, checked) -> {
            if (checked) getLauncherActivity().askForPermission(33, Manifest.permission.POST_NOTIFICATIONS);
            button.postDelayed(this::refreshStates, 300);
        });
        File storageRoot = Tools.getStorageRoot(requireContext());
        addAction(col1, R.string.ui_settings_game_folder,
                storageRoot == null ? null : storageRoot.getName(),
                v -> startActivity(new Intent(requireContext(), StorageFolderActivity.class)
                        .putExtra(StorageFolderActivity.EXTRA_RESTART, true)));

        // Experimental
        addCardToggle(col3, R.string.ui_settings_shader_dump, "dump_shaders", false);
        addCardToggle(col3, R.string.ui_settings_big_core, "bigCoreAffinity", false);
        boolean adreno = GpuUtils.getGlInfo().isAdreno();
        addCardToggle(col3, R.string.ui_settings_freedreno, "freedrenoSysmem", false).setVisible(adreno);
        addCardToggle(col3, R.string.ui_settings_force_opensl, "alsoftForceOpenSL", false);
        addCardToggle(col3, R.string.ui_settings_ubwc, "ubwcWorkaround", false).setVisible(adreno);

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

    /** Syncs the cards whose state is not stored in the preferences. */
    private void refreshStates() {
        if (mMicrophone == null) return;
        LauncherActivity activity = getLauncherActivity();
        mMicrophone.setCheckedSilently(activity.checkForPermission(23, Manifest.permission.RECORD_AUDIO));
        mNotifications.setCheckedSilently(activity.checkForPermission(33, Manifest.permission.POST_NOTIFICATIONS));
    }
}
