package git.artdeell.nemesis.downloader;

import android.util.Log;

import java.io.IOException;
import java.io.InterruptedIOException;

public abstract class DownloaderTask implements Runnable {
    protected final TaskMetadata mMetadata;
    protected final Downloader mDownloader;

    protected DownloaderTask(TaskMetadata mMetadata, Downloader mHostDownloader) {
        this.mMetadata = mMetadata;
        this.mDownloader = mHostDownloader;
    }

    @Override
    public final void run() {
        try {
            performTask();
        } catch (InterruptedIOException ignored) {
        } catch (IOException e) {
            mDownloader.taskException(e);
        } catch (Throwable t) {
            // An uncaught exception kills this worker without ever completing the
            // task, leaving the download waiting forever. Surface it instead.
            mDownloader.taskException(t instanceof IOException ? (IOException) t
                    : new IOException(t));
        }
    }

    protected abstract void performTask() throws IOException;
}
