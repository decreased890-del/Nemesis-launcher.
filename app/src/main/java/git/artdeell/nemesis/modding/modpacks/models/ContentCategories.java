package git.artdeell.nemesis.modding.modpacks.models;

import git.artdeell.nemesis.R;

/**
 * Categories offered by the filter dialog for every kind of content.
 * A category is identified by its Modrinth slug when Modrinth has one; CurseForge is queried by
 * name (or slug), so a category it does not know is simply ignored there.
 * Both APIs validate the categories at runtime, so an unknown entry never breaks a search.
 */
public class ContentCategories {
    public static class Category {
        public final int label;
        /** Modrinth category slug, null when Modrinth has no such category */
        public final String modrinth;
        /** CurseForge category name, null when CurseForge has no such category */
        public final String curseforge;

        Category(int label, String modrinth, String curseforge) {
            this.label = label;
            this.modrinth = modrinth;
            this.curseforge = curseforge;
        }

        /** The key stored in {@link SearchFilters#categories} */
        public String key() {
            return modrinth != null ? modrinth : curseforge;
        }
    }

    private static Category c(int label, String modrinth, String curseforge) {
        return new Category(label, modrinth, curseforge);
    }

    private static final Category[] MODPACK = {
            c(R.string.ui_category_adventure, "adventure", "Adventure"),
            c(R.string.ui_category_challenge, "challenge", "Challenge"),
            c(R.string.ui_category_combat, "combat", "Combat"),
            c(R.string.ui_category_optimization, "optimization", "Optimization"),
            c(R.string.ui_category_quests, "quests", "Quests"),
            c(R.string.ui_category_technology, "technology", "Technology"),
    };

    private static final Category[] MOD = {
            c(R.string.ui_category_adventure, "adventure", "Adventure"),
            c(R.string.ui_category_combat, "combat", "Combat"),
            c(R.string.ui_category_decoration, "decoration", "Decoration"),
            c(R.string.ui_category_magic, "magic", "Magic"),
            c(R.string.ui_category_optimization, "optimization", "Optimization"),
            c(R.string.ui_category_utility, "utility", "Utility"),
    };

    private static final Category[] RESOURCEPACK = {
            c(R.string.ui_category_16x, "16x", "16x"),
            c(R.string.ui_category_32x, "32x", "32x"),
            c(R.string.ui_category_64x, "64x", "64x"),
            c(R.string.ui_category_128x, "128x", "128x"),
            c(R.string.ui_category_256x, "256x", "256x"),
            c(R.string.ui_category_themed, "themed", "Themed"),
    };

    private static final Category[] SHADER = {
            c(R.string.ui_category_vanilla, "vanilla", "Vanilla"),
            c(R.string.ui_category_bloom, "bloom", "Bloom"),
            c(R.string.ui_category_cartoon, "cartoon", "Cartoon"),
            c(R.string.ui_category_realism, "realism", "Realistic"),
            c(R.string.ui_category_shadows, "shadows", "Shadows"),
            c(R.string.ui_category_sky, "sky", "Sky"),
    };

    private static final Category[] WORLD = {
            c(R.string.ui_category_adventure, null, "Adventure"),
            c(R.string.ui_category_survival, null, "Survival"),
            c(R.string.ui_category_parkour, null, "Parkour"),
            c(R.string.ui_category_puzzle, null, "Puzzle"),
            c(R.string.ui_category_pvp, null, "PvP"),
            c(R.string.ui_category_hardcore, null, "Hardcore"),
    };

    public static Category[] forType(int contentType) {
        switch (contentType) {
            case SearchFilters.CONTENT_MOD: return MOD;
            case SearchFilters.CONTENT_RESOURCEPACK: return RESOURCEPACK;
            case SearchFilters.CONTENT_SHADER: return SHADER;
            case SearchFilters.CONTENT_WORLD: return WORLD;
            default: return MODPACK;
        }
    }

    /** @return the CurseForge name of a category key, or null when CurseForge has no such category */
    public static String curseforgeName(int contentType, String key) {
        for (Category category : forType(contentType)) {
            if (key.equals(category.modrinth) || key.equals(category.curseforge)) return category.curseforge;
        }
        return null;
    }
}
