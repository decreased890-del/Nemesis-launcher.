package com.kdt;


import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import androidx.annotation.CallSuper;
import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import git.artdeell.nemesis.R;

/**
 * The base class for side dialog views
 * A side dialog is a dialog appearing from one side of the screen
 */
public abstract class SideDialogView {

    private final ViewGroup mParent;
    private final @LayoutRes int mLayoutId;
    private ViewGroup mDialogLayout;
    private DefocusableScrollView mScrollView;
    protected View mDialogContent;

    protected final int mMargin;
    private ObjectAnimator mSideDialogAnimator;
    protected boolean mDisplaying = false;

    /* UI elements */
    private Button mStartButton, mMiddleButton, mEndButton;
    private TextView mTitleTextview;
    private View mTitleDivider;
    private View mButtonRow;
    private CharSequence mTitleText;

    /* Data to store when the UI element has yet to be inflated */
    private @StringRes int mStartButtonStringId, mMiddleButtonStringId, mEndButtonStringId, mTitleStringId;
    private View.OnClickListener mStartButtonListener, mMiddleButtonListener, mEndButtonListener;
    private boolean mStartButtonPrimary = true, mEndButtonPrimary = true;


    public SideDialogView(Context context, ViewGroup parent, @LayoutRes int layoutId) {
        mMargin = context.getResources().getDimensionPixelOffset(R.dimen._20sdp);
        mParent = parent;
        mLayoutId = layoutId;
    }

    public void setTitle(@StringRes int textId) {
        mTitleStringId = textId;
        setTitle(mParent.getContext().getString(textId));
    }

    public void setTitle(CharSequence title) {
        mTitleText = title;
        if (mDialogLayout != null) {
            mTitleTextview.setText(title);
            mTitleTextview.setVisibility(View.VISIBLE);
            mTitleDivider.setVisibility(View.VISIBLE);
        }
    }

    public final void setStartButtonListener(@StringRes int textId, @Nullable View.OnClickListener listener) {
        mStartButtonStringId = textId;
        mStartButtonListener = listener;
        if (mDialogLayout != null) setButton(mStartButton, textId, listener);
    }

    public final void setMiddleButtonListener(@StringRes int textId, @Nullable View.OnClickListener listener) {
        mMiddleButtonStringId = textId;
        mMiddleButtonListener = listener;
        if (mDialogLayout != null) setButton(mMiddleButton, textId, listener);
    }

    public final void setEndButtonListener(@StringRes int textId, @Nullable View.OnClickListener listener) {
        mEndButtonStringId = textId;
        mEndButtonListener = listener;
        if (mDialogLayout != null) setButton(mEndButton, textId, listener);
    }

    /** Chooses which of the outer buttons is the filled (primary) one. The middle one is always outlined. */
    public final void setButtonStyles(boolean startPrimary, boolean endPrimary) {
        mStartButtonPrimary = startPrimary;
        mEndButtonPrimary = endPrimary;
        if (mDialogLayout != null) applyButtonStyles();
    }

    private void applyButtonStyles() {
        applyButtonStyle(mStartButton, mStartButtonPrimary);
        applyButtonStyle(mEndButton, mEndButtonPrimary);
    }

    private void applyButtonStyle(Button button, boolean primary) {
        button.setBackgroundResource(primary ? R.drawable.bg_pill_green : R.drawable.bg_pill_outline);
        button.setTextColor(primary ? 0xFFFFFFFF
                : ContextCompat.getColor(button.getContext(), R.color.ui_text));
    }

    private void setButton(@NonNull Button button, @StringRes int textId, @Nullable View.OnClickListener listener) {
        button.setText(textId);
        button.setOnClickListener(listener);
        button.setVisibility(View.VISIBLE);
        updateButtonRow();
    }

    private void updateButtonRow() {
        if (mButtonRow == null) return;
        boolean anyVisible = mStartButton.getVisibility() == View.VISIBLE
                || mMiddleButton.getVisibility() == View.VISIBLE
                || mEndButton.getVisibility() == View.VISIBLE;
        mButtonRow.setVisibility(anyVisible ? View.VISIBLE : View.GONE);
    }


    private void inflateLayout() {
        if(mDialogLayout != null) {
            Log.w("SideDialogView", "Layout already inflated");
            return;
        }

        // Inflate layouts
        mDialogLayout = (ViewGroup) LayoutInflater.from(mParent.getContext()).inflate(R.layout.dialog_side_dialog, mParent, false);
        mScrollView = mDialogLayout.findViewById(R.id.side_dialog_scrollview);
        mStartButton = mDialogLayout.findViewById(R.id.side_dialog_start_button);
        mMiddleButton = mDialogLayout.findViewById(R.id.side_dialog_middle_button);
        mEndButton = mDialogLayout.findViewById(R.id.side_dialog_end_button);
        mTitleTextview = mDialogLayout.findViewById(R.id.side_dialog_title_textview);
        mTitleDivider = mDialogLayout.findViewById(R.id.side_dialog_title_divider);
        mButtonRow = mDialogLayout.findViewById(R.id.side_dialog_button_row);

        LayoutInflater.from(mParent.getContext()).inflate(mLayoutId, mScrollView, true);
        mDialogContent = mScrollView.getChildAt(0);

        // Attach layouts
        mParent.addView(mDialogLayout);

        mSideDialogAnimator = ObjectAnimator.ofFloat(mDialogLayout, "x", 0).setDuration(600);
        mSideDialogAnimator.setInterpolator(new AccelerateDecelerateInterpolator());

        mDialogLayout.setElevation(10);
        mDialogLayout.setTranslationZ(10);

        mDialogLayout.setVisibility(View.VISIBLE);

        // Off-screen until the first appear() call; the panel is narrower than this.
        mDialogLayout.setX(-mDialogLayout.getResources().getDimensionPixelOffset(R.dimen._280sdp));

        // Set up UI elements
        applyButtonStyles();
        if (mTitleText != null) setTitle(mTitleText);
        if (mStartButtonStringId != 0) setStartButtonListener(mStartButtonStringId, mStartButtonListener);
        if (mMiddleButtonStringId != 0) setMiddleButtonListener(mMiddleButtonStringId, mMiddleButtonListener);
        if (mEndButtonStringId != 0) setEndButtonListener(mEndButtonStringId, mEndButtonListener);
        updateButtonRow();
    }

    /** Destroy the layout, cleanup variables */
    private void deflateLayout() {
        if(mDialogLayout == null) {
            Log.w("SideDialogView", "Layout not inflated");
            return;
        }

        mSideDialogAnimator.removeAllUpdateListeners();
        mSideDialogAnimator.removeAllListeners();

        mParent.removeView(mDialogLayout);

        mDialogLayout = null;
        mScrollView = null;
        mSideDialogAnimator = null;
        mDialogContent = null;
        mTitleTextview = null;
        mTitleDivider = null;
        mButtonRow = null;
        mStartButton = null;
        mMiddleButton = null;
        mEndButton = null;
    }


    /**
     * Slide the layout into the visible screen area
     */
    @CallSuper
    public final void appear(boolean fromRight) {
        if (mDialogLayout == null) {
            inflateLayout();
            onInflate();
        }

        // To avoid UI sizing issue when the dialog is not fully inflated
        onAppear();
        ViewGroup parent = getParent();
        mScrollView.post(()->{
            if(mDialogLayout == null) return;
            if(mSideDialogAnimator == null) throw new RuntimeException("Unexpected side animator state when dialog is inflated");
            // Every control starts with the first property in view.
            mScrollView.scrollTo(0, 0);
            if (fromRight) {
                if (!mDisplaying || !isAtRight()) {
                    mSideDialogAnimator.setFloatValues(parent.getWidth(), parent.getWidth() - mDialogLayout.getWidth() - mMargin);
                    mSideDialogAnimator.start();
                    mDisplaying = true;
                }
            } else {
                if (!mDisplaying || isAtRight()) {
                    mSideDialogAnimator.setFloatValues(-mDialogLayout.getWidth(), mMargin);
                    mSideDialogAnimator.start();
                    mDisplaying = true;
                }
            }
        });
    }

    protected final boolean isAtRight() {
        if(mDialogLayout == null) throw new RuntimeException("attempted to check dialog position when deflated");
        return mDialogLayout.getX() > getParent().getWidth() / 2f;
    }

    /**
     * Slide out the layout
     * @param destroy Whether the layout should be destroyed after disappearing.
     *                Recommended to be true if the layout is not going to be used anymore
     */
    @CallSuper
    public final void disappear(boolean destroy) {
        if(mDialogLayout == null) {
            Log.w("SideDialogView", "Layout not inflated");
            return;
        }

        if (!mDisplaying) {
            if(destroy) {
                onDisappear();
                onDestroy();
                deflateLayout();
            }
            return;
        }

        mDisplaying = false;
        if (isAtRight())
            mSideDialogAnimator.setFloatValues(getParent().getWidth() - mDialogLayout.getWidth() - mMargin, getParent().getWidth());
        else
            mSideDialogAnimator.setFloatValues(mMargin, -mDialogLayout.getWidth());

        if(destroy) {
            onDisappear();
            onDestroy();
            mSideDialogAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    deflateLayout();
                }
            });
        }

        mSideDialogAnimator.start();
    }

    private ViewGroup getParent() {
        return (ViewGroup) mDialogLayout.getParent();
    }

    /** @return Whether the dialog is currently displaying */
    public final boolean isDisplaying(){
        return mDisplaying;
    }

    /**
     * Called when the dialog is inflated, ideal for setting up UI elements bindings
     */
    protected void onInflate() {}

    /**
     * Called after the dialog has appeared
     */
    protected void onAppear() {}

    /**
     * Called after the dialog has disappeared
     */
    protected void onDisappear() {}

    /**
     * Called before the dialog gets destroyed (removing views from parent)
     * Ideal for cleaning up resources
     */
    protected void onDestroy() {}


}
