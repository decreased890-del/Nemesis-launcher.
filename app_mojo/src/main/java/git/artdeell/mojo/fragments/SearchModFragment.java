package git.artdeell.mojo.fragments;

import static git.artdeell.mojo.Tools.runOnUiThread;

import android.app.Dialog;
import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.CompoundButton;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.appcompat.widget.SwitchCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.kdt.mcgui.ProgressLayout;

import git.artdeell.mojo.R;

import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.modding.modpacks.ModItemAdapter;
import git.artdeell.mojo.modding.modpacks.api.CommonApi;
import git.artdeell.mojo.modding.modpacks.api.ContentInstaller;
import git.artdeell.mojo.modding.modpacks.api.ModpackApi;
import git.artdeell.mojo.modding.modpacks.models.Constants;
import git.artdeell.mojo.modding.modpacks.models.ContentCategories;
import git.artdeell.mojo.modding.modpacks.models.ModDetail;
import git.artdeell.mojo.modding.modpacks.models.ModItem;
import git.artdeell.mojo.modding.modpacks.models.SearchFilters;
import git.artdeell.mojo.utils.profiles.VersionSelectorDialog;
import git.artdeell.mojo.progresskeeper.ProgressKeeper;
import git.artdeell.mojo.progresskeeper.TaskCountListener;

import org.apache.commons.io.IOUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashSet;
import java.util.Set;


public class SearchModFragment extends Fragment implements ModItemAdapter.SearchResultCallback, ModItemAdapter.ItemCallback {

    public static final String TAG = "SearchModFragment";
    /** Fragment argument: set to false to browse individual mods instead of modpacks. */
    public static final String ARG_IS_MODPACK = "is_modpack";
    /** Fragment argument: one of the {@link SearchFilters#CONTENT_*} constants. */
    public static final String ARG_CONTENT_TYPE = "content_type";

    private static final int CARD_WIDTH_DP = 180;
    private static final int CARD_GAP_DP = 9;
    /** Width available for the category chips inside the filter dialog (238dp - 2 * 18dp) */
    private static final int FILTER_CONTENT_WIDTH_DP = 202;

    private static final int[] TAB_IDS = {
            R.id.search_mod_tab_modpack, R.id.search_mod_tab_mods, R.id.search_mod_tab_resourcepacks,
            R.id.search_mod_tab_shader, R.id.search_mod_tab_world
    };
    private static final int[] TAB_TYPES = {
            SearchFilters.CONTENT_MODPACK, SearchFilters.CONTENT_MOD, SearchFilters.CONTENT_RESOURCEPACK,
            SearchFilters.CONTENT_SHADER, SearchFilters.CONTENT_WORLD
    };
    private static final int[] TAB_HINTS = {
            R.string.ui_search_modpacks, R.string.ui_search_mods, R.string.ui_search_resourcepacks,
            R.string.ui_search_shaders, R.string.ui_search_worlds
    };
    /** null means "All" */
    private static final String[] MODLOADERS = {null, "Forge", "Fabric", "Quilt", "NeoForge"};
    private static final int[] MODLOADER_LABELS = {
            R.string.ui_loader_all, R.string.ui_loader_forge, R.string.ui_loader_fabric,
            R.string.ui_loader_quilt, R.string.ui_loader_neoforge
    };

    private EditText mSearchEditText;
    private ImageButton mFilterButton;
    private RecyclerView mRecyclerview;
    private ModItemAdapter mModItemAdapter;
    private ProgressBar mSearchProgressBar;
    private TextView mStatusTextView;
    private ModpackApi modpackApi;
    private int mSpanCount = 3;

    private final SearchFilters mSearchFilters;

    private Button mImportButton;
    private TaskCountListener mTaskCountListener;

    private View mChipAll, mChipModrinth, mChipCurseforge;
    private int mSource = ModItemAdapter.SOURCE_ALL;

    // Draft of the filter dialog: it survives the trip to the full screen version picker
    private boolean mDialogDraftActive;
    private boolean mKeepDraft;
    private String mDraftVersion;
    private String mDraftLoader;
    private boolean mDraftIncompatible;
    private final Set<String> mDraftCategories = new LinkedHashSet<>();

    ActivityResultLauncher<String> mImportLauncher = registerForActivityResult(new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri == null) return;
                Context context = getContext();
                ContentResolver contentResolver = getContext().getContentResolver();
                MojoApplication.sExecutorService.execute(() -> {
                    performLocalInstall(uri, context, contentResolver);
                });
            });

    public void performLocalInstall(Uri uri, Context context, ContentResolver contentResolver) {
            String fileName = Tools.getFileName(context, uri);
            if (fileName == null) return;
            File outFile = new File(Tools.DIR_CACHE, fileName + ".cf");
            ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, R.string.multirt_progress_caching);
            try (InputStream inputStream = contentResolver.openInputStream(uri);
                 OutputStream outputStream = new FileOutputStream(outFile)) {
                if (inputStream == null) return;
                IOUtils.copy(inputStream, outputStream);
                outputStream.flush();
            } catch (IOException e) {
                Tools.showErrorRemote("Error", e);
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
                return;
            }
            try {
                modpackApi.installLocalModpack(fileName, outFile, null);
            } catch (IOException e) {
                Tools.showErrorRemote("Error", e);
            } finally {
                outFile.delete();
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
            }
    }

    public SearchModFragment(){
        super(R.layout.fragment_mod_search);
        mSearchFilters = new SearchFilters();
        mSearchFilters.setContentType(SearchFilters.CONTENT_MODPACK);
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        modpackApi = new CommonApi(context.getString(R.string.curseforge_api_key));
        Bundle arguments = getArguments();
        if (arguments != null) {
            if (arguments.containsKey(ARG_CONTENT_TYPE)) {
                mSearchFilters.setContentType(arguments.getInt(ARG_CONTENT_TYPE, SearchFilters.CONTENT_MODPACK));
            } else {
                mSearchFilters.setContentType(arguments.getBoolean(ARG_IS_MODPACK, true)
                        ? SearchFilters.CONTENT_MODPACK : SearchFilters.CONTENT_MOD);
            }
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        // You can only access resources after attaching to current context
        mModItemAdapter = new ModItemAdapter(getResources(), modpackApi, this, this);
        ProgressKeeper.addTaskCountListener(mModItemAdapter);
        mSearchEditText = view.findViewById(R.id.search_mod_edittext);
        mSearchProgressBar = view.findViewById(R.id.search_mod_progressbar);
        mRecyclerview = view.findViewById(R.id.search_mod_list);
        mStatusTextView = view.findViewById(R.id.search_mod_status_text);
        mFilterButton = view.findViewById(R.id.search_mod_filter);

        mRecyclerview.setLayoutManager(createLayoutManager());
        mRecyclerview.setAdapter(mModItemAdapter);
        // Fit as many 180dp cards as the screen allows
        view.post(() -> {
            if (!isAdded()) return;
            ViewGroup parent = (ViewGroup) mRecyclerview.getParent();
            int card = dp(CARD_WIDTH_DP);
            int gap = dp(CARD_GAP_DP);
            int span = Math.max(1, (parent.getWidth() + gap) / (card + gap));
            ViewGroup.LayoutParams params = mRecyclerview.getLayoutParams();
            params.width = span * (card + gap);
            mRecyclerview.setLayoutParams(params);
            if (span != mSpanCount) {
                mSpanCount = span;
                mRecyclerview.setLayoutManager(createLayoutManager());
            }
        });

        mSearchEditText.setOnEditorActionListener((v, actionId, event) -> {
            searchMods(mSearchEditText.getText().toString());
            mSearchEditText.clearFocus();
            return false;
        });

        mChipAll = view.findViewById(R.id.search_mod_chip_all);
        mChipModrinth = view.findViewById(R.id.search_mod_chip_modrinth);
        mChipCurseforge = view.findViewById(R.id.search_mod_chip_curseforge);
        mChipAll.setOnClickListener(v -> selectSource(ModItemAdapter.SOURCE_ALL));
        mChipModrinth.setOnClickListener(v -> selectSource(Constants.SOURCE_MODRINTH));
        mChipCurseforge.setOnClickListener(v -> selectSource(Constants.SOURCE_CURSEFORGE));
        selectSource(ModItemAdapter.SOURCE_ALL);

        for (int i = 0; i < TAB_IDS.length; i++) {
            final int type = TAB_TYPES[i];
            view.findViewById(TAB_IDS[i]).setOnClickListener(v -> selectContentType(type, true));
        }
        selectContentType(mSearchFilters.contentType, false);

        mFilterButton.setOnClickListener(v -> displayFilterDialog());
        mImportButton = view.findViewById(R.id.mineButton_import_local_modpack);
        // Importing a local archive only makes sense for modpacks.
        mImportButton.setVisibility(View.GONE);
        mImportButton.setOnClickListener(v -> {
            mImportLauncher.launch("*/*");
        });
        mTaskCountListener = taskCount -> {
            runOnUiThread(() -> mImportButton.setEnabled(taskCount == 0));
            return false;
        };
        ProgressKeeper.addTaskCountListener(mTaskCountListener);

        searchMods(null);
    }

    private GridLayoutManager createLayoutManager() {
        GridLayoutManager gridLayoutManager = new GridLayoutManager(requireContext(), mSpanCount);
        gridLayoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return mModItemAdapter.getItemViewType(position) == ModItemAdapter.VIEW_TYPE_LOADING ? mSpanCount : 1;
            }
        });
        return gridLayoutManager;
    }

    private void selectSource(int source) {
        if (source == Constants.SOURCE_MODRINTH && mSearchFilters.contentType == SearchFilters.CONTENT_WORLD) {
            // Modrinth does not host worlds
            return;
        }
        mSource = source;
        mChipAll.setSelected(source == ModItemAdapter.SOURCE_ALL);
        mChipModrinth.setSelected(source == Constants.SOURCE_MODRINTH);
        mChipCurseforge.setSelected(source == Constants.SOURCE_CURSEFORGE);
        mModItemAdapter.setSourceFilter(source);
    }

    /** Switches the browser to another kind of content and reloads the results */
    private void selectContentType(int contentType, boolean search) {
        mSearchFilters.setContentType(contentType);
        // Categories and mod loaders only make sense for some kinds of content
        mSearchFilters.categories.clear();
        if (!mSearchFilters.usesLoader()) mSearchFilters.loader = null;
        int hint = TAB_HINTS[0];
        for (int i = 0; i < TAB_IDS.length; i++) {
            View tab = requireView().findViewById(TAB_IDS[i]);
            tab.setSelected(TAB_TYPES[i] == contentType);
            if (TAB_TYPES[i] == contentType) hint = TAB_HINTS[i];
        }
        mSearchEditText.setHint(hint);

        boolean modrinthAvailable = contentType != SearchFilters.CONTENT_WORLD;
        mChipModrinth.setEnabled(modrinthAvailable);
        mChipModrinth.setAlpha(modrinthAvailable ? 1f : 0.4f);
        if (!modrinthAvailable && mSource == Constants.SOURCE_MODRINTH) {
            selectSource(ModItemAdapter.SOURCE_ALL);
        }
        if (search) searchMods(mSearchEditText.getText().toString());
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    /** @return true when this fragment browses modpacks, false when it browses mods */
    public boolean isModpack() {
        return mSearchFilters.isModpack;
    }

    /** @return one of the {@link SearchFilters#CONTENT_*} constants */
    public int getContentType() {
        return mSearchFilters.contentType;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        ProgressKeeper.removeTaskCountListener(mModItemAdapter);
        if (mTaskCountListener != null) { ProgressKeeper.removeTaskCountListener(mTaskCountListener); }
    }

    @Override
    public void onSearchFinished() {
        mSearchProgressBar.setVisibility(View.GONE);
        mStatusTextView.setVisibility(View.GONE);
    }

    @Override
    public void onSearchError(int error) {
        mSearchProgressBar.setVisibility(View.GONE);
        mStatusTextView.setVisibility(View.VISIBLE);
        switch (error) {
            case ERROR_INTERNAL:
                mStatusTextView.setTextColor(getResources().getColor(R.color.ui_danger));
                mStatusTextView.setText(R.string.search_content_error);
                break;
            case ERROR_NO_RESULTS:
                mStatusTextView.setTextColor(getResources().getColor(R.color.ui_text_secondary));
                mStatusTextView.setText(R.string.search_content_no_result);
                break;
        }
    }

    private void searchMods(String name) {
        mSearchProgressBar.setVisibility(View.VISIBLE);
        mSearchFilters.name = name == null ? "" : name;
        mModItemAdapter.performSearchQuery(mSearchFilters);
    }

    @Override
    public void onModItemClicked(ModItem item) {
        ModDetailFragment.open(requireActivity(), item);
    }

    @Override
    public void onModItemInstallClicked(ModItem item) {
        if(!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        installLatest(item);
    }

    /** Downloads the mod(pack) details and installs the newest version */
    private void installLatest(ModItem item) {
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
        Context context = requireContext().getApplicationContext();
        MojoApplication.sExecutorService.execute(() -> {
            ModDetail detail = modpackApi.getModDetails(item);
            if (detail == null || detail.versionUrls == null || detail.versionUrls.length == 0) {
                runOnUiThread(() -> {
                    ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
                    if (isAdded()) {
                        Tools.showError(requireContext(), R.string.search_content_download_error,
                                new IOException("Failed to load the mod(pack) details"));
                    }
                });
                return;
            }
            // Modpacks install their newest version, everything else picks the one that fits the instance
            modpackApi.handleInstallation(context, detail,
                    detail.isModpack ? 0 : ContentInstaller.VERSION_AUTO);
        });
    }

    private void displayFilterDialog() {
        if (!mDialogDraftActive) {
            mDraftVersion = mSearchFilters.mcVersion;
            mDraftLoader = mSearchFilters.loader;
            mDraftIncompatible = mSearchFilters.showIncompatible;
            mDraftCategories.clear();
            mDraftCategories.addAll(mSearchFilters.categories);
            mDialogDraftActive = true;
        }
        final boolean usesLoader = mSearchFilters.usesLoader();

        Dialog dialog = new Dialog(requireContext(), R.style.Nemesis_Ui_Dialog);
        dialog.setContentView(R.layout.dialog_mod_filters);

        TextView selectedVersion = dialog.findViewById(R.id.search_mod_selected_mc_version_textview);
        selectedVersion.setText(mDraftVersion);

        // Category chips: filled with the categories of the selected content type
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        ViewGroup categoryContainer = dialog.findViewById(R.id.search_mod_category_chips);
        LinearLayout categoryRow = null;
        int remainingWidth = 0;
        for (ContentCategories.Category category : ContentCategories.forType(mSearchFilters.contentType)) {
            final String key = category.key();
            TextView chip = (TextView) inflater.inflate(R.layout.item_toggle_chip, categoryContainer, false);
            chip.setText(category.label);
            chip.setTag(key);
            chip.setSelected(mDraftCategories.contains(key));
            chip.setOnClickListener(v -> {
                boolean selected = !v.isSelected();
                v.setSelected(selected);
                if (selected) mDraftCategories.add(key);
                else mDraftCategories.remove(key);
            });
            chip.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int chipWidth = chip.getMeasuredWidth();
            if (categoryRow == null || (chipWidth > remainingWidth && categoryRow.getChildCount() != 0)) {
                categoryRow = new LinearLayout(requireContext());
                categoryRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (categoryContainer.getChildCount() != 0) rowParams.topMargin = dp(4);
                categoryContainer.addView(categoryRow, rowParams);
                remainingWidth = dp(FILTER_CONTENT_WIDTH_DP);
            }
            categoryRow.addView(chip);
            remainingWidth -= chipWidth;
        }

        // Mod loader chips: only modpacks and mods are tied to a loader
        View loaderLabel = dialog.findViewById(R.id.search_mod_modloader_label);
        ViewGroup loaderRow = dialog.findViewById(R.id.search_mod_modloader_chips);
        loaderLabel.setVisibility(usesLoader ? View.VISIBLE : View.GONE);
        loaderRow.setVisibility(usesLoader ? View.VISIBLE : View.GONE);
        final String[] selectedLoader = {usesLoader ? mDraftLoader : null};
        for (int i = 0; i < MODLOADERS.length; i++) {
            TextView chip = (TextView) inflater.inflate(R.layout.item_toggle_chip, loaderRow, false);
            chip.setText(MODLOADER_LABELS[i]);
            chip.setTag(MODLOADERS[i]);
            chip.setSelected(MODLOADERS[i] == null ? selectedLoader[0] == null : MODLOADERS[i].equals(selectedLoader[0]));
            chip.setOnClickListener(v -> {
                selectedLoader[0] = (String) v.getTag();
                mDraftLoader = selectedLoader[0];
                for (int c = 0; c < loaderRow.getChildCount(); c++) {
                    View child = loaderRow.getChildAt(c);
                    Object tag = child.getTag();
                    child.setSelected(tag == null ? selectedLoader[0] == null : tag.equals(selectedLoader[0]));
                }
            });
            loaderRow.addView(chip);
        }

        SwitchCompat incompatibleSwitch = dialog.findViewById(R.id.search_mod_incompatible_switch);
        incompatibleSwitch.setChecked(mDraftIncompatible);
        incompatibleSwitch.setOnCheckedChangeListener((CompoundButton button, boolean checked) ->
                mDraftIncompatible = checked);

        // The version picker is a full screen fragment: the dialog has to make way for it
        dialog.findViewById(R.id.search_mod_mc_version_button).setOnClickListener(v -> {
            mKeepDraft = true;
            dialog.dismiss();
            VersionSelectorDialog.open(this, true, mDraftVersion, (id, snapshot) -> {
                mDraftVersion = id;
                displayFilterDialog();
            });
        });

        dialog.findViewById(R.id.search_mod_reset_filters).setOnClickListener(v -> {
            mDraftVersion = null;
            mDraftLoader = null;
            mDraftIncompatible = false;
            mDraftCategories.clear();
            selectedVersion.setText("");
            selectedLoader[0] = null;
            for (int c = 0; c < loaderRow.getChildCount(); c++) {
                loaderRow.getChildAt(c).setSelected(loaderRow.getChildAt(c).getTag() == null);
            }
            for (int c = 0; c < categoryContainer.getChildCount(); c++) {
                ViewGroup row = (ViewGroup) categoryContainer.getChildAt(c);
                for (int r = 0; r < row.getChildCount(); r++) row.getChildAt(r).setSelected(false);
            }
            incompatibleSwitch.setChecked(false);
        });

        dialog.findViewById(R.id.search_mod_apply_filters).setOnClickListener(v -> {
            mSearchFilters.mcVersion = mDraftVersion;
            mSearchFilters.loader = usesLoader ? selectedLoader[0] : null;
            mSearchFilters.showIncompatible = mDraftIncompatible;
            mSearchFilters.categories.clear();
            mSearchFilters.categories.addAll(mDraftCategories);
            mDialogDraftActive = false;
            searchMods(mSearchEditText.getText().toString());
            dialog.dismiss();
        });

        dialog.setOnDismissListener(d -> {
            if (!mKeepDraft) mDialogDraftActive = false;
            mKeepDraft = false;
        });

        Window window = dialog.getWindow();
        if (window != null) {
            // Never let the dialog grow past the screen: its content scrolls instead
            View card = dialog.findViewById(R.id.search_mod_filters_card);
            card.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.92f);
            window.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, Math.min(card.getMeasuredHeight(), maxHeight));
        }

        dialog.show();
    }
}
