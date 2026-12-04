package git.artdeell.nemesis.downloader;

import java.io.IOException;

/** Thrown when the user cancels a download. */
public class DownloadCancelledException extends IOException {
    public DownloadCancelledException() {
        super("Download cancelled");
    }
}
