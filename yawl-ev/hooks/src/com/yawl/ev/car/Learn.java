package com.yawl.ev.car;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What the drive record (gpm Rec) tells: driving resistance, power draw by outside temperature and the fast
 * charging curve. Read when the receiver starts, after each drive and when the app asks; the phone gets it
 * unless the owner switched it off (Expert.learned).
 */
public final class Learn {
	/** The record: the package makes the files, the Android Auto side fills them, both sides read them. */
	public static final String DIR = "/data/nemesis/logs/yawl.ev", FILE = DIR + "/drives.txt", OLD = DIR + "/drives.1.txt";
	/** Fewer kilometers than this above walking pace say nothing yet. */
	static final int LEAST_KM = 50;
	private static final double G = 9.81;

	/** Nothing learned. */
	public static final Learn NONE = new Learn();
	/** As last read; nothing at first. Any thread. */
	public static volatile Learn last = NONE;
	private static String from = "";

	int drives, charges;
	/** Driven in all, and at the speeds that show the resistance. */
	double km, road;
	/** N and N/(m/s)², NaN for not known yet; at the battery, so every loss on the way is in them. */
	public double a = Double.NaN, c = Double.NaN;
	/** {outside °C, W} and {level %, kW} */
	public final List<double[]> draw = new ArrayList<double[]>(), curve = new ArrayList<double[]>();

	private final List<double[]> open = new ArrayList<double[]>();
	private final Map<Integer, double[]> byTemp = new TreeMap<Integer, double[]>();
	private final Map<Integer, Double> byLevel = new TreeMap<Integer, Double>();

	/** Reads the record again when it, the weight or the mark is another than last time. Not on the main thread. */
	public static synchronized Learn now(Expert x) {
		Car car = Car.get();
		long size = car == null ? 0 : car.capacityWh();
		double mass = x.mass(size), fastest = x.fastest(size);
		long forget = (long) x.number("forget", 0, 1e9, 0);
		File a = new File(FILE), b = new File(OLD);
		String is = a.length() + " " + a.lastModified() + " " + b.length() + " " + b.lastModified() + " " + mass + " " + fastest + " " + forget;
		if (!is.equals(from)) last = read(DIR, mass == mass ? mass : Expert.LONG_RANGE[0], fastest, forget);
		from = is;
		return last;
	}

	/** For the app: how much there is, and what came of it. */
	public void say(StringBuilder s) {
		s.append("drives=").append(drives).append("\ncharges=").append(charges).append("\nkm=").append(Math.round(km)).append("\nroad=")
				.append(Math.round(road)).append("\nresistance=").append(a == a ? 1 : 0).append("\ndraws=").append(draw.size()).append("\ncurve=")
				.append(curve.size()).append('\n');
	}

	/** mass: the car's weight in kg. fastest: the most it takes at a charger, in kW. forget: minute before which nothing counts. */
	static Learn read(String dir, double mass, double fastest, long forget) {
		Learn l = new Learn();
		for (String name : new String[] {"drives.1.txt", "drives.txt"}) l.file(new File(dir, name), mass, forget);
		l.work(fastest);
		return l;
	}

	private void file(File f, double mass, long forget) {
		boolean count = true;
		try {
			BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "US-ASCII"));
			try {
				for (String s; (s = r.readLine()) != null;) {
					String[] w = s.split(",", -1);
					try {
						if (w[0].equals("d") || w[0].equals("p")) {
							count = Long.parseLong(w[1]) >= forget;
							if (count && w[0].equals("d")) drives++;
							else if (count) charges++;
						} else if (count && w[0].equals("r") && w.length == 14) drive(w, mass);
						else if (count && w[0].equals("c") && w.length >= 7) charge(w);
					} catch (RuntimeException e) {
						// a line cut short by a power cut
					}
				}
			} finally {
				r.close();
			}
		} catch (IOException e) {
			// no record yet
		}
	}

	private void drive(String[] w, double mass) {
		double s = n(w[1]), m = n(w[2]), used = n(w[7]) * 2, aside = n(w[8]) + n(w[9]) + n(w[10]);
		if (m > 0) km += m / 1000;
		if (w[13].length() > 0 && s > 0) {
			int t = (int) Math.round(n(w[13]) / 5) * 5;
			double[] sum = byTemp.get(t);
			if (sum == null) byTemp.put(t, sum = new double[2]);
			sum[0] += aside;
			sum[1] += s / 3600;
		}
		// on the open road only: in town the brakes decide, not the resistance
		if (m < 500 || m / s < 8) return;
		double joules = (used - aside) * 3600 - mass * G * n(w[5]) / 10 - mass * n(w[6]) / 2;
		open.add(new double[] {m, n(w[4]), joules});
		road += m / 1000;
	}

	private void charge(String[] w) {
		double s = n(w[1]), kw = n(w[2]) * 2 * 3.6 / s;
		if (s < 45 || kw < 20) return; // an ordinary charger
		int level = (int) n(w[4]) / 2 / 10 * 10;
		Double best = byLevel.get(level);
		if (best == null || kw > best) byLevel.put(level, kw);
	}

	private void work(double fastest) {
		double most = 0;
		for (Map.Entry<Integer, double[]> e : byTemp.entrySet()) {
			double[] v = e.getValue();
			if (v[1] >= 1 / 3.0) draw.add(new double[] {e.getKey(), Math.round(v[0] / v[1] / 50) * 50});
		}
		for (Map.Entry<Integer, Double> e : byLevel.entrySet()) {
			curve.add(new double[] {e.getKey(), Math.round(e.getValue())});
			most = Math.max(most, e.getValue());
		}
		// one that ends early would make the slow last part look fast; one from slower chargers or a cold
		// battery says what those gave, not what the car takes
		if (curve.size() < 3 || curve.get(curve.size() - 1)[0] < 80 || !(most >= fastest / 2)) curve.clear();
		if (road < LEAST_KM) return;
		// twice: the second time without the lines the first fit explains worst
		double[] fit = fit(open);
		if (fit == null) return;
		double sum = 0;
		for (double[] r : open) sum += miss(fit, r) * miss(fit, r);
		double far = 2.5 * Math.sqrt(sum / open.size());
		List<double[]> kept = new ArrayList<double[]>();
		for (double[] r : open) if (Math.abs(miss(fit, r)) <= far) kept.add(r);
		fit = fit(kept);
		if (fit == null || fit[0] < 30 || fit[0] > 800 || fit[1] < 0.1 || fit[1] > 2) return;
		a = Math.round(fit[0]);
		c = Math.round(fit[1] * 1000) / 1000.0;
	}

	/** How far a line is off the fit, in joules over the root of its length: a long one may be off by more. */
	private static double miss(double[] fit, double[] r) {
		return (r[2] - fit[0] * r[0] - fit[1] * r[1]) / Math.sqrt(r[0]);
	}

	/** Least squares for joules = A metres + C sum(v³ dt); null when the speeds are too alike to tell the two apart. */
	private static double[] fit(List<double[]> rows) {
		double xx = 0, xy = 0, yy = 0, xe = 0, ye = 0;
		for (double[] r : rows) {
			xx += r[0];
			xy += r[1];
			yy += r[1] * r[1] / r[0];
			xe += r[2];
			ye += r[1] * r[2] / r[0];
		}
		double det = xx * yy - xy * xy;
		if (!(det > 0.02 * xx * yy)) return null;
		return new double[] {(xe * yy - ye * xy) / det, (ye * xx - xe * xy) / det};
	}

	/** y at x on the line through the points; beyond either end, that end's. */
	public static double along(List<double[]> t, double x) {
		double[] from = t.get(0);
		if (x <= from[0]) return from[1];
		for (double[] to : t) {
			if (x <= to[0]) return from[1] + (to[1] - from[1]) * (x - from[0]) / (to[0] - from[0]);
			from = to;
		}
		return from[1];
	}

	private static double n(String s) {
		return Double.parseDouble(s);
	}
}
