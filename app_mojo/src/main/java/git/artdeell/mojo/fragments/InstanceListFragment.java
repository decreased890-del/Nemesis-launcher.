package git.artdeell.mojo.fragments;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.extra.ExtraConstants;
import git.artdeell.mojo.extra.ExtraCore;
import git.artdeell.mojo.instances.DisplayInstance;
import git.artdeell.mojo.instances.InstanceIconProvider;
import git.artdeell.mojo.instances.InstanceMeta;
import git.artdeell.mojo.instances.Instances;

/** "Select Instance" screen: the grid of instance cards. */
public class InstanceListFragment extends Fragment {
    public static final String TAG = "InstanceListFragment";

    private static final int CARD_WIDTH_DP = 273;
    private static final int CARD_HEIGHT_DP = 69;
    private static final int CARD_GAP_DP = 9;

    private Instances mInstances;
    private GridLayout mGrid;
    private TextView mEmpty;
    private String mQuery = "";
    private PopupWindow mMenuWindow;

    public InstanceListFragment() {
        super(R.layout.fragment_instance_list);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mGrid = view.findViewById(R.id.instance_list_grid);
        mEmpty = view.findViewById(R.id.instance_list_empty);

        view.findViewById(R.id.instance_list_create).setOnClickListener(v ->
                Tools.swapFragment(requireActivity(), ProfileTypeSelectFragment.class,
                        ProfileTypeSelectFragment.TAG, null));

        EditText search = view.findViewById(R.id.instance_list_search);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable editable) {
                mQuery = editable.toString();
                rebuild();
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    @Override
    public void onDestroyView() {
        if (mMenuWindow != null) {
            mMenuWindow.dismiss();
            mMenuWindow = null;
        }
        mGrid = null;
        mEmpty = null;
        super.onDestroyView();
    }

    private void reload() {
        try {
            mInstances = Instances.loadDisplay();
        } catch (IOException e) {
            Tools.showError(requireContext(), e);
            return;
        }
        if (mGrid.getWidth() == 0) {
            // The first pass happens before the layout: wait for the measured width.
            mGrid.post(this::rebuild);
        } else {
            rebuild();
        }
    }

    private void rebuild() {
        if (mGrid == null) return;
        mGrid.removeAllViews();
        List<DisplayInstance> shown = filter();
        int gap = dp(CARD_GAP_DP);
        int available = mGrid.getWidth();
        int cardWidth = available > 0
                ? Math.min(dp(CARD_WIDTH_DP), (available - gap) / 2)
                : dp(CARD_WIDTH_DP);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (DisplayInstance instance : shown) {
            View card = inflater.inflate(R.layout.item_instance_card, mGrid, false);
            bindCard(card, instance);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = cardWidth;
            params.height = dp(CARD_HEIGHT_DP);
            params.setMargins(0, 0, gap, gap);
            mGrid.addView(card, params);
        }
        mEmpty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private List<DisplayInstance> filter() {
        List<DisplayInstance> filtered = new ArrayList<>();
        if (mInstances == null) return filtered;
        String query = mQuery == null ? "" : mQuery.trim().toLowerCase(Locale.ROOT);
        for (DisplayInstance instance : mInstances.list) {
            if (query.isEmpty() || matches(instance.name, query) || matches(instance.versionId, query)) {
                filtered.add(instance);
            }
        }
        return filtered;
    }

    private static boolean matches(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private void bindCard(View card, DisplayInstance instance) {
        ImageView thumbnail = card.findViewById(R.id.instance_card_thumb);
        thumbnail.setImageDrawable(InstanceIconProvider.fetchIcon(getResources(), instance));
        // Rounded thumbnail corners on every supported platform version
        thumbnail.setClipToOutline(true);

        String name = Tools.validOrNullString(instance.name);
        ((TextView) card.findViewById(R.id.instance_card_name))
                .setText(name == null ? getString(R.string.unnamed) : name);
        ((TextView) card.findViewById(R.id.instance_card_meta))
                .setText(InstanceMeta.describe(requireContext(), instance));

        card.setOnClickListener(v -> {
            Instances.setSelectedInstance(instance);
            Tools.backToMainMenu(requireActivity());
        });
        card.findViewById(R.id.instance_card_play).setOnClickListener(v -> {
            Instances.setSelectedInstance(instance);
            ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
        });
        card.findViewById(R.id.instance_card_more).setOnClickListener(v -> showMenu(v, instance));
    }

    private void showMenu(View anchor, DisplayInstance instance) {
        if (mMenuWindow != null) mMenuWindow.dismiss();
        View content = LayoutInflater.from(requireContext()).inflate(R.layout.view_instance_menu, null);
        int width = dp(128);
        PopupWindow window = new PopupWindow(content, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setElevation(dp(8));
        content.findViewById(R.id.instance_menu_edit).setOnClickListener(v -> {
            window.dismiss();
            Instances.setSelectedInstance(instance);
            Tools.swapFragment(requireActivity(), InstanceEditorFragment.class,
                    InstanceEditorFragment.TAG, null);
        });
        content.findViewById(R.id.instance_menu_delete).setOnClickListener(v -> {
            window.dismiss();
            Instances.setSelectedInstance(instance);
            String previousRoot = null;
            if (mInstances != null && mInstances.selectedIndex >= 0
                    && mInstances.selectedIndex < mInstances.list.size()) {
                DisplayInstance previous = mInstances.list.get(mInstances.selectedIndex);
                if (previous.getInstanceRoot() != null) {
                    previousRoot = previous.getInstanceRoot().getName();
                }
            }
            DeleteConfirmDialogFragment.newInstance(previousRoot)
                    .show(getChildFragmentManager(), DeleteConfirmDialogFragment.TAG);
        });
        window.setOnDismissListener(() -> mMenuWindow = null);
        mMenuWindow = window;
        // Right-align the menu with the button
        window.showAsDropDown(anchor, dp(26) - width, dp(2));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
