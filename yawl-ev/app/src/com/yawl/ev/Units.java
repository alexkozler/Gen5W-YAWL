package com.yawl.ev;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The units this app shows and takes values in. The files, the hooks and the phones always have metric
 * ones (Spec's); only what stands on the screen is converted.
 */
final class Units {
	/** A temperature difference, not a temperature: Spec's unit for one. */
	static final String DEGREES = "+°C";

	/** {metric, American, how many American ones a metric one is} */
	private static final Object[][] AMERICAN = {
		{"kg", "lb", 2.2046226}, {"kg/m³", "lb/ft³", 0.06242796},
		{"N", "lbf", 0.22480894}, {"N per m/s", "lbf per mph", 0.10049939}, {"N per (m/s)²", "lbf per mph²", 0.044927247},
	};
	private static final Pattern VALUE = Pattern.compile("\\{(-?[0-9.]+) ([^}]+)\\}");

	final boolean miles, fahrenheit, pounds;

	/** pounds: weight and the driving resistance's forces too. */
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

	private Object[] american(String unit) {
		if (pounds) for (Object[] u : AMERICAN) if (u[0].equals(unit)) return u;
		return null;
	}

	private static boolean degrees(String unit) {
		return unit.equals("°C") || unit.equals(DEGREES);
	}

	/** The unit to show for a metric one. */
	String name(String unit) {
		if (degrees(unit)) return fahrenheit ? "°F" : "°C";
		Object[] u = american(unit);
		return u == null ? unit : (String) u[1];
	}

	/** A metric value as shown. */
	private double shown(double v, String unit) {
		if (degrees(unit)) return fahrenheit ? v * 1.8 + (unit.equals("°C") ? 32 : 0) : v;
		Object[] u = american(unit);
		return u == null ? v : v * (Double) u[2];
	}

	private boolean same(String unit) {
		return degrees(unit) ? !fahrenheit : american(unit) == null;
	}

	/** A shown value as metric, as the files keep it. */
	double metric(double v, String unit) {
		if (same(unit)) return v;
		Object[] u = american(unit);
		double m = u != null ? v / (Double) u[2] : (v - (unit.equals("°C") ? 32 : 0)) / 1.8;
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

	/** A metric limit as shown, rounded to the side that stays within it. */
	double limit(double v, String unit, boolean least) {
		return same(unit) ? v : Double.parseDouble(round(shown(v, unit), 3, least ? RoundingMode.CEILING : RoundingMode.FLOOR));
	}

	private static String round(double v, int figures, RoundingMode how) {
		BigDecimal d = new BigDecimal(v).round(new MathContext(9)).round(new MathContext(figures, how));
		return d.signum() == 0 ? "0" : d.stripTrailingZeros().toPlainString();
	}

	/** A text with its {number unit} values in these units. */
	String words(String s) {
		Matcher m = VALUE.matcher(s);
		StringBuffer b = new StringBuffer();
		while (m.find()) m.appendReplacement(b, Matcher.quoteReplacement(say(Double.parseDouble(m.group(1)), m.group(2))));
		return m.appendTail(b).toString();
	}

	String distance(double km) {
		return Math.round(miles ? km / 1.609344 : km) + (miles ? " mi" : " km");
	}
}
