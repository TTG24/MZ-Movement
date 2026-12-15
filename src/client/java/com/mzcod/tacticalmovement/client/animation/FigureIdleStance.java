package com.mzcod.tacticalmovement.client.animation;

import com.mzcod.tacticalmovement.client.cosmetics.physics.Figure;
import com.mzcod.tacticalmovement.client.debug.TacticalPoseDebug;
import com.mzcod.tacticalmovement.movement.MovementStance;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;

/**
 * A ready stance at idle for female figure players: standing still, the legs ease apart (feet a little wider), the
 * off-hand foot steps slightly forward, the hips settle over the back (main-hand side) leg and the knees soften.
 * On top of it, now and then (every ~12 s, per player) one of the idle animations plays for a few seconds:
 * 1. a weight shift: the hips move over the other leg and the unweighted knee relaxes (the feet stay planted);
 * 2. a hand on the hip (only a hand that holds nothing);
 * 3. a look around: the head (and, with both hands empty, the shoulders a little) turns to one side, then the other;
 * 4. a small stretch: both arms up overhead for a moment (both hands empty only; it replaces some look-arounds).
 *
 * Why a separate layer: it is only for figure players (everyone else keeps the vanilla idle) and only in plain standing
 * idle, so it owns its own per-player blend weight that is 0 in every other stance or motion and never fights those
 * poses. It is driven from the render state alone (walk speed, position, stance, held items) and the idles are timed off
 * the shared world clock, seeded by the entity id, so every client sees the same idle at the same moment.
 * Only leg angles / pivots, the torso's sideways tilt and the model's height change in the stance; the figure's mesh
 * (LimbBlend) follows the joints. The legs are posed so each foot lands on a planted spot and the whole model is lowered
 * by however much the spread lifted the feet, so the feet stay on the ground.
 *
 * Model space: y down, -z forward; a right leg (x -1.9) swings out on +zRot, a left leg on -zRot; -xRot = forward.
 */
public final class FigureIdleStance {
	// ---- tuning: ready stance (radians / model pixels) ----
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
	/** Blend rates (per second): easing in after the player stops (slow: it settles in), out when they move. */
	public static float rateIn = 3.0F;
	public static float rateOut = 25.0F;
	/** Walk speed (state.walkAnimationSpeed) above which the stance is gone at once / below which it may build. */
	public static float walkGate = 0.12F;
	public static float walkStill = 0.03F;
	/** Vertical speed (blocks per second) that counts as jumping / falling / riding up. */
	public static float climbSpeed = 0.35F;
	/** How long (s) the player must have been still before the stance builds. */
	public static float settle = 0.05F;

	// ---- tuning: idle animations (seconds / radians / model pixels) ----
	/** One idle may start in each slot of this many seconds (its start and kind are random per player and slot). */
	public static float slotLen = 12.0F;
	/** Chance that a slot stays empty (so the rhythm is not too regular). */
	public static float skipChance = 0.15F;
	/** An idle only starts once the player has stood still this long. */
	public static float stillLead = 2.5F;
	/** Weight shift: duration range, how far the knee of the leg that lets go relaxes. */
	public static float shiftMin = 5.5F, shiftMax = 7.5F;
	public static float relaxKnee = 0.22F;
	/** Hand on the hip: duration range; the hand's spot (out from the body's centre, below the shoulder pivot). */
	public static float hipMin = 4.5F, hipMax = 6.5F;
	public static float hipHandOut = 4.4F, hipHandDown = 7.6F;
	/** Hand on the hip: the elbow sets back this much; upper arm (shoulder to elbow) and forearm (elbow to hand) lengths. */
	public static float elbowBack = 0.28F;
	public static float upperLen = 4.0F, handLen = 5.5F;
	/** Look around: duration range, head yaw, the share the shoulders take (hands empty only), a slight dip of the head. */
	public static float lookMin = 4.0F, lookMax = 5.5F;
	public static float lookYaw = 0.6F, lookBody = 0.22F, lookDip = 0.06F;
	/** Stretch: duration range, the arms' raise (xRot, overhead), their spread, elbow give, head tilt back. */
	public static float stretchMin = 3.0F, stretchMax = 3.8F;
	public static float stretchRaise = 2.75F, stretchSpread = 0.3F, stretchElbow = 0.35F, stretchHead = 0.22F;
	/** Share of the look-around slots that become a stretch (when both hands are empty). */
	public static float stretchChance = 0.4F;
	/** How fast (per second) an arm leaves an idle when its hand takes an item (and returns when empty again). */
	public static float armRate = 12.0F;
	/** Seconds an idle cut short (the player moves off, another stance) takes to fade out, from where it was. */
	public static float idleOut = 0.35F;

	/** Debug (/tacticaledbg figidle): 0 = normal; 1-4 plays that idle on a loop for every figure player. */
	public static int forceIdle = 0;
	/** Debug: with forceIdle, 0..1 freezes that idle at this point of its timeline; below 0 it plays. */
	public static float forcePhase = -1.0F;

	private static final float LEG = 6.0F; // thigh and shin length (px)
	private static final int NONE = 0, SHIFT = 1, HIP = 2, LOOK = 3, STRETCH = 4;

	/**
	 * Per entity id: {weight, last nanos, last y, last motion nanos, world seconds when last not idle, right arm ok, left arm ok,
	 * idle fade, last idle's kind, progress, flip, envelope, slot its choices were made in, both hands free then, hand on
	 * the right hip}.
	 */
	private static final Map<Integer, double[]> STATE = new HashMap<>();

	/** The idle picked for the player being posed (render thread only): kind, 0..1 envelope, 0..1 progress, its side. */
	private static int kind;
	private static float env, prog;
	private static boolean flip;
	/** This frame's step (s) for the player being posed; whether they are in a state no stance or idle shows in at all. */
	private static float frameDt;
	private static boolean hardOff;

	private FigureIdleStance() {
	}

	/**
	 * Layers the stance and idles on the posed model (call at the end of PlayerModel.setupAnim, after the stance
	 * animations, before custom poses). No-op for non-figure players.
	 */
	public static void apply(AvatarRenderState state, PlayerModel model) {
		if (!(state instanceof TacticalRenderStateAccess t)) {
			return;
		}
		boolean figure = state.id != com.mzcod.tacticalmovement.client.cosmetics.FigurePose.ID
			&& com.mzcod.tacticalmovement.client.cosmetics.physics.FigureKind.of(state).female();
		if (!figure) {
			return;
		}
		if (!model.rightLeg.hasChild("right_shin") || !model.leftLeg.hasChild("left_shin")) {
			return;
		}
		double[] s = entry(state);
		float w = weight(state, t, s);
		if (w <= 0.001F && s[7] <= 0.0) {
			return;
		}
		boolean rightMain = state.mainArm != HumanoidArm.LEFT;
		boolean busy = state.isUsingItem || state.swingAnimation > 0.0F || state.currentSwing != null || GunAnim.posed(state);
		boolean freeR = !busy && state.rightHandItemStack.isEmpty(), freeL = !busy && state.leftHandItemStack.isEmpty();
		// an arm eases out of an idle when its hand takes something (no pop), and back when it is empty again
		s[5] = ease(s[5], freeR ? 1.0 : 0.0, armRate * frameDt);
		s[6] = ease(s[6], freeL ? 1.0 : 0.0, armRate * frameDt);
		schedule(state, t, s, freeR, freeL);
		fade(s);

		float side = rightMain ? 1.0F : -1.0F;
		float relax = 0.0F;
		if (kind == SHIFT) {
			side *= 1.0F - 2.0F * env;
			relax = relaxKnee * env;
		}
		if (w > 0.001F) {
			pose(state, model, w, side, relax);
		}

		// (env already carries the idle's fade: an idle cut short eases out from where it was, not with the legs' stance)
		float iw = env;
		if (iw <= 0.001F) {
			return;
		}
		if (kind == HIP) {
			// the weighted (main-hand) hip if that hand is empty, else the other (picked as the idle started)
			boolean right = s[14] > 0.5;
			handOnHip(model, right, iw * (float) (right ? s[5] : s[6]));
		} else if (kind == LOOK) {
			look(model, iw, (float) Math.min(s[5], s[6]));
		} else if (kind == STRETCH) {
			stretch(model, iw * (float) Math.min(s[5], s[6]));
		}
	}

	private static double[] entry(AvatarRenderState state) {
		long now = System.nanoTime();
		if (STATE.size() > 64) {
			STATE.values().removeIf(v -> (now - (long) v[1]) > 5_000_000_000L);
		}
		double[] s = STATE.get(state.id);
		if (s == null) {
			s = new double[] { 0.0, now, state.y, now, worldSeconds(state), 1.0, 1.0, 0.0, NONE, 0.0, 0.0, 0.0, Double.NaN, 0.0, 0.0 };
			STATE.put(state.id, s);
		}
		return s;
	}

	/** Eased 0..1 weight for this player: builds while plainly standing still, drops at once on any motion or stance. */
	private static float weight(AvatarRenderState state, TacticalRenderStateAccess t, double[] s) {
		long now = System.nanoTime();
		float dt = (float) Math.min(0.1, Math.max(0.0, (now - (long) s[1]) / 1.0E9));
		frameDt = 0.0F;
		// several draws of one player in a frame (world, inventory, layers) share it: only step on a real frame gap
		if (dt > 0.002F) {
			if (Math.abs(state.y - s[2]) / dt > climbSpeed) {
				s[3] = now;
			}
			s[1] = now;
			s[2] = state.y;
			frameDt = dt;
		}
		float speed = state.walkAnimationSpeed;
		// off at once only where the whole body is in another state; anything else eases it out (a crouch, prone or sneak
		// fades it as its own blend comes in, a held pose as it blends in)
		hardOff = TacticalPoseDebug.enabled || CustomPoses.isActive(state.id) || state.isPassenger || state.isFallFlying
			|| state.isVisuallySwimming || state.isAutoSpinAttack || state.swimAmount > 0.01F || state.deathTime > 0.0F
			|| (state.pose != null && state.pose != Pose.STANDING && state.pose != Pose.CROUCHING);
		boolean plain = !hardOff && t.tacticalMovement$getStance() == MovementStance.STANDING
			&& t.tacticalMovement$getProneBlend() < 0.001F && t.tacticalMovement$getCrouchBlend() < 0.001F
			&& !state.isCrouching && !state.isInWater && (state.pose == null || state.pose == Pose.STANDING)
			&& !FigurePoses.isActive(state.id);
		// the stance may start building while the last of the walk fades (the gate below keeps it off the stride)
		if (speed > walkGate) {
			s[3] = now;
		}
		boolean still = (now - (long) s[3]) / 1.0E9 > settle;
		float target = plain && still ? 1.0F : 0.0F;
		if (target < 1.0F) {
			s[4] = worldSeconds(state); // idles count their lead from here
		}
		float wt = (float) s[0];
		if (dt > 0.0F) {
			float rate = target > wt ? rateIn : rateOut;
			wt += (target - wt) * Math.min(1.0F, dt * rate);
		}
		if (hardOff) {
			wt = 0.0F;
		}
		s[0] = wt;
		// gone as the legs start to walk (the walk speed ramps within a tick or two: the stride takes the legs over)
		float gate = 1.0F - Mth.clamp((speed - walkStill) / (walkGate - walkStill), 0.0F, 1.0F);
		// the other stances' own smoothed blends take it out continuously as they come in
		float other = Mth.clamp(Math.max(t.tacticalMovement$getCrouchBlend(), t.tacticalMovement$getProneBlend()), 0.0F, 1.0F);
		float sn = Mth.clamp(t.tacticalMovement$getSneakBlend(), 0.0F, 1.0F);
		// smoothstep so it settles in and out softly
		return smooth(wt * gate * (1.0F - other) * (1.0F - sn));
	}

	/**
	 * The idle's own fade (s[7]): while one plays it is on and the idle is remembered; when it is cut short (the player
	 * moves off, another stance, a pose) the remembered idle stays where it was and fades out over idleOut, instead of
	 * vanishing in a frame. Sets kind / env / prog / flip to what is drawn (env times the fade).
	 */
	private static void fade(double[] s) {
		if (hardOff) {
			s[7] = 0.0;
			s[8] = NONE;
			kind = NONE;
			env = 0.0F;
			return;
		}
		if (kind != NONE) {
			s[7] = Math.min(1.0, s[7] + frameDt / 0.15);
			s[8] = kind;
			s[9] = prog;
			s[10] = flip ? 1.0 : 0.0;
			s[11] = env;
		} else {
			s[7] = Math.max(0.0, s[7] - frameDt / Math.max(0.05F, idleOut));
			if (s[7] > 0.0 && s[8] != NONE) {
				kind = (int) s[8];
				prog = (float) s[9];
				flip = s[10] > 0.5;
				env = (float) s[11];
			} else {
				s[8] = NONE;
			}
		}
		env *= smooth((float) s[7]);
	}

	/**
	 * Picks this moment's idle for the player from the shared world clock and the entity id (so every client agrees),
	 * into kind / env / prog / flip. An idle only plays if the player was already standing still before it started,
	 * so stopping never drops you into the middle of one.
	 */
	private static void schedule(AvatarRenderState state, TacticalRenderStateAccess t, double[] s, boolean freeR, boolean freeL) {
		kind = NONE;
		env = 0.0F;
		double gs = worldSeconds(state);
		if (gs < 0.0) {
			return; // off-world (menus): the plain stance only
		}
		int k;
		float dur, f;
		if (forceIdle > 0) {
			k = Math.min(forceIdle, STRETCH);
			dur = duration(k, 0.5F);
			if (forcePhase >= 0.0F) {
				f = Math.min(forcePhase, 1.0F);
			} else {
				double cyc = dur + 1.5;
				double u = (gs - s[4] - 0.5) % cyc;
				if (u < 0.0 || u > dur) {
					return;
				}
				f = (float) (u / dur);
			}
			flip = false;
			choose(state, s, Double.NaN, freeR, freeL);
		} else {
			double ph = unit(mix(state.id, Long.MIN_VALUE)) * slotLen;
			double tt = gs + ph;
			long n = (long) Math.floor(tt / slotLen);
			double u = tt - n * slotLen;
			long h = mix(state.id, n);
			if (unit(h) < skipChance) {
				return;
			}
			k = 1 + Math.min(2, (int) (unit(h * 31 + 7) * 3.0));
			// a stretch needs both hands empty at its start (decided once: it never turns into a look mid-way)
			if (k == LOOK && unit(h * 17 + 3) < stretchChance && s[12] == n && s[13] > 0.5) {
				k = STRETCH;
			}
			dur = duration(k, (float) unit(h * 13 + 5));
			double start = unit(h * 29 + 11) * Math.max(0.0, slotLen - dur);
			if (n * slotLen - ph + start < s[4] + stillLead) {
				return;
			}
			f = (float) ((u - start) / dur);
			if (f < 0.0F || f > 1.0F) {
				return;
			}
			if (s[12] != n) {
				// the idle's first frame: its hand choices are made now and kept to its end (a hand that takes an item
				// later only eases its arm out)
				choose(state, s, n, freeR, freeL);
				if (k == LOOK && s[13] > 0.5 && unit(h * 17 + 3) < stretchChance) {
					k = STRETCH;
					dur = duration(k, (float) unit(h * 13 + 5));
					start = unit(h * 29 + 11) * Math.max(0.0, slotLen - dur);
					f = (float) ((u - start) / dur);
					if (f < 0.0F || f > 1.0F) {
						return;
					}
				}
			}
			flip = (h & 1L) != 0;
		}
		// arm and head idles are leg-free; never in the local player's own first-person view
		boolean fp = t.tacticalMovement$isLocalPlayer() && Minecraft.getInstance().options.getCameraType().isFirstPerson();
		if (k != SHIFT && fp) {
			return;
		}
		kind = k;
		prog = f;
		env = switch (k) {
			case SHIFT -> envelope(f, 0.22F, 0.22F);
			case HIP -> envelope(f, 0.16F, 0.16F);
			case STRETCH -> envelope(f, 0.35F, 0.4F);
			default -> 1.0F; // the look-around's own keys start and end at rest
		};
	}

	/** Records the hand choices of the idle starting in slot n: both hands free (a stretch may play), which hip. */
	private static void choose(AvatarRenderState state, double[] s, double n, boolean freeR, boolean freeL) {
		boolean rightMain = state.mainArm != HumanoidArm.LEFT;
		s[12] = n;
		s[13] = freeR && freeL ? 1.0 : 0.0;
		s[14] = (rightMain ? freeR || !freeL : !(freeL || !freeR)) ? 1.0 : 0.0;
	}

	private static float duration(int k, float r) {
		return switch (k) {
			case SHIFT -> Mth.lerp(r, shiftMin, shiftMax);
			case HIP -> Mth.lerp(r, hipMin, hipMax);
			case STRETCH -> Mth.lerp(r, stretchMin, stretchMax);
			default -> Mth.lerp(r, lookMin, lookMax);
		};
	}

	/** Poses the legs into the stance at weight w and lowers the model so the feet stay on the ground. side: +1 = the
	 * weight on the right leg, -1 the left (in between while shifting); relax bends the main-hand leg's knee. */
	private static void pose(AvatarRenderState state, PlayerModel m, float w, float side, float relax) {
		ModelPart shinR = m.rightLeg.getChild("right_shin"), shinL = m.leftLeg.getChild("left_shin");
		boolean rightMain = state.mainArm != HumanoidArm.LEFT;
		// main-hand leg back (and carrying the weight), the other forward
		float xR = rightMain ? backStep : -frontStep, xL = rightMain ? -frontStep : backStep;
		float groundR = m.rightLeg.y + 2.0F * LEG, groundL = m.leftLeg.y + 2.0F * LEG;
		// planted feet: each a little outside its hip
		float footR = m.rightLeg.x - 2.0F * LEG * Mth.sin(width), footL = m.leftLeg.x + 2.0F * LEG * Mth.sin(width);

		// weight shift: the torso tilts about the neck so the hips slide toward the weighted leg; the legs' pivots follow
		float shift = hipShift * (1.0F + shiftSway * Mth.sin(state.ageInTicks / 20.0F * shiftRate)) * w;
		float dx = -shift * side;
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

		// the leg that let go of the weight relaxes: knee forward, heel up (it no longer sets the floor)
		float r = relax * w;
		if (r > 0.0F) {
			ModelPart leg = rightMain ? m.rightLeg : m.leftLeg, shin = rightMain ? shinR : shinL;
			leg.xRot -= 0.5F * r;
			shin.xRot += r;
			float low = leg.y + Mth.cos(leg.zRot) * LEG * (Mth.cos(leg.xRot) + Mth.cos(leg.xRot + shin.xRot));
			if (rightMain) {
				lowR = low;
			} else {
				lowL = low;
			}
		}

		// feet back on the ground: move everything by the lift of the foot that carries the weight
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

	/**
	 * Hand on the hip: a two-bone reach in the body's front plane from the shoulder to a spot on the side of the hip (which
	 * follows the torso's tilt), the elbow out to the side and set back a little. w blends from the current arm pose.
	 */
	private static void handOnHip(PlayerModel m, boolean right, float w) {
		if (w <= 0.001F) {
			return;
		}
		ModelPart arm = right ? m.rightArm : m.leftArm;
		String fn = right ? "right_forearm" : "left_forearm";
		if (!arm.hasChild(fn)) {
			return;
		}
		ModelPart fore = arm.getChild(fn);
		float out = right ? -1.0F : 1.0F; // +x is the left side
		// the spot on the hip, moved with the torso's tilt about the neck
		float ty = arm.y + hipHandDown;
		float tx = m.body.x + out * hipHandOut - (ty - m.body.y) * Mth.sin(m.body.zRot);
		float dxOut = (tx - arm.x) * out; // + = outward
		float dy = ty - arm.y;
		float d = Mth.clamp(Mth.sqrt(dxOut * dxOut + dy * dy), Math.abs(upperLen - handLen) + 0.1F, upperLen + handLen - 0.05F);
		float toT = (float) Math.atan2(dxOut, dy); // from straight down, + = outward
		float cosA = Mth.clamp((upperLen * upperLen + d * d - handLen * handLen) / (2.0F * upperLen * d), -1.0F, 1.0F);
		float cosB = Mth.clamp((upperLen * upperLen + handLen * handLen - d * d) / (2.0F * upperLen * handLen), -1.0F, 1.0F);
		float theta = toT + (float) Math.acos(cosA); // upper arm out from down
		float bend = Mth.PI - (float) Math.acos(cosB); // forearm folds back in
		// right arm: out on +zRot, left arm on -zRot
		arm.xRot = Mth.lerp(w, arm.xRot, elbowBack);
		arm.yRot = Mth.lerp(w, arm.yRot, 0.0F);
		arm.zRot = Mth.lerp(w, arm.zRot, -out * theta);
		fore.xRot = Mth.lerp(w, fore.xRot, -elbowBack * 0.5F);
		fore.yRot = Mth.lerp(w, fore.yRot, 0.0F);
		fore.zRot = Mth.lerp(w, fore.zRot, out * bend);
	}

	/**
	 * Look around: the head turns to one side, holds, sweeps to the other, then back to the front (keys in prog); with
	 * both hands empty the shoulders turn a share of it (the arms' pivots ride round with the torso, as vanilla's swing does).
	 */
	private static void look(PlayerModel m, float w, float armsOk) {
		float f = prog;
		float y;
		if (f < 0.22F) {
			y = smooth(f / 0.22F);
		} else if (f < 0.42F) {
			y = 1.0F;
		} else if (f < 0.66F) {
			y = Mth.lerp(smooth((f - 0.42F) / 0.24F), 1.0F, -0.7F);
		} else if (f < 0.8F) {
			y = -0.7F;
		} else {
			y = -0.7F * (1.0F - smooth((f - 0.8F) / 0.2F));
		}
		y *= flip ? -1.0F : 1.0F;
		float yaw = lookYaw * y * w;
		float body = lookBody * yaw * armsOk;
		m.head.yRot += yaw;
		m.head.xRot += lookDip * Math.abs(y) * w;
		if (body != 0.0F) {
			m.body.yRot += body;
			float cb = Mth.cos(body), sb = Mth.sin(body);
			turnAbout(m.rightArm, m.body, cb, sb);
			turnAbout(m.leftArm, m.body, cb, sb);
			m.rightArm.yRot += body;
			m.leftArm.yRot += body;
		}
	}

	/** A small stretch: both arms rise overhead in a V, the elbows giving a little, the head tipping back. */
	private static void stretch(PlayerModel m, float w) {
		if (w <= 0.001F) {
			return;
		}
		// overhead the outward swing flips: the right arm opens on -zRot
		m.rightArm.xRot = Mth.lerp(w, m.rightArm.xRot, -stretchRaise);
		m.rightArm.yRot = Mth.lerp(w, m.rightArm.yRot, 0.0F);
		m.rightArm.zRot = Mth.lerp(w, m.rightArm.zRot, -stretchSpread);
		m.leftArm.xRot = Mth.lerp(w, m.leftArm.xRot, -stretchRaise);
		m.leftArm.yRot = Mth.lerp(w, m.leftArm.yRot, 0.0F);
		m.leftArm.zRot = Mth.lerp(w, m.leftArm.zRot, stretchSpread);
		if (m.rightArm.hasChild("right_forearm")) {
			ModelPart fr = m.rightArm.getChild("right_forearm");
			fr.xRot = Mth.lerp(w, fr.xRot, -stretchElbow);
			fr.yRot = Mth.lerp(w, fr.yRot, 0.0F);
			fr.zRot = Mth.lerp(w, fr.zRot, 0.0F);
		}
		if (m.leftArm.hasChild("left_forearm")) {
			ModelPart fl = m.leftArm.getChild("left_forearm");
			fl.xRot = Mth.lerp(w, fl.xRot, -stretchElbow);
			fl.yRot = Mth.lerp(w, fl.yRot, 0.0F);
			fl.zRot = Mth.lerp(w, fl.zRot, 0.0F);
		}
		m.head.xRot -= stretchHead * w;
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

	/** Moves an arm's pivot round the torso's pivot by a turn (cb, sb) about y, as ModelPart's own yRot turns points. */
	private static void turnAbout(ModelPart arm, ModelPart body, float cb, float sb) {
		float rx = arm.x - body.x, rz = arm.z - body.z;
		arm.x = body.x + rx * cb + rz * sb;
		arm.z = body.z - rx * sb + rz * cb;
	}

	/** World time in seconds (the server's clock, the same on every client), or -1 off-world. */
	private static double worldSeconds(AvatarRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return -1.0;
		}
		float frac = state.ageInTicks - Mth.floor(state.ageInTicks);
		return (mc.level.getGameTime() + frac) / 20.0;
	}

	private static float envelope(float f, float in, float out) {
		return smooth(f / in) * smooth((1.0F - f) / out);
	}

	private static float smooth(float x) {
		float e = Mth.clamp(x, 0.0F, 1.0F);
		return e * e * (3.0F - 2.0F * e);
	}

	private static double ease(double v, double target, float k) {
		return v + (target - v) * Math.min(1.0F, Math.max(0.0F, k));
	}

	/** A well-mixed 64-bit hash of (id, n). */
	private static long mix(int id, long n) {
		long z = n * 0x9E3779B97F4A7C15L + id * 0xC2B2AE3D27D4EB4FL + 0x165667B19E3779F9L;
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	/** 0..1 from a hash (re-mixed so derived seeds like h * 31 + 7 stay independent). */
	private static double unit(long h) {
		return (mix((int) h, h >>> 17) >>> 11) * 0x1.0p-53;
	}
}
