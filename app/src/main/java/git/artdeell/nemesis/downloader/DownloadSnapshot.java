package git.artdeell.nemesis.downloader;

/** What a {@link Downloader} publishes for the progress UI while it is running. */
public class DownloadSnapshot {
    /** Files that are done, files that are being downloaded, then the queued ones. */
    public final String[] names;
    public final int[] states;
    public final int count;
    /** jarDone, jarTotal, libDone, libTotal, assetDone, assetTotal */
    public final int[] buckets;

    public DownloadSnapshot(String[] names, int[] states, int count, int[] buckets) {
        this.names = names;
        this.states = states;
        this.count = count;
        this.buckets = buckets;
    }
}
