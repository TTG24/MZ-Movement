package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * Collision shapes for the debug figure's bumps, so a cloak (or any {@link ClothSim} cloth) drapes over the bust and
 * seat instead of through them: one sphere per lobe, sized from {@link FigureShape} by sampling its bump field.
 *
 * <p>Per face, the bump field is sampled on a coarse grid and climbed to the taller lobe's peak; the second sphere is
 * the max at least 3 px away from the first peak, which is the other lobe whenever both are on the face (a lobe's
 * support never reaches 3 px from its own peak, and the pair's peaks are 4 px apart). Each sphere's centre sits on
 * the lobe's peak, {@link #DEPTH} px <em>inside</em> the face plane, with radius {@code peak + DEPTH}: its cap then
 * reaches the peak (plus the collider's margin), and because a sphere through a point with radius (peak + depth) is
 * everywhere at or above the lobe's flanks (the dome's flat top and steep flanks fit inside it), every point on the
 * surface or just inside it over the lobe is pushed out to at or outside the surface. The sphere surface only dips
 * below the lobe within ~0.15 px of the peak, and by far less than the check's 0.15 px tolerance.
 *
 * <p><b>Face x maps to local x mirrored.</b> FigureShape's face x runs toward the body's +R axis, which is the
 * wearer's RIGHT ({@link FigureLayer} draws face x toward the body's right, and the part frame has the player's right
 * at -x); the torso-local frame here has -x as the wearer's right, so local x = -face x, on both faces (FigureLayer
 * mirrors once for FRONT and BACK alike, and GarmentPhysics maps the +R corner to face x = +4 on both). Because the
 * two lobes of a pair are mirror images, an exactly centred pair is unaffected by the flip; the flip only shows in
 * the sign of a sideways offset: with seatDx = +0.6 the peaks sit at face x = 2.6 and -1.4, i.e. local x = -2.6 and
 * +1.4. FigureCollidersCheck samples the surface at those shifted peaks to pin the mapping down.
 *
 * <p>The spheres model the bump SHELL only. A point deeper inside the torso than a sphere's centre is on the centre's
 * far side and would be pushed the wrong way, so the caller must also add the body boxes (as ClothCloaks does): they
 * carry every point that deep. The spheres assume the torso matrix is a rigid motion times a uniform scale; the world
 * radius uses the largest column length, so a mildly anisotropic scale still contains the ellipsoid it stands for.
 *
 * <p>Pure Java: static only, no allocation per call (the peak search uses locals only), every input NaN-proofed.
 */
public final class FigureColliders {

	/** Centre depth inside the face plane, px. 0.5 puts every "on or just inside the surface" sample on the outward
	 *  side of the centre (so it is pushed OUT, never deeper in), while keeping the sphere's cross-section near the
	 *  face small. Bigger depths push the cap further past the flat face; smaller ones risk grabbing deep points. */
	private static final float DEPTH = 0.5f;

	/** Peaks of the two lobes of a pair are 4 px apart; a lobe's support never reaches 3 px from its own peak, so
	 *  the second sphere is the max at least this many px from the first peak. */
	private static final float PEAK_MIN_SEP = 3.0f;

	/** A lobe this small (px) does not get a sphere: one clipped off the face edge leaves a sliver not worth a shape. */
	private static final float MIN_PEAK = 0.05f;

	/** Coarse peak-search grid step, px. Fine enough to land on the right lobe (a lobe is still ~95% height 0.6 px
	 *  from its peak) and cheap: 17 x 25 samples per face. */
	private static final float GRID = 0.5f;

	private FigureColliders() {
	}

	/**
	 * Adds up to four spheres (two per face, one per lobe) to {@code col} for a figure's bust and seat bumps.
	 *
	 * @param col       collider receiving the shapes; must have room (the cloak's body boxes already use 7 of 12).
	 * @param torso16   torso frame, 4x4 COLUMN-MAJOR (JOML {@code Matrix4f.get} layout) mapping torso-local PIXELS
	 *                  to world blocks: x across (-x = wearer's right), y down (0 shoulders .. 12 hips),
	 *                  z front-to-back (-z chest, +z back). Non-finite entries add nothing.
	 * @param bust      bust size 0..1 (FigureShape clamps), front face.
	 * @param hips      seat size 0..1, back face.
	 * @param bustDx    bust lobe offsets, px, in face coordinates (FigureShape clamps to +/-6, same for the rest).
	 * @param bustDy
	 * @param bustLift  vertical stretch of the dome, clamped to 0.7..1.3 by FigureShape.
	 * @param seatDx    seat lobe offsets / lift, same conventions on the back face.
	 * @param seatDy
	 * @param seatLift
	 */
	public static void add(ClothColliders col, float[] torso16, float bust, float hips, float bustDx, float bustDy,
			float bustLift, float seatDx, float seatDy, float seatLift) {
		if (torso16 == null || col == null) {
			return;
		}
		// FigureShape clamps sizes to 0..1 itself; NaN-safe pre-check so both-zero (and all-NaN) adds nothing.
		float b = sane(bust);
		float h = sane(hips);
		if (b <= 0.0f && h <= 0.0f) {
			return;
		}
		// A non-finite matrix would poison the sphere centres and radii; add nothing rather than NaN the collider.
		for (int i = 0; i < 16; i++) {
			if (!Float.isFinite(torso16[i])) {
				return;
			}
		}
		float sx = len(torso16, 0);
		float sy = len(torso16, 4);
		float sz = len(torso16, 8);
		float scale = Math.max(sx, Math.max(sy, sz));
		if (!(scale > 1.0e-6f)) {
			return;
		}
		// Seat (back, +z) first, then bust (front, -z): at most two spheres each, four total. bump() picks the
		// face's own offsets internally, so all six bounce along everywhere.
		addFace(col, torso16, scale, FigureShape.Face.BACK, b, h, bustDx, bustDy, bustLift, seatDx, seatDy, seatLift);
		addFace(col, torso16, scale, FigureShape.Face.FRONT, b, h, bustDx, bustDy, bustLift, seatDx, seatDy, seatLift);
	}

	/** Samples one face's bump field, places a sphere on each of its two lobe peaks. No allocation: all search state
	 *  is locals. */
	private static void addFace(ClothColliders col, float[] m, float scale, FigureShape.Face face, float bust,
			float hips, float bdx, float bdy, float blift, float sdx, float sdy, float slift) {
		// Peak A: coarse grid over the whole face, in LOCAL x (face x = -local x; see the class comment).
		float bestA = -1.0f, ax = 0.0f, ay = 0.0f;
		for (float lx = -4.0f; lx <= 4.0001f; lx += GRID) {
			for (float ly = 0.0f; ly <= 12.0001f; ly += GRID) {
				float v = FigureShape.bump(face, -lx, ly, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				if (v > bestA) {
					bestA = v;
					ax = lx;
					ay = ly;
				}
			}
		}
		if (bestA < MIN_PEAK) {
			return; // no lobe on this face at all (size zero, or fully clipped off the face).
		}
		ax = climbX(face, ax, ay, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
		ay = climbY(face, ax, ay, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
		float ha = FigureShape.bump(face, -ax, ay, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
		addSphere(col, m, scale, face, ax, ay, ha);

		// Peak B: the max at least PEAK_MIN_SEP from A - the other lobe whenever both are on the face.
		float bestB = -1.0f, bx = 0.0f, by = 0.0f;
		float sep2 = PEAK_MIN_SEP * PEAK_MIN_SEP;
		for (float lx = -4.0f; lx <= 4.0001f; lx += GRID) {
			for (float ly = 0.0f; ly <= 12.0001f; ly += GRID) {
				float ddx = lx - ax;
				float ddy = ly - ay;
				if (ddx * ddx + ddy * ddy < sep2) {
					continue;
				}
				float v = FigureShape.bump(face, -lx, ly, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				if (v > bestB) {
					bestB = v;
					bx = lx;
					by = ly;
				}
			}
		}
		if (bestB < MIN_PEAK) {
			return; // one lobe clipped off the face entirely; the single sphere above still covers what is left.
		}
		bx = climbX(face, bx, by, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
		by = climbY(face, bx, by, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
		float hb = FigureShape.bump(face, -bx, by, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
		addSphere(col, m, scale, face, bx, by, hb);
	}

	/** Scalar coordinate descent on local x, shrinking steps 0.25 -> 0.03 px. Returns the refined x. */
	private static float climbX(FigureShape.Face face, float x, float y, float bust, float hips, float bdx, float bdy,
			float blift, float sdx, float sdy, float slift) {
		float best = FigureShape.bump(face, -x, y, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
		for (float step = 0.25f; step >= 0.03f; step *= 0.5f) {
			boolean improved = true;
			while (improved) {
				improved = false;
				float up = FigureShape.bump(face, -(x + step), y, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				float dn = FigureShape.bump(face, -(x - step), y, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				if (up > best) {
					best = up;
					x += step;
					improved = true;
				} else if (dn > best) {
					best = dn;
					x -= step;
					improved = true;
				}
			}
		}
		return x;
	}

	/** Same descent on the row axis; call after {@link #climbX} so x is already refined. Returns the refined y. */
	private static float climbY(FigureShape.Face face, float x, float y, float bust, float hips, float bdx, float bdy,
			float blift, float sdx, float sdy, float slift) {
		float best = FigureShape.bump(face, -x, y, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
		for (float step = 0.25f; step >= 0.03f; step *= 0.5f) {
			boolean improved = true;
			while (improved) {
				improved = false;
				float up = FigureShape.bump(face, -x, y + step, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				float dn = FigureShape.bump(face, -x, y - step, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				if (up > best) {
					best = up;
					y += step;
					improved = true;
				} else if (dn > best) {
					best = dn;
					y -= step;
					improved = true;
				}
			}
		}
		return y;
	}

	/** One lobe sphere: centre on the peak, DEPTH inside the face plane, radius peak + DEPTH, transformed to world. */
	/** A sphere on the upper thigh's back where the seat is carried down (FigureSurface.seatOnLeg): same world-space
	 * placement as the face spheres, peak = the seat height at that thigh row, so a cloak cannot cross it. */
	public static void addThigh(ClothColliders col, float[] m, float lx, float ly, float cz, float peak) {
		if (m == null || col == null || !(peak > 0.0f)) {
			return;
		}
		float scale = Math.max(len(m, 0), Math.max(len(m, 4), len(m, 8)));
		if (!(scale > 1.0e-6f)) {
			return;
		}
		col.addSphere(m[12] + m[0] * lx + m[4] * ly + m[8] * cz, m[13] + m[1] * lx + m[5] * ly + m[9] * cz,
			m[14] + m[2] * lx + m[6] * ly + m[10] * cz, (peak + DEPTH) * scale);
	}

	private static void addSphere(ClothColliders col, float[] m, float scale, FigureShape.Face face, float lx,
			float ly, float peak) {
		float cz = face == FigureShape.Face.BACK ? 2.0f - DEPTH : -2.0f + DEPTH;
		col.addSphere(m[12] + m[0] * lx + m[4] * ly + m[8] * cz, m[13] + m[1] * lx + m[5] * ly + m[9] * cz,
				m[14] + m[2] * lx + m[6] * ly + m[10] * cz, (peak + DEPTH) * scale);
	}

	private static float len(float[] m, int o) {
		float x = m[o];
		float y = m[o + 1];
		float z = m[o + 2];
		return (float) Math.sqrt(x * x + y * y + z * z);
	}

	private static float sane(float v) {
		if (Float.isNaN(v)) {
			return 0.0f;
		}
		return v < 0.0f ? 0.0f : (v > 1.0f ? 1.0f : v);
	}
}