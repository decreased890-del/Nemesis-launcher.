package git.artdeell.nemesis.prefs.screens;

import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import git.artdeell.nemesis.prefs.LauncherPreferences;

public class SettingsNetworkFragment extends SettingsBaseGlassFragment {
    @Override
    protected void buildContent(@NonNull LinearLayout root) {
        addHeader(root, "Network", "Configure mod catalog mirrors, verification, and download behavior.");
        addSwitch(root, "Verify Downloaded Jar & Asset Checksums",
                "Checks SHA-1/SHA-256 hashes after downloading mods and game files.",
                LauncherPreferences.PREF_CHECK_LIBRARY_SHA,
                v -> {
                    LauncherPreferences.PREF_CHECK_LIBRARY_SHA = v;
                    LauncherPreferences.DEFAULT_PREF.edit().putBoolean("checkLibraries", v).apply();
                });
        addSwitch(root, "Force Modrinth + Horizon Rust Catalog",
                "Combine Horizon native catalog with Modrinth mods in Rust Discover.",
                LauncherPreferences.DEFAULT_PREF.getBoolean("rustCombinedCatalog", true),
                v -> LauncherPreferences.DEFAULT_PREF.edit().putBoolean("rustCombinedCatalog", v).apply());
        addInfoRow(root, "Mod Repositories", "Modrinth · CurseForge · Horizon");
        addInfoRow(root, "Skin & Cape Services", "Microsoft · Ely.by · KLauncher");
    }
}
