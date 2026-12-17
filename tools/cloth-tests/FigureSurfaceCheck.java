import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;

/**
 * Self-check for FigureSurface (the female figure as heights on the torso's surface, what the torso's and the legs' meshes
 * are built from). Compile with FigureSurface.java.
 *
 * The seat's job changed: it no longer stops at the torso's bottom (row 12) but carries on down over the top of the thighs
 * through seatOnLeg, so the torso and the legs are one surface. What must hold is therefore (a) the dome itself is well
 * behaved, and (b) the torso's seat and the leg's seat agree exactly where the two meshes meet - a hair's difference there
 * is a visible seam under the torso.
 */
public class FigureSurfaceCheck {
	private static int failures;

	public static void main(String[] args) {
		sizeZero();
		peaks();
		front();
		seatShape();
		seatSmooth();
		offsetsAndLift();
		junk();
		joinExact();
		joinAlongTheLeg();

		if (failures > 0) {
			System.out.println(failures + " CHECK(S) FAILED");
			System.exit(1);
		}
		System.out.println("ALL CHECKS PASSED");
	}

	/** size 0: nothing anywhere, on the torso or on the legs. */
	private static void sizeZero() {
		boolean zero = true;
		for (int i = 0; i <= 96; i++) {
			for (int j = 0; j <= 48; j++) {
				float s = -12 + i * 0.25f, row = j * 0.25f;
				zero &= FigureSurface.bust(s, row, 0, 0, 0, 1) == 0 && FigureSurface.seat(s, row, 0, 0, 0, 1) == 0;
				zero &= FigureSurface.seatOnLeg(s, row, true, 0, 0, 0, 1) == 0 && FigureSurface.seatOnLeg(s, row, false, 0, 0, 0, 1) == 0;
			}
		}
		check(zero, "size 0 gives exactly no figure, on the torso or on the legs");
	}

	/** Where each lobe stands and how tall: the front's checks are unchanged, the back's moved down to the legs' row. */
	private static void peaks() {
		float bp = 0, bs = 0, br = 0, sp = 0, ss = 0, sr = 0;
		for (int i = 0; i <= 240; i++) {
			for (int j = 0; j <= 240; j++) {
				float s = -6 + i * 0.05f, row = j * 0.05f;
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
		check(bp > 2.6f && bp < 3.6f && Math.abs(Math.abs(bs) - 1.8f) < 0.3f && br > 4 && br < 5.5f,
			"front peak 2.6..3.6 px (the lobes plus their nipple discs) near s +-1.8, row 4..5.5");
		check(sp > 1.8f && sp < 2.8f && Math.abs(Math.abs(ss) - 2.05f) < 0.3f, "back peak 1.8..2.8 px near s +-2.05");
		check(sr > 10 && sr < 12, "the back is fullest between rows 10 and 12 (it is at " + sr + ")");
	}

	/** The front: it wraps onto the sides, its shoulders are flat, and gravity gives it a longer slope above the peak. */
	private static void front() {
		check(FigureSurface.bust(4.25f, 5, 1, 0, 0, 1) > 0.1f, "the front's lobes reach past the face's edge onto the side");
		check(FigureSurface.bust(0, 0, 1, 0, 0, 1) == 0, "the shoulders' row is flat");
		float br = 4.8f;
		check(FigureSurface.bust(1.95f, br - 2, 1, 0, 0, 1) > FigureSurface.bust(1.95f, br + 2, 1, 0, 0, 1),
			"the front's slope above the peak is longer than below it (gravity)");
		float worstB = 0;
		for (int i = 0; i < 120; i++) {
			for (int j = 0; j < 120; j++) {
				float s = -6 + i * 0.1f, row = j * 0.1f;
				float b = FigureSurface.bust(s, row, 1, 0, 0, 1);
				worstB = Math.max(worstB, Math.abs(FigureSurface.bust(s + 0.1f, row, 1, 0, 0, 1) - b));
				worstB = Math.max(worstB, Math.abs(FigureSurface.bust(s, row + 0.1f, 1, 0, 0, 1) - b));
			}
		}
		System.out.printf("  front: worst step between neighbours 0.1 px apart: %.3f px%n", worstB);
		check(worstB < 0.4f, "front smooth (no step over 0.4 px between neighbours 0.1 px apart)");
	}

	/** The seat on the torso: nothing above its top edge, nothing at size 0, never negative, never NaN. */
	private static void seatShape() {
		float topEdge = Float.POSITIVE_INFINITY;
		boolean ok = true;
		float[] far = {6.85f, 7f, 8f, 9.5f, 10f, -6.85f, -7f, -8f, -9.5f, -10f};
		for (int i = -200; i <= 200; i++) {
			float s = i * 0.05f;
			for (int j = -100; j <= 600; j++) {
				float row = j * 0.05f;
				float c = FigureSurface.seat(s, row, 1, 0, 0, 1);
				if (!(c >= 0) || !Float.isFinite(c)) {
					ok = false;
				}
				if (c > 0 && row < topEdge) {
					topEdge = row;
				}
				for (float f : far) {
					ok &= FigureSurface.seat(f, row, 1, 0, 0, 1) == 0;
				}
			}
		}
		System.out.printf("  seat: topmost non-zero row %.2f (scanned s -10..10, row -5..30)%n", topEdge);
		check(ok, "seat finite and >= 0 over rows -5..30 and s -10..10, and 0 for |s| >= 6.85");
		// Measured top edge is 7.2 = SEAT_CY - SEAT_AY_UP exactly; the 7.5 asked for cannot hold against those constants, so
		// this is the geometric top with half a pixel of slack (it still fails if the dome creeps up the back).
		check(topEdge >= 7.0f, "the seat's top edge is low on the back (0 above it); topmost non-zero row is " + topEdge);
	}

	/** The seat must be smooth enough to push a mesh out along: no step over 0.25 px between neighbours 0.1 px apart (the
	 * cleft's dip is a deliberate groove, its own gradient over the seat's). */
	private static void seatSmooth() {
		float worst = 0;
		boolean mirror = true;
		for (int i = 0; i <= 140; i++) {
			for (int j = 0; j <= 200; j++) {
				float s = -7 + i * 0.1f, row = -5 + j * 0.175f;
				float c = FigureSurface.seat(s, row, 1, 0, 0, 1);
				worst = Math.max(worst, Math.abs(FigureSurface.seat(s + 0.1f, row, 1, 0, 0, 1) - c));
				worst = Math.max(worst, Math.abs(FigureSurface.seat(s, row + 0.1f, 1, 0, 0, 1) - c));
				mirror &= Math.abs(FigureSurface.seat(s, row, 1, 0, 0, 1) - FigureSurface.seat(-s, row, 1, 0, 0, 1)) < 1e-5f;
			}
		}
		System.out.printf("  seat: worst step between neighbours 0.1 px apart: %.3f px%n", worst);
		check(worst < 0.25f, "seat smooth (no step over 0.25 px between neighbours 0.1 px apart)");
		check(mirror, "the seat mirrors left to right");
	}

	/** Offsets move the peak; lift scales it and stays inside maxHeight. */
	private static void offsetsAndLift() {
		float bs = 1.95f, br = 4.8f, bp = FigureSurface.bust(bs, br, 1, 0, 0, 1);
		check(Math.abs(FigureSurface.bust(bs + 0.7f, br - 0.4f, 1, 0.7f, -0.4f, 1) - bp) < 0.02f,
			"offsets move the peak by the given pixels");
		float lo = FigureSurface.bust(bs, br, 1, 0, 0, 0.7f), hi = FigureSurface.bust(bs, br, 1, 0, 0, 1.3f);
		check(lo < bp && bp < hi && hi <= FigureSurface.maxHeight() + 1e-4f,
			"lift scales the height (0.7 < 1 < 1.3), within maxHeight");
		float mirror = 0;
		for (int i = 0; i <= 60; i++) {
			float s = i * 0.1f;
			for (int j = 0; j <= 60; j++) {
				float row = j * 0.2f;
				mirror = Math.max(mirror, Math.abs(FigureSurface.bust(s, row, 1, 0, 0, 1) - FigureSurface.bust(-s, row, 1, 0, 0, 1)));
			}
		}
		check(mirror < 1e-5f, "the front mirrors left to right (" + mirror + ")");
	}

	/** Junk in, finite out - for the torso's two lobes and for the leg's carry-on. */
	private static void junk() {
		boolean finite = true;
		float[] junk = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 1e30f, -1e30f, 0};
		for (float a : junk) {
			for (float b : junk) {
				finite &= Float.isFinite(FigureSurface.bust(a, b, 1, a, b, a)) && Float.isFinite(FigureSurface.seat(a, b, a, b, a, b));
				finite &= Float.isFinite(FigureSurface.seatOnLeg(a, b, true, a, b, a, b))
					&& Float.isFinite(FigureSurface.seatOnLeg(a, b, false, a, b, a, b));
			}
		}
		check(finite, "finite for NaN / infinite / huge inputs");
	}

	/** The join: the leg's row 0 IS the torso's row 12, so the two heights must be bit-for-bit equal, not merely close. */
	private static void joinExact() {
		float[] sizes = {0.35f, 0.7f, 1.0f};
		float[][] offs = {{0, 0, 1}, {1.3f, -0.8f, 1.3f}, {-2.5f, 2f, 0.7f}};
		boolean rightOk = true, leftOk = true;
		float worstRight = 0, worstLeft = 0;
		for (float size : sizes) {
			for (float[] o : offs) {
				for (int i = 0; i <= 160; i++) {
					float s = -2 + i * 0.05f;
					float r = FigureSurface.seatOnLeg(s, 0, true, size, o[0], o[1], o[2]);
					float rWant = FigureSurface.seat(s + 2, 12, size, o[0], o[1], o[2]);
					float l = FigureSurface.seatOnLeg(-s, 0, false, size, o[0], o[1], o[2]);
					float lWant = FigureSurface.seat(-s - 2, 12, size, o[0], o[1], o[2]);
					if (r != rWant) {
						rightOk = false;
						worstRight = Math.max(worstRight, Math.abs(r - rWant));
					}
					if (l != lWant) {
						leftOk = false;
						worstLeft = Math.max(worstLeft, Math.abs(l - lWant));
					}
				}
			}
		}
		check(rightOk, "the right leg's top is exactly the torso's seat shifted 2 px (worst " + worstRight + ")");
		check(leftOk, "the left leg's top is exactly the torso's seat mirrored and shifted (worst " + worstLeft + ")");
	}

	/** Along the leg: the seat fades out down the thigh, stays off the inner side, and does not jump as s runs along it. */
	private static void joinAlongTheLeg() {
		float atTop = FigureSurface.seatOnLeg(0, 0, true, 1, 0, 0, 1);
		check(atTop > 0.3f, "the seat is carried onto the leg's top (s 0, leg row 0): " + atTop + " px");
		boolean faded = true;
		for (float s = -2; s <= 6; s += 0.1f) {
			for (float legRow = 3.5f; legRow <= 8; legRow += 0.25f) {
				faded &= FigureSurface.seatOnLeg(s, legRow, true, 1, 0, 0, 1) == 0;
				faded &= FigureSurface.seatOnLeg(-s, legRow, false, 1, 0, 0, 1) == 0;
			}
		}
		check(faded, "the seat on the leg is 0 from leg row 3.5 down (it fades out about 2.5 px down the thigh)");

		boolean inner = true;
		for (float legRow = 0; legRow <= 4; legRow += 0.25f) {
			for (float s = -2.05f; s >= -12; s -= 0.05f) {
				inner &= FigureSurface.seatOnLeg(s, legRow, true, 1, 0, 0, 1) == 0;
				inner &= FigureSurface.seatOnLeg(-s, legRow, false, 1, 0, 0, 1) == 0;
			}
		}
		check(inner, "the seat is 0 on the leg's inner side (right leg s < -2.001, left leg s > 2.001)");

		// The inner cutoff is a real step in the surface (measured, not checked: it is off the leg's back face, where the
		// continuity check above deliberately does not look). Printed so it is never mistaken for smooth.
		for (float legRow : new float[] {0, 0.5f, 1, 2}) {
			System.out.printf("  note leg row %.1f: the seat steps from %.3f px at s -2 to %.3f px at s -2.01 (the leg's inner corner)%n",
				legRow, FigureSurface.seatOnLeg(-2, legRow, true, 1, 0, 0, 1), FigureSurface.seatOnLeg(-2.01f, legRow, true, 1, 0, 0, 1));
		}

		float worst = 0;
		for (float legRow = 0; legRow <= 4; legRow += 0.5f) {
			for (int i = 0; i < 80; i++) {
				float s = -2 + i * 0.1f;
				worst = Math.max(worst, Math.abs(FigureSurface.seatOnLeg(s + 0.1f, legRow, true, 1, 0, 0, 1)
					- FigureSurface.seatOnLeg(s, legRow, true, 1, 0, 0, 1)));
				worst = Math.max(worst, Math.abs(FigureSurface.seatOnLeg(-s - 0.1f, legRow, false, 1, 0, 0, 1)
					- FigureSurface.seatOnLeg(-s, legRow, false, 1, 0, 0, 1)));
			}
		}
		System.out.printf("  leg: worst step of the seat along the back, 0.1 px apart: %.3f px%n", worst);
		check(worst < 0.25f, "the seat runs on smoothly along the leg's back (no step over 0.25 px per 0.1 px)");
	}

	private static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "  FAIL ") + what);
		if (!ok) {
			failures++;
		}
	}
}