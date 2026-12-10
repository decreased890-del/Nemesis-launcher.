package git.artdeell.nemesis.prefs.screens;

import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import java.util.Locale;

import git.artdeell.nemesis.booster.GameBoosterEngine;
import git.artdeell.nemesis.prefs.LauncherPreferences;

public class SettingsPerfHudFragment extends SettingsBaseGlassFragment {
    @Override
    protected void buildContent(@NonNull LinearLayout root) {
        addHeader(root, "Perf HUD", "Live system telemetry and in-game thermal/FPS guardrails.");
        GameBoosterEngine.MemoryStats mem = GameBoosterEngine.readMemoryStats(requireContext());
        float temp = GameBoosterEngine.readDeviceTempCelsius(requireContext());
        addInfoRow(root, "Free RAM", mem.freeMb + " MB / " + mem.totalMb + " MB");
        addInfoRow(root, "Device Temperature", String.format(Locale.US, "%.1f°C", temp));
        addSwitch(root, "Sustained Performance Mode",
                "Requests Android sustained performance hints during gameplay.",
                LauncherPreferences.PREF_SUSTAINED_PERFORMANCE,
                v -> {
                    LauncherPreferences.PREF_SUSTAINED_PERFORMANCE = v;
                    LauncherPreferences.DEFAULT_PREF.edit().putBoolean("sustainedPerformance", v).apply();
                });
        addSwitch(root, "Thermal Protection Guardrail",
                "Automatically scales FPS cap when device temp >= 42°C.",
                GameBoosterEngine.isThermalProtection(requireContext()),
                v -> GameBoosterEngine.setThermalProtection(requireContext(), v));
    }
}
