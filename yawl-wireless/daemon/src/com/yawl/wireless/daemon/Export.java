package com.yawl.wireless.daemon;

import com.yawl.wireless.Proto;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Copies what an owner sends when something goes wrong to a USB stick:
 * YAWL-logs-<date>/ with the timeline, the factory lines kept during connection tries,
 * both packages' service and LivePatch logs, the
 * daemon's status, the properties that matter, and a logcat snapshot. These hold phone names and
 * Bluetooth addresses; the app says so before it asks for this.
 */
final class Export {
	private static final String TAG = "export";

	private Export() {}

	static String run(Core core) {
		String stick = stick();
		if (stick == null) return "err no USB stick";
		String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
		File dir = new File(stick, "YAWL-logs-" + stamp);
		if (!dir.mkdirs()) return "err cannot write to the stick";
		int n = 0;
		n += copy(new File(Proto.TIMELINE + ".1"), new File(dir, "timeline.1.log"));
		n += copy(new File(Proto.TIMELINE), new File(dir, "timeline.log"));
		n += copy(new File(Capture.FILE + ".1"), new File(dir, "factory.1.log"));
		n += copy(new File(Capture.FILE), new File(dir, "factory.log"));
		for (String id : new String[] {Proto.WIRELESS_ID, Proto.EV_ID}) {
			File[] logs = new File("/data/nemesis/logs/" + id).listFiles();
			if (logs != null) for (File f : logs) n += copy(f, new File(dir, id + "-" + f.getName()));
			n += copy(new File("/data/nemesis/logs/livepatch-" + id + ".log"), new File(dir, "livepatch-" + id + ".log"));
		}
		write(new File(dir, "status.txt"), core.status() + "\n\n" + props());
		// logcat writes straight to the stick; its output can be several MB
		Sys.run("sh", "-c", "logcat -d -v threadtime -b main -b system -b events > '" + dir + "/logcat.txt' 2>&1");
		// the audio server's tracks, outputs and delays: Android Auto plays through it
		Sys.run("sh", "-c", "dumpsys media.audio_flinger > '" + dir + "/audio.txt' 2>&1");
		Sys.run("sync");
		Lg.step(TAG, "logs copied to " + dir.getName() + " (" + (n + 3) + " files)");
		return "ok " + dir.getName();
	}

	/** The stick NEMESIS mounts, if one is there and writable. */
	static String stick() {
		for (String p : new String[] {"/storage/usb0", "/mnt/media_rw/usb0"}) {
			if (mounted(p) && new File(p).canWrite()) return p;
		}
		return null;
	}

	private static boolean mounted(String path) {
		try {
			BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream("/proc/mounts")));
			try {
				for (String l; (l = r.readLine()) != null;) {
					String[] f = l.split(" ");
					if (f.length > 1 && f[1].equals(path)) return true;
				}
			} finally {
				r.close();
			}
		} catch (Exception e) {
			Lg.w(TAG, "/proc/mounts: " + e);
		}
		return false;
	}

	/** Properties that decide wireless projection; nothing personal. */
	private static String props() {
		StringBuilder sb = new StringBuilder();
		String[] keys = {"ro.build.product", "ro.mobis.targetdir", "ro.build.display.id", "persist.ium.support",
				"persist.wifi.state", "persist.sys.iap2.wifi", "persist.sys.iap2.btconnection", "persist.iap2.iden.wireless",
				"init.svc.iptrules", "persist.service.adb.tcp.enable", "service.adb.tcp.port", "sys.usb.config"};
		for (String k : keys) sb.append(k).append('=').append(Sys.prop(k)).append('\n');
		return sb.toString();
	}

	private static int copy(File from, File to) {
		if (!from.isFile()) return 0;
		try {
			FileInputStream in = new FileInputStream(from);
			FileOutputStream out = new FileOutputStream(to);
			try {
				byte[] b = new byte[65536];
				for (int n; (n = in.read(b)) > 0;) out.write(b, 0, n);
			} finally {
				in.close();
				out.close();
			}
			return 1;
		} catch (Exception e) {
			Lg.w(TAG, from + ": " + e);
			return 0;
		}
	}

	private static void write(File f, String text) {
		try {
			FileOutputStream out = new FileOutputStream(f);
			try {
				out.write(text.getBytes("UTF-8"));
			} finally {
				out.close();
			}
		} catch (Exception e) {
			Lg.w(TAG, f + ": " + e);
		}
	}
}
