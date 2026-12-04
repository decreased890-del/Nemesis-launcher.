package git.artdeell.nemesis.utils.profiles;

import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.fragments.VersionSelectorFragment;

/** Opens the full screen version picker and reports the chosen version back to the caller. */
public class VersionSelectorDialog {
    private static int sRequestCounter;

    /**
     * @param fragment caller fragment, it stays in the back stack and receives the result
     * @param hideCustomVersions hide versions that are only installed locally
     * @param selectedId version id shown as selected, may be null
     * @param listener called with the chosen version id
     */
    public static void open(Fragment fragment, boolean hideCustomVersions,
                            @Nullable String selectedId, VersionSelectorListener listener) {
        FragmentActivity activity = fragment.requireActivity();
        FragmentManager manager = activity.getSupportFragmentManager();
        if (manager.isStateSaved()) return;
        String requestKey = "version_selector_" + (++sRequestCounter);
        manager.setFragmentResultListener(requestKey, fragment, (key, bundle) ->
                listener.onVersionSelected(bundle.getString(VersionSelectorFragment.RESULT_ID),
                        bundle.getBoolean(VersionSelectorFragment.RESULT_SNAPSHOT)));

        Bundle arguments = new Bundle(3);
        arguments.putBoolean(VersionSelectorFragment.ARG_HIDE_CUSTOM, hideCustomVersions);
        arguments.putString(VersionSelectorFragment.ARG_REQUEST_KEY, requestKey);
        arguments.putString(VersionSelectorFragment.ARG_SELECTED, selectedId);
        Tools.swapFragment(activity, VersionSelectorFragment.class,
                VersionSelectorFragment.TAG, arguments);
    }
}
