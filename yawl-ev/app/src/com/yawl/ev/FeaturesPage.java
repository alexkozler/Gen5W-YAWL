package com.yawl.ev;

import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The EV switches, as the NEMESIS Manager's settings: a switch is a checkbox row, a choice opens its own page.
 *  YAWL Wireless's daemon keeps them; a change applies when a phone connects next. */
final class FeaturesPage extends Page {
	/** What the daemon said last, key -> {value, applies}; null when it did not answer. */
	private Map<String, String[]> said;
	/** Values sent and not answered yet, so a row shows its new state at once. */
	private final Map<String, String> sent = new HashMap<String, String>();

	FeaturesPage(MainActivity a) {
		super(a);
	}

	@Override
	String name() {
		return "Features";
	}

	@Override
	View make() {
		return list();
	}

	@Override
	void refresh() {
		Daemon.ask("settings ev", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				said = null;
				if (x.ok) {
					said = new LinkedHashMap<String, String[]>();
					Words.settings(x.lines, said);
				}
				show();
			}
		});
	}

	private void show() {
		List<Row> out = new ArrayList<Row>();
		String head = null;
		if (said != null) for (Map.Entry<String, String[]> e : said.entrySet()) {
			String key = e.getKey();
			String[] words = Words.setting(key);
			if (words == null) continue;
			String section = Words.section(key);
			if (!section.equals(head)) out.add(Row.head(head = section));
			String value = sent.containsKey(key) ? sent.get(key) : e.getValue()[0];
			out.add(row(key, words, value));
		}
		if (out.isEmpty()) {
			rows.show(out);
			empty.say(said == null ? "The YAWL Wireless service is not answering, so the switches cannot be read."
					: "YAWL Wireless has no EV switches: reinstall YAWL EV.");
			return;
		}
		out.add(Row.note("Units and the drive record change at once, the others when the phone connects next: with a phone connected "
				+ "the app offers to reconnect it. Preconditioning starts off."));
		rows.show(out);
	}

	private Row row(final String key, final String[] words, final String value) {
		Row r = Row.tall(words[0], words[1]);
		if (Words.box(words)) {
			final boolean on = value.equals("1");
			return r.box(on).tap(new Runnable() {
				public void run() {
					set(key, on ? "0" : "1");
				}
			});
		}
		return r.value(Words.label(words, value), 0).more(new Runnable() {
			public void run() {
				a.open(new ChoicePage(a, FeaturesPage.this, words, value, new ChoicePage.Pick() {
					public void at(String v) {
						set(key, v);
					}
				}));
			}
		});
	}

	private final Runnable reconnect = new Runnable() {
		public void run() {
			Daemon.ask("reconnect", new Daemon.Reply() {
				@Override
				public void on(Daemon.Answer x) {
					if (!x.ok) a.note("Could not reconnect: " + x.head, true, false);
				}
			});
		}
	};

	void set(final String key, String value) {
		sent.put(key, value);
		show();
		Daemon.ask("set " + key + " " + value, new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				sent.remove(key);
				if (!x.ok) a.note("Not saved: " + x.head, true, false);
				else if (x.head.equals("restart")) a.note("Saved. It takes effect after the head unit restarts.", false, true);
				else if (x.head.equals("replug")) a.note("Saved. It takes effect when the phone is plugged in again.", false, false);
				else if (x.head.equals("reconnect")) a.ask("Saved. It takes effect when the phone connects again.", "Reconnect now", reconnect);
				refresh();
			}
		});
	}
}
