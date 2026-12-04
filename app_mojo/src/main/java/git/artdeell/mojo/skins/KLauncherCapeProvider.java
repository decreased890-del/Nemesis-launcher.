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

    private static final Pattern CARD = Pattern.compile(
            "href=\"(?:https?://klauncher\\.gg)?/en/capes/(\\d+)\"[^>]*>\\s*<img[^>]*?src=\"([^\"]*?/anim_flat/([0-9a-f]{32})\\.png)\"");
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

    /** Reads the cape cards of a listing page: every card links to its page and shows its static texture. */
    public static List<SkinItem> parse(String html) {
        Map<String, String> rarity = new LinkedHashMap<>();
        Matcher rarityMatcher = RARITY.matcher(html);
        while (rarityMatcher.find()) {
            String title = rarityMatcher.group(2);
            if (!"Pin to stage".equals(title)) rarity.put(rarityMatcher.group(1), title);
        }
        List<SkinItem> items = new ArrayList<>();
        Matcher matcher = CARD.matcher(html);
        while (matcher.find()) {
            String id = matcher.group(1);
            String hash = matcher.group(3);
            String texture = STORAGE + "/anim_flat/" + hash + ".png";
            SkinItem item = new SkinItem(id, "#" + id, texture, BASE + "/en/capes/" + id, true,
                    SkinItem.SOURCE_KLAUNCHER,
                    new String[]{texture, STORAGE + "/" + hash + ".png"});
            item.meta = rarity.get(id);
            items.add(item);
        }
        return items;
    }
}
