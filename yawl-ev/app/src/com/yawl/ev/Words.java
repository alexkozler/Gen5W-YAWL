package com.yawl.ev;

import java.util.List;
import java.util.Map;

/** The app's words for the EV switches and the daemon's replies. */
final class Words {
	private Words() {}

	/** {title, summary, value, label, value, label, ...} for each EV switch; null for one this app does not know. */
	static String[] setting(String key) {
		if (key.equals("ev.maps")) {
			return new String[] {"Battery details for maps",
				"Google Maps and Apple Maps get the battery's energy now and when full, what the car uses and how fast it "
						+ "charges, with what the Expert page holds. They plan charging stops and the charge left on "
						+ "arrival with it. Off: Android Auto gets the level and range, CarPlay the range.", "1", "On", "0", "Off"};
		}
		if (key.equals("ev.units")) {
			return new String[] {"Units in this app",
				"Distances, temperatures and weights in the car's own units, or always metric or American. The phones get "
						+ "what they ask for either way.", "car", "Same as the car", "km", "Metric", "mi", "American"};
		}
		if (key.equals("ev.plugs")) {
			return new String[] {"Charging plugs",
				"What the car's charging port takes. Auto goes by the unit's market: North America and Korea J1772 "
						+ "and CCS1, Europe and Australia Type 2 and CCS2.", "auto", "Auto", "ccs1", "J1772 and CCS1", "ccs2",
				"Type 2 and CCS2"};
		}
		if (key.equals("ev.nacs")) {
			return new String[] {"NACS adapter",
				"Pick one if you keep an adapter for Tesla's plug in the car. Maps may then plan stops at those chargers "
						+ "too. Only V3 and V4 Superchargers work with other makes, so check the stop.",
				"none", "None", "dc", "Fast charging (Superchargers)", "all", "Fast and AC charging"};
		}
		if (key.equals("ev.record")) {
			return new String[] {"Drive record",
				"Notes speed, height, energy and temperatures about once a minute while driving or charging, to work out "
						+ "what the car does not say (Expert page). Never places.", "1", "On", "0", "Off"};
		}
		if (key.equals("ev.precondition")) {
			return new String[] {"Battery preconditioning",
				"Asks the car to warm its battery when the next stop in Google Maps or Apple Maps is a DC charger, only "
						+ "while the car is READY and its own battery conditioning setting is on. Google Maps also needs "
						+ "turn-by-turn on in YAWL Wireless.", "1", "On", "0", "Off"};
		}
		return null;
	}

	/** Puts what it comes to now behind a value's label; null for not known. */
	static void now(String[] words, String value, String is) {
		for (int i = 2; is != null && i + 1 < words.length; i += 2) if (words[i].equals(value)) words[i + 1] += " (" + is + ")";
	}

	/** A switch: the values 1 and 0 only. The app shows it as a checkbox, ticked for 1. */
	static boolean box(String[] words) {
		return words.length == 6 && (words[2] + words[4]).matches("10|01");
	}

	/** The label of value in setting() words, or the value itself. */
	static String label(String[] words, String value) {
		for (int i = 2; i + 1 < words.length; i += 2) if (words[i].equals(value)) return words[i + 1];
		return value;
	}

	/** The heading a switch goes under. */
	static String section(String key) {
		if (key.equals("ev.precondition")) return "Charging";
		if (key.equals("ev.units") || key.equals("ev.record")) return "This app";
		return "Maps";
	}

	/** "key=value|applies|v1,v2" lines into key -> {value, applies}. */
	static void settings(List<String> lines, Map<String, String[]> out) {
		for (String l : lines) {
			int eq = l.indexOf('=');
			if (eq <= 0) continue;
			String[] f = l.substring(eq + 1).split("\\|");
			if (f.length >= 2) out.put(l.substring(0, eq), new String[] {f[0], f[1]});
		}
	}

	/** A timeline line from YAWL EV's hooks: "<time> ev.<app>: ...". */
	static boolean ev(String line) {
		return line.contains(" ev.iap2: ") || line.contains(" ev.gpm: ");
	}
}
