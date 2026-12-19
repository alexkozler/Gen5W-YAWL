package com.yawl.hooks.iap2;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Wireless CarPlay's Bluetooth link, all of it inside the iAP2 server. The daemon names the iPhone;
 * this opens that phone's CarPlay channel (RFCOMM to its CarPlay service, as the factory Bluetooth app
 * did) and runs the server's own "Bluetooth for CarPlay" session over it, with the phone's address as
 * the session's serial. Phone bytes go straight into the server's transport, the server's bytes for the
 * phone straight to the socket. It reports what happened under the Bluetooth events' names (bt.spp-*,
 * bt.iap2-*); when to open, hold or end is the daemon's call.
 *
 * Once the wireless CarPlay session runs, the iPhone moves its iAP2 inside that connection: the daemon
 * then asks for the server's own CarPlay-client session (component 5, the phone's address as serial),
 * and the CarPlay app carries its bytes both ways. While it runs, the Bluetooth session waits.
 *
 * State belongs to one thread (the server's main thread, where the factory starts and ends its USB
 * sessions). Each channel's own thread connects and then reads; writes go out on another thread, so a
 * slow phone never holds up the server. No Android in here: World is the car, or a test.
 */
final class Link {
	/** What the link needs from the server and the Bluetooth stack. */
	interface World {
		/** The phone's CarPlay channel, not yet connected. */
		Sock socket(String addr) throws IOException;

		/** The server's running component (0 none, 1 USB CarPlay, 2 USB audio, 4 ours). */
		int comp();

		/** Starts the server's Bluetooth CarPlay session with this serial; null ends it. Owner thread. */
		void session(String serial);

		/** The same for the session inside the CarPlay connection (component 5). Owner thread. */
		void inside(String serial);

		/** Phone bytes into the server's transport. */
		void feed(byte[] b);

		/** Runs r on the owner thread. */
		void post(Runnable r);

		/** Runs r on the writer thread. */
		void send(Runnable r);

		void ev(String name, String args);

		void step(String text);
	}

	/** An RFCOMM socket, as the link uses it. close() may come from any thread, also during connect(). */
	interface Sock {
		void connect() throws IOException;

		InputStream in() throws IOException;

		OutputStream out() throws IOException;

		void close();
	}

	static final int COMP = 4;
	/** The server's CarPlay-client session: iAP2 inside the CarPlay connection. */
	static final int INSIDE = 5;
	private static final int USB_CARPLAY = 1, USB_AUDIO = 2;

	private final World w;
	// the owner thread's
	private Chan chan; // the open or opening channel
	private String upAddr; // the phone whose session was reported up
	private int pending; // our session starts the server has not answered yet
	private final Set<String> held = new HashSet<String>(); // upper case
	private String inside, insideUp; // the phone whose session inside CarPlay we asked for / that is up
	private int insideAsks; // its starts the server has not answered yet
	/** The channel whose session we asked for: only its bytes go in and out. */
	private volatile Chan live;

	Link(World w) {
		this.w = w;
	}

	// ---- from the daemon (owner thread) ----

	/** spp, link-end, hold, hold-off, iap2-restart, cp-link, cp-link-end; each answered with bt.cmd. */
	void command(String what, String a) {
		String addr = a == null || a.length() == 0 ? null : a.toUpperCase(Locale.US);
		boolean ok;
		if ("spp".equals(what)) {
			ok = addr != null;
			if (ok) open(addr);
		} else if ("link-end".equals(what)) {
			ok = chan != null && (addr == null || addr.equals(chan.addr));
			if (ok) drop("CarPlay channel ended");
		} else if ("hold".equals(what) || "hold-off".equals(what)) {
			ok = addr != null;
			if (ok) hold(addr, what.equals("hold"));
		} else if ("iap2-restart".equals(what)) {
			ok = chan != null && chan.open && (addr == null || addr.equals(chan.addr));
			if (ok) ask(); // the server ends the running session first
		} else if ("cp-link".equals(what)) {
			int now = w.comp();
			ok = addr != null && now != USB_CARPLAY && now != USB_AUDIO;
			if (ok && !addr.equals(inside)) inside(addr);
		} else if ("cp-link-end".equals(what)) {
			ok = inside != null && (addr == null || addr.equals(inside));
			if (ok) insideEnd();
		} else {
			return;
		}
		w.ev("bt.cmd", what + (addr == null ? "" : " " + addr) + " ok=" + (ok ? 1 : 0));
	}

	// ---- from the server (any thread) ----

	/** A session of component comp started (result 0: failed to), with this serial. */
	void started(final int result, final int comp, final String serial) {
		w.post(new Runnable() {
			@Override
			public void run() {
				sessionStarted(result, comp, serial);
			}
		});
	}

	/** The session of that component ended. */
	void ended(final int comp) {
		w.post(new Runnable() {
			@Override
			public void run() {
				sessionEnded(comp);
			}
		});
	}

	/**
	 * The server's bytes for the phone, on the server's native thread. True when our session took them
	 * for its channel; false leaves them to the factory (not ours, or no channel).
	 */
	boolean out(final byte[] b) {
		final Chan c = live;
		if (c == null || b == null || b.length == 0 || w.comp() != COMP) return false;
		w.send(new Runnable() {
			@Override
			public void run() {
				OutputStream o = c.out;
				if (o == null || live != c) return;
				try {
					o.write(b);
					if (c.sent++ == 0) w.step("first iAP2 bytes to the phone: " + b.length);
				} catch (Throwable t) {
					// the channel is closing: its reader reports it
				}
			}
		});
		return true;
	}

	// ---- the owner thread ----

	private void open(String addr) {
		if (chan != null && chan.addr.equals(addr)) {
			// open or opening already; say where it stands (the daemon may have started again)
			if (chan.open) w.ev("bt.spp-up", addr);
			if (addr.equals(upAddr)) w.ev("bt.iap2-up", addr);
			return;
		}
		if (chan != null) drop("CarPlay channel goes to " + addr + " instead");
		chan = new Chan(addr);
		chan.start();
	}

	/** Ends the session and closes the channel now; the channel thread's own report is then ignored. */
	private void drop(String why) {
		Chan c = chan;
		if (c == null) return;
		chan = null;
		end();
		c.close();
		w.step(why + ": " + c.addr);
		if (c.addr.equals(upAddr)) {
			upAddr = null;
			w.ev("bt.iap2-down", c.addr);
		}
		w.ev("bt.spp-down", c.addr);
	}

	private void hold(String addr, boolean on) {
		if (on ? !held.add(addr) : !held.remove(addr)) return;
		if (chan == null || !chan.open || !chan.addr.equals(addr)) return;
		if (on) {
			w.step("CarPlay waits: channel kept, iAP2 session ended");
			end();
		} else {
			ask();
		}
	}

	/** Asks the server for the channel's session; with one running it ends that one first. */
	private void ask() {
		Chan c = chan;
		if (c == null || !c.open) return;
		if (held.contains(c.addr)) {
			w.step("CarPlay waits: no iAP2 session for " + c.addr);
			return;
		}
		int now = w.comp();
		if (now == USB_CARPLAY || now == USB_AUDIO) {
			// asked now, the server would start it after USB with no serial: ask again at USB's end
			w.step("Bluetooth iAP2 waits for the USB session to end");
			w.ev("bt.iap2-busy", c.addr);
			return;
		}
		if (inside != null) {
			// asked now, the server would end the session inside CarPlay: ask again at its end
			w.step("Bluetooth iAP2 waits: the phone's iAP2 runs inside CarPlay");
			w.ev("bt.iap2-busy", c.addr);
			return;
		}
		live = c;
		pending++;
		w.session(c.addr);
		w.step("starting iAP2 over Bluetooth");
	}

	private void end() {
		if (live == null) return;
		live = null;
		w.session(null);
	}

	/** The session inside CarPlay: the server finishes a Bluetooth one first. */
	private void inside(String addr) {
		live = null; // its bytes stop now; its end comes from the server
		inside = addr;
		insideAsks++;
		w.inside(addr);
		w.step("iAP2 moves inside the CarPlay connection: " + addr);
	}

	private void insideEnd() {
		inside = null;
		if (insideUp != null) w.inside(null);
		// one still starting is ended when it reports in
	}

	private void insideStarted(int result, String serial) {
		if (insideAsks > 0) insideAsks--;
		String a = inside;
		if (a == null) {
			if (result != 0 && insideAsks == 0) w.inside(null); // asked off while it started
			return;
		}
		if (insideAsks > 0) return; // an older start of ours
		if (result == 0) {
			inside = null;
			w.step("iAP2 inside CarPlay did not start");
			w.ev("bt.cp-iap2-fail", a);
		} else if (!a.equals(insideUp)) {
			insideUp = a;
			w.step("iAP2 session running inside the CarPlay connection");
			w.ev("bt.cp-iap2-up", a);
		}
	}

	private void insideEnded() {
		String a = insideUp;
		insideUp = null;
		if (insideAsks == 0) inside = null; // else a newer start of ours follows
		if (a != null) {
			w.step("iAP2 inside CarPlay ended");
			w.ev("bt.cp-iap2-down", a);
		}
		if (inside == null && live == null && chan != null && chan.open && !held.contains(chan.addr)) {
			w.step("iAP2 inside CarPlay ended: Bluetooth iAP2 again");
			ask();
		}
	}

	private void sessionStarted(int result, int comp, String serial) {
		if (comp == INSIDE) {
			insideStarted(result, serial);
			return;
		}
		if (comp != COMP) return;
		if (pending > 0) pending--;
		Chan c = live;
		if (c == null || pending > 0) return; // ended since, or an older start of ours
		if (result == 0) {
			live = null;
			w.step("iAP2 over Bluetooth did not start");
			w.ev("bt.iap2-fail", c.addr + " why=start");
		} else if (!c.addr.equals(serial)) {
			// asked just as a USB session began, ours waited behind it and lost its serial there
			ask();
		} else if (!c.addr.equals(upAddr)) {
			upAddr = c.addr;
			w.step("iAP2 session running on the CarPlay channel");
			w.ev("bt.iap2-up", c.addr);
		}
	}

	private void sessionEnded(int comp) {
		if (comp == INSIDE) {
			insideEnded();
		} else if (comp == COMP) {
			if (pending == 0) live = null; // the server ended it, not to start ours again
			if (upAddr != null) {
				String a = upAddr;
				upAddr = null;
				w.step("iAP2 over Bluetooth ended");
				w.ev("bt.iap2-down", a);
			}
		} else if (comp == USB_CARPLAY || comp == USB_AUDIO) {
			if (live != null) return; // ours starts now, if it waited behind this one
			pending = 0; // one that waited and was ended meanwhile never gets an answer
			if (chan != null && chan.open && !held.contains(chan.addr)) {
				w.step("USB iAP2 ended: Bluetooth iAP2 again");
				ask();
			}
		}
	}

	private void opened(Chan c) {
		if (c != chan) return;
		c.open = true;
		w.step("CarPlay channel open: " + c.addr);
		w.ev("bt.spp-up", c.addr);
		ask();
	}

	private void failed(Chan c) {
		if (c != chan) return;
		chan = null;
		w.step("CarPlay channel did not open: " + c.addr);
		w.ev("bt.spp-fail", c.addr);
	}

	// ---- the channel's thread ----

	/** Phone bytes: into the server while our session runs, else nowhere (as the factory's own path). */
	private void read(Chan c, byte[] b, int n) {
		if (live != c || w.comp() != COMP) {
			if (c.dropped++ == 0) w.step("phone bytes with no iAP2 session to take them: dropped");
			return;
		}
		if (c.got++ == 0) w.step("first bytes from the phone: " + n);
		byte[] d = new byte[n];
		System.arraycopy(b, 0, d, 0, n);
		w.feed(d);
	}

	/** One channel: connects, then reads until the phone or we close it. */
	private final class Chan extends Thread {
		final String addr;
		private volatile Sock sock;
		private volatile boolean closed;
		volatile OutputStream out;
		boolean open; // owner thread
		int dropped, got; // this thread
		int sent; // the writer thread

		Chan(String addr) {
			super("yawl-link-in");
			this.addr = addr;
		}

		@Override
		public void run() {
			InputStream in;
			try {
				Sock s = w.socket(addr);
				sock = s;
				if (closed) throw new IOException("closed");
				s.connect();
				out = s.out();
				in = s.in();
			} catch (Throwable t) {
				close();
				w.post(new Runnable() {
					@Override
					public void run() {
						failed(Chan.this);
					}
				});
				return;
			}
			w.post(new Runnable() {
				@Override
				public void run() {
					opened(Chan.this);
				}
			});
			byte[] b = new byte[4096];
			try {
				for (int n; (n = in.read(b)) > 0;)
					read(this, b, n);
			} catch (Throwable t) {
				// the phone went, or we closed it
			}
			close();
			w.post(new Runnable() {
				@Override
				public void run() {
					if (Chan.this == chan) drop("CarPlay channel closed");
				}
			});
		}

		void close() {
			closed = true;
			Sock s = sock;
			if (s != null) s.close();
		}
	}
}
