package git.artdeell.mojo.skins;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

/**
 * Shows a cape: a plain texture stays still, a sprite sheet is played frame by frame so animated
 * capes move in the library just like they do in game.
 */
public class CapePreviewView extends AppCompatImageView {
    private static final long DEFAULT_FRAME_MILLIS = 66;

    private Bitmap[] mFrames;
    private int mFrameMillis = (int) DEFAULT_FRAME_MILLIS;
    private int mFrame;
    private long mLastFrameAt;
    private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Runnable mTicker = new Runnable() {
        @Override
        public void run() {
            if (mFrames == null || mFrames.length <= 1) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (now - mLastFrameAt >= mFrameMillis) {
                mFrame = (mFrame + 1) % mFrames.length;
                mLastFrameAt = now;
                invalidate();
            }
            postOnAnimation(this);
        }
    };

    public CapePreviewView(Context context) {
        super(context);
    }

    public CapePreviewView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public CapePreviewView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** Plays the given frames. A single frame is simply shown and nothing tickers. */
    public void setFrames(Bitmap[] frames, int frameMillis) {
        stop();
        mFrames = frames;
        mFrameMillis = frameMillis > 0 ? frameMillis : (int) DEFAULT_FRAME_MILLIS;
        mFrame = 0;
        mLastFrameAt = android.os.SystemClock.uptimeMillis();
        if (frames != null && frames.length > 1) postOnAnimation(mTicker);
        invalidate();
    }

    public void stop() {
        removeCallbacks(mTicker);
        mFrames = null;
        mFrame = 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Bitmap[] frames = mFrames;
        if (frames == null || frames.length == 0) {
            super.onDraw(canvas);
            return;
        }
        Bitmap bitmap = frames[Math.min(mFrame, frames.length - 1)];
        if (bitmap == null || bitmap.isRecycled()) {
            super.onDraw(canvas);
            return;
        }
        float scale = Math.min((float) getWidth() / bitmap.getWidth(),
                (float) getHeight() / bitmap.getHeight());
        if (scale <= 0) return;
        float width = bitmap.getWidth() * scale;
        float height = bitmap.getHeight() * scale;
        float left = (getWidth() - width) / 2f;
        float top = (getHeight() - height) / 2f;
        canvas.drawBitmap(bitmap, null,
                new android.graphics.RectF(left, top, left + width, top + height), mPaint);
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(android.view.View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && mFrames != null && mFrames.length > 1) {
            mLastFrameAt = android.os.SystemClock.uptimeMillis();
            postOnAnimation(mTicker);
        } else {
            removeCallbacks(mTicker);
        }
    }
}
