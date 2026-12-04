package git.artdeell.nemesis.dialogs;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import git.artdeell.nemesis.R;

public abstract class PackageAdapter<T extends RecyclerView.ViewHolder> extends RecyclerView.Adapter<T> implements EditAdapter {

    protected final PackageSelector dialog;
    public PackageAdapter(PackageSelector dialog){
        this.dialog = dialog;
    }

    private boolean mIsDeleting = false;

    @NonNull
    @Override
    public T onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View recyclableView = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_package_selector, parent,false);
        return this.abstractHolder(recyclableView);
    }

    public abstract void onBindViewHolder(@NonNull T holder, int position);
    protected abstract T abstractHolder(View recyclableView);

    @SuppressLint("NotifyDataSetChanged")
    @Override
    public void setEditing(boolean editing) {
        this.mIsDeleting = editing;
        this.notifyDataSetChanged();
    }

    @Override
    public boolean isEditing() {
        return mIsDeleting;
    }

    public abstract static class AbstractHolder<T> extends RecyclerView.ViewHolder {

        protected final TextView mNameTextView;
        protected final TextView mExtraNameTextView;
        protected final ColorStateList mDefaultColors;
        protected final CheckBox mRadio;
        protected final TextView mDefaultBadge;
        protected final ImageButton mDeleteButton;
        protected final Context mContext;

        public AbstractHolder(@NonNull View itemView) {
            super(itemView);

            mNameTextView = itemView.findViewById(R.id.selector_view_name);
            mExtraNameTextView = itemView.findViewById(R.id.selector_view_ext_name);
            mRadio = itemView.findViewById(R.id.selector_view_radio);
            mDefaultBadge = itemView.findViewById(R.id.selector_view_default);
            mDeleteButton = itemView.findViewById(R.id.selector_view_removebtn);
            mDefaultColors =  mExtraNameTextView.getTextColors();
            mContext = itemView.getContext();
        }

        /** Marks the row as the entry that is currently in use. */
        protected void setSelected(boolean selected) {
            itemView.setBackgroundResource(selected
                    ? R.drawable.bg_runtime_row_selected
                    : R.drawable.bg_runtime_row);
            mRadio.setChecked(selected);
            mDefaultBadge.setVisibility(selected ? View.VISIBLE : View.GONE);
        }

        public abstract void bind(T entry, int pos);
    }
}
