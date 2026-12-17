package com.mzcod.tacticalmovement.client.cutscene.body;

import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;

/**
 * The hip seam: where the torso's sealed bottom ring meets the legs' sealed top rings, the two meshes' seam-row normals
 * are averaged with each other's, so the shading runs across the join instead of breaking at it. The torso's 8-wide
 * bottom tiles the two 4-wide legs' tops exactly (BodyProfile's leg profile: outer corners as the torso's, inner ones
 * sharp at row 0, sockets +-FigureSurface.LEG_OFFSET hip widths), so every torso bottom-ring point at local (x, z) has
 * its counterpart on the leg under it -- the right leg's (x - legOffsetPx, z) for x >= 0, the left leg's
 * (x + legOffsetPx, z) for x < 0 (reflected again when this draw mirrors the left leg, old skins and the armour
 * layout). The nearest leg ring point within a fraction of a pixel is that counterpart; the two normals are averaged
 * and normalised into BOTH meshes' seam rows, so the torso's last row and the legs' first row shade as one surface.
 *
 * Pure part-local work (no pose, no allocation per frame): redone only when a mesh is rebuilt -- PartMesh.build
 * re-smooths every normal, undoing the seam -- watched through PartMesh.builds. Draw is single-threaded, and one draw
 * sticks to one detail level and one set of figure heights, so one cached triple of meshes is enough.
 */
public final class HipSeam {
	private HipSeam() {
	}

	/** How far (pixels) a torso bottom-ring point's nearest leg ring point may be to be averaged with it: the rings are
	 * gridded at the same spacing and the seam's corners round the same, but the torso's corners are rounded where the
	 * legs' inner ones are sharp (and the seat's heights push the two rings slightly differently), so counterparts can
	 * miss by a little. */
	private static final float MATCH = 0.3F;

	/** The meshes averaged last, and the builds each was at then. */
	private static PartMesh lastTorso, lastLegR, lastLegL;
	private static int lastBuildsT = -1, lastBuildsR = -1, lastBuildsL = -1;

	/** Scratch: the seam rows' normals as built (the torso's last row, each leg's row 0), and each torso point's matched
	 * leg ring point (-1: none) and which leg it matched. */
	private static float[] tN = new float[0], rN = new float[0], lN = new float[0];
	private static int[] match = new int[0];
	private static PartMesh[] matchLeg = new PartMesh[0];

	public static void apply(PartMesh torso, PartMesh legR, PartMesh legL, float legOffsetPx, boolean leftMirrored) {
		if (torso == lastTorso && legR == lastLegR && legL == lastLegL && torso.builds == lastBuildsT && legR.builds == lastBuildsR
			&& legL.builds == lastBuildsL) {
			return;
		}
		lastTorso = torso;
		lastLegR = legR;
		lastLegL = legL;
		lastBuildsT = torso.builds;
		lastBuildsR = legR.builds;
		lastBuildsL = legL.builds;
		if (torso.rows() < 2 || legR.rows() < 1 || legL.rows() < 1 || !(legOffsetPx >= 0F) || !Float.isFinite(legOffsetPx)) {
			return;
		}
		average(torso, legR, legL, legOffsetPx, leftMirrored);
	}

	private static void average(PartMesh torso, PartMesh legR, PartMesh legL, float off, boolean mirrored) {
		int tr = torso.ringSize(), rr = legR.ringSize(), lr = legL.ringSize();
		int tBase = (torso.rows() - 1) * tr;
		if (tN.length < tr * 3) {
			tN = new float[tr * 3];
			match = new int[tr];
			matchLeg = new PartMesh[tr];
		}
		if (rN.length < rr * 3) {
			rN = new float[rr * 3];
		}
		if (lN.length < lr * 3) {
			lN = new float[lr * 3];
		}
		// the seam rows' raw normals as built, and each torso bottom point's counterpart on the leg under it
		for (int k = 0; k < tr; k++) {
			int i = tBase + k;
			tN[k * 3] = torso.nx(i);
			tN[k * 3 + 1] = torso.ny(i);
			tN[k * 3 + 2] = torso.nz(i);
			float x = torso.x(i), z = torso.z(i);
			boolean right = x >= 0F;
			PartMesh leg = right ? legR : legL;
			int ring = right ? rr : lr;
			float lx = right ? x - off : x + off;
			int best = -1;
			float bd = MATCH * MATCH;
			for (int j = 0; j < ring; j++) {
				float dx = leg.x(j) - lx, dz = leg.z(j) - z;
				float d2 = dx * dx + dz * dz;
				if (d2 < bd) {
					bd = d2;
					best = j;
				}
			}
			match[k] = best;
			matchLeg[k] = leg;
		}
		for (int k = 0; k < rr; k++) {
			rN[k * 3] = legR.nx(k);
			rN[k * 3 + 1] = legR.ny(k);
			rN[k * 3 + 2] = legR.nz(k);
		}
		for (int k = 0; k < lr; k++) {
			lN[k * 3] = legL.nx(k);
			lN[k * 3 + 1] = legL.ny(k);
			lN[k * 3 + 2] = legL.nz(k);
		}
		// each leg seam point averaged with every torso point matched to it, the average into both meshes
		for (int leg = 0; leg < 2; leg++) {
			PartMesh lm = leg == 0 ? legR : legL;
			float[] own = leg == 0 ? rN : lN;
			int ring = leg == 0 ? rr : lr;
			// a mirrored left leg is a right-leg mesh drawn reflected: its local +x faces the body's LEFT, so its
			// normal's x runs against the torso's (the positions already account for it in the match above)
			boolean flip = leg == 1 && mirrored;
			for (int j = 0; j < ring; j++) {
				float sx = own[j * 3], sy = own[j * 3 + 1], sz = own[j * 3 + 2];
				int n = 1;
				for (int k = 0; k < tr; k++) {
					if (match[k] == j && matchLeg[k] == lm) {
						sx += tN[k * 3];
						sy += tN[k * 3 + 1];
						sz += tN[k * 3 + 2];
						n++;
					}
				}
				if (n == 1) {
					continue; // no torso point on this leg's seam point: its own normal stands
				}
				float l = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
				if (!(l > 1e-6F)) {
					continue;
				}
				sx /= l;
				sy /= l;
				sz /= l;
				lm.setNormal(j, flip ? -sx : sx, sy, sz);
				for (int k = 0; k < tr; k++) {
					if (match[k] == j && matchLeg[k] == lm) {
						torso.setNormal(tBase + k, sx, sy, sz);
					}
				}
			}
		}
	}
}
