package com.mzcod.tacticalmovement.client.zombie;

import com.mzcod.tacticalmovement.network.BurnPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zombies set alight by the Nuke (BurnPayload): ZombieModel plays their burn_N animation (crawl_burn for a crawler) until
 * the server kills them, and chars them as they burn: the skin goes black over {@link #CHAR_NANOS}, and the body left
 * behind (Corpses, drawn under the same entity id) stays charred.
 */
public final class ZombieBurn {
	private record Burn(int variant, long until) {
	}

	/** How long it takes to char all the way. */
	private static final long CHAR_NANOS = 1_600_000_000L;
	/** How black it gets (0..1). */
	private static final float MAX_CHAR = 0.82F;
	/** Charred bodies are forgotten after this long (they are gone by then). */
	private static final long FORGET_NANOS = 600_000_000_000L;

	private static final Map<Integer, Burn> BURNING = new ConcurrentHashMap<>();
	/** When each zombie caught fire, by entity id (its body keeps the id: Corpses' source). */
	private static final Map<Integer, Long> CAUGHT = new ConcurrentHashMap<>();

	private ZombieBurn() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(BurnPayload.TYPE, (p, context) -> {
			long now = System.nanoTime();
			BURNING.put(p.entityId(), new Burn(Math.max(1, Math.min(3, p.variant())), now + (p.ticks() + 6) * 50_000_000L));
			CAUGHT.put(p.entityId(), now);
			CAUGHT.values().removeIf(t -> now - t > FORGET_NANOS);
		});
	}

	/** The burn animation (1-3) the zombie is playing, or 0. */
	public static int variant(int entityId) {
		Burn b = BURNING.get(entityId);
		if (b == null) {
			return 0;
		}
		if (System.nanoTime() > b.until) {
			BURNING.remove(entityId);
			return 0;
		}
		return b.variant;
	}

	/** How charred the zombie (or its body) is: 0 (not at all) to MAX_CHAR. */
	public static float charred(int entityId) {
		Long t = CAUGHT.get(entityId);
		if (t == null) {
			return 0;
		}
		float k = Math.min(1, (System.nanoTime() - t) / (float) CHAR_NANOS);
		return k * k * (3 - 2 * k) * MAX_CHAR;
	}

	/** Forgets everything (a new world). */
	public static void clear() {
		BURNING.clear();
		CAUGHT.clear();
	}
}
