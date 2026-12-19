package com.yawl.hooks.iap2;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Host tests for the CarPlay channel in the iAP2 server: fake sockets and a fake server, real channel
 * threads. This test's thread is the server's main thread: it runs what the link posts there.
 */
public final class LinkTests {
	private static int failed;
	static final String A = "AA:BB:CC:00:00:01", B = "AA:BB:CC:00:00:02";

	public static int run() {
		failed = 0;
		Car c = new Car();
		Link l = new Link(c);

		// the daemon names the phone: channel open, then the server's Bluetooth CarPlay session with its address
		l.command("spp", A.toLowerCase());
		until(c, "session " + A);
		eq("open", "bt.cmd spp " + A + " ok=1, bt.spp-up " + A + ", session " + A, c.take());
		l.command("spp", A);
		eq("asked again while open: says where it stands", "bt.spp-up " + A + ", bt.cmd spp " + A + " ok=1", c.take());
		c.comp = 4;
		l.started(1, 4, A);
		until(c, "bt.iap2-up " + A);
		c.take();
		// phone bytes into the server, server bytes to the phone
		Sock s = c.sock(A);
		s.phone(1, 2, 3);
		yes("phone bytes fed", c.fedUntil(1) && Arrays.equals(c.fed(0), new byte[] {1, 2, 3}));
		yes("server bytes taken by our session", l.out(new byte[] {9, 8}));
		yes("server bytes written", Arrays.equals(s.written(), new byte[] {9, 8}));
		yes("first bytes each way on the timeline, once", c.stepUntil("first iAP2 bytes to the phone: 2")
				&& c.stepUntil("first bytes from the phone: 3"));

		// a USB session takes the server: ours ends; when USB ends, ours is asked again
		c.comp = 1;
		l.ended(4);
		until(c, "bt.iap2-down " + A);
		s.phone(7); // nobody's: dropped
		yes("bytes with no session dropped", c.stepUntil("phone bytes with no iAP2 session"));
		yes("not our session: left to the factory", !l.out(new byte[] {6}));
		yes("no bytes to the phone without our session", Arrays.equals(s.written(), new byte[] {9, 8}));
		c.comp = 0;
		l.ended(1);
		until(c, "session " + A);
		c.comp = 4;
		l.started(1, 4, A);
		until(c, "bt.iap2-up " + A);
		eq("USB ended: asked again", "bt.iap2-down " + A + ", session " + A + ", bt.iap2-up " + A, c.take());
		s.phone(5);
		yes("bytes while nobody's session were dropped", c.fedUntil(2) && Arrays.equals(c.fed(1), new byte[] {5}));

		// held: session ended, channel kept; asked while USB runs: busy, then asked at USB's end
		l.command("hold", A);
		l.ended(4);
		until(c, "bt.iap2-down " + A);
		eq("hold", "session null, bt.cmd hold " + A + " ok=1, bt.iap2-down " + A, c.take());
		c.comp = 1;
		l.command("hold-off", A);
		eq("hold-off while USB runs: busy", "bt.iap2-busy " + A + ", bt.cmd hold-off " + A + " ok=1", c.take());
		c.comp = 0;
		l.ended(2);
		until(c, "session " + A);
		c.take();
		// started without its serial (it waited behind USB): asked again with it
		c.comp = 4;
		l.started(1, 4, null);
		until(c, "session " + A);
		l.ended(4);
		l.started(1, 4, A);
		until(c, "bt.iap2-up " + A);
		eq("serial lost behind USB: asked again", "session " + A + ", bt.iap2-up " + A, c.take());

		// a fresh session on the same channel: the old one's end is part of it
		l.command("iap2-restart", null);
		l.ended(4);
		l.started(1, 4, A);
		until(c, "bt.iap2-up " + A);
		eq("restart", "session " + A + ", bt.cmd iap2-restart ok=1, bt.iap2-down " + A + ", bt.iap2-up " + A, c.take());
		// a start that fails
		l.command("iap2-restart", A);
		l.ended(4);
		l.started(0, 4, A);
		until(c, "bt.iap2-fail");
		eq("start failed", "session " + A + ", bt.cmd iap2-restart " + A + " ok=1, bt.iap2-down " + A + ", bt.iap2-fail " + A
				+ " why=start", c.take());

		// the phone closes the channel
		l.command("iap2-restart", A);
		l.started(1, 4, A);
		until(c, "bt.iap2-up " + A);
		c.take();
		s.eof();
		until(c, "bt.spp-down " + A);
		eq("phone closed it", "session null, bt.iap2-down " + A + ", bt.spp-down " + A, c.take());
		l.ended(4);
		pump(c);
		eq("the server's end after ours: nothing more", "", c.take());
		l.command("link-end", A);
		eq("nothing to end", "bt.cmd link-end " + A + " ok=0", c.take());

		// a channel that does not open; then the latest phone wins
		c.refuse = true;
		l.command("spp", B);
		until(c, "bt.spp-fail " + B);
		c.take();
		c.refuse = false;
		c.comp = 0;
		l.command("spp", A);
		until(c, "session " + A);
		l.command("spp", B);
		until(c, "session " + B);
		eq("latest phone wins", "bt.cmd spp " + A + " ok=1, bt.spp-up " + A + ", session " + A + ", session null, bt.spp-down " + A
				+ ", bt.cmd spp " + B + " ok=1, bt.spp-up " + B + ", session " + B, c.take());
		l.started(1, 4, A); // the dropped phone's start: not ours any more
		c.comp = 4;
		l.started(1, 4, B);
		until(c, "bt.iap2-up " + B);
		eq("only the latest start counts", "bt.iap2-up " + B, c.take());
		l.command("link-end", A);
		l.command("link-end", null);
		eq("link-end names the phone, or none", "bt.cmd link-end " + A + " ok=0, session null, bt.iap2-down " + B + ", bt.spp-down " + B
				+ ", bt.cmd link-end ok=1", c.take());
		pump(c);

		// wireless CarPlay runs: iAP2 moves inside it, the Bluetooth session gives way and waits
		c.comp = 0;
		l.command("spp", A);
		until(c, "session " + A);
		c.comp = 4;
		l.started(1, 4, A);
		until(c, "bt.iap2-up " + A);
		c.take();
		l.command("cp-link", A.toLowerCase());
		eq("cp-link", "inside " + A + ", bt.cmd cp-link " + A + " ok=1", c.take());
		yes("the Bluetooth session's bytes stop at once", !l.out(new byte[] {1}));
		l.command("cp-link", A);
		eq("asked again: not started twice", "bt.cmd cp-link " + A + " ok=1", c.take());
		c.comp = 5;
		l.ended(4); // the server finishes the Bluetooth session first
		l.started(1, 5, A);
		until(c, "bt.cp-iap2-up " + A);
		eq("inside CarPlay up", "bt.iap2-down " + A + ", bt.cp-iap2-up " + A, c.take());
		yes("its bytes are the CarPlay app's, not the channel's", !l.out(new byte[] {2}));
		Sock s2 = c.sock(A);
		s2.phone(4);
		yes("channel bytes while inside: dropped", c.stepUntil("phone bytes with no iAP2 session"));
		l.command("iap2-restart", A);
		eq("Bluetooth waits while inside", "bt.iap2-busy " + A + ", bt.cmd iap2-restart " + A + " ok=1", c.take());
		// CarPlay ends: the daemon ends it, Bluetooth iAP2 comes back on the open channel
		l.command("cp-link-end", A);
		eq("cp-link-end", "inside null, bt.cmd cp-link-end " + A + " ok=1", c.take());
		c.comp = 0;
		l.ended(5);
		until(c, "session " + A);
		eq("inside ended: Bluetooth again", "bt.cp-iap2-down " + A + ", session " + A, c.take());
		c.comp = 4;
		l.started(1, 4, A);
		until(c, "bt.iap2-up " + A);
		c.take();
		// the phone ends it itself; the daemon's late end finds nothing
		l.command("cp-link", A);
		c.comp = 5;
		l.ended(4);
		l.started(1, 5, A);
		until(c, "bt.cp-iap2-up " + A);
		c.take();
		c.comp = 0;
		l.ended(5);
		until(c, "session " + A);
		eq("phone ended it: Bluetooth again", "bt.cp-iap2-down " + A + ", session " + A, c.take());
		l.command("cp-link-end", A);
		eq("late end: nothing to end", "bt.cmd cp-link-end " + A + " ok=0", c.take());
		// ended while it was starting: ended when it reports in, once
		c.comp = 4;
		l.started(1, 4, A);
		until(c, "bt.iap2-up " + A);
		c.take();
		l.command("cp-link", A);
		l.command("cp-link-end", A);
		c.comp = 5;
		l.ended(4);
		l.started(1, 5, A);
		pump(c);
		eq("ended while starting", "inside " + A + ", bt.cmd cp-link " + A + " ok=1, bt.cmd cp-link-end " + A + " ok=1, bt.iap2-down "
				+ A + ", inside null", c.take());
		c.comp = 0;
		l.ended(5);
		until(c, "session " + A);
		c.take();
		// not during a USB session
		c.comp = 1;
		l.command("cp-link", A);
		eq("refused during USB", "bt.cmd cp-link " + A + " ok=0", c.take());
		c.comp = 0;
		l.command("link-end", null);
		pump(c);
		return failed;
	}

	/** Runs what the link posts to the main thread until the log has want (or 3 s pass). */
	static void until(Car c, String want) {
		long end = System.currentTimeMillis() + 3000;
		while (!c.has(want)) {
			try {
				Runnable r = c.main.poll(end - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
				if (r == null) {
					fail("waited for [" + want + "], have [" + c.peek() + "]");
					return;
				}
				r.run();
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	/** Runs what is posted within 200 ms. */
	static void pump(Car c) {
		try {
			for (Runnable r; (r = c.main.poll(200, TimeUnit.MILLISECONDS)) != null;)
				r.run();
		} catch (InterruptedException e) {
			// done
		}
	}

	/** The server, the Bluetooth stack and the timeline, as the link sees them. */
	static final class Car implements Link.World {
		final LinkedBlockingQueue<Runnable> main = new LinkedBlockingQueue<Runnable>();
		private final List<String> log = new ArrayList<String>();
		private final List<byte[]> fed = new ArrayList<byte[]>();
		private final List<Sock> socks = new ArrayList<Sock>();
		private final List<String> steps = new ArrayList<String>();
		volatile int comp;
		volatile boolean refuse;

		@Override
		public synchronized Link.Sock socket(String addr) {
			Sock s = new Sock(addr, !refuse);
			socks.add(s);
			return s;
		}

		synchronized Sock sock(String addr) {
			for (int i = socks.size() - 1; i >= 0; i--)
				if (socks.get(i).addr.equals(addr)) return socks.get(i);
			return null;
		}

		@Override
		public int comp() {
			return comp;
		}

		@Override
		public synchronized void session(String serial) {
			log.add("session " + serial);
		}

		@Override
		public synchronized void inside(String serial) {
			log.add("inside " + serial);
		}

		@Override
		public synchronized void feed(byte[] b) {
			fed.add(b);
			notifyAll();
		}

		synchronized boolean fedUntil(int n) {
			long end = System.currentTimeMillis() + 3000;
			while (fed.size() < n && System.currentTimeMillis() < end) {
				try {
					wait(100);
				} catch (InterruptedException e) {
					return false;
				}
			}
			return fed.size() == n;
		}

		synchronized byte[] fed(int i) {
			return fed.get(i);
		}

		@Override
		public void post(Runnable r) {
			main.add(r);
		}

		@Override
		public void send(Runnable r) {
			r.run();
		}

		@Override
		public synchronized void ev(String name, String args) {
			log.add(name + (args.length() > 0 ? " " + args : ""));
		}

		@Override
		public synchronized void step(String text) {
			steps.add(text);
			notifyAll();
		}

		synchronized boolean stepUntil(String prefix) {
			long end = System.currentTimeMillis() + 3000;
			while (System.currentTimeMillis() < end) {
				for (String x : steps)
					if (x.startsWith(prefix)) return true;
				try {
					wait(100);
				} catch (InterruptedException e) {
					return false;
				}
			}
			return false;
		}

		synchronized boolean has(String s) {
			for (String x : log)
				if (x.startsWith(s)) return true;
			return false;
		}

		synchronized String peek() {
			StringBuilder b = new StringBuilder();
			for (String x : log)
				b.append(b.length() > 0 ? ", " : "").append(x);
			return b.toString();
		}

		synchronized String take() {
			String s = peek();
			log.clear();
			return s;
		}
	}

	/** A channel: the phone's bytes go into a queue its reader takes from; an empty array is the end. */
	static final class Sock implements Link.Sock {
		final String addr;
		private final boolean ok;
		private final LinkedBlockingQueue<byte[]> phone = new LinkedBlockingQueue<byte[]>();
		private final ByteArrayOutputStream out = new ByteArrayOutputStream();

		Sock(String addr, boolean ok) {
			this.addr = addr;
			this.ok = ok;
		}

		void phone(int... b) {
			byte[] d = new byte[b.length];
			for (int i = 0; i < b.length; i++)
				d[i] = (byte) b[i];
			phone.add(d);
		}

		void eof() {
			phone.add(new byte[0]);
		}

		byte[] written() {
			synchronized (out) {
				return out.toByteArray();
			}
		}

		@Override
		public void connect() throws IOException {
			if (!ok) throw new IOException("refused");
		}

		@Override
		public InputStream in() {
			return new InputStream() {
				private byte[] cur;
				private int at;

				@Override
				public int read() throws IOException {
					byte[] b = new byte[1];
					return read(b, 0, 1) < 0 ? -1 : b[0] & 0xff;
				}

				@Override
				public int read(byte[] b, int off, int len) throws IOException {
					if (cur == null || at >= cur.length) {
						try {
							cur = phone.poll(20, TimeUnit.SECONDS); // never hang a test run
						} catch (InterruptedException e) {
							throw new IOException("interrupted");
						}
						at = 0;
						if (cur == null || cur.length == 0) {
							phone.add(new byte[0]);
							return -1;
						}
					}
					int n = Math.min(len, cur.length - at);
					System.arraycopy(cur, at, b, off, n);
					at += n;
					return n;
				}
			};
		}

		@Override
		public OutputStream out() {
			return new OutputStream() {
				@Override
				public void write(int b) {
					synchronized (out) {
						out.write(b);
					}
				}

				@Override
				public void write(byte[] b, int off, int len) {
					synchronized (out) {
						out.write(b, off, len);
					}
				}
			};
		}

		@Override
		public void close() {
			eof();
		}
	}

	private static void eq(String what, String want, String got) {
		if (!want.equals(got)) fail(what + ":\n    want [" + want + "]\n    got  [" + got + "]");
	}

	private static void yes(String what, boolean ok) {
		if (!ok) fail(what);
	}

	private static void fail(String what) {
		failed++;
		System.out.println("  link: " + what);
	}
}
