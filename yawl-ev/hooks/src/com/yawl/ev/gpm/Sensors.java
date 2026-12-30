package com.yawl.ev.gpm;

import com.yawl.ev.car.Bus;
import com.yawl.ev.car.Car;
import com.yawl.ev.car.Conf;
import com.yawl.ev.car.Plugs;

/**
 * What the car offers Android Auto at the start of each session, through YAWL Wireless's
 * sensorTypes point (fuel and plug types are fixed when the session's sensors are set up). The
 * factory offers no fuel data, fuel type "unknown" and plug type "unknown".
 */
final class Sensors {
	static final int FUEL = 6, ENERGY_MODEL = 23, SHOWN = 26;
	static final int FUEL_ELECTRIC = 10;
	static final int J1772 = 1, MENNEKES = 2, COMBO_1 = 4, COMBO_2 = 5, NACS_AC = 7, NACS_DC = 8; // 7, 8: "Tesla HPWC", "Tesla Supercharger"

	/** This session offers the EV data, and the energy model with it. */
	static volatile boolean on, model;

	private Sensors() {}

	/**
	 * {sensor types, fuel types, plug types} for this session, or null to keep the factory's: not
	 * an electric car, or anything failed.
	 */
	static int[][] offer(int[][] f) {
		on = model = false;
		if (f == null || f.length != 3 || f[0] == null) return null;
		Car car = Car.get();
		if (car == null || !car.electric()) {
			Bus.step("Android Auto: not offered as electric (car data: " + (car == null ? "none" : car.raw()) + ")");
			return null;
		}
		boolean m = Conf.on("ev.maps", true) && Lib.aa();
		int[] t = add(f[0], FUEL);
		if (m) t = add(add(t, ENERGY_MODEL), SHOWN);
		int plugs = Plugs.now(), adapter = Plugs.adapter();
		int[] p = plugs(plugs, adapter);
		on = true;
		model = m;
		Bus.step("Android Auto: offered as electric, plugs " + Plugs.name(plugs, adapter) + (m ? ", energy model" : "")
				+ (Conf.on("ev.maps", true) && !m ? " (energy model needs the library change: not in)" : "")
				+ " (car data: " + car.raw() + ")");
		return new int[][] {t, {FUEL_ELECTRIC}, p};
	}

	/** The plug types of the port, and of its adapters; null when the port is not known. */
	static int[] plugs(int plugs, int adapter) {
		int[] p = plugs == Plugs.CCS1 ? new int[] {J1772, COMBO_1} : plugs == Plugs.CCS2 ? new int[] {MENNEKES, COMBO_2} : null;
		if (p == null || adapter == Plugs.NONE) return p;
		p = add(p, NACS_DC);
		return adapter == Plugs.NACS_ALL ? add(p, NACS_AC) : p;
	}

	static int[] add(int[] a, int v) {
		for (int x : a) if (x == v) return a;
		int[] r = new int[a.length + 1];
		System.arraycopy(a, 0, r, 0, a.length);
		r[a.length] = v;
		return r;
	}
}
