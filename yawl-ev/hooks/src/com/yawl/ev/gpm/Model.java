package com.yawl.ev.gpm;

import com.yawl.ev.car.Energy;
import com.yawl.ev.car.Expert;
import com.yawl.ev.car.Learn;

import java.io.ByteArrayOutputStream;
import java.util.List;

/**
 * Android Auto's energy-model sensor data (sensor type 23), and the battery percent the dash shows for it (26), written
 * by hand: the factory's message classes are older than both. What the car says goes in by itself, what it cannot say comes from the
 * owner (the app's Expert page), our figures for a battery we know, or the drive record. The phone's
 * servers work out the rest, and bring the weather, the hills and the traffic themselves.
 */
final class Model {
	/** Tells the changed library that the rest is a ready sensor message, for type 23 or 26. */
	static final byte[] MARK = {'N', 'E', 'V', '1'};
	/** The most of the energy model the changed library holds after the mark until the phone asks. */
	static final int HOLD = 248;
	static final int SENSOR_BATCH = 0x8003;
	static final int BATCH_ENERGY_MODEL = 23, BATCH_SHOWN = 26;
	/** The phone drops a model whose energy now is 0 or missing: never below this. */
	static final long LEAST_WH = 500;
	/** The fast chargers a charging curve is worked out for (kW), and the battery levels of each (%). */
	private static final int[] CHARGERS = {350, 250, 150, 100, 50};
	private static final int[] LEVELS = {0, 10, 20, 30, 40, 50, 60, 70, 80, 85, 90, 95};

	private Model() {}

	/**
	 * The mark, the sensor message type, then SensorBatch { energy model }. l: what the drives told, null for
	 * not to be sent, and for the first message, which the library has to be able to hold.
	 */
	static byte[] message(Energy n, Expert x, Learn l) {
		Msg m = new Msg();
		m.part(1, battery(n, x));
		// F = A + C v²: with every loss on the way in them, as the record counts at the battery
		if (l != null && l.a == l.a) m.part(2, new Msg().part(1, new Msg().real(1, l.a)).part(3, new Msg().real(1, l.c)));
		if (n.drain >= 0) m.part(6, new Msg().number(1, 0).part(3, amount(n.drain)));
		if (l != null) for (double[] p : l.draw) m.part(7, new Msg().real(1, p[0]).part(4, amount(p[1])));
		if (l != null && !l.curve.isEmpty()) m.part(8, charging(n, l.curve));
		return batch(BATCH_ENERGY_MODEL, m);
	}

	/**
	 * What the dash shows for the energy in message(): Maps works its percent out from that and is a point or two off,
	 * as the car's own count does not start at the energy's zero. One point is enough: Maps draws a line from it to 0
	 * and to 100. A quarter goes on top of the dash's whole percent (it counts halves and drops them), so the same number
	 * comes out whether Maps rounds or cuts. Null when Maps would not take it.
	 */
	static byte[] shown(Energy n, int soc) {
		double is = now(n) * 100.0 / n.full;
		if (soc < 0 || soc > 100 || !(is < 100)) return null;
		return batch(BATCH_SHOWN, new Msg().part(1, new Msg().part(1, new Msg().part(4, new Msg().real(3, is).real(4, Math.min(100, soc + 0.25))))));
	}

	private static long now(Energy n) {
		return Math.max(LEAST_WH, n.wh);
	}

	private static byte[] batch(int type, Msg m) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(MARK, 0, MARK.length);
		out.write(SENSOR_BATCH >> 8);
		out.write(SENSOR_BATCH & 0xff);
		byte[] b = new Msg().part(type, m).bytes();
		out.write(b, 0, b.length);
		return out.toByteArray();
	}

	private static Msg battery(Energy n, Expert x) {
		int[] car = Expert.known(n.size);
		double mass = x.mass(n.size), pump = x.number("heat_pump", 0, 1, Double.NaN);
		double charge = x.fastest(n.size) * 1000;
		Msg b = new Msg();
		if (mass == mass) b.part(2, amount(mass));
		b.part(3, amount(now(n)));
		b.part(4, amount(n.full));
		if (n.climate > 0) b.number(5, n.climate);
		if (n.outside == n.outside) b.real(7, n.outside);
		if (n.battery == n.battery) b.real(8, n.battery);
		if (car != null) b.number(9, car[1]);
		if (charge == charge) b.number(10, Math.round(charge));
		if (pump == pump) b.number(11, pump > 0 ? 1 : 0);
		return b;
	}

	/** Charge times for each charger power from the charging curve. */
	private static Msg charging(Energy n, List<double[]> curve) {
		Msg m = new Msg();
		for (int kw : CHARGERS) m.part(1, times(curve, kw, n.full));
		return m;
	}

	/** {1: charger W, 2: {1: Wh still to go to full, 2: seconds to full}...}, from empty up. */
	private static Msg times(List<double[]> curve, int kw, long full) {
		Msg m = new Msg().number(1, kw * 1000L);
		for (int level : LEVELS) {
			m.part(2, new Msg().number(1, Math.round((100 - level) / 100.0 * full)).number(2, Math.round(seconds(curve, kw, full, level))));
		}
		return m;
	}

	/** From a battery level to full at a charger of this power, percent by percent. */
	static double seconds(List<double[]> curve, double kw, long full, int from) {
		double s = 0;
		for (int p = from; p < 100; p++) s += full / 100.0 * 3.6 / Math.min(kw, Learn.along(curve, p + 0.5));
		return s;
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
