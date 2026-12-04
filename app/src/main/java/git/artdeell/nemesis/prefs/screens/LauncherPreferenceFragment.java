package git.artdeell.nemesis.prefs.screens;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.widget.TextViewCompat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;

/**
 * The settings screen: the section list on the left, the selected section on the right.
 */
public class LauncherPreferenceFragment extends Fragment {
    public static final String TAG = "SETTINGS_FRAGMENT";

    private static final String STATE_TAB = "tab";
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
            updateTabs(view);
        }
    }

    private static int tabOf(Fragment fragment) {
        for (int i = 0; i < TAB_CLASSES.length; i++) {
            if (TAB_CLASSES[i].isInstance(fragment)) return i;
        }
        return 0;
    }

    private void showTab(int tab) {
        mTab = tab;
        FragmentManager manager = getChildFragmentManager();
        if (manager.isStateSaved()) return;
        Fragment fragment = manager.findFragmentByTag(TAB_TAGS[tab]);
        if (fragment == null) {
            try {
                fragment = (Fragment) TAB_CLASSES[tab].newInstance();
            } catch (Exception e) {
                throw new IllegalStateException("Unable to create the settings tab", e);
            }
        }
        manager.beginTransaction().replace(R.id.settings_content, fragment, TAB_TAGS[tab]).commit();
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
