package com.yawl.ev;

import java.util.List;
import java.util.Map;

/** The app's words for the EV switches and the daemon's replies. */
final class Words {
	private Words() {}

	/** {title, summary, value, label, value, label, ...} for each EV switch; null for one this app does not know. */
	static String[] setting(String key) {
		if (key.equals("ev.carplay")) {
			return new String[] {"The car is electric",
				"The phone is told the engine is electric, with the electric range and its warning (the range needs "
						+ "the library change, see Status).", "1", "On", "0", "Off"};
		}
		if (key.equals("ev.aa")) {
			return new String[] {"The car is electric",
				"Fuel type electric, the plugs below, battery level and range.", "1", "On", "0", "Off"};
		}
		if (key.equals("ev.aa.model")) {
			return new String[] {"Battery model for Google Maps",
				"The battery's energy now and when full, its temperature, the weather, what the climate draws, and what "
						+ "the Expert page holds. Maps uses it for the charge left on arrival.", "1", "On", "0", "Off"};
		}
		if (key.equals("ev.units")) {
			return new String[] {"Units in this app",
				"Distances, temperatures and weights: as the car is set, or always metric or American. The phones get "
						+ "what they ask for either way.", "car", "As the car is set", "km", "Metric", "mi", "American"};
		}
		if (key.equals("ev.plugs")) {
			return new String[] {"Charging plugs",
				"What the car's charging port takes. Auto goes by the unit's market: North America and Korea J1772 "
						+ "and CCS1, Europe and Australia Type 2 and CCS2.", "auto", "Auto", "ccs1", "J1772, CCS1", "ccs2",
				"Type 2, CCS2"};
		}
		if (key.equals("ev.record")) {
			return new String[] {"Drive record",
				"Notes speed, height, energy and temperatures about once a minute while driving or charging, to work out "
						+ "what the car does not say (Expert page). Never places.", "1", "On", "0", "Off"};
		}
		if (key.equals("ev.precondition")) {
			return new String[] {"Battery preconditioning",
				"Warms the battery on the way to a DC charger the phone is routing to, only while the car is READY "
						+ "and its own battery conditioning setting is on. The charger is told by its name. Not yet proven "
						+ "on a car.", "0", "Off", "1", "On"};
		}
		return null;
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
		if (key.equals("ev.carplay")) return "CarPlay";
		if (key.equals("ev.precondition")) return "Charging";
		if (key.equals("ev.units") || key.equals("ev.record")) return "This app";
		return "Android Auto";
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
