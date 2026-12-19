package com.yawl.hooks.iap2;

/**
 * iAP2 parameters the way the factory's iAP2 library lays them out in a Parcel: a group is a count,
 * then per item its id, its type and its values. Pure Java, so the host tests can run it.
 */
final class Items {
	/** What a Parcel gives us. The hook wraps android.os.Parcel; the host tests use a list. */
	interface Src {
		int i();

		long l();

		String s();

		byte[] b();
	}

	/** Above this a count is garbage, not data: stop instead of reading on. */
	private static final int MAX = 4096;

	private Items() {}

	/** The first value of int parameter id at the top of a group, or def if it is not there. */
	static int intParam(Src in, int id, int def) {
		int n = in.i();
		if (n < 0 || n > MAX) return def;
		for (int k = 0; k < n; k++) {
			int pid = in.i();
			int type = in.i();
			if (isInt(type)) {
				int c = in.i();
				if (c < 0 || c > MAX) return def;
				int first = def;
				for (int j = 0; j < c; j++) {
					int v = in.i();
					if (j == 0) first = v;
				}
				if (pid == id && c > 0) return first;
			} else if (!skip(in, type)) {
				return def;
			}
		}
		return def;
	}

	static boolean isInt(int type) {
		return type == 0 || type == 1 || type == 2 || type == 4 || type == 5 || type == 6 || type == 8 || type == 9;
	}

	/** Reads past one item's values; false for a type we cannot step over. */
	static boolean skip(Src in, int type) {
		if (isInt(type)) return count(in, 0);
		switch (type) {
		case 3:
		case 7:
			return count(in, 1);
		case 10:
			return count(in, 2);
		case 11:
			in.b();
			return true;
		case 12:
			in.i();
			return true;
		case 13:
			int c = in.i();
			if (c < 0 || c > MAX) return false;
			for (int j = 0; j < c; j++) {
				if (!skipGroup(in)) return false;
			}
			return true;
		default:
			return false; // file descriptors and unknown types
		}
	}

	private static boolean count(Src in, int kind) {
		int c = in.i();
		if (c < 0 || c > MAX) return false;
		for (int j = 0; j < c; j++) {
			if (kind == 0) in.i();
			else if (kind == 1) in.l();
			else in.s();
		}
		return true;
	}

	private static boolean skipGroup(Src in) {
		int n = in.i();
		if (n < 0 || n > MAX) return false;
		for (int k = 0; k < n; k++) {
			in.i();
			if (!skip(in, in.i())) return false;
		}
		return true;
	}

	/** "x" -> x. Some Wi-Fi settings keep a network name or key in quotes; the phone wants it bare. */
	static String unquote(String s) {
		if (s != null && s.length() >= 2 && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"') {
			return s.substring(1, s.length() - 1);
		}
		return s;
	}

	/**
	 * The identification's Wi-Fi feature (the phone may ask for the car's network, the car may answer)
	 * for a session of component c: on for wireless CarPlay (4, 5). For any other session the factory
	 * switch decides; when the last session's on was ours, its value is put back from the switch
	 * ("t" or "T" on, anything else off: the factory default).
	 */
	static int wifiFeature(int used, int c, boolean ours, String sw) {
		if (c == 4 || c == 5) return 1;
		if (!ours) return used;
		return "t".equalsIgnoreCase(sw) ? 1 : 0;
	}

	static boolean empty(String s) {
		return s == null || s.length() == 0 || s.equals("\"\"");
	}
}
