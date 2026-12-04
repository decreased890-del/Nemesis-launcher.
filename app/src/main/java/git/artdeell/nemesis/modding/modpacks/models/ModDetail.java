package git.artdeell.nemesis.modding.modpacks.models;


import androidx.annotation.NonNull;

import java.util.Arrays;

public class ModDetail extends ModItem {
    /* A cheap way to map from the front facing name to the underlying id */
    public String[] versionNames;
    public String [] mcVersionNames;
    public String[] versionUrls;
    /** File names of the downloads, null when unknown */
    public String[] versionFileNames;
    /* SHA 1 hashes, null if a hash is unavailable */
    public String[] versionHashes;
    /* Per version metadata shown on the versions screen */
    public String[] versionDates;
    /** "release", "beta" or "alpha" */
    public String[] versionTypes;
    public long[] versionSizes;
    public long[] versionDownloads;
    /** Size of the newest version in bytes, 0 when unknown */
    public long size;
    public ModDetail(ModItem item, String[] versionNames, String[] mcVersionNames, String[] versionUrls, String[] hashes) {
        super(item.apiSource, item.isModpack, item.id, item.title, item.description, item.imageUrl);
        this.versionNames = versionNames;
        this.mcVersionNames = mcVersionNames;
        this.versionUrls = versionUrls;
        this.versionHashes = hashes;
        this.contentType = item.contentType;

        // Add the mc version to the version model
        for (int i=0; i<versionNames.length; i++){
            if (versionNames[i] == null || mcVersionNames[i] == null || mcVersionNames[i].isEmpty()) continue;
            if (!versionNames[i].contains(mcVersionNames[i]))
                versionNames[i] += " - " + mcVersionNames[i];
        }
    }

    @NonNull
    @Override
    public String toString() {
        return "ModDetail{" +
                "versionNames=" + Arrays.toString(versionNames) +
                ", mcVersionNames=" + Arrays.toString(mcVersionNames) +
                ", versionIds=" + Arrays.toString(versionUrls) +
                ", id='" + id + '\'' +
                ", title='" + title + '\'' +
                ", description='" + description + '\'' +
                ", imageUrl='" + imageUrl + '\'' +
                ", apiSource=" + apiSource +
                ", isModpack=" + isModpack +
                '}';
    }
}
