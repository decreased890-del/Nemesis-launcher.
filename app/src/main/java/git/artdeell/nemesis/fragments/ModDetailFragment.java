package git.artdeell.nemesis.fragments;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.kdt.mcgui.ProgressLayout;

import java.util.ArrayList;
import java.util.List;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.backgrounds.WallpaperTheme;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.modding.modpacks.ModpackFormat;
import git.artdeell.nemesis.modding.modpacks.api.CommonApi;
import git.artdeell.nemesis.modding.modpacks.api.ModpackApi;
import git.artdeell.nemesis.modding.modpacks.imagecache.ImageReceiver;
import git.artdeell.nemesis.modding.modpacks.imagecache.ModIconCache;
import git.artdeell.nemesis.modding.modpacks.models.ModDetail;
import git.artdeell.nemesis.modding.modpacks.models.ModItem;

/** Detail screen of a mod(pack): header, stats, description and gallery. */
public class ModDetailFragment extends Fragment {
    public static final String TAG = "ModDetailFragment";

    private static ModItem sPendingItem;

    public static void open(FragmentActivity activity, ModItem item) {
        sPendingItem = item;
        Tools.swapFragment(activity, ModDetailFragment.class, TAG, null);
    }

    private ModItem mItem;
    private ModDetail mDetail;
    private ModpackApi mApi;
    private final ModIconCache mIconCache = new ModIconCache();
    private final List<ImageReceiver> mGalleryReceivers = new ArrayList<>();
    private ImageReceiver mIconReceiver;

    private ImageView mIcon;
    private TextView mName, mAuthor, mStatMods, mStatDownloads, mStatSize, mDescription;
    private TextView mTabDescription, mTabVersions, mTabGallery;
    private View mUnderlineDescription, mUnderlineVersions, mUnderlineGallery;
    private View mModsGroup, mDownloadsGroup, mSizeGroup, mGalleryScroll;
    private ViewGroup mGalleryRow;
    private Button mInstall;

    public ModDetailFragment() {
        super(R.layout.fragment_mod_detail);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mItem = sPendingItem;
        sPendingItem = null;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (mItem == null) {
            // Nothing to show, most likely a process death restore
            getParentFragmentManager().popBackStack();
            return;
        }
        mApi = new CommonApi(requireContext().getString(R.string.curseforge_api_key));

        mIcon = view.findViewById(R.id.mod_detail_icon);
        mName = view.findViewById(R.id.mod_detail_name);
        mAuthor = view.findViewById(R.id.mod_detail_author);
        mStatMods = view.findViewById(R.id.mod_detail_stat_mods);
        mStatDownloads = view.findViewById(R.id.mod_detail_stat_downloads);
        mStatSize = view.findViewById(R.id.mod_detail_stat_size);
        mDescription = view.findViewById(R.id.mod_detail_description);
        mModsGroup = view.findViewById(R.id.mod_detail_stat_mods_group);
        mDownloadsGroup = view.findViewById(R.id.mod_detail_stat_downloads_group);
        mSizeGroup = view.findViewById(R.id.mod_detail_stat_size_group);
        mGalleryScroll = view.findViewById(R.id.mod_detail_gallery_scroll);
        mGalleryRow = view.findViewById(R.id.mod_detail_gallery);
        mInstall = view.findViewById(R.id.mod_detail_install);
        mTabDescription = view.findViewById(R.id.mod_detail_tab_description_text);
        mTabVersions = view.findViewById(R.id.mod_detail_tab_versions_text);
        mTabGallery = view.findViewById(R.id.mod_detail_tab_gallery_text);
        mUnderlineDescription = view.findViewById(R.id.mod_detail_tab_description_underline);
        mUnderlineVersions = view.findViewById(R.id.mod_detail_tab_versions_underline);
        mUnderlineGallery = view.findViewById(R.id.mod_detail_tab_gallery_underline);

        mName.setText(mItem.title);
        if (mItem.author == null || mItem.author.isEmpty()) {
            mAuthor.setVisibility(View.GONE);
        } else {
            mAuthor.setText(getString(R.string.ui_mod_detail_by, mItem.author));
        }
        if (mItem.modCount > 0) {
            mStatMods.setText(getString(R.string.ui_mod_detail_mods, ModpackFormat.formatCount(mItem.modCount)));
        } else {
            mModsGroup.setVisibility(View.GONE);
        }
        if (mItem.downloads > 0) {
            mStatDownloads.setText(getString(R.string.ui_mod_detail_downloads,
                    ModpackFormat.formatCount(mItem.downloads)));
        } else {
            mDownloadsGroup.setVisibility(View.GONE);
        }
        mDescription.setText(mItem.description == null ? "" : mItem.description);
        WallpaperTheme.applyToViewTree(view, WallpaperTheme.current(requireContext()));
        TextView heading = view.findViewById(R.id.mod_detail_heading);
        heading.setText(getString(R.string.ui_mod_detail_explore, mItem.title));
        // The install button says what it does now that it opens the version list
        mInstall.setText(R.string.ui_install_choose_version);
        TextView summary = view.findViewById(R.id.mod_detail_summary);
        summary.setText(mItem.description == null ? "" : mItem.description);
        summary.setVisibility(mItem.description == null || mItem.description.isEmpty() ? View.GONE : View.VISIBLE);

        mIconReceiver = bitmap -> {
            mIconReceiver = null;
            if (bitmap == null) return;
            RoundedBitmapDrawable drawable = RoundedBitmapDrawableFactory.create(getResources(), bitmap);
            drawable.setCornerRadius(8 * getResources().getDisplayMetrics().density);
            mIcon.setImageDrawable(drawable);
        };
        mIconCache.getImage(mIconReceiver, mItem.getIconCacheTag(), mItem.imageUrl);
        buildGallery();

        view.findViewById(R.id.mod_detail_tab_description).setOnClickListener(v -> selectTab(0));
        view.findViewById(R.id.mod_detail_tab_gallery).setOnClickListener(v -> selectTab(2));
        view.findViewById(R.id.mod_detail_tab_versions).setOnClickListener(v ->
                ModpackVersionsFragment.open(requireActivity(), mItem, mDetail));
        view.findViewById(R.id.mod_detail_download).setOnClickListener(v ->
                ModpackVersionsFragment.open(requireActivity(), mItem, mDetail));
        selectTab(0);

        mInstall.setEnabled(false);
        mInstall.setOnClickListener(v -> {
            if (!mItem.isModpack) {
                SmartInstallDialogFragment.show(requireActivity(), mItem);
            } else {
                openVersionPicker();
            }
        });

        NemesisApplication.sExecutorService.execute(() -> {
            ModDetail detail = mApi.getModDetails(mItem);
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                mDetail = detail;
                if (detail != null && detail.size > 0) {
                    mStatSize.setText(ModpackFormat.formatSize(detail.size));
                    mSizeGroup.setVisibility(View.VISIBLE);
                }
                if (detail != null && detail.versionNames != null && detail.versionNames.length > 0) {
                    ((TextView) view.findViewById(R.id.mod_detail_version))
                            .setText(detail.versionNames[0]);
                    if (detail.mcVersionNames != null && detail.mcVersionNames.length > 0
                            && detail.mcVersionNames[0] != null) {
                        ((TextView) view.findViewById(R.id.mod_detail_mc_version))
                                .setText(getString(R.string.ui_mod_detail_mc_version,
                                        detail.mcVersionNames[0]));
                    }
                }
                mInstall.setEnabled(detail != null);
            });
        });
    }

    private void buildGallery() {
        String[] gallery = mItem.gallery;
        if (gallery == null || gallery.length == 0) {
            mGalleryScroll.setVisibility(View.GONE);
            return;
        }
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        float cornerRadius = 5 * getResources().getDisplayMetrics().density;
        int count = Math.min(gallery.length, 8);
        for (int i = 0; i < count; i++) {
            String url = gallery[i];
            if (url == null || url.isEmpty()) continue;
            ImageView image = (ImageView) inflater.inflate(R.layout.item_mod_gallery, mGalleryRow, false);
            mGalleryRow.addView(image);
            ImageReceiver receiver = bitmap -> {
                if (bitmap == null) return;
                RoundedBitmapDrawable drawable = RoundedBitmapDrawableFactory.create(getResources(), bitmap);
                drawable.setCornerRadius(cornerRadius);
                image.setImageDrawable(drawable);
            };
            mGalleryReceivers.add(receiver);
            mIconCache.getImage(receiver, "gallery_" + url, url);
        }
        if (mGalleryRow.getChildCount() == 0) mGalleryScroll.setVisibility(View.GONE);
    }

    /** 0: description, 2: gallery */
    private void selectTab(int tab) {
        Typeface selected = ResourcesCompat.getFont(requireContext(), R.font.inter_semibold);
        Typeface normal = ResourcesCompat.getFont(requireContext(), R.font.inter_semibold);
        int selectedColor = getResources().getColor(R.color.ui_text);
        int normalColor = getResources().getColor(R.color.ui_text_secondary);

        mTabDescription.setTypeface(tab == 0 ? selected : normal);
        mTabDescription.setTextColor(tab == 0 ? selectedColor : normalColor);
        mUnderlineDescription.setVisibility(tab == 0 ? View.VISIBLE : View.INVISIBLE);

        mTabGallery.setTypeface(tab == 2 ? selected : normal);
        mTabGallery.setTextColor(tab == 2 ? selectedColor : normalColor);
        mUnderlineGallery.setVisibility(tab == 2 ? View.VISIBLE : View.INVISIBLE);

        mTabVersions.setTypeface(normal);
        mTabVersions.setTextColor(normalColor);
        mUnderlineVersions.setVisibility(View.INVISIBLE);

        mDescription.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        mGalleryScroll.setVisibility(tab == 0 || tab == 2 ? View.VISIBLE : View.GONE);
        if (mGalleryRow.getChildCount() == 0) mGalleryScroll.setVisibility(View.GONE);
    }

    /** Opens the version picker, where a single tap installs the chosen version. */
    private void openVersionPicker() {
        if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        ModpackVersionsFragment.open(requireActivity(), mItem, mDetail);
    }

    @Override
    public void onDestroyView() {
        if (mIconReceiver != null) mIconCache.cancelImage(mIconReceiver);
        for (ImageReceiver receiver : mGalleryReceivers) mIconCache.cancelImage(receiver);
        mGalleryReceivers.clear();
        super.onDestroyView();
    }
}
