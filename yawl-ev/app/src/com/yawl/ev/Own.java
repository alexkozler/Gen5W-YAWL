package com.yawl.ev;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The owner's own values, in this app's files: key=number, key=x:y;x:y;... for a table, key=- for "do
 * not send". Nothing for a key: the car's value, or none. The hook in the Android Auto receiver reads
 * the file when it changed.
 */
final class Own {
	static final String OFF = "-";
	/** As the hooks take. */
	static final int POINTS = 20;

	private final File file;
	private final Map<String, String> map = new TreeMap<String, String>();

	Own(Context c) {
		this(new File(c.getFilesDir(), "expert.conf"));
	}

	Own(File f) {
		file = f;
		try {
			BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
			try {
				for (String l; (l = r.readLine()) != null;) {
					int eq = l.indexOf('=');
					if (eq > 0) map.put(l.substring(0, eq), l.substring(eq + 1));
				}
			} finally {
				r.close();
			}
		} catch (IOException e) {
			// none yet
		}
	}

	/** null for nothing of the owner's. */
	String get(String key) {
		return map.get(key);
	}

	/** Saves value for key, null to take it away. False: not saved, and nothing changed. */
	boolean set(String key, String value) {
		String was = value == null ? map.remove(key) : map.put(key, value);
		if (save()) return true;
		if (was == null) map.remove(key);
		else map.put(key, was);
		return false;
	}

	/** Takes every value away but the mark that cleared the drive record. */
	boolean clear() {
		Map<String, String> was = new TreeMap<String, String>(map);
		map.keySet().retainAll(java.util.Collections.singleton(FORGET));
		if (save()) return true;
		map.putAll(was);
		return false;
	}

	/** Minute before which the drive record counts no more. */
	static final String FORGET = "forget";

	int count() {
		return map.size() - (map.containsKey(FORGET) ? 1 : 0);
	}

	/** Written beside and renamed, so the hook never reads half a file. */
	private boolean save() {
		File n = new File(file.getPath() + ".new");
		try {
			FileOutputStream o = new FileOutputStream(n);
			try {
				for (Map.Entry<String, String> e : map.entrySet()) o.write((e.getKey() + "=" + e.getValue() + "\n").getBytes("UTF-8"));
			} finally {
				o.close();
			}
			return n.setReadable(true, false) && n.renameTo(file);
		} catch (IOException e) {
			return false;
		}
	}

	/** {x, y} by rising x; empty for no table. */
	static List<double[]> points(String v) {
		List<double[]> r = new ArrayList<double[]>();
		if (v == null || v.equals(OFF) || v.length() == 0) return r;
		for (String p : v.split(";")) {
			String[] xy = p.split(":");
			try {
				r.add(new double[] {Double.parseDouble(xy[0]), Double.parseDouble(xy[1])});
			} catch (RuntimeException e) {
				// a point that is none
			}
		}
		return r;
	}

	/** As the file keeps it: exact enough to show a converted value as it was typed. */
	static String exact(double v) {
		return text(v, 6);
	}

	/** null for no points. */
	static String text(List<double[]> points) {
		StringBuilder b = new StringBuilder();
		for (double[] p : points) b.append(b.length() == 0 ? "" : ";").append(exact(p[0])).append(':').append(exact(p[1]));
		return b.length() == 0 ? null : b.toString();
	}

	/** A number as a person writes it: at most three places, no zeros at the end. */
	static String text(double v) {
		return text(v, 3);
	}

	private static String text(double v, int places) {
		BigDecimal d = new BigDecimal(v).setScale(places, BigDecimal.ROUND_HALF_UP);
		return d.signum() == 0 ? "0" : d.stripTrailingZeros().toPlainString();
	}

	/** The same for a page: with a real minus. */
	static String show(double v) {
		return text(v).replace('-', '−');
	}
}
