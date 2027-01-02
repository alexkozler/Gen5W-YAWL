package com.yawl.ev;

import android.view.View;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * What the phones' maps are told about the car: the owner's own values, with the car's or our preset's where there
 * is none; what the car sends by itself, as it is now; and what the drive record says.
 */
final class ExpertPage extends Page {
	private final Own own;
	private Now now = new Now(null);
	private Units units; // what this page shows values in
	private String off = ""; // why none of this is used, "" when it is
	private Object watch;
	private boolean asking, again;

	ExpertPage(MainActivity a) {
		super(a);
		own = new Own(a);
	}

	@Override
	String name() {
		return "Expert";
	}

	@Override
	View make() {
		return list();
	}

	@Override
	void tools(LinearLayout bar) {
		Ui.tool(bar, "Clear all", new View.OnClickListener() {
			public void onClick(View v) {
				if (own.count() == 0) {
					a.note("Nothing of yours is filled in.", false, false);
					return;
				}
				a.ask("Clear your " + own.count() + (own.count() == 1 ? " value" : " values") + "? The car's own values stay.", true, "Clear all", new Runnable() {
					public void run() {
						if (!own.clear()) a.note("Not cleared: this app could not write its file.", true, false);
						ask();
					}
				});
			}
		});
	}

	@Override
	void refresh() {
		if (units == null) units = a.car().units("car");
		ask();
		Daemon.ask("settings ev", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				off = has(x.lines, "ev.maps=0|") ? "Not used now: battery details for maps are switched off, on the Settings page.\n" : "";
				for (String l : x.lines) if (l.startsWith("ev.units=")) units = a.car().units(l.substring(9).split("\\|")[0]);
				show();
			}
		});
	}

	private static boolean has(List<String> lines, String start) {
		for (String l : lines) if (l.startsWith(start)) return true;
		return false;
	}

	// The car's values follow the car only while this page is on screen; closed, nothing listens or asks
	@Override
	void shown(boolean on) {
		if (on && watch == null) {
			watch = a.car().watch(CarData.SENT, new Runnable() {
				public void run() {
					if (watch != null) ask();
				}
			});
		} else if (!on && watch != null) {
			a.car().unwatch(watch);
			watch = null;
		}
	}

	/** One question at a time: the car's values can change several times a second. */
	private void ask() {
		again = asking;
		if (asking) return;
		asking = true;
		Now.ask(a, new Now.Reply() {
			@Override
			public void on(Now n) {
				asking = false;
				now = n;
				show();
				if (again) ask();
			}
		});
	}

	private void save(String key, String value) {
		if (!own.set(key, value)) a.note("Not saved: this app could not write its file.", true, false);
		show();
		ask(); // the record is worked out again with another weight or a new start
	}

	/** What goes without the owner: from the car, or our preset for a battery we know; NaN for nothing. */
	private double usual(String key) {
		int size = a.car().capacityWh();
		if (!key.equals("full_kwh")) return Preset.of(key, size);
		double full = now.number("full");
		return full > 0 ? full / 1000 : size > 0 ? size / 1000.0 : Double.NaN;
	}

	private void show() {
		if (rows == null) return;
		List<Row> out = new ArrayList<Row>();
		out.add(Row.note((a.car().electric() ? off : "Not used: this car is not a fully electric one (Status page), so the phones are told nothing.\n")
				+ "For Google Maps and Apple Maps alike, from the car's next reading on. Apple Maps has no place for the temperatures and the heat pump."));
		out.add(Row.head("Yours to change"));
		for (Spec s : Spec.ALL) out.add(row(s));
		out.add(Row.head("From the car now"));
		out.add(live("Outside temperature", "From the car's own sensor.", degrees("outside")));
		out.add(live("Battery temperature", "Its coldest part.", degrees("battery")));
		double climate = now.number("climate"), drain = now.number("drain");
		out.add(live("Climate", "On when it draws power. Known once the car is READY.", climate == 2 ? "On" : climate == 1 ? "Off" : null));
		out.add(live("Power draw", "Climate, electronics and battery heater over about two minutes. Known once the car is READY.", drain >= 0 ? units.say(drain / 1000, "kW") : null));
		out.add(Row.head("Drive record"));
		out.add(learned());
		out.add(record());
		rows.show(out);
	}

	private String degrees(String key) {
		double v = now.number(key);
		return v == v ? units.degrees(v) : null;
	}

	/** value: null while the car has not said. */
	private static Row live(String title, String note, String value) {
		return Row.tall(title, note).value(value == null ? "Not known" : value, value == null ? R.color.dim : 0);
	}

	private Row row(final Spec s) {
		double mine = own.number(s.key), usual = usual(s.key);
		boolean pump = s.key.equals(Spec.HEAT_PUMP);
		String value = mine == mine ? pump ? mine > 0 ? "Yes" : "No" : units.say(mine, s.unit)
				: usual == usual ? usual(s) : "Not set";
		return Row.tall(s.title, s.note).value(value, mine == mine ? R.color.accent : usual == usual ? 0 : R.color.dim).more(new Runnable() {
			public void run() {
				open(s);
			}
		});
	}

	/** "71.9 kWh, from the car" or "2100 kg, preset". */
	private String usual(Spec s) {
		return units.say(Math.round(usual(s.key) * 10) / 10.0, s.unit) + (s.key.equals("full_kwh") ? ", from the car" : ", preset");
	}

	private void open(final Spec s) {
		final double mine = own.number(s.key), usual = usual(s.key);
		if (s.key.equals(Spec.HEAT_PUMP)) {
			a.open(new ChoicePage(a, this, new String[] {s.title, s.note, "", "Not set", "1", "Yes", "0", "No"},
					mine == mine ? mine > 0 ? "1" : "0" : "", new ChoicePage.Pick() {
				public void at(String pick) {
					save(s.key, pick.length() == 0 ? null : pick);
				}
			}));
			return;
		}
		final Units u = units;
		double is = mine == mine ? mine : Math.round(usual * 10) / 10.0;
		NumberPage p = new NumberPage(a, this, s.title, s.note, u.name(s.unit), u.limit(s.min, s.unit, true), u.limit(s.max, s.unit, false),
				mine == mine || usual == usual ? u.text(is, s.unit) : "", "Save", new NumberPage.Done() {
			public void at(double d) {
				save(s.key, Own.exact(u.metric(d, s.unit)));
			}
		});
		if (mine == mine) p.also(usual == usual ? "Back to " + usual(s) : "Clear", new Runnable() {
			public void run() {
				save(s.key, null);
			}
		});
		a.open(p);
	}

	private Row learned() {
		final boolean on = !"0".equals(own.get(Own.LEARNED)); // as the hooks' Expert: on until switched off
		return Row.tall("Use what was learned from my drives", learnedWords(now, units)).box(on).tap(new Runnable() {
			public void run() {
				save(Own.LEARNED, on ? "0" : null);
			}
		});
	}

	/** What there is to use by now. */
	static String learnedWords(Now n, Units u) {
		List<String> has = new ArrayList<String>();
		if (n.number("resistance") == 1) has.add("how easily the car rolls");
		if (n.number("draws") > 0) has.add("what climate and electronics draw at each outside temperature");
		if (n.number("curve") > 0) has.add("the fast charging curve");
		StringBuilder b = new StringBuilder(has.isEmpty() ? "Nothing to use yet." : "Learned: ");
		for (int i = 0; i < has.size(); i++) b.append(i == 0 ? "" : i == has.size() - 1 ? " and " : ", ").append(has.get(i));
		if (!has.isEmpty()) b.append('.');
		double road = n.number("road");
		if (n.number("resistance") == 0) b.append(" How easily it rolls takes about ").append(u.distance(LEAST_KM)).append(" on faster roads at different speeds, ")
				.append(u.distance(road == road ? road : 0)).append(" so far.");
		return b.toString();
	}

	/** As the hooks' Learn has it. */
	static final int LEAST_KM = 50;

	private Row record() {
		String note = "Speed, height, energy and temperatures about once a minute while the car is READY, and while it charges with the screen on. Never places. "
				+ "Keeps roughly the last 100 hours. A switch is on the Settings page. Tap to start over.";
		double drives = now.number("drives"), charges = now.number("charges"), km = now.number("km");
		String value = !(drives > 0 || charges > 0) ? "None yet" : Own.text(drives) + (drives == 1 ? " drive, " : " drives, ") + units.distance(km)
				+ (charges > 0 ? ", " + Own.text(charges) + (charges == 1 ? " charge" : " charges") : "");
		return Row.tall("What was recorded", note).value(value, 0).tap(new Runnable() {
			public void run() {
				a.ask("Forget the drives recorded so far and start over?", true, "Start over", new Runnable() {
					public void run() {
						save(Own.FORGET, String.valueOf(System.currentTimeMillis() / 60000));
					}
				});
			}
		});
	}

	/** Our figures for the batteries we know, as the hooks' Expert has them. */
	static final class Preset {
		static final int MASS = 2100, CHARGE_KW = 235;

		static double of(String key, int sizeWh) {
			if (sizeWh < 72000 || sizeWh > 78000) return Double.NaN;
			return key.equals("mass") ? MASS : key.equals("charge_kw") ? CHARGE_KW : Double.NaN;
		}
	}
}
