package com.yawl.wireless;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What the app's Status and Features pages say for the daemon's replies. */
public final class WordsTests {
	private static int failed;

	private WordsTests() {}

	static void check(boolean ok, String what) {
		System.out.println((ok ? "ok   " : "FAIL ") + what);
		if (!ok) failed++;
	}

	static String find(List<String[]> rows, String title) {
		for (String[] r : rows) if (r[0].equals(title)) return r[2] + "|" + r[3];
		return null;
	}

	public static int run() {
		Map<String, String> s = new HashMap<String, String>();
		List<String> lines = Arrays.asList("version=0.1.0", "nemesis=1.17.4", "android=up", "hotspot=projection",
				"network=MyCar_1234", "client=off", "firewall=ok", "adb=off", "clash=none", "ev=absent");
		Words.pairs(lines, s);
		List<String[]> rows = Words.status(s, true);
		check("Up|good".equals(find(rows, "Projection hotspot")), "projection hotspot up shows good");
		check("Open|good".equals(find(rows, "Hotspot firewall")), "firewall ok shows open");
		check(find(rows, "Wireless ADB") == null && find(rows, "Address clash") == null, "nothing to warn about: no warning rows");
		s.put("adb", "on");
		s.put("clash", "eth0 192.168.0.123");
		s.put("hotspot", "off");
		s.put("client", "on");
		rows = Words.status(s, true);
		check("On|warn".equals(find(rows, "Wireless ADB")), "Wireless ADB on warns");
		check("Check|risk".equals(find(rows, "Address clash")), "address clash is shown");
		check("Off|warn".equals(find(rows, "Projection hotspot")), "hotspot off warns");
		rows = Words.status(new HashMap<String, String>(), false);
		check(rows.size() == 1 && "Stopped|risk".equals(find(rows, "YAWL Wireless service")), "no daemon: one row");
		Map<String, String[]> set = new LinkedHashMap<String, String[]>();
		Words.settings(new ArrayList<String>(Arrays.asList("log.level=info|live|info|warn|error|debug",
				"hotspot.recover=0|live|1|0")), set);
		check(set.get("hotspot.recover")[0].equals("0") && set.get("log.level")[1].equals("live"), "settings lines parsed");
		check(Words.setting("log.level") == null, "log level lives on the Logs page");
		String[] d = Words.setting("aa.density");
		String order = "";
		for (int i = 2; i < d.length; i += 2) order += d[i] + " ";
		check(order.equals("160 180 200 220 factory 260 280 "), "display sizes smallest first, factory between: " + order);
		check(d[11].startsWith("Factory (240") && d[7].startsWith("83%"), "display size choices say factory and share");
		String[] cp = Words.setting("cp.size");
		order = "";
		for (int i = 2; i < cp.length; i += 2) order += cp[i] + " ";
		check(order.equals("factory 115 125 136 150 "), "CarPlay sizes: factory, then bigger: " + order);
		check(Words.section("cp.size").equals(Words.section("aa.density")), "both display sizes under one heading");
		check(Words.box(Words.setting("cp.open")) && Words.section("cp.open").equals("CarPlay"), "opening CarPlay by itself is a checkbox under CarPlay");
		check(Words.box(Words.setting("cp.play")) && Words.section("cp.play").equals("CarPlay"), "its music is one too");
		return failed;
	}
}
