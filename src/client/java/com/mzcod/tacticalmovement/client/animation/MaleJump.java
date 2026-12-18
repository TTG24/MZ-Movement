package com.mzcod.tacticalmovement.client.animation;

import com.mzcod.tacticalmovement.client.debug.TacticalPoseDebug;
import com.mzcod.tacticalmovement.movement.MovementStance;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

/**
 * Jumping and landing for male figure players (called from MaleLocomotion, after the gait). The male counterpart of
 * {@link FigureJump}: an athletic take-off (the torso drives forward over the legs as they push off straight and back, the
 * arms swing up from behind), in the air both knees come up (thighs forward, shins hanging under the knees rather than
 * kicking back: the user disliked feet flicking up) with the arms up and forward, and a solid, heavier landing (a deeper
 * knee absorb, the torso dipping forward over the knees, arms forward) before it blends back into the idle / walk.
 *
 * Why the entity: the render state carries no on-ground flag, and the height alone cannot tell a jump from a step up a
 * stair, so the player's entity (looked up by id in the client level) gives onGround and its vertical speed. Works for
 * every player the client draws. Weight 0 while swimming, gliding, bouncing, flying, climbing, in water, in custom poses;
 * the crouch / prone / sneak blends take it out as they come in. Arms holding guns / swords / used items are left alone.
 *
 * Model space: y down, -z forward; -xRot = forward; a right leg / arm goes out on +zRot, a left one on -zRot;
 * +body.xRot = lean forward.
 */
public final class MaleJump {
	// ---- tuning (radians / seconds / model pixels) ----
	/** In the air: the leading (off-hand) leg's thigh forward and knee bend; the trailing leg's. Knee ~ -thigh keeps the
	 * shin about vertical (knees up, feet under them). */
	public static float leadThigh = -0.55F;
	public static float leadKnee = 0.55F;
	public static float trailThigh = -0.25F;
	public static float trailKnee = 0.35F;
	/** In the air: legs this far apart (each leg's zRot): a stable, athletic base. */
	public static float airSpread = 0.06F;
	/** In the air: arms up and forward, a little out. */
	public static float airArmFwd = -1.0F;
	public static float airArmOut = 0.20F;
	/** The push off: for this long after leaving the ground (rising): legs straight and back, torso forward, arms behind. */
	public static float pushTime = 0.14F;
	public static float pushThigh = 0.18F;
	public static float pushLean = 0.14F;
	public static float pushArm = 0.45F;
	/** Air pose blend rates (per second): in after takeoff, out on landing. */
	public static float airIn = 10.0F;
	public static float airOut = 16.0F;
	/** Air time before a plain drop (walking off a ledge) starts to show the air pose. */
	public static float dropDelay = 0.10F;
	/** Landing: knee bend (the thigh takes it forward, the shin twice back, so the foot stays under the hip) at full impact. */
	public static float landBend = 0.62F;
	/** Landing: torso forward over the knees at the bottom of the dip. */
	public static float landLean = 0.16F;
	/** Landing: arms forward / out at the bottom of the dip. */
	public static float landArmFwd = -0.35F;
	public static float landArmOut = 0.18F;
	/** Landing length (s) at no / full impact; the dip reaches its bottom after landPeak. */
	public static float landTime = 0.26F;
	public static float landTimeHard = 0.40F;
	public static float landPeak = 0.07F;
	/** Fall speed (blocks per tick) that counts as a soft landing / a full-impact one. */
	public static float softFall = 0.15F;
	public static float hardFall = 0.75F;
	/** Minimum air time for a landing to show (stepping down a slab does not). */
	public static float minAir = 0.15F;
	/** The deepest the landing dip lowers the body (px). */
	public static float maxDip = 3.5F;

	private static final float LEG = 6.0F;
	private static final float FOOT = 2.0F;

	// state slots
	private static final int W_AIR = 0, LAST = 1, AIR_T = 2, LAND_T = 3, IMPACT = 4, MIN_VY = 5, JUMPED = 6, GATE = 7;
	/** Per entity id: the slots above. */
	private static final Map<Integer, double[]> STATE = new HashMap<>();

	private MaleJump() {
	}

	/** Debug: this entity's jump state slots (/tacticaledbg jumpdump). */
	public static String dump(int id) {
		double[] s = STATE.get(id);
		if (s == null) {
			return "  male jump: (no state yet)";
		}
		return String.format(java.util.Locale.ROOT,
			"  male jump: W_AIR=%.2f AIR_T=%.2f LAND_T=%.2f IMPACT=%.2f MIN_VY=%.2f JUMPED=%.0f GATE=%.2f",
			s[W_AIR], s[AIR_T], s[LAND_T], s[IMPACT], s[MIN_VY], s[JUMPED], s[GATE]);
	}

	/** Layers the jump / landing on the posed model of a male figure player (the caller checked it is one). */
	static void apply(AvatarRenderState state, TacticalRenderStateAccess t, PlayerModel md) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		Entity ent = mc.level.getEntity(state.id);
		if (ent == null) {
			return;
		}
		long now = System.nanoTime();
		if (STATE.size() > 64) {
			STATE.values().removeIf(v -> (now - (long) v[LAST]) > 5_000_000_000L);
		}
		double[] s = STATE.get(state.id);
		if (s == null) {
			s = new double[] { 0.0, now, 0.0, 10.0, 0.0, 0.0, 0.0, 0.0 };
			STATE.put(state.id, s);
		}
		boolean never = state.isPassenger || state.isFallFlying || state.isVisuallySwimming || state.isAutoSpinAttack
			|| state.swimAmount > 0.01F || state.deathTime > 0.0F || state.isInWater || TacticalPoseDebug.enabled
			|| CustomPoses.isActive(state.id) || (state.pose != null && state.pose != Pose.STANDING && state.pose != Pose.CROUCHING)
			|| (ent instanceof Player p && p.getAbilities().flying) || (ent instanceof LivingEntity le && le.onClimbable());
		boolean ground = ent.onGround();
		float vy = (float) ent.getDeltaMovement().y;

		float dt = (float) Math.min(0.1, Math.max(0.0, (now - (long) s[LAST]) / 1.0E9));
		// several draws of one player in a frame share it: only step on a real frame gap
		if (dt > 0.002F) {
			s[LAST] = now;
			if (!ground) {
				if (s[AIR_T] == 0.0) {
					s[JUMPED] = vy > 0.1F ? 1.0 : 0.0;
					s[MIN_VY] = 0.0;
				}
				s[AIR_T] += dt;
				s[MIN_VY] = Math.min(s[MIN_VY], vy);
			} else {
				if (s[AIR_T] > minAir) {
					s[LAND_T] = 0.0;
					s[IMPACT] = Math.clamp((-s[MIN_VY] - softFall) / (hardFall - softFall), 0.3, 1.0);
				}
				s[AIR_T] = 0.0;
				s[LAND_T] += dt;
			}
			boolean showAir = !ground && (s[JUMPED] > 0.5 || s[AIR_T] > dropDelay);
			float target = showAir && !never ? 1.0F : 0.0F;
			float wa = (float) s[W_AIR];
			s[W_AIR] = wa + (target - wa) * Math.min(1.0F, dt * (target > wa ? airIn : airOut));
			// the stance gate eases too, so a stance change mid-jump does not pop
			float g = !never && t.tacticalMovement$getStance() == MovementStance.STANDING ? 1.0F : 0.0F;
			s[GATE] += (g - s[GATE]) * Math.min(1.0F, dt * 20.0F);
		}
		if (never) {
			s[W_AIR] = 0.0;
			s[GATE] = 0.0;
			return;
		}
		float other = Math.clamp(Math.max(t.tacticalMovement$getCrouchBlend(), t.tacticalMovement$getProneBlend()), 0.0F, 1.0F);
		float sn = Math.clamp(t.tacticalMovement$getSneakBlend(), 0.0F, 1.0F);
		float gate = (float) s[GATE] * (1.0F - other) * (1.0F - sn);
		if (gate <= 0.001F) {
			return;
		}
		boolean armsFree = !GunAnim.posed(state) && !t.tacticalMovement$isHoldingSword() && !state.isUsingItem;
		boolean rightFree = armsFree && freeArm(state.rightArmPose) && !(state.swingAnimation > 0.0F && state.mainArm == HumanoidArm.RIGHT);
		boolean leftFree = armsFree && freeArm(state.leftArmPose) && !(state.swingAnimation > 0.0F && state.mainArm == HumanoidArm.LEFT);
		ModelPart shinR = md.rightLeg.getChild("right_shin"), shinL = md.leftLeg.getChild("left_shin");

		// ---- in the air
		float wa = (float) s[W_AIR];
		wa = wa * wa * (3.0F - 2.0F * wa) * gate;
		if (wa > 0.001F) {
			boolean rightLeads = state.mainArm == HumanoidArm.LEFT; // the off-hand leg leads
			// A walk / sprint jump keeps the gait swinging in the air: the thighs stay on the gait cycle and the
			// air pose bounces on top as knee lift, leg spread and an arm lift. Only a standing jump (walk speed
			// near zero) freezes into the full static air pose.
			float moving = Math.clamp((state.walkAnimationSpeed - 0.1F) / 0.5F, 0.0F, 1.0F);
			float hold = 1.0F - moving; // the static pose's share
			// the push off: legs straight and back, torso driving forward, arms still behind, for the first moments
			float push = s[JUMPED] > 0.5 && vy > 0.0F ? 1.0F - Math.clamp((float) s[AIR_T] / pushTime, 0.0F, 1.0F) : 0.0F;
			float rT = rightLeads ? leadThigh : trailThigh, rK = rightLeads ? leadKnee : trailKnee;
			float lT = rightLeads ? trailThigh : leadThigh, lK = rightLeads ? trailKnee : leadKnee;
			rT = Mth.lerp(push, rT, pushThigh);
			lT = Mth.lerp(push, lT, pushThigh);
			rK = Mth.lerp(push, rK, 0.0F);
			lK = Mth.lerp(push, lK, 0.0F);
			float spread = airSpread * (1.0F - push);
			md.rightLeg.xRot = Mth.lerp(wa * hold, md.rightLeg.xRot, rT);
			md.leftLeg.xRot = Mth.lerp(wa * hold, md.leftLeg.xRot, lT);
			md.rightLeg.zRot += spread * wa;
			md.leftLeg.zRot -= spread * wa;
			// the knees come up in the air on top of whatever bend the gait gave them
			shinR.xRot += wa * rK;
			shinL.xRot += wa * lK;
			// torso forward over the legs while pushing off
			lean(md, pushLean * push * wa);
			// arms swing from behind (push) up and forward (air): the static pose for a standing jump, a
			// forward / outward lift on top of the swinging gait for a walk / sprint jump
			float armX = Mth.lerp(push, airArmFwd, pushArm);
			float armZ = airArmOut * (1.0F - 0.6F * push);
			if (rightFree) {
				md.rightArm.xRot = Mth.lerp(wa * hold, md.rightArm.xRot, armX) + wa * moving * airArmFwd * 0.6F;
				md.rightArm.zRot = Mth.lerp(wa * hold, md.rightArm.zRot, armZ) + wa * moving * airArmOut * 0.6F;
			}
			if (leftFree) {
				md.leftArm.xRot = Mth.lerp(wa * hold, md.leftArm.xRot, armX) + wa * moving * airArmFwd * 0.6F;
				md.leftArm.zRot = Mth.lerp(wa * hold, md.leftArm.zRot, -armZ) - wa * moving * airArmOut * 0.6F;
			}
		}

		// ---- landing: a deep knee absorb, the torso dipping forward over the knees, arms forward
		float imp = (float) s[IMPACT];
		float dur = Mth.lerp(imp, landTime, landTimeHard);
		float lt = (float) s[LAND_T];
		if (ground && lt < dur && imp > 0.0F) {
			float env;
			if (lt < landPeak) {
				float u = lt / landPeak;
				env = u * (2.0F - u); // a fast, firm drop into the dip
			} else {
				float u = Math.clamp((lt - landPeak) / (dur - landPeak), 0.0F, 1.0F);
				env = 1.0F - u * u * (3.0F - 2.0F * u);
			}
			float k = env * imp * gate;
			if (k > 0.001F) {
				float before = Math.max(foot(md.rightLeg, shinR.xRot), foot(md.leftLeg, shinL.xRot));
				float a = landBend * k;
				md.rightLeg.xRot -= a;
				md.leftLeg.xRot -= a;
				shinR.xRot += 2.0F * a;
				shinL.xRot += 2.0F * a;
				float after = Math.max(foot(md.rightLeg, shinR.xRot), foot(md.leftLeg, shinL.xRot));
				float drop = Math.clamp(before - after, 0.0F, maxDip);
				md.body.y += drop;
				md.head.y += drop;
				md.rightArm.y += drop;
				md.leftArm.y += drop;
				md.rightLeg.y += drop;
				md.leftLeg.y += drop;
				lean(md, landLean * k);
				if (rightFree) {
					md.rightArm.xRot += landArmFwd * k;
					md.rightArm.zRot += landArmOut * k;
				}
				if (leftFree) {
					md.leftArm.xRot += landArmFwd * k;
					md.leftArm.zRot -= landArmOut * k;
				}
			}
		}
	}

	/** Leans the torso forward by l from the hips: it pivots at the neck, so the upper body moves forward and down to keep
	 * its bottom on the legs. */
	private static void lean(PlayerModel md, float l) {
		if (l <= 0.0001F) {
			return;
		}
		md.body.xRot += l;
		float back = -12.0F * Mth.sin(l), down = 12.0F * (1.0F - Mth.cos(l));
		md.body.z += back;
		md.body.y += down;
		md.head.z += back;
		md.head.y += down;
		md.rightArm.z += back;
		md.rightArm.y += down;
		md.leftArm.z += back;
		md.leftArm.y += down;
	}

	private static boolean freeArm(HumanoidModel.ArmPose pose) {
		return pose == HumanoidModel.ArmPose.EMPTY || pose == HumanoidModel.ArmPose.ITEM;
	}

	/** The lowest point of a leg (model y) with its shin bent by knee: the foot's edge when tilted. */
	private static float foot(ModelPart leg, float knee) {
		float shin = leg.xRot + knee;
		return leg.y + Mth.cos(leg.zRot) * (LEG * Mth.cos(leg.xRot) + LEG * Mth.cos(shin) + FOOT * Math.abs(Mth.sin(shin)));
	}
}
