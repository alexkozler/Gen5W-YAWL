package com.yawl.hooks.dipo;

import android.os.SystemClock;

import com.yawl.hooks.H265;
import com.yawl.hooks.Yawl;

/**
 * The format of CarPlay's picture (switch cp.h265). The factory's CarPlay knows H.264 only; the car has an H.265 decoder
 * too. With the switch on, our native part inside the CarPlay library tells the iPhone that the car can do
 * H.265 as well, and the iPhone picks. Each session's timeline gets what the iPhone offered and what it sends. With the
 * switch off the iPhone is told what the factory tells it.
 *
 * Whichever format it is, the native part sees to it that no picture waits for the screen behind another: a newer one
 * takes its place. The factory lets each wait its turn, and what comes late once stays late. And it asks an iPhone that knows of
 * it for a picture with square corners, without the black ones.
 *
 * An iPhone that does not take it hangs up within about a second; the next try comes by itself. One that stays and
 * shows nothing is ended here and called again. Either way it gets H.264 from then on: how each phone got along with
 * H.265 is kept (H265).
 *
 * An end that the car or its owner chose, or a link that broke, says nothing about the iPhone. Nor does one short session without a
 * picture, once this iPhone's pictures were seen in H.265: only a second one in a row does.
 */
final class Format {
	private static final String FILE = "/system/lib/libyawlcp.so";
	private static final String SRC = "dipo", APP = "cp";
	/** What the native part says of a session: went(). */
	private static final int NO_PICTURE = 1, NONE_OUT = 2, SEEN = 4, DARK = 5;
	/** How often the native part's lines are fetched during a session. */
	private static final int EVERY = 2000;
	/** An iPhone that leaves within so many ms without a picture did not get along with H.265. */
	private static final int SHORT = 10000;
	/** With the screen its own, an iPhone's first picture is there after 2 s. After so many it no longer comes. */
	private static final int PATIENCE = 8000;

	/** Our native part is in this process; it was tried. */
	private static boolean loaded, tried;
	/** H.265's part is in place; null: nobody has asked for it. */
	private static Boolean ready;
	/** H.265 is offered to this iPhone; the native part was told so; a session runs. */
	private static boolean offered, told, session;
	/** When the session began (elapsed ms). */
	private static long since;
	/** The iPhone H.265 is offered to, or was the last time; what was said of it. */
	private static String phone, said;
	/** Its pictures were seen in H.265; it should send since (elapsed ms) and none was seen, 0: not so. */
	private static boolean seen;
	private static long dark;
	/** Longer sessions in a row without a picture: the car's own screens may have been up all along. */
	private static int without;
	/** The format the daemon was told of, 264 or 265; why it is not H.265 with the switch on, in a word (Link.Runs). */
	private static int shown;
	private static String not = "";
	private static final Runnable look = new Runnable() {
		@Override
		public void run() {
			look(DipoHook.onScreen()); // before our lock is taken
		}
	};

	private Format() {}

	/** An iPhone is about to start CarPlay, or said who it is, or the part of the app that waits for one is made. */
	static synchronized void start() {
		load();
		boolean on = Yawl.on("cp.h265", false);
		if (session) return;
		not = on ? "car" : "";
		if (ready == null && !on || !ready()) return;
		if (!on) H265.off(APP);
		String id = H265.id(DipoHook.addr());
		if (!id.equals(phone)) without = 0;
		phone = id;
		String why = on ? H265.not(APP, phone) : null;
		offered = on && why == null;
		if (on) not = offered ? "picked" : "phone"; // picked: should it send H.264 all the same
		String now = offered ? "the car offers the iPhone H.265 for the picture"
				: "the car does not offer the iPhone H.265" + (why == null ? "" : ": " + why);
		if (!now.equals(said) && (on || said != null)) Yawl.step(SRC, now);
		said = now;
		tell();
	}

	private static void tell() {
		told = offered;
		offer(offered);
	}

	/** The iPhone said who it is. What it was told of the car stays, unless H.265 did not work with this one. */
	static synchronized void who() {
		String id = H265.id(DipoHook.addr());
		if (session || !offered || id.equals(phone)) return;
		phone = id;
		without = 0;
		if (H265.not(APP, id) != null) start();
	}

	static synchronized void began() {
		session = true;
		since = SystemClock.elapsedRealtime();
		shown = 0;
		if (ready == null || !ready) {
			show(264); // the factory's CarPlay has no other
			return;
		}
		seen = false;
		dark = 0;
		Yawl.bus().removeCallbacks(look);
		Yawl.bus().postDelayed(look, EVERY);
	}

	/** Our app shows it. */
	private static void show(int format) {
		if (format == 0 || format == shown) return;
		shown = format;
		Yawl.ev("dipo.picture", "is=" + format + (format == 264 && not.length() > 0 ? " not=" + not : ""));
	}

	/** The session is over, or it never came to one. byPhone: neither the car ended it, nor a link that broke. */
	static synchronized void ended(boolean failed, boolean byPhone) {
		boolean quick = session && SystemClock.elapsedRealtime() - since < SHORT, left = quick && byPhone;
		session = false;
		boolean corners = loaded && (failed || left) && round(); // then H.265 is not to blame, not yet
		lines();
		if (ready == null || !ready) return;
		int went = went();
		if (went != NO_PICTURE) without = 0;
		else if (!corners && (byPhone || !quick)) without++; // else it had no time for one
		if (offered && went == NONE_OUT) wrong("no picture came out of the car's decoder", true);
		else if (offered && without > ((failed || left) && !H265.fine(APP, phone) ? 0 : 1)) {
			wrong(failed ? "the session failed" : left ? "the iPhone left before its first picture" : "no picture came, twice in a row", failed || left);
		}
		if (told && !offered) tell();
		Yawl.bus().removeCallbacks(look);
		Yawl.bus().postDelayed(look, EVERY); // what the end itself had to say
	}

	private static synchronized void look(boolean screen) {
		lines();
		if (!session) return;
		show(picture());
		if (offered) watch(screen);
		Yawl.bus().postDelayed(look, EVERY);
	}

	/** What the native part had to say since; called too whenever the iPhone tells the car something, as with each new song. */
	static synchronized void lines() {
		if (!loaded) return;
		for (String s = note(); s != null; s = note()) Yawl.step(SRC, s);
	}

	/** screen: it is the iPhone's now. */
	private static void watch(boolean screen) {
		int went = went();
		if (went == SEEN && !seen) {
			seen = true;
			H265.good(APP, phone);
		}
		long now = SystemClock.elapsedRealtime();
		if (went != DARK && (went != NO_PICTURE || !screen)) dark = 0;
		else if (dark == 0) dark = now;
		if (went != NONE_OUT && (dark == 0 || now - dark < PATIENCE)) return;
		wrong(went == NO_PICTURE ? "the screen is the iPhone's and it sends no picture" : "the iPhone sends H.265, but the car's decoder gives no picture", true);
		Yawl.ev("dipo.no-picture", ""); // the daemon ends the session and starts it again
	}

	/** The next session is H.264. */
	private static void wrong(String why, boolean sure) {
		offered = false;
		said = null;
		Yawl.step(SRC, "CarPlay in H.265 went wrong (" + why + "): H.264 for this iPhone from the next connection on");
		H265.failed(APP, phone, sure);
		without = 0;
	}

	private static void load() {
		if (tried) return;
		tried = true;
		String why, round = null;
		try {
			System.load(FILE);
			loaded = true;
			Sound.start();
			why = newest();
			round = corners();
		} catch (Throwable t) {
			why = t.toString();
		}
		Yawl.step(SRC, why == null ? "a newer picture takes the place of one that still waits for the screen"
				: "CarPlay's pictures wait for each other, as the factory has it (" + why + ")");
		if (round != null) Yawl.step(SRC, "CarPlay's picture keeps its round corners (" + round + ")");
	}

	private static boolean ready() {
		if (ready != null) return ready;
		String why = loaded ? open() : "our part is not loaded";
		ready = why == null;
		if (why != null) Yawl.step(SRC, "CarPlay's picture stays as the factory has it, H.264 (" + why + ")");
		return ready;
	}

	/** The player's window shows the newest picture from now on: null, else why not. */
	private static native String newest();

	/** An iPhone that knows of it is asked for square corners from now on: null, else why not. */
	private static native String corners();

	/** An iPhone left before its first picture: true if square corners may be why. It is asked for none any more. */
	private static native boolean round();

	/** H.265: null when it is in place, else why not. */
	private static native String open();

	/** The next session: with H.265 offered, or as the factory has it. */
	private static native void offer(boolean h265);

	/**
	 * The session so far: 0 nothing to say, NO_PICTURE H.265 was agreed to and no picture came, NONE_OUT pictures go into its
	 * decoder and none come out, SEEN pictures are seen in H.265, DARK some went in and none was seen yet.
	 */
	private static native int went();

	/** What the iPhone sends: 264 or 265, 0 no picture yet. */
	private static native int picture();

	/** The next line about the picture or the sound; null for none. */
	private static native String note();
}
