package git.artdeell.nemesis.skins;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cape search across every library the launcher knows.
 *
 * <p>One grid, four sources, interleaved so the first screen is not a wall of a single site:</p>
 * <ul>
 *     <li>{@code klauncher.gg} — big catalogue, animated and HD capes</li>
 *     <li>{@code namemc.com} — the classic capes, the ones most players recognize</li>
 *     <li>{@code skinmc.net} — community capes with a real texture download</li>
 *     <li>{@code emil.art} — hand drawn animated capes</li>
 * </ul>
 *
 * <p>Every source is parsed from its public listing page; each one may fail alone (throttling,
 * markup change, offline) without taking the others down. Texture urls are only <em>candidates</em>:
 * {@link SkinHttp#getTexture(String[], boolean)} tries them in order and keeps the first one that
 * decodes into a cape, so a wrong guess costs one request and nothing else.</p>
 */
public final class CapeSources {
    /** Filter chips of the capes tab, in display order. */
    public static final String[] FILTER_LABELS = {"All", "KLauncher", "NameMC", "SkinMC", "Emil.art"};
    public static final int FILTER_ALL = 0;
    public static final int FILTER_KLAUNCHER = 1;
    public static final int FILTER_NAMEMC = 2;
    public static final int FILTER_SKINMC = 3;
    public static final int FILTER_EMILART = 4;

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);

    private CapeSources() {}

    /** @return a provider for the capes tab that searches the selected sources */
    public static SkinProvider create(int filter, int sort) {
        final List<SkinProvider> providers = new ArrayList<>(4);
        if (filter == FILTER_ALL || filter == FILTER_KLAUNCHER) {
            providers.add(new KLauncherCapeProvider(sort == SkinProvider.SORT_LATEST
                    ? KLauncherCapeProvider.CATEGORY_HD : KLauncherCapeProvider.CATEGORY_ANIMATED));
        }
        if (filter == FILTER_ALL || filter == FILTER_NAMEMC) providers.add(new NameMcCapeProvider());
        if (filter == FILTER_ALL || filter == FILTER_SKINMC) providers.add(new SkinMcCapeProvider(sort));
        if (filter == FILTER_ALL || filter == FILTER_EMILART) providers.add(new EmilArtCapeProvider());
        if (providers.size() == 1) return providers.get(0);
        return new MergedProvider(providers);
    }

    /** Asks every provider the same page and interleaves the answers. */
    private static final class MergedProvider implements SkinProvider {
        private final List<SkinProvider> mProviders;

        MergedProvider(List<SkinProvider> providers) {
            mProviders = providers;
        }

        @Override
        public List<SkinItem> load(int page, String query, int sort) throws IOException {
            List<Callable<List<SkinItem>>> tasks = new ArrayList<>(mProviders.size());
            for (SkinProvider provider : mProviders) {
                tasks.add(() -> {
                    try {
                        return provider.load(page, query, sort);
                    } catch (Throwable t) {
                        return new ArrayList<>();
                    }
                });
            }
            List<List<SkinItem>> lists = new ArrayList<>(mProviders.size());
            try {
                List<Future<List<SkinItem>>> futures = POOL.invokeAll(tasks);
                for (Future<List<SkinItem>> future : futures) {
                    try {
                        List<SkinItem> result = future.get();
                        lists.add(result == null ? new ArrayList<>() : result);
                    } catch (Throwable t) {
                        lists.add(new ArrayList<>());
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Cape search interrupted", e);
            }
            List<SkinItem> merged = new ArrayList<>();
            int max = 0;
            for (List<SkinItem> list : lists) max = Math.max(max, list.size());
            for (int i = 0; i < max; i++) {
                for (List<SkinItem> list : lists) {
                    if (i < list.size()) merged.add(list.get(i));
                }
            }
            return merged;
        }
    }

    // ------------------------------------------------------------------ helpers

    /** The raw texture of a SkinMC cape, read from its page when the download url refuses. */
    public static byte[] textureFromPage(String pageUrl) {
        return SkinMcCapeProvider.textureFromPage(pageUrl);
    }

    /** Text of an html fragment, with the entities the cape pages actually use. */
    static String clean(String html) {
        if (html == null) return null;
        String text = html.replaceAll("<[^>]*>", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#039;", "'")
                .replace("&nbsp;", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return text.isEmpty() ? null : text;
    }

    static String absolute(String base, String url) {
        if (url == null) return null;
        if (url.startsWith("//")) return "https:" + url;
        if (url.startsWith("/")) return base + url;
        return url;
    }

    /** Reads a listing page, three attempts, then the cached copy of the last good one. */
    static String readPage(String url, java.io.File cache, String marker) {
        String html = null;
        for (int attempt = 0; attempt < 3 && html == null; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(400L * attempt);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            try {
                String body = SkinHttp.getString(url);
                if (body != null && body.contains(marker)) {
                    html = body;
                    KLauncherCapeProvider.writeCache(cache, body);
                }
            } catch (IOException ignored) {
                // retry
            }
        }
        if (html == null) html = KLauncherCapeProvider.readCache(cache);
        return html;
    }

    // ------------------------------------------------------------------- NameMC

    /** namemc.com/capes: the classic capes. The texture lives under s.namemc.com. */
    static final class NameMcCapeProvider implements SkinProvider {
        static final String BASE = "https://namemc.com";
        static final String LIST = BASE + "/capes";
        /** A card: the link of the cape and the name printed inside it */
        private static final Pattern CARD = Pattern.compile(
                "<a\\b[^>]*href=\\\"(?:https?://namemc\\.com)?/cape/([0-9a-f]{8,})\\\"[^>]*>(.*?)</a>",
                Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        /** The 3D preview the site draws for a cape card */
        private static final Pattern PREVIEW = Pattern.compile(
                "https://s\\.namemc\\.com/3d/skin/body\\.png\\?([^\\\"]*cape=([0-9a-f]{8,})[^\\\"]*)");

        @Override
        public List<SkinItem> load(int page, String query, int sort) throws IOException {
            String url = LIST + (page > 1 ? "?page=" + page : "");
            String html = readPage(url, new java.io.File(git.artdeell.nemesis.Tools.DIR_CACHE,
                    "capes/namemc_" + page + ".html"), "/cape/");
            if (html == null) throw new IOException("namemc.com did not answer");
            List<SkinItem> items = parse(html);
            if (query != null && !query.trim().isEmpty()) {
                String needle = query.trim().toLowerCase();
                List<SkinItem> filtered = new ArrayList<>();
                for (SkinItem item : items) {
                    if (item.name != null && item.name.toLowerCase().contains(needle)) filtered.add(item);
                }
                items = filtered;
            }
            return items;
        }

        static List<SkinItem> parse(String html) {
            Map<String, String> previews = new LinkedHashMap<>();
            Matcher preview = PREVIEW.matcher(html);
            while (preview.find()) previews.put(preview.group(2), preview.group(0));

            Map<String, SkinItem> items = new LinkedHashMap<>();
            Matcher card = CARD.matcher(html);
            while (card.find()) {
                String hash = card.group(1);
                String name = clean(card.group(2));
                if (hash == null || items.containsKey(hash)) continue;
                String previewUrl = previews.get(hash);
                String pageUrl = BASE + "/cape/" + hash;
                if (name == null || name.isEmpty()) name = "Cape " + hash.substring(0, 6);
                items.put(hash, new SkinItem(hash, name, previewUrl, pageUrl, true,
                        SkinItem.SOURCE_NAMEMC, textures(hash)));
            }
            return new ArrayList<>(items.values());
        }

        /** Every url the texture may live at; the first one that decodes as a cape wins. */
        static String[] textures(String hash) {
            return new String[]{
                    "https://s.namemc.com/cape/" + hash,
                    BASE + "/cape/" + hash + "/download",
                    "https://s.namemc.com/img/cape/" + hash,
            };
        }
    }

    // ------------------------------------------------------------------- SkinMC

    /**
     * skinmc.net/capes/custom: community capes. The listing shows a rendered preview; the cape
     * page itself embeds the raw texture as a base64 data uri, which is what gets applied.
     */
    static final class SkinMcCapeProvider implements SkinProvider {
        static final String BASE = "https://skinmc.net";
        static final String LIST = BASE + "/capes/custom";
        private static final Pattern CARD = Pattern.compile(
                "href=\\\"https?://skinmc\\.net/cape/(\\d+)\\\"[^>]*title=\\\"([^\\\"]+)\\\"");
        private static final Pattern FACE = Pattern.compile(
                "https?://skinmc\\.net/api/v1/renders/capes/(\\d+)/face/(\\d+)");
        /** The raw texture, embedded in the cape page */
        private static final Pattern DATA_URI = Pattern.compile(
                "data:image/(?:png|webp);base64,([A-Za-z0-9+/=]{256,})");

        private final int mSort;

        SkinMcCapeProvider(int sort) {
            mSort = sort;
        }

        @Override
        public List<SkinItem> load(int page, String query, int sort) throws IOException {
            String url = LIST + "?sort=" + sortKey(sort) + (page > 1 ? "&page=" + page : "");
            String html = readPage(url, new java.io.File(git.artdeell.nemesis.Tools.DIR_CACHE,
                    "capes/skinmc_" + sort + "_" + page + ".html"), "/cape/");
            if (html == null) throw new IOException("skinmc.net did not answer");
            List<SkinItem> items = parse(html);
            if (query != null && !query.trim().isEmpty()) {
                String needle = query.trim().toLowerCase();
                List<SkinItem> filtered = new ArrayList<>();
                for (SkinItem item : items) {
                    if (item.name != null && item.name.toLowerCase().contains(needle)) filtered.add(item);
                }
                items = filtered;
            }
            return items;
        }

        private static String sortKey(int sort) {
            switch (sort) {
                case SkinProvider.SORT_LATEST: return "newest";
                case SkinProvider.SORT_POPULAR: return "profiles";
                default: return "trending";
            }
        }

        static List<SkinItem> parse(String html) {
            Map<String, String> faces = new LinkedHashMap<>();
            Matcher face = FACE.matcher(html);
            while (face.find()) {
                String id = face.group(1);
                if (!faces.containsKey(id)) {
                    faces.put(id, "https://skinmc.net/api/v1/renders/capes/" + id + "/face/320");
                }
            }
            Map<String, SkinItem> items = new LinkedHashMap<>();
            Matcher card = CARD.matcher(html);
            while (card.find()) {
                String id = card.group(1);
                String name = clean(card.group(2));
                if (id == null || items.containsKey(id)) continue;
                if (name == null || name.isEmpty()) name = "Cape #" + id;
                items.put(id, new SkinItem(id, name, faces.get(id), BASE + "/cape/" + id, true,
                        SkinItem.SOURCE_SKINMC, new String[]{BASE + "/capes/" + id + "/download"}));
            }
            return new ArrayList<>(items.values());
        }

        /**
         * SkinMC keeps the texture inside the cape page as a data uri: read it from there when the
         * plain download url refuses (it answers 500 without a session).
         *
         * @return the png bytes, or null when the page holds no texture
         */
        static byte[] textureFromPage(String pageUrl) {
            try {
                String html = SkinHttp.getString(pageUrl);
                if (html == null) return null;
                Matcher matcher = DATA_URI.matcher(html);
                if (!matcher.find()) return null;
                return android.util.Base64.decode(matcher.group(1), android.util.Base64.DEFAULT);
            } catch (Throwable t) {
                return null;
            }
        }
    }

    // ----------------------------------------------------------------- Emil.art

    /** emil.art/work/capes: hand drawn animated capes, one thumbnail per frame set. */
    static final class EmilArtCapeProvider implements SkinProvider {
        static final String BASE = "https://www.emil.art";
        static final String LIST = BASE + "/work/capes/";
        private static final Pattern THUMB = Pattern.compile(
                "https?://(?:www\\.)?emil\\.art/thumbs/capes/([a-z0-9-]+)/(?:[0-9]+/)?([0-9a-z]+)\\.png");

        @Override
        public List<SkinItem> load(int page, String query, int sort) throws IOException {
            String html = readPage(LIST, new java.io.File(git.artdeell.nemesis.Tools.DIR_CACHE,
                    "capes/emilart.html"), "/thumbs/capes/");
            if (html == null) throw new IOException("emil.art did not answer");
            List<SkinItem> items = parse(html);
            if (query != null && !query.trim().isEmpty()) {
                String needle = query.trim().toLowerCase();
                List<SkinItem> filtered = new ArrayList<>();
                for (SkinItem item : items) {
                    if (item.name != null && item.name.toLowerCase().contains(needle)) filtered.add(item);
                }
                items = filtered;
            }
            return page > 1 ? new ArrayList<>() : items;
        }

        static List<SkinItem> parse(String html) {
            Map<String, SkinItem> items = new LinkedHashMap<>();
            Matcher matcher = THUMB.matcher(html);
            while (matcher.find()) {
                String category = matcher.group(1);
                String file = matcher.group(2);
                String id = category + "-" + file;
                if (items.containsKey(id)) continue;
                String thumb = matcher.group(0);
                String name = clean(category.replace('-', ' ')) + " " + file.replaceAll("[^0-9]", "");
                String pageUrl = LIST + "#" + id;
                items.put(id, new SkinItem(id, name, thumb, pageUrl, true, SkinItem.SOURCE_EMILART,
                        new String[]{
                                thumb.replace("/thumbs/", "/"),
                                BASE + "/capes/" + category + "/" + file + ".png",
                                thumb,
                        }));
            }
            return new ArrayList<>(items.values());
        }
    }
}
