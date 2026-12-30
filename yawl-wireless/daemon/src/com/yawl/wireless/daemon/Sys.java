package com.yawl.wireless.daemon;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Intent;
import android.net.LocalSocket;
import android.os.IBinder;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * The few hidden framework calls the daemon needs, by reflection so a build without one of them
 * only loses that feature. The daemon runs as root under app_process, without a Context.
 */
final class Sys {
	private static final String TAG = "sys";
	private static Method propGet, closeFd;
	private static Object am;

	private Sys() {}

	static String prop(String key) {
		try {
			if (propGet == null) {
				propGet = Class.forName("android.os.SystemProperties").getMethod("get", String.class);
			}
			return (String) propGet.invoke(null, key);
		} catch (Exception e) {
			return "";
		}
	}

	/**
	 * Sleeps until the property has that value. Android's own watchprops wakes us at each change of any property; false when
	 * that tool does not run (any more).
	 */
	static boolean await(String key, String value) {
		Process p = null;
		try {
			ProcessBuilder pb = new ProcessBuilder("/system/bin/toolbox", "watchprops");
			pb.redirectErrorStream(true); // where it writes
			p = pb.start();
			BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
			do {
				if (value.equals(prop(key))) return true;
			} while (r.readLine() != null);
			Lg.w(TAG, "watchprops ended");
		} catch (IOException e) {
			Lg.w(TAG, "watchprops: " + e);
		} finally {
			if (p != null) p.destroy();
		}
		return false;
	}

	static IBinder service(String name) {
		try {
			return (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class)
					.invoke(null, name);
		} catch (Exception e) {
			return null;
		}
	}

	/** Binder interface of a system service ("wifi" -> android.net.wifi.IWifiManager), or null. */
	static Object iface(String name, String type) {
		IBinder b = service(name);
		if (b == null) return null;
		try {
			return Class.forName(type + "$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
		} catch (Exception e) {
			Lg.w(TAG, type + ": " + e);
			return null;
		}
	}

	/**
	 * Close a socket we accepted. 4.4's own close() forgets those: each stays an open file until the
	 * process ends, and at 1024 of them nobody gets through any more.
	 */
	static void close(LocalSocket s) {
		try {
			FileDescriptor fd = s.getFileDescriptor();
			s.close();
			if (closeFd == null) closeFd = Class.forName("libcore.io.IoUtils").getMethod("closeQuietly", FileDescriptor.class);
			closeFd.invoke(null, fd); // nothing to do where close() did it
		} catch (Exception e) {
			Lg.w(TAG, "close: " + e);
		}
	}

	/** A call to Android's activity manager: its method of that name with that many arguments. */
	private static Object am(String name, Object... args) throws Exception {
		if (am == null) am = Class.forName("android.app.ActivityManagerNative").getMethod("getDefault").invoke(null);
		for (Method m : am.getClass().getMethods()) {
			if (m.getName().equals(name) && m.getParameterTypes().length == args.length) return m.invoke(am, args);
		}
		throw new NoSuchMethodException(name);
	}

	/** The screens on top ("package/class"), the one in front first; none when the image does not say. */
	static List<String> front(int count) {
		List<String> out = new ArrayList<String>();
		try {
			for (Object t : (List<?>) am("getTasks", count, 0, null)) { // 4.4: how many, flags, thumbnails
				ComponentName c = ((ActivityManager.RunningTaskInfo) t).topActivity;
				if (c != null) out.add(c.getPackageName() + "/" + c.getClassName());
			}
		} catch (Exception e) {
			Lg.w(TAG, "screens: " + e);
		}
		return out;
	}

	/** Send a broadcast as root; sticky replaces the last one with the same action. */
	static void broadcast(Intent i, boolean sticky) {
		try {
			am("broadcastIntent", null, i, null, null, 0, null, null, null, -1, false, sticky, 0);
		} catch (Exception e) {
			Lg.e(TAG, "broadcast " + i.getAction() + ": " + e);
		}
	}

	/** Start an app's service as root, exported or not. False: there is none of that name, or it would not start. */
	static boolean start(ComponentName service) {
		try {
			ComponentName c = (ComponentName) am("startService", null, new Intent().setComponent(service), null, 0);
			return service.equals(c); // else null, or what went wrong in place of the name
		} catch (Exception e) {
			Lg.e(TAG, "start " + service.flattenToShortString() + ": " + e);
			return false;
		}
	}

	/** Run a command, stdout and stderr together; killed after 15 s. Returns {exit code, output}. */
	static Object[] run(String... cmd) {
		final Process[] p = new Process[1];
		try {
			ProcessBuilder pb = new ProcessBuilder(cmd);
			pb.redirectErrorStream(true);
			p[0] = pb.start();
			Thread guard = new Thread() {
				@Override
				public void run() {
					try {
						Thread.sleep(15000);
						p[0].destroy();
					} catch (InterruptedException e) {
						// done in time
					}
				}
			};
			guard.setDaemon(true);
			guard.start();
			InputStream in = p[0].getInputStream();
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] b = new byte[4096];
			for (int n; (n = in.read(b)) > 0;) out.write(b, 0, n);
			int rc = p[0].waitFor();
			guard.interrupt();
			return new Object[] {rc, clean(out.toString("UTF-8"))};
		} catch (Exception e) {
			if (p[0] != null) p[0].destroy();
			return new Object[] {-1, String.valueOf(e)};
		}
	}

	/** Drops the dynamic linker's warnings, which some images print before any tool's own output. */
	static String clean(String s) {
		if (!s.contains("WARNING: linker:")) return s;
		StringBuilder sb = new StringBuilder();
		for (String l : s.split("\n", -1)) {
			if (l.startsWith("WARNING: linker:")) continue;
			if (sb.length() > 0) sb.append('\n');
			sb.append(l);
		}
		return sb.toString();
	}

	static int rc(Object[] r) {
		return (Integer) r[0];
	}

	static String text(Object[] r) {
		return (String) r[1];
	}
}
