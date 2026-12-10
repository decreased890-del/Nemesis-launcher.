package git.artdeell.nemesis.prefs.screens;

import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;

import git.artdeell.nemesis.booster.GameBoosterEngine;
import git.artdeell.nemesis.prefs.LauncherPreferences;

public class SettingsJvmTuningFragment extends SettingsBaseGlassFragment {
    @Override
    protected void buildContent(@NonNull LinearLayout root) {
        addHeader(root, "JVM Tuning", "Configure garbage collection, heap allocation, and custom JVM flags.");
        addInfoRow(root, "Configured Heap (-Xmx)", LauncherPreferences.PREF_RAM_ALLOCATION + " MB");
        addSwitch(root, "Low-Latency Mobile G1GC",
                "Uses bounded 30ms pause times to smooth chunk loading.",
                GameBoosterEngine.isLowLatencyGc(requireContext()),
                v -> GameBoosterEngine.setLowLatencyGc(requireContext(), v));
        addSwitch(root, "Auto-Heap Safety Guard",
                "Prevents OOM kills by clamping heap within free Android RAM.",
                GameBoosterEngine.isAutoHeapGuard(requireContext()),
                v -> GameBoosterEngine.setAutoHeapGuard(requireContext(), v));
        addSwitch(root, "Turbo Launch JVM Flags",
                "Disables slow Forge/FML certificate discrepancy scans.",
                GameBoosterEngine.isTurboLaunch(requireContext()),
                v -> GameBoosterEngine.setTurboLaunch(requireContext(), v));

        EditText argsField = addTextField(root, "Custom Global JVM Arguments",
                LauncherPreferences.PREF_CUSTOM_JAVA_ARGS == null ? "" : LauncherPreferences.PREF_CUSTOM_JAVA_ARGS);
        addButton(root, "Save JVM Arguments", true, v -> {
            String args = argsField.getText().toString().trim();
            LauncherPreferences.PREF_CUSTOM_JAVA_ARGS = args;
            LauncherPreferences.DEFAULT_PREF.edit().putString("javaArgs", args).apply();
            Toast.makeText(requireContext(), "JVM arguments saved", Toast.LENGTH_SHORT).show();
        });
    }
}
