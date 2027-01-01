package com.yawl.hooks;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.Set;

/**
 * How each phone got along with a picture in H.265, for Android Auto ("aa") and CarPlay ("cp"). The daemon keeps it in a
 * small file, over restarts too (its Phones has the rules); the file says what counts. What the daemon has not
 * written down yet, or could not, counts here until the app starts again.
 * In the same file: the version of Android Auto of a phone that turned a newer one down.
 */
public final class H265 {
	private static final String PHONES = "/data/nemesis/yawl/h265-phones";
	/** A phone the car does not know by anything. */
	private static final String NOBODY = "?";

	private static final Set<String> untold = new HashSet<String>();

	private H265() {}

	/** What the car knows a phone by, as one word. */
	public static String id(String known) {
		String s = known == null ? "" : known.trim();
		return s.length() == 0 ? NOBODY : s.toUpperCase().replace(' ', '_');
	}

	/** Why this phone gets H.264, or null when it may be offered H.265. */
	public static synchronized String not(String app, String id) {
		String how = how(app, id);
		if ("bad".equals(how)) return "an earlier try with this phone failed, in the phone or in the car (H.265 off and on again: another try)";
		if ("wait".equals(how) || untold.contains(app + ' ' + id)) return "the last try failed, in the phone or in the car, so not until the head unit starts again";
		return null;
	}

	/** Pictures from this phone were seen in H.265 before. */
	public static boolean fine(String app, String id) {
		return "good".equals(how(app, id));
	}

	/** Pictures from this phone were seen in H.265. */
	public static void good(String app, String id) {
		if (!id.equals(NOBODY) && !fine(app, id)) Yawl.send("h265 " + app + " good " + id);
	}

	/** It was offered H.265 and that went wrong. sure: because of H.265, as far as can be seen. */
	public static synchronized void failed(final String app, final String id, boolean sure) {
		untold.add(app + ' ' + id);
		Yawl.send("h265 " + app + (sure ? " bad " : " wait ") + id);
		Yawl.bus().post(new Runnable() { // runs when the daemon has answered the line before
			@Override
			public void run() {
				synchronized (H265.class) {
					String how = how(app, id);
					if ("bad".equals(how) || "wait".equals(how)) untold.remove(app + ' ' + id);
				}
			}
		});
	}

	/** The version of Android Auto that this phone named when it turned a newer one down; null: it never did. */
	public static String version(String id) {
		return how("asks", id);
	}

	/** It named this one; null: it has a newer one now. */
	public static void version(String id, String v) {
		if (!id.equals(NOBODY)) Yawl.send("h265 asks " + (v == null ? "none" : v) + ' ' + id);
	}

	/** The switch is off. */
	public static synchronized void off(String app) {
		for (String s : untold.toArray(new String[untold.size()])) if (s.startsWith(app + ' ')) untold.remove(s);
	}

	/** What the daemon has written of it; null for nothing. */
	private static String how(String app, String id) {
		BufferedReader in = null;
		try {
			in = new BufferedReader(new InputStreamReader(new FileInputStream(PHONES), "UTF-8"));
			for (String l; (l = in.readLine()) != null;) {
				String[] w = l.split(" ");
				if (w.length == 3 && w[0].equals(app) && w[1].equals(id)) return w[2];
			}
		} catch (IOException e) {
			// none yet
		} finally {
			try {
				if (in != null) in.close();
			} catch (IOException e) {
				// read already
			}
		}
		return null;
	}
}
