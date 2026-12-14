package com.mzcod.tacticalmovement.client;

import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.network.AreasPayload;
import com.mzcod.tacticalmovement.network.SandPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;

/**
 * The screen effects: post-processing shaders (assets/tacticalmovement/shaders/post/fx_*.fsh) over the world, under the
 * HUD.
 *
 * <ul>
 * <li>bile: while you are nauseous (the screamer's spit);</li>
 * <li>scream: a screamer screaming near you, stronger the nearer it is;</li>
 * <li>scratch: a denizen on your head (ZombieKinds.latchedOn): steady while it is there, flaring with each scratch (each
 * time you are hurt);</li>
 * <li>snow, fire, water, dust, mist: standing in one of the Ambience plugin's areas (AreasPayload);</li>
 * <li>sand: a sandstorm area, its density on its own message (SandPayload) because the areas one is full;</li>
 * <li>fog: the smoke of a fog area (SmokeFog, which picks its own file and isn't turned off by the off switch).</li>
 * </ul>
 *
 * This is also the one place that sets the player's post effects, so these and the black-and-white of being downed
 * ({@link #base}) don't overwrite each other.
 */
public final class ScreenFx {
	public enum Fx {
		BILE, SCREAM, SCRATCH, SNOW, FIRE, WATER, DUST, MIST, SAND, FOG;

		private final Identifier[] files = new Identifier[STEPS];

		Fx() {
		}

		/** The post effect file for this strength step (1..STEPS). */
		private Identifier file(int step) {
			if (files[step - 1] == null) {
				files[step - 1] = TacticalMovement.id("screenfx/" + name().toLowerCase(java.util.Locale.ROOT) + "_" + step);
			}
			return files[step - 1];
		}
	}

	/** Strength steps; tools/screenfx.py writes a file for each. */
	private static final int STEPS = 20;
	/** The Ambience areas, in the order the message lists them. */
	private static final Fx[] AREAS = {Fx.SNOW, Fx.FIRE, Fx.WATER, Fx.DUST, Fx.MIST};
	/** The area message lapses after this long without another (the server sends one a second). */
	private static final long AREA_LAPSE = 3_000_000_000L;
	/** The scream reaches full strength this near, and none this far (blocks). */
	private static final float SCREAM_NEAR = 6, SCREAM_FAR = 22;
	/** When the sound hits after the scream starts, and how long it lasts (seconds). */
	private static final float SCREAM_DELAY = 0.35F, SCREAM_LENGTH = 1.7F;

	/** Off when this file is there (/tacticaledbg screenfx off), so the choice is remembered. */
	private static final java.nio.file.Path OFF_MARK = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
		.resolve("mz-movement-screenfx-off");
	private static boolean enabled = true;

	private static final float[] STRENGTH = new float[Fx.values().length];
	/** /tacticaledbg screenfx: shown at this strength until the time, whatever the game says. */
	private static final float[] FORCED = new float[Fx.values().length];
	private static final long[] FORCED_UNTIL = new long[Fx.values().length];

	/** Per area effect, 0 or the density in tenths (1 to 100). */
	private static final byte[] area = new byte[AREAS.length];
	/** The sandstorm's density (SandPayload), 0 or in tenths; the areas message has no room for a seventh. */
	private static byte sand;
	private static long areaAt;
	private static long screamAt;
	private static float screamPower;

	private static List<Identifier> base = List.of();
	private static List<Identifier> applied = List.of();
	private static LocalPlayer appliedTo;

	private ScreenFx() {
	}

	public static void register() {
		enabled = !java.nio.file.Files.exists(OFF_MARK);
		ClientPlayNetworking.registerGlobalReceiver(AreasPayload.TYPE, (p, context) -> {
			area[0] = p.snow();
			area[1] = p.fire();
			area[2] = p.water();
			area[3] = p.dust();
			area[4] = p.mist();
			areaAt = System.nanoTime();
			SmokeFog.area(p.fog());
		});
		ClientPlayNetworking.registerGlobalReceiver(SandPayload.TYPE, (p, context) -> {
			sand = p.sand();
			areaAt = System.nanoTime();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
		ClientTickEvents.END_CLIENT_TICK.register(ScreenFx::tick);
		SmokeFog.register();
	}

	public static void setEnabled(boolean on) {
		enabled = on;
		try {
			if (on) {
				java.nio.file.Files.deleteIfExists(OFF_MARK);
			} else if (!java.nio.file.Files.exists(OFF_MARK)) {
				java.nio.file.Files.createFile(OFF_MARK);
			}
		} catch (java.io.IOException e) {
			TacticalMovement.LOGGER.warn("Could not remember the screen effect setting: {}", e.toString());
		}
	}

	/** The post effects wanted besides these ones (the black-and-white of being downed); empty for none. */
	public static void base(List<Identifier> effects) {
		sync(Minecraft.getInstance());
		base = List.copyOf(effects);
		apply(Minecraft.getInstance());
	}

	/** A screamer started screaming (ZombieActPayload). */
	public static void scream(int entityId) {
		Minecraft mc = Minecraft.getInstance();
		Entity zombie = mc.level == null ? null : mc.level.getEntity(entityId);
		if (zombie == null || mc.player == null) {
			return;
		}
		float far = (float) zombie.distanceTo(mc.player);
		float power = Math.max(0, Math.min(1, (SCREAM_FAR - far) / (SCREAM_FAR - SCREAM_NEAR)));
		if (power > 0) {
			screamPower = power;
			screamAt = System.nanoTime();
		}
	}

	/** Shows one effect at a strength for a while (the debug command). */
	public static void force(Fx fx, float strength, float seconds) {
		FORCED[fx.ordinal()] = strength;
		FORCED_UNTIL[fx.ordinal()] = System.nanoTime() + (long) (seconds * 1.0E9);
		if (fx == Fx.FOG) {
			SmokeFog.force(strength, seconds);
		}
	}

	public static void reset() {
		java.util.Arrays.fill(STRENGTH, 0);
		java.util.Arrays.fill(FORCED_UNTIL, 0);
		java.util.Arrays.fill(area, (byte) 0);
		sand = 0;
		screamAt = 0;
	}

	/** A new player (joined, respawned, changed world) starts with no post effects: nothing asked for carries over. */
	private static void sync(Minecraft mc) {
		if (mc.player != appliedTo) {
			appliedTo = mc.player;
			applied = List.of();
			base = List.of();
		}
	}

	private static void tick(Minecraft mc) {
		sync(mc);
		if (mc.player == null) {
			reset();
			return;
		}
		long now = System.nanoTime();
		for (Fx fx : Fx.values()) {
			int i = fx.ordinal();
			boolean forced = now < FORCED_UNTIL[i];
			float want = forced ? FORCED[i] : enabled ? wanted(mc.player, fx, now) : 0;
			// areas drift in and out; the zombie's attacks hit at once and fade
			boolean attack = fx == Fx.BILE || fx == Fx.SCREAM || fx == Fx.SCRATCH;
			float rate = want > STRENGTH[i] ? (attack ? 0.34F : 0.05F) : (attack ? 0.09F : 0.035F);
			STRENGTH[i] += Math.max(-rate, Math.min(rate, want - STRENGTH[i]));
		}
		apply(mc);
	}

	/** How strong the effect should be right now, 0..1. */
	private static float wanted(LocalPlayer player, Fx fx, long now) {
		switch (fx) {
			case BILE -> {
				MobEffectInstance sick = player.getEffect(MobEffects.NAUSEA);
				// fading over its last two seconds
				return sick == null ? 0 : sick.isInfiniteDuration() ? 1 : Math.min(1, sick.getDuration() / 40.0F);
			}
			case SCREAM -> {
				float t = (now - screamAt) / 1.0E9F - SCREAM_DELAY;
				if (screamAt == 0 || t < 0 || t > SCREAM_LENGTH) {
					return 0;
				}
				// less for players who turned distortion down (Accessibility settings)
				float taste = 0.45F + 0.55F * Minecraft.getInstance().options.screenEffectScale().get().floatValue();
				return screamPower * taste * Math.min(1, (SCREAM_LENGTH - t) / 0.7F);
			}
			case SCRATCH -> {
				if (!com.mzcod.tacticalmovement.client.zombie.ZombieKinds.latchedOn(player)) {
					return 0;
				}
				// 0.4 while it is on you; each scratch (a hurt) flares it to full, fading back over half a second
				return 0.4F + 0.6F * Math.max(0, player.hurtTime) / 10.0F;
			}
			case FOG -> {
				return 0; // SmokeFog picks its own file
			}
			case SAND -> {
				if (now - areaAt > AREA_LAPSE) {
					return 0;
				}
				return density(sand);
			}
			default -> {
				if (now - areaAt > AREA_LAPSE) {
					return 0;
				}
				for (int k = 0; k < AREAS.length; k++) {
					if (AREAS[k] == fx) {
						return density(area[k]);
					}
				}
				return 0;
			}
		}
	}

	/**
	 * The density of the Ambience area of this effect the player stands in, 0 (none, or the message lapsed) to 10, whether
	 * or not the screen effects are on: the cloth's wind reads it (cosmetics.physics).
	 */
	public static float areaDensity(Fx fx) {
		if (System.nanoTime() - areaAt > AREA_LAPSE) {
			return 0;
		}
		if (fx == Fx.SAND) {
			return Math.min(100, Math.max(0, sand)) / 10.0F;
		}
		for (int k = 0; k < AREAS.length; k++) {
			if (AREAS[k] == fx) {
				return Math.min(100, Math.max(0, area[k])) / 10.0F;
			}
		}
		return 0;
	}

	/** An area effect's strength at a density in tenths: below density 1 it fades out toward nothing. */
	private static float density(byte tenths) {
		return tenths <= 0 ? 0 : tenths < 10 ? 0.415F * tenths / 10.0F : 0.35F + 0.65F * Math.min(100, tenths) / 100.0F;
	}

	private static void apply(Minecraft mc) {
		if (mc.player == null) {
			return;
		}
		List<Identifier> want = new ArrayList<>(4);
		// the smoke under everything, then the areas, then what a zombie did to you, then being downed over all of it
		Identifier smoke = SmokeFog.file();
		if (smoke != null) {
			want.add(smoke);
		}
		for (Fx fx : AREAS) {
			add(want, fx);
		}
		add(want, Fx.SAND);
		add(want, Fx.SCREAM);
		add(want, Fx.BILE);
		add(want, Fx.SCRATCH);
		want.addAll(base);
		if (!want.equals(applied)) {
			applied = want;
			mc.player.setActivePostEffects(want);
		}
	}

	private static void add(List<Identifier> to, Fx fx) {
		int step = Math.round(Math.max(0, Math.min(1, STRENGTH[fx.ordinal()])) * STEPS);
		if (step > 0) {
			to.add(fx.file(step));
		}
	}
}
