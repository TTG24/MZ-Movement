package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The general version of TorsoMesh for ANY box-shaped body part (head 8x8x8, arm 4 or 3 wide x 12 x 4, leg 4x12x4, torso
 * 8x12x4): one smooth mesh gridded round the part and down it, its cross-section from a per-row profile (width, depth, corner
 * rounding) with optional heights pushed straight out of it (the torso's female figure), every layer (skin, clothing) this
 * same grid pushed out along its normals by a fixed amount, so the layers share every point, curve and normal and can never
 * cross or flicker against each other.
 *
 * Coordinates are part-local pixels: x across (+ toward the wearer's RIGHT), row down the part (0 at its top .. length at its
 * bottom), z deep (+ toward the BACK; the front face is z = -d/2). Texture coordinates are pixels in the part's box UV layout
 * for (u0, v0, tw): the front/back faces span tw across the geometry's w (a slim 3-wide arm can wear a 4-wide sleeve texture,
 * w=3 tw=4), the sides and the caps span their own face. Pure Java, so the offline previews and checks build exactly what the
 * game draws.
 */
public final class PartMesh {
	/** The part's shape per row: width and depth as shares of w and d (clamped to [0.2, 3] here), and the corner rounding
	 * radius in pixels (clamped to [0, half of the smaller half-size]). */
	public interface Profile {
		float width(float row);

		float depth(float row);

		float corner(float row);
	}

	/** Optional heights pushed straight out (horizontally, in the row's plane) from the cross-section: s = pixels round the
	 * part's perimeter from the FRONT face's centre (+ toward the wearer's left), back = whether to measure from the back
	 * face's centre instead (+ toward the wearer's right). Return 0 for none. (The torso's female figure uses this.) */
	public interface Heights {
		float front(float s, float row);

		float back(float s, float row);

		/** Changes whenever the heights do (the figure's bounce, once a frame), so a built mesh can be reused until then. */
		default int version() {
			return 0;
		}
	}

	/** Receives the mesh's quads: 4 corners each (part-local pixels), their normals and texture pixels (u, v). */
	public interface Sink {
		void vertex(float x, float row, float z, float nx, float ny, float nz, float u, float v);
	}

	/** Passes of normal smoothing (as TorsoMesh): in a tight inward crease raw normals converge so sharply that an outer
	 * layer pinched in to meet an inner one; averaging the normals with their neighbours a few times keeps the layers apart. */
	public static final int NORMAL_SMOOTHING = 3;

	/** Sizes and steps are clamped into these ranges, so a zero, negative, huge or NaN input still builds a finite mesh. */
	private static final float MIN_SIZE = 0.25F, MAX_SIZE = 32F, MIN_STEP = 0.1F, MAX_STEP = 4F;

	private final float w, d, length, step, rowStep, frontSpan, sideSpan;
	private final int nFront, nSide, ring, rowCount;

	/** Positions and normals, [row * ring + k], and the scratch the build and emit reuse (no per-frame allocation). */
	private final float[] px, py, pz, nx, ny, nz, sx, sy, sz, pushX, pushZ, arcLen;
	private final float[] boxXZ = new float[2], cs = new float[2], la = new float[3], lb = new float[3], lc = new float[3], ld = new float[3], uv2 = new float[2];

	/** A part w x length x d pixels, gridded every `step` pixels round and down; each face gets round(face / step) points
	 * spaced evenly, so every face starts exactly at its corner even when w / step or d / step is not a whole number.
	 * Invalid sizes and steps are clamped (never NaN). Allocates its arrays here, once. */
	public PartMesh(float w, float d, float length, float step) {
		this.w = fixSize(w);
		this.d = fixSize(d);
		this.length = fixSize(length);
		float st = Float.isNaN(step) || step < MIN_STEP ? 0.25F : Math.min(step, MAX_STEP);
		this.step = Math.max(st, MIN_STEP);
		this.nFront = Math.max(1, Math.round(this.w / this.step));
		this.nSide = Math.max(1, Math.round(this.d / this.step));
		this.rowCount = Math.max(2, Math.round(this.length / this.step) + 1);
		// the row spacing lands exactly on `length` (and equals `step` when length / step is whole, as the torso's is)
		this.rowStep = this.length / (this.rowCount - 1);
		this.frontSpan = this.w / this.nFront;
		this.sideSpan = this.d / this.nSide;
		this.ring = 2 * (this.nFront + this.nSide);
		int n = this.rowCount * this.ring;
		this.px = new float[n];
		this.py = new float[n];
		this.pz = new float[n];
		this.nx = new float[n];
		this.ny = new float[n];
		this.nz = new float[n];
		this.sx = new float[n];
		this.sy = new float[n];
		this.sz = new float[n];
		this.pushX = new float[n];
		this.pushZ = new float[n];
		this.arcLen = new float[ring + 1];
	}

	private static float fixSize(float v) {
		if (Float.isNaN(v)) {
			return 1F;
		}
		return v < MIN_SIZE ? MIN_SIZE : Math.min(v, MAX_SIZE);
	}

	/** Which face ring point k is on: 0 front, 1 left, 2 back, 3 right. */
	private int face(int k) {
		if (k < nFront) {
			return 0;
		}
		if (k < nFront + nSide) {
			return 1;
		}
		if (k < 2 * nFront + nSide) {
			return 2;
		}
		return 3;
	}

	/** How far along its face (pixels from the face's start) ring point k is, counted on face f; a face's last point is the
	 * next face's first, so the quad ending at the corner asks for it as f's end and reaches the face's full width. */
	private float along(int k, int f) {
		int start = f == 0 ? 0 : f == 1 ? nFront : f == 2 ? nFront + nSide : 2 * nFront + nSide;
		int kk = k < start ? k + ring : k;
		return (kk - start) * (f == 1 || f == 3 ? sideSpan : frontSpan);
	}

	/** The plain box point of ring point k on face f: x across (+ right), z deep (+ back). */
	private void boxPoint(int k, int f, float[] xz) {
		float a = along(k, f);
		float hw = w * 0.5F, hd = d * 0.5F;
		switch (f) {
			case 0 -> { // front: the wearer's right (x +w/2) to the left, at z = -d/2
				xz[0] = hw - a;
				xz[1] = -hd;
			}
			case 1 -> { // left side: front (z -d/2) to back, at x = -w/2
				xz[0] = -hw;
				xz[1] = -hd + a;
			}
			case 2 -> { // back: the wearer's left to the right, at z = +d/2
				xz[0] = -hw + a;
				xz[1] = hd;
			}
			default -> { // right side: back (z +d/2) to front, at x = +w/2
				xz[0] = hw;
				xz[1] = hd - a;
			}
		}
	}

	/** Texture u (pixels) of ring point k counted on face f, in the box layout for (u0, v0, tw): the front/back faces' u
	 * spans tw across the geometry's w (a slim arm may wear a wider sleeve texture), the sides span their own d. */
	private float u(int k, int f) {
		float a = along(k, f);
		return switch (f) {
			case 0 -> (u0 + d) + (a / w) * tw; // front: the wearer's right (x +w/2) at u0 + d
			case 1 -> (u0 + d + tw) + a; // left side: front at u0 + d + tw, back at u0 + 2d + tw
			case 2 -> (u0 + 2 * d + tw) + (a / w) * tw; // back: the wearer's left (x -w/2) at u0 + 2d + tw
			default -> u0 + a; // right side: back at u0, front at u0 + d
		};
	}

	// u0 / v0 / tw are per-emit, but the side UVs are computed per quad; keep them as emit-time fields to stay allocation-free
	private float u0, v0, tw;

	/** Signed pixels round the ring from point `centre` to point k (the shorter way round the perimeter, + in the ring's
	 * direction), from the accumulated per-face spacings so it is right when the faces' steps differ. */
	private float arc(int k, int centre) {
		float diff = arcLen[k] - arcLen[centre];
		float p = arcLen[ring];
		if (diff > p * 0.5F) {
			diff -= p;
		} else if (diff < -p * 0.5F) {
			diff += p;
		}
		return diff;
	}

	/**
	 * Builds the mesh: each point of the box goes onto the profile's cross-section (the box point scaled to the row's width
	 * and depth, its corners rounded by corner(row) like BodyProfile.crossSection), then the heights move it straight out
	 * along the outline's horizontal normal (as TorsoMesh.build does, so the bust and seat ride on the shaped torso);
	 * normals from the neighbours round and down, smoothed NORMAL_SMOOTHING passes. profile null = plain box; heights null =
	 * none. NaN profile values are clamped (width/depth to [0.2, 3], corner to [0, half]), so nothing can come out NaN.
	 */
	public void build(Profile profile, Heights heights) {
		arcLengths();
		float hw0 = w * 0.5F, hd0 = d * 0.5F;
		for (int r = 0; r < rowCount; r++) {
			float row = r * rowStep;
			float width = profile == null ? 1F : fixShare(profile.width(row));
			float depth = profile == null ? 1F : fixShare(profile.depth(row));
			float hw = hw0 * width, hd = hd0 * depth;
			float rc = 0F;
			if (profile != null) {
				float c = profile.corner(row);
				if (!Float.isNaN(c) && c > 0F) {
					rc = Math.min(c, Math.min(hw, hd) * 0.5F);
				}
			}
			for (int k = 0; k < ring; k++) {
				boxPoint(k, face(k), boxXZ);
				int i = r * ring + k;
				if (profile == null) {
					px[i] = boxXZ[0];
					pz[i] = boxXZ[1];
				} else {
					// on a face or a side: the raw box point's face decides which arc branch rounds its corner
					boolean onFace = boxXZ[1] == -hd0 || boxXZ[1] == hd0;
					crossSection(boxXZ[0], boxXZ[1], hw0, hd0, hw, hd, rc, onFace, cs);
					px[i] = cs[0];
					pz[i] = cs[1];
				}
				py[i] = row;
			}
			if (heights != null) {
				pushHeights(r, row, heights);
			}
		}
		normals();
		smoothNormals(NORMAL_SMOOTHING);
	}

	private static float fixShare(float v) {
		if (Float.isNaN(v)) {
			return 1F;
		}
		return v < 0.2F ? 0.2F : Math.min(v, 3F);
	}

	/** Where the box point (x across, z deep; hw0/hd0 its half-sizes) lands on the row's cross-section: scaled to hw/hd and,
	 * with rc > 0, its corners rounded (a point within rc of a corner slides onto the arc, keeping its share of the way along
	 * each face). out = {x, z}. */
	private static void crossSection(float x, float z, float hw0, float hd0, float hw, float hd, float rc, boolean onFace, float[] out) {
		float sx = x / hw0 * hw, sz = z / hd0 * hd;
		if (rc <= 1e-9F) {
			out[0] = sx;
			out[1] = sz;
			return;
		}
		float ax = Math.abs(sx), az = Math.abs(sz);
		if (onFace && ax > hw - rc) {
			// on the front or back, near a corner: onto the arc, from the face toward the side (0..45 degrees)
			double t = (ax - (hw - rc)) / rc * Math.PI / 4;
			out[0] = Math.signum(sx) * (float) (hw - rc + rc * Math.sin(t));
			out[1] = Math.signum(sz) * (float) (hd - rc + rc * Math.cos(t));
			return;
		}
		if (!onFace && az > hd - rc) {
			// on a side, near a corner: onto the arc, from the side toward the face (90..45 degrees)
			double t = (az - (hd - rc)) / rc * Math.PI / 4;
			out[0] = Math.signum(sx) * (float) (hw - rc + rc * Math.cos(t));
			out[1] = Math.signum(sz) * (float) (hd - rc + rc * Math.sin(t));
			return;
		}
		out[0] = sx;
		out[1] = sz;
	}

	/** The heights pass, exactly as TorsoMesh.build does it: the outline's outward horizontal normal per point (central
	 * differences round the ring, checked against the direction from the axis) taken from the cross-section, h = front + back
	 * at the point's arc distance from each face's centre, then every point pushed at once (so the surface cannot fold). */
	private void pushHeights(int r, float row, Heights heights) {
		int frontCentre = nFront / 2, backCentre = nFront + nSide + nFront / 2;
		for (int k = 0; k < ring; k++) {
			int k0 = (k - 1 + ring) % ring, k1 = (k + 1) % ring, i = r * ring + k;
			float tx = px[r * ring + k1] - px[r * ring + k0], tz = pz[r * ring + k1] - pz[r * ring + k0];
			float hx = -tz, hz = tx;
			if (hx * px[i] + hz * pz[i] < 0) {
				hx = -hx;
				hz = -hz;
			}
			float hl = (float) Math.sqrt(hx * hx + hz * hz);
			if (!(hl > 1e-9F)) {
				pushX[i] = 0;
				pushZ[i] = 0;
				continue;
			}
			float h = heights.front(arc(k, frontCentre), row) + heights.back(arc(k, backCentre), row);
			if (Float.isNaN(h) || h <= 0F) {
				pushX[i] = 0;
				pushZ[i] = 0;
			} else {
				pushX[i] = hx / hl * h;
				pushZ[i] = hz / hl * h;
			}
		}
		for (int k = 0; k < ring; k++) {
			int i = r * ring + k;
			px[i] += pushX[i];
			pz[i] += pushZ[i];
		}
	}

	/** The accumulated perimeter position (pixels) of each ring point, for arc distances when the faces' spacings differ. */
	private void arcLengths() {
		arcLen[0] = 0;
		for (int k = 1; k < ring; k++) {
			arcLen[k] = arcLen[k - 1] + (face(k - 1) == 1 || face(k - 1) == 3 ? sideSpan : frontSpan);
		}
		arcLen[ring] = arcLen[ring - 1] + (face(ring - 1) == 1 || face(ring - 1) == 3 ? sideSpan : frontSpan);
	}

	/** Smooth normals: central differences round the ring (wrapping) and down the rows (clamped), oriented out of the part. */
	private void normals() {
		for (int r = 0; r < rowCount; r++) {
			int r0 = Math.max(0, r - 1), r1 = Math.min(rowCount - 1, r + 1);
			for (int k = 0; k < ring; k++) {
				int k0 = (k - 1 + ring) % ring, k1 = (k + 1) % ring;
				int i = r * ring + k;
				float ax = px[r * ring + k1] - px[r * ring + k0], ay = py[r * ring + k1] - py[r * ring + k0], az = pz[r * ring + k1] - pz[r * ring + k0];
				float bx = px[r1 * ring + k] - px[r0 * ring + k], by = py[r1 * ring + k] - py[r0 * ring + k], bz = pz[r1 * ring + k] - pz[r0 * ring + k];
				// round the ring (front -> left -> back -> right) x down the rows
				float cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
				// out of the body: away from the part's axis at this row
				float ox = px[i], oz = pz[i];
				if (cx * ox + cz * oz < 0) {
					cx = -cx;
					cy = -cy;
					cz = -cz;
				}
				float len = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
				if (len > 1e-9F) {
					nx[i] = cx / len;
					ny[i] = cy / len;
					nz[i] = cz / len;
				} else {
					float ol = (float) Math.sqrt(ox * ox + oz * oz);
					nx[i] = ol > 0 ? ox / ol : 0;
					ny[i] = 0;
					nz[i] = ol > 0 ? oz / ol : 1;
				}
			}
		}
	}

	/** Averages each normal with its four grid neighbours (round the ring wrapping, down the rows clamped), `passes` times. */
	private void smoothNormals(int passes) {
		for (int pass = 0; pass < passes; pass++) {
			for (int r = 0; r < rowCount; r++) {
				int r0 = Math.max(0, r - 1), r1 = Math.min(rowCount - 1, r + 1);
				for (int k = 0; k < ring; k++) {
					int k0 = (k - 1 + ring) % ring, k1 = (k + 1) % ring, i = r * ring + k;
					int a = r * ring + k0, b = r * ring + k1, c = r0 * ring + k, d = r1 * ring + k;
					float x = 2 * nx[i] + nx[a] + nx[b] + nx[c] + nx[d], y = 2 * ny[i] + ny[a] + ny[b] + ny[c] + ny[d];
					float z = 2 * nz[i] + nz[a] + nz[b] + nz[c] + nz[d];
					float len = (float) Math.sqrt(x * x + y * y + z * z);
					sx[i] = len > 1e-9F ? x / len : nx[i];
					sy[i] = len > 1e-9F ? y / len : ny[i];
					sz[i] = len > 1e-9F ? z / len : nz[i];
				}
			}
			System.arraycopy(sx, 0, nx, 0, nx.length);
			System.arraycopy(sy, 0, ny, 0, ny.length);
			System.arraycopy(sz, 0, nz, 0, nz.length);
		}
	}

	/** Point i of the layer `offset` pixels out along the normals, into out (x, row, z). */
	private void layer(int i, float offset, float[] out) {
		out[0] = px[i] + nx[i] * offset;
		out[1] = py[i] + ny[i] * offset;
		out[2] = pz[i] + nz[i] * offset;
	}

	public int ringSize() {
		return ring;
	}

	public int rows() {
		return rowCount;
	}

	public float x(int i) {
		return px[i];
	}

	public float row(int i) {
		return py[i];
	}

	public float z(int i) {
		return pz[i];
	}

	public float nx(int i) {
		return nx[i];
	}

	public float ny(int i) {
		return ny[i];
	}

	public float nz(int i) {
		return nz[i];
	}

	/**
	 * Emits one layer pushed `offset` pixels out along the normals: the side quads round the part, and the caps if asked --
	 * each cap starts exactly on the layer's own edge ring and only its centre stands the offset off (as TorsoMesh's caps
	 * do), so no gap opens round the rim. Texture pixels in the box layout for (u0, v0, tw); 4 vertex() calls per quad.
	 */
	public void emit(float offset, boolean capTop, boolean capBottom, float u0, float v0, float tw, Sink out) {
		this.u0 = u0;
		this.v0 = v0;
		this.tw = tw;
		for (int r = 0; r + 1 < rowCount; r++) {
			for (int k = 0; k < ring; k++) {
				int k1 = (k + 1) % ring, f = face(k);
				int i00 = r * ring + k, i01 = r * ring + k1, i10 = (r + 1) * ring + k, i11 = (r + 1) * ring + k1;
				layer(i00, offset, la);
				layer(i01, offset, lb);
				layer(i11, offset, lc);
				layer(i10, offset, ld);
				float ua = u(k, f), ub = u(k1, f), va = v0 + d + r * rowStep, vb = v0 + d + (r + 1) * rowStep;
				out.vertex(la[0], la[1], la[2], nx[i00], ny[i00], nz[i00], ua, va);
				out.vertex(lb[0], lb[1], lb[2], nx[i01], ny[i01], nz[i01], ub, va);
				out.vertex(lc[0], lc[1], lc[2], nx[i11], ny[i11], nz[i11], ub, vb);
				out.vertex(ld[0], ld[1], ld[2], nx[i10], ny[i10], nz[i10], ua, vb);
			}
		}
		if (capTop) {
			cap(0, offset, out);
		}
		if (capBottom) {
			cap(rowCount - 1, offset, out);
		}
	}

	/** A cap over ring row r: a fan of quads from the ring to the centroid, textured like the box's top cap (u0+d .. u0+d+tw
	 * across right to left, v0 back .. v0+d front) or bottom cap (u0+d+tw .. u0+d+2tw, v0 front .. v0+d back) face. */
	private void cap(int r, float offset, Sink out) {
		boolean top = r == 0;
		float cyRow = r * rowStep;
		float upY = top ? -1 : 1;
		// the cap's centre: the ring's centroid (the raw ring's, only lifted by the offset, as TorsoMesh does)
		float cx = 0, cz = 0;
		for (int k = 0; k < ring; k++) {
			cx += px[r * ring + k];
			cz += pz[r * ring + k];
		}
		cx /= ring;
		cz /= ring;
		float ccy = cyRow + upY * offset;
		for (int k = 0; k < ring; k++) {
			int k1 = (k + 1) % ring;
			// the cap starts exactly on this layer's own edge (so no gap opens round the rim), and only its centre stands
			// the offset off the plain cap
			layer(r * ring + k, offset, la);
			layer(r * ring + k1, offset, lb);
			capUv(top, la[0], la[2], uv2);
			float ua = uv2[0], va = uv2[1];
			capUv(top, lb[0], lb[2], uv2);
			float ub = uv2[0], vb = uv2[1];
			capUv(top, cx, cz, uv2);
			out.vertex(la[0], la[1], la[2], 0, upY, 0, ua, va);
			out.vertex(lb[0], lb[1], lb[2], 0, upY, 0, ub, vb);
			out.vertex(cx, ccy, cz, 0, upY, 0, uv2[0], uv2[1]);
			out.vertex(cx, ccy, cz, 0, upY, 0, uv2[0], uv2[1]);
		}
	}

	/** Texture pixels of a cap point: the box layout, the point clamped into the box's own cross-section (the layer's rim
	 * can stand outside it). */
	private void capUv(boolean top, float x, float z, float[] uv) {
		float hw = w * 0.5F, hd = d * 0.5F;
		float cx = Math.max(-hw, Math.min(hw, x)), cz = Math.max(-hd, Math.min(hd, z));
		if (top) {
			uv[0] = (u0 + d) + (hw - cx) * (tw / w);
			uv[1] = v0 + (hd - cz);
		} else {
			uv[0] = (u0 + d + tw) + (hw - cx) * (tw / w);
			uv[1] = v0 + (cz + hd);
		}
	}
}