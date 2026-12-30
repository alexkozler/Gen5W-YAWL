package com.yawl.hooks.dipo;

import com.yawl.hooks.Yawl;

/**
 * CarPlay's sound. It goes the factory's own way, straight to the sound chip; our native part (loaded by Format) adds what that way lacks
 * over Wi-Fi: formats the iPhone sends there, without which there is no sound at all, and a shorter wait before music.
 */
final class Sound {
	private static final String SRC = "dipo";

	private Sound() {}

	/** Our native part is in this process. Once, before the first iPhone connects. */
	static void start() {
		String why = formats();
		if (why != null) Yawl.step(SRC, "CarPlay over Wi-Fi has NO SOUND: the iPhone is told the factory's formats only (" + why + ")");
		why = sooner();
		if (why != null) Yawl.step(SRC, "CarPlay's music waits as long as the iPhone asks for (" + why + ")");
	}

	/** On Wi-Fi the iPhone is told formats it sends there: null, else why not. */
	private static native String formats();

	/** Music waits shorter in the car: null, else why not. */
	private static native String sooner();
}
