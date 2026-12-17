package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The female figure as heights on the torso's surface: two smooth lobes on the front and two on the back, each a dome over
 * an ellipse measured ALONG the surface (s: pixels round the torso from the face's centre, so a lobe wider than the face
 * wraps onto the side; row: pixels down). The torso mesh pushes each point straight out, horizontally, from the torso's
 * cross-section by this height. Rows never move, so the surface can never fold over itself (the radial pushes before it
 * did, and layers drawn off a fold cross each other); gravity is in the shape itself: a long gentle slope above the
 * fullest point and a shorter, rounder one below it.
 *
 * Pure Java (the torso's PartMesh and the offline previews use it); never NaN; no allocation.
 */
public final class FigureSurface {
	private FigureSurface() {
	}

	// The front pair: centres +-CX along the surface from the front's centre, at row CY; semi-axes AX across, AY_UP above and
	// AY_DOWN below the centre; HEIGHT at size 1. SAG biases each lobe's rows (v = (dr + sag * (1 - u * u)) / ay): the
	// fullest point drops below the centre row, the lower pole turns rounder (its slope the shorter) and the upper pole is
	// kept full -- a bust that hangs rather than one that stands to attention.
	static final float BUST_CX = 1.8F, BUST_CY = 5.0F, BUST_AX = 2.7F, BUST_AY_UP = 3.6F, BUST_AY_DOWN = 2.9F, BUST_HEIGHT = 3.1F,
		BUST_SAG = 0.45F;
	/** The nipple discs' geometry: a small raised dome at each lobe's apex (the painted areola pixels stay under it). */
	static final float NIP_H = 0.22F, NIP_R = 0.55F;
	// The back pair: low, fullest just above where the legs join (row 12), running on down over the top of the thighs (the legs'
	// meshes carry it on: seatOnLeg) to about 2.5 pixels down them. The two lobes join with the 3-norm (deeper than the front's
	// 6-norm) and a bell dip down the middle: a cleft rather than one mound.
	static final float SEAT_CX = 2.05F, SEAT_CY = 11.0F, SEAT_AX = 2.55F, SEAT_AY_UP = 3.8F, SEAT_AY_DOWN = 3.5F, SEAT_HEIGHT = 2.5F,
		SEAT_CLEFT = 0.3F;
	/** The torso's bottom row, where the legs' tops join it; and how far (pixels, round the surface) a leg's centre is from
	 * the torso's, so a point s along a leg's back is s +- LEG_OFFSET along the torso's. */
	public static final float TORSO_ROWS = 12, LEG_OFFSET = 2;
	/** The dome: height * (1 - r^P)^Q over the ellipse (r = 1 at its edge): P > 2 keeps the top full and round, Q > 1 meets the
	 * body with no edge or crease. */
	static final float P = 2.2F, Q = 1.4F;
	static final float LIFT_MIN = 0.7F, LIFT_MAX = 1.3F, OFFSET_LIMIT = 6F;

	/** The front's height at s (pixels round the torso from the front's centre, + toward the wearer's left) and row: the pair
	 * of sagging lobes with a small raised nipple disc at each one's apex. */
	public static float bust(float s, float row, float size, float dx, float dy, float lift) {
		float sz = clampSize(size);
		float h = pair(s, row, size, dx, dy, lift, BUST_CX, BUST_CY, BUST_AX, BUST_AY_UP, BUST_AY_DOWN, BUST_HEIGHT, BUST_SAG, 6);
		if (sz == 0 || !Float.isFinite(s) || !Float.isFinite(row)) {
			return h;
		}
		// the nipple discs ride the bounce's offsets with their lobes
		float ox = clampOffset(dx), oy = clampOffset(dy), nip = 0;
		float apex = BUST_CY - BUST_SAG;
		for (int side = -1; side <= 1; side += 2) {
			float ds = s - ox - side * BUST_CX, dr = row - oy - apex;
			float r = (float) Math.sqrt(ds * ds + dr * dr) / NIP_R;
			if (r < 1) {
				float k = 1 - r * r;
				nip = Math.max(nip, sz * NIP_H * k * k);
			}
		}
		return h + nip;
	}

	/** The back's height at s (pixels round the torso from the back's centre, + toward the wearer's right) and row: the pair
	 * joined by the 3-norm, with the cleft's bell dip down the middle. */
	public static float seat(float s, float row, float size, float dx, float dy, float lift) {
		float h = pair(s, row, size, dx, dy, lift, SEAT_CX, SEAT_CY, SEAT_AX, SEAT_AY_UP, SEAT_AY_DOWN, SEAT_HEIGHT, 0, 3);
		if (h <= 0 || !Float.isFinite(s) || !Float.isFinite(row)) {
			return h;
		}
		float dip = clampSize(size) * SEAT_CLEFT * bell(s, 0, 0.6F) * bell(row, SEAT_CY, 4F);
		return Math.max(0, h - dip);
	}

	/**
	 * The seat carried on down a leg: s along the leg's back from its centre (+ toward the wearer's right), legRow pixels down
	 * the leg. The same surface as the torso's (seat at s +- LEG_OFFSET, row TORSO_ROWS + legRow), so where the leg's top
	 * meets the torso's bottom the two heights are equal. Nothing on the leg's inner side (past the corner that faces the
	 * other leg): that face is hidden against the other leg, and the gap between the two is the seam between the legs.
	 */
	public static float seatOnLeg(float s, float legRow, boolean right, float size, float dx, float dy, float lift) {
		if (!Float.isFinite(s) || !Float.isFinite(legRow)) {
			return 0;
		}
		if (right ? s < -LEG_OFFSET - 1e-3F : s > LEG_OFFSET + 1e-3F) {
			return 0;
		}
		return seat(right ? s + LEG_OFFSET : s - LEG_OFFSET, TORSO_ROWS + legRow, size, dx, dy, lift);
	}

	/** How far round each lobe the bounce carries the skin, as a multiple of the lobe's own size: the soft part moves most,
	 * the skin round it a little less, easing to still. */
	static final float SHIFT_SPREAD = 1.6F;
	/** Over this many rows either side of the torso's bottom the seat's bounce eases to nothing: the torso's bottom ring and
	 * the legs' top rings are one seam and must not move apart. */
	static final float JOIN_FADE = 2.5F;

	/**
	 * How the bounce carries the skin over the front pair at s, row: out[0] along the surface (pixels, + as s grows), out[1]
	 * down the rows. The skin itself moves (the mesh's points, their texture with them) by (dx, dy) at the middle of each
	 * lobe, less further out, so the soft part bounces rather than its shape sliding under a still skin.
	 */
	public static void bustShift(float s, float row, float size, float dx, float dy, float[] out) {
		pairShift(s, row, size, dx, dy, BUST_CX, BUST_CY, BUST_AX, BUST_AY_UP, BUST_AY_DOWN, false, out);
	}

	/** The same for the back pair (the seat), eased to nothing at the torso's bottom. */
	public static void seatShift(float s, float row, float size, float dx, float dy, float[] out) {
		pairShift(s, row, size, dx, dy, SEAT_CX, SEAT_CY, SEAT_AX, SEAT_AY_UP, SEAT_AY_DOWN, true, out);
	}

	/** The seat's shift carried on down a leg (as seatOnLeg), nothing on the leg's inner side. */
	public static void seatShiftOnLeg(float s, float legRow, boolean right, float size, float dx, float dy, float[] out) {
		out[0] = 0;
		out[1] = 0;
		if (!Float.isFinite(s) || !Float.isFinite(legRow) || (right ? s < -LEG_OFFSET - 1e-3F : s > LEG_OFFSET + 1e-3F)) {
			return;
		}
		seatShift(right ? s + LEG_OFFSET : s - LEG_OFFSET, TORSO_ROWS + legRow, size, dx, dy, out);
	}

	private static void pairShift(float s, float row, float size, float dx, float dy, float cx, float cy, float ax, float ayUp,
		float ayDown, boolean fadeAtJoin, float[] out) {
		out[0] = 0;
		out[1] = 0;
		float sz = Float.isFinite(size) ? Math.max(0, Math.min(1, size)) : 0;
		if (sz == 0 || !Float.isFinite(s) || !Float.isFinite(row)) {
			return;
		}
		float ox = Float.isFinite(dx) ? Math.max(-OFFSET_LIMIT, Math.min(OFFSET_LIMIT, dx)) : 0;
		float oy = Float.isFinite(dy) ? Math.max(-OFFSET_LIMIT, Math.min(OFFSET_LIMIT, dy)) : 0;
		float f = Math.max(spread(s - cx, row - cy, ax, ayUp, ayDown), spread(s + cx, row - cy, ax, ayUp, ayDown));
		if (fadeAtJoin) {
			f *= smooth(Math.abs(row - TORSO_ROWS) / JOIN_FADE);
		}
		out[0] = ox * f;
		out[1] = oy * f;
	}

	/** 1 at a lobe's middle, easing to 0 at SHIFT_SPREAD times its edge (smooth, so the skin never creases). */
	private static float spread(float ds, float dr, float ax, float ayUp, float ayDown) {
		float u = ds / (ax * SHIFT_SPREAD), v = dr / ((dr < 0 ? ayUp : ayDown) * SHIFT_SPREAD);
		float r2 = u * u + v * v;
		if (!(r2 < 1)) {
			return 0;
		}
		float k = 1 - r2;
		return k * k;
	}

	/** The tallest either pair stands at size 1 (with the bounce's largest lift): the bust's lobe plus its nipple disc. */
	public static float maxHeight() {
		return Math.max(BUST_HEIGHT + NIP_H, SEAT_HEIGHT) * LIFT_MAX;
	}

	private static float pair(float s, float row, float size, float dx, float dy, float lift, float cx, float cy, float ax, float ayUp,
		float ayDown, float height, float sag, int norm) {
		float sz = clampSize(size);
		if (sz == 0 || !Float.isFinite(s) || !Float.isFinite(row)) {
			return 0;
		}
		float ox = clampOffset(dx), oy = clampOffset(dy);
		float lf = Float.isFinite(lift) ? Math.max(LIFT_MIN, Math.min(LIFT_MAX, lift)) : 1;
		float h = sz * height * lf;
		float a = lobe(s - ox - cx, row - oy - cy, ax, ayUp, ayDown, h, sag), b = lobe(s - ox + cx, row - oy - cy, ax, ayUp, ayDown, h, sag);
		return norm == 3 ? smax3(a, b) : smax6(a, b);
	}

	/** One dome at offset (ds, dr) from its centre; sag biases its rows (the fullest point drops, the lower pole turns
	 * rounder, the upper pole is kept full). */
	private static float lobe(float ds, float dr, float ax, float ayUp, float ayDown, float h, float sag) {
		float ay = dr < 0 ? ayUp : ayDown;
		float u = ds / ax, v = (dr + sag * (1 - u * u)) / ay;
		float r2 = u * u + v * v;
		if (!(r2 < 1)) {
			return 0;
		}
		float rp = (float) Math.pow(r2, P / 2);
		return h * (float) Math.pow(1 - rp, Q);
	}

	/** A smooth maximum: the 6-norm, exactly 0 where both are 0, exactly the other where one is 0, and a soft valley (no
	 * crease) where the two lobes meet. */
	private static float smax6(float a, float b) {
		if (a <= 0) {
			return Math.max(0, b);
		}
		if (b <= 0) {
			return a;
		}
		double a6 = Math.pow(a, 6), b6 = Math.pow(b, 6);
		return (float) Math.pow(a6 + b6, 1.0 / 6);
	}

	/** The same with the 3-norm: a deeper valley where the two lobes meet (the seat's cleft). */
	private static float smax3(float a, float b) {
		if (a <= 0) {
			return Math.max(0, b);
		}
		if (b <= 0) {
			return a;
		}
		double a3 = Math.pow(a, 3), b3 = Math.pow(b, 3);
		return (float) Math.pow(a3 + b3, 1.0 / 3);
	}

	// ------------------------------------------------------------------ the crotch web

	// No 3D vulva on main: the crotch is a flat continuation of the torso's front (the painted vulva band on the skin
	// carries the look -- tools/models/nude_skins.py paints it on the torso front's bottom rows, the bottom cap and the
	// inner thighs). The web (BodyRig.crotchWeb) bridges the torso's bottom rim onto the thighs' front-top edges at
	// height 0, so the skin runs on from the torso over the crotch onto the inner thighs with no labia domes.

	/** The crotch web's surface (BodyRig.crotchWeb) under the torso's bottom front edge: a plain continuation of the
	 * torso's front (which is flat below the bust here) carried on down past row TORSO_ROWS, height 0 -- the painted
	 * vulva band is the only vulva. (t = pixels below the torso's bottom row, kept in the signature for BodyRig.) */
	public static float vulvaWeb(float s, float row, float t) {
		return 0;
	}

	// ------------------------------------------------------------------ the creases (the soft shading term)

	/** How deep in a crease of the front the point at s and row is, 0..1: the sternum's groove between the busts (its full
	 * depth 0.5). */
	public static float creaseFront(float s, float row) {
		if (!Float.isFinite(s) || !Float.isFinite(row)) {
			return 0;
		}
		return 0.5F * bell(s, 0, 0.7F) * bell(row, BUST_CY, 3.5F);
	}

	/** The same round the back: the seat's cleft. */
	public static float creaseBack(float s, float row) {
		if (!Float.isFinite(s) || !Float.isFinite(row)) {
			return 0;
		}
		return 0.8F * bell(s, 0, 0.5F) * bell(row, SEAT_CY, 3.5F);
	}

	/** 1 at x = 0, easing (cos^2) to 0 at +-reach from the centre. */
	private static float bell(float x, float centre, float reach) {
		float t = Math.abs(x - centre) / reach;
		if (!(t < 1)) {
			return 0;
		}
		float c = (float) Math.cos(Math.PI / 2 * t);
		return c * c;
	}

	private static float clampSize(float size) {
		return Float.isFinite(size) ? Math.max(0, Math.min(1, size)) : 0;
	}

	private static float clampOffset(float d) {
		return Float.isFinite(d) ? Math.max(-OFFSET_LIMIT, Math.min(OFFSET_LIMIT, d)) : 0;
	}

	private static float smooth(float t) {
		t = t < 0 ? 0 : (t > 1 ? 1 : t);
		return t * t * (3 - 2 * t);
	}
}
