package com.yawl.ev.gpm;

import java.io.File;
import java.util.Collections;
import java.util.Map;

/**
 * The owner's own values from the app's Expert page: key=number, key=x:y;x:y;... for a table, or
 * key=- for "do not send". A key that is not there is the car's value, or nothing. The app writes
 * the file; it is read again only when it changed, so a value applies with the car's next change.
 */
final class Expert {
	static final String FILE = "/data/data/com.yawl.ev/files/expert.conf";
	/** The most points one table may have. */
	static final int POINTS = 20;
	private static Expert last = new Expert(Collections.<String, String>emptyMap());
	private static long stamp, size;

	private final Map<String, String> map;

	Expert(Map<String, String> map) {
		this.map = map;
	}

	static synchronized Expert now() {
		File f = new File(FILE);
		long t = f.lastModified(), n = f.length(); // 0 and 0 when there is none
		if (t != stamp || n != size) {
			stamp = t;
			size = n;
			last = new Expert(Conf.read(FILE));
		}
		return last;
	}

	boolean off(String key) {
		return "-".equals(map.get(key));
	}

	/** The owner's number when it is within the limits, NaN when told not to send, else car (NaN for none). */
	double number(String key, double min, double max, double car) {
		String v = map.get(key);
		if (v == null) return car;
		if (v.equals("-")) return Double.NaN;
		double d = parse(v);
		return d >= min && d <= max ? d : car;
	}

	/** A table's points {x, y} by rising x, or null when there are none or one is out of the limits. */
	double[][] points(String key, double minX, double maxX, double minY, double maxY) {
		String v = map.get(key);
		if (v == null || v.length() == 0 || v.equals("-")) return null;
		String[] p = v.split(";");
		if (p.length > POINTS) return null;
		double[][] r = new double[p.length][];
		for (int i = 0; i < p.length; i++) {
			int at = p[i].indexOf(':');
			if (at <= 0) return null;
			double x = parse(p[i].substring(0, at)), y = parse(p[i].substring(at + 1));
			if (!(x >= minX && x <= maxX && y >= minY && y <= maxY) || i > 0 && x <= r[i - 1][0]) return null;
			r[i] = new double[] {x, y};
		}
		return r;
	}

	private static double parse(String s) {
		try {
			return Double.parseDouble(s);
		} catch (NumberFormatException e) {
			return Double.NaN;
		}
	}
}
