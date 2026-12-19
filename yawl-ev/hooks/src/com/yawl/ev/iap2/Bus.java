package com.yawl.ev.iap2;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.io.IOException;
import java.io.OutputStream;

/**
 * Lines for YAWL Wireless's connection timeline (it goes into the log export) and logcat. Sent
 * off the caller's thread, one connection per line; no daemon, no line.
 */
final class Bus {
	static final String TAG = "YAWL";
	private static final String SOCKET = "yawl";
	/** "ev.iap2" or "ev.gpm": the timeline's source, from this copy's package. */
	static final String SRC = src(Bus.class.getName());
	private static Handler out;

	private Bus() {}

	static String src(String cls) {
		String p = cls.substring(0, cls.lastIndexOf('.'));
		return p.substring(p.indexOf(".ev.") + 1);
	}

	/** A milestone a person reading the timeline needs. Never a VIN or a phone's details. */
	static void step(String text) {
		Log.i(TAG, SRC + ": " + text);
		send("step " + SRC + " " + text);
	}

	static void log(String text) {
		Log.i(TAG, SRC + ": " + text);
	}

	static void warn(String text, Throwable t) {
		Log.w(TAG, SRC + ": " + text, t);
	}

	/** Runs r on the bus thread, after what was sent before it. */
	static synchronized void later(Runnable r) {
		if (out == null) {
			HandlerThread t = new HandlerThread("nemesis-ev");
			t.start();
			out = new Handler(t.getLooper());
		}
		out.post(r);
	}

	private static void send(final String line) {
		later(new Runnable() {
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
			OutputStream o = s.getOutputStream();
			// no flush: 4.4's waits without end for the other side to read
			o.write((line.replace('\n', ' ') + "\n").getBytes("UTF-8"));
			s.getInputStream().read(new byte[64]); // the daemon's reply: it has the line
		} catch (IOException e) {
			// no daemon: nothing to tell
		} finally {
			try {
				s.close();
			} catch (IOException e) {
				// closed already
			}
		}
	}
}
