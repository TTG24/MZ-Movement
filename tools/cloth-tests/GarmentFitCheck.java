import com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentFit;
import com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentFit.Fit;
import com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentFit.Piece;

/**
 * Standalone checks for GarmentFit: run with a plain JDK, no Minecraft on the classpath. Every check prints
 * "OK <name>"; the first failure throws, so a silent pass never happens.
 *
 * The parts used throughout are 12 px long with rows one pixel apart (rowPixels[r] = r, r = 0..12), the shape
 * the real garments are built with: torso 12 long, sleeve and leg 12 long with the elbow/knee at 6.
 */
public class GarmentFitCheck {

	private static final float S = 1 / 16F; // px -> blocks
	private static final int COLS = 6;
	private static final float LENGTH = 12F;

	public static void main(String[] args) {
		gluedRowsGiveZero();
		legTopRowIsTightNotGlued();
		nonDecreasingDownThePart();
		sleeveBumpIsTorsoTimesOnePointThree();
		legBumpIsTrendTimesOnePointThree();
		torsoAndWaistAreLinearWithoutABump();
		looseBeatsRegularBeatsTightAtTheBottom();
		hemAddsSixTenthsOfAPixelPerHemPixel();
		stifferMeansShorterAndSpringier();
		everyValueIsSane();
		allColumnsOfARowMatch();
		fitParsesNames();
		System.out.println("All checks passed.");
	}

	// --- helpers ---

	private static final class Run {
		final float[] md;
		final float[] sp;
		Run(int rows) {
			md = new float[rows * COLS];
			sp = new float[rows * COLS];
		}
		/** maxDist of row r, col 0 (all columns of a row are equal, checked separately). */
		float d(int r) {
			return md[r * COLS];
		}
		/** spring of row r, col 0. */
		float k(int r) {
			return sp[r * COLS];
		}
	}

	private static Run run(Piece piece, Fit fit, float stiffness, int hem, int rows, float[] rowPixels) {
		Run r = new Run(rows);
		GarmentFit.profile(piece, fit, stiffness, hem, LENGTH, COLS, rows, rowPixels, r.md, r.sp);
		return r;
	}

	// Evenly spaced rows for a 12 px part: rowPixels[r] = r * step.
	private static float[] steps(int rows, float step) {
		float[] rp = new float[rows];
		for (int i = 0; i < rows; i++) {
			rp[i] = i * step;
		}
		return rp;
	}

	private static void ok(boolean cond, String what) {
		if (!cond) {
			throw new AssertionError(what);
		}
	}

	private static void near(float got, float want, float tol, String what) {
		if (!(Math.abs(got - want) <= tol)) {
			throw new AssertionError(what + ": got " + got + ", want " + want);
		}
	}

	// --- checks ---

	// Shirt torso (top 1 px), sleeve (top 1 px) and waist band (top 2 px) are glued: maxDist 0, stiffest spring.
	private static void gluedRowsGiveZero() {
		float[] rp = steps(13, 1);
		Run shirt = run(Piece.SHIRT_TORSO, Fit.REGULAR, 0.5F, 0, 13, rp);
		for (int r = 0; r <= 1; r++) {
			ok(shirt.d(r) == 0F, "gluedRowsGiveZero: shirt row " + r + " glued");
			ok(shirt.k(r) == 45F, "gluedRowsGiveZero: shirt row " + r + " spring 45");
		}
		ok(shirt.d(2) > 0F, "gluedRowsGiveZero: shirt row 2 free");
		Run sleeve = run(Piece.SLEEVE, Fit.REGULAR, 0.5F, 0, 13, rp);
		for (int r = 0; r <= 1; r++) {
			ok(sleeve.d(r) == 0F, "gluedRowsGiveZero: sleeve row " + r + " glued");
			ok(sleeve.k(r) == 45F, "gluedRowsGiveZero: sleeve row " + r + " spring 45");
		}
		ok(sleeve.d(2) > 0F, "gluedRowsGiveZero: sleeve row 2 free");
		Run waist = run(Piece.PANTS_WAIST, Fit.REGULAR, 0.5F, 0, 13, rp);
		for (int r = 0; r <= 2; r++) {
			ok(waist.d(r) == 0F, "gluedRowsGiveZero: waist row " + r + " glued");
			ok(waist.k(r) == 45F, "gluedRowsGiveZero: waist row " + r + " spring 45");
		}
		ok(waist.d(3) > 0F, "gluedRowsGiveZero: waist row 3 free");
		System.out.println("OK gluedRowsGiveZero");
	}

	// The leg is never glued: its top row has 0.3 px of slack (x1.0 at stiffness 0.5) and the stiff spring.
	private static void legTopRowIsTightNotGlued() {
		float[] rp = steps(13, 1);
		Run leg = run(Piece.PANTS_LEG, Fit.REGULAR, 0.5F, 0, 13, rp);
		ok(leg.d(0) > 0F, "legTopRowIsTightNotGlued: top row not glued");
		near(leg.d(0), 0.3F * S, 1e-7F, "legTopRowIsTightNotGlued: top row 0.3 px");
		near(leg.k(0), 45F, 1e-6F, "legTopRowIsTightNotGlued: top row spring 45");
		ok(leg.d(1) >= leg.d(0), "legTopRowIsTightNotGlued: row 1 at least as loose as row 0");
		System.out.println("OK legTopRowIsTightNotGlued");
	}

	// Going down a part the allowed distance never decreases, except (documented) on the rows just below the
	// elbow/knee where the +30% bump decays back to the trend. Shirt torso and waist band have no bump and
	// must be monotone everywhere.
	private static void nonDecreasingDownThePart() {
		float[] rp = steps(13, 1);
		for (Piece piece : Piece.values()) {
			for (Fit fit : Fit.values()) {
				for (float stiff : new float[] { 0F, 0.5F, 1F }) {
					for (int hem : new int[] { 0, 4, 8 }) {
						Run r = run(piece, fit, stiff, hem, 13, rp);
						boolean jointPiece = piece == Piece.SLEEVE || piece == Piece.PANTS_LEG;
						for (int row = 0; row < 12; row++) {
							// The bump spans rowPixels 4..8; below the joint (row 7) it decays into the trend,
							// which is the one place a small dip is allowed.
							boolean bumpDip = jointPiece && (row == 7 || row == 8);
							ok(r.d(row + 1) >= r.d(row) - 1e-7F || bumpDip,
									"nonDecreasingDownThePart: " + piece + "/" + fit + "/s" + stiff + "/hem" + hem
											+ " rows " + row + "->" + (row + 1) + " decrease");
						}
					}
				}
			}
		}
		System.out.println("OK nonDecreasingDownThePart");
	}

	// The sleeve and the shirt torso share every rule except the elbow bump (same 1 px glued edge, same length),
	// so at the elbow the sleeve's distance must be exactly 1.3x the torso's, and 1.0x outside the bump.
	private static void sleeveBumpIsTorsoTimesOnePointThree() {
		float[] rp = steps(13, 1);
		Run sleeve = run(Piece.SLEEVE, Fit.REGULAR, 0.5F, 0, 13, rp);
		Run torso = run(Piece.SHIRT_TORSO, Fit.REGULAR, 0.5F, 0, 13, rp);
		near(sleeve.d(6) / torso.d(6), 1.3F, 0.02F, "sleeveBumpIsTorsoTimesOnePointThree: at the elbow");
		near(sleeve.d(4) / torso.d(4), 1.0F, 0.001F, "sleeveBumpIsTorsoTimesOnePointThree: above the bump");
		near(sleeve.d(12) / torso.d(12), 1.0F, 0.001F, "sleeveBumpIsTorsoTimesOnePointThree: below the bump");
		System.out.println("OK sleeveBumpIsTorsoTimesOnePointThree");
	}

	// On the leg the trend is linear, so the rows just outside the bump (4 and 8) pin it: the knee row must be
	// about 1.3x the linear trend through them. Checked on REGULAR and LOOSE so the leg's 0.3 px floor never
	// interferes (its trend is already above the floor at row 4).
	private static void legBumpIsTrendTimesOnePointThree() {
		float[] rp = steps(13, 1);
		for (Fit fit : new Fit[] { Fit.REGULAR, Fit.LOOSE }) {
			for (float stiff : new float[] { 0F, 0.5F, 1F }) {
				Run leg = run(Piece.PANTS_LEG, fit, stiff, 0, 13, rp);
				float trend = (leg.d(4) + leg.d(8)) / 2F;
				near(leg.d(6) / trend, 1.3F, 0.03F,
						"legBumpIsTrendTimesOnePointThree: " + fit + "/s" + stiff + " at the knee");
			}
		}
		System.out.println("OK legBumpIsTrendTimesOnePointThree");
	}

	// The bump is on sleeves and legs ONLY: without a hem the torso and waist profiles are pure linear trend,
	// so their row-to-row differences must be constant. A bump anywhere in the free range would break that.
	private static void torsoAndWaistAreLinearWithoutABump() {
		float[] rp = steps(13, 1);
		for (Fit fit : Fit.values()) {
			for (Piece piece : new Piece[] { Piece.SHIRT_TORSO, Piece.PANTS_WAIST }) {
				Run r = run(piece, fit, 0.5F, 0, 13, rp);
				int firstFree = piece == Piece.SHIRT_TORSO ? 2 : 3; // first row past the glued edge
				float diff = r.d(firstFree + 1) - r.d(firstFree);
				for (int row = firstFree; row < 12; row++) {
					near(r.d(row + 1) - r.d(row), diff, 1e-6F,
							"torsoAndWaistAreLinearWithoutABump: " + piece + "/" + fit + " row " + row + " not linear");
				}
			}
		}
		System.out.println("OK torsoAndWaistAreLinearWithoutABump");
	}

	// At the free end LOOSE > REGULAR > TIGHT on every piece (hem 0, so the bottom is pure fit maximum).
	private static void looseBeatsRegularBeatsTightAtTheBottom() {
		float[] rp = steps(13, 1);
		for (Piece piece : Piece.values()) {
			float tight = run(piece, Fit.TIGHT, 0.5F, 0, 13, rp).d(12);
			float regular = run(piece, Fit.REGULAR, 0.5F, 0, 13, rp).d(12);
			float loose = run(piece, Fit.LOOSE, 0.5F, 0, 13, rp).d(12);
			ok(loose > regular && regular > tight,
					"looseBeatsRegularBeatsTightAtTheBottom: " + piece + " " + tight + "/" + regular + "/" + loose);
		}
		// And the units are blocks: the REGULAR bottom is the fit maximum 1.2 px, x1.0 at stiffness 0.5.
		near(run(Piece.SHIRT_TORSO, Fit.REGULAR, 0.5F, 0, 13, rp).d(12), 1.2F * S, 1e-7F,
				"looseBeatsRegularBeatsTightAtTheBottom: 1.2 px in blocks");
		System.out.println("OK looseBeatsRegularBeatsTightAtTheBottom");
	}

	// The bottom hemPixels pixels gain 0.6 px of slack per hem pixel: with hem 4 the difference to the hem-0
	// profile is 0 above the hem, grows linearly through it and is exactly 4*0.6 = 2.4 px at the very bottom.
	private static void hemAddsSixTenthsOfAPixelPerHemPixel() {
		float[] rp = steps(13, 1);
		for (Piece piece : Piece.values()) {
			Run noHem = run(piece, Fit.REGULAR, 0.5F, 0, 13, rp);
			Run hem4 = run(piece, Fit.REGULAR, 0.5F, 4, 13, rp);
			for (int row = 0; row <= 8; row++) {
				near(hem4.d(row) - noHem.d(row), 0F, 1e-7F,
						"hemAddsSixTenthsOfAPixelPerHemPixel: " + piece + " row " + row + " above the hem");
			}
			near(hem4.d(10) - noHem.d(10), 0.6F * 2F * S, 1e-6F,
					"hemAddsSixTenthsOfAPixelPerHemPixel: " + piece + " row 10");
			near(hem4.d(12) - noHem.d(12), 4F * 0.6F * S, 1e-6F,
					"hemAddsSixTenthsOfAPixelPerHemPixel: " + piece + " bottom = 4*0.6 px");
			Run hem8 = run(piece, Fit.REGULAR, 0.5F, 8, 13, rp);
			near(hem8.d(12) - noHem.d(12), 8F * 0.6F * S, 1e-6F,
					"hemAddsSixTenthsOfAPixelPerHemPixel: " + piece + " bottom = 8*0.6 px");
		}
		System.out.println("OK hemAddsSixTenthsOfAPixelPerHemPixel");
	}

	// Stiffness 1: every distance is the stiffness-0 distance times 0.8/1.2 (stiffer = smaller), and every free
	// row's spring is higher (the stiff cloth relaxes to 14 1/s instead of 6 1/s at the loosest rows).
	private static void stifferMeansShorterAndSpringier() {
		float[] rp = steps(13, 1);
		for (Piece piece : Piece.values()) {
			Run limp = run(piece, Fit.LOOSE, 0F, 4, 13, rp);
			Run stiff = run(piece, Fit.LOOSE, 1F, 4, 13, rp);
			for (int row = 0; row < 13; row++) {
				if (limp.d(row) > 0F) {
					near(stiff.d(row) / limp.d(row), 0.8F / 1.2F, 1e-4F,
							"stifferMeansShorterAndSpringier: " + piece + " row " + row + " distance ratio");
				}
				if (limp.k(row) < 45F) { // free rows only: glued rows are 45 in both runs
					ok(stiff.k(row) > limp.k(row),
							"stifferMeansShorterAndSpringier: " + piece + " row " + row + " spring not higher");
				}
			}
			// The loosest row's spring is exactly the fit's bound: 6 limp, 14 stiff.
			near(limp.k(12), 6F, 1e-4F, "stifferMeansShorterAndSpringier: " + piece + " limp bottom spring");
			near(stiff.k(12), 14F, 1e-4F, "stifferMeansShorterAndSpringier: " + piece + " stiff bottom spring");
		}
		System.out.println("OK stifferMeansShorterAndSpringier");
	}

	// Sanity sweep over every piece x fit x stiffness x hem: all values finite, maxDist >= 0, spring in 0..60.
	// Also with uneven rows and a leg row layout that does not land exactly on the knee.
	private static void everyValueIsSane() {
		float[][] rowSets = { steps(13, 1), new float[] { 0F, 3F, 6F, 9F, 12F },
				new float[] { 0F, 1.5F, 4F, 5.5F, 7F, 10F, 12F }, new float[] { 0F, 12F } };
		for (Piece piece : Piece.values()) {
			for (Fit fit : Fit.values()) {
				for (float stiff : new float[] { -1F, 0F, 0.5F, 1F, 2F }) {
					for (int hem : new int[] { -3, 0, 3, 8, 20 }) {
						for (float[] rp : rowSets) {
							Run r = run(piece, fit, stiff, hem, rp.length, rp);
							for (int i = 0; i < r.md.length; i++) {
								ok(Float.isFinite(r.md[i]) && r.md[i] >= 0F,
										"everyValueIsSane: " + piece + "/" + fit + " maxDist[" + i + "]=" + r.md[i]);
								ok(Float.isFinite(r.sp[i]) && r.sp[i] >= 0F && r.sp[i] <= 60F,
										"everyValueIsSane: " + piece + "/" + fit + " spring[" + i + "]=" + r.sp[i]);
							}
						}
					}
				}
			}
		}
		System.out.println("OK everyValueIsSane");
	}

	// The grid wraps around the tube: every column of a row gets the same values (slack depends only on how far
	// down the part the point is).
	private static void allColumnsOfARowMatch() {
		float[] rp = steps(13, 1);
		for (Piece piece : Piece.values()) {
			Run r = run(piece, Fit.LOOSE, 0.5F, 4, 13, rp);
			for (int row = 0; row < 13; row++) {
				for (int col = 1; col < COLS; col++) {
					int i = row * COLS + col;
					ok(r.md[i] == r.md[row * COLS], "allColumnsOfARowMatch: " + piece + " maxDist row " + row);
					ok(r.sp[i] == r.sp[row * COLS], "allColumnsOfARowMatch: " + piece + " spring row " + row);
				}
			}
		}
		System.out.println("OK allColumnsOfARowMatch");
	}

	// 'tight' / 'regular' / 'loose' in any case, trimmed; REGULAR for anything else, including null and "".
	private static void fitParsesNames() {
		ok(GarmentFit.fit("tight") == Fit.TIGHT, "fitParsesNames: tight");
		ok(GarmentFit.fit("TIGHT") == Fit.TIGHT, "fitParsesNames: TIGHT");
		ok(GarmentFit.fit("  Loose ") == Fit.LOOSE, "fitParsesNames: '  Loose '");
		ok(GarmentFit.fit("LoOsE") == Fit.LOOSE, "fitParsesNames: LoOsE");
		ok(GarmentFit.fit("regular") == Fit.REGULAR, "fitParsesNames: regular");
		ok(GarmentFit.fit("Regular") == Fit.REGULAR, "fitParsesNames: Regular");
		ok(GarmentFit.fit("") == Fit.REGULAR, "fitParsesNames: empty");
		ok(GarmentFit.fit("slim") == Fit.REGULAR, "fitParsesNames: unknown word");
		ok(GarmentFit.fit(null) == Fit.REGULAR, "fitParsesNames: null");
		System.out.println("OK fitParsesNames");
	}
}