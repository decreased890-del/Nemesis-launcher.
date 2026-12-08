package git.artdeell.nemesis.prefs.screens;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;

import java.util.Locale;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.booster.GameBoosterEngine;

/**
 * Real lag-reducing Game Booster dashboard with live RAM/thermal telemetry,
 * RAM Purge, preset modes (Ultra FPS, PvP, Balanced, Saver), and runtime hooks.
 */
public class SettingsGameBoosterFragment extends Fragment {

    private TextView mRamText, mTempText, mPurgeBtn;
    private ProgressBar mRamBar;
    private View mCardUltra, mCardPvp, mCardBalanced, mCardSaver;
    private SwitchCompat mSwPurge, mSwHeap, mSwThermal, mSwTurbo, mSwWallpaper, mSwGc, mSwParticles, mSwMenuBlur;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        ScrollView sv = new ScrollView(requireContext());
        sv.setBackgroundResource(R.drawable.bg_glass_modal);
        sv.setTag("dark_box");
        int pad = dp(14);

        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        sv.addView(root);

        // Header
        TextView title = new TextView(requireContext());
        title.setText("Game Booster");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(16f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title);

        TextView sub = new TextView(requireContext());
        sub.setText("Real pre-launch memory purge, auto-heap safety, low-latency GC, and thermal FPS scaling.");
        sub.setTextColor(0xA8FFFFFF);
        sub.setTextSize(11f);
        root.addView(sub);

        // Telemetry Bar + Purge RAM button
        LinearLayout telemetry = new LinearLayout(requireContext());
        telemetry.setOrientation(LinearLayout.VERTICAL);
        telemetry.setBackgroundResource(R.drawable.bg_glass_row);
        telemetry.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(10);
        telemetry.setLayoutParams(tlp);

        LinearLayout topRow = new LinearLayout(requireContext());
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

        LinearLayout statsCol = new LinearLayout(requireContext());
        statsCol.setOrientation(LinearLayout.VERTICAL);
        statsCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mRamText = new TextView(requireContext());
        mRamText.setTextColor(0xFFFFFFFF);
        mRamText.setTextSize(12.5f);
        mRamText.setTypeface(null, android.graphics.Typeface.BOLD);
        statsCol.addView(mRamText);

        mTempText = new TextView(requireContext());
        mTempText.setTextColor(0xB8FFFFFF);
        mTempText.setTextSize(10.5f);
        statsCol.addView(mTempText);
        topRow.addView(statsCol);

        mPurgeBtn = new TextView(requireContext());
        mPurgeBtn.setTag("theme_primary_btn");
        mPurgeBtn.setText(R.string.booster_purge_ram);
        mPurgeBtn.setTextColor(0xFFFFFFFF);
        mPurgeBtn.setTextSize(11.5f);
        mPurgeBtn.setTypeface(null, android.graphics.Typeface.BOLD);
        mPurgeBtn.setBackgroundResource(R.drawable.bg_purple_cta);
        mPurgeBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        mPurgeBtn.setOnClickListener(v -> {
            int[] res = GameBoosterEngine.purgeRam(requireContext());
            refreshTelemetry();
            Toast.makeText(requireContext(),
                    getString(R.string.booster_purged_toast, res[0], res[1]),
                    Toast.LENGTH_SHORT).show();
        });
        topRow.addView(mPurgeBtn);
        telemetry.addView(topRow);

        mRamBar = new ProgressBar(requireContext(), null, android.R.attr.progressBarStyleHorizontal);
        mRamBar.setMax(100);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        blp.topMargin = dp(8);
        telemetry.addView(mRamBar, blp);
        root.addView(telemetry);

        // Preset Mode Cards Row
        TextView pLabel = new TextView(requireContext());
        pLabel.setText("PERFORMANCE PRESET");
        pLabel.setTextColor(0x98FFFFFF);
        pLabel.setTextSize(10f);
        pLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(12);
        plp.bottomMargin = dp(6);
        root.addView(pLabel, plp);

        LinearLayout presetsRow = new LinearLayout(requireContext());
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);
        mCardUltra = addPresetCard(presetsRow, "Ultra FPS", "Max frames & GC", GameBoosterEngine.MODE_ULTRA);
        mCardPvp = addPresetCard(presetsRow, "PvP", "120 FPS + crisp HUD", GameBoosterEngine.MODE_PVP);
        mCardBalanced = addPresetCard(presetsRow, "Balanced", "60 FPS steady", GameBoosterEngine.MODE_BALANCED);
        mCardSaver = addPresetCard(presetsRow, "Saver", "45 FPS cool thermal", GameBoosterEngine.MODE_SAVER);
        root.addView(presetsRow);

        // Active Runtime Switches
        TextView sLabel = new TextView(requireContext());
        sLabel.setText("ACTIVE OPTIMIZATIONS");
        sLabel.setTextColor(0x98FFFFFF);
        sLabel.setTextSize(10f);
        sLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(12);
        slp.bottomMargin = dp(6);
        root.addView(sLabel, slp);

        mSwPurge = addToggle(root, "Pre-Launch RAM Purge",
                "Trim launcher caches and trigger JVM GC before starting Minecraft.",
                GameBoosterEngine.isPreLaunchPurge(requireContext()),
                v -> GameBoosterEngine.setPreLaunchPurge(requireContext(), v));
        mSwHeap = addToggle(root, "Auto-Heap & OOM Guard",
                "Automatically caps -Xmx below free Android memory to prevent LMK crashes.",
                GameBoosterEngine.isAutoHeapGuard(requireContext()),
                v -> GameBoosterEngine.setAutoHeapGuard(requireContext(), v));
        mSwThermal = addToggle(root, "Thermal Throttling Protection",
                "Caps FPS when device temperature reaches 42°C to avoid thermal stutter.",
                GameBoosterEngine.isThermalProtection(requireContext()),
                v -> GameBoosterEngine.setThermalProtection(requireContext(), v));
        mSwTurbo = addToggle(root, "Turbo Launch",
                "Skips redundant jar verification overhead during modloader startup.",
                GameBoosterEngine.isTurboLaunch(requireContext()),
                v -> GameBoosterEngine.setTurboLaunch(requireContext(), v));
        mSwWallpaper = addToggle(root, "Pause Live Wallpaper In-Game",
                "Suspends background video/bitmaps while playing to save 150+ MB RAM.",
                GameBoosterEngine.isPauseWallpaperInGame(requireContext()),
                v -> GameBoosterEngine.setPauseWallpaperInGame(requireContext(), v));
        mSwGc = addToggle(root, "Low-Latency Mobile G1GC",
                "Injects 30ms max-pause G1GC flags for smoother frame pacing.",
                GameBoosterEngine.isLowLatencyGc(requireContext()),
                v -> GameBoosterEngine.setLowLatencyGc(requireContext(), v));
        mSwParticles = addToggle(root, "Reduce Heavy Particles & Clouds",
                "Applies Decreased particles & fast clouds in options.txt on Ultra/PvP.",
                GameBoosterEngine.isReduceParticles(requireContext()),
                v -> GameBoosterEngine.setReduceParticles(requireContext(), v));
        mSwMenuBlur = addToggle(root, "Disable Menu Background Blur",
                "Writes menuBackgroundBlurriness:0 in options.txt. Fixes the FPS tank when a menu opens.",
                GameBoosterEngine.isMenuBlurDisabled(requireContext()),
                v -> GameBoosterEngine.setMenuBlurDisabled(requireContext(), v));

        refreshTelemetry();
        syncPresetSelection();
        git.artdeell.nemesis.backgrounds.WallpaperTheme.applyToViewTree(
                sv, git.artdeell.nemesis.backgrounds.WallpaperTheme.current(requireContext()));
        return sv;
    }

    private View addPresetCard(LinearLayout parent, String title, String sub, String mode) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setTag("theme_preset_card");
        card.setBackgroundResource(R.drawable.bg_sidebar_pill_item);
        card.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginEnd(dp(6));
        card.setLayoutParams(lp);

        TextView t = new TextView(requireContext());
        t.setText(title);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(12f);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(t);

        TextView s = new TextView(requireContext());
        s.setText(sub);
        s.setTextColor(0xB0FFFFFF);
        s.setTextSize(9.5f);
        card.addView(s);

        card.setOnClickListener(v -> {
            GameBoosterEngine.setMode(requireContext(), mode);
            syncPresetSelection();
            syncSwitchesFromEngine();
        });
        parent.addView(card);
        return card;
    }

    private interface BoolCb { void onChange(boolean v); }

    private SwitchCompat addToggle(LinearLayout parent, String title, String summary,
                                   boolean checked, BoolCb cb) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_glass_row);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);

        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = new TextView(requireContext());
        t.setText(title);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(12f);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        col.addView(t);

        TextView s = new TextView(requireContext());
        s.setText(summary);
        s.setTextColor(0xA4FFFFFF);
        s.setTextSize(10f);
        col.addView(s);

        SwitchCompat sw = new SwitchCompat(requireContext());
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((b, v) -> cb.onChange(v));
        row.setOnClickListener(v -> sw.toggle());
        row.addView(col);
        row.addView(sw);
        parent.addView(row);
        return sw;
    }

    private void syncPresetSelection() {
        String mode = GameBoosterEngine.getMode(requireContext());
        mCardUltra.setSelected(GameBoosterEngine.MODE_ULTRA.equals(mode));
        mCardPvp.setSelected(GameBoosterEngine.MODE_PVP.equals(mode));
        mCardBalanced.setSelected(GameBoosterEngine.MODE_BALANCED.equals(mode));
        mCardSaver.setSelected(GameBoosterEngine.MODE_SAVER.equals(mode));
        if (getView() != null) {
            git.artdeell.nemesis.backgrounds.WallpaperTheme.applyToViewTree(
                    getView(), git.artdeell.nemesis.backgrounds.WallpaperTheme.current(requireContext()));
        }
    }

    private void syncSwitchesFromEngine() {
        mSwPurge.setChecked(GameBoosterEngine.isPreLaunchPurge(requireContext()));
        mSwHeap.setChecked(GameBoosterEngine.isAutoHeapGuard(requireContext()));
        mSwThermal.setChecked(GameBoosterEngine.isThermalProtection(requireContext()));
        mSwTurbo.setChecked(GameBoosterEngine.isTurboLaunch(requireContext()));
        mSwWallpaper.setChecked(GameBoosterEngine.isPauseWallpaperInGame(requireContext()));
        mSwGc.setChecked(GameBoosterEngine.isLowLatencyGc(requireContext()));
        mSwParticles.setChecked(GameBoosterEngine.isReduceParticles(requireContext()));
        if (mSwMenuBlur != null) mSwMenuBlur.setChecked(GameBoosterEngine.isMenuBlurDisabled(requireContext()));
    }

    private void refreshTelemetry() {
        GameBoosterEngine.MemoryStats mem = GameBoosterEngine.readMemoryStats(requireContext());
        float temp = GameBoosterEngine.readDeviceTempCelsius(requireContext());
        mRamText.setText(String.format(Locale.US, "Memory: %d MB Free / %d MB Total (%d%% used)",
                mem.freeMb, mem.totalMb, mem.usedPct));
        mTempText.setText(String.format(Locale.US, "Device Temp: %.1f°C · Active Preset: %s",
                temp, GameBoosterEngine.getModeLabel(requireContext())));
        mRamBar.setProgress(mem.usedPct);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
