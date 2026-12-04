package git.artdeell.nemesis.backgrounds;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import git.artdeell.nemesis.R;

/**
 * The artwork behind the launcher.
 *
 * <p>A still background is a bitmap and nothing moves. A live wallpaper is a video that plays
 * silently in a loop, forever, without any controls: it is the wallpaper of the launcher and not
 * something the user is meant to pause.</p>
 */
public class LiveBackgroundView extends FrameLayout {
    private final ImageView mStillView;
    private final PlayerView mPlayerView;
    private ExoPlayer mPlayer;

    public LiveBackgroundView(Context context) {
        this(context, null);
    }

    public LiveBackgroundView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public LiveBackgroundView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        LayoutInflater.from(context).inflate(R.layout.view_live_background, this, true);
        mStillView = findViewById(R.id.live_background_still);
        mPlayerView = findViewById(R.id.live_background_video);
        mPlayerView.setUseController(false);
    }

    /** Shows a still image, dropping any video that was playing. */
    public void setStill(Bitmap bitmap) {
        stopVideo();
        mStillView.setVisibility(VISIBLE);
        mPlayerView.setVisibility(GONE);
        mStillView.setImageBitmap(bitmap);
    }

    /** Lets the view paint a drawable resource, like the artwork of a screen. */
    public void setStillResource(int resId) {
        stopVideo();
        mStillView.setVisibility(VISIBLE);
        mPlayerView.setVisibility(GONE);
        mStillView.setImageResource(resId);
    }

    public void setStillScaleType(ImageView.ScaleType type) {
        mStillView.setScaleType(type);
    }

    /** Plays a live wallpaper video, muted and looping, filling the whole view. */
    public void playVideo(Uri uri) {
        stopVideo();
        mStillView.setVisibility(GONE);
        mPlayerView.setVisibility(VISIBLE);
        mPlayerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        ExoPlayer player = new ExoPlayer.Builder(getContext()).build();
        player.setMediaItem(MediaItem.fromUri(uri));
        player.setVolume(0f);
        player.setRepeatMode(Player.REPEAT_MODE_ONE);
        player.setPlayWhenReady(true);
        mPlayerView.setPlayer(player);
        player.prepare();
        mPlayer = player;
    }

    public boolean isPlayingVideo() {
        return mPlayer != null;
    }

    /** Releases the player; a paused video would keep a decoder and a surface alive. */
    public void stopVideo() {
        if (mPlayer == null) return;
        mPlayerView.setPlayer(null);
        mPlayer.release();
        mPlayer = null;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopVideo();
    }

    @Override
    public void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (mPlayer == null) return;
        if (visibility == View.VISIBLE) mPlayer.play();
        else mPlayer.pause();
    }
}
