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
