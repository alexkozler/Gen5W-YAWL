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

	/** The phone's Bluetooth address: 1 the USB session's, 2 the wireless one's, -1 of the one that starts or runs. */
	public final String getGpmBtAddress(int mode) {
		throw new RuntimeException("stub");
	}

	/** Its USB serial number, in the same way; may be there for a wireless one too. */
	public final String getGpmSerial(int mode) {
		throw new RuntimeException("stub");
	}

	/** Resets the USB hub: a phone on the cable goes and comes back. */
	public final void callResetDBUS() {
		throw new RuntimeException("stub");
	}

	public final void setGpmStartMode(int mode) {
		throw new RuntimeException("stub");
	}

	/** The phone the factory's retry after a lost wireless link is for; clear forgets it. */
	public final void setWirelessReconnectAddress(String addr, boolean clear) {
		throw new RuntimeException("stub");
	}

	/** The factory's own retry over Wi-Fi, after so many ms; one that waits already is replaced. Private in the factory's app. */
	private void sendWifiReconnectMessage(int ms) {
		throw new RuntimeException("stub");
	}

	@Override
	public IBinder onBind(Intent i) {
		return null;
	}
}
