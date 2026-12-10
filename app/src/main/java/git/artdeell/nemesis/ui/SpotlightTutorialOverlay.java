package git.artdeell.nemesis.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.booster.GameBoosterEngine;

/**
 * Interactive animated spotlight tutorial overlay shown after first-time onboarding.
 */
public class SpotlightTutorialOverlay extends FrameLayout {

    public static final class Step {
        public final View target;
        public final String title;
        public final String body;

        public Step(View target, String title, String body) {
            this.target = target;
            this.title = title;
            this.body = body;
        }
    }

    private final List<Step> mSteps = new ArrayList<>();
    private int mIndex = 0;

    private final Paint mDimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mClearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mSpotlightRect = new RectF();
    private final RectF mAnimStartRect = new RectF();
    private final RectF mAnimTargetRect = new RectF();

    private final LinearLayout mTooltipCard;
    private final TextView mStepBadge;
    private final TextView mTitleView;
    private final TextView mBodyView;
    private final TextView mSkipBtn;
    private final TextView mNextBtn;
    private ValueAnimator mPulseAnimator;
    private float mPulsePhase = 0f;
    private Runnable mOnFinished;

    public SpotlightTutorialOverlay(@NonNull Context context) {
        super(context);
        setWillNotDraw(false);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        setClickable(true);
        setFocusable(true);

        mDimPaint.setColor(0xC007090F);
        mClearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        mGlowPaint.setStyle(Paint.Style.STROKE);
        mGlowPaint.setColor(0xFF9C7DFF);
        mGlowPaint.setStrokeWidth(dp(2.5f));

        mTooltipCard = new LinearLayout(context);
        mTooltipCard.setOrientation(LinearLayout.VERTICAL);
        mTooltipCard.setBackgroundResource(R.drawable.bg_glass_modal);
        int p = Math.round(dp(14));
        mTooltipCard.setPadding(p, p, p, p);

        mStepBadge = new TextView(context);
        mStepBadge.setTextColor(0xFFB89CFF);
        mStepBadge.setTextSize(10.5f);
        mTooltipCard.addView(mStepBadge);

        mTitleView = new TextView(context);
        mTitleView.setTextColor(0xFFFFFFFF);
        mTitleView.setTextSize(15f);
        mTitleView.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = Math.round(dp(4));
        mTooltipCard.addView(mTitleView, tp);

        mBodyView = new TextView(context);
        mBodyView.setTextColor(0xD0FFFFFF);
        mBodyView.setTextSize(12f);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Math.round(dp(6));
        mTooltipCard.addView(mBodyView, bp);

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = Math.round(dp(12));
        mTooltipCard.addView(actions, ap);

        mSkipBtn = new TextView(context);
        mSkipBtn.setText(R.string.tutorial_skip);
        mSkipBtn.setTextColor(0xB0FFFFFF);
        mSkipBtn.setTextSize(12f);
        int sp = Math.round(dp(10));
        mSkipBtn.setPadding(sp, sp / 2, sp, sp / 2);
        mSkipBtn.setOnClickListener(v -> finish());
        actions.addView(mSkipBtn);

        mNextBtn = new TextView(context);
        mNextBtn.setBackgroundResource(R.drawable.bg_purple_cta);
        mNextBtn.setTextColor(0xFFFFFFFF);
        mNextBtn.setTextSize(12f);
        mNextBtn.setTypeface(null, android.graphics.Typeface.BOLD);
        mNextBtn.setPadding(Math.round(dp(16)), Math.round(dp(7)), Math.round(dp(16)), Math.round(dp(7)));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.setMarginStart(Math.round(dp(8)));
        mNextBtn.setOnClickListener(v -> next());
        actions.addView(mNextBtn, np);

        LayoutParams cardLp = new LayoutParams(Math.round(dp(300)), ViewGroup.LayoutParams.WRAP_CONTENT);
        addView(mTooltipCard, cardLp);
    }

    public void start(@NonNull List<Step> steps, Runnable onFinished) {
        mSteps.clear();
        for (Step s : steps) {
            if (s.target != null && s.target.getVisibility() == VISIBLE && s.target.getWidth() > 0) {
                mSteps.add(s);
            }
        }
        mOnFinished = onFinished;
        if (mSteps.isEmpty()) {
            finish();
            return;
        }
        mIndex = 0;
        mPulseAnimator = ValueAnimator.ofFloat(0f, 1f);
        mPulseAnimator.setDuration(1100);
        mPulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
        mPulseAnimator.setRepeatMode(ValueAnimator.REVERSE);
        mPulseAnimator.addUpdateListener(a -> {
            mPulsePhase = (float) a.getAnimatedValue();
            invalidate();
        });
        mPulseAnimator.start();
        showStep(0);
    }

    private void next() {
        if (mIndex + 1 >= mSteps.size()) {
            finish();
        } else {
            showStep(mIndex + 1);
        }
    }

    private void showStep(int index) {
        mIndex = index;
        Step step = mSteps.get(index);
        mStepBadge.setText("TUTORIAL · " + (index + 1) + " / " + mSteps.size());
        mTitleView.setText(step.title);
        mBodyView.setText(step.body);
        mNextBtn.setText(index == mSteps.size() - 1 ? R.string.tutorial_finish : R.string.tutorial_next);

        int[] rootLoc = new int[2];
        int[] tgtLoc = new int[2];
        getLocationInWindow(rootLoc);
        step.target.getLocationInWindow(tgtLoc);
        float pad = dp(6);
        mAnimStartRect.set(mSpotlightRect);
        mAnimTargetRect.set(
                tgtLoc[0] - rootLoc[0] - pad,
                tgtLoc[1] - rootLoc[1] - pad,
                tgtLoc[0] - rootLoc[0] + step.target.getWidth() + pad,
                tgtLoc[1] - rootLoc[1] + step.target.getHeight() + pad
        );
        if (mAnimStartRect.isEmpty()) {
            mAnimStartRect.set(mAnimTargetRect);
        }

        ValueAnimator morph = ValueAnimator.ofFloat(0f, 1f);
        morph.setDuration(280);
        morph.setInterpolator(new DecelerateInterpolator());
        morph.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            mSpotlightRect.set(
                    lerp(mAnimStartRect.left, mAnimTargetRect.left, t),
                    lerp(mAnimStartRect.top, mAnimTargetRect.top, t),
                    lerp(mAnimStartRect.right, mAnimTargetRect.right, t),
                    lerp(mAnimStartRect.bottom, mAnimTargetRect.bottom, t)
            );
            invalidate();
        });
        morph.start();

        positionTooltip(mAnimTargetRect);
    }

    private void positionTooltip(RectF target) {
        mTooltipCard.post(() -> {
            int w = getWidth();
            int h = getHeight();
            int cw = mTooltipCard.getWidth() > 0 ? mTooltipCard.getWidth() : Math.round(dp(300));
            int ch = mTooltipCard.getHeight() > 0 ? mTooltipCard.getHeight() : Math.round(dp(150));
            float margin = dp(16);

            float tx;
            float ty;
            // Place horizontally opposite the target if near right/left edge, else centered near it
            if (target.centerX() > w * 0.55f) {
                tx = Math.max(margin, target.left - cw - margin);
                ty = Math.max(margin, Math.min(h - ch - margin, target.centerY() - ch / 2f));
            } else {
                tx = Math.max(margin, Math.min(w - cw - margin, target.left));
                if (target.top > h * 0.5f) {
                    ty = Math.max(margin, target.top - ch - margin);
                } else {
                    ty = Math.min(h - ch - margin, target.bottom + margin);
                }
            }
            mTooltipCard.animate()
                    .x(tx)
                    .y(ty)
                    .alpha(1f)
                    .setDuration(240)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        });
    }

    private void finish() {
        if (mPulseAnimator != null) {
            mPulseAnimator.cancel();
            mPulseAnimator = null;
        }
        GameBoosterEngine.setTutorialDone(getContext(), true);
        ViewGroup parent = (ViewGroup) getParent();
        if (parent != null) {
            parent.removeView(this);
        }
        if (mOnFinished != null) mOnFinished.run();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRect(0, 0, getWidth(), getHeight(), mDimPaint);
        if (!mSpotlightRect.isEmpty()) {
            float r = dp(12);
            canvas.drawRoundRect(mSpotlightRect, r, r, mClearPaint);
            mGlowPaint.setAlpha(Math.round(140 + 115 * mPulsePhase));
            float expand = dp(2) * mPulsePhase;
            RectF glow = new RectF(
                    mSpotlightRect.left - expand,
                    mSpotlightRect.top - expand,
                    mSpotlightRect.right + expand,
                    mSpotlightRect.bottom + expand
            );
            canvas.drawRoundRect(glow, r + expand, r + expand, mGlowPaint);
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
