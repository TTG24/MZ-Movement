package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The debug figure's torso as ONE smooth mesh that the skin and every clothing layer are drawn from: a grid all the way
 * round the torso (front, left side, back, right side) and down it, its cross-section the body's profile (an hourglass with
 * slightly rounded corners, BodyProfile) with the figure's bust and seat on top (a Shape, normally Figure.body). Each layer
 * (skin, the skin's outer layer, pants, shirt) is this same grid pushed out along its own normals by a fixed amount, so the
 * layers share every point, curve and normal and can never cross or flicker against each other: the clipping the old
 * separate surfaces (a box, a figure overlay and a cloth tube, each worked out its own way) kept producing.
 *
 * Coordinates are torso-local pixels: x across (+ toward the wearer's right), row down (0 shoulders .. 12 hips), z deep
 * (+ toward the back). Texture coordinates are pixels in the torso box's layout (front u 20..28, back 32..40, right side
 * 16..20, left side 28..32, v = 20 + row; caps above), the same for skins and for 64 x 32 clothing. Pure Java, so the
 * offline previews and checks (tools/body-preview) build exactly what the game draws.
 */
public final class TorsoMesh {
	/** The figure's heights on the torso's surface (FigureSurface): the front pair at s pixels round the torso from the
	 * front's centre (+ toward the wearer's left), the back pair from the back's centre (+ toward the wearer's right). */
	public interface Shape {
		float front(float s, float row);

		float back(float s, float row);
	}

	/** Grid step (pixels) round and down the torso. */
	public static final float STEP = 0.25F;
	/** Points round the torso: the front (x 4 .. -4), the left side (z -2 .. 2), the back (x -4 .. 4), the right side
	 * (z 2 .. -2), each face's last point being the next face's first (not repeated). */
	public static final int FRONT_N = Math.round(8 / STEP), SIDE_N = Math.round(4 / STEP);
	public static final int RING = 2 * FRONT_N + 2 * SIDE_N;
	public static final int ROWS = Math.round(12 / STEP) + 1;

	/** Positions and normals, [row * RING + k]. */
	public final float[] px = new float[ROWS * RING], py = new float[ROWS * RING], pz = new float[ROWS * RING];
	public final float[] nx = new float[ROWS * RING], ny = new float[ROWS * RING], nz = new float[ROWS * RING];
	private final float[] tmp = new float[3];

	/** Which face ring point k starts: 0 front, 1 left, 2 back, 3 right. */
	public static int face(int k) {
		if (k < FRONT_N) {
			return 0;
		}
		if (k < FRONT_N + SIDE_N) {
			return 1;
		}
		if (k < 2 * FRONT_N + SIDE_N) {
			return 2;
		}
		return 3;
	}

	/** How far across its face (pixels from the face's start) ring point k is, when it is counted on face f (a face's end
	 * point is the next face's start, so the quad ending there asks for it as f's end). */
	private static float along(int k, int f) {
		int start = f == 0 ? 0 : f == 1 ? FRONT_N : f == 2 ? FRONT_N + SIDE_N : 2 * FRONT_N + SIDE_N;
		int kk = k < start ? k + RING : k;
		return (kk - start) * STEP;
	}

	/** The plain box point of ring point k on face f: x across, z deep. */
	private static void boxPoint(int k, int f, float[] xz) {
		float a = along(k, f);
		switch (f) {
			case 0 -> {
				xz[0] = 4 - a;
				xz[1] = -2;
			}
			case 1 -> {
				xz[0] = -4;
				xz[1] = -2 + a;
			}
			case 2 -> {
				xz[0] = -4 + a;
				xz[1] = 2;
			}
			default -> {
				xz[0] = 4;
				xz[1] = 2 - a;
			}
		}
	}

	/** Texture u (pixels) of ring point k counted on face f (the torso box's layout). */
	public static float u(int k, int f) {
		float a = along(k, f);
		return switch (f) {
			case 0 -> 20 + a; // front: the wearer's right (x 4) at u 20
			case 1 -> 28 + a; // left side: front at u 28, back at 32
			case 2 -> 32 + a; // back: the wearer's left (x -4) at u 32
			default -> 16 + a; // right side: back at u 16, front at 20
		};
	}

	/** Texture v (pixels) of row r. */
	public static float v(int r) {
		return 20 + r * STEP;
	}

	/**
	 * Builds the mesh: each point of the box goes onto the profile's cross-section (BodyProfile: width, depth and corner
	 * rounding at its row, when human is on), then the shape moves it as it moves the box point (so the bust and the seat
	 * ride on the shaped torso); normals from the neighbours round and down, smooth across the corners.
	 */
	public void build(Shape shape, boolean human) {
		float[] xz = new float[2];
		for (int r = 0; r < ROWS; r++) {
			float row = r * STEP;
			// the row's cross-section (the profile), then each point pushed straight out from it (horizontally) by the
			// figure's height there: rows never move, so the surface cannot fold
			for (int k = 0; k < RING; k++) {
				boxPoint(k, face(k), xz);
				BodyProfile.crossSection(xz[0], xz[1], row, human, tmp);
				int i = r * RING + k;
				px[i] = tmp[0];
				py[i] = row;
				pz[i] = tmp[1];
			}
			if (shape == null) {
				continue;
			}
			for (int k = 0; k < RING; k++) {
				int k0 = (k - 1 + RING) % RING, k1 = (k + 1) % RING, i = r * RING + k;
				// the outline's outward normal in the horizontal plane (the ring runs clockwise seen from above: front, left,
				// back, right), checked against the direction from the axis
				float tx = px[r * RING + k1] - px[r * RING + k0], tz = pz[r * RING + k1] - pz[r * RING + k0];
				float hx = -tz, hz = tx;
				if (hx * px[i] + hz * pz[i] < 0) {
					hx = -hx;
					hz = -hz;
				}
				float hl = (float) Math.sqrt(hx * hx + hz * hz);
				if (!(hl > 1e-9F)) {
					continue;
				}
				float h = shape.front(arc(k, FRONT_N / 2), row) + shape.back(arc(k, FRONT_N + SIDE_N + FRONT_N / 2), row);
				if (h > 0) {
					sxH[i] = hx / hl * h;
					szH[i] = hz / hl * h;
				} else {
					sxH[i] = 0;
					szH[i] = 0;
				}
			}
			for (int k = 0; k < RING; k++) {
				int i = r * RING + k;
				px[i] += sxH[i];
				pz[i] += szH[i];
			}
		}
		normals();
		smoothNormals(NORMAL_SMOOTHING);
	}

	private final float[] sxH = new float[ROWS * RING], szH = new float[ROWS * RING];

	/** Signed pixels round the ring from point `centre` to point k (the shorter way), + in the ring's direction. */
	private static float arc(int k, int centre) {
		int d = k - centre;
		if (d > RING / 2) {
			d -= RING;
		} else if (d < -RING / 2) {
			d += RING;
		}
		return d * STEP;
	}

	/** Passes of normal smoothing: the layers are this mesh pushed out along its normals, and in a tight inward crease (the
	 * dip between the two lobes) raw normals converge so sharply that an outer layer pinched in to meet an inner one and
	 * the inner showed through; averaging the normals with their neighbours a few times keeps the layers apart. */
	public static final int NORMAL_SMOOTHING = 3;
	private final float[] sx = new float[ROWS * RING], sy = new float[ROWS * RING], sz = new float[ROWS * RING];

	/** Averages each normal with its four grid neighbours (round the ring wrapping, down the rows clamped), `passes` times. */
	private void smoothNormals(int passes) {
		for (int pass = 0; pass < passes; pass++) {
			for (int r = 0; r < ROWS; r++) {
				int r0 = Math.max(0, r - 1), r1 = Math.min(ROWS - 1, r + 1);
				for (int k = 0; k < RING; k++) {
					int k0 = (k - 1 + RING) % RING, k1 = (k + 1) % RING, i = r * RING + k;
					int a = r * RING + k0, b = r * RING + k1, c = r0 * RING + k, d = r1 * RING + k;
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

	/** Smooth normals: central differences round the ring (wrapping) and down the rows, oriented out of the body. */
	private void normals() {
		for (int r = 0; r < ROWS; r++) {
			int r0 = Math.max(0, r - 1), r1 = Math.min(ROWS - 1, r + 1);
			for (int k = 0; k < RING; k++) {
				int k0 = (k - 1 + RING) % RING, k1 = (k + 1) % RING;
				int i = r * RING + k;
				float ax = px[r * RING + k1] - px[r * RING + k0], ay = py[r * RING + k1] - py[r * RING + k0], az = pz[r * RING + k1] - pz[r * RING + k0];
				float bx = px[r1 * RING + k] - px[r0 * RING + k], by = py[r1 * RING + k] - py[r0 * RING + k], bz = pz[r1 * RING + k] - pz[r0 * RING + k];
				// round the ring (front -> left -> back -> right) x down the rows
				float cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
				// out of the body: away from the torso's axis at this row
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

	/** Point i of the layer `offset` pixels out along the normals, into out (x, row, z). */
	public void layer(int i, float offset, float[] out) {
		out[0] = px[i] + nx[i] * offset;
		out[1] = py[i] + ny[i] * offset;
		out[2] = pz[i] + nz[i] * offset;
	}

	/** Receives the mesh's quads: 4 corners each (torso-local pixels), their normals and texture pixels (u, v). */
	public interface Sink {
		void vertex(float x, float row, float z, float nx, float ny, float nz, float u, float v);
	}

	/**
	 * Emits one layer: the sides round the torso, the top cap (the shoulders) and, if bottomCap, the bottom; offset pixels out
	 * along the normals. Texture pixels in the torso box's layout (u0 16, v0 16, 8 x 12 x 4).
	 */
	public void emit(float offset, boolean bottomCap, Sink out) {
		float[] a = new float[3], b = new float[3], c = new float[3], d = new float[3];
		for (int r = 0; r + 1 < ROWS; r++) {
			for (int k = 0; k < RING; k++) {
				int k1 = (k + 1) % RING, f = face(k);
				int i00 = r * RING + k, i01 = r * RING + k1, i10 = (r + 1) * RING + k, i11 = (r + 1) * RING + k1;
				layer(i00, offset, a);
				layer(i01, offset, b);
				layer(i11, offset, c);
				layer(i10, offset, d);
				float u0 = u(k, f), u1 = u(k1, f), v0 = v(r), v1 = v(r + 1);
				out.vertex(a[0], a[1], a[2], nx[i00], ny[i00], nz[i00], u0, v0);
				out.vertex(b[0], b[1], b[2], nx[i01], ny[i01], nz[i01], u1, v0);
				out.vertex(c[0], c[1], c[2], nx[i11], ny[i11], nz[i11], u1, v1);
				out.vertex(d[0], d[1], d[2], nx[i10], ny[i10], nz[i10], u0, v1);
			}
		}
		cap(0, offset, out);
		if (bottomCap) {
			cap(ROWS - 1, offset, out);
		}
	}

	/** A cap over ring row r: a fan of quads from the ring to the centre, textured like the box's top (u 20..28, v 16..20,
	 * the back at v 16) or bottom (u 28..36, the front at v 16) face. */
	private void cap(int r, float offset, Sink out) {
		boolean top = r == 0;
		float cyRow = r * STEP;
		float upY = top ? -1 : 1;
		float[] a = new float[3], b = new float[3];
		// the cap's centre: the ring's centroid
		float cx = 0, cz = 0;
		for (int k = 0; k < RING; k++) {
			cx += px[r * RING + k];
			cz += pz[r * RING + k];
		}
		cx /= RING;
		cz /= RING;
		float ccy = cyRow + upY * offset;
		float[] uv = new float[2];
		for (int k = 0; k < RING; k++) {
			int k1 = (k + 1) % RING;
			// the cap starts exactly on this layer's own edge (so no gap opens round the rim between the side and the cap),
			// and only its centre stands the offset off the plain cap
			layer(r * RING + k, offset, a);
			layer(r * RING + k1, offset, b);
			capUv(top, a[0], a[2], uv);
			float ua = uv[0], va = uv[1];
			capUv(top, b[0], b[2], uv);
			float ub = uv[0], vb = uv[1];
			capUv(top, cx, cz, uv);
			out.vertex(a[0], a[1], a[2], 0, upY, 0, ua, va);
			out.vertex(b[0], b[1], b[2], 0, upY, 0, ub, vb);
			out.vertex(cx, ccy, cz, 0, upY, 0, uv[0], uv[1]);
			out.vertex(cx, ccy, cz, 0, upY, 0, uv[0], uv[1]);
		}
	}

	private static void capUv(boolean top, float x, float z, float[] uv) {
		float cx = Math.max(-4, Math.min(4, x)), cz = Math.max(-2, Math.min(2, z));
		if (top) {
			uv[0] = 20 + (4 - cx);
			uv[1] = 16 + (2 - cz);
		} else {
			uv[0] = 28 + (4 - cx);
			uv[1] = 16 + (cz + 2);
		}
	}
}
