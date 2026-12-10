package git.artdeell.nemesis.services;

/**
 * Rust-edition recorder entry point: runs in the {@code :rustgame} process (see the manifest),
 * where the Rust game's overlay lives, so the static overlay↔service handshake works in-process.
 */
public class RustRecordingService extends RecordingService {
}
