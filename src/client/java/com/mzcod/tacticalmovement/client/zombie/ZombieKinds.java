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
 * The special zombies (screamer, giant, soldier, denizen: the MinecraftZombies plugin's SpecialZombies). The server marks one with
 * an item in its head slot whose model is mz:special_&lt;kind&gt; (an empty model in the server's pack, so it is never seen);
 * equipment reaches every client by itself, so a zombie that comes into view later is known too. ZombieModel then draws it
 * with mz_&lt;kind&gt;.bbmodel and zombie_&lt;kind&gt;.png, the giant 1.2x as big.
 *
 * Their own animations (the screamer's scream and spit, the denizen's leap) come as ZombieActPayload and play over
 * whatever it is doing.
 *
 * A denizen on a player's head (LatchPayload): ZombieModel draws it there, on that player as they are drawn this frame (the
 * server moves it along with them each tick, which other players would see trail behind), and not at all for the player
 * it is on while they look out of their own eyes: they get the scratch screen effect (ScreenFx) instead.
 */
public final class ZombieKinds {
	public static final String SCREAMER = "screamer", GIANT = "giant", SOLDIER = "soldier", DENIZEN = "denizen";
	private static final String MARK = "special_";

	/** Kinds seen, by entity id: a corpse (its entity gone) keeps the look it had. */
	private static final Map<Integer, String> SEEN = new ConcurrentHashMap<>();

	private record Act(String name, long startNanos) {
	}

	private static final Map<Integer, Act> ACTS = new ConcurrentHashMap<>();
	/** Zombies at MinecraftZombies' bus: "hang" (hanging on at a window), "walk" / "idle" (inside it). */
	private static final Map<Integer, String> BUS = new ConcurrentHashMap<>();
	/** Denizens on a player's head: denizen entity id to player entity id. */
	private static final Map<Integer, Integer> LATCHED = new ConcurrentHashMap<>();

	private ZombieKinds() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ZombieActPayload.TYPE, (p, context) -> {
			if (p.action() == 4) {
				SEEN.put(p.entityId(), DENIZEN); // the server says so (a head marker doesn't always reach the client)
				return;
			}
			// the bus: hanging on at a window, inside it walking or standing, or none of these
			if (p.action() == 5 || p.action() == 13 || p.action() == 14) {
				BUS.put(p.entityId(), p.action() == 5 ? "hang" : p.action() == 13 ? "walk" : "idle");
				return;
			}
			if (p.action() == 6) {
				BUS.remove(p.entityId());
				return;
			}
			if (p.action() == 15) {
				// leaping up onto the bus's roof
				ACTS.put(p.entityId(), new Act("bus_leap", System.nanoTime()));
				return;
			}
			if (p.action() >= 16 && p.action() <= 19) {
				// in over an arena barrier's fence: climbing over it one way or another (16, 18, 19), or a sprinter
				// diving over it (17)
				String act = switch (p.action()) {
					case 17 -> "barrier_vault";
					case 18 -> "barrier_climb_2";
					case 19 -> "barrier_climb_3";
					default -> "barrier_climb_1";
				};
				ACTS.put(p.entityId(), new Act(act, System.nanoTime()));
				return;
			}
			if (p.action() >= 7 && p.action() <= 12) {
				// tearing plank 1..5 off a bus window, or climbing in through it
				ACTS.put(p.entityId(), new Act(p.action() == 12 ? "bus_climb" : "bus_tear_" + (p.action() - 6), System.nanoTime()));
				return;
			}
			String name = p.action() == 1 ? "scream" : p.action() == 2 ? "spit" : p.action() == 3 ? "latch_leap" : null;
			if (name != null) {
				if (p.action() == 3) {
					SEEN.put(p.entityId(), DENIZEN); // only a denizen leaps
				}
				ACTS.put(p.entityId(), new Act(name, System.nanoTime()));
				if (p.action() == 1) {
					com.mzcod.tacticalmovement.client.ScreenFx.scream(p.entityId());
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.mzcod.tacticalmovement.network.LatchPayload.TYPE, (p, context) -> {
			SEEN.put(p.denizenId(), DENIZEN); // only a denizen latches
			if (p.playerId() < 0) {
				LATCHED.remove(p.denizenId());
			} else {
				LATCHED.put(p.denizenId(), p.playerId());
				ACTS.remove(p.denizenId()); // the leap is over
			}
		});
	}

	/** The player the denizen with this entity id is on, or null. */
	public static net.minecraft.world.entity.player.Player latchedTo(int entityId) {
		Integer player = LATCHED.get(entityId);
		Minecraft mc = Minecraft.getInstance();
		if (player == null || mc.level == null) {
			return null;
		}
		Entity e = mc.level.getEntity(player);
		Entity self = mc.level.getEntity(entityId);
		if (!(e instanceof net.minecraft.world.entity.player.Player p) || self == null || self.isRemoved()) {
			if (self == null || self.isRemoved()) {
				LATCHED.remove(entityId); // gone (killed, or out of sight)
			}
			return null;
		}
		return p;
	}

	/** Is a denizen on this player's head? */
	public static boolean latchedOn(Entity player) {
		if (player == null) {
			return false;
		}
		for (Map.Entry<Integer, Integer> e : LATCHED.entrySet()) {
			if (e.getValue() == player.getId() && latchedTo(e.getKey()) == player) {
				return true;
			}
		}
		return false;
	}

	/** What the zombie is doing at the bus ("hang", "walk", "idle"), or null. */
	public static String bus(int entityId) {
		return BUS.get(entityId);
	}

	/** Debug (/tacticaledbg zombiefig kind): every zombie drawn as this kind ("none": an ordinary one); null = as it is. */
	public static String debugKind;

	/** The kind of the zombie with this entity id, or null for an ordinary one. */
	public static String of(int entityId) {
		if (debugKind != null) {
			return debugKind.equals("none") ? null : debugKind;
		}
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
		return kind.equals(SCREAMER) || kind.equals(GIANT) || kind.equals(SOLDIER) || kind.equals(DENIZEN) ? kind : null;
	}

	/** How much bigger the kind is drawn (zombie_specials.SCALE). */
	public static float scale(String kind) {
		return GIANT.equals(kind) ? 1.2F : 1.0F;
	}

	/** An act playing: its animation and how far into it (seconds). */
	public record Playing(String name, float seconds) {
	}

	/** The act the zombie is playing ("scream" / "spit" / "latch_leap" / "bus_tear_N" / "bus_climb"), or null. */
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
		LATCHED.clear();
		BUS.clear();
	}
}
