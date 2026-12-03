package git.artdeell.mojo.fragments;

import android.app.Dialog;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import git.artdeell.mojo.R;

/** "Login Successful" card shown after an account has been added. */
public class LoginSuccessDialogFragment extends DialogFragment {
    public static final String TAG = "LOGIN_SUCCESS_DIALOG";
    private static final String ARG_NAME = "name";

    public static LoginSuccessDialogFragment newInstance(String name) {
        LoginSuccessDialogFragment fragment = new LoginSuccessDialogFragment();
        Bundle bundle = new Bundle(1);
        bundle.putString(ARG_NAME, name);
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
        TextView welcome = dialog.findViewById(R.id.login_success_welcome);
        if (welcome != null) {
            welcome.setText(getString(R.string.ui_login_success_welcome, name == null ? "" : name));
        }
        ViewGroup continueButton = dialog.findViewById(R.id.login_success_continue);
        if (continueButton != null) continueButton.setOnClickListener(v -> dismiss());
        return dialog;
    }
}
