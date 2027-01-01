package com.yawl.hooks.gpm;

import com.yawl.hooks.Turns;

/**
 * Android Auto's route as protocol 1.6 sends it, two messages handed over as their raw bytes:
 * 0x8006 (the next step and the destinations) whenever the step changes, 0x8007 (how far to the step
 * and to each destination) as the car moves. No Android in here, so it runs in the host tests.
 */
final class Route {
	static final int STEP = 0x8006, PLACE = 0x8007;

	/** The next step: the phone's maneuver type (-1 none yet), roundabout exit number and angle, its road (or cue). */
	int type = -1, exit = -1, angle = -1;
	String road, destination;
	/** The step's lanes, if the phone sent any. */
	Lanes lanes = new Lanes();
	/** To the step, then to the last destination: meters, the phone's own text and the cluster's scale. */
	long meters = -1, left = -1;
	/** Seconds to the last destination. */
	long seconds = -1;
	String shown, leftShown;
	int scale = Turns.NO_SCALE, leftScale = Turns.NO_SCALE;
	/** The next stop, the first of the destinations: its name, and the power in watts of the charger there (0: the phone names none). */
	String stop;
	int watts;
	/** To that stop, -1 not known: meters and seconds. */
	int stopMeters = -1, stopSeconds = -1;
	/**
	 * The phone gave this step a distance one can read. Until then its 0 means none yet: a route set while parked, or
	 * a step just begun. What it says then is not always 0 meters, but its text is "0" (car, 2026-12-22).
	 */
	private boolean far;

	/** Takes one message; false when it is neither of the two, or broken (then nothing more is read from it). */
	boolean read(int message, byte[] b) {
		if (b == null || message != STEP && message != PLACE) return false;
		try {
			if (message == STEP) step(new Pb(b, 0, b.length));
			else place(new Pb(b, 0, b.length));
			return true;
		} catch (RuntimeException e) {
			return false; // cut short or not what it should be
		}
	}

	private void step(Pb m) {
		boolean first = true, next = true;
		int wasType = type, wasExit = exit;
		String wasRoad = road;
		while (m.next()) {
			if (m.field == 1 && first) { // the steps: the first is the next one
				first = false;
				type = 0;
				exit = angle = -1;
				road = null;
				lanes = new Lanes();
				String cue = null;
				for (Pb s = m.sub(); s.next();) {
					if (s.field == 1) {
						for (Pb t = s.sub(); t.next();) {
							if (t.field == 1) type = (int) t.value;
							else if (t.field == 2) exit = (int) t.value;
							else if (t.field == 3) angle = (int) t.value;
						}
					} else if (s.field == 2) {
						for (Pb t = s.sub(); t.next();) if (t.field == 1) road = t.text();
					} else if (s.field == 3) { // one of its lanes, from the left
						lanes.lane();
						for (Pb t = s.sub(); t.next();) {
							if (t.field != 1) continue;
							int shape = 0;
							boolean follow = false;
							for (Pb a = t.sub(); a.next();) {
								if (a.field == 1) shape = (int) a.value;
								else if (a.field == 2) follow = a.value != 0;
							}
							lanes.arrow(shape, follow);
						}
					} else if (s.field == 4) { // its cue: what to do there, in words; the first is the longest
						for (Pb t = s.sub(); t.next();) if (t.field == 1 && cue == null) cue = t.text();
					}
				}
				if (type >= 21 && type <= 24) road = Turns.exit(cue, road); // off-ramps
				else if (road == null) road = cue;
			} else if (m.field == 2) { // the destinations, in order: the last is where the route ends
				String name = null;
				int power = 0;
				for (Pb d = m.sub(); d.next();) {
					if (d.field == 1) name = name(d.text());
					else if (d.field == 2) for (Pb c = d.sub(); c.next();) if (c.field == 2) power = (int) c.value; // a charging station
				}
				if (name != null) destination = name;
				if (next) next(name, power);
				next = false;
			}
		}
		if (type != wasType || exit != wasExit || (road == null ? wasRoad != null : !road.equals(wasRoad))) far = false;
	}

	/** The next stop. How far it is comes with the next message: until then a new one has no distance. */
	private void next(String name, int power) {
		if (power != watts || (name == null ? stop != null : !name.equals(stop))) stopMeters = stopSeconds = -1;
		stop = name;
		watts = power;
	}

	private void place(Pb m) {
		boolean next = true;
		while (m.next()) {
			if (m.field == 1) {
				for (Pb s = m.sub(); s.next();) {
					if (s.field != 1) continue;
					meters = -1;
					shown = null;
					scale = Turns.NO_SCALE;
					for (Pb d = s.sub(); d.next();) {
						if (d.field == 1) meters = d.value;
						else if (d.field == 2) shown = d.text();
						else if (d.field == 3) scale = scale((int) d.value);
					}
					float read = Turns.number(shown);
					if (read > 0 || read < 0 && meters > 1) far = true; // under 2 meters is 0 feet
					else if ((read == 0 || meters >= 0) && !far) {
						meters = -1;
						shown = null;
						scale = Turns.NO_SCALE;
					}
				}
			} else if (m.field == 2) {
				left = seconds = -1;
				leftShown = null;
				leftScale = Turns.NO_SCALE;
				for (Pb s = m.sub(); s.next();) {
					if (s.field == 3) seconds = s.value;
					if (s.field != 1) continue;
					for (Pb d = s.sub(); d.next();) {
						if (d.field == 1) left = d.value;
						else if (d.field == 2) leftShown = d.text();
						else if (d.field == 3) leftScale = scale((int) d.value);
					}
				}
				if (next) {
					stopMeters = (int) left;
					stopSeconds = (int) seconds;
				}
				next = false;
			}
		}
	}

	/** An address without its town: the cluster has room for a name. */
	private static String name(String address) {
		String s = address.trim().replace('\n', ',');
		int comma = s.indexOf(',');
		return comma > 0 ? s.substring(0, comma) : s;
	}

	/** The cluster's scale for the phone's distance unit. */
	static int scale(int unit) {
		switch (unit) {
			case 1:
				return Turns.METERS;
			case 2:
			case 3: // with one decimal
				return Turns.KILOMETERS;
			case 4:
			case 5:
				return Turns.MILES;
			case 6:
				return Turns.FEET;
			case 7:
				return Turns.YARDS;
			default:
				return Turns.NO_SCALE;
		}
	}

	/** The arrow for the step. */
	int icon() {
		return lanes.icon(type, maps());
	}

	/** The arrow for the phone's maneuver type. One newer than this table goes straight on. */
	private int maps() {
		switch (type) {
			case 3: // keep left
			case 5:
			case 13: // on-ramps, by their shape
				return Turns.SLIGHT_LEFT;
			case 4:
			case 6:
			case 14:
				return Turns.SLIGHT_RIGHT;
			case 7:
			case 15:
				return Turns.LEFT;
			case 8:
			case 16:
				return Turns.RIGHT;
			case 9:
			case 17:
				return Turns.SHARP_LEFT;
			case 10:
			case 18:
				return Turns.SHARP_RIGHT;
			case 11:
			case 19:
				return Turns.U_TURN_LEFT;
			case 12:
			case 20:
				return Turns.U_TURN_RIGHT;
			case 21: // off-ramps
			case 23:
				return Turns.OFF_RAMP_LEFT;
			case 22:
			case 24:
				return Turns.OFF_RAMP_RIGHT;
			case 25:
				return Turns.FORK_LEFT;
			case 26:
				return Turns.FORK_RIGHT;
			case 32: // through a roundabout: clockwise, then anticlockwise
			case 33:
			case 43:
			case 44:
				return Turns.roundabout(true, way(true));
			case 30:
			case 31:
			case 34:
			case 35:
			case 45:
			case 46:
				return Turns.roundabout(false, way(false));
			case 37: // ferries
			case 38:
			case 47:
			case 48:
			case 49:
			case 50:
				return Turns.FERRY;
			case 39: // the destination
			case 40:
				return Turns.ARRIVE;
			case 41:
				return Turns.ARRIVE_LEFT;
			case 42:
				return Turns.ARRIVE_RIGHT;
			default: // setting off, straight on, a new road name, merging
				return Turns.STRAIGHT;
		}
	}

	/**
	 * Where the roundabout is left, in degrees clockwise from straight on. The phone's angle is measured
	 * along the way round, 180 = straight on. With no angle, the exit number: the first to the near side,
	 * the third to the far side, others straight on.
	 */
	private int way(boolean clockwise) {
		int at = angle >= 0 ? 180 - angle % 360 : exit == 1 ? 90 : exit == 3 ? -90 : 0;
		return clockwise ? -at : at;
	}

	/** Protocol buffers, the little of them these messages need. */
	private static final class Pb {
		private final byte[] b;
		private int at;
		private final int end;
		int field;
		long value; // a number's value; a block's length, its start in from
		private int from;
		private boolean block;

		Pb(byte[] b, int at, int end) {
			this.b = b;
			this.at = at;
			this.end = end;
		}

		/** The next field; false at the end. */
		boolean next() {
			if (at >= end) return false;
			long tag = varint();
			field = (int) (tag >>> 3);
			int kind = (int) (tag & 7);
			block = kind == 2;
			if (kind == 0) {
				value = varint();
			} else {
				value = kind == 2 ? varint() : kind == 1 ? 8 : kind == 5 ? 4 : -1;
				if (value < 0 || value > end - at) throw new IllegalArgumentException("field " + field);
				from = at;
				at += (int) value;
				if (!block) field = 0; // fixed numbers: none of ours
			}
			return true;
		}

		Pb sub() {
			if (!block) throw new IllegalArgumentException("field " + field);
			return new Pb(b, from, from + (int) value);
		}

		String text() {
			if (!block) throw new IllegalArgumentException("field " + field);
			try {
				return new String(b, from, (int) value, "UTF-8");
			} catch (java.io.UnsupportedEncodingException e) {
				return "";
			}
		}

		private long varint() {
			long v = 0;
			for (int shift = 0; shift < 64; shift += 7) {
				if (at >= end) throw new IllegalArgumentException("cut short");
				byte x = b[at++];
				v |= (long) (x & 127) << shift;
				if (x >= 0) return v;
			}
			throw new IllegalArgumentException("number too long");
		}
	}
}
