package git.artdeell.nemesis.overlay;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * What the in-game overlay actually did last time, kept where the launcher can read it without
 * a game running: the game writes it in its own process, the launcher shows it on the home
 * screen. Every step of the way is recorded, so a session that never got as far as the overlay
 * still says how far it did get — the difference between "the button is not drawn" and "the
 * overlay was never asked for", which no amount of guessing could tell apart.
 */
public final class OverlayStatus {
    public static final String FILE = "overlay-status.txt";

    private OverlayStatus() {}

    public static void record(Context context, String outcome) {
        try {
            File file = new File(context.getFilesDir(), FILE);
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write((System.currentTimeMillis() + " " + outcome)
                        .getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {
            // A diagnostic that cannot be written must not break the overlay.
        }
    }

    /** The last outcome without its timestamp, or null when no game session has recorded one. */
    public static String last(Context context) {
        try {
            File file = new File(context.getFilesDir(), FILE);
            if (!file.isFile()) return null;
            String text = org.apache.commons.io.FileUtils
                    .readFileToString(file, StandardCharsets.UTF_8).trim();
            int space = text.indexOf(' ');
            return space > 0 ? text.substring(space + 1) : text;
        } catch (Throwable t) {
            return null;
        }
    }
}
