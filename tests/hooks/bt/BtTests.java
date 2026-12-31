package com.yawl.hooks.bt;

import android.bluetooth.BluetoothDevice;

import com.broadcom.bt.service.btcmservice.HfDeviceBTCMService;

import java.lang.reflect.Field;

/** Host tests for the Bluetooth app hook: which phones CarPlay keeps off hands-free, and when the first call goes out. */
public final class BtTests {
	private static int failed;

	/** The factory's service while CarPlay runs or not, with the reason it was told. */
	private static final class Service extends HfDeviceBTCMService {
		private final boolean carPlay;
		private final int reason;
		private int state;
		private String connecting, here;
		private boolean valet, cleared;
		private BluetoothDevice paired; // the only phone it knows
		private boolean connected;
		private String first;

		Service(boolean carPlay, int reason) {
			this.carPlay = carPlay;
			this.reason = reason;
		}

		@Override
		public boolean dK() {
			return carPlay;
		}

		@Override
		public int dL() {
			return reason;
		}

		@Override
		public String dJ() {
			return here;
		}

		@Override
		public boolean ar(String addr) {
			return IPHONE.equals(addr);
		}

		@Override
		public int btcmGetCurrentState() {
			return state;
		}

		@Override
		public String yawlConnecting() {
			return connecting;
		}

		@Override
		public boolean yawlValet() {
			return valet;
		}

		@Override
		public void yawlOthersStay() {
			cleared = true;
		}

		@Override
		public BluetoothDevice as(String addr) {
			return PIXEL.equals(addr) ? paired : null;
		}

		@Override
		public boolean S(BluetoothDevice phone) {
			return connected;
		}

		@Override
		public void yawlCallFirst(String addr) {
			first = addr;
		}
	}

	private static final String IPHONE = "02:00:00:00:00:01", PIXEL = "02:00:00:00:00:02";

	/** The factory's look at who has to leave, with a phone connecting (or null) and the CarPlay phone here (or null). */
	private static Service look(int reason, int state, String connecting, String here) {
		Service s = new Service(true, reason);
		s.state = state;
		s.connecting = connecting;
		s.here = here;
		return s;
	}

	/** Whom the car calls first once CarPlay is over, with Android Auto on this phone (none: ""). */
	private static String first(String aa, boolean paired, boolean connected) throws Exception {
		Service s = new Service(false, 0);
		if (paired) { // Android's class cannot be made on the PC in the usual way
			Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
			f.setAccessible(true);
			s.paired = (BluetoothDevice) f.getType().getMethod("allocateInstance", Class.class).invoke(f.get(null), BluetoothDevice.class);
		}
		s.connected = connected;
		Music.phone(aa, null);
		String told = Music.comesFirst(s);
		return told == s.first ? told : "told " + told + ", called " + s.first;
	}

	public static int run() throws Exception {
		failed = 0;
		check("no CarPlay: every phone as stock", !Others.out(new Service(false, 0), null) && !Others.out(new Service(false, 1), null));
		check("CarPlay on USB: as stock", Others.out(new Service(true, 0), null) && !Others.stay(new Service(true, 0)));
		check("CarPlay over Wi-Fi: the others stay", Others.stay(new Service(true, 1)));
		check("no phone given: as stock", Others.out(new Service(true, 1), null));
		int in = Others.CONNECTING, on = Others.CONNECTED;
		check("another phone connects: it may", Others.keeps(look(1, in, PIXEL, null)) && Others.keeps(look(1, in, PIXEL, IPHONE)));
		check("the CarPlay phone connects: stock ends that", !Others.keeps(look(1, in, IPHONE, null)));
		check("who connects is not known yet: stock looks again", !Others.keeps(look(1, in, null, null)));
		check("the CarPlay phone is on Bluetooth: stock drops it", !Others.keeps(look(1, on, null, IPHONE)));
		Service s = look(1, on, null, null);
		check("others are connected: they stay", Others.keeps(s) && s.cleared);
		check("nothing connected: stock", !Others.keeps(look(1, 0, null, null)));
		check("CarPlay on USB: stock looks", !Others.keeps(look(0, on, null, null)) && !Others.keeps(look(0, in, PIXEL, null)));
		s = look(1, on, null, null);
		s.valet = true;
		check("valet mode: stock looks", !Others.keeps(s) && !s.cleared);
		check("CarPlay is over beside Android Auto: its phone is called first", PIXEL.equals(first(PIXEL, true, false)));
		check("its phone is connected: as stock", first(PIXEL, true, true) == null);
		check("no Android Auto: as stock, the iPhone first", first("", true, false) == null);
		check("a phone Bluetooth does not know (on the cable only): as stock", first(IPHONE, true, false) == null);
		Music.phone(PIXEL, null);
		check("Android Auto on one phone: any other may be given up when it is lost", Music.onOther(IPHONE) && !Music.onOther(PIXEL));
		Music.phone("", null);
		check("no Android Auto: none", !Music.onOther(IPHONE) && !Music.onOther(PIXEL));
		return failed;
	}

	private static void check(String what, boolean ok) {
		if (ok) return;
		System.out.println("  " + what);
		failed++;
	}
}
