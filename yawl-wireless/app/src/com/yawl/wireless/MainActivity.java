package com.yawl.wireless;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The app's one window, laid out as a NEMESIS Manager page: title bar, sections on the left, the page. */
public final class MainActivity extends Activity {
	private Page[] pages;
	/** On screen: one of pages, or a page opened from one. */
	private Page current;
	private LinearLayout rail, tools;
	private TextView title;
	private Btn back;
	private FrameLayout body;
	/** The note on screen, or null, and how it stands. */
	private CharSequence noted;
	private boolean notedBad, notedRestart;
	/** What the bar's button does while the bar asks (ask); null: it restarts the head unit. */
	private Runnable asked;
	/** Closed by the driver, and not off the screen yet. */
	private boolean left;

	/** The daemon's STATE: sent when something changed, so the page redraws then and only then. */
	private final BroadcastReceiver state = new BroadcastReceiver() {
		@Override
		public void onReceive(Context c, Intent i) {
			if (current instanceof StatusPage || current instanceof LogsPage) current.refresh();
		}
	};

	@Override
	protected void onCreate(Bundle saved) {
		super.onCreate(saved);
		setContentView(R.layout.page);
		pages = new Page[] {new StatusPage(this), new SettingsPage(this), new LogsPage(this), new AboutPage(this)};
		bindBar();
		bindRail();
		bindNote();
		show(pages[saved != null ? saved.getInt("page", 0) : 0]);
		if (saved != null && saved.getCharSequence("note") != null)
			note(saved.getCharSequence("note"), saved.getBoolean("note_bad"), saved.getBoolean("note_restart"));
	}

	@Override
	protected void onSaveInstanceState(Bundle out) {
		super.onSaveInstanceState(out);
		if (left) return;
		for (int i = 0; i < pages.length; i++) if (pages[i] == section(current)) out.putInt("page", i);
		out.putCharSequence("note", noted);
		out.putBoolean("note_bad", notedBad);
		out.putBoolean("note_restart", notedRestart);
	}

	@Override
	protected void onResume() {
		super.onResume();
		left = false;
		// a sticky STATE comes straight back and redraws; without one (no daemon yet) read once here
		if (registerReceiver(state, new IntentFilter(Proto.STATE)) == null) current.refresh();
	}

	@Override
	protected void onPause() {
		super.onPause();
		unregisterReceiver(state);
	}

	@Override
	protected void onStop() {
		super.onStop();
		if (!left) return;
		left = false;
		note(null, false, false);
		if (current != pages[0]) show(pages[0]);
	}

	@Override
	public void onBackPressed() {
		if (current.parent != null) show(current.parent);
		else leave();
	}

	/** Closes the app but keeps it in memory, so that the next opening finds everything made. It opens with the first section, as a new one does. */
	private void leave() {
		left = moveTaskToBack(true);
		if (!left) finish();
	}

	private void bindBar() {
		TextView brand = (TextView) findViewById(R.id.brand);
		brand.setText("YAWL Wireless");
		BitmapDrawable icon = (BitmapDrawable) getResources().getDrawable(R.drawable.ic_launcher);
		icon.setMipMap(true); // drawn at about a third of its size: smooth edges
		int side = getResources().getDimensionPixelSize(R.dimen.brand_icon);
		icon.setBounds(0, 0, side, side);
		brand.setCompoundDrawables(icon, null, null, null);
		brand.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				go(pages[0]);
			}
		});
		back = (Btn) findViewById(R.id.btn_back);
		back.setText(Glyph.text(this, Glyph.BACK, 26, ""));
		back.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				onBackPressed();
			}
		});
		title = (TextView) findViewById(R.id.title_bar_text);
		tools = (LinearLayout) findViewById(R.id.title_bar_tools);
		body = (FrameLayout) findViewById(R.id.page_body);
		ImageView close = (ImageView) findViewById(R.id.btn_close);
		Ui.closeButton(close, 46, false);
		close.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				leave();
			}
		});
	}

	private void bindRail() {
		rail = (LinearLayout) findViewById(R.id.rail);
		for (final Page p : pages) {
			View v = LayoutInflater.from(this).inflate(R.layout.rail_item, rail, false);
			((TextView) v.findViewById(R.id.rail_name)).setText(p.name());
			v.setBackgroundDrawable(new Look.Glow(this, 0));
			v.setOnClickListener(new View.OnClickListener() {
				public void onClick(View b) {
					go(p);
				}
			});
			rail.addView(v);
		}
	}

	private void bindNote() {
		findViewById(R.id.note).setBackgroundDrawable(new Look.Glow(this, R.color.line));
		ImageView close = (ImageView) findViewById(R.id.note_close);
		Ui.closeButton(close, 34, true);
		close.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				note(null, false, false);
			}
		});
		findViewById(R.id.note_restart).setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				Runnable yes = asked;
				if (yes != null) {
					note(null, false, false);
					yes.run();
					return;
				}
				Daemon.ask("reboot", new Daemon.Reply() {
					@Override
					public void on(Daemon.Answer x) {
						if (!x.ok) note("Could not restart: " + x.head, true, false);
					}
				});
			}
		});
	}

	/** A message over the page, until closed or another section is chosen; null takes it away. bad: something is wrong, so it
	 *  stands on the warning's ground. restart: with Restart now. */
	void note(CharSequence text, boolean bad, boolean restart) {
		noted = text;
		notedBad = bad;
		notedRestart = restart;
		asked = null;
		((TextView) findViewById(R.id.note_restart)).setText("Restart now");
		View bar = findViewById(R.id.note);
		((Look.Glow) bar.getBackground()).ground(bad ? R.color.warn_ground : R.color.info_ground);
		((TextView) findViewById(R.id.note_text)).setText(text);
		findViewById(R.id.note_restart).setVisibility(restart ? View.VISIBLE : View.GONE);
		bar.setVisibility(text == null ? View.GONE : View.VISIBLE);
	}

	/** A question over the page with one button, which runs yes; closing the bar is no. bad: yes cannot be undone. Not kept after a
	 *  rotation. */
	void ask(CharSequence text, boolean bad, String button, Runnable yes) {
		note(text, bad, true);
		noted = null;
		asked = yes;
		((TextView) findViewById(R.id.note_restart)).setText(button);
	}

	/** Ends the phone's session, which then starts anew; toCable: over the cable instead of Wi-Fi. */
	final Runnable reconnect = asks("reconnect", "Could not reconnect: "), toCable = asks("to-cable", "Could not switch to the cable: ");

	private Runnable asks(final String what, final String failed) {
		return new Runnable() {
			@Override
			public void run() {
				Daemon.ask(what, new Daemon.Reply() {
					@Override
					public void on(Daemon.Answer x) {
						if (!x.ok) note(failed + x.head, true, false);
					}
				});
			}
		};
	}

	private static Page section(Page p) {
		return p.parent != null ? p.parent : p;
	}

	/** A page opened from the one on screen, with Back to it. */
	void open(Page p) {
		show(p);
	}

	/** From p to the page it was opened from, if p is still on screen. */
	void back(Page p) {
		if (current == p && p.parent != null) show(p.parent);
	}

	/** A section was tapped: it lights up at once, and its page, which takes longer to make, comes behind that frame. */
	private void go(final Page p) {
		light(p);
		rail.post(new Runnable() {
			public void run() {
				show(p);
			}
		});
	}

	private void light(Page p) {
		for (int i = 0; i < pages.length; i++) {
			View v = rail.getChildAt(i);
			boolean on = pages[i] == section(p);
			((Look.Glow) v.getBackground()).on(on);
			((TextView) v.findViewById(R.id.rail_name)).setTextColor(getResources().getColor(on ? R.color.ink : R.color.sub));
		}
	}

	private void show(Page p) {
		// A note stays while its section does: a choice saved on its own page is answered on the section's.
		if (current != null && section(current) != section(p)) note(null, false, false);
		current = p;
		light(p);
		boolean sub = p.parent != null;
		back.setVisibility(sub ? View.VISIBLE : View.GONE);
		title.setText(p.name());
		tools.removeAllViews();
		View bar = p.bar();
		boolean has = bar != null;
		if (has) tools.addView(bar);
		LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) title.getLayoutParams();
		lp.leftMargin = sub ? Ui.dp(this, 12) : getResources().getDimensionPixelSize(R.dimen.page_pad);
		// Nothing beside it: a long name gets the whole bar, and ends in "…" before close.
		lp.width = has ? ViewGroup.LayoutParams.WRAP_CONTENT : 0;
		lp.weight = has ? 0 : 1;
		title.setLayoutParams(lp);
		tools.setVisibility(has ? View.VISIBLE : View.GONE);
		body.removeAllViews();
		View v = p.view();
		if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
		body.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		// rows changed while it was off screen (a choice saved on its own page): Android's list missed them
		if (p.rows != null) p.rows.notifyDataSetChanged();
		p.refresh();
	}
}
