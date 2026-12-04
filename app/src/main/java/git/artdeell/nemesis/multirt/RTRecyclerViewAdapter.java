package git.artdeell.nemesis.multirt;

import static git.artdeell.nemesis.NemesisApplication.sExecutorService;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import git.artdeell.nemesis.Architecture;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.dialogs.PackageSelector;
import git.artdeell.nemesis.dialogs.PackageAdapter;
import git.artdeell.nemesis.prefs.LauncherPreferences;

import java.io.IOException;
import java.util.List;

public class RTRecyclerViewAdapter extends PackageAdapter<RTRecyclerViewAdapter.RTViewHolder> {
    public RTRecyclerViewAdapter(PackageSelector dialog) { super(dialog); }
    public void onBindViewHolder(@NonNull RTViewHolder holder, int position) {
        final List<Runtime> runtimes = MultiRTUtils.getRuntimes();
        holder.bind(runtimes.get(position),position);
    }
    protected RTViewHolder abstractHolder(View recyclableView) { return new RTViewHolder(recyclableView); }
    public int getItemCount() { return MultiRTUtils.getRuntimes().size(); }
    public boolean isDefaultRuntime(Runtime rt) { return rt.name.equals(LauncherPreferences.PREF_DEFAULT_RUNTIME); }

    @SuppressLint("NotifyDataSetChanged") //not a problem, given the typical size of the list
    public void setDefault(Runtime rt){
        LauncherPreferences.PREF_DEFAULT_RUNTIME = rt.name;
        LauncherPreferences.DEFAULT_PREF.edit().putString("defaultRuntime",LauncherPreferences.PREF_DEFAULT_RUNTIME).apply();
        notifyDataSetChanged();
    }

    public class RTViewHolder extends AbstractHolder<Runtime> implements View.OnClickListener {
        Runtime mCurrentRuntime;
        int mCurrentPosition;
        boolean mSelectable;

        public RTViewHolder(View itemView) {
            super(itemView);
            setupOnClickListeners();
        }

        @SuppressLint("NotifyDataSetChanged") // same as all the other ones
        private void setupOnClickListeners(){
            // Tapping the row makes the runtime the default one.
            itemView.setOnClickListener(v -> {
                if(mCurrentRuntime != null && mSelectable) {
                    setDefault(mCurrentRuntime);
                    RTRecyclerViewAdapter.this.notifyDataSetChanged();
                }
            });
            mDeleteButton.setOnClickListener(this);
        }

        public void bind(Runtime runtime, int pos) {
            mCurrentRuntime = runtime;
            mCurrentPosition = pos;
            mDeleteButton.setVisibility(View.VISIBLE);
            if(runtime.versionString != null && Tools.DEVICE_ARCHITECTURE == Architecture.archAsInt(runtime.arch)) {
                mNameTextView.setText(runtime.name.replace(".tar.xz", ""));
                mExtraNameTextView.setText(runtime.versionString);
                mExtraNameTextView.setTextColor(mDefaultColors);

                mSelectable = true;
                setSelected(isDefaultRuntime(runtime));
                return;
            }

            mSelectable = false;
            setSelected(false);

            // Problematic runtime moment, force propose deletion
            if(runtime.versionString == null){
                mExtraNameTextView.setText(R.string.multirt_runtime_corrupt);
            }else{
                mExtraNameTextView.setText(mContext.getString(R.string.multirt_runtime_incompatiblearch, runtime.arch));
            }
            mNameTextView.setText(runtime.name);
            mExtraNameTextView.setTextColor(Color.parseColor("#B3261E"));
        }

        @Override
        public void onClick(View v) {
            if (mCurrentRuntime == null) return;

            if(MultiRTUtils.getRuntimes().size() < 2) {
                new AlertDialog.Builder(mContext)
                        .setTitle(R.string.global_error)
                        .setMessage(R.string.multirt_config_removeerror_last)
                        .setPositiveButton(android.R.string.ok,(adapter, which)->adapter.dismiss())
                        .show();
                return;
            }

            sExecutorService.execute(() -> {
                try {
                    MultiRTUtils.removeRuntimeNamed(mCurrentRuntime.name);
                    mDeleteButton.post(() -> {
                        if(getBindingAdapter() != null)
                            getBindingAdapter().notifyDataSetChanged();
                    });

                } catch (IOException e) {
                    Tools.showError(itemView.getContext(), e);
                }
            });
        }
    }
}
