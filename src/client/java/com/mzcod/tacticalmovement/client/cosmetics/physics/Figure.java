package com.mzcod.tacticalmovement.client.cosmetics.physics;

import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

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
		version++;
		bust = Math.max(0, Math.min(1, bustSize));
		hips = Math.max(0, Math.min(1, hipsSize));
		on = bust > 0 || hips > 0;
		JIGGLE.reset();
	}

	public static void off() {
		version++;
		on = false;
		JIGGLE.reset();
	}

	/** Whether this player (an entity id) has the figure: only the local player, and only while it is on. */
	public static boolean active(int entityId) {
		Minecraft mc = Minecraft.getInstance();
		return on && mc.player != null && mc.player.getId() == entityId;
	}

	/**
	 * The soft parts follow the torso: the middle of the chest and its frame, in world space, once per frame. walkPos and
	 * walkSpeed are the model's walk animation (the legs' swing and how hard they swing): the torso itself barely moves
	 * while walking, so each step gives its own small bounce and sway.
	 */
	static void update(long now, float px, float py, float pz, float rx, float ry, float rz, float ux, float uy, float uz, float fx, float fy,
		float fz, float walkPos, float walkSpeed) {
		if (now - lastUpdate <= 1_000_000L) {
			return;
		}
		// not drawn for a moment (first person, a menu): the torso has moved on, which is no reason to bounce
		if (lastUpdate != 0 && now - lastUpdate > 250_000_000L) {
			JIGGLE.reset();
			lastUpdate = 0;
		}
		float dt = lastUpdate == 0 ? 0 : Math.min(0.05F, (now - lastUpdate) / 1e9F);
		lastUpdate = now;
		version++;
		JIGGLE.stride(walkPos, walkSpeed);
		JIGGLE.update(dt, px, py, pz, rx, ry, rz, ux, uy, uz, fx, fy, fz);
	}

	/** How far the torso surface stands out (pixels) at x across the face and row down it, with this frame's bounce. */
	public static float bump(FigureShape.Face face, float x, float row) {
		return FigureShape.bump(face, x, row, bust, hips, JIGGLE.dx(FigureJiggle.Part.BUST), JIGGLE.dy(FigureJiggle.Part.BUST),
			JIGGLE.lift(FigureJiggle.Part.BUST), JIGGLE.dx(FigureJiggle.Part.SEAT), JIGGLE.dy(FigureJiggle.Part.SEAT),
			JIGGLE.lift(FigureJiggle.Part.SEAT));
	}

	/** The figure as heights on the torso's surface (FigureSurface), with this frame's bounce: what the torso mesh is
	 * built from. */
	public static final PartMesh.Heights SURFACE = new PartMesh.Heights() {
		@Override
		public float front(float s, float row) {
			return on ? FigureSurface.bust(s, row, bust, JIGGLE.dx(FigureJiggle.Part.BUST), JIGGLE.dy(FigureJiggle.Part.BUST),
				JIGGLE.lift(FigureJiggle.Part.BUST)) : 0;
		}

		@Override
		public float back(float s, float row) {
			return on ? FigureSurface.seat(s, row, hips, JIGGLE.dx(FigureJiggle.Part.SEAT), JIGGLE.dy(FigureJiggle.Part.SEAT),
				JIGGLE.lift(FigureJiggle.Part.SEAT)) : 0;
		}

		@Override
		public int version() {
			return version;
		}
	};
	/** The seat carried on down each leg (FigureSurface.seatOnLeg), with this frame's bounce: what the legs' meshes are
	 * built from, so the seat runs from the lower torso over the top of the thighs with no seam. */
	public static final PartMesh.Heights LEG_R = leg(true), LEG_L = leg(false);
	/** The left leg's heights reflected (s -> -s): a mesh built with them and drawn mirrored is exactly the left leg, for
	 * textures that paint one leg for both (the armour layout, old skins), even while the bounce shifts the seat sideways. */
	public static final PartMesh.Heights LEG_L_MIRRORED = new PartMesh.Heights() {
		@Override
		public float front(float s, float row) {
			return 0;
		}

		@Override
		public float back(float s, float row) {
			return LEG_L.back(-s, row);
		}

		@Override
		public int version() {
			return version;
		}
	};

	private static PartMesh.Heights leg(boolean right) {
		return new PartMesh.Heights() {
			@Override
			public float front(float s, float row) {
				return 0;
			}

			@Override
			public float back(float s, float row) {
				return on ? FigureSurface.seatOnLeg(s, row, right, hips, JIGGLE.dx(FigureJiggle.Part.SEAT), JIGGLE.dy(FigureJiggle.Part.SEAT),
					JIGGLE.lift(FigureJiggle.Part.SEAT)) : 0;
			}

			@Override
			public int version() {
				return version;
			}
		};
	}

	/** Bumped whenever the figure's shape may have changed (each bounce update, a new size): the torso mesh's cache key. */
	private static int version;

	/** Whether the figure is on (bust or hips above 0). */
	public static boolean hasFigure() {
		return on && (bust > 0 || hips > 0);
	}

	private static final float[] TORSO16 = new float[16];
	private static final Matrix4f SCRATCH = new Matrix4f();

	/**
	 * Spheres over the seat so a cloak drapes over it instead of cutting through (FigureColliders). torso: the torso part's
	 * frame in the cloak's coordinates, in model units (1/16 block a pixel). Only the seat: the cloak hangs at the back, and
	 * bust spheres would only fight the chest wall that keeps it there.
	 */
	static void cloakColliders(ClothColliders col, Matrix4f torso) {
		if (!on || hips <= 0) {
			return;
		}
		SCRATCH.set(torso).scale(1.0F / 16).get(TORSO16);
		FigureColliders.add(col, TORSO16, 0, hips, 0, 0, 1, JIGGLE.dx(FigureJiggle.Part.SEAT), JIGGLE.dy(FigureJiggle.Part.SEAT),
			JIGGLE.lift(FigureJiggle.Part.SEAT));
	}
}
