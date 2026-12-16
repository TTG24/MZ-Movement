package com.mzcod.tacticalmovement.client.animation;

import com.mzcod.tacticalmovement.client.cosmetics.FigurePose;
import com.mzcod.tacticalmovement.client.cosmetics.physics.Figure;
import com.mzcod.tacticalmovement.client.debug.TacticalCrouchDebug;
import com.mzcod.tacticalmovement.client.debug.TacticalPoseDebug;
import com.mzcod.tacticalmovement.movement.MovementStance;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Softer, more feminine variants of the low stances for female figure players, layered on the poses the mod already
 * builds (vanilla sneaking + TacticalStandingDebug, the tactical crouch, the sculpted prone pose):
 * <ul>
 * <li>sneaking: the knees turn in a touch (feet stay out), the hips go back a little with a straighter back, free arms
 * held closer in; the feet stay on the ground;</li>
 * <li>tactical crouch: the knees angle inward, the main-hand knee sinks lower with its foot back on the toes, the hips
 * settle a little to that side; head height and the torso are untouched (the crouch hitbox expectations hold);</li>
 * <li>prone: a slight hip roll, the right knee drawn up out to the side with its shin folding in along the ground, the
 * feet relaxed; while crawling it eases back to the mod's army crawl with a small roll of the hips in step.</li>
 * </ul>
 * Why a separate layer: normal-body players keep their animations exactly; each stance's weight is its existing blend
 * (sneak / crouch / prone), so transitions stay as smooth as the originals and the weight is 0 everywhere else. Driven only
 * from the render state, so it works for every player drawn (and mirrors). Arms that hold anything are never touched.
 *
 * Model space: y down, -z forward; rotations apply as Rz*Ry*Rx; a right leg (x -1.9) swings out on +zRot, a left leg on
 * -zRot; a right thigh's knee turns in (toward +x) on -yRot.
 */
public final class FigureCrouchProne {
	// ---- tuning: sneaking (radians / model pixels) ----
	/** Inward turn of each thigh (knees in, the bent shins' feet out). */
	public static float sneakKneeIn = 0.16F;
	/** Extra forward lean of the torso about the neck: the hips go back, the legs follow the hips. */
	public static float sneakHipBack = 0.10F;
	/** Free arms held closer to the body. */
	public static float sneakArmIn = 0.10F;

	// ---- tuning: tactical crouch ----
	/** How far (px) the main-hand knee sinks below the other; its foot slides back onto the toes. */
	public static float crouchKneeDrop = 2.2F;
	/** Fraction of the knee drop kept while crouch-walking (the stride needs both legs). */
	public static float crouchWalkDrop = 0.25F;
	/** Inward turn of each thigh (knees in) and how much of it the shins turn back (feet stay at hip width). */
	public static float crouchKneeIn = 0.12F;
	public static float crouchFootOut = 0.8F;
	/** Sideways settle of the hips toward the lower knee (torso tilt about the neck; the shoulders stay). */
	public static float crouchTilt = 0.05F;
	/** Hip sway with the crouch-walk stroke. */
	public static float crouchSway = 0.05F;
	/** Free arms brought in from the crouch's splay. */
	public static float crouchArmIn = 0.18F;

	// ---- tuning: prone ----
	/** The drawn-up (right) thigh swings this much further out along the ground. */
	public static float proneKneeOut = 0.40F;
	/** Roll of that thigh about its own axis so the knee bend folds the shin in along the ground (not up). */
	public static float proneKneeRoll = 1.0F;
	/** Knee bend of the drawn-up leg. */
	public static float proneKneeBend = 0.95F;
	/** The other leg turns in a touch and its foot lifts a little (relaxed). */
	public static float proneLegIn = 0.06F;
	public static float proneFootLift = 0.22F;
	/** Hip roll lifting the drawn-knee side, and the extra roll in step with the crawl. */
	public static float proneHipRoll = 0.10F;
	public static float proneCrawlRoll = 0.07F;
	/** Fraction of the drawn-up knee kept while crawling (the crawl works the knees itself). */
	public static float proneCrawlKeep = 0.2F;

	private static final float LEG = 6.0F; // thigh and shin length (px)

	// render thread only: scratch for the rotation maths (no per-frame allocation)
	private static final Quaternionf Q = new Quaternionf();
	private static final Quaternionf Q2 = new Quaternionf();
	private static final Vector3f V = new Vector3f();
	private static final Vector3f E = new Vector3f();

	private FigureCrouchProne() {
	}

	/**
	 * Layers the feminine sneak / crouch / prone on the posed model (call in PlayerModel.setupAnim's TAIL, after the stance
	 * animations and the idle / locomotion layers, before the debug and custom poses). No-op for non-figure players.
	 */
	public static void apply(AvatarRenderState state, PlayerModel model) {
		if (!(state instanceof TacticalRenderStateAccess t)) {
			return;
		}
		if (state.id == FigurePose.ID || !com.mzcod.tacticalmovement.client.cosmetics.physics.FigureKind.of(state).female()) {
			return;
		}
		if (TacticalPoseDebug.enabled || CustomPoses.isActive(state.id)) {
			return;
		}
		if (!model.rightLeg.hasChild("right_shin") || !model.leftLeg.hasChild("left_shin")) {
			return;
		}
		// (not isVisuallySwimming: the mod's prone uses the swimming pose)
		if (state.isPassenger || state.isFallFlying || state.isAutoSpinAttack || state.deathTime > 0.0F) {
			return;
		}
		MovementStance stance = t.tacticalMovement$getStance();
		if (stance == MovementStance.DOWNED || stance == MovementStance.DIVING) {
			return;
		}
		float pb = Math.clamp(t.tacticalMovement$getProneBlend(), 0.0F, 1.0F);
		float cb = Math.clamp(t.tacticalMovement$getCrouchBlend(), 0.0F, 1.0F);
		boolean armsFree = !GunAnim.posed(state);

		// prone: the mod's prone pose is drawn while PRONE or fading out (the crouch path also builds it under a crouch)
		// (crouching out of prone, the prone pose is only the crouch blend's start point: fade with it)
		float pw = pb * pb * (stance == MovementStance.CROUCHING ? 1.0F - cb : 1.0F);
		if (pw > 0.001F) {
			prone(state, model, pw,Math.clamp(t.tacticalMovement$getProneMove(), 0.0F, 1.0F));
		}
		// the tactical crouch (also while it fades back to standing)
		if (cb > 0.001F && stance != MovementStance.PRONE && !state.isVisuallySwimming) {
			float w = cb * cb * (3.0F - 2.0F * cb);
			crouch(state, model, w, Math.clamp(t.tacticalMovement$getCrouchMove(), 0.0F, 1.0F), armsFree);
		}
		// vanilla sneaking, only while plainly standing
		float sn = Math.clamp(t.tacticalMovement$getSneakBlend(), 0.0F, 1.0F);
		if (stance == MovementStance.STANDING && sn > 0.001F && pb < 0.001F && cb < 0.001F && !state.isVisuallySwimming && !state.isInWater) {
			sneak(state, model, sn * sn * (3.0F - 2.0F * sn), armsFree);
		}
	}

	// ---------------------------------------------------------------- sneaking

	private static void sneak(AvatarRenderState state, PlayerModel m, float w, boolean armsFree) {
		ModelPart shinR = m.rightLeg.getChild("right_shin"), shinL = m.leftLeg.getChild("left_shin");
		float groundBefore = Math.max(footY(m.rightLeg, shinR), footY(m.leftLeg, shinL));

		// hips back: lean the torso a touch more about the neck and move the hips (the legs' pivots) with its bottom
		float bx0 = m.body.xRot;
		hipPoint(m.body);
		float hy0 = V.y, hz0 = V.z;
		m.body.xRot = bx0 + sneakHipBack * w;
		hipPoint(m.body);
		float dy = V.y - hy0, dz = V.z - hz0;
		m.rightLeg.y += dy;
		m.leftLeg.y += dy;
		m.rightLeg.z += dz;
		m.leftLeg.z += dz;

		// knees in: each thigh turns inward about the vertical, the bent shins carry the feet out a little
		m.rightLeg.yRot -= sneakKneeIn * w;
		m.leftLeg.yRot += sneakKneeIn * w;

		// free arms closer in
		if (armsFree && state.swingAnimation <= 0.0F && !state.isUsingItem) {
			if (state.rightArmPose == HumanoidModel.ArmPose.EMPTY) {
				m.rightArm.zRot -= sneakArmIn * w;
			}
			if (state.leftArmPose == HumanoidModel.ArmPose.EMPTY) {
				m.leftArm.zRot += sneakArmIn * w;
			}
		}

		// feet back on the ground (the hips rose a little as they went back)
		float drop = groundBefore - Math.max(footY(m.rightLeg, shinR), footY(m.leftLeg, shinL));
		if (drop != 0.0F && Math.abs(drop) < 2.0F) {
			lower(m, drop);
		}
	}

	// ---------------------------------------------------------------- tactical crouch

	private static void crouch(AvatarRenderState state, PlayerModel m, float w, float move, boolean armsFree) {
		ModelPart shinR = m.rightLeg.getChild("right_shin"), shinL = m.leftLeg.getChild("left_shin");
		boolean rightMain = state.mainArm != HumanoidArm.LEFT;
		ModelPart lowLeg = rightMain ? m.rightLeg : m.leftLeg, lowShin = rightMain ? shinR : shinL;
		int lowSide = rightMain ? -1 : 1; // model x side of the lower knee

		// the main-hand knee sinks: the thigh steepens, the shin folds back so the foot stays on the floor (on the toes)
		float drop = crouchKneeDrop * w * (1.0F - (1.0F - crouchWalkDrop) * move);
		if (drop > 0.01F) {
			float a0 = -lowLeg.xRot, k0 = lowShin.xRot;
			float foot = Mth.cos(a0) + Mth.cos(a0 - k0); // in leg lengths below the hip
			float a = (float) Math.acos(Math.clamp(Mth.cos(a0) + drop / LEG, -1.0F, 1.0F));
			float b = -(float) Math.acos(Math.clamp(foot - Mth.cos(a), -1.0F, 1.0F)); // shin angle, foot behind the knee
			float bend = a - b;
			if (bend == bend && a == a) {
				lowLeg.xRot = -a;
				lowShin.xRot = bend;
			}
		}

		// knees angled inward, the shins turned back out so the feet stay about hip width
		float in = crouchKneeIn * w;
		m.rightLeg.yRot -= in;
		m.leftLeg.yRot += in;
		shinR.yRot -= in * crouchFootOut;
		shinL.yRot += in * crouchFootOut;

		// hips settle toward the lower knee, swaying a little with the crouch-walk stroke (same clock as the crouch)
		float stroke = (float) Math.sin(System.nanoTime() / 1.0E9 * TacticalCrouchDebug.walkSpeed) * move;
		float tilt = (crouchTilt * lowSide * (1.0F - move) + crouchSway * stroke) * w;
		// a +zRot torso (pivot at the neck) swings its bottom toward -x
		float a = -tilt;
		float ca = Mth.cos(a), sa = Mth.sin(a);
		hipFollow(m.rightLeg, m.body, ca, sa);
		hipFollow(m.leftLeg, m.body, ca, sa);
		m.body.zRot += a;

		// free arms brought in from the splay
		if (armsFree && state.swingAnimation <= 0.0F && !state.isUsingItem) {
			if (state.rightArmPose == HumanoidModel.ArmPose.EMPTY) {
				m.rightArm.zRot -= crouchArmIn * w;
			}
			if (state.leftArmPose == HumanoidModel.ArmPose.EMPTY) {
				m.leftArm.zRot += crouchArmIn * w;
			}
		}
	}

	// ---------------------------------------------------------------- prone

	private static void prone(AvatarRenderState state, PlayerModel m, float w, float move) {
		ModelPart shinR = m.rightLeg.getChild("right_shin"), shinL = m.leftLeg.getChild("left_shin");
		float still = w * (1.0F - (1.0F - proneCrawlKeep) * move);

		// the right knee drawn up out to the side: the thigh swings out along the ground and rolls about its own axis so
		// the knee bend folds the shin in along the ground (a little up), the foot relaxed
		if (still > 0.001F) {
			m.rightLeg.yRot -= proneKneeOut * still;
			rollLeg(m.rightLeg, proneKneeRoll * still);
			shinR.xRot += proneKneeBend * still;
			// the other leg turns in a touch, its foot lifted a little off the ground
			m.leftLeg.yRot -= proneLegIn * still;
			shinL.xRot += proneFootLift * still;
		}

		// hip roll: the drawn-knee side lifts; crawling, the hips roll with the knee that draws up (the crawl's clock)
		float clk = TacticalPoseDebug.clock() * TacticalPoseDebug.moveSpeed;
		float roll = (proneHipRoll * (1.0F - move) + proneCrawlRoll * Mth.sin(clk) * move) * w;
		m.body.zRot += roll;
		// the right hip rises with it
		m.rightLeg.y -= 1.9F * Mth.sin(roll) + 0.4F * still;
		m.leftLeg.y += 1.9F * Mth.sin(roll);
	}

	// ---------------------------------------------------------------- helpers

	/** Rolls a part about its own long (local y) axis, keeping its direction: R = R * Ry(roll), back to ZYX angles. */
	private static void rollLeg(ModelPart p, float roll) {
		Q.rotationZYX(p.zRot, p.yRot, p.xRot);
		Q2.rotationY(roll);
		Q.mul(Q2);
		Q.getEulerAnglesZYX(E);
		if (E.x == E.x && E.y == E.y && E.z == E.z) {
			p.xRot = E.x;
			p.yRot = E.y;
			p.zRot = E.z;
		}
	}

	/** The torso's bottom centre (12 px down its axis from the neck pivot), into V. */
	private static void hipPoint(ModelPart body) {
		Q.rotationZYX(body.zRot, body.yRot, body.xRot);
		V.set(0.0F, 12.0F, 0.0F);
		Q.transform(V);
		V.add(body.x, body.y, body.z);
	}

	/** Model y of a leg's foot (the end of the shin): pivot + R_leg * (knee + R_shin * shin). */
	private static float footY(ModelPart leg, ModelPart shin) {
		Q.rotationZYX(shin.zRot, shin.yRot, shin.xRot);
		V.set(0.0F, LEG, 0.0F);
		Q.transform(V);
		V.add(shin.x, shin.y, shin.z);
		Q.rotationZYX(leg.zRot, leg.yRot, leg.xRot);
		Q.transform(V);
		return leg.y + V.y;
	}

	/** Moves the whole model down by d px (all root children). */
	private static void lower(PlayerModel m, float d) {
		m.body.y += d;
		m.head.y += d;
		m.rightArm.y += d;
		m.leftArm.y += d;
		m.rightLeg.y += d;
		m.leftLeg.y += d;
	}

	/** Moves a leg's pivot with the torso turned by (ca, sa) about its neck pivot (z axis), so the leg stays on its hip. */
	private static void hipFollow(ModelPart leg, ModelPart body, float ca, float sa) {
		float rx = leg.x - body.x, ry = leg.y - body.y;
		leg.x = body.x + rx * ca - ry * sa;
		leg.y = body.y + rx * sa + ry * ca;
	}
}
