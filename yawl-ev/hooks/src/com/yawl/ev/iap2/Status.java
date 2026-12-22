package com.yawl.ev.iap2;

import android.os.Parcel;

import com.tcc.iap2server.Iap2Service;
import com.yawl.ev.car.Bus;
import com.yawl.ev.car.Car;
import com.yawl.ev.car.Energy;
import com.yawl.ev.car.Expert;
import com.yawl.ev.car.Learn;
import com.yawl.ev.car.Live;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;

/**
 * The car's range and energy to the phone as iAP2 vehicle status: once the phone has asked for it, and again
 * whenever the car's values change. Always sent from the main thread, never from the thread the phone's
 * messages come in on, which could lock up the two against each other.
 */
final class Status implements Runnable {
	private static final int BOOLEAN = 9;
	private static final Status one = new Status();

	/** This phone was offered the energy, not the range alone. */
	private static volatile boolean energy;

	private boolean started, logged;
	private Live live;
	private byte[] sent;
	private String words;

	private Status() {}

	/** A new identification goes out. The library answers the phone's wish by itself at first: with our values too. */
	static void offered(boolean all) {
		energy = all;
		Bus.later(new Runnable() {
			@Override
			public void run() {
				Learn.now(Expert.now());
			}
		});
		Car.onMain(new Runnable() {
			@Override
			public void run() {
				one.start(false);
				one.logged = false;
				if (one.live != null) one.put();
			}
		});
	}

	/** The phone took the range only. */
	static void rangeOnly() {
		energy = false;
		Link.add(Link.STATUS, Link.TOP, null);
	}

	/** The phone started (true) or stopped (false) vehicle-status updates. */
	static void started(final boolean on) {
		Car.onMain(new Runnable() {
			@Override
			public void run() {
				one.start(on);
			}
		});
	}

	private void start(boolean on) {
		live = Live.get();
		if (live == null) return;
		started = on;
		sent = null;
		live.tell(on ? this : null);
		if (on) run();
	}

	/** Something the phone gets may have changed. */
	@Override
	public void run() {
		try {
			if (!started || !put()) return;
			if (!send()) sent = null;
			else if (!logged) {
				logged = true;
				byte[] asked = Link.asked();
				Bus.step("CarPlay vehicle status: " + words + (asked == null ? "" : Params.find(asked, 0, asked.length, Maps.ENERGY) >= 0
						? "; the phone asked for the energy too" : "; the phone asked for the range only"));
			}
		} catch (Throwable t) {
			Bus.warn("vehicle status", t);
		}
	}

	/** Has the next message carry what the car says now; false when that is what went before. */
	private boolean put() {
		Car car = Car.get();
		int half = car.read(Car.DISPLAY_SOC), km = car.rangeKm();
		Expert x = Expert.now();
		Energy n = energy ? live.now(x) : null;
		byte[] b = energy ? Maps.status(n, half, km, car.rangeWarning(), x, x.learned() ? Learn.last : Learn.NONE) : Maps.range(km, car.rangeWarning());
		if (Arrays.equals(b, sent)) return false;
		Link.add(Link.STATUS, Link.TOP, b);
		sent = b;
		words = "range " + (km < 0 ? "unknown" : car.dist(km)) + ", energy " + (n == null ? "left out" : n.words(car.miles()));
		return true;
	}

	/** Through the running iAP2 service: the one value its own call has room for, the rest is added on the way. */
	private static boolean send() throws Exception {
		Iap2Service s = service();
		if (s == null) return false;
		Field lock = Iap2Service.class.getDeclaredField("mLock");
		lock.setAccessible(true);
		Method valid = Iap2Service.class.getDeclaredMethod("IsValidSvcState");
		valid.setAccessible(true);
		if (!(Boolean) valid.invoke(s)) return false;
		Method send = Iap2Service.class.getDeclaredMethod("Iap2SendVehicleStatus", long.class, Parcel.class);
		send.setAccessible(true);
		Parcel p = Parcel.obtain();
		try {
			// one item: id, type, count, value
			for (int v : new int[] {1, Ident.RANGE_WARNING_ELECTRIC, BOOLEAN, 1, Car.get().rangeWarning() ? 1 : 0}) p.writeInt(v);
			synchronized (lock.get(null)) {
				long h = s.getmHandleIap2();
				return h != 0 && (Boolean) send.invoke(s, h, p);
			}
		} finally {
			p.recycle();
		}
	}

	/** The iAP2 service this process runs. */
	private static Iap2Service service() throws Exception {
		Class<?> at = Class.forName("android.app.ActivityThread");
		Object t = at.getMethod("currentActivityThread").invoke(null);
		Field f = at.getDeclaredField("mServices");
		f.setAccessible(true);
		Object m = f.get(t);
		if (!(m instanceof Map)) return null;
		for (Object s : ((Map<?, ?>) m).values()) if (s instanceof Iap2Service) return (Iap2Service) s;
		return null;
	}
}
