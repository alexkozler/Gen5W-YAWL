package com.daudio.app.phoneprojection.wireless.service;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.os.Message;

/** Compile-only stand-in: the factory's wireless projection service. */
public class WirelessPhoneProjectionService extends Service {
	/** Posts a copy of the message to the service's handler after the delay. */
	public final void a(Message m, long delay) {
		throw new RuntimeException("stub");
	}

	/** Starts the factory's own connection timeout for this phone. */
	public final void c(String addr, String serial) {
		throw new RuntimeException("stub");
	}

	/** Forgets the connected and next phone and the phone status list (the profile switch reset). */
	public final void dp() {
		throw new RuntimeException("stub");
	}

	@Override
	public IBinder onBind(Intent i) {
		return null;
	}
}
