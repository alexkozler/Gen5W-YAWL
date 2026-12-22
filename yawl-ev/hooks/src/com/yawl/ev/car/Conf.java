package com.yawl.ev.car;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/**
 * YAWL EV's switches, from the file YAWL Wireless's daemon keeps for them. It is read again
 * when it changed, so ask when the value is used.
 */
public final class Conf {
	static final String FILE = "/data/nemesis/yawl/ev.conf";
	private static Map<String, String> map;
	private static long stamp;

	private Conf() {}

	/** "1" is on; a missing file or key is the default. */
	public static boolean on(String key, boolean def) {
		String v = get(key, null);
		return v == null ? def : v.equals("1");
	}

	public static synchronized String get(String key, String def) {
		long t = new File(FILE).lastModified(); // 0 when there is none
		if (map == null || t != stamp) map = read(FILE);
		stamp = t;
		String v = map.get(key);
		return v == null ? def : v;
	}

	/** key=value lines; anything else is skipped. No file is no settings. */
	static Map<String, String> read(String path) {
		Map<String, String> m = new HashMap<String, String>();
		BufferedReader r = null;
		try {
			r = new BufferedReader(new InputStreamReader(new FileInputStream(path), "UTF-8"));
			for (String l; (l = r.readLine()) != null;) {
				int eq = l.indexOf('=');
				if (eq > 0) m.put(l.substring(0, eq).trim(), l.substring(eq + 1).trim());
			}
		} catch (IOException e) {
			// every switch at its default
		} finally {
			try {
				if (r != null) r.close();
			} catch (IOException e) {
				// read already
			}
		}
		return m;
	}
}
