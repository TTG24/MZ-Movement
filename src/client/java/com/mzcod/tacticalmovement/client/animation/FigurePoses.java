package com.mzcod.tacticalmovement.client.animation;

import com.mzcod.tacticalmovement.movement.MovementStance;
import com.mzcod.tacticalmovement.movement.MovementStateAccess;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Held poses on the ground (/e &lt;name&gt; [left|right] | off, see Emotes): sitting, a leaning back sit, lying on the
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
 * jumps or changes stance, so it never sticks; moving out hands over quickly to the walk / jump (frame() steps it once a
 * frame, drawn or not). A mirror's image of the player (a mannequin with their profile) shows the same pose, mirrored.
 * In first person the camera moves into the posed head and the own body is drawn (head hidden), so you can look down at it.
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
	/**
	 * Blend times (seconds): into a pose, out of it when it is switched off, and out of it when the player walks, runs or
	 * jumps out of it (quicker and fastest at the start, so the walk / jump takes over at once and settles in softly).
	 */
	public static float inTime = 0.6F;
	public static float outTime = 0.6F;
	public static float outMoveTime = 0.35F;
	/** Extra time (seconds) for that quick blend out of a lying pose (scaled by the pose's tilt: getting up off the floor). */
	public static float outMoveLying = 0.2F;
	/** Moving this far (blocks) from where the pose started, or this far up or down, ends it (also leaving the ground). */
	public static float moveEnd = 0.2F;
	public static float jumpEnd = 0.25F;
	/** How far the head follows the look (radians either side). */
	public static float headYaw = 1.0F;
	public static float headPitch = 0.45F;
	/** The ground in model pixels (feet of a standing model) and how far contacts may sink into it (soft, no gap). */
	public static float ground = 24.0F;
	public static float sink = 0.25F;
	/**
	 * The first-person eye in the posed head: this far (model px) above the head's pivot (the neck; the normal eye height)
	 * and this far in front of the head's centre, just behind the face. It turns with the head (the pose's angles and the
	 * look, about the neck), so bowing the head to look down carries the eye forward and down the way real eyes go: the chest
	 * is then under the view, not the torso's cut top where the (hidden) neck would be.
	 */
	public static float eye = 3.7F;
	public static float eyeForward = 3.0F;
	/** The front edge of the torso's flat top (model px from its centre line, clothing over it included) that the
	 * first-person eye keeps out of view (clearOfTorsoTop). */
	public static float topFront = 2.6F;
	/** The own body drawn in first person slides this far back (blocks) as the pose lets go (see firstPersonSlide). */
	public static float slideBack = 0.8F;
	/** How far above its rounded sole an upright foot's contact may stay (keeps the bent-shin poses on the capsule). */
	public static float soleMargin = 0.4F;
	/**
	 * Debug (#spread &lt;deg&gt;, DevCommands): &gt;= 0 pins the legs spread wide open over every pose and animation (thighs
	 * turned out +- this many degrees, a little forward, the shins a little bent), for inspecting the torso's underside
	 * and the hip join; -1 leaves the legs to the animation. Squirt keeps its own clip's spread: this is the idle /
	 * standing inspection pose.
	 */
	public static float debugSpreadDeg = -1F;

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

	/** Poses that have a left and a right variant (/e &lt;name&gt; left|right). */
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
		// Shake (/e shake): a wide squat standing on both feet: the torso leaned forward ~50 deg over the hips, the thighs
		// forward and turned out (yRot: with the thighs pointing forward a zRot would swing the knees IN), the shins
		// back down to the feet, the hands on the thighs above the knees, elbows out, the head up to look ahead. Fitted
		// offline (feet the lowest point, the hands on the thighs' tops); ShakeAnim keeps the feet and hands there while
		// it moves the hips.
		POSES.put("shake", new Shape(-0.85F, 0.0F, 0.0F, 0.6F, new float[][] {
			{ -0.75F, 0, 0 }, { 0.21F, -0.94F, 0.39F }, { -1.61F, 0, 0 }, { 0.21F, 0.94F, -0.39F }, { -1.61F, 0, 0 },
			{ -1.9F, 0.5F, 0 }, { 1.2F, 0, 0 }, { -1.9F, -0.5F, 0 }, { 1.2F, 0, 0 } }));
		// Squirt (/e squirt): sat on the floor with the seat the low point (the body rests on the ground), the thighs out
		// and forward with the knees up beside them, the shins down to the feet flat on the floor ahead of the knees
		// (fitted with tools/models/squirt_fk.py: seat and feet on the same plane). The head down over the crotch; the
		// right arm reaches down between the legs with the fingertip AT the vulva (the elbow out and back, the forearm
		// folded in; SquirtAnim strokes it in and out); the left arm braced straight down and back with the palm on the
		// floor behind the seat, holding the body up. The base the fingering, the orgasm's arch and the squirt's
		// timeline (SquirtAnim) ride on.
		POSES.put("squirt", new Shape(0.25F, 0.0F, 0.35F, new float[][] {
			{ -0.25F, 0, 0 }, { -0.214F, 0.058F, -0.528F }, { 0.0F, 0.0F, 0.0F }, { 0.136F, 0.0F, -0.148F },
			{ -2.008F, 1.213F, -1.874F }, { -1.095F, -1.105F, 1.582F }, { 0.479F, 0.025F, 0.1F }, { -1.095F, 1.105F,
				-1.582F }, { 0.479F, -0.025F, -0.1F } }));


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
		// Shake, male: the same squat, leaned a little further, the knees turned out wider (wide arms: their own hand fit)
		MALE_POSES.put("shake", new Shape(-0.9F, 0.0F, 0.0F, 0.6F, new float[][] {
			{ -0.8F, 0, 0 }, { 0.37F, -0.98F, 0.21F }, { -1.57F, 0, 0 }, { 0.37F, 0.98F, -0.21F }, { -1.57F, 0, 0 },
			{ -1.95F, 0.55F, 0 }, { 1.25F, 0, 0 }, { -1.95F, -0.55F, 0 }, { 1.25F, 0, 0 } }));
	}

	/** A player's pose: which (by name: the body picks the table), mirrored, its blend, where it started, whether it is ending. */
	private static final class Entry {
		final String name;
		final boolean mirror;
		/** Progress (0..1) of the blend in, then of the blend out once ending; w is the eased weight drawn with. */
		float p, w;
		/** The weight when the blend out started, and whether it was caused by moving (the quick ease). */
		float outFrom = 1.0F;
		boolean quick;
		long last;
		boolean anchored, ending;
		double x, y, z;
		/** The model and pose this player was last drawn with (the first-person camera works its eye out from them). */
		PlayerModel model;
		Shape shape;

		Entry(String name, boolean mirror) {
			this.name = name;
			this.mirror = mirror;
		}
	}

	private static final Map<Integer, Entry> ACTIVE = new HashMap<>();
	private static Object lastLevel;

	/** Set by the level's entity extraction while it runs (LevelExtractorPoseMixin): the world's draw, not a menu's. */
	public static boolean extractingWorld;
	/** On the local player's render state while they are drawn in first person in a pose: no head (the camera is in it). */
	public static final RenderStateDataKey<Boolean> HIDE_HEAD = RenderStateDataKey.create(() -> "tacticalmovement:pose_hide_head");

	private FigurePoses() {
	}

	/** Puts a player (entity id) into a pose; mirror = the left-side variant. False if there is no such pose. */
	public static boolean start(int id, String name, boolean mirror) {
		if (!POSES.containsKey(name)) {
			return false;
		}
		ACTIVE.put(id, new Entry(name, mirror));
		return true;
	}

	/** Lets a player's pose blend out. */
	public static boolean stop(int id) {
		Entry e = ACTIVE.get(id);
		if (e == null) {
			return false;
		}
		if (!e.ending) {
			end(e, false);
		}
		return true;
	}

	public static boolean isActive(int id) {
		return ACTIVE.containsKey(id);
	}

	/** Whether a pose has a left and a right variant. */
	public static boolean isSided(String name) {
		return SIDED.contains(name);
	}

	/** Whether a player's pose is the left-side (mirrored) variant. */
	public static boolean isMirrored(int id) {
		Entry e = ACTIVE.get(id);
		return e != null && e.mirror;
	}

	/** Whether a player is held in the named pose (and it is not blending out). */
	public static boolean isPosed(int id, String name) {
		Entry e = ACTIVE.get(id);
		return e != null && !e.ending && e.name.equals(name);
	}

	/** Set by weightOf: whether the drawn body is a mirror image that swaps left and right. */
	public static boolean lastFlipped;

	/**
	 * The weight (0..1) the named pose is drawn at on this render state (the player's own body or a mirror's image of them),
	 * or 0 when it is not in that pose: for layers over a pose (ShakeAnim). Blending out counts, so the layer fades with it.
	 */
	public static float weightOf(AvatarRenderState state, String name) {
		if (ACTIVE.isEmpty()) {
			return 0.0F;
		}
		Entry e = ACTIVE.get(state.id);
		lastFlipped = false;
		if (e == null) {
			e = reflectionOf(state.id);
			lastFlipped = reflFlip;
		}
		return e == null || !e.name.equals(name) ? 0.0F : e.w;
	}

	private static void end(Entry e, boolean quick) {
		e.ending = true;
		e.quick = quick;
		e.outFrom = e.w;
		e.p = 0.0F;
	}

	/**
	 * Steps every pose's blend, once a frame (from the camera, before anything is drawn): so a pose blends and ends on time
	 * whether or not its player is drawn (first person, off screen), and every draw of a player in a frame (world, mirror,
	 * inventory) shows the same weight. Ends a pose as soon as its player moves, jumps or changes stance.
	 */
	public static void frame() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != lastLevel) {
			ACTIVE.clear(); // a new world (or none): no pose carries over
			lastLevel = mc.level;
		}
		if (ACTIVE.isEmpty() || mc.level == null) {
			return;
		}
		long now = System.nanoTime();
		for (Iterator<Map.Entry<Integer, Entry>> it = ACTIVE.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Integer, Entry> en = it.next();
			Entry e = en.getValue();
			Entity ent = mc.level.getEntity(en.getKey());
			if (ent == null) {
				it.remove();
				continue;
			}
			float dt = e.last == 0L ? 0.0F : (float) Math.min(0.1, Math.max(0.0, (now - e.last) / 1.0E9));
			if (e.last != 0L && dt < 0.002F) {
				continue; // already stepped this frame
			}
			e.last = now;
			if (!e.anchored) {
				e.anchored = true;
				e.x = ent.getX();
				e.y = ent.getY();
				e.z = ent.getZ();
			}
			if (!e.ending && ends(mc, ent, e)) {
				end(e, true);
			}
			if (e.ending) {
				Shape s = e.shape != null ? e.shape : POSES.get(e.name);
				float lying = s == null ? 0.0F : Math.min(1.0F, Math.abs(s.tilt) / Mth.HALF_PI);
				e.p = Math.min(1.0F, e.p + dt / Math.max(0.05F, e.quick ? outMoveTime + outMoveLying * lying : outTime));
				float q = e.p;
				// moving: away at once (the walk needs the legs), settling softly into it; switched off: eased both ends
				e.w = e.outFrom * (e.quick ? (1.0F - q) * (1.0F - q) * (1.0F + q) : 1.0F - smooth(q));
				if (e.p >= 1.0F) {
					it.remove();
				}
			} else {
				e.p = Math.min(1.0F, e.p + dt / Math.max(0.05F, inTime));
				e.w = smooth(e.p);
			}
		}
	}

	/** True when the player has moved, jumped or taken another stance since the pose started (the local player: as soon
	 * as a movement or jump key is down). */
	private static boolean ends(Minecraft mc, Entity ent, Entry e) {
		// moving or jumping ends it, like every other pose
		if (ent == mc.player && mc.player.input != null) {
			Input in = mc.player.input.keyPresses;
			if (in.forward() || in.backward() || in.left() || in.right() || in.jump()) {
				return true;
			}
		}
		double dx = ent.getX() - e.x, dz = ent.getZ() - e.z;
		if (dx * dx + dz * dz > moveEnd * moveEnd || Math.abs(ent.getY() - e.y) > jumpEnd || !ent.onGround()) {
			return true;
		}
		if (ent.isPassenger() || ent.isVisuallySwimming()
			|| (ent.getPose() != Pose.STANDING && ent.getPose() != Pose.CROUCHING)) {
			return true;
		}
		if (ent instanceof LivingEntity le && (le.isFallFlying() || le.isAutoSpinAttack() || le.deathTime > 0 || le.isDeadOrDying())) {
			return true;
		}
		return ent instanceof MovementStateAccess m && m.tacticalMovement$getStance() != MovementStance.STANDING;
	}

	// scratch (render thread only)
	private static final Matrix4f ROOT = new Matrix4f(), PART = new Matrix4f(), CHILD = new Matrix4f();
	private static final Vector3f V = new Vector3f(), EYE = new Vector3f();
	private static final ModelPart[] PARTS = new ModelPart[11];
	private static final float[] SAVED = new float[11 * 6];
	/** Whether the entry found by reflectionOf is the mirrored player's pose seen in a mirror (left and right swapped). */
	private static boolean reflFlip;

	/** Applies the player's pose, last of all the model's animations (PlayerModel.setupAnim TAIL). */
	public static void apply(AvatarRenderState state, PlayerModel m) {
		if (ACTIVE.isEmpty()) {
			return;
		}
		Entry e = ACTIVE.get(state.id);
		boolean flip = false;
		if (e == null) {
			// a mirror's image of a posed player (a mannequin wearing their profile): the same pose, at the player's weight
			e = reflectionOf(state.id);
			flip = reflFlip;
		}
		if (e == null || e.w <= 0.0005F || !parts(m)) {
			return;
		}
		Shape s = shapeFor(state, e.name);
		if (!flip && ACTIVE.get(state.id) == e) {
			e.shape = s; // the player's own body's pose (not a mirror image's)
			if (state instanceof TacticalRenderStateAccess t && t.tacticalMovement$isLocalPlayer()) {
				e.model = m;
			}
		}
		pose(state, m, s, e.mirror != flip, e.w);
	}

	/**
	 * The pose of the player a mannequin shows (Mirrora's mirror images copy the player's profile onto a mannequin), or
	 * null. reflFlip says whether the image swaps left and right (the mirror swaps the image's main hand then).
	 */
	private static Entry reflectionOf(int id) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !(mc.level.getEntity(id) instanceof Mannequin man)) {
			return null;
		}
		UUID uuid = man.getProfile().partialProfile().id();
		Player p = uuid == null ? null : mc.level.getPlayerByUUID(uuid);
		if (p == null) {
			return null;
		}
		reflFlip = man.getMainArm() != p.getMainArm();
		return ACTIVE.get(p.getId());
	}

	/** Fills PARTS (root, head, body, then each limb and its lower part); false if this model has no elbows / knees. */
	private static boolean parts(PlayerModel m) {
		if (!m.rightLeg.hasChild("right_shin") || !m.leftLeg.hasChild("left_shin")
			|| !m.rightArm.hasChild("right_forearm") || !m.leftArm.hasChild("left_forearm")) {
			return false;
		}
		PARTS[0] = m.root();
		PARTS[1] = m.head;
		PARTS[2] = m.body;
		PARTS[3] = m.rightArm;
		PARTS[4] = m.rightArm.getChild("right_forearm");
		PARTS[5] = m.leftArm;
		PARTS[6] = m.leftArm.getChild("left_forearm");
		PARTS[7] = m.rightLeg;
		PARTS[8] = m.rightLeg.getChild("right_shin");
		PARTS[9] = m.leftLeg;
		PARTS[10] = m.leftLeg.getChild("left_shin");
		return true;
	}

	/**
	 * Poses the model (PARTS filled) at weight w over its current animation: the parts blend toward the pose, the whole body
	 * tilts about the hips on the root and is lowered onto the floor.
	 *
	 * The floor lift is worked out on the model's rest pose under the pose, not on the live animation: blending out into a
	 * walk or a jump, the swinging or tucked legs then do not pull the body down and up every frame (it bounced), and it
	 * fades with w so w = 0 is exactly the normal animation (nothing jumps when the pose is let go).
	 */
	private static void pose(AvatarRenderState state, PlayerModel m, Shape s, boolean mir, float w) {
		float lift = reference(m, s, mir, w, 0.0F, 0.0F, null);
		float yaw = Math.clamp(state.yRot * Mth.DEG_TO_RAD, -headYaw, headYaw) * s.look;
		float pitch = Math.clamp(state.xRot * Mth.DEG_TO_RAD, -headPitch, headPitch) * s.look;
		place(s, mir, w, yaw, pitch);
		PARTS[0].y += lift;
	}

	/**
	 * Sets the parts to the pose at weight w, blended from their current angles (head: the pose's angle plus the look, within
	 * limits; the mirrored pose: each side takes the other's angles, turned the other way), and the root's tilt about the
	 * hips (model (0, 12, 0)).
	 */
	private static void place(Shape s, boolean mir, float w, float yaw, float pitch) {
		float[][] p = s.parts;
		float[] h = p[HEAD];
		set(PARTS[1], w, h[0] + pitch, (mir ? -h[1] : h[1]) + yaw, mir ? -h[2] : h[2]);
		PARTS[1].z += s.headZ * w;
		set(PARTS[2], w, 0.0F, 0.0F, 0.0F);
		limb(PARTS[3], PARTS[4], p[mir ? LARM : RARM], p[mir ? LFORE : RFORE], mir, w);
		limb(PARTS[5], PARTS[6], p[mir ? RARM : LARM], p[mir ? RFORE : LFORE], mir, w);
		limb(PARTS[7], PARTS[8], p[mir ? LLEG : RLEG], p[mir ? LSHIN : RSHIN], mir, w);
		limb(PARTS[9], PARTS[10], p[mir ? RLEG : LLEG], p[mir ? RSHIN : LSHIN], mir, w);
		// whole body: tilt and roll about the hips (model (0, 12, 0)) on the root
		ModelPart root = PARTS[0];
		root.resetPose();
		float t = s.tilt * w, r = (mir ? -s.roll : s.roll) * w;
		root.xRot = -t;
		root.zRot = r;
		root.x = 12.0F * Mth.cos(t) * Mth.sin(r);
		root.y = 12.0F - 12.0F * Mth.cos(t) * Mth.cos(r);
		root.z = 12.0F * Mth.sin(t);
	}

	/**
	 * The pose's floor lift at weight w (model px, added to the root's y), from the model's rest pose under the pose:
	 * (lift of the posed body) - (1 - w) * (lift of the rest pose), so it is the full lift at w = 1 and 0 at w = 0. With
	 * eye set, also the posed eye's offset from the normal one (model px): the eye in the head turned by the pose and the
	 * look (yaw, pitch: radians, as pose() gives the head), its forward part fading in with w (the normal first-person eye
	 * is at the head's centre), so it is 0 at w = 0. The head does not count for the lift, so the look does not move it.
	 * The parts are left as they were (PARTS filled for this model).
	 */
	private static float reference(PlayerModel m, Shape s, boolean mir, float w, float yaw, float pitch, Vector3f eyeOut) {
		for (int i = 0; i < PARTS.length; i++) {
			ModelPart part = PARTS[i];
			int k = i * 6;
			SAVED[k] = part.x;
			SAVED[k + 1] = part.y;
			SAVED[k + 2] = part.z;
			SAVED[k + 3] = part.xRot;
			SAVED[k + 4] = part.yRot;
			SAVED[k + 5] = part.zRot;
			part.resetPose();
		}
		float restLow = lowest(m);
		float restEyeX = PARTS[1].x, restEyeY = PARTS[1].y - eye, restEyeZ = PARTS[1].z;
		place(s, mir, w, yaw, pitch);
		float lift = (ground + sink - lowest(m)) - (1.0F - w) * (ground + sink - restLow);
		if (eyeOut != null) {
			ModelPart root = PARTS[0];
			ROOT.identity().translate(root.x, root.y + lift, root.z).rotateZYX(root.zRot, root.yRot, root.xRot);
			local(PARTS[1], ROOT, PART);
			PART.transformPosition(0.0F, -eye, -eyeForward * w, eyeOut);
			clearOfTorsoTop(eyeOut, w);
			eyeOut.sub(restEyeX, restEyeY, restEyeZ);
		}
		for (int i = 0; i < PARTS.length; i++) {
			ModelPart part = PARTS[i];
			int k = i * 6;
			part.x = SAVED[k];
			part.y = SAVED[k + 1];
			part.z = SAVED[k + 2];
			part.xRot = SAVED[k + 3];
			part.yRot = SAVED[k + 4];
			part.zRot = SAVED[k + 5];
		}
		return lift;
	}

	/**
	 * The torso's top (where the hidden neck joins it) is flat: a real person never sees it, the neck and the chin are in
	 * the way. Upright, an eye that sits back over it (head tilted back or turned over the shoulder, the head pulled back)
	 * would see it right under the view when looking down. So the eye (model space, ROOT set) is brought forward, level,
	 * until the top's front edge stays below the bottom of the view even looking straight down (the vertical field of view);
	 * the chest is then what is under the view. By how upright the torso is (sitting, kneeling, standing; partly lying on a
	 * side; not on the back or front, where the view down the body is clear), faded with w.
	 */
	private static void clearOfTorsoTop(Vector3f e, float w) {
		ROOT.transformDirection(0.0F, -1.0F, 0.0F, V);
		float upright = smooth((-V.y - 0.3F) / 0.4F) * w;
		if (upright <= 0.0F) {
			return;
		}
		ROOT.transformPosition(0.0F, 0.0F, -topFront, V);
		float below = V.y - e.y; // how far the top's front edge is under the eye (model y is down)
		if (below <= 0.0F) {
			return;
		}
		float half = 0.5F * Minecraft.getInstance().options.fov().get() * Mth.DEG_TO_RAD;
		float z = V.z - below * (float) Math.tan(half); // the eye at least this far forward (-z) of it
		if (e.z > z) {
			e.z = Mth.lerp(upright, e.z, z);
		}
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
	 * The lowest point (largest model y) of the posed body (PARTS): limbs as capsules (centre line + radius), the torso as a
	 * box with rounded edges. The head is left out (it rests where the pose puts it).
	 */
	private static float lowest(PlayerModel m) {
		ModelPart root = PARTS[0];
		ROOT.identity().translate(root.x, root.y, root.z).rotateZYX(root.zRot, root.yRot, root.xRot);
		// torso box x -4..4, y 0..12, z -2..2, edges rounded
		local(m.body, ROOT, PART);
		float low = -1.0E9F;
		for (int i = 0; i < 8; i++) {
			low = Math.max(low, y(PART, (i & 1) == 0 ? -3.0F : 3.0F, (i & 2) == 0 ? 0.0F : 12.0F, (i & 4) == 0 ? -1.4F : 1.4F));
		}
		low = Math.max(low, chain(PARTS[3], PARTS[4], -0.75F, -1.0F, 4.0F, 1.75F));
		low = Math.max(low, chain(PARTS[5], PARTS[6], 0.75F, -1.0F, 4.0F, 1.75F));
		low = Math.max(low, Math.min(chain(PARTS[7], PARTS[8], 0.0F, 1.0F, 6.0F, 2.0F), leg(PARTS[7], PARTS[8])));
		low = Math.max(low, Math.min(chain(PARTS[9], PARTS[10], 0.0F, 1.0F, 6.0F, 2.0F), leg(PARTS[9], PARTS[10])));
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

	private static float smooth(float x) {
		float e = Math.clamp(x, 0.0F, 1.0F);
		return e * e * (3.0F - 2.0F * e);
	}

	// ---- first person: the camera in the posed head, the own body drawn ----

	/** The local player's pose weight while they look through their own eyes (0: no pose, or another view). */
	public static float firstPersonWeight() {
		Minecraft mc = Minecraft.getInstance();
		if (ACTIVE.isEmpty() || mc.player == null || mc.getCameraEntity() != mc.player || !mc.options.getCameraType().isFirstPerson()) {
			return 0.0F;
		}
		Entry e = ACTIVE.get(mc.player.getId());
		return e == null ? 0.0F : e.w;
	}

	/** Whether the local player's own body is drawn in first person (posed: they can look down at it). */
	public static boolean showsOwnBody() {
		return firstPersonWeight() > 0.01F;
	}

	/**
	 * How far the first-person camera moves from the normal eye to the posed head's eye (world blocks), or null. Worked out
	 * from the pose on the model's rest pose (as the floor lift is), so it is ready before the frame is drawn and does not
	 * bob with the animation under the pose; the head takes the look as it is drawn (turned about the neck), so the eye
	 * travels with it; the body's yaw turns it into the world.
	 */
	public static Vec3 eyeOffset(Player player, float partialTicks) {
		Entry e = ACTIVE.get(player.getId());
		if (e == null || e.w <= 0.0005F || e.model == null || e.shape == null || !parts(e.model)) {
			return null;
		}
		float bodyRot = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
		// the look as the drawn head takes it (pose(): the render state's head yaw from the body, and pitch)
		float headRot = Mth.rotLerp(partialTicks, player.yHeadRotO, player.yHeadRot);
		float yaw = Math.clamp(Mth.wrapDegrees(headRot - bodyRot) * Mth.DEG_TO_RAD, -headYaw, headYaw) * e.shape.look;
		float pitch = Math.clamp(player.getXRot(partialTicks) * Mth.DEG_TO_RAD, -headPitch, headPitch) * e.shape.look;
		reference(e.model, e.shape, e.mirror, e.w, yaw, pitch, EYE);
		float k = 0.9375F * player.getScale() / 16.0F;
		// model space (y down, -z forward) to the entity's frame as the renderer draws it: flipped x / y, turned by 180 - bodyRot
		Vector3f v = new Vector3f(-EYE.x * k, -EYE.y * k, EYE.z * k).rotateY((180.0F - bodyRot) * Mth.DEG_TO_RAD);
		return new Vec3(v.x, v.y, v.z);
	}

	/**
	 * The own body drawn in first person (the render state carries HIDE_HEAD): as the pose comes in it slides forward
	 * into place under the eye, and as it lets go it slides back behind the view, rather than vanishing in a frame right
	 * under the eye (looking down) when it stops being drawn. Called after the body's turn (setupRotations): -z is ahead.
	 */
	public static void firstPersonSlide(AvatarRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack) {
		if (!Boolean.TRUE.equals(state.getData(HIDE_HEAD))) {
			return;
		}
		float k = 1.0F - firstPersonWeight();
		if (k > 0.0F) {
			poseStack.translate(0.0F, 0.0F, slideBack * k * k);
		}
	}

	/** Leaving a world: no pose carries over to the next one. */
	public static void clear() {
		ACTIVE.clear();
	}
}
