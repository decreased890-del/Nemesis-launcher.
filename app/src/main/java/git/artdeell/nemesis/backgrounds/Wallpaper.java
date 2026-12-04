package git.artdeell.nemesis.backgrounds;

/** One live wallpaper of the backgrounds library. */
public class Wallpaper {
    /** Id used by wallsflow.com in its urls, e.g. 1977 */
    public final String id;
    public final String title;
    /** Still image of the wallpaper, shown as the card and as the preview of the launcher */
    public final String thumbUrl;
    /** Full quality still image (1920x1080), used as the downloaded background */
    public final String stillUrl;
    /** Mp4 of the live wallpaper, when the site offers one; filled in from the detail page */
    public String videoUrl;
    /** Bundled live video, copied into the user's wallpaper library on demand. */
    public String localVideoAsset;
    /** Page of the wallpaper on wallsflow.com */
    public final String pageUrl;
    /** Publisher of the wallpaper */
    public String author;
    /** e.g. 3840x2160 */
    public String resolution;
    /** e.g. 44.45 Mb */
    public String fileSize;

    public Wallpaper(String id, String title, String thumbUrl, String stillUrl, String videoUrl, String pageUrl) {
        this.id = id;
        this.title = title;
        this.thumbUrl = thumbUrl;
        this.stillUrl = stillUrl;
        this.videoUrl = videoUrl;
        this.pageUrl = pageUrl;
    }

    /** Tag used to cache the card image */
    public String getCacheTag() {
        return "wall_" + id;
    }
}
