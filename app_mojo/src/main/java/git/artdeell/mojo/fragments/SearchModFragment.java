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
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kdt.mcgui.ProgressLayout;

import git.artdeell.mojo.R;

import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.modding.modpacks.ModItemAdapter;
import git.artdeell.mojo.modding.modpacks.api.CommonApi;
import git.artdeell.mojo.modding.modpacks.api.ModpackApi;
import git.artdeell.mojo.modding.modpacks.models.Constants;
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


public class SearchModFragment extends Fragment implements ModItemAdapter.SearchResultCallback, ModItemAdapter.ItemCallback {

    public static final String TAG = "SearchModFragment";
    /** Fragment argument: set to false to browse individual mods instead of modpacks. */
    public static final String ARG_IS_MODPACK = "is_modpack";

    private static final int CARD_WIDTH_DP = 180;
    private static final int CARD_GAP_DP = 9;

    private static final int[] CATEGORY_LABELS = {
            R.string.ui_category_adventure, R.string.ui_category_technology, R.string.ui_category_magic,
            R.string.ui_category_exploration, R.string.ui_category_quests, R.string.ui_category_optimization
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
        mSearchFilters.isModpack = true;
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        modpackApi = new CommonApi(context.getString(R.string.curseforge_api_key));
        if (getArguments() != null) {
            mSearchFilters.isModpack = getArguments().getBoolean(ARG_IS_MODPACK, true);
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

        boolean modpack = mSearchFilters.isModpack;
        ((TextView) view.findViewById(R.id.search_mod_title))
                .setText(modpack ? R.string.ui_modpacks_title : R.string.ui_mods_title);
        ((TextView) view.findViewById(R.id.search_mod_subtitle))
                .setText(modpack ? R.string.ui_modpacks_subtitle : R.string.ui_mods_subtitle);
        mSearchEditText.setHint(modpack ? R.string.ui_search_modpacks : R.string.ui_search_mods);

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

        View chipAll = view.findViewById(R.id.search_mod_chip_all);
        View chipModrinth = view.findViewById(R.id.search_mod_chip_modrinth);
        View chipCurseforge = view.findViewById(R.id.search_mod_chip_curseforge);
        chipAll.setSelected(true);
        chipAll.setOnClickListener(v -> selectSource(chipAll, chipModrinth, chipCurseforge, ModItemAdapter.SOURCE_ALL));
        chipModrinth.setOnClickListener(v -> selectSource(chipAll, chipModrinth, chipCurseforge, Constants.SOURCE_MODRINTH));
        chipCurseforge.setOnClickListener(v -> selectSource(chipAll, chipModrinth, chipCurseforge, Constants.SOURCE_CURSEFORGE));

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

    private void selectSource(View all, View modrinth, View curseforge, int source) {
        all.setSelected(source == ModItemAdapter.SOURCE_ALL);
        modrinth.setSelected(source == Constants.SOURCE_MODRINTH);
        curseforge.setSelected(source == Constants.SOURCE_CURSEFORGE);
        mModItemAdapter.setSourceFilter(source);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    /** @return true when this fragment browses modpacks, false when it browses mods */
    public boolean isModpack() {
        return mSearchFilters.isModpack;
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
                mStatusTextView.setText(R.string.search_modpack_error);
                break;
            case ERROR_NO_RESULTS:
                mStatusTextView.setTextColor(getResources().getColor(R.color.ui_text_secondary));
                mStatusTextView.setText(R.string.search_modpack_no_result);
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
                        Tools.showError(requireContext(), R.string.search_modpack_download_error,
                                new IOException("Failed to load the mod(pack) details"));
                    }
                });
                return;
            }
            modpackApi.handleModpackInstallation(context, detail, 0);
        });
    }

    private void displayFilterDialog() {
        Dialog dialog = new Dialog(requireContext(), R.style.Nemesis_Ui_Dialog);
        dialog.setContentView(R.layout.dialog_mod_filters);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        TextView selectedVersion = dialog.findViewById(R.id.search_mod_selected_mc_version_textview);
        selectedVersion.setText(mSearchFilters.mcVersion);

        // Categories are purely informative for now: the apis do not share a category taxonomy.
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        ViewGroup categoryRow = dialog.findViewById(R.id.search_mod_category_chips);
        ViewGroup categoryRow2 = dialog.findViewById(R.id.search_mod_category_chips_2);
        for (int i = 0; i < CATEGORY_LABELS.length; i++) {
            TextView chip = (TextView) inflater.inflate(R.layout.item_toggle_chip,
                    i < 3 ? categoryRow : categoryRow2, false);
            chip.setText(CATEGORY_LABELS[i]);
            chip.setOnClickListener(v -> v.setSelected(!v.isSelected()));
            (i < 3 ? categoryRow : categoryRow2).addView(chip);
        }

        ViewGroup loaderRow = dialog.findViewById(R.id.search_mod_modloader_chips);
        final String[] selectedLoader = {mSearchFilters.loader};
        for (int i = 0; i < MODLOADERS.length; i++) {
            TextView chip = (TextView) inflater.inflate(R.layout.item_toggle_chip, loaderRow, false);
            chip.setText(MODLOADER_LABELS[i]);
            chip.setTag(MODLOADERS[i]);
            chip.setSelected(MODLOADERS[i] == null ? selectedLoader[0] == null : MODLOADERS[i].equals(selectedLoader[0]));
            chip.setOnClickListener(v -> {
                selectedLoader[0] = (String) v.getTag();
                for (int c = 0; c < loaderRow.getChildCount(); c++) {
                    View child = loaderRow.getChildAt(c);
                    Object tag = child.getTag();
                    child.setSelected(tag == null ? selectedLoader[0] == null : tag.equals(selectedLoader[0]));
                }
            });
            loaderRow.addView(chip);
        }

        // The version picker is a full screen fragment: the dialog has to make way for it
        dialog.findViewById(R.id.search_mod_mc_version_button).setOnClickListener(v -> {
            dialog.dismiss();
            VersionSelectorDialog.open(this, true, mSearchFilters.mcVersion, (id, snapshot) -> {
                mSearchFilters.mcVersion = id;
                displayFilterDialog();
            });
        });

        dialog.findViewById(R.id.search_mod_reset_filters).setOnClickListener(v -> {
            selectedVersion.setText("");
            selectedLoader[0] = null;
            for (int c = 0; c < loaderRow.getChildCount(); c++) {
                loaderRow.getChildAt(c).setSelected(loaderRow.getChildAt(c).getTag() == null);
            }
            for (int c = 0; c < categoryRow.getChildCount(); c++) categoryRow.getChildAt(c).setSelected(false);
            for (int c = 0; c < categoryRow2.getChildCount(); c++) categoryRow2.getChildAt(c).setSelected(false);
        });

        dialog.findViewById(R.id.search_mod_apply_filters).setOnClickListener(v -> {
            mSearchFilters.mcVersion = selectedVersion.getText().toString();
            mSearchFilters.loader = selectedLoader[0];
            searchMods(mSearchEditText.getText().toString());
            dialog.dismiss();
        });

        dialog.show();
    }
}
