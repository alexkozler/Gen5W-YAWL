package com.yawl.wireless.daemon;

import com.yawl.wireless.Proto;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * How each phone got along with a picture in H.265 (switches aa.h265 and cp.h265). The hooks tell it here, and read the
 * file themselves before they offer it to a phone again. One line a phone, "<aa|cp> <id> <how>":
 *   good  its pictures were seen in H.265;
 *   bad   it was offered H.265 and that went wrong: H.264 from then on;
 *   wait  the same, but only until the head unit starts again: it is not sure that H.265 was to blame, or the phone was
 *         good before, and one bad moment says little about it;
 *   once  that was so before this start. It is offered H.265 again; if that goes wrong too, the phone is bad.
 * The switch turned off or on forgets its phones: that is how one gets another try. So does another version of ours,
 * which may offer it in another way.
 * And "asks <id> <version>": the phone turned down the version of Android Auto that the car asked for and named this one.
 */
final class Phones {
	static final String GOOD = "good", BAD = "bad", WAIT = "wait";
	private static final String ONCE = "once", ASKS = "asks", NONE = "none";
	/** A phone the car does not know by anything: never more than wait. */
	static final String NOBODY = "?";
	private static final int MOST = 40;

	private final File file;
	private final String version;
	private final List<String[]> phones = new ArrayList<String[]>(); // app, id, how; the last one told of last

	Phones(String path, String version) {
		file = new File(path);
		this.version = "version " + version;
	}

	/** fresh: the head unit has just started. */
	void load(boolean fresh) {
		phones.clear();
		String text = Lg.read(file);
		String[] lines = text.split("\n");
		for (String l : lines) {
			String[] w = l.split(" ");
			if (!lines[0].equals(version) || w.length != 3) continue;
			if (w[0].equals(ASKS) ? !number(w[2]) : !app(w[0]) || !how(w[2]) && !w[2].equals(ONCE)) continue;
			if (fresh && w[2].equals(WAIT)) w[2] = ONCE;
			if (!w[2].equals(ONCE) || !w[1].equals(NOBODY)) phones.add(w);
		}
		if (text.length() > 0 && !text.equals(text())) save();
	}

	private static boolean app(String s) {
		return s.equals("aa") || s.equals("cp");
	}

	private static boolean how(String s) {
		return s.equals(GOOD) || s.equals(BAD) || s.equals(WAIT);
	}

	private static boolean number(String s) {
		return s.matches("\\d+\\.\\d+");
	}

	private String[] find(String app, String id) {
		for (String[] p : phones) if (p[0].equals(app) && p[1].equals(id)) return p;
		return null;
	}

	/**
	 * "<app> <good|bad|wait> <id>" from a hook; wait: it went wrong, but not surely because of H.265. Or "asks <version|none> <id>".
	 * Null when kept, else why not.
	 */
	String say(String line) {
		String[] w = line.trim().split(" +");
		boolean asks = w.length == 3 && w[0].equals(ASKS) && (number(w[1]) || w[1].equals(NONE));
		if (!asks && (w.length != 3 || !app(w[0]) || !how(w[1]))) return "h265 takes <aa|cp> <good|bad|wait> <id>, or asks <version|none> <id>";
		String how = w[1];
		String[] was = find(w[0], w[2]);
		if (was != null) phones.remove(was);
		if (!asks && !how.equals(GOOD)) {
			if (w[2].equals(NOBODY) || was != null && was[2].equals(GOOD)) how = WAIT;
			else if (was != null && (was[2].equals(ONCE) || was[2].equals(BAD))) how = BAD;
		}
		if (!how.equals(NONE)) phones.add(new String[] {w[0], w[2], how});
		if (phones.size() > MOST) phones.remove(0);
		return save() ? null : "could not write " + file;
	}

	/** The switch of this app was turned. */
	void turned(String app) {
		int n = phones.size();
		for (int i = n; i-- > 0;) if (phones.get(i)[0].equals(app)) phones.remove(i);
		if (phones.size() != n) save();
	}

	private String text() {
		StringBuilder s = new StringBuilder(version).append('\n');
		for (String[] p : phones) s.append(p[0]).append(' ').append(p[1]).append(' ').append(p[2]).append('\n');
		return s.toString();
	}

	private boolean save() {
		File next = new File(file + ".tmp"); // whole or not at all, for the hooks that read it
		return Lg.overwrite(next, text()) && next.setReadable(true, false) && next.renameTo(file);
	}
}
