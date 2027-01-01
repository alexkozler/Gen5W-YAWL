package com.yawl.hooks.gpm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Handler;

import com.google.android.projection.protocol.SensorSource;
import com.google.android.projection.protocol.WirelessExplorer;
import com.google.android.projection.service.GalReceiverService;
import com.google.android.projection.sink.d.d;
import com.hkmc.usm.USMManager;
import com.yawl.hooks.Cluster;
import com.yawl.hooks.H265;
import com.yawl.hooks.Yawl;

import java.lang.reflect.Method;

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
	private static final int APPLE = 1452;
	/** Asks a USB device for its version of Android's accessory protocol (two bytes); it changes nothing there. */
	private static final int AOA_VERSION = 51, FROM_VENDOR = 0xc0;
	/** Vendors the factory never takes for an Android phone (its modems, and Apple). */
	private static final int[] NOT_PHONES = {7531, 7738, 7540, APPLE};
	/** The phone's route status: guiding, and working out a new route (which the factory does not know). */
	private static final int GUIDES = 1, REROUTING = 3;

	/** Turn-by-turn is on (read as each session is set up): only then is the cluster ours. */
	private static volatile boolean tbtOn;
	/** It was on once: the factory's cluster manager is there by our switch, not by this car's factory. */
	private static volatile boolean ours;
	private static volatile Context context;
	private static volatile GalReceiverService service;
	/** The factory's thread for sessions that start and end. */
	private static volatile Handler handler;
	private static boolean listening;
	private static final Cluster cluster = new Cluster(SRC);
	private static Route route = new Route();
	/** The lanes of the last step, as said on the timeline. */
	private static String lanesSaid;
	private static volatile boolean clockwise;
	private static volatile int units = Tbt.UNITS_PHONE;
	private static int density = -1;
	private static int fps = -1;

	private Gpm() {}

	// USB: a device that is not a phone must not leave the app refusing wireless Android Auto, and a phone must not end it
	// unasked.

	/** The factory looked for a phone among the USB devices. true: it may start Android Auto over the cable now. */
	public static boolean phone(GalReceiverService s, Handler h, boolean found) {
		return starts(s, h, found, "none");
	}

	/** The same after its look for a phone that shows as a CD-ROM; found none: a plain USB stick. */
	public static boolean checked(GalReceiverService s, Handler h, boolean found) {
		return starts(s, h, found, "storage");
	}

	private static boolean starts(GalReceiverService s, Handler h, boolean found, String why) {
		boolean go = found;
		try {
			// Android Auto runs over Wi-Fi, and the car is not on its way to the cable already
			if (found && s.getGpmStartMode() == 1 && s.getGpmSessionConnectMode() == 2 && !s.isStartWaiting()) {
				if (ask(s)) return false;
				go = false;
			}
		} catch (Throwable t) {
			Yawl.warn(SRC, "ask", t);
		}
		if (!go) free(s, h, why);
		return go;
	}

	/**
	 * A phone came on the cable while Android Auto runs over Wi-Fi. The factory asks before it changes over, but only for
	 * a phone it knows by the serial number it has on USB; any other it starts at once, which ends the session over Wi-Fi.
	 * That can be the very phone that runs it, known by its Bluetooth address alone. So a new one is told to the projection
	 * app as a known one is, and the car's own first question comes up: yes starts it once the other session is over, no
	 * leaves it to charge. false: it is no phone (a USB network adapter looks like one to the factory), nothing to ask.
	 */
	private static boolean ask(GalReceiverService s) {
		String serial = s.getGpmSerial(1), name = null;
		UsbManager m = (UsbManager) s.getSystemService(Context.USB_SERVICE);
		for (UsbDevice dev : m.getDeviceList().values()) {
			UsbDeviceConnection c = notPhone(dev) ? null : m.openDevice(dev);
			if (c == null) continue;
			try {
				if (!serial.equals(c.getSerial())) continue;
				if (c.controlTransfer(FROM_VENDOR, AOA_VERSION, 0, 0, new byte[2], 2, 1000) != 2) return false;
				name = dev.getProductName();
				break;
			} finally {
				c.close();
			}
		}
		// these two may still be an earlier phone's
		s.setGpmBtAddress("");
		s.setGpmDeviceName(name == null ? "Android" : name);
		s.sendWiredConnectionInfoToPP(true, false, false, false);
		Yawl.ev("gpm.ask", "serial=" + serial);
		Yawl.step(SRC, "a phone the car does not know is on the cable: the car asks before it changes over");
		return true;
	}

	/**
	 * The app's service starts: from here on it hears when a USB device goes away, after the factory has, and of an iPhone
	 * that offers no CarPlay on the cable (the car says nothing of one that does).
	 */
	public static void watch(final GalReceiverService s, final Handler h) {
		handler = h;
		try {
			IntentFilter usb = new IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED);
			usb.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
			usb.setPriority(-1);
			s.registerReceiver(new BroadcastReceiver() {
				@Override
				public void onReceive(Context c, Intent i) {
					if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(i.getAction())) {
						usbGone(s, h);
						return;
					}
					UsbDevice dev = i.getParcelableExtra(UsbManager.EXTRA_DEVICE);
					if (dev != null && dev.getVendorId() == APPLE) Yawl.ev("gpm.iphone", "no-carplay");
				}
			}, usb);
		} catch (Throwable t) {
			Yawl.warn(SRC, "usb watch", t);
		}
	}

	/** A USB device went away; free the app unless a device that may be a phone is still there. */
	private static void usbGone(GalReceiverService s, Handler h) {
		try {
			UsbManager m = (UsbManager) s.getSystemService(Context.USB_SERVICE);
			if (m != null && phoneOn(m)) return;
			Yawl.ev("gpm.cable", "on=0");
			free(s, h, "gone");
		} catch (Throwable t) {
			Yawl.warn(SRC, "usb gone", t);
		}
	}

	/** The phone that runs Android Auto over Wi-Fi was plugged in (on): the session stays as it is, as in stock. */
	public static void cable(GalReceiverService s, boolean on) {
		try {
			if (on) Yawl.ev("gpm.cable", "on=1 serial=" + s.getGpmSerial(-1));
		} catch (Throwable t) {
			Yawl.warn(SRC, "cable", t);
		}
	}

	private static boolean phoneOn(UsbManager m) {
		for (UsbDevice dev : m.getDeviceList().values()) if (maybePhone(dev)) return true;
		return false;
	}

	private static boolean notPhone(UsbDevice dev) {
		for (int v : NOT_PHONES) if (dev.getVendorId() == v) return true;
		return false;
	}

	private static boolean maybePhone(UsbDevice dev) {
		if (notPhone(dev)) return false;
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
			Yawl.step(SRC, (why.equals("gone") ? "the USB device is gone" : "USB device is not a phone") + ": wireless Android Auto stays free");
		} catch (Throwable t) {
			Yawl.warn(SRC, "free", t);
		}
	}

	/** The daemon's commands, from the first session on. */
	private static synchronized void listen(Context c) {
		if (listening) return;
		listening = true;
		Yawl.listen(c, new Yawl.Cmd() {
			@Override
			public void on(String what, Intent i) {
				if ("replug".equals(what)) replug();
				else if ("start".equals(what)) start(i.getStringExtra("addr"));
			}
		});
	}

	/**
	 * replug: resets the USB hub, to the phone as if the cable had been pulled and plugged in. The factory starts
	 * Android Auto on the cable again in this way.
	 */
	private static void replug() {
		GalReceiverService s = service;
		boolean go = s != null && s.getGpmSessionConnectMode() == 1;
		if (go) s.callResetDBUS();
		Yawl.ev("gpm.replug", "result=" + (go ? "asked" : "skipped"));
		if (go) Yawl.step(SRC, "USB hub reset: Android Auto starts anew");
	}

	/**
	 * start: wireless Android Auto for a phone whose session the car lost while the hotspot was off, by the factory's own
	 * retry after a lost link, now. That one gives up when there is no hotspot, and one still to come is replaced by this.
	 */
	private static void start(String addr) {
		GalReceiverService s = service;
		WirelessExplorer w = WirelessExplorer.getWirelessExplorer();
		boolean go = s != null && w != null && w.isReadyWirelessConnect(addr);
		try {
			if (go) {
				s.setWirelessReconnectAddress(addr, false);
				Method retry = GalReceiverService.class.getDeclaredMethod("sendWifiReconnectMessage", int.class);
				retry.setAccessible(true);
				retry.invoke(s, 0);
			}
		} catch (Exception e) {
			Yawl.warn(SRC, "start", e);
			go = false;
		}
		Yawl.ev("gpm.start", "addr=" + addr + " ok=" + (go ? 1 : 0));
	}

	// Turn-by-turn on the cluster and head-up display

	/** A session is being set up: true adds the factory's cluster turn-by-turn (switch tbt). */
	public static boolean tbt(Context c) {
		try {
			if (c instanceof GalReceiverService) {
				service = (GalReceiverService) c;
				listen(c.getApplicationContext());
			}
			Sync.context = c.getApplicationContext();
			tbtOn = Yawl.on("tbt", true);
			if (!tbtOn) return false;
			ours = true;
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
				String lanes = r.lanes.toString();
				if (lanes != null && !lanes.equals(lanesSaid)) Yawl.step(SRC, "lanes: " + lanes + "; the phone calls it " + r.type);
				lanesSaid = lanes;
				return true; // its distance is the next message: the arrow waits for it
			}
			Yawl.addon(EV, "navigation", new Object[] {true, r.stop, r.stopMeters, r.stopSeconds, r.watts});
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

	/**
	 * The factory takes Android Auto off the cluster: the car's own navigation guides, or the session ended. True:
	 * that was all. The factory would now call the car's navigation "not ready", and the cluster then asks for the
	 * map's SD card; on this car the factory itself never does, as only our switch puts Android Auto on the cluster.
	 */
	public static boolean clusterOff() {
		try {
			routeOver("Android Auto gave the cluster back");
		} catch (Throwable t) {
			Yawl.warn(SRC, "cluster off", t);
		}
		return ours;
	}

	private static void routeOver(String why) {
		route = new Route();
		Yawl.addon(EV, "navigation", new Object[] {false});
		cluster.off(why);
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

	// The driver's side (setting drive.side)

	/** What the phone is told of where the driver sits: 0 left, 1 right. car: what the car says (2 is the center, 3 unknown). */
	public static int side(int car) {
		try {
			String want = Yawl.conf("drive.side", "car");
			int side = side(want, car);
			if (side != car) Yawl.step(SRC, "the phone is told that the driver sits on the " + want + ", as set; the car says otherwise");
			return side;
		} catch (Throwable t) {
			Yawl.warn(SRC, "driver's side", t);
			return car;
		}
	}

	static int side(String want, int car) {
		return "left".equals(want) ? 0 : "right".equals(want) ? 1 : car;
	}

	// The version of Android Auto that the car asks for (Version)

	/**
	 * The session is about to start, by this way (1 the cable, 2 Wi-Fi). The factory hands the number to its library, which next asks the
	 * phone for a version. Ours is above it in the same number, where the library as we changed it looks for it (private/native/cplib.c).
	 */
	public static int start(int way) {
		try {
			return way | Version.ask(phone()) << 8;
		} catch (Throwable t) {
			Yawl.warn(SRC, "start", t);
			return way;
		}
	}

	/**
	 * The phone on the cable left before its session was up, and is to be asked for something else: once the factory has
	 * cleared up, as if it were plugged in anew. Over Wi-Fi a phone comes again by itself after some seconds.
	 */
	static void anew() {
		final GalReceiverService s = service;
		if (s == null || handler == null || s.getGpmStartMode() != 1) return;
		handler.post(new Runnable() {
			@Override
			public void run() {
				s.callResetDBUS();
			}
		});
	}

	// Frame rate (switch aa.fps)

	/** The most pictures a second the phone may send: 30 when the switch asks for it, else the factory's. */
	public static int fps(int stock) {
		try {
			int want = "30".equals(Yawl.conf("aa.fps", "factory")) ? 30 : -1;
			if (want != fps) Yawl.step(SRC, want > 0 ? "frame rate limit " + want + " instead of " + stock : "the factory's frame rate limit");
			fps = want;
			return want > 0 && stock > want ? want : stock;
		} catch (Throwable t) {
			Yawl.warn(SRC, "fps", t);
			return stock;
		}
	}

	// The picture with the sound (switch aa.sync)

	/** The car is about to tell the phone what driving allows: read here, never changed. */
	public static void driving(int status) {
		try {
			Version.taken(); // a phone asks for this once it has gone on from its answer
			Sync.driving(status);
		} catch (Throwable t) {
			Yawl.warn(SRC, "driving", t);
		}
	}

	/** The phone says what plays, and in which app. Only read here. */
	public static void playing(String app) {
		try {
			Sync.playing(app);
		} catch (Throwable t) {
			Yawl.warn(SRC, "playing app", t);
		}
	}

	/** A touch is about to go to the phone. Only noticed here: runs for every movement of a finger. */
	public static void touched() {
		try {
			Sync.touched();
		} catch (Throwable t) {
			Yawl.warn(SRC, "touch", t);
		}
	}

	/** The car is about to offer the phone a rate (Hz) for its voices. */
	public static int voice(int stock) {
		try {
			return Sync.voice(stock, Version.of(phone()));
		} catch (Throwable t) {
			Yawl.warn(SRC, "voice", t);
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
		try {
			Version.stop();
			Sync.stop();
		} catch (Throwable t) {
			Yawl.warn(SRC, "sync stop", t);
		}
		Yawl.addon(EV, "stop", s);
	}

	// Session events

	/** The phone answered the version request. */
	public static void version(int major, int minor) {
		try {
			String id = phone();
			Sync.start(id, Version.answered(id, major << 8 | minor) >> 8);
		} catch (Throwable t) {
			Yawl.warn(SRC, "version", t);
		}
	}

	/** The phone that starts now: by its USB serial number on the cable, by its Bluetooth address over Wi-Fi. */
	private static String phone() {
		String known = null;
		try {
			GalReceiverService s = service;
			int mode = s == null ? 0 : s.getGpmStartMode() != 0 ? s.getGpmStartMode() : s.getGpmSessionConnectMode();
			if (mode != 0) known = mode == 1 ? s.getGpmSerial(1) : s.getGpmBtAddress(2);
		} catch (Throwable t) {
			Yawl.warn(SRC, "which phone", t);
		}
		return H265.id(known);
	}

	/**
	 * The picture is up over Wi-Fi, and the factory is about to tell the car which phone is connected. It takes that
	 * phone from a Bluetooth message ("I am on your Wi-Fi"). A phone that never left the Wi-Fi can have its picture up
	 * first: the factory then knows no phone and tells nobody, for the whole session. asked: the phone that was asked
	 * to start, the one the message will stand for; known: the phone from the message. Returns the phone to note down,
	 * null when nothing has to change. The message comes on another thread, which sets known before it clears asked:
	 * read asked first, and one of the two is there.
	 */
	public static String connected(String asked, String known) {
		if (known != null && known.length() > 0 || asked == null || asked.length() == 0) return null;
		Yawl.step(SRC, "the picture came before the phone's word that it is on the Wi-Fi: connected all the same");
		return asked;
	}

	/** The car is about to say goodbye to the phone: whatever comes of it, the phone is not to blame. */
	public static void byeCar() {
		Format.carEnds();
	}

	/** The phone ended the session (reason as the phone sent it). */
	public static void bye(int reason) {
		Yawl.ev("gpm.bye", "from=phone reason=" + reason);
	}

	/** An answer to the car's ping over Wi-Fi, so many ms after it went out: one a second. */
	public static void ping(long ms) {
		try {
			Sync.ping((int) ms);
		} catch (Throwable t) {
			Yawl.warn(SRC, "ping", t);
		}
	}

	/** The phone on the cable is gone: no phone is on the USB port any more. */
	static boolean unplugged() {
		try {
			GalReceiverService s = service;
			boolean wired = s != null && (s.getGpmStartMode() == 1 || s.getGpmSessionConnectMode() == 1);
			UsbManager m = wired ? (UsbManager) s.getSystemService(Context.USB_SERVICE) : null;
			return m != null && !phoneOn(m);
		} catch (Throwable t) {
			Yawl.warn(SRC, "unplugged", t);
			return false;
		}
	}

	/** The wireless link stopped answering pings. */
	public static void pingTimeout() {
		Format.carEnds();
		Yawl.ev("gpm.ping-timeout", "");
		Yawl.step(SRC, "phone stopped answering pings");
	}
}
