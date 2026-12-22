package com.hkmc.hev;

import android.content.Context;

/** Compile-only stand-in for the factory HEV service client. */
public class HEVManager {
	public HEVManager(Context context) {}

	public void addListener(HEVListener listener) {}

	public void removeListener(HEVListener listener) {}

	public int getHEVStatus(int flag) {
		return -1;
	}

	public void setBattCondEvStation(int flag, int type) {}

	public void setBattCondRouteDis(int routeDistance) {}

	public void setBattCondRemainTime(int remainMinute) {}
}
