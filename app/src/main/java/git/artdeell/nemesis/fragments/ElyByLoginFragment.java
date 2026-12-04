package git.artdeell.nemesis.fragments;

import git.artdeell.nemesis.extra.ExtraConstants;

public class ElyByLoginFragment extends OAuthFragment {
    public static final String TAG = "ELYBY_LOGIN_FRAGMENT";
    public ElyByLoginFragment() {
        super("internalredirect",
                "https://account.ely.by/oauth2/v1" +
                        "?client_id=mojolauncher2" +
                        "&redirect_uri=internalredirect%3A%2F%2Fcomplete" +
                        "&response_type=code" +
                        "&scope=account_info%20offline_access%20minecraft_server_session",
                ExtraConstants.ELYBY_LOGIN_TODO);
    }

    @Override
    protected int getTitleResource() {
        return git.artdeell.nemesis.R.string.ui_elyby_login_title;
    }
}
