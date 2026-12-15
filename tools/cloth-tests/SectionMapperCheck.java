import com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper;

/**
 * Self-check for SectionMapper (placing a part's mesh, in part-local pixels, onto the posed body through BodyRig's
 * sections). Compile with SectionMapper.java.
 *
 * <p>The sections are built the way BodyRig.limb builds them (rows 0, 4, 6, 8, 12; the joint's section halfway between
 * the bones' frames) with 6-pixel bones (SEG = 0.375), so the checks run the mapper on exactly the geometry it will see
 * in game: a straight leg, a right-angle bent limb, the human profile's scaled axes, and junk.
 */
public class SectionMapperCheck {
	private static int failures;

	public static void main(String[] args) {
		straightIsAffine();
		bentLimbIsSmooth();
		scaledAxesSameAsUnit();
		outsideRowsExtendStraight();
		junkStaysFinite();
		tubeKeepsItsSize();
		timing();
		System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILURE(S)");
		if (failures > 0) {
			System.exit(1);
		}
	}

	// ---------------------------------------------------------------- test sections

	/** A straight 12-pixel leg: rows 0, 4, 6, 8, 12 down from (0.1, 1.6, -0.05), up +Y, front +Z, right = front x up. */
	private static float[] straightLeg() {
		float[] s = new float[5 * 13];
		int[] rows = {0, 4, 6, 8, 12};
		for (int i = 0; i < 5; i++) {
			int k = i * 13;
			s[k] = 0.1F;
			s[k + 1] = 1.6F - rows[i] / 16F;
			s[k + 2] = -0.05F;
			s[k + 3] = -1; // right = (-1, 0, 0), as front x up gives for up +Y and front +Z
			s[k + 7] = 1; // up = (0, 1, 0)
			s[k + 11] = 1; // front = (0, 0, 1)
			s[k + 12] = rows[i];
		}
		return s;
	}

	/**
	 * A right-angle bent limb (BodyRig.limb's shape): top a, joint b 6 px below, end c 6 px past the joint at a right
	 * angle, sections at rows 0, 4, 6, 8, 12 with the joint's frame the average of the bones' (orthogonalised, as limb()
	 * does). frontHint +Z, so up/front/right follow BodyRig's conventions exactly.
	 */
	private static float[] bentLimb() {
		double[] a = {0, 1.5, 0}, b = {0, 1.125, 0}, c = {0.375, 1.125, 0}, hint = {0, 0, 1};
		double[] u1 = unit(sub(a, b)), u2 = unit(sub(b, c));
		double[] f1 = unit(sub(hint, mul(u1, dot(hint, u1)))), f2 = unit(sub(hint, mul(u2, dot(hint, u2))));
		double[] r1 = cross(f1, u1), r2 = cross(f2, u2);
		double[] um = unit(avg(u1, u2));
		double[] fm = unit(sub(avg(f1, f2), mul(um, dot(avg(f1, f2), um))));
		double[] rm = cross(fm, um);
		double[] c4 = lerp(a, b, 4 / 6.0), c8 = lerp(b, c, 2 / 6.0);
		float[] s = new float[5 * 13];
		put(s, 0, a, r1, u1, f1, 0);
		put(s, 1, c4, r1, u1, f1, 4);
		put(s, 2, b, rm, um, fm, 6);
		put(s, 3, c8, r2, u2, f2, 8);
		put(s, 4, c, r2, u2, f2, 12);
		return s;
	}

	private static void put(float[] s, int i, double[] c, double[] r, double[] u, double[] f, float row) {
		int k = i * 13;
		s[k] = (float) c[0];
		s[k + 1] = (float) c[1];
		s[k + 2] = (float) c[2];
		s[k + 3] = (float) r[0];
		s[k + 4] = (float) r[1];
		s[k + 5] = (float) r[2];
		s[k + 6] = (float) u[0];
		s[k + 7] = (float) u[1];
		s[k + 8] = (float) u[2];
		s[k + 9] = (float) f[0];
		s[k + 10] = (float) f[1];
		s[k + 11] = (float) f[2];
		s[k + 12] = row;
	}

	private static double[] sub(double[] a, double[] b) {
		return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	private static double[] add(double[] a, double[] b) {
		return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
	}

	private static double[] mul(double[] a, double k) {
		return new double[] {a[0] * k, a[1] * k, a[2] * k};
	}

	private static double[] avg(double[] a, double[] b) {
		return new double[] {(a[0] + b[0]) * 0.5, (a[1] + b[1]) * 0.5, (a[2] + b[2]) * 0.5};
	}

	private static double[] lerp(double[] a, double[] b, double t) {
		return add(a, mul(sub(b, a), t));
	}

	private static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	private static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	private static double[] unit(double[] a) {
		double l = Math.sqrt(dot(a, a));
		return l > 1e-12 ? mul(a, 1 / l) : a;
	}

	// ---------------------------------------------------------------- (a) straight sections are the exact affine formula

	private static void straightIsAffine() {
		SectionMapper mapper = new SectionMapper();
		mapper.set(straightLeg(), 5);
		// the exact mapping, worked out by hand in double: centre(row) straight down, world = c + r*x/16 - f*z/16,
		// normal = r*nx - u*ny - f*nz normalised (r = (-1,0,0), u = (0,1,0), f = (0,0,1))
		double[] r = {-1, 0, 0}, u = {0, 1, 0}, f = {0, 0, 1};
		double worst = 0;
		float[] out = new float[6];
		float[][] normals = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}, {0.6F, 0.8F, 0}, {0, -0.7071068F, 0.7071068F}};
		for (float row = 0; row <= 12; row += 0.25F) {
			for (float x = -4; x <= 4; x += 0.5F) {
				for (float z = -2; z <= 2; z += 0.5F) {
					for (float[] n : normals) {
						double[] c = {0.1, 1.6 - row / 16.0, -0.05};
						double[] w = add(add(c, mul(r, x / 16.0)), mul(f, -z / 16.0));
						double[] nw = sub(sub(mul(r, n[0]), mul(u, n[1])), mul(f, n[2]));
						nw = mul(nw, 1 / Math.sqrt(dot(nw, nw)));
						mapper.map(x, row, z, n[0], n[1], n[2], out);
						for (int i = 0; i < 3; i++) {
							worst = Math.max(worst, Math.abs(out[i] - w[i]));
							worst = Math.max(worst, Math.abs(out[3 + i] - nw[i]));
						}
					}
				}
			}
		}
		check(worst < 1.0E-6, String.format("straight leg maps to the exact affine formula (worst error %.2e)", worst));
	}

	// ---------------------------------------------------------------- (b) a right-angle bend is smooth

	private static void bentLimbIsSmooth() {
		SectionMapper mapper = new SectionMapper();
		mapper.set(bentLimb(), 5);
		float[] a = new float[6], b = new float[6];
		float[][] corners = {{2, 2}, {2, -2}, {-2, 2}, {-2, -2}, {0, 0}};
		float[][] normals = {{1, 0, 0}, {0, 1, 0}, {0, 0, -1}, {0.6F, 0.8F, 0}, {0, -1, 0}};
		double worstStep = 0, worstAngle = 0;
		for (double row = 0; row + 0.05 <= 12.0 + 1e-9; row += 0.05) {
			for (float[] cz : corners) {
				mapper.map(cz[0], (float) row, cz[1], 0, 0, -1, a);
				mapper.map(cz[0], (float) (row + 0.05), cz[1], 0, 0, -1, b);
				double dx = (a[0] - b[0]) * 16, dy = (a[1] - b[1]) * 16, dz = (a[2] - b[2]) * 16;
				worstStep = Math.max(worstStep, Math.sqrt(dx * dx + dy * dy + dz * dz));
			}
			for (float[] n : normals) {
				mapper.map(0, (float) row, 0, n[0], n[1], n[2], a);
				mapper.map(0, (float) (row + 0.05), 0, n[0], n[1], n[2], b);
				double d = a[3] * b[3] + a[4] * b[4] + a[5] * b[5];
				worstAngle = Math.max(worstAngle, Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, d)))));
			}
		}
		check(worstStep <= 0.1, String.format("bent limb: no position jump over 0.1 px per 0.05 px of row (worst %.3f px)", worstStep));
		check(worstAngle < 10, String.format("bent limb: the frame turns smoothly (worst normal turn %.2f deg per 0.05 px of row)", worstAngle));

		// and the bend is really there: the right direction turns 90 degrees from the top to the bottom section
		mapper.map(0, 0, 0, 1, 0, 0, a);
		mapper.map(0, 12, 0, 1, 0, 0, b);
		double turn = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, a[3] * b[3] + a[4] * b[4] + a[5] * b[5]))));
		check(Math.abs(turn - 90) < 5, String.format("bent limb: the frame turns 90 degrees across the bend (got %.1f)", turn));
	}

	// ---------------------------------------------------------------- (c) scaled axes give the same result

	private static void scaledAxesSameAsUnit() {
		float[] bent = bentLimb();
		for (int i = 0; i < 5; i++) { // the human profile's scales: right * 0.8, front * 1.2
			int k = i * 13;
			bent[k + 3] *= 0.8F;
			bent[k + 4] *= 0.8F;
			bent[k + 5] *= 0.8F;
			bent[k + 9] *= 1.2F;
			bent[k + 10] *= 1.2F;
			bent[k + 11] *= 1.2F;
		}
		SectionMapper scaled = new SectionMapper(), plain = new SectionMapper();
		scaled.set(bent, 5);
		plain.set(bentLimb(), 5);
		float[] a = new float[6], b = new float[6];
		double worst = 0;
		for (float row = -1; row <= 13; row += 0.1F) {
			for (float x = -4; x <= 4; x += 1F) {
				for (float z = -2; z <= 2; z += 1F) {
					scaled.map(x, row, z, 0.6F, 0.8F, 0, a);
					plain.map(x, row, z, 0.6F, 0.8F, 0, b);
					for (int i = 0; i < 6; i++) {
						worst = Math.max(worst, Math.abs(a[i] - b[i]));
					}
				}
			}
		}
		check(worst < 1.0E-5, String.format("scaled right/front axes map the same as unit ones (worst diff %.2e)", worst));
	}

	// ---------------------------------------------------------------- (d) rows outside the sections extend straight

	private static void outsideRowsExtendStraight() {
		SectionMapper mapper = new SectionMapper();
		mapper.set(straightLeg(), 5);
		float[] out = new float[6];
		// above the top: straight up along +up (0, 1, 0); below the last: straight down along -up
		mapper.map(1, -1.5F, 2, 0, 0, -1, out);
		double[] want = {0.1 - 1 / 16.0, 1.6 + 1.5 / 16.0, -0.05 - 2 / 16.0}; // r = (-1,0,0): x goes along -X
		check(dist(out, want) < 1.0E-6, "row above the sections continues straight up along the top section's up");
		mapper.map(1, 13.5F, 2, 0, 0, -1, out);
		want = new double[] {0.1 - 1 / 16.0, 1.6 - 13.5 / 16.0, -0.05 - 2 / 16.0};
		check(dist(out, want) < 1.0E-6, "row below the sections continues straight down along -up");
		// the frame does not turn outside: the normal is the same at row -3 as at row 0
		float[] a = new float[6], b = new float[6];
		mapper.map(0, -3, 0, 1, 0, 0, a);
		mapper.map(0, 0, 0, 1, 0, 0, b);
		check(Math.abs(a[3] - b[3]) < 1.0E-6 && Math.abs(a[4] - b[4]) < 1.0E-6 && Math.abs(a[5] - b[5]) < 1.0E-6,
			"the frame is unchanged outside the sections' rows");
	}

	// ---------------------------------------------------------------- (e) junk gives finite output

	private static void junkStaysFinite() {
		float[] s = new float[7 * 13];
		// a good section, then junk of every kind: NaN centre, zero up, zero front, NaN row, an all-NaN axis section,
		// and two sections at the same row with different frames
		put(s, 0, new double[] {0, 1, 0}, new double[] {-1, 0, 0}, new double[] {0, 1, 0}, new double[] {0, 0, 1}, 0);
		put(s, 1, new double[] {0, 0.75, 0}, new double[] {-1, 0, 0}, new double[] {0, 1, 0}, new double[] {0, 0, 1}, 3);
		s[1 * 13] = Float.NaN;
		put(s, 2, new double[] {0, 0.5, 0}, new double[] {-1, 0, 0}, new double[] {0, 0, 0}, new double[] {0, 0, 0}, 6);
		put(s, 3, new double[] {0, 0.25, 0}, new double[] {-1, 0, 0}, new double[] {0, 1, 0}, new double[] {0, 0, 1}, Float.NaN);
		put(s, 4, new double[] {Float.NaN, Float.NaN, Float.NaN}, new double[] {Float.NaN, 0, 0}, new double[] {0, Float.NaN, 0},
			new double[] {Float.NaN, Float.NaN, 1}, 9);
		put(s, 5, new double[] {0, 0.1, 0}, new double[] {-1, 0, 0}, new double[] {0, 1, 0}, new double[] {0, 0, 1}, 12);
		put(s, 6, new double[] {0.2, 0.1, 0.1}, new double[] {0, 0, -1}, new double[] {0, 1, 0}, new double[] {1, 0, 0}, 12);
		SectionMapper mapper = new SectionMapper();
		mapper.set(s, 7);
		float[] out = new float[6];
		boolean finite = true, bounded = true;
		for (float row = -2; row <= 14; row += 0.25F) {
			for (float x = -4; x <= 4; x += 0.5F) {
				for (float z = -2; z <= 2; z += 0.5F) {
					mapper.map(x, row, z, 1, 0, 0, out);
					for (int i = 0; i < 6; i++) {
						finite &= Float.isFinite(out[i]);
					}
					bounded &= Math.abs(out[0]) < 100 && Math.abs(out[1]) < 100 && Math.abs(out[2]) < 100;
				}
			}
		}
		check(finite && bounded, "junk sections (NaN, zero axes, NaN row, duplicate rows) give finite, bounded output");
		// an empty mapper also gives finite output (a default frame at the origin)
		SectionMapper empty = new SectionMapper();
		empty.set(null, 0);
		empty.map(1, 3, -1, 0, 1, 0, out);
		check(Float.isFinite(out[0]) && Float.isFinite(out[1]) && Float.isFinite(out[2]) && Float.isFinite(out[3])
			&& Float.isFinite(out[4]) && Float.isFinite(out[5]), "an empty mapper maps to finite output");
	}

	// ---------------------------------------------------------------- (f) a mapped tube keeps its cross-section

	private static void tubeKeepsItsSize() {
		SectionMapper mapper = new SectionMapper();
		mapper.set(straightLeg(), 5);
		float[] front = new float[6], back = new float[6], left = new float[6], right = new float[6];
		double worst = 0;
		// the ring round a 4x4 cross-section at every 0.25 of row: opposite sides stay 4 px apart (the part is straight,
		// so the cross-section must not stretch or pinch)
		for (float row = 0; row <= 12; row += 0.25F) {
			for (float t = -2; t <= 2; t += 0.25F) {
				mapper.map(t, row, -2, 0, 0, -1, front);
				mapper.map(t, row, 2, 0, 0, -1, back);
				worst = Math.max(worst, Math.abs(dist(front, back) * 16 - 4));
				mapper.map(-2, row, t, 0, 0, -1, left);
				mapper.map(2, row, t, 0, 0, -1, right);
				worst = Math.max(worst, Math.abs(dist(left, right) * 16 - 4));
			}
		}
		check(worst < 0.08, String.format("a mapped 4x4 tube keeps its cross-section size (worst error %.3f px of 4 px, 2%% allowed)", worst));
	}

	private static double dist(float[] p, double[] q) {
		double dx = p[0] - q[0], dy = p[1] - q[1], dz = p[2] - q[2];
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private static double dist(float[] p, float[] q) {
		double dx = p[0] - q[0], dy = p[1] - q[1], dz = p[2] - q[2];
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	// ---------------------------------------------------------------- timing

	private static void timing() {
		SectionMapper mapper = new SectionMapper();
		mapper.set(bentLimb(), 5);
		float[] out = new float[6];
		for (int i = 0; i < 1000; i++) { // warm up
			mapper.map(i % 8 - 4, i % 12, i % 4 - 2, 1, 0, 0, out);
		}
		long t0 = System.nanoTime();
		for (int i = 0; i < 10000; i++) {
			mapper.map(i % 8 - 4, i % 12, i % 4 - 2, 1, 0, 0, out);
		}
		long ns = System.nanoTime() - t0;
		System.out.printf("timing: 10,000 map() calls on a bent limb in %,d ns (%.0f ns each)%n", ns, ns / 10000.0);
	}

	private static void check(boolean ok, String what) {
		System.out.println((ok ? "PASS  " : "FAIL  ") + what);
		if (!ok) {
			failures++;
		}
	}
}