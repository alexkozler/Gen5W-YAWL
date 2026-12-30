package com.yawl.wireless.daemon;

/**
 * Both projections sooner after the head unit starts. Android tells the car's apps one after the other that it is up,
 * and those that bring in the phone hear it 5 to 18 s late. They are started here the moment Android is up, in the
 * factory's order. Their turn still comes and changes nothing: each of them takes a second start as one that is running.
 */
final class Early {
	private static final String TAG = "boot";
	/** There while a system update runs: the factory leaves Bluetooth off then. */
	static final String UPDATE = "/storage/upgrade/update.cfg";
	// the car's own names (260903)
	static final String MANAGER = "com.android.bluetooth/com.broadcom.bt.service.btcmservice.HfDeviceBTCMService";
	static final String BLUETOOTH = "com.android.btsettings/com.android.settings2.bluetooth.BluetoothService";
	static final String PROJECTION = "com.daudio.app.phoneprojection/com.daudio.app.phoneprojection.receiver.PhoneProjectionReceiver";
	static final String ANDROID_AUTO = "com.google.android.projection.sink/com.google.android.projection.service.GalReceiverService";
	static final String CARPLAY = "com.daudio.app.dipo/com.daudio.app.dipo.service.DipoService";

	interface Car {
		/** False: Android did not start it. */
		boolean start(String service);

		/** Tells one receiver that Android is up. */
		void tell(String receiver);
	}

	private final Car car;
	private boolean carPlayNext;

	Early(Car car) {
		this.car = car;
	}

	/** Android has just come up. */
	void androidUp(boolean updating) {
		if (updating) {
			Lg.step(TAG, "a system update is under way: nothing is started ahead of the car");
			return;
		}
		// the manager first: it has to be there when Bluetooth comes on
		if (!start("Bluetooth's connection manager", MANAGER) || !start("Bluetooth", BLUETOOTH)) return;
		// told, not started: its receiver also lets the last phone connect by itself again
		car.tell(PROJECTION);
		// often there already: anything on USB brings it in
		start("Android Auto's service", ANDROID_AUTO);
		carPlayNext = true;
	}

	/** Bluetooth can call a phone. CarPlay's service asks it for the car's name and address, so it comes now. */
	void bluetoothReady() {
		if (!carPlayNext) return;
		carPlayNext = false;
		Lg.step(TAG, "Bluetooth is ready");
		start("CarPlay's service", CARPLAY);
	}

	private boolean start(String what, String service) {
		boolean ok = car.start(service);
		Lg.step(TAG, what + (ok ? " started ahead of the car" : " could not be started ahead of the car"));
		return ok;
	}
}
