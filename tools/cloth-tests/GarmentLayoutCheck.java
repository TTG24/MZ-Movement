import com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentLayout;
import com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentLayout.Side;

/**
 * Standalone checks for GarmentLayout: run with a plain JDK, no Minecraft on the classpath. Every check prints
 * "OK <name>"; the first failure throws, so a silent pass never happens.
 *
 * The box used throughout is a torso-like part in model pixels: x -4..4 (8 wide), z -2..2 (4 deep), bottom edge at
 * y1 = 12, which is the shape the cloth code actually pins to.
 */
public class GarmentLayoutCheck {

	private static final float X0 = -4, X1 = 4, Z0 = -2, Z1 = 2, Y1 = 12;
	private static final float INFLATE = 0.8F;
	private static final float S = 1 / 16F;

	public static void main(String[] args) {
		identityFrontAnchors();
		cornerColumnsCoincide();
		yawRotatesAnchors();
		rollRotatesAnchorsAndDown();
		downIsUnitAndCorrect();
		colsWithinBounds();
		hemUvFront();
		hemUvOtherSidesAndScaled();
		cuffUvRightLeg();
		cuffUvLeftLegIsMirrored();
		animatedStripUsesFrameZero();
		System.out.println("All checks passed.");
	}

	// A matrix like JOML's: column-major, maps local pixels to world blocks.
	private static float[] scale() {
		return new float[] { S, 0, 0, 0, 0, S, 0, 0, 0, 0, S, 0, 0, 0, 0, 1 };
	}

	// 90 degree yaw about y: (px, py, pz) -> s * (pz, py, -px).
	private static float[] yaw90() {
		return new float[] { 0, 0, -S, 0, 0, S, 0, 0, S, 0, 0, 0, 0, 0, 0, 1 };
	}

	// 90 degree roll about z: (px, py, pz) -> s * (-py, px, pz).
	private static float[] roll90() {
		return new float[] { 0, S, 0, 0, -S, 0, 0, 0, 0, 0, S, 0, 0, 0, 0, 1 };
	}

	// FRONT on an identity-like matrix: every point on the inflated front plane at the bottom edge, spread evenly
	// from x0 - inflate to x1 + inflate (the mitered ends), in viewer-left-to-right order.
	private static void identityFrontAnchors() {
		int cols = GarmentLayout.cols(Side.FRONT, X0, X1, Z0, Z1);
		float[] ox = new float[cols], oy = new float[cols], oz = new float[cols], od = new float[3];
		GarmentLayout.anchors(scale(), X0, X1, Y1, Z0, Z1, INFLATE, Side.FRONT, cols, ox, oy, oz, od);
		float zWant = (Z0 - INFLATE) * S;
		float xStart = (X0 - INFLATE) * S, xEnd = (X1 + INFLATE) * S;
		for (int i = 0; i < cols; i++) {
			near(oy[i], Y1 * S, "identityFrontAnchors: y at y1/16, col " + i);
			near(oz[i], zWant, "identityFrontAnchors: z on the inflated front plane, col " + i);
			float xWant = xStart + (xEnd - xStart) * i / (cols - 1);
			near(ox[i], xWant, "identityFrontAnchors: x spread left-to-right from outside, col " + i);
		}
		ok("identityFrontAnchors");
	}

	// Walking front, left, back, right, each panel's last column is the next panel's first column, exactly, even
	// with the panels inflated off the box (the miter is what makes the skirt close).
	private static void cornerColumnsCoincide() {
		Side[] order = { Side.FRONT, Side.LEFT, Side.BACK, Side.RIGHT };
		float[][] ends = new float[4][], starts = new float[4][];
		for (int s = 0; s < 4; s++) {
			int cols = GarmentLayout.cols(order[s], X0, X1, Z0, Z1);
			float[] ox = new float[cols], oy = new float[cols], oz = new float[cols], od = new float[3];
			GarmentLayout.anchors(scale(), X0, X1, Y1, Z0, Z1, INFLATE, order[s], cols, ox, oy, oz, od);
			starts[s] = new float[] { ox[0], oy[0], oz[0] };
			ends[s] = new float[] { ox[cols - 1], oy[cols - 1], oz[cols - 1] };
		}
		for (int s = 0; s < 4; s++) {
			int next = (s + 1) % 4;
			near(ends[s][0], starts[next][0], "cornerColumnsCoincide: " + order[s] + " last x == " + order[next] + " first x");
			near(ends[s][1], starts[next][1], "cornerColumnsCoincide: " + order[s] + " last y == " + order[next] + " first y");
			near(ends[s][2], starts[next][2], "cornerColumnsCoincide: " + order[s] + " last z == " + order[next] + " first z");
		}
		ok("cornerColumnsCoincide");
	}

	// A 90 degree yaw matrix rotates every anchor the way the rotation itself does: under (px,py,pz) -> s*(pz,py,-px)
	// the world points become (z, y, -x) of the identity-scaled anchors. Checked for all four sides.
	private static void yawRotatesAnchors() {
		for (Side side : Side.values()) {
			int cols = GarmentLayout.cols(side, X0, X1, Z0, Z1);
			float[] ax = new float[cols], ay = new float[cols], az = new float[cols], ad = new float[3];
			float[] bx = new float[cols], by = new float[cols], bz = new float[cols], bd = new float[3];
			GarmentLayout.anchors(scale(), X0, X1, Y1, Z0, Z1, INFLATE, side, cols, ax, ay, az, ad);
			GarmentLayout.anchors(yaw90(), X0, X1, Y1, Z0, Z1, INFLATE, side, cols, bx, by, bz, bd);
			for (int i = 0; i < cols; i++) {
				near(bx[i], az[i], "yawRotatesAnchors: " + side + " x -> z, col " + i);
				near(by[i], ay[i], "yawRotatesAnchors: " + side + " y unchanged, col " + i);
				near(bz[i], -ax[i], "yawRotatesAnchors: " + side + " z -> -x, col " + i);
			}
		}
		ok("yawRotatesAnchors");
	}

	// A 90 degree roll about z sends (px,py,pz) -> s*(-py,px,pz): world points become (-y, x, z). This one also
	// catches a row/column mix-up in the transform, which a yaw alone cannot: roll swaps the matrix's row 1 and
	// column 1 entries, so reading the wrong one flips the sign of the result.
	private static void rollRotatesAnchorsAndDown() {
		Side side = Side.LEFT;
		int cols = GarmentLayout.cols(side, X0, X1, Z0, Z1);
		float[] ax = new float[cols], ay = new float[cols], az = new float[cols], ad = new float[3];
		float[] bx = new float[cols], by = new float[cols], bz = new float[cols], bd = new float[3];
		GarmentLayout.anchors(scale(), X0, X1, Y1, Z0, Z1, INFLATE, side, cols, ax, ay, az, ad);
		GarmentLayout.anchors(roll90(), X0, X1, Y1, Z0, Z1, INFLATE, side, cols, bx, by, bz, bd);
		for (int i = 0; i < cols; i++) {
			near(bx[i], -ay[i], "rollRotatesAnchors: x -> -y, col " + i);
			near(by[i], ax[i], "rollRotatesAnchors: y -> x, col " + i);
			near(bz[i], az[i], "rollRotatesAnchors: z unchanged, col " + i);
		}
		ok("rollRotatesAnchors");
	}

	// outDown3 is the unit local +y direction pushed through the matrix: straight down under identity and yaw, and
	// -x under a 90 degree roll (the part lies on its side, so the body's down points world -x).
	private static void downIsUnitAndCorrect() {
		float[] d = new float[3];
		int cols = 4;
		GarmentLayout.anchors(scale(), X0, X1, Y1, Z0, Z1, 0, Side.FRONT, cols,
				new float[cols], new float[cols], new float[cols], d);
		unit(d, "downIsUnitAndCorrect: identity down is unit");
		near(d[0], 0, "downIsUnitAndCorrect: identity down x");
		near(d[1], 1, "downIsUnitAndCorrect: identity down y");
		near(d[2], 0, "downIsUnitAndCorrect: identity down z");

		GarmentLayout.anchors(yaw90(), X0, X1, Y1, Z0, Z1, 0, Side.FRONT, cols,
				new float[cols], new float[cols], new float[cols], d);
		unit(d, "downIsUnitAndCorrect: yaw down is unit");
		near(d[0], 0, "downIsUnitAndCorrect: yaw down x");
		near(d[1], 1, "downIsUnitAndCorrect: yaw down y");
		near(d[2], 0, "downIsUnitAndCorrect: yaw down z");

		GarmentLayout.anchors(roll90(), X0, X1, Y1, Z0, Z1, 0, Side.FRONT, cols,
				new float[cols], new float[cols], new float[cols], d);
		unit(d, "downIsUnitAndCorrect: roll down is unit");
		near(d[0], -1, "downIsUnitAndCorrect: roll down x is -1 (column 1, not row 1)");
		near(d[1], 0, "downIsUnitAndCorrect: roll down y");
		near(d[2], 0, "downIsUnitAndCorrect: roll down z");
		ok("downIsUnitAndCorrect");
	}

	// cols() stays inside 2..8 for any box, follows the documented rule (about one column per 1.5 pixels of the
	// side's edge), and measures width for front/back and depth for left/right regardless of coordinate order.
	private static void colsWithinBounds() {
		for (float w = 0; w <= 64; w += 0.5F) {
			for (float d = 0; d <= 32; d += 0.5F) {
				int c = GarmentLayout.cols(Side.FRONT, -w / 2, w / 2, 0, 0);
				if (c < 2 || c > 8) throw new AssertionError("cols out of 2..8 for width " + w + ": " + c);
				c = GarmentLayout.cols(Side.LEFT, 0, 0, -d / 2, d / 2);
				if (c < 2 || c > 8) throw new AssertionError("cols out of 2..8 for depth " + d + ": " + c);
			}
		}
		eq(GarmentLayout.cols(Side.FRONT, -4, 4, Z0, Z1), 5, "colsWithinBounds: 8px wide front is 5 cols");
		eq(GarmentLayout.cols(Side.LEFT, X0, X1, -2, 2), 3, "colsWithinBounds: 4px deep left is 3 cols");
		eq(GarmentLayout.cols(Side.BACK, -32, 32, 0, 0), 8, "colsWithinBounds: clamped to 8");
		eq(GarmentLayout.cols(Side.RIGHT, 0, 0, -1, 1), 2, "colsWithinBounds: clamped to 2");
		eq(GarmentLayout.cols(Side.FRONT, 4, -4, Z0, Z1), 5, "colsWithinBounds: reversed coords give the same count");
		ok("colsWithinBounds");
	}

	// The shirt hem on the front: bottom 3 rows of the front rectangle u20..28 v20..32 in a 64x32 texture, u0 < u1.
	private static void hemUvFront() {
		float[] uv = new float[4];
		GarmentLayout.hemUv(Side.FRONT, 64, 32, 3, uv);
		near(uv[0], 20 / 64F, "hemUvFront: u0 = 20/64");
		near(uv[1], 29 / 32F, "hemUvFront: v0 = 29/32");
		near(uv[2], 28 / 64F, "hemUvFront: u1 = 28/64");
		near(uv[3], 1F, "hemUvFront: v1 = 1");
		if (!(uv[0] < uv[2])) throw new AssertionError("hemUvFront: u0 must be < u1 on an unmirrored face");
		ok("hemUvFront");
	}

	// The other three sides take their documented armour-layout rectangles, and a 128x64 texture scales every pixel
	// bound by 2 (u by 128/64, v rows by 64/32, both the same factor here).
	private static void hemUvOtherSidesAndScaled() {
		float[] uv = new float[4];
		GarmentLayout.hemUv(Side.BACK, 64, 32, 4, uv);
		near(uv[0], 32 / 64F, "hemUvScaled: back u0 = 32/64");
		near(uv[2], 40 / 64F, "hemUvScaled: back u1 = 40/64");
		near(uv[1], 28 / 32F, "hemUvScaled: back v0 = 28/32");
		GarmentLayout.hemUv(Side.LEFT, 64, 32, 4, uv);
		near(uv[0], 28 / 64F, "hemUvScaled: left u0 = 28/64");
		near(uv[2], 32 / 64F, "hemUvScaled: left u1 = 32/64");
		GarmentLayout.hemUv(Side.RIGHT, 64, 32, 4, uv);
		near(uv[0], 16 / 64F, "hemUvScaled: right u0 = 16/64");
		near(uv[2], 20 / 64F, "hemUvScaled: right u1 = 20/64");

		GarmentLayout.hemUv(Side.FRONT, 128, 64, 3, uv);
		near(uv[0], 40 / 128F, "hemUvScaled: 128x64 front u0");
		near(uv[1], 58 / 64F, "hemUvScaled: 128x64 front v0 (bottom 3 layout rows scaled x2 = 58/64 = 29/32)");
		near(uv[2], 56 / 128F, "hemUvScaled: 128x64 front u1");
		near(uv[3], 1F, "hemUvScaled: 128x64 front v1");
		ok("hemUvOtherSidesAndScaled");
	}

	// The right leg cuff: outer u0..4 on RIGHT, front u4..8, inner u8..12, back u12..16, all unmirrored (u0 < u1),
	// bottom `length` rows of v20..32.
	private static void cuffUvRightLeg() {
		float[] uv = new float[4];
		GarmentLayout.cuffUv(Side.RIGHT, false, 64, 32, 5, uv);
		near(uv[0], 0F, "cuffUvRightLeg: outer u0");
		near(uv[2], 4 / 64F, "cuffUvRightLeg: outer u1");
		near(uv[1], 27 / 32F, "cuffUvRightLeg: v0");
		near(uv[3], 1F, "cuffUvRightLeg: v1");
		GarmentLayout.cuffUv(Side.FRONT, false, 64, 32, 5, uv);
		near(uv[0], 4 / 64F, "cuffUvRightLeg: front u0");
		near(uv[2], 8 / 64F, "cuffUvRightLeg: front u1");
		GarmentLayout.cuffUv(Side.LEFT, false, 64, 32, 5, uv);
		near(uv[0], 8 / 64F, "cuffUvRightLeg: inner u0");
		near(uv[2], 12 / 64F, "cuffUvRightLeg: inner u1");
		GarmentLayout.cuffUv(Side.BACK, false, 64, 32, 5, uv);
		near(uv[0], 12 / 64F, "cuffUvRightLeg: back u0");
		near(uv[2], 16 / 64F, "cuffUvRightLeg: back u1");
		ok("cuffUvRightLeg");
	}

	// The left leg is the vanilla mirrored cube: it shows the right leg's rectangles with u running backwards
	// (u0 > u1), and its outer side is LEFT while its inner side is RIGHT, so the left/right rectangles swap over.
	private static void cuffUvLeftLegIsMirrored() {
		float[] r = new float[4], l = new float[4];
		for (Side side : Side.values()) {
			// The outer/inner swap means the mirror pairs cross sides: left LEFT (outer) mirrors right RIGHT (outer),
			// left RIGHT (inner) mirrors right LEFT (inner). Only FRONT and BACK mirror the same side.
			Side mirror = switch (side) {
				case LEFT -> Side.RIGHT;
				case RIGHT -> Side.LEFT;
				default -> side;
			};
			GarmentLayout.cuffUv(mirror, false, 64, 32, 6, r);
			GarmentLayout.cuffUv(side, true, 64, 32, 6, l);
			if (!(l[0] > l[2])) throw new AssertionError("cuffUvLeftLeg: " + side + " must read u0 > u1 (mirrored)");
			near(l[0], r[2], "cuffUvLeftLeg: " + side + " left u0 == right " + mirror + " u1");
			near(l[2], r[0], "cuffUvLeftLeg: " + side + " left u1 == right " + mirror + " u0");
			near(l[1], r[1], "cuffUvLeftLeg: " + side + " v0 same");
			near(l[3], r[3], "cuffUvLeftLeg: " + side + " v1 same");
		}
		// Outer/inner swap: the left leg's LEFT face (its outer side) shows the outer rectangle u0..4, and its RIGHT
		// face (inner) shows the inner rectangle u8..12.
		GarmentLayout.cuffUv(Side.LEFT, true, 64, 32, 6, l);
		near(l[0], 4 / 64F, "cuffUvLeftLeg: left leg LEFT face covers u 0..4 mirrored");
		near(l[2], 0F, "cuffUvLeftLeg: left leg LEFT face mirrored u1");
		GarmentLayout.cuffUv(Side.RIGHT, true, 64, 32, 6, l);
		near(l[0], 12 / 64F, "cuffUvLeftLeg: left leg RIGHT face covers u 8..12 mirrored");
		near(l[2], 8 / 64F, "cuffUvLeftLeg: left leg RIGHT face mirrored u1");
		ok("cuffUvLeftLegIsMirrored");
	}

	// An animated 64x512 strip is 16 frames of 32 rows: the hem still takes the same pixels of frame 0 as on a
	// 64x32 texture, so v0 and v1 land on rows 29 and 32 of the frame (normalized by the full 512 height).
	private static void animatedStripUsesFrameZero() {
		float[] flat = new float[4], strip = new float[4];
		GarmentLayout.hemUv(Side.FRONT, 64, 32, 3, flat);
		GarmentLayout.hemUv(Side.FRONT, 64, 512, 3, strip);
		near(strip[0], flat[0], "animatedStrip: u0 unchanged");
		near(strip[2], flat[2], "animatedStrip: u1 unchanged");
		near(strip[1] * 512, 29, "animatedStrip: v0 on row 29 of frame 0");
		near(strip[3] * 512, 32, "animatedStrip: v1 on row 32 of frame 0");
		GarmentLayout.cuffUv(Side.LEFT, true, 64, 512, 3, strip);
		near(strip[1] * 512, 29, "animatedStrip: cuff v0 on row 29 of frame 0");
		near(strip[3] * 512, 32, "animatedStrip: cuff v1 on row 32 of frame 0");
		ok("animatedStripUsesFrameZero");
	}

	// --- tiny assertion helpers ---

	private static void near(float got, float want, String what) {
		if (Math.abs(got - want) > 1e-4F) {
			throw new AssertionError(what + ": got " + got + ", want " + want);
		}
	}

	private static void eq(int got, int want, String what) {
		if (got != want) throw new AssertionError(what + ": got " + got + ", want " + want);
	}

	private static void unit(float[] d, String what) {
		float len = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		if (Math.abs(len - 1) > 1e-4F) throw new AssertionError(what + ": length " + len);
	}

	private static void ok(String name) {
		System.out.println("OK " + name);
	}
}