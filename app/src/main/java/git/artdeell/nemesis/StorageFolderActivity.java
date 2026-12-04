package git.artdeell.nemesis;

import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

import git.artdeell.nemesis.utils.StorageRoots;

/** Lets the user browse the storage and pick the directory the game lives in. */
public class StorageFolderActivity extends AppCompatActivity {
    /** When set, the launcher restarts itself after a new directory has been picked. */
    public static final String EXTRA_RESTART = "restart";

    private static class Entry {
        final File file;
        final boolean directory;
        final String meta;

        Entry(File file, boolean directory, String meta) {
            this.file = file;
            this.directory = directory;
            this.meta = meta;
        }
    }

    private TextView mPathView;
    private EntryAdapter mAdapter;
    private File mRoot;
    private File mCurrent;
    private boolean mRestart;
    private int mGeneration;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mRestart = getIntent().getBooleanExtra(EXTRA_RESTART, false);
        setContentView(R.layout.activity_storage_folder);

        Window window = getWindow();
        if (window != null) {
            DisplayMetrics metrics = getResources().getDisplayMetrics();
            window.setLayout(Math.min(dp(470), metrics.widthPixels - dp(24)),
                    Math.min(dp(310), metrics.heightPixels - dp(24)));
        }

        mPathView = findViewById(R.id.folder_path);
        RecyclerView list = findViewById(R.id.folder_list);
        list.setLayoutManager(new LinearLayoutManager(this));
        mAdapter = new EntryAdapter();
        list.setAdapter(mAdapter);

        findViewById(R.id.folder_back).setOnClickListener(v -> onBackPressed());
        findViewById(R.id.folder_cancel).setOnClickListener(v -> cancel());
        findViewById(R.id.folder_new).setOnClickListener(v -> showNewFolderDialog());
        findViewById(R.id.folder_select).setOnClickListener(v -> selectCurrent());

        File external = Environment.getExternalStorageDirectory();
        File start = Tools.getStorageRoot(this);
        // A fresh install gets the classic location, an existing one keeps its data in view.
        if (start == null || !new File(start, ".minecraft").isDirectory()) {
            start = external != null ? new File(external, "games/Nemesis") : getFilesDir();
        }
        mRoot = external != null ? external : start;
        if (!isInsideRoot(start)) start = mRoot;
        if (!start.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            start.mkdirs();
        }
        listPath(start);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private boolean isInsideRoot(File dir) {
        String root = mRoot.getAbsolutePath();
        String path = dir.getAbsolutePath();
        return path.equals(root) || path.startsWith(root + File.separator);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        File parent = mCurrent == null ? null : mCurrent.getParentFile();
        if (parent != null && isInsideRoot(parent)) {
            listPath(parent);
        } else {
            cancel();
        }
    }

    private void cancel() {
        setResult(RESULT_CANCELED);
        finish();
    }

    private void listPath(File dir) {
        mCurrent = dir;
        mPathView.setText(dir.getAbsolutePath());
        final int generation = ++mGeneration;
        mAdapter.setEntries(new ArrayList<>(), null);
        NemesisApplication.sExecutorService.execute(() -> {
            File[] children = dir.listFiles();
            ArrayList<Entry> entries = new ArrayList<>();
            String message = null;
            if (children == null) {
                message = getString(R.string.ui_folder_unreadable);
            } else {
                for (File child : children) {
                    if (child.isHidden()) continue;
                    entries.add(describe(child));
                }
                Collections.sort(entries, (a, b) -> {
                    if (a.directory != b.directory) return a.directory ? -1 : 1;
                    return a.file.getName().compareToIgnoreCase(b.file.getName());
                });
            }
            final String finalMessage = message;
            runOnUiThread(() -> {
                if (generation != mGeneration || isFinishing()) return;
                mAdapter.setEntries(entries, finalMessage);
            });
        });
    }

    private Entry describe(File child) {
        if (!child.isDirectory()) return new Entry(child, false, formatSize(child.length()));
        String[] names = child.list();
        if (names == null) return new Entry(child, true, getString(R.string.ui_folder_unreadable));
        int folders = 0;
        int files = 0;
        for (String name : names) {
            if (name.startsWith(".")) continue;
            if (new File(child, name).isDirectory()) folders++;
            else files++;
        }
        if (folders > 0) return new Entry(child, true, getString(R.string.ui_folder_count_folders, folders));
        if (files > 0) return new Entry(child, true, getString(R.string.ui_folder_count_files, files));
        return new Entry(child, true, getString(R.string.ui_folder_empty));
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) {
            double kb = bytes / 1024.0;
            return String.format(Locale.US, kb < 10 ? "%.1f" : "%.0f", kb) + " KB";
        }
        double mb = bytes / (1024.0 * 1024.0);
        return String.format(Locale.US, mb < 10 ? "%.1f" : "%.0f", mb) + " MB";
    }

    private void showNewFolderDialog() {
        Dialog dialog = new Dialog(this, R.style.Nemesis_Ui_Dialog);
        dialog.setContentView(R.layout.dialog_new_folder);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        EditText name = dialog.findViewById(R.id.new_folder_name);
        dialog.findViewById(R.id.new_folder_cancel).setOnClickListener(v -> dialog.dismiss());
        dialog.findViewById(R.id.new_folder_create).setOnClickListener(v -> {
            String trimmed = name.getText().toString().trim();
            if (trimmed.isEmpty() || trimmed.contains("/") || trimmed.equals(".") || trimmed.equals("..")) {
                Toast.makeText(this, R.string.ui_folder_invalid_name, Toast.LENGTH_SHORT).show();
                return;
            }
            File folder = new File(mCurrent, trimmed);
            if (!folder.mkdir()) {
                Toast.makeText(this, R.string.ui_folder_create_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            listPath(folder);
        });
        dialog.show();
    }

    private void selectCurrent() {
        if (mCurrent == null || !mCurrent.isDirectory() || !mCurrent.canRead()) {
            Toast.makeText(this, R.string.ui_folder_unreadable, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!mCurrent.canWrite()) {
            Toast.makeText(this, R.string.ui_folder_not_writable, Toast.LENGTH_SHORT).show();
            return;
        }
        String path = mCurrent.getAbsolutePath();
        if (!path.equals(StorageRoots.getCustomRoot(this))) {
            StorageRoots.setCustomRoot(this, path);
        } else if (!mRestart) {
            setResult(RESULT_OK);
            finish();
            return;
        }
        if (mRestart) {
            // The game directory is baked into a lot of static state: start over.
            Intent intent = new Intent(this, TestStorageActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            Tools.fullyExit();
        } else {
            setResult(RESULT_OK);
            finish();
        }
    }

    private class EntryAdapter extends RecyclerView.Adapter<EntryAdapter.Holder> {
        private final ArrayList<Entry> mEntries = new ArrayList<>();
        @Nullable
        private String mMessage;

        void setEntries(ArrayList<Entry> entries, @Nullable String message) {
            mEntries.clear();
            mEntries.addAll(entries);
            mMessage = message;
            notifyDataSetChanged();
        }

        class Holder extends RecyclerView.ViewHolder {
            final ImageView icon;
            final TextView name;
            final TextView meta;

            Holder(@NonNull View itemView) {
                super(itemView);
                icon = itemView.findViewById(R.id.entry_icon);
                name = itemView.findViewById(R.id.entry_name);
                meta = itemView.findViewById(R.id.entry_meta);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_storage_entry, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            if (position >= mEntries.size()) {
                // Placeholder row telling why the list is empty.
                holder.icon.setVisibility(View.GONE);
                holder.meta.setVisibility(View.GONE);
                holder.name.setText(mMessage);
                holder.itemView.setOnClickListener(null);
                return;
            }
            Entry entry = mEntries.get(position);
            holder.icon.setVisibility(View.VISIBLE);
            holder.icon.setImageResource(entry.directory
                    ? R.drawable.ic_ui_folder_outline : R.drawable.ic_ui_file);
            holder.name.setText(entry.file.getName());
            holder.meta.setVisibility(View.VISIBLE);
            holder.meta.setText(entry.meta);
            holder.itemView.setOnClickListener(entry.directory ? v -> listPath(entry.file) : null);
        }

        @Override
        public int getItemCount() {
            return mEntries.size() + (mMessage != null ? 1 : 0);
        }
    }
}
