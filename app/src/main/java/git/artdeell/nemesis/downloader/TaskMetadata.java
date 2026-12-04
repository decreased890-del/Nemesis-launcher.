package git.artdeell.nemesis.downloader;

import androidx.annotation.NonNull;

import java.io.File;
import java.net.URL;

public class TaskMetadata {
    public File path;
    public URL url;
    public final int mirrorType;
    public long size;
    public String sha1Hash;
    /** State of the task within its downloader, one of the STATE_* constants. */
    public volatile int state = STATE_PENDING;
    /** Whether this file is the game client jar. */
    public boolean gameJar;

    public static final int STATE_PENDING = 0;
    public static final int STATE_ACTIVE = 1;
    public static final int STATE_DONE = 2;

    public TaskMetadata(File path, URL url, int mirrorType) {
        this.path = path;
        this.url = url;
        this.mirrorType = mirrorType;
    }

    public TaskMetadata(File path, URL url, long size, String hash, int mirrorType) {
        this(path, url, mirrorType);
        this.sha1Hash = hash;
        this.size = size;
    }

    @NonNull
    @Override
    public String toString() {
        return "TaskMetadata{\nurl="+url+";\npath="+path+"\nhash="+sha1Hash+";\nsize="+size+"\n}";
    }
}
