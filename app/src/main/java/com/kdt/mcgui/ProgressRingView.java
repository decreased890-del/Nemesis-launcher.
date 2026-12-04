package com.kdt.mcgui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import git.artdeell.nemesis.R;

/** Circular progress indicator used by the download dialog. */
public class ProgressRingView extends View {
    private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mArcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBounds = new RectF();
    private float mProgress;
    private boolean mIndeterminate;
    private float mAngle;

    public ProgressRingView(Context context) {
        this(context, null);
    }

    public ProgressRingView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float stroke = 4 * getResources().getDisplayMetrics().density;
        mTrackPaint.setStyle(Paint.Style.STROKE);
        mTrackPaint.setStrokeWidth(stroke);
        mTrackPaint.setColor(getResources().getColor(R.color.ui_track));
        mArcPaint.setStyle(Paint.Style.STROKE);
        mArcPaint.setStrokeWidth(stroke);
        mArcPaint.setStrokeCap(Paint.Cap.ROUND);
        mArcPaint.setColor(getResources().getColor(R.color.ui_green));
    }

    /** @param percent 0 to 100 */
    public void setProgress(int percent) {
        mProgress = Math.max(0f, Math.min(1f, percent / 100f));
        mIndeterminate = false;
        invalidate();
    }

    public void setIndeterminate(boolean indeterminate) {
        mIndeterminate = indeterminate;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float inset = mTrackPaint.getStrokeWidth() / 2f + 1;
        mBounds.set(inset, inset, getWidth() - inset, getHeight() - inset);
        canvas.drawOval(mBounds, mTrackPaint);
        if (mIndeterminate) {
            mAngle = (mAngle + 6f) % 360f;
            canvas.drawArc(mBounds, mAngle, 90f, false, mArcPaint);
            postInvalidateOnAnimation();
        } else if (mProgress > 0f) {
            canvas.drawArc(mBounds, -90f, 360f * mProgress, false, mArcPaint);
        }
    }
}
