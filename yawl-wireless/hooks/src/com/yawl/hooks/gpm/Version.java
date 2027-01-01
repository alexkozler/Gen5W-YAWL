package com.yawl.hooks.gpm;

import com.yawl.hooks.H265;
import com.yawl.hooks.Yawl;

import java.util.HashMap;
import java.util.Map;

/**
 * The version of Android Auto between the car and a phone. The car asks for one, and the phone answers with the newest it has,
 * before the car offers it anything. From then on a phone does as the version says that it was asked for, as far as it has it:
 * so every phone is asked for the newest, and what the car offers goes by the older of the two.
 * One phone app is known to turn down a version it does not have (Google Play services of 2018): it names its own all the
 * same, and leaves. That phone is asked for the version it named from then on, until it names a newer one.
 * A version is one number here, the major part above the minor one, a byte each; 0 is none.
 */
final class Version {
	private static final String SRC = "gpm";
	/** The newest one tried in a car. A phone may have newer ones, which nobody here knows. */
	private static final int NEWEST = 0x602;
	/** The phone's voices at 48 kHz come with it. */
	static final int FINER_VOICE = 0x106;

	/** What the phone that starts is asked for; 0: the factory's library asks for its own. */
	private static int asked;
	/** The phone that answered with an older version than asked for and has not gone on yet, and its version. */
	private static String phone;
	private static int older;
	/** What phones named that turned a version down, as far as this app has heard; 0: no more. The service keeps it over restarts. */
	private static final Map<String, Integer> named = new HashMap<String, Integer>();

	private Version() {}

	/** "5.1" as 0x501; 0 for what is no version. */
	static int parse(String s) {
		if (s == null || !s.matches("[1-9]\\d?\\.\\d\\d?")) return 0;
		int dot = s.indexOf('.');
		return Integer.parseInt(s.substring(0, dot)) << 8 | Integer.parseInt(s.substring(dot + 1));
	}

	static String text(int v) {
		return (v >> 8) + "." + (v & 255);
	}

	/** What this phone is to be asked for. */
	static synchronized int of(String id) {
		Integer had = named.get(id);
		int v = had != null ? had : parse(H265.version(id));
		return v == 0 ? NEWEST : Math.min(v, NEWEST);
	}

	/** This phone is about to be asked: for what, or 0 when the library is the factory's. */
	static synchronized int ask(String id) {
		older = 0;
		asked = Sync.ready() ? of(id) : 0;
		if (asked != 0) Yawl.step(SRC, "asks the phone for Android Auto " + text(asked) + (asked < NEWEST ? ", which it named when it turned a newer one down" : ""));
		return asked;
	}

	/** It answered. Returns the version that holds for both. */
	static synchronized int answered(String id, int v) {
		boolean again = asked != 0 && asked < NEWEST; // it turned the newest down before
		Yawl.ev("gpm.version", "phone=" + text(v) + (asked == 0 ? "" : " asked=" + text(asked)) + (again ? " refused=" + text(NEWEST) : ""));
		Yawl.step(SRC, "Android Auto " + text(v) + " on the phone");
		if (asked == 0) return v;
		phone = id;
		older = v < asked ? v : 0;
		if (again && v > asked) name(id, 0); // a newer app since
		return Math.min(v, asked);
	}

	/** The phone goes on: the version is fine with it. */
	static synchronized void taken() {
		older = 0;
	}

	/** The session is over. */
	static synchronized void stop() {
		int v = older;
		older = 0;
		if (v == 0 || Format.excused()) return;
		Yawl.step(SRC, "the phone turned Android Auto " + text(asked) + " down and named " + text(v) + ": it is asked for that from now on");
		name(phone, v);
		Gpm.anew();
	}

	private static void name(String id, int v) {
		named.put(id, v);
		H265.version(id, v == 0 ? null : text(v));
	}
}
