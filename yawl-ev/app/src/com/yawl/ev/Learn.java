package com.yawl.ev;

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
 * What the drive record tells: driving resistance, power draw by outside temperature and the fast
 * charging curve. Worked out when the Expert page opens, and only offered: nothing here is sent by
 * itself. The lines are written by the hooks (gpm Rec and Stretch, which say what each holds).
 */
final class Learn {
	static final String DIR = "/data/nemesis/logs/yawl.ev";
	/** Fewer kilometers than this above walking pace say nothing yet. */
	static final int LEAST_KM = 50;
	private static final double G = 9.81;

	int drives, charges;
	double km, hours;
	/** N and N/(m/s)², NaN for not known yet; at the battery, so every loss on the way is in them. */
	double a = Double.NaN, c = Double.NaN;
	/** kW, NaN for no fast charge yet. */
	double peak = Double.NaN;
	/** {outside °C, W} and {level %, kW} */
	final List<double[]> draw = new ArrayList<double[]>(), curve = new ArrayList<double[]>();
	boolean readable;

	private final List<double[]> road = new ArrayList<double[]>();
	private final Map<Integer, double[]> byTemp = new TreeMap<Integer, double[]>();
	private final Map<Integer, Double> byLevel = new TreeMap<Integer, Double>();

	/** mass: the car's weight in kg. forget: minute before which nothing counts. */
	static Learn read(String dir, double mass, long forget) {
		Learn l = new Learn();
		for (String name : new String[] {"drives.1.txt", "drives.txt"}) l.file(new File(dir, name), mass, forget);
		l.work();
		return l;
	}

	/** The battery's usable energy as the hooks worked it out (kWh), NaN for not yet. */
	static double usable(String dir) {
		try {
			BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(new File(dir, "usable.txt"))));
			try {
				return Long.parseLong(r.readLine().trim()) / 1000.0;
			} finally {
				r.close();
			}
		} catch (Exception e) {
			return Double.NaN;
		}
	}

	private void file(File f, double mass, long forget) {
		boolean count = true;
		try {
			BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "US-ASCII"));
			try {
				readable = true;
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
		hours += s / 3600;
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
		road.add(new double[] {m, n(w[4]), joules});
	}

	private void charge(String[] w) {
		double s = n(w[1]), kw = n(w[2]) * 2 * 3.6 / s;
		if (s < 45 || kw < 20) return; // an ordinary charger
		if (!(kw <= peak)) peak = kw;
		int level = (int) n(w[4]) / 2 / 10 * 10;
		Double best = byLevel.get(level);
		if (best == null || kw > best) byLevel.put(level, kw);
	}

	private void work() {
		for (Map.Entry<Integer, double[]> e : byTemp.entrySet()) {
			double[] v = e.getValue();
			if (v[1] >= 1 / 3.0) draw.add(new double[] {e.getKey(), Math.round(v[0] / v[1] / 50) * 50});
		}
		for (Map.Entry<Integer, Double> e : byLevel.entrySet()) curve.add(new double[] {e.getKey(), Math.round(e.getValue())});
		if (curve.size() < 3) curve.clear();
		if (peak == peak) peak = Math.round(peak);
		double far = 0;
		for (double[] r : road) far += r[0] / 1000;
		if (far < LEAST_KM) return;
		// twice: the second time without the lines the first fit explains worst
		double[] fit = fit(road);
		if (fit == null) return;
		double sum = 0;
		for (double[] r : road) sum += miss(fit, r) * miss(fit, r);
		double most = 2.5 * Math.sqrt(sum / road.size());
		List<double[]> kept = new ArrayList<double[]>();
		for (double[] r : road) if (Math.abs(miss(fit, r)) <= most) kept.add(r);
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

	private static double n(String s) {
		return Double.parseDouble(s);
	}
}
