package com.google.android.projection.service;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Compile-only stand-in: the factory Android Auto service. */
public class GalReceiverService extends Service {
	/** 0 idle, 1 a USB session is starting, 2 a wireless one. */
	public final int getGpmStartMode() {
		throw new RuntimeException("stub");
	}

	/** 0 none, 1 USB session up, 2 wireless session up. */
	public final int getGpmSessionConnectMode() {
		throw new RuntimeException("stub");
	}

	/** Session status; 3 = USB transport starting, higher = further on. */
	public final int getGpmStatus(boolean wireless) {
		throw new RuntimeException("stub");
	}

	public final void setGpmStartMode(int mode) {
		throw new RuntimeException("stub");
	}

	@Override
	public IBinder onBind(Intent i) {
		return null;
	}
}
