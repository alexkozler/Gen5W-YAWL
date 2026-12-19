package com.yawl.ev.gpm;

import java.io.ByteArrayOutputStream;

/**
 * Android Auto's energy-model sensor data (sensor type 23), written by hand: the factory's message
 * classes are older than it. What the car says goes in by itself; what it cannot say is left out
 * until the owner fills it in on the app's Expert page. The phone's servers work out the rest.
 */
final class Model {
	/** Tells the changed library that the rest is a ready sensor message for type 23. */
	static final byte[] MARK = {'N', 'E', 'V', '1'};
	/** The most the changed library holds after the mark until the phone asks. */
	static final int HOLD = 248;
	static final int SENSOR_BATCH = 0x8003;
	static final int BATCH_ENERGY_MODEL = 23;
	/** The phone drops a model whose energy now is 0 or missing: never below this. */
	static final long LEAST_WH = 500;
	/**
	 * The long-range Ioniq 5, EV6 and GV60 (72.6-77.4 kWh): weight with a driver (kg, between the rear-
	 * and all-wheel-drive versions), peak motor power of the rear-drive version (W) and fastest DC
	 * charging (W), public figures, rounded. Other batteries get these only from the Expert page.
	 */
	static final int[] LONG_RANGE = {2100, 168000, 235000};
	/** The fast chargers a charging curve is worked out for (kW), and the battery levels of each (%). */
	private static final int[] CHARGERS = {350, 250, 150, 100, 50};
	private static final int[] LEVELS = {0, 10, 20, 30, 40, 50, 60, 70, 80, 85, 90, 95};
	/** The loss table has no speeds of its own: it is sent for these (m/s), the same for both. */
	private static final float[] SPEEDS = {0, 40};

	/** What the car says. */
	static final class Now {
		/** Energy now and when full (Wh), and the battery's size as new. */
		long wh, full, size;
		/** Climate: 0 not known, 1 off, 2 on. */
		int climate;
		/** Degrees Celsius, NaN when not known. */
		double outside = Double.NaN, battery = Double.NaN;
		/** What climate, electronics and battery heater draw (W), -1 when not known. */
		int drain = -1;

		/** For the timeline: temperatures in Fahrenheit for a car set to miles. */
		String words(boolean miles) {
			return wh + " of " + full + " Wh, climate " + (climate == 0 ? "?" : climate == 1 ? "off" : "on") + ", outside " + degrees(outside, miles)
					+ ", battery " + degrees(battery, miles) + ", draw " + drain + " W";
		}

		private static String degrees(double c, boolean miles) {
			return Double.isNaN(c) ? "?" : miles ? Math.round(c * 1.8 + 32) + " F" : c + " C";
		}
	}

	private Model() {}

	/** {weight kg, motor W, charging W} for a battery of this size as new, or null when it is not one we know. */
	static int[] car(long sizeWh) {
		return sizeWh >= 72000 && sizeWh <= 78000 ? LONG_RANGE : null;
	}

	/**
	 * The mark, the sensor message type, then SensorBatch { energy model }. whole: with the owner's tables
	 * too; else only the part that always fits what the library holds.
	 */
	static byte[] message(Now n, Expert x, boolean whole) {
		Msg m = new Msg();
		m.part(1, battery(n, x));
		if (whole) {
			m.part(2, roadLoad(x));
			m.part(3, motorLoss(x));
			m.part(4, regen(n, x));
			m.part(5, batteryLoss(x));
		}
		if (n.drain >= 0 && !x.off("drain")) m.part(6, new Msg().number(1, 0).part(3, amount(n.drain)));
		if (whole) {
			double[][] t = x.points("drain_by_temp", -50, 60, 0, 20000);
			if (t != null) for (double[] p : t) m.part(7, new Msg().real(1, p[0]).part(4, amount(p[1])));
			m.part(8, charging(n, x));
			m.part(10, preconditioning(n, x));
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(MARK, 0, MARK.length);
		out.write(SENSOR_BATCH >> 8);
		out.write(SENSOR_BATCH & 0xff);
		byte[] b = new Msg().part(BATCH_ENERGY_MODEL, m).bytes();
		out.write(b, 0, b.length);
		return out.toByteArray();
	}

	private static Msg battery(Now n, Expert x) {
		int[] car = car(n.size);
		double mass = x.number("mass", 500, 6000, car == null ? Double.NaN : car[0]);
		double motor = x.number("motor_kw", 10, 1000, car == null ? Double.NaN : car[1] / 1000.0) * 1000;
		double charge = x.number("charge_kw", 3, 1000, car == null ? Double.NaN : car[2] / 1000.0) * 1000;
		double air = x.number("air", 0.5, 2, Double.NaN);
		double pump = x.number("heat_pump", 0, 1, Double.NaN);
		Msg b = new Msg();
		if (mass == mass) b.part(2, amount(mass));
		b.part(3, amount(Math.max(LEAST_WH, n.wh)));
		b.part(4, amount(n.full));
		if (n.climate > 0 && !x.off("climate")) b.number(5, n.climate);
		if (air == air) b.real(6, air);
		if (n.outside == n.outside && !x.off("outside")) b.real(7, n.outside);
		if (n.battery == n.battery && !x.off("battery_temp")) b.real(8, n.battery);
		if (motor == motor) b.number(9, Math.round(motor));
		if (charge == charge) b.number(10, Math.round(charge));
		if (pump == pump) b.number(11, pump > 0 ? 1 : 0);
		return b;
	}

	/** F = A + B v + C v²: only with both ends of it, as half a curve would read as almost no resistance. */
	private static Msg roadLoad(Expert x) {
		double a = x.number("road_a", 0, 2000, Double.NaN), b = x.number("road_b", -50, 100, Double.NaN);
		double c = x.number("road_c", 0, 5, Double.NaN);
		if (a != a || c != c) return null;
		Msg m = new Msg().part(1, new Msg().real(1, a));
		if (b == b) m.part(2, new Msg().real(1, b));
		return m.part(3, new Msg().real(1, c));
	}

	private static Msg motorLoss(Expert x) {
		double[][] t = x.points("motor_loss", -500, 1000, 0, 100000);
		if (t == null) return null;
		Msg m = new Msg();
		for (float v : SPEEDS) m.part(7, loss(new Msg().real(1, v), 2, t));
		return m;
	}

	private static Msg batteryLoss(Expert x) {
		double[][] t = x.points("battery_loss", -500, 1000, 0, 100000);
		return t == null ? null : loss(new Msg(), 4, t);
	}

	/** kW in, W lost: {1: signed W, 2: {1: W}} each. */
	private static Msg loss(Msg m, int field, double[][] t) {
		for (double[] p : t) m.part(field, new Msg().signed(1, Math.round(p[0] * 1000)).part(2, amount(p[1])));
		return m;
	}

	private static Msg regen(Now n, Expert x) {
		double[][] t = x.points("regen_kw", 0, 100, 0, 500);
		if (t == null) return null;
		Msg m = new Msg();
		for (double[] p : t) m.part(1, new Msg().number(1, Math.round(p[0] / 100 * n.full)).number(2, Math.round(p[1] * 1000)));
		return m;
	}

	/** Charge times for each charger power from the charging curve, and the same at two battery temperatures. */
	private static Msg charging(Now n, Expert x) {
		double[][] warm = x.points("curve", 0, 100, 1, 1000), cold = x.points("cold_curve", 0, 100, 1, 1000);
		if (warm == null) return null;
		Msg m = new Msg();
		for (int kw : CHARGERS) m.part(1, times(warm, kw, n.full));
		double at = x.number("curve_temp", -40, 60, Double.NaN), coldAt = x.number("cold_temp", -40, 60, Double.NaN);
		if (cold != null && coldAt < at) {
			m.part(2, at(coldAt, cold, n.full));
			m.part(2, at(at, warm, n.full));
		}
		return m;
	}

	private static Msg at(double temp, double[][] curve, long full) {
		Msg m = new Msg().real(1, temp);
		for (int kw : CHARGERS) m.part(2, times(curve, kw, full));
		return m;
	}

	/** {1: charger W, 2: {1: Wh still to go to full, 2: seconds to full}...}, from empty up. */
	private static Msg times(double[][] curve, int kw, long full) {
		Msg m = new Msg().number(1, kw * 1000L);
		for (int level : LEVELS) {
			m.part(2, new Msg().number(1, Math.round((100 - level) / 100.0 * full)).number(2, Math.round(seconds(curve, kw, full, level))));
		}
		return m;
	}

	/** From a battery level to full at a charger of this power, percent by percent. */
	static double seconds(double[][] curve, double kw, long full, int from) {
		double s = 0;
		for (int p = from; p < 100; p++) s += full / 100.0 * 3.6 / Math.min(kw, along(curve, p + 0.5));
		return s;
	}

	/** y at x on the line through the points; beyond either end, that end's. */
	static double along(double[][] t, double x) {
		if (x <= t[0][0]) return t[0][1];
		for (int i = 1; i < t.length; i++) {
			if (x <= t[i][0]) return t[i - 1][1] + (t[i][1] - t[i - 1][1]) * (x - t[i - 1][0]) / (t[i][0] - t[i - 1][0]);
		}
		return t[t.length - 1][1];
	}

	private static Msg preconditioning(Now n, Expert x) {
		Msg m = new Msg();
		double[][] t = x.points("pre_target", 1, 1000, -20, 60);
		if (t != null) for (double[] p : t) m.part(1, new Msg().number(1, Math.round(p[0] * 1000)).real(2, p[1]));
		double kw = x.number("pre_kw", 0.1, 50, Double.NaN);
		if (kw == kw) m.number(2, Math.round(kw * 1000));
		t = x.points("pre_energy", -20, 60, 0, 50);
		if (t != null) for (double[] p : t) m.part(3, new Msg().real(1, p[0]).number(2, Math.round(p[1] * 1000)));
		double least = x.number("pre_min", 0, 100, Double.NaN);
		if (least == least) m.number(4, Math.round(least / 100 * n.full));
		t = x.points("pre_rise", 1, 1000, 0, 60);
		if (t != null) for (double[] p : t) m.part(5, new Msg().number(1, Math.round(p[0] * 1000)).real(2, p[1]));
		return m;
	}

	/** {1: v} */
	private static Msg amount(double v) {
		return new Msg().number(1, Math.round(v));
	}

	/** A message being written, field by field. */
	static final class Msg {
		private final ByteArrayOutputStream o = new ByteArrayOutputStream();

		Msg number(int field, long v) {
			varint(field << 3);
			varint(v);
			return this;
		}

		/** A signed number in zigzag. */
		Msg signed(int field, long v) {
			return number(field, v << 1 ^ v >> 63);
		}

		Msg real(int field, double v) {
			varint(field << 3 | 5);
			int b = Float.floatToIntBits((float) v);
			for (int i = 0; i < 32; i += 8) o.write(b >> i);
			return this;
		}

		/** A part of its own; null or empty is left out. */
		Msg part(int field, Msg m) {
			if (m == null || m.o.size() == 0) return this;
			varint(field << 3 | 2);
			varint(m.o.size());
			byte[] b = m.bytes();
			o.write(b, 0, b.length);
			return this;
		}

		private void varint(long v) {
			while ((v & ~0x7fL) != 0) {
				o.write((int) (v & 0x7f) | 0x80);
				v >>>= 7;
			}
			o.write((int) v);
		}

		byte[] bytes() {
			return o.toByteArray();
		}
	}
}
