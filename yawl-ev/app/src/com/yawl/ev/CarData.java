package com.yawl.ev;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.File;
import java.io.RandomAccessFile;
import java.lang.reflect.Method;

/**
 * The car's EV data as the hooks read it, for the Status page: the factory HEV service through
 * reflection (it is on the car's boot class path, not on other units or the emulator), and whether
 * our two parts for the phones' libraries are in. Read-only; CarWatch listens for changes while a page shows them.
 */
final class CarData {
	// the factory's HEV status flags, as in the hooks' Car
	static final int ELECTRIC_DTE = 9, GAS_DTE = 10, TOTAL_DTE = 11, TRIP_UNIT = 12, DTE_WARNING = 24;
	static final int DISPLAY_SOC = 25, EV_RDY = 44, EV_CAPACITY = 53, INLET = 77, CONDITIONING = 94, ENERGY = 49;

	private final Context app;
	private final Object hev;
	private final Method get;
	private final int model; // 1 EV image, 0 hybrid or plug-in, -1 neither

	CarData(Context c) {
		app = c.getApplicationContext();
		int m = -1;
		try {
			PackageManager pm = c.getPackageManager();
			if (pm.hasSystemFeature("com.hkmc.hardware.phev") || pm.hasSystemFeature("com.hkmc.hardware.hev")) m = 0;
			else if (pm.hasSystemFeature("com.hkmc.hardware.ev")) m = 1;
		} catch (Throwable t) {
			m = -1;
		}
		model = m;
		Object h = null;
		Method g = null;
		try {
			Class<?> k = Class.forName("com.hkmc.hev.HEVManager");
			h = k.getConstructor(Context.class).newInstance(c.getApplicationContext());
			g = k.getMethod("getHEVStatus", int.class);
		} catch (Throwable t) {
			h = null;
		}
		hev = h;
		get = g;
	}

	boolean present() {
		return hev != null;
	}

	/** The values the Status page shows: a change to one of them redraws it. */
	static final int[] SHOWN = {ELECTRIC_DTE, GAS_DTE, TOTAL_DTE, TRIP_UNIT, DTE_WARNING, DISPLAY_SOC, EV_RDY,
		EV_CAPACITY, INLET, CONDITIONING, ENERGY};

	/** What the Expert page's values follow: energy, level, capacity, READY and what electronics, battery heater and climate draw. */
	static final int[] SENT = {ENERGY, DISPLAY_SOC, EV_CAPACITY, EV_RDY, 36, 67, 79};

	/** Calls changed on the main thread when one of flags changes, until unwatch; null if it cannot listen. */
	Object watch(int[] flags, Runnable changed) {
		if (hev == null) return null;
		try {
			return CarWatch.start(hev, flags, changed);
		} catch (Throwable t) {
			return null;
		}
	}

	void unwatch(Object w) {
		if (w == null) return;
		try {
			((CarWatch) w).stop();
		} catch (Throwable t) {
			// the service went away with its listeners
		}
	}

	int read(int flag) {
		if (hev == null) return -1;
		try {
			return (Integer) get.invoke(hev, flag);
		} catch (Throwable t) {
			return -1;
		}
	}

	/** Same readings as the hooks make (hooks/src/.../Car.java). */
	int soc() {
		int v = read(DISPLAY_SOC);
		return v < 0 ? -1 : Math.min(100, v / 2);
	}

	/** The range as the car shows it, in its own unit (miles when miles()); -1 unknown. */
	int range() {
		int v = read(ELECTRIC_DTE);
		if (v <= 0) v = read(TOTAL_DTE);
		return v <= 0 ? -1 : v;
	}

	/** The units this app shows: all metric or all American by the Units choice ("km", "mi"), else as the car is set. */
	Units units(String choice) {
		if ("km".equals(choice)) return new Units(false, false, false);
		if ("mi".equals(choice)) return new Units(true, true, true);
		return Units.car(read(TRIP_UNIT), fahrenheit(), market());
	}

	/** The climate control's unit, null when it has not said. */
	private Boolean fahrenheit() {
		try {
			Class<?> k = Class.forName("com.hkmc.datc.DATCManager");
			Object climate = k.getConstructor(Context.class).newInstance(app);
			int u = (Integer) k.getMethod("getTemperatureUnit").invoke(climate);
			if ((Boolean) k.getMethod("isUnitCelsius", int.class).invoke(climate, u)) return false;
			return u == 1 || u == 2 ? true : null;
		} catch (Throwable t) {
			return null;
		}
	}

	/** "1 234 mi" or "1 986 km" from a distance in the car's own unit. */
	String distance(int v, boolean miles) {
		boolean carMiles = read(TRIP_UNIT) == 2;
		if (carMiles != miles) v = miles ? (v * 1000 + 804) / 1609 : (v * 1609 + 500) / 1000;
		return v + (miles ? " mi" : " km");
	}

	/** The market in the unit's build name, e.g. USA in "NEEV.USA.0000.V016.010.260903"; "" when none. */
	static String market() {
		try {
			Method g = Class.forName("android.os.SystemProperties").getMethod("get", String.class);
			String[] p = ((String) g.invoke(null, "ro.build.product")).split("\\.");
			return p.length > 1 ? p[1] : "";
		} catch (Throwable t) {
			return "";
		}
	}

	int rangeKm() {
		int v = read(ELECTRIC_DTE);
		if (v <= 0) v = read(TOTAL_DTE);
		if (v <= 0) return -1;
		return read(TRIP_UNIT) == 2 ? (v * 1609 + 500) / 1000 : v;
	}

	boolean electric() {
		if (model >= 0) return model == 1;
		int gas = read(GAS_DTE);
		return read(DISPLAY_SOC) > 0 && !(gas > 0 && gas < 2000);
	}

	/** 1 the unit's image says EV, 0 hybrid or plug-in, -1 neither (the car's data decides). */
	int model() {
		return model;
	}

	int capacityWh() {
		int v = read(EV_CAPACITY);
		if (v >= 10000 && v <= 65000) return v * 2;
		if (v >= 150 && v <= 2000) return v * 100;
		if (v >= 15 && v <= 200) return v * 1000;
		return -1;
	}

	/** Our part for CarPlay is in its place (hooks iap2 Link loads it). */
	static boolean iap2() {
		return new File("/system/lib/libyawlev.so").exists();
	}

	/** The Android Auto energy-model change is in. */
	static boolean aa() {
		return aa("/system/lib/libautoreceiver_infobank.so");
	}

	static boolean aa(String lib) {
		return has(lib, new long[] {0x144ec0, 0xbb29e, 0xadcb4, 0x1a60f0}, new byte[][] {
			{0x01, 0x38, 0x16, 0x28}, {(byte) 0xea, (byte) 0xf0, 0x62, (byte) 0xbf}, {(byte) 0xf8, (byte) 0xf0, 0x1c, (byte) 0xfa},
			{0x08, 0x2a, 0x0b, (byte) 0xdb, 0x0b, 0x78, 0x4e, 0x2b}});
	}

	private static boolean has(String path, long[] at, byte[][] want) {
		RandomAccessFile f = null;
		try {
			f = new RandomAccessFile(path, "r");
			for (int i = 0; i < at.length; i++) {
				byte[] b = new byte[want[i].length];
				f.seek(at[i]);
				f.readFully(b);
				for (int j = 0; j < b.length; j++) if (b[j] != want[i][j]) return false;
			}
			return true;
		} catch (Exception e) {
			return false;
		} finally {
			try {
				if (f != null) f.close();
			} catch (Exception e) {
				// read already
			}
		}
	}
}
