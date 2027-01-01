package com.yawl.ev.car;

import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

/**
 * What the car says now, kept from the car's own events: nothing here asks on a timer. Runs from the
 * receiver's start, so averages are there when Android Auto connects; in
 * the CarPlay server from the first phone.
 */
public final class Live implements Car.Watcher {
	public static final int OTHER_POWER = 36, HEATER_POWER = 67, CLIMATE_POWER = 79;
	/** The climate reading's step, measured against the car's own energy total; the electronics' is taken from its range. */
	static final int CLIMATE_W = 20, OTHER_W = 10;
	/** The battery's usable energy as last worked out (Wh), kept as it can only be read well above half charge. */
	private static final String USABLE = Learn.DIR + "/usable.txt";
	/** Maps plans again when the draw changes by 500 W: a smaller change is not passed on. */
	private static final int DRAIN_STEP = 400;

	/** This process keeps that figure in the file (one does: the Android Auto side). */
	public static boolean keeper;
	private static Live live;

	final Avg climate = new Avg(), other = new Avg();
	public double outside = Double.NaN, battery = Double.NaN;
	private int heater, drain = -1;
	private boolean climateOn, climateSeen, warms;
	private double usable;
	private long saved;
	private Runnable changed;

	/** Once per process; null without the car's EV service. On the main thread, as the car's events. */
	public static Live get() {
		if (live != null) return live;
		Car car = Car.get();
		if (car == null) return null;
		live = new Live();
		live.saved = number(USABLE);
		live.usable = live.saved;
		car.watch(live, CLIMATE_POWER, OTHER_POWER, HEATER_POWER, Car.ENERGY);
		try {
			Nav.start(live);
		} catch (Throwable t) {
			Bus.warn("no battery temperature", t); // another build's cluster service
		}
		return live;
	}

	/** r runs when something the phone gets may have changed; null for no more. */
	public void tell(Runnable r) {
		changed = r;
	}

	@Override
	public void changed(int flag, int value) {
		long now = SystemClock.elapsedRealtime();
		switch (flag) {
			case CLIMATE_POWER:
			case OTHER_POWER:
			case HEATER_POWER:
				int w = watts(flag, value);
				if (w < 0) return;
				if (flag == CLIMATE_POWER) climate.set(w, now);
				else if (flag == OTHER_POWER) other.set(w, now);
				else heater = w;
				climateSeen |= flag == CLIMATE_POWER;
				return; // counted on; goes with the next energy step
			case Car.ENERGY:
			case Car.DISPLAY_SOC: // at the start the energy can come before these two
			case Car.EV_CAPACITY:
				learn();
				break;
			case Car.ELECTRIC_DTE:
			case Car.TOTAL_DTE:
			case Car.DTE_WARNING:
				break;
			default:
				return;
		}
		if (changed != null) changed.run();
	}

	/** What one of the three power readings says in watts, -1 when it is none. */
	public static int watts(int flag, int value) {
		int w = flag == CLIMATE_POWER ? value * CLIMATE_W : flag == OTHER_POWER ? value * OTHER_W : value;
		return value < 0 || value >= 65535 || w > 20000 ? -1 : w;
	}

	/** The cluster's battery packet: coldest battery part and outside, in degrees. */
	void temperatures(int batt, double out) {
		boolean news = batt != battery || !(Math.abs(out - outside) < 1); // it goes back and forth between two halves
		battery = batt;
		if (!(Math.abs(out - outside) < 1)) outside = Math.round(out);
		if (news && changed != null) changed.run();
	}

	/** Whether the car conditions its battery now, for the timeline: what came of our asking. One process says it. */
	void warming(boolean on) {
		if (on != warms && keeper) Bus.step(on ? "the car conditions its battery now" : "the car no longer conditions its battery");
		warms = on;
	}

	/** The battery's usable energy, from the level and the energy left while the battery is above half. */
	private void learn() {
		Car car = Car.get();
		int half = car.read(Car.DISPLAY_SOC), wh = energyWh(car.read(Car.ENERGY), half, car.capacityWh());
		if (wh < 0 || half < 100 || half > 200) return;
		usable = usable(usable, wh, half);
		if (Math.abs(usable - saved) > saved / 100) {
			saved = Math.round(usable);
			final String text = saved + "\n";
			if (keeper) Bus.later(new Runnable() {
				@Override
				public void run() {
					put(USABLE, text);
				}
			});
		}
	}

	/** A new reading moves the figure a little: the level comes in half percents. */
	static double usable(double was, int wh, int half) {
		double is = wh * 200.0 / half;
		return was < is / 2 || was > is * 2 ? is : was + (is - was) * 0.1;
	}

	/** The car's remaining energy (2 Wh steps) when it fits the level and the battery's size, else -1. */
	static int energyWh(int raw, int half, int size) {
		if (raw <= 0 || raw >= 65535 || half < 0 || size <= 0) return -1;
		int wh = raw * 2;
		return Math.abs(wh - size * half / 200.0) <= size * 0.25 ? wh : -1;
	}

	/** Everything the model takes from the car, or null while it cannot say how much energy there is. */
	public Energy now(Expert x) {
		Car car = Car.get();
		int half = car.read(Car.DISPLAY_SOC), size = car.capacityWh();
		if (half < 0 || size <= 0) return null;
		Energy n = new Energy();
		n.size = size;
		energy(n, energyWh(car.read(Car.ENERGY), half, size), half, usable, x.number("full_kwh", 5, 250, 0) * 1000);
		long ms = SystemClock.elapsedRealtime();
		if (climateSeen) {
			double w = climate.get(ms);
			climateOn = w >= (climateOn ? 100 : 150);
			n.climate = climateOn ? 2 : 1;
			int sum = (int) Math.round(w + other.get(ms) + heater);
			if (drain < 0 || Math.abs(sum - drain) >= DRAIN_STEP) drain = (sum + 50) / 100 * 100;
			n.drain = drain;
		}
		n.outside = outside;
		n.battery = battery;
		return n;
	}

	/** For the app: what the car alone gives now, also while it does not say how much energy there is. */
	public Energy said() {
		Energy n = now(Expert.NONE);
		if (n != null) return n;
		n = new Energy();
		n.outside = outside;
		n.battery = battery;
		return n;
	}

	/**
	 * Energy now and when full. wh: the car's count, -1 for none; usable: as worked out above half charge,
	 * 0 for not yet; own: the owner's figure for full (then the level decides what is left), 0 for none.
	 */
	static void energy(Energy n, int wh, int half, double usable, double own) {
		if (own > 0 || wh < 0) {
			n.full = Math.round(own > 0 ? own : n.size);
			n.wh = n.full * half / 200;
			return;
		}
		n.wh = wh;
		double full = usable > 0 ? usable : half >= 40 ? wh * 200.0 / half : n.size;
		n.full = Math.max(wh, Math.round(full / 100) * 100);
	}

	/** The one number a file holds, 0 for none. */
	static long number(String path) {
		try {
			BufferedReader r = new BufferedReader(new FileReader(path));
			try {
				return Long.parseLong(r.readLine().trim());
			} finally {
				r.close();
			}
		} catch (Exception e) {
			return 0;
		}
	}

	/** Puts text in a file the package made. */
	static void put(String path, String text) {
		if (!new File(path).exists()) return;
		try {
			FileWriter w = new FileWriter(path);
			try {
				w.write(text);
			} finally {
				w.close();
			}
		} catch (IOException e) {
			Bus.warn(path, e);
		}
	}

	/** A power averaged over about the last two minutes: the car sends it only when it changes. */
	static final class Avg {
		private static final double MS = 120000;
		private double avg = Double.NaN, last;
		private long at;

		void set(double w, long now) {
			avg = avg == avg ? get(now) : w;
			last = w;
			at = now;
		}

		double get(long now) {
			return avg == avg ? last + (avg - last) * Math.exp((at - now) / MS) : 0;
		}
	}
}
