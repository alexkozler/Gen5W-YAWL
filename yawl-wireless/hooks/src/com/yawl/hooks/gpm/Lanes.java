package com.yawl.hooks.gpm;

import com.yawl.hooks.Turns;

/**
 * The lanes Android Auto draws for a step, and what they say about it. Maps names a step after the road, not after what
 * it looks like: "keep right" is an exit where one lane of five leaves, an "exit" is a fork where the road splits in
 * half, and a left turn from a street onto a motorway is a "ramp" or a "fork". The lanes tell them apart. Without lanes,
 * or with ones that say nothing clear, Maps' own word counts.
 */
final class Lanes {
	/** The shapes of an arrow in a lane, a bit each: 1 straight on, then left and right in turn, slight to U-turn. */
	private static final int AHEAD = 1 << 1, SHARP = 3 << 6, TURN = 3 << 4 | SHARP, BACK = 3 << 8;
	private static final int LEFT = 1 << 2 | 1 << 4 | 1 << 6 | 1 << 8, RIGHT = LEFT << 1;
	private static final String[] WORDS = {"?", "ahead", "slight left", "slight right", "left", "right", "sharp left", "sharp right", "back left", "back right"};
	/** A road with fewer lanes than this is a street as often as a motorway: a "keep" there stays one. */
	private static final int MOTORWAY = 4;

	/** Lane by lane from the left: the arrows to follow, and the others. */
	private int[] take = new int[8], other = new int[8];
	private int count;
	/** An arrow newer than this table is among them. */
	private boolean unknown;

	void lane() {
		if (count == take.length) {
			take = java.util.Arrays.copyOf(take, count * 2);
			other = java.util.Arrays.copyOf(other, count * 2);
		}
		count++;
	}

	/** One more arrow in the last lane. */
	void arrow(int shape, boolean follow) {
		if (shape < 1 || shape >= WORDS.length) unknown = true;
		else (follow ? take : other)[count - 1] |= 1 << shape;
	}

	/** The arrow for a step of this type (see Route), given the one Maps' own word would get. */
	int icon(int type, int maps) {
		int taken = 0, others = 0;
		for (int i = 0; i < count; i++) {
			taken |= take[i];
			others |= other[i];
		}
		boolean left = (taken & LEFT) != 0, right = (taken & RIGHT) != 0;
		if (unknown || taken == 0 || left && right) return maps;
		boolean keep = type == 3 || type == 4, ramp = type >= 13 && type <= 18, exit = type >= 21 && type <= 24, fork = type == 25 || type == 26;
		if ((ramp || fork) && (taken & (AHEAD | BACK)) == 0 && (taken & TURN) != 0) {
			if ((taken & ~SHARP) == 0) return left ? Turns.SHARP_LEFT : Turns.SHARP_RIGHT;
			return left ? Turns.LEFT : Turns.RIGHT;
		}
		if (keep ? count < MOTORWAY || ((taken | others) & (TURN | BACK)) != 0 : !fork && (!exit || (taken & (TURN | BACK)) != 0)) return maps;
		if (!left && !right) { // the road goes on: past an exit, if all the other lanes leave to one side
			if (!keep || (others & AHEAD) != 0 || (others & LEFT) != 0 == ((others & RIGHT) != 0)) return maps;
			return (others & LEFT) != 0 ? Turns.PAST_LEFT : Turns.PAST_RIGHT;
		}
		int away = AHEAD | (left ? RIGHT : LEFT), on = 0, off = 0;
		for (int i = 0; i < count; i++) {
			if ((other[i] & away) != 0) on++; // one that can do both goes on as well
			else if ((take[i] | other[i]) != 0) off++;
		}
		if (on == 0) return maps;
		if (on > off || exit && on == 1 && off == 1) return left ? Turns.OFF_RAMP_LEFT : Turns.OFF_RAMP_RIGHT;
		return left ? Turns.FORK_LEFT : Turns.FORK_RIGHT;
	}

	/** For the timeline, the arrows to follow in brackets: "ahead | ahead, [slight right] | [slight right]"; null without lanes. */
	@Override
	public String toString() {
		if (count == 0) return null;
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < count; i++) {
			String between = i == 0 ? "" : " | ";
			for (int shape = 1; shape < WORDS.length; shape++) {
				boolean follow = (take[i] >> shape & 1) != 0;
				if (!follow && (other[i] >> shape & 1) == 0) continue;
				s.append(between).append(follow ? "[" : "").append(WORDS[shape]).append(follow ? "]" : "");
				between = ", ";
			}
			if (take[i] == 0 && other[i] == 0) s.append(between).append(WORDS[0]);
		}
		return s.toString();
	}
}
