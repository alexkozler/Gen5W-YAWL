package com.yawl.hooks.bt;

import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.os.Handler;

import com.broadcom.bt.service.btcmservice.HfDeviceBTCMService;
import com.yawl.hooks.Yawl;

/**
 * YAWL Wireless in the factory Bluetooth app: the music link of the phone that starts wireless Android Auto. The factory
 * takes it off once Android Auto runs, but it is calling other phones by then and has to break that off first: the link goes
 * seconds late, right after the phone's first music, which skips. Here it goes while Android Auto still starts, at the
 * moment the car would call the next phone, and that call comes next.
 *
 * It stays off until Android Auto runs, however long the phone takes. The car calls back whatever link a phone lacks, but not the music of
 * the one that runs Android Auto. For this phone that counts from the moment its music goes; once Android Auto runs the car knows by itself.
 */
public final class Music {
	/** The connection manager goes on to the next phone: in a round of calls, or with a new round. */
	private static final int NEXT = 600, ROUND = 70;
	/** The factory's message for it: the music of the phone Android Auto ran on comes back, then the other phones' turn. */
	private static final int BACK = 2220;
	/** And for the end of a start, half a second after Android Auto's word for it: the car calls the other phones. */
	private static final int OTHERS = 2230;

	private static HfDeviceBTCMService car;
	private static Handler handler;
	/** The phone Android Auto starts or runs on (the daemon says so), and the one whose music went off for it. */
	private static String phone, off;
	/** Android Auto is not there yet: the car does not know of it. */
	private static boolean starting;

	private Music() {}

	/** Bluetooth is ready: hear the daemon. */
	static synchronized void listen(HfDeviceBTCMService s, Handler h) {
		boolean first = car == null;
		car = s;
		handler = h;
		if (first) Yawl.listen(s.getApplicationContext(), new Yawl.Cmd() {
			@Override
			public void on(String what, Intent i) {
				if ("aa-phone".equals(what)) phone(i.getStringExtra("addr"), i.getStringExtra("failed"));
			}
		});
	}

	/** Android Auto starts or runs on this phone (none: ""). failed: the phone on which it did not come up gets its music back. */
	static synchronized void phone(String addr, String failed) {
		boolean back = off != null && off.equals(failed);
		if (!addr.equals(phone)) { // else the daemon started anew and says it again
			phone = addr;
			off = null;
			starting = addr.length() > 0;
		}
		if (back && car.S(car.as(failed))) handler.sendEmptyMessage(BACK);
	}

	/** The car heard from an app that a phone runs in it, or no longer does (type 1: Android Auto). */
	public static synchronized void runs(int type, boolean on) {
		if (type == 1 && on) starting = false;
	}

	/**
	 * A phone runs in an app, and the car drops what an earlier word of that app left to do. Not the other phones' turn after
	 * our music went off: that word can come right before Android Auto is up, and there is none after it.
	 */
	public static synchronized void drops(Handler h, int type) {
		if (type != 1 || off == null) h.removeMessages(OTHERS);
	}

	/** Does this phone run Android Auto? The car has just said no. Yes, as good as: it starts there, and its music went off for it. */
	public static synchronized boolean starts(BluetoothDevice d) {
		return starting && off != null && d != null && off.equals(d.getAddress());
	}

	/** Android Auto starts or runs, on another phone than this one. */
	static synchronized boolean onOther(String addr) {
		return phone != null && phone.length() > 0 && !phone.equals(addr);
	}

	/**
	 * CarPlay is over and the car calls the phones back, the iPhone first. When Android Auto runs beside it, its phone comes
	 * first: only one gets hands-free, and there is nothing else the car may open to that phone. It would call it and hang
	 * up, over and over. That phone, or null.
	 */
	static synchronized String comesFirst(HfDeviceBTCMService s) {
		BluetoothDevice p = phone == null || phone.length() == 0 ? null : s.as(phone);
		if (p == null || s.S(p)) return null;
		s.yawlCallFirst(phone);
		return phone;
	}

	/** The connection manager is about to handle this message. True: it is not to, the music goes off first. */
	public static synchronized boolean first(HfDeviceBTCMService s, int message) {
		if (message != NEXT && message != ROUND || phone == null || phone.length() == 0) return false;
		BluetoothDevice p = s.as(phone);
		if (!s.N(p) || !s.O(p)) return false;
		off = phone;
		s.yawlMusicOff(phone);
		Yawl.log("bt", "Android Auto starts on " + phone + ": its Bluetooth music goes, then the other phones are called");
		return true;
	}
}
