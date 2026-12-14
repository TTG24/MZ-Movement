package com.mzcod.tacticalmovement.client.cosmetics.physics;

import java.util.Locale;

/**
 * How loose each point of a cosmetic garment is: for every point of the garment grid (i = row * cols + col) it
 * fills the per-point maximum distance from its rest point on the tube surface (maxDist, in BLOCKS, pixels / 16)
 * and the spring that pulls the point back to its rest point (spring, 1/s). Pure Java on purpose (no Minecraft
 * types), so the self-check in tools/cloth-tests can run it standalone.
 *
 * <p>The shape of the profile, from the held edge down:
 * <ul>
 * <li>WHERE THE GARMENT IS HELD IT IS GLUED (maxDist 0, spring at its stiffest): the top pixels of a shirt torso
 * (shoulders/collar), of a sleeve (shoulder seam) and of the pants waist band (waistband). A pants leg has no
 * glued edge at all (it hangs from the waist piece): its top row is merely tight, 0.3 px of slack.</li>
 * <li>BELOW THAT the allowed distance grows linearly with how far down the part the row is (t = 0 at the held
 * edge, 1 at the free end), reaching the fit's typical maximum at the very bottom: TIGHT 0.5 px, REGULAR 1.2 px,
 * LOOSE 2.5 px.</li>
 * <li>ELBOWS AND KNEES (rowPixels near 6 on sleeves and legs) get a triangular +30% bump so the cloth bunches
 * where the limb bends; the bump decays linearly back to the trend over 2 px on either side.</li>
 * <li>HEM / CUFF (the bottom hemPixels pixels of the part, hemPixels clamped to 0..8): a linear term is added on
 * top of the trend, 0.6 px of extra slack per hem pixel, so the very bottom reaches fit maximum + hemPixels*0.6 px
 * (before the stiffness scale).</li>
 * <li>STIFFNESS (0 = limp, 1 = stiff, default 0.5): stiffer cloth gets slightly smaller distances, a factor
 * (1.2 - 0.4*stiffness), and a spring that relaxes less on the way down: from 45 1/s at the held edge to
 * 6 1/s (limp) .. 14 1/s (stiff) at the loosest rows.</li>
 * </ul>
 *
 * <p>All columns of a row get the same values: the grid wraps around the tube and how loose the cloth is depends
 * only on how far down the part the point is, not on which side of the body it is on. There is no good reason for
 * a per-column difference, so there is none.
 *
 * <p>rowPixels[r] must describe the part's rows top to bottom (rowPixels[0] = 0 = the top of the part, the last
 * row at or near lengthPixels = the bottom); the profile only uses them to work out how far each row is from the
 * held edge and from the joint.
 */
public final class GarmentFit {

	/** The four pieces a garment is drawn as: a shirt is its torso and two sleeves, pants are the waist band on
	 * the torso and two legs. */
	public enum Piece { SHIRT_TORSO, SLEEVE, PANTS_WAIST, PANTS_LEG }

	/** How loose the cosmetic is, from its item; anything unrecognised is REGULAR. */
	public enum Fit { TIGHT, REGULAR, LOOSE }

	// --- Tuned numbers; see the class javadoc for what each one means. ---

	/** Allowed distance at the free end of a TIGHT garment, in pixels: a tight shirt barely lifts at the hem. */
	private static final float TIGHT_MAX_PX = 0.5F;
	/** Allowed distance at the free end of a REGULAR garment, in pixels. */
	private static final float REGULAR_MAX_PX = 1.2F;
	/** Allowed distance at the free end of a LOOSE garment, in pixels: a loose hem flaps about 2.5 px (0.16 blocks). */
	private static final float LOOSE_MAX_PX = 2.5F;

	/** Slack of a pants leg's top row, in pixels. The leg never glues to the hip (it hangs from the waist piece),
	 * but the very top must not swing freely either; 0.3 px is both that row's slack and a floor on the whole
	 * profile so it never dips back below the hip as the trend starts from zero. */
	private static final float LEG_TOP_TIGHT_PX = 0.3F;

	/** Extra slack per pixel of hem, in pixels: the bottom hemPixels pixels gain up to hemPixels*0.6 px at the
	 * very bottom, on top of the fit's trend. */
	private static final float HEM_PX_PER_HEM_PX = 0.6F;
	/** The longest hem the profile supports, in pixels; anything longer is clamped. */
	private static final int HEM_MAX_PX = 8;

	/** Where a sleeve's elbow and a leg's knee are, in pixels down the part. */
	private static final float JOINT_PX = 6F;
	/** How much extra slack the cloth gets at the joint, as a factor on the trend (+30% so it bunches there). */
	private static final float JOINT_BUMP = 0.3F;
	/** Half-width of the triangular joint bump, in pixels: the +30% decays linearly back to the trend over this
	 * distance on either side of the joint. */
	private static final float JOINT_BUMP_HALF_WIDTH_PX = 2F;

	/** Spring at glued and tight rows, 1/s: held cloth does not stretch or oscillate. */
	private static final float SPRING_GLUED = 45F;
	/** Spring at the loosest rows of the limpest cloth (stiffness 0), 1/s. */
	private static final float SPRING_LIMP = 6F;
	/** Spring at the loosest rows of the stiffest cloth (stiffness 1), 1/s. */
	private static final float SPRING_STIFF = 14F;

	/** Distance factor of the limpest cloth (stiffness 0): limp cloth hangs with x1.2 the distance. */
	private static final float DIST_SCALE_LIMP = 1.2F;
	/** Distance factor of the stiffest cloth (stiffness 1): stiff cloth holds its shape with x0.8 the distance. */
	private static final float DIST_SCALE_STIFF = 0.8F;

	/** Pixels per block: maxDist is stored in blocks, the profile is reasoned about in pixels. */
	private static final float PX_PER_BLOCK = 1 / 16F;

	private GarmentFit() {
	}

	/** How loose a garment named that is: 'tight' / 'regular' / 'loose' in any case, trimmed; REGULAR for
	 * anything else (including null), so a broken or missing cosmetic item never leaves the cloth unsimulated. */
	public static Fit fit(String name) {
		if (name == null) {
			return Fit.REGULAR;
		}
		return switch (name.trim().toLowerCase(Locale.ROOT)) {
			case "tight" -> Fit.TIGHT;
			case "loose" -> Fit.LOOSE;
			default -> Fit.REGULAR;
		};
	}

	/** Fills maxDist (blocks) and spring (1/s) for every point i = r * cols + c of the garment grid: rowPixels[r]
	 * is how far down the part row r is in pixels (0 = the top, lengthPixels = the bottom), and the profile follows
	 * the rules in the class javadoc. cols, rows and the array lengths must agree (maxDist.length >= rows * cols);
	 * no values are written outside the grid. */
	public static void profile(Piece piece, Fit fit, float stiffness, int hemPixels, float lengthPixels,
			int cols, int rows, float[] rowPixels, float[] maxDist, float[] spring) {
		float s = clamp01(stiffness);
		float gluedPx = gluedPixels(piece);
		boolean jointPiece = piece == Piece.SLEEVE || piece == Piece.PANTS_LEG;
		float fitMaxPx = fitMaxPixels(fit);
		// Stiff cloth hangs closer to the body and its spring relaxes less on the way down.
		float distScale = DIST_SCALE_LIMP + (DIST_SCALE_STIFF - DIST_SCALE_LIMP) * s;
		float looseSpring = SPRING_LIMP + (SPRING_STIFF - SPRING_LIMP) * s;
		// The hem starts this many pixels above the bottom; clamped so a hem longer than the part still starts
		// at the top of the part instead of adding slack above it.
		float hemStart = Math.max(0F, lengthPixels - Math.min(HEM_MAX_PX, Math.max(0, hemPixels)));
		// Pixels from the held edge to the free end; the tiny floor keeps a degenerate part from dividing by zero.
		float span = Math.max(1e-4F, lengthPixels - gluedPx);

		for (int r = 0; r < rows; r++) {
			float rp = rowPixels[r];
			float dPx, sp;
			if (gluedPx > 0 && rp <= gluedPx) {
				// Held edge (collar, shoulder seam, waistband): glued, spring at its stiffest.
				dPx = 0F;
				sp = SPRING_GLUED;
			} else {
				float t = clamp01((rp - gluedPx) / span);
				dPx = t * fitMaxPx;
				if (jointPiece) {
					// Elbow/knee: the cloth bunches where the limb bends, so the trend gets a local boost that
					// decays linearly back to the trend over the bump's half-width.
					float fromJoint = Math.abs(rp - JOINT_PX);
					if (fromJoint < JOINT_BUMP_HALF_WIDTH_PX) {
						dPx *= 1F + JOINT_BUMP * (1F - fromJoint / JOINT_BUMP_HALF_WIDTH_PX);
					}
				}
				// Loose hem/cuff: extra slack growing linearly over the bottom hemPixels pixels of the part.
				if (hemPixels > 0 && rp > hemStart) {
					dPx += HEM_PX_PER_HEM_PX * (rp - hemStart);
				}
				if (piece == Piece.PANTS_LEG) {
					// The leg never glues: 0.3 px is its top row's slack and a floor on the whole profile.
					dPx = Math.max(LEG_TOP_TIGHT_PX, dPx);
				}
				// The spring relaxes linearly from glued-stiff at the held edge to the loosest rows; the leg's
				// tight top row (t = 0) gets the same stiff spring as the glued rows.
				sp = SPRING_GLUED + (looseSpring - SPRING_GLUED) * t;
			}
			// Stiffness shrinks the allowed distance a little; glued rows stay glued either way.
			float dBlocks = dPx * distScale * PX_PER_BLOCK;
			for (int c = 0; c < cols; c++) {
				int i = r * cols + c;
				maxDist[i] = dBlocks;
				spring[i] = sp;
			}
		}
	}

	/** How many pixels at the top of the part are glued (maxDist 0): the collar of a shirt torso, the shoulder
	 * seam of a sleeve, the waistband of the pants; a pants leg is never glued (it hangs from the waist piece). */
	private static float gluedPixels(Piece piece) {
		return switch (piece) {
			case SHIRT_TORSO -> 1F;
			case SLEEVE -> 1F;
			case PANTS_WAIST -> 2F;
			case PANTS_LEG -> 0F;
		};
	}

	/** The fit's typical maximum allowed distance at the free end, in pixels. */
	private static float fitMaxPixels(Fit fit) {
		return switch (fit) {
			case TIGHT -> TIGHT_MAX_PX;
			case REGULAR -> REGULAR_MAX_PX;
			case LOOSE -> LOOSE_MAX_PX;
		};
	}

	private static float clamp01(float v) {
		return v < 0F ? 0F : (v > 1F ? 1F : v);
	}
}