package git.artdeell.nemesis.prefs.screens;

import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import git.artdeell.nemesis.BuildConfig;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.contracts.OpenDocumentWithExtension;
import git.artdeell.nemesis.game.renderer.RendererCache;
import git.artdeell.nemesis.game.renderer.extra.GLESProvider;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.prefs.LauncherPreferences;
import git.artdeell.nemesis.utils.GpuUtils;
import git.artdeell.nemesis.vulkan.DriverInstaller;
import git.artdeell.nemesis.vulkan.DriverManager;
import git.artdeell.nemesis.vulkan.driver.BuiltinDriver;
import git.artdeell.nemesis.vulkan.driver.Driver;
import git.artdeell.nemesis.vulkan.ui.DriverConfigDialog;

/** Video tab of the settings screen. */
public class LauncherPreferenceVideoFragment extends SettingsTabFragment {

    private DriverConfigDialog mDialogScreen;
    private Row mDriverRow;

    private final ActivityResultLauncher<Object> mInstallDriver =
            registerForActivityResult(new OpenDocumentWithExtension("zip"), data -> {
                if (data != null) {
                    DriverInstaller.installDriverFromUri(requireContext(), data, this::openDriverDialog);
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_video, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        LinearLayout rows = view.findViewById(R.id.settings_video_rows);

        EditText search = view.findViewById(R.id.video_search);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                SettingsSearchFilter.apply(rows, s, 0);
                updateDriverRow();
            }
        });
        view.findViewById(R.id.video_apply).setOnClickListener(v -> {
            reloadPreferences();
            Toast.makeText(requireContext(), R.string.ui_settings_applied, Toast.LENGTH_SHORT).show();
        });
        view.findViewById(R.id.video_done).setOnClickListener(v -> {
            if (isAdded()) Tools.backToMainMenu(requireActivity());
        });

        // Renderer
        RendererCache renderers = RendererCache.getCompatibleRenderers(requireContext());
        String[] rendererIds = renderers.rendererIds.toArray(new String[0]);
        addDropdown(rows, R.string.ui_settings_renderer, renderers.rendererDisplayNames, rendererIds,
                prefs().getString("renderer", "opengles2"), value -> {
                    prefs().edit().putString("renderer", value).apply();
                    reloadPreferences();
                });

        // Ignore notch
        Row notch = addToggle(rows, R.string.ui_settings_ignore_notch, "ignoreNotch", false, null);
        notch.setVisible(LauncherPreferences.hasNotch(requireActivity()));

        // Resolution scale
        int resolution = (int) (LauncherPreferences.PREF_SCALE_FACTOR * 100);
        int resolutionMin = getResources().getInteger(R.integer.resolution_seekbar_min);
        if (resolution < resolutionMin) resolution = 100; // #724 bug fix
        addSlider(rows, R.string.ui_settings_resolution_scale, "resolutionRatio", resolutionMin, 100,
                resolution, value -> value + "%");

        // Sustained performance is only available since Nougat
        Row sustained = addToggle(rows, R.string.ui_settings_sustained_performance,
                "sustainedPerformance", LauncherPreferences.PREF_SUSTAINED_PERFORMANCE, null);
        sustained.setVisible(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N);

        addToggle(rows, R.string.ui_settings_surface_view, "alternate_surface",
                LauncherPreferences.PREF_USE_ALTERNATE_SURFACE, null);
        addToggle(rows, R.string.ui_settings_force_vsync, "force_vsync",
                LauncherPreferences.PREF_FORCE_VSYNC, null);

        // Show the ANGLE switch only if the ANGLE plugin is available
        GLESProvider provider = GLESProvider.getGlesProvider(requireContext(), true);
        boolean hasAngle = provider instanceof GLESProvider.ExternalAngleProvider
                || provider instanceof GLESProvider.SystemAngleProvider;
        Row angle = addToggle(rows, R.string.ui_settings_use_angle, "use_angle",
                LauncherPreferences.PREF_USE_ANGLE, null);
        angle.setVisible(hasAngle);

        // Vulkan drivers
        boolean gplay = BuildConfig.BUILD_TYPE.equals("gplay");
        boolean supported = DriverManager.isSupportedByDevice();
        Row systemDriver = addToggle(rows, R.string.ui_settings_system_vulkan_driver,
                "zinkPreferSystemDriver", LauncherPreferences.PREF_ZINK_PREFER_SYSTEM_DRIVER,
                this::updateDriverRow);
        systemDriver.setVisible(supported && (!gplay || GpuUtils.getGlInfo().isAdreno()));

        mDriverRow = addAction(rows, R.string.ui_settings_vulkan_driver, "", v -> openDriverDialog());
        updateDriverRow();
    }

    @Override
    public void onResume() {
        super.onResume();
        updateDriverRow();
    }

    private void updateDriverRow() {
        if (mDriverRow == null) return;
        boolean gplay = BuildConfig.BUILD_TYPE.equals("gplay");
        if (LauncherPreferences.PREF_ZINK_PREFER_SYSTEM_DRIVER || gplay
                || !DriverManager.isSupportedByDevice()) {
            mDriverRow.setVisible(false);
            return;
        }
        Driver driver = DriverManager.getPreferredDriver();
        if (driver instanceof BuiltinDriver) {
            mDriverRow.value.setText(BuiltinDriver.deviceHasDriver()
                    ? R.string.driver_default_name : R.string.driver_config_pref_subtitle);
        } else {
            mDriverRow.value.setText(driver.getName());
        }
        mDriverRow.setVisible(true);
    }

    private void openDriverDialog() {
        if (mDialogScreen == null) {
            mDialogScreen = new DriverConfigDialog();
            mDialogScreen.prepare(requireContext(), mInstallDriver);
            mDialogScreen.onDismiss(this::updateDriverRow);
        }
        mDialogScreen.show();
    }
}
