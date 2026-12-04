package git.artdeell.mojo.skins;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Community skins listed on skinmc.net.
 *
 * <p>The listing page is a plain html grid. Every card links to the page of a skin and shows its
 * render; the actual texture comes from the render api, which hands out the real 64x64 skin:
 * {@code /api/v1/renders/skins/<uuid>/skin}. The api is asked right away for every item of a page,
 * so a card never has to be resolved one at a time and pages that come back without a body (the
 * site answers 503 "This page is busy" when it throttles a client) are skipped instead of failing
 * the whole grid.</p>
 */
public class SkinMcProvider implements SkinProvider {
    public static final String BASE = "https://skinmc.net";
    /** Pages tried when the listing throttles the client */
    private static final int MAX_ATTEMPTS = 4;

    private static final Pattern SKIN_LINK = Pattern.compile(
            "href=\"(?:https?://(?:www\\.)?skinmc\\.net)?(?:/[a-z]{2})?/skins/([0-9a-fA-F-]{36})\"");
    /** Text of a card that follows the link, up to the next card */
    private static final Pattern CARD_NAME = Pattern.compile(
            ">(\\s*[^<>{}]{2,40}?)\\s*<", Pattern.CASE_INSENSITIVE);

    @Override
    public List<SkinItem> load(int page, String query, int sort) throws IOException {
        StringBuilder url = new StringBuilder(BASE).append("/skins?page=").append(Math.max(1, page));
        if (sort == SORT_LATEST) url.append("&latest=1");
        else if (sort == SORT_POPULAR) url.append("&profiles=1");
        if (query != null && !query.trim().isEmpty()) {
            url.append("&search=").append(URLEncoder.encode(query.trim(), "UTF-8"));
        }
        String html = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS && html == null; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(700L * attempt);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("interrupted", e);
                }
            }
            String body = SkinHttp.getString(url.toString());
            if (isListing(body)) html = body;
        }
        if (html == null) throw new IOException("skinmc.net did not return a listing");
        List<SkinItem> items = parse(html);
        // Resolve the textures of the page up front: the grid then shows real skins immediately and
        // a card that is tapped does not have to wait for its own download.
        for (SkinItem item : items) {
            byte[] texture = SkinHttp.getTexture(item.textureUrls, false);
            if (texture != null) {
                item.textureBytes = texture;
                item.previewBytes = texture;
            }
        }
        return items;
    }

    /** @return true when the body is a listing page and not the "this page is busy" throttling page */
    static boolean isListing(String body) {
        return body != null && body.length() > 2000 && body.contains("/skins/");
    }

    /**
     * Reads the skin cards of a listing page. Every card links to its skin page and shows the render
     * of that skin; the tag cloud of the page links to skin pages too, so only links that come with
     * the render of the same skin count as cards.
     */
    public static List<SkinItem> parse(String html) {
        Map<String, Integer> firstAt = new LinkedHashMap<>();
        Matcher matcher = SKIN_LINK.matcher(html);
        while (matcher.find()) {
            String id = matcher.group(1).toLowerCase();
            if (!firstAt.containsKey(id)) firstAt.put(id, matcher.start());
        }
        List<SkinItem> items = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : firstAt.entrySet()) {
            String id = entry.getKey();
            int start = entry.getValue();
            String render = BASE + "/api/v1/renders/skins/" + id + "/full";
            // The render of the card sits right before or after the link to the skin.
            int windowStart = Math.max(0, start - 400);
            int windowEnd = Math.min(html.length(), start + 1600);
            String window = html.substring(windowStart, windowEnd);
            if (!window.contains("/renders/skins/" + id) && !window.contains("/renders/skins/" + id.toUpperCase())) {
                continue;
            }
            String name = findName(html, id, start);
            String meta = findMeta(window, id);
            SkinItem item = new SkinItem(id, name, render, BASE + "/skins/" + id, false,
                    SkinItem.SOURCE_SKINMC,
                    new String[]{
                            BASE + "/api/v1/renders/skins/" + id + "/skin",
                            BASE + "/api/v1/renders/skins/" + id + "/full",
                    });
            item.meta = meta;
            items.add(item);
        }
        return items;
    }

    /**
     * The name of a card is the text inside the link that wraps the render, the render image itself
     * is an empty alt attribute. Falls back to the page title of the skin when the card has none.
     */
    private static String findName(String html, String id, int linkStart) {
        // Look back for the opening anchor of the card and read its alternative text.
        int start = Math.max(0, linkStart - 1200);
        String region = html.substring(start, Math.min(html.length(), linkStart + 900));
        Matcher alt = Pattern.compile("alt=\"([^\"<>]{2,40})\"").matcher(region);
        Set<String> names = new LinkedHashSet<>();
        while (alt.find()) {
            String text = clean(alt.group(1));
            if (isName(text)) names.add(text);
        }
        // The link text itself: >Name</a>
        Matcher text = Pattern.compile(">([^<>]{2,40})</a>").matcher(region);
        while (text.find()) {
            String value = clean(text.group(1));
            if (isName(value)) names.add(value);
        }
        for (String name : names) {
            if (!name.equalsIgnoreCase(id)) return name;
        }
        return null;
    }

    /** Reads the small meta line of a card: the owner name and when the skin was uploaded. */
    private static String findMeta(String window, String id) {
        Matcher matcher = Pattern.compile("(\\d+)\\s*profiles?", Pattern.CASE_INSENSITIVE).matcher(window);
        if (matcher.find()) return matcher.group(1) + (matcher.group(1).equals("1") ? " profile" : " profiles");
        return null;
    }

    private static boolean isName(String text) {
        if (text == null || text.isEmpty()) return false;
        if ("minecraft skin".equalsIgnoreCase(text) || "skin".equalsIgnoreCase(text)) return false;
        if (text.startsWith("http") || text.contains("/") || text.contains("{")) return false;
        return true;
    }

    private static String clean(String text) {
        return text.replaceAll("<[^>]*>", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#039;", "'")
                .replace("&nbsp;", " ")
                .trim();
    }
}
