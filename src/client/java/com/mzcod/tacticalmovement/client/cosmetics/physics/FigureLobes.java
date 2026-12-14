package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * A pair of round, mirrored lobes on the torso (the debug figure's bust on the front, its seat on the back): each lobe is
 * an ellipsoid whose centre sits inside the body, and every point of the torso's surface is pushed out radially from that
 * centre onto it, blended with a smooth maximum so the lobe meets the body without a crease. Pushing radially (not along a
 * face's normal) is what lets a lobe wrap round the box's corners onto its sides with no seam: the front or back face and
 * the side next to it move their shared edge identically. Then gravity: every pushed point sinks by a share of how far it
 * was pushed, so the fullness settles low instead of pointing straight out.
 *
 * Coordinates are pixels, torso-local: x across (+ toward the wearer's right, -4..4), row down (0 at the shoulders .. 12 at
 * the hips), z deep (+ toward the back; the back face is z = 2, the front face z = -2). A front pair is built as a back pair
 * mirrored through z = 0. Pure Java, no allocation in displace(), never NaN. Written first as FigureSeat by the local Qwen
 * agent, made general (and given gravity) for the bust in 1.8.49.
 */
public final class FigureLobes {
	/** The seat: two cheeks low on the back, rising gently from the waist and rounding under at the hip line. */
	public static final FigureLobes SEAT = new FigureLobes(false, 1.85f, 9.9f, 1.1f, 2.8f, 2.8f, 1.9f, 3.4f, 1.2f, 1.8f, 6.0f, 7.0f,
		11.3f, 12.0f, 0.15f);
	/**
	 * The bust: two full lobes high on the front, a long gentle slope from the collarbone and a short round underside,
	 * set wide so they reach round the chest's sides; gravity settles them low and keeps them from pointing straight out.
	 */
	public static final FigureLobes BUST = new FigureLobes(true, 2.0f, 4.9f, 1.1f, 2.5f, 2.8f, 2.1f, 3.5f, 1.2f, 1.6f, 0.5f, 1.6f,
		8.6f, 9.8f, 0.3f);

	private static final float LIFT_MIN = 0.7f;
	private static final float LIFT_MAX = 1.3f;
	private static final float OFFSET_LIMIT = 6.0f;
	/** Pushes start fading at the middle of the box's depth and are full at the face they belong to. */
	private static final float Z_FADE_0 = 0.0f, Z_FADE_1 = 2.0f;

	/** Whether this pair is on the front (built mirrored through z = 0). */
	private final boolean front;
	/** Lobe centres (+-cx, cy, cz, in the pair's own back-facing frame), the ellipsoid's semi-axes (ay above and below the
	 * centre), the smooth-max blend K, the cleft's blend width. */
	private final float cx, cy, cz, ax, ayUp, ayDown, az, k, cleftW;
	/** Rows where the pair fades in at its top and out at its bottom (smoothsteps). */
	private final float rowTop0, rowTop1, rowBottom0, rowBottom1;
	/** Gravity: how far (share of the push's length) a pushed point sinks. */
	private final float sag;

	private FigureLobes(boolean front, float cx, float cy, float cz, float ax, float ayUp, float ayDown, float az, float k, float cleftW,
		float rowTop0, float rowTop1, float rowBottom0, float rowBottom1, float sag) {
		this.front = front;
		this.cx = cx;
		this.cy = cy;
		this.cz = cz;
		this.ax = ax;
		this.ayUp = ayUp;
		this.ayDown = ayDown;
		this.az = az;
		this.k = k;
		this.cleftW = cleftW;
		this.rowTop0 = rowTop0;
		this.rowTop1 = rowTop1;
		this.rowBottom0 = rowBottom0;
		this.rowBottom1 = rowBottom1;
		this.sag = sag;
	}

	/** How far the pair stands out of its face at the lobe's centre (pixels at size 1, lift 1). */
	public float peak() {
		return az - (2 - cz);
	}

	/**
	 * Adds this pair's push for the torso surface point (x, row, z) to out (which the caller has set to the point, or to
	 * the point with another pair's push already added). size 0..1; dx, dy: the lobes' physics offsets (pixels, x and
	 * row; clamped to +-6); lift 0.7..1.3 scales the push. Adds exactly nothing where the pair does not reach.
	 */
	public void add(float x, float row, float z, float size, float dx, float dy, float lift, float[] out) {
		float px = sane(x);
		float py = sane(row);
		float pz = front ? -sane(z) : sane(z);
		float h = saneSize(size);
		float ox = saneOffset(dx);
		float oy = saneOffset(dy);
		float lf = saneLift(lift);

		// Gates: each a smoothstep in one coordinate, so their product is C1 wherever the push is alive.
		float gate = edgeFade((pz - Z_FADE_0) / (Z_FADE_1 - Z_FADE_0)) * (1f - edgeFade((py - rowBottom0) / (rowBottom1 - rowBottom0)))
			* edgeFade((py - rowTop0) / (rowTop1 - rowTop0));
		if (h == 0f || gate == 0f) {
			return;
		}

		// Which lobe dominates: a smoothstep in the offset-shifted x, so the cleft follows the physics offsets.
		float sx = px - ox;
		float t = (sx / cleftW + 1f) * 0.5f;
		t = t < 0f ? 0f : (t > 1f ? 1f : t);
		float wR = t * t * (3f - 2f * t);
		float wL = 1f - wR;

		float rx = px - (cx + ox), ry = py - (cy + oy), rz = pz - cz;
		float lx = px - (-cx + ox);
		float mr = pushMove(rx, ry, rz);
		float ml = pushMove(lx, ry, rz);

		float vx = 0f, vy = 0f, vz = 0f;
		if (mr > 0f) {
			float s = mr / (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
			vx = wR * rx * s;
			vy = wR * ry * s;
			vz = wR * rz * s;
		}
		if (ml > 0f) {
			float s = ml / (float) Math.sqrt(lx * lx + ry * ry + rz * rz);
			vx += wL * lx * s;
			vy += wL * ry * s;
			vz += wL * rz * s;
		}
		float sc = h * lf * gate;
		vx *= sc;
		vy *= sc;
		vz *= sc;
		if (vx == 0f && vy == 0f && vz == 0f) {
			return;
		}
		// gravity: the further a point stands out, the more it settles down
		vy += sag * (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
		out[0] += vx;
		out[1] += vy;
		out[2] += front ? -vz : vz;
	}

	/**
	 * The scalar radial move of one lobe for a point at offset (ddx, ddy, ddz) from its centre: out to smax(|p - c|, R(d),
	 * K) where R(d) is the ellipsoid's radius along the point's direction (the vertical semi-axis is ayUp above the centre
	 * and ayDown below). <= 0 when it does not push; exactly 0 once outside by K or more, so the body stays untouched.
	 */
	private float pushMove(float ddx, float ddy, float ddz) {
		float l2 = ddx * ddx + ddy * ddy + ddz * ddz;
		if (!(l2 > 1e-24f) || !(l2 < 1e30f)) {
			return -1f;
		}
		float l = (float) Math.sqrt(l2);
		float ay = ddy < 0f ? ayUp : ayDown;
		float ux = ddx / ax, uy = ddy / ay, uz = ddz / az;
		float r = l / (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
		float diff = l - r;
		if (diff >= k) {
			return 0f;
		}
		float ad = diff < 0f ? -diff : diff;
		float hh = ad < k ? k - ad : 0f;
		return (diff < 0f ? -diff : 0f) + hh * hh * k * 0.25f;
	}

	/** An upper bound (pixels) on how far add() can move a point for this size (lift 1.3 and the sag included). */
	public float maxReach(float size) {
		float rMax = Math.max(ax, Math.max(Math.max(ayUp, ayDown), az));
		return saneSize(size) * LIFT_MAX * (rMax + k * k * k * 0.25f + 0.01f) * (1f + sag);
	}

	private static float edgeFade(float t) {
		t = t < 0f ? 0f : (t > 1f ? 1f : t);
		return t * t * (3f - 2f * t);
	}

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
		if (!Float.isFinite(v)) {
			return 1f;
		}
		return v < LIFT_MIN ? LIFT_MIN : (v > LIFT_MAX ? LIFT_MAX : v);
	}
}
