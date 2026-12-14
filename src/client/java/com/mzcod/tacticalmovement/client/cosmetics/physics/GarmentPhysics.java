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
	/** Grid step (pixels) of the torso cloth on the debug figure: half a pixel, so the shirt and the pants' waist are
	 * smooth over the bust and the seat (about 0.35 ms a frame per piece; only the local player has the figure). */
	private static final float FIGURE_STEP_PIXELS = 0.5F;
	/** On the debug figure the cloth may hang this share of its usual distance from the body (it hugs the figure). */
	private static final float FIGURE_FIT = 0.3F;
	/** Extra room (pixels) the cloth keeps over the bust and the seat, so its straight grid edges clear the round shapes. */
	private static final float SHAPE_MARGIN = 0.45F;
	/** How far either side (pixels) the cloth over the seat looks for its highest point, to bridge the cleft. */
	private static final float BRIDGE_PX = 1.0F;
	/** On the debug figure the cloth's pull back onto the body is this much firmer. */
	private static final float FIGURE_SPRING = 3F;
	/** The pants' torso piece's inflate (pixels) under a cloth shirt: 0.3 px under the shirt's 0.4, still above the skin
	 * (drawn 0.25 px smaller under cloth). */
	private static final float PANTS_UNDER_SHIRT_INFLATE = 0.1F;
	/** On the debug figure the cloth's sway against the body dies this fast (1/s; other cloth 10), so it holds its shape. */
	private static final float FIGURE_RELATIVE_DAMPING = 30F;
	/** Pant legs: sway relative to the leg dies three times as fast as other cloth's (SkinCloth.relativeDamping 10). */
	private static final float LEG_RELATIVE_DAMPING = 30F;
	/** Pant legs may hang this share of their usual distance from the leg, so a cuff cannot ride up off it. */
	private static final float LEG_FIT = 0.7F;
	/** Not drawn for longer than this: the garment snaps onto the body instead of stepping from where it was left. */
	private static final long GAP_NS = 250_000_000L;
	private static final long FORGET_NS = 20_000_000_000L;

	/** One simulated tube: a part of one garment on one player. */
	private static final class Tube {
		/** Per point: whether the figure shaped it this frame. */
		final boolean[] shaped;
		/** On the debug figure: drawn as smooth patches. */
		boolean smooth;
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
			shaped = new boolean[n];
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
		if (!ClothCloaks.enabled || piece == ClothingModel.Piece.SHOES || state == null || level == null || state.isSpectator) {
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

		boolean fig = Figure.active(state.id);
		for (Part part : shirt ? SHIRT : PANTS) {
			if (!show[part.show()]) {
				continue;
			}
			float gw = part.arm() ? j.armWidth : part.w();
			float[] sections = BodyRig.garmentSections(j, part.body());
			int n = sections.length / GarmentSurface.STRIDE;
			// on the debug figure the torso and legs get a finer grid, so the cloth can follow its curves closely
			boolean curvy = fig && part.body() == BodyRig.GarmentPart.TORSO;
			float step = curvy ? FIGURE_STEP_PIXELS : STEP_PIXELS;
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
				t.smooth = curvy;
				if (part.body() == BodyRig.GarmentPart.LEG_R || part.body() == BodyRig.GarmentPart.LEG_L) {
					// Pant legs follow the leg closely: a striding leg swings back faster than a loose cuff can follow, and the
					// lagging cuff uncovered the leg under it (it looked like the skin clipping through the pants)
					t.sim.relativeDamping = LEG_RELATIVE_DAMPING;
					for (int i = 0; i < t.sim.maxDist.length; i++) {
						t.sim.maxDist[i] *= LEG_FIT;
					}
				}
				if (curvy) {
					// On the figure the torso piece is skin-tight, like a fitted top: every point over the torso itself rides its
					// rest point exactly (the figure's surface plus the garment's inflate and a margin), so it follows the bust and
					// the seat precisely and can never clip or lag; only a hem below the torso stays loose cloth, hugging closer.
					for (int r = 0; r < rows; r++) {
						boolean onTorso = t.rowPx[r] <= 12.01F;
						for (int c = 0; c < cols; c++) {
							int i = r * cols + c;
							t.sim.maxDist[i] = onTorso ? 0 : t.sim.maxDist[i] * FIGURE_FIT;
							t.sim.spring[i] = Math.min(60, t.sim.spring[i] * FIGURE_SPRING);
						}
					}
					// and keeps its smooth shape: sway against the body dies fast, so it does not crease or dent over the curves
					t.sim.relativeDamping = FIGURE_RELATIVE_DAMPING;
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
		if (figure) {
			switch (part.body()) {
				case TORSO -> figure(t, step, sections, n);
				// the right leg's own frame has the body's right as +R; the left leg is mirrored, so its +R is the body's left
				default -> {
				}
			}
		}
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

	/**
	 * The debug figure (Figure): the garment's torso rests on the bust and the seat, pushed out along the face's normal by
	 * the same shape (and this frame's bounce) the body is drawn with, so the cloth always covers it. Front columns run
	 * from the +R corner (x = 4) to -R (x = -4); back columns from -R to +R.
	 */
	private static void figure(Tube t, float step, float[] sections, int n) {
		// Every point of the torso's cloth goes where the figure puts the skin under it (Figure.body: the bust and the seat,
		// round and wrapping onto the sides). Columns run round the box: the front from the wearer's right (x 4) to left,
		// the left side from the front (z -2) to the back, the back from left to right, the right side back to front.
		int[] k = t.corners;
		for (int r = 0; r < t.rows; r++) {
			float row = t.rowPx[r];
			for (int c = 0; c < t.cols; c++) {
				float x, z;
				if (c >= k[0] && c <= k[1] && k[1] > k[0]) {
					x = 4 - 8.0F * (c - k[0]) / (k[1] - k[0]);
					z = -2;
				} else if (c > k[1] && c < k[2]) {
					x = -4;
					z = -2 + 4.0F * (c - k[1]) / (k[2] - k[1]);
				} else if (c >= k[2] && c <= k[3] && k[3] > k[2]) {
					x = -4 + 8.0F * (c - k[2]) / (k[3] - k[2]);
					z = 2;
				} else if (c > k[3]) {
					x = 4;
					z = 2 - 4.0F * (c - k[3]) / (t.cols - k[3]);
				} else {
					continue;
				}
				shapeRest(t, r * t.cols + c, x, row, z, sections, n);
			}
		}
	}

	private static final float[] SEAT_D = new float[3];

	/**
	 * Moves the cloth's rest point i the way the figure moves the skin under it (Figure.body at the torso point x across,
	 * row down, z toward the back), in the torso's own frame at that row, plus SHAPE_MARGIN out along the cloth's normal
	 * where the figure is, so the grid's straight edges between points still clear the round shapes.
	 */
	private static void shapeRest(Tube t, int i, float x, float row, float z, float[] sections, int n) {
		if (!Figure.hasFigure()) {
			return;
		}
		t.shaped[i] = false;
		Figure.body(x, row, z, SEAT_D);
		float dX = SEAT_D[0] - x, dRow = SEAT_D[1] - row, dZ = SEAT_D[2] - z;
		boolean frontBack = z >= 2 || z <= -2;
		if (frontBack) {
			// Fabric bridges the dip between the two lobes (the centre dip, the cleft): right at the centre line it stands as far
			// out as the figure does within BRIDGE_PX either side, easing to none by 1.5 px out, so the lobes' round tips keep
			// their shape (bridging across the whole lobe flattened them)
			float wB = 1 - smooth01((Math.abs(x) - 0.5F) / 1.0F);
			if (wB > 0) {
				float sign = z > 0 ? 1 : -1, bridged = dZ;
				for (int k = -2; k <= 2; k++) {
					if (k == 0) {
						continue;
					}
					Figure.body(x + k * BRIDGE_PX / 2, row, z, SEAT_D);
					bridged = sign * Math.max(sign * bridged, sign * (SEAT_D[2] - z));
				}
				dZ += (bridged - dZ) * wB;
			}
		}
		float len = (float) Math.sqrt(dX * dX + dRow * dRow + dZ * dZ);
		if (!(len > 1e-5F)) {
			return;
		}
		t.shaped[i] = true;
		// The figure's surface normal here (torso-local: x right, row down, z back), from its neighbours along the face and
		// down it: the cloth keeps its inflate and the margin off the CURVED surface, all the way round, so it stays round over
		// the tips and the undersides (off the flat box face it went flat there, and from below the skin showed)
		float e = 0.15F;
		float ax0, ay0, az0, ax1, ay1, az1;
		if (frontBack) {
			Figure.body(x - e, row, z, SEAT_D);
			ax0 = SEAT_D[0]; ay0 = SEAT_D[1]; az0 = SEAT_D[2];
			Figure.body(x + e, row, z, SEAT_D);
		} else {
			Figure.body(x, row, z - e, SEAT_D);
			ax0 = SEAT_D[0]; ay0 = SEAT_D[1]; az0 = SEAT_D[2];
			Figure.body(x, row, z + e, SEAT_D);
		}
		ax1 = SEAT_D[0]; ay1 = SEAT_D[1]; az1 = SEAT_D[2];
		Figure.body(x, row - e, z, SEAT_D);
		float bx0 = SEAT_D[0], by0 = SEAT_D[1], bz0 = SEAT_D[2];
		Figure.body(x, row + e, z, SEAT_D);
		float tax = ax1 - ax0, tay = ay1 - ay0, taz = az1 - az0;
		float tbx = SEAT_D[0] - bx0, tby = SEAT_D[1] - by0, tbz = SEAT_D[2] - bz0;
		float nlx = tay * tbz - taz * tby, nly = taz * tbx - tax * tbz, nlz = tax * tby - tay * tbx;
		// outward: the box face's own normal (front -z, back +z, sides +-x)
		float bnx = frontBack ? 0 : Math.signum(x), bnz = frontBack ? Math.signum(z) : 0;
		if (nlx * bnx + nlz * bnz < 0) {
			nlx = -nlx;
			nly = -nly;
			nlz = -nlz;
		}
		float nl = (float) Math.sqrt(nlx * nlx + nly * nly + nlz * nlz);
		if (nl > 1e-6F) {
			nlx /= nl;
			nly /= nl;
			nlz /= nl;
		} else {
			nlx = bnx;
			nly = 0;
			nlz = bnz;
		}
		// the torso's frame at this row (sections: centre, right, up, front, row; 13 floats each), between the two sections
		// around it
		int s0 = 0;
		while (s0 < n - 2 && sections[(s0 + 1) * GarmentSurface.STRIDE + 12] <= row) {
			s0++;
		}
		int a = s0 * GarmentSurface.STRIDE, b = (s0 + 1) * GarmentSurface.STRIDE;
		float span = sections[b + 12] - sections[a + 12];
		float w = span > 1e-6F ? Math.max(0, Math.min(1, (row - sections[a + 12]) / span)) : 0;
		float rx = lerp(sections[a + 3], sections[b + 3], w), ry = lerp(sections[a + 4], sections[b + 4], w), rz = lerp(sections[a + 5], sections[b + 5], w);
		float ux = lerp(sections[a + 6], sections[b + 6], w), uy = lerp(sections[a + 7], sections[b + 7], w), uz = lerp(sections[a + 8], sections[b + 8], w);
		float fx = lerp(sections[a + 9], sections[b + 9], w), fy = lerp(sections[a + 10], sections[b + 10], w), fz = lerp(sections[a + 11], sections[b + 11], w);
		// the surface normal in the world (x along the right, row down = against up, z back = against front)
		float wnx = rx * nlx - ux * nly - fx * nlz, wny = ry * nlx - uy * nly - fy * nlz, wnz = rz * nlx - uz * nly - fz * nlz;
		float wl = (float) Math.sqrt(wnx * wnx + wny * wny + wnz * wnz);
		if (wl > 1e-6F) {
			wnx /= wl;
			wny /= wl;
			wnz /= wl;
		}
		// the rest point already stands t.inflate off the flat face along the box's normal (mn): move that onto the surface's
		// normal and add the margin there (where the figure fades out the two normals agree, so this fades out too)
		float m = Math.min(1, len) * SHAPE_MARGIN, off = t.inflate + m;
		t.mx[i] += (rx * dX - ux * dRow - fx * dZ + wnx * off - t.mnx[i] * t.inflate) / 16;
		t.my[i] += (ry * dX - uy * dRow - fy * dZ + wny * off - t.mny[i] * t.inflate) / 16;
		t.mz[i] += (rz * dX - uz * dRow - fz * dZ + wnz * off - t.mnz[i] * t.inflate) / 16;
	}

	private static float smooth01(float v) {
		v = v < 0 ? 0 : (v > 1 ? 1 : v);
		return v * v * (3 - 2 * v);
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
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
				if (t.smooth) {
					// every cell of a garment on the figure is a smooth patch: no flat cells beside curved ones, so no hairline
					// cracks between them (they showed the pants or the skin behind as flickering specks)
					patch(t, r, c, vc, light, overlay, color);
					continue;
				}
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

	/** How many pieces a cell of a garment on the figure is cut into each way when drawn (patch): 2 on the half-pixel
	 * grid draws the cloth every quarter pixel along smooth curves. */
	private static final int PATCH = 2;
	private static final float[] PX = new float[(PATCH + 1) * (PATCH + 1) * 3], PN = new float[(PATCH + 1) * (PATCH + 1) * 3];
	private static final float[] Q = new float[12], DQ = new float[12];

	/**
	 * A cell over the figure, drawn as a smooth PATCH x PATCH patch: a Catmull-Rom surface through the cell's corners and
	 * their neighbours (rows clamped at the ends, columns wrapping round the tube), so the cloth curves over the bust and the
	 * seat as smoothly as the skin under it does, with no more points to simulate. It passes through the simulated points,
	 * and between them it bulges as the shape does instead of cutting straight across. Normals come from the patch's own
	 * slopes; the texture is spread bilinearly over the cell (t.uv, set by the caller).
	 */
	private static void patch(Tube t, int r, int c, VertexConsumer vc, int light, int overlay, int color) {
		SkinCloth s = t.sim;
		int cols = t.cols, rows = t.rows;
		int[] rr = {Math.max(0, r - 1), r, r + 1, Math.min(rows - 1, r + 2)};
		int[] cc = {(c - 1 + cols) % cols, c, (c + 1) % cols, (c + 2) % cols};
		// the corner normal tells which way is out
		s.normal(r * cols + c, NORMAL);
		float ox = NORMAL[0], oy = NORMAL[1], oz = NORMAL[2];
		for (int a = 0; a <= PATCH; a++) {
			float v = (float) a / PATCH;
			for (int b = 0; b <= PATCH; b++) {
				float u = (float) b / PATCH;
				// along each of the 4 rows across (u), then down (v); and the slopes both ways
				for (int k = 0; k < 4; k++) {
					int o0 = rr[k] * cols;
					for (int d = 0; d < 3; d++) {
						float[] arr = d == 0 ? s.drawX : d == 1 ? s.drawY : s.drawZ;
						float p0 = arr[o0 + cc[0]], p1 = arr[o0 + cc[1]], p2 = arr[o0 + cc[2]], p3 = arr[o0 + cc[3]];
						Q[k * 3 + d] = cr(p0, p1, p2, p3, u);
						DQ[k * 3 + d] = crd(p0, p1, p2, p3, u);
					}
				}
				int o = (a * (PATCH + 1) + b) * 3;
				float dux = 0, duy = 0, duz = 0, dvx = 0, dvy = 0, dvz = 0;
				for (int d = 0; d < 3; d++) {
					PX[o + d] = cr(Q[d], Q[3 + d], Q[6 + d], Q[9 + d], v);
					float du = cr(DQ[d], DQ[3 + d], DQ[6 + d], DQ[9 + d], v);
					float dv = crd(Q[d], Q[3 + d], Q[6 + d], Q[9 + d], v);
					if (d == 0) {
						dux = du;
						dvx = dv;
					} else if (d == 1) {
						duy = du;
						dvy = dv;
					} else {
						duz = du;
						dvz = dv;
					}
				}
				float nx = duy * dvz - duz * dvy, ny = duz * dvx - dux * dvz, nz = dux * dvy - duy * dvx;
				float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
				if (len > 1e-9F) {
					if (nx * ox + ny * oy + nz * oz < 0) {
						len = -len;
					}
					PN[o] = nx / len;
					PN[o + 1] = ny / len;
					PN[o + 2] = nz / len;
				} else {
					PN[o] = ox;
					PN[o + 1] = oy;
					PN[o + 2] = oz;
				}
			}
		}
		float[] uv = t.uv;
		for (int a = 0; a < PATCH; a++) {
			for (int b = 0; b < PATCH; b++) {
				patchVertex(a, b, uv, vc, light, overlay, color);
				patchVertex(a, b + 1, uv, vc, light, overlay, color);
				patchVertex(a + 1, b + 1, uv, vc, light, overlay, color);
				patchVertex(a + 1, b, uv, vc, light, overlay, color);
			}
		}
	}

	/** One patch vertex: its position and normal from the patch, its texture bilinear over the cell's corners
	 * (uv: (c,r), (c+1,r), (c+1,r+1), (c,r+1)). */
	private static void patchVertex(int a, int b, float[] uv, VertexConsumer vc, int light, int overlay, int color) {
		int o = (a * (PATCH + 1) + b) * 3;
		float u = (float) b / PATCH, v = (float) a / PATCH;
		float tu = (uv[0] * (1 - u) + uv[2] * u) * (1 - v) + (uv[6] * (1 - u) + uv[4] * u) * v;
		float tv = (uv[1] * (1 - u) + uv[3] * u) * (1 - v) + (uv[7] * (1 - u) + uv[5] * u) * v;
		vc.addVertex(PX[o] + offX, PX[o + 1] + offY, PX[o + 2] + offZ, color, tu / 64.0F, tv / 32.0F, overlay, light, PN[o], PN[o + 1],
			PN[o + 2]);
	}

	/** Catmull-Rom between p1 and p2 at t (0..1), with p0 and p3 their neighbours. */
	private static float cr(float p0, float p1, float p2, float p3, float t) {
		// exactly the end points at the ends, so neighbouring patches share their edges bit for bit (no hairline cracks)
		if (t <= 0) {
			return p1;
		}
		if (t >= 1) {
			return p2;
		}
		return 0.5F * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t * t * t);
	}

	/** Its slope in t. */
	private static float crd(float p0, float p1, float p2, float p3, float t) {
		return 0.5F * ((-p0 + p2) + 2 * (2 * p0 - 5 * p1 + 4 * p2 - p3) * t + 3 * (-p0 + 3 * p1 - 3 * p2 + p3) * t * t);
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
	}

	/** Drops every tube (cloth off, resource reload: the fits may have changed). */
	public static void clear() {
		TUBES.clear();
		AIR.clear();
	}
}
