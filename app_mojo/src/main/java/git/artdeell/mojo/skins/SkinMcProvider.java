package git.artdeell.mojo.skins;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Community skins listed on skinmc.net. */
public class SkinMcProvider implements SkinProvider {
    public static final String BASE = "https://skinmc.net";

    private static final Pattern SKIN_LINK = Pattern.compile(
            "href=\"(?:https?://(?:www\\.)?skinmc\\.net)?(?:/[a-z]{2})?/skins/([0-9a-fA-F-]{36})\"");
    private static final Pattern NAME_TOKEN = Pattern.compile("[A-Za-z0-9_]{2,24}");

    @Override
    public List<SkinItem> load(int page, String query, int sort) throws IOException {
        StringBuilder url = new StringBuilder(BASE).append("/skins?page=").append(Math.max(1, page));
        if (sort == SORT_LATEST) url.append("&latest=1");
        else if (sort == SORT_POPULAR) url.append("&profiles=1");
        if (query != null && !query.trim().isEmpty()) {
            url.append("&search=").append(URLEncoder.encode(query.trim(), "UTF-8"));
        }
        String html = SkinHttp.getString(url.toString());
        if (html == null) throw new IOException("skinmc.net did not answer");
        return parse(html);
    }

    /** Reads the skin cards of a listing page. Every card links to its skin page and shows its render. */
    public static List<SkinItem> parse(String html) {
        Map<String, String> names = new LinkedHashMap<>();
        List<String> order = new ArrayList<>();
        Matcher matcher = SKIN_LINK.matcher(html);
        List<int[]> bounds = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        while (matcher.find()) {
            bounds.add(new int[]{matcher.start(), matcher.end()});
            ids.add(matcher.group(1));
        }
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            int start = bounds.get(i)[1];
            int end = i + 1 < ids.size() ? bounds.get(i + 1)[0] : html.length();
            end = Math.min(end, start + 1500);
            String region = html.substring(start, end);
            String name = findName(region, id);
            // Only cards show the render of the skin they link to
            if (region.contains("/api/v1/renders/skins/" + id + "/full")) {
                if (!order.contains(id)) order.add(id);
                if (name != null) names.put(id, name);
            } else if (name != null && !names.containsKey(id)) {
                // The name may sit in a second link to the same skin
                names.put(id, name);
            }
        }
        List<SkinItem> items = new ArrayList<>();
        for (String id : order) {
            items.add(new SkinItem(id, names.get(id), BASE + "/api/v1/renders/skins/" + id + "/full",
                    BASE + "/skins/" + id, false, SkinItem.SOURCE_SKINMC,
                    new String[]{
                            BASE + "/api/v1/skins/" + id,
                            BASE + "/api/v1/skins/" + id + "/texture",
                            BASE + "/api/v1/skins/" + id + "/download",
                    }));
        }
        return items;
    }

    /** The name is the first piece of text of the card once the render link is out of the way. */
    private static String findName(String region, String id) {
        // The region starts right after the href attribute of the link
        int tagEnd = region.indexOf('>');
        if (tagEnd != -1) region = region.substring(tagEnd + 1);
        int anchorEnd = region.indexOf("</a>");
        if (anchorEnd == -1) return null;
        String inside = stripTags(region.substring(0, anchorEnd));
        String after = stripTags(region.substring(anchorEnd + 4));
        for (String token : (inside + " " + after).split("\\s+")) {
            if (NAME_TOKEN.matcher(token).matches() && !token.equals(id)) return token;
        }
        return null;
    }

    private static String stripTags(String html) {
        return html.replaceAll("<[^>]*>", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#039;", "'")
                .replace("&nbsp;", " ");
    }
}
