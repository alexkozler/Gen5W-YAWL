package com.yawl.ev.gpm;

import java.lang.reflect.Method;

/**
 * What the car offers Android Auto at the start of each session, through YAWL Wireless's
 * sensorTypes point (fuel and plug types are fixed when the session's sensors are set up). The
 * factory offers no fuel data, fuel type "unknown" and plug type "unknown".
 */
final class Sensors {
	static final int FUEL = 6, ENERGY_MODEL = 23;
	static final int FUEL_ELECTRIC = 10;
	static final int J1772 = 1, MENNEKES = 2, COMBO_1 = 4, COMBO_2 = 5;

	/** This session offers the EV data, and the energy model with it. */
	static volatile boolean on, model;

	private Sensors() {}

	/**
	 * {sensor types, fuel types, plug types} for this session, or null to keep the factory's: off,
	 * not an electric car, or anything failed.
	 */
	static int[][] offer(int[][] f) {
		on = model = false;
		if (f == null || f.length != 3 || f[0] == null || !Conf.on("ev.aa", true)) return null;
		Car car = Car.get();
		if (car == null || !car.electric()) {
			Bus.step("Android Auto: not offered as electric (car data: " + (car == null ? "none" : car.raw()) + ")");
			return null;
		}
		boolean m = Conf.on("ev.aa.model", true) && Lib.aa();
		int[] t = add(f[0], FUEL);
		if (m) t = add(t, ENERGY_MODEL);
		int[] p = plugsFor(Conf.get("ev.plugs", "auto"), region());
		on = true;
		model = m;
		Bus.step("Android Auto: offered as electric, plugs " + plugsName(p) + (m ? ", energy model" : "")
				+ (Conf.on("ev.aa.model", true) && !m ? " (energy model needs the library change: not in)" : "")
				+ " (car data: " + car.raw() + ")");
		return new int[][] {t, {FUEL_ELECTRIC}, p};
	}

	/**
	 * ccs1: J1772 and CCS Combo 1 (North America, Korea); ccs2: Type 2 and CCS Combo 2 (Europe,
	 * Australia). auto: from the region in the unit's build name; null (the factory's) when unknown.
	 */
	static int[] plugsFor(String setting, String region) {
		String s = setting;
		if ("auto".equals(s)) {
			if ("USA".equals(region) || "CAN".equals(region) || "KOR".equals(region) || "MEX".equals(region)) s = "ccs1";
			else if ("EUR".equals(region) || "GBR".equals(region) || "AUS".equals(region) || "NZL".equals(region)) s = "ccs2";
		}
		if ("ccs1".equals(s)) return new int[] {J1772, COMBO_1};
		if ("ccs2".equals(s)) return new int[] {MENNEKES, COMBO_2};
		return null;
	}

	static String plugsName(int[] p) {
		return p == null ? "unknown" : p[0] == J1772 ? "J1772 and CCS1" : "Type 2 and CCS2";
	}

	/** The market in the unit's build name, e.g. USA in "ECOHMC.USA.0000.V016.010.260903". */
	static String region() {
		try {
			Method get = Class.forName("android.os.SystemProperties").getMethod("get", String.class);
			return regionOf((String) get.invoke(null, "ro.build.product"));
		} catch (Throwable t) {
			return "";
		}
	}

	static String regionOf(String product) {
		if (product == null) return "";
		String[] p = product.split("\\.");
		return p.length > 1 ? p[1] : "";
	}

	static int[] add(int[] a, int v) {
		for (int x : a) if (x == v) return a;
		int[] r = new int[a.length + 1];
		System.arraycopy(a, 0, r, 0, a.length);
		r[a.length] = v;
		return r;
	}
}
