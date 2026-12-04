package git.artdeell.nemesis.prefs.screens;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.utils.GpuUtils;

/** Experimental tab of the settings screen. */
public class LauncherPreferenceExperimentalFragment extends SettingsTabFragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_experimental, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        LinearLayout rows = view.findViewById(R.id.settings_experimental_rows);

        addCardToggle(rows, R.string.ui_settings_shader_dump, "dump_shaders", false);
        addCardToggle(rows, R.string.ui_settings_big_core, "bigCoreAffinity", false);
        boolean adreno = GpuUtils.getGlInfo().isAdreno();
        addCardToggle(rows, R.string.ui_settings_freedreno, "freedrenoSysmem", false).setVisible(adreno);
        addCardToggle(rows, R.string.ui_settings_force_opensl, "alsoftForceOpenSL", false);
        addCardToggle(rows, R.string.ui_settings_ubwc, "ubwcWorkaround", false).setVisible(adreno);
    }
}
