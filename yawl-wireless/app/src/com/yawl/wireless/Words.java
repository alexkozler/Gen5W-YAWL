package com.yawl.wireless;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What the pages say about the daemon's plain values. No Android here, so the host tests run it.
 * A row is {title, summary, value, tone}; tone is good, warn, risk or plain.
 */
final class Words {
	private Words() {}

	static List<String[]> status(Map<String, String> s, boolean reachable) {
		List<String[]> rows = new ArrayList<String[]>();
		if (!reachable) {
			rows.add(row("YAWL Wireless service",
					"Not answering. NEMESIS starts it again by itself; if this stays, open NEMESIS Manager, Logs, yawl.wireless.",
					"Stopped", "risk"));
			return rows;
		}
		rows.add(row("YAWL Wireless service", "Version " + get(s, "version") + " on NEMESIS " + get(s, "nemesis"),
				"Running", "good"));
		if ("starting".equals(s.get("android"))) {
			rows.add(row("Android", "The service waits for Android to finish starting.", "Starting", "warn"));
		}
		String link = get(s, "link");
		rows.add(link.equals("idle") || link.length() == 0 ? row("Phone", "No projection session.", "None", "plain")
				: row("Phone", link, "Connected", "good"));
		boolean client = "on".equals(s.get("client"));
		String hs = get(s, "hotspot"), net = get(s, "network");
		if (hs.equals("projection")) {
			rows.add(row("Projection hotspot", net.length() > 0 ? "Phones join " + net + "." : "Up.", "Up", "good"));
		} else if (hs.equals("owner")) {
			rows.add(row("Projection hotspot", "Your own hotspot is on instead. Turn it off for wireless CarPlay and Android Auto.",
					"Your hotspot", "warn"));
		} else if (hs.equals("starting")) {
			rows.add(row("Projection hotspot", "Coming up.", "Starting", "plain"));
		} else if (hs.equals("off")) {
			rows.add(row("Projection hotspot", client ? "Off while the unit uses Wi-Fi to join a network."
					: "Off. The service starts it while Wi-Fi is off.", "Off", "warn"));
		} else if (hs.equals("failed")) {
			rows.add(row("Projection hotspot", "The Wi-Fi chip did not start the hotspot. A restart of the head unit usually clears this.",
					"Failed", "risk"));
		} else if (hs.equals("no Wi-Fi")) {
			rows.add(row("Projection hotspot", "This unit has no Wi-Fi service, so only wired projection works.", "No Wi-Fi", "risk"));
		} else {
			rows.add(row("Projection hotspot", "Not known yet.", "Unknown", "plain"));
		}
		rows.add(client ? row("Wi-Fi", "Joined or joining a network. The projection hotspot cannot run at the same time.", "On", "warn")
				: row("Wi-Fi", "Off, so the hotspot can run.", "Off", "good"));
		String fw = get(s, "firewall");
		if (fw.equals("ok")) {
			rows.add(row("Hotspot firewall", "CarPlay and Android Auto can reach the unit over the hotspot.", "Open", "good"));
		} else if (fw.startsWith("waiting")) {
			rows.add(row("Hotspot firewall", "Set up once Android has started.", "Waiting", "plain"));
		} else {
			rows.add(row("Hotspot firewall", fw, "Problem", "risk"));
		}
		if ("on".equals(s.get("adb"))) {
			rows.add(row("Wireless ADB", "On: anyone on the hotspot can reach port 5555. Turn it off when you are done.", "On", "warn"));
		}
		String clash = get(s, "clash");
		if (clash.length() > 0 && !clash.equals("none")) {
			rows.add(row("Address clash", clash + " is in the hotspot's range, so phones may not connect. "
					+ "Network ADB in Engineering Mode does this: turn it off there.", "Check", "risk"));
		}
		rows.add("installed".equals(s.get("ev")) ? row("YAWL EV", "Installed.", "Installed", "good")
				: row("YAWL EV", "Not installed. Optional, for electric cars.", "Not installed", "plain"));
		return rows;
	}

	/** A switch the owner sees: {title, summary, then value and label pairs}; null for one shown elsewhere. */
	static String[] setting(String key) {
		if (key.equals("hotspot.recover")) {
			return new String[] {"Bring the hotspot back after Wi-Fi",
					"When joining a Wi-Fi network took the projection hotspot down, it comes back once Wi-Fi is off again.",
					"1", "On", "0", "Off"};
		}
		if (key.equals("tbt")) {
			return new String[] {"Turn-by-turn on the cluster and HUD",
					"The phone's directions from CarPlay or Android Auto on the instrument cluster and head-up display.",
					"0", "Off", "1", "On"};
		}
		if (key.equals("tbt.units")) {
			return new String[] {"Turn-by-turn distances", "Follow the car's setting, or always kilometers or miles.",
					"car", "As the car is set", "km", "Kilometers", "mi", "Miles"};
		}
		if (key.equals("tbt.round")) {
			return new String[] {"Round turn distances", "Meters and feet to the next turn in steps of 5 or 10, so the number "
					+ "changes less often. Kilometers and miles stay as they are.",
					"0", "As the phone says", "5", "Nearest 5", "10", "Nearest 10"};
		}
		if (key.equals("tbt.warnings")) {
			return new String[] {"Keep speed and camera warnings", "The car's own speed-limit and camera warnings stay on while the phone guides.",
					"1", "Keep", "0", "Hide"};
		}
		if (key.equals("aa.density")) {
			// Smallest first; the share is of the factory size, which holds for every picture size the phone picks
			return new String[] {"Android Auto display size", "How big Android Auto draws everything, set by the screen "
					+ "density (dpi) the car tells the phone: 240 at the factory. Lower fits more on the screen.",
					"160", "67% (160 dpi)", "180", "75% (180 dpi)", "200", "83% (200 dpi)", "220", "92% (220 dpi)",
					"factory", "Factory (240 dpi)", "260", "108% (260 dpi)", "280", "117% (280 dpi)"};
		}
		if (key.equals("aa.fps")) {
			return new String[] {"Android Auto frame rate", "Pictures a second the car asks the phone for: 60 at the factory. "
					+ "30 halves the work for the phone, the Wi-Fi and the car's decoder: less fluid, but it may be steadier.",
					"factory", "60 (factory)", "30", "30"};
		}
		if (key.equals("cp.size")) {
			// Bigger only: smaller would need a picture larger than the screen
			return new String[] {"CarPlay display size", "How big CarPlay draws everything. The car asks the iPhone for a "
					+ "smaller picture and fills the screen with it, so bigger is also a little softer.",
					"factory", "Factory", "115", "115%", "125", "125%", "136", "136%", "150", "150%"};
		}
		if (key.equals("cp.open")) {
			return new String[] {"Open CarPlay by itself",
					"CarPlay comes up on the screen when the iPhone connects, as Android Auto does: for the first phone in "
					+ "Device Connections, the only one connected, or the one picked there.",
					"1", "On", "0", "Off"};
		}
		if (key.equals("cp.play")) {
			return new String[] {"Resume music in CarPlay",
					"When the iPhone connects, its music goes on by itself if CarPlay had the sound last time. If you changed to "
					+ "the radio or another source during CarPlay, that stays. For the same phones as above.",
					"1", "On", "0", "Off"};
		}
		if (key.equals("log.level")) return null;
		return new String[] {key, "", "1", "On", "0", "Off"};
	}

	static final String[] LEVELS = {"error", "Errors", "warn", "Warnings", "info", "Normal", "debug", "Everything"};

	/** A switch: the values 1 and 0 only. The app shows it as a checkbox, ticked for 1. */
	static boolean box(String[] words) {
		return words.length == 6 && (words[2] + words[4]).matches("10|01");
	}

	/** The label of value in setting() words, or the value itself. */
	static String label(String[] words, String value) {
		for (int i = 2; i + 1 < words.length; i += 2) if (words[i].equals(value)) return words[i + 1];
		return value;
	}

	/** The heading a setting goes under. */
	static String section(String key) {
		if (key.startsWith("hotspot.")) return "Hotspot";
		if (key.equals("tbt") || key.startsWith("tbt.")) return "Turn-by-turn";
		if (key.equals("aa.density") || key.equals("cp.size")) return "Display size";
		if (key.startsWith("aa.")) return "Android Auto";
		if (key.startsWith("cp.")) return "CarPlay";
		return "Other";
	}

	/** "key=value|applies|a|b" lines into key -> {value, applies}. */
	static void settings(List<String> lines, Map<String, String[]> out) {
		for (String l : lines) {
			int eq = l.indexOf('=');
			if (eq <= 0) continue;
			String[] f = l.substring(eq + 1).split("\\|");
			if (f.length >= 2) out.put(l.substring(0, eq), new String[] {f[0], f[1]});
		}
	}

	static void pairs(List<String> lines, Map<String, String> out) {
		for (String l : lines) {
			int eq = l.indexOf('=');
			if (eq > 0) out.put(l.substring(0, eq), l.substring(eq + 1));
		}
	}

	private static String get(Map<String, String> s, String k) {
		String v = s.get(k);
		return v == null ? "" : v;
	}

	private static String[] row(String title, String summary, String value, String tone) {
		return new String[] {title, summary, value, tone};
	}
}
