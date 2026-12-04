package git.artdeell.nemesis.prefs.screens;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.rust.RustClientManager;
import git.artdeell.nemesis.rust.RustSettingsFragment;

/**
 * The settings screen: the section list on the left, the selected section on the right.
 * In Rust mode, the Java section is replaced with Rust settings while the other sections stay.
 */
public class LauncherPreferenceFragment extends Fragment {
    public static final String TAG = "SETTINGS_FRAGMENT";

    private static final String STATE_TAB = "tab";
    private static final int TAB_INDEX_RUNTIME = 2;
    private static final int[] TAB_IDS = {
            R.id.settings_tab_video, R.id.settings_tab_controls,
            R.id.settings_tab_java, R.id.settings_tab_misc, R.id.settings_tab_experimental
    };
    private static final Class<?>[] TAB_CLASSES = {
            LauncherPreferenceVideoFragment.class, LauncherPreferenceControlFragment.class,
            LauncherPreferenceJavaFragment.class, LauncherPreferenceMiscellaneousFragment.class,
            LauncherPreferenceExperimentalFragment.class
    };
    private static final String[] TAB_TAGS = {
            "settings_video", "settings_controls", "settings_java", "settings_misc",
            "settings_experimental"
    };

    private int mTab;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (savedInstanceState != null) mTab = savedInstanceState.getInt(STATE_TAB, 0);
        boolean rustMode = RustClientManager.isRustMode(requireContext());
        TextView runtimeTab = view.findViewById(R.id.settings_tab_java);
        runtimeTab.setText(rustMode ? R.string.rust_settings_tab : R.string.ui_settings_tab_java);

        view.findViewById(R.id.settings_back).setOnClickListener(
                v -> Tools.backToMainMenu(requireActivity()));
        for (int i = 0; i < TAB_IDS.length; i++) {
            final int tab = i;
            view.findViewById(TAB_IDS[i]).setOnClickListener(v -> showTab(tab));
        }
        Fragment restored = getChildFragmentManager().findFragmentById(R.id.settings_content);
        if (restored == null) {
            showTab(mTab);
        } else {
            mTab = tabOf(restored);
            if (mTab == TAB_INDEX_RUNTIME && rustMode && !(restored instanceof RustSettingsFragment)) {
                showTab(TAB_INDEX_RUNTIME);
            } else if (mTab == TAB_INDEX_RUNTIME && !rustMode && restored instanceof RustSettingsFragment) {
                showTab(TAB_INDEX_RUNTIME);
            } else {
                updateTabs(view);
            }
        }
    }

    private static int tabOf(Fragment fragment) {
        if (fragment instanceof RustSettingsFragment) return TAB_INDEX_RUNTIME;
        for (int i = 0; i < TAB_CLASSES.length; i++) {
            if (TAB_CLASSES[i].isInstance(fragment)) return i;
        }
        return 0;
    }

    private void showTab(int tab) {
        mTab = tab;
        FragmentManager manager = getChildFragmentManager();
        if (manager.isStateSaved()) return;
        boolean rustMode = RustClientManager.isRustMode(requireContext());
        String tag = (tab == TAB_INDEX_RUNTIME && rustMode) ? "settings_rust" : TAB_TAGS[tab];
        Class<?> cls = (tab == TAB_INDEX_RUNTIME && rustMode)
                ? RustSettingsFragment.class : TAB_CLASSES[tab];
        Fragment fragment = manager.findFragmentByTag(tag);
        if (fragment == null) {
            try {
                fragment = (Fragment) cls.newInstance();
            } catch (Exception e) {
                throw new IllegalStateException("Unable to create the settings tab", e);
            }
        }
        manager.beginTransaction().replace(R.id.settings_content, fragment, tag).commit();
        updateTabs(requireView());
    }

    private void updateTabs(View view) {
        ColorStateList tint = androidx.core.content.ContextCompat.getColorStateList(
                view.getContext(), R.color.ui_settings_tab_text);
        for (int i = 0; i < TAB_IDS.length; i++) {
            TextView tab = view.findViewById(TAB_IDS[i]);
            tab.setSelected(i == mTab);
            TextViewCompat.setCompoundDrawableTintList(tab, tint);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, mTab);
    }
}
