package com.mzcod.tacticalmovement.client.cosmetics.physics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import com.mzcod.tacticalmovement.client.cutscene.body.BodyRig;
import net.minecraft.client.model.geom.ModelPart;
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
 * underneath never show through. The seat carries on over the tops of the legs (Figure.legBump, skin and pants layer), and
 * where a bump meets the edge of a face (the torso's sides, the bottom of the seat, the top of a thigh) a thin wall closes
 * it, so no gap shows from the side or when a leg swings away.
 */
public final class FigureLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Grid step (pixels) over the face. */
	private static final float STEP = 0.5F;
	/** Drawn this far off the flat face (pixels), so the bumps' flat edges never fight with it. */
	private static final float PROUD = 0.02F;
	/** How far down a thigh the seat reaches (FigureLegShape tucks back in by row 3.5). */
	private static final float LEG_ROWS = 3.5F;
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
		boolean jacket = state.showJacket;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skin), (pose, vc) -> {
			face(pose, vc, light, FigureShape.Face.FRONT, 0, 20);
			face(pose, vc, light, FigureShape.Face.BACK, 0, 20);
			if (jacket) {
				face(pose, vc, light, FigureShape.Face.FRONT, 0.25F, 36);
				face(pose, vc, light, FigureShape.Face.BACK, 0.25F, 36);
			}
		});
		poseStack.popPose();

		// The seat over the tops of the legs: the back face of each leg box (pixels: x -2..2, z = 2), skinned like the legs
		// (right leg back u 12..16 v 20; left leg u 28..32 v 52; pants: right u 12 v 36, left u 12 v 52)
		leg(poseStack, collector, light, body, body.rightLeg, skin, 2, 12, 20, state.showRightPants, 12, 36);
		leg(poseStack, collector, light, body, body.leftLeg, skin, -2, 28, 52, state.showLeftPants, 12, 52);
	}

	private static void leg(PoseStack poseStack, SubmitNodeCollector collector, int light, PlayerModel body, ModelPart leg, Identifier skin,
		float legCentre, float u0, float v0, boolean pants, float pu0, float pv0) {
		// With joined limbs (BodyRig.joinLimbs) the top of the leg sits in the pelvis's frame and bends into the leg's own over
		// JOIN_ROWS pixels: join maps a point of the leg's frame to where it would be on a leg hanging straight from the pelvis
		Matrix4f join = null;
		if (BodyRig.joinLimbs) {
			poseStack.pushPose();
			body.root().translateAndRotate(poseStack);
			body.body.translateAndRotate(poseStack);
			Matrix4f pelvis = new Matrix4f(poseStack.last().pose());
			poseStack.popPose();
			poseStack.pushPose();
			body.root().translateAndRotate(poseStack);
			leg.translateAndRotate(poseStack);
			Matrix4f legPose = new Matrix4f(poseStack.last().pose());
			poseStack.popPose();
			// where BodyRig puts the leg's top: under the torso, 1.9 pixels to the leg's side (the body's right is -x)
			pelvis.translate(-Math.signum(legCentre) * 1.9F / 16, 12.0F / 16, 0);
			join = legPose.invert(new Matrix4f()).mul(pelvis);
		}
		Matrix4f j = join;
		poseStack.pushPose();
		body.root().translateAndRotate(poseStack);
		leg.translateAndRotate(poseStack);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skin), (pose, vc) -> {
			legFace(pose, vc, light, legCentre, 0, u0, v0, j);
			if (pants) {
				legFace(pose, vc, light, legCentre, 0.25F, pu0, pv0, j);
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

	/**
	 * The back of a leg where the seat carries over it (rows 0..3.5), in the leg part's frame (pixels / 16; the player's
	 * right is -x, down +y, back +z), with a wall across the top of the thigh where it meets the torso. u0, v0: the top
	 * left of the back face in the skin.
	 */
	private static void legFace(PoseStack.Pose pose, VertexConsumer vc, int light, float legCentre, float inflate, float u0, float v0,
		Matrix4f join) {
		for (float row = 0; row < LEG_ROWS; row += STEP) {
			for (float x = -2; x < 2; x += STEP) {
				if (Figure.legBump(legCentre, x, row) <= 0 && Figure.legBump(legCentre, x + STEP, row) <= 0
					&& Figure.legBump(legCentre, x, row + STEP) <= 0 && Figure.legBump(legCentre, x + STEP, row + STEP) <= 0) {
					continue;
				}
				legCorner(pose, vc, light, legCentre, inflate, u0, v0, join, x, row);
				legCorner(pose, vc, light, legCentre, inflate, u0, v0, join, x + STEP, row);
				legCorner(pose, vc, light, legCentre, inflate, u0, v0, join, x + STEP, row + STEP);
				legCorner(pose, vc, light, legCentre, inflate, u0, v0, join, x, row + STEP);
			}
		}
		float base = 2 + inflate + PROUD;
		for (float x = -2; x < 2; x += STEP) {
			float b0 = Figure.legBump(legCentre, x, 0), b1 = Figure.legBump(legCentre, x + STEP, 0);
			if (b0 > 0 || b1 > 0) {
				float v = v0 + 0.5F;
				Vector3f a = joined(join, -x, 0, base), b = joined(join, -(x + STEP), 0, base);
				Vector3f c = joined(join, -(x + STEP), 0, base + b1), d = joined(join, -x, 0, base + b0);
				wall(pose, vc, light, a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z, d.x, d.y, d.z, 0, -1, 0, u0 + (x + 2), v, u0 + (x + STEP + 2), v);
			}
		}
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

	private static void legCorner(PoseStack.Pose pose, VertexConsumer vc, int light, float legCentre, float inflate, float u0, float v0,
		Matrix4f join, float x, float row) {
		float out = 2 + inflate + PROUD + Figure.legBump(legCentre, x, row);
		float lx = -x - Math.signum(x) * inflate;
		float sx = (Figure.legBump(legCentre, x + 0.1F, row) - Figure.legBump(legCentre, x - 0.1F, row)) / 0.2F;
		float sr = (Figure.legBump(legCentre, x, row + 0.1F) - Figure.legBump(legCentre, x, row - 0.1F)) / 0.2F;
		Vector3f p = joined(join, lx, row, out);
		vertex(pose, vc, light, p.x, p.y, p.z, sx, sr, 1, u0 + (x + 2), v0 + row);
	}

	/**
	 * A point of the leg's frame (pixels) with joined limbs: blended from where it sits on a leg hanging straight from the
	 * pelvis (join) at the hip into the leg itself by BodyRig.JOIN_ROWS down, as BodyRig bends the leg; as is without join.
	 */
	private static Vector3f joined(Matrix4f join, float lx, float row, float lz) {
		Vector3f p = new Vector3f(lx, row, lz);
		if (join == null) {
			return p;
		}
		float w = Math.min(1, Math.max(0, row / BodyRig.JOIN_ROWS));
		Vector3f h = join.transformPosition(lx / 16, row / 16, lz / 16, new Vector3f()).mul(16);
		return h.lerp(p, w);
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
		pose.pose().transformPosition(lx / 16, ly / 16, lz / 16, P);
		pose.transformNormal(N.x, N.y, N.z, N);
		vc.addVertex(P.x, P.y, P.z, 0xFFFFFFFF, u / 64.0F, v / 64.0F, OverlayTexture.NO_OVERLAY, light, N.x, N.y, N.z);
	}
}
