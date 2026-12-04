package git.artdeell.nemesis.backgrounds;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Aggregates Minecraft live wallpapers across all configured sources:
 * <ul>
 *     <li>https://wallsflow.com/tags/minecraft/</li>
 *     <li>https://motionbgs.com/tag:minecraft/</li>
 *     <li>https://moewalls.com/?s=minecraft</li>
 * </ul>
 */
public final class LiveWallpaperCatalog {
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);

    private LiveWallpaperCatalog() {}

    public static List<Wallpaper> loadAll(int page, String query) throws IOException {
        List<Callable<List<Wallpaper>>> tasks = new ArrayList<>(3);
        tasks.add(() -> {
            try {
                return new WallsflowProvider().load(page, query);
            } catch (Exception e) {
                return new ArrayList<>();
            }
        });
        tasks.add(() -> {
            try {
                return new MotionBgsProvider().load(page, query);
            } catch (Exception e) {
                return new ArrayList<>();
            }
        });
        tasks.add(() -> {
            try {
                return new MoeWallsProvider().load(page, query);
            } catch (Exception e) {
                return new ArrayList<>();
            }
        });

        List<List<Wallpaper>> lists = new ArrayList<>(3);
        try {
            List<Future<List<Wallpaper>>> futures = POOL.invokeAll(tasks);
            for (Future<List<Wallpaper>> f : futures) {
                try {
                    List<Wallpaper> res = f.get();
                    lists.add(res == null ? new ArrayList<>() : res);
                } catch (Exception e) {
                    lists.add(new ArrayList<>());
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Wallpaper search interrupted", e);
        }

        // Interleave results across Wallsflow, MotionBGs, and MoeWalls so every source appears immediately.
        List<Wallpaper> merged = new ArrayList<>();
        int max = 0;
        for (List<Wallpaper> l : lists) max = Math.max(max, l.size());
        for (int i = 0; i < max; i++) {
            for (List<Wallpaper> l : lists) {
                if (i < l.size()) merged.add(l.get(i));
            }
        }
        return merged;
    }

    public static void enrich(Wallpaper wallpaper) throws IOException {
        if (wallpaper == null) return;
        String provider = wallpaper.provider == null ? "wallsflow" : wallpaper.provider;
        switch (provider) {
            case "motionbgs":
                MotionBgsProvider.enrich(wallpaper);
                break;
            case "moewalls":
                MoeWallsProvider.enrich(wallpaper);
                break;
            default:
                WallsflowProvider.enrich(wallpaper);
                break;
        }
    }
}
