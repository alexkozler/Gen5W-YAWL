package com.yawl.wireless.daemon;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The phone connections: what the patched factory apps report, and what they are told to do.
 * Every decision about more than one app lives here, made when an event arrives; a hook only says
 * what its app just did and carries out commands. No timers: each old wait or repeat is a rule on
 * the event it stood in for, with a small budget where a retry could loop.
 *
 * Events arrive as "<app>.<event> <args>" (bt, iap2, proj, gpm, dipo, navi) on the core thread; the
 * rule numbers (B6, P3 ...) only name the rules, here and in the tests. Pure logic: tested on the PC.
 *
 * Bluetooth: all of it comes from our hook in the iAP2 server: the links and profiles ("bt.acl-*",
 * "bt.hf", "bt.media", "bt.power") from the factory's broadcasts it hears, the CarPlay channel and its
 * iAP2 session ("bt.spp-*", "bt.iap2-*") from the server itself, which owns that channel. Channel commands go to the server,
 * profile commands to the projection app, which has the factory's connection manager.
 */
final class Link {
	/** Where commands go and who hears that the state changed. */
	interface Out {
		void cmd(String pkg, String what, String... kv);

		void changed();

		/** The last phone with CarPlay: kept for the next start. */
		void carPlayPhone(String addr);

		/** CarPlay is to come over the cable: the hotspot stays closed to it until told otherwise. */
		void cableOnly(boolean on);
	}

	static final String IAP2 = "com.tcc.iap2server";
	static final String PROJ = "com.daudio.app.phoneprojection";
	static final String DIPO = "com.daudio.app.dipo";
	static final String GPM = "com.google.android.projection.sink";
	static final String BT = "com.android.bluetooth";
	/** Stands in for the address of a phone on the cable that the car does not know from Bluetooth (yet). */
	static final String CABLE = "USB";
	private static final String TAG = "link";

	/** One phone, as the iAP2 server and the projection app report it. */
	static final class Phone {
		final String addr;
		String name = ""; // as Bluetooth has it; "" not known
		boolean acl, left, spp, iap2;
		boolean cp; // Bluetooth lists the CarPlay service among the phone's services
		String said; // the last timeline line about that
		boolean opening; // its CarPlay channel was asked for, no answer yet
		int hf, media; // profile states: 0 off, 1 connecting, 2 on, 3 disconnecting
		boolean cpHold; // CarPlay waits: the user ended it on the head unit (B6)
		boolean aaHold; // Android Auto waits (P3)
		boolean aaFailed; // its Android Auto did not come up on this Bluetooth link: nobody asked for another try
		boolean userEnded; // the running session was ended by the user
		boolean waiting; // the CarPlay app has this phone's wireless iAP2 link, no session yet
		boolean inside; // its iAP2 was asked inside the CarPlay connection, this session
		boolean coming; // it told the car who it is on this iAP2 link: next it joins the hotspot
		boolean anew; // its channel is being closed to open again
		int insideAsks, channelsAnew; // budgets: per CarPlay session, per Bluetooth connection
		int sppAsks, restarts, hfAsks, musicAsks, connectAsks, connectErrors; // budgets, reset when their link starts
		int noReply; // the iAP2 library's waits for this phone with no answer, this session
		boolean hfRescued;

		Phone(String addr) {
			this.addr = addr;
		}
	}

	/** What a session runs with, as the hooks in its app say; "" what is not known (yet). For the app's Status page. */
	static final class Runs {
		/** Android Auto: the version the phone was asked for ("" the factory library's own), the one it answered with, and the newer one it turned down before. */
		final String asked, answered, refused;
		/** The picture's format, 264 or 265. */
		String picture = "";
		/** 264 with the H.265 switch on: "version" too old a one, "phone" it went wrong with this one, "car" our part or the decoder is not there, "picked" by the phone. */
		String not = "";

		Runs(String asked, String answered, String refused) {
			this.asked = asked;
			this.answered = answered;
			this.refused = refused;
		}

		private void picture(Args a) {
			picture = a.k("is");
			not = a.k("not");
		}

		@Override
		public String toString() {
			return asked + ' ' + answered + ' ' + refused + ' ' + picture + ' ' + not;
		}
	}

	/** The projection app's word on a phone Bluetooth connects: broken off, or it did not answer. */
	private static final int CALL_OVER = 5, NO_ANSWER = 6;
	/** The library's one-second waits for a silent phone before its CarPlay channel is closed. */
	static final int NO_REPLY = 30;

	private final Out out;
	private final Map<String, Phone> phones = new HashMap<String, Phone>();
	private final Set<String> aaPhones = new HashSet<String>(); // phones seen in an AA session since start
	private String cp, cpVia, aa, aaVia; // running sessions: phone, "usb" or "wifi"
	private Runs cpRuns = new Runs("", "", ""), aaRuns = new Runs("", "", ""); // of those sessions; Android Auto's from the phone's first answer on
	private String aaSerial = ""; // the USB serial number of the phone with Android Auto on the cable
	private String btKnows = ""; // the phone wireless Android Auto starts or runs on, as Bluetooth was told (B26)
	private String lastCp; // the last phone with iAP2 over Bluetooth
	private String cpPhone; // the last CarPlay phone, also from before this start
	private String nextAddr, nextSerial; // P5: the phone picked in the car, until a session starts or it leaves
	private String gaveWay; // P5: the Android Auto phone that ended for it, held until then
	private boolean carOff, allHeld, usbIap2, profileSwitched, forgetAfter;
	private String cabled; // the iPhone on the cable, once it has said who it is
	private boolean joined; // it was plugged in while CarPlay ran over Wi-Fi: nothing was started for it
	private String cabledAa, cabledSerial = ""; // the phone with wireless Android Auto was plugged in too
	private String toCable; // B29: the phone on its way from Wi-Fi to the cable
	private boolean cableUp; // B29: its start over the cable is under way
	private boolean goAfterAa; // P6: the owner chose CarPlay: start it once Android Auto has ended
	private String guiding = ""; // the app that has the phone's route on the cluster: "dipo", "gpm" or none
	private int over; // how many routes the phones' apps took off the cluster
	private boolean unsaid; // Android Auto shows a route, and the car never said that it is connected
	private String again; // "Reconnect now": the phone whose session is ended to start anew
	private int onWifi; // phones on the hotspot, as last heard
	private int joins; // B14 budget per car-on
	private boolean called; // B14: Bluetooth was asked for the phone that joined
	private String calling; // B27: the picked phone Bluetooth connects, until it is there or does not answer
	private boolean hotspotOn, hotspotOff; // the projection hotspot, as last heard; at first neither
	private String noHotspot; // B28, B31: the phone whose wireless CarPlay or Android Auto had no hotspot to run on

	Link(Out out) {
		this.out = out;
	}

	Phone phone(String addr) {
		Phone p = phones.get(addr);
		if (p == null) phones.put(addr, p = new Phone(addr));
		return p;
	}

	/** At start: a phone that offered CarPlay before, the last one last. Bluetooth has no service list for it yet. */
	void known(String addr) {
		cpPhone = id(addr);
		phone(cpPhone).cp = true;
	}

	private void offersCarPlay(Phone p) {
		if (p.cp) return;
		p.cp = true;
		carPlayPhone(p);
	}

	private void carPlayPhone(Phone p) {
		if (!p.cp || p.addr.equals(cpPhone) || p.addr.equals(CABLE)) return;
		cpPhone = p.addr;
		out.carPlayPhone(p.addr);
	}

	void on(String event, String args) {
		Lg.d(TAG, event + (args.length() > 0 ? " " + args : ""));
		Args a = new Args(args);
		String before = shown();
		String app = event.substring(0, event.indexOf('.')), what = event.substring(app.length() + 1);
		if (what.equals("guidance")) {
			if (a.w(0).equals("on")) {
				guiding = app;
			} else {
				if (guiding.equals(app)) guiding = "";
				over++;
			}
			boolean known = !guiding.equals("gpm") || running();
			if (!known && !unsaid) Lg.step("link", "Android Auto shows a route, but the car has not said it is connected: the route counts");
			unsaid = !known;
			out.changed();
			return;
		}
		if (app.equals("bt")) bt(what, a);
		else if (app.equals("iap2")) iap2(what, a);
		else if (app.equals("proj")) proj(what, a);
		else if (app.equals("dipo")) dipo(what, a);
		else if (app.equals("gpm")) gpm(what, a);
		if (what.equals("version")) aaRuns = new Runs(a.k("asked"), a.k("phone"), a.k("refused"));
		else if (what.equals("picture")) (app.equals("dipo") ? cpRuns : aaRuns).picture(a);
		if (what.equals("no-picture") && running() && app.equals(cp != null ? "dipo" : "gpm")) noPicture();
		if (!shown().equals(before)) out.changed();
	}

	/** All of it that others see. */
	private String shown() {
		return state() + guidance() + phoneName() + runs() + cableToo();
	}

	/**
	 * Android is up: commands before this were not sent (the apps cannot take them yet), but the
	 * phones' events were kept. A CarPlay phone that connected early gets its channel now.
	 */
	void booted() {
		for (Phone p : phones.values()) {
			p.opening = false;
			p.sppAsks = 0;
			if (linked(p)) openChannel(p, false, "Android is up");
		}
		joins = 0;
		called = false;
		if (onWifi > 0) bluetoothBack();
		tellBluetooth(""); // also for a daemon that was started again: Bluetooth may know more than it does
	}

	/** The car's hotspot has n phones on it (from the factory's broadcast; -1 not known). */
	void station(int n) {
		if (n >= 0 && n != onWifi) {
			onWifi = n;
			Lg.step("link", n == 0 ? "no phone on the hotspot" : n == 1 ? "a phone is on the hotspot" : n + " phones are on the hotspot");
		}
		if (n == 0) called = false;
		if (n == 0 && unsaid) {
			unsaid = false;
			out.changed();
		}
		if (n > 0) bluetoothBack();
	}

	/**
	 * The projection hotspot came up or went. B28: the car starts Android Auto again by itself once, three seconds after
	 * the link broke, and an iPhone is told of a network that is not there: with no hotspot nothing comes of either. The
	 * phone it was for starts when the hotspot is up; the car says so once it has its address too.
	 */
	void hotspot(boolean up) {
		hotspotOn = up;
		hotspotOff = !up;
		if (up) startMissed();
		else if (!running()) for (Phone p : phones.values()) if (p.waiting && p.coming) missesHotspot(p.addr);
	}

	private void startMissed() {
		if (noHotspot == null) return;
		Phone p = phone(noHotspot);
		noHotspot = null;
		if (running() || nextAddr != null || carOff || !linked(p)) return;
		if (iPhone(p)) {
			if (p.cpHold || p.addr.equals(cabled)) return;
			p.channelsAnew = 0;
			start(p, true, "", "the hotspot is there");
		} else if (!p.aaHold) {
			p.aaFailed = false;
			send(GPM, "start", p.addr, "the hotspot is there");
		}
	}

	/**
	 * B31: a phone was ready for Android Auto before the hotspot was, as after a slow start, and the car forgot it. It gets
	 * its start with the hotspot, which may have come in the meantime; a phone that waits for that already goes first.
	 */
	private void early(String addr) {
		if (carOff) return;
		if (noHotspot == null || !linked(phone(noHotspot))) noHotspot = addr;
		if (hotspotOn) startMissed();
	}

	/** B28: this phone's session ended, or was to start, with the hotspot off. */
	private void missesHotspot(String addr) {
		if (hotspotOff && !carOff) noHotspot = addr;
	}

	/** Another phone was asked for since. */
	private void askedFor(String addr) {
		if (!addr.equals(noHotspot)) noHotspot = null;
	}

	/**
	 * The hotspot gave a phone an address. Said at once, where the factory's broadcast (station) waits behind
	 * Android's start-up work, nine seconds in one car log.
	 */
	void leased() {
		bluetoothBack();
	}

	/**
	 * B14: a phone is on the hotspot and none on Bluetooth: the car calls the CarPlay phone, also the one kept from
	 * before this start. Once a join, again when Bluetooth refused, three times per car-on.
	 */
	private void bluetoothBack() {
		if (cpPhone == null || called || joins >= 3 || carOff || running() || phone(cpPhone).cpHold) return;
		for (Phone p : phones.values()) if (linked(p)) return;
		called = true;
		joins++;
		send(PROJ, "bt-connect", cpPhone, "phone on the hotspot without Bluetooth");
	}

	private void bt(String what, Args a) {
		if (what.equals("power")) {
			power(a.w(0));
			return;
		}
		if (what.equals("iap2-gone")) {
			// the iAP2 server (re)started with no channel and no holds: holds again, then the channels
			for (Phone p : phones.values()) {
				p.spp = p.iap2 = p.opening = false;
				p.sppAsks = 0;
				if (p.cpHold) out.cmd(IAP2, "hold", "addr", p.addr);
				if (p.inside) {
					p.inside = false;
					moveInside(p, "the iAP2 server started");
				}
				if (linked(p)) openChannel(p, false, "the iAP2 server started");
			}
			return;
		}
		if (what.equals("cmd")) { // a command's answer: the events that follow say what changed
			boolean ok = !a.k("ok").equals("0");
			if (a.w(0).equals("bt-connect") && !ok) {
				called = false;
			} else if (a.w(0).equals("bt-pick")) {
				Phone p = phone(id(a.w(1)));
				if (!ok) notReached(p, "busy");
				else if (!linked(p)) calling = p.addr;
			}
			return;
		}
		String addr = id(a.w(0));
		if (addr.length() == 0) return;
		Phone p = phone(addr);
		if (a.k("cp").equals("1")) offersCarPlay(p);
		if (what.equals("acl-up")) {
			p.acl = true;
			called = false;
			if (addr.equals(calling)) calling = null;
			Lg.step("link", addr + " connected on Bluetooth" + (p.cp ? " (offers CarPlay)"
					: a.k("cp").equals("?") ? " (what it offers is not known yet)" : ""));
			p.sppAsks = p.channelsAnew = 0;
			if (p.left && p.cpHold) hold(p, false, "came back"); // B6: the phone left and came back
			p.left = false;
			openChannel(p, false, "CarPlay phone connected"); // the factory's own open on connect is gone
		} else if (what.equals("services")) {
			// Bluetooth has the phone's service list now (on the first connection after a restart it comes late)
			String offer = addr + (p.cp ? " offers CarPlay" : " does not offer CarPlay");
			if (!offer.equals(p.said)) Lg.step("link", p.said = offer); // the car can read these lists every few seconds
			if (linked(p)) openChannel(p, false, "CarPlay phone connected");
		} else if (what.equals("acl-down")) {
			Lg.step("link", addr + " left Bluetooth");
			p.anew = false;
			p.acl = p.spp = p.iap2 = false;
			p.hf = p.media = 0;
			p.left = true;
			if (addr.equals(noHotspot)) noHotspot = null; // back on Bluetooth it starts as ever
			if (addr.equals(toCable) && !cableUp && !usbIap2) cableOver("it left"); // an iPhone on the cable leaves Bluetooth
			if (addr.equals(nextAddr)) {
				pickOver();
				nextInLine(p);
			}
		} else if (what.equals("hf") || what.equals("media")) {
			int s = num(a.w(1));
			if (what.equals("hf")) {
				p.hf = s;
				p.aaFailed = false;
			} else {
				p.media = s;
			}
			if (s != 2) return;
			openChannel(p, false, "open the CarPlay channel");
			musicOff(p);
			// B21: another phone took hands-free from the Android Auto phone
			if (what.equals("hf") && aa != null && !aa.equals(p.addr) && (p.cpHold || misses(phone(aa)))) {
				send(PROJ, "hf-off", p.addr, "hands-free stays with the Android Auto phone");
				if (phone(aa).hf == 0) askHandsFree(phone(aa));
			}
		} else if (what.equals("spp-up")) {
			p.spp = true;
			p.opening = false;
			p.restarts = 0;
			p.noReply = 0;
			p.hfRescued = false;
		} else if (what.equals("spp-fail")) {
			p.opening = false;
			openChannel(p, false, "the CarPlay channel once more"); // B13: within its budget
		} else if (what.equals("spp-down")) {
			p.spp = p.iap2 = p.opening = false;
			if (p.anew) {
				p.anew = false;
				p.sppAsks = 0;
				openChannel(p, false, "a fresh start for CarPlay");
				return;
			}
			// B18: the channel went before CarPlay started: the CarPlay app stops waiting for it
			if (p.waiting && !p.addr.equals(cp)) send(DIPO, "end", p.addr, "CarPlay channel closed before a session", "start", "1");
		} else if (what.equals("iap2-up")) {
			p.iap2 = true;
			p.noReply = 0;
			lastCp = addr;
		} else if (what.equals("iap2-down") || what.equals("iap2-fail")) {
			p.iap2 = false;
			if (!p.anew) rescueHandsFree(p);
		} else if (what.equals("cp-iap2-down") || what.equals("cp-iap2-fail")) {
			p.inside = false;
			moveInside(p, "once more");
		}
	}

	/** Android Auto runs on this phone and the car could have its hands-free, but does not. */
	private boolean misses(Phone p) {
		return p.hf == 0 && !p.left && p.hfAsks < 3 && cp == null && !p.addr.equals(CABLE);
	}

	/**
	 * Wireless CarPlay runs: the phone's iAP2 goes on inside that connection, and the car opens it (the
	 * phone waits for the car's first bytes; until then it keeps its music). Up to three times a session. An iPhone on
	 * the cable has its iAP2 there.
	 */
	private void moveInside(Phone p, String why) {
		if (!p.addr.equals(cp) || p.inside || p.insideAsks >= 3 || usbIap2) return;
		p.inside = true;
		p.insideAsks++;
		send(IAP2, "cp-link", p.addr, why);
	}

	private void iap2(String what, Args a) {
		String comp = a.k("comp");
		boolean usb = comp.equals("1") || comp.equals("2");
		if (what.equals("start") && usb) {
			usbIap2 = a.k("ok").equals("1") || a.k("ok").length() == 0;
			if (usbIap2 && toCable != null && phone(toCable).cpHold) {
				cableUp = true;
				out.cableOnly(true); // the iPhone takes Wi-Fi if it finds CarPlay there
			}
		} else if (what.equals("end") && usb) {
			unplugged();
		}
		Phone p = lastCp != null ? phone(lastCp) : null;
		if (p == null || usb || !p.spp) return;
		if (what.equals("auth-failed") && p.restarts < 1) {
			// B12: the phone's authentication failed: one fresh session on the same channel
			p.restarts++;
			send(IAP2, "iap2-restart", p.addr, "authentication failed");
		} else if (what.equals("up")) {
			p.noReply = 0;
		} else if (what.equals("no-reply") && comp.equals("4") && ++p.noReply == NO_REPLY) {
			// the library waits for the phone a second at a time, forever: after NO_REPLY the channel goes
			send(IAP2, "link-end", p.addr, "the phone did not answer on the CarPlay channel");
		} else if (what.equals("carplay") && a.k("status").equals("0")) {
			rescueHandsFree(p);
		}
	}

	/** The iPhone's cable is out, or the car cut its power. */
	private void unplugged() {
		usbIap2 = joined = false;
		cabled = null;
		if (toCable != null && (cableUp || toCable.equals(cp))) cableOver("the cable is out");
		if (cp == null || !"wifi".equals(cpVia)) return;
		Phone p = phone(cp);
		p.inside = false;
		p.insideAsks = 0;
		moveInside(p, "the cable is out, CarPlay goes on over Wi-Fi");
	}

	private void gpm(String what, Args a) {
		if (what.equals("start") && a.k("ok").equals("0")) { // B28: the phone's data link is not there: the way that opens it
			send(PROJ, "connect", id(a.k("addr")), "it has no data link to the car", "serial", "");
		} else if (what.equals("cable")) {
			// the phone that runs Android Auto over Wi-Fi was plugged in; or no phone is on the cable any more
			boolean on = a.k("on").equals("1") && aa != null && a.k("serial").length() > 0;
			cabledAa = on ? aa : null;
			cabledSerial = on ? a.k("serial") : "";
			if (!on && toCable != null && toCable.equals(aa)) cableOver("the cable is out");
		} else if (what.equals("iphone") && toCable != null && phone(toCable).cpHold) {
			cableOver("it is on the cable, but does not offer CarPlay there");
		}
	}

	private void proj(String what, Args a) {
		String addr = id(a.k("addr"));
		if (what.equals("up")) {
			// the app keeps holds in memory only: say them again
			if (allHeld) send(PROJ, "hold", "*", null, "on", "1");
			for (Phone p : phones.values()) if (p.aaHold) send(PROJ, "hold", p.addr, null, "on", "1");
			aaOver(); // it says no end of a start any more
		} else if (what.equals("status")) {
			int s = num(a.k("status"));
			boolean isCp = a.k("type").equals("cp");
			if (a.k("via").equals("usb")) {
				addr = cable(addr, s == 3, isCp ? cp : aa, isCp ? cpVia : aaVia);
				if (!isCp && s == 3) aaSerial = a.k("serial").equals("-") ? "" : a.k("serial");
			}
			String name = a.k("name");
			if (addr.length() > 0 && name.length() > 0 && !name.equals("-")) phone(addr).name = name.replace('_', ' ');
			status(addr, a.k("type"), a.k("via"), s);
		} else if (addr.length() == 0) {
			return; // the rest are about one phone
		} else if (what.equals("early")) {
			early(addr);
		} else if (what.equals("user-ended")) {
			userEnded(phone(addr), a.k("type"), a.k("via"));
		} else if (what.equals("bt")) {
			int s = num(a.k("state"));
			if (addr.equals(calling) && s == CALL_OVER) calling = null;
			else if (addr.equals(calling) && s == NO_ANSWER) notReached(phone(addr), "away");
			handsFree(phone(addr), a.k("hf").equals("1"), a.k("media").equals("1"));
		} else if (what.equals("spp")) {
			// the projection app asked Bluetooth for this phone's channel (its user's or its own connect)
			Phone p = phone(addr);
			if (a.k("type").equals("cp")) offersCarPlay(p);
			if (p.cp) {
				if (!running()) pickOver();
				openChannel(p, true, "the projection app asked for the CarPlay channel");
			}
		} else if (what.equals("request")) {
			// the user asked for this phone: every wait on it ends
			Phone p = phone(addr);
			if (p.cpHold) hold(p, false, "the user asked");
			if (p.aaHold) aaHold(p, false, "the user asked");
			p.aaFailed = false;
			cableOver(null);
			askedFor(addr);
			if (!addr.equals(nextAddr)) pickOver();
			if (a.k("type").equals("cp")) out.cmd(DIPO, "picked", "addr", addr);
			joins = 0;
		} else if (what.equals("button")) {
			// P5: a phone was picked in the car: what projects ends first, then the picked one starts. With nobody
			// projecting this is an iPhone, and it starts now
			boolean cpRuns = a.k("cp").equals("1"), aaRuns = a.k("aa").equals("1");
			boolean overCp = cp != null && cpRuns, free = !running() && !cpRuns && !aaRuns;
			if (addr.equals(cp) || addr.equals(aa) || !(overCp || aa != null && aaRuns || free)) return;
			Phone p = phone(addr);
			cableOver(null);
			askedFor(addr);
			if (a.k("type").equals("cp")) offersCarPlay(p);
			if (!addr.equals(nextAddr)) pickOver();
			if (p.cp) out.cmd(DIPO, "picked", "addr", addr); // its CarPlay opens by itself
			joins = 0;
			if (free) {
				boolean onItsWay = p.waiting && p.coming && p.connectAsks == 0 || addr.equals(calling);
				if (!onItsWay) startPicked(p, "");
				return;
			}
			nextAddr = addr;
			nextSerial = a.k("serial").equals("-") ? "" : a.k("serial");
			if (overCp) {
				send(DIPO, "end", cp, "another phone was picked in the car");
			} else {
				gaveWay = aa;
				aaHold(phone(aa), true, "another phone was picked in the car");
				endAa();
			}
		} else if (what.equals("answer")) {
			// P6: yes: end Android Auto, CarPlay starts when it has ended; no: the wired start is dropped
			if (a.w(0).equals("yes") && aa != null) {
				goAfterAa = true;
				endAa();
			} else {
				out.cmd(DIPO, "drop");
			}
		} else if (what.equals("disconnect")) {
			// P7: the projection app ended CarPlay (its own disconnect, or a swap): the CarPlay app too
			if (a.k("type").equals("cp")) send(DIPO, "end", addr, null);
		} else if (what.equals("profile")) {
			if (cp != null) send(DIPO, "end", cp, "profile switch"); // D6
			// B17, P2: a profile switch ends every wait; the reset it held back runs when the session ends
			profileSwitched = true;
			cableOver(null);
			for (Phone p : phones.values()) {
				if (p.cpHold) hold(p, false, "profile switch");
				if (p.aaHold) aaHold(p, false, "profile switch");
			}
			if (a.k("live").equals("1")) forgetAfter = true;
		}
	}

	/**
	 * Whose session on the cable this is about. The car knows such a phone by its serial number, and by its Bluetooth
	 * address once Bluetooth has told: one session can have either name, and there is one cable. now: the phone whose
	 * session of this kind runs, via what.
	 */
	private static String cable(String addr, boolean started, String now, String via) {
		boolean known = addr.length() == 17 && addr.indexOf(':') == 2;
		if (now != null && "usb".equals(via) && !(started && known)) return now;
		return known ? addr : CABLE;
	}

	private void status(String addr, String type, String via, int s) {
		boolean isCp = type.equals("cp");
		if (addr.length() == 0 || !(isCp || type.equals("aa"))) return;
		if (s == 2 && !isCp && via.equals("wifi")) {
			missesHotspot(addr);
			aaStarts(addr);
		} else if (s == 2 && !isCp && toCable != null) {
			cableUp = true;
		} else if (s == 3) started(phone(addr), isCp, via);
		else if ((s == 0 || s == 4) && !otherWay(addr, isCp, via)) {
			if (!isCp) unsaid = false;
			if (!isCp && addr.equals(btKnows)) aaOver();
			ended(addr, isCp, via, false);
			if (!isCp && cableUp && !running() && via.equals("usb") && toCable != null) {
				Phone p = phone(toCable);
				cableOver("Android Auto did not start over the cable");
				start(p, false, "", "over Wi-Fi again");
			}
		}
	}

	/**
	 * B32: this phone's session runs, and over its other connection than this news is about: an old one's end that comes
	 * late, or the start of a new one before that end.
	 */
	private boolean otherWay(String addr, boolean isCp, String via) {
		String now = isCp ? cpVia : aaVia;
		return addr.equals(isCp ? cp : aa) && (via.equals("wifi") && now.equals("usb") || via.equals("usb") && now.equals("wifi"));
	}

	/** A session is up: from the projection app's status, or the CarPlay app's own event. */
	private void started(Phone p, boolean isCp, String via) {
		String addr = p.addr;
		boolean goesOn = otherWay(addr, isCp, via);
		if (addr.equals(isCp ? cp : aa) && !goesOn) return; // said before
		again = noHotspot = null;
		unsaid = false;
		boolean late = running() && !goesOn && "wifi".equals(via);
		if (isCp) {
			cp = addr;
			cpVia = via;
			cpRuns = new Runs("", "", "");
			p.waiting = false;
			carPlayPhone(p);
		} else {
			aa = addr;
			aaVia = via;
			aaPhones.add(addr);
			p.aaFailed = false;
			p.hfAsks = p.musicAsks = 0;
		}
		if (addr.equals(toCable) && "wifi".equals(via)) Lg.step("link", addr + " took Wi-Fi again, not the cable");
		cableOver(null);
		// B7: who projects stays, the other phones wait without a word. A CarPlay start under way ends with its
		// channel, and openChannel opens none until this session is over; a start past stopping ends once it is up
		if (late) {
			if (isCp) {
				send(DIPO, "end", addr, "another phone projects");
			} else {
				Lg.step("link", "ending Android Auto for " + addr + " (another phone projects)");
				endAa();
			}
			return;
		}
		if (!isCp && p.hf != 2) askHandsFree(p); // P4, B9
		musicOff(p);
		pickOver();
		for (Phone o : phones.values()) if (o != p) closeChannel(o);
	}

	private void closeChannel(Phone p) {
		if (p.spp || p.opening) send(IAP2, "link-end", p.addr, "another phone's turn");
	}

	/** It is not this phone's turn: a session runs, or another phone was picked in the car and is on its way. */
	private boolean waits(Phone p) {
		return running() || nextAddr != null && !p.addr.equals(nextAddr);
	}

	/** Nobody projects any more: a phone that waited may start. */
	private void nextInLine(Phone but) {
		for (Phone o : phones.values()) {
			if (o == but || !linked(o)) continue;
			o.sppAsks = 0;
			openChannel(o, false, "its turn now");
		}
	}

	private void endAa() {
		boolean wifi = "wifi".equals(aaVia);
		out.cmd(PROJ, "end", "type", "2", "addr", bt(aa), "serial", wifi ? "" : aaSerial, "via", wifi ? "1" : "0");
	}

	/** P5: the phone that was picked projects now, or left: the one that gave way for it is free again. */
	private void pickOver() {
		nextAddr = nextSerial = null;
		if (gaveWay == null) return;
		Phone p = phone(gaveWay);
		gaveWay = null;
		if (p.aaHold) aaHold(p, false, null);
	}

	/**
	 * B27: a picked phone does not come: Bluetooth was "busy", or the phone is "away" and did not answer. The screen says
	 * so, and what ended for it goes on.
	 */
	private void notReached(Phone p, String why) {
		calling = null;
		send(PROJ, "not-reached", p.addr, "picked in the car: " + why, "why", why);
		if (!p.addr.equals(nextAddr)) return; // nothing ended for it, or another phone was picked since
		Phone g = gaveWay == null ? null : phone(gaveWay);
		boolean cable = "usb".equals(aaVia);
		pickOver();
		if (g != null && (cable || g.hf == 2)) start(g, false, cable ? aaSerial : "", "the picked phone does not come");
		else nextInLine(p);
	}

	/** A session ended (reported by both apps for CarPlay: the first one counts). ours: after our own end. */
	private void ended(String addr, boolean wasCp, String via, boolean ours) {
		if (wasCp ? !addr.equals(cp) : !addr.equals(aa)) return;
		Phone p = phone(addr);
		if (guiding.equals(wasCp ? "dipo" : "gpm")) guiding = "";
		if (wasCp) {
			cp = null;
			if (p.inside) {
				p.inside = false;
				out.cmd(IAP2, "cp-link-end", "addr", addr);
			}
		} else {
			aa = null;
			if (goAfterAa) {
				goAfterAa = false;
				out.cmd(DIPO, "go");
				Lg.step("link", "Android Auto ended: CarPlay starts");
			}
		}
		if (forgetAfter) {
			forgetAfter = false;
			out.cmd(PROJ, "forget");
		}
		boolean onCable = "usb".equals(wasCp ? cpVia : aaVia);
		boolean byPhone = !ours && !carOff && !p.userEnded && !profileSwitched;
		boolean lost = byPhone && !onCable; // or the hotspot went
		boolean cableTurn = wasCp && joined && !carOff && !p.userEnded && (!ours || profileSwitched);
		p.userEnded = false;
		profileSwitched = false;
		if (addr.equals(again)) {
			again = null;
			if (!onCable) startAgain(p, wasCp); // there it is on its way back
			return;
		}
		if (addr.equals(toCable)) {
			if (wasCp) send(DIPO, "replug", addr, "its session over Wi-Fi is over");
			else send(PROJ, "cable", addr, "its session over Wi-Fi is over", "serial", cabledSerial);
			return;
		}
		if (nextAddr != null) {
			Phone n = phone(nextAddr);
			for (Phone o : phones.values()) if (o != n) closeChannel(o); // CarPlay would be back first
			startPicked(n, nextSerial);
			return;
		}
		if (cableTurn) send(DIPO, "replug", addr, "CarPlay over Wi-Fi is over: the iPhone on the cable may start");
		if (lost) missesHotspot(addr);
		// the phone kept Bluetooth: its CarPlay channel back (if it closed) for the next start; else the turn of
		// one that waited
		p.sppAsks = 0;
		if (wasCp && "wifi".equals(via) && linked(p)) {
			openChannel(p, false, "CarPlay ended: the channel for the next start");
		} else {
			nextInLine(p);
		}
		if (!wasCp || !"wifi".equals(via) || !byPhone) return;
		// B11: music back on Bluetooth after wireless CarPlay ended by the phone. (B15, offering CarPlay
		// again, needs nothing here: the CarPlay app asks the phone when it next appears on the network.)
		if (p.media == 0 && aa == null) send(PROJ, "media", p.addr, "music back on Bluetooth");
	}

	private void dipo(String what, Args a) {
		String addr = id(a.k("addr").length() > 0 ? a.k("addr") : a.k("id"));
		boolean wifi = a.w(0).equals("wireless") || a.k("via").equals("wireless");
		if (!wifi && (what.equals("session-started") || what.equals("session-ended"))) addr = cable(addr, what.equals("session-started"), cp, cpVia);
		if (what.equals("wired-start")) {
			// P6: an iPhone on the cable while Android Auto runs: the owner chooses, once
			if (a.k("again").equals("1")) {
				out.cmd(DIPO, "drop");
			} else {
				out.cmd(PROJ, "ask", "addr", addr, "serial", "", "aa", aa == null ? "" : aa);
				Lg.step("link", "wired CarPlay while Android Auto runs: asking");
			}
		} else if (what.equals("transport-id")) {
			String who = id(a.k("bt"));
			if (who.length() == 0) return;
			phone(who).coming = true;
			if (usbIap2) cabled = who;
			else missesHotspot(who);
		} else if (what.equals("iap2-up") && !wifi) {
			joined = a.k("rejoin").equals("1");
		} else if ((what.equals("no-session") || what.equals("session-failed")) && !wifi) {
			cableOver("CarPlay did not start over the cable");
		} else if (what.equals("replug") && a.k("result").equals("skipped")) {
			cableOver("the cable is out");
		} else if (addr.length() == 0) {
			return; // the rest are about one phone
		} else if (what.equals("gives-way")) {
			closeChannel(phone(addr)); // B7: Android Auto came up while this phone was starting
		} else if (what.equals("iap2-up") && wifi && a.k("ignored").length() == 0 && a.k("rejoin").length() == 0) {
			Phone p = phone(addr);
			p.waiting = true;
			p.coming = false;
			p.connectAsks = p.connectErrors = 0;
		} else if (what.equals("iap2-down") && wifi) {
			phone(addr).waiting = false;
		} else if (what.equals("cp-iap2")) {
			// the phone speaks iAP2 inside CarPlay and the server's session for it is not up
			moveInside(phone(addr), "the phone's iAP2 inside CarPlay");
		} else if (what.equals("session-started")) {
			Phone p = phone(addr);
			started(p, true, wifi ? "wifi" : "usb");
			p.inside = false;
			p.insideAsks = 0;
			if (wifi && aa == null) moveInside(p, "CarPlay runs: the phone's iAP2 goes on inside it");
		} else if (what.equals("session-ended")) {
			String via = wifi ? "wifi" : "usb";
			if (!otherWay(addr, true, via)) ended(addr, true, via, a.k("by").equals("hu"));
		} else if ((what.equals("no-session") || what.equals("session-failed")) && wifi) {
			// the CarPlay app's own check found no session, or the one that began came to nothing
			Phone p = phone(addr);
			if (!p.waiting || p.cpHold || waits(p)) return;
			if (hotspotOff) {
				missesHotspot(addr); // nothing to join yet
			} else if (!p.coming && onWifi <= 0 && p.spp && p.channelsAnew < 2) {
				// it took the Wi-Fi details and did nothing with them: a new channel gets it going, as turning
				// Bluetooth off and on does. A phone on its way is left alone.
				p.channelsAnew++;
				p.anew = true;
				send(IAP2, "link-end", addr, "the phone did not come to the hotspot");
			} else if (p.connectAsks < 1) {
				p.connectAsks++;
				out.cmd(DIPO, "connect", "id", addr);
				Lg.step("link", "no CarPlay session yet: asking " + addr + " again");
			}
		} else if (what.equals("connect") && a.k("seen").equals("0")) {
			phone(addr).connectAsks = 0; // it was not on the network: nobody was asked
		} else if (what.equals("connect") && a.k("result").equalsIgnoreCase("error")) {
			// the phone refused twice on one link: end the link, the phone keeps Bluetooth for calls
			Phone p = phone(addr);
			if (++p.connectErrors == 2) {
				send(DIPO, "end", addr, "the phone refused CarPlay twice");
				send(IAP2, "link-end", addr, null);
			}
		}
	}

	/** Whether the session now running was set up with this setting, so that a change waits for the next one. */
	boolean uses(String key) {
		if (key.startsWith("aa.")) return aa != null;
		if (key.startsWith("cp.")) return cp != null;
		return running();
	}

	boolean running() {
		return cp != null || aa != null;
	}

	boolean wired() {
		return "usb".equals(cp != null ? cpVia : aaVia);
	}

	/** The app's "Reconnect now": ends the session and starts it anew. False when there is none. */
	boolean reconnect() {
		return reconnect("asked from the app");
	}

	/** B24: the phone took H.265 and shows nothing. Its next session is H.264. */
	private void noPicture() {
		reconnect("no picture");
	}

	/**
	 * On the cable the car's app restarts the USB connection, as the factory does to start such a phone again: to
	 * the phone that is a cable pulled and plugged in, and it comes back by itself.
	 */
	private boolean reconnect(String why) {
		if (!running()) return false;
		again = cp != null ? cp : aa;
		Lg.step("link", "reconnecting " + (again.equals(CABLE) ? "the phone" : again) + ": " + why
				+ (wired() ? " (restarting USB; if the phone does not come back, unplug it and plug it in again)" : ""));
		if (wired()) out.cmd(cp != null ? DIPO : GPM, "replug");
		else if (cp != null) out.cmd(DIPO, "end", "addr", cp);
		else endAa();
		return true;
	}

	/** The phone that projects over Wi-Fi is on the cable as well: it could go on there. */
	boolean cableToo() {
		return "wifi".equals(cp != null ? cpVia : aaVia) && (cp != null ? cp.equals(cabled) : aa != null && aa.equals(cabledAa));
	}

	/**
	 * B29, the app's "Switch to cable": the session over Wi-Fi ends, and the phone's wired one starts (ended). Until then
	 * nothing brings it back over Wi-Fi. False when it is not on the cable.
	 */
	boolean toCable() {
		if (!cableToo()) return false;
		cableUp = false;
		toCable = cp != null ? cp : aa;
		Phone p = phone(toCable);
		if (cp != null) {
			hold(p, true, "it goes on over the cable");
			send(DIPO, "end", cp, "it goes on over the cable");
		} else {
			aaHold(p, true, "it goes on over the cable");
			endAa();
		}
		return true;
	}

	/** B29 is over: a phone projects, or the cable came to nothing (why). Wi-Fi may start it again. */
	private void cableOver(String why) {
		if (toCable == null) return;
		Phone p = phone(toCable);
		toCable = null;
		cableUp = false;
		out.cableOnly(false);
		if (why != null) Lg.step("link", "not over the cable: " + why);
		if (p.cpHold) hold(p, false, null);
		if (p.aaHold) aaHold(p, false, null);
	}

	private void startAgain(Phone p, boolean isCp) {
		if (!isCp && p.aaHold) aaHold(p, false, null); // ending it counted as the owner's own end
		start(p, isCp, "", "again, with the new settings");
	}

	/** P5. An iPhone on the cable starts as the projection app starts it, if the car took it for a new phone. */
	private void startPicked(Phone p, String serial) {
		if (p.cpHold) hold(p, false, "picked in the car");
		start(p, p.cp && (joined || !usbIap2), serial, "picked in the car");
	}

	/** Starts a phone: CarPlay with a new channel, all else through the projection app. */
	private void start(Phone p, boolean isCp, String serial, String why) {
		p.sppAsks = 0;
		if (!isCp) {
			send(PROJ, "connect", p.addr, why, "serial", serial);
		} else if (p.addr.equals(cabled)) {
			send(DIPO, "replug", p.addr, why); // its iAP2 is there: Bluetooth gets none beside it
		} else if (p.spp) {
			p.anew = true; // the channel's end opens a new one
			send(IAP2, "link-end", p.addr, why);
		} else if (linked(p)) {
			openChannel(p, true, why);
		} else {
			send(PROJ, "bt-pick", p.addr, why, "gave-way", gaveWay == null ? "" : gaveWay); // B27: with room made for it
		}
	}

	private void userEnded(Phone p, String type, String via) {
		p.userEnded = true;
		if (carOff) return; // a car-off end is not the user's choice
		if (type.equals("cp") && "wifi".equals(via)) hold(p, true, "ended on the head unit"); // B6
		else if (type.equals("aa")) aaHold(p, true, "ended on the head unit"); // P3
	}

	/** P3: the projection app's view of a phone's Bluetooth. */
	private void handsFree(Phone p, boolean hf, boolean media) {
		if (p.addr.equals(gaveWay) || p.addr.equals(toCable)) return; // P5: the picked phone's turn; B29: the cable's
		if (hf) {
			if (p.aaHold && !allHeld) aaHold(p, false, "hands-free is back");
			boolean starting = p.addr.equals(btKnows); // B26: its music leaving is no news, nor is it coming back after a start in vain
			if (aaPhones.contains(p.addr) && cp == null && aa == null && !p.aaHold && !allHeld && !starting && !p.aaFailed) {
				send(PROJ, "connect", p.addr, "Android Auto phone on hands-free", "serial", "");
			}
		} else if (media) {
			if (aaPhones.contains(p.addr) && !p.aaHold) aaHold(p, true, "music only");
		} else {
			if (p.aaHold) aaHold(p, false, "left");
			// P4: dropped hands-free during the session. Bluetooth's own state decides: the app's report passes
			// through hf=0 while the car takes only music off the phone as Android Auto starts
			if (p.addr.equals(aa) && p.hf != 2 && !p.left) askHandsFree(p);
		}
	}

	private void power(String s) {
		if (s.equals("acc-on")) {
			boolean wasOff = carOff;
			if (wasOff) Lg.step("link", "the car is on");
			carOff = false;
			joins = 0;
			for (Phone p : phones.values()) {
				if (p.cpHold) hold(p, false, "car on");
				// B5 ended the channels of phones that stayed connected through the car-off delay
				else if (wasOff && linked(p)) {
					p.sppAsks = 0;
					openChannel(p, false, "car on");
				}
			}
			if (allHeld) {
				allHeld = false;
				send(PROJ, "hold", "*", "car on", "on", "0");
			}
		} else if (s.equals("delay") || s.equals("off")) {
			if (!carOff) Lg.step("link", "the car is going off");
			carOff = true;
			cableOver(null);
			noHotspot = null;
			unsaid = false;
			// B5: the car is going off: end CarPlay and the wireless link so the phone is free
			if (cp != null) send(DIPO, "end", cp, "car off");
			for (Phone p : phones.values()) {
				if (p.spp || p.opening) send(IAP2, "link-end", p.addr, "car off");
			}
			if (!allHeld) {
				allHeld = true;
				send(PROJ, "hold", "*", "car off", "on", "1");
			}
		}
	}

	/**
	 * B13: open the CarPlay channel to a CarPlay phone (its services say so, or it ran CarPlay last) that
	 * has none and is not held, not out of turn (B7, P5), and not while the car goes off. Budget 2 per Bluetooth connection; the
	 * projection app's own ask (asked) is outside it.
	 */
	private void openChannel(Phone p, boolean asked, String why) {
		if (p.spp || p.opening || p.cpHold || carOff || !(asked || iPhone(p))) return;
		if (waits(p)) return; // also while its own CarPlay runs: connected as it is
		if (!asked && p.sppAsks >= 2) return;
		if (!asked) p.sppAsks++;
		p.opening = true;
		send(IAP2, "spp", p.addr, why);
	}

	private boolean iPhone(Phone p) {
		return p.cp || p.addr.equals(lastCp);
	}

	/** On Bluetooth now; hands-free or media up says so too (a daemon started again missed the link coming up). */
	private static boolean linked(Phone p) {
		return p.acl || p.hf == 2 || p.media == 2;
	}

	/** B10: a CarPlay phone whose session did not start, with no hands-free: give it hands-free. */
	private void rescueHandsFree(Phone p) {
		if (!p.spp || p.hfRescued || p.hf != 0 || p.addr.equals(cp) || aa != null) return;
		p.hfRescued = true;
		send(PROJ, "hf", p.addr, "no CarPlay: hands-free instead");
	}

	private void askHandsFree(Phone p) {
		if (p.addr.equals(CABLE) || p.hfAsks >= 3) return;
		p.hfAsks++;
		send(PROJ, "hf", p.addr, "Android Auto without hands-free");
	}

	/**
	 * B26: which phone wireless Android Auto starts or runs on (none: ""), for our hook in Bluetooth (bt.Music): that
	 * phone's music link goes before the car calls the next phone, so it is off when Android Auto's first music comes.
	 * failed: the phone it did not come up on, "" for none: that one gets its music back.
	 */
	private void aaStarts(String addr) {
		if (addr.equals(btKnows)) return;
		aaOver();
		btKnows = addr;
		tellBluetooth("");
		Lg.step("link", label(BT, "aa-phone") + "aa-phone " + addr + " (Android Auto starts on it: its music goes before the next phone is called)");
	}

	/** It ended, or did not come up: then the music that comes back must not start it again. */
	private void aaOver() {
		String p = btKnows;
		if (p.length() == 0) return;
		btKnows = "";
		boolean ran = p.equals(aa);
		if (!ran) phone(p).aaFailed = true;
		tellBluetooth(ran ? "" : p);
	}

	private void tellBluetooth(String failed) {
		out.cmd(BT, "aa-phone", "addr", btKnows, "failed", failed);
	}

	/**
	 * B23: wireless Android Auto brings the phone's music itself; the Bluetooth music link beside it only takes
	 * air time from the same antenna. The car drops that link once it knows which phone runs Android Auto, which
	 * it hears from the phone itself: mostly within seconds, now and then after two minutes, or never. We know at
	 * once and tell it, should the link be there still (B26). The car brings it back itself when Android Auto ends.
	 */
	private void musicOff(Phone p) {
		if (!p.addr.equals(aa) || !"wifi".equals(aaVia) || p.hf != 2 || p.media != 2 || p.musicAsks >= 3) return;
		p.musicAsks++;
		send(PROJ, "bt-aa", p.addr, "Android Auto plays its music");
	}

	private void hold(Phone p, boolean on, String why) {
		p.cpHold = on;
		send(IAP2, on ? "hold" : "hold-off", p.addr, why);
		// a held phone's channel was not opened: open it now
		if (!on && linked(p)) openChannel(p, false, "CarPlay may start again");
	}

	private void aaHold(Phone p, boolean on, String why) {
		p.aaHold = on;
		send(PROJ, "hold", p.addr, why, "on", on ? "1" : "0");
	}

	/** A command with "addr", and one timeline line saying why. */
	private void send(String pkg, String what, String addr, String why, String... more) {
		String[] kv = new String[more.length + 2];
		kv[0] = "addr";
		kv[1] = bt(addr);
		System.arraycopy(more, 0, kv, 2, more.length);
		out.cmd(pkg, what, kv);
		if (why != null) Lg.step("link", label(pkg, what) + what + " " + addr + " (" + why + ")");
	}

	/** A phone's Bluetooth address for a command: none when the car knows it by its cable only. */
	private static String bt(String addr) {
		return addr.equals(CABLE) ? "" : addr;
	}

	private static String label(String pkg, String what) {
		if (pkg.equals(IAP2)) return "CarPlay channel: ";
		if (pkg.equals(DIPO)) return "CarPlay: ";
		boolean profile = pkg.equals(BT) || what.startsWith("bt-") || what.startsWith("hf") || what.startsWith("media");
		return profile ? "Bluetooth: " : "projection: ";
	}

	/**
	 * For STATE's "guidance": the phone guides on the cluster, so the car's navigation gives way. Only while its
	 * session runs, as an app that dies can't say that its route is over. A route of Android Auto that starts with no
	 * session known is proof of one: the car can miss that it is connected (Gpm.connected), and the two would then
	 * draw over each other.
	 */
	String guidance() {
		return guiding.equals("dipo") && cp != null ? "carplay" : guiding.equals("gpm") && (aa != null || unsaid) ? "aa" : "";
	}

	/**
	 * For STATE's "routes-over": counts each time a phone's app took its last arrow off the cluster. The car's
	 * navigation then sends its own picture again. When a session ends that is a second after guidance() has.
	 */
	int routesOver() {
		return over;
	}

	/** For STATE and the app. */
	String state() {
		if (cp != null) return "CarPlay" + via(cpVia);
		if (aa != null) return "Android Auto" + via(aaVia);
		for (Phone p : phones.values()) if (p.iap2) return "Waiting for CarPlay";
		return "idle";
	}

	/** The phone that projects, by its name; "" for none, or not known. */
	String phoneName() {
		return running() ? phone(cp != null ? cp : aa).name : "";
	}

	/** What the session runs with; null without one. */
	Runs runs() {
		return cp != null ? cpRuns : aa != null ? aaRuns : null;
	}

	private static String via(String v) {
		return "wifi".equals(v) ? " over Wi-Fi" : "usb".equals(v) ? " over USB" : "";
	}

	/** Addresses compare without case; the hooks send "-" for none. */
	static String id(String a) {
		return a.equals("-") ? "" : a.toUpperCase(Locale.US);
	}

	static int num(String s) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** An event's words: positional ones and key=value ones. */
	static final class Args {
		private final String[] pos;
		private final Map<String, String> keys = new HashMap<String, String>();

		Args(String s) {
			String[] w = s.length() == 0 ? new String[0] : s.split(" +");
			int n = 0;
			for (String x : w) {
				int eq = x.indexOf('=');
				if (eq > 0) keys.put(x.substring(0, eq), x.substring(eq + 1));
				else w[n++] = x;
			}
			pos = new String[n];
			System.arraycopy(w, 0, pos, 0, n);
		}

		String w(int i) {
			return i < pos.length ? pos[i] : "";
		}

		String k(String key) {
			String v = keys.get(key);
			return v == null ? "" : v;
		}
	}
}
