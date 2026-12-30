package com.yawl.hooks.gpm;

import android.media.MediaCodec;
import android.os.SystemClock;

import com.yawl.hooks.H265;
import com.yawl.hooks.Yawl;

import java.util.HashSet;
import java.util.Set;

/**
 * The format of Android Auto's picture (switch aa.h265). The factory's library knows H.264 only; the car has an H.265
 * decoder too. With the switch on, and once that decoder has opened here, our native part inside the library offers the
 * phone H.265 in place of H.264, and passes the pictures on as what they are. Either way the timeline gets the format
 * the phone picked, what the pictures are, and how long the decoder takes for one.
 *
 * A phone does not say beforehand whether it can do H.265. One that cannot hangs up within a second; the next
 * try comes by itself. One that stays and shows nothing is ended here and called again. Either way it gets H.264 from
 * then on: how each phone got along with H.265 is kept (H265).
 *
 * The phone is told as well that the car's screen has square corners: it draws the picture's own round and black (0.5.6; whether
 * it listens is not known yet). One that leaves then before it names a format is not told again until this app starts anew,
 * and H.265 is not to blame yet.
 *
 * An end that the car or its owner chose, or a cable that came out, says nothing about the phone. Nor does one short session without a
 * picture, once this phone's pictures were seen in H.265: only a second one in a row does.
 */
final class Format {
	private static final String SRC = "gpm", APP = "aa", MIME = "video/hevc";
	/** What the native part says of a session: went(). */
	private static final int NOT_NAMED = 1, NONE_OUT = 2, NONE_IN = 3, SEEN = 4, DARK = 5, STOPPED = 6;
	/** The first version of Android Auto that is known to have it. */
	private static final int FIRST = 6;
	/** A phone that leaves so soon (ms) after the car's list does so because of the list. */
	private static final int AT_ONCE = 3000;
	/** One that named H.265 and left within so many ms without a picture may not have got along with it. */
	private static final int SHORT = 10000;
	/** The phone says that its picture begins; in H.264 it is there 10 ms later. After so many it no longer comes. */
	private static final int PATIENCE = 6000;

	private static Boolean ready;
	/** The H.265 decoder opened once. */
	private static boolean tried;
	/** H.265 is offered to the phone that is there now, since (elapsed ms). */
	private static boolean offered;
	/** It was told of square corners; the phones that left after that without another word. */
	private static boolean square;
	private static final Set<String> round = new HashSet<String>();
	private static long since;
	private static String phone;
	/** Its pictures were seen in H.265; it sends since (elapsed ms) and none was seen, 0: not so. */
	private static boolean seen;
	private static long dark;
	/** This session's decoder stopped, and the daemon knows. */
	private static boolean over;
	/** The car ends this session, not the phone. Set by the car's own thread, which must not wait for us. */
	private static volatile boolean byCar;
	/** Sessions in a row that this phone, known to get along with H.265, left before its first picture. */
	private static int without;
	/** The format the daemon was told of, 264 or 265; why it is not H.265 with the switch on, in a word (Link.Runs). */
	private static int told;
	private static String not;

	private Format() {}

	/** A phone answered, which was asked for this version (its first number); the car's list of what it can do goes to it next. Our library is loaded. */
	static synchronized void start(String id, int major) {
		if (!ready()) {
			stock();
			return;
		}
		stop(); // the last phone may have left before the car had anything to end
		if (!id.equals(phone)) without = 0;
		phone = id;
		seen = over = byCar = false;
		dark = 0;
		told = 0;
		boolean on = Yawl.on("aa.h265", true);
		String why = null;
		not = "";
		if (!on) {
			H265.off(APP);
		} else if (major < FIRST) {
			why = "it comes with Android Auto " + FIRST + ".0, and the car asks for an older one";
			not = "version";
		} else if ((why = H265.not(APP, phone)) != null) {
			not = "phone";
		} else if ((why = decoder()) != null) {
			not = "car";
		} else {
			not = "picked"; // should it send H.264 all the same
		}
		offered = on && why == null;
		square = !round.contains(phone);
		since = SystemClock.elapsedRealtime();
		offer(offered, square);
		if (why != null) Yawl.step(SRC, "H.265 is not offered to the phone: " + why);
	}

	/** A phone answered, and the library is the factory's: H.264, whatever the switch says. */
	static synchronized void stock() {
		told = 0;
		not = Yawl.on("aa.h265", true) ? "car" : "";
		tell(264);
	}

	/** Our app shows it. */
	private static void tell(int format) {
		if (format == 0 || format == told) return;
		told = format;
		Yawl.ev("gpm.picture", "is=" + format + (format == 264 && not.length() > 0 ? " not=" + not : ""));
	}

	/** Every second or two while the phone is there. */
	static synchronized void look() {
		if (ready == null || !ready || over) return;
		tell(picture());
		int went = went();
		if (went == STOPPED) { // the native part knows why, and does it another way from now on: the phone and its format are fine
			offered = false;
			over = true;
			Yawl.step(SRC, "the picture's decoder stopped: the session starts again");
			Yawl.ev("gpm.no-picture", "");
			return;
		}
		if (!offered) return;
		if (went == SEEN && !seen) {
			seen = true;
			without = 0;
			H265.good(APP, phone);
		}
		long now = SystemClock.elapsedRealtime();
		if (went != DARK) dark = 0;
		else if (dark == 0) dark = now;
		if (went != NONE_OUT && (went != DARK || now - dark < PATIENCE)) return;
		wrong(went == DARK ? "the phone began its picture and none is to be seen" : "the phone sends H.265, but the car's decoder gives no picture", true);
		Yawl.ev("gpm.no-picture", ""); // the daemon ends the session and starts it again
	}

	/** The car ends the session, or has lost the phone: its end says nothing about H.265. */
	static void carEnds() {
		byCar = true;
	}

	/** The session is over. */
	static synchronized void stop() {
		if (!offered && !square) return;
		int went = went();
		boolean byPhone = !byCar && !Gpm.unplugged(), told = square;
		square = false;
		if (told && went == NOT_NAMED && byPhone) {
			round.add(phone);
			offered = false;
			Yawl.step(SRC, "the phone left without naming a format: it is not told of square corners again until the head unit starts anew");
		}
		if (!offered) return;
		long took = SystemClock.elapsedRealtime() - since;
		if (went == NONE_OUT) wrong("the phone sent H.265, but the car's decoder gave no picture", true);
		else if ((went == NOT_NAMED || (went == NONE_IN || went == DARK) && took < SHORT) && byPhone) {
			if (went == NOT_NAMED) wrong("the phone left without naming a format, after " + took + " ms", took < AT_ONCE);
			else if (++without > 1 || !H265.fine(APP, phone)) wrong("the phone left before its first picture", false);
		}
		offered = false;
	}

	private static void wrong(String why, boolean sure) {
		offered = false;
		without = 0;
		Yawl.step(SRC, "Android Auto in H.265 went wrong (" + why + "): H.264 for this phone from the next connection on");
		H265.failed(APP, phone, sure);
	}

	/** Opens the car's H.265 decoder and closes it again: null when that works, else why not. */
	private static String decoder() {
		if (tried) return null;
		try {
			String why = add();
			if (why != null) return why;
			long t = SystemClock.elapsedRealtime();
			MediaCodec.createDecoderByType(MIME).release();
			Yawl.step(SRC, "the car's H.265 decoder opens (" + (SystemClock.elapsedRealtime() - t) + " ms)");
			tried = true;
			return null;
		} catch (Throwable t) {
			return "the car's decoder does not open (" + t + ")";
		}
	}

	private static boolean ready() {
		if (ready != null) return ready;
		String why;
		try {
			why = open();
		} catch (Throwable t) {
			why = t.toString();
		}
		ready = why == null;
		if (why != null) Yawl.step(SRC, "the picture's format stays as the factory has it, H.264 (" + why + ")");
		return ready;
	}

	/** null when all is found as expected, else what is not. */
	private static native String open();

	/** Adds H.265 to Android's formats in this process: null when it is there, else why not. */
	private static native String add();

	/** A session begins: with H.265 offered, or H.264; and with the screen's corners said to be square, or not a word of them. */
	private static native void offer(boolean h265, boolean square);

	/**
	 * The session so far: STOPPED the decoder gives nothing any more, and that is our doing; NOT_NAMED the phone got a list with something of ours and
	 * has not named a format; else, with H.265 offered: 0 nothing to say, NONE_OUT its pictures
	 * go into the decoder and none come out, NONE_IN it named H.265 and has sent no picture, SEEN its pictures are seen
	 * in H.265, DARK it began to send and none was seen yet.
	 */
	private static native int went();

	/** What the pictures are by their own word: 264 or 265, 0 none came yet. */
	private static native int picture();
}
