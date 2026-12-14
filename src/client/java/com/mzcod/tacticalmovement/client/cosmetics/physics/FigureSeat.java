package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The debug figure's seat: two round cheeks low on the back that wrap round onto the sides of the hips (FigureLobes.SEAT).
 * Kept as its own entry point for the seat's self-check (tools/cloth-tests/FigureSeatCheck).
 */
public final class FigureSeat {
	private FigureSeat() {
	}

	/**
	 * Where a point ON the torso box surface (x, row, z; pixels, x toward the wearer's right, row down, z toward the back)
	 * goes with the seat, written to out[0..2]. hips 0..1; dx, dy: the cheeks' physics offsets; lift 0.7..1.3. Points the
	 * seat does not reach come back exactly unchanged.
	 */
	public static void displace(float x, float row, float z, float hips, float dx, float dy, float lift, float[] out) {
		out[0] = Float.isFinite(x) ? x : 0f;
		out[1] = Float.isFinite(row) ? row : 0f;
		out[2] = Float.isFinite(z) ? z : 0f;
		FigureLobes.SEAT.add(x, row, z, hips, dx, dy, lift, out);
	}

	/** An upper bound (pixels) on how far displace() can move any point for these sizes. */
	public static float maxReach(float hips) {
		return FigureLobes.SEAT.maxReach(hips);
	}
}
