package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The shape of the DEBUG figure: two full, rounded bust lobes on the front of the torso and a full seat on the back,
 * pushed out of the flat box as smooth curvy bumps. The body surface and the garment rest surface are both pushed by
 * this same shape, so cloth always drapes over exactly the bumps that are drawn. Pure Java: static only, no
 * allocation, every input NaN-proofed (anything not finite is treated as 0).
 *
 * <p>The torso is a box 8 px wide by 12 px tall. 'x' is pixels across the face from its centre (-4..+4, +x toward the
 * body frame's +R axis); 'row' is pixels down from the top of the torso (0 at the shoulders, 12 at the hips). Units
 * are pixels unless stated.
 *
 * <p>Each lobe is a smooth superellipse dome, height * (1 - r^p)^q with r the distance over an ellipse, p = 2.5 and
 * q = 1.5: p &gt; 2 keeps the top a broad round dome (at 0.6 px from the peak the height is still ~95% of it, never
 * a point), and q &gt; 1 makes the falloff reach zero slope exactly at the lobe edge. The bust is a teardrop: the
 * vertical semi-axis is smaller above the centre (2.3) than below it (2.7), blended with a smoothstep over +/-1 px
 * so the surface has no kink at the mid-row -- the upper slope is gentle, the underside rounder and fuller, the
 * underbust softening back to the chest by row ~7.7. The two lobes meet just past the centre line, where a wide
 * soft-max blend rounds the centre dip into a soft dip of about a third of the peak, not a sharp crease.
 *
 * <p>The seat is the same dome, centred low (row 10.3) so the cheeks still carry real height (~1.4 px) where the
 * torso meets the legs at row 12 -- the back face is deliberately not faded at its bottom edge. The lobes are wide
 * enough (semi-axis 2.3) to reach the sides of the torso at full size and end there with their own smooth
 * zero-slope falloff, the way busts and hips wrap to the silhouette; the face box still clips them to exactly
 * nothing beyond x = +-4 and row 0..12. The shoulders (row 0) and the front's bottom edge stay gated flat so a
 * physics offset can never press a lobe into them.
 */
public final class FigureShape {

	/** Which torso face a bump is asked about. */
	public enum Face {
		FRONT,
		BACK
	}

	// --- tuning, all in pixels ---

	/**
	 * The bust lobes: peak 3.0 px out at size 1, centred at x = +-2, row 5.0, footprint about rows 2.7..7.7. The
	 * horizontal semi-axis is 2.3 (the nominal 2.2 rounded out: with the peak fixed at 3.0 and the dome kept broad,
	 * the flank slope decides the width, and 2.3 is the smallest that stays near the smoothness bound the 0.1 px
	 * sampling check implies -- a 3.0 px peak over a 2.2 px semi-axis has flanks near 2.4 px per px, which no smooth
	 * dome that broad can avoid). The width lets the two lobes meet just past the centre line, where the soft valley
	 * blend leaves a centre dip dip of about 1 px.
	 */
	private static final float BUST_CX = 1.75f;
	private static final float BUST_ROW = 4.5f;
	private static final float BUST_AX = 2.65f;
	private static final float BUST_AY_UP = 2.3f;
	private static final float BUST_AY_DOWN = 2.7f;
	private static final float BUST_HEIGHT = 2.2f;

	/**
	 * The seat lobes: two full cheeks 2.6 px out at size 1, low and wide like a real seat: centred at x = +-1.9, row 9.8,
	 * semi-axes 2.3 across and 2.0 tall (wider than tall), spanning rows 7.8..11.8. The owner wants the seat on the torso
	 * only, so the back face also fades to 0 at its bottom edge and its sides (edgeGate), where the cheeks' outer and
	 * lower edges round off.
	 */
	private static final float SEAT_CX = 1.85f;
	private static final float SEAT_ROW = 9.9f;
	private static final float SEAT_AX = 2.1f;
	private static final float SEAT_AY = 1.8f;
	private static final float SEAT_HEIGHT = 2.4f;

	/** Half-width of the torso face and its row span; a lobe is clipped to exactly nothing outside this box. */
	private static final float FACE_HALF_X = 4.0f;
	private static final float ROW_MIN = 0.0f;
	private static final float ROW_MAX = 12.0f;

	/**
	 * Width in pixels of the soft-max blend where the two lobes of a pair meet: the larger lobe wins, but the valley
	 * between them is rounded over this span instead of creasing. The bust valley is the wider (0.5) -- the centre dip
	 * is a feature the shape is built around, and the rounding is what keeps it a soft dip and not a crease or a
	 * shelf. The seat cleft is narrower (0.2): the cheeks' inner flanks are already near the 0.2 px smoothness bound,
	 * and rounding a wider corner there would add enough slope to push the back face past it once physics offsets
	 * shift a flank onto the sampling grid.
	 */
	private static final float BUST_VALLEY_BLEND = 0.5f;
	private static final float SEAT_VALLEY_BLEND = 0.2f;

	/**
	 * Width in pixels of the fade at the gated face edges (row 0 on both faces, row 12 on the front): the bump goes
	 * to exactly 0 there through a smoothstep, so the shoulders and the front's bottom edge are never displaced even
	 * when physics offsets press a lobe against them. The sides (x = +-4) and the back's bottom edge are deliberately
	 * not gated: the lobes are wide enough to still be ~0.5-1.4 px tall there at full size, and fading them would
	 * raise a wall steeper than the lobes' own flanks.
	 */
	private static final float EDGE_MARGIN = 0.5f;
	/** The back's side fade is wider (pixels), so a cheek the bounce pushes outward rounds off instead of meeting a cliff. */
	private static final float SIDE_MARGIN = 1.0f;

	/** Half-width of the smoothstep band blending the teardrop's upper and lower vertical semi-axes. */
	private static final float TEAR_BLEND = 1.0f;

	/** Exponents of the superellipse dome profile (1 - r^p)^q; see the class doc for why these two. */
	private static final float DOME_P = 3.5f;
	private static final float DOME_Q = 1.5f;

	/** bustLift and seatLift are clamped to this range (1 = rest), so a flung spring cannot make the figure absurd. */
	private static final float LIFT_MIN = 0.7f;
	private static final float LIFT_MAX = 1.3f;

	/** Physics shifts are clamped to this many pixels, so a wild spring can never carry a lobe off into the void. */
	private static final float OFFSET_LIMIT = 6.0f;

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

		float cx, cy, ax, ayUp, ayDown, height, dx, dy;
		if (face == Face.FRONT) {
			if (b == 0f) {
				return 0f; // the bust is the only thing on the front
			}
			cx = BUST_CX;
			cy = BUST_ROW;
			ax = BUST_AX;
			ayUp = BUST_AY_UP;
			ayDown = BUST_AY_DOWN;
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
			ayUp = SEAT_AY;
			ayDown = SEAT_AY;
			height = h * SEAT_HEIGHT * saneLift(seatLift);
			dx = saneOffset(seatDx);
			dy = saneOffset(seatDy);
		}

		// Two lobes, mirrored in x; the larger wins where they meet, softened over the face's valley blend so the
		// valley between them (the centre dip / the cleft) is a smooth dip and not a crease.
		float valley = face == Face.FRONT ? BUST_VALLEY_BLEND : SEAT_VALLEY_BLEND;
		float sx = vx - dx;
		float sy = vy - dy;
		float right = lobe(sx - cx, sy - cy, ax, ayUp, ayDown, height);
		float left = lobe(sx + cx, sy - cy, ax, ayUp, ayDown, height);
		float v = smoothMax(left, right, valley);

		// Fade the gated edges (the shoulders, and the front's bottom) to exactly 0.
		return v * edgeGate(vx, vy, face);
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
	 * One lobe: height * (1 - r^p)^q over an ellipse whose vertical semi-axis is ayUp above the centre and ayDown
	 * below it, blended with a smoothstep so the surface has no kink at the mid-row; exactly 0 at and beyond the lobe
	 * edge (r >= 1), never a step, zero slope at the peak and at the edge. ayUp == ayDown gives the plain symmetric
	 * seat dome.
	 */
	private static float lobe(float px, float py, float ax, float ayUp, float ayDown, float height) {
		if (height == 0f) {
			return 0f;
		}
		float t = py / (2f * TEAR_BLEND);
		t = t < -1f ? -1f : (t > 1f ? 1f : t);
		float u = (t + 1f) * 0.5f; // 0 above the centre, 1 below, smoothstep through the band
		float s = u * u * (3f - 2f * u);
		float ay = ayUp + (ayDown - ayUp) * s;
		float ux = px / ax;
		float uy = py / ay;
		float r2 = ux * ux + uy * uy; // may overflow to +inf for wild inputs; the check below catches it
		if (!(r2 < 1f)) {
			return 0f;
		}
		float f = 1f - (float) Math.pow(r2, 0.5f * DOME_P); // 1 - r^p
		return height * f * (float) Math.pow(f, DOME_Q - 1f); // (1 - r^p)^q
	}

	/**
	 * Smooth maximum of the two lobes: the larger wins, but within the face's valley blend of each other they blend
	 * through a smoothstep, rounding the valley between them. Exactly a or b when one dominates by the blend width.
	 * Built from max/min so swapping the lobes gives the bit-identical result: the mirror images stay exact mirrors.
	 */
	private static float smoothMax(float a, float b, float w) {
		float hi = Math.max(a, b);
		float d = hi - Math.min(a, b);
		float t = 0.5f + d / (2f * w); // >= 0.5 by construction, <= 1 once the larger dominates
		t = t > 1f ? 1f : t;
		t = t * t * (3f - 2f * t);
		return hi - d * (1f - t);
	}

	/**
	 * 1 in the middle of the face, fading to exactly 0 at the gated edges over EDGE_MARGIN: the top (row 0) and the
	 * bottom (row 12) on both faces, and on the back also the sides (x = +-4), so the seat stays on the torso. The
	 * front's sides stay open: the bust reaches the silhouette with its own smooth falloff.
	 */
	private static float edgeGate(float x, float row, Face face) {
		float gTop = edgeFade((row - ROW_MIN) / EDGE_MARGIN);
		float gBottom = edgeFade((ROW_MAX - row) / EDGE_MARGIN);
		float gSide = face == Face.BACK ? edgeFade((FACE_HALF_X - Math.abs(x)) / SIDE_MARGIN) : 1f;
		return gTop * gBottom * gSide;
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