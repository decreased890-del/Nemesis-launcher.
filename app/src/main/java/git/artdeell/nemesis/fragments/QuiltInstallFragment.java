package git.artdeell.nemesis.fragments;

import git.artdeell.nemesis.modding.fabric.FabriclikeUtils;
import git.artdeell.nemesis.modding.ModloaderListenerProxy;

public class QuiltInstallFragment extends FabriclikeInstallFragment {

    public static final String TAG = "QuiltInstallFragment";
    private static ModloaderListenerProxy sTaskProxy;

    public QuiltInstallFragment() {
        super(FabriclikeUtils.QUILT_UTILS, TAG);
    }
}
