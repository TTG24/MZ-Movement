package com.mzcod.tacticalmovement.client.animation;

import com.mzcod.tacticalmovement.client.debug.TacticalPoseDebug;
import com.mzcod.tacticalmovement.movement.MovementStance;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;

/**
 * A masculine walk and sprint for male figure players, layered on the mod's standing walk (TacticalStandingDebug, which
 * runs on the vanilla walk cycle). The male counterpart of {@link FigureLocomotion}: a wider track (each foot under its
 * hip, never crossing the centre line), a confident full stride, almost no hip sway but more shoulder counter-rotation,
 * arms swinging from the shoulder held a little away from the body, and a firm, planted step with only a gentle bob (the
 * user disliked a bouncy walk). Sprinting adds a forward lean from the hips and a strong arm drive.
 *
 * Why a separate layer: everyone else keeps the shared walk exactly as it is; this only changes male figure players, only
 * on their feet in the plain standing stance. Everything comes from the render state (walk position / speed, the smoothed
 * sprint / sneak / crouch / prone blends), so other players get it too, and every change scales with the walk speed, so
 * starting and stopping blend with the stride. A per-player weight eases it off in any other stance (crouch, prone, sneak,
 * swim, bounce, elytra, custom poses), which own those poses.
 *
 * The knees are bent afterwards by PlayerLimbAnimMixin (scaled by {@link #kneeScale}, so the shins do not kick up toward
 * the seat when sprinting); the body height here already counts that bend, so the standing foot stays on the ground.
 *
 * Model space: y down, -z forward; a right leg (x -1.9) swings out on +zRot, a left leg on -zRot; -xRot = forward;
 * +body.xRot = lean forward. The right leg swings forward (knee folding) while sin(walk phase) > 0.
 */
public final class MaleLocomotion {
	// ---- tuning (radians / model pixels) ----
	/** Stride (leg swing) multiplier on the shared walk at a walk / a sprint: a full, confident step. */
	public static float strideWalk = 0.8F;
	public static float strideSprint = 0.78F;
	/** Each leg turned out this much (zRot) so the feet track under the hips: a wider track, no cross-over. */
	public static float trackWalk = 0.035F;
	public static float trackSprint = 0.025F;
	/** Hip sway toward the standing leg (pixels at the hips): minimal, just the weight moving over the foot. */
	public static float swayWalk = 0.2F;
	public static float swaySprint = 0.1F;
	/** Extra torso counter-rotation against the stride (the shoulders turn against the hips), at a walk / a sprint. */
	public static float twistWalk = 0.07F;
	public static float twistSprint = 0.06F;
	/** Arm swing multiplier at a walk / a sprint (the sprint's elbow thrust-stroke comes from PlayerLimbAnimMixin). */
	public static float armWalk = 1.12F;
	public static float armSprint = 1.12F;
	/** Arms held this far out from the body (zRot) at a walk / a sprint. */
	public static float armOutWalk = 0.13F;
	public static float armOutSprint = 0.19F;
	/** Extra forward lean (from the hips) when sprinting. */
	public static float sprintLean = 0.07F;
	/** Fraction of the standing foot's lift taken out by lowering the body at a walk / a sprint (the bob stays small). */
	public static float groundWalk = 0.3F;
	public static float groundSprint = 0.2F;
	/** Weight blend rates (per second) into / out of the plain standing stance. */
	public static float rateIn = 8.0F;
	public static float rateOut = 20.0F;
	/** How much of the shared swing-through knee fold a male figure keeps at a full sprint / at a walk. */
	public static float sprintKnee = 0.38F;
	public static float walkKnee = 0.75F;

	private static final float LEG = 6.0F; // thigh and shin length (px)
	private static final float FOOT = 2.0F; // half the foot's depth: a tilted foot touches down on its edge

	/** Per entity id: {weight, last nanos}. */
	private static final Map<Integer, double[]> STATE = new HashMap<>();

	private MaleLocomotion() {
	}

	/**
	 * Layers the gait (and the jump / landing) on the posed model (call at the end of PlayerModel.setupAnim, next to
	 * FigureLocomotion, before the crouch / prone and debug layers). No-op for players without the male figure.
	 */
	public static void apply(AvatarRenderState state, PlayerModel model) {
		if (!(state instanceof TacticalRenderStateAccess t)) {
			return;
		}
		if (state.id == com.mzcod.tacticalmovement.client.cosmetics.FigurePose.ID
			|| !on(state)) {
			return;
		}
		if (!model.rightLeg.hasChild("right_shin") || !model.leftLeg.hasChild("left_shin")) {
			return;
		}
		float w = weight(state, t);
		float m = Math.clamp(state.walkAnimationSpeed * 1.2F, 0.0F, 1.0F);
		float e = w * m;
		if (e > 0.001F) {
			float sp = Math.clamp(t.tacticalMovement$getSprintBlend(), 0.0F, 1.0F) * (m > 0.3F ? 1.0F : m / 0.3F);
			pose(state, t, model, e, sp, w);
		}
		// jumping and landing go over the gait (also when standing still)
		MaleJump.apply(state, t, model);
	}

	/** Whether this player is drawn with the male figure (the one gate of the male gait / jump). */
	static boolean on(AvatarRenderState state) {
		com.mzcod.tacticalmovement.client.cosmetics.physics.FigureKind k = com.mzcod.tacticalmovement.client.cosmetics.physics.FigureKind.of(state);
		return k.male();
	}

	/** The share of the swing-through knee fold a male figure keeps (see FigureLocomotion.kneeScale). */
	static float kneeScale(float sprint) {
		float s = Math.clamp(sprint, 0.0F, 1.0F);
		return Mth.lerp(s, walkKnee, sprintKnee);
	}

	/** Eased 0..1 weight: on while plainly standing / walking, off in every other stance; crouch / prone / sneak fade it. */
	private static float weight(AvatarRenderState state, TacticalRenderStateAccess t) {
		long now = System.nanoTime();
		if (STATE.size() > 64) {
			STATE.values().removeIf(v -> (now - (long) v[1]) > 5_000_000_000L);
		}
		double[] s = STATE.get(state.id);
		if (s == null) {
			s = new double[] { 0.0, now };
			STATE.put(state.id, s);
		}
		float dt = (float) Math.min(0.1, Math.max(0.0, (now - (long) s[1]) / 1.0E9));
		boolean never = state.isPassenger || state.isFallFlying || state.isVisuallySwimming || state.isAutoSpinAttack
			|| state.swimAmount > 0.01F || state.deathTime > 0.0F || TacticalPoseDebug.enabled || CustomPoses.isActive(state.id)
			|| (state.pose != null && state.pose != Pose.STANDING && state.pose != Pose.CROUCHING);
		boolean plain = !never && t.tacticalMovement$getStance() == MovementStance.STANDING;
		float wt = (float) s[0];
		// several draws of one player in a frame (world, inventory, layers) share it: only step on a real frame gap
		if (dt > 0.002F) {
			float target = plain ? 1.0F : 0.0F;
			wt += (target - wt) * Math.min(1.0F, dt * (target > wt ? rateIn : rateOut));
			s[1] = now;
		}
		if (never) {
			wt = 0.0F;
		}
		s[0] = wt;
		float other = Math.clamp(Math.max(t.tacticalMovement$getCrouchBlend(), t.tacticalMovement$getProneBlend()), 0.0F, 1.0F);
		float sn = Math.clamp(t.tacticalMovement$getSneakBlend(), 0.0F, 1.0F);
		float k = wt * (1.0F - other) * (1.0F - sn);
		return k * k * (3.0F - 2.0F * k);
	}

	/** Poses the gait at strength e (weight x walk speed), sprint blend sp, stance weight w. */
	private static void pose(AvatarRenderState state, TacticalRenderStateAccess t, PlayerModel md, float e, float sp, float w) {
		ModelPart shinR = md.rightLeg.getChild("right_shin"), shinL = md.leftLeg.getChild("left_shin");
		float phase = state.walkAnimationPos * 0.6662F;
		float stride = Mth.cos(phase), swing = Mth.sin(phase);
		float groundR = md.rightLeg.y + 2.0F * LEG, groundL = md.leftLeg.y + 2.0F * LEG;

		// ---- legs: a full stride, feet tracking under the hips (turned out a little, never crossing)
		float strideK = 1.0F + (Mth.lerp(sp, strideWalk, strideSprint) - 1.0F) * e;
		md.rightLeg.xRot *= strideK;
		md.leftLeg.xRot *= strideK;
		float track = Mth.lerp(sp, trackWalk, trackSprint) * e;
		md.rightLeg.zRot += track;
		md.leftLeg.zRot -= track;

		// ---- sprint lean: the torso hinges forward from the hips (moved forward and down so its bottom stays on the legs)
		float lean = sprintLean * sp * w;
		if (lean > 0.0001F) {
			md.body.xRot += lean;
			float back = -12.0F * Mth.sin(lean), down = 12.0F * (1.0F - Mth.cos(lean));
			md.body.z += back;
			md.body.y += down;
			md.head.z += back;
			md.head.y += down;
			md.rightArm.z += back;
			md.rightArm.y += down;
			md.leftArm.z += back;
			md.leftArm.y += down;
		}

		// ---- shoulders turn against the hips: the torso twists further, the shoulder pivots go round the spine with it
		float yaw = -stride * Mth.lerp(sp, twistWalk, twistSprint) * e;
		md.body.yRot += yaw;
		float cy = Mth.cos(yaw), sy = Mth.sin(yaw);
		twistShoulder(md.rightArm, md.body, cy, sy);
		twistShoulder(md.leftArm, md.body, cy, sy);
		md.rightArm.yRot += yaw;
		md.leftArm.yRot += yaw;

		// ---- minimal hip sway over the standing leg (right stands while sin < 0); the legs follow the hips and turn back
		// in so the planted feet stay where they were
		float sway = Mth.lerp(sp, swayWalk, swaySprint) * e;
		float dx = sway * swing;
		float a = (float) Math.asin(Math.clamp(-dx / (2.0F * LEG), -0.3F, 0.3F));
		float ca = Mth.cos(a), sa = Mth.sin(a);
		float rx0 = md.rightLeg.x, lx0 = md.leftLeg.x;
		hipFollow(md.rightLeg, md.body, ca, sa);
		hipFollow(md.leftLeg, md.body, ca, sa);
		md.body.zRot += a;
		md.rightLeg.zRot += (md.rightLeg.x - rx0) / (2.0F * LEG);
		md.leftLeg.zRot += (md.leftLeg.x - lx0) / (2.0F * LEG);

		// ---- arms: a fuller swing from the shoulder, held a little away from the body
		boolean gun = GunAnim.posed(state);
		if (!gun && !t.tacticalMovement$isHoldingSword() && !state.isUsingItem) {
			boolean swingAttack = state.swingAnimation > 0.0F;
			float armK = 1.0F + (Mth.lerp(sp, armWalk, armSprint) - 1.0F) * e;
			float out = Mth.lerp(sp, armOutWalk, armOutSprint) * e;
			if (freeArm(state.rightArmPose) && !(swingAttack && state.mainArm == HumanoidArm.RIGHT)) {
				arm(md.rightArm, 1, armK, out);
			}
			if (freeArm(state.leftArmPose) && !(swingAttack && state.mainArm == HumanoidArm.LEFT)) {
				arm(md.leftArm, -1, armK, out);
			}
		}

		// ---- a planted step: lower everything by part of the standing foot's lift. PlayerLimbAnimMixin bends the knees
		// after this; predict its bend so the foot it leaves lowest is the one measured.
		float upright = 1.0F - Math.clamp(Math.max(t.tacticalMovement$getCrouchBlend(), t.tacticalMovement$getProneBlend()) * 3.0F, 0.0F, 1.0F);
		float spd = Math.clamp(state.walkAnimationSpeed, 0.0F, 1.0F);
		float sprint = t.tacticalMovement$getSprintBlend();
		float knee = (0.9F * spd + 0.9F * sprint * spd) * kneeScale(sprint);
		float kR = shinR.xRot + upright * (0.06F + Math.max(0.0F, swing) * knee);
		float kL = shinL.xRot + upright * (0.06F + Math.max(0.0F, -swing) * knee);
		float liftR = groundR - foot(md.rightLeg, kR), liftL = groundL - foot(md.leftLeg, kL);
		float lift = Math.min(liftR, liftL);
		float drop = Math.clamp(lift * Mth.lerp(sp, groundWalk, groundSprint) * e, 0.0F, 4.0F);
		if (drop > 0.0F) {
			md.body.y += drop;
			md.head.y += drop;
			md.rightArm.y += drop;
			md.leftArm.y += drop;
			md.rightLeg.y += drop;
			md.leftLeg.y += drop;
		}
	}

	/** An arm (side s: +1 right, -1 left): a fuller swing, held out from the body by at least out. */
	private static void arm(ModelPart arm, int s, float armK, float out) {
		arm.xRot *= armK;
		// only push out: an arm already held further out by something else keeps its pose
		if (s * arm.zRot < out) {
			arm.zRot = s * out;
		}
	}

	private static boolean freeArm(HumanoidModel.ArmPose pose) {
		return pose == HumanoidModel.ArmPose.EMPTY || pose == HumanoidModel.ArmPose.ITEM;
	}

	/** The lowest point of a leg (model y) with its shin bent by knee: the foot's edge when tilted. */
	private static float foot(ModelPart leg, float knee) {
		float cz = Mth.cos(leg.zRot);
		float shin = leg.xRot + knee;
		return leg.y + cz * (LEG * Mth.cos(leg.xRot) + LEG * Mth.cos(shin) + FOOT * Math.abs(Mth.sin(shin)));
	}

	/** Moves a leg's pivot with the torso turned by (ca, sa) about its neck pivot (z axis), so the leg stays on its hip. */
	private static void hipFollow(ModelPart leg, ModelPart body, float ca, float sa) {
		float rx = leg.x - body.x, ry = leg.y - body.y;
		leg.x = body.x + rx * ca - ry * sa;
		leg.y = body.y + rx * sa + ry * ca;
	}

	/** Swings a shoulder pivot round the spine by the torso's extra yaw, so the arm stays on its shoulder. */
	private static void twistShoulder(ModelPart arm, ModelPart body, float cos, float sin) {
		float rx = arm.x - body.x, rz = arm.z - body.z;
		arm.x = body.x + rx * cos + rz * sin;
		arm.z = body.z - rx * sin + rz * cos;
	}
}
