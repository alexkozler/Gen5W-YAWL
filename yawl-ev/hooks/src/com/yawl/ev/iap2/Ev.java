package com.yawl.ev.iap2;

import android.os.Parcel;

import com.tcc.iap2.Iap2NotiMsg;

/**
 * YAWL EV in the factory iAP2 server (CarPlay). YAWL Wireless calls identify, routeStart and routeUpdate at its
 * extension points (and routeWanted once it asks); event is called by the server. Each catches everything and
 * returns null for "leave the factory's as it is".
 */
public final class Ev {
	/** The version of YAWL Wireless's extension points this was built for (its Yawl.ADDON_API). */
	public static final int YAWL_API = 1;

	// route guidance update parameters
	static final int RG_STATE = 1, RG_DESTINATION = 4, RG_TIME_LEFT = 6, RG_DISTANCE_LEFT = 7;
	/** Route guidance states with a route: route set, rerouting, proceed to route. */
	static final int ROUTE_SET = 1, REROUTING = 5, PROCEED = 6;
	/** iAP2 server events for vehicle status: the phone starts and stops it. */
	static final int VEHICLE_STATUS_START = 15, VEHICLE_STATUS_STOP = 16;

	private static final Precond precond = new Precond();
	private static boolean declined;
	private static int state = -1, meters = -1;
	private static long seconds = -1;
	private static String destination;

	private Ev() {}

	/** The identification, just before it is written: a copy with the electric parts, or null. */
	public static Object identify(Object msg) {
		try {
			if (!(msg instanceof Iap2NotiMsg) || !Conf.on("ev.carplay", true)) return null;
			Car car = Car.get();
			if (car == null || !car.electric()) {
				if (!declined) Bus.step("CarPlay: not told the car is electric (car data: " + (car == null ? "none" : car.raw()) + ")");
				declined = true;
				return null;
			}
			boolean range = Lib.iap2();
			Iap2NotiMsg out = Ident.electric((Iap2NotiMsg) msg, range);
			Status.offered(range);
			Bus.step("CarPlay: told the phone the car is electric" + (range ? ", range offered" : "; range left out (library change not in)")
					+ " (car data: " + car.raw() + ")");
			return out;
		} catch (Throwable t) {
			Bus.warn("identify", t);
			return null;
		}
	}

	/**
	 * Whether the car should offer to take the phone's route guidance: preconditioning reads the route. For YAWL
	 * Wireless's choice about it.
	 */
	public static Object routeWanted(Object unused) {
		try {
			return Conf.on("ev.precondition", false) ? Boolean.TRUE : null;
		} catch (Throwable t) {
			return null;
		}
	}

	/** Route guidance start: nothing to add (Object[] {names, sourceName, sourceSupport, Parcel}). */
	public static Object routeStart(Object args) {
		return null;
	}

	/** A route guidance update (Parcel, read from where it stands; the caller puts it back). */
	public static Object routeUpdate(Object p) {
		try {
			if (!(p instanceof Parcel)) return null;
			if (!Conf.on("ev.precondition", false) && state < 0) return null;
			Iap2NotiMsg.Iap2ObjGroup g = new Iap2NotiMsg((Parcel) p).getItemGroup();
			for (int i = 0; i < g.getItemCnt(); i++) {
				int id = g.getItemId(i);
				if (id == RG_STATE) state = first(g.getIntArrayByIndex(i), state);
				else if (id == RG_DISTANCE_LEFT) meters = first(g.getIntArrayByIndex(i), meters);
				else if (id == RG_TIME_LEFT) seconds = first(g.getLongArrayByIndex(i), seconds);
				else if (id == RG_DESTINATION) {
					String[] s = g.getStringArrayByIndex(i);
					if (s != null && s.length > 0) destination = s[0];
				}
			}
			final boolean active = state == ROUTE_SET || state == REROUTING || state == PROCEED;
			if (!active) {
				meters = -1;
				seconds = -1;
				destination = null;
			}
			final boolean charger = active && Charger.dc(destination);
			final int m = meters;
			final long s = seconds;
			Car.onMain(new Runnable() {
				@Override
				public void run() {
					precond.route("Apple Maps", charger, m, s);
				}
			});
		} catch (Throwable t) {
			Bus.warn("routeUpdate", t);
		}
		return null;
	}

	/**
	 * Every event from the phone: it started (15) or stopped (16) asking for the car's
	 * status.
	 */
	public static void event(int what) {
		try {
			if (what == VEHICLE_STATUS_START || what == VEHICLE_STATUS_STOP) Status.started(what == VEHICLE_STATUS_START);
		} catch (Throwable t) {
			Bus.warn("event " + what, t);
		}
	}

	private static int first(int[] a, int def) {
		return a != null && a.length > 0 ? a[0] : def;
	}

	private static long first(long[] a, long def) {
		return a != null && a.length > 0 ? a[0] : def;
	}
}
