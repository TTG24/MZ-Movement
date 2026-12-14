package com.mzcod.tacticalmovement.client.cosmetics.physics;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The loose parts of cosmetic shirts and pants (a hem around the waist, cuffs at the ankles) as cloth, for players in the
 * world: each side of the part is a small simulated panel pinned along the bottom edge of the torso or of a shin, with the
 * same physics as the cloaks (gravity, the wearer's movement, the body and full blocks, weather and Ambience areas). Which
 * parts a cosmetic has comes from its item (GarmentCloth). In menus only the garment itself is drawn, as before.
 */
public final class ClothGarments {
	/** /tacticaledbg cloth off turns these off with the cloaks. */
	private static final float BODY_PAD = 0.2F;
	private static final float THICKNESS_PIXELS = 0.5F;
	private static final long STALE_NS = 1_000_000_000L, FORGET_NS = 20_000_000_000L;
	private static final float TELEPORT = 3.0F;

	/** Where a part hangs from: the bottom of the torso, or the bottom of a shin (the leg's, without bending knees). */
	private enum Where { TORSO, LEFT_SHIN, RIGHT_SHIN }

	private static final class Panel {
		final ClothSim sim;
		final GarmentLayout.Side side;
		final Where where;
		final float[] ax, ay, az, down = new float[3], uv = new float[4];
		final int length;
		final float stiffness;
		boolean placed;
		long lastStep;

		Panel(GarmentLayout.Side side, Where where, int cols, float widthPixels, int length, float stiffness) {
			this.side = side;
			this.where = where;
			this.length = length;
			this.stiffness = stiffness;
			sim = new ClothSim(cols, Math.max(2, length + 1), widthPixels / 16.0F, length / 16.0F);
			sim.bendStiffness(stiffness);
			ax = new float[cols];
			ay = new float[cols];
			az = new float[cols];
		}
	}

	/** One player: their panels per worn part (key: the equipment asset and the part's index), and their air. */
	private static final class Wearer {
		final Map<String, Panel[]> panels = new HashMap<>();
		final ClothWind wind = new ClothWind();
		final ClothWind.Inputs in = new ClothWind.Inputs();
		final ClothColliders colliders = new ClothColliders();
		final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
		final ClothColliders.Blocks blocks = (bx, by, bz) -> {
			ClientLevel level = Minecraft.getInstance().level;
			if (level == null) {
				return false;
			}
			probe.set(bx, by, bz);
			return level.getBlockState(probe).isCollisionShapeFullBlock(level, probe);
		};
		double ox, oy, oz;
		boolean placed;
		long lastStep, lastSeen, stepFrame;
		float dt;
	}

	private static final Map<Integer, Wearer> WEARERS = new HashMap<>();
	private static final Map<Identifier, int[]> TEXTURE_SIZE = new HashMap<>();
	private static final Matrix4f TORSO = new Matrix4f(), PART = new Matrix4f();
	private static final float[] M16 = new float[16];
	private static long lastSweep;

	private ClothGarments() {
	}

	/**
	 * Draws the loose parts of the shirt or pants this equipment asset is (if it has any) for a player in the world. The
	 * pose stack is the player's, its body posed already. inflatePixels: how far that garment stands off the skin.
	 */
	public static void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, PlayerModel body,
		ResourceKey<EquipmentAsset> asset, Identifier texture, float inflatePixels) {
		List<GarmentCloth.Part> parts = GarmentCloth.parts(asset);
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (parts.isEmpty() || !ClothCloaks.enabled || level == null || state.isSpectator) {
			return;
		}
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		if (!ClothCloaks.inWorld(poseStack, body, state, cam, TORSO)) {
			return;
		}

		long now = System.nanoTime();
		Wearer w = WEARERS.computeIfAbsent(state.id, id -> new Wearer());
		if (w.placed && now - w.lastSeen > STALE_NS) {
			w.placed = false;
			w.panels.clear();
		}
		w.lastSeen = now;
		if (!w.placed || Math.abs(w.ox - state.x) > 64 || Math.abs(w.oy - state.y) > 64 || Math.abs(w.oz - state.z) > 64) {
			w.ox = Math.floor(state.x);
			w.oy = Math.floor(state.y);
			w.oz = Math.floor(state.z);
			w.placed = true;
			w.panels.values().forEach(ps -> { for (Panel p : ps) p.placed = false; });
		}
		float offX = (float) (w.ox - cam.x), offY = (float) (w.oy - cam.y), offZ = (float) (w.oz - cam.z);

		// The body and the air once per frame for this player (a shirt and pants are drawn one after the other)
		boolean newFrame = now - w.lastStep > 1_000_000L;
		if (newFrame) {
			w.dt = Math.min(0.05F, (now - w.lastStep) / 1e9F);
			w.lastStep = now;
			ClothCloaks.bodyShapes(poseStack, body, w.colliders, offX, offY, offZ, BODY_PAD);
			w.colliders.setBlocks(w.blocks, (float) w.ox, (float) w.oy, (float) w.oz);
			ClothCloaks.weather(mc, level, state, w.wind, w.in, w.dt);
		}

		int[] size = textureSize(mc, texture);
		for (int k = 0; k < parts.size(); k++) {
			GarmentCloth.Part part = parts.get(k);
			Panel[] panels = w.panels.computeIfAbsent(asset.identifier() + "#" + k, key -> build(part));
			for (Panel p : panels) {
				step(poseStack, body, w, p, inflatePixels, offX, offY, offZ, now);
				if (part.type() == GarmentCloth.Type.HEM) {
					GarmentLayout.hemUv(p.side, size[0], size[1], part.length(), p.uv);
				} else {
					GarmentLayout.cuffUv(p.side, p.where == Where.LEFT_SHIN, size[0], size[1], part.length(), p.uv);
				}
				ClothPanelMesh.submit(p.sim, offX, offY, offZ, new PoseStack(), collector, texture, light, OverlayTexture.NO_OVERLAY,
					p.uv[0], p.uv[1], p.uv[2], p.uv[3], false, THICKNESS_PIXELS);
			}
		}
		sweep(now);
	}

	/** The panels of one part: one per side, around the waist (hem) or around each ankle (cuffs). */
	private static Panel[] build(GarmentCloth.Part part) {
		Where[] wheres = part.type() == GarmentCloth.Type.HEM ? new Where[] {Where.TORSO} : new Where[] {Where.LEFT_SHIN, Where.RIGHT_SHIN};
		java.util.List<Panel> out = new java.util.ArrayList<>();
		for (Where where : wheres) {
			float halfX = where == Where.TORSO ? 4 : 2;
			for (GarmentCloth.Side s : part.sides()) {
				GarmentLayout.Side side = GarmentLayout.Side.values()[s.ordinal()];
				int cols = GarmentLayout.cols(side, -halfX, halfX, -2, 2);
				float width = side == GarmentLayout.Side.FRONT || side == GarmentLayout.Side.BACK ? 2 * halfX : 4;
				out.add(new Panel(side, where, cols, width, part.length(), part.stiffness()));
			}
		}
		return out.toArray(new Panel[0]);
	}

	/** Pins the panel's top edge where its part is drawn this frame and steps it (once per frame). */
	private static void step(PoseStack poseStack, PlayerModel body, Wearer w, Panel p, float inflate, float offX, float offY, float offZ,
		long now) {
		float halfX, y1;
		if (p.where == Where.TORSO) {
			PART.set(TORSO);
			halfX = 4;
			y1 = 12;
		} else {
			ModelPart leg = p.where == Where.LEFT_SHIN ? body.leftLeg : body.rightLeg;
			String shin = p.where == Where.LEFT_SHIN ? "left_shin" : "right_shin";
			poseStack.pushPose();
			body.root().translateAndRotate(poseStack);
			leg.translateAndRotate(poseStack);
			if (leg.hasChild(shin)) {
				leg.getChild(shin).translateAndRotate(poseStack);
				y1 = 6;
			} else {
				y1 = 12;
			}
			PART.set(poseStack.last().pose());
			poseStack.popPose();
			halfX = 2;
		}
		// GarmentLayout takes local pixels to world blocks: scale the part's frame by a pixel
		PART.scale(1.0F / 16.0F).get(M16);
		int cols = p.sim.cols;
		// Pinned length pixels up from the garment's bottom edge, so the flap lies over the garment's own bottom rows (the
		// texture it shows) and only lifts off it when it moves; hanging below the garment, cuffs folded on the floor
		GarmentLayout.anchors(M16, -halfX, halfX, y1 - p.length, -2, 2, inflate, p.side, cols, p.ax, p.ay, p.az, p.down);
		float jump = 0;
		for (int c = 0; c < cols; c++) {
			p.ax[c] -= offX;
			p.ay[c] -= offY;
			p.az[c] -= offZ;
			if (p.placed) {
				int i = c; // row 0 holds the pins
				jump = Math.max(jump, Math.abs(p.ax[c] - p.sim.x[i]) + Math.abs(p.ay[c] - p.sim.y[i]) + Math.abs(p.az[c] - p.sim.z[i]));
			}
		}
		if (!p.placed || jump > TELEPORT) {
			p.sim.reset(p.ax, p.ay, p.az, p.down[0], p.down[1], p.down[2]);
			p.placed = true;
			p.lastStep = now;
			return;
		}
		// Once per frame for this panel (the body and the air were updated for the player above)
		if (now - p.lastStep <= 1_000_000L) {
			return;
		}
		float dt = Math.min(0.05F, (now - p.lastStep) / 1e9F);
		p.lastStep = now;
		for (int c = 0; c < cols; c++) {
			p.sim.pin(c, p.ax[c], p.ay[c], p.az[c]);
		}
		p.sim.step(dt, w.wind, w.colliders);
		settle(p, dt);
	}

	/**
	 * Pulls the flap back toward lying flat along the garment (from its pins, down the body), harder the stiffer it is.
	 * Only its top row is pinned, so without this a short hem swung about that hinge like a skirt. Points and their last
	 * positions move together, so this calms the flap without making it bounce.
	 */
	private static void settle(Panel p, float dt) {
		ClothSim sim = p.sim;
		float rate = 4.0F + 26.0F * p.stiffness;
		float k = 1.0F - (float) Math.exp(-rate * dt);
		float spacing = p.length / 16.0F / (sim.rows - 1);
		for (int r = 1; r < sim.rows; r++) {
			for (int c = 0; c < sim.cols; c++) {
				int i = r * sim.cols + c;
				float tx = p.ax[c] + p.down[0] * spacing * r, ty = p.ay[c] + p.down[1] * spacing * r, tz = p.az[c] + p.down[2] * spacing * r;
				float dx = (tx - sim.x[i]) * k, dy = (ty - sim.y[i]) * k, dz = (tz - sim.z[i]) * k;
				sim.x[i] += dx;
				sim.y[i] += dy;
				sim.z[i] += dz;
				sim.px[i] += dx;
				sim.py[i] += dy;
				sim.pz[i] += dz;
			}
		}
	}

	/** A texture's size in pixels (an animated strip is taller), looked up once. */
	private static int[] textureSize(Minecraft mc, Identifier texture) {
		return TEXTURE_SIZE.computeIfAbsent(texture, id -> {
			try {
				var gpu = mc.getTextureManager().getTexture(id).getTexture();
				return new int[] {gpu.getWidth(0), gpu.getHeight(0)};
			} catch (RuntimeException e) {
				return new int[] {64, 32};
			}
		});
	}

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

	/** Drops every panel and cached texture size (cloth off, resource reload). */
	public static void clear() {
		WEARERS.clear();
		TEXTURE_SIZE.clear();
	}
}
