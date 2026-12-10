package git.artdeell.nemesis.modding.modpacks;

import android.annotation.SuppressLint;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.Future;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.backgrounds.WallpaperTheme;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.modding.modpacks.api.ModpackApi;
import git.artdeell.nemesis.modding.modpacks.imagecache.AnimatedIconLoader;
import git.artdeell.nemesis.modding.modpacks.imagecache.ImageReceiver;
import git.artdeell.nemesis.modding.modpacks.imagecache.ModIconCache;
import git.artdeell.nemesis.modding.modpacks.models.Constants;
import git.artdeell.nemesis.modding.modpacks.models.ModItem;
import git.artdeell.nemesis.modding.modpacks.models.SearchFilters;
import git.artdeell.nemesis.modding.modpacks.models.SearchResult;
import git.artdeell.nemesis.progresskeeper.TaskCountListener;

/** Grid of mod(pack) cards with paging. */
public class ModItemAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> implements TaskCountListener {
    private static final ModItem[] MOD_ITEMS_EMPTY = new ModItem[0];
    private static final int VIEW_TYPE_MOD_ITEM = 0;
    public static final int VIEW_TYPE_LOADING = 1;
    public static final int SOURCE_ALL = -1;

    /* This my seem horribly inefficient but it is in fact the most efficient way without effectively writing a weak collection from scratch */
    private final Set<ViewHolder> mViewHolderSet = Collections.newSetFromMap(new WeakHashMap<>());
    private final ModIconCache mIconCache = new ModIconCache();
    private final SearchResultCallback mSearchResultCallback;
    private final ItemCallback mItemCallback;
    private final List<ModItem> mVisibleItems = new ArrayList<>();
    private ModItem[] mModItems = MOD_ITEMS_EMPTY;
    private final ModpackApi mModpackApi;
    private final float mCornerRadius;

    private Future<?> mTaskInProgress;
    private SearchFilters mSearchFilters;
    private SearchResult mCurrentResult;
    private boolean mLastPage;
    private boolean mTasksRunning;
    private int mSourceFilter = SOURCE_ALL;

    public ModItemAdapter(Resources resources, ModpackApi api, SearchResultCallback callback,
                          ItemCallback itemCallback) {
        mCornerRadius = 5 * resources.getDisplayMetrics().density;
        mModpackApi = api;
        mSearchResultCallback = callback;
        mItemCallback = itemCallback;
    }

    public void performSearchQuery(SearchFilters searchFilters) {
        if(mTaskInProgress != null) {
            mTaskInProgress.cancel(true);
            mTaskInProgress = null;
        }
        // The query runs in the background: keep a snapshot so the ui can keep editing its filters
        this.mSearchFilters = searchFilters.copy();
        this.mLastPage = false;
        mTaskInProgress = new SelfReferencingFuture(new SearchApiTask(mSearchFilters, null))
                .startOnExecutor(NemesisApplication.sExecutorService);
    }

    /** Cancels any in-flight query and shows an empty grid (used when a tab has nothing to list). */
    @SuppressLint("NotifyDataSetChanged")
    public void clearResults() {
        if (mTaskInProgress != null) {
            mTaskInProgress.cancel(true);
            mTaskInProgress = null;
        }
        mModItems = MOD_ITEMS_EMPTY;
        mVisibleItems.clear();
        notifyDataSetChanged();
    }

    /** Show results of a single api only, or every source with {@link #SOURCE_ALL} */
    @SuppressLint("NotifyDataSetChanged")
    public void setSourceFilter(int source) {
        if(mSourceFilter == source) return;
        mSourceFilter = source;
        rebuildVisibleItems();
        notifyDataSetChanged();
    }

    private void rebuildVisibleItems() {
        mVisibleItems.clear();
        for(ModItem item : mModItems) {
            if(mSourceFilter == SOURCE_ALL || item.apiSource == mSourceFilter) {
                mVisibleItems.add(item);
            }
        }
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup viewGroup, int viewType) {
        LayoutInflater layoutInflater = LayoutInflater.from(viewGroup.getContext());
        View view;
        switch (viewType) {
            case VIEW_TYPE_MOD_ITEM:
                view = layoutInflater.inflate(R.layout.view_mod, viewGroup, false);
                WallpaperTheme.applyToViewTree(view, WallpaperTheme.current(viewGroup.getContext()));
                return new ViewHolder(view);
            case VIEW_TYPE_LOADING:
                view = layoutInflater.inflate(R.layout.view_loading, viewGroup, false);
                return new LoadingViewHolder(view);
            default:
                throw new RuntimeException("Unimplemented view type!");
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        switch (getItemViewType(position)) {
            case VIEW_TYPE_MOD_ITEM:
                ((ViewHolder)holder).bind(mVisibleItems.get(position));
                break;
            case VIEW_TYPE_LOADING:
                loadMoreResults();
                break;
            default:
                throw new RuntimeException("Unimplemented view type!");
        }
    }

    @Override
    public int getItemCount() {
        if(mLastPage || mVisibleItems.isEmpty()) return mVisibleItems.size();
        return mVisibleItems.size()+1;
    }

    private void loadMoreResults() {
        if(mTaskInProgress != null) return;
        mTaskInProgress = new SelfReferencingFuture(new SearchApiTask(mSearchFilters, mCurrentResult))
                .startOnExecutor(NemesisApplication.sExecutorService);
    }

    @Override
    public int getItemViewType(int position) {
        if(position < mVisibleItems.size()) return VIEW_TYPE_MOD_ITEM;
        return VIEW_TYPE_LOADING;
    }

    @Override
    public boolean onUpdateTaskCount(int taskCount) {
        Tools.runOnUiThread(()->{
            mTasksRunning = taskCount != 0;
            for(ViewHolder viewHolder : mViewHolderSet) {
                viewHolder.updateInstallButtonState();
            }
        });
        return false;
    }

    /** Card of a single mod(pack) */
    public class ViewHolder extends RecyclerView.ViewHolder {
        private final TextView mTitle, mAuthor, mLoaderChip, mStats;
        private final ImageView mIconView;
        private final Button mInstallButton;
        private ImageReceiver mImageReceiver;

        public ViewHolder(View view) {
            super(view);
            mViewHolderSet.add(this);
            mTitle = view.findViewById(R.id.mod_title_textview);
            mAuthor = view.findViewById(R.id.mod_body_textview);
            mLoaderChip = view.findViewById(R.id.mod_loader_chip);
            mStats = view.findViewById(R.id.mod_stats_textview);
            mIconView = view.findViewById(R.id.mod_thumbnail_imageview);
            mInstallButton = view.findViewById(R.id.mod_install_button);
        }

        void bind(ModItem item) {
            if(mImageReceiver != null) {
                mIconCache.cancelImage(mImageReceiver);
                mImageReceiver = null;
            }
            mIconView.setImageDrawable(null);
            mIconView.setTag(item.getIconCacheTag());
            // Mod logos are often animated gifs or webps. BitmapFactory only hands out the first
            // frame, so an animated cached file is played as a drawable instead of a still bitmap.
            AnimatedIconLoader.play(mIconView, item.getIconCacheTag());
            mImageReceiver = bm -> {
                mImageReceiver = null;
                if(bm == null) return;
                // The animated path replaced this drawable already, do not overwrite it.
                if(mIconView.getDrawable() instanceof android.graphics.drawable.AnimatedImageDrawable) return;
                RoundedBitmapDrawable drawable = RoundedBitmapDrawableFactory.create(mIconView.getResources(), bm);
                drawable.setCornerRadius(mCornerRadius);
                mIconView.setImageDrawable(drawable);
            };
            mIconCache.getImage(mImageReceiver, item.getIconCacheTag(), item.imageUrl);

            mTitle.setText(item.title);
            String author = item.author == null || item.author.isEmpty() ? item.description : item.author;
            mAuthor.setText(author == null ? "" : author);

            if(item.loader == null || item.loader.isEmpty()) {
                mLoaderChip.setVisibility(View.GONE);
            }else {
                mLoaderChip.setVisibility(View.VISIBLE);
                mLoaderChip.setText(item.loader);
                // Fabric and Quilt get the green chip, like the design does
                mLoaderChip.setSelected("Fabric".equals(item.loader) || "Quilt".equals(item.loader));
            }

            StringBuilder stats = new StringBuilder();
            if(item.modCount > 0) {
                stats.append("• ").append(ModpackFormat.formatCount(item.modCount));
                if(ModpackFormat.isRounded(item.modCount)) stats.append('+');
                stats.append(" Mods");
            }
            if(item.downloads > 0) {
                if(stats.length() != 0) stats.append("  ");
                stats.append("• ").append(ModpackFormat.formatCount(item.downloads));
                if(ModpackFormat.isRounded(item.downloads)) stats.append('+');
                stats.append(" Downloads");
            }
            mStats.setText(stats);

            itemView.setOnClickListener(v -> mItemCallback.onModItemClicked(item));
            mInstallButton.setOnClickListener(v -> mItemCallback.onModItemInstallClicked(item));
            updateInstallButtonState();
        }

        void updateInstallButtonState() {
            mInstallButton.setEnabled(!mTasksRunning);
        }
    }

    /** The view holder used to hold the progress bar at the end of the list */
    private static class LoadingViewHolder extends RecyclerView.ViewHolder {
        public LoadingViewHolder(View view) {
            super(view);
        }
    }

    private class SearchApiTask implements SelfReferencingFuture.FutureInterface {
        private final SearchFilters mSearchFilters;
        private final SearchResult mPreviousResult;

        private SearchApiTask(SearchFilters searchFilters, SearchResult previousResult) {
            mSearchFilters = searchFilters;
            mPreviousResult = previousResult;
        }

        @SuppressLint("NotifyDataSetChanged")
        @Override
        public void run(Future<?> myFuture) {
            SearchResult result = mModpackApi.searchMod(mSearchFilters, mPreviousResult);
            ModItem[] resultModItems = result != null ? result.results : null;
            if(resultModItems != null && resultModItems.length != 0 && mPreviousResult != null) {
                ModItem[] newModItems = new ModItem[resultModItems.length + mModItems.length];
                System.arraycopy(mModItems, 0, newModItems, 0, mModItems.length);
                System.arraycopy(resultModItems, 0, newModItems, mModItems.length, resultModItems.length);
                resultModItems = newModItems;
            }
            ModItem[] finalModItems = resultModItems;
            Tools.runOnUiThread(() -> {
                if(myFuture.isCancelled()) return;
                mTaskInProgress = null;
                if(finalModItems == null) {
                    mSearchResultCallback.onSearchError(SearchResultCallback.ERROR_INTERNAL);
                }else if(finalModItems.length == 0) {
                    if(mPreviousResult != null) {
                        mLastPage = true;
                        notifyDataSetChanged();
                        mSearchResultCallback.onSearchFinished();
                        return;
                    }
                    mSearchResultCallback.onSearchError(SearchResultCallback.ERROR_NO_RESULTS);
                }else{
                    mSearchResultCallback.onSearchFinished();
                }
                mCurrentResult = result;
                if(finalModItems == null) {
                    mModItems = MOD_ITEMS_EMPTY;
                }else {
                    mModItems = finalModItems;
                }
                rebuildVisibleItems();
                notifyDataSetChanged();
            });
        }
    }

    public interface SearchResultCallback {
        int ERROR_INTERNAL = 0;
        int ERROR_NO_RESULTS = 1;
        void onSearchFinished();
        void onSearchError(int error);
    }

    /** Card interactions */
    public interface ItemCallback {
        void onModItemClicked(ModItem item);
        void onModItemInstallClicked(ModItem item);
    }

    /** Kept for callers that only need the source constants */
    public static boolean isKnownSource(int source) {
        return source == Constants.SOURCE_MODRINTH
                || source == Constants.SOURCE_CURSEFORGE
                || source == Constants.SOURCE_SUNRISE;
    }
}
