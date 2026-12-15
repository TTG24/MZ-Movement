package com.mzcod.tacticalmovement.client.zombie;

import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How far a mesh zombie's jaw drops beyond what its animation does (degrees, ZombieBody.Look.jaw): a slack gape that
 * drifts open and shut while it idles, wide as it claws or bites (its swing), a groan or moan when it makes one
 * (ZombieSounds tells voice() which zombie a sound came from), wider for a scream or screech, and a flinch when it is hurt.
 */
public final class ZombieMouth {
	/** The most the jaw drops on top of the animation. */
	static final float MAX = 34;
	/** Debug (/tacticaledbg zombiefig mouth): every jaw held this open (0..1 of MAX); NaN = as it comes. */
	public static float force = Float.NaN;

	private record Voice(long startNanos, float seconds, float open, float flutter) {
	}

	private static final Map<Integer, Voice> VOICES = new ConcurrentHashMap<>();

	private ZombieMouth() {
	}

	/** A sound came from this zombie: its jaw moves with it for a while (how long and how wide by the sound). */
	public static void voice(int entityId, String sound) {
		float seconds, open, flutter;
		if (sound.contains("scream") || sound.contains("screech")) {
			seconds = 1.4F;
			open = 32;
			flutter = 0.15F;
		} else if (sound.contains("ambient")) {
			seconds = 1.8F;
			open = 14;
			flutter = 0.45F;
		} else if (sound.contains("hurt") || sound.contains("death")) {
			seconds = 0.6F;
			open = 24;
			flutter = 0.2F;
		} else {
			return; // footsteps and the like
		}
		VOICES.put(entityId, new Voice(System.nanoTime(), seconds, open, flutter));
	}

	/** The extra jaw drop (degrees) for this zombie now. */
	public static float degrees(int entityId, LivingEntityRenderState state) {
		if (!Float.isNaN(force)) {
			return force * MAX;
		}
		float t = (float) ((System.nanoTime() % 3_600_000_000_000L) / 1.0E9);
		// slack: hanging a little open, drifting with a slow breath of its own
		float phase = entityId * 1.7F;
		float open = 1.5F + 2.5F * (0.5F + 0.5F * (float) Math.sin(t * 0.9F + phase)) * (0.6F + 0.4F * (float) Math.sin(t * 0.37F + phase * 0.5F));
		// the claw (or a crawler's bite): wide at the height of the swing
		if (state instanceof HumanoidRenderState h && h.swingAnimation > 0) {
			open = Math.max(open, 26 * (float) Math.sin(Math.min(1, h.swingAnimation * 1.3F) * Math.PI));
		}
		Voice v = VOICES.get(entityId);
		if (v != null) {
			float s = (System.nanoTime() - v.startNanos) / 1.0E9F;
			if (s > v.seconds) {
				VOICES.remove(entityId);
			} else {
				// opens fast, holds with a waver (the moan's syllables), closes over the last third
				float env = Math.min(1, s / 0.15F) * Math.min(1, (v.seconds - s) / (v.seconds * 0.35F));
				float waver = 1 - v.flutter * (0.5F + 0.5F * (float) Math.sin(s * 11 + phase));
				open = Math.max(open, v.open * env * waver);
			}
		}
		if (state.hasRedOverlay) {
			open = Math.max(open, 16);
		}
		return Math.min(MAX, open);
	}

	/** Forgets everything (a new world). */
	public static void clear() {
		VOICES.clear();
	}
}
