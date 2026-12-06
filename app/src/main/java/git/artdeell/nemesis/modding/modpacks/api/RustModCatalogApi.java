package git.artdeell.nemesis.modding.modpacks.api;

import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import git.artdeell.nemesis.modding.modpacks.api.modloader.LoaderInstaller;
import git.artdeell.nemesis.modding.modpacks.models.Constants;
import git.artdeell.nemesis.modding.modpacks.models.ModDetail;
import git.artdeell.nemesis.modding.modpacks.models.ModItem;
import git.artdeell.nemesis.modding.modpacks.models.SearchFilters;
import git.artdeell.nemesis.modding.modpacks.models.SearchResult;

/**
 * Queries the Rust mod registry for Rust mods, native mods, and shaders.
 *
 * <p>Note: this reads the legacy unsigned {@code index.json}. The registry stopped serving it on
 * 2026-11-26 in favour of Sunrise's signed v2 index (see sunrise-client's
 * {@code ha_launcher/browser/sunrise.rs}); until this catalog speaks v2 (and its minisign
 * signature), the Rust mod browser may fail to load. Kept as-is deliberately.
 */
public class RustModCatalogApi implements ModpackApi {
    private static final String TAG = "RustModCatalogApi";
    // Legacy unsigned index.json locations (see the class javadoc).
    private static final String[] INDEX_URLS = {
            "https://horizon-rust.github.io/horizon-mods/index.json",
            "https://raw.githubusercontent.com/horizon-rust/horizon-mods/main/index.json",
            "https://cdn.jsdelivr.net/gh/horizon-rust/horizon-mods@main/index.json"
    };
    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;

    private static final class CachedProject {
        final String id;
        final String name;
        final String summary;
        final String description;
        final String kind;
        final String authors;
        final String icon;
        final long downloads;
        final String[] screenshots;
        final List<String> categories;
        final List<String> tags;
        final List<CachedVersion> versions;
        final String oldestDate;
        final String newestDate;

        CachedProject(String id, String name, String summary, String description, String kind,
                      String authors, String icon, long downloads, String[] screenshots,
                      List<String> categories, List<String> tags, List<CachedVersion> versions,
                      String oldestDate, String newestDate) {
            this.id = id;
            this.name = name;
            this.summary = summary;
            this.description = description;
            this.kind = kind;
            this.authors = authors;
            this.icon = icon;
            this.downloads = downloads;
            this.screenshots = screenshots;
            this.categories = categories;
            this.tags = tags;
            this.versions = versions;
            this.oldestDate = oldestDate;
            this.newestDate = newestDate;
        }
    }

    private static final class CachedVersion {
        final String version;
        final String published;
        final String game;
        final String fileName;
        final String url;
        final long size;
        final String sha256;

        CachedVersion(String version, String published, String game, String fileName,
                      String url, long size, String sha256) {
            this.version = version;
            this.published = published;
            this.game = game;
            this.fileName = fileName;
            this.url = url;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    private static List<CachedProject> sCache;
    private static long sCacheTimeMs;

    private static synchronized List<CachedProject> loadIndex() throws IOException {
        long now = System.currentTimeMillis();
        if (sCache != null && (now - sCacheTimeMs) < CACHE_TTL_MS) {
            return sCache;
        }
        String body = null;
        IOException lastError = null;
        for (String candidateUrl : INDEX_URLS) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(candidateUrl).openConnection();
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("Accept", "application/json");
                conn.setRequestProperty("User-Agent", "Nemesis-Launcher-Rust-Catalog");
                int code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    try (InputStream in = conn.getInputStream()) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                        body = new String(out.toByteArray(), "UTF-8");
                    }
                    break;
                }
                Log.w(TAG, "Rust registry answered HTTP " + code + " for " + candidateUrl);
                lastError = new IOException("HTTP " + code + " from " + candidateUrl);
            } catch (IOException e) {
                Log.w(TAG, "Rust registry unreachable at " + candidateUrl, e);
                lastError = e;
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        if (body == null) {
            // A stale cache is better than no list at all; only a cold start surfaces the error
            if (sCache != null) return sCache;
            throw new IOException("Could not load the Rust mod registry", lastError);
        }
        List<CachedProject> parsed = parseIndex(body);
        sCache = parsed;
        sCacheTimeMs = now;
        return parsed;
    }

    private static List<CachedProject> parseIndex(String json) throws IOException {
        try {
            JSONObject root = new JSONObject(json);
            Set<String> revokedIds = new HashSet<>();
            Set<String> revokedHashes = new HashSet<>();
            JSONArray revoked = root.optJSONArray("revoked");
            if (revoked != null) {
                for (int i = 0; i < revoked.length(); i++) {
                    JSONObject r = revoked.optJSONObject(i);
                    if (r == null) continue;
                    String id = r.optString("id", "");
                    String sha = r.optString("sha256", "");
                    if (sha.isEmpty()) revokedIds.add(id);
                    else revokedHashes.add(id + ":" + sha.toLowerCase(Locale.ROOT));
                }
            }

            JSONArray projects = root.optJSONArray("projects");
            if (projects == null) return Collections.emptyList();
            List<CachedProject> list = new ArrayList<>();
            for (int i = 0; i < projects.length(); i++) {
                JSONObject p = projects.optJSONObject(i);
                if (p == null) continue;
                String id = p.optString("id", "");
                if (id.isEmpty() || revokedIds.contains(id)) continue;

                JSONArray versionsArr = p.optJSONArray("versions");
                if (versionsArr == null || versionsArr.length() == 0) continue;
                List<CachedVersion> versions = new ArrayList<>();
                String oldest = null;
                String newest = null;
                // Keep newest versions first (reverse scan if index stores oldest->newest, or sort by date)
                for (int j = versionsArr.length() - 1; j >= 0; j--) {
                    JSONObject v = versionsArr.optJSONObject(j);
                    if (v == null) continue;
                    JSONObject file = v.optJSONObject("file");
                    if (file == null) continue;
                    String sha = file.optString("sha256", "").toLowerCase(Locale.ROOT);
                    if (revokedHashes.contains(id + ":" + sha)) continue;
                    String url = file.optString("url", "");
                    if (!url.startsWith("https://")) continue;
                    String pub = v.optString("published", "");
                    if (!pub.isEmpty()) {
                        if (oldest == null || pub.compareTo(oldest) < 0) oldest = pub;
                        if (newest == null || pub.compareTo(newest) > 0) newest = pub;
                    }
                    versions.add(new CachedVersion(
                            v.optString("version", ""),
                            pub,
                            v.optString("game", ""),
                            file.optString("name", id + ".hmod"),
                            url,
                            file.optLong("size", 0),
                            sha
                    ));
                }
                if (versions.isEmpty()) continue;

                JSONArray authorsArr = p.optJSONArray("authors");
                StringBuilder authors = new StringBuilder();
                if (authorsArr != null) {
                    for (int a = 0; a < authorsArr.length(); a++) {
                        if (a > 0) authors.append(", ");
                        authors.append(authorsArr.optString(a, ""));
                    }
                }
                JSONArray shotsArr = p.optJSONArray("screenshots");
                String[] screenshots = null;
                if (shotsArr != null && shotsArr.length() > 0) {
                    screenshots = new String[shotsArr.length()];
                    for (int s = 0; s < shotsArr.length(); s++) screenshots[s] = shotsArr.optString(s, null);
                }
                List<String> categories = toStringList(p.optJSONArray("categories"));
                List<String> tags = toStringList(p.optJSONArray("tags"));
                String summary = p.optString("summary", "");
                String bodyDesc = p.optString("description", "");
                String fullDesc = bodyDesc.isEmpty() ? summary
                        : (summary.isEmpty() ? bodyDesc : summary + "\n\n" + bodyDesc);

                list.add(new CachedProject(
                        id,
                        p.optString("name", id),
                        summary,
                        fullDesc,
                        p.optString("kind", "mod"),
                        authors.toString(),
                        p.optString("icon", null),
                        p.optLong("downloads", 0),
                        screenshots,
                        categories,
                        tags,
                        versions,
                        oldest == null ? "" : oldest,
                        newest == null ? "" : newest
                ));
            }
            return list;
        } catch (Exception e) {
            throw new IOException("Failed to parse the Rust mod registry", e);
        }
    }

    private static List<String> toStringList(JSONArray arr) {
        if (arr == null || arr.length() == 0) return Collections.emptyList();
        List<String> out = new ArrayList<>(arr.length());
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i, "");
            if (!v.isEmpty()) out.add(v.toLowerCase(Locale.ROOT));
        }
        return out;
    }

    @Override
    public SearchResult searchMod(SearchFilters searchFilters, SearchResult previousPageResult) {
        if (previousPageResult != null) {
            // All Rust registry results fit in a single page; return empty so paging finishes cleanly.
            SearchResult end = new SearchResult();
            end.results = new ModItem[0];
            end.totalResultCount = previousPageResult.totalResultCount;
            return end;
        }
        try {
            List<CachedProject> all = loadIndex();
            String query = searchFilters.name == null ? "" : searchFilters.name.trim().toLowerCase(Locale.ROOT);
            String[] words = query.isEmpty() ? new String[0] : query.split("\\s+");

            boolean allowNative = supportsNativeMods();
            List<CachedProject> matched = new ArrayList<>();
            for (CachedProject p : all) {
                String kindLower = p.kind == null ? "" : p.kind.toLowerCase(Locale.ROOT);
                if (!allowNative && kindLower.contains("native")) continue;
                if (!matchesType(p.kind, searchFilters.contentType)) continue;
                if (!matchesWords(p, words)) continue;
                if (!matchesCategories(p, searchFilters.categories)) continue;
                matched.add(p);
            }

            Comparator<CachedProject> cmp;
            switch (searchFilters.sort) {
                case SearchFilters.SORT_NEWEST:
                    cmp = (a, b) -> {
                        int c = b.oldestDate.compareTo(a.oldestDate);
                        return c != 0 ? c : Long.compare(b.downloads, a.downloads);
                    };
                    break;
                case SearchFilters.SORT_UPDATED:
                    cmp = (a, b) -> {
                        int c = b.newestDate.compareTo(a.newestDate);
                        return c != 0 ? c : Long.compare(b.downloads, a.downloads);
                    };
                    break;
                case SearchFilters.SORT_NAME:
                    cmp = (a, b) -> a.name.compareToIgnoreCase(b.name);
                    break;
                default:
                    cmp = (a, b) -> Long.compare(b.downloads, a.downloads);
                    break;
            }
            Collections.sort(matched, cmp);

            ModItem[] items = new ModItem[matched.size()];
            for (int i = 0; i < matched.size(); i++) {
                CachedProject p = matched.get(i);
                ModItem item = new ModItem(Constants.SOURCE_SUNRISE, false, p.id, p.name, p.summary, p.icon);
                item.author = p.authors;
                item.downloads = p.downloads;
                item.loader = p.kind != null && p.kind.toLowerCase(Locale.ROOT).contains("native")
                        ? "Native Mod" : "Rust";
                item.gallery = p.screenshots;
                item.contentType = searchFilters.contentType;
                items[i] = item;
            }
            SearchResult res = new SearchResult();
            res.results = items;
            res.totalResultCount = items.length;
            return res;
        } catch (IOException e) {
            Log.w(TAG, "Failed to query the Rust registry", e);
            return null;
        }
    }

    private static boolean supportsNativeMods() {
        if (Build.SUPPORTED_64_BIT_ABIS == null) return false;
        for (String abi : Build.SUPPORTED_64_BIT_ABIS) {
            if ("arm64-v8a".equals(abi)) return true;
        }
        return false;
    }

    private static boolean matchesType(String kind, int contentType) {
        if (kind == null) return false;
        String k = kind.toLowerCase(Locale.ROOT);
        // Be liberal about how the registry spells its kinds: "mod", "native-mod", "rust-mod",
        // "hmod", "hnmod" all denote mod content; "modpack", "shaderpack", "resourcepack" do not.
        if (contentType == SearchFilters.CONTENT_MOD) {
            return k.contains("mod") && !k.contains("modpack")
                    && !k.contains("resourcepack") && !k.contains("shaderpack");
        }
        if (contentType == SearchFilters.CONTENT_SHADER) {
            return k.contains("shader");
        }
        if (contentType == SearchFilters.CONTENT_RESOURCEPACK) {
            return k.contains("resource") && k.contains("pack");
        }
        return false;
    }

    private static boolean matchesWords(CachedProject p, String[] words) {
        if (words.length == 0) return true;
        String hay = (p.id + " " + p.name + " " + p.summary + " " + p.authors + " "
                + String.join(" ", p.tags)).toLowerCase(Locale.ROOT);
        for (String w : words) {
            if (!hay.contains(w)) return false;
        }
        return true;
    }

    private static boolean matchesCategories(CachedProject p, List<String> selected) {
        if (selected == null || selected.isEmpty()) return true;
        for (String s : selected) {
            String key = s.toLowerCase(Locale.ROOT);
            if (!p.categories.contains(key) && !p.tags.contains(key)) return false;
        }
        return true;
    }

    @Override
    public ModDetail getModDetails(ModItem item) {
        try {
            List<CachedProject> all = loadIndex();
            CachedProject found = null;
            for (CachedProject p : all) {
                if (p.id.equals(item.id)) {
                    found = p;
                    break;
                }
            }
            if (found == null || found.versions.isEmpty()) return null;

            int n = found.versions.size();
            String[] vNames = new String[n];
            String[] mcNames = new String[n];
            String[] urls = new String[n];
            String[] hashes = new String[n];
            String[] fileNames = new String[n];
            String[] dates = new String[n];
            String[] types = new String[n];
            long[] sizes = new long[n];
            long[] downloads = new long[n];
            for (int i = 0; i < n; i++) {
                CachedVersion v = found.versions.get(i);
                vNames[i] = v.version;
                mcNames[i] = v.game;
                urls[i] = v.url;
                hashes[i] = v.sha256;
                fileNames[i] = v.fileName;
                dates[i] = v.published;
                types[i] = "release";
                sizes[i] = v.size;
                downloads[i] = found.downloads;
            }
            ModItem copy = new ModItem(Constants.SOURCE_SUNRISE, false, found.id, found.name,
                    found.description, found.icon);
            copy.author = found.authors;
            copy.downloads = found.downloads;
            copy.loader = item.loader;
            copy.gallery = found.screenshots;
            copy.contentType = item.contentType;

            ModDetail detail = new ModDetail(copy, vNames, mcNames, urls, hashes);
            detail.versionFileNames = fileNames;
            detail.versionDates = dates;
            detail.versionTypes = types;
            detail.versionSizes = sizes;
            detail.versionDownloads = downloads;
            detail.size = sizes[0];
            return detail;
        } catch (IOException e) {
            Log.w(TAG, "Failed to load Rust mod details for " + item.id, e);
            return null;
        }
    }

    @Override
    public LoaderInstaller installLocalModpack(String modpackName, File modpackFile, String icon) {
        return null;
    }

    @Override
    public LoaderInstaller installModpack(ModDetail modDetail, int selectedVersion) {
        return null;
    }
}
