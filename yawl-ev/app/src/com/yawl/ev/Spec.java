package com.yawl.ev;

/**
 * The values of the Expert page: what the car cannot say about itself, what the owner may know better,
 * and what the car sends live. Keys, units and limits as the hooks read them (hooks gpm Model): metric.
 * Units turns them, and a {number unit} in a note, into the car's own for the screen.
 */
final class Spec {
	/** One number; a table of two; a yes or no; a live value of the car, only sent or not. */
	static final int NUMBER = 0, TABLE = 1, YES_NO = 2, LIVE = 3;

	final int kind;
	final String section, key, title, note, unit;
	final double min, max;
	/** A table's first column. */
	String column = "", columnUnit = "";
	double columnMin, columnMax;

	private Spec(int kind, String section, String key, String title, String unit, double min, double max, String note) {
		this.kind = kind;
		this.section = section;
		this.key = key;
		this.title = title;
		this.unit = unit;
		this.min = min;
		this.max = max;
		this.note = note;
	}

	private static Spec number(String section, String key, String title, String unit, double min, double max, String note) {
		return new Spec(NUMBER, section, key, title, unit, min, max, note);
	}

	private static Spec live(String section, String key, String title, String note) {
		return new Spec(LIVE, section, key, title, "", 0, 0, note);
	}

	private static Spec table(String section, String key, String title, String column, String columnUnit, double columnMin,
			double columnMax, String unit, double min, double max, String note) {
		Spec s = new Spec(TABLE, section, key, title, unit, min, max, note);
		s.column = column;
		s.columnUnit = columnUnit;
		s.columnMin = columnMin;
		s.columnMax = columnMax;
		return s;
	}

	private static final String CAR = "Car and battery", ROAD = "Driving resistance", LOSS = "Losses",
			DRAW = "Climate and electronics", CHARGE = "Fast charging", PRE = "Battery preconditioning";

	static final Spec[] ALL = {
		number(CAR, "full_kwh", "Battery energy when full", "kWh", 5, 250, "What the battery really gives from 100% to empty."),
		number(CAR, "mass", "Weight", "kg", 500, 6000, "The car with driver, people and load."),
		number(CAR, "motor_kw", "Peak motor power", "kW", 10, 1000, "All motors together."),
		number(CAR, "charge_kw", "Fastest charging power", "kW", 3, 1000, "The most the car takes at a fast charger."),
		new Spec(YES_NO, CAR, "heat_pump", "Heat pump", "", 0, 1, "Whether the car heats with one."),
		number(CAR, "air", "Reference air density", "kg/m³", 0.5, 2, "The air the drag number below was measured in. About {1.2 kg/m³} at {20 °C}."),
		live(CAR, "outside", "Outside temperature", "From the car, in whole degrees."),
		live(CAR, "battery_temp", "Battery temperature", "From the car: its coldest part."),
		number(ROAD, "road_a", "Rolling resistance (A)", "N", 0, 2000, "There at any speed. Sent once A and C are both filled in. For cars sold in the US the EPA publishes A, B and C, in lbf and mph."),
		number(ROAD, "road_b", "Grows with speed (B)", "N per m/s", -50, 100, "Often small. Drives cannot tell it from A and C, so it is never learned."),
		number(ROAD, "road_c", "Air drag (C)", "N per (m/s)²", 0, 5, "Grows with the square of the speed. Learned A and C count the losses below, so leave those empty then."),
		table(LOSS, "motor_loss", "Motor and gearbox loss", "Power at the wheels", "kW", -500, 1000, "W", 0, 100000,
				"Power lost for each power at the wheels, taken as the same at every speed. Below 0 is braking."),
		table(LOSS, "battery_loss", "Battery loss", "Battery power", "kW", -500, 1000, "W", 0, 100000,
				"Power lost inside the battery for each power drawn. Below 0 is charging."),
		table(LOSS, "regen_kw", "Most power back when braking", "Battery level", "%", 0, 100, "kW", 0, 500, "For each battery level."),
		live(DRAW, "climate", "Climate on or off", "From the car."),
		live(DRAW, "drain", "Power draw now", "From the car: climate, electronics and battery heater, averaged over about two minutes."),
		table(DRAW, "drain_by_temp", "Power draw by outside temperature", "Outside", "°C", -50, 60, "W", 0, 20000,
				"Climate and electronics together at each temperature, for the later part of a trip."),
		table(CHARGE, "curve", "Charging curve", "Battery level", "%", 0, 100, "kW", 1, 1000,
				"The power the battery takes at each level when warm. The time to full at 50 to 350 kW chargers is worked out from it."),
		number(CHARGE, "curve_temp", "Battery temperature for that curve", "°C", -40, 60, "Only needed with the cold curve."),
		table(CHARGE, "cold_curve", "Charging curve, cold battery", "Battery level", "%", 0, 100, "kW", 1, 1000,
				"Sent once both curves and both temperatures are filled in."),
		number(CHARGE, "cold_temp", "Battery temperature for the cold curve", "°C", -40, 60, "Lower than the other one."),
		table(PRE, "pre_target", "Target temperature", "Charger", "kW", 1, 1000, "°C", -20, 60, "What the battery is warmed to for each charger power."),
		number(PRE, "pre_kw", "Heating power", "kW", 0.1, 50, "What warming the battery draws."),
		table(PRE, "pre_energy", "Extra energy needed", "Target", "°C", -20, 60, "kWh", 0, 50, "To reach each target temperature."),
		number(PRE, "pre_min", "Lowest battery level", "%", 0, 100, "Below it the car does not warm the battery."),
		table(PRE, "pre_rise", "Temperature rise while charging", "Charger", "kW", 1, 1000, Units.DEGREES, 0, 60, "The most the battery warms up at each charger power."),
	};
}
