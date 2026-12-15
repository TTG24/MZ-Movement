import java.awt.image.BufferedImage;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Small software rasterizer for the offline body-preview tools.
 *
 * WHY: body shape, layer order and clipping are currently judged by eye in-game, which costs minutes per iteration.
 * This draws the same triangles to a PNG in milliseconds, so a change can be looked at (or diffed against the previous
 * commit) without launching Minecraft. Pure java.* / javax.imageio so it runs on a plain JDK next to the other tools/
 * checks, with no Minecraft, joml or gradle on the classpath.
 *
 * Conventions: right-handed world, +Y up. Screen y grows downward. Depth is linear view distance in blocks, so the tie
 * tolerance below is in blocks too. Colours are shaded in gamma space (a plain multiply), which is what a preview needs
 * and keeps the inner loop to three integer multiplies.
 */
public final class MeshRaster {

	/** Near plane in blocks. */
	private static final float NEAR = 0.01F;

	/** Far plane in blocks. Generous on purpose: linear depth needs no tight range, and the tools orbit within a few blocks. */
	private static final float FAR = 4096F;

	/**
	 * Lateral clip planes pushed this far outside the true frustum. WHY: a vertex just past the near plane but far to the
	 * side projects to enormous screen coordinates, and float edge functions lose every bit of precision at that
	 * magnitude, corrupting the handful of pixels that really are visible. Clipping laterally at 4x bounds the
	 * coordinates (|ndc| <= 4) without removing or distorting a single visible pixel.
	 */
	private static final float EXPAND = 4F;

	/** Two depths this close count as a tie and the earlier triangle keeps the pixel, in blocks. */
	private static final float TIE = 1e-6F;

	/** Share of the colour that survives with no light at all, so shadowed folds stay readable. */
	private static final float AMBIENT = 0.35F;

	/** Stride of one clipped vertex: z, w, clip x, clip y, normal x, normal y, normal z (slot 7 unused). */
	private static final int STRIDE = 8;

	private static final int MAX_VERTS = 12; // a triangle clipped by six planes has at most 3 + 6 corners

	// Per camera() state: view basis in world axes, projection constants, and the view-space light.
	private float eyeX, eyeY, eyeZ;
	private float rx, ry, rz, ux, uy, uz, fx, fy, fz;
	private float kx, ky, depthScale, depthBias;
	private float lightX, lightY, lightZ;

	private final int width, height, size;
	private final int[] color;
	private final float[] depth;
	private final int[] ids;
	private final int background;

	// Scratch for one triangle. Two ping-pong buffers so clipping a near-plane triangle allocates nothing.
	private final float[] va = new float[MAX_VERTS * STRIDE], vb = new float[MAX_VERTS * STRIDE];
	private final float[] sx = new float[MAX_VERTS], sy = new float[MAX_VERTS], iwb = new float[MAX_VERTS];
	private final float[] nxs = new float[MAX_VERTS], nys = new float[MAX_VERTS], nzs = new float[MAX_VERTS];

	public MeshRaster(int width, int height, int background) {
		if (width <= 0 || height <= 0) {
			throw new IllegalArgumentException("size must be positive: " + width + "x" + height);
		}
		this.width = width;
		this.height = height;
		this.size = width * height;
		this.background = background;
		this.color = new int[size];
		this.depth = new float[size];
		this.ids = new int[size];
		clear();
	}

	/**
	 * Points the orbit camera at (tx, ty, tz). WHY these parameters: every preview wants "spin around the body at this
	 * height", so yaw/pitch/distance says more than a raw view matrix and cannot be fed in the wrong order by accident.
	 * yaw 0 looks from +Z, 90 from +X; pitch + looks down; fov is vertical degrees.
	 */
	public void camera(float tx, float ty, float tz, float dist, float yawDeg, float pitchDeg, float fovDeg) {
		float yaw = (float) Math.toRadians(yawDeg);
		float pitch = (float) Math.toRadians(Math.max(-89.9F, Math.min(89.9F, pitchDeg)));
		float fov = (float) Math.toRadians(Math.max(1F, Math.min(179F, fovDeg)));
		float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
		float sy2 = (float) Math.sin(yaw), cy2 = (float) Math.cos(yaw);
		// Direction from the target out to the eye: yaw 0 is +Z, yaw 90 is +X.
		float dx = sy2 * cp, dy = sp, dz = cy2 * cp;
		eyeX = tx + dist * dx;
		eyeY = ty + dist * dy;
		eyeZ = tz + dist * dz;
		// Right-handed view basis (x right, y up, z back toward the eye); the camera looks down -z.
		rx = cy2;
		ry = 0F;
		rz = -sy2;
		ux = -sy2 * sp;
		uy = cp;
		uz = -cy2 * sp;
		// The view z axis points back toward the eye (the camera looks down -z), so it is the eye direction itself.
		fx = dx;
		fy = dy;
		fz = dz;
		float aspect = (float) width / (float) height;
		float f = 1F / (float) Math.tan(fov * 0.5F);
		kx = f / aspect;
		ky = f;
		depthScale = (FAR + NEAR) / (FAR - NEAR);
		depthBias = 2F * FAR * NEAR / (FAR - NEAR);
		// Light fixed in view space, up and to the left in front of the camera, so it stays put while the body spins.
		float lx = -0.45F, ly = 0.62F, lz = 0.65F;
		float inv = 1F / (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
		lightX = lx * inv;
		lightY = ly * inv;
		lightZ = lz * inv;
	}

	/** Resets colour to the background, depth to infinity and ids to -1. Called by the constructor and between images. */
	public void clear() {
		java.util.Arrays.fill(color, background);
		java.util.Arrays.fill(depth, Float.MAX_VALUE);
		java.util.Arrays.fill(ids, -1);
	}

	/**
	 * Draws one double-sided triangle with Lambert shading. WHY no culling and no winding requirement at the call site:
	 * body layers are open surfaces (cloth shells, thin pads) legitimately seen from behind, and every caller would
	 * otherwise have to know the winding of the mesh it exports.
	 */
	public void triangle(float ax, float ay, float az, float bx, float by, float bz, float cxp, float cyp, float czp,
			float anx, float any, float anz, float bnx, float bny, float bnz, float cnx, float cny, float cnz, int rgb,
			int id) {
		// World -> view.
		float v0x = ax - eyeX, v0y = ay - eyeY, v0z = az - eyeZ;
		float v1x = bx - eyeX, v1y = by - eyeY, v1z = bz - eyeZ;
		float v2x = cxp - eyeX, v2y = cyp - eyeY, v2z = czp - eyeZ;
		float w0 = -(v0x * fx + v0y * fy + v0z * fz);
		float w1 = -(v1x * fx + v1y * fy + v1z * fz);
		float w2 = -(v2x * fx + v2y * fy + v2z * fz);
		float q0 = kx * (v0x * rx + v0y * ry + v0z * rz), q1 = kx * (v1x * rx + v1y * ry + v1z * rz), q2 = kx
				* (v2x * rx + v2y * ry + v2z * rz);
		float r0 = ky * (v0x * ux + v0y * uy + v0z * uz), r1 = ky * (v1x * ux + v1y * uy + v1z * uz), r2 = ky
				* (v2x * ux + v2y * uy + v2z * uz);
		float z0 = depthScale * w0 - depthBias, z1 = depthScale * w1 - depthBias, z2 = depthScale * w2 - depthBias;
		// View-space normals, flipped toward the eye so a back face is lit like a front one.
		float n0x = anx * rx + any * ry + anz * rz, n0y = anx * ux + any * uy + anz * uz, n0z = anx * fx + any * fy
				+ anz * fz;
		if (n0z < 0F) {
			n0x = -n0x;
			n0y = -n0y;
			n0z = -n0z;
		}
		float n1x = bnx * rx + bny * ry + bnz * rz, n1y = bnx * ux + bny * uy + bnz * uz, n1z = bnx * fx + bny * fy
				+ bnz * fz;
		if (n1z < 0F) {
			n1x = -n1x;
			n1y = -n1y;
			n1z = -n1z;
		}
		float n2x = cnx * rx + cny * ry + cnz * rz, n2y = cnx * ux + cny * uy + cnz * uz, n2z = cnx * fx + cny * fy
				+ cnz * fz;
		if (n2z < 0F) {
			n2x = -n2x;
			n2y = -n2y;
			n2z = -n2z;
		}

		// Wholly behind the eye or wholly past the far plane: nothing to clip, nothing to draw. NaN fails every test
		// below, which is what keeps garbage coordinates out of the buffers.
		if ((z0 + w0 < 0F && z1 + w1 < 0F && z2 + w2 < 0F) || (w0 - z0 < 0F && w1 - z1 < 0F && w2 - z2 < 0F)) {
			return;
		}

		float[] v = va;
		put(v, 0, z0, w0, q0, r0, n0x, n0y, n0z);
		put(v, 1, z1, w1, q1, r1, n1x, n1y, n1z);
		put(v, 2, z2, w2, q2, r2, n2x, n2y, n2z);
		int n = 3;
		boolean inside = (z0 + w0 >= 0F && z1 + w1 >= 0F && z2 + w2 >= 0F) && (w0 - z0 >= 0F && w1 - z1 >= 0F
				&& w2 - z2 >= 0F) && (EXPAND * w0 + q0 >= 0F && EXPAND * w1 + q1 >= 0F && EXPAND * w2 + q2 >= 0F)
				&& (EXPAND * w0 - q0 >= 0F && EXPAND * w1 - q1 >= 0F && EXPAND * w2 - q2 >= 0F)
				&& (EXPAND * w0 + r0 >= 0F && EXPAND * w1 + r1 >= 0F && EXPAND * w2 + r2 >= 0F)
				&& (EXPAND * w0 - r0 >= 0F && EXPAND * w1 - r1 >= 0F && EXPAND * w2 - r2 >= 0F);
		if (!inside) {
			n = clip(v);
			if (n < 3) {
				return;
			}
		}

		// Project. Every survivor has w >= NEAR > 0, so no division blows up.
		int m = 0;
		for (int i = 0; i < n; i++) {
			int o = i * STRIDE;
			float wi = v[o + 1];
			if (!(wi > NEAR * 0.5F)) {
				continue; // NaN or degenerate corner: drop it rather than draw garbage.
			}
			float iwv = 1F / wi;
			sx[m] = (v[o + 2] * iwv + 1F) * (width * 0.5F);
			sy[m] = (1F - v[o + 3] * iwv) * (height * 0.5F);
			iwb[m] = iwv;
			nxs[m] = v[o + 4] * iwv;
			nys[m] = v[o + 5] * iwv;
			nzs[m] = v[o + 6] * iwv;
			m++;
		}
		if (m < 3) {
			return;
		}
		// Orient the polygon once rather than per fan triangle: every fan piece then shares one winding, so the
		// top-left rule cannot double-draw or crack along the interior fan edges.
		if (shoelace(m) < 0F) {
			reverse(m);
		}
		int cr = (rgb >> 16) & 0xFF, cg = (rgb >> 8) & 0xFF, cb = rgb & 0xFF;
		for (int t = 1; t + 1 < m; t++) {
			rasterOne(0, t, t + 1, cr, cg, cb, id);
		}
	}

	/** Quad a-b-c-d as triangles (a,b,c) and (a,c,d). WHY float[] corners: callers hold body rings as flat arrays. */
	public void quad(float[] a, float[] b, float[] c, float[] d, float[] na, float[] nb, float[] nc, float[] nd, int rgb,
			int id) {
		if (a == null || b == null || c == null || d == null || na == null || nb == null || nc == null || nd == null) {
			throw new IllegalArgumentException("quad corners and normals must not be null");
		}
		triangle(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], na[0], na[1], na[2], nb[0], nb[1], nb[2], nc[0],
				nc[1], nc[2], rgb, id);
		triangle(a[0], a[1], a[2], c[0], c[1], c[2], d[0], d[1], d[2], na[0], na[1], na[2], nc[0], nc[1], nc[2], nd[0],
				nd[1], nd[2], rgb, id);
	}

	/** How many pixels currently show id. */
	public int count(int id) {
		int n = 0;
		for (int i = 0; i < size; i++) {
			if (ids[i] == id) {
				n++;
			}
		}
		return n;
	}

	/** Live id buffer, row-major, width*height, -1 where nothing was drawn. Read-only by convention. */
	public int[] ids() {
		return ids;
	}

	/** Writes the colour buffer as an 8-bit RGB PNG. */
	public void writePng(String path) throws java.io.IOException {
		BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		int[] row = new int[width];
		for (int y = 0; y < height; y++) {
			System.arraycopy(color, y * width, row, 0, width);
			img.setRGB(0, y, width, 1, row, 0, width);
		}
		write(img, path);
	}

	/**
	 * Tiles equally sized PNGs into rows of perRow, scaled by scale. WHY: the useful comparison is always "the same body
	 * from several angles", and flipping between separate windows never shows the seam a sheet shows at a glance.
	 */
	public static void contactSheet(List<String> pngs, int perRow, float scale, String out) throws java.io.IOException {
		if (pngs == null || pngs.isEmpty()) {
			throw new IllegalArgumentException("contactSheet needs at least one PNG");
		}
		if (perRow < 1) {
			throw new IllegalArgumentException("perRow must be >= 1");
		}
		int n = pngs.size();
		int cols = Math.min(perRow, n);
		int rows = (n + cols - 1) / cols;
		BufferedImage[] imgs = new BufferedImage[n];
		int sw = 0, sh = 0;
		for (int i = 0; i < n; i++) {
			imgs[i] = ImageIO.read(new java.io.File(pngs.get(i)));
			if (imgs[i] == null) {
				throw new java.io.IOException("not a readable image: " + pngs.get(i));
			}
			if (i == 0) {
				sw = Math.max(1, Math.round(imgs[i].getWidth() * scale));
				sh = Math.max(1, Math.round(imgs[i].getHeight() * scale));
			}
		}
		int gap = 2;
		BufferedImage sheet = new BufferedImage(cols * sw + (cols + 1) * gap, rows * sh + (rows + 1) * gap,
				BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics2D g = sheet.createGraphics();
		try {
			g.setColor(java.awt.Color.BLACK);
			g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
			// Nearest neighbour: these are shape checks, and smoothing would hide a one-pixel crack.
			g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
					java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
			for (int i = 0; i < n; i++) {
				g.drawImage(imgs[i], gap + (i % cols) * (sw + gap), gap + (i / cols) * (sh + gap), sw, sh, null);
			}
		} finally {
			g.dispose();
		}
		write(sheet, out);
	}

	private static void write(BufferedImage img, String path) throws java.io.IOException {
		java.io.File file = new java.io.File(path);
		java.io.File parent = file.getParentFile();
		if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
			throw new java.io.IOException("cannot create directory " + parent);
		}
		if (!ImageIO.write(img, "png", file)) {
			throw new java.io.IOException("no PNG writer for " + path);
		}
	}

	private static void put(float[] v, int i, float z, float w, float qx, float qy, float nx, float ny, float nz) {
		int o = i * STRIDE;
		v[o] = z;
		v[o + 1] = w;
		v[o + 2] = qx;
		v[o + 3] = qy;
		v[o + 4] = nx;
		v[o + 5] = ny;
		v[o + 6] = nz;
	}

	// Sutherland-Hodgman against the six clip planes, in clip space. Returns the corner count, or 0 when empty.
	private int clip(float[] src) {
		float[] a = src, b = vb;
		int n = 3;
		for (int plane = 0; plane < 6; plane++) {
			n = clipPlane(a, b, n, plane);
			if (n < 3) {
				return 0;
			}
			float[] t = a;
			a = b;
			b = t;
		}
		if (a != va) {
			System.arraycopy(a, 0, va, 0, n * STRIDE);
		}
		return n;
	}

	// One pass. WHY the planes are a switch and not six routines: they are the same test with a different sign on one
	// coordinate, so one loop covers near, far and the four sides.
	private static int clipPlane(float[] s, float[] d, int n, int plane) {
		int out = 0;
		for (int i = 0; i < n; i++) {
			int j = i + 1 == n ? 0 : i + 1;
			int oi = i * STRIDE, oj = j * STRIDE;
			float di = distance(plane, s[oi], s[oi + 1], s[oi + 2], s[oi + 3]);
			float dj = distance(plane, s[oj], s[oj + 1], s[oj + 2], s[oj + 3]);
			boolean inI = di >= 0F, inJ = dj >= 0F;
			if (inI) {
				System.arraycopy(s, oi, d, out * STRIDE, STRIDE);
				out++;
			}
			if (inI != inJ) {
				// Interpolating in clip space is exact for w, and 1/w is proportional to w, so the perspective-correct
				// attributes stay right across a clip edge.
				float t = di / (di - dj);
				int od = out * STRIDE;
				for (int k = 0; k < STRIDE; k++) {
					d[od + k] = s[oi + k] + (s[oj + k] - s[oi + k]) * t;
				}
				out++;
			}
		}
		return out;
	}

	private static float distance(int plane, float z, float w, float qx, float qy) {
		return switch (plane) {
			case 0 -> z + w; // near
			case 1 -> w - z; // far
			case 2 -> EXPAND * w + qx; // left
			case 3 -> EXPAND * w - qx; // right
			case 4 -> EXPAND * w + qy; // bottom
			default -> EXPAND * w - qy; // top
		};
	}

	// Twice the signed area of the projected polygon; its sign is the screen winding.
	private float shoelace(int n) {
		float a = 0F;
		for (int i = 0; i < n; i++) {
			int j = i + 1 == n ? 0 : i + 1;
			a += sx[i] * sy[j] - sx[j] * sy[i];
		}
		return a;
	}

	private void reverse(int n) {
		for (int i = 0, j = n - 1; i < j; i++, j--) {
			float t;
			t = sx[i];
			sx[i] = sx[j];
			sx[j] = t;
			t = sy[i];
			sy[i] = sy[j];
			sy[j] = t;
			t = iwb[i];
			iwb[i] = iwb[j];
			iwb[j] = t;
			t = nxs[i];
			nxs[i] = nxs[j];
			nxs[j] = t;
			t = nys[i];
			nys[i] = nys[j];
			nys[j] = t;
			t = nzs[i];
			nzs[i] = nzs[j];
			nzs[j] = t;
		}
	}

	private static double snap(double v) {
		return Math.rint(v * 256) / 256;
	}

	// One screen-space triangle of the fan. The polygon arrives convex and positively wound, so this triangle's
	// edge functions are positive inside and its area is positive.
	private void rasterOne(int i0, int i1, int i2, int cr, int cg, int cb, int id) {
		// Vertices snapped to 1/256 pixel and edge functions evaluated exactly (double, not stepped): two triangles sharing an
		// edge then compute the very same values on it, so the top-left rule gives every pixel to exactly one of them. Stepped
		// float edge functions left cracks between the many sub-pixel triangles of a fine body mesh.
		double x0 = snap(sx[i0] + 0.5), y0 = snap(sy[i0] + 0.5), x1 = snap(sx[i1] + 0.5), y1 = snap(sy[i1] + 0.5);
		double x2 = snap(sx[i2] + 0.5), y2 = snap(sy[i2] + 0.5);
		double a0 = y0 - y1, b0 = x1 - x0, c0 = -(a0 * x0 + b0 * y0);
		double a1 = y1 - y2, b1 = x2 - x1, c1 = -(a1 * x1 + b1 * y1);
		double a2 = y2 - y0, b2 = x0 - x2, c2 = -(a2 * x2 + b2 * y2);
		double area = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0);
		if (!(area > 0)) {
			return; // sliver or NaN
		}
		double invArea = 1 / area;
		// top-left rule for this winding (positive area in screen space, y down): an edge owns its on-line pixels when it is
		// a top edge (horizontal, going left) or a left edge (going down)
		boolean tl0 = b0 < 0 || (b0 == 0 && a0 > 0);
		boolean tl1 = b1 < 0 || (b1 == 0 && a1 > 0);
		boolean tl2 = b2 < 0 || (b2 == 0 && a2 > 0);
		// the samples are the integer points of these already half-pixel-shifted coordinates: every one inside the
		// triangle's bounds (shifting the bounds by another half pixel skipped the last column and row: cracks)
		int minX = (int) Math.ceil(Math.min(x0, Math.min(x1, x2)));
		int maxX = (int) Math.floor(Math.max(x0, Math.max(x1, x2)));
		int minY = (int) Math.ceil(Math.min(y0, Math.min(y1, y2)));
		int maxY = (int) Math.floor(Math.max(y0, Math.max(y1, y2)));
		if (minX < 0) {
			minX = 0;
		}
		if (minY < 0) {
			minY = 0;
		}
		if (maxX >= width) {
			maxX = width - 1;
		}
		if (maxY >= height) {
			maxY = height - 1;
		}
		if (minX > maxX || minY > maxY) {
			return;
		}
		float iv0 = iwb[i0], iv1 = iwb[i1], iv2 = iwb[i2];
		float nvx0 = nxs[i0], nvy0 = nys[i0], nvz0 = nzs[i0];
		float nvx1 = nxs[i1], nvy1 = nys[i1], nvz1 = nzs[i1];
		float nvx2 = nxs[i2], nvy2 = nys[i2], nvz2 = nzs[i2];
		for (int py = minY; py <= maxY; py++) {
			int base = py * width;
			for (int pxi = minX; pxi <= maxX; pxi++) {
				double r0 = a0 * pxi + b0 * py + c0, r1 = a1 * pxi + b1 * py + c1, r2 = a2 * pxi + b2 * py + c2;
				if (r0 >= 0 && r1 >= 0 && r2 >= 0) {
					if ((r0 == 0 && !tl0) || (r1 == 0 && !tl1) || (r2 == 0 && !tl2)) {
						continue;
					}
					// r0 faces v2, r1 faces v0, r2 faces v1.
					float w0 = (float) (r1 * invArea), w1 = (float) (r2 * invArea), w2 = (float) (r0 * invArea);
					float iwv = w0 * iv0 + w1 * iv1 + w2 * iv2;
					if (!(iwv > 0F)) {
						continue;
					}
					int idx = base + pxi;
					// Normals were stored premultiplied by 1/w, so multiplying by w recovers the perspective-correct
					// direction; w is the reciprocal of the interpolated 1/w and is also the view distance.
					float scale = 1F / iwv;
					if (scale > depth[idx] - TIE) {
						continue;
					}
					float lx = (w0 * nvx0 + w1 * nvx1 + w2 * nvx2) * scale;
					float ly = (w0 * nvy0 + w1 * nvy1 + w2 * nvy2) * scale;
					float lz = (w0 * nvz0 + w1 * nvz1 + w2 * nvz2) * scale;
					if (lz < 0F) {
						lx = -lx;
						ly = -ly;
						lz = -lz;
					}
					float sh = AMBIENT + (1F - AMBIENT) * (lx * lightX + ly * lightY + lz * lightZ);
					if (sh > 1F) {
						sh = 1F;
					}
					depth[idx] = scale;
					ids[idx] = id;
					color[idx] = (int) (cr * sh) << 16 | (int) (cg * sh) << 8 | (int) (cb * sh);
				}
			}
		}
	}
}