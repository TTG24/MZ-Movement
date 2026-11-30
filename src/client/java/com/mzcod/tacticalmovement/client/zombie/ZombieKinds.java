package com.mzcod.tacticalmovement.client.zombie;

import com.mzcod.tacticalmovement.network.ZombieActPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The special zombies (screamer, giant, soldier: the MinecraftZombies plugin's SpecialZombies). The server marks one with
 * an item in its head slot whose model is mz:special_&lt;kind&gt; (an empty model in the server's pack, so it is never seen);
 * equipment reaches every client by itself, so a zombie that comes into view later is known too. ZombieModel then draws it
 * with mz_&lt;kind&gt;.bbmodel and zombie_&lt;kind&gt;.png, the giant 1.2x as big.
 *
 * Their own animations (the screamer's scream and spit) come as ZombieActPayload and play over whatever it is doing.
 */
public final class ZombieKinds {
	public static final String SCREAMER = "screamer", GIANT = "giant", SOLDIER = "soldier";
	private static final String MARK = "special_";

	/** Kinds seen, by entity id: a corpse (its entity gone) keeps the look it had. */
	private static final Map<Integer, String> SEEN = new ConcurrentHashMap<>();

	private record Act(String name, long startNanos) {
	}

	private static final Map<Integer, Act> ACTS = new ConcurrentHashMap<>();

	private ZombieKinds() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ZombieActPayload.TYPE, (p, context) -> {
			String name = p.action() == 1 ? "scream" : p.action() == 2 ? "spit" : null;
			if (name != null) {
				ACTS.put(p.entityId(), new Act(name, System.nanoTime()));
				if (p.action() == 1) {
					com.mzcod.tacticalmovement.client.ScreenFx.scream(p.entityId());
				}
			}
		});
	}

	/** The kind of the zombie with this entity id, or null for an ordinary one. */
	public static String of(int entityId) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			Entity e = mc.level.getEntity(entityId);
			if (e instanceof LivingEntity living) {
				String kind = kindOf(living.getItemBySlot(EquipmentSlot.HEAD));
				if (kind != null) {
					SEEN.put(entityId, kind);
					return kind;
				}
			}
		}
		return SEEN.get(entityId);
	}

	private static String kindOf(ItemStack head) {
		if (head == null || head.isEmpty()) {
			return null;
		}
		Identifier model = head.get(DataComponents.ITEM_MODEL);
		if (model == null || !model.getNamespace().equals("mz") || !model.getPath().startsWith(MARK)) {
			return null;
		}
		String kind = model.getPath().substring(MARK.length());
		return kind.equals(SCREAMER) || kind.equals(GIANT) || kind.equals(SOLDIER) ? kind : null;
	}

	/** How much bigger the kind is drawn (zombie_specials.SCALE). */
	public static float scale(String kind) {
		return GIANT.equals(kind) ? 1.2F : 1.0F;
	}

	/** An act playing: its animation and how far into it (seconds). */
	public record Playing(String name, float seconds) {
	}

	/** The act the zombie is playing ("scream" / "spit"), or null. */
	static Playing act(int entityId) {
		Act a = ACTS.get(entityId);
		return a == null ? null : new Playing(a.name, (System.nanoTime() - a.startNanos) / 1.0E9F);
	}

	/** The act has played out. */
	static void done(int entityId) {
		ACTS.remove(entityId);
	}

	/** Forgets everything (a new world). */
	public static void clear() {
		SEEN.clear();
		ACTS.clear();
	}
}
