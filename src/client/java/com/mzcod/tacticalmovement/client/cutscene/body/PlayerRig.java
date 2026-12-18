package com.mzcod.tacticalmovement.client.cutscene.body;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Draws the player model with the bending body instead of its boxes. Every animation still poses the model the usual way
 * (stances, transitions, the sword, the pose editor); this reads where that put each joint (shoulder, elbow, hand; hip,
 * knee, foot; the torso and head) and draws the skin over them with limbs that bend smoothly at the elbow and knee.
 */
public final class PlayerRig {
	/** Whether a player model is slim-armed (the model's own flag). */
	public interface SlimAccess {
		boolean tacticalMovement$slim();

		/** The state the model was last posed for (null before the first pose). */
		net.minecraft.client.renderer.entity.state.AvatarRenderState tacticalMovement$posedFor();
	}

	/** How much smaller (pixels) the skin is drawn under a cloth shirt or pants, so the cloth always has room over it. */
	private static final float UNDER_CLOTH_INSET = 0.25F;

	public static boolean enabled = true;

	private PlayerRig() {
	}

	/** The transform of a part (through its parents) from the model's root space, in blocks. */
	private static Matrix4f pose(ModelPart root, ModelPart... chain) {
		PoseStack ps = new PoseStack();
		root.translateAndRotate(ps);
		for (ModelPart p : chain) {
			p.translateAndRotate(ps);
		}
		return new Matrix4f(ps.last().pose());
	}

	private static Vec3 at(Matrix4f m, float px, float py, float pz) {
		Vector3f v = m.transformPosition(px / 16.0F, py / 16.0F, pz / 16.0F, new Vector3f());
		return new Vec3(v.x, v.y, v.z);
	}

	private static Vec3 dir(Matrix4f m, float x, float y, float z) {
		Vector3f v = m.transformDirection(x, y, z, new Vector3f());
		return new Vec3(v.x, v.y, v.z).normalize();
	}

	/** Draws the posed model. False if it can't (no elbows/knees on this model): then it is drawn the normal way. */
	public static boolean draw(PlayerModel m, PoseStack poseStack, VertexConsumer vc, int light, int overlay, int color) {
		if (!enabled || !m.rightArm.hasChild("right_forearm") || !m.leftArm.hasChild("left_forearm") || !m.rightLeg.hasChild("right_shin")
			|| !m.leftLeg.hasChild("left_shin")) {
			return false;
		}
		if (m instanceof SlimAccess posed && com.mzcod.tacticalmovement.client.npc.FakePlayers.is(posed.tacticalMovement$posedFor())) {
			return false; // a plugin's NPC: the plain Minecraft body
		}
		ModelPart root = m.root();
		boolean slim = m instanceof SlimAccess a && a.tacticalMovement$slim();
		float aw = slim ? 3 : 4;
		BodyRig.Joints j = new BodyRig.Joints();
		j.armWidth = aw;
		// Model space: the entity's right is -X, up is -Y, its front is -Z
		Matrix4f body = pose(root, m.body);
		j.neck = at(body, 0, 0, 0);
		j.pelvis = at(body, 0, 12, 0);
		j.mid = j.neck.lerp(j.pelvis, 0.5);
		j.cR = j.mR = j.pR = dir(body, -1, 0, 0);
		j.cU = j.mU = j.pU = dir(body, 0, -1, 0);
		j.cF = j.mF = j.pF = dir(body, 0, 0, -1);
		Matrix4f head = pose(root, m.head);
		j.hR = dir(head, -1, 0, 0);
		j.hU = dir(head, 0, -1, 0);
		j.hF = dir(head, 0, 0, -1);
		// The head box sits on its own pivot (it can be moved apart from the torso's top, e.g. lying prone)
		Vec3 headBase = at(head, 0, 0, 0);
		// Arms: the box centre line, from the top of the upper arm, through the elbow, to the end of the forearm
		float cr = slim ? -0.5F : -1.0F, cl = slim ? 0.5F : 1.0F;
		Matrix4f armR = pose(root, m.rightArm), foreR = pose(root, m.rightArm, m.rightArm.getChild("right_forearm"));
		Matrix4f armL = pose(root, m.leftArm), foreL = pose(root, m.leftArm, m.leftArm.getChild("left_forearm"));
		j.shoulderR = at(armR, cr, -2, 0);
		j.elbowR = at(foreR, cr, 0, 0);
		j.handR = at(foreR, cr, 6, 0);
		j.shoulderL = at(armL, cl, -2, 0);
		j.elbowL = at(foreL, cl, 0, 0);
		j.handL = at(foreL, cl, 6, 0);
		j.elbowPoleR = dir(armR, 0, 0, 1);
		j.elbowPoleL = dir(armL, 0, 0, 1);
		// Legs: hip, knee (the shin's pivot), foot
		Matrix4f legR = pose(root, m.rightLeg), shinR = pose(root, m.rightLeg, m.rightLeg.getChild("right_shin"));
		Matrix4f legL = pose(root, m.leftLeg), shinL = pose(root, m.leftLeg, m.leftLeg.getChild("left_shin"));
		j.hipR = at(legR, 0, 0, 0);
		j.kneeR = at(shinR, 0, 0, 0);
		j.footR = at(shinR, 0, 6, 0);
		j.hipL = at(legL, 0, 0, 0);
		j.kneeL = at(shinL, 0, 0, 0);
		j.footL = at(shinL, 0, 6, 0);
		j.kneePoleR = dir(legR, 0, 0, -1);
		j.kneePoleL = dir(legL, 0, 0, -1);
		j.torsoTop = j.neck;
		j.neck = headBase;
		boolean[] show = {m.head.visible, m.body.visible, m.rightArm.visible, m.leftArm.visible, m.rightLeg.visible, m.leftLeg.visible,
			m.hat.visible, m.jacket.visible, m.rightSleeve.visible, m.leftSleeve.visible, m.rightPants.visible, m.leftPants.visible};
		// This player's female figure (slim skins), and with it joined limbs and the human profile: set for this draw only, so
		// every player drawn this frame gets their own (BodyRig, GarmentPhysics read them while it draws)
		net.minecraft.client.renderer.entity.state.AvatarRenderState drawn = m instanceof com.mzcod.tacticalmovement.client.cosmetics.ClothingModel c
			? c.posedFor() : m instanceof SlimAccess a ? a.tacticalMovement$posedFor() : null;
		com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.Shape figure = com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.of(drawn);
		boolean wasJoined = BodyRig.joinLimbs, wasHuman = BodyRig.humanBody;
		BodyRig.joinLimbs = com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.joins(figure);
		BodyRig.humanBody = com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.human(figure);
		int wasDetail = BodyRig.detail;
		BodyRig.detail = detailFor(drawn);
		try {
			drawPosed(m, poseStack, vc, j, show, drawn, figure, light, overlay, color);
		} finally {
			BodyRig.joinLimbs = wasJoined;
			BodyRig.humanBody = wasHuman;
			BodyRig.detail = wasDetail;
		}
		return true;
	}

	/** Within this many blocks of the camera a figure is drawn at full detail, within the second at medium, beyond at low
	 * (BodyRig.detail): far figures are a few pixels tall, and full detail for every player on a server cost frames. */
	private static final double HIGH_DETAIL_BLOCKS = 8, MEDIUM_DETAIL_BLOCKS = 20;

	/** How finely to draw this player's figure: by distance from the camera; the dressing room's character always full. */
	private static int detailFor(net.minecraft.client.renderer.entity.state.AvatarRenderState state) {
		if (state == null || state.id == com.mzcod.tacticalmovement.client.cosmetics.FigurePose.ID) {
			return BodyRig.HIGH;
		}
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		net.minecraft.world.phys.Vec3 cam = mc.gameRenderer.mainCamera().position();
		double dx = state.x - cam.x, dy = state.y - cam.y, dz = state.z - cam.z, d2 = dx * dx + dy * dy + dz * dz;
		if (!Double.isFinite(d2)) {
			return BodyRig.HIGH;
		}
		return d2 < HIGH_DETAIL_BLOCKS * HIGH_DETAIL_BLOCKS ? BodyRig.HIGH
			: d2 < MEDIUM_DETAIL_BLOCKS * MEDIUM_DETAIL_BLOCKS ? BodyRig.MEDIUM : BodyRig.LOW;
	}

	private static void drawPosed(PlayerModel m, PoseStack poseStack, VertexConsumer vc, BodyRig.Joints j, boolean[] show,
		net.minecraft.client.renderer.entity.state.AvatarRenderState state,
		com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.Shape figure, int light, int overlay, int color) {
		if (m instanceof com.mzcod.tacticalmovement.client.cosmetics.ClothingModel clothing) {
			// in the world shirts and pants are cloth (cosmetics.physics); elsewhere, and shoes, the rigid garment
			BodyRig.meshShape = figure;
			try {
				if (!com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.draw(poseStack.last(), vc, j, show, clothing, light,
					overlay, color)) {
					BodyRig.drawClothing(poseStack.last(), vc, j, show, clothing.piece(), light, overlay, color);
				}
			} finally {
				BodyRig.meshShape = null;
			}
		} else {
			// Under a cloth shirt or pants the skin (and its outer layer) would poke through the cloth wherever the cloth lags
			// the body (a swinging cuff, a hem): draw it a little smaller there, and leave its outer layer out
			boolean shirt = state != null && com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.wearsCloth(state, true);
			boolean pants = state != null && com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.wearsCloth(state, false);
			BodyRig.torsoInset = shirt || pants ? UNDER_CLOTH_INSET : 0;
			BodyRig.legInset = pants ? UNDER_CLOTH_INSET : 0;
			// the figure's torso is one mesh with its clothing layers (the inset is for the box torso only)
			BodyRig.meshShape = figure;
			if (BodyRig.meshShape != null) {
				BodyRig.legInset = 0;
			}
			// the skin's outer layer in 3D: its painted texels (SkinAlpha), and not under cloth hugging the body
			BodyRig.skinMask = state != null && state.skin != null ? SkinAlpha.of(state.skin.body().texturePath()) : null;
			BodyRig.voxelTorso = !shirt;
			BodyRig.voxelLegs = !pants;
			try {
				BodyRig.drawPlayer(poseStack.last(), vc, j, show, light, overlay, color);
			} finally {
				BodyRig.torsoInset = 0;
				BodyRig.legInset = 0;
				BodyRig.meshShape = null;
				BodyRig.skinMask = null;
				BodyRig.voxelTorso = true;
				BodyRig.voxelLegs = true;
			}
		}
	}

	/** How bent the first-person arms' elbows are (radians; set by the first-person hand code before it draws them). */
	public static float fpElbow = 0.22F;

	/** A first-person arm worked out now (the model's parts are shared and change before the deferred draw): its joints. */
	public record ArmShape(Vec3 shoulder, Vec3 elbow, Vec3 hand, Vec3 front, float width, boolean right) {
		public void draw(PoseStack.Pose pose, VertexConsumer vc, int light, boolean sleeve) {
			BodyRig.drawArm(pose, vc, shoulder, elbow, hand, front, width, right, sleeve, light);
		}
	}

	/** The arm (and its forearm, bent by fpElbow) as the hand renderer has posed it; null if this model has no elbow. */
	public static ArmShape armShape(PlayerModel m, ModelPart arm, boolean right) {
		String name = right ? "right_forearm" : "left_forearm";
		if (!enabled || !arm.hasChild(name)) {
			return null;
		}
		ModelPart fore = arm.getChild(name);
		fore.resetPose();
		fore.xRot = -fpElbow;
		boolean slim = m instanceof SlimAccess a && a.tacticalMovement$slim();
		float c = right ? (slim ? -0.5F : -1.0F) : (slim ? 0.5F : 1.0F);
		PoseStack ps = new PoseStack();
		arm.translateAndRotate(ps);
		Matrix4f upper = new Matrix4f(ps.last().pose());
		fore.translateAndRotate(ps);
		Matrix4f lower = new Matrix4f(ps.last().pose());
		return new ArmShape(at(upper, c, -2, 0), at(lower, c, 0, 0), at(lower, c, 6, 0), dir(upper, 0, 0, -1), slim ? 3 : 4, right);
	}
}
