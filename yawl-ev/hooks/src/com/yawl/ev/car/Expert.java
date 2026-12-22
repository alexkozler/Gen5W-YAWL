package com.yawl.ev.car;

import java.io.File;
import java.util.Collections;
import java.util.Map;

/**
 * The owner's own values from the app's Expert page: key=number. A key that is not there, or one out of its
 * limits, is the car's value, our preset or nothing. The app writes the file; it is read again only when it
 * changed, so a value applies with the car's next change.
 */
public final class Expert {
	static final String FILE = "/data/data/com.yawl.ev/files/expert.conf";
	/** Nothing of the owner's: what the car alone gives. */
	public static final Expert NONE = new Expert(Collections.<String, String>emptyMap());
	/**
	 * The long-range Ioniq 5, EV6 and GV60 (72.6-77.4 kWh): weight with a driver (kg, between the rear-
	 * and all-wheel-drive versions), peak motor power of the rear-drive version (W) and fastest DC
	 * charging (W), public figures, rounded. Other batteries get these only from the Expert page.
	 */
	static final int[] LONG_RANGE = {2100, 168000, 235000};
	private static Expert last = NONE;
	private static long stamp, size;

	private final Map<String, String> map;

	public Expert(Map<String, String> map) {
		this.map = map;
	}

	public static synchronized Expert now() {
		File f = new File(FILE);
		long t = f.lastModified(), n = f.length(); // 0 and 0 when there is none
		if (t != stamp || n != size) {
			stamp = t;
			size = n;
			last = new Expert(Conf.read(FILE));
		}
		return last;
	}

	/** What was learned from the drives goes to the phone too, unless the owner switched it off. */
	public boolean learned() {
		return !"0".equals(map.get("learned"));
	}

	/** The owner's number when it is within the limits, else car (NaN for none). */
	public double number(String key, double min, double max, double car) {
		String v = map.get(key);
		if (v == null) return car;
		double d = parse(v);
		return d >= min && d <= max ? d : car;
	}

	/** {weight kg, motor W, charging W} for a battery of this size as new, or null when it is not one we know. */
	public static int[] known(long sizeWh) {
		return sizeWh >= 72000 && sizeWh <= 78000 ? LONG_RANGE : null;
	}

	/** The owner's weight for the car, else ours for a battery we know, else NaN. */
	public double mass(long sizeWh) {
		int[] car = known(sizeWh);
		return number("mass", 500, 6000, car == null ? Double.NaN : car[0]);
	}

	/** The most the car takes at a fast charger, in kW: the owner's, else ours for a battery we know, else NaN. */
	public double fastest(long sizeWh) {
		int[] car = known(sizeWh);
		return number("charge_kw", 3, 1000, car == null ? Double.NaN : car[2] / 1000.0);
	}

	private static double parse(String s) {
		try {
			return Double.parseDouble(s);
		} catch (NumberFormatException e) {
			return Double.NaN;
		}
	}
}
