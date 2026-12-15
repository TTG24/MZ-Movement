package com.mzcod.tacticalmovement.client.cosmetics.physics;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * The female figure: a bust and a fuller seat on the torso (FigureSurface), soft and bouncing with the body's movement
 * (FigureJiggle). Who gets one is decided in one place, sizeFor: a player's dressing-room choice (Male / Female) if they
 * made one, else their skin (slim = the figure at 0.5, wide = the normal body). Each such player has its own Shape (size, bounce, heights), keyed by entity id, made on
 * first draw and forgotten a few seconds after it was last drawn. The body is drawn with it by BodyRig's meshes (PlayerRig
 * passes the Shape as the torso's heights), FigureLayer keeps its bounce running, and shirts, pants (GarmentPhysics) and
 * cloaks (ClothCloaks) rest on the same shape.
 *
 * A figure player is also drawn with joined limbs and the human profile (BodyRig.joinLimbs / humanBody, set per draw by
 * PlayerRig); forceJoints / forceHuman (the /tacticaledbg joints|human commands) override that for everyone.
 *
 * Render thread only.
 */
public final class Figure {
	/** Forgotten this long after a player was last drawn (left, unloaded, out of sight). */
	private static final long FORGET_NS = 5_000_000_000L;
	private static final Map<Integer, Shape> SHAPES = new HashMap<>();
	private static long lastSweep;

	/** Joined limbs for everyone (TRUE), no one (FALSE), or only figure players (null: the default). */
	public static Boolean forceJoints;
	/** The human profile for everyone (TRUE), no one (FALSE), or only figure players (null: the default). */
	public static Boolean forceHuman;

	private Figure() {
	}

	/**
	 * The ONE rule for who has the female figure, and at what size (null: the normal body). Anything that must agree with
	 * the third-person body (first-person arms, menus) asks this.
	 *  - other players while figures on others are switched off (/mzfigure others off): no one;
	 *  - the local player's /tacticaledbg figure override, whatever the skin (0 / 0 = off);
	 *  - a player who chose in the dressing room (FigureSizes.hasChosen): Female = the figure, Male = none, whatever the skin;
	 *  - otherwise by skin: slim (Alex-style) = the figure at FigureSizes.DEFAULT_SIZE, wide (Steve-style) = none.
	 */
	public static FigureSizes.Size sizeFor(UUID player, boolean slim, boolean local) {
		if (!local && !FigureSizes.showOthers()) {
			return null;
		}
		FigureSizes.Size size;
		if (local && FigureSizes.localOverride() != null) {
			size = FigureSizes.localOverride();
		} else if (FigureSizes.hasChosen(player)) {
			size = FigureSizes.of(player, false);
		} else if (slim) {
			size = DEFAULT;
		} else {
			return null;
		}
		return size == null || size.off() ? null : size;
	}

	/** Whether this player has the female figure (sizeFor). */
	public static boolean isFigurePlayer(UUID player, boolean slim, boolean local) {
		return sizeFor(player, slim, local) != null;
	}

	private static final FigureSizes.Size DEFAULT = new FigureSizes.Size(FigureSizes.DEFAULT_SIZE, FigureSizes.DEFAULT_SIZE);

	/** This avatar's figure (sizeFor decides), or null when it has none. */
	public static Shape of(AvatarRenderState state) {
		if (state == null) {
			return null;
		}
		Minecraft mc = Minecraft.getInstance();
		// the dressing room's character (FigurePose.ID) is the local player too: it shows their Body pick live
		boolean preview = state.id == com.mzcod.tacticalmovement.client.cosmetics.FigurePose.ID && mc.player != null;
		boolean local = mc.player != null && (mc.player.getId() == state.id || preview);
		if (!local && !FigureSizes.showOthers()) {
			return null;
		}
		long now = System.nanoTime();
		sweep(now);
		Shape s = SHAPES.get(state.id);
		UUID uuid = preview ? mc.player.getUUID() : s != null && s.uuid != null ? s.uuid : uuid(mc, state.id);
		boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		FigureSizes.Size size = sizeFor(uuid, slim, local);
		if (size == null) {
			return null;
		}
		if (s == null) {
			s = new Shape();
			SHAPES.put(state.id, s);
		}
		s.uuid = uuid;
		s.seen = now;
		s.resize(size.bust(), size.hips());
		return s;
	}

	/** Whether this avatar has the figure. */
	public static boolean active(AvatarRenderState state) {
		return of(state) != null;
	}

	/** Whether a player with this figure (null: none) is drawn with joined limbs. */
	public static boolean joins(Shape figure) {
		Boolean f = forceJoints;
		return f != null ? f : figure != null;
	}

	/** Whether a player with this figure (null: none) is drawn with the human profile. */
	public static boolean human(Shape figure) {
		Boolean f = forceHuman;
		return f != null ? f : figure != null;
	}

	/** Forget every figure (their bounce starts over). */
	public static void clear() {
		SHAPES.clear();
	}

	private static UUID uuid(Minecraft mc, int id) {
		if (mc.player != null && mc.player.getId() == id) {
			return mc.player.getUUID();
		}
		Entity e = mc.level == null ? null : mc.level.getEntity(id);
		return e == null ? null : e.getUUID();
	}

	private static void sweep(long now) {
		if (now - lastSweep < 1_000_000_000L) {
			return;
		}
		lastSweep = now;
		for (Iterator<Shape> it = SHAPES.values().iterator(); it.hasNext();) {
			if (now - it.next().seen > FORGET_NS) {
				it.remove();
			}
		}
	}

	/**
	 * One player's figure. As PartMesh.Heights it is the torso's surface (what the torso mesh is built from, with this
	 * frame's bounce); legR / legL / legLMirrored are the same player's legs, so a mesh is never built from one player's
	 * torso and another's legs.
	 */
	public static final class Shape implements PartMesh.Heights {
		private float bust = -1, hips = -1;
		private final FigureJiggle jiggle = new FigureJiggle();
		private long lastUpdate;
		/** Bumped whenever the shape may have changed (each bounce update, a new size): the meshes' cache key. */
		private int version;
		private UUID uuid;
		private long seen;

		/** The seat carried on down each leg (FigureSurface.seatOnLeg), with this frame's bounce: what the legs' meshes are
		 * built from, so the seat runs from the lower torso over the top of the thighs with no seam. */
		public final PartMesh.Heights legR = leg(true), legL = leg(false);
		/** The left leg's heights reflected (s -> -s): a mesh built with them and drawn mirrored is exactly the left leg,
		 * for textures that paint one leg for both (the armour layout, old skins), even while the bounce shifts the seat. */
		public final PartMesh.Heights legLMirrored = new PartMesh.Heights() {
			@Override
			public float front(float s, float row) {
				return 0;
			}

			@Override
			public float back(float s, float row) {
				return legL.back(-s, row);
			}

			@Override
			public boolean shifts() {
				return true;
			}

			@Override
			public void shift(float s, float row, boolean front, float[] out) {
				legL.shift(-s, row, front, out);
				out[0] = -out[0];
			}

			@Override
			public int version() {
				return version;
			}
		};

		private Shape() {
		}

		private void resize(float b, float h) {
			if (b != bust || h != hips) {
				bust = b;
				hips = h;
				version++;
				jiggle.reset();
				builtValid = false;
			}
		}

		/**
		 * The bounce as the meshes were last built from it (lift, then dx, dy, of the bust and of the seat). The version is only
		 * bumped (and the meshes rebuilt) once the bounce has moved further than SETTLED from it: a bounce dying away (and the
		 * springs never stop exactly) or a player standing still then costs no rebuild a frame, for a change of a ten
		 * thousandth of a pixel.
		 */
		private final float[] built = new float[6];
		private boolean builtValid;
		/** How far (pixels) the bounce may move the surface before the meshes are rebuilt. */
		private static final float SETTLED = 1e-4F;

		private boolean bounceMoved() {
			FigureJiggle j = jiggle;
			float bl = j.lift(FigureJiggle.Part.BUST), sl = j.lift(FigureJiggle.Part.SEAT);
			float bx = j.dx(FigureJiggle.Part.BUST), by = j.dy(FigureJiggle.Part.BUST), sx = j.dx(FigureJiggle.Part.SEAT), sy = j.dy(FigureJiggle.Part.SEAT);
			// a lift scales a height of at most FigureSurface.maxHeight() pixels; an offset moves the skin by itself at most
			float lt = SETTLED / FigureSurface.maxHeight();
			if (builtValid && Math.abs(bl - built[0]) <= lt && Math.abs(sl - built[3]) <= lt && Math.abs(bx - built[1]) <= SETTLED
				&& Math.abs(by - built[2]) <= SETTLED && Math.abs(sx - built[4]) <= SETTLED && Math.abs(sy - built[5]) <= SETTLED) {
				return false;
			}
			built[0] = bl;
			built[1] = bx;
			built[2] = by;
			built[3] = sl;
			built[4] = sx;
			built[5] = sy;
			builtValid = true;
			return true;
		}

		public float bust() {
			return bust;
		}

		public float hips() {
			return hips;
		}

		/**
		 * The soft parts follow the torso: the middle of the chest and its frame, in world space, once per frame. walkPos
		 * and walkSpeed are the model's walk animation (the legs' swing and how hard they swing): the torso itself barely
		 * moves while walking, so each step gives its own small bounce and sway.
		 */
		void update(long now, float px, float py, float pz, float rx, float ry, float rz, float ux, float uy, float uz, float fx, float fy,
			float fz, float walkPos, float walkSpeed) {
			if (now - lastUpdate <= 1_000_000L) {
				return;
			}
			// not drawn for a moment (first person, a menu): the torso has moved on, which is no reason to bounce
			if (lastUpdate != 0 && now - lastUpdate > 250_000_000L) {
				jiggle.reset();
				lastUpdate = 0;
			}
			float dt = lastUpdate == 0 ? 0 : Math.min(0.05F, (now - lastUpdate) / 1e9F);
			lastUpdate = now;
			jiggle.stride(walkPos, walkSpeed);
			jiggle.update(dt, px, py, pz, rx, ry, rz, ux, uy, uz, fx, fy, fz);
			if (bounceMoved()) {
				version++;
			}
		}

		// The shape stays at rest (only its lift: how full it is) and the bounce moves the skin itself (shift): the soft
		// part and the skin over and round it bounce together, texture and all.
		@Override
		public float front(float s, float row) {
			return FigureSurface.bust(s, row, bust, 0, 0, jiggle.lift(FigureJiggle.Part.BUST));
		}

		@Override
		public float back(float s, float row) {
			return FigureSurface.seat(s, row, hips, 0, 0, jiggle.lift(FigureJiggle.Part.SEAT));
		}

		@Override
		public boolean shifts() {
			return true;
		}

		@Override
		public void shift(float s, float row, boolean front, float[] out) {
			if (front) {
				FigureSurface.bustShift(s, row, bust, jiggle.dx(FigureJiggle.Part.BUST), jiggle.dy(FigureJiggle.Part.BUST), out);
			} else {
				FigureSurface.seatShift(s, row, hips, jiggle.dx(FigureJiggle.Part.SEAT), jiggle.dy(FigureJiggle.Part.SEAT), out);
			}
		}

		@Override
		public int version() {
			return version;
		}

		private PartMesh.Heights leg(boolean right) {
			return new PartMesh.Heights() {
				@Override
				public float front(float s, float row) {
					return 0;
				}

				@Override
				public float back(float s, float row) {
					return FigureSurface.seatOnLeg(s, row, right, hips, 0, 0, jiggle.lift(FigureJiggle.Part.SEAT));
				}

				@Override
				public boolean shifts() {
					return true;
				}

				@Override
				public void shift(float s, float row, boolean front, float[] out) {
					if (front) {
						out[0] = 0;
						out[1] = 0;
					} else {
						FigureSurface.seatShiftOnLeg(s, row, right, hips, jiggle.dx(FigureJiggle.Part.SEAT), jiggle.dy(FigureJiggle.Part.SEAT),
							out);
					}
				}

				@Override
				public int version() {
					return version;
				}
			};
		}

		/**
		 * Spheres over the seat so a cloak drapes over it instead of cutting through (FigureColliders). torso: the torso
		 * part's frame in the cloak's coordinates, in model units (1/16 block a pixel). Only the seat: the cloak hangs at the
		 * back, and bust spheres would only fight the chest wall that keeps it there.
		 */
		void cloakColliders(ClothColliders col, Matrix4f torso) {
			if (hips <= 0) {
				return;
			}
			SCRATCH.set(torso).scale(1.0F / 16).get(TORSO16);
			FigureColliders.add(col, TORSO16, 0, hips, 0, 0, 1, jiggle.dx(FigureJiggle.Part.SEAT), jiggle.dy(FigureJiggle.Part.SEAT),
				jiggle.lift(FigureJiggle.Part.SEAT));
		}
	}

	private static final float[] TORSO16 = new float[16];
	private static final Matrix4f SCRATCH = new Matrix4f();
}
