package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * Minimal stand-in for the cloth solver's ClothSim, so ClothWind can be tested on its own before the real solver
 * exists. The real class is written by someone else in src/; never compile this together with that one. Only the
 * nested Forces interface matters here.
 */
public final class ClothSim {
	private ClothSim() {
	}

	public interface Forces {
		float gravityScale();

		float drag();

		float windX();

		float windY();

		float windZ();
	}
}