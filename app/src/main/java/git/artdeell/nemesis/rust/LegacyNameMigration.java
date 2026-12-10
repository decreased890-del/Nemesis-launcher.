package git.artdeell.nemesis.rust;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.logging.Logger;

/**
 * One-time migration of legacy engine file names to the Nemesis ones.
 *
 * <p>Earlier builds of the Rust engine kept the upstream names for the player's settings and
 * save files ({@code sunrise-*}). The engine renamed those itself, so current and future builds
 * only read {@code nemesis-*}; whatever the player already had sits at the top of the game folder
 * under the old name and would be silently recreated as a default. This sweep moves the old
 * files to the new names instead, once, at launch.
 *
 * <p>Only the mod folders and settings/save files at the top of the game folder are touched.
 * Nothing is overwritten: when the new name exists and holds content, the legacy one is left in
 * place; an empty new folder created by the launcher gives way to the legacy one.
 */
public final class LegacyNameMigration {
    private static final Logger LOG = Logger.getLogger("LegacyNameMigration");

    /** legacy name → current name (the engine's own settings/save rename list). */
    private static final String[][] RENAMES = {
            {"sunrise-extras.txt",       "nemesis-extras.txt"},
            {"sunrise-graphics.txt",     "nemesis-graphics.txt"},
            {"sunrise-touch.json",       "nemesis-touch.json"},
            {"sunrise-pad.txt",          "nemesis-pad.txt"},
            {"sunrise-keypad.json",      "nemesis-keypad.json"},
            {"sunrise-controller.txt",   "nemesis-controller.txt"},
            {"sunrise-player.txt",       "nemesis-player.txt"},
            {"sunrise-player.txt.part",  "nemesis-player.txt.part"},
            {"sunrise-bluemap.txt",      "nemesis-bluemap.txt"},
            {"sunrise-appearance.json",  "nemesis-appearance.json"},
            {"sunrise-skins.json",       "nemesis-skins.json"},
            {"sunrise-mods.txt",         "nemesis-mods.txt"},
    };

    /** legacy mod folder names → current names (the engine's own mod directory names). */
    private static final String[][] DIR_RENAMES = {
            {"sunrise-mods",        "nemesis-mods"},
            {"sunrise-native-mods", "nemesis-native-mods"},
    };

    private LegacyNameMigration() {}

    /**
     * Moves legacy {@code sunrise-*} settings/save files in {@code gameDir} to their
     * {@code nemesis-*} names.
     * @return how many entries were renamed
     */
    public static int sweep(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return 0;
        int moved = 0;
        for (String[] pair : RENAMES) {
            File legacy = new File(gameDir, pair[0]);
            if (!legacy.isFile()) continue;
            moved += move(legacy, new File(gameDir, pair[1]), pair[0], pair[1]);
        }
        for (String[] pair : DIR_RENAMES) {
            File legacy = new File(gameDir, pair[0]);
            if (!legacy.isDirectory()) continue;
            moved += move(legacy, new File(gameDir, pair[1]), pair[0], pair[1]);
        }
        return moved;
    }

    private static int move(File legacy, File current, String from, String to) {
        if (current.exists()) {
            // The launcher pre-creates the new mod folders empty on every start; if the target is an
            // empty directory, drop it so the legacy folder with the player's mods can take its place.
            String[] contents = current.isDirectory() ? current.list() : null;
            if (current.isDirectory() && contents != null && contents.length == 0) {
                //noinspection ResultOfMethodCallIgnored
                current.delete();
            } else {
                return 0;
            }
        }
        try {
            Files.move(legacy.toPath(), current.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicFailed) {
            // ATOMIC_MOVE is not guaranteed across filesystems (e.g. /sdcard); fall back to a plain move.
            try {
                Files.move(legacy.toPath(), current.toPath());
            } catch (IOException | UncheckedIOException e) {
                LOG.warning("Could not rename " + from + " to " + to + ": " + e);
                return 0;
            }
        }
        LOG.info("Legacy name renamed: " + from + " -> " + to);
        return 1;
    }
}
