package com.yawl.hooks.iap2;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.ParcelUuid;
import android.os.Parcelable;

import com.yawl.hooks.Yawl;

/**
 * The car's own announcements (Bluetooth, hotspot, power, the projection app asking for a phone),
 * passed to the daemon, which cannot hear broadcasts itself: Android 4.4 gives them to app processes
 * only. Heard here because the iAP2 server starts with Android at every boot and is started again if
 * it ends; our own app is only a screen and may be closed at any time. One short line each. Wi-Fi and
 * wake lines only make the daemon look again; "bt.*" and "proj.spp" are its record of the phones' links.
 */
final class News extends BroadcastReceiver {
	private static final String ACL_UP = "android.bluetooth.device.action.ACL_CONNECTED";
	private static final String ACL_DOWN = "android.bluetooth.device.action.ACL_DISCONNECTED";
	/** Bluetooth has read a phone's service list. */
	private static final String SERVICES = "android.bluetooth.device.action.UUID";
	private static final String HF = "com.broadcom.bt.hfdevice.profile.action.CONNECTION_STATE_CHANGED";
	private static final String MEDIA = "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED";
	/** Bluetooth's connection manager can call a phone. */
	private static final String READY = "com.broadcom.bt.hfdevice.hfbtcm.action.BTCM_INIT_COMPLETED";
	private static final String ACC = "com.hkmc.intent.action.ACTION_ACC_STATUS_CHANGED";
	private static final String WIFI = "android.net.wifi.WIFI_STATE_CHANGED";
	private static final String AP = "android.net.wifi.WIFI_AP_STATE_CHANGED";
	private static final String STATION = "android.net.wifi.WIFI_AP_STATION_CONNECTED_CHANGED_ACTION";
	private static final String POWER_ON = "com.hkmc.intent.action.SYSTEM_POWERON";
	private static final String SCREEN_ON = "com.mobis.intent.action.SCREEN_ON";
	/** The factory projection app is about to ask Bluetooth for a phone's projection channel. */
	private static final String SPP_ASKED = "com.daudio.app.PhoneProjection.wireless.REQUEST_CONNECT_SPP";
	static final String[] ALL = {ACL_UP, ACL_DOWN, SERVICES, HF, MEDIA, READY, ACC, WIFI, AP, STATION, POWER_ON, SCREEN_ON, SPP_ASKED};

	/** The phone whose service list was asked for on this connection. */
	private String asked;

	private News() {}

	/** On the thread that writes to the daemon: a phone's service list is a call into Bluetooth. */
	static void start(Context c) {
		IntentFilter f = new IntentFilter();
		for (String a : ALL) f.addAction(a);
		c.registerReceiver(new News(), f, null, Yawl.bus());
		Yawl.step("iap2", "listening for the phones, the hotspot and the car's power");
	}

	@Override
	public void onReceive(Context c, Intent i) {
		// what is already so when the server starts: the daemon reads that itself
		if (isInitialStickyBroadcast()) return;
		try {
			String line = line(i);
			if (line == null) return;
			int sp = line.indexOf(' ');
			if (sp < 0) Yawl.ev(line, "");
			else Yawl.ev(line.substring(0, sp), line.substring(sp + 1));
		} catch (Throwable t) {
			Yawl.warn("iap2", "announcement not passed on: " + i.getAction(), t);
		}
	}

	private String line(Intent i) {
		String a = i.getAction();
		if (WIFI.equals(a)) return "wifi";
		if (AP.equals(a)) return "ap";
		if (STATION.equals(a)) return "station " + i.getIntExtra("station_num", -1);
		if (POWER_ON.equals(a) || SCREEN_ON.equals(a)) return "wake";
		if (READY.equals(a)) return "bt.ready";
		if (ACC.equals(a)) return "bt.power " + power(i.getIntExtra("android.ibox.mode.EXTRA_ACC_STATUS", -1));
		if (SPP_ASKED.equals(a)) return spp(i.getStringExtra("deviceAddress"), i.getIntExtra("ppType", 0));
		Parcelable p = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
		if (!(p instanceof BluetoothDevice)) return null;
		BluetoothDevice d = (BluetoothDevice) p;
		String addr = d.getAddress(), cp = carPlay(d);
		int state = i.getIntExtra("android.bluetooth.profile.extra.STATE", -1);
		if (ACL_UP.equals(a)) asked = null;
		if (state == 2 && cp.equals("?") && !addr.equals(asked)) {
			// a profile is up and the list is still not there (the first connection after a restart): ask
			// the phone once. SERVICES follows.
			asked = addr;
			try {
				Yawl.log("iap2", "asking " + addr + " what it offers: " + d.fetchUuidsWithSdp());
			} catch (RuntimeException e) {
				Yawl.warn("iap2", "cannot ask " + addr + " what it offers", e);
			}
		}
		return bluetooth(a, addr, state, i.getIntExtra("android.bluetooth.profile.extra.PREVIOUS_STATE", -1), cp);
	}

	static String bluetooth(String a, String addr, int state, int prev, String cp) {
		String end = " cp=" + cp;
		if (ACL_UP.equals(a)) return "bt.acl-up " + addr + end;
		if (SERVICES.equals(a)) return cp.equals("?") ? null : "bt.services " + addr + end; // "?": the phone did not say
		if (ACL_DOWN.equals(a)) return "bt.acl-down " + addr + end;
		return (HF.equals(a) ? "bt.hf " : "bt.media ") + addr + " " + state + " prev=" + prev + end;
	}

	static String spp(String addr, int type) {
		if (addr == null || addr.length() == 0) return null;
		return "proj.spp addr=" + addr + " type=" + (type == 1 ? "cp" : type == 2 ? "aa" : "type" + type);
	}

	/** "1", "0", or "?" while Bluetooth has no service list for the phone: the first connection after a restart. */
	private static String carPlay(BluetoothDevice d) {
		ParcelUuid[] u = d.getUuids();
		if (u == null || u.length == 0) return "?";
		for (ParcelUuid x : u) if (Iap2.CARPLAY.equals(x.getUuid())) return "1";
		return "0";
	}

	/** The car's power codes, as the factory's power listeners get them. */
	static String power(int code) {
		switch (code) {
		case 0:
			return "acc-on";
		case 1:
			return "logic-on";
		case 2:
			return "adm";
		case 5:
			return "ready";
		case 6:
			return "delay";
		case 255:
			return "off";
		default:
			return Integer.toString(code);
		}
	}
}
