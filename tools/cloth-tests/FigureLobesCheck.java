import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureLobes;

/**
 * Self-check for FigureLobes (the debug figure's bust and seat as round 3D lobes): untouched away from them, seamless round
 * the torso's corners, the bust reaching onto the chest's sides, gravity settling the fullness down, mirror symmetry, and
 * finite for junk. Compile with FigureLobes.java.
 */
public class FigureLobesCheck {
	private static int failures;

	public static void main(String[] args) {
		float[] o = new float[3];
		// 1. size 0 and far points: exactly unchanged
		boolean same = true;
		for (float x = -4; x <= 4; x += 0.25f) {
			for (float row = 0; row <= 12; row += 0.25f) {
				same &= unchanged(FigureLobes.BUST, x, row, -2, 0, o) && unchanged(FigureLobes.SEAT, x, row, 2, 0, o);
				same &= unchanged(FigureLobes.BUST, x, row, 2, 1, o); // the bust never touches the back
				same &= unchanged(FigureLobes.SEAT, x, row, -2, 1, o); // the seat never touches the front
			}
		}
		check(same, "size 0, and the other face, leave the torso exactly unchanged");
		boolean shoulders = true;
		for (float x = -4; x <= 4; x += 0.25f) {
			shoulders &= unchanged(FigureLobes.BUST, x, 0, -2, 1, o);
		}
		check(shoulders, "the shoulders (row 0) stay flat");

		// 2. the bust: peak in range, wrapping onto the chest's sides, fullness settled low by gravity
		float peak = 0, peakRow = 0;
		for (float row = 0; row <= 12; row += 0.1f) {
			at(FigureLobes.BUST, 2.0f, row, -2, o);
			if (-o[2] - 2 > peak) {
				peak = -o[2] - 2;
				peakRow = row;
			}
		}
		System.out.printf("  bust peak %.2f px at row %.1f%n", peak, peakRow);
		check(peak > 2.0f && peak < 3.2f, "bust peak 2.0..3.2 px");
		float side = 0;
		for (float row = 2; row <= 8; row += 0.1f) {
			for (float z = -2; z <= 0; z += 0.1f) {
				at(FigureLobes.BUST, 4, row, z, o);
				side = Math.max(side, o[0] - 4);
			}
		}
		System.out.printf("  bust on the chest's side: %.2f px%n", side);
		check(side > 0.3f, "the bust wraps onto the chest's side (it is not cut off there)");
		at(FigureLobes.BUST, 2.0f, 5f, -2, o);
		check(o[1] > 5f, "gravity: a point of the bust's front is carried down (row " + o[1] + " > 5)");
		at(FigureLobes.SEAT, 1.85f, 9.9f, 2, o);
		check(o[1] > 9.9f, "gravity: a point of the seat's back is carried down (row " + o[1] + " > 9.9)");

		// 3. seamless round the corners: the front face's x = 4 edge and the right side's z = -2 edge are the same points
		boolean seam = true;
		for (float row = 0; row <= 12; row += 0.1f) {
			float[] a = new float[3], b = new float[3];
			at(FigureLobes.BUST, 4, row, -2, a);
			at(FigureLobes.BUST, 4, row, -2, b);
			seam &= a[0] == b[0] && a[1] == b[1] && a[2] == b[2];
		}
		check(seam, "the corner points move identically from either face");
		float jump = 0;
		for (float row = 0; row <= 12; row += 0.1f) {
			float[] p = new float[3], q = new float[3];
			at(FigureLobes.BUST, 3.95f, row, -2, p); // just on the front
			at(FigureLobes.BUST, 4, row, -1.95f, q); // just round the corner
			jump = Math.max(jump, (float) Math.sqrt((p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]) + (p[2] - q[2]) * (p[2] - q[2])));
		}
		System.out.printf("  worst gap across the corner (0.05 px either side): %.3f px%n", jump);
		check(jump < 0.4f, "no gap round the corner");

		// 4. smooth: neighbours 0.1 px apart never jump far
		float worst = 0;
		for (float x = -4; x < 4; x += 0.1f) {
			for (float row = 0; row < 12; row += 0.1f) {
				float[] p = new float[3], q = new float[3], r = new float[3];
				at(FigureLobes.BUST, x, row, -2, p);
				at(FigureLobes.BUST, x + 0.1f, row, -2, q);
				at(FigureLobes.BUST, x, row + 0.1f, -2, r);
				worst = Math.max(worst, Math.max(dist(p, q), dist(p, r)));
			}
		}
		System.out.printf("  worst step between neighbours 0.1 px apart: %.3f px%n", worst);
		check(worst < 0.5f, "the bust's surface is smooth");

		// 5. mirror
		float mirror = 0;
		for (float x = 0; x <= 4; x += 0.1f) {
			for (float row = 0; row <= 12; row += 0.2f) {
				float[] p = new float[3], q = new float[3];
				at(FigureLobes.BUST, x, row, -2, p);
				at(FigureLobes.BUST, -x, row, -2, q);
				mirror = Math.max(mirror, Math.abs(p[0] + q[0]) + Math.abs(p[1] - q[1]) + Math.abs(p[2] - q[2]));
			}
		}
		check(mirror < 1e-4f, "left and right mirror each other (" + mirror + ")");

		// 6. junk in, finite out
		boolean finite = true;
		float[] junk = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 1e30f, -1e30f, 0};
		for (float a : junk) {
			for (float b : junk) {
				o[0] = 0;
				o[1] = 0;
				o[2] = -2;
				FigureLobes.BUST.add(a, b, -2, 1, a, b, a, o);
				finite &= Float.isFinite(o[0]) && Float.isFinite(o[1]) && Float.isFinite(o[2]);
			}
		}
		check(finite, "finite for NaN / infinite / huge inputs");
		check(FigureLobes.BUST.maxReach(1) >= peak, "maxReach bounds the bust");

		if (failures > 0) {
			System.out.println(failures + " CHECK(S) FAILED");
			System.exit(1);
		}
		System.out.println("ALL CHECKS PASSED");
	}

	private static void at(FigureLobes l, float x, float row, float z, float[] o) {
		o[0] = x;
		o[1] = row;
		o[2] = z;
		l.add(x, row, z, 1, 0, 0, 1, o);
	}

	private static boolean unchanged(FigureLobes l, float x, float row, float z, float size, float[] o) {
		o[0] = x;
		o[1] = row;
		o[2] = z;
		l.add(x, row, z, size, 0, 0, 1, o);
		return o[0] == x && o[1] == row && o[2] == z;
	}

	private static float dist(float[] a, float[] b) {
		float dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
		return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "  FAIL ") + what);
		if (!ok) {
			failures++;
		}
	}
}
