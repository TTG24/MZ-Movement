import com.mzcod.tacticalmovement.client.cutscene.body.RoundMesh;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Standalone checks for RoundMesh (default package, compiled together with RoundMesh.java; no gradle, no Minecraft).
 * Run: javac -d /tmp/cc-round <RoundMesh.java> <this> && java -cp /tmp/cc-round RoundMeshCheck
 */
public class RoundMeshCheck {
	static int failures = 0;

	public static void main(String[] args) {
		checkA_plainBox();
		runBcd();
		checkE_cornerClamp();
		checkF_dome();
		checkG_junk();
		System.out.println(failures == 0 ? "ALL CHECKS PASSED" : failures + " FAILURE(S)");
		if (failures != 0) {
			System.exit(1);
		}
	}

	// ---------------------------------------------------------------- collectors

	static final class Coll implements RoundMesh.Sink {
		final List<float[]> vs = new ArrayList<>();

		@Override
		public void vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
			vs.add(new float[] { x, y, z, u, v, nx, ny, nz });
		}
	}

	static void fail(String what) {
		failures++;
		System.out.println("FAIL: " + what);
	}

	static void ok(String what) {
		System.out.println("ok: " + what);
	}

	// ---------------------------------------------------------------- sections

	/** Straight part along +Y: centre (0, yTop - row/16, 0), BodyRig's frame right=(-1,0,0), up=(0,1,0), front=(0,0,1). */
	static float[] straight(float yTop, float... rows) {
		float[] s = new float[rows.length * 13];
		for (int i = 0; i < rows.length; i++) {
			int o = i * 13;
			s[o] = 0;
			s[o + 1] = yTop - rows[i] / 16f;
			s[o + 2] = 0;
			s[o + 3] = -1;
			s[o + 4] = 0;
			s[o + 5] = 0;
			s[o + 6] = 0;
			s[o + 7] = 1;
			s[o + 8] = 0;
			s[o + 9] = 0;
			s[o + 10] = 0;
			s[o + 11] = 1;
			s[o + 12] = rows[i];
		}
		return s;
	}

	/**
	 * Bent limb like BodyRig.limb: 5 sections along a limb that bends 60 degrees about X at mid-length. Sections 0-2
	 * run straight down +Y; sections 3-4 continue along the bent direction. Frame stays BodyRig's (right=-X of the
	 * local direction, up along the local direction reversed, front perpendicular).
	 */
	static float[] bentLimb() {
		float[] rows = { 0, 4, 6, 8, 12 };
		float bend = (float) Math.toRadians(60);
		float[] s = new float[5 * 13];
		// joint at the end of section 2 (row 6); sections 3,4 bend by 60 degrees about X
		float jy = -6 / 16f;
		float cb = (float) Math.cos(bend), sb = (float) Math.sin(bend);
		for (int i = 0; i < 5; i++) {
			int o = i * 13;
			float row = rows[i];
			float cx, cy, cz;
			if (row <= 6) {
				cx = 0;
				cy = -row / 16f;
				cz = 0;
			} else {
				float along = (row - 6) / 16f; // distance past the joint along the bent direction
				cx = 0;
				cy = jy - along * cb;
				cz = along * sb;
			}
			s[o] = cx;
			s[o + 1] = cy;
			s[o + 2] = cz;
			// right: perpendicular to the local direction, in the YZ plane
			float dirY, dirZ;
			if (row <= 6) {
				dirY = -1;
				dirZ = 0;
			} else {
				dirY = -cb;
				dirZ = sb;
			}
			// up = -direction (points from bottom to top along the limb)
			s[o + 6] = 0;
			s[o + 7] = -dirY;
			s[o + 8] = -dirZ;
			// right = (-1, 0, 0) rotated the same way: stays (-1,0,0) for a bend about X
			s[o + 3] = -1;
			s[o + 4] = 0;
			s[o + 5] = 0;
			// front = right x up ... BodyRig: right = front x up, so front = up x right
			s[o + 9] = s[o + 7] * s[o + 5] - s[o + 8] * s[o + 4];
			s[o + 10] = s[o + 8] * s[o + 3] - s[o + 6] * s[o + 5];
			s[o + 11] = s[o + 6] * s[o + 4] - s[o + 7] * s[o + 3];
			s[o + 12] = row;
		}
		return s;
	}

	// ---------------------------------------------------------------- a: plain box surface and UVs

	/**
	 * Port of BodyRig.box's UV rule (the code, not the task text): sides at v = v0+d+row with u per face from the
	 * lateral pixel coordinate; caps spread over their rectangles. a = pixels along right, b = pixels along front,
	 * both relative to the section centre; hwp/hdp are the part's half sizes with inflate.
	 */
	static float portU(int face, float q, float hwp, float hdp, float tw, float u0, float d) {
		return switch (face) {
			case 0 -> u0 + d + tw * (hwp - q) / (2 * hwp); // front: u0+d at +right
			case 1 -> u0 + 2 * d + tw + tw * (q + hwp) / (2 * hwp); // back: u0+2d+tw at -right
			case 2 -> u0 + d * (q + hdp) / (2 * hdp); // right: u0 at -front
			default -> u0 + d + tw + d * (hdp - q) / (2 * hdp); // left: u0+d+tw at +front to u0+2d+tw at -front (spans d)
		};
	}

	static void checkA_plainBox() {
		float w = 4, d = 6, tw = 5, u0 = 8, v0 = 20, yTop = 1.5f;
		float[] rows = { 0, 5, 9 };
		float[] sec = straight(yTop, rows);
		Coll c = new Coll();
		RoundMesh.box(sec, w, d, tw, u0, v0, 0, 0, 0, 0, true, true, c);
		if (c.vs.isEmpty()) {
			fail("a: emitted nothing");
			return;
		}
		float hwp = w / 2, hdp = d / 2;
		float yBot = yTop - rows[rows.length - 1] / 16f;
		int badPlane = 0, badUv = 0;
		for (float[] p : c.vs) {
			float x = p[0], y = p[1], z = p[2];
			// lateral pixel coordinates relative to the section centre at this height
			float a = -x * 16, b = z * 16; // right = (-1,0,0), front = (0,0,1)
			boolean onTop = Math.abs(y - yTop) < 1e-5f, onBot = Math.abs(y - yBot) < 1e-5f;
			boolean onFront = Math.abs(b - hdp) < 1e-4f, onBack = Math.abs(b + hdp) < 1e-4f;
			boolean onRight = Math.abs(a - hwp) < 1e-4f, onLeft = Math.abs(a + hwp) < 1e-4f;
			boolean onPlane = onTop || onBot || onFront || onBack || onRight || onLeft;
			if (!onPlane) {
				badPlane++;
				continue;
			}
			// Expected UV: sides use v = v0+d+row; caps spread over their rectangles. A vertex on the shared edge ring
			// is emitted twice — once with side UVs by the side strip, once with cap UVs by the cap (the same seam
			// BodyRig.box has) — and a corner vertex lies on two side planes whose UV rules can disagree at that corner
			// (BodyRig.box's own wrap seam), so it passes when it matches ANY rule applying to the planes it lies on.
			float row = (yTop - y) * 16;
			float bestDu = Float.MAX_VALUE, bestDv = Float.MAX_VALUE;
			if (onFront) {
				float eu = portU(0, a, hwp, hdp, tw, u0, d);
				bestDu = Math.min(bestDu, Math.abs(p[3] - eu));
				bestDv = Math.min(bestDv, Math.abs(p[4] - (v0 + d + row)));
			}
			if (onBack) {
				float eu = portU(1, a, hwp, hdp, tw, u0, d);
				bestDu = Math.min(bestDu, Math.abs(p[3] - eu));
				bestDv = Math.min(bestDv, Math.abs(p[4] - (v0 + d + row)));
			}
			if (onRight) {
				float eu = portU(2, b, hwp, hdp, tw, u0, d);
				bestDu = Math.min(bestDu, Math.abs(p[3] - eu));
				bestDv = Math.min(bestDv, Math.abs(p[4] - (v0 + d + row)));
			}
			if (onLeft) {
				float eu = portU(3, b, hwp, hdp, tw, u0, d);
				bestDu = Math.min(bestDu, Math.abs(p[3] - eu));
				bestDv = Math.min(bestDv, Math.abs(p[4] - (v0 + d + row)));
			}
			if (onTop || onBot) {
				float eu = u0 + d + (onTop ? 0 : tw) + tw * (hwp - a) / (2 * hwp);
				float ev = v0 + d * (b + hdp) / (2 * hdp);
				bestDu = Math.min(bestDu, Math.abs(p[3] - eu));
				bestDv = Math.min(bestDv, Math.abs(p[4] - ev));
			}
			if (bestDu > 1e-3f || bestDv > 1e-3f) {
				badUv++;
			}
		}
		if (badPlane != 0) {
			fail("a: " + badPlane + " vertices off every face plane");
		}
		if (badUv != 0) {
			fail("a: " + badUv + " vertices with UVs off BodyRig.box's rule");
		}
		if (badPlane == 0 && badUv == 0) {
			ok("a: plain box (corner=0, round=0): " + c.vs.size() + " vertices on the box planes, UVs match the ported rule");
		}
	}

	// ---------------------------------------------------------------- b, c, d over a set of configs

	static final class Cfg {
		String name;
		float[] sec;
		float w, d, tw, u0, v0, inflate, corner, rt, rb, row0, rowLast;
	}

	static Cfg cfg(String name, float[] sec, float w, float d, float tw, float inflate, float corner, float rt, float rb) {
		Cfg c = new Cfg();
		c.name = name;
		c.sec = sec;
		c.w = w;
		c.d = d;
		c.tw = tw;
		c.u0 = 3;
		c.v0 = 5;
		c.inflate = inflate;
		c.corner = corner;
		c.rt = rt;
		c.rb = rb;
		c.row0 = sec[12];
		c.rowLast = sec[sec.length - 13 + 12];
		return c;
	}

	static void runBcd() {
		Cfg[] cfgs = {
			cfg("straight 4x12x4", straight(0, 0, 12), 4, 12, 4, 0, 0, 0, 0),
			cfg("bent limb 60deg", bentLimb(), 4, 4, 4, 0.25f, 1, 1.5f, 1),
			cfg("head 8x8x8 r2/2/2", straight(0, 0, 4, 8), 8, 8, 8, 0, 2, 2, 2),
			cfg("slim arm w3 tw4", straight(0, 0, 10), 3, 3, 4, 0.25f, 1, 1, 1),
		};
		for (Cfg c : cfgs) {
			Coll col = new Coll();
			RoundMesh.box(c.sec, c.w, c.d, c.tw, c.u0, c.v0, c.inflate, c.corner, c.rt, c.rb, true, true, col);
			if (col.vs.isEmpty()) {
				fail(c.name + ": emitted nothing");
				continue;
			}
			watertight(c, col);
			uvBounds(c, col);
			normals(c, col);
		}
	}

	/** b: every undirected edge (positions quantised to 1e-4 blocks) used exactly twice; zero-length edges ignored (rule 5). */
	static void watertight(Cfg c, Coll col) {
		List<float[]> vs = col.vs;
		if (vs.size() % 4 != 0) {
			fail(c.name + " b: " + vs.size() + " vertices, not a multiple of 4 (Sink contract broken)");
			return;
		}
		Map<String, int[]> edges = new HashMap<>();
		int zero = 0;
		for (int q = 0; q < vs.size(); q += 4) {
			for (int e = 0; e < 4; e++) {
				float[] p = vs.get(q + e), r = vs.get(q + (e + 1) % 4);
				long px = Math.round(p[0] * 10000), py = Math.round(p[1] * 10000), pz = Math.round(p[2] * 10000);
				long qx = Math.round(r[0] * 10000), qy = Math.round(r[1] * 10000), qz = Math.round(r[2] * 10000);
				if (px == qx && py == qy && pz == qz) {
					zero++;
					continue;
				}
				String a = px + "," + py + "," + pz, b = qx + "," + qy + "," + qz;
				String key = a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
				// compute, not merge: merge's remapping function does not run on the first insertion, which would
				// under-count every edge by one
				edges.compute(key, (k2, v2) -> {
					if (v2 == null) {
						v2 = new int[1];
					}
					v2[0]++;
					return v2;
				});
			}
		}
		int bad = 0;
		for (int[] n : edges.values()) {
			if (n[0] != 2) {
				bad++;
			}
		}
		if (bad != 0) {
			fail(c.name + " b: " + bad + " of " + edges.size() + " edges used != 2 times");
		} else {
			ok(c.name + " b: watertight (" + edges.size() + " edges each used twice, " + zero + " zero-length ignored)");
		}
	}

	/** c: UVs inside [u0, u0+2d+2tw] x [v0, v0+d+length], length = rowLast+inflate - (row0-inflate). */
	static void uvBounds(Cfg c, Coll col) {
		float len = c.rowLast + c.inflate - (c.row0 - c.inflate);
		float uMax = c.u0 + 2 * c.d + 2 * c.tw, vMax = c.v0 + c.d + len;
		int bad = 0;
		for (float[] p : col.vs) {
			if (p[3] < c.u0 - 1e-3f || p[3] > uMax + 1e-3f || p[4] < c.v0 - 1e-3f || p[4] > vMax + 1e-3f) {
				bad++;
			}
		}
		if (bad != 0) {
			fail(c.name + " c: " + bad + " vertices with UVs outside [" + c.u0 + ", " + uMax + "] x [" + c.v0 + ", " + vMax + "]");
		} else {
			ok(c.name + " c: all " + col.vs.size() + " UVs inside the part's rectangle");
		}
	}

	static float[] norm3(float x, float y, float z) {
		float l = (float) Math.sqrt(x * x + y * y + z * z);
		return new float[] { x / l, y / l, z / l };
	}

	/** The axis point at a given row: section centres interpolated by row (what the rings' centres lie on). */
	static float[] axisPoint(Cfg c, float row) {
		float[] s = c.sec;
		int n = s.length / 13;
		if (row <= s[12]) {
			return new float[] { s[0], s[1], s[2] };
		}
		for (int i = 0; i + 1 < n; i++) {
			float r0 = s[i * 13 + 12], r1 = s[(i + 1) * 13 + 12];
			if (row <= r1 || i + 2 == n) {
				float t = r1 > r0 ? (row - r0) / (r1 - r0) : 0;
				t = Math.max(0, Math.min(1, t));
				return new float[] {
					s[i * 13] + (s[(i + 1) * 13] - s[i * 13]) * t,
					s[i * 13 + 1] + (s[(i + 1) * 13 + 1] - s[i * 13 + 1]) * t,
					s[i * 13 + 2] + (s[(i + 1) * 13 + 2] - s[i * 13 + 2]) * t };
			}
		}
		int o = (n - 1) * 13;
		return new float[] { s[o], s[o + 1], s[o + 2] };
	}

	/** d: normals unit length and outward: along the end direction at caps, else dot(n, p - axis point at that row) > 0. */
	static void normals(Cfg c, Coll col) {
		float[] uTop = norm3(c.sec[6], c.sec[7], c.sec[8]);
		int lo = (c.sec.length / 13 - 1) * 13;
		float[] uBot = norm3(c.sec[lo + 6], c.sec[lo + 7], c.sec[lo + 8]);
		float[] pTop = axisPoint(c, c.row0), pBot = axisPoint(c, c.rowLast);
		int badUnit = 0, badOut = 0;
		for (float[] p : col.vs) {
			float nx = p[5], ny = p[6], nz = p[7];
			float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
			if (Math.abs(l - 1) > 1e-3f) {
				badUnit++;
				continue;
			}
			float nut = nx * uTop[0] + ny * uTop[1] + nz * uTop[2];
			float nub = nx * uBot[0] + ny * uBot[1] + nz * uBot[2];
			if (nut > 0.99f) {
				// points along the top end direction: must actually be at the top
				float dx = p[0] - pTop[0], dy = p[1] - pTop[1], dz = p[2] - pTop[2];
				if (dx * uTop[0] + dy * uTop[1] + dz * uTop[2] < -1e-3f) {
					badOut++;
				}
			} else if (nub < -0.99f) {
				float dx = p[0] - pBot[0], dy = p[1] - pBot[1], dz = p[2] - pBot[2];
				if (dx * uBot[0] + dy * uBot[1] + dz * uBot[2] > 1e-3f) {
					badOut++;
				}
			} else {
				// side: outward from the axis at this vertex's row (tolerance covers dome centre offsets and float noise)
				float row = Math.max(c.row0, Math.min(c.rowLast, p[4] - (c.v0 + c.d)));
				float[] C = axisPoint(c, row);
				float dot = nx * (p[0] - C[0]) + ny * (p[1] - C[1]) + nz * (p[2] - C[2]);
				if (dot < -0.005f) {
					badOut++;
				}
			}
		}
		if (badUnit != 0) {
			fail(c.name + " d: " + badUnit + " normals not unit length");
		}
		if (badOut != 0) {
			fail(c.name + " d: " + badOut + " normals not pointing outward");
		}
		if (badUnit == 0 && badOut == 0) {
			ok(c.name + " d: all normals unit and outward");
		}
	}

	// ---------------------------------------------------------------- e: corner rounding stays inside the plain box

	/**
	 * e: corner 1.5 on a 6x6 part, no domes and no caps, so every vertex is side surface. The rounding may only pull
	 * the surface inwards: nothing farther from the axis than the plain box's corner, and the face centre lines stay
	 * exactly on the box faces.
	 */
	static void checkE_cornerClamp() {
		float[] sec = straight(0, 0, 4, 8);
		Coll col = new Coll();
		RoundMesh.box(sec, 6, 6, 4, 3, 5, 0, 1.5f, 0, 0, false, false, col);
		if (col.vs.isEmpty()) {
			fail("e: emitted nothing");
			return;
		}
		float hwp = 3; // half sizes in pixels; the axis is the Y axis through (0, y, 0)
		float cornerDist = (float) Math.sqrt(hwp * hwp + hwp * hwp); // the plain box's corner distance
		int tooFar = 0, offFace = 0;
		float maxR = 0;
		for (float[] p : col.vs) {
			float a = -p[0] * 16, b = p[2] * 16; // right = (-1,0,0), front = (0,0,1)
			float r = (float) Math.sqrt(a * a + b * b);
			if (r > maxR) {
				maxR = r;
			}
			if (r > cornerDist + 1e-4f || Math.abs(a) > hwp + 1e-4f || Math.abs(b) > hwp + 1e-4f) {
				tooFar++;
			}
			// face centre lines (a = 0 on front/back, b = 0 on left/right) stay exactly on the box faces
			if (Math.abs(a) < 1e-6f && Math.abs(Math.abs(b) - hwp) > 1e-6f) {
				offFace++;
			}
			if (Math.abs(b) < 1e-6f && Math.abs(Math.abs(a) - hwp) > 1e-6f) {
				offFace++;
			}
		}
		if (tooFar != 0) {
			fail("e: " + tooFar + " vertices beyond the plain box (corner distance " + cornerDist + " px)");
		}
		if (offFace != 0) {
			fail("e: " + offFace + " face-centre-line vertices not exactly on the box faces");
		}
		if (tooFar == 0 && offFace == 0) {
			ok("e: corner 1.5: max radius " + String.format("%.3f", maxR) + " px <= plain corner "
					+ String.format("%.3f", cornerDist) + " px, centre lines exactly on the faces");
		}
	}

	// ---------------------------------------------------------------- f: domed head

	/**
	 * f: the head (8x8x8, corner 2, roundTop 2, roundBottom 2) with its top dome and cap. The dome must not rise above
	 * the head's top plane, the cap's fan must put a vertex at the top centre, and the flat cap is the shrunk
	 * cross-section — half size hwp - roundTop = 2 px — so it is well under the full 8x8 outline.
	 */
	static void checkF_dome() {
		float[] sec = straight(0, 0, 4, 8);
		Coll col = new Coll();
		RoundMesh.box(sec, 8, 8, 8, 3, 5, 0, 2, 2, 2, true, true, col);
		if (col.vs.isEmpty()) {
			fail("f: emitted nothing");
			return;
		}
		float maxY = -Float.MAX_VALUE;
		boolean centre = false;
		float maxCap = 0;
		for (float[] p : col.vs) {
			if (p[1] > maxY) {
				maxY = p[1];
			}
			// the fan centre: a vertex at the top centre of the head (row 0, inflate 0, so y = 0)
			if (Math.abs(p[0]) < 1e-6f && Math.abs(p[1]) < 1e-6f && Math.abs(p[2]) < 1e-6f) {
				centre = true;
			}
			// vertices in the top cap plane: the cap outline, its interior rings and the fan centre
			if (p[1] > -1e-5f) {
				float a = Math.abs(-p[0] * 16), b = Math.abs(p[2] * 16);
				if (a > maxCap) {
					maxCap = a;
				}
				if (b > maxCap) {
					maxCap = b;
				}
			}
		}
		if (maxY > 1e-6f) {
			fail("f: geometry above the top plane (max y " + maxY + ")");
		}
		if (!centre) {
			fail("f: no vertex at the top centre of the head");
		}
		// the shrunk outline reaches at most hwp - roundTop = 2 px from the centre, so the cap is ~4 px across, well
		// under the full 8x8
		if (maxCap > 2.001f) {
			fail("f: top cap reaches " + maxCap + " px from the centre, not the shrunk 2 px");
		}
		if (maxY <= 1e-6f && centre && maxCap <= 2.001f) {
			ok("f: head domes: nothing above y=0, a vertex at the top centre, top cap "
					+ String.format("%.2f", 2 * maxCap) + " px across, under 8x8");
		}
	}

	// ---------------------------------------------------------------- g: junk in, nothing worse than nothing

	static int gCases = 0, gEmitted = 0;

	/** One junk input: must not throw and must not emit a non-finite float; emitting nothing is fine too. */
	static void junk(String name, float[] sec, float w, float d, float tw, float inflate, float corner, float rt,
			float rb) {
		gCases++;
		try {
			Coll col = new Coll();
			RoundMesh.box(sec, w, d, tw, 0, 0, inflate, corner, rt, rb, true, true, col);
			for (float[] p : col.vs) {
				for (float f : p) {
					if (Float.isNaN(f) || Float.isInfinite(f)) {
						fail("g " + name + ": emitted a non-finite value");
						return;
					}
				}
			}
			gEmitted += col.vs.size();
		} catch (RuntimeException ex) {
			fail("g " + name + ": threw " + ex);
		}
	}

	static void checkG_junk() {
		int before = failures;
		float[] s;
		s = straight(0, 0, 8);
		s[5] = Float.NaN; // NaN in a section slot
		junk("NaN in a section", s, 4, 4, 4, 0, 1, 1, 1);
		s = straight(0, 0, 8);
		s[6] = 0;
		s[7] = 0;
		s[8] = 0; // zero up axis
		junk("zero up axis", s, 4, 4, 4, 0, 1, 1, 1);
		s = straight(0, 0, 8);
		s[3] = 0;
		s[4] = 0;
		s[5] = 0; // zero right axis: handedness undefined
		junk("zero right axis", s, 4, 4, 4, 0, 1, 1, 1);
		junk("negative width", straight(0, 0, 8), -4, 4, 4, 0, 1, 1, 1);
		junk("NaN width", straight(0, 0, 8), Float.NaN, 4, 4, 0, 1, 1, 1);
		junk("null sections", null, 4, 4, 4, 0, 1, 1, 1);
		junk("one section", new float[13], 4, 4, 4, 0, 1, 1, 1);
		junk("length not a whole number of sections", new float[30], 4, 4, 4, 0, 1, 1, 1);
		junk("two identical sections", straight(0, 4, 4), 4, 4, 4, 0, 1, 1, 1);
		junk("negative inflate", straight(0, 0, 8), 4, 4, 4, -1, 1, 1, 1);
		junk("NaN roundTop", straight(0, 0, 8), 4, 4, 4, 0, 1, Float.NaN, 1);
		// front parallel to up in a middle section: the orthonormaliser's fallback must kick in and stay finite. The
		// section sits at row 4, outside the domes' regions (rows 0-1 and 9-10), so its ring really is built.
		s = straight(0, 0, 2, 4, 6, 8, 10);
		int o = 2 * 13;
		s[o + 9] = s[o + 6];
		s[o + 10] = s[o + 7];
		s[o + 11] = s[o + 8];
		junk("front parallel to up", s, 4, 4, 4, 0, 1, 1, 1);
		// sizes that clamp: a huge dome radius and a negative corner radius
		junk("huge roundTop", straight(0, 0, 8), 4, 4, 4, 0, 1, 100, 100);
		junk("negative corner", straight(0, 0, 8), 4, 4, 4, 0, -2, 1, 1);
		if (failures == before) {
			ok("g: all " + gCases + " junk inputs handled: no exception, no NaN emitted (" + gEmitted
					+ " vertices from the recoverable ones)");
		}
	}
}