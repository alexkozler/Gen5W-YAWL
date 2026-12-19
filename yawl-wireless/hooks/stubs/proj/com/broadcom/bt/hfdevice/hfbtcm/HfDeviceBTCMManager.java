package com.broadcom.bt.hfdevice.hfbtcm;

import android.content.Context;

/** Compile-only stand-in: the car's Bluetooth connection manager client (one per process). */
public final class HfDeviceBTCMManager {
	/** The process's instance, made and bound on first use. */
	public static HfDeviceBTCMManager setInstance(Context c) {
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

	/** The factory's drive auto-connection (what it runs at car on). */
	public boolean IbtcmDoDriveAutoConnection() {
		throw new RuntimeException("stub");
	}
}
