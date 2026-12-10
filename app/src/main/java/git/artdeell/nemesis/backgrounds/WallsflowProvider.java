package git.artdeell.nemesis.backgrounds;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import git.artdeell.nemesis.skins.SkinHttp;

/**
 * Live wallpapers of wallsflow.com.
 *
 * <p>The wallpaper tag page lists the cards, the detail page of a wallpaper states its full size
 * still image and the download page of the site holds the mp4 of the live wallpaper. All three are
 * plain html, so they are parsed with small expressions instead of a browser.</p>
 */
public class WallsflowProvider {
    public static final String BASE = "https://wallsflow.com";
    public static final String TAGS = BASE + "/tags/minecraft/";
    public static final String CLOUD = "https://cloud.wallsflow.com";
    /** The site throttles clients that look like scripts, so it is asked politely */
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";

    /** Card of the tag page: the link of a wallpaper and the thumbnail it shows */
    private static final Pattern CARD = Pattern.compile(
            "href=\\\"(?:https?://wallsflow\\.com)?(/live-wallpapers/((?:[a-z0-9-]+/)*)(\\d+)-([a-z0-9-]+)\\.html)\\\"[^>]*>(?:(?!</a>).)*?<img[^>]*?src=\\\"(https://cloud\\.wallsflow\\.com/[^\\\"]+?)\\\"[^>]*?alt=\\\"([^\\\"]*)\\\"",
            Pattern.DOTALL);
    /** Some cards put the image before the link, this one catches those */
    private static final Pattern CARD_IMAGE_FIRST = Pattern.compile(
            "<img[^>]*?src=\\\"(https://cloud\\.wallsflow\\.com/[^\\\"]+?)\\\"[^>]*?alt=\\\"([^\\\"]*?)\\\"[^>]*>\\s*</a>\\s*<a[^>]*href=\\\"(?:https?://wallsflow\\.com)?(/live-wallpapers/((?:[a-z0-9-]+/)*)(\\d+)-([a-z0-9-]+)\\.html)\\\"",
            Pattern.DOTALL);
    private static final Pattern TITLE = Pattern.compile(
            "<h[23][^>]*>\\s*(?:<a[^>]*>)?([^<>]{2,120})");

    /**
     * @param page 1-based page of the tag listing
     * @param query search text, empty for the whole tag
     * @return the wallpapers of the page, never null
     * @throws IOException when the site could not be read and the bundled catalog is empty too
     */
    public List<Wallpaper> load(int page, String query) throws IOException {
        // The site sits behind a bot challenge that some networks do not pass, so the bundled
        // catalog is the floor: the library is never empty, only older than the live page.
        List<Wallpaper> items = new ArrayList<>(getCatalog());
        String trimmedQuery = query == null ? "" : query.trim();
        String url;
        if (!trimmedQuery.isEmpty()) {
            String encoded = java.net.URLEncoder.encode(trimmedQuery, "UTF-8");
            url = BASE + "/search/?q=" + encoded + (page > 1 ? "&page=" + page : "");
        } else {
            url = TAGS + (page > 1 ? "?page=" + page : "");
        }
        String html = null;
        try {
            html = getHtml(url);
            if (html != null && !isWallpaperPage(html)) html = null;
        } catch (IOException ignored) {
            // offline or throttled: the bundled catalog is used
        }
        if (html == null && !trimmedQuery.isEmpty()) {
            try {
                String tagUrl = TAGS + (page > 1 ? "?page=" + page : "");
                String tagHtml = getHtml(tagUrl);
                if (tagHtml != null && isWallpaperPage(tagHtml)) html = tagHtml;
            } catch (IOException ignored) {}
        }
        if (html != null) {
            List<Wallpaper> parsed = parse(html);
            if (!parsed.isEmpty()) items = parsed;
        }
        if (!trimmedQuery.isEmpty()) {
            String needle = trimmedQuery.toLowerCase();
            List<Wallpaper> filtered = new ArrayList<>();
            for (Wallpaper wallpaper : items) {
                if (wallpaper.title != null && wallpaper.title.toLowerCase().contains(needle)) {
                    filtered.add(wallpaper);
                }
            }
            if (!filtered.isEmpty() || html == null) items = filtered;
        }
        if (page > 1 && html == null) {
            return new ArrayList<>();
        }
        if (items.isEmpty() && html == null) throw new IOException("wallsflow.com is not reachable");
        return items;
    }

    /** @return true when the body really is a wallpaper listing and not the bot challenge page */
    private static boolean isWallpaperPage(String html) {
        return html != null && html.contains("/live-wallpapers/") && html.contains("cloud.wallsflow.com");
    }

    private static final String CATALOG = "backgrounds/wallsflow_minecraft.json";
    private static List<Wallpaper> sCatalog;

    /** Reads the bundled catalog of minecraft wallpapers, newest first. */
    public static synchronized List<Wallpaper> getCatalog() {
        if (sCatalog != null) return sCatalog;
        List<Wallpaper> items = new ArrayList<>();
        android.content.Context context = git.artdeell.nemesis.utils.lifecycle.ContextExecutor.getContext();
        if (context == null) return items;
        try (InputStream inputStream = context.getAssets().open(CATALOG)) {
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = inputStream.read(chunk)) != -1) buffer.write(chunk, 0, read);
            JSONArray array = new JSONArray(new String(buffer.toByteArray(), "UTF-8"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject entry = array.getJSONObject(i);
                String month = entry.optString("month");
                String hash = entry.optString("hash");
                String file = entry.optString("file");
                String cloud = "https://cloud.wallsflow.com/posts/" + month + "/";
                String still = cloud + hash + "_" + file + ".webp";
                String thumb = cloud + "thumbs/" + hash + "_" + file + ".webp";
                String videoUrl = entry.optString("videoUrl", "").trim();
                if (videoUrl.isEmpty()) continue;
                Wallpaper wallpaper = new Wallpaper(entry.optString("id"), entry.optString("title"),
                        thumb, still, null,
                        BASE + "/live-wallpapers/" + entry.optString("category") + "/"
                                + entry.optString("id") + "-" + entry.optString("slug") + ".html");
                wallpaper.videoUrl = videoUrl;
                items.add(wallpaper);
            }
        } catch (Exception e) {
            // An unreadable catalog is not fatal: the live page still fills the grid.
        }
        sCatalog = items;
        return items;
    }

    /** Reads the cards of a listing page. */
    public static List<Wallpaper> parse(String html) {
        Map<String, Wallpaper> items = new LinkedHashMap<>();
        Matcher matcher = CARD.matcher(html);
        while (matcher.find()) {
            add(items, matcher.group(1), matcher.group(2), matcher.group(3), matcher.group(4),
                    matcher.group(5), matcher.group(6));
        }
        Matcher imageFirst = CARD_IMAGE_FIRST.matcher(html);
        while (imageFirst.find()) {
            add(items, imageFirst.group(3), imageFirst.group(4), imageFirst.group(5), imageFirst.group(6),
                    imageFirst.group(1), imageFirst.group(2));
        }
        return new ArrayList<>(items.values());
    }

    private static void add(Map<String, Wallpaper> items, String path, String category, String id,
                            String slug, String thumb, String alt) {
        if (id == null || id.isEmpty() || items.containsKey(id)) return;
        String title = clean(alt);
        if (title == null || title.isEmpty()) title = titleFromSlug(slug);
        if (title != null) {
            // The alt text ends with " live wallpaper for desktop"
            title = title.replaceAll("(?i)\\s+live\\s+wallpaper.*$", "").trim();
        }
        String thumbUrl = thumb;
        String stillUrl = stillOf(thumb);
        String pageUrl = path.startsWith("http") ? path : BASE + path;
        items.put(id, new Wallpaper(id, title, thumbUrl, stillUrl, null, pageUrl));
    }

    /** The full size still of a card image: the cloud keeps it next to the thumbs folder. */
    public static String stillOf(String thumbUrl) {
        if (thumbUrl == null) return null;
        return thumbUrl.replace("/thumbs/", "/");
    }

    /**
     * Reads the extra facts of a detail page: publisher, resolution, file size and the mp4 of the
     * live wallpaper (the site links it from a download page).
     */
    public static void enrich(Wallpaper wallpaper) throws IOException {
        String html = getHtml(wallpaper.pageUrl);
        if (html == null) return;
        wallpaper.author = firstMatch(html, "\"Publisher:\\s*([^\"<>]{2,40})\"");
        wallpaper.resolution = firstMatch(html, "Resolution[^0-9]{0,40}(\\d{3,4}\\s*[x×]\\s*\\d{3,4})");
        wallpaper.fileSize = firstMatch(html, "File size[^0-9]{0,40}([\\d.,]+\\s*[MGK]b)");
        String direct = extractVideoUrl(html);
        if (direct != null) {
            wallpaper.videoUrl = resolve(BASE, direct);
            return;
        }
        String download = firstMatch(html, "(/download/\\d+\\.html)");
        if (download != null) {
            String downloadHtml = getHtml(resolve(BASE, download));
            if (downloadHtml != null) {
                direct = extractVideoUrl(downloadHtml);
                if (direct != null) wallpaper.videoUrl = resolve(BASE, direct);
            }
        }
    }

    private static String firstMatch(String html, String regex) {
        Matcher matcher = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(html);
        if (!matcher.find()) return null;
        return clean(matcher.group(1));
    }

    /** Finds direct video files in source, video/source tags, OpenGraph metadata, or download links. */
    private static String extractVideoUrl(String html) {
        if (html == null) return null;
        Pattern attribute = Pattern.compile(
                "(?i)(?:src|href|content)\\s*=\\s*[\\\"']([^\\\"']+\\.(?:mp4|m4v|webm)(?:\\?[^\\\"']*)?)[\\\"']");
        Matcher match = attribute.matcher(html);
        if (match.find()) return clean(match.group(1));
        Pattern direct = Pattern.compile("(?i)(https?://[^\\s\\\"'<>]+\\.(?:mp4|m4v|webm)(?:\\?[^\\s\\\"'<>]*)?)");
        match = direct.matcher(html);
        return match.find() ? clean(match.group(1)) : null;
    }

    private static String resolve(String base, String value) {
        if (value == null || value.isEmpty()) return null;
        try {
            return new URL(new URL(base), value.replace("&amp;", "&")).toString();
        } catch (Exception ignored) {
            return value;
        }
    }

    private static String titleFromSlug(String slug) {
        if (slug == null) return null;
        String text = slug.replace('-', ' ').trim();
        if (text.isEmpty()) return null;
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String clean(String text) {
        if (text == null) return null;
        return text.replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#039;", "'")
                .replace("&nbsp;", " ")
                .trim();
    }

    /** Fetches a page with a browser user agent; the site answers 403 to anything else. */
    public static String getHtml(String url) throws IOException {
        return SkinHttp.getString(url, USER_AGENT);
    }
}
