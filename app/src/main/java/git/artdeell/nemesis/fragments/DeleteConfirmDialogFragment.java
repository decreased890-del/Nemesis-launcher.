package git.artdeell.nemesis.fragments;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.instances.Instance;
import git.artdeell.nemesis.instances.InstanceIconProvider;
import git.artdeell.nemesis.instances.Instances;

import java.io.IOException;

/** "Are you sure you want to delete …?" dialog. */
public class DeleteConfirmDialogFragment extends DialogFragment {
    public static String TAG = "delete_dialog_confirm";
    private static final String ARG_PREVIOUS_ROOT = "previous_root";

    private boolean mDeleted;

    public static DeleteConfirmDialogFragment newInstance(@Nullable String previousRoot) {
        DeleteConfirmDialogFragment fragment = new DeleteConfirmDialogFragment();
        Bundle bundle = new Bundle(1);
        bundle.putString(ARG_PREVIOUS_ROOT, previousRoot);
        fragment.setArguments(bundle);
        return fragment;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Instance instance = Instances.loadSelectedInstance();
        Dialog dialog = new Dialog(requireContext(), R.style.Nemesis_Ui_Dialog);
        dialog.setContentView(R.layout.dialog_delete_confirm);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (instance == null) {
            dismiss();
            return dialog;
        }

        String name = Tools.validOrNullString(instance.name);
        TextView message = dialog.findViewById(R.id.delete_confirm_message);
        message.setText(getString(R.string.ui_delete_instance_message,
                name == null ? getString(R.string.unnamed) : name));

        dialog.findViewById(R.id.delete_confirm_cancel).setOnClickListener(v -> dismiss());
        dialog.findViewById(R.id.delete_confirm_delete).setOnClickListener(v -> {
            mDeleted = true;
            InstanceIconProvider.dropIcon(instance);
            try {
                Instances.removeInstance(instance);
            } catch (IOException e) {
                Tools.showErrorRemote(e);
            }
            Tools.removeCurrentFragment(requireActivity());
            dismiss();
        });
        return dialog;
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        // Picking an instance just to delete it must not change the launcher's selection
        // when the user backs out.
        if (mDeleted) return;
        Bundle arguments = getArguments();
        String previousRoot = arguments == null ? null : arguments.getString(ARG_PREVIOUS_ROOT);
        if (previousRoot != null) Instances.setSelectedInstanceRoot(previousRoot);
    }
}
