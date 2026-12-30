package com.yawl.hooks.bt;

import com.broadcom.bt.service.btcmservice.HfDeviceBTCMService;

/** Host tests for the Bluetooth app hook: which phones CarPlay keeps off hands-free, and when the first call goes out. */
public final class BtTests {
	private static int failed;

	/** The factory's service while CarPlay runs or not, with the reason it was told. */
	private static final class Service extends HfDeviceBTCMService {
		private final boolean carPlay;
		private final int reason;

		Service(boolean carPlay, int reason) {
			this.carPlay = carPlay;
			this.reason = reason;
		}

		@Override
		public boolean dK() {
			return carPlay;
		}

		@Override
		public int dL() {
			return reason;
		}
	}

	public static int run() {
		failed = 0;
		check("no CarPlay: every phone as stock", !Others.out(new Service(false, 0), null) && !Others.out(new Service(false, 1), null));
		check("CarPlay on USB: as stock", Others.out(new Service(true, 0), null) && !Others.stay(new Service(true, 0)));
		check("CarPlay over Wi-Fi: the others stay", Others.stay(new Service(true, 1)));
		check("no phone given: as stock", Others.out(new Service(true, 1), null));
		return failed;
	}

	private static void check(String what, boolean ok) {
		if (ok) return;
		System.out.println("  " + what);
		failed++;
	}
}
