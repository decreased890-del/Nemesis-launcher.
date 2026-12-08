package git.artdeell.nemesis.rust;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.prefs.screens.SettingsSearchFilter;

/**
 * Starling/Rust Video &amp; Display settings tab, in the Sodium options style:
 * search box, a left rail with the three sections, the option rows on the right,
 * and Apply / Done in the footer.
 */
public class RustSettingsVideoFragment extends RustSettingsBaseFragment {

    private static final String[] RENDERER_LABELS = {
            "Vulkan / Compatibility",
            "Vulkan / GPU Batching",
            "OpenGL ES / Experimental"
    };
    private static final String[] RENDERER_VALUES = {
            "vulkan-compatibility",
            "vulkan",
            "open-gl"
    };

    private static final String[] HZ_LABELS = {
            "System default", "30 Hz", "60 Hz", "90 Hz", "120 Hz", "144 Hz", "165 Hz"
    };
    private static final String[] HZ_VALUES = {"0", "30", "60", "90", "120", "144", "165"};

    private static final String[] PRESET_LABELS = {"Fast", "Fancy", "Fabulous"};
    private static final String[] PRESET_VALUES = {"fast", "fancy", "fabulous"};

    private static final String[] CLOUD_LABELS = {"Off", "Fast", "Fancy"};
    private static final String[] CLOUD_VALUES = {"false", "fast", "true"};

    /** Rail entries and the card each one shows, in order. */
    private static final int[] RAIL_ITEM_IDS = {
            R.id.rail_item_renderer, R.id.rail_item_graphics, R.id.rail_item_safezones
    };
    private static final int[] RAIL_ICON_IDS = {
            R.id.rail_icon_renderer, R.id.rail_icon_graphics, R.id.rail_icon_safezones
    };
    private static final int[] RAIL_LABEL_IDS = {
            R.id.rail_label_renderer, R.id.rail_label_graphics, R.id.rail_label_safezones
    };

    private final List<LinearLayout> mRailItems = new ArrayList<>(3);
    private int mSelectedSection = 0;
    private String mQuery = "";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_rust_video_page, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        EditText search = view.findViewById(R.id.video_search);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                mQuery = s == null ? "" : s.toString();
                applyFilter();
            }
        });

        mRailItems.clear();
        for (int i = 0; i < RAIL_ITEM_IDS.length; i++) {
            LinearLayout item = view.findViewById(RAIL_ITEM_IDS[i]);
            final int index = i;
            item.setOnClickListener(v -> selectSection(index));
            mRailItems.add(item);
        }

        view.findViewById(R.id.video_apply).setOnClickListener(v ->
                Toast.makeText(requireContext(), R.string.ui_settings_applied, Toast.LENGTH_SHORT).show());
        view.findViewById(R.id.video_done).setOnClickListener(v -> {
            if (isAdded()) Tools.backToMainMenu(requireActivity());
        });

        selectSection(0);
    }

    private void selectSection(int index) {
        mSelectedSection = index;
        for (int i = 0; i < mRailItems.size(); i++) {
            boolean selected = i == index;
            View item = mRailItems.get(i);
            item.setSelected(selected);
            ImageView icon = getView() != null ? getView().findViewById(RAIL_ICON_IDS[i]) : null;
            TextView label = getView() != null ? getView().findViewById(RAIL_LABEL_IDS[i]) : null;
            if (icon != null) icon.setColorFilter(selected ? 0xFF1A1205 : 0xFFFFFFFF);
            if (label != null) label.setTextColor(selected ? 0xFF1A1205 : 0xFFFFFFFF);
        }
        applyFilter();
    }

    private boolean isSearching() {
        return mQuery != null && !mQuery.trim().isEmpty();
    }

    /** Shows the selected section (rail mode) or every matching row (search mode). */
    private void applyFilter() {
        if (mContainer == null) return;
        boolean searching = isSearching();
        String query = searching ? mQuery : "";
        int count = mContainer.getChildCount();
        for (int i = 0; i < count; i++) {
            View card = mContainer.getChildAt(i);
            if (!(card instanceof LinearLayout)) continue;
            LinearLayout cardLayout = (LinearLayout) card;
            if (searching) {
                int matches = SettingsSearchFilter.apply(cardLayout, query, 1);
                cardLayout.setVisibility(matches > 0 ? View.VISIBLE : View.GONE);
            } else {
                cardLayout.setVisibility(i == mSelectedSection ? View.VISIBLE : View.GONE);
                SettingsSearchFilter.reset(cardLayout, 1);
            }
        }
    }

    @Override
    protected void buildContent() {
        LinearLayout displayCard = addCard("Renderer & Display");
        addDropdown(displayCard, "Renderer Backend", RENDERER_LABELS, RENDERER_VALUES,
                mStore.getRenderer(), mStore::setRenderer);
        addSlider(displayCard, "Resolution Scale", 25, 200, mStore.getResolutionScale(),
                v -> v + "%", mStore::setResolutionScale);
        addDropdown(displayCard, "Display Refresh Rate", HZ_LABELS, HZ_VALUES,
                String.valueOf(mStore.getDisplayHz()),
                val -> mStore.setDisplayHz(Integer.parseInt(val)));
        addToggle(displayCard, "Immersive Fullscreen", mStore.isImmersive(), mStore::setImmersive);
        addToggle(displayCard, "Avoid Camera Cutout", mStore.isAvoidCutout(), mStore::setAvoidCutout);

        LinearLayout gfxCard = addCard("Game Graphics");
        addDropdown(gfxCard, "Graphics Preset", PRESET_LABELS, PRESET_VALUES,
                mStore.getOption("graphicsMode", "fancy"),
                val -> mStore.setOption("graphicsMode", val));
        addSlider(gfxCard, "Render Distance", 2, 32,
                mStore.getOptionInt("renderDistance", 8, 2, 32),
                v -> v + " chunks",
                v -> mStore.setOption("renderDistance", String.valueOf(v)));
        addSlider(gfxCard, "Simulation Distance", 5, 32,
                mStore.getOptionInt("simulationDistance", 6, 5, 32),
                v -> v + " chunks",
                v -> mStore.setOption("simulationDistance", String.valueOf(v)));
        addSlider(gfxCard, "Field of View (FOV)", 30, 110,
                mStore.getOptionInt("fov", 70, 30, 110),
                v -> v + "°",
                v -> mStore.setOption("fov", String.valueOf(v)));
        addSlider(gfxCard, "Max Framerate", 30, 260,
                mStore.getOptionInt("maxFps", 120, 30, 260),
                v -> v >= 260 ? "Unlimited" : (v + " FPS"),
                v -> mStore.setOption("maxFps", String.valueOf(v)));
        addToggle(gfxCard, "Use VSync",
                mStore.getOptionBool("enableVsync", true),
                v -> mStore.setOption("enableVsync", v ? "true" : "false"));
        addDropdown(gfxCard, "Clouds", CLOUD_LABELS, CLOUD_VALUES,
                mStore.getOption("renderClouds", "true"),
                val -> mStore.setOption("renderClouds", val));
        addSlider(gfxCard, "Menu Background Blur", 0, 10,
                mStore.getOptionInt("menuBackgroundBlurriness", 0, 0, 10),
                v -> v == 0 ? "Off" : String.valueOf(v),
                v -> mStore.setOption("menuBackgroundBlurriness", String.valueOf(v)));
        addToggle(gfxCard, "Disable In-Game Animations",
                mStore.isDisableGameAnimations(), mStore::setDisableGameAnimations);

        LinearLayout safeCard = addCard("Safe Zones");
        addSlider(safeCard, "HUD Horizontal Margin", 0, 20,
                mStore.getOptionInt("starlingSafeHorizontal", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingSafeHorizontal", String.valueOf(v)));
        addSlider(safeCard, "HUD Vertical Margin", 0, 20,
                mStore.getOptionInt("starlingSafeVertical", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingSafeVertical", String.valueOf(v)));
        addSlider(safeCard, "Buttons Horizontal Margin", 0, 20,
                mStore.getOptionInt("starlingButtonsHorizontal", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingButtonsHorizontal", String.valueOf(v)));
        addSlider(safeCard, "Buttons Vertical Margin", 0, 20,
                mStore.getOptionInt("starlingButtonsVertical", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingButtonsVertical", String.valueOf(v)));
        addSlider(safeCard, "Interface Horizontal Margin", 0, 20,
                mStore.getOptionInt("starlingInterfaceHorizontal", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingInterfaceHorizontal", String.valueOf(v)));
        addSlider(safeCard, "Interface Vertical Margin", 0, 20,
                mStore.getOptionInt("starlingInterfaceVertical", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingInterfaceVertical", String.valueOf(v)));
    }
}
