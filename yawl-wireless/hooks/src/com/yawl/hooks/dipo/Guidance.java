package com.yawl.hooks.dipo;

import com.yawl.hooks.Cluster;
import com.yawl.hooks.Turns;
import com.tcc.iap2.Iap2NotiMsg;

import java.util.HashMap;
import java.util.Map;

/**
 * The phone's route guidance on the cluster and head-up display: reads Apple's route guidance messages and hands
 * the arrow, the road and the arrival to Cluster. Without it nothing of a CarPlay route reaches the cluster.
 * Called on the thread the iAP2 messages come in on, so one message at a time.
 */
final class Guidance {
	// RouteGuidanceUpdate items
	private static final int RG_STATE = 1, RG_DEST = 4, RG_LEFT_TIME = 6, RG_LEFT = 7, RG_LEFT_TEXT = 8,
			RG_LEFT_UNITS = 9, RG_DIST = 10, RG_DIST_TEXT = 11, RG_DIST_UNITS = 12,
			RG_CURRENT = 13;
	// RouteGuidanceManeuverUpdate items
	private static final int MAN_INDEX = 1, MAN_TEXT = 2, MAN_TYPE = 3, MAN_ROAD = 4, MAN_SIDE = 8, MAN_JUNCTION = 9,
			MAN_EXIT_ANGLE = 11;
	// route guidance states
	private static final int NO_ROUTE = 0, ROUTE_SET = 1, ARRIVED = 2, REROUTING = 5, PROCEED_TO_ROUTE = 6;

	private static Guidance one;

	private final Map<Integer, int[]> turns = new HashMap<Integer, int[]>(); // index -> type, side, junction, angle, has angle
	private final Map<Integer, String> roads = new HashMap<Integer, String>();
	private final Cluster cluster = new Cluster("dipo");
	/** The phone works out a new way: it has no route for half a second in between. When it ends there, guidanceOff comes. */
	private boolean rerouting;
	private int state = -1;
	private int current = -1;
	private long meters = -1;
	private String shown;
	private int units = -1;
	private String dest;
	// to the destination
	private long left = -1, seconds = -1;
	private String leftShown;
	private int leftUnits = -1;

	static synchronized Guidance get() {
		if (one == null) one = new Guidance();
		return one;
	}

	synchronized void note(int what, Object msg) {
		if (!(msg instanceof Iap2NotiMsg)) return;
		Iap2NotiMsg.Iap2ObjGroup g = ((Iap2NotiMsg) msg).getItemGroup();
		if (g == null) return;
		if (what == 120) update(g);
		else if (what == 121) maneuver(g);
		// 122 (lanes): the cluster's lane codes are not known yet, so lanes stay off
	}

	private void update(Iap2NotiMsg.Iap2ObjGroup g) {
		for (int i = 0, n = g.getItemCnt(); i < n; i++) {
			switch (g.getItemId(i)) {
				case RG_STATE:
					state = num(g, i, state);
					break;
				case RG_DEST:
					dest = text(g, i, dest);
					break;
				case RG_LEFT_TIME:
					long[] t = g.getLongArrayByIndex(i);
					if (t != null && t.length > 0) seconds = t[0];
					break;
				case RG_LEFT:
					left = meters(g, i, left);
					break;
				case RG_LEFT_TEXT:
					leftShown = text(g, i, leftShown);
					break;
				case RG_LEFT_UNITS:
					leftUnits = num(g, i, leftUnits);
					break;
				case RG_DIST:
					meters = meters(g, i, meters);
					break;
				case RG_DIST_TEXT:
					shown = text(g, i, shown);
					break;
				case RG_DIST_UNITS:
					units = num(g, i, units);
					break;
				case RG_CURRENT:
					current = num(g, i, current);
					break;
				default:
					break;
			}
		}
		if (state == NO_ROUTE) {
			if (rerouting) forget(); // the old way's turns; its last arrow stays until the new one is there
			else stop("the phone has no route");
			return;
		}
		if (state == REROUTING || guides()) rerouting = state == REROUTING;
		show();
	}

	private void maneuver(Iap2NotiMsg.Iap2ObjGroup g) {
		int index = -1, type = -1, side = 0, junction = 0, angle = 0;
		boolean hasAngle = false;
		String words = null, road = null;
		for (int i = 0, n = g.getItemCnt(); i < n; i++) {
			switch (g.getItemId(i)) {
				case MAN_INDEX:
					index = num(g, i, -1);
					break;
				case MAN_TEXT:
					words = text(g, i, null);
					break;
				case MAN_TYPE:
					type = num(g, i, -1);
					break;
				case MAN_ROAD:
					road = text(g, i, null);
					break;
				case MAN_SIDE:
					side = num(g, i, 0);
					break;
				case MAN_JUNCTION:
					junction = num(g, i, 0);
					break;
				case MAN_EXIT_ANGLE:
					int[] a = g.getIntArrayByIndex(i);
					if (a != null && a.length > 0) {
						angle = (short) a[0]; // signed 16-bit
						hasAngle = true;
					}
					break;
				default:
					break;
			}
		}
		if (index < 0 || type < 0) return;
		turns.put(index, new int[] {type, side, junction, angle, hasAngle ? 1 : 0});
		road = Maneuvers.label(type, words, road);
		if (road != null) roads.put(index, road);
		if (index == current) show();
	}

	private boolean guides() {
		return state == ROUTE_SET || state == ARRIVED || state == PROCEED_TO_ROUTE;
	}

	private void show() {
		if (!guides()) return; // loading, rerouting: keep the last
		if (!cluster.on(DipoHook.context())) return;
		cluster.destination(dest);
		cluster.arrival(leftShown, Maneuvers.scale(leftUnits), left, seconds);
		int[] t = turns.get(current);
		if (state == ARRIVED) {
			cluster.turn(Turns.ARRIVED, shown, Maneuvers.scale(units), meters, null);
		} else if (t != null) { // else its maneuver has not come yet
			cluster.turn(Maneuvers.icon(t[0], t[1], t[2], t[3], t[4] == 1), shown, Maneuvers.scale(units), meters, roads.get(current));
		}
	}

	/** The phone stopped guiding, gave turn-by-turn back, or went away. */
	synchronized void stop(String why) {
		rerouting = false;
		cluster.off(why);
		forget();
	}

	private void forget() {
		turns.clear();
		roads.clear();
		state = current = units = leftUnits = -1;
		meters = left = seconds = -1;
		shown = leftShown = dest = null;
	}

	/** An unsigned 32-bit distance. */
	private static long meters(Iap2NotiMsg.Iap2ObjGroup g, int i, long def) {
		int[] a = g.getIntArrayByIndex(i);
		return a != null && a.length > 0 ? a[0] & 0xFFFFFFFFL : def;
	}

	private static int num(Iap2NotiMsg.Iap2ObjGroup g, int i, int def) {
		int[] a = g.getIntArrayByIndex(i);
		return a != null && a.length > 0 ? a[0] : def;
	}

	private static String text(Iap2NotiMsg.Iap2ObjGroup g, int i, String def) {
		String[] a = g.getStringArrayByIndex(i);
		return a != null && a.length > 0 ? a[0] : def;
	}
}
