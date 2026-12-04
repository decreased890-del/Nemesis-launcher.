package git.artdeell.nemesis.modding.modpacks;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Number, size and date formatting for the mod(pack) browser. */
public final class ModpackFormat {
    private ModpackFormat() {}

    /** 1234 -> "1.2K", 12345678 -> "12M" */
    public static String formatCount(long value) {
        if (value < 1000) return String.valueOf(value);
        long unit = 1;
        String suffix = "";
        if (value >= 1_000_000_000L) { unit = 1_000_000_000L; suffix = "B"; }
        else if (value >= 1_000_000L) { unit = 1_000_000L; suffix = "M"; }
        else { unit = 1_000L; suffix = "K"; }
        double scaled = (double) value / unit;
        String formatted = scaled < 10
                ? String.format(Locale.US, "%.1f", scaled)
                : String.format(Locale.US, "%.0f", scaled);
        if (formatted.endsWith(".0")) formatted = formatted.substring(0, formatted.length() - 2);
        return formatted + suffix;
    }

    /** True when the shortened form hides digits, so the UI can add a "+" */
    public static boolean isRounded(long value) {
        if (value < 1000) return false;
        long unit = value >= 1_000_000_000L ? 1_000_000_000L
                : value >= 1_000_000L ? 1_000_000L : 1_000L;
        double scaled = (double) value / unit;
        if (scaled < 10) return value % (unit / 10) != 0;
        return value % unit != 0;
    }

    /** Bytes -> "25.4 MB" */
    public static String formatSize(long bytes) {
        if (bytes <= 0) return "";
        if (bytes >= 1_000_000_000L) {
            return String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000d);
        }
        if (bytes >= 1_000_000L) {
            return String.format(Locale.US, "%.1f MB", bytes / 1_000_000d);
        }
        return String.format(Locale.US, "%.0f KB", bytes / 1_000d);
    }

    /** ISO 8601 -> "June 20, 2024" */
    public static String formatDate(String isoDate) {
        if (isoDate == null || isoDate.length() < 10) return "";
        try {
            Date date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(isoDate.substring(0, 10));
            return new SimpleDateFormat("MMMM d, yyyy", Locale.US).format(date);
        } catch (ParseException e) {
            return "";
        }
    }
}
