package com.yawl.wireless;

import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** A setting with one of several values, as the NEMESIS Manager's choice page: a tap saves it and goes back. */
final class ChoicePage extends Page {
	interface Pick {
		void at(String value);
	}

	/** {title, summary, value, label, value, label, ...} */
	private final String[] words;
	private final Pick pick;
	private String now;

	ChoicePage(MainActivity a, Page from, String[] words, String now, Pick pick) {
		super(a);
		parent = from;
		this.words = words;
		this.now = now;
		this.pick = pick;
	}

	@Override
	String name() {
		return words[0];
	}

	@Override
	View make() {
		View v = list();
		show();
		return v;
	}

	private void show() {
		List<Row> out = new ArrayList<Row>();
		if (words[1].length() > 0) out.add(Row.note(words[1]));
		for (int i = 2; i + 1 < words.length; i += 2) {
			final String value = words[i];
			Row r = new Row(Row.ROW, value, words[i + 1], "");
			r.radio = value.equals(now);
			out.add(r.tap(new Runnable() {
				public void run() {
					boolean same = value.equals(now);
					now = value;
					show();
					if (!same) pick.at(value);
					// Long enough to see the mark move
					view().postDelayed(new Runnable() {
						public void run() {
							a.back(ChoicePage.this);
						}
					}, 180);
				}
			}));
		}
		rows.show(out);
	}
}
