package com.yawl.hooks.dipo;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.os.SystemClock;

import com.daudio.app.dipo.e.b;
import com.daudio.app.dipo.service.DipoService;
import com.daudio.app.dipo.service.i;
import com.daudio.app.dipo.telechips.CarPlayOwner;
import com.daudio.app.dipo.telechips.CarPlayService;
import com.yawl.hooks.Yawl;
import com.tcc.iap2.IIap2Service;
import com.tcc.iap2.Iap2NotiMsg;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * YAWL Wireless in the factory CarPlay app: each method here is called from one
 * place in it.
 *
 * A phone on Bluetooth gets the CarPlay setup a phone on USB gets, and is asked
 * to start CarPlay once it is seen on the car's hotspot. What happened is
 * reported to the daemon, which decides about everything that concerns more than
 * this app and answers with commands (connect, end).
 *
 * During a wireless session the phone stays on Bluetooth and carries its iAP2
 * inside the CarPlay connection; those bytes pass through here both ways. A
 * phone whose iAP2 comes back during the session is the same phone, not a new
 * one.
 *
 * Fail safe: every method catches everything and then behaves as stock.
 */
public final class DipoHook {
	private static final String SRC = "dipo";
	/** YAWL EV's extension points in this app. */
	private static final String EV = "com.yawl.ev.dipo.Ev";
	/** YAWL Wireless's own question popup (factory app). */
	private static final String POPUP = "com.daudio.app.phoneprojection.wireless.popup.WirelessAlertDialogActivity";
	/** The kinds of iAP2 link: 1 CarPlay on USB, 4 CarPlay over Bluetooth, 5 inside CarPlay. */
	private static final int USB = 1, BT_CARPLAY = 4, CARPLAY_CLIENT = 5;
	/** A decode failure asks for one key frame at most this often. */
	private static final long KEY_FRAME_GAP_MS = 2000;
	/** The notes that carry iAP2 bytes for inside CarPlay, and who listens for them. */
	private static final int NOTE_INSIDE = 81, TYPE_INSIDE = 2048;
	/** A session over Wi-Fi. */
	private static final int WIRELESS = 1;
	/** Phone bytes kept while the server's session starts (its first messages). */
	private static final int EARLY_MAX = 32;

	private static volatile int link; // the iAP2 component that is up: 0 none
	private static volatile String phone; // the wireless phone's Bluetooth address (the link's serial)
	private static volatile String sessionId; // the device id the CarPlay session gave
	private static final int FACTORY_SIZE = 100;
	private static volatile String session; // "wired", "wireless" or null
	private static volatile String controller; // the last phone the factory saw offering CarPlay on the network
	private static volatile String asked; // the phone asked to connect, once per appearance
	private static volatile boolean nowPlaying; // we let Now Playing start on a wireless session
	private static volatile Intent held; // the CarPlay screen held behind YAWL Wireless's popup
	private static volatile boolean stay; // the daemon ended the session: no asking until it says connect
	private static volatile String btAddr; // the phone's Bluetooth address from its transport identifier
	private static volatile boolean ending; // our end command is under way: the next session end is the head unit's
	private static volatile int aaHolds; // CarPlay starts the factory refused because Android Auto is up
	private static volatile b player;
	private static volatile Object downLater; // the iAP2 listener whose teardown waits for the session's end
	private static volatile int downComp;
	private static long lastKeyFrame;
	private static Handler worker;
	private static boolean listening;
	// iAP2 inside CarPlay, guarded by IN
	private static final Object IN = new Object();
	private static int inside; // 0 not asked, 1 asked, 2 the server's session is up
	private static final List<byte[]> early = new ArrayList<byte[]>();
	private static Handler pipe; // this session's thread for those bytes, both ways, in order
	private static boolean inSeen, outSeen;

	private DipoHook() {}

	/** An iAP2 link is up: true gives it the setup of a phone on USB. */
	public static boolean iap2Up(b p, int comp, String serial) {
		if (comp == USB) {
			try {
				up(p, comp, null);
				Yawl.ev("dipo.iap2-up", "wired comp=1");
				Yawl.step(SRC, "iAP2 up over USB");
			} catch (Throwable t) {
				Yawl.warn(SRC, "iap2Up", t);
			}
			return true;
		}
		if (!wireless(comp)) return false;
		try {
			if ("wireless".equals(session)) {
				// the phone's iAP2 back (or moved inside CarPlay) during its session: same phone, no new setup
				boolean setUp = downLater == null && link == 0; // only if the factory tore the last one down
				player = p;
				link = comp;
				if (comp == CARPLAY_CLIENT) insideUp();
				Yawl.ev("dipo.iap2-up", "wireless comp=" + comp + " id=" + word(serial) + " rejoin=1");
				Yawl.step(SRC, "iAP2 " + (comp == CARPLAY_CLIENT ? "inside CarPlay" : "on Bluetooth") + " joins the running session");
				return setUp;
			}
			if (link == USB) {
				Yawl.ev("dipo.iap2-up", "wireless comp=" + comp + " id=" + word(serial) + " ignored=usb");
				return false; // a phone on USB has CarPlay: the Bluetooth link waits
			}
			up(p, comp, isMac(serial) ? serial.toUpperCase() : null);
			Yawl.ev("dipo.iap2-up", "wireless comp=" + comp + " id=" + word(serial));
			Yawl.step(SRC, "iAP2 session on Bluetooth (" + serial + "): CarPlay starts once the phone answers and joins the Wi-Fi");
			return true;
		} catch (Throwable t) {
			Yawl.warn(SRC, "iap2Up", t);
			return false;
		}
	}

	private static void up(b p, int comp, String address) {
		player = p;
		link = comp;
		phone = address;
		sessionId = null;
		btAddr = null;
		asked = null;
		nowPlaying = false;
		stay = false;
		aaHolds = 0;
		downLater = null; // a new link sets up anew what that teardown would have
		listen();
	}

	/**
	 * An iAP2 link went: true keeps what it set up. The phone may close its iAP2 on Bluetooth once CarPlay runs
	 * over Wi-Fi, and that must not end the session; the teardown then waits for the session's own end. A link
	 * that goes with no session running is torn down as stock.
	 */
	public static boolean iap2Down(Object listener, int comp) {
		try {
			if (wireless(comp) && "wireless".equals(session)) {
				if (comp == link) link = 0;
				if (comp == CARPLAY_CLIENT) insideDown();
				if (downLater == null) {
					downLater = listener;
					downComp = comp;
				}
				Yawl.ev("dipo.iap2-down", "wireless comp=" + comp + " held=1");
				Yawl.step(SRC, "iAP2 " + (comp == CARPLAY_CLIENT ? "inside CarPlay" : "on Bluetooth")
						+ " ended; CarPlay goes on over Wi-Fi, the teardown waits for the session's end");
				return true;
			}
			if (comp != link) return false; // another component (digital audio, plain Bluetooth)
			boolean wl = wireless(comp);
			link = 0; // phone stays for the session's end line
			asked = null;
			nowPlaying = false;
			aaHolds = 0;
			if (tbtOn()) Guidance.get().stop("the iAP2 link closed");
			Yawl.ev("dipo.iap2-down", (wl ? "wireless" : "wired") + " comp=" + comp);
			Yawl.step(SRC, "iAP2 down (" + (wl ? "Bluetooth" : "USB") + ")");
		} catch (Throwable t) {
			Yawl.warn(SRC, "iap2Down", t);
		}
		return false;
	}

	/** The teardown iap2Down held back: the factory's own, now that the session is over. */
	private static void downNow() {
		final Object l = downLater;
		final int comp = downComp;
		downLater = null;
		if (l == null) return;
		work(new Runnable() {
			@Override
			public void run() {
				try {
					java.lang.reflect.Method m = l.getClass().getMethod("disconnected", int.class);
					m.setAccessible(true); // the listener class is not public
					m.invoke(l, comp);
				} catch (Exception e) {
					Yawl.warn(SRC, "downNow", e);
				}
			}
		});
	}

	/**
	 * The phone's Bluetooth address. A wireless session can start before the phone has said
	 * who it is; until then the link's own address, or the session's device id, stands in for
	 * it.
	 */
	public static String phoneAddr(String known) {
		if (known != null) {
			btAddr = known;
			return known;
		}
		try {
			if (!wireless(link)) return null;
			String s = phone != null ? phone : sessionId;
			return s == null ? null : s.toUpperCase();
		} catch (Throwable t) {
			return null;
		}
	}

	/**
	 * The id the first-connection notice remembers a phone by. A wireless link has no USB id,
	 * so the notice came every time; the phone's Bluetooth address keeps it at once per
	 * phone.
	 */
	public static String phoneId(String usb, String bt) {
		try {
			if (bt != null && bt.length() > 0) btAddr = bt;
			Yawl.ev("dipo.transport-id", "bt=" + word(bt) + " usb=" + word(usb));
		} catch (Throwable t) {
			// the id below is what matters
		}
		return id(usb, bt);
	}

	static String id(String usb, String bt) {
		if (usb != null && usb.length() > 0) return usb;
		return bt != null && bt.length() > 0 ? bt : usb;
	}

	/**
	 * CarPlay was started and no session came in time. Over Wi-Fi the phone may still be joining the
	 * hotspot, so the daemon decides what to do instead of the stock reset and error. True skips the stock
	 * handling.
	 */
	public static boolean noSession() {
		try {
			if (!wireless(link)) {
				Yawl.ev("dipo.no-session", "wired");
				return false;
			}
			if (session != null) return true; // it started meanwhile
			Yawl.ev("dipo.no-session", "wireless id=" + word(phone));
			Yawl.step(SRC, "no CarPlay session yet over Wi-Fi: no USB reset, YAWL Wireless decides");
			return true;
		} catch (Throwable t) {
			Yawl.warn(SRC, "noSession", t);
			return false;
		}
	}

	/**
	 * A session is up: true starts Now Playing and call state, which work over
	 * Bluetooth as they do on USB. Also asks for route guidance again when the phone
	 * already holds turn-by-turn: a first ask can come before the session is up, and is
	 * lost then.
	 */
	public static boolean startServices(b p, int transport, int wirelessTransport) {
		boolean go = transport != wirelessTransport;
		try {
			player = p;
			if (!go && wireless(link)) {
				go = true;
				nowPlaying = true;
				Yawl.step(SRC, "Now Playing and call state on over the Bluetooth iAP2 link");
			}
			if (guidanceWanted()) {
				DipoService s = DipoService.bC();
				i modes = s == null ? null : s.fM();
				if (modes != null && modes.getTurnByTurn() == 1) {
					p.M();
					Yawl.log(SRC, "route guidance asked for at session start");
				}
			}
		} catch (Throwable t) {
			Yawl.warn(SRC, "startServices", t);
		}
		return go;
	}

	/** Stops what startServices started. */
	public static boolean stopServices(int transport, int wirelessTransport) {
		if (transport != wirelessTransport) return true;
		boolean go = nowPlaying;
		nowPlaying = false;
		return go;
	}

	/** Asks for the phone's route guidance messages, which not every build does. */
	public static boolean routeGate(boolean stock) {
		try {
			return stock || guidanceWanted();
		} catch (Throwable t) {
			return stock;
		}
	}

	/** A message from the phone: true when it was handled here (its route guidance). */
	public static boolean iap2Note(Message m) {
		if (m == null || m.what != 1) return false;
		try {
			int what = m.arg1;
			if (what == 0) {
				final b p = player;
				boolean again = "wireless".equals(session) && wireless(link) && p != null;
				Yawl.ev("dipo.iap2-accepted", (wireless(link) ? "wireless" : "wired") + (again ? " rejoin=1" : ""));
				Yawl.step(SRC, "the phone identified itself (iAP2)" + (again ? " during its session: services again, no new start" : ""));
				if (!again) {
					newSize();
					return false;
				}
				work(new Runnable() {
					@Override
					public void run() {
						p.e(WIRELESS); // Now Playing, call state, route guidance (startServices)
					}
				});
				return true; // the factory's start of a new phone would restart the running session
			}
			if (what < 120 || what > 122) return false;
			if (what == 120) Yawl.addon(EV, "routeUpdate", m.obj);
			if (!tbtOn()) return false;
			Guidance.get().note(what, m.obj);
			return true;
		} catch (Throwable t) {
			Yawl.warn(SRC, "iap2Note", t);
			return false;
		}
	}

	/** The car took turn-by-turn back (or the phone gave it up). */
	public static void guidanceOff() {
		try {
			if (tbtOn()) Guidance.get().stop("the car's navigation has turn-by-turn");
		} catch (Throwable t) {
			Yawl.warn(SRC, "guidanceOff", t);
		}
	}

	/** What the session says about itself. */
	public static void sessionDetails(String deviceId) {
		try {
			sessionId = deviceId;
			Yawl.ev("dipo.session-details", "id=" + word(deviceId));
		} catch (Throwable t) {
			Yawl.warn(SRC, "sessionDetails", t);
		}
	}

	/** A session started. */
	public static void sessionStarted(Object transport) {
		try {
			String w = "Wireless".equals(name(transport)) ? "wireless" : "wired";
			session = w;
			asked = null;
			ending = false;
			aaHolds = 0;
			insideReset();
			Yawl.ev("dipo.session-started", "via=" + w + " addr=" + word(addr()));
			Yawl.step(SRC, "CarPlay session started (" + w + ")");
		} catch (Throwable t) {
			Yawl.warn(SRC, "sessionStarted", t);
		}
	}

	/** A session ended. */
	public static void sessionEnded(Object transport) {
		try {
			String w = "Wireless".equals(name(transport)) ? "wireless" : "wired";
			// who ended it: our end command (head unit), the link going first, else the phone or the library
			String by = ending ? "hu" : link == 0 ? "link" : "phone";
			session = null;
			asked = null;
			held = null;
			ending = false;
			if (tbtOn()) Guidance.get().stop("the CarPlay session ended");
			insideReset();
			Yawl.ev("dipo.session-ended", "via=" + w + " addr=" + word(addr()) + " by=" + by + " iap2=" + (link != 0 ? "up" : "down"));
			Yawl.step(SRC, "CarPlay session ended (" + w + ", by " + by + ")");
			downNow();
		} catch (Throwable t) {
			Yawl.warn(SRC, "sessionEnded", t);
		}
	}

	/** A session failed to start. */
	public static void sessionFailed() {
		try {
			Yawl.ev("dipo.session-failed", "via=" + (wireless(link) ? "wireless" : "wired") + " addr=" + word(addr()));
			Yawl.step(SRC, "CarPlay session failed");
		} catch (Throwable t) {
			Yawl.warn(SRC, "sessionFailed", t);
		}
	}

	/**
	 * A phone that offers CarPlay was seen on the network, or said more about itself. While
	 * a wireless link waits for its session, that is the moment to ask the phone to start
	 * it.
	 */
	public static void controllerSeen(b p, String id, String name, Object transport, boolean updated) {
		try {
			player = p;
			String via = name(transport);
			if (!"Wired".equals(via)) controller = id;
			boolean ask = wireless(link) && session == null && !stay && id != null && !id.equals(asked)
					&& !"Wired".equals(via) && mine(id);
			Yawl.ev("dipo.controller", (updated ? "updated" : "added") + " id=" + word(id) + " name=" + word(name)
					+ " via=" + word(via) + " ask=" + (ask ? 1 : 0));
			if (!ask) return;
			asked = id;
			Yawl.step(SRC, "phone on Wi-Fi (" + id + "): asking it to start CarPlay");
			connect(p, id);
		} catch (Throwable t) {
			Yawl.warn(SRC, "controllerSeen", t);
		}
	}

	/** That phone is gone from the network. */
	public static void controllerGone(String id, boolean deactivated) {
		try {
			if (id != null && id.equals(asked)) asked = null;
			if (id != null && id.equals(controller) && !deactivated) controller = null;
			Yawl.ev("dipo.controller", (deactivated ? "deactivated" : "removed") + " id=" + word(id));
		} catch (Throwable t) {
			Yawl.warn(SRC, "controllerGone", t);
		}
	}

	/**
	 * A phone on USB wants CarPlay while Android Auto is connected, which stock drops without a word. YAWL
	 * Wireless asks the owner first (daemon: ask); on yes it ends Android Auto and sends go, which starts
	 * CarPlay after all; on no, drop.
	 */
	public static void aaHeld() {
		try {
			int n = ++aaHolds;
			Yawl.ev("dipo.wired-start", "aa=1 via=" + (wireless(link) ? "wireless" : link == USB ? "wired" : "none") + " addr="
					+ word(addr()) + " again=" + (n > 1 ? 1 : 0));
			Yawl.step(SRC, "CarPlay start held: Android Auto is up (YAWL Wireless asks)");
		} catch (Throwable t) {
			Yawl.warn(SRC, "aaHeld", t);
		}
	}

	/**
	 * The picture could not be decoded. For a black or stuck picture, one key frame from the phone brings it
	 * back; this asks for it.
	 */
	public static void decodeFailure(final b p, Object error) {
		try {
			player = p;
			String what = name(error);
			if (what == null || "UNKNOWN".equals(what)) {
				Yawl.ev("dipo.decode-failure", "type=" + what + " keyframe=0"); // the factory handles this one
				return;
			}
			long now = SystemClock.uptimeMillis();
			boolean ask;
			synchronized (DipoHook.class) {
				ask = lastKeyFrame == 0 || now - lastKeyFrame >= KEY_FRAME_GAP_MS;
				if (ask) lastKeyFrame = now;
			}
			Yawl.ev("dipo.decode-failure", "type=" + what + " keyframe=" + (ask ? 1 : 0));
			if (!ask) return;
			work(new Runnable() {
				@Override
				public void run() {
					CarPlayService cp = p.nemCarPlay();
					if (cp != null) cp.forceKeyFrame();
				}
			});
		} catch (Throwable t) {
			Yawl.warn(SRC, "decodeFailure", t);
		}
	}

	/**
	 * The phone asks the car to drop Bluetooth once wireless CarPlay runs. True
	 * keeps it, so that the phone's iAP2 and its return do not look like a new
	 * phone.
	 */
	public static boolean keepBluetooth(String id) {
		try {
			boolean keep = "wireless".equals(session) || wireless(link);
			Yawl.ev("dipo.bt-kept", "id=" + word(id) + " kept=" + (keep ? 1 : 0));
			if (keep) Yawl.step(SRC, "the phone asked the car to drop Bluetooth: kept up for wireless CarPlay");
			return keep;
		} catch (Throwable t) {
			return false;
		}
	}

	/** Listens for the iAP2 bytes that go inside CarPlay too. */
	public static int listenerTypes(int types) {
		return types | TYPE_INSIDE;
	}

	/**
	 * The phone's iAP2 bytes inside the CarPlay connection. The first ones ask the daemon for
	 * the server's session (it starts it with the phone's address); until it is up, they wait
	 * here.
	 */
	public static void iapIn(byte[] b, int n) {
		try {
			if (b == null || n <= 0 || !"wireless".equals(session)) return;
			byte[] d = Arrays.copyOf(b, Math.min(n, b.length));
			synchronized (IN) {
				if (inside == 2) {
					feed(d);
					return;
				}
				if (early.size() < EARLY_MAX) early.add(d);
				if (inside == 1) return;
				inside = 1;
			}
			Yawl.ev("dipo.cp-iap2", "addr=" + word(addr()));
			Yawl.step(SRC, "the phone moves its iAP2 inside CarPlay: asking for the server's session");
		} catch (Throwable t) {
			Yawl.warn(SRC, "iapIn", t);
		}
	}

	/** The server's iAP2 bytes for the phone go out inside CarPlay. */
	public static boolean iapOut(int what, Iap2NotiMsg msg) {
		if (what != NOTE_INSIDE) return false;
		try {
			final byte[] d = blob(msg);
			final b p = player;
			if (d == null || p == null || !"wireless".equals(session)) return true;
			synchronized (IN) {
				pipe().post(new Runnable() {
					@Override
					public void run() {
						CarPlayService cp = p.nemCarPlay();
						int r = cp == null ? -1 : cp.nemIapSend(d, d.length);
						if (!outSeen || r != 0) Yawl.log(SRC, "iAP2 to the phone inside CarPlay: " + d.length + " bytes, result " + r);
						outSeen = true;
					}
				});
			}
		} catch (Throwable t) {
			Yawl.warn(SRC, "iapOut", t);
		}
		return true; // the factory has no use for it
	}

	/** The server's session is up: what waited goes in first. */
	private static void insideUp() {
		synchronized (IN) {
			inside = 2;
			for (byte[] d : early)
				feed(d);
			early.clear();
		}
	}

	/** It ended during the session: the phone's next bytes ask again. */
	private static void insideDown() {
		synchronized (IN) {
			inside = 0;
		}
	}

	private static void insideReset() {
		synchronized (IN) {
			inside = 0;
			early.clear();
			inSeen = outSeen = false;
			if (pipe != null) pipe.getLooper().quit(); // a send blocked on a gone phone ends with it
			pipe = null;
		}
	}

	/** Under IN. */
	private static void feed(final byte[] d) {
		final b p = player;
		if (p == null) return;
		pipe().post(new Runnable() {
			@Override
			public void run() {
				try {
					IIap2Service s = p.nemIap2();
					boolean ok = s != null && s.Iap2SvcTransportReadDone(d, d.length);
					if (!inSeen || !ok) Yawl.log(SRC, "iAP2 from the phone inside CarPlay: " + d.length + " bytes, taken " + ok);
					inSeen = true;
				} catch (Throwable t) {
					Yawl.warn(SRC, "iAP2 into the server", t);
				}
			}
		});
	}

	/** Under IN. */
	private static Handler pipe() {
		if (pipe == null) {
			HandlerThread t = new HandlerThread("nemesis-cp-iap2");
			t.start();
			pipe = new Handler(t.getLooper());
		}
		return pipe;
	}

	/** The bytes of a note: its one byte-array item. */
	static byte[] blob(Iap2NotiMsg msg) {
		Iap2NotiMsg.Iap2ObjGroup g = msg == null ? null : msg.getItemGroup();
		for (int k = 0, n = g == null ? 0 : g.getItemCnt(); k < n; k++) {
			byte[] d = g.getObjItem(k).getItemByteArray();
			if (d != null && d.length > 0) return d;
		}
		return null;
	}

	/**
	 * The phone sends the same modes as last time. Stock has nothing to do then, but the screen may have gone to
	 * the car meanwhile and would never come back: the CarPlay screen closes, and the phone is asked for it
	 * again and again. So: the same only if the service agrees.
	 */
	public static boolean sameMode(CarPlayOwner screen) {
		try {
			DipoService s = DipoService.bC();
			i modes = s == null ? null : s.fM();
			if (modes == null || screen == null || modes.getScreen() == screen.getValue()) return true;
			Yawl.log(SRC, "same modes from the phone, but the service has screen " + modes.getScreen() + ": passing them on");
			return false;
		} catch (Throwable t) {
			return true;
		}
	}

	/**
	 * The CarPlay screen is about to open: not over YAWL Wireless's question popup, which would close and count
	 * as "no". The daemon shows it when the popup has its answer (command show).
	 */
	public static void startActivity(Context c, Intent intent) {
		if (popupOnTop(c)) {
			held = intent;
			try {
				Yawl.ev("dipo.held-behind-popup", "");
				Yawl.step(SRC, "CarPlay screen held: YAWL Wireless's popup is open");
			} catch (Throwable t) {
				// held either way
			}
			return;
		}
		held = null;
		c.startActivity(intent);
	}

	private static boolean popupOnTop(Context c) {
		try {
			ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
			List<ActivityManager.RunningTaskInfo> top = am.getRunningTasks(1);
			return top != null && !top.isEmpty() && top.get(0).topActivity != null
					&& POPUP.equals(top.get(0).topActivity.getClassName());
		} catch (Throwable t) {
			return false;
		}
	}

	/** The daemon's commands. */
	private static synchronized void listen() {
		if (listening) return;
		Context c = context();
		if (c == null) return;
		listening = true;
		Yawl.listen(c, new Yawl.Cmd() {
			@Override
			public void on(String what, Intent in) {
				if ("connect".equals(what)) connectNow(in.getStringExtra("id"));
				else if ("end".equals(what)) end(in.getStringExtra("addr"));
				else if ("show".equals(what)) showHeld();
				else if ("go".equals(what)) go();
				else if ("drop".equals(what)) drop();
			}
		});
	}

	/** connect [id]: ask the phone to start CarPlay over Wi-Fi now. */
	private static void connectNow(String id) {
		b p = player;
		String to = id != null ? id : controller != null ? controller : phone;
		if (p == null || to == null || !wireless(link) || session != null) {
			Yawl.ev("dipo.connect", "id=" + word(to) + " result=skipped session=" + word(session));
			return;
		}
		asked = to;
		stay = false;
		Yawl.step(SRC, "asking the phone to start CarPlay (" + to + ")");
		connect(p, to);
	}

	/** show: the CarPlay screen that was held behind the popup, if its session is still up. */
	private static void showHeld() {
		Intent i = held;
		held = null;
		Context c = context();
		boolean go = i != null && c != null && session != null;
		Yawl.ev("dipo.show", "result=" + (go ? "shown" : i == null ? "nothing-held" : "no-session"));
		if (go) c.startActivity(i);
	}

	/**
	 * end [addr]: end the CarPlay session (with addr: only that phone's). The iAP2 link stays; over
	 * Bluetooth the phone is not asked again until the daemon says connect or the link comes up anew,
	 * also when no session had started yet (a link that waits gives up waiting).
	 */
	private static void end(String addr) {
		final b p = player;
		String a = addr();
		if (addr != null && a != null && !addr.equalsIgnoreCase(a)) {
			Yawl.ev("dipo.end", "result=skipped addr=" + word(addr) + " session-addr=" + word(a));
			return;
		}
		stay = wireless(link);
		aaHolds = 0;
		if (session == null || p == null) {
			Yawl.ev("dipo.end", "result=no-session wait=" + (stay ? "off" : "-"));
			return;
		}
		ending = true;
		Yawl.step(SRC, "ending the CarPlay session (" + session + "; iAP2 stays)");
		work(new Runnable() {
			@Override
			public void run() {
				CarPlayService cp = p.nemCarPlay();
				Yawl.ev("dipo.end", "result=" + (cp == null ? "no-receiver" : String.valueOf(cp.disconnectCarPlay())));
			}
		});
	}

	private static void connect(final b p, final String id) {
		work(new Runnable() {
			@Override
			public void run() {
				CarPlayService cp = p.nemCarPlay();
				Yawl.ev("dipo.connect", "id=" + word(id) + " result="
						+ (cp == null ? "no-receiver" : String.valueOf(cp.connectCarPlay(id))));
			}
		});
	}

	/** go: Android Auto has ended; run the factory's CarPlay start again (it checks everything anew). */
	private static void go() {
		final b p = player;
		if (aaHolds == 0 || p == null || link == 0) {
			Yawl.ev("dipo.go", "result=skipped held=" + aaHolds + " link=" + link);
			return;
		}
		Yawl.step(SRC, "CarPlay start goes ahead (Android Auto ended)");
		Yawl.ev("dipo.go", "result=started");
		p.G().aG(); // main thread: the factory's own handler posts what follows
	}

	/** drop: the owner kept Android Auto; the held CarPlay start stays dropped, as the factory does. */
	private static void drop() {
		Yawl.ev("dipo.drop", "held=" + aaHolds);
		aaHolds = 0;
	}

	/** The phone's address for event lines: the link's, the factory's, else the session's device id. */
	private static String addr() {
		String a = phone != null ? phone : btAddr;
		return a != null ? a : sessionId;
	}

	/** The CarPlay library's calls can block: they run on our own thread, never a factory one. */
	private static synchronized void work(final Runnable r) {
		if (worker == null) {
			HandlerThread t = new HandlerThread("nemesis-dipo");
			t.start();
			worker = new Handler(t.getLooper());
		}
		worker.post(new Runnable() {
			@Override
			public void run() {
				try {
					r.run();
				} catch (Throwable t) {
					Yawl.warn(SRC, "worker", t);
				}
			}
		});
	}

	static Context context() {
		DipoService s = DipoService.bC();
		return s == null ? null : s.getApplicationContext();
	}

	private static boolean guidanceWanted() {
		return tbtOn() || Boolean.TRUE.equals(Yawl.addon(EV, "routeWanted", null));
	}

	private static boolean tbtOn() {
		return Yawl.on("tbt", false);
	}

	/** One phone at a time: a controller that is clearly another phone is not asked. */
	private static boolean mine(String id) {
		String ph = phone;
		return ph == null || !isMac(id) || id.equalsIgnoreCase(ph);
	}

	static boolean wireless(int comp) {
		return comp == BT_CARPLAY || comp == CARPLAY_CLIENT;
	}

	/** "AA:BB:CC:DD:EE:FF". */
	static boolean isMac(String s) {
		if (s == null || s.length() != 17) return false;
		for (int k = 0; k < 17; k++) {
			char c = s.charAt(k);
			if (k % 3 == 2 ? c != ':' : Character.digit(c, 16) < 0) return false;
		}
		return true;
	}

	private static String name(Object e) {
		return e instanceof Enum ? ((Enum<?>) e).name() : null;
	}

	/** One word for an event line. */
	static String word(String s) {
		return s == null || s.length() == 0 ? "-" : s.replace(' ', '_');
	}

	// CarPlay display size (switch cp.size): the car asks the iPhone for a smaller picture of the same shape and
	// shows it on the whole screen, as the CarPlay library does with any picture. Everything in it is bigger.

	/** The picture asked for, when picture() said so. */
	public static int width, height;
	private static float touchX = 1, touchY = 1;
	private static int made = FACTORY_SIZE;

	/** The CarPlay receiver is made for a screen of w x h pixels: true asks for a picture of width x height. */
	public static boolean picture(int w, int h) {
		try {
			touchX = touchY = 1;
			made = sizeWanted(Yawl.conf("cp.size", "factory"));
			if (made == FACTORY_SIZE) return false;
			width = shrunk(w, made);
			height = shrunk(h, made);
			touchX = width / (float) w;
			touchY = height / (float) h;
			Yawl.step(SRC, "CarPlay display size " + made + "%: the iPhone is asked for " + width + " x " + height + " pixels instead of " + w + " x " + h);
			return true;
		} catch (Throwable t) {
			Yawl.warn(SRC, "picture", t);
			touchX = touchY = 1;
			return false;
		}
	}

	/** A touch on the screen, in the picture's pixels. */
	public static float touchX(float x) {
		return x * touchX;
	}

	public static float touchY(float y) {
		return y * touchY;
	}

	/** A phone is about to start CarPlay: a receiver made for another size goes, and the factory's start makes a new one. */
	private static void newSize() {
		if (session != null || sizeWanted(Yawl.conf("cp.size", "factory")) == made) return;
		DipoService s = DipoService.bC();
		if (s != null) s.bP();
	}

	/** The size switch: a share from 101 to 150 (%); anything else is the factory's. */
	static int sizeWanted(String setting) {
		try {
			int p = setting == null ? FACTORY_SIZE : Integer.parseInt(setting.trim());
			return p > FACTORY_SIZE && p <= 150 ? p : FACTORY_SIZE;
		} catch (NumberFormatException e) {
			return FACTORY_SIZE;
		}
	}

	/** One side of the picture: the screen's divided by the share, to the nearest 16 pixels (what video is made of). */
	static int shrunk(int side, int pct) {
		return Math.round(side * 100f / pct / 16) * 16;
	}
}
