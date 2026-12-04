package git.artdeell.nemesis.input.gamepad;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import git.artdeell.nemesis.R;

/**
 * Outline drawing of a controller. The parts light up when their button is held down,
 * so the user can check that the buttons are recognized before mapping them.
 */
public class GamepadDiagramView extends View {
    // Same order as the button arrays of GamepadMapperAdapter
    public static final int BUTTON_A = 0;
    public static final int BUTTON_B = 1;
    public static final int BUTTON_X = 2;
    public static final int BUTTON_Y = 3;
    public static final int BUTTON_START = 4;
    public static final int BUTTON_SELECT = 5;
    public static final int TRIGGER_RIGHT = 6;
    public static final int TRIGGER_LEFT = 7;
    public static final int SHOULDER_RIGHT = 8;
    public static final int SHOULDER_LEFT = 9;
    public static final int DIRECTION_FORWARD = 10;
    public static final int DIRECTION_RIGHT = 11;
    public static final int DIRECTION_LEFT = 12;
    public static final int DIRECTION_BACKWARD = 13;
    public static final int THUMBSTICK_RIGHT = 14;
    public static final int THUMBSTICK_LEFT = 15;
    public static final int DPAD_UP = 16;
    public static final int DPAD_DOWN = 17;
    public static final int DPAD_RIGHT = 18;
    public static final int DPAD_LEFT = 19;

    private static final float DESIGN_WIDTH = 360f;
    private static final float DESIGN_HEIGHT = 204f;

    private static final float LEFT_STICK_X = 138f;
    private static final float RIGHT_STICK_X = 222f;
    private static final float STICK_Y = 124f;

    private final boolean[] mPressed = new boolean[20];
    private final Paint mOutline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHighlight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBodyFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLeader = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mBody = new Path();
    private final Path mDpad = new Path();
    private final RectF mRect = new RectF();
    private boolean mDirectionStickLeft = true;

    public GamepadDiagramView(Context context) {
        this(context, null);
    }

    public GamepadDiagramView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mOutline.setStyle(Paint.Style.STROKE);
        mOutline.setStrokeWidth(1.3f);
        mOutline.setColor(0xFF2B2622);
        mHighlight.setStyle(Paint.Style.FILL);
        mHighlight.setColor(0xFF2BA93B);
        mBodyFill.setStyle(Paint.Style.FILL);
        mBodyFill.setColor(0xFFFFFFFF);
        mLabel.setColor(0xFF24211D);
        mLabel.setTextSize(8.5f);
        mLeader.setStyle(Paint.Style.STROKE);
        mLeader.setStrokeWidth(0.8f);
        mLeader.setColor(0xFF9A938B);
        try {
            mLabel.setTypeface(ResourcesCompat.getFont(context, R.font.inter_semibold));
        } catch (Throwable ignored) {
            // Falls back to the default typeface
        }
        buildBody();
    }

    private void buildBody() {
        Path block = new Path();
        block.addRoundRect(new RectF(64, 46, 296, 152), 34, 34, Path.Direction.CW);
        Path leftGrip = new Path();
        leftGrip.addRoundRect(new RectF(34, 72, 104, 200), 32, 32, Path.Direction.CW);
        Path rightGrip = new Path();
        rightGrip.addRoundRect(new RectF(256, 72, 326, 200), 32, 32, Path.Direction.CW);
        mBody.reset();
        mBody.op(block, leftGrip, Path.Op.UNION);
        mBody.op(mBody, rightGrip, Path.Op.UNION);

        Path vertical = new Path();
        vertical.addRoundRect(new RectF(93, 78, 107, 118), 4, 4, Path.Direction.CW);
        Path horizontal = new Path();
        horizontal.addRoundRect(new RectF(80, 91, 120, 105), 4, 4, Path.Direction.CW);
        mDpad.reset();
        mDpad.op(vertical, horizontal, Path.Op.UNION);
    }

    /** Marks one button as held down or released. */
    public void setButtonPressed(int index, boolean pressed) {
        if (index < 0 || index >= mPressed.length || mPressed[index] == pressed) return;
        mPressed[index] = pressed;
        invalidate();
    }

    public void clearPressed() {
        for (int i = 0; i < mPressed.length; i++) mPressed[i] = false;
        invalidate();
    }

    /** @param directionStickLeft whether the left stick (true) or the right one sends the direction keys */
    public void setDirectionStickLeft(boolean directionStickLeft) {
        if (mDirectionStickLeft == directionStickLeft) return;
        mDirectionStickLeft = directionStickLeft;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = Math.min(getWidth() / DESIGN_WIDTH, getHeight() / DESIGN_HEIGHT);
        if (scale <= 0) return;
        canvas.save();
        canvas.translate((getWidth() - DESIGN_WIDTH * scale) / 2f, (getHeight() - DESIGN_HEIGHT * scale) / 2f);
        canvas.scale(scale, scale);

        drawShoulders(canvas);
        canvas.drawPath(mBody, mBodyFill);
        canvas.drawPath(mBody, mOutline);
        drawCenterButtons(canvas);
        drawDpad(canvas);
        drawFaceButtons(canvas);
        drawSticks(canvas);
        drawLabels(canvas);

        canvas.restore();
    }

    private void roundRect(Canvas canvas, float left, float top, float right, float bottom, float radius) {
        mRect.set(left, top, right, bottom);
        canvas.drawRoundRect(mRect, radius, radius, mOutline);
    }

    private void fillRoundRect(Canvas canvas, float left, float top, float right, float bottom, float radius) {
        mRect.set(left, top, right, bottom);
        canvas.drawRoundRect(mRect, radius, radius, mHighlight);
    }

    private void drawShoulders(Canvas canvas) {
        // Triggers sit behind the shoulder buttons, which sit behind the body.
        if (mPressed[TRIGGER_LEFT]) fillRoundRect(canvas, 58, 26, 122, 60, 12);
        roundRect(canvas, 58, 26, 122, 60, 12);
        if (mPressed[SHOULDER_LEFT]) fillRoundRect(canvas, 66, 36, 126, 62, 10);
        roundRect(canvas, 66, 36, 126, 62, 10);
        if (mPressed[TRIGGER_RIGHT]) fillRoundRect(canvas, 238, 26, 302, 60, 12);
        roundRect(canvas, 238, 26, 302, 60, 12);
        if (mPressed[SHOULDER_RIGHT]) fillRoundRect(canvas, 234, 36, 294, 62, 10);
        roundRect(canvas, 234, 36, 294, 62, 10);
    }

    private void drawCenterButtons(Canvas canvas) {
        if (mPressed[BUTTON_SELECT]) fillRoundRect(canvas, 156, 76, 170, 82, 3);
        roundRect(canvas, 156, 76, 170, 82, 3);
        if (mPressed[BUTTON_START]) fillRoundRect(canvas, 190, 76, 204, 82, 3);
        roundRect(canvas, 190, 76, 204, 82, 3);
        canvas.drawCircle(180, 94, 6, mOutline);
        // Speaker grille
        for (int i = 0; i < 5; i++) {
            canvas.drawCircle(172 + i * 4, 108, 0.7f, mOutline);
        }
    }

    private void drawDpad(Canvas canvas) {
        if (mPressed[DPAD_UP]) fillRoundRect(canvas, 93, 78, 107, 98, 4);
        if (mPressed[DPAD_DOWN]) fillRoundRect(canvas, 93, 98, 107, 118, 4);
        if (mPressed[DPAD_LEFT]) fillRoundRect(canvas, 80, 91, 100, 105, 4);
        if (mPressed[DPAD_RIGHT]) fillRoundRect(canvas, 100, 91, 120, 105, 4);
        canvas.drawPath(mDpad, mOutline);
    }

    private void drawFaceButton(Canvas canvas, float cx, float cy, int index) {
        if (mPressed[index]) canvas.drawCircle(cx, cy, 9.5f, mHighlight);
        canvas.drawCircle(cx, cy, 9.5f, mOutline);
    }

    private void drawFaceButtons(Canvas canvas) {
        // The leader of the X button passes behind the right button, so it is drawn first.
        canvas.drawLine(296, 96, 244, 96, mLeader);
        drawFaceButton(canvas, 252, 76, BUTTON_Y);
        drawFaceButton(canvas, 234, 96, BUTTON_X);
        drawFaceButton(canvas, 270, 96, BUTTON_B);
        drawFaceButton(canvas, 252, 116, BUTTON_A);

        // Triangle, square, circle and cross, like on a PlayStation pad
        Path triangle = new Path();
        triangle.moveTo(252, 71.5f);
        triangle.lineTo(247.5f, 79.5f);
        triangle.lineTo(256.5f, 79.5f);
        triangle.close();
        canvas.drawPath(triangle, mOutline);
        canvas.drawRect(230.5f, 92.5f, 237.5f, 99.5f, mOutline);
        canvas.drawCircle(270, 96, 3.5f, mOutline);
        canvas.drawLine(249, 113, 255, 119, mOutline);
        canvas.drawLine(255, 113, 249, 119, mOutline);
    }

    private void drawStick(Canvas canvas, float cx, float cy, int pressIndex) {
        if (mPressed[pressIndex]) canvas.drawCircle(cx, cy, 9, mHighlight);
        canvas.drawCircle(cx, cy, 15.5f, mOutline);
        canvas.drawCircle(cx, cy, 9, mOutline);
    }

    private void drawSticks(Canvas canvas) {
        float directionX = mDirectionStickLeft ? LEFT_STICK_X : RIGHT_STICK_X;
        if (mPressed[DIRECTION_FORWARD]) canvas.drawCircle(directionX, STICK_Y - 11, 3, mHighlight);
        if (mPressed[DIRECTION_BACKWARD]) canvas.drawCircle(directionX, STICK_Y + 11, 3, mHighlight);
        if (mPressed[DIRECTION_LEFT]) canvas.drawCircle(directionX - 11, STICK_Y, 3, mHighlight);
        if (mPressed[DIRECTION_RIGHT]) canvas.drawCircle(directionX + 11, STICK_Y, 3, mHighlight);
        drawStick(canvas, LEFT_STICK_X, STICK_Y, THUMBSTICK_LEFT);
        drawStick(canvas, RIGHT_STICK_X, STICK_Y, THUMBSTICK_RIGHT);
    }

    private void label(Canvas canvas, String text, float x, float y, boolean alignEnd, boolean centered) {
        float width = mLabel.measureText(text);
        float drawX = centered ? x - width / 2f : (alignEnd ? x - width : x);
        canvas.drawText(text, drawX, y, mLabel);
    }

    private void drawLabels(Canvas canvas) {
        // Shoulders
        label(canvas, "L1", 24, 24, false, false);
        canvas.drawLine(44, 21, 72, 21, mLeader);
        canvas.drawLine(72, 21, 88, 36, mLeader);
        label(canvas, "L2", 24, 44, false, false);
        canvas.drawLine(44, 41, 58, 41, mLeader);
        label(canvas, "R1", 336, 24, true, false);
        canvas.drawLine(316, 21, 288, 21, mLeader);
        canvas.drawLine(288, 21, 272, 36, mLeader);
        label(canvas, "R2", 336, 44, true, false);
        canvas.drawLine(316, 41, 302, 41, mLeader);

        // D-Pad
        label(canvas, "D-Pad", 4, 101, false, false);
        canvas.drawLine(38, 98, 80, 98, mLeader);

        // Face buttons
        label(canvas, "Y Button", 300, 79, false, false);
        canvas.drawLine(296, 76, 262, 76, mLeader);
        label(canvas, "X Button", 300, 99, false, false);
        label(canvas, "A Button", 300, 119, false, false);
        canvas.drawLine(296, 116, 262, 116, mLeader);

        // Sticks
        canvas.drawLine(LEFT_STICK_X, 140, LEFT_STICK_X, 166, mLeader);
        label(canvas, "Left Stick", LEFT_STICK_X, 177, false, true);
        canvas.drawLine(RIGHT_STICK_X, 140, RIGHT_STICK_X, 166, mLeader);
        label(canvas, "Right Stick", RIGHT_STICK_X, 177, false, true);
    }
}
