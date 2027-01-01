package com.yawl.ev.iap2;

import com.yawl.ev.car.Charger;

/**
 * The phone's route, put together from its updates: each brings only what changed. An iPhone that works out a new way
 * says so, then that it has no route, that it loads one, and has it again. That is no end: what was known of the
 * charger stays. When it does give its route up in between, the car stops asking for updates (Ev.routeOver).
 */
final class Trip {
	// the phone's states of a route, as they come here
	static final int NONE = 0, SET = 1, ARRIVED = 2, LOADING = 3, REROUTING = 5, PROCEED = 6;

	int meters, state;
	long seconds;
	String destination;
	/** The next stop is a DC charger, null when the phone did not say. */
	Boolean fast;
	private boolean rerouting;

	Trip() {
		clear();
	}

	void clear() {
		state = meters = -1;
		seconds = -1;
		destination = null;
		fast = null;
		rerouting = false;
	}

	/** After each update: what it means. */
	void updated() {
		if (goes() || state == ARRIVED) rerouting = state == REROUTING;
		if (!goes() && !rerouting) clear();
	}

	/** Where the route goes. Another place than before, with nothing said of its charger: that one is no longer known. */
	void to(String place, boolean said) {
		if (destination != null && !destination.equals(place) && !said) fast = null;
		destination = place;
	}

	private boolean goes() {
		return state == SET || state == REROUTING || state == PROCEED;
	}

	/** Between the old way and the new one: what the car was told holds. */
	boolean between() {
		return rerouting && !goes();
	}

	/** The phone guides, and its next stop is a DC charger. */
	boolean charger() {
		return goes() && (fast != null ? fast : Charger.dc(destination));
	}
}
