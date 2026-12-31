package com.yawl.hooks.bt;

import android.bluetooth.BluetoothDevice;
import android.os.Message;

import com.broadcom.bt.service.btcmservice.HfDeviceBTCMService;
import com.yawl.hooks.Yawl;

/**
 * YAWL Wireless in the factory Bluetooth app: a phone that dropped off Bluetooth while another one projects over Wi-Fi. The
 * factory calls it again and again for as long as it stays away, some five seconds each, and Bluetooth has time for little
 * else. Here each lost phone is called once; then the car is at rest, as after any round of calls.
 */
public final class Lost {
	/** A call to a lost phone came to nothing: with no phone on Bluetooth, or beside one (then with this in arg1). */
	private static final int ALONE = 611, BESIDE = 601, FAILED = 401;
	/** The next call of a round, in the same two states; the round is over when there is none (0 in arg1). */
	private static final int NEXT_ALONE = 610, NEXT_BESIDE = 600;

	private Lost() {}

	/** The connection manager is about to handle this message: a call that failed becomes the other lost phone's turn, or the end. */
	public static void again(HfDeviceBTCMService s, Message m) {
		try {
			if (m.what != ALONE && (m.what != BESIDE || m.arg1 != FAILED)) return;
			BluetoothDevice lost = (BluetoothDevice) m.obj;
			if (lost == null || !beside(s, lost.getAddress())) return;
			BluetoothDevice next = s.yawlGiveUp(lost);
			Yawl.log("bt", lost + " does not answer and another phone projects: the car stops calling it" + (next == null ? "" : ", " + next + " is next"));
			m.obj = next;
			if (next != null) return;
			m.what = m.what == ALONE ? NEXT_ALONE : NEXT_BESIDE;
			m.arg1 = 0;
		} catch (Throwable t) {
			Yawl.warn("bt", "lost", t);
		}
	}

	/** Another phone than this one projects over Wi-Fi. */
	private static boolean beside(HfDeviceBTCMService s, String addr) {
		return s.dK() && Others.stay(s) && !s.ar(addr) || Music.onOther(addr);
	}
}
