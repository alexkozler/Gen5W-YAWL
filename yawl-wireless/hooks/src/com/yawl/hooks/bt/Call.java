package com.yawl.hooks.bt;

import android.os.Handler;

import com.broadcom.bt.service.btcmservice.HfDeviceBTCMService;
import com.yawl.hooks.Yawl;

/**
 * YAWL Wireless in the factory Bluetooth app: the car's first call to a phone after Bluetooth came on. The factory waits
 * a second and then drops the call if a Bluetooth profile is still missing. Here it goes out the moment the last one is there.
 */
public final class Call {
	/** The factory's message for it. */
	static final int CALL = 1100;
	private static boolean waiting;

	private Call() {}

	/** Bluetooth has just said that it is ready. */
	public static synchronized void ready(HfDeviceBTCMService s, Handler h) {
		Music.listen(s, h);
		waiting = true;
		profile(s, h);
	}

	/** A Bluetooth profile is there. */
	public static synchronized void profile(HfDeviceBTCMService s, Handler h) {
		if (!waiting || !s.yawlComplete()) return;
		waiting = false;
		h.sendEmptyMessage(CALL);
		Yawl.log("bt", "Bluetooth and its profiles are ready: the phone is called");
	}
}
