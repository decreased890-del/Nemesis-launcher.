package git.artdeell.nemesis.fragments;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.authenticator.AuthType;
import git.artdeell.nemesis.authenticator.accounts.Account;
import git.artdeell.nemesis.authenticator.accounts.Accounts;
import git.artdeell.nemesis.extra.ExtraConstants;
import git.artdeell.nemesis.extra.ExtraCore;

/** "Login Successful" card shown after an account has been added. */
public class LoginSuccessDialogFragment extends DialogFragment {
    public static final String TAG = "LOGIN_SUCCESS_DIALOG";
    private static final String ARG_NAME = "name";
    private static final String ARG_AUTH_TYPE = "authType";

    public static LoginSuccessDialogFragment newInstance(Account account) {
        LoginSuccessDialogFragment fragment = new LoginSuccessDialogFragment();
        Bundle bundle = new Bundle(2);
        bundle.putString(ARG_NAME, account.username);
        bundle.putString(ARG_AUTH_TYPE, account.authType == null ? null : account.authType.name());
        fragment.setArguments(bundle);
        return fragment;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = new Dialog(requireContext(), R.style.Nemesis_Ui_Dialog);
        dialog.setContentView(R.layout.dialog_login_success);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        Bundle arguments = getArguments();
        String name = arguments == null ? null : arguments.getString(ARG_NAME);
        String authType = arguments == null ? null : arguments.getString(ARG_AUTH_TYPE);

        TextView nameView = dialog.findViewById(R.id.login_success_name);
        if (nameView != null) nameView.setText(name == null ? "" : name);
        TextView badge = dialog.findViewById(R.id.login_success_badge);
        if (badge != null) {
            if (AuthType.ELY_BY.name().equals(authType)) {
                badge.setText(R.string.account_type_elyby);
            } else if (AuthType.LOCAL.name().equals(authType)) {
                badge.setText(R.string.account_type_local);
            } else {
                badge.setText(R.string.account_type_microsoft);
            }
        }

        View continueButton = dialog.findViewById(R.id.login_success_continue);
        if (continueButton != null) continueButton.setOnClickListener(v -> dismiss());
        View addAnother = dialog.findViewById(R.id.login_success_add_another);
        if (addAnother != null) {
            addAnother.setOnClickListener(v -> {
                dismiss();
                ExtraCore.setValue(ExtraConstants.SELECT_AUTH_METHOD, true);
            });
        }

        ImageView avatar = dialog.findViewById(R.id.login_success_avatar);
        if (avatar != null) {
            NemesisApplication.sExecutorService.execute(() -> {
                Account account = Accounts.getCurrent();
                Bitmap face = account == null ? null : account.getSkinFace();
                Tools.runOnUiThread(() -> {
                    if (face != null) avatar.setImageBitmap(face);
                });
            });
        }
        return dialog;
    }
}
