package com.yawl.wireless.daemon;

import android.content.ComponentName;
import android.content.Intent;
import android.os.FileObserver;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import com.yawl.wireless.Proto;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/**
 * Everything the daemon knows lives on one thread (the main looper), so nothing needs a lock:
 * the state reads, timers and bus requests are all posted here.
 *
 * Nothing here runs on a timer loop: the daemon acts on events. Android 4.4 delivers no broadcast
 * to a receiver without an app process behind it, so our hook in the factory iAP2 server hears the
 * car's announcements (Wi-Fi, hotspot, a phone joining, power on, screen on) and passes each one here
 * as one line on the bus. The daemon then reads the real state itself; an announcement only says when
 * to look. Our own apps are screens: nothing here needs them open, or running.
 */
final class Core {
	private static final String TAG = "core";
	/** Bluetooth addresses of the phones that offer CarPlay, one a line, the last one used last. */
	private static final String CARPLAY_PHONES = Proto.HOME + "/carplay-phones";
	/** Android's property for "I am up". */
	private static final String UP = "sys.boot_completed";
	/** Where the hotspot's address server writes down each address it gives out. */
	private static final String LEASES = "/data/misc/dnsmasq";

	final Handler h = new Handler(Looper.getMainLooper());
	final Conf pp = new Conf(Proto.WIRELESS_CONF,
			new Conf.Key("log.level", "live", "info", "warn", "error", "debug"),
			new Conf.Key("hotspot.recover", "live", "1", "0"),
			new Conf.Key("drive.side", "session", "car", "left", "right"), // told to both phones; the car: what it says itself
			new Conf.Key("tbt", "session", "1", "0"),
			new Conf.Key("tbt.units", "live", "car", "km", "mi"),
			new Conf.Key("tbt.round", "live", "0", "5", "10"),
			new Conf.Key("tbt.warnings", "live", "1", "0"),
			new Conf.Key("aa.version", "session", "6.0", "1.6", "4.3", "5.1", "6.2"), // that the phone is asked for (Gpm.version)
			new Conf.Key("aa.fps", "session", "factory", "30"),
			new Conf.Key("aa.h265", "session", "1", "0"), // offered to the phone in place of H.264
			new Conf.Key("aa.sync", "live", "1", "0"),
			Conf.Key.number("aa.sync.ms", "live", 200, 10), // the slider's ends and steps: Adjust in the hooks
			new Conf.Key("aa.sync.adjust", "live", "0", "1"), // the slider comes up over videos
			new Conf.Key("aa.density", "session", "factory", "160", "180", "200", "220", "260", "280"),
			new Conf.Key("cp.size", "session", "factory", "115", "125", "136", "150"),
			new Conf.Key("cp.h265", "session", "1", "0"), // offered to the iPhone next to H.264
			new Conf.Key("cp.open", "live", "1", "0"),
			new Conf.Key("cp.play", "live", "1", "0"));
	private final Phones h265 = new Phones(Proto.H265_PHONES, Main.VERSION);
	final Hotspot hotspot = new Hotspot(this);
	final Capture capture = new Capture(this);
	final Link link = new Link(new Link.Out() {
		@Override
		public void cmd(String pkg, String what, String... kv) {
			Core.this.cmd(pkg, what, kv);
		}

		@Override
		public void changed() {
			publish();
		}

		@Override
		public void carPlayPhone(String addr) {
			File f = new File(CARPLAY_PHONES);
			StringBuilder all = new StringBuilder();
			for (String a : Lg.read(f).split("\n")) if (a.length() > 0 && !a.equals(addr)) all.append(a).append('\n');
			Lg.overwrite(f, all.append(addr).append('\n').toString());
		}

		@Override
		public void cableOnly(boolean on) {
			firewall.cableOnly(on);
		}
	});
	private final Firewall.Shell shell = new Firewall.Shell() {
		@Override
		public Object[] run(String... cmd) {
			return Sys.run(cmd);
		}
	};
	final Firewall firewall = new Firewall(this, shell);
	private final Routes routes = new Routes(shell);
	/** A phone that joined the hotspot got its address. One join writes several times: the first one counts (Link B14). */
	private final FileObserver leases = new FileObserver(LEASES, FileObserver.MODIFY) {
		@Override
		public void onEvent(int event, String file) {
			if (file == null || !file.endsWith(".leases")) return;
			h.post(new Runnable() {
				@Override
				public void run() {
					if (booted) link.leased();
				}
			});
		}
	};
	private final Early early = new Early(new Early.Car() {
		@Override
		public boolean start(String service) {
			return Sys.start(ComponentName.unflattenFromString(service));
		}

		@Override
		public void tell(String receiver) {
			Sys.broadcast(new Intent(Proto.BOOT).setComponent(ComponentName.unflattenFromString(receiver))
					.addFlags(Intent.FLAG_RECEIVER_FOREGROUND), false);
		}
	});
	private Conf ev;
	private long evStamp = -1;
	/** This service saw the head unit start: Android was not up yet. */
	private boolean starting;
	private boolean booted;
	private String nemesis = "";
	private String lastState = "";

	void start() {
		new File(Proto.HOME).mkdirs();
		pp.load();
		applyLevel();
		Lg.reload();
		Lg.stepped = new Runnable() {
			@Override
			public void run() {
				cancel(publish);
				h.post(publish);
			}
		};
		boolean fresh = SystemClock.elapsedRealtime() < 180000;
		h265.load(fresh);
		Lg.step("daemon", (fresh ? "the head unit started, version " : "started again, version ") + Main.VERSION);
		for (String a : Lg.read(new File(CARPLAY_PHONES)).split("\n")) if (a.length() > 0) link.known(a);
		Capture.leftover();
		Runtime.getRuntime().addShutdownHook(new Thread() {
			@Override
			public void run() {
				capture.end();
			}
		});
		new Bus(this).start();
		look.run();
		if (booted) return; // only this service was started again
		starting = fresh; // NEMESIS takes the property away for a moment while it installs a package
		new Thread("boot") {
			@Override
			public void run() {
				Sys.await(UP, "1");
				h.post(look);
			}
		}.start();
	}

	/** Whether Android is up now: asked when the property changes, and at any of the car's announcements until then. */
	private final Runnable look = new Runnable() {
		@Override
		public void run() {
			if (!booted && "1".equals(Sys.prop(UP))) androidUp();
		}
	};

	private void androidUp() {
		booted = true;
		if (starting) early.androidUp(new File(Early.UPDATE).exists());
		nemesis = Sys.text(Sys.run("nemesis", "version")).trim();
		Lg.step("daemon", "Android is up");
		link.booted();
		dieWithSystem();
		leases.startWatching();
		hotspot.boot(starting);
		// netd's own INPUT setup is done long before boot completes
		letPhonesIn("boot");
		publish();
	}

	/**
	 * One line from a patched factory app: the car's announcements ("wifi", "ap", "station <phones>",
	 * "wake") or what an app just did ("<app>.<event> <args>"). Bus thread.
	 */
	void event(final String line) {
		h.post(new Runnable() {
			@Override
			public void run() {
				look.run();
				String[] a = line.split(" ");
				if (a[0].equals("bt.ready")) {
					early.bluetoothReady();
					return;
				}
				if (a[0].indexOf('.') > 0) {
					// a start of Android Auto, or none for want of a hotspot: as that is now, its own news may still be on the way
					if (booted && (a[0].equals("proj.status") || a[0].equals("proj.early"))) hotspot.read();
					// kept from the start (the factory apps run before Android says it is up), commands wait for it
					link.on(a[0], line.substring(a[0].length()).trim());
					if (Capture.counts(a[0])) capture.touch(a[0], link.running());
					return;
				}
				int phones = a.length < 2 ? -1 : parse(a[1], -1);
				if (a[0].equals("station")) link.station(phones); // kept from the start too
				if (!booted) return; // the reads at boot cover the rest
				if (a[0].equals("wifi") || a[0].equals("ap")) {
					hotspot.read();
				} else if (a[0].equals("station")) {
					hotspot.read();
					// the moment it matters: a phone is about to come through (unknown count: check too)
					if (phones != 0) {
						letPhonesIn("phone joined");
						capture.touch("a phone on the hotspot", link.running());
					}
				} else if (a[0].equals("wake")) {
					cancel(afterWake);
					later(5000, afterWake);
				}
			}
		});
	}

	/**
	 * After a wake (QuickBoot sends no boot broadcast): one check, 5 s after the last wake signal, so
	 * the power-on and screen-on that come together make one, and the factory gets to bring back
	 * its own hotspot first.
	 */
	private final Runnable afterWake = new Runnable() {
		@Override
		public void run() {
			Lg.step(TAG, "woke up");
			hotspot.check("wake");
			letPhonesIn("wake");
		}
	};

	/**
	 * A command to one patched factory app: CMD sent to its package only, the command in "do", then
	 * key/value pairs as string extras. Only senders with the permission the hooks ask for get through.
	 */
	void cmd(String pkg, String what, String... kv) {
		if (!booted) {
			Lg.i(TAG, "not sent before Android is up: " + pkg + " " + what);
			return;
		}
		Intent i = new Intent(Proto.CMD).setPackage(pkg).putExtra("do", what);
		for (int k = 0; k + 1 < kv.length; k += 2) i.putExtra(kv[k], kv[k + 1]);
		Lg.d(TAG, "cmd " + pkg + " " + what);
		Sys.broadcast(i, false);
	}

	/** Our system service handles die with the system: exit, and NEMESIS starts a fresh daemon. */
	private void dieWithSystem() {
		IBinder am = Sys.service("activity");
		if (am == null) return;
		try {
			am.linkToDeath(new IBinder.DeathRecipient() {
				@Override
				public void binderDied() {
					Lg.w(TAG, "the system restarted; exiting so NEMESIS starts a fresh daemon");
					System.exit(0);
				}
			}, 0);
		} catch (Exception e) {
			Lg.w(TAG, "linkToDeath: " + e);
		}
	}

	private final Runnable publish = new Runnable() {
		@Override
		public void run() {
			publish();
		}
	};

	/** What a phone on the hotspot needs to get through: the firewall open, and the car's answers going its way. */
	void letPhonesIn(String why) {
		clash(why);
		firewall.check(why);
	}

	/** The sticky STATE broadcast; sent only when something in it changed. Our app redraws on it. */
	void publish() {
		if (!booted) return;
		String s = link.state() + '|' + link.phoneName() + '|' + link.runs() + '|' + link.guidance() + '|' + link.routesOver() + '|' + link.cableToo() + '|' + hotspot.state() + '|' + hotspot.clientOn() + '|'
				+ firewall.state() + '|' + Lg.steps;
		if (s.equals(lastState)) return;
		lastState = s;
		Intent i = new Intent(Proto.STATE);
		i.putExtra("hotspot", hotspot.state());
		i.putExtra("client", hotspot.clientOn());
		i.putExtra("firewall", firewall.state());
		i.putExtra("steps", Lg.steps);
		i.putExtra("link", link.state());
		i.putExtra("guidance", link.guidance());
		i.putExtra("routes-over", link.routesOver());
		Sys.broadcast(i, true);
	}

	void later(long ms, Runnable r) {
		h.postDelayed(r, ms);
	}

	void cancel(Runnable r) {
		h.removeCallbacks(r);
	}

	/** Run a bus request on the core thread and wait for its reply (bus threads only). */
	String call(final String line, final int uid) {
		FutureTask<String> t = new FutureTask<String>(new Callable<String>() {
			@Override
			public String call() {
				return handle(line, uid);
			}
		});
		h.post(t);
		try {
			return t.get(20, TimeUnit.SECONDS);
		} catch (Exception e) {
			return "err daemon busy";
		}
	}

	private String handle(String line, int uid) {
		String[] a = line.trim().split(" ", 3);
		String cmd = a[0];
		if (cmd.equals("status")) return status() + "ok";
		if (cmd.equals("settings")) return settings(a.length > 1 && a[1].equals("ev") ? ev() : pp);
		if (cmd.equals("get") && a.length >= 2) {
			Conf c = conf(a[1]);
			return c == null ? "err unknown setting" : "ok " + c.get(a[1]);
		}
		if (cmd.equals("set") && a.length == 3) return set(a[1], a[2]);
		if (cmd.equals("h265") && a.length == 3) {
			String why = h265.say(a[1] + ' ' + a[2]);
			return why == null ? "ok" : "err " + why;
		}
		if (cmd.equals("timeline")) {
			// "timeline <n> [<source>]": the newest n, only that source's ("ev": ev.gpm and ev.iap2)
			StringBuilder sb = new StringBuilder();
			for (String l : Lg.tail(a.length > 1 ? parse(a[1], 200) : 200, a.length > 2 ? a[2] : "")) sb.append(l).append('\n');
			return sb.append("ok").toString();
		}
		if (cmd.equals("step") && a.length == 3) {
			Lg.step(a[1], a[2]);
			return "ok";
		}
		if (cmd.equals("check")) {
			hotspot.check("asked");
			letPhonesIn("asked");
			return "ok";
		}
		if (cmd.equals("export")) return Export.run(this);
		if (cmd.equals("clear")) {
			// the timeline, the factory lines and both packages' service logs (NEMESIS keeps writing them);
			// not the LivePatch records
			boolean ok = Lg.clearTimeline() & Lg.empty(new File(Capture.FILE));
			File old = new File(Capture.FILE + ".1");
			ok &= old.delete() || !old.exists();
			for (String id : new String[] {Proto.WIRELESS_ID, Proto.EV_ID}) {
				File[] logs = new File("/data/nemesis/logs/" + id).listFiles();
				if (logs != null) for (File f : logs) if (f.getName().endsWith(".log")) ok &= Lg.empty(f);
			}
			Lg.step("daemon", "logs cleared from the app");
			return ok ? "ok" : "err not every log could be cleared";
		}
		if (cmd.equals("reconnect")) return link.reconnect() ? "ok" : "err no phone is connected";
		if (cmd.equals("to-cable")) return link.toCable() ? "ok" : "err the phone is not on the cable";
		if (cmd.equals("reboot")) {
			Lg.step("daemon", "head unit restart asked from the app");
			Sys.run("sh", "-c", "nemesis reboot >/dev/null 2>&1 &");
			return "ok";
		}
		return "err unknown request";
	}

	private Conf conf(String key) {
		if (key.startsWith("ev.")) return ev().key(key) != null ? ev : null;
		return pp.key(key) != null ? pp : null;
	}

	/**
	 * YAWL EV's settings, declared in its addons file ("setting=<key> <live|session|restart> <default>
	 * <values...>"); read again whenever that file changes, so an install while we run needs no restart.
	 */
	private Conf ev() {
		File f = new File(Proto.ADDONS, Proto.EV_ID);
		long t = f.lastModified(); // 0 when there is none
		if (ev != null && t == evStamp) return ev;
		evStamp = t;
		List<Conf.Key> keys = new ArrayList<Conf.Key>();
		try {
			BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
			try {
				for (String l; (l = r.readLine()) != null;) {
					if (!l.startsWith("setting=")) continue;
					String[] w = l.substring(8).trim().split(" +");
					if (w.length >= 3 && w[0].startsWith("ev.") && Conf.APPLIES.contains(w[1])) {
						keys.add(new Conf.Key(w[0], w[1], Arrays.copyOfRange(w, 2, w.length)));
					}
				}
			} finally {
				r.close();
			}
		} catch (Exception e) {
			// YAWL EV not installed
		}
		ev = new Conf(Proto.EV_CONF, keys.toArray(new Conf.Key[keys.size()]));
		ev.load();
		return ev;
	}

	private String set(String key, String value) {
		Conf c = conf(key);
		if (c == null) return "err unknown setting " + key;
		String old = c.get(key);
		String why = c.set(key, value);
		if (why != null) return "err " + why;
		if (!old.equals(value)) Lg.step("settings", key + " " + old + " -> " + value);
		if (key.equals("log.level")) applyLevel();
		if (key.endsWith(".h265") && !old.equals(value)) h265.turned(key.substring(0, 2));
		String applies = c.key(key).applies;
		if (old.equals(value) || applies.equals("live")) return "ok";
		if (applies.equals("restart")) return "ok restart";
		return link.uses(key) ? "ok reconnect" : "ok"; // for the session now running
	}

	private void applyLevel() {
		String l = pp.get("log.level");
		Lg.level = l.equals("error") ? Lg.ERROR : l.equals("warn") ? Lg.WARN : l.equals("debug") ? Lg.DEBUG : Lg.INFO;
	}

	/** key=value lines the app shows (and the log export keeps); values are plain words. */
	String status() {
		StringBuilder sb = new StringBuilder();
		line(sb, "version", Main.VERSION);
		line(sb, "nemesis", nemesis);
		line(sb, "android", booted ? "up" : "starting");
		line(sb, "link", link.state());
		Link.Runs r = link.runs();
		if (r != null) {
			// what runs, and beside it what is chosen now: the next session's
			boolean aa = !link.uses("cp.h265");
			line(sb, "phone", link.phoneName());
			if (aa) {
				line(sb, "version-asked", r.asked);
				line(sb, "version-answered", r.answered);
				line(sb, "version-chosen", pp.get("aa.version"));
			}
			line(sb, "picture", r.picture);
			line(sb, "picture-not", r.not);
			line(sb, "h265-chosen", pp.get(aa ? "aa.h265" : "cp.h265"));
			line(sb, "cable", link.cableToo() ? "yes" : "no");
		}
		line(sb, "hotspot", hotspot.state());
		line(sb, "network", hotspot.network());
		line(sb, "client", hotspot.clientOn() ? "on" : "off");
		line(sb, "firewall", firewall.state());
		line(sb, "adb", Firewall.adbOn() ? "on" : "off");
		line(sb, "clash", clash("asked"));
		line(sb, "ev", new File("/data/nemesis/apps/" + Proto.EV_ID).isDirectory() ? "installed" : "absent");
		line(sb, "hook-points", String.valueOf(Proto.ADDON_API));
		return sb.toString();
	}

	private String settings(Conf c) {
		StringBuilder sb = new StringBuilder();
		for (Conf.Key k : c.keys()) {
			sb.append(k.name).append('=').append(c.get(k.name)).append('|').append(k.applies).append('|')
					.append(Conf.join(k.values)).append('\n');
		}
		return sb.append("ok").toString();
	}

	/**
	 * Another interface with an address in the hotspot's range (Engineering Mode's network ADB puts eth0 on
	 * 192.168.0.123): "none", "<interface> <address>", or "solved" before that when the phones' traffic keeps to
	 * the hotspot (Routes).
	 */
	private String clash(String why) {
		String other = inRange();
		if (other.equals("none") && !routes.mine()) return other;
		boolean solved = routes.check(why);
		return solved && !other.equals("none") ? "solved " + other : other;
	}

	private static String inRange() {
		try {
			for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
				if (n.getName().equals("wlan0") || !n.isUp()) continue;
				for (InetAddress a : Collections.list(n.getInetAddresses())) {
					byte[] b = a.getAddress();
					if (a instanceof Inet4Address && (b[0] & 255) == 192 && (b[1] & 255) == 168 && b[2] == 0) {
						return n.getName() + " " + a.getHostAddress();
					}
				}
			}
		} catch (Exception e) {
			Lg.d(TAG, "interfaces: " + e);
		}
		return "none";
	}

	private static void line(StringBuilder sb, String k, String v) {
		sb.append(k).append('=').append(v.replace('\n', ' ')).append('\n');
	}

	private static int parse(String s, int fallback) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return fallback;
		}
	}
}
