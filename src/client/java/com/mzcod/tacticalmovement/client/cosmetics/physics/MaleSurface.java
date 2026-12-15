package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The male body's muscle as heights on its parts' surfaces (PartMesh.Heights), the male counterpart of FigureSurface: on the
 * torso two pectoral plates and a low abdominal plane on the front, the upper back (lats, the shoulder blades) and two
 * small glutes on the back; on the legs the quads in front, the glutes carried on down from the torso and the calves behind;
 * on the arms the biceps in front and the triceps behind. Every one is a flat-topped dome measured ALONG the surface (s:
 * pixels round the part from a face's centre; row: pixels down), pushed straight out of the profile's cross-section as the
 * figure's are, so the rows never move and the surface cannot fold.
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

	// The torso's front: the pectorals (broad, flat plates with a defined lower edge: a short slope below) and the abdominals
	// (a low plane down the middle, fading before the torso's bottom so the legs' tops still meet a plain ring)
	static final Dome PECS = new Dome(1.95F, 3.3F, 2.45F, 2.6F, 1.9F, 0.3F, 0.55F, 2.6F, 1.3F);
	static final Dome ABS = new Dome(0, 8.2F, 1.9F, 2.4F, 2.6F, 0.1F, 0.22F, 3.6F, 1.3F);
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

	/** The torso's front at s (pixels round from the front's centre) and row. */
	public static float chest(float s, float row, float m) {
		if (!Float.isFinite(s) || !Float.isFinite(row)) {
			return 0;
		}
		float mm = clamp(m);
		return smax(pair(PECS, s, row, mm), dome(ABS, s, row, mm));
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
		float h = 0;
		for (Dome d : new Dome[] {PECS, ABS, UPPER_BACK, GLUTES, QUADS, CALVES, BICEPS, TRICEPS}) {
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

	/** Muscle into 0..1 (NaN: the default 0.5). */
	public static float clamp(float m) {
		return Float.isFinite(m) ? Math.max(0, Math.min(1, m)) : 0.5F;
	}
}
