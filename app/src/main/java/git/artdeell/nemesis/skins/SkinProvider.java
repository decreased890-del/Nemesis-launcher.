package git.artdeell.nemesis.skins;

import java.io.IOException;
import java.util.List;

/** Source of the skin library grid. */
public interface SkinProvider {
    int SORT_DEFAULT = 0;
    int SORT_LATEST = 1;
    int SORT_POPULAR = 2;

    /**
     * @param page 1-based page number
     * @param query search text, empty for everything
     * @param sort one of the SORT_* constants
     * @return the items of the page, never null
     */
    List<SkinItem> load(int page, String query, int sort) throws IOException;
}
