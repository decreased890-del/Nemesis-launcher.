package com.kdt.mcgui;

import android.content.*;
import android.util.*;
import android.graphics.*;
import android.widget.EditText;

import git.artdeell.nemesis.R;

public class MineEditText extends androidx.appcompat.widget.AppCompatEditText {
	public MineEditText(Context ctx) {
		super(ctx);
		init(null);
	}

	public MineEditText(Context ctx, AttributeSet attrs) {
		super(ctx, attrs);
		init(attrs);
	}

	public void init(AttributeSet attrs) {
		// Respect an XML-provided background; only supply the default field otherwise.
		boolean hasBackground = attrs != null && attrs.getAttributeValue(
				"http://schemas.android.com/apk/res/android", "background") != null;
		if (!hasBackground) setBackgroundResource(R.drawable.bg_input_field);
		setTextColor(Color.parseColor("#24211D"));
		setHintTextColor(Color.parseColor("#9A938B"));
		setPadding(24, 12, 24, 12);
	}
}
