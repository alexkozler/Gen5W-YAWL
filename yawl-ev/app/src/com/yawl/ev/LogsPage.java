package com.yawl.ev;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;

import java.util.ArrayList;
import java.util.List;

/** YAWL EV's lines from YAWL Wireless's timeline, newest last, and copying all the logs to USB. */
final class LogsPage extends Page {
	private ArrayAdapter<String> lines;
	private ListView log;
	private Wait wait;
	private Btn copy;
	private boolean copying;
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
		v.findViewById(R.id.list).setVisibility(View.GONE);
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
					a.note("Copied to the USB stick, folder " + x.head + ", with YAWL Wireless's logs. They hold "
							+ "phone names and Bluetooth addresses: share them only with people you trust.", false, false);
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
		Daemon.ask("timeline 300 ev", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				List<String> got = new ArrayList<String>();
				if (x.ok) for (String l : x.lines) if (Words.ev(l)) got.add(l);
				String end = x.ok + (got.isEmpty() ? "" : got.get(got.size() - 1)) + got.size();
				if (end.equals(last)) return;
				// opens at the newest line and follows it, unless the reader has scrolled up
				boolean follow = last.length() == 0 || log.getLastVisiblePosition() >= lines.getCount() - 1;
				last = end;
				if (got.isEmpty()) wait.say(x.ok ? "Nothing from YAWL EV yet: its lines come when the car is ready or a phone connects."
						: "The YAWL Wireless service is not answering.");
				lines.setNotifyOnChange(false);
				lines.clear();
				lines.addAll(got);
				lines.notifyDataSetChanged();
				if (follow) log.setSelection(got.size() - 1);
			}
		});
	}
}
