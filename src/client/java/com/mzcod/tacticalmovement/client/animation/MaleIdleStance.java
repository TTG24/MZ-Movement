package com.mzcod.tacticalmovement.client.animation;

import com.mzcod.tacticalmovement.client.cosmetics.FigurePose;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureKind;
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
 * A ready stance at idle for male figure players (the counterpart of FigureIdleStance, which keeps the female figure):
 * standing still, the feet set a little wider than hers and nearly square (a short stagger), the weight even over both
 * legs, the knees just soft, the chin up and the shoulders a touch back, and empty arms hanging slightly away from the body.
 * On top of it, now and then (every ~12 s, per player) one of the idle animations plays for a few seconds:
 * 1. a weight shift onto one leg with the hands on the hips (each hand that holds nothing; the feet stay planted);
 * 2. a shoulder roll, then a neck stretch (the head tips to one side, then the other);
 * 3. a look around: the head (and, with both hands empty, the shoulders) turns to one side, then the other;
 * 4. arms crossed over the chest for a few seconds (both hands empty only; otherwise it is a look around).
 *
 * Why a separate layer: only male figure players get it and only in plain standing idle, so it owns its own per-player
 * blend weight that is 0 in every other stance or motion and never fights those poses (the same rules as the female
 * stance: render-state driven so it works for every player, the idles timed off the shared world clock seeded by the
 * entity id so every client agrees, cancelled by any movement, held items never moved, first person: legs only).
 * FigureIdleStance gates on FigureKind.female() and this on male(), so only one of the two ever runs for a player.
 * The arm idles are fixed joint angles fitted offline (shoulder / elbow / hand targets in model space, wide arms) and
 * blended in; the legs reuse the female stance's planted-feet solve.
 *
 * Model space: y down, -z forward; a right leg (x -1.9) swings out on +zRot, a left leg on -zRot; -xRot = forward.
 */
public final class MaleIdleStance {
	// ---- tuning: ready stance (radians / model pixels) ----
	/** Abduction of each leg at full stance: the feet a little wider than the female figure's (0.13). */
	public static float width = 0.17F;
	/** The off-hand foot steps forward this much, the main-hand foot back this much: a short, nearly square stagger. */
	public static float frontStep = 0.07F;
	public static float backStep = 0.04F;
	/** Extra knee bend (shin) on both legs; the thigh takes half of it forward so the foot stays under the hip. */
	public static float softKnee = 0.05F;
	/** Hips shift this many pixels toward the main-hand leg: small, the weight stays nearly even. */
	public static float hipShift = 0.2F;
	/** Slow breathing of the weight shift (fraction of hipShift) and its rate (radians per second). */
	public static float shiftSway = 0.25F;
	public static float shiftRate = 0.4F;
	/** Chin up (head xRot, - = up) and shoulders back (arm pivots, px) at full stance. */
	public static float chinUp = 0.05F;
	public static float shouldersBack = 0.35F;
	/** Empty arms hang this far out from the body (zRot), the elbows just soft. */
	public static float armsOut = 0.08F;
	public static float armsElbow = 0.1F;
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
	/** Weight shift with hands on the hips: duration range, how far the knee of the leg that lets go relaxes, the shift. */
	public static float shiftMin = 5.5F, shiftMax = 7.5F;
	public static float relaxKnee = 0.2F;
	public static float shiftHip = 0.6F;
	/** Shoulder roll + neck stretch: duration range, how high (px) and how far (px) the shoulders roll, the head's tilt. */
	public static float rollMin = 4.0F, rollMax = 5.0F;
	public static float rollUp = 0.8F, rollBack = 0.55F, neckTilt = 0.34F;
	/** Look around: duration range, head yaw, the share the shoulders take (hands empty only), a slight dip of the head. */
	public static float lookMin = 4.0F, lookMax = 5.5F;
	public static float lookYaw = 0.6F, lookBody = 0.3F, lookDip = 0.04F;
	/** Arms crossed: duration range. */
	public static float crossMin = 5.0F, crossMax = 7.0F;
	/** How fast (per second) an arm leaves an idle when its hand takes an item (and returns when empty again). */
	public static float armRate = 12.0F;
	/** Seconds an idle cut short (the player moves off, another stance) takes to fade out, from where it was. */
	public static float idleOut = 0.35F;

	/**
	 * Fitted arm angles (right arm; the left mirrors: y and z negated), {upper x, y, z, forearm x, y, z}.
	 * HIPS: fist on the side of the hip, elbow out and a little back (hand ~6 px out, clear of the hips and pants).
	 * CROSS_TOP / CROSS_UNDER: the forearm on top (higher, further out in front) and the one under it, hands at the centre.
	 */
	private static final float[] HIPS = { 0.05F, 0.12F, 0.67F, -0.1F, 0.04F, -1.12F };
	private static final float[] CROSS_TOP = { -0.62F, -0.25F, -0.04F, -0.55F, -0.54F, -0.74F };
	private static final float[] CROSS_UNDER = { -0.6F, -0.09F, -0.16F, -0.01F, -0.01F, -0.95F };

	private static final float LEG = 6.0F; // thigh and shin length (px)
	private static final int NONE = 0, SHIFT = 1, ROLL = 2, LOOK = 3, CROSS = 4;

	/**
	 * Per entity id: {weight, last nanos, last y, last motion nanos, world seconds when last not idle, right arm ok, left arm ok,
	 * idle fade, last idle's kind, progress, flip, envelope, slot its choices were made in, both hands free then}.
	 */
	private static final Map<Integer, double[]> STATE = new HashMap<>();

	/** The idle picked for the player being posed (render thread only): kind, 0..1 envelope, 0..1 progress, its side. */
	private static int kind;
	private static float env, prog;
	private static boolean flip, firstPerson;
	/** This frame's step (s) for the player being posed; whether they are in a state no stance or idle shows in at all. */
	private static float frameDt;
	private static boolean hardOff;

	private MaleIdleStance() {
	}

	/**
	 * Layers the stance and idles on the posed model (call at the end of PlayerModel.setupAnim, after the stance
	 * animations, before custom poses). No-op for anyone but male figure players.
	 */
	public static void apply(AvatarRenderState state, PlayerModel model) {
		if (!(state instanceof TacticalRenderStateAccess t)) {
			return;
		}
		if (state.id == FigurePose.ID || !FigureKind.of(state).male()) {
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
		float okR = (float) s[5], okL = (float) s[6];
		schedule(state, t, s, freeR, freeL);
		fade(s);

		float side = rightMain ? 1.0F : -1.0F;
		float relax = 0.0F, shift = hipShift;
		if (kind == SHIFT) {
			// the weight goes over the off-hand leg (the main-hand leg lets go and relaxes)
			side *= 1.0F - 2.0F * env;
			relax = relaxKnee * env;
			shift = Mth.lerp(env, hipShift, shiftHip);
		}
		if (w > 0.001F) {
			pose(state, model, w, side, relax, shift);
			if (!firstPerson) {
				readyArms(model, w, okR, okL);
			}
		}

		// (env already carries the idle's fade: an idle cut short eases out from where it was, not with the legs' stance)
		float iw = env;
		if (iw <= 0.001F || firstPerson) {
			return; // the local player's own first-person view: legs only
		}
		switch (kind) {
			case SHIFT -> {
				setArm(model, true, HIPS, iw * okR);
				setArm(model, false, HIPS, iw * okL);
			}
			case ROLL -> roll(model, iw, okR, okL);
			case LOOK -> look(model, iw, Math.min(okR, okL));
			case CROSS -> {
				float c = iw * Math.min(okR, okL);
				// flip: the left forearm on top
				setArm(model, true, flip ? CROSS_UNDER : CROSS_TOP, c);
				setArm(model, false, flip ? CROSS_TOP : CROSS_UNDER, c);
				model.head.xRot -= 0.04F * c;
			}
			default -> {
			}
		}
	}

	private static double[] entry(AvatarRenderState state) {
		long now = System.nanoTime();
		if (STATE.size() > 64) {
			STATE.values().removeIf(v -> (now - (long) v[1]) > 5_000_000_000L);
		}
		double[] s = STATE.get(state.id);
		if (s == null) {
			s = new double[] { 0.0, now, state.y, now, worldSeconds(state), 1.0, 1.0, 0.0, NONE, 0.0, 0.0, 0.0, Double.NaN, 0.0 };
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
	 * into kind / env / prog / flip. An idle only plays if the player was already standing still before it started.
	 * Debug: FigureIdleStance.forceIdle (/tacticaledbg figidle 1-4 [phase]) forces this set's idle of that number too.
	 */
	private static void schedule(AvatarRenderState state, TacticalRenderStateAccess t, double[] s, boolean freeR, boolean freeL) {
		kind = NONE;
		env = 0.0F;
		firstPerson = t.tacticalMovement$isLocalPlayer() && Minecraft.getInstance().options.getCameraType().isFirstPerson();
		double gs = worldSeconds(state);
		if (gs < 0.0) {
			return; // off-world (menus): the plain stance only
		}
		int k;
		float dur, f;
		if (FigureIdleStance.forceIdle > 0) {
			k = Math.min(FigureIdleStance.forceIdle, CROSS);
			dur = duration(k, 0.5F);
			if (FigureIdleStance.forcePhase >= 0.0F) {
				f = Math.min(FigureIdleStance.forcePhase, 1.0F);
			} else {
				double cyc = dur + 1.5;
				double u = (gs - s[4] - 0.5) % cyc;
				if (u < 0.0 || u > dur) {
					return;
				}
				f = (float) (u / dur);
			}
			flip = false;
		} else {
			double ph = unit(mix(state.id, Long.MIN_VALUE)) * slotLen;
			double tt = gs + ph;
			long n = (long) Math.floor(tt / slotLen);
			double u = tt - n * slotLen;
			long h = mix(state.id, n);
			if (unit(h) < skipChance) {
				return;
			}
			k = 1 + Math.min(3, (int) (unit(h * 31 + 7) * 4.0));
			// arms crossed need both hands empty at its start (decided once: it never turns into a look mid-way)
			if (k == CROSS && s[12] == n && s[13] < 0.5) {
				k = LOOK;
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
				// the idle's first frame: its hand choice is made now and kept to its end (a hand that takes an item later
				// only eases its arm out)
				s[12] = n;
				s[13] = freeR && freeL ? 1.0 : 0.0;
				if (k == CROSS && s[13] < 0.5) {
					k = LOOK;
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
		// first person: only the weight shift's legs (apply() skips every arm and head part there)
		if (k != SHIFT && firstPerson) {
			return;
		}
		kind = k;
		prog = f;
		env = switch (k) {
			case SHIFT -> envelope(f, 0.2F, 0.2F);
			case CROSS -> envelope(f, 0.15F, 0.15F);
			default -> 1.0F; // the roll and the look-around's own keys start and end at rest
		};
	}

	private static float duration(int k, float r) {
		return switch (k) {
			case SHIFT -> Mth.lerp(r, shiftMin, shiftMax);
			case ROLL -> Mth.lerp(r, rollMin, rollMax);
			case CROSS -> Mth.lerp(r, crossMin, crossMax);
			default -> Mth.lerp(r, lookMin, lookMax);
		};
	}

	/**
	 * Poses the legs into the stance at weight w and lowers the model so the feet stay on the ground (the same solve as
	 * the female stance, with the male numbers). side: +1 = the weight on the right leg, -1 the left; relax bends the
	 * main-hand leg's knee; shift is the hips' sideways travel (px).
	 */
	private static void pose(AvatarRenderState state, PlayerModel m, float w, float side, float relax, float shiftPx) {
		ModelPart shinR = m.rightLeg.getChild("right_shin"), shinL = m.leftLeg.getChild("left_shin");
		boolean rightMain = state.mainArm != HumanoidArm.LEFT;
		float xR = rightMain ? backStep : -frontStep, xL = rightMain ? -frontStep : backStep;
		float groundR = m.rightLeg.y + 2.0F * LEG, groundL = m.leftLeg.y + 2.0F * LEG;
		float footR = m.rightLeg.x - 2.0F * LEG * Mth.sin(width), footL = m.leftLeg.x + 2.0F * LEG * Mth.sin(width);

		// weight shift: the torso tilts about the neck so the hips slide toward the weighted leg; the legs' pivots follow
		float shift = shiftPx * (1.0F + shiftSway * Mth.sin(state.ageInTicks / 20.0F * shiftRate)) * w;
		float dx = -shift * side;
		float a = (float) Math.asin(Mth.clamp(-dx / (2.0F * LEG), -0.5F, 0.5F));
		float ca = Mth.cos(a), sa = Mth.sin(a);
		hipFollow(m.rightLeg, m.body, ca, sa);
		hipFollow(m.leftLeg, m.body, ca, sa);
		m.body.zRot += a;

		float k = softKnee * w;
		m.rightLeg.xRot = Mth.lerp(w, m.rightLeg.xRot, xR) - 0.5F * k;
		m.leftLeg.xRot = Mth.lerp(w, m.leftLeg.xRot, xL) - 0.5F * k;
		shinR.xRot += k;
		shinL.xRot += k;

		float reachR = LEG * (Mth.cos(m.rightLeg.xRot) + Mth.cos(m.rightLeg.xRot + shinR.xRot));
		float reachL = LEG * (Mth.cos(m.leftLeg.xRot) + Mth.cos(m.leftLeg.xRot + shinL.xRot));
		float zR = (float) Math.asin(Mth.clamp((m.rightLeg.x - footR) / Math.max(1.0F, reachR), -0.4F, 0.4F));
		float zL = (float) Math.asin(Mth.clamp((m.leftLeg.x - footL) / Math.max(1.0F, reachL), -0.4F, 0.4F));
		m.rightLeg.zRot = Mth.lerp(w, m.rightLeg.zRot, zR);
		m.leftLeg.zRot = Mth.lerp(w, m.leftLeg.zRot, zL);

		float lowR = m.rightLeg.y + Mth.cos(m.rightLeg.zRot) * reachR;
		float lowL = m.leftLeg.y + Mth.cos(m.leftLeg.zRot) * reachL;
		if (lowR > lowL + 0.01F) {
			lowR = evenKnee(m.rightLeg, shinR, lowL);
		} else if (lowL > lowR + 0.01F) {
			lowL = evenKnee(m.leftLeg, shinL, lowR);
		}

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

		float drop = Math.min(groundR - lowR, groundL - lowL);
		if (drop != 0.0F && Math.abs(drop) < 2.0F) {
			m.body.y += drop;
			m.head.y += drop;
			m.rightArm.y += drop;
			m.leftArm.y += drop;
			m.rightLeg.y += drop;
			m.leftLeg.y += drop;
		}
		// chin up
		m.head.xRot -= chinUp * w;
	}

	/** The ready stance's upper body: shoulders a touch back, empty arms hanging a little away from the body. */
	private static void readyArms(PlayerModel m, float w, float okR, float okL) {
		float r = w * okR, l = w * okL;
		m.rightArm.z += shouldersBack * r;
		m.leftArm.z += shouldersBack * l;
		m.rightArm.zRot += armsOut * r;
		m.leftArm.zRot -= armsOut * l;
		if (m.rightArm.hasChild("right_forearm")) {
			m.rightArm.getChild("right_forearm").xRot -= armsElbow * r;
		}
		if (m.leftArm.hasChild("left_forearm")) {
			m.leftArm.getChild("left_forearm").xRot -= armsElbow * l;
		}
	}

	/** Blends an arm (and its forearm) toward fitted angles a (right-arm values; the left mirrors them). */
	private static void setArm(PlayerModel m, boolean right, float[] a, float w) {
		if (w <= 0.001F) {
			return;
		}
		ModelPart arm = right ? m.rightArm : m.leftArm;
		String fn = right ? "right_forearm" : "left_forearm";
		if (!arm.hasChild(fn)) {
			return;
		}
		ModelPart fore = arm.getChild(fn);
		float k = right ? 1.0F : -1.0F;
		arm.xRot = Mth.lerp(w, arm.xRot, a[0]);
		arm.yRot = Mth.lerp(w, arm.yRot, a[1] * k);
		arm.zRot = Mth.lerp(w, arm.zRot, a[2] * k);
		fore.xRot = Mth.lerp(w, fore.xRot, a[3]);
		fore.yRot = Mth.lerp(w, fore.yRot, a[4] * k);
		fore.zRot = Mth.lerp(w, fore.zRot, a[5] * k);
	}

	/**
	 * Shoulder roll, then a neck stretch (keys in prog): first both shoulders circle up and back (the arm pivots move, so
	 * the mesh shoulders follow; a hand that holds something keeps its shoulder still), then the head tips to one side,
	 * holds, tips to the other and comes back.
	 */
	private static void roll(PlayerModel m, float w, float okR, float okL) {
		float f = prog;
		if (f < 0.42F) {
			float u = f / 0.42F;
			// one circle: forward while rising, back while settling
			float up = rollUp * Mth.sin(Mth.PI * u) * w;
			float back = -rollBack * Mth.sin(2.0F * Mth.PI * u) * w;
			m.rightArm.y -= up * okR;
			m.leftArm.y -= up * okL;
			m.rightArm.z += back * okR;
			m.leftArm.z += back * okL;
			m.head.xRot -= 0.08F * Mth.sin(Mth.PI * u) * w; // the chin lifts with the shoulders
			return;
		}
		float v;
		if (f < 0.55F) {
			v = smooth((f - 0.42F) / 0.13F);
		} else if (f < 0.66F) {
			v = 1.0F;
		} else if (f < 0.8F) {
			v = Mth.lerp(smooth((f - 0.66F) / 0.14F), 1.0F, -1.0F);
		} else if (f < 0.88F) {
			v = -1.0F;
		} else {
			v = -1.0F * (1.0F - smooth((f - 0.88F) / 0.12F));
		}
		v *= flip ? -1.0F : 1.0F;
		m.head.zRot += neckTilt * v * w;
		m.head.xRot += 0.06F * Math.abs(v) * w;
	}

	/**
	 * Look around: the head turns to one side, holds, sweeps to the other, then back to the front (keys in prog); with
	 * both hands empty the shoulders turn a share of it (the arms' pivots ride round with the torso).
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

	/** A well-mixed 64-bit hash of (id, n); a different seed from the female set's, so the two never move in step. */
	private static long mix(int id, long n) {
		long z = n * 0x9E3779B97F4A7C15L + id * 0xC2B2AE3D27D4EB4FL + 0x2545F4914F6CDD1DL;
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	/** 0..1 from a hash (re-mixed so derived seeds like h * 31 + 7 stay independent). */
	private static double unit(long h) {
		return (mix((int) h, h >>> 17) >>> 11) * 0x1.0p-53;
	}
}
