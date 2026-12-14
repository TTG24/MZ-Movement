package com.mzcod.tacticalmovement.client.cosmetics.physics;

/** Stand-in for the real ClothSim so the SkinClothB self-check compiles and runs without Minecraft on the class
 * path. Only the Forces interface matters here. Never touches src/.../physics/ClothSim.java. */
public final class ClothSim {
	public interface Forces {
		float gravityScale();

		float drag();

		float windX();

		float windY();

		float windZ();
	}
}