package com.yawl.ev.car;

import com.hkmc.cluster.NavigationCluster;
import com.hkmc.cluster.NavigationClusterListener;

/**
 * The cluster's battery packet, which the car sends to the factory navigation and to whoever listens,
 * each time something in it changes. Its own class: a build without it fails here and nowhere else.
 */
final class Nav {
	private static NavigationCluster cluster; // holds the listener

	private Nav() {}

	static void start(final Live live) throws Exception {
		cluster = new NavigationCluster(Car.app());
		cluster.addListener(new NavigationClusterListener() {
			@Override
			public void onHandleBatteryInfoResp(int[] d) {
				try {
					if (d != null && d.length > 4 && d[0] > 0) live.temperatures(d[1], d[4] * 0.5 - 40);
					if (d != null && d.length > 5) live.warming(d[5] == 1);
				} catch (Throwable t) {
					Bus.warn("battery packet", t);
				}
			}
		});
		cluster.requestBatteryInfoReq(); // once, for the first values
	}
}
