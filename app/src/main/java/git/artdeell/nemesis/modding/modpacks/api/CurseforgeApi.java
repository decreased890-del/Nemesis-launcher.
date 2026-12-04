package git.artdeell.nemesis.modding.modpacks.api;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.kdt.mcgui.ProgressLayout;

import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.downloader.AcquireableTaskMetadata;
import git.artdeell.nemesis.downloader.Downloader;
import git.artdeell.nemesis.tasks.mojson.mirrors.DownloadMirror;
import git.artdeell.nemesis.modding.fabric.FabriclikeUtils;
import git.artdeell.nemesis.modding.forge.ForgelikeUtils;
import git.artdeell.nemesis.modding.modpacks.api.modloader.FabriclikeLoaderInstaller;
import git.artdeell.nemesis.modding.modpacks.api.modloader.ForgelikeLoaderInstaller;
import git.artdeell.nemesis.modding.modpacks.api.modloader.LoaderInstaller;
import git.artdeell.nemesis.modding.modpacks.models.Constants;
import git.artdeell.nemesis.modding.modpacks.models.ContentCategories;
import git.artdeell.nemesis.modding.modpacks.models.CurseManifest;
import git.artdeell.nemesis.modding.modpacks.models.ModDetail;
import git.artdeell.nemesis.modding.modpacks.models.ModItem;
import git.artdeell.nemesis.modding.modpacks.models.SearchFilters;
import git.artdeell.nemesis.modding.modpacks.models.SearchResult;
import git.artdeell.nemesis.utils.FileUtils;
import git.artdeell.nemesis.utils.GsonJsonUtils;
import git.artdeell.nemesis.utils.ZipUtils;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

public class CurseforgeApi implements ModpackApi{
    private static final Pattern sMcVersionPattern = Pattern.compile("([0-9]+)\\.([0-9]+)\\.?([0-9]+)?");
    private static final int ALGO_SHA_1 = 1;
    // Stolen from
    // https://github.com/AnzhiZhang/CurseForgeModpackDownloader/blob/6cb3f428459f0cc8f444d16e54aea4cd1186fd7b/utils/requester.py#L93
    private static final int CURSEFORGE_MC_GAME_ID = 432;
    private static final int CURSEFORGE_MODPACK_CLASS_ID = 4471;
    // https://api.curseforge.com/v1/categories?gameId=432 and search for "Mods" (case-sensitive)
    private static final int CURSEFORGE_MOD_CLASS_ID = 6;
    private static final int CURSEFORGE_RESOURCEPACK_CLASS_ID = 12;
    private static final int CURSEFORGE_WORLD_CLASS_ID = 17;
    private static final int CURSEFORGE_SHADER_CLASS_ID = 6552;
    /** Files read for a single project when it is not a modpack */
    private static final int CURSEFORGE_MAX_PAGES = 3;
    private static final int CURSEFORGE_SORT_RELEVANCY = 1;
    private static final int CURSEFORGE_SORT_TOTAL_DOWNLOADS = 6;
    private static final int CURSEFORGE_SORT_POPULARITY = 2;
    private static final int CURSEFORGE_SORT_RELEASED = 11;
    private static final int CURSEFORGE_SORT_UPDATED = 3;
    private static final int CURSEFORGE_SORT_NAME = 4;
    private static final int CURSEFORGE_PAGINATION_SIZE = 50;
    private static final int CURSEFORGE_PAGINATION_END_REACHED = -1;
    private static final int CURSEFORGE_PAGINATION_ERROR = -2;

    private final ApiHandler mApiHandler;
    private final Map<Integer, List<CurseforgeCategory>> mCategoryCache = new HashMap<>();
    public CurseforgeApi(String apiKey) {
        mApiHandler = new ApiHandler("https://api.curseforge.com/v1", apiKey);
    }

    private static class CurseforgeCategory {
        int id;
        String name;
        String slug;
    }

    private static int classIdFor(int contentType) {
        switch (contentType) {
            case SearchFilters.CONTENT_MOD: return CURSEFORGE_MOD_CLASS_ID;
            case SearchFilters.CONTENT_RESOURCEPACK: return CURSEFORGE_RESOURCEPACK_CLASS_ID;
            case SearchFilters.CONTENT_SHADER: return CURSEFORGE_SHADER_CLASS_ID;
            case SearchFilters.CONTENT_WORLD: return CURSEFORGE_WORLD_CLASS_ID;
            default: return CURSEFORGE_MODPACK_CLASS_ID;
        }
    }

    private static String normalize(String name) {
        return name == null ? "" : name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "");
    }

    /** The categories of a class, fetched once and kept for the lifetime of the api. */
    private List<CurseforgeCategory> getCategories(int classId) {
        List<CurseforgeCategory> cached = mCategoryCache.get(classId);
        if (cached != null) return cached;
        List<CurseforgeCategory> categories = new ArrayList<>();
        HashMap<String, Object> params = new HashMap<>();
        params.put("gameId", CURSEFORGE_MC_GAME_ID);
        params.put("classId", classId);
        JsonObject response = mApiHandler.get("categories", params, JsonObject.class);
        JsonArray data = response == null ? null : response.getAsJsonArray("data");
        if (data != null) {
            for (int i = 0; i < data.size(); i++) {
                JsonObject element = data.get(i).getAsJsonObject();
                CurseforgeCategory category = new CurseforgeCategory();
                category.id = element.get("id").getAsInt();
                category.name = element.get("name").getAsString();
                JsonElement slug = element.get("slug");
                category.slug = slug == null || slug.isJsonNull() ? null : slug.getAsString();
                categories.add(category);
            }
        }
        mCategoryCache.put(classId, categories);
        return categories;
    }

    /** @return the id of the first selected category known to CurseForge, or null */
    private Integer findCategoryId(SearchFilters searchFilters) {
        if (searchFilters.categories.isEmpty()) return null;
        List<CurseforgeCategory> categories = getCategories(classIdFor(searchFilters.contentType));
        for (String key : searchFilters.categories) {
            String curseforgeName = ContentCategories.curseforgeName(searchFilters.contentType, key);
            if (curseforgeName == null) continue;
            String wanted = normalize(curseforgeName);
            for (CurseforgeCategory category : categories) {
                if (wanted.equals(normalize(category.name)) || wanted.equals(normalize(category.slug))) {
                    return category.id;
                }
            }
        }
        return null;
    }

    /** @return the CurseForge sort field for a {@link SearchFilters#SORT_*} constant */
    private static int curseforgeSortField(int sort) {
        switch (sort) {
            case SearchFilters.SORT_DOWNLOADS: return CURSEFORGE_SORT_TOTAL_DOWNLOADS;
            case SearchFilters.SORT_FOLLOWS: return CURSEFORGE_SORT_POPULARITY;
            case SearchFilters.SORT_NEWEST: return CURSEFORGE_SORT_RELEASED;
            case SearchFilters.SORT_UPDATED: return CURSEFORGE_SORT_UPDATED;
            case SearchFilters.SORT_NAME: return CURSEFORGE_SORT_NAME;
            case SearchFilters.SORT_RELEVANCE:
            default: return CURSEFORGE_SORT_RELEVANCY;
        }
    }

    @Override
    public SearchResult searchMod(SearchFilters searchFilters, SearchResult previousPageResult) {
        CurseforgeSearchResult curseforgeSearchResult = (CurseforgeSearchResult) previousPageResult;

        HashMap<String, Object> params = new HashMap<>();
        params.put("gameId", CURSEFORGE_MC_GAME_ID);
        params.put("classId", classIdFor(searchFilters.contentType));
        params.put("searchFilter", searchFilters.name);
        params.put("sortField", curseforgeSortField(searchFilters.sort));
        params.put("sortOrder", searchFilters.sort == SearchFilters.SORT_NAME ? "asc" : "desc");
        if(searchFilters.mcVersion != null && !searchFilters.mcVersion.isEmpty() && !searchFilters.showIncompatible)
            params.put("gameVersion", searchFilters.mcVersion);
        Integer categoryId = findCategoryId(searchFilters);
        if(categoryId != null) params.put("categoryId", categoryId);
        if(searchFilters.usesLoader() && searchFilters.loader != null && !searchFilters.loader.isEmpty()) {
            Integer modLoaderType = getModLoaderType(searchFilters.loader);
            if(modLoaderType != null) params.put("modLoaderType", modLoaderType);
        }
        if(previousPageResult != null)
            params.put("index", curseforgeSearchResult.previousOffset);

        JsonObject response = mApiHandler.get("mods/search", params, JsonObject.class);
        if(response == null) return null;
        JsonArray dataArray = response.getAsJsonArray("data");
        if(dataArray == null) return null;
        JsonObject paginationInfo = response.getAsJsonObject("pagination");
        ArrayList<ModItem> modItemList = new ArrayList<>(dataArray.size());
        for(int i = 0; i < dataArray.size(); i++) {
            JsonObject dataElement = dataArray.get(i).getAsJsonObject();
            JsonElement allowModDistribution = dataElement.get("allowModDistribution");
            // Gson automatically casts null to false, which leans to issues
            // So, only check the distribution flag if it is present and non-null
            if(allowModDistribution != null && !allowModDistribution.isJsonNull()
                    && !allowModDistribution.getAsBoolean()) {
                Log.i("CurseforgeApi", "Skipping modpack "+dataElement.get("name").getAsString() + " because curseforge sucks");
                continue;
            }
            JsonObject logo = dataElement.getAsJsonObject("logo");
            JsonElement thumbnailUrl = logo == null ? null : logo.get("thumbnailUrl");
            ModItem modItem = new ModItem(Constants.SOURCE_CURSEFORGE,
                    searchFilters.isModpack,
                    dataElement.get("id").getAsString(),
                    dataElement.get("name").getAsString(),
                    dataElement.get("summary").getAsString(),
                    thumbnailUrl == null || thumbnailUrl.isJsonNull() ? null : thumbnailUrl.getAsString());
            modItem.contentType = searchFilters.contentType;
            JsonArray authors = dataElement.getAsJsonArray("authors");
            if (authors != null && authors.size() != 0) {
                JsonElement authorName = authors.get(0).getAsJsonObject().get("name");
                if (authorName != null && !authorName.isJsonNull()) modItem.author = authorName.getAsString();
            }
            JsonElement downloadCount = dataElement.get("downloadCount");
            if (downloadCount != null && !downloadCount.isJsonNull()) modItem.downloads = downloadCount.getAsLong();
            if (searchFilters.usesLoader()) modItem.loader = findLoader(dataElement);
            JsonArray screenshots = dataElement.getAsJsonArray("screenshots");
            if (screenshots != null && screenshots.size() != 0) {
                String[] urls = new String[screenshots.size()];
                for (int s = 0; s < screenshots.size(); s++) {
                    JsonElement thumbnail = screenshots.get(s).getAsJsonObject().get("thumbnailUrl");
                    urls[s] = thumbnail == null || thumbnail.isJsonNull() ? null : thumbnail.getAsString();
                }
                modItem.gallery = urls;
            }
            modItemList.add(modItem);
        }
        if(curseforgeSearchResult == null) curseforgeSearchResult = new CurseforgeSearchResult();
        curseforgeSearchResult.results = modItemList.toArray(new ModItem[0]);
        curseforgeSearchResult.totalResultCount = paginationInfo.get("totalCount").getAsInt();
        curseforgeSearchResult.previousOffset += dataArray.size();
        return curseforgeSearchResult;

    }

    @Override
    public ModDetail getModDetails(ModItem item) {
        ArrayList<JsonObject> allModDetails = new ArrayList<>();
        int index = 0;
        int pages = 0;
        while(index != CURSEFORGE_PAGINATION_END_REACHED &&
                index != CURSEFORGE_PAGINATION_ERROR &&
                (item.isModpack || pages++ < CURSEFORGE_MAX_PAGES)) {
            index = getPaginatedDetails(allModDetails, index, item.id);
        }
        // A page that failed to load after the first one only costs a few old versions
        if(index == CURSEFORGE_PAGINATION_ERROR && allModDetails.isEmpty()) return null;
        int length = allModDetails.size();
        String[] versionNames = new String[length];
        String[] mcVersionNames = new String[length];
        String[] versionUrls = new String[length];
        String[] hashes = new String[length];
        String[] fileNames = new String[length];
        String[] dates = new String[length];
        String[] types = new String[length];
        long[] sizes = new long[length];
        long[] versionDownloads = new long[length];
        for(int i = 0; i < allModDetails.size(); i++) {
            JsonObject modDetail = allModDetails.get(i);
            JsonElement displayName = modDetail.get("displayName");
            versionNames[i] = displayName == null || displayName.isJsonNull() ? item.title : displayName.getAsString();

            JsonElement fileName = modDetail.get("fileName");
            fileNames[i] = fileName == null || fileName.isJsonNull() ? null : fileName.getAsString();

            JsonElement downloadUrl = modDetail.get("downloadUrl");
            if (downloadUrl == null || downloadUrl.isJsonNull() || downloadUrl.getAsString().isEmpty()) {
                // Projects that opted out of the official download endpoint are still on the CDN
                long fileId = modDetail.get("id").getAsLong();
                versionUrls[i] = String.format("https://edge.forgecdn.net/files/%s/%s/%s", fileId / 1000, fileId % 1000, fileNames[i]);
            } else {
                versionUrls[i] = downloadUrl.getAsString();
            }

            mcVersionNames[i] = "";
            JsonArray gameVersions = modDetail.getAsJsonArray("gameVersions");
            if (gameVersions != null) {
                for(JsonElement jsonElement : gameVersions) {
                    String gameVersion = jsonElement.getAsString();
                    if(!sMcVersionPattern.matcher(gameVersion).matches()) {
                        continue;
                    }
                    mcVersionNames[i] = gameVersion;
                    break;
                }
            }

            hashes[i] = getSha1FromModData(modDetail);

            JsonElement fileDate = modDetail.get("fileDate");
            if (fileDate != null && !fileDate.isJsonNull()) dates[i] = fileDate.getAsString();
            JsonElement releaseType = modDetail.get("releaseType");
            if (releaseType != null && !releaseType.isJsonNull()) {
                switch (releaseType.getAsInt()) {
                    case 1: types[i] = "release"; break;
                    case 2: types[i] = "beta"; break;
                    case 3: types[i] = "alpha"; break;
                    default: break;
                }
            }
            JsonElement fileLength = modDetail.get("fileLength");
            if (fileLength != null && !fileLength.isJsonNull()) sizes[i] = fileLength.getAsLong();
            JsonElement downloadCount = modDetail.get("downloadCount");
            if (downloadCount != null && !downloadCount.isJsonNull()) versionDownloads[i] = downloadCount.getAsLong();
        }
        ModDetail detail = new ModDetail(item, versionNames, mcVersionNames, versionUrls, hashes);
        detail.versionDates = dates;
        detail.versionTypes = types;
        detail.versionSizes = sizes;
        detail.versionDownloads = versionDownloads;
        detail.versionFileNames = fileNames;
        if (sizes.length != 0) detail.size = sizes[0];
        return detail;
    }

    /** @return the CurseForge modLoaderType id of a loader name, or null */
    private static Integer getModLoaderType(String loader) {
        switch (loader) {
            case "Forge": return 1;
            case "Fabric": return 4;
            case "Quilt": return 5;
            case "NeoForge": return 6;
            default: return null;
        }
    }

    /** @return the mod loader of the newest file, or null */
    private static String findLoader(JsonObject dataElement) {
        JsonArray latestFiles = dataElement.getAsJsonArray("latestFiles");
        if (latestFiles != null) {
            for (int i = 0; i < latestFiles.size(); i++) {
                JsonElement modLoader = latestFiles.get(i).getAsJsonObject().get("modLoader");
                if (modLoader == null || modLoader.isJsonNull()) continue;
                switch (modLoader.getAsInt()) {
                    case 1: return "Forge";
                    case 3: return "LiteLoader";
                    case 4: return "Fabric";
                    case 5: return "Quilt";
                    case 6: return "NeoForge";
                    default: break;
                }
            }
        }
        JsonArray categories = dataElement.getAsJsonArray("categories");
        if (categories == null) return null;
        for (int i = 0; i < categories.size(); i++) {
            JsonElement name = categories.get(i).getAsJsonObject().get("name");
            if (name == null || name.isJsonNull()) continue;
            switch (name.getAsString().toLowerCase(java.util.Locale.ROOT)) {
                case "forge": return "Forge";
                case "fabric": return "Fabric";
                case "quilt": return "Quilt";
                case "neoforge": return "NeoForge";
                default: break;
            }
        }
        return null;
    }

    @Override
    public LoaderInstaller installModpack(ModDetail modDetail, int selectedVersion) throws IOException{
        //TODO considering only modpacks for now
        return ModpackInstaller.downloadModpack(modDetail, selectedVersion, this::installCurseforgeZip);
    }

    public LoaderInstaller installLocalModpack(String modpackName, File modpackFile, String icon) throws IOException {
        return ModpackInstaller.installModpack(modpackName, modpackName, modpackFile, icon, this::installCurseforgeZip);
    }

    private int getPaginatedDetails(ArrayList<JsonObject> objectList, int index, String modId) {
        HashMap<String, Object> params = new HashMap<>();
        params.put("index", index);
        params.put("pageSize", CURSEFORGE_PAGINATION_SIZE);

        JsonObject response = mApiHandler.get("mods/"+modId+"/files", params, JsonObject.class);
        JsonArray data = GsonJsonUtils.getJsonArraySafe(response, "data");
        Log.i("CurseforgeApi", "data...");
        if(data == null) return CURSEFORGE_PAGINATION_ERROR;
        Log.i("CurseforgeApi", "filtering...");
        for(int i = 0; i < data.size(); i++) {
            JsonObject fileInfo = data.get(i).getAsJsonObject();
            if(fileInfo.get("isServerPack").getAsBoolean()) continue;
            objectList.add(fileInfo);
        }
        Log.i("CurseforgeApi", "pag_end");
        if(data.size() < CURSEFORGE_PAGINATION_SIZE) {
            return CURSEFORGE_PAGINATION_END_REACHED; // we read the remainder! yay!
        }
        return index + data.size();
    }

    private LoaderInstaller installCurseforgeZip(File zipFile, File instanceDestination) throws IOException {
        try (ZipFile modpackZipFile = new ZipFile(zipFile)){
            CurseManifest curseManifest = Tools.GLOBAL_GSON.fromJson(
                    Tools.read(ZipUtils.getEntryStream(modpackZipFile, "manifest.json")),
                    CurseManifest.class);
            if(!verifyManifest(curseManifest)) {
                Log.i("CurseforgeApi","manifest verification failed");
                return null;
            }
            try {
                new CurseDownloader().start(curseManifest, instanceDestination);
            }catch (InterruptedException e) {
                throw new git.artdeell.nemesis.downloader.DownloadCancelledException();
            }
            String overridesDir = "overrides";
            if(curseManifest.overrides != null) overridesDir = curseManifest.overrides;
            ZipUtils.zipExtract(modpackZipFile, overridesDir, instanceDestination);
            return createInfo(curseManifest.minecraft);
        }
    }

    private LoaderInstaller createInfo(CurseManifest.CurseMinecraft minecraft) {
        CurseManifest.CurseModLoader primaryModLoader = null;
        for(CurseManifest.CurseModLoader modLoader : minecraft.modLoaders) {
            if(modLoader.primary) {
                primaryModLoader = modLoader;
                break;
            }
        }
        if(primaryModLoader == null) primaryModLoader = minecraft.modLoaders[0];
        String modLoaderId = primaryModLoader.id;
        int dashIndex = modLoaderId.indexOf('-');
        String modLoaderName = modLoaderId.substring(0, dashIndex);
        String modLoaderVersion = modLoaderId.substring(dashIndex+1);
        Log.i("CurseforgeApi", modLoaderId + " " + modLoaderName + " "+modLoaderVersion);
        LoaderInstaller loaderInstaller;
        switch (modLoaderName) {
            case "forge":
                return new ForgelikeLoaderInstaller(ForgelikeUtils.FORGE_UTILS, minecraft.version, modLoaderVersion);
            case "fabric":
                return new FabriclikeLoaderInstaller(FabriclikeUtils.FABRIC_UTILS, minecraft.version, modLoaderVersion);
            case "neoforge":
                return new ForgelikeLoaderInstaller(ForgelikeUtils.NEOFORGE_UTILS, minecraft.version, modLoaderVersion);
            default:
                return null;
            //TODO: Quilt is also Forge? How does that work?
        }
    }

    private String getDownloadUrl(JsonObject fileMetadata) throws IOException {
        if(fileMetadata.get("modId").isJsonNull() || fileMetadata.get("id").isJsonNull()) throw new IOException("Bad metadata schema!");
        long projectID = fileMetadata.get("modId").getAsLong();
        long fileID = fileMetadata.get("id").getAsLong();

        // First try the official api endpoint
        JsonObject response = mApiHandler.get("mods/"+projectID+"/files/"+fileID+"/download-url", JsonObject.class);
        if (response != null && !response.get("data").isJsonNull())
            return response.get("data").getAsString();

        // Otherwise, fallback to building an edge link
        return String.format("https://edge.forgecdn.net/files/%s/%s/%s", fileID/1000, fileID % 1000, fileMetadata.get("fileName").getAsString());
    }

    private void checkRequiredFileFields(JsonObject fileMetadata) throws IOException {
        if(fileMetadata == null || fileMetadata.isJsonNull()) throw new IOException("File metadata is null!");
        boolean hasProjectId = fileMetadata.has("modId");
        boolean hasFileId = fileMetadata.has("id");
        boolean hasLength = fileMetadata.has("fileLength");
        if(!hasProjectId || !hasFileId || !hasLength) {
            StringBuilder builder = new StringBuilder().append("File metadata is mising the following fields:");
            if(!hasProjectId) builder.append(" modId");
            if(!hasFileId) builder.append(" id");
            if(!hasLength) builder.append(" fileLength");
            throw new IOException(builder.toString());
        }
    }

    private @Nullable JsonObject getFile(long projectID, long fileID) {
        JsonObject response = mApiHandler.get("mods/"+projectID+"/files/"+fileID, JsonObject.class);
        return GsonJsonUtils.getJsonObjectSafe(response, "data");
    }

    private String getSha1FromModData(@NonNull JsonObject object) {
        JsonArray hashes = GsonJsonUtils.getJsonArraySafe(object, "hashes");
        if(hashes == null) return null;
        for (JsonElement jsonElement : hashes) {
            // The sha1 = 1; md5 = 2;
            JsonObject jsonObject = GsonJsonUtils.getJsonObjectSafe(jsonElement);
            if(GsonJsonUtils.getIntSafe(
                    jsonObject,
                    "algo",
                    -1) == ALGO_SHA_1) {
                return GsonJsonUtils.getStringSafe(jsonObject, "value");
            }
        }
        return null;
    }

    private boolean verifyManifest(CurseManifest manifest) {
        if(!"minecraftModpack".equals(manifest.manifestType)) return false;
        if(manifest.manifestVersion != 1) return false;
        if(manifest.minecraft == null) return false;
        if(manifest.minecraft.version == null) return false;
        if(manifest.minecraft.modLoaders == null) return false;
        return manifest.minecraft.modLoaders.length >= 1;
    }

    static class CurseforgeSearchResult extends SearchResult {
        int previousOffset;
    }

    class CurseDownloader extends Downloader {

        public CurseDownloader() {
            super(ProgressLayout.INSTALL_MODPACK);
        }

        public void start(CurseManifest curseManifest, File instanceDestination) throws IOException, InterruptedException {
            ArrayList<AcquireableTaskMetadata> taskMetadatas = new ArrayList<>(curseManifest.files.length);
            for(final CurseManifest.CurseFile file : curseManifest.files) {
                taskMetadatas.add(new CurseTaskMetadata(file, instanceDestination));
            }
            runDownloads(taskMetadatas);
        }
    }

    class CurseTaskMetadata extends AcquireableTaskMetadata {
        private final CurseManifest.CurseFile mFile;
        private final File mInstanceDestination;

        public CurseTaskMetadata(CurseManifest.CurseFile mFile, File mInstanceDestination) {
            super(DownloadMirror.DOWNLOAD_CLASS_METADATA);
            this.mFile = mFile;
            this.mInstanceDestination = mInstanceDestination;
        }

        @Override
        public void acquireMetadata() throws IOException {
            JsonObject fileMetadata = getFile(mFile.projectID, mFile.fileID);
            checkRequiredFileFields(fileMetadata);
            String url = getDownloadUrl(fileMetadata);
            this.url = new URL(url);
            this.path = new File(mInstanceDestination, "mods/"+ URLDecoder.decode(FileUtils.getFileName(url),"UTF-8"));
            FileUtils.ensureParentDirectorySilently(this.path);
            this.sha1Hash = getSha1FromModData(fileMetadata);
            this.size = fileMetadata.get("fileLength").getAsLong();
        }
    }
}
