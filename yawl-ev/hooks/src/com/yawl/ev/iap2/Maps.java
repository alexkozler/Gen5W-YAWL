package com.yawl.ev.iap2;

import com.yawl.ev.car.Charger;
import com.yawl.ev.car.Energy;
import com.yawl.ev.car.Expert;
import com.yawl.ev.car.Learn;
import com.yawl.ev.car.Plugs;

/**
 * What Apple Maps plans charging stops with, from the same values Google Maps gets: the plugs and their power,
 * the energy in the battery, what the car uses at each speed and how fast it charges. Where neither the drive
 * record, the owner nor the battery's size says it, the figures here do.
 */
final class Maps {
	// vehicle information: a plug, and at this plus its type its power
	private static final int PLUG = 11, PLUG_POWER = 12;
	// plug types: DC ones first, as in a pair
	private static final int[] CCS1 = {0, 2}, CCS2 = {1, 4};
	private static final int NACS_DC = 7, NACS_AC = 8;
	// vehicle status: the range twice, for a phone that looks at any fuel and for one that looks at electricity
	private static final int RANGE = 3, RANGE_WARNING = 6, RANGE_ELECTRIC = Ident.RANGE_ELECTRIC, WARNING_ELECTRIC = Ident.RANGE_WARNING_ELECTRIC;
	private static final int LEAST = 21, FULL = 23, LEVEL = 24, CHARGING = 26, USE = 27, RANGE_FULL = 30;
	static final int ENERGY = 22;
	// a route update: what the next stop is (0 says nothing, 1-3 a charging station), and each of its plugs
	private static final int STOP = 22, STATION = 23, STATION_PLUG = 0, STATION_POWER = 2;

	/** The car's own charger (W). */
	private static final int AC = 11000;
	/** What a Supercharger gives through an adapter at most (kW): it charges with 400 V, an Ioniq 5 there with about 125 kW. */
	private static final double NACS_MOST = 125;
	/** The speeds (km/h) the use of energy goes by. */
	private static final int[] SPEEDS = {27, 45, 60, 75, 90, 100, 110, 120, 130, 140};
	/**
	 * Until the drive record tells: rolling (N per kg) and air (N per (m/s)²) resistance as the battery feels
	 * them. A long-range Ioniq 5 then takes 142 Wh/km at 90 km/h and 214 at 120, between public road tests.
	 */
	private static final double ROLL = 0.086, AIR = 0.53;
	/** What stopping and starting adds at the slowest speeds (Wh per m and ton): our estimate. */
	private static final double[] TOWN = {0.022, 0.010, 0.003};
	/** A battery we do not know: its car's weight (kg), and how fast it charges (full in how many hours). */
	private static final double MASS = 1900, HOURS = 1 / 1.5;
	/** Power drawn besides driving (W) until the car says it. */
	private static final int DRAIN = 400;
	/**
	 * The fast charging curve until the drive record has one: every 10%, as a part of the most the car takes.
	 * A long-range Ioniq 5 then goes from 10 to 80% in about the 18 minutes its maker states.
	 */
	private static final double[] CURVE = {0.48, 0.64, 0.72, 0.80, 0.90, 1, 0.64, 0.64, 0.45, 0.21, 0.04};

	private Maps() {}

	/** The plugs for the vehicle information, null when they are not known. adapter: Plugs.adapter(); most: fastest DC charging in kW. */
	static byte[] plugs(int plugs, int adapter, double most) {
		int[] t = plugs == Plugs.CCS1 ? CCS1 : plugs == Plugs.CCS2 ? CCS2 : null;
		if (t == null) return null;
		boolean dc = adapter != Plugs.NONE, ac = adapter == Plugs.NACS_ALL;
		Params p = new Params().u8(PLUG, t[0]).u8(PLUG, t[1]);
		if (dc) p.u8(PLUG, NACS_DC);
		if (ac) p.u8(PLUG, NACS_AC);
		p.u32(PLUG_POWER + t[0], Math.round(most * 1000)).u32(PLUG_POWER + t[1], AC);
		if (dc) p.u32(PLUG_POWER + NACS_DC, Math.round(Math.min(most, NACS_MOST) * 1000));
		if (ac) p.u32(PLUG_POWER + NACS_AC, AC);
		return p.bytes();
	}

	/** What the car offers besides the electric range and its warning. */
	static byte[] offer() {
		return new Params().flag(RANGE).flag(RANGE_WARNING).flag(LEAST).flag(RANGE_FULL).bytes();
	}

	/** The range (km, -1 for none) and its warning: the car's status for a phone that is told no more. */
	static byte[] range(int km, boolean warning) {
		return put(new Params(), RANGE_ELECTRIC, WARNING_ELECTRIC, km, warning).bytes();
	}

	/** The car's whole status. n null: the energy is not known now. half: battery level in half percents. */
	static byte[] status(Energy n, int half, int km, boolean warning, Expert x, Learn l) {
		Params p = put(put(new Params(), RANGE, RANGE_WARNING, km, warning), RANGE_ELECTRIC, WARNING_ELECTRIC, km, warning);
		if (n == null) return p.bytes();
		// to 0.1 kWh: the car counts in steps of 2 Wh
		p.u32(LEAST, 0).u32(ENERGY, Math.round(n.wh / 100.0) * 100).u32(FULL, n.full).u32(LEVEL, half * 500);
		p.text(CHARGING, charging(n, x, l)).text(USE, use(n, x, l));
		if (km > 0 && half >= 20) p.u16(RANGE_FULL, km * 200 / half);
		return p.bytes();
	}

	private static Params put(Params p, int range, int low, int km, boolean warning) {
		return (km < 0 ? p : p.u16(range, km)).u8(low, warning ? 1 : 0);
	}

	/** Fastest DC charging in kW, also for a battery we do not know. */
	static double fastest(Expert x, long size) {
		double kw = x.fastest(size);
		return kw == kw ? kw : size / 1000.0 / HOURS;
	}

	private static String charging(Energy n, Expert x, Learn l) {
		long[] wh = new long[11], w = new long[11], levels = new long[21];
		double most = fastest(x, n.size) * 1000;
		for (int i = 0; i < wh.length; i++) {
			wh[i] = n.full * i / 10;
			w[i] = Math.round(l.curve.isEmpty() || i == 10 ? CURVE[i] * most : Learn.along(l.curve, i * 10) * 1000);
		}
		for (int i = 0; i < levels.length; i++) levels[i] = n.full * i / 20;
		return model(12582922, "\"vehicle_energy_axis_wh\":" + list(wh) + ",\"vehicle_charge_axis_w\":" + list(w) + ",\"energy_w_per_h\":" + list(levels)
				+ ",\"efficiency_factor\":0.95");
	}

	private static String use(Energy n, Expert x, Learn l) {
		double mass = x.mass(n.size);
		if (mass != mass) mass = MASS;
		boolean learned = l.a == l.a;
		double a = learned ? l.a : ROLL * mass, c = learned ? l.c : AIR;
		StringBuilder b = new StringBuilder("[");
		for (int i = 0; i < SPEEDS.length; i++) {
			double v = SPEEDS[i] / 3.6;
			b.append(i == 0 ? "" : ",").append(places((a + c * v * v) / 3600 + (i < TOWN.length ? TOWN[i] * mass / 1000 : 0), 10000));
		}
		// a metre up or down, with what the motor loses on the way
		double metre = mass * 9.81 / 3600;
		return model(12582921, "\"vehicle_auxiliary_power_w\":" + (n.drain >= 0 ? n.drain : DRAIN) + ",\"vehicle_consumption_values_wh_per_m\":" + b.append(']')
				+ ",\"vehicle_altitude_gain_consumption_wh_per_m\":" + places(metre / 0.9, 100)
				+ ",\"vehicle_altitude_loss_consumption_wh_per_m\":" + places(metre * 0.85, 100));
	}

	private static String model(int id, String parameters) {
		return "{\"model_id\":" + id + ",\"vehicle_parameters\":{" + parameters + "}}";
	}

	private static String list(long[] v) {
		StringBuilder b = new StringBuilder("[");
		for (int i = 0; i < v.length; i++) b.append(i == 0 ? "" : ",").append(v[i]);
		return b.append(']').toString();
	}

	private static double places(double v, int in) {
		return Math.round(v * in) / (double) in;
	}

	/** Whether a route update's next stop is a DC charger; null when it does not say. */
	static Boolean fast(byte[] route) {
		int stop = Params.find(route, 0, route.length, STOP);
		if (stop < 0 || stop >= route.length || route[stop] == 0) return null;
		Boolean fast = null;
		for (int at = 0; (at = Params.find(route, at, route.length, STATION)) >= 0;) {
			int end = Params.end(route, at), plug = Params.find(route, at, end, STATION_PLUG), power = Params.find(route, at, end, STATION_POWER);
			int type = plug >= 0 && plug < end ? route[plug] : -1;
			if (type == 0 || type == 1 || type == 3 || type == 5 || type == 7 || power >= 0 && power + 4 <= end && Charger.dc(Params.number(route, power, 4))) return true;
			fast = false;
			at = end;
		}
		return fast;
	}
}
