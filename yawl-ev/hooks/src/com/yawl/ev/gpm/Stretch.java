package com.yawl.ev.gpm;

/**
 * One line of the drive record in the making: about a minute of driving or charging, from one step of
 * the car's remaining energy to a later one. Sums only what the car and the GPS report; a place is
 * never kept. Times are milliseconds of a clock that only runs forward.
 */
final class Stretch {
	/** What draws power besides the motor: climate, electronics, battery heater. */
	static final int CLIMATE = 0, OTHER = 1, HEATER = 2;
	/** Without a GPS report for this long the distance is not known. */
	private static final long HOLE = 5000;

	private long from = -1, moved = -1;
	private int energy;
	private double metres, speed2, speed3, first, speed = -1, height = Double.NaN, firstHeight = Double.NaN;
	private boolean hole;
	private final double[] watts = new double[3], wattSeconds = new double[3];
	private final long[] since = new long[3];

	boolean open() {
		return from >= 0;
	}

	long age(long now) {
		return now - from;
	}

	/** Starts at an energy step: raw is the car's value, in 2 Wh. */
	void open(int raw, long now) {
		from = now;
		energy = raw;
		metres = speed2 = speed3 = 0;
		first = Math.max(speed, 0);
		firstHeight = height;
		hole = moved < 0 || now - moved > HOLE;
		for (int i = 0; i < 3; i++) {
			wattSeconds[i] = 0;
			since[i] = now;
		}
	}

	void close() {
		from = moved = -1;
		speed = -1;
		height = firstHeight = Double.NaN;
	}

	/** A GPS report: speed in m/s, height in metres (NaN for none), smoothed as GPS height jumps about. */
	void move(double v, double h, long now) {
		if (h == h) height = height == height ? height + (h - height) * 0.2 : h;
		if (firstHeight != firstHeight) firstHeight = height;
		double dt = (now - moved) / 1000.0;
		if (moved >= 0 && dt * 1000 > HOLE) hole = true;
		else if (moved >= 0 && from >= 0 && dt > 0) {
			double mid = (v + speed) / 2;
			metres += mid * dt;
			speed2 += mid * mid * dt;
			speed3 += mid * mid * mid * dt;
		}
		speed = v;
		moved = now;
	}

	void power(int what, double w, long now) {
		if (from >= 0) wattSeconds[what] += watts[what] * (now - since[what]) / 1000;
		since[what] = now;
		watts[what] = w;
	}

	/** Seconds, then what the sums came to up to this energy step. */
	private StringBuilder start(char kind, int raw, long now) {
		for (int i = 0; i < 3; i++) power(i, watts[i], now);
		return new StringBuilder().append(kind).append(',').append(Math.round((now - from) / 1000.0));
	}

	/**
	 * r,seconds,metres,sum v²dt,sum v³dt,height gained (0.1 m),v² gained,energy used (2 Wh),climate Wh,
	 * electronics Wh,battery heater Wh,level (half %),battery °C,outside °C. metres is -1 where the GPS left a hole.
	 */
	String drive(int raw, int level, String temps, long now) {
		StringBuilder b = start('r', raw, now);
		boolean gap = hole || moved < 0 || now - moved > HOLE;
		b.append(',').append(gap ? -1 : Math.round(metres)).append(',').append(gap ? 0 : Math.round(speed2)).append(',')
				.append(gap ? 0 : Math.round(speed3)).append(',').append(gap || height != height ? 0 : Math.round((height - firstHeight) * 10))
				.append(',').append(gap ? 0 : Math.round(speed * speed - first * first)).append(',').append(energy - raw);
		for (double ws : wattSeconds) b.append(',').append(Math.round(ws / 3600));
		return b.append(',').append(level).append(',').append(temps).toString();
	}

	/** c,seconds,energy gained (2 Wh),battery heater Wh,level (half %),battery °C,outside °C,then more as given. */
	String charge(int raw, int level, String temps, String more, long now) {
		return start('c', raw, now).append(',').append(raw - energy).append(',').append(Math.round(wattSeconds[HEATER] / 3600))
				.append(',').append(level).append(',').append(temps).append(',').append(more).toString();
	}
}
