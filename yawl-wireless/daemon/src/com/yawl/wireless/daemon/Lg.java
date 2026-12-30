package com.yawl.wireless.daemon;

import com.yawl.wireless.Proto;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Two outputs. The service log (stdout, which NEMESIS keeps in logs/yawl.wireless/daemon.log)
 * gets lines at or above the chosen level. The timeline gets every connection step, whatever the
 * level: it is the record an owner sends when something goes wrong. The newest timeline lines also
 * stay in memory for the app.
 */
final class Lg {
	static final int ERROR = 0, WARN = 1, INFO = 2, DEBUG = 3;
	private static final String LEVELS = "EWID";
	private static final long TIMELINE_MAX = 512 * 1024;
	/** Some fifty connections: what happened long before an app is opened is still there for it. */
	private static final int RECENT = 1500;

	static volatile int level = INFO;

	private static final SimpleDateFormat STAMP = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US);
	private static final int STAMPED = "MM-dd HH:mm:ss.SSS ".length();
	private static final ArrayDeque<String> recent = new ArrayDeque<String>();
	/** Lines from before the unit knew the time, each with its System.nanoTime(). */
	private static final List<Object[]> early = new ArrayList<Object[]>();
	/** 2024: an earlier clock has not been set yet (it starts years back until the car's time arrives). */
	private static final long CLOCK = 1704067200000L;
	private static FileOutputStream timeline;
	private static long timelineSize;

	private Lg() {}

	static void e(String tag, String msg) { out(ERROR, tag, msg); }
	static void w(String tag, String msg) { out(WARN, tag, msg); }
	static void i(String tag, String msg) { out(INFO, tag, msg); }
	static void d(String tag, String msg) { out(DEBUG, tag, msg); }

	static boolean on(int l) {
		return l <= level;
	}

	static void out(int l, String tag, String msg) {
		if (l > level) return;
		String line;
		synchronized (STAMP) {
			line = STAMP.format(new Date()) + ' ' + LEVELS.charAt(l) + ' ' + tag + ": " + msg;
		}
		System.out.println(line);
	}

	/** Steps so far; goes out in STATE, so an open Logs page knows to redraw. */
	static volatile int steps;
	/** Told after each step (Core: send STATE). */
	static volatile Runnable stepped;

	/** A connection step: always kept, also shown in the service log at info. */
	static void step(String src, String what) {
		step(src, what, System.currentTimeMillis());
	}

	static void step(String src, String what, long now) {
		String line = src + ": " + what;
		if (INFO <= level) System.out.println(stamp(now) + " I " + line);
		synchronized (recent) {
			if (now < CLOCK) {
				early.add(new Object[] {System.nanoTime(), line});
			} else {
				settle(now);
				keep(stamp(now) + ' ' + line);
			}
			steps++;
		}
		Runnable r = stepped;
		if (r != null) r.run();
	}

	private static String stamp(long t) {
		synchronized (STAMP) {
			return STAMP.format(new Date(t));
		}
	}

	/** The early lines, now that the time is known: each at the time it really was. */
	private static void settle(long now) {
		long at = System.nanoTime();
		for (Object[] e : early) keep(stamp(now - (at - (Long) e[0]) / 1000000) + ' ' + e[1]);
		early.clear();
	}

	private static void keep(String line) {
		if (recent.size() == RECENT) recent.removeFirst();
		recent.addLast(line);
		write(line);
	}

	/** Empties the timeline: both files and the lines kept for the app. The next step starts it again. */
	static boolean clearTimeline() {
		synchronized (recent) {
			recent.clear();
			early.clear();
			steps++;
			try {
				if (timeline != null) timeline.close();
			} catch (IOException e) {
				// closed either way
			}
			timeline = null;
			boolean ok = true;
			for (String f : new String[] {Proto.TIMELINE + ".1", Proto.TIMELINE}) {
				File x = new File(f);
				ok &= x.delete() || !x.exists();
			}
			return ok;
		}
	}

	/** Cut to nothing in place: its writer appends, so it goes on from the start. */
	static boolean empty(File f) {
		if (!f.isFile()) return true;
		try {
			new FileOutputStream(f).close();
			return true;
		} catch (IOException e) {
			return false;
		}
	}

	/** A small file's text; "" when it cannot be read. NUL bytes (as in /proc cmdlines) become spaces. */
	static String read(File f) {
		try {
			java.io.InputStream in = new java.io.FileInputStream(f);
			try {
				byte[] b = new byte[4096];
				int n = Math.max(0, in.read(b));
				return new String(b, 0, n, "UTF-8").replace('\0', ' ');
			} finally {
				in.close();
			}
		} catch (IOException e) {
			return "";
		}
	}

	static boolean overwrite(File f, String text) {
		return write(f, text, false);
	}

	static void append(File f, String line) {
		write(f, line + '\n', true);
	}

	private static boolean write(File f, String text, boolean append) {
		try {
			FileOutputStream out = new FileOutputStream(f, append);
			try {
				out.write(text.getBytes("UTF-8"));
			} finally {
				out.close();
			}
			return true;
		} catch (IOException e) {
			w("log", f + ": " + e);
			return false;
		}
	}

	/** At start: the end of the saved timeline, so the app shows what happened before a restart too. */
	static void reload() {
		synchronized (recent) {
			for (String f : new String[] {Proto.TIMELINE + ".1", Proto.TIMELINE}) {
				try {
					java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
							new java.io.FileInputStream(f), "UTF-8"));
					try {
						for (String l; (l = r.readLine()) != null;) {
							if (recent.size() == RECENT) recent.removeFirst();
							recent.addLast(l);
						}
					} finally {
						r.close();
					}
				} catch (IOException e) {
					// none yet
				}
			}
		}
	}

	/** The newest n timeline lines, oldest first; src: only that source's ("ev" takes "ev.gpm" too), "" for all. */
	static List<String> tail(int n, String src) {
		ArrayDeque<String> out = new ArrayDeque<String>();
		synchronized (recent) {
			settle(System.currentTimeMillis()); // asked for: shown with whatever time there is
			for (String l : recent) {
				if (src.length() > 0 && !l.startsWith(src + ":", STAMPED) && !l.startsWith(src + ".", STAMPED)) continue;
				if (out.size() == n) out.removeFirst();
				out.addLast(l);
			}
		}
		return new ArrayList<String>(out);
	}

	private static void write(String line) {
		try {
			if (timeline == null) {
				File f = new File(Proto.TIMELINE);
				timelineSize = f.length();
				timeline = new FileOutputStream(f, true);
			}
			byte[] b = (line + '\n').getBytes("UTF-8");
			timeline.write(b);
			timelineSize += b.length;
			if (timelineSize > TIMELINE_MAX) {
				// one old copy, like NEMESIS's own logs
				timeline.close();
				timeline = null;
				new File(Proto.TIMELINE).renameTo(new File(Proto.TIMELINE + ".1"));
			}
		} catch (IOException e) {
			timeline = null; // the folder may not be there yet; try again next time
		}
	}
}
