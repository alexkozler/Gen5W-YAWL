package com.yawl.ev.car;

import java.lang.reflect.Method;

/** Which plugs the car has: as the owner set it, else by the market in the unit's build name. */
public final class Plugs {
	/** CCS1: J1772 and CCS Combo 1 (North America, Korea). CCS2: Type 2 and CCS Combo 2 (Europe, Australia). */
	public static final int UNKNOWN = 0, CCS1 = 1, CCS2 = 2;

	private Plugs() {}

	public static int now() {
		return of(Conf.get("ev.plugs", "auto"), region());
	}

	/** What "auto" is on this car. */
	public static int auto() {
		return of("auto", region());
	}

	static int of(String setting, String region) {
		if (setting.equals("ccs1")) return CCS1;
		if (setting.equals("ccs2")) return CCS2;
		if (!setting.equals("auto")) return UNKNOWN;
		if (region.equals("USA") || region.equals("CAN") || region.equals("KOR") || region.equals("MEX")) return CCS1;
		return region.equals("EUR") || region.equals("GBR") || region.equals("AUS") || region.equals("NZL") ? CCS2 : UNKNOWN;
	}

	public static String name(int plugs) {
		return plugs == CCS1 ? "J1772 and CCS1" : plugs == CCS2 ? "Type 2 and CCS2" : "unknown";
	}

	private static String region() {
		try {
			Method get = Class.forName("android.os.SystemProperties").getMethod("get", String.class);
			return regionOf((String) get.invoke(null, "ro.build.product"));
		} catch (Throwable t) {
			return "";
		}
	}

	/** The market in the unit's build name, e.g. USA in "ECOHMC.USA.0000.V016.010.260903". */
	static String regionOf(String product) {
		String[] p = product == null ? new String[0] : product.split("\\.");
		return p.length > 1 ? p[1] : "";
	}
}
