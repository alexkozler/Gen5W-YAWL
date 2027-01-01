package com.yawl.ev.car;

import java.util.Locale;

/**
 * Whether the phone's next stop is a DC fast charger: by its power, which both phones' maps give for the chargers they
 * know, else by its name. The name is a guess, which is why preconditioning has an off switch and the car's own setting
 * must be on as well.
 */
public final class Charger {
	// networks that are DC-only, or names that say DC
	private static final String[] NETWORKS = {"electrify america", "electrify canada", "evgo", "ionna", "ionity",
		"fastned", "supercharger", "e-pit", "hyundai e-pit", "allego hpc", "chargepoint express", "flo ultra",
		"tesla supercharger", "shell recharge hub", "bp pulse hub", "gridserve", "instavolt", "osprey"};
	private static final String[] FAST = {"dc", "fast", "rapid", "ultra", "hpc", "hypercharger", "schnellladen",
		"schnelllade", "superchargeur"};
	private static final String[] CHARGE = {"charg", "lade", "recharge", "borne", "ricarica", "carga"};

	/** The least a DC charger gives; the most powerful AC ones stop at 43 kW. */
	private static final int DC_WATTS = 50000;

	private Charger() {}

	public static boolean dc(long watts) {
		return watts >= DC_WATTS;
	}

	public static boolean dc(String name) {
		if (name == null) return false;
		String n = " " + name.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ") + " ";
		for (String w : NETWORKS) if (n.contains(" " + w.replaceAll("[^a-z0-9]+", " ") + " ")) return true;
		boolean charge = false;
		for (String w : CHARGE) charge |= n.contains(w);
		if (!charge) return false;
		for (String w : FAST) if (n.contains(" " + w + " ") || n.contains(" " + w)) return true;
		return false;
	}
}
