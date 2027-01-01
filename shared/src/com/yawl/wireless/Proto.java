package com.yawl.wireless;

/** Names both packages, their apps and their hooks agree on. Change them only together. */
public final class Proto {
	private Proto() {}

	/** The daemon's local socket (abstract namespace). One text line per request, lines back. */
	public static final String SOCKET = "yawl";

	/** Sticky, from the daemon: the current link state (extras below). */
	public static final String STATE = "com.yawl.wireless.STATE";
	/** From the daemon to one factory app (sent to its package only): do something. */
	public static final String CMD = "com.yawl.wireless.CMD";
	/** From the daemon to the factory projection app's boot receiver: Android is up, said ahead of its own round. */
	public static final String BOOT = "com.yawl.wireless.BOOT";
	// Hooks and apps talk to the daemon over SOCKET: Android 4.4 delivers no broadcast to a process
	// that is not an app, which the daemon is not.

	public static final String HOME = "/data/nemesis/yawl";
	public static final String WIRELESS_CONF = HOME + "/wireless.conf";
	public static final String EV_CONF = HOME + "/ev.conf";
	public static final String ADDONS = HOME + "/addons";
	public static final String TIMELINE = HOME + "/timeline.log";
	/** How each phone got along with H.265 and the version of Android Auto: written by the daemon (Phones), read by the hooks (H265). */
	public static final String H265_PHONES = HOME + "/h265-phones";

	/** YAWL Wireless's extension points for YAWL EV: see Yawl.ADDON_API in the hooks. */
	public static final int ADDON_API = 1;

	public static final String WIRELESS_ID = "yawl.wireless";
	public static final String EV_ID = "yawl.ev";
	public static final String WIRELESS_APP = "com.yawl.wireless";
	public static final String EV_APP = "com.yawl.ev";
}
