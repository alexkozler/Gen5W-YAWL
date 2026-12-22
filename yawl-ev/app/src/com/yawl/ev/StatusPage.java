package com.yawl.ev;

import android.view.View;
import android.widget.LinearLayout;

import com.yawl.wireless.Proto;

import java.util.ArrayList;
import java.util.List;

/** The EV data the car gives, read the way the hooks read it, and whether the pieces are in place. */
final class StatusPage extends Page {
	private Now now = new Now(null);
	private Daemon.Answer said; // the last answer: a car change redraws with it, without asking again
	private Object watch;
	private String units = "car"; // the Units choice, read with each refresh

	StatusPage(MainActivity a) {
		super(a);
	}

	@Override
	String name() {
		return "Status";
	}

	@Override
	View make() {
		return list();
	}

	@Override
	void tools(LinearLayout bar) {
		Ui.tool(bar, Glyph.text(a, Glyph.REFRESH, 22, "Read again"), new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				refresh();
			}
		});
	}

	@Override
	void refresh() {
		Now.ask(a, new Now.Reply() {
			@Override
			public void on(Now n) {
				now = n;
				if (said != null) show(rows(said));
			}
		});
		Daemon.ask("status", new Daemon.Reply() {
			@Override
			public void on(final Daemon.Answer x) {
				Daemon.ask("settings ev", new Daemon.Reply() {
					@Override
					public void on(Daemon.Answer s) {
						for (String l : s.lines) if (l.startsWith("ev.units=")) units = l.substring(9).split("\\|")[0];
						said = x;
						show(rows(x));
					}
				});
			}
		});
	}

	// The car's values follow the car only while this page is on screen; closed, nothing listens
	@Override
	void shown(boolean on) {
		if (on && watch == null) {
			watch = a.car().watch(CarData.SHOWN, new Runnable() {
				public void run() {
					if (said != null && watch != null) show(rows(said));
				}
			});
		} else if (!on && watch != null) {
			a.car().unwatch(watch);
			watch = null;
		}
	}

	/** {title, summary, value, tone} rows. */
	private List<String[]> rows(Daemon.Answer x) {
		CarData car = a.car();
		List<String[]> r = new ArrayList<String[]>();
		r.add(new String[] {"YAWL Wireless", "YAWL EV works through it.", x.ok ? "Answering" : "Not answering",
			x.ok ? "good" : "risk"});
		if (x.ok) {
			// the version of the points in the factory apps where YAWL Wireless calls YAWL EV
			String has = "";
			for (String l : x.lines) if (l.startsWith("hook-points=")) has = l.substring(12);
			boolean match = has.equals(String.valueOf(Proto.ADDON_API));
			r.add(new String[] {"YAWL Wireless's hook points", "YAWL EV is built for version " + Proto.ADDON_API
					+ ". Different versions leave YAWL EV off.", match ? "Match" : has.length() == 0 ? "Too old"
					: "Version " + has, match ? "good" : "risk"});
		}
		if (!car.present()) {
			r.add(new String[] {"Car data", "This unit has no factory HEV service.", "None", "risk"});
		} else {
			boolean ev = car.electric();
			int m = car.model();
			r.add(new String[] {"Electric car", (m == 1 ? "The unit's software marks it as an EV"
					: m == 0 ? "The unit's software marks it as a hybrid or plug-in"
					: "Battery level shown and no fuel range") + ": the phones are told only for an EV.",
				ev ? "Yes" : "No", ev ? "good" : "warn"});
			int soc = car.soc();
			r.add(new String[] {"Battery", "As the car shows it.", soc < 0 ? "Unknown" : soc + "%", "sub"});
			int range = car.range();
			r.add(new String[] {"Range", "As the car shows it.",
				range < 0 ? "Unknown" : car.distance(range, car.units(units).miles), "sub"});
			r.add(new String[] {"Range warning", "", car.read(CarData.DTE_WARNING) == 1 ? "On" : "Off", "sub"});
			r.add(new String[] {"READY", "Preconditioning acts only while the car is READY.",
				car.read(CarData.EV_RDY) == 1 ? "Yes" : "No", "sub"});
			int cond = car.read(CarData.CONDITIONING);
			r.add(new String[] {"Car's battery conditioning setting", "Value " + cond + ": 1 and 2 count as on.",
				cond == 1 || cond == 2 ? "On" : "Off", "sub"});
			int wh = car.capacityWh();
			int left = car.read(CarData.ENERGY);
			r.add(new String[] {"Energy left", "The car's own count, sent to the phones' maps.", left <= 0 || left >= 65535 ? "Unknown"
					: Own.text(Math.round(left / 50.0) / 10.0) + " kWh", "sub"});
			double full = now.number("full") / 1000;
			r.add(new String[] {"Battery energy when full", wh < 0 ? "The car does not say." : "As new " + Own.text(wh / 1000.0) + " kWh."
					+ (full > 0 ? " What it gives now, from the energy left and the level." : ""),
				full > 0 ? Own.text(Math.round(full * 10) / 10.0) + " kWh" : wh < 0 ? "Unknown" : Own.text(wh / 1000.0) + " kWh", wh < 0 ? "warn" : "sub"});
			r.add(new String[] {"Charging inlet (car's value)", "Not used yet; noted for the plugs setting.",
				String.valueOf(car.read(CarData.INLET)), "sub"});
		}
		boolean i = CarData.iap2(), aa = CarData.aa();
		r.add(new String[] {"CarPlay battery and range", "Our part beside the factory's library, after a restart. Made for factory build 260903.",
			i ? "In" : "Not in", i ? "good" : "warn"});
		r.add(new String[] {"Android Auto battery model", "Our change to the factory's library, after a restart. Made for factory build "
				+ "260903.", aa ? "In" : "Not in", aa ? "good" : "warn"});
		return r;
	}

	/** A row each, the value on the right in its tone; nothing changed: no redraw, no jump. */
	private void show(List<String[]> rows) {
		List<Row> out = new ArrayList<Row>();
		for (String[] r : rows) out.add(Row.tall(r[0], r[1]).value(r[2], Ui.tone(r[3])));
		this.rows.show(out);
	}
}
