package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The shape of the DEBUG figure: two rounded bust lobes on the front of the torso and two seat lobes on the back,
 * pushed out of the flat box as smooth bumps. The body surface and the garment rest surface are both pushed by this
 * same shape, so cloth always drapes over exactly the bumps that are drawn. Pure Java: static only, no allocation,
 * every input NaN-proofed (anything not finite is treated as 0).
 *
 * <p>The torso is a box 8 px wide by 12 px tall. 'x' is pixels across the face from its centre (-4..+4, +x toward the
 * body frame's +R axis); 'row' is pixels down from the top of the torso (0 at the shoulders, 12 at the hips). Units
 * are pixels unless stated.
 */
public final class FigureShape {

	/** Which torso face a bump is asked about. */
	public enum Face {
		FRONT,
		BACK
	}

	// --- tuning, all in pixels ---

	/**
	 * The bust lobes sit centred at x = +-2, row 4.5, each nominally about 2.4 px across and 2.2 px tall. The
	 * semi-axes below are a little larger (a 2.9 x 2.8 px footprint) so the full-size surface slope stays under the
	 * smoothness bound of 0.2 px per 0.1 px sample this shape has to meet: a 1.75 px peak falling over a 1.1 px
	 * semi-axis would need slopes near 2.4, jumping 0.24 px per sample. Centres, peak height and flat edges are
	 * exactly as specced.
	 */
	private static final float BUST_CX = 2.0f;
	private static final float BUST_ROW = 4.5f;
	private static final float BUST_AX = 1.9f;
	private static final float BUST_AY = 1.8f;
	private static final float BUST_HEIGHT = 1.75f;

	/** The seat lobes sit centred at x = +-2, row 10, about 2.6 px across and 2.4 px tall (semi-axes 1.3 x 1.2). */
	private static final float SEAT_CX = 2.0f;
	private static final float SEAT_ROW = 10.0f;
	private static final float SEAT_AX = 2.0f;
	private static final float SEAT_AY = 1.9f;
	private static final float SEAT_HEIGHT = 1.25f;

	/** Half-width of the torso face and its row span; a lobe is clipped to exactly nothing outside this box. */
	private static final float FACE_HALF_X = 4.0f;
	private static final float ROW_MIN = 0.0f;
	private static final float ROW_MAX = 12.0f;

	/**
	 * The last pixels of each face edge: the bump fades to exactly 0 there through a smoothstep, so the sides of the
	 * torso and the top and bottom edges are never displaced even when physics offsets press a lobe against them.
	 */
	private static final float EDGE_MARGIN = 0.5f;

	/** bustLift and seatLift are clamped to this range (1 = rest), so a flung spring cannot make the figure absurd. */
	private static final float LIFT_MIN = 0.7f;
	private static final float LIFT_MAX = 1.3f;

	/** Physics shifts are clamped to this many pixels, so a wild spring can never carry a lobe off into the void. */
	private static final float OFFSET_LIMIT = 6.0f;

	/**
	 * Width in pixels of the soft-max blend where the two lobes of a pair meet: the larger lobe wins, but the valley
	 * between them is rounded over this span instead of creasing.
	 */
	private static final float VALLEY_BLEND = 0.3f;

	/** Step of the central differences behind slopeX and slopeRow. */
	private static final float SLOPE_H = 0.05f;

	private FigureShape() {
	}

	/**
	 * How far (pixels, always >= 0) the body surface sticks out at that point of the torso face. bust and hips are
	 * sizes 0..1; 0 gives exactly 0 everywhere. The bust lives on {@link Face#FRONT}, the seat on {@link Face#BACK}.
	 * bustDx/bustDy and seatDx/seatDy shift the lobes' centres (px in x and row, +row is down the body); bustLift and
	 * seatLift scale the heights (1 = rest, clamped to 0.7..1.3). Anything non-finite is treated as 0, so the result
	 * is finite and within 0..maxBump(bust, hips) for every input.
	 */
	public static float bump(Face face, float x, float row, float bust, float hips, float bustDx, float bustDy,
			float bustLift, float seatDx, float seatDy, float seatLift) {
		float b = saneSize(bust);
		float h = saneSize(hips);
		if (b == 0f && h == 0f) {
			return 0f; // flat: exactly nothing, on both faces
		}
		float vx = sane(x);
		float vy = sane(row);

		// The face is the box surface: outside it, the bump is exactly flat.
		if (vx < -FACE_HALF_X || vx > FACE_HALF_X || vy < ROW_MIN || vy > ROW_MAX) {
			return 0f;
		}

		float cx, cy, ax, ay, height, dx, dy;
		if (face == Face.FRONT) {
			if (b == 0f) {
				return 0f; // the bust is the only thing on the front
			}
			cx = BUST_CX;
			cy = BUST_ROW;
			ax = BUST_AX;
			ay = BUST_AY;
			height = b * BUST_HEIGHT * saneLift(bustLift);
			dx = saneOffset(bustDx);
			dy = saneOffset(bustDy);
		} else {
			if (h == 0f) {
				return 0f; // the seat is the only thing on the back
			}
			cx = SEAT_CX;
			cy = SEAT_ROW;
			ax = SEAT_AX;
			ay = SEAT_AY;
			height = h * SEAT_HEIGHT * saneLift(seatLift);
			dx = saneOffset(seatDx);
			dy = saneOffset(seatDy);
		}

		// Two lobes, mirrored in x; the larger wins where they meet, softened over VALLEY_BLEND so the valley
		// between them is a smooth dip and not a crease.
		float sx = vx - dx;
		float sy = vy - dy;
		float right = lobe(sx - cx, sy - cy, ax, ay, height);
		float left = lobe(sx + cx, sy - cy, ax, ay, height);
		float v = smoothMax(left, right, VALLEY_BLEND);

		// Fade the last EDGE_MARGIN pixels of every face edge to exactly 0, so the box border is never displaced.
		return v * edgeGate(vx, vy);
	}

	/**
	 * Partial derivative of {@link #bump} in x (px of bump per px across the face), by central difference, so the
	 * caller can tilt normals for lighting. Finite for every input, like bump itself.
	 */
	public static float slopeX(Face face, float x, float row, float bust, float hips, float bustDx, float bustDy,
			float bustLift, float seatDx, float seatDy, float seatLift) {
		float hi = bump(face, x + SLOPE_H, row, bust, hips, bustDx, bustDy, bustLift, seatDx, seatDy, seatLift);
		float lo = bump(face, x - SLOPE_H, row, bust, hips, bustDx, bustDy, bustLift, seatDx, seatDy, seatLift);
		return (hi - lo) / (2f * SLOPE_H);
	}

	/** Partial derivative of {@link #bump} down the row (px per px), by central difference; see {@link #slopeX}. */
	public static float slopeRow(Face face, float x, float row, float bust, float hips, float bustDx, float bustDy,
			float bustLift, float seatDx, float seatDy, float seatLift) {
		float hi = bump(face, x, row + SLOPE_H, bust, hips, bustDx, bustDy, bustLift, seatDx, seatDy, seatLift);
		float lo = bump(face, x, row - SLOPE_H, bust, hips, bustDx, bustDy, bustLift, seatDx, seatDy, seatLift);
		return (hi - lo) / (2f * SLOPE_H);
	}

	/**
	 * The largest value bump can return for these sizes, for bounding cloth: the taller lobe's peak at the largest
	 * lift the physics may reach (LIFT_MAX), because lift is not an argument here. 0 when both sizes are 0.
	 */
	public static float maxBump(float bust, float hips) {
		float peakBust = saneSize(bust) * BUST_HEIGHT;
		float peakSeat = saneSize(hips) * SEAT_HEIGHT;
		return Math.max(peakBust, peakSeat) * LIFT_MAX;
	}

	/**
	 * One lobe: height * (1 - r^2)^1.5 over an ellipse, exactly 0 at and beyond its edge (r >= 1), never a step; rounder than
	 * (1 - r^2)^2, which looked pointed in game.
	 */
	private static float lobe(float px, float py, float ax, float ay, float height) {
		if (height == 0f) {
			return 0f;
		}
		float ux = px / ax;
		float uy = py / ay;
		float r2 = ux * ux + uy * uy; // may overflow to +inf for wild inputs; the check below catches it
		if (!(r2 < 1f)) {
			return 0f;
		}
		float f = 1f - r2;
		return height * f * (float) Math.sqrt(f);
	}

	/**
	 * Smooth maximum of the two lobes: the larger wins, but within VALLEY_BLEND of each other they blend through a
	 * smoothstep, rounding the valley between them. Exactly a or b when one dominates by the blend width. Built from
	 * max/min so swapping the lobes gives the bit-identical result: the mirror images stay exact mirrors.
	 */
	private static float smoothMax(float a, float b, float w) {
		float hi = Math.max(a, b);
		float d = hi - Math.min(a, b);
		float t = 0.5f + d / (2f * w); // >= 0.5 by construction, <= 1 once the larger dominates
		t = t > 1f ? 1f : t;
		t = t * t * (3f - 2f * t);
		return hi - d * (1f - t);
	}

	/** 1 in the middle of the face, fading to exactly 0 at each edge over EDGE_MARGIN, smoothstep-shaped. */
	private static float edgeGate(float x, float row) {
		float gx = edgeFade((FACE_HALF_X - Math.abs(x)) / EDGE_MARGIN);
		float gTop = edgeFade((row - ROW_MIN) / EDGE_MARGIN);
		float gBottom = edgeFade((ROW_MAX - row) / EDGE_MARGIN);
		return gx * gTop * gBottom;
	}

	private static float edgeFade(float t) {
		t = t < 0f ? 0f : (t > 1f ? 1f : t);
		return t * t * (3f - 2f * t);
	}

	/** v or 0 when v is not a number, so bad inputs can never poison the shape. */
	private static float sane(float v) {
		return Float.isFinite(v) ? v : 0f;
	}

	private static float saneSize(float v) {
		float s = sane(v);
		return s < 0f ? 0f : (s > 1f ? 1f : s);
	}

	private static float saneOffset(float v) {
		float s = sane(v);
		return s < -OFFSET_LIMIT ? -OFFSET_LIMIT : (s > OFFSET_LIMIT ? OFFSET_LIMIT : s);
	}

	private static float saneLift(float v) {
		float s = sane(v);
		return s < LIFT_MIN ? LIFT_MIN : (s > LIFT_MAX ? LIFT_MAX : s);
	}
}