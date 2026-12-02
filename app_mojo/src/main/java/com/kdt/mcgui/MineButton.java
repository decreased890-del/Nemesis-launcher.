package com.kdt.mcgui;

import android.content.*;
import android.graphics.*;
import android.util.*;

import androidx.core.content.res.ResourcesCompat;

import git.artdeell.mojo.R;

public class MineButton extends androidx.appcompat.widget.AppCompatButton {

	private boolean mPreserveBackground;

	public MineButton(Context ctx) {
		this(ctx, null);
	}

	public MineButton(Context ctx, AttributeSet attrs) {
		super(ctx, attrs);
		if (attrs != null) {
			android.content.res.TypedArray array = ctx.obtainStyledAttributes(attrs, R.styleable.MineButton);
			mPreserveBackground = array.getBoolean(R.styleable.MineButton_preserveBackground, false);
			array.recycle();
		}
		init();
	}

	public void init() {
		setTypeface(ResourcesCompat.getFont(getContext(), R.font.noto_sans_bold));
		if (!mPreserveBackground || getBackground() == null) {
			setBackground(ResourcesCompat.getDrawable(getResources(), R.drawable.mine_button_background, null));
		}
		setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimensionPixelSize(R.dimen._13ssp));
	}

}
