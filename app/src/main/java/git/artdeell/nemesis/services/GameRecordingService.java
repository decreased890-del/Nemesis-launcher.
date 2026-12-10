package git.artdeell.nemesis.services;

/**
 * Java-edition recorder entry point: runs in the {@code :game} process (see the manifest), where
 * the Java game's overlay lives, so the static overlay↔service handshake works in-process.
 */
public class GameRecordingService extends RecordingService {
}
