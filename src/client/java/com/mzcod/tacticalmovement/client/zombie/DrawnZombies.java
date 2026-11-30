package com.mzcod.tacticalmovement.client.zombie;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Every arena zombie as it was drawn on this screen over the last second: where, turned which way, and each bone's
 * place. Shots and knife swings are tested against that (HitAnswers), so what you aim at is what you hit, arms and legs
 * and all; and wounds are painted exactly where the model was hit (WoundFx). Nothing here changes the zombie itself.
 */
public final class DrawnZombies {
	/** Parts, in the order the server's ModelFile.Part has them. */
	public static final int HEAD = 0, BODY = 1, ARM = 2, LEG = 3;
	/** How long a frame is kept, and the closest two are taken. */
	private static final long KEEP = 1_000_000_000L, APART = 12_000_000L;
	/** A frame this far from the moment asked about doesn't answer for it. */
	private static final long NEAR = 350_000_000L;

	/** One zombie on one frame. */
	public record Frame(long at, BbModel model, Identifier skin, Matrix4f[] bones, double x, double y, double z, float bodyRot,
		float size) {
	}

	/**
	 * Where a ray met a zombie: how far along it, the part, and the pixel hit on the wound atlas with the rectangle of
	 * the face it is on ({x, y, width, height}; null for a face with nothing painted on it).
	 */
	public record Meet(double distance, int part, int u, int v, int[] face) {
	}

	private static final Map<Integer, ArrayDeque<Frame>> HISTORY = new HashMap<>();
	/** Per model and skin, the boxes with something painted on them (an overlay left blank isn't there to hit). */
	private static final Map<BbModel, Map<Identifier, Set<BbModel.Cube>>> SOLID = new IdentityHashMap<>();

	private DrawnZombies() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null) {
				HISTORY.clear();
				SOLID.clear(); // (read again with whatever resource packs the next world has)
				return;
			}
			if (mc.level.getGameTime() % 40 == 0) {
				long old = System.nanoTime() - 2 * KEEP;
				HISTORY.values().removeIf(d -> d.isEmpty() || d.peekLast().at() < old);
			}
		});
	}

	static void record(int id, BbModel model, Identifier skin, Matrix4f[] bones, double x, double y, double z, float bodyRot,
		float size) {
		long now = System.nanoTime();
		ArrayDeque<Frame> frames = HISTORY.computeIfAbsent(id, k -> new ArrayDeque<>());
		Frame last = frames.peekLast();
		if (last != null && now - last.at() < APART) {
			return;
		}
		frames.addLast(new Frame(now, model, skin, bones, x, y, z, bodyRot, size));
		while (frames.peekFirst().at() < now - KEEP) {
			frames.removeFirst();
		}
	}

	/** How the zombie was drawn nearest to that moment (System.nanoTime), or null if it wasn't drawn around then. */
	public static Frame at(int id, long nanos) {
		ArrayDeque<Frame> frames = HISTORY.get(id);
		if (frames == null) {
			return null;
		}
		Frame best = null;
		long off = NEAR;
		for (Frame f : frames) {
			long d = Math.abs(f.at() - nanos);
			if (d <= off) {
				best = f;
				off = d;
			}
		}
		return best;
	}

	/** Where the ray (a unit direction) first meets the zombie as drawn on that frame, or null within max. */
	public static Meet ray(Frame f, Vec3 origin, Vec3 dir, double max) {
		Matrix4f toModel = toWorld(f).invert();
		Vector3f from = new Vector3f((float) (origin.x - f.x()), (float) (origin.y - f.y()), (float) (origin.z - f.z()));
		toModel.transformPosition(from);
		Vector3f along = toModel.transformDirection(new Vector3f((float) dir.x, (float) dir.y, (float) dir.z));

		Set<BbModel.Cube> solid = solid(f.model(), f.skin());
		double best = max;
		BbModel.Cube struck = null;
		int bone = -1, face = -1;
		Vector3f point = new Vector3f();
		Vector3f o = new Vector3f(), d = new Vector3f();
		Matrix4f inverse = new Matrix4f();
		float[] hit = new float[2];
		for (int i = 0; i < f.bones().length; i++) {
			var cubes = f.model().bones.get(i).cubes;
			if (cubes.isEmpty() || Math.abs(f.bones()[i].determinant3x3()) < 1.0E-6F) {
				continue; // scaled to nothing (a blown-off leg)
			}
			f.bones()[i].invert(inverse);
			inverse.transformPosition(from, o);
			inverse.transformDirection(along, d);
			for (BbModel.Cube c : cubes) {
				if (!solid.contains(c) || !enter(o, d, c, hit) || hit[0] >= best) {
					continue;
				}
				best = hit[0];
				struck = c;
				bone = i;
				face = (int) hit[1];
				point.set(d).mul(hit[0]).add(o);
			}
		}
		return struck == null ? null : meet(best, f.model().bones.get(bone).name, struck, face, point);
	}

	/**
	 * Where on the zombie a hit the server told of landed: along the shot as near the point as any recent frame has it;
	 * failing that (another player's shot, seen from here a little differently) the nearest spot on its surface.
	 * Null for a zombie not drawn with the model.
	 */
	public static Meet surface(int id, Vec3 at, Vec3 dir) {
		ArrayDeque<Frame> frames = HISTORY.get(id);
		if (frames == null || frames.isEmpty()) {
			return null;
		}
		if (dir.lengthSqr() > 1.0E-6) {
			Vec3 unit = dir.normalize();
			Meet best = null;
			double off = 0.25;
			for (Iterator<Frame> it = frames.descendingIterator(); it.hasNext();) {
				Meet m = ray(it.next(), at.subtract(unit.scale(1.2)), unit, 2.4);
				if (m != null && Math.abs(m.distance() - 1.2) < off) {
					best = m;
					off = Math.abs(m.distance() - 1.2);
					if (off < 0.01) {
						break;
					}
				}
			}
			if (best != null) {
				return best;
			}
		}
		return nearest(frames.peekLast(), at);
	}

	private static Meet nearest(Frame f, Vec3 at) {
		Matrix4f world = toWorld(f);
		Set<BbModel.Cube> solid = solid(f.model(), f.skin());
		Vector3f target = new Vector3f((float) (at.x - f.x()), (float) (at.y - f.y()), (float) (at.z - f.z()));
		double best = 0.6;
		Meet found = null;
		Matrix4f m = new Matrix4f(), inverse = new Matrix4f();
		Vector3f p = new Vector3f(), q = new Vector3f();
		for (int i = 0; i < f.bones().length; i++) {
			var cubes = f.model().bones.get(i).cubes;
			if (cubes.isEmpty() || Math.abs(f.bones()[i].determinant3x3()) < 1.0E-6F) {
				continue;
			}
			world.mul(f.bones()[i], m);
			m.invert(inverse);
			inverse.transformPosition(target, p);
			for (BbModel.Cube c : cubes) {
				if (!solid.contains(c)) {
					continue;
				}
				q.set(Math.max(c.x0, Math.min(c.x1, p.x)), Math.max(c.y0, Math.min(c.y1, p.y)), Math.max(c.z0, Math.min(c.z1, p.z)));
				// a point inside the box goes out to its closest side
				float[] gap = {q.z - c.z0, c.x1 - q.x, c.z1 - q.z, q.x - c.x0, c.y1 - q.y, q.y - c.y0};
				int face = 0;
				for (int k = 1; k < 6; k++) {
					if (gap[k] < gap[face]) {
						face = k;
					}
				}
				switch (face) {
					case 0 -> q.z = c.z0;
					case 1 -> q.x = c.x1;
					case 2 -> q.z = c.z1;
					case 3 -> q.x = c.x0;
					case 4 -> q.y = c.y1;
					default -> q.y = c.y0;
				}
				Vector3f back = m.transformPosition(q, new Vector3f());
				double d = back.distance(target);
				if (d < best) {
					best = d;
					found = meet(d, f.model().bones.get(i).name, c, face, q);
				}
			}
		}
		return found;
	}

	/** Model pixels to blocks from the zombie's feet, as ZombieModel.submit draws it. */
	private static Matrix4f toWorld(Frame f) {
		return new Matrix4f().rotationY((float) Math.toRadians(180.0F - f.bodyRot())).scale(f.size() / 16.0F);
	}

	/** Does the ray enter the box? out: {how far along, the face (BbModel.FACES order)}. */
	private static boolean enter(Vector3f o, Vector3f d, BbModel.Cube c, float[] out) {
		float[] lo = {c.x0, c.y0, c.z0}, hi = {c.x1, c.y1, c.z1};
		// The face on the low side, and on the high side, of x, y and z
		int[][] faces = {{3, 1}, {5, 4}, {0, 2}};
		double near = 0, far = Double.MAX_VALUE;
		int face = -1;
		for (int i = 0; i < 3; i++) {
			float start = o.get(i), step = d.get(i);
			if (Math.abs(step) < 1.0E-9F) {
				if (start < lo[i] || start > hi[i]) {
					return false;
				}
				continue;
			}
			double a = (lo[i] - start) / step, b = (hi[i] - start) / step;
			if (Math.min(a, b) > near) {
				near = Math.min(a, b);
				face = faces[i][step > 0 ? 0 : 1];
			}
			far = Math.min(far, Math.max(a, b));
			if (near > far) {
				return false;
			}
		}
		out[0] = (float) near;
		out[1] = face < 0 ? 0 : face; // (begun inside it: its front will do)
		return true;
	}

	private static Meet meet(double distance, String bone, BbModel.Cube c, int face, Vector3f point) {
		int part = bone.equals("hi_head") || bone.equals("jaw") ? HEAD : bone.endsWith("arm") || bone.endsWith("_hand") ? ARM
			: bone.endsWith("_leg") || bone.endsWith("_shin") || bone.endsWith("_foot") || bone.endsWith("_wound") ? LEG : BODY;
		float[] r = c.woundUv[face];
		if (r == null) {
			return new Meet(distance, part, 0, 0, null);
		}
		// How far across and down the face the point is: from its top-left corner towards its top-right and bottom-left
		int[][] corners = ZombieModel.CORNERS[face];
		float[][] ends = {{c.x0, c.x1}, {c.y0, c.y1}, {c.z0, c.z1}};
		double across = 0, down = 0;
		for (int i = 0; i < 3; i++) {
			float a = ends[i][corners[0][i]], right = ends[i][corners[1][i]], below = ends[i][corners[3][i]];
			if (right != a) {
				across = (point.get(i) - a) / (right - a);
			}
			if (below != a) {
				down = (point.get(i) - a) / (below - a);
			}
		}
		int w = Math.round(r[2] - r[0]), h = Math.round(r[3] - r[1]);
		int u = (int) r[0] + Math.max(0, Math.min(w - 1, (int) Math.floor(across * w)));
		int v = (int) r[1] + Math.max(0, Math.min(h - 1, (int) Math.floor(down * h)));
		return new Meet(distance, part, u, v, new int[] {(int) r[0], (int) r[1], w, h});
	}

	private static Set<BbModel.Cube> solid(BbModel model, Identifier skin) {
		return SOLID.computeIfAbsent(model, m -> new HashMap<>()).computeIfAbsent(skin, s -> {
			Set<BbModel.Cube> out = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
			NativeImage image = null;
			try (var in = Minecraft.getInstance().getResourceManager().getResourceOrThrow(s).open()) {
				image = NativeImage.read(in);
			} catch (Exception ignored) {
				// no picture to tell by: every box counts
			}
			float k = image == null || model.uvSize.length == 0 ? 1 : image.getWidth() / model.uvSize[0];
			for (BbModel.Bone b : model.bones) {
				for (BbModel.Cube c : b.cubes) {
					if (!c.glowing && (image == null || painted(c, image, k))) {
						out.add(c);
					}
				}
			}
			if (image != null) {
				image.close();
			}
			return out;
		});
	}

	private static boolean painted(BbModel.Cube c, NativeImage skin, float k) {
		for (int f = 0; f < 6; f++) {
			float[] uv = c.uv[f];
			if (uv == null) {
				continue;
			}
			if (c.texture[f] != 0) {
				return true;
			}
			for (int y = (int) (Math.min(uv[1], uv[3]) * k); y < Math.ceil(Math.max(uv[1], uv[3]) * k); y++) {
				for (int x = (int) (Math.min(uv[0], uv[2]) * k); x < Math.ceil(Math.max(uv[0], uv[2]) * k); x++) {
					if (x >= 0 && y >= 0 && x < skin.getWidth() && y < skin.getHeight() && (skin.getPixel(x, y) >>> 24) >= 25) {
						return true;
					}
				}
			}
		}
		return false;
	}
}
