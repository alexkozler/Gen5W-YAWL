package com.yawl.ev.gpm;

import com.yawl.ev.car.Energy;
import com.yawl.ev.car.Expert;
import com.yawl.ev.car.Learn;
import com.yawl.ev.car.Plugs;

import java.util.Arrays;

/** Host tests for YAWL EV's Android Auto side: the sensor list, the energy model bytes, the drive record's lines. */
public final class GpmEvTests {
	private static int failed;

	public static int run() throws Exception {
		failed = 0;
		eq("fuel added", "[1, 2, 13, 6]", Arrays.toString(Sensors.add(new int[] {1, 2, 13}, Sensors.FUEL)));
		eq("plugs: the port's, and those an adapter fits", "[1, 4] [1, 4, 8] [2, 5, 8, 7] null", Arrays.toString(Sensors.plugs(Plugs.CCS1, Plugs.NONE)) + " "
				+ Arrays.toString(Sensors.plugs(Plugs.CCS1, Plugs.NACS_DC)) + " " + Arrays.toString(Sensors.plugs(Plugs.CCS2, Plugs.NACS_ALL)) + " " + Arrays.toString(Sensors.plugs(Plugs.UNKNOWN, Plugs.NACS_DC)));
		eq("not added twice", "[1, 6]", Arrays.toString(Sensors.add(new int[] {1, 6}, Sensors.FUEL)));
		// worked out by hand: mark, 0x8003, field 23 { 1 { 2 { 1: 2100 }, 3 { 1: 50000 }, 4 { 1: 74000 }, 9: 168000,
		// 10: 235000 } }
		Expert none = with();
		eq("long-range battery", "[78, 69, 86, 49, 128, 3, 186, 1, 27, 10, 25, 18, 3, 8, 180, 16, 26, 4, 8, 208, 134, 3, 34, 4, 8, "
				+ "144, 194, 4, 72, 192, 160, 10, 80, 248, 171, 14]", bytes(Model.message(car(50000, 74000, 77400), none, null)));
		eq("other battery", "[78, 69, 86, 49, 128, 3, 186, 1, 14, 10, 12, 26, 4, 8, 208, 134, 3, 34, 4, 8, 128, 244, 3]",
				bytes(Model.message(car(50000, 64000, 64000), none, null)));
		eq("an empty battery still sends 500 Wh", "[78, 69, 86, 49, 128, 3, 186, 1, 13, 10, 11, 26, 3, 8, 244, 3, 34, 4, 8, 128, 244, 3]",
				bytes(Model.message(car(0, 64000, 64000), none, null)));
		// the live values: climate on (5: 2), outside 2.0 (7), battery 1.0 (8), draw now 6 { 1: 0, 3 { 1: 2600 } }
		Energy n = car(50000, 64000, 64000);
		n.climate = 2;
		n.outside = 2;
		n.battery = 1;
		n.drain = 2600;
		eq("live values", "[78, 69, 86, 49, 128, 3, 186, 1, 35, 10, 24, 26, 4, 8, 208, 134, 3, 34, 4, 8, 128, 244, 3, 40, 2, "
				+ "61, 0, 0, 0, 64, 69, 0, 0, 128, 63, 50, 7, 8, 0, 26, 3, 8, 168, 20]", bytes(Model.message(n, none, null)));
		// 26 { 1 { 1 { 4 { 3: 43.4 as a float, 4: 45.25 } } } }
		eq("what the dash shows for it", "[78, 69, 86, 49, 128, 3, 210, 1, 16, 10, 14, 10, 12, 34, 10, 29, 154, 153, 45, 66, 37, 0, 0, 53, 66]",
				bytes(Model.shown(car(30814, 71000, 77400), 45)));
		eq("nearly empty: the energy as it was sent", bytes(Model.shown(car(500, 64000, 64000), 0)), bytes(Model.shown(car(0, 64000, 64000), 0)));
		eq("full, or no percent known: nothing to say", "null null null", Model.shown(car(64000, 64000, 64000), 99) + " " + Model.shown(car(30000, 64000, 64000), -1)
				+ " " + Model.shown(car(30000, 64000, 64000), 128));
		eq("the owner's weight; nonsense and what older versions took are ignored", "[78, 69, 86, 49, 128, 3, 186, 1, 27, 10, 25, 18, 3, 8, 208, 15, 26, 4, 8, "
				+ "208, 134, 3, 34, 4, 8, 144, 194, 4, 72, 192, 160, 10, 80, 248, 171, 14]",
				bytes(Model.message(car(50000, 74000, 77400), with("mass", "2000", "motor_kw", "90", "charge_kw", "99999", "air", "1.1", "climate", "-"), null)));
		eq("an old \"do not send\" is our preset again", 2100.0, with("mass", "-").mass(77400));
		// what the drives told: only with the switch, and the first message leaves it out
		Learn l = new Learn();
		int plain = Model.message(car(50000, 74000, 77400), none, null).length;
		eq("nothing learned adds nothing", plain, Model.message(car(50000, 74000, 77400), none, l).length);
		l.a = 150;
		l.c = 0.4;
		eq("the resistance", plain + 2 + 2 * 7, Model.message(car(50000, 74000, 77400), none, l).length);
		eq("the switch: on until it is off", "true true false", none.learned() + " " + with("mass", "2000").learned() + " " + with("learned", "0").learned());
		for (double[] d : new double[][] {{-10, 3500}, {0, 2500}, {20, 500}}) l.draw.add(d);
		for (double[] d : new double[][] {{0, 200}, {50, 230}, {80, 120}, {90, 40}}) l.curve.add(d);
		Expert all = with("full_kwh", "70", "mass", "2100", "charge_kw", "235", "heat_pump", "1");
		n.full = n.size = 77400;
		byte[] whole = Model.message(n, all, l);
		eq("everything in is long: " + whole.length, true, whole.length > 300 && whole.length < 4000);
		eq("the first one still fits what the library holds", true, Model.message(n, all, null).length - Model.MARK.length <= Model.HOLD);
		java.io.FileOutputStream o = new java.io.FileOutputStream(System.getProperty("ev.model"));
		o.write(whole, Model.MARK.length + 2, whole.length - Model.MARK.length - 2); // run.sh reads it with the public field list
		o.close();

		java.util.List<double[]> curve = Arrays.asList(new double[] {0, 200}, new double[] {50, 200}, new double[] {100, 100});
		eq("time to full, slow charger decides", 36000L, Math.round(Model.seconds(curve, 5, 100000, 50) ));
		eq("time to full, the battery decides", true, Math.abs(Model.seconds(curve, 350, 100000, 50) - 360000 / 200.0 * Math.log(2) * 1.0) < 2);
		// a minute at 20 m/s, then the energy steps
		Stretch s = new Stretch();
		s.move(20, 100, 0);
		s.power(Stretch.CLIMATE, 2000, 0);
		s.open(24500, 0);
		for (int i = 1; i <= 60; i++) s.move(20, 100, i * 1000);
		eq("old enough", 61000L, s.age(61000));
		eq("a line", "r,60,1200,24000,480000,0,0,150,33,0,0,139,1,2", s.drive(24350, 139, "1,2", 60000));
		s.open(24350, 60000);
		s.move(20, 100, 61000);
		s.move(22, 100, 71000);
		eq("a hole in the GPS leaves the distance out", "r,12,-1,0,0,0,0,50,7,0,0,138,1,2", s.drive(24300, 138, "1,2", 72000));
		eq("no GPS at all", "r,60,-1,0,0,0,0,10,0,0,0,138,,", dark());
		Stretch c = new Stretch();
		c.open(10000, 0);
		eq("charging", "c,60,1950,0,80,25,10,8,20,0,0,0", c.charge(11950, 80, "25,10", "8,20,0,0,0", 60000));

		java.io.File f = java.io.File.createTempFile("drives", ".txt"), old = java.io.File.createTempFile("drives", ".1.txt");
		Rec.add(f, old, "d,100,38700\nr,1\n", 60, 0);
		Rec.add(f, old, "d,200,38700\nr,2\n", 60, 0);
		eq("added", 32L, f.length());
		Rec.add(f, old, "r,3,this one no longer fits in the first file\n", 60, 0);
		eq("the full file becomes the old one", "32 46", old.length() + " " + f.length());
		Rec.add(f, old, "r,4\n", 600, 100);
		eq("nothing older than the mark: kept", "32 50", old.length() + " " + f.length());
		Rec.add(f, old, "d,300,38700\n", 600, 250);
		eq("older than the mark: both emptied", "0 12", old.length() + " " + f.length());
		eq("the first minute", 300L, Rec.began(f));
		old.delete();
		Rec.add(new java.io.File(f.getPath() + ".none"), f, "x", 60, 0);
		eq("no file of the package's: none made", false, new java.io.File(f.getPath() + ".none").exists());
		f.delete();
		return failed;
	}

	private static Energy car(long wh, long full, long size) {
		Energy n = new Energy();
		n.wh = wh;
		n.full = full;
		n.size = size;
		return n;
	}

	private static Expert with(String... kv) {
		java.util.Map<String, String> m = new java.util.HashMap<String, String>();
		for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
		return new Expert(m);
	}

	private static String dark() {
		Stretch s = new Stretch();
		s.open(100, 0);
		return s.drive(90, 138, ",", 60000);
	}

	private static int[] un(byte[] b) {
		int[] g = new int[b.length];
		for (int i = 0; i < b.length; i++) g[i] = b[i] & 0xff;
		return g;
	}

	static String bytes(byte[] b) {
		return Arrays.toString(un(b));
	}

	static void eq(String what, Object want, Object got) {
		if (want == null ? got == null : want.equals(got)) return;
		failed++;
		System.out.println("  FAIL " + what + ": want " + want + ", got " + got);
	}
}
