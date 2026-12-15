package com.mzcod.tacticalmovement.client.zombie;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws arena zombies (and their corpses) with the mesh body, ZombieBody, in place of their Blockbench boxes: ZombieModel
 * poses the bones exactly as before and hands them here. The skin, the hat layer and the cheeks go in the skin's batch;
 * the mouth's insides and teeth in the gore's; weather, char and wounds are the same mesh again with their textures (the
 * wound atlas through each vertex's own place on it); the glowing eyes, the gore of a blown-off leg and every accessory box
 * (helmets, claws, the sac, the giant's iron) are still the model's boxes, on the same bones.
 *
 * Debug: /tacticaledbg zombiefig on|off|bones|wire|mouth|kind|look|female|detail|shade|stats (TacticalMovementClient).
 * Anything that goes wrong turns it off and the boxes come back (logged once).
 */
public final class ZombieFigure {
	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("tacticalmovement");
	private static final Identifier GORE = TacticalMovement.id("textures/entity/zombie_gore.png");
	private static final Identifier EYES = TacticalMovement.id("textures/entity/zombie_eyes.png");
	private static final Identifier[] FX = {TacticalMovement.id("textures/entity/zombie_fx_snow.png"),
		TacticalMovement.id("textures/entity/zombie_fx_wet.png"), TacticalMovement.id("textures/entity/zombie_fx_dust.png")};

	/** The mesh body on (the boxes when off). */
	public static boolean enabled = true;
	/** Debug overlays: each bone's axes; the mesh's quads as lines. */
	public static boolean showBones, showWire;
	/** Debug: every zombie's female figure weight (NaN: by its look). */
	public static float forceFemale = Float.NaN;
	/** Debug: every zombie's detail (-1: by distance). */
	public static int forceDetail = -1;
	/** Within these distances (blocks) the mesh is drawn at HIGH, MEDIUM, LOW; beyond the last, the boxes (a few pixels tall). */
	static final double HIGH_BLOCKS = 4, MEDIUM_BLOCKS = 10, MESH_BLOCKS = 48;

	/** One ZombieBody per thread that builds (its meshes and scratch are its own). */
	private static final ThreadLocal<ZombieBody> BODY = ThreadLocal.withInitial(ZombieBody::new);
	/** Below this many zombies a frame the builds run on the render thread alone. */
	private static final int PARALLEL_FROM = 4;

	/** A zombie to build this frame: into its frame, from its model, bones and look. */
	private record Job(ZombieBody.Frame frame, BbModel model, Matrix4f[] bones, ZombieBody.Look look) {
	}

	private static final java.util.List<Job> PENDING = new java.util.ArrayList<>();
	private static final Map<Long, Slot> FRAMES = new HashMap<>();
	/** Per skin: what its pixels say (the female figure's weight, how far down its hat layer is painted). */
	private record SkinInfo(float female, float hatRows) {
	}

	private static final Map<Identifier, SkinInfo> SKINS = new HashMap<>();
	private static boolean failed;

	private static final class Slot {
		final ZombieBody.Frame frame = new ZombieBody.Frame();
		long used;
	}

	// stats over the last second: build time, draw (vertex) time, zombies, vertices
	private static long statStart, buildNs, drawNs, drawn, vertices;
	private static String lastStats = "no data yet";

	private ZombieFigure() {
	}

	/** Forgets every built frame and cached look (a new world, a resource reload). */
	public static void clear() {
		FRAMES.clear();
		SKINS.clear();
		ZombieMouth.clear();
	}

	/**
	 * Draws the zombie with the mesh body. False when it is off, too far, the model lacks the bones, or something failed (the
	 * caller then draws the boxes).
	 *
	 * @param live a living zombie (its mouth moves); false for a corpse or a dying one
	 */
	static boolean submit(BbModel m, Matrix4f[] bones, LivingEntityRenderState state, int id, Identifier skin, Identifier wounds,
		boolean live, PoseStack poseStack, SubmitNodeCollector collector) {
		if (!enabled || failed || !ZombieBody.usable(m)) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		int detail = forceDetail;
		if (detail < 0) {
			var cam = mc.gameRenderer.mainCamera().position();
			double dx = state.x - cam.x, dy = state.y - cam.y, dz = state.z - cam.z, d2 = dx * dx + dy * dy + dz * dz;
			if (!Double.isFinite(d2) || d2 > MESH_BLOCKS * MESH_BLOCKS) {
				return false;
			}
			detail = d2 < HIGH_BLOCKS * HIGH_BLOCKS ? ZombieBody.HIGH : d2 < MEDIUM_BLOCKS * MEDIUM_BLOCKS ? ZombieBody.MEDIUM : ZombieBody.LOW;
		}
		long t0 = System.nanoTime();
		long key = live ? id : ~(long) id;
		Slot slot = FRAMES.computeIfAbsent(key, k -> new Slot());
		slot.used = t0;
		// built later, with every other zombie of this frame, on several threads at once (flush)
		ZombieBody.Look look = new ZombieBody.Look();
		look.detail = detail;
		SkinInfo info = skinInfo(skin);
		look.female = Float.isNaN(forceFemale) ? info.female : forceFemale;
		look.hatRows = info.hatRows;
		look.jaw = live ? ZombieMouth.degrees(id, state) : 0;
		slot.frame.wounds = wounds != null;
		slot.frame.clear();
		PENDING.add(new Job(slot.frame, m, bones, look));
		ZombieBody.Frame f = slot.frame;
		if (FRAMES.size() > 256) {
			long stale = t0 - 3_000_000_000L;
			FRAMES.values().removeIf(s -> s.used < stale);
		}

		int overlay = OverlayTexture.pack(OverlayTexture.u(0.0F), OverlayTexture.v(state.hasRedOverlay));
		int light = state.lightCoords;
		poseStack.pushPose();
		poseStack.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skin), (p, vc) -> {
			long s = System.nanoTime();
			replay(f, ZombieBody.SKIN, p, vc, light, overlay, 0xFFFFFFFF, 64, false);
			ZombieModel.draw(m, bones, p, vc, 0, false, light, overlay, 0xFFFFFFFF, true);
			drawNs += System.nanoTime() - s;
		});
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(GORE), (p, vc) -> {
			replay(f, ZombieBody.MOUTH, p, vc, light, overlay, 0xFFFFFFFF, 16, false);
			ZombieModel.draw(m, bones, p, vc, 2, false, light, overlay, 0xFFFFFFFF, true);
		});
		for (int k = 0; k < ZombieFx.KINDS; k++) {
			float a = ZombieFx.strength(id, k);
			if (a > 0.02F) {
				int color = ((int) (a * 255) << 24) | 0xFFFFFF;
				collector.order(1).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(FX[k]), (p, vc) -> {
					replay(f, ZombieBody.SKIN, p, vc, light, overlay, color, 64, false);
					ZombieModel.draw(m, bones, p, vc, 0, false, light, overlay, color, true);
				});
			}
		}
		float charred = ZombieBurn.charred(id);
		if (charred > 0.02F) {
			int color = ((int) (charred * 255) << 24) | 0x1C1510;
			collector.order(1).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(skin), (p, vc) -> {
				replay(f, ZombieBody.SKIN, p, vc, light, overlay, color, 64, false);
				ZombieModel.draw(m, bones, p, vc, 0, false, light, overlay, color, true);
			});
		}
		if (wounds != null) {
			collector.order(2).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(wounds), (p, vc) -> {
				replay(f, ZombieBody.SKIN, p, vc, light, overlay, 0xFFFFFFFF, BbModel.WOUND_ATLAS, true);
				ZombieModel.drawWounds(m, bones, p, vc, light, overlay, true);
			});
		}
		collector.order(3).submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(EYES),
			(p, vc) -> ZombieModel.draw(m, bones, p, vc, 1, true, 0xF000F0, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, true));
		if (showBones || showWire) {
			collector.order(4).submitCustomGeometry(poseStack, RenderTypes.lines(), (p, vc) -> {
				if (showWire) {
					wire(f, ZombieBody.SKIN, p, vc, 0xFFFFE060);
					wire(f, ZombieBody.MOUTH, p, vc, 0xFFFF4040);
				}
				if (showBones) {
					bones(m, bones, p, vc);
				}
			});
		}
		poseStack.popPose();
		return true;
	}

	/**
	 * Builds every zombie submitted since the last flush, before the first of their geometry is drawn: the whole frame's
	 * zombies at once, spread over the common pool's threads (each with its own ZombieBody). A build that fails leaves its
	 * frame empty and turns the mesh body off (the boxes from the next frame on).
	 */
	static void flush() {
		if (PENDING.isEmpty()) {
			return;
		}
		long t0 = System.nanoTime();
		Job[] jobs = PENDING.toArray(new Job[0]);
		PENDING.clear();
		java.util.function.Consumer<Job> run = j -> {
			try {
				if (!BODY.get().build(j.model, j.bones, j.look, j.frame)) {
					j.frame.clear();
				}
			} catch (Throwable e) {
				j.frame.clear();
				if (!failed) {
					failed = true;
					LOG.error("[ZombieFigure] the mesh body failed; zombies are drawn with their boxes from now on", e);
				}
			}
		};
		if (jobs.length >= PARALLEL_FROM) {
			java.util.Arrays.stream(jobs).parallel().forEach(run);
		} else {
			for (Job j : jobs) {
				run.accept(j);
			}
		}
		long verts = 0;
		for (Job j : jobs) {
			verts += j.frame.count[0] + j.frame.count[1];
		}
		stat(System.nanoTime() - t0, jobs.length, verts);
	}

	/** Emits a frame's layer: each vertex taken into the pose, its colour its shading times tint, texture pixels / size (the
	 * wound atlas's place instead, quads off the atlas left out, when wound). */
	private static void replay(ZombieBody.Frame f, int layer, PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int tint,
		float size, boolean wound) {
		flush();
		float[] d = f.data[layer];
		int[] col = f.color[layer];
		int n = f.count[layer];
		Matrix4f pm = pose.pose();
		Vector3f v = SCRATCH, nr = SCRATCH_N;
		int ta = tint >>> 24, tr = tint >> 16 & 0xFF, tg = tint >> 8 & 0xFF, tb = tint & 0xFF;
		boolean white = tint == 0xFFFFFFFF;
		for (int q = 0; q + 3 < n; q += 4) {
			if (wound) {
				boolean all = true;
				for (int i = 0; i < 4; i++) {
					if (Float.isNaN(d[(q + i) * ZombieBody.STRIDE + 8])) {
						all = false;
						break;
					}
				}
				if (!all) {
					continue;
				}
			}
			for (int i = q; i < q + 4; i++) {
				int o = i * ZombieBody.STRIDE;
				pm.transformPosition(d[o], d[o + 1], d[o + 2], v);
				pose.transformNormal(d[o + 3], d[o + 4], d[o + 5], nr);
				int c = col[i];
				if (!white) {
					c = ta << 24 | ((c >> 16 & 0xFF) * tr / 255) << 16 | ((c >> 8 & 0xFF) * tg / 255) << 8 | (c & 0xFF) * tb / 255;
				}
				float u = wound ? d[o + 8] : d[o + 6], t = wound ? d[o + 9] : d[o + 7];
				vc.addVertex(v.x, v.y, v.z, c, u / size, t / size, overlay, light, nr.x, nr.y, nr.z);
			}
		}
	}

	private static final Vector3f SCRATCH = new Vector3f(), SCRATCH_N = new Vector3f();

	/** Debug: the layer's quads as lines. */
	private static void wire(ZombieBody.Frame f, int layer, PoseStack.Pose pose, VertexConsumer vc, int color) {
		flush();
		float[] d = f.data[layer];
		int n = f.count[layer];
		for (int q = 0; q + 3 < n; q += 4) {
			for (int i = 0; i < 4; i++) {
				int a = (q + i) * ZombieBody.STRIDE, b = (q + (i + 1) % 4) * ZombieBody.STRIDE;
				line(pose, vc, d[a], d[a + 1], d[a + 2], d[b], d[b + 1], d[b + 2], color);
			}
		}
	}

	/** Debug: each bone's axes (x red, y green, z blue, 2 pixels long) at its pivot; hidden bones left out. */
	private static void bones(BbModel m, Matrix4f[] bones, PoseStack.Pose pose, VertexConsumer vc) {
		Vector3f o = new Vector3f(), e = new Vector3f();
		for (int i = 0; i < bones.length; i++) {
			if (ZombieBody.hidden(bones[i])) {
				continue;
			}
			BbModel.Bone b = m.bones.get(i);
			bones[i].transformPosition(b.px, b.py, b.pz, o);
			for (int ax = 0; ax < 3; ax++) {
				bones[i].transformPosition(b.px + (ax == 0 ? 2 : 0), b.py + (ax == 1 ? 2 : 0), b.pz + (ax == 2 ? 2 : 0), e);
				line(pose, vc, o.x, o.y, o.z, e.x, e.y, e.z, ax == 0 ? 0xFFFF3030 : ax == 1 ? 0xFF30FF30 : 0xFF3060FF);
			}
		}
	}

	private static void line(PoseStack.Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int color) {
		float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (l < 1e-5F) {
			return;
		}
		dx /= l;
		dy /= l;
		dz /= l;
		vc.addVertex(pose, x0, y0, z0).setColor(color).setNormal(pose, dx, dy, dz).setLineWidth(1.5F);
		vc.addVertex(pose, x1, y1, z1).setColor(color).setNormal(pose, dx, dy, dz).setLineWidth(1.5F);
	}

	/**
	 * What this skin's pixels say, read once per texture: the female figure's weight (ZombieLooks' table, else guessed from
	 * the pixels) and how far down its hat layer is painted (where there is none, it is not drawn).
	 */
	static SkinInfo skinInfo(Identifier skin) {
		SkinInfo info = SKINS.get(skin);
		if (info != null) {
			return info;
		}
		float female = ZombieLooks.tableWeight(skin.getPath()), hat = 8;
		try (var in = Minecraft.getInstance().getResourceManager().getResourceOrThrow(skin).open(); NativeImage image = NativeImage.read(in)) {
			int wd = image.getWidth(), ht = image.getHeight();
			int[] px = new int[wd * ht];
			for (int y = 0; y < ht; y++) {
				for (int x = 0; x < wd; x++) {
					px[y * wd + x] = image.getPixel(x, y);
				}
			}
			hat = ZombieLooks.hatRows(px, wd, ht);
			if (Float.isNaN(female)) {
				female = ZombieLooks.guessWeight(px, wd, ht);
				LOG.info("[ZombieFigure] {}: guessed female score {} -> weight {}", skin, ZombieLooks.femaleScore(px, wd, ht), female);
			}
		} catch (Exception e) {
			LOG.warn("[ZombieFigure] could not read {} to look at its pixels", skin);
		}
		info = new SkinInfo(Float.isNaN(female) ? 0 : female, hat);
		SKINS.put(skin, info);
		return info;
	}

	private static void stat(long ns, int zombies, long verts) {
		long now = System.nanoTime();
		if (statStart == 0) {
			statStart = now;
		}
		buildNs += ns;
		drawn += zombies;
		vertices += verts;
		if (now - statStart > 1_000_000_000L) {
			int fps = Math.max(1, Minecraft.getInstance().getFps());
			double secs = (now - statStart) / 1.0E9;
			lastStats = String.format("%.1f zombies/frame, build %.3f ms/frame (parallel), skin vertices %.3f ms/frame, %.0f vertices/zombie, %d fps",
				drawn / secs / fps, buildNs / 1.0E6 / secs / fps, drawNs / 1.0E6 / secs / fps, (double) vertices / Math.max(1, drawn), fps);
			statStart = now;
			buildNs = drawNs = drawn = vertices = 0;
		}
	}

	/** The last second's cost, for /tacticaledbg zombiefig stats. */
	public static String stats() {
		return (enabled ? "mesh body on" : "mesh body OFF") + (failed ? " (FAILED, see log)" : "") + ", now " + Minecraft.getInstance().getFps()
			+ " fps; last second of mesh drawing: " + lastStats;
	}

	/** Turns the mesh body back on after a failure (the debug command's "on"). */
	public static void reset() {
		failed = false;
		clear();
	}
}
