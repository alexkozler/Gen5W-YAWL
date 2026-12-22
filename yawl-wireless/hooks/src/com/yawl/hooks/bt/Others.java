package com.yawl.hooks.bt;

import android.bluetooth.BluetoothDevice;

import com.broadcom.bt.service.btcmservice.HfDeviceBTCMService;

/**
 * YAWL Wireless in the factory Bluetooth app: the other phones while CarPlay runs. The factory keeps hands-free off
 * every phone then, which is made for an iPhone on the cable: a phone that is connected loses it, one that connects is
 * cut off. Over Wi-Fi only the CarPlay phone itself stays off Bluetooth.
 */
public final class Others {
	/** What our CarPlay hook says with "CarPlay runs" (dipo.DipoHook.reason). */
	private static final int WIRELESS = 1;

	private Others() {}

	/** While CarPlay runs: the phones beside it stay as they are. */
	public static boolean stay(HfDeviceBTCMService s) {
		return s.dL() == WIRELESS;
	}

	/** CarPlay keeps this phone's hands-free off. */
	public static boolean out(HfDeviceBTCMService s, BluetoothDevice phone) {
		return s.dK() && (!stay(s) || phone == null || s.ar(phone.getAddress()));
	}
}
