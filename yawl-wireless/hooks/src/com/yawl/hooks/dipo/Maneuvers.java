package com.yawl.hooks.dipo;

import com.yawl.hooks.Turns;

/** Apple's maneuver types and display units as the cluster's arrows and scales. No Android: host tests. */
final class Maneuvers {
	/** Apple's driving side: 0 drives on the right, 1 on the left. */
	static final int LEFT_HAND_TRAFFIC = 1;
	/** Apple's junction type: 0 intersection, 1 roundabout. */
	static final int ROUNDABOUT = 1;

	private Maneuvers() {}

	/**
	 * The arrow for one maneuver. type is Apple's maneuver type (0..53), side the driving side,
	 * junction the junction type, angle the exit angle in degrees (negative is left) when hasAngle.
	 */
	static int icon(int type, int side, int junction, int angle, boolean hasAngle) {
		boolean leftHand = side == LEFT_HAND_TRAFFIC;
		if (junction == ROUNDABOUT && hasAngle && (type == 1 || type == 2 || type == 6 || type == 7
				|| type == 19 || (type >= 28 && type <= 46))) {
			return Turns.roundabout(leftHand, angle);
		}
		switch (type) {
			case 0: // no turn
			case 3: // straight ahead
			case 5: // follow the road
			case 11: // start of the route
				return Turns.STRAIGHT;
			case 1:
			case 20: // left at the end of the road
				return hasAngle ? Turns.turn(-Math.abs(angle)) : Turns.LEFT;
			case 2:
			case 21:
				return hasAngle ? Turns.turn(Math.abs(angle)) : Turns.RIGHT;
			case 4:
			case 18: // start with a U-turn
			case 26: // U-turn when possible
				return leftHand ? Turns.U_TURN_RIGHT : Turns.U_TURN_LEFT;
			case 6: // into a roundabout, exit not known yet
			case 7:
				return Turns.roundabout(leftHand, 0);
			case 8: // off-ramp without a side: exits are on the driving side
				return leftHand ? Turns.OFF_RAMP_LEFT : Turns.OFF_RAMP_RIGHT;
			case 9:
				return Turns.ON_RAMP;
			case 10: // end of navigation
			case 12:
			case 27: // end of directions
				return Turns.ARRIVE;
			case 13:
				return Turns.SLIGHT_LEFT;
			case 14:
				return Turns.SLIGHT_RIGHT;
			case 15:
			case 16:
			case 17:
				return Turns.FERRY;
			case 19: // U-turn at a roundabout
				return Turns.roundabout(leftHand, 180);
			case 22:
				return Turns.OFF_RAMP_LEFT;
			case 23:
				return Turns.OFF_RAMP_RIGHT;
			case 24:
				return Turns.ARRIVE_LEFT;
			case 25:
				return Turns.ARRIVE_RIGHT;
			case 47:
				return Turns.SHARP_LEFT;
			case 48:
				return Turns.SHARP_RIGHT;
			case 49:
				return Turns.SLIGHT_LEFT;
			case 50:
				return Turns.SLIGHT_RIGHT;
			case 51: // change highway, no side given
				return Turns.MERGE;
			case 52:
				return Turns.SLIGHT_LEFT;
			case 53:
				return Turns.SLIGHT_RIGHT;
			default:
				// a roundabout exit by number with no angle, or a type newer than this table
				if (type >= 28 && type <= 46) return Turns.roundabout(leftHand, 0);
				return Turns.STRAIGHT;
		}
	}

	/**
	 * What to show beside the arrow: the road after the maneuver, but for a merge or a change of motorway Apple's
	 * own words ("Merge onto ..."), as the road's name alone does not say what to do there. An exit has its number too.
	 */
	static String label(int type, String words, String road) {
		if (type == 8 || type == 22 || type == 23) return Turns.exit(words, road);
		boolean merge = type == 9 || type >= 51 && type <= 53;
		return merge && words != null && words.length() > 0 ? words : road;
	}

	/** The cluster scale for Apple's display units (0 km, 1 mi, 2 m, 3 yd, 4 ft). */
	static int scale(int appleUnits) {
		switch (appleUnits) {
			case 0:
				return Turns.KILOMETERS;
			case 1:
				return Turns.MILES;
			case 2:
				return Turns.METERS;
			case 3:
				return Turns.YARDS;
			case 4:
				return Turns.FEET;
			default:
				return Turns.NO_SCALE;
		}
	}
}
