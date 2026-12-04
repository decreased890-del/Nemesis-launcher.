package git.artdeell.nemesis.fragments;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import git.artdeell.nemesis.R;

public abstract class WebViewCompletionFragment extends Fragment {
    private final String mTrackedUrl;
    private final String mAuthUrl;
    private WebView mWebview;
    /** Title shown above the sign-in page. */
    protected int getTitleResource() {
        return R.string.ui_microsoft_login_title;
    }

    // Technically the client is blank (or there is none) when the fragment is initialized
    private boolean mBlankClient = true;
    private boolean mIsCompleted = false;
    /** Avoid leaving Ely.by's informational landing page as an extra manual step. */
    private boolean mAutoSignInTriggered = false;

    protected WebViewCompletionFragment(String mTrackedUrl, String mAuthUrl) {
        this.mTrackedUrl = mTrackedUrl;
        this.mAuthUrl = mAuthUrl;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_microsoft_login, container, false);
        mWebview = root.findViewById(R.id.oauth_webview);
        root.findViewById(R.id.oauth_back).setOnClickListener(
                v -> requireActivity().onBackPressed());
        ((android.widget.TextView) root.findViewById(R.id.oauth_title)).setText(getTitleResource());
        mWebview.requestFocus();
        mWebview.setOnFocusChangeListener((v,f)->{
            if(!f) mWebview.requestFocus();
        });
        setWebViewSettings();
        if(savedInstanceState == null) startNewSession();
        else restoreWebViewState(savedInstanceState);
        return root;
    }

    // WebView.restoreState() does not restore the WebSettings or the client, so set them there
    // separately. Note that general state should not be altered here (aka no loading pages, no manipulating back/front lists),
    // to avoid "undesirable side-effects"
    @SuppressLint("SetJavaScriptEnabled")
    private void setWebViewSettings() {
        WebSettings settings = mWebview.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        mWebview.setWebViewClient(new WebViewTrackClient());
        mBlankClient = false;
    }

    private void startNewSession() {
        CookieManager.getInstance().removeAllCookies((b)->{
            mWebview.clearHistory();
            mWebview.clearCache(true);
            mWebview.clearFormData();
            mWebview.clearHistory();
            WebStorage.getInstance().deleteAllData();
            mWebview.loadUrl(mAuthUrl);
        });
    }

    private void restoreWebViewState(Bundle savedInstanceState) {
        Log.i("MSAuthFragment","Restoring state...");
        if(mWebview.restoreState(savedInstanceState) == null) {
            Log.w("MSAuthFragment", "Failed to restore state, starting afresh");
            // if, for some reason, we failed to restore our session,
            // just start afresh
            startNewSession();
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        // If we have switched to a blank client and haven't fully gone though the lifecycle callbacks to restore it,
        // restore it here.
        if(mBlankClient) mWebview.setWebViewClient(new WebViewTrackClient());
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        // Since the value cannot be null, just create a "blank" client. This is done to not let Android
        // kill us if something happens after the state gets saved, when we can't do fragment transitions
        mWebview.setWebViewClient(new WebViewClient());
        // For some dumb reason state is saved even when Android won't actually destroy the activity.
        // Let the fragment know that the client is blank so that we can restore it in onStart()
        // (it was the earliest lifecycle call actually invoked in this case)
        mBlankClient = true;
        super.onSaveInstanceState(outState);
        mWebview.saveState(outState);
    }

    /* Expose webview actions to others */
    public boolean canGoBack(){ return mWebview.canGoBack();}
    public void goBack(){ mWebview.goBack();}

    /** Client to track when to sent the data to the launcher */
    class WebViewTrackClient extends WebViewClient {

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            if(url.startsWith(mTrackedUrl)) {
                internalSignalCompletion(url);
                return true;
            }

            return super.shouldOverrideUrlLoading(view, url);
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {}

        @Override
        public void onPageFinished(WebView view, String url) {
            if(url.startsWith(mTrackedUrl)) {
                internalSignalCompletion(url);
                return;
            }
            openElyBySignInForm(view, url);
        }

        /**
         * Ely.by can first show its public authorization-service landing page, with a Sign in
         * link, before it enters the OAuth login flow. Follow that link automatically so the user
         * lands directly on Ely.by's own email/password form. This never reads or fills credentials
         * and only runs on Ely.by's host; the actual form and OAuth redirect remain Ely.by-owned.
         */
        private void openElyBySignInForm(WebView view, String url) {
            if (mAutoSignInTriggered || !"account.ely.by".equals(android.net.Uri.parse(url).getHost())) return;
            mAutoSignInTriggered = true;
            String script = "(function(){"
                    + "var inputs=document.querySelectorAll('input');"
                    + "for(var i=0;i<inputs.length;i++){"
                    + "var e=inputs[i],t=(e.type||'').toLowerCase(),r=e.getBoundingClientRect(),s=getComputedStyle(e);"
                    + "var visible=r.width>0&&r.height>0&&s.display!=='none'&&s.visibility!=='hidden';"
                    + "var identity=(e.name+' '+e.id+' '+e.autocomplete).toLowerCase();"
                    + "if(visible&&(t==='password'||t==='email'||/user|email|login/.test(identity)))return;"
                    + "}"
                    + "var nodes=document.querySelectorAll('a,button,[role=button]');"
                    + "for(var j=0;j<nodes.length;j++){"
                    + "var n=nodes[j],r=n.getBoundingClientRect(),s=getComputedStyle(n);"
                    + "if(r.width===0||r.height===0||s.display==='none'||s.visibility==='hidden')continue;"
                    + "var text=(n.innerText||n.textContent||'').trim().replace(/\\s+/g,' ').toLowerCase();"
                    + "if(text==='sign in'||text==='log in'){n.click();return;}"
                    + "}"
                    + "})();";
            view.evaluateJavascript(script, null);
        }
    }

    private void internalSignalCompletion(String fullUrl) {
        if(mIsCompleted) return;
        mIsCompleted = true;
        signalCompletion(fullUrl);
    }

    protected abstract void signalCompletion(String fullUrl);
}
