package com.yawl.hooks.gpm;

import android.content.Context;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Handler;

import com.google.android.projection.protocol.SensorSource;
import com.google.android.projection.service.GalReceiverService;
import com.google.android.projection.sink.d.d;
import com.hkmc.usm.USMManager;
import com.yawl.hooks.Cluster;
import com.yawl.hooks.Yawl;

/**
 * YAWL Wireless in the factory Android Auto app: each method here is called from one place
 * in it. Every method catches everything and then leaves the factory code to go on as
 * stock.
 */
public final class Gpm {
	private static final String SRC = "gpm";
	/** YAWL EV's hook class in this app, if that package is installed. */
	private static final String EV = "com.yawl.ev.gpm.Ev";
	/** Messages inside the app: start over USB, look for a phone that shows as a CD-ROM. */
	private static final int MSG_USB_INIT = 0;
	private static final int MSG_CDROM_CHECK = 5;
	/** Vendors the factory never takes for an Android phone (its modems, and Apple). */
	private static final int[] NOT_PHONES = {7531, 7738, 7540, 1452};
	/** The phone's route status: guiding, and working out a new route (which the factory does not know). */
	private static final int GUIDES = 1, REROUTING = 3;

	/** Turn-by-turn is on (read as each session is set up): only then is the cluster ours. */
	private static volatile boolean tbtOn;
	private static volatile Context context;
	private static final Cluster cluster = new Cluster(SRC);
	private static Route route = new Route();
	private static volatile boolean clockwise;
	private static volatile int units = Tbt.UNITS_PHONE;
	private static int density = -1;
	private static int fps = -1;

	private Gpm() {}

	// USB: a device that is not a phone must not leave the app refusing wireless Android Auto.

	/** The factory looked at the USB devices and found no phone. */
	public static void notPhone(GalReceiverService s, Handler h) {
		free(s, h, "none");
	}

	/** The factory's CD-ROM check found a plain USB stick, not a phone. */
	public static void notInstaller(GalReceiverService s, Handler h) {
		free(s, h, "storage");
	}

	/** A USB device went away; free the app unless a device that may be a phone is still there. */
	public static void usbGone(GalReceiverService s, Handler h) {
		try {
			UsbManager m = (UsbManager) s.getSystemService(Context.USB_SERVICE);
			if (m != null) {
				for (UsbDevice dev : m.getDeviceList().values()) {
					if (maybePhone(dev)) return;
				}
			}
			free(s, h, "gone");
		} catch (Throwable t) {
			Yawl.warn(SRC, "usb gone", t);
		}
	}

	private static boolean maybePhone(UsbDevice dev) {
		for (int v : NOT_PHONES) {
			if (dev.getVendorId() == v) return false;
		}
		for (int i = 0; i < dev.getInterfaceCount(); i++) {
			UsbInterface f = dev.getInterface(i);
			// vendor-specific or imaging (MTP): what the factory takes for a phone
			if (f != null && (f.getInterfaceClass() == 255 || f.getInterfaceClass() == 6)) return true;
		}
		return false;
	}

	/**
	 * The app counts on a session for the device and would refuse wireless Android Auto until it came. None will
	 * come: wireless may go on.
	 */
	private static void free(GalReceiverService s, Handler h, String why) {
		try {
			if (h != null && (h.hasMessages(MSG_USB_INIT) || h.hasMessages(MSG_CDROM_CHECK))) return;
			if (s.getGpmStartMode() != 1 || s.getGpmSessionConnectMode() == 1 || s.getGpmStatus(false) >= 3) return;
			s.setGpmStartMode(0);
			Yawl.ev("gpm.usb", "free=1 why=" + why);
			Yawl.step(SRC, "USB device is not a phone: wireless Android Auto stays free");
		} catch (Throwable t) {
			Yawl.warn(SRC, "free", t);
		}
	}

	// Turn-by-turn on the cluster and head-up display

	/** A session is being set up: true adds the factory's cluster turn-by-turn (switch tbt). */
	public static boolean tbt(Context c) {
		try {
			tbtOn = Yawl.on("tbt", false);
			if (!tbtOn) return false;
			context = c.getApplicationContext();
			boolean rhd = false;
			try {
				rhd = d.bo().bZ() == 1;
			} catch (Throwable t) {
				Yawl.warn(SRC, "driver position", t);
			}
			clockwise = rhd;
			int car = -1;
			String u = Yawl.conf("tbt.units", "car");
			if ("car".equals(u)) {
				try {
					car = new USMManager(c).getDistanceSpeedUnit();
				} catch (Throwable t) {
					Yawl.warn(SRC, "car units", t);
				}
			}
			units = Tbt.want(u, car);
			return true;
		} catch (Throwable t) {
			Yawl.warn(SRC, "tbt", t);
			return false;
		}
	}

	/**
	 * The phone's next turn. Protocol 1.6's two route messages come this way as well: the message number as the
	 * event, its bytes as the picture. True: it was one of them, ours to show.
	 */
	public static boolean route(int event, byte[] message) {
		if (event != Route.STEP && event != Route.PLACE) return false;
		try {
			if (!tbtOn) return true;
			Route r = route;
			if (!r.read(event, message) || !cluster.on(context)) return true;
			if (event == Route.STEP) {
				cluster.destination(r.destination);
				return true; // its distance is the next message: the arrow waits for it
			}
			cluster.arrival(r.leftShown, r.leftScale, r.left, r.seconds);
			if (r.type >= 0) cluster.turn(r.icon(), r.shown, r.scale, r.meters, r.road);
		} catch (Throwable t) {
			Yawl.warn(SRC, "route", t);
		}
		return true;
	}

	/** The phone's route status, on its way to the factory, which takes 1 for a route and all else for none. */
	public static int routeStatus(int status) {
		try {
			if (status == REROUTING) return GUIDES;
			if (!tbtOn) return status;
			if (status == GUIDES) cluster.on(context);
			else routeOver("the phone's route ended");
		} catch (Throwable t) {
			Yawl.warn(SRC, "route status", t);
		}
		return status;
	}

	/** The factory takes Android Auto off the cluster: the car's own navigation guides, or the session ended. */
	public static void clusterOff() {
		try {
			routeOver("Android Auto gave the cluster back");
		} catch (Throwable t) {
			Yawl.warn(SRC, "cluster off", t);
		}
	}

	private static void routeOver(String why) {
		cluster.off(why);
		route = new Route();
	}

	// Phones that speak an older protocol: the factory's own arrows, put right

	/** The arrow about to go to the cluster; see Tbt.pack. Only runs when tbt is on. */
	public static long arrow(int type, int dir, int event, int side, int angle, int exit) {
		try {
			if (!tbtOn) return Tbt.pack(type, dir);
			if (route.type >= 0) return Tbt.pack(-1, 0); // the phone sends the newer messages too: those count
			return Tbt.arrow(type, dir, event, side, angle, exit, clockwise);
		} catch (Throwable t) {
			Yawl.warn(SRC, "arrow", t);
			return Tbt.pack(type, dir);
		}
	}

	/** The phone's distance to the next turn, in the units wanted; see Tbt.units. */
	public static long units(int meters, int value, int unit) {
		try {
			if (!tbtOn) return ((long) unit << 32) | (value & 0xffffffffL);
			return Tbt.units(meters, value, unit, units);
		} catch (Throwable t) {
			Yawl.warn(SRC, "units", t);
			return ((long) unit << 32) | (value & 0xffffffffL);
		}
	}

	// Projected screen density (switch aa.density)

	/** The density offered to the phone for one screen size. */
	public static int density(int stock) {
		try {
			int want = Tbt.densityWanted(Yawl.conf("aa.density", "factory"));
			if (want != density) Yawl.step(SRC, want > 0 ? "screen density " + want + " instead of 240" : "the factory's screen density");
			density = want; // asked once for each screen size: said once
			return want > 0 ? Tbt.density(stock, want) : stock;
		} catch (Throwable t) {
			Yawl.warn(SRC, "density", t);
			return stock;
		}
	}

	// Frame rate (switch aa.fps)

	/** The frame rate offered to the phone: 30 when the switch asks for it, else the factory's. */
	public static int fps(int stock) {
		try {
			int want = "30".equals(Yawl.conf("aa.fps", "factory")) ? 30 : -1;
			if (want != fps) Yawl.step(SRC, want > 0 ? "frame rate " + want + " instead of " + stock : "the factory's frame rate");
			fps = want;
			return want > 0 && stock > want ? want : stock;
		} catch (Throwable t) {
			Yawl.warn(SRC, "fps", t);
			return stock;
		}
	}

	// Sensors: YAWL EV adds its own here

	/**
	 * The factory registers its sensors. YAWL EV may first change the sensor, fuel and plug
	 * types ("sensorTypes", gets and may return int[3][]), and gets the sensor channel after
	 * ("sensors", gets the SensorSource).
	 */
	public static boolean sensorInit(SensorSource s, int channel, long receiver, int[] sensors, int location, int[] fuel, int[] plugs) {
		try {
			Object r = Yawl.addon(EV, "sensorTypes", new int[][] {sensors, fuel, plugs});
			if (r instanceof int[][] && ((int[][]) r).length == 3) {
				int[][] n = (int[][]) r;
				if (n[0] != null) sensors = n[0];
				if (n[1] != null) fuel = n[1];
				if (n[2] != null) plugs = n[2];
			}
		} catch (Throwable t) {
			Yawl.warn(SRC, "sensor types", t);
		}
		boolean ok = s.init(channel, receiver, sensors, location, fuel, plugs);
		Yawl.addon(EV, "sensors", s);
		return ok;
	}

	/** The factory is about to shut the sensor channel (under the receiver's lock: keep it short). */
	public static void sensorsStop(SensorSource s) {
		Yawl.addon(EV, "stop", s);
	}

	// Session events

	/** The phone answered the version request. */
	public static void version(int major, int minor) {
		try {
			Yawl.ev("gpm.version", "phone=" + major + "." + minor);
			Yawl.step(SRC, "Android Auto " + major + "." + minor + " on the phone");
		} catch (Throwable t) {
			Yawl.warn(SRC, "version", t);
		}
	}

	/** The phone ended the session (reason as the phone sent it). */
	public static void bye(int reason) {
		Yawl.ev("gpm.bye", "from=phone reason=" + reason);
	}

	/** The wireless link stopped answering pings. */
	public static void pingTimeout() {
		Yawl.ev("gpm.ping-timeout", "");
		Yawl.step(SRC, "phone stopped answering pings");
	}
}
