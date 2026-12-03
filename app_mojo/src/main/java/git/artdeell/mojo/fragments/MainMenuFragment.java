package git.artdeell.mojo.fragments;

import static git.artdeell.mojo.Tools.openPath;
import static git.artdeell.mojo.Tools.shareLog;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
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
import git.artdeell.mojo.instances.InstanceIconProvider;
import git.artdeell.mojo.instances.Instances;
import git.artdeell.mojo.utils.FileUtils;

import java.io.File;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    /* Entries of the "more than a launcher" quick actions dialog */
    private static final int ACTION_NEWS = 0;
    private static final int ACTION_SOCIAL = 1;
    private static final int ACTION_CUSTOM_CONTROLS = 2;
    private static final int ACTION_INSTALL_JAR = 3;
    private static final int ACTION_SHARE_LOGS = 4;
    private static final int ACTION_OPEN_DIRECTORY = 5;

    private mcVersionSpinner mVersionSpinner;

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

        TextView heroInstanceName = view.findViewById(R.id.hero_instance_name);
        TextView heroVersionBadge = view.findViewById(R.id.hero_version_badge);
        TextView heroInstanceMeta = view.findViewById(R.id.hero_instance_meta);
        TextView statVersion = view.findViewById(R.id.home_stat_version);
        ImageView recentThumbnail = view.findViewById(R.id.recent_thumbnail);
        TextView recentTitle = view.findViewById(R.id.recent_title);
        TextView recentMeta = view.findViewById(R.id.recent_meta);
        TextView recentBadge = view.findViewById(R.id.recent_badge);
        View editProfileButton = view.findViewById(R.id.edit_profile_button);
        View addInstanceButton = view.findViewById(R.id.recent_add_button);
        View viewAllButton = view.findViewById(R.id.home_recent_view_all);
        View moreButton = view.findViewById(R.id.footer_more_button);
        View footerCup = view.findViewById(R.id.home_footer_cup);
        View playButton = view.findViewById(R.id.play_button);

        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);
        mVersionSpinner.setSelectionChangeListener(selection -> {
            if (selection instanceof DisplayInstance) {
                DisplayInstance instance = (DisplayInstance) selection;
                String name = Tools.validOrNullString(instance.name);
                String version = displayVersion(instance.versionId);

                String title = name != null
                        ? name
                        : version != null ? version : getString(R.string.main_menu_select_instance);
                heroInstanceName.setText(title);
                setBadge(heroVersionBadge, version);
                heroInstanceMeta.setText(version != null
                        ? getString(R.string.main_menu_version_format, version)
                        : getString(R.string.main_menu_select_instance));
                statVersion.setText(version != null
                        ? getString(R.string.home_stat_version, version)
                        : getString(R.string.main_menu_select_instance));

                recentTitle.setText(title);
                setBadge(recentBadge, version);
                recentThumbnail.setImageDrawable(InstanceIconProvider.fetchIcon(getResources(), instance));
                long lastPlayed = findLastPlayed(instance);
                recentMeta.setText(lastPlayed > 0
                        ? getString(R.string.main_menu_last_played) + " " + DateUtils.getRelativeTimeSpanString(
                                lastPlayed, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
                                DateUtils.FORMAT_ABBREV_RELATIVE)
                        : getString(R.string.home_recent_never_played));
            } else if (selection instanceof InstanceAdapterExtra) {
                InstanceAdapterExtra extra = (InstanceAdapterExtra) selection;
                heroInstanceName.setText(R.string.main_menu_select_instance);
                setBadge(heroVersionBadge, null);
                heroInstanceMeta.setText(extra.name);
                statVersion.setText(extra.name);

                recentTitle.setText(extra.name);
                setBadge(recentBadge, null);
                recentThumbnail.setImageResource(R.drawable.ic_add);
                recentMeta.setText(R.string.home_recent_never_played);
            }
        });

        editProfileButton.setOnClickListener(v -> mVersionSpinner.openProfileEditor(requireActivity()));
        addInstanceButton.setOnClickListener(v -> openInstanceList());
        viewAllButton.setOnClickListener(v -> openInstanceList());
        playButton.setOnClickListener(v -> ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true));
        moreButton.setOnClickListener(v -> showQuickActions());
        // Hidden shortcut kept from the old quick actions panel.
        footerCup.setOnLongClickListener(v -> {
            Tools.swapFragment(requireActivity(), GamepadMapperFragment.class, GamepadMapperFragment.TAG, null);
            return true;
        });
    }

    private void openInstanceList() {
        Tools.swapFragment(requireActivity(), ProfileTypeSelectFragment.class, ProfileTypeSelectFragment.TAG, null);
    }

    private String displayVersion(String versionId) {
        String version = Tools.validOrNullString(versionId);
        if (Instance.VERSION_LATEST_RELEASE.equalsIgnoreCase(version)) {
            return getString(R.string.profiles_latest_release);
        } else if (Instance.VERSION_LATEST_SNAPSHOT.equalsIgnoreCase(version)) {
            return getString(R.string.profiles_latest_snapshot);
        }
        return version;
    }

    private static void setBadge(TextView badge, String version) {
        if (version == null) {
            badge.setVisibility(View.GONE);
        } else {
            badge.setText(version);
            badge.setVisibility(View.VISIBLE);
        }
    }

    /**
     * The launcher does not track play sessions, so the best available signal is the newest
     * file the game wrote into the instance (its log, its saves or the instance itself).
     */
    private static long findLastPlayed(DisplayInstance instance) {
        File root = instance.getInstanceRoot();
        if (root == null) return 0;
        long latest = 0;
        for (File gameDirectory : new File[]{root, Instances.SHARED_DATA_DIRECTORY}) {
            for (File candidate : new File[]{
                    new File(gameDirectory, "logs/latest.log"),
                    new File(gameDirectory, "saves"),
                    gameDirectory}) {
                if (candidate.exists()) latest = Math.max(latest, candidate.lastModified());
            }
        }
        return latest;
    }

    private void showQuickActions() {
        final Context context = requireContext();
        final int[] labels = {
                R.string.main_menu_news,
                R.string.mcl_button_social_media,
                R.string.mcl_option_customcontrol,
                R.string.main_install_jar_file,
                R.string.main_share_logs,
                R.string.mcl_button_open_directory
        };
        final CharSequence[] items = new CharSequence[labels.length];
        for (int i = 0; i < labels.length; i++) items[i] = getText(labels[i]);
        new AlertDialog.Builder(context)
                .setTitle(R.string.main_menu_quick_actions)
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case ACTION_NEWS:
                            Tools.openURL(requireActivity(), Tools.URL_HOME);
                            break;
                        case ACTION_SOCIAL:
                            Tools.openURL(requireActivity(), getString(R.string.social_media_invite));
                            break;
                        case ACTION_CUSTOM_CONTROLS:
                            startActivity(new Intent(context, CustomControlsActivity.class));
                            break;
                        case ACTION_INSTALL_JAR:
                            runInstallerWithConfirmation();
                            break;
                        case ACTION_SHARE_LOGS:
                            shareLog(context);
                            break;
                        case ACTION_OPEN_DIRECTORY:
                            openGameDirectory(context);
                            break;
                    }
                })
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (mVersionSpinner != null) mVersionSpinner.setSelectionChangeListener(null);
        mVersionSpinner = null;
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
