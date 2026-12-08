package git.artdeell.nemesis.backgrounds;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;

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
    private String mVideoUri;
    private boolean mVideoFailed;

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
        mPlayerView.animate().cancel();
        mPlayerView.setAlpha(0f);
        mStillView.setImageBitmap(bitmap);
    }

    /** Lets the view paint a drawable resource, like the artwork of a screen. */
    public void setStillResource(int resId) {
        stopVideo();
        mStillView.setVisibility(VISIBLE);
        mPlayerView.animate().cancel();
        mPlayerView.setAlpha(0f);
        mStillView.setImageResource(resId);
    }

    public void setStillScaleType(ImageView.ScaleType type) {
        mStillView.setScaleType(type);
    }

    /** Plays a live wallpaper video, muted and looping, filling the whole view. */
    public void playVideo(Uri uri) {
        if (uri == null || isVideoUriHandled(uri)) return;
        stopVideo();
        final String uriString = uri.toString();
        mVideoUri = uriString;
        mVideoFailed = false;
        // The launcher itself is backdrop of last resort: until the poster frame or the first
        // decoded video frame is on screen, keep the still hidden instead of flashing the
        // default artwork over the wallpaper the user picked.
        mStillView.setVisibility(mStillView.getDrawable() != null ? View.VISIBLE : View.INVISIBLE);
        mPlayerView.animate().cancel();
        mPlayerView.setAlpha(0f);
        mPlayerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        loadPosterFrameAsync(uri, uriString);

        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(getContext())
                .setEnableDecoderFallback(true);
        ExoPlayer player = new ExoPlayer.Builder(getContext(), renderersFactory).build();
        player.setMediaItem(MediaItem.fromUri(uri));
        player.setVolume(0f);
        player.setRepeatMode(Player.REPEAT_MODE_ONE);
        player.addListener(new Player.Listener() {
            @Override
            public void onRenderedFirstFrame() {
                if (mPlayer != player) return;
                mPlayerView.animate().alpha(1f).setDuration(220).start();
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                if (mPlayer != player) return;
                mPlayerView.setPlayer(null);
                player.release();
                mPlayer = null;
                mVideoFailed = true;
                mPlayerView.animate().cancel();
                mPlayerView.setAlpha(0f);
                // Never leave the backdrop blank, and never substitute the default artwork:
                // fall back to a plain dark surface.
                if (mStillView.getDrawable() == null) mStillView.setImageResource(R.color.background_app);
                mStillView.setVisibility(VISIBLE);
            }
        });
        mPlayerView.setPlayer(player);
        mPlayer = player;
        player.setPlayWhenReady(true);
        player.prepare();
    }

    private void loadPosterFrameAsync(Uri uri, String expectedUri) {
        if (!"file".equalsIgnoreCase(uri.getScheme()) || uri.getPath() == null) return;
        final String path = uri.getPath();
        NemesisApplication.sExecutorService.execute(() -> {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            Bitmap frame = null;
            try {
                retriever.setDataSource(path);
                frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            } catch (RuntimeException ignored) {
            } finally {
                try { retriever.release(); } catch (Exception ignored) {}
            }
            if (frame == null) return;
            final Bitmap poster = frame;
            Tools.runOnUiThread(() -> {
                if (!expectedUri.equals(mVideoUri)) {
                    poster.recycle();
                    return;
                }
                mStillView.setImageBitmap(poster);
                mStillView.setVisibility(VISIBLE);
            });
        });
    }

    public boolean isPlayingVideo() {
        return mPlayer != null;
    }

    /** @return true if this URI is already playing or already failed, avoiding repeated restarts. */
    public boolean isVideoUriHandled(Uri uri) {
        return uri != null && uri.toString().equals(mVideoUri)
                && (mPlayer != null || mVideoFailed);
    }

    /** Releases the player and clears its source; a paused player retains a decoder and surface. */
    public void stopVideo() {
        mPlayerView.animate().cancel();
        mPlayerView.setAlpha(0f);
        if (mPlayer != null) {
            mPlayerView.setPlayer(null);
            mPlayer.release();
            mPlayer = null;
        }
        mVideoUri = null;
        mVideoFailed = false;
    }

    public void onResume() {
        mPlayerView.onResume();
        if (mPlayer != null) mPlayer.play();
    }

    public void onPause() {
        if (mPlayer != null) mPlayer.pause();
        mPlayerView.onPause();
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
