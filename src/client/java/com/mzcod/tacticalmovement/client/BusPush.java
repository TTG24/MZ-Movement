package com.mzcod.tacticalmovement.client;

import java.util.List;

// How a player overlapping a bus's solid boxes is put right (BusPlatform.pushOut), worked out in bus space with no
// Minecraft in it, so it can be checked on its own. Boxes are x0 y0 z0 x1 y1 z1.
//
// Up onto the box when it's a step's height (the bus's floor or step came up under them); out sideways the shortest way
// when the bus drove into them. Never out sideways from under a box over their feet (the roof, the ceiling): getting
// taller under it (standing up on a seat, from a crouch or prone) used to shove them sideways the width of the roof,
// through the bus's wall and off it. And never through another of its boxes (a wall): a push that would be is not made.
public final class BusPush {
	private static final double EPS = 1e-7, SLACK = 0.01;

	private BusPush() {
	}

	/** Whether the box overlaps the solid box by more than SLACK on every axis. */
	public static boolean overlaps(double[] box, float[] s) {
		return box[0] < s[3] - SLACK && box[3] > s[0] + SLACK && box[1] < s[4] - SLACK && box[4] > s[1] + SLACK
			&& box[2] < s[5] - SLACK && box[5] > s[2] + SLACK;
	}

	/** Whether a box overlaps any of the solid boxes. */
	public static boolean overlapsAny(List<float[]> solid, double[] box) {
		for (float[] s : solid) {
			if (overlaps(box, s)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The move (x, y, z in bus space) that puts the player's box right, or null for none (not in any box, or no way out
	 * that is safe: they are left where they are).
	 */
	public static double[] resolve(List<float[]> solid, double[] box, double step) {
		for (float[] s : solid) {
			if (!overlaps(box, s)) {
				continue;
			}
			double up = s[4] - box[1];
			if (up > 0 && up <= step + SLACK && clear(solid, s, box, 1, up)) {
				return new double[]{0, up, 0};
			}
			// a box over their feet (a roof, a ceiling, a seat's back above a step): not out from under it sideways
			if (s[1] > box[1] + step) {
				continue;
			}
			// sideways, the shortest way no other box is in the way of
			double[][] ways = {{s[0] - box[3], 0, 0}, {s[3] - box[0], 0, 0}, {0, 0, s[2] - box[5]}, {0, 0, s[5] - box[2]}};
			java.util.Arrays.sort(ways, java.util.Comparator.comparingDouble(w -> Math.abs(w[0]) + Math.abs(w[2])));
			for (double[] w : ways) {
				int a = w[0] != 0 ? 0 : 2;
				if (clear(solid, s, box, a, w[a])) {
					return w;
				}
			}
			return null;
		}
		return null;
	}

	/** Whether the box can move d along axis a without running into a solid box other than `except`. */
	static boolean clear(List<float[]> solid, float[] except, double[] box, int a, double d) {
		if (d == 0) {
			return true;
		}
		int o1 = (a + 1) % 3, o2 = (a + 2) % 3;
		for (float[] s : solid) {
			if (s == except || box[o1] >= s[o1 + 3] - EPS || box[o1 + 3] <= s[o1] + EPS || box[o2] >= s[o2 + 3] - EPS
				|| box[o2 + 3] <= s[o2] + EPS) {
				continue;
			}
			// already in it (another box it overlaps too): that one is put right on a later tick
			if (box[a] < s[a + 3] - EPS && box[a + 3] > s[a] + EPS) {
				continue;
			}
			if (d > 0 && box[a + 3] <= s[a] + EPS && box[a + 3] + d > s[a] + EPS) {
				return false;
			}
			if (d < 0 && box[a] >= s[a + 3] - EPS && box[a] + d < s[a + 3] - EPS) {
				return false;
			}
		}
		return true;
	}

	/** Whether a box standing at `feet` rests on top of a solid box (its top just under the feet). */
	public static boolean standingOn(List<float[]> solid, double[] box) {
		for (float[] s : solid) {
			if (box[0] < s[3] - SLACK && box[3] > s[0] + SLACK && box[2] < s[5] - SLACK && box[5] > s[2] + SLACK
				&& s[4] <= box[1] + 0.02 && s[4] >= box[1] - 0.06) {
				return true;
			}
		}
		return false;
	}
}
