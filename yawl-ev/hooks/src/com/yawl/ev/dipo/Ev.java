package com.yawl.ev.dipo;

import com.yawl.ev.car.Conf;

/**
 * YAWL EV in the factory CarPlay app. Its only part: preconditioning reads the phone's route, which the app asks
 * the phone for only when someone wants it.
 */
public final class Ev {
	/** The version of YAWL Wireless's extension points this was built for (its Yawl.ADDON_API). */
	public static final int YAWL_API = 1;

	private Ev() {}

	/** YAWL Wireless, at session start: TRUE has the app ask the phone for route guidance. */
	public static Object routeWanted(Object unused) {
		try {
			return Conf.on("ev.precondition", false) ? Boolean.TRUE : null;
		} catch (Throwable t) {
			return null;
		}
	}
}
