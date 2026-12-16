package com.mzcod.tacticalmovement.client.wounds;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.network.ImpactPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Marks left on blocks: bullet holes, knife cuts and the Ray Gun's scorch (red from the Pack-a-Punched one), each drawn to suit what it is on (stone chips,
 * wood splinters, metal dents, glass cracks...). They lie flat on the side that was hit, trimmed to it (a slab's, a
 * stair's), fade after a while, and go at once if the block changes.
 */
public final class BlockMarks {
	private static final int MAX = 300;
	/** Ticks a mark stays, the last of them fading. */
	private static final int LIFE = 20 * 90, FADE = 100;
	private static final Random RANDOM = new Random();

	/** One mark: its outline on the face ({x, y, z, u, v} each, in the world), and what it is on. */
	private static final class Mark {
		BlockPos pos;
		BlockState state;
		Direction face;
		Identifier texture;
		double[][] corners;
		int age;
	}

	private static final ArrayDeque<Mark> MARKS = new ArrayDeque<>();
	private static ClientLevel world;
	private static int counter;

	private BlockMarks() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ImpactPayload.TYPE, (payload, context) -> add(context.client(), payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level != world) {
				MARKS.clear();
				world = mc.level;
			}
			if (world == null || mc.isPaused()) {
				return;
			}
			for (Iterator<Mark> it = MARKS.iterator(); it.hasNext();) {
				Mark m = it.next();
				if (++m.age >= LIFE || world.getBlockState(m.pos) != m.state) {
					it.remove();
				}
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
			Minecraft mc = Minecraft.getInstance();
			if (MARKS.isEmpty() || mc.level == null) {
				return;
			}
			Vec3 cam = mc.gameRenderer.mainCamera().position();
			PoseStack ps = ctx.poseStack();
			ps.pushPose();
			ps.translate(-cam.x, -cam.y, -cam.z);
			List<Mark> snapshot = new ArrayList<>(MARKS);
			Set<Identifier> textures = new HashSet<>();
			for (Mark m : snapshot) {
				textures.add(m.texture);
			}
			ClientLevel level = mc.level;
			// one batch per texture in use
			for (Identifier texture : textures) {
				ctx.submitNodeCollector().submitCustomGeometry(ps, RenderTypes.entityTranslucent(texture),
					(pose, vc) -> draw(level, snapshot, texture, pose, vc));
			}
			ps.popPose();
		});
	}

	/** How many marks there are (for tests). */
	public static int count() {
		return MARKS.size();
	}

	static void add(Minecraft mc, ImpactPayload hit) {
		ClientLevel level = mc.level;
		if (level == null || hit.face() < 0 || hit.face() > 5) {
			return;
		}
		BlockPos pos = new BlockPos(hit.blockX(), hit.blockY(), hit.blockZ());
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return;
		}
		if (level != world) {
			MARKS.clear();
			world = level;
		}
		Direction face = Direction.values()[hit.face()]; // (the order the server sends: down, up, north, south, west, east)
		Vec3 at = new Vec3(hit.x(), hit.y(), hit.z());
		String material = material(state);
		// (the Ray Gun's scorch: green, or red from the Pack-a-Punched one)
		boolean red = hit.kind() == ImpactPayload.SCORCH_RED;
		boolean knife = hit.kind() == ImpactPayload.KNIFE, scorch = red || hit.kind() == ImpactPayload.SCORCH;
		String name = scorch ? (red ? "scorch_red_" : "scorch_") + (1 + RANDOM.nextInt(2))
			: (knife ? "knife_" : "bullet_") + material + "_" + (1 + RANDOM.nextInt(3));
		double half = (scorch ? 0.8 : knife ? 0.6 : material.equals("glass") ? 0.4 : 0.26) / 2;

		// Which way is up on the mark: the world's, on a wall; away from you, on a floor or ceiling
		Vec3 n = Vec3.atLowerCornerOf(face.getUnitVec3i());
		Vec3 up = new Vec3(0, 1, 0);
		if (face.getAxis() == Direction.Axis.Y) {
			Vec3 flat = new Vec3(hit.dx(), 0, hit.dz());
			up = flat.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, -1) : flat.normalize();
		}
		Vec3 right = up.cross(n).normalize();
		// bullets: any quarter turn (the pixels stay square); a cut: a little off its own slant; a scorch: any way
		double turn = scorch || !knife ? RANDOM.nextInt(4) * Math.PI / 2 : (RANDOM.nextDouble() - 0.5) * 0.6;
		Vec3 a = right.scale(Math.cos(turn)).add(up.scale(Math.sin(turn)));
		Vec3 b = up.scale(Math.cos(turn)).subtract(right.scale(Math.sin(turn)));
		boolean mirrored = knife && RANDOM.nextInt(4) == 0 || !knife && RANDOM.nextBoolean();

		List<double[]> corners = new ArrayList<>(4);
		double lift = 0.002 + (counter++ % 8) * 0.00025; // (so marks lying over one another don't flicker)
		double[][] square = {{-1, 1, 0, 0}, {-1, -1, 0, 1}, {1, -1, 1, 1}, {1, 1, 1, 0}};
		for (double[] s : square) {
			Vec3 p = at.add(a.scale(s[0] * half)).add(b.scale(s[1] * half)).add(n.scale(lift));
			corners.add(new double[] {p.x, p.y, p.z, mirrored ? 1 - s[2] : s[2], s[3]});
		}
		AABB box = under(level, pos, state, face, at);
		if (box != null) {
			for (int axis = 0; axis < 3; axis++) {
				if (axis != face.getAxis().ordinal()) {
					corners = clip(corners, axis, min(box, axis), true);
					corners = clip(corners, axis, max(box, axis), false);
				}
			}
		}
		if (corners.size() >= 3) {
			Mark m = new Mark();
			m.pos = pos;
			m.state = state;
			m.face = face;
			m.texture = TacticalMovement.id("textures/marks/" + name + ".png");
			m.corners = corners.toArray(double[][]::new);
			MARKS.addLast(m);
			while (MARKS.size() > MAX) {
				MARKS.removeFirst();
			}
		}
		// a few crumbs of it knocked off
		BlockParticleOption crumb = new BlockParticleOption(ParticleTypes.BLOCK, state);
		for (int i = 0; i < (knife ? 3 : 5); i++) {
			level.addParticle(crumb, at.x + n.x * 0.05, at.y + n.y * 0.05, at.z + n.z * 0.05,
				n.x * 0.08 + (RANDOM.nextDouble() - 0.5) * 0.08, n.y * 0.08 + RANDOM.nextDouble() * 0.06,
				n.z * 0.08 + (RANDOM.nextDouble() - 0.5) * 0.08);
		}
	}

	/** The box of the block's shape whose side was hit, in the world; null if none matches (the mark is left whole). */
	private static AABB under(ClientLevel level, BlockPos pos, BlockState state, Direction face, Vec3 at) {
		var shape = state.getCollisionShape(level, pos);
		if (shape.isEmpty()) {
			shape = state.getShape(level, pos);
		}
		int along = face.getAxis().ordinal();
		boolean high = face.getAxisDirection() == Direction.AxisDirection.POSITIVE;
		AABB best = null;
		double size = -1;
		for (AABB part : shape.toAabbs()) {
			AABB box = part.move(pos);
			if (Math.abs((high ? max(box, along) : min(box, along)) - coordinate(at, along)) > 0.03
				|| !box.inflate(0.03).contains(at)) {
				continue;
			}
			double area = box.getXsize() * box.getYsize() * box.getZsize();
			if (area > size) {
				best = box;
				size = area;
			}
		}
		return best;
	}

	private static double coordinate(Vec3 p, int axis) {
		return axis == 0 ? p.x : axis == 1 ? p.y : p.z;
	}

	private static double min(AABB b, int axis) {
		return axis == 0 ? b.minX : axis == 1 ? b.minY : b.minZ;
	}

	private static double max(AABB b, int axis) {
		return axis == 0 ? b.maxX : axis == 1 ? b.maxY : b.maxZ;
	}

	/** Cuts the outline off at one limit of one axis (Sutherland-Hodgman), the texture going with it. */
	private static List<double[]> clip(List<double[]> in, int axis, double limit, boolean above) {
		List<double[]> out = new ArrayList<>(in.size() + 2);
		for (int i = 0; i < in.size(); i++) {
			double[] p = in.get(i), q = in.get((i + 1) % in.size());
			boolean pIn = above ? p[axis] >= limit : p[axis] <= limit, qIn = above ? q[axis] >= limit : q[axis] <= limit;
			if (pIn) {
				out.add(p);
			}
			if (pIn != qIn) {
				double f = (limit - p[axis]) / (q[axis] - p[axis]);
				double[] cut = new double[5];
				for (int k = 0; k < 5; k++) {
					cut[k] = p[k] + (q[k] - p[k]) * f;
				}
				out.add(cut);
			}
		}
		return out;
	}

	/** What the block is made of, for how a mark on it looks: by the sound it makes. */
	static String material(BlockState state) {
		// (the block's sound set by name, "wood", "mud_bricks", ...: 26.4's block sounds are sound sets, not per-block sounds)
		String sound = state.getSounds().map(key -> key.identifier().getPath()).orElse("");
		if (has(sound, "bricks")) { // (mud bricks are bricks, not mud)
			return "stone";
		}
		if (has(sound, "wood", "stem", "bamboo", "ladder", "bookshelf", "scaffolding", "hanging_sign", "shelf")) {
			return "wood";
		}
		if (has(sound, "metal", "copper", "anvil", "chain", "iron", "netherite", "lantern", "vault", "spawner")) {
			return "metal";
		}
		if (has(sound, "glass")) {
			return "glass";
		}
		if (has(sound, "wool", "cobweb", "sponge")) {
			return "cloth";
		}
		if (has(sound, "snow")) {
			return "snow";
		}
		if (has(sound, "gravel", "sand", "grass", "mud", "soul", "moss", "dirt", "crop", "leaves", "wart", "fungus", "root", "roots",
			"vine", "vines", "slime", "honey", "clay", "azalea", "dripleaf", "petals", "leaf_litter", "sprouts", "bush", "sapling",
			"blossom", "flower", "shrub")) {
			return "soft";
		}
		return "stone";
	}

	private static boolean has(String sound, String... words) {
		// (the block's own part of "block.<name>.break": "sandstone" is stone, not sand)
		String[] parts = sound.split("\\.");
		String block = parts.length > 1 ? parts[1] : sound;
		for (String word : words) {
			if (block.equals(word) || block.startsWith(word + "_") || block.endsWith("_" + word) || block.contains("_" + word + "_")) {
				return true;
			}
		}
		return false;
	}

	private static void draw(ClientLevel level, List<Mark> marks, Identifier texture, PoseStack.Pose pose, VertexConsumer vc) {
		Vector3f p = new Vector3f(), n = new Vector3f();
		for (Mark m : marks) {
			if (!texture.equals(m.texture)) {
				continue;
			}
			BlockPos front = m.pos.relative(m.face);
			int light = level.getBrightness(LightLayer.BLOCK, front) << 4 | level.getBrightness(LightLayer.SKY, front) << 20;
			int alpha = (int) (255 * Math.min(1.0F, (LIFE - m.age) / (float) FADE));
			int color = (alpha << 24) | 0xFFFFFF;
			var out = m.face.getUnitVec3i();
			pose.transformNormal(out.getX(), out.getY(), out.getZ(), n);
			// a fan of quads (each a triangle with its last corner twice)
			for (int i = 1; i + 1 < m.corners.length; i++) {
				for (int k : new int[] {0, i, i + 1, i + 1}) {
					double[] c = m.corners[k];
					p.set((float) c[0], (float) c[1], (float) c[2]);
					pose.pose().transformPosition(p);
					vc.addVertex(p.x, p.y, p.z, color, (float) c[3], (float) c[4], OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
				}
			}
		}
	}
}
