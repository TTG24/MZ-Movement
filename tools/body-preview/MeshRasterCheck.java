import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Standalone checks for MeshRaster: run with a plain JDK, no Minecraft on the classpath. Every check prints
 * "OK <name>"; the first failure throws, so a silent pass never happens.
 *
 * WHY these five: they are the failure modes that would make a preview lie to us. A cube with cracks or a wrong face set
 * means the fill rule or the depth test is wrong; two squares 0.01 apart prove the depth tie rule; a 2000-triangle
 * sphere proves the projection scale is right (a wrong fov or aspect shows up at once as an area error); a triangle
 * through the near plane and a NaN vertex prove garbage can never reach the buffers; the timing run says whether the
 * tool is fast enough to replace opening the game.
 */
public class MeshRasterCheck {

	public static void main(String[] args) throws Exception {
		cubeSilhouetteAndFaces();
		nearerSquareHidesFarther();
		sphereArea();
		nearPlaneAndNaN();
		imagesAndTimings();
		System.out.println("All checks passed.");
	}

	// (a) A closed cube from 12 triangles: the silhouette must be solid inside its own convex hull, and only the three
	// faces turned toward the camera may show.
	private static void cubeSilhouetteAndFaces() {
		MeshRaster r = new MeshRaster(512, 512, 0x101418);
		r.camera(0F, 0F, 0F, 3F, 30F, 20F, 45F);
		r.clear();
		for (int f = 0; f < 6; f++) {
			cubeFace(r, f, 0xFFC8A0);
		}
		// yaw 30 / pitch 20 looks from (+0.48, +0.34, +0.81), so +X (5), +Y (2) and +Z (1) are the camera-facing faces.
		int total = 0;
		int[] seen = new int[6];
		for (int f = 0; f < 6; f++) {
			seen[f] = r.count(f);
			total += seen[f];
		}
		for (int f = 0; f < 6; f++) {
			boolean towards = f == 1 || f == 2 || f == 5;
			if (towards) {
				// A camera-facing face must own a real share of the silhouette, not a stray edge pixel.
				if (seen[f] * 20 < total) {
					fail("cube-faces", "face " + f + " shows only " + seen[f] + " of " + total + " px");
				}
			} else if (seen[f] * 200 > total) {
				// WHY a bound and not zero: two faces meeting at a convex edge tie in depth exactly on that edge, and the
				// documented tie rule ("within 1e-6 keep the earlier triangle") then hands the pixel to whichever face was
				// drawn first. A hidden face can therefore bleed a one-pixel line along some edges; anything beyond a
				// sliver means the depth test is genuinely broken.
				fail("cube-faces", "hidden face " + f + " shows " + seen[f] + " of " + total + " px");
			}
		}
		int holes = solidInsideHull(r, "cube-solid");
		ok("cube-faces (visible 1,2,5; hidden bleed " + (seen[0] + seen[3] + seen[4]) + " px of " + total + ")");
		ok("cube-solid (" + holes + " background pixels inside the hull)");
	}

	// (b) Two equal squares 0.01 apart facing the camera: the near one must own every pixel, and the far one must still
	// be drawable on its own, or "count == 0" would prove nothing.
	private static void nearerSquareHidesFarther() {
		MeshRaster r = new MeshRaster(256, 256, 0x000000);
		r.camera(0F, 0F, 0F, 3F, 0F, 0F, 45F);
		r.clear();
		square(r, -0.005F, 2);
		square(r, 0.005F, 1);
		int near = r.count(1), far = r.count(2);
		if (far != 0) {
			fail("depth-order", "farther square shows " + far + " pixels");
		}
		if (near <= 0) {
			fail("depth-order", "nearer square shows nothing");
		}
		// Control: the far square must be drawable on its own, or "count == 0" above would prove nothing. It lands a
		// pixel smaller per side (it is 0.01 further away), so compare within a rounding rather than exactly.
		MeshRaster alone = new MeshRaster(256, 256, 0x000000);
		alone.camera(0F, 0F, 0F, 3F, 0F, 0F, 45F);
		alone.clear();
		square(alone, -0.005F, 2);
		int aloneCount = alone.count(2);
		if (aloneCount * 20 < near * 19 || aloneCount * 20 > near * 21) {
			fail("depth-order", "far square alone draws " + aloneCount + " but the near one draws " + near);
		}
		ok("depth-order (near " + near + " px, far 0 px)");
	}

	// (c) A 2000-triangle geodesic sphere must cover pi*r^2 of the projection, within 3%. WHY: this is the one check
	// that catches a wrong fov, aspect or projection scale, which every other check would tolerate.
	private static void sphereArea() {
		final int W = 512, H = 512;
		MeshRaster r = new MeshRaster(W, H, 0x000000);
		r.camera(0F, 0F, 0F, 3F, 25F, 15F, 45F);
		r.clear();
		icosphere(r, 1F, 10, 0xFF9060);
		int got = r.count(0);
		// The silhouette of a sphere is a circle of angular radius asin(r/dist); project that radius and square it.
		double alpha = Math.asin(1D / 3D);
		double radiusPx = 0.5D * H * Math.tan(alpha) / Math.tan(Math.toRadians(45D) * 0.5D);
		double want = Math.PI * radiusPx * radiusPx;
		double err = Math.abs(got - want) / want;
		if (err > 0.03D) {
			fail("sphere-area", String.format(Locale.ROOT, "covered %d px, expected %.0f (%.2f%% off)", got, want, err * 100));
		}
		ok(String.format(Locale.ROOT, "sphere-area (%d px vs %.0f expected, %.2f%% off)", got, want, err * 100));
	}

	// (d) A triangle straddling the near plane, one wholly behind the eye, and NaN input: none may crash, and none may
	// leave a pixel that was not asked for.
	private static void nearPlaneAndNaN() throws java.io.IOException {
		MeshRaster r = new MeshRaster(256, 256, 0x000000);
		r.camera(0F, 0F, 0F, 1F, 0F, 0F, 60F); // eye at (0,0,1), so the near plane sits at z = 0.99
		r.clear();
		r.triangle(0F, 0F, 1.5F, 0.9F, -0.9F, -1F, -0.9F, -0.9F, -1F, 0F, 0F, 1F, 0F, 0F, 1F, 0F, 0F, 1F, 0xFF4040, 7);
		r.triangle(0F, 0F, 2F, 1F, -1F, 2F, -1F, -1F, 2F, 0F, 0F, 1F, 0F, 0F, 1F, 0F, 0F, 1F, 0x40FF40, 8);
		r.triangle(Float.NaN, 0F, 0F, 0F, Float.NaN, 0F, 0F, 0F, Float.NaN, 0F, 0F, 1F, 0F, 0F, 1F, 0F, 0F, 1F, 0x4040FF, 9);
		int[] ids = r.ids();
		int drawn = 0, behind = 0, nan = 0;
		for (int id : ids) {
			if (id == -1) {
				continue;
			}
			drawn++;
			if (id == 7) {
				continue;
			}
			if (id == 8) {
				behind++;
			} else if (id == 9) {
				nan++;
			} else {
				fail("near-plane", "unexpected id " + id + " in the buffer");
			}
		}
		if (behind != 0) {
			fail("near-plane", "triangle wholly behind the eye drew " + behind + " pixels");
		}
		if (nan != 0) {
			fail("near-plane", "NaN triangle drew " + nan + " pixels");
		}
		if (drawn <= 0) {
			fail("near-plane", "the crossing triangle drew nothing at all");
		}
		String path = "/tmp/mesh-raster-nearplane.png";
		r.writePng(path);
		ok("near-plane (crossing triangle drew " + drawn + " px, behind and NaN drew 0; " + new File(path)
				.getAbsolutePath() + ")");
	}

	// (e) The two images the tools actually produce, plus the throughput number that decides whether this replaces
	// opening the game.
	private static void imagesAndTimings() throws Exception {
		List<String> sheet = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			MeshRaster r = new MeshRaster(256, 256, 0x101418);
			r.camera(0F, 0F, 0F, 3F, i * 90F, 20F, 45F);
			r.clear();
			for (int f = 0; f < 6; f++) {
				cubeFace(r, f, 0xFFC8A0);
			}
			String path = "/tmp/mesh-raster-cube-" + (i * 90) + ".png";
			r.writePng(path);
			sheet.add(path);
		}
		MeshRaster.contactSheet(sheet, 2, 1F, "/tmp/mesh-raster-sheet.png");
		MeshRaster sphere = new MeshRaster(512, 512, 0x101418);
		sphere.camera(0F, 0F, 0F, 3F, 25F, 15F, 45F);
		sphere.clear();
		icosphere(sphere, 1F, 10, 0xFF9060);
		sphere.writePng("/tmp/mesh-raster-check.png");
		ok("images (/tmp/mesh-raster-check.png, /tmp/mesh-raster-sheet.png, 4 yaws)");

		// 300k triangles at 512x512, twice: the first run pays for JIT warm-up, the second is the number that matters.
		MeshRaster t = new MeshRaster(512, 512, 0x000000);
		t.camera(0F, 0F, 0F, 3F, 0F, 0F, 45F);
		for (int pass = 0; pass < 2; pass++) {
			t.clear();
			long t0 = System.nanoTime();
			int grid = gridTriangles(t, 387);
			long gridNs = System.nanoTime() - t0;
			t.clear();
			long r0 = System.nanoTime();
			int scatter = scatterTriangles(t, 300000, 12345L);
			long scatterNs = System.nanoTime() - r0;
			// triangles per microsecond is triangles per millisecond-thousand, i.e. millions per second.
			System.out.printf(Locale.ROOT,
					"  %s: %d tri over %d px in %.1f ms (%.2f M tri/s) | scattered: %d tri in %.1f ms (%.2f M tri/s)%n",
					pass == 0 ? "cold" : "warm", grid, 512 * 512, gridNs / 1e6, grid / (gridNs / 1e3), scatter,
					scatterNs / 1e6, scatter / (scatterNs / 1e3));
		}
		ok("timings");
	}

	// One cube face as two triangles, id f, outward normal. WHY quad() and not triangle(): it is the shape every body
	// exporter emits, so the check exercises the convenience path too.
	private static void cubeFace(MeshRaster r, int f, int rgb) {
		float[][] corners = { //
				{ -0.5F, -0.5F, -0.5F }, { 0.5F, -0.5F, -0.5F }, { 0.5F, 0.5F, -0.5F }, { -0.5F, 0.5F, -0.5F }, // 0: -Z
				{ -0.5F, -0.5F, 0.5F }, { 0.5F, -0.5F, 0.5F }, { 0.5F, 0.5F, 0.5F }, { -0.5F, 0.5F, 0.5F }, // 1: +Z
				{ -0.5F, 0.5F, -0.5F }, { 0.5F, 0.5F, -0.5F }, { 0.5F, 0.5F, 0.5F }, { -0.5F, 0.5F, 0.5F }, // 2: +Y
				{ -0.5F, -0.5F, -0.5F }, { 0.5F, -0.5F, -0.5F }, { 0.5F, -0.5F, 0.5F }, { -0.5F, -0.5F, 0.5F }, // 3: -Y
				{ -0.5F, -0.5F, -0.5F }, { -0.5F, -0.5F, 0.5F }, { -0.5F, 0.5F, 0.5F }, { -0.5F, 0.5F, -0.5F }, // 4: -X
				{ 0.5F, -0.5F, -0.5F }, { 0.5F, -0.5F, 0.5F }, { 0.5F, 0.5F, 0.5F }, { 0.5F, 0.5F, -0.5F } // 5: +X
		};
		float[][] normals = { { 0, 0, -1 }, { 0, 0, 1 }, { 0, 1, 0 }, { 0, -1, 0 }, { -1, 0, 0 }, { 1, 0, 0 } };
		float[] n = normals[f];
		float[] a = corners[f * 4], b = corners[f * 4 + 1], c = corners[f * 4 + 2], d = corners[f * 4 + 3];
		r.quad(a, b, c, d, n, n, n, n, rgb, f);
	}

	// A 1x1 square in the plane z = z0, facing +Z (the camera at yaw 0).
	private static void square(MeshRaster r, float z, int id) {
		r.quad(new float[] { -0.5F, -0.5F, z }, new float[] { 0.5F, -0.5F, z }, new float[] { 0.5F, 0.5F, z },
				new float[] { -0.5F, 0.5F, z }, new float[] { 0, 0, 1 }, new float[] { 0, 0, 1 }, new float[] { 0, 0, 1 },
				new float[] { 0, 0, 1 }, 0xFFFFFF, id);
	}

	// Icosphere: the 20 icosahedron faces subdivided into freq^2 triangles each, so freq 10 gives exactly 2000.
	// WHY no vertex welding: both faces sharing an edge accumulate the same three products in the same order (float
	// addition is commutative), so their shared vertices come out bit-identical and the mesh cannot crack.
	private static void icosphere(MeshRaster r, float radius, int freq, int rgb) {
		final float t = (float) ((1 + Math.sqrt(5)) / 2);
		float[][] v = { { -1, t, 0 }, { 1, t, 0 }, { -1, -t, 0 }, { 1, -t, 0 }, { 0, -1, t }, { 0, 1, t }, { 0, -1, -t },
				{ 0, 1, -t }, { t, 0, -1 }, { t, 0, 1 }, { -t, 0, -1 }, { -t, 0, 1 } };
		for (float[] p : v) {
			float len = (float) Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
			p[0] = p[0] / len * radius;
			p[1] = p[1] / len * radius;
			p[2] = p[2] / len * radius;
		}
		int[][] faces = { { 0, 11, 5 }, { 0, 5, 1 }, { 0, 1, 7 }, { 0, 7, 10 }, { 0, 10, 11 }, { 1, 5, 9 }, { 5, 11, 4 },
				{ 11, 10, 2 }, { 10, 7, 6 }, { 7, 1, 8 }, { 3, 9, 4 }, { 3, 4, 2 }, { 3, 2, 6 }, { 3, 6, 8 }, { 3, 8, 9 },
				{ 4, 9, 5 }, { 2, 4, 11 }, { 6, 2, 10 }, { 8, 6, 7 }, { 9, 8, 1 } };
		float[][] p = new float[3][];
		for (int[] face : faces) {
			float[] a = v[face[0]], b = v[face[1]], c = v[face[2]];
			for (int i = 0; i < freq; i++) {
				for (int j = 0; j < freq - i; j++) {
					p[0] = point(a, b, c, i, j, freq);
					p[1] = point(a, b, c, i + 1, j, freq);
					p[2] = point(a, b, c, i, j + 1, freq);
					shadeTriangle(r, p, rgb);
					if (j < freq - i - 1) {
						p[0] = point(a, b, c, i + 1, j, freq);
						p[1] = point(a, b, c, i + 1, j + 1, freq);
						p[2] = point(a, b, c, i, j + 1, freq);
						shadeTriangle(r, p, rgb);
					}
				}
			}
		}
	}

	private static float[] point(float[] a, float[] b, float[] c, int i, int j, int freq) {
		float k = freq - i - j;
		float x = a[0] * i + b[0] * j + c[0] * k, y = a[1] * i + b[1] * j + c[1] * k, z = a[2] * i + b[2] * j + c[2] * k;
		float len = (float) Math.sqrt(x * x + y * y + z * z);
		return new float[] { x / len, y / len, z / len };
	}

	// Shading here means the face normal is the vertex normal on a sphere, which is what a body mesh would supply.
	private static void shadeTriangle(MeshRaster r, float[][] p, int rgb) {
		float[] a = p[0], b = p[1], c = p[2];
		r.triangle(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1],
				c[2], rgb, 0);
	}

	// A flat grid of quads facing the camera: 2*n*n triangles, roughly one pixel of work each, the shape a dense body
	// mesh has (setup-bound, about one unit of overdraw).
	private static int gridTriangles(MeshRaster r, int n) {
		float half = 1.3F, step = 2.6F / n;
		for (int i = 0; i < n; i++) {
			float y0 = -half + i * step, y1 = y0 + step;
			for (int j = 0; j < n; j++) {
				float xa = -half + j * step, xb = xa + step;
				r.triangle(xa, y0, 0F, xb, y0, 0F, xb, y1, 0F, 0F, 0F, 1F, 0F, 0F, 1F, 0F, 0F, 1F, 0x808080, 0);
				r.triangle(xa, y0, 0F, xb, y1, 0F, xa, y1, 0F, 0F, 0F, 1F, 0F, 0F, 1F, 0F, 0F, 1F, 0x808080, 0);
			}
		}
		return 2 * n * n;
	}

	// Small triangles scattered through the volume in front of the camera: the same triangle count with heavy overdraw,
	// which is the worst case a naive rasterizer falls off a cliff on.
	private static int scatterTriangles(MeshRaster r, int count, long seed) {
		Random rnd = new Random(seed);
		float size = 0.03F;
		for (int i = 0; i < count; i++) {
			float cx = (rnd.nextFloat() - 0.5F) * 3F, cy = (rnd.nextFloat() - 0.5F) * 3F, cz = (rnd.nextFloat() - 0.5F) * 3F;
			float ax = cx + (rnd.nextFloat() - 0.5F) * size, ay = cy + (rnd.nextFloat() - 0.5F) * size, az = cz
					+ (rnd.nextFloat() - 0.5F) * size;
			float bx = cx + (rnd.nextFloat() - 0.5F) * size, by = cy + (rnd.nextFloat() - 0.5F) * size, bz = cz
					+ (rnd.nextFloat() - 0.5F) * size;
			float dx = cx + (rnd.nextFloat() - 0.5F) * size, dy = cy + (rnd.nextFloat() - 0.5F) * size, dz = cz
					+ (rnd.nextFloat() - 0.5F) * size;
			r.triangle(ax, ay, az, bx, by, bz, dx, dy, dz, 0F, 0F, 1F, 0F, 0F, 1F, 0F, 0F, 1F, 0x60A0E0, 0);
		}
		return count;
	}

	// Counts background pixels strictly inside the convex hull of everything drawn: any crack in a closed shape shows
	// up here and nowhere else.
	private static int solidInsideHull(MeshRaster r, String tag) {
		int[] ids = r.ids();
		int n = 0;
		for (int id : ids) {
			if (id != -1) {
				n++;
			}
		}
		if (n == 0) {
			fail(tag, "nothing was drawn");
		}
		// Recover the extent from the buffer itself: the check must not depend on the size it happened to be called with.
		int width = (int) Math.sqrt((double) ids.length);
		int height = ids.length / width;
		long[] pts = new long[n];
		int k = 0;
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				if (ids[y * width + x] != -1) {
					pts[k++] = ((long) x << 32) | y;
				}
			}
		}
		Arrays.sort(pts, 0, n);
		int[] hx = new int[2 * n + 1], hy = new int[2 * n + 1];
		int m = convexHull(pts, n, hx, hy);
		int holes = 0;
		int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
		for (int i = 0; i < m; i++) {
			minX = Math.min(minX, hx[i]);
			maxX = Math.max(maxX, hx[i]);
			minY = Math.min(minY, hy[i]);
			maxY = Math.max(maxY, hy[i]);
		}
		for (int y = minY; y <= maxY; y++) {
			for (int x = minX; x <= maxX; x++) {
				if (ids[y * width + x] != -1) {
					continue;
				}
				if (insideHull(hx, hy, m, x, y)) {
					holes++;
				}
			}
		}
		if (holes > 0) {
			fail(tag, holes + " background pixels inside the silhouette hull (cracks)");
		}
		return holes;
	}

	// Andrew's monotone chain; returns the hull vertex count (counter-clockwise, first point not repeated).
	private static int convexHull(long[] pts, int n, int[] hx, int[] hy) {
		if (n < 3) {
			hx[0] = (int) (pts[0] >>> 32);
			hy[0] = (int) (pts[0] & 0xFFFFFFFFL);
			return 1;
		}
		int[] px = new int[n], py = new int[n];
		for (int i = 0; i < n; i++) {
			px[i] = (int) (pts[i] >>> 32);
			py[i] = (int) (pts[i] & 0xFFFFFFFFL);
		}
		int k = 0;
		for (int i = 0; i < n; i++) {
			while (k >= 2 && cross(hx[k - 2], hy[k - 2], hx[k - 1], hy[k - 1], px[i], py[i]) <= 0) {
				k--;
			}
			hx[k] = px[i];
			hy[k] = py[i];
			k++;
		}
		int lower = k + 1;
		for (int i = n - 2; i >= 0; i--) {
			while (k >= lower && cross(hx[k - 2], hy[k - 2], hx[k - 1], hy[k - 1], px[i], py[i]) <= 0) {
				k--;
			}
			hx[k] = px[i];
			hy[k] = py[i];
			k++;
		}
		return k - 1;
	}

	private static int cross(int ox, int oy, int ax, int ay, int bx, int by) {
		return (ax - ox) * (by - oy) - (ay - oy) * (bx - ox);
	}

	// True for pixels on the inner side of every hull edge (the hull comes back counter-clockwise).
	private static boolean insideHull(int[] hx, int[] hy, int m, int x, int y) {
		for (int i = 0; i < m; i++) {
			int j = i + 1 == m ? 0 : i + 1;
			if (cross(hx[i], hy[i], hx[j], hy[j], x, y) < 0) {
				return false;
			}
		}
		return true;
	}

	private static void ok(String name) {
		System.out.println("OK " + name);
	}

	private static void fail(String name, String why) {
		throw new AssertionError(name + ": " + why);
	}
}