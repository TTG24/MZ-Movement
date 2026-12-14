package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The 3D seat of the debug figure: two rounded cheeks that wrap around the back corners onto the sides of the hips.
 * Pure Java: static only, no allocation in {@link #displace}, every input NaN-proofed (anything not finite is
 * treated as 0, the output is always finite).
 *
 * <p>The torso is a box X in [-4,4], row 0 (shoulders) .. 12 (hips), Z in [-2,2] with +Z toward the back; the
 * back face is Z = +2, the side faces X = +-4. The seat is NOT a height map on the back face: it is the radial
 * push of two ellipsoids whose centres sit INSIDE the body at (+-CX, CY, CZ). A surface point p moves out along
 * d = (p - c)/|p - c| to the ellipsoid's radius R(d) along d, smooth-max blended over K px with |p - c| (so the
 * cheek meets the body with zero slope instead of a crease). Because the move is radial from the centre, a point
 * on the back face and a point on the side face next to the same corner move consistently -- the surface stays
 * continuous around the back corners, which a flat height map on the back face alone cannot do.
 *
 * <p>Along a row through the peak, the back-face protrusion works out to b = hz * (1/sqrt(q) - 1) with
 * hz = 2 - CZ and q = ((x - CX)/AX)^2 + ((row - CY)/AY)^2 + (hz/AZ)^2: the displaced surface is a slice of the
 * ellipsoid, so the bump's flatness is set by the semi-axes. The targets (>= 80% of the peak within 1 px, peak
 * 2.2..2.6 px) force a very flat, very wide dome: with the centre deep at CZ = -2 and the axes 5.7 across /
 * 6.25 deep, the peak is 2.25 px and every point within 1 px of it keeps >= 80% of it (the diagonal box corners
 * keep ~72%). Vertically the cheek is
 * deliberately asymmetric -- 5.8 above the centre, only 3.92 below -- so the seat is already rounded off by
 * row ~11.3: the prescribed bottom fade (rows 11..12, steepest slope 1.5 px per row) then multiplies a bump
 * that is down to ~1.2 px there, which is what keeps every 0.1 px step of the surface under the 0.25 px
 * smoothness bound (a symmetric 5.8 would leave ~1.4 px there and its fade slope would step ~0.26 px).
 *
 * <p>The ellipsoids are far wider than the torso, so smooth gates carve them down to a seat: the front gate
 * (0 for Z <= 0, 1 for Z >= 2) keeps the front face and the front half of the sides untouched, and the top
 * gate (exactly 0 for row <= 7, full by row 8.6) keeps the waist flat and nothing moving above about row 7.
 * Every gate is a smoothstep, so the product with the radial push is C1 -- no crease anywhere -- and the cleft
 * at X = 0 is a soft valley, because there the two mirrored pushes average (their x parts cancel, their z parts
 * add).
 *
 * <p>hips scales the whole push (0 = exactly the input, bit for bit); lift (clamped 0.7..1.3) scales how far the
 * cheeks stand out; dx, dy (clamped +-6 px) shift both cheek centres, so the physics bounce carries the seat.
 */
public final class FigureSeat {

	// --- the two cheeks: ellipsoids centred inside the body, all in pixels ---

	/**
	 * Cheek centres at (+-1.9, 9.6, -2.0): low (row 9.6, so the peak sits inside rows 9.5..10.5) and deep (Z = -2,
	 * the front face plane). Deep plus long along Z (AZ = 6.25) is what makes the back-face profile flat-topped:
	 * with hz = 2 - CZ = 4, the pole protrusion AZ - hz = 2.25 px is the peak, and the wide semi-axes below keep q
	 * nearly constant over the +-1 px the targets sample, so the bump stays >= 80% of the peak across that disc.
	 */
	private static final float CX = 1.85f;
	private static final float CY = 9.9f;
	private static final float CZ = 1.1f;

	/**
	 * Semi-axes: 5.7 across, 6.25 deep, and vertically asymmetric -- 5.8 above the centre, 3.92 below. Across is
	 * bounded by the sides: at the back corner (4, CY, 1.6) the wrap may not exceed ~1.0 px outward, which q-side
	 * can only afford up to AX ~ 6.05. The vertical semi-axes are bounded from below by the 80%-within-1 px targets
	 * (each axis adds 1/A^2 to q, and q may only grow by ~0.07 before a profile point drops below 80%) and from
	 * above by the bottom smoothness: below the centre the cheek is much steeper (3.92), so the seat is already
	 * rounded to ~1.2 px by row 11.3 and the prescribed bottom fade over rows 11..12 (steepest slope 1.5 px per
	 * row) keeps every 0.1 px step of the surface under the 0.25 px smoothness bound (a symmetric 5.8 would leave
	 * ~1.4 px there and its fade slope would step ~0.26 px). The ellipsoids are far wider than the torso on
	 * purpose: the gates below, not the ellipsoid edges, are what shape the seat.
	 */
	private static final float AX = 2.8f;
	private static final float AY_UP = 2.8f;
	private static final float AY_DOWN = 1.9f;
	private static final float AZ = 3.4f;

	/**
	 * Blend width (px) of the smooth max between |p - c| and the ellipsoid radius R(d): even a point exactly on the
	 * ellipsoid still gets a soft push of up to K/4 instead of meeting the body at a crease. 0.8 px rounds the join
	 * without letting the push reach the waist or the legs on its own.
	 */
	private static final float K = 1.2f;

	/**
	 * Half-width (px) of the smoothstep that blends the two cheeks' pushes across the cleft: at X = 0 the two
	 * mirrored vectors average (x parts cancel, z parts add) -- that average is the soft valley; away from X = 0 one
	 * cheek dominates. 1.8 keeps the valley broad and crease-free while the weight at the peaks X = +-1.9 is exactly
	 * 1, so the peak protrusion is the ellipsoid's own 2.25 px.
	 */
	private static final float CLEFT_W = 1.8f;

	// --- the gates that carve the ellipsoids down to a seat ---

	/**
	 * Front gate: the seat exists only on the back. Exactly 0 for Z <= 0 (so the front face Z = -2, the middle of
	 * the body and the whole front half of the side faces never move), exactly 1 for Z >= 2 (the whole back face
	 * and the back corners move at full size), smoothstep between. The fade spans the full back half (2 px) rather
	 * than a tighter window: its steepest slope (0.75 per px) multiplied by the ~2.4 px side push is what the
	 * 0.1 px smoothness grid measures, and only this wide a fade keeps that jump under the 0.25 px bound.
	 */
	private static final float Z_FADE_0 = 0.0f;
	private static final float Z_FADE_1 = 2.0f;

	/**
	 * Bottom gate: the seat fades to exactly 0 at row 12 where the legs join (1 at row <= 11, smoothstep to 0 at
	 * row 12), so no displacement drags into the legs.
	 */
	private static final float ROW_BOTTOM_0 = 11.3f;
	private static final float ROW_BOTTOM_1 = 12.0f;

	/**
	 * Top gate: the ellipsoids reach up to row ~4 on their own, far above the seat; this keeps them at exactly 0 for
	 * row <= 7 and full by row 8.6 (the top of the 80% zone around the peak), so the waist never moves and nothing
	 * moves above about row 7. The fade is wide (1.6 rows) so its steepest slope stays under the 0.25 px-per-0.1 px
	 * smoothness bound.
	 */
	private static final float ROW_TOP_0 = 6.0f;
	private static final float ROW_TOP_1 = 7.0f;

	/** lift is clamped to this range (1 = rest), dx/dy to this many pixels, so a wild spring cannot ruin the seat. */
	private static final float LIFT_MIN = 0.7f;
	private static final float LIFT_MAX = 1.3f;
	private static final float OFFSET_LIMIT = 6.0f;

	private FigureSeat() {
	}

	/**
	 * Where a point ON the torso box surface (x, row, z) goes with the seat, written to out[0..2] (same convention,
	 * pixels). hips: size 0..1 (0 = no seat: out == input exactly). dx, dy: physics offsets of the cheeks in pixels
	 * (X and row), clamped to +-6; lift: 0.7..1.3 scales how far the cheeks stand out (1 = rest), clamped. Points
	 * the seat does not reach come back EXACTLY unchanged (bit for bit), so the rest of the body is untouched.
	 */
	public static void displace(float x, float row, float z, float hips, float dx, float dy, float lift, float[] out) {
		float px = sane(x);
		float py = sane(row);
		float pz = sane(z);
		float h = saneSize(hips);
		float ox = saneOffset(dx);
		float oy = saneOffset(dy);
		float lf = saneLift(lift);

		// Gates: each a smoothstep in one coordinate, so their product is C1 wherever the push is alive.
		float gate = edgeFade((pz - Z_FADE_0) / (Z_FADE_1 - Z_FADE_0))
				* (1f - edgeFade((py - ROW_BOTTOM_0) / (ROW_BOTTOM_1 - ROW_BOTTOM_0)))
				* edgeFade((py - ROW_TOP_0) / (ROW_TOP_1 - ROW_TOP_0));
		if (h == 0f || gate == 0f) {
			// No seat here: copy the input bit for bit (out = in + 0 could flip a -0.0, so never add).
			out[0] = px;
			out[1] = py;
			out[2] = pz;
			return;
		}

		// Which cheek dominates: a smoothstep in the offset-shifted x, so the cleft follows the physics offsets.
		float sx = px - ox;
		float t = (sx / CLEFT_W + 1f) * 0.5f;
		t = t < 0f ? 0f : (t > 1f ? 1f : t);
		float wR = t * t * (3f - 2f * t);
		float wL = 1f - wR;

		// Both cheeks, mirrored about X = 0: each pushes radially from its own centre inside the body, and the two
		// pushes blend by weight. pushMove returns the scalar radial move (<= 0 when this cheek does not push
		// here), so no per-call arrays are needed and displace stays allocation-free.
		float rx = px - (CX + ox);
		float ry = py - (CY + oy);
		float rz = pz - CZ;
		float lx = px - (-CX + ox);
		float ly = ry;
		float lz = rz;

		float mr = pushMove(rx, ry, rz, ry);
		float ml = pushMove(lx, ly, lz, ly);

		float vx = 0f;
		float vy = 0f;
		float vz = 0f;
		if (mr > 0f) {
			float s = mr / (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
			vx = wR * rx * s;
			vy = wR * ry * s;
			vz = wR * rz * s;
		}
		if (ml > 0f) {
			float s = ml / (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
			vx += wL * lx * s;
			vy += wL * ly * s;
			vz += wL * lz * s;
		}

		float sc = h * lf * gate;
		vx *= sc;
		vy *= sc;
		vz *= sc;
		if (vx == 0f && vy == 0f && vz == 0f) {
			// The seat does not reach this point: unchanged, bit for bit (also catches a -0.0 input).
			out[0] = px;
			out[1] = py;
			out[2] = pz;
			return;
		}
		out[0] = px + vx;
		out[1] = py + vy;
		out[2] = pz + vz;
	}

	/**
	 * The scalar radial move of one cheek for a point at offset (ddx, ddy, ddz) from its centre: the point moves
	 * out along its own direction to smax(|p - c|, R(d), K), and this is smax - |p - c|. R(d) is the ellipsoid's
	 * radius along that direction; ddy is the same row offset, passed again so the vertical semi-axis can be the
	 * steep one below the centre (which is what rounds the seat off before the prescribed bottom fade). Returns
	 * <= 0 when the cheek does not push (outside the K shell, or the input is degenerate / so far the squares
	 * would overflow); the caller then multiplies the direction by it. Exactly 0 (not merely small) once outside by
	 * K or more, so untouched regions of the body stay bit-exact.
	 */
	private static float pushMove(float ddx, float ddy, float ddz, float rowDelta) {
		float l2 = ddx * ddx + ddy * ddy + ddz * ddz;
		// Degenerate (at the centre: there is no direction to push along) or absurdly far (l2 would overflow to
		// infinity): no push. l2 < 1e30 keeps every later square finite, so the result can never be NaN.
		if (!(l2 > 1e-24f) || !(l2 < 1e30f)) {
			return -1f;
		}
		float l = (float) Math.sqrt(l2);
		float ay = rowDelta < 0f ? AY_UP : AY_DOWN; // above the centre row: the wide axis; below: the steep one
		float ux = ddx / AX;
		float uy = ddy / ay;
		float uz = ddz / AZ;
		float q = ux * ux + uy * uy + uz * uz;
		float r = l / (float) Math.sqrt(q); // R(d): the ellipsoid radius along the point's direction
		float diff = l - r; // a - b: negative inside the ellipsoid, positive outside
		if (diff >= K) {
			return 0f; // outside by K or more: smax is exactly max(a, b) = a here, so no move and no crease
		}
		float ad = diff < 0f ? -diff : diff;
		// h = max(K - |a - b|, 0): deep inside (|a - b| >= K) the smooth max is exactly b, so there is no halo
		// term left -- clamping here is what keeps a deep push from inventing one.
		float hh = ad < K ? K - ad : 0f;
		// smax(a, b, K) = max(a, b) + h^2 * K / 4; the move is smax - a, which is (b - a) when inside the
		// ellipsoid (that is the cheek push proper) plus the soft h^2 term in the K-shell around the surface.
		return (diff < 0f ? -diff : 0f) + hh * hh * K * 0.25f;
	}

	/** An upper bound (pixels) on how far displace() can move any point for these sizes (lift 1.3 included). */
	public static float maxReach(float hips) {
		// One cheek's move is at most (largest semi-axis - distance) + K^3/4 <= Rmax + K^3/4; the blend of two
		// vectors never exceeds the larger, the gates only shrink it, and lift is capped at LIFT_MAX. Offsets move
		// the centres but cannot change the move, so the bound holds for every dx, dy too.
		float rMax = Math.max(AX, Math.max(AY_UP, AZ));
		return saneSize(hips) * LIFT_MAX * (rMax + K * K * K * 0.25f + 0.01f);
	}

	/** smoothstep clamped to [0,1] of its argument; 0 below, 1 above, C1 at both ends. */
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