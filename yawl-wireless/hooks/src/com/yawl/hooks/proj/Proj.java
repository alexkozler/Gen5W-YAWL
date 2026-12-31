package com.yawl.hooks.proj;

import android.app.ActivityThread;
import android.app.Application;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.os.ParcelUuid;
import android.phoneprojection.PPManager;
import android.phoneprojection.WLDeviceInfo;
import android.widget.Toast;

import com.broadcom.bt.hfdevice.hfbtcm.HfDeviceBTCMManager;
import com.daudio.app.phoneprojection.d;
import com.daudio.app.phoneprojection.wireless.a.f;
import com.daudio.app.phoneprojection.wireless.service.WirelessPhoneProjectionService;
import com.yawl.hooks.Yawl;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * YAWL Wireless in the factory projection app: each method here is called from one place in it. Decisions that
 * need more than this app (auto-start holds, which phone wins) are the daemon's: this class reports what
 * happened and carries out commands. Every method catches everything and then leaves the factory code to go on
 * as stock.
 */
public final class Proj {
	private static final String SRC = "proj";
	private static final String ANY = "*";
	private static final int ANDROID_AUTO = 1;
	/** The same as a kind of projection, and the way over the cable. */
	private static final int ANDROID_AUTO_PP = 2, USB = 0;
	private static final ParcelUuid CARPLAY = ParcelUuid.fromString("00000000-deca-fade-deca-deafdecacafe");

	private static volatile WirelessPhoneProjectionService svc;
	/** Bluetooth profile commands run here: the connection manager's calls can take a while. */
	private static Handler bt;
	/** Phones whose wireless auto-start the daemon holds back ("*" = every phone). */
	private static final Set<String> holds = new HashSet<String>();
	/** The phone our own "swap?" question is about, until it is answered. */
	private static volatile String askAddr;
	private static volatile String askSerial;
	private static volatile boolean asking;

	private Proj() {}

	/** The app is up: take the daemon's commands. */
	public static void start(WirelessPhoneProjectionService s) {
		try {
			svc = s;
			HandlerThread t = new HandlerThread("yawl-bt-cmd");
			t.start();
			bt = new Handler(t.getLooper());
			Yawl.listen(s, new Yawl.Cmd() {
				@Override
				public void on(String what, Intent i) {
					command(what, i);
				}
			});
			Yawl.ev("proj.up", "");
			Yawl.step(SRC, "projection service up");
		} catch (Throwable t) {
			Yawl.warn(SRC, "start", t);
		}
	}

	/** Projection key released: with a session up, bring that session to the front instead of the phone list. */
	public static boolean key(Context c) {
		try {
			boolean cp = d.dQ();
			if (!cp && !d.dT()) return false;
			Intent i = new Intent(cp ? "com.hkmc.intent.action.DIPO_CUSTOM_SHORTCUT" : "com.hkmc.intent.action.GPM_CUSTOM_SHORTCUT");
			i.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
			c.sendBroadcast(i);
			Yawl.step(SRC, "projection key: " + (cp ? "CarPlay" : "Android Auto") + " to the front");
			return true;
		} catch (Throwable t) {
			Yawl.warn(SRC, "key", t);
			return false;
		}
	}

	/** Profile switched: report it; true keeps the phone list while a session is up. */
	public static boolean profile(int user, boolean flag) {
		try {
			boolean live = d.dV();
			Yawl.ev("proj.profile", "user=" + user + " live=" + (live ? 1 : 0));
			Yawl.step(SRC, live ? "profile switch with a session up: its phone stays known" : "profile switch");
			return live;
		} catch (Throwable t) {
			Yawl.warn(SRC, "profile", t);
			return false;
		}
	}

	/** The profile manager was asked for before the app set it up: set it up now. */
	public static void profiles() {
		try {
			Application a = ActivityThread.currentApplication();
			if (a == null) return;
			d.h(a);
			Yawl.log(SRC, "profile manager set up late");
		} catch (Throwable t) {
			Yawl.warn(SRC, "profiles", t);
		}
	}

	/** The "disconnect one, connect the other?" popup text with both phone names in it. */
	public static String names(String text, String connected, String connection) {
		try {
			return Text.names(text, connected, connection);
		} catch (Throwable t) {
			Yawl.warn(SRC, "names", t);
			return text;
		}
	}

	/** A projection session changed state (status 2 connecting, 3 connected, 0 or 4 ended). */
	public static void status(WLDeviceInfo w, int status) {
		try {
			if (w == null) return;
			int type = w.getWLDType();
			int via = w.getWLTransferType();
			Yawl.ev("proj.status", "addr=" + Text.word(w.getWLDevBtAddr()) + " type=" + Text.kind(type) + " via=" + Text.via(via)
					+ " serial=" + Text.word(w.getWLDevSerialNum()) + " status=" + status + " name=" + Text.word(w.getWLDevName()));
			String what = status == 2 ? "connecting" : status == 3 ? "connected" : status == 0 || status == 4 ? "ended" : null;
			if (what != null) Yawl.step(SRC, name(type) + " " + what + " over " + Text.via(via));
		} catch (Throwable t) {
			Yawl.warn(SRC, "status", t);
		}
	}

	/**
	 * A phone is ready for wireless Android Auto and the car's hotspot is not up: the factory leaves it at that, for good. The
	 * daemon starts it with the hotspot, unless the car's own settings for Android Auto or for this phone say no.
	 */
	public static void early(WLDeviceInfo w) {
		try {
			if (!w.getWLDOnOff() || !w.getWLDAutoConnection() || !d.ak(-1)) return;
			Yawl.ev("proj.early", "addr=" + Text.word(w.getWLDevBtAddr()));
			Yawl.step(SRC, name(w.getWLDType()) + ": the phone is ready before the hotspot");
		} catch (Throwable t) {
			Yawl.warn(SRC, "early", t);
		}
	}

	/** The user ended a session on the head unit. */
	public static void userEnded(WLDeviceInfo w) {
		try {
			if (w == null) return;
			Yawl.ev("proj.user-ended", "addr=" + Text.word(w.getWLDevBtAddr()) + " type=" + Text.kind(w.getWLDType()) + " via=" + Text.via(w.getWLTransferType()));
			Yawl.step(SRC, name(w.getWLDType()) + " ended by the user");
		} catch (Throwable t) {
			Yawl.warn(SRC, "user ended", t);
		}
	}

	/** A Bluetooth link changed (state 0 down, 2 up; profiles: handsfree, media). */
	public static void bt(BluetoothDevice dev, int state, boolean[] profiles) {
		try {
			if (dev == null) return;
			boolean hf = profiles != null && profiles.length > 0 && profiles[0];
			boolean media = profiles != null && profiles.length > 1 && profiles[1];
			Yawl.ev("proj.bt", "addr=" + Text.word(dev.getAddress()) + " state=" + state + " hf=" + (hf ? 1 : 0) + " media=" + (media ? 1 : 0));
		} catch (Throwable t) {
			Yawl.warn(SRC, "bt", t);
		}
	}

	/** A phone picked in Device Connections while a session runs: the factory ignores it. */
	public static void button(String addr, String serial) {
		try {
			picked(addr, serial, "");
		} catch (Throwable t) {
			Yawl.warn(SRC, "button", t);
		}
	}

	private static void picked(String addr, String serial, String more) {
		Yawl.ev("proj.button", "addr=" + Text.word(addr) + " serial=" + Text.word(serial) + " cp=" + (d.dQ() ? 1 : 0) + " aa=" + (d.dT() ? 1 : 0) + more);
		Yawl.step(SRC, addr + " picked in Device Connections");
	}

	/**
	 * What the car knows of a phone for projection; Device Connections shows its icon by it. The factory's list has
	 * no iPhones (null): one that is paired and offers CarPlay gets its icon from here.
	 */
	public static WLDeviceInfo known(WLDeviceInfo w, String addr, int user) {
		try {
			if (w == null && offersCarPlay(addr)) return new WLDeviceInfo(addr, btName(addr, "iPhone"), "", "", user, 1, 1, true, true, true);
		} catch (Throwable t) {
			Yawl.warn(SRC, "known", t);
		}
		return w;
	}

	/** A phone's projection icon was tapped: true for an iPhone, which the daemon starts, whatever runs now. */
	public static boolean tap(String addr) {
		try {
			if (!offersCarPlay(addr)) return false;
			picked(addr, null, " type=cp");
			return true;
		} catch (Throwable t) {
			Yawl.warn(SRC, "tap", t);
			return false;
		}
	}

	/** Paired, and Bluetooth lists the CarPlay service among what the phone offers. */
	private static boolean offersCarPlay(String addr) {
		if (!BluetoothAdapter.checkBluetoothAddress(addr)) return false;
		BluetoothDevice dev = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(addr);
		ParcelUuid[] u = dev.getBondState() == BluetoothDevice.BOND_BONDED ? dev.getUuids() : null;
		return u != null && Arrays.asList(u).contains(CARPLAY);
	}

	/**
	 * A wireless session is about to start. A request from the Bluetooth side is the user's own
	 * and always goes; an automatic start waits while the daemon holds that phone. True = skip it.
	 */
	public static boolean held(String addr, int type, boolean fromBt) {
		try {
			if (fromBt) {
				Yawl.ev("proj.request", "addr=" + Text.word(addr) + " type=" + Text.kind(type));
				return false;
			}
			boolean h;
			synchronized (holds) {
				h = holds.contains(ANY) || (addr != null && holds.contains(addr.toUpperCase(Locale.US)));
			}
			if (!h) return false;
			Yawl.ev("proj.held", "addr=" + Text.word(addr) + " type=" + Text.kind(type));
			Yawl.step(SRC, name(type) + " auto-start held for " + addr);
			return true;
		} catch (Throwable t) {
			Yawl.warn(SRC, "held", t);
			return false;
		}
	}

	/** The answer to a "disconnect one, connect the other?" popup. True when it answers our question. */
	public static boolean answer(Intent i) {
		try {
			if (!asking) return false;
			String addr = i.getStringExtra("deviceAddress");
			String serial = i.getStringExtra("deviceSerial");
			if (!Text.same(addr, askAddr) || !Text.same(serial, askSerial)) return false;
			asking = false;
			boolean yes = i.getBooleanExtra("done", false);
			Yawl.ev("proj.answer", (yes ? "yes" : "no") + " addr=" + Text.word(addr) + " serial=" + Text.word(serial));
			Yawl.step(SRC, yes ? "wired CarPlay chosen over Android Auto" : "Android Auto kept");
			return true;
		} catch (Throwable t) {
			Yawl.warn(SRC, "answer", t);
			return false;
		}
	}

	/** The app is ending a session itself (button, switch to another phone). */
	public static void disconnect(int type, String addr, String serial, int via) {
		try {
			Yawl.ev("proj.disconnect", "addr=" + Text.word(addr) + " type=" + Text.kind(type) + " via=" + Text.via(via));
		} catch (Throwable t) {
			Yawl.warn(SRC, "disconnect", t);
		}
	}

	/** The daemon's commands; main thread. */
	static void command(String what, Intent i) {
		try {
			WirelessPhoneProjectionService s = svc;
			if (s == null) return;
			String addr = i.getStringExtra("addr");
			String serial = i.getStringExtra("serial");
			if ("connect".equals(what)) {
				connect(s, addr, serial);
			} else if ("cable".equals(what)) {
				// the car's own request for a session over USB; one over Wi-Fi that still ends is waited for
				PPManager m = (PPManager) s.getSystemService("phoneprojection");
				if (m != null) m.connectPP(ANDROID_AUTO_PP, addr, serial, USB);
				Yawl.step(SRC, "Android Auto over the cable asked for " + addr);
			} else if ("hold".equals(what)) {
				hold(addr, "1".equals(i.getStringExtra("on")));
			} else if (Text.profileCommand(what)) {
				profile(s, what, addr, i.getStringExtra("gave-way"));
			} else if ("not-reached".equals(what)) {
				Toast.makeText(s, Text.notReached(i.getStringExtra("why"), btName(addr, "iPhone")), Toast.LENGTH_LONG).show();
			} else if ("ask".equals(what)) {
				askAddr = addr;
				askSerial = serial;
				asking = true;
				// on USB, so the factory popup "disconnect [AA phone] and connect [iPhone] for Apple CarPlay?"
				f.a(s, addr, serial, 1, 0, btName(i.getStringExtra("aa"), "Android Auto"), btName(addr, "iPhone"));
				Yawl.step(SRC, "asked: Android Auto or wired CarPlay");
			} else if ("forget".equals(what)) {
				// what the factory does at a profile switch, held back while a session was up
				s.dp();
				Yawl.step(SRC, "phone list of the old profile cleared");
			} else if ("end".equals(what)) {
				int type = number(i.getStringExtra("type"));
				int via = number(i.getStringExtra("via"));
				PPManager m = (PPManager) s.getSystemService("phoneprojection");
				if (m == null || type <= 0) return;
				m.disconnectPP(type, addr, serial, via);
				Yawl.step(SRC, "ending " + name(type) + " for " + addr);
			}
		} catch (Throwable t) {
			Yawl.warn(SRC, "command " + what, t);
		}
	}

	/** The phone's name as Bluetooth knows it, for the screen. */
	private static String btName(String addr, String other) {
		try {
			String n = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(addr).getName();
			return n == null || n.length() == 0 ? other : n;
		} catch (Throwable t) {
			return other; // no address, as for a phone only ever seen on the cable
		}
	}

	/**
	 * A Bluetooth profile command through the car's connection manager. It is fetched on the main thread, as the
	 * app does; the call itself goes on our own thread, as it can take a while, and the answer goes back to the
	 * daemon as bt.cmd.
	 */
	private static void profile(WirelessPhoneProjectionService s, final String what, final String addr, final String gaveWay) {
		if (!"bt-auto".equals(what) && (addr == null || addr.length() == 0)) return;
		final HfDeviceBTCMManager m = HfDeviceBTCMManager.setInstance(s);
		bt.post(new Runnable() {
			@Override
			public void run() {
				boolean ok = false;
				try {
					ok = m != null && call(m, what, addr, gaveWay);
				} catch (Throwable t) {
					Yawl.warn(SRC, "Bluetooth " + what, t);
				}
				Yawl.step(SRC, "Bluetooth " + what + (addr == null ? "" : " " + addr) + (ok ? "" : ": refused"));
				Yawl.ev("bt.cmd", what + (addr == null ? "" : " " + addr) + " ok=" + (ok ? 1 : 0));
			}
		});
	}

	private static boolean call(HfDeviceBTCMManager m, String what, String addr, String gaveWay) {
		if ("bt-connect".equals(what)) return m.IbtcmConnect(addr);
		if ("bt-pick".equals(what)) return pick(m, addr, gaveWay);
		if ("bt-disconnect".equals(what)) return m.IbtcmDisconnect(addr);
		if ("hf".equals(what)) return m.IbtcmOnlyHfpConnect(addr);
		if ("hf-off".equals(what)) return m.IbtcmOnlyHfpDisconnect(addr);
		if ("media".equals(what)) return m.IbtcmOnlyA2dpConnect(addr);
		if ("media-off".equals(what)) return m.IbtcmOnlyA2dpDisconnect(addr);
		if ("bt-aa".equals(what)) return runsAndroidAuto(m, addr);
		return "bt-auto".equals(what) && m.IbtcmDoDriveAutoConnection();
	}

	/**
	 * Connects the phone that was picked. The car keeps two on Bluetooth and refuses a third: then one of them goes, and
	 * the car itself calls the picked phone once it is gone.
	 */
	private static boolean pick(HfDeviceBTCMManager m, String addr, String gaveWay) {
		String one = address(m.IbtcmGetConnectedDevice1()), two = address(m.IbtcmGetConnectedDevice2());
		if (one == null || two == null) return m.IbtcmConnect(addr);
		String off = Text.goes(one, two, address(m.IbtcmGetHfpConnectedDevice()), gaveWay, address(m.IbtcmGetStreamDevice()));
		Yawl.step(SRC, "two phones are on Bluetooth: " + off + " goes for " + addr);
		return m.IbtcmChangeBluetoothDevice(off, addr);
	}

	private static String address(BluetoothDevice d) {
		return d == null ? null : d.getAddress();
	}

	/**
	 * Tells the car's Bluetooth which phone runs Android Auto, as the Android Auto app does once the phone asks to
	 * pair: the car then takes that phone's music off Bluetooth. The address first, as the car looks it up.
	 */
	private static boolean runsAndroidAuto(HfDeviceBTCMManager m, String addr) {
		WirelessPhoneProjectionService s = svc;
		PPManager pp = s == null ? null : (PPManager) s.getSystemService("phoneprojection");
		if (pp == null) return false;
		pp.setAAConnectedBTAddress(addr);
		m.IbtcmSetupConnectivityConnectionStatus(ANDROID_AUTO, true, 0);
		return true;
	}

	/** The same request the Bluetooth side makes when a phone asks for projection. */
	private static void connect(WirelessPhoneProjectionService s, String addr, String serial) {
		boolean noAddr = addr == null || addr.length() == 0;
		boolean noSerial = serial == null || serial.length() == 0;
		if (noAddr && noSerial) return;
		s.c(addr, serial);
		Message m = new Message();
		m.what = 0;
		m.obj = noSerial ? addr : (noAddr ? "" : addr) + " " + serial;
		s.a(m, 0L);
		Yawl.step(SRC, "connect asked for " + addr);
	}

	private static void hold(String addr, boolean on) {
		if (addr == null || addr.length() == 0) return;
		String key = ANY.equals(addr) ? ANY : addr.toUpperCase(Locale.US);
		synchronized (holds) {
			if (on) holds.add(key);
			else if (ANY.equals(key)) holds.clear();
			else holds.remove(key);
		}
		Yawl.log(SRC, (on ? "hold " : "release ") + addr);
	}

	private static int number(String s) {
		try {
			return s == null ? -1 : Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static String name(int type) {
		return type == 1 ? "CarPlay" : type == 2 ? "Android Auto" : "projection";
	}
}
