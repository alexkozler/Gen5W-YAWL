package com.yawl.ev;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.TreeSet;

/**
 * The app's words against the settings the package declares (system property ev.post = the
 * postinstall script): every switch is labelled, with the same values. Also the log filter.
 */
public final class AppEvTests {
	private static int failed;

	public static int run() throws Exception {
		failed = 0;
		String post = System.getProperty("ev.post");
		int n = 0;
		BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(post), "UTF-8"));
		for (String l; (l = r.readLine()) != null;) {
			// echo "setting=<key> <applies> <default> <others...>"
			int at = l.indexOf("\"setting=");
			if (at < 0) continue;
			n++;
			String[] w = l.substring(at + 9, l.indexOf('"', at + 1)).trim().split(" +");
			String[] words = Words.setting(w[0]);
			if (words == null) {
				fail(w[0] + " has no words in the app");
				continue;
			}
			TreeSet<String> want = new TreeSet<String>(Arrays.asList(w).subList(2, w.length));
			TreeSet<String> got = new TreeSet<String>();
			for (int i = 2; i < words.length; i += 2) got.add(words[i]);
			if (!want.equals(got)) fail(w[0] + ": package values " + want + ", app values " + got);
			// the app's note: the phones' switches wait for the next connection, the units and the record do not
			if (!w[1].equals(w[0].equals("ev.units") || w[0].equals("ev.record") ? "live" : "session")) fail(w[0] + ": applies " + w[1]);
		}
		r.close();
		if (n != 5) fail("expected 5 settings in " + post + ", found " + n);
		if (!Words.ev("12-17 10:00:00.000 ev.iap2: CarPlay: told the phone the car is electric")) fail("EV line not kept");
		if (Words.ev("12-17 10:00:00.000 daemon: started")) fail("other line kept");
		ExpertTests.run();
		return failed;
	}

	static void fail(String what) {
		failed++;
		System.out.println("  FAIL " + what);
	}
}
