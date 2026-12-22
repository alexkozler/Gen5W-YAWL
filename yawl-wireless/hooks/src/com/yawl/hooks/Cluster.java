package com.yawl.hooks;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.text.format.DateFormat;

import com.hkmc.cluster.NavigationCluster;
import com.hkmc.usm.USMManager;

import java.util.Calendar;

/**
 * The phone's route on the cluster and head-up display, through the factory's cluster client: the
 * next arrow with its distance and road, and the distance and time to arrival. CarPlay and Android
 * Auto each keep one in their own app. While it is on, the daemon has the car's own navigation give
 * way there ("<app>.guidance on").
 */
public final class Cluster {
	/** The map is ready: what the car's own navigation says once it has started. */
	private static final int READY = 1;
	/** The turn the car's own navigation shows without a route. */
	private static final int NO_ROUTE = 8;
	/** The factory's "no side streets", and its errors: no bar, no compass heading, no distance. */
	private static final int NO_STREETS = 65535, NO_BAR = -1, NO_HEADING = -1, NO_DISTANCE = -3, INVALID = -1;
	private static final int ARRIVES_AT = 1, NO_TIME = 0, HOURS_12 = 1, HOURS_24 = 2, DESTINATION = 0;

	/** The car's own navigation keeps this up to date: whether it has a route. */
	private static final String CAR_ROUTE = "com.mnsoft.navi.action.Route_Guide_Status";

	private final String src;
	private Context context;
	private NavigationCluster cluster;
	private boolean live, whole;
	private String choice;
	private int want, step;
	private int icon = -1;
	private String road, dest;
	private boolean arrivalSaid;

	/** src: the app's short name, as in its events ("dipo", "gpm"). */
	public Cluster(String src) {
		this.src = src;
	}

	/** Claims the cluster for the phone's route, the way the factory does. Nothing more when it has it. */
	public synchronized boolean on(Context c) {
		if (c == null) return false;
		String u = Yawl.conf("tbt.units", "car");
		if (!u.equals(choice)) want = Turns.units(choice = u, "car".equals(u) ? carUnit(c) : -1);
		String r = Yawl.conf("tbt.round", "0");
		step = r.equals("10") ? 10 : r.equals("5") ? 5 : 0;
		if (live) return true;
		context = c;
		if (cluster == null) cluster = new NavigationCluster(c);
		whole = DateFormat.is24HourFormat(c);
		cluster.responseNaviAliveStatus(true);
		cluster.updateOperationStatus(READY);
		live = true;
		Yawl.ev(src + ".guidance", "on");
		Yawl.step(src, "route started on the phone: turn-by-turn on the cluster (" + (want == Turns.UNITS_KM ? "km"
				: want == Turns.UNITS_MI ? "miles" : "the phone's units") + ")");
		return true;
	}

	private static int carUnit(Context c) {
		try {
			return new USMManager(c).getDistanceSpeedUnit();
		} catch (RuntimeException e) {
			return -1; // no user settings service on this build: the phone's own units
		}
	}

	/** The phone stopped guiding, gave turn-by-turn back, or went away. */
	public synchronized void off(String why) {
		if (!live) return;
		over(carGuides());
		Yawl.ev(src + ".guidance", "off");
		Yawl.step(src, "turn-by-turn off the cluster: " + why);
	}

	/** Takes the last arrow away. When the car's own navigation guides, the cluster is already its own. */
	void over(boolean carGuides) {
		if (!live) return;
		live = false;
		icon = -1;
		road = dest = choice = null;
		arrivalSaid = false;
		if (carGuides) return;
		cluster.updateTBTInfo(NO_ROUTE, 0, 0f, 0f, INVALID, 0, 0, 0, NO_BAR);
		cluster.responseNaviAliveStatus(false);
		cluster.updateOperationStatus(READY);
	}

	private boolean carGuides() {
		Intent i = context.registerReceiver(null, new IntentFilter(CAR_ROUTE)); // the last one, at once: nothing stays registered
		int route = i == null ? 0 : i.getIntExtra("ROUTE_GUIDE_STATE", 0);
		return route == 1 || route == 3; // set, or picked and guiding
	}

	/**
	 * The next arrow, how far it is (the phone's text and scale, and meters), and its road. A near one goes out as
	 * the car's own navigation sends it, its turn type with the bar running down. Sent each time the phone says it,
	 * as the factory does: a frame of the car's own navigation may just have come between.
	 */
	public synchronized void turn(int icon, String shown, int scale, long meters, String road) {
		if (!live) return;
		float[] d = Turns.rounded(Turns.distance(shown, scale, meters, want), step);
		float value = d == null ? 0f : d[0];
		int unit = d == null ? Turns.NO_SCALE : (int) d[1], error = d == null ? NO_DISTANCE : 0;
		int own = meters >= 0 && meters < Turns.NEAR ? Turns.own(icon) : -1;
		if (own < 0) {
			cluster.updateTBTInfo(icon, NO_STREETS, Turns.direction(icon), value, error, 0, unit, 0, NO_BAR);
		} else {
			cluster.updateTBTInfo(own, 0, Turns.ownWay(icon), value, error, 0, unit, Turns.bar(meters), 0);
		}
		if (road != null && road.length() > 0 && !road.equals(this.road)) {
			NavigationCluster.CrossroadName c = new NavigationCluster.CrossroadName();
			c.name = road;
			try {
				cluster.updateTPCrossroadName(c);
			} catch (IllegalArgumentException e) {
				// a name the cluster refuses: the arrow still shows
			}
			this.road = road;
		} else if (icon == this.icon) {
			return;
		}
		this.icon = icon;
		Yawl.step(src, "next: " + Turns.name(icon) + (d == null ? "" : " in " + Turns.words(d)));
	}

	/** Distance (as for turn) and seconds to the destination; -1 for what the phone did not say. */
	public synchronized void arrival(String shown, int scale, long meters, long seconds) {
		if (!live) return;
		float[] d = Turns.distance(shown, scale, meters, want);
		if (d == null && seconds < 0) return;
		int h = 255, m = 255;
		if (seconds >= 0) {
			Calendar at = Calendar.getInstance();
			at.setTimeInMillis(System.currentTimeMillis() + seconds * 1000);
			h = at.get(Calendar.HOUR_OF_DAY);
			m = at.get(Calendar.MINUTE);
		}
		if (!arrivalSaid) Yawl.step(src, "arrival: " + Turns.words(d) + (seconds < 0 ? "" : " at " + h + (m < 10 ? ":0" : ":") + m));
		arrivalSaid = true;
		cluster.updateTBTSubInfo(d == null ? 0f : d[0], d == null ? NO_DISTANCE : 0, d == null ? Turns.NO_SCALE : (int) d[1],
				h, m, seconds < 0 ? NO_TIME : ARRIVES_AT, whole ? HOURS_24 : HOURS_12, 0f, NO_HEADING, DESTINATION);
	}

	/** The destination's name. */
	public synchronized void destination(String name) {
		if (!live || name == null || name.length() == 0 || name.equals(dest)) return;
		dest = name;
		NavigationCluster.DestinationName n = new NavigationCluster.DestinationName();
		n.type = 0;
		n.name = name;
		try {
			cluster.updateTPFlexibleDestinationName(n);
		} catch (IllegalArgumentException e) {
			// as for a road
		}
	}
}
