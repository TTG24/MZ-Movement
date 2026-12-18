package com.mzcod.tacticalmovement.client.cosmetics.physics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzcod.tacticalmovement.client.cosmetics.Clothing;
import com.mzcod.tacticalmovement.client.cosmetics.ClothingModel;
import com.mzcod.tacticalmovement.client.cutscene.body.BodyRig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Cosmetic shirts and pants as cloth, for players in the world: every part of the garment (a shirt's torso and sleeves,
 * the pants' waist and legs) is a cloth tube skinned to the bending body. Each point rests where the rigid garment would
 * be and may stray from there as far as the garment's fit allows (glued at the collar, shoulders and waistband, looser
 * toward hems and cuffs), with the wearer's movement, gravity, the weather and the Ambience areas moving it.
 *
 * Drawn from PlayerRig in place of BodyRig.drawClothing, at draw time (the clothing model knows which player it was posed
 * for then); a garment drawn in a menu, or with /tacticaledbg cloth off, is drawn the rigid way.
 */
public final class GarmentPhysics {
	/** Grid density: about one point per this many pixels. */
	private static final float STEP_PIXELS = 1.5F;
	/** The pants' torso piece's inflate (pixels) under a cloth shirt: 0.3 px under the shirt's 0.4, still above the skin
	 * (drawn 0.25 px smaller under cloth). */
	private static final float PANTS_UNDER_SHIRT_INFLATE = 0.1F;
	/** Pant legs: sway relative to the leg dies three times as fast as other cloth's (SkinCloth.relativeDamping 10). */
	private static final float LEG_RELATIVE_DAMPING = 30F;
	/** Pant legs may hang this share of their usual distance from the leg, so a cuff cannot bounce up off it. */
	private static final float LEG_FIT = 0.7F;
	/** Not drawn for longer than this: the garment snaps onto the body instead of stepping from where it was left. */
	private static final long GAP_NS = 250_000_000L;
	private static final long FORGET_NS = 20_000_000_000L;

	/** One simulated tube: a part of one garment on one player. */
	private static final class Tube {
		final SkinCloth sim;
		final int cols, rows, sections;
		final float[] mx, my, mz, mnx, mny, mnz, rowPx, uv = new float[8];
		final int[] corners = new int[4];
		long lastStep;
		boolean placed;
		/**
		 * The cloth is simulated relative to this block (near the wearer), not in raw world coordinates: far from the world's
		 * origin those are large floats whose rounding made the garment shake a little every frame.
		 */
		double ox, oy, oz;
		/** The garment's inflate this frame (pixels off the body). */
		float inflate;

		Tube(int cols, int rows, int sections) {
			this.cols = cols;
			this.rows = rows;
			this.sections = sections;
			sim = new SkinCloth(cols, rows, true);
			int n = cols * rows;
			mx = new float[n];
			my = new float[n];
			mz = new float[n];
			mnx = new float[n];
			mny = new float[n];
			mnz = new float[n];
			rowPx = new float[rows];
		}
	}

	/** A player's air (the same wind for all their garments), updated once per frame. */
	private static final class Air {
		final ClothWind wind = new ClothWind();
		final ClothWind.Inputs in = new ClothWind.Inputs();
		long lastUpdate, lastSeen;
	}

	/** One part of a garment: which body part, its box size and where its texture starts. */
	private record Part(BodyRig.GarmentPart body, GarmentFit.Piece piece, boolean arm, float w, float d, float u0, float v0, int show) {
	}

	private static final Part[] SHIRT = {
		new Part(BodyRig.GarmentPart.TORSO, GarmentFit.Piece.SHIRT_TORSO, false, 8, 4, 16, 16, 1),
		new Part(BodyRig.GarmentPart.ARM_R, GarmentFit.Piece.SLEEVE, true, 4, 4, 40, 16, 2),
		new Part(BodyRig.GarmentPart.ARM_L, GarmentFit.Piece.SLEEVE, true, 4, 4, 40, 16, 3)};
	private static final Part[] PANTS = {
		new Part(BodyRig.GarmentPart.TORSO, GarmentFit.Piece.PANTS_WAIST, false, 8, 4, 16, 16, 1),
		new Part(BodyRig.GarmentPart.LEG_R, GarmentFit.Piece.PANTS_LEG, false, 4, 4, 0, 16, 4),
		new Part(BodyRig.GarmentPart.LEG_L, GarmentFit.Piece.PANTS_LEG, false, 4, 4, 0, 16, 5)};

	private static final Map<String, Tube> TUBES = new HashMap<>();
	private static final Map<Integer, Air> AIR = new HashMap<>();
	private static final Matrix4f M = new Matrix4f();
	private static final Matrix3f N = new Matrix3f();
	private static final Vector3f V = new Vector3f();
	private static final float[] NORMAL = new float[3];
	private static long lastSweep;

	private GarmentPhysics() {
	}

	/**
	 * Draws this clothing piece as cloth. False when it should be drawn the rigid way (shoes, a menu, the cloth off, no
	 * player known).
	 */
	/** Whether this player wears a cosmetic shirt (or pants) that is drawn as cloth in the world. */
	public static boolean wearsCloth(AvatarRenderState state, boolean shirt) {
		return ClothCloaks.enabled && !state.isSpectator && Clothing.asset(shirt ? state.chestEquipment : state.legsEquipment) != null;
	}

	public static boolean draw(PoseStack.Pose pose, VertexConsumer vc, BodyRig.Joints j, boolean[] show, ClothingModel model, int light,
		int overlay, int color) {
		ClothingModel.Piece piece = model.piece();
		AvatarRenderState state = model.posedFor();
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (!ClothCloaks.enabled || (piece != ClothingModel.Piece.SHIRT && piece != ClothingModel.Piece.PANTS) || state == null || level == null || state.isSpectator) {
			return false;
		}
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		M.set(pose.pose());
		// In a menu the player is drawn somewhere else entirely: compare the pelvis with where the player really is
		M.transformPosition((float) j.pelvis.x, (float) j.pelvis.y, (float) j.pelvis.z, V);
		if (Math.abs(V.x + cam.x - state.x) > 1.5 || Math.abs(V.y + cam.y - (state.y + state.boundingBoxHeight * 0.4)) > 1.5
			|| Math.abs(V.z + cam.z - state.z) > 1.5) {
			return false;
		}
		N.set(pose.normal());
		boolean shirt = piece == ClothingModel.Piece.SHIRT;
		ResourceKey<EquipmentAsset> asset = Clothing.asset(shirt ? state.chestEquipment : state.legsEquipment);
		GarmentCloth.Garment garment = GarmentCloth.garment(asset);
		long now = System.nanoTime();
		Air air = air(mc, level, state, now);

		boolean fig = Figure.active(state);
		for (Part part : shirt ? SHIRT : PANTS) {
			if (!show[part.show()]) {
				continue;
			}
			if (fig && BodyRig.meshShape != null) {
				// and the pants legs and the sleeves are layers of the legs' and arms' meshes: they follow the seat on down the
				// thighs and the joined, rounded arm exactly (a cloth sleeve rests on the box arm's sections, which the figure's
				// arm, blended into the shoulder by LimbBlend, does not follow there)
				drawFigurePart(pose, vc, j, state, piece, part, shirt, garment, air, cam, now, light, overlay, color);
				continue;
			}
			float gw = part.arm() ? j.armWidth : part.w();
			float[] sections = BodyRig.garmentSections(j, part.body());
			int n = sections.length / GarmentSurface.STRIDE;
			float step = STEP_PIXELS;
			int cols = GarmentSurface.cols(part.w(), part.d(), step);
			int rows = GarmentSurface.rows(sections, n, step);
			String key = state.id + ":" + piece + ":" + part.body() + ":" + garment.fit() + ":" + gw;
			Tube t = TUBES.get(key);
			if (t == null || t.cols != cols || t.rows != rows || t.sections != n) {
				t = new Tube(cols, rows, n);
				TUBES.put(key, t);
				for (int r = 0; r < rows; r++) {
					t.rowPx[r] = GarmentSurface.rowPixels(sections, n, rows, r) - GarmentSurface.rowPixels(sections, n, rows, 0);
				}
				profile(t, part, garment);
				if (part.body() == BodyRig.GarmentPart.LEG_R || part.body() == BodyRig.GarmentPart.LEG_L) {
					// Pant legs follow the leg closely: a striding leg swings back faster than a loose cuff can follow, and the
					// lagging cuff uncovered the leg under it (it looked like the skin clipping through the pants)
					t.sim.relativeDamping = LEG_RELATIVE_DAMPING;
					for (int i = 0; i < t.sim.maxDist.length; i++) {
						t.sim.maxDist[i] *= LEG_FIT;
					}
				}
				GarmentSurface.corners(cols, part.w(), part.d(), t.corners);
			}
			if (!t.placed || Math.abs(t.ox - state.x) > 32 || Math.abs(t.oy - state.y) > 32 || Math.abs(t.oz - state.z) > 32) {
				t.ox = Math.floor(state.x);
				t.oy = Math.floor(state.y);
				t.oz = Math.floor(state.z);
				t.placed = false;
			}
			// Under a cloth shirt the pants' torso piece sits closer in: at their usual 0.3 px it was 0.1 px under the shirt's
			// 0.4, and walking made the two cloths swap places in flickering specks on the front
			float inflate = !shirt && part.body() == BodyRig.GarmentPart.TORSO && wearsCloth(state, true) ? PANTS_UNDER_SHIRT_INFLATE
				: piece.inflate;
			rest(t, sections, n, gw, part, inflate, cam, fig, step);
			// not drawn for a moment (first person, a menu): snap onto the body rather than fly from where it was left
			if (t.placed && now - t.lastStep > GAP_NS) {
				t.placed = false;
			}
			if (!t.placed) {
				t.sim.snap();
				t.placed = true;
				t.lastStep = now;
			} else if (now - t.lastStep > 1_000_000L) {
				float dt = Math.min(0.05F, (now - t.lastStep) / 1e9F);
				t.lastStep = now;
				t.sim.step(dt, air.wind);
			}
			emit(t, sections, n, part, cam, vc, light, overlay, color);
		}
		sweep(now);
		return true;
	}

	/** The figure's garment cloth, per player, piece and part (FigureCloth: the figure's own mesh layers as the rest surface). */
	private static final Map<String, FigureCloth> FIGURE = new HashMap<>();
	private static final Matrix3f M3 = new Matrix3f();
	private static final float[] W2P = new float[9], P2W = new float[9], NRM = new float[9];

	/**
	 * One part of a garment on a female figure player: a layer of that part's mesh (the torso's, an arm's, a leg's) at the
	 * piece's own distance out. Close up (BodyRig.detail HIGH) the shirt's torso and sleeves and the pants legs are cloth on that
	 * layer (FigureCloth); further off, and the pants' torso piece (under the shirt, and the seam the legs hang from), the
	 * layer is drawn rigid, as it fits exactly.
	 */
	private static void drawFigurePart(PoseStack.Pose pose, VertexConsumer vc, BodyRig.Joints j, AvatarRenderState state,
		ClothingModel.Piece piece, Part part, boolean shirt, GarmentCloth.Garment garment, Air air, Vec3 cam, long now, int light,
		int overlay, int color) {
		boolean torso = part.body() == BodyRig.GarmentPart.TORSO;
		boolean right = part.body() == BodyRig.GarmentPart.ARM_R || part.body() == BodyRig.GarmentPart.LEG_R;
		FigureCloth fc = null;
		// the male body's pants legs stay the rigid layer: in its deep crouch (the shin nearly level, the knee folded) the
		// legs' loose hem cloth let the skin's own legs show at the shin; the rigid layer fits exactly in every pose
		boolean maleLeg = !shirt && !torso && BodyRig.meshShape instanceof Figure.Shape f && f.male();
		if (BodyRig.detail == BodyRig.HIGH && (shirt || !torso) && !maleLeg) {
			float aw = j.armWidth;
			String key = state.id + ":" + piece + ":" + part.body() + ":" + garment.fit() + ":" + (part.arm() ? aw : 0);
			fc = FIGURE.get(key);
			if (fc == null) {
				int hem = 0;
				float stiffness = 0.5F;
				for (GarmentCloth.Part p : garment.parts()) {
					boolean mine = p.type() == GarmentCloth.Type.HEM ? part.piece() == GarmentFit.Piece.SHIRT_TORSO
						: part.piece() == GarmentFit.Piece.PANTS_LEG;
					if (mine) {
						hem = p.length();
						stiffness = p.stiffness();
					}
				}
				float perimeter = 2 * ((part.arm() ? aw : part.w()) + part.d());
				fc = new FigureCloth(part.piece(), garment.fit(), stiffness, hem, perimeter, 12);
				FIGURE.put(key, fc);
			}
			if (!fc.placed || Math.abs(fc.ox - state.x) > 32 || Math.abs(fc.oy - state.y) > 32 || Math.abs(fc.oz - state.z) > 32
				|| now - fc.lastStep > GAP_NS) {
				// first draw, far from the origin block, or not drawn for a moment (first person, a menu): snap onto the body
				fc.ox = Math.floor(state.x);
				fc.oy = Math.floor(state.y);
				fc.oz = Math.floor(state.z);
				fc.placed = false;
				fc.forget();
			}
			Matrix4f m = pose.pose();
			m.get3x3(M3);
			P2W[0] = M3.m00(); P2W[1] = M3.m10(); P2W[2] = M3.m20();
			P2W[3] = M3.m01(); P2W[4] = M3.m11(); P2W[5] = M3.m21();
			P2W[6] = M3.m02(); P2W[7] = M3.m12(); P2W[8] = M3.m22();
			M3.invert();
			W2P[0] = M3.m00(); W2P[1] = M3.m10(); W2P[2] = M3.m20();
			W2P[3] = M3.m01(); W2P[4] = M3.m11(); W2P[5] = M3.m21();
			W2P[6] = M3.m02(); W2P[7] = M3.m12(); W2P[8] = M3.m22();
			Matrix3f nm = pose.normal();
			NRM[0] = nm.m00(); NRM[1] = nm.m10(); NRM[2] = nm.m20();
			NRM[3] = nm.m01(); NRM[4] = nm.m11(); NRM[5] = nm.m21();
			NRM[6] = nm.m02(); NRM[7] = nm.m12(); NRM[8] = nm.m22();
			for (float f : W2P) {
				if (!Float.isFinite(f)) {
					fc = null; // a degenerate pose (scaled to nothing): the rigid layer
					break;
				}
			}
		}
		if (fc != null) {
			fc.prepare(W2P);
			BodyRig.cloth = fc;
		}
		try {
			if (torso) {
				// a shirt open at the bottom (its hem hangs over the pants), pants closed under the torso
				BodyRig.drawMeshLayer(pose, vc, j, piece.torso, !shirt, light, overlay, color);
			} else if (shirt) {
				BodyRig.drawMeshSleeve(pose, vc, j, right, piece.limbs, light, overlay, color);
			} else {
				BodyRig.drawMeshLeg(pose, vc, j, right, piece.limbs, light, overlay, color);
			}
		} finally {
			BodyRig.cloth = null;
		}
		if (fc == null) {
			return;
		}
		Matrix4f m = pose.pose();
		float tx = (float) (m.m30() + (cam.x - fc.ox)), ty = (float) (m.m31() + (cam.y - fc.oy)), tz = (float) (m.m32() + (cam.z - fc.oz));
		if (!fc.placed) {
			fc.placed = true;
			fc.lastStep = now;
			fc.finish(P2W, tx, ty, tz, NRM, true, 0, air.wind);
		} else if (now - fc.lastStep > 1_000_000L) {
			float dt = Math.min(0.05F, (now - fc.lastStep) / 1e9F);
			fc.lastStep = now;
			fc.finish(P2W, tx, ty, tz, NRM, false, dt, air.wind);
		}
	}

	/** How loose each point of this tube may be, from the garment's fit and its hem or cuffs. */
	private static void profile(Tube t, Part part, GarmentCloth.Garment garment) {
		int hem = 0;
		float stiffness = 0.5F;
		for (GarmentCloth.Part p : garment.parts()) {
			boolean mine = p.type() == GarmentCloth.Type.HEM ? part.piece() == GarmentFit.Piece.SHIRT_TORSO
				: part.piece() == GarmentFit.Piece.PANTS_LEG;
			if (mine) {
				hem = p.length();
				stiffness = p.stiffness();
			}
		}
		float length = t.rowPx[t.rows - 1];
		GarmentFit.profile(part.piece(), garment.fit(), stiffness, hem, length, t.cols, t.rows, t.rowPx, t.sim.maxDist, t.sim.spring);
	}

	/** The rest surface this frame: built in the joints' space as BodyRig would draw it, then moved into the world. */
	private static void rest(Tube t, float[] sections, int n, float gw, Part part, float inflate, Vec3 cam, boolean figure, float step) {
		t.inflate = inflate;
		GarmentSurface.build(sections, n, gw, part.w(), part.d(), part.u0(), part.v0(), inflate, t.cols, t.rows, t.mx, t.my, t.mz, t.mnx, t.mny,
			t.mnz);
		SkinCloth s = t.sim;
		for (int i = 0; i < t.mx.length; i++) {
			M.transformPosition(t.mx[i], t.my[i], t.mz[i], V);
			s.tx[i] = (float) (V.x + (cam.x - t.ox));
			s.ty[i] = (float) (V.y + (cam.y - t.oy));
			s.tz[i] = (float) (V.z + (cam.z - t.oz));
			N.transform(t.mnx[i], t.mny[i], t.mnz[i], V).normalize();
			s.nx[i] = V.x;
			s.ny[i] = V.y;
			s.nz[i] = V.z;
		}
	}

	/** Draws the simulated tube with the garment's texture (BodyRig's layout), capped top and bottom like box(). */
	private static void emit(Tube t, float[] sections, int n, Part part, Vec3 cam, VertexConsumer vc, int light, int overlay, int color) {
		SkinCloth s = t.sim;
		offX = (float) (t.ox - cam.x);
		offY = (float) (t.oy - cam.y);
		offZ = (float) (t.oz - cam.z);
		int cols = t.cols;
		for (int r = 0; r + 1 < t.rows; r++) {
			for (int c = 0; c < cols; c++) {
				int c1 = (c + 1) % cols;
				GarmentSurface.cellUv(c, r, cols, t.rows, sections, n, part.w(), part.d(), part.u0(), part.v0(), t.uv);
				vertex(s, r * cols + c, cam, t.uv[0], t.uv[1], vc, light, overlay, color);
				vertex(s, r * cols + c1, cam, t.uv[2], t.uv[3], vc, light, overlay, color);
				vertex(s, (r + 1) * cols + c1, cam, t.uv[4], t.uv[5], vc, light, overlay, color);
				vertex(s, (r + 1) * cols + c, cam, t.uv[6], t.uv[7], vc, light, overlay, color);
			}
		}
		// the top cap over the shoulders, as box() draws it: +R at u0+d, -R at u0+d+w; -F at v0, +F at v0+d.
		// t.corners is in box()'s q[i] order (+R+F, -R+F, -R-F, +R-F); box()'s top quad is q[3], q[2], q[1], q[0].
		int[] k = t.corners;
		float u0 = part.u0(), v0 = part.v0(), w = part.w(), d = part.d();
		vertex(s, k[3], cam, u0 + d, v0, vc, light, overlay, color);
		vertex(s, k[2], cam, u0 + d + w, v0, vc, light, overlay, color);
		vertex(s, k[1], cam, u0 + d + w, v0 + d, vc, light, overlay, color);
		vertex(s, k[0], cam, u0 + d, v0 + d, vc, light, overlay, color);
		// the bottom cap, as box() draws it: +R at u0+d+w, -R at u0+d+2w; +F at v0, -F at v0+d, on the last row.
		int base = (t.rows - 1) * cols;
		vertex(s, base + k[0], cam, u0 + d + w, v0, vc, light, overlay, color);
		vertex(s, base + k[1], cam, u0 + d + 2 * w, v0, vc, light, overlay, color);
		vertex(s, base + k[2], cam, u0 + d + 2 * w, v0 + d, vc, light, overlay, color);
		vertex(s, base + k[3], cam, u0 + d + w, v0 + d, vc, light, overlay, color);
	}

	/** Where the tube's origin is from the camera (set before drawing it), so cloth coordinates become camera ones. */
	private static float offX, offY, offZ;

	private static void vertex(SkinCloth s, int i, Vec3 cam, float u, float v, VertexConsumer vc, int light, int overlay, int color) {
		s.normal(i, NORMAL);
		// the texture coordinates are pixels of a 64 x 32 garment texture, as BodyRig's clothing uses
		vc.addVertex(s.drawX[i] + offX, s.drawY[i] + offY, s.drawZ[i] + offZ, color, u / 64.0F, v / 32.0F, overlay, light,
			NORMAL[0], NORMAL[1], NORMAL[2]);
	}

	/** This player's air, updated at most once a frame. */
	private static Air air(Minecraft mc, ClientLevel level, AvatarRenderState state, long now) {
		Air a = AIR.computeIfAbsent(state.id, id -> new Air());
		a.lastSeen = now;
		if (now - a.lastUpdate > 1_000_000L) {
			float dt = a.lastUpdate == 0 ? 0.016F : Math.min(0.05F, (now - a.lastUpdate) / 1e9F);
			a.lastUpdate = now;
			ClothCloaks.weather(mc, level, state, a.wind, a.in, dt);
		}
		return a;
	}

	private static void sweep(long now) {
		if (now - lastSweep < 5_000_000_000L) {
			return;
		}
		lastSweep = now;
		for (Iterator<Air> it = AIR.values().iterator(); it.hasNext();) {
			if (now - it.next().lastSeen > FORGET_NS) {
				it.remove();
			}
		}
		for (Iterator<Map.Entry<String, Tube>> it = TUBES.entrySet().iterator(); it.hasNext();) {
			if (now - it.next().getValue().lastStep > FORGET_NS) {
				it.remove();
			}
		}
		for (Iterator<Map.Entry<String, FigureCloth>> it = FIGURE.entrySet().iterator(); it.hasNext();) {
			if (now - it.next().getValue().lastStep > FORGET_NS) {
				it.remove();
			}
		}
	}

	/** Drops every tube (cloth off, resource reload: the fits may have changed). */
	public static void clear() {
		TUBES.clear();
		FIGURE.clear();
		AIR.clear();
	}
}
