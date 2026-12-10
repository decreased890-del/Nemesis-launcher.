package git.artdeell.nemesis.prefs.screens;

import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.booster.GameBoosterEngine;
import git.artdeell.nemesis.fragments.BackgroundsFragment;

public class SettingsAppearanceFragment extends SettingsBaseGlassFragment {
    @Override
    protected void buildContent(@NonNull LinearLayout root) {
        addHeader(root, "Appearance", "Control Dark UI overlays, wallpaper brightness, and glass styling.");
        addSwitch(root, "Dark UI Scrim",
                "Turn OFF to show your custom wallpaper at 100% original brightness without dark overlays.",
                GameBoosterEngine.isDarkUi(requireContext()),
                v -> GameBoosterEngine.setDarkUi(requireContext(), v));
        addSwitch(root, "Pause Wallpaper During Gameplay",
                "Frees wallpaper video/bitmap memory whenever Minecraft launches.",
                GameBoosterEngine.isPauseWallpaperInGame(requireContext()),
                v -> GameBoosterEngine.setPauseWallpaperInGame(requireContext(), v));
        addButton(root, "Open Wallpapers Library", true, v ->
                Tools.swapFragment(requireActivity(), BackgroundsFragment.class, BackgroundsFragment.TAG, null));
    }
}
