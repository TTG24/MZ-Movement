package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * Carries the debug figure's seat down onto the tops of the legs, so the seat flows into the thighs instead of ending
 * in a ledge at the bottom of the torso. Each leg is a box 4 px wide by 4 deep by 12 tall hanging under the torso;
 * this says how far the back of a leg sticks out at (x, row), x pixels across the leg's back face (-2..+2) and row
 * pixels down from the hip (0..12). Only {@link FigureShape#bump}'s public API is used, so this keeps working however
 * the torso's seat is reshaped: at row 0 the bump equals the torso seat at its bottom edge, then tucks back to exactly
 * 0 by row 3.5 through a quintic smoothstep (zero slope at both ends), so the under-curve of the seat reads as the
 * gluteal fold, not a step. Pure Java: static only, no allocation, NaN-proofed (anything not finite is treated as 0).
 *
 * <p>A leg's face x maps to the torso's face x as torsoX = legCentre + side * x, where legCentre is +2 or -2 (which
 * half of the torso the leg is under) and side is +1 or -1 (the leg's x direction relative to the torso's); the caller
 * gives both. Units are pixels unless stated.
 */
public final class FigureLegShape {

	/** The tuck is done here: at and below this row the back of the leg is exactly flat (0). */
	private static final float TUCK_ROW = 3.5f;

	/** Half-width of a leg face; the bump is exactly 0 at and beyond it. */
	private static final float LEG_HALF_X = 2.0f;

	/** The last pixels of each side edge fade to exactly 0 (smoothstep), like the torso's own edge margins. */
	private static final float EDGE_MARGIN = 0.5f;

	private FigureLegShape() {
	}

	/**
	 * How far (pixels, always >= 0) the back of the leg sticks out at (x, row): the torso seat's bump at the bottom
	 * edge of the torso at row 0, easing smoothly to exactly 0 by {@code TUCK_ROW}. Exactly 0 when hips is 0 (or not
	 * positive), at the leg's side edges (x = +-2, and beyond) and below the tuck row, for every input. seatDx, seatDy
	 * and seatLift are the seat's physics offsets and lift, passed straight to {@link FigureShape}; bust is passed
	 * along but the seat is the only thing on the back. Anything non-finite is treated as 0, so the result is finite.
	 */
	public static float bump(float legCentre, float side, float x, float row, float bust, float hips, float seatDx,
			float seatDy, float seatLift) {
		float h = sane(hips);
		if (!(h > 0f)) {
			return 0f; // no seat (0, negative or NaN): exactly nothing to carry down
		}
		float vx = sane(x);
		float vy = sane(row);
		if (vy >= TUCK_ROW) {
			return 0f; // the tuck is finished: the thigh is flat again
		}

		// Fade the last EDGE_MARGIN pixels of the leg's side edges to exactly 0, smoothstep-shaped, so x = +-2 and
		// anything outside the leg face are never displaced.
		float t = (LEG_HALF_X - Math.abs(vx)) / EDGE_MARGIN;
		if (!(t > 0f)) {
			return 0f;
		}
		t = t > 1f ? 1f : t;
		float gate = t * t * (3f - 2f * t);

		// The tuck itself: quintic smoothstep over the rows, 1 at the hip and exactly 0 at TUCK_ROW, with zero slope
		// at both ends, so the fold meets the flat thigh tangentially. Rows above the hip continue the row-0 value.
		float u = vy <= 0f ? 1f : 1f - vy / TUCK_ROW;
		float ease = u * u * u * (u * (u * 6f - 15f) + 10f);

		// The torso's seat at the bottom edge of its back face, at the point this leg hangs under. torsoX can
		// overflow to +-inf for wild inputs; FigureShape sane's that to 0, so the result stays finite.
		float torsoX = sane(legCentre) + sane(side) * vx;
		float top = FigureShape.bump(FigureShape.Face.BACK, torsoX, 12f, bust, h, 0f, 0f, 1f, seatDx, seatDy, seatLift);
		return top * ease * gate;
	}

	/** v or 0 when v is not a number, so bad inputs can never poison the shape. */
	private static float sane(float v) {
		return Float.isFinite(v) ? v : 0f;
	}
}