package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The male body's muscle as heights on its parts' surfaces (PartMesh.Heights), the male counterpart of FigureSurface: on the
 * torso's front a broad, flat chest plate with a defined lower edge and the stomach below it in blocks, with the obliques
 * beside it (chest()); on its back the upper back (lats, the shoulder blades) and two small glutes; on the legs the quads in
 * front, the glutes carried on down from the torso and the calves behind; on the arms the biceps in front and the triceps
 * behind. All measured ALONG the surface (s: pixels round the part from a face's centre; row: pixels down) and pushed
 * straight out of the profile's cross-section as the figure's are, so the rows never move and the surface cannot fold; the
 * back and limbs are flat-topped domes. chestCrease() says how deep in a groove the chest's surface is, for a soft shading
 * term (the grooves are a few tenths of a pixel deep, too small for the game's lighting alone).
 *
 * Driven by one muscle value m (0..1, 0.5 by default): every height is base + per-muscle * m, small next to the female
 * figure's (Minecraft-sized: a fit body, not a bodybuilder). No physics: the heights only change with m, so a male body's
 * meshes are built once per muscle value.
 *
 * Pure Java (the game's meshes and the offline previews both); never NaN; no allocation.
 */
public final class MaleSurface {
	private MaleSurface() {
	}

	/** One dome: centre (cx either side of the face's centre, cy down), semi-axes (ax across, ayUp above, ayDown below),
	 * its height base + perMuscle * m, and its shape (P: how flat its top, Q: how soft its foot). */
	record Dome(float cx, float cy, float ax, float ayUp, float ayDown, float base, float perMuscle, float p, float q) {
		float height(float m) {
			return base + perMuscle * m;
		}
	}

	// The torso's front (chest(): not domes, see there). The chest plate: its height base + per-muscle * m (pixels); its lower
	// edge's row at the middle (PEC_EDGE), how far that edge rises toward the armpit (PEC_EDGE_RISE over the outer
	// PEC_EDGE_OUT pixels), and the shelf under it (the drop to the stomach over PEC_SHELF rows); the groove down the middle
	// (PEC_GROOVE: its depth as a share of the plate, PEC_GROOVE_W: its half-width). The plate runs PEC_REACH pixels round
	// from the middle (onto the side, toward the arm) and fades over PEC_FADE after that.
	static final float PEC_BASE = 0.25F, PEC_MUSCLE = 0.5F, PEC_TOP = 0.4F, PEC_EDGE = 5.0F, PEC_EDGE_RISE = 1.5F,
		PEC_EDGE_OUT = 2.4F, PEC_SHELF = 0.8F, PEC_GROOVE = 0.4F, PEC_GROOVE_W = 0.5F, PEC_REACH = 4.1F, PEC_FADE = 1.0F;
	// The stomach: a lower plane (base + per-muscle * m) PLANE_W pixels either side of the middle, narrowing below
	// PLANE_V_ROW to PLANE_V_W at the bottom (the V toward the hips), gone by PLANE_END (the legs' tops meet a plain ring);
	// split by a groove down the middle (share ABS_GROOVE_V, half-width ABS_GROOVE_W) and grooves across at ABS_ROWS (share
	// ABS_GROOVE_H each, the lowest fainter; half-height ABS_GROOVE_HW), on the game's 0.5-pixel row grid so every groove
	// keeps its full depth there.
	static final float ABS_BASE = 0.1F, ABS_MUSCLE = 0.24F, PLANE_W = 2.5F, PLANE_V_ROW = 8.8F, PLANE_V_W = 1.2F, PLANE_END = 11.6F,
		ABS_GROOVE_V = 0.6F, ABS_GROOVE_W = 0.45F, ABS_GROOVE_H = 0.6F, ABS_GROOVE_HW = 0.42F;
	static final float[] ABS_ROWS = {6.5F, 8.0F, 9.5F}, ABS_ROW_DEPTH = {1F, 1F, 0.5F};
	// The obliques: a low band at the sides of the stomach, beyond the plane's edge and its V (OBL_GAP clear of it), from
	// OBL_TOP down to the plane's end.
	static final float OBL_BASE = 0.04F, OBL_MUSCLE = 0.16F, OBL_GAP = 0.55F, OBL_TOP = 6.2F, OBL_OUT = 5.2F;
	// The torso's back: the upper back (the shoulder blades and lats, wide and shallow) and the glutes, fullest just above the
	// legs' join and carried on down over the top of the thighs (gluteOnLeg)
	static final Dome UPPER_BACK = new Dome(2.1F, 3.4F, 3.1F, 2.6F, 4.4F, 0.14F, 0.34F, 3.4F, 1.6F);
	static final Dome GLUTES = new Dome(1.9F, 11.4F, 2.35F, 2.8F, 2.6F, 0.34F, 0.4F, 2.4F, 1.4F);
	// The legs: the quads in front (clear of the leg's top row, where it meets the torso's bottom ring), the calves behind
	static final Dome QUADS = new Dome(0, 3.4F, 1.75F, 3.0F, 2.6F, 0.32F, 0.3F, 2.4F, 1.3F);
	static final Dome CALVES = new Dome(0, 8.0F, 1.7F, 1.8F, 3.2F, 0.18F, 0.42F, 2.4F, 1.4F);
	// The arms: the biceps in front of the upper arm, the triceps behind it (both clear of the top row on the shoulder)
	static final Dome BICEPS = new Dome(0, 4.4F, 1.7F, 1.9F, 1.6F, 0.1F, 0.38F, 2.2F, 1.6F);
	static final Dome TRICEPS = new Dome(0, 4.2F, 1.8F, 1.8F, 1.9F, 0.08F, 0.28F, 2.2F, 1.6F);

	/** The torso's bottom row (where the legs join) and how far round a leg's back its centre is from the torso's: as the
	 * figure's (FigureSurface.TORSO_ROWS, LEG_OFFSET), so the glutes run on from the torso onto the thighs with no seam. */
	static final float TORSO_ROWS = FigureSurface.TORSO_ROWS, LEG_OFFSET = FigureSurface.LEG_OFFSET;

	/**
	 * The torso's front at s (pixels round from the front's centre) and row: a broad, flat chest plate (pec()) over a lower
	 * stomach plane split into blocks (stomach()), and the obliques beside it, joined by a smooth maximum so the chest's lower
	 * edge creases into the stomach.
	 */
	public static float chest(float s, float row, float m) {
		if (!Float.isFinite(s) || !Float.isFinite(row)) {
			return 0;
		}
		float mm = clamp(m), a = Math.abs(s);
		return smax(pec(a, row, mm), stomach(a, row, mm) + obliques(a, row, mm));
	}

	/** The chest plate's lower edge (row) at a pixels from the middle: level across most of the chest, a little higher at the
	 * middle, rising toward the armpit over the outer PEC_EDGE_OUT pixels. */
	static float pecEdge(float a) {
		float t = clamp01((a - (PEC_REACH + 0.5F - PEC_EDGE_OUT)) / PEC_EDGE_OUT);
		return PEC_EDGE - 0.35F * (1 - smooth(a / 1.2F)) - PEC_EDGE_RISE * t * t;
	}

	/**
	 * The chest plate at a (pixels from the middle, either side) and row: a nearly flat slope from the collarbone (PEC_TOP)
	 * down to its fullest just above the lower edge, carried on up to the shoulder at the outer top corner (into the arm),
	 * then a short drop (PEC_SHELF rows) under the edge whose foot meets the body at an angle: the crease under the chest. A
	 * shallow groove down the middle; each side a touch fuller in its middle than at the groove or the side.
	 */
	private static float pec(float a, float row, float m) {
		float edge = pecEdge(a);
		float t = clamp01((row - PEC_TOP) / (edge - 0.7F - PEC_TOP));
		float up = t * (1.6F - 0.6F * t);
		// the outer top corner: full from just under the top on, so the chest runs on into the front of the shoulder
		up = Math.max(up, 0.7F * smooth((a - 2.8F) / 1.4F) * smooth((row - 0.1F) / 0.9F));
		float d = clamp01((row - (edge - 0.35F)) / PEC_SHELF);
		float down = 1 - (float) Math.pow(d, 1.7);
		float out = 1 - smooth((a - PEC_REACH) / PEC_FADE);
		float full = 0.85F + 0.15F * bell(a - 2.2F, 2.4F);
		float groove = 1 - PEC_GROOVE * (float) Math.exp(-(a / PEC_GROOVE_W) * (a / PEC_GROOVE_W));
		return (PEC_BASE + PEC_MUSCLE * m) * up * down * out * full * groove;
	}

	/** The stomach plane's half-width at row: PLANE_W, narrowing below PLANE_V_ROW to PLANE_V_W (the V toward the hips). */
	static float planeWidth(float row) {
		return PLANE_W + (PLANE_V_W - PLANE_W) * smooth((row - PLANE_V_ROW) / (PLANE_END - 0.4F - PLANE_V_ROW));
	}

	/** The stomach: a low plane, split into blocks by a groove down the middle and grooves across (ABS_ROWS). */
	private static float stomach(float a, float row, float m) {
		float w = planeWidth(row);
		float lat = 1 - smooth((a - (w - 0.35F)) / 0.7F);
		float top = smooth((row - 3.6F) / 1.2F), bot = 1 - smooth((row - (PLANE_END - 1.3F)) / 1.3F);
		float v = lat * top * bot;
		if (v <= 0) {
			return 0;
		}
		float g = ABS_GROOVE_V * (float) Math.exp(-(a / ABS_GROOVE_W) * (a / ABS_GROOVE_W));
		for (int i = 0; i < ABS_ROWS.length; i++) {
			float dr = (row - ABS_ROWS[i]) / ABS_GROOVE_HW;
			g += ABS_GROOVE_H * ABS_ROW_DEPTH[i] * (float) Math.exp(-dr * dr);
		}
		return (ABS_BASE + ABS_MUSCLE * m) * v * Math.max(0, 1 - g);
	}

	/** The obliques: a low band beside the stomach plane (OBL_GAP clear of its edge, so a groove runs between: the V lines
	 * below PLANE_V_ROW), from OBL_TOP down to where the plane ends. */
	private static float obliques(float a, float row, float m) {
		float w = planeWidth(row);
		float in = smooth((a - (w + OBL_GAP - 0.3F)) / 0.6F), out = 1 - smooth((a - (OBL_OUT - 0.8F)) / 0.8F);
		float v = smooth((row - OBL_TOP) / 1.2F) * (1 - smooth((row - (PLANE_END - 1.3F)) / 1.3F));
		return (OBL_BASE + OBL_MUSCLE * m) * in * out * v;
	}

	/** How far (pixels) round the point chestCrease looks, and the hollow (pixels below its surroundings' mean) that counts
	 * as a full crease (1). */
	static final float CREASE_R = 0.6F, CREASE_DEPTH = 0.18F;

	/**
	 * How deep in a crease the chest's surface is at s, row (0 none .. 1 a full crease): how far it lies below the mean of
	 * the surface round it (8 points CREASE_R away), over CREASE_DEPTH. Only hollows count (the grooves, the crease under the
	 * chest, the V lines), never a crest. For a soft shading term that darkens them a little, as the light reaching into a
	 * groove would; it grows with muscle as the grooves deepen.
	 */
	public static float chestCrease(float s, float row, float m) {
		if (!Float.isFinite(s) || !Float.isFinite(row)) {
			return 0;
		}
		float r = CREASE_R, q = CREASE_R * 0.7071F;
		float mean = (chest(s + r, row, m) + chest(s - r, row, m) + chest(s, row + r, m) + chest(s, row - r, m) + chest(s + q, row + q, m)
			+ chest(s - q, row + q, m) + chest(s + q, row - q, m) + chest(s - q, row - q, m)) / 8;
		return clamp01((mean - chest(s, row, m)) / CREASE_DEPTH);
	}

	/** The torso's back at s (pixels round from the back's centre) and row. */
	public static float back(float s, float row, float m) {
		if (!Float.isFinite(s) || !Float.isFinite(row)) {
			return 0;
		}
		float mm = clamp(m);
		return smax(pair(UPPER_BACK, s, row, mm), pair(GLUTES, s, row, mm));
	}

	/** A leg's front (the quads) at s round from the leg's front centre and legRow down the leg. */
	public static float legFront(float s, float legRow, float m) {
		if (!Float.isFinite(s) || !Float.isFinite(legRow)) {
			return 0;
		}
		return dome(QUADS, s, legRow, clamp(m));
	}

	/**
	 * A leg's back: the glutes carried on down from the torso (the same surface: the glutes at s +- LEG_OFFSET, row
	 * TORSO_ROWS + legRow, so at the leg's top it equals the torso's bottom row; nothing on the leg's inner side, which faces
	 * the other leg), and the calf below the knee. s round from the leg's back centre, + toward the wearer's right.
	 */
	public static float legBack(float s, float legRow, boolean right, float m) {
		if (!Float.isFinite(s) || !Float.isFinite(legRow)) {
			return 0;
		}
		float mm = clamp(m);
		float glute = 0;
		if (right ? s >= -LEG_OFFSET - 1e-3F : s <= LEG_OFFSET + 1e-3F) {
			glute = pair(GLUTES, right ? s + LEG_OFFSET : s - LEG_OFFSET, TORSO_ROWS + legRow, mm);
		}
		return smax(glute, dome(CALVES, s, legRow, mm));
	}

	/** An arm's front (the biceps) at s round from the arm's front centre and row down the arm. */
	public static float armFront(float s, float row, float m) {
		if (!Float.isFinite(s) || !Float.isFinite(row)) {
			return 0;
		}
		return dome(BICEPS, s, row, clamp(m));
	}

	/** An arm's back (the triceps). */
	public static float armBack(float s, float row, float m) {
		if (!Float.isFinite(s) || !Float.isFinite(row)) {
			return 0;
		}
		return dome(TRICEPS, s, row, clamp(m));
	}

	/** The tallest any of them stands at muscle 1 (for checks and clearances). */
	public static float maxHeight() {
		float h = Math.max(PEC_BASE + PEC_MUSCLE, ABS_BASE + ABS_MUSCLE + OBL_BASE + OBL_MUSCLE);
		for (Dome d : new Dome[] {UPPER_BACK, GLUTES, QUADS, CALVES, BICEPS, TRICEPS}) {
			h = Math.max(h, d.height(1));
		}
		return h;
	}

	/** The glutes' peak on the torso's back (pixels round from the back's centre, row, height) at muscle m: where the cloak's
	 * colliders go. out = {s, row, height}. */
	static void glutePeak(float m, float[] out) {
		peak(GLUTES, m, out);
	}

	/** The upper back's peak, as glutePeak. */
	static void upperBackPeak(float m, float[] out) {
		peak(UPPER_BACK, m, out);
	}

	private static void peak(Dome d, float m, float[] out) {
		out[0] = d.cx();
		out[1] = d.cy();
		out[2] = d.height(clamp(m));
	}

	/** Two domes mirrored either side of the face's centre (s = +-cx). */
	private static float pair(Dome d, float s, float row, float m) {
		return smax(lobe(d, s - d.cx(), row - d.cy(), m), lobe(d, s + d.cx(), row - d.cy(), m));
	}

	/** One dome centred on the face (cx 0). */
	private static float dome(Dome d, float s, float row, float m) {
		return lobe(d, s - d.cx(), row - d.cy(), m);
	}

	private static float lobe(Dome d, float ds, float dr, float m) {
		float ay = dr < 0 ? d.ayUp() : d.ayDown();
		float u = ds / d.ax(), v = dr / ay;
		float r2 = u * u + v * v;
		if (!(r2 < 1)) {
			return 0;
		}
		float rp = (float) Math.pow(r2, d.p() / 2);
		return d.height(m) * (float) Math.pow(1 - rp, d.q());
	}

	/** A smooth maximum (the 6-norm, as FigureSurface's): exactly the other where one is 0, a soft valley where two meet. */
	private static float smax(float a, float b) {
		if (a <= 0) {
			return Math.max(0, b);
		}
		if (b <= 0) {
			return a;
		}
		double a6 = Math.pow(a, 6), b6 = Math.pow(b, 6);
		return (float) Math.pow(a6 + b6, 1.0 / 6);
	}

	private static float clamp01(float t) {
		return t < 0 ? 0 : (t > 1 ? 1 : t);
	}

	private static float smooth(float t) {
		t = clamp01(t);
		return t * t * (3 - 2 * t);
	}

	/** 1 at x = 0, easing (cos^2) to 0 at +-reach. */
	private static float bell(float x, float reach) {
		float t = Math.abs(x) / reach;
		if (!(t < 1)) {
			return 0;
		}
		float c = (float) Math.cos(Math.PI / 2 * t);
		return c * c;
	}

	/** Muscle into 0..1 (NaN: the default 0.5). */
	public static float clamp(float m) {
		return Float.isFinite(m) ? Math.max(0, Math.min(1, m)) : 0.5F;
	}
}
