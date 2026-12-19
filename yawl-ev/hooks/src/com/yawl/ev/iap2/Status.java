package com.yawl.ev.iap2;

import android.os.Parcel;

import com.tcc.iap2server.Iap2Service;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * The electric range and its warning to the phone as iAP2 vehicle status: once the phone has asked
 * for vehicle status, and again whenever the car's values change. Always sent from the main thread,
 * never from the thread the phone's messages come in on, which could lock up the two against each
 * other.
 */
final class Status implements Car.Watcher {
	static final int NUM16 = 1, BOOLEAN = 9;
	private static final Status one = new Status();

	private boolean offered, range, started, logged;
	private int sentKm = -2, sentWarn = -2;

	private Status() {}

	/** A new identification went out: what it offered; nothing is sent before the phone asks. */
	static void offered(final boolean withRange) {
		Car.onMain(new Runnable() {
			@Override
			public void run() {
				one.offered = true;
				one.range = withRange;
				one.started = false;
				one.logged = false;
			}
		});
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
		Car car = Car.get();
		if (!offered || car == null) return;
		started = on;
		sentKm = sentWarn = -2;
		if (on) {
			car.watch(this);
			send(car);
		} else {
			car.unwatch(this);
		}
	}

	@Override
	public void changed(int flag, int value) {
		if (!started) return;
		if (flag == Car.ELECTRIC_DTE || flag == Car.TOTAL_DTE || flag == Car.DTE_WARNING || flag == Car.TRIP_UNIT) send(Car.get());
	}

	private void send(Car car) {
		int km = range ? car.rangeKm() : -1;
		int warn = car.rangeWarning() ? 1 : 0;
		if (km == sentKm && warn == sentWarn) return;
		Parcel p = Parcel.obtain();
		try {
			p.writeInt(km >= 0 ? 2 : 1);
			if (km >= 0) item(p, Ident.RANGE_ELECTRIC, NUM16, Math.min(km, 0xffff));
			item(p, Ident.RANGE_WARNING_ELECTRIC, BOOLEAN, warn);
			if (!sendNow(p)) return;
			sentKm = km;
			sentWarn = warn;
			if (!logged) {
				logged = true;
				Bus.step("CarPlay vehicle status: range " + (km >= 0 ? car.dist(km) : "not offered") + ", warning " + (warn == 1 ? "on" : "off"));
			}
		} catch (Throwable t) {
			Bus.warn("vehicle status", t);
		} finally {
			p.recycle();
		}
	}

	/** One item as the library reads it: id, type, count, value. */
	static void item(Parcel p, int id, int type, int value) {
		p.writeInt(id);
		p.writeInt(type);
		p.writeInt(1);
		p.writeInt(value);
	}

	/** Through the running iAP2 service. */
	private static boolean sendNow(Parcel p) throws Exception {
		Iap2Service s = service();
		if (s == null) return false;
		Field lock = Iap2Service.class.getDeclaredField("mLock");
		lock.setAccessible(true);
		Method valid = Iap2Service.class.getDeclaredMethod("IsValidSvcState");
		valid.setAccessible(true);
		if (!(Boolean) valid.invoke(s)) return false;
		Method send = Iap2Service.class.getDeclaredMethod("Iap2SendVehicleStatus", long.class, Parcel.class);
		send.setAccessible(true);
		synchronized (lock.get(null)) {
			long h = s.getmHandleIap2();
			return h != 0 && (Boolean) send.invoke(s, h, p);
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
