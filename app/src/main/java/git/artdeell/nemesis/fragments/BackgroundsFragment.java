package git.artdeell.nemesis.fragments;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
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
import java.util.concurrent.Future;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.backgrounds.BackgroundStore;
import git.artdeell.nemesis.backgrounds.Wallpaper;
import git.artdeell.nemesis.backgrounds.WallsflowProvider;
import git.artdeell.nemesis.modding.modpacks.imagecache.ImageReceiver;
import git.artdeell.nemesis.modding.modpacks.imagecache.ModIconCache;

/**
 * Backgrounds library: the live wallpapers of wallsflow.com.
 *
 * <p>The grid shows a still of every wallpaper, the preview card shows how it will look behind the
 * launcher, and the download button fetches the full size image and applies it both to the launcher
 * and to the device wallpaper.</p>
 */
public class BackgroundsFragment extends Fragment {
    public static final String TAG = "BackgroundsFragment";

    /** 176dp image + 2 * 5dp padding + 2 * 4dp margin */
    private static final int CARD_WIDTH_DP = 194;
    /** Pages requested when the grid is first opened, so a full screen is filled at once */
    private static final int AUTO_FILL_PAGES = 3;
    /** Safety valve only: paging really stops when a page comes back empty */
    private static final int MAX_PAGES = 40;
    private static final ModIconCache ICON_CACHE = new ModIconCache();

    private final List<Wallpaper> mItems = new ArrayList<>();
    private int mPage;
    private boolean mLoading;
    private boolean mLastPage;
    private int mRequestToken;
    private int mSpanCount = 4;
    private String mQuery = "";
    private Future<?> mLoadFuture;
    private Wallpaper mSelected;
    private boolean mDownloading;
    /** The wallpaper whose file is being downloaded right now, so its card can show progress */
    private Wallpaper mDownloadTarget;
    private int mDownloadPercent;
    private ImageReceiver mPreviewReceiver;

    private EditText mSearch;
    private RecyclerView mList;
    private WallpaperAdapter mAdapter;
    private TextView mStatus;
    private ProgressBar mProgress;
    private ImageView mPreview;
    private TextView mPreviewName;
    private TextView mPreviewMeta;
    private TextView mDownloadStatus;
    private ProgressBar mDownloadProgress;
    private View mDownloadButton;
    private View mOpenPageButton;
    private View mLiveBadge;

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
        mPreview = view.findViewById(R.id.backgrounds_preview);
        mPreviewName = view.findViewById(R.id.backgrounds_preview_name);
        mPreviewMeta = view.findViewById(R.id.backgrounds_preview_meta);
        mDownloadStatus = view.findViewById(R.id.backgrounds_download_status);
        mDownloadProgress = view.findViewById(R.id.backgrounds_download_progress);
        mDownloadButton = view.findViewById(R.id.backgrounds_download);
        mOpenPageButton = view.findViewById(R.id.backgrounds_open_page);
        mLiveBadge = view.findViewById(R.id.backgrounds_live_badge);

        mAdapter = new WallpaperAdapter();
        mList.setLayoutManager(new GridLayoutManager(requireContext(), mSpanCount));
        mList.setAdapter(mAdapter);
        mList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) loadPage(mPage + 1);
            }
        });
        mList.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                if (!isAdded()) return;
                int span = Math.max(1, mList.getWidth() / dp(CARD_WIDTH_DP));
                if (span == mSpanCount) return;
                mSpanCount = span;
                mList.setLayoutManager(new GridLayoutManager(requireContext(), mSpanCount));
            }
        });

        mSearch.setOnEditorActionListener((v, actionId, event) -> {
            mQuery = mSearch.getText().toString();
            reload();
            mSearch.clearFocus();
            return false;
        });
        mDownloadButton.setOnClickListener(v -> download());
        mOpenPageButton.setOnClickListener(v -> {
            if (mSelected == null) return;
            try {
                startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        Uri.parse(mSelected.pageUrl)));
            } catch (Exception e) {
                Tools.showErrorRemote(e);
            }
        });
        view.findViewById(R.id.backgrounds_reset).setOnClickListener(v -> reset());

        reload();
        showCurrentBackground();
    }

    private boolean containsId(String id) {
        if (id == null) return false;
        for (Wallpaper wallpaper : mItems) {
            if (id.equals(wallpaper.id)) return true;
        }
        return false;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    /** Puts the applied background on the preview, so it is obvious what is in use. */
    private void showCurrentBackground() {
        File current = BackgroundStore.getCurrent();
        if (current == null) return;
        // Put the applied background first in the grid, so it is one tap away from being re-applied.
        Wallpaper applied = appliedWallpaper(current);
        if (applied != null && !mItems.contains(applied)) {
            mItems.add(0, applied);
            mAdapter.notifyDataSetChanged();
        }
        final String title = BackgroundStore.getCurrentTitle();
        NemesisApplication.sExecutorService.execute(() -> {
            Bitmap bitmap = BitmapFactory.decodeFile(current.getAbsolutePath());
            if (bitmap == null) return;
            Tools.runOnUiThread(() -> {
                if (!isAdded() || mSelected != null) {
                    bitmap.recycle();
                    return;
                }
                mPreview.setImageBitmap(bitmap);
                mPreviewName.setText(title == null ? getString(R.string.backgrounds_current) : title);
                mPreviewMeta.setVisibility(View.GONE);
            });
        });
    }

    /** @return the wallpaper of the library that produced the applied file, or null */
    private Wallpaper appliedWallpaper(File file) {
        String id = file.getName().replaceAll("\\.[^.]+$", "");
        for (Wallpaper wallpaper : WallsflowProvider.getCatalog()) {
            if (wallpaper.id.equals(id)) return wallpaper;
        }
        for (Wallpaper wallpaper : mItems) {
            if (wallpaper.id.equals(id)) return wallpaper;
        }
        return null;
    }

    private void reset() {
        BackgroundStore.setCurrent(requireContext(), null, null, null);
        mPreview.setImageResource(R.drawable.bg_home_hero);
        mPreviewName.setText(R.string.backgrounds_select_hint);
        mPreviewMeta.setVisibility(View.GONE);
        select(null);
        toast(getString(R.string.backgrounds_reset_toast));
        mAdapter.notifyDataSetChanged();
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
        select(null);
        loadUntilFilled(1);
    }

    /** Fills the first screen; a page of the site is smaller than the grid of a tablet. */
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
                    for (Wallpaper wallpaper : wallpapers) {
                        if (!containsId(wallpaper.id)) mItems.add(wallpaper);
                    }
                    mAdapter.notifyDataSetChanged();
                });
                next++;
                if (next > MAX_PAGES) return;
            }
        });
    }

    private List<Wallpaper> fetch(int page) {
        try {
            return new WallsflowProvider().load(page, mQuery);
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
                // A page may repeat cards that are already in the grid; only new ones are added.
                int before = mItems.size();
                for (Wallpaper wallpaper : loaded) {
                    if (!containsId(wallpaper.id)) mItems.add(wallpaper);
                }
                if (mItems.size() == before) {
                    mLastPage = true;
                    return;
                }
                mPage = page;
                mAdapter.notifyDataSetChanged();
            });
        });
    }

    private void showStatus(int message, boolean error) {
        mStatus.setText(message);
        mStatus.setTextColor(getResources().getColor(error ? R.color.ui_danger : R.color.ui_text_secondary));
        mStatus.setVisibility(View.VISIBLE);
    }

    private void select(Wallpaper wallpaper) {
        Wallpaper previous = mSelected;
        mSelected = wallpaper;
        notifyItemUpdated(previous);
        notifyItemUpdated(wallpaper);
        if (mPreviewReceiver != null) {
            ICON_CACHE.cancelImage(mPreviewReceiver);
            mPreviewReceiver = null;
        }
        mDownloadProgress.setVisibility(View.GONE);
        mDownloadStatus.setVisibility(View.GONE);
        if (wallpaper == null) {
            mDownloadButton.setEnabled(false);
            mOpenPageButton.setVisibility(View.GONE);
            mLiveBadge.setVisibility(View.GONE);
            return;
        }
        mPreviewName.setText(wallpaper.title == null ? wallpaper.id : wallpaper.title);
        mOpenPageButton.setVisibility(View.VISIBLE);
        // Say live as soon as it is known; loadDetails confirms it for the cards that need a page.
        mLiveBadge.setVisibility(wallpaper.videoUrl != null ? View.VISIBLE : View.GONE);
        updateMeta(wallpaper);
        mPreview.setImageDrawable(null);
        if (wallpaper.stillUrl != null) {
            mPreviewReceiver = bitmap -> {
                mPreviewReceiver = null;
                if (bitmap != null && mSelected == wallpaper) mPreview.setImageBitmap(bitmap);
            };
            ICON_CACHE.getImage(mPreviewReceiver, "wall_preview_" + wallpaper.id, wallpaper.stillUrl);
        }
        // The button waits for the details of the wallpaper: the download is only offered once the
        // file size and the resolution are known.
        mDownloadButton.setEnabled(false);
        loadDetails(wallpaper);
    }

    private void updateMeta(Wallpaper wallpaper) {
        if (wallpaper.resolution == null && wallpaper.fileSize == null) {
            mPreviewMeta.setVisibility(View.GONE);
            return;
        }
        String resolution = wallpaper.resolution == null ? "" : wallpaper.resolution;
        String size = wallpaper.fileSize == null ? "" : wallpaper.fileSize;
        String text;
        if (!resolution.isEmpty() && !size.isEmpty()) text = getString(R.string.backgrounds_meta, resolution, size);
        else text = resolution + size;
        mPreviewMeta.setText(text);
        mPreviewMeta.setVisibility(View.VISIBLE);
    }

    /** Reads resolution, publisher and file size of the selected wallpaper. */
    private void loadDetails(Wallpaper wallpaper) {
        mDownloadStatus.setText(R.string.backgrounds_detail_hint);
        mDownloadStatus.setVisibility(View.VISIBLE);
        NemesisApplication.sExecutorService.execute(() -> {
            boolean enrichFailed = false;
            try {
                if (wallpaper.videoUrl == null) WallsflowProvider.enrich(wallpaper);
            } catch (Exception e) {
                enrichFailed = true;
                e.printStackTrace();
            }
            final boolean noVideo = !enrichFailed && (wallpaper.videoUrl == null || wallpaper.videoUrl.trim().isEmpty());
            Tools.runOnUiThread(() -> {
                if (!isAdded() || mSelected != wallpaper) return;
                if (noVideo && !BackgroundStore.isApplied(wallpaper.id)) {
                    int idx = mItems.indexOf(wallpaper);
                    if (idx >= 0) {
                        mItems.remove(idx);
                        mAdapter.notifyItemRemoved(idx);
                        if (!mItems.isEmpty()) {
                            select(mItems.get(Math.min(idx, mItems.size() - 1)));
                        } else {
                            select(null);
                        }
                        return;
                    }
                }
                updateMeta(wallpaper);
                TextView badge = mLiveBadge.findViewById(R.id.backgrounds_live_badge_text);
                boolean live = wallpaper.videoUrl != null && !wallpaper.videoUrl.trim().isEmpty();
                badge.setText(live ? R.string.backgrounds_live : R.string.backgrounds_still);
                mLiveBadge.setVisibility(View.VISIBLE);
                mDownloadButton.setEnabled(live);
                if (live) {
                    mDownloadStatus.setVisibility(View.GONE);
                } else {
                    mDownloadStatus.setText(R.string.backgrounds_not_animated);
                    mDownloadStatus.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private void download() {
        final Wallpaper wallpaper = mSelected;
        if (wallpaper == null || mDownloading) return;
        // Only animated videos may be applied from this live-wallpaper library. A still preview
        // can look like a wallpaper, but it is not a playable animation and must never be applied.
        if (wallpaper.videoUrl == null || wallpaper.videoUrl.trim().isEmpty()) {
            mDownloadStatus.setText(R.string.backgrounds_not_animated);
            mDownloadStatus.setVisibility(View.VISIBLE);
            return;
        }
        String url = wallpaper.videoUrl;
        final String extension = videoExtension(url);
        mDownloading = true;
        mDownloadTarget = wallpaper;
        mDownloadPercent = 0;
        notifyItemUpdated(wallpaper);
        mDownloadButton.setEnabled(false);
        mDownloadStatus.setVisibility(View.VISIBLE);
        mDownloadStatus.setText(R.string.backgrounds_downloading);
        mDownloadProgress.setProgress(0);
        mDownloadProgress.setVisibility(View.VISIBLE);
        BackgroundStore.Callback callback = new BackgroundStore.Callback() {
            @Override
            public void onProgress(int percent) {
                if (!isAdded()) return;
                mDownloadPercent = percent;
                int idx = mItems.indexOf(wallpaper);
                if (idx >= 0) mAdapter.notifyItemChanged(idx, WallpaperAdapter.PAYLOAD_PROGRESS);
                if (mSelected != wallpaper) return;
                mDownloadProgress.setProgress(percent);
                mDownloadStatus.setText(getString(R.string.backgrounds_downloading, percent));
            }

            @Override
            public void onDone(File file, boolean success) {
                if (!isAdded()) return;
                mDownloading = false;
                mDownloadTarget = null;
                notifyItemUpdated(wallpaper);
                mDownloadProgress.setVisibility(View.GONE);
                if (!success || file == null) {
                    mDownloadStatus.setText(R.string.backgrounds_download_failed);
                    mDownloadButton.setEnabled(true);
                    return;
                }
                mDownloadStatus.setText(R.string.backgrounds_applying);
                showPreview(file);
                BackgroundStore.apply(requireContext().getApplicationContext(), file, wallpaper.title, wallpaper.id);
                notifyItemUpdated(wallpaper);
                mDownloadStatus.setText(R.string.backgrounds_applied);
                toast(getString(R.string.backgrounds_applied));
                mDownloadButton.setEnabled(true);
            }
        };
        BackgroundStore.download(url, wallpaper.id, extension, callback);
    }

    private void notifyItemUpdated(Wallpaper wallpaper) {
        int idx = mItems.indexOf(wallpaper);
        if (idx >= 0) mAdapter.notifyItemChanged(idx, WallpaperAdapter.PAYLOAD_PROGRESS);
    }

    /** @return the extension of a remote video URL. */
    private static String videoExtension(String url) {
        String lower = url == null ? "" : url.toLowerCase(java.util.Locale.ROOT);
        int cut = lower.indexOf('?');
        if (cut >= 0) lower = lower.substring(0, cut);
        if (lower.endsWith(".webm")) return ".webm";
        if (lower.endsWith(".m4v")) return ".m4v";
        return ".mp4";
    }

    /** Shows the downloaded file exactly as it is, so the preview is the applied background. */
    private void showPreview(File file) {
        String name = file.getName().toLowerCase(java.util.Locale.ROOT);
        if (name.endsWith(".mp4") || name.endsWith(".webm") || name.endsWith(".m4v")) {
            NemesisApplication.sExecutorService.execute(() -> {
                android.media.MediaMetadataRetriever retriever = new android.media.MediaMetadataRetriever();
                Bitmap frame = null;
                try {
                    retriever.setDataSource(file.getAbsolutePath());
                    frame = retriever.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                } catch (RuntimeException ignored) {
                } finally {
                    try { retriever.release(); } catch (RuntimeException ignored) {}
                }
                if (frame == null) return;
                final Bitmap poster = frame;
                Tools.runOnUiThread(() -> {
                    if (!isAdded()) {
                        poster.recycle();
                        return;
                    }
                    mPreview.setImageBitmap(poster);
                });
            });
            return;
        }
        NemesisApplication.sExecutorService.execute(() -> {
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bitmap == null) return;
            Tools.runOnUiThread(() -> {
                if (!isAdded()) {
                    bitmap.recycle();
                    return;
                }
                mPreview.setImageBitmap(bitmap);
            });
        });
    }

    private void toast(String message) {
        if (!isAdded()) return;
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (mPreviewReceiver != null) ICON_CACHE.cancelImage(mPreviewReceiver);
        mPreviewReceiver = null;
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
            private final ProgressBar mProgress;
            private final TextView mBadge;
            private ImageReceiver mReceiver;

            Holder(View view) {
                super(view);
                mImage = view.findViewById(R.id.background_item_image);
                mName = view.findViewById(R.id.background_item_name);
                mProgress = view.findViewById(R.id.background_item_progress);
                mBadge = view.findViewById(R.id.background_item_badge);
                view.setOnClickListener(v -> {
                    int position = getBindingAdapterPosition();
                    if (position != RecyclerView.NO_POSITION) select(mItems.get(position));
                });
            }

            void bindStatus(Wallpaper wallpaper) {
                itemView.setSelected(wallpaper == mSelected);
                // The download of this wallpaper is running: show it on its own card.
                if (wallpaper == mDownloadTarget && mDownloading) {
                    mProgress.setVisibility(View.VISIBLE);
                    mProgress.setProgress(mDownloadPercent);
                    mBadge.setVisibility(View.VISIBLE);
                    mBadge.setText(getString(R.string.backgrounds_downloading, mDownloadPercent));
                } else if (wallpaper == mSelected && BackgroundStore.isApplied(wallpaper.id)) {
                    mProgress.setVisibility(View.GONE);
                    mBadge.setVisibility(View.VISIBLE);
                    mBadge.setText(R.string.backgrounds_live);
                } else {
                    mProgress.setVisibility(View.GONE);
                    mBadge.setVisibility(View.GONE);
                }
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
