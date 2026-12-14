package com.mzcod.tacticalmovement.client.cosmetics.physics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzcod.tacticalmovement.client.cutscene.body.BodyRig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Draws the debug figure (Figure) on the body: the bust on the front of the torso and the seat on the back, as finely
 * gridded bumps in the player's own skin (and its outer jacket layer), standing just proud of the torso so the flat faces
 * underneath never show through. The seat stays within the back of the torso; where a bump still meets the edge of a face
 * (the bust's sides) a thin wall closes it, so no gap shows from the side.
 */
public final class FigureLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Grid step (pixels) over the face. */
	private static final float STEP = 0.5F;
	/** Drawn this far off the flat face (pixels), so the bumps' flat edges never fight with it. */
	private static final float PROUD = 0.02F;
	/** How much smaller (pixels) the figure is drawn under a cloth shirt or pants (as PlayerRig draws the body). */
	private static final float UNDER_CLOTH_INSET = 0.25F;
	private static final Vector3f V = new Vector3f();
	private static final Vector3f P = new Vector3f();
	private static final Vector3f N = new Vector3f();

	public FigureLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		if (!Figure.active(state.id) || state.isInvisible) {
			return;
		}
		PlayerModel body = getParentModel();
		poseStack.pushPose();
		body.root().translateAndRotate(poseStack);
		body.body.translateAndRotate(poseStack);
		// The soft parts follow the chest, in the world, and bounce with each step
		Matrix4f m = poseStack.last().pose();
		Vec3 cam = Minecraft.getInstance().gameRenderer.mainCamera().position();
		m.transformPosition(0, 6.0F / 16, 0, V);
		float px = (float) (V.x + cam.x), py = (float) (V.y + cam.y), pz = (float) (V.z + cam.z);
		Vector3f r = m.transformDirection(-1, 0, 0, new Vector3f()).normalize();
		Vector3f u = m.transformDirection(0, -1, 0, new Vector3f()).normalize();
		Vector3f f = m.transformDirection(0, 0, -1, new Vector3f()).normalize();
		Figure.update(System.nanoTime(), px, py, pz, r.x, r.y, r.z, u.x, u.y, u.z, f.x, f.y, f.z, state.walkAnimationPos,
			state.walkAnimationSpeed);

		Identifier skin = state.skin.body().texturePath();
		// Under a cloth shirt or pants the figure is drawn a little smaller and without the outer layer, as the body is
		// (PlayerRig), so a fitted garment never shows the skin through it
		boolean covered = GarmentPhysics.wearsCloth(state, true) || GarmentPhysics.wearsCloth(state, false);
		boolean jacket = state.showJacket && !covered;
		float base = covered ? -UNDER_CLOTH_INSET : 0;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skin), (pose, vc) -> {
			face(pose, vc, light, FigureShape.Face.FRONT, base, 20);
			if (Figure.hasSeat()) {
				seat(pose, vc, light, base, 20);
			}
			if (jacket) {
				face(pose, vc, light, FigureShape.Face.FRONT, 0.25F, 36);
				if (Figure.hasSeat()) {
					seat(pose, vc, light, 0.25F, 36);
				}
			}
		});
		poseStack.popPose();

	}

	/**
	 * One face of the torso where the figure is, in the body part's frame (pixels / 16; the player's right is -x, up -y,
	 * front -z), skinned like BodyRig's torso box (front u 20..28, back u 32..40; v0 = the row's texture row).
	 */
	private static void face(PoseStack.Pose pose, VertexConsumer vc, int light, FigureShape.Face face, float inflate, float v0) {
		boolean front = face == FigureShape.Face.FRONT;
		for (float row = 0; row < 12; row += STEP) {
			for (float x = -4; x < 4; x += STEP) {
				// only the cells the figure raises (the rest of the face is the body's own box)
				if (Figure.bump(face, x, row) <= 0 && Figure.bump(face, x + STEP, row) <= 0 && Figure.bump(face, x, row + STEP) <= 0
					&& Figure.bump(face, x + STEP, row + STEP) <= 0) {
					continue;
				}
				if (front) {
					corner(pose, vc, light, face, inflate, v0, x, row);
					corner(pose, vc, light, face, inflate, v0, x, row + STEP);
					corner(pose, vc, light, face, inflate, v0, x + STEP, row + STEP);
					corner(pose, vc, light, face, inflate, v0, x + STEP, row);
				} else {
					corner(pose, vc, light, face, inflate, v0, x, row);
					corner(pose, vc, light, face, inflate, v0, x + STEP, row);
					corner(pose, vc, light, face, inflate, v0, x + STEP, row + STEP);
					corner(pose, vc, light, face, inflate, v0, x, row + STEP);
				}
			}
		}
		// The edges: the sides (x = -4 and 4) of both faces, and the bottom of the back, where the seat stands out
		for (float row = 0; row < 12; row += STEP) {
			for (int s = -1; s <= 1; s += 2) {
				float b0 = Figure.bump(face, 4 * s, row), b1 = Figure.bump(face, 4 * s, row + STEP);
				if (b0 > 0 || b1 > 0) {
					float lx = -s * (4 + inflate);
					float u = front ? 20 + (4 - 4 * s) + s * 0.5F : 32 + (4 * s + 4) - s * 0.5F; // the edge texel, half a pixel in
					float base = 2 + inflate + PROUD;
					float zs = front ? -1 : 1;
					wall(pose, vc, light, lx, row, zs * base, lx, row + STEP, zs * base, lx, row + STEP, zs * (base + b1), lx, row,
						zs * (base + b0), -s, 0, 0, u, v0 + row, u, v0 + row + STEP);
				}
			}
		}
		if (!front) {
			for (float x = -4; x < 4; x += STEP) {
				float b0 = Figure.bump(face, x, 12), b1 = Figure.bump(face, x + STEP, 12);
				if (b0 > 0 || b1 > 0) {
					float base = 2 + inflate + PROUD;
					float v = v0 + 11.5F;
					wall(pose, vc, light, -x, 12, base, -(x + STEP), 12, base, -(x + STEP), 12, base + b1, -x, 12, base + b0, 0, 1, 0,
						32 + (x + 4), v, 32 + (x + STEP + 4), v);
				}
			}
		}
	}

	/** The seat's three faces: the back, and the back halves of the right and left sides (the hips). */
	private static final int BACK = 0, RIGHT = 1, LEFT = 2;
	private static final float[] SEAT_A = new float[3], SEAT_B = new float[3], SEAT_C = new float[3], SEAT_D = new float[3];
	private static final float[] NA = new float[3], NB = new float[3], NC = new float[3], ND = new float[3];

	/**
	 * The seat (Figure.seat: two round cheeks that wrap onto the sides of the hips) over the back of the torso and the back
	 * halves of its sides, in the skin (inflate 0: the body, 0.25 with v0 36: the jacket layer). Each point of the torso's
	 * surface is moved where the seat puts it; the back and side faces move the shared corner points identically, so they
	 * meet with no gap. Cells the seat leaves alone are not drawn (the body's own box is there).
	 */
	private static void seat(PoseStack.Pose pose, VertexConsumer vc, int light, float inflate, float v0) {
		for (int f = BACK; f <= LEFT; f++) {
			float aMin = f == BACK ? -4 : 0, aMax = f == BACK ? 4 : 2;
			for (float row = 6; row < 12; row += STEP) {
				for (float a = aMin; a < aMax; a += STEP) {
					boolean ma = seatPoint(f, a, row, inflate, SEAT_A), mb = seatPoint(f, a + STEP, row, inflate, SEAT_B);
					boolean mc = seatPoint(f, a + STEP, row + STEP, inflate, SEAT_C), md = seatPoint(f, a, row + STEP, inflate, SEAT_D);
					if (!ma && !mb && !mc && !md) {
						continue;
					}
					seatNormal(f, a, row, inflate, NA);
					seatNormal(f, a + STEP, row, inflate, NB);
					seatNormal(f, a + STEP, row + STEP, inflate, NC);
					seatNormal(f, a, row + STEP, inflate, ND);
					seatVertex(pose, vc, light, f, a, row, v0, SEAT_A, NA);
					seatVertex(pose, vc, light, f, a + STEP, row, v0, SEAT_B, NB);
					seatVertex(pose, vc, light, f, a + STEP, row + STEP, v0, SEAT_C, NC);
					seatVertex(pose, vc, light, f, a, row + STEP, v0, SEAT_D, ND);
				}
			}
		}
	}

	/**
	 * Where the point a across face f (back: x -4..4 toward the wearer's right; sides: z 0..2 toward the back) at row goes,
	 * in the part's frame (pixels: the player's right is -x, back is +z), drawn PROUD off the surface and inflated for the
	 * outer layer. True if the seat moved it.
	 */
	private static boolean seatPoint(int f, float a, float row, float inflate, float[] out) {
		float x = f == BACK ? a : f == RIGHT ? 4 : -4;
		float z = f == BACK ? 2 : a;
		Figure.seat(x, row, z, out);
		boolean moved = out[0] != x || out[1] != row || out[2] != z;
		float grow = inflate + PROUD;
		// grow the box the way the outer layer grows it, so the faces still meet at the corners
		float ox = out[0] + (f == BACK ? x / 4 * grow : Math.signum(x) * grow);
		float oz = out[2] + (f == BACK ? grow : z / 2 * grow);
		out[0] = -ox; // the part's frame has the player's right at -x
		out[2] = oz;
		return moved;
	}

	/** The surface normal at a seat point, from its neighbours, pointing out of the body (the part's frame). */
	private static void seatNormal(int f, float a, float row, float inflate, float[] n) {
		float[] p = new float[3], q = new float[3], r = new float[3], t = new float[3];
		seatPoint(f, a - 0.1F, row, inflate, p);
		seatPoint(f, a + 0.1F, row, inflate, q);
		seatPoint(f, a, row - 0.1F, inflate, r);
		seatPoint(f, a, row + 0.1F, inflate, t);
		float ux = q[0] - p[0], uy = q[1] - p[1], uz = q[2] - p[2];
		float wx = t[0] - r[0], wy = t[1] - r[1], wz = t[2] - r[2];
		float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
		// out of the body: +z on the back, the wearer's right (-x in this frame) on the right side, +x on the left
		float ox = f == RIGHT ? -1 : f == LEFT ? 1 : 0, oz = f == BACK ? 1 : 0;
		if (nx * ox + nz * oz < 0) {
			nx = -nx;
			ny = -ny;
			nz = -nz;
		}
		float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (!(len > 1e-6F)) {
			n[0] = ox;
			n[1] = 0;
			n[2] = oz;
			return;
		}
		n[0] = nx / len;
		n[1] = ny / len;
		n[2] = nz / len;
	}

	/** One seat vertex, skinned like the torso box: back u 32..40, right side u 16 (back) .. 20, left side u 32 (back) .. 28. */
	private static void seatVertex(PoseStack.Pose pose, VertexConsumer vc, int light, int f, float a, float row, float v0, float[] p,
		float[] n) {
		float u = f == BACK ? 32 + (a + 4) : f == RIGHT ? 16 + (2 - a) : 28 + (a + 2);
		vertex(pose, vc, light, p[0], p[1], p[2], n[0], n[1], n[2], u, v0 + row);
	}

	private static void corner(PoseStack.Pose pose, VertexConsumer vc, int light, FigureShape.Face face, float inflate, float v0, float x,
		float row) {
		boolean front = face == FigureShape.Face.FRONT;
		float out = 2 + inflate + PROUD + Figure.bump(face, x, row);
		// x is across the face toward the body's right (-x in the part's frame)
		float lx = -x - Math.signum(x) * inflate, ly = row, lz = front ? -out : out;
		float u = front ? 20 + (4 - x) : 32 + (x + 4);
		// the normal: the face's, tilted by the slope of the bump
		float sx = (Figure.bump(face, x + 0.1F, row) - Figure.bump(face, x - 0.1F, row)) / 0.2F;
		float sr = (Figure.bump(face, x, row + 0.1F) - Figure.bump(face, x, row - 0.1F)) / 0.2F;
		float nz = front ? -1 : 1;
		vertex(pose, vc, light, lx, ly, lz, sx, sr, nz, u, v0 + row);
	}


	/** A quad closing an edge, four corners in the part's frame (pixels), with one normal: corners 0 and 3 (one end of
	 * the edge) take the texture point (ua, va), corners 1 and 2 (the other end) take (ub, vb). */
	private static void wall(PoseStack.Pose pose, VertexConsumer vc, int light, float x0, float y0, float z0, float x1, float y1, float z1,
		float x2, float y2, float z2, float x3, float y3, float z3, float nx, float ny, float nz, float ua, float va, float ub, float vb) {
		vertex(pose, vc, light, x0, y0, z0, nx, ny, nz, ua, va);
		vertex(pose, vc, light, x1, y1, z1, nx, ny, nz, ub, vb);
		vertex(pose, vc, light, x2, y2, z2, nx, ny, nz, ub, vb);
		vertex(pose, vc, light, x3, y3, z3, nx, ny, nz, ua, va);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vc, int light, float lx, float ly, float lz, float nx, float ny, float nz,
		float u, float v) {
		N.set(nx, ny, nz).normalize();
		// the torso narrows at the waist in human mode: the figure on it narrows the same way
		lx *= BodyRig.waistWidth(ly);
		lz *= BodyRig.waistDepth(ly);
		pose.pose().transformPosition(lx / 16, ly / 16, lz / 16, P);
		pose.transformNormal(N.x, N.y, N.z, N);
		vc.addVertex(P.x, P.y, P.z, 0xFFFFFFFF, u / 64.0F, v / 64.0F, OverlayTexture.NO_OVERLAY, light, N.x, N.y, N.z);
	}
}
