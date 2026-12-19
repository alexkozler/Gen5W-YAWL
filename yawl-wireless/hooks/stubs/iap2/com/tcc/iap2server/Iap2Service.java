package com.tcc.iap2server;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Compile-only stand-in for the factory iAP2 service: only what our hooks call. */
public class Iap2Service extends Service {
	/** The running session's component: 0 none, 1 USB CarPlay, 2 USB audio, 3-5 Bluetooth/external. */
	public static int getComponent() {
		return 0;
	}

	/** Ours: a serial starts component c with it as the device serial; null ends c. */
	public static void ppLink(Iap2Service s, String serial, int c) {
		throw new RuntimeException("stub");
	}

	/** The service's own binder (an IIap2Service). */
	@Override
	public IBinder onBind(Intent intent) {
		throw new RuntimeException("stub");
	}
}
