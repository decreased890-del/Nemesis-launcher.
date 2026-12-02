package git.artdeell.mojo.fragments;

import static git.artdeell.mojo.Tools.openPath;
import static git.artdeell.mojo.Tools.shareLog;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.ProgressLayout;
import com.kdt.mcgui.mcVersionSpinner;

import git.artdeell.mojo.CustomControlsActivity;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.contracts.OpenDocumentWithExtension;
import git.artdeell.mojo.extra.ExtraConstants;
import git.artdeell.mojo.extra.ExtraCore;
import git.artdeell.mojo.instances.DisplayInstance;
import git.artdeell.mojo.instances.Instance;
import git.artdeell.mojo.instances.InstanceAdapterExtra;
import git.artdeell.mojo.instances.Instances;
import git.artdeell.mojo.utils.FileUtils;

import java.io.File;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    private mcVersionSpinner mVersionSpinner;
    private View mQuickActionsPanel;
    private ImageButton mQuickActionsButton;

    private final ActivityResultLauncher<Object> mModInstallerLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("jar"), data -> {
                if (data != null) Tools.launchModInstaller(requireContext(), data);
            });

    public MainMenuFragment() {
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Button newsButton = view.findViewById(R.id.news_button);
        Button socialMediaButton = view.findViewById(R.id.social_media_button);
        Button customControlButton = view.findViewById(R.id.custom_control_button);
        Button installJarButton = view.findViewById(R.id.install_jar_button);
        Button shareLogsButton = view.findViewById(R.id.share_logs_button);
        Button openDirectoryButton = view.findViewById(R.id.open_files_button);
        ImageButton editProfileButton = view.findViewById(R.id.edit_profile_button);
        Button playButton = view.findViewById(R.id.play_button);
        TextView heroInstanceName = view.findViewById(R.id.hero_instance_name);
        TextView heroInstanceMeta = view.findViewById(R.id.hero_instance_meta);
        TextView statusLabel = view.findViewById(R.id.status_label);
        TextView statusText = view.findViewById(R.id.status_text);
        TextView statusMeta = view.findViewById(R.id.status_meta);

        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);
        mQuickActionsPanel = view.findViewById(R.id.quick_actions_panel);
        mQuickActionsButton = view.findViewById(R.id.more_actions_button);
        mQuickActionsButton.setOnClickListener(v -> {
            boolean showActions = mQuickActionsPanel.getVisibility() != View.VISIBLE;
            mQuickActionsPanel.setVisibility(showActions ? View.VISIBLE : View.GONE);
            mQuickActionsButton.setSelected(showActions);
        });

        mVersionSpinner.setSelectionChangeListener(selection -> {
            if (selection instanceof DisplayInstance) {
                DisplayInstance instance = (DisplayInstance) selection;
                String name = Tools.validOrNullString(instance.name);
                String version = Tools.validOrNullString(instance.versionId);
                if (Instance.VERSION_LATEST_RELEASE.equalsIgnoreCase(version)) {
                    version = getString(R.string.profiles_latest_release);
                } else if (Instance.VERSION_LATEST_SNAPSHOT.equalsIgnoreCase(version)) {
                    version = getString(R.string.profiles_latest_snapshot);
                }

                String title = name != null
                        ? name
                        : version != null ? version : getString(R.string.main_menu_select_instance);
                heroInstanceName.setText(title);
                heroInstanceMeta.setText(version != null
                        ? getString(R.string.main_menu_version_format, version)
                        : getString(R.string.main_menu_select_instance));
                statusLabel.setText(R.string.main_menu_current_instance);
                statusText.setText(title);
                statusMeta.setText(version != null
                        ? getString(R.string.main_menu_version_format, version)
                        : "");
                statusMeta.setVisibility(version != null ? View.VISIBLE : View.GONE);
            } else if (selection instanceof InstanceAdapterExtra) {
                InstanceAdapterExtra extra = (InstanceAdapterExtra) selection;
                heroInstanceName.setText(R.string.main_menu_select_instance);
                heroInstanceMeta.setText(extra.name);
                statusLabel.setText(R.string.main_menu_no_instance_selected);
                statusText.setText(extra.name);
                statusMeta.setVisibility(View.GONE);
            }
        });

        newsButton.setOnClickListener(v -> {
            hideQuickActions();
            Tools.openURL(requireActivity(), Tools.URL_HOME);
        });
        socialMediaButton.setOnClickListener(v -> {
            hideQuickActions();
            Tools.openURL(requireActivity(), getString(R.string.social_media_invite));
        });
        customControlButton.setOnClickListener(v -> {
            hideQuickActions();
            startActivity(new Intent(requireContext(), CustomControlsActivity.class));
        });
        installJarButton.setOnClickListener(v -> {
            hideQuickActions();
            runInstallerWithConfirmation();
        });
        editProfileButton.setOnClickListener(v -> mVersionSpinner.openProfileEditor(requireActivity()));
        playButton.setOnClickListener(v -> ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true));
        shareLogsButton.setOnClickListener(v -> {
            hideQuickActions();
            shareLog(requireContext());
        });
        openDirectoryButton.setOnClickListener(v -> {
            hideQuickActions();
            openGameDirectory(v.getContext());
        });

        newsButton.setOnLongClickListener(v -> {
            hideQuickActions();
            Tools.swapFragment(requireActivity(), GamepadMapperFragment.class, GamepadMapperFragment.TAG, null);
            return true;
        });
    }

    private void hideQuickActions() {
        if (mQuickActionsPanel != null) mQuickActionsPanel.setVisibility(View.GONE);
        if (mQuickActionsButton != null) mQuickActionsButton.setSelected(false);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (mVersionSpinner != null) mVersionSpinner.setSelectionChangeListener(null);
        mVersionSpinner = null;
        mQuickActionsPanel = null;
        mQuickActionsButton = null;
    }

    private void openGameDirectory(Context context) {
        Instance instance = Instances.loadSelectedInstance();
        if (instance == null) {
            Toast.makeText(context, R.string.no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        File gameDirectory = instance.getGameDirectory();
        if (FileUtils.ensureDirectorySilently(gameDirectory)) {
            openPath(context, gameDirectory, false);
        } else {
            Toast.makeText(context, R.string.gamedir_open_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
    }

    private void runInstallerWithConfirmation() {
        if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        mModInstallerLauncher.launch(null);
    }
}
