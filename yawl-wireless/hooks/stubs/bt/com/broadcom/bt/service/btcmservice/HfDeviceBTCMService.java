package com.broadcom.bt.service.btcmservice;

import android.bluetooth.BluetoothDevice;
import android.content.Context;

/** Compile-only stand-in: the car's Bluetooth connection manager (an Android service). */
public class HfDeviceBTCMService {
	/** Android's own. */
	public Context getApplicationContext() {
		throw new RuntimeException("stub");
	}

	/** Bluetooth has said that it is ready and all its profiles are there (ours, for the factory's private do()). */
	public boolean yawlComplete() {
		throw new RuntimeException("stub");
	}

	/** CarPlay runs. */
	public boolean dK() {
		throw new RuntimeException("stub");
	}

	/** The reason that came with "CarPlay runs". */
	public int dL() {
		throw new RuntimeException("stub");
	}

	/** The phone at this address is the one CarPlay runs on. */
	public boolean ar(String addr) {
		throw new RuntimeException("stub");
	}

	/** The paired phone at this address. */
	public BluetoothDevice as(String addr) {
		throw new RuntimeException("stub");
	}

	/** The phone is connected, with any of its profiles. */
	public boolean S(BluetoothDevice phone) {
		throw new RuntimeException("stub");
	}

	/** Its hands-free is up. */
	public boolean N(BluetoothDevice phone) {
		throw new RuntimeException("stub");
	}

	/** Its music link is up. */
	public boolean O(BluetoothDevice phone) {
		throw new RuntimeException("stub");
	}

	/**
	 * Takes the phone's music link off for Android Auto (ours, of the factory's own steps): the phone counts as Android
	 * Auto's (iI), the others are called once that runs (iK), and off it goes (btcmOnlyA2dpDisconnect).
	 */
	public void yawlMusicOff(String addr) {
		throw new RuntimeException("stub");
	}
}
