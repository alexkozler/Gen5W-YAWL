package com.yawl.wireless;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;

import java.util.ArrayList;
import java.util.List;

/** The connection timeline, newest last, under how much goes in the service log; and copying all the logs to USB. */
final class LogsPage extends Page {
	private static final String[] LEVEL = {"Service log detail",
		"What goes in NEMESIS's log for this package. The timeline below is always kept."};
	private ArrayAdapter<String> lines;
	private ListView log;
	private Wait wait;
	private Btn copy;
	private boolean copying;
	/** The level the daemon said, or null. */
	private String level;
	private String last = "";

	LogsPage(MainActivity a) {
		super(a);
	}

	@Override
	String name() {
		return "Logs";
	}

	@Override
	View make() {
		View v = LayoutInflater.from(a).inflate(R.layout.logs, null);
		rows(v);
		lines = new ArrayAdapter<String>(a, R.layout.log_line, new ArrayList<String>());
		log = (ListView) v.findViewById(R.id.log_lines);
		log.setAdapter(lines);
		wait = (Wait) v.findViewById(R.id.log_wait);
		log.setEmptyView(wait);
		return v;
	}

	@Override
	void tools(LinearLayout bar) {
		copy = Ui.tool(bar, "", new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				copy();
			}
		});
		showCopy(false);
		Ui.tool(bar, "Clear Log", new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				a.ask("Clear YAWL Wireless's and YAWL EV's logs (the timeline and the service logs)? This can't "
						+ "be undone. Android's own log is left as it is.", true, "Clear", new Runnable() {
					public void run() {
						clear();
					}
				});
			}
		});
	}

	private void clear() {
		Daemon.ask("clear", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				if (x.ok) a.note("Logs cleared.", false, false);
				else a.note("Not cleared: " + x.head, true, false);
				last = "";
				refresh();
			}
		});
	}

	/** On the button while it goes on; what came of it over the page. */
	private void showCopy(boolean done) {
		// The button keeps its width.
		if (copying) copy.setMinWidth(copy.getWidth());
		copy.usable(!copying);
		copy.setText(Glyph.text(a, done ? Glyph.CHECK : Glyph.USB, 22, copying ? "Copying…" : done ? "Copied" : "Copy to USB"));
	}

	private void copy() {
		copying = true;
		showCopy(false);
		Daemon.ask("export", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				copying = false;
				showCopy(x.ok);
				if (x.ok) {
					a.note("Copied to the USB stick, folder " + x.head + ". These logs hold phone names and "
							+ "Bluetooth addresses: share them only with people you trust.", false, false);
					copy.postDelayed(new Runnable() {
						public void run() {
							if (!copying) showCopy(false);
						}
					}, 4000);
				} else if (x.head.equals("no USB stick")) {
					a.note("No USB stick found. Put one in and try again.", true, false);
				} else {
					a.note("Not copied: " + x.head, true, false);
				}
			}
		});
	}

	@Override
	void refresh() {
		Daemon.ask("get log.level", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				level = x.ok ? x.head : null;
				showLevel();
			}
		});
		Daemon.ask("timeline 300", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				List<String> got = x.ok ? x.lines : new ArrayList<String>();
				String end = x.ok + (got.isEmpty() ? "" : got.get(got.size() - 1)) + got.size();
				if (end.equals(last)) return;
				// opens at the newest line and follows it, unless the reader has scrolled up
				boolean follow = last.length() == 0 || log.getLastVisiblePosition() >= lines.getCount() - 1;
				last = end;
				if (got.isEmpty()) wait.say(x.ok ? "Nothing in the timeline yet." : "The YAWL Wireless service is not answering. See Status.");
				lines.setNotifyOnChange(false);
				lines.clear();
				lines.addAll(got);
				lines.notifyDataSetChanged();
				if (follow) log.setSelection(got.size() - 1);
			}
		});
	}

	/** The level as a row like the Settings page's: no row until the daemon has said it. */
	private void showLevel() {
		List<Row> out = new ArrayList<Row>();
		if (level != null) {
			final String[] words = new String[2 + Words.LEVELS.length];
			System.arraycopy(LEVEL, 0, words, 0, 2);
			System.arraycopy(Words.LEVELS, 0, words, 2, Words.LEVELS.length);
			out.add(Row.tall(words[0], words[1]).value(Words.label(words, level), 0).more(new Runnable() {
				public void run() {
					a.open(new ChoicePage(a, LogsPage.this, words, level, new ChoicePage.Pick() {
						public void at(String value) {
							set(value);
						}
					}));
				}
			}));
		}
		rows.show(out);
	}

	private void set(final String value) {
		level = value;
		showLevel();
		Daemon.ask("set log.level " + value, new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				if (!x.ok) {
					a.note("Not saved: " + x.head, true, false);
					refresh();
				}
			}
		});
	}
}
