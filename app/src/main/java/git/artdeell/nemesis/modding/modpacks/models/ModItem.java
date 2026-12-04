package git.artdeell.nemesis.modding.modpacks.models;

import androidx.annotation.NonNull;

public class ModItem extends ModSource {

    public String id;
    public String title;
    public String description;
    public String imageUrl;
    /* Optional metadata shown on the cards and on the detail screen */
    public String author;
    public long downloads;
    /** "Forge", "Fabric", … or null when unknown */
    public String loader;
    /** Number of mods in the modpack, 0 when unknown */
    public int modCount;
    /** Screenshot urls, may be null */
    public String[] gallery;
    /** One of the SearchFilters.CONTENT_* constants */
    public int contentType;

    public ModItem(int apiSource, boolean isModpack, String id, String title, String description, String imageUrl) {
        this.apiSource = apiSource;
        this.isModpack = isModpack;
        this.id = id;
        this.title = title;
        this.description = description;
        this.imageUrl = imageUrl;
    }

    @NonNull
    @Override
    public String toString() {
        return "ModItem{" +
                "id='" + id + '\'' +
                ", title='" + title + '\'' +
                ", description='" + description + '\'' +
                ", imageUrl='" + imageUrl + '\'' +
                ", apiSource=" + apiSource +
                ", isModpack=" + isModpack +
                '}';
    }

    public String getIconCacheTag() {
        return apiSource+"_"+id;
    }
}
