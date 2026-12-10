package git.artdeell.nemesis.fragments;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.authenticator.accounts.Account;
import git.artdeell.nemesis.authenticator.impl.ElyByBackgroundLogin;
import git.artdeell.nemesis.extra.ExtraConstants;
import git.artdeell.nemesis.extra.ExtraCore;

/**
 * Direct Ely.by authentication using https://authserver.ely.by/auth/authenticate
 * with inline 2FA OTP prompt (replaces the broken WebView OAuth redirect flow).
 */
public class ElyByLoginFragment extends Fragment {
    public static final String TAG = "ELYBY_LOGIN_FRAGMENT";

    private EditText mUsernameInput;
    private EditText mPasswordInput;
    private View mTotpContainer;
    private EditText mTotpInput;
    private TextView mErrorText;
    private ProgressBar mProgress;
    private Button mLoginButton;
    private boolean mInFlight;

    public ElyByLoginFragment() {
        super(R.layout.fragment_elyby_login);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mUsernameInput = view.findViewById(R.id.ely_username_input);
        mPasswordInput = view.findViewById(R.id.ely_password_input);
        mTotpContainer = view.findViewById(R.id.ely_totp_container);
        mTotpInput = view.findViewById(R.id.ely_totp_input);
        mErrorText = view.findViewById(R.id.ely_error_text);
        mProgress = view.findViewById(R.id.ely_progress);
        mLoginButton = view.findViewById(R.id.ely_login_button);

        view.findViewById(R.id.ely_close_btn).setOnClickListener(v ->
                requireActivity().getSupportFragmentManager().popBackStack());
        mLoginButton.setOnClickListener(v -> attemptLogin());
    }

    private void attemptLogin() {
        if (mInFlight) return;
        String username = mUsernameInput.getText() == null ? "" : mUsernameInput.getText().toString().trim();
        String password = mPasswordInput.getText() == null ? "" : mPasswordInput.getText().toString();
        String totp = (mTotpContainer.getVisibility() == View.VISIBLE && mTotpInput.getText() != null)
                ? mTotpInput.getText().toString().trim()
                : "";

        if (TextUtils.isEmpty(username) || TextUtils.isEmpty(password)) {
            showError(getString(R.string.ely_error_missing_fields));
            return;
        }
        if (mTotpContainer.getVisibility() == View.VISIBLE && TextUtils.isEmpty(totp)) {
            showError(getString(R.string.ely_totp_required));
            return;
        }

        setLoading(true);
        mErrorText.setVisibility(View.GONE);

        NemesisApplication.sExecutorService.execute(() -> {
            ElyByBackgroundLogin.DirectAuthResult result =
                    ElyByBackgroundLogin.authenticateDirect(username, password, totp);
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                setLoading(false);
                if (result.twoFactorRequired) {
                    mTotpContainer.setVisibility(View.VISIBLE);
                    mTotpInput.requestFocus();
                    showError(getString(R.string.ely_totp_required));
                    return;
                }
                if (!result.success || result.account == null) {
                    showError(result.errorMessage != null ? result.errorMessage : getString(R.string.ely_error_generic));
                    return;
                }
                Account account = result.account;
                ExtraCore.setValue(ExtraConstants.ELYBY_LOGIN_TODO,
                        ElyByBackgroundLogin.DIRECT_SAVED_PREFIX + account.getStorageKey());
            });
        });
    }

    private void setLoading(boolean loading) {
        mInFlight = loading;
        mProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
        mLoginButton.setEnabled(!loading);
        mLoginButton.setAlpha(loading ? 0.6f : 1f);
    }

    private void showError(String message) {
        mErrorText.setText(message);
        mErrorText.setVisibility(View.VISIBLE);
    }
}
