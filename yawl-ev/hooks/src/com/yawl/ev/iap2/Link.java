package com.yawl.ev.iap2;

import com.yawl.ev.car.Bus;

/**
 * Our one native part, inside the factory's iAP2 library: it adds parameters to messages the library sends and
 * keeps the parts of two messages the library cannot read. It runs only as such a message passes. On a library
 * it does not know it changes nothing and says why.
 */
final class Link {
	private static final String FILE = "/system/lib/libyawlev.so";
	/** Messages to the phone: who the car is, its status, the wish for route guidance. */
	static final int IDENTIFY = 0x1d01, STATUS = 0xa101, ROUTE = 0x5200;
	/** Not in a group of the message's but beside them. */
	static final int TOP = -1;

	private static Boolean ready;

	private Link() {}

	/** In place and fit for this library; tried once per process. */
	static synchronized boolean ready() {
		if (ready != null) return ready;
		String why;
		try {
			System.load(FILE);
			why = open();
		} catch (Throwable t) {
			why = t.toString();
		}
		ready = why == null;
		if (why != null) Bus.step("CarPlay: battery and range left out, this unit's library is not one we know (" + why + ")");
		return ready;
	}

	/** null when all is found as expected, else what is not. */
	private static native String open();

	/** For the link just made to a phone; false when it is not as expected. */
	static native boolean attach();

	/** From now on every such message has these parameters (Params) too, in place of its own with the same ids; null for none. */
	static native void add(int message, int group, byte[] parameters);

	/** The phone turned the identification down with ours in it, and got the next one without. */
	static native boolean refused();

	/** The parameters of the phone's last wish for the car's status; null for none since the last call. */
	static native byte[] asked();

	/** The parameters of the last route update that said what the next stop is; null for none since the last call. */
	static native byte[] stop();
}
