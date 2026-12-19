package com.yawl.hooks.iap2;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothSocket;
import android.content.Intent;
import android.net.wifi.WifiConfiguration;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Parcel;

import com.yawl.hooks.Yawl;
import com.tcc.iap2.IIap2Service;
import com.tcc.iap2server.Iap2Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/**
 * YAWL Wireless in the factory iAP2 server: each method here is called from one place in it. Every
 * method catches everything and hands the factory back what it had, so a fault here leaves the server as
 * stock.
 */
public final class Iap2 {
	static final String EV = "com.yawl.ev.iap2.Ev";

	/** The server's component numbers. */
	static final int USB_CARPLAY = 1, USB_AUDIO = 2, BT = 3, BT_CARPLAY = 4, CARPLAY_CLIENT = 5;

	/** An iPhone's CarPlay service over Bluetooth. */
	static final UUID CARPLAY = UUID.fromString("00000000-deca-fade-deca-deafdecacafe");

	// one iAP2 session at a time; this is reset when one starts
	private static volatile boolean wifiSent;
	/** The hotspot's own name went instead of the projection one (for the timeline). */
	private static volatile boolean wifiFallback;
	/** The identification's Wi-Fi feature is on because we turned it on (the factory leaves it off). */
	private static volatile boolean wifiOurs;
	private static boolean routeLogged;
	/** The CarPlay channel; null until the service is up (or if that failed). */
	private static volatile Link link;

	private Iap2() {}

	/**
	 * The server has started: it takes wireless CarPlay's Bluetooth channel. A server that starts (again) has
	 * none open, which the daemon hears as bt.iap2-gone.
	 */
	public static void start(final Iap2Service s) {
		try {
			News.start(s);
		} catch (Throwable e) {
			Yawl.warn("iap2", "the car's announcements are not heard", e);
		}
		try {
			HandlerThread t = new HandlerThread("yawl-link-out");
			t.start();
			final Link k = new Link(new Car(s, new Handler(Looper.getMainLooper()), new Handler(t.getLooper())));
			Yawl.listen(s, new Yawl.Cmd() {
				@Override
				public void on(String what, Intent i) {
					k.command(what, i.getStringExtra("addr"));
				}
			});
			link = k;
			Yawl.ev("bt.iap2-gone", "");
		} catch (Throwable e) {
			Yawl.warn("iap2", "no CarPlay channel", e);
		}
	}

	/**
	 * Whether the car tells the phone that it takes route guidance: on for turn-by-turn, or when YAWL EV wants
	 * the route (preconditioning toward a charger).
	 */
	public static int route(int used) {
		try {
			boolean tbt = Yawl.on("tbt", false);
			if (!tbt && !Boolean.TRUE.equals(Yawl.addon(EV, "routeWanted", null))) return used;
			if (!routeLogged) {
				routeLogged = true;
				Yawl.log("iap2", "route guidance offered to the phone (" + (tbt ? "switch tbt" : "YAWL EV") + ")");
			}
			return 1;
		} catch (Throwable t) {
			return used;
		}
	}

	/**
	 * Whether the car tells the phone that it can join the car's Wi-Fi. Without it the phone never asks for the
	 * network, and wireless CarPlay stops after Bluetooth. On for wireless CarPlay sessions only; a USB session
	 * gets what the factory says.
	 */
	public static int wifiInfo(int used) {
		try {
			int c = comp();
			boolean wireless = c == BT_CARPLAY || c == CARPLAY_CLIENT;
			int r = Items.wifiFeature(used, c, wifiOurs, wifiOurs && !wireless ? prop("persist.sys.iap2.wifi") : null);
			if (wireless && used == 0) {
				wifiOurs = true;
				Yawl.log("iap2", "identification: the car offers its Wi-Fi details (wireless CarPlay)");
			} else if (!wireless) {
				wifiOurs = false;
			}
			return r;
		} catch (Throwable t) {
			return used;
		}
	}

	private static String prop(String name) {
		try {
			return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class)
					.invoke(null, name);
		} catch (Throwable t) {
			return null;
		}
	}

	/**
	 * What the car tells the phone about itself, just before it goes out: YAWL EV may add to the message or hand
	 * back a whole new one of the same class.
	 */
	public static Object identify(Object msg) {
		try {
			Object r = Yawl.addon(EV, "identify", msg);
			return r != null && msg != null && r.getClass() == msg.getClass() ? r : msg;
		} catch (Throwable t) {
			return msg;
		}
	}

	/** Route guidance start, just before the server hands the request to its library. */
	public static void routeStart(String[] names, boolean sourceName, boolean sourceSupport, Parcel data) {
		try {
			Yawl.addon(EV, "routeStart", new Object[] {names, sourceName, sourceSupport, data});
			// the library reads what was written; leave the Parcel where the factory left it: at the end
			if (data != null) data.setDataPosition(data.dataSize());
		} catch (Throwable t) {
			Yawl.warn("iap2", "routeStart", t);
		}
	}

	/**
	 * What the phone just did, before the server handles it. True means "send the Wi-Fi details now": the caller
	 * does.
	 */
	public static boolean event(int what, int arg1, int arg2, Object obj) {
		try {
			switch (what) {
			case 0:
				Yawl.step("iap2", "the phone accepted the car's identification");
				return false;
			case 1:
			case 2:
			case 3:
				Yawl.step("iap2", what == 1 ? "the phone cancelled the car's identification"
						: what == 2 ? "the phone rejected the car's identification" : "the phone speaks only the old iAP1");
				Yawl.ev("iap2.fail", "what=" + what + " comp=" + comp());
				return false;
			case 4:
				Yawl.step("iap2", "the phone refused the car's authentication");
				Yawl.ev("iap2.auth-failed", "comp=" + comp());
				return false;
			case 5:
				Yawl.step("iap2", "iAP2 up: the phone authenticated the car");
				Yawl.ev("iap2.up", "comp=" + comp());
				return false;
			case 7:
				Yawl.ev("iap2.io-error", "comp=" + comp());
				return false;
			case 29:
				return carPlayStatus(obj);
			case 51:
				Yawl.ev("iap2.no-reply", "comp=" + comp());
				return false;
			case 53:
				Yawl.step("iap2", "the phone stopped answering: the iAP2 link gave up");
				Yawl.ev("iap2.gave-up", "comp=" + comp());
				return false;
			case 120:
				if (obj instanceof Parcel) {
					Parcel p = (Parcel) obj;
					int at = p.dataPosition();
					try {
						Yawl.addon(EV, "routeUpdate", p);
					} finally {
						p.setDataPosition(at);
					}
				}
				return false;
			case 131:
				Yawl.step("iap2", "the phone asked for the Wi-Fi details");
				return false;
			default:
				return false;
			}
		} catch (Throwable t) {
			Yawl.warn("iap2", "event " + what, t);
			return false;
		}
	}

	/**
	 * The server's bytes for the phone. Those of a session over Bluetooth go to the
	 * CarPlay channel: true, they are taken care of. Anything else goes on as
	 * stock.
	 */
	public static boolean send(byte[] data, int size) {
		try {
			Link k = link;
			if (k == null || data == null || size <= 0) return false;
			int n = Math.min(size, data.length);
			byte[] b = new byte[n];
			System.arraycopy(data, 0, b, 0, n);
			return k.out(b);
		} catch (Throwable t) {
			return false;
		}
	}

	/** The phone's wireless CarPlay status (0 unavailable, 1 available). */
	private static boolean carPlayStatus(Object obj) {
		if (!(obj instanceof Parcel)) return false;
		Parcel p = (Parcel) obj;
		int at = p.dataPosition();
		int st;
		try {
			st = Items.intParam(new In(p), 0, -1);
		} finally {
			p.setDataPosition(at);
		}
		int c = comp();
		Yawl.step("iap2", "phone: wireless CarPlay " + (st == 1 ? "available" : st == 0 ? "unavailable" : "status " + st));
		Yawl.ev("iap2.carplay", "status=" + st + " comp=" + c);
		// some phones wait for the details instead of asking: send them once per session (not inside
		// CarPlay: the phone is on the network already)
		boolean send = st == 1 && !wifiSent && c >= BT && c <= BT_CARPLAY;
		if (send) wifiSent = true;
		return send;
	}

	/** The Wi-Fi key to send, before ssid() is asked (it needs the original name). */
	public static String psk(String projectionSsid, String projectionPsk, WifiConfiguration c) {
		try {
			if (!Items.empty(projectionSsid)) return Items.unquote(projectionPsk);
			return c == null ? projectionPsk : Items.unquote(c.preSharedKey);
		} catch (Throwable t) {
			return projectionPsk;
		}
	}

	/**
	 * The network name to send. Some images leave the projection network's name empty; then the hotspot's own
	 * name and key go instead.
	 */
	public static String ssid(String projectionSsid, WifiConfiguration c) {
		try {
			boolean fallback = Items.empty(projectionSsid);
			String s = Items.unquote(fallback ? (c == null ? projectionSsid : c.SSID) : projectionSsid);
			wifiSent = true;
			wifiFallback = fallback;
			return s;
		} catch (Throwable t) {
			return projectionSsid;
		}
	}

	/** The Wi-Fi details were sent: whether the server took them for the phone. */
	public static void wifiResult(boolean ok) {
		try {
			if (ok) {
				Yawl.step("iap2", "Wi-Fi details sent to the phone" + (wifiFallback ? " (the hotspot's own: projection name empty)" : ""));
				Yawl.ev("iap2.wifi-sent", wifiFallback ? "from=hotspot" : "from=projection");
			} else {
				wifiSent = false;
				Yawl.step("iap2", "the Wi-Fi details did not go out: the car's iAP2 library refused them");
				Yawl.ev("iap2.wifi-refused", "comp=" + comp());
			}
		} catch (Throwable t) {
			// stock goes on
		}
	}

	/** A session of the running component started, or failed to. */
	public static void started(int result, String serial) {
		try {
			wifiSent = false;
			int c = comp();
			Yawl.step("iap2", result != 0 ? "iAP2 session started: " + kind(c) : "iAP2 session failed to start");
			Yawl.ev("iap2.start", "comp=" + (result != 0 ? c : 0) + " ok=" + (result != 0 ? 1 : 0));
			Link k = link;
			if (k != null) k.started(result, c, serial);
		} catch (Throwable t) {
			// stock goes on
		}
	}

	/** A session ended. */
	public static void ended(int component) {
		try {
			Yawl.step("iap2", "iAP2 session ended: " + kind(component));
			Yawl.ev("iap2.end", "comp=" + component);
			Link k = link;
			if (k != null) k.ended(component);
		} catch (Throwable t) {
			// stock goes on
		}
	}

	/** A listener's callback threw: before, that ended the whole server. Log it and go on. */
	public static void threw(Throwable e) {
		try {
			Yawl.warn("iap2", "a listener threw; the iAP2 server carries on", e);
		} catch (Throwable t) {
			// nothing more to do
		}
	}

	static int comp() {
		return com.tcc.iap2server.Iap2Service.getComponent();
	}

	static String kind(int c) {
		switch (c) {
		case USB_CARPLAY:
			return "USB CarPlay";
		case USB_AUDIO:
			return "USB audio";
		case BT:
			return "Bluetooth";
		case BT_CARPLAY:
			return "Bluetooth for CarPlay";
		case CARPLAY_CLIENT:
			return "inside CarPlay";
		default:
			return "none (" + c + ")";
		}
	}

	/** The link's car side: the server, the Bluetooth stack and the timeline. */
	private static final class Car implements Link.World {
		private final Iap2Service s;
		private final IIap2Service svc;
		private final Handler main, writer;

		Car(Iap2Service s, Handler main, Handler writer) {
			this.s = s;
			this.svc = (IIap2Service) s.onBind(null);
			this.main = main;
			this.writer = writer;
		}

		@Override
		public Link.Sock socket(String addr) throws IOException {
			final BluetoothSocket b = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(addr)
					.createRfcommSocketToServiceRecord(CARPLAY);
			return new Link.Sock() {
				@Override
				public void connect() throws IOException {
					b.connect();
				}

				@Override
				public InputStream in() throws IOException {
					return b.getInputStream();
				}

				@Override
				public OutputStream out() throws IOException {
					return b.getOutputStream();
				}

				@Override
				public void close() {
					try {
						b.close();
					} catch (Throwable t) {
						// closed already
					}
				}
			};
		}

		@Override
		public int comp() {
			return Iap2.comp();
		}

		@Override
		public void session(String serial) {
			Iap2Service.ppLink(s, serial, Link.COMP);
		}

		@Override
		public void inside(String serial) {
			Iap2Service.ppLink(s, serial, Link.INSIDE);
		}

		@Override
		public void feed(byte[] b) {
			try {
				// the phone's bytes go straight into the server, in this process
				svc.Iap2SvcTransportReadDone(b, b.length);
			} catch (Throwable t) {
				Yawl.warn("iap2", "phone bytes not taken", t);
			}
		}

		@Override
		public void post(Runnable r) {
			main.post(r);
		}

		@Override
		public void send(Runnable r) {
			writer.post(r);
		}

		@Override
		public void ev(String name, String args) {
			Yawl.ev(name, args);
		}

		@Override
		public void step(String text) {
			Yawl.step("iap2", text);
		}
	}

	/** A Parcel as Items reads it. */
	static final class In implements Items.Src {
		private final Parcel p;

		In(Parcel p) {
			this.p = p;
		}

		@Override
		public int i() {
			return p.readInt();
		}

		@Override
		public long l() {
			return p.readLong();
		}

		@Override
		public String s() {
			return p.readString();
		}

		@Override
		public byte[] b() {
			return p.createByteArray();
		}
	}
}
