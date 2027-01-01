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

	/** The Status page: the phone and what its session runs with, the way to it, then what needs a look; what is simply fine has no row. */
	static List<String[]> status(Map<String, String> s, boolean reachable) {
		List<String[]> rows = new ArrayList<String[]>();
		if (!reachable) {
			rows.add(row("YAWL Wireless service",
					"Not answering. NEMESIS starts it again by itself; if this stays, open NEMESIS Manager, Logs, yawl.wireless.",
					"Stopped", "risk"));
			return rows;
		}
		boolean starting = "starting".equals(s.get("android"));
		if (starting) rows.add(row("Android", "The service waits for Android to finish starting.", "Starting", "warn"));
		session(s, rows);
		boolean client = "on".equals(s.get("client"));
		String hs = get(s, "hotspot"), net = get(s, "network");
		if (hs.equals("projection")) {
			// a phone that projects over it says as much
			if (!projects(s) || !get(s, "link").endsWith("Wi-Fi")) rows.add(row("Projection hotspot", net.length() > 0 ? "Phones join " + net + "." : "Up.", "Up", "good"));
		} else if (hs.equals("owner")) {
			rows.add(row("Projection hotspot", "Your own hotspot is on instead. Turn it off for wireless CarPlay and Android Auto.",
					"Your hotspot", "warn"));
		} else if (hs.equals("starting")) {
			rows.add(row("Projection hotspot", "Coming up.", "Starting", "plain"));
		} else if (hs.equals("off")) {
			rows.add(row("Projection hotspot", client ? "Off while the car's Wi-Fi joins a network: only one of the two can run."
					: "Off. It comes back once the car's Wi-Fi settings have closed, and when the car starts.", "Off", "warn"));
		} else if (hs.equals("failed")) {
			rows.add(row("Projection hotspot", "The Wi-Fi chip did not start the hotspot. A restart of the head unit usually clears this.",
					"Failed", "risk"));
		} else if (hs.equals("no Wi-Fi")) {
			rows.add(row("Projection hotspot", "This unit has no Wi-Fi service, so only wired projection works.", "No Wi-Fi", "risk"));
		} else {
			rows.add(row("Projection hotspot", "Not known yet.", "Unknown", "plain"));
		}
		String fw = get(s, "firewall");
		if (!fw.equals("ok") && !fw.startsWith("waiting")) {
			rows.add(row("Hotspot firewall", "Phones may not get through: " + fw + ".", "Problem", "risk"));
		}
		if ("on".equals(s.get("adb"))) {
			rows.add(row("Wireless ADB", "On: anyone on the hotspot can reach port 5555. Turn it off when you are done.", "On", "warn"));
		}
		String clash = get(s, "clash");
		if (clash.startsWith("solved ")) {
			rows.add(row("Address clash", clash.substring(7) + " is in the hotspot's range. Phones stay on the hotspot, and "
					+ "network ADB works beside it.", "Solved", "good"));
		} else if (clash.length() > 0 && !clash.equals("none")) {
			rows.add(row("Address clash", clash + " is in the hotspot's range, so phones may not connect. "
					+ "Network ADB in Engineering Mode does this: turn it off there.", "Check", "risk"));
		}
		rows.add(row("YAWL Wireless service", "Version " + get(s, "version") + (starting ? "" : " on NEMESIS " + get(s, "nemesis"))
				+ ("installed".equals(s.get("ev")) ? ", with YAWL EV." : "."), "Running", "good"));
		return rows;
	}

	/** Whether a phone projects now. */
	static boolean projects(Map<String, String> s) {
		return aa(s) || get(s, "link").startsWith("CarPlay");
	}

	/** Whether it projects over Wi-Fi while it is on the cable. */
	static boolean cableToo(Map<String, String> s) {
		return projects(s) && get(s, "cable").equals("yes");
	}

	private static boolean aa(Map<String, String> s) {
		return get(s, "link").startsWith("Android Auto");
	}

	private static void session(Map<String, String> s, List<String[]> rows) {
		String link = get(s, "link"), phone = get(s, "phone");
		if (!projects(s)) {
			rows.add(link.startsWith("Waiting") ? row("Phone", "An iPhone is here over Bluetooth. CarPlay has not started.", "Waiting", "plain")
					: row("Phone", "No phone is connected.", "None", "plain"));
			return;
		}
		rows.add(row("Phone", (phone.length() > 0 ? phone + ": " : "") + link + "." + (!cableToo(s) ? "" : !aa(s) ? CABLE : CABLE + TETHER), "Connected", "good"));
		if (aa(s) && get(s, "version-answered").length() > 0) rows.add(version(s));
		rows.add(picture(s));
	}

	private static final String CABLE = " It is plugged in too: Switch to cable moves it over, the screen is gone for a few seconds.",
			TETHER = " If the phone shares its internet over USB, that stops.";
	private static final String NEXT = " is set in Settings and starts when the phone connects next.";

	/** The version of Android Auto in use: the older of what the car asked for and what the phone has. */
	private static String[] version(Map<String, String> s) {
		String asked = get(s, "version-asked"), answered = get(s, "version-answered"), refused = get(s, "version-refused"), why;
		if (asked.length() == 0) {
			return row("Android Auto version", "YAWL could not change the car's Android Auto, so it asks for its own. Logs has the reason.", "Factory", "warn");
		}
		if (refused.length() > 0) why = "This phone turned " + refused + " down, so the car asks it for its own.";
		else if (older(answered, asked)) why = "The newest this phone has. The car asks for " + asked + ".";
		else why = "The newest the car asks for.";
		return row("Android Auto version", why, runs(s), "good");
	}

	private static String runs(Map<String, String> s) {
		String asked = get(s, "version-asked"), answered = get(s, "version-answered");
		return older(answered, asked) ? answered : asked;
	}

	/** The format of the picture on the screen, and why it is not the chosen one. */
	private static String[] picture(Map<String, String> s) {
		String is = get(s, "picture"), not = get(s, "picture-not");
		boolean wanted = get(s, "h265-chosen").equals("1");
		if (is.length() == 0) return row("Picture format", "The phone has not sent one yet.", "None yet", "plain");
		boolean h265 = is.equals("265");
		String name = h265 ? "H.265" : "H.264";
		if (h265 == wanted) return row("Picture format", "Set in Settings.", name, "good");
		String why = noH265(s);
		if (why != null && !h265) return row("Picture format", why, name, "good"); // as Settings has it
		if (h265) why = "H.264" + NEXT;
		else if (not.equals("phone")) why = "H.265 went wrong with this phone before, so it gets H.264. To try again, turn H.265 off and on in Settings.";
		else if (not.equals("car")) why = "H.265 is on in Settings, but could not be set up in the car. Logs has the reason.";
		else if (not.equals("picked")) why = "The car offered H.265, and the phone picked H.264.";
		else why = "H.265" + NEXT;
		return row("Picture format", why, name, "warn");
	}

	/** The first version of Android Auto with H.265. */
	static final String H265_FROM = "6.0";

	/** Why the phone that is here (s: the status) has no H.265 in Android Auto, so that its picture is H.264; null: it can have it. */
	static String noH265(Map<String, String> s) {
		String v = aa(s) ? runs(s) : "";
		return older(v, H265_FROM) ? "This phone runs Android Auto " + v + ", which only has H.264. H.265 needs " + H265_FROM + " or newer." : null;
	}

	/** Whether version a ("5.1") comes before b. */
	static boolean older(String a, String b) {
		String[] x = a.split("\\."), y = b.split("\\.");
		try {
			int d = Integer.parseInt(x[0]) - Integer.parseInt(y[0]);
			return d != 0 ? d < 0 : Integer.parseInt(x[1]) < Integer.parseInt(y[1]);
		} catch (RuntimeException e) {
			return false; // not a version
		}
	}

	/** A switch the owner sees: {title, summary, then value and label pairs}; null for one shown elsewhere. */
	static String[] setting(String key) {
		if (key.equals("hotspot.recover")) {
			return new String[] {"Bring the hotspot back after Wi-Fi",
					"The projection hotspot comes back once Wi-Fi is off again, or once the car's Wi-Fi settings have closed. "
							+ "Wi-Fi that was left on goes off when the car starts.",
					"1", "On", "0", "Off"};
		}
		if (key.equals("drive.side")) {
			return new String[] {"Driver's side", "The side of the screen where Android Auto and CarPlay put their controls.",
					"car", "Same as the car", "left", "Left", "right", "Right"};
		}
		if (key.equals("tbt")) {
			return new String[] {"Turn-by-turn on the cluster and HUD",
					"The phone's directions, from CarPlay or Android Auto.",
					"1", "On", "0", "Off"};
		}
		if (key.equals("tbt.units")) {
			return new String[] {"Turn-by-turn distances", "In the car's own units, or always in kilometers or miles.",
					"car", "Same as the car", "km", "Kilometers", "mi", "Miles"};
		}
		if (key.equals("tbt.round")) {
			return new String[] {"Round turn distances", "Meters and feet in steps of 5 or 10, so the number changes less often.",
					"0", "Off", "5", "Nearest 5", "10", "Nearest 10"};
		}
		if (key.equals("tbt.warnings")) {
			return new String[] {"Keep speed and camera warnings", "The car's own speed-limit and camera warnings stay on while the phone guides.",
					"1", "Keep", "0", "Hide"};
		}
		if (key.equals("aa.density")) {
			// Smallest first; the share is of the factory size, which holds for every picture size the phone picks
			return new String[] {"Android Auto display size", "How big Android Auto draws everything. Lower fits more on the screen.",
					"160", "67% (160 dpi)", "180", "75% (180 dpi)", "200", "83% (200 dpi)", "220", "92% (220 dpi)",
					"factory", "Factory (240 dpi)", "260", "108% (260 dpi)", "280", "117% (280 dpi)"};
		}
		if (key.equals("aa.fps")) {
			return new String[] {"Android Auto frame rate limit", "The most pictures a second the phone may send, not a promise. "
					+ "A locked phone may send only about 30 while its always-on display is on.",
					"factory", "Up to 60 (factory)", "30", "Up to 30"};
		}
		if (key.equals("aa.h265")) {
			return new String[] {"Android Auto picture in H.265", "In place of H.264. A phone it goes wrong with gets H.264 from then on; "
					+ "turning this off and on tries again. Status shows what is in use.",
					"1", "On", "0", "Off"};
		}
		if (key.equals("aa.sync")) {
			return new String[] {"Android Auto video with its sound", "While parked, the picture of a video such as YouTube's waits "
					+ "for its sound. After a touch it takes about 5 seconds to be in step again.",
					"1", "On", "0", "Off"};
		}
		if (key.equals("aa.sync.ms")) {
			// Its values are numbers: shift()
			return new String[] {"Adjust picture and sound", "A slider over the video, if its sound still comes too late or too early."};
		}
		if (key.equals("cp.size")) {
			// One way only: the other would need a picture larger than the screen
			return new String[] {"CarPlay display size", "A higher percentage makes CarPlay's icons and text smaller. The picture gets a little softer.",
					"factory", "Factory", "115", "115%", "125", "125%", "136", "136%", "150", "150%"};
		}
		if (key.equals("cp.h265")) {
			return new String[] {"CarPlay picture in H.265", "Offered beside H.264, and the iPhone picks. An iPhone it goes wrong with gets "
					+ "H.264 from then on; turning this off and on tries again. Status shows what is in use.",
					"1", "On", "0", "Off"};
		}
		if (key.equals("cp.open")) {
			return new String[] {"Open CarPlay by itself",
					"When the iPhone connects, as Android Auto does: for the first phone in Device Connections, the only one "
					+ "connected, or the one picked there.",
					"1", "On", "0", "Off"};
		}
		if (key.equals("cp.play")) {
			return new String[] {"Resume music in CarPlay",
					"When the iPhone connects, if CarPlay had the sound last time. A change to the radio or another source stays.",
					"1", "On", "0", "Off"};
		}
		if (key.equals("log.level") || key.equals("aa.sync.adjust")) return null;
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

	/** The picture's correction in ms, as the slider over the video says it (Adjust in the hooks). */
	static String shift(String ms) {
		int v;
		try {
			v = Integer.parseInt(ms);
		} catch (NumberFormatException e) {
			return ms;
		}
		int hundredths = Math.abs(v) / 10;
		return v == 0 ? "No adjustment"
				: "Picture " + hundredths / 100 + "." + hundredths / 10 % 10 + hundredths % 10 + " s " + (v > 0 ? "later" : "sooner");
	}

	/** The switch without which this one does nothing: its row shows only while that is on. Null for none. */
	static String under(String key) {
		return key.startsWith("tbt.") ? "tbt" : key.startsWith("aa.sync.") ? "aa.sync" : null;
	}

	/** The heading a setting goes under. */
	static String section(String key) {
		if (key.startsWith("hotspot.")) return "Hotspot";
		if (key.startsWith("drive.")) return "Android Auto and CarPlay";
		if (key.equals("tbt") || key.startsWith("tbt.")) return "Turn-by-turn";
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
