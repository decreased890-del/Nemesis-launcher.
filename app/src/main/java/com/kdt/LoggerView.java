package com.kdt;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import git.artdeell.nemesis.Logger;
import git.artdeell.nemesis.R;

/**
 * A class able to display logs to the user.
 * It has support for the Logger class
 */
public class LoggerView extends ConstraintLayout {
    private static final int MAX_LINES = 3000;
    private static final int HISTORY_BYTES = 128 * 1024;
    private static final int SHARE_LINES = 500;

    private static final String LEVEL_ALL = "ALL";
    private static final String LEVEL_INFO = "INFO";
    private static final String LEVEL_WARN = "WARN";
    private static final String LEVEL_ERROR = "ERROR";
    private static final String[] CHIP_LEVELS = {LEVEL_ALL, LEVEL_INFO, LEVEL_WARN, LEVEL_ERROR};
    private static final int[] CHIP_IDS = {
            R.id.log_chip_all, R.id.log_chip_info, R.id.log_chip_warn, R.id.log_chip_error
    };

    private static final Pattern LEVEL_PATTERN = Pattern.compile(
            "\\[([^\\]]*/)?(INFO|WARN|WARNING|ERROR|FATAL|DEBUG)\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_PATTERN = Pattern.compile(
            "\\[(\\d{1,2}:\\d{2}:\\d{2}(?:[.,]\\d{1,3})?)\\]");

    private static class LogLine {
        final String level;
        final String time;
        final String message;

        LogLine(String level, String time, String message) {
            this.level = level;
            this.time = time;
            this.message = message;
        }
    }

    private final ArrayList<LogLine> mLines = new ArrayList<>();
    private final ArrayList<LogLine> mShown = new ArrayList<>();
    private RecyclerView mList;
    private LogAdapter mAdapter;
    private TextView[] mChips;
    private String mLevel = LEVEL_ALL;
    private String mQuery = "";
    private boolean mRegistered;
    private boolean mHistoryLoaded;
    private Logger.eventLogListener mLogListener;

    public LoggerView(@NonNull Context context) {
        this(context, null);
    }

    public LoggerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    @Override
    public void setVisibility(int visibility) {
        super.setVisibility(visibility);
        if (visibility == VISIBLE) {
            loadHistory();
            register();
            scrollToEnd();
        } else {
            unregister();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        unregister();
        super.onDetachedFromWindow();
    }

    /**
     * Inflate the layout, and add component behaviors
     */
    private void init() {
        inflate(getContext(), R.layout.view_logger, this);
        setBackgroundColor(getResources().getColor(R.color.background_app));

        mList = findViewById(R.id.log_list);
        mList.setLayoutManager(new LinearLayoutManager(getContext()));
        mAdapter = new LogAdapter();
        mList.setAdapter(mAdapter);

        mChips = new TextView[CHIP_IDS.length];
        for (int i = 0; i < CHIP_IDS.length; i++) {
            final String level = CHIP_LEVELS[i];
            mChips[i] = findViewById(CHIP_IDS[i]);
            mChips[i].setOnClickListener(v -> selectLevel(level));
        }
        selectLevel(LEVEL_ALL);

        EditText search = findViewById(R.id.log_search);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(android.text.Editable editable) {
                mQuery = editable.toString();
                applyFilter();
            }
        });

        findViewById(R.id.log_copy).setOnClickListener(v -> copyLogs());
        findViewById(R.id.log_share).setOnClickListener(v -> shareLogs());
        findViewById(R.id.log_clear).setOnClickListener(v -> {
            mLines.clear();
            applyFilter();
        });
        findViewById(R.id.log_close).setOnClickListener(v -> setVisibility(GONE));

        // Listen to logs
        mLogListener = text -> post(() -> append(text));
    }

    private void register() {
        if (mRegistered) return;
        Logger.setLogListener(mLogListener);
        mRegistered = true;
    }

    private void unregister() {
        if (!mRegistered) return;
        // Makes the JNI code be able to skip expensive logger callbacks
        Logger.setLogListener(null);
        mRegistered = false;
    }

    private void selectLevel(String level) {
        mLevel = level;
        for (int i = 0; i < mChips.length; i++) {
            mChips[i].setSelected(CHIP_LEVELS[i].equals(level));
        }
        applyFilter();
    }

    private boolean matches(LogLine line) {
        if (!LEVEL_ALL.equals(mLevel) && !mLevel.equals(line.level)) return false;
        if (mQuery.isEmpty()) return true;
        String query = mQuery.toLowerCase(Locale.ROOT);
        return line.message.toLowerCase(Locale.ROOT).contains(query)
                || line.time.contains(query)
                || line.level.toLowerCase(Locale.ROOT).contains(query);
    }

    private void applyFilter() {
        mShown.clear();
        for (LogLine line : mLines) {
            if (matches(line)) mShown.add(line);
        }
        mAdapter.notifyDataSetChanged();
        scrollToEnd();
    }

    private void append(String text) {
        if (text == null) return;
        boolean wasAtEnd = isNearEnd();
        int oldShown = mShown.size();
        for (String raw : text.split("\n")) {
            LogLine line = parse(raw);
            if (line == null) continue;
            mLines.add(line);
            if (matches(line)) mShown.add(line);
        }
        if (mLines.size() > MAX_LINES + 500) {
            mLines.subList(0, 500).clear();
            mShown.clear();
            for (LogLine line : mLines) {
                if (matches(line)) mShown.add(line);
            }
            mAdapter.notifyDataSetChanged();
        } else if (mShown.size() > oldShown) {
            mAdapter.notifyItemRangeInserted(oldShown, mShown.size() - oldShown);
        }
        if (wasAtEnd) scrollToEnd();
    }

    private boolean isNearEnd() {
        LinearLayoutManager manager = (LinearLayoutManager) mList.getLayoutManager();
        if (manager == null) return true;
        int count = mAdapter.getItemCount();
        return count == 0 || manager.findLastVisibleItemPosition() >= count - 3;
    }

    private void scrollToEnd() {
        int count = mAdapter.getItemCount();
        if (count > 0) mList.scrollToPosition(count - 1);
    }

    /** Reads the tail of the current log file, so that the viewer is not empty when it opens. */
    private void loadHistory() {
        if (mHistoryLoaded) return;
        mHistoryLoaded = true;
        String path = Logger.getLogFile();
        if (path == null) return;
        File file = new File(path);
        if (!file.isFile()) return;
        try (RandomAccessFile logFile = new RandomAccessFile(file, "r")) {
            long length = logFile.length();
            long start = Math.max(0, length - HISTORY_BYTES);
            byte[] buffer = new byte[(int) (length - start)];
            logFile.seek(start);
            logFile.readFully(buffer);
            String[] lines = new String(buffer, StandardCharsets.UTF_8).split("\n");
            // the first line may be cut in half when we did not read from the beginning
            for (int i = start > 0 ? 1 : 0; i < lines.length; i++) {
                LogLine line = parse(lines[i]);
                if (line == null) continue;
                mLines.add(line);
            }
            applyFilter();
        } catch (IOException | OutOfMemoryError ignored) {
            // an unreadable log is not worth a crash
        }
    }

    private static LogLine parse(String raw) {
        if (raw == null) return null;
        String line = raw.trim();
        if (line.isEmpty()) return null;

        String level = LEVEL_INFO;
        String message = line;
        Matcher levelMatcher = LEVEL_PATTERN.matcher(line);
        if (levelMatcher.find()) {
            String found = levelMatcher.group(2).toUpperCase(Locale.ROOT);
            if (found.startsWith("WARN")) {
                level = LEVEL_WARN;
            } else if (found.equals("ERROR") || found.equals("FATAL")) {
                level = LEVEL_ERROR;
            }
            int end = levelMatcher.end();
            if (end + 1 < line.length() && line.charAt(end) == ':' && line.charAt(end + 1) == ' ') {
                message = line.substring(end + 2);
            } else {
                message = line.substring(end);
            }
            message = message.trim();
            if (message.isEmpty()) message = line;
        }

        String time = "";
        Matcher timeMatcher = TIME_PATTERN.matcher(line);
        if (timeMatcher.find()) time = timeMatcher.group(1);
        return new LogLine(level, time, message);
    }

    private String buildText(int maxLines) {
        StringBuilder builder = new StringBuilder();
        int from = Math.max(0, mShown.size() - maxLines);
        for (int i = from; i < mShown.size(); i++) {
            LogLine line = mShown.get(i);
            builder.append(line.level).append(" | [").append(line.time).append("] | ")
                    .append(line.message).append('\n');
        }
        return builder.toString();
    }

    private void copyLogs() {
        ClipboardManager manager = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager != null) {
            manager.setPrimaryClip(ClipData.newPlainText("log", buildText(MAX_LINES)));
            Toast.makeText(getContext(), R.string.ui_log_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void shareLogs() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, buildText(SHARE_LINES));
        getContext().startActivity(Intent.createChooser(send, getContext().getString(R.string.ui_log_share)));
    }

    private class LogAdapter extends RecyclerView.Adapter<LogAdapter.Holder> {
        class Holder extends RecyclerView.ViewHolder {
            final TextView level;
            final TextView time;
            final TextView message;

            Holder(@NonNull View itemView) {
                super(itemView);
                level = itemView.findViewById(R.id.log_level);
                time = itemView.findViewById(R.id.log_time);
                message = itemView.findViewById(R.id.log_message);
            }

            void bind(LogLine line) {
                level.setText(line.level);
                if (LEVEL_ERROR.equals(line.level)) {
                    level.setBackgroundResource(R.drawable.bg_badge_red);
                    level.setTextColor(getResources().getColor(R.color.ui_danger));
                    itemView.setBackgroundResource(R.drawable.bg_log_error);
                } else if (LEVEL_WARN.equals(line.level)) {
                    level.setBackgroundResource(R.drawable.bg_badge_amber);
                    level.setTextColor(getResources().getColor(R.color.ui_warning_text));
                    itemView.setBackgroundResource(0);
                } else {
                    level.setBackgroundResource(R.drawable.bg_badge_green);
                    level.setTextColor(getResources().getColor(R.color.ui_green_text));
                    itemView.setBackgroundResource(0);
                }
                time.setText(line.time.isEmpty() ? "" : "[" + line.time + "]");
                message.setText(line.message);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_log_line, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.bind(mShown.get(position));
        }

        @Override
        public int getItemCount() {
            return mShown.size();
        }
    }
}
