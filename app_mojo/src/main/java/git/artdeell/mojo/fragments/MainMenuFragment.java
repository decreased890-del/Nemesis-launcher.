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

    private mcVersionSpinner mVersionSpinner;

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
        addInstanceButton.setOnClickListener(v -> Tools.swapFragment(requireActivity(),
                ProfileTypeSelectFragment.class, ProfileTypeSelectFragment.TAG, null));
        viewAllButton.setOnClickListener(v -> openInstanceList());
        playButton.setOnClickListener(v -> ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true));
    }

    private void openInstanceList() {
        Tools.swapFragment(requireActivity(), InstanceListFragment.class, InstanceListFragment.TAG, null);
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

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (mVersionSpinner != null) mVersionSpinner.setSelectionChangeListener(null);
        mVersionSpinner = null;
    }

    @Override
    public void onResume() {
        super.onResume();
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
    }

}
