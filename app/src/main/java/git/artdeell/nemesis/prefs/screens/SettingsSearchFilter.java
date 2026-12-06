package git.artdeell.nemesis.prefs.screens;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

import git.artdeell.nemesis.R;

/**
 * Shared row filter for the Sodium-style settings screens: hides rows whose title does not
 * contain the query, together with the divider that precedes them.
 */
public final class SettingsSearchFilter {

    private SettingsSearchFilter() {}

    /** A divider row: a plain View with no children (added between content rows). */
    private static boolean isDivider(View view) {
        return view.getClass() == View.class;
    }

    /** @return true when the row has no searchable title (structural rows stay visible). */
    private static boolean titleMatches(View row, String query) {
        TextView title = row.findViewById(R.id.row_title);
        if (title == null) return true;
        return title.getText().toString().toLowerCase(Locale.ROOT).contains(query);
    }

    /**
     * Applies {@code query} to the direct children of {@code container}. Children before
     * {@code skip} (e.g. a section label) are left untouched.
     *
     * @return the number of matching rows (0 when the container has no visible rows)
     */
    public static int apply(LinearLayout container, CharSequence queryText, int skip) {
        String query = queryText == null ? "" : queryText.toString().trim().toLowerCase(Locale.ROOT);
        int matches = 0;
        View pendingDivider = null;
        int count = container.getChildCount();
        for (int i = Math.max(0, skip); i < count; i++) {
            View child = container.getChildAt(i);
            if (isDivider(child)) {
                // Hold the divider until we know the visibility of the row it belongs to.
                if (pendingDivider != null) pendingDivider.setVisibility(View.GONE);
                pendingDivider = child;
                continue;
            }
            boolean show = query.isEmpty() || titleMatches(child, query);
            if (pendingDivider != null) {
                pendingDivider.setVisibility(show ? View.VISIBLE : View.GONE);
                pendingDivider = null;
            }
            child.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) matches++;
        }
        if (pendingDivider != null) pendingDivider.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
        return matches;
    }

    /** Shows every row (query cleared). */
    public static void reset(LinearLayout container, int skip) {
        apply(container, "", skip);
    }
}
