package com.mzcod.tacticalmovement.client.animation;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Shake (/shake, 18+): the local player squats wide and pops the hips to a beat.
 *
 * The held stance is the "shake" pose of FigurePoses (feet planted wide, knees out, torso leaned forward, hands on the
 * thighs), so it blends in and out and ends on movement like the other poses. This class layers the beat on top, once a
 * frame from the model's setupAnim (after FigurePoses.apply), and only the HIPS move: they pop up and back with the pelvis
 * tipping forward (the seat rises), then drop, and circle a little side to side. Everything else is held in place by IK:
 *
 * - the feet stay planted: each leg is re-solved (thigh pitch and splay, knee bend; the pose's yaw kept) so its foot
 *   stays where the pose put it, whatever the hips do (moving the whole root, as before, lifted the feet off the floor);
 * - the hands stay on the thighs: each arm is solved (shoulder and elbow, elbows out) onto a point on top of its thigh
 *   above the knee, so the hands ride the thighs instead of hanging free;
 * - the head takes back the pelvis tip, so the gaze stays level.
 *
 * The phase comes from the render state's (interpolated) age in ticks, so every draw of the player in a frame shows the
 * same beat. Everything is scaled by the pose's blend weight, so it fades in and out with the pose. Mirror images
 * (FigurePoses.weightOf) get the same beat, the sway mirrored. The tuning fields are public (live-tunable from the dev
 * client: "#set animation.ShakeAnim lift 1.5").
 *
 * Whether someone shakes is the pose itself (FigurePoses: pose name "shake"), not state kept here, so walking out of
 * it or switching to another pose can never leave the beat running on something else.
 */
public final class ShakeAnim {
	public static final String POSE = "shake";

	// ---- tuning ----
	/** Pops per tick: 0.12 is about 2.4 a second. */
	public static float cyclesPerTick = 0.12F;
	/** How far the hips rise at the top of the pop (model px). */
	public static float lift = 1.8F;
	/** How far the hips push back at the top of the pop (model px). */
	public static float push = 1.3F;
	/** The pelvis tip at the top of the pop (radians, forward): the seat rises and the torso pitches a little. */
	public static float tip = 0.2F;
	/** Side to side: the hips' shift (model px) and roll (radians), a quarter cycle off the pop so they circle. */
	public static float shift = 0.7F;
	public static float roll = 0.06F;
	/** Second harmonic of the pop (0 = a plain sine): a quick pop up, a softer drop. */
	public static float snap = 0.35F;
	/** How much of the pelvis tip the head takes back (1 = the gaze stays level). */
	public static float headHold = 0.8F;
	/** Where the hand rests on its thigh (thigh-local model px: along the thigh, and out of its top face). */
	public static float handAlong = 4.6F, handTop = -2.3F;
	/** The hand's contact point along the forearm (model px from the elbow). */
	public static float handReach = 5.6F;

	private static final Matrix4f ROOT0 = new Matrix4f(), ROOT1 = new Matrix4f(), INV = new Matrix4f(), M = new Matrix4f();
	private static final Vector3f V = new Vector3f(), FOOT = new Vector3f();
	private static final float[] IK0 = new float[3], IK1 = new float[3];

	private ShakeAnim() {
	}

	/** Puts a player (entity id) into the shake (the pose; the beat follows it). */
	public static void start(int id) {
		FigurePoses.start(id, POSE, false);
	}

	/** Lets the shake blend out. */
	public static void stop(int id) {
		FigurePoses.stop(id);
	}

	public static boolean isActive(int id) {
		return FigurePoses.isPosed(id, POSE);
	}

	/** The beat over the posed model (PlayerModelMixin, after FigurePoses.apply). */
	public static void apply(AvatarRenderState state, PlayerModel m) {
		float w = FigurePoses.weightOf(state, POSE);
		if (w <= 0.001F || !m.rightLeg.hasChild("right_shin") || !m.leftLeg.hasChild("left_shin")
			|| !m.rightArm.hasChild("right_forearm") || !m.leftArm.hasChild("left_forearm")) {
			return;
		}
		float side = FigurePoses.lastFlipped ? -1.0F : 1.0F;
		ModelPart root = m.root();
		ModelPart rShin = m.rightLeg.getChild("right_shin"), lShin = m.leftLeg.getChild("left_shin");

		// where the pose put the feet (model space), and the legs' solution for them under the unmoved hips
		matrix(root, ROOT0);
		ROOT0.invert(INV);
		Vector3f footR = foot(m.rightLeg, rShin, ROOT0, new Vector3f());
		Vector3f footL = foot(m.leftLeg, lShin, ROOT0, new Vector3f());
		float[] r0 = solveLeg(m.rightLeg, rShin, INV, footR, m.rightLeg.zRot, new float[3]);
		float[] l0 = solveLeg(m.leftLeg, lShin, INV, footL, m.leftLeg.zRot, new float[3]);

		// the beat: the hips (model (0, 12, 0) under the root) pop up and back with the pelvis tipping forward, and circle
		float ph = phase(state);
		float s = (Mth.sin(ph) + snap * Mth.sin(2.0F * ph)) / (1.0F + 0.7F * snap); // +: the top of the pop
		float c = Mth.cos(ph);
		ROOT0.transformPosition(0.0F, 12.0F, 0.0F, V);
		float hx = V.x + shift * c * side * w, hy = V.y - lift * s * w, hz = V.z + push * s * w;
		root.xRot += tip * s * w;
		root.zRot += roll * c * side * w;
		M.identity().rotateZYX(root.zRot, root.yRot, root.xRot).transformPosition(0.0F, 12.0F, 0.0F, V);
		root.x = hx - V.x;
		root.y = hy - V.y;
		root.z = hz - V.z;
		m.head.xRot -= tip * s * w * headHold;

		// the legs re-solved for the same feet under the moved hips (added as a change, so whatever the pose blend left
		// in the legs is kept)
		matrix(root, ROOT1);
		ROOT1.invert(INV);
		legTo(m.rightLeg, rShin, r0, solveLeg(m.rightLeg, rShin, INV, footR, r0[1], IK1));
		legTo(m.leftLeg, lShin, l0, solveLeg(m.leftLeg, lShin, INV, footL, l0[1], IK1));

		// the hands onto the thighs (the arms hang from the root, so all of this is in the root's frame)
		boolean slim = m.rightArm.getInitialPose().y() > 2.25F;
		armTo(m.rightArm, m.rightArm.getChild("right_forearm"), m.rightLeg, slim ? -0.5F : -1.0F, -1.0F, w);
		armTo(m.leftArm, m.leftArm.getChild("left_forearm"), m.leftLeg, slim ? 0.5F : 1.0F, 1.0F, w);
	}

	/** The beat's phase (radians) on this render state: the hips at the top of the pop at pi/2 (also the bounce's). */
	public static float phase(AvatarRenderState state) {
		return state.ageInTicks * cyclesPerTick * Mth.TWO_PI;
	}

	private static void matrix(ModelPart root, Matrix4f out) {
		out.identity().translate(root.x, root.y, root.z).rotateZYX(root.zRot, root.yRot, root.xRot);
	}

	/** The bottom of the shin (model space) under this root. */
	private static Vector3f foot(ModelPart leg, ModelPart shin, Matrix4f root, Vector3f out) {
		M.set(root).translate(leg.x, leg.y, leg.z).rotateZYX(leg.zRot, leg.yRot, leg.xRot)
			.translate(shin.x, shin.y, shin.z).rotateZYX(shin.zRot, shin.yRot, shin.xRot);
		return M.transformPosition(0.0F, 6.0F, 0.0F, out);
	}

	/**
	 * The leg angles {thigh xRot, thigh zRot, knee xRot} that reach the foot (model space) from the hip, the thigh's yaw
	 * kept. The thigh and shin bend in the plane the yaw and roll turn the leg's y-z plane to; the roll that puts the foot
	 * in that plane is the one nearest zNear.
	 */
	private static float[] solveLeg(ModelPart leg, ModelPart shin, Matrix4f inv, Vector3f foot, float zNear, float[] out) {
		inv.transformPosition(foot, V).sub(leg.x, leg.y, leg.z);
		float yaw = leg.yRot;
		// the plane's normal (Rz Ry x-axis) must be square to V: cos(yaw) (vx cos z + vy sin z) = vz sin(yaw)
		float a = Mth.sqrt(V.x * V.x + V.y * V.y);
		float phi = (float) Math.atan2(V.y, V.x);
		float k = a < 1.0E-4F ? 0.0F : Mth.clamp(V.z * (float) Math.tan(yaw) / a, -1.0F, 1.0F);
		float d = (float) Math.acos(k);
		float z1 = Mth.wrapDegrees((phi + d) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
		float z2 = Mth.wrapDegrees((phi - d) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
		float z = Math.abs(Mth.wrapDegrees((z1 - zNear) * Mth.RAD_TO_DEG)) <= Math.abs(Mth.wrapDegrees((z2 - zNear) * Mth.RAD_TO_DEG)) ? z1 : z2;
		// into the leg's plane (undo the roll, then the yaw): the thigh and shin there are a two-bone chain in y-z
		V.rotateZ(-z).rotateY(-yaw);
		float l1 = shin.y, l2 = 6.0F;
		float dist = Mth.sqrt(V.y * V.y + V.z * V.z);
		float cosKnee = Mth.clamp((dist * dist - l1 * l1 - l2 * l2) / (2.0F * l1 * l2), -1.0F, 1.0F);
		float knee = (float) Math.acos(cosKnee);
		float thigh = (float) Math.atan2(V.z, V.y) - (float) Math.atan2(l2 * Mth.sin(knee), l1 + l2 * Mth.cos(knee));
		out[0] = thigh;
		out[1] = z;
		out[2] = knee;
		return out;
	}

	private static void legTo(ModelPart leg, ModelPart shin, float[] from, float[] to) {
		leg.xRot += to[0] - from[0];
		leg.zRot += Mth.wrapDegrees((to[1] - from[1]) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
		shin.xRot += to[2] - from[2];
	}

	/**
	 * Puts the arm's hand (forearm-local (cx, handReach, 0)) on top of its thigh, elbow out to the side (out = -1 for the
	 * right arm, +1 for the left), blended in by w over whatever the pose left in the arm. Root frame throughout.
	 */
	private static void armTo(ModelPart arm, ModelPart fore, ModelPart leg, float cx, float out, float w) {
		Vector3f target = M.identity().translate(leg.x, leg.y, leg.z).rotateZYX(leg.zRot, leg.yRot, leg.xRot)
			.transformPosition(0.0F, handAlong, handTop, new Vector3f());
		Vector3f v = target.sub(arm.x, arm.y, arm.z);
		float dist = v.length();
		float upper = fore.y;
		// the elbow bend e (forearm xRot -e) for which the hand is dist from the shoulder (bisection: it shortens with e)
		float lo = 0.0F, hi = 0.95F * Mth.PI;
		if (handDist(cx, upper, lo) > dist) {
			for (int i = 0; i < 24; i++) {
				float mid = 0.5F * (lo + hi);
				if (handDist(cx, upper, mid) > dist) {
					lo = mid;
				} else {
					hi = mid;
				}
			}
		} else {
			hi = 0.0F;
		}
		float e = 0.5F * (lo + hi);
		// local frame: a1 along the hand, a2 the hinge (x) square to it, a3 = a1 x a2; world frame the same about v,
		// with the elbow (which sits on the +/- a3 side of the line to the hand) turned toward the elbow direction
		Vector3f a1 = new Vector3f(cx, upper + handReach * Mth.cos(e), -handReach * Mth.sin(e)).normalize();
		Vector3f a2 = new Vector3f(1.0F, 0.0F, 0.0F).fma(-a1.x, a1).normalize();
		Vector3f a3 = a1.cross(a2, new Vector3f());
		Vector3f elbow = new Vector3f(0.0F, upper, 0.0F);
		float sign = elbow.dot(a3) > 0.0F ? 1.0F : -1.0F;
		Vector3f b1 = new Vector3f(v).normalize();
		Vector3f dir = new Vector3f(out, -0.2F, 0.8F);
		Vector3f b3 = dir.fma(-dir.dot(b1), b1).normalize().mul(sign);
		Vector3f b2 = b3.cross(b1, new Vector3f());
		// R = B A^T, then its Z-Y-X angles (R = Rz Ry Rx)
		org.joml.Matrix3f A = new org.joml.Matrix3f(a1, a2, a3), B = new org.joml.Matrix3f(b1, b2, b3);
		org.joml.Matrix3f R = B.mul(A.transpose());
		float ry = (float) -Math.asin(Mth.clamp(R.m02, -1.0F, 1.0F));
		float rx = (float) Math.atan2(R.m12, R.m22);
		float rz = (float) Math.atan2(R.m01, R.m00);
		arm.xRot = Mth.lerp(w, arm.xRot, rx);
		arm.yRot = Mth.lerp(w, arm.yRot, ry);
		arm.zRot = Mth.lerp(w, arm.zRot, rz);
		fore.xRot = Mth.lerp(w, fore.xRot, -e);
		fore.yRot = Mth.lerp(w, fore.yRot, 0.0F);
		fore.zRot = Mth.lerp(w, fore.zRot, 0.0F);
	}

	private static float handDist(float cx, float upper, float e) {
		float y = upper + handReach * Mth.cos(e), z = handReach * Mth.sin(e);
		return Mth.sqrt(cx * cx + y * y + z * z);
	}

	/** /shake [on|off]: the shake on the local player (others see nothing: local, like the debug poses). */
	public static LiteralArgumentBuilder<FabricClientCommandSource> command() {
		return ClientCommands.literal("shake")
			.requires(source -> source.getPlayer() != null)
			.executes(ctx -> toggle(ctx.getSource(), !isActive(ctx.getSource().getPlayer().getId())))
			.then(ClientCommands.literal("on").executes(ctx -> toggle(ctx.getSource(), true)))
			.then(ClientCommands.literal("off").executes(ctx -> toggle(ctx.getSource(), false)));
	}

	private static int toggle(FabricClientCommandSource src, boolean on) {
		var player = src.getPlayer();
		if (player == null) {
			return 0;
		}
		int id = player.getId();
		if (on == isActive(id)) {
			src.sendFeedback(Component.literal(on ? "shake: already on" : "shake: not on"));
			return 1;
		}
		if (on) {
			start(id);
			// third person back, so the beat can actually be watched
			Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_BACK);
			src.sendFeedback(Component.literal("shake: on (move, jump or /shake again ends it)"));
		} else {
			stop(id);
			src.sendFeedback(Component.literal("shake: off"));
		}
		return 1;
	}
}
