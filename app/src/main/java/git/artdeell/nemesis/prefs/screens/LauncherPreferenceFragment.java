package git.artdeell.nemesis.prefs.screens;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.backgrounds.WallpaperTheme;
import git.artdeell.nemesis.rust.RustClientManager;
import git.artdeell.nemesis.rust.RustSettingsControlsFragment;
import git.artdeell.nemesis.rust.RustSettingsDiagnosticsFragment;
import git.artdeell.nemesis.rust.RustSettingsExperimentalFragment;
import git.artdeell.nemesis.rust.RustSettingsLauncherFragment;
import git.artdeell.nemesis.rust.RustSettingsVideoFragment;

/**
 * Settings screen: displays all 15 sections, adapting Video/Controls/Java/Experimental to Java vs Rust mode.
 */
public class LauncherPreferenceFragment extends Fragment {
    public static final String TAG = "SETTINGS_FRAGMENT";
    public static final String ARG_INITIAL_TAB = "initial_tab";

    // Semantic tab constants (mapped cleanly in both Java & Rust modes)
    public static final int TAB_RUST_VIDEO = 0;
    public static final int TAB_JAVA_CONTROLS = 1;
    public static final int TAB_RUST_CONTROLS = 1;
    public static final int TAB_GAME_BOOSTER = 100;
    public static final int TAB_RUST_LAUNCHER = 101;
    public static final int TAB_STORAGE = 102;
    public static final int TAB_RUST_DIAGNOSTICS = 103;

    private static final String STATE_TAB = "tab";
    private static final String STATE_RUST = "rust";

    private static final int[] JAVA_TAB_IDS = {
            R.id.settings_tab_video, R.id.settings_tab_controls, R.id.settings_tab_java,
            R.id.settings_tab_booster, R.id.settings_tab_jvm_tuning, R.id.settings_rust_tab_launcher,
            R.id.settings_tab_appearance, R.id.settings_tab_perf_hud, R.id.settings_tab_audio_haptics,
            R.id.settings_tab_accounts_sync, R.id.settings_tab_network, R.id.settings_tab_storage,
            R.id.settings_tab_misc, R.id.settings_tab_experimental, R.id.settings_rust_tab_diagnostics
    };
    private static final Class<?>[] JAVA_TAB_CLASSES = {
            LauncherPreferenceVideoFragment.class, LauncherPreferenceControlFragment.class,
            LauncherPreferenceJavaFragment.class, SettingsGameBoosterFragment.class,
            SettingsJvmTuningFragment.class, RustSettingsLauncherFragment.class,
            SettingsAppearanceFragment.class, SettingsPerfHudFragment.class,
            SettingsAudioHapticsFragment.class, SettingsAccountsSyncFragment.class,
            SettingsNetworkFragment.class, SettingsStorageFragment.class,
            LauncherPreferenceMiscellaneousFragment.class, LauncherPreferenceExperimentalFragment.class,
            RustSettingsDiagnosticsFragment.class
    };
    private static final String[] JAVA_TAB_TAGS = {
            "settings_video", "settings_controls", "settings_java",
            "settings_booster", "settings_jvm_tuning", "rust_settings_launcher",
            "settings_appearance", "settings_perf_hud", "settings_audio_haptics",
            "settings_accounts_sync", "settings_network", "settings_storage",
            "settings_misc", "settings_experimental", "rust_settings_diagnostics"
    };

    private static final int[] RUST_TAB_IDS = {
            R.id.settings_rust_tab_video, R.id.settings_rust_tab_controls,
            R.id.settings_tab_booster, R.id.settings_rust_tab_launcher,
            R.id.settings_tab_appearance, R.id.settings_tab_perf_hud,
            R.id.settings_tab_audio_haptics, R.id.settings_tab_accounts_sync,
            R.id.settings_tab_network, R.id.settings_tab_storage,
            R.id.settings_rust_tab_experimental, R.id.settings_rust_tab_diagnostics
    };
    private static final Class<?>[] RUST_TAB_CLASSES = {
            RustSettingsVideoFragment.class, RustSettingsControlsFragment.class,
            SettingsGameBoosterFragment.class, RustSettingsLauncherFragment.class,
            SettingsAppearanceFragment.class, SettingsPerfHudFragment.class,
            SettingsAudioHapticsFragment.class, SettingsAccountsSyncFragment.class,
            SettingsNetworkFragment.class, SettingsStorageFragment.class,
            RustSettingsExperimentalFragment.class, RustSettingsDiagnosticsFragment.class
    };
    private static final String[] RUST_TAB_TAGS = {
            "rust_settings_video", "rust_settings_controls",
            "settings_booster", "rust_settings_launcher",
            "settings_appearance", "settings_perf_hud",
            "settings_audio_haptics", "settings_accounts_sync",
            "settings_network", "settings_storage",
            "rust_settings_experimental", "rust_settings_diagnostics"
    };

    private int mTab;
    private boolean mRustMode;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mRustMode = RustClientManager.isRustMode(requireContext());
        if (savedInstanceState != null) {
            mTab = savedInstanceState.getInt(STATE_TAB, 0);
            if (savedInstanceState.getBoolean(STATE_RUST, mRustMode) != mRustMode) {
                mTab = 0;
            }
        } else {
            Bundle args = getArguments();
            if (args != null && args.containsKey(ARG_INITIAL_TAB)) {
                mTab = resolveTabArg(args.getInt(ARG_INITIAL_TAB, 0));
            }
        }

        view.findViewById(R.id.settings_back).setOnClickListener(
                v -> Tools.backToMainMenu(requireActivity()));

        // Bind each tab exactly once. The shared tabs exist in both mode lists; binding them
        // twice left the Rust listener on top (gated on mRustMode), which made every shared
        // tab dead in Java mode. Instead resolve the index against the ACTIVE mode at click time.
        java.util.LinkedHashSet<Integer> bound = new java.util.LinkedHashSet<>();
        for (int id : JAVA_TAB_IDS) bound.add(id);
        for (int id : RUST_TAB_IDS) bound.add(id);
        for (final int id : bound) {
            view.findViewById(id).setOnClickListener(v -> onTabClicked(id));
        }
        applyModeVisibility(view);

        Fragment restored = getChildFragmentManager().findFragmentById(R.id.settings_content);
        if (restored == null || tabOf(restored) < 0) {
            showTab(mTab);
        } else {
            mTab = tabOf(restored);
            updateTabs(view);
        }
        WallpaperTheme.applyToViewTree(view, WallpaperTheme.current(requireContext()));
    }

    private int resolveTabArg(int arg) {
        if (arg == TAB_GAME_BOOSTER) return indexOfClass(SettingsGameBoosterFragment.class);
        if (arg == TAB_RUST_LAUNCHER) return indexOfClass(RustSettingsLauncherFragment.class);
        if (arg == TAB_STORAGE) return indexOfClass(SettingsStorageFragment.class);
        if (arg == TAB_RUST_DIAGNOSTICS) return indexOfClass(RustSettingsDiagnosticsFragment.class);
        return Math.max(0, Math.min(activeIds().length - 1, arg));
    }

    private int indexOfClass(Class<?> cls) {
        Class<?>[] arr = activeClasses();
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == cls) return i;
        }
        return 0;
    }

    /** Switches tabs immediately if Launch with Rust changes while Settings is visible. */
    public void refreshMode() {
        if (!isAdded() || getView() == null) return;
        boolean next = RustClientManager.isRustMode(requireContext());
        if (next == mRustMode) return;
        mRustMode = next;
        mTab = 0;
        applyModeVisibility(getView());
        showTab(0);
    }

    private int[] activeIds() {
        return mRustMode ? RUST_TAB_IDS : JAVA_TAB_IDS;
    }

    private Class<?>[] activeClasses() {
        return mRustMode ? RUST_TAB_CLASSES : JAVA_TAB_CLASSES;
    }

    private String[] activeTags() {
        return mRustMode ? RUST_TAB_TAGS : JAVA_TAB_TAGS;
    }

    private void onTabClicked(int id) {
        int[] ids = activeIds();
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] == id) {
                showTab(i);
                return;
            }
        }
    }

    private void applyModeVisibility(View view) {
        // Hide all mode-specific tabs first, then show active ones
        for (int id : JAVA_TAB_IDS) view.findViewById(id).setVisibility(View.GONE);
        for (int id : RUST_TAB_IDS) view.findViewById(id).setVisibility(View.GONE);
        for (int id : activeIds()) view.findViewById(id).setVisibility(View.VISIBLE);
    }

    private int tabOf(Fragment fragment) {
        Class<?>[] classes = activeClasses();
        for (int i = 0; i < classes.length; i++) {
            if (classes[i].isInstance(fragment)) return i;
        }
        return -1;
    }

    private void showTab(int tab) {
        int[] ids = activeIds();
        if (tab < 0 || tab >= ids.length) tab = 0;
        mTab = tab;
        FragmentManager manager = getChildFragmentManager();
        if (manager.isStateSaved()) return;
        String[] tags = activeTags();
        Class<?>[] classes = activeClasses();
        Fragment fragment = manager.findFragmentByTag(tags[tab]);
        if (fragment == null) {
            try {
                fragment = (Fragment) classes[tab].newInstance();
            } catch (Exception e) {
                throw new IllegalStateException("Unable to create the settings tab", e);
            }
        }
        manager.beginTransaction().replace(R.id.settings_content, fragment, tags[tab]).commit();
        updateTabs(requireView());
        requireView().post(() -> {
            if (isAdded()) {
                WallpaperTheme.applyToViewTree(getView(), WallpaperTheme.current(requireContext()));
            }
        });
    }

    private void updateTabs(View view) {
        ColorStateList tint = ContextCompat.getColorStateList(
                view.getContext(), R.color.ui_settings_tab_text);
        int[] ids = activeIds();
        for (int i = 0; i < ids.length; i++) {
            TextView tab = view.findViewById(ids[i]);
            tab.setSelected(i == mTab);
            TextViewCompat.setCompoundDrawableTintList(tab, tint);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, mTab);
        outState.putBoolean(STATE_RUST, mRustMode);
    }
}
