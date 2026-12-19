package com.yawl.wireless.daemon;

import android.net.wifi.WifiConfiguration;

import java.io.FileInputStream;
import java.lang.reflect.Method;

/**
 * Keeps the projection hotspot there for a phone to join.
 *
 * - At boot: wifi_ap_on back to 1 (a shutdown, or joining a network, leaves it 0 and the factory
 *   then skips the hotspot at the next start), and the projection hotspot up if nobody started it.
 * - After client Wi-Fi: when joining a network took the projection hotspot down, it comes back once
 *   client Wi-Fi is turned off again. The owner's own hotspot, or one turned off on its own, is
 *   left alone.
 * - After a wake: QuickBoot sends no boot broadcast, so a wake checks again (Core).
 * The states are read when the factory announces a change (Core.event), never on a timer; a change
 * goes through the keeper.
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

	/** The decisions, with no Android in them so the host tests can play sequences through them. */
	static final class Keeper {
		static final int NOTHING = 0, UP = 1, LOST = 2, TAKEN = 3, BRING_BACK = 4;
		int client = -1, ap = -1, mode = -1;
		private long lostAt;
		private boolean displaced;

		int ap(int state, int apMode, long now) {
			boolean wasProjection = mode == MODE_PROJECTION && ap == AP_ENABLED;
			ap = state;
			if (state == AP_ENABLED) {
				mode = apMode;
				lostAt = 0;
				return UP;
			}
			if (wasProjection && (state == AP_DISABLING || state == AP_DISABLED || state == AP_FAILED)) {
				lostAt = now;
				return LOST;
			}
			return NOTHING;
		}

		int client(int state, long now) {
			client = state;
			if ((state == WIFI_ENABLING || state == WIFI_ENABLED) && lostAt > 0 && now - lostAt < DISPLACED_MS) {
				lostAt = 0;
				displaced = true;
				return TAKEN;
			}
			if (state == WIFI_DISABLED && displaced) {
				displaced = false;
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

	Hotspot(Core core) {
		this.core = core;
	}

	/** Once Android is up. */
	void boot() {
		wifi = Sys.iface("wifi", "android.net.wifi.IWifiManager");
		if (wifi == null) {
			Lg.e(TAG, "no Wi-Fi service: this unit may have no Wi-Fi chip");
			return;
		}
		read();
		Object[] r = Sys.run("settings", "get", "global", "wifi_ap_on");
		if (!"1".equals(Sys.text(r).trim())) {
			Sys.run("settings", "put", "global", "wifi_ap_on", "1");
			Lg.step(TAG, "wifi_ap_on was " + Sys.text(r).trim() + ", now 1: the factory brings the hotspot up at start");
		}
		syncName();
		// Most images start it themselves just after boot; their hotspot event cancels this.
		core.later(10000, bootCheck);
	}

	private final Runnable bootCheck = new Runnable() {
		@Override
		public void run() {
			check("boot");
		}
	};

	/** Bring the projection hotspot up if client Wi-Fi is off and no hotspot is up or starting. */
	void check(String why) {
		if (wifi == null) return;
		read();
		if (k.idle()) start(why);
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
				core.firewall.check("hotspot up");
			} else if (what == Keeper.LOST) {
				Lg.step(TAG, "projection hotspot " + (a == AP_FAILED ? "failed" : "down"));
			} else {
				Lg.d(TAG, "hotspot " + was + " -> " + a);
			}
			core.publish();
		}
		int c = call("getWifiEnabledState", k.client);
		if (c != k.client) {
			int what = k.client(c, now());
			Lg.d(TAG, "client Wi-Fi " + c);
			if (what == Keeper.TAKEN) {
				Lg.step(TAG, "client Wi-Fi took the projection hotspot");
			} else if (what == Keeper.BRING_BACK) {
				if (core.pp.on("hotspot.recover")) {
					Lg.step(TAG, "client Wi-Fi off: bringing the projection hotspot back");
					// asked while client Wi-Fi is still stopping, the factory queues it until stopped
					check("client Wi-Fi off");
				} else {
					Lg.i(TAG, "client Wi-Fi off; bringing the hotspot back is turned off");
				}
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
