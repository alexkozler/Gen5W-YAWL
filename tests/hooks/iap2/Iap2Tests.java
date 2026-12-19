package com.yawl.hooks.iap2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Host tests for the iAP2 server hooks' pure parts: reading a parameter or the bytes for the phone out of
 * a notification, Wi-Fi names. The CarPlay channel has its own: LinkTests.
 */
public final class Iap2Tests {
	private static int failed;

	public static int run() {
		failed = 0;
		// the wireless CarPlay status as the server's library lays it out: one item, id 0, an int
		eq("status available", 1, Items.intParam(src(1, 0, 0, 1, 1), 0, -1));
		eq("status unavailable", 0, Items.intParam(src(1, 0, 0, 1, 0), 0, -1));
		eq("empty group", -1, Items.intParam(src(0), 0, -1));
		eq("int item without values", -1, Items.intParam(src(1, 0, 8, 0), 0, -1));
		// other items first: a blob, strings, longs, a nested group, then ours
		Fake f = src(5);
		f.add(7, 11).blob(new byte[] {1, 2, 3});
		f.add(3, 10, 2).str("a").str("b");
		f.add(4, 3, 2, 0L, 0L);
		f.add(9, 13, 1, 2, 1, 0, 1, 5, 2, 11).blob(new byte[] {9});
		f.add(0, 5, 1, 1);
		eq("after other kinds", 1, Items.intParam(f, 0, -1));
		// the wanted id inside a nested group is not ours: the top level has none
		Fake n = src(1, 2, 13, 1, 1, 0, 0, 1, 1);
		eq("nested id 0 is not the top level's", -1, Items.intParam(n, 0, -1));
		// garbage stops the walk instead of reading on
		eq("garbage count", -1, Items.intParam(src(1 << 30), 0, -1));
		eq("unknown type", -1, Items.intParam(src(2, 5, 77, 0, 0, 1, 1), 0, -1));
		eq("file descriptors stop it", -1, Items.intParam(src(2, 5, 14, 1, 0, 0, 1, 1), 0, -1));
		eq("short parcel", -1, Items.intParam(src(3, 1, 0, 1), 0, -1));
		// the car's announcements, as the daemon's Link reads them
		String up = "android.bluetooth.device.action.ACL_CONNECTED", down = "android.bluetooth.device.action.ACL_DISCONNECTED";
		eq("link up", "bt.acl-up AA:01 cp=1", News.bluetooth(up, "AA:01", -1, -1, "1"));
		String list = "android.bluetooth.device.action.UUID";
		eq("link up, services not read yet", "bt.acl-up AA:01 cp=?", News.bluetooth(up, "AA:01", -1, -1, "?"));
		eq("services read", "bt.services AA:01 cp=1", News.bluetooth(list, "AA:01", -1, -1, "1"));
		eq("services not read", null, News.bluetooth(list, "AA:01", -1, -1, "?"));
		eq("link down", "bt.acl-down AA:01 cp=0", News.bluetooth(down, "AA:01", -1, -1, "0"));
		eq("hands-free", "bt.hf AA:01 2 prev=1 cp=1",
				News.bluetooth("com.broadcom.bt.hfdevice.profile.action.CONNECTION_STATE_CHANGED", "AA:01", 2, 1, "1"));
		eq("music", "bt.media AA:01 0 prev=3 cp=0",
				News.bluetooth("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED", "AA:01", 0, 3, "0"));
		eq("channel asked, CarPlay", "proj.spp addr=AA:01 type=cp", News.spp("AA:01", 1));
		eq("channel asked, Android Auto", "proj.spp addr=AA:01 type=aa", News.spp("AA:01", 2));
		eq("channel asked, no address", null, News.spp("", 1));
		eq("power", "acc-on delay off 7", News.power(0) + " " + News.power(6) + " " + News.power(255) + " " + News.power(7));
		eq("every announcement once", News.ALL.length, new java.util.HashSet<String>(Arrays.asList(News.ALL)).size());
		// Wi-Fi names and keys go to the phone without Android's quotes
		eq("quoted", "Car", Items.unquote("\"Car\""));
		eq("bare", "Car", Items.unquote("Car"));
		eq("one quote", "\"Car", Items.unquote("\"Car"));
		eq("only quotes", "", Items.unquote("\"\""));
		eq("null", null, Items.unquote(null));
		eq("inner quotes stay", "a\"b", Items.unquote("\"a\"b\""));
		yes("empty null", Items.empty(null));
		yes("empty blank", Items.empty(""));
		yes("empty quotes", Items.empty("\"\""));
		yes("not empty", !Items.empty("x"));
		// the identification's Wi-Fi feature: on for wireless CarPlay, a USB session gets the factory switch back
		eq("wifi on for Bluetooth CarPlay", 1, Items.wifiFeature(0, 4, false, null));
		eq("wifi on for the CarPlay client", 1, Items.wifiFeature(0, 5, false, null));
		eq("wifi stays for Bluetooth CarPlay", 1, Items.wifiFeature(1, 4, true, null));
		eq("USB untouched when not ours", 0, Items.wifiFeature(0, 1, false, null));
		eq("USB keeps the switch's on", 1, Items.wifiFeature(1, 1, false, null));
		eq("USB after ours: off again", 0, Items.wifiFeature(1, 1, true, ""));
		eq("USB after ours: switch on", 1, Items.wifiFeature(1, 1, true, "T"));
		eq("USB after ours: switch off", 0, Items.wifiFeature(1, 2, true, "f"));
		eq("plain Bluetooth after ours", 0, Items.wifiFeature(1, 3, true, null));

		return failed;
	}

	/** A parcel of the given ints; past its end it reads as an Android Parcel does: zeros. */
	static Fake src(int... ints) {
		Fake f = new Fake();
		for (int i : ints)
			f.v.add(i);
		return f;
	}

	static final class Fake implements Items.Src {
		final List<Object> v = new ArrayList<Object>();
		int at;

		Fake add(int... ints) {
			for (int i : ints)
				v.add(i);
			return this;
		}

		Fake add(int id, int type, int count, long a, long b) {
			v.add(id);
			v.add(type);
			v.add(count);
			v.add(a);
			v.add(b);
			return this;
		}

		Fake blob(byte[] b) {
			v.add(b);
			return this;
		}

		Fake str(String s) {
			v.add(s);
			return this;
		}

		private Object next() {
			return at < v.size() ? v.get(at++) : null;
		}

		@Override
		public int i() {
			Object o = next();
			return o instanceof Integer ? (Integer) o : 0;
		}

		@Override
		public long l() {
			Object o = next();
			return o instanceof Long ? (Long) o : 0;
		}

		@Override
		public String s() {
			Object o = next();
			return o instanceof String ? (String) o : null;
		}

		@Override
		public byte[] b() {
			Object o = next();
			return o instanceof byte[] ? (byte[]) o : null;
		}
	}

	private static void eq(String what, Object want, Object got) {
		if (want == null ? got != null : !want.equals(got)) fail(what + ": want " + want + ", got " + got);
	}

	private static void same(String what, byte[] want, byte[] got) {
		if (!Arrays.equals(want, got)) fail(what + ": want " + Arrays.toString(want) + ", got " + Arrays.toString(got));
	}

	private static void yes(String what, boolean ok) {
		if (!ok) fail(what);
	}

	private static void fail(String what) {
		failed++;
		System.out.println("  iap2: " + what);
	}
}
