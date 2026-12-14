import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureLegShape;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureShape;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureShape.Face;

/**
 * Self-check for FigureLegShape: plain assertions that throw, one "OK name" line per passing check. Run it with
 *   mkdir -p /tmp/cc-leg && javac -d /tmp/cc-leg <physics>/FigureShape.java <physics>/FigureLegShape.java tools/cloth-tests/FigureLegShapeCheck.java
 *   java -cp /tmp/cc-leg FigureLegShapeCheck
 *
 * <p>Note: the torso's seat is asked for through FigureShape's public API only, so these checks keep working however
 * the torso shape is reshaped. With the current FigureShape the seat fades to exactly 0 at row 12 (its bottom edge
 * margin), so every leg value is 0 and the shape checks pass on the zero function; they become live the moment the
 * reshaped torso keeps the seat > 0 at the bottom edge.
 */
public class FigureLegShapeCheck {
	private static int passed = 0;

	public static void main(String[] args) {
		zeroHipsGiveExactlyZero();
		continuousWithTorsoAtRowZero();
		monotoneDownToTheTuck();
		flatBelowTheTuckAndAtTheEdges();
		rowsAreSmooth();
		legsAreMirrorImages();
		nothingIsNaN();
		System.out.println("ALL " + passed + " CHECKS PASSED");
	}

	// The four leg placements the caller may use: (legCentre, side) pairs covering both halves of the torso.
	private static final float[][] LEGS = {{2f, 1f}, {2f, -1f}, {-2f, 1f}, {-2f, -1f}};

	// 1: hips = 0 (or negative, or NaN) gives exactly 0 everywhere on every leg, whatever the offsets say.
	private static void zeroHipsGiveExactlyZero() {
		float[] hips = {0f, -0.5f, Float.NaN, Float.NEGATIVE_INFINITY};
		for (float h : hips) {
			for (float[] leg : LEGS) {
				for (float x = -2.5f; x <= 2.5f; x += 0.1f) {
					for (float row = -0.5f; row <= 12.5f; row += 0.1f) {
						float v = FigureLegShape.bump(leg[0], leg[1], x, row, 1f, h, 0.3f, -0.2f, 1.3f);
						assertTrue(v == 0f, "hips=" + h + " must give exactly 0, got " + v + " at " + x + "," + row);
					}
				}
			}
		}
		ok("hips = 0 (or negative, or NaN) gives exactly 0 everywhere");
	}

	// 2: at row 0 the leg matches the torso seat at the bottom edge of its back face, within 0.001 px, for many x
	// across the leg's middle (where the leg's own edge fade is 1) and for both legs and mid-physics offsets.
	private static void continuousWithTorsoAtRowZero() {
		float[] hips = {0.25f, 0.5f, 1f};
		float[] offs = {0f, 0.7f, -1.3f};
		float[] lifts = {0.7f, 1f, 1.3f};
		for (float[] leg : LEGS) {
			for (float h : hips) {
				for (float o : offs) {
					for (float lift : lifts) {
						for (float x = -1.5f; x <= 1.5f; x += 0.05f) {
							float torso = FigureShape.bump(Face.BACK, leg[0] + leg[1] * x, 12f, 0.5f, h, 0f, 0f, 1f,
									o, -o, lift);
							float v = FigureLegShape.bump(leg[0], leg[1], x, 0f, 0.5f, h, o, -o, lift);
							assertTrue(Math.abs(v - torso) <= 0.001f,
								"leg " + leg[0] + "," + leg[1] + " row 0 at x=" + x + " is " + v + " but torso edge is " + torso);
						}
					}
				}
			}
		}
		ok("row 0 matches the torso seat at the bottom edge within 0.001 px");
	}

	// 3: going down from row 0 to 3.5 the bump never increases, for each x, on every leg.
	private static void monotoneDownToTheTuck() {
		float[] hips = {0.25f, 0.5f, 1f};
		float[] offs = {0f, 0.7f, -1.3f};
		for (float[] leg : LEGS) {
			for (float h : hips) {
				for (float o : offs) {
					for (float x = -2f; x <= 2f; x += 0.1f) {
						float prev = FigureLegShape.bump(leg[0], leg[1], x, 0f, 0f, h, o, 0f, 1f);
						for (float row = 0.05f; row <= 3.5f; row += 0.05f) {
							float v = FigureLegShape.bump(leg[0], leg[1], x, row, 0f, h, o, 0f, 1f);
							assertTrue(v <= prev + 1e-5f, "leg " + leg[0] + "," + leg[1] + " grew from " + prev + " to " + v
								+ " going down at x=" + x + " row=" + row);
							prev = v;
						}
					}
				}
			}
		}
		ok("monotone non-increasing from row 0 down to 3.5 for each x");
	}

	// 4: exactly 0 below the tuck row, at the leg's side edges (x = +-2) and off the leg face entirely.
	private static void flatBelowTheTuckAndAtTheEdges() {
		for (float[] leg : LEGS) {
			for (float x = -2.5f; x <= 2.5f; x += 0.1f) {
				for (float row = 3.4f; row <= 12.5f; row += 0.1f) {
					float v = FigureLegShape.bump(leg[0], leg[1], x, row, 0f, 1f, 0.5f, 0.5f, 1.3f);
					assertTrue(row >= 3.5f ? v == 0f : Float.isFinite(v),
						"leg must be 0 at row " + row + ", got " + v);
				}
			}
			for (float row = -0.5f; row <= 12.5f; row += 0.05f) {
				assertTrue(FigureLegShape.bump(leg[0], leg[1], 2f, row, 0f, 1f, 0f, 0f, 1f) == 0f,
					"leg " + leg[0] + "," + leg[1] + " right edge not 0 at row " + row);
				assertTrue(FigureLegShape.bump(leg[0], leg[1], -2f, row, 0f, 1f, 0f, 0f, 1f) == 0f,
					"leg " + leg[0] + "," + leg[1] + " left edge not 0 at row " + row);
				assertTrue(FigureLegShape.bump(leg[0], leg[1], 2.5f, row, 0f, 1f, 0f, 0f, 1f) == 0f,
					"off-leg x not 0 at row " + row);
				assertTrue(FigureLegShape.bump(leg[0], leg[1], -2.5f, row, 0f, 1f, 0f, 0f, 1f) == 0f,
					"off-leg x not 0 at row " + row);
			}
		}
		ok("exactly 0 below row 3.5 and at (and beyond) the leg's side edges");
	}

	// 5: smooth vertically: no jump > 0.15 px between rows 0.1 apart, anywhere down the leg, at rest and mid-physics.
	private static void rowsAreSmooth() {
		worstJump(LEGS[0], 1f, 0f, 0f, 1f, "at rest");
		worstJump(LEGS[1], 0.5f, 0.4f, -0.6f, 1.3f, "with offsets");
		worstJump(LEGS[2], 0.25f, -0.3f, 0.9f, 0.7f, "with offsets");
		worstJump(LEGS[3], 1f, 0.2f, 0.2f, 1f, "at rest");
		ok("no jump > 0.15 px between rows 0.1 px apart (worst " + round(worst) + " px)");
	}

	private static float worst;

	private static void worstJump(float[] leg, float hips, float sdx, float sdy, float lift, String label) {
		worst = 0f;
		for (float x = -2f; x <= 2f; x += 0.1f) {
			for (float row = 0f; row < 12.4f; row += 0.1f) {
				float a = FigureLegShape.bump(leg[0], leg[1], x, row, 0f, hips, sdx, sdy, lift);
				float br = FigureLegShape.bump(leg[0], leg[1], x, row + 0.1f, 0f, hips, sdx, sdy, lift);
				worst = Math.max(worst, Math.abs(br - a));
			}
		}
		assertTrue(worst <= 0.15f, "jump of " + worst + " px on leg " + leg[0] + "," + leg[1] + " " + label);
	}

	// 6: with zero seat offsets the two legs mirror each other: the leg at (+2, +1) equals the leg at (-2, -1),
	// because their torso x's are exact negatives and the torso shape is symmetric in x.
	private static void legsAreMirrorImages() {
		float[] hips = {0.25f, 0.5f, 1f};
		float[] lifts = {0.7f, 1f, 1.3f};
		for (float h : hips) {
			for (float lift : lifts) {
				for (float x = -2f; x <= 2f; x += 0.05f) {
					for (float row = -0.5f; row <= 12.5f; row += 0.05f) {
						float right = FigureLegShape.bump(2f, 1f, x, row, 0f, h, 0f, 0f, lift);
						float left = FigureLegShape.bump(-2f, -1f, x, row, 0f, h, 0f, 0f, lift);
						assertTrue(Math.abs(right - left) <= 1e-6f, "legs not mirrored at x=" + x + " row=" + row + ": "
							+ right + " vs " + left);
						// and the other diagonal pairing mirrors the same way
						float r2 = FigureLegShape.bump(2f, -1f, x, row, 0f, h, 0f, 0f, lift);
						float l2 = FigureLegShape.bump(-2f, 1f, x, row, 0f, h, 0f, 0f, lift);
						assertTrue(Math.abs(r2 - l2) <= 1e-6f, "legs not mirrored (other sides) at x=" + x + " row=" + row);
					}
				}
			}
		}
		ok("the two legs mirror each other (within 1e-6) when the seat offsets are 0");
	}

	// 7: every output is finite and >= 0 for any input, including NaN, infinities and huge values in every argument.
	private static void nothingIsNaN() {
		float[] bad = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE, -Float.MAX_VALUE,
			1e30f, -1e30f, 0f, 1f, -1f, 2f, -2f, 12f};
		// poison each argument in turn, cycling the others through a spread of values
		for (int arg = 0; arg < 9; arg++) {
			for (float v : bad) {
				for (int k = 0; k < 7; k++) {
					float[] a = new float[9];
					for (int i = 0; i < 9; i++) {
						a[i] = bad[(i * 5 + k * 3 + arg) % bad.length];
					}
					a[arg] = v;
					float r = FigureLegShape.bump(a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8]);
					finite(r, "bump");
					assertTrue(r >= 0f, "leg bump negative: " + r);
				}
			}
		}
		// and a dense sweep over the physical arguments
		for (float centre : new float[] {2f, -2f, 0f, Float.NaN}) {
			for (float side : new float[] {1f, -1f, 0f, Float.NaN}) {
				for (float x = -2.5f; x <= 2.5f; x += 0.25f) {
					for (float row = -0.5f; row <= 12.5f; row += 0.25f) {
						for (float h : bad) {
							float r = FigureLegShape.bump(centre, side, x, row, h, h, h, h, h);
							finite(r, "bump sweep");
							assertTrue(r >= 0f, "leg bump negative in sweep: " + r);
						}
					}
				}
			}
		}
		ok("all values finite and >= 0 for any input incl. NaN, infinities and huge values");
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