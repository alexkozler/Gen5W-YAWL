package com.yawl.ev.iap2;

import com.tcc.iap2.Iap2NotiMsg;

import com.yawl.ev.car.Energy;
import com.yawl.ev.car.Expert;
import com.yawl.ev.car.Learn;
import com.yawl.ev.car.Plugs;

import java.io.FileOutputStream;
import java.util.Arrays;

/**
 * Host tests for YAWL EV's CarPlay side: the identification rewrite, the bytes of what Apple Maps gets, and
 * what a route update says of the next stop. The status goes to the file ev.status for apple_maps.py.
 */
public final class Iap2EvTests {
	private static int failed;

	public static int run() throws Exception {
		failed = 0;
		ident();
		params();
		status();
		stops();
		trip();
		eq("route guidance wanted: preconditioning is on until switched off (no switch file here)", Boolean.TRUE, Ev.routeWanted(null));
		eq("vehicle status events off the path ignored", true, ignored());
		eq("asked for, not any more, the link gave up; one timeout and all else say nothing", "1 0 0 -1 -1 -1",
				Ev.asks(15) + " " + Ev.asks(16) + " " + Ev.asks(53) + " " + Ev.asks(51) + " " + Ev.asks(0) + " " + Ev.asks(120));
		return failed;
	}

	// a message laid out like the factory's: name, ..., 20 vehicle info, 43, 60 features, 100 last
	private static Iap2NotiMsg factory(boolean info, boolean engine, int[] statusIds) {
		Iap2NotiMsg m = new Iap2NotiMsg();
		Iap2NotiMsg.Iap2ObjGroup root = m.getItemGroup();
		root.addObject(1, Ident.STRING, new String[] {"head unit"});
		root.addObject(12, 1, new int[] {1});
		if (info) {
			Iap2NotiMsg.Iap2ObjGroup g = m.createIap2NotiObjGroup();
			g.addObject(Ident.INFO_NAME, Ident.STRING, new String[] {"car"});
			if (engine) g.addObject(Ident.INFO_ENGINE, Ident.ENUM, new int[] {0});
			g.addObject(6, Ident.STRING, new String[] {"x"});
			g.addObject(8, 1, new int[] {3});
			root.addObject(Ident.VEHICLE_INFO, Ident.GROUP, new Iap2NotiMsg.Iap2ObjGroup[] {g});
		}
		if (statusIds != null) {
			Iap2NotiMsg.Iap2ObjGroup g = m.createIap2NotiObjGroup();
			g.addObject(Ident.STATUS_NAME, Ident.STRING, new String[] {"vehicle status"});
			for (int id : statusIds) g.addObject(id);
			root.addObject(Ident.VEHICLE_STATUS, Ident.GROUP, new Iap2NotiMsg.Iap2ObjGroup[] {g});
		}
		Iap2NotiMsg.Iap2ObjGroup f = m.createIap2NotiObjGroup();
		f.addObject(3);
		f.addObject(17);
		root.addObject(43, Ident.GROUP, new Iap2NotiMsg.Iap2ObjGroup[] {m.createIap2NotiObjGroup()});
		root.addObject(Ident.FEATURES, Ident.GROUP, new Iap2NotiMsg.Iap2ObjGroup[] {f});
		root.addObject(Ident.LAST);
		return m;
	}

	private static int[] ids(Iap2NotiMsg.Iap2ObjGroup g) {
		int[] r = new int[g.getItemCnt()];
		for (int i = 0; i < r.length; i++) r[i] = g.getItemId(i);
		return r;
	}

	private static Iap2NotiMsg.Iap2ObjGroup sub(Iap2NotiMsg.Iap2ObjGroup root, int id) {
		for (int i = 0; i < root.getItemCnt(); i++) {
			if (root.getItemId(i) == id) return root.getGroupArrayByIndex(i)[0];
		}
		return null;
	}

	private static void ident() {
		Iap2NotiMsg in = factory(true, false, null);
		int before = in.getItemGroup().getItemCnt();
		Iap2NotiMsg out = Ident.electric(in, true);
		Iap2NotiMsg.Iap2ObjGroup root = out.getItemGroup();
		eq("factory message left as it was", before, in.getItemGroup().getItemCnt());
		eq("root order: vehicle status right after vehicle info", "[1, 12, 20, 21, 43, 60, 100]", Arrays.toString(ids(root)));
		Iap2NotiMsg.Iap2ObjGroup info = sub(root, Ident.VEHICLE_INFO);
		eq("engine type after the name", "[1, 2, 6, 8]", Arrays.toString(ids(info)));
		eq("engine type electric", 2, info.getIntArrayByIndex(1)[0]);
		eq("engine type is an enum", Ident.ENUM, info.getItemParamType(1));
		eq("status offers range and warning", "[1, 11, 15]", Arrays.toString(ids(sub(root, Ident.VEHICLE_STATUS))));
		eq("features with vehicle status", "[3, 17, 19]", Arrays.toString(ids(sub(root, Ident.FEATURES))));

		out = Ident.electric(factory(true, false, null), false);
		eq("a library we do not know: the engine type alone", "[1, 12, 20, 43, 60, 100]", Arrays.toString(ids(out.getItemGroup())));
		eq("with it in", "[1, 2, 6, 8]", Arrays.toString(ids(sub(out.getItemGroup(), Ident.VEHICLE_INFO))));
		eq("and the features as they were", "[3, 17]", Arrays.toString(ids(sub(out.getItemGroup(), Ident.FEATURES))));

		out = Ident.electric(factory(true, true, null), true);
		info = sub(out.getItemGroup(), Ident.VEHICLE_INFO);
		eq("factory engine type replaced, not doubled", "[1, 2, 6, 8]", Arrays.toString(ids(info)));
		eq("replaced engine type is electric", 2, info.getIntArrayByIndex(1)[0]);

		out = Ident.electric(factory(true, false, new int[] {3, 4, 11}), true);
		eq("factory status kept in order, no double range", "[1, 3, 4, 11, 15]",
				Arrays.toString(ids(sub(out.getItemGroup(), Ident.VEHICLE_STATUS))));
		eq("one vehicle status group", "[1, 12, 20, 21, 43, 60, 100]", Arrays.toString(ids(out.getItemGroup())));

		out = Ident.electric(factory(false, false, null), true);
		eq("no vehicle info: status goes before the last item", "[1, 12, 43, 60, 21, 100]", Arrays.toString(ids(out.getItemGroup())));
	}

	private static void params() {
		eq("each kind", "0004001e 0005000b02 00060003ffff 00080016000129f8 0007001a484900",
				hex(new Params().flag(30).bytes()) + " " + hex(new Params().u8(11, 2).bytes()) + " " + hex(new Params().u16(3, 65535).bytes())
						+ " " + hex(new Params().u32(22, 76280).bytes()) + " " + hex(new Params().text(26, "HI").bytes()));
		byte[] b = new Params().u8(1, 7).flag(4).u32(22, 5).bytes();
		eq("found", "4 9 13 -1", Params.find(b, 0, b.length, 1) + " " + Params.find(b, 0, b.length, 4) + " " + Params.find(b, 0, b.length, 22)
				+ " " + Params.find(b, 0, b.length, 5));
		eq("a length that leads out of it", -1, Params.find(new byte[] {0, 9, 0, 1, 2}, 0, 5, 1));
		eq("a length of nothing", -1, Params.find(new byte[] {0, 0, 0, 1, 2}, 0, 5, 1));
		// CCS1 and J1772, 235 and 11 kW
		eq("plugs, North America", "0005000b00 0005000b02 0008000c000395f8 0008000e00002af8".replace(" ", ""), hex(Maps.plugs(Plugs.CCS1, Plugs.NONE, 235)));
		eq("plugs, Europe", "0005000b01 0005000b04 0008000d000395f8 0008001000002af8".replace(" ", ""), hex(Maps.plugs(Plugs.CCS2, Plugs.NONE, 235)));
		eq("and an adapter for Superchargers: 125 kW at most there", "0005000b00 0005000b02 0005000b07 0008000c000395f8 0008000e00002af8 000800130001e848".replace(" ", ""),
				hex(Maps.plugs(Plugs.CCS1, Plugs.NACS_DC, 235)));
		eq("one for AC too, a car that takes less than that", "0005000b00 0005000b02 0005000b07 0005000b08 0008000c00011170 0008000e00002af8 0008001300011170 0008001400002af8".replace(" ", ""),
				hex(Maps.plugs(Plugs.CCS1, Plugs.NACS_ALL, 70)));
		eq("plugs not known", null, Maps.plugs(Plugs.UNKNOWN, Plugs.NACS_ALL, 235));
		eq("the offer", "0004000300040006000400150004001e", hex(Maps.offer()));
		eq("the range alone", "0006000b01f40005000f01", hex(Maps.range(500, true)));
		eq("no range", "0005000f00", hex(Maps.range(-1, false)));
		eq("fastest charging: ours, and by size", "235.0 96.0", Maps.fastest(Expert.NONE, 77400) + " " + Maps.fastest(Expert.NONE, 64000));
	}

	private static void status() throws Exception {
		Energy n = new Energy();
		n.wh = 49014;
		n.full = 70000;
		n.size = 77400;
		n.drain = 2600;
		byte[] b = Maps.status(n, 140, 310, false, Expert.NONE, Learn.NONE);
		FileOutputStream o = new FileOutputStream(System.getProperty("ev.status"));
		o.write(b);
		o.close();
		n.wh = 49038;
		eq("a few Wh more say nothing new", true, Arrays.equals(b, Maps.status(n, 140, 310, false, Expert.NONE, Learn.NONE)));
		n.wh = 49060;
		eq("a step of 0.1 kWh does", false, Arrays.equals(b, Maps.status(n, 140, 310, false, Expert.NONE, Learn.NONE)));
		eq("no energy known: the range, both ways", "000600030136000500060000" + "06000b01360005000f00", hex(Maps.status(null, 140, 310, false, Expert.NONE, Learn.NONE)));
		Energy other = new Energy();
		other.wh = 5000;
		other.full = other.size = 64000;
		b = Maps.status(other, 16, 20, true, Expert.NONE, Learn.NONE);
		eq("nearly empty: no range when full from it", -1, Params.find(b, 0, b.length, 30));
		eq("draw not known yet: our figure", true, new String(b, "US-ASCII").contains("\"vehicle_auxiliary_power_w\":400,"));
	}

	/** Route updates: 22 what the stop is, 23 each of its plugs (0 type, 1 volts, 2 watts). */
	/** The phone's states of a route, as an EV6's logs have them (NEMESIS's EV routing, pull request 20). */
	private static void trip() {
		Trip t = new Trip();
		eq("no route yet", "- -1", says(t));
		t.fast = true;
		t.to("Fast Co", true);
		t.meters = 9000;
		eq("a route to a charger", "charger 9000", says(t, Trip.SET));
		eq("a new way: still to it", "charger 9000", says(t, Trip.REROUTING));
		eq("no route in between: what the car was told holds", "between 9000", says(t, Trip.NONE));
		eq("loading: the same", "between 9000", says(t, Trip.LOADING));
		eq("the new way is there, the charger still known", "charger 9000", says(t, Trip.SET));
		eq("the route ends: at once, nothing is left", "- -1", says(t, Trip.NONE));
		t.fast = true;
		t.to("Fast Co", true);
		says(t, Trip.SET, Trip.REROUTING, Trip.NONE);
		t.clear();
		eq("given up while it looked for a way (routeOver)", "- -1", says(t));
		eq("and the next route's start is no new way", "- -1", says(t, Trip.LOADING, Trip.NONE));
		t.fast = true;
		t.to("Fast Co", true);
		says(t, Trip.SET, Trip.REROUTING, Trip.NONE);
		t.fast = false;
		eq("the new way has no charger: over", "- -1", says(t, Trip.SET));
		t.fast = true;
		t.to("Home", false);
		eq("another place, its charger not spoken of: none", "- -1", says(t, Trip.SET));
		t.to("Electrify America", false);
		eq("its name tells", "charger -1", says(t, Trip.SET));
		eq("rerouting, then arrived: over", "- -1", says(t, Trip.REROUTING, Trip.ARRIVED));
	}

	private static String says(Trip t, int... states) {
		for (int s : states) {
			t.state = s;
			t.updated();
		}
		return (t.charger() ? "charger " : t.between() ? "between " : "- ") + t.meters;
	}

	private static void stops() {
		eq("a fast charger by its plug", true, Maps.fast(stop(1, plug(0, 0))));
		eq("by its power", true, Maps.fast(stop(3, plug(8, 150000))));
		eq("the second plug is the fast one", true, Maps.fast(stop(2, plug(2, 7000), plug(1, 0))));
		eq("a slow one", false, Maps.fast(stop(1, plug(2, 11000), plug(8, 19000))));
		eq("a charging station that does not say more", null, Maps.fast(stop(1)));
		eq("not a charging station", null, Maps.fast(stop(0, plug(0, 150000))));
		eq("nothing about a stop", null, Maps.fast(new Params().u8(1, 1).bytes()));
		eq("cut short", null, Maps.fast(new byte[] {0, 5, 0, 22}));
	}

	private static byte[] plug(int type, long watts) {
		Params p = new Params().u8(0, type).u16(1, 400);
		return (watts > 0 ? p.u32(2, watts) : p).bytes();
	}

	private static byte[] stop(int what, byte[]... plugs) {
		java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
		byte[] b = new Params().u8(1, 1).u8(22, what).bytes();
		o.write(b, 0, b.length);
		for (byte[] p : plugs) {
			o.write(0);
			o.write(p.length + 4);
			o.write(0);
			o.write(23);
			o.write(p, 0, p.length);
		}
		return o.toByteArray();
	}

	private static String hex(byte[] b) {
		StringBuilder s = new StringBuilder();
		for (byte x : b) s.append(String.format("%02x", x & 0xff));
		return s.toString();
	}

	/** Events other than 0, 15, 16 and 53 leave the server alone (they come by thousands). */
	private static boolean ignored() {
		for (int what : new int[] {1, 5, 14, 17, 29, 120}) Ev.event(what);
		return true;
	}

	static void eq(String what, Object want, Object got) {
		if (want == null ? got == null : want.equals(got)) return;
		failed++;
		System.out.println("  FAIL " + what + ": want " + want + ", got " + got);
	}
}
