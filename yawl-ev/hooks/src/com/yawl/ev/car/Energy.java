package com.yawl.ev.car;

/** What the car says about its energy now, for either phone. */
public final class Energy {
	/** Energy now and when full (Wh), and the battery's size as new. */
	public long wh, full, size;
	/** Climate: 0 not known, 1 off, 2 on. */
	public int climate;
	/** Degrees Celsius, NaN when not known. */
	public double outside = Double.NaN, battery = Double.NaN;
	/** What climate, electronics and battery heater draw (W), -1 when not known. */
	public int drain = -1;

	/** For the app: key=value lines, without what is not known. */
	public void say(StringBuilder b) {
		if (full > 0) b.append("full=").append(full).append('\n');
		if (climate > 0) b.append("climate=").append(climate).append('\n');
		if (outside == outside) b.append("outside=").append(outside).append('\n');
		if (battery == battery) b.append("battery=").append(battery).append('\n');
		if (drain >= 0) b.append("drain=").append(drain).append('\n');
	}

	/** For the timeline: temperatures in Fahrenheit for a car set to miles. */
	public String words(boolean miles) {
		return wh + " of " + full + " Wh, climate " + (climate == 0 ? "?" : climate == 1 ? "off" : "on") + ", outside " + degrees(outside, miles)
				+ ", battery " + degrees(battery, miles) + ", draw " + drain + " W";
	}

	private static String degrees(double c, boolean miles) {
		return Double.isNaN(c) ? "?" : miles ? Math.round(c * 1.8 + 32) + " F" : c + " C";
	}
}
