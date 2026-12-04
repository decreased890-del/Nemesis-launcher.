package git.artdeell.nemesis.modding.modpacks.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.kdt.mcgui.ProgressLayout;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.downloader.Downloader;
import git.artdeell.nemesis.downloader.TaskMetadata;
import git.artdeell.nemesis.tasks.mojson.mirrors.DownloadMirror;
import git.artdeell.nemesis.modding.fabric.FabriclikeUtils;
import git.artdeell.nemesis.modding.forge.ForgelikeUtils;
import git.artdeell.nemesis.modding.lwjgl3ify.Lwjgl3ifyUtils;
import git.artdeell.nemesis.modding.modpacks.api.modloader.FabriclikeLoaderInstaller;
import git.artdeell.nemesis.modding.modpacks.api.modloader.ForgelikeLoaderInstaller;
import git.artdeell.nemesis.modding.modpacks.api.modloader.LoaderInstaller;
import git.artdeell.nemesis.modding.modpacks.api.modloader.Lwjgl3ifyLoaderInstaller;
import git.artdeell.nemesis.modding.modpacks.models.Constants;
import git.artdeell.nemesis.modding.modpacks.models.ModDetail;
import git.artdeell.nemesis.modding.modpacks.models.ModItem;
import git.artdeell.nemesis.modding.modpacks.models.ModrinthIndex;
import git.artdeell.nemesis.modding.modpacks.models.SearchFilters;
import git.artdeell.nemesis.modding.modpacks.models.SearchResult;
import git.artdeell.nemesis.utils.FileUtils;
import git.artdeell.nemesis.utils.ZipUtils;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;

public class ModrinthApi implements ModpackApi{
    private final ApiHandler mApiHandler;
    /** Category slugs known for a project type, null when the category list could not be fetched */
    private final Map<String, Set<String>> mCategoryCache = new HashMap<>();
    public ModrinthApi(){
        mApiHandler = new ApiHandler("https://api.modrinth.com/v2");
    }

    /** @return the Modrinth search index (sort mode) for a {@link SearchFilters#SORT_*} constant */
    private static String modrinthSortIndex(int sort) {
        switch (sort) {
            case SearchFilters.SORT_DOWNLOADS: return "downloads";
            case SearchFilters.SORT_FOLLOWS: return "follows";
            case SearchFilters.SORT_NEWEST: return "newest";
            case SearchFilters.SORT_UPDATED: return "updated";
            case SearchFilters.SORT_RELEVANCE:
            default: return "relevance";
        }
    }

    /**
     * @return the category slugs Modrinth knows for a project type, or null when they are unknown
     * (the category list is fetched once; a failure is not retried)
     */
    private Set<String> getKnownCategories(String projectType) {
        if (mCategoryCache.containsKey(projectType)) return mCategoryCache.get(projectType);
        Set<String> slugs = null;
        JsonArray response = mApiHandler.get("tag/category", JsonArray.class);
        if (response != null) {
            slugs = new HashSet<>();
            for (int i = 0; i < response.size(); i++) {
                JsonElement element = response.get(i);
                if (!element.isJsonObject()) continue;
                JsonObject category = element.getAsJsonObject();
                if (projectType.equals(getString(category, "project_type"))) {
                    String slug = getString(category, "slug");
                    if (slug != null) slugs.add(slug);
                }
            }
        }
        mCategoryCache.put(projectType, slugs);
        return slugs;
    }

    @Override
    public SearchResult searchMod(SearchFilters searchFilters, SearchResult previousPageResult) {
        ModrinthSearchResult modrinthSearchResult = (ModrinthSearchResult) previousPageResult;

        String projectType = projectTypeFor(searchFilters.contentType);
        if (projectType == null) {
            // Modrinth does not host worlds
            ModrinthSearchResult emptyResult = new ModrinthSearchResult();
            emptyResult.results = new ModItem[0];
            emptyResult.totalResultCount = 0;
            return emptyResult;
        }
        boolean usesLoader = searchFilters.usesLoader();

        // Fixes an issue where the offset being equal or greater than total_hits is ignored
        if (modrinthSearchResult != null && modrinthSearchResult.previousOffset >= modrinthSearchResult.totalResultCount) {
            ModrinthSearchResult emptyResult = new ModrinthSearchResult();
            emptyResult.results = new ModItem[0];
            emptyResult.totalResultCount = modrinthSearchResult.totalResultCount;
            emptyResult.previousOffset = modrinthSearchResult.previousOffset;
            return emptyResult;
        }


        // Build the facets filters
        HashMap<String, Object> params = new HashMap<>();
        StringBuilder facetString = new StringBuilder();
        facetString.append("[");
        facetString.append(String.format("[\"project_type:%s\"]", projectType));
        if(searchFilters.mcVersion != null && !searchFilters.mcVersion.isEmpty() && !searchFilters.showIncompatible)
            facetString.append(String.format(",[\"versions:%s\"]", searchFilters.mcVersion));
        if(usesLoader && searchFilters.loader != null && !searchFilters.loader.isEmpty())
            facetString.append(String.format(",[\"categories:%s\"]", searchFilters.loader.toLowerCase(java.util.Locale.ROOT)));
        if(!searchFilters.categories.isEmpty()) {
            // Categories are alternatives to each other. Only the ones Modrinth knows are sent,
            // an unknown slug would make the whole search return nothing.
            Set<String> known = getKnownCategories(projectType);
            StringBuilder categoryFacet = new StringBuilder();
            for (String category : searchFilters.categories) {
                if (known != null && !known.contains(category)) continue;
                if (categoryFacet.length() != 0) categoryFacet.append(',');
                categoryFacet.append(String.format("\"categories:%s\"", category));
            }
            if (categoryFacet.length() != 0) {
                facetString.append(",[").append(categoryFacet).append(']');
            }
        }
        facetString.append("]");
        params.put("facets", facetString.toString());
        params.put("query", searchFilters.name);
        params.put("limit", 50);
        params.put("index", modrinthSortIndex(searchFilters.sort));
        if(modrinthSearchResult != null)
            params.put("offset", modrinthSearchResult.previousOffset);

        JsonObject response = mApiHandler.get("search", params, JsonObject.class);
        if(response == null) return null;
        JsonArray responseHits = response.getAsJsonArray("hits");
        if(responseHits == null) return null;

        ModItem[] items = new ModItem[responseHits.size()];
        for(int i=0; i<responseHits.size(); ++i){
            JsonObject hit = responseHits.get(i).getAsJsonObject();
            items[i] = new ModItem(
                    Constants.SOURCE_MODRINTH,
                    searchFilters.isModpack,
                    hit.get("project_id").getAsString(),
                    getString(hit, "title"),
                    getString(hit, "description"),
                    getString(hit, "icon_url")
            );
            items[i].contentType = searchFilters.contentType;
            items[i].author = getString(hit, "author");
            JsonElement downloads = hit.get("downloads");
            if (downloads != null && !downloads.isJsonNull()) items[i].downloads = downloads.getAsLong();
            if (usesLoader) items[i].loader = findLoader(hit.getAsJsonArray("categories"));
            JsonArray gallery = hit.getAsJsonArray("gallery");
            if (gallery != null && gallery.size() != 0) {
                String[] urls = new String[gallery.size()];
                for (int g = 0; g < gallery.size(); g++) {
                    urls[g] = gallery.get(g).isJsonObject()
                            ? gallery.get(g).getAsJsonObject().get("url").getAsString()
                            : gallery.get(g).getAsString();
                }
                items[i].gallery = urls;
            }
        }
        if(modrinthSearchResult == null) modrinthSearchResult = new ModrinthSearchResult();
        modrinthSearchResult.previousOffset += responseHits.size();
        modrinthSearchResult.results = items;
        modrinthSearchResult.totalResultCount = response.get("total_hits").getAsInt();
        return modrinthSearchResult;
    }

    @Override
    public ModDetail getModDetails(ModItem item) {

        JsonArray response = mApiHandler.get(String.format("project/%s/version", item.id), JsonArray.class);
        if(response == null) return null;
        String[] names = new String[response.size()];
        String[] mcNames = new String[response.size()];
        String[] urls = new String[response.size()];
        String[] hashes = new String[response.size()];
        String[] fileNames = new String[response.size()];
        String[] dates = new String[response.size()];
        String[] types = new String[response.size()];
        long[] sizes = new long[response.size()];
        long[] versionDownloads = new long[response.size()];

        for (int i=0; i<response.size(); ++i) {
            JsonObject version = response.get(i).getAsJsonObject();
            names[i] = getString(version, "name");
            JsonArray gameVersions = version.getAsJsonArray("game_versions");
            mcNames[i] = gameVersions != null && gameVersions.size() != 0 ? gameVersions.get(0).getAsString() : "";
            JsonArray files = version.getAsJsonArray("files");
            if (files == null || files.size() == 0) continue;
            JsonObject primaryFile = files.get(0).getAsJsonObject();
            for (int f = 0; f < files.size(); f++) {
                JsonObject candidate = files.get(f).getAsJsonObject();
                JsonElement primary = candidate.get("primary");
                if (primary != null && !primary.isJsonNull() && primary.getAsBoolean()) {
                    primaryFile = candidate;
                    break;
                }
            }
            urls[i] = getString(primaryFile, "url");
            fileNames[i] = getString(primaryFile, "filename");
            JsonElement datePublished = version.get("date_published");
            if (datePublished != null && !datePublished.isJsonNull()) dates[i] = datePublished.getAsString();
            JsonElement versionType = version.get("version_type");
            if (versionType != null && !versionType.isJsonNull()) types[i] = versionType.getAsString();
            JsonElement fileSize = primaryFile.get("size");
            if (fileSize != null && !fileSize.isJsonNull()) sizes[i] = fileSize.getAsLong();
            JsonElement downloads = version.get("downloads");
            if (downloads != null && !downloads.isJsonNull()) versionDownloads[i] = downloads.getAsLong();
            // Assume there may not be hashes, in case the API changes
            JsonElement hashesElement = primaryFile.get("hashes");
            if (hashesElement == null || !hashesElement.isJsonObject()) continue;
            JsonObject hashesMap = hashesElement.getAsJsonObject();
            JsonElement sha1 = hashesMap.get("sha1");
            if (sha1 == null || sha1.isJsonNull()) continue;
            hashes[i] = sha1.getAsString();
        }

        ModDetail detail = new ModDetail(item, names, mcNames, urls, hashes);
        detail.versionDates = dates;
        detail.versionTypes = types;
        detail.versionSizes = sizes;
        detail.versionDownloads = versionDownloads;
        detail.versionFileNames = fileNames;
        if (sizes.length != 0) detail.size = sizes[0];
        return detail;
    }

    /** @return the Modrinth project type of a content type, or null when Modrinth has none */
    private static String projectTypeFor(int contentType) {
        switch (contentType) {
            case SearchFilters.CONTENT_MODPACK: return "modpack";
            case SearchFilters.CONTENT_MOD: return "mod";
            case SearchFilters.CONTENT_RESOURCEPACK: return "resourcepack";
            case SearchFilters.CONTENT_SHADER: return "shader";
            default: return null;
        }
    }

    private static String getString(JsonObject object, String member) {
        JsonElement element = object.get(member);
        return element == null || element.isJsonNull() ? null : element.getAsString();
    }

    /** @return the mod loader advertised in the categories, or null */
    private static String findLoader(JsonArray categories) {
        if (categories == null) return null;
        for (int i = 0; i < categories.size(); i++) {
            String category = categories.get(i).getAsString().toLowerCase(java.util.Locale.ROOT);
            switch (category) {
                case "forge": return "Forge";
                case "fabric": return "Fabric";
                case "quilt": return "Quilt";
                case "neoforge": return "NeoForge";
                case "liteloader": return "LiteLoader";
                case "rift": return "Rift";
                default: break;
            }
        }
        return null;
    }

    @Override
    public LoaderInstaller installModpack(ModDetail modDetail, int selectedVersion) throws IOException{
        //TODO considering only modpacks for now
        return ModpackInstaller.downloadModpack(modDetail, selectedVersion, this::installMrpack);
    }

    public LoaderInstaller installLocalModpack(String modpackName, File modpackFile, String icon) throws IOException {
        return ModpackInstaller.installModpack(modpackName, modpackName, modpackFile, icon, this::installMrpack);
    }

    private static LoaderInstaller createInfo(ModrinthIndex modrinthIndex, File installDestination) throws IOException {
        if(modrinthIndex == null) return null;
        Map<String, String> dependencies = modrinthIndex.dependencies;
        String mcVersion = dependencies.get("minecraft");
        if(mcVersion == null) return null;
        String modLoaderVersion;
        if((modLoaderVersion = dependencies.get("forge")) != null) {
            return new ForgelikeLoaderInstaller(ForgelikeUtils.FORGE_UTILS, mcVersion, modLoaderVersion);
        } else if((modLoaderVersion = dependencies.get("fabric-loader")) != null) {
            return new FabriclikeLoaderInstaller(FabriclikeUtils.FABRIC_UTILS, mcVersion, modLoaderVersion);
        } else if((modLoaderVersion = dependencies.get("quilt-loader")) != null) {
            return new FabriclikeLoaderInstaller(FabriclikeUtils.QUILT_UTILS, mcVersion, modLoaderVersion);
        } else if((modLoaderVersion = dependencies.get("neoforge")) != null) {
            return new ForgelikeLoaderInstaller(ForgelikeUtils.NEOFORGE_UTILS, mcVersion, modLoaderVersion);
        } else if(dependencies.size() == 1) {
            // "Vanilla" pack. Possibly GT:NH, let's try to detect lwjgl3ify
            File lwjgl3ifyJar = Lwjgl3ifyUtils.detectLwjgl3ifyJar(installDestination);
            if(lwjgl3ifyJar != null) return new Lwjgl3ifyLoaderInstaller(lwjgl3ifyJar);
        }

        return null;
    }

    private LoaderInstaller installMrpack(File mrpackFile, File instanceDestination) throws IOException {
        try (ZipFile modpackZipFile = new ZipFile(mrpackFile)){
            ModrinthIndex modrinthIndex = Tools.GLOBAL_GSON.fromJson(
                    Tools.read(ZipUtils.getEntryStream(modpackZipFile, "modrinth.index.json")),
                    ModrinthIndex.class);
            try {
                new ModrinthDownloader().startDownloads(modrinthIndex.files, instanceDestination);
            }catch (InterruptedException e) {
                throw new git.artdeell.nemesis.downloader.DownloadCancelledException();
            }
            ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.modpack_download_applying_overrides, 1, 2);
            ZipUtils.zipExtract(modpackZipFile, "overrides/", instanceDestination);
            ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 50, R.string.modpack_download_applying_overrides, 2, 2);
            ZipUtils.zipExtract(modpackZipFile, "client-overrides/", instanceDestination);
            return createInfo(modrinthIndex, instanceDestination);
        }
    }

    class ModrinthSearchResult extends SearchResult {
        int previousOffset;
    }

    static class ModrinthDownloader extends Downloader {
        public ModrinthDownloader() {
            super(ProgressLayout.INSTALL_MODPACK);
        }

        protected void startDownloads(ModrinthIndex.ModrinthIndexFile[] indexFiles, File instanceDestination) throws IOException, InterruptedException {
            String absoluteInstancePath = instanceDestination.getAbsolutePath();
            ArrayList<TaskMetadata> taskMetadatas = new ArrayList<>(indexFiles.length);
            for(ModrinthIndex.ModrinthIndexFile file : indexFiles) {
                File targetPath = new File(instanceDestination, file.path);
                if(!targetPath.getAbsolutePath().startsWith(absoluteInstancePath)) throw new IOException("Bad path!");
                FileUtils.ensureParentDirectory(targetPath);
                taskMetadatas.add(new TaskMetadata(
                        targetPath, new URL(file.downloads[0]), // TODO source selection
                        file.fileSize, file.hashes.sha1,
                        DownloadMirror.DOWNLOAD_CLASS_NONE
                ));
            }
            runDownloads(taskMetadatas);
        }
    }
}
