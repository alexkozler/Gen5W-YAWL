package com.yawl.hooks.navi;

/**
 * Which of the factory navigation's cluster messages give way while the phone guides. No Android in
 * here, so it runs in the host tests. A message is known by its kind, by its frame on the cluster, or by
 * its kind for newer clusters. Turn-by-turn gives way; speed-limit and camera warnings stay unless the
 * owner turned them off; everything else (map data for the car's driver assistance, EV messages) always
 * passes.
 */
final class Frames {
	/** The turn picture, by its kind and by its frame: arrow and distance, or the compass without a route. */
	static final int TURN = 0, TURN_FRAME = 0x4E;
	private static final int COMPASS = 8;

	private Frames() {}

	/**
	 * The numbers of a turn picture, for keeping: type, side streets, direction (in 7.5 degrees), distance, its scale,
	 * more side streets, bar, tenths of the distance. Null when it is none.
	 */
	static int[] turn(int[] numbers) {
		return numbers == null || numbers.length < 8 ? null : numbers.clone();
	}

	/** The same numbers out of a frame's bytes. */
	static int[] turn(byte[] f) {
		if (f == null || f.length < 8) return null;
		return new int[] {f[0] & 255, (f[2] & 255) << 8 | f[1] & 255, f[3] & 255, (f[5] & 255) << 8 | f[4] & 255,
				f[6] >> 4 & 15, f[6] & 15, f[7] >> 4 & 15, f[7] & 15};
	}

	/** A turn picture for the timeline. */
	static String words(int[] turn) {
		return turn == null ? "it has sent no picture yet"
				: turn[0] == COMPASS ? "its compass, turned by " + turn[2] * 15 / 2 + " degrees" : "its own turn, type " + turn[0];
	}

	/** Messages by their kind. */
	static boolean dropData(int kind, boolean warnings) {
		switch (kind) {
			case TURN:
			case 2: // distance and time to the destination
			case 3: // distances to the next points
			case 100: // road name at the turn
			case 101: // destination name
			case 102: // turn list
			case 6127: // lanes
				return true;
			case 1: // speed limit and cameras
			case 4: // distance to a camera
			case 40: // speed limit sign
			case 41: // border speed limits
				return !warnings;
			default:
				return false;
		}
	}

	/** Messages by their frame on the cluster. */
	static boolean dropFrame(int id, boolean warnings) {
		switch (id) {
			case 0x4C: // distances to the next points
			case 0x4D: // distance and time to the destination
			case TURN_FRAME:
			case 0xF0: // road name at the turn
			case 0xF1: // lanes
			case 0xF2: // turn list
			case 0xF4: // destination name
			case 0xF5:
			case 6127: // lanes
				return true;
			case 39: // speed limit signs
			case 40:
			case 41:
			case 0x4B: // speed limit and cameras
			case 0x4F: // distance to a camera
				return !warnings;
			default:
				return false;
		}
	}

	/** Messages for newer clusters, by their kind; most are not guidance and always pass. */
	static boolean dropInside(int kind, boolean warnings) {
		switch (kind) {
			case 6122: // distance and time to the destination
				return true;
			case 6121: // distance to the next warning
				return !warnings;
			default:
				return false;
		}
	}

	/** The daemon's STATE "guidance" extra: anything but empty, none, 0 or off means the phone guides. */
	static boolean guiding(String guidance) {
		if (guidance == null) return false;
		String g = guidance.trim();
		return g.length() > 0 && !g.equals("none") && !g.equals("0") && !g.equals("off");
	}
}
