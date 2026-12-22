package com.yawl.ev.gpm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import com.yawl.ev.car.Bus;
import com.yawl.ev.car.Car;
import com.yawl.ev.car.Expert;
import com.yawl.ev.car.Learn;
import com.yawl.ev.car.Live;
import com.yawl.ev.car.Plugs;

/**
 * The app asks what the phone is told (an ordered broadcast); the answer goes back as its result: key=value
 * lines, without what is not known. Nothing runs for it in between.
 */
final class Ask extends BroadcastReceiver {
	static final String ACTION = "com.yawl.ev.NOW";
	private static boolean on;

	static void start() throws Exception {
		if (on) return;
		Car.app().registerReceiver(new Ask(), new IntentFilter(ACTION));
		on = true;
	}

	@Override
	public void onReceive(Context c, Intent i) {
		final StringBuilder b = new StringBuilder();
		boolean car = false;
		try {
			int plugs = Plugs.auto();
			if (plugs != Plugs.UNKNOWN) b.append("plugs=").append(Plugs.name(plugs)).append('\n');
			Live live = Live.get();
			car = live != null;
			if (car) live.said().say(b);
		} catch (Throwable t) {
			Bus.warn("ask", t);
		}
		final boolean record = car;
		final PendingResult answer = goAsync();
		Bus.later(new Runnable() {
			@Override
			public void run() {
				try {
					if (record) Learn.now(Expert.now()).say(b);
				} catch (Throwable t) {
					Bus.warn("ask", t);
				} finally {
					answer.setResultData(b.toString());
					answer.finish();
				}
			}
		});
	}
}
