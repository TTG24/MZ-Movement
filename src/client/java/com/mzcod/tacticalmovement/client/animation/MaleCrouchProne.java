package com.mzcod.tacticalmovement.client.animation;

import com.mzcod.tacticalmovement.client.cosmetics.FigurePose;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureKind;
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
 * Masculine variants of the low stances for male figure players, layered on the poses the mod already builds (vanilla
 * sneaking + TacticalStandingDebug, the tactical crouch, the sculpted prone pose). The male twin of FigureCrouchProne:
 * <ul>
 * <li>sneaking: a lower, wider, ready stance: the hips sink with the feet kept planted (knees come forward over the
 * feet), the feet a little wider, the back a touch straighter, the shoulders rolled forward, free arms held out ready;</li>
 * <li>tactical crouch: wide and low: the knees spread, the shins splay the feet out, the hips sink with the back more
 * upright (the head stays exactly where the crouch puts it, so the crouch height is unchanged), the off-hand knee sits
 * lower with its foot back on the toes, and a free main arm rests its forearm over the raised knee, ready;</li>
 * <li>prone: flat and planted: the legs straight and a little apart, the main-side leg bent slightly with its knee out
 * along the ground for stability; while crawling the bend eases back to the mod's army crawl and the shoulders roll a
 * little in step with the reach.</li>
 * </ul>
 * Why a separate layer: normal-body and female players keep their animations exactly; each stance's weight is its existing
 * blend (sneak / crouch / prone), so transitions are as smooth as the originals and the weight is 0 everywhere else. Driven
 * only from the render state, so it works for every player drawn (and mirrors). Arms that hold anything are never posed.
 *
 * Model space: y down, -z forward; rotations apply as Rz*Ry*Rx; a right leg (x -1.9) swings out on +zRot, a left leg on
 * -zRot; a forward-pointing right thigh swings out (toward -x) on +yRot.
 */
public final class MaleCrouchProne {
	// ---- tuning: sneaking (radians / model pixels) ----
	/** How far (px) the hips sink; the feet stay planted, so the knees bend and come forward. */
	public static float sneakDrop = 1.1F;
	/** The feet slide this far forward (px) so the shins stand nearer vertical (knees over the feet). */
	public static float sneakFootFwd = 0.9F;
	/** Outward splay of each leg (wider stance). */
	public static float sneakWide = 0.07F;
	/** The torso leans this much less (about the hips): a straighter back. */
	public static float sneakStraight = 0.07F;
	/** Shoulders rolled forward (px) and down. */
	public static float sneakShoulderFwd = 0.6F;
	public static float sneakShoulderDown = 0.25F;
	/** Free arms held a little out and forward, ready. */
	public static float sneakArmOut = 0.08F;
	public static float sneakArmFwd = 0.12F;

	// ---- tuning: tactical crouch ----
	/** How far (px) the hips sink; the torso pivots up about the neck so the head (crouch height) stays put. */
	public static float crouchSink = 1.0F;
	/** Fraction of the sink kept while crouch-walking. */
	public static float crouchWalkSink = 0.5F;
	/** Knees spread (thigh yRot) and the shins splay the feet out further (leg zRot). */
	public static float crouchKneeOut = 0.16F;
	public static float crouchFootOut = 0.09F;
	/** How far (px) the off-hand knee sits below the other; its foot slides back onto the toes. */
	public static float crouchKneeDrop = 2.4F;
	/** Fraction of the knee drop kept while crouch-walking (the stride needs both legs). */
	public static float crouchWalkDrop = 0.25F;
	/**
	 * A free main arm's forearm laid along the raised thigh: how much (0..1); where the elbow sits (px above the thigh's
	 * top surface plus the arm's half thickness, behind and outside the knee); the forearm's angle below horizontal.
	 * With the torso leaned, the upper arm then hangs along the torso's line (relaxed) and the hand overhangs the knee.
	 */
	public static float crouchArmRest = 0.85F;
	public static float crouchRestUp = 0.3F;
	public static float crouchRestBack = 2.0F;
	public static float crouchRestOut = 0.5F;
	public static float crouchForeDown = 0.15F;
	/** A free off arm brought in a touch from the crouch's splay. */
	public static float crouchOffIn = 0.12F;

	// ---- tuning: prone ----
	/** Both legs a little apart (each thigh turned out along the ground). */
	public static float proneLegsApart = 0.10F;
	/** The main-side leg: extra outward swing, roll about its axis so the bend lies along the ground, knee bend. */
	public static float proneKneeOut = 0.12F;
	public static float proneKneeRoll = 1.25F;
	public static float proneKneeBend = 0.50F;
	/** Fraction of the bent leg kept while crawling (the crawl works the legs itself). */
	public static float proneCrawlKeep = 0.2F;
	/** Shoulder roll in step with the crawl (radians about the torso's long axis). */
	public static float proneShoulderRoll = 0.07F;

	private static final float LEG = 6.0F; // thigh and shin length (px)

	// render thread only: scratch for the rotation maths (no per-frame allocation)
	private static final Quaternionf Q = new Quaternionf();
	private static final Quaternionf Q2 = new Quaternionf();
	private static final Vector3f V = new Vector3f();
	private static final Vector3f E = new Vector3f();
	private static final float[] FOOT_R = new float[2], FOOT_L = new float[2];
	private static float ikA, ikK;

	private MaleCrouchProne() {
	}

	/**
	 * Layers the masculine sneak / crouch / prone on the posed model (call in PlayerModel.setupAnim's TAIL, after the stance
	 * animations and the idle / locomotion layers, before the debug and custom poses). No-op for non-male players.
	 */
	public static void apply(AvatarRenderState state, PlayerModel model) {
		if (!(state instanceof TacticalRenderStateAccess t)) {
			return;
		}
		if (state.id == FigurePose.ID || !FigureKind.of(state).male()) {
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

		// prone: drawn while PRONE or fading out; crouching out of prone, it is only the crouch blend's start point
		float pw = pb * pb * (stance == MovementStance.CROUCHING ? 1.0F - cb : 1.0F);
		if (pw > 0.001F) {
			prone(state, model, pw, Math.clamp(t.tacticalMovement$getProneMove(), 0.0F, 1.0F), armsFree);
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
		foot(m.rightLeg, shinR, FOOT_R);
		foot(m.leftLeg, shinL, FOOT_L);
		float ry0 = m.rightLeg.y, rz0 = m.rightLeg.z, rzr0 = m.rightLeg.zRot;
		float ly0 = m.leftLeg.y, lz0 = m.leftLeg.z, lzr0 = m.leftLeg.zRot;

		// straighter back: the torso leans less about its bottom (the hips stay), the head and shoulders come with it
		hipPoint(m.body);
		float hy = V.y, hz = V.z;
		m.body.xRot -= sneakStraight * w;
		hipPoint(m.body);
		float dy = hy - V.y, dz = hz - V.z;
		shift(m.body, dy, dz);
		shift(m.head, dy, dz);
		shift(m.rightArm, dy, dz);
		shift(m.leftArm, dy, dz);

		// shoulders rolled forward and down
		m.rightArm.z -= sneakShoulderFwd * w;
		m.leftArm.z -= sneakShoulderFwd * w;
		m.rightArm.y += sneakShoulderDown * w;
		m.leftArm.y += sneakShoulderDown * w;

		// lower: everything sinks, the feet stay on the ground (slid a little forward) and the legs splay out
		lower(m, sneakDrop * w);
		m.rightLeg.zRot += sneakWide * w;
		m.leftLeg.zRot -= sneakWide * w;
		float fwd = sneakFootFwd * w;
		plant(m.rightLeg, shinR, ry0, rz0, rzr0, FOOT_R[0], FOOT_R[1], FOOT_R[1] - fwd);
		plant(m.leftLeg, shinL, ly0, lz0, lzr0, FOOT_L[0], FOOT_L[1], FOOT_L[1] - fwd);

		// free arms held a little out and forward, ready
		if (armsFree && state.swingAnimation <= 0.0F && !state.isUsingItem) {
			if (state.rightArmPose == HumanoidModel.ArmPose.EMPTY) {
				m.rightArm.zRot += sneakArmOut * w;
				m.rightArm.xRot -= sneakArmFwd * w;
			}
			if (state.leftArmPose == HumanoidModel.ArmPose.EMPTY) {
				m.leftArm.zRot -= sneakArmOut * w;
				m.leftArm.xRot -= sneakArmFwd * w;
			}
		}
	}

	// ---------------------------------------------------------------- tactical crouch

	private static void crouch(AvatarRenderState state, PlayerModel m, float w, float move, boolean armsFree) {
		ModelPart shinR = m.rightLeg.getChild("right_shin"), shinL = m.leftLeg.getChild("left_shin");
		boolean rightMain = state.mainArm != HumanoidArm.LEFT;
		ModelPart lowLeg = rightMain ? m.leftLeg : m.rightLeg, lowShin = rightMain ? shinL : shinR;
		ModelPart highLeg = rightMain ? m.rightLeg : m.leftLeg, highShin = rightMain ? shinR : shinL;
		foot(m.rightLeg, shinR, FOOT_R);
		foot(m.leftLeg, shinL, FOOT_L);
		float ry0 = m.rightLeg.y, rz0 = m.rightLeg.z, rzr0 = m.rightLeg.zRot;
		float ly0 = m.leftLeg.y, lz0 = m.leftLeg.z, lzr0 = m.leftLeg.zRot;

		// the hips sink: the torso turns more upright about the neck (the head stays: crouch height unchanged), the hips
		// (leg pivots) and shoulders move with it, the feet stay planted
		float sink = crouchSink * w * (1.0F - (1.0F - crouchWalkSink) * move);
		if (sink > 0.01F) {
			float th0 = m.body.xRot;
			float down = Mth.cos(th0) * 12.0F + sink;
			if (down < 11.9F) {
				float th1 = (float) Math.acos(down / 12.0F) * Math.signum(th0);
				float d = th1 - th0;
				if (d == d) {
					m.body.xRot = th1;
					float c = Mth.cos(d), s = Mth.sin(d);
					aboutNeck(m.rightLeg, m.body, c, s);
					aboutNeck(m.leftLeg, m.body, c, s);
					aboutNeck(m.rightArm, m.body, c, s);
					aboutNeck(m.leftArm, m.body, c, s);
				}
			}
		}
		plant(m.rightLeg, shinR, ry0, rz0, rzr0, FOOT_R[0], FOOT_R[1], FOOT_R[1]);
		plant(m.leftLeg, shinL, ly0, lz0, lzr0, FOOT_L[0], FOOT_L[1], FOOT_L[1]);

		// the off-hand knee sits lower: the thigh steepens, the shin folds back so the foot stays on the floor (on the toes)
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

		// wide: knees spread, the shins splay the feet out further
		float out = crouchKneeOut * w, feet = crouchFootOut * w;
		m.rightLeg.yRot += out;
		m.leftLeg.yRot -= out;
		m.rightLeg.zRot += feet;
		m.leftLeg.zRot -= feet;

		if (!armsFree || state.swingAnimation > 0.0F || state.isUsingItem) {
			return;
		}
		// a free main arm: the forearm resting over the raised knee, ready (eases off while crouch-walking)
		HumanoidModel.ArmPose mainPose = rightMain ? state.rightArmPose : state.leftArmPose;
		float rw = crouchArmRest * w * (1.0F - move);
		if (mainPose == HumanoidModel.ArmPose.EMPTY && rw > 0.001F) {
			restOnKnee(m, rightMain, highLeg, highShin, rw);
		}
		// a free off arm in a touch from the splay
		HumanoidModel.ArmPose offPose = rightMain ? state.leftArmPose : state.rightArmPose;
		if (offPose == HumanoidModel.ArmPose.EMPTY) {
			if (rightMain) {
				m.leftArm.zRot += crouchOffIn * w;
			} else {
				m.rightArm.zRot -= crouchOffIn * w;
			}
		}
	}

	/**
	 * The upper arm from the shoulder toward a spot on top of the thigh just behind the knee (the elbow there), the forearm
	 * laid forward along the thigh over the knee. w blends from the current arm pose.
	 */
	private static void restOnKnee(PlayerModel m, boolean right, ModelPart leg, ModelPart shin, float w) {
		ModelPart arm = right ? m.rightArm : m.leftArm;
		String fn = right ? "right_forearm" : "left_forearm";
		if (!arm.hasChild(fn)) {
			return;
		}
		ModelPart fore = arm.getChild(fn);
		// the knee (the shin's pivot) in model space
		Q.rotationZYX(leg.zRot, leg.yRot, leg.xRot);
		V.set(shin.x, shin.y, shin.z);
		Q.transform(V);
		float kx = leg.x + V.x + (right ? -crouchRestOut : crouchRestOut);
		float ky = leg.y + V.y - 4.0F - crouchRestUp, kz = leg.z + V.z + crouchRestBack;
		float ux = kx - arm.x, uy = ky - arm.y, uz = kz - arm.z;
		float len = Mth.sqrt(ux * ux + uy * uy + uz * uz);
		if (len < 0.5F) {
			return;
		}
		ux /= len;
		uy /= len;
		uz /= len;
		// upper arm along u: (0,1,0) under Rz(phi)*Rx(theta) = (-cos(theta) sin(phi), cos(theta) cos(phi), sin(theta))
		float theta = (float) Math.asin(Math.clamp(uz, -1.0F, 1.0F));
		float phi = (float) Math.atan2(-ux, uy);
		// forearm forward and down in model space, into the arm's frame; the elbow bends about the arm's x axis
		Q.rotationZYX(phi, 0.0F, theta).conjugate();
		V.set(0.0F, Mth.sin(crouchForeDown), -Mth.cos(crouchForeDown));
		Q.transform(V);
		float bend = Math.clamp((float) Math.atan2(V.z, V.y), -2.3F, 0.0F);
		if (theta != theta || phi != phi || bend != bend) {
			return;
		}
		arm.xRot = Mth.lerp(w, arm.xRot, theta);
		arm.yRot = Mth.lerp(w, arm.yRot, 0.0F);
		arm.zRot = Mth.lerp(w, arm.zRot, phi);
		fore.xRot = Mth.lerp(w, fore.xRot, bend);
	}

	// ---------------------------------------------------------------- prone

	private static void prone(AvatarRenderState state, PlayerModel m, float w, float move, boolean armsFree) {
		ModelPart shinR = m.rightLeg.getChild("right_shin"), shinL = m.leftLeg.getChild("left_shin");
		boolean rightMain = state.mainArm != HumanoidArm.LEFT;
		float still = w * (1.0F - (1.0F - proneCrawlKeep) * move);

		// legs a little apart (a right thigh trailing back swings out on -yRot, a left one on +yRot)
		m.rightLeg.yRot -= proneLegsApart * w;
		m.leftLeg.yRot += proneLegsApart * w;
		// the main-side leg bent slightly, knee out: rolled about its axis so the bend lies along the ground (the shin
		// folds back in, the foot stays low)
		if (still > 0.001F) {
			ModelPart leg = rightMain ? m.rightLeg : m.leftLeg, shin = rightMain ? shinR : shinL;
			float side = rightMain ? 1.0F : -1.0F;
			leg.yRot -= side * proneKneeOut * still;
			rollLeg(leg, side * proneKneeRoll * still);
			shin.xRot += proneKneeBend * still;
		}

		// crawling: the shoulders roll with the reach (the crawl's clock); a rigid roll of the torso about its long axis,
		// the shoulders and hips moved with it
		float clk = TacticalPoseDebug.clock() * TacticalPoseDebug.moveSpeed;
		float roll = proneShoulderRoll * Mth.sin(clk) * move * w;
		if (roll != 0.0F) {
			float c = Mth.cos(roll), s = Mth.sin(roll);
			m.body.zRot += roll;
			rollAbout(m.rightArm, m.body, c, s);
			rollAbout(m.leftArm, m.body, c, s);
			rollAbout(m.rightLeg, m.body, c, s);
			rollAbout(m.leftLeg, m.body, c, s);
			if (armsFree) {
				m.rightArm.zRot += roll;
				m.leftArm.zRot += roll;
			}
		}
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

	/** Model (y, z) of a leg's foot (the end of the shin): pivot + R_leg * (knee + R_shin * shin), into out. */
	private static void foot(ModelPart leg, ModelPart shin, float[] out) {
		Q.rotationZYX(shin.zRot, shin.yRot, shin.xRot);
		V.set(0.0F, LEG, 0.0F);
		Q.transform(V);
		V.add(shin.x, shin.y, shin.z);
		Q.rotationZYX(leg.zRot, leg.yRot, leg.xRot);
		Q.transform(V);
		out[0] = leg.y + V.y;
		out[1] = leg.z + V.z;
	}

	/** Two-bone solve in the leg's swing plane: thigh xRot (ikA) and knee bend (ikK) reaching (ys below, z) from the hip. */
	private static void solve(float ys, float z) {
		float r = Math.clamp(Mth.sqrt(ys * ys + z * z), 0.5F, 2.0F * LEG - 0.01F);
		float c = (float) Math.acos(r / (2.0F * LEG));
		float phi = (float) Math.atan2(-z, ys);
		ikA = -(phi + c);
		ikK = 2.0F * c;
	}

	/**
	 * Keeps a foot planted after its hip moved: the change between the two-bone solutions (old hip to the old foot, new hip
	 * to the target) is added to the thigh and knee, so no change leaves the pose exactly as it was. The vertical reach is
	 * scaled by the leg's sideways splay (zRot).
	 */
	private static void plant(ModelPart leg, ModelPart shin, float hipY0, float hipZ0, float zRot0, float footY, float footZ, float targetZ) {
		solve((footY - hipY0) / Math.max(0.5F, Mth.cos(zRot0)), footZ - hipZ0);
		float a0 = ikA, k0 = ikK;
		solve((footY - leg.y) / Math.max(0.5F, Mth.cos(leg.zRot)), targetZ - leg.z);
		float da = ikA - a0, dk = ikK - k0;
		if (da == da && dk == dk) {
			leg.xRot += da;
			shin.xRot += dk;
		}
	}

	private static void shift(ModelPart p, float dy, float dz) {
		p.y += dy;
		p.z += dz;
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

	/** Moves a pivot with the torso turned by (c, s) about the neck's x axis (y-z plane), so it stays on the torso. */
	private static void aboutNeck(ModelPart p, ModelPart body, float c, float s) {
		float ry = p.y - body.y, rz = p.z - body.z;
		p.y = body.y + ry * c - rz * s;
		p.z = body.z + ry * s + rz * c;
	}

	/** Moves a pivot with the torso rolled by (c, s) about the body pivot's z axis (x-y plane). */
	private static void rollAbout(ModelPart p, ModelPart body, float c, float s) {
		float rx = p.x - body.x, ry = p.y - body.y;
		p.x = body.x + rx * c - ry * s;
		p.y = body.y + rx * s + ry * c;
	}
}
