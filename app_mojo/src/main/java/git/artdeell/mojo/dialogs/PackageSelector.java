package git.artdeell.mojo.dialogs;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.widget.AppCompatButton;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import git.artdeell.mojo.R;

public abstract class PackageSelector {
    /** Rows shown before the list starts to scroll. */
    private static final int MAX_VISIBLE_ROWS = 4;

    protected Dialog mDialog;
    protected RecyclerView mDialogView;
    protected EditAdapter mAdapter;

    public void show() {
        this.refresh();
        if(mDialog != null) mDialog.show();
    }
    public void close() {
        if(mDialog != null) mDialog.cancel();
    }
    public void onDismiss(Runnable runnable) {
        if(mDialog != null) mDialog.setOnDismissListener(d -> runnable.run());
    }

    public void prepare(Context context, ActivityResultLauncher<Object> launcher) {
        mDialog = new Dialog(context, R.style.Nemesis_Ui_Dialog);
        mDialog.setContentView(R.layout.dialog_package_selector);
        Window dialogWindow = mDialog.getWindow();
        if (dialogWindow != null) {
            dialogWindow.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        mDialogView = mDialog.findViewById(R.id.selector_list);
        mDialogView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        PackageAdapter<?> adapter = createAdapter(context, this);
        mDialogView.setAdapter(adapter);
        mAdapter = adapter;

        ((TextView) mDialog.findViewById(R.id.selector_title)).setText(getTitleRes());
        mDialog.findViewById(R.id.selector_back).setOnClickListener(v -> mDialog.dismiss());

        AppCompatButton positiveButton = mDialog.findViewById(R.id.selector_positive);
        positiveButton.setText(getPositiveButtonText());
        positiveButton.setOnClickListener(v -> onPositive(context, launcher));

        // The neutral button switches the list between its normal and its delete mode.
        AppCompatButton neutralButton = mDialog.findViewById(R.id.selector_neutral);
        neutralButton.setText(getNeutralButtonText());
        neutralButton.setOnClickListener(v -> {
            boolean isEditing = !mAdapter.isEditing();
            mAdapter.setEditing(isEditing);
            neutralButton.setText(isEditing ? getEditingButtonLabel() : getNeutralButtonText());
        });

        updateListHeight();
    }

    /** Makes the list as tall as its content, up to {@link #MAX_VISIBLE_ROWS} rows. */
    private void updateListHeight() {
        if (mDialogView == null) return;
        RecyclerView.Adapter<?> adapter = mDialogView.getAdapter();
        int rows = adapter == null ? 0 : Math.min(adapter.getItemCount(), MAX_VISIBLE_ROWS);
        int rowHeight = mDialogView.getResources().getDimensionPixelSize(R.dimen.ui_pkg_row_h);
        int height = rows == 0 ? rowHeight : rows * rowHeight;
        ViewGroup.LayoutParams layoutParams = mDialogView.getLayoutParams();
        if (layoutParams.height != height) {
            layoutParams.height = height;
            mDialogView.setLayoutParams(layoutParams);
        }
    }

    @SuppressLint("NotifyDataSetChanged") //only used to completely refresh the list, it is necessary
    public void refresh() {
        if(mDialogView == null) return;
        RecyclerView.Adapter<?> adapter = mDialogView.getAdapter();
        if(adapter != null) adapter.notifyDataSetChanged();
        updateListHeight();
    }

    protected abstract int getTitleRes();
    protected abstract int getPositiveButtonText();
    protected abstract int getNeutralButtonText();
    protected abstract int getEditingButtonLabel();
    protected abstract PackageAdapter<?> createAdapter(Context context, PackageSelector dialog);
    protected abstract void onPositive(Context context, ActivityResultLauncher<Object> launcher);
}
