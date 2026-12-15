package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * Places a leg's mesh at the hip the way skinned characters are rigged: each point is a blend of where the pelvis carries it
 * (the torso continued straight down below its bottom) and where the leg carries it (the leg's own posed sections), weighted
 * by how far down the leg it is and how far toward the back. The front of the hip goes over to the leg within a few pixels;
 * the seat stays with the pelvis much longer, so whatever the leg does (a stride, a sprint, a deep crouch) the seat keeps its
 * round shape on the hips and the back of the thigh slides in under it (a crease when the leg swings back, a gentle stretch
 * when it swings forward) instead of the whole hip being bent round one tight curve, which dragged the seat out long with
 * the leg forward, flattened it with the leg back, and tore in a deep crouch.
 *
 * The blend turns each point PART of the way round the hip (the socket) by its weight, the share of the rotation from the
 * pelvis's frame to the leg's top frame (a quaternion slerp), and adds the same share of what the leg does beyond that turn
 * (its knee, its pivot sitting a little off the socket). Points sweep round the joint on arcs, so the surface never collapses
 * through it (straight position blending did, past about 90 degrees: a deep crouch folded the back of the thigh over itself).
 * That is the outside of the bend (the side the leg swings away from). On the inside a turned point sweeps out of the body and
 * shows folded, while a straight blend tucks it into the body where it is hidden: so the inside blends straight, the outside
 * turns, eased across the leg's depth (bendSide).
 *
 * At row 0 the weight is 0 everywhere, so the leg's top ring is exactly where the torso's bottom ring is (they are the same
 * points of the pelvis frame), whatever the pose. Normals are turned the same way. Pure Java; no allocation in map().
 */
public final class LimbBlend {
	/** The rows (pixels down the leg) over which a point goes from the pelvis to the leg: at the front, and at the back (the
	 * seat). In between (the sides) they ease across by depth. */
	public static final float FRONT_START = 0F, FRONT_END = 1F, BACK_START = 1F, BACK_END = 3F;

	/** Past this much forward bend at the hips (both legs on average, degrees), the pelvis turns under with the thighs, by
	 * this share of the excess, up to TILT_MAX degrees (a squat rounds the lower back: the hip itself never bends 140 degrees,
	 * and no blend of the hip's surface survives that). */
	public static final float TILT_FROM = 70, TILT_SHARE = 0.5F, TILT_MAX = 40;

	/**
	 * How far (radians) the pelvis turns about its right axis toward the thighs for this pose: from the pelvis's up and front
	 * and both thighs' directions (hip to knee; any length). Walking (one leg forward, one back) averages out to nothing.
	 * Rotate the pelvis's up and front by it: up' = up cos t - front sin t, front' = front cos t + up sin t.
	 */
	public static float pelvisTilt(float ux, float uy, float uz, float fx, float fy, float fz, float[] thighR, float[] thighL) {
		float a = flexion(ux, uy, uz, fx, fy, fz, thighR), b = flexion(ux, uy, uz, fx, fy, fz, thighL);
		if (!Float.isFinite(a) || !Float.isFinite(b)) {
			return 0;
		}
		float mean = (a + b) * 0.5F;
		float t = Math.min(TILT_MAX, TILT_SHARE * Math.max(0, mean - TILT_FROM));
		return (float) Math.toRadians(t);
	}

	/** A thigh's forward bend from the pelvis's down (degrees, + forward), in the pelvis's up / front plane. */
	private static float flexion(float ux, float uy, float uz, float fx, float fy, float fz, float[] d) {
		if (d == null || d.length < 3) {
			return 0;
		}
		float down = -(d[0] * ux + d[1] * uy + d[2] * uz), fwd = d[0] * fx + d[1] * fy + d[2] * fz;
		if (down * down + fwd * fwd < 1e-12F) {
			return 0;
		}
		return (float) Math.toDegrees(Math.atan2(fwd, down));
	}

	/** The arm's: its top stays flat on the shoulder and it turns about the point 2 pixels below its top (the model's
	 * shoulder pivot), over 4 rows front and back alike. */
	public static final float ARM_START = 0, ARM_END = 4, ARM_PIVOT = 2;

	// this blend's zones and the depth (pixels below the top) of the point the limb turns about: the leg's by default
	private float frontStart = FRONT_START, frontEnd = FRONT_END, backStart = BACK_START, backEnd = BACK_END, pivotRow;

	/** Sets this blend's zones and pivot depth (call once: an arm's blend uses ARM_START, ARM_END, ARM_PIVOT). */
	public LimbBlend zones(float frontStart, float frontEnd, float backStart, float backEnd, float pivotRow) {
		this.frontStart = frontStart;
		this.frontEnd = frontEnd;
		this.backStart = backStart;
		this.backEnd = backEnd;
		this.pivotRow = pivotRow;
		// an arm's pivot can sit far from the shoulder socket (the tactical crouch's arms): eased down the arm that bends it;
		// the shoulder's own blend takes it up there instead
		this.settleRows = 0;
		return this;
	}

	/** The male body's leg zones: without the figure's full seat to keep the back of the hip round, the back goes over to
	 * the leg from the top row and the front a little later than the figure's (fewer folds at the leg join in a stride). */
	public static final float MALE_FRONT_END = 1.5F, MALE_BACK_START = 0F, MALE_BACK_END = 2.5F;

	/** Sets a LEG blend's zones (the pivot at the top, the limb's top still settled onto the socket, as the default). */
	public LimbBlend legZones(float frontStart, float frontEnd, float backStart, float backEnd) {
		this.frontStart = frontStart;
		this.frontEnd = frontEnd;
		this.backStart = backStart;
		this.backEnd = backEnd;
		this.pivotRow = 0;
		return this;
	}

	private final SectionMapper limb = new SectionMapper();
	private final float[] limbOut = new float[6];
	/**
	 * Down to this row the limb's own top is eased onto the socket: the model can put a limb's pivot well away from where
	 * the body's frame ends (sneaking moves the legs 4 pixels back under a lowered body), and taken up inside the short hip
	 * zone that offset juts the top of the leg out under the stomach. Spread down the leg (all of it at the top, none from
	 * this row on: the knee, the foot) it is a slight lean of the thigh, and the feet stay where the game puts them.
	 */
	public static final float SETTLE_ROWS = 8;
	// how far the limb's own top is from the socket (blocks); eased away down to settleRows (0: not at all, the arms)
	private float offX, offY, offZ, settleRows = SETTLE_ROWS;

	// the pelvis frame at the leg's top: centre, right, up, front (unit)
	private float cx, cy, cz, rx, ry, rz, ux, uy, uz, fx, fy, fz;
	private float halfDepth = 2;
	// the turn from the pelvis's frame to the leg's top frame: unit axis and angle
	private float ax = 1, ay, az, angle, cosFull = 1, sinFull;
	// the direction the leg swings toward (unit, perpendicular to the pelvis's down), or 0 when it hangs straight
	private float tx, ty, tz;

	/**
	 * body: the pelvis frame at the leg's socket, 12 floats (centre in blocks, then right, up, front axes; any length, only
	 * their directions count). limbSections: the leg's own posed sections (SectionMapper's layout), its top at the socket.
	 * halfDepth: the leg's half-depth in pixels (where "the back" is).
	 */
	public void set(float[] body, float[] limbSections, int n, float halfDepth) {
		cx = body[0];
		cy = body[1];
		cz = body[2];
		float[] r = unit(body[3], body[4], body[5], 1, 0, 0, sR), u = unit(body[6], body[7], body[8], 0, 1, 0, sU);
		float[] f = unit(body[9], body[10], body[11], 0, 0, -1, sF);
		rx = r[0]; ry = r[1]; rz = r[2];
		ux = u[0]; uy = u[1]; uz = u[2];
		fx = f[0]; fy = f[1]; fz = f[2];
		this.halfDepth = Float.isFinite(halfDepth) && halfDepth > 0.1F ? halfDepth : 2;
		limb.set(limbSections, n);
		offX = offY = offZ = 0;
		if (limbSections != null && n >= 1 && limbSections.length >= 3 && Float.isFinite(limbSections[0]) && Float.isFinite(limbSections[1])
			&& Float.isFinite(limbSections[2])) {
			offX = limbSections[0] - cx;
			offY = limbSections[1] - cy;
			offZ = limbSections[2] - cz;
		}
		turn(limbSections, n);
	}

	/** The rotation taking the pelvis's axes onto the leg's top section's axes, as an axis and an angle. */
	private void turn(float[] sec, int n) {
		lastW = Float.NaN;
		angle = 0;
		cosFull = 1;
		sinFull = 0;
		ax = 1;
		ay = az = 0;
		tx = ty = tz = 0;
		if (sec == null || n < 1 || sec.length < 12) {
			return;
		}
		float[] lu = unit(sec[6], sec[7], sec[8], ux, uy, uz, sLu), lf0 = unit(sec[9], sec[10], sec[11], fx, fy, fz, sLf0);

		// the leg's frame made orthonormal (up exact), right = front x up as the pelvis's own (whose handedness we copy)
		float d = lf0[0] * lu[0] + lf0[1] * lu[1] + lf0[2] * lu[2];
		float[] lf = unit(lf0[0] - lu[0] * d, lf0[1] - lu[1] * d, lf0[2] - lu[2] * d, fx, fy, fz, sLf);
		float hand = Math.signum(rx * (fy * uz - fz * uy) + ry * (fz * ux - fx * uz) + rz * (fx * uy - fy * ux));
		if (hand == 0) {
			hand = 1;
		}
		float lrx = hand * (lf[1] * lu[2] - lf[2] * lu[1]), lry = hand * (lf[2] * lu[0] - lf[0] * lu[2]), lrz = hand * (lf[0] * lu[1] - lf[1] * lu[0]);
		// R = L * B^T (columns: where the pelvis's right, up, front go)
		float m00 = lrx * rx + lu[0] * ux + lf[0] * fx, m01 = lrx * ry + lu[0] * uy + lf[0] * fy, m02 = lrx * rz + lu[0] * uz + lf[0] * fz;
		float m10 = lry * rx + lu[1] * ux + lf[1] * fx, m11 = lry * ry + lu[1] * uy + lf[1] * fy, m12 = lry * rz + lu[1] * uz + lf[1] * fz;
		float m20 = lrz * rx + lu[2] * ux + lf[2] * fx, m21 = lrz * ry + lu[2] * uy + lf[2] * fy, m22 = lrz * rz + lu[2] * uz + lf[2] * fz;
		// to a quaternion (Shepperd: the largest diagonal term, stable at every angle)
		double qw, qx, qy, qz, tr = m00 + m11 + m22;
		if (tr > 0) {
			double t = Math.sqrt(tr + 1) * 2;
			qw = t / 4; qx = (m21 - m12) / t; qy = (m02 - m20) / t; qz = (m10 - m01) / t;
		} else if (m00 > m11 && m00 > m22) {
			double t = Math.sqrt(1 + m00 - m11 - m22) * 2;
			qw = (m21 - m12) / t; qx = t / 4; qy = (m01 + m10) / t; qz = (m02 + m20) / t;
		} else if (m11 > m22) {
			double t = Math.sqrt(1 + m11 - m00 - m22) * 2;
			qw = (m02 - m20) / t; qx = (m01 + m10) / t; qy = t / 4; qz = (m12 + m21) / t;
		} else {
			double t = Math.sqrt(1 + m22 - m00 - m11) * 2;
			qw = (m10 - m01) / t; qx = (m02 + m20) / t; qy = (m12 + m21) / t; qz = t / 4;
		}
		if (qw < 0) {
			qw = -qw; qx = -qx; qy = -qy; qz = -qz;
		}
		double sv = Math.sqrt(qx * qx + qy * qy + qz * qz);
		if (!(sv > 1e-9) || !Double.isFinite(sv) || !Double.isFinite(qw)) {
			return;
		}
		angle = (float) (2 * Math.atan2(sv, qw));
		cosFull = (float) Math.cos(angle);
		sinFull = (float) Math.sin(angle);
		ax = (float) (qx / sv);
		ay = (float) (qy / sv);
		az = (float) (qz / sv);
		// the swing's direction: the leg's down, less its part along the pelvis's down
		float dd = -lu[0] * -ux + -lu[1] * -uy + -lu[2] * -uz;
		float sx = -lu[0] + ux * dd, sy = -lu[1] + uy * dd, sz = -lu[2] + uz * dd;
		float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
		if (sl > 1e-4F) {
			tx = sx / sl;
			ty = sy / sl;
			tz = sz / sl;
		}
	}

	/** How much of the straight blend a point takes: 1 on the inside of the bend (toward the swing), 0 on the outside. o: its
	 * offset from the socket (blocks, the pelvis's frame carried down). */
	private float bendSide(float ox, float oy, float oz) {
		float k = (ox * tx + oy * ty + oz * tz) * 16 / halfDepth;
		// (ox: from the pivot; along the limb's swing direction only its sideways part counts, which the pivot does not move)
		float t = k * 0.5F + 0.5F;
		t = t < 0 ? 0 : (t > 1 ? 1 : t);
		return t * t * (3 - 2 * t);
	}

	private final float[] rot = new float[3];

	/** v turned by share w of the hip's rotation (Rodrigues), into rot. */
	private void rotate(float vx, float vy, float vz, float c, float sn) {
		float dot = ax * vx + ay * vy + az * vz;
		float cx2 = ay * vz - az * vy, cy2 = az * vx - ax * vz, cz2 = ax * vy - ay * vx;
		rot[0] = vx * c + cx2 * sn + ax * dot * (1 - c);
		rot[1] = vy * c + cy2 * sn + ay * dot * (1 - c);
		rot[2] = vz * c + cz2 * sn + az * dot * (1 - c);
	}

	/** The leg's weight for a point at row (pixels down) and depth z (pixels, + toward the back): 0 = with the pelvis. */
	public float weight(float row, float z) {
		float back = (z / halfDepth + 1) * 0.5F;
		back = back < 0 ? 0 : (back > 1 ? 1 : back);
		back = back * back * (3 - 2 * back);
		float start = frontStart + (backStart - frontStart) * back, end = frontEnd + (backEnd - frontEnd) * back;
		float t = (row - start) / (end - start);
		t = t < 0 ? 0 : (t > 1 ? 1 : t);
		return t * t * (3 - 2 * t);
	}

	/** Part-local point (x right, row down, z back; pixels) and normal to world position out[0..2] and unit normal out[3..5]. */
	public void map(float x, float row, float z, float nx, float ny, float nz, float[] out) {
		limb.map(x, row, z, nx, ny, nz, limbOut);
		// the limb's top onto the socket, easing back to the limb's own place by SETTLE_ROWS
		float settle = settleRows > 0 && Float.isFinite(row) ? row / settleRows : 1;
		settle = settle < 0 ? 0 : (settle > 1 ? 1 : settle);
		float keep = 1 - settle * settle * (3 - 2 * settle);
		limbOut[0] -= offX * keep;
		limbOut[1] -= offY * keep;
		limbOut[2] -= offZ * keep;
		float w = Float.isFinite(row) && Float.isFinite(z) ? weight(row, z) : 1;
		// on the pelvis: the torso carried on straight down (rows below its bottom), x across, z back
		float bx = cx + (rx * x - ux * row - fx * z) / 16F, by = cy + (ry * x - uy * row - fy * z) / 16F, bz = cz + (rz * x - uz * row - fz * z) / 16F;
		float bnx = rx * nx - ux * ny - fx * nz, bny = ry * nx - uy * ny - fy * nz, bnz = rz * nx - uz * ny - fz * nz;
		// the point turned share w round the socket, plus share w of what the leg does beyond the full turn
		float px = cx - ux * pivotRow / 16F, py = cy - uy * pivotRow / 16F, pz = cz - uz * pivotRow / 16F;
		float ox = bx - px, oy = by - py, oz = bz - pz;
		// the full turn's cosine and sine are the limb's (set once in turn()); the share w's, once for point and normal
		// (most of a leg is past the hip's zone, w = 1: the full turn's own, as angle * 1 is angle exactly; a ring of points
		// shares its w, so the last one's is kept: both skip the trig with the same result to the bit)
		float cw, sw;
		if (w == 1F) {
			cw = cosFull;
			sw = sinFull;
		} else if (w == lastW) {
			cw = lastCos;
			sw = lastSin;
		} else {
			cw = (float) Math.cos(angle * w);
			sw = (float) Math.sin(angle * w);
			lastW = w;
			lastCos = cw;
			lastSin = sw;
		}
		// the share's turn is the full one (w = 1): the second rotation would repeat the first exactly
		boolean same = cw == cosFull && sw == sinFull;
		rotate(ox, oy, oz, cosFull, sinFull);
		float fullX = px + rot[0], fullY = py + rot[1], fullZ = pz + rot[2];
		if (!same) {
			rotate(ox, oy, oz, cw, sw);
		}
		float v = 1 - w, side = bendSide(ox, oy, oz), turn = 1 - side;
		// turned (outside) and straight (inside), mixed by the side of the bend the point is on
		out[0] = (px + rot[0] + (limbOut[0] - fullX) * w) * turn + (bx * v + limbOut[0] * w) * side;
		out[1] = (py + rot[1] + (limbOut[1] - fullY) * w) * turn + (by * v + limbOut[1] * w) * side;
		out[2] = (pz + rot[2] + (limbOut[2] - fullZ) * w) * turn + (bz * v + limbOut[2] * w) * side;
		rotate(bnx, bny, bnz, cosFull, sinFull);
		float fnx = rot[0], fny = rot[1], fnz = rot[2];
		if (!same) {
			rotate(bnx, bny, bnz, cw, sw);
		}
		float mx = (rot[0] + (limbOut[3] - fnx) * w) * turn + (bnx * v + limbOut[3] * w) * side;
		float my = (rot[1] + (limbOut[4] - fny) * w) * turn + (bny * v + limbOut[4] * w) * side;
		float mz = (rot[2] + (limbOut[5] - fnz) * w) * turn + (bnz * v + limbOut[5] * w) * side;
		float l = (float) Math.sqrt(mx * mx + my * my + mz * mz);
		if (l > 1e-6F && Float.isFinite(l)) {
			out[3] = mx / l;
			out[4] = my / l;
			out[5] = mz / l;
		} else {
			out[3] = limbOut[3];
			out[4] = limbOut[4];
			out[5] = limbOut[5];
		}
	}

	/** (x, y, z) normalised into out, or (dx, dy, dz) if it has no usable length; returns out. */
	private static float[] unit(float x, float y, float z, float dx, float dy, float dz, float[] out) {
		float l = (float) Math.sqrt(x * x + y * y + z * z);
		if (!(l > 1e-6F) || !Float.isFinite(l)) {
			out[0] = dx;
			out[1] = dy;
			out[2] = dz;
			return out;
		}
		out[0] = x / l;
		out[1] = y / l;
		out[2] = z / l;
		return out;
	}

	/** set()'s scratch axes (set runs once per layer per limb each frame: no allocation). */
	private final float[] sR = new float[3], sU = new float[3], sF = new float[3], sLu = new float[3], sLf0 = new float[3], sLf = new float[3];
	/** The share of the turn last asked for, and its cosine and sine (map's cache; NaN = none, cleared by set). */
	private float lastW = Float.NaN, lastCos = 1, lastSin;
}
