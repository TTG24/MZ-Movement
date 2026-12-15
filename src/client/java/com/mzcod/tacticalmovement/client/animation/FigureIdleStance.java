package com.mzcod.tacticalmovement.client.animation;

import com.mzcod.tacticalmovement.client.cosmetics.physics.Figure;
import com.mzcod.tacticalmovement.client.debug.TacticalPoseDebug;
import com.mzcod.tacticalmovement.movement.MovementStance;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;

/**
 * A ready stance at idle for female figure players: standing still, the legs ease apart (feet a little wider), the
 * off-hand foot steps slightly forward, the hips settle over the back (main-hand side) leg and the knees soften.
 *
 * Why a separate layer: it is only for figure players (everyone else keeps the vanilla idle) and only in plain standing
 * idle, so it owns its own per-player blend weight that is 0 in every other stance or motion and never fights those
 * poses. It is driven from the render state alone (walk speed, position, stance), so it works for every player drawn.
 * Only leg angles / pivots, the torso's sideways tilt and the model's height change; the figure's mesh (LimbBlend)
 * follows the joints. The legs are posed so each foot lands on a planted spot and the whole model is lowered by however
 * much the spread lifted the feet, so the feet stay on the ground.
 *
 * Model space: y down, -z forward; a right leg (x -1.9) swings out on +zRot, a left leg on -zRot; -xRot = forward.
 */
public final class FigureIdleStance {
	// ---- tuning (radians / model pixels) ----
	/** Abduction of each leg at full stance: about 5 degrees, the feet a little past shoulder width. */
	public static float width = 0.13F;
	/** The front (off-hand side) foot steps forward this much. */
	public static float frontStep = 0.18F;
	/** The back (main-hand side) foot sets back this much. */
	public static float backStep = 0.07F;
	/** Extra knee bend (shin) on both legs; the thigh takes half of it forward so the foot stays under the hip. */
	public static float softKnee = 0.08F;
	/** Hips shift this many pixels toward the back leg (the torso tilts about the neck, so the shoulders stay put). */
	public static float hipShift = 0.55F;
	/** Slow breathing of the weight shift (fraction of hipShift) and its rate (radians per second). */
	public static float shiftSway = 0.18F;
	public static float shiftRate = 0.45F;
	/** Blend rates (per second): easing in after the player stops, out when they move. */
	public static float rateIn = 10.0F;
	public static float rateOut = 25.0F;
	/** Walk speed (state.walkAnimationSpeed) above which the stance is gone at once / below which it may build. */
	public static float walkGate = 0.12F;
	public static float walkStill = 0.03F;
	/** Vertical speed (blocks per second) that counts as jumping / falling / riding up. */
	public static float climbSpeed = 0.35F;
	/** How long (s) the player must have been still before the stance builds. */
	public static float settle = 0.05F;

	private static final float LEG = 6.0F; // thigh and shin length (px)

	/** Per entity id: {weight, last nanos, last y, last motion nanos}. */
	private static final Map<Integer, double[]> STATE = new HashMap<>();

	private FigureIdleStance() {
	}

	/**
	 * Layers the stance on the posed model (call at the end of PlayerModel.setupAnim, after the stance animations,
	 * before custom poses). No-op for non-figure players.
	 */
	public static void apply(AvatarRenderState state, PlayerModel model) {
		if (!(state instanceof TacticalRenderStateAccess t)) {
			return;
		}
		boolean figure = state.id != com.mzcod.tacticalmovement.client.cosmetics.FigurePose.ID && Figure.of(state) != null;
		if (!figure) {
			return;
		}
		if (!model.rightLeg.hasChild("right_shin") || !model.leftLeg.hasChild("left_shin")) {
			return;
		}
		float w = weight(state, t);
		if (w <= 0.001F) {
			return;
		}
		pose(state, model, w);
	}

	/** Eased 0..1 weight for this player: builds while plainly standing still, drops at once on any motion or stance. */
	private static float weight(AvatarRenderState state, TacticalRenderStateAccess t) {
		long now = System.nanoTime();
		if (STATE.size() > 64) {
			STATE.values().removeIf(v -> (now - (long) v[1]) > 5_000_000_000L);
		}
		double[] s = STATE.get(state.id);
		if (s == null) {
			s = new double[] { 0.0, now, state.y, now };
			STATE.put(state.id, s);
		}
		float dt = (float) Math.min(0.1, Math.max(0.0, (now - (long) s[1]) / 1.0E9));
		// several draws of one player in a frame (world, inventory, layers) share it: only step on a real frame gap
		if (dt > 0.002F) {
			if (Math.abs(state.y - s[2]) / dt > climbSpeed) {
				s[3] = now;
			}
			s[1] = now;
			s[2] = state.y;
		}
		float speed = state.walkAnimationSpeed;
		boolean plain = t.tacticalMovement$getStance() == MovementStance.STANDING
			&& t.tacticalMovement$getProneBlend() < 0.001F && t.tacticalMovement$getCrouchBlend() < 0.001F
			&& !TacticalPoseDebug.enabled && !CustomPoses.isActive(state.id)
			&& !state.isCrouching && !state.isPassenger && !state.isFallFlying && !state.isVisuallySwimming
			&& !state.isAutoSpinAttack && !state.isInWater && state.swimAmount <= 0.01F && state.deathTime <= 0.0F
			&& (state.pose == null || state.pose == Pose.STANDING);
		// the stance may start building while the last of the walk fades (the gate below keeps it off the stride)
		if (speed > walkGate) {
			s[3] = now;
		}
		boolean still = (now - (long) s[3]) / 1.0E9 > settle;
		float target = plain && still ? 1.0F : 0.0F;
		float wt = (float) s[0];
		if (dt > 0.0F) {
			float rate = target > wt ? rateIn : rateOut;
			wt += (target - wt) * Math.min(1.0F, dt * rate);
		}
		if (!plain) {
			wt = 0.0F; // never fight another stance
		}
		s[0] = wt;
		// gone at once as the legs start to walk (the walk speed ramps within a tick or two)
		float gate = 1.0F - Mth.clamp((speed - walkStill) / (walkGate - walkStill), 0.0F, 1.0F);
		// smoothstep so it settles in and out softly
		float e = wt * gate;
		return e * e * (3.0F - 2.0F * e);
	}

	/** Poses the legs into the stance at weight w and lowers the model so the feet stay on the ground. */
	private static void pose(AvatarRenderState state, PlayerModel m, float w) {
		ModelPart shinR = m.rightLeg.getChild("right_shin"), shinL = m.leftLeg.getChild("left_shin");
		boolean rightMain = state.mainArm != HumanoidArm.LEFT;
		// main-hand leg back (and carrying the weight), the other forward
		float xR = rightMain ? backStep : -frontStep, xL = rightMain ? -frontStep : backStep;
		float groundR = m.rightLeg.y + 2.0F * LEG, groundL = m.leftLeg.y + 2.0F * LEG;
		// planted feet: each a little outside its hip
		float footR = m.rightLeg.x - 2.0F * LEG * Mth.sin(width), footL = m.leftLeg.x + 2.0F * LEG * Mth.sin(width);

		// weight shift: the torso tilts about the neck so the hips slide toward the back leg; the legs' pivots follow
		float shift = hipShift * (1.0F + shiftSway * Mth.sin(state.ageInTicks / 20.0F * shiftRate)) * w;
		float dx = rightMain ? -shift : shift;
		float a = (float) Math.asin(Mth.clamp(-dx / (2.0F * LEG), -0.5F, 0.5F));
		float ca = Mth.cos(a), sa = Mth.sin(a);
		hipFollow(m.rightLeg, m.body, ca, sa);
		hipFollow(m.leftLeg, m.body, ca, sa);
		m.body.zRot += a;

		// stride and soft knees, blended from whatever the standing animation set
		float k = softKnee * w;
		m.rightLeg.xRot = Mth.lerp(w, m.rightLeg.xRot, xR) - 0.5F * k;
		m.leftLeg.xRot = Mth.lerp(w, m.leftLeg.xRot, xL) - 0.5F * k;
		shinR.xRot += k;
		shinL.xRot += k;

		// abduction that puts each foot on its planted spot from the shifted hip (vertical reach of the bent leg)
		float reachR = LEG * (Mth.cos(m.rightLeg.xRot) + Mth.cos(m.rightLeg.xRot + shinR.xRot));
		float reachL = LEG * (Mth.cos(m.leftLeg.xRot) + Mth.cos(m.leftLeg.xRot + shinL.xRot));
		float zR = (float) Math.asin(Mth.clamp((m.rightLeg.x - footR) / Math.max(1.0F, reachR), -0.4F, 0.4F));
		float zL = (float) Math.asin(Mth.clamp((m.leftLeg.x - footL) / Math.max(1.0F, reachL), -0.4F, 0.4F));
		m.rightLeg.zRot = Mth.lerp(w, m.rightLeg.zRot, zR);
		m.leftLeg.zRot = Mth.lerp(w, m.leftLeg.zRot, zL);

		// the tilted pelvis drops the free leg's hip: that knee bends a touch more so both feet reach the same floor
		float lowR = m.rightLeg.y + Mth.cos(m.rightLeg.zRot) * reachR;
		float lowL = m.leftLeg.y + Mth.cos(m.leftLeg.zRot) * reachL;
		if (lowR > lowL + 0.01F) {
			lowR = evenKnee(m.rightLeg, shinR, lowL);
		} else if (lowL > lowR + 0.01F) {
			lowL = evenKnee(m.leftLeg, shinL, lowR);
		}

		// feet back on the ground: move everything by the feet's lift (both at one height now)
		float drop = Math.min(groundR - lowR, groundL - lowL);
		if (drop != 0.0F && Math.abs(drop) < 2.0F) {
			m.body.y += drop;
			m.head.y += drop;
			m.rightArm.y += drop;
			m.leftArm.y += drop;
			m.rightLeg.y += drop;
			m.leftLeg.y += drop;
		}
	}

	/** Bends a leg's knee so its foot rises to footY (model y); returns where the foot ends up. */
	private static float evenKnee(ModelPart leg, ModelPart shin, float footY) {
		float cz = Math.max(0.5F, Mth.cos(leg.zRot));
		float c = Mth.clamp((footY - leg.y) / cz / LEG - Mth.cos(leg.xRot), -1.0F, 1.0F);
		float bend = (float) Math.acos(c) - leg.xRot;
		if (bend > shin.xRot && bend < 0.6F) {
			shin.xRot = bend;
		}
		return leg.y + cz * LEG * (Mth.cos(leg.xRot) + Mth.cos(leg.xRot + shin.xRot));
	}

	/** Moves a leg's pivot with the torso turned by (ca, sa) about its neck pivot (z axis), so the leg stays on its hip. */
	private static void hipFollow(ModelPart leg, ModelPart body, float ca, float sa) {
		float rx = leg.x - body.x, ry = leg.y - body.y;
		leg.x = body.x + rx * ca - ry * sa;
		leg.y = body.y + rx * sa + ry * ca;
	}
}
