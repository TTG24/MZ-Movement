package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * Minimal stand-in for the cloth solver's ClothSim, so the colliders can be tested on their own before the real
 * solver exists. The real class is written by someone else in src/; this copy only carries the fields they agree on.
 */
public final class ClothSim {
	public final int cols, rows;
	public final float[] x, y, z;
	public final float[] px, py, pz;

	public ClothSim(int cols, int rows) {
		this.cols = cols;
		this.rows = rows;
		x = new float[cols * rows];
		y = new float[cols * rows];
		z = new float[cols * rows];
		px = new float[cols * rows];
		py = new float[cols * rows];
		pz = new float[cols * rows];
	}

	public interface Collider {
		void collide(ClothSim cloth);
	}
}