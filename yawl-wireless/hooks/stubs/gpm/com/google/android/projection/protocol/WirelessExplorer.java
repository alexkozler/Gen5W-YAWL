package com.google.android.projection.protocol;

/** Compile-only stand-in: the factory's talk with the phones over Bluetooth, before wireless Android Auto runs. */
public class WirelessExplorer {
	/** The one of the running app; null before it is up. */
	public static WirelessExplorer getWirelessExplorer() {
		throw new RuntimeException("stub");
	}

	/** The phone's data link to the car is open. */
	public boolean isReadyWirelessConnect(String addr) {
		throw new RuntimeException("stub");
	}
}
