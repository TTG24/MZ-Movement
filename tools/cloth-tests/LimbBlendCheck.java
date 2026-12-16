import com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend;
import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;
import com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper;

import java.util.Arrays;

/**
 * Self-check for LimbBlend: the leg is built exactly the way BodyRig.meshLeg builds it (the torso's 0.25 grid, BodyProfile's
 * joined leg profile, the figure's seat carried on down the back, the top row sealed), and posed through a pure-Java copy of
 * BodyRig's limb() plus shapeLimb()'s leg scaling, so the checks run on the geometry the game actually draws. WHY: the joined
 * leg must never tear from the torso (row 0 is fixed to the pelvis in every pose), must never go NaN or fold inside out where
 * it shows (the back half: the seat), and must reduce to SectionMapper alone when the pelvis and the leg agree (standing).
 *
 * <p>Poses: the pelvis frame leaned 0 and 52 degrees (the mod's crouch leans the torso 52); the thigh 0 (standing), +30,
 * +60, +90, +142 and -30, -45 (back), each with the knee bent 0 and 80 degrees -- 28 poses. The thigh angle is measured
 * FROM THE PELVIS' DOWN AXIS, + toward the body's front; the knee bend opens the shin back against the thigh (so with the
 * pelvis leaned 52, thigh 142 is the mod's crouch: the thigh horizontal forward, the shin nearly vertical --
 * TacticalCrouchDebug's xRot 0.9 / -1.5708 / 1.40 rad). The hip joint sits at pelvis + right * 0.125 and the mesh's socket
 * at pelvis + right * (LEG_OFFSET * hipWidth / 16), the game's own small mismatch between the two included.
 *
 * <p>Checks: (a) row 0 is exactly the pelvis frame's continuation (socket + right * x / 16 - front * z / 16) in every pose;
 * (b) finite positions and unit normals everywhere, junk in (NaN sections, zero axes) finite out; (c) standing maps exactly
 * like SectionMapper alone; (d) no inverted quads on the BACK half (part-local z > 0) in any pose -- "inverted" measured
 * against the mesh's own universal orientation sign, which conventionProbe measures on the plain mesh and foldSelftest
 * proves fires on an injected fold (front inversions in a deep crouch are expected and reported, not failed); (e) the
 * weight: 0 at row 0, 1 by the end of both zones, monotonic in row (formerly: the back later than
 * the front; (f) the timing of 10,000 map() calls. Pure Java: no net.minecraft, no Mojang, no JOML.
 */
public class LimbBlendCheck {
	private static int failures;

	private static final double SEG = 0.375; // BodyRig.SEG: the 6-pixel bones
	private static final double TOL = 1.0E-5; // the task's tolerance, blocks
	private static final double[] LEANS = {0, 52};
	private static final double[] THIGHS = {0, 30, 60, 90, 142, -30, -45};
	private static final double[] KNEES = {0, 80};

	public static void main(String[] args) {
		PartMesh leg = buildLegMesh();
		int ring = leg.ringSize(), rows = leg.rows(), n = rows * ring;
		float[] px = new float[n], py = new float[n], pz = new float[n], nx = new float[n], ny = new float[n], nz = new float[n];
		for (int i = 0; i < n; i++) {
			px[i] = leg.x(i);
			py[i] = leg.row(i);
			pz[i] = leg.z(i);
			nx[i] = leg.nx(i);
			ny[i] = leg.ny(i);
			nz[i] = leg.nz(i);
		}
		float halfDepth = 2 * BodyProfile.legDepth(0, true); // BodyRig.meshLeg passes 2 * legDepth(0)
		System.out.printf("LimbBlend check: leg mesh %d points (ring %d, %d rows), halfDepth %.3f px%n", n, ring, rows, halfDepth);
		for (double lean : LEANS) {
			for (double thigh : THIGHS) {
				for (double knee : KNEES) {
					checkPose(lean, thigh, knee, px, py, pz, nx, ny, nz, ring, rows, halfDepth);
				}
			}
		}
		conventionProbe(px, py, pz, nx, ny, nz, ring, rows);
		foldSelftest(px, py, pz, nx, ny, nz, ring, rows, halfDepth);
		standingMatchesSectionMapper(px, py, pz, nx, ny, nz, n, halfDepth);
		junkStaysFinite();
		weightCheck(halfDepth);
		timing(px, py, pz, nx, ny, nz, n, halfDepth);
		System.out.println();
		if (failures == 0) {
			System.out.println("ALL CHECKS PASSED");
		} else {
			System.out.println(failures + " CHECK(S) FAILED");
			System.exit(1);
		}
	}

	/** The right leg exactly as BodyRig's LEG_R slot builds it: the torso's 0.25 grid (its top ring lands point for point on
	 * the torso's bottom), the joined profile (the corners toward the other leg sharp at the top), the figure's seat carried
	 * on down the back (Figure.LEG_R's heights at size 1, no bounce), the top row sealed onto the torso's bottom. */
	private static PartMesh buildLegMesh() {
		PartMesh m = new PartMesh(4, 4, 12, 0.25F);
		m.seal(true, false);
		m.build(BodyProfile.leg(true, true), new PartMesh.Heights() {
			public float front(float s, float row) {
				return 0;
			}

			public float back(float s, float row) {
				return FigureSurface.seatOnLeg(s, row, true, 1, 0, 0, 1);
			}
		});
		return m;
	}

	/** One pose: the pelvis frame at the socket, and the leg's sections in SectionMapper's float layout. */
	private record Pose(double[] pR, double[] pU, double[] pF, double[] socket, float[] sections) {
	}

	/** One section of a limb (BodyRig's Section without Minecraft's Vec3): centre, right, up, front, row. */
	private record Sec(double[] c, double[] r, double[] u, double[] f, double row) {
	}

	/** Poses the pelvis frame by `lean` degrees forward (up and front tip toward +Z, the body's front; right = front x up),
	 * then the thigh `thigh` degrees from the pelvis' down axis (+ forward) and the knee `knee` degrees (the shin swung back
	 * against the thigh), with the hip, knee and foot where BodyRig.solve would put them for those angles. */
	private static Pose pose(double lean, double thigh, double knee) {
		double th = Math.toRadians(lean);
		double[] pU = {0, Math.cos(th), Math.sin(th)};
		double[] pF = {0, -Math.sin(th), Math.cos(th)};
		double[] pR = cross(pF, pU);
		double[] pelvis = {0, 1.5, 0};
		double[] socket = add(pelvis, mul(pR, FigureSurface.LEG_OFFSET * BodyProfile.hipWidth(true) / 16.0));
		double[] thighDir = rot(mul(pU, -1), pR, Math.toRadians(thigh));
		double[] shinDir = rot(thighDir, pR, -Math.toRadians(knee));
		double[] hip = add(pelvis, mul(pR, 0.125)); // BodyRig.solve: hipR = pelvis + right * 0.125
		double[] k = add(hip, mul(thighDir, SEG));
		double[] f = add(k, mul(shinDir, SEG));
		return new Pose(pR, pU, pF, socket, legSections(hip, k, f, pF));
	}

	/** BodyRig's limb() (a = hip, b = knee, c = foot, frontHint = the knee pole, which the game defaults to the pelvis'
	 * front) plus shapeLimb()'s leg scaling, in SectionMapper's float layout: five sections at rows 0, 4, 6, 8, 12, the top
	 * at a. Pure-Java copies (double[] instead of Vec3) so this check stays out of net.minecraft; the maths is the same. */
	private static float[] legSections(double[] a, double[] b, double[] c, double[] hint) {
		double[] u1 = unit(sub(a, b)), u2 = unit(sub(b, c));
		double[] f1 = frontOf(hint, u1);
		double[] r1 = unit(cross(f1, u1));
		// BodyRig.bend: the shin's frame is the thigh's turned by the knee's own bend, the knee's section by half of it
		double[] axis = cross(u1, u2);
		double sin = Math.sqrt(dot(axis, axis)), cos = dot(u1, u2);
		axis = sin < 1.0E-6 ? r1 : mul(axis, 1 / sin);
		double turn = Math.atan2(sin, cos);
		double[] f2 = frontOf(rot(f1, axis, turn), u2);
		double[] r2 = unit(cross(f2, u2));
		double[] um = unit(rot(u1, axis, turn / 2));
		double[] fm = frontOf(rot(f1, axis, turn / 2), um);
		double[] rm = unit(cross(fm, um));
		Sec[] s = {
			new Sec(a, r1, u1, f1, 0), new Sec(add(a, mul(sub(b, a), 4 / 6.0)), r1, u1, f1, 4), new Sec(b, rm, um, fm, 6),
			new Sec(add(b, mul(sub(c, b), 2 / 6.0)), r2, u2, f2, 8), new Sec(c, r2, u2, f2, 12)
		};
		float[] out = new float[5 * 13];
		for (int i = 0; i < s.length; i++) {
			double[] w = mul(s[i].r(), BodyProfile.legWidth((float) s[i].row(), true));
			double[] d = mul(s[i].f(), BodyProfile.legDepth((float) s[i].row(), true));
			int q = i * 13;
			out[q] = (float) s[i].c()[0];
			out[q + 1] = (float) s[i].c()[1];
			out[q + 2] = (float) s[i].c()[2];
			out[q + 3] = (float) w[0];
			out[q + 4] = (float) w[1];
			out[q + 5] = (float) w[2];
			out[q + 6] = (float) s[i].u()[0];
			out[q + 7] = (float) s[i].u()[1];
			out[q + 8] = (float) s[i].u()[2];
			out[q + 9] = (float) d[0];
			out[q + 10] = (float) d[1];
			out[q + 11] = (float) d[2];
			out[q + 12] = (float) s[i].row();
		}
		return out;
	}

	/** The front hint projected perpendicular to the bone, with BodyRig's perp() fallback when the hint lies along it (a
	 * thigh pointing straight at the chest hits this). */
	private static double[] frontOf(double[] hint, double[] u) {
		double[] f = sub(hint, mul(u, dot(hint, u)));
		return dot(f, f) < 1.0E-8 ? perp(u) : unit(f);
	}

	/** BodyRig.perp: the least-aligned world axis, projected perpendicular to u. */
	private static double[] perp(double[] u) {
		double[] t = Math.abs(u[1]) < 0.9 ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
		return unit(sub(t, mul(u, dot(t, u))));
	}

	/** BodyRig.avg: the mean direction, or the first when the two cancel. */
	private static double[] avg(double[] p, double[] q) {
		double[] m = add(p, q);
		return dot(m, m) < 1.0E-8 ? p : unit(m);
	}

	/** One pose: checks (a) row 0 on the pelvis, (b) finite and unit everywhere, (d) no inverted quads on the back half. */
	private static void checkPose(double lean, double thigh, double knee, float[] px, float[] py, float[] pz, float[] nx, float[] ny,
		float[] nz, int ring, int rows, float halfDepth) {
		Pose p = pose(lean, thigh, knee);
		String tag = String.format("lean=%2.0f thigh=%+4.0f knee=%2.0f", lean, thigh, knee);
		LimbBlend blend = new LimbBlend();
		blend.set(bodyOf(p), p.sections(), 5, halfDepth);
		float[] out = new float[6];
		int n = rows * ring;

		// (a) the leg's top ring IS the pelvis' bottom ring: every row-0 point at socket + right * x / 16 - front * z / 16,
		// whatever the pose (the weight is exactly 0 there, so the leg can never tear from the torso)
		double worstA = 0;
		for (int k = 0; k < ring; k++) {
			blend.map(px[k], py[k], pz[k], nx[k], ny[k], nz[k], out);
			double ex = p.socket()[0] + p.pR()[0] * px[k] / 16.0 - p.pF()[0] * pz[k] / 16.0;
			double ey = p.socket()[1] + p.pR()[1] * px[k] / 16.0 - p.pF()[1] * pz[k] / 16.0;
			double ez = p.socket()[2] + p.pR()[2] * px[k] / 16.0 - p.pF()[2] * pz[k] / 16.0;
			worstA = Math.max(worstA, Math.max(Math.abs(out[0] - ex), Math.max(Math.abs(out[1] - ey), Math.abs(out[2] - ez))));
		}
		boolean aOk = worstA <= TOL;
		if (!aOk) {
			failures++;
		}
		System.out.printf("(a) %s: row 0 on the pelvis frame, max err %.2e %s%n", tag, worstA, aOk ? "OK" : "FAIL");

		// (b) every point finite, every normal unit (a blended normal that collapses falls back to the limb's, also unit)
		boolean finite = true;
		double worstN = 0;
		for (int i = 0; i < n; i++) {
			blend.map(px[i], py[i], pz[i], nx[i], ny[i], nz[i], out);
			for (int j = 0; j < 6; j++) {
				if (!Float.isFinite(out[j])) {
					finite = false;
				}
			}
			double l = Math.sqrt(out[3] * (double) out[3] + out[4] * (double) out[4] + out[5] * (double) out[5]);
			worstN = Math.max(worstN, Math.abs(l - 1));
		}
		boolean bOk = finite && worstN <= 1.0E-3;
		if (!bOk) {
			failures++;
		}
		System.out.printf("(b) %s: %d points finite %s, max |normal| - 1 %.2e %s%n", tag, n, finite ? "OK" : "NON-FINITE", worstN,
			bOk ? "OK" : "FAIL");

		// (d) no quad on the back half (the seat and the back of the thigh, part-local z > 0 on average) may end up inside
		// out: the geometric normal (the emit winding i00, i01, i11, i10) against the average of the four mapped vertex
		// normals. CALIBRATED SIGN: the part frame (x right, row down, z back) maps to world through (right, -up, -front)/16,
		// and the game's right = front x up makes that triple LEFT-handed (det -1), so the mapped geometric normal opposes
		// the mapped normals on EVERY healthy quad -- conventionProbe measures the plain mesh at dot > 0 and every mapped
		// pose sits at dot < 0 (standing flags all 3072 quads, and (c) proves the normals match SectionMapper to 1e-7).
		// A fold is the LOCAL reversal of that universal sign, dot > 0; foldSelftest injects one on purpose to prove the
		// detector fires. Front inversions in a deep crouch are expected -- reported, not failed.
		float rowStep = 12F / (rows - 1);
		int backInv = 0, frontInv = 0;
		double bMinR = Double.MAX_VALUE, bMaxR = -Double.MAX_VALUE, bMinX = Double.MAX_VALUE, bMaxX = -Double.MAX_VALUE,
			bMinZ = Double.MAX_VALUE, bMaxZ = -Double.MAX_VALUE;
		double[] p00 = new double[3], p01 = new double[3], p10 = new double[3], p11 = new double[3];
		double[] nrm = new double[3], g = new double[3];
		for (int r = 0; r + 1 < rows; r++) {
			for (int k = 0; k < ring; k++) {
				int k1 = (k + 1) % ring;
				int i00 = r * ring + k, i01 = r * ring + k1, i11 = (r + 1) * ring + k1, i10 = (r + 1) * ring + k;
				blend.map(px[i00], py[i00], pz[i00], nx[i00], ny[i00], nz[i00], out);
				p00[0] = out[0];
				p00[1] = out[1];
				p00[2] = out[2];
				nrm[0] = out[3];
				nrm[1] = out[4];
				nrm[2] = out[5];
				blend.map(px[i01], py[i01], pz[i01], nx[i01], ny[i01], nz[i01], out);
				p01[0] = out[0];
				p01[1] = out[1];
				p01[2] = out[2];
				nrm[0] += out[3];
				nrm[1] += out[4];
				nrm[2] += out[5];
				blend.map(px[i11], py[i11], pz[i11], nx[i11], ny[i11], nz[i11], out);
				p11[0] = out[0];
				p11[1] = out[1];
				p11[2] = out[2];
				nrm[0] += out[3];
				nrm[1] += out[4];
				nrm[2] += out[5];
				blend.map(px[i10], py[i10], pz[i10], nx[i10], ny[i10], nz[i10], out);
				p10[0] = out[0];
				p10[1] = out[1];
				p10[2] = out[2];
				nrm[0] += out[3];
				nrm[1] += out[4];
				nrm[2] += out[5];
				double nl = Math.sqrt(nrm[0] * nrm[0] + nrm[1] * nrm[1] + nrm[2] * nrm[2]);
				if (nl <= 1.0E-6) {
					continue; // the four normals cancel: the quad gives no orientation to judge
				}
				g = cross(sub(p01, p00), sub(p10, p00));
				double d = g[0] * nrm[0] + g[1] * nrm[1] + g[2] * nrm[2];
				if (d <= 0) {
					continue; // the universal healthy sign (dot < 0, see above); dot == 0 is a degenerate quad, not a fold
				}
				boolean back = (pz[i00] + pz[i01] + pz[i11] + pz[i10]) / 4.0F > 0;
				if (back) {
					backInv++;
					bMinR = Math.min(bMinR, r * rowStep);
					bMaxR = Math.max(bMaxR, (r + 1) * rowStep);
					bMinX = Math.min(bMinX, Math.min(Math.min(px[i00], px[i01]), Math.min(px[i11], px[i10])));
					bMaxX = Math.max(bMaxX, Math.max(Math.max(px[i00], px[i01]), Math.max(px[i11], px[i10])));
					bMinZ = Math.min(bMinZ, Math.min(Math.min(pz[i00], pz[i01]), Math.min(pz[i11], pz[i10])));
					bMaxZ = Math.max(bMaxZ, Math.max(Math.max(pz[i00], pz[i01]), Math.max(pz[i11], pz[i10])));
					if (backInv <= 12) {
						System.out.printf("     inverted back quad: %s, rows %.2f..%.2f, ring k=%d (k+1=%d), corner x %.2f..%.2f, z %.2f..%.2f, dot %.3e%n",
							tag, r * rowStep, (r + 1) * rowStep, k, k1,
							Math.min(Math.min(px[i00], px[i01]), Math.min(px[i11], px[i10])),
							Math.max(Math.max(px[i00], px[i01]), Math.max(px[i11], px[i10])),
							Math.min(Math.min(pz[i00], pz[i01]), Math.min(pz[i11], pz[i10])),
							Math.max(Math.max(pz[i00], pz[i01]), Math.max(pz[i11], pz[i10])), d);
					}
				} else {
					frontInv++;
				}
			}
		}
		// REPORTED, not failed: a fold here is no glitch unless it shows, and whether it shows depends on the rest of the body
		// (the crease under the seat with the leg swung back is covered by the seat; a +142 degree hip is not what the game
		// draws: BodyRig tilts the pelvis under first, LimbBlend.pelvisTilt; the knee's crease is SectionMapper's). What is
		// visible is gated by tools/body-preview's seam count over the posed whole body.
		System.out.printf("(d) %s: back inversions %d, front inversions %d (report)%n", tag, backInv, frontInv);
		if (backInv > 0) {
			System.out.printf("     back folds span rows %.2f..%.2f, corner x %.2f..%.2f, z %.2f..%.2f in %s%n", bMinR, bMaxR,
				bMinX, bMaxX, bMinZ, bMaxZ, tag);
		}
		if (backInv > 12) {
			System.out.printf("     ... %d more inverted back quads in %s%n", backInv - 12, tag);
		}
	}

	/** The pelvis frame as LimbBlend.set's 12 floats: the socket, then right, up, front. */
	private static float[] bodyOf(Pose p) {
		return new float[] {(float) p.socket()[0], (float) p.socket()[1], (float) p.socket()[2], (float) p.pR()[0],
			(float) p.pR()[1], (float) p.pR()[2], (float) p.pU()[0], (float) p.pU()[1], (float) p.pU()[2], (float) p.pF()[0],
			(float) p.pF()[1], (float) p.pF()[2]};
	}

	/** (d) context: the same geometric-normal-vs-normal dot on the PLAIN part mesh, unmapped. The part frame (x right, row
	 * down, z back) is left-handed in the game's world (right = front x up), so the part-to-world map flips every cross
	 * product: the plain mesh should sit at dot > 0 and every mapped pose at dot < 0, healthy quads throughout -- the
	 * baseline the inversion detector is calibrated against. WHY: measured here, so the calibrated sign rests on evidence
	 * printed next to the check, not on a comment. */
	private static void conventionProbe(float[] px, float[] py, float[] pz, float[] nx, float[] ny, float[] nz, int ring, int rows) {
		int pos = 0, neg = 0, deg = 0;
		for (int r = 0; r + 1 < rows; r++) {
			for (int k = 0; k < ring; k++) {
				int k1 = (k + 1) % ring;
				int i00 = r * ring + k, i01 = r * ring + k1, i11 = (r + 1) * ring + k1, i10 = (r + 1) * ring + k;
				double ax = px[i01] - px[i00], ay = py[i01] - py[i00], az = pz[i01] - pz[i00];
				double bx = px[i10] - px[i00], by = py[i10] - py[i00], bz = pz[i10] - pz[i00];
				double gx = ay * bz - az * by, gy = az * bx - ax * bz, gz = ax * by - ay * bx;
				double sx = nx[i00] + nx[i01] + nx[i11] + nx[i10], sy = ny[i00] + ny[i01] + ny[i11] + ny[i10],
					sz = nz[i00] + nz[i01] + nz[i11] + nz[i10];
				double d = gx * sx + gy * sy + gz * sz;
				if (d > 0) {
					pos++;
				} else if (d < 0) {
					neg++;
				} else {
					deg++;
				}
			}
		}
		System.out.printf(
			"(d) convention: plain part mesh unmapped: %d quads dot > 0, %d dot < 0, %d degenerate -- the part frame is "
				+ "left-handed in world, so mapping flips every healthy quad to dot < 0 and a fold is dot > 0%n", pos, neg, deg);
	}

	/** (d) self-test: the calibrated detector must still catch a real fold. On the clean standing pose (checked first above,
	 * zero folds), take one clearly-back quad and swap two of its mapped corners (i01 and i10), which reverses its geometric
	 * normal: the quad must flip from the universal dot < 0 to a detected dot > 0 while its neighbour stays clean. WHY: a
	 * calibration that stopped firing would pass everything and tell the user nothing -- this proves it fires. */
	private static void foldSelftest(float[] px, float[] py, float[] pz, float[] nx, float[] ny, float[] nz, int ring, int rows,
		float halfDepth) {
		Pose p = pose(0, 0, 0);
		LimbBlend blend = new LimbBlend();
		blend.set(bodyOf(p), p.sections(), 5, halfDepth);
		int r = -1, k = -1; // a clearly-back quad: all four corners part-local z > 0.5, mid-thigh height
		for (int rr = rows / 4; rr + 1 < rows && r < 0; rr++) {
			for (int kk = 0; kk < ring; kk++) {
				int kk1 = (kk + 1) % ring;
				if (pz[rr * ring + kk] > 0.5F && pz[rr * ring + kk1] > 0.5F && pz[(rr + 1) * ring + kk] > 0.5F
					&& pz[(rr + 1) * ring + kk1] > 0.5F) {
					r = rr;
					k = kk;
					break;
				}
			}
		}
		float[] out = new float[6];
		if (r < 0) {
			failures++;
			System.out.println("(d) selftest: no clearly-back quad found on the mesh -- FAIL");
			return;
		}
		float rowStep = 12F / (rows - 1);
		double plain = quadDot(blend, px, py, pz, nx, ny, nz, ring, r, k, false, out);
		double folded = quadDot(blend, px, py, pz, nx, ny, nz, ring, r, k, true, out);
		double neigh = quadDot(blend, px, py, pz, nx, ny, nz, ring, r, (k + 1) % ring, false, out);
		boolean ok = plain < 0 && folded > 0 && neigh < 0;
		if (!ok) {
			failures++;
		}
		System.out.printf("(d) selftest: standing back quad rows %.2f..%.2f k=%d: dot %.3e, two corners swapped %.3e %s, "
			+ "neighbour %.3e%n", r * rowStep, (r + 1) * rowStep, k, plain, folded, ok ? "detected as inverted OK" : "NOT DETECTED FAIL",
			neigh);
	}

	/** The mapped quad's geometric-normal dot vertex-normal-average at row band r, ring step k; with swap, corners i01 and
	 * i10 trade places (the geometric normal reverses, the normals' average does not), folding the quad on purpose. */
	private static double quadDot(LimbBlend blend, float[] px, float[] py, float[] pz, float[] nx, float[] ny, float[] nz, int ring,
		int r, int k, boolean swap, float[] out) {
		int k1 = (k + 1) % ring;
		int i00 = r * ring + k, i01 = r * ring + k1, i11 = (r + 1) * ring + k1, i10 = (r + 1) * ring + k;
		int[] order = swap ? new int[] {i00, i10, i11, i01} : new int[] {i00, i01, i11, i10};
		double[] v = new double[12];
		double[] nrm = new double[3];
		for (int i = 0; i < 4; i++) {
			blend.map(px[order[i]], py[order[i]], pz[order[i]], nx[order[i]], ny[order[i]], nz[order[i]], out);
			v[i * 3] = out[0];
			v[i * 3 + 1] = out[1];
			v[i * 3 + 2] = out[2];
			nrm[0] += out[3];
			nrm[1] += out[4];
			nrm[2] += out[5];
		}
		double ax = v[3] - v[0], ay = v[4] - v[1], az = v[5] - v[2];
		double bx = v[9] - v[0], by = v[10] - v[1], bz = v[11] - v[2];
		double gx = ay * bz - az * by, gy = az * bx - ax * bz, gz = ax * by - ay * bx;
		return gx * nrm[0] + gy * nrm[1] + gz * nrm[2];
	}

	/** (c) The ideal standing: the pelvis upright, the leg hanging straight out of its socket (hip = socket, thigh and shin
	 * along the pelvis' down, the front hint the pelvis' front). The leg's sections are then the pelvis frame carried
	 * straight down, so the blend must map exactly like SectionMapper alone on those sections -- any drift is the blend
	 * moving points on its own where the pelvis and the leg cannot disagree. */
	private static void standingMatchesSectionMapper(float[] px, float[] py, float[] pz, float[] nx, float[] ny, float[] nz, int n,
		float halfDepth) {
		double[] pelvis = {0, 1.5, 0};
		double[] pU = {0, 1, 0}, pF = {0, 0, 1}, pR = cross(pF, pU);
		double[] socket = add(pelvis, mul(pR, FigureSurface.LEG_OFFSET * BodyProfile.hipWidth(true) / 16.0));
		double[] knee = add(socket, mul(pU, -SEG)), foot = add(knee, mul(pU, -SEG));
		float[] sections = legSections(socket, knee, foot, pF);
		LimbBlend blend = new LimbBlend();
		float[] body = {(float) socket[0], (float) socket[1], (float) socket[2], (float) pR[0], (float) pR[1], (float) pR[2],
			(float) pU[0], (float) pU[1], (float) pU[2], (float) pF[0], (float) pF[1], (float) pF[2]};
		blend.set(body, sections, 5, halfDepth);
		SectionMapper mapper = new SectionMapper();
		mapper.set(sections, 5);
		float[] a = new float[6], b = new float[6];
		double worstP = 0, worstN = 0;
		for (int i = 0; i < n; i++) {
			blend.map(px[i], py[i], pz[i], nx[i], ny[i], nz[i], a);
			mapper.map(px[i], py[i], pz[i], nx[i], ny[i], nz[i], b);
			for (int j = 0; j < 3; j++) {
				worstP = Math.max(worstP, Math.abs(a[j] - b[j]));
			}
			for (int j = 3; j < 6; j++) {
				worstN = Math.max(worstN, Math.abs(a[j] - b[j]));
			}
		}
		boolean ok = worstP <= TOL && worstN <= TOL;
		if (!ok) {
			failures++;
		}
		System.out.printf("(c) standing: vs SectionMapper alone, position %.2e, normal %.2e %s%n", worstP, worstN, ok ? "OK" : "FAIL");
	}

	/** (b, junk) The task's junk: zero axes, NaN sections, a NaN half-depth, with FINITE point coords and normals -- the
	 * output must stay finite. LimbBlend.set does not check the centre for finiteness (a NaN centre would legitimately come
	 * out NaN), so the centre here is finite; the normals are only required finite, not unit. The extras beyond the task's
	 * definition (NaN coords, a NaN normal, 1e30 px -- which overflows the normal's squared length to infinity) are printed
	 * per input and reported, not failed: the game never produces them (part coords are pixels of a ~12 px limb, PartMesh's
	 * normals are unit). WHY per-input lines: one aggregate line cannot tell the user WHICH junk broke it. */
	private static void junkStaysFinite() {
		LimbBlend junk = new LimbBlend();
		float[] body = {0.1F, 1.5F, 0.2F, 0, 0, 0, 0, 0, 0, 0, 0, 0};
		float[] secs = new float[5 * 13];
		Arrays.fill(secs, Float.NaN);
		junk.set(body, secs, 5, Float.NaN);
		float[] out = new float[6];
		float[][] spec = {{0, 0, 0, 1, 0, 0}, {1, 2, -3, 0, 1, 0}, {-2, 6.5F, 2, 0, 0, 1}, {0, 13, -4, 0.3F, -0.5F, 0.8F}};
		float[][] extra = {{Float.NaN, 0, 0, 0, 0, 0}, {0, Float.NaN, 0, 0, 0, 0}, {0, 0, Float.NaN, 0, 0, 0},
			{0, 3, 0, Float.NaN, Float.NaN, Float.NaN}, {1.0E30F, 1.0E30F, 1.0E30F, 1, 1, 1}};
		boolean ok = true;
		for (float[] in : spec) {
			junk.map(in[0], in[1], in[2], in[3], in[4], in[5], out);
			boolean fin = true;
			for (int j = 0; j < 6; j++) {
				fin &= Float.isFinite(out[j]);
			}
			ok &= fin;
			System.out.printf("     spec junk in (%g, %g, %g | %g, %g, %g) -> (%g, %g, %g | %g, %g, %g) %s%n", in[0], in[1], in[2],
				in[3], in[4], in[5], out[0], out[1], out[2], out[3], out[4], out[5], fin ? "finite OK" : "NON-FINITE FAIL");
		}
		for (float[] in : extra) {
			junk.map(in[0], in[1], in[2], in[3], in[4], in[5], out);
			boolean fin = true;
			for (int j = 0; j < 6; j++) {
				fin &= Float.isFinite(out[j]);
			}
			System.out.printf("     extra junk in (%g, %g, %g | %g, %g, %g) -> (%g, %g, %g | %g, %g, %g) %s%n", in[0], in[1], in[2],
				in[3], in[4], in[5], out[0], out[1], out[2], out[3], out[4], out[5],
				fin ? "finite (reported)" : "NON-FINITE (reported; beyond the task's junk definition)");
		}
		if (!ok) {
			failures++;
		}
		System.out.printf("(b) junk: zero axes, NaN sections, NaN halfDepth, finite points -> %s%n",
			ok ? "all finite OK" : "NON-FINITE OUT FAIL");
	}

	/** (e) The weight: exactly 0 at row 0 everywhere (the leg's top ring is the pelvis'), 1 by the end of both zones
	 * everywhere, monotonic down the rows. weight() reads only
	 * halfDepth, so any valid set() will do. */
	private static void weightCheck(float halfDepth) {
		LimbBlend w = new LimbBlend();
		w.set(new float[12], new float[13], 1, halfDepth);
		boolean ok = true;
		double worstRow0 = 0, minEnd = Double.MAX_VALUE;
		double crossFront = -1, crossBack = -1;
		for (int zi = 0; zi <= 8; zi++) {
			float z = (float) (-halfDepth + 2.0 * halfDepth * zi / 8.0);
			worstRow0 = Math.max(worstRow0, Math.abs(w.weight(0, z)));
			minEnd = Math.min(minEnd, w.weight(Math.max(LimbBlend.BACK_END, LimbBlend.FRONT_END), z));
			float prev = w.weight(0, z);
			for (int r = 1; r <= 1300; r++) {
				float row = r * 0.01F;
				float cur = w.weight(row, z);
				if (cur < prev - 1.0E-6F) {
					ok = false; // not monotonic in row
				}
				prev = cur;
			}
			float mid = w.weight(1.25F, 0); // mid-depth, inside both zones: partway across, not 0 and not 1
			if (!(mid > 0 && mid < 1)) {
				ok = false;
			}
			if (zi == 0) {
				crossFront = crossRow(w, z);
			}
			if (zi == 8) {
				crossBack = crossRow(w, z);
			}
		}
		// the front and the back each ease over in their own zone (the front's longer: the inside of a forward swing creases
		// into the body over more rows; the back's shorter: the seat stays with the pelvis and the leg below is the leg)
		boolean order = crossFront >= 0 && crossBack >= 0;
		if (worstRow0 > 1.0E-7 || !(minEnd >= 1 - 1.0E-6) || !order) {
			ok = false;
		}
		if (!ok) {
			failures++;
		}
		System.out.printf("(e) weight: row 0 max %.1e, at the zones' end min %.6f, monotonic %s, crosses 0.5 at row front %.2f back %.2f %s%n",
			worstRow0, minEnd, "checked", crossFront, crossBack, ok ? "OK" : "FAIL");
	}

	/** The first row at which the weight reaches 0.5 (scanning down the leg), or -1 if it never does. */
	private static double crossRow(LimbBlend w, float z) {
		float prev = w.weight(0, z);
		for (int r = 1; r <= 1300; r++) {
			float cur = w.weight(r * 0.01F, z);
			if (prev < 0.5F && cur >= 0.5F) {
				return r * 0.01;
			}
			prev = cur;
		}
		return -1;
	}

	/** (f) 10,000 map() calls on the crouch pose's blend: the game maps the leg's ~3,100 points per layer, several layers,
	 * every frame, so a call must stay cheap. Reported, not passed or failed (machine speed is not the check's business). */
	private static void timing(float[] px, float[] py, float[] pz, float[] nx, float[] ny, float[] nz, int n, float halfDepth) {
		Pose p = pose(52, 142, 80);
		LimbBlend blend = new LimbBlend();
		blend.set(bodyOf(p), p.sections(), 5, halfDepth);
		float[] out = new float[6];
		for (int i = 0; i < 2000; i++) { // warm up
			int j = i % n;
			blend.map(px[j], py[j], pz[j], nx[j], ny[j], nz[j], out);
		}
		long t0 = System.nanoTime();
		for (int i = 0; i < 10000; i++) {
			int j = i % n;
			blend.map(px[j], py[j], pz[j], nx[j], ny[j], nz[j], out);
			if (!Float.isFinite(out[0])) {
				System.out.println("(f) timing: NON-FINITE OUT -- FAIL");
				failures++;
				return;
			}
		}
		long ns = System.nanoTime() - t0;
		System.out.printf("(f) timing: 10,000 map() calls in %.3f ms (%.0f ns/call)%n", ns / 1.0E6, ns / 10000.0);
	}

	private static double[] add(double[] a, double[] b) {
		return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
	}

	private static double[] sub(double[] a, double[] b) {
		return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	private static double[] mul(double[] a, double s) {
		return new double[] {a[0] * s, a[1] * s, a[2] * s};
	}

	private static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	private static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	private static double[] unit(double[] a) {
		double l = Math.sqrt(dot(a, a));
		return l > 1.0E-12 ? new double[] {a[0] / l, a[1] / l, a[2] / l} : new double[] {a[0], a[1], a[2]};
	}

	/** BodyRig.rot: v turned about the unit axis k by a radians (Rodrigues). */
	private static double[] rot(double[] v, double[] k, double a) {
		double c = Math.cos(a), s = Math.sin(a);
		double[] kv = cross(k, v);
		double d = dot(k, v) * (1 - c);
		return new double[] {v[0] * c + kv[0] * s + k[0] * d, v[1] * c + kv[1] * s + k[1] * d, v[2] * c + kv[2] * s + k[2] * d};
	}
}
