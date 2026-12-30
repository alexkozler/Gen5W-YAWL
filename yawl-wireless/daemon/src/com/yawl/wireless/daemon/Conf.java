package com.yawl.wireless.daemon;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One settings file, key=value per line, written whole through a temp file so a reader (a factory
 * app at start) never sees half of it. Only keys listed in the schema are kept, each with the
 * values it may take; the first value is the default.
 */
final class Conf {
	/** When a change applies: at once, when a phone connects next, or after a head unit restart. */
	static final List<String> APPLIES = Arrays.asList("live", "session", "restart");

	static final class Key {
		final String name, applies;
		final String[] values;

		Key(String name, String applies, String... values) {
			this.name = name;
			this.applies = applies;
			this.values = values;
		}

		/** A number from -most to most in steps of by; 0 is the default. */
		static Key number(String name, String applies, int most, int by) {
			String[] v = new String[2 * (most / by) + 1];
			for (int i = 1; i <= most / by; i++) {
				v[2 * i - 1] = Integer.toString(-i * by);
				v[2 * i] = Integer.toString(i * by);
			}
			v[0] = "0";
			return new Key(name, applies, v);
		}

		boolean allows(String v) {
			for (String s : values) if (s.equals(v)) return true;
			return false;
		}
	}

	private final String path;
	private final Map<String, Key> schema = new LinkedHashMap<String, Key>();
	private final Map<String, String> values = new LinkedHashMap<String, String>();

	Conf(String path, Key... keys) {
		this.path = path;
		for (Key k : keys) schema.put(k.name, k);
	}

	Key key(String name) {
		return schema.get(name);
	}

	Iterable<Key> keys() {
		return schema.values();
	}

	String get(String name) {
		String v = values.get(name);
		return v != null ? v : schema.get(name).values[0];
	}

	boolean on(String name) {
		return "1".equals(get(name));
	}

	void load() {
		values.clear();
		File f = new File(path);
		if (!f.exists()) return;
		try {
			BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
			try {
				for (String l; (l = r.readLine()) != null;) {
					int eq = l.indexOf('=');
					if (eq <= 0) continue;
					Key k = schema.get(l.substring(0, eq).trim());
					String v = l.substring(eq + 1).trim();
					if (k != null && k.allows(v)) values.put(k.name, v);
				}
			} finally {
				r.close();
			}
		} catch (Exception e) {
			Lg.w("conf", path + ": " + e);
		}
	}

	/** Returns null when stored, else why not. */
	String set(String name, String value) {
		Key k = schema.get(name);
		if (k == null) return "unknown setting " + name;
		if (!k.allows(value)) return name + " takes " + join(k.values);
		values.put(name, value);
		return save() ? null : "could not write " + path;
	}

	private boolean save() {
		StringBuilder sb = new StringBuilder();
		for (Key k : schema.values()) sb.append(k.name).append('=').append(get(k.name)).append('\n');
		File tmp = new File(path + ".tmp");
		try {
			FileOutputStream o = new FileOutputStream(tmp);
			try {
				o.write(sb.toString().getBytes("UTF-8"));
				o.getFD().sync();
			} finally {
				o.close();
			}
			tmp.setReadable(true, false);
			return tmp.renameTo(new File(path));
		} catch (Exception e) {
			Lg.e("conf", "save " + path + ": " + e);
			return false;
		}
	}

	static String join(String[] a) {
		StringBuilder sb = new StringBuilder();
		for (String s : a) sb.append(sb.length() > 0 ? "|" : "").append(s);
		return sb.toString();
	}
}
