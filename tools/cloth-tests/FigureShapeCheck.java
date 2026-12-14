import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureShape;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureShape.Face;

/**
 * Self-check for FigureShape: plain assertions that throw, one "OK name" line per passing check. Run it with
 *   mkdir -p /tmp/cc-figure && javac -d /tmp/cc-figure <physics>/FigureShape.java tools/cloth-tests/FigureShapeCheck.java
 *   java -cp /tmp/cc-figure FigureShapeCheck
 */
public class FigureShapeCheck {
	private static int passed = 0;

	public static void main(String[] args) {
		zeroSizesGiveExactlyZero();
		bustIsFrontOnlySeatIsBackOnly();
		peaksAtLobeCentres();
		faceEdgesAreExactlyFlat();
		profileIsSmooth();
		lobesAreMirrorImages();
		offsetsMoveThePeak();
		liftScalesAndClamps();
		nothingIsNaN();
		maxBumpBoundsEverything();
		System.out.println("ALL " + passed + " CHECKS PASSED");
	}

	// 1: bust = hips = 0 gives exactly 0 everywhere on both faces, whatever the offsets and lifts say.
	private static void zeroSizesGiveExactlyZero() {
		float[] lifts = {0f, 1f, 2.5f, Float.NaN};
		float[] shifts = {0f, 1.2f, -3f, Float.MAX_VALUE};
		for (float lift : lifts) {
			for (float sx : shifts) {
				for (float face = 0; face < 2; face++) {
					Face f = face == 0 ? Face.FRONT : Face.BACK;
					for (float x = -4.5f; x <= 4.5f; x += 0.1f) {
						for (float row = -0.5f; row <= 12.5f; row += 0.1f) {
							float v = FigureShape.bump(f, x, row, 0f, 0f, sx, sx, lift, sx, sx, lift);
							assertTrue(v == 0f, "flat figure must be exactly 0, got " + v + " at " + x + "," + row);
						}
					}
				}
			}
		}
		ok("zero sizes give exactly 0 everywhere on both faces");
	}

	// 2: the bust only shows on FRONT and the seat only on BACK, across whole grids.
	private static void bustIsFrontOnlySeatIsBackOnly() {
		for (float x = -4f; x <= 4f; x += 0.1f) {
			for (float row = 0f; row <= 12f; row += 0.1f) {
				assertTrue(FigureShape.bump(Face.FRONT, x, row, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f,
					"hips must not show on the front at " + x + "," + row);
				assertTrue(FigureShape.bump(Face.BACK, x, row, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f,
					"bust must not show on the back at " + x + "," + row);
			}
		}
		// and each does show on its own face
		assertTrue(FigureShape.bump(Face.FRONT, 2f, 4.5f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f) > 1f, "bust missing on front");
		assertTrue(FigureShape.bump(Face.BACK, 2f, 10f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) > 0.7f, "seat missing on back");
		ok("bust only on FRONT, seat only on BACK");
	}

	// 3: at full size the peaks sit at the lobe centres with the specced heights, and are the grid maximum.
	private static void peaksAtLobeCentres() {
		float bustPeak = FigureShape.bump(Face.FRONT, 2f, 4.5f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f);
		assertTrue(Math.abs(bustPeak - 1.75f) <= 0.05f * 1.75f, "bust peak " + bustPeak + " not within 5% of 1.75");
		float leftPeak = FigureShape.bump(Face.FRONT, -2f, 4.5f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f);
		assertTrue(Math.abs(leftPeak - 1.75f) <= 0.05f * 1.75f, "left bust peak " + leftPeak);
		float seatPeak = FigureShape.bump(Face.BACK, 2f, 10f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f);
		assertTrue(Math.abs(seatPeak - 1.25f) <= 0.05f * 1.25f, "seat peak " + seatPeak + " not within 5% of 1.25");

		// the centres are the maximum: no 0.05 px grid point beats them on either face
		float worstFront = 0f, worstBack = 0f;
		for (float x = -4f; x <= 4f; x += 0.05f) {
			for (float row = 0f; row <= 12f; row += 0.05f) {
				worstFront = Math.max(worstFront, FigureShape.bump(Face.FRONT, x, row, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f));
				worstBack = Math.max(worstBack, FigureShape.bump(Face.BACK, x, row, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f));
			}
		}
		assertTrue(worstFront <= bustPeak + 1e-5f, "a front grid point (" + worstFront + ") beats the bust peak ("
			+ bustPeak + ")");
		assertTrue(worstBack <= seatPeak + 1e-5f, "a back grid point (" + worstBack + ") beats the seat peak ("
			+ seatPeak + ")");
		ok("peaks at the lobe centres, heights within 5%, grid maximum");
	}

	// 4: x = +-4, row 0 and row 12 (and anything off the face) are exactly 0, even mid-physics.
	private static void faceEdgesAreExactlyFlat() {
		for (float x = -4f; x <= 4f; x += 0.05f) {
			assertTrue(FigureShape.bump(Face.FRONT, x, 0f, 1f, 1f, 0.3f, 0.2f, 1.3f, 0.3f, 0.2f, 1.3f) == 0f,
				"top edge not flat at x=" + x);
			assertTrue(FigureShape.bump(Face.BACK, x, 12f, 1f, 1f, -0.4f, -0.3f, 0.7f, -0.4f, -0.3f, 0.7f) == 0f,
				"bottom edge not flat at x=" + x);
		}
		for (float row = 0f; row <= 12f; row += 0.05f) {
			assertTrue(FigureShape.bump(Face.FRONT, 4f, row, 1f, 1f, 6f, 0f, 1.3f, 6f, 0f, 1.3f) == 0f,
				"right edge not flat at row=" + row);
			assertTrue(FigureShape.bump(Face.BACK, -4f, row, 1f, 1f, -6f, 0f, 1.3f, -6f, 0f, 1.3f) == 0f,
				"left edge not flat at row=" + row);
		}
		// off the face entirely: exactly 0
		float[] offs = {-0.5f, 12.5f};
		for (float r : offs) {
			assertTrue(FigureShape.bump(Face.FRONT, 0f, r, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f, "off-face row " + r);
		}
		assertTrue(FigureShape.bump(Face.FRONT, 4.5f, 6f, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f, "off-face x");
		assertTrue(FigureShape.bump(Face.BACK, -4.5f, 6f, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f, "off-face x");
		ok("face edges (x=+-4, row 0, row 12) and off-face points are exactly 0");
	}

	// 5: the surface is smooth: on a 0.1 px grid, neighbours never differ by more than 0.2 px.
	private static void profileIsSmooth() {
		worstJump(Face.FRONT, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, "at rest");
		worstJump(Face.BACK, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, "at rest");
		// offsets shift the lobes but do not change the slope; lift 1 keeps the test at the rest profile
		worstJump(Face.FRONT, 0.6f, 0.4f, 0.35f, -0.2f, 1f, 0.3f, -0.25f, 1f, "with offsets");
		worstJump(Face.BACK, 0.3f, 0.7f, -0.2f, 0.3f, 1f, 0.25f, -0.4f, 1f, "with offsets");
		ok("no jump > 0.2 px between samples 0.1 px apart (worst " + round(worst) + " px)");
	}

	private static float worst;

	private static void worstJump(Face face, float bust, float hips, float bdx, float bdy, float blift, float sdx,
			float sdy, float slift, String label) {
		worst = 0f;
		for (float x = -4f; x < 4f; x += 0.1f) {
			for (float row = 0f; row < 12f; row += 0.1f) {
				float a = FigureShape.bump(face, x, row, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				float bx = FigureShape.bump(face, x + 0.1f, row, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				float br = FigureShape.bump(face, x, row + 0.1f, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				worst = Math.max(worst, Math.abs(bx - a));
				worst = Math.max(worst, Math.abs(br - a));
			}
		}
		assertTrue(worst <= 0.2f, "jump of " + worst + " px on " + face + " " + label);
	}

	// 6: with zero offsets the left and right lobes are exact mirror images.
	private static void lobesAreMirrorImages() {
		for (float x = -4f; x <= 4f; x += 0.05f) {
			for (float row = 0f; row <= 12f; row += 0.05f) {
				assertTrue(FigureShape.bump(Face.FRONT, x, row, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)
					== FigureShape.bump(Face.FRONT, -x, row, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f), "front not mirrored at " + x);
				assertTrue(FigureShape.bump(Face.BACK, x, row, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)
					== FigureShape.bump(Face.BACK, -x, row, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f), "back not mirrored at " + x);
			}
		}
		ok("left and right lobes are mirror images (bit-exact) when offsets are 0");
	}

	// 7: physics offsets move the lobes' peaks by exactly the given pixels.
	private static void offsetsMoveThePeak() {
		// bust: shift the right lobe to (2.7, 4.1); the peak must sit there at full height, and drop at the old centre
		float dx = 0.7f, dy = -0.4f;
		float moved = FigureShape.bump(Face.FRONT, 2f + dx, 4.5f + dy, 1f, 0f, dx, dy, 1f, 0f, 0f, 1f);
		float old = FigureShape.bump(Face.FRONT, 2f, 4.5f, 1f, 0f, dx, dy, 1f, 0f, 0f, 1f);
		assertTrue(Math.abs(moved - 1.75f) <= 0.05f * 1.75f, "shifted bust peak " + moved + " not ~1.75");
		assertTrue(old < moved - 0.3f, "old bust centre should be down the slope (wider lobes since 1.8.38), got " + old + " vs " + moved);
		assertTrue(FigureShape.bump(Face.FRONT, 2f + dx + 0.15f, 4.5f + dy, 1f, 0f, dx, dy, 1f, 0f, 0f, 1f) < moved,
			"peak should fall off to the right of the shifted centre");
		assertTrue(FigureShape.bump(Face.FRONT, 2f + dx - 0.15f, 4.5f + dy, 1f, 0f, dx, dy, 1f, 0f, 0f, 1f) < moved,
			"peak should fall off to the left of the shifted centre");

		// seat: shift to (1.3, 10.6)
		float sdx = -0.7f, sdy = 0.6f;
		float smoved = FigureShape.bump(Face.BACK, 2f + sdx, 10f + sdy, 0f, 1f, 0f, 0f, 1f, sdx, sdy, 1f);
		float sold = FigureShape.bump(Face.BACK, 2f, 10f, 0f, 1f, 0f, 0f, 1f, sdx, sdy, 1f);
		assertTrue(Math.abs(smoved - 1.25f) <= 0.05f * 1.25f, "shifted seat peak " + smoved + " not ~1.25");
		assertTrue(sold < smoved - 0.15f, "old seat centre should be down the slope, got " + sold + " vs " + smoved);
		ok("offsets move the peaks by the given pixels");
	}

	// 8: lift scales the height and is clamped to 0.7..1.3.
	private static void liftScalesAndClamps() {
		float at1 = FigureShape.bump(Face.FRONT, 2f, 4.5f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f);
		float at2 = FigureShape.bump(Face.FRONT, 2f, 4.5f, 1f, 0f, 0f, 0f, 2f, 0f, 0f, 1f);
		float at13 = FigureShape.bump(Face.FRONT, 2f, 4.5f, 1f, 0f, 0f, 0f, 1.3f, 0f, 0f, 1f);
		float at0 = FigureShape.bump(Face.FRONT, 2f, 4.5f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f);
		float atNeg = FigureShape.bump(Face.FRONT, 2f, 4.5f, 1f, 0f, 0f, 0f, -5f, 0f, 0f, 1f);
		float at07 = FigureShape.bump(Face.FRONT, 2f, 4.5f, 1f, 0f, 0f, 0f, 0.7f, 0f, 0f, 1f);
		assertTrue(Math.abs(at2 - at13) < 1e-6f, "lift 2 should clamp to 1.3: " + at2 + " vs " + at13);
		assertTrue(Math.abs(at0 - at07) < 1e-6f && Math.abs(atNeg - at07) < 1e-6f,
			"lift 0 and -5 should clamp to 0.7: " + at0 + "," + atNeg + " vs " + at07);
		assertTrue(Math.abs(at13 - 1.3f * at1) < 1e-4f, "lift should scale linearly: " + at13 + " vs " + (1.3f * at1));

		float seat1 = FigureShape.bump(Face.BACK, 2f, 10f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f);
		float seat13 = FigureShape.bump(Face.BACK, 2f, 10f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 9f);
		assertTrue(Math.abs(seat13 - 1.3f * seat1) < 1e-4f, "seat lift should scale linearly: " + seat13 + " vs "
			+ (1.3f * seat1));
		ok("lift scales the height and clamps to 0.7..1.3");
	}

	// 9: every output is finite (and in range) for any input, including NaN, infinities and huge offsets.
	private static void nothingIsNaN() {
		float[] bad = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE,
			-Float.MAX_VALUE, 1e30f, -1e30f, 0f, 1f, -1f, 2f};
		for (float v : bad) {
			for (Face face : Face.values()) {
				for (float x : bad) {
					for (float row : bad) {
						for (float lift : bad) {
							for (float off : bad) {
								float b = FigureShape.bump(face, x, row, v, v, off, off, lift, off, off, lift);
								finite(b, "bump");
								assertTrue(b >= 0f, "bump negative: " + b);
								float sx = FigureShape.slopeX(face, x, row, v, v, off, off, lift, off, off, lift);
								float sr = FigureShape.slopeRow(face, x, row, v, v, off, off, lift, off, off, lift);
								finite(sx, "slopeX");
								finite(sr, "slopeRow");
							}
						}
					}
				}
			}
		}
		finite(FigureShape.maxBump(Float.NaN, Float.MAX_VALUE), "maxBump");
		finite(FigureShape.maxBump(-1f, 1e30f), "maxBump");
		ok("all values finite for any input incl. NaN, infinities and huge offsets");
	}

	// 10: maxBump is the true ceiling for these sizes: it equals the peak at the largest lift, and nothing exceeds it.
	private static void maxBumpBoundsEverything() {
		assertTrue(FigureShape.maxBump(0f, 0f) == 0f, "maxBump(0,0) should be 0");
		assertTrue(Math.abs(FigureShape.maxBump(1f, 0f) - 1.75f * 1.3f) < 1e-5f, "maxBump(1,0) wrong");
		assertTrue(Math.abs(FigureShape.maxBump(0f, 1f) - 1.25f * 1.3f) < 1e-5f, "maxBump(0,1) wrong");
		float peakLifted = FigureShape.bump(Face.FRONT, 2f, 4.5f, 1f, 0f, 0f, 0f, 1.3f, 0f, 0f, 1f);
		assertTrue(Math.abs(peakLifted - FigureShape.maxBump(1f, 0f)) < 1e-5f,
			"peak at max lift should equal maxBump: " + peakLifted);
		float[] sizes = {0.25f, 0.5f, 1f};
		for (float b : sizes) {
			for (float h : sizes) {
				float cap = FigureShape.maxBump(b, h);
				for (float x = -4f; x <= 4f; x += 0.1f) {
					for (float row = 0f; row <= 12f; row += 0.1f) {
						float v = FigureShape.bump(Face.FRONT, x, row, b, h, 0.3f, -0.2f, 1.3f, -0.3f, 0.25f, 1.3f);
						assertTrue(v <= cap + 1e-5f, "bump " + v + " exceeds maxBump " + cap);
						v = FigureShape.bump(Face.BACK, x, row, b, h, 0.3f, -0.2f, 1.3f, -0.3f, 0.25f, 1.3f);
						assertTrue(v <= cap + 1e-5f, "bump " + v + " exceeds maxBump " + cap);
					}
				}
			}
		}
		ok("maxBump bounds every bump for these sizes");
	}

	private static void finite(float v, String name) {
		assertTrue(Float.isFinite(v), name + " is not finite: " + v);
	}

	private static void assertTrue(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private static float round(float v) {
		return Math.round(v * 1000f) / 1000f;
	}

	private static void ok(String name) {
		passed++;
		System.out.println("OK " + name);
	}
}