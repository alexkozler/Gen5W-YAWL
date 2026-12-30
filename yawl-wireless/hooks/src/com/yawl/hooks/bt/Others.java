package com.yawl.hooks.bt;

import android.bluetooth.BluetoothDevice;
import android.os.Handler;
import android.os.Message;

import com.broadcom.bt.service.btcmservice.HfDeviceBTCMService;
import com.yawl.hooks.Yawl;

/**
 * YAWL Wireless in the factory Bluetooth app: the other phones while CarPlay runs. The factory keeps hands-free off
 * every phone then, which is made for an iPhone on the cable: a phone that is connected loses it, one that connects is
 * cut off. Over Wi-Fi only the CarPlay phone itself stays off Bluetooth.
 */
public final class Others {
	/** What our CarPlay hook says with "CarPlay runs" (dipo.DipoHook.reason). */
	private static final int WIRELESS = 1;
	/** The factory's message to itself: look who has to leave Bluetooth for CarPlay. */
	static final int CHECK = 2100;
	/** The connection manager's states. */
	static final int CONNECTING = 1, CONNECTED = 2;

	private Others() {}

	/** While CarPlay runs: the phones beside it stay as they are. */
	static boolean stay(HfDeviceBTCMService s) {
		return s.dL() == WIRELESS;
	}

	/**
	 * A message for the factory's connection handler; true: done here, as the factory would drop a phone that stays. With no
	 * CarPlay any more it calls the phones back.
	 */
	public static boolean checked(HfDeviceBTCMService s, Handler h, Message m) {
		try {
			if (m.what != CHECK) return false;
			String first = s.dK() ? null : Music.comesFirst(s);
			if (first != null) Yawl.log("bt", "CarPlay is over: " + first + " is called first, Android Auto runs on it");
			if (!keeps(s)) return false;
			h.removeMessages(CHECK);
			return true;
		} catch (Throwable t) {
			Yawl.warn("bt", "check", t);
			return false;
		}
	}

	/** Its look at who has to leave would find a phone that stays; for the CarPlay phone and in valet mode it is stock's. */
	static boolean keeps(HfDeviceBTCMService s) {
		if (!stay(s) || !s.dK() || s.yawlValet()) return false;
		int state = s.btcmGetCurrentState();
		if (state == CONNECTING) {
			String phone = s.yawlConnecting();
			return phone != null && !s.ar(phone);
		}
		if (state != CONNECTED || s.dJ() != null) return false;
		s.yawlOthersStay();
		return true;
	}

	/** CarPlay keeps this phone's hands-free off. */
	public static boolean out(HfDeviceBTCMService s, BluetoothDevice phone) {
		return s.dK() && (!stay(s) || phone == null || s.ar(phone.getAddress()));
	}
}
