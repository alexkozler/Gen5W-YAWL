package com.broadcom.bt.hfdevice.hfbtcm;

import android.bluetooth.BluetoothDevice;
import android.content.Context;

/** Compile-only stand-in: the car's Bluetooth connection manager client (one per process). */
public final class HfDeviceBTCMManager {
	/** The process's instance, made and bound on first use. */
	public static HfDeviceBTCMManager setInstance(Context c) {
		throw new RuntimeException("stub");
	}

	/** The phones in the order of Device Connections: addresses with ";" between them, or null. */
	public String IbtcmGetAutoConnectionPriorityOrder() {
		throw new RuntimeException("stub");
	}

	/** The phones connected now, two at most; null for none. */
	public BluetoothDevice IbtcmGetConnectedDevice1() {
		throw new RuntimeException("stub");
	}

	public BluetoothDevice IbtcmGetConnectedDevice2() {
		throw new RuntimeException("stub");
	}

	/** The phone with hands-free, and the one that plays music over Bluetooth; null for none. */
	public BluetoothDevice IbtcmGetHfpConnectedDevice() {
		throw new RuntimeException("stub");
	}

	public BluetoothDevice IbtcmGetStreamDevice() {
		throw new RuntimeException("stub");
	}

	/** Takes one phone off Bluetooth and connects a paired one once it is gone. False: busy, or not two such phones. */
	public boolean IbtcmChangeBluetoothDevice(String off, String on) {
		throw new RuntimeException("stub");
	}

	/** The factory's full connect of a paired phone (every profile). */
	public boolean IbtcmConnect(String addr) {
		throw new RuntimeException("stub");
	}

	public boolean IbtcmDisconnect(String addr) {
		throw new RuntimeException("stub");
	}

	/** Connects only the handsfree profile of a paired phone. */
	public boolean IbtcmOnlyHfpConnect(String addr) {
		throw new RuntimeException("stub");
	}

	public boolean IbtcmOnlyHfpDisconnect(String addr) {
		throw new RuntimeException("stub");
	}

	/** Connects only the media (A2DP) profile of a paired phone. */
	public boolean IbtcmOnlyA2dpConnect(String addr) {
		throw new RuntimeException("stub");
	}

	public boolean IbtcmOnlyA2dpDisconnect(String addr) {
		throw new RuntimeException("stub");
	}

	/** A projection session began or ended: type 1 is Android Auto; its phone is the one PPManager names. */
	public void IbtcmSetupConnectivityConnectionStatus(int type, boolean on, int reason) {
		throw new RuntimeException("stub");
	}

	/** The factory's drive auto-connection (what it runs at car on). */
	public boolean IbtcmDoDriveAutoConnection() {
		throw new RuntimeException("stub");
	}
}
