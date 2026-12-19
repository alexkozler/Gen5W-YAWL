package com.yawl.ev;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** The Expert page without its screens: its keys against the hooks', the stored file, the typed number, the learning. */
final class ExpertTests {
	static void run() throws Exception {
		// the Status page knows the changed libraries from the factory's
		boolean libs = System.getProperty("ev.both.aa") != null;
		if (!libs) System.out.println("     (no library files given: their checks skipped)");
		if (libs) for (String w : new String[] {"stock", "patched"}) {
			eq(w + " CarPlay library seen as changed", w.equals("patched"), CarData.iap2(System.getProperty("ev." + w + ".iap2")));
			eq(w + " Android Auto library seen as changed", w.equals("patched"), CarData.aa(System.getProperty("ev." + w + ".aa")));
		}
		// YAWL Wireless changes the same Android Auto library: alone it is not ours, with ours it is
		if (libs) eq("YAWL Wireless's change alone", false, CarData.aa(System.getProperty("ev.pp.aa")));
		if (libs) eq("both changes in", true, CarData.aa(System.getProperty("ev.both.aa")));
		// every key the app offers is one the hooks read, with the same limits
		String model = text(new File(System.getProperty("ev.hooks"), "Model.java"));
		for (Spec s : Spec.ALL) {
			String lim = num(s.min) + ", " + num(s.max);
			String want = s.kind == Spec.LIVE ? "x.off(\"" + s.key + "\")" : s.kind == Spec.TABLE
					? "x.points(\"" + s.key + "\", " + num(s.columnMin) + ", " + num(s.columnMax) + ", " + lim : "x.number(\"" + s.key + "\", " + lim;
			String in = s.key.equals("full_kwh") ? text(new File(System.getProperty("ev.hooks"), "Live.java")) : model;
			if (!in.contains(want)) AppEvTests.fail("the hooks do not have " + want);
		}

		File f = File.createTempFile("expert", ".conf");
		f.delete();
		Own o = new Own(f);
		eq("nothing yet", null, o.get("mass"));
		eq("saved", true, o.set("mass", "2200"));
		o.set("forget", "5");
		o.set("curve", Own.text(Arrays.asList(new double[] {10, 230.5}, new double[] {80, 120})));
		eq("read back", "2200", new Own(f).get("mass"));
		eq("table text", "10:230.5;80:120", new Own(f).get("curve"));
		eq("count leaves the mark out", 2, o.count());
		eq("taken away", true, o.set("mass", null) && new Own(f).get("mass") == null);
		eq("clear keeps the mark", true, o.clear() && new Own(f).count() == 0 && "5".equals(new Own(f).get("forget")));
		f.delete();
		eq("a bad point is none", 1, Own.points("5:1;x").size());
		eq("number text", "0.35 -10 100 0", Own.text(0.35) + " " + Own.text(-10) + " " + Own.text(100) + " " + Own.text(0.0001));

		eq("keys", "-12.5", keys("", "1", "2", ".", "5", "-"));
		eq("point first", "0.5", keys("", ".", "5"));
		eq("one point only", "1.2", keys("1.", "2", "."));
		eq("sign twice", "7", keys("7", "-", "-"));
		eq("delete to nothing", "", keys("7", "back", "back"));

		List<double[]> p = new ArrayList<double[]>();
		for (double[] xy : new double[][] {{20, 500}, {-10, 3500}, {0, 2500}, {20, 600}}) p = PointsPage.with(p, xy[0], xy[1]);
		eq("points stay in order, the same place once", "-10:3500;0:2500;20:600", Own.text(p));
		eq("point taken away", "-10:3500;20:600", Own.text(PointsPage.with(p, 0, Double.NaN)));
		eq("last point taken away", null, Own.text(PointsPage.with(Arrays.asList(new double[] {1, 2}), 1, Double.NaN)));

		units();
		learning();
	}

	private static void units() {
		Units us = new Units(true, true, true), metric = new Units(false, false, false), gb = new Units(true, false, false);
		eq("American car", "mi °F lb", shows(Units.car(2, true, "USA")));
		eq("American car that says nothing", "mi °F lb", shows(Units.car(-1, null, "USA")));
		eq("American car set to metric", "km °C kg", shows(Units.car(1, false, "USA")));
		eq("British car", "mi °C kg", shows(Units.car(2, false, "GBR")) );
		eq("British car that says nothing", "mi °C kg", shows(Units.car(-1, null, "GBR")));
		eq("Korean car", "km °C kg", shows(Units.car(1, null, "KOR")));
		eq("no car at all", "km °C kg", shows(Units.car(-1, null, "")));
		eq("weight", "4630 lb|2100 kg|2100 kg", us.say(2100, "kg") + "|" + metric.say(2100, "kg") + "|" + gb.say(2100, "kg"));
		eq("distance", "221 mi|356 km", us.distance(356) + "|" + metric.distance(356));
		eq("temperature", "68 °F|−4 °F|20 °C", us.say(20, "°C") + "|" + us.say(-20, "°C") + "|" + gb.say(20, "°C"));
		eq("a difference has no 32 in it", "18 °F|10 °C", us.say(10, Units.DEGREES) + "|" + metric.say(10, Units.DEGREES));
		eq("same everywhere", "235 kW 80 %", us.say(235, "kW") + " " + us.say(80, "%"));
		eq("note", "About 0.07491 lb/ft³ at 68 °F.", us.words("About {1.2 kg/m³} at {20 °C}."));
		eq("note, metric", "About 1.2 kg/m³ at 20 °C.", metric.words("About {1.2 kg/m³} at {20 °C}."));
		// one pound-force is 4.448222 N, one mph 0.44704 m/s
		double lbf = 4.4482216, mph = 0.44704;
		eq("resistance A, B, C", "40|0.5|0.02", us.text(40 * lbf, "N") + "|" + us.text(0.5 * lbf / mph, "N per m/s") + "|" + us.text(0.02 * lbf / mph / mph, "N per (m/s)²"));
		for (Spec s : Spec.ALL) {
			if (s.kind == Spec.NUMBER || s.kind == Spec.TABLE) within(us, s.key, s.unit, s.min, s.max);
			if (s.kind == Spec.TABLE) within(us, s.key + "'s place", s.columnUnit, s.columnMin, s.columnMax);
			if (s.note.contains("{") && us.words(s.note).contains("{")) AppEvTests.fail(s.key + ": a value in its note stays as it is");
			for (String t : new String[] {s.note, us.words(s.note)}) if (t.matches("(?s)[^{]*[0-9] ?(km|kg|°C)\\b.*")) AppEvTests.fail(s.key + ": metric in its note");
		}
		// typed, saved and shown again: the same number
		for (String[] t : new String[][] {{"4650", "kg"}, {"55", "°C"}, {"-13", "°C"}, {"9", Units.DEGREES}, {"0.0216", "N per (m/s)²"}, {"38.13", "N"}, {"0.0749", "kg/m³"}}) {
			eq("typed " + t[0], t[0], us.text(Double.parseDouble(Own.exact(us.metric(Double.parseDouble(t[0]), t[1]))), t[1]));
		}
		List<double[]> p = PointsPage.with(new ArrayList<double[]>(), us.metric(55, "°C"), 1);
		p = PointsPage.with(Own.points(Own.text(p)), us.metric(55, "°C"), 2);
		eq("the same place typed twice is one point", 1, p.size());
	}

	private static String shows(Units u) {
		return u.distance(0).substring(2) + " " + u.name("°C") + " " + u.name("kg");
	}

	/** The limits as shown are within the hooks' own once converted back, and not far inside them. */
	private static void within(Units u, String key, String unit, double min, double max) {
		double lo = u.metric(u.limit(min, unit, true), unit), hi = u.metric(u.limit(max, unit, false), unit), slack = (max - min) * 0.01;
		if (lo < min || hi > max || lo > min + slack || hi < max - slack) AppEvTests.fail(key + ": limits " + lo + " to " + hi + " for " + min + " to " + max);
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
		int[] kw = {220, 225, 180, 120};
		for (int i = 0; i < kw.length; i++) b.append("c,60,").append(Math.round(kw[i] / 3.6 * 1000 / 60 * 3.6 / 2)).append(",0,").append((10 + 20 * i) * 2).append(",25,10,8,20,0,0,0\n");
		b.append("c,600,900,0,180,25,10,1,20,0,0,0\nr,60,90"); // a slow charger, and a line cut short
		write(new File(dir, "drives.txt"), b.toString());
		write(new File(dir, "usable.txt"), "69800\n");

		Learn l = Learn.read(dir.getPath(), mass, 500);
		eq("drives, charges", "1 1", l.drives + " " + l.charges);
		eq("rolling resistance found: " + l.a, true, Math.abs(l.a - a) < 12);
		eq("air drag found: " + l.c, true, Math.abs(l.c - c) < 0.025);
		eq("draw by temperature", "0:2650", Own.text(l.draw));
		eq("fastest charge", 225.0, l.peak);
		eq("charging curve", "10:220;30:225;50:180;70:120", Own.text(l.curve));
		eq("usable energy", 69.8, Learn.usable(dir.getPath()));
		eq("everything forgotten", "0 NaN 0", forgotten(Learn.read(dir.getPath(), mass, 5000)));

		// always the same speed: the two cannot be told apart, so neither is offered
		b = new StringBuilder("d,1000,38700\n");
		for (int i = 0; i < 60; i++) b.append("r,60,1500,37500,937500,0,0,160,20,5,0,140,2,2\n");
		write(new File(dir, "drives.txt"), b.toString());
		eq("one speed only says nothing", true, Double.isNaN(Learn.read(dir.getPath(), mass, 0).a));
		eq("no files", false, Learn.read(dir.getPath() + "/none", mass, 0).readable);
		for (File f : dir.listFiles()) f.delete();
		dir.delete();
	}

	private static String forgotten(Learn l) {
		return l.drives + " " + l.a + " " + l.draw.size();
	}

	private static String keys(String t, String... ks) {
		for (String k : ks) t = NumberPage.type(t, k);
		return t;
	}

	private static String num(double v) {
		return Own.text(v);
	}

	private static String text(File f) throws Exception {
		byte[] b = new byte[(int) f.length()];
		FileInputStream in = new FileInputStream(f);
		for (int n = 0, k; n < b.length && (k = in.read(b, n, b.length - n)) > 0;) n += k;
		in.close();
		return new String(b, "UTF-8");
	}

	private static void write(File f, String s) throws Exception {
		FileOutputStream o = new FileOutputStream(f);
		o.write(s.getBytes("US-ASCII"));
		o.close();
	}

	private static void eq(String what, Object want, Object got) {
		if (want == null ? got != null : !want.equals(got)) AppEvTests.fail(what + ": want " + want + ", got " + got);
	}
}
