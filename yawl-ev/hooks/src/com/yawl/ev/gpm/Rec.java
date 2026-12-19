package com.yawl.ev.gpm;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * The drive record: about a line a minute while the car is READY or charging, so the app can work out
 * what the car does not say. Driven by the car's events and the GPS reports; a line is written when
 * the remaining energy steps and the last one was a minute ago. Two files of at most LIMIT: when the
 * first is full it becomes the second, and the oldest go. The package makes the files (post.sh).
 */
final class Rec implements Car.Watcher, LocationListener {
	static final String DIR = "/data/nemesis/logs/yawl.ev";
	static final String FILE = DIR + "/drives.txt", OLD = DIR + "/drives.1.txt";
	static final long LIMIT = 256 * 1024;
	private static final long LINE = 60000;
	private static final int NONE = 0, DRIVE = 1, CHARGE = 2;
	private static final int SLOW_120 = 27, SLOW = 28, CHARGING = 29, FAST = 40;
	/** Odometer and the car's own energy totals: noted at both ends of a drive, to learn what they count. */
	private static final int[] TOTALS = {31, 71, 72, 88, 89, 90, 66, 68, 73};
	/** While charging: minutes left, the car's charging power readings. */
	private static final int[] CHARGE_MORE = {21, 37, 83, 108};

	private static Rec rec;

	private final Context context;
	private final Car car;
	private final Live live;
	private final Stretch stretch = new Stretch();
	private int mode, charging;
	private boolean ready;
	private String head; // the drive's first line, until there is a second to go with it
	private String totals;

	private Rec(Context c, Car car, Live live) {
		context = c;
		this.car = car;
		this.live = live;
	}

	/** Once per process, on the main thread. */
	static void start() throws Exception {
		Live live = Live.get();
		if (rec != null || live == null || !Car.get().electric()) return;
		rec = new Rec(Car.app(), Car.get(), live);
		rec.car.watch(rec, SLOW_120, SLOW, CHARGING, FAST, Car.EV_RDY, Live.CLIMATE_POWER, Live.OTHER_POWER, Live.HEATER_POWER);
	}

	@Override
	public void changed(int flag, int value) {
		long now = SystemClock.elapsedRealtime();
		if (flag == Car.ENERGY) {
			mode(); // the switch may have changed
			step(value, now);
		} else if (flag == Live.CLIMATE_POWER || flag == Live.OTHER_POWER || flag == Live.HEATER_POWER) {
			int w = Live.watts(flag, value);
			if (w >= 0) stretch.power(flag == Live.CLIMATE_POWER ? Stretch.CLIMATE : flag == Live.OTHER_POWER ? Stretch.OTHER : Stretch.HEATER, w, now);
		} else if (flag == Car.EV_RDY) {
			ready = value == 1;
			mode();
		} else if (flag == SLOW_120 || flag == SLOW || flag == CHARGING || flag == FAST) {
			int bit = flag == FAST ? 8 : 1 << flag - SLOW_120;
			charging = value == 1 ? charging | bit : charging & ~bit;
			mode();
		}
	}

	private void mode() {
		boolean on = Conf.on("ev.record", true);
		int want = !on ? NONE : charging != 0 ? CHARGE : ready ? DRIVE : NONE;
		if (want == mode) return;
		LocationManager gps = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
		if (mode == DRIVE) gps.removeUpdates(this);
		if (mode != NONE && head == null) write("k," + totals + "," + totals());
		stretch.close();
		mode = want;
		Bus.step("drive record: " + (!on ? "switched off" : mode == NONE ? "stopped, the car is off" : mode == DRIVE ? "on, the car is ready" : "on, charging")
				+ ", battery " + car.soc() + "%");
		if (mode == NONE) return;
		head = mode == DRIVE ? "d" : "p";
		totals = totals();
		if (mode == DRIVE) gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this, Looper.getMainLooper());
	}

	/** The remaining energy stepped: the one moment it is known exactly, so every line starts and ends on one. */
	private void step(int raw, long now) {
		if (mode == NONE || raw <= 0 || raw >= 65535) return;
		if (stretch.open()) {
			if (stretch.age(now) < LINE) return;
			int level = car.read(Car.DISPLAY_SOC);
			String temps = whole(live.battery) + "," + whole(live.outside);
			String line = mode == DRIVE ? stretch.drive(raw, level, temps, now)
					: stretch.charge(raw, level, temps, charging + "," + values(CHARGE_MORE), now);
			if (head != null) line = head + "," + System.currentTimeMillis() / 60000 + "," + car.read(Car.EV_CAPACITY) + "\n" + line;
			head = null;
			write(line);
		}
		stretch.open(raw, now);
	}

	@Override
	public void onLocationChanged(Location l) {
		if (l.hasSpeed()) stretch.move(l.getSpeed(), l.hasAltitude() ? l.getAltitude() : Double.NaN, SystemClock.elapsedRealtime());
	}

	@Override
	public void onStatusChanged(String provider, int status, Bundle extras) {}

	@Override
	public void onProviderEnabled(String provider) {}

	@Override
	public void onProviderDisabled(String provider) {}

	private static String whole(double v) {
		return v == v ? String.valueOf(Math.round(v)) : "";
	}

	private String totals() {
		return values(TOTALS);
	}

	private String values(int[] flags) {
		StringBuilder b = new StringBuilder();
		for (int f : flags) b.append(b.length() == 0 ? "" : ",").append(car.read(f));
		return b.toString();
	}

	private static void write(final String line) {
		final double forget = Expert.now().number("forget", 0, 1e9, 0);
		Bus.later(new Runnable() {
			@Override
			public void run() {
				add(new File(FILE), new File(OLD), line + "\n", LIMIT, (long) forget);
			}
		});
	}

	/** Adds text to f. The files are the package's: only their contents change. forget: drop what began before this minute. */
	static void add(File f, File old, String text, long limit, long forget) {
		if (!f.exists()) return; // not installed the usual way: no record
		try {
			if (forget > 0 && (began(f) < forget || began(old) < forget)) {
				put(old, new byte[0], false);
				put(f, new byte[0], false);
			}
			if (f.length() + text.length() > limit) {
				put(old, read(f), false);
				put(f, new byte[0], false);
			}
			put(f, text.getBytes("US-ASCII"), true);
		} catch (IOException e) {
			Bus.warn("drive record", e);
		}
	}

	/** The minute the first drive in f began; after everything when there is none. */
	static long began(File f) throws IOException {
		BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "US-ASCII"));
		try {
			for (String l; (l = r.readLine()) != null;) {
				String[] w = l.split(",");
				if (w.length > 2 && (w[0].equals("d") || w[0].equals("p"))) return Long.parseLong(w[1]);
			}
		} catch (NumberFormatException e) {
			// a line cut short by a power cut: as none
		} finally {
			r.close();
		}
		return Long.MAX_VALUE;
	}

	private static byte[] read(File f) throws IOException {
		byte[] b = new byte[(int) f.length()];
		InputStream in = new FileInputStream(f);
		try {
			int n = 0;
			for (int k; n < b.length && (k = in.read(b, n, b.length - n)) > 0;) n += k;
		} finally {
			in.close();
		}
		return b;
	}

	private static void put(File f, byte[] b, boolean append) throws IOException {
		FileOutputStream o = new FileOutputStream(f, append);
		try {
			o.write(b);
		} finally {
			o.close();
		}
	}

	/** The one number a file holds, 0 for none. */
	static long number(String path) {
		try {
			return Long.parseLong(new String(read(new File(path)), "US-ASCII").trim());
		} catch (Exception e) {
			return 0;
		}
	}

	/** Puts text in a file the package made. */
	static void put(String path, String text) {
		try {
			if (new File(path).exists()) put(new File(path), text.getBytes("US-ASCII"), false);
		} catch (IOException e) {
			Bus.warn(path, e);
		}
	}
}
