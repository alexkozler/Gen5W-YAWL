package com.yawl.ev;

import com.yawl.ev.gpm.Lib;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/** The Expert page without its screens: its keys against the hooks', the stored file, the typed number, the units, the words. */
final class ExpertTests {
	static void run() throws Exception {
		// the Status page knows the changed libraries from the factory's
		boolean libs = System.getProperty("ev.both.aa") != null;
		if (!libs) System.out.println("     (no library files given: their checks skipped)");
		if (libs) for (String w : new String[] {"stock", "patched"}) {
			eq(w + " Android Auto library seen as changed", w.equals("patched"), Lib.aa(System.getProperty("ev." + w + ".aa")));
		}
		// YAWL Wireless changes the same Android Auto library: alone it is not ours, with ours it is
		if (libs) eq("YAWL Wireless's change alone", false, Lib.aa(System.getProperty("ev.pp.aa")));
		if (libs) eq("both changes in", true, Lib.aa(System.getProperty("ev.both.aa")));
		int others = 0;
		if (libs) for (File o : new File(System.getProperty("ev.libs")).listFiles()) if (o.getName().startsWith("other-")) {
			eq("in, in the library " + o.getName(), true, Lib.aa(o.getPath()));
			others++;
		}
		if (libs) eq("other factory builds looked at", true, others > 0);
		// every key the app offers is one the hooks read, with the same limits
		String expert = hook("car/Expert"), all = expert + hook("car/Live") + hook("gpm/Model");
		for (Spec s : Spec.ALL) {
			String want = "number(\"" + s.key + "\", " + num(s.min) + ", " + num(s.max);
			if (!all.contains(want)) AppEvTests.fail("the hooks do not have " + want);
		}
		eq("the same presets", true, expert.contains("LONG_RANGE = {" + ExpertPage.Preset.MASS + ", 168000, " + ExpertPage.Preset.CHARGE_KW * 1000 + "}"));
		eq("the same distance to learn from", true, hook("car/Learn").contains("LEAST_KM = " + ExpertPage.LEAST_KM + ";"));
		eq("the same question", true, hook("gpm/Ask").contains("\"com.yawl.ev.NOW\""));

		File f = File.createTempFile("expert", ".conf");
		f.delete();
		Own o = new Own(f);
		eq("nothing yet", null, o.get("mass"));
		eq("saved", true, o.set("mass", "2200"));
		o.set("forget", "5");
		o.set("learned", "0");
		o.set("heat_pump", "0");
		eq("read back", "2200", new Own(f).get("mass"));
		eq("numbers", "2200.0 0.0 NaN", o.number("mass") + " " + o.number("heat_pump") + " " + o.number("charge_kw"));
		eq("count: values only", 2, o.count());
		eq("taken away", true, o.set("mass", null) && new Own(f).get("mass") == null);
		eq("clear keeps what is about the record", true, o.clear() && new Own(f).count() == 0 && "5".equals(new Own(f).get("forget")) && "0".equals(new Own(f).get("learned")));
		// a file of 0.3.2, with values this version no longer has and one left out
		write(f, "air=1.2\ncurve=10:200;80:120\noutside=-\ncharge_kw=-\nmass=2300\nforget=7\n");
		o = new Own(f);
		eq("an older file: what is still there", "2300.0 NaN 7 null", o.number("mass") + " " + o.number("charge_kw") + " " + o.get("forget") + " " + o.get("air"));
		eq("and the rest goes with the next value", "charge_kw=200\nforget=7\nmass=2300\n", o.set("charge_kw", "200") ? text(f) : "not saved");
		f.delete();
		eq("number text", "0.35 -10 100 0", Own.text(0.35) + " " + Own.text(-10) + " " + Own.text(100) + " " + Own.text(0.0001));

		eq("keys", "-12.5", keys("", "1", "2", ".", "5", "-"));
		eq("point first", "0.5", keys("", ".", "5"));
		eq("one point only", "1.2", keys("1.", "2", "."));
		eq("sign twice", "7", keys("7", "-", "-"));
		eq("delete to nothing", "", keys("7", "back", "back"));

		units();
		words();
	}

	/** The source of one of the hooks' classes. */
	private static String hook(String cls) throws Exception {
		return text(new File(System.getProperty("ev.hooks"), cls + ".java"));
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
		eq("same everywhere", "235 kW 80 %", us.say(235, "kW") + " " + us.say(80, "%"));
		for (Spec s : Spec.ALL) within(us, s.key, s.unit, s.min, s.max);
		// typed, saved and shown again: the same number
		for (String[] t : new String[][] {{"4650", "kg"}, {"55", "°C"}, {"-13", "°C"}}) {
			eq("typed " + t[0], t[0], us.text(Double.parseDouble(Own.exact(us.metric(Double.parseDouble(t[0]), t[1]))), t[1]));
		}
		eq("whole degrees", "37 °F|−4 °F|3 °C|−20 °C|0 °C", us.degrees(3) + "|" + us.degrees(-20) + "|" + metric.degrees(3) + "|" + metric.degrees(-20) + "|" + metric.degrees(-0.2));
		eq("what the car is set to", "miles, °F, lb|km, °C, kg|miles, °C, kg", us.words() + "|" + metric.words() + "|" + gb.words());
	}

	/** What stands beside a choice that goes by the car, and what the record is said to hold. */
	private static void words() {
		String[] w = Words.setting("ev.units");
		Words.now(w, "car", "miles, °F, lb");
		eq("units of the car", "Same as the car (miles, °F, lb)|Metric", Words.label(w, "car") + "|" + Words.label(w, "km"));
		w = Words.setting("ev.plugs");
		Words.now(w, "auto", new Now("plugs=J1772 and CCS1\nfull=71900\n").text("plugs"));
		eq("plugs of the car", "Auto (J1772 and CCS1)|Type 2 and CCS2", Words.label(w, "auto") + "|" + Words.label(w, "ccs2"));
		w = Words.setting("ev.plugs");
		Words.now(w, "auto", new Now(null).text("plugs"));
		eq("no answer: as before", "Auto", Words.label(w, "auto"));
		eq("numbers of an answer", "71900.0 NaN", new Now("full=71900\nclimate\n=3").number("full") + " " + new Now("full=71900").number("climate"));

		Units us = new Units(true, true, true);
		eq("nothing learned", "Nothing to use yet. How easily it rolls takes about 31 mi on faster roads at different speeds, 7 mi so far.",
				ExpertPage.learnedWords(new Now("road=12\nresistance=0\ndraws=0\ncurve=0"), us));
		eq("no answer", "Nothing to use yet.", ExpertPage.learnedWords(new Now(null), us));
		eq("all learned", "Learned: how easily the car rolls, what climate and electronics draw at each outside temperature and the fast charging curve.",
				ExpertPage.learnedWords(new Now("road=80\nresistance=1\ndraws=2\ncurve=5"), us));
	}

	private static String shows(Units u) {
		return u.distance(0).substring(2) + " " + u.name("°C") + " " + u.name("kg");
	}

	/** The limits as shown are within the hooks' own once converted back, and not far inside them. */
	private static void within(Units u, String key, String unit, double min, double max) {
		double lo = u.metric(u.limit(min, unit, true), unit), hi = u.metric(u.limit(max, unit, false), unit), slack = (max - min) * 0.01;
		if (lo < min || hi > max || lo > min + slack || hi < max - slack) AppEvTests.fail(key + ": limits " + lo + " to " + hi + " for " + min + " to " + max);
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
