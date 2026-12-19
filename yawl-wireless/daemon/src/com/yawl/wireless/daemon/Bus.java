package com.yawl.wireless.daemon;

import android.net.LocalServerSocket;
import android.net.LocalSocket;

import com.yawl.wireless.Proto;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Set;

/**
 * The local socket the apps (and later anything else of ours) ask the daemon through. A request is
 * one line; the reply is lines ending with one that starts with "ok" or "err". Only root, the
 * system and our two apps are answered.
 */
final class Bus extends Thread {
	private static final String TAG = "bus";
	private final Core core;
	private final Set<Integer> apps = new HashSet<Integer>();
	private long appsReadAt;

	Bus(Core core) {
		super("bus");
		this.core = core;
		setDaemon(true);
	}

	@Override
	public void run() {
		LocalServerSocket server;
		try {
			server = new LocalServerSocket(Proto.SOCKET);
		} catch (Exception e) {
			// another daemon holds the name: leave it be and let NEMESIS see us end
			Lg.e(TAG, "socket " + Proto.SOCKET + ": " + e + "; exiting");
			System.exit(1);
			return;
		}
		while (true) {
			try {
				final LocalSocket s = server.accept();
				new Thread("bus-client") {
					@Override
					public void run() {
						serve(s);
					}
				}.start();
			} catch (Exception e) {
				// it would fail again at once, for ever: end, and NEMESIS starts us clean
				Lg.e(TAG, "accept: " + e + "; exiting");
				System.exit(1);
			}
		}
	}

	private void serve(LocalSocket s) {
		try {
			int uid = s.getPeerCredentials().getUid();
			s.setSoTimeout(30000);
			OutputStream out = s.getOutputStream(); // never flushed: 4.4's waits without end for a reader
			if (!allowed(uid)) {
				Lg.w(TAG, "refused uid " + uid);
				out.write("err not allowed\n".getBytes());
				return;
			}
			BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
			for (String line; (line = in.readLine()) != null;) {
				if (line.length() == 0) continue;
				if (line.startsWith("ev ")) {
					// what a factory app just did or heard: acted on in turn, nobody waits for it
					Lg.d(TAG, line);
					core.event(line.substring(3));
					out.write("ok\n".getBytes());
					continue;
				}
				if (!reads(line)) Lg.d(TAG, uid + ": " + line); // the app's page reads would drown the log
				out.write((core.call(line, uid) + '\n').getBytes("UTF-8"));
			}
		} catch (Exception e) {
			Lg.d(TAG, "client: " + e);
		} finally {
			Sys.close(s);
		}
	}

	private static boolean reads(String line) {
		return line.startsWith("status") || line.startsWith("settings") || line.startsWith("get ") || line.startsWith("timeline");
	}

	private synchronized boolean allowed(int uid) {
		// root, system (the patched factory apps)
		if (uid == 0 || uid == 1000 || apps.contains(uid)) return true;
		// an app reinstalled under a new uid: read the list again, at most every 5 s
		long now = android.os.SystemClock.elapsedRealtime();
		if (now - appsReadAt < 5000 && appsReadAt != 0) return false;
		appsReadAt = now;
		apps.clear();
		try {
			BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream("/data/system/packages.list")));
			try {
				for (String l; (l = r.readLine()) != null;) {
					String[] f = l.split(" ");
					// our two apps, and the patched navigation app (it runs under its own uid)
					if (f.length > 1 && (f[0].equals(Proto.WIRELESS_APP) || f[0].equals(Proto.EV_APP) || f[0].equals("com.mnsoft.navi"))) {
						apps.add(Integer.parseInt(f[1]));
					}
				}
			} finally {
				r.close();
			}
		} catch (Exception e) {
			Lg.w(TAG, "packages.list: " + e);
		}
		return apps.contains(uid);
	}
}
