package com.yawl.ev;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * The owner's own values, in this app's files: key=number. Nothing for a key: the car's value, our preset or
 * none. The hook in the Android Auto receiver reads the file when it changed.
 */
final class Own {
	/** Not values: the minute before which the drive record counts no more, and whether what it says is sent. */
	static final String FORGET = "forget", LEARNED = "learned";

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
					if (eq > 0 && known(l.substring(0, eq))) map.put(l.substring(0, eq), l.substring(eq + 1));
				}
			} finally {
				r.close();
			}
		} catch (IOException e) {
			// none yet
		}
	}

	/** Older versions had more of them; those go with the next value saved. */
	private static boolean known(String key) {
		for (Spec s : Spec.ALL) if (s.key.equals(key)) return true;
		return key.equals(FORGET) || key.equals(LEARNED);
	}

	/** null for nothing of the owner's. */
	String get(String key) {
		return map.get(key);
	}

	/** NaN for nothing of the owner's, or nothing a number can be made of. */
	double number(String key) {
		try {
			return Double.parseDouble(map.get(key));
		} catch (RuntimeException e) {
			return Double.NaN;
		}
	}

	/** Saves value for key, null to take it away. False: not saved, and nothing changed. */
	boolean set(String key, String value) {
		String was = value == null ? map.remove(key) : map.put(key, value);
		if (save()) return true;
		if (was == null) map.remove(key);
		else map.put(key, was);
		return false;
	}

	/** Takes every value away; what is about the drive record stays. */
	boolean clear() {
		Map<String, String> was = new TreeMap<String, String>(map);
		map.keySet().retainAll(Arrays.asList(FORGET, LEARNED));
		if (save()) return true;
		map.putAll(was);
		return false;
	}

	int count() {
		return map.size() - (map.containsKey(FORGET) ? 1 : 0) - (map.containsKey(LEARNED) ? 1 : 0);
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

	/** As the file keeps it: exact enough to show a converted value as it was typed. */
	static String exact(double v) {
		return text(v, 6);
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
