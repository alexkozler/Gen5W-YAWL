package com.yawl.ev.iap2;

import com.tcc.iap2.Iap2NotiMsg;

/**
 * What the car tells the phone about itself, with the electric parts the factory leaves out: engine type
 * electric in the vehicle information, and the electric range and its warning in the vehicle status the car
 * offers. Works on a copy; everything else stays in order.
 */
final class Ident {
	static final int GROUP = 13, STRING = 10, ENUM = 8;
	// identification parameters
	static final int VEHICLE_INFO = 20, VEHICLE_STATUS = 21, FEATURES = 60, LAST = 100;
	static final int INFO_NAME = 1, INFO_ENGINE = 2, STATUS_NAME = 1;
	static final int FEATURE_VEHICLE_STATUS = 19;
	/** Vehicle status: electric range (km) and its low-range warning. */
	static final int RANGE_ELECTRIC = 11, RANGE_WARNING_ELECTRIC = 15;
	/** iAP2 engine types: gasoline 0, diesel 1, electric 2, CNG 3. */
	static final int ENGINE_ELECTRIC = 2;

	private Ident() {}

	/** A copy of msg with the electric parts in. range: offer the range too (the library change is in). */
	static Iap2NotiMsg electric(Iap2NotiMsg msg, boolean range) {
		Iap2NotiMsg.Iap2ObjGroup in = msg.getItemGroup();
		Iap2NotiMsg out = new Iap2NotiMsg();
		Iap2NotiMsg.Iap2ObjGroup root = out.getItemGroup();
		boolean hasStatus = false;
		for (int i = 0; i < in.getItemCnt(); i++) hasStatus |= in.getItemId(i) == VEHICLE_STATUS;
		boolean status = false;
		for (int i = 0; i < in.getItemCnt(); i++) {
			int id = in.getItemId(i);
			Iap2NotiMsg.Iap2ObjGroup g = group(in, i);
			if (id == VEHICLE_INFO && g != null) {
				root.addObject(VEHICLE_INFO, GROUP, one(info(out, g)));
				if (!hasStatus) {
					// the factory puts vehicle status right after vehicle information
					root.addObject(VEHICLE_STATUS, GROUP, one(status(out, null, range)));
					status = true;
				}
			} else if (id == VEHICLE_STATUS && g != null) {
				root.addObject(VEHICLE_STATUS, GROUP, one(status(out, g, range)));
				status = true;
			} else if (id == FEATURES && g != null) {
				root.addObject(FEATURES, GROUP, one(features(out, g)));
			} else {
				if (id == LAST && !status) {
					root.addObject(VEHICLE_STATUS, GROUP, one(status(out, null, range)));
					status = true;
				}
				root.addObject(in.getObjItem(i));
			}
		}
		return out;
	}

	private static Iap2NotiMsg.Iap2ObjGroup group(Iap2NotiMsg.Iap2ObjGroup in, int i) {
		if (in.getItemParamType(i) != GROUP) return null;
		Iap2NotiMsg.Iap2ObjGroup[] g = in.getGroupArrayByIndex(i);
		return g != null && g.length == 1 ? g[0] : null;
	}

	private static Iap2NotiMsg.Iap2ObjGroup[] one(Iap2NotiMsg.Iap2ObjGroup g) {
		return new Iap2NotiMsg.Iap2ObjGroup[] {g};
	}

	/** Vehicle information: engine type electric, after the name as the factory places it. */
	private static Iap2NotiMsg.Iap2ObjGroup info(Iap2NotiMsg out, Iap2NotiMsg.Iap2ObjGroup g) {
		Iap2NotiMsg.Iap2ObjGroup r = out.createIap2NotiObjGroup();
		boolean done = false;
		for (int i = 0; i < g.getItemCnt(); i++) {
			int id = g.getItemId(i);
			if (id == INFO_ENGINE) {
				if (!done) r.addObject(INFO_ENGINE, ENUM, new int[] {ENGINE_ELECTRIC});
				done = true;
				continue;
			}
			r.addObject(g.getObjItem(i));
			if (id == INFO_NAME && !done && !has(g, INFO_ENGINE)) {
				r.addObject(INFO_ENGINE, ENUM, new int[] {ENGINE_ELECTRIC});
				done = true;
			}
		}
		if (!done) r.addObject(INFO_ENGINE, ENUM, new int[] {ENGINE_ELECTRIC});
		return r;
	}

	/** Vehicle status: the factory's own (if any) plus the electric range and warning. */
	private static Iap2NotiMsg.Iap2ObjGroup status(Iap2NotiMsg out, Iap2NotiMsg.Iap2ObjGroup g, boolean range) {
		Iap2NotiMsg.Iap2ObjGroup r = out.createIap2NotiObjGroup();
		if (g == null) {
			r.addObject(STATUS_NAME, STRING, new String[] {"vehicle status"});
		} else {
			for (int i = 0; i < g.getItemCnt(); i++) r.addObject(g.getObjItem(i));
		}
		if (range && (g == null || !has(g, RANGE_ELECTRIC))) r.addObject(RANGE_ELECTRIC);
		if (g == null || !has(g, RANGE_WARNING_ELECTRIC)) r.addObject(RANGE_WARNING_ELECTRIC);
		return r;
	}

	/** The supported features, with vehicle status. */
	private static Iap2NotiMsg.Iap2ObjGroup features(Iap2NotiMsg out, Iap2NotiMsg.Iap2ObjGroup g) {
		Iap2NotiMsg.Iap2ObjGroup r = out.createIap2NotiObjGroup();
		for (int i = 0; i < g.getItemCnt(); i++) r.addObject(g.getObjItem(i));
		if (!has(g, FEATURE_VEHICLE_STATUS)) r.addObject(FEATURE_VEHICLE_STATUS);
		return r;
	}

	static boolean has(Iap2NotiMsg.Iap2ObjGroup g, int id) {
		for (int i = 0; i < g.getItemCnt(); i++) if (g.getItemId(i) == id) return true;
		return false;
	}
}
