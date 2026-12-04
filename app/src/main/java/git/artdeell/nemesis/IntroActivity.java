package git.artdeell.nemesis;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

/** Full-screen, one-time Nemesis introduction. */
public class IntroActivity extends Activity {
    private ExoPlayer player;
    private boolean startedLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        PlayerView video = new PlayerView(this);
        video.setUseController(false);
        video.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        video.setKeepContentOnPlayerReset(true);
        video.setBackgroundColor(Color.BLACK);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1));
        TextView skip = new TextView(this);
        skip.setText("SKIP INTRO  ›");
        skip.setTextColor(Color.WHITE);
        skip.setTextSize(14);
        skip.setGravity(Gravity.CENTER);
        skip.setPadding(24, 12, 24, 12);
        skip.setBackgroundColor(0x66000000);
        FrameLayout.LayoutParams skipParams = new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | Gravity.END);
        skipParams.setMargins(0, 0, 28, 24);
        root.addView(skip, skipParams);
        skip.setOnClickListener(v -> openLauncher());
        setContentView(root);

        player = new ExoPlayer.Builder(this).build();
        player.setMediaItem(MediaItem.fromUri("asset:///intro/nemesis_intro.mp4"));
        player.setVolume(1.0f);
        player.setRepeatMode(Player.REPEAT_MODE_OFF);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) openLauncher();
            }
        });
        video.setPlayer(player);
        player.prepare();
        player.play();
    }

    private void openLauncher() {
        if (startedLauncher || isFinishing()) return;
        startedLauncher = true;
        startActivity(new Intent(this, LauncherActivity.class));
        finish();
    }

    @Override protected void onStop() {
        super.onStop();
        if (player != null) player.pause();
    }

    @Override protected void onDestroy() {
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }
}
