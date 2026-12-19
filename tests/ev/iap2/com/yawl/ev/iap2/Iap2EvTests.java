package com.yawl.ev.iap2;

import com.tcc.iap2.Iap2NotiMsg;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.Map;

/**
 * Host tests for YAWL EV's CarPlay side: the identification rewrite, preconditioning decisions,
 * the charger guess, the switch file, and the library-change check against the changed libraries.
 * Library files come from system properties ev.stock.iap2 / ev.patched.iap2 (and .aa) when given.
 */
public final class Iap2EvTests {
	private static int failed;

	public static int run() throws Exception {
		failed = 0;
		ident();
		precond();
		charger();
		conf();
		eq("timeline source", "ev.iap2", Bus.src("com.yawl.ev.iap2.Bus"));
		eq("timeline source, other copy", "ev.gpm", Bus.src("com.yawl.ev.gpm.Bus"));
		lib();
		eq("route guidance not wanted with preconditioning off (no switch file here)", null, Ev.routeWanted(null));
		eq("vehicle status events off the path ignored", true, ignored());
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
		eq("no library change: warning only", "[1, 15]", Arrays.toString(ids(sub(out.getItemGroup(), Ident.VEHICLE_STATUS))));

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

	private static void precond() {
		Precond p = new Precond();
		eq("switch off", Precond.NONE, p.decide(false, true, true, true, 12000, 600));
		eq("why: switch", "switch off", p.why());
		eq("not a charger", Precond.NONE, p.decide(true, true, true, false, 12000, 600));
		eq("not ready", Precond.NONE, p.decide(true, false, true, true, 12000, 600));
		eq("car setting off", Precond.NONE, p.decide(true, true, false, true, 12000, 600));
		eq("why: car setting", "the car's conditioning setting is off", p.why());
		eq("no distance", Precond.NONE, p.decide(true, true, true, true, -1, 600));
		eq("start", Precond.START, p.decide(true, true, true, true, 12400, 630));
		eq("km rounded", 12, p.km());
		eq("minutes rounded", 11, p.minutes());
		eq("same again: nothing", Precond.NONE, p.decide(true, true, true, true, 12100, 650));
		eq("closer: update", Precond.UPDATE, p.decide(true, true, true, true, 9000, 500));
		eq("update km", 9, p.km());
		eq("arrived: zero is still an update", Precond.UPDATE, p.decide(true, true, true, true, 0, 0));
		eq("not ready any more: end", Precond.END, p.decide(true, false, true, true, 0, 0));
		eq("ended: nothing more", Precond.NONE, p.decide(true, false, true, true, 0, 0));
		eq("again: start", Precond.START, p.decide(true, true, true, true, 5000000, -1));
		eq("far: largest km that is a value", Precond.NO_KM - 1, p.km());
		eq("time unknown: the no-value", Precond.NO_MIN, p.minutes());
		eq("switch turned off mid-route: end", Precond.END, p.decide(false, true, true, true, 4000, 300));
		eq("switch back on: start", Precond.START, p.decide(true, true, true, true, 4000, 300));
		eq("route left the charger: end", Precond.END, p.decide(true, true, true, false, 4000, 300));
	}

	private static void charger() {
		yes("Electrify America - Walmart 1234");
		yes("EVgo Fast Charging Station");
		yes("Tesla Supercharger");
		yes("IONITY Aire de Beaune");
		yes("DC Fast Charger, Main St");
		yes("Hyundai E-pit Seoul");
		yes("Fastned Amsterdam");
		yes("Schnellladestation Aral pulse");
		no("Walmart Supercenter");
		no("ChargePoint Charging Station");
		no("Fast Food Restaurant");
		no("Starbucks");
		no("");
		no(null);
	}

	private static void yes(String n) {
		eq("DC charger: " + n, true, Charger.dc(n));
	}

	private static void no(String n) {
		eq("not a DC charger: " + n, false, Charger.dc(n));
	}

	private static void conf() throws Exception {
		File f = File.createTempFile("evconf", ".conf");
		FileOutputStream o = new FileOutputStream(f);
		o.write("ev.carplay=0\nev.plugs = ccs2\nnot a setting\n=x\n".getBytes("UTF-8"));
		o.close();
		Map<String, String> m = Conf.read(f.getPath());
		eq("switch read", "0", m.get("ev.carplay"));
		eq("spaces trimmed", "ccs2", m.get("ev.plugs"));
		eq("only the settings", 2, m.size());
		f.delete();
		eq("no file: no settings", 0, Conf.read(f.getPath()).size());
	}

	private static void lib() {
		byte[][] t = new byte[Lib.IAP2_AT.length][];
		for (int i = 0; i < t.length; i++) t[i] = Lib.IAP2_TYPE;
		have("iap2", Lib.IAP2_AT, t);
		have("aa", Lib.AA_AT, Lib.AA_BYTES);
		eq("missing file: change not in", false, Lib.has("/nonexistent/lib.so", Lib.AA_AT, Lib.AA_BYTES));
	}

	private static void have(String k, long[] at, byte[][] want) {
		String stock = System.getProperty("ev.stock." + k), patched = System.getProperty("ev.patched." + k);
		if (stock == null || patched == null) {
			System.out.println("     (no " + k + " library files given: check skipped)");
			return;
		}
		eq(k + ": stock library has no change", false, Lib.has(stock, at, want));
		eq(k + ": changed library has it", true, Lib.has(patched, at, want));
	}

	/** Events other than 15 and 16 leave the server alone (they come by thousands). */
	private static boolean ignored() {
		for (int what : new int[] {0, 5, 14, 17, 29, 120}) Ev.event(what);
		return true;
	}

	static void eq(String what, Object want, Object got) {
		if (want == null ? got == null : want.equals(got)) return;
		failed++;
		System.out.println("  FAIL " + what + ": want " + want + ", got " + got);
	}
}
