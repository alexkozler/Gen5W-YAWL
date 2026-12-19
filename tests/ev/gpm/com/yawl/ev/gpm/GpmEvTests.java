package com.yawl.ev.gpm;

import java.util.Arrays;

/** Host tests for YAWL EV's Android Auto side: plugs by market, the sensor list, the energy model bytes. */
public final class GpmEvTests {
	private static int failed;

	public static int run() throws Exception {
		failed = 0;
		eq("auto, USA", "[1, 4]", Arrays.toString(Sensors.plugsFor("auto", "USA")));
		eq("auto, KOR", "[1, 4]", Arrays.toString(Sensors.plugsFor("auto", "KOR")));
		eq("auto, EUR", "[2, 5]", Arrays.toString(Sensors.plugsFor("auto", "EUR")));
		eq("auto, AUS", "[2, 5]", Arrays.toString(Sensors.plugsFor("auto", "AUS")));
		eq("auto, unknown market: the factory's", "null", Arrays.toString(Sensors.plugsFor("auto", "CHN")));
		eq("auto, no market", "null", Arrays.toString(Sensors.plugsFor("auto", "")));
		eq("ccs2 chosen in the USA", "[2, 5]", Arrays.toString(Sensors.plugsFor("ccs2", "USA")));
		eq("ccs1 chosen", "[1, 4]", Arrays.toString(Sensors.plugsFor("ccs1", "EUR")));
		eq("unknown setting", "null", Arrays.toString(Sensors.plugsFor("type3", "USA")));
		eq("plugs named", "J1772 and CCS1", Sensors.plugsName(Sensors.plugsFor("ccs1", "")));
		eq("this car's market", "USA", Sensors.regionOf("ECOHMC.USA.0000.V016.010.260903"));

		// electric or not: the unit's model flag first; without one, the car's data (an Ioniq 5 sends 65535 for fuel)
		eq("EV flag", true, Car.electric(1, 138, 300));
		eq("hybrid or plug-in flag", false, Car.electric(0, 138, 65535));
		eq("no flag, Ioniq 5 data", true, Car.electric(-1, 138, 65535));
		eq("no flag, no fuel range", true, Car.electric(-1, 138, 0));
		eq("no flag, fuel range", false, Car.electric(-1, 138, 300));
		eq("no flag, no battery level", false, Car.electric(-1, 0, 65535));
		eq("Ioniq 5 battery: 2 Wh steps", 77400, Car.capacityWh(38700));
		eq("tenths of a kWh", 64000, Car.capacityWh(640));
		eq("whole kWh", 64000, Car.capacityWh(64));
		eq("not a capacity", -1, Car.capacityWh(5));
		eq("not a capacity, too big", -1, Car.capacityWh(65535));
		eq("no build name", "", Sensors.regionOf(null));
		eq("odd build name", "", Sensors.regionOf("generic"));
		eq("fuel added", "[1, 2, 13, 6]", Arrays.toString(Sensors.add(new int[] {1, 2, 13}, Sensors.FUEL)));
		eq("not added twice", "[1, 6]", Arrays.toString(Sensors.add(new int[] {1, 6}, Sensors.FUEL)));
		// worked out by hand: mark, 0x8003, field 23 { 1 { 2 { 1: 2100 }, 3 { 1: 50000 }, 4 { 1: 74000 }, 9: 168000,
		// 10: 235000 } }
		Expert none = with();
		eq("long-range battery", "[78, 69, 86, 49, 128, 3, 186, 1, 27, 10, 25, 18, 3, 8, 180, 16, 26, 4, 8, 208, 134, 3, 34, 4, 8, "
				+ "144, 194, 4, 72, 192, 160, 10, 80, 248, 171, 14]", bytes(Model.message(car(50000, 74000, 77400), none, true)));
		eq("other battery", "[78, 69, 86, 49, 128, 3, 186, 1, 14, 10, 12, 26, 4, 8, 208, 134, 3, 34, 4, 8, 128, 244, 3]",
				bytes(Model.message(car(50000, 64000, 64000), none, true)));
		eq("an empty battery still sends 500 Wh", "[78, 69, 86, 49, 128, 3, 186, 1, 13, 10, 11, 26, 3, 8, 244, 3, 34, 4, 8, 128, 244, 3]",
				bytes(Model.message(car(0, 64000, 64000), none, true)));
		// the live values: climate on (5: 2), outside 2.0 (7), battery 1.0 (8), draw now 6 { 1: 0, 3 { 1: 2600 } }
		Model.Now n = car(50000, 64000, 64000);
		n.climate = 2;
		n.outside = 2;
		n.battery = 1;
		n.drain = 2600;
		eq("live values", "[78, 69, 86, 49, 128, 3, 186, 1, 35, 10, 24, 26, 4, 8, 208, 134, 3, 34, 4, 8, 128, 244, 3, 40, 2, "
				+ "61, 0, 0, 0, 64, 69, 0, 0, 128, 63, 50, 7, 8, 0, 26, 3, 8, 168, 20]", bytes(Model.message(n, none, true)));
		eq("live values left out", bytes(Model.message(car(50000, 64000, 64000), none, true)),
				bytes(Model.message(n, with("climate", "-", "outside", "-", "battery_temp", "-", "drain", "-"), true)));
		eq("the owner's weight, no motor power, nonsense ignored", "[78, 69, 86, 49, 128, 3, 186, 1, 23, 10, 21, 18, 3, 8, 208, 15, 26, 4, 8, "
				+ "208, 134, 3, 34, 4, 8, 144, 194, 4, 80, 248, 171, 14]",
				bytes(Model.message(car(50000, 74000, 77400), with("mass", "2000", "motor_kw", "-", "charge_kw", "99999", "air", "x"), true)));
		int plain = Model.message(car(50000, 74000, 77400), none, true).length;
		eq("half a resistance is not sent", plain, Model.message(car(50000, 74000, 77400), with("road_a", "150", "road_b", "2"), true).length);
		eq("A and C are", plain + 2 + 2 * 7, Model.message(car(50000, 74000, 77400), with("road_a", "150", "road_c", "0.4"), true).length);
		eq("tables wait while the library may have to hold it", plain, Model.message(car(50000, 74000, 77400), with("road_a", "150", "road_c", "0.4"), false).length);
		eq("signed numbers", "[8, 1, 8, 4, 8, 143, 78]", Arrays.toString(un(new Model.Msg().signed(1, -1).signed(1, 2).signed(1, -5000).bytes())));
		Expert all = with("full_kwh", "70", "mass", "2100", "motor_kw", "168", "charge_kw", "235", "heat_pump", "1", "air", "1.2", "road_a", "150", "road_b", "2",
				"road_c", "0.4", "motor_loss", "-50:3000;0:200;100:6000", "battery_loss", "-50:500;0:0;100:2000", "regen_kw", "0:150;100:20", "drain_by_temp",
				"-10:3500;0:2500;20:500", "curve", "0:200;50:230;80:120;100:10", "curve_temp", "25", "cold_curve", "0:60;100:10", "cold_temp", "5", "pre_target",
				"50:15;350:25", "pre_kw", "5", "pre_energy", "15:1;25:3", "pre_min", "20", "pre_rise", "50:5;350:25");
		n.full = n.size = 77400;
		byte[] whole = Model.message(n, all, true);
		eq("everything filled in is long: " + whole.length, true, whole.length > 1000 && whole.length < 4000);
		eq("the first one still fits what the library holds", true, Model.message(n, all, false).length - Model.MARK.length <= Model.HOLD);
		java.io.FileOutputStream o = new java.io.FileOutputStream(System.getProperty("ev.model"));
		o.write(whole, Model.MARK.length + 2, whole.length - Model.MARK.length - 2); // run.sh reads it with the public field list
		o.close();

		double[][] curve = {{0, 200}, {50, 200}, {100, 100}};
		eq("along the curve", "200.0 150.0 100.0", Model.along(curve, 10) + " " + Model.along(curve, 75) + " " + Model.along(curve, 100));
		eq("time to full, slow charger decides", 36000L, Math.round(Model.seconds(curve, 5, 100000, 50) ));
		eq("time to full, the battery decides", true, Math.abs(Model.seconds(curve, 350, 100000, 50) - 360000 / 200.0 * Math.log(2) * 1.0) < 2);
		eq("points out of order are refused", null, with("curve", "50:100;10:200").points("curve", 0, 100, 1, 1000));
		eq("a point out of the limits is refused", null, with("curve", "10:5000").points("curve", 0, 100, 1, 1000));

		// the car's energy: 49.0 kWh at 70%
		eq("remaining energy", 49014, Live.energyWh(24507, 140, 77400));
		eq("not one that fits the level", -1, Live.energyWh(60000, 140, 77400));
		eq("none", -1, Live.energyWh(65535, 140, 77400));
		eq("first usable figure", 70020L, Math.round(Live.usable(0, 49014, 140)));
		eq("later ones move it a little", 69930L, Math.round(Live.usable(70000, 44700, 129) / 10) * 10 );
		eq("the car's count, usable full", "49014 69800", energy(49014, 140, 69820, 0));
		eq("low battery keeps the usable full", "5600 69800", energy(5600, 20, 69820, 0));
		eq("no usable figure yet", "49014 70000", energy(49014, 140, 0, 0));
		eq("no usable figure, low battery: as new", "5600 77400", energy(5600, 20, 0, 0));
		eq("the owner's full: the level decides", "50400 72000", energy(49014, 140, 69820, 72000));
		eq("the car does not say: as before", "54180 77400", energy(-1, 140, 69820, 0));
		eq("the power readings in watts", "2440 350 1500", Live.watts(79, 122) + " " + Live.watts(36, 35) + " " + Live.watts(67, 1500));
		eq("not sent yet, or nonsense", "-1 -1 -1", Live.watts(79, -1) + " " + Live.watts(36, 65535) + " " + Live.watts(79, 1001));
		Live.Avg g = new Live.Avg();
		g.set(1000, 0);
		eq("steady", 1000L, Math.round(g.get(600000)));
		g.set(3000, 600000);
		eq("a jump comes in slowly", 1000L, Math.round(g.get(600000)));
		eq("two minutes later most of it", 2264L, Math.round(g.get(720000)));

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

	private static Model.Now car(long wh, long full, long size) {
		Model.Now n = new Model.Now();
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

	private static String energy(int wh, int half, double usable, double own) {
		Model.Now n = car(0, 0, 77400);
		Live.energy(n, wh, half, usable, own);
		return n.wh + " " + n.full;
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
