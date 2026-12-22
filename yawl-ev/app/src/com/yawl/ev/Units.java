package com.yawl.ev;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * The units this app shows and takes values in. The files, the hooks and the phones always have metric
 * ones (Spec's); only what stands on the screen is converted.
 */
final class Units {
	final boolean miles, fahrenheit, pounds;

	/** How many pounds a kilogram is. */
	private static final double POUNDS = 2.2046226;

	Units(boolean miles, boolean fahrenheit, boolean pounds) {
		this.miles = miles;
		this.fahrenheit = fahrenheit;
		this.pounds = pounds;
	}

	/**
	 * As the car is set: miles by its trip unit (2 miles, 1 km), Fahrenheit by its climate control (null:
	 * not said), pounds in an American car that shows miles. What the car does not say goes by its market.
	 */
	static Units car(int trip, Boolean fahrenheit, String market) {
		boolean us = market.equals("USA"), miles = trip == 1 || trip == 2 ? trip == 2 : us || market.equals("GBR");
		return new Units(miles, fahrenheit == null ? us : fahrenheit, us && miles);
	}

	/** "miles, °F, lb": what these are, for the choice that leaves them to the car. */
	String words() {
		return (miles ? "miles" : "km") + ", " + name("°C") + ", " + name("kg");
	}

	/** The unit to show for a metric one. */
	String name(String unit) {
		return same(unit) ? unit : unit.equals("°C") ? "°F" : "lb";
	}

	private boolean same(String unit) {
		return !(unit.equals("°C") ? fahrenheit : unit.equals("kg") && pounds);
	}

	/** A metric value as shown. */
	private double shown(double v, String unit) {
		return same(unit) ? v : unit.equals("°C") ? v * 1.8 + 32 : v * POUNDS;
	}

	/** A shown value as metric, as the files keep it. */
	double metric(double v, String unit) {
		if (same(unit)) return v;
		double m = unit.equals("°C") ? (v - 32) / 1.8 : v / POUNDS;
		return new BigDecimal(m).setScale(6, RoundingMode.HALF_UP).doubleValue();
	}

	/** A metric value's number as typed on the keys: four figures are enough for a converted one. */
	String text(double v, String unit) {
		return same(unit) ? Own.text(v) : round(shown(v, unit), 4, RoundingMode.HALF_UP);
	}

	/** The same for a page: with a real minus and the unit. */
	String say(double v, String unit) {
		return text(v, unit).replace('-', '−') + " " + name(unit);
	}

	/** A temperature to look at, in whole degrees: the car gives it no finer. */
	String degrees(double c) {
		return Own.show(Math.rint(shown(c, "°C"))) + " " + name("°C");
	}

	/** A metric limit as shown, rounded to the side that stays within it. */
	double limit(double v, String unit, boolean least) {
		return same(unit) ? v : Double.parseDouble(round(shown(v, unit), 3, least ? RoundingMode.CEILING : RoundingMode.FLOOR));
	}

	private static String round(double v, int figures, RoundingMode how) {
		BigDecimal d = new BigDecimal(v).round(new MathContext(9)).round(new MathContext(figures, how));
		return d.signum() == 0 ? "0" : d.stripTrailingZeros().toPlainString();
	}

	String distance(double km) {
		return Math.round(miles ? km / 1.609344 : km) + (miles ? " mi" : " km");
	}
}
