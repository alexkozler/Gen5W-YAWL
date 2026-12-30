package com.yawl.ev.gpm;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.yawl.ev.car.Bus;
import com.yawl.ev.car.Car;
import com.yawl.ev.car.Charger;
import com.yawl.ev.car.Energy;
import com.yawl.ev.car.Expert;
import com.yawl.ev.car.Learn;
import com.yawl.ev.car.Live;
import com.yawl.ev.car.Precond;

import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * YAWL EV in the factory Android Auto app: the battery level, range and energy model
 * sent as sensor data while a session runs, and preconditioning from the phone's route.
 * YAWL Wireless calls these at its extension points; each catches everything and
 * returns null for "the factory's". The data goes when the session starts and on each
 * change from the car; a phone that asks for it later gets the latest at once. The
 * drive record (Rec) runs here too, from the app's start: the one process that is
 * always there.
 */
public final class Ev {
	/** The version of YAWL Wireless's extension points this was built for (its Yawl.ADDON_API). */
	public static final int YAWL_API = 1;

	private static final Object lock = new Object();
	private static final Handler main = new Handler(Looper.getMainLooper());
	private static final Precond precond = new Precond();
	private static Object src; // the session's SensorSource, null between sessions
	private static boolean model, logged;
	private static int sentSoc = -2, sentKm = -2, sentWarn = -2;
	private static byte[] sentModel, sentShown;

	private static final Runnable report = new Runnable() {
		@Override
		public void run() {
			report();
		}
	};

	static {
		Bus.from("ev.gpm");
	}

	private Ev() {}

	/** The app starts with the head unit: the drive record begins. */
	public static void started(Context c) {
		try {
			Live.keeper = true;
			Ask.start();
			Rec.start();
		} catch (Throwable t) {
			Bus.warn("drive record", t);
		}
	}

	/** Before the session's sensors are set up: int[][3] {sensor, fuel, plug types}; a replacement or null. */
	public static Object sensorTypes(Object f) {
		try {
			return f instanceof int[][] ? Sensors.offer((int[][]) f) : null;
		} catch (Throwable t) {
			Sensors.on = false;
			Bus.warn("sensorTypes", t);
			return null;
		}
	}

	/** The session's sensor channel is set up: the first values go now. */
	public static Object sensors(Object s) {
		try {
			if (s == null || !Sensors.on) return null;
			synchronized (lock) {
				src = s;
				model = Sensors.model;
				logged = false;
				sentSoc = sentKm = sentWarn = -2;
				sentModel = sentShown = null;
			}
			main.post(new Runnable() {
				@Override
				public void run() {
					Live live = Live.get();
					if (live != null) live.tell(report);
					report();
					started(null); // the receiver may have started again since the unit did
				}
			});
		} catch (Throwable t) {
			Bus.warn("sensors", t);
		}
		return null;
	}

	/**
	 * The session ends, its sensors are about to go: nothing more is sent to them. Waits at most for one report
	 * already under way.
	 */
	public static Object stop(Object s) {
		try {
			synchronized (lock) {
				if (s != null && s != src) return null;
				src = null;
			}
			main.post(new Runnable() {
				@Override
				public void run() {
					Live live = Live.get();
					if (live != null) live.tell(null);
					precond.route("Google Maps", false, -1, -1);
				}
			});
		} catch (Throwable t) {
			Bus.warn("stop", t);
		}
		return null;
	}

	/**
	 * YAWL Wireless: the phone's route (needs Android Auto's navigation state, protocol 1.6 and
	 * later). Object[] {Boolean active, String destination, Integer meters left, Integer seconds left,
	 * Boolean DC charger or null when the phone did not say}.
	 */
	public static Object navigation(Object state) {
		try {
			if (!(state instanceof Object[])) return null;
			Object[] a = (Object[]) state;
			final boolean active = a.length > 0 && Boolean.TRUE.equals(a[0]);
			String dest = a.length > 1 && a[1] instanceof String ? (String) a[1] : null;
			final int meters = active && a.length > 2 && a[2] instanceof Integer ? (Integer) a[2] : -1;
			final int seconds = active && a.length > 3 && a[3] instanceof Integer ? (Integer) a[3] : -1;
			Boolean said = a.length > 4 && a[4] instanceof Boolean ? (Boolean) a[4] : null;
			final boolean charger = active && (said != null ? said : Charger.dc(dest));
			main.post(new Runnable() {
				@Override
				public void run() {
					precond.route("Google Maps", charger, meters, seconds);
				}
			});
		} catch (Throwable t) {
			Bus.warn("navigation", t);
		}
		return null;
	}

	/**
	 * Battery level, range and energy model to the session when they changed (main thread). The fuel report is
	 * kept for a phone that has not asked yet. The energy model goes at once, and one that is short enough is
	 * kept for the phone's ask as well, if it comes: with what was learned it may not be, so the first goes
	 * out without them too. The dash's percent goes with it: Maps shows that, not its own.
	 */
	static void report() {
		Car car = Car.get();
		Live live = Live.get();
		if (car == null || live == null) return;
		int soc = car.soc(), km = car.rangeKm(), warn = car.rangeWarning() ? 1 : 0;
		Expert x = Expert.now();
		synchronized (lock) {
			if (src == null || soc < 0) return;
			try {
				if (soc != sentSoc || km != sentKm || warn != sentWarn) {
					fuel(src, soc, km, warn == 1);
					sentSoc = soc;
					sentKm = km;
					sentWarn = warn;
				}
				Energy n = model ? live.now(x) : null;
				if (n != null) {
					byte[] whole = Model.message(n, x, x.learned() ? Learn.last : null);
					if (sentModel == null && whole.length - Model.MARK.length > Model.HOLD) diagnostics(src, Model.message(n, x, null));
					if (!Arrays.equals(whole, sentModel)) diagnostics(src, whole);
					sentModel = whole;
					byte[] shown = Model.shown(n, soc);
					if (shown != null && !Arrays.equals(shown, sentShown)) diagnostics(src, shown);
					sentShown = shown;
				}
				if (!logged) {
					logged = true;
					Bus.step("Android Auto: battery " + soc + "%, range " + (km < 0 ? "unknown" : car.dist(km))
							+ (model ? n == null ? ", energy model left out (battery size unknown)" : ", energy model " + n.words(car.miles()) : "")
							+ (sentShown == null ? "" : ", the dash's percent with it"));
				}
			} catch (Throwable t) {
				Bus.warn("report", t);
			}
		}
	}

	private static Method fuelCall, diagCall;

	/** The fuel report with the level and the range; the factory's own always says it has neither. */
	private static void fuel(Object s, int soc, int km, boolean warn) throws Exception {
		if (fuelCall == null) {
			fuelCall = s.getClass().getDeclaredMethod("nativeReportFuelData", boolean.class, int.class, boolean.class, int.class,
					boolean.class, boolean.class);
			fuelCall.setAccessible(true);
		}
		fuelCall.invoke(s, true, soc, km >= 0, Math.max(km, 0), true, warn);
	}

	/** The energy model, once Lib.aa() said the library change is in. */
	private static void diagnostics(Object s, byte[] b) throws Exception {
		if (diagCall == null) {
			diagCall = s.getClass().getDeclaredMethod("nativeReportDiagnosticsData", byte[].class);
			diagCall.setAccessible(true);
		}
		diagCall.invoke(s, (Object) b);
	}
}
