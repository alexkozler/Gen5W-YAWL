package com.yawl.hooks.dipo;

import com.yawl.hooks.Turns;

/** Host tests for the CarPlay hooks' pure parts: the arrow table, distances and ids. */
public final class DipoTests {
	private static int failed;

	public static int run() {
		failed = 0;
		// plain turns, with and without an exit angle
		eq("left", Turns.LEFT, Maneuvers.icon(1, 0, 0, 0, false));
		eq("right", Turns.RIGHT, Maneuvers.icon(2, 0, 0, 0, false));
		eq("left -90", Turns.LEFT, Maneuvers.icon(1, 0, 0, -90, true));
		eq("left -45 slight", Turns.SLIGHT_LEFT, Maneuvers.icon(1, 0, 0, -45, true));
		eq("right 135 sharp", Turns.SHARP_RIGHT, Maneuvers.icon(2, 0, 0, 135, true));
		eq("left with a positive angle stays left", Turns.LEFT, Maneuvers.icon(1, 0, 0, 90, true));
		eq("straight", Turns.STRAIGHT, Maneuvers.icon(3, 0, 0, 0, false));
		eq("sharp left", Turns.SHARP_LEFT, Maneuvers.icon(47, 0, 0, 0, false));
		eq("slight right", Turns.SLIGHT_RIGHT, Maneuvers.icon(50, 0, 0, 0, false));
		// U-turns follow the side of the road
		eq("u-turn right-hand traffic", Turns.U_TURN_LEFT, Maneuvers.icon(4, 0, 0, 0, false));
		eq("u-turn left-hand traffic", Turns.U_TURN_RIGHT, Maneuvers.icon(4, 1, 0, 0, false));
		// roundabouts: family by side of the road, one icon per 30 degrees
		eq("roundabout straight on", 0x60, Maneuvers.icon(29, 0, 1, 0, true));
		eq("roundabout right exit", 0x63, Maneuvers.icon(28, 0, 1, 90, true));
		eq("roundabout left exit", 0x69, Maneuvers.icon(30, 0, 1, -90, true));
		eq("roundabout back", 0x66, Maneuvers.icon(19, 0, 1, 180, true));
		eq("roundabout left-hand traffic", 0xC3, Maneuvers.icon(28, 1, 1, 90, true));
		eq("roundabout turn type with junction", 0x64, Maneuvers.icon(2, 0, 1, 120, true));
		eq("roundabout by number, no angle", 0x60, Maneuvers.icon(31, 0, 1, 0, false));
		// the two icons that draw nothing are never sent
		for (int a = -180; a <= 180; a++) {
			int k = Turns.roundabout(false, a) - 0x60;
			if (k == 7 || k == 10 || k < 0 || k > 11) fail("roundabout angle " + a + " gave icon " + k);
		}
		// nothing maps to 64 (the spinner) or 0
		for (int t = 0; t <= 60; t++) {
			for (int side = 0; side <= 1; side++) {
				int icon = Maneuvers.icon(t, side, 0, 0, false);
				if (icon == 0x40 || icon == 0) fail("type " + t + " side " + side + " gave " + icon);
			}
		}
		eq("change highway", Turns.MERGE, Maneuvers.icon(51, 0, 0, 0, false));
		eq("keep left", Turns.SLIGHT_LEFT, Maneuvers.icon(13, 0, 0, 0, false));
		eq("arrive right", Turns.ARRIVE_RIGHT, Maneuvers.icon(25, 0, 0, 0, false));
		eq("off-ramp left-hand traffic", Turns.OFF_RAMP_LEFT, Maneuvers.icon(8, 1, 0, 0, false));
		eq("newer type", Turns.STRAIGHT, Maneuvers.icon(60, 0, 0, 0, false));

		// the words beside the arrow: a merge says what to do, the rest the road
		same("merge", "Merge onto I-5 N", Maneuvers.label(51, "Merge onto I-5 N", "I-5 N"));
		same("on-ramp", "Merge onto I-5 N", Maneuvers.label(9, "Merge onto I-5 N", "I-5 N"));
		same("merge without words", "I-5 N", Maneuvers.label(53, "", "I-5 N"));
		same("left turn", "Main St", Maneuvers.label(1, "Turn left onto Main St", "Main St"));
		same("no road", null, Maneuvers.label(1, "Turn left", null));
		same("exit", "Exit 25 Atlantic Ave", Maneuvers.label(23, "Take exit 25 for Atlantic Ave", "Atlantic Ave"));
		same("exit without a side", "Exit 164A I-90 E", Maneuvers.label(8, "Take exit 164A to merge onto I-90 E", "I-90 E"));
		same("exit on the left", "Exit 2B-C Main St", Maneuvers.label(22, "Take Exit 2B-C on the left toward Main St", "Main St"));
		same("exit without a number", "Take the exit toward Downtown", Maneuvers.label(23, "Take the exit toward Downtown", "Main St"));
		same("exit in another language", "Ausfahrt 25 nehmen", Maneuvers.label(23, "Ausfahrt 25 nehmen", "B 27"));
		same("exit without a road", "Take exit 25", Maneuvers.label(23, "Take exit 25", null));
		same("exit without words", "Atlantic Ave", Maneuvers.label(23, null, "Atlantic Ave"));
		same("exit, the road says its number", "Exit 25 Atlantic Ave", Maneuvers.label(23, "Take exit 25", "Exit 25 Atlantic Ave"));
		same("a number that is the road's", "Exit 12 5th Ave", Maneuvers.label(23, "Take exit 12 - 5th Ave", "5th Ave"));
		same("a word that begins like a letter", "Exit 7 Main St", Maneuvers.label(23, "Take exit 7 at Main St", "Main St"));
		same("roundabout exit", "Main St", Maneuvers.label(29, "At the roundabout, take exit 2 onto Main St", "Main St"));

		// whose CarPlay opens by itself
		String a = "AA:BB:CC:00:00:01", b = "AA:BB:CC:00:00:02";
		opens("first in the list, another phone there too", true, DipoHook.choice(a, a + ";" + b + ";", b, a, null));
		opens("first, written small", true, DipoHook.choice(a, a.toLowerCase() + ";" + b, a, b, null));
		opens("second, another phone there too", false, DipoHook.choice(a, b + ";" + a + ";", b, a, null));
		opens("second, the other one not there", true, DipoHook.choice(a, b + ";" + a + ";", a, null, null));
		opens("second, picked in the car", true, DipoHook.choice(a, b + ";" + a + ";", b, a, a));
		opens("the other one was picked", false, DipoHook.choice(a, b + ";" + a + ";", b, a, b));
		opens("no order known, alone", true, DipoHook.choice(a, null, null, a, null));
		opens("no order known, another phone there", false, DipoHook.choice(a, null, a, b, null));

		// whether the car forgets that CarPlay had the sound
		forgets("nothing else played", false, false, true, true);
		forgets("nothing else played, another phone's turn", false, false, false, true);
		forgets("the radio played since", false, true, true, true);
		forgets("the radio played, another phone's turn", true, true, false, true);
		forgets("the radio played, switched off", true, true, true, false);

		// distance: the phone's own text when the units are the wanted ones
		dist("phone km", Turns.distance("0.3", Maneuvers.scale(0), 300, Turns.UNITS_PHONE), 0.3f, Turns.KILOMETERS);
		dist("phone meters", Turns.distance("250", Maneuvers.scale(2), 248, Turns.UNITS_KM), 250f, Turns.METERS);
		dist("comma decimal", Turns.distance("1,2", Maneuvers.scale(0), 1200, Turns.UNITS_KM), 1.2f, Turns.KILOMETERS);
		dist("phone feet", Turns.distance("500", Maneuvers.scale(4), 152, Turns.UNITS_MI), 500f, Turns.FEET);
		dist("phone yards", Turns.distance("300", Maneuvers.scale(3), 274, Turns.UNITS_PHONE), 300f, Turns.YARDS);
		// converted from meters when the families differ
		dist("km phone, miles car", Turns.distance("2.0", Maneuvers.scale(0), 2000, Turns.UNITS_MI), 1.2f, Turns.MILES);
		dist("km phone, feet near", Turns.distance("200", Maneuvers.scale(2), 200, Turns.UNITS_MI), 660f, Turns.FEET);
		dist("miles phone, km car", Turns.distance("1.0", Maneuvers.scale(1), 1609, Turns.UNITS_KM), 1.6f, Turns.KILOMETERS);
		dist("feet phone, meters car", Turns.distance("500", Maneuvers.scale(4), 152, Turns.UNITS_KM), 150f, Turns.METERS);
		dist("no text", Turns.distance(null, Maneuvers.scale(0), 4500, Turns.UNITS_PHONE), 4.5f, Turns.KILOMETERS);
		dist("far", Turns.distance(null, Maneuvers.scale(0), 123456, Turns.UNITS_KM), 123f, Turns.KILOMETERS);
		if (Turns.distance(null, Maneuvers.scale(0), -1, Turns.UNITS_KM) != null) fail("nothing to show");

		// rounded: meters, feet and yards; never to nothing before the turn, never kilometers or miles
		dist("off", Turns.rounded(new float[] {247, Turns.FEET}, 0), 247f, Turns.FEET);
		dist("feet to 5", Turns.rounded(new float[] {247, Turns.FEET}, 5), 245f, Turns.FEET);
		dist("feet to 10", Turns.rounded(new float[] {247, Turns.FEET}, 10), 250f, Turns.FEET);
		dist("meters to 10", Turns.rounded(new float[] {84, Turns.METERS}, 10), 80f, Turns.METERS);
		dist("just before the turn", Turns.rounded(new float[] {3, Turns.METERS}, 10), 10f, Turns.METERS);
		dist("at the turn", Turns.rounded(new float[] {0, Turns.FEET}, 10), 0f, Turns.FEET);
		dist("miles stay", Turns.rounded(new float[] {0.7f, Turns.MILES}, 10), 0.7f, Turns.MILES);
		dist("kilometers stay", Turns.rounded(new float[] {12.3f, Turns.KILOMETERS}, 5), 12.3f, Turns.KILOMETERS);
		if (Turns.rounded(null, 5) != null) fail("nothing to round");

		// near a turn: the car's own turn types, the bar running down to the turn
		own("straight on", Turns.STRAIGHT, 13, 0);
		own("right", Turns.RIGHT, 13, 90);
		own("slight left", Turns.SLIGHT_LEFT, 13, 315);
		own("sharp right", Turns.SHARP_RIGHT, 13, 135);
		own("U-turn", Turns.U_TURN_LEFT, 31, 270);
		own("U-turn to the right", Turns.U_TURN_RIGHT, 31, 90);
		own("exit right", Turns.OFF_RAMP_RIGHT, 17, 90);
		own("exit left", Turns.OFF_RAMP_LEFT, 18, 270);
		own("roundabout, right-hand traffic", Turns.roundabout(false, 90), 32, 90);
		own("roundabout, left-hand traffic", Turns.roundabout(true, -90), 33, 270);
		for (int d = 0; d < 360; d++) {
			int way = Turns.ownWay(Turns.roundabout(false, d));
			int off = Math.abs(way - d) % 360;
			if (way % 45 != 0 || way >= 360 || Math.min(off, 360 - off) > 45) fail("roundabout exit " + d + " points " + way);
		}
		for (int icon : new int[] {Turns.MERGE, Turns.ON_RAMP, Turns.FERRY, Turns.ARRIVE, Turns.ARRIVE_LEFT,
				Turns.ARRIVE_RIGHT, Turns.ARRIVED}) eq("no turn of its own: " + Turns.name(icon), -1, Turns.own(icon));
		eq("bar far", 90, Turns.bar(Turns.NEAR - 1));
		eq("bar halfway", 50, Turns.bar(Turns.NEAR / 2 + 1));
		eq("bar at the turn", 10, Turns.bar(0));

		// the units switch
		eq("units km", Turns.UNITS_KM, Turns.units("km", 1));
		eq("units mi", Turns.UNITS_MI, Turns.units("mi", 0));
		eq("car miles", Turns.UNITS_MI, Turns.units("car", 1));
		eq("car km", Turns.UNITS_KM, Turns.units("car", 0));
		eq("car unknown", Turns.UNITS_PHONE, Turns.units("car", -1));

		// ids
		if (!DipoHook.isMac("aa:bb:CC:01:02:0F")) fail("mac");
		if (DipoHook.isMac("aa:bb:CC:01:02:0") || DipoHook.isMac("aa-bb-CC-01-02-0F") || DipoHook.isMac(null)) fail("not a mac");
		if (!"USB1".equals(DipoHook.id("USB1", "AA:BB:CC:DD:EE:FF"))) fail("usb id first");
		if (!"AA:BB:CC:DD:EE:FF".equals(DipoHook.id(null, "AA:BB:CC:DD:EE:FF"))) fail("bt id for wireless");
		if (!"AA:BB:CC:DD:EE:FF".equals(DipoHook.id("", "AA:BB:CC:DD:EE:FF"))) fail("empty usb id");
		if (DipoHook.id(null, null) != null) fail("no id");
		if (!"-".equals(DipoHook.word(null)) || !"My_iPhone".equals(DipoHook.word("My iPhone"))) fail("word");

		// CarPlay display size: a smaller picture of the same shape, in whole 16-pixel blocks
		int sides = 0;
		for (String s : new String[] {"car", "left", "right", "odd"}) for (int car = 0; car < 2; car++) sides = sides * 10 + (DipoHook.rightHand(s, car == 1) ? 1 : 0);
		eq("driver's side: the car's, left, right, and the car's for anything else", 1001101, sides);
		eq("size off", 100, DipoHook.sizeWanted("factory"));
		eq("size none", 100, DipoHook.sizeWanted(null));
		eq("size junk", 100, DipoHook.sizeWanted("big"));
		eq("size smaller is not offered", 100, DipoHook.sizeWanted("75"));
		eq("size too big", 100, DipoHook.sizeWanted("200"));
		eq("size 136", 136, DipoHook.sizeWanted(" 136 "));
		size(1920, 720, 115, 1664, 624);
		size(1920, 720, 125, 1536, 576);
		size(1920, 720, 136, 1408, 528);
		size(1920, 720, 150, 1280, 480);
		size(1280, 720, 125, 1024, 576);
		size(1280, 720, 150, 848, 480);
		return failed;
	}

	private static void size(int w, int h, int pct, int wantW, int wantH) {
		eq(pct + "% width", wantW, DipoHook.shrunk(w, pct));
		eq(pct + "% height", wantH, DipoHook.shrunk(h, pct));
	}

	private static void same(String what, String want, String got) {
		if (want == null ? got != null : !want.equals(got)) fail(what + ": want " + want + " got " + got);
	}

	private static void own(String what, int icon, int type, int way) {
		eq(what + " own type", type, Turns.own(icon));
		eq(what + " own way", way, Turns.ownWay(icon));
	}

	private static void forgets(String what, boolean want, boolean played, boolean own, boolean play) {
		DipoHook.otherPlayed = played;
		DipoHook.asStock = !own;
		if (DipoHook.forgets(play) != want) fail(what + ": " + (want ? "remembered" : "forgotten"));
	}

	private static void opens(String what, boolean want, String got) {
		if (want != (got != null)) fail(what + ": " + got);
	}

	private static void eq(String what, int want, int got) {
		if (want != got) fail(what + ": want 0x" + Integer.toHexString(want) + " got 0x" + Integer.toHexString(got));
	}

	private static void dist(String what, float[] got, float value, int scale) {
		if (got == null || Math.abs(got[0] - value) > 0.001f || (int) got[1] != scale) {
			fail(what + ": want " + value + "/" + scale + " got " + (got == null ? "null" : got[0] + "/" + (int) got[1]));
		}
	}

	private static void fail(String what) {
		System.out.println("  " + what);
		failed++;
	}
}
