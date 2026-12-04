package com.kdt.mcgui;

import android.content.*;
import android.graphics.*;
import android.util.*;

import androidx.core.content.res.ResourcesCompat;

import git.artdeell.nemesis.R;

public class MineButton extends androidx.appcompat.widget.AppCompatButton {

	private boolean mPreserveBackground;
	private final boolean mHasXmlTextSize;
	private final boolean mHasXmlFont;

	public MineButton(Context ctx) {
		this(ctx, null);
	}

	public MineButton(Context ctx, AttributeSet attrs) {
		super(ctx, attrs);
		if (attrs != null) {
			android.content.res.TypedArray array = ctx.obtainStyledAttributes(attrs, R.styleable.MineButton);
			mPreserveBackground = array.getBoolean(R.styleable.MineButton_preserveBackground, false);
			array.recycle();
			String androidNs = "http://schemas.android.com/apk/res/android";
			mHasXmlTextSize = attrs.getAttributeValue(androidNs, "textSize") != null;
			mHasXmlFont = attrs.getAttributeValue(androidNs, "fontFamily") != null;
		} else {
			mHasXmlTextSize = false;
			mHasXmlFont = false;
		}
		init();
	}

	public void init() {
		// The XML (or the theme) may already provide the typeface: the launcher home screen
		// uses Inter Bold for its play pill, everything else falls back to the classic font.
		if (!mHasXmlFont) {
			Typeface classic = ResourcesCompat.getFont(getContext(), R.font.noto_sans_bold);
			Typeface current = getTypeface();
			if (current == null || current == Typeface.DEFAULT) {
				setTypeface(classic);
			} else {
				// The theme already switched the UI to Inter: use its bold weight for buttons.
				Typeface interBold = ResourcesCompat.getFont(getContext(), R.font.inter_bold);
				setTypeface(interBold != null ? interBold : classic);
			}
		}
		if (!mPreserveBackground || getBackground() == null) {
			setBackground(ResourcesCompat.getDrawable(getResources(), R.drawable.mine_button_background, null));
		}
		if (!mHasXmlTextSize) {
			setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimensionPixelSize(R.dimen._13ssp));
		}
	}

}
