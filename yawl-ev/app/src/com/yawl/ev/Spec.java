package com.yawl.ev;

/**
 * What the owner may know better than the car or our presets: the Expert page's own values. Keys, units and
 * limits as the hooks read them (hooks car Expert, gpm Model): metric. Units turns them into the car's own for the screen.
 */
final class Spec {
	final String key, title, note, unit;
	final double min, max;

	private Spec(String key, String title, String unit, double min, double max, String note) {
		this.key = key;
		this.title = title;
		this.unit = unit;
		this.min = min;
		this.max = max;
		this.note = note;
	}

	/** The one that is a yes or no. */
	static final String HEAT_PUMP = "heat_pump";

	static final Spec[] ALL = {
		new Spec("full_kwh", "Battery energy when full", "kWh", 5, 250, "What the battery really gives from 100% to empty."),
		new Spec("mass", "Weight", "kg", 500, 6000, "The car with driver, people and load."),
		new Spec("charge_kw", "Fastest charging power", "kW", 3, 1000, "The most the car takes at a fast charger."),
		new Spec(HEAT_PUMP, "Heat pump", "", 0, 1, "Whether the car heats with one."),
	};
}
