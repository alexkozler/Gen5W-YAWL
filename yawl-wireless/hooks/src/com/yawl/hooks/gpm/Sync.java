package com.yawl.hooks.gpm;

import android.content.Context;

import com.yawl.hooks.Yawl;

/**
 * Android Auto's picture kept with the sound (switch aa.sync). The car plays the phone's sound about 0.4 s after it
 * comes and shows the picture at once, so in a video the sound is late. Our native part inside the factory's
 * library makes each picture wait for its sound, and says when it does. Only while the car is parked and the phone
 * shows a video: touch answers later by as much, and a map with music moves all the time too, so moving pictures
 * alone say nothing. Phones with a new Android Auto say themselves when a video is on the screen (the native part
 * reads that); until one has, the name of the app that plays decides. A finger on the screen ends the wait at once, until it is left alone for a few
 * seconds. On a library it does not know it changes nothing and says why.
 * What comes on top behind Android's output no figure says: the native part has it from films of one car, and the owner can
 * correct it (aa.sync.ms) with a slider over the video (Adjust), which our app asks for (aa.sync.adjust).
 * Once in place, the same native part also lets the factory's sound threads rest while they have nothing to play:
 * they keep a processor core busy for as long as a stream is open.
 * And it knows whether the phone will take a finer voice (voice()) and whether the library asks for the version we name (asks()), and has a
 * decoder of its own for the picture (chip()).
 */
final class Sync {
	private static final String FILE = "/system/lib/libyawlaa.so";
	private static final String SRC = "gpm";
	/** The driving status the phone gets when nothing is restricted. */
	private static final int UNRESTRICTED = 0;
	static final int OFF = Integer.MIN_VALUE;
	/**
	 * Apps whose picture belongs to their sound, by the name the phone gives with what plays. "YouTube" is from the
	 * car's logs, the others are the apps' names. Whole names: "YouTube Music" is not one. One that is missing here
	 * plays as the factory has it, and its name is in the timeline.
	 */
	private static final String[] VIDEO = {"YouTube", "YouTube TV", "YouTube Kids", "Netflix", "Prime Video", "Disney+",
			"Hulu", "HBO Max", "Max", "Peacock TV", "Paramount+", "Tubi", "Pluto TV", "Twitch", "Crunchyroll", "Vimeo"};
	/** How often the switch is read again and the native part's lines are fetched while a phone is there. */
	private static final int EVERY = 2000;
	/** The same while the slider is asked for: it comes and goes with the video. */
	private static final int SOON = 500;
	/** Pings for one line: they go out once a second. */
	private static final int PINGS = 60;
	/** For set: the session is over; nothing is held; when the phone says a video is shown; a video app plays. */
	private static final int OVER = -1, NOTHING = 0, SHOWN = 1, APP = 2;

	private static Boolean ready;
	private static boolean session, parked, video;
	private static String app;
	private static int told = OFF;
	/** The rate offered for the phone's voices, as last said. */
	private static int voice;
	/** What the slider says, until the setting says the same; null: the setting counts. */
	private static Integer mine;
	private static boolean sliding;
	/** The version that the next phone is asked for, its first number. */
	private static int major = 6;
	/** The answers to the car's pings, for one line: how many, their sum, the quickest and the slowest (ms). */
	private static int pings, sum, least, most;
	/** The slider is asked for; it was closed for good, and the setting that asks for it is about to say so. */
	private static boolean asked, closed;
	/** The slider is hidden while the phone shows this video (videos()); below 0: not hidden. */
	private static int hidden = -1;
	/** For the slider's window. */
	static volatile Context context;
	/** Pictures may be held now: read by the thread that brings touches, which must not wait for anything. */
	private static volatile boolean on;
	private static final Runnable look = new Runnable() {
		@Override
		public void run() {
			look();
		}
	};

	private Sync() {}

	/** A phone (its id) answered: the library is loaded and its sound and picture are about to start. */
	static synchronized void start(String phone) {
		if (!ready()) {
			Format.stock();
			return;
		}
		Format.start(phone, major);
		session = true;
		apply();
		Yawl.bus().removeCallbacks(look);
		Yawl.bus().postDelayed(look, EVERY);
	}

	/** The library in this process takes the version from us, and asks the next phone for this one (its first number). */
	static synchronized boolean asks(int first) {
		major = first;
		return ready();
	}

	/** One of the car's pings came back after so many ms. A line a minute. */
	static synchronized void ping(int ms) {
		if (ms < 0) return; // the clock was set meanwhile
		least = pings == 0 ? ms : Math.min(least, ms);
		most = pings == 0 ? ms : Math.max(most, ms);
		sum += ms;
		if (++pings == PINGS) pinged();
	}

	private static void pinged() {
		if (pings > 0) Yawl.step(SRC, "Wi-Fi, to the phone and back: " + sum / pings + " ms, " + least + " to " + most + " (" + pings + " pings)");
		pings = sum = 0;
	}

	/**
	 * The rate (Hz) at which the car takes the voices of navigation and the Assistant: 48000 in place of the factory's
	 * 16000, which leaves out every tone above 8 kHz. The car's music and CarPlay's voices have 48000 already. A phone sends it
	 * from version 1.6 of the protocol on. The factory's library asks for an older one and the one we changed for a newer, and
	 * our native part fits only that one (ready). One rate, not both: the car's player takes the last one offered,
	 * whatever the phone picks.
	 */
	static synchronized int voice(int stock) {
		int hz = ready() ? 48000 : stock;
		if (hz != voice) Yawl.step(SRC, "voices of navigation and the Assistant at " + hz + " Hz" + (hz == stock ? ", as the factory has it" : " instead of " + stock));
		return voice = hz;
	}

	/** The session's sensors go: so does the session. */
	static synchronized void stop() {
		if (!session) return;
		session = video = false;
		app = null;
		hidden = -1;
		Format.stop();
		hold(OVER, 0);
		Adjust.show(context, 0, 0);
		say();
		pinged();
	}

	/** The slider is at ms. done: the finger is gone, so it is kept. */
	static synchronized void moved(int ms, boolean done) {
		mine = ms;
		sliding = !done;
		if (session) apply();
		if (done) Yawl.set("aa.sync.ms", Integer.toString(ms));
	}

	/** The slider goes until the phone shows another video. */
	static synchronized void hide() {
		if (!session) return;
		hidden = videos();
		apply();
	}

	/** The slider is not wanted any more. why: null for its own button, else what went wrong. */
	static synchronized void close(String why) {
		if (why != null) Yawl.step(SRC, "the slider for picture and sound " + why);
		closed = true;
		Yawl.set("aa.sync.adjust", "0");
		if (session) apply();
	}

	/** A finger is on the screen: pictures come at once. */
	static void touched() {
		if (on) touch();
	}

	/** What the car just told the phone about driving. Only read here. */
	static synchronized void driving(int status) {
		parked = status == UNRESTRICTED;
		if (session) apply();
	}

	/** The app that plays, as the phone names it: comes about once a second. */
	static synchronized void playing(String name) {
		if (name == null || name.equals(app)) return;
		app = name;
		video = video(name);
		hidden = -1;
		if (!session) return;
		Yawl.step(SRC, "\"" + name + "\" plays: " + (video ? "a video app" : "not a video app"));
		apply();
	}

	static boolean video(String name) {
		for (String v : VIDEO) if (v.equalsIgnoreCase(name.trim())) return true;
		return false;
	}

	private static synchronized void look() {
		if (!session) return;
		try {
			Format.look();
			apply();
			say();
		} catch (Throwable t) {
			Yawl.warn(SRC, "picture and sound", t);
		}
		Yawl.bus().postDelayed(look, asked ? SOON : EVERY);
	}

	private static void apply() {
		int ms = wanted(Yawl.conf("aa.sync", "1"), Yawl.conf("aa.sync.ms", "0"));
		if (mine != null && mine == ms) mine = null;
		if (mine != null && ms != OFF) ms = mine;
		if (!sliding && ms != told) {
			Yawl.step(SRC, ms == OFF ? "picture as it comes, not held to the sound"
					: "picture held to the sound of a video while parked" + (ms == 0 ? "" : ", corrected by " + ms + " ms"));
			told = ms;
		}
		int shift = ms == OFF ? 0 : ms;
		hold(ms == OFF || !parked ? NOTHING : video ? APP : SHOWN, shift);
		boolean ask = Yawl.on("aa.sync.adjust", false);
		if (!ask) closed = false;
		if (ask && !closed && !asked) Yawl.step(SRC, "the slider for picture and sound waits for a video");
		asked = ask && !closed;
		if (hidden != videos()) hidden = -1;
		Adjust.show(context, asked && on && hidden < 0 ? state() : 0, shift);
	}

	private static void hold(int how, int ms) {
		set(how, ms);
		on = how > NOTHING;
	}

	private static void say() {
		for (String line; (line = note()) != null;) Yawl.step(SRC, line);
	}

	/** The switch and the correction: OFF, or how much later than worked out the picture comes, in ms. (Up to
	 *  0.4.6.63 the switch held a correction too: anything but 0 is on.) */
	static int wanted(String on, String ms) {
		if ("0".equals(on)) return OFF;
		try {
			int v = Integer.parseInt(ms.trim());
			return v >= -Adjust.MOST && v <= Adjust.MOST ? v : 0;
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** In place and fit for this library; tried once per process. */
	private static boolean ready() {
		if (ready != null) return ready;
		String why;
		try {
			System.load(FILE);
			String not = chip(); // before the others, which sit on top of it
			if (not != null) Yawl.step(SRC, "the picture goes through Android's decoder, not straight to the video chip (" + not + ")");
			why = open();
		} catch (Throwable t) {
			why = t.toString();
		}
		ready = why == null;
		if (why != null) Yawl.step(SRC, "the picture comes as the factory has it, not held to the sound (" + why + ")");
		return ready;
	}

	/** Android Auto's picture goes straight to the car's video chip from now on, as CarPlay's does: null, else why not. */
	private static native String chip();

	/** null when all is found as expected, else what is not. */
	private static native String open();

	/** When pictures wait for their sound, and how much longer than worked out. */
	private static native void set(int how, int ms);

	/** The screen is being touched now. */
	private static native void touch();

	/** How many videos the phone has begun to show in this session; 0 also for a phone that does not say. */
	private static native int videos();

	/** 0 no video is to be seen now, 1 there is one, 2 it is in step with its sound. */
	private static native int state();

	/** The next line about what the phone asked for and what was held; null for none. */
	private static native String note();
}
