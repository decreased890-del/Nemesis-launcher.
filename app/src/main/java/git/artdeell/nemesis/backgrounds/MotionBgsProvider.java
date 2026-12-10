package git.artdeell.nemesis.backgrounds;

import java.io.IOException;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import git.artdeell.nemesis.skins.SkinHttp;

/**
 * Live wallpapers from motionbgs.com (https://motionbgs.com/tag:minecraft/).
 */
public class MotionBgsProvider {
    public static final String BASE = "https://motionbgs.com";
    public static final String MINECRAFT_TAG = BASE + "/tag:minecraft/";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private static final Pattern ANCHOR_WITH_IMG = Pattern.compile(
            "(?is)<a\\b[^>]*href\\s*=\\s*[\"']([^\"'#]+)[\"'][^>]*>\\s*(?:<[^>]+>\\s*)*<img\\b([^>]+)>");

    public List<Wallpaper> load(int page, String query) {
        String trimmed = query == null ? "" : query.trim();
        List<String> candidates = new ArrayList<>();
        try {
            if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("minecraft")) {
                candidates.add(page <= 1 ? MINECRAFT_TAG : MINECRAFT_TAG + "page/" + page + "/");
                if (page > 1) candidates.add(MINECRAFT_TAG + "?page=" + page);
            } else {
                String q = URLEncoder.encode(trimmed, "UTF-8");
                candidates.add(BASE + "/search/" + q + (page > 1 ? "/page/" + page + "/" : "/"));
                candidates.add(BASE + "/?s=" + q + (page > 1 ? "&paged=" + page : ""));
                candidates.add(page <= 1 ? MINECRAFT_TAG : MINECRAFT_TAG + "page/" + page + "/");
            }
        } catch (Exception ignored) {
            candidates.add(MINECRAFT_TAG);
        }

        List<Wallpaper> results = new ArrayList<>();
        for (String url : candidates) {
            try {
                String html = SkinHttp.getString(url, USER_AGENT);
                if (html == null || html.isEmpty()) continue;
                List<Wallpaper> parsed = parse(html);
                if (!parsed.isEmpty()) {
                    results = parsed;
                    break;
                }
            } catch (IOException ignored) {
            }
        }

        if (!trimmed.isEmpty() && !trimmed.equalsIgnoreCase("minecraft")) {
            String needle = trimmed.toLowerCase(Locale.ROOT);
            List<Wallpaper> filtered = new ArrayList<>();
            for (Wallpaper w : results) {
                if (w.title != null && w.title.toLowerCase(Locale.ROOT).contains(needle)) {
                    filtered.add(w);
                }
            }
            if (!filtered.isEmpty()) results = filtered;
        }
        return results;
    }

    public static List<Wallpaper> parse(String html) {
        Map<String, Wallpaper> items = new LinkedHashMap<>();
        Matcher matcher = ANCHOR_WITH_IMG.matcher(html);
        while (matcher.find()) {
            String rawHref = matcher.group(1);
            String imgAttrs = matcher.group(2);
            String pageUrl = resolve(BASE, rawHref);
            if (!isWallpaperDetailUrl(pageUrl)) continue;

            String thumb = firstNonEmpty(
                    attr(imgAttrs, "data-src"),
                    attr(imgAttrs, "data-lazy-src"),
                    attr(imgAttrs, "data-original"),
                    firstSrcset(attr(imgAttrs, "srcset")),
                    attr(imgAttrs, "src")
            );
            if (thumb == null || thumb.startsWith("data:")) continue;
            thumb = resolve(BASE, thumb);
            if (isUiAsset(thumb)) continue;

            String slug = extractSlug(pageUrl);
            if (slug.isEmpty()) continue;
            String id = "motionbgs_" + slug.replaceAll("[^A-Za-z0-9_-]", "_");
            if (items.containsKey(id)) continue;

            String title = clean(attr(imgAttrs, "alt"));
            if (title == null || title.isEmpty()) title = clean(attr(imgAttrs, "title"));
            if (title == null || title.isEmpty()) title = titleFromSlug(slug);
            title = title.replaceAll("(?i)\\s*(?:live\\s+wallpaper|wallpaper|background|4k|hd).*$", "").trim();
            if (title.isEmpty()) title = titleFromSlug(slug);

            String still = thumb.replace("/thumbs/", "/").replace("-thumb", "");
            Wallpaper w = new Wallpaper(id, title, thumb, still, null, pageUrl);
            w.provider = "motionbgs";
            w.author = "MotionBGs";
            items.put(id, w);
        }
        return new ArrayList<>(items.values());
    }

    public static void enrich(Wallpaper wallpaper) throws IOException {
        String html = SkinHttp.getString(wallpaper.pageUrl, USER_AGENT);
        if (html == null) return;

        String ogImage = metaContent(html, "og:image");
        if (ogImage != null) {
            String fullStill = resolve(wallpaper.pageUrl, ogImage);
            // Only replace still if non-empty
            if (fullStill != null && !fullStill.isEmpty()) {
                wallpaper.author = wallpaper.author == null ? "MotionBGs" : wallpaper.author;
            }
        }
        String res = firstMatch(html, "(\\d{3,4}\\s*[x×]\\s*\\d{3,4})");
        if (res != null) wallpaper.resolution = res.replaceAll("\\s+", "");
        String size = firstMatch(html, "([\\d.,]+\\s*(?:MB|GB|KB|Mb|Gb))");
        if (size != null) wallpaper.fileSize = size;

        String video = extractVideoUrl(html);
        if (video != null) {
            wallpaper.videoUrl = resolve(wallpaper.pageUrl, video);
            return;
        }
        // Check 1-hop download link if detail page links to a dedicated download endpoint
        Matcher dl = Pattern.compile("(?is)href\\s*=\\s*[\"']([^\"']*(?:/download|dl=)[^\"']*)[\"']").matcher(html);
        if (dl.find()) {
            String dlUrl = resolve(wallpaper.pageUrl, clean(dl.group(1)));
            if (dlUrl != null) {
                String lower = dlUrl.toLowerCase(Locale.ROOT);
                if (lower.contains(".mp4") || lower.contains(".webm") || lower.contains(".m4v")) {
                    wallpaper.videoUrl = dlUrl;
                    return;
                }
                try {
                    String dlHtml = SkinHttp.getString(dlUrl, USER_AGENT);
                    String nested = extractVideoUrl(dlHtml);
                    if (nested != null) wallpaper.videoUrl = resolve(dlUrl, nested);
                } catch (IOException ignored) {}
            }
        }
    }

    private static String extractVideoUrl(String html) {
        if (html == null) return null;
        String ogVideo = metaContent(html, "og:video");
        if (ogVideo != null && isVideoUrl(ogVideo)) return ogVideo;
        String ogVideoSecure = metaContent(html, "og:video:secure_url");
        if (ogVideoSecure != null && isVideoUrl(ogVideoSecure)) return ogVideoSecure;

        Matcher attrMatch = Pattern.compile(
                "(?is)(?:src|data-src|data-video|href|content|contentUrl)\\s*[:=]\\s*[\"']([^\"']+\\.(?:mp4|m4v|webm)(?:\\?[^\"']*)?)[\"']")
                .matcher(html);
        String best = null;
        while (attrMatch.find()) {
            String cand = clean(attrMatch.group(1));
            if (cand == null) continue;
            if (best == null || scoreQuality(cand) > scoreQuality(best)) {
                best = cand;
            }
        }
        if (best != null) return best;

        Matcher raw = Pattern.compile("(?i)(https?://[^\\s\"'<>\\\\]+\\.(?:mp4|m4v|webm)(?:\\?[^\\s\"'<>\\\\]*)?)")
                .matcher(html);
        while (raw.find()) {
            String cand = clean(raw.group(1));
            if (cand != null && (best == null || scoreQuality(cand) > scoreQuality(best))) {
                best = cand;
            }
        }
        return best;
    }

    private static int scoreQuality(String url) {
        String l = url.toLowerCase(Locale.ROOT);
        if (l.contains("4k") || l.contains("2160")) return 40;
        if (l.contains("1440") || l.contains("2k")) return 30;
        if (l.contains("1080") || l.contains("full")) return 20;
        if (l.contains("preview") || l.contains("thumb") || l.contains("small")) return -10;
        return 10;
    }

    private static boolean isVideoUrl(String url) {
        String l = url.toLowerCase(Locale.ROOT);
        return l.contains(".mp4") || l.contains(".webm") || l.contains(".m4v");
    }

    private static boolean isWallpaperDetailUrl(String url) {
        if (url == null || !url.startsWith(BASE)) return false;
        String path = url.substring(BASE.length()).toLowerCase(Locale.ROOT);
        if (path.isEmpty() || path.equals("/")) return false;
        if (path.startsWith("/tag:") || path.startsWith("/tag/") || path.startsWith("/category/")
                || path.startsWith("/search") || path.startsWith("/page")
                || path.startsWith("/about") || path.startsWith("/contact")
                || path.startsWith("/privacy") || path.startsWith("/terms")
                || path.startsWith("/dmca") || path.startsWith("/login")
                || path.startsWith("/register") || path.startsWith("/wp-")
                || path.contains("?")) {
            return false;
        }
        return path.length() > 3;
    }

    private static boolean isUiAsset(String url) {
        String l = url.toLowerCase(Locale.ROOT);
        return l.contains("logo") || l.contains("favicon") || l.contains("avatar")
                || l.contains("icon") || l.endsWith(".svg");
    }

    private static String extractSlug(String url) {
        String path = url.replaceFirst("^https?://[^/]+", "");
        path = path.replaceAll("^/+|/+$", "");
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private static String attr(String attrs, String name) {
        Matcher m = Pattern.compile("(?is)\\b" + Pattern.quote(name) + "\\s*=\\s*[\"']([^\"']*)[\"']").matcher(attrs);
        return m.find() ? clean(m.group(1)) : null;
    }

    private static String metaContent(String html, String property) {
        Matcher m = Pattern.compile(
                "(?is)<meta[^>]+(?:property|name)\\s*=\\s*[\"']" + Pattern.quote(property) + "[\"'][^>]*content\\s*=\\s*[\"']([^\"']+)[\"']")
                .matcher(html);
        if (m.find()) return clean(m.group(1));
        m = Pattern.compile(
                "(?is)<meta[^>]+content\\s*=\\s*[\"']([^\"']+)[\"'][^>]*(?:property|name)\\s*=\\s*[\"']" + Pattern.quote(property) + "[\"']")
                .matcher(html);
        return m.find() ? clean(m.group(1)) : null;
    }

    private static String firstSrcset(String srcset) {
        if (srcset == null || srcset.trim().isEmpty()) return null;
        String[] parts = srcset.split(",");
        String last = parts[parts.length - 1].trim();
        int sp = last.indexOf(' ');
        return sp > 0 ? last.substring(0, sp).trim() : last;
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return null;
    }

    private static String firstMatch(String html, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(html);
        return m.find() ? clean(m.group(1)) : null;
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
        String t = slug.replace('-', ' ').replace('_', ' ').trim();
        return t.isEmpty() ? "Minecraft Live Wallpaper"
                : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String clean(String text) {
        if (text == null) return null;
        return text.replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#039;", "'")
                .replace("&#8211;", "-")
                .replace("&nbsp;", " ")
                .trim();
    }
}
