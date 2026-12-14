package com.mzcod.tacticalmovement.client.cosmetics.physics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
 * underneath never show through.
 */
public final class FigureLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Grid step (pixels) over the face. */
	private static final float STEP = 0.5F;
	/** Drawn this far off the flat face (pixels), so the bumps' flat edges never fight with it. */
	private static final float PROUD = 0.02F;
	private static final Vector3f V = new Vector3f();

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
		// The soft parts follow the chest, in the world
		Matrix4f m = poseStack.last().pose();
		Vec3 cam = Minecraft.getInstance().gameRenderer.mainCamera().position();
		m.transformPosition(0, 6.0F / 16, 0, V);
		float px = (float) (V.x + cam.x), py = (float) (V.y + cam.y), pz = (float) (V.z + cam.z);
		Vector3f r = m.transformDirection(-1, 0, 0, new Vector3f()).normalize();
		Vector3f u = m.transformDirection(0, -1, 0, new Vector3f()).normalize();
		Vector3f f = m.transformDirection(0, 0, -1, new Vector3f()).normalize();
		Figure.update(System.nanoTime(), px, py, pz, r.x, r.y, r.z, u.x, u.y, u.z, f.x, f.y, f.z);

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
		Vector3f n = new Vector3f(sx, sr, nz).normalize();
		Vector3f p = pose.pose().transformPosition(lx / 16, ly / 16, lz / 16, new Vector3f());
		Vector3f nn = pose.transformNormal(n.x, n.y, n.z, new Vector3f());
		vc.addVertex(p.x, p.y, p.z, 0xFFFFFFFF, u / 64.0F, (v0 + row) / 64.0F, OverlayTexture.NO_OVERLAY, light, nn.x, nn.y, nn.z);
	}
}
