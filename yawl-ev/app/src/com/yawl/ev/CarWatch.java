package com.yawl.ev;

import android.os.Handler;
import android.os.Looper;

import com.hkmc.hev.HEVListener;
import com.hkmc.hev.HEVManager;

/**
 * The factory HEV service's change calls, for the Status page while it is on screen. Its own class, so
 * a unit without the service (where HEVListener does not exist) never loads it.
 */
final class CarWatch extends HEVListener {
	private final HEVManager hev;
	private final int[] flags;
	private final Runnable changed;
	private final Handler main = new Handler(Looper.getMainLooper());
	private boolean queued;

	// One redraw for values that change together: joining sends every value at once
	private final Runnable run = new Runnable() {
		public void run() {
			queued = false;
			changed.run();
		}
	};

	private CarWatch(HEVManager hev, int[] flags, Runnable changed) {
		this.hev = hev;
		this.flags = flags;
		this.changed = changed;
	}

	static CarWatch start(Object hev, int[] flags, Runnable changed) {
		CarWatch w = new CarWatch((HEVManager) hev, flags, changed);
		w.hev.addListener(w);
		return w;
	}

	void stop() {
		main.removeCallbacks(run);
		queued = false;
		hev.removeListener(this);
	}

	// The service's calls arrive on the main thread (HEVManager's handler)
	@Override
	public void onHEVStatusChanged(int flag, int value) {
		if (queued) return;
		for (int f : flags) {
			if (f == flag) {
				queued = true;
				main.post(run);
				return;
			}
		}
	}
}
