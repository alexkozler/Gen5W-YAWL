package com.yawl.wireless.daemon;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Lets CarPlay and Android Auto in over the hotspot. Some images' own firewall opens their ports
 * only on the wired link. Our rules sit in chain YAWL_HOTSPOT, reached from the top of INPUT for wlan0.
 *
 * Checked at boot, when the hotspot comes up, when a phone joins it, after a wake, and on demand:
 * the moments a phone is about to come through. No timer. A check reads two listings per IP
 * version; rules are only written when something is missing. Writes wait for
 * Android's start (netd writes then, and 4.4's iptables has no lock) and for the factory's own
 * firewall service to finish loading, and retry while iptables says it is busy.
 */
final class Firewall {
	private static final String TAG = "firewall";
	static final String CHAIN = "YAWL_HOTSPOT";
	static final String[] TCP4 = {"5000:5001", "5020", "5353", "6000:6003", "6011", "6020", "6030", "7000", "40515"};
	static final String[] UDP4 = {"5000:5001", "5020", "5353", "6000:6003", "6011", "6020", "6030", "7000"};
	static final String[] ALL6 = {"5000:5001", "5020", "5353", "6000:6003", "6011", "6020", "6030", "6031", "7000"};
	static final String NET4 = "192.168.0.0/24", NET6 = "fe80::/10";
	/** cableOnly: a phone on the hotspot is refused CarPlay's port, and does not hear the car offer it (Bonjour). */
	private static final String[] NO_CARPLAY = {"-p", "tcp", "--dport", "7000", "-j", "REJECT", "--reject-with", "tcp-reset"};
	private static final String[] NO_OFFER = {"-o", "wlan0", "-p", "udp", "--dport", "5353", "-j", "DROP"};

	interface Shell {
		Object[] run(String... cmd);
	}

	private final Core core;
	private final Shell sh;
	private String state = "waiting for Android";
	private boolean noV6, cableOnly;
	private int waits;

	Firewall(Core core, Shell sh) {
		this.core = core;
		this.sh = sh;
	}

	String state() {
		return state;
	}

	void check(String why) {
		if (core != null) {
			String svc = Sys.prop("init.svc.iptrules");
			// it loads in a few seconds; one that never ends must not keep ours out (30 s at most)
			if ((svc.equals("running") || svc.equals("restarting")) && waits++ < 15) {
				Lg.d(TAG, "factory firewall loading; again in 2 s");
				core.later(2000, new Runnable() {
					@Override
					public void run() {
						check("factory firewall done");
					}
				});
				return;
			}
			waits = 0;
		}
		boolean adb = adbOn();
		String s4 = ensure(4, adb);
		String s6 = noV6 ? "ok" : ensure(6, adb);
		String was = state;
		boolean fine = (s4.equals("ok") || s4.equals("repaired")) && (s6.equals("ok") || s6.equals("repaired"));
		state = fine ? "ok" : "IPv4 " + s4 + ", IPv6 " + s6;
		if (!state.equals(was) || s4.equals("repaired") || s6.equals("repaired")) {
			Lg.step(TAG, "IPv4 " + s4 + ", IPv6 " + s6 + " (" + why + ")");
		} else {
			Lg.d(TAG, "rules " + state + " (" + why + ")");
		}
	}

	/**
	 * CarPlay is to come over the cable (on): an iPhone that is on the hotspot too would take that. Two rules put in
	 * front, not the whole list again: they are there before the car offers CarPlay.
	 */
	void cableOnly(boolean on) {
		if (on == cableOnly) return;
		cableOnly = on;
		boolean ok = true;
		for (String bin : noV6 ? new String[] {"iptables"} : new String[] {"iptables", "ip6tables"}) {
			ok &= on ? ipt(rule(bin, "-I", CHAIN, NO_CARPLAY)) & ipt(rule(bin, "-I", "OUTPUT", NO_OFFER)) : opened(bin);
		}
		Lg.step(TAG, (on ? "CarPlay only over the cable for now" : "CarPlay over the hotspot again") + (ok ? "" : " (not every rule was written)"));
	}

	private boolean opened(String bin) {
		return ipt(rule(bin, "-D", CHAIN, NO_CARPLAY)) & ipt(rule(bin, "-D", "OUTPUT", NO_OFFER));
	}

	/** The whole command; one that is put in goes first. */
	private static String[] rule(String bin, String op, String chain, String[] r) {
		List<String> cmd = new ArrayList<String>(Arrays.asList(bin, op, chain));
		if (op.equals("-I")) cmd.add("1");
		cmd.addAll(Arrays.asList(r));
		return cmd.toArray(new String[0]);
	}

	/** "ok", "repaired" or what went wrong. */
	String ensure(int v, boolean adb) {
		List<String[]> want = rules(v, adb);
		String bin = v == 4 ? "iptables" : "ip6tables";
		Object[] input = sh.run(bin, "-S", "INPUT");
		if (Sys.rc(input) != 0) {
			if (v == 6) {
				noV6 = true;
				Lg.i(TAG, "no IPv6 firewall on this unit");
				return "ok";
			}
			return "unreadable";
		}
		Object[] chain = sh.run(bin, "-S", CHAIN);
		if (Sys.rc(chain) == 0 && count(Sys.text(chain), "-A " + CHAIN + " ") == want.size() + (cableOnly ? 1 : 0)
				&& firstRule(Sys.text(input)).equals(jump())) {
			return "ok";
		}
		Lg.i(TAG, "IPv" + v + ": rules missing, writing " + want.size());
		ipt(bin, "-N", CHAIN); // fails harmlessly when it is there
		if (!ipt(bin, "-F", CHAIN)) return "busy";
		int failed = 0;
		for (String[] r : want) if (!ipt(rule(bin, "-A", CHAIN, r))) failed++;
		// also what a service that was stopped in the middle left behind
		if (cableOnly) ipt(rule(bin, "-I", CHAIN, NO_CARPLAY));
		else ipt(rule(bin, "-D", "OUTPUT", NO_OFFER));
		for (int i = 0; i < 5 && ipt(bin, "-D", "INPUT", "-i", "wlan0", "-j", CHAIN); i++) {
			// drop every jump so exactly one ends up first
		}
		if (!ipt(bin, "-I", "INPUT", "1", "-i", "wlan0", "-j", CHAIN)) return "no jump";
		return failed == 0 ? "repaired" : failed + " rules failed";
	}

	/** The rules after "-A YAWL_HOTSPOT", IPv4 or IPv6. Either side may listen, so dport and sport. */
	static List<String[]> rules(int v, boolean adb) {
		List<String[]> out = new ArrayList<String[]>();
		out.add(new String[] {"-m", "state", "--state", "ESTABLISHED,RELATED", "-j", "ACCEPT"});
		String net = v == 4 ? NET4 : NET6;
		if (v == 6) out.add(new String[] {"-s", net, "-p", "icmpv6", "-j", "ACCEPT"});
		String[][] sets = v == 4 ? new String[][] {TCP4, UDP4} : new String[][] {ALL6, ALL6};
		String[] protos = {"tcp", "udp"};
		for (int p = 0; p < 2; p++) {
			for (String port : sets[p]) {
				out.add(new String[] {"-s", net, "-p", protos[p], "--dport", port, "-j", "ACCEPT"});
				out.add(new String[] {"-s", net, "-p", protos[p], "--sport", port, "-j", "ACCEPT"});
			}
		}
		if (adb) out.add(new String[] {"-p", "tcp", "--dport", "5555", "-j", "ACCEPT"});
		return out;
	}

	static String jump() {
		return "-A INPUT -i wlan0 -j " + CHAIN;
	}

	static String firstRule(String listing) {
		for (String l : listing.split("\n")) if (l.startsWith("-A ")) return l.trim();
		return "";
	}

	static int count(String listing, String prefix) {
		int n = 0;
		for (String l : listing.split("\n")) if (l.startsWith(prefix)) n++;
		return n;
	}

	/** Wireless ADB on: NEMESIS's own rule (persist switch first, else a port set by hand). */
	static boolean adbOn() {
		String p = Sys.prop("persist.service.adb.tcp.enable");
		if (p.equals("1")) return true;
		if (p.equals("0")) return false;
		try {
			return Integer.parseInt(Sys.prop("service.adb.tcp.port")) > 0;
		} catch (NumberFormatException e) {
			return false;
		}
	}

	/** iptables, again while netd holds the table (exit 4 or "Try again"), at most 6 tries. */
	private boolean ipt(String... cmd) {
		for (int i = 0; i < 6; i++) {
			Object[] r = sh.run(cmd);
			if (Sys.rc(r) == 0) return true;
			String t = Sys.text(r);
			if (Sys.rc(r) != 4 && !t.contains("Try again") && !t.contains("temporarily unavailable")) {
				Lg.d(TAG, join(cmd) + ": " + t.trim());
				return false;
			}
			try {
				Thread.sleep(200);
			} catch (InterruptedException e) {
				return false;
			}
		}
		Lg.w(TAG, join(cmd) + ": iptables stayed busy");
		return false;
	}

	private static String join(String[] a) {
		StringBuilder sb = new StringBuilder();
		for (String s : a) sb.append(sb.length() > 0 ? " " : "").append(s);
		return sb.toString();
	}
}
