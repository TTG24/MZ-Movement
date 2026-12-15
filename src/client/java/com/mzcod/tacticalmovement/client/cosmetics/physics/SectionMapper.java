package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * Places a part's mesh (part-local pixels: x across, + toward the wearer's right; row down the part; z deep, + toward the
 * back) onto the posed body, through the same sections BodyRig draws its boxes through (BodyRig.garmentSections' float
 * layout).
 *
 * <p>The mesh already carries the part's shape (BodyProfile's profile, the figure's bust and seat), so the sections'
 * right and front axes are used for their DIRECTIONS only (normalised; the human profile scales them to make a part
 * narrower or wider, and that shape is in the mesh, not here). Between sections the centres follow a Catmull-Rom curve
 * (cubic Hermite with central-difference tangents -- the non-uniform form, so straight sections stay exactly straight
 * however unevenly spaced the rows are -- clamped at the ends) and the frames a normalised lerp that is re-orthonormalised
 * at every point, so the mapped surface is continuous in position and in frame at every section row and turns smoothly
 * through an elbow or knee instead of folding. Outside the sections' rows the part continues straight along the end
 * section's own up. Pure Java, so the offline checks run exactly what the game would draw.
 */
public final class SectionMapper {
	/** Below this a squared length or a row gap counts as nothing (a zero axis, duplicate rows). */
	private static final double EPS = 1.0E-9;

	private int n;
	private float[] rows, cx, cy, cz;
	private float[] rx, ry, rz, ux, uy, uz, fx, fy, fz;
	private float[] tx, ty, tz;
	/** Per section: +1 when right = front x up (BodyRig's convention), -1 for a mirrored limb's sections. */
	private float[] hand;
	/** Scratch for map() (allocated once, so map itself allocates nothing). */
	private final double[] su = new double[3], sf = new double[3], sr = new double[3];

	/**
	 * Takes sections in BodyRig.garmentSections' float layout: n >= 2 sections of 13 floats (centre cx,cy,cz in blocks;
	 * right rx,ry,rz; up ux,uy,uz (pointing from the part's bottom toward its top); front fx,fy,fz; row in pixels down the
	 * part), top first, rows increasing. The right/front axes may be SCALED (the human profile scales them to make a part
	 * narrower or wider); the mapper uses their DIRECTIONS only (normalises), because the mesh already carries the shape.
	 * Copies what it needs (the input array can be reused or freed); allocation is fine here.
	 */
	/** The last row's centre and frame (map's cache), valid until set() changes the sections. */
	private final double[] cache = new double[12];
	private float cacheRow;
	private boolean cacheOk;

	public void set(float[] sections, int n) {
		cacheOk = false;
		if (sections == null || n < 1) {
			// nothing usable: one default section (a fixed frame at the origin) so map() still gives finite output
			alloc(1);
			rows[0] = 0;
			ux[0] = 0;
			uy[0] = 1;
			uz[0] = 0;
			fx[0] = 0;
			fy[0] = 0;
			fz[0] = -1; // front -Z with up +Y makes right = front x up = +X
			rx[0] = 1;
			ry[0] = 0;
			rz[0] = 0;
			hand[0] = 1;
			return;
		}
		int m = Math.min(n, sections.length / 13);
		if (m < 1) {
			set(null, 0);
			return;
		}
		alloc(m);

		// rows: finite and increasing is the contract; a non-finite row borrows the previous section's (or 0 for the first)
		float prevRow = 0;
		for (int i = 0; i < m; i++) {
			float r = sections[i * 13 + 12];
			if (!Float.isFinite(r)) {
				r = i > 0 ? prevRow : 0;
			}
			rows[i] = r;
			prevRow = r;
		}

		// centres: a non-finite centre borrows the previous section's; sections before the first valid one borrow that
		int firstValid = -1;
		for (int i = 0; i < m; i++) {
			int k = i * 13;
			if (Float.isFinite(sections[k]) && Float.isFinite(sections[k + 1]) && Float.isFinite(sections[k + 2])) {
				if (firstValid < 0) {
					firstValid = i;
				}
				cx[i] = sections[k];
				cy[i] = sections[k + 1];
				cz[i] = sections[k + 2];
			} else if (firstValid >= 0) {
				cx[i] = cx[i - 1];
				cy[i] = cy[i - 1];
				cz[i] = cz[i - 1];
			}
		}
		if (firstValid < 0) {
			firstValid = 0; // every centre junk: they were left at the origin, which is finite
		}
		for (int i = 0; i < firstValid; i++) {
			cx[i] = cx[firstValid];
			cy[i] = cy[firstValid];
			cz[i] = cz[firstValid];
		}

		// frames: normalised and re-orthonormalised (up kept exact, front made perpendicular to it, right re-derived from
		// the section's own handedness, so it stays the given right); a degenerate axis borrows a neighbour's or a default
		double[] u = new double[3], f = new double[3], r = new double[3], raw = new double[3];
		for (int i = 0; i < m; i++) {
			if (!readAxis(sections, i, 6, u)) {
				if (!borrowUp(u, i, sections)) {
					u[0] = 0;
					u[1] = 1;
					u[2] = 0;
				}
			}
			if (!readAxis(sections, i, 9, f)) {
				f[0] = f[1] = f[2] = 0;
			}
			project(f, u);
			if (!unit(f)) {
				// the given front is along up or junk: the neighbour's front projected, else any perpendicular of up
				if (!borrowFront(f, u, i, sections)) {
					perp(u, f);
				}
			}
			cross(f, u, r); // f x up: the direction the given right points (BodyRig: right = front.cross(up))
			double h = 1;
			if (readAxis(sections, i, 3, raw)) {
				h = raw[0] * r[0] + raw[1] * r[1] + raw[2] * r[2] >= 0 ? 1 : -1;
			} else if (i > 0) {
				h = hand[i - 1];
			}
			ux[i] = (float) u[0];
			uy[i] = (float) u[1];
			uz[i] = (float) u[2];
			fx[i] = (float) f[0];
			fy[i] = (float) f[1];
			fz[i] = (float) f[2];
			rx[i] = (float) (h * r[0]);
			ry[i] = (float) (h * r[1]);
			rz[i] = (float) (h * r[2]);
			hand[i] = (float) h;
		}

		// Catmull-Rom tangents (blocks per row): the central difference between the neighbouring sections, one-sided at
		// the ends (clamped). For a straight section every tangent is the exact slope, so the curve through it is exactly
		// the straight line however unevenly spaced the rows are; each node's one tangent is used by both of its segments,
		// so the curve is continuous in slope as well as position at every section row.
		for (int i = 0; i < m; i++) {
			int lo = i > 0 ? i - 1 : i, hi = i + 1 < m ? i + 1 : i;
			double d = rows[hi] - rows[lo];
			if (hi > lo && d > EPS) {
				tx[i] = (float) ((cx[hi] - cx[lo]) / d);
				ty[i] = (float) ((cy[hi] - cy[lo]) / d);
				tz[i] = (float) ((cz[hi] - cz[lo]) / d);
			} else {
				tx[i] = 0;
				ty[i] = 0;
				tz[i] = 0;
			}
		}
		n = m;
	}

	/**
	 * Part-local point (x across, + toward the wearer's right; row down; z deep, + toward the back; pixels) to world
	 * (blocks) into out[0..2], and the local normal (nx, ny, nz; ny along row-down, nz toward the back) to a world unit
	 * normal into out[3..5]. World point = centre(row) + right * x / 16 - front * z / 16 (z is toward the back = -front);
	 * world normal = right * nx - up * ny - front * nz, normalised. Allocates nothing.
	 */
	public void map(float x, float row, float z, float nx, float ny, float nz, float[] out) {
		if (!Float.isFinite(row)) {
			row = rows[0]; // junk in, finite out: answer at the top section
		}
		double ex, ey, ez; // the row's centre (blocks)
		double ax, ay, az, bx, by, bz, gx, gy, gz; // the row's frame: right, up, front
		// a mesh maps a whole ring of points on one row in a row: the row's centre and frame are worked out once
		if (cacheOk && row == cacheRow) {
			ex = cache[0]; ey = cache[1]; ez = cache[2];
			ax = cache[3]; ay = cache[4]; az = cache[5];
			bx = cache[6]; by = cache[7]; bz = cache[8];
			gx = cache[9]; gy = cache[10]; gz = cache[11];
		} else if (row <= rows[0]) {
			// at or above the top section: continue straight up along its own up, the frame unchanged
			double k = (rows[0] - row) * 0.0625;
			ex = cx[0] + ux[0] * k;
			ey = cy[0] + uy[0] * k;
			ez = cz[0] + uz[0] * k;
			ax = rx[0];
			ay = ry[0];
			az = rz[0];
			bx = ux[0];
			by = uy[0];
			bz = uz[0];
			gx = fx[0];
			gy = fy[0];
			gz = fz[0];
		} else if (row >= rows[n - 1]) {
			// at or below the last section: continue straight down along -up, the frame unchanged
			int i = n - 1;
			double k = (row - rows[i]) * 0.0625;
			ex = cx[i] - ux[i] * k;
			ey = cy[i] - uy[i] * k;
			ez = cz[i] - uz[i] * k;
			ax = rx[i];
			ay = ry[i];
			az = rz[i];
			bx = ux[i];
			by = uy[i];
			bz = uz[i];
			gx = fx[i];
			gy = fy[i];
			gz = fz[i];
		} else {
			int i = 0;
			while (i + 1 < n && row > rows[i + 1]) {
				i++;
			}
			int j = i + 1;
			double d = rows[j] - rows[i];
			double t = d > EPS ? (row - rows[i]) / d : 0; // duplicate rows: no division by zero
			t = t < 0 ? 0 : t > 1 ? 1 : t;
			// the centre: the Catmull-Rom curve (cubic Hermite) through the section centres
			double h00 = t * t * (2 * t - 3) + 1, h10 = t * t * (t - 2) + t, h01 = t * t * (3 - 2 * t), h11 = t * t * (t - 1);
			ex = h00 * cx[i] + h01 * cx[j] + d * (h10 * tx[i] + h11 * tx[j]);
			ey = h00 * cy[i] + h01 * cy[j] + d * (h10 * ty[i] + h11 * ty[j]);
			ez = h00 * cz[i] + h01 * cz[j] + d * (h10 * tz[i] + h11 * tz[j]);
			// the frame: normalised lerp of up and front; up kept exact, front made perpendicular to it, right
			// re-derived with this section's handedness, so at a section row it is exactly that section's frame
			su[0] = ux[i] + (ux[j] - ux[i]) * t;
			su[1] = uy[i] + (uy[j] - uy[i]) * t;
			su[2] = uz[i] + (uz[j] - uz[i]) * t;
			if (!unit(su)) {
				su[0] = ux[i];
				su[1] = uy[i];
				su[2] = uz[i];
				if (!unit(su)) {
					su[0] = ux[j];
					su[1] = uy[j];
					su[2] = uz[j];
					if (!unit(su)) {
						su[0] = 0;
						su[1] = 1;
						su[2] = 0;
					}
				}
			}
			sf[0] = fx[i] + (fx[j] - fx[i]) * t;
			sf[1] = fy[i] + (fy[j] - fy[i]) * t;
			sf[2] = fz[i] + (fz[j] - fz[i]) * t;
			project(sf, su);
			if (!unit(sf)) {
				sf[0] = fx[i];
				sf[1] = fy[i];
				sf[2] = fz[i];
				project(sf, su);
				if (!unit(sf)) {
					sf[0] = fx[j];
					sf[1] = fy[j];
					sf[2] = fz[j];
					project(sf, su);
					if (!unit(sf)) {
						perp(su, sf);
					}
				}
			}
			cross(sf, su, sr);
			double h = hand[i];
			sr[0] *= h;
			sr[1] *= h;
			sr[2] *= h;
			if (!unit(sr)) { // front along up (cannot happen with orthonormal inputs; kept for safety)
				perp(su, sr);
				if (sr[0] * rx[i] + sr[1] * ry[i] + sr[2] * rz[i] < 0) {
					sr[0] = -sr[0];
					sr[1] = -sr[1];
					sr[2] = -sr[2];
				}
			}
			ax = sr[0];
			ay = sr[1];
			az = sr[2];
			bx = su[0];
			by = su[1];
			bz = su[2];
			gx = sf[0];
			gy = sf[1];
			gz = sf[2];
		}
		cacheRow = row;
		cacheOk = true;
		cache[0] = ex; cache[1] = ey; cache[2] = ez;
		cache[3] = ax; cache[4] = ay; cache[5] = az;
		cache[6] = bx; cache[7] = by; cache[8] = bz;
		cache[9] = gx; cache[10] = gy; cache[11] = gz;
		// x across along the right, z toward the back against the front
		double wx = ex + ax * (x * 0.0625) - gx * (z * 0.0625);
		double wy = ey + ay * (x * 0.0625) - gy * (z * 0.0625);
		double wz = ez + az * (x * 0.0625) - gz * (z * 0.0625);
		if (!Double.isFinite(wx) || !Double.isFinite(wy) || !Double.isFinite(wz)) {
			wx = ex;
			wy = ey;
			wz = ez; // junk x or z in: finite out (the row's centre)
		}
		out[0] = (float) wx;
		out[1] = (float) wy;
		out[2] = (float) wz;
		// the normal: ny is along row-down (= -up), nz toward the back (= -front)
		double px = ax * nx - bx * ny - gx * nz;
		double py = ay * nx - by * ny - gy * nz;
		double pz = az * nx - bz * ny - gz * nz;
		double l = px * px + py * py + pz * pz;
		if (Double.isFinite(l) && l > EPS) {
			l = Math.sqrt(l);
			out[3] = (float) (px / l);
			out[4] = (float) (py / l);
			out[5] = (float) (pz / l);
		} else {
			out[3] = 0;
			out[4] = 0;
			out[5] = 0; // junk normal in: finite out
		}
	}

	private void alloc(int m) {
		n = m;
		rows = new float[m];
		cx = new float[m];
		cy = new float[m];
		cz = new float[m];
		rx = new float[m];
		ry = new float[m];
		rz = new float[m];
		ux = new float[m];
		uy = new float[m];
		uz = new float[m];
		fx = new float[m];
		fy = new float[m];
		fz = new float[m];
		tx = new float[m];
		ty = new float[m];
		tz = new float[m];
		hand = new float[m];
	}

	/** Copies section i's raw axis at `off` into v, normalised; false if it is not usable. */
	private static boolean readAxis(float[] s, int i, int off, double[] v) {
		v[0] = s[i * 13 + off];
		v[1] = s[i * 13 + off + 1];
		v[2] = s[i * 13 + off + 2];
		return unit(v);
	}

	/** Normalises v in place; false (v left as it was) if its length is nothing or not finite. */
	private static boolean unit(double[] v) {
		double l = v[0] * v[0] + v[1] * v[1] + v[2] * v[2];
		if (!Double.isFinite(l) || !(l > EPS)) {
			return false;
		}
		l = Math.sqrt(l);
		v[0] /= l;
		v[1] /= l;
		v[2] /= l;
		return true;
	}

	/** Removes v's component along `against` (so v is perpendicular to it). */
	private static void project(double[] v, double[] against) {
		double d = v[0] * against[0] + v[1] * against[1] + v[2] * against[2];
		v[0] -= against[0] * d;
		v[1] -= against[1] * d;
		v[2] -= against[2] * d;
	}

	private static void cross(double[] a, double[] b, double[] out) {
		out[0] = a[1] * b[2] - a[2] * b[1];
		out[1] = a[2] * b[0] - a[0] * b[2];
		out[2] = a[0] * b[1] - a[1] * b[0];
	}

	/** Any unit vector perpendicular to u (BodyRig's perp: the least-aligned world axis, projected). */
	private static void perp(double[] u, double[] out) {
		boolean yIsUp = Math.abs(u[1]) < 0.9;
		double tx = yIsUp ? 0 : 1, ty = yIsUp ? 1 : 0;
		double d = tx * u[0] + ty * u[1];
		out[0] = tx - u[0] * d;
		out[1] = ty - u[1] * d;
		out[2] = -u[2] * d;
		unit(out);
	}

	/** A section whose up is junk borrows the previous section's, then the next section's raw up. */
	private boolean borrowUp(double[] u, int i, float[] s) {
		if (i > 0) {
			u[0] = ux[i - 1];
			u[1] = uy[i - 1];
			u[2] = uz[i - 1];
			return true;
		}
		return i + 1 < n && readAxis(s, i + 1, 6, u);
	}

	/** A section whose front is junk or along up borrows the neighbour's front, projected against u. */
	private boolean borrowFront(double[] f, double[] u, int i, float[] s) {
		if (i > 0) {
			f[0] = fx[i - 1];
			f[1] = fy[i - 1];
			f[2] = fz[i - 1];
			project(f, u);
			return unit(f);
		}
		if (i + 1 < n && readAxis(s, i + 1, 9, f)) {
			project(f, u);
			return unit(f);
		}
		return false;
	}
}