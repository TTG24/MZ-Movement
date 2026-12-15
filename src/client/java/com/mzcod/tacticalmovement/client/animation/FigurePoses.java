package com.mzcod.tacticalmovement.client.animation;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mzcod.tacticalmovement.movement.MovementStance;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Held debug poses on the ground (/tacticaledbg pose &lt;name&gt; [left|right] | off): sitting, a leaning back sit, lying on the
 * back or the stomach, kneeling on both knees or on one, and relaxed model-shoot poses: standing with a hand on the hip
 * (pinup), lying on one side propped on an elbow (recline), on the back propped on both elbows (lounge), kneeling up with the
 * hands behind the head (kneelarch), standing and looking back over the shoulder (overshoulder).
 *
 * Why it works the way it does: a pose is a whole-body tilt about the hips plus fixed part angles, applied last over every
 * other animation (it owns the model while active). The tilt is put on the model's ROOT part, so everything that draws from
 * the model (the mesh body through PlayerRig, cloth, held items, capes) follows it, and the body is then lowered until its
 * lowest point (limbs as rounded capsules, the torso as a rounded box) touches the floor: the contact points sit on the
 * ground for any skin and pose without per-pose height tuning. The hitbox does not change.
 *
 * Data-driven per entity id (start / stop), so a server could drive it for other players later; the command poses the
 * local player only. It blends in and out from whatever the player was doing, and ends by itself when that player moves,
 * jumps or changes stance (the render state shows it), so it never sticks.
 *
 * Model space: y down, -z forward. Part angles below are the model's own (xRot negative = forward / raise; a right arm or
 * leg goes out on +zRot; a shin's +xRot bends the knee; a forearm's -xRot bends the elbow). Poses are written for the
 * right side; the mirrored variant swaps the sides.
 *
 * Male figure players (FigureKind MALE) take the same names from MALE_POSES: male variants of each pose (wider knees,
 * forearms on the knees, hands behind the head, ...). The table is picked per frame from the player's body, so a pose
 * started before a body change follows it; everyone else (female figure, plain body) keeps POSES.
 */
public final class FigurePoses {
	// ---- tuning ----
	/** Blend rates per second, in (to the pose) and out (back to the normal animation). */
	public static float rateIn = 3.5F;
	public static float rateOut = 5.0F;
	/** Moving this far (blocks) from where the pose started, or this far up or down, ends it. */
	public static float moveEnd = 0.2F;
	public static float jumpEnd = 0.25F;
	/** How far the head follows the look (radians either side). */
	public static float headYaw = 1.0F;
	public static float headPitch = 0.45F;
	/** The ground in model pixels (feet of a standing model) and how far contacts may sink into it (soft, no gap). */
	public static float ground = 24.0F;
	public static float sink = 0.25F;
	/** How far above its rounded sole an upright foot's contact may stay (keeps the bent-shin poses on the capsule). */
	public static float soleMargin = 0.4F;

	/** Part order in a pose's angle table. */
	private static final int HEAD = 0, RARM = 1, RFORE = 2, LARM = 3, LFORE = 4, RLEG = 5, RSHIN = 6, LLEG = 7, LSHIN = 8;

	/**
	 * One pose: whole-body tilt about the hips (radians, + = lean back), a whole-body roll about the hips (radians, + = the
	 * body's left side goes down: lying on the left side; mirrored for the left variant), the head moved toward the face by
	 * headZ px (lying on the back: the head's back lines up with the torso's), how much the head follows the look, and the
	 * part angles.
	 */
	public record Shape(float tilt, float roll, float headZ, float look, float[][] parts) {
		/** A pose without roll. */
		public Shape(float tilt, float headZ, float look, float[][] parts) {
			this(tilt, 0.0F, headZ, look, parts);
		}
	}

	/** Poses that have a left and a right variant (/tacticaledbg pose &lt;name&gt; left|right). */
	private static final java.util.Set<String> SIDED = java.util.Set.of("kneel1", "pinup", "recline", "lounge", "overshoulder");

	public static final Map<String, Shape> POSES = new LinkedHashMap<>();
	/** The male figure's variants of the same names (fitted offline with the same floor and contact rules as POSES). */
	public static final Map<String, Shape> MALE_POSES = new LinkedHashMap<>();

	static {
		// Sitting, knees up, feet in front, hands resting on the shins
		POSES.put("sit", new Shape(0.15F, 0.0F, 1.0F, new float[][] {
			{ 0.25F, 0, 0 }, { -0.7F, 0, -0.25F }, { -0.35F, 0, 0 }, { -0.7F, 0, 0.25F }, { -0.35F, 0, 0 },
			{ -2.03F, 0.06F, 0 }, { 1.22F, 0, 0 }, { -2.03F, -0.06F, 0 }, { 1.22F, 0, 0 } }));
		// Sitting relaxed, legs out in front and apart, knees a little bent, hands on the thighs
		POSES.put("sitopen", new Shape(0.25F, 0.0F, 1.0F, new float[][] {
			{ 0.15F, 0, 0 }, { -0.72F, 0, -0.1F }, { -0.15F, 0, 0 }, { -0.72F, 0, 0.1F }, { -0.15F, 0, 0 },
			{ -1.55F, 0.4F, 0 }, { 0.45F, 0, 0 }, { -1.55F, -0.4F, 0 }, { 0.45F, 0, 0 } }));
		// Leaning back sit: on both hands behind (arms straight), one knee raised, the other leg out, head tilted a little
		POSES.put("sitlean", new Shape(0.7F, 0.0F, 0.8F, new float[][] {
			{ 0.55F, 0, 0.12F }, { 1.35F, 0, 0.15F }, { 0, 0, 0 }, { 1.35F, 0, -0.15F }, { 0, 0, 0 },
			{ -1.57F, 0.15F, 0 }, { 1.4F, 0, 0 }, { -0.95F, -0.3F, 0 }, { 0.12F, 0, 0 } }));
		// On the back, arms relaxed at the sides, one knee drawn up
		POSES.put("back", new Shape(Mth.HALF_PI, -2.0F, 0.8F, new float[][] {
			{ 0.1F, 0, 0 }, { 0, 0, 0.2F }, { -0.15F, 0, 0 }, { 0, 0, -0.2F }, { -0.15F, 0, 0 },
			{ -0.6F, 0, 0.06F }, { 0.95F, 0, 0 }, { 0, 0, -0.08F }, { 0.05F, 0, 0 } }));
		// On the stomach, chest a little up, chin on the hands (forearms in a V on the floor), one foot up
		POSES.put("stomach", new Shape(-Mth.HALF_PI + 0.2F, 0.0F, 0.6F, new float[][] {
			{ -1.2F, 0, 0 }, { -2.4F, 0, 0 }, { -2.85F, 0, 2.1F }, { -2.4F, 0, 0 }, { -2.85F, 0, -2.1F },
			{ 0.2F, 0, 0.06F }, { 0.7F, 0, 0 }, { 0.2F, 0, -0.06F }, { 0.2F, 0, 0 } }));
		// Kneeling on both knees, sitting back on the heels, hands on the thighs
		POSES.put("kneel", new Shape(0.0F, 0.0F, 1.0F, new float[][] {
			{ 0.1F, 0, 0 }, { -0.25F, 0, -0.12F }, { -0.35F, 0, 0 }, { -0.25F, 0, 0.12F }, { -0.35F, 0, 0 },
			{ -1.0F, 0, 0.04F }, { 2.57F, 0, 0 }, { -1.0F, 0, -0.04F }, { 2.57F, 0, 0 } }));
		// On one knee (the right one down; mirrored for the left), the other foot planted, a forearm on the raised knee
		POSES.put("kneel1", new Shape(-0.08F, 0.0F, 1.0F, new float[][] {
			{ 0.1F, 0, 0 }, { -0.05F, 0, 0.08F }, { -0.2F, 0, 0 }, { -0.3F, 0, 0.2F }, { -0.7F, 0, 0 },
			{ 0.18F, 0, 0.03F }, { 1.25F, 0, 0 }, { -1.5F, 0, -0.05F }, { 1.5F, 0, 0 } }));

		// Standing, the weight on the left leg (the right knee forward and in, on the toes), the right hand on the hip, the
		// left hand behind the head, the head tilted a little
		POSES.put("pinup", new Shape(0.0F, -0.06F, 0.0F, 0.7F, new float[][] {
			{ 0.08F, -0.25F, -0.12F }, { 0.83F, -1.09F, -0.14F }, { -1.21F, 0, 0 }, { 2.6F, -0.98F, 0.85F }, { -0.92F, 0.04F, 0.03F },
			{ -0.45F, -0.47F, 0.05F }, { 0.66F, 0, 0 }, { 0, 0, 0.1F }, { 0, 0, 0.02F } }));
		// Lying on the left side, propped on the left elbow (forearm forward on the floor), the right hand on the hip, the
		// right knee drawn forward to the floor, the left leg long
		POSES.put("recline", new Shape(0.0F, 1.0F, 0.0F, 0.6F, new float[][] {
			{ 0.05F, -0.1F, -0.7F }, { 0.39F, -0.74F, -0.02F }, { -0.8F, 0, 0 }, { -0.83F, -0.09F, -0.6F }, { -0.81F, 0, 0 },
			{ -0.78F, -0.28F, 0.3F }, { 1.33F, 0, 0 }, { -0.05F, 0.03F, 0.57F }, { 0, 0, 0 } }));
		// On the back, propped on both elbows (forearms on the floor), the right knee up, the left leg long, head tilted
		POSES.put("lounge", new Shape(1.2F, 0.0F, 0.6F, new float[][] {
			{ 0.62F, 0, 0.18F }, { 1.4F, 0.05F, 0.03F }, { -1.79F, 0, 0 }, { 1.4F, -0.05F, -0.03F }, { -1.79F, 0, 0 },
			{ -1.28F, 0.06F, 0.08F }, { 1.86F, 0, 0 }, { -0.4F, 0.12F, 0.11F }, { 0.09F, 0, 0 } }));
		// Kneeling up (thighs upright, knees apart), the hands behind the head, leaning back a little, head tilted
		POSES.put("kneelarch", new Shape(0.12F, -0.8F, 0.6F, new float[][] {
			{ -0.12F, 0.25F, 0.15F }, { 2.58F, 0.98F, -0.83F }, { -0.9F, -0.03F, -0.03F }, { 2.58F, -0.98F, 0.83F }, { -0.9F, 0.03F, 0.03F },
			{ -0.01F, 0.02F, 0.11F }, { 1.62F, 0, 0 }, { -0.01F, -0.02F, -0.11F }, { 1.62F, 0, 0 } }));
		// Standing on the right leg, looking back over the right shoulder, the right hand on the hip, the left knee in with
		// the heel up
		POSES.put("overshoulder", new Shape(0.0F, 0.06F, 0.0F, 0.3F, new float[][] {
			{ 0.1F, 1.15F, -0.12F }, { 0.89F, -0.87F, -0.19F }, { -1.19F, -0.01F, 0 }, { 0.19F, 0.42F, -0.13F }, { -0.36F, 0, -0.01F },
			{ 0, 0, -0.1F }, { 0, 0, -0.02F }, { -0.23F, 0.45F, 0.08F }, { 0.69F, 0, 0 } }));

		// ---- male variants ----
		// Sitting, knees up and apart, leaning in a little with the forearms resting on the knees, hands hanging past them
		MALE_POSES.put("sit", new Shape(-0.2F, 0.0F, 1.0F, new float[][] {
			{ -0.15F, 0, 0 }, { -0.95F, 0, -0.14F }, { -0.5F, 0, 0 }, { -0.95F, 0, 0.14F }, { -0.5F, 0, 0 },
			{ -2.47F, 0.45F, 0 }, { 1.44F, 0, 0 }, { -2.47F, -0.45F, 0 }, { 1.44F, 0, 0 } }));
		// Relaxed wide sit: leaning back on the right hand, the right leg out, the left knee up with the forearm over it
		MALE_POSES.put("sitopen", new Shape(0.35F, 0.0F, 1.0F, new float[][] {
			{ 0.2F, 0.25F, 0 }, { 0.7F, 0, 0.25F }, { -0.1F, 0, 0 }, { -0.7F, 0, 0 }, { -0.9F, 0, 0 },
			{ -1.45F, 0.5F, 0 }, { 0.35F, 0, 0 }, { -2.2F, -0.45F, 0 }, { 1.75F, 0, 0 } }));
		// Leaning back on both hands (set wide), the right knee up, the left leg out and turned out, head level
		MALE_POSES.put("sitlean", new Shape(0.55F, 0.0F, 0.9F, new float[][] {
			{ 0.3F, 0, 0 }, { 1.0F, 0, 0.3F }, { 0, 0, 0 }, { 1.0F, 0, -0.3F }, { 0, 0, 0 },
			{ -1.85F, 0.3F, 0 }, { 1.55F, 0, 0 }, { -1.2F, -0.35F, 0 }, { 0.18F, 0, 0 } }));
		// On the back, hands laced behind the head (elbows out on the floor, the head resting on the hands), one knee up
		// (overhead a right arm opens on -zRot)
		MALE_POSES.put("back", new Shape(Mth.HALF_PI, -4.5F, 0.6F, new float[][] {
			{ 0.3F, 0, 0 }, { -3.0F, 0, -0.7F }, { 0, 0, -1.9F }, { -3.0F, 0, 0.7F }, { 0, 0, 1.9F },
			{ -0.65F, 0.12F, 0.06F }, { 1.0F, 0, 0 }, { 0, 0, -0.12F }, { 0.05F, 0, 0 } }));
		// On the stomach, elbows wide on the floor, the forearms folded in under the chin, legs straight
		MALE_POSES.put("stomach", new Shape(-Mth.HALF_PI + 0.2F, 0.0F, 0.6F, new float[][] {
			{ -1.2F, 0, 0 }, { -1.38F, 0.7F, 1.18F }, { -1.66F, 0, 0.15F }, { -1.4F, -0.71F, -1.11F }, { -1.78F, 0.07F, -0.2F },
			{ 0.2F, 0, 0.1F }, { 0.12F, 0, 0 }, { 0.2F, 0, -0.1F }, { 0.12F, 0, 0 } }));
		// Kneeling on both knees (set apart), sitting back on the heels, back straight, fists on the thighs, elbows out
		MALE_POSES.put("kneel", new Shape(0.0F, 0.0F, 1.0F, new float[][] {
			{ 0.05F, 0, 0 }, { 0.05F, -0.08F, 0.24F }, { -0.82F, -0.44F, -0.5F }, { 0.05F, 0.08F, -0.24F }, { -0.82F, 0.44F, 0.5F },
			{ -1.0F, 0.28F, 0.14F }, { 2.57F, 0, 0 }, { -1.0F, -0.28F, -0.14F }, { 2.57F, 0, 0 } }));
		// Taking a knee (the right one down; mirrored for the left): leaning in, the left forearm over the raised knee,
		// the right arm hanging, head up
		MALE_POSES.put("kneel1", new Shape(-0.32F, 0.0F, 1.0F, new float[][] {
			{ -0.2F, 0, 0 }, { -0.25F, 0, 0.1F }, { -0.3F, 0, 0 }, { -0.79F, -0.33F, 0.44F }, { -0.37F, -0.36F, 0.81F },
			{ 0.1F, 0, 0.06F }, { 1.35F, 0, 0 }, { -1.85F, -0.15F, -0.06F }, { 1.72F, 0, 0 } }));
		// Confident stance: feet apart, the weight on the left leg, thumbs in the belt with the elbows out, chin up
		MALE_POSES.put("pinup", new Shape(0.0F, -0.03F, 0.0F, 0.9F, new float[][] {
			{ -0.1F, -0.15F, 0 }, { 0.08F, -0.8F, 0.17F }, { -0.91F, -0.1F, -0.08F }, { 0.08F, 0.8F, -0.17F }, { -0.91F, 0.1F, 0.08F },
			{ -0.15F, 0.03F, 0.18F }, { 0, 0, -0.03F }, { 0, 0, -0.08F }, { 0, 0, 0.03F } }));
		// Lying on the left side, propped on the left elbow, the right knee up with the right arm resting along the body
		// to it, the left leg long
		MALE_POSES.put("recline", new Shape(0.0F, 1.0F, 0.0F, 0.6F, new float[][] {
			{ 0, 0, -0.65F }, { -0.38F, -0.82F, 0.75F }, { -0.21F, -0.04F, -0.2F }, { -0.8F, -0.1F, -0.48F }, { -0.81F, 0, 0 },
			{ -1.73F, 1.04F, -0.66F }, { 1.53F, 0.02F, 0 }, { 0, 0, 0.57F }, { 0, 0, 0 } }));
		// On the back, propped on both elbows, the right knee up and out, the left leg long, head level
		MALE_POSES.put("lounge", new Shape(1.2F, 0.0F, 0.8F, new float[][] {
			{ 0.95F, 0, 0 }, { 1.21F, 0, 0.08F }, { -1.57F, 0, 0 }, { 1.21F, 0, -0.08F }, { -1.57F, 0, 0 },
			{ -1.26F, 0.29F, 0.26F }, { 1.82F, 0, 0 }, { -0.38F, -0.25F, -0.09F }, { 0.04F, 0, 0.03F } }));
		// Kneeling up, knees wide, the hands behind the head with the elbows wide, chest out
		MALE_POSES.put("kneelarch", new Shape(0.08F, -0.8F, 0.8F, new float[][] {
			{ -0.05F, 0, 0 }, { 2.7F, 0.94F, -0.97F }, { -1.25F, -0.07F, -0.02F }, { 2.7F, -0.94F, 0.97F }, { -1.25F, 0.07F, 0.02F },
			{ -0.01F, 0.04F, 0.26F }, { 1.6F, 0, 0 }, { -0.01F, -0.04F, -0.26F }, { 1.6F, 0, 0 } }));
		// Feet apart, the left hand in the pocket, the right arm hanging loose, looking back over the right shoulder
		MALE_POSES.put("overshoulder", new Shape(0.0F, 0.03F, 0.0F, 0.3F, new float[][] {
			{ 0.05F, 1.1F, 0 }, { 0.12F, 0.12F, 0.16F }, { -0.11F, 0, -0.04F }, { 0.15F, 0.54F, -0.04F }, { -0.53F, 0.06F, 0.11F },
			{ 0, 0, 0.05F }, { 0, 0, -0.01F }, { -0.1F, 0.04F, -0.14F }, { 0.03F, 0, -0.01F } }));
	}

	/** A player's pose: which (by name: the body picks the table), mirrored, its blend weight, where it started, whether it is ending. */
	private static final class Entry {
		final String name;
		final boolean mirror;
		float w;
		long last;
		boolean anchored, ending;
		double x, y, z;

		Entry(String name, boolean mirror) {
			this.name = name;
			this.mirror = mirror;
		}
	}

	private static final Map<Integer, Entry> ACTIVE = new HashMap<>();

	private FigurePoses() {
	}

	/** Puts a player (entity id) into a pose; mirror = the left-side variant. False if there is no such pose. */
	public static boolean start(int id, String name, boolean mirror) {
		if (!POSES.containsKey(name)) {
			return false;
		}
		Entry old = ACTIVE.get(id);
		Entry e = new Entry(name, mirror);
		if (old != null) {
			e.w = 0.0F; // a new pose blends in from the current one's look (the model is posed from scratch each frame)
		}
		ACTIVE.put(id, e);
		return true;
	}

	/** Lets a player's pose blend out. */
	public static boolean stop(int id) {
		Entry e = ACTIVE.get(id);
		if (e == null) {
			return false;
		}
		e.ending = true;
		return true;
	}

	public static boolean isActive(int id) {
		return ACTIVE.containsKey(id);
	}

	// scratch (render thread only)
	private static final Matrix4f ROOT = new Matrix4f(), PART = new Matrix4f(), CHILD = new Matrix4f();
	private static final Vector3f V = new Vector3f();

	/** Applies the player's pose, last of all the model's animations (PlayerModel.setupAnim TAIL). */
	public static void apply(AvatarRenderState state, PlayerModel m) {
		if (ACTIVE.isEmpty()) {
			return;
		}
		Entry e = ACTIVE.get(state.id);
		if (e == null || !m.rightLeg.hasChild("right_shin") || !m.leftLeg.hasChild("left_shin")
			|| !m.rightArm.hasChild("right_forearm") || !m.leftArm.hasChild("left_forearm")) {
			return;
		}
		long now = System.nanoTime();
		float dt = e.last == 0L ? 0.0F : (float) Math.min(0.1, Math.max(0.0, (now - e.last) / 1.0E9));
		// several draws of one player in a frame (world, layers, inventory) share a step: only step on a real frame gap
		if (e.last == 0L || dt > 0.002F) {
			e.last = now;
			if (!e.anchored) {
				e.anchored = true;
				e.x = state.x;
				e.y = state.y;
				e.z = state.z;
			}
			if (!e.ending && ends(state, e)) {
				e.ending = true;
			}
			float target = e.ending ? 0.0F : 1.0F;
			e.w += (target - e.w) * Math.min(1.0F, dt * (e.ending ? rateOut : rateIn));
			if (e.ending && e.w < 0.01F) {
				ACTIVE.remove(state.id);
				return;
			}
		}
		float w = e.w * e.w * (3.0F - 2.0F * e.w);
		pose(state, m, e, w);
	}

	/** True when the player has moved, jumped or taken another stance since the pose started. */
	private static boolean ends(AvatarRenderState state, Entry e) {
		double dx = state.x - e.x, dz = state.z - e.z;
		if (dx * dx + dz * dz > moveEnd * moveEnd || Math.abs(state.y - e.y) > jumpEnd) {
			return true;
		}
		if (state.isPassenger || state.isFallFlying || state.isVisuallySwimming || state.isAutoSpinAttack || state.deathTime > 0.0F
			|| (state.pose != null && state.pose != Pose.STANDING && state.pose != Pose.CROUCHING)) {
			return true;
		}
		return state instanceof TacticalRenderStateAccess t && t.tacticalMovement$getStance() != MovementStance.STANDING;
	}

	private static void pose(AvatarRenderState state, PlayerModel m, Entry e, float w) {
		Shape s = shapeFor(state, e.name);
		float[][] p = s.parts;
		boolean mir = e.mirror;
		ModelPart foreR = m.rightArm.getChild("right_forearm"), foreL = m.leftArm.getChild("left_forearm");
		ModelPart shinR = m.rightLeg.getChild("right_shin"), shinL = m.leftLeg.getChild("left_shin");

		// head: the pose's angle plus the look, within limits
		float look = s.look;
		float yaw = Mth.clamp(state.yRot * Mth.DEG_TO_RAD, -headYaw, headYaw) * look;
		float pitch = Mth.clamp(state.xRot * Mth.DEG_TO_RAD, -headPitch, headPitch) * look;
		float[] h = p[HEAD];
		set(m.head, w, h[0] + pitch, (mir ? -h[1] : h[1]) + yaw, mir ? -h[2] : h[2]);
		m.head.z += s.headZ * w;
		set(m.body, w, 0.0F, 0.0F, 0.0F);
		// limbs (the mirrored pose: each side takes the other's angles, turned the other way)
		limb(m.rightArm, foreR, p[mir ? LARM : RARM], p[mir ? LFORE : RFORE], mir, w);
		limb(m.leftArm, foreL, p[mir ? RARM : LARM], p[mir ? RFORE : LFORE], mir, w);
		limb(m.rightLeg, shinR, p[mir ? LLEG : RLEG], p[mir ? LSHIN : RSHIN], mir, w);
		limb(m.leftLeg, shinL, p[mir ? RLEG : LLEG], p[mir ? RSHIN : LSHIN], mir, w);

		// whole body: tilt and roll about the hips (model (0, 12, 0)) on the root, then down onto the floor
		ModelPart root = m.root();
		root.resetPose();
		float t = s.tilt * w, r = (mir ? -s.roll : s.roll) * w;
		root.xRot = -t;
		root.zRot = r;
		root.x = 12.0F * Mth.cos(t) * Mth.sin(r);
		root.y = 12.0F - 12.0F * Mth.cos(t) * Mth.cos(r);
		root.z = 12.0F * Mth.sin(t);
		float low = lowest(m, root, foreR, foreL, shinR, shinL);
		root.y += ground + sink - low;
	}

	/** The pose for this player's body: the male variant for male figure players (when there is one), else the base pose. */
	private static Shape shapeFor(AvatarRenderState state, String name) {
		if (com.mzcod.tacticalmovement.client.cosmetics.physics.FigureKind.of(state).male()) {
			Shape male = MALE_POSES.get(name);
			if (male != null) {
				return male;
			}
		}
		return POSES.get(name);
	}

	/** Blends a limb and its lower part from the current animation to the pose's angles (mirrored: y and z turned). */
	private static void limb(ModelPart upper, ModelPart lower, float[] a, float[] b, boolean mir, float w) {
		float k = mir ? -1.0F : 1.0F;
		set(upper, w, a[0], a[1] * k, a[2] * k);
		set(lower, w, b[0], b[1] * k, b[2] * k);
	}

	/** Blends a part's angles toward (x, y, z) by w and its pivot back to where the model put it at rest. */
	private static void set(ModelPart part, float w, float x, float y, float z) {
		float px = part.x, py = part.y, pz = part.z, rx = part.xRot, ry = part.yRot, rz = part.zRot;
		part.resetPose();
		part.x = Mth.lerp(w, px, part.x);
		part.y = Mth.lerp(w, py, part.y);
		part.z = Mth.lerp(w, pz, part.z);
		part.xRot = Mth.lerp(w, rx, x);
		part.yRot = Mth.lerp(w, ry, y);
		part.zRot = Mth.lerp(w, rz, z);
	}

	/**
	 * The lowest point (largest model y) of the posed body: limbs as capsules (centre line + radius), the torso as a box
	 * with rounded edges. The head is left out (it rests where the pose puts it).
	 */
	private static float lowest(PlayerModel m, ModelPart root, ModelPart foreR, ModelPart foreL, ModelPart shinR, ModelPart shinL) {
		ROOT.identity().translate(root.x, root.y, root.z).rotateZYX(root.zRot, root.yRot, root.xRot);
		// torso box x -4..4, y 0..12, z -2..2, edges rounded
		local(m.body, ROOT, PART);
		float low = -1.0E9F;
		for (int i = 0; i < 8; i++) {
			low = Math.max(low, y(PART, (i & 1) == 0 ? -3.0F : 3.0F, (i & 2) == 0 ? 0.0F : 12.0F, (i & 4) == 0 ? -1.4F : 1.4F));
		}
		low = Math.max(low, chain(m.rightArm, foreR, -0.75F, -1.0F, 4.0F, 1.75F));
		low = Math.max(low, chain(m.leftArm, foreL, 0.75F, -1.0F, 4.0F, 1.75F));
		low = Math.max(low, Math.min(chain(m.rightLeg, shinR, 0.0F, 1.0F, 6.0F, 2.0F), leg(m.rightLeg, shinR)));
		low = Math.max(low, Math.min(chain(m.leftLeg, shinL, 0.0F, 1.0F, 6.0F, 2.0F), leg(m.leftLeg, shinL)));
		return low;
	}

	/**
	 * A leg whose foot is no lower than its sole: the thigh and knee as in chain, the foot end as the shin's bottom face
	 * (rounded by 0.5) plus soleMargin. A straight, upright shin stands on its sole, not on the capsule's end 1.7 px below
	 * it; bent shins keep the capsule (the margin is larger than the two differ by in the sitting and kneeling poses).
	 */
	private static float leg(ModelPart upper, ModelPart lower) {
		local(upper, ROOT, PART);
		float a = Math.max(y(PART, 0.0F, 1.0F, 0.0F), y(PART, 0.0F, 6.0F, 0.0F));
		local(lower, PART, CHILD);
		float sole = -1.0E9F;
		for (int i = 0; i < 4; i++) {
			sole = Math.max(sole, y(CHILD, (i & 1) == 0 ? -1.5F : 1.5F, 5.5F, (i & 2) == 0 ? -1.5F : 1.5F));
		}
		return Math.max(Math.max(a, y(CHILD, 0.0F, 0.0F, 0.0F)) + 2.0F, sole + 0.5F + soleMargin);
	}

	/** Lowest point of a two-segment limb (upper from top to upperEnd, lower 6 px from its pivot) as capsules of radius r. */
	private static float chain(ModelPart upper, ModelPart lower, float cx, float top, float upperEnd, float r) {
		local(upper, ROOT, PART);
		float a = Math.max(y(PART, cx, top, 0.0F), y(PART, cx, upperEnd, 0.0F));
		local(lower, PART, CHILD);
		float b = Math.max(y(CHILD, cx, 0.0F, 0.0F), y(CHILD, cx, 5.7F, 0.0F));
		return Math.max(a, b) + r;
	}

	private static void local(ModelPart part, Matrix4f parent, Matrix4f out) {
		out.set(parent).translate(part.x, part.y, part.z).rotateZYX(part.zRot, part.yRot, part.xRot);
	}

	private static float y(Matrix4f mat, float x, float y, float z) {
		return mat.transformPosition(x, y, z, V).y;
	}

	/** /tacticaledbg pose &lt;name&gt; [left|right] | off: the local player (others see nothing: local debug). */
	public static LiteralArgumentBuilder<FabricClientCommandSource> command() {
		var cmd = ClientCommands.literal("pose").then(ClientCommands.literal("off").executes(ctx -> {
			boolean was = stop(ctx.getSource().getPlayer().getId());
			ctx.getSource().sendFeedback(Component.literal(was ? "pose: off" : "pose: none active"));
			return 1;
		}));
		for (String name : POSES.keySet()) {
			var lit = ClientCommands.literal(name).executes(ctx -> startCmd(ctx.getSource(), name, false));
			if (SIDED.contains(name)) {
				lit.then(ClientCommands.literal("right").executes(ctx -> startCmd(ctx.getSource(), name, false)));
				lit.then(ClientCommands.literal("left").executes(ctx -> startCmd(ctx.getSource(), name, true)));
			}
			cmd.then(lit);
		}
		return cmd;
	}

	private static int startCmd(FabricClientCommandSource src, String name, boolean mirror) {
		start(src.getPlayer().getId(), name, mirror);
		src.sendFeedback(Component.literal("pose: " + name + (mirror ? " (left)" : "")
			+ " (moving, jumping or /tacticaledbg pose off ends it)"));
		return 1;
	}

	/** Leaving a world: no pose carries over to the next one. */
	public static void clear() {
		ACTIVE.clear();
	}
}
