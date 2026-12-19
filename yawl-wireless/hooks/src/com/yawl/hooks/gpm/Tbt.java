package com.yawl.hooks.gpm;

/**
 * Android Auto turn-by-turn for the cluster and head-up display: arrows, distance units and the
 * projected screen's density. No Android here, so it is tested on the PC.
 */
public final class Tbt {
	// Android Auto next-turn events and sides
	static final int UNKNOWN = 0;
	static final int ROUNDABOUT_EXIT = 12;
	static final int ROUNDABOUT_ENTER_AND_EXIT = 13;
	static final int LEFT = 1;
	static final int RIGHT = 2;
	// Android Auto distance units
	static final int METERS = 1;
	static final int KILOMETERS = 2;
	static final int KILOMETERS_P1 = 3;
	static final int MILES = 4;
	static final int MILES_P1 = 5;
	static final int FEET = 6;
	static final int YARDS = 7;

	/** Cluster arrows: the factory's "unknown" draws a spinner, so it is never sent. */
	static final int SPINNER = 64;
	static final int STRAIGHT_ARROW = 65;
	static final int EXIT_ANTICLOCKWISE = 32;
	static final int EXIT_CLOCKWISE = 33;
	static final int ROUNDABOUT_ANTICLOCKWISE = 0x60;
	static final int ROUNDABOUT_CLOCKWISE = 0xc0;
	/** Roundabout icons are clock positions; these eight draw (one per 45 degrees, from straight on). */
	private static final int[] CLOCK = {0, 1, 3, 4, 6, 8, 9, 11};

	/** Distance units wanted: the phone's, kilometres, miles. */
	public static final int UNITS_PHONE = -1;
	public static final int UNITS_KM = 0;
	public static final int UNITS_MI = 1;

	private Tbt() {}

	/** An arrow and its direction in one long: type low, direction high. A negative type = send nothing. */
	public static long pack(int type, int dir) {
		return ((long) dir << 32) | (type & 0xffffffffL);
	}

	/**
	 * The arrow to send for the phone's next turn. type and dir are the factory's choice; event,
	 * side, angle and exit come from the phone. Roundabouts take the family of the side the car
	 * drives on, and the eight icons the cluster has; a turn without a side gets a straight arrow.
	 */
	public static long arrow(int type, int dir, int event, int side, int angle, int exit, boolean clockwise) {
		if (event == ROUNDABOUT_ENTER_AND_EXIT) return roundabout(angle, exit, clockwise);
		if (event == ROUNDABOUT_EXIT) return pack(clockwise ? EXIT_CLOCKWISE : EXIT_ANTICLOCKWISE, dir);
		if (type != SPINNER) return pack(type, dir);
		return event == UNKNOWN ? pack(-1, dir) : pack(STRAIGHT_ARROW, 0);
	}

	/**
	 * A roundabout exit. The phone's angle is measured along the way round, 180 = straight on; for
	 * a clockwise roundabout that puts the exit on the mirrored side. With no angle, the exit
	 * number: first exit to the near side, second straight on, third to the far side.
	 */
	static long roundabout(int angle, int exit, boolean clockwise) {
		int at; // where the exit is, degrees clockwise from straight on
		if (angle >= 0) {
			at = clockwise ? angle % 360 - 180 : 180 - angle % 360;
		} else if (exit == 1) {
			at = clockwise ? 270 : 90;
		} else if (exit == 3) {
			at = clockwise ? 90 : 270;
		} else {
			at = 0;
		}
		at = (at % 360 + 360) % 360;
		int step = (at + 22) / 45 % 8;
		return pack((clockwise ? ROUNDABOUT_CLOCKWISE : ROUNDABOUT_ANTICLOCKWISE) + CLOCK[step], step * 45);
	}

	/**
	 * The phone's distance (meters, value in thousandths, units) in the units wanted. Returns the
	 * value low and the units high. The factory shows METERS as metres below 1 km and km above, so
	 * kilometres need only the unit changed.
	 */
	public static long units(int meters, int value, int units, int want) {
		if (meters < 0) return dist(value, units);
		boolean metric = units == METERS || units == KILOMETERS || units == KILOMETERS_P1;
		boolean imperial = units == MILES || units == MILES_P1 || units == FEET || units == YARDS;
		if (want == UNITS_KM && imperial) return dist(value, METERS);
		if (want != UNITS_MI || !metric) return dist(value, units);
		double miles = meters / 1609.344;
		if (miles >= 10) return dist((int) Math.round(miles) * 1000, MILES);
		if (miles >= 0.1) return dist((int) Math.round(miles * 10) * 100, MILES);
		return dist((int) Math.round(meters * 3.28084 / 10) * 10000, FEET);
	}

	private static long dist(int value, int units) {
		return ((long) units << 32) | (value & 0xffffffffL);
	}

	/** Units from the switch: car (the car's own setting), km or mi. */
	public static int want(String setting, int car) {
		if ("km".equals(setting)) return UNITS_KM;
		if ("mi".equals(setting)) return UNITS_MI;
		return car == 0 ? UNITS_KM : car == 1 ? UNITS_MI : UNITS_PHONE;
	}

	/** Density for one projected screen: the factory's, scaled by what the user wants for 240. */
	public static int density(int stock, int want) {
		if (want < 120 || want > 320 || stock <= 0) return stock;
		return (stock * want + 120) / 240;
	}

	/** The density switch: "factory" or a number from 120 to 320; anything else = factory (-1). */
	public static int densityWanted(String setting) {
		if (setting == null) return -1;
		try {
			int d = Integer.parseInt(setting.trim());
			return d >= 120 && d <= 320 ? d : -1;
		} catch (NumberFormatException e) {
			return -1;
		}
	}
}
