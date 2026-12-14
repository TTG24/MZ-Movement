import com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentSurface;

/**
 * Standalone checks for GarmentSurface: run with a plain JDK, no Minecraft on the classpath. Every check prints
 * "OK <name>"; the first failure throws, so a silent pass never happens.
 *
 * Two fixtures, both compared against box()'s own geometry re-implemented here from the BodyRig excerpt (side quads
 * only; the grid never leaves the band between the first and last section):
 *  - a straight vertical torso-like box: 2 sections, identity frame, texture rows 0 and 12, w x d = 8 x 4 pixels;
 *  - a bent limb with a 90 degree knee: 5 sections exactly as limb() produces them for a=(0,0.4375,0), b=(0,0,0),
 *    c=(0.4375,0,0) with front hint +Z, written in plain floats (thigh down -Y, shin along +X, bend plane
 *    perpendicular to the front hint, so every quad stays planar and the linear corner interpolation is exact).
 *
 * Checks per fixture: every grid point on box()'s surface (< 0.0005 blocks from one of its side quads), the corner
 * columns exactly at box()'s corners, cellUv equal to box()'s UVs interpolated across its quads, normals unit and
 * outward (and exactly the face normals box() uses on interior columns), the grid wraps (seam u continuous with
 * column 0, column 0 exactly at the +R+F corner, last column one column step from column 0 on the surface), and
 * inflating by inf moves points outward by inf/16 with the end caps shifted by inf/16 along u as box() does.
 */
public class GarmentSurfaceCheck {

	/** Both fixtures use 13 grid rows (texture span 12 at step 1: one row per section, plus a row at every section). */
	static final int ROWS = 13;

	// Straight box: sections at texture rows 0 and 12, identity frame r=+X, u=+Y, f=+Z.
	static final float[] STRAIGHT = {
		0, 1, 0,  1, 0, 0,  0, 1, 0,  0, 0, 1,  0,
		0, 0, 0,  1, 0, 0,  0, 1, 0,  0, 0, 1,  12
	};

	// Bent limb: thigh a=(0,0.4375,0) -> b=(0,0,0) along -Y, shin b -> c=(0.4375,0,0) along +X, front hint +Z.
	// Frames exactly as limb() computes them (r = f x u, um = avg(u1,u2), fm = avg(f1,f2) orthogonalised, rm = fm x um).
	static final float K = 0.70710678F; // sqrt(2)/2
	static final float[] KNEE = {
		0, 0.4375F, 0,       -1, 0, 0,   0, 1, 0,    0, 0, 1,   0,
		0, 0.14583333F, 0,   -1, 0, 0,   0, 1, 0,    0, 0, 1,   4,
		0, 0, 0,            -K, -K, 0,  -K, K, 0,    0, 0, 1,   6,
		0.14583333F, 0, 0,    0, -1, 0,  -1, 0, 0,   0, 0, 1,   8,
		0.4375F, 0, 0,        0, -1, 0,  -1, 0, 0,   0, 0, 1,   12
	};

	static final float INF = 0.25F;

	public static void main(String[] args) {
		counts();
		// straight torso-like box: geometryWidth 8, w 8, d 4, texture origin (16,16), 24 columns, 13 rows
		fixture(STRAIGHT, 2, 8, 8, 4, 16, 16, 24, new int[] { 0, 8, 12, 20, 24 }, new int[] { 0, 12 },
				new int[][] { { 3, 5 }, { 7, 11 }, { 10, 2 }, { 15, 8 }, { 19, 1 }, { 22, 11 }, { 23, 6 }, { 0, 0 }, { 12, 12 } });
		// bent limb: geometryWidth 4, w 4, d 4, texture origin (32,32), 16 columns, 13 rows
		fixture(KNEE, 5, 4, 4, 4, 32, 32, 16, new int[] { 0, 4, 8, 12, 16 }, new int[] { 0, 4, 6, 8, 12 },
				new int[][] { { 1, 5 }, { 3, 1 }, { 6, 3 }, { 9, 7 }, { 11, 5 }, { 13, 10 }, { 15, 11 }, { 4, 12 }, { 0, 0 } });
		System.out.println("All checks passed.");
	}

	// Every check on one fixture.
	private static void fixture(float[] s, int n, float gw, float w, float d, float u0, float v0, int cols, int[] colBounds,
			int[] rowBounds, int[][] cells) {
		String tag = s == STRAIGHT ? "straight" : "knee";
		float[] x = new float[cols * ROWS], y = new float[cols * ROWS], z = new float[cols * ROWS];
		float[] nx = new float[cols * ROWS], ny = new float[cols * ROWS], nz = new float[cols * ROWS];
		GarmentSurface.build(s, n, gw, w, d, u0, v0, INF, cols, ROWS, x, y, z, nx, ny, nz);
		onSurface(tag, s, n, gw, d, INF, cols, x, y, z);
		cornerColumns(tag, s, n, gw, d, INF, cols, colBounds, rowBounds, x, y, z);
		cellUvMatchesBox(tag, s, n, w, d, u0, v0, cols, colBounds, rowBounds, cells);
		normals(tag, s, n, cols, colBounds, rowBounds, x, y, z, nx, ny, nz);
		wrap(tag, s, n, gw, w, d, u0, v0, INF, cols, colBounds, rowBounds, x, y, z);
		inflate(tag, s, n, gw, w, d, INF, cols, colBounds, rowBounds, x, y, z, nx, ny, nz);
	}

	// cols()/rows() counts, including the canonical redistributions build() relies on.
	private static void counts() {
		eq("colsStraight", 24, GarmentSurface.cols(8, 4, 1));
		eq("colsCoarse", 12, GarmentSurface.cols(8, 4, 2));
		eq("colsLimb", 16, GarmentSurface.cols(4, 4, 1));
		eq("colsTinyStep", 4, GarmentSurface.cols(1, 1, 100)); // at least 1 column per face side
		eq("rowsStraight", 13, GarmentSurface.rows(STRAIGHT, 2, 1));
		eq("rowsKnee", 13, GarmentSurface.rows(KNEE, 5, 1));
		eq("rowsCoarse", 7, GarmentSurface.rows(KNEE, 5, 2));
		eq("rowsDegenerate", 2, GarmentSurface.rows(STRAIGHT, 1, 1));
		ok("counts");
	}

	// Check 1: every grid point lies on box()'s surface — within 0.0005 blocks of one of box()'s side quads.
	private static void onSurface(String tag, float[] s, int n, float gw, float d, float inf, int cols, float[] x,
			float[] y, float[] z) {
		float[][][] q = corners(s, n, gw, d, inf);
		float worst = 0;
		for (int i = 0; i < cols * ROWS; i++) {
			float m = Float.MAX_VALUE;
			for (int iv = 0; iv < n - 1; iv++) {
				for (int face = 0; face < 4; face++) {
					int a = face, b = (face + 1) & 3; // the face's two corners: front 0->1, left 1->2, back 2->3, right 3->0
					float[] tA = q[iv][a], tB = q[iv][b], bB = q[iv + 1][b], bA = q[iv + 1][a];
					m = Math.min(m, distTri(x[i], y[i], z[i], tA, tB, bB));
					m = Math.min(m, distTri(x[i], y[i], z[i], tA, bB, bA));
				}
			}
			worst = Math.max(worst, m);
		}
		if (worst >= 0.0005F) {
			throw new AssertionError(tag + ": point off box()'s surface by " + worst);
		}
		ok("onSurface-" + tag);
	}

	// Check 2: the corner columns sit exactly at box()'s corners (at every section row).
	private static void cornerColumns(String tag, float[] s, int n, float gw, float d, float inf, int cols,
			int[] colBounds, int[] rowBounds, float[] x, float[] y, float[] z) {
		float[][][] q = corners(s, n, gw, d, inf);
		for (int iv = 0; iv < n - 1; iv++) {
			for (int k = 0; k < 4; k++) {
				for (int end = 0; end < 2; end++) {
					int sec = end == 0 ? iv : iv + 1;
					int idx = rowBounds[sec] * cols + colBounds[k];
					float[] qc = q[sec][k];
					float dd = dist(x[idx], y[idx], z[idx], qc[0], qc[1], qc[2]);
					if (dd >= 1.0E-4F) {
						throw new AssertionError(tag + ": corner column " + colBounds[k] + " at section " + sec + " is " + dd
								+ " from box()'s corner");
					}
				}
			}
		}
		ok("corners-" + tag);
	}

	// Check 3: cellUv equals box()'s UVs at the same place, interpolated across box()'s quads.
	private static void cellUvMatchesBox(String tag, float[] s, int n, float w, float d, float u0, float v0, int cols,
			int[] colBounds, int[] rowBounds, int[][] cells) {
		float[] out = new float[8];
		for (int[] cell : cells) {
			int col = cell[0], row = cell[1];
			GarmentSurface.cellUv(col, row, cols, ROWS, s, n, w, d, u0, v0, out);
			// which face this cell is on (the one its column starts on) and which interval it lies in
			int side = -1;
			for (int m = 0; m < 4; m++) {
				if (col >= colBounds[m] && col < colBounds[m + 1]) {
					side = m;
				}
			}
			int iv = 0;
			while (iv < n - 2 && row >= rowBounds[iv + 1]) {
				iv++;
			}
			if (side < 0) {
				throw new AssertionError(tag + ": cell (" + col + "," + row + ") not placed on a face");
			}
			int gr1 = Math.min(row + 1, ROWS - 1);
			if (gr1 > rowBounds[iv + 1]) {
				throw new AssertionError(tag + ": cell (" + col + "," + row + ") straddles a section boundary");
			}
			int cnt = colBounds[side + 1] - colBounds[side];
			float s0 = (float) (col - colBounds[side]) / cnt, s1 = (float) (col + 1 - colBounds[side]) / cnt;
			if (col + 1 > colBounds[side + 1]) {
				throw new AssertionError(tag + ": cell (" + col + "," + row + ") straddles a corner column");
			}
			int g0 = rowBounds[iv], g1 = rowBounds[iv + 1];
			float a0 = (float) (row - g0) / (g1 - g0), a1 = (float) (gr1 - g0) / (g1 - g0);
			// box()'s UVs for this face's quad: start corner uA at va, end corner uB at vb, v linear in the row
			float uA, uB;
			if (side == 0) {
				uA = u0 + d;
				uB = u0 + d + w;
			} else if (side == 1) {
				uA = u0 + d + w;
				uB = u0 + 2 * d + w;
			} else if (side == 2) {
				uA = u0 + 2 * d + w;
				uB = u0 + 2 * d + 2 * w;
			} else {
				uA = u0;
				uB = u0 + d;
			}
			float va = v0 + d + s[iv * 13 + 12], vb = v0 + d + s[(iv + 1) * 13 + 12];
			float[][] expect = { { uA + (uB - uA) * s0, va + (vb - va) * a0 }, { uA + (uB - uA) * s1, va + (vb - va) * a0 },
					{ uA + (uB - uA) * s1, va + (vb - va) * a1 }, { uA + (uB - uA) * s0, va + (vb - va) * a1 } };
			for (int corner = 0; corner < 4; corner++) {
				if (Math.abs(out[corner * 2] - expect[corner][0]) >= 1.0E-4F
						|| Math.abs(out[corner * 2 + 1] - expect[corner][1]) >= 1.0E-4F) {
					throw new AssertionError(tag + ": cellUv(" + col + "," + row + ") corner " + corner + " = (" + out[corner * 2]
							+ "," + out[corner * 2 + 1] + "), box()'s quad says (" + expect[corner][0] + "," + expect[corner][1] + ")");
				}
			}
		}
		ok("cellUv-" + tag);
	}

	// Check 4: normals unit length and outward; interior columns get exactly the face normal box() uses.
	private static void normals(String tag, float[] s, int n, int cols, int[] colBounds, int[] rowBounds, float[] x,
			float[] y, float[] z, float[] nx, float[] ny, float[] nz) {
		for (int row = 0; row < ROWS; row++) {
			// the same interval walk build() uses: a row at a section boundary belongs to the interval below it,
			// so its face normals come from that section
			int iv = 0;
			while (iv < n - 2 && row >= rowBounds[iv + 1]) {
				iv++;
			}
			float alpha = (float) (row - rowBounds[iv]) / (rowBounds[iv + 1] - rowBounds[iv]);
			// the point's section centre, interpolated like the corners
			float cx = lerp(s[iv * 13], s[(iv + 1) * 13], alpha), cy = lerp(s[iv * 13 + 1], s[(iv + 1) * 13 + 1], alpha),
					cz = lerp(s[iv * 13 + 2], s[(iv + 1) * 13 + 2], alpha);
			for (int col = 0; col < cols; col++) {
				int idx = row * cols + col;
				float len = (float) Math.sqrt(nx[idx] * nx[idx] + ny[idx] * ny[idx] + nz[idx] * nz[idx]);
				if (Math.abs(len - 1) >= 1.0E-5F) {
					throw new AssertionError(tag + ": normal at (" + col + "," + row + ") has length " + len);
				}
				float dot = (x[idx] - cx) * nx[idx] + (y[idx] - cy) * ny[idx] + (z[idx] - cz) * nz[idx];
				if (dot <= 0) {
					throw new AssertionError(tag + ": normal at (" + col + "," + row + ") points inward (dot " + dot + ")");
				}
				int side = -1;
				for (int m = 0; m < 4; m++) {
					if (col >= colBounds[m] && col < colBounds[m + 1]) {
						side = m;
					}
				}
				int local = col - colBounds[side], cnt = colBounds[side + 1] - colBounds[side];
				if (local > 0 && local < cnt) {
					// interior column: exactly the face normal box() uses, from the upper section
					float ex = 0, ey = 0, ez = 0;
					if (side == 0) {
						ex = s[iv * 13 + 9];
						ey = s[iv * 13 + 10];
						ez = s[iv * 13 + 11];
					} else if (side == 1) {
						ex = -s[iv * 13 + 3];
						ey = -s[iv * 13 + 4];
						ez = -s[iv * 13 + 5];
					} else if (side == 2) {
						ex = -s[iv * 13 + 9];
						ey = -s[iv * 13 + 10];
						ez = -s[iv * 13 + 11];
					} else {
						ex = s[iv * 13 + 3];
						ey = s[iv * 13 + 4];
						ez = s[iv * 13 + 5];
					}
					if (Math.abs(nx[idx] - ex) >= 1.0E-5F || Math.abs(ny[idx] - ey) >= 1.0E-5F || Math.abs(nz[idx] - ez) >= 1.0E-5F) {
						throw new AssertionError(tag + ": interior normal at (" + col + "," + row + ") is not box()'s face normal");
					}
				}
			}
		}
		ok("normals-" + tag);
	}

	// Check 5: the grid wraps — seam u continuous with column 0, column 0 exactly at the +R+F corner, and the last
	// column one uniform step from column 0 on the surface (the same step as the columns before it).
	private static void wrap(String tag, float[] s, int n, float gw, float w, float d, float u0, float v0, float inf,
			int cols, int[] colBounds, int[] rowBounds, float[] x, float[] y, float[] z) {
		float[][][] q = corners(s, n, gw, d, inf);
		float[] uvSeam = new float[8], uvFirst = new float[8];
		for (int row = 0; row < ROWS; row++) {
			GarmentSurface.cellUv(cols - 1, row, cols, ROWS, s, n, w, d, u0, v0, uvSeam);
			GarmentSurface.cellUv(0, row, cols, ROWS, s, n, w, d, u0, v0, uvFirst);
			// the seam cell ends where column 0's front u starts: u0+d on both sides
			if (Math.abs(uvSeam[2] - (u0 + d)) >= 1.0E-6F || Math.abs(uvFirst[0] - (u0 + d)) >= 1.0E-6F) {
				throw new AssertionError(tag + ": seam u not continuous at row " + row + " (" + uvSeam[2] + " vs " + uvFirst[0] + ")");
			}
			// column 0 is exactly the +R+F corner of this row
			int iv = -1;
			for (int i = 0; i < n - 1; i++) {
				if (row <= rowBounds[i + 1]) {
					iv = i;
					break;
				}
			}
			float alpha = (float) (row - rowBounds[iv]) / (rowBounds[iv + 1] - rowBounds[iv]);
			float ex = lerp(q[iv][0][0], q[iv + 1][0][0], alpha), ey = lerp(q[iv][0][1], q[iv + 1][0][1], alpha),
					ez = lerp(q[iv][0][2], q[iv + 1][0][2], alpha);
			float d0 = dist(x[row * cols], y[row * cols], z[row * cols], ex, ey, ez);
			if (d0 >= 1.0E-5F) {
				throw new AssertionError(tag + ": column 0 at row " + row + " is " + d0 + " from the +R+F corner");
			}
			// last column one uniform step from column 0, matching the step between the two columns before it
			float stepIn = dist(x[row * cols + cols - 1], y[row * cols + cols - 1], z[row * cols + cols - 1],
					x[row * cols + cols - 2], y[row * cols + cols - 2], z[row * cols + cols - 2]);
			float stepSeam = dist(x[row * cols + cols - 1], y[row * cols + cols - 1], z[row * cols + cols - 1], x[row * cols],
					y[row * cols], z[row * cols]);
			if (stepIn <= 0 || Math.abs(stepSeam - stepIn) >= 1.0E-5F) {
				throw new AssertionError(tag + ": wrap step " + stepSeam + " != interior step " + stepIn + " at row " + row);
			}
		}
		ok("wrap-" + tag);
	}

	// Check 6: inflating by inf moves points outward by inf/16 (interior columns) and the caps as box() does.
	// On the straight box every section shares its frame, so an interior column's displacement is exactly delta along
	// its face normal. On the bent limb the frames rotate between sections, so the point moves to where box() would
	// draw it at this inflation instead: the bilinear place on both builds' quads — checked as an exact displacement.
	private static void inflate(String tag, float[] s, int n, float gw, float w, float d, float inf, int cols,
			int[] colBounds, int[] rowBounds, float[] x, float[] y, float[] z, float[] nx, float[] ny, float[] nz) {
		float[] x0 = new float[cols * ROWS], y0 = new float[cols * ROWS], z0 = new float[cols * ROWS];
		GarmentSurface.build(s, n, gw, w, d, 0, 0, 0, cols, ROWS, x0, y0, z0, new float[cols * ROWS], new float[cols * ROWS],
				new float[cols * ROWS]);
		float delta = inf / 16;
		float[][][] qI = corners(s, n, gw, d, inf), qZ = corners(s, n, gw, d, 0);
		boolean straight = "straight".equals(tag);
		for (int row = 0; row < ROWS; row++) {
			int iv = 0;
			while (iv < n - 2 && row >= rowBounds[iv + 1]) {
				iv++;
			}
			float alpha = (float) (row - rowBounds[iv]) / (rowBounds[iv + 1] - rowBounds[iv]);
			for (int m = 0; m < 4; m++) {
				int cnt = colBounds[m + 1] - colBounds[m];
				for (int col = colBounds[m] + 1; col < colBounds[m + 1]; col++) {
					int idx = row * cols + col;
					float sx = x[idx] - x0[idx], sy = y[idx] - y0[idx], sz = z[idx] - z0[idx];
					float dot = sx * nx[idx] + sy * ny[idx] + sz * nz[idx];
					if (dot <= 0) {
						throw new AssertionError(tag + ": inflation at (" + col + "," + row + ") moved inward (dot " + dot + ")");
					}
					if (straight) {
						if (Math.abs(dot - delta) >= 1.0E-6F) {
							throw new AssertionError(tag + ": inflation at (" + col + "," + row + ") moved " + dot + ", expected " + delta);
						}
					} else {
						// the displacement must equal the bilinear mix of the two builds' corner deltas
						int a = m, b = (m + 1) & 3;
						float sc = (float) (col - colBounds[m]) / cnt;
						float ex = 0, ey = 0, ez = 0;
						for (int e = 0; e < 3; e++) {
							float ti = lerp(lerp(qI[iv][a][e], qI[iv][b][e], sc), lerp(qI[iv + 1][a][e], qI[iv + 1][b][e], sc), alpha);
							float tz = lerp(lerp(qZ[iv][a][e], qZ[iv][b][e], sc), lerp(qZ[iv + 1][a][e], qZ[iv + 1][b][e], sc), alpha);
							if (e == 0) {
								ex = ti - tz;
							} else if (e == 1) {
								ey = ti - tz;
							} else {
								ez = ti - tz;
							}
						}
						if (Math.abs(sx - ex) >= 1.0E-6F || Math.abs(sy - ey) >= 1.0E-6F || Math.abs(sz - ez) >= 1.0E-6F) {
							throw new AssertionError(tag + ": inflation at (" + col + "," + row + ") moved (" + sx + "," + sy + "," + sz
									+ "), box()'s quads say (" + ex + "," + ey + "," + ez + ")");
						}
					}
				}
			}
		}
		// the first section's centre moves by +u * cap and the last by -u * cap (r and f are perpendicular to u)
		for (int col = 0; col < cols; col++) {
			int i0 = col, iN = (ROWS - 1) * cols + col;
			float dTop = (x[i0] - x0[i0]) * s[6] + (y[i0] - y0[i0]) * s[7] + (z[i0] - z0[i0]) * s[8];
			float dBot = (x[iN] - x0[iN]) * s[(n - 1) * 13 + 6] + (y[iN] - y0[iN]) * s[(n - 1) * 13 + 7]
					+ (z[iN] - z0[iN]) * s[(n - 1) * 13 + 8];
			if (Math.abs(dTop - delta) >= 1.0E-6F || Math.abs(dBot + delta) >= 1.0E-6F) {
				throw new AssertionError(tag + ": cap shift at column " + col + " is " + dTop + "/" + dBot + ", expected " + delta
						+ "/-" + delta);
			}
		}
		ok("inflate-" + tag);
	}

	// ---- box()'s geometry, re-implemented from the BodyRig excerpt --------------------------------

	// Per-section corners with the cap shift, in box()'s order +R+F, -R+F, -R-F, +R-F.
	private static float[][][] corners(float[] s, int n, float gw, float d, float inf) {
		float hw = (gw / 2 + inf) / 16, hd = (d / 2 + inf) / 16, cap = inf / 16;
		float[][][] q = new float[n][4][3];
		for (int i = 0; i < n; i++) {
			int b = i * 13;
			float cx = s[b], cy = s[b + 1], cz = s[b + 2];
			if (i == 0) {
				cx += s[b + 6] * cap;
				cy += s[b + 7] * cap;
				cz += s[b + 8] * cap;
			} else if (i == n - 1) {
				cx -= s[b + 6] * cap;
				cy -= s[b + 7] * cap;
				cz -= s[b + 8] * cap;
			}
			float rx = s[b + 3] * hw, ry = s[b + 4] * hw, rz = s[b + 5] * hw;
			float fx = s[b + 9] * hd, fy = s[b + 10] * hd, fz = s[b + 11] * hd;
			q[i][0][0] = cx + rx + fx;
			q[i][0][1] = cy + ry + fy;
			q[i][0][2] = cz + rz + fz;
			q[i][1][0] = cx - rx + fx;
			q[i][1][1] = cy - ry + fy;
			q[i][1][2] = cz - rz + fz;
			q[i][2][0] = cx - rx - fx;
			q[i][2][1] = cy - ry - fy;
			q[i][2][2] = cz - rz - fz;
			q[i][3][0] = cx + rx - fx;
			q[i][3][1] = cy + ry - fy;
			q[i][3][2] = cz + rz - fz;
		}
		return q;
	}

	// ---- small geometry helpers ------------------------------------------------------------------

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	private static float dist(float px, float py, float pz, float ax, float ay, float az) {
		float dx = px - ax, dy = py - ay, dz = pz - az;
		return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	// Distance from a point to a triangle (Ericson, Real-Time Collision Detection, ClosestPtPointTriangle): the
	// orthogonal projection when it lands on the face, else the closest vertex or edge point.
	private static float distTri(float px, float py, float pz, float[] a, float[] b, float[] c) {
		float abx = b[0] - a[0], aby = b[1] - a[1], abz = b[2] - a[2];
		float acx = c[0] - a[0], acy = c[1] - a[1], acz = c[2] - a[2];
		float apx = px - a[0], apy = py - a[1], apz = pz - a[2];
		float d1 = abx * apx + aby * apy + abz * apz;
		float d2 = acx * apx + acy * apy + acz * apz;
		if (d1 <= 0 && d2 <= 0) {
			return dist(px, py, pz, a[0], a[1], a[2]);
		}
		float bpx = px - b[0], bpy = py - b[1], bpz = pz - b[2];
		float d3 = abx * bpx + aby * bpy + abz * bpz;
		float d4 = acx * bpx + acy * bpy + acz * bpz;
		if (d3 >= 0 && d4 <= d3) {
			return dist(px, py, pz, b[0], b[1], b[2]);
		}
		float vc = d1 * d4 - d3 * d2;
		if (vc <= 0 && d1 >= 0 && d3 <= 0) {
			float v = d1 / (d1 - d3);
			return dist(px, py, pz, a[0] + abx * v, a[1] + aby * v, a[2] + abz * v);
		}
		float cpx = px - c[0], cpy = py - c[1], cpz = pz - c[2];
		float d5 = abx * cpx + aby * cpy + abz * cpz;
		float d6 = acx * cpx + acy * cpy + acz * cpz;
		if (d6 >= 0 && d5 <= d6) {
			return dist(px, py, pz, c[0], c[1], c[2]);
		}
		float vb = d5 * d2 - d1 * d6;
		if (vb <= 0 && d2 >= 0 && d6 <= 0) {
			float w = d2 / (d2 - d6);
			return dist(px, py, pz, a[0] + acx * w, a[1] + acy * w, a[2] + acz * w);
		}
		float va = d3 * d6 - d5 * d4;
		if (va <= 0 && (d4 - d3) >= (d5 - d6)) {
			float w = (d4 - d3) / ((d4 - d3) + (d5 - d6));
			return dist(px, py, pz, b[0] + (c[0] - b[0]) * w, b[1] + (c[1] - b[1]) * w, b[2] + (c[2] - b[2]) * w);
		}
		float denom = 1 / (va + vb + vc);
		float v = vb * denom, w = vc * denom;
		return dist(px, py, pz, a[0] + abx * v + acx * w, a[1] + aby * v + acy * w, a[2] + abz * v + acz * w);
	}

	private static void ok(String name) {
		System.out.println("OK " + name);
	}

	private static void eq(String name, int expect, int actual) {
		if (expect != actual) {
			throw new AssertionError(name + ": expected " + expect + ", got " + actual);
		}
	}
}