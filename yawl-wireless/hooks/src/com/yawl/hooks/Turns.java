package com.yawl.hooks;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A phone's route in the cluster's terms: which arrow to draw and how to show a distance, for CarPlay
 * and Android Auto alike. No Android in here, so it runs in the host tests.
 *
 * Arrows are the cluster's projection icons (64 and up; 64 itself is a spinner and is never sent).
 * Some have no picture in some regions: "keep left/right" and the sided
 * on-ramps in none but China, so a plain arrow of the same shape stands in. Roundabouts come in two
 * families of twelve, one per side of the road, one icon per 30 degrees of exit angle; two icons in
 * each family draw nothing on the car, so their neighbours stand in.
 */
public final class Turns {
	public static final int STRAIGHT = 0x41;
	public static final int SLIGHT_RIGHT = 0x42;
	public static final int RIGHT = 0x43;
	public static final int SHARP_RIGHT = 0x44;
	public static final int SHARP_LEFT = 0x45;
	public static final int LEFT = 0x46;
	public static final int SLIGHT_LEFT = 0x47;
	public static final int U_TURN_LEFT = 0x48;
	public static final int U_TURN_RIGHT = 0x49;
	public static final int MERGE = 0x56;
	/** A road that splits in two, the side to take in blue; and one that goes on past a road leaving to that side. */
	public static final int FORK_RIGHT = 0x90, FORK_LEFT = 0x91, PAST_RIGHT = 0x92, PAST_LEFT = 0x94;
	public static final int ROUNDABOUT_RIGHT_HAND = 0x60;
	public static final int ROUNDABOUT_LEFT_HAND = 0xC0;
	public static final int ARRIVE = 0x70;
	public static final int ARRIVE_RIGHT = 0x71;
	public static final int ARRIVE_LEFT = 0x72;
	public static final int ON_RAMP = 0xA0;
	public static final int OFF_RAMP_RIGHT = 0xA4;
	public static final int OFF_RAMP_LEFT = 0xA5;
	public static final int FERRY = 0xB0;
	/** The cluster's own "arrived" picture, used once the phone says the route is done. */
	public static final int ARRIVED = 3;

	/** Cluster distance scales. */
	public static final int METERS = 0, KILOMETERS = 1, MILES = 2, FEET = 3, YARDS = 4, NO_SCALE = 15;
	/** Closer than this many meters (1500 ft) a turn goes out as the car's own, with its bar. */
	public static final int NEAR = 457;
	/** Unit choice: the phone's own, or always metric or imperial. */
	public static final int UNITS_PHONE = 0, UNITS_KM = 1, UNITS_MI = 2;

	/** An exit's number in the phone's words: "exit 25", "Exit 164A", "exits 12A-B". */
	private static final Pattern EXIT = Pattern.compile("\\bexits?\\s+(\\d+(?:[a-z](?![a-z]))?(?:\\s?[-/]\\s?(?:\\d+[a-z]?|[a-z])(?![a-z0-9]))*)",
			Pattern.CASE_INSENSITIVE);

	private Turns() {}

	/**
	 * What to show beside a motorway exit's arrow. The road behind the exit does not say which exit it is, the phone's
	 * words do: their number goes before the road ("Exit 25 Atlantic Ave"). Without a number, or in another language,
	 * the words as they are; without words, the road.
	 */
	public static String exit(String words, String road) {
		if (words == null || words.trim().length() == 0) return road;
		Matcher m = EXIT.matcher(words);
		if (!m.find() || road == null || road.trim().length() == 0) return words;
		return EXIT.matcher(road).find() ? road : "Exit " + m.group(1) + " " + road;
	}

	/** A plain arrow for an exit angle: negative is left, 0 straight on. */
	public static int turn(int angle) {
		int a = Math.abs(angle);
		if (a < 20) return STRAIGHT;
		if (a < 60) return angle < 0 ? SLIGHT_LEFT : SLIGHT_RIGHT;
		if (a <= 120) return angle < 0 ? LEFT : RIGHT;
		if (a < 170) return angle < 0 ? SHARP_LEFT : SHARP_RIGHT;
		return angle < 0 ? U_TURN_LEFT : U_TURN_RIGHT;
	}

	/** The roundabout icon for an exit angle (0 straight on, 90 right, -90 left, 180 back). */
	public static int roundabout(boolean leftHand, int angle) {
		int a = ((angle % 360) + 360) % 360;
		int k = ((a + 15) / 30) % 12;
		if (k == 7 || k == 10) k++; // these two draw nothing on the car
		return (leftHand ? ROUNDABOUT_LEFT_HAND : ROUNDABOUT_RIGHT_HAND) + k;
	}

	/** The way an arrow points, in degrees clockwise from straight on, as the factory sends with it. */
	public static int direction(int icon) {
		switch (icon) {
			case SLIGHT_RIGHT:
				return 45;
			case RIGHT:
				return 90;
			case SHARP_RIGHT:
				return 135;
			case SHARP_LEFT:
				return 225;
			case LEFT:
			case U_TURN_LEFT:
			case U_TURN_RIGHT:
				return 270;
			case SLIGHT_LEFT:
				return 315;
			default:
				int k = icon >= ROUNDABOUT_LEFT_HAND ? icon - ROUNDABOUT_LEFT_HAND : icon - ROUNDABOUT_RIGHT_HAND;
				return k >= 0 && k < 12 ? k * 30 : 0;
		}
	}

	/**
	 * The car's own turn type for an arrow, as its navigation sends it: the cluster draws the road with it, and an
	 * augmented-reality head-up display paints nothing else. -1: it has none (merge, ferry, arrival).
	 */
	public static int own(int icon) {
		switch (icon) {
			case STRAIGHT:
			case SLIGHT_RIGHT:
			case RIGHT:
			case SHARP_RIGHT:
			case SHARP_LEFT:
			case LEFT:
			case SLIGHT_LEFT:
				return 13;
			case OFF_RAMP_RIGHT:
			case PAST_RIGHT:
				return 17;
			case OFF_RAMP_LEFT:
			case PAST_LEFT:
				return 18;
			case FORK_RIGHT:
			case FORK_LEFT:
				return 25;
			case U_TURN_LEFT:
			case U_TURN_RIGHT:
				return 31;
			default:
				return icon >= ROUNDABOUT_LEFT_HAND && icon < ROUNDABOUT_LEFT_HAND + 12 ? 33
						: icon >= ROUNDABOUT_RIGHT_HAND && icon < ROUNDABOUT_RIGHT_HAND + 12 ? 32 : -1;
		}
	}

	/** The way the car's own turn points: U-turns, off-ramps and forks to their side, roundabout exits in steps of 45 degrees. */
	public static int ownWay(int icon) {
		if (icon == OFF_RAMP_RIGHT || icon == FORK_RIGHT || icon == U_TURN_RIGHT) return 90;
		return icon == OFF_RAMP_LEFT || icon == FORK_LEFT ? 270 : (direction(icon) + 22) / 45 * 45;
	}

	/** The bar beside the car's own turn, 90 down to 10 as it comes nearer. */
	public static int bar(long meters) {
		return (int) Math.max(1, meters * 10 / NEAR) * 10;
	}

	/** An arrow in words, for the timeline. */
	public static String name(int icon) {
		switch (icon) {
			case STRAIGHT:
				return "straight on";
			case SLIGHT_RIGHT:
				return "slight right";
			case RIGHT:
				return "right";
			case SHARP_RIGHT:
				return "sharp right";
			case SHARP_LEFT:
				return "sharp left";
			case LEFT:
				return "left";
			case SLIGHT_LEFT:
				return "slight left";
			case U_TURN_LEFT:
			case U_TURN_RIGHT:
				return "U-turn";
			case MERGE:
				return "merge";
			case ARRIVE:
			case ARRIVE_RIGHT:
			case ARRIVE_LEFT:
				return "destination";
			case ARRIVED:
				return "arrived";
			case ON_RAMP:
				return "on-ramp";
			case OFF_RAMP_RIGHT:
				return "exit right";
			case OFF_RAMP_LEFT:
				return "exit left";
			case FORK_RIGHT:
				return "fork right";
			case FORK_LEFT:
				return "fork left";
			case PAST_RIGHT:
				return "straight on, past a road to the right";
			case PAST_LEFT:
				return "straight on, past a road to the left";
			case FERRY:
				return "ferry";
			default:
				return "roundabout";
		}
	}

	private static boolean metric(int scale) {
		return scale == METERS || scale == KILOMETERS;
	}

	/**
	 * The distance to show: {value, scale}. The phone's own text when its scale is of the family
	 * wanted (it rounds the way the driver sees on the phone); otherwise worked out from meters.
	 * shown may use a comma as the decimal mark. Returns null when there is nothing to show.
	 */
	public static float[] distance(String shown, int scale, long meters, int want) {
		boolean same = want == UNITS_PHONE || (want == UNITS_KM) == metric(scale);
		if (same && scale != NO_SCALE) {
			float v = number(shown);
			if (v >= 0) return new float[] {v, scale};
		}
		if (meters < 0) return null;
		return (want == UNITS_PHONE ? metric(scale) : want == UNITS_KM) ? metric(meters) : imperial(meters);
	}

	/** A distance() in meters, feet or yards to the nearest step (0 leaves it alone); 0 only at the turn itself. */
	public static float[] rounded(float[] d, int step) {
		if (d != null && step > 0 && d[0] > 0 && d[1] != KILOMETERS && d[1] != MILES) {
			d[0] = Math.max(1, Math.round(d[0] / step)) * step;
		}
		return d;
	}

	static float[] metric(long meters) {
		if (meters < 1000) return new float[] {Math.round(meters / 10f) * 10, METERS};
		return new float[] {tenths(meters / 1000f), KILOMETERS};
	}

	/** Feet below about 0.2 mile, as the phone does in miles countries. */
	static float[] imperial(long meters) {
		float feet = meters * 3.28084f;
		if (feet < 1000) return new float[] {Math.round(feet / 10f) * 10, FEET};
		return new float[] {tenths(meters / 1609.344f), MILES};
	}

	private static float tenths(float v) {
		return v >= 100 ? Math.round(v) : Math.round(v * 10) / 10f;
	}

	/** "0.3" or "0,3" or "1,234" or "500" -> the number; -1 when it is not one. */
	public static float number(String s) {
		if (s == null) return -1;
		s = s.trim();
		// a comma before exactly three last digits groups thousands ("1,234"), any other is the decimal mark
		s = s.matches("[1-9][0-9]{0,2}(,[0-9]{3})+") ? s.replace(",", "") : s.replace(',', '.');
		if (s.length() == 0) return -1;
		try {
			float v = Float.parseFloat(s);
			return Float.isNaN(v) || Float.isInfinite(v) || v < 0 ? -1 : v;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** {value, scale} in words, for the timeline. */
	static String words(float[] d) {
		if (d == null) return "";
		String v = d[0] == Math.round(d[0]) ? String.valueOf(Math.round(d[0])) : String.valueOf(d[0]);
		int s = (int) d[1];
		return v + (s == METERS ? " m" : s == KILOMETERS ? " km" : s == MILES ? " mi" : s == FEET ? " ft" : " yd");
	}

	/** The unit switch: "km", "mi", else the car's setting (1 miles, 0 km) or the phone's own. */
	public static int units(String choice, int carSetting) {
		if ("km".equals(choice)) return UNITS_KM;
		if ("mi".equals(choice)) return UNITS_MI;
		if (carSetting == 1) return UNITS_MI;
		if (carSetting == 0) return UNITS_KM;
		return UNITS_PHONE;
	}
}
