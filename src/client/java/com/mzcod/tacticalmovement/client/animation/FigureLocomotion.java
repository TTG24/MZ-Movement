package com.mzcod.tacticalmovement.client.animation;

import com.mzcod.tacticalmovement.client.cosmetics.physics.Figure;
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
 * A feminine walk and sprint for female figure players, layered on the mod's standing walk (TacticalStandingDebug, which
 * runs on the vanilla walk cycle): the feet land nearer the centre line, the steps are shorter, the hips sway over the
 * standing leg (the shoulders counter a touch, the head stays level), and the arms swing closer to the body with the
 * hands a little forward. Sprinting keeps a longer, driving stride with pumping arms and only a small sway.
 *
 * Why a separate layer: everyone else keeps the shared walk exactly as it is; this only changes figure players, only on
 * their feet in the plain standing stance. Everything is driven from the render state (walk position / speed, the
 * smoothed sprint / sneak / crouch / prone blends), so it works for every player drawn, and every change scales with the
 * walk speed, so starting and stopping blend in and out with the stride (no pop). A per-player weight eases it off in any
 * other stance (crouch, prone, sneak, swim, ride, elytra, custom poses), which own those poses.
 *
 * The knees are bent afterwards by PlayerLimbAnimMixin (swing leg folding through); the body height here already counts
 * them, so the standing foot reaches the ground (partly, see {@link #groundWalk}).
 *
 * Model space: y down, -z forward; a right leg (x -1.9) swings out on +zRot, a left leg on -zRot; -xRot = forward. The
 * right leg is back when cos(walk phase) > 0 and swings forward (knee folding) while sin(phase) > 0.
 */
public final class FigureLocomotion {
	// ---- tuning (radians / model pixels) ----
	/** Stride (leg swing) multiplier on the shared walk at a walk / a sprint: shorter steps, a longer sprint stride. */
	public static float strideWalk = 0.72F;
	public static float strideSprint = 0.62F;
	/** Legs swing inward at the ends of the stride (feet toward the centre line), none as they pass each other. */
	public static float crossWalk = 0.07F;
	public static float crossSprint = 0.04F;
	/** Hip sway toward the standing leg (pixels at the hips) at a walk / a sprint. */
	public static float swayWalk = 0.7F;
	public static float swaySprint = 0.25F;
	/** The shoulders counter the hips: the standing side's arm pivot drops this fraction of the sway (pixels). */
	public static float shoulderCounter = 0.25F;
	/** Arm swing multiplier at a walk / a sprint. */
	public static float armWalk = 0.65F;
	public static float armSprint = 0.85F;
	/** Arms held this far out to the side (zRot) at a walk / a sprint: close to the body. */
	public static float armOutWalk = 0.035F;
	public static float armOutSprint = 0.06F;
	/** Upper arm turned in (hands toward the centre, elbows in) and hands a touch forward. */
	public static float armTurnIn = 0.18F;
	public static float handsForward = 0.10F;
	/** Fraction of the standing foot's lift taken out by lowering the body at a walk / a sprint (1 = fully planted). */
	public static float groundWalk = 0.2F;
	public static float groundSprint = 0.15F;
	/** Weight blend rates (per second) into / out of the plain standing stance. */
	public static float rateIn = 8.0F;
	public static float rateOut = 20.0F;

	private static final float LEG = 6.0F; // thigh and shin length (px)
	private static final float FOOT = 2.0F; // half the foot's depth: a tilted foot touches down on its edge

	/** Per entity id: {weight, last nanos}. */
	private static final Map<Integer, double[]> STATE = new HashMap<>();

	private FigureLocomotion() {
	}

	/**
	 * Layers the gait on the posed model (call at the end of PlayerModel.setupAnim, after the idle stance, before the
	 * crouch / prone and debug layers). No-op for non-figure players and when not moving.
	 */
	public static void apply(AvatarRenderState state, PlayerModel model) {
		if (!(state instanceof TacticalRenderStateAccess t)) {
			return;
		}
		if (state.id == com.mzcod.tacticalmovement.client.cosmetics.FigurePose.ID
			|| !com.mzcod.tacticalmovement.client.cosmetics.physics.FigureKind.of(state).female()) {
			return;
		}
		if (!model.rightLeg.hasChild("right_shin") || !model.leftLeg.hasChild("left_shin")) {
			return;
		}
		float w = weight(state, t);
		float m = Mth.clamp(state.walkAnimationSpeed * 1.2F, 0.0F, 1.0F);
		float e = w * m;
		if (e > 0.001F) {
			float sp = Mth.clamp(t.tacticalMovement$getSprintBlend(), 0.0F, 1.0F) * (m > 0.3F ? 1.0F : m / 0.3F);
			pose(state, t, model, e, sp);
		}
		// jumping and landing go over the gait (also when standing still)
		FigureJump.apply(state, t, model);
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
		// the other stances' own smoothed blends take it out continuously as they come in
		float other = Mth.clamp(Math.max(t.tacticalMovement$getCrouchBlend(), t.tacticalMovement$getProneBlend()), 0.0F, 1.0F);
		float sn = Mth.clamp(t.tacticalMovement$getSneakBlend(), 0.0F, 1.0F);
		float k = wt * (1.0F - other) * (1.0F - sn);
		return k * k * (3.0F - 2.0F * k);
	}

	/** Poses the gait at strength e (weight x walk speed) and sprint blend sp. */
	private static void pose(AvatarRenderState state, TacticalRenderStateAccess t, PlayerModel md, float e, float sp) {
		ModelPart shinR = md.rightLeg.getChild("right_shin"), shinL = md.leftLeg.getChild("left_shin");
		float phase = state.walkAnimationPos * 0.6662F;
		float stride = Mth.cos(phase), swing = Mth.sin(phase);
		float groundR = md.rightLeg.y + 2.0F * LEG, groundL = md.leftLeg.y + 2.0F * LEG;

		// ---- legs: shorter steps, feet in toward the centre line at the ends of the stride
		float strideK = 1.0F + (Mth.lerp(sp, strideWalk, strideSprint) - 1.0F) * e;
		md.rightLeg.xRot *= strideK;
		md.leftLeg.xRot *= strideK;
		float cross = Mth.lerp(sp, crossWalk, crossSprint) * Math.abs(stride) * e;
		md.rightLeg.zRot -= cross;
		md.leftLeg.zRot += cross;

		// ---- hip sway toward the standing leg (right stands while sin < 0): the torso tilts about the neck so the hips
		// slide over that leg; the legs' pivots follow the hips, and turn back in so the planted feet stay where they were
		float sway = Mth.lerp(sp, swayWalk, swaySprint) * e;
		float dx = sway * swing; // < 0 = toward the right leg (-x)
		float a = (float) Math.asin(Mth.clamp(-dx / (2.0F * LEG), -0.3F, 0.3F));
		float ca = Mth.cos(a), sa = Mth.sin(a);
		float rx0 = md.rightLeg.x, lx0 = md.leftLeg.x;
		hipFollow(md.rightLeg, md.body, ca, sa);
		hipFollow(md.leftLeg, md.body, ca, sa);
		md.body.zRot += a;
		md.rightLeg.zRot += (md.rightLeg.x - rx0) / (2.0F * LEG);
		md.leftLeg.zRot += (md.leftLeg.x - lx0) / (2.0F * LEG);
		// shoulders counter the hips: the standing side's shoulder sits a touch lower
		float sh = shoulderCounter * sway * swing;
		md.rightArm.y -= sh;
		md.leftArm.y += sh;

		// ---- arms: a smaller swing close to the body, turned in, hands a little forward
		boolean gun = GunAnim.posed(state);
		if (!gun && !t.tacticalMovement$isHoldingSword() && !state.isUsingItem) {
			boolean swingAttack = state.swingAnimation > 0.0F;
			float armK = 1.0F + (Mth.lerp(sp, armWalk, armSprint) - 1.0F) * e;
			float out = Mth.lerp(sp, armOutWalk, armOutSprint);
			if (freeArm(state.rightArmPose) && !(swingAttack && state.mainArm == HumanoidArm.RIGHT)) {
				arm(md.rightArm, 1, armK, out, e);
			}
			if (freeArm(state.leftArmPose) && !(swingAttack && state.mainArm == HumanoidArm.LEFT)) {
				arm(md.leftArm, -1, armK, out, e);
			}
		}

		// ---- feet on the ground: lower everything by (part of) the standing foot's lift. PlayerLimbAnimMixin bends the
		// knees after this; predict its bend so the foot it leaves lowest is the one measured.
		float upright = 1.0F - Mth.clamp(Math.max(t.tacticalMovement$getCrouchBlend(), t.tacticalMovement$getProneBlend()) * 3.0F, 0.0F, 1.0F);
		float spd = Mth.clamp(state.walkAnimationSpeed, 0.0F, 1.0F);
		float knee = (0.9F * spd + 0.9F * t.tacticalMovement$getSprintBlend() * spd)
			* kneeScale(state, t.tacticalMovement$getSprintBlend());
		float kR = shinR.xRot + upright * (0.06F + Math.max(0.0F, swing) * knee);
		float kL = shinL.xRot + upright * (0.06F + Math.max(0.0F, -swing) * knee);
		float liftR = groundR - foot(md.rightLeg, kR), liftL = groundL - foot(md.leftLeg, kL);
		float lift = Math.min(liftR, liftL);
		float drop = Mth.clamp(lift * Mth.lerp(sp, groundWalk, groundSprint) * e, 0.0F, 4.0F);
		if (drop > 0.0F) {
			md.body.y += drop;
			md.head.y += drop;
			md.rightArm.y += drop;
			md.leftArm.y += drop;
			md.rightLeg.y += drop;
			md.leftLeg.y += drop;
		}
	}

	/** An arm (side s: +1 right, -1 left) closer to the body: smaller swing, pulled in, turned in, hand forward. */
	private static void arm(ModelPart arm, int s, float armK, float out, float e) {
		arm.xRot = arm.xRot * armK - handsForward * e;
		float z = s * out;
		// only pull in: an arm held out further by something else (a shield, a held item) keeps most of it
		if (s * arm.zRot > out) {
			arm.zRot = Mth.lerp(e, arm.zRot, z);
		}
		arm.yRot -= s * armTurnIn * e;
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

	/** How much of the swing-through knee fold a female figure keeps (the rest of the player's gait is FigureLocomotion's):
	 * a sprinting leg folded the shin right up toward the seat, which the user saw as the feet kicking up. At a walk most of
	 * it stays; sprinting keeps FIGURE_SPRINT_KNEE. Everyone else keeps it all. */
	public static final float FIGURE_SPRINT_KNEE = 0.35F;

	public static float kneeScale(net.minecraft.client.renderer.entity.state.AvatarRenderState state, float sprint) {
		com.mzcod.tacticalmovement.client.cosmetics.physics.FigureKind kind = com.mzcod.tacticalmovement.client.cosmetics.physics.FigureKind.of(state);
		if (MaleLocomotion.on(state)) {
			// the male figure keeps its own (larger) share: a powerful stride, but no heels flicking up to the seat
			return MaleLocomotion.kneeScale(sprint);
		}
		if (!kind.female()) {
			return 1.0F;
		}
		return 1.0F - (1.0F - FIGURE_SPRINT_KNEE) * net.minecraft.util.Mth.clamp(sprint, 0.0F, 1.0F) - 0.15F * (1.0F - net.minecraft.util.Mth.clamp(sprint, 0.0F, 1.0F));
	}

}
