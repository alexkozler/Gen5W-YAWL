package com.yawl.ev;

import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The EV switches, as the NEMESIS Manager's settings: a switch is a checkbox row, a choice opens its own page.
 *  YAWL Wireless's daemon keeps them; a change applies when a phone connects next. */
final class SettingsPage extends Page {
	/** What the daemon said last, key -> {value, applies}; null when it did not answer. */
	private Map<String, String[]> said;
	/** Values sent and not answered yet, so a row shows its new state at once. */
	private final Map<String, String> sent = new HashMap<String, String>();
	private Now now = new Now(null);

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
		Now.ask(a, new Now.Reply() {
			@Override
			public void on(Now n) {
				now = n;
				if (said != null) show();
			}
		});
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

	/** A setting's words, with what the car has now where it goes by the car. */
	private String[] words(String key) {
		String[] w = Words.setting(key);
		if (w == null) return null;
		if (key.equals("ev.units")) Words.now(w, "car", a.car().units("car").words());
		else if (key.equals("ev.plugs")) Words.now(w, "auto", now.text("plugs"));
		else if (key.equals("ev.precondition")) {
			int is = a.car().read(CarData.CONDITIONING);
			if (is >= 0 && is < 255) w[1] += is == 1 || is == 2 ? " The car's setting is on now." : " The car's setting is off now.";
		}
		return w;
	}

	private void show() {
		Map<String, List<Row>> sections = new LinkedHashMap<String, List<Row>>();
		if (said != null) for (Map.Entry<String, String[]> e : said.entrySet()) {
			String key = e.getKey();
			String[] words = words(key);
			if (words == null) continue;
			String section = Words.section(key);
			if (!sections.containsKey(section)) sections.put(section, new ArrayList<Row>());
			sections.get(section).add(row(key, words, sent.containsKey(key) ? sent.get(key) : e.getValue()[0]));
		}
		List<Row> out = new ArrayList<Row>();
		for (Map.Entry<String, List<Row>> s : sections.entrySet()) {
			out.add(Row.head(s.getKey()));
			out.addAll(s.getValue());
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
				a.open(new ChoicePage(a, SettingsPage.this, words, value, new ChoicePage.Pick() {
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
