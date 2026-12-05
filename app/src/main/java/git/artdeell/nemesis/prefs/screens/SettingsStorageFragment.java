package git.artdeell.nemesis.prefs.screens;

import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import java.io.File;
import java.util.Locale;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.booster.GameBoosterEngine;
import git.artdeell.nemesis.rust.RustClientManager;

public class SettingsStorageFragment extends SettingsBaseGlassFragment {
    @Override
    protected void buildContent(@NonNull LinearLayout root) {
        addHeader(root, "Storage", "Inspect launcher storage usage and reclaim cached space.");
        TextView instSize = addInfoRow(root, "Java Instances", "Calculating…");
        TextView rustSize = addInfoRow(root, "Rust Engine Data", "Calculating…");
        TextView cacheSize = addInfoRow(root, "Download & Icon Cache", "Calculating…");

        Runnable calc = () -> NemesisApplication.sExecutorService.execute(() -> {
            String s1 = fmt(dirSize(new File(Tools.DIR_GAME_HOME, "instances"), 0));
            File rDir = RustClientManager.getSharedRustDirectory(requireContext());
            String s2 = fmt(dirSize(rDir, 0));
            String s3 = fmt(dirSize(Tools.DIR_CACHE, 0));
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                instSize.setText(s1);
                rustSize.setText(s2);
                cacheSize.setText(s3);
            });
        });
        calc.run();

        addButton(root, "Clear Cache & Purge RAM", true, v -> {
            NemesisApplication.sExecutorService.execute(() -> {
                deleteChildren(Tools.DIR_CACHE);
                int[] res = GameBoosterEngine.purgeRam(requireContext());
                Tools.runOnUiThread(() -> {
                    if (!isAdded()) return;
                    calc.run();
                    Toast.makeText(requireContext(),
                            "Cache cleared · " + res[1] + " MB free", Toast.LENGTH_SHORT).show();
                });
            });
        });

        addButton(root, "Open Rust Directory", false, v ->
                RustClientManager.openRustDirectory(requireContext()));
    }

    private static long dirSize(File f, int depth) {
        if (f == null || !f.exists() || depth > 5) return 0;
        if (!f.isDirectory()) return f.length();
        long s = 0;
        File[] list = f.listFiles();
        if (list != null) for (File c : list) s += dirSize(c, depth + 1);
        return s;
    }

    private static void deleteChildren(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f.isDirectory()) {
                try { org.apache.commons.io.FileUtils.deleteDirectory(f); } catch (Throwable ignored) {}
            } else {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    private static String fmt(long b) {
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        if (b < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0));
    }
}
