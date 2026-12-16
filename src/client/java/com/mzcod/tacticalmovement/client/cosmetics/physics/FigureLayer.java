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
 * Keeps each figure player's bounce running (Figure.Shape.update), once a frame from where its chest is drawn. The
 * figure's skin itself is drawn by the torso mesh (BodyRig, PartMesh) with the rest of the body.
 */
public final class FigureLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final Vector3f V = new Vector3f();
	private static final Vector3f R = new Vector3f(), U = new Vector3f(), F = new Vector3f();
	private static final Vector3f P = new Vector3f();
	private static final Vector3f N = new Vector3f();

	public FigureLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		Figure.Shape figure = state.isInvisible ? null : Figure.of(state);
		if (figure == null) {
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
		Vector3f r = m.transformDirection(-1, 0, 0, R).normalize();
		Vector3f u = m.transformDirection(0, -1, 0, U).normalize();
		Vector3f f = m.transformDirection(0, 0, -1, F).normalize();
		// the shake's beat drives the bounce too (the hips pop far more than the chest moves)
		float shake = com.mzcod.tacticalmovement.client.animation.FigurePoses.weightOf(state,
			com.mzcod.tacticalmovement.client.animation.ShakeAnim.POSE);
		figure.shake(shake, com.mzcod.tacticalmovement.client.animation.ShakeAnim.phase(state),
			com.mzcod.tacticalmovement.client.animation.FigurePoses.lastFlipped ? -1.0F : 1.0F);
		figure.update(System.nanoTime(), px, py, pz, r.x, r.y, r.z, u.x, u.y, u.z, f.x, f.y, f.z, state.walkAnimationPos,
			state.walkAnimationSpeed);

		// the figure's skin is drawn by the torso mesh (BodyRig, PartMesh) with the rest of the body; this layer only keeps
		// the soft parts' physics running
		poseStack.popPose();
	}
}
