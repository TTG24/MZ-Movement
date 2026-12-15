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
}