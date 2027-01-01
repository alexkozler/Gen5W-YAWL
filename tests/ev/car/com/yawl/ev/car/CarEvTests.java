package com.yawl.ev.car;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Host tests for what both phones' sides share: the car's values, the plugs, what drives teach, preconditioning. */
public final class CarEvTests {
	private static int failed;

	public static int run() throws Exception {
		failed = 0;
		plugs();
		car();
		live();
		learning();
		precond();
		charger();
		conf();
		return failed;
	}

	private static void plugs() {
		for (String r : new String[] {"USA", "CAN", "KOR", "MEX"}) eq("auto, " + r, Plugs.CCS1, Plugs.of("auto", r));
		for (String r : new String[] {"EUR", "GBR", "AUS", "NZL"}) eq("auto, " + r, Plugs.CCS2, Plugs.of("auto", r));
		eq("auto, unknown market", Plugs.UNKNOWN, Plugs.of("auto", "CHN"));
		eq("auto, no market", Plugs.UNKNOWN, Plugs.of("auto", ""));
		eq("ccs2 chosen in the USA", Plugs.CCS2, Plugs.of("ccs2", "USA"));
		eq("ccs1 chosen in Europe", Plugs.CCS1, Plugs.of("ccs1", "EUR"));
		eq("unknown setting", Plugs.UNKNOWN, Plugs.of("type3", "USA"));
		eq("named", "J1772 and CCS1, Type 2 and CCS2, unknown", Plugs.name(Plugs.CCS1) + ", " + Plugs.name(Plugs.CCS2) + ", " + Plugs.name(Plugs.UNKNOWN));
		eq("adapters", "0 1 2 0", Plugs.adapter("none") + " " + Plugs.adapter("dc") + " " + Plugs.adapter("all") + " " + Plugs.adapter("odd"));
		eq("named with one", "J1772 and CCS1, J1772 and CCS1, by adapter NACS DC", Plugs.name(Plugs.CCS1, Plugs.NONE) + ", " + Plugs.name(Plugs.CCS1, Plugs.NACS_DC));
		eq("this car's market", "USA", Plugs.regionOf("ECOHMC.USA.0000.V016.010.260903"));
		eq("no build name", "", Plugs.regionOf(null));
		eq("odd build name", "", Plugs.regionOf("generic"));
	}

	private static void car() {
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
	}

	private static void live() {
		// what the app's pages are told
		StringBuilder b = new StringBuilder();
		Energy n = car(50000, 77400, 77400);
		n.climate = 2;
		n.outside = 2;
		n.battery = 1;
		n.drain = 2600;
		n.say(b);
		eq("what goes to the phone, for the app", "full=77400\nclimate=2\noutside=2.0\nbattery=1.0\ndrain=2600\n", b.toString());
		b.setLength(0);
		new Energy().say(b);
		eq("nothing known, nothing said", "", b.toString());
		b.setLength(0);
		new Learn().say(b);
		eq("no record yet", "drives=0\ncharges=0\nkm=0\nroad=0\nresistance=0\ndraws=0\ncurve=0\n", b.toString());

		List<double[]> curve = Arrays.asList(new double[] {0, 200}, new double[] {50, 200}, new double[] {100, 100});
		eq("along the curve", "200.0 150.0 100.0", Learn.along(curve, 10) + " " + Learn.along(curve, 75) + " " + Learn.along(curve, 100));
		Expert own = new Expert(new HashMap<String, String>(java.util.Collections.singletonMap("mass", "2300")));
		eq("weight: the owner's, ours for a battery we know, none", "2300.0 2100.0 NaN", own.mass(77400) + " " + Expert.NONE.mass(77400) + " " + Expert.NONE.mass(64000));
		eq("fastest charging", "235.0 NaN", Expert.NONE.fastest(77400) + " " + Expert.NONE.fastest(64000));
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
	}

	/** A made-up car with known resistance, driven at many speeds, heights and draws: the fit finds it again. */
	private static void learning() throws Exception {
		File dir = File.createTempFile("drives", "");
		dir.delete();
		dir.mkdirs();
		Random r = new Random(5);
		double a = 190, c = 0.48, mass = 2100;
		StringBuilder b = new StringBuilder("d,100,38700\nr,60,900,13500,20000,0,0,200,0,0,0,140,1,2\nd,1000,38700\n");
		for (int i = 0; i < 240; i++) {
			double v = 10 + r.nextDouble() * 24, s = 60 + r.nextDouble() * 20, m = v * s, dh = r.nextGaussian() * 12, dv2 = r.nextGaussian() * 60;
			double heat = 2300 * s / 3600, other = 350 * s / 3600;
			double wh = (a * m + c * v * v * m + mass * 9.81 * dh + mass * dv2 / 2) / 3600 + heat + other;
			if (i % 40 == 7) wh *= 3; // a jump in the car's count
			wh += (r.nextDouble() - 0.5) * 10;
			b.append("r,").append(Math.round(s)).append(',').append(Math.round(m)).append(',').append(Math.round(v * m)).append(',').append(Math.round(v * v * m))
					.append(',').append(Math.round(dh * 10)).append(',').append(Math.round(dv2)).append(',').append(Math.round(wh / 2)).append(',')
					.append(Math.round(heat)).append(',').append(Math.round(other)).append(",0,140,2,").append(i % 2 == 0 ? "1" : "2").append('\n');
		}
		b.append("k,1,2,3\np,2000,38700\n");
		int[] kw = {220, 225, 180, 120, 60};
		for (int i = 0; i < kw.length; i++) b.append("c,60,").append(Math.round(kw[i] / 3.6 * 1000 / 60 * 3.6 / 2)).append(",0,").append((10 + 20 * i) * 2).append(",25,10,8,20,0,0,0\n");
		b.append("c,600,900,0,180,25,10,1,20,0,0,0\nr,60,90"); // a slow charger, and a line cut short
		write(new File(dir, "drives.txt"), b.toString());

		Learn l = Learn.read(dir.getPath(), mass, 235, 500);
		eq("drives, charges", "1 1", l.drives + " " + l.charges);
		eq("rolling resistance found: " + l.a, true, Math.abs(l.a - a) < 12);
		eq("air drag found: " + l.c, true, Math.abs(l.c - c) < 0.025);
		eq("draw by temperature", "0:2650", text(l.draw));
		eq("charging curve", "10:220 30:225 50:180 70:120 90:60", text(l.curve));
		StringBuilder said = new StringBuilder();
		l.say(said);
		eq("what the app is told of it", "drives=1 charges=1 km=" + Math.round(l.km) + " road=" + Math.round(l.road) + " resistance=1 draws=1 curve=5", said.toString().trim().replace('\n', ' '));
		eq("a curve that stops at 70% is none", 0, Learn.read(shorter(dir, b.toString()), mass, 235, 500).curve.size());
		eq("one from slow chargers is none: the car takes far more", 0, Learn.read(dir.getPath(), mass, 460, 500).curve.size());
		eq("nor without knowing what the car takes", 0, Learn.read(dir.getPath(), mass, Double.NaN, 500).curve.size());
		eq("everything forgotten", "0 NaN 0", forgotten(Learn.read(dir.getPath(), mass, 235, 5000)));

		// always the same speed: the two cannot be told apart, so neither is offered
		b = new StringBuilder("d,1000,38700\n");
		for (int i = 0; i < 60; i++) b.append("r,60,1500,37500,937500,0,0,160,20,5,0,140,2,2\n");
		write(new File(dir, "drives.txt"), b.toString());
		eq("one speed only says nothing", true, Double.isNaN(Learn.read(dir.getPath(), mass, 235, 0).a));
		eq("no files", "0 NaN 0", forgotten(Learn.read(dir.getPath() + "/none", mass, 235, 0)));
		new File(dir, "shorter/drives.txt").delete();
		for (File f : dir.listFiles()) f.delete();
		dir.delete();
	}

	private static String forgotten(Learn l) {
		return l.drives + " " + l.a + " " + l.draw.size();
	}

	/** The same record without the last charging line, beside it. */
	private static String shorter(File dir, String all) throws Exception {
		File d = new File(dir, "shorter");
		d.mkdirs();
		int at = all.lastIndexOf("\nc,60,");
		write(new File(d, "drives.txt"), all.substring(0, at + 1));
		return d.getPath();
	}

	private static String text(List<double[]> points) {
		StringBuilder b = new StringBuilder();
		for (double[] p : points) b.append(b.length() == 0 ? "" : " ").append(Math.round(p[0])).append(':').append(Math.round(p[1]));
		return b.toString();
	}

	private static void write(File f, String s) throws Exception {
		FileOutputStream o = new FileOutputStream(f);
		o.write(s.getBytes("US-ASCII"));
		o.close();
	}

	private static Energy car(long wh, long full, long size) {
		Energy n = new Energy();
		n.wh = wh;
		n.full = full;
		n.size = size;
		return n;
	}

	private static String energy(int wh, int half, double usable, double own) {
		Energy n = car(0, 0, 77400);
		Live.energy(n, wh, half, usable, own);
		return n.wh + " " + n.full;
	}

	private static void precond() {
		Precond p = new Precond();
		eq("switch off", Precond.NONE, p.decide(false, true, true, true, 12000, 600, 0));
		eq("why: switch", "switch off", p.why());
		eq("not a charger", Precond.NONE, p.decide(true, true, true, false, 12000, 600, 0));
		eq("not ready", Precond.NONE, p.decide(true, false, true, true, 12000, 600, 0));
		eq("car setting off", Precond.NONE, p.decide(true, true, false, true, 12000, 600, 0));
		eq("why: car setting", "the car's conditioning setting is off", p.why());
		eq("no distance", Precond.NONE, p.decide(true, true, true, true, -1, 600, 0));
		eq("start", Precond.START, p.decide(true, true, true, true, 12400, 630, 0));
		eq("km rounded", 12, p.km());
		eq("minutes rounded", 11, p.minutes());
		eq("same again: nothing", Precond.NONE, p.decide(true, true, true, true, 12100, 650, 0));
		eq("a second before the repeat: nothing", Precond.NONE, p.decide(true, true, true, true, 12100, 650, Precond.AGAIN - 1000));
		eq("the same once more after 5 s", Precond.UPDATE, p.decide(true, true, true, true, 12100, 650, Precond.AGAIN));
		eq("then not at once", Precond.NONE, p.decide(true, true, true, true, 12100, 650, Precond.AGAIN + 1000));
		eq("closer: update", Precond.UPDATE, p.decide(true, true, true, true, 9000, 500, 0));
		eq("update km", 9, p.km());
		eq("arrived: zero is still an update", Precond.UPDATE, p.decide(true, true, true, true, 0, 0, 0));
		eq("not ready any more: end", Precond.END, p.decide(true, false, true, true, 0, 0, 0));
		eq("ended: nothing more", Precond.NONE, p.decide(true, false, true, true, 0, 0, 0));
		eq("no time to it yet: not asked", Precond.NONE, p.decide(true, true, true, true, 90000, -1, 0));
		eq("61 minutes away: not yet", Precond.NONE, p.decide(true, true, true, true, 90000, 3601, 0));
		eq("why: too far", "not yet, it is more than 60 minutes away", p.why());
		eq("60 minutes: start", Precond.START, p.decide(true, true, true, true, 90000, 3600, 0));
		eq("no reason left", "", p.why());
		eq("held up, 70 minutes now: goes on", Precond.UPDATE, p.decide(true, true, true, true, 89000, 4200, 0));
		eq("with the new time", 70, p.minutes());
		eq("far: largest km that is a value", Precond.UPDATE, p.decide(true, true, true, true, 5000000, -1, 0));
		eq("  km", Precond.NO_KM - 1, p.km());
		eq("  time unknown: the no-value", Precond.NO_MIN, p.minutes());
		eq("switch turned off mid-route: end", Precond.END, p.decide(false, true, true, true, 4000, 300, 0));
		eq("switch back on: start", Precond.START, p.decide(true, true, true, true, 4000, 300, 0));
		eq("route left the charger: end", Precond.END, p.decide(true, true, true, false, 4000, 300, 0));
	}

	private static void charger() {
		eq("350 kW", true, Charger.dc(350000));
		eq("the smallest DC charger", true, Charger.dc(50000));
		eq("the most powerful AC one", false, Charger.dc(43000));
		eq("a wallbox", false, Charger.dc(7000));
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
		o.write("ev.record=0\nev.plugs = ccs2\nnot a setting\n=x\n".getBytes("UTF-8"));
		o.close();
		Map<String, String> m = Conf.read(f.getPath());
		eq("switch read", "0", m.get("ev.record"));
		eq("spaces trimmed", "ccs2", m.get("ev.plugs"));
		eq("only the settings", 2, m.size());
		f.delete();
		eq("no file: no settings", 0, Conf.read(f.getPath()).size());
	}

	static void eq(String what, Object want, Object got) {
		if (want == null ? got == null : want.equals(got)) return;
		failed++;
		System.out.println("  FAIL " + what + ": want " + want + ", got " + got);
	}
}
