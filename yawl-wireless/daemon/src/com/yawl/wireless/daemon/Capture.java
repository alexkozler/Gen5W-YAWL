package com.yawl.wireless.daemon;

import com.yawl.wireless.Proto;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The factory's own CarPlay, iAP2, Android Auto and hotspot log lines, kept while a phone connects and
 * while its session runs. The car's log rolls over in well under a minute, so the lines that say what
 * went wrong are gone before anyone can copy them. One logcat with a tag filter runs from a phone's
 * first event until two minutes after the last one or after the session; at any other time nothing runs.
 */
final class Capture {
	private static final String TAG = "capture";
	static final String FILE = Proto.HOME + "/factory.log";
	static final String PID = Proto.HOME + "/factory.pid";
	/** Long enough for a session to come up or for the factory to give up on it. */
	static final long QUIET = 120000;
	/** Then factory.log.1: at most 2 MB on /data. */
	static final long MAX = 1024 * 1024;
	/** Tags as logcat takes them; a bare tag is kept at every level. */
	static final String[] TAGS = {"CarPlay_", "TccCarPlay", "DiPOManager", "Iap2Service", "iAP2", "PhoneProjection",
			"AAProjection", "GalReceiver", "hostapd", "bt-rfcomm", "YAWL", "AndroidRuntime:E",
			"libc:F", "DEBUG:I", "cpaudio", "NavigationCluster"};
	/** Hook events that come and go while a session simply runs, or at every start. */
	private static final Set<String> ROUTINE = new HashSet<String>(Arrays.asList("dipo.show", "proj.up", "proj.profile", "bt.power", "bt.cmd"));
	private static final SimpleDateFormat STAMP = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US);

	private final Core core;
	private volatile Process p;
	/** The time of the last line kept, as logcat prints it: a new logcat skips what is already kept. */
	volatile String last = "";

	Capture(Core core) {
		this.core = core;
	}

	/** Whether a hook event says a phone is connecting, or its session changed. */
	static boolean counts(String event) {
		return !ROUTINE.contains(event);
	}

	/** A connection event (main thread): keep the lines from now on. Without a session, for two minutes. */
	void touch(String why, boolean session) {
		core.cancel(stop);
		if (!session) core.later(QUIET, stop);
		if (p == null) start(why);
	}

	private final Runnable stop = new Runnable() {
		@Override
		public void run() {
			stop("two minutes without a connection event");
		}
	};

	void stop(String why) {
		core.cancel(stop);
		if (p == null) return;
		p.destroy();
		p = null;
		Lg.i(TAG, "factory log lines no longer kept: " + why);
	}

	/** The service is ending (any thread): logcat goes with it. */
	void end() {
		Process q = p;
		if (q != null) q.destroy();
	}

	private void start(final String why) {
		leftover();
		final String now = STAMP.format(new Date());
		// the clock went back since the last line kept: keep everything rather than skip it all
		final String skip = last.compareTo(now) > 0 ? "" : last;
		final Process proc;
		try {
			proc = new ProcessBuilder(command()).redirectErrorStream(true).start();
		} catch (Exception e) {
			Lg.w(TAG, "logcat: " + e);
			return;
		}
		p = proc;
		Lg.i(TAG, "factory log lines kept from now: " + why);
		new Thread("capture") {
			@Override
			public void run() {
				read(proc, new File(FILE), new File(PID), now + " kept from here on: " + why, skip);
			}
		}.start();
	}

	/** The shell says its pid, then becomes logcat; a daemon killed outright leaves that pid behind. */
	static List<String> command() {
		StringBuilder sb = new StringBuilder("echo $$; exec logcat -v threadtime");
		for (String t : TAGS) sb.append(' ').append(t.indexOf(':') > 0 ? t : t + ":V");
		sb.append(" '*:S'");
		return new ArrayList<String>(Arrays.asList("sh", "-c", sb.toString()));
	}

	/** Reader thread: logcat's lines into f (factory.log) until logcat ends. */
	void read(Process proc, File f, File pidFile, String head, String skip) {
		OutputStream out = null;
		int pid = -1;
		try {
			BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), "UTF-8"));
			pid = parse(r.readLine());
			if (pid > 0) Lg.overwrite(pidFile, pid + "\n");
			out = new FileOutputStream(f, true);
			long size = f.length();
			size += line(out, "--- " + head);
			boolean old = skip.length() > 0;
			for (String l; (l = r.readLine()) != null;) {
				// logcat starts with what the car still holds: part of it may be kept already
				if (old && (l.length() < 18 || l.substring(0, 18).compareTo(skip) <= 0)) continue;
				old = false;
				if (l.length() >= 18 && Character.isDigit(l.charAt(0))) last = l.substring(0, 18);
				size += line(out, l);
				if (size > MAX && (size = f.length()) > MAX) {
					out.close();
					f.renameTo(new File(f.getPath() + ".1"));
					out = new FileOutputStream(f, true);
					size = 0;
				}
			}
		} catch (IOException e) {
			Lg.w(TAG, "factory log: " + e);
		} finally {
			try {
				if (out != null) out.close();
			} catch (IOException e) {
				// nothing left to keep
			}
			proc.destroy();
			try {
				proc.waitFor();
			} catch (InterruptedException e) {
				// ending anyway
			}
			if (pid > 0 && String.valueOf(pid).equals(Lg.read(pidFile).trim())) pidFile.delete();
		}
	}

	private static int line(OutputStream out, String l) throws IOException {
		byte[] b = (l + "\n").getBytes("UTF-8");
		out.write(b);
		return b.length;
	}

	/** A logcat a daemon killed outright left running (it also ends at its next line, with no reader). */
	static void leftover() {
		File f = new File(PID);
		int pid = parse(Lg.read(f).trim());
		if (pid > 0 && Lg.read(new File("/proc/" + pid + "/cmdline")).startsWith("logcat")) {
			android.os.Process.killProcess(pid);
			Lg.i(TAG, "stopped a logcat left from before, pid " + pid);
		}
		f.delete();
	}

	private static int parse(String s) {
		try {
			return s == null ? -1 : Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return -1;
		}
	}
}
