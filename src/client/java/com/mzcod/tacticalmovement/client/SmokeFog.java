package com.mzcod.tacticalmovement.client;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Thick smoke in the Ambience plugin's fog areas (AreasPayload, through ScreenFx). It is all one screen effect (shaders/post/fx_fog.fsh), so it
 * looks the same with or without a shader pack, which would ignore the game's own fog: it reads how far away each pixel
 * is, so you can only see a few blocks, and it rolls drifting smoke over the whole screen.
 *
 * It is forced: /tacticaledbg screenfx off doesn't clear it, since seeing through it would be an advantage.
 *
 * A post effect's settings are fixed in its file, so tools/screenfx.py writes one file per rung of a ladder of view
 * distances (fog_1, the faintest, to fog_RUNGS, the thickest), and this picks the rung. Coming in, the view closes in from
 * far away down the ladder; going out, it opens up again.
 */
public final class SmokeFog {
	/** The message lapses after this long without another (the server sends one a second). */
	private static final long LAPSE = 3_000_000_000L;
	/** How far you can see at density 0.1, 1 and 10 (blocks); the steps between are even ratios within each part. */
	private static final float FAR_AT_0_1 = 200.0F, FAR_AT_1 = 41.0F, FAR_AT_10 = 5.2F;
	/** The ladder of fog files, as tools/screenfx.py writes it: RUNGS view distances, evenly spaced as ratios. */
	private static final int RUNGS = 201;
	private static final float LADDER_FAR = 512.0F, LADDER_NEAR = 5.2F;
	/** Per tick: about 2 seconds to come in or clear. */
	private static final float FADE = 0.025F;

	private static final Identifier[] FILES = new Identifier[RUNGS];

	/** 0 or the area's density in tenths (1 to 100). */
	private static byte area;
	private static long areaAt;
	private static float forced;
	private static long forcedUntil;

	/** 0 (no smoke) to 1 (all of it). */
	private static float presence;
	/** The density shown, 0.1..10, drifting to the area's when you walk from one into a thicker one. */
	private static float density = 5;

	private SmokeFog() {
	}

	static void register() {
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
		ClientTickEvents.END_CLIENT_TICK.register(SmokeFog::tick);
	}

	/** The fog area the player is in now: 0 or its density in tenths (ScreenFx passes on AreasPayload). */
	static void area(byte tenths) {
		area = tenths;
		areaAt = System.nanoTime();
	}

	/** Shows the fog at this strength (0..1 for density 0..10) for a while: /tacticaledbg screenfx fog. */
	static void force(float strength, float seconds) {
		forced = strength * 10;
		forcedUntil = System.nanoTime() + (long) (seconds * 1.0E9);
	}

	static void reset() {
		area = 0;
		forcedUntil = 0;
		presence = 0;
	}

	private static void tick(Minecraft mc) {
		if (mc.player == null) {
			reset();
			return;
		}
		long now = System.nanoTime();
		float want = now < forcedUntil ? forced : now - areaAt > LAPSE ? 0 : Math.min(10, area / 10.0F);
		if (want > 0) {
			// Coming in from clear air takes the new density at once; between areas it drifts
			density = presence <= 0 ? Math.max(0.1F, want) : density + Mth.clamp(Math.max(0.1F, want) - density, -0.1F, 0.1F);
			presence = Math.min(1, presence + FADE);
		} else {
			presence = Math.max(0, presence - FADE);
		}
	}

	/** How far you can see right now (blocks), or 0 for no smoke. */
	static float far() {
		if (presence <= 0) {
			return 0;
		}
		float p = presence * presence * (3 - 2 * presence);
		float d = Mth.clamp(density, 0.1F, 10);
		float full = d < 1 ? FAR_AT_1 * (float) Math.pow(FAR_AT_0_1 / FAR_AT_1, (1 - d) / 0.9F)
			: FAR_AT_1 * (float) Math.pow(FAR_AT_10 / FAR_AT_1, (d - 1) / 9.0F);
		// eased by 1/distance, so the view closes in steadily rather than all at the end
		return 1.0F / Mth.lerp(p, 1.0F / LADDER_FAR, 1.0F / full);
	}

	/** The fog file to show now, or null for none (ScreenFx). */
	static Identifier file() {
		float far = far();
		if (far <= 0) {
			return null;
		}
		double up = Math.log(LADDER_FAR / far) / Math.log(LADDER_FAR / LADDER_NEAR);
		int rung = Mth.clamp(1 + (int) Math.round(up * (RUNGS - 1)), 1, RUNGS);
		if (FILES[rung - 1] == null) {
			FILES[rung - 1] = TacticalMovement.id("screenfx/fog_" + rung);
		}
		return FILES[rung - 1];
	}
}
