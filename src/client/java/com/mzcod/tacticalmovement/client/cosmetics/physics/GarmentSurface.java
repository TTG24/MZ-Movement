package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The garment's rest surface, as a fine grid the cloth solver can simulate.
 *
 * BodyRig.box() draws each piece as four side quads between consecutive sections (plus top and bottom caps), with the
 * corners placed from each section's centre, right/up/front axes and the inflation. This class puts grid points on
 * exactly those quads: every row sits between two sections, and its point is the linear interpolation of the corners of
 * box()'s quad — box() draws a straight quad between two sections, so a point between sections lies on the straight
 * line between the corresponding corners, and interpolating the corner positions linearly (never interpolating the
 * frame and rebuilding the corner, which would not match box()) puts the rest points on the drawn surface.
 *
 * The grid wraps: columns go around the perimeter starting at the +R+F corner, then along the front (+F) face to -R+F,
 * the left (-R) face to -R-F, the back (-F) face to +R-F, the right (+R) face back toward the start. A column sits
 * exactly at every corner so no cell spans two faces, and the grid wraps: column cols-1's right neighbour is column 0.
 * Rows run from the first section's row to the last, with a row exactly at every section (as long as `rows` allows one
 * per interval; build() gives every interval between sections at least one row segment).
 *
 * Index i = row * cols + col. Sections are flat floats of 13 per section, in BodyRig's Section order — cx, cy, cz,
 * rx, ry, rz, ux, uy, uz, fx, fy, fz, row — already mirrored for left limbs by the caller, exactly as box() receives
 * them. Pure Java, no Minecraft types, so the solver can use it anywhere.
 */
public final class GarmentSurface {
	private GarmentSurface() {
	}

	/** Floats per section: centre, the right, up and front axes, and the texture row in pixels. */
	public static final int STRIDE = 13;

	/**
	 * Grid columns around the perimeter of a w x d pixel box at about one column per `step` pixels, with a column
	 * exactly at each of the 4 corners (so no grid cell spans two faces). At least 1 column per face side.
	 */
	public static int cols(float w, float d, float step) {
		int total = 0;
		total += sideSegments(w, step);
		total += sideSegments(d, step);
		total += sideSegments(w, step);
		total += sideSegments(d, step);
		return Math.max(4, total);
	}

	/** At least 1 segment (so 2 columns, the corners shared) per face side, about one segment per `step` pixels. */
	private static int sideSegments(float len, float step) {
		int n = step > 0 ? Math.round(len / step) : 1;
		return Math.max(1, n);
	}

	/**
	 * Grid rows from the first section's row to the last section's row at about one row per `step` pixels, with a row
	 * exactly at every section (n sections), at least 2.
	 */
	public static int rows(float[] sections, int n, float step) {
		if (n < 2) {
			return 2;
		}
		int total = 1;
		for (int i = 0; i < n - 1; i++) {
			total += sideSegments(Math.abs(sectionRow(sections, i + 1) - sectionRow(sections, i)), step);
		}
		return Math.max(2, total);
	}

	/**
	 * Fills the rest points and outward normals of the grid: column order going AROUND the box starting at the +R+F
	 * corner, then along the front face to -R+F, the left (-R) face to -R-F, the back to +R-F, the right face back
	 * toward the start (the last column is next to column 0: the grid wraps). Row r lies at texture row row(r) between
	 * two sections: the point is box()'s corner positions interpolated linearly at that row and at this column's place
	 * along its face, exactly where box()'s quad puts the surface. The first and last sections' centres move by cap =
	 * inf/16 along u exactly as in box(). Normals are the face normals box() uses (f front, -f back, r right, -r left,
	 * taken from the upper section of the pair as box() does); corner columns get the normalised average of their two
	 * faces' normals.
	 *
	 * x, y, z, nx, ny, nz each need cols * rows floats. Use cols() and rows() for the grid size; cols must be at least
	 * 4 (one column segment per face side, as cols() guarantees). u0 and v0 only matter for cellUv; the surface itself
	 * does not depend on them.
	 */
	public static void build(float[] sections, int n, float geometryWidth, float w, float d, float u0, float v0, float inf,
			int cols, int rows, float[] x, float[] y, float[] z, float[] nx, float[] ny, float[] nz) {
		if (n < 2 || rows < 2 || cols < 4) {
			return;
		}
		float hw = (geometryWidth / 2 + inf) / 16, hd = (d / 2 + inf) / 16, cap = inf / 16;
		// Column boundaries around the perimeter: where each face side starts, at least 1 segment per side.
		int s0 = sideSegs(cols, w, d, 0), s1 = sideSegs(cols, w, d, 1), s2 = sideSegs(cols, w, d, 2), s3 = sideSegs(cols, w, d, 3);
		int b1 = s0, b2 = s0 + s1, b3 = s0 + s1 + s2;
		for (int row = 0; row < rows; row++) {
			// The interval between sections this row lies in, and how far down it is (0 at the upper, 1 at the lower).
			int i = 0;
			while (i < n - 2 && row >= rowBound(sections, n, rows, i + 1)) {
				i++;
			}
			int g0 = rowBound(sections, n, rows, i), g1 = rowBound(sections, n, rows, i + 1);
			float alpha = g1 > g0 ? (float) (row - g0) / (g1 - g0) : 0f;
			// The two sections' box() corners for this interval: cap-shifted centres, +- r*hw, +- f*hd, in the order
			// +R+F, -R+F, -R-F, +R-F — the same corners box()'s quads use.
			float tcx = sectionX(sections, i), tcy = sectionY(sections, i), tcz = sectionZ(sections, i);
			if (i == 0) {
				tcx += sectionUX(sections, i) * cap;
				tcy += sectionUY(sections, i) * cap;
				tcz += sectionUZ(sections, i) * cap;
			}
			float trx = sectionRX(sections, i) * hw, tryy = sectionRY(sections, i) * hw, trz = sectionRZ(sections, i) * hw;
			float tfx = sectionFX(sections, i) * hd, tfy = sectionFY(sections, i) * hd, tfz = sectionFZ(sections, i) * hd;
			float t0x = tcx + trx + tfx, t0y = tcy + tryy + tfy, t0z = tcz + trz + tfz; // +R+F
			float t1x = tcx - trx + tfx, t1y = tcy - tryy + tfy, t1z = tcz - trz + tfz; // -R+F
			float t2x = tcx - trx - tfx, t2y = tcy - tryy - tfy, t2z = tcz - trz - tfz; // -R-F
			float t3x = tcx + trx - tfx, t3y = tcy + tryy - tfy, t3z = tcz + trz - tfz; // +R-F
			int k = i + 1;
			float bcx = sectionX(sections, k), bcy = sectionY(sections, k), bcz = sectionZ(sections, k);
			if (k == n - 1) {
				bcx -= sectionUX(sections, k) * cap;
				bcy -= sectionUY(sections, k) * cap;
				bcz -= sectionUZ(sections, k) * cap;
			}
			float brx = sectionRX(sections, k) * hw, bry = sectionRY(sections, k) * hw, brz = sectionRZ(sections, k) * hw;
			float bfx = sectionFX(sections, k) * hd, bfy = sectionFY(sections, k) * hd, bfz = sectionFZ(sections, k) * hd;
			float b0x = bcx + brx + bfx, b0y = bcy + bry + bfy, b0z = bcz + brz + bfz;
			float b1x = bcx - brx + bfx, b1y = bcy - bry + bfy, b1z = bcz - brz + bfz;
			float b2x = bcx - brx - bfx, b2y = bcy - bry - bfy, b2z = bcz - brz - bfz;
			float b3x = bcx + brx - bfx, b3y = bcy + bry - bfy, b3z = bcz + brz - bfz;
			// This row's four corners: box()'s corner positions interpolated linearly between the two sections.
			float c0x = t0x + (b0x - t0x) * alpha, c0y = t0y + (b0y - t0y) * alpha, c0z = t0z + (b0z - t0z) * alpha;
			float c1x = t1x + (b1x - t1x) * alpha, c1y = t1y + (b1y - t1y) * alpha, c1z = t1z + (b1z - t1z) * alpha;
			float c2x = t2x + (b2x - t2x) * alpha, c2y = t2y + (b2y - t2y) * alpha, c2z = t2z + (b2z - t2z) * alpha;
			float c3x = t3x + (b3x - t3x) * alpha, c3y = t3y + (b3y - t3y) * alpha, c3z = t3z + (b3z - t3z) * alpha;
			// The face normals box() uses for this interval, taken from the upper section as box() does.
			float fnx = sectionFX(sections, i), fny = sectionFY(sections, i), fnz = sectionFZ(sections, i);
			float rnx = sectionRX(sections, i), rny = sectionRY(sections, i), rnz = sectionRZ(sections, i);
			for (int col = 0; col < cols; col++) {
				// Which face side this column is on, and its place s along that side (0 at the side's first corner).
				int side, lo, cnt;
				if (col < b1) {
					side = 0;
					lo = 0;
					cnt = s0;
				} else if (col < b2) {
					side = 1;
					lo = b1;
					cnt = s1;
				} else if (col < b3) {
					side = 2;
					lo = b2;
					cnt = s2;
				} else {
					side = 3;
					lo = b3;
					cnt = s3;
				}
				int local = col - lo;
				float s = cnt > 0 ? (float) local / cnt : 0f;
				// The face's two corners: front 0->1, left 1->2, back 2->3, right 3->0.
				float ax, ay, az, bx2, by2, bz2;
				if (side == 0) {
					ax = c0x;
					ay = c0y;
					az = c0z;
					bx2 = c1x;
					by2 = c1y;
					bz2 = c1z;
				} else if (side == 1) {
					ax = c1x;
					ay = c1y;
					az = c1z;
					bx2 = c2x;
					by2 = c2y;
					bz2 = c2z;
				} else if (side == 2) {
					ax = c2x;
					ay = c2y;
					az = c2z;
					bx2 = c3x;
					by2 = c3y;
					bz2 = c3z;
				} else {
					ax = c3x;
					ay = c3y;
					az = c3z;
					bx2 = c0x;
					by2 = c0y;
					bz2 = c0z;
				}
				// Along the face, then down between the sections: the point on box()'s quad.
				float px = ax + (bx2 - ax) * s, py = ay + (by2 - ay) * s, pz = az + (bz2 - az) * s;
				int idx = row * cols + col;
				x[idx] = px;
				y[idx] = py;
				z[idx] = pz;
				// Normal: the face's, or the two faces' average at a corner column, normalised.
				float dirx, diry, dirz;
				if (side == 0 || side == 2) {
					float sgn = side == 0 ? 1 : -1;
					dirx = fnx * sgn;
					diry = fny * sgn;
					dirz = fnz * sgn;
				} else {
					float sgn = side == 3 ? 1 : -1;
					dirx = rnx * sgn;
					diry = rny * sgn;
					dirz = rnz * sgn;
				}
				if (local == 0 || local == cnt) {
					int other = local == 0 ? (side + 3) & 3 : (side + 1) & 3;
					float ox, oy, oz;
					if (other == 0 || other == 2) {
						float sgn = other == 0 ? 1 : -1;
						ox = fnx * sgn;
						oy = fny * sgn;
						oz = fnz * sgn;
					} else {
						float sgn = other == 3 ? 1 : -1;
						ox = rnx * sgn;
						oy = rny * sgn;
						oz = rnz * sgn;
					}
					dirx += ox;
					diry += oy;
					dirz += oz;
				}
				float len = (float) Math.sqrt(dirx * dirx + diry * diry + dirz * dirz);
				if (len > 1.0E-8F) {
					dirx /= len;
					diry /= len;
					dirz /= len;
				}
				nx[idx] = dirx;
				ny[idx] = diry;
				nz[idx] = dirz;
			}
		}
	}

	/**
	 * Texture coordinates (pixels) of the 4 corners of grid cell (col, row) -> (col+1, row+1), in the order
	 * (col,row), (col+1,row), (col+1,row+1), (col,row+1), exactly matching box()'s quads: u from the face layout
	 * (front u0+d..u0+d+w, left u0+d+w..u0+2d+w, back u0+2d+w..u0+2d+2w, right u0..u0+d, each in the direction the
	 * column walk goes around the box, so each cell's u direction matches box()'s quad corner order), v = v0 + d + the
	 * texture row. Each cell lies on one face: the face is the one the cell's column starts on, and a corner column
	 * takes that face's u at its edge (the same 3D corner has the next face's u at its start, exactly as box()'s two
	 * quads meet there with different UVs). The wrapping cell (col == cols-1) ends at s = 1 on the right face, u0+d,
	 * which is also where column 0's front u starts, so the texture runs on continuously around the box. out8 needs
	 * 8 floats.
	 */
	public static void cellUv(int col, int row, int cols, int rows, float[] sections, int n, float w, float d, float u0,
			float v0, float[] out8) {
		if (n < 2 || rows < 2 || cols < 4) {
			return;
		}
		int s0 = sideSegs(cols, w, d, 0), s1 = sideSegs(cols, w, d, 1), s2 = sideSegs(cols, w, d, 2), s3 = sideSegs(cols, w, d, 3);
		int b1 = s0, b2 = s0 + s1, b3 = s0 + s1 + s2;
		// The face this cell is on: the one its column starts on, so a cell never tears between two texture strips.
		int side, lo, cnt;
		if (col < b1) {
			side = 0;
			lo = 0;
			cnt = s0;
		} else if (col < b2) {
			side = 1;
			lo = b1;
			cnt = s1;
		} else if (col < b3) {
			side = 2;
			lo = b2;
			cnt = s2;
		} else {
			side = 3;
			lo = b3;
			cnt = s3;
		}
		for (int corner = 0; corner < 4; corner++) {
			int gc = corner == 1 || corner == 2 ? col + 1 : col;
			int gr = corner == 2 || corner == 3 ? row + 1 : row;
			float s = cnt > 0 ? (float) (gc - lo) / cnt : 0f;
			float u;
			if (side == 0) {
				u = u0 + d + s * w;
			} else if (side == 1) {
				u = u0 + d + w + s * d;
			} else if (side == 2) {
				u = u0 + 2 * d + w + s * w;
			} else {
				u = u0 + s * d;
			}
			out8[corner * 2] = u;
			out8[corner * 2 + 1] = v0 + d + rowTexture(sections, n, rows, gr);
		}
	}

	/**
	 * How many of the `cols` column segments one face side gets: proportional to the side's length (front and back w,
	 * left and right d), at least one, so the corners keep their columns. Ties go to the earlier side, which keeps the
	 * split deterministic.
	 */
	private static int sideSegs(int cols, float w, float d, int side) {
		float total = 2 * (w + d);
		if (cols <= 4 || total <= 0) {
			return 1;
		}
		int extra = cols - 4;
		int floors = 0;
		for (int k = 0; k < 4; k++) {
			floors += (int) (extra * sideLen(w, d, k) / total);
		}
		int need = extra - floors;
		float q = extra * sideLen(w, d, side) / total;
		float rem = q - (int) q;
		int rank = 0;
		for (int k = 0; k < 4; k++) {
			float qk = extra * sideLen(w, d, k) / total;
			float rk = qk - (int) qk;
			if (rk > rem || (rk == rem && k < side)) {
				rank++;
			}
		}
		return 1 + (int) q + (rank < need ? 1 : 0);
	}

	private static float sideLen(float w, float d, int side) {
		return side == 1 || side == 3 ? d : w;
	}

	/**
	 * The grid row index of the boundary at section k (k = 0..n-1). Every section gets a row of its own: each interval
	 * between consecutive sections gets at least one segment and the rows left over go to the intervals with the
	 * biggest row span (largest remainder, ties to the earlier interval). If rows cannot cover every section (rows < n)
	 * or all sections sit at one row, the rows are spread evenly instead.
	 */
	private static int rowBound(float[] sections, int n, int rows, int k) {
		float r0 = sectionRow(sections, 0);
		float span = sectionRow(sections, n - 1) - r0;
		if (n < 2 || rows < n || span <= 0) {
			return n < 2 ? 0 : Math.round((float) k * (rows - 1) / (n - 1));
		}
		int extra = rows - n;
		int floors = 0;
		for (int j = 0; j < n - 1; j++) {
			floors += (int) (extra * rowSpan(sections, j) / span);
		}
		int need = extra - floors;
		int bound = k;
		for (int j = 0; j < k; j++) {
			float q = extra * rowSpan(sections, j) / span;
			int fl = (int) q;
			float rem = q - fl;
			int rank = 0;
			for (int m = 0; m < n - 1; m++) {
				float qm = extra * rowSpan(sections, m) / span;
				float rm = qm - (int) qm;
				if (rm > rem || (rm == rem && m < j)) {
					rank++;
				}
			}
			bound += fl + (rank < need ? 1 : 0);
		}
		return bound;
	}

	private static float rowSpan(float[] sections, int j) {
		return sectionRow(sections, j + 1) - sectionRow(sections, j);
	}

	/**
	 * The columns at the four corners, in going-around order: +R+F (always 0), -R+F, -R-F, +R-F (the cloth physics draws
	 * the caps between them).
	 */
	public static void corners(int cols, float w, float d, int[] out4) {
		out4[0] = 0;
		out4[1] = sideSegs(cols, w, d, 0);
		out4[2] = out4[1] + sideSegs(cols, w, d, 1);
		out4[3] = out4[2] + sideSegs(cols, w, d, 2);
	}

	/** How far down the part grid row gr is, as a texture row in pixels (the first section's row at gr 0). */
	public static float rowPixels(float[] sections, int n, int rows, int gr) {
		return rowTexture(sections, n, rows, gr);
	}

	/** The texture row (pixels) of grid row gr, on the same layout build() uses. */
	private static float rowTexture(float[] sections, int n, int rows, int gr) {
		if (gr <= 0) {
			return sectionRow(sections, 0);
		}
		if (gr >= rows) {
			return sectionRow(sections, n - 1);
		}
		int i = 0;
		while (i < n - 2 && gr >= rowBound(sections, n, rows, i + 1)) {
			i++;
		}
		int g0 = rowBound(sections, n, rows, i), g1 = rowBound(sections, n, rows, i + 1);
		float alpha = g1 > g0 ? (float) (gr - g0) / (g1 - g0) : 0f;
		float r0 = sectionRow(sections, i);
		return r0 + alpha * (sectionRow(sections, i + 1) - r0);
	}

	private static float sectionRow(float[] s, int k) {
		return s[k * STRIDE + 12];
	}

	private static float sectionX(float[] s, int k) {
		return s[k * STRIDE + 0];
	}

	private static float sectionY(float[] s, int k) {
		return s[k * STRIDE + 1];
	}

	private static float sectionZ(float[] s, int k) {
		return s[k * STRIDE + 2];
	}

	private static float sectionRX(float[] s, int k) {
		return s[k * STRIDE + 3];
	}

	private static float sectionRY(float[] s, int k) {
		return s[k * STRIDE + 4];
	}

	private static float sectionRZ(float[] s, int k) {
		return s[k * STRIDE + 5];
	}

	private static float sectionUX(float[] s, int k) {
		return s[k * STRIDE + 6];
	}

	private static float sectionUY(float[] s, int k) {
		return s[k * STRIDE + 7];
	}

	private static float sectionUZ(float[] s, int k) {
		return s[k * STRIDE + 8];
	}

	private static float sectionFX(float[] s, int k) {
		return s[k * STRIDE + 9];
	}

	private static float sectionFY(float[] s, int k) {
		return s[k * STRIDE + 10];
	}

	private static float sectionFZ(float[] s, int k) {
		return s[k * STRIDE + 11];
	}
}