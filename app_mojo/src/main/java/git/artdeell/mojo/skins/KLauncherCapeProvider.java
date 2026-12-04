package git.artdeell.mojo.skins;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Cape library of klauncher.gg. */
public class KLauncherCapeProvider implements SkinProvider {
    public static final String BASE = "https://klauncher.gg";
    public static final String STORAGE = "https://skin.klaun.ch/storage/capes";
    public static final int CATEGORY_ANIMATED = 4;
    public static final int CATEGORY_HD = 2;

    /* A card of the grid: the pin button links to the cape and holds its preview texture. */
    private static final Pattern CARD = Pattern.compile(
            "href=\"(?:https?://klauncher\\.gg)?/en/capes/(\\d+)\"[^>]*>\\s*<img[^>]*?src=\"([^\"]*?/([0-9a-f]{32})\\.png)\"");
    private static final Pattern RARITY = Pattern.compile(
            "href=\"(?:https?://klauncher\\.gg)?/en/capes/(\\d+)\"[^>]*title=\"([^\"]+)\"");

    private final int mCategory;

    public KLauncherCapeProvider(int category) {
        mCategory = category;
    }

    @Override
    public List<SkinItem> load(int page, String query, int sort) throws IOException {
        String url = BASE + "/en/capes?category=" + mCategory + "&page=" + Math.max(1, page);
        String html = SkinHttp.getString(url);
        if (html == null) throw new IOException("klauncher.gg did not answer");
        return parse(html);
    }

    /**
     * Reads the cape cards of a listing page. Every card links to its cape page and shows the
     * texture of the cape: the flat png of the cape library, which keeps the frames of animated
     * capes stacked one under another.
     */
    public static List<SkinItem> parse(String html) {
        Map<String, String> rarity = new LinkedHashMap<>();
        Matcher rarityMatcher = RARITY.matcher(html);
        while (rarityMatcher.find()) {
            String title = rarityMatcher.group(2);
            if (!"Pin to stage".equals(title)) rarity.put(rarityMatcher.group(1), title);
        }
        List<SkinItem> items = new ArrayList<>();
        Map<String, Boolean> seen = new LinkedHashMap<>();
        Matcher matcher = CARD.matcher(html);
        while (matcher.find()) {
            String id = matcher.group(1);
            if (seen.containsKey(id)) continue;
            seen.put(id, true);
            String hash = matcher.group(3);
            String texture = STORAGE + "/" + hash + ".png";
            // The preview of the site is a downscaled animated sheet, so it is only a fallback.
            String preview = STORAGE + "/anim_flat/" + hash + ".png";
            SkinItem item = new SkinItem(id, "#" + id, preview, BASE + "/en/capes/" + id, true,
                    SkinItem.SOURCE_KLAUNCHER,
                    new String[]{texture, preview});
            item.meta = rarity.get(id);
            items.add(item);
        }
        return items;
    }
}
