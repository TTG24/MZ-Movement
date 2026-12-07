package com.mzcod.tacticalmovement.client;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FogType;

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
 *
 * The screen effect only knows the distance to the nearest thing at each pixel, which through a window is the glass. So
 * the game's own fog is set to the smoke as well (intoGameFog, FogRendererSmokeMixin): everything is fogged by its own
 * distance as it is drawn, behind glass too, and the effect (its fogv_ files) only adds what the smoke has on top of that.
 * Not under water or lava, blind, or with a shader pack (which ignores the game's fog): there the effect does it all
 * (fog_ files), as before.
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

	/**
	 * The game's fog: from START to REACH times the rung's view distance (tools/screenfx.py and fx_fog.fsh use the same).
	 * REACH is as far as the effect's rolling billows ever push it, so the game's fog is never thicker than the smoke.
	 */
	private static final float START = 0.08F, REACH = 1.15F;
	/** The smoke's colour in fx_fog.fsh (SMOKE), and its billows' average brightness there. */
	private static final float SMOKE_R = 0.42F, SMOKE_G = 0.38F, SMOKE_B = 0.34F, BILLOWS = 0.98F;

	private static final Identifier[] FILES = new Identifier[RUNGS];
	private static final Identifier[] GAME_FOG_FILES = new Identifier[RUNGS];

	/** Whether the game's fog was set to the smoke for the last frame (so the effect's fogv_ files are wanted). */
	private static boolean gameFog;

	/** Iris's isShaderPackInUse, if Iris is there (looked up once). */
	private static boolean irisLooked;
	private static Object irisApi;
	private static java.lang.reflect.Method irisInUse;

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
		gameFog = false;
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

	/** The rung of the ladder to show now (1..RUNGS), or 0 for no smoke. */
	private static int rung() {
		float far = far();
		if (far <= 0) {
			return 0;
		}
		double up = Math.log(LADDER_FAR / far) / Math.log(LADDER_FAR / LADDER_NEAR);
		return Mth.clamp(1 + (int) Math.round(up * (RUNGS - 1)), 1, RUNGS);
	}

	/** A rung's view distance (blocks), as tools/screenfx.py writes it into the file. */
	private static float rungFar(int rung) {
		return LADDER_FAR * (float) Math.pow(LADDER_NEAR / LADDER_FAR, (rung - 1) / (double) (RUNGS - 1));
	}

	/** The fog file to show now, or null for none (ScreenFx). */
	static Identifier file() {
		int rung = rung();
		if (rung <= 0) {
			return null;
		}
		Identifier[] files = gameFog ? GAME_FOG_FILES : FILES;
		if (files[rung - 1] == null) {
			files[rung - 1] = TacticalMovement.id("screenfx/" + (gameFog ? "fogv_" : "fog_") + rung);
		}
		return files[rung - 1];
	}

	/**
	 * Sets the game's fog for this frame to the smoke (FogRendererSmokeMixin, after the game set it up): from START to
	 * REACH times the rung's view distance, in about the smoke's colour, faded in as the effect fades its own in (the
	 * colour's alpha, as smoothstep(0, 0.3, Strength) in fx_fog.fsh). The sky and clouds go into it too.
	 */
	public static void intoGameFog(FogData fog, Camera camera, ClientLevel level) {
		int rung = rung();
		boolean blind = camera.entity() instanceof LivingEntity living
			&& (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
		gameFog = rung > 0 && camera.getFluidInCamera() == FogType.NONE && !blind && !shaderPack();
		if (!gameFog || fog == null) {
			return;
		}
		float end = rungFar(rung) * REACH;
		fog.environmentalStart = end * START;
		fog.environmentalEnd = end;
		fog.skyEnd = Math.min(fog.skyEnd, end);
		fog.cloudEnd = Math.min(fog.cloudEnd, end);

		// How bright it is about, as the effect reads it from the picture: daylight (the game's fog colour, which already
		// darkens at night and in rain) where the sky reaches, a little of the torches' light where it doesn't
		var pos = camera.blockPosition();
		float daylight = 0.299F * fog.color.x() + 0.587F * fog.color.y() + 0.114F * fog.color.z();
		float around = Math.max(daylight * level.getBrightness(LightLayer.SKY, pos) / 15.0F,
			0.45F * level.getBrightness(LightLayer.BLOCK, pos) / 15.0F) * 0.8F;
		float light = Mth.clamp(0.30F + 1.2F * around, 0.15F, 1.0F) * BILLOWS;
		float up = (rung - 1) / (float) (RUNGS - 1);
		float t = Mth.clamp(up / 0.3F, 0, 1);
		fog.color.set(SMOKE_R * light, SMOKE_G * light, SMOKE_B * light, t * t * (3 - 2 * t));
	}

	/**
	 * Whether the sky is left out this frame (LevelRendererSkySmokeMixin): the game's fog is the smoke and the smoke is in
	 * full colour (the rung where intoGameFog's colour reaches full strength). The sky's dome is then all smoke already,
	 * but the sun, moon, stars and the sunrise / sunset glow are drawn without fog, and the screen effect (fogv_ files)
	 * leaves the far pixels to the game's fog: they would show through. Without the sky the background is the fog colour,
	 * the smoke, as it is when blind.
	 */
	public static boolean hidesSky() {
		return gameFog && (rung() - 1) / (float) (RUNGS - 1) >= 0.3F;
	}

	/** Whether an Iris shader pack is on: it draws the world with its own shaders, which leave out the game's fog. */
	private static boolean shaderPack() {
		if (!irisLooked) {
			irisLooked = true;
			if (FabricLoader.getInstance().isModLoaded("iris")) {
				try {
					Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
					irisApi = api.getMethod("getInstance").invoke(null);
					irisInUse = api.getMethod("isShaderPackInUse");
				} catch (ReflectiveOperationException | LinkageError e) {
					TacticalMovement.LOGGER.warn("Couldn't ask Iris whether a shader pack is on; assuming none", e);
				}
			}
		}
		if (irisInUse == null) {
			return false;
		}
		try {
			return (Boolean) irisInUse.invoke(irisApi);
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}
}
