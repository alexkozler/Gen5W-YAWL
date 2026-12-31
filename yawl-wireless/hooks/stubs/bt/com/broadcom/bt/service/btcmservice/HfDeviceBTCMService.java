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

	/** The CarPlay phone's address while it is on Bluetooth, else null. */
	public String dJ() {
		throw new RuntimeException("stub");
	}

	/** What the manager is doing: 0 nothing, 1 connecting, 2 connected. */
	public int btcmGetCurrentState() {
		throw new RuntimeException("stub");
	}

	/** The address of the phone it is connecting, or null (ours). */
	public String yawlConnecting() {
		throw new RuntimeException("stub");
	}

	/** Nobody was sent away for CarPlay (ours: clears the factory's note to call that phone again). */
	public void yawlOthersStay() {
		throw new RuntimeException("stub");
	}

	/** After CarPlay the car calls this phone first, not the one CarPlay ran on (ours, for the factory's private iJ). */
	public void yawlCallFirst(String addr) {
		throw new RuntimeException("stub");
	}

	/**
	 * The car stops calling this lost phone (ours): it is lost no more, and that is said as the factory says it when it stops
	 * by itself. The other lost phone, or null.
	 */
	public BluetoothDevice yawlGiveUp(BluetoothDevice phone) {
		throw new RuntimeException("stub");
	}

	/** The car is in valet mode (ours, for the factory's private ec()). */
	public boolean yawlValet() {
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
