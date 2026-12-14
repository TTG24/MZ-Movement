package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * Where the loose parts of a garment hang and which pixels they show: the geometry of the hem and cuff panels and the
 * texture rectangles they map onto. Pure Java on purpose (no Minecraft types), so the self-check in tools/cloth-tests
 * can run it standalone.
 *
 * <p>Local part coordinates are pixels, as the model defines the part's cube: an axis-aligned box x0..x1, y0..y1,
 * z0..z1. In Minecraft models +y points DOWN the body (y0 is the top, y1 the bottom), -z is the FRONT (the face
 * side), +z the back, and +x is the wearer's LEFT (so -x is the wearer's right). The transform m is a 4x4 matrix in
 * COLUMN-MAJOR order (like JOML's Matrix4f.get): it maps those local pixel coordinates to world coordinates in blocks
 * (the 1/16 scale is already inside the matrix), so world = m * (px, py, pz, 1).
 *
 * <p>Orientation convention used throughout: a panel's columns are ordered as seen from OUTSIDE that side of the
 * body, so col 0 is always on the viewer's left when looking at that side. In local pixels that is FRONT from x0 to
 * x1, LEFT from z0 to z1, BACK from x1 to x0, RIGHT from z1 to z0. Walked in the cyclic order front, left, back,
 * right the panels share their corner points exactly, so the skirt closes with no gaps. Texture rectangles are
 * returned as u0,v0,u1,v1 in [0,1], divided by the full texture size; u0 is the viewer's left when looking at that
 * side from outside, and u0 &gt; u1 means the texture runs the other way along the panel (mirrored).
 */
public final class GarmentLayout {
	/** The four sides of a body part, same order as GarmentCloth.Side. */
	public enum Side { FRONT, BACK, LEFT, RIGHT }

	/** One grid column per about this many pixels of edge length: dense enough that a flap does not look like a
	 * board, sparse enough that a thin box does not get a pointless column per pixel. */
	private static final float PIXELS_PER_COL = 1.5f;
	private static final int MIN_COLS = 2;
	private static final int MAX_COLS = 8;

	private GarmentLayout() {
	}

	/** How many grid columns a panel along that side of the box's bottom edge gets, clamped to 2..8. The edge
	 * length depends on the side: front/back span the box width, left/right its depth. */
	public static int cols(Side side, float x0, float x1, float z0, float z1) {
		float length = switch (side) {
			case FRONT, BACK -> Math.abs(x1 - x0);
			case LEFT, RIGHT -> Math.abs(z1 - z0);
		};
		int cols = Math.round(length / PIXELS_PER_COL);
		return Math.max(MIN_COLS, Math.min(MAX_COLS, cols));
	}

	/** Fills outX/Y/Z[0..cols-1] with the world positions of a panel's top edge: points spread evenly along the
	 * bottom edge (local y = y1) of that side of the box, pushed outward from the box by inflatePixels (the clothing
	 * stands that far off the skin), and outDown3 gets the unit 'down the body' direction (local +y transformed as a
	 * direction, normalized) so the sim knows which way the flap hangs relative to the part.
	 *
	 * <p>Columns run left to right as seen from outside that side (col 0 on the viewer's left), which in local pixels
	 * is: FRONT (-z seen from in front) from the wearer's right (x0) to the wearer's left (x1); LEFT (+x seen from the
	 * wearer's left) from the front (z0) to the back (z1); BACK (+z seen from behind) from the wearer's left (x1) to
	 * the wearer's right (x0); RIGHT (-x seen from the wearer's right) from the back (z1) to the front (z0). Walked
	 * in that cyclic order (front, left, back, right) the sides share their corner points: side S's last column sits
	 * on side S+1's first column, so no gap opens at the corners.
	 *
	 * <p>The end columns are mitered: each one slides inflatePixels along the edge as well as out along the face
	 * normal, putting it on both this panel's inflated plane and its neighbour's. Without that the two panels would
	 * each stop short of the corner and leave a diagonal gap across it whenever inflatePixels is more than zero. */
	public static void anchors(float[] m, float x0, float x1, float y1, float z0, float z1, float inflatePixels,
			Side side, int cols, float[] outX, float[] outY, float[] outZ, float[] outDown3) {
		// Outward normal per side in local pixels: -z front, +z back, +x wearer's left, -x wearer's right.
		float nx = 0, nz = 0;
		switch (side) {
			case FRONT -> nz = -1;
			case BACK -> nz = 1;
			case LEFT -> nx = 1;
			case RIGHT -> nx = -1;
		}
		// Start and end of the bottom edge in local pixels, ordered so col 0 is on the viewer's left (see javadoc).
		// The zeros are dead (every side assigns) but Java only trusts definite assignment through a default case.
		float ax = 0, az = 0, bx = 0, bz = 0;
		switch (side) {
			case FRONT -> { ax = x0; az = z0; bx = x1; bz = z0; }
			case LEFT -> { ax = x1; az = z0; bx = x1; bz = z1; }
			case BACK -> { ax = x1; az = z1; bx = x0; bz = z1; }
			case RIGHT -> { ax = x0; az = z1; bx = x0; bz = z0; }
		}
		// Miter the ends outward along the edge so the corner columns of neighbouring panels coincide.
		float ex = bx - ax, ez = bz - az;
		float elen = (float) Math.sqrt(ex * ex + ez * ez);
		if (elen > 1e-6f) {
			ex /= elen;
			ez /= elen;
			ax -= ex * inflatePixels;
			az -= ez * inflatePixels;
			bx += ex * inflatePixels;
			bz += ez * inflatePixels;
		}
		float span = cols > 1 ? 1f / (cols - 1) : 0f;
		for (int i = 0; i < cols; i++) {
			float t = span * i;
			float px = ax + (bx - ax) * t + nx * inflatePixels;
			float py = y1;
			float pz = az + (bz - az) * t + nz * inflatePixels;
			// Column-major matrix: row r of the transform reads m[r], m[4 + r], m[8 + r], m[12 + r].
			outX[i] = m[0] * px + m[4] * py + m[8] * pz + m[12];
			outY[i] = m[1] * px + m[5] * py + m[9] * pz + m[13];
			outZ[i] = m[2] * px + m[6] * py + m[10] * pz + m[14];
		}
		// Local +y (down the body) as a direction: transform without the translation, then normalize. In column-major
		// order local +y is column 1: m[4], m[5], m[6] (same as JOML's transformDirection(0, 1, 0, out)).
		float dx = m[4], dy = m[5], dz = m[6];
		float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len > 1e-6f) {
			outDown3[0] = dx / len;
			outDown3[1] = dy / len;
			outDown3[2] = dz / len;
		} else {
			outDown3[0] = 0;
			outDown3[1] = 1;
			outDown3[2] = 0;
		}
	}

	/** The hem's texture rectangle for that side on a shirt (Minecraft's 64x32 armour layout), as u0,v0,u1,v1
	 * divided by texW/texH, taking the bottom `length` rows (v from 32-length to 32 in layout pixels). Frame 0 only:
	 * if texH is taller than texW/2 the image is an animated strip and only the first texW/2-tall frame is used.
	 *
	 * <p>A cube unwrap puts every side face's u running left to right as seen from outside (checked against
	 * ModelPart.Cube's polygon UVs: front u20..28, left side u28..32, back u32..40, right side u16..20), so u0 is
	 * always the rectangle's smaller u and u0 &lt; u1 here. */
	public static void hemUv(Side side, int texW, int texH, int length, float[] out4) {
		// Armour layout side rectangles in pixels of the 64-wide body band, v20..32.
		float u0 = 0, u1 = 0;
		switch (side) {
			case FRONT -> { u0 = 20; u1 = 28; }
			case BACK -> { u0 = 32; u1 = 40; }
			case LEFT -> { u0 = 28; u1 = 32; }
			case RIGHT -> { u0 = 16; u1 = 20; }
		}
		writeUv(out4, texW, texH, u0, u1, length, false);
	}

	/** The same for a pants cuff (Minecraft's 64x32 leggings layout, leg band u0..16 v20..32): outer side u0..4,
	 * front u4..8, inner side u8..12, back u12..16 for the RIGHT leg. On the LEFT leg the outer/inner sides swap
	 * (its outer side is LEFT) and the model draws the leg mirrored, which reverses u on every face, so the left
	 * leg's rectangles are the right leg's intervals with u0 and u1 swapped (u0 &gt; u1 = mirrored). */
	public static void cuffUv(Side side, boolean leftLeg, int texW, int texH, int length, float[] out4) {
		float u0 = 0, u1 = 0;
		if (leftLeg) {
			switch (side) {
				// Outer side of the left leg is its LEFT face; it wears the right leg's OUTER rectangle, mirrored.
				case LEFT -> { u0 = 0; u1 = 4; }
				case FRONT -> { u0 = 4; u1 = 8; }
				// Inner side of the left leg is its RIGHT face; it wears the right leg's INNER rectangle, mirrored.
				case RIGHT -> { u0 = 8; u1 = 12; }
				case BACK -> { u0 = 12; u1 = 16; }
			}
			writeUv(out4, texW, texH, u0, u1, length, true);
		} else {
			switch (side) {
				case RIGHT -> { u0 = 0; u1 = 4; }
				case FRONT -> { u0 = 4; u1 = 8; }
				case LEFT -> { u0 = 8; u1 = 12; }
				case BACK -> { u0 = 12; u1 = 16; }
			}
			writeUv(out4, texW, texH, u0, u1, length, false);
		}
	}

	/** Turns layout-pixel u bounds and a row count into normalized u0,v0,u1,v1. The rects above are in 64x32 layout
	 * pixels, so every coordinate is scaled by width/64 before dividing by texW/texH: a 128x64 texture then shows the
	 * same part of the layout as 64x32. v takes the bottom `length` layout rows of frame 0, where the frame is texW/2
	 * texture pixels tall when the image is an animated strip (texH &gt; texW/2). mirror swaps the u bounds, so the
	 * rectangle reads u0 &gt; u1. */
	private static void writeUv(float[] out4, int texW, int texH, float u0, float u1, int length, boolean mirror) {
		float scale = texW / 64f;
		float frameH = Math.min(texH, texW / 2f); // frame 0's height in texture pixels (frames are width/2 tall)
		float lo = Math.min(u0, u1) * scale / texW;
		float hi = Math.max(u0, u1) * scale / texW;
		out4[0] = mirror ? hi : lo;
		out4[1] = (frameH - length * scale) / texH;
		out4[2] = mirror ? lo : hi;
		out4[3] = frameH / texH;
	}
}