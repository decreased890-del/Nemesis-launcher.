package git.artdeell.nemesis.skins;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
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

    /*
     * A card of the grid. The real markup wraps the flat texture in the anchor itself:
     *   <a class="skin-tile__render skin-tile__render--cape-flat" title="Pin to stage"
     *      href="/en/capes/39235"><img class="skin-tile__flat"
     *      src="https://skin.klaun.ch/storage/capes/anim_flat/<hash>.png" .../></a>
     * so the image has to be allowed to sit anywhere inside the anchor body, not only right after
     * the closing bracket of the link.
     */
    private static final Pattern CARD = Pattern.compile(
            "href=\"(?:https?://klauncher\\.gg)?/en/capes/(\\d+)\"[^>]*>"
                    + "(?:(?!</a>).)*?<img[^>]*?src=\"([^\"]*?/([0-9a-f]{32})\\.png)\"",
            Pattern.DOTALL);
    /** The rarity badge of a card, when the page renders one */
    private static final Pattern RARITY = Pattern.compile(
            "href=\"(?:https?://klauncher\\.gg)?/en/capes/(\\d+)\"[^>]*title=\"([^\"]+)\"");
    /** The caption under a card: "#39235" plus the rarity of the cape */
    private static final Pattern CAPTION = Pattern.compile(
            "aria-label=\"Open cape #(\\d+)\"[^>]*>(.*?)</a>", Pattern.DOTALL);

    private final int mCategory;

    public KLauncherCapeProvider(int category) {
        mCategory = category;
    }

    @Override
    public List<SkinItem> load(int page, String query, int sort) throws IOException {
        String url = BASE + "/en/capes?category=" + mCategory + "&page=" + Math.max(1, page);
        File cache = new File(git.artdeell.nemesis.Tools.DIR_CACHE,
                "klauncher_capes/" + mCategory + "_" + Math.max(1, page) + ".html");
        String html = null;
        for (int attempt = 0; attempt < 3 && html == null; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(500L * attempt);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            String body = SkinHttp.getString(url);
            if (body != null && body.contains("/en/capes/")) {
                html = body;
                writeCache(cache, body);
            }
        }
        if (html == null) html = readCache(cache);
        if (html == null) throw new IOException("klauncher.gg did not answer");
        List<SkinItem> items = parse(html);
        // Only the first few cards are resolved here: a cape sheet is a large file and a page can
        // hold dozens of them. The rest are fetched when their card is actually tapped.
        int resolved = 0;
        for (SkinItem item : items) {
            if (!item.cape || resolved >= 8) continue;
            byte[] texture = SkinHttp.getTexture(item.textureUrls, true);
            if (texture != null) {
                item.textureBytes = texture;
                resolved++;
            }
        }
        return items;
    }

    /** Strips the tags of a caption and keeps its text. */
    private static String clean(String html) {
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

    private static String readCache(File file) {
        if (!file.canRead()) return null;
        try (RandomAccessFile access = new RandomAccessFile(file, "r")) {
            byte[] bytes = new byte[(int) Math.min(Integer.MAX_VALUE, access.length())];
            access.readFully(bytes);
            return new String(bytes, "UTF-8");
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void writeCache(File file, String body) {
        try {
            File directory = file.getParentFile();
            if (directory != null && !directory.exists()) //noinspection ResultOfMethodCallIgnored
                directory.mkdirs();
            try (FileOutputStream outputStream = new FileOutputStream(file)) {
                outputStream.write(body.getBytes("UTF-8"));
            }
        } catch (IOException | RuntimeException e) {
            // not fatal: the live page was read anyway
        }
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
        Map<String, String> captions = new LinkedHashMap<>();
        Matcher captionMatcher = CAPTION.matcher(html);
        while (captionMatcher.find()) {
            String text = clean(captionMatcher.group(2));
            if (text != null && !text.isEmpty()) captions.put(captionMatcher.group(1), text);
        }
        List<SkinItem> items = new ArrayList<>();
        Map<String, Boolean> seen = new LinkedHashMap<>();
        Matcher matcher = CARD.matcher(html);
        while (matcher.find()) {
            String id = matcher.group(1);
            if (seen.containsKey(id)) continue;
            seen.put(id, true);
            String hash = matcher.group(3);
            // anim_flat holds the real sheet: 256x1792, i.e. 14 frames of an animated cape.
            // The plain path next to it is a 200x320 website thumbnail, not a usable cape texture.
            String texture = STORAGE + "/anim_flat/" + hash + ".png";
            String plain = STORAGE + "/" + hash + ".png";
            SkinItem item = new SkinItem(id, "#" + id, texture, BASE + "/en/capes/" + id, true,
                    SkinItem.SOURCE_KLAUNCHER,
                    new String[]{texture, plain});
            String meta = rarity.get(id);
            if (meta == null) meta = captions.get(id);
            item.meta = meta;
            items.add(item);
        }
        return items;
    }
}
