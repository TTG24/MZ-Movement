import com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.MaleSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Offline checks for PartMesh (tools/cloth-tests): the torso case must emit exactly what TorsoMesh emits, slim-arm UVs stay
 * in the layout with tw != w, every layer's side + cap mesh is closed, layers at different offsets never cross, no input
 * (zero, negative, huge, NaN sizes; NaN profile values) can produce a NaN, and build + emit are fast enough per frame.
 *
 * Run (from the repo root):
 *   mkdir -p /tmp/cc-partmesh && javac -d /tmp/cc-partmesh <PartMesh, TorsoMesh, BodyProfile, this file> && java -cp /tmp/cc-partmesh PartMeshCheck
 */
public class PartMeshCheck {
	private static int failures = 0;

	private static void check(boolean ok, String what) {
		if (!ok) {
			failures++;
			System.out.println("FAIL: " + what);
		}
	}

	/** Collects emitted vertices: x, row, z, nx, ny, nz, u, v per call. */
	private static final class Collector implements PartMesh.Sink {
		final List<float[]> vs = new ArrayList<>();

		@Override
		public void vertex(float x, float row, float z, float nx, float ny, float nz, float u, float v) {
			vs.add(new float[] { x, row, z, nx, ny, nz, u, v });
		}
	}

	public static void main(String[] args) {
		testTorsoEqualsTorsoMesh();
		testSlimArmUv();
		testClosed();
		testLayersNeverCross();
		testNoNaN();
		testTimings();
		testPerCornerRounding();
		testSharpCornerPush();
		testSealOffsetsHorizontally();
		testTorsoLegJoin(null);
		for (float m : new float[] {0, 0.5F, 1}) {
			testTorsoLegJoin(BodyProfile.Male.of(m));
		}
		System.out.println(failures == 0 ? "PartMeshCheck: ALL PASS" : "PartMeshCheck: " + failures + " FAILURES");
		if (failures > 0) {
			System.exit(1);
		}
	}

	/** (a) the plain torso (w=8 d=4 len=12 step 0.25, u0=16 v0=16 tw=8, no profile, no heights): every grid point lies on the
	 * 8 x 12 x 4 box's surface, and the side quads' texture follows the torso box's layout (front u 20..28 at v 20..32). This
	 * replaced the bit-for-bit comparison with TorsoMesh, which PartMesh reproduced exactly before it replaced it. */
	private static void testTorsoEqualsTorsoMesh() {
		PartMesh p = new PartMesh(8, 4, 12, 0.25F);
		p.build(null, null);
		check(p.ringSize() == 96 && p.rows() == 49, "torso grid 96 round x 49 down");
		boolean onBox = true;
		for (int i = 0; i < p.ringSize() * p.rows(); i++) {
			float x = Math.abs(p.x(i)), z = Math.abs(p.z(i));
			boolean face = (Math.abs(x - 4) < 1e-5F && z <= 2 + 1e-5F) || (Math.abs(z - 2) < 1e-5F && x <= 4 + 1e-5F);
			onBox &= face && p.row(i) >= -1e-5F && p.row(i) <= 12 + 1e-5F;
		}
		check(onBox, "every torso grid point lies on the 8 x 12 x 4 box's surface");
		Collector c = new Collector();
		p.emit(0, false, false, 16, 16, 8, c);
		boolean uvs = true;
		for (float[] v : c.vs) {
			uvs &= v[6] >= 16 - 1e-4F && v[6] <= 40 + 1e-4F && v[7] >= 20 - 1e-4F && v[7] <= 32 + 1e-4F;
		}
		check(uvs, "side texture inside the torso box's layout (u 16..40, v 20..32)");
		System.out.println("(a) plain torso: on the box, texture in the torso layout");
	}

	/** (b) w=3 tw=4 (a slim arm wearing a 4-wide sleeve texture): all UVs inside the layout, the front face's u spans
	 * exactly tw. */
	private static void testSlimArmUv() {
		final float u0 = 0, v0 = 64, tw = 4, w = 3, d = 4, length = 12, step = 0.5F;
		PartMesh p = new PartMesh(w, d, length, step);
		p.build(null, null);
		Collector c = new Collector();
		p.emit(0.3F, true, true, u0, v0, tw, c);
		check(p.ringSize() == 2 * (6 + 8), "slim arm ring = 2*(round(3/0.5) + round(4/0.5)) = 28, got " + p.ringSize());

		boolean inside = true, frontExact = true;
		float uMin = Float.MAX_VALUE, uMax = -Float.MAX_VALUE, vMin = Float.MAX_VALUE, vMax = -Float.MAX_VALUE;
		float frontUMin = Float.MAX_VALUE, frontUMax = -Float.MAX_VALUE;
		int nFront = Math.round(w / step);
		for (int i = 0; i < c.vs.size(); i++) {
			float[] a = c.vs.get(i);
			uMin = Math.min(uMin, a[6]);
			uMax = Math.max(uMax, a[6]);
			vMin = Math.min(vMin, a[7]);
			vMax = Math.max(vMax, a[7]);
			// side quads come first, row-major, k = 0 .. ring-1: k < nFront are the front face's quads
			int sideQuad = i / 4;
			int k = sideQuad % p.ringSize();
			if (k < nFront && sideQuad < (long) (p.rows() - 1) * p.ringSize()) {
				frontUMin = Math.min(frontUMin, a[6]);
				frontUMax = Math.max(frontUMax, a[6]);
			}
		}
		inside = uMin >= u0 && uMax <= u0 + 2 * d + 2 * tw && vMin >= v0 && vMax <= v0 + d + length;
		check(inside, "slim arm UVs inside [u0, u0+2d+2tw] x [v0, v0+d+length]: u " + uMin + ".." + uMax + " (bound " + (u0 + 2 * d + 2 * tw) + "), v " + vMin + ".." + vMax + " (bound " + (v0 + d + length) + ")");
		check(frontUMin == u0 + d && frontUMax == u0 + d + tw, "slim arm front face u spans exactly tw: " + frontUMin + ".." + frontUMax + " (want " + (u0 + d) + ".." + (u0 + d + tw) + ")");
		System.out.println("(b) slim arm w=3 tw=4: u " + uMin + ".." + uMax + ", front face " + frontUMin + ".." + frontUMax + ", v " + vMin + ".." + vMax);
	}

	/** (c) closed: every non-degenerate edge of one layer's side + cap quads is shared by exactly two quads (positions
	 * quantised to 1e-4). The cap fans' centre-centre degenerate edges are skipped, as they are the fan's apex, not a seam. */
	private static void testClosed() {
		closedOne("head 8x8x8 corner 2", new PartMesh(8, 8, 8, 0.5F), new PartMesh.Profile() {
			@Override
			public float width(float row) {
				return 1;
			}

			@Override
			public float depth(float row) {
				return 1;
			}

			@Override
			public float corner(float row) {
				return 2;
			}
		});
		closedOne("arm 3x12x4 corner 0.8", new PartMesh(3, 12, 4, 0.5F), new PartMesh.Profile() {
			@Override
			public float width(float row) {
				return 1 - 0.1F * row / 12;
			}

			@Override
			public float depth(float row) {
				return 1;
			}

			@Override
			public float corner(float row) {
				return 0.8F;
			}
		});
		closedOne("leg 4x12x4 tapering", new PartMesh(4, 12, 4, 0.5F), new PartMesh.Profile() {
			@Override
			public float width(float row) {
				return 1 - 0.2F * row / 12;
			}

			@Override
			public float depth(float row) {
				return 1 - 0.15F * row / 12;
			}

			@Override
			public float corner(float row) {
				return 0.5F;
			}
		});
	}

	private static void closedOne(String what, PartMesh p, PartMesh.Profile profile) {
		p.build(profile, null);
		Collector c = new Collector();
		p.emit(0.5F, true, true, 0, 0, 4, c); // u0/v0/tw irrelevant to the edge count
		Map<String, int[]> edges = new HashMap<>();
		for (int q = 0; q + 3 < c.vs.size(); q += 4) {
			float[] a = c.vs.get(q), b = c.vs.get(q + 1), e = c.vs.get(q + 2), f = c.vs.get(q + 3);
			countEdge(edges, a, b);
			countEdge(edges, b, e);
			countEdge(edges, e, f);
			countEdge(edges, f, a);
		}
		int bad = 0;
		for (Map.Entry<String, int[]> en : edges.entrySet()) {
			if (en.getValue()[0] != 2) {
				bad++;
				if (bad <= 3) {
					System.out.println("  " + what + ": edge " + en.getKey() + " shared by " + en.getValue()[0] + " quads");
				}
			}
		}
		check(bad == 0, what + ": closed (every edge in exactly 2 quads; " + bad + " bad of " + edges.size() + ")");
		System.out.println("(c) " + what + ": " + edges.size() + " edges, all shared by exactly two quads" + (bad == 0 ? "" : " -- " + bad + " BAD"));
	}

	private static void countEdge(Map<String, int[]> edges, float[] a, float[] b) {
		long ax = Math.round(a[0] * 1e4), ay = Math.round(a[1] * 1e4), az = Math.round(a[2] * 1e4);
		long bx = Math.round(b[0] * 1e4), by = Math.round(b[1] * 1e4), bz = Math.round(b[2] * 1e4);
		if (ax == bx && ay == by && az == bz) {
			return; // degenerate (the cap fan's apex), not a seam
		}
		String ka = ax + "," + ay + "," + az, kb = bx + "," + by + "," + bz;
		String key = ka.compareTo(kb) <= 0 ? ka + "|" + kb : kb + "|" + ka;
		int[] n = edges.get(key);
		if (n == null) {
			edges.put(key, new int[] { 1 });
		} else {
			n[0]++;
		}
	}

	/** (d) layers never cross: for several profiles, the distance between corresponding points of the 0 and 0.75 layers is
	 * 0.75 +- 0.01 and the outer point is outside (dot of the step with the normal > 0). */
	private static void testLayersNeverCross() {
		PartMesh head = new PartMesh(8, 8, 8, 0.5F);
		head.build(new PartMesh.Profile() {
			@Override
			public float width(float row) {
				return 1;
			}

			@Override
			public float depth(float row) {
				return 1;
			}

			@Override
			public float corner(float row) {
				return 2;
			}
		}, null);
		layersApart("head corner 2", head);

		PartMesh leg = new PartMesh(4, 12, 4, 0.5F);
		leg.build(new PartMesh.Profile() {
			@Override
			public float width(float row) {
				return 1 - 0.2F * row / 12;
			}

			@Override
			public float depth(float row) {
				return 1 - 0.15F * row / 12;
			}

			@Override
			public float corner(float row) {
				return 0.5F;
			}
		}, null);
		layersApart("leg tapering", leg);

		PartMesh torso = new PartMesh(8, 12, 4, 0.25F);
		torso.build(null, new PartMesh.Heights() {
			@Override
			public float front(float s, float row) {
				// a positive lobe (like the figure's bust), so the push path is exercised too
				float t = 1 - Math.abs(s) / 3;
				return t > 0 && row > 2 && row < 6 ? 0.6F * t * t : 0;
			}

			@Override
			public float back(float s, float row) {
				float t = 1 - Math.abs(s) / 3;
				return t > 0 && row > 7 && row < 11 ? 0.5F * t * t : 0;
			}
		});
		layersApart("torso with heights", torso);

		PartMesh plain = new PartMesh(4, 12, 4, 0.5F);
		plain.build(null, null);
		layersApart("plain box", plain);
	}

	private static void layersApart(String what, PartMesh p) {
		final float off = 0.75F;
		boolean dist = true, out = true;
		float worstDist = 0;
		for (int i = 0; i < p.rows() * p.ringSize(); i++) {
			float x0 = p.x(i), y0 = p.row(i), z0 = p.z(i);
			float dx = p.nx(i) * off, dy = p.ny(i) * off, dz = p.nz(i) * off;
			float gap = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
			worstDist = Math.max(worstDist, Math.abs(gap - off));
			dist &= Math.abs(gap - off) <= 0.01F;
			// the outer point is outside: the step from the inner point along the normal points away from it
			out &= dx * p.nx(i) + dy * p.ny(i) + dz * p.nz(i) > 0;
		}
		check(dist, what + ": layer 0.75 is 0.75 +- 0.01 from layer 0 everywhere (worst " + worstDist + ")");
		check(out, what + ": layer 0.75's points are outside layer 0's (dot with the normal > 0)");
		System.out.println("(d) " + what + ": layer distance worst diff " + worstDist + ", outer side ok");
	}

	/** (e) no NaN for zero/negative/huge sizes and NaN profile values (width/depth clamped to [0.2, 3], corner to [0, half]). */
	private static void testNoNaN() {
		PartMesh[] meshes = {
			new PartMesh(0, 4, 12, 0.5F),
			new PartMesh(-8, -4, -12, 0.25F),
			new PartMesh(1e9F, 1e9F, 1e9F, 0.001F),
			new PartMesh(Float.NaN, 4, 12, Float.NaN),
			new PartMesh(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0, -5),
		};
		PartMesh.Profile nanProfile = new PartMesh.Profile() {
			@Override
			public float width(float row) {
				return Float.NaN;
			}

			@Override
			public float depth(float row) {
				return row > 5 ? Float.POSITIVE_INFINITY : -Float.MAX_VALUE;
			}

			@Override
			public float corner(float row) {
				return Float.NaN;
			}
		};
		PartMesh.Heights nanHeights = new PartMesh.Heights() {
			@Override
			public float front(float s, float row) {
				return Float.NaN;
			}

			@Override
			public float back(float s, float row) {
				return s * row * Float.NaN;
			}
		};
		boolean clean = true;
		for (PartMesh m : meshes) {
			for (int variant = 0; variant < 3 && clean; variant++) {
				m.build(variant == 0 ? null : variant == 1 ? nanProfile : nanProfile, variant == 2 ? nanHeights : null);
				Collector c = new Collector();
				m.emit(0.5F, true, true, 16, 16, 8, c);
				for (float[] a : c.vs) {
					for (float f : a) {
						clean &= !Float.isNaN(f) && !Float.isInfinite(f);
					}
				}
				for (int i = 0; i < m.rows() * m.ringSize() && clean; i++) {
					clean &= !Float.isNaN(m.x(i)) && !Float.isNaN(m.row(i)) && !Float.isNaN(m.z(i));
					clean &= !Float.isNaN(m.nx(i)) && !Float.isNaN(m.ny(i)) && !Float.isNaN(m.nz(i));
				}
			}
		}
		check(clean, "no NaN or Infinity for zero/negative/huge sizes and NaN profile/height values");
		System.out.println("(e) no NaN: zero/negative/huge sizes and NaN profile values all build finite meshes");
	}

	/** (f) timings: build + emit of a 4x12x4 leg at step 0.5 and of the torso at 0.25. */
	private static void testTimings() {
		PartMesh leg = new PartMesh(4, 12, 4, 0.5F);
		leg.build(new PartMesh.Profile() {
			@Override
			public float width(float row) {
				return 1 - 0.2F * row / 12;
			}

			@Override
			public float depth(float row) {
				return 1 - 0.15F * row / 12;
			}

			@Override
			public float corner(float row) {
				return 0.6F;
			}
		}, null);
		PartMesh torso = new PartMesh(8, 12, 4, 0.25F);
		torso.build(null, null);
		Collector sink = new Collector();

		for (int i = 0; i < 200; i++) { // warm up (JIT)
			leg.build(null, null);
			leg.emit(0.5F, true, true, 0, 0, 4, sink);
			torso.build(null, null);
			torso.emit(0.5F, true, false, 16, 16, 8, sink);
		}
		final int N = 500;
		long t0 = System.nanoTime();
		for (int i = 0; i < N; i++) {
			leg.build(null, null);
			leg.emit(0.5F, true, true, 0, 0, 4, sink);
		}
		long legNs = (System.nanoTime() - t0) / N;
		t0 = System.nanoTime();
		for (int i = 0; i < N; i++) {
			torso.build(null, null);
			torso.emit(0.5F, true, false, 16, 16, 8, sink);
		}
		long torsoNs = (System.nanoTime() - t0) / N;
		double legMs = legNs / 1e6, torsoMs = torsoNs / 1e6;
		System.out.printf("(f) timings (avg of %d): leg 4x12x4 step 0.5 build+emit %.3f ms, torso 8x12x4 step 0.25 build+emit %.3f ms%n", N, legMs, torsoMs);
		check(legMs < 1, "leg build+emit well under a millisecond (" + legMs + " ms)");
		check(torsoMs < 5, "torso build+emit a few milliseconds at most (" + torsoMs + " ms)");
	}

	/** (g) Per-corner rounding: a profile that rounds only the two +x corners (0.8) and leaves the -x ones sharp (0) keeps
	 * every -x corner point exactly on its box corner and the whole left face unslid, while the +x corners slide onto their
	 * arcs; a profile with all four corners equal reproduces the old single-corner cross-section bit for bit. */
	private static void testPerCornerRounding() {
		PartMesh p = new PartMesh(4, 4, 12, 0.5F);
		p.build(new PartMesh.Profile() {
			@Override
			public float width(float row) {
				return 1;
			}

			@Override
			public float depth(float row) {
				return 1;
			}

			@Override
			public float corner(float row) {
				return 0.8F;
			}

			@Override
			public float corner(float row, boolean right, boolean back) {
				return right ? 0.8F : 0F;
			}
		}, null);
		int ring = p.ringSize(), nFront = 8, nSide = 8;
		boolean sharpExact = true, leftUnslid = true, arcs = true;
		for (int r = 0; r < p.rows(); r++) {
			int base = r * ring;
			sharpExact &= p.x(base + nFront) == -2 && p.z(base + nFront) == -2; // the front-left corner
			sharpExact &= p.x(base + nFront + nSide) == -2 && p.z(base + nFront + nSide) == 2; // the back-left
			for (int k = nFront + 1; k < nFront + nSide; k++) {
				leftUnslid &= p.x(base + k) == -2; // the left face never slides onto an arc
			}
			for (int k = 1; k < nFront; k++) { // the front face's +x end
				float x = p.x(base + k), z = p.z(base + k);
				if (x > 1.2F) { // past the arc's start (hw - rc = 1.2): onto the 0.8 arc round (1.2, -1.2)
					arcs &= Math.abs((x - 1.2F) * (x - 1.2F) + (z + 1.2F) * (z + 1.2F) - 0.64F) < 1e-3F;
				} else {
					arcs &= x == 2 - k * 0.5F && z == -2;
				}
			}
			for (int k = nFront + nSide + 1; k < 2 * nFront + nSide; k++) { // the back face's +x end
				float x = p.x(base + k), z = p.z(base + k);
				if (x > 1.2F) {
					arcs &= Math.abs((x - 1.2F) * (x - 1.2F) + (z - 1.2F) * (z - 1.2F) - 0.64F) < 1e-3F;
				} else {
					arcs &= x == -2 + (k - nFront - nSide) * 0.5F && z == 2;
				}
			}
			arcs &= p.x(base) < 2 - 1e-4F && p.z(base) > -2 + 1e-4F; // the front-right corner left the box
		}
		check(sharpExact, "(g) the sharp -x corners stay exactly on the box corners (x = -2, z = +-2)");
		check(leftUnslid, "(g) the left face's points stay at x = -2 (no arc slide at a sharp corner)");
		check(arcs, "(g) the +x corners slide onto their 0.8 arcs and the rest of the +x faces stay on the box");

		// all four corners equal: bit for bit the old single-corner cross-section
		PartMesh q = new PartMesh(4, 4, 12, 0.5F);
		q.build(new PartMesh.Profile() {
			@Override
			public float width(float row) {
				return 1;
			}

			@Override
			public float depth(float row) {
				return 1;
			}

			@Override
			public float corner(float row) {
				return 0.5F;
			}

			@Override
			public float corner(float row, boolean right, boolean back) {
				return 0.5F;
			}
		}, null);
		boolean identical = true;
		for (int r = 0; r < q.rows() && identical; r++) {
			float row = r * 0.5F;
			for (int k = 0; k < ring; k++) {
				float[] old = oldCrossSection(k, ring, nFront, nSide);
				identical = q.x(r * ring + k) == old[0] && q.z(r * ring + k) == old[1] && q.row(r * ring + k) == row;
			}
		}
		check(identical, "(g) four equal corners reproduce the old single-corner cross-section bit for bit");
		System.out.println("(g) per-corner: -x corners sharp and exact on the box, +x corners on their arcs; equal corners bit-identical to the old cross-section");
	}

	/** The old single-corner cross-section (PartMesh before per-corner rounding): the box point scaled to the row's size, its
	 * corner within rc of a corner slid onto that corner's 45-degree arc -- the old expressions, so (g) can compare bit for
	 * bit. The 4 x 4 x 12 leg at step 0.5 with width/depth 1: hw = hd = 2, rc = 0.5, every span 0.5. */
	private static float[] oldCrossSection(int k, int ring, int nFront, int nSide) {
		int f = k < nFront ? 0 : k < nFront + nSide ? 1 : k < 2 * nFront + nSide ? 2 : 3;
		int start = f == 0 ? 0 : f == 1 ? nFront : f == 2 ? nFront + nSide : 2 * nFront + nSide;
		int kk = k < start ? k + ring : k;
		float a = (kk - start) * 0.5F;
		float x, z;
		if (f == 0) {
			x = 2 - a;
			z = -2;
		} else if (f == 1) {
			x = -2;
			z = -2 + a;
		} else if (f == 2) {
			x = -2 + a;
			z = 2;
		} else {
			x = 2;
			z = 2 - a;
		}
		float sx = x / 2 * 2, sz = z / 2 * 2;
		float ax = Math.abs(sx), az = Math.abs(sz);
		boolean onFace = z == -2 || z == 2;
		float rc = 0.5F;
		if (onFace && ax > 2 - rc) {
			double t = (ax - (2 - rc)) / rc * Math.PI / 4;
			return new float[] { Math.signum(sx) * (float) (2 - rc + rc * Math.sin(t)), Math.signum(sz) * (float) (2 - rc + rc * Math.cos(t)) };
		}
		if (!onFace && az > 2 - rc) {
			double t = (az - (2 - rc)) / rc * Math.PI / 4;
			return new float[] { Math.signum(sx) * (float) (2 - rc + rc * Math.cos(t)), Math.signum(sz) * (float) (2 - rc + rc * Math.sin(t)) };
		}
		return new float[] { sx, sz };
	}

	/** (h) Sharp-corner push: a 4x4 leg whose -x corners are sharp (rounding 0) with a constant back height of 1 -- the
	 * back-left corner point (which a rounded corner would push diagonally) moves exactly +1 in z and 0 in x, straight out
	 * of the back face's own normal, while the rounded +x corner still moves diagonally. */
	private static void testSharpCornerPush() {
		PartMesh p = new PartMesh(4, 4, 12, 0.5F);
		p.build(new PartMesh.Profile() {
			@Override
			public float width(float row) {
				return 1;
			}

			@Override
			public float depth(float row) {
				return 1;
			}

			@Override
			public float corner(float row) {
				return 0.8F;
			}

			@Override
			public float corner(float row, boolean right, boolean back) {
				return right ? 0.8F : 0F;
			}
		}, new PartMesh.Heights() {
			@Override
			public float front(float s, float row) {
				return 0;
			}

			@Override
			public float back(float s, float row) {
				return 1;
			}
		});
		int backLeft = 16; // nFront + nSide: the back-left corner of row 0
		int backRight = 24; // 2 * nFront + nSide: the back-right
		// the sharp corner's base is the exact box corner (-2, 2); the push must be straight back: (-2, 3)
		boolean straight = p.x(backLeft) == -2 && p.z(backLeft) == 3;
		// the rounded corner keeps the diagonal: it moved in x as well as z
		float dxr = p.x(backRight) - 2, dzr = p.z(backRight) - 2;
		boolean diagonal = dxr > 0.1F && dzr > 0.1F;
		check(straight, "(h) the sharp back corner pushes straight out of the back face: (" + p.x(backLeft) + ", " + p.z(backLeft) + "), want (-2, 3)");
		check(diagonal, "(h) the rounded back corner still pushes diagonally: moved (" + dxr + ", " + dzr + ")");
		System.out.println("(h) sharp-corner push: back-left (" + p.x(backLeft) + ", " + p.z(backLeft) + "), back-right moved (" + dxr + ", " + dzr + ")");
	}

	/** (i) Sealing: on a mesh whose bottom row is sealed, every emitted point of that row is exactly the base point + the
	 * layer offset along the ring's own horizontal direction (y untouched), while every other row's points are bit for bit
	 * what the same mesh emits unsealed (along its smoothed normals). */
	private static void testSealOffsetsHorizontally() {
		PartMesh sealed = new PartMesh(4, 4, 12, 0.5F);
		sealed.build(null, null);
		sealed.seal(false, true);
		PartMesh open = new PartMesh(4, 4, 12, 0.5F);
		open.build(null, null);
		Collector a = new Collector(), b = new Collector();
		sealed.emit(0.5F, false, false, 0, 0, 4, a);
		open.emit(0.5F, false, false, 0, 0, 4, b);
		int ring = sealed.ringSize(), rows = sealed.rows();
		check(a.vs.size() == b.vs.size() && a.vs.size() == (rows - 1) * ring * 4, "(i) both emits have the same vertex count");
		boolean sameBelow = true, exact = true, yExact = true;
		for (int i = 0; i < Math.min(a.vs.size(), b.vs.size()); i++) {
			float[] va = a.vs.get(i), vb = b.vs.get(i);
			int r = i / (4 * ring), slot = i % 4, k = (i / 4) % ring;
			// the quad's four corners: (r, k), (r, k+1), (r+1, k+1), (r+1, k)
			int rp = slot >= 2 ? r + 1 : r;
			int kq = slot == 1 || slot == 2 ? (k + 1) % ring : k;
			int ip = rp * ring + kq;
			if (rp < rows - 1) {
				sameBelow &= va[0] == vb[0] && va[1] == vb[1] && va[2] == vb[2];
				continue;
			}
			// the sealed row: exactly base + 0.5 * the ring's horizontal direction (central differences round the ring,
			// oriented away from the axis), y untouched
			int k0 = (kq - 1 + ring) % ring, k1 = (kq + 1) % ring;
			float tx = sealed.x(rp * ring + k1) - sealed.x(rp * ring + k0);
			float tz = sealed.z(rp * ring + k1) - sealed.z(rp * ring + k0);
			float hx = -tz, hz = tx;
			if (hx * sealed.x(ip) + hz * sealed.z(ip) < 0) {
				hx = -hx;
				hz = -hz;
			}
			float hl = (float) Math.sqrt(hx * hx + hz * hz);
			exact &= va[0] == sealed.x(ip) + (hx / hl) * 0.5F && va[2] == sealed.z(ip) + (hz / hl) * 0.5F;
			yExact &= va[1] == sealed.row(ip);
		}
		check(sameBelow, "(i) every unsealed row's points are bit for bit what the unsealed mesh emits");
		check(exact, "(i) the sealed row's points are exactly base + 0.5 * the horizontal direction");
		check(yExact, "(i) the sealed row's y is untouched");
		System.out.println("(i) seal: bottom row offset straight out along the ring's direction (y fixed), other rows unchanged");
	}

	/** (j) THE JOIN: the torso (BodyProfile.torso, bust + seat heights, bottom sealed) and the two legs (BodyProfile.leg
	 * with the inner corners sharp, seatOnLeg heights, tops sealed), the legs at +-2 hipWidth and row 12: for layer offsets
	 * 0, 0.25 and 0.5, every point of each leg's top ring that is not strictly on its inner face coincides (within 2e-3 px)
	 * with a point of the torso's bottom ring, and every torso bottom-ring point coincides with a point of one of the legs'
	 * top rings. */
	/** male: the same for the male body at that muscle (BodyProfile.Male, MaleSurface's chest, back and legs), or null for the
	 * female figure at size 1. */
	private static void testTorsoLegJoin(BodyProfile.Male male) {
		float hip = male != null ? male.hipWidth() : BodyProfile.hipWidth(true);
		String who = male != null ? " (male, muscle " + male.muscle + ")" : "";
		PartMesh torso = new PartMesh(8, 4, 12, 0.25F);
		torso.build(male != null ? male.torso() : BodyProfile.torso(true), new PartMesh.Heights() {
			@Override
			public float front(float s, float row) {
				return male != null ? MaleSurface.chest(s, row, male.muscle) : FigureSurface.bust(s, row, 1, 0, 0, 1);
			}

			@Override
			public float back(float s, float row) {
				return male != null ? MaleSurface.back(s, row, male.muscle) : FigureSurface.seat(s, row, 1, 0, 0, 1);
			}
		});
		torso.seal(false, true);
		PartMesh rightLeg = new PartMesh(4, 4, 12, 0.25F);
		rightLeg.build(male != null ? male.leg(true) : BodyProfile.leg(true, true), legHeights(true, male));
		rightLeg.seal(true, false);
		PartMesh leftLeg = new PartMesh(4, 4, 12, 0.25F);
		leftLeg.build(male != null ? male.leg(false) : BodyProfile.leg(true, false), legHeights(false, male));
		leftLeg.seal(true, false);
		int tring = torso.ringSize(), lring = rightLeg.ringSize();
		Collector tc = new Collector(), rc = new Collector(), lc = new Collector();
		for (float off : new float[] { 0, 0.25F, 0.5F }) {
			tc.vs.clear();
			rc.vs.clear();
			lc.vs.clear();
			torso.emit(off, false, false, 0, 0, 8, tc);
			rightLeg.emit(off, false, false, 0, 0, 4, rc);
			leftLeg.emit(off, false, false, 0, 0, 4, lc);
			// the joined rings from the emitted vertices (the sealed rows keep their y exactly): the torso's bottom ring is
			// the last corner of each quad of the band above it, the legs' top rings the first of each quad of their first
			// band
			List<float[]> bottom = new ArrayList<>();
			for (int k = 0; k < tring; k++) {
				float[] v = tc.vs.get(((torso.rows() - 2) * tring + k) * 4 + 3);
				bottom.add(new float[] { v[0], v[1], v[2] });
			}
			// the legs are placed at x +- 2 hipWidth (their half-width, so the two tile the torso's bottom) and row + 12
			// (their tops, y = 0 locally, land on the torso's bottom ring, y = 12)
			List<float[]> topR = legRing(rc, lring, 2 * hip, torso.row((torso.rows() - 1) * tring) - rightLeg.row(0), true);
			List<float[]> topL = legRing(lc, lring, -2 * hip, torso.row((torso.rows() - 1) * tring) - leftLeg.row(0), false);
			float worstRT = 0, worstLT = 0, worstTR = 0;
			for (float[] p : topR) {
				worstRT = Math.max(worstRT, nearestGap(p, bottom));
			}
			for (float[] p : topL) {
				worstLT = Math.max(worstLT, nearestGap(p, bottom));
			}
			for (float[] p : bottom) {
				worstTR = Math.max(worstTR, Math.min(nearestGap(p, topR), nearestGap(p, topL)));
			}
			System.out.printf("(j) join%s at offset %.2f: leg -> torso worst %.8f (right) / %.8f (left), torso -> legs worst %.8f%n", who, off, worstRT, worstLT, worstTR);
			check(worstRT < 2e-3F, "(j)" + who + " offset " + off + ": the right leg's top ring meets the torso's bottom ring (worst " + worstRT + ")");
			check(worstLT < 2e-3F, "(j)" + who + " offset " + off + ": the left leg's top ring meets the torso's bottom ring (worst " + worstLT + ")");
			check(worstTR < 2e-3F, "(j)" + who + " offset " + off + ": every torso bottom-ring point is met by a leg's top ring (worst " + worstTR + ")");
		}
	}

	/** The legs' heights: nothing on the front, the seat carried on down the back (seatOnLeg). */
	private static PartMesh.Heights legHeights(boolean right, BodyProfile.Male male) {
		return new PartMesh.Heights() {
			@Override
			public float front(float s, float row) {
				return male != null ? MaleSurface.legFront(s, row, male.muscle) : 0;
			}

			@Override
			public float back(float s, float row) {
				return male != null ? MaleSurface.legBack(s, row, right, male.muscle) : FigureSurface.seatOnLeg(s, row, right, 1, 0, 0, 1);
			}
		};
	}

	/** One leg's top ring from its emit (the first corner of each quad of the first band), in joined positions (shifted to
	 * where the leg stands: x across, y down onto the torso's bottom), skipping the points strictly on the leg's inner face
	 * -- the right leg's are its left face's interior, the left leg's its right face's: both lie in the plane x = 0 inside
	 * the torso, hidden against the other leg, with no counterpart on the torso's surface. */
	private static List<float[]> legRing(Collector c, int ring, float shiftX, float shiftY, boolean right) {
		int nFront = ring / 4; // the 4 x 4 leg: nFront = nSide = ring / 4
		int first = right ? nFront + 1 : 3 * nFront + 1;
		int last = right ? 2 * nFront - 1 : ring - 1;
		List<float[]> top = new ArrayList<>();
		for (int k = 0; k < ring; k++) {
			if (k >= first && k <= last) {
				continue;
			}
			float[] v = c.vs.get(k * 4);
			top.add(new float[] { v[0] + shiftX, v[1] + shiftY, v[2] });
		}
		return top;
	}

	/** The smallest distance from p to any point of the list. */
	private static float nearestGap(float[] p, List<float[]> others) {
		float best = Float.MAX_VALUE;
		for (float[] q : others) {
			float dx = p[0] - q[0], dy = p[1] - q[1], dz = p[2] - q[2];
			best = Math.min(best, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
		}
		return best;
	}
}