package com.yawl.wireless.daemon;

import android.os.Looper;

/**
 * YAWL Wireless's daemon. NEMESIS runs it as root through svc/daemon.sh:
 * app_process with this jar as CLASSPATH. It keeps running; if it ends, NEMESIS starts it again.
 */
public final class Main {
	static final String VERSION = "0.5.14";

	private Main() {}

	public static void main(String[] args) {
		Looper.prepareMainLooper();
		new Core().start();
		Looper.loop();
	}
}
