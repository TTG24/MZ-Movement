package com.mzcod.tacticalmovement.client.cosmetics.physics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mzcod.tacticalmovement.client.ScreenFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Cloaks as real cloth for players in the world: each wearer has a simulated sheet pinned across the top of the back,
 * which trails behind as they move, falls with gravity, is kept off their body and out of full blocks, and blows in the
 * weather and the Ambience plugin's areas. Players drawn anywhere else (the inventory, the dressing room) keep the rigid
 * cloak: a sheet hanging in world space has no meaning in a menu.
 */
public final class ClothCloaks {
	/** /tacticaledbg cloth: off draws every cloak rigid again. */
	public static boolean enabled = true;

	private static final int COLS = 7, ROWS = 10;
	/** Sheet size in blocks; a little wider than the back so it falls over the shoulders. */
	private static final float WIDTH = 0.75F, HEIGHT = 1.1F;
	/** Where the top row is held, in model pixels on the torso: across the top of the back, just behind it. */
	private static final float PIN_Y = 0.5F, PIN_Z = 2.6F, PIN_HALF_WIDTH = 5.5F;
	/** How far the body shapes stand out (pixels), so the cloth rests on the clothes, not in them. */
	private static final float BODY_PAD = 0.8F;
	/** A wearer not drawn for this long starts over, hanging straight (they were out of sight, or teleported). */
	private static final long STALE_NS = 1_000_000_000L;
	/** Not drawn for longer than this: the cloak is laid out again rather than stepped from where it was left. */
	private static final long GAP_NS = 250_000_000L;
	/** And is forgotten after this long. */
	private static final long FORGET_NS = 20_000_000_000L;
	/** Shoulders that jumped this far in one frame (blocks) were teleported: the sheet starts over. */
	private static final float TELEPORT = 3.0F;
	/** The Ambience areas the local player stands in also blow on wearers this near them (blocks). */
	private static final double AREA_REACH = 24.0;

	private static final Map<Integer, Wearer> WEARERS = new HashMap<>();
	private static long lastSweep;

	private static final class Wearer {
		/** Freshly laid out: settle it before the first draw. */
		boolean settle;
		final ClothSim sim = new ClothSim(COLS, ROWS, WIDTH, HEIGHT);
		final ClothWind wind = new ClothWind();
		final ClothWind.Inputs in = new ClothWind.Inputs();
		final ClothColliders colliders = new ClothColliders();
		final float[] ax = new float[COLS], ay = new float[COLS], az = new float[COLS];
		final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
		/** Full blocks stop the cloth (a slab or fence is treated as open air). */
		final ClothColliders.Blocks blocks = (bx, by, bz) -> {
			ClientLevel level = Minecraft.getInstance().level;
			if (level == null) {
				return false;
			}
			probe.set(bx, by, bz);
			return level.getBlockState(probe).isCollisionShapeFullBlock(level, probe);
		};
		/** The sheet's coordinates are relative to this block position, so the floats stay small. */
		double ox, oy, oz;
		boolean placed;
		long lastStep, lastSeen;
	}

	private static final Matrix4f M = new Matrix4f();
	private static final Vector3f V = new Vector3f();

	private ClothCloaks() {
	}

	/**
	 * Draws this player's cloak as cloth, if they are in the world. The pose stack is the player's (its body is posed
	 * already). False when the cloak should be drawn the old way.
	 */
	public static boolean submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, PlayerModel body,
		Identifier texture) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (!enabled || level == null || state.isSpectator) {
			return false;
		}
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		if (!inWorld(poseStack, body, state, cam, M)) {
			return false;
		}

		long now = System.nanoTime();
		Wearer w = WEARERS.computeIfAbsent(state.id, id -> new Wearer());
		// Not drawn for a moment (first person, a menu, looking away): the shoulders have moved on without it, and stepping
		// the old sheet toward them flings it up. Lay it out fresh instead (and settle it, below).
		if (w.placed && now - w.lastSeen > GAP_NS) {
			w.placed = false;
		}
		w.lastSeen = now;
		if (!w.placed || Math.abs(w.ox - state.x) > 64 || Math.abs(w.oy - state.y) > 64 || Math.abs(w.oz - state.z) > 64) {
			w.ox = Math.floor(state.x);
			w.oy = Math.floor(state.y);
			w.oz = Math.floor(state.z);
			w.placed = false;
		}
		float offX = (float) (w.ox - cam.x), offY = (float) (w.oy - cam.y), offZ = (float) (w.oz - cam.z);

		// The shoulders: across the top of the back, from the wearer's left (+x in model space) to their right
		float jump = 0, moveX = 0, moveY = 0, moveZ = 0;
		for (int c = 0; c < COLS; c++) {
			float mx = PIN_HALF_WIDTH - 2 * PIN_HALF_WIDTH * c / (COLS - 1);
			M.transformPosition(mx / 16, PIN_Y / 16, PIN_Z / 16, V);
			float x = V.x - offX, y = V.y - offY, z = V.z - offZ;
			if (w.placed) {
				jump = Math.max(jump, Math.abs(x - w.ax[c]) + Math.abs(y - w.ay[c]) + Math.abs(z - w.az[c]));
				moveX += (x - w.ax[c]) / COLS;
				moveY += (y - w.ay[c]) / COLS;
				moveZ += (z - w.az[c]) / COLS;
			}
			w.ax[c] = x;
			w.ay[c] = y;
			w.az[c] = z;
		}
		if (jump > TELEPORT) {
			w.placed = false;
		}
		if (!w.placed) {
			// hanging down the torso (model +y is down), angled a little back (+z) so it starts clear of the legs and the seat:
			// laid flat against the back, a walking stride kicked it up the moment it appeared
			M.transformDirection(0, 1, 0.35F, V).normalize();
			w.sim.reset(w.ax, w.ay, w.az, V.x, V.y, V.z);
			w.placed = true;
			// settled on the next frame, once the shoulders' speed is known
			w.settle = true;
			w.lastStep = now;
		}

		// Once per frame (a player can be drawn twice in one frame)
		if (now - w.lastStep > 1_000_000L) {
			float dt = Math.min(0.05F, (now - w.lastStep) / 1e9F);
			w.lastStep = now;
			for (int c = 0; c < COLS; c++) {
				w.sim.pin(c, w.ax[c], w.ay[c], w.az[c]);
			}
			bodyShapes(poseStack, body, w, offX, offY, offZ, Figure.active(state.id));
			w.colliders.setBlocks(w.blocks, (float) w.ox, (float) w.oy, (float) w.oz);
			weather(mc, level, state, w, dt);
			if (w.settle) {
				// A fresh sheet hangs straight down the back and still, while the wearer may be walking or running: yanked along
				// by the shoulders it would swing up behind them (switching back from first person flicked it up). So let it fall
				// into place (0.4 s), then give it the shoulders' speed so it moves with them and only trails off gently.
				w.settle = false;
				float vx = moveX / dt, vy = moveY / dt, vz = moveZ / dt;
				for (int k = 0; k < 24; k++) {
					w.sim.step(1 / 60.0F, w.wind, w.colliders);
				}
				w.sim.setVelocity(vx, vy, vz);
			}
			w.sim.step(dt, w.wind, w.colliders);
		}

		// drawX/Y/Z are already where the sheet is at this frame's moment (partial 0 draws them as they are)
		ClothMesh.submit(w.sim, w.sim.drawX, w.sim.drawY, w.sim.drawZ, 0.0F, offX, offY, offZ, new PoseStack(), collector, texture, light,
			OverlayTexture.NO_OVERLAY);
		sweep(now);
		return true;
	}

	/**
	 * Whether the player is drawn in the world (not in a menu, where they are drawn somewhere else entirely), comparing
	 * the torso with where the player really is. Leaves the torso's camera-relative frame in torso.
	 */
	static boolean inWorld(PoseStack poseStack, PlayerModel body, AvatarRenderState state, Vec3 cam, Matrix4f torso) {
		poseStack.pushPose();
		body.root().translateAndRotate(poseStack);
		body.body.translateAndRotate(poseStack);
		torso.set(poseStack.last().pose());
		poseStack.popPose();
		Vector3f v = torso.transformPosition(0, 0, 0, new Vector3f());
		double tx = v.x + cam.x, ty = v.y + cam.y, tz = v.z + cam.z;
		return Math.abs(tx - state.x) <= 1.5 && Math.abs(ty - (state.y + state.boundingBoxHeight * 0.75)) <= 1.5 && Math.abs(tz - state.z) <= 1.5;
	}

	/** The torso, legs and arms as boxes in the sheet's coordinates, posed as the player is drawn this frame. */
	private static void bodyShapes(PoseStack poseStack, PlayerModel body, Wearer w, float offX, float offY, float offZ, boolean figure) {
		bodyShapes(poseStack, body, w.colliders, offX, offY, offZ, BODY_PAD);
		// A wall at the chest the cloak may not cross: without it a fast turn or a jump flipped it over the shoulders to the
		// front. The plane is the front of the torso (the model faces -z), facing back, so the cloak may still hang beside
		// the arms but never in front of the chest.
		poseStack.pushPose();
		body.root().translateAndRotate(poseStack);
		body.body.translateAndRotate(poseStack);
		Matrix4f m = poseStack.last().pose();
		m.transformPosition(0, 6.0F / 16, -2.0F / 16, V);
		float px = V.x - offX, py = V.y - offY, pz = V.z - offZ;
		m.transformDirection(0, 0, 1, V);
		if (figure) {
			// the debug figure's seat stands out of the torso box: the cloak drapes over it
			Figure.cloakColliders(w.colliders, new Matrix4f().translation(-offX, -offY, -offZ).mul(m));
		}
		poseStack.popPose();
		w.colliders.addPlane(px, py, pz, V.x, V.y, V.z);
	}

	/**
	 * The torso, legs and arms as boxes padded by pad pixels. With the mod's bending knees a leg is a thigh and a shin
	 * (each 6 pixels long), so each gets its own box and a bent knee does not push cloth off a straight phantom leg.
	 */
	static void bodyShapes(PoseStack poseStack, PlayerModel body, ClothColliders col, float offX, float offY, float offZ, float pad) {
		col.clear();
		box(poseStack, body, pad, body.body, null, -4, 0, -2, 4, 12, 2, col, offX, offY, offZ);
		leg(poseStack, body, pad, body.leftLeg, "left_shin", col, offX, offY, offZ);
		leg(poseStack, body, pad, body.rightLeg, "right_shin", col, offX, offY, offZ);
		box(poseStack, body, pad, body.leftArm, null, -1, -2, -2, 3, 10, 2, col, offX, offY, offZ);
		box(poseStack, body, pad, body.rightArm, null, -3, -2, -2, 1, 10, 2, col, offX, offY, offZ);
	}

	private static void leg(PoseStack poseStack, PlayerModel body, float pad, ModelPart leg, String shin, ClothColliders col, float offX,
		float offY, float offZ) {
		if (leg.hasChild(shin)) {
			box(poseStack, body, pad, leg, null, -2, 0, -2, 2, 6, 2, col, offX, offY, offZ);
			box(poseStack, body, pad, leg, leg.getChild(shin), -2, 0, -2, 2, 6, 2, col, offX, offY, offZ);
		} else {
			box(poseStack, body, pad, leg, null, -2, 0, -2, 2, 12, 2, col, offX, offY, offZ);
		}
	}

	/** One body part's cube (pixels, in the part's frame; child: a part inside it, or null) as an oriented box, padded. */
	private static void box(PoseStack poseStack, PlayerModel body, float pad, ModelPart part, ModelPart child, float x0, float y0, float z0,
		float x1, float y1, float z1, ClothColliders col, float offX, float offY, float offZ) {
		poseStack.pushPose();
		body.root().translateAndRotate(poseStack);
		part.translateAndRotate(poseStack);
		if (child != null) {
			child.translateAndRotate(poseStack);
		}
		Matrix4f m = poseStack.last().pose();
		m.transformPosition((x0 + x1) / 32, (y0 + y1) / 32, (z0 + z1) / 32, V);
		float cx = V.x - offX, cy = V.y - offY, cz = V.z - offZ;
		// the part's axes, and how long a pixel is along each (the model may be scaled)
		m.transformDirection(1, 0, 0, V);
		float sa = V.length() / 16, ax = V.x, ay = V.y, az = V.z;
		m.transformDirection(0, 1, 0, V);
		float sb = V.length() / 16, bx = V.x, by = V.y, bz = V.z;
		m.transformDirection(0, 0, 1, V);
		float sc = V.length() / 16, cxAxis = V.x, cyAxis = V.y, czAxis = V.z;
		poseStack.popPose();
		float la = sa * 16, lb = sb * 16, lc = sc * 16;
		if (la < 1e-6F || lb < 1e-6F || lc < 1e-6F) {
			return;
		}
		col.addBox(cx, cy, cz, ax / la, ay / la, az / la, bx / lb, by / lb, bz / lb, cxAxis / lc, cyAxis / lc, czAxis / lc,
			((x1 - x0) / 2 + pad) * sa, ((y1 - y0) / 2 + pad) * sb, ((z1 - z0) / 2 + pad) * sc);
	}

	/** What the weather and the Ambience areas do to this wearer's cloak this frame. */
	private static void weather(Minecraft mc, ClientLevel level, AvatarRenderState state, Wearer w, float dt) {
		weather(mc, level, state, w.wind, w.in, dt);
	}

	/** What the weather and the Ambience areas do to cloth on this player this frame. */
	static void weather(Minecraft mc, ClientLevel level, AvatarRenderState state, ClothWind wind, ClothWind.Inputs in, float dt) {
		float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		BlockPos head = BlockPos.containing(state.x, state.y + state.boundingBoxHeight, state.z);
		boolean sky = level.canSeeSky(head);
		in.outdoors = sky ? 1 : 0;
		in.rain = level.isRainingAt(head) ? level.getRainLevel(pt) : 0;
		in.thunder = sky ? level.getThunderLevel(pt) : 0;
		in.inWater = state.isInWater;
		// The server only tells this client about its own player's areas: wearers near them feel the same air
		boolean near = mc.player != null && mc.player.distanceToSqr(state.x, state.y, state.z) < AREA_REACH * AREA_REACH;
		in.snow = near ? ScreenFx.areaDensity(ScreenFx.Fx.SNOW) : 0;
		in.fire = near ? ScreenFx.areaDensity(ScreenFx.Fx.FIRE) : 0;
		in.water = near ? ScreenFx.areaDensity(ScreenFx.Fx.WATER) : 0;
		in.dust = near ? ScreenFx.areaDensity(ScreenFx.Fx.DUST) : 0;
		in.mist = near ? ScreenFx.areaDensity(ScreenFx.Fx.MIST) : 0;
		in.sand = near ? ScreenFx.areaDensity(ScreenFx.Fx.SAND) : 0;
		wind.update(dt, (level.getGameTime() + pt) / 20.0F, in);
	}

	/** Forgets wearers not drawn for a while (they left, or are far away), a few times a minute. */
	private static void sweep(long now) {
		if (now - lastSweep < 5_000_000_000L) {
			return;
		}
		lastSweep = now;
		for (Iterator<Wearer> it = WEARERS.values().iterator(); it.hasNext();) {
			if (now - it.next().lastSeen > FORGET_NS) {
				it.remove();
			}
		}
	}

	/** Drops every sheet (world change, disconnect). */
	public static void clear() {
		WEARERS.clear();
	}
}
