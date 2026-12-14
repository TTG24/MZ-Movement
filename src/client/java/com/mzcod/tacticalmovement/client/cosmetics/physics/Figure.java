package com.mzcod.tacticalmovement.client.cosmetics.physics;

import net.minecraft.client.Minecraft;

/**
 * Debug: a feminine figure for the local player (/tacticaledbg figure <bust> <hips>, or off): a bust and a fuller seat on
 * the torso (FigureShape), soft and bouncing with the body's movement (FigureJiggle). The body is drawn with it by
 * FigureLayer, and shirts and pants (GarmentPhysics) rest on the same shape, so the cloth always drapes over it.
 */
public final class Figure {
	private static boolean on;
	private static float bust, hips;
	private static final FigureJiggle JIGGLE = new FigureJiggle();
	private static long lastUpdate;

	private Figure() {
	}

	public static void set(float bustSize, float hipsSize) {
		bust = Math.max(0, Math.min(1, bustSize));
		hips = Math.max(0, Math.min(1, hipsSize));
		on = bust > 0 || hips > 0;
		JIGGLE.reset();
	}

	public static void off() {
		on = false;
		JIGGLE.reset();
	}

	/** Whether this player (an entity id) has the figure: only the local player, and only while it is on. */
	public static boolean active(int entityId) {
		Minecraft mc = Minecraft.getInstance();
		return on && mc.player != null && mc.player.getId() == entityId;
	}

	/** The soft parts follow the torso: the middle of the chest and its frame, in world space, once per frame. */
	static void update(long now, float px, float py, float pz, float rx, float ry, float rz, float ux, float uy, float uz, float fx, float fy,
		float fz) {
		if (now - lastUpdate <= 1_000_000L) {
			return;
		}
		float dt = lastUpdate == 0 ? 0 : Math.min(0.05F, (now - lastUpdate) / 1e9F);
		lastUpdate = now;
		JIGGLE.update(dt, px, py, pz, rx, ry, rz, ux, uy, uz, fx, fy, fz);
	}

	/** How far the torso surface stands out (pixels) at x across the face and row down it, with this frame's bounce. */
	public static float bump(FigureShape.Face face, float x, float row) {
		return FigureShape.bump(face, x, row, bust, hips, JIGGLE.dx(FigureJiggle.Part.BUST), JIGGLE.dy(FigureJiggle.Part.BUST),
			JIGGLE.lift(FigureJiggle.Part.BUST), JIGGLE.dx(FigureJiggle.Part.SEAT), JIGGLE.dy(FigureJiggle.Part.SEAT),
			JIGGLE.lift(FigureJiggle.Part.SEAT));
	}
}
