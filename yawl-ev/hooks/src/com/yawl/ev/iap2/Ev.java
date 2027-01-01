package com.yawl.ev.iap2;

import android.os.Parcel;

import com.tcc.iap2.Iap2NotiMsg;
import com.yawl.ev.car.Bus;
import com.yawl.ev.car.Car;
import com.yawl.ev.car.Conf;
import com.yawl.ev.car.Expert;
import com.yawl.ev.car.Plugs;
import com.yawl.ev.car.Precond;

/**
 * YAWL EV in the factory iAP2 server (CarPlay). YAWL Wireless calls identify, routeWanted and routeUpdate at its
 * extension points, the server itself linked, event and routeOver. Each catches everything, and returns null for "leave
 * the factory's as it is".
 */
public final class Ev {
	/** The version of YAWL Wireless's extension points this was built for (its Yawl.ADDON_API). */
	public static final int YAWL_API = 1;

	// route guidance update parameters
	static final int RG_STATE = 1, RG_DESTINATION = 4, RG_TIME_LEFT = 6, RG_DISTANCE_LEFT = 7;
	/** The server's events: the phone took the identification, it starts and stops asking for the car's status, the link gave up. */
	private static final int IDENTIFIED = 0, STATUS_START = 15, STATUS_STOP = 16, LINK_DEAD = 53;
	/** In a wish for route guidance: the car can warm its battery on the way to a charger, so say where one is. */
	private static final int PRECONDITIONS = 4, PRECONDITIONS_STOPS = 5;

	private static final Precond precond = new Precond();
	private static final Trip trip = new Trip();
	private static boolean declined;

	static {
		Bus.from("ev.iap2");
	}

	private Ev() {}

	/** The identification, just before it is written: a copy with the electric parts, or null. */
	public static Object identify(Object msg) {
		try {
			if (!(msg instanceof Iap2NotiMsg)) return null;
			Car car = Car.get();
			if (car == null || !car.electric()) {
				if (!declined) Bus.step("CarPlay: not told the car is electric (car data: " + (car == null ? "none" : car.raw()) + ")");
				declined = true;
				return null;
			}
			boolean status = Link.ready(), maps = Conf.on("ev.maps", true);
			String said = "CarPlay: told the phone the car is electric";
			if (status) {
				int plugs = Plugs.now(), adapter = Plugs.adapter();
				Link.add(Link.IDENTIFY, Ident.VEHICLE_INFO, maps ? Maps.plugs(plugs, adapter, Maps.fastest(Expert.now(), car.capacityWh())) : null);
				Link.add(Link.IDENTIFY, Ident.VEHICLE_STATUS, maps ? Maps.offer() : null);
				Link.add(Link.ROUTE, Link.TOP, Conf.on("ev.precondition", true) ? new Params().flag(PRECONDITIONS).flag(PRECONDITIONS_STOPS).bytes() : null);
				Status.offered(maps);
				said += maps ? ", range and energy offered, plugs " + Plugs.name(plugs, adapter) : ", range offered";
			}
			Bus.step(said + " (car data: " + car.raw() + ")");
			return Ident.electric((Iap2NotiMsg) msg, status);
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
			return Conf.on("ev.precondition", true) ? Boolean.TRUE : null;
		} catch (Throwable t) {
			return null;
		}
	}

	/** A route guidance update (Parcel, read from where it stands; the caller puts it back). */
	public static Object routeUpdate(Object p) {
		try {
			if (!(p instanceof Parcel)) return null;
			synchronized (trip) {
				if (!Conf.on("ev.precondition", true) && trip.state < 0) return null;
				read(new Iap2NotiMsg((Parcel) p).getItemGroup());
				trip.updated();
				tell();
			}
		} catch (Throwable t) {
			Bus.warn("routeUpdate", t);
		}
		return null;
	}

	private static void read(Iap2NotiMsg.Iap2ObjGroup g) {
		for (int i = 0; i < g.getItemCnt(); i++) if (g.getItemId(i) == RG_STATE) trip.state = first(g.getIntArrayByIndex(i), trip.state);
		byte[] stop = Link.ready() ? Link.stop() : null;
		if (trip.state == Trip.NONE) return; // what comes with it is empty
		boolean loading = trip.state == Trip.LOADING; // then what is empty is only not there yet
		Boolean fast = stop == null ? null : Maps.fast(stop);
		if (fast != null || stop != null && !loading) trip.fast = fast;
		for (int i = 0; i < g.getItemCnt(); i++) {
			int id = g.getItemId(i);
			if (id == RG_DISTANCE_LEFT) trip.meters = first(g.getIntArrayByIndex(i), trip.meters);
			else if (id == RG_TIME_LEFT) trip.seconds = first(g.getLongArrayByIndex(i), trip.seconds);
			else if (id == RG_DESTINATION) {
				String[] s = g.getStringArrayByIndex(i);
				if (s != null && s.length > 0 && !(loading && "".equals(s[0]))) trip.to(s[0], stop != null);
			}
		}
	}

	/** What the trip is now, for the car. */
	private static void tell() {
		if (trip.between()) return;
		final boolean charger = trip.charger();
		final int meters = trip.meters;
		final long seconds = trip.seconds;
		Car.onMain(new Runnable() {
			@Override
			public void run() {
				precond.route("Apple Maps", charger, meters, seconds);
			}
		});
	}

	/**
	 * The car stops asking for the phone's route: the phone gave turn-by-turn up, and no update says so any more. The
	 * same goes for a phone that is gone. The car would go on warming.
	 */
	public static void routeOver() {
		try {
			synchronized (trip) {
				trip.clear();
				tell();
			}
		} catch (Throwable t) {
			Bus.warn("routeOver", t);
		}
	}

	/** The server has a new link to a phone, not yet identified (0: none). */
	public static void linked(long handle) {
		try {
			routeOver();
			if (handle != 0 && Link.ready() && !Link.attach()) Bus.step("CarPlay: battery and range left out, this link is not as expected");
		} catch (Throwable t) {
			Bus.warn("linked", t);
		}
	}

	/** Every event from the phone: they come by thousands. */
	public static void event(int what) {
		try {
			int asks = asks(what);
			if (what == LINK_DEAD) routeOver();
			if (what != IDENTIFIED && asks < 0 || !Link.ready()) return;
			if (asks >= 0) Status.started(asks > 0);
			else if (Link.refused()) {
				Status.rangeOnly();
				Bus.step("CarPlay: the phone did not take the battery and plug details; it goes on without them");
			}
		} catch (Throwable t) {
			Bus.warn("event " + what, t);
		}
	}

	/** What an event says of the phone's wish for the car's status: 1 it asks, 0 not any more (nobody is there either), -1 nothing. */
	static int asks(int what) {
		return what == STATUS_START ? 1 : what == STATUS_STOP || what == LINK_DEAD ? 0 : -1;
	}

	private static int first(int[] a, int def) {
		return a != null && a.length > 0 ? a[0] : def;
	}

	private static long first(long[] a, long def) {
		return a != null && a.length > 0 ? a[0] : def;
	}
}
