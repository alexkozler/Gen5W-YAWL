package com.yawl.hooks.gpm;

import com.yawl.hooks.Turns;

import java.io.ByteArrayOutputStream;

/** Host tests for the Android Auto hooks' pure parts: cluster arrows, distance units, density. */
public final class GpmTests {
	private static int failed;

	public static int run() {
		failed = 0;
		// anticlockwise roundabouts keep the factory's icons where they draw
		arrow("straight on", 0x60, 0, 13, 2, 180, 2, false);
		arrow("first exit right", 0x63, 90, 13, 2, 90, 1, false);
		arrow("slight right", 0x61, 45, 13, 2, 135, 0, false);
		arrow("sharp right", 0x64, 135, 13, 2, 45, 0, false);
		arrow("back", 0x66, 180, 13, 2, 0, 0, false);
		arrow("left", 0x69, 270, 13, 2, 270, 3, false);
		// the two the factory picks that draw nothing take the next icon that does
		arrow("sharp left", 0x68, 225, 13, 2, 315, 0, false);
		arrow("slight left", 0x6b, 315, 13, 2, 225, 0, false);
		// the phone's side no longer picks the family
		arrow("phone says left, car anticlockwise", 0x63, 90, 13, 1, 90, 1, false);
		// clockwise: mirrored, own family
		arrow("clockwise first exit left", 0xc9, 270, 13, 1, 90, 1, true);
		arrow("clockwise straight on", 0xc0, 0, 13, 1, 180, 2, true);
		arrow("clockwise slight left", 0xcb, 315, 13, 1, 135, 0, true);
		arrow("clockwise slight right", 0xc1, 45, 13, 1, 225, 0, true);
		// no angle: the exit number
		arrow("no angle, exit 1", 0x63, 90, 13, 2, -1, 1, false);
		arrow("no angle, exit 2", 0x60, 0, 13, 2, -1, 2, false);
		arrow("no angle, exit 3", 0x69, 270, 13, 2, -1, 3, false);
		arrow("no angle, exit 3 clockwise", 0xc3, 90, 13, 2, -1, 3, true);
		arrow("no angle, exit 5", 0x60, 0, 13, 2, -1, 5, false);
		arrow("angle past 360", 0x63, 90, 13, 2, 450, 1, false);
		// leaving a roundabout
		arrowKeep("exit anticlockwise", 32, 12, 2, false);
		arrowKeep("exit clockwise", 33, 12, 1, true);
		// the spinner is never sent: a turn without a side goes straight, an unknown one not at all
		long a = Tbt.arrow(64, 0, 4, 3, 0, 0, false);
		eq("turn without side", 65, (int) a);
		eq("unknown not sent", 1, (int) Tbt.arrow(64, 90, 0, 3, 0, 0, false) < 0 ? 1 : 0);
		// other arrows pass through
		long t = Tbt.arrow(67, 90, 4, 2, 0, 0, false);
		eq("right turn type", 67, (int) t);
		eq("right turn direction", 90, (int) (t >>> 32));
		eq("destination", 3, (int) Tbt.arrow(3, 0, 19, 3, 0, 0, true));

		// units: km keeps metres for the factory to show m/km
		dist("km from miles", Tbt.units(1609, 1000, 4, Tbt.UNITS_KM), 1000, 1);
		dist("km from feet", Tbt.units(100, 328000, 6, Tbt.UNITS_KM), 328000, 1);
		dist("km already", Tbt.units(400, 400000, 1, Tbt.UNITS_KM), 400000, 1);
		dist("miles from metres", Tbt.units(2012, 2000, 1, Tbt.UNITS_MI), 1300, 4);
		dist("miles from km", Tbt.units(20000, 20000, 2, Tbt.UNITS_MI), 12000, 4);
		dist("feet below a tenth of a mile", Tbt.units(100, 100000, 1, Tbt.UNITS_MI), 330000, 6);
		dist("yards stay", Tbt.units(100, 109000, 7, Tbt.UNITS_MI), 109000, 7);
		dist("phone's units", Tbt.units(100, 100000, 1, Tbt.UNITS_PHONE), 100000, 1);
		dist("no distance", Tbt.units(-1, -1000, 1, Tbt.UNITS_MI), -1000, 1);
		eq("want km", Tbt.UNITS_KM, Tbt.want("km", 1));
		eq("want car miles", Tbt.UNITS_MI, Tbt.want("car", 1));
		eq("want car unknown", Tbt.UNITS_PHONE, Tbt.want("car", -1));

		// density: scaled for each screen size, factory when off or out of range
		eq("density off", -1, Tbt.densityWanted("factory"));
		eq("density junk", -1, Tbt.densityWanted("big"));
		eq("density too low", -1, Tbt.densityWanted("100"));
		eq("density 200", 200, Tbt.densityWanted(" 200 "));
		eq("1920 screen", 200, Tbt.density(240, 200));
		eq("1280 screen", 133, Tbt.density(160, 200));
		eq("bigger", 213, Tbt.density(160, 320));
		eq("factory", 160, Tbt.density(160, -1));
		route();
		chargers();
		lanes();
		zero();

		// picture and sound: off, or on with a correction
		eq("sync off", Sync.OFF, Sync.wanted("0", "30"));
		eq("sync on", 0, Sync.wanted("1", "0"));
		eq("sync on, as 0.4.6.63 saved it", 0, Sync.wanted("-100", "0"));
		eq("sync later", 100, Sync.wanted("1", "100"));
		eq("sync sooner", -50, Sync.wanted("1", " -50 "));
		eq("sync junk", 0, Sync.wanted("1", "yes"));
		eq("sync out of range", 0, Sync.wanted("1", "5000"));
		eq("slider, nearest step", 30, Adjust.steps(26));
		eq("slider, nearest step, sooner", -30, Adjust.steps(-26));
		eq("slider, its end", 200, Adjust.steps(900));
		eq("slider, its other end", -200, Adjust.steps(-900));
		eq("slider says later", 1, Adjust.words(30).equals("Picture 0.03 s later") ? 1 : 0);
		eq("slider says sooner", 1, Adjust.words(-120).equals("Picture 0.12 s sooner") ? 1 : 0);
		eq("driver's side: the car's", 0, Gpm.side("car", 0));
		eq("  the car's on the right", 1, Gpm.side("car", 1));
		eq("  not known to the car", 3, Gpm.side("car", 3));
		eq("  left as set", 0, Gpm.side("left", 1));
		eq("  right as set", 1, Gpm.side("right", 3));
		eq("slider says nothing changed", 1, Adjust.words(0).equals("No adjustment") ? 1 : 0);
		eq("a video app", 1, Sync.video("YouTube") ? 1 : 0);
		eq("a video app, other case", 1, Sync.video(" youtube ") ? 1 : 0);
		for (String app : new String[] {"Spotify", "YouTube Music", "Maps", "Google Maps", "Waze", "Pocket Casts", ""})
			eq("not a video app: " + app, 0, Sync.video(app) ? 1 : 0);
		return failed;
	}

	/** The next stop and the charger there, as Google Maps sent them to an Ioniq 5 (egmp-aa-ev-feat): a trip with two charging stops. */
	private static void chargers() {
		Route r = new Route();
		eq("no stop yet", -1, r.stopMeters);
		check("two chargers, then home", r.read(0x8006, join(block(1, block(1, num(1, 8))),
				block(2, join(text(1, "Fast Co, 1 Main St"), block(2, join(num(1, 77400), num(2, 350000), num(3, 1432))))),
				block(2, join(text(1, "Second, 2 Main St"), block(2, join(num(1, 61859), num(2, 240000), num(3, 600))))),
				block(2, text(1, "Home, Town")))));
		same("the next stop", "Fast Co", r.stop);
		eq("its charger's power", 350000, r.watts);
		same("the route still ends at home", "Home", r.destination);
		eq("how far is not known yet", -1, r.stopMeters);
		byte[] far = block(2, join(block(1, join(num(1, 126800), text(2, "79"), num(3, 4))), num(3, 6371)));
		check("one distance comes: the next stop's", r.read(0x8007, far));
		eq("meters to it", 126800, r.stopMeters);
		eq("seconds to it", 6371, r.stopSeconds);
		check("the next step, no stops in it", r.read(0x8006, block(1, block(1, num(1, 7)))));
		eq("the charger stays", 350000, r.watts);
		eq("so does its distance", 126800, r.stopMeters);
		check("past the first: the second is next", r.read(0x8006, join(
				block(2, join(text(1, "Second, 2 Main St"), block(2, join(num(1, 61859), num(2, 240000), num(3, -1))))), block(2, text(1, "Home, Town")))));
		same("the next stop now", "Second", r.stop);
		eq("its power", 240000, r.watts);
		eq("the first one's distance is not its own", -1, r.stopMeters);
		check("a distance for each stop", r.read(0x8007, join(block(2, join(block(1, num(1, 9000)), num(3, 600))), block(2, join(block(1, num(1, 64374)), num(3, 3900))))));
		eq("the first is the next stop's", 9000, r.stopMeters);
		eq("the last is the route's", 64374, (int) r.left);
		check("only home is left", r.read(0x8006, block(2, text(1, "Home, Town"))));
		same("home", "Home", r.stop);
		eq("no charger there", 0, r.watts);
	}

	/** Protocol 1.6's route messages, put together here as the phone does. */
	private static void route() {
		Route r = new Route();
		// right onto Main St, then (a second step, not shown) left; two destinations, the last one counts
		byte[] step = join(block(1, join(block(1, num(1, 8)), block(2, text(1, "Main St")), block(4, text(1, "Turn right onto Main St")))),
				block(1, block(1, num(1, 7))), block(2, text(1, "Stop, Elm")), block(2, text(1, "Café Nord\n1 Long Rd, Town")));
		check("a step", r.read(0x8006, step));
		eq("right", Turns.RIGHT, r.icon());
		same("its road", "Main St", r.road);
		same("the last destination, its first line", "Café Nord", r.destination);
		byte[] place = join(block(1, join(block(1, join(num(1, 483), text(2, "0.3"), num(3, 5))), num(2, 41))),
				block(2, join(block(1, join(num(1, 9000), text(2, "5.6"), num(3, 5))), text(2, "3:10 PM"), num(3, 600))),
				block(2, join(block(1, join(num(1, 64374), text(2, "40"), num(3, 4))), text(2, "4:05 PM"), num(3, 3900))),
				block(3, text(1, "Oak Ave")));
		check("a place", r.read(0x8007, place));
		eq("meters to the step", 483, (int) r.meters);
		same("as the phone shows it", "0.3", r.shown);
		eq("in miles", Turns.MILES, r.scale);
		eq("meters to the last destination", 64374, (int) r.left);
		same("as the phone shows it", "40", r.leftShown);
		eq("seconds", 3900, (int) r.seconds);
		eq("the step is still there", Turns.RIGHT, r.icon());
		// a new step clears the old one's road; a cue stands in for it
		check("a step with a cue only", r.read(0x8006, block(1, join(block(1, num(1, 3)), block(4, text(1, "Keep left"))))));
		eq("keep left", Turns.SLIGHT_LEFT, r.icon());
		same("the cue", "Keep left", r.road);
		// a motorway exit: its number is in the cue
		Route e = new Route();
		check("an exit", e.read(0x8006, block(1, join(block(1, num(1, 24)), block(4, join(text(1, "Exit 164A toward Bellevue"), text(1, "Exit 164A"))),
				block(2, text(1, "I-90 E"))))));
		same("its number and road", "Exit 164A I-90 E", e.road);
		check("an exit with a road only", e.read(0x8006, block(1, join(block(1, num(1, 23)), block(2, text(1, "I-90 E"))))));
		same("its road", "I-90 E", e.road);
		check("an exit with a cue only", e.read(0x8006, block(1, join(block(1, num(1, 21)), block(4, text(1, "Exit 3"))))));
		same("its cue", "Exit 3", e.road);
		check("an empty one", r.read(0x8006, new byte[0]));
		eq("changes nothing", Turns.SLIGHT_LEFT, r.icon());
		// others, and broken ones: refused, never thrown
		check("another message", !r.read(0x8004, step));
		check("no bytes", !r.read(0x8006, null));
		for (int n = 1; n < place.length; n++) r.read(0x8007, java.util.Arrays.copyOf(place, n));
		for (int n = 1; n < step.length; n++) r.read(0x8006, java.util.Arrays.copyOf(step, n));
		java.util.Random dice = new java.util.Random(16);
		for (int n = 0; n < 20000; n++) {
			byte[] b = (n % 2 == 0 ? step : place).clone();
			b[dice.nextInt(b.length)] = (byte) dice.nextInt();
			r.read(n % 2 == 0 ? 0x8006 : 0x8007, b);
		}
		check("a number where a block belongs", !new Route().read(0x8006, num(1, 5)));
		// every type has an arrow the cluster draws
		for (int t = -1; t < 60; t++) {
			Route x = new Route();
			x.type = t;
			int i = x.icon();
			if (i == 0x40 || i == 0xAD || i == 0xAE || i == 0xA0 || i < 0x41) fail("type " + t + " gave 0x" + Integer.toHexString(i));
		}
		// roundabouts: the angle runs along the way round, half of it is straight on
		around("half way", 35, -1, 180, 0x60);
		around("a quarter", 35, -1, 90, 0x63);
		around("three quarters", 35, -1, 270, 0x69);
		around("all the way", 35, -1, 360, 0x66);
		around("clockwise, a quarter", 33, -1, 90, 0xC9);
		around("clockwise, three quarters", 33, -1, 270, 0xC3);
		around("first exit", 34, 1, -1, 0x63);
		around("second exit", 34, 2, -1, 0x60);
		around("third exit, clockwise", 32, 3, -1, 0xC3);
	}

	/** What a step looks like by its lanes: one letter an arrow (s, l r slight, L R, 6 7 sharp, U V back), capitals or not, + after one to follow. */
	private static void lanes() {
		// one lane of five leaves: an exit, whatever Maps calls it; a lane for both ways goes on
		for (int type : new int[] {3, 4, 21, 22, 23, 24, 25, 26}) {
			lane("one of five to the right, type " + type, type, "s s s s r+", Turns.OFF_RAMP_RIGHT);
			lane("one of five to the left, type " + type, type, "l+ s s s s", Turns.OFF_RAMP_LEFT);
			lane("one and a half of five, type " + type, type, "s s s sr+ r+", Turns.OFF_RAMP_RIGHT);
			// as many leave as go on, or more: the road splits
			lane("two and two, type " + type, type, "l l r+ r+", Turns.FORK_RIGHT);
			lane("two straight and three, type " + type, type, "l+ l+ l+ s s", Turns.FORK_LEFT);
		}
		lane("one of the two that leave is to be followed", 24, "s s s r r+", Turns.OFF_RAMP_RIGHT);
		lane("one and one stays an exit", 22, "s r+", Turns.OFF_RAMP_RIGHT);
		lane("one and one stays a fork", 25, "l+ s", Turns.FORK_LEFT);
		lane("an exit at a turn stays one", 24, "s R+ R+", Turns.OFF_RAMP_RIGHT);
		lane("a fork without lanes", 26, "", Turns.FORK_RIGHT);
		// staying on the motorway
		lane("past an exit on the right", 3, "s+ s+ s+ r", Turns.PAST_RIGHT);
		lane("past an exit on the left", 4, "l ls+ s+ s+", Turns.PAST_LEFT);
		lane("straight on, others too", 3, "s+ s+ s r", Turns.SLIGHT_LEFT);
		lane("straight on between two exits", 4, "l s+ s+ r", Turns.SLIGHT_RIGHT);
		lane("an exit whose lanes go straight on", 24, "l l s+ s+", Turns.OFF_RAMP_RIGHT);
		// a street: too few lanes, or turns among them
		lane("three lanes stay a keep", 4, "s s r+", Turns.SLIGHT_RIGHT);
		lane("a turn lane beside it stays a keep", 4, "L s s r+", Turns.SLIGHT_RIGHT);
		lane("a lane back beside it stays a keep", 3, "U l+ s s", Turns.SLIGHT_LEFT);
		// from a street onto a motorway
		for (int type : new int[] {13, 14, 15, 17, 25, 26}) {
			lane("two turn left, type " + type, type, "L+ L+ s s", Turns.LEFT);
			lane("a turn and a slight one, type " + type, type, "s r+ R+", Turns.RIGHT);
			lane("a sharp turn, type " + type, type, "6+ s s", Turns.SHARP_LEFT);
		}
		lane("a slight ramp stays one", 14, "s s r+", Turns.SLIGHT_RIGHT);
		lane("a ramp by a lane that goes on too stays one", 13, "s+ L+", Turns.SLIGHT_LEFT);
		// nothing clear, or none of their business
		lane("none to follow", 24, "s s r", Turns.OFF_RAMP_RIGHT);
		lane("all to follow", 26, "r+ r+", Turns.FORK_RIGHT);
		lane("both ways to follow", 22, "l+ s r+", Turns.OFF_RAMP_RIGHT);
		lane("an arrow nobody knows", 4, "s s s ? r+", Turns.SLIGHT_RIGHT);
		lane("a plain turn", 8, "s s s s r+", Turns.RIGHT);
		lane("the destination", 39, "s s s s r+", Turns.ARRIVE);
		lane("twelve lanes", 24, "s s s s s s s s s s s r+", Turns.OFF_RAMP_RIGHT);
		// they belong to their own step
		Route r = new Route();
		r.read(0x8006, laned(4, "s s s s r+"));
		same("in words", "ahead | ahead | ahead | ahead | [slight right]", r.lanes.toString());
		r.read(0x8007, at(800, "0.5", 5));
		r.read(0x8006, block(1, block(1, num(1, 4))));
		eq("the next step has none", Turns.SLIGHT_RIGHT, r.icon());
		check("no words then", r.lanes.toString() == null);
		r.read(0x8006, join(block(1, block(1, num(1, 4))), laned(4, "s s s s r+")));
		eq("nor does it take the ones after it", Turns.SLIGHT_RIGHT, r.icon());
		r = new Route();
		r.read(0x8006, laned(4, "s sr+ ?"));
		same("two in one, and an unknown", "ahead | ahead, [slight right] | ?", r.lanes.toString());
		// the car's own pictures close by
		eq("a fork of the car's", 25, Turns.own(Turns.FORK_LEFT));
		eq("to the left", 270, Turns.ownWay(Turns.FORK_LEFT));
		eq("to the right", 90, Turns.ownWay(Turns.FORK_RIGHT));
		eq("past an exit: the car's exit", 17, Turns.own(Turns.PAST_RIGHT));
		eq("not taken", 0, Turns.ownWay(Turns.PAST_RIGHT));
		eq("the same on the left", 18, Turns.own(Turns.PAST_LEFT));
		eq("not taken", 0, Turns.ownWay(Turns.PAST_LEFT));
	}

	private static void lane(String what, int type, String lanes, int want) {
		Route r = new Route();
		check(what + ": read", r.read(0x8006, laned(type, lanes)));
		eq("lanes, " + what, want, r.icon());
	}

	private static byte[] laned(int type, String lanes) {
		byte[] step = block(1, num(1, type));
		for (String l : lanes.length() == 0 ? new String[0] : lanes.split(" ")) {
			byte[] lane = new byte[0];
			for (int i = 0; i < l.length(); i++) {
				if (l.charAt(i) == '+') continue;
				int shape = "?slrLR67UV".indexOf(l.charAt(i));
				boolean follow = i + 1 < l.length() && l.charAt(i + 1) == '+';
				lane = join(lane, block(1, join(num(1, shape), num(2, follow ? 1 : 0))));
			}
			step = join(step, block(3, lane));
		}
		return block(1, step);
	}

	/** A 0 before any distance is none; one after is the turn itself. */
	private static void zero() {
		Route r = new Route();
		byte[] right = block(1, join(block(1, num(1, 8)), block(2, text(1, "Main St"))));
		byte[] left = block(1, join(block(1, num(1, 7)), block(2, text(1, "Elm"))));
		r.read(0x8006, right);
		r.read(0x8007, at(0, "0", 6));
		eq("parked, 0 ft: no distance", -1, (int) r.meters);
		check("parked, 0 ft: no text", r.shown == null && r.scale == Turns.NO_SCALE);
		r.read(0x8007, at(3, "0", 6)); // what the car's phone says at the start of a route
		eq("parked, 3 meters that read 0 ft: no distance", -1, (int) r.meters);
		check("parked, 3 meters that read 0 ft: no text", r.shown == null && r.scale == Turns.NO_SCALE);
		r.read(0x8007, block(1, block(1, num(1, 1))));
		eq("a meter without a text: no distance", -1, (int) r.meters);
		r.read(0x8007, at(120, "400", 6));
		eq("under way", 120, (int) r.meters);
		same("under way", "400", r.shown);
		r.read(0x8007, at(0, "0", 6));
		eq("at the turn: 0", 0, (int) r.meters);
		same("at the turn: 0", "0", r.shown);
		r.read(0x8007, at(3, "0", 6));
		same("still at the turn: 0", "0", r.shown);
		r.read(0x8006, right); // the same step again
		r.read(0x8007, at(0, "0", 6));
		eq("the same step said again: still 0", 0, (int) r.meters);
		r.read(0x8006, left);
		r.read(0x8007, at(0, "0", 6));
		eq("the next step, 0 of the old one", -1, (int) r.meters);
		r.read(0x8007, at(15, "50", 6));
		eq("its own", 15, (int) r.meters);
		r.read(0x8007, block(1, block(1, text(2, "50"))));
		eq("a text without meters stays", -1, (int) r.meters);
		same("a text without meters stays", "50", r.shown);
	}

	private static byte[] at(int meters, String shown, int unit) {
		return block(1, block(1, join(num(1, meters), text(2, shown), num(3, unit))));
	}

	private static void around(String what, int type, int exit, int angle, int want) {
		Route r = new Route();
		r.type = type;
		r.exit = exit;
		r.angle = angle;
		eq("roundabout, " + what, want, r.icon());
	}

	private static byte[] num(int field, long v) {
		return join(varint(field << 3), varint(v));
	}

	private static byte[] text(int field, String s) {
		try {
			return block(field, s.getBytes("UTF-8"));
		} catch (java.io.UnsupportedEncodingException e) {
			throw new RuntimeException(e);
		}
	}

	private static byte[] block(int field, byte[] b) {
		return join(varint(field << 3 | 2), varint(b.length), b);
	}

	private static byte[] varint(long v) {
		ByteArrayOutputStream o = new ByteArrayOutputStream();
		for (; (v & ~127L) != 0; v >>>= 7) o.write((int) v & 127 | 128);
		o.write((int) v);
		return o.toByteArray();
	}

	private static byte[] join(byte[]... parts) {
		ByteArrayOutputStream o = new ByteArrayOutputStream();
		for (byte[] b : parts) o.write(b, 0, b.length);
		return o.toByteArray();
	}

	private static void check(String what, boolean ok) {
		if (!ok) fail(what);
	}

	private static void same(String what, String want, String got) {
		if (!want.equals(got)) fail(what + ": want " + want + " got " + got);
	}

	private static void arrow(String what, int type, int dir, int event, int side, int angle, int exit, boolean cw) {
		long v = Tbt.arrow(0, 0, event, side, angle, exit, cw);
		eq(what + " type", type, (int) v);
		eq(what + " direction", dir, (int) (v >>> 32));
	}

	private static void arrowKeep(String what, int type, int event, int side, boolean cw) {
		eq(what, type, (int) Tbt.arrow(0, 0, event, side, 0, 0, cw));
	}

	private static void dist(String what, long got, int value, int units) {
		eq(what + " value", value, (int) got);
		eq(what + " units", units, (int) (got >>> 32));
	}

	private static void eq(String what, int want, int got) {
		if (want != got) fail(what + ": want " + want + " (0x" + Integer.toHexString(want) + ") got " + got + " (0x" + Integer.toHexString(got) + ")");
	}

	private static void fail(String what) {
		System.out.println("  " + what);
		failed++;
	}
}
