package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The female figure as heights on the torso's surface: two smooth lobes on the front and two on the back, each a dome over
 * an ellipse measured ALONG the surface (s: pixels round the torso from the face's centre, so a lobe wider than the face
 * wraps onto the side; row: pixels down). The torso mesh pushes each point straight out, horizontally, from the torso's
 * cross-section by this height. Rows never move, so the surface can never fold over itself (the radial pushes before it
 * did, and layers drawn off a fold cross each other); gravity is in the shape itself: a long gentle slope above the
 * fullest point and a shorter, rounder one below it.
 *
 * Pure Java (TorsoMesh and the offline previews use it); never NaN; no allocation.
 */
public final class FigureSurface {
	private FigureSurface() {
	}

	// The front pair: centres +-CX along the surface from the front's centre, at row CY; semi-axes AX across, AY_UP above and
	// AY_DOWN below the centre; HEIGHT at size 1.
	static final float BUST_CX = 1.95F, BUST_CY = 4.8F, BUST_AX = 2.6F, BUST_AY_UP = 3.6F, BUST_AY_DOWN = 2.3F, BUST_HEIGHT = 2.4F;
	// The back pair.
	static final float SEAT_CX = 1.9F, SEAT_CY = 9.5F, SEAT_AX = 2.75F, SEAT_AY_UP = 3.6F, SEAT_AY_DOWN = 2.3F, SEAT_HEIGHT = 2.2F;
	/** The dome: height * (1 - r^P)^Q over the ellipse (r = 1 at its edge): P > 2 keeps the top full and round, Q > 1 meets the
	 * body with no edge or crease. */
	static final float P = 2.4F, Q = 1.4F;
	static final float VALLEY = 0;
	static final float LIFT_MIN = 0.7F, LIFT_MAX = 1.3F, OFFSET_LIMIT = 6F;

	/** The front's height at s (pixels round the torso from the front's centre, + toward the wearer's left) and row. */
	public static float bust(float s, float row, float size, float dx, float dy, float lift) {
		return pair(s, row, size, dx, dy, lift, BUST_CX, BUST_CY, BUST_AX, BUST_AY_UP, BUST_AY_DOWN, BUST_HEIGHT);
	}

	/** The back's height at s (pixels round the torso from the back's centre, + toward the wearer's right) and row. */
	public static float seat(float s, float row, float size, float dx, float dy, float lift) {
		float h = pair(s, row, size, dx, dy, lift, SEAT_CX, SEAT_CY, SEAT_AX, SEAT_AY_UP, SEAT_AY_DOWN, SEAT_HEIGHT);
		if (!(h > 0)) {
			return 0;
		}
		// the legs join at row 12: nothing there
		return h * (1 - smooth((row - 11.2F) / 0.8F));
	}

	/** The tallest either pair stands at size 1 (with the bounce's largest lift). */
	public static float maxHeight() {
		return Math.max(BUST_HEIGHT, SEAT_HEIGHT) * LIFT_MAX;
	}

	private static float pair(float s, float row, float size, float dx, float dy, float lift, float cx, float cy, float ax, float ayUp,
		float ayDown, float height) {
		float sz = Float.isFinite(size) ? Math.max(0, Math.min(1, size)) : 0;
		if (sz == 0 || !Float.isFinite(s) || !Float.isFinite(row)) {
			return 0;
		}
		float ox = Float.isFinite(dx) ? Math.max(-OFFSET_LIMIT, Math.min(OFFSET_LIMIT, dx)) : 0;
		float oy = Float.isFinite(dy) ? Math.max(-OFFSET_LIMIT, Math.min(OFFSET_LIMIT, dy)) : 0;
		float lf = Float.isFinite(lift) ? Math.max(LIFT_MIN, Math.min(LIFT_MAX, lift)) : 1;
		float h = sz * height * lf;
		float a = lobe(s - ox - cx, row - oy - cy, ax, ayUp, ayDown, h), b = lobe(s - ox + cx, row - oy - cy, ax, ayUp, ayDown, h);
		return smax(a, b, VALLEY * sz);
	}

	/** One dome at offset (ds, dr) from its centre. */
	private static float lobe(float ds, float dr, float ax, float ayUp, float ayDown, float h) {
		float ay = dr < 0 ? ayUp : ayDown;
		float u = ds / ax, v = dr / ay;
		float r2 = u * u + v * v;
		if (!(r2 < 1)) {
			return 0;
		}
		float rp = (float) Math.pow(r2, P / 2);
		return h * (float) Math.pow(1 - rp, Q);
	}

	/** A smooth maximum: the 6-norm, exactly 0 where both are 0, exactly the other where one is 0, and a soft valley (no
	 * crease) where the two lobes meet. */
	private static float smax(float a, float b, float unused) {
		if (a <= 0) {
			return Math.max(0, b);
		}
		if (b <= 0) {
			return a;
		}
		double a6 = Math.pow(a, 6), b6 = Math.pow(b, 6);
		return (float) Math.pow(a6 + b6, 1.0 / 6);
	}

	private static float smooth(float t) {
		t = t < 0 ? 0 : (t > 1 ? 1 : t);
		return t * t * (3 - 2 * t);
	}
}
