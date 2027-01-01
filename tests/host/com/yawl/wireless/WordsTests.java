package com.yawl.wireless;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What the app's Status and Settings pages say for the daemon's replies. */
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

	/** The rows of a session with these facts: the version's and the picture's as "value|tone|summary". */
	private static String[] of(String... kv) {
		Map<String, String> s = new HashMap<String, String>();
		for (int i = 0; i < kv.length; i += 2) s.put(kv[i], kv[i + 1]);
		String[] out = {"", "", ""};
		for (String[] r : Words.status(s, true)) {
			int at = r[0].equals("Phone") ? 0 : r[0].equals("Android Auto version") ? 1 : r[0].equals("Picture format") ? 2 : -1;
			if (at >= 0) out[at] = r[2] + "|" + r[3] + "|" + r[1];
		}
		return out;
	}

	private static String version(String asked, String answered, String refused) {
		return of("link", "Android Auto over Wi-Fi", "version-asked", asked, "version-answered", answered, "version-refused", refused)[1];
	}

	private static String picture(String link, String is, String not, String on) {
		return of("link", link, "picture", is, "picture-not", not, "h265-chosen", on)[2];
	}

	private static boolean cableToo(String link, String cable) {
		Map<String, String> s = new HashMap<String, String>();
		s.put("link", link);
		s.put("cable", cable);
		return Words.cableToo(s);
	}

	private static String noH265(String link, String asked, String answered, String refused) {
		Map<String, String> s = new HashMap<String, String>();
		s.put("link", link);
		s.put("version-asked", asked);
		s.put("version-answered", answered);
		s.put("version-refused", refused);
		return String.valueOf(Words.noH265(s));
	}

	/** When the switch for H.265 is greyed out. */
	private static void grey() {
		String AA = "Android Auto over USB", no = "null";
		check(noH265("idle", "", "", "").equals(no) && Words.noH265(new HashMap<String, String>()) == null, "H.265: nobody is here, or the service does not answer");
		for (String v : new String[] {"6.0", "6.1", "6.2", "6.3"}) check(noH265(AA, "6.2", v, "").equals(no), "H.265: a phone with " + v + " has it");
		for (String v : new String[] {"1.7", "4.3", "5.0", "5.1"}) check(noH265(AA, "6.2", v, "").startsWith("This phone runs Android Auto " + v + ", "), "H.265: not one with " + v);
		check(noH265(AA, "1.5", "1.5", "6.2").startsWith("This phone runs Android Auto 1.5, "), "H.265: nor one that turned 6.2 down");
		check(noH265("CarPlay over USB", "6.2", "5.0", "").equals(no) && noH265(AA, "", "1.7", "").equals(no), "H.265: CarPlay, or the factory's library: nothing to say here");
	}

	/** What a session runs with, and why that is not what Settings has. */
	private static void session() {
		String AA = "Android Auto over Wi-Fi", CP = "CarPlay over USB", next = " is set in Settings and starts when the phone connects next.";
		String[] r = of("link", AA, "phone", "Pixel 9 Pro");
		check(r[0].equals("Connected|good|Pixel 9 Pro: Android Auto over Wi-Fi."), "the phone by its name: " + r[0]);
		check(r[1].isEmpty() && r[2].startsWith("None yet|plain|"), "nothing known of the version, no picture yet: " + r[2]);
		r = of("link", AA, "phone", "Pixel 9 Pro", "cable", "yes");
		check(r[0].contains("Android Auto over Wi-Fi. It is plugged in too: Switch to cable ") && r[0].contains("internet over USB"), "plugged in too: what the button does, and that a phone's USB internet stops: " + r[0]);
		r = of("link", "CarPlay over Wi-Fi", "cable", "yes");
		check(r[0].contains("Switch to cable") && !r[0].contains("internet"), "the same for CarPlay: " + r[0]);
		check(cableToo(AA, "yes") && !cableToo(AA, "no") && !cableToo("idle", "yes") && !cableToo(AA, ""), "the button is there only then");
		r = of("link", CP, "picture", "265", "h265-chosen", "1");
		check(r[0].equals("Connected|good|CarPlay over USB.") && r[1].isEmpty() && r[2].equals("H.265|good|Set in Settings."), "CarPlay has no version row");
		r = of("link", "Waiting for CarPlay");
		check(r[0].startsWith("Waiting|plain|") && r[2].isEmpty(), "waiting is not connected");
		check(version("6.2", "6.2", "").equals("6.2|good|The newest the car asks for."), "the newest");
		check(version("6.2", "6.3", "").equals("6.2|good|The newest the car asks for."), "a phone with a newer one");
		check(version("6.2", "5.1", "").equals("5.1|good|The newest this phone has. The car asks for 6.2."), "an older phone");
		check(version("1.5", "1.5", "6.2").equals("1.5|good|This phone turned 6.2 down, so the car asks it for its own."), "one that turned the newest down");
		check(version("", "1.7", "").startsWith("Factory|warn|YAWL could not change "), "the factory's own version");
		check(picture(AA, "264", "", "0").equals("H.264|good|Set in Settings."), "H.264 as chosen");
		check(picture(AA, "264", "", "1").equals("H.264|warn|H.265" + next), "H.265 switched on during the session");
		check(picture(AA, "265", "", "0").equals("H.265|warn|H.264" + next), "and off");
		check(of("link", AA, "picture", "264", "picture-not", "version", "h265-chosen", "1", "version-asked", "6.2", "version-answered", "5.0")[2]
				.equals("H.264|good|This phone runs Android Auto 5.0, which only has H.264. H.265 needs 6.0 or newer."), "too old a phone for H.265");
		check(picture(AA, "264", "phone", "1").contains("went wrong with this phone before"), "a phone that H.265 went wrong with");
		check(picture(AA, "264", "car", "1").contains("could not be set up in the car"), "no decoder for it");
		check(picture(CP, "264", "picked", "1").equals("H.264|warn|The car offered H.265, and the phone picked H.264."), "the phone's pick");
		check(Words.older("5.1", "6.0") && Words.older("6.0", "6.2") && !Words.older("6.2", "6.2") && !Words.older("6.0", "1.7") && !Words.older("", "6.0"), "which version is older");
	}

	public static int run() {
		Map<String, String> s = new HashMap<String, String>();
		List<String> lines = Arrays.asList("version=0.1.0", "nemesis=1.17.4", "android=up", "hotspot=projection",
				"network=MyCar_1234", "client=off", "firewall=ok", "adb=off", "clash=none", "ev=absent");
		Words.pairs(lines, s);
		List<String[]> rows = Words.status(s, true);
		check("Up|good".equals(find(rows, "Projection hotspot")), "projection hotspot up shows good");
		check(find(rows, "Hotspot firewall") == null && find(rows, "Wireless ADB") == null && find(rows, "Address clash") == null && rows.size() == 3,
				"nothing to warn about: the phone, the hotspot and the service, no more");
		check("None|plain".equals(find(rows, "Phone")) && "Running|good".equals(find(rows, "YAWL Wireless service")), "no phone");
		s.put("firewall", "IPv4 refused, IPv6 ok");
		check("Problem|risk".equals(find(Words.status(s, true), "Hotspot firewall")), "a firewall that is not open does");
		s.put("firewall", "ok");
		session();
		grey();
		s.put("adb", "on");
		s.put("clash", "eth0 192.168.0.123");
		s.put("link", "Android Auto over Wi-Fi");
		check(find(Words.status(s, true), "Projection hotspot") == null, "a phone that projects over the hotspot: no row for it");
		s.put("link", "CarPlay over USB");
		check("Up|good".equals(find(Words.status(s, true), "Projection hotspot")), "one on the cable: the hotspot has its row");
		s.put("link", "idle");
		s.put("hotspot", "off");
		s.put("client", "on");
		rows = Words.status(s, true);
		check("On|warn".equals(find(rows, "Wireless ADB")), "Wireless ADB on warns");
		check("Check|risk".equals(find(rows, "Address clash")), "address clash is shown");
		check("Off|warn".equals(find(rows, "Projection hotspot")), "hotspot off warns");
		s.put("clash", "solved eth0 192.168.0.123");
		check("Solved|good".equals(find(Words.status(s, true), "Address clash")), "a clash put right says so");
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
		check(order.equals("factory 115 125 136 150 "), "CarPlay sizes: factory, then up: " + order);
		check(Words.section("cp.size").equals("CarPlay") && Words.section("aa.density").equals("Android Auto"), "each display size under its app");
		check("tbt".equals(Words.under("tbt.units")) && "aa.sync".equals(Words.under("aa.sync.ms")) && Words.under("tbt") == null
				&& Words.under("aa.fps") == null, "what does nothing without a switch goes under it");
		for (String k : new String[] {"drive.side", "aa.fps", "aa.h265", "aa.density", "cp.h265", "cp.size"})
			check(Words.setting(k)[1].length() <= 180, "a few words only for " + k + ": " + Words.setting(k)[1].length());
		check(Words.box(Words.setting("tbt")) && cp[1].contains("smaller"), "turn-by-turn is a checkbox; a higher CarPlay size is smaller");
		check(!Words.box(Words.setting("drive.side")) && Words.label(Words.setting("drive.side"), "car").equals("Same as the car")
				&& Words.section("drive.side").equals("Android Auto and CarPlay"), "the driver's side: the car's first, under both phones' heading");
		check(Words.box(Words.setting("cp.open")) && Words.section("cp.open").equals("CarPlay"), "opening CarPlay by itself is a checkbox under CarPlay");
		check(Words.box(Words.setting("cp.play")) && Words.section("cp.play").equals("CarPlay"), "its music is one too");
		check(Words.box(Words.setting("aa.h265")) && Words.section("aa.h265").equals(Words.section("aa.fps")),
				"the picture in H.265 is a checkbox under the same heading as the frame rate");
		check(Words.box(Words.setting("cp.h265")) && Words.section("cp.h265").equals("CarPlay"), "CarPlay's is one under CarPlay");
		check(Words.box(Words.setting("aa.sync")), "video with its sound is a checkbox");
		check(Words.setting("aa.sync.ms") != null && !Words.box(Words.setting("aa.sync.ms"))
				&& Words.section("aa.sync.ms").equals(Words.section("aa.sync")), "its correction is a row under the same heading");
		check(Words.setting("aa.sync.adjust") == null, "asking for the slider is on the correction's page");
		check(Words.shift("30").equals("Picture 0.03 s later") && Words.shift("-120").equals("Picture 0.12 s sooner")
				&& Words.shift("0").equals("No adjustment") && Words.shift("200").equals("Picture 0.20 s later"), "the correction in words");
		return failed;
	}
}
