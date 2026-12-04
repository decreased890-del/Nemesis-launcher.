package git.artdeell.nemesis.fragments;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.mcVersionSpinner;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.authenticator.accounts.Account;
import git.artdeell.nemesis.authenticator.accounts.Accounts;
import git.artdeell.nemesis.extra.ExtraConstants;
import git.artdeell.nemesis.extra.ExtraCore;
import git.artdeell.nemesis.instances.DisplayInstance;
import git.artdeell.nemesis.instances.Instance;
import git.artdeell.nemesis.instances.InstanceAdapterExtra;
import git.artdeell.nemesis.instances.Instances;

import java.io.File;

/** Home dashboard: the selected instance, what is in it, and the play button. */
public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    private mcVersionSpinner mVersionSpinner;
    private TextView mName, mMeta, mLastPlayed, mAccountName;
    private TextView mChipLoader, mChipMods, mChipWorlds, mChipPacks;
    private ImageView mAvatar;
    private String mVersion;
    private int mBindToken;

    public MainMenuFragment() {
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mName = view.findViewById(R.id.hero_instance_name);
        mMeta = view.findViewById(R.id.hero_instance_meta);
        mLastPlayed = view.findViewById(R.id.home_last_played);
        mAccountName = view.findViewById(R.id.home_account_name);
        mAvatar = view.findViewById(R.id.home_account_avatar);
        mChipLoader = view.findViewById(R.id.home_chip_loader);
        mChipMods = view.findViewById(R.id.home_chip_mods);
        mChipWorlds = view.findViewById(R.id.home_chip_worlds);
        mChipPacks = view.findViewById(R.id.home_chip_packs);

        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);
        mVersionSpinner.setSelectionChangeListener(this::bind);

        view.findViewById(R.id.play_button).setOnClickListener(
                v -> ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true));
        view.findViewById(R.id.home_instance_button).setOnClickListener(v -> openInstanceList());
        mName.setOnClickListener(v -> openInstanceList());
        view.findViewById(R.id.home_edit_button).setOnClickListener(
                v -> mVersionSpinner.openProfileEditor(requireActivity()));
    }

    private void openInstanceList() {
        Tools.swapFragment(requireActivity(), InstanceListFragment.class, InstanceListFragment.TAG, null);
    }

    private void bind(Object selection) {
        int token = ++mBindToken;
        if (selection instanceof DisplayInstance) {
            DisplayInstance instance = (DisplayInstance) selection;
            String name = Tools.validOrNullString(instance.name);
            mVersion = displayVersion(instance.versionId);
            mName.setText(name != null ? name
                    : mVersion != null ? mVersion : getString(R.string.main_menu_select_instance));
            mMeta.setText(mVersion != null
                    ? getString(R.string.main_menu_version_format, mVersion)
                    : getString(R.string.main_menu_select_instance));
            long lastPlayed = findLastPlayed(instance);
            mLastPlayed.setText(lastPlayed > 0
                    ? DateUtils.getRelativeTimeSpanString(lastPlayed, System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
                    : getString(R.string.home_recent_never_played));
            loadFacts(instance, token);
        } else if (selection instanceof InstanceAdapterExtra) {
            InstanceAdapterExtra extra = (InstanceAdapterExtra) selection;
            mVersion = null;
            mName.setText(R.string.main_menu_select_instance);
            mMeta.setText(extra.name);
            mLastPlayed.setText(R.string.home_recent_never_played);
            setChip(mChipLoader, null);
            setChip(mChipMods, null);
            setChip(mChipWorlds, null);
            setChip(mChipPacks, null);
        }
    }

    /** Reads the loader and the content of the instance off the main thread. */
    private void loadFacts(DisplayInstance instance, int token) {
        NemesisApplication.sExecutorService.execute(() -> {
            File root = instance.getInstanceRoot();
            String loader = null;
            int mods = 0, worlds = 0, packs = 0;
            if (root != null) {
                if (new File(root, "libraries/net/fabricmc/fabric-loader").exists()) loader = "fabric";
                else if (new File(root, "libraries/net/neoforged/neoforge").exists()) loader = "neoforge";
                else if (new File(root, "libraries/net/minecraftforge/forge").exists()) loader = "forge";
                else if (new File(root, "libraries/org/quiltmc/quilt-loader").exists()) loader = "quilt";
                else loader = "vanilla";
                mods = count(root, "mods", true);
                worlds = count(root, "saves", false);
                packs = count(root, "resourcepacks", true) + count(root, "shaderpacks", true);
            }
            final String foundLoader = loader;
            final int foundMods = mods, foundWorlds = worlds, foundPacks = packs;
            Tools.runOnUiThread(() -> {
                if (!isAdded() || token != mBindToken) return;
                if (foundLoader == null) {
                    setChip(mChipLoader, null);
                    setChip(mChipMods, null);
                    setChip(mChipWorlds, null);
                    setChip(mChipPacks, null);
                    return;
                }
                String loaderName;
                switch (foundLoader) {
                    case "fabric": loaderName = getString(R.string.home_loader_fabric); break;
                    case "forge": loaderName = getString(R.string.home_loader_forge); break;
                    case "neoforge": loaderName = getString(R.string.home_loader_neoforge); break;
                    case "quilt": loaderName = getString(R.string.home_loader_quilt); break;
                    default: loaderName = getString(R.string.home_loader_vanilla); break;
                }
                mMeta.setText(mVersion != null
                        ? getString(R.string.main_menu_version_format, mVersion) + " · " + loaderName
                        : loaderName);
                setChip(mChipLoader, loaderName);
                setChip(mChipMods, foundMods > 0 ? getString(R.string.home_chip_mods, foundMods) : null);
                setChip(mChipWorlds, foundWorlds > 0 ? getString(R.string.home_chip_worlds, foundWorlds) : null);
                setChip(mChipPacks, foundPacks > 0 ? getString(R.string.home_chip_packs, foundPacks) : null);
            });
        });
    }

    private static void setChip(TextView chip, String text) {
        if (text == null) {
            chip.setVisibility(View.GONE);
        } else {
            chip.setText(text);
            chip.setVisibility(View.VISIBLE);
        }
    }

    /** @param files true to count files, false to count directories */
    private static int count(File gameDirectory, String name, boolean files) {
        File[] children = new File(gameDirectory, name).listFiles();
        if (children == null) return 0;
        int count = 0;
        for (File child : children) {
            if (child.isDirectory() != files) count++;
        }
        return count;
    }

    private void bindAccount() {
        NemesisApplication.sExecutorService.execute(() -> {
            Account account = Accounts.getCurrent();
            String name = account == null ? getString(R.string.home_no_account) : account.username;
            Bitmap face = account == null ? null : account.getSkinFace();
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                mAccountName.setText(name);
                if (face != null) mAvatar.setImageBitmap(face);
                else mAvatar.setImageResource(R.drawable.ic_ui_steve);
            });
        });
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
        mBindToken++;
    }

    @Override
    public void onResume() {
        super.onResume();
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
        bindAccount();
    }
}
