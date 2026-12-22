package com.yawl.hooks.proj;

/** Text for the factory projection app's popups. No Android here, so it is tested on the PC. */
public final class Text {
	private Text() {}

	/**
	 * Puts two phone names into a popup line. The factory replaces "1%s" and "2%s", but its text
	 * has plain "%s" twice, so the popup showed "[%s]". Takes either form, and "%1$s"/"%2$s".
	 */
	public static String names(String text, String first, String second) {
		if (text == null) return null;
		if (first == null) first = "";
		if (second == null) second = "";
		if (text.contains("1%s") || text.contains("2%s")) return text.replace("1%s", first).replace("2%s", second);
		if (text.contains("%1$s") || text.contains("%2$s")) return text.replace("%1$s", first).replace("%2$s", second);
		int a = text.indexOf("%s");
		if (a < 0) return text;
		String rest = text.substring(a + 2);
		int b = rest.indexOf("%s");
		if (b >= 0) rest = rest.substring(0, b) + second + rest.substring(b + 2);
		return text.substring(0, a) + first + rest;
	}

	/** One word for an event line: no spaces, "-" for nothing. */
	public static String word(String s) {
		if (s == null || s.length() == 0) return "-";
		return s.replace(' ', '_');
	}

	/** The daemon's Bluetooth profile commands, run through the factory's connection manager. */
	public static boolean profileCommand(String what) {
		return "bt-connect".equals(what) || "bt-disconnect".equals(what) || "hf".equals(what) || "hf-off".equals(what)
				|| "media".equals(what) || "media-off".equals(what) || "bt-auto".equals(what) || "bt-aa".equals(what);
	}

	/** Phone kind from the factory's type number. */
	public static String kind(int type) {
		return type == 1 ? "cp" : type == 2 ? "aa" : "type" + type;
	}

	/** Link from the factory's transfer number. */
	public static String via(int transfer) {
		return transfer == 0 ? "usb" : transfer == 1 ? "wifi" : "via" + transfer;
	}

	/** Same address or serial, ignoring case; nothing and empty are the same. */
	public static boolean same(String a, String b) {
		if (a == null) a = "";
		if (b == null) b = "";
		return a.equalsIgnoreCase(b);
	}
}
