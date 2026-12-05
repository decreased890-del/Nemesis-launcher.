package git.artdeell.nemesis.fragments;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.backgrounds.WallpaperTheme;
import git.artdeell.nemesis.booster.GameBoosterEngine;
import git.artdeell.nemesis.extra.ExtraConstants;
import git.artdeell.nemesis.extra.ExtraCore;
import git.artdeell.nemesis.instances.Instance;
import git.artdeell.nemesis.instances.Instances;
import git.artdeell.nemesis.modding.modpacks.models.SearchFilters;
import git.artdeell.nemesis.utils.FileUtils;

/**
 * Full-featured Instance Management page: Mods, Resource Packs, Shader Packs, Worlds,
 * Settings, Update Loader, Logs, Files & Folders, and Playtime & Info.
 */
public class InstanceManageFragment extends Fragment {
    public static final String TAG = "InstanceManageFragment";
    public static final String ARG_INSTANCE_ROOT = "instance_root";
    public static final String ARG_SECTION = "section";

    public static final int SECTION_MODS = 0;
    public static final int SECTION_RESOURCEPACKS = 1;
    public static final int SECTION_SHADERPACKS = 2;
    public static final int SECTION_WORLDS = 3;
    public static final int SECTION_SETTINGS = 4;
    public static final int SECTION_LOADER = 5;
    public static final int SECTION_LOGS = 6;
    public static final int SECTION_FILES = 7;
    public static final int SECTION_PLAYTIME = 8;

    private static final int[] TAB_IDS = {
            R.id.inst_tab_mods, R.id.inst_tab_resourcepacks, R.id.inst_tab_shaderpacks,
            R.id.inst_tab_worlds, R.id.inst_tab_settings, R.id.inst_tab_loader,
            R.id.inst_tab_logs, R.id.inst_tab_files, R.id.inst_tab_playtime
    };

    private static final class ContentItem {
        final File file;
        String displayName;
        String meta;
        boolean enabled;
        final boolean isMod;

        ContentItem(File file, String displayName, String meta, boolean enabled, boolean isMod) {
            this.file = file;
            this.displayName = displayName;
            this.meta = meta;
            this.enabled = enabled;
            this.isMod = isMod;
        }
    }

    private Instance mInstance;
    private String mDetectedLoader = "Vanilla";
    private int mSection = SECTION_MODS;

    private TextView mTitleView, mSubtitleView, mPlaytimeChip, mAddBtn, mEmptyView;
    private ImageView mIconView;
    private View mListToolbar;
    private EditText mSearchInput;
    private RecyclerView mRecycler;
    private ScrollView mDetailScroll;
    private LinearLayout mDetailContainer;

    private final List<ContentItem> mAllItems = new ArrayList<>();
    private final List<ContentItem> mFilteredItems = new ArrayList<>();
    private ContentAdapter mAdapter;
    private String mFilterQuery = "";

    public InstanceManageFragment() {
        super(R.layout.fragment_instance_manage);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mTitleView = view.findViewById(R.id.inst_title);
        mSubtitleView = view.findViewById(R.id.inst_subtitle);
        mPlaytimeChip = view.findViewById(R.id.inst_playtime_chip);
        mIconView = view.findViewById(R.id.inst_icon);
        mListToolbar = view.findViewById(R.id.inst_list_toolbar);
        mSearchInput = view.findViewById(R.id.inst_search_input);
        mAddBtn = view.findViewById(R.id.inst_add_btn);
        mRecycler = view.findViewById(R.id.inst_recycler);
        mEmptyView = view.findViewById(R.id.inst_empty_view);
        mDetailScroll = view.findViewById(R.id.inst_detail_scroll);
        mDetailContainer = view.findViewById(R.id.inst_detail_container);

        view.findViewById(R.id.inst_back_btn).setOnClickListener(v ->
                requireActivity().getOnBackPressedDispatcher().onBackPressed());

        view.findViewById(R.id.inst_play_btn).setOnClickListener(v -> {
            if (mInstance != null) {
                Instances.setSelectedInstance(mInstance);
            }
            ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
        });

        mRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new ContentAdapter();
        mRecycler.setAdapter(mAdapter);

        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                mFilterQuery = s == null ? "" : s.toString().trim().toLowerCase(Locale.ROOT);
                applyFilter();
            }
        });

        mAddBtn.setOnClickListener(v -> launchAddContent());

        for (int i = 0; i < TAB_IDS.length; i++) {
            final int sec = i;
            view.findViewById(TAB_IDS[i]).setOnClickListener(v -> selectSection(sec));
        }

        Bundle args = getArguments();
        if (args != null) {
            mSection = args.getInt(ARG_SECTION, SECTION_MODS);
        }
        loadInstance();
        WallpaperTheme.applyToViewTree(view, WallpaperTheme.current(requireContext()));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mInstance != null) {
            selectSection(mSection);
        }
    }

    private void loadInstance() {
        String targetRoot = getArguments() != null ? getArguments().getString(ARG_INSTANCE_ROOT) : null;
        NemesisApplication.sExecutorService.execute(() -> {
            Instance inst = null;
            try {
                if (targetRoot != null) {
                    for (Instance candidate : Instances.loadAllInstances()) {
                        if (candidate.getInstanceRoot() != null
                                && targetRoot.equals(candidate.getInstanceRoot().getName())) {
                            inst = candidate;
                            break;
                        }
                    }
                }
                if (inst == null) inst = Instances.loadSelectedInstance();
            } catch (Throwable ignored) {}

            final Instance resolved = inst;
            final String loader = detectLoader(resolved);
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                mInstance = resolved;
                mDetectedLoader = loader;
                bindHeader();
                selectSection(mSection);
            });
        });
    }

    private void bindHeader() {
        if (mInstance == null) {
            mTitleView.setText(R.string.main_menu_select_instance);
            mSubtitleView.setText("");
            return;
        }
        String name = Tools.validOrNullString(mInstance.name);
        String ver = Tools.validOrNullString(mInstance.versionId);
        mTitleView.setText(name != null ? name : (ver != null ? ver : "Instance"));
        mSubtitleView.setText((ver != null ? ver : "Unknown") + " · " + mDetectedLoader);

        File iconFile = mInstance.getInstanceIconLocation();
        if (iconFile != null && iconFile.canRead()) {
            mIconView.setImageBitmap(BitmapFactory.decodeFile(iconFile.getAbsolutePath()));
        } else {
            mIconView.setImageResource(R.drawable.ic_nemesis_mark);
        }

        String key = mInstance.getInstanceRoot() != null ? mInstance.getInstanceRoot().getName() : "default";
        long ms = GameBoosterEngine.getPlaytimeMs(requireContext(), key);
        mPlaytimeChip.setText(getString(R.string.instance_playtime_format,
                GameBoosterEngine.formatPlaytime(ms)));

        updateTabCounts();
    }

    private void updateTabCounts() {
        if (mInstance == null || getView() == null) return;
        File dir = mInstance.getGameDirectory();
        int mods = countEntries(new File(dir, "mods"), true);
        int rp = countEntries(new File(dir, "resourcepacks"), false);
        int sp = countEntries(new File(dir, "shaderpacks"), false);
        int worlds = countEntries(new File(dir, "saves"), false);
        ((TextView) getView().findViewById(R.id.inst_tab_mods))
                .setText(getString(R.string.instance_tab_mods) + " (" + mods + ")");
        ((TextView) getView().findViewById(R.id.inst_tab_resourcepacks))
                .setText(getString(R.string.instance_tab_resourcepacks) + " (" + rp + ")");
        ((TextView) getView().findViewById(R.id.inst_tab_shaderpacks))
                .setText(getString(R.string.instance_tab_shaderpacks) + " (" + sp + ")");
        ((TextView) getView().findViewById(R.id.inst_tab_worlds))
                .setText(getString(R.string.instance_tab_worlds) + " (" + worlds + ")");
    }

    private void selectSection(int section) {
        mSection = section;
        View root = getView();
        if (root != null) {
            for (int i = 0; i < TAB_IDS.length; i++) {
                View tab = root.findViewById(TAB_IDS[i]);
                tab.setSelected(i == section);
            }
        }
        boolean isList = section <= SECTION_WORLDS;
        mListToolbar.setVisibility(isList ? View.VISIBLE : View.GONE);
        mRecycler.setVisibility(isList ? View.VISIBLE : View.GONE);
        mEmptyView.setVisibility(View.GONE);
        mDetailScroll.setVisibility(isList ? View.GONE : View.VISIBLE);

        if (isList) {
            int addRes = R.string.instance_add_mods;
            if (section == SECTION_RESOURCEPACKS) addRes = R.string.instance_add_resourcepacks;
            else if (section == SECTION_SHADERPACKS) addRes = R.string.instance_add_shaderpacks;
            else if (section == SECTION_WORLDS) addRes = R.string.instance_add_worlds;
            mAddBtn.setText(addRes);
            loadDirectoryItems(section);
        } else {
            renderDetailSection(section);
        }
    }

    private void launchAddContent() {
        int contentType = SearchFilters.CONTENT_MOD;
        if (mSection == SECTION_RESOURCEPACKS) contentType = SearchFilters.CONTENT_RESOURCEPACK;
        else if (mSection == SECTION_SHADERPACKS) contentType = SearchFilters.CONTENT_SHADER;
        else if (mSection == SECTION_WORLDS) contentType = SearchFilters.CONTENT_WORLD;

        Bundle args = new Bundle();
        args.putBoolean(SearchModFragment.ARG_IS_MODPACK, false);
        args.putInt(SearchModFragment.ARG_CONTENT_TYPE, contentType);
        if (mInstance != null) {
            if (Tools.isValidString(mInstance.versionId)) {
                args.putString(SearchModFragment.ARG_MC_VERSION, mInstance.versionId);
            }
            if (!"Vanilla".equalsIgnoreCase(mDetectedLoader)) {
                args.putString(SearchModFragment.ARG_LOADER, mDetectedLoader);
            }
        }
        Tools.swapFragment(requireActivity(), SearchModFragment.class, SearchModFragment.TAG, args);
    }

    private void loadDirectoryItems(int section) {
        if (mInstance == null) return;
        File gameDir = mInstance.getGameDirectory();
        String sub = "mods";
        if (section == SECTION_RESOURCEPACKS) sub = "resourcepacks";
        else if (section == SECTION_SHADERPACKS) sub = "shaderpacks";
        else if (section == SECTION_WORLDS) sub = "saves";

        final File folder = new File(gameDir, sub);
        final boolean isModSection = section == SECTION_MODS;
        final boolean isWorlds = section == SECTION_WORLDS;

        NemesisApplication.sExecutorService.execute(() -> {
            List<ContentItem> found = new ArrayList<>();
            File[] children = folder.listFiles();
            if (children != null) {
                Arrays.sort(children, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
                for (File f : children) {
                    String fname = f.getName();
                    if (fname.startsWith(".")) continue;
                    if (isWorlds && !f.isDirectory()) continue;
                    if (isModSection) {
                        if (f.isDirectory()) continue;
                        if (!fname.endsWith(".jar") && !fname.endsWith(".jar.disabled")) continue;
                        boolean enabled = !fname.endsWith(".disabled");
                        String[] modInfo = readModJarMeta(f);
                        String title = modInfo[0] != null ? modInfo[0] : stripExt(fname);
                        String sizeStr = formatBytes(f.length());
                        String meta = (modInfo[1] != null ? modInfo[1] + " · " : "") + sizeStr
                                + (enabled ? "" : " · Disabled");
                        found.add(new ContentItem(f, title, meta, enabled, true));
                    } else {
                        long sz = f.isDirectory() ? dirSize(f, 0) : f.length();
                        String meta = (f.isDirectory() ? "Folder" : "Archive") + " · " + formatBytes(sz);
                        found.add(new ContentItem(f, stripExt(fname), meta, true, false));
                    }
                }
            }
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                mAllItems.clear();
                mAllItems.addAll(found);
                applyFilter();
                updateTabCounts();
            });
        });
    }

    private void applyFilter() {
        mFilteredItems.clear();
        for (ContentItem item : mAllItems) {
            if (mFilterQuery.isEmpty()
                    || item.displayName.toLowerCase(Locale.ROOT).contains(mFilterQuery)
                    || item.file.getName().toLowerCase(Locale.ROOT).contains(mFilterQuery)) {
                mFilteredItems.add(item);
            }
        }
        mAdapter.notifyDataSetChanged();
        if (mSection <= SECTION_WORLDS) {
            mEmptyView.setVisibility(mFilteredItems.isEmpty() ? View.VISIBLE : View.GONE);
            mRecycler.setVisibility(mFilteredItems.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private void renderDetailSection(int section) {
        mDetailContainer.removeAllViews();
        if (mInstance == null) return;
        File gameDir = mInstance.getGameDirectory();

        switch (section) {
            case SECTION_SETTINGS: {
                addSectionTitle("Instance Configuration");
                EditText nameEdit = addLabeledInput("Instance Name", mInstance.name == null ? "" : mInstance.name);
                EditText jvmEdit = addLabeledInput("Custom JVM Arguments", mInstance.jvmArgs == null ? "" : mInstance.jvmArgs);

                SwitchCompat sharedSwitch = addSwitchRow("Use Shared Game Directory",
                        "Share mods, saves, and configs with other shared instances.",
                        mInstance.sharedData);

                LinearLayout btnRow = new LinearLayout(requireContext());
                btnRow.setOrientation(LinearLayout.HORIZONTAL);
                btnRow.setPadding(0, dp(10), 0, 0);

                Button saveBtn = makeActionButton("Save Changes", true);
                saveBtn.setOnClickListener(v -> {
                    mInstance.name = nameEdit.getText().toString().trim();
                    String args = jvmEdit.getText().toString().trim();
                    mInstance.jvmArgs = args.isEmpty() ? null : args;
                    mInstance.sharedData = sharedSwitch.isChecked();
                    mInstance.maybeWrite();
                    bindHeader();
                    Toast.makeText(requireContext(), "Instance settings saved", Toast.LENGTH_SHORT).show();
                });
                btnRow.addView(saveBtn);

                Button advBtn = makeActionButton("Full Instance Editor", false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMarginStart(dp(8));
                advBtn.setLayoutParams(lp);
                advBtn.setOnClickListener(v -> {
                    Instances.setSelectedInstance(mInstance);
                    Bundle b = new Bundle();
                    b.putBoolean(InstanceEditorFragment.BUNDLE_CREATE_MODE, false);
                    Tools.swapFragment(requireActivity(), InstanceEditorFragment.class,
                            InstanceEditorFragment.TAG, b);
                });
                btnRow.addView(advBtn);

                Button delBtn = makeActionButton("Delete Instance", false);
                delBtn.setTextColor(0xFFFF7A7E);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.setMarginStart(dp(8));
                delBtn.setLayoutParams(dlp);
                delBtn.setOnClickListener(v -> confirmDeleteInstance());
                btnRow.addView(delBtn);

                mDetailContainer.addView(btnRow);
                break;
            }
            case SECTION_LOADER: {
                addSectionTitle("Minecraft & Modloader");
                addInfoCard("Minecraft Version", Tools.validOrNullString(mInstance.versionId) != null ? mInstance.versionId : "Unset");
                addInfoCard("Installed Modloader", mDetectedLoader);
                Button editLoaderBtn = makeActionButton("Change Version / Update Modloader", true);
                editLoaderBtn.setOnClickListener(v -> {
                    Instances.setSelectedInstance(mInstance);
                    Bundle b = new Bundle();
                    b.putBoolean(InstanceEditorFragment.BUNDLE_CREATE_MODE, false);
                    Tools.swapFragment(requireActivity(), InstanceEditorFragment.class,
                            InstanceEditorFragment.TAG, b);
                });
                mDetailContainer.addView(editLoaderBtn);
                break;
            }
            case SECTION_LOGS: {
                addSectionTitle("Instance Logs & Crash Reports");
                File latestLog = new File(gameDir, "logs/latest.log");
                LinearLayout topBtns = new LinearLayout(requireContext());
                topBtns.setOrientation(LinearLayout.HORIZONTAL);
                Button refresh = makeActionButton("Refresh", false);
                Button copy = makeActionButton("Copy Log", false);
                Button share = makeActionButton("Share Log", true);
                LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                p1.setMarginStart(dp(8));
                copy.setLayoutParams(p1);
                share.setLayoutParams(p1);
                topBtns.addView(refresh);
                topBtns.addView(copy);
                topBtns.addView(share);
                mDetailContainer.addView(topBtns);

                TextView logBox = new TextView(requireContext());
                logBox.setBackgroundResource(R.drawable.bg_glass_row);
                logBox.setPadding(dp(10), dp(10), dp(10), dp(10));
                logBox.setTextColor(0xFFD6DAE2);
                logBox.setTextSize(10f);
                logBox.setTypeface(android.graphics.Typeface.MONOSPACE);
                LinearLayout.LayoutParams lbp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lbp.topMargin = dp(8);
                logBox.setLayoutParams(lbp);
                mDetailContainer.addView(logBox);

                Runnable loadLog = () -> NemesisApplication.sExecutorService.execute(() -> {
                    String content = readTail(latestLog, 14000);
                    Tools.runOnUiThread(() -> {
                        if (isAdded()) {
                            logBox.setText(content.isEmpty() ? "No logs/latest.log found for this instance yet." : content);
                        }
                    });
                });
                loadLog.run();
                refresh.setOnClickListener(v -> loadLog.run());
                copy.setOnClickListener(v -> {
                    ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("Minecraft Log", logBox.getText()));
                        Toast.makeText(requireContext(), "Log copied to clipboard", Toast.LENGTH_SHORT).show();
                    }
                });
                share.setOnClickListener(v -> Tools.shareLog(requireContext()));
                break;
            }
            case SECTION_FILES: {
                addSectionTitle("Files & Folders");
                addFolderRow("Instance Root", gameDir);
                addFolderRow("Mods Folder", new File(gameDir, "mods"));
                addFolderRow("Resource Packs", new File(gameDir, "resourcepacks"));
                addFolderRow("Shader Packs", new File(gameDir, "shaderpacks"));
                addFolderRow("Worlds (saves)", new File(gameDir, "saves"));
                addFolderRow("Configs", new File(gameDir, "config"));
                addFolderRow("Logs", new File(gameDir, "logs"));
                break;
            }
            case SECTION_PLAYTIME: {
                addSectionTitle("Playtime & Statistics");
                String key = mInstance.getInstanceRoot() != null ? mInstance.getInstanceRoot().getName() : "default";
                long ms = GameBoosterEngine.getPlaytimeMs(requireContext(), key);
                int sessions = GameBoosterEngine.getSessionCount(requireContext(), key);
                addInfoCard("Total Playtime", GameBoosterEngine.formatPlaytime(ms));
                addInfoCard("Recorded Sessions", String.valueOf(sessions));
                addInfoCard("Minecraft Version", Tools.validOrNullString(mInstance.versionId) != null ? mInstance.versionId : "Unset");
                addInfoCard("Modloader", mDetectedLoader);
                addInfoCard("Game Directory", gameDir.getAbsolutePath());
                TextView sizeView = addInfoCard("Disk Usage", "Calculating…");
                NemesisApplication.sExecutorService.execute(() -> {
                    String sz = formatBytes(dirSize(gameDir, 0));
                    Tools.runOnUiThread(() -> {
                        if (isAdded()) sizeView.setText(sz);
                    });
                });
                break;
            }
        }
    }

    private void confirmDeleteInstance() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Delete Instance")
                .setMessage("Delete \"" + mTitleView.getText() + "\" and all of its files?")
                .setPositiveButton(R.string.global_delete, (d, w) -> {
                    NemesisApplication.sExecutorService.execute(() -> {
                        try {
                            Instances.removeInstance(mInstance);
                        } catch (Throwable ignored) {}
                        Tools.runOnUiThread(() -> {
                            if (isAdded()) Tools.backToMainMenu(requireActivity());
                        });
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void addSectionTitle(String title) {
        TextView tv = new TextView(requireContext());
        tv.setText(title);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(14f);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        tv.setLayoutParams(lp);
        mDetailContainer.addView(tv);
    }

    private EditText addLabeledInput(String label, String initial) {
        TextView lbl = new TextView(requireContext());
        lbl.setText(label);
        lbl.setTextColor(0xB8FFFFFF);
        lbl.setTextSize(11f);
        mDetailContainer.addView(lbl);

        EditText et = new EditText(requireContext());
        et.setText(initial);
        et.setTextColor(0xFFFFFFFF);
        et.setTextSize(12.5f);
        et.setBackgroundResource(R.drawable.bg_glass_row);
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(10);
        et.setLayoutParams(lp);
        mDetailContainer.addView(et);
        return et;
    }

    private SwitchCompat addSwitchRow(String title, String summary, boolean checked) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackgroundResource(R.drawable.bg_glass_row);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(8);
        row.setLayoutParams(rlp);

        LinearLayout textCol = new LinearLayout(requireContext());
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textCol.setLayoutParams(tlp);

        TextView t = new TextView(requireContext());
        t.setText(title);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(12.5f);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        textCol.addView(t);

        TextView s = new TextView(requireContext());
        s.setText(summary);
        s.setTextColor(0xA8FFFFFF);
        s.setTextSize(10.5f);
        textCol.addView(s);

        SwitchCompat sw = new SwitchCompat(requireContext());
        sw.setChecked(checked);
        row.addView(textCol);
        row.addView(sw);
        mDetailContainer.addView(row);
        return sw;
    }

    private TextView addInfoCard(String label, String value) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackgroundResource(R.drawable.bg_glass_row);
        card.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        card.setLayoutParams(lp);

        TextView k = new TextView(requireContext());
        k.setText(label);
        k.setTextColor(0xB0FFFFFF);
        k.setTextSize(11.5f);
        k.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(requireContext());
        v.setText(value);
        v.setTextColor(0xFFFFFFFF);
        v.setTextSize(12f);
        v.setTypeface(null, android.graphics.Typeface.BOLD);

        card.addView(k);
        card.addView(v);
        mDetailContainer.addView(card);
        return v;
    }

    private void addFolderRow(String label, File dir) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackgroundResource(R.drawable.bg_glass_row);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);

        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = new TextView(requireContext());
        t.setText(label);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(12.5f);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        col.addView(t);

        TextView p = new TextView(requireContext());
        p.setText(dir.getAbsolutePath());
        p.setTextColor(0x98FFFFFF);
        p.setTextSize(10f);
        col.addView(p);

        TextView open = new TextView(requireContext());
        open.setText("Open");
        open.setTextColor(0xFFFFFFFF);
        open.setTextSize(11f);
        open.setBackgroundResource(R.drawable.bg_pill_outline);
        open.setPadding(dp(12), dp(5), dp(12), dp(5));
        row.setOnClickListener(v -> {
            FileUtils.ensureDirectorySilently(dir);
            Tools.openPath(requireContext(), dir, false);
        });

        row.addView(col);
        row.addView(open);
        mDetailContainer.addView(row);
    }

    private Button makeActionButton(String text, boolean primary) {
        Button b = new Button(requireContext());
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(11.5f);
        b.setBackgroundResource(primary ? R.drawable.bg_purple_cta : R.drawable.bg_pill_outline);
        b.setPadding(dp(14), dp(6), dp(14), dp(6));
        return b;
    }

    private final class ContentAdapter extends RecyclerView.Adapter<ContentAdapter.Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_instance_content, parent, false);
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            ContentItem item = mFilteredItems.get(position);
            h.name.setText(item.displayName);
            h.meta.setText(item.meta);
            h.toggle.setOnCheckedChangeListener(null);
            if (item.isMod) {
                h.toggle.setVisibility(View.VISIBLE);
                h.toggle.setChecked(item.enabled);
                h.toggle.setOnCheckedChangeListener((btn, checked) -> toggleMod(item, checked));
            } else {
                h.toggle.setVisibility(View.GONE);
            }
            h.delete.setOnClickListener(v -> deleteItem(item));
        }

        @Override
        public int getItemCount() {
            return mFilteredItems.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final TextView name, meta;
            final SwitchCompat toggle;
            final ImageButton delete;

            Holder(@NonNull View itemView) {
                super(itemView);
                name = itemView.findViewById(R.id.inst_item_name);
                meta = itemView.findViewById(R.id.inst_item_meta);
                toggle = itemView.findViewById(R.id.inst_item_toggle);
                delete = itemView.findViewById(R.id.inst_item_delete);
            }
        }
    }

    private void toggleMod(ContentItem item, boolean enable) {
        File cur = item.file;
        String name = cur.getName();
        File target;
        if (enable && name.endsWith(".disabled")) {
            target = new File(cur.getParentFile(), name.substring(0, name.length() - ".disabled".length()));
        } else if (!enable && !name.endsWith(".disabled")) {
            target = new File(cur.getParentFile(), name + ".disabled");
        } else {
            return;
        }
        if (cur.renameTo(target)) {
            loadDirectoryItems(mSection);
        }
    }

    private void deleteItem(ContentItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Remove " + item.displayName)
                .setMessage("Delete " + item.file.getName() + " from this instance?")
                .setPositiveButton(R.string.global_delete, (d, w) -> {
                    NemesisApplication.sExecutorService.execute(() -> {
                        if (item.file.isDirectory()) {
                            try { org.apache.commons.io.FileUtils.deleteDirectory(item.file); } catch (Throwable ignored) {}
                        } else {
                            //noinspection ResultOfMethodCallIgnored
                            item.file.delete();
                        }
                        Tools.runOnUiThread(() -> {
                            if (isAdded()) loadDirectoryItems(mSection);
                        });
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static String detectLoader(@Nullable Instance instance) {
        if (instance == null || instance.getInstanceRoot() == null) return "Vanilla";
        File root = instance.getInstanceRoot();
        if (new File(root, "libraries/net/fabricmc/fabric-loader").exists()) return "Fabric";
        if (new File(root, "libraries/net/neoforged/neoforge").exists()) return "NeoForge";
        if (new File(root, "libraries/net/minecraftforge/forge").exists()) return "Forge";
        if (new File(root, "libraries/org/quiltmc/quilt-loader").exists()) return "Quilt";
        return "Vanilla";
    }

    private static int countEntries(File dir, boolean jarsOnly) {
        File[] list = dir.listFiles();
        if (list == null) return 0;
        int n = 0;
        for (File f : list) {
            if (f.getName().startsWith(".")) continue;
            if (jarsOnly) {
                if (!f.isDirectory() && (f.getName().endsWith(".jar") || f.getName().endsWith(".jar.disabled"))) n++;
            } else {
                n++;
            }
        }
        return n;
    }

    private static String[] readModJarMeta(File file) {
        String[] out = new String[]{null, null};
        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry fabric = zip.getEntry("fabric.mod.json");
            if (fabric != null) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(zip.getInputStream(fabric), StandardCharsets.UTF_8))) {
                    JsonObject obj = JsonParser.parseReader(br).getAsJsonObject();
                    if (obj.has("name")) out[0] = obj.get("name").getAsString();
                    if (obj.has("version")) out[1] = obj.get("version").getAsString();
                    return out;
                }
            }
            ZipEntry quilt = zip.getEntry("quilt.mod.json");
            if (quilt != null) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(zip.getInputStream(quilt), StandardCharsets.UTF_8))) {
                    JsonObject root = JsonParser.parseReader(br).getAsJsonObject();
                    JsonObject ql = root.getAsJsonObject("quilt_loader");
                    if (ql != null) {
                        if (ql.has("version")) out[1] = ql.get("version").getAsString();
                        JsonObject md = ql.getAsJsonObject("metadata");
                        if (md != null && md.has("name")) out[0] = md.get("name").getAsString();
                    }
                    return out;
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String stripExt(String name) {
        if (name.endsWith(".jar.disabled")) return name.substring(0, name.length() - 13);
        if (name.endsWith(".jar") || name.endsWith(".zip")) return name.substring(0, name.length() - 4);
        return name;
    }

    private static long dirSize(File f, int depth) {
        if (f == null || !f.exists() || depth > 5) return 0;
        if (!f.isDirectory()) return f.length();
        long sum = 0;
        File[] list = f.listFiles();
        if (list != null) {
            for (File c : list) sum += dirSize(c, depth + 1);
        }
        return sum;
    }

    private static String formatBytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        if (b < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0));
    }

    private static String readTail(File file, int maxChars) {
        if (!file.canRead()) return "";
        try (FileInputStream fis = new FileInputStream(file)) {
            long len = file.length();
            if (len > maxChars) {
                long skip = len - maxChars;
                while (skip > 0) {
                    long s = fis.skip(skip);
                    if (s <= 0) break;
                    skip -= s;
                }
            }
            byte[] buf = new byte[(int) Math.min(len, maxChars)];
            int read = 0;
            while (read < buf.length) {
                int r = fis.read(buf, read, buf.length - read);
                if (r < 0) break;
                read += r;
            }
            return new String(buf, 0, read, StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
