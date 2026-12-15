package com.mzcod.tacticalmovement.client.zombie;

/**
 * The mesh zombie's skin shading (ZombieBody), worked out once per mesh point as its vertex colour (the texture times
 * this, then Minecraft's own entity light over it):
 *  - soft light as on the player figure's skin: the normal drawn is leaned WRAP toward the light from above, so the light
 *    wraps round the curves instead of falling off hard;
 *  - the side turned from the light goes colder rather than warmer (red dimmed most, blue least): dead skin;
 *  - creases darkened, a cheap ambient occlusion from the point's place on its part: under the arms and down the inside
 *    of the arms, between the legs and in the hip's crease, the elbow's and the back of the knee, round the eye sockets,
 *    at the mouth line and under the chin.
 * Pure Java; positions are the part mesh's own (texture pixels: x across, + the right limb's outside; row down; z back).
 */
public final class ZombieShading {
	/** How far the drawn normal leans toward up (the player figure's skin: 0.35). */
	public static final float WRAP = 0.3F;
	/** Shadowed side: how much red, green and blue are dimmed (cold), and all of it a little darker than living skin. */
	static final float COLD_R = 0.24F, COLD_G = 0.12F, COLD_B = 0.03F, UNDEAD = 0.95F;
	/** Minecraft's two entity light directions (as BodyRig's soft skin uses them). */
	private static final float[] L0 = unit(0.2F, 1F, -0.7F), L1 = unit(-0.2F, 1F, 0.7F);
	/** Debug: creases and cold shadows off (plain white), to compare. */
	public static boolean enabled = true;

	private ZombieShading() {
	}

	/** The vertex colour (ARGB) of a point of a part: local place (x, row, z), local normal, model-space unit normal w. */
	static int color(int part, float x, float row, float z, float nx, float ny, float nz, float wx, float wy, float wz) {
		if (!enabled) {
			return 0xFFFFFFFF;
		}
		float lit = 0.6F * (Math.max(0, wx * L0[0] + wy * L0[1] + wz * L0[2]) + Math.max(0, wx * L1[0] + wy * L1[1] + wz * L1[2])) + 0.4F;
		float shade = 1 - Math.min(1, lit);
		float ao = UNDEAD * crease(part, x, row, z, ny);
		float r = ao * (1 - COLD_R * shade), g = ao * (1 - COLD_G * shade), b = ao * (1 - COLD_B * shade);
		return 0xFF000000 | channel(r) << 16 | channel(g) << 8 | channel(b);
	}

	/** How much of the light reaches a point in a crease (1: none of it shut out). */
	static float crease(int part, float x, float row, float z, float ny) {
		float k = 1;
		float ax = Math.abs(x);
		switch (part) {
			case ZombieBody.TORSO -> {
				float side = ZombieBody.smooth(ax - 3);
				k *= 1 - 0.3F * side * ZombieBody.bell(row, 3.5F, 4.5F);
				if (row < 1) {
					k *= 1 - 0.15F * (1 - row) * (1 - ZombieBody.smooth(ax - 2.5F));
				}
				if (row > 10.5F) {
					k *= 1 - 0.28F * ZombieBody.smooth((row - 10.5F) / 1.5F) * (1 - ZombieBody.smooth(ax - 0.8F));
				}
				if (z < -1.4F) {
					k *= 1 - 0.1F * ZombieBody.bell(row, 8.5F, 2.2F); // the sunken belly
				}
			}
			case ZombieBody.ARM -> {
				float inner = ZombieBody.smooth(-x - 1);
				k *= 1 - 0.32F * inner * (1 - ZombieBody.smooth(row / 5));
				if (z < -1) {
					k *= 1 - 0.16F * ZombieBody.bell(row, 6, 1.6F);
				}
			}
			case ZombieBody.LEG -> {
				float inner = ZombieBody.smooth(-x - 1);
				k *= 1 - 0.26F * inner * (1 - 0.6F * ZombieBody.smooth(row / 10));
				if (row < 1.5F && z < 0) {
					k *= 1 - 0.16F * (1 - row / 1.5F);
				}
				if (z > 1) {
					k *= 1 - 0.2F * ZombieBody.bell(row, 6, 1.6F);
				}
			}
			case ZombieBody.SKULL -> {
				if (z < -3.2F) {
					k *= 1 - 0.24F * ZombieBody.bell(row, 2.6F, 1.3F) * ZombieBody.bell(ax, 1.6F, 1.7F); // the eye sockets
				}
				if (row > 4.8F) {
					k *= 1 - 0.14F * ZombieBody.smooth((row - 4.8F) / 0.7F);
				}
			}
			case ZombieBody.JAW -> {
				if (row < 6.1F) {
					k *= 1 - 0.14F * (1 - ZombieBody.smooth((row - ZombieBody.MOUTH_ROW) / 0.6F));
				}
				if (ny > 0.5F) {
					k *= 0.72F; // under the chin
				}
			}
			case ZombieBody.CHEEK -> k *= 0.72F;
			default -> {
			}
		}
		return k;
	}

	private static int channel(float v) {
		return Math.max(0, Math.min(255, Math.round(v * 255)));
	}

	private static float[] unit(float x, float y, float z) {
		float l = (float) Math.sqrt(x * x + y * y + z * z);
		return new float[] {x / l, y / l, z / l};
	}
}
