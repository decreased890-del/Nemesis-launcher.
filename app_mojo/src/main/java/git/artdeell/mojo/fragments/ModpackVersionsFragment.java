package git.artdeell.mojo.fragments;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.kdt.mcgui.ProgressLayout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.modding.modpacks.ModpackFormat;
import git.artdeell.mojo.modding.modpacks.api.CommonApi;
import git.artdeell.mojo.modding.modpacks.api.ModpackApi;
import git.artdeell.mojo.modding.modpacks.models.ModDetail;
import git.artdeell.mojo.modding.modpacks.models.ModItem;

/** Version list of a mod(pack) with Release/Beta/Alpha segments. */
public class ModpackVersionsFragment extends Fragment {
    public static final String TAG = "ModpackVersionsFragment";

    private static ModItem sPendingItem;
    private static ModDetail sPendingDetail;

    public static void open(FragmentActivity activity, ModItem item, @Nullable ModDetail detail) {
        sPendingItem = item;
        sPendingDetail = detail;
        Tools.swapFragment(activity, ModpackVersionsFragment.class, TAG, null);
    }

    private static final String TYPE_RELEASE = "release";
    private static final String TYPE_BETA = "beta";
    private static final String TYPE_ALPHA = "alpha";

    private ModItem mItem;
    private ModDetail mDetail;
    private ModpackApi mApi;
    private final List<Integer> mShown = new ArrayList<>();
    private boolean[] mLatest = new boolean[0];
    private String mQuery = "";
    private String mType = TYPE_RELEASE;
    private ListView mList;
    private Adapter mAdapter;
    private TextView mSegmentRelease, mSegmentBeta, mSegmentAlpha;

    public ModpackVersionsFragment() {
        super(R.layout.fragment_modpack_versions);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mItem = sPendingItem;
        mDetail = sPendingDetail;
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
        mApi = new CommonApi(requireContext().getString(R.string.curseforge_api_key));

        ((TextView) view.findViewById(R.id.modpack_versions_title)).setText(mItem.title);
        view.findViewById(R.id.modpack_versions_back).setOnClickListener(v ->
                Tools.removeCurrentFragment(requireActivity()));

        mSegmentRelease = view.findViewById(R.id.modpack_versions_segment_release);
        mSegmentBeta = view.findViewById(R.id.modpack_versions_segment_beta);
        mSegmentAlpha = view.findViewById(R.id.modpack_versions_segment_alpha);
        mSegmentRelease.setOnClickListener(v -> selectType(TYPE_RELEASE));
        mSegmentBeta.setOnClickListener(v -> selectType(TYPE_BETA));
        mSegmentAlpha.setOnClickListener(v -> selectType(TYPE_ALPHA));
        updateSegments();

        mList = view.findViewById(R.id.modpack_versions_list);
        mAdapter = new Adapter();
        mList.setAdapter(mAdapter);

        EditText search = view.findViewById(R.id.modpack_versions_search);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable editable) {
                mQuery = editable.toString();
                applyFilter();
            }
        });

        if (mDetail != null) {
            onDetailLoaded();
        } else {
            MojoApplication.sExecutorService.execute(() -> {
                ModDetail detail = mApi.getModDetails(mItem);
                Tools.runOnUiThread(() -> {
                    if (!isAdded()) return;
                    if (detail == null) {
                        Tools.showError(requireContext(), R.string.search_modpack_download_error,
                                new IOException("Failed to load the mod(pack) details"));
                        return;
                    }
                    mDetail = detail;
                    onDetailLoaded();
                });
            });
        }
    }

    private void onDetailLoaded() {
        int count = mDetail.versionNames == null ? 0 : mDetail.versionNames.length;
        mLatest = new boolean[count];
        // The apis return the newest versions first: the first entry of every game version is its latest
        for (int i = 0; i < count; i++) {
            String mcVersion = mcVersionOf(i);
            boolean latest = true;
            for (int j = 0; j < i; j++) {
                if (mcVersion.equals(mcVersionOf(j))) {
                    latest = false;
                    break;
                }
            }
            mLatest[i] = latest;
        }
        applyFilter();
    }

    private String typeOf(int index) {
        if (mDetail.versionTypes == null || index >= mDetail.versionTypes.length
                || mDetail.versionTypes[index] == null) {
            return TYPE_RELEASE;
        }
        return mDetail.versionTypes[index];
    }

    private String mcVersionOf(int index) {
        if (mDetail.mcVersionNames == null || index >= mDetail.mcVersionNames.length
                || mDetail.mcVersionNames[index] == null) {
            return "";
        }
        return mDetail.mcVersionNames[index];
    }

    private String nameOf(int index) {
        if (mDetail.versionNames == null || index >= mDetail.versionNames.length
                || mDetail.versionNames[index] == null) {
            return "";
        }
        return mDetail.versionNames[index];
    }

    private void selectType(String type) {
        mType = type;
        updateSegments();
        applyFilter();
    }

    private void updateSegments() {
        mSegmentRelease.setSelected(TYPE_RELEASE.equals(mType));
        mSegmentBeta.setSelected(TYPE_BETA.equals(mType));
        mSegmentAlpha.setSelected(TYPE_ALPHA.equals(mType));
    }

    private void applyFilter() {
        mShown.clear();
        if (mDetail != null && mDetail.versionNames != null) {
            String query = mQuery == null ? "" : mQuery.trim().toLowerCase(Locale.ROOT);
            for (int i = 0; i < mDetail.versionNames.length; i++) {
                if (!mType.equals(typeOf(i))) continue;
                if (!query.isEmpty()
                        && !nameOf(i).toLowerCase(Locale.ROOT).contains(query)
                        && !mcVersionOf(i).toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }
                mShown.add(i);
            }
        }
        if (mAdapter != null) mAdapter.notifyDataSetChanged();
    }

    private void install(int versionIndex) {
        if (mDetail == null) return;
        if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        mApi.handleModpackInstallation(requireContext().getApplicationContext(), mDetail, versionIndex);
    }

    private class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return mShown.size();
        }

        @Override
        public Object getItem(int position) {
            return mShown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return mShown.get(position);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView;
            if (view == null) {
                view = LayoutInflater.from(requireContext())
                        .inflate(R.layout.item_modpack_version, parent, false);
            }
            int index = mShown.get(position);
            ((TextView) view.findViewById(R.id.version_item_name)).setText(nameOf(index));

            TextView chip = view.findViewById(R.id.version_item_chip);
            String type = typeOf(index);
            if (mLatest[index]) {
                chip.setVisibility(View.VISIBLE);
                chip.setText(R.string.ui_version_latest);
                chip.setBackgroundResource(R.drawable.bg_badge_green);
                chip.setTextColor(getResources().getColor(R.color.ui_green_text));
            } else if (TYPE_BETA.equals(type)) {
                chip.setVisibility(View.VISIBLE);
                chip.setText(R.string.ui_version_beta);
                chip.setBackgroundResource(R.drawable.bg_badge_amber);
                chip.setTextColor(getResources().getColor(R.color.ui_warning_text));
            } else if (TYPE_ALPHA.equals(type)) {
                chip.setVisibility(View.VISIBLE);
                chip.setText(R.string.ui_version_alpha);
                chip.setBackgroundResource(R.drawable.bg_badge_grey);
                chip.setTextColor(getResources().getColor(R.color.ui_text_secondary));
            } else {
                chip.setVisibility(View.GONE);
            }

            String date = mDetail.versionDates == null || index >= mDetail.versionDates.length
                    ? null : mDetail.versionDates[index];
            ((TextView) view.findViewById(R.id.version_item_date)).setText(ModpackFormat.formatDate(date));

            long size = mDetail.versionSizes == null || index >= mDetail.versionSizes.length
                    ? 0 : mDetail.versionSizes[index];
            ((TextView) view.findViewById(R.id.version_item_size)).setText(ModpackFormat.formatSize(size));

            long downloads = mDetail.versionDownloads == null || index >= mDetail.versionDownloads.length
                    ? 0 : mDetail.versionDownloads[index];
            TextView downloadsView = view.findViewById(R.id.version_item_downloads);
            if (downloads > 0) {
                String formatted = ModpackFormat.formatCount(downloads);
                if (ModpackFormat.isRounded(downloads)) formatted += "+";
                downloadsView.setText(getString(R.string.ui_version_downloads, formatted));
            } else {
                downloadsView.setText("");
            }

            Button download = view.findViewById(R.id.version_item_download);
            download.setOnClickListener(v -> install(index));
            return view;
        }
    }
}
