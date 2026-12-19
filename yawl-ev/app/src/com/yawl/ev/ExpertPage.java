package com.yawl.ev;

import android.view.View;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What Google Maps is told about the car beyond what the car says: empty until the owner fills it in.
 * A value the car or our preset gives stands there, and can be replaced, left out or put back.
 */
final class ExpertPage extends Page {
	final Own own;
	private Learn learn = new Learn();
	private CarData car;
	Units units; // what the pages here show values in
	private String off = ""; // why none of this is used, "" when it is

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
				a.ask("Clear your " + own.count() + (own.count() == 1 ? " value" : " values") + "? The car's own values stay.", "Clear all", new Runnable() {
					public void run() {
						if (!own.clear()) a.note("Not cleared: this app could not write its file.", true, false);
						show();
					}
				});
			}
		});
	}

	@Override
	void refresh() {
		if (car == null) car = new CarData(a);
		if (units == null) units = car.units("car");
		show();
		// the record can be a few hundred kB: read off the page's thread, with the settings
		Daemon.ask("settings ev", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				off = has(x.lines, "ev.aa=0|") || has(x.lines, "ev.aa.model=0|")
						? "Not used now: the car or its battery model is switched off for Android Auto, on the Features page."
						: CarData.aa() ? "" : "Not used now: the Android Auto library change is not in (Status page).";
				for (String l : x.lines) if (l.startsWith("ev.units=")) units = car.units(l.substring(9).split("\\|")[0]);
				learnNow();
			}
		});
	}

	private static boolean has(List<String> lines, String start) {
		for (String l : lines) if (l.startsWith(start)) return true;
		return false;
	}

	private void learnNow() {
		final double mass = number("mass");
		final long forget = own.get(Own.FORGET) == null ? 0 : Long.parseLong(own.get(Own.FORGET));
		new Thread() {
			@Override
			public void run() {
				final Learn l = Learn.read(Learn.DIR, mass == mass ? mass : Preset.MASS, forget);
				a.runOnUiThread(new Runnable() {
					public void run() {
						learn = l;
						show();
					}
				});
			}
		}.start();
	}

	/** The owner's number, else the car's or the preset's, else NaN. */
	private double number(String key) {
		String v = own.get(key);
		return v == null || v.equals(Own.OFF) ? usual(key) : Double.parseDouble(v);
	}

	/** What goes without the owner: from the car, or our preset for a battery we know; NaN for nothing. */
	private double usual(String key) {
		int size = car.capacityWh();
		if (key.equals("full_kwh")) {
			double u = Learn.usable(Learn.DIR);
			return u > 0 ? Math.round(u * 10) / 10.0 : size > 0 ? size / 1000.0 : Double.NaN;
		}
		return Preset.of(key, size);
	}

	/** What the drives say of a number, NaN for nothing yet. */
	private double learnedNumber(String key) {
		return key.equals("road_a") ? learn.a : key.equals("road_c") ? learn.c : key.equals("charge_kw") ? learn.peak : Double.NaN;
	}

	List<double[]> learned(String key) {
		return key.equals("drain_by_temp") ? learn.draw : key.equals("curve") ? learn.curve : Collections.<double[]>emptyList();
	}

	void save(String key, String value) {
		if (!own.set(key, value)) a.note("Not saved: this app could not write its file.", true, false);
		if (key.equals("mass")) learnNow();
		show();
	}

	private void show() {
		if (rows == null) return;
		List<Row> out = new ArrayList<Row>();
		out.add(Row.note((off.length() > 0 ? off + "\n" : "") + "For Google Maps over Android Auto; CarPlay takes none of these. Leave empty what you do not "
				+ "know: one wrong number can do more harm than a missing one. A change is used at once, with the car's next reading."));
		String head = "";
		for (Spec s : Spec.ALL) {
			if (!s.section.equals(head)) out.add(Row.head(head = s.section));
			out.add(row(s));
		}
		out.add(Row.head("Drive record"));
		out.add(record());
		rows.show(out);
	}

	private Row row(final Spec s) {
		String v = own.get(s.key), value;
		int color = 0;
		boolean learnable = s.kind == Spec.TABLE ? !learned(s.key).isEmpty() : learnedNumber(s.key) > 0;
		double usual = s.kind == Spec.NUMBER ? usual(s.key) : Double.NaN;
		if (Own.OFF.equals(v)) value = "Not sent";
		else if (v != null) {
			color = R.color.accent;
			int n = s.kind == Spec.TABLE ? Own.points(v).size() : 0;
			value = s.kind == Spec.TABLE ? n + (n == 1 ? " point" : " points") : s.kind == Spec.YES_NO ? v.equals("1") ? "Yes" : "No" : units.say(Double.parseDouble(v), s.unit);
		} else if (s.kind == Spec.LIVE) value = "From the car";
		else if (usual == usual) value = units.say(usual, s.unit) + (s.key.equals("full_kwh") ? ", from the car" : ", preset");
		else {
			value = learnable ? "Empty, learned value ready" : "Empty";
			color = R.color.dim;
		}
		return Row.tall(s.title, units.words(s.note)).value(value, color).more(new Runnable() {
			public void run() {
				open(s);
			}
		});
	}

	private void open(final Spec s) {
		String v = own.get(s.key);
		if (s.kind == Spec.TABLE) {
			a.open(new PointsPage(a, this, s));
			return;
		}
		if (s.kind != Spec.NUMBER) {
			String[] words = s.kind == Spec.LIVE ? new String[] {s.title, s.note, "", "Send the car's value", Own.OFF, "Do not send"}
					: new String[] {s.title, s.note, "", "Empty", "1", "Yes", "0", "No"};
			a.open(new ChoicePage(a, this, words, v == null ? "" : v, new ChoicePage.Pick() {
				public void at(String pick) {
					save(s.key, pick.length() == 0 ? null : pick);
				}
			}));
			return;
		}
		double usual = usual(s.key), learned = learnedNumber(s.key);
		double is = v != null && !v.equals(Own.OFF) ? Double.parseDouble(v) : usual;
		final Units u = units;
		NumberPage p = new NumberPage(a, this, s.title, u.words(s.note), u.name(s.unit), u.limit(s.min, s.unit, true), u.limit(s.max, s.unit, false),
				is == is ? u.text(is, s.unit) : "", "Save", new NumberPage.Done() {
			public void at(double d) {
				save(s.key, Own.exact(u.metric(d, s.unit)));
			}
		});
		if (learned > 0) p.also("Use learned: " + u.say(learned, s.unit), put(s, Own.exact(learned)));
		if (v != null) p.also(usual == usual ? (s.key.equals("full_kwh") ? "Back to the car's value" : "Back to the preset") : "Clear", put(s, null));
		// the energy when full cannot be left out: Maps drops a model without it
		if (usual == usual && !s.key.equals("full_kwh") && !Own.OFF.equals(v)) p.also("Do not send", put(s, Own.OFF));
		a.open(p);
	}

	private Runnable put(final Spec s, final String value) {
		return new Runnable() {
			public void run() {
				save(s.key, value);
			}
		};
	}

	private Row record() {
		String note = "Speed, height, energy and temperatures about once a minute while the car is READY, and while it charges with the screen on. Never places. "
				+ "Keeps roughly the last 100 hours. A switch is on the Features page. Tap to start over.";
		String value = !learn.readable ? "None yet" : learn.drives + (learn.drives == 1 ? " drive, " : " drives, ") + units.distance(learn.km)
				+ (learn.charges == 0 ? "" : ", " + learn.charges + (learn.charges == 1 ? " charge" : " charges"));
		return Row.tall("What was recorded", note).value(value, 0).tap(new Runnable() {
			public void run() {
				a.ask("Forget the drives recorded so far and start over?", "Start over", new Runnable() {
					public void run() {
						save(Own.FORGET, String.valueOf(System.currentTimeMillis() / 60000));
						learnNow();
					}
				});
			}
		});
	}

	/** Our figures for the batteries we know, as the hooks' Model has them. */
	static final class Preset {
		static final int MASS = 2100, MOTOR_KW = 168, CHARGE_KW = 235;

		static double of(String key, int sizeWh) {
			if (sizeWh < 72000 || sizeWh > 78000) return Double.NaN;
			return key.equals("mass") ? MASS : key.equals("motor_kw") ? MOTOR_KW : key.equals("charge_kw") ? CHARGE_KW : Double.NaN;
		}
	}
}
