package com.yawl.ev.car;

import android.os.SystemClock;

/**
 * Battery preconditioning toward a DC charger the phone routes to: the car is told the distance
 * and time to the charger the way the factory navigation tells it for its own route. Only with the
 * switch on (on at install), the car READY and the car's own conditioning setting on.
 */
public final class Precond {
	static final int NONE = 0, START = 1, UPDATE = 2, END = 3;
	/** "No value" for distance (km) and time (minutes): the largest number each field holds. */
	static final int NO_KM = 2047, NO_MIN = 1023;
	/** What to say about the charger itself: with these an Ioniq 5 and an EV6 warmed their battery (egmp-aa-ev-feat, Launchpad). */
	static final int STATION_FLAG = 2, STATION_TYPE = 3, NO_STATION = 0;
	/** Both of them repeat the distance every 5 s. Here it rides on the phone's next message after that, also while the car stands. */
	static final long AGAIN = 5000;

	/** The car is asked from so many minutes before the charger on: the farthest this was seen to work, and it is told of the charger once. */
	static final int FROM = 60;

	private boolean engaged;
	private int km = -1, min = -1;
	private long told;
	private String why = "", said = "";

	/**
	 * What to tell the car now. on: the switch; allowed: the car's setting; meters and seconds to the
	 * charger, -1 when not known; now: a clock in ms.
	 */
	int decide(boolean on, boolean ready, boolean allowed, boolean charger, int meters, long seconds, long now) {
		boolean near = engaged || seconds >= 0 && seconds <= FROM * 60;
		boolean want = on && ready && allowed && charger && meters >= 0 && near;
		why = !on ? "switch off" : !charger ? "not a DC charger" : !ready ? "car not READY"
				: !allowed ? "the car's conditioning setting is off" : meters < 0 ? "no distance" : near ? "" : seconds < 0 ? "no time to it" : "not yet, it is more than " + FROM + " minutes away";
		if (!want) {
			if (!engaged) return NONE;
			engaged = false;
			km = min = -1;
			return END;
		}
		int k = Math.min(NO_KM - 1, (meters + 500) / 1000);
		int m = seconds < 0 ? NO_MIN : (int) Math.min(NO_MIN - 1, (seconds + 30) / 60);
		if (engaged && k == km && m == min && now - told < AGAIN) return NONE;
		int r = engaged ? UPDATE : START;
		told = now;
		engaged = true;
		km = k;
		min = m;
		return r;
	}

	int km() {
		return km;
	}

	int minutes() {
		return min;
	}

	/** Why the last decision did not ask for preconditioning ("" when it did). */
	String why() {
		return why;
	}

	/** One route event: decide, tell the car, note it in the timeline. They come every second: without a charger nothing is read. */
	public void route(String who, boolean charger, int meters, long seconds) {
		if (!engaged && !charger) {
			said = "";
			return;
		}
		boolean on = Conf.on("ev.precondition", true);
		Car car = Car.get();
		boolean ready = car != null && car.ready();
		boolean allowed = car != null && car.conditioningAllowed();
		int a = decide(on, ready, allowed, charger, meters, seconds, SystemClock.elapsedRealtime());
		try {
			if (a == NONE) {
				if (!engaged && !why.equals(said)) Bus.step("preconditioning: " + who + " routes to a DC charger, the car is not asked: " + why);
			} else if (a == END) {
				car.toCharger(NO_KM, NO_MIN);
				car.charger(NO_STATION, NO_STATION);
				Bus.step("preconditioning: route request ended (" + why + ")");
			} else {
				car.toCharger(km, min);
				if (a == START) {
					car.charger(STATION_FLAG, STATION_TYPE);
					Bus.step("preconditioning: " + who + " routes to a DC charger, " + car.dist(km) + ", " + min + " min: asked the car");
				}
			}
			said = why;
		} catch (Throwable t) {
			Bus.warn("preconditioning", t);
		}
	}
}
