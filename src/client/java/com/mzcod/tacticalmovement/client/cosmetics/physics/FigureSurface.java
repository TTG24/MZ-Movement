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
	 * of softly sagging lobes. */
	public static float bust(float s, float row, float size, float dx, float dy, float lift) {
		return pair(s, row, size, dx, dy, lift, BUST_CX, BUST_CY, BUST_AX, BUST_AY_UP, BUST_AY_DOWN, BUST_HEIGHT, BUST_SAG, 6);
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

	/** The tallest either pair stands at size 1 (with the bounce's largest lift). */
	public static float maxHeight() {
		return Math.max(BUST_HEIGHT, SEAT_HEIGHT) * LIFT_MAX;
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

	// ------------------------------------------------------------------ the outer layers' fitted silhouette

	/** How much of the figure's own push an outer layer's shell keeps: a jacket holds 80% of the bust's and 85% of the
	 * seat's, the rest softened into the garment's own domes below -- so a jacket reads as bulk over the figure instead of
	 * a second skin, and the pants' seat runs on over the thighs a touch softer than the skin's. */
	public static final float FIT_BUST = 1.0F, FIT_SEAT = 1.0F;
	/** The garment's own domes over each pair: the pair's centres, but wider, sag-free (their apexes level with the
	 * centres' rows -- the fabric does not hang the way the skin does), no cleft: fabric over a bust is
	 * one smoother mass. Heights at size 1. */
	static final float FIT_BUST_AX = 3.3F, FIT_BUST_AY_UP = 4.1F, FIT_BUST_AY_DOWN = 3.5F, FIT_BUST_HEIGHT = 0.06F,
		FIT_BUST_CY = 4.9F;
	static final float FIT_SEAT_AX = 3.1F, FIT_SEAT_AY_UP = 4.2F, FIT_SEAT_AY_DOWN = 3.9F, FIT_SEAT_HEIGHT = 0.06F,
		FIT_SEAT_CY = 11.2F;
	/** The sleeves' own slight bulk over the upper arm (a sleeve is never quite skin-tight): one soft dome, front and
	 * back alike. */
	static final float FIT_ARM_HEIGHT = 0.06F, FIT_ARM_AX = 2.2F, FIT_ARM_AY_UP = 3.4F, FIT_ARM_AY_DOWN = 3.8F, FIT_ARM_CY = 4.2F;
	/** The groin carry: the jacket's and the pants' shell stands a little proud over the groin web's top (the web is
	 * flat; a shell drawn straight over it would slice it), easing from row ~9 down past the torso's bottom. */
	static final float FIT_GROIN_HEIGHT = 0.06F, FIT_GROIN_AX = 2.8F, FIT_GROIN_AY_UP = 2.6F, FIT_GROIN_AY_DOWN = 3.2F,
		FIT_GROIN_CY = 11.6F;

	/** Where a fitted heights gets the figure's current bust and seat sizes: its own domes scale with them, so the fit
	 * follows the figure's resize and bounce without being rebuilt. */
	public interface Sizes {
		float bust();

		float hips();
	}

	/** The outer layers' heights for the torso: the figure's own push scaled by FIT_BUST / FIT_SEAT, plus the garment's
	 * own smoothed domes over each pair and the groin carry (torso: the bust on the front, the seat on the back). */
	public static PartMesh.Heights fitHeights(PartMesh.Heights shape, Sizes sizes, boolean torso) {
		return new Fitted(shape, sizes, torso, false, false, false);
	}

	/** The same for one leg's heights (the pants' leg layer): the seat's fit carried on down the thigh exactly as
	 * seatOnLeg carries it, the garment's seat dome over it, the groin carry on the inner front top; nothing else on
	 * the leg's front. right: which leg (the seat's s maps +-LEG_OFFSET along the torso's). */
	public static PartMesh.Heights fitLegHeights(PartMesh.Heights shape, Sizes sizes, boolean right) {
		return new Fitted(shape, sizes, false, right, true, false);
	}

	/** The same for the left leg's heights reflected (legLMirrored: the right-leg mesh drawn mirrored), so a mirrored
	 * pants leg wears the same fit: the seat's dome maps as the reflection of the left leg's (s -> -s). */
	public static PartMesh.Heights fitLegHeightsMirrored(PartMesh.Heights shape, Sizes sizes) {
		return new Fitted(shape, sizes, false, false, true, false, true);
	}

	/** The same for one arm's heights (the sleeve layer): the arm's own push kept as it is (the male body's biceps and
	 * triceps), plus the sleeve's slight bulk. */
	public static PartMesh.Heights fitArmHeights(PartMesh.Heights shape) {
		return new Fitted(shape, null, false, false, false, true);
	}

	/** One fitted layer's heights: the wrapped shape's push scaled (FIT_BUST / FIT_SEAT, or kept whole on an arm), plus
	 * the garment's own domes -- the bust's and the seat's on the torso, the seat's carried on down one leg (as
	 * seatOnLeg), the sleeve's on an arm, the groin carry on the torso's front. The bounce carries the domes with the
	 * skin (the shape's shift), so a bouncing bust takes its fabric with it. Pure delegation: no allocation per call. */
	private static final class Fitted implements PartMesh.Heights {
		private final PartMesh.Heights shape;
		private final Sizes sizes;
		private final boolean torso, leg, arm, mirrored;
		private final boolean right;
		private final float[] shiftOut = new float[2];

		Fitted(PartMesh.Heights shape, Sizes sizes, boolean torso, boolean right, boolean leg, boolean arm) {
			this(shape, sizes, torso, right, leg, arm, false);
		}

		Fitted(PartMesh.Heights shape, Sizes sizes, boolean torso, boolean right, boolean leg, boolean arm, boolean mirrored) {
			this.shape = shape;
			this.sizes = sizes;
			this.torso = torso;
			this.right = right;
			this.leg = leg;
			this.arm = arm;
			this.mirrored = mirrored;
		}

		private float size(boolean bustSide) {
			if (sizes == null) {
				return 0;
			}
			float s = bustSide ? sizes.bust() : sizes.hips();
			return clampSize(s);
		}

		/** The garment dome's sample point at s, row: the seat's on a leg maps as seatOnLeg does (and as its reflection
		 * on the mirrored left leg), the bust's and the sleeve's are the torso's and the arm's own. */
		private void domeAt(float s, float row, boolean front, float[] out) {
			if (leg) {
				// the leg's own arc to the torso's: the seat's back maps +-LEG_OFFSET as seatOnLeg; the mirrored left leg
				// (the right-leg mesh drawn reflected) maps as the reflection of the left leg's
				float ts = mirrored ? -s - LEG_OFFSET : (right ? s + LEG_OFFSET : s - LEG_OFFSET);
				float gate = mirrored || right ? -LEG_OFFSET - 1e-3F : LEG_OFFSET + 1e-3F;
				if (mirrored || right ? s < gate : s > gate) {
					out[0] = 0;
					out[1] = 0;
					return;
				}
				out[0] = ts;
				out[1] = TORSO_ROWS + row;
				return;
			}
			out[0] = s;
			out[1] = row;
		}

		@Override
		public float front(float s, float row) {
			float h = shape == null ? 0 : shape.front(s, row);
			if (arm) {
				return h + fitArmDome(s, row);
			}
			float sz = size(true);
			float dome = sz * FIT_BUST_HEIGHT * fitBustDome(s, row);
			if (torso) {
				dome += FIT_GROIN_HEIGHT * fitGroinDome(s, row);
			}
			if (dome > 0 && shape != null && shape.shifts()) {
				// the bounce carries the dome with the skin over it
				shape.shift(s, row, true, shiftOut);
				dome = sz * FIT_BUST_HEIGHT * fitBustDome(s - shiftOut[0], row - shiftOut[1])
					+ (torso ? FIT_GROIN_HEIGHT * fitGroinDome(s - shiftOut[0], row - shiftOut[1]) : 0);
			}
			return h * (torso ? FIT_BUST : 1) + dome;
		}

		@Override
		public float back(float s, float row) {
			float h = shape == null ? 0 : shape.back(s, row);
			if (arm) {
				return h + fitArmDome(s, row);
			}
			float sz = size(false);
			float[] at = new float[2];
			domeAt(s, row, false, at);
			float dome = sz * FIT_SEAT_HEIGHT * fitSeatDome(at[0], at[1]);
			if (dome > 0 && shape != null && shape.shifts()) {
				shape.shift(s, row, false, shiftOut);
				domeAt(s - shiftOut[0], row - shiftOut[1], false, at);
				dome = sz * FIT_SEAT_HEIGHT * fitSeatDome(at[0], at[1]);
			}
			return h * (torso || leg ? FIT_SEAT : 1) + dome;
		}

		@Override
		public boolean shifts() {
			return shape != null && shape.shifts();
		}

		@Override
		public void shift(float s, float row, boolean front, float[] out) {
			if (shape == null) {
				out[0] = 0;
				out[1] = 0;
				return;
			}
			shape.shift(s, row, front, out);
		}

		@Override
		public int version() {
			return shape == null ? 0 : shape.version();
		}

		@Override
		public boolean creases() {
			return shape != null && shape.creases();
		}

		@Override
		public float crease(float s, float row, boolean front) {
			return shape == null ? 0 : shape.crease(s, row, front);
		}
	}

	/** The garment's bust dome: the pair's lobes, wider and sag-free (their apexes at FIT_BUST_CY). */
	private static float fitBustDome(float s, float row) {
		float a = lobe(s - BUST_CX, row - FIT_BUST_CY, FIT_BUST_AX, FIT_BUST_AY_UP, FIT_BUST_AY_DOWN, FIT_BUST_HEIGHT, 0);
		float b = lobe(s + BUST_CX, row - FIT_BUST_CY, FIT_BUST_AX, FIT_BUST_AY_UP, FIT_BUST_AY_DOWN, FIT_BUST_HEIGHT, 0);
		return smax6(a, b);
	}

	/** The garment's seat dome: the pair's lobes joined by the 3-norm as the skin's, but wider, higher-set and without
	 * the cleft's dip. */
	private static float fitSeatDome(float s, float row) {
		float a = lobe(s - SEAT_CX, row - FIT_SEAT_CY, FIT_SEAT_AX, FIT_SEAT_AY_UP, FIT_SEAT_AY_DOWN, FIT_SEAT_HEIGHT, 0);
		float b = lobe(s + SEAT_CX, row - FIT_SEAT_CY, FIT_SEAT_AX, FIT_SEAT_AY_UP, FIT_SEAT_AY_DOWN, FIT_SEAT_HEIGHT, 0);
		return smax3(a, b);
	}

	/** The sleeve's bulk: one soft dome over the upper arm, front and back alike. */
	private static float fitArmDome(float s, float row) {
		return lobe(s, row - FIT_ARM_CY, FIT_ARM_AX, FIT_ARM_AY_UP, FIT_ARM_AY_DOWN, FIT_ARM_HEIGHT, 0);
	}

	/** The groin carry: the shell's slight bulge over the groin web's top, down the torso front's middle. */
	private static float fitGroinDome(float s, float row) {
		return lobe(s, row - FIT_GROIN_CY, FIT_GROIN_AX, FIT_GROIN_AY_UP, FIT_GROIN_AY_DOWN, FIT_GROIN_HEIGHT, 0);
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
