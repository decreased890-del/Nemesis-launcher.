package git.artdeell.nemesis.services;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;

import git.artdeell.nemesis.R;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Foreground service that records the screen into {@code recording/} inside the game directory.
 *
 * <p>Instantiated per game process via the thin subclasses {@link GameRecordingService} and
 * {@link RustRecordingService}: the overlays attach inside the game processes ({@code :game} /
 * {@code :rustgame}) and coordinate with the recorder through statics, so the service must run in
 * the same process as the edition that launched it.
 *
 * <p>Capture goes through {@link MediaProjection} + {@link MediaRecorder}, i.e. the compositor, so
 * Vulkan/Zink-rendered content (both editions) is recorded without touching the game's render
 * pipeline. The whole screen is captured: the Java HUD/controls and this app's overlay appear in
 * the file unless {@code hideHudForRecording} ran beforehand (see InGameOverlay).
 *
 * <p>The flags the recorder needs (target height, FPS) come in as extras; the output file is
 * created in {@code EXTRA_TARGET_DIR}. The service is single-shot per start: {@link #ACTION_STOP}
 * (from the overlay or the notification) tears it down and reports the saved path through the
 * static {@link #listener} hook (same process as the activity).
 */
public class RecordingService extends Service {
    public static final String ACTION_START = "git.artdeell.nemesis.services.action.START";
    public static final String ACTION_STOP = "git.artdeell.nemesis.services.action.STOP";

    public static final String EXTRA_RESULT_CODE = "resultCode";
    public static final String EXTRA_DATA = "data";
    public static final String EXTRA_HEIGHT = "height";
    public static final String EXTRA_FPS = "fps";
    public static final String EXTRA_TARGET_DIR = "targetDir";
    public static final String EXTRA_SOURCE_W = "srcW";
    public static final String EXTRA_SOURCE_H = "srcH";

    private static final String CHANNEL_ID = "nemesis_recording";
    public static final int NOTIFICATION_ID = 6;

    /** UI hook, set by the overlay while attached; null-safe and process-local. */
    public interface Listener {
        void onRecordingStarted();
        void onRecordingStopped(@Nullable String savedPath, @Nullable String error);
    }

    @Nullable public static volatile Listener listener;
    /** Called once in teardown to restore the Java HUD if it was hidden for the recording. */
    @Nullable public static volatile Runnable hudRestoreHook;

    public static volatile boolean sRecording;
    private static volatile long sStartElapsedMs;

    private MediaProjection mProjection;
    private MediaRecorder mRecorder;
    private VirtualDisplay mVirtualDisplay;
    private String mOutputPath;

    public static long elapsedMs() {
        return sRecording ? SystemClock.elapsedRealtime() - sStartElapsedMs : 0L;
    }

    public static boolean isRecording() {
        return sRecording;
    }

    public static void startFrom(Context context, Class<? extends RecordingService> serviceClass,
                                 int resultCode, Intent data, int height, int fps,
                                 File targetDir, int srcW, int srcH) {
        Intent intent = new Intent(context, serviceClass);
        intent.setAction(ACTION_START);
        intent.putExtra(EXTRA_RESULT_CODE, resultCode);
        intent.putExtra(EXTRA_DATA, data);
        intent.putExtra(EXTRA_HEIGHT, height);
        intent.putExtra(EXTRA_FPS, fps);
        intent.putExtra(EXTRA_TARGET_DIR, targetDir.getAbsolutePath());
        intent.putExtra(EXTRA_SOURCE_W, srcW);
        intent.putExtra(EXTRA_SOURCE_H, srcH);
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context, Class<? extends RecordingService> serviceClass) {
        Intent intent = new Intent(context, serviceClass);
        intent.setAction(ACTION_STOP);
        context.startService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        if (ACTION_STOP.equals(intent.getAction())) {
            teardown(true);
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(intent.getAction())) return START_NOT_STICKY;

        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
        Intent data;
        if (Build.VERSION.SDK_INT >= 33) {
            data = intent.getParcelableExtra(EXTRA_DATA, Intent.class);
        } else {
            //noinspection deprecation
            data = intent.getParcelableExtra(EXTRA_DATA);
        }
        int height = intent.getIntExtra(EXTRA_HEIGHT, 720);
        int fps = intent.getIntExtra(EXTRA_FPS, 60);
        String dirPath = intent.getStringExtra(EXTRA_TARGET_DIR);
        int srcW = intent.getIntExtra(EXTRA_SOURCE_W, 0);
        int srcH = intent.getIntExtra(EXTRA_SOURCE_H, 0);

        if (resultCode == 0 || data == null) {
            fail(getString(R.string.overlay_record_permission_denied));
            return START_NOT_STICKY;
        }

        File dir = dirPath != null ? new File(dirPath) : null;
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) {
            fail(getString(R.string.overlay_record_unavailable));
            return START_NOT_STICKY;
        }

        // Foreground first: Android 14 requires the mediaProjection FGS to be up before capturing.
        startForegroundCompat();

        try {
            int[] size = outputSize(height, srcW, srcH);
            String name = "recording-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".mp4";
            File output = new File(dir, name);
            mOutputPath = output.getAbsolutePath();

            MediaRecorder recorder = new MediaRecorder();
            boolean audio = hasMicPermission();
            if (audio) {
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                // Don't let the game audio leak through the mic; no audiomix capture without playback-capture opt-in.
            }
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            if (audio) {
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                recorder.setAudioEncodingBitRate(128_000);
                recorder.setAudioSamplingRate(44_100);
            }
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            recorder.setVideoSize(size[0], size[1]);
            recorder.setVideoEncodingBitRate(bitrateFor(height));
            recorder.setVideoFrameRate(fps);
            recorder.setOutputFile(output.getAbsolutePath());
            recorder.prepare();

            MediaProjectionManager manager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (manager == null) throw new IllegalStateException("MediaProjectionManager unavailable");
            MediaProjection projection = manager.getMediaProjection(resultCode, data);
            if (projection == null) throw new IllegalStateException("MediaProjection unavailable");
            mProjection = projection;
            mRecorder = recorder;

            mVirtualDisplay = projection.createVirtualDisplay(
                    "nemesis-record",
                    size[0], size[1],
                    getResources().getDisplayMetrics().densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    recorder.getSurface(),
                    new VirtualDisplay.Callback() {},
                    null);

            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() {
                    // The system (or the user in quick settings) revoked capture.
                    teardown(true);
                }
            }, null);

            recorder.start();
            sRecording = true;
            sStartElapsedMs = SystemClock.elapsedRealtime();
            Listener l = listener;
            if (l != null) l.onRecordingStarted();
        } catch (Throwable t) {
            android.util.Log.w("NemesisRecord", "Recording failed to start", t);
            fail(getString(R.string.overlay_record_unavailable));
        }
        return START_NOT_STICKY;
    }

    private boolean hasMicPermission() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                getString(R.string.overlay_notification_channel), NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(channel);
    }

    private void startForegroundCompat() {
        Intent stopIntent = new Intent(this, getClass()).setAction(ACTION_STOP);
        int flags = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        PendingIntent stopPi = PendingIntent.getService(this, NOTIFICATION_ID, stopIntent, flags);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.overlay_notification_text))
                .setContentText(getString(R.string.overlay_record_hint))
                .setSmallIcon(R.drawable.notif_icon)
                .setOngoing(true)
                .setSilent(true)
                .setUsesChronometer(true)
                .setWhen(System.currentTimeMillis())
                .addAction(android.R.drawable.ic_menu_close_clear_cancel,
                        getString(R.string.overlay_notification_stop), stopPi);
        Notification notification = builder.build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    /** Output height class and width following the source aspect (16:9 fallback), snapped even. */
    private int[] outputSize(int height, int srcW, int srcH) {
        float aspect = (srcW > 0 && srcH > 0) ? (srcW / (float) srcH) : (16f / 9f);
        int w = Math.round(height * aspect);
        w = Math.max(640, Math.min(2560, w));
        return new int[]{w & ~1, height & ~1};
    }

    private static int bitrateFor(int height) {
        if (height <= 480) return 2_500_000;
        if (height <= 720) return 6_000_000;
        if (height <= 1080) return 10_000_000;
        return 16_000_000;
    }

    private void fail(String message) {
        Listener l = listener;
        String error = message;
        if (l != null) {
            l.onRecordingStopped(null, error);
        } else {
            Toast.makeText(getApplicationContext(), error, Toast.LENGTH_LONG).show();
        }
        teardown(false);
    }

    private void teardown(boolean save) {
        String savedPath = null;
        try {
            if (mRecorder != null) {
                try {
                    mRecorder.stop();
                    if (save) savedPath = mOutputPath;
                } catch (RuntimeException stopFailure) {
                    // No frames were written: drop the empty file instead of keeping it.
                    android.util.Log.w("NemesisRecord", "Recorder stop failed", stopFailure);
                    if (mOutputPath != null) {
                        //noinspection ResultOfMethodCallIgnored
                        new File(mOutputPath).delete();
                        mOutputPath = null;
                    }
                }
                mRecorder.reset();
                mRecorder.release();
                mRecorder = null;
            }
        } catch (Throwable t) {
            android.util.Log.w("NemesisRecord", "Recorder teardown failed", t);
        }
        if (mVirtualDisplay != null) {
            try { mVirtualDisplay.release(); } catch (Throwable ignored) {}
            mVirtualDisplay = null;
        }
        if (mProjection != null) {
            try { mProjection.stop(); } catch (Throwable ignored) {}
            mProjection = null;
        }
        sRecording = false;
        sStartElapsedMs = 0L;
        restoreHud();
        Listener l = listener;
        if (l != null) l.onRecordingStopped(savedPath, null);
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
            // Pre-API 24 fallback handled by system on stopSelf.
        }
        stopSelf();
    }

    private void restoreHud() {
        Runnable hook = hudRestoreHook;
        hudRestoreHook = null;
        if (hook != null) {
            try {
                hook.run();
            } catch (Throwable t) {
                android.util.Log.w("NemesisRecord", "HUD restore hook failed", t);
            }
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (sRecording) {
            teardown(true);
        }
        super.onDestroy();
    }
}
