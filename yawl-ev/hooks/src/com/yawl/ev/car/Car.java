package com.yawl.ev.car;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import com.hkmc.hev.HEVListener;
import com.hkmc.hev.HEVManager;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The car's EV data from its HEV service, read-only except for the preconditioning request, and
 * the service's change events (on the main thread). A car without the service, or a value it has
 * not sent, reads as -1.
 */
public final class Car {
	// the factory's HEV status flags
	public static final int CHARGE_STATE = 7, ELECTRIC_DTE = 9, GAS_DTE = 10, TOTAL_DTE = 11, TRIP_UNIT = 12;
	public static final int DTE_WARNING = 24, DISPLAY_SOC = 25, EV_RDY = 44, EV_CAPACITY = 53, INLET = 77;
	public static final int CONDITIONING = 94, ENERGY = 49;

	public interface Watcher {
		void changed(int flag, int value);
	}

	private static Car car;
	private static boolean warned;
	private final HEVManager hev;
	private final int model; // the factory's own model flag: 1 electric, 0 hybrid or plug-in, -1 none
	private final List<Watcher> watchers = new CopyOnWriteArrayList<Watcher>();

	private Car(HEVManager hev, int model) {
		this.hev = hev;
		this.model = model;
		hev.addListener(new HEVListener() {
			@Override
			public void onHEVStatusChanged(int flag, int value) {
				for (Watcher w : watchers) {
					try {
						w.changed(flag, value);
					} catch (Throwable t) {
						Bus.warn("car event " + flag, t);
					}
				}
			}
		});
	}

	/** The process's one link to the HEV service, or null when this car or app has none (or not yet: asked again next time). */
	public static synchronized Car get() {
		if (car != null) return car;
		try {
			Context c = app();
			car = new Car(new HEVManager(c), model(c));
		} catch (Throwable t) {
			if (!warned) Bus.warn("no HEV service", t);
			warned = true;
		}
		return car;
	}

	public static Context app() throws Exception {
		return (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
	}

	/** w hears every change from here on, and these flags' values at once: the car's first ones may be past. */
	public void watch(Watcher w, int... flags) {
		if (!watchers.contains(w)) watchers.add(w);
		for (int f : flags) w.changed(f, read(f));
	}

	public int read(int flag) {
		try {
			return hev.getHEVStatus(flag);
		} catch (Throwable t) {
			return -1;
		}
	}

	/** Battery level the car shows, in percent (the service counts half percents). */
	public int soc() {
		int v = read(DISPLAY_SOC);
		return v < 0 ? -1 : Math.min(100, v / 2);
	}

	/** Electric range in km. Trip unit 2 is miles, 1 is km. */
	public int rangeKm() {
		int v = read(ELECTRIC_DTE);
		if (v <= 0) v = read(TOTAL_DTE);
		if (v <= 0) return -1;
		return miles() ? (v * 1609 + 500) / 1000 : v;
	}

	public boolean miles() {
		return read(TRIP_UNIT) == 2;
	}

	/** A distance for the timeline, in the unit the car shows. */
	public String dist(int km) {
		return miles() ? (km * 1000 + 804) / 1609 + " mi" : km + " km";
	}

	public boolean rangeWarning() {
		return read(DTE_WARNING) == 1;
	}

	boolean ready() {
		return read(EV_RDY) == 1;
	}

	/** The car's own battery conditioning setting: 1 and 2 are on. */
	boolean conditioningAllowed() {
		int v = read(CONDITIONING);
		return v == 1 || v == 2;
	}

	/**
	 * The unit's model flags: 1 for an EV image, 0 for a hybrid or plug-in one, -1 when the image has neither
	 * (then the car's data decides).
	 */
	static int model(Context c) {
		try {
			PackageManager pm = c.getPackageManager();
			if (pm.hasSystemFeature("com.hkmc.hardware.phev") || pm.hasSystemFeature("com.hkmc.hardware.hev")) return 0;
			return pm.hasSystemFeature("com.hkmc.hardware.ev") ? 1 : -1;
		} catch (Throwable t) {
			return -1;
		}
	}

	/**
	 * A battery-electric car: the unit's EV flag; without a flag, a battery level and no fuel range (the
	 * service sends 65535 for "none", so only 1-1999 counts as a range).
	 */
	public boolean electric() {
		return electric(model, read(DISPLAY_SOC), read(GAS_DTE));
	}

	static boolean electric(int model, int soc, int gas) {
		if (model >= 0) return model == 1;
		return soc > 0 && !(gas > 0 && gas < 2000);
	}

	/** Energy when full, in Wh, from the battery's capacity value; -1 when it does not look like one. */
	public int capacityWh() {
		return capacityWh(read(EV_CAPACITY));
	}

	static int capacityWh(int v) {
		if (v >= 10000 && v <= 65000) return v * 2; // 2 Wh steps: a 77.4 kWh Ioniq 5 sends 38700
		if (v >= 150 && v <= 2000) return v * 100; // tenths of a kWh
		if (v >= 15 && v <= 200) return v * 1000;
		return -1;
	}

	/** The raw values, for the timeline: what the car said, before any reading of it. */
	public String raw() {
		return "model=" + model + " soc=" + read(DISPLAY_SOC) + " dte=" + read(ELECTRIC_DTE) + " total=" + read(TOTAL_DTE) + " gas=" + read(GAS_DTE)
				+ " unit=" + read(TRIP_UNIT) + " warn=" + read(DTE_WARNING) + " rdy=" + read(EV_RDY) + " capa=" + read(EV_CAPACITY)
				+ " energy=" + read(ENERGY) + " inlet=" + read(INLET) + " cond=" + read(CONDITIONING)
				+ " avg=" + read(1) + "/" + read(2) + "/" + read(22) + " motor=" + read(103) + " qc=" + read(102) + " cell=" + read(104)
				+ " climate=" + read(79);
	}

	/** How far the charger on the route is, as the factory navigation says it for its own. The car keeps it until it is told anew. */
	void toCharger(int km, int minutes) {
		hev.setBattCondRouteDis(km);
		hev.setBattCondRemainTime(minutes);
	}

	/** A charger is on the route, or none is any more. The car's service takes this back after 120 ms, so the distance goes first. */
	void charger(int flag, int type) {
		hev.setBattCondEvStation(flag, type);
	}

	/** Runs r on the main thread (now if already there). What it throws is noted, never passed on to the factory's loop. */
	public static void onMain(final Runnable r) {
		if (Looper.myLooper() != Looper.getMainLooper()) {
			new Handler(Looper.getMainLooper()).post(new Runnable() {
				@Override
				public void run() {
					onMain(r);
				}
			});
			return;
		}
		try {
			r.run();
		} catch (Throwable t) {
			Bus.warn("on the main thread", t);
		}
	}
}
