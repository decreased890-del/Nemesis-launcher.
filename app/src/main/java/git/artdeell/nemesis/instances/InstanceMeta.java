package git.artdeell.nemesis.instances;

import android.content.Context;

import androidx.annotation.NonNull;

import java.util.Locale;

import git.artdeell.nemesis.R;

/** Builds the "1.21.5 - Vanilla" subtitle shown on instance cards. */
public final class InstanceMeta {
    private InstanceMeta() {}

    @NonNull
    public static String describe(@NonNull Context context, DisplayInstance instance) {
        String id = instance.versionId == null ? "" : instance.versionId.trim();
        if (id.isEmpty()) return context.getString(R.string.ui_loader_unknown);
        if (Instance.VERSION_LATEST_RELEASE.equalsIgnoreCase(id)) {
            return context.getString(R.string.profiles_latest_release);
        }
        if (Instance.VERSION_LATEST_SNAPSHOT.equalsIgnoreCase(id)) {
            return context.getString(R.string.profiles_latest_snapshot);
        }

        String lower = id.toLowerCase(Locale.ROOT);
        int loader;
        String game;
        if (lower.contains("legacy-fabric") || lower.contains("legacy_fabric")) {
            loader = R.string.ui_loader_legacy_fabric;
            game = segment(id, -1);
        } else if (lower.contains("fabric")) {
            loader = R.string.ui_loader_fabric;
            game = segment(id, -1);
        } else if (lower.contains("quilt")) {
            loader = R.string.ui_loader_quilt;
            game = segment(id, -1);
        } else if (lower.startsWith("neoforge")) {
            loader = R.string.ui_loader_neoforge;
            game = id.substring("neoforge".length()).replaceFirst("^[-_]", "");
        } else if (lower.startsWith("forge")) {
            loader = R.string.ui_loader_forge;
            game = segment(id, 1);
        } else if (lower.contains("optifine")) {
            loader = R.string.ui_loader_optifine;
            game = segment(id, 0);
        } else if (lower.contains("bta") || lower.contains("babric")) {
            loader = R.string.ui_loader_bta;
            game = id;
        } else {
            loader = R.string.ui_loader_vanilla;
            game = id;
        }
        if (game.isEmpty()) game = id;
        return context.getString(R.string.ui_instance_meta, game, context.getString(loader));
    }

    /**
     * @param index segment index, or -1 for the last one
     * @return the requested '-' separated segment of the version id, or an empty string
     */
    private static String segment(String id, int index) {
        String[] parts = id.split("-");
        int position = index < 0 ? parts.length + index : index;
        if (position < 0 || position >= parts.length) return "";
        return parts[position];
    }
}
