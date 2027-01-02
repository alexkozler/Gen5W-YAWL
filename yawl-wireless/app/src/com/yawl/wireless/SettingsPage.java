package com.yawl.wireless;

import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The settings, as the NEMESIS Manager's: a switch is a checkbox row, a choice opens its own page. */
final class SettingsPage extends Page {
	/** What the daemon said last, key -> {value, applies}; null when it did not answer. */
	private Map<String, String[]> said;
	/** Values sent and not answered yet, so a row shows its new state at once. */
	private final Map<String, String> sent = new HashMap<String, String>();
	/** What the phone that is here runs with: the service's status. */
	private final Map<String, String> phone = new HashMap<String, String>();

	SettingsPage(MainActivity a) {
		super(a);
	}

	@Override
	String name() {
		return "Settings";
	}

	@Override
	View make() {
		return list();
	}

	@Override
	void refresh() {
		Daemon.ask("settings", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				said = null;
				if (x.ok) {
					said = new LinkedHashMap<String, String[]>();
					Words.settings(x.lines, said);
				}
				Daemon.ask("status", new Daemon.Reply() {
					@Override
					public void on(Daemon.Answer x) {
						phone.clear();
						if (x.ok) Words.pairs(x.lines, phone);
						show();
					}
				});
			}
		});
	}

	private void show() {
		List<Row> out = new ArrayList<Row>();
		if (said == null) {
			rows.show(out);
			empty.say("The YAWL Wireless service is not answering, so the settings cannot be read. See Status.");
			return;
		}
		String head = null;
		for (Map.Entry<String, String[]> e : said.entrySet()) {
			String key = e.getKey();
			String[] words = Words.setting(key);
			String under = Words.under(key);
			if (words == null || under != null && !now(under).equals("1")) continue;
			String section = Words.section(key), not = key.equals("aa.h265") ? Words.noH265(phone) : null;
			if (!section.equals(head)) out.add(Row.head(head = section));
			out.add(not == null ? row(key, words, now(key)) : Row.tall(words[0], not).off());
		}
		out.add(Row.note("Nothing here needs a restart. Some changes wait until the phone connects next."));
		rows.show(out);
	}

	/** The value a row shows. */
	private String now(String key) {
		return sent.containsKey(key) ? sent.get(key) : said.containsKey(key) ? said.get(key)[0] : "";
	}

	private Row row(final String key, final String[] words, final String value) {
		Row r = Row.tall(words[0], words[1]);
		if (key.equals("aa.sync.ms")) {
			return r.value(Words.shift(value), 0).more(new Runnable() {
				public void run() {
					a.open(new AdjustPage(a, SettingsPage.this));
				}
			});
		}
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
				a.open(new ChoicePage(a, SettingsPage.this, words, value, new ChoicePage.Pick() {
					public void at(String v) {
						set(key, v);
					}
				}));
			}
		});
	}

	void set(final String key, String value) {
		sent.put(key, value);
		show();
		Daemon.ask("set " + key + " " + value, new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				sent.remove(key);
				if (!x.ok) a.note("Not saved: " + x.head, true, false);
				else if (x.head.equals("restart")) a.note("Saved. It takes effect after the head unit restarts.", false, true);
				else if (x.head.equals("reconnect")) a.ask("Saved. It takes effect when the phone connects again.", false, "Reconnect now", a.reconnect);
				refresh();
			}
		});
	}
}
