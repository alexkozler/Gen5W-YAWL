package com.yawl.wireless.daemon;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the phones' traffic on the hotspot when another interface has an address in the hotspot's range
 * (Engineering Mode's network ADB puts eth0 on 192.168.0.123). Both then have a route for 192.168.0.0/24, and the
 * one that came first gets everything: with network ADB that is eth0, and what the car sends to the phone goes out
 * there.
 *
 * The other interface's route goes behind the hotspot's (a higher metric). What the car sends from that interface's
 * own address still takes the old way, by a rule and a table of its own, so ADB over it works on beside the
 * hotspot. Looked at when the firewall is; nothing is run while no other interface is in the range.
 *
 * It cannot help a phone that the hotspot gives that very address.
 */
final class Routes {
	private static final String TAG = "routes";
	private static final String NET = "192.168.0.0/24", HOTSPOT = "wlan0", METRIC = "100";
	/** Our rules' place, before the main table's (32766), and the first of our tables. */
	private static final int RULE = 9123, TABLE = 123;

	private final Firewall.Shell sh;
	private boolean mine = true; // we may have a rule there, also from before this start
	private String said = "";

	Routes(Firewall.Shell sh) {
		this.sh = sh;
	}

	/** Something of ours may be there to take back. */
	boolean mine() {
		return mine;
	}

	/** Puts the routes in order. True when the hotspot's comes first. */
	boolean check(String why) {
		boolean fine = false, moved = false;
		String others = "";
		for (int i = 0; i < 3 && !fine; i++) { // what was changed is read again
			String list = ip("route", "show");
			if (list == null) return say(false, "the routes cannot be read", why);
			fine = true;
			others = "";
			List<String> from = new ArrayList<String>();
			for (String l : list.split("\n")) {
				String[] w = l.trim().split("\\s+");
				String dev = after(w, "dev"), src = after(w, "src");
				if (!w[0].equals(NET) || dev.equals(HOTSPOT) || src.length() == 0) continue;
				if (!from.contains(src)) from.add(src);
				if (others.length() == 0) others = dev + " " + src;
				if (after(w, "metric").length() > 0) continue;
				fine = false;
				moved = true;
				// its own way first, so that nobody on it is cut off
				own(dev, src, TABLE + from.indexOf(src));
				ip("route", "add", NET, "dev", dev, "proto", "kernel", "scope", "link", "src", src, "metric", METRIC);
				ip("route", "del", NET, "dev", dev, "proto", "kernel", "scope", "link", "src", src); // the first of the two
			}
			forget(from);
		}
		if (others.length() == 0) return say(true, "", why);
		return say(fine, fine ? (moved ? "" : "still ") + "behind the hotspot: " + others : "cannot be put behind the hotspot: " + others, why);
	}

	/** Answers from this address leave by its own interface. */
	private void own(String dev, String src, int table) {
		String t = String.valueOf(table);
		ip("route", "add", NET, "dev", dev, "scope", "link", "src", src, "table", t);
		String rules = ip("rule", "show");
		if (rules == null || !rules.contains("from " + src + " lookup " + t)) {
			ip("rule", "add", "from", src, "lookup", t, "pref", String.valueOf(RULE));
		}
		mine = true;
	}

	/** Takes back our rules for addresses that are gone; their tables emptied themselves. */
	private void forget(List<String> from) {
		if (!mine) return;
		String rules = ip("rule", "show");
		if (rules == null) return;
		boolean left = false;
		for (String l : rules.split("\n")) {
			String[] w = l.trim().split("\\s+");
			if (!w[0].equals(RULE + ":")) continue;
			String src = after(w, "from");
			if (from.contains(src)) left = true;
			else ip("rule", "del", "from", src, "lookup", after(w, "lookup"), "pref", String.valueOf(RULE));
		}
		mine = left;
	}

	private boolean say(boolean fine, String what, String why) {
		String s = fine && what.startsWith("still ") ? what.substring(6) : what;
		if (!s.equals(said) && s.length() > 0) Lg.step(TAG, s + " (" + why + ")");
		said = s;
		return fine;
	}

	/** What ip said, or null when it failed. */
	private String ip(String... args) {
		String[] cmd = new String[args.length + 1];
		cmd[0] = "ip";
		System.arraycopy(args, 0, cmd, 1, args.length);
		Object[] r = sh.run(cmd);
		if (Sys.rc(r) == 0) return Sys.text(r);
		StringBuilder sb = new StringBuilder();
		for (String c : cmd) sb.append(c).append(' ');
		Lg.d(TAG, sb + "-> " + Sys.rc(r) + " " + Sys.text(r).trim());
		return null;
	}

	/** The word after this one, "" when it is not there. */
	private static String after(String[] w, String key) {
		for (int i = 1; i + 1 < w.length; i++) if (w[i].equals(key)) return w[i + 1];
		return "";
	}
}
