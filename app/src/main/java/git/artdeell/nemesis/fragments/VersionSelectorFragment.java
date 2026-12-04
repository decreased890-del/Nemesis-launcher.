package git.artdeell.nemesis.fragments;

import static git.artdeell.nemesis.extra.ExtraCore.getValue;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import git.artdeell.nemesis.JVersionList;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.extra.ExtraConstants;

/** Full screen version picker: search field, type chips and the list of versions. */
public class VersionSelectorFragment extends Fragment {
    public static final String TAG = "VersionSelectorFragment";

    public static final String ARG_HIDE_CUSTOM = "hide_custom";
    public static final String ARG_REQUEST_KEY = "request_key";
    public static final String ARG_SELECTED = "selected";
    public static final String RESULT_ID = "id";
    public static final String RESULT_SNAPSHOT = "snapshot";

    private static final int GROUP_ALL = -1;
    private static final int GROUP_INSTALLED = 0;
    private static final int GROUP_RELEASE = 1;
    private static final int GROUP_SNAPSHOT = 2;
    private static final int GROUP_OLD_BETA = 3;
    private static final int GROUP_OLD_ALPHA = 4;

    private static final int[] CHIP_GROUPS = {
            GROUP_ALL, GROUP_INSTALLED, GROUP_RELEASE, GROUP_SNAPSHOT, GROUP_OLD_BETA, GROUP_OLD_ALPHA
    };

    private static final int[] CHIP_LABELS = {
            R.string.ui_chip_all, R.string.ui_chip_installed, R.string.ui_chip_releases,
            R.string.ui_chip_snapshots, R.string.ui_chip_old_beta, R.string.ui_chip_old_alpha
    };

    private static final class VersionItem {
        final String id;
        final String date;
        final int group;

        VersionItem(String id, String date, int group) {
            this.id = id;
            this.date = date;
            this.group = group;
        }
    }

    private final List<VersionItem> mItems = new ArrayList<>();
    private final List<VersionItem> mShown = new ArrayList<>();
    private final List<TextView> mChips = new ArrayList<>();
    private int mChip = GROUP_ALL;
    private String mQuery = "";
    private String mSelected;
    private String mRequestKey;
    private ListView mList;
    private Adapter mAdapter;
    private VersionItem mSelectedItem;
    private VersionItem mLatestRelease;

    public VersionSelectorFragment() {
        super(R.layout.fragment_version_selector);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle arguments = getArguments();
        boolean hideCustom = arguments != null && arguments.getBoolean(ARG_HIDE_CUSTOM, false);
        mRequestKey = arguments == null ? null : arguments.getString(ARG_REQUEST_KEY);
        mSelected = arguments == null ? null : arguments.getString(ARG_SELECTED);

        view.findViewById(R.id.version_selector_cancel).setOnClickListener(v ->
                Tools.removeCurrentFragment(requireActivity()));
        view.findViewById(R.id.version_selector_select).setOnClickListener(v -> {
            if (mSelectedItem != null) select(mSelectedItem);
        });

        loadItems(hideCustom);

        LinearLayout chipRow = view.findViewById(R.id.version_selector_chips);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int index = 0; index < CHIP_LABELS.length; index++) {
            int group = CHIP_GROUPS[index];
            if (group == GROUP_INSTALLED && !hasGroup(GROUP_INSTALLED)) continue;
            TextView chip = (TextView) inflater.inflate(R.layout.item_filter_chip, chipRow, false);
            chip.setText(CHIP_LABELS[index]);
            chip.setTag(group);
            chip.setOnClickListener(v -> {
                mChip = (int) v.getTag();
                updateChips();
                applyFilter();
            });
            chipRow.addView(chip);
            mChips.add(chip);
        }
        updateChips();

        mList = view.findViewById(R.id.version_selector_list);
        mAdapter = new Adapter();
        mList.setAdapter(mAdapter);
        mList.setOnItemClickListener((parent, v, position, id) -> {
            // A tap highlights the version; the Select button confirms it.
            mSelectedItem = mShown.get(position);
            mAdapter.notifyDataSetChanged();
        });

        EditText search = view.findViewById(R.id.version_selector_search);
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
        applyFilter();
    }

    private void loadItems(boolean hideCustom) {
        if (!hideCustom) {
            String[] installed = new File(Tools.DIR_GAME_NEW + "/versions").list();
            if (installed != null && installed.length != 0) {
                Arrays.sort(installed);
                for (String id : installed) mItems.add(new VersionItem(id, "", GROUP_INSTALLED));
            }
        }
        JVersionList versionList = (JVersionList) getValue(ExtraConstants.RELEASE_TABLE);
        JVersionList.Version[] versions = versionList == null || versionList.versions == null
                ? new JVersionList.Version[0]
                : versionList.versions;
        SimpleDateFormat parser = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat formatter = new SimpleDateFormat("MMMM d, yyyy", Locale.US);
        for (JVersionList.Version version : versions) {
            if (version == null || version.id == null) continue;
            int group;
            switch (version.type == null ? "" : version.type) {
                case "release": group = GROUP_RELEASE; break;
                case "snapshot": group = GROUP_SNAPSHOT; break;
                case "old_beta": group = GROUP_OLD_BETA; break;
                case "old_alpha": group = GROUP_OLD_ALPHA; break;
                default: continue;
            }
            String date = "";
            String releaseTime = version.releaseTime == null ? version.time : version.releaseTime;
            if (releaseTime != null && releaseTime.length() >= 10) {
                try {
                    Date parsed = parser.parse(releaseTime.substring(0, 10));
                    date = formatter.format(parsed);
                } catch (ParseException ignored) {
                    // keep an empty date
                }
            }
            VersionItem item = new VersionItem(version.id, date, group);
            mItems.add(item);
            if (group == GROUP_RELEASE && mLatestRelease == null) mLatestRelease = item;
        }
        if (mSelected != null) {
            for (VersionItem item : mItems) {
                if (item.id.equals(mSelected)) {
                    mSelectedItem = item;
                    break;
                }
            }
        }
    }

    private boolean hasGroup(int group) {
        for (VersionItem item : mItems) if (item.group == group) return true;
        return false;
    }

    private void updateChips() {
        for (TextView chip : mChips) {
            chip.setSelected((int) chip.getTag() == mChip);
        }
    }

    private void applyFilter() {
        mShown.clear();
        String query = mQuery == null ? "" : mQuery.trim().toLowerCase(Locale.ROOT);
        for (VersionItem item : mItems) {
            if (mChip != GROUP_ALL && item.group != mChip) continue;
            if (!query.isEmpty() && !item.id.toLowerCase(Locale.ROOT).contains(query)) continue;
            mShown.add(item);
        }
        // Keep a concrete choice in the filtered list, so the checkmark always identifies the
        // version that SELECT will apply.
        if (mSelectedItem == null || !mShown.contains(mSelectedItem)) {
            mSelectedItem = mShown.isEmpty() ? null : mShown.get(0);
        }
        if (mAdapter != null) mAdapter.notifyDataSetChanged();
    }

    private void select(VersionItem item) {
        if (mRequestKey != null) {
            Bundle result = new Bundle(2);
            result.putString(RESULT_ID, item.id);
            result.putBoolean(RESULT_SNAPSHOT, item.group == GROUP_SNAPSHOT);
            getParentFragmentManager().setFragmentResult(mRequestKey, result);
        }
        Tools.removeCurrentFragment(requireActivity());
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
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView;
            if (view == null) {
                view = LayoutInflater.from(requireContext()).inflate(R.layout.item_version_row, parent, false);
            }
            VersionItem item = mShown.get(position);
            ((TextView) view.findViewById(R.id.version_row_id)).setText(item.id);
            ((TextView) view.findViewById(R.id.version_row_date)).setText(item.date);
            TextView badge = view.findViewById(R.id.version_row_badge);
            if (item == mLatestRelease) {
                badge.setText(R.string.ui_version_latest_release);
                badge.setVisibility(View.VISIBLE);
            } else if (item.group == GROUP_SNAPSHOT) {
                badge.setText(R.string.ui_chip_snapshots);
                badge.setVisibility(View.VISIBLE);
            } else {
                badge.setVisibility(View.GONE);
            }
            boolean selected = item == mSelectedItem;
            view.setSelected(selected);
            view.findViewById(R.id.version_row_selected).setVisibility(selected ? View.VISIBLE : View.GONE);
            return view;
        }
    }
}
