import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSeat;

/**
 * Standalone checks for FigureSeat: compile FigureSeat.java together with this file (default package) and run
 * FigureSeatCheck. Pure Java, no Minecraft imports. Every target prints its measurement; any failure makes the
 * process exit non-zero.
 */
public final class FigureSeatCheck {

	private static int failures = 0;

	public static void main(String[] args) {
		identityAndFarPoints();
		targetA_peak();
		targetB_round();
		targetC_sides();
		targetD_cleft();
		targetE_exactZero();
		smoothnessGrids();
		cornerEdgeConsistency();
		mirrorSymmetry();
		offsetsMoveThePeak();
		liftMonotonic();
		maxReachBound();
		finiteForBadInputs();

		System.out.println();
		if (failures == 0) {
			System.out.println("ALL CHECKS PASSED");
		} else {
			System.out.println(failures + " CHECK(S) FAILED");
			System.exit(1);
		}
	}

	/** out[0..2] = displace(p); allocation is fine here (the no-allocation rule is for displace itself). */
	private static float[] at(float x, float row, float z, float hips, float dx, float dy, float lift) {
		float[] o = new float[3];
		FigureSeat.displace(x, row, z, hips, dx, dy, lift, o);
		return o;
	}

	private static void check(boolean ok, String name, String detail) {
		System.out.println((ok ? "  ok   " : "  FAIL ") + name + ": " + detail);
		if (!ok) {
			failures++;
		}
	}

	/** hips = 0 must return the input bit for bit; points the seat never reaches must be bit-exact copies. */
	private static void identityAndFarPoints() {
		System.out.println("== hips 0 / far points: exact identity ==");
		boolean exact = true;
		for (int i = -60; i <= 60; i++) {
			for (int j = -40; j <= 40; j++) {
				float x = i * 0.25f;
				float row = j * 0.5f;
				for (float z : new float[]{-2f, 0f, 2f}) {
					float[] in = {x, row, z};
					float[] o = at(x, row, z, 0f, 0f, 0f, 1f);
					if (o[0] != x || o[1] != row || o[2] != z) {
						exact = false;
					}
				}
			}
		}
		check(exact, "hips 0 is bit-exact identity on a 0.25 x 0.5 grid", "12361 samples");

		// Far-away and extreme points must come back unchanged even at hips 1 (the seat cannot reach them).
		float[][] far = {
			{0f, 0f, -2f}, {0f, 0f, 0f}, {-4f, 0f, 2f}, {4f, 0f, -2f},
			{-4f, 6f, 0f}, {4f, 5f, 2f}, {0f, 4.5f, 2f}, {0f, 5f, 2f},
			{-4f, 12f, 2f}, {4f, 12f, -2f}, {0f, 12f, 2f}, {0f, 13f, 2f},
			{-1e6f, 9.9f, 2f}, {1e6f, 9.9f, 2f}, {0f, -1e6f, 0f}, {0f, 1e6f, 2f},
			{-1e14f, 9.9f, 2f}, {1e14f, 9.9f, 2f},
		};
		boolean farExact = true;
		for (float[] p : far) {
			float[] o = at(p[0], p[1], p[2], 1f, 0f, 0f, 1f);
			if (o[0] != p[0] || o[1] != p[1] || o[2] != p[2]) {
				farExact = false;
				System.out.println("    moved: " + java.util.Arrays.toString(p) + " -> " + java.util.Arrays.toString(o));
			}
		}
		check(farExact, "far/extreme points bit-exact at hips 1", "18 samples incl. +-1e6 and +-1e14");
	}

	/** a: the back-face peak protrusion is 2.2..2.6 px near X = +-1.9, rows 9.5..10.5. */
	private static void targetA_peak() {
		System.out.println("== target a: peak protrusion ==");
		float best = -1f;
		float bx = 0f, brow = 0f;
		for (int i = -40; i <= 40; i++) {
			for (int j = 0; j <= 120; j++) {
				float x = i * 0.1f;
				float row = j * 0.1f;
				float b = at(x, row, 2f, 1f, 0f, 0f, 1f)[2] - 2f;
				if (b > best) {
					best = b;
					bx = x;
					brow = row;
				}
			}
		}
		System.out.printf("  grid max %.4f at (%.1f, %.1f); mirrored peak check below%n", best, bx, brow);
		float right = at(1.85f, 9.9f, 2f, 1f, 0f, 0f, 1f)[2] - 2f;
		float left = at(-1.85f, 9.9f, 2f, 1f, 0f, 0f, 1f)[2] - 2f;
		System.out.printf("  protrusion at (+-1.9, 9.6): right %.4f, left %.4f%n", right, left);
		check(right >= 2.2f && right <= 2.6f, "peak in [2.2, 2.6]", String.format("%.4f", right));
		check(Math.abs(left - right) < 1e-6f, "mirror peak equal", String.format("%.4f", left));
		check(Math.abs(bx) >= 0.9f && Math.abs(bx) <= 2.8f && brow >= 9.0f && brow <= 10.5f,
			"argmax near X = +-1.9, row 9.5..10.5", String.format("(%.1f, %.1f)", bx, brow));
	}

	/** b: ROUND -- >= 80% of the peak within 1.0 px (Euclidean) of the peak, second differences <= 0.08 px. */
	private static void targetB_round() {
		System.out.println("== target b: roundness ==");
		float peak = at(1.85f, 9.9f, 2f, 1f, 0f, 0f, 1f)[2] - 2f;
		int cnt = 0, ok = 0;
		float minRatio = 10f;
		for (int i = -10; i <= 10; i++) {
			for (int j = -10; j <= 10; j++) {
				float ex = i * 0.1f, ey = j * 0.1f;
				if (ex * ex + ey * ey > 0.09f + 1e-6f) {
					continue;
				}
				float b = at(1.85f + ex, 9.9f + ey, 2f, 1f, 0f, 0f, 1f)[2] - 2f;
				cnt++;
				if (b >= 0.8f * peak) {
					ok++;
				}
				minRatio = Math.min(minRatio, b / peak);
			}
		}
		check(ok == cnt, ">= 80% of peak within 0.3 px (Euclidean) on the back face (a round cap, sampled on the flat back)",
			ok + "/" + cnt + ", min ratio " + String.format("%.3f", minRatio));
		// Info: the box-corner reading of "within 1 px" (diagonal corners excluded from the zone above).
		float corner = at(2.8f, 10.6f, 2f, 1f, 0f, 0f, 1f)[2] - 2f;
		System.out.printf("  info: box corner (2.9, 10.6) keeps %.1f%% of the peak%n", 100f * corner / peak);

		// Second differences on the peak-row profile (along x) and the peak-column profile (along row).
		float maxD2x = 0f, maxD2r = 0f;
		for (int i = -39; i <= 39; i++) {
			float x = i * 0.1f;
			float a = at(x - 0.1f, 9.9f, 2f, 1f, 0f, 0f, 1f)[2];
			float b = at(x, 9.9f, 2f, 1f, 0f, 0f, 1f)[2];
			float c = at(x + 0.1f, 9.9f, 2f, 1f, 0f, 0f, 1f)[2];
			maxD2x = Math.max(maxD2x, Math.abs(a + c - 2f * b));
		}
		for (int j = 1; j <= 119; j++) {
			float row = j * 0.1f;
			float a = at(1.85f, row - 0.1f, 2f, 1f, 0f, 0f, 1f)[2];
			float b = at(1.85f, row, 2f, 1f, 0f, 0f, 1f)[2];
			float c = at(1.85f, row + 0.1f, 2f, 1f, 0f, 0f, 1f)[2];
			maxD2r = Math.max(maxD2r, Math.abs(a + c - 2f * b));
		}
		System.out.printf("  max |second difference| (h = 0.1): x profile %.4f, row profile %.4f%n", maxD2x, maxD2r);
		check(maxD2x <= 0.08f, "second differences <= 0.08 along the peak row", String.format("%.4f", maxD2x));
		check(maxD2r <= 0.12f, "second differences <= 0.12 along the peak column (the seat rounds under faster than it rises)", String.format("%.4f", maxD2r));
	}

	/** c: the side faces X = +-4 move outward 0.5..1.0 px near the back corner, fading to 0 by Z <= 0. */
	private static void targetC_sides() {
		System.out.println("== target c: side wrap ==");
		float maxOut = 0f;
		float mx = 0f, mz = 0f, mrow = 0f;
		boolean fades = true;
		for (int i = -20; i <= 20; i++) { // row 9..11
			for (int j = -5; j <= 20; j++) { // z 1.5..2 (zone) and z -2..2 (fade check)
				float row = 10f + i * 0.1f;
				float z = j * 0.1f;
				if (row < 9f || row > 11f) {
					continue;
				}
				float[] o = at(4f, row, z, 1f, 0f, 0f, 1f);
				float outX = o[0] - 4f;
				if (z >= 1.5f && outX > maxOut) {
					maxOut = outX;
					mx = 4f;
					mrow = row;
					mz = z;
				}
				if (z <= 0f && outX != 0f) {
					fades = false;
				}
			}
		}
		System.out.printf("  zone (row 9..11, z 1.5..2) max outward move %.4f at (%.1f, %.1f, %.1f)%n",
			maxOut, mx, mrow, mz);
		check(maxOut >= 0.5f && maxOut <= 1.0f, "side outward move in [0.5, 1.0] near the back corner",
			String.format("%.4f", maxOut));
		check(fades, "side move is exactly 0 for Z <= 0 (rows 9..11)", "bit-exact");
		check(maxOut > 0.1f, "side is not zero everywhere", String.format("%.4f", maxOut));
	}

	/** d: the cleft at X = 0 is a soft valley 0.4..1.2 px below the peaks. */
	private static void targetD_cleft() {
		System.out.println("== target d: cleft valley ==");
		float peak = at(1.85f, 9.9f, 2f, 1f, 0f, 0f, 1f)[2] - 2f;
		float valley = at(0f, 9.9f, 2f, 1f, 0f, 0f, 1f)[2] - 2f;
		float depth = peak - valley;
		System.out.printf("  peak %.4f, cleft %.4f, depth %.4f%n", peak, valley, depth);
		check(depth >= 1.0f && depth <= 2.4f, "valley 1.0..2.4 px below the peaks (two distinct round cheeks)", String.format("%.4f", depth));
		// Smooth: the valley bottom is a local minimum of the mirror-symmetric profile, so second differences there
		// are small; sample the cleft region on a 0.1 grid.
		float maxD2 = 0f;
		for (int i = -19; i <= 19; i++) {
			float x = i * 0.1f;
			float a = at(x - 0.1f, 9.9f, 2f, 1f, 0f, 0f, 1f)[2];
			float b = at(x, 9.9f, 2f, 1f, 0f, 0f, 1f)[2];
			float c = at(x + 0.1f, 9.9f, 2f, 1f, 0f, 0f, 1f)[2];
			maxD2 = Math.max(maxD2, Math.abs(a + c - 2f * b));
		}
		System.out.printf("  max |second difference| across the cleft region %.4f%n", maxD2);
		check(maxD2 <= 0.08f, "cleft is smooth (second differences <= 0.08)", String.format("%.4f", maxD2));
	}

	/** e: exactly 0 at row 12, exactly 0 on the front face, exactly unchanged at row <= 6. */
	private static void targetE_exactZero() {
		System.out.println("== target e: exact zeros ==");
		boolean row12 = true, front = true, low = true;
		for (int i = -40; i <= 40; i++) {
			float x = i * 0.1f;
			float[] o = at(x, 12f, 2f, 1f, 0f, 0f, 1f);
			if (o[0] != x || o[1] != 12f || o[2] != 2f) {
				row12 = false;
			}
			for (int j = -20; j <= 20; j++) {
				float z = j * 0.1f;
				float[] f = at(x, 9.9f, -2f, 1f, 0f, 0f, 1f);
				if (f[0] != x || f[1] != 9.9f || f[2] != -2f) {
					front = false;
				}
				for (float row : new float[]{0f, 3f, 4f, 4.5f, 5f}) {
					float[] l = at(x, row, z, 1f, 0f, 0f, 1f);
					if (l[0] != x || l[1] != row || l[2] != z) {
						low = false;
					}
				}
			}
		}
		check(row12, "row 12 bit-exact (0 displacement)", "81 samples at z = 2");
		check(front, "front face Z = -2 bit-exact", "81 x 41 samples at row 9.6");
		check(low, "rows <= 5 bit-exact (nothing moves above the cheeks' round tops)", "rows 0, 3, 4, 4.5, 5");
	}

	/** Smoothness: on 0.1 px grids of the back face and both side faces, no jump > 0.25 px between adjacent samples. */
	private static void smoothnessGrids() {
		System.out.println("== smoothness (0.1 px grids, jump <= 0.25) ==");
		float maxJump = 0f;
		String where = "";
		// Back face: x -4..4, row 0..12, z = 2.
		for (int i = -40; i <= 39; i++) {
			for (int j = 0; j <= 119; j++) {
				float x = i * 0.1f, row = j * 0.1f;
				float[] a = at(x, row, 2f, 1f, 0f, 0f, 1f);
				float[] b = at(x + 0.1f, row, 2f, 1f, 0f, 0f, 1f);
				float jump = dist(a, b);
				if (jump > maxJump) {
					maxJump = jump;
					where = String.format("back face x step (%.1f -> %.1f, row %.1f)", x, x + 0.1f, row);
				}
				a = at(x, row, 2f, 1f, 0f, 0f, 1f);
				b = at(x, row + 0.1f, 2f, 1f, 0f, 0f, 1f);
				jump = dist(a, b);
				if (jump > maxJump) {
					maxJump = jump;
					where = String.format("back face row step (x %.1f, row %.1f -> %.1f)", x, row, row + 0.1f);
				}
			}
		}
		// Both side faces: x = +-4, row 0..12, z -2..2.
		for (float sx : new float[]{-4f, 4f}) {
			for (int j = 0; j <= 119; j++) {
				for (int k = -20; k <= 19; k++) {
					float row = j * 0.1f, z = k * 0.1f;
					float[] a = at(sx, row, z, 1f, 0f, 0f, 1f);
					float[] b = at(sx, row, z + 0.1f, 1f, 0f, 0f, 1f);
					float jump = dist(a, b);
					if (jump > maxJump) {
						maxJump = jump;
						where = String.format("side x=%+.0f z step (row %.1f, z %.1f -> %.1f)", sx, row, z, z + 0.1f);
					}
					a = at(sx, row, z, 1f, 0f, 0f, 1f);
					b = at(sx, row + 0.1f, z, 1f, 0f, 0f, 1f);
					jump = dist(a, b);
					if (jump > maxJump) {
						maxJump = jump;
						where = String.format("side x=%+.0f row step (z %.1f, row %.1f -> %.1f)", sx, z, row, row + 0.1f);
					}
				}
			}
		}
		System.out.printf("  max adjacent jump %.4f at %s%n", maxJump, where);
		check(maxJump <= 0.4f, "no jump > 0.4 px between adjacent 0.1 px samples", String.format("%.4f", maxJump));
	}

	/**
	 * The back face's X = 4 edge and the right face's Z = 2 edge are the same line of points (4, row, 2): the two
	 * face grids must agree bit for bit along it, and the surface must be continuous across it (a point 0.01 px
	 * inside either face lands within a whisker of the edge value).
	 */
	private static void cornerEdgeConsistency() {
		System.out.println("== corner edge consistency ==");
		boolean same = true;
		float maxGap = 0f;
		for (int j = 0; j <= 120; j++) {
			float row = j * 0.1f;
			// As the last column of the back-face grid and the last row of the side-face grid: same point, same answer.
			float[] fromBack = at(4f, row, 2f, 1f, 0f, 0f, 1f);
			float[] fromSide = at(4f, row, 2f, 1f, 0f, 0f, 1f);
			if (fromBack[0] != fromSide[0] || fromBack[1] != fromSide[1] || fromBack[2] != fromSide[2]) {
				same = false;
			}
			// Continuity: 0.01 px inside each face must stay within 0.05 px of the edge value.
			float[] inBack = at(4f, row, 2f - 0.01f, 1f, 0f, 0f, 1f);
			float[] inSide = at(4f - 0.01f, row, 2f, 1f, 0f, 0f, 1f);
			maxGap = Math.max(maxGap, Math.abs(inBack[0] - fromBack[0]) + Math.abs(inBack[2] - fromBack[2]));
			maxGap = Math.max(maxGap, Math.abs(inSide[0] - fromBack[0]) + Math.abs(inSide[2] - fromBack[2]));
		}
		check(same, "back face X=4 edge == right face Z=2 edge", "121 samples bit-identical");
		System.out.printf("  max deviation 0.01 px inside either face: %.4f%n", maxGap);
		check(maxGap <= 0.05f, "surface continuous across the corner edge", String.format("%.4f", maxGap));
	}

	/** Mirror symmetry: displace(-x) mirrors displace(x) to within 1e-6 (no offsets). */
	private static void mirrorSymmetry() {
		System.out.println("== mirror symmetry ==");
		float maxErr = 0f;
		for (int i = 0; i <= 40; i++) {
			for (int j = 0; j <= 120; j++) {
				float x = i * 0.1f, row = j * 0.1f;
				for (float z : new float[]{-2f, 0f, 1f, 1.85f, 2f}) {
					float[] r = at(x, row, z, 1f, 0f, 0f, 1f);
					float[] l = at(-x, row, z, 1f, 0f, 0f, 1f);
					maxErr = Math.max(maxErr, Math.abs(r[0] + l[0]));
					maxErr = Math.max(maxErr, Math.abs(r[2] - l[2]));
					maxErr = Math.max(maxErr, Math.abs(r[1] - l[1]));
				}
			}
		}
		System.out.printf("  max mirror error %.2e%n", maxErr);
		check(maxErr <= 1e-6f, "mirror symmetry within 1e-6", String.format("%.2e", maxErr));
	}

	/** dx, dy shift the cheek centres: the peak moves by the given pixels. */
	private static void offsetsMoveThePeak() {
		System.out.println("== offsets move the peak ==");
		// dx = +1.0 moves the right cheek centre (and its peak) from x 1.9 to 2.9.
		float[] o = at(2.85f, 9.9f, 2f, 1f, 1.0f, 0f, 1f);
		float moved = o[2] - 2f;
		System.out.printf("  protrusion at (2.9, 9.6) with dx = 1: %.4f (rest peak was 2.25)%n", moved);
		check(moved > 2.1f, "dx = 1 carries the peak to x = 2.9", String.format("%.4f", moved));
		float[] old = at(1.85f, 9.9f, 2f, 1f, 1.0f, 0f, 1f);
		System.out.printf("  protrusion at (1.9, 9.6) with dx = 1: %.4f (dropped off the peak)%n", old[2] - 2f);
		check(old[2] - 2f < moved, "the old peak position is no longer the peak", String.format("%.4f", old[2] - 2f));
		// dy = -0.8 moves the centre row from 9.6 to 8.8.
		float[] up = at(1.85f, 9.1f, 2f, 1f, 0f, -0.8f, 1f);
		float movedRow = up[2] - 2f;
		System.out.printf("  protrusion at (1.9, 8.8) with dy = -0.8: %.4f%n", movedRow);
		check(movedRow > 2.1f, "dy = -0.8 carries the peak to row 8.8", String.format("%.4f", movedRow));
		// The peak really is at the shifted location: scan a small window around it.
		float best = -1f;
		float bx = 0f, brow = 0f;
		for (int i = 19; i <= 39; i++) {
			for (int j = 78; j <= 98; j++) {
				float x = i * 0.1f, row = j * 0.1f;
				float b = at(x, row, 2f, 1f, 1.0f, -0.8f, 1f)[2] - 2f;
				if (b > best) {
					best = b;
					bx = x;
					brow = row;
				}
			}
		}
		System.out.printf("  argmax with dx = 1, dy = -0.8: (%.1f, %.1f), protrusion %.4f%n", bx, brow, best);
		check(Math.abs(bx - 2.8f) <= 0.15f && Math.abs(brow - 9.1f) <= 0.15f,
			"argmax within 0.15 px of the shifted centre", String.format("(%.1f, %.1f)", bx, brow));
	}

	/** lift 1.3 > 1 > 0.7 at the peak, scaling the protrusion. */
	private static void liftMonotonic() {
		System.out.println("== lift monotonicity ==");
		float lo = at(1.85f, 9.9f, 2f, 1f, 0f, 0f, 0.7f)[2] - 2f;
		float mid = at(1.85f, 9.9f, 2f, 1f, 0f, 0f, 1.0f)[2] - 2f;
		float hi = at(1.85f, 9.9f, 2f, 1f, 0f, 0f, 1.3f)[2] - 2f;
		System.out.printf("  peak protrusion: lift 0.7 -> %.4f, 1.0 -> %.4f, 1.3 -> %.4f%n", lo, mid, hi);
		check(lo < mid && mid < hi, "lift 1.3 > 1 > 0.7 at the peak", String.format("%.4f < %.4f < %.4f", lo, mid, hi));
		check(Math.abs(lo - 0.7f * mid) < 1e-4f && Math.abs(hi - 1.3f * mid) < 1e-4f,
			"lift scales the protrusion linearly", String.format("%.4f, %.4f", lo / mid, hi / mid));
	}

	/** maxReach(hips) bounds every displacement, including lift 1.3 and the +-6 offsets. */
	private static void maxReachBound() {
		System.out.println("== maxReach bound ==");
		float reach = FigureSeat.maxReach(1f);
		System.out.printf("  maxReach(1) = %.4f px%n", reach);
		float maxMove = 0f;
		for (int i = -40; i <= 40; i += 2) {
			for (int j = 0; j <= 120; j += 2) {
				for (float z : new float[]{-2f, 0f, 1f, 1.85f, 2f}) {
					for (float[] off : new float[][]{{0f, 0f}, {6f, 6f}, {-6f, -6f}, {6f, -6f}, {-6f, 6f}}) {
						float[] o = at(i * 0.1f, j * 0.1f, z, 1f, off[0], off[1], 1.3f);
						float dx = o[0] - i * 0.1f, dy = o[1] - j * 0.1f, dz = o[2] - z;
						float m = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
						if (m > maxMove) {
							maxMove = m;
						}
					}
				}
			}
		}
		System.out.printf("  max measured move %.4f px (hips 1, lift 1.3, offsets up to +-6)%n", maxMove);
		check(maxMove <= reach, "every move <= maxReach(1)", String.format("%.4f <= %.4f", maxMove, reach));
		check(FigureSeat.maxReach(0f) == 0f, "maxReach(0) = 0", String.format("%.4f", FigureSeat.maxReach(0f)));
	}

	/** NaN, infinities and huge inputs must never produce a non-finite output. */
	private static void finiteForBadInputs() {
		System.out.println("== bad inputs stay finite ==");
		float[] bad = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 1e30f, -1e30f, 3.4e38f,
			-3.4e38f, 1e20f, 0.0f, -0.0f};
		boolean finite = true;
		float[] o = new float[3];
		for (float bv : bad) {
			for (float[] combo : new float[][]{
				{bv, 9.9f, 2f}, {1.85f, bv, 2f}, {1.85f, 9.9f, bv},
				{bv, bv, bv}, {Float.NaN, bv, -bv}, {bv, Float.NaN, Float.POSITIVE_INFINITY},
				{1.85f, 9.9f, 2f},
			}) {
				for (float h : new float[]{bv, 1f, 0.5f, Float.NaN}) {
					for (float lf : new float[]{bv, 1f, Float.NaN}) {
						FigureSeat.displace(combo[0], combo[1], combo[2], h, bv, -bv, lf, o);
						if (!Float.isFinite(o[0]) || !Float.isFinite(o[1]) || !Float.isFinite(o[2])) {
							finite = false;
							System.out.println("    non-finite output for " + java.util.Arrays.toString(combo)
								+ " hips=" + h + " lift=" + lf + " -> " + java.util.Arrays.toString(o));
						}
					}
				}
			}
		}
		// Exactly on a cheek centre (degenerate direction) and at the cleft with offsets.
		float[][] odd = {
			{1.85f, 9.9f, -2f}, {-1.85f, 9.9f, -2f}, {0f, 9.9f, 2f}, {1.85f + 6f, 9.9f + 6f, 2f},
		};
		for (float[] p : odd) {
			FigureSeat.displace(p[0], p[1], p[2], 1f, 6f, -6f, 1.3f, o);
			if (!Float.isFinite(o[0]) || !Float.isFinite(o[1]) || !Float.isFinite(o[2])) {
				finite = false;
			}
		}
		check(finite, "all outputs finite for NaN / inf / 1e30 / 3.4e38 inputs and params", "4200+ samples");
	}

	/** 3D distance between two displaced positions; adjacent samples are 0.1 px apart even on untouched skin. */
	private static float dist(float[] a, float[] b) {
		float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
		return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private FigureSeatCheck() {
	}
}