package com.yawl.hooks.navi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import com.mnsoft.navi.NativeCall;
import com.yawl.hooks.Yawl;

import java.util.Arrays;

/**
 * YAWL Wireless in the factory navigation. While the phone guides on the cluster (CarPlay or
 * Android Auto, switch tbt), the factory navigation's own turn-by-turn gives way there, so the two
 * do not draw over each other; its speed-limit and camera warnings stay (switch tbt.warnings).
 * When the phone's route is over, the factory navigation's own picture goes out again.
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
	/** How many of the phone's routes are over, by the daemon's count. */
	private static int over;
	/** The navigation's last turn picture, shown or dropped: its compass, or the next turn of its own route. */
	private static volatile int[] turn;

	private NaviHook() {}

	/** A message known by its kind, with its numbers: true drops it. */
	public static boolean dropData(int kind, int[] numbers) {
		try {
			if (kind == Frames.TURN) keep(Frames.turn(numbers));
			return active() && Frames.dropData(kind, warnings);
		} catch (Throwable t) {
			return false;
		}
	}

	/** A message known by its frame, with its bytes: true drops it. */
	public static boolean dropFrame(int id, byte[] bytes) {
		try {
			if (id == Frames.TURN_FRAME) keep(Frames.turn(bytes));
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

	private static void keep(int[] picture) {
		if (picture != null) turn = picture;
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
		int o = i.getIntExtra("routes-over", 0);
		warnings = Yawl.on("tbt.warnings", true); // a changed setting is announced here too
		boolean began = g && !guiding, ended = !g && (guiding || o != over);
		guiding = g;
		over = o;
		if (began) {
			Yawl.step(SRC, "the phone guides: the car's turn-by-turn gives way on the cluster"
					+ (warnings ? " (speed limits and cameras stay)" : ""));
		}
		if (ended) again();
	}

	/**
	 * The navigation sends its turn picture only when that changes, and what it sent meanwhile was dropped, so its last
	 * one goes out again: after each of the phone's routes, as the phone's app takes its arrow away with an empty one, and
	 * at the end of a session only after the daemon has given the cluster back. Once more when the engine sent another in
	 * this very moment: that one may have gone out first.
	 */
	private static void again() {
		Yawl.step(SRC, "the car's turn-by-turn is back on the cluster: " + Frames.words(turn));
		try {
			for (int[] t = null; !Arrays.equals(t, turn);) {
				t = turn;
				NativeCall.sendClusterData(Frames.TURN, t, null, null, null);
			}
		} catch (Throwable t) {
			Yawl.warn(SRC, "the car's own turn picture", t);
		}
	}
}
