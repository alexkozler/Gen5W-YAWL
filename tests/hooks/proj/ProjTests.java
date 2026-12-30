package com.yawl.hooks.proj;

/** Host tests for the projection app hooks' pure parts: popup text and event words. */
public final class ProjTests {
	private static int failed;

	public static int run() {
		failed = 0;
		// the factory's English text has plain %s twice
		eq("plain", "Disconnect [Pixel] and connect [iPhone] for Apple CarPlay?",
				Text.names("Disconnect [%s] and connect [%s] for Apple CarPlay?", "Pixel", "iPhone"));
		eq("numbered marks", "a Pixel b iPhone", Text.names("a 1%s b 2%s", "Pixel", "iPhone"));
		eq("positional", "iPhone then Pixel", Text.names("%2$s then %1$s", "Pixel", "iPhone"));
		eq("one mark", "only Pixel", Text.names("only %s", "Pixel", "iPhone"));
		eq("no marks", "nothing", Text.names("nothing", "Pixel", "iPhone"));
		eq("no names", "[] and []", Text.names("[%s] and [%s]", null, null));
		eq("names with marks", "[%s x] and [y]", Text.names("[%s] and [%s]", "%s x", "y"));
		eq("null text", null, Text.names(null, "a", "b"));
		eq("word", "My_Pixel", Text.word("My Pixel"));
		eq("no word", "-", Text.word(""));
		eq("kinds", "cp aa", Text.kind(1) + " " + Text.kind(2));
		eq("links", "usb wifi", Text.via(0) + " " + Text.via(1));
		if (!Text.same("aa:bb", "AA:BB") || !Text.same(null, "") || Text.same("a", "b")) fail("same");
		// Bluetooth profile commands; the projection's own connect stays apart from the profiles' bt-connect
		for (String w : new String[] {"bt-connect", "bt-pick", "bt-disconnect", "hf", "hf-off", "media", "media-off", "bt-auto", "bt-aa"})
			if (!Text.profileCommand(w)) fail("profile command " + w);
		for (String w : new String[] {"connect", "hold", "end", "spp", "not-reached", null})
			if (Text.profileCommand(w)) fail("not a profile command: " + w);
		// a third phone picked: which of the two on Bluetooth goes (hands-free, gave way, plays)
		eq("the one beside Android Auto's phone", "B", Text.goes("A", "B", "A", "A", null));
		eq("in either place", "B", Text.goes("B", "A", "a", "a", "B"));
		eq("hands-free is with the other one: a call may be on it", "A", Text.goes("A", "B", "B", "A", "A"));
		eq("nobody has hands-free: the one that gave way stays", "B", Text.goes("A", "B", null, "A", "B"));
		eq("nothing ran: the one that plays stays", "A", Text.goes("A", "B", null, "", "B"));
		eq("nothing to choose by", "B", Text.goes("A", "B", null, "", null));
		eq("a phone that is not here", "B", Text.goes("A", "B", "C", "C", "A"));
		eq("busy", "Bluetooth is busy. Tap Alex's iPhone again in a moment.", Text.notReached("busy", "Alex's iPhone"));
		eq("away", "iPhone does not answer. Is its Bluetooth on?", Text.notReached("away", "iPhone"));
		if (!Text.boot("android.intent.action.BOOT_COMPLETED") || !Text.boot("com.yawl.wireless.BOOT") || Text.boot("other") || Text.boot(null))
			fail("what says that Android is up");
		return failed;
	}

	private static void eq(String what, String want, String got) {
		if (want == null ? got != null : !want.equals(got)) fail(what + ": want [" + want + "] got [" + got + "]");
	}

	private static void fail(String what) {
		System.out.println("  " + what);
		failed++;
	}
}
