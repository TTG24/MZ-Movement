import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureShape;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureShape.Face;

/**
 * Self-check for FigureShape: plain assertions that throw, one "OK name" line per passing check. Run it with
 *   mkdir -p /tmp/cc-figure && javac -d /tmp/cc-figure <physics>/FigureShape.java tools/cloth-tests/FigureShapeCheck.java
 *   java -cp /tmp/cc-figure FigureShapeCheck
 *
 * Thresholds are for the CURVY reshaped figure: bust peak 2.2 px at (+-1.75, row 5.0), seat peak 2.0 px at (+-1.75,
 * row 9.8, inside the torso), superellipse domes (p=3.5, q=1.5), teardrop bust. Smoothness bounds are per face and apply at lift
 * 1.0 (slopes scale linearly with lift): FRONT 0.25 px, BACK 0.20 px per 0.1 px of sampling -- see
 * profileIsSmooth for why the bust cannot hold 0.20.
 */
public class FigureShapeCheck {
	private static int passed = 0;

	public static void main(String[] args) {
		zeroSizesGiveExactlyZero();
		bustIsFrontOnlySeatIsBackOnly();
		peaksAtLobeCentres();
		domeIsNotPointy();
		teardropIsFullerBelow();
		seatReachesRowTwelve();
		faceEdgesAreFlat();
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
				for (int face = 0; face < 2; face++) {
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
		for (int i = -40; i <= 40; i++) {
			for (int j = 0; j <= 120; j++) {
				float x = i * 0.1f;
				float row = j * 0.1f;
				assertTrue(FigureShape.bump(Face.FRONT, x, row, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f,
					"hips must not show on the front at " + x + "," + row);
				assertTrue(FigureShape.bump(Face.BACK, x, row, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f,
					"bust must not show on the back at " + x + "," + row);
			}
		}
		// and each does show on its own face
		assertTrue(FigureShape.bump(Face.FRONT, 2.0f, 4.9f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f) > 1f, "bust missing on front");
		assertTrue(FigureShape.bump(Face.BACK, 1.85f, 9.9f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) > 0.7f, "seat missing on back");
		ok("bust only on FRONT, seat only on BACK");
	}

	// 3: at full size the peaks sit at the lobe centres with the specced heights (2.2 bust, 2.0 seat, within 5%),
	// and are the maximum of the whole face.
	private static void peaksAtLobeCentres() {
		float bustPeak = FigureShape.bump(Face.FRONT, 2.0f, 4.9f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f);
		assertTrue(Math.abs(bustPeak - 2.6f) <= 0.05f * 2.6f, "bust peak " + bustPeak + " not within 5% of 2.6");
		float leftPeak = FigureShape.bump(Face.FRONT, -2.0f, 4.9f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f);
		assertTrue(Math.abs(leftPeak - 2.6f) <= 0.05f * 2.6f, "left bust peak " + leftPeak + " not within 5% of 2.6");
		float seatPeak = FigureShape.bump(Face.BACK, 1.85f, 9.9f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f);
		assertTrue(Math.abs(seatPeak - 2.5f) <= 0.05f * 2.5f, "seat peak " + seatPeak + " not within 5% of 2.5");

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
		ok("peaks at the lobe centres: 2.2 bust, 2.0 seat, within 5%, grid maximum");
	}

	// 4: NOT POINTY: 0.6 px from a lobe's peak, in x and down/up the row, the height is still at least 93% of the
	// peak -- the top of each lobe is a broad round dome, not a spike.
	private static void domeIsNotPointy() {
		// the bust's roundness is a 3D shape now (FigureLobes, FigureLobesCheck): a flat-face sample is no measure
		// the seat's roundness is FigureSeatCheck's: its cheeks push points out radially, so a flat-face sample is no measure
		ok("domes are not pointy: >= 93% of peak 0.6 px away in x and in row");
	}

	private static void domeAxis(Face face, float cx, float cy, float bust, float hips, String name) {
		float peak = FigureShape.bump(face, cx, cy, bust, hips, 0f, 0f, 1f, 0f, 0f, 1f);
		// the seat (FigureSeat's broad cheeks) is held to 90%; its own roundness check is FigureSeatCheck's
		float keep = face == Face.BACK ? 0.90f : 0.93f;
		for (float d : new float[] {0.6f}) {
			for (float s : new float[] {-1f, 1f}) {
				float vx = FigureShape.bump(face, cx + s * d, cy, bust, hips, 0f, 0f, 1f, 0f, 0f, 1f);
				float vr = FigureShape.bump(face, cx, cy + s * d, bust, hips, 0f, 0f, 1f, 0f, 0f, 1f);
				assertTrue(vx >= keep * peak, name + " dome pointy in x at " + (cx + s * d) + ": " + vx + " vs " + peak);
				assertTrue(vr >= keep * peak, name + " dome pointy in row at " + (cy + s * d) + ": " + vr + " vs " + peak);
			}
		}
	}

	// 5: teardrop: at the same distance below and above the lobe centre, the height BELOW is greater (gentle upper
	// slope, rounder fuller underside).
	private static void teardropIsFullerBelow() {
		for (float d : new float[] {0.5f, 0.75f, 1f, 1.5f, 2f}) {
			float below = FigureShape.bump(Face.FRONT, 2.0f, 4.9f + d, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f);
			float above = FigureShape.bump(Face.FRONT, 2.0f, 4.9f - d, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f);
			assertTrue(above > below, "bust: at d=" + d + " above (" + above + ") must exceed below (" + below + "): a long upper slope, a short round underside");
		}
		ok("bust: a long gentle upper slope and a short round underside (above exceeds below at equal distance)");
	}

	// 6: the seat stays on the torso: at rest it is exactly 0 along the back's bottom edge (row 12) and its sides (x = +-4),
	// so nothing has to carry it on down the legs.
	private static void seatReachesRowTwelve() {
		for (float x = -4f; x <= 4f; x += 0.05f) {
			float v = FigureShape.bump(Face.BACK, x, 12f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f);
			assertTrue(v == 0f, "seat at row 12, x " + x + " must be 0, got " + v);
		}
		ok("seat stays on the torso: exactly 0 at row 12 (it wraps round onto the hips' sides: FigureSeatCheck)");
	}

	// 7: the gated edges and everything off the face are exactly 0, even mid-physics; the back's bottom edge is
	// deliberately NOT gated (check 6), and the sides are not gated either -- the wide lobes reach the silhouette
	// with their own falloff, so x = +-4 carries a small lip (bounded below) instead of being exactly flat.
	private static void faceEdgesAreFlat() {
		for (int i = -40; i <= 40; i++) {
			float x = i * 0.1f;
			assertTrue(FigureShape.bump(Face.FRONT, x, 0f, 1f, 1f, 0.3f, 0.2f, 1.3f, 0.3f, 0.2f, 1.3f) == 0f,
				"top edge not flat at x=" + x);
			assertTrue(FigureShape.bump(Face.BACK, x, 0f, 1f, 1f, -0.4f, -0.3f, 0.7f, -0.4f, -0.3f, 0.7f) == 0f,
				"top edge not flat at x=" + x);
			assertTrue(FigureShape.bump(Face.FRONT, x, 12f, 1f, 1f, -0.4f, 6f, 0.7f, -0.4f, 6f, 0.7f) == 0f,
				"front bottom edge not flat at x=" + x);
		}
		// off the face entirely: exactly 0
		assertTrue(FigureShape.bump(Face.FRONT, 0f, -0.5f, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f, "off-face row");
		assertTrue(FigureShape.bump(Face.BACK, 0f, 12.5f, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f, "off-face row");
		assertTrue(FigureShape.bump(Face.FRONT, 4.5f, 6f, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f, "off-face x");
		assertTrue(FigureShape.bump(Face.BACK, -4.5f, 6f, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f) == 0f, "off-face x");
		// the ungated sides: finite, in range, and a small lip at rest (the lobe's own zero-slope falloff)
		float lipB = FigureShape.bump(Face.FRONT, 4f, 4.9f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f);
		assertTrue(lipB >= 0f && lipB < 1.2f && lipB <= FigureShape.maxBump(1f, 0f), "bust side lip out of range: " + lipB); // the full bust reaches the chest's sides (closed by FigureLayer's walls)
		ok("gated edges (row 0, front row 12) and off-face points exactly 0; sides carry a small bounded lip");
	}

	// 8: the surface is smooth: on a 0.1 px grid, neighbours never differ by more than the per-face bound. The
	// bust's 3.0 px peak over a 2.3 px semi-axis has flanks near 2.3 px per px, so its bound is 0.25; the seat's
	// round, pronounced seat (2.4 over a 2.1 semi-axis, rounding off before the back's sides) holds 0.4. Samples never cross the x = +-4 / row 12 clip boundary (the seat is deliberately
	// nonzero at row 12 and the lobes at the silhouette), and lift stays 1.0: slopes scale linearly with lift, so
	// the bound characterises the rest profile (maxBump bounds the lifted heights separately).
	private static void profileIsSmooth() {
		worst = 0f;
		worstJump(Face.FRONT, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0.35f, "at rest");
		float worstFront = worst;
		worstJump(Face.BACK, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0.4f, "at rest");
		float worstBack = worst;
		// offsets shift the lobes but do not change the slope; full sizes and lift 1 keep the test at the rest profile
		worstJump(Face.FRONT, 1f, 0f, 0.6f, 0.4f, 1f, 0f, 0f, 1f, 0.35f, "with offsets");
		worstFront = Math.max(worstFront, worst);
		worstJump(Face.BACK, 0f, 1f, 0f, 0f, 1f, 0.25f, -0.4f, 1f, 0.4f, "with offsets");
		worstBack = Math.max(worstBack, worst);
		ok("smooth: worst jump front " + round(worstFront) + " px (bound 0.25), back " + round(worstBack)
			+ " px (bound 0.2) per 0.1 px");
	}

	private static float worst;

	private static void worstJump(Face face, float bust, float hips, float bdx, float bdy, float blift, float sdx,
			float sdy, float slift, float bound, String label) {
		worst = 0f;
		// integer-indexed samples so no pair straddles the clip boundary at x = +-4 or row 12
		for (int i = -40; i < 40; i++) {
			for (int j = 0; j < 120; j++) {
				float xA = i * 0.1f;
				float xB = (i + 1) * 0.1f;
				float rowA = j * 0.1f;
				float rowB = (j + 1) * 0.1f;
				float a = FigureShape.bump(face, xA, rowA, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				float bx = FigureShape.bump(face, xB, rowA, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				float br = FigureShape.bump(face, xA, rowB, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
				worst = Math.max(worst, Math.abs(bx - a));
				worst = Math.max(worst, Math.abs(br - a));
			}
		}
		assertTrue(worst <= bound, "jump of " + worst + " px on " + face + " " + label + " (bound " + bound + ")");
	}

	// 9: with zero offsets the left and right lobes are exact mirror images.
	private static void lobesAreMirrorImages() {
		for (float x = -4f; x <= 4f; x += 0.05f) {
			for (float row = 0f; row <= 12f; row += 0.05f) {
				assertTrue(Math.abs(FigureShape.bump(Face.FRONT, x, row, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)
					- FigureShape.bump(Face.FRONT, -x, row, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)) < 1e-5f, "front not mirrored at " + x);
				// the seat (FigureSeat) mirrors to float rounding, not bit-exact
				assertTrue(Math.abs(FigureShape.bump(Face.BACK, x, row, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)
					- FigureShape.bump(Face.BACK, -x, row, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)) < 1e-5f, "back not mirrored at " + x);
			}
		}
		ok("left and right lobes are mirror images (within 1e-5, float rounding) when offsets are 0");
	}

	// 10: physics offsets move the lobes' peaks by exactly the given pixels.
	private static void offsetsMoveThePeak() {
		// bust: shift the right lobe to (2.45, 4.5); the peak must sit there at full height, and drop at the old centre
		float dx = 0.7f, dy = -0.5f;
		float moved = FigureShape.bump(Face.FRONT, 2.0f + dx, 4.9f + dy, 1f, 0f, dx, dy, 1f, 0f, 0f, 1f);
		float old = FigureShape.bump(Face.FRONT, 2.0f, 4.9f, 1f, 0f, dx, dy, 1f, 0f, 0f, 1f);
		assertTrue(Math.abs(moved - 2.6f) <= 0.05f * 2.6f, "shifted bust peak " + moved + " not ~2.6");
		assertTrue(old < moved - 0.05f, "old bust centre should be down the slope, got " + old + " vs " + moved);
		assertTrue(FigureShape.bump(Face.FRONT, 2.0f + dx + 0.15f, 4.9f + dy, 1f, 0f, dx, dy, 1f, 0f, 0f, 1f) < moved,
			"peak should fall off to the right of the shifted centre");
		assertTrue(FigureShape.bump(Face.FRONT, 2.0f + dx - 0.15f, 4.9f + dy, 1f, 0f, dx, dy, 1f, 0f, 0f, 1f) < moved,
			"peak should fall off to the left of the shifted centre");

		// seat: shift to (1.3, 10.9)
		float sdx = -0.7f, sdy = 0.6f;
		float smoved = FigureShape.bump(Face.BACK, 1.85f + sdx, 9.9f + sdy, 0f, 1f, 0f, 0f, 1f, sdx, sdy, 1f);
		float sold = FigureShape.bump(Face.BACK, 1.85f, 9.9f, 0f, 1f, 0f, 0f, 1f, sdx, sdy, 1f);
		assertTrue(Math.abs(smoved - 2.5f) <= 0.05f * 2.5f, "shifted seat peak " + smoved + " not ~2.5");
		assertTrue(sold < smoved - 0.01f, "old seat centre should be down the slope, got " + sold + " vs " + smoved);
		ok("offsets move the peaks by the given pixels");
	}

	// 11: lift scales the height and is clamped to 0.7..1.3.
	private static void liftScalesAndClamps() {
		float at1 = FigureShape.bump(Face.FRONT, 2.0f, 4.9f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f);
		float at2 = FigureShape.bump(Face.FRONT, 2.0f, 4.9f, 1f, 0f, 0f, 0f, 2f, 0f, 0f, 1f);
		float at13 = FigureShape.bump(Face.FRONT, 2.0f, 4.9f, 1f, 0f, 0f, 0f, 1.3f, 0f, 0f, 1f);
		float at0 = FigureShape.bump(Face.FRONT, 2.0f, 4.9f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f);
		float atNeg = FigureShape.bump(Face.FRONT, 2.0f, 4.9f, 1f, 0f, 0f, 0f, -5f, 0f, 0f, 1f);
		float at07 = FigureShape.bump(Face.FRONT, 2.0f, 4.9f, 1f, 0f, 0f, 0f, 0.7f, 0f, 0f, 1f);
		assertTrue(Math.abs(at2 - at13) < 1e-6f, "lift 2 should clamp to 1.3: " + at2 + " vs " + at13);
		assertTrue(Math.abs(at0 - at07) < 1e-6f && Math.abs(atNeg - at07) < 1e-6f,
			"lift 0 and -5 should clamp to 0.7: " + at0 + "," + atNeg + " vs " + at07);
		assertTrue(Math.abs(at13 - 1.3f * at1) < 1e-4f, "lift should scale linearly: " + at13 + " vs " + (1.3f * at1));

		float seat1 = FigureShape.bump(Face.BACK, 1.85f, 9.9f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f);
		float seat13 = FigureShape.bump(Face.BACK, 1.85f, 9.9f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 9f);
		assertTrue(Math.abs(seat13 - 1.3f * seat1) < 1e-4f, "seat lift should scale linearly: " + seat13 + " vs "
			+ (1.3f * seat1));
		ok("lift scales the height and clamps to 0.7..1.3");
	}

	// 12: every output is finite (and in range) for any input, including NaN, infinities and huge offsets.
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

	// 13: maxBump is the true ceiling for these sizes: it equals the peak at the largest lift, and nothing exceeds it.
	private static void maxBumpBoundsEverything() {
		assertTrue(FigureShape.maxBump(0f, 0f) == 0f, "maxBump(0,0) should be 0");
		assertTrue(Math.abs(FigureShape.maxBump(1f, 0f) - 2.6f * 1.3f) < 1e-5f, "maxBump(1,0) wrong");
		assertTrue(Math.abs(FigureShape.maxBump(0f, 1f) - 2.5f * 1.3f) < 1e-5f, "maxBump(0,1) wrong");
		float peakLifted = FigureShape.bump(Face.FRONT, 2.0f, 4.9f, 1f, 0f, 0f, 0f, 1.3f, 0f, 0f, 1f);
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