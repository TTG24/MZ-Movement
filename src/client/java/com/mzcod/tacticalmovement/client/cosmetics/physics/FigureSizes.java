package com.mzcod.tacticalmovement.client.cosmetics.physics;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Each player's female figure size (bust, hips: 0..1), by player UUID: what the figure is drawn with. A player nobody has
 * said anything about is DEFAULT_SIZE (slim-skin players get the figure by default; wide skins never do, see Figure). The
 * server (the Cosmetics plugin, through the dressing room's sliders) sends players' chosen sizes; 0 / 0 means that player
 * turned their figure off. The local player's /tacticaledbg figure command overrides their own size for the session.
 *
 * Written from the network thread and read on the render thread, hence the concurrent map. Pure state, no rendering.
 */
public final class FigureSizes {
	/** The size a slim-skin player's figure has until they choose another. */
	public static final float DEFAULT_SIZE = 0.5F;

	/** A player's chosen sizes (bust, hips), as the server sent them. */
	public record Size(float bust, float hips) {
		public boolean off() {
			return bust <= 0 && hips <= 0;
		}
	}

	private static final Map<UUID, Size> CHOSEN = new ConcurrentHashMap<>();
	/** The local player's command override, or null to use the chosen / default size. */
	private static volatile Size localOverride;
	/** Whether figures are drawn on OTHER players at all (a client option; the local player's own is unaffected). */
	private static volatile boolean showOthers = true;

	private FigureSizes() {
	}

	/** The size to draw this player with: the local override (for the local player), then their chosen size, then the
	 * default. */
	public static Size of(UUID player, boolean local) {
		Size o = localOverride;
		if (local && o != null) {
			return o;
		}
		Size c = player == null ? null : CHOSEN.get(player);
		return c != null ? c : new Size(DEFAULT_SIZE, DEFAULT_SIZE);
	}

	/** Whether this player made a choice (the dressing room's Male / Female: Female = DEFAULT_SIZE, Male = 0 / 0). A
	 * player who chose follows the choice whatever their skin; one who did not gets the figure by skin (slim = female). */
	public static boolean hasChosen(UUID player) {
		return player != null && CHOSEN.containsKey(player);
	}

	/** A size the server sent for this player (clamped to 0..1; NaN counts as the default). */
	public static void setChosen(UUID player, float bust, float hips) {
		if (player == null) {
			return;
		}
		CHOSEN.put(player, new Size(clamp(bust), clamp(hips)));
	}

	/** Forget a player's chosen size (they left, or the server reset it): back to the default. */
	public static void clearChosen(UUID player) {
		if (player != null) {
			CHOSEN.remove(player);
		}
	}

	/** Forget every chosen size (left the server). */
	public static void clearAll() {
		CHOSEN.clear();
	}

	public static void setLocalOverride(Size size) {
		localOverride = size;
	}

	public static Size localOverride() {
		return localOverride;
	}

	public static boolean showOthers() {
		return showOthers;
	}

	public static void setShowOthers(boolean show) {
		showOthers = show;
	}

	private static float clamp(float v) {
		return Float.isFinite(v) ? Math.max(0, Math.min(1, v)) : DEFAULT_SIZE;
	}
}
