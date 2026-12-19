package com.yawl.hooks.navi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import com.mnsoft.navi.NativeCall;
import com.yawl.hooks.Yawl;

/**
 * YAWL Wireless in the factory navigation. While the phone guides on the cluster (CarPlay or
 * Android Auto, switch tbt), the factory navigation's own turn-by-turn gives way there, so the two
 * do not draw over each other; its speed-limit and camera warnings stay (switch tbt.warnings).
 *
 * Whether the phone guides comes from the daemon's sticky STATE broadcast, kept up to date by its
 * receiver: no asking per frame. Fail safe: no daemon, switch off or any error, and every frame
 * goes to the cluster as stock.
 */
public final class NaviHook {
	private static final String SRC = "navi";
	private static final String STATE = "com.yawl.wireless.STATE";
	/** Only root and the system send STATE. */
	private static final String STATE_PERMISSION = "android.permission.CONNECTIVITY_INTERNAL";

	private static volatile boolean guiding;
	private static volatile boolean warnings = true;
	private static boolean listening;

	private NaviHook() {}

	/** A message known by its kind: true drops it. */
	public static boolean dropData(int kind) {
		try {
			return active() && Frames.dropData(kind, warnings);
		} catch (Throwable t) {
			return false;
		}
	}

	/** A message known by its frame: true drops it. */
	public static boolean dropFrame(int id) {
		try {
			return active() && Frames.dropFrame(id, warnings);
		} catch (Throwable t) {
			return false;
		}
	}

	/** A message for newer clusters: true drops it. */
	public static boolean dropInside(int kind) {
		try {
			return active() && Frames.dropInside(kind, warnings);
		} catch (Throwable t) {
			return false;
		}
	}

	private static boolean active() {
		if (!listening) listen();
		return guiding;
	}

	/** Once, at the first cluster message: the sticky STATE comes back at once, then each change. */
	private static synchronized void listen() {
		if (listening) return;
		Context c = NativeCall.getCurrentContext();
		if (c == null) return;
		listening = true;
		Intent now = c.getApplicationContext().registerReceiver(new BroadcastReceiver() {
			@Override
			public void onReceive(Context x, Intent i) {
				state(i);
			}
		}, new IntentFilter(STATE), STATE_PERMISSION, null);
		state(now);
	}

	private static void state(Intent i) {
		if (i == null) return;
		boolean g = Frames.guiding(i.getStringExtra("guidance"));
		warnings = Yawl.on("tbt.warnings", true); // a changed setting is announced here too
		if (g == guiding) return;
		guiding = g;
		Yawl.step(SRC, g ? "the phone guides: the car's turn-by-turn gives way on the cluster"
				+ (warnings ? " (speed limits and cameras stay)" : "") : "the car's turn-by-turn is back on the cluster");
	}
}
