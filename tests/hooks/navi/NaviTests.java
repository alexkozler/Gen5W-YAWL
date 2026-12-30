package com.yawl.hooks.navi;

import java.util.Arrays;

/** Host tests for which factory navigation messages give way while the phone guides. */
public final class NaviTests {
	private static int failed;

	public static int run() {
		failed = 0;
		check("turn arrow", Frames.dropData(0, true));
		check("turn list", Frames.dropData(102, true));
		check("lanes", Frames.dropData(6127, true));
		check("speed limit stays", !Frames.dropData(1, true));
		check("camera distance stays", !Frames.dropData(4, true));
		check("speed limit off", Frames.dropData(1, false));
		check("EV message always", !Frames.dropData(600, false));
		check("map data always", !Frames.dropData(6125, false));
		check("TBT frame", Frames.dropFrame(0x4E, true));
		check("sub info frame", Frames.dropFrame(0x4D, true));
		check("road name frame", Frames.dropFrame(0xF0, true));
		check("trap frame stays", !Frames.dropFrame(0x4B, true));
		check("camera frame stays", !Frames.dropFrame(0x4F, true));
		check("trap frame off", Frames.dropFrame(0x4B, false));
		check("driver assistance data always", !Frames.dropFrame(106, false));
		check("EV frame always", !Frames.dropFrame(600, false));
		check("inside sub info", Frames.dropInside(6122, true));
		check("inside warning stays", !Frames.dropInside(6121, true));
		check("inside warning off", Frames.dropInside(6121, false));
		check("inside remaining distance always", !Frames.dropInside(6118, false));
		check("inside other always", !Frames.dropInside(6116, false));
		check("guiding carplay", Frames.guiding("carplay"));
		check("guiding aa", Frames.guiding("aa"));
		check("not guiding none", !Frames.guiding("none"));
		check("not guiding empty", !Frames.guiding(""));
		check("not guiding missing", !Frames.guiding(null));
		check("not guiding 0", !Frames.guiding("0"));
		// the last turn picture, for sending it again: the same numbers from both of the navigation's ways
		int[] compass = {8, 0, 0x15, 0, 3, 0, 15, 0}, turn = {13, 0x1234, 0x0c, 0x0190, 3, 2, 9, 5};
		check("compass, by its frame", Arrays.equals(compass, Frames.turn(new byte[] {8, 0, 0, 0x15, 0, 0, 0x30, (byte) 0xf0})));
		check("turn, by its frame", Arrays.equals(turn, Frames.turn(new byte[] {13, 0x34, 0x12, 0x0c, (byte) 0x90, 1, 0x32, (byte) 0x95})));
		check("by its kind: the same, and our own copy", Arrays.equals(turn, Frames.turn(turn)) && Frames.turn(turn) != turn);
		check("too short, or nothing", Frames.turn(new int[7]) == null && Frames.turn(new byte[7]) == null
				&& Frames.turn((int[]) null) == null && Frames.turn((byte[]) null) == null);
		check("its words", Frames.words(compass).equals("its compass, turned by 157 degrees")
				&& Frames.words(turn).equals("its own turn, type 13") && Frames.words(null).equals("it has sent no picture yet"));
		return failed;
	}

	private static void check(String what, boolean ok) {
		if (!ok) {
			System.out.println("  " + what);
			failed++;
		}
	}
}
