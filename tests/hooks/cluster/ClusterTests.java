package com.yawl.hooks;

import com.hkmc.cluster.NavigationCluster;

import java.lang.reflect.Field;
import java.util.Locale;

/** Host tests for what a phone's route puts on the cluster: each message with its numbers, in order. */
public final class ClusterTests {
	private static int failed;

	public static int run() throws Exception {
		failed = 0;
		// far: the phone's arrow, and "no bar"
		says("right in 0.7 mi", turn(Turns.RIGHT, "0.7", Turns.MILES, 1127), "turn 67 65535 90 0.7 0 0 2 0 -1");
		// near: the car's own turn, and the bar running down
		says("right in 500 ft", turn(Turns.RIGHT, "500", Turns.FEET, 152), "turn 13 0 90 500.0 0 0 3 30 0");
		says("left in 50 ft", turn(Turns.LEFT, "50", Turns.FEET, 15), "turn 13 0 270 50.0 0 0 3 10 0");
		says("just near", turn(Turns.STRAIGHT, "450", Turns.METERS, Turns.NEAR - 1), "turn 13 0 0 450.0 0 0 0 90 0");
		says("not yet near", turn(Turns.STRAIGHT, "460", Turns.METERS, Turns.NEAR), "turn 65 65535 0 460.0 0 0 0 0 -1");
		// the car has no turn of its own for these: the phone's arrow stays
		says("merge in 100 ft", turn(Turns.MERGE, "100", Turns.FEET, 30), "turn 86 65535 0 100.0 0 0 3 0 -1");
		// no distance said
		says("no distance", turn(Turns.RIGHT, null, Turns.NO_SCALE, -1), "turn 67 65535 90 0.0 -3 0 15 0 -1");
		// the destination, never a stop on the way or a charging station
		Told t = new Told();
		cluster(t, -1).arrival("12", Turns.MILES, 19312, -1);
		says("arrival", t, "arrival 12.0 0 2 255 255 0 1 0.0 -1 0");
		// the route is over: no arrow, as the car's own navigation has it without a route; said once
		t = new Told();
		Cluster c = cluster(t, Turns.RIGHT);
		c.over(false);
		c.over(false);
		says("route over", t, "turn 8 0 0 0.0 -1 0 0 0 -1; alive false; status 1");
		// the car's own navigation took over: its arrow stays, also when the session ends later
		t = new Told();
		c = cluster(t, Turns.RIGHT);
		c.over(true);
		c.over(false);
		says("the car guides", t, "");
		// no route was on
		t = new Told();
		c = cluster(t, -1);
		set(c, "live", false);
		c.over(false);
		says("no route", t, "");
		return failed;
	}

	private static Told turn(int icon, String shown, int scale, long meters) throws Exception {
		Told t = new Told();
		cluster(t, icon).turn(icon, shown, scale, meters, null);
		return t;
	}

	/** A route under way with this arrow already told, so that nothing goes to the timeline (it needs Android). */
	private static Cluster cluster(Told t, int icon) throws Exception {
		Cluster c = new Cluster("test");
		set(c, "cluster", t);
		set(c, "live", true);
		set(c, "arrivalSaid", true);
		set(c, "icon", icon);
		return c;
	}

	private static void set(Object o, String name, Object v) throws Exception {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(o, v);
	}

	private static void says(String what, Told t, String want) {
		if (!want.equals(t.said)) {
			System.out.println("FAIL cluster " + what + ": want " + want + ", got " + t.said);
			failed++;
		}
	}

	private static final class Told extends NavigationCluster {
		String said = "";

		Told() {
			super(null);
		}

		private void add(String s) {
			said += said.length() == 0 ? s : "; " + s;
		}

		@Override
		public void responseNaviAliveStatus(boolean alive) {
			add("alive " + alive);
		}

		@Override
		public void updateOperationStatus(int status) {
			add("status " + status);
		}

		@Override
		public void updateTBTInfo(int type, int side, float way, float dist, int distErr, int combi, int scale, int bar, int barErr) {
			add(String.format(Locale.US, "turn %d %d %.0f %.1f %d %d %d %d %d", type, side, way, dist, distErr, combi, scale, bar, barErr));
		}

		@Override
		public void updateTBTSubInfo(float dist, int distErr, int unit, int h, int m, int timeType, int timeFormat, float heading,
				int headingErr, int point) {
			add(String.format(Locale.US, "arrival %.1f %d %d %d %d %d %d %.1f %d %d", dist, distErr, unit, h, m, timeType, timeFormat,
					heading, headingErr, point));
		}
	}
}
