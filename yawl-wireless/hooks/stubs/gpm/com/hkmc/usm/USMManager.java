package com.hkmc.usm;

import android.content.Context;

/** Compile-only: the car's user settings (automotive library). */
public class USMManager {
	public USMManager(Context context) {
	}

	/** 0 km, 1 miles, -1 unknown. */
	public int getDistanceSpeedUnit() {
		return -1;
	}
}
