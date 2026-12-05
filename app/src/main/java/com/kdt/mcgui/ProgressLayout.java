package com.kdt.mcgui;


import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.constraintlayout.widget.ConstraintLayout;

import java.util.ArrayList;
import java.util.List;

import git.artdeell.nemesis.R;

import git.artdeell.nemesis.downloader.DownloadSnapshot;
import git.artdeell.nemesis.progresskeeper.ProgressKeeper;
import git.artdeell.nemesis.progresskeeper.ProgressListener;
import git.artdeell.nemesis.progresskeeper.TaskCountListener;

/**
 * Overlay shown while tasks are running: a card with the progress of the main task in the middle
 * of the screen, and a small pill when the card is minimised.
 *
 * This class relies on ProgressKeeper for its behavior.
 */
public class ProgressLayout extends ConstraintLayout implements TaskCountListener {
    public static final String UNPACK_RUNTIME = "unpack_runtime";
    public static final String DOWNLOAD_GAME = "download_minecraft";
    public static final String DOWNLOAD_VERSION_LIST = "download_verlist";
    public static final String AUTHENTICATE = "authenticate";
    public static final String INSTALL_MODPACK = "install_modpack";
    public static final String EXTRACT_COMPONENTS = "extract_components";
    public static final String EXTRACT_SINGLE_FILES = "extract_single_files";
    public static final String INSTANCE_INSTALL = "instance_install";
    public static final String DATA_MIGRATION = "data_migration";
    public static final String DRIVER_INSTALL = "driver_install";
    public static final String RUST_PREPARE = "rust_prepare";

    private static final String[] PRIMARY_ORDER = {
            RUST_PREPARE, DOWNLOAD_GAME, INSTALL_MODPACK, INSTANCE_INSTALL, UNPACK_RUNTIME,
            DOWNLOAD_VERSION_LIST, EXTRACT_COMPONENTS, EXTRACT_SINGLE_FILES, DATA_MIGRATION,
            DRIVER_INSTALL, AUTHENTICATE
    };

    private static final int STATE_PENDING = 0;
    private static final int STATE_ACTIVE = 1;
    private static final int STATE_DONE = 2;

    public ProgressLayout(@NonNull Context context) {
        super(context);
        init();
    }
    public ProgressLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }
    public ProgressLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }
    public ProgressLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        init();
    }

    private final ArrayList<LayoutProgressListener> mMap = new ArrayList<>();
    private View mCard;
    private TextView mPill;
    private ImageView mIcon;
    private TextView mTitle;
    private TextView mHeaderTitle;
    private TextView mPercent;
    private TextView mMessage;
    private TextView mFile;
    private TextView mRingMessage;
    private ProgressBar mBar;
    private View mBarRow;
    private View mHeader;
    private View mRingFrame;
    private ProgressRingView mRing;
    private TextView mRingPercent;
    private LinearLayout mList;
    private Button mCancel;
    private Button mHide;
    private boolean mMinimized;
    private boolean mRefreshScheduled;
    private String mListSignature = "";

    private final Runnable mRefreshRunnable = this::refresh;

    private static class Row {
        final String label;
        final int state;
        final boolean file;

        Row(String label, int state, boolean file) {
            this.label = label;
            this.state = state;
            this.file = file;
        }
    }

    public void observe(String progressKey){
        mMap.add(new LayoutProgressListener(progressKey));
    }

    public void cleanUpObservers() {
        for(LayoutProgressListener progressListener : mMap) {
            ProgressKeeper.removeListener(progressListener.progressKey, progressListener);
        }
        mMap.clear();
    }

    public boolean hasProcesses(){
        return ProgressKeeper.getTaskCount() > 0;
    }

    private void init(){
        inflate(getContext(), R.layout.view_progress, this);
        mCard = findViewById(R.id.progress_card);
        mPill = findViewById(R.id.progress_pill);
        mIcon = findViewById(R.id.progress_icon);
        mTitle = findViewById(R.id.progress_title);
        mHeaderTitle = findViewById(R.id.progress_header_title);
        mPercent = findViewById(R.id.progress_percent);
        mMessage = findViewById(R.id.progress_message);
        mBar = findViewById(R.id.progress_bar);
        mBarRow = findViewById(R.id.progress_bar_row);
        mHeader = findViewById(R.id.progress_header);
        mRingFrame = findViewById(R.id.progress_ring_frame);
        mRing = findViewById(R.id.progress_ring);
        mRingPercent = findViewById(R.id.progress_ring_percent);
        mFile = findViewById(R.id.progress_file);
        mRingMessage = findViewById(R.id.progress_ring_message);
        mList = findViewById(R.id.progress_list);
        mCancel = findViewById(R.id.progress_cancel);
        mHide = findViewById(R.id.progress_hide);
        mCancel.setOnClickListener(v -> onCancelClicked());
        mHide.setOnClickListener(v -> {
            mMinimized = true;
            refresh();
        });
        mPill.setOnClickListener(v -> {
            mMinimized = false;
            refresh();
        });
    }

    /** Update the progress bar content */
    public static void setProgress(String progressKey, int progress){
        ProgressKeeper.submitProgress(progressKey, progress, -1, (Object)null);
    }

    /** Update the text and progress content */
    public static void setProgress(String progressKey, int progress, @StringRes int resource, Object... message){
        ProgressKeeper.submitProgress(progressKey, progress, resource, message);
    }

    /** Update the text and progress content */
    public static void setProgress(String progressKey, int progress, String message){
        setProgress(progressKey,progress, -1, message);
    }

    /** Update the text and progress content */
    public static void clearProgress(String progressKey){
        setProgress(progressKey, -1, -1);
    }

    /** Sets the subject shown in the title of a task: the game version, the modpack name... */
    public static void setTitle(String progressKey, String subject) {
        ProgressKeeper.setTitle(progressKey, subject);
    }

    /** Asks a task to stop. Only the tasks that can be interrupted honour it. */
    public static void cancel(String progressKey) {
        ProgressKeeper.cancel(progressKey);
    }

    public static boolean ensureNoOngoingTasks(Context context) {
        if(ProgressKeeper.hasOngoingTasks()) {
            Toast.makeText(context, R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    public static boolean ensureNoOngoingTasks(Context context, String key) {
        if(ProgressKeeper.hasProgressKey(key)) {
            Toast.makeText(context, R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    private static boolean isCancellable(String key) {
        return DOWNLOAD_GAME.equals(key)
                || INSTALL_MODPACK.equals(key)
                || INSTANCE_INSTALL.equals(key)
                || RUST_PREPARE.equals(key);
    }

    private void onCancelClicked() {
        boolean cancelledRust = false;
        for(ProgressKeeper.Entry entry : ProgressKeeper.getStates()) {
            if(RUST_PREPARE.equals(entry.key)) {
                git.artdeell.nemesis.rust.RustClientManager.cancelBackgroundPrepare(getContext());
                cancelledRust = true;
            } else if(isCancellable(entry.key)) {
                ProgressKeeper.cancel(entry.key);
            }
        }
        if(cancelledRust) {
            ProgressLayout.clearProgress(RUST_PREPARE);
            mMinimized = false;
        } else {
            mMinimized = true;
        }
        refresh();
    }

    @Override
    public boolean onUpdateTaskCount(int tc) {
        post(()->{
            if(tc > 0) {
                setVisibility(VISIBLE);
                scheduleRefresh();
            }else {
                setVisibility(GONE);
                mMinimized = false;
            }
        });
        return false;
    }

    private void scheduleRefresh() {
        if(mRefreshScheduled) return;
        mRefreshScheduled = true;
        postDelayed(mRefreshRunnable, 120);
    }

    private void refresh() {
        mRefreshScheduled = false;
        List<ProgressKeeper.Entry> states = ProgressKeeper.getStates();
        if(states.isEmpty()) {
            setVisibility(GONE);
            mMinimized = false;
            return;
        }
        setVisibility(VISIBLE);

        ProgressKeeper.Entry primary = states.get(0);
        for(String key : PRIMARY_ORDER) {
            ProgressKeeper.Entry match = null;
            for(ProgressKeeper.Entry entry : states) {
                if(key.equals(entry.key)) {
                    match = entry;
                    break;
                }
            }
            if(match != null) {
                primary = match;
                break;
            }
        }

        boolean cancellable = false;
        boolean cancelling = false;
        for(ProgressKeeper.Entry entry : states) {
            if(isCancellable(entry.key)) cancellable = true;
            if(entry.state.isCancelled()) cancelling = true;
        }

        if(mMinimized) {
            mCard.setVisibility(GONE);
            mPill.setVisibility(VISIBLE);
            if(cancelling) {
                mPill.setText(R.string.ui_progress_cancelling);
            }else {
                mPill.setText(getContext().getString(R.string.progresslayout_tasks_in_progress, states.size()));
            }
        }else {
            mCard.setVisibility(VISIBLE);
            mPill.setVisibility(GONE);
        }

        // The game download shows a ring, everything else a bar next to the task icon.
        boolean ring = DOWNLOAD_GAME.equals(primary.key);
        boolean wide = INSTALL_MODPACK.equals(primary.key) || INSTANCE_INSTALL.equals(primary.key);
        int cardWidth = Math.round((wide ? 360 : 300) * getResources().getDisplayMetrics().density);
        if(mCard.getLayoutParams().width != cardWidth) {
            mCard.getLayoutParams().width = cardWidth;
            mCard.requestLayout();
        }
        mRingFrame.setVisibility(ring ? VISIBLE : GONE);
        mHeader.setVisibility(ring ? GONE : VISIBLE);
        // The ring card has its title on top, the bar card next to the task icon.
        String title = titleOf(primary.key);
        mTitle.setText(title);
        mTitle.setVisibility(ring ? VISIBLE : GONE);
        mHeaderTitle.setText(title);
        mHeaderTitle.setVisibility(ring ? GONE : VISIBLE);

        int progress = primary.state.getProgress();
        if(progress < 0) {
            mBar.setIndeterminate(true);
            mPercent.setText("");
            mRing.setIndeterminate(true);
            mRingPercent.setText("");
        }else {
            mBar.setIndeterminate(false);
            mBar.setProgress(Math.min(100, progress));
            mPercent.setText(progress + "%");
            mRing.setIndeterminate(false);
            mRing.setProgress(progress);
            mRingPercent.setText(progress + "%");
        }

        // Bar mode keeps the message under the bar, ring mode under the ring.
        String message = formatMessage(primary.state);
        mMessage.setText(message);
        mMessage.setVisibility(ring || message.isEmpty() ? GONE : VISIBLE);
        mRingMessage.setText(message);
        mRingMessage.setVisibility(ring && !message.isEmpty() ? VISIBLE : GONE);

        String file = ring ? activeFile(primary) : "";
        mFile.setText(file);
        mFile.setVisibility(file.isEmpty() ? GONE : VISIBLE);

        updateList(primary, states);

        mCancel.setText(R.string.ui_progress_cancel);
        mCancel.setVisibility(cancellable ? VISIBLE : GONE);
        mHide.setText(R.string.ui_progress_hide);
        mHide.setVisibility(VISIBLE);

        // the details of a task change without a progress event, keep polling while visible
        scheduleRefresh();
    }

    private String titleOf(String key) {
        String subject = ProgressKeeper.getTitle(key);
        if(RUST_PREPARE.equals(key)) {
            return subject != null ? subject : getContext().getString(R.string.rust_preparing_title);
        }
        if(DOWNLOAD_GAME.equals(key)) {
            return subject == null
                    ? getContext().getString(R.string.ui_progress_downloading_generic)
                    : getContext().getString(R.string.ui_progress_downloading, subject);
        }
        if(INSTALL_MODPACK.equals(key)) {
            return subject == null
                    ? getContext().getString(R.string.ui_progress_installing_generic)
                    : getContext().getString(R.string.ui_progress_installing, subject);
        }
        if(INSTANCE_INSTALL.equals(key)) return getContext().getString(R.string.ui_progress_title_instance_install);
        if(UNPACK_RUNTIME.equals(key)) return getContext().getString(R.string.ui_progress_title_unpack_runtime);
        if(AUTHENTICATE.equals(key)) return getContext().getString(R.string.ui_progress_title_authenticate);
        if(DOWNLOAD_VERSION_LIST.equals(key)) return getContext().getString(R.string.ui_progress_title_version_list);
        if(DATA_MIGRATION.equals(key)) return getContext().getString(R.string.ui_progress_title_migration);
        if(DRIVER_INSTALL.equals(key)) return getContext().getString(R.string.ui_progress_title_driver);
        return getContext().getString(R.string.ui_progress_title_extract);
    }

    private String formatMessage(git.artdeell.nemesis.progresskeeper.ProgressState state) {
        int resid = state.getResid();
        Object[] va = state.getVarArg();
        if(resid != -1) return getContext().getString(resid, va == null ? new Object[0] : va);
        if(va != null && va.length > 0 && va[0] instanceof String) return (String) va[0];
        return "";
    }

    /** Name of the file that is being downloaded right now, if the task reports one. */
    private String activeFile(ProgressKeeper.Entry primary) {
        Object detail = primary.state.getDetail();
        if(!(detail instanceof DownloadSnapshot)) return "";
        DownloadSnapshot snapshot = (DownloadSnapshot) detail;
        for(int i = 0; i < snapshot.count; i++) {
            if(snapshot.states[i] == STATE_ACTIVE && snapshot.names[i] != null) return snapshot.names[i];
        }
        return "";
    }

    private void updateList(ProgressKeeper.Entry primary, List<ProgressKeeper.Entry> states) {
        ArrayList<Row> rows = new ArrayList<>();
        boolean card = false;
        Object detail = primary.state.getDetail();
        if(DOWNLOAD_GAME.equals(primary.key)) {
            buildChecklist(primary, states, rows);
        }else if(detail instanceof DownloadSnapshot) {
            DownloadSnapshot snapshot = (DownloadSnapshot) detail;
            for(int i = 0; i < snapshot.count; i++) {
                rows.add(new Row(snapshot.names[i], snapshot.states[i], true));
            }
            card = snapshot.count > 0;
        }

        StringBuilder signature = new StringBuilder();
        signature.append(card ? 'c' : 's');
        for(Row row : rows) signature.append('\n').append(row.state).append(row.label);
        if(signature.toString().equals(mListSignature)) return;
        mListSignature = signature.toString();

        mList.removeAllViews();
        if(rows.isEmpty()) {
            mList.setVisibility(GONE);
            return;
        }
        int padding = card ? Math.round(6 * getResources().getDisplayMetrics().density) : 0;
        mList.setBackgroundResource(card ? R.drawable.bg_code_box : 0);
        mList.setPadding(padding, padding, padding, padding);
        for(Row row : rows) mList.addView(inflateRow(row));
        mList.setVisibility(VISIBLE);
    }

    private void buildChecklist(ProgressKeeper.Entry primary, List<ProgressKeeper.Entry> states, List<Row> rows) {
        int resid = primary.state.getResid();
        boolean metadataDone = resid != R.string.newdl_starting && resid != R.string.newdl_downloading_metadata;
        boolean extracting = resid == R.string.newdl_extracting_native_libraries;
        int[] buckets = primary.state.getDetail() instanceof DownloadSnapshot
                ? ((DownloadSnapshot) primary.state.getDetail()).buckets : new int[6];

        rows.add(new Row(getContext().getString(R.string.ui_progress_step_manifest),
                metadataDone ? STATE_DONE : STATE_ACTIVE, false));
        rows.add(bucketRow(R.string.ui_progress_step_client, buckets, 0, extracting));
        rows.add(bucketRow(R.string.ui_progress_step_libraries, buckets, 2, extracting));
        rows.add(bucketRow(R.string.ui_progress_step_assets, buckets, 4, extracting));
        rows.add(new Row(getContext().getString(R.string.ui_progress_step_natives),
                extracting ? STATE_ACTIVE : STATE_PENDING, false));

        boolean runtimeActive = false;
        for(ProgressKeeper.Entry entry : states) {
            if(UNPACK_RUNTIME.equals(entry.key)) runtimeActive = true;
        }
        rows.add(new Row(getContext().getString(R.string.ui_progress_step_runtime),
                runtimeActive ? STATE_ACTIVE : STATE_PENDING, false));
    }

    private Row bucketRow(@StringRes int label, int[] buckets, int index, boolean extracting) {
        int done = buckets[index];
        int total = buckets[index + 1];
        String name = getContext().getString(label);
        if(total <= 0) return new Row(name, STATE_PENDING, false);
        if(done >= total || extracting) return new Row(name, STATE_DONE, false);
        return new Row(total > 1
                ? getContext().getString(R.string.ui_progress_step_counts, name, done, total)
                : name, STATE_ACTIVE, false);
    }

    private View inflateRow(Row row) {
        View view = LayoutInflater.from(getContext()).inflate(
                row.file ? R.layout.item_progress_file : R.layout.item_progress_step, mList, false);
        TextView label = view.findViewById(row.file ? R.id.file_name : R.id.step_label);
        label.setText(row.label);
        label.setTextColor(getResources().getColor(row.state == STATE_PENDING
                ? R.color.ui_text_hint : R.color.ui_text));
        view.findViewById(R.id.step_done).setVisibility(row.state == STATE_DONE ? VISIBLE : GONE);
        view.findViewById(R.id.step_active).setVisibility(row.state == STATE_ACTIVE ? VISIBLE : GONE);
        view.findViewById(R.id.step_pending).setVisibility(row.state == STATE_PENDING ? VISIBLE : GONE);
        return view;
    }

    class LayoutProgressListener implements ProgressListener {
        final String progressKey;
        public LayoutProgressListener(String progressKey) {
            this.progressKey = progressKey;
            ProgressKeeper.addListener(progressKey, this);
        }
        @Override
        public void onProgressStarted() {
            scheduleRefresh();
        }

        @Override
        public void onProgressUpdated(int progress, int resid, Object... va) {
            scheduleRefresh();
        }

        @Override
        public void onProgressEnded() {
            scheduleRefresh();
        }
    }
}
