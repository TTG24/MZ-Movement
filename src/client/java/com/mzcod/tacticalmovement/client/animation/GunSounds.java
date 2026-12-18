package com.mzcod.tacticalmovement.client.animation;

import com.mzcod.tacticalmovement.network.GunAnimPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * The gun handling sounds (the guns pack's mzguns:handling.*), played in time with the animations (GunAnim): a magazine
 * out and in, a bolt worked, a thrust-stroke racked, shells pushed in, a break-action or a revolver's cylinder opened and closed.
 * Each is heard where the gun's holder is. Each gun has its own (mzguns:handling.<gun>.<sound>); a pack without them
 * gives the shared ones (mzguns:handling.<sound>).
 */
public final class GunSounds {
	private record Due(int entity, long at, String gun, String sound) {
	}

	private static final List<Due> QUEUE = new ArrayList<>();

	private GunSounds() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(GunSounds::tick);
	}

	/** A shot or reload began (GunAnim's receiver): queue its sounds over its length. */
	static void onAnim(Minecraft mc, GunAnimPayload payload) {
		if (mc.level == null) {
			return;
		}
		Entity e = mc.level.getEntity(payload.entityId());
		if (!(e instanceof LivingEntity holder)) {
			return;
		}
		var stack = holder.getMainHandItem();
		GunAnim.Style style = GunAnim.style(stack);
		if (style == null) {
			return;
		}
		String gunId = GunAnim.gunId(stack);
		GUN.set(gunId);
		float ticks = Math.max(1, payload.ticks());
		if (payload.kind() == GunAnimPayload.SHOT) {
			// working the action between shots
			switch (style) {
				case BOLT -> {
					at(payload.entityId(), ticks * 0.32F, "bolt_open");
					at(payload.entityId(), ticks * 0.8F, "bolt_close");
				}
				case THRUST -> at(payload.entityId(), ticks * 0.35F, "pump");
				default -> {
				}
			}
			return;
		}
		int id = payload.entityId();
		if (payload.kind() == GunAnimPayload.DRINK) {
			return; // (the server plays the drink's sounds, for everyone)
		}
		if (payload.kind() == GunAnimPayload.PICKUP) {
			// looked over, then made ready the way it's worked
			at(id, ticks * 0.3F, "inspect");
			at(id, ticks * 0.7F, switch (style) {
				case BOLT -> "bolt_close";
				case THRUST -> "pump";
				case DOUBLE -> "break_close";
				case REVOLVER -> "cyl_close";
				default -> "charge";
			});
			return;
		}
		switch (GunAnim.reloadStyle(style, gunId) != style ? GunAnim.Style.RIFLE : style) {
			case RIFLE -> {
				if (style == GunAnim.Style.BOLT) {
					// a bolt-action with a magazine (the DSR 50): the magazine changed, then the bolt worked
					at(id, ticks * 0.25F, "mag_out");
					at(id, ticks * 0.7F, "mag_in");
					at(id, ticks * 0.74F, "bolt_open");
					at(id, ticks * 0.92F, "bolt_close");
					break;
				}
				at(id, ticks * 0.25F, "mag_out");
				at(id, ticks * 0.7F, "mag_in");
				if (GunFirstPerson.hasMagazine(gunId)) {
					at(id, ticks * 0.86F, "charge");
				}
			}
			case BOLT -> {
				at(id, ticks * 0.06F, "bolt_open");
				for (float p : new float[] {0.125F, 0.375F, 0.625F, 0.875F}) at(id, ticks * p, "shell");
				at(id, ticks * 0.95F, "bolt_close");
			}
			case THRUST -> {
				for (float p : new float[] {0.125F, 0.375F, 0.625F, 0.875F}) at(id, ticks * p, "shell");
				at(id, ticks * 0.94F, "pump");
			}
			case DOUBLE -> {
				at(id, ticks * 0.05F, "break_open");
				at(id, ticks * 0.25F, "shell");
				at(id, ticks * 0.75F, "shell");
				at(id, ticks * 0.92F, "break_close");
			}
			case REVOLVER -> {
				at(id, ticks * 0.1F, "cyl_open");
				at(id, ticks * 0.42F, "shell");
				at(id, ticks * 0.55F, "shell");
				at(id, ticks * 0.85F, "cyl_close");
			}
			default -> {
				at(id, ticks * 0.25F, "mag_out");
				at(id, ticks * 0.7F, "mag_in");
				if (GunFirstPerson.hasMagazine(gunId) && style != GunAnim.Style.PISTOL) {
					at(id, ticks * 0.86F, "charge");
				}
			}
		}
	}

	/** Drops the handling sounds still waiting in the queue for an entity. Called when its gun is switched away from
	 *  mid-reload, mid-inspect or mid-pickup: the rest of that gun's magazine/bolt/shell work must not be heard on
	 *  whatever is held now. */
	public static void cancel(int entity) {
		QUEUE.removeIf(d -> d.entity == entity);
	}

	/** The I key's inspect: the gun's own (GunInspect): a rattle as it's turned, and its magazine, bolt, cylinder... */
	public static void inspect(int entity) {
		Minecraft mc = Minecraft.getInstance();
		var stack = mc.level != null && mc.level.getEntity(entity) instanceof LivingEntity holder ? holder.getMainHandItem() : null;
		String gunId = stack == null ? null : GunAnim.gunId(stack);
		GunAnim.Style style = stack == null ? null : GunAnim.style(stack);
		GUN.set(gunId);
		float ticks = GunAnim.lookTicks(entity);
		for (GunInspect.Cue cue : GunInspect.cues(gunId, style == null ? GunAnim.Style.RIFLE : style)) {
			at(entity, ticks * cue.at(), cue.sound());
		}
	}

	/** The gun brought up to aim down the sights, or lowered: right now, at this player (only they hear it). The
	 *  zombie-sounds pack's mz:aim_in / mz:aim_out; a pack without them gives the guns pack's rustle of gear
	 *  (mzguns:handling.ads_in / ads_out), so it's never both. */
	static void aim(Minecraft mc, boolean in) {
		if (mc.level == null || mc.player == null) {
			return;
		}
		Identifier mz = Identifier.fromNamespaceAndPath("mz", in ? "aim_in" : "aim_out");
		play(mc, mc.player, mc.getSoundManager().getSoundEvent(mz) != null ? mz : sound(mc, null, in ? "ads_in" : "ads_out"));
	}

	/** The gun's own sound when the pack has it (handling.m1911.mag_out), else the shared one (handling.mag_out). */
	private static Identifier sound(Minecraft mc, String gun, String sound) {
		if (gun != null) {
			Identifier own = Identifier.fromNamespaceAndPath("mzguns", "handling." + gun + "." + sound);
			if (mc.getSoundManager().getSoundEvent(own) != null) {
				return own;
			}
		}
		return Identifier.fromNamespaceAndPath("mzguns", "handling." + sound);
	}

	private static void play(Minecraft mc, Entity e, Identifier sound) {
		SoundEvent ev = SoundEvent.createVariableRangeEvent(sound);
		float pitch = 0.95F + java.util.concurrent.ThreadLocalRandom.current().nextFloat() * 0.1F;
		if (e == mc.player) {
			// Your own gun: in your hands, so it stays with you. (Placed in the world at your body it was a point you turned
			// past while reloading, and it swung from one ear to the other.)
			mc.getSoundManager().play(new net.minecraft.client.resources.sounds.SimpleSoundInstance(ev.location(), SoundSource.PLAYERS, 0.8F,
				pitch, net.minecraft.client.resources.sounds.SoundInstance.createUnseededRandom(), false, 0,
				net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE, 0, 0, 0, true));
			return;
		}
		mc.level.playLocalSound(e.getX(), e.getY() + 1.2, e.getZ(), ev, SoundSource.PLAYERS, 0.8F, pitch, false);
	}

	/** The gun whose sounds at() is queueing (set by whoever queues them, before they do). */
	private static final ThreadLocal<String> GUN = new ThreadLocal<>();

	private static void at(int entity, float ticks, String sound) {
		if (QUEUE.size() > 256) {
			QUEUE.clear();
		}
		QUEUE.add(new Due(entity, System.nanoTime() + (long) (ticks * 50_000_000L), GUN.get(), sound));
	}

	private static void tick(Minecraft mc) {
		if (QUEUE.isEmpty()) {
			return;
		}
		if (mc.level == null) {
			QUEUE.clear();
			return;
		}
		long now = System.nanoTime();
		QUEUE.removeIf(d -> {
			if (d.at > now) {
				return false;
			}
			Entity e = mc.level.getEntity(d.entity);
			if (e != null) {
				play(mc, e, sound(mc, d.gun, d.sound));
			}
			return true;
		});
	}
}
