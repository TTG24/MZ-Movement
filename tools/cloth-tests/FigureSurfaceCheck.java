import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;

/**
 * Self-check for FigureSurface (the female figure as heights on the torso's surface, what the torso mesh is built from).
 * Compile with FigureSurface.java.
 */
public class FigureSurfaceCheck {
	private static int failures;

	public static void main(String[] args) {
		// size 0: nothing anywhere
		boolean zero = true;
		for (float s = -12; s <= 12; s += 0.25f) {
			for (float row = 0; row <= 12; row += 0.25f) {
				zero &= FigureSurface.bust(s, row, 0, 0, 0, 1) == 0 && FigureSurface.seat(s, row, 0, 0, 0, 1) == 0;
			}
		}
		check(zero, "size 0 gives exactly no figure");

		// peaks: where and how tall
		float bp = 0, bs = 0, br = 0, sp = 0, ss = 0, sr = 0;
		for (float s = -6; s <= 6; s += 0.05f) {
			for (float row = 0; row <= 12; row += 0.05f) {
				float b = FigureSurface.bust(s, row, 1, 0, 0, 1), c = FigureSurface.seat(s, row, 1, 0, 0, 1);
				if (b > bp) {
					bp = b;
					bs = s;
					br = row;
				}
				if (c > sp) {
					sp = c;
					ss = s;
					sr = row;
				}
			}
		}
		System.out.printf("  front peak %.2f px at s %.2f row %.2f; back peak %.2f px at s %.2f row %.2f%n", bp, bs, br, sp, ss, sr);
		check(bp > 2.0f && bp < 3.0f && Math.abs(Math.abs(bs) - 1.95f) < 0.3f && br > 4 && br < 5.5f, "front peak 2..3 px near s +-1.95, row 4..5.5");
		check(sp > 1.8f && sp < 2.8f && Math.abs(Math.abs(ss) - 1.9f) < 0.3f && sr > 9 && sr < 10.5f, "back peak 1.8..2.8 px near s +-1.9, row 9..10.5");

		// the front wraps past the face's edge onto the sides (it is not cut off there), the back is 0 at the legs' row
		check(FigureSurface.bust(4.25f, 5, 1, 0, 0, 1) > 0.1f, "the front's lobes reach past the face's edge onto the side");
		boolean bottom = true;
		for (float s = -6; s <= 6; s += 0.1f) {
			bottom &= FigureSurface.seat(s, 12, 1, 0, 0, 1) == 0;
		}
		check(bottom, "the back is exactly 0 at row 12 (where the legs join)");
		check(FigureSurface.bust(0, 0, 1, 0, 0, 1) == 0, "the shoulders' row is flat");

		// gravity: fuller below the peak than above at equal distance... no: a long gentle slope above, a short round one below
		check(FigureSurface.bust(1.95f, br - 2, 1, 0, 0, 1) > FigureSurface.bust(1.95f, br + 2, 1, 0, 0, 1),
			"the front's slope above the peak is longer than below it (gravity)");

		// smooth: no jump between neighbours 0.1 px apart
		float worst = 0;
		for (float s = -6; s < 6; s += 0.1f) {
			for (float row = 0; row < 12; row += 0.1f) {
				float b = FigureSurface.bust(s, row, 1, 0, 0, 1), c = FigureSurface.seat(s, row, 1, 0, 0, 1);
				worst = Math.max(worst, Math.abs(FigureSurface.bust(s + 0.1f, row, 1, 0, 0, 1) - b));
				worst = Math.max(worst, Math.abs(FigureSurface.bust(s, row + 0.1f, 1, 0, 0, 1) - b));
				worst = Math.max(worst, Math.abs(FigureSurface.seat(s + 0.1f, row, 1, 0, 0, 1) - c));
				worst = Math.max(worst, Math.abs(FigureSurface.seat(s, row + 0.1f, 1, 0, 0, 1) - c));
			}
		}
		System.out.printf("  worst step between neighbours 0.1 px apart: %.3f px%n", worst);
		check(worst < 0.4f, "smooth (no step over 0.4 px between neighbours 0.1 px apart)");

		// symmetric, offsets, lift
		float mirror = 0;
		for (float s = 0; s <= 6; s += 0.1f) {
			for (float row = 0; row <= 12; row += 0.2f) {
				mirror = Math.max(mirror, Math.abs(FigureSurface.bust(s, row, 1, 0, 0, 1) - FigureSurface.bust(-s, row, 1, 0, 0, 1)));
				mirror = Math.max(mirror, Math.abs(FigureSurface.seat(s, row, 1, 0, 0, 1) - FigureSurface.seat(-s, row, 1, 0, 0, 1)));
			}
		}
		check(mirror < 1e-5f, "left and right mirror each other (" + mirror + ")");
		check(Math.abs(FigureSurface.bust(bs + 0.7f, br - 0.4f, 1, 0.7f, -0.4f, 1) - bp) < 0.02f, "offsets move the peak by the given pixels");
		float lo = FigureSurface.bust(bs, br, 1, 0, 0, 0.7f), hi = FigureSurface.bust(bs, br, 1, 0, 0, 1.3f);
		check(lo < bp && bp < hi && hi <= FigureSurface.maxHeight() + 1e-4f, "lift scales the height (0.7 < 1 < 1.3), within maxHeight");

		// junk in, finite out
		boolean finite = true;
		float[] junk = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 1e30f, -1e30f, 0};
		for (float a : junk) {
			for (float b : junk) {
				finite &= Float.isFinite(FigureSurface.bust(a, b, 1, a, b, a)) && Float.isFinite(FigureSurface.seat(a, b, a, b, a, b));
			}
		}
		check(finite, "finite for NaN / infinite / huge inputs");

		if (failures > 0) {
			System.out.println(failures + " CHECK(S) FAILED");
			System.exit(1);
		}
		System.out.println("ALL CHECKS PASSED");
	}

	private static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "  FAIL ") + what);
		if (!ok) {
			failures++;
		}
	}
}
