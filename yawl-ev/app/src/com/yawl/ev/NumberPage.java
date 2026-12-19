package com.yawl.ev;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** One number, typed on keys of its own: the unit's keyboard would cover half the page. */
final class NumberPage extends Page {
	interface Done {
		/** The number, within the limits. */
		void at(double v);
	}

	private static final String BACK = "back";
	private static final String[] KEYS = {"7", "8", "9", "4", "5", "6", "1", "2", "3", "-", "0", ".", BACK};

	private final String title, note, unit, save;
	private final double min, max;
	private final Done done;
	private final List<Object[]> more = new ArrayList<Object[]>();
	private String text;
	/** The first key replaces what stands there, as a tapped field would. */
	private boolean fresh = true;
	private TextView value;
	private Btn ok;

	/** was: what stands there at first, "" for nothing. save: the button that takes the number. */
	NumberPage(MainActivity a, Page from, String title, String note, String unit, double min, double max, String was, String save, Done done) {
		super(a);
		parent = from;
		this.title = title;
		this.note = note;
		this.unit = unit;
		this.min = min;
		this.max = max;
		this.save = save;
		this.done = done;
		text = was;
	}

	/** Another button under Save. It runs r and goes back. */
	NumberPage also(String button, Runnable r) {
		more.add(new Object[] {button, r});
		return this;
	}

	@Override
	String name() {
		return title;
	}

	@Override
	View make() {
		View v = LayoutInflater.from(a).inflate(R.layout.number, null);
		((TextView) v.findViewById(R.id.number_note)).setText(note);
		((TextView) v.findViewById(R.id.number_range)).setText("From " + Own.show(min) + " to " + Own.show(max) + (unit.length() > 0 ? " " + unit : ""));
		value = (TextView) v.findViewById(R.id.number_value);
		LinearLayout left = (LinearLayout) v.findViewById(R.id.number_left);
		ok = button(left, save, new Runnable() {
			public void run() {
				Double d = typed();
				if (d == null) return;
				a.back(NumberPage.this);
				done.at(d);
			}
		}).look(Btn.MAIN);
		for (final Object[] m : more) {
			button(left, (String) m[0], new Runnable() {
				public void run() {
					a.back(NumberPage.this);
					((Runnable) m[1]).run();
				}
			});
		}
		LinearLayout keys = (LinearLayout) v.findViewById(R.id.number_keys), row = null;
		for (int i = 0; i < KEYS.length; i++) {
			if (i % 3 == 0) {
				row = new LinearLayout(a);
				keys.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 66)));
			}
			key(row, KEYS[i]);
		}
		show();
		return v;
	}

	private Btn button(LinearLayout to, String text, final Runnable r) {
		Btn b = Ui.tool(to, text, new View.OnClickListener() {
			public void onClick(View v) {
				r.run();
			}
		});
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 50));
		lp.topMargin = Ui.dp(a, to.getChildCount() == 4 ? 16 : 8);
		b.setLayoutParams(lp);
		return b;
	}

	private void key(LinearLayout row, final String k) {
		Btn b = Ui.tool(row, k.equals(BACK) ? "Delete" : k.equals("-") ? "−" : k, new View.OnClickListener() {
			public void onClick(View v) {
				press(k);
			}
		});
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 60), 1);
		int gap = Ui.dp(a, 3);
		lp.setMargins(gap, gap, gap, gap);
		b.setLayoutParams(lp);
		b.setPadding(0, 0, 0, 0);
		b.setTextSize(k.equals(BACK) ? 19 : 26);
		if (k.equals("-") && min >= 0) b.setVisibility(View.INVISIBLE);
	}

	private void press(String k) {
		text = type(fresh && !k.equals(BACK) ? "" : text, k);
		fresh = false;
		show();
	}

	/** What stands there after a key. */
	static String type(String t, String k) {
		if (k.equals(BACK)) return t.length() == 0 ? t : t.substring(0, t.length() - 1);
		if (k.equals("-")) return t.startsWith("-") ? t.substring(1) : "-" + t;
		if (k.equals(".")) return t.contains(".") ? t : (t.length() == 0 || t.equals("-") ? t + "0" : t) + ".";
		return t.length() >= 8 ? t : t + k;
	}

	private Double typed() {
		try {
			double d = Double.parseDouble(text);
			return d >= min && d <= max ? d : null;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private void show() {
		value.setText(SmallSpan.after(a, text.length() == 0 ? "–" : text.replace('-', '−'), unit, 22));
		value.setTextColor(a.getResources().getColor(text.length() == 0 ? R.color.dim : R.color.ink));
		ok.usable(typed() != null);
	}
}
