package git.artdeell.nemesis.fragments;

import android.content.Context;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.backgrounds.WallpaperTheme;
import git.artdeell.nemesis.contracts.OpenDocumentWithExtension;
import git.artdeell.nemesis.modding.modpacks.api.ContentInstaller;
import git.artdeell.nemesis.rust.RustClientManager;
import git.artdeell.nemesis.utils.FileUtils;

/**
 * Rust Edition content library. Shows the worlds, resource packs and shader packs of the
 * Starling game folder with logos, and lets the user import and remove them — the Rust
 * counterpart of the instance management screen on the Java side. The Mods tab lists the
 * native mods bundled with the Rust engine; file-backed sections let the user import and
 * remove worlds, resource packs and shader packs.
 */
public class RustContentFragment extends Fragment {
    public static final String TAG = "RustContentFragment";

    // Section ids match the tab order: mods, worlds, resource packs, shader packs.
    public static final int SECTION_MODS = 0;
    public static final int SECTION_WORLDS = 1;
    public static final int SECTION_RESOURCEPACKS = 2;
    public static final int SECTION_SHADERPACKS = 3;

    private static final int[] TAB_IDS = {
            R.id.rust_tab_mods, R.id.rust_tab_worlds, R.id.rust_tab_resourcepacks, R.id.rust_tab_shaderpacks
    };
    private static final int[] TAB_LABELS = {
            R.string.instance_tab_mods, R.string.instance_tab_worlds,
            R.string.instance_tab_resourcepacks, R.string.instance_tab_shaderpacks
    };
    // Indexed by tab position (mods, worlds, resource packs, shader packs); unused for mods.
    private static final int[] ADD_LABELS = {
            0, R.string.instance_add_worlds, R.string.instance_add_resourcepacks, R.string.instance_add_shaderpacks
    };

    private static final String DIR_SAVES = "saves";
    private static final String DIR_RESOURCEPACKS = "resourcepacks";
    private static final String DIR_SHADERPACKS = "shaderpacks";

    /** The native mods that ship inside the Rust engine. */
    private static final String[] NATIVE_MOD_NAMES = {
            "Chunksmith Bridge", "Sunny Evolution", "Armor HUD", "Universal Bone Meal"
    };
    private static final int[] NATIVE_MOD_ICONS = {
            R.drawable.ic_native_mod_cb, R.drawable.ic_native_mod_se,
            R.drawable.ic_native_mod_ah, R.drawable.ic_native_mod_ub
    };

    private static final class ContentItem {
        final File file;
        final String displayName;
        final String meta;
        /** Drawable for native mods; 0 for file-system items. */
        final int iconRes;

        ContentItem(File file, String displayName, String meta) {
            this(file, displayName, meta, 0);
        }

        ContentItem(File file, String displayName, String meta, int iconRes) {
            this.file = file;
            this.displayName = displayName;
            this.meta = meta;
            this.iconRes = iconRes;
        }

        boolean isNativeMod() {
            return iconRes != 0;
        }
    }

    private int mSection = SECTION_MODS;
    private TextView mTitleView, mSubtitleView;
    private TextView[] mTabs;
    private EditText mSearchInput;
    private TextView mAddButton;
    private RecyclerView mRecycler;
    private TextView mEmptyView;

    private final List<ContentItem> mAllItems = new ArrayList<>();
    private final List<ContentItem> mFilteredItems = new ArrayList<>();
    private ContentAdapter mAdapter;
    private String mFilterQuery = "";

    private final ActivityResultLauncher<Object> mImportLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("zip"), this::importArchive);

    public RustContentFragment() {
        super(R.layout.fragment_rust_content);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mTitleView = view.findViewById(R.id.rust_content_title);
        mSubtitleView = view.findViewById(R.id.rust_content_subtitle);
        mSearchInput = view.findViewById(R.id.rust_content_search);
        mAddButton = view.findViewById(R.id.rust_content_import);
        mRecycler = view.findViewById(R.id.rust_content_list);
        mEmptyView = view.findViewById(R.id.rust_content_empty);

        File gameDir = RustClientManager.getActiveGameDir(requireContext());
        mSubtitleView.setText(gameDir.getAbsolutePath());

        mTabs = new TextView[TAB_IDS.length];
        for (int i = 0; i < TAB_IDS.length; i++) {
            mTabs[i] = view.findViewById(TAB_IDS[i]);
            final int section = i;
            mTabs[i].setOnClickListener(v -> selectSection(section));
        }

        view.findViewById(R.id.rust_content_back).setOnClickListener(v ->
                Tools.removeCurrentFragment(requireActivity()));

        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                mFilterQuery = s.toString().trim().toLowerCase(Locale.ROOT);
                applyFilter();
            }
        });

        mAddButton.setOnClickListener(v -> mImportLauncher.launch(new Object()));

        mRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new ContentAdapter();
        mRecycler.setAdapter(mAdapter);

        selectSection(mSection);
        WallpaperTheme.applyToViewTree(view, WallpaperTheme.current(requireContext()));
    }

    @Override
    public void onResume() {
        super.onResume();
        // Content can change while the page is open (game running in the background, installs)
        loadDirectoryItems(mSection);
    }

    private File folderFor(int section) {
        File gameDir = RustClientManager.getActiveGameDir(requireContext());
        String sub = section == SECTION_WORLDS ? DIR_SAVES
                : section == SECTION_RESOURCEPACKS ? DIR_RESOURCEPACKS
                : section == SECTION_SHADERPACKS ? DIR_SHADERPACKS
                : DIR_SAVES; // SECTION_MODS never reaches here (bundled list)
        File dir = new File(gameDir, sub);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    private void selectSection(int section) {
        mSection = section;
        for (int i = 0; i < mTabs.length; i++) {
            mTabs[i].setSelected(i == section);
        }
        if (section == SECTION_MODS) {
            mAddButton.setVisibility(View.GONE);
        } else {
            mAddButton.setVisibility(View.VISIBLE);
            mAddButton.setText(ADD_LABELS[section]);
        }
        loadDirectoryItems(section);
    }

    private void loadDirectoryItems(int section) {
        if (section == SECTION_MODS) {
            NemesisApplication.sExecutorService.execute(() -> {
                int[] counts = queryTabCounts();
                Tools.runOnUiThread(() -> {
                    if (!isAdded()) return;
                    mAllItems.clear();
                    for (int i = 0; i < NATIVE_MOD_NAMES.length; i++) {
                        mAllItems.add(new ContentItem(null, NATIVE_MOD_NAMES[i],
                                getString(R.string.rust_native_mod_meta), NATIVE_MOD_ICONS[i]));
                    }
                    applyFilter();
                    applyTabCounts(counts);
                });
            });
            return;
        }
        final File folder = folderFor(section);
        final boolean worlds = section == SECTION_WORLDS;

        NemesisApplication.sExecutorService.execute(() -> {
            List<ContentItem> found = new ArrayList<>();
            File[] children = folder.listFiles();
            if (children != null) {
                Arrays.sort(children, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
                for (File f : children) {
                    String fname = f.getName();
                    if (fname.startsWith(".")) continue;
                    if (worlds) {
                        if (!f.isDirectory()) continue;
                    } else {
                        // Resource packs and shader packs work both as archives and as folders
                        if (!f.isDirectory() && !fname.toLowerCase(Locale.ROOT).endsWith(".zip")) continue;
                    }
                    long sz = f.isDirectory() ? dirSize(f, 0) : f.length();
                    String meta = (f.isDirectory() ? "Folder" : "Archive") + " · " + formatBytes(sz);
                    // World folders may contain dots in their names; only packs lose their extension
                    String display = (!worlds && fname.toLowerCase(Locale.ROOT).endsWith(".zip"))
                            ? stripExt(fname) : fname;
                    found.add(new ContentItem(f, display, meta));
                }
            }
            List<ContentItem> items = found;
            int[] counts = queryTabCounts();
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                mAllItems.clear();
                mAllItems.addAll(items);
                applyFilter();
                applyTabCounts(counts);
            });
        });
    }

    /** I/O for the tab badges. Must run off the main thread: the game dir lives on shared
     *  storage (FUSE), where listFiles() can block and can return null on error. */
    private int[] queryTabCounts() {
        int[] counts = new int[4];
        counts[0] = NATIVE_MOD_NAMES.length;
        final Context context = getContext();
        if (context == null) return counts;
        try {
            File gameDir = RustClientManager.getActiveGameDir(context);
            // Tab order: mods, worlds, resource packs, shader packs
            String[] subs = {DIR_SAVES, DIR_RESOURCEPACKS, DIR_SHADERPACKS};
            for (int i = 0; i < subs.length; i++) {
                File dir = new File(gameDir, subs[i]);
                File[] children = dir.isDirectory() ? dir.listFiles() : null;
                int n = 0;
                if (children != null) {
                    // Worlds live in saves/ and only count as folders; packs count archives and folders.
                    boolean worldsOnly = DIR_SAVES.equals(subs[i]);
                    for (File f : children) {
                        String fname = f.getName();
                        if (fname.startsWith(".")) continue;
                        if (worldsOnly
                                ? f.isDirectory()
                                : (f.isDirectory() || fname.toLowerCase(Locale.ROOT).endsWith(".zip"))) n++;
                    }
                }
                counts[i + 1] = n;
            }
        } catch (Throwable t) {
            // Storage I/O must never kill the library screen; badges just read 0.
            android.util.Log.w("RustContentFragment", "Counting Rust folders failed", t);
        }
        return counts;
    }

    private void applyTabCounts(int[] counts) {
        if (getView() == null || mTabs == null) return;
        for (int i = 0; i < mTabs.length; i++) {
            mTabs[i].setText(getString(TAB_LABELS[i]) + " (" + counts[i] + ")");
        }
    }

    private void applyFilter() {
        mFilteredItems.clear();
        for (ContentItem item : mAllItems) {
            if (mFilterQuery.isEmpty()
                    || item.displayName.toLowerCase(Locale.ROOT).contains(mFilterQuery)
                    || (item.file != null && item.file.getName().toLowerCase(Locale.ROOT).contains(mFilterQuery))) {
                mFilteredItems.add(item);
            }
        }
        if (mAdapter != null) mAdapter.notifyDataSetChanged();
        mEmptyView.setVisibility(mFilteredItems.isEmpty() ? View.VISIBLE : View.GONE);
        mRecycler.setVisibility(mFilteredItems.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Handles a picked .zip: a world is extracted into {@code saves/}, a pack is copied into its folder. */
    private void importArchive(@Nullable Uri uri) {
        if (uri == null) return;
        final int section = mSection;
        if (section == SECTION_MODS) return;
        final File targetDir = folderFor(section);
        final String displayName = queryDisplayName(uri);

        NemesisApplication.sExecutorService.execute(() -> {
            try {
                final android.content.Context app = getContext() != null
                        ? getContext().getApplicationContext() : null;
                if (app == null) return;
                if (section == SECTION_WORLDS) {
                    File cacheDir = new File(app.getCacheDir(), "world-import");
                    //noinspection ResultOfMethodCallIgnored
                    cacheDir.mkdirs();
                    File cached = new File(cacheDir, displayName != null ? displayName : "import.zip");
                    copyUriToFile(app, uri, cached);
                    try {
                        File destination = ContentInstaller.extractWorld(cached, targetDir, cached.getName());
                        Tools.runOnUiThread(() -> {
                            if (!isAdded()) return;
                            Toast.makeText(requireContext(), R.string.rust_library_toast_world,
                                    Toast.LENGTH_SHORT).show();
                            loadDirectoryItems(mSection);
                        });
                    } finally {
                        //noinspection ResultOfMethodCallIgnored
                        cached.delete();
                    }
                } else {
                    String name = displayName != null ? displayName : "pack.zip";
                    name = FileUtils.escapeFileName(name.replace('\\', '_').replace('/', '_'));
                    if (name.isEmpty()) name = "pack.zip";
                    File destination = uniqueFile(targetDir, name);
                    copyUriToFile(app, uri, destination);
                    final String importedName = destination.getName();
                    Tools.runOnUiThread(() -> {
                        if (!isAdded()) return;
                        Toast.makeText(requireContext(),
                                getString(R.string.rust_library_toast_imported, importedName),
                                Toast.LENGTH_SHORT).show();
                        loadDirectoryItems(mSection);
                    });
                }
            } catch (Exception e) {
            android.content.Context ctx = getContext();
            if (ctx != null) {
                git.artdeell.nemesis.Tools.showErrorRemote(ctx,
                        R.string.rust_library_toast_error,
                        e instanceof Exception ? (Exception) e : new Exception(e));
            }
        }
        });
    }

    @Nullable
    private String queryDisplayName(Uri uri) {
        try (Cursor cursor = requireContext().getContentResolver()
                .query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index != -1) return cursor.getString(index);
            }
        } catch (Exception ignored) {
            // keep the fallback name
        }
        return null;
    }

    private void copyUriToFile(android.content.Context app, Uri uri, File destination) throws java.io.IOException {
        FileUtils.ensureParentDirectory(destination);
        try (InputStream in = app.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(destination)) {
            if (in == null) throw new java.io.IOException("Could not open the picked file");
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
        }
    }

    private static File uniqueFile(File directory, String name) {
        File candidate = new File(directory, name);
        if (!candidate.exists()) return candidate;
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        int suffix = 1;
        do {
            candidate = new File(directory, base + " (" + (++suffix) + ")" + ext);
        } while (candidate.exists());
        return candidate;
    }

    private void showNativeModInfo(ContentItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle(item.displayName)
                .setMessage(getString(R.string.rust_native_mod_info, item.displayName))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void deleteItem(ContentItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.rust_library_remove_title, item.displayName))
                .setMessage(getString(R.string.rust_library_remove_message, item.file.getName()))
                .setPositiveButton(R.string.global_delete, (d, w) -> {
                    NemesisApplication.sExecutorService.execute(() -> {
                        if (item.file.isDirectory()) {
                            try { org.apache.commons.io.FileUtils.deleteDirectory(item.file); }
                            catch (Throwable ignored) {}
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

    private final class ContentAdapter extends RecyclerView.Adapter<ContentAdapter.Holder> {
        private static final int NO_ART_RES_WORLD = R.drawable.ic_nav_worlds;
        private static final int NO_ART_RES_PACK = R.drawable.ic_nav_backgrounds;

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_instance_content, parent, false);
            // The Rust library has no per-item toggle; reuse the row for the action button look
            v.findViewById(R.id.inst_item_toggle).setVisibility(View.GONE);
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            ContentItem item = mFilteredItems.get(position);
            h.name.setText(item.displayName);
            h.meta.setText(item.meta);
            if (item.isNativeMod()) {
                h.delete.setVisibility(View.GONE);
                h.icon.setImageTintList(null);
                h.icon.setPadding(0, 0, 0, 0);
                h.icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
                h.icon.setImageResource(item.iconRes);
                h.itemView.setOnClickListener(v -> showNativeModInfo(item));
            } else {
                h.delete.setVisibility(View.VISIBLE);
                h.delete.setOnClickListener(v -> deleteItem(item));
                h.itemView.setOnClickListener(null);
                h.itemView.setClickable(false);
                bindIcon(h.icon, item);
            }
        }

        private void bindIcon(ImageView iconView, ContentItem item) {
            String key = item.file.getAbsolutePath();
            iconView.setTag(key);
            int fallbackRes = mSection == SECTION_WORLDS ? NO_ART_RES_WORLD : NO_ART_RES_PACK;
            setFallback(iconView, fallbackRes);
            NemesisApplication.sExecutorService.execute(() -> {
                Bitmap art = loadItemIcon(item, mSection == SECTION_WORLDS ? "icon.png" : "pack.png");
                Tools.runOnUiThread(() -> {
                    if (!isAdded() || !key.equals(iconView.getTag())) return;
                    if (art != null) {
                        int pad = 0;
                        iconView.setImageTintList(null);
                        iconView.setPadding(pad, pad, pad, pad);
                        iconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        iconView.setImageBitmap(art);
                    }
                });
            });
        }

        private void setFallback(ImageView iconView, int res) {
            int pad = dp(5);
            iconView.setPadding(pad, pad, pad, pad);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconView.setImageResource(res);
            WallpaperTheme.Palette pal = WallpaperTheme.current(iconView.getContext());
            iconView.setImageTintList(ColorStateList.valueOf(pal.accentLight));
        }

        private Bitmap loadItemIcon(ContentItem item, String entryName) {
            File file = item.file;
            if (file.isDirectory()) {
                File art = new File(file, entryName);
                if (art.isFile()) {
                    try (InputStream in = new FileInputStream(art)) {
                        return decodeScaled(in);
                    } catch (Exception ignored) {
                        return null;
                    }
                }
                return null;
            }
            if (file.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                try (ZipFile zip = new ZipFile(file)) {
                    ZipEntry entry = zip.getEntry(entryName);
                    if (entry == null) {
                        // pack art can sit in a single top-level folder inside the archive
                        java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
                        while (entries.hasMoreElements()) {
                            ZipEntry candidate = entries.nextElement();
                            String name = candidate.getName();
                            if (name.toLowerCase(Locale.ROOT).endsWith("/" + entryName)
                                    && name.indexOf('/') == name.lastIndexOf('/')) {
                                entry = candidate;
                                break;
                            }
                        }
                    }
                    if (entry == null || entry.isDirectory() || entry.getSize() > 4 * 1024 * 1024) return null;
                    try (InputStream in = zip.getInputStream(entry)) {
                        return decodeScaled(in);
                    }
                } catch (Exception ignored) {
                    return null;
                }
            }
            return null;
        }

        private Bitmap decodeScaled(InputStream in) {
            // Decode at most ~64px artwork: rows are small and pack art can be large
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = 4;
                return BitmapFactory.decodeStream(in, null, opts);
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        public int getItemCount() {
            return mFilteredItems.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ImageView icon;
            final TextView name, meta;
            final ImageButton delete;

            Holder(@NonNull View itemView) {
                super(itemView);
                icon = itemView.findViewById(R.id.inst_item_icon);
                name = itemView.findViewById(R.id.inst_item_name);
                meta = itemView.findViewById(R.id.inst_item_meta);
                delete = itemView.findViewById(R.id.inst_item_delete);
            }
        }
    }

    private static String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static long dirSize(File f, int depth) {
        if (depth > 4) return 0;
        long size = 0;
        File[] children = f.listFiles();
        if (children == null) return 0;
        for (File child : children) {
            size += child.isDirectory() ? dirSize(child, depth + 1) : child.length();
        }
        return size;
    }

    private static String formatBytes(long b) {
        if (b < 1024) return b + " B";
        float kb = b / 1024f;
        if (kb < 1024) return String.format(Locale.ROOT, "%.1f KB", kb);
        float mb = kb / 1024f;
        if (mb < 1024) return String.format(Locale.ROOT, "%.1f MB", mb);
        return String.format(Locale.ROOT, "%.2f GB", mb / 1024f);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
