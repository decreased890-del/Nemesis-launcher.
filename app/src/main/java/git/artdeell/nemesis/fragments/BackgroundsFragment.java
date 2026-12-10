package git.artdeell.nemesis.fragments;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Future;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.backgrounds.BackgroundStore;
import git.artdeell.nemesis.backgrounds.LiveWallpaperCatalog;
import git.artdeell.nemesis.backgrounds.Wallpaper;
import git.artdeell.nemesis.backgrounds.WallpaperTheme;
import git.artdeell.nemesis.backgrounds.WallsflowProvider;
import git.artdeell.nemesis.modding.modpacks.imagecache.ImageReceiver;
import git.artdeell.nemesis.modding.modpacks.imagecache.ModIconCache;

/**
 * Backgrounds library: 4-column grid across Wallsflow, MotionBGs, and MoeWalls.
 * Tapping any wallpaper card downloads (if needed) and applies it immediately.
 */
public class BackgroundsFragment extends Fragment {
    public static final String TAG = "BackgroundsFragment";

    private static final int GRID_COLUMNS = 4;
    private static final int AUTO_FILL_PAGES = 3;
    private static final int MAX_PAGES = 40;
    private static final ModIconCache ICON_CACHE = new ModIconCache();

    private final List<Wallpaper> mItems = new ArrayList<>();
    private int mPage;
    private boolean mLoading;
    private boolean mLastPage;
    private int mRequestToken;
    private String mQuery = "";
    private Future<?> mLoadFuture;
    private Wallpaper mSelected;
    private boolean mDownloading;
    private Wallpaper mDownloadTarget;
    private int mDownloadPercent;

    private EditText mSearch;
    private RecyclerView mList;
    private WallpaperAdapter mAdapter;
    private TextView mStatus;
    private ProgressBar mProgress;

    public BackgroundsFragment() {
        super(R.layout.fragment_backgrounds);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mSearch = view.findViewById(R.id.backgrounds_search);
        mList = view.findViewById(R.id.backgrounds_list);
        mStatus = view.findViewById(R.id.backgrounds_status);
        mProgress = view.findViewById(R.id.backgrounds_progress);

        mAdapter = new WallpaperAdapter();
        mList.setLayoutManager(new GridLayoutManager(requireContext(), GRID_COLUMNS));
        // No cross-fade when a card updates itself: with an animator every tap and every appended
        // page re-animated the whole row, which is the flicker while scrolling with two fingers.
        mList.setItemAnimator(null);
        mList.setAdapter(mAdapter);
        mList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) loadPage(mPage + 1);
            }
        });

        mSearch.setOnEditorActionListener((v, actionId, event) -> {
            mQuery = mSearch.getText().toString();
            reload();
            mSearch.clearFocus();
            return true;
        });
        view.findViewById(R.id.backgrounds_reset).setOnClickListener(v -> reset());

        reload();
        prependCurrentBackgroundIfMissing();
    }

    private boolean containsId(String id) {
        if (id == null) return false;
        for (Wallpaper wallpaper : mItems) {
            if (id.equals(wallpaper.id)) return true;
        }
        return false;
    }

    private void prependCurrentBackgroundIfMissing() {
        Context context = requireContext();
        File current = BackgroundStore.getCurrent(context);
        if (current == null) return;
        Wallpaper applied = appliedWallpaper(current, context);
        if (applied != null && !containsId(applied.id)) {
            mItems.add(0, applied);
            mAdapter.notifyDataSetChanged();
        }
    }

    @Nullable
    private Wallpaper appliedWallpaper(File file, Context context) {
        String sourceId = BackgroundStore.getCurrentSourceId(context);
        String id = sourceId != null ? sourceId : file.getName().replaceAll("\\.[^.]+$", "");
        for (Wallpaper wallpaper : WallsflowProvider.getCatalog()) {
            if (wallpaper.id.equals(id) || BackgroundStore.sanitize(wallpaper.id).equals(id)) return wallpaper;
        }
        for (Wallpaper wallpaper : mItems) {
            if (wallpaper.id.equals(id) || BackgroundStore.sanitize(wallpaper.id).equals(id)) return wallpaper;
        }
        return null;
    }

    private void reset() {
        WallpaperTheme.clear(requireContext());
        BackgroundStore.setCurrent(requireContext(), null, null, null);
        mSelected = null;
        toast(getString(R.string.backgrounds_reset_toast));
        mAdapter.notifyDataSetChanged();
        if (getView() != null) {
            WallpaperTheme.applyToViewTree(getView(), WallpaperTheme.current(requireContext()));
        }
    }

    private void reload() {
        mRequestToken++;
        if (mLoadFuture != null) mLoadFuture.cancel(true);
        mLoadFuture = null;
        mLoading = false;
        mLastPage = false;
        mPage = 0;
        mItems.clear();
        mAdapter.notifyDataSetChanged();
        mProgress.setVisibility(View.VISIBLE);
        loadUntilFilled(1);
    }

    private void loadUntilFilled(int page) {
        final int token = mRequestToken;
        mLoadFuture = NemesisApplication.sExecutorService.submit(() -> {
            int next = page;
            for (int loaded = 0; loaded < AUTO_FILL_PAGES; loaded++) {
                if (Thread.currentThread().isInterrupted() || token != mRequestToken) return;
                final List<Wallpaper> wallpapers = fetch(next);
                if (wallpapers == null || wallpapers.isEmpty()) {
                    if (loaded == 0) {
                        Tools.runOnUiThread(() -> {
                            if (!isAdded() || token != mRequestToken) return;
                            mLoading = false;
                            mProgress.setVisibility(View.GONE);
                            showStatus(wallpapers == null ? R.string.backgrounds_error : R.string.backgrounds_no_result,
                                    wallpapers == null);
                        });
                    } else {
                        Tools.runOnUiThread(() -> {
                            if (!isAdded() || token != mRequestToken) return;
                            mLoading = false;
                            mLastPage = true;
                            mProgress.setVisibility(View.GONE);
                        });
                    }
                    return;
                }
                final int loadedPage = next;
                Tools.runOnUiThread(() -> {
                    if (!isAdded() || token != mRequestToken) return;
                    mLoading = false;
                    mPage = loadedPage;
                    mStatus.setVisibility(View.GONE);
                    mProgress.setVisibility(View.GONE);
                    int first = mItems.size();
                    for (Wallpaper wallpaper : wallpapers) {
                        if (!containsId(wallpaper.id)) mItems.add(wallpaper);
                    }
                    if (mItems.size() > first) mAdapter.notifyItemRangeInserted(first, mItems.size() - first);
                });
                next++;
                if (next > MAX_PAGES) return;
            }
        });
    }

    private List<Wallpaper> fetch(int page) {
        try {
            return LiveWallpaperCatalog.loadAll(page, mQuery);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private void loadPage(int page) {
        if (mLoading || mLastPage || page > MAX_PAGES) return;
        mLoading = true;
        final int token = mRequestToken;
        mLoadFuture = NemesisApplication.sExecutorService.submit(() -> {
            List<Wallpaper> loaded = fetch(page);
            Tools.runOnUiThread(() -> {
                if (!isAdded() || token != mRequestToken) return;
                mLoading = false;
                mLoadFuture = null;
                if (loaded == null || loaded.isEmpty()) {
                    mLastPage = true;
                    return;
                }
                int before = mItems.size();
                for (Wallpaper wallpaper : loaded) {
                    if (!containsId(wallpaper.id)) mItems.add(wallpaper);
                }
                if (mItems.size() == before) {
                    mLastPage = true;
                    return;
                }
                mPage = page;
                mAdapter.notifyItemRangeInserted(before, mItems.size() - before);
            });
        });
    }

    private void showStatus(int message, boolean error) {
        mStatus.setText(message);
        mStatus.setTextColor(getResources().getColor(error ? R.color.ui_danger : R.color.ui_text_secondary));
        mStatus.setVisibility(View.VISIBLE);
    }

    private void tapWallpaper(@NonNull Wallpaper wallpaper) {
        Wallpaper previous = mSelected;
        mSelected = wallpaper;
        notifyItemUpdated(previous);
        notifyItemUpdated(wallpaper);

        File local = BackgroundStore.findDownloadedFile(requireContext(), wallpaper.id);
        if (local != null) {
            applyLocalFile(wallpaper, local);
            return;
        }
        if (mDownloading) return;

        mDownloadTarget = wallpaper;
        mDownloadPercent = 0;
        notifyItemUpdated(wallpaper);

        NemesisApplication.sExecutorService.execute(() -> {
            try {
                if (wallpaper.videoUrl == null || wallpaper.videoUrl.trim().isEmpty()) {
                    LiveWallpaperCatalog.enrich(wallpaper);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                applyOrDownload(wallpaper);
            });
        });
    }

    private void applyLocalFile(Wallpaper wallpaper, File local) {
        if (!isAdded()) return;
        BackgroundStore.apply(requireContext().getApplicationContext(), local, wallpaper.title, wallpaper.id);
        mAdapter.notifyDataSetChanged();
        toast(getString(R.string.backgrounds_applied));
        WallpaperTheme.applyToViewTree(getView(), WallpaperTheme.current(requireContext()));
    }

    private void applyOrDownload(Wallpaper wallpaper) {
        if (wallpaper == null || !isAdded()) return;
        File existing = BackgroundStore.findDownloadedFile(requireContext(), wallpaper.id);
        if (existing != null) {
            applyLocalFile(wallpaper, existing);
            return;
        }
        String url = (wallpaper.videoUrl != null && !wallpaper.videoUrl.trim().isEmpty())
                ? wallpaper.videoUrl
                : wallpaper.stillUrl;
        if (url == null || url.trim().isEmpty()) {
            mDownloading = false;
            mDownloadTarget = null;
            notifyItemUpdated(wallpaper);
            toast(getString(R.string.backgrounds_download_failed));
            return;
        }
        final String extension = mediaExtension(url);
        mDownloading = true;
        mDownloadTarget = wallpaper;
        mDownloadPercent = 0;
        notifyItemUpdated(wallpaper);

        BackgroundStore.Callback callback = new BackgroundStore.Callback() {
            @Override
            public void onProgress(int percent) {
                if (!isAdded()) return;
                mDownloadPercent = percent;
                notifyItemUpdated(wallpaper);
            }

            @Override
            public void onDone(File file, boolean success) {
                if (!isAdded()) return;
                mDownloading = false;
                mDownloadTarget = null;
                if (!success || file == null) {
                    notifyItemUpdated(wallpaper);
                    toast(getString(R.string.backgrounds_download_failed));
                    return;
                }
                BackgroundStore.apply(requireContext().getApplicationContext(), file, wallpaper.title, wallpaper.id);
                mAdapter.notifyDataSetChanged();
                toast(getString(R.string.backgrounds_applied));
            }
        };
        BackgroundStore.download(url, wallpaper.pageUrl, wallpaper.id, extension, callback);
    }

    private void notifyItemUpdated(Wallpaper wallpaper) {
        if (wallpaper == null) return;
        int idx = mItems.indexOf(wallpaper);
        if (idx >= 0) mAdapter.notifyItemChanged(idx, WallpaperAdapter.PAYLOAD_PROGRESS);
    }

    private static String mediaExtension(String url) {
        String lower = url == null ? "" : url.toLowerCase(Locale.ROOT);
        int cut = lower.indexOf('?');
        if (cut >= 0) lower = lower.substring(0, cut);
        if (lower.endsWith(".webm")) return ".webm";
        if (lower.endsWith(".m4v")) return ".m4v";
        if (lower.endsWith(".mp4")) return ".mp4";
        if (lower.endsWith(".png")) return ".png";
        if (lower.endsWith(".webp")) return ".webp";
        return ".jpg";
    }

    private void toast(String message) {
        if (!isAdded()) return;
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (mLoadFuture != null) mLoadFuture.cancel(true);
        mLoadFuture = null;
        mLoading = false;
        mRequestToken++;
    }

    private class WallpaperAdapter extends RecyclerView.Adapter<WallpaperAdapter.Holder> {
        static final String PAYLOAD_PROGRESS = "progress";

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_background, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.bind(mItems.get(position));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position, @NonNull List<Object> payloads) {
            if (!payloads.isEmpty() && payloads.contains(PAYLOAD_PROGRESS)) {
                holder.bindStatus(mItems.get(position));
                return;
            }
            super.onBindViewHolder(holder, position, payloads);
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            private final ImageView mImage;
            private final TextView mName;
            private final ProgressBar mProgressBar;
            private final TextView mBadge;
            private ImageReceiver mReceiver;

            Holder(View view) {
                super(view);
                mImage = view.findViewById(R.id.background_item_image);
                mName = view.findViewById(R.id.background_item_name);
                mProgressBar = view.findViewById(R.id.background_item_progress);
                mBadge = view.findViewById(R.id.background_item_badge);
                view.setOnClickListener(v -> {
                    int position = getBindingAdapterPosition();
                    if (position != RecyclerView.NO_POSITION) {
                        tapWallpaper(mItems.get(position));
                    }
                });
            }

            void bindStatus(Wallpaper wallpaper) {
                itemView.setSelected(wallpaper == mSelected || BackgroundStore.isApplied(wallpaper.id));
                Context ctx = itemView.getContext();
                if (wallpaper == mDownloadTarget) {
                    mProgressBar.setVisibility(View.VISIBLE);
                    mProgressBar.setProgress(mDownloadPercent);
                    mBadge.setVisibility(View.VISIBLE);
                    mBadge.setText(getString(R.string.backgrounds_downloading, mDownloadPercent));
                } else if (BackgroundStore.isApplied(wallpaper.id)) {
                    mProgressBar.setVisibility(View.GONE);
                    mBadge.setVisibility(View.VISIBLE);
                    mBadge.setText(R.string.backgrounds_applied_badge);
                } else if (BackgroundStore.isDownloaded(ctx, wallpaper.id)) {
                    mProgressBar.setVisibility(View.GONE);
                    mBadge.setVisibility(View.VISIBLE);
                    mBadge.setText(R.string.backgrounds_saved_badge);
                } else {
                    mProgressBar.setVisibility(View.GONE);
                    mBadge.setVisibility(View.GONE);
                }
                WallpaperTheme.applyToViewTree(itemView, WallpaperTheme.current(ctx));
            }

            void bind(Wallpaper wallpaper) {
                if (mReceiver != null) {
                    ICON_CACHE.cancelImage(mReceiver);
                    mReceiver = null;
                }
                mImage.setImageDrawable(null);
                mName.setText(wallpaper.title == null ? wallpaper.id : wallpaper.title);
                bindStatus(wallpaper);
                mReceiver = bitmap -> {
                    mReceiver = null;
                    if (bitmap != null) mImage.setImageBitmap(bitmap);
                };
                ICON_CACHE.getImage(mReceiver, wallpaper.getCacheTag(), wallpaper.thumbUrl);
            }
        }
    }
}
