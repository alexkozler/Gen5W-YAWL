package com.yawl.hooks.dipo;

import android.app.ActivityManager;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.os.RemoteException;
import android.os.SystemClock;

import com.broadcom.bt.hfdevice.hfbtcm.HfDeviceBTCMManager;
import com.daudio.app.dipo.e.b;
import com.daudio.app.dipo.service.DipoService;
import com.daudio.app.dipo.service.i;
import com.daudio.app.dipo.telechips.CarPlayOwner;
import com.daudio.app.dipo.telechips.CarPlayService;
import com.yawl.hooks.Yawl;
import com.tcc.iap2.IIap2Listener;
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
	/** The factory's own check that a started CarPlay got its session (noSession). */
	private static final int CHECK = 15;
	/** A phone that takes the ask has its session within this time (0.5 to 2.6 s in the car logs). */
	private static final long ASK_MS = 3000;
	/** A decode failure asks for one key frame at most this often. */
	private static final long KEY_FRAME_GAP_MS = 2000;
	/** The notes that carry iAP2 bytes for inside CarPlay, and who listens for them. */
	private static final int NOTE_INSIDE = 81, TYPE_INSIDE = 2048;
	/** Who has the screen (CarPlayOwner): the iPhone. */
	private static final int SCREEN_PHONE = 1;
	/** A session over Wi-Fi: as the factory counts it, and in our words. */
	private static final int WIRELESS = 1;
	private static final String WIFI = "wireless";
	/** Phone bytes kept while the server's session starts (its first messages). */
	private static final int EARLY_MAX = 32;

	private static volatile int link; // the iAP2 component that is up: 0 none
	private static volatile boolean wirelessStart; // the last link to come up was not USB
	private static volatile String phone; // the wireless phone's Bluetooth address (the link's serial)
	private static volatile String sessionId; // the device id the CarPlay session gave
	private static final int FACTORY_SIZE = 100;
	private static volatile String session; // "wired", "wireless" or null
	private static volatile String controller; // the last phone the factory saw offering CarPlay on the network
	private static volatile String asked; // the phone asked to connect, once per appearance
	private static volatile long askedAt;
	private static volatile boolean nowPlaying; // we let Now Playing start on a wireless session
	private static volatile String picked; // the phone the owner last picked in the car, until a session starts
	static volatile boolean otherPlayed; // another source played since the last CarPlay session started
	static volatile boolean asStock; // that counts for the phone that starts now, as it does in stock
	private static volatile Intent held; // the CarPlay screen held behind YAWL Wireless's popup
	private static volatile boolean stay; // the daemon ended the session: no asking until it says connect
	private static volatile String btAddr; // the phone's Bluetooth address from its transport identifier
	private static volatile boolean ending; // our end command is under way: the next session end is the head unit's
	private static volatile int aaHolds; // CarPlay starts the factory refused because Android Auto is up
	private static volatile b player;
	private static volatile IIap2Listener downLater; // whose teardown waits for the session's end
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
		if (comp != USB && !wireless(comp)) return false;
		if (WIFI.equals(session)) return joins(p, comp, serial);
		if (comp == USB) {
			try {
				up(p, comp, null);
				toFront(null, "plugged in");
				Yawl.ev("dipo.iap2-up", "wired comp=1");
				Yawl.step(SRC, "iAP2 up over USB");
			} catch (Throwable t) {
				Yawl.warn(SRC, "iap2Up", t);
			}
			return true;
		}
		try {
			if (link == USB) {
				Yawl.ev("dipo.iap2-up", "wireless comp=" + comp + " id=" + word(serial) + " ignored=usb");
				return false; // a phone on USB has CarPlay: the Bluetooth link waits
			}
			up(p, comp, isMac(serial) ? serial.toUpperCase() : null);
			toFront(phone, null);
			Yawl.ev("dipo.iap2-up", "wireless comp=" + comp + " id=" + word(serial));
			Yawl.step(SRC, "iAP2 session on Bluetooth (" + serial + "): CarPlay starts once the phone answers and joins the Wi-Fi");
			return true;
		} catch (Throwable t) {
			Yawl.warn(SRC, "iap2Up", t);
			return false;
		}
	}

	/**
	 * An iAP2 link during a session over Wi-Fi: the phone's is back, moved inside CarPlay, or came with the cable. The
	 * session goes on as it is, with no new setup; stock would start CarPlay anew for the cable, and cut the USB port's
	 * power when no second session came.
	 */
	private static boolean joins(b p, int comp, String serial) {
		boolean setUp = downLater == null && link == 0; // only if the factory tore the last one down
		try {
			player = p;
			link = comp;
			if (comp == CARPLAY_CLIENT) insideUp();
			Yawl.ev("dipo.iap2-up", kind(comp) + " comp=" + comp + " id=" + word(serial) + " rejoin=1");
			Yawl.step(SRC, "iAP2 " + where(comp) + " joins the running session");
		} catch (Throwable t) {
			Yawl.warn(SRC, "joins", t);
		}
		return setUp;
	}

	private static String kind(int comp) {
		return wireless(comp) ? WIFI : "wired";
	}

	private static String where(int comp) {
		return comp == CARPLAY_CLIENT ? "inside CarPlay" : comp == USB ? "over USB" : "on Bluetooth";
	}

	private static void up(b p, int comp, String address) {
		player = p;
		link = comp;
		wirelessStart = wireless(comp);
		phone = address;
		sessionId = null;
		btAddr = null;
		asked = null;
		nowPlaying = false;
		stay = false;
		aaHolds = 0;
		downLater = null; // a new link sets up anew what that teardown would have
		DipoService s = DipoService.bC();
		if (s != null) s.d(CHECK); // an earlier start's check is not for this one
		listen();
	}

	/**
	 * An iAP2 link went: true keeps what it set up. The phone may close its iAP2 on Bluetooth once CarPlay runs
	 * over Wi-Fi, or lose the one over USB with the cable, and that must not end the session; the teardown then waits
	 * for the session's own end. A link that goes with no session running is torn down as stock.
	 */
	public static boolean iap2Down(Object from, int comp) {
		try {
			if ((wireless(comp) || comp == USB) && WIFI.equals(session)) {
				if (comp == link) link = 0;
				if (comp == CARPLAY_CLIENT) insideDown();
				else if (comp == USB) insideAnew();
				if (downLater == null) {
					downLater = (IIap2Listener) from;
					downComp = comp;
				}
				Yawl.ev("dipo.iap2-down", kind(comp) + " comp=" + comp + " held=1");
				Yawl.step(SRC, "iAP2 " + where(comp) + " ended; CarPlay goes on over Wi-Fi, the teardown waits for the session's end");
				return true;
			}
			if (comp != link) return false; // another component (digital audio, plain Bluetooth)
			link = 0; // phone stays for the session's end line
			asked = null;
			nowPlaying = false;
			aaHolds = 0;
			if (tbtOn()) Guidance.get().stop("the iAP2 link closed");
			Yawl.ev("dipo.iap2-down", kind(comp) + " comp=" + comp);
			Yawl.step(SRC, "iAP2 down (" + (wireless(comp) ? "Bluetooth" : "USB") + ")");
		} catch (Throwable t) {
			Yawl.warn(SRC, "iap2Down", t);
		}
		return false;
	}

	/** The teardown iap2Down held back: the factory's own, now that the session is over. */
	private static void downNow() {
		final IIap2Listener l = downLater;
		final int comp = downComp;
		downLater = null;
		if (l == null) return;
		work(new Runnable() {
			@Override
			public void run() {
				try {
					l.disconnected(comp);
				} catch (RemoteException e) {
					Yawl.warn(SRC, "down", e);
				}
			}
		});
	}

	/**
	 * CarPlay comes up on the screen by itself (switch cp.open) and goes on with its music (cp.play), as Android
	 * Auto does, for the phone that is the car's own choice (choice). Stock does so only when CarPlay was the last
	 * thing on the screen and the last to play, which it remembers: so it is told the first and may not forget the
	 * second (otherSound). What it does then is all its own: a call, the camera, the start-up notice and an owner
	 * busy elsewhere come first. It looks about a second from now, when the phone has said who it is. A phone on
	 * the cable is always the car's own choice (cable: that reason; addr null).
	 */
	private static void toFront(final String addr, final String cable) {
		work(new Runnable() {
			@Override
			public void run() {
				DipoService s = DipoService.bC();
				HfDeviceBTCMManager m = s == null || addr == null ? null : HfDeviceBTCMManager.setInstance(s);
				String why = m == null ? cable : choice(addr, m.IbtcmGetAutoConnectionPriorityOrder(),
						address(m.IbtcmGetConnectedDevice1()), address(m.IbtcmGetConnectedDevice2()), picked);
				if (s != null) music(s, why != null);
				if (s == null || m == null && cable == null) return;
				if (why == null) Yawl.step(SRC, "CarPlay waits to be opened: another phone comes first");
				else if (Yawl.on("cp.open", true)) {
					s.B(true);
					Yawl.step(SRC, "CarPlay opens by itself: " + why);
				}
			}
		});
	}

	/** A phone starts CarPlay: its music goes on if CarPlay had the sound last; own: whatever played since. */
	private static void music(DipoService s, boolean own) {
		asStock = !own;
		if (forgets(Yawl.on("cp.play", true))) s.C(false);
		else if (own && s.fp()) Yawl.step(SRC, "CarPlay had the sound last: the iPhone may go on with its music");
	}

	/**
	 * Stock is about to note who has the sound (C); true: the note stays as it is. That is when another source plays
	 * while no CarPlay runs: stock forgets then that CarPlay had the sound, so that the music went on after a short
	 * break only. The iPhone needs no play command: told that the sound is its own, it goes on by itself. If the owner
	 * chose another source while CarPlay ran, stock has noted that and it stays so.
	 */
	public static boolean otherSound(DipoService s, boolean carPlay) {
		try {
			if (carPlay || s.er()) return false;
			otherPlayed = true;
			return !forgets(Yawl.on("cp.play", true));
		} catch (Throwable t) {
			Yawl.warn(SRC, "otherSound", t);
			return false;
		}
	}

	static boolean forgets(boolean play) {
		return otherPlayed && (asStock || !play);
	}

	/** The owner picked this phone in the car: its CarPlay opens by itself, also when its iAP2 is up already. */
	private static void picked(String addr) {
		picked = addr;
		if (addr != null && addr.equalsIgnoreCase(phone) && session == null) toFront(phone, null);
	}

	/**
	 * Why this phone's CarPlay may open by itself, or null: the first one in Device Connections (order: addresses
	 * with ";" between them), picked in the car, or with no other phone on Bluetooth (one, two: those that are).
	 */
	static String choice(String addr, String order, String one, String two, String picked) {
		if (order != null && order.regionMatches(true, 0, addr, 0, addr.length())) return "the first phone in Device Connections";
		if (addr.equalsIgnoreCase(picked)) return "picked in the car";
		boolean alone = (one == null || one.equalsIgnoreCase(addr)) && (two == null || two.equalsIgnoreCase(addr));
		return alone ? "no other phone is connected" : null;
	}

	private static String address(BluetoothDevice d) {
		return d == null ? null : d.getAddress();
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
			Yawl.ev("dipo.transport-id", "bt=" + word(bt) + " usb=" + word(usb));
			if (link == USB && WIFI.equals(session)) {
				if (bt != null && bt.equalsIgnoreCase(addr())) services(); // the session's own phone, not another one that charges
			} else {
				if (bt != null && bt.length() > 0) btAddr = bt;
				Format.who(); // on the cable the car learns only here which iPhone it is
			}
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
	 * The reason Bluetooth gets with "CarPlay runs": 1 over Wi-Fi, where our hook there (bt.Others) keeps the other
	 * phones connected (an iPhone on the cable may pick Wi-Fi too); 0 on USB, as stock, and nothing else changes with it.
	 */
	public static int reason() {
		return wirelessStart || WIFI.equals(session) ? WIRELESS : 0;
	}

	/**
	 * CarPlay was started and no session came in time. Over Wi-Fi the phone may still be joining the
	 * hotspot, so the daemon decides what to do instead of the stock reset and error, which are for the cable. True
	 * skips the stock handling.
	 */
	public static boolean noSession() {
		try {
			if (session != null) return true; // it started meanwhile
			if (!wirelessStart) {
				Yawl.ev("dipo.no-session", "wired");
				return false;
			}
			if (link == 0) return true; // the phone is gone again
			if (justAsked()) return true;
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
			if (!go && link != 0) { // without iAP2: once it is up (iap2Note)
				go = true;
				nowPlaying = true;
				Yawl.step(SRC, "Now Playing and call state on, from the iAP2 " + where(link));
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

	/** The screen is the iPhone's: it sends its picture. Takes the service's lock. */
	static boolean onScreen() {
		DipoService s = DipoService.bC();
		i modes = s == null ? null : s.fM();
		return modes != null && modes.getScreen() == SCREEN_PHONE;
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
			Format.lines();
			int what = m.arg1;
			if (what == 0) {
				boolean again = WIFI.equals(session) && link != 0;
				Yawl.ev("dipo.iap2-accepted", kind(link) + (again ? " rejoin=1" : ""));
				Yawl.step(SRC, "the phone identified itself (iAP2)" + (again ? " during a session: no new start" : ""));
				if (!again) {
					renew();
					Format.start();
					return false;
				}
				if (link != USB) services(); // on the cable it may be another phone: it says next who it is (phoneId)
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

	/** The running session's iAP2 is there again: Now Playing, call state and route guidance are asked for anew (startServices). */
	private static void services() {
		final b p = player;
		if (p == null) return;
		work(new Runnable() {
			@Override
			public void run() {
				p.e(WIRELESS);
			}
		});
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
			String w = "Wireless".equals(name(transport)) ? WIFI : "wired";
			session = w;
			asked = null;
			picked = null;
			otherPlayed = asStock = false; // from here on stock notes who has the sound
			ending = false;
			aaHolds = 0;
			insideReset();
			Yawl.ev("dipo.session-started", "via=" + w + " addr=" + word(addr()));
			Yawl.step(SRC, "CarPlay session started (" + w + ")");
			Format.began();
		} catch (Throwable t) {
			Yawl.warn(SRC, "sessionStarted", t);
		}
	}

	/** A session ended. */
	public static void sessionEnded(Object transport) {
		try {
			String w = "Wireless".equals(name(transport)) ? WIFI : "wired";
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
			Format.ended(false, "phone".equals(by));
			downNow();
		} catch (Throwable t) {
			Yawl.warn(SRC, "sessionEnded", t);
		}
	}

	/** A session failed to start: the daemon has the phone asked once more. */
	public static void sessionFailed() {
		try {
			asked = null;
			Yawl.ev("dipo.session-failed", "via=" + kind(link) + " addr=" + word(addr()));
			Yawl.step(SRC, "CarPlay session failed");
			Format.ended(true, true);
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
	 * A phone wants CarPlay while Android Auto is connected, which stock drops without a word. On Wi-Fi it just
	 * waits: it is not asked, and the daemon closes its channel until Android Auto is over or the phone is picked
	 * in the car. For one on the cable YAWL Wireless asks the owner (daemon: ask); on yes it ends Android Auto
	 * and sends go, which starts CarPlay after all; on no, drop.
	 */
	public static void aaHeld() {
		try {
			if (wireless(link)) {
				stay = true;
				Yawl.ev("dipo.gives-way", "addr=" + word(addr()));
				Yawl.step(SRC, "CarPlay waits: Android Auto runs");
				return;
			}
			if (link == 0) return; // it is gone again: nobody to ask about
			int n = ++aaHolds;
			Yawl.ev("dipo.wired-start", "aa=1 via=wired addr=" + word(addr()) + " again=" + (n > 1 ? 1 : 0));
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
			boolean keep = WIFI.equals(session) || wireless(link);
			Yawl.ev("dipo.bt-kept", "id=" + word(id) + " kept=" + (keep ? 1 : 0));
			if (keep) Yawl.step(SRC, "the phone asked the car to drop Bluetooth: kept up for wireless CarPlay");
			return keep;
		} catch (Throwable t) {
			return false;
		}
	}

	/**
	 * The app is up and about to listen to the iAP2 server: from here on it can start CarPlay. It listens for
	 * the iAP2 bytes that go inside CarPlay too.
	 */
	public static int ready(b p, int types) {
		try {
			player = p;
			listen();
		} catch (Throwable t) {
			Yawl.warn(SRC, "ready", t);
		}
		return types | TYPE_INSIDE;
	}

	/**
	 * The phone's iAP2 bytes inside the CarPlay connection. The first ones ask the daemon for
	 * the server's session (it starts it with the phone's address); until it is up, they wait
	 * here.
	 */
	public static void iapIn(byte[] b, int n) {
		try {
			if (b == null || n <= 0 || !WIFI.equals(session)) return;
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
			if (d == null || p == null || !WIFI.equals(session)) return true;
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

	/** The cable is out: what the phone sent inside CarPlay meanwhile is too old to answer now. */
	private static void insideAnew() {
		synchronized (IN) {
			inside = 0;
			early.clear();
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
				else if ("picked".equals(what)) picked(in.getStringExtra("addr"));
				else if ("end".equals(what)) end(in.getStringExtra("addr"), "1".equals(in.getStringExtra("start")));
				else if ("show".equals(what)) showHeld();
				else if ("go".equals(what)) go();
				else if ("drop".equals(what)) drop();
				else if ("replug".equals(what)) replug();
			}
		});
	}

	/** connect [id]: ask the phone to start CarPlay over Wi-Fi now. */
	private static void connectNow(String id) {
		b p = player;
		String to = id != null ? id : controller != null ? controller : phone;
		if (p == null || to == null || !wireless(link) || session != null || justAsked()) {
			Yawl.ev("dipo.connect", "id=" + word(to) + " result=skipped session=" + word(session));
			return;
		}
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
	 * also when no session had started yet (a link that waits gives up waiting). start=1: only a start; a session
	 * that came up in the same moment stays.
	 */
	private static void end(String addr, boolean startOnly) {
		final b p = player;
		String a = addr();
		if (addr != null && addr.length() > 0 && a != null && !addr.equalsIgnoreCase(a)) {
			Yawl.ev("dipo.end", "result=skipped addr=" + word(addr) + " session-addr=" + word(a));
			return;
		}
		if (startOnly && session != null) {
			Yawl.ev("dipo.end", "result=skipped session=" + session);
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

	/** The phone was asked a moment ago: no second ask, and the factory's check looks again when that one had its time. */
	private static boolean justAsked() {
		if (asked == null || SystemClock.elapsedRealtime() - askedAt >= ASK_MS) return false;
		DipoService s = DipoService.bC();
		if (s != null) s.b(CHECK, ASK_MS);
		return true;
	}

	/**
	 * Asks the phone to start CarPlay. One that is not on the network yet hears nothing of it: the factory then only
	 * announces the car there anew, and the phone is asked when it appears (controllerSeen).
	 */
	private static void connect(final b p, final String id) {
		final boolean seen = controller != null && mine(controller);
		if (seen) {
			asked = id;
			askedAt = SystemClock.elapsedRealtime();
		}
		work(new Runnable() {
			@Override
			public void run() {
				CarPlayService cp = p.nemCarPlay();
				Yawl.ev("dipo.connect", "id=" + word(id) + " result="
						+ (cp == null ? "no-receiver" : String.valueOf(cp.connectCarPlay(id))) + (seen ? "" : " seen=0"));
			}
		});
	}

	/**
	 * replug: the USB port's power goes off and on again, to the iPhone as if the cable had been pulled and plugged
	 * in. The factory starts CarPlay again in this way after an emergency call, or when the car is switched on.
	 */
	private static void replug() {
		DipoService s = DipoService.bC();
		boolean go = s != null && link == USB;
		if (go) s.F(true); // off; its own message puts the power on 50 ms later
		Yawl.ev("dipo.replug", "result=" + (go ? "asked" : "skipped link=" + link));
		if (go) Yawl.step(SRC, "USB power off and on: CarPlay starts anew");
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
	static String addr() {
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
		return Yawl.on("tbt", true);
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

	// The driver's side (setting drive.side) and CarPlay's display size (cp.size). The iPhone hears of both only from a
	// new receiver, so one made for other settings goes when a phone comes.

	private static String madeSide = "car";

	/** The CarPlay receiver is made: does the driver sit on the right? car: what the car says. */
	public static boolean rightHand(boolean car) {
		try {
			madeSide = Yawl.conf("drive.side", "car");
			boolean right = rightHand(madeSide, car);
			if (right != car) Yawl.step(SRC, "the iPhone is told that the driver sits on the " + madeSide + ", as set; the car says otherwise");
			return right;
		} catch (Throwable t) {
			Yawl.warn(SRC, "driver's side", t);
			return car;
		}
	}

	static boolean rightHand(String want, boolean car) {
		return "right".equals(want) || car && !"left".equals(want);
	}

	// The size: the car asks the iPhone for a smaller picture of the same shape and shows it on the whole screen, as the
	// CarPlay library does with any picture. The higher the share, the smaller the iPhone's icons and text come out in the car.

	/** The picture asked for, when picture() said so. */
	public static int width, height;
	private static float touchX = 1, touchY = 1;
	private static int made = FACTORY_SIZE;

	/** The CarPlay receiver is made for a screen of w x h pixels: true asks for a picture of width x height. */
	public static boolean picture(int w, int h) {
		try {
			Format.start();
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

	/** A phone is about to start CarPlay: a receiver made for other settings goes, and the factory's start makes a new one. */
	private static void renew() {
		if (session != null || sizeWanted(Yawl.conf("cp.size", "factory")) == made && madeSide.equals(Yawl.conf("drive.side", "car"))) return;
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
