package git.artdeell.nemesis.colorselector;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import git.artdeell.nemesis.Tools;



public class HueView extends View {
    private final Paint blackPaint = new Paint();
    private Bitmap mGamma;
    private HueSelectionListener mHueSelectionListener;
    private float mSelectionHue;
    private float mHeightHueRatio;
    private float mHueHeightRatio;
    private float mWidth;
    private float mHeight;
    private float mWidthThird;
    private boolean mHorizontal;
    public HueView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        blackPaint.setColor(Color.BLACK);
        blackPaint.setStrokeWidth(Tools.dpToPx(3));
    }

    public void setHueSelectionListener(HueSelectionListener listener) {
        mHueSelectionListener = listener;
    }
    public void setHue(float hue) {
        mSelectionHue = hue;
        invalidate();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        mSelectionHue = (mHorizontal ? event.getX() : event.getY()) * mHeightHueRatio;
        invalidate();
        if(mHueSelectionListener != null) mHueSelectionListener.onHueSelected(mSelectionHue);
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawBitmap(mGamma, 0, 0 ,null);
        float linePos = mSelectionHue * mHueHeightRatio;
        if (mHorizontal) {
            canvas.drawLine(linePos, 0, linePos, mWidthThird, blackPaint);
            canvas.drawLine(linePos, mWidthThird * 2, linePos, mHeight, blackPaint);
        } else {
            canvas.drawLine(0, linePos, mWidthThird, linePos, blackPaint);
            canvas.drawLine(mWidthThird * 2, linePos, mWidth, linePos, blackPaint);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int old_w, int old_h) {
        mWidth = w;
        mHeight = h;
        // Wide views draw the hue from left to right, tall ones from top to bottom.
        mHorizontal = w > h;
        mWidthThird = (mHorizontal ? mHeight : mWidth) / 3;
        regenerateGammaBitmap();
    }

    protected void regenerateGammaBitmap() {
        if(mGamma != null)
            mGamma.recycle();
        mGamma = Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        Canvas canvas = new Canvas(mGamma);
        float size = mHorizontal ? mWidth : mHeight;
        mHeightHueRatio = 360 / size;
        mHueHeightRatio = size / 360;
        float[] hsvFiller = new float[] {0, 1, 1};
        for(float i = 0; i < size; i++) {
            hsvFiller[0] = i * mHeightHueRatio;
            paint.setColor(Color.HSVToColor(hsvFiller));
            if (mHorizontal) {
                canvas.drawLine(i, 0, i, mHeight, paint);
            } else {
                canvas.drawLine(0, i, mWidth, i, paint);
            }
        }
    }
}
