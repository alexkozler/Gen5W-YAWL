package com.yawl.hooks;

/** Yawl.addon calls an add-on class only when it was built for these hook points. */
public final class PpTests {
	private PpTests() {}

	/** Built for these points: called. */
	public static final class Match {
		public static final int YAWL_API = Yawl.ADDON_API;

		public static Object echo(Object o) {
			return o;
		}
	}

	/** Built for other points: never called. */
	public static final class Other {
		public static final int YAWL_API = Yawl.ADDON_API + 1;

		public static Object echo(Object o) {
			return o;
		}
	}

	/** Older than the check (no YAWL_API): never called. */
	public static final class Old {
		public static Object echo(Object o) {
			return o;
		}
	}

	public static int run() {
		int bad = 0;
		String p = PpTests.class.getName();
		if (!"x".equals(Yawl.addon(p + "$Match", "echo", "x"))) bad += fail("a matching add-on is called");
		if (Yawl.addon(p + "$Other", "echo", "x") != null) bad += fail("an add-on for other hook points is not called");
		if (Yawl.addon(p + "$Other", "echo", "y") != null) bad += fail("... nor on the next call");
		if (Yawl.addon(p + "$Old", "echo", "x") != null) bad += fail("an add-on without YAWL_API is not called");
		if (Yawl.addon(p + "$Missing", "echo", "x") != null) bad += fail("a missing add-on gives null");
		if (Yawl.addon(p + "$Match", "nothing", "x") != null) bad += fail("a missing method gives null");
		return bad;
	}

	private static int fail(String what) {
		System.out.println("FAIL " + what);
		return 1;
	}
}
