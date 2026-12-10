package git.artdeell.nemesis.modding.modpacks.models;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Search filters, passed to APIs
 */
public class SearchFilters {
    public static final int CONTENT_MODPACK = 0;
    public static final int CONTENT_MOD = 1;
    public static final int CONTENT_RESOURCEPACK = 2;
    public static final int CONTENT_SHADER = 3;
    public static final int CONTENT_WORLD = 4;

    public boolean isModpack;
    public String name;
    @Nullable public String mcVersion;
    /** "Forge", "Fabric", "Quilt", "NeoForge" or null for every loader */
    @Nullable public String loader;
    /** One of the CONTENT_* constants */
    public int contentType = CONTENT_MODPACK;
    /** Selected category keys, empty for every category */
    public final List<String> categories = new ArrayList<>();
    /** Keep results that do not support the selected game version */
    public boolean showIncompatible;
    /** True when browsing in Rust mode (Sunrise registry mods, no modpacks) */
    public boolean rustMode;
    /** One of the SORT_* constants: order of the results */
    public int sort = SORT_RELEVANCE;

    public static final int SORT_RELEVANCE = 0;
    public static final int SORT_DOWNLOADS = 1;
    public static final int SORT_FOLLOWS = 2;
    public static final int SORT_NEWEST = 3;
    public static final int SORT_UPDATED = 4;
    public static final int SORT_NAME = 5;

    /** @return a snapshot of these filters, safe to read from a search running in the background */
    public SearchFilters copy() {
        SearchFilters copy = new SearchFilters();
        copy.contentType = contentType;
        copy.isModpack = isModpack;
        copy.name = name;
        copy.mcVersion = mcVersion;
        copy.loader = loader;
        copy.showIncompatible = showIncompatible;
        copy.rustMode = rustMode;
        copy.sort = sort;
        copy.categories.addAll(categories);
        return copy;
    }

    public void setContentType(int contentType) {
        this.contentType = contentType;
        this.isModpack = contentType == CONTENT_MODPACK;
    }

    /** @return true when the content type is tied to a mod loader */
    public boolean usesLoader() {
        return contentType == CONTENT_MODPACK || contentType == CONTENT_MOD;
    }
}
