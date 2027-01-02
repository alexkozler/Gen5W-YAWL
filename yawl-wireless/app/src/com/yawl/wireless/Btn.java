package com.yawl.wireless;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.TextView;

/** A button (style Btn). Its text may hold an icon (Glyph.text), which takes the text's colour. */
public class Btn extends TextView {
	/** The colour of the words: an ordinary button, what the page is for, what cannot be undone. */
	static final int PLAIN = 0, MAIN = 1, RISK = 2;

	public Btn(Context c, AttributeSet a) {
		super(c, a);
		setBackgroundDrawable(Look.button(c));
	}

	Btn look(int look) {
		setTextColor(getResources().getColor(look == MAIN ? R.color.accent : look == RISK ? R.color.risk : R.color.ink));
		return this;
	}

	/** Off: shown faint. It still takes the tap, so that does not reach the row under it. */
	void usable(boolean v) {
		setEnabled(v);
		setAlpha(v ? 1f : 0.4f);
	}
}
