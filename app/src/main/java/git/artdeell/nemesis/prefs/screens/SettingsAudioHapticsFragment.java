package git.artdeell.nemesis.prefs.screens;

import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import git.artdeell.nemesis.prefs.LauncherPreferences;

public class SettingsAudioHapticsFragment extends SettingsBaseGlassFragment {
    @Override
    protected void buildContent(@NonNull LinearLayout root) {
        addHeader(root, "Audio & Haptics", "Configure touch vibration feedback and audio preferences.");
        addSwitch(root, "Haptic Feedback on Controls",
                "Vibrate briefly when pressing touch buttons and triggers.",
                !LauncherPreferences.PREF_DISABLE_GESTURES,
                v -> {
                    boolean vibr = v;
                    LauncherPreferences.DEFAULT_PREF.edit().putBoolean("hapticFeedback", vibr).apply();
                });
        addSwitch(root, "Mute Launcher Audio Focus",
                "Avoids interrupting background music when launching Minecraft.",
                LauncherPreferences.DEFAULT_PREF.getBoolean("muteLauncherAudio", false),
                v -> LauncherPreferences.DEFAULT_PREF.edit().putBoolean("muteLauncherAudio", v).apply());
    }
}
