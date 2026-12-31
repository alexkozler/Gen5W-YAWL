package com.yawl.wireless.daemon;

import android.net.wifi.WifiConfiguration;

import java.io.FileInputStream;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Keeps the projection hotspot there for a phone to join.
 *
 * - At boot: wifi_ap_on back to 1 (a shutdown, or joining a network, leaves it 0 and the factory
 *   then skips the hotspot at the next start), and the projection hotspot up if nobody started it.
 * - Client Wi-Fi left on before a restart: some images bring that back in place of the hotspot. It goes off
 *   once, and the hotspot comes. Wi-Fi the owner turns on later stays.
 * - After client Wi-Fi: once it is turned off. There is one radio, so the factory has no hotspot while client
 *   Wi-Fi is on, and starts none after it.
 * - After the car's Wi-Fi settings: that screen turns any hotspot off each time it comes to the front, and
 *   leaves it off. The hotspot comes back when the screen has closed.
 * - After a wake: QuickBoot sends no boot broadcast, so a wake checks again (Core).
 * A hotspot that goes off in any other way is left alone, and so is one that goes off as the head unit shuts
 * down. The states are read when the factory announces a change (Core.event); a change goes through the
 * keeper. A timer runs only while the hotspot waits to come back (look).
 * - Images that broadcast the owner's hotspot name while telling the phone the projection one: the
 *   projection name and key follow the owner's.
 */
final class Hotspot {
	private static final String TAG = "hotspot";
	static final int WIFI_DISABLED = 1, WIFI_ENABLING = 2, WIFI_ENABLED = 3;
	static final int AP_DISABLING = 10, AP_DISABLED = 11, AP_ENABLING = 12, AP_ENABLED = 13, AP_FAILED = 14;
	static final int MODE_PROJECTION = 2;
	/** Client Wi-Fi coming on this soon after the projection hotspot went down is what took it. */
	private static final long DISPLACED_MS = 30000;
	/** The car's Wi-Fi settings, and the projection app, whose popups can lie over them. */
	private static final String SETTINGS = "com.hkmc.wifisettings/", PROJECTION = "com.daudio.app.phoneprojection/";
	/** How often to look whether that screen is still there, and how many looks in a row must miss it. */
	private static final long LOOK_MS = 2000;
	private static final int GONE = 2;

	/** The decisions, with no Android in them so the host tests can play sequences through them. */
	static final class Keeper {
		static final int NOTHING = 0, UP = 1, LOST = 2, OWNERS_OFF = 3, TAKEN = 4, BRING_BACK = 5, LEFT_ON = 6;
		int client = -1, ap = -1, mode = -1;
		private long lostAt;
		private boolean clientWasOn;
		private boolean left; // client Wi-Fi was on before the restart, and neither that nor a hotspot has come up yet

		/** The head unit has just started, and client Wi-Fi was left on before. True: it is on again already. */
		boolean leftOn() {
			boolean on = client == WIFI_ENABLING || client == WIFI_ENABLED;
			left = !on && ap != AP_ENABLED;
			return on && ap != AP_ENABLED;
		}

		int ap(int state, int apMode, long now) {
			boolean wasUp = ap == AP_ENABLED;
			ap = state;
			if (state == AP_ENABLED) {
				left = false;
				mode = apMode;
				lostAt = 0;
				return UP;
			}
			if (wasUp && (state == AP_DISABLING || state == AP_DISABLED || state == AP_FAILED)) {
				if (mode != MODE_PROJECTION) return OWNERS_OFF;
				lostAt = now;
				return LOST;
			}
			return NOTHING;
		}

		int client(int state, long now) {
			client = state;
			if (state == WIFI_ENABLING || state == WIFI_ENABLED) {
				clientWasOn = true;
				boolean took = lostAt > 0 && now - lostAt < DISPLACED_MS, again = left;
				lostAt = 0;
				left = false;
				return again ? LEFT_ON : took ? TAKEN : NOTHING;
			}
			if (state == WIFI_DISABLED && clientWasOn) {
				clientWasOn = false;
				return BRING_BACK;
			}
			return NOTHING;
		}

		/** No hotspot up or starting, and client Wi-Fi off: room for the projection hotspot. */
		boolean idle() {
			return client == WIFI_DISABLED && (ap == AP_DISABLED || ap == AP_FAILED);
		}
	}

	private final Core core;
	private final Keeper k = new Keeper();
	private Object wifi;
	private Boolean split;
	private boolean cleared; // client Wi-Fi left on before the restart is on its way off
	private String back; // the hotspot waits to come back: why
	private int gone; // looks in a row that did not find the Wi-Fi settings

	Hotspot(Core core) {
		this.core = core;
	}

	/** Once Android is up. started: the head unit has just started, not only this service. */
	void boot(boolean started) {
		wifi = Sys.iface("wifi", "android.net.wifi.IWifiManager");
		if (wifi == null) {
			Lg.e(TAG, "no Wi-Fi service: this unit may have no Wi-Fi chip");
			return;
		}
		read();
		// what the factory goes by when it starts either; both in one look, as each takes a second or two at a start
		String rows = Sys.text(Sys.run("content", "query", "--uri", "content://settings/global", "--projection", "name:value",
				"--where", "name in ('wifi_on','wifi_ap_on')"));
		if (started && core.pp.on("hotspot.recover") && setting(rows, "wifi_on").equals("1") && k.leftOn()) clientOff();
		String on = setting(rows, "wifi_ap_on");
		if (!on.equals("1")) {
			Sys.run("settings", "put", "global", "wifi_ap_on", "1");
			Lg.step(TAG, "wifi_ap_on was " + on + ", now 1: the factory brings the hotspot up at start");
		}
		syncName();
		// Most images start it themselves just after boot; their hotspot event cancels this.
		core.later(10000, bootCheck);
	}

	/** One value out of Android's answer, "Row: 0 name=wifi_on, value=1" a line; "" when it is not there. */
	static String setting(String rows, String name) {
		String key = " name=" + name + ", value=";
		for (String s : rows.split("\n")) if (s.contains(key)) return s.substring(s.indexOf(key) + key.length()).trim();
		return "";
	}

	private final Runnable bootCheck = new Runnable() {
		@Override
		public void run() {
			check("boot");
		}
	};

	/**
	 * The hotspot comes back in a moment: the owner's own may be on its way (then there is room for none), and
	 * while the Wi-Fi settings are in front they would only turn it off again.
	 */
	private void bringBack(String why) {
		if (!core.pp.on("hotspot.recover")) {
			Lg.i(TAG, why + "; bringing the hotspot back is turned off");
			return;
		}
		back = why;
		gone = 0;
		core.cancel(look);
		core.later(LOOK_MS, look);
	}

	private final Runnable look = new Runnable() {
		@Override
		public void run() {
			gone = settings(Sys.front(4)) ? 0 : gone + 1;
			if (gone < GONE) core.later(LOOK_MS, this);
			else check(back);
		}
	};

	/** Whether the car's Wi-Fi settings are in front, by the top screens ("package/class"), the first one on top. */
	static boolean settings(List<String> top) {
		for (String s : top) {
			if (s.startsWith(SETTINGS)) return true;
			if (!s.startsWith(PROJECTION) || !s.contains(".popup.")) return false;
		}
		return false;
	}

	/** Bring the projection hotspot up if client Wi-Fi is off and no hotspot is up or starting. */
	void check(String why) {
		if (wifi == null) return;
		read();
		if (Sys.prop("sys.shutdown.requested").length() > 0) Lg.d(TAG, "check (" + why + "): the head unit is shutting down");
		else if (k.idle()) start(why);
		else Lg.d(TAG, "check (" + why + "): client " + k.client + ", hotspot " + k.ap + " mode " + k.mode);
	}

	/** Reads the hotspot and client Wi-Fi states; a change goes through the keeper, hotspot first. */
	void read() {
		if (wifi == null) return;
		int a = call("getWifiApEnabledState", k.ap);
		if (a == AP_ENABLING || a == AP_ENABLED) core.cancel(bootCheck);
		if (a != k.ap) {
			int was = k.ap;
			int what = k.ap(a, a == AP_ENABLED ? readMode() : k.mode, now());
			if (what == Keeper.UP) {
				Lg.step(TAG, k.mode == MODE_PROJECTION ? "projection hotspot up" : "owner's hotspot up (mode " + k.mode + ")");
				syncName();
				core.letPhonesIn("hotspot up");
			} else if (what == Keeper.LOST || what == Keeper.OWNERS_OFF) {
				Lg.step(TAG, (what == Keeper.LOST ? "projection hotspot " : "owner's hotspot ") + (a == AP_FAILED ? "failed" : "down"));
				if (settings(Sys.front(4))) bringBack("the Wi-Fi settings turned it off and have closed");
			} else {
				Lg.d(TAG, "hotspot " + was + " -> " + a);
			}
			core.link.hotspot(a == AP_ENABLED && (k.mode == MODE_PROJECTION || k.mode < 0)); // < 0: an image that does not tell
			core.publish();
		}
		int c = call("getWifiEnabledState", k.client);
		if (c != k.client) {
			int what = k.client(c, now());
			Lg.d(TAG, "client Wi-Fi " + c);
			if (what == Keeper.LEFT_ON) {
				clientOff();
			} else if (what == Keeper.TAKEN) {
				Lg.step(TAG, "client Wi-Fi took the projection hotspot");
			} else if (what == Keeper.BRING_BACK) {
				if (cleared) check("Wi-Fi is off");
				else bringBack("client Wi-Fi off");
				cleared = false;
			}
			core.publish();
		}
	}

	String state() {
		if (wifi == null) return "no Wi-Fi";
		switch (k.ap) {
		case AP_ENABLED: return k.mode == MODE_PROJECTION ? "projection" : "owner";
		case AP_ENABLING: return "starting";
		case AP_FAILED: return "failed";
		case AP_DISABLING: case AP_DISABLED: return "off";
		default: return "unknown";
		}
	}

	boolean clientOn() {
		return k.client == WIFI_ENABLING || k.client == WIFI_ENABLED;
	}

	/** The network the phone is told to join (what it sees on the air on split images too). */
	String network() {
		WifiConfiguration c = config();
		if (c == null) return "";
		String s = str(c, "ConnectivitySSID");
		return s != null && s.length() > 0 ? unquote(s) : unquote(c.SSID);
	}

	private void start(String why) {
		WifiConfiguration c = config();
		Method m = method("setWifiApEnabledForConnectivity", WifiConfiguration.class, boolean.class);
		if (m == null) {
			Lg.w(TAG, "this image has no projection hotspot call; not starting one (" + why + ")");
			return;
		}
		try {
			m.invoke(wifi, c, true);
			Lg.step(TAG, "starting the projection hotspot (" + why + ")");
		} catch (Exception e) {
			Lg.e(TAG, "start hotspot: " + e.getCause());
		}
	}

	/** Client Wi-Fi that was left on before the restart makes room; its "off" is the hotspot's turn. */
	private void clientOff() {
		Method m = method("setWifiEnabled", boolean.class);
		try {
			cleared = m != null && (Boolean) m.invoke(wifi, false);
		} catch (Exception e) {
			Lg.e(TAG, "Wi-Fi off: " + e.getCause());
		}
		Lg.step(TAG, "Wi-Fi was left on before the restart: " + (cleared ? "turned off, for the hotspot" : "it could not be turned off"));
	}

	private int readMode() {
		return call("getWifiApMode", -1);
	}

	/**
	 * Some images bring the hotspot up with the owner's name and key while CarPlay and Android Auto
	 * tell the phone the projection ones, so the phone never joins. There, the projection network is
	 * made the same as the owner's (only for a WPA2 network with a key a phone accepts).
	 */
	private void syncName() {
		if (!split()) return;
		WifiConfiguration c = config();
		if (c == null || c.SSID == null || c.preSharedKey == null || c.preSharedKey.length() < 8) return;
		if (!wpa2(c)) return;
		if (c.SSID.equals(str(c, "ConnectivitySSID")) && c.preSharedKey.equals(str(c, "ConnectivityPSK"))) return;
		try {
			WifiConfiguration.class.getField("ConnectivitySSID").set(c, c.SSID);
			WifiConfiguration.class.getField("ConnectivityPSK").set(c, c.preSharedKey);
			method("setWifiApConfiguration", WifiConfiguration.class).invoke(wifi, c);
			Lg.step(TAG, "projection network set to the hotspot's own name (this image broadcasts that one)");
		} catch (Exception e) {
			Lg.w(TAG, "name sync: " + e);
		}
	}

	/** Whether the hotspot code knows the projection network at all; read once from the image. */
	private boolean split() {
		if (split == null) {
			// read from the image; one without it is left alone
			String odex = "/system/framework/services.odex";
			split = new java.io.File(odex).isFile() && !contains(odex, "ConnectivitySSID");
			Lg.i(TAG, split ? "this image broadcasts the owner's hotspot name" : "hotspot name: nothing to sync on this image");
		}
		return split;
	}

	private WifiConfiguration config() {
		Method m = method("getWifiApConfiguration");
		try {
			return m == null ? null : (WifiConfiguration) m.invoke(wifi);
		} catch (Exception e) {
			return null;
		}
	}

	private int call(String name, int fallback) {
		Method m = method(name);
		try {
			return m == null ? fallback : (Integer) m.invoke(wifi);
		} catch (Exception e) {
			return fallback;
		}
	}

	private Method method(String name, Class<?>... types) {
		try {
			return wifi.getClass().getMethod(name, types);
		} catch (Exception e) {
			return null;
		}
	}

	private static String str(WifiConfiguration c, String field) {
		try {
			return (String) WifiConfiguration.class.getField(field).get(c);
		} catch (Exception e) {
			return null;
		}
	}

	/** Key management WPA2_PSK (bit 4 on these images). */
	private static boolean wpa2(WifiConfiguration c) {
		try {
			return ((java.util.BitSet) WifiConfiguration.class.getField("allowedKeyMgmt").get(c)).get(4);
		} catch (Exception e) {
			return false;
		}
	}

	private static String unquote(String s) {
		if (s == null) return "";
		return s.length() > 1 && s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s;
	}

	private static boolean contains(String path, String text) {
		byte[] want = text.getBytes();
		byte[] buf = new byte[65536 + want.length];
		try {
			FileInputStream in = new FileInputStream(path);
			try {
				int keep = 0;
				for (int n; (n = in.read(buf, keep, 65536)) > 0;) {
					int end = keep + n;
					outer:
					for (int i = 0; i + want.length <= end; i++) {
						for (int j = 0; j < want.length; j++) if (buf[i + j] != want[j]) continue outer;
						return true;
					}
					keep = Math.min(want.length - 1, end);
					System.arraycopy(buf, end - keep, buf, 0, keep);
				}
			} finally {
				in.close();
			}
		} catch (Exception e) {
			Lg.w(TAG, path + ": " + e);
		}
		return false;
	}

	private static long now() {
		return android.os.SystemClock.elapsedRealtime();
	}
}
