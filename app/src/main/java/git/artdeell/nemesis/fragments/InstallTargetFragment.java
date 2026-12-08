package git.artdeell.nemesis.fragments;

import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kdt.mcgui.ProgressLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.backgrounds.WallpaperTheme;
import git.artdeell.nemesis.instances.Instance;
import git.artdeell.nemesis.instances.InstanceIconProvider;
import git.artdeell.nemesis.instances.Instances;
import git.artdeell.nemesis.modding.modpacks.api.ContentInstaller;
import git.artdeell.nemesis.modding.modpacks.models.Constants;
import git.artdeell.nemesis.modding.modpacks.models.ModDetail;
import git.artdeell.nemesis.modding.modpacks.models.ModItem;
import git.artdeell.nemesis.rust.RustClientManager;
import git.artdeell.nemesis.utils.lifecycle.ContextExecutor;

/**
 * The step between picking a version and downloading it: every instance is listed with its
 * logo and name, the user ticks one, and the Download button installs the chosen version there.
 * In Rust mode (or for Sunrise registry items) the only target is the Rust Edition.
 */
public class InstallTargetFragment extends Fragment {
    public static final String TAG = "InstallTargetFragment";

    private static ModItem sPendingItem;
    private static ModDetail sPendingDetail;
    private static int sPendingVersionIndex;

    public static void open(FragmentActivity activity, ModItem item, ModDetail detail, int versionIndex) {
        sPendingItem = item;
        sPendingDetail = detail;
        sPendingVersionIndex = versionIndex;
        Tools.swapFragment(activity, InstallTargetFragment.class, TAG, null);
    }

    private static final class Target {
        final String name;
        final String meta;
        final Drawable icon;
        /** null marks the synthetic Rust Edition row */
        final Instance instance;
        final boolean rust;

        Target(String name, String meta, Drawable icon, Instance instance, boolean rust) {
            this.name = name;
            this.meta = meta;
            this.icon = icon;
            this.instance = instance;
            this.rust = rust;
        }
    }

    private ModItem mItem;
    private ModDetail mDetail;
    private int mVersionIndex;

    private final List<Target> mTargets = new ArrayList<>();
    private int mSelection = -1;
    private TargetAdapter mAdapter;

    private RecyclerView mList;
    private TextView mEmpty;
    private Button mDownload;

    public InstallTargetFragment() {
        super(R.layout.fragment_install_target);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mItem = sPendingItem;
        mDetail = sPendingDetail;
        mVersionIndex = sPendingVersionIndex;
        sPendingItem = null;
        sPendingDetail = null;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (mItem == null) {
            getParentFragmentManager().popBackStack();
            return;
        }
        ((TextView) view.findViewById(R.id.install_target_title)).setText(R.string.install_target_title);
        ((TextView) view.findViewById(R.id.install_target_summary)).setText(summaryText());
        view.findViewById(R.id.install_target_back).setOnClickListener(v ->
                Tools.removeCurrentFragment(requireActivity()));

        mList = view.findViewById(R.id.install_target_list);
        mEmpty = view.findViewById(R.id.install_target_empty);
        mDownload = view.findViewById(R.id.install_target_download);
        mAdapter = new TargetAdapter();
        mList.setLayoutManager(new LinearLayoutManager(requireContext()));
        mList.setAdapter(mAdapter);
        mDownload.setOnClickListener(v -> startInstall());
        mDownload.setEnabled(false);

        // Loading the instances and decoding their icons off the main thread; capture everything the
        // background thread needs up front so a detached fragment cannot crash it
        final android.content.Context app = requireContext().getApplicationContext();
        final android.content.res.Resources res = app.getResources();
        NemesisApplication.sExecutorService.execute(() -> {
            List<Target> targets = loadTargets(app, res);
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                mTargets.clear();
                mTargets.addAll(targets);
                mSelection = defaultSelection();
                boolean hasTargets = !mTargets.isEmpty();
                mList.setVisibility(hasTargets ? View.VISIBLE : View.GONE);
                mEmpty.setVisibility(hasTargets ? View.GONE : View.VISIBLE);
                mDownload.setEnabled(hasTargets);
                mAdapter.notifyDataSetChanged();
            });
        });
        WallpaperTheme.applyToViewTree(getView(), WallpaperTheme.current(requireContext()));
    }

    /** "Sodium · 0.6.5" style summary of what is being installed. */
    private String summaryText() {
        StringBuilder builder = new StringBuilder(mItem.title == null ? "Mod" : mItem.title);
        String versionName = null;
        if (mDetail != null && mDetail.versionNames != null && mVersionIndex >= 0
                && mVersionIndex < mDetail.versionNames.length) {
            versionName = mDetail.versionNames[mVersionIndex];
        }
        if (versionName != null && !versionName.isEmpty()) {
            builder.append(" · ").append(versionName);
        }
        return builder.toString();
    }

    private List<Target> loadTargets(android.content.Context app, android.content.res.Resources res) {
        List<Target> targets = new ArrayList<>();
        boolean rustMode = RustClientManager.isRustMode(app)
                || mItem.apiSource == Constants.SOURCE_SUNRISE;
        if (rustMode) {
            Drawable icon = androidx.core.content.ContextCompat.getDrawable(
                    app, R.drawable.ic_nav_rust);
            targets.add(new Target(res.getString(R.string.install_target_rust_name),
                    res.getString(R.string.install_target_rust_meta), icon, null, true));
            return targets;
        }
        List<Instance> instances;
        Instance selected = null;
        try {
            instances = Instances.loadAllInstances();
        } catch (Throwable t) {
            instances = new ArrayList<>();
        }
        try {
            selected = Instances.loadSelectedInstance();
        } catch (Throwable ignored) {}
        mSelectedRoot = selected != null && selected.getInstanceRoot() != null
                ? selected.getInstanceRoot().getName() : null;
        for (Instance instance : instances) {
            String name = Tools.validOrNullString(instance.name);
            String version = Tools.validOrNullString(instance.versionId);
            String loader = detectLoader(instance);
            StringBuilder meta = new StringBuilder();
            if (version != null) meta.append(version);
            if (loader != null) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(loader);
            }
            Drawable icon = null;
            try {
                icon = InstanceIconProvider.fetchIcon(res, instance);
            } catch (Throwable ignored) {}
            targets.add(new Target(
                    name != null ? name : (version != null ? version : "Instance"),
                    meta.toString(), icon, instance, false));
        }
        return targets;
    }

    private String mSelectedRoot;

    /** Pre-ticks the currently selected instance when it is in the list. */
    private int defaultSelection() {
        if (mTargets.isEmpty()) return -1;
        if (mTargets.size() == 1) return 0;
        if (mSelectedRoot != null) {
            for (int i = 0; i < mTargets.size(); i++) {
                Instance inst = mTargets.get(i).instance;
                if (inst != null && inst.getInstanceRoot() != null
                        && mSelectedRoot.equals(inst.getInstanceRoot().getName())) {
                    return i;
                }
            }
        }
        return 0;
    }

    private void startInstall() {
        if (mSelection < 0 || mSelection >= mTargets.size()) return;
        if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        Target target = mTargets.get(mSelection);
        final Instance javaTarget = target.rust ? null : target.instance;
        final ModItem item = mItem;
        final ModDetail detail = mDetail;
        final int versionIndex = mVersionIndex;
        final android.content.Context app = requireContext().getApplicationContext();
        // Everything that needs the fragment has to happen before dismissing it: once the
        // picker is popped the fragment is detached and requireContext()/getString() throw.
        Toast.makeText(app,
                app.getString(R.string.install_target_download_toast, item.title),
                Toast.LENGTH_SHORT).show();
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
        ProgressLayout.setTitle(ProgressLayout.INSTALL_MODPACK, item.title);
        // Back out of the picker once the download is running: the progress card takes over
        dismissFromBackStack();

        NemesisApplication.sExecutorService.execute(() -> {
            try {
                String dest = ContentInstaller.installIntoTarget(app, javaTarget, detail, versionIndex);
                ContextExecutor.executeActivity(activity -> Toast.makeText(activity,
                        activity.getString(R.string.content_install_toast_success, dest),
                        Toast.LENGTH_SHORT).show());
            } catch (git.artdeell.nemesis.downloader.DownloadCancelledException e) {
                // cancelled by the user: nothing to report
            } catch (ContentInstaller.NoInstanceException e) {
                ContextExecutor.executeActivity(activity -> Toast.makeText(activity,
                        R.string.content_install_no_instance, Toast.LENGTH_LONG).show());
            } catch (Throwable t) {
                git.artdeell.nemesis.Tools.showErrorRemote(app,
                        R.string.content_install_download_failed,
                        t instanceof Exception ? (Exception) t : new Exception(t));
            } finally {
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
            }
        });
    }

    /** Pops this screen and the version list below it, landing back on the mod detail screen. */
    private void dismissFromBackStack() {
        androidx.fragment.app.FragmentManager fm = getParentFragmentManager();
        boolean popped = fm.popBackStackImmediate(
                ModpackVersionsFragment.class.getName(),
                androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE);
        if (!popped && isAdded()) Tools.removeCurrentFragment(requireActivity());
    }

    private static String detectLoader(@Nullable Instance instance) {
        if (instance == null || instance.getInstanceRoot() == null) return "Vanilla";
        File root = instance.getInstanceRoot();
        if (new File(root, "libraries/net/fabricmc/fabric-loader").exists()) return "Fabric";
        if (new File(root, "libraries/net/neoforged/neoforge").exists()) return "NeoForge";
        if (new File(root, "libraries/net/minecraftforge/forge").exists()) return "Forge";
        if (new File(root, "libraries/org/quiltmc/quilt-loader").exists()) return "Quilt";
        return "Vanilla";
    }

    private final class TargetAdapter extends RecyclerView.Adapter<TargetAdapter.Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View row = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_install_target, parent, false);
            return new Holder(row);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Target target = mTargets.get(position);
            boolean ticked = position == mSelection;
            holder.name.setText(target.name);
            holder.meta.setText(target.meta);
            if (target.icon != null) {
                holder.icon.setImageDrawable(target.icon);
                holder.icon.setImageTintList(null);
                holder.icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
                holder.icon.setPadding(0, 0, 0, 0);
            } else {
                holder.icon.setImageResource(target.rust ? R.drawable.ic_nav_rust : R.drawable.ic_nav_instances);
                holder.icon.setImageTintList(android.content.res.ColorStateList.valueOf(
                        getResources().getColor(R.color.ui_text_secondary)));
                holder.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int pad = Math.round(5 * getResources().getDisplayMetrics().density);
                holder.icon.setPadding(pad, pad, pad, pad);
            }
            holder.check.setChecked(ticked);
            holder.itemView.setBackgroundResource(ticked
                    ? R.drawable.bg_runtime_row_selected : R.drawable.bg_runtime_row);
            holder.itemView.setOnClickListener(v -> {
                int adapterPosition = holder.getAdapterPosition();
                if (adapterPosition == RecyclerView.NO_POSITION || adapterPosition == mSelection) return;
                int previous = mSelection;
                mSelection = adapterPosition;
                notifyItemChanged(previous);
                notifyItemChanged(mSelection);
            });
        }

        @Override
        public int getItemCount() {
            return mTargets.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ImageView icon;
            final TextView name, meta;
            final android.widget.CheckBox check;

            Holder(@NonNull View itemView) {
                super(itemView);
                icon = itemView.findViewById(R.id.target_icon);
                name = itemView.findViewById(R.id.target_name);
                meta = itemView.findViewById(R.id.target_meta);
                check = itemView.findViewById(R.id.target_check);
            }
        }
    }
}
