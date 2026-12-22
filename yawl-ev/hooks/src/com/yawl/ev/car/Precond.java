package com.yawl.ev.car;

/**
 * Battery preconditioning toward a DC charger the phone routes to: the car is told the distance
 * and time to the charger the way the factory navigation tells it for its own route. Only with the
 * switch on (off at install), the car READY and the car's own conditioning setting on.
 */
public final class Precond {
	static final int NONE = 0, START = 1, UPDATE = 2, END = 3;
	/** "No value" for distance (km) and time (minutes): the largest number each field holds. */
	static final int NO_KM = 2047, NO_MIN = 1023;
	// What to say about the charger itself: not yet seen on a car what the factory navigation says for its own,
	// so these are a first guess.
	static final int STATION_FLAG = 1, STATION_TYPE = 2;

	private boolean engaged;
	private int km = -1, min = -1;
	private String why = "";

	/**
	 * What to tell the car now. on: the switch; allowed: the car's setting; meters and seconds to the
	 * charger, -1 when not known.
	 */
	int decide(boolean on, boolean ready, boolean allowed, boolean charger, int meters, long seconds) {
		boolean want = on && ready && allowed && charger && meters >= 0;
		why = !on ? "switch off" : !charger ? "not a DC charger" : !ready ? "car not READY"
				: !allowed ? "the car's conditioning setting is off" : meters < 0 ? "no distance" : "";
		if (!want) {
			if (!engaged) return NONE;
			engaged = false;
			km = min = -1;
			return END;
		}
		int k = Math.min(NO_KM - 1, (meters + 500) / 1000);
		int m = seconds < 0 ? NO_MIN : (int) Math.min(NO_MIN - 1, (seconds + 30) / 60);
		if (engaged && k == km && m == min) return NONE;
		int r = engaged ? UPDATE : START;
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

	/** One route event: decide, tell the car, note it in the timeline. */
	public void route(String who, boolean charger, int meters, long seconds) {
		boolean on = Conf.on("ev.precondition", false);
		if (!on && !engaged) return;
		Car car = Car.get();
		boolean ready = car != null && car.ready();
		boolean allowed = car != null && car.conditioningAllowed();
		int a = decide(on, ready, allowed, charger, meters, seconds);
		if (a == NONE || car == null) return;
		try {
			if (a == END) {
				car.precondition(false, 0, 0, NO_KM, NO_MIN);
				Bus.step("preconditioning: route request ended (" + why + ")");
			} else {
				car.precondition(a == START, STATION_FLAG, STATION_TYPE, km, min);
				if (a == START) Bus.step("preconditioning: " + who + " routes to a DC charger, " + car.dist(km) + ", " + min + " min: asked the car");
			}
		} catch (Throwable t) {
			Bus.warn("preconditioning", t);
		}
	}
}
