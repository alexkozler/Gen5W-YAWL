package com.yawl.hooks;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * YAWL Wireless inside a patched factory app. A patched factory method calls a static method of
 * its app's hook class (com.yawl.hooks.<app>.*); the hook uses this class to tell the daemon what
 * happened (ev), to add a line to the connection timeline (step), to read switches (on) and to take
 * the daemon's commands (listen).
 *
 * Fail safe: nothing here blocks the caller or throws into factory code. The socket is written from
 * one background thread, in order; with no daemon a line is dropped and the app behaves as stock.
 */
public final class Yawl {
	public static final String TAG = "YAWL";
	private static final String SOCKET = "yawl";
	private static final String CMD = "com.yawl.wireless.CMD";
	private static final String CONF = "/data/nemesis/yawl/wireless.conf";
	/** Senders of CMD must hold this: root and the system do, ordinary apps don't. */
	private static final String CMD_PERMISSION = "android.permission.CONNECTIVITY_INTERNAL";
	/**
	 * The extension points' version: their names, arguments, results and threads. Raised only when a
	 * point an add-on fills changes or goes (a new point leaves it). An add-on class declares the version it
	 * was built for as {@code public static final int YAWL_API}; one that differs is never called.
	 * Same number as Proto.ADDON_API.
	 */
	public static final int ADDON_API = 1;

	private static Handler bus;
	private static Map<String, String> conf;
	private static long confStamp;
	private static final Map<String, Method> addons = new HashMap<String, Method>();

	private Yawl() {}

	/** "ev <name> <args>" to the daemon, e.g. ev("bt.spp-up", address). */
	public static void ev(String name, String args) {
		send("ev " + name + (args == null || args.length() == 0 ? "" : " " + args));
	}

	/** A line in the connection timeline (and in logcat), under src. */
	public static void step(String src, String text) {
		Log.i(TAG, src + ": " + text);
		send("step " + src + " " + text);
	}

	/** Saves a switch, as our app does. The daemon refuses a value the switch does not take. */
	public static void set(String key, String value) {
		send("set " + key + " " + value);
	}

	public static void log(String src, String text) {
		Log.i(TAG, src + ": " + text);
	}

	public static void warn(String src, String text, Throwable t) {
		Log.w(TAG, src + ": " + text, t);
	}

	/** A switch from wireless.conf ("1" is on). The file is read again when it changed: ask when the value is used. */
	public static boolean on(String key, boolean def) {
		String v = conf().get(key);
		return v == null ? def : v.equals("1");
	}

	public static String conf(String key, String def) {
		String v = conf().get(key);
		return v == null ? def : v;
	}

	private static synchronized Map<String, String> conf() {
		long t = new File(CONF).lastModified(); // 0 when there is none
		if (conf != null && t == confStamp) return conf;
		// Android 4.4 tells it to the second only: saved again within that one, the file looks the same
		confStamp = Math.abs(System.currentTimeMillis() - t) < 2000 ? -1 : t;
		conf = new HashMap<String, String>();
		BufferedReader r = null;
		try {
			r = new BufferedReader(new InputStreamReader(new FileInputStream(CONF), "UTF-8"));
			for (String l; (l = r.readLine()) != null;) {
				int eq = l.indexOf('=');
				if (eq > 0) conf.put(l.substring(0, eq).trim(), l.substring(eq + 1).trim());
			}
		} catch (IOException e) {
			// no settings yet: every switch at its default
		} finally {
			try {
				if (r != null) r.close();
			} catch (IOException e) {
				// read already
			}
		}
		return conf;
	}

	/**
	 * An extension point another package (YAWL EV) may fill: calls the public static
	 * <cls>.<method>(Object) if that class is in this app, else does nothing and returns null. Looked
	 * up once; an exception in it is logged, never passed to the factory code.
	 */
	public static Object addon(String cls, String method, Object arg) {
		String key = cls + '.' + method;
		Method m;
		synchronized (addons) {
			if (!addons.containsKey(key)) {
				Method found = null;
				try {
					Class<?> c = Class.forName(cls, true, Yawl.class.getClassLoader());
					int want = c.getField("YAWL_API").getInt(null);
					if (want == ADDON_API) {
						found = c.getMethod(method, Object.class);
					} else if (!addons.containsKey(cls)) {
						addons.put(cls, null); // say it once per class
						step("addons", cls + " is built for hook points " + want + ", these are " + ADDON_API
								+ ": it stays off until both packages match");
					}
				} catch (Throwable t) {
					// that package is not installed (or predates the version check: not called)
				}
				addons.put(key, found);
			}
			m = addons.get(key);
		}
		if (m == null) return null;
		try {
			return m.invoke(null, arg);
		} catch (Throwable t) {
			warn("addon", key, t);
			return null;
		}
	}

	/** What a hook does with a command. Runs on the app's main thread. */
	public interface Cmd {
		void on(String what, Intent i);
	}

	/** The daemon's commands for this app: CMD sent to this package, the command in extra "do". */
	public static void listen(Context c, final Cmd cmd) {
		try {
			c.registerReceiver(new BroadcastReceiver() {
				@Override
				public void onReceive(Context x, Intent i) {
					String what = i.getStringExtra("do");
					if (what == null) return;
					try {
						cmd.on(what, i);
					} catch (RuntimeException e) {
						warn("cmd", what, e);
					}
				}
			}, new IntentFilter(CMD), CMD_PERMISSION, null);
		} catch (RuntimeException e) {
			warn("cmd", "cannot listen", e);
		}
	}

	/** The thread that writes to the daemon, for a receiver that should not hold up the app's main thread. */
	public static synchronized Handler bus() {
		if (bus == null) {
			HandlerThread t = new HandlerThread("yawl");
			t.start();
			bus = new Handler(t.getLooper());
		}
		return bus;
	}

	static void send(final String line) {
		bus().post(new Runnable() {
			@Override
			public void run() {
				write(line);
			}
		});
	}

	private static void write(String line) {
		LocalSocket s = new LocalSocket();
		try {
			s.connect(new LocalSocketAddress(SOCKET));
			s.setSoTimeout(5000);
			OutputStream out = s.getOutputStream();
			// no flush: 4.4's waits without end for the other side to read
			out.write((line.replace('\n', ' ') + "\n").getBytes("UTF-8"));
			s.getInputStream().read(new byte[64]); // the daemon's reply: it has the line
		} catch (IOException e) {
			// no daemon: the factory goes on as stock
		} finally {
			try {
				s.close();
			} catch (IOException e) {
				// closed already
			}
		}
	}
}
