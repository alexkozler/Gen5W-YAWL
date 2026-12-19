package com.yawl.hooks.navi;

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
		return failed;
	}

	private static void check(String what, boolean ok) {
		if (!ok) {
			System.out.println("  " + what);
			failed++;
		}
	}
}
